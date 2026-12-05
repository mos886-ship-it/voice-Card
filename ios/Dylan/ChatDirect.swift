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
    private var capturing = false
    private var camera: RTCCameraVideoCapturer?
    private var localAudio: RTCAudioTrack?
    private var previousAudio: (AVAudioSession.Category, AVAudioSession.Mode, AVAudioSession.CategoryOptions)?
    private var stunPort = 0
    private var relay: DirectChatRelay?
    private var relayAllowed: Bool { URL(string: group.base)?.scheme?.lowercased() == "https" }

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
        return response?.0 == 200 ? response?.1 : nil
    }

    func start() {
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
        stopLocation()
        leaveVideo()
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
        if let link = links[peer], link.session == session {
            link.connection.onSignal(signal)
        } else if signal["type"] as? String == "offer" {
            if let current = links[peer], !linkPolicy.acceptsOffer(
                self: id, peer: peer, offering: current.offering, open: current.connection.open,
                failed: current.connection.iceFailed, ageMs: current.ageMs
            ) { return }
            close(peer)
            if let conn = open(peer, session: session, offerer: false) {
                conn.onSignal(signal)
                earlyICE.removeValue(forKey: peer + session)?.forEach(conn.onSignal)
            }
        } else if signal["type"] as? String == "cand" {
            let key = peer + session
            if earlyICE[key] == nil && earlyICE.count >= 8 { return }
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
        let connection = TalkP2P(peer: peer, offerer: offerer, stun: TalkP2P.stunURL(group.base, port: stunPort),
            sendSig: { [weak self] signal in
                Task { @MainActor in
                    guard let self, self.polling != nil, self.links[peer]?.session == session else { return }
                    _ = await self.request("POST", path: "/direct", body: ["to": peer, "sid": session, "signal": signal])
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
            })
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
        send(DirectChatPacketPhotoFetch(id: photo), to: sender)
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
                    readyPhotos.remove(attempt)
                    continue
                }
                guard readyPhotos.contains(attempt) else {
                    send(DirectChatPacketPhotoOffer(id: photo.id, preview: thumbnail(data)), to: peer)
                    continue
                }
                if let sent = transmissions[attempt], Date().timeIntervalSince(sent) < 8 { continue }
                let count = (data.count + size - 1) / size
                guard count <= Int(limits.MAX_CHUNKS) else { continue }
                transmissions[attempt] = Date()
                for index in 0..<count {
                    let slice = data[(index * size)..<min((index + 1) * size, data.count)]
                    if !send(DirectChatPacketPhoto(id: photo.id, index: Int32(index), count: Int32(count),
                                                     base64: slice.base64EncodedString()), to: peer) { break }
                }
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
            guard let index = photos.firstIndex(where: { $0.id == ack.id && $0.sender == id && $0.pending.contains(peer) }) else { return }
            var updated = photos
            updated[index].pending.remove(peer)
            updated[index].delivered = (updated[index].delivered ?? []).union([peer])
            try? save(updated)
            transmissions.removeValue(forKey: peer + ack.id)
            readyPhotos.remove(peer + ack.id)
        case let offer as DirectChatPacketPhotoOffer:
            ChatNotifications.shared.photoOffer(group.key, sender: peer, photo: offer.id, preview: offer.preview)
            if ChatNotifications.shared.photoAllowed(group.key, sender: peer, photo: offer.id) {
                send(DirectChatPacketPhotoReady(id: offer.id), to: peer)
            }
        case let ready as DirectChatPacketPhotoReady:
            if photos.contains(where: { $0.id == ready.id && $0.sender == id && $0.pending.contains(peer) && $0.cancelled != true && $0.recalled != true }) {
                readyPhotos.insert(peer + ready.id)
            }
        case let fetch as DirectChatPacketPhotoFetch:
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
            joinedPeers[peer] = Date()
            publishVideo()
        case is DirectChatPacketLeaveVideo:
            joinedPeers.removeValue(forKey: peer)
            publishVideo()
        default: break
        }
    }

    private func receivePhoto(_ packet: DirectChatPacketPhoto, peer: String) {
        if let existing = photos.first(where: { $0.id == packet.id && $0.sender == peer }) {
            if existing.sender == peer { acknowledgePhoto(packet.id, peer: peer) }
            return
        }
        let key = peer + packet.id
        guard let part = Data(base64Encoded: packet.base64), part.count <= Int(limits.CHUNK_BYTES),
              incoming[key] != nil || incoming.count < 8 else { return }
        var parts = incoming[key] ?? Array(repeating: nil, count: Int(packet.count))
        guard parts.count == Int(packet.count) else { incoming.removeValue(forKey: key); return }
        parts[Int(packet.index)] = part
        let filled = parts.compactMap { $0 }
        guard filled.count == parts.count else { incoming[key] = parts; return }
        incoming.removeValue(forKey: key)
        let combined = filled.reduce(into: Data()) { $0.append($1) }
        guard let jpeg = Self.jpeg(combined, limit: Int(limits.MAX_PHOTO_BYTES)) else { return }
        do {
            try jpeg.write(to: photoURL(packet.id), options: .atomic)
            try save(photos + [Photo(id: packet.id, sender: peer, pending: [], created: Date())])
            acknowledgePhoto(packet.id, peer: peer)
            ChatNotifications.shared.receivedPhoto(groupKey: group.key, sender: peer, id: packet.id)
        } catch { self.error = "無法儲存照片".tr }
    }

    private func acknowledgePhoto(_ id: String, peer: String) {
        if send(DirectChatPacketAck(id: id), to: peer), incomingPhoto == id { photoReceiptSent = true }
    }

    func joinVideo() async {
        guard supported, videoAvailable, !capturing, localVideo == nil,
              !PhoneRecorder.shared.isRecording, !RemoteTalk.shared.connected, !RemoteTalk.shared.busy else { return }
        capturing = true
        defer { capturing = false }
        let cameraAllowed = await AVCaptureDevice.requestAccess(for: .video)
        let micAllowed = await AVCaptureDevice.requestAccess(for: .audio)
        guard cameraAllowed, micAllowed, polling != nil, UIApplication.shared.applicationState == .active,
              !PhoneRecorder.shared.isRecording, !RemoteTalk.shared.connected, !RemoteTalk.shared.busy,
              let device = RTCCameraVideoCapturer.captureDevices().first(where: { $0.position == .front })
                ?? RTCCameraVideoCapturer.captureDevices().first,
              let format = RTCCameraVideoCapturer.supportedFormats(for: device).min(by: {
                  abs(CMVideoFormatDescriptionGetDimensions($0.formatDescription).width - 640)
                    < abs(CMVideoFormatDescriptionGetDimensions($1.formatDescription).width - 640)
              }) else {
            error = "無法開啟視訊".tr
            return
        }
        let session = AVAudioSession.sharedInstance()
        previousAudio = (session.category, session.mode, session.categoryOptions)
        do {
            try session.setCategory(.playAndRecord, mode: .videoChat, options: [.defaultToSpeaker, .allowBluetoothHFP])
            try session.setActive(true)
        } catch {
            leaveVideo()
            self.error = "無法開啟視訊".tr
            return
        }
        let factory = TalkP2P.factory
        let source = factory.videoSource()
        let camera = RTCCameraVideoCapturer(delegate: source)
        self.camera = camera
        let fps = Int(min(15, format.videoSupportedFrameRateRanges.map(\.maxFrameRate).max() ?? 15))
        let started = await withCheckedContinuation { (continuation: CheckedContinuation<Bool, Never>) in
            camera.startCapture(with: device, format: format, fps: fps) { error in
                continuation.resume(returning: error == nil)
            }
        }
        guard self.camera === camera, polling != nil, started else {
            if self.camera === camera { self.error = "無法開啟視訊".tr; leaveVideo() }
            return
        }
        let audio = factory.audioSource(with: RTCMediaConstraints(mandatoryConstraints: nil, optionalConstraints: nil))
        RTCAudioSession.sharedInstance().isAudioEnabled = true
        localAudio = factory.audioTrack(with: audio, trackId: "dylan-chat-mic")
        localVideo = factory.videoTrack(with: source, trackId: "dylan-chat-camera")
        refreshVideo()
    }

    func leaveVideo() {
        if localVideo != nil {
            for peer in peers { send(DirectChatPacketLeaveVideo.shared, to: peer) }
            RTCAudioSession.sharedInstance().isAudioEnabled = false
        }
        localVideo?.isEnabled = false
        localAudio?.isEnabled = false
        localVideo = nil
        localAudio = nil
        camera?.stopCapture()
        camera = nil
        if let (category, mode, options) = previousAudio {
            let session = AVAudioSession.sharedInstance()
            if session.mode == .videoChat { try? session.setCategory(category, mode: mode, options: options) }
        }
        previousAudio = nil
        publishVideo()
    }

    private func refreshVideo() {
        joinedPeers = joinedPeers.filter { Date().timeIntervalSince($0.value) < 7 }
        if localVideo != nil {
            if PhoneRecorder.shared.isRecording || RemoteTalk.shared.connected || RemoteTalk.shared.busy {
                leaveVideo()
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
            let enabled = show && joinedPeers[peer] != nil
            link.connection.setVideoMedia(audio: enabled ? localAudio : nil, video: enabled ? localVideo : nil)
        }
        let tracks = show ? remoteTracks.filter { joinedPeers[$0.key] != nil } : [:]
        if remoteVideos != tracks { remoteVideos = tracks }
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
                           expires: nil, pending: peers, deadline: now.addingTimeInterval(30))
        if savePosition(row) { sendPendingSpots() }
    }

    func retrySpot(_ id: String) {
        guard var row = positions[id], row.sender == self.id, !row.live, row.cancelled != true, !row.pending.isEmpty else { return }
        row.deadline = Date().addingTimeInterval(30)
        if savePosition(row) { sendPendingSpots() }
    }

    private func sendPendingSpots() {
        for row in positions.values where !row.live && row.cancelled != true && !row.pending.isEmpty && (row.deadline ?? .distantPast) > Date() {
            let packet = DirectChatPacketSpot(id: row.id, latitude: row.latitude, longitude: row.longitude, measuredAt: row.measuredAt)
            for peer in row.pending {
                connect(peer)
                send(packet, to: peer)
            }
        }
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
