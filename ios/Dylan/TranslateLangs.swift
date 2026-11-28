import SwiftUI
import Foundation
import Speech
#if canImport(Translation)
import Translation
#endif

/// 即時翻譯的語言（照 Android `TranslateLangs`）：不再寫死，直接問手機。
/// - 說的：`SFSpeechRecognizer.supportedLocales()`（存辨識代碼，例如 zh-TW、en-GB，可以選地區口音），標「手機上」／「線上」。
/// - 翻成：iOS 18 的 Apple 翻譯支援的語言（`LanguageAvailability`）；問不到時用常見的 5 種。
/// 設定：`translate_source`（說的，跟錄音語言分開）、`translate_target`（翻成）、`translate_recent`（最近用過）。
@MainActor
enum TranslateLangs {
    static let sourceKey = "translate_source", recentKey = "translate_recent"

    struct Source: Identifiable, Hashable {
        let id: String        // zh-TW、en-US…
        let name: String
        let onDevice: Bool
    }

    /// 手機能辨識的語言（依名稱排序）。
    static func sources() -> [Source] {
        SFSpeechRecognizer.supportedLocales().map { l in
            let id = l.identifier.replacingOccurrences(of: "_", with: "-")
            return Source(id: id, name: name(id), onDevice: SFSpeechRecognizer(locale: l)?.supportsOnDeviceRecognition ?? false)
        }
        .sorted { $0.name.localizedCompare($1.name) == .orderedAscending }
    }

    /// 常見的翻成語言（iOS 17 以下、或問不到時）。
    nonisolated static let fallbackTargets = ["zh-Hant", "en", "ja", "ko", "vi", "th", "id", "fr", "de", "es"]

    /// Apple 翻譯支援的語言代碼（zh-Hant、en、ja…）。
    static func targets() async -> [String] {
        #if canImport(Translation)
        if #available(iOS 18.0, *) {
            let langs = await LanguageAvailability().supportedLanguages
            let ids = Set(langs.compactMap { l -> String? in
                guard let code = l.languageCode?.identifier else { return nil }
                if code == "zh" { return l.script?.identifier == "Hans" ? "zh-Hans" : "zh-Hant" }
                return code
            })
            if !ids.isEmpty { return ids.sorted { name($0).localizedCompare(name($1)) == .orderedAscending } }
        }
        #endif
        return fallbackTargets
    }

    /// 顯示名稱（照 App 介面語言）。
    nonisolated static func name(_ id: String) -> String {
        let ui = Locale(identifier: I18n.lang == "zh" ? "zh-Hant-TW" : I18n.lang)
        return ui.localizedString(forIdentifier: id) ?? id
    }

    /// 辨識代碼 → 翻譯框架的來源語言（中文、粵語都當繁體中文翻；zh-CN 當簡體）。
    nonisolated static func translationId(source id: String) -> String {
        let l = id.lowercased()
        if l.hasPrefix("zh-cn") || l.hasPrefix("zh-hans") { return "zh-Hans" }
        if l.hasPrefix("zh") || l.hasPrefix("yue") || l.hasPrefix("cmn") { return "zh-Hant" }
        return String(id.split(separator: "-").first ?? Substring(id))
    }

    /// 同一個語言嗎（來源辨識代碼 vs 翻成代碼）。
    nonisolated static func same(source: String, target: String) -> Bool {
        translationId(source: source).split(separator: "-").first == target.split(separator: "-").first
    }

    /// 錄音語言 → 辨識代碼。
    static func sourceId(_ l: SpeechLang) -> String {
        l == .zh ? "zh-TW" : l.locale.identifier.replacingOccurrences(of: "_", with: "-")
    }

    /// 說的語言：存過的 → 錄音語言（手機辨識得了的）→ 手機地區 → 台灣中文。
    static var source: String {
        get {
            if let s = UserDefaults.standard.string(forKey: sourceKey), !s.isEmpty { return s }
            let rec = LangSettings.shared.lang
            if LiveCaptions.supported(rec) { return sourceId(rec) }
            // 台語、客語、粵語手機辨識不了：在台灣多半也會說國語 → 台灣國語
            if [.nan, .hak, .yue].contains(rec) { return "zh-TW" }
            // 手機地區：只用辨識清單裡真的有的（不要湊出 zh-Hant-CN 這種）
            let cur = Locale.current.identifier.replacingOccurrences(of: "_", with: "-")
            let all = SFSpeechRecognizer.supportedLocales().map { $0.identifier.replacingOccurrences(of: "_", with: "-") }
            if all.contains(cur) { return cur }
            let lang = Locale.current.language.languageCode?.identifier ?? "zh"
            if lang == "zh" { return "zh-TW" }
            return all.first { $0.hasPrefix(lang + "-") } ?? "zh-TW"
        }
        set {
            UserDefaults.standard.set(newValue, forKey: sourceKey)
            var r = recent.filter { $0 != newValue }
            r.insert(newValue, at: 0)
            UserDefaults.standard.set(Array(r.prefix(6)), forKey: recentKey)
        }
    }
    static var recent: [String] { UserDefaults.standard.stringArray(forKey: recentKey) ?? [] }

    /// 翻成：存過的 → 介面語言；跟說的一樣就中↔英。
    static func target(for source: String) -> String {
        let saved = UserDefaults.standard.string(forKey: LiveCaptions.targetKey).flatMap { $0.isEmpty ? nil : $0 }
        let legacy = ["zh": "zh-Hant"]   // 舊版存的是 zh
        let ui = saved.map { legacy[$0] ?? $0 } ?? (I18n.lang == "zh" ? "zh-Hant" : I18n.lang)
        if !same(source: source, target: ui) { return ui }
        return ui.hasPrefix("zh") ? "en" : "zh-Hant"
    }

    /// 翻成的語言 → 辨識代碼（對調方向用）：最近用過 → 手機地區 → 常見口音。
    static func speechLocale(for target: String) -> String? {
        let code = String(target.split(separator: "-").first ?? "")
        let all = SFSpeechRecognizer.supportedLocales().map { $0.identifier.replacingOccurrences(of: "_", with: "-") }
        let match = all.filter { translationId(source: $0).split(separator: "-").first.map(String.init) == code }
        if let r = recent.first(where: { match.contains($0) }) { return r }
        let preferred = ["zh-TW", "en-US", "ja-JP", "ko-KR", "vi-VN", "th-TH", "id-ID", "fr-FR", "de-DE", "es-ES"]
        if let p = preferred.first(where: { match.contains($0) }) { return p }
        if let region = Locale.current.region?.identifier, let m = match.first(where: { $0.hasSuffix("-" + region) }) { return m }
        return match.first
    }
}

