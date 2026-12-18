import SwiftUI
import WatchKit

/*
 * 錄音頁、記錄頁、錄音中、雙語分割（照 Android `WatchPagesV2.kt`，使用者 2026-12-14：「一起換」）：
 * 跟八畫面同一套深藍底、金框膠囊鈕、字級（長輩大字一起變大）。功能照 iOS 手錶原本有的。
 */

private func now() -> String { let f = DateFormatter(); f.dateFormat = "HH:mm"; return f.string(from: Date()) }

/// 一頁的外框：跟八畫面一樣的底色、字級、內距，內容超出就上下捲（手指拖或轉錶冠）。
struct WuiPage<Content: View>: View {
    @ObservedObject private var v2 = WatchV2.shared
    let id: String
    @ViewBuilder var content: Content
    var body: some View {
        let size = WuiSize(width: WKInterfaceDevice.current().screenBounds.width, big: v2.digest?.big ?? false)
        ScrollView {
            VStack(alignment: .leading, spacing: 0) { content }
                .padding(.horizontal, size.cqw * 6)
                .padding(.bottom, size.cqw * 10)
        }
        .environment(\.wui, size)
        .background(WuiBackground(width: size.width))
        .accessibilityIdentifier(id)
    }
}

struct WuiBackground: View {
    let width: CGFloat
    var body: some View {
        RadialGradient(stops: [.init(color: Wui.navy2, location: 0), .init(color: Wui.navy, location: 0.72)],
                       center: .top, startRadius: 0, endRadius: width * 1.1).ignoresSafeArea()
    }
}

/// 錄音頁：手錶錄音、記飲食、手機錄音；下面一行狀態。
struct WuiRecordPage: View {
    @Environment(\.wui) private var w
    let status: (String, Color)
    let locked: Bool
    let onRecord: () -> Void
    let onFood: () -> Void
    let onPhone: () -> Void
    var langLabel = ""
    var onLang: () -> Void = {}
    var body: some View {
        WuiPage(id: "page:record") {
            Top(left: now(), right: "🎙 " + "錄音".tr)
            WTitle(text: "錄音與飲食".tr, center: true)
            BtnCol {
                Btn(label: "開始錄音".tr, kind: .primary, enabled: !locked, small: "手錶收音，錄完傳到手機整理".tr, icon: "⏺", start: true, action: onRecord)
                    .accessibilityIdentifier("rec:watch")
                Btn(label: "記飲食".tr, kind: .green, enabled: !locked, small: "說吃了什麼就記".tr, icon: "🍜", start: true, action: onFood)
                    .accessibilityIdentifier("rec:food")
                Btn(label: "手機錄音".tr, enabled: !locked, small: "開會、長時間用手機收音".tr, icon: "📱", start: true, action: onPhone)
                    .accessibilityIdentifier("rec:phone")
                Btn(label: "辨識語言：{0}".trf(langLabel), enabled: !locked, small: "點一下換".tr, icon: "🌐", start: true, action: onLang)
                    .accessibilityIdentifier("rec:lang")
            }
            StatusLine(text: status.0, color: status.1)
        }
    }
}

private struct StatusLine: View {
    @Environment(\.wui) private var w
    let text: String
    let color: Color
    var body: some View {
        T(text, 0.84, color, line: 1.5, align: .center).frame(maxWidth: .infinity).padding(.top, w.cqw * 3.4)
            .accessibilityIdentifier("rec:status")
    }
}

private func kindIcon(_ kind: String) -> String {
    switch kind { case "food": "🍜"; case "phone": "📱"; case "call": "📞"; case "import": "📥"; default: "⌚" }
}

/// 記錄頁（照 Android `WuiReportsPage`）：搜尋、月份、類別，最近的錄音與飲食記錄（手機整理好的報告），點進去看內容。
struct WuiReportsPage: View {
    @ObservedObject private var rec = WatchRecords.shared
    let pending: Int
    let onResend: () -> Void
    let onOpen: (String) -> Void
    @State private var search = ""

