import MapKit
import PhotosUI
import SwiftUI
import WebRTC

struct ChatDirectControls: View {
    @ObservedObject var direct: ChatDirect
    @State private var selectedPhoto: PhotosPickerItem?
    @State private var draft: Data?
    @State private var confirmLocation = false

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
                        if direct.localVideo != nil { direct.leaveVideo() }
                        else { Task { await direct.joinVideo() } }
                    } label: {
                        Label(direct.localVideo != nil ? "離開視訊".tr : (direct.invitedToVideo ? "加入視訊".tr : "視訊".tr),
                              systemImage: direct.localVideo != nil ? "video.slash" : "video")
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
        // 視訊畫面：整個螢幕（跟 Android 一樣，使用者 2026-12-07）
        .fullScreenCover(isPresented: Binding(get: { direct.localVideo != nil }, set: { if !$0 { direct.leaveVideo() } })) {
            DirectVideoScreen(direct: direct)
        }
        .confirmationDialog("分享即時位置？".tr, isPresented: $confirmLocation, titleVisibility: .visible) {
            Button("分享 15 分鐘".tr) { direct.startLocation() }
            Button("取消".tr, role: .cancel) {}
        }
    }
}


/// 對方的影像照比例佔滿（三人時上下各半），名字在左上；自己的小畫面在右上角 108×144、填滿裁切；「離開視訊」在下方。
private struct DirectVideoScreen: View {
    @ObservedObject var direct: ChatDirect

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            let peers = direct.remoteVideos.keys.sorted()
            if peers.isEmpty {
                Text("等待對方加入視訊".tr).foregroundStyle(.white)
            } else {
                VStack(spacing: 0) {
                    ForEach(peers, id: \.self) { peer in
                        if let track = direct.remoteVideos[peer] {
                            ZStack(alignment: .topLeading) {
                                DirectVideoView(track: track, fill: false).frame(maxWidth: .infinity, maxHeight: .infinity)
                                Text(direct.photoRecipientNames([peer])).foregroundStyle(.white)
                                    .shadow(radius: 2).padding(12)
                            }
                        }
                    }
                }.ignoresSafeArea(edges: .horizontal)
            }
            VStack {
                HStack {
                    Spacer()
                    if let local = direct.localVideo {
                        DirectVideoView(track: local, fill: true, mirror: true)
                            .frame(width: 108, height: 144)
                            .clipShape(RoundedRectangle(cornerRadius: 10))
                    }
                }
                Spacer()
                Button("離開視訊".tr) { direct.leaveVideo() }
                    .font(.labelLarge).foregroundStyle(.white).padding(.bottom, 24)
            }.padding(12)
        }
    }
}

private struct DirectVideoView: UIViewRepresentable {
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
        guard context.coordinator.attached !== track else { return }
        context.coordinator.attached?.remove(view)
        track.add(view)
        context.coordinator.attached = track
    }

    static func dismantleUIView(_ view: RTCMTLVideoView, coordinator: Coordinator) {
        coordinator.attached?.remove(view)
    }
}
