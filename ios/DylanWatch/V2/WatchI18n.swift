import Foundation

/// 手錶的介面多語言（照手機 `I18n`）：同一份 strings.json（`tools/i18n_ios.py --sync` 複製到 DylanWatch/i18n/），
/// 語言跟手錶系統（中文 → 繁中、韓文 → 한국어、其他 → English）。
enum WatchI18n {
    static let lang: String = {
        switch Locale.preferredLanguages.first.map({ Locale(identifier: $0).language.languageCode?.identifier ?? "" }) {
        case "zh": return "zh"
        case "ko": return "ko"
        default: return "en"
        }
    }()

    private static let table: [String: [String: String]] = {
        guard let url = Bundle.main.url(forResource: "strings", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: [String: String]] else { return [:] }
        return root
    }()

    static func tr(_ zh: String) -> String {
        guard lang != "zh", let row = table[zh] else { return zh }
        if lang == "ko", let ko = row["ko"], !ko.isEmpty { return ko }
        return row["en"].flatMap { $0.isEmpty ? nil : $0 } ?? zh
    }
}

extension String {
    var tr: String { WatchI18n.tr(self) }
    func trf(_ args: Any...) -> String {
        var r = WatchI18n.tr(self)
        for (i, a) in args.enumerated() { r = r.replacingOccurrences(of: "{\(i)}", with: "\(a)") }
        return r
    }
}
