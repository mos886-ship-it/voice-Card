import MapKit
import SwiftUI

struct ChatDirectTimeline: View {
    let direct: ChatDirect
    let photo: ChatDirect.Photo?
    let position: ChatDirect.Position?
    @State private var expanded = false

    var body: some View {
        TimelineView(.periodic(from: Date(), by: 1)) { tick in
            let mine = (photo?.sender ?? position?.sender) == direct.id
            HStack {
                if mine { Spacer(minLength: 48) }
                VStack(alignment: .leading, spacing: 5) {
                    if let photo {
                        if let image = direct.image(photo) {
                            Button { expanded = true } label: {
                                Image(uiImage: image).resizable().scaledToFit().frame(maxWidth: 185, maxHeight: 156)
                                    .clipShape(RoundedRectangle(cornerRadius: 10))
                            }.buttonStyle(.plain).accessibilityLabel("照片".tr)
                        }
                        if mine {
                            status(photo.pending, deadline: photo.deadline, now: tick.date) { direct.retryPhoto(photo.id) }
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
                            status(position.pending, deadline: position.deadline, now: tick.date) { direct.retrySpot(position.id) }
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

    @ViewBuilder private func status(_ pending: Set<String>, deadline: Date?, now: Date, retry: @escaping () -> Void) -> some View {
        if pending.isEmpty { Text("已送出".tr).foregroundStyle(Brand.textMuted) }
        else if (deadline ?? .distantPast) > now { Text("傳送中".tr).foregroundStyle(Brand.textMuted) }
        else {
            HStack {
                Text("無法送出".tr).foregroundStyle(Brand.warning)
                Button("重傳".tr, action: retry)
            }
        }
    }
}

struct ChatTimelineRows: View {
    @ObservedObject var direct: ChatDirect
    let messages: [TalkGroups.Msg]
    let message: (Int) -> AnyView
    let targetPhoto: String?

    private struct Row {
        let id: String
        let at: Int64
        var message: Int? = nil
        var photo: ChatDirect.Photo? = nil
        var position: ChatDirect.Position? = nil
    }

    private var rows: [Row] {
        let texts = messages.indices.map { Row(id: "m:\(messages[$0].seq)", at: messages[$0].at, message: $0) }
        let photos = direct.photos.map { Row(id: "p:" + $0.id, at: Int64(($0.created ?? .distantPast).timeIntervalSince1970 * 1000), photo: $0) }
        let locations = direct.positions.values.map { Row(id: "g:" + $0.id, at: Int64($0.created.timeIntervalSince1970 * 1000), position: $0) }
        return (texts + photos + locations).sorted { ($0.at, $0.id) < ($1.at, $1.id) }
    }

    var body: some View {
        let list = rows
        let bottom = list.last?.id
        let target = targetPhoto.map { "p:" + $0 }
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    ForEach(list, id: \.id) { row in
                        if let index = row.message { message(index).id(row.id) }
                        else { ChatDirectTimeline(direct: direct, photo: row.photo, position: row.position).id(row.id) }
                    }
                }.pageColumn().padding(.vertical, 10)
            }
            .onAppear { if let anchor = target ?? bottom { proxy.scrollTo(anchor, anchor: .bottom) } }
            .onChange(of: bottom) { id in if let id { withAnimation { proxy.scrollTo(id, anchor: .bottom) } } }
            .onChange(of: target) { id in if let id { proxy.scrollTo(id, anchor: .center) } }
        }
    }
}
