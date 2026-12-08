import AVFoundation
import CoreLocation
import CryptoKit
import ImageIO
import SwiftUI
import TalkCore
import WebRTC

@MainActor
final class ChatDirect: ObservableObject {
    private struct Link {
        let session: String
        let connection: TalkP2P
        let offering: Bool
        let started = ProcessInfo.processInfo.systemUptime

        var ageMs: Int64 { Int64((ProcessInfo.processInfo.systemUptime - started) * 1000) }
    }

    struct Photo: Codable, Identifiable {
        let id: String
        let sender: String
        var pending: Set<String>
        var cancelled: Bool? = nil
        var recalled: Bool? = nil
        var created: Date? = nil
        var deadline: Date? = nil
        var previewsReceived: Set<String>? = nil
        var decisions: [String: String]? = nil
        var delivered: Set<String>? = nil
        var offersSent: Set<String>? = nil

        var eligiblePeers: Set<String> {
            pending.filter { !["paused", "declined"].contains(decisions?[$0] ?? "") }
        }
    }

    struct Position: Codable, Identifiable {
        let id: String
        let sender: String
        let latitude: Double
        let longitude: Double
        let created: Date
        var measuredAt: Int64
        var stale: Date
        var expires: Date?
        var pending: Set<String> = []
        var cancelled: Bool? = nil
        var deadline: Date? = nil
        var accuracy: Double? = nil
        var coordinate: CLLocationCoordinate2D { .init(latitude: latitude, longitude: longitude) }
        var live: Bool { expires != nil }
    }

    @Published private(set) var photos: [Photo] = []
    @Published private(set) var positions: [String: Position] = [:]
    @Published private(set) var sharing = false
    @Published private(set) var supported = false
    @Published private(set) var localVideo: RTCVideoTrack?
    @Published private(set) var remoteVideos: [String: RTCVideoTrack] = [:]
    @Published private(set) var invitedToVideo = false
    /// 視訊中自己的麥克風關掉（跟 Android 1.1.417 一樣；離開視訊就重設）
    @Published private(set) var micMuted = false
    @Published var error: String?

    private let incomingPhoto: String?
    private let incomingSender: String?
    private let group: TalkGroup
    let id: String
    private let token: String
    private let peers: Set<String>
    private let directory: URL
    private var links = [String: Link]()
    private var earlyICE = [String: [[String: Any]]]()
    private var polling: Task<Void, Never>?
    private var location: Task<Void, Never>?
    private var localShareID: String?
    private var peerShares: [String: String] = [:]
    private var wakes = Set<String>()
    private(set) var photoReceiptSent = false
    private var transmissions = [String: Date]()
    private var incoming = [String: [Data?]]()
    private var remoteTracks = [String: RTCVideoTrack]()
    private var joinedPeers = [String: Date]()
    /// 這次視訊開始的時間、有沒有人加入過（對方消失或一直沒接 → 自動結束，不要卡在等待畫面）
    private var videoStartedAt: Date?
    private var peerJoinedThisVideo = false
    private var lastPeerVideo: Date?
    private var capturing = false
    private var camera: RTCCameraVideoCapturer?
    /// 自己的畫面用前鏡頭（鏡像）；點自己的畫面換後鏡頭就不鏡像
    @Published private(set) var frontCamera = true
    private var localAudio: RTCAudioTrack?
    private var previousAudio: (AVAudioSession.Category, AVAudioSession.Mode, AVAudioSession.CategoryOptions)?
    private var stunPort = 0
    private var relay: DirectChatRelay?
    /// 中繼帳密 http 主機也要（跟 Android 一樣；正式主機是 http，原本只限 https → 中繼從沒用到）。
    private var relayAllowed: Bool { ["https", "http"].contains(URL(string: group.base)?.scheme?.lowercased() ?? "") }

    var videoAvailable: Bool { (1...2).contains(peers.count) }
    private let limits = DirectChatPacketCompanion.shared
    private let linkPolicy = DirectChatConnection.shared

    init?(group: TalkGroup, incomingPhoto: String? = nil, incomingSender: String? = nil) {
        guard let identity = TalkStore.identity(group.base) else { return nil }
        self.group = group
        self.incomingPhoto = incomingPhoto
        self.incomingSender = incomingSender
        id = identity.id
        token = identity.token
        peers = Set(group.members.map(\.id)).subtracting([identity.id])
        let folder = SHA256.hash(data: Data(group.key.utf8)).map { String(format: "%02x", $0) }.joined()
        directory = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("chat-direct", isDirectory: true).appendingPathComponent(folder, isDirectory: true)
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        if let saved = try? Data(contentsOf: directory.appendingPathComponent("photos.json")),
           let items = try? JSONDecoder().decode([Photo].self, from: saved) {
            photos = items.filter { DirectChatPacketCompanion.shared.validPhotoId(id: $0.id) }.map { photo in
                var migrated = photo
                if migrated.created == nil {
                    let url = directory.appendingPathComponent(photo.id + ".jpg")
                    migrated.created = (try? url.resourceValues(forKeys: [.creationDateKey]))?.creationDate ?? .distantPast
                }
                return migrated
            }
        }
        if let data = try? Data(contentsOf: directory.appendingPathComponent("positions.json")),
           let saved = try? JSONDecoder().decode([String: Position].self, from: data) { positions = saved }
    }

    private var endpoint: String { group.base + "/v1/talk/groups/" + group.id }

    private func request(_ method: String, path: String, body: [String: Any]? = nil) async -> [String: Any]? {
        let response = try? await RemoteTalk.shared.http(method, endpoint + path, body: body, contactToken: token, timeout: 5)
        let name = path.hasPrefix("/direct") ? "direct" : String(path.dropFirst())
        if method == "POST" {
            DirectLog.log("POST \(name) → \(response.map { String($0.0) } ?? "error")")
        } else if response?.0 != 200 {   // GET 每 1.5 秒一次，只記失敗
            DirectLog.log("GET \(name) → \(response.map { String($0.0) } ?? "error")", every: 10, key: "get" + name)
        }
        return response?.0 == 200 ? response?.1 : nil
    }

    /// 送一則直連信令；主機忙（429 等）時隔 0.8 秒重送一次（跟 Android 一樣）。
    private func postSignal(_ signal: [String: Any], to peer: String, session: String) async {
        let body: [String: Any] = ["to": peer, "sid": session, "signal": signal]
        func once() async -> Int {
            (try? await RemoteTalk.shared.http("POST", endpoint + "/direct", body: body, contactToken: token, timeout: 5))?.0 ?? 0
        }
        var code = await once()
        if code != 200, polling != nil, links[peer]?.session == session {
            try? await Task.sleep(nanoseconds: 800_000_000)
            code = await once()
        }
        let type = signal["type"] as? String ?? "?"
        if code != 200 || type != "cand" { DirectLog.log("POST signal \(type) sid=\(DirectLog.short(session)) → \(code == 0 ? "error" : String(code))") }
    }

    /// 有照片正在傳或正在收。
    var busy: Bool { !incoming.isEmpty || !transmissions.isEmpty || !readyPhotos.isEmpty || !relayBusy.isEmpty }
    private var grace: Task<Void, Never>?
    /// 還在寬限期（照片傳到一半）的直連，照群組記；又打開同一個聊天室時沿用，免得兩個連線分走同一批信令。
    private static var lingering = [String: ChatDirect]()
    static func reclaim(_ key: String) -> ChatDirect? { lingering.removeValue(forKey: key) }
    private var backgroundTask: UIBackgroundTaskIdentifier = .invalid

