import PhotosUI
import SwiftUI
import TalkCore

/// 聊天室（照 Android `V2Chat.kt`）：送字、回覆、收回、照片、語音輸入、已讀、翻譯（只用已裝好的 Apple 翻譯，模擬器沒有就不翻）。
/// 訊息規則全在 talkcore `V2ChatSession`（經 V2Apple 的 iOS 轉呼叫：例外在 Kotlin 那邊接住）。
struct V2Chat: View {
    @ObservedObject var model: V2Model
    let room: Int32
    let title: String
    let launch: (() -> Void)?
    let open: (String) -> Void

    @State private var session: V2ChatSession?
    @State private var translated: [Int32: String] = [:]
    @State private var text = ""
    @State private var reply: Int32?
    @State private var client: String?
    @State private var selected: Int32?
    @State private var highlighted: Int32?
    @State private var busy = false
    @State private var failed = false
    @State private var stickers = false
    @State private var legacyText = false
    @State private var pendingPhoto: String?
    @State private var expanded: String?
    @State private var mediaError: String?
    @State private var picks: [PhotosPickerItem] = []
    @State private var picker = false
    @State private var atBottom = true
    @StateObject private var voice = VoiceNote()
    private let poll = Timer.publish(every: 0.5, on: .main, in: .common).autoconnect()

    private var actor: Int32 { model.actor }
    private var draftKey: String { "v2-chat-draft:\(actor):\(room)" }
    private var history: [V2Message] {
        guard model.state.canChat(actor: actor, room: room) else { return [] }
        return model.state.chat(actor: actor, id: room)
    }

