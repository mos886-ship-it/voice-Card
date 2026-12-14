import SwiftUI
import WatchKit

@main
struct DylanWatchApp: App {
    init() {
        WatchLink.shared.activate()
    }

    var body: some Scene {
        WindowGroup {
            WatchRoot()
        }
    }
}

/// 手錶主畫面（照 Android wear `MainActivity` 的 V2 版）：左右滑三頁——⓪ 手錶版大D 八畫面（主入口，錶冠／上下滑換畫面）
/// ① 錄音（手錶錄音／飲食／手機錄音）② 記錄。錄音中是不能滑走的全螢幕錄音畫面；手機在即時翻譯時上下分割雙語。
/// 錄音狀態放在 Recorder（StateObject 在這一層），重畫不會中斷錄音。
/// 左上角返回鍵（蓋在記錄內容、辨識語言頁上）。
private struct BackKey: View {
    let action: () -> Void
    var body: some View {
        Button(action: action) { Text("‹").font(.system(size: 22, weight: .bold)).foregroundStyle(Wui.cream).frame(width: 34, height: 30) }
            .buttonStyle(.plain).accessibilityLabel("返回".tr).accessibilityIdentifier("back")
    }
}

private struct WatchRoot: View {
    @ObservedObject private var link = WatchLink.shared
    @StateObject private var recorder = Recorder()
    @ObservedObject private var records = WatchRecords.shared
    /// 記錄內容、辨識語言這兩頁蓋在三頁上面（返回回到原頁）。
    @State private var detail: String?
    @State private var choosingLang = false
    @State private var page = UserDefaults.standard.integer(forKey: "watchPage")
    @State private var note: String?
    @State private var captionClosed = false
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        ZStack {
            WuiBackground(width: WKInterfaceDevice.current().screenBounds.width)
            if !recorder.isRecording, let pair = WatchCaption.split(link.caption), !captionClosed {
                WuiSplitCaption(original: pair.0, translated: pair.1) { captionClosed = true }
            } else if recorder.isRecording {
                WuiRecordingPage(recorder: recorder, waiting: link.pendingCount) { recorder.stop() }
            } else if let since = records.phoneRec {
                WuiPhoneRecordingPage(since: since, status: link.phoneStatus) { Task { await records.phone("stop") } }
            } else if choosingLang {
                WuiLangPage { choosingLang = false }
                    .overlay(alignment: .topLeading) { BackKey { choosingLang = false } }
            } else if let id = detail {
                WuiDetailPage(id: id, entry: records.result?.items.first { $0.id == id })
                    .overlay(alignment: .topLeading) { BackKey { detail = nil } }
                    .gesture(DragGesture(minimumDistance: 30).onEnded { if abs($0.translation.width) > 56 { detail = nil } })
            } else {
                TabView(selection: $page) {
                    WatchScreens().tag(0)
                    WuiRecordPage(status: status, locked: recorder.finalizing,
                                  onRecord: { recorder.start() },
                                  onFood: { recorder.start(food: true) },
                                  onPhone: { Task { await records.phone("start"); note = records.phoneError } },
                                  langLabel: records.langLabel, onLang: { choosingLang = true })
                        .tag(1)
                    WuiReportsPage(pending: link.pendingCount, onResend: { link.resendAll(force: true) }, onOpen: { detail = $0 }).tag(2)
                }
                .tabViewStyle(.page)
            }
        }
        .environment(\.colorScheme, .dark)
        .onReceive(NotificationCenter.default.publisher(for: WKApplication.didBecomeActiveNotification)) { _ in link.sendBattery() }
        .onChange(of: recorder.isRecording) { _, _ in note = nil }
        .onChange(of: link.caption) { _, c in if c.isEmpty { captionClosed = false } }
        // 回到前景：錄音中但收音停了（被打斷 / 系統暫停）就接著錄
        .onChange(of: scenePhase) { _, phase in if phase == .active { recorder.checkAlive() } }
        // 打開 App 時問一次手機有沒有在錄
        .task { await records.phone("query"); if records.phoneError != nil { await MainActor.run { records.clearError() } } }
        #if DEBUG
        // 測試用：-watchPage 2 開記錄頁、-watchLang YES 開語言頁、-watchDetail <id> 開記錄內容
        .onAppear {
            let u = UserDefaults.standard
            if u.object(forKey: "watchPage") != nil { page = u.integer(forKey: "watchPage") }
            if u.bool(forKey: "watchLang") { choosingLang = true }
            if let id = u.string(forKey: "watchDetail") { detail = id }
        }
        // 測試用：simctl launch <watch> <bundle> -autoRecordSeconds 12 [-autoRecordFood YES]
        .task {
            let sec = UserDefaults.standard.double(forKey: "autoRecordSeconds")
            guard sec > 0, !recorder.isRecording else { return }
            recorder.start(food: UserDefaults.standard.bool(forKey: "autoRecordFood"))
            try? await Task.sleep(for: .seconds(sec))
            recorder.stop()
        }
        #endif
    }

    /// 錄音頁下面一行狀態（照 Android：傳送中 → 已傳送 → 手機進度）。
    private var status: (String, Color) {
        if let note { return (note, Wui.sub) }
        switch recorder.state {
        case .denied: return ("需要麥克風權限才能錄音".tr, Wui.cream)
        case let .failed(msg): return (msg, Wui.cream)
        default: break
        }
        if recorder.sending && (recorder.finalizing || link.pendingCount > 0) { return ("正在傳送到手機…".tr, Wui.cream) }
        let s = link.phoneStatus
        if !s.isEmpty { return (s, s.contains("失敗") ? Wui.cream : Wui.greenText) }
        if recorder.sending { return ("✓ 已傳送到手機".tr, Wui.greenText) }
        return ("點「開始錄音」，說完再點一次".tr, Wui.sub)
    }
}
