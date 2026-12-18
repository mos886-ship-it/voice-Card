import SwiftUI
import TalkCore

/// 發起活動第一步：選活動樣本（照 Android `V2Initiate.kt`、`V2Templates.kt`）。

struct ActivitySample {
    let title, sub, name, example, note: String
    let modules: [String]
    let defaults: [Int]
}

let activitySamples: [ActivitySample] = [
    ActivitySample(title: "🍲 聚會餐敘", sub: "出席 · 攜帶清單 · 費用 · 照片", name: "聚會餐敘帶入這些模組", example: "週日晚餐 · 阿嬤家",
                   note: "預設每週固定、長輩大字確認；平安回報與飲食週報是群組常駐卡，不在這場活動裡。在餐廳聚餐時，深度頁就是聚餐頁：訂位、點餐投票、忌口彙整、分帳、美食打卡。",
                   modules: ["出席確認", "訂位", "點餐投票", "忌口彙整", "費用分帳", "美食打卡", "集合點與 GPS", "爬梯子・骰子"], defaults: [0, 1, 2, 3, 4, 5]),
    ActivitySample(title: "🥾 登山健行", sub: "集合點 · 裝備 · 天氣 · GPS 落隊", name: "登山健行帶入這些模組", example: "七星山主峰 · 苗圃登山口集合",
                   note: "預設不定期、再約一次複製；天氣備案投票與下山平安回報是登山樣本的標配。",
                   modules: ["出席與共乘", "集合點與 GPS 落隊", "裝備清單", "天氣備案投票", "攻頂打卡", "下山平安回報", "費用分攤", "爬梯子・骰子"], defaults: [0, 1, 2, 3, 4, 5]),
    ActivitySample(title: "🚴 騎乘", sub: "路線 · 配速分組 · 儀表 · 落隊", name: "騎乘帶入這些模組", example: "河濱 42 公里 · 大稻埕出發",
                   note: "預設不定期、再約一次複製；騎乘儀表跟著活動走，結束里程自動進記錄。",
                   modules: ["出席確認", "配速分組", "集合點與補給", "裝備檢查", "GPS 落隊", "騎乘儀表", "騎後美食打卡", "費用分攤", "爬梯子・骰子"], defaults: [0, 1, 2, 3, 4, 5, 6]),
    ActivitySample(title: "🏸 羽球運動", sub: "場地 · 出席候補 · 記分板 · 費用", name: "羽球運動帶入這些模組", example: "週三羽球 · 兩面場地",
                   note: "預設每週固定、自動產生下一場；額滿開候補，有人請假依序遞補。",
                   modules: ["出席與候補", "場地與時間", "分隊", "羽球記分板", "費用分攤", "裝備與用球", "照片打卡", "爬梯子・骰子"], defaults: [0, 1, 2, 3, 4, 5, 7]),
    ActivitySample(title: "⛳ 高爾夫球", sub: "大群組分小組 · 開球時間 · 記分卡 · 淨桿排行", name: "高爾夫球帶入這些模組", example: "月例賽 · 青山球場 18 洞",
                   note: "預設每月固定、大群組分小組：報名截止後大D 依差點平衡分組（每組 4 人），開球時間每 8 分鐘一組，名單與時間自動進每人建議欄。",
                   modules: ["出席與候補", "小組分組與開球時間", "逐洞記分卡", "差點與淨桿排行", "特別獎", "費用分攤", "賽後餐敘", "照片打卡", "爬梯子・骰子"], defaults: [0, 1, 2, 3, 4, 5, 6]),
    ActivitySample(title: "✏️ 自訂活動", sub: "空白開始，自己勾模組", name: "自訂活動帶入這些模組", example: "未命名活動",
                   note: "空白開始自己勾模組；勾好的組合發布時可存成這個群組的常用樣本，下次一按就好。",
                   modules: ["出席確認", "集合點與 GPS", "清單", "投票", "費用分攤", "照片打卡", "平安回報", "爬梯子・骰子"], defaults: [0]),
    ActivitySample(title: "🏥 回診照顧", sub: "陪診出席 · 藥袋清單 · 提前提醒", name: "回診照顧帶入這些模組", example: "媽媽回診 · 誰陪診",
                   note: "預設單次、辦完結束；只邀指定家人最常見。深度頁是回診照顧頁：候診叫號、用藥清單、醫囑整理、陪診分工，醫囑同步家庭群要陪診者確認。",
                   modules: ["陪診分工", "候診進度", "用藥清單", "醫囑整理", "提前出門提醒", "翻譯通話", "費用分攤", "爬梯子・骰子"], defaults: [0, 1, 2, 3, 4, 5]),
]

