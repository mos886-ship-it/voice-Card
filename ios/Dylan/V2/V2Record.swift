import SwiftUI
import TalkCore

/// 錄音（補齊 8 頁 data-screen="record"，照 Android `V2Record.kt`）：用手機錄音，錄完大D 整理成報告。
/// 開始錄音、計時、結束整理是真的（PhoneRecorder，跟舊錄音頁同一條）；暫停、⭐ 標記重點錄音機還不支援：待補（灰）。
struct V2RecordPage: View {
    let back: () -> Void
    let open: (String) -> Void
    @ObservedObject private var rec = PhoneRecorder.shared
    @ObservedObject private var store = MeetingStore.shared
    @AppStorage("v2-record.hint") private var hint = true
    @AppStorage("v2-record.last") private var lastId = ""
    @State private var status: String?
    @State private var now = Date()
    @State private var wasActive: String?
    private let tick = Timer.publish(every: 0.5, on: .main, in: .common).autoconnect()

    private var activeId: String? { if case let .recording(id, _) = rec.state { return id } else { return nil } }
    private var error: String? {
        switch rec.state {
        case .denied: return "沒有麥克風權限：到 iPhone 設定 → 大D → 麥克風 打開".tr
        case .failed(let e): return e
        default: return nil
        }
    }

    var body: some View {
        let active = activeId != nil
        let sec = rec.since.map { max(0, Int(now.timeIntervalSince($0))) } ?? 0
        let recent = store.meetings.filter { !$0.isFood && $0.source != "translation" && $0.status != .recording }
            .sorted { $0.createdAt > $1.createdAt }.prefix(3)
        let last = store.meetings.first { $0.id == lastId }
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                VStack(alignment: .leading, spacing: 0) {
                    DailyTitle(back: "‹ " + "返回".tr, icon: "recording_report", title: "錄音報告".tr, tag: "會議・回診".tr,
                               tagBg: v2Tint(0xFFF7ECEA), tagFg: v2Tint(0xFFC62F3B), onBack: back)
                    stage(active: active, sec: sec)
                }
                if let last { summary(last) }
                consent
                DCard(top: 6, bottom: 6) {
                    DH4(text: "最近的錄音報告".tr).padding(.top, 9)
                    if recent.isEmpty { DP(text: "還沒有錄音報告。".tr).padding(.bottom, 9) }
                    ForEach(Array(recent.enumerated()), id: \.element.id) { i, m in
                        V2RecordRow(emoji: m.source == "call" ? "📞" : "🎙", title: m.title, sub: v2RecLine(m)) { open("recdetail/" + m.id) }
                            .accessibilityIdentifier("rec:row:\(i)")
                        DRule(show: i < recent.count - 1)
                    }
                }
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("recordBody")
        .onReceive(tick) { if active { now = $0 } }
        .onChange(of: activeId) { id in            // 錄音停了（這頁按的或別處停的）：記下這一筆，出現整理卡
            if id == nil, let was = wasActive { lastId = was; status = nil }
            wasActive = id
        }
        .onAppear { wasActive = activeId; keepAwake() }
        .onChange(of: active) { _ in keepAwake() }
        .onChange(of: hint) { _ in keepAwake() }
        .onDisappear { UIApplication.shared.isIdleTimerDisabled = false }
    }

    private func keepAwake() { UIApplication.shared.isIdleTimerDisabled = activeId != nil && hint }

    private func stage(active: Bool, sec: Int) -> some View {
        DCard(frame: v2Tint(0xFFE0C6C9), top: 20, bottom: 16, inner: 16) {
            VStack(spacing: 0) {
                Bird("recording_report", 64)
                V2Label("錄下來，大D 整理成重點".tr, 17.28, Daily.navy, 700, 28.51, align: .center, literal: true).padding(.top, 15).padding(.bottom, 6)
                DP(text: "決議、待辦、誰說了什麼，錄完自動整理；逐字稿國台客都轉得出來。".tr, align: .center)
                HStack(spacing: 7) {
                    Circle().fill(active ? v2Tint(0xFFB94A52) : Daily.line2).frame(width: 11, height: 11).padding(.top, 3)
                    V2Label(RecDetail.shared.clock(sec: Int32(sec)), 36.8, Daily.navy, 900, 42.32, literal: true).accessibilityIdentifier("rec:timer")
                }
                .padding(.top, 12)
                V2LiveWave(live: active)
                let err = active || status != nil ? nil : error
                DStatus(text: err ?? status ?? (active ? "🔴 錄音中：說完按「結束整理」，大D 會自動整理成報告。".tr : "還沒開始。手錶、手機都能錄，不用另外買錄音卡。".tr),
                        color: err != nil ? Daily.dangerInk : Daily.green, center: true)
                    .accessibilityIdentifier("rec:status")
                DExportRow(items: [(active ? "⏸ 暫停".tr : "🔴 開始錄音".tr, "", active), ("⭐ 標記重點".tr, "", true), ("⏹ 結束整理".tr, "", !active)],
                           ids: ["rec:start", "rec:mark", "rec:stop"], dim: [active, active, false]) { i in
                    switch i {
                    case 0:
                        if !active { status = nil; rec.start() }
                        else { status = "⏸ 暫停待補：現在的錄音機還不能暫停，要停就按「結束整理」。".tr }
                    case 1:
                        if active { status = "⭐ 標記重點待補：之後錄音中、播放中都能標，標記的時間點會留在明細。".tr }
                    default:
                        if let id = activeId {
                            rec.stop(); lastId = id; wasActive = nil
                            status = "✓ 錄音結束，共 {0}，大D 正在整理。".trf(RecDetail.shared.clock(sec: Int32(sec)))
                        }
                    }
                }
            }
            .frame(maxWidth: .infinity)
        }
    }

