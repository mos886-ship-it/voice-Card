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
    /// 清單裡「🖼 照片」也開 App 內全部照片頁（Android 1.1.439）：設成 true 就開
    @Binding var browseRequest: Bool
    @ViewBuilder let rows: () -> Rows

    @StateObject private var recent = RecentPhotos()
    @State private var selected: [String] = []
    @State private var preview: (id: String, image: UIImage)?
    @State private var shooting = false
    @State private var browsing = false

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
                    Text(n > 0 ? "\(n) " + "發送".tr : "發送".tr).font(.labelLarge)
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
                    // 有相簿權限：開 App 裡的「查看全部」（跟 Kakao 一樣，選的照片帶過去、上面有「N 發送」）；沒權限才用系統挑選器
                    // 還沒問過權限：先問，允許（含有限存取）就開 App 內頁，拒絕才退回系統挑選器（跟 Android 1.1.438 一樣）
                    Button(action: openAll) {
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
        .onChange(of: browseRequest) { want in if want { browseRequest = false; openAll() } }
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
        .fullScreenCover(isPresented: $browsing) {
            RecentPhotosGrid(recent: recent, selected: $selected, camera: camera, close: { browsing = false }) { list in
                browsing = false
                send(list); dismiss()
            }
        }
        .fullScreenCover(isPresented: $shooting) {
            ChatCameraPicker { image in
                shooting = false
                if let data = image?.jpegData(compressionQuality: 0.9) { send([data]); dismiss() }
            }.ignoresSafeArea()
        }
    }

    /// 有權限：App 內全部照片頁；還沒問過：先問，允許（含有限存取）才開；拒絕才退回系統挑選器（Android 1.1.438）
    private func openAll() {
        if recent.allowed { browsing = true }
        else if PHPhotoLibrary.authorizationStatus(for: .readWrite) == .notDetermined {
            recent.askAccess { ok in if ok { browsing = true } else { seeAll() } }
        } else { seeAll() }
    }

    private func tile<C: View>(@ViewBuilder _ content: () -> C) -> some View {
        ZStack { content() }.frame(width: 116, height: 116)
    }

    private func photoTile(_ id: String) -> some View {
        RecentPhotoCell(recent: recent, id: id, selected: $selected, side: 116, corner: 16) { image in preview = (id, image) }
    }
}

/// 一格最近的照片：點了選（右上圈顯示第幾張，最多 10 張）、左下 ⤢ 看大圖
struct RecentPhotoCell: View {
    @ObservedObject var recent: RecentPhotos
    let id: String
    @Binding var selected: [String]
    var side: CGFloat? = nil
    var corner: CGFloat = 0
    let expand: (UIImage) -> Void
    @State private var thumb: UIImage?

    var body: some View {
        let index = selected.firstIndex(of: id)
        Color.clear
            .frame(width: side, height: side)
            .aspectRatio(1, contentMode: .fill)
            .overlay {
                if let thumb { Image(uiImage: thumb).resizable().scaledToFill() } else { Brand.surfaceHigh }
            }
            .clipped()
            .clipShape(RoundedRectangle(cornerRadius: corner))
            .overlay(RoundedRectangle(cornerRadius: corner).stroke(Brand.cyan, lineWidth: index != nil ? 3 : 0))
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
                    Task { if let image = await recent.large(id) { expand(image) } }
                } label: {
                    Text("⤢").font(.system(size: 15)).foregroundStyle(.white)
                        .frame(width: 26, height: 26)
                        .background(RoundedRectangle(cornerRadius: 6).fill(Color.black.opacity(0.55)))
                }
                .buttonStyle(.plain).padding(6).accessibilityLabel("放大".tr)
            }
            .task(id: id) { thumb = await recent.thumbnail(id) }
    }
}

