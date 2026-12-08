import SwiftUI

/// 圓弧選單的六個主頁面。
enum Tab: String, CaseIterable {
    case home, records, food, translate, talk, settings

    func label(_ layout: LayoutMode) -> String {
        switch self {
        case .home: return layout == .overview ? "主頁".tr : "今天".tr
        case .records: return "錄音".tr
        case .food: return "飲食".tr
        case .translate: return "翻譯".tr
        case .talk: return "對話".tr
        case .settings: return "設定".tr
        }
    }
    var label: String { label(.quick) }
}

/// 排布（設定 → 排布，照用途取名，之後還會加）：快錄＝今天＋中間錄音鍵；總覽＝主頁＋五個分頁（含檔案）。跟配色分開設定。
enum LayoutMode: String, CaseIterable, Identifiable {
    case quick, overview
    static let key = "layout_mode"
    var id: String { rawValue }
    var label: String { self == .overview ? "總覽".tr : "快錄".tr }

    /// 1.1.87 存的 new / classic → quick / overview（App 啟動時換一次）。
    static func migrate() {
        let d = UserDefaults.standard
        switch d.string(forKey: key) {
        case "new": d.set(Self.quick.rawValue, forKey: key)
        case "classic": d.set(Self.overview.rawValue, forKey: key)
        default: break
        }
    }
    var note: String {
        self == .overview ? "主頁有快捷方塊、今日統計與最新報告。".tr
            : "「今天」集中顯示目前的記錄與常用動作。".tr
    }
}

struct RootView: View {
    // SceneStorage：換主題整個重畫時，仍停在原本的分頁（設定）
    @SceneStorage("tab") private var tab: Tab = .home
    @AppStorage(LayoutMode.key) private var layout: LayoutMode = .quick
    @State private var radial = RadialState()
    @ObservedObject private var remoteTalk = RemoteTalk.shared
    @State private var path: [String] = []
    @State private var toast: String?
    @State private var openedNotification = 0
    @ObservedObject private var photoCapture = FoodPhotoCapture.shared
    @ObservedObject private var translatePage = TranslatePage.shared
    @ObservedObject private var talkPage = TalkPage.shared
    @ObservedObject private var groupPage = GroupPage.shared

    var body: some View {
        GeometryReader { geo in
        NavigationStack(path: $path) {
            VStack(spacing: 0) {
                Group {
                    switch tab {
                    case .home:
                        if layout == .overview { OverviewDashboardView(open: open, select: select, toast: $toast) }
                        else { DashboardView(open: open, select: select, toast: $toast) }
                    case .records: RecordsHub(open: open, toast: $toast)
                    case .food: FoodHub(open: open, toast: $toast)
                    case .translate: TranslateHub(open: open, toast: $toast)
                    case .talk: TalkView(asTab: true)
                    case .settings: SettingsView()
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)

            }
            .overlay {
                if tab != .talk || !remoteTalk.connected || remoteTalk.minimized {
                    RadialNavigation(tab: tab, state: $radial, select: select)
                }
            }
            .onChange(of: tab) { _ in
                if radial.target != tab {
                    radial = RadialState(level: tab == .home || tab == .settings ? .home : .feature, target: tab)
                }
            }
            // 鍵盤出來時圓弧選單維持原位；「對話」分頁要打字（通話中、聊天），讓畫面跟著鍵盤往上
            .ignoresSafeArea(.keyboard, edges: tab == .talk ? [] : .bottom)
            .background(AppBackdrop())
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: String.self) { id in
                if id.hasPrefix(GroupPage.prefix) {
                    GroupChatView(key: String(id.dropFirst(GroupPage.prefix.count))) { if !path.isEmpty { path.removeLast() } }
                        .toolbar(.hidden, for: .navigationBar)
                } else if id == TalkPage.route {
                    TalkView().toolbar(.hidden, for: .navigationBar)
                } else {
                    DetailView(id: id) { if !path.isEmpty { path.removeLast() } }
                        .toolbar(.hidden, for: .navigationBar)
                }
            }
        }
        .environment(\.pageWidth, geo.size.width)
        }
        .toast($toast)
        // 來電：整頁（App 開著時任何畫面）
        // 聊天視訊：全螢幕或小視窗，離開聊天室也還在（1.1.427）
        .overlay { ChatVideoOverlay() }
        .overlay { IncomingCallView().animation(.easeOut, value: RemoteTalk.shared.calls) }
        // 遠距對話：推一頁（用全螢幕蓋在翻譯頁上會跟翻譯頁自己的視窗打架，打不開）
        .onChange(of: talkPage.presented) { on in
            guard on else { return }
            talkPage.presented = false
            path = []
            tab = .talk   // 遠距對話是自己的分頁（邀請連結、時間軸、來電都到這裡）
        }
        .onAppear { openNotificationChat() }
        .onChange(of: groupPage.notification?.serial) { _ in openNotificationChat() }
        // 群組聊天室：推一頁
        .onChange(of: groupPage.openKey) { k in
            guard let k else { return }
            groupPage.openKey = nil
            path.append(GroupPage.prefix + k)
        }
        // 舊的「即時翻譯」入口（主頁、錄音卡）：改到「翻譯」分頁
        .onChange(of: translatePage.presented) { on in
            guard on else { return }
            translatePage.presented = false
            path = []
            UserDefaults.standard.set(0, forKey: "hub_" + Pillar.translate.rawValue)
            tab = .translate
        }
        .sheet(isPresented: $photoCapture.presented) {
            FoodPhotoSheet { id in
                if let id { path = []; tab = .food; toast = "照片已送出，AI 估算中".tr }
                else { tab = .home }   // 拍＋說：錄音卡在「今天」
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: WidgetBridge.showHome)) { _ in path = []; tab = .home }
        .onReceive(NotificationCenter.default.publisher(for: WidgetBridge.openReport)) { note in
            guard let id = note.object as? String else { return }
            tab = .records
            path = [id]   // 小工具點最新報告
        }
        .onReceive(NotificationCenter.default.publisher(for: AudioImport.didImport)) { note in
            path = []
            tab = (note.userInfo?["tab"] as? String) == "settings" ? .settings : .records
            toast = note.object as? String
        }
    }

    private func openNotificationChat() {
        guard let request = groupPage.notification, request.serial != openedNotification else { return }
        openedNotification = request.serial
        let key = request.key
        tab = .talk
        radial = RadialState(level: .section, target: .talk)
        path = [GroupPage.prefix + key]
    }

    private func open(_ id: String) { path.append(id) }
    private func select(_ t: Tab) { tab = t }
}