    var body: some View {
        let items = history
        let byId = Dictionary(items.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 9) {
                RoomIcon(icon: "‹", label: "返回") { open("back") }
                V2Label("正在看：".tr + title, 17, Paper.navy, 700, maxLines: 1, literal: true).frame(maxWidth: .infinity, alignment: .leading)
                RoomIcon(icon: "📹", label: "視訊通話") { open("call") }
            }
            .padding(.top, 10)
            thread(items, byId)
            .accessibilityIdentifier("thread")
            if failed { Note("未儲存") }
            if let e = mediaError ?? voice.error { Note(e) }
            if let id = reply {
                HStack {
                    V2Label("↳ " + (byId[id]?.text ?? ""), 14, Paper.second, 500, maxLines: 1, literal: true).frame(maxWidth: .infinity, alignment: .leading)
                    PaperPill(label: "取消回覆", small: true) { reply = nil; client = nil }
                }
            }
            HStack(spacing: 8) {
                PaperPill(label: "顯示貼圖", on: stickers, small: true) { stickers.toggle() }
                if let launch { PaperPill(label: "發起活動", small: true, click: launch) }
            }
            .padding(.top, 8)
            if stickers {
                VStack(alignment: .leading, spacing: 6) {
                    V2Toggle(label: "舊版文字預覽", value: legacyText) { legacyText.toggle() }
                    Note("請到使用者頁啟用貼圖")   // iOS 還沒有貼圖草稿（Android StickerDrafts）
                }
                .frame(maxHeight: 190)
            }
            composer.padding(.top, 8).padding(.bottom, 18)
        }
        .padding(.horizontal, 18)
        .sheet(item: Binding(get: { expanded.map(PhotoKey.init) }, set: { expanded = $0?.id })) { key in
            RoomPhoto(id: key.id, expanded: true).onTapGesture { expanded = nil }
        }
        .photosPicker(isPresented: $picker, selection: $picks, maxSelectionCount: 1, matching: .images)
        .onChange(of: picks) { items in
            guard let item = items.first else { return }
            picks = []
            Task {
                let data = try? await item.loadTransferable(type: Data.self)
                pendingPhoto = data.flatMap(V2ChatMedia.importPhoto)
                mediaError = pendingPhoto == nil ? "沒有可用的相片".tr : nil
            }
        }
        .onAppear(perform: start)
        .onDisappear { session?.close(); saveDraft() }
        .onReceive(poll) { _ in refreshTranslations() }
        .onChange(of: model.state.revision) { _ in try? session?.receiveChecked(workspace: model.state) }
    }

    private func thread(_ items: [V2Message], _ byId: [Int32: V2Message]) -> some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    if room <= -10000 { PreviewHistory(room: room) }
                    ForEach(items, id: \.id) { msg in bubble(msg, byId: byId, proxy: proxy).id(msg.id) }
                    Color.clear.frame(height: 1).id("bottom")
                        .onAppear { atBottom = true }.onDisappear { atBottom = false }
                }
            }
            .onAppear { proxy.scrollTo("bottom", anchor: .bottom) }
            .onChange(of: items.last?.id) { _ in followNewest(items, proxy) }
            .overlay(alignment: .bottomTrailing) { if !atBottom { latestButton(proxy) } }
        }
    }

    private func followNewest(_ items: [V2Message], _ proxy: ScrollViewProxy) {
        guard let last = items.last else { return }
        let mine: Bool = last.author == actor
        if mine || atBottom { withAnimation { proxy.scrollTo("bottom", anchor: .bottom) } }
        markRead()
    }

    /// 捲上去看舊訊息時，右下角回到最新（有未讀顯示件數）。
    private func latestButton(_ proxy: ScrollViewProxy) -> some View {
        let unread = Int(v2Inbox(model.state, actor).first { $0.room == room }?.unread ?? 0)
        let label = unread > 0 ? "↓ " + (unread > 99 ? "99+" : String(unread)) : "↓"
        return Button {
            selected = nil
            withAnimation { proxy.scrollTo("bottom", anchor: .bottom) }
        } label: {
            V2Label(label, 15, unread > 0 ? Paper.blue : Paper.navy, 900, literal: true)
                .padding(.horizontal, 10).frame(minWidth: 40, minHeight: 40)
                .background(Capsule().fill(Paper.card)).overlay(Capsule().stroke(Paper.line, lineWidth: 1))
        }
        .buttonStyle(.plain).padding(8)
        .accessibilityLabel("回到最新訊息".tr).accessibilityIdentifier("latest")
    }

    // MARK: 訊息泡泡

    @ViewBuilder private func bubble(_ msg: V2Message, byId: [Int32: V2Message], proxy: ScrollViewProxy) -> some View {
        let mine = msg.author == actor
        VStack(alignment: mine ? .trailing : .leading, spacing: 0) {
            ChatBubble(name: v2Name(msg.author), mine: mine, color: mine ? Paper.navy : msg.author % 2 == 0 ? Paper.green : Paper.blue,
                       highlight: highlighted == msg.id) {
                if msg.recalled {
                    V2Label("已收回", 14, Paper.muted, 400)
                } else {
                    if let id = msg.reply?.int32Value {
                        let parent = byId[id]
                        V2Label("↳ " + (parent == nil || parent!.recalled ? "已收回".tr : parent!.text), 13, Paper.muted, 500, maxLines: 2, literal: true)
                            .onTapGesture {
                                guard let parent, !parent.recalled else { return }
                                selected = nil
                                withAnimation { proxy.scrollTo(parent.id, anchor: .center) }
                                highlighted = parent.id
                                DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { if highlighted == parent.id { highlighted = nil } }
                            }
                        HairLine().padding(.vertical, 5)
                    }
                    if let photo = msg.imageId {
                        RoomPhoto(id: photo).onTapGesture { selected = msg.id; expanded = photo }
                    } else if let sticker = msg.sticker, !legacyText {
                        Note("[\(sticker.label)]", literal: true)
                    } else {
                        V2Label(msg.text, 14.88, Paper.navy, 400, 24.5, literal: true)
                    }
                    if let tr = translated[msg.id] {
                        TranslationDivider()
                        V2Label(tr, 12.8, Paper.muted, 400, 21, literal: true).accessibilityIdentifier("translation\(msg.id)")
                    }
                }
            }
            .onTapGesture { selected = selected == msg.id ? nil : msg.id }
            .accessibilityIdentifier("bubble\(msg.id)")
            if selected == msg.id && !msg.recalled {
                HStack(spacing: 8) {
                    PaperPill(label: "回覆", small: true) { reply = msg.id; selected = nil; client = nil }
                    if mine { PaperPill(label: "收回", small: true) { submit { try await session?.recallChecked(seq: msg.id); selected = nil } } }
                }
                .padding(.top, 6)
            }
        }
        .frame(maxWidth: .infinity, alignment: mine ? .trailing : .leading)
    }

    // MARK: 輸入列

    @ViewBuilder private var composer: some View {
        if let pending = pendingPhoto {
            HStack(spacing: 9) {
                RoomPhoto(id: pending).frame(width: 72, height: 72).clipped()
                PaperPill(label: "取消") { pendingPhoto = nil }
                PaperPill(label: "傳送", on: true) {
                    if session?.attachPhoto(id: pending, reply: reply.map { KotlinInt(int: $0) }) == true {
                        pendingPhoto = nil; reply = nil; client = nil; failed = false
                    } else { failed = true }
                }
            }
        } else {
            HStack(spacing: 9) {
                TextField("", text: Binding(get: { text }, set: { if $0 != text { client = nil }; text = String($0.prefix(300)); stickers = false }),
                          prompt: Text("說話或打字，大D 即時翻譯…".tr).foregroundColor(Paper.muted), axis: .vertical)
                    .lineLimit(1...3).font(.system(size: 16)).foregroundStyle(Paper.navy)
                    .submitLabel(.send).onSubmit(sendText)
                    .accessibilityIdentifier("訊息")
                if !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    PaperPill(label: "傳送", on: true, click: sendText)
                } else {
                    RoomIcon(icon: voice.on ? "■" : "🎙", label: "語音輸入") { dictate() }
                    RoomIcon(icon: "📷", label: "傳照片") { stickers = false; picker = true }
                }
            }
            .padding(.horizontal, 15).padding(.vertical, 8).frame(minHeight: 72)
            .background(Paper.round(18).fill(Paper.card).shadow(color: .black.opacity(0.12), radius: 1.5, y: 1))
            .overlay(Paper.round(18).stroke(Paper.line, lineWidth: 1))
        }
    }

    // MARK: 動作

    private func start() {
        text = UserDefaults.standard.string(forKey: draftKey) ?? ""
        guard session == nil, model.state.canChat(actor: actor, room: room) else { return }
        let m = model
        let s = V2AppleKt.iosChatSession(actor: actor, room: room, spoken: TranslateLangs.source,
                                         current: { m.state },
                                         commit: { next in KotlinBoolean(bool: m.save { _ in next }) },
                                         clock: { KotlinLong(value: Int64(Date().timeIntervalSince1970 * 1000)) },
                                         translate: { body, src, done in
                                             TalkGroups.shared.translate(text: body, src: src, target: TranslateLangs.source) { out in _ = done(out) }
                                         })
        session = s
        try? s.receiveChecked(workspace: model.state)
        markRead()
        #if DEBUG
        // 測試：啟動參數 -v2send <文字> 自動送一句（驗證送出、存檔、已讀）
        if let auto = UserDefaults.standard.string(forKey: "v2send"), !auto.isEmpty {
            UserDefaults.standard.removeObject(forKey: "v2send")
            text = auto
            DispatchQueue.main.asyncAfter(deadline: .now() + 1) { sendText() }
        }
        #endif
    }

    private func refreshTranslations() {
        guard let s = session, let st = s.state.value as? ChatState, let rows = st.msgs[s.key] else { return }
        var out: [Int32: String] = [:]
        for r in rows { if let t = r.translated { out[r.seq] = t } }
        if out != translated { translated = out }
    }

    private func markRead() {
        let last = history.last?.id ?? 0
        let marks = model.state.chatReads[KotlinInt(int: actor)] as? [KotlinInt: KotlinInt]
        guard marks?[KotlinInt(int: room)]?.int32Value != last else { return }
        model.save { w in
            (try? w.readChatChecked(actor: actor, room: room)) ?? w
        }
    }

    private func submit(_ op: @escaping () async throws -> Void) {
        guard !busy else { return }
        busy = true
        Task {
            do { try await op(); failed = false } catch { failed = true }
            busy = false
        }
    }

    private func sendText() {
        let draft = text
        let parent = reply
        guard !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, let s = session else { return }
        submit {
            let request = client ?? UUID().uuidString
            client = request
            _ = try await s.sendChecked(client: request, text: draft, sticker: nil, reply: parent.map { KotlinInt(int: $0) })
            client = nil
            if text == draft { text = "" }
            if reply == parent { reply = nil }
            saveDraft()
        }
    }

    private func dictate() {
        mediaError = nil
        if voice.on {
            if let (words, _) = voice.finish() { text = String((text + words).prefix(300)); client = nil }
            else { mediaError = "語音辨識失敗".tr }
        } else { voice.start() }
    }

    private func saveDraft() {
        if text.isEmpty { UserDefaults.standard.removeObject(forKey: draftKey) } else { UserDefaults.standard.set(text, forKey: draftKey) }
    }
}