/// 「查看全部」（照使用者 2026-12-08 給的 Kakao 截圖）：✕、「查看全部 張數」、右上「N 發送」；
/// 選了的照片排在上面一列（✕ 取消）；下面三欄全部照片（聊天室第一格是相機）。跟「最新照片」共用選取。
struct RecentPhotosGrid: View {
    @ObservedObject var recent: RecentPhotos
    @Binding var selected: [String]
    let camera: Bool
    let close: () -> Void
    let send: ([Data]) -> Void
    @State private var preview: (id: String, image: UIImage)?
    @State private var shooting = false
    @State private var sending = false

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Button(action: close) {
                    Image(systemName: "xmark").font(.system(size: 20, weight: .medium)).foregroundStyle(Brand.text).frame(width: 44, height: 44)
                }.accessibilityLabel("關閉".tr)
                Spacer()
                Text("查看全部".tr + " \(recent.count)").font(.titleMedium.bold()).foregroundStyle(Brand.text).lineLimit(1)
                Spacer()
                let n = selected.count
                Button {
                    sending = true
                    let ids = selected
                    Task { let list = await recent.data(ids); sending = false; send(list) }
                } label: {
                    Group {
                        if sending { ProgressView() } else { Text(n > 0 ? "\(n) " + "發送".tr : "發送".tr) }
                    }
                    .font(.labelLarge).foregroundStyle(n > 0 ? Brand.bg : Brand.textFaint)
                    .padding(.horizontal, 18).padding(.vertical, 8)
                    .background(Capsule().fill(n > 0 ? Brand.cyan : Brand.surfaceHigh))
                }
                .buttonStyle(.plain).disabled(n == 0 || sending)
            }
            .padding(.horizontal, 12).padding(.vertical, 8)
            if !selected.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 12) {
                        ForEach(selected, id: \.self) { id in
                            TrayThumb(recent: recent, id: id) { selected.removeAll { $0 == id } }
                        }
                    }.padding(.horizontal, 16).padding(.vertical, 10)
                }
            }
            ScrollView {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 3), count: 3), spacing: 3) {
                    if camera && UIImagePickerController.isSourceTypeAvailable(.camera) {
                        Button { shooting = true } label: {
                            Brand.surfaceHigh.aspectRatio(1, contentMode: .fill)
                                .overlay(Image(systemName: "camera.fill").font(.system(size: 34)).foregroundStyle(.white))
                        }.buttonStyle(.plain).accessibilityLabel("拍照".tr)
                    }
                    ForEach(0..<recent.count, id: \.self) { i in
                        if let id = recent.id(at: i) {
                            RecentPhotoCell(recent: recent, id: id, selected: $selected) { image in preview = (id, image) }
                        }
                    }
                }
            }
        }
        .background(Brand.surface.ignoresSafeArea())
        .fullScreenCover(isPresented: Binding(get: { preview != nil }, set: { if !$0 { preview = nil } })) {
            if let preview {
                FullScreenPhoto(image: preview.image, dismiss: { self.preview = nil }) {
                    Button("取消".tr) { self.preview = nil }
                    Button("送出".tr) {
                        let id = preview.id
                        self.preview = nil
                        Task { send(await recent.data([id])) }
                    }
                }
            }
        }
        .fullScreenCover(isPresented: $shooting) {
            ChatCameraPicker { image in
                shooting = false
                if let data = image?.jpegData(compressionQuality: 0.9) { send([data]) }
            }.ignoresSafeArea()
        }
    }
}

/// 上面一列選了的照片（右上 ✕ 取消）
private struct TrayThumb: View {
    @ObservedObject var recent: RecentPhotos
    let id: String
    let remove: () -> Void
    @State private var thumb: UIImage?

    var body: some View {
        ZStack {
            if let thumb { Image(uiImage: thumb).resizable().scaledToFill() } else { Brand.surfaceHigh }
        }
        .frame(width: 64, height: 64).clipShape(RoundedRectangle(cornerRadius: 12))
        .overlay(alignment: .topTrailing) {
            Button(action: remove) {
                Image(systemName: "xmark").font(.system(size: 11, weight: .bold)).foregroundStyle(.white)
                    .frame(width: 22, height: 22).background(Circle().fill(Color.black.opacity(0.6)))
            }.buttonStyle(.plain).offset(x: 6, y: -6).accessibilityLabel("取消".tr)
        }
        .task(id: id) { thumb = await recent.thumbnail(id) }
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
    /// 「最新照片」那排：最近 10 張
    @Published private(set) var ids: [String] = []
    @Published private(set) var allowed = false
    /// 「查看全部」：全部照片（新到舊）
    @Published private(set) var count = 0
    private var all: PHFetchResult<PHAsset>?
    private var assets: [String: PHAsset] = [:]
    private let manager = PHCachingImageManager()

    func load() {
        let status = PHPhotoLibrary.authorizationStatus(for: .readWrite)
        allowed = status == .authorized || status == .limited
        guard allowed else { return }
        let options = PHFetchOptions()
        options.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
        let result = PHAsset.fetchAssets(with: .image, options: options)
        all = result
        count = result.count
        ids = (0..<min(10, result.count)).compactMap { id(at: $0) }
    }

    func id(at index: Int) -> String? {
        guard let all, index < all.count else { return nil }
        let asset = all.object(at: index)
        assets[asset.localIdentifier] = asset
        return asset.localIdentifier
    }

    func askAccess(_ done: @escaping (Bool) -> Void = { _ in }) {
        switch PHPhotoLibrary.authorizationStatus(for: .readWrite) {
        case .notDetermined:
            PHPhotoLibrary.requestAuthorization(for: .readWrite) { _ in Task { @MainActor in self.load(); done(self.allowed) } }
        default:
            if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
        }
    }

    func thumbnail(_ id: String) async -> UIImage? {
        guard let asset = assets[id] else { return nil }
        let options = PHImageRequestOptions()
        options.deliveryMode = .highQualityFormat
        options.resizeMode = .fast
        options.isNetworkAccessAllowed = true
        return await withCheckedContinuation { continuation in
            manager.requestImage(for: asset, targetSize: CGSize(width: 240, height: 240), contentMode: .aspectFill, options: options) { image, _ in
                continuation.resume(returning: image)
            }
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
    @State private var wantAll = false
    @State private var askLocation = false

    var body: some View {
        let received = direct.photos.filter { $0.sender != direct.id && $0.recalled != true }.count
        ChatPlusSheet(camera: true, send: send, dismiss: dismiss, seeAll: { picking = true }, browseRequest: $wantAll) {
            PlusRow(glyph: "🖼", tint: PlusTint.photo, label: "照片".tr) { wantAll = true }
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
