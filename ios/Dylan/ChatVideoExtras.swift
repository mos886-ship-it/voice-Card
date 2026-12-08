import PhotosUI
import TalkCore
import SwiftUI

// 視訊第一批（跟 Android 1.1.433 一樣）：A 快捷反應、B 通話中「＋」與新訊息提示。

extension View {
    /// 視訊按鈕的底（Android 1.1.444）：深色半透明 #B3141414＋1pt 白色 35% 框
    func videoButton(_ fill: Color = VideoPill.fill) -> some View {
        background(Capsule().fill(fill)).overlay(Capsule().strokeBorder(Color.white.opacity(0.35), lineWidth: 1))
    }
}

/// 視訊畫面的膠囊按鈕（跟 DirectVideoScreen 的一樣大小）
struct VideoPill: View {
    static let fill = Color(red: 0x14 / 255, green: 0x14 / 255, blue: 0x14 / 255).opacity(0.70)
    static let red = Color(red: 0.86, green: 0.2, blue: 0.18)
    let title: String
    var color: Color = VideoPill.fill
    var compact = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title).lineLimit(1).minimumScaleFactor(0.7)
                .padding(.horizontal, compact ? 12 : 16).frame(minHeight: 44)
                .videoButton(color)
        }
    }
}

// MARK: - A 快捷反應

/// 展開的一排 6 個反應（在兩排按鈕上面）；點一個就送給視訊裡的每個人
struct VideoReactionRow: View {
    @ObservedObject var direct: ChatDirect
    let done: () -> Void

    var body: some View {
        let lang = TranslateLangs.source
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                ForEach(VideoReactions.shared.ids, id: \.self) { id in
                    VideoPill(title: VideoReactions.shared.label(id: id, lang: lang), compact: true) {
                        direct.sendReaction(id)
                        done()
                    }
                }
            }.padding(.horizontal, 8)
        }
    }
}

/// 畫面上方收到的反應：「名字：請再說一次」，表情放大；最多 3 則，3 秒淡出
struct VideoReactionStack: View {
    @ObservedObject var direct: ChatDirect

    var body: some View {
        VStack(spacing: 4) {
            ForEach(direct.reactions) { r in
                Text(r.emoji ? r.text : "{0}：{1}".trf(r.name.isEmpty ? "對方".tr : r.name, r.text))
                    .font(r.emoji ? .system(size: 32) : .system(size: 14))
                    .foregroundStyle(.white).lineLimit(1)
                    .padding(.horizontal, 10).padding(.vertical, 3)
                    .background(RoundedRectangle(cornerRadius: 16).fill(.black.opacity(0.8)))
                    .transition(.opacity)
            }
        }
        .animation(.easeOut(duration: 0.35), value: direct.reactions)
        .allowsHitTesting(false)
    }
}

/// 小視窗：只閃表情
struct VideoReactionFlash: View {
    @ObservedObject var direct: ChatDirect

    var body: some View {
        ZStack {
            if let r = direct.reactions.last(where: \.emoji) {
                Text(r.text).font(.system(size: 44)).id(r.id).transition(.scale.combined(with: .opacity))
            }
        }
        .animation(.spring(duration: 0.3), value: direct.reactions)
        .allowsHitTesting(false)
    }
}

// MARK: - B 通話中「＋」

/// 「＋」：跟聊天室同一個配置（最新照片＋清單）；視訊中相機被佔著，沒有拍照格（Android 1.1.435）。
/// 都走聊天室原本的流程（排隊、回條、重送一樣）。開相簿時視訊不斷：相簿是 App 裡的表單，App 還在前景。
struct VideoPlusMenu: View {
    @ObservedObject var direct: ChatDirect
    @Binding var typing: Bool
    var opened: () -> Void = {}
    @State private var open = false
    @State private var picking = false
    @State private var wantAll = false
    @State private var sharing = false

