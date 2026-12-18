import Combine
import ImageIO
import TalkCore
import UIKit
import UserNotifications

/// 一般 APNs 聊天通知。來電仍由獨立的 PushKit 註冊處理。
@MainActor
final class ChatNotifications: NSObject, ObservableObject, UNUserNotificationCenterDelegate {
    static let shared = ChatNotifications()
    private let center = UNUserNotificationCenter.current()
    private var token: String?
    private var registered = [String: String]()
    private var registering = Set<String>()
    private var lastForeground = [String: Int]()
    private var pendingChat: String?
    private var pendingPhoto: String?
    private var backgroundGroups = [String: ChatDirect]()
    private var manualOutgoing = [String: Set<String>]()

    func takeOutgoingRequests(for key: String) -> Set<String> { manualOutgoing.removeValue(forKey: key) ?? [] }

    private var manualPhotos = [String: [String: String]]()
    /// 手動下載的請求什麼時候按的：超過 PHOTO_RECEIVE_MS 就不再要（跟 Android 接收工作同樣時限；不然舊請求會每 1.5 秒一直 fetch）。
    private var manualRequestedAt = [String: Date]()
    private var shownOffers = Set<String>()
    private var remoteOffers = Set<String>()
    struct PhotoChoice: Codable, Identifiable, Equatable {
        let key: String
        let sender: String
        let photo: String
        let preview: String?
        var id: String { key + "|" + sender + "|" + photo }

        var previewImage: UIImage? {
            guard let preview, preview.count <= 2_400, let data = Data(base64Encoded: preview),
                  let source = CGImageSourceCreateWithData(data as CFData, nil),
                  let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
                  let width = properties[kCGImagePropertyPixelWidth] as? Int, let height = properties[kCGImagePropertyPixelHeight] as? Int,
                  (1...96).contains(width), (1...96).contains(height) else { return nil }
            return UIImage(data: data)
        }
    }

    @Published private(set) var choices: [PhotoChoice] = {
        guard let data = UserDefaults.standard.data(forKey: "photoChoices") else { return [] }
        return (try? JSONDecoder().decode([PhotoChoice].self, from: data)) ?? []
    }()
    @Published var pendingChoice: PhotoChoice?
    var autoPhotos: Bool { UserDefaults.standard.object(forKey: Self.autoPhotoKey) as? Bool ?? true }

    func decision(_ choice: PhotoChoice) -> String? { UserDefaults.standard.string(forKey: "photo-decision:" + choice.id) }

    private func registerPreview(_ choice: PhotoChoice) {
        let newChoice = !choices.contains(where: { $0.id == choice.id })
        storeChoice(choice)
        if newChoice && choice.previewImage != nil { Task { await sendDecision(choice, "preview") } }
    }

    private func storeChoice(_ choice: PhotoChoice) {
        guard !choices.contains(where: { $0.id == choice.id }) else { return }
        choices = Array((choices + [choice]).suffix(200))
        if let data = try? JSONEncoder().encode(choices) { UserDefaults.standard.set(data, forKey: "photoChoices") }
    }

    private func sendDecision(_ choice: PhotoChoice, _ status: String) async {
        let parts = choice.key.split(separator: "|", maxSplits: 1).map(String.init)
        guard parts.count == 2, let identity = TalkStore.identity(parts[0]) else { return }
        let body = ["from": choice.sender, "photo": choice.photo, "status": status]
        _ = try? await RemoteTalk.shared.http("POST", parts[0] + "/v1/talk/groups/" + parts[1] + "/photo-status",
                                             body: body, contactToken: identity.token, timeout: 5)
    }

