import Foundation
import TalkCore
import WatchConnectivity
import WatchKit

/// 手錶版大D（手錶端，照 Android `WatchV2`）：手機推來的摘要（talkcore V2Watch 格式）存著，離線也看得到上一份；
/// 錶上按了投票、出席、報平安：先標「已送出」，送到手機，手機套用後推回新的摘要就清掉標記。
@MainActor
final class WatchV2: ObservableObject {
    static let shared = WatchV2()
    private let key = "wristai_watch_v2.digest"
    private let dismissKey = "wristai_watch_v2.dismissed"

    @Published private(set) var digest: WatchDigest?
    /// 按過、等手機回的項目 id。
    @Published private(set) var sent: Set<String> = []
    /// 錶上按「知道了」的提醒（只收在手錶，不回手機）。
    @Published private(set) var dismissed: Set<String> = []
    /// 送不出去（找不到手機）時的訊息。
    @Published var error: String?

    private init() {
        dismissed = Set(UserDefaults.standard.stringArray(forKey: dismissKey) ?? [])
        if let raw = UserDefaults.standard.string(forKey: key) { digest = try? V2Watch.shared.decodeDigestChecked(raw: raw) }
    }

    func dismiss(_ id: String) {
        dismissed.insert(id)
        UserDefaults.standard.set(Array(dismissed), forKey: dismissKey)
    }

    /// 手機推來新摘要：存起來，「已送出」標記清掉。
    func save(_ raw: String) {
        guard let d = try? V2Watch.shared.decodeDigestChecked(raw: raw) else { return }
        digest = d
        sent = []
        error = nil
        UserDefaults.standard.set(raw, forKey: key)
    }

    /// 送一個動作給手機。身分跟著摘要（手機換了模擬身分，手機會拒絕並推新的摘要）。
    func act(_ itemId: String, _ action: WatchAction) {
        guard let actor = digest?.actor else { return }
        sent.insert(itemId)
        error = nil
        let payload = V2Watch.shared.encode(r: WatchRequest(actor: actor, action: action))
        if !Self.send(V2Watch.shared.PATH_ACTION, payload) { sent.remove(itemId); error = "找不到手機" }
    }

    /// 打開手錶 App 時跟手機要最新摘要。
    func ask() { _ = Self.send(V2Watch.shared.PATH_ASK, "") }

    /// 手機剛偵測到手錶版裝好：輕震一下打招呼。
    func hello() { WKInterfaceDevice.current().play(.notification) }

    /// 連得到用 sendMessage（即時），否則 transferUserInfo（排隊，手機下次醒來收到）。
    private static func send(_ path: String, _ text: String) -> Bool {
        let s = WCSession.default
        guard s.activationState == .activated else { return false }
        let info: [String: Any] = [DylanProtocol.keyPath: path, DylanProtocol.keyText: text]
        if s.isReachable { s.sendMessage(info, replyHandler: nil) { _ in s.transferUserInfo(info) } }
        else { s.transferUserInfo(info) }
        return true
    }
}