    /// 離開聊天室或切到背景：有照片在傳就先留著直連（最多 60 秒；iOS 背景時間通常只給約 30 秒），傳完再關。
    func stopWhenIdle() {
        // 視訊中離開聊天室或切背景：不掛斷，直連留著（視訊結束時 leaveVideo 再收）
        if localVideo != nil, polling != nil {
            if Self.lingering[group.key] !== self { DirectLog.log("session kept for video") }
            Self.lingering[group.key] = self
            return
        }
        guard busy, polling != nil else { stop(); return }
        guard grace == nil else { return }
        DirectLog.log("session kept for in-flight photo")
        Self.lingering[group.key] = self
        if backgroundTask == .invalid {
            backgroundTask = UIApplication.shared.beginBackgroundTask(withName: "chat-photo") { [weak self] in
                Task { @MainActor in
                    DirectLog.log("session closed: background time expired")
                    self?.stop()
                }
            }
        }
        grace = Task { [weak self] in
            let until = Date().addingTimeInterval(60)
            while let self, !Task.isCancelled, self.busy, Date() < until {
                try? await Task.sleep(nanoseconds: 2_000_000_000)
            }
            guard let self, !Task.isCancelled else { return }
            DirectLog.log("session closed after background grace")
            self.stop()
        }
    }

    private func endGrace() {
        grace?.cancel()
        grace = nil
        if Self.lingering[group.key] === self { Self.lingering.removeValue(forKey: group.key) }
        if backgroundTask != .invalid {
            UIApplication.shared.endBackgroundTask(backgroundTask)
            backgroundTask = .invalid
        }
    }

    func start() {
        if grace != nil { DirectLog.log("session reused (grace cancelled)") }
        endGrace()
        guard polling == nil else { return }
        polling = Task { [weak self] in
            while !Task.isCancelled {
                guard let self else { return }
                let result = await request("GET", path: relayAllowed ? "/direct?relay=1" : "/direct")
                guard !Task.isCancelled else { return }
                if let signals = result?["signals"] as? [[String: Any]] {
                    supported = true
                    stunPort = result?["stun_port"] as? Int ?? 0
                    if relayAllowed, let result, let data = try? JSONSerialization.data(withJSONObject: result),
                       let text = String(data: data, encoding: .utf8) {
                        relay = linkPolicy.relayFromPoll(response: text)
                    } else {
                        relay = nil
                    }
                    if let statuses = result?["photo_status"] as? [[String: Any]] { applyPhotoStatuses(statuses) }
                    for row in result?["relay_photos"] as? [[String: Any]] ?? [] {
                        if let from = row["from"] as? String, let photo = row["photo"] as? String { receiveRelayPhoto(sender: from, photo: photo) }
                    }
                    for row in result?["relay_acks"] as? [[String: Any]] ?? [] {
                        if let to = row["to"] as? String, let photo = row["photo"] as? String, peers.contains(to),
                           limits.validPhotoId(id: photo) { markDelivered(photo, peer: to) }
                    }
                    signals.forEach(receiveSignal)
                    if incomingPhoto == nil {
                        for photo in ChatNotifications.shared.takeOutgoingRequests(for: group.key) { retryPhoto(photo) }
                        for (photo, sender) in ChatNotifications.shared.requests(for: group.key) { fetchPhoto(sender: sender, photo: photo) }
                        sendPendingPhotos()
                        sendPendingSpots()
                        refreshVideo()
                    }
                }

                try? await Task.sleep(nanoseconds: supported ? 1_500_000_000 : 8_000_000_000)
            }
        }
    }

    func stop() {
        endGrace()
        stopLocation()
        leaveVideo("session stopped")
        remoteTracks.removeAll()
        joinedPeers.removeAll()
        invitedToVideo = false
        polling?.cancel()
        polling = nil
        supported = false
        links.values.forEach { $0.connection.close() }
        links.removeAll()
        earlyICE.removeAll()
        incoming.removeAll()
        transmissions.removeAll()
        readyPhotos.removeAll()
        for key in peerShares.values { finishShare(key) }
        peerShares.removeAll()
        wakes.removeAll()
    }

    private func receiveSignal(_ item: [String: Any]) {
        guard let peer = item["from"] as? String, peers.contains(peer),
              let session = item["sid"] as? String, !session.isEmpty,
              let signal = item["signal"] as? [String: Any] else { return }
        if let incomingSender, incomingSender != peer { return }
        DirectLog.log("got signal \(signal["type"] as? String ?? "?") sid=\(DirectLog.short(session)) from=\(DirectLog.short(peer))\(links[peer]?.session == session ? "" : " (new sid)")")
        if let link = links[peer], link.session == session {
            link.connection.onSignal(signal)
        } else if signal["type"] as? String == "offer" {
            if let current = links[peer], !linkPolicy.acceptsOffer(
                self: id, peer: peer, offering: current.offering, open: current.connection.open,
                failed: current.connection.iceFailed, ageMs: current.ageMs
            ) { DirectLog.log("offer ignored sid=\(DirectLog.short(session)) (keep current link)"); return }
            close(peer)
            if let conn = open(peer, session: session, offerer: false) {
                conn.onSignal(signal)
                earlyICE.removeValue(forKey: peer + session)?.forEach(conn.onSignal)
            }
        } else if signal["type"] as? String == "cand" {
            let key = peer + session
            if earlyICE[key] == nil && earlyICE.count >= 8 { DirectLog.log("early cand dropped sid=\(DirectLog.short(session))"); return }
            if earlyICE[key, default: []].count < 32 { earlyICE[key, default: []].append(signal) }
        }
    }

    private func connect(_ peer: String) {
        guard supported, peers.contains(peer) else { return }
        if let current = links[peer], !linkPolicy.canReplace(
            open: current.connection.open, failed: current.connection.iceFailed, ageMs: current.ageMs
        ) { return }
        close(peer)
        _ = open(peer, session: Self.transferID(), offerer: true)
    }

    private func open(_ peer: String, session: String, offerer: Bool) -> TalkP2P? {
        DirectLog.log("attempt sid=\(DirectLog.short(session)) peer=\(DirectLog.short(peer)) offerer=\(offerer)")
        let tag = DirectLog.short(session)
        let connection = TalkP2P(peer: peer, offerer: offerer, stun: TalkP2P.stunURL(group.base, port: stunPort),
            sendSig: { [weak self] signal in
                Task { @MainActor in
                    guard let self, self.polling != nil, self.links[peer]?.session == session else { return }
                    await self.postSignal(signal, to: peer, session: session)
                }
            }, onLine: { _, _ in }, onState: { _ in }, onPacket: { [weak self] data in
                Task { @MainActor in
                    guard let self, self.polling != nil, self.links[peer]?.session == session,
                          let text = String(data: data, encoding: .utf8),
                          let packet = self.limits.decode(text: text) else { return }
                    self.receive(packet, peer: peer)
                }
            }, videoChat: videoAvailable, relay: relay, onVideo: { [weak self] track in
                Task { @MainActor in
                    guard let self, self.polling != nil, self.links[peer]?.session == session else { return }
                    self.remoteTracks[peer] = track
                    self.publishVideo()
                }
            }, diag: { DirectLog.log("[\(tag)] \($0)") })
        if let connection { links[peer] = Link(session: session, connection: connection, offering: offerer) }
        return connection
    }

    private func close(_ peer: String) {
        links.removeValue(forKey: peer)?.connection.close()
        remoteTracks.removeValue(forKey: peer)
        joinedPeers.removeValue(forKey: peer)
        publishVideo()
    }

    @discardableResult
    private func send(_ packet: DirectChatPacket, to peer: String) -> Bool {
        links[peer]?.connection.sendPacket(Data(packet.encode().utf8)) ?? false
    }

    private static func transferID() -> String { UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased() }

