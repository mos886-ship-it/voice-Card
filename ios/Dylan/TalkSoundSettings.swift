import AVFoundation
import SwiftUI

struct TalkSoundSettings: View {
    static let chatKey = "talk_chat_chime"
    /// 訊息通知音：沒設定過＝大D「汪」（內定，使用者 2026-12-08）；選過「預設」才用系統音
    static var chatChimeOn: Bool { UserDefaults.standard.object(forKey: chatKey) as? Bool ?? true }
    static let callKey = "talk_call_chime"
    static var ringtoneFile: String? {
        UserDefaults.standard.bool(forKey: callKey) ? "DylanCallChime.caf" : nil
    }

    @AppStorage(Self.callKey) private var callChime = false
    @AppStorage(Self.chatKey) private var chatChime = true
    @State private var preview: AVAudioPlayer?
    /// false：不包卡片（放在遠距對話設定的「通知」卡裡）
    var card = true

    var body: some View {
        if card { GlassCard { rows } } else { rows }
    }

    @ViewBuilder private var rows: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text("來電鈴聲".tr).font(.bodyMedium).foregroundStyle(Brand.text)
                Spacer()
                Picker("來電鈴聲".tr, selection: $callChime) {
                    Text("預設".tr).tag(false)
                    Text("大D".tr).tag(true)
                }.tint(Brand.cyan).onChange(of: callChime) { _ in TalkCallKit.shared.updateRingtone() }
            }
            HStack {
                Text("訊息通知音".tr).font(.bodyMedium).foregroundStyle(Brand.text)
                Spacer()
                Picker("訊息通知音".tr, selection: $chatChime) {
                    Text("系統預設".tr).tag(false)
                    Text("大D（汪）".tr).tag(true)
                }.tint(Brand.cyan).onChange(of: chatChime) { _ in ChatNotifications.shared.upload() }
            }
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
