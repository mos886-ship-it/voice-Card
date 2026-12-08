import TalkCore
import MapKit
import Photos
import SwiftUI

struct ChatDirectTimeline: View {
    let direct: ChatDirect
    let photo: ChatDirect.Photo?
    let position: ChatDirect.Position?
    let groupKey: String
    @State private var expanded = false

    var body: some View {
        TimelineView(.periodic(from: Date(), by: 1)) { tick in
            let mine = (photo?.sender ?? position?.sender) == direct.id
            HStack {
                if mine { Spacer(minLength: 48) }
                VStack(alignment: .leading, spacing: 5) {
                    if let photo {
                        if photo.recalled == true { Text("已收回".tr).foregroundStyle(Brand.textMuted) }
                        if let image = direct.image(photo) {
                            Button { expanded = true } label: {
                                // 對話裡放縮圖（跟 Android 一樣最高 190），點了才看全圖（使用者 2026-12-07）
                                Image(uiImage: image).resizable().scaledToFit()
                                    .clipShape(RoundedRectangle(cornerRadius: 10))   // 圓角貼著縮圖（縮圖比泡泡窄時也是圓角）
                                    .frame(maxWidth: .infinity, minHeight: 72, maxHeight: 190, alignment: mine ? .trailing : .leading)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("照片".tr)
                            .contextMenu { photoActions(photo, mine: mine) }
                        }
                        HStack {
                            if mine, photo.recalled != true {
                                VStack(alignment: .leading, spacing: 4) {
                                    let delivered = photo.delivered ?? []
                                    let previews = (photo.previewsReceived ?? []).subtracting(delivered)
                                    let declined = Set((photo.decisions ?? [:]).filter { $0.value == "declined" }.keys)
                                    let paused = Set((photo.decisions ?? [:]).filter { $0.value == "paused" }.keys).subtracting(delivered)
                                    let awaiting = (photo.offersSent ?? []).subtracting(previews).subtracting(delivered)
                                        .subtracting(Set((photo.decisions ?? [:]).keys))
                                    if !awaiting.isEmpty { Text("已發出照片邀請：{0}".trf(direct.photoRecipientNames(awaiting))) }
                                    if !previews.isEmpty { Text("縮圖已送達：{0}".trf(direct.photoRecipientNames(previews))) }
                                    if !delivered.isEmpty { Text("完整照片已送達：{0}".trf(direct.photoRecipientNames(delivered))) }
                                    if !declined.isEmpty { Text("對方已拒絕：{0}".trf(direct.photoRecipientNames(declined))) }
                                    if !paused.isEmpty { Text("對方已取消下載：{0}".trf(direct.photoRecipientNames(paused))) }
                                    if !photo.eligiblePeers.isEmpty {
                                        if photo.eligiblePeers.allSatisfy({ previews.contains($0) && photo.decisions?[$0] != "requested" }) {
                                            Text("等待對方下載完整照片".tr)
                                        } else {
                                            status(photo.eligiblePeers, cancelled: photo.cancelled == true, deadline: photo.deadline, now: tick.date,
                                                   retry: { direct.retryPhoto(photo.id) }, cancel: { direct.cancelPhoto(photo.id) })
                                        }
                                    }
                                }
                            }
                            Spacer(minLength: 0)
                            Menu { photoActions(photo, mine: mine) } label: { MoreActionsIcon() }
                        }
                    }
                    if let position {
                        // 地圖縮圖，點了開 Apple 地圖（使用者 2026-12-07：位置也用縮圖；原本的「查看地圖」按鈕拿掉）
                        Button {
                            MKMapItem(placemark: MKPlacemark(coordinate: position.coordinate)).openInMaps()
                        } label: {
                            ChatMapThumbnail(coordinate: position.coordinate).frame(minWidth: 200)
                        }
                        .buttonStyle(.plain)
                        Text(position.live ? "連續位置".tr : "當下位置".tr).foregroundStyle(Brand.textMuted)
                        if let expires = position.expires {
                            if expires <= tick.date { Text("已停止分享".tr) }
                            else if mine { Button("停止分享位置".tr) { direct.stopLocation() } }
                            else if position.stale <= tick.date { Text("位置已過時".tr) }
                        } else if mine {
                            status(position.pending, cancelled: position.cancelled == true, deadline: position.deadline, now: tick.date,
                                   retry: { direct.retrySpot(position.id) }, cancel: { direct.cancelSpot(position.id) })
                        }
                    }
                }
                // 泡泡最寬 245（跟 Android 一樣），只佔自己那一邊，才看得出是誰送的（使用者 2026-12-07：iPad 上地圖撐太寬）
                .frame(maxWidth: 229, alignment: .leading)
                .font(.bodySmall).padding(8)
                .background(RoundedRectangle(cornerRadius: 12).fill(Brand.surfaceHigh))
                if !mine { Spacer(minLength: 48) }
            }
            .padding(.vertical, 4)
        }
        // 點縮圖看全圖：整個螢幕、黑底、照片照比例放到最大，底部按鈕（跟 Android ChatPhotoDialog 一樣，使用者 2026-12-07）
        .fullScreenCover(isPresented: $expanded) {
            if let photo, let image = direct.image(photo) {
                let mine = photo.sender == direct.id
                FullScreenPhoto(image: image, dismiss: { expanded = false }) {
                    if !mine {
                        Button("完成".tr) { expanded = false }
                        Button("存到相簿".tr) {
                            Task {
                                do { try await PHPhotoLibrary.shared().performChanges { PHAssetChangeRequest.creationRequestForAsset(from: image) } }
                                catch { direct.error = "無法儲存照片".tr }
                                expanded = false
                            }
                        }
                    } else {
                        Button("完成".tr) { expanded = false }
                    }
                }
            }
        }
    }

    @ViewBuilder private func photoActions(_ photo: ChatDirect.Photo, mine: Bool) -> some View {
        if !mine, let image = direct.image(photo) {
            Button("儲存照片".tr) {
                Task {
                    do { try await PHPhotoLibrary.shared().performChanges { PHAssetChangeRequest.creationRequestForAsset(from: image) } }
                    catch { direct.error = "無法儲存照片".tr }
                }
            }
        }
        Button("刪除".tr, role: .destructive) {
            if mine { direct.cancelPhoto(photo.id) }
            ChatOutbox.shared.hide("p:" + photo.id, group: groupKey)
        }
        if direct.canRecall(photo) {
            Button("收回".tr, role: .destructive) { Task { await direct.recallPhoto(photo) } }
        }
    }

    @ViewBuilder private func status(_ pending: Set<String>, cancelled: Bool, deadline: Date?, now: Date,
                                     retry: @escaping () -> Void, cancel: @escaping () -> Void) -> some View {
        if pending.isEmpty { Text("已送出".tr).foregroundStyle(Brand.textMuted) }
        else if cancelled { Text("已取消".tr).foregroundStyle(Brand.textMuted) }
        else if (deadline ?? .distantPast) > now {
            HStack { Text("傳送中".tr); Button("取消傳送".tr, action: cancel) }
        } else {
            HStack {
                Text("無法送出".tr).foregroundStyle(Brand.warning)
                Button("重傳".tr, action: retry)
                Button("取消傳送".tr, action: cancel)
            }
        }
    }
}

struct ChatTimelineRows: View {
    @ObservedObject var direct: ChatDirect
    @ObservedObject private var notices = ChatNotifications.shared
    @ObservedObject private var outbox = ChatOutbox.shared
    let messages: [TalkGroups.Msg]
    let group: TalkGroups.Group?
    let key: String
    /// 第幾則、排版（一串的第一則、要不要顯示時間；TalkCore ChatFormat.layout）
    let message: (Int, ChatFormat.RowLayout) -> AnyView
    let me: String?
    @ObservedObject private var jump = ChatJump.shared
    let targetPhoto: String?

