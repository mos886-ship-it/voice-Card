import Photos
import PhotosUI
import SwiftUI

/// 聊天室／視訊中的「＋」（Kakao 配置，跟 Android 1.1.435 ChatPlusSheet 一樣）：
/// 上面「最新照片」：相機格（camera＝true 才有）＋最近 10 張＋「查看全部」（1.1.436），點了選（右上角號碼、最多 10 張），右上「發送」一次送出；左下 ⤢ 看大圖。
/// 下面一列一列（PlusRow、PlusDivider）。
struct ChatPlusSheet<Rows: View>: View {
    let camera: Bool
    let send: ([Data]) -> Void
    let dismiss: () -> Void
    /// 最後一格「查看全部」：系統相片挑選器（聊天室送多選；視訊中跟「照片」一樣）
    let seeAll: () -> Void
    @ViewBuilder let rows: () -> Rows

    @StateObject private var recent = RecentPhotos()
    @State private var selected: [String] = []
    @State private var preview: (id: String, image: UIImage)?
    @State private var shooting = false

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Text("最新照片".tr).font(.titleMedium.bold()).foregroundStyle(Brand.text)
                Spacer()
                let n = selected.count
                Button {
                    let ids = selected
                    Task { send(await recent.data(ids)); dismiss() }
                } label: {
                    Text(n > 0 ? "發送".tr + " \(n)" : "發送".tr).font(.labelLarge)
                        .foregroundStyle(n > 0 ? Brand.bg : Brand.textFaint)
                        .padding(.horizontal, 18).padding(.vertical, 8)
                        .background(Capsule().fill(n > 0 ? Brand.cyan : Brand.surfaceHigh))
                }
                .buttonStyle(.plain).disabled(n == 0)
            }
            .padding(.leading, 20).padding(.trailing, 12).padding(.top, 18)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(spacing: 8) {
                    if camera && UIImagePickerController.isSourceTypeAvailable(.camera) {
                        Button { shooting = true } label: {
                            tile { Text("📷").font(.system(size: 34)) }.background(Brand.surfaceHigh).clipShape(RoundedRectangle(cornerRadius: 16))
                        }.buttonStyle(.plain).accessibilityLabel("拍照".tr)
                    }
                    if !recent.allowed {
                        Button { recent.askAccess() } label: {
                            tile {
                                Text("允許顯示最近的照片".tr).font(.labelMedium).foregroundStyle(Brand.textMuted)
                                    .multilineTextAlignment(.center).padding(10)
                            }.background(Brand.surfaceHigh).clipShape(RoundedRectangle(cornerRadius: 16))
                        }.buttonStyle(.plain)
                    }
                    ForEach(recent.ids, id: \.self) { id in photoTile(id) }
                    Button(action: seeAll) {
                        VStack(spacing: 8) {
                            Image(systemName: "arrow.right").font(.system(size: 20, weight: .semibold)).foregroundStyle(Brand.text)
                                .frame(width: 48, height: 48).background(Circle().fill(Brand.surfaceHigh))
                            Text("查看全部".tr).font(.labelMedium).foregroundStyle(Brand.textMuted)
                        }.frame(width: 96, height: 116)
                    }.buttonStyle(.plain)
                }
                .padding(.horizontal, 16)
            }
            .frame(height: 116).padding(.vertical, 10)
            PlusDivider()
            rows()
            Spacer(minLength: 0)
        }
        .background(Brand.surface.ignoresSafeArea())
        .presentationDetents([.medium, .large])
        .onAppear { recent.load() }
        .fullScreenCover(isPresented: Binding(get: { preview != nil }, set: { if !$0 { preview = nil } })) {
            if let preview {
                FullScreenPhoto(image: preview.image, dismiss: { self.preview = nil }) {
                    Button("取消".tr) { self.preview = nil }
                    Button("送出".tr) {
                        let id = preview.id
                        self.preview = nil
                        Task { send(await recent.data([id])); dismiss() }
                    }
                }
            }
        }
        .fullScreenCover(isPresented: $shooting) {
            ChatCameraPicker { image in
                shooting = false
                if let data = image?.jpegData(compressionQuality: 0.9) { send([data]); dismiss() }
            }.ignoresSafeArea()
        }
    }

    private func tile<C: View>(@ViewBuilder _ content: () -> C) -> some View {
        ZStack { content() }.frame(width: 116, height: 116)
    }

    private func photoTile(_ id: String) -> some View {
        let index = selected.firstIndex(of: id)
        return ZStack {
            if let thumb = recent.thumbs[id] {
                Image(uiImage: thumb).resizable().scaledToFill()
            } else {
                Brand.surfaceHigh
            }
        }
        .frame(width: 116, height: 116).clipped()
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .contentShape(Rectangle())
        .onTapGesture {
            if let index { selected.remove(at: index) } else if selected.count < 10 { selected.append(id) }
        }
        // 右上：選取圈（選了顯示第幾張）
        .overlay(alignment: .topTrailing) {
            ZStack {
                Circle().fill(index != nil ? Brand.cyan : Color.black.opacity(0.18))
                Circle().stroke(Color.white, lineWidth: 2)
                if let index { Text("\(index + 1)").font(.labelMedium).foregroundStyle(Brand.bg) }
            }
            .frame(width: 26, height: 26).padding(6).allowsHitTesting(false)
        }
        // 左下：放大看
        .overlay(alignment: .bottomLeading) {
            Button {
                Task { if let image = await recent.large(id) { preview = (id, image) } }
            } label: {
                Text("⤢").font(.system(size: 15)).foregroundStyle(.white)
                    .frame(width: 26, height: 26)
                    .background(RoundedRectangle(cornerRadius: 6).fill(Color.black.opacity(0.55)))
            }
            .buttonStyle(.plain).padding(6).accessibilityLabel("放大".tr)
        }
        .task { await recent.thumbnail(id) }
    }
}

