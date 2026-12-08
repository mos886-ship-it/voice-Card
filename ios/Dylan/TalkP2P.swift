import Foundation
import WebRTC
import TalkCore

/// 遠距對話的點對點直連（WebRTC 資料通道，照 Android `TalkP2P.kt`）：
/// - 主機只做「介紹」：信令（SDP、ICE 候選）走 /v1/talk/<room>/sig，STUN 在主機的 UDP 3478。
/// - 打通後，文字和每句的原聲片段直接在兩支手機之間傳（DTLS 加密），主機看不到。
/// - 打不通或中途斷了：`open` 是 false，RemoteTalk 照舊走主機轉送。
///
/// 通道上的訊息（文字框，JSON）：
///   {"t":"line","line":"m12","text":"…","lang":"zh-TW","final":true,"clip":"cm12"}
///   {"t":"clip","id":"cm12","i":0,"n":3,"d":"<base64>"}   原聲分塊（每塊 12 KB），一定在那句 line 之前送完
final class TalkP2P: NSObject, RTCPeerConnectionDelegate, RTCDataChannelDelegate {
    private static let chunk = 12_000
    static let factory: RTCPeerConnectionFactory = {
        RTCInitializeSSL()
        #if os(iOS)
        // 預協商影音不啟動音訊裝置，只有使用者加入視訊時才開啟。
        let audio = RTCAudioSession.sharedInstance()
        audio.useManualAudio = true
        audio.isAudioEnabled = false
        #endif
        // 視訊的音訊走自己的裝置（VideoAudioDevice）：同一份麥克風聲音也給視訊字幕辨識（Android 1.1.443）
        return RTCPeerConnectionFactory(encoderFactory: RTCDefaultVideoEncoderFactory(), decoderFactory: RTCDefaultVideoDecoderFactory(),
                                        audioDevice: VideoAudioDevice.shared)
    }()

    /// 主機位址＋連接埠 → stun:主機:3478。
    static func stunURL(_ base: String?, port: Int) -> String? {
        guard let base, port > 0, let host = URL(string: base)?.host, !host.isEmpty else { return nil }
        return "stun:\(host):\(port)"
    }

    /// 對方（房間成員 id）
    let peer: String
    private let offerer: Bool
    private let sendSig: ([String: Any]) -> Void
    private let onLine: ([String: Any], Data?) -> Void
    private let videoChat: Bool
    private let onVideo: ((RTCVideoTrack) -> Void)?
    private var videoAuthorized = false
    private let onPacket: ((Data) -> Void)?
    private let onState: (Bool) -> Void
    /// 直連診斷（只有聊天直連會給；通話不給）。只記類型與狀態，不記 IP、token。
    private let diag: ((String) -> Void)?

    private let lock = NSLock()
    private var _open = false
    var open: Bool { lock.lock(); defer { lock.unlock() }; return _open }
    private var _iceFailed = false
    var iceFailed: Bool { lock.lock(); defer { lock.unlock() }; return _iceFailed }
    private var pc: RTCPeerConnection?
    private var dc: RTCDataChannel?
    private var pending: [RTCIceCandidate] = []
    private var remoteSet = false
    private var clips: [String: [Data?]] = [:]
    private var closed = false
    /// 雙方 host IPv4 的 /24 網段（只在記憶體比對，不寫進記錄）：判斷兩邊是不是同一個區域網路。
    private var localNets = Set<String>(), remoteNets = Set<String>()