    private struct Row {
        let id: String
        let at: Int64
        var message: Int? = nil
        var photo: ChatDirect.Photo? = nil
        var position: ChatDirect.Position? = nil
        var queued: ChatOutbox.Item? = nil
        var album: [ChatDirect.Photo]? = nil
    }

    private var rows: [Row] {
        let texts = messages.indices.map { Row(id: "m:\(messages[$0].seq)", at: messages[$0].at, message: $0) }
        let photos = direct.photos.map { Row(id: "p:" + $0.id, at: Int64(($0.created ?? .distantPast).timeIntervalSince1970 * 1000), photo: $0) }
        let locations = direct.positions.values.map { Row(id: "g:" + $0.id, at: Int64($0.created.timeIntervalSince1970 * 1000), position: $0) }
        let hidden = outbox.hidden[key] ?? []
        let clients = Set(messages.compactMap(\.client))
        let sequences = Set(messages.map(\.seq))
        let queued = outbox.items.filter {
            $0.group == key && !clients.contains($0.id) && $0.seq.map(sequences.contains) != true
        }.map { Row(id: "q:" + $0.id, at: $0.at, queued: $0) }
        let sorted = (texts + photos + locations + queued).filter { !hidden.contains($0.id) }.sorted { ($0.at, $0.id) < ($1.at, $1.id) }
        // 同一個人連續的照片（60 秒內、沒收回、兩張以上）併成一個相簿泡泡（使用者 2026-12-08，照 Kakao；talkcore PhotoAlbum）
        let groups = PhotoAlbum.shared.groups(rows: sorted.map { r in
            if let p = r.photo { return PhotoAlbum.Spot(from: p.sender, at: r.at, photo: true, recalled: p.recalled == true) }
            return PhotoAlbum.Spot(from: "", at: r.at, photo: false, recalled: false)
        })
        guard !groups.isEmpty else { return sorted }
        var out = [Row](), i = 0
        for range in groups {
            let first = Int(range.first), last = Int(range.last)
            while i < first { out.append(sorted[i]); i += 1 }
            let album = sorted[first...last].compactMap(\.photo)
            out.append(Row(id: "a:" + album[0].id, at: sorted[last].at, album: album))
            i = last + 1
        }
        while i < sorted.count { out.append(sorted[i]); i += 1 }
        return out
    }

