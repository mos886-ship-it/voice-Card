import TalkCore
import SwiftUI

@MainActor
final class ChatOutbox: ObservableObject {
    static let shared = ChatOutbox()
    struct Item: Codable, Identifiable {
        let id: String
        let group: String
        let kind: String
        let content: String
        let at: Int64
        var seq: Int32?
        var cancelled = false
        /// 回覆哪一則（seq）、語音訊息的秒數（聊天加強）。
        var re: Int32? = nil
        var dur: Int32? = nil
    }
    @Published private(set) var items: [Item] = []
    @Published private(set) var sending = Set<String>()
    @Published private(set) var hidden = [String: Set<String>]()
    /// 連不上時自動重試：3、6、12、24 秒（照 Android ChatMessageOutbox；主機拒絕的不重試）。
    private var attempts = [String: Int]()
    private static let backoff: [UInt64] = [3, 6, 12, 24]
    private let defaults = UserDefaults.standard

    private init() {
        if let data = defaults.data(forKey: "talkOutbox"), let saved = try? JSONDecoder().decode([Item].self, from: data) { items = saved }
        if let data = defaults.data(forKey: "talkHidden"), let saved = try? JSONDecoder().decode([String: Set<String>].self, from: data) { hidden = saved }
    }

    func enqueue(_ group: TalkGroups.Group, kind: String, content: String, re: Int32? = nil, dur: Int32? = nil) {
        let value = Item(id: UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased(),
                         group: group.key, kind: kind, content: content, at: TalkGroups.nowMs, re: re, dur: dur)
        items.append(value)
        persist()
        retry(value, group: group)
    }

    func retry(_ item: Item, group: TalkGroups.Group) {
        guard let current = items.first(where: { $0.id == item.id }), !current.cancelled,
              current.seq == nil, sending.insert(item.id).inserted else { return }
        Task {
            defer { sending.remove(item.id) }
            do {
                let sequence = try await TalkGroups.shared.store.sendQueued(
                    g: group, kind: current.kind, content: current.content, client: current.id,
                    re: current.re.map { KotlinInt(int: $0) }, dur: current.dur.map { KotlinInt(int: $0) })
                attempts[item.id] = nil
                guard let index = items.firstIndex(where: { $0.id == item.id }) else { return }
                items[index].seq = sequence.int32Value
                persist()
            } catch {
                // 連不上（不是主機拒絕）：同一個 client ID 稍後自動再送，主機會去重
                guard (error as NSError).kotlinException is ChatTransportError else { return }
                let n = attempts[item.id, default: 0]
                guard n < Self.backoff.count else { return }
                attempts[item.id] = n + 1
                let wait = Self.backoff[n]
                Task { @MainActor in
                    try? await Task.sleep(nanoseconds: wait * 1_000_000_000)
                    self.retry(item, group: group)
                }
            }
        }
    }

    func cancel(_ item: Item) {
        guard !sending.contains(item.id), let index = items.firstIndex(where: { $0.id == item.id && $0.seq == nil }) else { return }
        items[index].cancelled = true
        persist()
    }

    func hide(_ id: String, group: String) {
        hidden[group, default: []].insert(id)
        defaults.set(try? JSONEncoder().encode(hidden), forKey: "talkHidden")
    }

    func compact(_ messages: [TalkGroups.Msg], group: String) {
        let clients = Set(messages.compactMap(\.client))
        let sequences = Set(messages.map(\.seq))
        let count = items.count
        items.removeAll { $0.group == group && (clients.contains($0.id) || $0.seq.map(sequences.contains) == true) }
        if count != items.count { persist() }
    }

    private func persist() { defaults.set(try? JSONEncoder().encode(items), forKey: "talkOutbox") }
}