private struct PhotoKey: Identifiable { let id: String }

/// 虛線分隔（譯文上面）。
struct TranslationDivider: View {
    var body: some View {
        Line().stroke(Paper.line, style: StrokeStyle(lineWidth: 1, dash: [3, 2])).frame(height: 1).padding(.top, 6).padding(.bottom, 5)
    }
    private struct Line: Shape {
        func path(in r: CGRect) -> Path { var p = Path(); p.move(to: CGPoint(x: 0, y: r.midY)); p.addLine(to: CGPoint(x: r.maxX, y: r.midY)); return p }
    }
}

struct RoomIcon: View {
    let icon: String
    let label: String
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            Circle().fill(Paper.card).frame(width: 40, height: 40).overlay(Circle().stroke(Paper.line, lineWidth: 1))
                .overlay(V2Label(icon, 16, Paper.navy, 700, literal: true))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label.tr).accessibilityIdentifier(label)
    }
}

/// 聊天泡泡：別人的在左（頭像在左），自己的在右；自己的一角是尖的。
struct ChatBubble<Content: View>: View {
    let name: String
    let mine: Bool
    let color: Color
    var highlight = false
    @ViewBuilder var content: Content
    var body: some View {
        let shape = UnevenRoundedRectangle(topLeadingRadius: mine ? 16 : 4, bottomLeadingRadius: 16, bottomTrailingRadius: 16,
                                           topTrailingRadius: mine ? 4 : 16, style: .continuous)
        HStack(alignment: .top, spacing: 9) {
            if mine { Spacer(minLength: 0) } else { avatar }
            VStack(alignment: .leading, spacing: 0) {
                V2Label(name, 13, Paper.navy, 900, 21, literal: true)
                content
            }
            .padding(.horizontal, 14).padding(.vertical, 11)
            .frame(maxWidth: 277, alignment: .leading)
            .background(shape.fill(mine ? Paper.cream : Paper.card).shadow(color: .black.opacity(0.12), radius: 1.5, y: 1))
            .overlay(shape.stroke(highlight ? Paper.blue : Paper.line, lineWidth: highlight ? 2 : 1))
            .fixedSize(horizontal: false, vertical: true)
            if mine { avatar } else { Spacer(minLength: 0) }
        }
        .padding(.top, 14)
    }
    private var avatar: some View {
        Circle().fill(color).frame(width: 36, height: 36).overlay(V2Label(String(name.prefix(1)), 15, Paper.card, 900, literal: true))
    }
}