    private func summary(_ m: Meeting) -> some View {
        let done = m.status == .done
        return DCard {
            HStack {
                V2Label(done ? "整理好了".tr : m.status == .failed ? "整理失敗".tr : "整理中…".tr, 16, Daily.navy, 700, 26.4, literal: true)
                Spacer()
                V2Label("AI 整理".tr, 12, Daily.azure, 900, 19.8, literal: true).padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(Daily.azureSoft))
            }
            DP(text: recSummary(m, done)).padding(.top, 6)
            DCta(label: "看這筆錄音明細 ›".tr) { open("recdetail/" + m.id) }.accessibilityIdentifier("rec:open")
        }
    }

    private var consent: some View {
        DCard {
            DH4(text: "錄音前先說一聲".tr)
            DP(text: "開會、上課、回診錄音前，請先告知在場的人。錄音與逐字稿預設只在你的記錄裡，分享到群組或 LINE 都要你逐次確認。".tr)
            VStack(spacing: 0) {
                DSwitchRow(title: "錄音時顯示提示".tr, sub: "螢幕常亮小紅點，在場的人看得到".tr, on: hint) { hint.toggle() }
                    .accessibilityIdentifier("rec:hint")
                DRule(show: true)
                DSwitchRow(title: "自動分辨說話者".tr, sub: "逐字稿標誰說的，認錯可在明細裡改".tr, on: true, pending: true) {
                    status = "大D 一律分辨說話者；可以關掉待補。".tr
                }
                .accessibilityIdentifier("rec:speakers")
            }
            .padding(.top, 6)
        }
    }

    private func recSummary(_ m: Meeting, _ done: Bool) -> String {
        if m.status == .failed { return "整理失敗：{0}".trf(m.error ?? "未知錯誤".tr) }
        if !done { return "大D 正在整理這段錄音…".tr + " " + "整理好會通知你。".tr }
        let (d, t) = v2DecisionCount(m.id)
        return "決議 {0} 項、待辦 {1} 項已擷取，逐字稿都在明細裡；分享給群組前先讓你確認。".trf(d, t)
    }
}

/// 報告裡的決議、待辦數（talkcore RecDetail）。
@MainActor
func v2DecisionCount(_ id: String) -> (Int, Int) {
    let c = RecDetail.shared.parse(markdown: MeetingStore.shared.report(id), transcript: nil)
    let d = c.todos.filter { $0.decision }.count
    return (d, c.todos.count - d)
}

/// 「決議 2 項、待辦 4 項 · 昨天 16:00」（還在整理就寫整理中）。
@MainActor
func v2RecLine(_ m: Meeting) -> String {
    let time = v2DayWord(m.createdAt) + " " + Fmt.stamp(m.createdAt, "HH:mm")
    if m.status == .failed { return "整理失敗".tr + " · " + time }
    if m.status != .done { return "整理中…".tr + " · " + time }
    let (d, t) = v2DecisionCount(m.id)
    return (d + t > 0 ? "決議 {0} 項、待辦 {1} 項".trf(d, t) : "已整理".tr) + " · " + time
}

/// 錄音中的波形：原稿 .wave.red（36 根、錄音中上下起伏）。只是「正在錄」的提示，不是音量。
struct V2LiveWave: View {
    let live: Bool
    var color: Color = v2Tint(0xFFE0B7BC)
    private let base: [CGFloat] = [8, 30, 14, 28, 19, 26, 23, 22, 27, 17, 29, 11, 30, 10, 29, 16, 27, 21, 24, 25, 20, 28, 14, 30, 9, 30, 13, 29, 18, 26, 23, 22, 26, 18, 29, 12]
    var body: some View {
        TimelineView(.animation(paused: !live)) { ctx in
            let t = ctx.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 1)
            HStack(spacing: 3) {
                ForEach(base.indices, id: \.self) { i in
                    let k = live ? 9 + 27 * (0.5 - 0.5 * cos(2 * .pi * (t - Double(i) * 0.045))) : base[i]
                    Capsule().fill(color).frame(width: 4, height: k)
                }
            }
            .frame(height: 44)
        }
        .padding(.top, 10).padding(.bottom, 2)
        .accessibilityHidden(true)
    }
}

/// 原稿 .record-row：44 圓角方塊 emoji、標題＋小字、右邊金色「明細 ›」。
struct V2RecordRow: View {
    let emoji: String, title: String, sub: String
    var go = "明細 ›".tr
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            HStack(spacing: 12) {
                V2Label(emoji, 16.8, Daily.navy, 900, 27.72, literal: true).frame(width: 44, height: 44).background(Paper.round(14).fill(v2Tint(0xFF8FA0B5)))
                VStack(alignment: .leading, spacing: 0) {
                    V2Label(title, 16, Daily.navy, 700, 21.6, literal: true)
                    V2Label(sub, 13.6, Daily.muted, 400, 19.04, literal: true)
                }
                .padding(.trailing, 11)
                Spacer(minLength: 0)
                V2Label(go, 13.6, Daily.goldText, 900, 19.04, literal: true)
            }
            .padding(.horizontal, 2).padding(.vertical, 12).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