/// 「＋」選單裡清單的一列（32pt 圓角色塊圖示＋字，每列 56pt）
struct PlusRow: View {
    let glyph: String
    let tint: Color
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 18) {
                Text(glyph).font(.system(size: 17))
                    .frame(width: 32, height: 32)
                    .background(RoundedRectangle(cornerRadius: 9).fill(tint))
                Text(label).font(.bodyLarge).foregroundStyle(Brand.text)
                Spacer()
            }
            .padding(.horizontal, 24).frame(minHeight: 56).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

struct PlusDivider: View {
    var body: some View { Divider().overlay(Brand.outline).padding(.vertical, 6) }
}

enum PlusTint {
    static let photo = Color(red: 0x22 / 255, green: 0xB5 / 255, blue: 0x73 / 255)
    static let place = Color(red: 0x3D / 255, green: 0x8B / 255, blue: 0xFD / 255)
    static let call = photo
    static let text = Color(red: 0x8A / 255, green: 0x94 / 255, blue: 0xA6 / 255)
    static let voice = Color(red: 0xF0 / 255, green: 0x50 / 255, blue: 0x6E / 255)
}

/// 手機相簿最近的照片（要相簿權限；「有限存取」也行，只列得到給的那些）
@MainActor
final class RecentPhotos: ObservableObject {
    @Published private(set) var ids: [String] = []
    @Published private(set) var thumbs: [String: UIImage] = [:]
    @Published private(set) var allowed = false
    private var assets: [String: PHAsset] = [:]
    private let manager = PHCachingImageManager()

    func load() {
        let status = PHPhotoLibrary.authorizationStatus(for: .readWrite)
        allowed = status == .authorized || status == .limited
        guard allowed else { return }
        let options = PHFetchOptions()
        options.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
        options.fetchLimit = 10
        let result = PHAsset.fetchAssets(with: .image, options: options)
        var list = [String](), map = [String: PHAsset]()
        result.enumerateObjects { asset, _, _ in list.append(asset.localIdentifier); map[asset.localIdentifier] = asset }
        assets = map
        ids = list
    }

    func askAccess() {
        switch PHPhotoLibrary.authorizationStatus(for: .readWrite) {
        case .notDetermined:
            PHPhotoLibrary.requestAuthorization(for: .readWrite) { _ in Task { @MainActor in self.load() } }
        default:
            if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
        }
    }

    func thumbnail(_ id: String) async {
        guard thumbs[id] == nil, let asset = assets[id] else { return }
        let options = PHImageRequestOptions()
        options.deliveryMode = .opportunistic
        options.isNetworkAccessAllowed = true
        manager.requestImage(for: asset, targetSize: CGSize(width: 240, height: 240), contentMode: .aspectFill, options: options) { [weak self] image, _ in
            Task { @MainActor in if let image { self?.thumbs[id] = image } }
        }
    }

    func large(_ id: String) async -> UIImage? {
        guard let data = await data([id]).first else { return nil }
        return UIImage(data: data)
    }

