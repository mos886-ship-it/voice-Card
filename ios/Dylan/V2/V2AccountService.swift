import SwiftUI
import AuthenticationServices
import TalkCore

private extension Data {
    var web64: String {
        base64EncodedString().replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
    }
}

private final class AccountTransport: NSObject, URLSessionTaskDelegate {
    static let session = URLSession(configuration: .ephemeral, delegate: AccountTransport(), delegateQueue: nil)
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil) // Never forward the account token to a redirect.
    }
}

struct AccountFailure: LocalizedError {
    let message: String
    var errorDescription: String? { message.tr }
}

@MainActor
private final class AccountPasskeys: NSObject, ASAuthorizationControllerDelegate, ASAuthorizationControllerPresentationContextProviding {
    private var pending: CheckedContinuation<ASAuthorizationCredential, Error>?
    private var controller: ASAuthorizationController?
    private let anchor: UIWindow

    init(anchor: UIWindow) { self.anchor = anchor }
    func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor { anchor }
    func authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization auth: ASAuthorization) {
        pending?.resume(returning: auth.credential)
        pending = nil
        self.controller = nil
    }
    func authorizationController(controller: ASAuthorizationController, didCompleteWithError error: Error) {
        pending?.resume(throwing: error)
        pending = nil
        self.controller = nil
    }
    func authorize(_ challenge: AccountChallenge, register: Bool) async throws -> ASAuthorizationCredential {
        var encoded = challenge.challenge.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while encoded.count % 4 != 0 { encoded += "=" }
        guard let bytes = Data(base64Encoded: encoded), !bytes.isEmpty else { throw URLError(.cannotParseResponse) }
        let provider = ASAuthorizationPlatformPublicKeyCredentialProvider(relyingPartyIdentifier: challenge.rpId)
        let request: ASAuthorizationRequest
        if register {
            let identifier = UUID().uuidString
            let create = provider.createCredentialRegistrationRequest(challenge: bytes, name: "Dylan " + identifier.prefix(8), userID: Data(identifier.utf8))
            create.userVerificationPreference = .required
            create.attestationPreference = .none
            request = create
        } else {
            let login = provider.createCredentialAssertionRequest(challenge: bytes)
            login.userVerificationPreference = .required
            request = login
        }
        return try await withCheckedThrowingContinuation { continuation in
            pending = continuation
            let auth = ASAuthorizationController(authorizationRequests: [request])
            controller = auth
            auth.delegate = self
            auth.presentationContextProvider = self
            auth.performRequests()
        }
    }
}

struct V2Session: Codable {
    let contact, device, token: String
}

@MainActor
final class V2AccountService: ObservableObject {
    static let shared = V2AccountService()
    private static let key = "v2.account.session." + origin
    @Published private(set) var session: V2Session?
    @Published var friends: [String] = []
    @Published var devices: [AccountDevice] = []
    @Published var recovery = ""
    @Published var ticket = ""
    @Published var busy = false
    @Published var problem = ""
    private let api = AppleAccount.shared
    static let origin = Bundle.main.object(forInfoDictionaryKey: "DylanAccountOrigin") as? String ?? ""

    private init() {
        if let value = Keychain.get(Self.key) {
            session = try? JSONDecoder().decode(V2Session.self, from: Data(value.utf8))
        }
    }

    func perform(_ operation: @escaping () async throws -> Void) {
        guard !busy else { return }
        busy = true
        problem = ""
        Task {
            defer { busy = false }
            do { try await operation() }
            catch { problem = error.localizedDescription }
        }
    }

