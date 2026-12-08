import CoreImage
import SwiftUI
import TalkCore
import WebRTC

/// 視訊第二批（跟 Android 1.1.443 CallVideoBoard 一樣）：定格圈選、一起看照片。
/// 分享者（開的人）擁有這塊板；別人看到的是目前那一頁，大家都能畫線（Mark：起點終點 0～1）、清除、結束。
/// 協定在 talkcore VideoBoardEvent（show／image 分塊／mark／clear／end／ack），每個事件有 nonce，對方回 ack 才不重送；
/// 兩人同時開時 board id 小的贏。分享者斷線 15 秒自動關。
@MainActor
final class VideoBoard: ObservableObject {
    struct Mark: Equatable {
        let page: String
        let start: CGPoint
        let end: CGPoint
    }
    struct Page: Equatable { let page: String; let index: Int; let total: Int }
    struct View: Equatable {
        let id: String
        let owner: String?
        var page: Page
        var image: UIImage?
        var marks: [Mark] = []
    }

    @Published private(set) var view: View?
    @Published private(set) var loading = false

    private weak var direct: ChatDirect?
    private struct Pending { let event: VideoBoardEvent; var sentAt: Date? }
    private var pending: [String: [Pending]] = [:]
    private var pages: [Data] = []
    private var seen: [String] = []
    private var seenSet = Set<String>()
    private var closed = Set<String>()
    private var synced = Set<String>()
    private var connections: [String: String] = [:]
    private var pageMarks: [Int: [Mark]] = [:]
    private var parts: [Data?]?
    private var lastOwnerSeen = Date()
    private var worker: Task<Void, Never>?

    private static let maxRemembered = 8192
    private static let maxPending = 4096

    init(direct: ChatDirect) { self.direct = direct }

    static func eventID() -> String { UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased() }

    // MARK: 開

    /// 定格：抓一張後鏡頭當下畫面（轉正）→ 給大家看
    func freeze() async -> Bool {
        guard let direct, let track = direct.localVideo, !direct.frontCamera, view == nil, !loading else { return false }
        loading = true
        defer { loading = false }
        guard let jpeg = await StillGrabber.grab(track), !direct.frontCamera else { return false }
        return open([jpeg])
    }

    /// 一起看照片：最多 10 張
    func share(_ images: [Data]) -> Bool {
        guard view == nil, !loading, !images.isEmpty else { return false }
        let list = images.prefix(Int(VideoBoardEvent.companion.MAX_PAGES)).compactMap {
            ChatDirect.boardJPEG($0, limit: Int(DirectChatPacketCompanion.shared.MAX_PHOTO_BYTES))
        }
        guard list.count == min(images.count, Int(VideoBoardEvent.companion.MAX_PAGES)) else { return false }
        return open(list)
    }

    private func open(_ images: [Data]) -> Bool {
        guard let direct, direct.localVideo != nil, view == nil, let first = images.first,
              !direct.videoPeers.isEmpty, let image = UIImage(data: first) else { return false }
        startWorker()
        pages = images
        synced.removeAll()
        view = View(id: Self.eventID(), owner: nil, page: Page(page: Self.eventID(), index: 0, total: images.count), image: image)
        DirectLog.log("video board opened (\(images.count) page(s))")
        syncNewPeers(direct.videoPeers)
        return true
    }

    /// 分享者換頁（別人跟著換）
    func select(_ index: Int) {
        guard var board = view, board.owner == nil, pages.indices.contains(index), index != board.page.index,
              let image = UIImage(data: pages[index]) else { return }
        pageMarks[board.page.index] = board.marks
        let page = Page(page: Self.eventID(), index: index, total: pages.count)
        board.page = page
        board.image = image
        board.marks = (pageMarks[index] ?? []).map { Mark(page: page.page, start: $0.start, end: $0.end) }
        view = board
        synced.removeAll()
        if let direct { syncNewPeers(direct.videoPeers) }
    }

    func mark(_ start: CGPoint, _ end: CGPoint) {
        guard let board = view else { return }
        submit(VideoBoardEvent.Mark(page: board.page.page, start: Self.point(start), end: Self.point(end)))
    }
    func clear() { if let board = view { submit(VideoBoardEvent.Clear(page: board.page.page)) } }
    func end() { submit(VideoBoardEvent.End.shared) }

    private static func point(_ p: CGPoint) -> VideoBoardEvent.Point {
        VideoBoardEvent.Point(x: Float(min(1, max(0, p.x))), y: Float(min(1, max(0, p.y))))
    }

