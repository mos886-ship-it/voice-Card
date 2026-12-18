import SwiftUI
import TalkCore

/// 建立群組（照 Android `V2CreatePage.kt`）與群組頁共用的小元件。

struct PaperTag: View {
    let text: String
    var blue = false
    var body: some View {
        V2Label(text, 12, blue ? Paper.blue : V2Look.t.tagGoldText, 900, 19.8)
            .padding(.horizontal, 9).padding(.vertical, 2)
            .background(Paper.pill.fill(blue ? V2Look.t.tagBlue : V2Look.t.tagGold))
    }
}

struct PaperTitle: View {
    let title: String
    let tag: String
    var body: some View {
        HStack {
            V2Label(title, 21.6, Paper.navy, 700, 35.64, serif: true, literal: true).frame(maxWidth: .infinity, alignment: .leading)
            PaperTag(text: tag)
        }
        .padding(.top, 6).padding(.bottom, 14)
    }
}

struct PaperAction: View {
    let text: String
    let click: () -> Void
    var body: some View {
        Button(action: click) {
            V2Label(text, 16.32, Paper.onAction, 900, 23)
                .frame(maxWidth: .infinity, minHeight: 56).padding(.horizontal, 16)
                .background(Paper.round(16).fill(Paper.action))
        }
        .buttonStyle(.plain).padding(.top, 14)
    }
}

struct BodyNote: View {
    let text: String
    var top: CGFloat = 6
    var strong: [String] = []
    var body: some View {
        V2Label(text, 14.4, Paper.muted, 400, 23.76, strong: strong).frame(maxWidth: .infinity, alignment: .leading).padding(.top, top)
    }
}