    /// 相簿裡的照片：通知、搜尋跳到 p:<id> 時改跳到那個相簿
    private func rowID(_ id: String, in list: [Row]) -> String {
        guard id.hasPrefix("p:") else { return id }
        return list.first { $0.album?.contains { "p:" + $0.id == id } == true }?.id ?? id
    }

    var body: some View {
        let list = rows
        let bottom = list.last?.id
        // 排版規則跟 Android 同一份（照片、位置也算一列；自己的用 me）
        let layout = ChatFormat.companion.layout(rows: list.map { r in
            if let i = r.message {
                let m = messages[i]
                let system = !["text", "sticker", "location", "recalled", "voice", "video"].contains(m.kind)
                return ChatFormat.RowSpot(from: m.from, at: r.at, system: system)
            }
            let from = r.photo?.sender ?? r.album?.first?.sender ?? r.position?.sender ?? (me ?? "")
            return ChatFormat.RowSpot(from: from == direct.id ? (me ?? from) : from, at: r.at, system: false)
        })
        let target = targetPhoto.map { rowID("p:" + $0, in: list) }
        VStack(spacing: 0) {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    ForEach(Array(list.enumerated()), id: \.element.id) { n, row in
                        if let index = row.message { message(index, layout[n]).id(row.id) }
                        else if let item = row.queued { queuedRow(item).id(row.id) }
                        else if let album = row.album { ChatPhotoAlbumRow(direct: direct, photos: album, groupKey: key).id(row.id) }
                        else { ChatDirectTimeline(direct: direct, photo: row.photo, position: row.position, groupKey: key).id(row.id) }
                    }
                    if !notices.autoPhotos {
                        ForEach(manualOffers) { choice in
                            HStack {
                                Button("查看縮圖".tr) { notices.pendingChoice = choice }
                                if notices.decision(choice) == "requested" {
                                    Button("取消下載".tr) { notices.updateChoice(choice, status: "paused") }
                                }
                            }.padding(.vertical, 6)
                        }
                    }
                }.pageColumn().padding(.vertical, 10)
            }
            .onAppear { if let anchor = target ?? bottom { proxy.scrollTo(anchor, anchor: .bottom) } }
            .onChange(of: bottom) { id in if let id { withAnimation { proxy.scrollTo(id, anchor: .bottom) } } }
            .onChange(of: target) { id in if let id { proxy.scrollTo(id, anchor: .center) } }
            // 點引用、搜尋 ↑↓：跳到那一則
            .onChange(of: jump.target) { id in
                guard let id else { return }
                withAnimation { proxy.scrollTo(rowID(id, in: list), anchor: .center) }
                jump.target = nil
            }
        }
        }
        .overlay {
            if !notices.autoPhotos, let choice = notices.pendingChoice, manualOffers.contains(choice) {
                Color.black.opacity(0.25).ignoresSafeArea().onTapGesture { notices.pendingChoice = nil }
                GlassCard {
                    if let preview = choice.previewImage {
                        Image(uiImage: preview).resizable().scaledToFit().frame(maxHeight: 150)
                            .accessibilityLabel("照片縮圖".tr)
                    } else {
                        Text("完整照片尚未接收".tr)
                    }
                    if notices.decision(choice) == "requested" {
                        Button("取消下載".tr) { notices.updateChoice(choice, status: "paused") }
                    } else {
                        Button("下載完整照片".tr) { notices.updateChoice(choice, status: "requested") }
                        Button("拒絕接收".tr, role: .destructive) { notices.updateChoice(choice, status: "declined") }
                    }
                    Button("稍後".tr) { notices.pendingChoice = nil }
                }.padding(24)
            }
        }
    }

    private var manualOffers: [ChatNotifications.PhotoChoice] {
        notices.choices.filter { offer in
            offer.key == key && notices.decision(offer) != "declined" &&
            !direct.photos.contains(where: { $0.sender == offer.sender && $0.id == offer.photo })
        }
    }

    private func queuedRow(_ item: ChatOutbox.Item) -> some View {
        VStack(alignment: .trailing, spacing: 6) {
            Text(item.kind == "sticker" ? String(item.content.dropFirst(2)) : item.content)
            HStack {
                if item.cancelled { Text("已取消".tr) }
                else if item.seq != nil { Text("已送出".tr) }
                else if outbox.sending.contains(item.id) { Text("傳送中".tr) }
                else {
                    Text("無法送出".tr).foregroundStyle(Brand.warning)
                    if let group { Button("重傳".tr) { outbox.retry(item, group: group) } }
                    Button("取消傳送".tr) { outbox.cancel(item) }
                }
                if !outbox.sending.contains(item.id) {
                    Button("刪除".tr, role: .destructive) {
                        outbox.cancel(item)
                        outbox.hide("q:" + item.id, group: key)
                    }
                }
            }.font(.caption)
        }.padding(8).frame(maxWidth: .infinity, alignment: .trailing)
    }
}


