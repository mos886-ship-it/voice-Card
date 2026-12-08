import AVKit
import SwiftUI
import WebRTC

/// 正在進行的聊天視訊（跟 Android ChatDirectVideo.active 一樣）：視訊畫面放在 App 最上層，
/// 離開聊天室、換頁都不掛斷。只有「離開視訊」、小視窗的 ✕、對方離開、自動結束才掛斷（使用者 2026-12-08，1.1.427）。
@MainActor
final class ChatVideo: ObservableObject {
    static let shared = ChatVideo()
    @Published private(set) var direct: ChatDirect?
    /// 縮成 App 內的小視窗
    @Published var minimized = false
    let pip = ChatVideoPiP()

    func started(_ d: ChatDirect) {
        direct = d
        minimized = false
    }

    func ended(_ d: ChatDirect) {
        guard direct === d else { return }
        direct = nil
        minimized = false
        pip.stop()
    }
}

/// RootView 最上層：全螢幕視訊或可拖的小視窗
struct ChatVideoOverlay: View {
    @ObservedObject private var video = ChatVideo.shared

    var body: some View {
        if let direct = video.direct {
            ChatVideoLayer(direct: direct, minimized: $video.minimized)
        }
    }
}

private struct ChatVideoLayer: View {
    @ObservedObject var direct: ChatDirect
    @Binding var minimized: Bool
    @State private var offset = CGSize.zero
    @State private var drag = CGSize.zero
    @ObservedObject private var groups = TalkGroups.shared
    /// 視訊開始時已經有的（不提示）、最新一則提示
    @State private var seen: Set<String>?
    @State private var arrival: VideoArrival?

    var body: some View {
        content
            .onAppear { checkArrivals() }
            .onChange(of: arrivalKey) { _ in checkArrivals() }
    }

    /// 聊天室、照片、位置有變就重算
    private var arrivalKey: [String] {
        [String(groups.msgs[direct.groupKey]?.last?.seq ?? 0), String(groups.msgs[direct.groupKey]?.count ?? 0),
         direct.photos.map(\.id).joined(), direct.positions.keys.sorted().joined()]
    }

    @ViewBuilder private var content: some View {
        if direct.localVideo != nil {
            if minimized {
                GeometryReader { geo in
                    mini
                        .offset(x: offset.width + drag.width, y: offset.height + drag.height)
                        .gesture(DragGesture()
                            .onChanged { drag = $0.translation }
                            .onEnded { value in
                                // 放開後別拖出畫面
                                let w = geo.size.width - 120 - 24, h = geo.size.height - 160 - 24
                                offset = CGSize(width: min(0, max(-w, offset.width + value.translation.width)),
                                                height: min(h, max(0, offset.height + value.translation.height)))
                                drag = .zero
                            })
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                        .padding(12)
                }
                .transition(.opacity)
            } else {
                BoardOrVideo(direct: direct, board: direct.board, minimize: { minimized = true }, arrival: arrival, openArrival: {
                    if let a = arrival { arrival = nil; VideoArrivalJump.open(a, groupKey: direct.groupKey) }
                })
                .transition(.opacity)
            }
        }
    }

    /// 視訊中別人傳來照片、訊息、位置 → 上方提示最新一則
    private func checkArrivals() {
        let all = direct.arrivalCandidates()
        let ids = Set(all.map(\.id))
        guard let known = seen else { seen = ids; return }
        if let fresh = all.last(where: { !known.contains($0.id) }) { arrival = fresh }
        seen = known.union(ids)
        if let a = arrival, !ids.contains(a.id) { arrival = nil }
    }

    private var mini: some View {
        let peer = direct.remoteVideos.keys.sorted().first
        let track = peer.flatMap { direct.remoteVideos[$0] } ?? direct.localVideo
        return ZStack(alignment: .topTrailing) {
            if let track {
                DirectVideoView(track: track, fill: true, mirror: peer == nil && direct.frontCamera)
            } else {
                Color.black
            }
            Button { direct.leaveVideo("close button (mini window)") } label: {
                Image(systemName: "xmark").font(.system(size: 13, weight: .bold)).foregroundStyle(.white)
                    .frame(width: 28, height: 28).background(Circle().fill(.black.opacity(0.55)))
            }
            .padding(4)
            .accessibilityLabel("離開視訊".tr)
        }
        .overlay { VideoReactionFlash(direct: direct) }
        .frame(width: 120, height: 160)
        .background(Color.black)
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .shadow(radius: 6)
        .contentShape(Rectangle())
        .onTapGesture { minimized = false }
        .background(PiPAnchor(direct: direct))
    }
}

/// 有人開了定格圈選／一起看照片 → 那個畫面；不然一般視訊畫面
private struct BoardOrVideo: View {
    @ObservedObject var direct: ChatDirect
    @ObservedObject var board: VideoBoard
    let minimize: () -> Void
    let arrival: VideoArrival?
    let openArrival: () -> Void

    var body: some View {
        if board.view != nil {
            VideoBoardScreen(direct: direct, board: board, minimize: minimize)
                .overlay(alignment: .top) { VideoErrorPill(direct: direct).padding(.top, 52) }
        } else {
            DirectVideoScreen(direct: direct, minimize: minimize, arrival: arrival, openArrival: openArrival)
                .overlay(alignment: .top) { VideoErrorPill(direct: direct).padding(.top, 8) }
        }
    }
}