    var body: some View {
        let q = rec.query
        let items = rec.result?.items ?? []
        let groups = Dictionary(grouping: items) { wDayLabel($0.recordedAt) }
            .sorted { ($0.value.first?.recordedAt ?? .distantPast) > ($1.value.first?.recordedAt ?? .distantPast) }
        WuiPage(id: "page:reports") {
            Top(left: now(), right: "📋 " + "記錄".tr)
            WTitle(text: "最近記錄".tr, center: true)
            BtnRow {
                TextFieldLink(prompt: Text("搜尋".tr)) {
                    T("🔍 " + "搜尋".tr, 0.96, q.q.isEmpty ? .white : Wui.navy, .black)
                        .frame(maxWidth: .infinity, minHeight: 30)
                        .background(Capsule().fill(q.q.isEmpty ? Wui.glass : Wui.gold))
                        .overlay(Capsule().stroke(q.q.isEmpty ? Wui.goldLine : Wui.gold, lineWidth: 1.5))
                } onSubmit: { text in
                    rec.query.q = text.trimmingCharacters(in: .whitespaces); rec.monthMode = false
                    Task { await rec.load() }
                }
                .buttonStyle(.plain).accessibilityIdentifier("rep:search")
                Btn(label: "📅 " + "月份".tr, kind: rec.monthMode || !q.month.isEmpty ? .primary : .plain) {
                    rec.monthMode.toggle(); Task { await rec.load() }
                }.accessibilityIdentifier("rep:months")
            }
            BtnRow {
                ForEach([("all", "全部"), ("rec", "錄音"), ("food", "飲食")], id: \.0) { k, label in
                    Btn(label: label.tr, kind: q.kind == k ? .primary : .plain) { rec.query.kind = k; Task { await rec.load() } }
                        .accessibilityIdentifier("rep:kind:" + k)
                }
            }
            if q.filtered {
                BtnCol {
                    Btn(label: [q.q.isEmpty ? nil : "「{0}」".trf(q.q), q.month.isEmpty ? nil : wMonthLabel(q.month)].compactMap { $0 }.joined(separator: " · "),
                        small: rec.result.map { "共 {0} 筆 · 點此清除".trf($0.total) } ?? "點此清除".tr, icon: "✕", start: true) {
                        rec.query.q = ""; rec.query.month = ""; Task { await rec.load() }
                    }.accessibilityIdentifier("rep:clear")
                }
            }
            if pending > 0 && !q.filtered && !rec.monthMode {
                BtnCol {
                    Btn(label: "重送 {0} 段".trf(pending), small: "手機連上後送出".tr, icon: "🔄", start: true, action: onResend)
                        .accessibilityIdentifier("rep:resend")
                }
            }
            if rec.monthMode {
                let months = rec.result?.months ?? []
                if months.isEmpty { WSub(text: rec.loading ? "正在從手機取得…".tr : "沒有資料".tr, center: true) }
                BtnCol {
                    ForEach(months, id: \.0) { ym, count in
                        Btn(label: wMonthLabel(ym), small: "{0} 筆".trf(count), icon: "📅", start: true) {
                            rec.query.month = ym; rec.monthMode = false; Task { await rec.load() }
                        }
                    }
                }
            } else {
                if items.isEmpty {
                    WSub(text: rec.loading ? "正在從手機取得…".tr
                         : rec.result == nil ? "連上手機後會列出記錄".tr
                         : q.filtered || q.kind != "all" ? "找不到符合的報告".tr
                         : "還沒有錄音。\n錄完後，手機整理好的報告會列在這裡。".tr, center: true)
                        .accessibilityIdentifier("rep:empty")
                }
                ForEach(groups, id: \.key) { day, list in
                    Kicker(text: day)
                    BtnCol {
                        ForEach(list) { e in
                            Btn(label: e.title, small: wClock(e.recordedAt) + wDuration(e.durationSec) + (e.lang.isEmpty ? "" : " · " + e.lang)
                                + (e.status == "DONE" ? "" : " · " + e.status), icon: kindIcon(e.kind), start: true) { onOpen(e.id) }
                                .accessibilityIdentifier("rep:item:" + e.id)
                        }
                    }
                }
                if let r = rec.result, items.count < r.total {
                    BtnCol {
                        Btn(label: rec.loading ? "載入中…".tr : "顯示更多（還有 {0} 筆）".trf(r.total - items.count), enabled: !rec.loading) {
                            Task { await rec.load(more: true) }
                        }.accessibilityIdentifier("rep:more")
                    }
                }
            }
        }
        .task { if rec.result == nil { await rec.load() } }
    }
}

/// 記錄內容（照 Android `WuiDetailPage`）：跟手機要完整報告，先顯示存下來的；左上返回或右滑回清單。
struct WuiDetailPage: View {
    @ObservedObject private var rec = WatchRecords.shared
    let id: String
    let entry: WatchRecords.Entry?
    var onBack: () -> Void = {}
    @State private var waiting = true
    @State private var failed = false
    @State private var attempt = 0