    func updateChoice(_ choice: PhotoChoice, status: String) {
        if decision(choice) == "declined" { return }
        UserDefaults.standard.set(status, forKey: "photo-decision:" + choice.id)
        objectWillChange.send()
        pendingChoice = nil
        if status == "requested" {
            manualPhotos[choice.key, default: [:]][choice.photo] = choice.sender
            manualRequestedAt[choice.key + "|" + choice.photo] = Date()
        } else { manualPhotos[choice.key]?.removeValue(forKey: choice.photo) }
        Task {
            await sendDecision(choice, status)
            if status == "requested", let group = TalkGroups.shared.group(choice.key),
               let direct = ChatDirect(group: group, incomingPhoto: choice.photo, incomingSender: choice.sender) {
                await direct.requestPhoto(sender: choice.sender, photo: choice.photo)
            }
        }
    }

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
            let sound = TalkSoundSettings.chatChimeOn ? "DylanChatChime.caf" : "default"
            let key = base + "|" + identity.id + "|" + token
            let auto = UserDefaults.standard.object(forKey: Self.autoPhotoKey) as? Bool ?? true
            let configuration = "\(sound)|\(auto)|video|\(TalkPushKit.env)"
            guard registered[key] != configuration, registering.insert(key).inserted else { continue }
            Task {
                defer { registering.remove(key) }
                let body: [String: Any] = ["platform": "apns-chat", "bundle": Bundle.main.bundleIdentifier ?? "", "token": token, "env": TalkPushKit.env, "chat": true, "sound": sound, "photo": true, "photo_auto": auto, "video": true]
                let response = try? await RemoteTalk.shared.http("POST", base + "/v1/talk/push", body: body,
                                                                  contactToken: identity.token, timeout: 10)
                if response?.0 == 200 { registered[key] = configuration }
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

    private func remotePhotoOffer(_ body: [AnyHashable: Any]) -> (key: String, sender: String, photo: String)? {
        guard body["t"] as? String == "photo_wake", let me = body["me"] as? String,
              let gid = body["gid"] as? String, let sender = body["from"] as? String,
              let photo = body["photo"] as? String, DirectChatPacketCompanion.shared.validPhotoId(id: photo),
              let base = TalkStore.bases.first(where: { TalkStore.identity($0)?.id == me }) else { return nil }
        return (base + "|" + gid, sender, photo)
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        if notification.request.content.userInfo["v2tag"] != nil { return [.banner, .list, .sound] }   // V2 活動急件：App 開著也跳
        if let offer = remotePhotoOffer(notification.request.content.userInfo) {
            let choice = PhotoChoice(key: offer.key, sender: offer.sender, photo: offer.photo,
                                     preview: notification.request.content.userInfo["preview"] as? String)
            registerPreview(choice)
            guard shownOffers.insert(offerKey(offer.key, sender: offer.sender, photo: offer.photo)).inserted else { return [] }
            return [.banner, .list, .sound]
        }
        if notification.request.content.userInfo["t"] as? String == "photo_offer_local" {
            return [.banner, .list, .sound]
        }
        if notification.request.content.userInfo["t"] as? String == "photo_local" {
            let key = notification.request.content.userInfo["key"] as? String
            return key == TalkGroups.shared.openKey ? [] : [.banner, .list, .sound]
        }
        guard let chat = chat(notification) else { return [] }
        if ChatPrefs.shared.muted.contains(chat.key) { return [] }   // 關閉通知的聊天：App 開著時不跳（照片邀請照跳）
        let read = IOSChat().readMarks()[chat.key]
        if TalkGroups.shared.openKey == chat.key || chat.sequence <= (read.map { Int(truncating: $0) } ?? 0)
            || chat.sequence <= lastForeground[chat.key, default: 0] { return [] }
        lastForeground[chat.key] = chat.sequence
        return [.banner, .list, .sound]
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        if V2Notify.handle(response) { return }                                  // V2 活動急件（報平安、參加、出席）
        let body = response.notification.request.content.userInfo
        let localOffer: (key: String, sender: String, photo: String)?
        if body["t"] as? String == "photo_offer_local",
           let key = body["key"] as? String, let photo = body["photo"] as? String, let sender = body["sender"] as? String {
            localOffer = (key, sender, photo)
        } else {
            localOffer = nil
        }
        if let (key, sender, photo) = localOffer ?? remotePhotoOffer(body) {
            let choice = PhotoChoice(key: key, sender: sender, photo: photo, preview: body["preview"] as? String)
            storeChoice(choice)
            pendingChat = key
            pendingPhoto = photo
            await openPendingChat()
            if let group = TalkGroups.shared.group(key), let direct = ChatDirect(group: group),
               direct.photos.contains(where: { $0.id == photo && $0.sender == sender }) { return }
            if choice.previewImage != nil { Task { await sendDecision(choice, "preview") } }
            if autoPhotos && photoAllowed(key, sender: sender, photo: photo) { updateChoice(choice, status: "requested") }
            else if decision(choice) != "declined" { pendingChoice = choice }
            return
        }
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

    /// 從別的地方（CallKit 視訊邀請接聽、晚到的邀請）開聊天室
    func openChat(_ key: String) async {
        pendingChat = key
        pendingPhoto = nil
        await openPendingChat()
    }

    /// 晚到（超過 60 秒）的視訊邀請：不響，改一般通知；點了開聊天室
    func postLateVideoInvite(me: String, gid: String, seq: Int, name: String) {
        let content = UNMutableNotificationContent()
        content.title = "大D".tr
        content.body = "{0} 邀請視訊".trf(name)
        content.sound = .default
        content.userInfo = ["t": "chat", "me": me, "gid": gid, "seq": seq, "k": "video"]
        center.add(UNNotificationRequest(identifier: "video-\(gid)-\(seq)", content: content, trigger: nil))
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
        GroupPage.shared.openFromNotification(key)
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

    static let autoPhotoKey = "dylanAutoReceiveFullPhotos"

    func photoAllowed(_ key: String, sender: String, photo: String) -> Bool {
        let choice = PhotoChoice(key: key, sender: sender, photo: photo, preview: nil)
        switch decision(choice) {
        case "declined", "paused": return false
        case "requested": return true
        default: return autoPhotos
        }
    }

    func requests(for key: String) -> [String: String] {
        let limit = Double(DirectChatConnection.shared.PHOTO_RECEIVE_MS) / 1000
        for photo in (manualPhotos[key] ?? [:]).keys
        where Date().timeIntervalSince(manualRequestedAt[key + "|" + photo] ?? .distantPast) > limit {
            manualPhotos[key]?.removeValue(forKey: photo)
            manualRequestedAt.removeValue(forKey: key + "|" + photo)
        }
        return manualPhotos[key] ?? [:]
    }

    private func offerKey(_ key: String, sender: String, photo: String) -> String { key + "|" + sender + "|" + photo }

    func photoOffer(_ key: String, sender: String, photo: String, preview: String?) {
        let choice = PhotoChoice(key: key, sender: sender, photo: photo, preview: preview)
        registerPreview(choice)
        let base = key.split(separator: "|", maxSplits: 1).first.map(String.init) ?? ""
        if registered.keys.contains(where: { $0.hasPrefix(base + "|") }) { return }
        guard shownOffers.insert(offerKey(key, sender: sender, photo: photo)).inserted else { return }
        let content = UNMutableNotificationContent()
        content.title = "大D".tr
        content.body = "有人傳了一張照片".tr
        content.sound = .default
        content.threadIdentifier = key
        content.userInfo = ["t": "photo_offer_local", "key": key, "photo": photo, "sender": sender, "preview": preview ?? ""]
        if let preview, preview.count <= Int(DirectChatPacketCompanion.shared.PREVIEW_BASE64_LIMIT),
           let data = Data(base64Encoded: preview), UIImage(data: data) != nil {
            let url = FileManager.default.temporaryDirectory.appendingPathComponent("dylan-preview-" + UUID().uuidString + ".jpg")
            if (try? data.write(to: url, options: .atomic)) != nil,
               let attachment = try? UNNotificationAttachment(identifier: "preview", url: url) {
                content.attachments = [attachment]
            }
        }
        center.add(UNNotificationRequest(identifier: "dylan-offer-" + photo, content: content, trigger: nil))
    }

    func receivedPhoto(groupKey: String, sender: String, id: String) {
        manualPhotos[groupKey]?.removeValue(forKey: id)
        manualRequestedAt.removeValue(forKey: groupKey + "|" + id)
        if UIApplication.shared.applicationState == .active && TalkGroups.shared.openKey == groupKey { return }
        var unread = unreadPhotos
        var photos = unread[groupKey] ?? []
        guard !photos.contains(id) else { return }
        photos.append(id)
        unread[groupKey] = Array(photos.suffix(200))
        UserDefaults.standard.set(unread, forKey: photoReadKey)
        TalkGroups.shared.objectWillChange.send()
        let key = offerKey(groupKey, sender: sender, photo: id)
        guard !shownOffers.contains(key), !remoteOffers.contains(key) else { return }
        let content = UNMutableNotificationContent()
        content.title = "大D".tr
        content.body = "收到一張照片".tr
        content.sound = TalkSoundSettings.chatChimeOn
            ? UNNotificationSound(named: UNNotificationSoundName("DylanChatChime.caf")) : .default
        content.threadIdentifier = groupKey
        content.userInfo = ["t": "photo_local", "key": groupKey, "photo": id]
        center.add(UNNotificationRequest(identifier: "dylan-photo-" + id, content: content, trigger: nil))
    }

    func stopBackgroundPhoto(groupKey: String) {
        backgroundGroups[groupKey]?.stop()
    }

    func receiveBackground(_ body: [AnyHashable: Any]) async -> UIBackgroundFetchResult {
        if body["t"] as? String == "photo_request",
           let me = body["me"] as? String, let gid = body["gid"] as? String, let photo = body["photo"] as? String,
           DirectChatPacketCompanion.shared.validPhotoId(id: photo),
           let base = TalkStore.bases.first(where: { TalkStore.identity($0)?.id == me }),
           let group = TalkGroups.shared.group(base + "|" + gid) {
            if TalkGroups.shared.openKey == group.key {
                manualOutgoing[group.key, default: []].insert(photo)
                return .newData
            }
            guard backgroundGroups[group.key] == nil, let direct = ChatDirect(group: group) else { return .noData }
            backgroundGroups[group.key] = direct
            direct.start()
            direct.retryPhoto(photo)
            defer { direct.stop(); backgroundGroups.removeValue(forKey: group.key) }
            for _ in 0..<25 {
                if Task.isCancelled || TalkGroups.shared.openKey == group.key { break }
                if !direct.photos.contains(where: { $0.id == photo && !$0.pending.isEmpty }) { return .newData }
                try? await Task.sleep(nanoseconds: 700_000_000)
            }
            return .noData
        }
        // photo_relay：直連不通，照片已加密放在主機，跟 photo_wake 一樣叫醒去取（ChatDirect 輪詢時取密文、自己解）
        guard ["photo_wake", "photo_relay"].contains(body["t"] as? String ?? ""), let me = body["me"] as? String,
              let gid = body["gid"] as? String, let photo = body["photo"] as? String,
              let sender = body["from"] as? String,
              DirectChatPacketCompanion.shared.validPhotoId(id: photo),
              let base = TalkStore.bases.first(where: { TalkStore.identity($0)?.id == me }) else { return .noData }
        let key = base + "|" + gid
        if body["offer"] as? String == "1" {
            remoteOffers.insert(offerKey(key, sender: sender, photo: photo))
        }
        guard photoAllowed(key, sender: sender, photo: photo) else { return .noData }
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