    func image(_ photo: Photo) -> UIImage? { photo.recalled == true ? nil : UIImage(contentsOfFile: photoURL(photo.id).path) }

    private func photoURL(_ id: String) -> URL { directory.appendingPathComponent(id + ".jpg") }

    private func save(_ photos: [Photo]) throws {
        try JSONEncoder().encode(photos).write(to: directory.appendingPathComponent("photos.json"), options: .atomic)
        self.photos = photos
    }

    func addPhoto(_ data: Data) {
        guard let jpeg = Self.jpeg(data, limit: Int(limits.MAX_PHOTO_BYTES)), !peers.isEmpty else {
            error = "無法傳送這張照片".tr; return
        }
        let photo = Photo(id: Self.transferID(), sender: id, pending: peers, created: Date(), deadline: Date().addingTimeInterval(Double(linkPolicy.PHOTO_SEND_MS) / 1000))
        do {
            try jpeg.write(to: photoURL(photo.id), options: .atomic)
            try save(photos + [photo])
            sendPendingPhotos()
        } catch { self.error = "無法傳送這張照片".tr }
    }

    private static func jpeg(_ data: Data, limit: Int) -> Data? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        for side in [1200, 900, 600, 400] {
            let options: [CFString: Any] = [kCGImageSourceCreateThumbnailFromImageAlways: true,
                kCGImageSourceCreateThumbnailWithTransform: true, kCGImageSourceThumbnailMaxPixelSize: side]
            guard let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary),
                  let jpeg = UIImage(cgImage: image).jpegData(compressionQuality: 0.76) else { continue }
            if jpeg.count <= limit { return jpeg }
        }
        return nil
    }

    private var readyPhotos = Set<String>()

    func requestPhoto(sender: String, photo: String) async {
        guard peers.contains(sender) else { return }
        _ = await request("POST", path: "/photo-request", body: ["from": sender, "photo": photo])
    }

    func fetchPhoto(sender: String, photo: String) {
        guard peers.contains(sender) else { return }
        connect(sender)
        let ok = send(DirectChatPacketPhotoFetch(id: photo), to: sender)
        DirectLog.log("photo fetch sent \(DirectLog.short(photo)) ok=\(ok)")
    }

    private func thumbnail(_ data: Data) -> String? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        let options: [CFString: Any] = [kCGImageSourceCreateThumbnailFromImageAlways: true,
                                      kCGImageSourceThumbnailMaxPixelSize: 64]
        guard let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary),
              let jpg = UIImage(cgImage: image).jpegData(compressionQuality: 0.45) else { return nil }
        let encoded = jpg.base64EncodedString()
        return encoded.count <= Int(limits.PREVIEW_BASE64_LIMIT) ? encoded : nil
    }

    private func sendPendingPhotos() {
        guard supported else { return }
        let size = Int(limits.CHUNK_BYTES)
        for photo in photos where photo.cancelled != true && photo.recalled != true && !photo.pending.isEmpty && (photo.deadline ?? .distantPast) > Date() {
            guard let data = try? Data(contentsOf: photoURL(photo.id)), !data.isEmpty else { continue }
            for peer in photo.eligiblePeers {
                let wake = photo.id + peer
                if wakes.insert(wake).inserted {
                    var body: [String: Any] = ["to": peer, "photo": photo.id, "offer": true]
                    if let preview = thumbnail(data) { body["preview"] = preview }
                    Task {
                        let result = await request("POST", path: "/photo-wake", body: body)
                        DirectLog.log("photo wake \(DirectLog.short(photo.id)) offered=\(result?["offered"] as? Bool == true)")
                        if result?["offered"] as? Bool == true,
                           let i = photos.firstIndex(where: { $0.id == photo.id && $0.sender == id }) {
                            var updated = photos
                            updated[i].offersSent = (updated[i].offersSent ?? []).union([peer])
                            try? save(updated)
                        }
                    }
                }
                connect(peer)
                let attempt = peer + photo.id
                guard links[peer]?.connection.open == true else {
                    DirectLog.log("photo \(DirectLog.short(photo.id)) waiting: link to \(DirectLog.short(peer)) not open", every: 10, key: "wait" + attempt)
                    readyPhotos.remove(attempt)
                    // 直連 10 秒還沒通 → 用收件人裝置公鑰加密，交給主機轉送（跟 Android RELAY_AFTER_MS 一樣）
                    let started = relayWaitStarted[attempt] ?? Date()
                    relayWaitStarted[attempt] = started
                    if Date().timeIntervalSince(started) >= Self.relayAfter, !relayed.contains(attempt), relayBusy.insert(attempt).inserted {
                        Task { await relayPhoto(photo.id, data: data, peer: peer); relayBusy.remove(attempt) }
                    }
                    continue
                }
                relayWaitStarted.removeValue(forKey: attempt)
                guard readyPhotos.contains(attempt) else {
                    let ok = send(DirectChatPacketPhotoOffer(id: photo.id, preview: thumbnail(data)), to: peer)
                    DirectLog.log("photo offer sent \(DirectLog.short(photo.id)) to=\(DirectLog.short(peer)) ok=\(ok)", every: 10, key: "offer" + attempt)
                    continue
                }
                // 通道開著、對方也要了，但 25 秒還沒 ack → 也走中繼（直連照樣重試；跟 Android STUCK_RELAY_MS 一樣）
                let stuck = stuckSince[attempt] ?? Date()
                stuckSince[attempt] = stuck
                if Date().timeIntervalSince(stuck) >= Self.stuckRelay, !relayed.contains(attempt), relayBusy.insert(attempt).inserted {
                    DirectLog.log("photo \(DirectLog.short(photo.id)) not acked after \(Int(Date().timeIntervalSince(stuck)))s on open link: relay")
                    Task { await relayPhoto(photo.id, data: data, peer: peer); relayBusy.remove(attempt) }
                }
                if let sent = transmissions[attempt], Date().timeIntervalSince(sent) < 8 { continue }
                let count = (data.count + size - 1) / size
                guard count <= Int(limits.MAX_CHUNKS) else { DirectLog.log("photo \(DirectLog.short(photo.id)) too many chunks \(count)"); continue }
                transmissions[attempt] = Date()
                var sent = 0
                for index in 0..<count {
                    let slice = data[(index * size)..<min((index + 1) * size, data.count)]
                    if !send(DirectChatPacketPhoto(id: photo.id, index: Int32(index), count: Int32(count),
                                                     base64: slice.base64EncodedString()), to: peer) { break }
                    sent += 1
                }
                DirectLog.log("photo chunks sent \(DirectLog.short(photo.id)) to=\(DirectLog.short(peer)) \(sent)/\(count) bytes=\(data.count)")
            }
        }
    }

    func photoRecipientNames(_ peers: Set<String>) -> String {
        peers.sorted().map { peer in group.members.first(where: { $0.id == peer })?.name ?? "成員".tr }.joined(separator: "、")
    }

    private func applyPhotoStatuses(_ statuses: [[String: Any]]) {
        var updated = photos
        for row in statuses {
            guard let peer = row["to"] as? String, let photo = row["photo"] as? String,
                  let i = updated.firstIndex(where: { $0.id == photo && $0.sender == id && $0.pending.contains(peer) }) else { continue }
            if row["preview"] as? Bool == true { updated[i].previewsReceived = (updated[i].previewsReceived ?? []).union([peer]) }
            if let next = row["decision"] as? String, ["requested", "paused", "declined"].contains(next) {
                let prior = updated[i].decisions?[peer]
                var decisions = updated[i].decisions ?? [:]
                decisions[peer] = next
                updated[i].decisions = decisions
                if next == "paused" || next == "declined" { readyPhotos.remove(peer + photo) }
                if next == "requested" && prior == "paused" {
                    updated[i].deadline = Date().addingTimeInterval(Double(linkPolicy.PHOTO_SEND_MS) / 1000)
                }
            }
        }
        if zip(updated, photos).contains(where: { a, b in a.previewsReceived != b.previewsReceived || a.decisions != b.decisions }) {
            try? save(updated)
        }
    }

    private func receive(_ packet: DirectChatPacket, peer: String) {
        if let incomingPhoto {
            guard peer == incomingSender,
                  (packet as? DirectChatPacketPhoto)?.id == incomingPhoto ||
                  (packet as? DirectChatPacketPhotoOffer)?.id == incomingPhoto else { return }
        }
        switch packet {
        case let ack as DirectChatPacketAck:
            DirectLog.log("photo ack received \(DirectLog.short(ack.id)) from=\(DirectLog.short(peer))")
            markDelivered(ack.id, peer: peer)
        case let offer as DirectChatPacketPhotoOffer:
            DirectLog.log("photo offer received \(DirectLog.short(offer.id)) from=\(DirectLog.short(peer)) preview=\(offer.preview != nil)")
            ChatNotifications.shared.photoOffer(group.key, sender: peer, photo: offer.id, preview: offer.preview)
            if ChatNotifications.shared.photoAllowed(group.key, sender: peer, photo: offer.id) {
                let ok = send(DirectChatPacketPhotoReady(id: offer.id), to: peer)
                DirectLog.log("photo ready sent \(DirectLog.short(offer.id)) ok=\(ok)")
            }
        case let ready as DirectChatPacketPhotoReady:
            DirectLog.log("photo ready received \(DirectLog.short(ready.id)) from=\(DirectLog.short(peer))")
            if photos.contains(where: { $0.id == ready.id && $0.sender == id && $0.pending.contains(peer) && $0.cancelled != true && $0.recalled != true }) {
                readyPhotos.insert(peer + ready.id)
            }
        case let fetch as DirectChatPacketPhotoFetch:
            DirectLog.log("photo fetch received \(DirectLog.short(fetch.id)) from=\(DirectLog.short(peer))")
            if let row = photos.first(where: { $0.id == fetch.id && $0.sender == id && $0.pending.contains(peer) }),
               (row.deadline ?? .distantPast) <= Date() { retryPhoto(fetch.id) }
        case let photo as DirectChatPacketPhoto:
            if ChatNotifications.shared.photoAllowed(group.key, sender: peer, photo: photo.id) {
                receivePhoto(photo, peer: peer)
            }
        case let spot as DirectChatPacketSpot:
            if let existing = positions[spot.id] {
                if existing.sender == peer { send(DirectChatPacketSpotAck(id: spot.id), to: peer) }
                return
            }
            let now = Date()
            let row = Position(id: spot.id, sender: peer, latitude: spot.latitude, longitude: spot.longitude,
                               created: now, measuredAt: spot.measuredAt, stale: now, expires: nil)
            if savePosition(row) { send(DirectChatPacketSpotAck(id: spot.id), to: peer) }
        case let ack as DirectChatPacketSpotAck:
            if var row = positions[ack.id], row.sender == id, row.pending.remove(peer) != nil {
                _ = savePosition(row)
            }
        case let position as DirectChatPacketPosition:
            let key = position.session ?? peerShares[peer] ?? Self.transferID()
            if let old = positions[key], old.sender != peer || old.measuredAt >= position.measuredAt { return }
            if let old = peerShares[peer], old != key { finishShare(old) }
            let now = Date()
            let row = Position(id: key, sender: peer, latitude: position.latitude, longitude: position.longitude,
                               created: positions[key]?.created ?? now, measuredAt: position.measuredAt,
                               stale: now.addingTimeInterval(Double(limits.STALE_MS) / 1000),
                               expires: now.addingTimeInterval(Double(position.remainingMs) / 1000))
            if savePosition(row) { peerShares[peer] = key }
        case is DirectChatPacketStopLocation:
            if let key = peerShares.removeValue(forKey: peer) { finishShare(key) }
        case is DirectChatPacketJoinVideo where videoAvailable:
            // 我剛掛斷（5 秒內）：對方掛斷前送的 JoinVideo 晚到，不能當成新邀請（iPad 回報 2026-12-08：掛斷後又跳「邀請視訊」）
            if localVideo == nil, let left = leftVideoAt, Date().timeIntervalSince(left) < 5 { return }
            if joinedPeers[peer] == nil { DirectLog.log("video join from \(DirectLog.short(peer))") }
            joinedPeers[peer] = Date()
            if localVideo != nil { peerJoinedThisVideo = true; lastPeerVideo = Date() }
            publishVideo()
        case is DirectChatPacketLeaveVideo:
            if joinedPeers.removeValue(forKey: peer) != nil { DirectLog.log("video leave from \(DirectLog.short(peer))") }
            // 一對一：對方按了離開，我這邊也結束（使用者 2026-12-07）；三人時留著等其他人
            if peers.count == 1, localVideo != nil { DirectLog.log("video leave from \(DirectLog.short(peer)): 1:1, leaving too"); leaveVideo("peer left (1:1)"); return }
            publishVideo()
        case let packet as DirectChatPacketBoard:
            board.receive(peer, packet.event)
        case let packet as DirectChatPacketCaption:
            if localVideo != nil, joinedPeers[peer] != nil { captions.receive(peer, packet) }
        case let reaction as DirectChatPacketReaction:
            // 只在我自己視訊中、對方也在視訊裡才收；同一個 nonce 只顯示一次（跟 Android 1.1.433 一樣）
            guard localVideo != nil, joinedPeers[peer] != nil, seenReactions.insert(reaction.nonce).inserted else { return }
            showReaction(reaction.id, from: peer)
        default: break
        }
    }

    // MARK: - 視訊第二批：定格圈選、一起看照片、字幕（Android 1.1.443）

    lazy var board = VideoBoard(direct: self)
    lazy var captions = VideoCaptions(direct: self)
    /// 視訊裡的人（7 秒內收到 JoinVideo）
    var videoPeers: Set<String> { Set(joinedPeers.keys) }
    /// 直連通著時的連線 id（換了＝重連，沒 ack 的要重送）
    func linkSession(_ peer: String) -> String? { links[peer].flatMap { $0.connection.open ? $0.session : nil } }
    func sendBoard(_ event: VideoBoardEvent, to peer: String) -> Bool { send(DirectChatPacketBoard(event: event), to: peer) }
    func sendCaption(_ caption: DirectChatPacketCaption) { for peer in joinedPeers.keys { send(caption, to: peer) } }
    static func boardJPEG(_ data: Data, limit: Int) -> Data? { jpeg(data, limit: limit) }

    // MARK: - 視訊快捷反應（Android 1.1.433）

    struct ShownReaction: Identifiable, Equatable {
        let id: String       // nonce
        let name: String
        let text: String
        let emoji: Bool
    }
    /// 畫面上方的反應（最多 3 則、3 秒淡出；視訊結束就清掉）
    @Published private(set) var reactions: [ShownReaction] = []
    private var seenReactions = Set<String>()

    /// 送給視訊裡的每個人；不進聊天記錄
    func sendReaction(_ reaction: String) {
        guard localVideo != nil, VideoReactions.shared.ids.contains(reaction) else { return }
        let nonce = Self.transferID()
        seenReactions.insert(nonce)
        let packet = DirectChatPacketReaction(id: reaction, nonce: nonce)
        let sent = peers.filter { send(packet, to: $0) }.count
        DirectLog.log("video reaction \(reaction) sent to \(sent)")
    }

    private func showReaction(_ reaction: String, from peer: String) {
        let lang = TranslateLangs.source
        let shown = ShownReaction(id: UUID().uuidString, name: photoRecipientNames([peer]),
                                  text: VideoReactions.shared.label(id: reaction, lang: lang),
                                  emoji: VideoReactions.shared.isEmoji(id: reaction))
        DirectLog.log("video reaction \(reaction) from \(DirectLog.short(peer))")
        reactions = Array((reactions + [shown]).suffix(3))
        DispatchQueue.main.asyncAfter(deadline: .now() + 3) { [weak self] in
            self?.reactions.removeAll { $0.id == shown.id }
        }
    }

    private func receivePhoto(_ packet: DirectChatPacketPhoto, peer: String) {
        if let existing = photos.first(where: { $0.id == packet.id && $0.sender == peer }) {
            if existing.sender == peer { acknowledgePhoto(packet.id, peer: peer) }
            return
        }
        let key = peer + packet.id
        guard let part = Data(base64Encoded: packet.base64), part.count <= Int(limits.CHUNK_BYTES),
              incoming[key] != nil || incoming.count < 8 else { DirectLog.log("photo chunk rejected \(DirectLog.short(packet.id)) #\(packet.index)"); return }
        if incoming[key] == nil { DirectLog.log("photo chunks arriving \(DirectLog.short(packet.id)) from=\(DirectLog.short(peer)) count=\(packet.count)") }
        var parts = incoming[key] ?? Array(repeating: nil, count: Int(packet.count))
        guard parts.count == Int(packet.count) else { DirectLog.log("photo chunk count mismatch \(DirectLog.short(packet.id))"); incoming.removeValue(forKey: key); return }
        parts[Int(packet.index)] = part
        let filled = parts.compactMap { $0 }
        guard filled.count == parts.count else { incoming[key] = parts; return }
        incoming.removeValue(forKey: key)
        let combined = filled.reduce(into: Data()) { $0.append($1) }
        guard storeReceived(combined, id: packet.id, sender: peer) else { return }
        DirectLog.log("photo complete \(DirectLog.short(packet.id)) bytes=\(combined.count)")
        acknowledgePhoto(packet.id, peer: peer)
    }

    /// 收到的照片（直連或中繼）：確認是圖片、存起來、通知。
    private func storeReceived(_ data: Data, id photo: String, sender: String) -> Bool {
        guard let jpeg = Self.jpeg(data, limit: Int(limits.MAX_PHOTO_BYTES)) else {
            DirectLog.log("photo decode failed \(DirectLog.short(photo))"); return false
        }
        do {
            try jpeg.write(to: photoURL(photo), options: .atomic)
            try save(photos + [Photo(id: photo, sender: sender, pending: [], created: Date())])
            ChatNotifications.shared.receivedPhoto(groupKey: group.key, sender: sender, id: photo)
            return true
        } catch { self.error = "無法儲存照片".tr; return false }
    }

    /// 收件人收到了（直連 ack，或從主機中繼取走）。
    private func markDelivered(_ photo: String, peer: String) {
        guard let index = photos.firstIndex(where: { $0.id == photo && $0.sender == id && $0.pending.contains(peer) }) else { return }
        var updated = photos
        updated[index].pending.remove(peer)
        updated[index].delivered = (updated[index].delivered ?? []).union([peer])
        try? save(updated)
        let attempt = peer + photo
        transmissions.removeValue(forKey: attempt)
        readyPhotos.remove(attempt)
        relayed.remove(attempt)
        relayWaitStarted.removeValue(forKey: attempt)
        stuckSince.removeValue(forKey: attempt)
    }

    // ---------- 照片中繼（直連不通時；照片已用收件人裝置公鑰加密，主機看不懂） ----------
    private static let relayAfter: TimeInterval = 10
    private static let stuckRelay: TimeInterval = 25
    private var stuckSince = [String: Date]()
    private var relayWaitStarted = [String: Date]()
    private var relayed = Set<String>()
    private var relayBusy = Set<String>()
    private var memberKeys = [String: String]()
    private var memberKeysAt = Date.distantPast

    /// 成員的裝置公鑰（60 秒內用快取）。
    private func memberKey(_ peer: String) async -> Data? {
        if memberKeys[peer] == nil || Date().timeIntervalSince(memberKeysAt) > 60,
           let keys = await request("GET", path: "/keys")?["keys"] as? [String: String] {
            memberKeys = keys
            memberKeysAt = Date()
        }
        return memberKeys[peer].flatMap { Data(base64Encoded: $0) }
    }

    /// 主機中繼用的原始位元組請求（POST 密文要帶 X-To／X-Photo，RemoteTalk.http 不能帶自訂標頭）。
    private func relayRequest(_ method: String, path: String, headers: [String: String] = [:], body: Data? = nil) async -> (Int, Data) {
        guard let url = URL(string: endpoint + path) else { return (0, Data()) }
        var r = URLRequest(url: url, timeoutInterval: 30)
        r.httpMethod = method
        r.setValue(token, forHTTPHeaderField: "X-Contact-Token")
        if body != nil { r.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type") }
        headers.forEach { r.setValue($0.value, forHTTPHeaderField: $0.key) }
        r.httpBody = body
        guard let (data, response) = try? await URLSession.shared.data(for: r) else { return (0, Data()) }
        return ((response as? HTTPURLResponse)?.statusCode ?? 0, data)
    }

    private func relayPhoto(_ photo: String, data: Data, peer: String) async {
        guard let pk = await memberKey(peer) else {
            DirectLog.log("relay skipped \(DirectLog.short(photo)): peer has no device key", every: 30, key: "nokey" + peer); return
        }
        guard let sealed = try? PhotoSeal.seal(recipientPub: pk, photo: photo, jpeg: data) else {
            DirectLog.log("relay seal failed \(DirectLog.short(photo))"); return
        }
        let code = await relayRequest("POST", path: "/relay", headers: ["X-To": peer, "X-Photo": photo], body: sealed).0
        DirectLog.log("relay put \(DirectLog.short(photo)) \(sealed.count) bytes -> \(code)")
        if code == 200 { relayed.insert(peer + photo) }
    }

    /// 主機上有別人加密給我的照片：允許自動接收（或我按了下載）就取下來、解開、存起來，回 ack 讓主機刪掉。
    private func receiveRelayPhoto(sender: String, photo: String) {
        guard peers.contains(sender), limits.validPhotoId(id: photo) else { return }
        if let incomingPhoto, incomingPhoto != photo || incomingSender != sender { return }
        if photos.contains(where: { $0.id == photo && $0.sender == sender }) {
            Task { await relayAck(sender: sender, photo: photo) }
            return
        }
        let key = sender + photo
        guard ChatNotifications.shared.photoAllowed(group.key, sender: sender, photo: photo), relayBusy.insert(key).inserted else { return }
        Task {
            defer { relayBusy.remove(key) }
            let (code, blob) = await relayRequest("GET", path: "/relay?from=" + (sender.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? sender) + "&photo=" + photo)
            guard code == 200 else { DirectLog.log("relay get \(DirectLog.short(photo)) -> \(code)"); return }
            guard let jpeg = try? PhotoSeal.open(blob, photo: photo, with: PhotoSeal.deviceKey()) else {
                DirectLog.log("relay open failed \(DirectLog.short(photo))"); return
            }
            guard !photos.contains(where: { $0.id == photo && $0.sender == sender }),
                  storeReceived(jpeg, id: photo, sender: sender) else { return }
            await relayAck(sender: sender, photo: photo)
            DirectLog.log("relay photo complete \(DirectLog.short(photo)) \(jpeg.count) bytes")
        }
    }

    private func relayAck(sender: String, photo: String) async {
        _ = await request("POST", path: "/relay-ack", body: ["from": sender, "photo": photo])
        if incomingPhoto == photo { photoReceiptSent = true }
    }

    private func acknowledgePhoto(_ id: String, peer: String) {
        let ok = send(DirectChatPacketAck(id: id), to: peer)
        DirectLog.log("photo ack sent \(DirectLog.short(id)) ok=\(ok)")
        if ok, incomingPhoto == id { photoReceiptSent = true }
    }

    var groupKey: String { group.key }

    /// 跟對方的直連通了沒（通了還沒收到 JoinVideo＝對方已經不在視訊）
    var videoLinkOpen: Bool { links.values.contains { $0.connection.open } }

    /// 正在邀請我的人（7 秒內有收到 JoinVideo）
    var videoInviters: Set<String> { Set(joinedPeers.keys) }

    func joinVideo() async {
        guard !capturing, localVideo == nil else { return }
        // 另一個聊天室還在視訊（縮在小視窗）：先結束那個，同時只有一個視訊
        if let other = ChatVideo.shared.direct, other !== self { other.leaveVideo("another video started") }
        // 開不了要講原因（iPad 回報：按了「加入視訊」沒反應）
        guard supported, videoAvailable,
              !PhoneRecorder.shared.isRecording, !RemoteTalk.shared.connected, !RemoteTalk.shared.busy else {
            DirectLog.log("join video refused supported=\(supported) available=\(videoAvailable) recording=\(PhoneRecorder.shared.isRecording) call=\(RemoteTalk.shared.connected)/\(RemoteTalk.shared.busy)")
            error = "無法開啟視訊".tr
            return
        }
        capturing = true
        defer { capturing = false }
        let cameraAllowed = await AVCaptureDevice.requestAccess(for: .video)
        let micAllowed = await AVCaptureDevice.requestAccess(for: .audio)
        guard cameraAllowed, micAllowed, polling != nil, UIApplication.shared.applicationState == .active,
              !PhoneRecorder.shared.isRecording, !RemoteTalk.shared.connected, !RemoteTalk.shared.busy,
              let device = RTCCameraVideoCapturer.captureDevices().first(where: { $0.position == .front })
                ?? RTCCameraVideoCapturer.captureDevices().first,
              let format = Self.format(for: device) else {
            DirectLog.log("join video failed (permission, camera or app not active)")
            error = "無法開啟視訊".tr
            return
        }
        let session = AVAudioSession.sharedInstance()
        previousAudio = (session.category, session.mode, session.categoryOptions)
        do {
            try session.setCategory(.playAndRecord, mode: .videoChat, options: [.defaultToSpeaker, .allowBluetoothHFP])
            try session.setActive(true)
            VideoAudioRoute.shared.start()   // 預設有耳機用耳機、不然擴音；使用者可在視訊畫面換
        } catch {
            leaveVideo("audio session failed")
            self.error = "無法開啟視訊".tr
            return
        }
        let factory = TalkP2P.factory
        let source = factory.videoSource()
        let camera = RTCCameraVideoCapturer(delegate: source)
        self.camera = camera
        // iPad 視窗模式（台前調度、分割畫面）系統會中斷相機 → 對方看得到、自己沒畫面（使用者 2026-12-08）。
        // 有支援就打開多工相機；中斷、恢復都記 log
        let captureSession = camera.captureSession
        if captureSession.isMultitaskingCameraAccessSupported { captureSession.isMultitaskingCameraAccessEnabled = true }
        DirectLog.log("camera \(device.position == .back ? "back" : "front") multitasking supported=\(captureSession.isMultitaskingCameraAccessSupported)")
        Self.watchCameraInterruptions()
        let fps = Self.fps(format)
        frontCamera = device.position != .back
        let started = await withCheckedContinuation { (continuation: CheckedContinuation<Bool, Never>) in
            camera.startCapture(with: device, format: format, fps: fps) { error in
                continuation.resume(returning: error == nil)
            }
        }
        guard self.camera === camera, polling != nil, started else {
            if self.camera === camera { self.error = "無法開啟視訊".tr; leaveVideo("camera failed") }
            return
        }
        let audio = factory.audioSource(with: RTCMediaConstraints(mandatoryConstraints: nil, optionalConstraints: nil))
        RTCAudioSession.sharedInstance().isAudioEnabled = true
        VideoAudioDevice.shared.setEnabled(true)
        DirectLog.log("audio on (joined video)")
        localAudio = factory.audioTrack(with: audio, trackId: "dylan-chat-mic")
        micMuted = false
        videoStartedAt = Date()
        peerJoinedThisVideo = !joinedPeers.isEmpty
        lastPeerVideo = peerJoinedThisVideo ? Date() : nil
        localVideo = factory.videoTrack(with: source, trackId: "dylan-chat-camera")
        ChatVideo.shared.started(self)
        refreshVideo()
    }

    private static var watchingCamera = false
    private static func watchCameraInterruptions() {
        guard !watchingCamera else { return }
        watchingCamera = true
        let center = NotificationCenter.default
        center.addObserver(forName: .AVCaptureSessionWasInterrupted, object: nil, queue: .main) { note in
            let raw = note.userInfo?[AVCaptureSessionInterruptionReasonKey] as? Int ?? -1
            let reason: String = switch AVCaptureSession.InterruptionReason(rawValue: raw) {
            case .videoDeviceNotAvailableWithMultipleForegroundApps: "multiple foreground apps"
            case .videoDeviceNotAvailableInBackground: "background"
            case .videoDeviceInUseByAnotherClient: "in use by another app"
            case .audioDeviceInUseByAnotherClient: "audio in use"
            case .videoDeviceNotAvailableDueToSystemPressure: "system pressure"
            default: "\(raw)"
            }
            DirectLog.log("camera interrupted: \(reason)")
        }
        center.addObserver(forName: .AVCaptureSessionInterruptionEnded, object: nil, queue: .main) { _ in
            DirectLog.log("camera interruption ended")
        }
        center.addObserver(forName: .AVCaptureSessionRuntimeError, object: nil, queue: .main) { note in
            DirectLog.log("camera error: \((note.userInfo?[AVCaptureSessionErrorKey] as? Error).map { "\($0)" } ?? "?")")
        }
    }

    private static func format(for device: AVCaptureDevice) -> AVCaptureDevice.Format? {
        RTCCameraVideoCapturer.supportedFormats(for: device).min(by: {
            abs(CMVideoFormatDescriptionGetDimensions($0.formatDescription).width - 640)
              < abs(CMVideoFormatDescriptionGetDimensions($1.formatDescription).width - 640)
        })
    }

    private static func fps(_ format: AVCaptureDevice.Format) -> Int {
        Int(min(15, format.videoSupportedFrameRateRanges.map(\.maxFrameRate).max() ?? 15))
    }

    /// 點自己的畫面：前後鏡頭互換（使用者 2026-12-08）；只有一顆鏡頭就不動
    func switchCamera() {
        guard localVideo != nil, let camera else { return }
        let want: AVCaptureDevice.Position = frontCamera ? .back : .front
        guard let device = RTCCameraVideoCapturer.captureDevices().first(where: { $0.position == want }),
              let format = Self.format(for: device) else { return }
        camera.startCapture(with: device, format: format, fps: Self.fps(format)) { [weak self] error in
            Task { @MainActor in
                guard let self, self.camera === camera else { return }
                if error == nil { self.frontCamera = want == .front }
                DirectLog.log("switch camera to \(want == .front ? "front" : "back") \(error == nil ? "ok" : "failed")")
            }
        }
    }

    /// 我先開視訊（不是加入別人的）：對話裡放一則「邀請視訊」，主機推播給對方。
    func sendVideoInvite() async {
        DirectLog.log("video invite posted")
        await TalkGroups.shared.sendVideoInvite(group)
    }

    /// why：寫進 direct_log（iPad 回報「接聽後自己掛掉」，要知道是誰叫的）
    func leaveVideo(_ why: String = "") {
        if localVideo != nil {
            DirectLog.log("leave video: \(why.isEmpty ? "?" : why)")
            let connected = peerJoinedThisVideo, g = group
            Task { await TalkGroups.shared.sendVideoEnd(g, connected: connected) }
            for peer in peers { send(DirectChatPacketLeaveVideo.shared, to: peer) }
            RTCAudioSession.sharedInstance().isAudioEnabled = false
            VideoAudioDevice.shared.setEnabled(false)
            DirectLog.log("audio off (left video)")
            // 對方是在我的視訊裡，不是在邀請我：清掉，不然 publishVideo 會把他們當成邀請跳提醒
            joinedPeers.removeAll()
            leftVideoAt = Date()
            ChatVideo.shared.ended(self)
            // 聊天室已經關了（視訊撐著直連）：視訊結束就把直連也收掉
            if Self.lingering[group.key] === self { Task { @MainActor [weak self] in self?.stopWhenIdle() } }
        }
        localVideo?.isEnabled = false
        localAudio?.isEnabled = false
        localVideo = nil
        localAudio = nil
        micMuted = false
        board.reset()
        captions.stop()
        reactions = []
        seenReactions.removeAll()
        videoStartedAt = nil
        peerJoinedThisVideo = false
        lastPeerVideo = nil
        camera?.stopCapture()
        camera = nil
        if previousAudio != nil { VideoAudioRoute.shared.stop() }
        if let (category, mode, options) = previousAudio {
            let session = AVAudioSession.sharedInstance()
            if session.mode == .videoChat || session.mode == .voiceChat { try? session.setCategory(category, mode: mode, options: options) }
        }
        previousAudio = nil
        publishVideo()
    }

    /// 拒絕視訊邀請（跟 Android 1.1.419 一樣）：送 LeaveVideo 給正在邀請的人，一對一時對方就結束
    func declineVideo() {
        guard localVideo == nil else { return }
        for peer in joinedPeers.keys { send(DirectChatPacketLeaveVideo.shared, to: peer) }
        DirectLog.log("video invite declined")
        declinedAt = Date()
        joinedPeers.removeAll()
        publishVideo()
    }

    /// 剛拒絕（1 分鐘內）：三人的群組別人還在視訊，不要一直再跳提醒
    private var declinedAt: Date?
    /// 上次我離開視訊的時間：5 秒內收到的 JoinVideo 是對方掛斷前送的，不算邀請
    private var leftVideoAt: Date?
    var recentlyDeclined: Bool { declinedAt.map { Date().timeIntervalSince($0) < 60 } ?? false }

    func toggleMute() {
        guard let localAudio else { return }
        micMuted.toggle()
        localAudio.isEnabled = !micMuted
    }

    private func refreshVideo() {
        joinedPeers = joinedPeers.filter { Date().timeIntervalSince($0.value) < 7 }
        if localVideo != nil {
            if PhoneRecorder.shared.isRecording || RemoteTalk.shared.connected || RemoteTalk.shared.busy {
                leaveVideo("recording or call")
                return
            }
            // 對方都不見了（15 秒沒收到 JoinVideo、也沒收到 LeaveVideo，例如對方 App 被關、斷線）→ 結束；
            // 比邀請的 7 秒長一點，網路短暫斷一下不會掛掉
            if peerJoinedThisVideo, let last = lastPeerVideo, Date().timeIntervalSince(last) > 15 {
                leaveVideo("peers gone (no JoinVideo for 15 s)")
                return
            }
            // 一直沒人加入 → 60 秒結束（iPad 回報：對方掛了，我這邊卡在等待畫面）
            if !peerJoinedThisVideo, let started = videoStartedAt, Date().timeIntervalSince(started) > 60 {
                leaveVideo("no answer in 60 s")
                return
            }
            for peer in peers {
                connect(peer)
                send(DirectChatPacketJoinVideo.shared, to: peer)
            }
        }
        publishVideo()
    }

    private func publishVideo() {
        let show = localVideo != nil
        for (peer, link) in links {
            if show, joinedPeers[peer] != nil, remoteTracks[peer] == nil, let track = link.connection.remoteVideoTrack {
                DirectLog.log("remote video track from transceiver (\(DirectLog.short(peer)))")
                remoteTracks[peer] = track
            }
            let enabled = show && joinedPeers[peer] != nil
            link.connection.setVideoMedia(audio: enabled ? localAudio : nil, video: enabled ? localVideo : nil)
        }
        let tracks = show ? remoteTracks.filter { joinedPeers[$0.key] != nil } : [:]
        if remoteVideos != tracks {
            DirectLog.log("showing \(tracks.count) remote video(s)")
            remoteVideos = tracks
        }
        let invite = !show && !joinedPeers.isEmpty
        if invitedToVideo != invite { invitedToVideo = invite }
    }

    func cancelPhoto(_ id: String) {
        guard let i = photos.firstIndex(where: { $0.id == id && $0.sender == self.id && !$0.pending.isEmpty }) else { return }
        var updated = photos
        updated[i].cancelled = true
        do { try save(updated) } catch { self.error = "無法儲存照片".tr }
    }

    func cancelSpot(_ id: String) {
        guard var row = positions[id], row.sender == self.id, !row.live, !row.pending.isEmpty else { return }
        row.cancelled = true
        _ = savePosition(row)
    }

    func syncPhotoRecalls(_ events: [TalkGroups.Msg]) {
        var updated = photos
        for event in events {
            guard let photo = event.recalledPhoto else { continue }
            if let i = updated.firstIndex(where: { $0.id == photo && $0.sender == event.from }) {
                updated[i].recalled = true
                updated[i].pending = []
            } else {
                updated.append(Photo(id: photo, sender: event.from, pending: [], recalled: true,
                                     created: Date(timeIntervalSince1970: Double(event.at) / 1000)))
            }
        }
        if updated.map({ $0.recalled }) != photos.map({ $0.recalled }) { try? save(updated) }
    }

    func canRecall(_ photo: Photo) -> Bool {
        photo.sender == id && photo.recalled != true && !photo.pending.isSuperset(of: peers)
    }

    func recallPhoto(_ photo: Photo) async {
        guard canRecall(photo) else { return }
        cancelPhoto(photo.id)
        await TalkGroups.shared.recall(group, photo: photo.id)
    }

    func retryPhoto(_ id: String) {
        guard let index = photos.firstIndex(where: { $0.id == id && $0.sender == self.id && $0.cancelled != true && $0.recalled != true && !$0.pending.isEmpty }) else { return }
        var updated = photos
        updated[index].deadline = Date().addingTimeInterval(Double(linkPolicy.PHOTO_SEND_MS) / 1000)
        for peer in updated[index].pending {
            transmissions.removeValue(forKey: peer + id)
            wakes.remove(id + peer)
            readyPhotos.remove(peer + id)
        }
        do { try save(updated); sendPendingPhotos() }
        catch { self.error = "無法儲存照片".tr }
    }

    func sendSpot() async {
        guard supported, !peers.isEmpty else { return }
        await GeoLocator.shared.askOnce()
        guard let fix = await GeoLocator.shared.current(timeout: 5), polling != nil else {
            error = "無法取得位置".tr; return
        }
        let now = Date()
        let row = Position(id: Self.transferID(), sender: id, latitude: fix.coordinate.latitude,
                           longitude: fix.coordinate.longitude, created: now,
                           measuredAt: Int64(now.timeIntervalSince1970 * 1000), stale: now,
                           expires: nil, pending: peers, deadline: now.addingTimeInterval(30),
                           accuracy: max(0, fix.horizontalAccuracy))
        if savePosition(row) { sendPendingSpots() }
    }

    func retrySpot(_ id: String) {
        guard var row = positions[id], row.sender == self.id, !row.live, row.cancelled != true, !row.pending.isEmpty else { return }
        row.deadline = Date().addingTimeInterval(30)
        if savePosition(row) { sendPendingSpots() }
    }

    /// 正在改經主機送的位置（不要重複送）
    private var spotsViaHost = Set<String>()
    /// 直連 8 秒沒回 → 改當一般聊天訊息經大D的主機送（跟 Android 1.1.424 一樣：對方沒開聊天室、在背景就不會接直連）
    private static let spotHostAfter: TimeInterval = 8

    private func sendPendingSpots() {
        for row in positions.values where !row.live && row.cancelled != true && !row.pending.isEmpty && (row.deadline ?? .distantPast) > Date() {
            // 這次嘗試開始 = deadline − 30 秒（sendSpot、retrySpot 都設 30 秒）
            if let deadline = row.deadline, Date() >= deadline.addingTimeInterval(-30 + Self.spotHostAfter),
               spotsViaHost.insert(row.id).inserted {
                Task { await sendSpotViaHost(row) }
            }
            let packet = DirectChatPacketSpot(id: row.id, latitude: row.latitude, longitude: row.longitude, measuredAt: row.measuredAt)
            for peer in row.pending {
                connect(peer)
                send(packet, to: peer)
            }
        }
    }

    private func sendSpotViaHost(_ row: Position) async {
        defer { spotsViaHost.remove(row.id) }
        var place: String?
        if let p = try? await CLGeocoder().reverseGeocodeLocation(CLLocation(latitude: row.latitude, longitude: row.longitude)).first {
            let n = GeoStore.placeName([p.administrativeArea, p.locality, p.subLocality, p.thoroughfare].compactMap { $0 })
            place = n.isEmpty ? p.name : n
        }
        // 送的途中直連 ack 了、使用者取消了 → 不用再送
        guard let current = positions[row.id], !current.pending.isEmpty, current.cancelled != true else { return }
        let ok = await TalkGroups.shared.sendLocationViaHost(group, lat: row.latitude, lon: row.longitude,
                                                            acc: row.accuracy ?? 0, place: place)
        DirectLog.log("spot \(DirectLog.short(row.id)) via host ok=\(ok) (direct link not answered)")
        guard ok else { return }
        var updated = positions
        updated.removeValue(forKey: row.id)   // 對話裡由主機那則取代
        do {
            try JSONEncoder().encode(updated).write(to: directory.appendingPathComponent("positions.json"), options: .atomic)
            positions = updated
        } catch {}
    }

    @discardableResult
    private func savePosition(_ row: Position) -> Bool {
        var updated = positions
        updated[row.id] = row
        do {
            try JSONEncoder().encode(updated).write(to: directory.appendingPathComponent("positions.json"), options: .atomic)
            positions = updated
            return true
        } catch { return false }
    }

    private func finishShare(_ id: String) {
        if var row = positions[id] { row.expires = min(row.expires ?? Date(), Date()); savePosition(row) }
    }

    func startLocation() {
        guard supported, location == nil else { return }
        location = Task { [weak self] in
            guard let self else { return }
            await GeoLocator.shared.askOnce()
            guard !Task.isCancelled else { return }
            guard let first = await GeoLocator.shared.current(timeout: 5), !Task.isCancelled else {
                if !Task.isCancelled { self.error = "無法取得位置".tr; self.stopLocation() }
                return
            }
            let deadline = Date().addingTimeInterval(Double(limits.SHARE_MS) / 1000)
            let share = Self.transferID()
            localShareID = share
            var nextFix: CLLocation? = first
            var last: CLLocation?
            var sentAt = Date.distantPast
            while !Task.isCancelled && Date() < deadline {
                let slot = await request("POST", path: "/location-slot", body: ["active": true])
                guard !Task.isCancelled else { return }
                guard slot?["active"] as? Bool == true else { error = "目前無法分享即時位置".tr; break }
                sharing = true
                peers.forEach(connect)
                if let fix = nextFix, !Task.isCancelled {
                    let now = Date()
                    let shouldPublish = last.map { fix.distance(from: $0) >= 20 || now.timeIntervalSince(sentAt) >= 30 } ?? true
                    if shouldPublish {
                        let remaining = min(limits.SHARE_MS, Int64(deadline.timeIntervalSince(now) * 1000))
                        if remaining > 0 {
                            let packet = DirectChatPacketPosition(latitude: fix.coordinate.latitude, longitude: fix.coordinate.longitude,
                                measuredAt: Int64(now.timeIntervalSince1970 * 1000), remainingMs: remaining, session: share)
                            let row = Position(id: share, sender: id, latitude: fix.coordinate.latitude,
                                               longitude: fix.coordinate.longitude, created: positions[share]?.created ?? now,
                                               measuredAt: packet.measuredAt, stale: deadline, expires: deadline)
                            savePosition(row)
                            let delivered = peers.map { send(packet, to: $0) }.contains(true)
                            if delivered { last = fix; sentAt = now }
                        }
                    }
                }
                try? await Task.sleep(nanoseconds: 10_000_000_000)
                if !Task.isCancelled { nextFix = await GeoLocator.shared.current(timeout: 5) }
            }
            if !Task.isCancelled { stopLocation() }
        }
    }

    func stopLocation() {
        guard location != nil else { return }
        location?.cancel()
        location = nil
        if let share = localShareID { finishShare(share) }
        localShareID = nil
        if sharing {
            sharing = false
            for peer in peers { send(DirectChatPacketStopLocation.shared, to: peer) }
            Task { _ = await request("POST", path: "/location-slot", body: ["active": false]) }
        }
    }
}