    private func call(_ path: String, body: String? = nil, authenticated: Bool = true, get: Bool = false) async throws -> String {
        guard let base = URL(string: Self.origin), base.scheme == "https", base.host != nil, base.user == nil,
              base.password == nil, base.query == nil, base.fragment == nil, base.path.isEmpty else {
            throw AccountFailure(message: "帳號服務目前無法使用")
        }
        var request = URLRequest(url: base.appendingPathComponent("v1/accounts/" + path), timeoutInterval: 20)
        request.httpMethod = get ? "GET" : "POST"
        let initial = session?.token
        if authenticated {
            guard let initial else { throw URLError(.userAuthenticationRequired) }
            request.setValue(initial, forHTTPHeaderField: "X-Account-Token")
        }
        if let body {
            request.httpBody = Data(body.utf8)
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        let (data, response) = try await AccountTransport.session.data(for: request)
        guard initial == session?.token else { throw CancellationError() }
        guard let status = (response as? HTTPURLResponse)?.statusCode else { throw URLError(.badServerResponse) }
        let raw = String(decoding: data, as: UTF8.self)
        if !(200...299).contains(status) {
            if authenticated && status == 401 { try clear() }
            throw AccountFailure(message: api.error(status: Int32(status), raw: raw))
        }
        return raw
    }

    private func json(_ fields: [String: Any]) throws -> String {
        String(decoding: try JSONSerialization.data(withJSONObject: fields), as: UTF8.self)
    }

    private func clear() throws {
        session = nil
        friends = []
        devices = []
        ticket = ""
        recovery = ""
        guard Keychain.set("", for: Self.key), Keychain.get(Self.key) == nil else { throw URLError(.cannotWriteToFile) }
    }

    private func save(_ value: V2Session) throws {
        guard !value.token.isEmpty, !value.contact.isEmpty, !value.device.isEmpty,
              Keychain.set(String(decoding: try JSONEncoder().encode(value), as: UTF8.self), for: Self.key)
        else { throw URLError(.cannotWriteToFile) }
        session = value
    }

    func authenticate(year: Int32? = nil, month: Int32 = 0) async throws {
        if let year {
            let today = Calendar(identifier: .gregorian).dateComponents([.year, .month], from: Date())
            guard year >= 1900, year <= Int32(today.year!), (1...12).contains(month) else {
                throw AccountFailure(message: "目前無法建立帳號")
            }
            let defaults = UserDefaults.standard
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            let last = Int64(defaults.double(forKey: "v2.account.blocked"))
            if AccountAgeKt.lockoutActive(lastBlockedAt: KotlinLong(longLong: last), now: now, windowMs: 86400000) {
                throw AccountFailure(message: "這台裝置 24 小時內無法重新填寫出生年月。")
            }
            if AccountAgeKt.ageBracket(birthYear: year, birthMonth: month, nowYear: Int32(today.year!), nowMonth: Int32(today.month!), minAge: 13) == .tooyoung {
                defaults.set(Double(now), forKey: "v2.account.blocked")
                throw AccountFailure(message: "目前無法建立帳號")
            }
        }
        let challenge = try api.challenge(raw: await call(year == nil ? "login/begin" : "register/begin", authenticated: false))
        guard challenge.rpId == URL(string: Self.origin)?.host,
              let window = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
                .first(where: { $0.activationState == .foregroundActive })?.keyWindow else { throw URLError(.badServerResponse) }
        let presenter = AccountPasskeys(anchor: window)
        let credential = try await presenter.authorize(challenge, register: year != nil)
        if let year, let c = credential as? ASAuthorizationPlatformPublicKeyCredentialRegistration, let object = c.rawAttestationObject {
            let key = AccountPasskey(credentialId: c.credentialID.web64, attestationObject: object.web64, clientDataJson: c.rawClientDataJSON.web64)
            let body = AccountModelsKt.encodeAccountRegisterRequest(req: AccountRegisterRequest(birthYear: year, birthMonth: month, attestation: key))
            let result = try api.registration(raw: await call("register", body: body, authenticated: false))
            recovery = result.recoveryCode
            try save(V2Session(contact: result.contact, device: result.deviceId, token: result.deviceSecret))
        } else if year == nil, let c = credential as? ASAuthorizationPlatformPublicKeyCredentialAssertion {
            let assertion = AccountAssertion(credentialId: c.credentialID.web64, clientDataJson: c.rawClientDataJSON.web64,
                                             authenticatorData: c.rawAuthenticatorData.web64, signature: c.signature.web64)
            try await redeem("login/verify", body: AccountModelsKt.encodeAccountAssertion(value: assertion))
        } else { throw URLError(.cannotParseResponse) }
    }

    private func redeem(_ path: String, body: String) async throws {
        let value = try api.session(raw: await call(path, body: body, authenticated: false))
        try save(V2Session(contact: value.contact, device: value.deviceId, token: value.deviceSecret))
    }
    func recover(_ code: String) async throws {
        try await redeem("redeem", body: json(["code": code, "purpose": "recovery"]))
    }
    func reissue() async throws { recovery = try api.recovery(raw: await call("recovery-code")).recoveryCode }
    func logout() async throws {
        _ = try await call("logout")
        try clear()
    }
    func loadDevices() async throws { devices = try api.devices(raw: await call("devices", get: true)) }
    func revoke(_ id: String) async throws {
        _ = try await call("devices/revoke", body: json(["id": id]))
        if session?.device == id { try clear() } else { try await loadDevices() }
    }
    func loadFriends() async throws {
        let list = try api.friends(raw: await call("friends", get: true))
        guard list.contact == session?.contact else { throw URLError(.badServerResponse) }
        friends = list.friends
    }
    func invite() async throws { ticket = try api.invite(raw: await call("invites")).code }
    func accept(_ code: String) async throws {
        let accepted = try api.accept(raw: await call("invites/accept", body: json(["code": code])))
        if !friends.contains(accepted.friendContact) { friends.append(accepted.friendContact) }
    }
    func messages(peer: String, after: Int32, text: String? = nil, client: String? = nil) async throws -> [TalkMsg] {
        var body: [String: Any] = ["peer": peer, "after": after]
        if let text, let client { body["text"] = text; body["client"] = client }
        return try api.messages(raw: await call("dm", body: json(body)))
    }
}
