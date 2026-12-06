import CryptoKit
import Foundation

/// DP1：聊天照片經主機中繼時的端對端加密（格式見 local-ai/dp1.py、HANDOFF「聊天照片：直連不通改走加密中繼」）。
/// 密文 = "DP1\0"(4) ‖ eph 公鑰(65，未壓縮) ‖ nonce(12) ‖ ciphertext ‖ tag(16)。主機只存密文、拿不到私鑰。
enum PhotoSeal {
    static let magic = Data([0x44, 0x50, 0x31, 0x00])

    enum SealError: Error { case notDP1, badKey }

    // ---------- 裝置金鑰（只在這支手機的鑰匙圈，不同步 iCloud；公鑰登記到主機給好友加密用） ----------
    private static let account = "photo_device_key"
    @MainActor private static var cached: P256.KeyAgreement.PrivateKey?
    @MainActor private static var registered = ""

    @MainActor static func deviceKey() -> P256.KeyAgreement.PrivateKey {
        if let cached { return cached }
        if let stored = Keychain.get(account), let raw = Data(base64Encoded: stored),
           let key = try? P256.KeyAgreement.PrivateKey(rawRepresentation: raw) {
            cached = key
            return key
        }
        let fresh = P256.KeyAgreement.PrivateKey()
        Keychain.set(fresh.rawRepresentation.base64EncodedString(), for: account)
        cached = fresh
        return fresh
    }

    /// 這支手機的裝置公鑰（未壓縮 65 位元組，base64）。
    @MainActor static var publicKey: String { deviceKey().publicKey.x963Representation.base64EncodedString() }

    /// 把裝置公鑰登記到每台有身分的主機（上線回報開始時叫；同樣的不重送，跟 Android PhotoSeal.register 一樣）。
    @MainActor static func register() {
        let pk = publicKey
        let bases = TalkStore.bases
        let sig = pk + "|" + bases.sorted().joined(separator: ",")
        guard sig != registered else { return }
        Task { @MainActor in
            var ok = true
            for b in bases {
                guard let id = TalkStore.identity(b) else { continue }
                let code = (try? await RemoteTalk.shared.http("POST", b + "/v1/talk/key", body: ["pk": pk],
                                                              contactToken: id.token, timeout: 10))?.0 ?? 0
                if code != 200 { ok = false }
            }
            DirectLog.log("device key registered ok=\(ok) hosts=\(bases.count)")
            if ok { registered = sig }
        }
    }

    private static func key(_ shared: SharedSecret, ephPub: Data, recipientPub: Data, photo: String) -> SymmetricKey {
        shared.hkdfDerivedSymmetricKey(using: SHA256.self, salt: ephPub + recipientPub,
                                       sharedInfo: Data(("dylan-photo-v1|" + photo).utf8), outputByteCount: 32)
    }

    /// recipientPub：收件人裝置公鑰（未壓縮 65 位元組）。eph／nonce 只在測試時指定。
    static func seal(recipientPub: Data, photo: String, jpeg: Data,
                     eph: P256.KeyAgreement.PrivateKey = .init(), nonce: AES.GCM.Nonce = .init()) throws -> Data {
        guard let peer = try? P256.KeyAgreement.PublicKey(x963Representation: recipientPub) else { throw SealError.badKey }
        let shared = try eph.sharedSecretFromKeyAgreement(with: peer)
        let ephPub = eph.publicKey.x963Representation
        let box = try AES.GCM.seal(jpeg, using: key(shared, ephPub: ephPub, recipientPub: recipientPub, photo: photo),
                                   nonce: nonce, authenticating: Data(photo.utf8))
        return magic + ephPub + Data(nonce) + box.ciphertext + box.tag
    }

    static func open(_ blob: Data, photo: String, with priv: P256.KeyAgreement.PrivateKey) throws -> Data {
        let b = Data(blob)
        guard b.count >= 4 + 65 + 12 + 16, b.prefix(4) == magic else { throw SealError.notDP1 }
        let ephPub = b.subdata(in: 4..<69)
        let nonce = try AES.GCM.Nonce(data: b.subdata(in: 69..<81))
        let body = b.subdata(in: 81..<b.count)
        let peer = try P256.KeyAgreement.PublicKey(x963Representation: ephPub)
        let shared = try priv.sharedSecretFromKeyAgreement(with: peer)
        let box = try AES.GCM.SealedBox(nonce: nonce, ciphertext: body.prefix(body.count - 16), tag: body.suffix(16))
        return try AES.GCM.open(box, using: key(shared, ephPub: ephPub, recipientPub: priv.publicKey.x963Representation, photo: photo),
                                authenticating: Data(photo.utf8))
    }
}
