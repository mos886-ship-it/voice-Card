import MapKit
import PhotosUI
import SwiftUI
import WebRTC

struct ChatDirectControls: View {
    @ObservedObject var direct: ChatDirect
    @State private var selectedPhoto: PhotosPickerItem?
    @State private var draft: Data?
    @State private var confirmLocation = false
    @State private var inviteAlert = false
    @ObservedObject private var page = GroupPage.shared
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let error = direct.error {
                Button(error) { direct.error = nil }.font(.bodySmall).tint(Brand.warning)
            }
            HStack(spacing: 16) {
                PhotosPicker(selection: $selectedPhoto, matching: .images) {
                    Label("照片".tr, systemImage: "photo")
                }.disabled(!direct.supported)
                Menu {
                    Button("當下位置".tr) { Task { await direct.sendSpot() } }
                    if direct.sharing {
                        Button("停止分享位置".tr) { direct.stopLocation() }
                    } else { Button("連續位置".tr) { confirmLocation = true } }
                } label: { Label("傳位置".tr, systemImage: "location") }
                .disabled(!direct.supported)
                if direct.videoAvailable {
                    Button {
                        if direct.localVideo != nil { ChatVideo.shared.minimized = false }
                        else {
                            let starting = !direct.invitedToVideo
                            Task {
                                await direct.joinVideo()
                                if starting, direct.localVideo != nil { await direct.sendVideoInvite() }
                            }
                        }
                    } label: {
                        Label(direct.localVideo != nil ? "回到視訊".tr : (direct.invitedToVideo ? "加入視訊".tr : "視訊".tr),
                              systemImage: direct.localVideo != nil ? "arrow.up.left.and.arrow.down.right" : "video")
                    }.disabled(!direct.supported)
                }
            }
            .font(.labelMedium)
        }
        .pageColumn().padding(.vertical, 6)
        .onChange(of: selectedPhoto) { item in
            guard let item else { return }
            Task {
                if let data = try? await item.loadTransferable(type: Data.self) { draft = data }
                selectedPhoto = nil
            }
        }
        .fullScreenCover(isPresented: Binding(get: { draft != nil }, set: { if !$0 { draft = nil } })) {
            if let draft, let image = UIImage(data: draft) {
                FullScreenPhoto(image: image, dismiss: { self.draft = nil }) {
                    Button("取消".tr) { self.draft = nil }
                    Button("送出".tr) { direct.addPhoto(draft); self.draft = nil }
                }
            }
        }
        // 視訊畫面在 App 最上層（ChatVideoOverlay，RootView），離開聊天室不掛斷（1.1.427）
        // 對方開了視訊（7 秒內收到 JoinVideo）：跳提醒。對方離開（LeaveVideo）或 7 秒沒收到就收起來。
        .onChange(of: direct.invitedToVideo) { invited in
            inviteAlert = invited && direct.localVideo == nil && !direct.recentlyDeclined
            if invited { UINotificationFeedbackGenerator().notificationOccurred(.warning) }
        }
        .onAppear {
            if direct.invitedToVideo && direct.localVideo == nil { inviteAlert = true }
            autoJoin()
        }
        // CallKit 接了視訊邀請：直連通了、App 在前面就自動加入
        .onChange(of: direct.supported) { _ in autoJoin() }
        .onChange(of: page.autoJoinVideo) { _ in autoJoin() }
        .onChange(of: scenePhase) { phase in if phase == .active { autoJoin() } }
        .alert("{0} 邀請視訊".trf(direct.photoRecipientNames(direct.videoInviters)), isPresented: $inviteAlert) {
            Button("加入視訊".tr) { Task { await direct.joinVideo() } }
            Button("拒絕".tr, role: .cancel) { direct.declineVideo() }
        }
        .onChange(of: direct.localVideo != nil) { on in if on { inviteAlert = false } }
        .confirmationDialog("分享即時位置？".tr, isPresented: $confirmLocation, titleVisibility: .visible) {
            Button("分享 15 分鐘".tr) { direct.startLocation() }
            Button("取消".tr, role: .cancel) {}
        }
    }

    private func autoJoin() {
        guard page.autoJoinVideo == direct.groupKey, direct.supported, direct.localVideo == nil,
              UIApplication.shared.applicationState == .active else { return }
        page.autoJoinVideo = nil
        inviteAlert = false
        Task { await direct.joinVideo() }
    }
}


/// 視訊畫面（使用者 2026-12-07，跟 Android 一樣）：
/// - 大小框：一個人佔滿（照比例），另一個放右上角 108×144（填滿裁切）。對調＝自己變大的。
/// - 上下框：每人一格（填滿裁切）。對調＝自己換到最上面。
/// - 還在等對方：自己的畫面佔滿。底部：上下框／大小框、對調、離開視訊。
struct DirectVideoScreen: View {
    @ObservedObject var direct: ChatDirect
    var minimize: () -> Void = {}
    var arrival: VideoArrival? = nil
    var openArrival: () -> Void = {}
    @State private var split = false
    @State private var swapped = false
    @State private var showReactions = false
    @State private var typing = false