/// 視訊中的錯誤（聊天室的錯誤列被視訊蓋住）：點一下收起，5 秒自動收
struct VideoErrorPill: View {
    @ObservedObject var direct: ChatDirect
    var body: some View {
        if let error = direct.error {
            VideoPill(title: error, color: Color(red: 0.86, green: 0.2, blue: 0.18).opacity(0.9)) { direct.error = nil }
                .font(.labelLarge).foregroundStyle(.white)
                .task(id: error) { try? await Task.sleep(nanoseconds: 5_000_000_000); if direct.error == error { direct.error = nil } }
        }
    }
}

// MARK: 系統子母畫面（回主畫面／切 App 時）

/// iOS 15+ 視訊通話 PiP：App 到背景時自動縮成系統子母畫面，只畫對方（沒人就自己）。
/// 相機在背景要靠 multitasking camera（joinVideo 已打開）。子母畫面被使用者關掉＝離開視訊。
@MainActor
final class ChatVideoPiP: NSObject, AVPictureInPictureControllerDelegate {
    private var controller: AVPictureInPictureController?
    private weak var anchor: UIView?
    private let call = AVPictureInPictureVideoCallViewController()
    private let view = RTCMTLVideoView(frame: .zero)
    private var shown: RTCVideoTrack?
    private weak var direct: ChatDirect?
    private var restoring = false

    override init() {
        super.init()
        call.preferredContentSize = CGSize(width: 360, height: 480)   // 3:4
        view.videoContentMode = .scaleAspectFill
        view.translatesAutoresizingMaskIntoConstraints = false
        call.view.backgroundColor = .black
        call.view.addSubview(view)
        NSLayoutConstraint.activate([
            view.leadingAnchor.constraint(equalTo: call.view.leadingAnchor),
            view.trailingAnchor.constraint(equalTo: call.view.trailingAnchor),
            view.topAnchor.constraint(equalTo: call.view.topAnchor),
            view.bottomAnchor.constraint(equalTo: call.view.bottomAnchor),
        ])
    }

    /// 視訊畫面（全螢幕或小視窗）出現時掛上；同一個畫面只建一次
    func attach(to anchor: UIView, direct: ChatDirect) {
        self.direct = direct
        guard AVPictureInPictureController.isPictureInPictureSupported() else { return }
        if self.anchor === anchor, controller != nil { return }
        self.anchor = anchor
        let source = AVPictureInPictureController.ContentSource(activeVideoCallSourceView: anchor, contentViewController: call)
        if let controller {
            controller.contentSource = source
        } else {
            let c = AVPictureInPictureController(contentSource: source)
            c.canStartPictureInPictureAutomaticallyFromInline = true
            c.delegate = self
            controller = c
            DirectLog.log("pip ready")
        }
    }

    /// 子母畫面裡顯示誰：對方優先，沒人就自己
    func show(_ track: RTCVideoTrack?, mirror: Bool) {
        view.transform = mirror ? CGAffineTransform(scaleX: -1, y: 1) : .identity
        guard shown !== track else { return }
        shown?.remove(view)
        track?.add(view)
        shown = track
    }

    func stop() {
        controller?.stopPictureInPicture()
        show(nil, mirror: false)
        controller = nil
        anchor = nil
        direct = nil
    }

    nonisolated func pictureInPictureControllerDidStartPictureInPicture(_ c: AVPictureInPictureController) {
        Task { @MainActor in DirectLog.log("pip started") }
    }

    nonisolated func pictureInPictureController(_ c: AVPictureInPictureController, failedToStartPictureInPictureWithError error: Error) {
        Task { @MainActor in DirectLog.log("pip failed: \(error.localizedDescription)") }
    }

    nonisolated func pictureInPictureController(_ c: AVPictureInPictureController,
                                                restoreUserInterfaceForPictureInPictureStopWithCompletionHandler done: @escaping (Bool) -> Void) {
        Task { @MainActor in
            restoring = true
            ChatVideo.shared.minimized = false
            done(true)
        }
    }

    nonisolated func pictureInPictureControllerDidStopPictureInPicture(_ c: AVPictureInPictureController) {
        Task { @MainActor in
            let restored = restoring
            restoring = false
            // 回到 App 會自動收起（restore 或 App 已在前面）；還在背景時收起＝使用者按了關閉
            if !restored, UIApplication.shared.applicationState == .background {
                DirectLog.log("pip closed by user")
                direct?.leaveVideo("pip closed")
            } else {
                DirectLog.log("pip stopped")
            }
        }
    }
}

/// 放在視訊畫面後面的一個看不見的 view，當子母畫面的來源
struct PiPAnchor: UIViewRepresentable {
    @ObservedObject var direct: ChatDirect

    func makeUIView(context: Context) -> UIView {
        let v = UIView()
        v.isUserInteractionEnabled = false
        return v
    }

    func updateUIView(_ v: UIView, context: Context) {
        let pip = ChatVideo.shared.pip
        pip.attach(to: v, direct: direct)
        let peer = direct.remoteVideos.keys.sorted().first
        pip.show(peer.flatMap { direct.remoteVideos[$0] } ?? direct.localVideo, mirror: peer == nil && direct.frontCamera)
    }
}
