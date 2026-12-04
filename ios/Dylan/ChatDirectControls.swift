import MapKit
import PhotosUI
import SwiftUI
import WebRTC

struct ChatDirectControls: View {
    @ObservedObject var direct: ChatDirect
    @State private var selectedPhoto: PhotosPickerItem?
    @State private var showingPhoto: ChatDirect.Photo?
    @State private var confirmLocation = false

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let error = direct.error {
                Button(error) { direct.error = nil }.font(.bodySmall).tint(Brand.warning)
            }
            if !direct.photos.isEmpty {
                ScrollView(.horizontal) {
                    HStack(spacing: 8) {
                        ForEach(direct.photos) { photo in
                            if let image = direct.image(photo) {
                                Button { showingPhoto = photo } label: {
                                    VStack(spacing: 2) {
                                        Image(uiImage: image).resizable().scaledToFill()
                                            .frame(width: 64, height: 58).clipped()
                                            .clipShape(RoundedRectangle(cornerRadius: 8))
                                        if !photo.pending.isEmpty {
                                            Text("待傳".tr).font(.caption2)
                                        }
                                    }
                                }.buttonStyle(.plain).accessibilityLabel("照片".tr)
                            }
                        }
                    }
                }
            }
            TimelineView(.periodic(from: Date(), by: 5)) { context in
                ForEach(direct.positions.values.sorted { $0.id < $1.id }) { position in
                    if position.expires > context.date {
                        Button {
                            MKMapItem(placemark: MKPlacemark(coordinate: position.coordinate)).openInMaps()
                        } label: {
                            Label(position.stale > context.date ? "即時位置".tr : "位置已過時".tr, systemImage: "map")
                        }.font(.bodySmall)
                    }
                }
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
                Button {
                    if direct.sharing { direct.stopLocation() }
                    else { confirmLocation = true }
                } label: {
                    Label(direct.sharing ? "停止分享位置".tr : "即時位置".tr, systemImage: "location")
                }.disabled(!direct.supported)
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
                if let data = try? await item.loadTransferable(type: Data.self) { direct.addPhoto(data) }
                selectedPhoto = nil
            }
        }
        .sheet(item: $showingPhoto) { photo in
            if let image = direct.image(photo) {
                VStack {
                    Image(uiImage: image).resizable().scaledToFit()
                    Button("關閉".tr) { showingPhoto = nil }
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
