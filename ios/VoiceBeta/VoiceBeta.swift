import AVFAudio
import SwiftUI

enum TestLanguage: String, CaseIterable, Identifiable {
    case chinese = "zh-TW", english = "en-US", korean = "ko-KR"

    var id: String { rawValue }

    var title: String {
        switch self {
        case .chinese: "中文"
        case .english: "English"
        case .korean: "한국어"
        }
    }

    var sample: String {
        switch self {
        case .chinese: "明天下午三點，請帶七本藍色筆記本。"
        case .english: "Tomorrow at three, bring seven blue notebooks."
        case .korean: "내일 오후 세 시에 파란 공책 일곱 권을 가져오세요."
        }
    }
}

enum VoiceMode: String, CaseIterable, Identifiable {
    case system = "已安裝系統音色"
    case synthetic = "合成測試聲線"
    case personal = "我的聲線"

    var id: String { rawValue }
}

@main
struct VoiceBetaApp: App {
    var body: some Scene {
        WindowGroup { VoiceBetaView() }
    }
}

struct VoiceBetaView: View {
    @State private var language = TestLanguage.chinese
    @State private var text = TestLanguage.chinese.sample
    @State private var mode = VoiceMode.system
    @State private var status = "選擇語言並輸入要朗讀的句子。"
    @State private var synthesizer = AVSpeechSynthesizer()
    @State private var player: AVAudioPlayer?
    @State private var generation = UUID()
    @State private var file: AVAudioFile?
    @State private var latest: URL?
    @State private var working = false

    var body: some View {
        NavigationStack {
            Form {
                Picker("語言", selection: $language) {
                    ForEach(TestLanguage.allCases) { Text($0.title).tag($0) }
                }
                Picker("聲線", selection: $mode) {
                    ForEach(VoiceMode.allCases) { Text($0.rawValue).tag($0) }
                }
                TextEditor(text: $text)
                    .frame(minHeight: 110)
                    .accessibilityLabel("要朗讀的文字")
                Button("帶入測試句") { text = language.sample }
                Button("系統音色試聽", action: play)
                    .disabled(mode != .system || text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                Button("產生系統語音音檔", action: generate)
                    .disabled(mode != .system || working || text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                if let latest {
                    Button("試聽最近結果") { playResult(latest) }
                    ShareLink(item: latest) { Text("分享最近結果") }
                }
                Button("停止", action: stop)
                if mode != .system {
                    Text("手機音色轉換引擎和聲線包尚未安裝。")
                }
                Text(status)
            }
            .navigationTitle("大D 語音內測")
            .onChange(of: language) { newLanguage in text = newLanguage.sample }
        }
    }

    private func stop() {
        generation = UUID()
        working = false
        synthesizer.stopSpeaking(at: .immediate)
        player?.stop()
        file = nil
        status = "已停止。"
    }

    private func generate() {
        guard let voice = AVSpeechSynthesisVoice(language: language.rawValue) else {
            status = "手機沒有這個語言可用的系統音色。"
            return
        }
        stop()
        let request = generation
        let output = FileManager.default.temporaryDirectory.appendingPathComponent("voice-\(request).caf")
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = voice
        working = true
        status = "正在產生系統語音音檔。"
        synthesizer.write(utterance) { buffer in
            guard let pcm = buffer as? AVAudioPCMBuffer else { return }
            DispatchQueue.main.async {
                guard generation == request, working else { return }
                do {
                    if pcm.frameLength == 0 {
                        let producedAudio = file != nil
                        file = nil
                        working = false
                        if producedAudio {
                            latest = output
                            status = "音檔已產生。"
                        } else {
                            status = "系統沒有回傳音訊。"
                        }
                        return
                    }
                    if file == nil {
                        file = try AVAudioFile(forWriting: output, settings: pcm.format.settings,
                                               commonFormat: pcm.format.commonFormat,
                                               interleaved: pcm.format.isInterleaved)
                    }
                    try file?.write(from: pcm)
                } catch {
                    stop()
                    status = "音檔產生失敗。"
                }
            }
        }
    }

    private func playResult(_ url: URL) {
        do {
            stop()
            let result = try AVAudioPlayer(contentsOf: url)
            guard result.play() else {
                status = "無法播放音檔。"
                return
            }
            player = result
            status = "正在播放最近結果。"
        } catch {
            status = "無法讀取最近的音檔。"
        }
    }

    private func play() {
        guard let voice = AVSpeechSynthesisVoice(language: language.rawValue) else {
            status = "手機沒有這個語言可用的系統音色。"
            return
        }
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = voice
        stop()
        synthesizer.speak(utterance)
        status = "已送出系統語音試聽。"
    }
}
