import UIKit
import UserNotifications

/// 一般 APNs 聊天通知。來電仍由獨立的 PushKit 註冊處理。
@MainActor
final class ChatNotifications: NSObject, UNUserNotificationCenterDelegate {
    static let shared = ChatNotifications()
    private let center = UNUserNotificationCenter.current()
    private var token: String?
    private var registered = [String: String]()
    private var registering = Set<String>()
    private var lastForeground = [String: Int]()
    private var pendingChat: String?

    func start() {
        center.delegate = self
        Task { await registerIfAuthorized() }
    }

    func request() {
        Task {
            let settings = await center.notificationSettings()
            if settings.authorizationStatus == .denied,
               let url = URL(string: UIApplication.openSettingsURLString) {
                await UIApplication.shared.open(url)
                return
            }
            _ = try? await center.requestAuthorization(options: [.alert, .sound, .badge])
            await registerIfAuthorized()
        }
    }

    func registerIfAuthorized() async {
        let status = await center.notificationSettings().authorizationStatus
        if status == .authorized || status == .provisional {
            UIApplication.shared.registerForRemoteNotifications()
        }
    }

    func receivedToken(_ data: Data) {
        let hex = data.map { String(format: "%02x", $0) }.joined()
        if token != hex { registered.removeAll() }
        token = hex
        upload()
    }

    func upload() {
        guard let token else { return }
        for base in TalkStore.bases {
            guard let identity = TalkStore.identity(base) else { continue }
            let sound = UserDefaults.standard.bool(forKey: TalkSoundSettings.chatKey) ? "DylanChatChime.caf" : "default"
            let key = base + "|" + identity.id + "|" + token
            guard registered[key] != sound, registering.insert(key).inserted else { continue }
            Task {
                defer { registering.remove(key) }
                let body: [String: Any] = ["platform": "apns-chat", "token": token, "env": TalkPushKit.env, "chat": true, "sound": sound]
                let response = try? await RemoteTalk.shared.http("POST", base + "/v1/talk/push", body: body,
                                                                  contactToken: identity.token, timeout: 10)
                if response?.0 == 200 { registered[key] = sound }
            }
        }
    }

    private func chat(_ notification: UNNotification) -> (key: String, sequence: Int)? {
        let body = notification.request.content.userInfo
        guard body["t"] as? String == "chat", let me = body["me"] as? String,
              let id = body["gid"] as? String, !id.isEmpty,
              let sequence = body["seq"] as? Int, sequence > 0,
              let base = TalkStore.bases.first(where: { TalkStore.identity($0)?.id == me }) else { return nil }
        return (base + "|" + id, sequence)
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        guard let chat = chat(notification) else { return [] }
        let read = IOSChat().readMarks()[chat.key]
        if TalkGroups.shared.openKey == chat.key || chat.sequence <= (read.map { Int(truncating: $0) } ?? 0)
            || chat.sequence <= lastForeground[chat.key, default: 0] { return [] }
        lastForeground[chat.key] = chat.sequence
        return [.banner, .list, .sound]
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        guard let chat = chat(response.notification) else { return }
        pendingChat = chat.key
        await openPendingChat()
    }

    func openPendingChat() async {
        guard let key = pendingChat else { return }
        if TalkGroups.shared.group(key) == nil { await TalkGroups.shared.refresh() }
        guard pendingChat == key else { return }
        pendingChat = nil
        UserDefaults.standard.set(1, forKey: "talk_tab")
        GroupPage.shared.notificationKey = key
    }

    func clearDelivered(chatKey: String) {
        Task {
            let delivered = await center.deliveredNotifications()
            let keys = delivered.filter { chat($0)?.key == chatKey }.map { $0.request.identifier }
            center.removeDeliveredNotifications(withIdentifiers: keys)
        }
    }
}
