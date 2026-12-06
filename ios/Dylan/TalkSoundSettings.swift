import AVFoundation
import SwiftUI

struct TalkSoundSettings: View {
    static let chatKey = "talk_chat_chime"
    static let callKey = "talk_call_chime"
    static var ringtoneFile: String? {
        UserDefaults.standard.bool(forKey: callKey) ? "DylanCallChime.caf" : nil
    }

    @AppStorage(Self.callKey) private var callChime = false
    @AppStorage(Self.chatKey) private var chatChime = false
    @State private var preview: AVAudioPlayer?

    var body: some View {
        GlassCard {
            Picker("來電鈴聲".tr, selection: $callChime) {
                Text("預設".tr).tag(false)
                Text("大D".tr).tag(true)
            }.onChange(of: callChime) { _ in TalkCallKit.shared.updateRingtone() }
            Picker("訊息通知音".tr, selection: $chatChime) {
                Text("預設".tr).tag(false)
                Text("大D".tr).tag(true)
            }.onChange(of: chatChime) { _ in ChatNotifications.shared.upload() }
            HStack {
                Button("試聽來電鈴聲".tr) { play("DylanCallChime") }.disabled(!callChime)
                Spacer()
                Button("試聽訊息通知音".tr) { play("DylanChatChime") }.disabled(!chatChime)
            }.font(.bodySmall)
        }
        .onDisappear { preview?.stop() }
    }

    private func play(_ name: String) {
        guard let url = Bundle.main.url(forResource: name, withExtension: "caf") else { return }
        preview?.stop()
        preview = try? AVAudioPlayer(contentsOf: url)
        preview?.play()
    }
}
