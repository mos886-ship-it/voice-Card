import AVFoundation
import CallKit
import UIKit

/// 遠距對話接上 iOS 的通話系統（CallKit，照 Android `TalkTelecom.kt`）。
/// App 關掉時：大D的主機送 VoIP 推播 → `TalkPushKit` → [reportPushed]（2026-11-30 起，付費開發者團隊）。
/// - 撥出：主機開好房 → 系統「撥號中」；對方加入 → 通話中。
/// - 來電：App 不在前面時看到新的來電 → 系統來電畫面（接聽／拒接）；App 在前面用 App 自己的來電畫面。來電不響了 → 未接。
/// - 系統畫面、藍牙、車上按接聽／拒接／掛斷 → RemoteTalk 的 answer／dismiss(decline:)／leave。
/// - 保留：一般電話打進來接了 → 系統把這通保留 → 停收音、先不播，通話畫面「通話保留中（一般電話）・點這裡繼續」；系統不會自己恢復。
@MainActor
final class TalkCallKit: NSObject, CXProviderDelegate {
    static let shared = TalkCallKit()

    private let provider: CXProvider
    private let controller = CXCallController()
    /// 房間 → 系統的通話 UUID
    private var uuids: [String: UUID] = [:]
    /// 系統來電響著的（room → 來電）
    private var ringing: [UUID: RemoteTalk.Call] = [:]
    /// 我們自己要求的掛斷（不要再叫 RemoteTalk.leave）
    private var endingLocally = Set<UUID>()
    /// 響著的視訊邀請（系統 UUID → 聊天室 key）
    private var videoRinging: [UUID: String] = [:]

    override private init() {
        let c = CXProviderConfiguration()
        c.supportsVideo = true   // 視訊邀請（1.1.418）；語音來電照舊 hasVideo = false
        c.ringtoneSound = TalkSoundSettings.ringtoneFile
        c.maximumCallGroups = 1
        c.maximumCallsPerCallGroup = 1
        c.supportedHandleTypes = [.generic]
        c.includesCallsInRecents = false   // 通話記錄在大D裡，不要混進電話 App
        provider = CXProvider(configuration: c)
        super.init()
        provider.setDelegate(self, queue: nil)
    }

    func updateRingtone() {
        let config = provider.configuration
        config.ringtoneSound = TalkSoundSettings.ringtoneFile
        provider.configuration = config
    }

    private static func handle(_ name: String) -> CXHandle { CXHandle(type: .generic, value: name) }

    // MARK: 撥出、接通

    /// 撥出：主機開好房（對方還沒接）→ 系統「撥號中」。
    func outgoing(room: String, name: String) {
        guard uuids[room] == nil else { return }
        let id = UUID(); uuids[room] = id
        let a = CXStartCallAction(call: id, handle: Self.handle(name))
        controller.request(CXTransaction(action: a)) { [weak self] err in
            guard let err else { return }
            NSLog("[CallKit] start: \(err)")   // 模擬器沒有 CallKit：通話照常，只是系統不知道
            Task { @MainActor in if self?.uuids[room] == id { self?.uuids[room] = nil } }
        }
    }

    /// 對方接了（撥出），或在 App 裡接了來電（沒報給系統的）→ 系統「通話中」。
    func connected(room: String, name: String) {
        if let id = uuids[room] {
            provider.reportOutgoingCall(with: id, connectedAt: Date())
        } else {
            outgoing(room: room, name: name)   // 在 App 裡接的來電：補報給系統（接通後 performStartCall 會回報）
        }
    }

    // MARK: 來電

    /// 上線回報看到的來電：App 不在前面、自己不在通話中 → 報給系統；不響了的 → 未接。
    func syncIncoming(_ calls: [RemoteTalk.Call], inCall: Bool) {
        let live = calls.filter(\.live)
        // 不響了（取消、響到時間）
        for (id, c) in ringing where !live.contains(where: { $0.room == c.room }) {
            provider.reportCall(with: id, endedAt: Date(), reason: .unanswered)
            ringing[id] = nil; uuids[c.room] = nil
        }
        guard !inCall, UIApplication.shared.applicationState != .active else { return }
        for c in live where uuids[c.room] == nil {
            let id = UUID(); uuids[c.room] = id; ringing[id] = c
            let u = CXCallUpdate()
            u.remoteHandle = Self.handle(c.name)
            u.localizedCallerName = c.gname.map { "\(c.name)（\($0)）" } ?? TalkProfile.shared.display(base: c.base, id: c.from, name: c.name)
            u.hasVideo = false
            u.supportsHolding = true; u.supportsGrouping = false; u.supportsUngrouping = false; u.supportsDTMF = false
            provider.reportNewIncomingCall(with: id, update: u) { [weak self] err in
                if let err { NSLog("[CallKit] incoming: \(err)"); Task { @MainActor in self?.ringing[id] = nil; self?.uuids[c.room] = nil } }
            }
        }
    }

