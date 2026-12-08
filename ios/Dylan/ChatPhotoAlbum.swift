import Photos
import SwiftUI
import TalkCore

/// 一次送好幾張照片：聊天室只放一個方格泡泡（使用者 2026-12-08，照 Kakao；跟 Android 1.1.440 ChatPhotoAlbum 一樣）。
/// 分組、每行幾張都照 talkcore PhotoAlbum。點一張 → 全螢幕從那張開始左右滑；長按 → 刪除整組／收回整組。
struct ChatPhotoAlbumRow: View {
    @ObservedObject var direct: ChatDirect
    let photos: [ChatDirect.Photo]
    let groupKey: String
    @State private var open: Int?

    private let width: CGFloat = 270
    private let gap: CGFloat = 2

    var body: some View {
        let mine = photos.first?.sender == direct.id
        let cell = (width - gap * 2) / 3
        TimelineView(.periodic(from: Date(), by: 1)) { tick in
            HStack {
                if mine { Spacer(minLength: 48) }
                VStack(alignment: mine ? .trailing : .leading, spacing: 4) {
                    VStack(spacing: gap) {
                        let layout = PhotoAlbum.shared.rows(count: Int32(photos.count)).map { Int(truncating: $0) }
                        ForEach(Array(layout.enumerated()), id: \.offset) { r, n in
                            let first = layout.prefix(r).reduce(0, +)
                            HStack(spacing: gap) {
                                ForEach(first..<(first + n), id: \.self) { i in
                                    AlbumCell(direct: direct, photo: photos[i])
                                        .frame(maxWidth: .infinity).frame(height: cell).clipped()
                                        .contentShape(Rectangle())
                                        .onTapGesture { open = i }
                                }
                            }
                        }
                    }
                    .frame(width: width)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                    .contextMenu { actions(mine: mine) }
                    .accessibilityLabel("照片".tr)
                    if mine { status(now: tick.date) }
                }
                if !mine { Spacer(minLength: 48) }
            }
            .padding(.vertical, 4)
        }
        .fullScreenCover(isPresented: Binding(get: { open != nil }, set: { if !$0 { open = nil } })) {
            if let start = open {
                ChatPhotoViewer(direct: direct, photos: photos, start: start, saveable: !mine) { open = nil }
            }
        }
    }

    /// 自己送的：整組的傳送狀態寫一行，重傳／取消一起
    @ViewBuilder private func status(now: Date) -> some View {
        let waiting = photos.filter { !$0.eligiblePeers.isEmpty && $0.cancelled != true }
        if !waiting.isEmpty {
            let busy = waiting.contains { ($0.deadline ?? .distantPast) > now }
            let done = photos.count - waiting.count
            VStack(alignment: .trailing, spacing: 2) {
                Text((busy ? "傳送中 {0}／{1}" : "無法送出 {0}／{1} 張").trf(done, photos.count))
                    .foregroundStyle(busy ? Brand.textMuted : Brand.warning)
                HStack {
                    if !busy { Button("重傳".tr) { waiting.forEach { direct.retryPhoto($0.id) } } }
                    Button("取消傳送".tr) { waiting.forEach { direct.cancelPhoto($0.id) } }
                }
            }
            .font(.bodySmall)
        }
    }

    @ViewBuilder private func actions(mine: Bool) -> some View {
        Button("刪除".tr, role: .destructive) {
            for p in photos {
                if mine { direct.cancelPhoto(p.id) }
                ChatOutbox.shared.hide("p:" + p.id, group: groupKey)
            }
        }
        let recallable = photos.filter { direct.canRecall($0) }
        if !recallable.isEmpty {
            Button("收回".tr, role: .destructive) { Task { for p in recallable { await direct.recallPhoto(p) } } }
        }
    }
}

/// 方格裡的一張（照片還沒收到就灰底）
private struct AlbumCell: View {
    let direct: ChatDirect
    let photo: ChatDirect.Photo

