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
    }
    @Published private(set) var items: [Item] = []
    @Published private(set) var sending = Set<String>()
    @Published private(set) var hidden = [String: Set<String>]()
    private let defaults = UserDefaults.standard

    private init() {
        if let data = defaults.data(forKey: "talkOutbox"), let saved = try? JSONDecoder().decode([Item].self, from: data) { items = saved }
        if let data = defaults.data(forKey: "talkHidden"), let saved = try? JSONDecoder().decode([String: Set<String>].self, from: data) { hidden = saved }
    }

    func enqueue(_ group: TalkGroups.Group, kind: String, content: String) {
        let value = Item(id: UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased(),
                         group: group.key, kind: kind, content: content, at: TalkGroups.nowMs)
        items.append(value)
        persist()
        retry(value, group: group)
    }

    func retry(_ item: Item, group: TalkGroups.Group) {
        guard let current = items.first(where: { $0.id == item.id }), !current.cancelled,
              current.seq == nil, sending.insert(item.id).inserted else { return }
        Task {
            defer { sending.remove(item.id) }
            guard let sequence = try? await TalkGroups.shared.store.sendQueued(g: group, kind: item.kind, content: item.content, client: item.id),
                  let index = items.firstIndex(where: { $0.id == item.id }) else { return }
            items[index].seq = sequence.int32Value
            persist()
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