    var body: some View {
        let d = rec.details[id]
        WuiPage(id: "page:detail") {
            Top(left: now(), right: "📋 " + "記錄內容".tr).overlay(alignment: .leading) { BackKey(action: onBack) }
            WTitle(text: d.flatMap { $0.title.isEmpty ? nil : $0.title } ?? entry?.title ?? "錄音明細".tr, center: true)
                .accessibilityIdentifier("detail:title")
            let at = d?.createdAt ?? entry?.recordedAt
            let dur = (d?.durationSec ?? 0) > 0 ? d!.durationSec : entry?.durationSec ?? 0
            if let at {
                let end = at.addingTimeInterval(dur)
                let sameDay = Calendar.current.isDate(at, inSameDayAs: end)
                WSub(text: "錄音 ".tr + wStamp(at, seconds: true) + " –" + (sameDay ? "" : " " + wFormatDay(end)) + " " + wClock(end, seconds: true), center: true)
            }
            if dur > 0 { WSub(text: "長度 {0}".trf(String(wDuration(dur).dropFirst(3))), center: true, opt: true) }
            if let l = d?.lang, !l.isEmpty { WSub(text: "語言 {0}".trf(l), center: true) }
            if d == nil || d?.status == "找不到" {
                let msg = d?.status == "找不到" ? "手機上已經沒有這筆錄音".tr : waiting && !failed ? "正在從手機取得明細…".tr : "找不到手機，先顯示存下來的內容".tr
                T(msg, 0.84, waiting && !failed ? Wui.sub : Wui.cream, line: 1.5, align: .center)
                    .frame(maxWidth: .infinity).padding(.top, 6).accessibilityIdentifier("detail:status")
            } else if let d, d.status != "DONE" {
                T("手機還在整理：{0}".trf(d.status), 0.84, Wui.cream, line: 1.5, align: .center)
                    .frame(maxWidth: .infinity).padding(.top, 6).accessibilityIdentifier("detail:status")
            } else if let d {
                if !d.ai.isEmpty { WSub(text: "AI：".tr + d.ai, center: true, opt: true) }
                if !d.note.isEmpty { T(d.note, 0.8, Wui.cream, line: 1.45, align: .center).frame(maxWidth: .infinity) }
                ForEach(Array(wReportBlocks(d.markdown).enumerated()), id: \.offset) { _, b in
                    switch b {
                    case .header(let t): Kicker(text: t)
                    case .para(let t): T(t, 0.9, line: 1.55).frame(maxWidth: .infinity, alignment: .leading).padding(.top, 3)
                    case .bullet(let t): T("• " + t, 0.9, line: 1.55).frame(maxWidth: .infinity, alignment: .leading).padding(.top, 2)
                    case .row(let head, let rest):
                        WPanel {
                            T(head, 0.9, .white, .black, line: 1.4)
                            ForEach(Array(rest.enumerated()), id: \.offset) { _, r in T(r, 0.8, Wui.sub, line: 1.45) }
                        }
                    }
                }
            }
            if !waiting && (d == nil || failed) {
                BtnCol { Btn(label: "重新取得".tr, icon: "🔄") { attempt += 1 }.accessibilityIdentifier("detail:retry") }
            }
        }
        .task(id: attempt) {
            waiting = true; failed = false
            failed = !(await rec.loadDetail(id))
            waiting = false
        }
    }
}

private func wFormatDay(_ d: Date) -> String { let f = DateFormatter(); f.dateFormat = "yy/M/d"; return f.string(from: d) }

/// 選辨識語言（照 Android `WuiLangPage`，跟手機同一個設定）：國語／台語選了就回去；客語留在這頁再選腔調。
struct WuiLangPage: View {
    @ObservedObject private var rec = WatchRecords.shared
    let onDone: () -> Void
    var onBack: () -> Void = {}
    var body: some View {
        let hints = ["zh": "最快".tr, "nan": "有台語就選這個，比較慢".tr, "hak": "數位部 Taiwan Tongues".tr]
        WuiPage(id: "page:lang") {
            Top(left: now(), right: "🌐 " + "辨識語言".tr).overlay(alignment: .leading) { BackKey(action: onBack) }
            WTitle(text: "用哪種語言錄？".tr, center: true)
            BtnCol {
                ForEach(WatchRecords.langs, id: \.0) { code, name in
                    let on = rec.lang.0 == code
                    Btn(label: (on ? "✓ " : "") + name.tr, kind: on ? .primary : .plain, small: hints[code], start: true) {
                        rec.pick(code, code == "hak" ? rec.lang.1 ?? "sixian" : nil)
                        if code != "hak" { onDone() }
                    }.accessibilityIdentifier("lang:" + code)
                }
            }
            if rec.lang.0 == "hak" {
                Kicker(text: "客語腔調".tr)
                BtnCol {
                    ForEach(WatchRecords.dialects, id: \.0) { code, name in
                        let on = (rec.lang.1 ?? "sixian") == code
                        Btn(label: (on ? "✓ " : "") + name.tr + "腔".tr, kind: on ? .primary : .plain, start: true) {
                            rec.pick("hak", code); onDone()
                        }.accessibilityIdentifier("dialect:" + code)
                    }
                }
            }
            WSub(text: "手機的語言也會一起改".tr, center: true)
        }
    }
}

