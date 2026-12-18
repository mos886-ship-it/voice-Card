import Foundation

/// 回應手錶的「記錄」頁（照 Android `WatchNotifier.sendList`／`sendDetail`）：清單可搜尋、依類別、依月份、分頁；明細是整份報告。
@MainActor
enum WatchRecords {
    /// 查詢 JSON {q, kind, month, offset, limit, key} → 清單 JSON {key, total, offset, months:[{ym,count}], items:[…]}，新的在前。
    static func list(_ request: String) -> String {
        let r = (try? JSONSerialization.jsonObject(with: Data(request.utf8))) as? [String: Any] ?? [:]
        let terms = ((r["q"] as? String) ?? "").lowercased().split(whereSeparator: \.isWhitespace).map(String.init)
        let kind = (r["kind"] as? String) ?? "all"
        let month = (r["month"] as? String) ?? ""
        let offset = max(0, (r["offset"] as? Int) ?? 0)
        let limit = min(60, max(1, (r["limit"] as? Int) ?? 30))
        let store = MeetingStore.shared
        var list = store.meetings.sorted { $0.createdAt > $1.createdAt }
        if kind == "food" { list = list.filter(\.isFood) } else if kind == "rec" { list = list.filter { !$0.isFood } }
        if !terms.isEmpty {
            list = list.filter { m in
                let doc = [m.title, Fmt.stamp(m.createdAt, "yyyy/MM/dd"), m.summary ?? "", store.report(m.id) ?? "",
                           (m.speakerNames ?? [:]).values.joined(separator: " ")].joined(separator: "\n").lowercased()
                return terms.allSatisfy { doc.contains($0) }
            }
        }
        let ym: (Meeting) -> String = { Fmt.stamp($0.createdAt, "yyyy-MM") }
        let months = Dictionary(grouping: list, by: ym).mapValues(\.count)
        if !month.isEmpty { list = list.filter { ym($0) == month } }
        let items: [[String: Any]] = list.dropFirst(offset).prefix(limit).map { m in
            ["id": m.id, "title": m.title, "recordedAt": Int64(m.createdAt.timeIntervalSince1970 * 1000), "durationSec": m.durationSec,
             "kind": m.isFood ? "food" : m.source == "phone" ? "phone" : m.source == "import" ? "import" : "watch",
             "lang": m.speechLang == .zh ? "" : m.langLabel, "status": status(m)]
        }
        let json: [String: Any] = ["key": (r["key"] as? String) ?? "", "total": list.count, "offset": offset,
                                   "months": months.sorted { $0.key > $1.key }.map { ["ym": $0.key, "count": $0.value] }, "items": items]
        return encode(json)
    }

    /// 一筆錄音的完整報告（說話者換成改過的名字）；太長截斷，找不到回 status = 找不到。
    static func detail(_ id: String) -> String {
        let store = MeetingStore.shared
        let m = store.meetings.first { $0.id == id }
        var md = store.report(id).map { Speakers.apply($0, m?.speakerNames ?? [:]) } ?? ""
        if md.utf8.count > 80_000 { md = String(md.prefix(25_000)) + "\n\n" + "（內容較長，完整內容請在手機查看）".tr }
        let json: [String: Any] = [
            "id": id, "title": m?.title ?? "", "status": m.map(status) ?? "找不到", "markdown": md,
            "durationSec": m?.durationSec ?? 0, "createdAt": m.map { Int64($0.createdAt.timeIntervalSince1970 * 1000) } ?? 0,
            "lang": m?.langLabel ?? "", "ai": m?.status == .done ? (m?.aiModel ?? "") : "", "note": m?.engineNote ?? ""]
        return encode(json)
    }

    private static func status(_ m: Meeting) -> String {
        switch m.status {
        case .done: "DONE"
        case .failed: "失敗".tr
        case .recording: "錄音中".tr
        default: "整理中".tr
        }
    }

    private static func encode(_ json: [String: Any]) -> String {
        (try? JSONSerialization.data(withJSONObject: json)).map { String(decoding: $0, as: UTF8.self) } ?? "{}"
    }

    /// 手錶改了辨識語言：存成手機的設定。
    static func setLang(_ text: String) {
        let (lang, dialect) = DylanProtocol.decodeLang(text)
        if let d = dialect.flatMap(HakkaDialect.init(rawValue:)) { LangSettings.shared.dialect = d }
        if let l = SpeechLang(rawValue: lang) { LangSettings.shared.lang = l }
    }

    static var langPayload: String { DylanProtocol.encodeLang(SpeechLang.current.rawValue, HakkaDialect.current.rawValue) }

    /// 手錶要手機開始／停止錄音；回開始時間（毫秒），"0"＝沒在錄。
    static func phoneRec(_ cmd: String) -> String {
        let rec = PhoneRecorder.shared
        if cmd == "start" { rec.start() } else if cmd == "stop" { rec.stop() }
        return rec.since.map { String(Int64($0.timeIntervalSince1970 * 1000)) } ?? "0"
    }
}
