import SwiftUI
import WatchConnectivity

/// 手錶「記錄」頁、記錄內容、辨識語言、手機錄音的狀態（照 Android wear `WatchState` 的那幾塊）。
/// 都跟手機要（sendMessage＋回覆）；手機推來的語言、手機錄音狀態由 WatchLink 轉進來。
@MainActor
final class WatchRecords: ObservableObject {
    static let shared = WatchRecords()

    struct Entry: Identifiable { let id, title, kind, lang, status: String; let recordedAt: Date; let durationSec: Double }
    struct ListResult { let key: String; let total: Int; let months: [(String, Int)]; let items: [Entry] }
    struct Detail {
        let id, title, status, markdown, lang, ai, note: String
        let durationSec: Double
        let createdAt: Date?
    }
    struct Query: Equatable {
        var q = "", kind = "all", month = ""
        var filtered: Bool { !q.isEmpty || !month.isEmpty }
    }

    @Published var query = Query()
    @Published private(set) var result: ListResult?
    @Published private(set) var loading = false
    @Published var monthMode = false
    @Published private(set) var details: [String: Detail] = [:]
    /// 辨識語言（跟手機同一個設定）：lang＋客語腔調。
    @Published private(set) var lang: (String, String?) = DylanProtocol.decodeLang(UserDefaults.standard.string(forKey: "watchLang") ?? "zh")
    /// 手機正在錄音：開始時間。
    @Published private(set) var phoneRec: Date?
    @Published private(set) var phoneError: String?

    static let langs: [(String, String)] = [("zh", "國語"), ("nan", "國台語"), ("hak", "客語"), ("en", "英語"), ("ja", "日語"),
                                            ("ko", "韓語"), ("yue", "粵語"), ("vi", "越南語"), ("th", "泰語"), ("id", "印尼語")]
    static let dialects: [(String, String)] = [("sixian", "四縣"), ("hailu", "海陸"), ("dapu", "大埔"), ("raoping", "饒平"),
                                               ("zhaoan", "詔安"), ("nansixian", "南四縣")]

    var langLabel: String {
        let name = (Self.langs.first { $0.0 == lang.0 }?.1 ?? "國語").tr
        guard lang.0 == "hak" else { return name }
        return name + "・" + (Self.dialects.first { $0.0 == (lang.1 ?? "sixian") }?.1 ?? "四縣").tr
    }

    /// 跟手機要東西；連不到手機回 nil。
    private func ask(_ path: String, _ text: String) async -> String? {
        let s = WCSession.default
        guard s.activationState == .activated, s.isReachable else { return nil }
        return await withCheckedContinuation { cont in
            s.sendMessage([DylanProtocol.keyPath: path, DylanProtocol.keyText: text], replyHandler: { reply in
                cont.resume(returning: reply[DylanProtocol.keyText] as? String)
            }, errorHandler: { e in NSLog("[WatchRecords] %@ failed: %@", path, e.localizedDescription); cont.resume(returning: nil) })
        }
    }

    // MARK: 清單

    /// 照目前條件重新查（more＝接著載下一頁）。
    func load(more: Bool = false) async {
        let q = query
        let offset = more ? (result?.items.count ?? 0) : 0
        let key = UUID().uuidString
        let req: [String: Any] = ["q": q.q, "kind": q.kind, "month": q.month, "offset": offset, "limit": 30, "key": key]
        guard let data = try? JSONSerialization.data(withJSONObject: req) else { return }
        loading = true
        defer { loading = false }
        guard let raw = await ask(DylanProtocol.pathListReq, String(decoding: data, as: UTF8.self)), query == q,
              let json = (try? JSONSerialization.jsonObject(with: Data(raw.utf8))) as? [String: Any] else { return }
        let items = ((json["items"] as? [[String: Any]]) ?? []).map { i in
            Entry(id: i["id"] as? String ?? "", title: i["title"] as? String ?? "", kind: i["kind"] as? String ?? "watch",
                  lang: i["lang"] as? String ?? "", status: i["status"] as? String ?? "",
                  recordedAt: Date(timeIntervalSince1970: ((i["recordedAt"] as? NSNumber)?.doubleValue ?? 0) / 1000),
                  durationSec: (i["durationSec"] as? NSNumber)?.doubleValue ?? 0)
        }
        let months = ((json["months"] as? [[String: Any]]) ?? []).compactMap { m in
            (m["ym"] as? String).map { ($0, (m["count"] as? Int) ?? 0) }
        }
        result = ListResult(key: key, total: (json["total"] as? Int) ?? items.count, months: months,
                            items: (more ? (result?.items ?? []) : []) + items)
    }

