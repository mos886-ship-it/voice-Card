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

/// 記錄頁：待傳的分段重送；錄音清單（手機整理好的報告）iOS 手錶還沒有跟手機要清單的協定。
struct WuiReportsPage: View {
    let pending: Int
    let onResend: () -> Void
    var body: some View {
        WuiPage(id: "page:reports") {
            Top(left: now(), right: "📋 " + "記錄".tr)
            WTitle(text: "最近記錄".tr, center: true)
            if pending > 0 {
                BtnCol {
                    Btn(label: "重送 {0} 段".trf(pending), small: "手機連上後送出".tr, icon: "🔄", start: true, action: onResend)
                        .accessibilityIdentifier("rep:resend")
                }
            }
            WSub(text: "還沒有錄音。\n錄完後，手機整理好的報告會列在這裡。".tr, center: true)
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
