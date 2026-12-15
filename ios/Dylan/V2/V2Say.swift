import SwiftUI
import TalkCore

/// 說（補齊 8 頁 data-screen="say"，照 Android `V2Say.kt`）：按大麥克風說一段（手機錄音，跟錄音頁同一個錄音機），再按一下結束，
/// 大D 整理成重點與待辦，「大D 聽懂了」卡列出真的整理結果（talkcore RecDetail）。
/// 待補（灰）：說話語言在這裡切換（照設定的錄音語言）、自動分到飲食／健康（原稿的示意數字不畫）。
struct V2SayPage: View {
    let back: () -> Void
    let open: (String) -> Void
    @ObservedObject private var rec = PhoneRecorder.shared
    @ObservedObject private var store = MeetingStore.shared
    @ObservedObject private var langs = LangSettings.shared
    @AppStorage("v2-say.last") private var lastId = ""
    @State private var mine: String?          // 這頁開始的那段錄音
    @State private var note: String?
    @State private var startedHere = false

    private var activeId: String? { if case let .recording(id, _) = rec.state { return id } else { return nil } }
    private var recording: Bool { activeId.map { !$0.hasPrefix(Meeting.foodPrefix) } ?? false }
    private var error: String? {
        switch rec.state {
        case .denied: return "沒有麥克風權限：到 iPhone 設定 → 大D → 麥克風 打開".tr
        case .failed(let e): return e
        default: return nil
        }
    }

    var body: some View {
        let last = store.meetings.first { $0.id == lastId }
        let recent = store.meetings.filter { !$0.isFood && $0.source != "translation" && $0.source != "call" && $0.status != .recording }
            .sorted { $0.createdAt > $1.createdAt }.prefix(2)
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                VStack(alignment: .leading, spacing: 0) {
                    DailyTitle(back: "‹ " + "返回".tr, icon: "say", title: "說話記錄".tr, tag: "國台客都聽得懂".tr, onBack: back)
                    stage
                }
                result(last)
                DCard(top: 6, bottom: 6) {
                    DH4(text: "最近說過的".tr).padding(.top, 9)
                    if recent.isEmpty { DP(text: "還沒有說過。".tr).padding(.bottom, 9) }
                    ForEach(Array(recent.enumerated()), id: \.element.id) { i, m in
                        V2RecordRow(emoji: "💡", title: m.title, sub: v2RecLine(m)) { open("recdetail/" + m.id) }.accessibilityIdentifier("say:row:\(i)")
                        DRule(show: i < recent.count - 1)
                    }
                }
                V2Label("說過的都在「記錄」裡，能改、能刪；要傳給家人或群組，永遠先讓你確認，不會自己送出。".tr, 14.08, Daily.muted, 400, 23.23, literal: true)
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("sayBody")
        .onChange(of: activeId) { id in
            if id == nil, let m = mine { lastId = m; mine = nil }
            else if let id, mine == nil, startedHere { mine = id; startedHere = false }
        }
    }

    private func mic() {
        if recording {
            if let id = activeId { lastId = id; mine = nil }
            rec.stop(); note = "✓ 收到了，大D 正在整理。".tr
        } else if activeId != nil {
            note = "現在在記飲食，先結束那段再說。".tr
        } else {
            note = nil; startedHere = true; rec.start()
        }
    }

    private var stage: some View {
        DCard(frame: Daily.azureFrame, top: 20, bottom: 16, inner: 16) {
            VStack(spacing: 0) {
                Bird("say", 64)
                V2Label("按一下，說給大D聽".tr, 17.28, Daily.navy, 700, 28.51, align: .center, literal: true).padding(.top, 14).padding(.bottom, 6)
                DP(text: "想法、待辦、行程——說一句就好，大D 整理成重點與待辦。".tr, align: .center)
                Button(action: mic) {
                    V2Label(recording ? "⏹\u{FE0E}" : "🎙", 32, Daily.navy, 400, 40, literal: true).frame(width: 88, height: 88)
                        .background(Circle().fill(recording ? v2Tint(0xFFF7ECEA) : Daily.azureSoft))
                        .overlay(Circle().stroke(recording ? Daily.dangerLine : Daily.azureLine, lineWidth: Daily.hair))
                }
                .buttonStyle(.plain).padding(.top, 14).padding(.bottom, 4)
                .accessibilityLabel(recording ? "結束".tr : "開始說".tr).accessibilityIdentifier("say:mic")
                V2LiveWave(live: recording, color: Daily.azureLine)
                let err = recording ? nil : error
                DStatus(text: err ?? note ?? (recording ? "🔴 聽你說…說完再點一下麥克風。".tr : "點麥克風說說看：「提醒我週六帶媽媽回診」".tr),
                        color: err != nil ? Daily.dangerInk : Daily.green, center: true)
                    .accessibilityIdentifier("say:status")
                let code = langs.lang
                ChipFlow(spacing: 8) {
                    ForEach([("自動偵測", false), ("國語", code == .zh), ("台語", code == .nan), ("客語", code == .hak)], id: \.0) { n, on in
                        DPill(label: n.tr, on: on, pending: true, minWidth: 60) { note = "說話語言照「設定」的錄音語言；在這裡切換待補。".tr }
                    }
                }
                .padding(.top, 10)
            }
            .frame(maxWidth: .infinity)
        }
    }

