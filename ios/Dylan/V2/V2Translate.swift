import SwiftUI
#if canImport(Translation)
import Translation
#endif

/// 翻譯（補齊 8 頁 data-screen="translate"，照 Android `V2Translate.kt`）：面對面輪流說。
/// 「我說的」「對方說的」兩個語言（點了用舊的語言清單換、⇄ 對調、常用組合），「🎙 對方說」「🎙 我說」用同一個即時翻譯引擎
/// （LiveCaptions：手機辨識＋Apple 翻譯；台語由大D的主機辨識），對話泡泡分左右。打字翻譯用 Apple 翻譯。
/// 待補（灰）：國語↔客語、翻成台語、通話時自動開啟翻譯。
struct V2TranslatePage: View {
    let back: () -> Void
    let open: (String) -> Void
    @ObservedObject private var cap = LiveCaptions.shared
    @AppStorage("v2-translate.me") private var me = "zh-TW"
    @AppStorage("v2-translate.them") private var them = HostTaigi.tag
    @AppStorage(LiveCaptions.readAloudKey) private var speak = false
    @State private var role: String?                 // 這次是誰在說："me"／"them"
    @State private var history: [Bubble] = []
    @State private var picking: Bool?                // true＝我說的、false＝對方說的
    @State private var note: String?
    @State private var typed = ""
    @State private var typing: String?               // 送去翻譯的那句
    @State private var packOk: Bool?
    @State private var bubbleSeq = 1_000_000

    struct Bubble: Identifiable, Equatable {
        let id: Int, who: String, original: String
        var translated: String?
        var partial = false
        var key: String { "\(who)/\(id)" }
    }

    private var host: Bool { HostTaigi.isHostLang(me) || HostTaigi.isHostLang(them) }

    var body: some View {
        let live: [Bubble] = role.map { who in cap.lines.filter { !$0.original.isEmpty }.map { Bubble(id: $0.id, who: who, original: $0.original, translated: $0.translated, partial: $0.partial) } } ?? []
        let all = history.filter { h in !live.contains { $0.key == h.key } } + live
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                DailyTitle(back: "‹ " + "返回".tr, icon: "translate", title: "即時翻譯".tr, tag: "面對面・通話".tr, tagBg: Daily.doneBg, tagFg: Daily.green, onBack: back)
                langs
                VStack(alignment: .leading, spacing: 0) {
                    if all.isEmpty { DP(text: "按下面「對方說」或「我說」開始，各說各的母語，譯文會出現在這裡。".tr).padding(.top, 12).padding(.leading, 4).accessibilityIdentifier("tr:empty") }
                    ForEach(all, id: \.key) { b in
                        bubble(b, lang: name(b.who == "me" ? me : them), to: name(b.who == "me" ? them : me))
                    }
                }
                .accessibilityIdentifier("tr:bubbles")
                HStack(spacing: 10) {
                    micBox(cap.running && role == "them" ? "■ " + "停止".tr : "🎙 " + "對方說".tr, sub: "把手機遞過去，或開擴音".tr,
                           bg: Daily.doneBg, line: v2Tint(0xFFC6DCD0), ink: Daily.doneInk) { mic("them") }.accessibilityIdentifier("tr:micThem")
                    micBox(cap.running && role == "me" ? "■ " + "停止".tr : "🎙 " + "我說".tr, sub: "說完自動譯給對方聽".tr,
                           bg: Daily.azureSoft, line: Daily.azureLine, ink: Daily.navy, dim: HostTaigi.isHostLang(them)) { mic("me") }.accessibilityIdentifier("tr:micMe")
                }
                .fixedSize(horizontal: false, vertical: true).padding(.top, 14)
                let bad = note != nil || cap.error != nil
                V2Label(note ?? cap.error ?? cap.status ?? (cap.running ? "聽你說…說完會自動翻譯。".tr : "各說各的母語就好，譯文同時顯示、朗讀。".tr),
                        14.72, bad ? Daily.dangerInk : Daily.green, 900, 23.55, literal: true).padding(.top, 12).accessibilityIdentifier("tr:status")
                typeCard.padding(.top, 14)
                V2Label("跨語言不只國台客：越南、印尼、泰語等語言包下載後，移工朋友與家人各說母語也能聊。".tr, 14.08, Daily.muted, 400, 23.23, literal: true).padding(.top, 12)
                V2Label(host ? "台語由大D的主機辨識＋Apple 翻譯，僅供參考。".tr : "手機內建辨識＋Apple 翻譯，僅供參考。".tr, 12.8, Daily.muted, 400, 20, literal: true).padding(.top, 4)
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("translateBody")
        .background(textTranslator)
        .task(id: me + "|" + them) { packOk = await packReady() }
        .onDisappear { if role != nil && cap.running { cap.stop(); Speaker.shared.stop() } }
        .sheet(isPresented: Binding(get: { picking != nil }, set: { if !$0 { picking = nil } })) {
            if let mine = picking {
                LangSheet(side: .source, current: mine ? me : them, hostLangs: true) { code in
                    picking = nil
                    if mine { me = code } else { them = code }
                    changed()
                }
            }
        }
    }