/// 手機錄音中：大計時、停止鈕（停的是手機的錄音）。不能滑走。
struct WuiPhoneRecordingPage: View {
    let since: Date
    let status: String
    let onStop: () -> Void
    var body: some View {
        WuiPage(id: "page:recording") {
            Top(left: now(), right: "● " + "手機錄音中".tr)
            TimelineView(.periodic(from: since, by: 0.5)) { ctx in
                let sec = max(0, Int(ctx.date.timeIntervalSince(since)))
                let blink = Int(ctx.date.timeIntervalSince1970 / 0.7) % 2 == 0
                VStack(spacing: 0) {
                    T(sec >= 3600 ? String(format: "%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60) : String(format: "%02d:%02d", sec / 60, sec % 60),
                      sec >= 3600 ? 2.8 : 3.4, .white, .heavy, line: 1.1, align: .center, num: true)
                    Circle().fill(Wui.red.opacity(blink ? 1 : 0.35)).frame(width: 6, height: 6).padding(.top, 2)
                }
                .frame(maxWidth: .infinity)
            }
            BtnCol { Btn(label: "停止".tr, kind: .red, icon: "■", action: onStop).accessibilityIdentifier("rec:stop") }
            StatusLine(text: status.isEmpty ? "點「停止」結束手機錄音".tr : status, color: Wui.sub)
        }
    }
}

/// 錄音中：紅點＋在錄什麼、大計時、停止鈕、下面一行同步狀態。不能滑走。
struct WuiRecordingPage: View {
    @ObservedObject var recorder: Recorder
    let waiting: Int
    let onStop: () -> Void
    var body: some View {
        WuiPage(id: "page:recording") {
            Top(left: now(), right: "● " + (recorder.isFood ? "飲食記錄中".tr : "錄音中".tr))
            if case let .recording(_, since) = recorder.state {
                TimelineView(.periodic(from: since, by: 0.5)) { ctx in
                    let sec = max(0, Int(ctx.date.timeIntervalSince(since)))
                    let blink = Int(ctx.date.timeIntervalSince1970 / 0.7) % 2 == 0
                    VStack(spacing: 0) {
                        T(sec >= 3600 ? String(format: "%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60) : String(format: "%02d:%02d", sec / 60, sec % 60),
                          sec >= 3600 ? 2.8 : 3.4, .white, .heavy, line: 1.1, align: .center, num: true)
                        Circle().fill(Wui.red.opacity(blink ? 1 : 0.35)).frame(width: 6, height: 6).padding(.top, 2)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            BtnCol { Btn(label: "停止".tr, kind: .red, icon: "■", action: onStop).accessibilityIdentifier("rec:stop") }
            let warn = recorder.interrupted || (waiting > 0 && !recorder.isFood)
            StatusLine(text: hint, color: warn ? Wui.cream : Wui.sub)
        }
    }
    private var hint: String {
        if recorder.interrupted { return "收音中斷，恢復中…".tr }
        if recorder.isFood { return "說完按停止".tr }
        if waiting > 0 { return "{0} 段待傳".trf(waiting) }
        if recorder.closedSegments > 0 { return "已同步 {0} 段".trf(recorder.closedSegments) }
        return "每 5 分鐘同步到手機".tr
    }
}

/// 手機即時翻譯時的上下分割雙語：上半原文倒過來（手腕轉向對面，對方看到正的），下半譯文；中間一條金線。點一下關掉。
struct WuiSplitCaption: View {
    @ObservedObject private var v2 = WatchV2.shared
    let original: String
    let translated: String
    let close: () -> Void
    var body: some View {
        let size = WuiSize(width: WKInterfaceDevice.current().screenBounds.width, big: v2.digest?.big ?? false)
        VStack(spacing: 0) {
            T(original, 1.05, Wui.sub, .bold, line: 1.4, align: .center)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .rotationEffect(.degrees(180))
            Rectangle().fill(Wui.goldLine).frame(height: 1.5).padding(.vertical, size.cqw * 2)
            T(translated, 1.15, .white, .black, line: 1.4, align: .center)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .padding(.horizontal, size.cqw * 6).padding(.vertical, size.cqw * 4)
        .environment(\.wui, size)
        .background(WuiBackground(width: size.width))
        .contentShape(Rectangle())
        .onTapGesture(perform: close)
        .accessibilityIdentifier("page:split")
    }
}

/// 返回鍵：放在頁首那一列左邊，跟著內容捲（記錄內容、辨識語言頁）。
struct BackKey: View {
    let action: () -> Void
    var body: some View {
        Button(action: action) { Text("‹").font(.system(size: 22, weight: .bold)).foregroundStyle(Wui.cream).frame(width: 30, height: 26) }
            .buttonStyle(.plain).accessibilityLabel("返回".tr).accessibilityIdentifier("back")
    }
}