    private func submit(_ action: VideoBoardEventAction) {
        guard let board = view, let direct else { return }
        let event = VideoBoardEvent(nonce: Self.eventID(), board: board.id, action: action)
        if let owner = board.owner {
            // 參與者（Android 1.1.444）：自己的畫線／清除先在本機顯示，並記下 nonce，分享者轉發回來的同一筆只回 ack 不重畫
            if action is VideoBoardEvent.Mark || action is VideoBoardEvent.Clear, apply(event, board) {
                let identity = owner + "|" + event.nonce
                seenSet.insert(identity); seen.append(identity)
                if seen.count > Self.maxRemembered { seenSet.remove(seen.removeFirst()) }
            }
            enqueue(owner, event)
        }
        else if apply(event, board) { direct.videoPeers.forEach { enqueue($0, event) } }
    }

    // MARK: 收

    func receive(_ peer: String, _ event: VideoBoardEvent) {
        guard let direct, direct.localVideo != nil, direct.videoPeers.contains(peer) else { return }
        startWorker()
        let board = view
        if event.action is VideoBoardEvent.Ack {
            pending[peer]?.removeAll { $0.event.nonce == event.nonce && $0.event.board == event.board }
            return
        }
        let identity = peer + "|" + event.nonce
        let ownerEvent = board?.owner == peer && board?.id == event.board
        if seenSet.contains(identity) || closed.contains(peer + "|" + event.board) {
            acknowledge(peer, event)
            return
        }
        let action = event.action
        var applied = false
        if let show = action as? VideoBoardEvent.Show, board == nil || ownerEvent || event.board < board!.id {
            if let board, board.id != event.board {
                discard(board)
                if board.owner == nil {
                    let end = VideoBoardEvent(nonce: Self.eventID(), board: board.id, action: VideoBoardEvent.End.shared)
                    direct.videoPeers.forEach { enqueue($0, end) }
                }
            }
            lastOwnerSeen = Date()
            parts = nil
            view = View(id: event.board, owner: peer, page: Page(page: show.page, index: Int(show.index), total: Int(show.total)))
            applied = true
        } else if let board, board.id == event.board {
            if ownerEvent { applied = apply(event, board) }
            else if board.owner == nil, !(action is VideoBoardEvent.Image), !(action is VideoBoardEvent.Show) {
                applied = apply(event, board)
                if applied { direct.videoPeers.forEach { enqueue($0, event) } }
            }
        }
        // 過期的指令沒效果；也回 ack，免得換過的頁卡住對方的送件佇列
        if applied {
            seenSet.insert(identity); seen.append(identity)
            if seen.count > Self.maxRemembered { seenSet.remove(seen.removeFirst()) }
        }
        acknowledge(peer, event)
    }

    private func acknowledge(_ peer: String, _ event: VideoBoardEvent) {
        _ = direct?.sendBoard(VideoBoardEvent(nonce: event.nonce, board: event.board, action: VideoBoardEvent.Ack.shared), to: peer)
    }

    private func apply(_ event: VideoBoardEvent, _ board: View) -> Bool {
        switch event.action {
        case let image as VideoBoardEvent.Image:
            guard image.page == board.page.page, board.image == nil else { return false }
            var buffer = parts ?? Array(repeating: nil, count: Int(image.count))
            guard buffer.count == Int(image.count), let chunk = Data(base64Encoded: image.base64),
                  (1...Int(DirectChatPacketCompanion.shared.CHUNK_BYTES)).contains(chunk.count) else { return false }
            buffer[Int(image.part)] = chunk
            if buffer.allSatisfy({ $0 != nil }) {
                let bytes = buffer.reduce(into: Data()) { $0.append($1!) }
                var updated = board
                updated.image = Self.decode(bytes)
                view = updated
                parts = nil
            } else {
                parts = buffer
            }
            return true
        case let mark as VideoBoardEvent.Mark:
            guard mark.page == board.page.page else { return false }
            var updated = board
            updated.marks = Array((board.marks + [Mark(page: mark.page, start: CGPoint(x: CGFloat(mark.start.x), y: CGFloat(mark.start.y)),
                                                      end: CGPoint(x: CGFloat(mark.end.x), y: CGFloat(mark.end.y)))])
                .suffix(Int(VideoBoardEvent.companion.MAX_MARKS)))
            view = updated
            return true
        case let clear as VideoBoardEvent.Clear:
            guard clear.page == board.page.page else { return false }
            var updated = board
            updated.marks = []
            view = updated
            return true
        case is VideoBoardEvent.End:
            discard(board)
            return true
        default:
            return false
        }
    }

    private static func decode(_ bytes: Data) -> UIImage? {
        guard let image = UIImage(data: bytes) else { return nil }
        let edge = CGFloat(DirectChatPacketCompanion.shared.MAX_RECEIVED_EDGE)
        let px = CGSize(width: image.size.width * image.scale, height: image.size.height * image.scale)
        return px.width <= edge && px.height <= edge ? image : nil
    }