    var body: some View {
        Button { opened(); open = true } label: {
            Text("＋").padding(.horizontal, 14).frame(minHeight: 44)
                .videoButton()
        }
        .accessibilityLabel("傳送到聊天室".tr)
        .disabled(!direct.supported)
        .sheet(isPresented: $open) {
            ChatPlusSheet(camera: false, send: send, dismiss: { open = false }, seeAll: { picking = true }, browseRequest: $wantAll) {
                PlusRow(glyph: "🖼", tint: PlusTint.photo, label: "照片".tr) { wantAll = true }
                PlusRow(glyph: "📍", tint: PlusTint.place, label: "目前位置".tr) { open = false; Task { await direct.sendSpot() } }
                // 視訊第二批（Android 1.1.443）：定格圈選（後鏡頭）、一起看照片（最多 10 張）
                PlusRow(glyph: "✎", tint: PlusTint.photo, label: "定格圈選".tr) {
                    open = false
                    if direct.frontCamera { direct.error = "請先切換到後鏡頭".tr; return }
                    Task { if !(await direct.board.freeze()) { direct.error = "傳送失敗".tr } }
                }
                PlusRow(glyph: "▣", tint: PlusTint.photo, label: "一起看照片".tr) { sharing = true }
                PlusDivider()
                PlusRow(glyph: "💬", tint: PlusTint.text, label: "文字".tr) { open = false; typing = true }
            }
            .plusPhotoPicker(isPresented: $picking) { send($0); open = false }
            .plusPhotoPicker(isPresented: $sharing) { list in
                open = false
                if !list.isEmpty, !direct.board.share(list) { direct.error = "傳送失敗".tr }
            }
        }
    }

    private func send(_ list: [Data]) {
        if list.isEmpty { direct.error = "傳送失敗".tr }
        for d in list { direct.addPhoto(d) }
    }
}

/// 視訊上的小輸入框
struct VideoTextEntry: View {
    let groupKey: String
    @Binding var typing: Bool
    @State private var text = ""
    @FocusState private var focused: Bool

    var body: some View {
        HStack(spacing: 8) {
            TextField("打字…".tr, text: $text, axis: .vertical)
                .lineLimit(1...3).focused($focused)
                .padding(.horizontal, 12).padding(.vertical, 8)
                .background(RoundedRectangle(cornerRadius: 12).fill(.black.opacity(0.65)))
                .foregroundStyle(.white)
            Button("送出".tr) {
                let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !t.isEmpty, let g = TalkGroups.shared.group(groupKey) else { return }
                ChatOutbox.shared.enqueue(g, kind: "text", content: t)
                text = ""
                typing = false
            }.disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            Button("取消".tr) { text = ""; typing = false }
        }
        .padding(.horizontal, 12)
        .onAppear { focused = true }
    }
}

// MARK: - 視訊中收到照片／訊息／位置

struct VideoArrival: Equatable {
    let id: String       // 聊天室裡那一列：m:<seq>／p:<photo>／g:<spot>
    let sender: String
    let kind: String     // photo／text／location
}

extension ChatDirect {
    /// 別人傳來、聊天室裡看得到的東西（跟 Android rememberVideoMessageNotice 一樣：文字、位置、照片）
    func arrivalCandidates() -> [VideoArrival] {
        var list = [VideoArrival]()
        for m in TalkGroups.shared.msgs[groupKey] ?? [] where !m.from.isEmpty && m.from != id && m.seq > 0 {
            if m.kind == "text" { list.append(.init(id: "m:\(m.seq)", sender: m.from, kind: "text")) }
            if m.kind == "location" { list.append(.init(id: "m:\(m.seq)", sender: m.from, kind: "location")) }
        }
        for p in positions.values where p.sender != id && !p.live { list.append(.init(id: "g:" + p.id, sender: p.sender, kind: "location")) }
        for p in photos where p.sender != id { list.append(.init(id: "p:" + p.id, sender: p.sender, kind: "photo")) }
        return list
    }
}

/// 上方的「名字 傳了照片／訊息／位置」：點了縮成小視窗、聊天室跳到那一則
struct VideoArrivalBanner: View {
    @ObservedObject var direct: ChatDirect
    let arrival: VideoArrival
    let open: () -> Void

    var body: some View {
        let raw = direct.photoRecipientNames([arrival.sender])
        let name = raw.isEmpty ? "對方".tr : raw
        let label = switch arrival.kind {
        case "photo": "{0} 傳了照片".trf(name)
        case "location": "{0} 傳了位置".trf(name)
        default: "{0} 傳了訊息".trf(name)
        }
        VideoPill(title: label, color: .black.opacity(0.85), action: open)
            .font(.labelLarge).foregroundStyle(.white)
    }
}

enum VideoArrivalJump {
    /// 縮小視訊、打開聊天室、捲到那一則
    @MainActor static func open(_ arrival: VideoArrival, groupKey: String) {
        ChatVideo.shared.minimized = true
        if TalkGroups.shared.openKey != groupKey { GroupPage.shared.openFromNotification(groupKey) }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.8) {
            ChatJump.shared.target = arrival.id
            ChatJump.shared.highlight = arrival.id.hasPrefix("m:") ? arrival.id : nil
        }
    }
}
