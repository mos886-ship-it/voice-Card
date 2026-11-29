import Foundation

/// 遠距對話的回音比對（照 Android `TalkEcho.kt`）：雙方同時說話時麥克風一直開著，喇叭播出來的對方原聲／翻譯可能被自己的辨識器聽到。
/// 回音消除（.voiceChat）會消掉大部分；漏網的用文字比對：我這邊辨識出來的句子跟最近 20 秒播出來的很像，就當回音丟掉。
enum TalkEcho {
    private static let lock = NSLock()
    nonisolated(unsafe) private static var heard: [(Date, String)] = []

    /// 記住要播出來的對方原文、翻譯。
    static func remember(_ text: String?) {
        let t = (text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return }
        lock.lock(); defer { lock.unlock() }
        let now = Date()
        heard.append((now, t))
        heard.removeAll { now.timeIntervalSince($0.0) > 20 }
        if heard.count > 40 { heard.removeFirst(heard.count - 40) }
    }

    /// 我這句跟最近播出來的哪句很像（字的兩兩組合重疊 ≥ 60%）→ 回音。太短的（< 4 個字）不判斷，免得「好」「OK」被吃掉。
    static func isEcho(_ mine: String, now: Date = Date()) -> Bool {
        let a = key(mine)
        guard a.count >= 4 else { return false }
        lock.lock(); let list = heard; lock.unlock()
        return list.contains { now.timeIntervalSince($0.0) < 20 && similarity(a, key($0.1)) >= 0.6 }
    }

    static func clear() { lock.lock(); heard = []; lock.unlock() }

    static func key(_ s: String) -> [Character] { s.lowercased().filter { $0.isLetter || $0.isNumber }.map { $0 } }

    /// 字的兩兩組合（bigram）的 Dice 係數，用短的那句當分母（我這句可能只辨識到對方那句的一部分）。
    static func similarity(_ a: [Character], _ b: [Character]) -> Double {
        if a.count < 2 || b.count < 2 { return a == b ? 1 : 0 }
        func grams(_ s: [Character]) -> [String: Int] {
            var d: [String: Int] = [:]
            for i in 0..<(s.count - 1) { d[String(s[i...i + 1]), default: 0] += 1 }
            return d
        }
        let x = grams(a), y = grams(b)
        let common = x.reduce(0) { $0 + min($1.value, y[$1.key] ?? 0) }
        return Double(common) / Double(min(a.count - 1, b.count - 1))
    }
}
