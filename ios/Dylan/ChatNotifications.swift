import TalkCore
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
    private var pendingPhoto: String?
    private var backgroundGroups = [String: ChatDirect]()
    private let photoReadKey = "dylanUnreadDirectPhotos"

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
                let body: [String: Any] = ["platform": "apns-chat", "token": token, "env": TalkPushKit.env, "chat": true, "sound": sound, "photo": true]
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
        if notification.request.content.userInfo["t"] as? String == "photo_local" {
            let key = notification.request.content.userInfo["key"] as? String
            return key == TalkGroups.shared.openKey ? [] : [.banner, .list, .sound]
        }
        guard let chat = chat(notification) else { return [] }
        let read = IOSChat().readMarks()[chat.key]
        if TalkGroups.shared.openKey == chat.key || chat.sequence <= (read.map { Int(truncating: $0) } ?? 0)
            || chat.sequence <= lastForeground[chat.key, default: 0] { return [] }
        lastForeground[chat.key] = chat.sequence
        return [.banner, .list, .sound]
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        let body = response.notification.request.content.userInfo
        if body["t"] as? String == "photo_local",
           let key = body["key"] as? String, let photo = body["photo"] as? String {
            pendingChat = key
            pendingPhoto = photo
        } else if let chat = chat(response.notification) {
            pendingChat = chat.key
            pendingPhoto = nil
        } else { return }
        await openPendingChat()
    }

    func openPendingChat() async {
        guard let key = pendingChat else { return }
        if TalkGroups.shared.group(key) == nil { await TalkGroups.shared.refresh() }
        guard pendingChat == key else { return }
        pendingChat = nil
        GroupPage.shared.photoGroup = pendingPhoto == nil ? nil : key
        GroupPage.shared.photoID = pendingPhoto
        pendingPhoto = nil
        UserDefaults.standard.set(1, forKey: "talk_tab")
        GroupPage.shared.notificationKey = key
    }

    func clearDelivered(chatKey: String) {
        var unread = unreadPhotos
        if unread.removeValue(forKey: chatKey) != nil {
            UserDefaults.standard.set(unread, forKey: photoReadKey)
            TalkGroups.shared.objectWillChange.send()
        }
        Task {
            let delivered = await center.deliveredNotifications()
            let keys = delivered.filter { chat($0)?.key == chatKey || ($0.request.content.userInfo["key"] as? String) == chatKey }.map { $0.request.identifier }
            center.removeDeliveredNotifications(withIdentifiers: keys)
        }
    }
    private var unreadPhotos: [String: [String]] {
        UserDefaults.standard.dictionary(forKey: photoReadKey) as? [String: [String]] ?? [:]
    }

    func photoUnread(_ key: String) -> Int { unreadPhotos[key]?.count ?? 0 }

    func receivedPhoto(groupKey: String, id: String) {
        if UIApplication.shared.applicationState == .active && TalkGroups.shared.openKey == groupKey { return }
        var unread = unreadPhotos
        var photos = unread[groupKey] ?? []
        guard !photos.contains(id) else { return }
        photos.append(id)
        unread[groupKey] = Array(photos.suffix(200))
        UserDefaults.standard.set(unread, forKey: photoReadKey)
        TalkGroups.shared.objectWillChange.send()
        let content = UNMutableNotificationContent()
        content.title = "大D".tr
        content.body = "收到一張照片".tr
        content.sound = UserDefaults.standard.bool(forKey: TalkSoundSettings.chatKey)
            ? UNNotificationSound(named: UNNotificationSoundName("DylanChatChime.caf")) : .default
        content.threadIdentifier = groupKey
        content.userInfo = ["t": "photo_local", "key": groupKey, "photo": id]
        center.add(UNNotificationRequest(identifier: "dylan-photo-" + id, content: content, trigger: nil))
    }

    func stopBackgroundPhoto(groupKey: String) {
        backgroundGroups[groupKey]?.stop()
    }

    func receiveBackground(_ body: [AnyHashable: Any]) async -> UIBackgroundFetchResult {
        guard body["t"] as? String == "photo_wake", let me = body["me"] as? String,
              let gid = body["gid"] as? String, let photo = body["photo"] as? String,
              let sender = body["from"] as? String,
              DirectChatPacketCompanion.shared.validPhotoId(id: photo),
              let base = TalkStore.bases.first(where: { TalkStore.identity($0)?.id == me }) else { return .noData }
        let key = base + "|" + gid
        guard TalkGroups.shared.openKey != key, backgroundGroups[key] == nil else { return .noData }
        // 背景喚醒只處理已知聊天室，避免用掉短暫的系統執行時間。
        guard let group = TalkGroups.shared.group(key), group.members.contains(where: { $0.id == sender }),
              let direct = ChatDirect(group: group, incomingPhoto: photo, incomingSender: sender) else { return .noData }
        let alreadySaved = direct.photos.contains { $0.id == photo && $0.sender == sender }
        backgroundGroups[key] = direct
        direct.start()
        defer { direct.stop(); backgroundGroups.removeValue(forKey: key) }
        for _ in 0..<25 {
            if direct.photoReceiptSent {
                // 讓資料通道先送出收據，再結束背景接收。
                try? await Task.sleep(nanoseconds: 700_000_000)
                return alreadySaved ? .noData : .newData
            }
            try? await Task.sleep(nanoseconds: 700_000_000)
            if Task.isCancelled || TalkGroups.shared.openKey == key { break }
        }
        return !alreadySaved && direct.photos.contains { $0.id == photo && $0.sender == sender } ? .newData : .noData
    }
}