    /// 推播叫醒的來電（`TalkPushKit`）：iOS 規定每則 VoIP 推播都要**馬上**報一通來電。
    /// 已經在響的同一通（上線回報先看到了）→ 報同一個 UUID（系統回「已存在」，沒關係）；
    /// 我在通話中、或認不得這通（[c] 是 nil）→ 報了就馬上結束。
    func reportPushed(_ c: RemoteTalk.Call?, room: String, name: String, completion: @escaping () -> Void) {
        let existing = uuids[room]
        let id = existing ?? UUID()
        let busy = c == nil || RemoteTalk.shared.connected || RemoteTalk.shared.room == room
        if existing == nil, let c, !busy { uuids[room] = id; ringing[id] = c }
        let u = CXCallUpdate()
        u.remoteHandle = Self.handle(name)
        if let c {
            u.localizedCallerName = c.gname.map { "\(c.name)（\($0)）" } ?? TalkProfile.shared.display(base: c.base, id: c.from, name: c.name)
        } else {
            u.localizedCallerName = name
        }
        u.hasVideo = false
        u.supportsHolding = true; u.supportsGrouping = false; u.supportsUngrouping = false; u.supportsDTMF = false
        provider.reportNewIncomingCall(with: id, update: u) { [weak self] err in
            Task { @MainActor in
                TalkPushKit.log("CallKit report: \(err.map { "\(($0 as NSError).domain) \(($0 as NSError).code)" } ?? "ok") busy=\(busy)")
                if let err {
                    NSLog("[CallKit] pushed incoming: \(err)")
                    if existing == nil { self?.ringing[id] = nil; if self?.uuids[room] == id { self?.uuids[room] = nil } }
                } else if busy && existing == nil {
                    self?.provider.reportCall(with: id, endedAt: Date(), reason: .unanswered)
                }
                completion()
            }
        }
    }

    // MARK: 視訊邀請（跟 Android 1.1.418 VideoInviteRing 一樣）

    /// 主機推來的視訊邀請（VoIP，`t=video`）：iOS 規定馬上報一通來電（hasVideo）。
    /// 接聽 → 開聊天室、自動加入視訊；拒絕或 45 秒沒接收起。晚到（at 超過 60 秒）、認不得、通話中、
    /// 已經在那個聊天室（App 自己會跳提醒）→ 報了就馬上結束（晚到的改一般通知）。
    func reportVideoInvite(_ d: [AnyHashable: Any], completion: @escaping () -> Void) {
        let me = d["me"] as? String ?? "", gid = d["gid"] as? String ?? "", from = d["from"] as? String ?? ""
        let seq = (d["seq"] as? Int) ?? Int("\(d["seq"] ?? "")") ?? 0
        let base = TalkStore.bases.first(where: { TalkStore.identity($0)?.id == me })
        let key = base.map { $0 + "|" + gid }
        let at = (d["at"] as? Double) ?? Double("\(d["at"] ?? "")") ?? Date().timeIntervalSince1970
        let late = Date().timeIntervalSince1970 - at > 60
        let sender = base.map { TalkProfile.shared.display(base: $0, id: from, name: d["name"] as? String ?? "") } ?? (d["name"] as? String ?? "")
        let name = (d["gname"] as? String).flatMap { $0.isEmpty ? nil : "\(sender)（\($0)）" } ?? sender
        let inChat = UIApplication.shared.applicationState == .active && key != nil && TalkGroups.shared.openKey == key
        let busy = key == nil || gid.isEmpty || late || inChat || RemoteTalk.shared.connected || RemoteTalk.shared.busy
            || PhoneRecorder.shared.isRecording || !videoRinging.isEmpty || !ringing.isEmpty
        let id = UUID()
        if !busy, let key { videoRinging[id] = key }
        let u = CXCallUpdate()
        u.remoteHandle = Self.handle(name.isEmpty ? "大D".tr : name)
        u.localizedCallerName = name.isEmpty ? "大D".tr : name
        u.hasVideo = true
        u.supportsHolding = false; u.supportsGrouping = false; u.supportsUngrouping = false; u.supportsDTMF = false
        provider.reportNewIncomingCall(with: id, update: u) { [weak self] err in
            Task { @MainActor in
                TalkPushKit.log("CallKit video report: \(err.map { "\(($0 as NSError).domain) \(($0 as NSError).code)" } ?? "ok") busy=\(busy) late=\(late) inChat=\(inChat)")
                guard let self else { completion(); return }
                if err != nil {
                    self.videoRinging[id] = nil
                } else if busy {
                    self.provider.reportCall(with: id, endedAt: Date(), reason: .unanswered)
                }
                if busy, late, key != nil, seq > 0 {
                    ChatNotifications.shared.postLateVideoInvite(me: me, gid: gid, seq: seq, name: name)
                }
                completion()
                guard !busy, err == nil else { return }
                try? await Task.sleep(nanoseconds: 45_000_000_000)
                if self.videoRinging.removeValue(forKey: id) != nil {
                    self.provider.reportCall(with: id, endedAt: Date(), reason: .unanswered)
                }
            }
        }
    }