    /// 回呼都在 WebRTC 的執行緒；呼叫的人自己切回主執行緒。
    init?(peer: String, offerer: Bool, stun: String?, sendSig: @escaping ([String: Any]) -> Void,
          onLine: @escaping ([String: Any], Data?) -> Void, onState: @escaping (Bool) -> Void,
          onPacket: ((Data) -> Void)? = nil, videoChat: Bool = false, relay: DirectChatRelay? = nil, onVideo: ((RTCVideoTrack) -> Void)? = nil,
          diag: ((String) -> Void)? = nil) {
        self.peer = peer; self.offerer = offerer; self.diag = diag
        self.sendSig = sendSig; self.onLine = onLine; self.onState = onState; self.onPacket = onPacket; self.videoChat = videoChat; self.onVideo = onVideo
        super.init()
        let config = RTCConfiguration()
        var iceServers = stun.map { [RTCIceServer(urlStrings: [$0])] } ?? []
        if let relay {
            iceServers.append(RTCIceServer(urlStrings: [relay.url], username: relay.username, credential: relay.password))
        }
        config.iceServers = iceServers
        diag?("create offerer=\(offerer) stun=\(stun != nil) relay=\(relay != nil) video=\(videoChat)")
        config.sdpSemantics = .unifiedPlan
        config.bundlePolicy = .maxBundle   // 聲音、影像、資料共用一組候選（跟 Android 一樣）
        config.continualGatheringPolicy = .gatherContinually
        let cons = RTCMediaConstraints(mandatoryConstraints: nil, optionalConstraints: nil)
        guard let pc = Self.factory.peerConnection(with: config, constraints: cons, delegate: self) else { return nil }
        self.pc = pc
        if offerer {
            if videoChat {
                let media = RTCRtpTransceiverInit()
                media.direction = .sendRecv
                _ = pc.addTransceiver(of: .audio, init: media)
                _ = pc.addTransceiver(of: .video, init: media)
            }
            let initCfg = RTCDataChannelConfiguration()
            initCfg.isOrdered = true
            if let ch = pc.dataChannel(forLabel: "talk", configuration: initCfg) { attach(ch) }
            pc.offer(for: cons) { [weak self] sdp, err in
                guard let self, let sdp else {
                    NSLog("[TalkP2P] offer failed: \(String(describing: err))"); self?.diag?("offer create failed"); return
                }
                self.pc?.setLocalDescription(sdp) { [weak self] error in
                    if error == nil { self?.diag?("offer sent"); self?.sendSig(["type": "offer", "sdp": sdp.sdp]) }
                    else { self?.diag?("offer setLocal failed") }
                }
            }
        }
    }

    private func setOpen(_ v: Bool) {
        lock.lock()
        let changed = _open != v
        _open = v
        lock.unlock()
        if changed { onState(v) }
    }

    private func attach(_ ch: RTCDataChannel) {
        dc = ch
        ch.delegate = self
        setOpen(ch.readyState == .open)
    }

    // MARK: 信令

    /// 對方傳來的信令。
    func onSignal(_ s: [String: Any]) {
        guard let pc else { return }
        switch s["type"] as? String {
        case "offer":
            guard !offerer, let sdp = s["sdp"] as? String else { return }
            pc.setRemoteDescription(RTCSessionDescription(type: .offer, sdp: sdp)) { [weak self] err in
                guard let self, err == nil else {
                    NSLog("[TalkP2P] set offer: \(String(describing: err))"); self?.diag?("offer setRemote failed"); return
                }
                self.diag?("offer received")
                self.drain()
                if self.videoChat {
                    for item in self.pc?.transceivers ?? [] {
                        item.setDirection(.sendRecv, error: nil)
                        item.receiver.track?.isEnabled = false
                    }
                }
                let cons = RTCMediaConstraints(mandatoryConstraints: nil, optionalConstraints: nil)
                self.pc?.answer(for: cons) { [weak self] sdp, _ in
                    guard let self, let sdp else { return }
                    self.pc?.setLocalDescription(sdp) { [weak self] error in
                        if error == nil { self?.diag?("answer sent"); self?.sendSig(["type": "answer", "sdp": sdp.sdp]) }
                        else { self?.diag?("answer setLocal failed") }
                    }
                }
            }
        case "answer":
            guard offerer, let sdp = s["sdp"] as? String else { return }
            pc.setRemoteDescription(RTCSessionDescription(type: .answer, sdp: sdp)) { [weak self] err in
                self?.diag?(err == nil ? "answer received" : "answer setRemote failed")
                if err == nil { self?.drain() }
            }
        case "cand":
            guard let c = s["c"] as? String else { return }
            let cand = RTCIceCandidate(sdp: c, sdpMLineIndex: Int32((s["idx"] as? Int) ?? 0), sdpMid: s["mid"] as? String)
            lock.lock()
            let ready = remoteSet
            if !ready { pending.append(cand) }
            lock.unlock()
            diag?("remote cand \(Self.describe(c))\(ready ? "" : " (queued)")")
            if let net = Self.hostNet(c) { lock.lock(); remoteNets.insert(net); lock.unlock() }
            if ready { pc.add(cand) { [weak self] e in if e != nil { self?.diag?("remote cand add failed") } } }
        default: break
        }
    }

    private func drain() {
        lock.lock()
        remoteSet = true
        let list = pending; pending = []
        lock.unlock()
        for c in list { pc?.add(c) { _ in } }
    }

    // MARK: 傳送

    private func sendJSON(_ o: [String: Any]) -> Bool {
        guard open, let dc, let data = try? JSONSerialization.data(withJSONObject: o) else { return false }
        return dc.sendData(RTCDataBuffer(data: data, isBinary: false))
    }

