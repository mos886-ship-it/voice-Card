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
            if let local = direct.localVideo {
                ScrollView(.horizontal) {
                    HStack {
                        DirectVideoView(track: local).frame(width: 130, height: 95)
                        ForEach(direct.remoteVideos.keys.sorted(), id: \.self) { peer in
                            if let track = direct.remoteVideos[peer] {
                                DirectVideoView(track: track).frame(width: 130, height: 95)
                            }
                        }
                    }
                }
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
        .sheet(isPresented: Binding(get: { draft != nil }, set: { if !$0 { draft = nil } })) {
            if let draft, let image = UIImage(data: draft) {
                VStack(spacing: 16) {
                    Image(uiImage: image).resizable().scaledToFit()
                    HStack(spacing: 26) {
                        Button("取消".tr) { self.draft = nil }
                        Button("確認送出".tr) { direct.addPhoto(draft); self.draft = nil }.buttonStyle(.borderedProminent)
                    }
                }.padding()
            }
        }
        .confirmationDialog("分享即時位置？".tr, isPresented: $confirmLocation, titleVisibility: .visible) {
            Button("分享 15 分鐘".tr) { direct.startLocation() }
            Button("取消".tr, role: .cancel) {}
        }
    }
}


private struct DirectVideoView: UIViewRepresentable {
    let track: RTCVideoTrack

    final class Coordinator { var attached: RTCVideoTrack? }

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> RTCMTLVideoView {
        let view = RTCMTLVideoView(frame: .zero)
        view.videoContentMode = .scaleAspectFill
        view.clipsToBounds = true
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