/// 翻譯 → 設定：這支手機已經下載、可以離線用的語言（選項 A）。
/// - 翻譯：Apple 翻譯，以「我看的語言」為準，列出每個語言跟它之間的狀態（已下載／可下載）。
/// - 說話辨識：手機上就能辨識（不用上網）的語言。
struct DownloadedLangsCard: View {
    @State private var installed: [String] = []
    @State private var downloadable: [String] = []
    @State private var onDevice: [TranslateLangs.Source] = []
    @State private var loading = true
    @State private var showAll = false

    var body: some View {
        let mine = TranslateLangs.translationId(source: TranslateLangs.source)
        GlassCard {
            Text("已下載的語言".tr).font(.titleSmall).foregroundStyle(Brand.text)
            if #unavailable(iOS 18.0) {
                Text("翻譯需要 iOS 18 以上；這支 iPhone 只顯示原文".tr).font(.bodySmall).foregroundStyle(Brand.textMuted).padding(.top, 4)
            } else if loading {
                ProgressView().padding(.top, 6)
            } else {
                Text("翻譯（跟 {0} 互翻，不用上網）".trf(TranslateLangs.name(mine))).font(.labelMedium).foregroundStyle(Brand.textMuted).padding(.top, 6)
                chips(installed, empty: "還沒有下載任何翻譯語言".tr, color: Brand.success)
                if !downloadable.isEmpty {
                    Button(showAll ? "收起".tr : "可以下載的還有 {0} 種".trf(downloadable.count)) { showAll.toggle() }
                        .font(.labelMedium).tint(Brand.cyan).padding(.top, 4)
                    if showAll {
                        chips(downloadable, empty: "", color: Brand.textMuted)
                        Text("第一次翻某個語言時系統會問要不要下載；也可以到 iPhone 設定 → App →「翻譯」→「下載的語言」管理。".tr)
                            .font(.bodySmall).foregroundStyle(Brand.textFaint).padding(.top, 2)
                    }
                }
            }
            Text("說話辨識（手機上就能辨識）".tr).font(.labelMedium).foregroundStyle(Brand.textMuted).padding(.top, 10)
            chips(onDevice.map(\.id), empty: "沒有".tr, color: Brand.success)
            Text("沒列在這裡的語言會用 Apple 線上辨識。要下載手機上的語音：iPhone 設定 → 一般 → 鍵盤 → 聽寫語言。".tr)
                .font(.bodySmall).foregroundStyle(Brand.textFaint).padding(.top, 2)
        }
        .task { await load(mine) }
    }

    @ViewBuilder private func chips(_ ids: [String], empty: String, color: Color) -> some View {
        if ids.isEmpty {
            if !empty.isEmpty { Text(empty).font(.bodySmall).foregroundStyle(Brand.textFaint) }
        } else {
            FlowText(items: ids.map { TranslateLangs.name($0) }, color: color)
        }
    }

    private func load(_ mine: String) async {
        onDevice = TranslateLangs.sources().filter(\.onDevice)
        guard #available(iOS 18.0, *) else { loading = false; return }
        let all = await TranslateLangs.targets().filter { !TranslateLangs.same(source: $0, target: mine) }
        let avail = LanguageAvailability()
        var ins: [String] = [], dl: [String] = []
        for id in all {
            let st = await avail.status(from: Locale.Language(identifier: id), to: Locale.Language(identifier: mine))
            switch st {
            case .installed: ins.append(id)
            case .supported: dl.append(id)
            default: break
            }
        }
        installed = ins; downloadable = dl; loading = false
    }
}

/// 一排排自動換行的小標籤。
private struct FlowText: View {
    let items: [String]
    let color: Color
    var body: some View {
        Text(items.joined(separator: "　·　")).font(.bodyMedium).foregroundStyle(color)
            .fixedSize(horizontal: false, vertical: true).padding(.top, 2)
    }
}
