import Foundation
import PushKit
import UIKit

/// 來電推播（App 關掉也響；照 Android `TalkPush.kt`）：大D的主機在有人打來、而 App 不在前面時送 APNs VoIP 推播
/// → iOS 叫醒 App → 這裡**馬上**報給 CallKit（iOS 規定：每則 VoIP 推播都要報一通來電，不然 App 會被停掉）
/// → 開始上線回報（對方取消、響到時間 → 系統那通結束）。
///
/// 要付費開發者團隊（Push Notifications 能力、Config/Dylan.entitlements 的 aps-environment）；
/// 主機要有 push/apns.json（APNs 金鑰，見 local-ai/push.py）才會送。Xcode 直接裝的是 sandbox、TestFlight／App Store 是 prod。
@MainActor
final class TalkPushKit: NSObject, PKPushRegistryDelegate {
    static let shared = TalkPushKit()

    private var registry: PKPushRegistry?
    private var token: String?
    private var sentSig = ""

    #if DEBUG
    static let env = "sandbox"
    #else
    static let env = "prod"
    #endif

    /// App 一啟動就叫（AppDelegate）：被推播叫醒的冷啟動也要先接上。
    func start() {
        guard registry == nil else { return }
        let r = PKPushRegistry(queue: .main)
        r.delegate = self
        r.desiredPushTypes = [.voIP]
        registry = r
    }

    /// 把 token 登記到每台有身分的主機（拿到 token、上線回報開始時叫；同樣的就不重送）。
    func upload(force: Bool = false) {
        guard let token else { return }
        let bases = TalkStore.bases
        let sig = token + "|" + bases.sorted().joined(separator: ",")
        if !force && sig == sentSig { return }
        Task {
            var ok = true
            for b in bases {
                guard let id = TalkStore.identity(b) else { continue }
                let code = (try? await RemoteTalk.shared.http("POST", b + "/v1/talk/push",
                    body: ["platform": "apns", "token": token, "env": Self.env], contactToken: id.token, timeout: 10))?.0 ?? 0
                NSLog("[TalkPush] register on host: \(code)")
                if code != 200 { ok = false }   // 舊主機沒有這個功能（404）：下次再試
            }
            if ok { sentSig = sig }
        }
    }

    // MARK: PKPushRegistryDelegate（queue: .main）

    nonisolated func pushRegistry(_ registry: PKPushRegistry, didUpdate pushCredentials: PKPushCredentials, for type: PKPushType) {
        let hex = pushCredentials.token.map { String(format: "%02x", $0) }.joined()
        MainActor.assumeIsolated {
            self.token = hex
            self.upload(force: true)
        }
    }

    nonisolated func pushRegistry(_ registry: PKPushRegistry, didInvalidatePushTokenFor type: PKPushType) {
        MainActor.assumeIsolated { self.token = nil; self.sentSig = "" }
    }

    nonisolated func pushRegistry(_ registry: PKPushRegistry, didReceiveIncomingPushWith payload: PKPushPayload,
                                  for type: PKPushType, completion: @escaping () -> Void) {
        let d = payload.dictionaryPayload
        MainActor.assumeIsolated {
            let call = Self.call(from: d)
            // 一定要在這裡（同步）報一通給 CallKit
            TalkCallKit.shared.reportPushed(call, room: d["room"] as? String ?? UUID().uuidString,
                                            name: d["name"] as? String ?? "大D".tr, completion: completion)
            if call != nil { RemoteTalk.shared.startPresence() }   // 對方取消、響到時間 → 系統那通結束
        }
    }

    /// 主機推來的內容（talk.py `_ring_push`）→ 來電；認不得的身分回 nil（還是要報給 CallKit，再馬上結束）。
    private static func call(from d: [AnyHashable: Any]) -> RemoteTalk.Call? {
        guard d["t"] as? String == "ring", let me = d["me"] as? String, let room = d["room"] as? String,
              let base = TalkStore.bases.first(where: { TalkStore.identity($0)?.id == me }) else { return nil }
        let at = (d["at"] as? Double) ?? Double("\(d["at"] ?? "")") ?? Date().timeIntervalSince1970
        let gname = (d["gname"] as? String).flatMap { $0.isEmpty ? nil : $0 }
        return RemoteTalk.Call(base: base, room: room, code: d["code"] as? String ?? "", from: d["from"] as? String ?? "",
                               name: d["name"] as? String ?? "", lang: d["lang"] as? String ?? "", live: true,
                               at: Date(timeIntervalSince1970: at), gname: gname)
    }
}
