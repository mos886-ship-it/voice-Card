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
        if HostTaigi.isHostLang(id) { return "台語（經大D的主機）".tr }
        let ui = Locale(identifier: I18n.lang == "zh" ? "zh-Hant-TW" : I18n.lang)
        return ui.localizedString(forIdentifier: id) ?? id
    }

    /// 辨識代碼 → 翻譯框架的來源語言（中文、粵語都當繁體中文翻；zh-CN 當簡體）。
    nonisolated static func translationId(source id: String) -> String {
        let l = id.lowercased()
        if HostTaigi.isHostLang(l) { return "zh-Hant" }   // 台語經主機辨識成中文字，照中文翻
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

/// Apple 翻譯的語言模型狀態（照 Android `TranslateModels`）：跟「我說的語言」互翻，哪些已下載、哪些可以下載；按「下載」叫系統下載。
@MainActor
final class AppleTranslateModels: ObservableObject {
    static let shared = AppleTranslateModels()
    /// nil = 還在問
    @Published private(set) var installed: Set<String>?
    @Published private(set) var downloadable: [String] = []
    @Published private(set) var busy: Set<String> = []
    @Published private(set) var pending: String?
    @Published var error: String?

    var mine: String { TranslateLangs.translationId(source: TranslateLangs.source) }

    func reload() async {
        #if canImport(Translation)
        guard #available(iOS 18.0, *) else { installed = []; return }
        let m = mine
        let all = await TranslateLangs.targets().filter { !TranslateLangs.same(source: $0, target: m) }
        let avail = LanguageAvailability()
        var ins = Set<String>(), dl: [String] = []
        for id in all {
            switch await avail.status(from: Locale.Language(identifier: id), to: Locale.Language(identifier: m)) {
            case .installed: ins.insert(id)
            case .supported: dl.append(id)
            default: break
            }
        }
        installed = ins; downloadable = dl
        #else
        installed = []
        #endif
    }

    /// 下載（系統會跳出確認視窗）；一次一個。
    func download(_ id: String) {
        guard pending == nil, installed?.contains(id) != true else { return }
        error = nil; busy.insert(id); pending = id
    }

    func finished(_ id: String, _ err: Error?) {
        busy.remove(id); pending = nil
        if let err { error = err.localizedDescription }
        Task { await reload() }
    }
}

#if canImport(Translation)
/// 真的叫系統下載：translationTask 拿到 session → prepareTranslation()。
@available(iOS 18.0, *)
private struct PrepareTranslationHost: View {
    @ObservedObject var models: AppleTranslateModels
    @State private var config: TranslationSession.Configuration?
    var body: some View {
        Color.clear.frame(width: 0, height: 0)
            .onChange(of: models.pending) { _, id in
                guard let id else { return }
                let src = Locale.Language(identifier: id), dst = Locale.Language(identifier: models.mine)
                // 同一組語言再下載一次（例如上次取消）：invalidate 才會重跑
                if config?.source == src && config?.target == dst { config?.invalidate() }
                else { config = TranslationSession.Configuration(source: src, target: dst) }
            }
            .translationTask(config) { session in
                guard let id = models.pending else { return }
                do { try await session.prepareTranslation(); models.finished(id, nil) }
                catch { models.finished(id, error) }
            }
    }
}
#endif

/// 翻譯 → 設定 →「已下載可用的語言」（照 Android `DownloadedLangsCard`）：
/// 每個語言一列，標出能不能離線翻譯（跟我說的語言互翻）、手機有沒有這個語言的離線語音辨識。兩個都有 = 沒網路也能用。
struct DownloadedLangsCard: View {
    @ObservedObject private var models = AppleTranslateModels.shared
    @State private var speech: Set<String> = []

    var body: some View {
        let mine = models.mine
        GlassCard {
            if #unavailable(iOS 18.0) {
                Text("翻譯需要 iOS 18 以上；這支 iPhone 只顯示原文".tr).font(.bodySmall).foregroundStyle(Brand.textMuted)
            } else if let have = models.installed {
                let myModel = !have.isEmpty
                let langs = (have.union(speech).union([mine])).sorted { TranslateLangs.name($0).localizedCompare(TranslateLangs.name($1)) == .orderedAscending }
                Text("沒網路時：翻譯要「我的語言」和「對方的語言」兩個模型都在；說話要有本地語音辨識。".tr)
                    .font(.bodySmall).foregroundStyle(Brand.textMuted).padding(.bottom, 8)
                ForEach(langs, id: \.self) { code in
                    HStack(spacing: 6) {
                        VStack(alignment: .leading, spacing: 1) {
                            Text(TranslateLangs.name(code)).font(.bodyMedium).foregroundStyle(Brand.text)
                            if code == mine { Text("我說的語言".tr).font(.labelSmall).foregroundStyle(Brand.cyan) }
                        }
                        Spacer(minLength: 4)
                        LangBadge(label: code == mine ? "翻譯模型".tr : "本地翻譯".tr, ok: code == mine ? myModel : (myModel && have.contains(code)))
                        LangBadge(label: "本地辨識".tr, ok: speech.contains(code))
                    }
                    .padding(.vertical, 5)
                }
                if !myModel {
                    Text("你說的語言（{0}）的翻譯模型還沒下載，下面「本地翻譯模型」可以下載。".trf(TranslateLangs.name(mine)))
                        .font(.labelSmall).foregroundStyle(Brand.warning).padding(.top, 6)
                }
            } else {
                Text("…").foregroundStyle(Brand.textFaint)
            }
        }
        .task {
            speech = Set(TranslateLangs.sources().filter(\.onDevice).map { TranslateLangs.translationId(source: $0.id) })
            if models.installed == nil { await models.reload() }
        }
    }
}