    /// 原圖資料（iCloud 上的也下載）；送出時 ChatDirect.addPhoto 會縮成 JPEG
    func data(_ ids: [String]) async -> [Data] {
        var out = [Data]()
        for id in ids {
            guard let asset = assets[id] else { continue }
            let options = PHImageRequestOptions()
            options.isNetworkAccessAllowed = true
            options.deliveryMode = .highQualityFormat
            let data: Data? = await withCheckedContinuation { continuation in
                manager.requestImageDataAndOrientation(for: asset, options: options) { data, _, _, _ in continuation.resume(returning: data) }
            }
            if let data { out.append(data) }
        }
        return out
    }
}

/// 相簿「照片」：系統的相片挑選器，一次最多 10 張
struct PlusPhotoPicker: ViewModifier {
    @Binding var isPresented: Bool
    let picked: ([Data]) -> Void
    @State private var items: [PhotosPickerItem] = []

    func body(content: Content) -> some View {
        content
            .photosPicker(isPresented: $isPresented, selection: $items, maxSelectionCount: 10, matching: .images)
            .onChange(of: items) { list in
                guard !list.isEmpty else { return }
                Task {
                    var out = [Data]()
                    for item in list { if let d = try? await item.loadTransferable(type: Data.self) { out.append(d) } }
                    items = []
                    picked(out)
                }
            }
    }
}

extension View {
    func plusPhotoPicker(isPresented: Binding<Bool>, picked: @escaping ([Data]) -> Void) -> some View {
        modifier(PlusPhotoPicker(isPresented: isPresented, picked: picked))
    }
}

private struct ChatCameraPicker: UIViewControllerRepresentable {
    let done: (UIImage?) -> Void
    func makeUIViewController(context: Context) -> UIImagePickerController {
        let p = UIImagePickerController()
        p.sourceType = .camera
        p.delegate = context.coordinator
        return p
    }
    func updateUIViewController(_ vc: UIImagePickerController, context: Context) {}
    func makeCoordinator() -> Coordinator { Coordinator(done) }
    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let done: (UIImage?) -> Void
        init(_ done: @escaping (UIImage?) -> Void) { self.done = done }
        func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            done(info[.originalImage] as? UIImage)
        }
        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { done(nil) }
    }
}

/// 聊天室的「＋」：最新照片＋照片／位置｜視訊｜語音訊息、存照片到相簿（Android 1.1.435）
struct ChatRoomPlus: View {
    @ObservedObject var direct: ChatDirect
    let dismiss: () -> Void
    let onVoice: () -> Void
    let onExport: () -> Void
    @State private var picking = false
    @State private var askLocation = false

    var body: some View {
        let received = direct.photos.filter { $0.sender != direct.id && $0.recalled != true }.count
        ChatPlusSheet(camera: true, send: send, dismiss: dismiss, seeAll: { picking = true }) {
            PlusRow(glyph: "🖼", tint: PlusTint.photo, label: "照片".tr) { picking = true }
            PlusRow(glyph: "📍", tint: PlusTint.place, label: "位置".tr) { askLocation = true }
            if direct.videoAvailable {
                PlusDivider()
                PlusRow(glyph: "📹", tint: PlusTint.call, label: videoLabel) { video() }
            }
            PlusDivider()
            PlusRow(glyph: "🎙", tint: PlusTint.voice, label: "語音訊息".tr) { dismiss(); onVoice() }
            if received > 1 { PlusRow(glyph: "⬇", tint: PlusTint.text, label: "存照片到相簿".tr) { dismiss(); onExport() } }
        }
        .plusPhotoPicker(isPresented: $picking) { send($0); dismiss() }
        .confirmationDialog("位置".tr, isPresented: $askLocation, titleVisibility: .visible) {
            Button("當下位置".tr) { dismiss(); Task { await direct.sendSpot() } }
            if direct.sharing {
                Button("停止分享位置".tr) { dismiss(); direct.stopLocation() }
            } else {
                Button("分享 15 分鐘".tr) { dismiss(); direct.startLocation() }
            }
            Button("取消".tr, role: .cancel) {}
        }
    }

    private func send(_ list: [Data]) { for d in list { direct.addPhoto(d) } }

    private var videoLabel: String {
        direct.localVideo != nil ? "回到視訊".tr : (direct.invitedToVideo ? "加入視訊".tr : "視訊".tr)
    }

    /// 在選單裡開了視訊（或回到視訊）→ 收起選單
    private func video() {
        dismiss()
        if direct.localVideo != nil { ChatVideo.shared.minimized = false; return }
        let starting = !direct.invitedToVideo
        Task {
            await direct.joinVideo()
            if starting, direct.localVideo != nil { await direct.sendVideoInvite() }
        }
    }
}