    func setVideoMedia(audio: RTCAudioTrack?, video: RTCVideoTrack?) {
        guard videoChat else { return }
        lock.lock()
        videoAuthorized = audio != nil && video != nil
        let enabled = videoAuthorized
        lock.unlock()
        for item in pc?.transceivers ?? [] {
            item.receiver.track?.isEnabled = enabled
            let track: RTCMediaStreamTrack? = item.mediaType == .video ? video : audio
            if item.sender.track !== track { item.sender.track = track }
        }
    }

    func peerConnection(_ pc: RTCPeerConnection, didStartReceivingOn transceiver: RTCRtpTransceiver) {
        guard videoChat else { return }
        lock.lock()
        let enabled = videoAuthorized
        lock.unlock()
        transceiver.receiver.track?.isEnabled = enabled
        if let track = transceiver.receiver.track as? RTCVideoTrack { diag?("remote video track"); onVideo?(track) }
    }

    /// 對方的視訊 track（沒收到 didStartReceivingOn 時的備援；iPad 2026-12-08 看不到對方畫面）
    var remoteVideoTrack: RTCVideoTrack? {
        (pc?.transceivers ?? []).first(where: { $0.mediaType == .video })?.receiver.track as? RTCVideoTrack
    }

    func sendPacket(_ data: Data) -> Bool {
        guard open, let dc, dc.bufferedAmount < 1_000_000 else { return false }
        return dc.sendData(RTCDataBuffer(data: data, isBinary: false))
    }

    /// 送一句（定稿的話可以帶原聲片段）。送不出去回 false（呼叫的人改走主機）。
    func sendLine(_ line: String, text: String, lang: String, final: Bool, clip: Data? = nil) -> Bool {
        guard open else { return false }
        var clipId: String?
        if let clip, !clip.isEmpty {
            let id = "c" + line
            clipId = id
            let n = (clip.count + Self.chunk - 1) / Self.chunk
            for i in 0..<n {
                let part = clip.subdata(in: (i * Self.chunk)..<min(clip.count, (i + 1) * Self.chunk))
                if !sendJSON(["t": "clip", "id": id, "i": i, "n": n, "d": part.base64EncodedString()]) { return false }
            }
        }
        var o: [String: Any] = ["t": "line", "line": line, "text": text, "lang": lang, "final": final]
        if let clipId { o["clip"] = clipId }
        return sendJSON(o)
    }

    func close() {
        lock.lock()
        if closed { lock.unlock(); return }
        closed = true; _open = false
        lock.unlock()
        dc?.delegate = nil
        dc?.close()
        pc?.close()
        dc = nil; pc = nil
    }

    // MARK: 接收

    private func receive(_ m: [String: Any]) {
        switch m["t"] as? String {
        case "clip":
            guard let id = m["id"] as? String else { return }
            let n = min(64, max(1, m["n"] as? Int ?? 1))
            var parts = clips[id] ?? Array(repeating: nil, count: n)
            let i = m["i"] as? Int ?? -1
            if parts.indices.contains(i) { parts[i] = Data(base64Encoded: m["d"] as? String ?? "") }
            clips[id] = parts
            if clips.count > 8, let k = clips.keys.first(where: { $0 != id }) { clips.removeValue(forKey: k) }
        case "line":
            var clip: Data?
            if let id = m["clip"] as? String, let parts = clips.removeValue(forKey: id), parts.allSatisfy({ $0 != nil }) {
                clip = parts.reduce(into: Data()) { $0.append($1!) }
            }
            onLine(m, clip)
        default: break
        }
    }

    // MARK: RTCDataChannelDelegate

    func dataChannelDidChangeState(_ ch: RTCDataChannel) {
        diag?("channel \(["connecting", "open", "closing", "closed"][min(Int(ch.readyState.rawValue), 3)])")
        setOpen(ch.readyState == .open)
    }

    func dataChannel(_ ch: RTCDataChannel, didReceiveMessageWith buffer: RTCDataBuffer) {
        if let onPacket { onPacket(buffer.data); return }
        guard let o = (try? JSONSerialization.jsonObject(with: buffer.data)) as? [String: Any] else { return }
        receive(o)
    }

    // MARK: RTCPeerConnectionDelegate

    func peerConnection(_ pc: RTCPeerConnection, didGenerate c: RTCIceCandidate) {
        diag?("local cand \(Self.describe(c.sdp))")
        if let net = Self.hostNet(c.sdp) { lock.lock(); localNets.insert(net); lock.unlock() }
        sendSig(["type": "cand", "c": c.sdp, "mid": c.sdpMid ?? "0", "idx": Int(c.sdpMLineIndex)])
    }