/// 翻譯 → 設定 →「離線翻譯模型」（照 Android `OfflineModelsCard`）：目前用到的語言和已下載的，每列「已下載」或「下載」；再加「下載其他語言…」。
/// iOS 由系統管理（刪除在 iPhone 設定；沒有「只用 Wi-Fi」的開關）。
struct OfflineModelsCard: View {
    @ObservedObject private var models = AppleTranslateModels.shared
    @State private var adding = false

    var body: some View {
        let target = TranslateLangs.translationId(source: TranslateLangs.target(for: TranslateLangs.source))
        let needed = TranslateLangs.same(source: target, target: models.mine) ? [] : [target]
        let have = models.installed ?? []
        let shown = (needed + have.subtracting(needed).sorted { TranslateLangs.name($0).localizedCompare(TranslateLangs.name($1)) == .orderedAscending })
        GlassCard {
            if #unavailable(iOS 18.0) {
                Text("翻譯需要 iOS 18 以上；這支 iPhone 只顯示原文".tr).font(.bodySmall).foregroundStyle(Brand.textMuted)
            } else {
                Text("翻譯在手機上做（Apple 翻譯），每個語言第一次用要下載。出門前先下載，沒網路也能翻。".tr)
                    .font(.bodySmall).foregroundStyle(Brand.textMuted).padding(.bottom, 8)
                ForEach(shown, id: \.self) { code in
                    HStack {
                        VStack(alignment: .leading, spacing: 1) {
                            Text(TranslateLangs.name(code)).font(.bodyMedium).foregroundStyle(Brand.text)
                            if needed.contains(code) { Text("目前使用".tr).font(.labelSmall).foregroundStyle(Brand.cyan) }
                        }
                        Spacer()
                        if models.installed == nil { Text("…").foregroundStyle(Brand.textFaint) }
                        else if models.busy.contains(code) { Text("處理中…".tr).font(.labelLarge).foregroundStyle(Brand.textFaint) }
                        else if have.contains(code) { Text("已下載".tr).font(.labelLarge).foregroundStyle(Brand.success) }
                        else { Button("下載".tr) { models.download(code) }.font(.labelLarge).tint(Brand.cyan).disabled(models.pending != nil) }
                    }
                    .padding(.vertical, 4)
                }
                if let e = models.error {
                    Text("失敗：{0}".trf(e)).font(.labelSmall).foregroundStyle(Brand.warning)
                }
                GhostButton(text: "下載其他語言…".tr, tint: Brand.cyan) { adding = true }
                    .frame(maxWidth: .infinity).padding(.top, 6)
                Text("要刪除已下載的語言：iPhone 設定 → App →「翻譯」→「下載的語言」。".tr)
                    .font(.bodySmall).foregroundStyle(Brand.textFaint).padding(.top, 8)
                #if canImport(Translation)
                if #available(iOS 18.0, *) { PrepareTranslationHost(models: models) }
                #endif
            }
        }
        .task { if models.installed == nil { await models.reload() } }
        .sheet(isPresented: $adding) {
            NavigationStack {
                List(models.downloadable, id: \.self) { code in
                    Button { adding = false; models.download(code) } label: {
                        HStack { Text(TranslateLangs.name(code)).foregroundStyle(Brand.text); Spacer(); Text("下載".tr).foregroundStyle(Brand.cyan) }
                    }
                }
                .navigationTitle("下載其他語言…".tr).navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消".tr) { adding = false } } }
            }
        }
    }
}

/// 「✓ 本地翻譯」「– 本地辨識」這種小標籤（照 Android `LangBadge`）。
private struct LangBadge: View {
    let label: String
    let ok: Bool
    var body: some View {
        let c = ok ? Brand.success : Brand.textFaint
        Text((ok ? "✓ " : "– ") + label).font(.labelSmall).foregroundStyle(c).lineLimit(1)
            .padding(.horizontal, 8).padding(.vertical, 3)
            .overlay(Capsule().stroke(c.opacity(0.5), lineWidth: 1))
    }
}