struct BackPill: View {
    let label: String
    let back: () -> Void
    var body: some View {
        Button(action: back) {
            V2Label(label, 14.08, Paper.second, 900, 20).padding(.horizontal, 14).frame(minHeight: 40)
                .background(Capsule().fill(Paper.card)).overlay(Capsule().stroke(Paper.darkLine, lineWidth: 1.14))
        }
        .buttonStyle(.plain)
    }
}

struct InitiateBody: View {
    let group: V2Group?
    let draft: V2LaunchDraft?
    let back: () -> Void
    /// (草稿, 是否發布) → 存了沒（只有存草稿成功才顯示「已存草稿」）。
    let submit: (V2LaunchDraft, Bool) -> Bool
    @State private var sample = -1
    @State private var modules: [Int] = []
    @State private var time = 0
    @State private var scope = 0
    @State private var showTime = false
    @State private var saved = false

    private var first: Int {
        if let draft { return Int(draft.sample) }
        let pins = group?.pinnedTemplates.map { ($0 as! KotlinInt).intValue } ?? []
        if let p = pins.min() { return [0, 1, 2, 3, 6, 5][safe: p] ?? 0 }
        return 0
    }

    var body: some View {
        let s = sample < 0 ? first : sample
        let item = activitySamples[s]
        let mods = sample < 0 ? (draft?.modules.map { ($0 as! KotlinInt).intValue } ?? item.defaults) : modules
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 10) {
                    BackPill(label: "‹ 群組首頁", back: back)
                    V2Label("發起活動", 21.6, Paper.navy, 700, 35.64, serif: true).frame(maxWidth: .infinity, alignment: .leading)
                    PaperTag(text: group?.name ?? "我們這一家".tr)
                }
                .padding(.top, 6).padding(.bottom, 14)
                V2Label("第一步：選活動樣本。樣本只是帶入預設模組與提醒節奏，發布前都能增減；任何群組都能發起任何活動。從已完成活動再發起時，樣本與模組已先複製好，你只要換新日期、確認邀請名單。",
                        14.72, Paper.muted, 400, 24.288, strong: ["活動樣本"])
                VStack(spacing: 10) {
                    ForEach(Array(stride(from: 0, to: activitySamples.count, by: 2)), id: \.self) { r in
                        HStack(alignment: .top, spacing: 10) {
                            ForEach(r..<min(r + 2, activitySamples.count), id: \.self) { i in sampleTile(i, on: s == i) }
                            if r + 1 >= activitySamples.count { Color.clear.frame(maxWidth: .infinity) }
                        }
                        .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .padding(.top, 12)
                SheetCard {
                    HStack {
                        V2Label(item.name, 16, Paper.navy, 700, 26.4).frame(maxWidth: .infinity, alignment: .leading)
                        PaperTag(text: "可增減", blue: true)
                    }
                    ChipFlow(spacing: 8) {
                        ForEach(Array(item.modules.enumerated()), id: \.offset) { i, text in
                            let on = mods.contains(i)
                            Button { modules = on ? mods.filter { $0 != i } : mods + [i]; sample = s; saved = false } label: {
                                V2Label((on ? "✓ " : "") + text.tr, 14.4, on ? Paper.card : Paper.second, 800, 20, literal: true)
                                    .padding(.horizontal, 16.65).frame(minHeight: 42)
                                    .background(Capsule().fill(on ? Paper.green : Paper.card))
                                    .overlay(Capsule().stroke(on ? Paper.green : Paper.darkLine, lineWidth: 1.14))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.top, 8)
                    ChoiceStatus(text: "已開啟 ".tr + "\(mods.count)／\(item.modules.count)" + " 個模組。".tr + item.note.tr)
                }
                .padding(.top, 12)
                SheetCard {
                    V2Label("必填只有三件事", 16, Paper.navy, 700, 26.4)
                    HStack {
                        V2Label("標題", 14.88, Paper.navy, 700, 24.55).frame(maxWidth: .infinity, alignment: .leading)
                        V2Label(item.example, 14.88, Paper.muted, 400, 24.55)
                    }
                    .padding(.horizontal, 2).padding(.vertical, 9).padding(.top, 6)
                    HairLine()
                    V2Label("時間", 15.2, Paper.navy, 700, 25.08).padding(.top, 10)
                    GroupPills(items: ["已定時間", "時間待定 → 先投票"].map(\.tr), active: time) { time = $0; showTime = true; saved = false }.padding(.top, 6)
                    V2Label("邀請誰", 15.2, Paper.navy, 700, 25.08).padding(.top, 10)
                    GroupPills(items: [group == nil ? "全群 7 人".tr : "全群".tr + " \(group!.members.count)", "指定成員".tr, "可帶朋友".tr], active: scope) {
                        scope = $0; showTime = false; saved = false
                    }
                    .padding(.top, 6)
                    ChoiceStatus(text: status)
                    BodyNote(text: "地點、名額、費用可以後補——沒填的欄位大D 在建議欄私下追你，不擋發布。最低成行人數可設：達標自動成行，截止未達先問你照辦或取消，不自動取消。", top: 9)
                }
                .padding(.top, 12)
                SheetCard {
                    V2Label("發布後怎麼通知", 16, Paper.navy, 700, 26.4)
                    BodyNote(text: "只進每位受邀者的建議欄＋群組佈告欄一張活動卡，不推播全群；截止前只私下提醒未回的人。緊急活動才可勾「即時推播」，要你再確認一次。也可以從對話說一句「週六去爬七星山」、投票結果、或舊活動「再約一次」進來——入口不同，進的都是這一張確認頁。",
                             strong: ["建議欄", "不推播全群"])
                }
                .padding(.top, 12)
                HStack(spacing: 9) {
                    ForEach(Array(["先存草稿", "發布活動"].enumerated()), id: \.offset) { i, label in
                        Button {
                            saved = submit(V2LaunchDraft.companion.of(sample: Int32(s), modules: mods.map { KotlinInt(int: Int32($0)) }, time: Int32(time), scope: Int32(scope)), i == 1)
                        } label: {
                            V2Label(label, 13.33, i == 0 ? Paper.second : Paper.card, 900).frame(maxWidth: .infinity, minHeight: 46)
                                .background(Paper.round(12).fill(i == 0 ? Paper.ground : Paper.gold))
                                .overlay(Paper.round(12).stroke(i == 0 ? Paper.darkLine : Paper.gold, lineWidth: 1.14))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.top, 12)
                if saved { ChoiceStatus(text: "📝 已存草稿：只有你看得到，群組裡還沒有任何通知；改好再發布。") }
                else { Spacer().frame(height: 12) }
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("initiateBody")
    }

    private var status: String {
        if showTime && time == 0 { return "時間已定：發布後直接進大家的今天頁與建議欄確認出席。" }
        if showTime { return "時間未定：大D 自動開時間投票，結果出來你按確認才正式發布，不用先猜大家哪天有空。" }
        if scope == 1 { return "只邀指定成員：沒被邀的人看不到這場活動，適合小聚或陪診。" }
        if scope == 2 { return "可帶朋友：朋友用 LINE 連結以訪客參加，只看這場活動、不進群組、看不到佈告欄。" }
        if let group { return "全群".tr + " \(group.members.count)" }
        return "邀請全群 7 人：每人建議欄一張確認卡，不推播洗版。"
    }

    private func sampleTile(_ i: Int, on: Bool) -> some View {
        let option = activitySamples[i]
        return Button { sample = i; modules = option.defaults; saved = false } label: {
            VStack(alignment: .leading, spacing: 0) {
                V2Label(option.title, 13.33, Paper.navy, 700, 19.2)
                V2Label(option.sub, 13.12, Paper.muted, 400, 19.2).padding(.trailing, i == 6 ? 6 : 0)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading).frame(minHeight: 76)
            .padding(.horizontal, on ? 14 : 13).padding(.vertical, on ? 16 : 15.1)
            .background(Paper.round(16).fill(on ? Paper.cream : Paper.card))
            .overlay(Paper.round(16).stroke(on ? Paper.gold : Paper.line, lineWidth: on ? 1.9 : 1.14))
        }
        .buttonStyle(.plain)
    }
}