    private struct Tile: Identifiable { let id: String; let track: RTCVideoTrack; let name: String; var me: Bool { id == "me" } }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            PiPAnchor(direct: direct).frame(width: 1, height: 1)
            let others = direct.remoteVideos.keys.sorted().compactMap { peer in
                direct.remoteVideos[peer].map { Tile(id: peer, track: $0, name: direct.photoRecipientNames([peer])) }
            }
            let mine = direct.localVideo.map { Tile(id: "me", track: $0, name: "我".tr) }
            if others.isEmpty {
                if let mine { DirectVideoView(track: mine.track, fill: true, mirror: direct.frontCamera).ignoresSafeArea().onTapGesture { direct.switchCamera() } }
                Text("等待對方加入視訊".tr).foregroundStyle(.white).shadow(radius: 2)
            } else if split {
                let tiles = swapped ? [mine].compactMap { $0 } + others : others + [mine].compactMap { $0 }
                VStack(spacing: 0) {
                    ForEach(tiles) { tile in
                        ZStack(alignment: .topLeading) {
                            DirectVideoView(track: tile.track, fill: true, mirror: tile.me && direct.frontCamera).frame(maxWidth: .infinity, maxHeight: .infinity).clipped()
                                .onTapGesture { if tile.me { direct.switchCamera() } }
                            label(tile.name)
                        }
                    }
                }.ignoresSafeArea(edges: .horizontal)
            } else {
                // 大的：對調時是自己，否則第一位對方；三人時其他對方也放大的那一欄
                let big = (swapped ? [mine].compactMap { $0 } : [others[0]]) + others.dropFirst()
                let small = swapped ? others[0] : mine
                VStack(spacing: 0) {
                    ForEach(big) { tile in
                        ZStack(alignment: .topLeading) {
                            DirectVideoView(track: tile.track, fill: false, mirror: tile.me && direct.frontCamera).frame(maxWidth: .infinity, maxHeight: .infinity)
                                .onTapGesture { if tile.me { direct.switchCamera() } }
                            label(tile.name)
                        }
                    }
                }.ignoresSafeArea(edges: .horizontal)
                if let small {
                    VStack {
                        HStack {
                            Spacer()
                            DirectVideoView(track: small.track, fill: true, mirror: small.me && direct.frontCamera)
                                .id("small-" + small.id)
                                .onTapGesture { if small.me { direct.switchCamera() } }
                                .frame(width: 108, height: 144)
                                .clipShape(RoundedRectangle(cornerRadius: 10))
                        }
                        Spacer()
                    }.padding(12)
                }
            }
            // 上方：新訊息提示、收到的反應（不蓋到下面兩排按鈕）
            VStack(spacing: 4) {
                if let arrival { VideoArrivalBanner(direct: direct, arrival: arrival, open: openArrival) }
                VideoReactionStack(direct: direct)
                Spacer()
            }.padding(.top, 42).padding(.horizontal, 16)
            // 兩排膠囊按鈕（跟 Android 1.1.428 一樣）：一排五個在窄螢幕會擠，「離開視訊」跑位
            VStack(spacing: 10) {
                Spacer()
                if typing { VideoTextEntry(groupKey: direct.groupKey, typing: $typing) }
                if showReactions { VideoReactionRow(direct: direct) { showReactions = false } }
                HStack(spacing: 8) {
                    VideoPlusMenu(direct: direct, typing: $typing) { showReactions = false }
                    VideoPill(title: "😊", compact: true) { showReactions.toggle() }.accessibilityLabel("快捷反應".tr)
                    pill("縮小".tr) { minimize() }
                    if !others.isEmpty {
                        pill((split ? "大小框" : "上下框").tr) { split.toggle() }
                        pill("對調".tr) { swapped.toggle() }
                    }
                }
                HStack(spacing: 10) {
                    VideoAudioMenu()
                    pill(direct.micMuted ? "取消靜音".tr : "靜音".tr) { direct.toggleMute() }
                    pill("離開視訊".tr, color: Color(red: 0.86, green: 0.2, blue: 0.18)) { direct.leaveVideo("leave button (video screen)") }
                }
            }
            .font(.labelLarge).foregroundStyle(.white).padding(.horizontal, 12).padding(.bottom, 20)
        }
    }

    private func pill(_ title: String, color: Color = .black.opacity(0.55), action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title).lineLimit(1).minimumScaleFactor(0.7)
                .padding(.horizontal, 16).frame(minHeight: 44)
                .background(Capsule().fill(color))
        }
    }

    private func label(_ name: String) -> some View {
        Text(name).foregroundStyle(.white).shadow(radius: 2).padding(12)
    }
}

struct DirectVideoView: UIViewRepresentable {
    let track: RTCVideoTrack
    var fill = true
    var mirror = false

    final class Coordinator { var attached: RTCVideoTrack? }

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> RTCMTLVideoView {
        let view = RTCMTLVideoView(frame: .zero)
        view.videoContentMode = fill ? .scaleAspectFill : .scaleAspectFit
        view.clipsToBounds = true
        if mirror { view.transform = CGAffineTransform(scaleX: -1, y: 1) }   // 自己的畫面像照鏡子
        return view
    }

    func updateUIView(_ view: RTCMTLVideoView, context: Context) {
        view.videoContentMode = fill ? .scaleAspectFill : .scaleAspectFit
        view.transform = mirror ? CGAffineTransform(scaleX: -1, y: 1) : .identity
        guard context.coordinator.attached !== track else { return }
        context.coordinator.attached?.remove(view)
        track.add(view)
        context.coordinator.attached = track
    }

    static func dismantleUIView(_ view: RTCMTLVideoView, coordinator: Coordinator) {
        coordinator.attached?.remove(view)
    }
}