struct ChatPhotoExport: View {
    let direct: ChatDirect
    let photos: [ChatDirect.Photo]
    @Environment(\.dismiss) private var dismiss
    @State private var selection = Set<String>()

    var body: some View {
        NavigationStack {
            List(photos) { photo in
                if let image = direct.image(photo) {
                    Button {
                        if selection.remove(photo.id) == nil { selection.insert(photo.id) }
                    } label: {
                        HStack {
                            Image(uiImage: image).resizable().scaledToFit().frame(width: 90, height: 64)
                            Spacer()
                            Image(systemName: selection.contains(photo.id) ? "checkmark.circle.fill" : "circle")
                        }
                    }
                }
            }
            .navigationTitle("多選照片".tr)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消".tr) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("儲存照片".tr, action: save).disabled(selection.isEmpty)
                }
            }
        }
    }

    private func save() {
        let images = photos.filter { selection.contains($0.id) }.compactMap(direct.image)
        guard !images.isEmpty else { return }
        Task {
            do {
                try await PHPhotoLibrary.shared().performChanges {
                    for image in images { PHAssetChangeRequest.creationRequestForAsset(from: image) }
                }
                dismiss()
            } catch { direct.error = "無法儲存照片".tr; dismiss() }
        }
    }
}

/// 全螢幕看照片：黑底、照片照比例放到最大，按鈕靠右放在底部（白字）。聊天照片與送出前的草稿共用。
struct FullScreenPhoto<Buttons: View>: View {
    let image: UIImage
    let dismiss: () -> Void
    @ViewBuilder let buttons: () -> Buttons

    var body: some View {
        ZStack(alignment: .bottom) {
            Color.black.ignoresSafeArea()
            Image(uiImage: image).resizable().scaledToFit()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(.bottom, 64)
                .accessibilityLabel("照片".tr)
            HStack(spacing: 22) {
                Spacer()
                buttons()
            }
            .font(.labelLarge).foregroundStyle(.white).tint(.white)
            .padding(.horizontal, 20).padding(.bottom, 16)
        }
    }
}
