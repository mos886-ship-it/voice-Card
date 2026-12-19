import SwiftUI

/// 翻譯設定（補齊 8 頁 data-screen="translatesettings"，照 Android `V2TranslateSettings.kt`）：一次設好。
/// 語言＝新版翻譯頁的「我說的／對方說的」；線上辨識、朗讀、語速、字幕大小、原文、存翻譯記錄都是舊翻譯設定的同一個值；
/// 常用詞彙＝舊的「翻譯更正」。待補（灰）：客語、自動偵測、通話與視訊翻譯三項、新增常用詞彙。
struct V2TranslateSettingsPage: View {
    let back: () -> Void
    let open: (String) -> Void
    @AppStorage("v2-translate.me") private var me = "zh-TW"
    @AppStorage("v2-translate.meList") private var meList = ""
    @AppStorage("v2-translate.them") private var them = HostTaigi.tag
    @AppStorage(LiveCaptions.onlineKey) private var online = true
    @AppStorage(LiveCaptions.readAloudKey) private var speak = false
    @AppStorage(Speaker.rateKey) private var rate = 1.0
    @AppStorage(LiveCaptions.textSizeKey) private var size = 1
    @AppStorage(LiveCaptions.showOriginalKey) private var original = true
    @AppStorage(TranslationStore.autoSaveKey) private var save = true
    @ObservedObject private var records = TranslationStore.shared
    @State private var fixes = TranslateFixes.all
    @State private var confirmClear = false
    @State private var note: String?

    private func name(_ t: String) -> String {
        if t == "zh-TW" { return "國語".tr }
        if t == "hak" { return "客語".tr }
        if HostTaigi.isHostLang(t) { return "台語".tr }
        return TranslateLangs.name(t)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                DailyTitle(back: "‹ " + "語言包".tr, icon: "translate", title: "翻譯設定".tr, tag: "一次設好".tr, tagBg: Daily.doneBg, tagFg: Daily.green, onBack: back)
                    .padding(.bottom, -12)
                langs
                DCard {
                    DH4(text: "朗讀與字幕".tr)
                    DSwitchRow(title: "自動朗讀譯文".tr, sub: "面對面翻譯時唸給對方聽".tr, on: speak) { speak.toggle() }.accessibilityIdentifier("ts:speak")
                    DRule(show: true)
                    let rates: [(Double, String)] = [(0.75, "慢一點"), (1.0, "正常"), (1.25, "快一點")]
                    kv("朗讀語速".tr, (rates.first { abs($0.0 - rate) < 0.01 }?.1 ?? "正常").tr)
                    pills(rates.map { ($0.1, abs($0.0 - rate) < 0.01, false) }) { i in rate = rates[i].0 }
                    let sizes = [(1, "標準"), (2, "大字"), (3, "特大")]
                    kv("字幕大小".tr, size == 0 ? "小".tr : (sizes.first { $0.0 == size }?.1 ?? "標準").tr).padding(.top, 6)
                    pills(sizes.map { ($0.1, size == $0.0, false) }) { i in size = sizes[i].0 }
                    DSwitchRow(title: "同時顯示原文".tr, sub: "譯文旁附對方原話，方便對照".tr, on: original) { original.toggle() }
                        .padding(.top, 6).accessibilityIdentifier("ts:original")
                }
                DCard {
                    DH4(text: "通話與視訊翻譯".tr)
                    DSwitchRow(title: "接聽自動開啟翻譯".tr, sub: "依聯絡人的語言自動切換，不用每次設定".tr, on: false, pending: true) { note = "通話翻譯設定待補。".tr }
                    DRule(show: true)
                    DSwitchRow(title: "雙向翻譯".tr, sub: "你說的譯給對方、對方說的譯給你".tr, on: false, pending: true) { note = "通話翻譯設定待補。".tr }
                    DRule(show: true)
                    DSwitchRow(title: "視訊左右分屏字幕".tr, sub: "兩邊各顯示自己的語言".tr, on: false, pending: true) { note = "通話翻譯設定待補。".tr }
                }
                words
                VStack(spacing: 0) {
                    DCta(label: "去管理語言包下載 ›".tr, bg: Daily.card, line: Daily.line2) { open("languages") }.accessibilityIdentifier("ts:packs")
                    DCta(label: "設定好，開始即時翻譯".tr) { open("translate") }.accessibilityIdentifier("ts:start")
                }
                .padding(.top, -14)
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("translatesettingsBody")
    }

    private var selectedLanguages: [String] {
        [me] + meList.split(separator: ",").map(String.init).filter { $0 != me }
    }