    private func discard(_ board: View) {
        if let owner = board.owner { closed.insert(owner + "|" + board.id) }
        for key in pending.keys { pending[key]?.removeAll { $0.event.board == board.id } }
        view = nil
        pages = []
        pageMarks.removeAll()
        synced.removeAll()
        parts = nil
        DirectLog.log("video board closed")
    }

    private func syncNewPeers(_ current: Set<String>) {
        guard let board = view, board.owner == nil, pages.indices.contains(board.page.index) else { return }
        for peer in current.subtracting(synced) {
            pending[peer]?.removeAll { $0.event.board == board.id }
            func emit(_ action: VideoBoardEventAction) { enqueue(peer, VideoBoardEvent(nonce: Self.eventID(), board: board.id, action: action)) }
            emit(VideoBoardEvent.Show(page: board.page.page, index: Int32(board.page.index), total: Int32(board.page.total)))
            let image = pages[board.page.index]
            let size = Int(DirectChatPacketCompanion.shared.CHUNK_BYTES)
            let count = (image.count + size - 1) / size
            for part in 0..<count {
                let bytes = image.subdata(in: (part * size)..<min(image.count, (part + 1) * size))
                emit(VideoBoardEvent.Image(page: board.page.page, part: Int32(part), count: Int32(count), base64: bytes.base64EncodedString()))
            }
            for m in board.marks { emit(VideoBoardEvent.Mark(page: m.page, start: Self.point(m.start), end: Self.point(m.end))) }
            synced.insert(peer)
        }
    }

    private func enqueue(_ peer: String, _ event: VideoBoardEvent) {
        var queue = pending[peer] ?? []
        if queue.count >= Self.maxPending, event.action is VideoBoardEvent.Mark { return }
        queue.append(Pending(event: event))
        pending[peer] = queue
    }

    // MARK: 送件迴圈（每 125 ms；沒 ack 的 1 秒重送；直連換了就全部重送）

    private func startWorker() {
        guard worker == nil else { return }
        worker = Task { [weak self] in
            while !Task.isCancelled {
                guard let self, let direct = self.direct, direct.localVideo != nil else { break }
                self.tick(direct)
                try? await Task.sleep(nanoseconds: 125_000_000)
            }
            self?.worker = nil
            self?.reset()
        }
    }

    private func tick(_ direct: ChatDirect) {
        let current = direct.videoPeers
        let now = Date()
        if let owner = view?.owner, !current.contains(owner) {
            if now.timeIntervalSince(lastOwnerSeen) >= 15, let board = view { discard(board) }
        } else { lastOwnerSeen = now }
        synced.formIntersection(current)
        syncNewPeers(current)
        for peer in current {
            guard var queue = pending[peer], !queue.isEmpty, let id = direct.linkSession(peer) else { continue }
            if connections.updateValue(id, forKey: peer) != id { for i in queue.indices { queue[i].sentAt = nil } }
            for i in queue.indices {
                if let sent = queue[i].sentAt, now.timeIntervalSince(sent) < 1 { continue }
                if !direct.sendBoard(queue[i].event, to: peer) { break }
                queue[i].sentAt = now
            }
            pending[peer] = queue
        }
    }

    /// 視訊結束：全部清掉
    func reset() {
        worker?.cancel()
        worker = nil
        view = nil
        pages = []
        pageMarks.removeAll()
        parts = nil
        seen.removeAll(); seenSet.removeAll()
        closed.removeAll()
        synced.removeAll()
        pending.removeAll()
        connections.removeAll()
    }
}

/// 從自己的視訊軌抓一張畫面，照 frame 的 rotation 轉正後存 JPEG
private final class StillGrabber: NSObject, RTCVideoRenderer {
    private var continuation: CheckedContinuation<Data?, Never>?
    private let lock = NSLock()

    static func grab(_ track: RTCVideoTrack) async -> Data? {
        let grabber = StillGrabber()
        let data: Data? = await withCheckedContinuation { continuation in
            grabber.continuation = continuation
            track.add(grabber)
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { grabber.finish(nil) }
        }
        track.remove(grabber)
        return data
    }

    private func finish(_ data: Data?) {
        lock.lock(); let c = continuation; continuation = nil; lock.unlock()
        c?.resume(returning: data)
    }

    func setSize(_ size: CGSize) {}

    func renderFrame(_ frame: RTCVideoFrame?) {
        lock.lock(); let waiting = continuation != nil; lock.unlock()
        guard waiting, let frame, let buffer = frame.buffer as? RTCCVPixelBuffer else { return }
        var image = CIImage(cvPixelBuffer: buffer.pixelBuffer)
        switch frame.rotation {
        case ._90: image = image.oriented(.right)
        case ._180: image = image.oriented(.down)
        case ._270: image = image.oriented(.left)
        default: break
        }
        let context = CIContext()
        guard let cg = context.createCGImage(image, from: image.extent) else { return }
        finish(UIImage(cgImage: cg).jpegData(compressionQuality: 0.82))
    }
}