/// 聊天照片（照 Android `V2ChatMedia.kt`）：只存在 App 自己的資料夾（不放進文字傳輸），檔名是 32 位十六進位。
enum V2ChatMedia {
    static func file(_ id: String) -> URL? {
        guard id.range(of: "^[a-f0-9]{32}$", options: .regularExpression) != nil else { return nil }
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("simulation-chat", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent(id + ".jpg")
    }

    /// 存成 JPEG（長邊最多 1600），回傳 id；不是圖就回 nil。
    static func importPhoto(_ data: Data) -> String? {
        guard let image = UIImage(data: data) else { return nil }
        let scale = min(1, 1600 / max(image.size.width, image.size.height))
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        let resized = UIGraphicsImageRenderer(size: size).image { _ in image.draw(in: CGRect(origin: .zero, size: size)) }
        let id = UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
        guard let url = file(id), let jpg = resized.jpegData(compressionQuality: 0.85), (try? jpg.write(to: url)) != nil else { return nil }
        return id
    }
}

struct RoomPhoto: View {
    let id: String
    var expanded = false
    var body: some View {
        if let url = V2ChatMedia.file(id), let image = UIImage(contentsOfFile: url.path) {
            Image(uiImage: image).resizable().scaledToFit()
                .frame(maxWidth: expanded ? .infinity : 210, maxHeight: expanded ? .infinity : 220)
                .accessibilityLabel("照片".tr)
        } else {
            V2Label("📷", 16, Paper.navy, 700, literal: true)
        }
    }
}