    private var langs: some View {
        DCard(frame: v2Tint(0xFFC6DCD0)) {
            DH4(text: "我的語言".tr)
            DP(text: "大D 先聽懂你說的，再譯給對方；對方說的，譯回你的語言顯示與朗讀。".tr)
            let selected = selectedLanguages
            kv("我說的語言".tr, selected.map(name).joined(separator: "、")).padding(.top, 6)
            let mine = [("zh-TW", "國語"), (HostTaigi.tag, "台語"), ("hak", "客語"),
                        ("ja-JP", "日語"), ("vi-VN", "越南語"), ("ko-KR", "韓語")]
            pills(mine.map { ($0.1, selected.contains($0.0), $0.0 == "hak") }) { i in
                let language = mine[i].0
                guard language != "hak" else { note = "客語翻譯待補。".tr; return }
                var languages = selected
                if languages.contains(language) {
                    guard languages.count > 1 else { return }
                    languages.removeAll { $0 == language }
                } else {
                    languages.append(language)
                }
                me = languages[0]
                meList = languages.joined(separator: ",")
            }
            kv("預設對方語言".tr, name(them)).padding(.top, 6)
            let theirs = [(HostTaigi.tag, "台語"), ("hak", "客語"), ("en-US", "英語"),
                          ("ja-JP", "日語"), ("vi-VN", "越南語"), ("ko-KR", "韓語")]
            pills(theirs.map { ($0.1, them == $0.0, $0.0 == "hak") }) { i in
                if theirs[i].0 == "hak" { note = "客語翻譯待補。".tr } else { them = theirs[i].0 }
            }
            DSwitchRow(title: "自動偵測對方語言".tr, sub: "對方開口，大D 自己判斷是哪種語言".tr, on: false, pending: true) { note = "自動偵測對方語言待補。".tr }
                .padding(.top, 6)
            DRule(show: true)
            DSwitchRow(title: "沒下載語言包先連網譯".tr, sub: "沒有離線語音就用線上辨識（聲音會傳出）".tr, on: online) { online.toggle() }.accessibilityIdentifier("ts:online")
            DRule(show: true)
            DSwitchRow(title: "離線優先".tr, sub: "有下載的語言先用離線包，更快、不吃流量".tr, on: true, pending: true) { note = "離線優先一直開著，不能關。".tr }
        }
    }

    private var words: some View {
        DCard {
            DH4(text: "常用詞彙與記錄".tr)
            DP(text: "家人名字、地名、藥名先教大D，翻譯才不會譯錯。".tr)
            VStack(spacing: 0) {
                if fixes.isEmpty { DP(text: "還沒有常用詞彙。".tr).padding(.vertical, 8).frame(maxWidth: .infinity, alignment: .leading) }
                ForEach(Array(fixes.enumerated()), id: \.element) { i, f in
                    HStack {
                        VStack(alignment: .leading, spacing: 0) {
                            V2Label(f.right, 16, Daily.navy, 700, 22.4, literal: true)
                            V2Label("「{0}」改成「{1}」".trf(f.wrong, f.right), 13.6, Daily.muted, 400, 19.72, literal: true)
                        }
                        Spacer()
                        V2Label(TranslateLangs.name(f.lang), 13.6, Daily.green, 900, 19.8, literal: true).padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(Daily.doneBg))
                        Button { TranslateFixes.remove(f); fixes = TranslateFixes.all } label: { V2Label("  ✕", 16, Daily.dangerInk, 900, 22, literal: true) }
                            .buttonStyle(.plain).accessibilityIdentifier("ts:wordDel:\(i)")
                    }
                    .padding(.horizontal, 2).padding(.vertical, 11)
                    DRule(show: i < fixes.count - 1)
                }
            }
            .padding(.top, 4)
            DWide(label: "＋ " + "新增常用詞彙".tr) { note = "新增常用詞彙待補：在「記錄」的翻譯記錄長按一句可以更正。".tr }.opacity(0.45)
            DSwitchRow(title: "保存翻譯記錄".tr, sub: "進「記錄」時間軸，隨時回看；關掉就不留".tr, on: save) { save.toggle() }
                .padding(.top, 6).accessibilityIdentifier("ts:save")
            DRule(show: true)
            let n = records.records.count
            if !confirmClear {
                DWide(label: "清除全部翻譯記錄".tr + (n > 0 ? "（{0}）".trf(n) : "")) {
                    if n == 0 { note = "沒有翻譯記錄。".tr } else { confirmClear = true }
                }
                .opacity(n == 0 ? 0.45 : 1).accessibilityIdentifier("ts:clear")
            } else {
                VStack(alignment: .leading, spacing: 0) {
                    V2Label("要刪掉 {0} 筆翻譯記錄嗎？刪了不能復原。".trf(n), 14.4, Daily.dangerInk, 900, 22, literal: true)
                    HStack(spacing: 8) {
                        DWide(label: "取消".tr) { confirmClear = false }.accessibilityIdentifier("ts:clearNo")
                        DWide(label: "刪除".tr, danger: true) {
                            records.records.forEach { records.delete($0) }
                            confirmClear = false; note = "已清除翻譯記錄。".tr
                        }
                        .accessibilityIdentifier("ts:clearYes")
                    }
                    .padding(.top, -4)
                }
                .padding(.top, 12)
            }
            DStatus(text: note).accessibilityIdentifier("ts:note")
        }
    }

    /// 原稿 .kv：左灰字、右粗字、下細線。
    private func kv(_ label: String, _ value: String) -> some View {
        VStack(spacing: 0) {
            HStack {
                V2Label(label, 14.88, Daily.muted, 400, 24.55, literal: true)
                Spacer()
                V2Label(value, 14.88, Daily.navy, 700, 24.55, literal: true)
            }
            .padding(.horizontal, 2).padding(.vertical, 9)
            DRule(show: true)
        }
    }

    private func pills(_ items: [(String, Bool, Bool)], pick: @escaping (Int) -> Void) -> some View {
        ChipFlow(spacing: 8) {
            ForEach(items.indices, id: \.self) { i in
                DPill(label: items[i].0.tr, on: items[i].1, pending: items[i].2, minWidth: 60) { pick(i) }
            }
        }
        .padding(.top, 10)
    }
}