    var body: some View {
        Brand.surfaceHigh.overlay {
            if let image = direct.image(photo) { Image(uiImage: image).resizable().scaledToFill() }
        }
    }
}

/// 全螢幕看照片（照 Kakao）：左右滑；上面 ← 送件人＋時間；下面縮圖列（目前那張有框）＋「第 N 張，共 M 張」；
/// 收到的照片可「全部存到相簿」「存到相簿」，再「完成」。
struct ChatPhotoViewer: View {
    let direct: ChatDirect
    let photos: [ChatDirect.Photo]
    let saveable: Bool
    let dismiss: () -> Void
    @State private var page: Int

    init(direct: ChatDirect, photos: [ChatDirect.Photo], start: Int, saveable: Bool, dismiss: @escaping () -> Void) {
        self.direct = direct
        self.photos = photos
        self.saveable = saveable
        self.dismiss = dismiss
        _page = State(initialValue: min(max(0, start), max(0, photos.count - 1)))
    }

    var body: some View {
        let current = photos[page]
        let who = current.sender == direct.id ? "我".tr : direct.photoRecipientNames([current.sender])
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Button(action: dismiss) {
                    Image(systemName: "arrow.left").font(.system(size: 22, weight: .medium)).foregroundStyle(.white).frame(width: 44, height: 44)
                }.accessibilityLabel("返回".tr)
                VStack(alignment: .leading, spacing: 2) {
                    Text(who).font(.titleMedium.bold()).foregroundStyle(.white).lineLimit(1)
                    if let at = current.created {
                        Text(Self.time.string(from: at)).font(.labelMedium).foregroundStyle(.white.opacity(0.7))
                    }
                }
                Spacer()
            }
            .padding(.horizontal, 8).padding(.vertical, 6)
            TabView(selection: $page) {
                ForEach(photos.indices, id: \.self) { i in
                    Group {
                        if let image = direct.image(photos[i]) { Image(uiImage: image).resizable().scaledToFit() }
                        else { ProgressView().tint(.white) }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .tag(i)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            if photos.count > 1 {
                ScrollViewReader { proxy in
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(photos.indices, id: \.self) { i in
                                AlbumCell(direct: direct, photo: photos[i])
                                    .frame(width: 52, height: 52).clipped()
                                    .clipShape(RoundedRectangle(cornerRadius: 6))
                                    .overlay(RoundedRectangle(cornerRadius: 6).stroke(Brand.cyan, lineWidth: i == page ? 2 : 0))
                                    .onTapGesture { withAnimation { page = i } }
                                    .id(i)
                            }
                        }.padding(.horizontal, 12)
                    }
                    .onAppear { proxy.scrollTo(page, anchor: .center) }
                    .onChange(of: page) { p in withAnimation { proxy.scrollTo(p, anchor: .center) } }
                }
                .padding(.top, 8)
                Text("第 {0} 張，共 {1} 張".trf(page + 1, photos.count)).font(.bodyMedium).foregroundStyle(.white).padding(.top, 8)
            }
            HStack(spacing: 16) {
                Spacer()
                if saveable {
                    if photos.count > 1 { Button("全部存到相簿".tr) { save(photos) } }
                    Button("存到相簿".tr) { save([current]) }
                }
                Button("完成".tr, action: dismiss)
            }
            .foregroundStyle(.white).padding(.horizontal, 16).padding(.vertical, 10)
        }
        .background(Color.black.ignoresSafeArea())
    }

    private func save(_ list: [ChatDirect.Photo]) {
        let images = list.compactMap { direct.image($0) }
        guard !images.isEmpty else { return }
        Task {
            do {
                try await PHPhotoLibrary.shared().performChanges {
                    for image in images { PHAssetChangeRequest.creationRequestForAsset(from: image) }
                }
                UINotificationFeedbackGenerator().notificationOccurred(.success)
            } catch { direct.error = "無法儲存照片".tr }
        }
    }

    private static let time: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "yyyy/MM/dd HH:mm"
        return f
    }()
}