    private func result(_ last: Meeting?) -> some View {
        DCard {
            HStack {
                V2Label("大D 聽懂了".tr, 16, Daily.navy, 700, 26.4, literal: true)
                Spacer()
                V2Label("AI 整理".tr, 12, Daily.azure, 900, 19.8, literal: true).padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(Daily.azureSoft))
            }
            if let last {
                if last.status == .failed {
                    DP(text: "整理失敗：{0}".trf(last.error ?? "未知錯誤".tr)).padding(.top, 6)
                } else if last.status != .done {
                    DP(text: "大D 正在整理這段話…".tr).padding(.top, 6)
                } else {
                    let c = RecDetail.shared.parse(markdown: store.report(last.id), transcript: store.transcript(last.id))
                    let said = String(c.transcript.map { $0.text }.joined().prefix(80))
                    if !said.trimmingCharacters(in: .whitespaces).isEmpty {
                        V2Label("「\(said)」", 15.68, Daily.navy2, 400, 25.87, literal: true)
                            .padding(.horizontal, 14).padding(.vertical, 12).frame(maxWidth: .infinity, alignment: .leading)
                            .background(RoundedRectangle(cornerRadius: 14).fill(Daily.ground)).overlay(RoundedRectangle(cornerRadius: 14).stroke(Daily.line, lineWidth: Daily.hair))
                            .padding(.top, 10).accessibilityIdentifier("say:transcript")
                    }
                    let rows: [(String, String, String)] = c.summary.prefix(2).map { ("💡", $0, "重點") }
                        + c.todos.prefix(3).map { ($0.decision ? "✔" : "📌", $0.text, $0.decision ? "決議" : "待辦") }
                    VStack(spacing: 0) {
                        if rows.isEmpty { DP(text: "這段沒有整理出重點或待辦。".tr).padding(.vertical, 8).frame(maxWidth: .infinity, alignment: .leading) }
                        ForEach(Array(rows.enumerated()), id: \.offset) { i, r in
                            HStack(alignment: .top, spacing: 9) {
                                V2Label(r.0, 13.6, Daily.muted, 400, 20, literal: true)
                                V2Label(Speakers.apply(r.1, last.speakerNames ?? [:]), 16, Daily.navy, 700, 22.4, literal: true).frame(maxWidth: .infinity, alignment: .leading)
                                V2Label(r.2.tr, 13.6, r.2 == "待辦" ? Daily.green : Daily.azure, 900, 19.8, literal: true)
                                    .padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(r.2 == "待辦" ? Daily.doneBg : Daily.azureSoft))
                            }
                            .padding(.horizontal, 2).padding(.vertical, 11).accessibilityIdentifier("say:item:\(i)")
                            DRule(show: i < rows.count - 1)
                        }
                    }
                    .padding(.top, 4)
                }
            } else {
                DP(text: "說完後，大D 整理出的重點與待辦會列在這裡。".tr).padding(.top, 6)
            }
            DExportRow(items: [("✓ " + "就這樣存".tr, "已自動存進記錄".tr, false), ("🎙 " + "重說一次".tr, "說錯沒關係".tr, false)],
                       ids: ["say:keep", "say:again"], dim: [last == nil, recording]) { i in
                if i == 0 { if let last { open("recdetail/" + last.id) } else { note = "還沒有說過。".tr } }
                else if !recording { mic() }
            }
            if last != nil { DP(text: "重說一次會另存一段；舊的那段可以在明細裡刪掉。".tr).padding(.top, 8) }
        }
        .accessibilityIdentifier("say:result")
    }
}