    // MARK: 結束

    /// 通話結束（照主機的 reason）：declined → 對方拒接、hangup → 對方掛斷、no_answer → 沒接、cancel → 對方取消；nil = 我自己掛的。
    func ended(room: String?, reason: String?) {
        guard let room, let id = uuids.removeValue(forKey: room) else { return }
        ringing[id] = nil
        switch reason {
        case "declined", "hangup": provider.reportCall(with: id, endedAt: Date(), reason: .remoteEnded)
        case "no_answer": provider.reportCall(with: id, endedAt: Date(), reason: .unanswered)
        case "cancel": provider.reportCall(with: id, endedAt: Date(), reason: .remoteEnded)
        default:
            endingLocally.insert(id)
            controller.request(CXTransaction(action: CXEndCallAction(call: id))) { err in if err != nil { NSLog("[CallKit] end: \(String(describing: err))") } }
        }
    }

    /// 在 App 的畫面上按「繼續」（從保留回來）。
    func resume(room: String?) {
        guard let room, let id = uuids[room] else { return }
        controller.request(CXTransaction(action: CXSetHeldCallAction(call: id, onHold: false))) { _ in }
    }

    // MARK: CXProviderDelegate（系統、藍牙、車上按的）

    nonisolated func providerDidReset(_ provider: CXProvider) {
        Task { @MainActor in self.uuids = [:]; self.ringing = [:]; self.videoRinging = [:] }
    }

    nonisolated func provider(_ provider: CXProvider, perform action: CXStartCallAction) {
        Task { @MainActor in
            provider.reportOutgoingCall(with: action.callUUID, startedConnectingAt: Date())
            action.fulfill()
            // 已經接通的（在 App 裡接的來電）：直接報接通
            if let room = self.uuids.first(where: { $0.value == action.callUUID })?.key,
               RemoteTalk.shared.room == room, RemoteTalk.shared.joinedAt != nil {
                provider.reportOutgoingCall(with: action.callUUID, connectedAt: Date())
            }
        }
    }

    nonisolated func provider(_ provider: CXProvider, perform action: CXAnswerCallAction) {
        Task { @MainActor in
            if let key = self.videoRinging.removeValue(forKey: action.callUUID) {
                // 視訊用聊天直連自己的畫面和聲音：系統那通接了就結束，開聊天室自動加入
                action.fulfill(withDateConnected: Date())
                self.endingLocally.insert(action.callUUID)
                self.controller.request(CXTransaction(action: CXEndCallAction(call: action.callUUID))) { _ in }
                GroupPage.shared.autoJoinVideo = key
                await ChatNotifications.shared.openChat(key)
                return
            }
            guard let c = self.ringing.removeValue(forKey: action.callUUID) else { action.fail(); return }
            RemoteTalk.shared.answer(c)
            TalkPage.shared.presented = true
            action.fulfill(withDateConnected: Date())
        }
    }

    nonisolated func provider(_ provider: CXProvider, perform action: CXEndCallAction) {
        Task { @MainActor in
            let id = action.callUUID
            if self.endingLocally.remove(id) != nil { action.fulfill(); return }
            if self.videoRinging.removeValue(forKey: id) != nil { action.fulfill(); return }   // 視訊邀請按拒絕
            if let c = self.ringing.removeValue(forKey: id) {
                // 響著時按拒接
                self.uuids[c.room] = nil
                RemoteTalk.shared.dismiss(c, decline: true)
            } else if let room = self.uuids.first(where: { $0.value == id })?.key {
                self.uuids[room] = nil
                if RemoteTalk.shared.room == room { RemoteTalk.shared.leave() }
            }
            action.fulfill()
        }
    }

    nonisolated func provider(_ provider: CXProvider, perform action: CXSetHeldCallAction) {
        Task { @MainActor in
            RemoteTalk.shared.setHeld(action.isOnHold)
            action.fulfill()
        }
    }

    nonisolated func provider(_ provider: CXProvider, perform action: CXSetMutedCallAction) {
        Task { @MainActor in
            if action.isMuted, LiveCaptions.shared.running { RemoteTalk.shared.pttUp() }
            action.fulfill()
        }
    }

    nonisolated func provider(_ provider: CXProvider, didActivate audioSession: AVAudioSession) {}
    nonisolated func provider(_ provider: CXProvider, didDeactivate audioSession: AVAudioSession) {}
}
