import Foundation
import UserNotifications
import TalkCore

/// V2 活動急件卡的系統通知（照 Android `V2Notify.kt`）：同一張卡只發一次，處理完再出現才會再發（規則在 talkcore `alerts`）。
/// 家人平安、活動集合、輪到你（talkcore `V2Watch.level` = BUZZ）有聲音、會震；一般活動提醒安靜進通知中心。
/// 通知上可直接按「報平安」「參加／不參加」「出席」：跟手錶同一份動作，經 `V2WatchLink.handle` 套用。
enum V2Notify {
    static let safeAction = "v2.safe", yesAction = "v2.yes", noAction = "v2.no", attendAction = "v2.attend"
    private static let categories = ["v2.safety", "v2.vote", "v2.attend", "v2.plain"]

    /// 通知按鈕的類別：加進既有的類別（聊天通知的不動）。
    static func register() {
        let center = UNUserNotificationCenter.current()
        center.getNotificationCategories { existing in
            let mine: Set<UNNotificationCategory> = [
                UNNotificationCategory(identifier: "v2.safety", actions: [UNNotificationAction(identifier: safeAction, title: "報平安".tr)], intentIdentifiers: []),
                UNNotificationCategory(identifier: "v2.vote", actions: [UNNotificationAction(identifier: yesAction, title: "參加".tr),
                                                                       UNNotificationAction(identifier: noAction, title: "不參加".tr)], intentIdentifiers: []),
                UNNotificationCategory(identifier: "v2.attend", actions: [UNNotificationAction(identifier: attendAction, title: "出席".tr)], intentIdentifiers: []),
            ]
            center.setNotificationCategories(existing.filter { !categories.contains($0.identifier) }.union(mine))
        }
    }

    /// 發這次新出現的急件卡。沒有通知權限時不記為已發，等拿到權限再發。
    static func post(state: V2Workspace, actor: Int32, now: Date) {
        let key = "v2-alerts-\(actor)"
        let u = UserDefaults.standard
        let sent = Set(u.stringArray(forKey: key) ?? [])
        let ms = Int64(now.timeIntervalSince1970 * 1000)
        let pair = state.alerts(actor: actor, now: ms, sent: sent)
        let fresh = (pair.first as? [TodayCard]) ?? []
        let keep = (pair.second as? Set<String>) ?? Set((pair.second as? NSSet)?.compactMap { $0 as? String } ?? [])
        let todo = Dictionary(V2WatchLink.digest(state, actor: actor, now: now).items.filter { !$0.done }.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        UNUserNotificationCenter.current().getNotificationSettings { settings in
            let allowed = settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
            if !fresh.isEmpty && !allowed {
                let trimmed = sent.intersection(keep)                                       // 已處理的拿掉，新的不記
                if trimmed != sent { u.set(Array(trimmed), forKey: key) }
                return
            }
            if keep != sent { u.set(Array(keep), forKey: key) }
            guard !fresh.isEmpty else { return }
            register()
            for c in fresh {
                guard let text = v2CardText(c.card) else { continue }
                let content = UNMutableNotificationContent()
                content.title = c.title
                content.body = text
                let buzz = V2Watch.shared.level(card: c.card) == WatchLevel.buzz
                content.sound = buzz ? .default : nil
                if #available(iOS 15.0, *) { content.interruptionLevel = buzz ? .active : .passive }
                var info: [String: String] = ["v2tag": c.alertId]
                func request(_ a: WatchAction) -> String { V2Watch.shared.encode(r: WatchRequest(actor: actor, action: a)) }
                if c.card.module == "safety" && c.event == nil {
                    content.categoryIdentifier = "v2.safety"
                    info[safeAction] = request(WatchAction.Safe(group: c.group, status: nil))
                } else if let e = (c.event as NSNumber?)?.int32Value {
                    if todo["vote:\(e)"] != nil {
                        content.categoryIdentifier = "v2.vote"
                        info[yesAction] = request(WatchAction.Vote(event: e, vote: .yes))
                        info[noAction] = request(WatchAction.Vote(event: e, vote: .no))
                    } else if todo["attend:\(e)"] != nil {
                        content.categoryIdentifier = "v2.attend"
                        info[attendAction] = request(WatchAction.Attend(event: e, yes: true))
                    } else { content.categoryIdentifier = "v2.plain" }
                } else { content.categoryIdentifier = "v2.plain" }
                content.userInfo = info
                UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "v2." + c.alertId, content: content, trigger: nil))
            }
        }
    }

    /// 通知上的按鈕：在背景套用（規則同手錶動作），處理完收掉那則通知。是 V2 的通知回 true。
    static func handle(_ response: UNNotificationResponse) -> Bool {
        let info = response.notification.request.content.userInfo
        guard info["v2tag"] != nil else { return false }
        if let payload = info[response.actionIdentifier] as? String {
            V2WatchLink.handle(payload)
            UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: [response.notification.request.identifier])
        }
        return true
    }
}
