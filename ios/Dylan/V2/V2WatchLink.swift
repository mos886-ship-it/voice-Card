import Foundation
import TalkCore
import WatchConnectivity

/// 手錶版大D（手機端，照 Android `V2WatchLink`）：工作區一變就把摘要推給手錶；收到手錶的動作（投票、出席、報平安、語音記錄）
/// 套到同一個模擬工作區，存檔後再推一次。規則都在 talkcore（V2Watch.kt），這裡只做存取與傳送。
/// UserDefaults「v2-watch.storage」＝摘要來自哪個模擬工作區（動作套回這裡），「v2-watch.last」＝上次推的內容（同樣的不重送），
/// 「v2-watch.pending」＝待處理數（「我的裝置」卡顯示）。
enum V2WatchLink {
    private static let p = "v2-watch."
    /// 手錶的動作改了工作區：畫面上的 V2Model 重讀。
    static let changed = Notification.Name("v2-workspace-changed")

    static func digest(_ state: V2Workspace, actor: Int32, now: Date) -> WatchDigest {
        let ms = Int64(now.timeIntervalSince1970 * 1000)
        let day = Int64(floor((now.timeIntervalSince1970 + Double(TimeZone.current.secondsFromGMT(for: now))) / 86400))
        let name = Int(actor) < v2People.count ? v2People[Int(actor)] : "#\(actor)"
        return state.watchDigest(actor: actor, name: name, now: ms, cardText: v2CardText, today: KotlinLong(value: day),
                                 names: { id in let i = Int(id.int32Value); return i < v2People.count ? v2People[i] : "#\(i)" },
                                 big: false)
    }

    static var pending: Int { UserDefaults.standard.integer(forKey: p + "pending") }

    /// 摘要有變才推（時間不算變化）。回傳這次有沒有推。
    @discardableResult
    static func push(storage: String, state: V2Workspace, actor: Int32, now: Date = Date(), force: Bool = false) -> Bool {
        let d = digest(state, actor: actor, now: now)
        let raw = V2Watch.shared.encode(d: d)
        let key = storage + "|" + V2Watch.shared.encode(d: d.doCopy(actor: d.actor, name: d.name, revision: d.revision, at: 0, items: d.items,
                                                                     next: d.next, focus: d.focus, big: d.big, family: d.family))
        let u = UserDefaults.standard
        if !force && u.string(forKey: p + "last") == key { return false }
        u.set(key, forKey: p + "last"); u.set(storage, forKey: p + "storage"); u.set(Int(d.pending), forKey: p + "pending")
        let s = WCSession.default
        guard WCSession.isSupported(), s.activationState == .activated, s.isWatchAppInstalled else { return true }
        let info: [String: Any] = [DylanProtocol.keyPath: V2Watch.shared.PATH_DIGEST, DylanProtocol.keyText: raw]
        // 最新一份摘要就夠：applicationContext 一定送到（手錶下次醒來讀），連得到再用 sendMessage 即時送
        try? s.updateApplicationContext(info)
        if s.isReachable { s.sendMessage(info, replyHandler: nil, errorHandler: nil) }
        return true
    }

    private static func store(_ storage: String) -> V2Store {
        let key = storage + ".workspace"
        return V2Store(read: { UserDefaults.standard.string(forKey: key) },
                       write: { UserDefaults.standard.set($0, forKey: key); return KotlinBoolean(bool: true) })
    }
    private static func actor(_ storage: String) -> Int32 {
        let a = UserDefaults.standard.integer(forKey: storage + ".actor"); return Int32(a == 0 ? 1 : a)
    }

    /// 手錶送來的訊息（PhoneLink 轉過來）：動作 → 套用、存檔、再推；要摘要 → 推。處理了回 true。
    @discardableResult
    static func receive(path: String, text: String) -> Bool {
        switch path {
        case V2Watch.shared.PATH_ACTION: handle(text); return true
        case V2Watch.shared.PATH_ASK: ask(); return true
        default: return false
        }
    }

    /// 不合規則（例如已經結束、身分換了）只重推最新摘要。
    static func handle(_ payload: String) {
        guard let storage = UserDefaults.standard.string(forKey: p + "storage") else { return }
        let st = store(storage), a = actor(storage), now = Date()
        do {
            let request = try V2Watch.shared.decodeRequestChecked(raw: payload)
            let base = try st.loadChecked()
            _ = try st.saveChecked(base: base, next: try base.applyWatchChecked(current: a, request: request, now: Int64(now.timeIntervalSince1970 * 1000)))
            DispatchQueue.main.async { NotificationCenter.default.post(name: changed, object: storage) }
        } catch {
            NSLog("[V2WatchLink] watch action refused: \(error)")
        }
        if let latest = try? st.loadChecked() { push(storage: storage, state: latest, actor: a, now: now, force: true) }
    }

    /// 手錶打開時要摘要。
    static func ask() {
        guard let storage = UserDefaults.standard.string(forKey: p + "storage"), let latest = try? store(storage).loadChecked() else { return }
        push(storage: storage, state: latest, actor: actor(storage), force: true)
    }
}