    /// host IPv4 候選的 /24 網段（"a.b.c"），其他回 nil。只在記憶體用。
    static func hostNet(_ sdp: String) -> String? {
        let f = sdp.split(separator: " ").map(String.init)
        guard f.count > 7, let t = f.firstIndex(of: "typ"), t + 1 < f.count, f[t + 1] == "host" else { return nil }
        let parts = f[4].split(separator: ".")
        guard parts.count == 4, parts.allSatisfy({ UInt8($0) != nil }) else { return nil }
        return parts.prefix(3).joined(separator: ".")
    }

    /// 雙方有沒有共同的區域網路網段（只記 yes／no 與數量）。
    private func subnetSummary() -> String {
        lock.lock(); let l = localNets, r = remoteNets; lock.unlock()
        let verdict = l.isEmpty || r.isEmpty ? "unknown" : l.isDisjoint(with: r) ? "no" : "yes"
        return "same-lan=\(verdict) (local nets \(l.count), remote nets \(r.count))"
    }

    /// 候選的類型、協定、位址家族（不含位址）："srflx udp ipv4"。
    static func describe(_ sdp: String) -> String {
        let f = sdp.split(separator: " ").map(String.init)
        let proto = f.count > 2 ? f[2].lowercased() : "?"
        let addr = f.count > 4 ? f[4] : ""
        let family = addr.hasSuffix(".local") ? "mdns" : addr.contains(":") ? "ipv6" : addr.isEmpty ? "?" : "ipv4"
        let type = f.firstIndex(of: "typ").flatMap { $0 + 1 < f.count ? f[$0 + 1] : nil } ?? "?"
        return "\(type) \(proto) \(family)"
    }

    /// 連上時記選中的候選對（只記類型）。
    private func logSelectedPair() {
        guard let diag, let pc else { return }
        pc.statistics { report in
            let stats = report.statistics
            func kind(_ id: Any?) -> String {
                guard let id = id as? String, let s = stats[id] else { return "?" }
                let type = s.values["candidateType"] as? String ?? "?"
                let proto = s.values["protocol"] as? String ?? "?"
                let relayProto = s.values["relayProtocol"] as? String
                return "\(type) \(proto)" + (relayProto.map { " via \($0)" } ?? "")
            }
            guard let pair = stats.values.first(where: {
                $0.type == "candidate-pair" && ($0.values["nominated"] as? NSNumber)?.boolValue == true
                    && $0.values["state"] as? String == "succeeded"
            }) else { diag("selected pair: none"); return }
            diag("selected local=\(kind(pair.values["localCandidateId"])) remote=\(kind(pair.values["remoteCandidateId"]))")
        }
    }
    func peerConnection(_ pc: RTCPeerConnection, didOpen ch: RTCDataChannel) { if !offerer { attach(ch) } }
    func peerConnection(_ pc: RTCPeerConnection, didChange s: RTCIceConnectionState) {
        NSLog("[TalkP2P] ice \(s.rawValue)")
        diag?("ice \(["new", "checking", "connected", "completed", "failed", "disconnected", "closed"][min(Int(s.rawValue), 6)])")
        if s == .connected { logSelectedPair() }
        if s == .failed || s == .connected { diag?(subnetSummary()) }
        switch s {
        case .failed, .closed:
            lock.lock()
            _iceFailed = true
            lock.unlock()
            setOpen(false)
        case .disconnected:
            setOpen(false)
        case .connected, .completed:
            lock.lock()
            _iceFailed = false
            lock.unlock()
            if dc?.readyState == .open { setOpen(true) }
        default:
            break
        }
    }
    func peerConnection(_ pc: RTCPeerConnection, didChange s: RTCSignalingState) {}
    func peerConnection(_ pc: RTCPeerConnection, didAdd s: RTCMediaStream) {}
    func peerConnection(_ pc: RTCPeerConnection, didRemove s: RTCMediaStream) {}
    func peerConnectionShouldNegotiate(_ pc: RTCPeerConnection) {}
    func peerConnection(_ pc: RTCPeerConnection, didChange s: RTCIceGatheringState) {
        diag?("gathering \(["new", "gathering", "complete"][min(Int(s.rawValue), 2)])")
    }
    func peerConnection(_ pc: RTCPeerConnection, didRemove c: [RTCIceCandidate]) {}
}