    /// 手機連上了：清單還沒拿到就再要一次，順便問手機有沒有在錄。
    func phoneReachable() async {
        if result == nil && !loading { await load() }
        if let t = await ask(DylanProtocol.pathPhoneRecCmd, "query") { received(phoneRec: t) }
    }

    // MARK: 明細

    /// 跟手機要完整報告；回 false＝找不到手機（先顯示存下來的）。
    func loadDetail(_ id: String) async -> Bool {
        guard let raw = await ask(DylanProtocol.pathDetailReq, id),
              let d = (try? JSONSerialization.jsonObject(with: Data(raw.utf8))) as? [String: Any] else { return false }
        let created = ((d["createdAt"] as? NSNumber)?.doubleValue ?? 0) / 1000
        details[id] = Detail(id: id, title: d["title"] as? String ?? "", status: d["status"] as? String ?? "",
                             markdown: d["markdown"] as? String ?? "", lang: d["lang"] as? String ?? "",
                             ai: d["ai"] as? String ?? "", note: d["note"] as? String ?? "",
                             durationSec: (d["durationSec"] as? NSNumber)?.doubleValue ?? 0,
                             createdAt: created > 0 ? Date(timeIntervalSince1970: created) : nil)
        return true
    }

    // MARK: 語言

    /// 選了語言：存起來、告訴手機（連不到就排隊）。
    func pick(_ code: String, _ dialect: String?) {
        let text = DylanProtocol.encodeLang(code, dialect)
        received(lang: text)
        let s = WCSession.default
        guard s.activationState == .activated else { return }
        let info: [String: Any] = [DylanProtocol.keyPath: DylanProtocol.pathLangSet, DylanProtocol.keyText: text]
        if s.isReachable { s.sendMessage(info, replyHandler: nil) { _ in s.transferUserInfo(info) } } else { s.transferUserInfo(info) }
    }

    func received(lang text: String) {
        UserDefaults.standard.set(text, forKey: "watchLang")
        lang = DylanProtocol.decodeLang(text)
    }

    // MARK: 手機錄音

    func clearError() { phoneError = nil }

    func received(phoneRec text: String) {
        let ms = Double(text) ?? 0
        phoneRec = ms > 0 ? Date(timeIntervalSince1970: ms / 1000) : nil
    }

    /// start／stop／query。開始要等手機開麥克風，稍後再問一次。
    func phone(_ cmd: String) async {
        phoneError = nil
        guard let t = await ask(DylanProtocol.pathPhoneRecCmd, cmd) else { phoneError = "找不到手機".tr; return }
        received(phoneRec: t)
        if cmd == "start" && phoneRec == nil {
            try? await Task.sleep(for: .seconds(1.5))
            if let t2 = await ask(DylanProtocol.pathPhoneRecCmd, "query") { received(phoneRec: t2) }
            if phoneRec == nil { phoneError = "手機沒開始錄音，請在手機上確認".tr }
        }
    }
}

// MARK: - 文字工具（照 Android wear MainActivity 的 monthLabel／dayLabel／stamp／durationText／reportBlocks）