    // MARK: 語言

    private var langs: some View {
        DCard(frame: v2Tint(0xFFC6DCD0)) {
            HStack(spacing: 9) {
                langBox(name(me), "我說的".tr) { picking = true }.accessibilityIdentifier("tr:me")
                Button { let m = me; me = them; them = m; changed() } label: {
                    V2Label("⇄", 17.6, Daily.doneInk, 900, 22, literal: true).frame(width: 44, height: 44)
                        .background(Circle().fill(Daily.doneBg)).overlay(Circle().stroke(v2Tint(0xFFC6DCD0), lineWidth: Daily.hair))
                }
                .buttonStyle(.plain).accessibilityIdentifier("tr:swap")
                langBox(name(them), "對方說的".tr) { picking = false }.accessibilityIdentifier("tr:them")
            }
            .fixedSize(horizontal: false, vertical: true).padding(.top, 4)
            ChipFlow(spacing: 7) {
                ForEach([(HostTaigi.tag, "台語"), ("hak", "客語"), ("en-US", "英語")], id: \.0) { tag, n in
                    let on = me == "zh-TW" && tag != "hak" && (tag == HostTaigi.tag ? HostTaigi.isHostLang(them) : them.hasPrefix("en"))
                    DPill(label: "★ " + "國語".tr + " ↔ " + n.tr, on: on, pending: tag == "hak") {
                        if tag == "hak" { note = "客語翻譯待補。".tr } else { me = "zh-TW"; them = tag; changed() }
                    }
                    .accessibilityIdentifier("tr:pair:\(n)")
                }
            }
            .padding(.top, 10)
            V2Label(packLine, 14.72, Daily.green, 900, 23.55, literal: true).padding(.top, 12).accessibilityIdentifier("tr:pack")
            DExportRow(items: [("⚙ " + "翻譯設定".tr, "朗讀、字幕、通話翻譯".tr, false), ("🌐 " + "語言包".tr, "下載離線包、常用置頂".tr, false)],
                       ids: ["tr:settings", "tr:packs"]) { _ in open("translatesettings") }
        }
        .accessibilityIdentifier("tr:langs")
    }

    /// 原稿「國語、台語語言包已下載，沒網路也能譯。」：照真的狀態說。
    private var packLine: String {
        if host { return "台語要連大D的主機；國語在手機上譯。".tr }
        if packOk == true { return "{0}、{1}語言包已下載，沒網路也能譯。".trf(name(me), name(them)) }
        return "{0}、{1}有的語言包還沒下載，第一次翻譯要連網下載。".trf(name(me), name(them))
    }

