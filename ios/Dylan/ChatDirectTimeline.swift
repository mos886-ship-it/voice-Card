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
                                Image(uiImage: image).resizable().scaledToFit()
                                    .frame(maxWidth: .infinity)
                                    .clipShape(RoundedRectangle(cornerRadius: 10))
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("照片".tr)
                            .contextMenu { photoActions(photo, mine: mine) }
                        }
                        HStack {
                            if mine, photo.recalled != true {
                                status(photo.pending, cancelled: photo.cancelled == true, deadline: photo.deadline, now: tick.date,
                                       retry: { direct.retryPhoto(photo.id) }, cancel: { direct.cancelPhoto(photo.id) })
                            }
                            Spacer(minLength: 0)
                            Menu { photoActions(photo, mine: mine) } label: { MoreActionsIcon() }
                        }
                    }
                    if let position {
                        Button {
                            MKMapItem(placemark: MKPlacemark(coordinate: position.coordinate)).openInMaps()
                        } label: {
                            Label(position.live ? "連續位置".tr : "當下位置".tr, systemImage: "map")
                        }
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
                .font(.bodySmall).padding(8)
                .background(RoundedRectangle(cornerRadius: 12).fill(Brand.surfaceHigh))
                if !mine { Spacer(minLength: 48) }
            }
            .padding(.vertical, 4)
        }
        .sheet(isPresented: $expanded) {
            if let photo, let image = direct.image(photo) {
                VStack {
                    Image(uiImage: image).resizable().scaledToFit()
                    Button("關閉".tr) { expanded = false }
                }.padding()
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
    @ObservedObject private var outbox = ChatOutbox.shared
    let messages: [TalkGroups.Msg]
    let group: TalkGroups.Group?
    let key: String
    let message: (Int) -> AnyView
    let targetPhoto: String?
    @State private var exporting = false

    private struct Row {
        let id: String
        let at: Int64
        var message: Int? = nil
        var photo: ChatDirect.Photo? = nil
        var position: ChatDirect.Position? = nil
        var queued: ChatOutbox.Item? = nil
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
        return (texts + photos + locations + queued).filter { !hidden.contains($0.id) }.sorted { ($0.at, $0.id) < ($1.at, $1.id) }
    }

    var body: some View {
        let list = rows
        let bottom = list.last?.id
        let target = targetPhoto.map { "p:" + $0 }
        let exportable = direct.photos.filter {
            $0.sender != direct.id && $0.recalled != true && !(outbox.hidden[key]?.contains("p:" + $0.id) ?? false)
        }
        VStack(spacing: 0) {
        if !exportable.isEmpty {
            Button("多選照片".tr) { exporting = true }.font(.caption).frame(maxWidth: .infinity, alignment: .trailing)
                .pageColumn()
        }
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    ForEach(list, id: \.id) { row in
                        if let index = row.message { message(index).id(row.id) }
                        else if let item = row.queued { queuedRow(item).id(row.id) }
                        else { ChatDirectTimeline(direct: direct, photo: row.photo, position: row.position, groupKey: key).id(row.id) }
                    }
                }.pageColumn().padding(.vertical, 10)
            }
            .onAppear { if let anchor = target ?? bottom { proxy.scrollTo(anchor, anchor: .bottom) } }
            .onChange(of: bottom) { id in if let id { withAnimation { proxy.scrollTo(id, anchor: .bottom) } } }
            .onChange(of: target) { id in if let id { proxy.scrollTo(id, anchor: .center) } }
        }
        }
        .sheet(isPresented: $exporting) { ChatPhotoExport(direct: direct, photos: exportable) }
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


private struct ChatPhotoExport: View {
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