/// 聊天直連診斷記錄：Documents/direct_log.txt，最多 1500 行。
/// 只記 sid／id 前 8 碼、候選類型、狀態、回應碼；不記 IP、token、照片內容。Mac 用 devicectl 拿回來看。
enum DirectLog {
    private static let queue = DispatchQueue(label: "direct-log")
    private static let file = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("direct_log.txt")
    private static let clock: DateFormatter = {
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd'T'HH:mm:ss.SSSZ"; return f
    }()

    static func short(_ v: Any?) -> String { String(String(describing: v.map { "\($0)" } ?? "-").prefix(8)) }

    @MainActor private static var lastByKey = [String: Date]()
    /// 同一件事 every 秒內只記一次（照片 offer 每次輪詢都重送）。只在主執行緒呼叫。
    @MainActor static func log(_ m: String, every: TimeInterval, key: String) {
        let now = Date()
        if let last = lastByKey[key], now.timeIntervalSince(last) < every { return }
        lastByKey[key] = now
        if lastByKey.count > 200 { lastByKey = lastByKey.filter { now.timeIntervalSince($0.value) < 60 } }
        log(m)
    }

    static func log(_ m: String) {
        let line = clock.string(from: Date()) + " " + m
        queue.async {
            var text = (try? String(contentsOf: file, encoding: .utf8)) ?? ""
            text += line + "\n"
            let lines = text.split(separator: "\n", omittingEmptySubsequences: true)
            if lines.count > 1700 { text = lines.suffix(1500).joined(separator: "\n") + "\n" }
            try? text.write(to: file, atomically: true, encoding: .utf8)
        }
    }
}