    private func packReady() async -> Bool {
        #if canImport(Translation)
        if #available(iOS 18.0, *), !host {
            let a = TranslateLangs.translationId(source: me), b = TranslateLangs.translationId(source: them)
            if TranslateLangs.same(source: me, target: b) { return true }
            return await LanguageAvailability().status(from: Locale.Language(identifier: a), to: Locale.Language(identifier: b)) == .installed
        }
        #endif
        return false
    }

    /// 國語（zh-TW）、客語、其他用語言名稱。
    private func name(_ tag: String) -> String {
        if tag == "zh-TW" { return "國語".tr }
        if tag == "hak" { return "客語".tr }
        if HostTaigi.isHostLang(tag) { return "台語".tr }
        return TranslateLangs.name(tag)
    }

    // MARK: 說

    private func snapshot() {
        guard let who = role else { return }
        for l in cap.lines where !l.partial && !l.original.isEmpty {
            if !history.contains(where: { $0.id == l.id && $0.who == who }) { history.append(Bubble(id: l.id, who: who, original: l.original, translated: l.translated)) }
        }
    }

    private func mic(_ who: String) {
        if cap.running && role == who { cap.stop(); Speaker.shared.stop(); snapshot(); role = nil; return }
        snapshot()
        if who == "me" && HostTaigi.isHostLang(them) { note = "翻成台語待補：目前只能把台語翻成國語。".tr; return }
        let src = who == "me" ? me : them
        let dst = TranslateLangs.translationId(source: who == "me" ? them : me)
        role = who; note = nil
        cap.start(sourceId: src, targetId: dst)
    }

    private func changed() { if cap.running { cap.stop(); Speaker.shared.stop(); snapshot(); role = nil } }

    // MARK: 打字

    private var typeCard: some View {
        DCard {
            DH4(text: "打字也可以".tr)
            HStack(spacing: 9) {
                TextField("", text: $typed, prompt: Text("輸入要翻譯的話…".tr).foregroundColor(Daily.muted))
                    .font(.system(size: 15.2)).foregroundStyle(Daily.navy).submitLabel(.send).onSubmit(go)
                    .padding(.horizontal, 18).padding(.vertical, 12).frame(minHeight: 50)
                    .background(Capsule().fill(Daily.card)).overlay(Capsule().stroke(Daily.line2, lineWidth: Daily.hair))
                    .accessibilityIdentifier("tr:input")
                Button(action: go) {
                    V2Label("翻譯".tr, 14.08, Daily.doneInk, 900, 20, literal: true).padding(.horizontal, 16).padding(.vertical, 9).frame(minHeight: 52)
                        .background(Capsule().fill(Daily.doneBg)).overlay(Capsule().stroke(Daily.doneLine, lineWidth: Daily.hair)).opacity(typing != nil ? 0.45 : 1)
                }
                .buttonStyle(.plain).accessibilityIdentifier("tr:go")
            }
            .padding(.top, 8).padding(.bottom, 8)
            DSwitchRow(title: "自動朗讀譯文".tr, sub: "對方不用看螢幕也聽得到".tr, on: speak) { speak.toggle(); if !speak { Speaker.shared.stop() } }
                .accessibilityIdentifier("tr:speak")
            DRule(show: true)
            DSwitchRow(title: "通話時自動開啟翻譯".tr, sub: "聊天、通話、視訊都顯示你的語言".tr, on: false, pending: true) { note = "通話時自動開啟翻譯待補。".tr }
                .accessibilityIdentifier("tr:call")
        }
        .accessibilityIdentifier("tr:typeCard")
    }

    private func go() {
        let text = typed.trimmingCharacters(in: .whitespaces)
        guard !text.isEmpty, typing == nil else { return }
        if HostTaigi.isHostLang(them) { note = "翻成台語待補：目前只能把台語翻成國語。".tr; return }
        typing = text
    }

    private func typedDone(_ out: String?) {
        guard let text = typing else { return }
        typing = nil
        guard let out else { note = "翻譯失敗：第一次要先下載語言包。".tr; return }
        let to = TranslateLangs.translationId(source: them)
        bubbleSeq += 1
        history.append(Bubble(id: bubbleSeq, who: "me", original: text, translated: TranslateFixes.apply(out, lang: to)))
        typed = ""; note = nil
        if speak { Speaker.shared.speak(out, lang: to, queue: false) }
    }

    /// Apple 翻譯要掛在畫面上（translationTask）：有一句要翻就開一個 session。
    @ViewBuilder private var textTranslator: some View {
        if let text = typing {
            let from = TranslateLangs.translationId(source: me), to = TranslateLangs.translationId(source: them)
            if TranslateLangs.same(source: me, target: to) {
                Color.clear.onAppear { typedDone(text) }
            } else {
                #if canImport(Translation)
                if #available(iOS 18.0, *) {
                    Color.clear.translationTask(TranslationSession.Configuration(source: Locale.Language(identifier: from), target: Locale.Language(identifier: to))) { s in
                        let out = try? await s.translate(text).targetText
                        await MainActor.run { typedDone(out) }
                    }
                } else {
                    Color.clear.onAppear { typedDone(nil) }
                }
                #else
                Color.clear.onAppear { typedDone(nil) }
                #endif
            }
        }
    }

    // MARK: 外觀

    private func langBox(_ name: String, _ sub: String, click: @escaping () -> Void) -> some View {
        Button(action: click) {
            VStack(spacing: 0) {
                V2Label(name, 16, Daily.navy, 900, 20, align: .center, literal: true)
                V2Label(sub, 12.16, Daily.muted, 500, 17, align: .center, literal: true)
            }
            .padding(.horizontal, 8).padding(.vertical, 11).frame(maxWidth: .infinity, minHeight: 64)
            .background(RoundedRectangle(cornerRadius: 14).fill(Daily.ground)).overlay(RoundedRectangle(cornerRadius: 14).stroke(Daily.line2, lineWidth: Daily.hair))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func micBox(_ label: String, sub: String, bg: Color, line: Color, ink: Color, dim: Bool = false, click: @escaping () -> Void) -> some View {
        Button(action: click) {
            VStack(spacing: 0) {
                V2Label(label, 16, ink, 900, 22, align: .center, literal: true)
                V2Label(sub, 12.48, Daily.muted, 500, 18, align: .center, literal: true)
            }
            .padding(.horizontal, 8).padding(.vertical, 14).frame(maxWidth: .infinity, minHeight: 73, maxHeight: .infinity)
            .background(RoundedRectangle(cornerRadius: 16).fill(bg)).overlay(RoundedRectangle(cornerRadius: 16).stroke(line, lineWidth: Daily.hair))
            .opacity(dim ? 0.45 : 1).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    /// 原稿 .tr-bubble：對方靠左（卡片底），我靠右（淺藍底）；名字、原文、譯文（綠）。
    private func bubble(_ b: Bubble, lang: String, to: String) -> some View {
        let mine = b.who == "me"
        return VStack(alignment: .leading, spacing: 0) {
            V2Label((mine ? "你".tr : "對方".tr) + " · " + lang, 12.48, Daily.muted, 900, 20.59, literal: true).padding(.bottom, 2)
            V2Label(b.original, 16.32, Daily.navy, 400, 25.3, literal: true)
            V2Label(to + "：" + (b.translated ?? "…"), 16, Daily.doneInk, 700, 24.8, literal: true).padding(.top, 3).opacity(b.partial ? 0.6 : 1)
        }
        .padding(.horizontal, 13).padding(.vertical, 11).frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16).fill(mine ? Daily.azureSoft : Daily.card))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(mine ? v2Tint(0xFFD7E3E7) : Daily.line, lineWidth: Daily.hair))
        .padding(.top, 10).padding(.leading, mine ? 34 : 0).padding(.trailing, mine ? 0 : 34)
        .accessibilityIdentifier("tr:bubble:\(b.who)")
    }
}