struct ChoiceStatus: View {
    let text: String
    var body: some View {
        V2Label(text, 14.72, Paper.green, 900, 24.288).padding(.trailing, 5).padding(.top, 12)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// 一排可換行的膠囊（Android GroupPills）。
struct GroupPills: View {
    let items: [String]
    let active: Int
    let action: (Int) -> Void
    var body: some View {
        ChipFlow(spacing: 8) {
            ForEach(Array(items.enumerated()), id: \.offset) { i, title in PaperPill(label: title, on: i == active) { action(i) } }
        }
    }
}

struct CreateBody: View {
    let anyone: Bool
    let permission: (Bool) -> Void
    let pins: [Int]
    let pin: (Int) -> Void
    let finish: () -> Void
    private let labels = ["聚會餐敘", "登山健行", "騎乘", "羽球運動", "回診照顧", "自訂活動"]
    private let icons = ["🍲", "🥾", "🚴", "🏸", "🏥", "✏️"]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                PaperTitle(title: "建立群組".tr, tag: "不選類型".tr)
                HStack(spacing: 6) { ForEach(0..<3, id: \.self) { Capsule().fill($0 == 0 ? Paper.gold : Paper.line).frame(height: 5) } }
                V2Label("群組只管人：成員、對話、佈告欄。建群不選家庭／登山／打球——要做什麼事，之後在群組裡發起活動時再選活動樣本，同一個群聚餐、登山、打球都能辦，不被類型綁住。",
                        14.72, Paper.muted, 400, 24.288, strong: ["人", "發起活動時再選活動樣本"]).padding(.top, 14)
                SheetCard {
                    V2Label("三步就好", 16, Paper.navy, 700, 26.4)
                    BodyNote(text: "① 取名字（例：我們這一家、週末出遊群）　② 邀請成員（LINE／QR）　③ 確認誰能發起活動")
                    ChipFlow(spacing: 8) {
                        PaperPill(label: "全員可發起（預設）", on: anyone) { permission(true) }
                        PaperPill(label: "需管理者核准", on: !anyone) { permission(false) }
                    }
                    .padding(.top, 10)
                    ChoiceStatus(text: anyone ? "全員都能發起活動，發起者就是主辦人；發布只進建議欄、不推播全群，不怕洗版。"
                                              : "成員發起先進管理者建議欄，管理者按確認才發布；適合人多的群組。")
                }
                .padding(.top, 12)
                SheetCard {
                    HStack(spacing: 20) {
                        V2Label("📌 釘選常用活動樣本（可跳過）", 16, Paper.navy, 700, 26.4).frame(maxWidth: .infinity, alignment: .leading)
                        PaperTag(text: "只是快捷，不是限制", blue: true).frame(width: 104)
                    }
                    BodyNote(text: "常辦的活動先釘在群組首頁，發起時一按就好；沒釘的樣本一樣隨時能選，之後用過的會自動排前面。", top: 8)
                    ChipFlow(spacing: 8) {
                        ForEach(labels.indices, id: \.self) { i in
                            let on = pins.contains(i)
                            Button { pin(i) } label: {
                                V2Label((on ? "✓ " : "") + icons[i] + " " + labels[i].tr, 14.4, on ? Paper.onCheck : Paper.second, 800, 20, literal: true)
                                    .padding(.horizontal, 16.45).padding(.vertical, 9).frame(minHeight: 42)
                                    .background(Paper.pill.fill(on ? Paper.check : Paper.card))
                                    .overlay(Paper.pill.stroke(on ? Paper.check : Paper.darkLine, lineWidth: 1.14))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.top, 8)
                    ChoiceStatus(text: pins.isEmpty ? "沒有釘選也沒關係 · 發起活動時全部樣本都在，用過的會自動排前面".tr
                                 : "已釘選：".tr + pins.sorted().map { labels[$0].tr }.joined(separator: "、".tr) + " · 之後在群組設定隨時增減，沒釘的樣本一樣能選".tr)
                }
                .padding(.top, 12)
                SheetCard {
                    V2Label("建好後，群組首頁固定這四件事", 16, Paper.navy, 700, 26.4)
                    BodyNote(text: "管理（活動與待確認）｜對話｜📌 佈告欄｜成員。天天要用的平安回報、飲食週報是常駐卡，自己開關——家人群開平安回報，登山團也可以開，不綁群組類型。", strong: ["常駐卡"])
                }
                .padding(.top, 12)
                PaperAction(text: "建立完成，看群組首頁", click: finish)
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("createBody")
    }
}

/// 建群第二段：名字、邀誰、設定（照 Android `V2Create`）。
struct V2Create: View {
    let targets: [Int32]
    let initialAnyone: Bool
    let create: (String, Set<Int32>, Bool, Bool) -> Void
    @State private var step = 0
    @State private var name = ""
    @State private var invited: [Int32] = []
    @State private var anyone: Bool?
    @State private var ai = false
    var body: some View {
        let any = anyone ?? initialAnyone
        Head("建立群組".tr + "   \(step + 1) / 3")
        Panel {
            switch step {
            case 0: V2Input(label: "群組名稱", value: Binding(get: { name }, set: { name = String($0.prefix(80)) }))
            case 1:
                ForEach(targets, id: \.self) { who in
                    V2Toggle(label: v2Name(who), value: invited.contains(who)) {
                        if let i = invited.firstIndex(of: who) { invited.remove(at: i) } else { invited.append(who) }
                    }
                }
            default:
                Head(name)
                Note(invited.map(v2Name).joined(separator: ", "), literal: true)
                V2Toggle(label: "所有成員可發起活動", value: any) { anyone = !any }
                V2Toggle(label: "允許佈告草稿", value: ai) { ai.toggle() }
                Note("活動只對指定成員開放")
            }
            if step < 2 && !name.trimmingCharacters(in: .whitespaces).isEmpty { Act("下一步", primary: true) { step += 1 } }
            if step == 2 { Act("完成建群", primary: true) { create(name, Set(invited), any, ai) } }
            if step > 0 { Act("上一步") { step -= 1 } }
        }
    }
}
