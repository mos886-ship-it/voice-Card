import SwiftUI
import TalkCore

/// 「我的」與其子頁（照 Android `V2Personal.kt` 的 `V2Me`）。
/// languages／設定 這兩項在 Android 開的是舊版頁面；iOS 的 V2 還沒接舊版，先用說明代替（見 交接/iOS_V2/README.md）。
struct V2Me: View {
    let page: String
    let state: V2Workspace
    let actor: Int32
    let save: V2Save
    let go: (String) -> Void

    private let pages = ["theme", "symbol", "watch", "car", "languages", "assistants"]
    private let names = ["外觀主題", "我的騎乘符號", "手錶版大D", "車機版大D", "翻譯語言包", "AI 助理設定"]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if page != "watch" && page != "car" { Head(pages.firstIndex(of: page).map { names[$0] } ?? "我的") }
            switch page {
            case "theme": V2ThemePage()
            case "symbol": symbol
            case "languages":
                Panel { Note("翻譯語言包在舊版「翻譯 › 設定」；iOS 的 V2 頁面之後接上。") }
            case "assistants": assistants
            case "watch": V2WatchPage()
            case "car": V2CarPage(go: go)
            default:
                Panel {
                    Head(name)
                    Act("切換模擬身分") { go("account") }
                    Act("使用者", primary: true) { go("account") }
                }
                MyDevices(go: go)
                Panel {
                    ForEach(Array(pages.enumerated()), id: \.offset) { i, p in
                        if p != "watch" && p != "car" { Act(names[i]) { go(p) } }
                    }
                }
            }
        }
    }

    private var name: String { Int(actor) < v2People.count ? v2People[Int(actor)] : "" }

    private var symbol: some View {
        let symbols = ["◆", "●", "▲", "★", "✦", "⬟"]
        let mine = (state.symbols[KotlinInt(int: actor)] as? String) ?? "◆"
        return Panel {
            Head(mine + "   " + name)
            Choices(items: symbols, selected: symbols.firstIndex(of: mine) ?? 0) { i in save { $0.withSymbol(actor: actor, symbol: symbols[i]) } }
        }
    }

    private var assistants: some View {
        let allowed = ((state.permissions[KotlinInt(int: actor)] as? Set<String>) ?? []).contains("board")
        return Panel {
            Note("僅使用本機合成資料")
            V2Toggle(label: "允許佈告草稿", value: allowed) { save { $0.withBoardDrafts(actor: actor, allowed: !allowed) } }
            Note("手動草稿，確認後才會發布")
        }
    }
}

/// 切換模擬身分（照 Android V2Shell "account"）。
struct V2Account: View {
    let actor: Int32
    let choose: (Int32) -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Head("切換模擬身分")
            Note("僅使用本機合成資料")
            ForEach(1..<v2People.count, id: \.self) { i in
                Act(v2People[i], primary: Int(actor) == i) { choose(Int32(i)) }
            }
        }
    }
}

/// Android 一般頁面的上方列（返回、藍鵲大D、模擬身分膠囊）＋可捲內容（padding 16、間距 12）。
struct PlainPage<Content: View>: View {
    let actor: Int32
    let back: () -> Void
    let home: () -> Void
    let account: () -> Void
    @ViewBuilder var content: Content

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                Button(action: back) {
                    Image(systemName: "arrow.left").font(.system(size: 20, weight: .semibold)).foregroundStyle(Paper.navy)
                        .frame(width: 44, height: 44)
                }
                .accessibilityLabel("返回".tr)
                Button(action: home) {
                    HStack(spacing: 6) {
                        Image("V2/v2_c1").resizable().frame(width: 25, height: 25).clipShape(Paper.round(8))
                        HStack(spacing: 0) {
                            V2Label("藍鵲", 13.76, Paper.navy, 900)
                            V2Label("大D", 13.76, Paper.gold, 900)
                        }
                    }
                    .padding(5)
                }
                .buttonStyle(.plain)
                Spacer()
                PaperPill(label: "模擬".tr + " · " + (Int(actor) < v2People.count ? v2People[Int(actor)] : ""), small: true, click: account)
            }
            .padding(.leading, 6).padding(.trailing, 11).padding(.top, 6).padding(.bottom, 8)
            HairLine()
            ScrollView {
                VStack(alignment: .leading, spacing: 12) { content }.padding(16)
            }
        }
    }
}
