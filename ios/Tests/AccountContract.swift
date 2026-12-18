// Standalone iOS simulator smoke test. Link against the simulator TalkCore framework.
import Foundation
import TalkCore

@main
struct AccountContract {
    static func main() throws {
        let api = AppleAccount.shared
        let challenge = try api.challenge(raw: #"{"rp_id":"example.invalid","challenge":"YWJj"}"#)
        precondition(challenge.rpId == "example.invalid")
        let session = try api.session(raw: #"{"contact":"a","device_id":"test","device_secret":"fixture"}"#)
        precondition(session.contact == "a")
        let ticket = try api.invite(raw: #"{"code":"sample","expires_in":60}"#)
        precondition(ticket.expiresIn == 60)
        let accepted = try api.accept(raw: #"{"friend_contact":"b"}"#)
        let list = try api.friends(raw: #"{"contact":"a","friends":["b"]}"#)
        precondition(list.friends == [accepted.friendContact])
        let messages = try api.messages(raw: #"{"msgs":[{"seq":1,"from":"a","text":"甲"},{"seq":2,"from":"b","text":"乙"}]}"#)
        precondition(messages.map(\.seq) == [1, 2] && messages.last?.text == "乙")
        let devices = try api.devices(raw: #"{"devices":[{"id":"test","bound":"today"}]}"#)
        precondition(devices.first?.id == session.deviceId)
        let recovery = try api.recovery(raw: #"{"recovery_code":"fixture","recovery_days":30}"#)
        precondition(recovery.recoveryDays == 30)
        do {
            _ = try api.session(raw: "{}")
            fatalError("Malformed session accepted")
        } catch { print("Account contract passed, including malformed JSON boundary") }
    }
}
