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

    /// 最寬 270，窄螢幕跟可用空間走
    private var width: CGFloat { min(270, UIScreen.main.bounds.width - 96) }
    private let gap: CGFloat = 2

    var body: some View {
        let mine = photos.first?.sender == direct.id
        TimelineView(.periodic(from: Date(), by: 1)) { tick in
            HStack {
                if mine { Spacer(minLength: 48) }
                VStack(alignment: mine ? .trailing : .leading, spacing: 4) {
                    VStack(spacing: gap) {
                        let layout = PhotoAlbum.shared.rows(count: Int32(photos.count)).map { Int(truncating: $0) }
                        ForEach(Array(layout.enumerated()), id: \.offset) { r, n in
                            let first = layout.prefix(r).reduce(0, +)
                            // 每格正方形：一行 2 張的格子比 3 張的大（Android 1.1.441：原本同高 → 直的照片只剩上半）
                            let cell = (width - gap * CGFloat(n - 1)) / CGFloat(n)
                            HStack(spacing: gap) {
                                ForEach(first..<(first + n), id: \.self) { i in
                                    AlbumCell(direct: direct, photo: photos[i])
                                        .frame(width: cell, height: cell).clipped()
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
                ChatPhotoViewer(direct: direct, photos: photos, start: start, groupKey: groupKey) { open = nil }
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

/// 全螢幕看照片（照 Kakao；單張也用這個）：左右滑；上面 ← 送件人＋時間；下面縮圖列（目前那張黃框）＋「第 N 張，共 M 張」；
/// 最下面一排照三星相簿：存到相簿｜分享｜編輯｜刪除（Android 1.1.441、1.1.442）。刪除只刪這一張（本機隱藏；自己還在送的先取消）。
struct ChatPhotoViewer: View {
    let direct: ChatDirect
    let groupKey: String
    let dismiss: () -> Void
    @State private var photos: [ChatDirect.Photo]
    @State private var page: Int
    @State private var confirmDelete = false
    @State private var saved = false
    @State private var editing: UIImage?

    init(direct: ChatDirect, photos: [ChatDirect.Photo], start: Int, groupKey: String, dismiss: @escaping () -> Void) {
        self.direct = direct
        self.groupKey = groupKey
        self.dismiss = dismiss
        _photos = State(initialValue: photos)
        _page = State(initialValue: min(max(0, start), max(0, photos.count - 1)))
    }

    private static let highlight = Color(red: 1, green: 0xD4 / 255, blue: 0x3B / 255)

    var body: some View {
        VStack(spacing: 0) {
            if photos.indices.contains(page) { content(photos[page]) }
        }
        .background(Color.black.ignoresSafeArea())
        .alert("刪除訊息".tr, isPresented: $confirmDelete) {
            Button("取消".tr, role: .cancel) {}
            Button("刪除".tr, role: .destructive) { deleteCurrent() }
        } message: { Text("只從這台裝置的聊天室刪除。".tr) }
        // 編輯後發送（Android 1.1.442）：原尺寸畫好走聊天室的送照片；有描述再送一則文字；編輯器和看圖都關掉
        .fullScreenCover(isPresented: Binding(get: { editing != nil }, set: { if !$0 { editing = nil } })) {
            if let editing {
                PhotoEditor(image: editing, dismiss: { self.editing = nil }) { data, caption in
                    direct.addPhoto(data)
                    if !caption.isEmpty, let g = TalkGroups.shared.group(groupKey) {
                        ChatOutbox.shared.enqueue(g, kind: "text", content: caption)
                    }
                    self.editing = nil
                    dismiss()
                }
            }
        }
    }

    @ViewBuilder private func content(_ current: ChatDirect.Photo) -> some View {
        let who = current.sender == direct.id ? "我".tr : direct.photoRecipientNames([current.sender])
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
                                .overlay(RoundedRectangle(cornerRadius: 6).stroke(Self.highlight, lineWidth: i == page ? 2.5 : 0))
                                .onTapGesture { withAnimation { page = i } }
                                .id(i)
                        }
                    }.padding(.horizontal, 12).padding(.vertical, 3)
                }
                .onAppear { proxy.scrollTo(page, anchor: .center) }
                .onChange(of: page) { p in withAnimation { proxy.scrollTo(p, anchor: .center) } }
            }
            .padding(.top, 8)
            Text("第 {0} 張，共 {1} 張".trf(page + 1, photos.count)).font(.bodyMedium).foregroundStyle(.white).padding(.top, 8)
        }
        HStack(spacing: 0) {
            action(saved ? "checkmark" : "square.and.arrow.down", "存到相簿".tr) { save(current) }
            if let image = direct.image(current) {
                ShareLink(item: Image(uiImage: image), preview: SharePreview("照片".tr, image: Image(uiImage: image))) {
                    label("square.and.arrow.up", "分享".tr)
                }
            } else {
                label("square.and.arrow.up", "分享".tr).opacity(0.4)
            }
            action("slider.horizontal.3", "編輯".tr) { if let image = direct.image(current) { editing = image } }
            action("trash", "刪除".tr) { confirmDelete = true }
        }
        .foregroundStyle(.white).padding(.top, 10).padding(.bottom, 6)
        .onChange(of: page) { _ in saved = false }
    }

    private func action(_ icon: String, _ text: String, _ run: @escaping () -> Void) -> some View {
        Button(action: run) { label(icon, text) }.buttonStyle(.plain)
    }

    private func label(_ icon: String, _ text: String) -> some View {
        VStack(spacing: 4) {
            Image(systemName: icon).font(.system(size: 22))
            Text(text).font(.labelSmall)
        }
        .frame(maxWidth: .infinity, minHeight: 52).contentShape(Rectangle())
    }

    private func save(_ photo: ChatDirect.Photo) {
        guard let image = direct.image(photo) else { return }
        Task {
            do {
                try await PHPhotoLibrary.shared().performChanges { PHAssetChangeRequest.creationRequestForAsset(from: image) }
                saved = true
                UINotificationFeedbackGenerator().notificationOccurred(.success)
            } catch { direct.error = "無法儲存照片".tr }
        }
    }

    /// 只刪這一張：本機隱藏；自己還在送的先取消
    private func deleteCurrent() {
        guard photos.indices.contains(page) else { return }
        let photo = photos.remove(at: page)
        if photo.sender == direct.id { direct.cancelPhoto(photo.id) }
        ChatOutbox.shared.hide("p:" + photo.id, group: groupKey)
        if photos.isEmpty { dismiss() } else { page = min(page, photos.count - 1) }
    }

    private static let time: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "yyyy/MM/dd HH:mm"
        return f
    }()
}