func wMonthLabel(_ ym: String) -> String {
    let p = ym.split(separator: "-").map(String.init)
    guard p.count == 2 else { return ym }
    return "{0}年{1}月".trf(String(p[0].suffix(2)), String(Int(p[1]) ?? 0))
}

private func wFormat(_ d: Date, _ pattern: String) -> String {
    let f = DateFormatter(); f.locale = Locale(identifier: "zh_TW"); f.dateFormat = pattern; return f.string(from: d)
}

func wDayLabel(_ d: Date) -> String {
    let cal = Calendar.current
    if cal.isDateInToday(d) { return "今天 ".tr + wFormat(d, "yy/M/d") }
    if cal.isDateInYesterday(d) { return "昨天 ".tr + wFormat(d, "yy/M/d") }
    let week = ["日", "一", "二", "三", "四", "五", "六"][cal.component(.weekday, from: d) - 1]
    return wFormat(d, "yy/M/d") + " " + ("週" + week).tr
}

func wStamp(_ d: Date, seconds: Bool = false) -> String { wFormat(d, "yy/M/d " + (seconds ? "HH:mm:ss" : "HH:mm")) }
func wClock(_ d: Date, seconds: Bool = false) -> String { wFormat(d, seconds ? "HH:mm:ss" : "HH:mm") }

func wDuration(_ sec: Double) -> String {
    let s = Int(sec)
    guard s > 0 else { return "" }
    return s >= 3600 ? String(format: " · %d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String(format: " · %d:%02d", s / 60, s % 60)
}

enum ReportBlock: Hashable { case header(String), para(String), bullet(String), row(String, [String]) }

private let emptyCells: Set<String> = ["", "-", "—", "無", "N/A", "（無）"]

func wReportBlocks(_ markdown: String) -> [ReportBlock] {
    func clean(_ s: String) -> String { s.replacingOccurrences(of: "**", with: "").replacingOccurrences(of: "`", with: "").trimmingCharacters(in: .whitespaces) }
    var out: [ReportBlock] = [], body: [ReportBlock] = [], section: String?, header: [String]?
    func flush() {
        if let section, !body.isEmpty { out.append(.header(section)); out += body } else if section == nil { out += body }
        body = []; header = nil
    }
    let numbered = try! NSRegularExpression(pattern: "^\\d+[.、)]\\s*")
    for raw in markdown.components(separatedBy: "\n") {
        let line = raw.trimmingCharacters(in: .whitespaces)
        if line.hasPrefix("# ") || line.isEmpty { continue }
        if line.hasPrefix("#") { flush(); section = clean(String(line.drop { $0 == "#" })); continue }
        if line.hasPrefix("|") {
            let cells = line.trimmingCharacters(in: CharacterSet(charactersIn: "|")).components(separatedBy: "|").map(clean)
            if cells.allSatisfy({ $0.allSatisfy { "-: ".contains($0) } }) { continue }
            guard let h = header else { header = cells; continue }
            guard let first = cells.first, !emptyCells.contains(first) else { continue }
            let rest = cells.dropFirst().enumerated().compactMap { i, v -> String? in
                emptyCells.contains(v) ? nil : (i + 1 < h.count ? "{0}：".trf(h[i + 1]) : "") + v
            }
            body.append(.row(first, rest)); continue
        }
        if line.hasPrefix("- ") || line.hasPrefix("* ") || line.hasPrefix("• ") {
            let t = clean(String(line.dropFirst(2))); if !emptyCells.contains(t) { body.append(.bullet(t)) }; continue
        }
        let ns = line as NSString
        if let m = numbered.firstMatch(in: line, range: NSRange(location: 0, length: ns.length)) {
            let t = clean(ns.substring(from: m.range.length)); if !emptyCells.contains(t) { body.append(.bullet(t)) }; continue
        }
        let t = clean(line); if !emptyCells.contains(t) { body.append(.para(t)) }
    }
    flush()
    return out
}
