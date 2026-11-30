import AVFoundation
import Foundation

/// 即時翻譯的「台語（經大D的主機）」（照 Android `HostTaigi.kt`）：手機的語音辨識沒有台語，所以自己收音、照停頓切句，
/// 一句一句送大D的主機（`POST /v1/asr`，Breeze-ASR-26）辨識成中文字，再照平常翻成對方的語言。
/// 限制（畫面上有說明）：每句要等主機，約 2～5 秒才出現；要連得到大D的主機；只能「說台語」，不能翻成台語；遠距對話暫時不能選。
@MainActor
final class HostTaigi: ObservableObject {
    static let shared = HostTaigi()
    static let tag = "nan-TW"
    nonisolated static let rate = 16_000.0

    nonisolated static func isHostLang(_ tag: String?) -> Bool {
        guard let t = tag?.lowercased() else { return false }
        return t == "nan" || t.hasPrefix("nan-")
    }

    enum Status { case checking, ready, notPaired, unreachable, notReady }
    @Published private(set) var status: Status = .checking
    private var checkedAt = Date.distantPast

    static func text(_ s: Status) -> String {
        switch s {
        case .checking: return "檢查中…".tr
        case .ready: return "可用".tr
        case .notPaired: return "沒有配對大D的主機".tr
        case .unreachable: return "連不到大D的主機".tr
        case .notReady: return "主機的台語模型還沒準備好".tr
        }
    }

    /// 問主機能不能用（30 秒內問過就不再問，除非 force）。
    func refresh(force: Bool = false) async {
        if !force, Date().timeIntervalSince(checkedAt) < 30, status != .checking { return }
        status = .checking
        guard LocalAI.configured, let u = URL(string: LocalAI.url + "/v1/asr") else { status = .notPaired; checkedAt = Date(); return }
        var r = URLRequest(url: u, timeoutInterval: 6)
        r.setValue("Bearer \(LocalAI.token)", forHTTPHeaderField: "Authorization")
        do {
            let (data, resp) = try await URLSession.shared.data(for: r)
            switch (resp as? HTTPURLResponse)?.statusCode ?? 0 {
            case 200:
                let j = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
                status = (j?["ready"] as? Bool) == true ? .ready : .notReady
            case 401, 403: status = .notPaired
            case 404: status = .notReady   // 舊主機沒有這個功能
            default: status = .unreachable
            }
        } catch { status = .unreachable }
        checkedAt = Date()
    }

    struct Failure: LocalizedError { let message: String; var errorDescription: String? { message } }

    /// 一句話（16 kHz 單聲道）→ 主機辨識的文字；失敗丟 Failure（訊息已是介面文字）。
    func recognize(_ pcm: [Int16]) async throws -> String {
        guard LocalAI.configured, let u = URL(string: LocalAI.url + "/v1/asr") else { status = .notPaired; throw Failure(message: "沒有配對大D的主機".tr) }
        var r = URLRequest(url: u, timeoutInterval: 30)
        r.httpMethod = "POST"
        r.setValue("Bearer \(LocalAI.token)", forHTTPHeaderField: "Authorization")
        r.setValue("nan", forHTTPHeaderField: "X-Lang")
        r.setValue("audio/wav", forHTTPHeaderField: "Content-Type")
        r.httpBody = Self.wav(pcm)
        let data: Data, resp: URLResponse
        do { (data, resp) = try await URLSession.shared.data(for: r) } catch {
            status = .unreachable
            throw Failure(message: "連不到大D的主機".tr)
        }
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let j = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
        guard code == 200 else {
            switch code { case 401, 403: status = .notPaired; case 404, 503: status = .notReady; default: break }
            throw Failure(message: (j?["error"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "大D的主機辨識失敗（{0}）".trf(code))
        }
        status = .ready
        return ((j?["text"] as? String) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    }

    nonisolated static func wav(_ pcm: [Int16]) -> Data {
        var d = Data(capacity: 44 + pcm.count * 2)
        func i32(_ v: UInt32) { withUnsafeBytes(of: v.littleEndian) { d.append(contentsOf: $0) } }
        func i16(_ v: UInt16) { withUnsafeBytes(of: v.littleEndian) { d.append(contentsOf: $0) } }
        let n = UInt32(pcm.count * 2), r = UInt32(rate)
        d.append(contentsOf: Array("RIFF".utf8)); i32(36 + n); d.append(contentsOf: Array("WAVE".utf8))
        d.append(contentsOf: Array("fmt ".utf8)); i32(16); i16(1); i16(1); i32(r); i32(r * 2); i16(2); i16(16)
        d.append(contentsOf: Array("data".utf8)); i32(n)
        pcm.withUnsafeBufferPointer { p in p.forEach { i16(UInt16(bitPattern: $0)) } }
        return d
    }

    /// 照停頓切句：音量超過門檻（依背景噪音自動調）算在說話；說話後安靜 0.7 秒就是一句；
    /// 一句最長 15 秒、太短（< 0.4 秒）不算；保留開口前 0.3 秒。音訊執行緒呼叫 push，onSentence 也在那個執行緒。
    final class Segmenter: @unchecked Sendable {
        private let onSentence: ([Int16]) -> Void
        private var buf: [Int16] = []
        private var noise = 300.0
        private var speaking = false
        private var quiet = 0
        private var pre: [Int16] = []
        private let lock = NSLock()
        private var converter: AVAudioConverter?
        private let outFormat = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: HostTaigi.rate, channels: 1, interleaved: false)!

        init(onSentence: @escaping ([Int16]) -> Void) { self.onSentence = onSentence }

        /// 麥克風的聲音（任何取樣率）→ 16 kHz 單聲道 → 切句。
        func push(_ buffer: AVAudioPCMBuffer) {
            lock.lock(); defer { lock.unlock() }
            if converter == nil || converter?.inputFormat != buffer.format { converter = AVAudioConverter(from: buffer.format, to: outFormat) }
            guard let conv = converter else { return }
            let cap = AVAudioFrameCount(Double(buffer.frameLength) * HostTaigi.rate / buffer.format.sampleRate) + 32
            guard let out = AVAudioPCMBuffer(pcmFormat: outFormat, frameCapacity: cap) else { return }
            var fed = false
            _ = conv.convert(to: out, error: nil) { _, status in
                if fed { status.pointee = .noDataNow; return nil }
                fed = true; status.pointee = .haveData; return buffer
            }
            guard let ch = out.int16ChannelData, out.frameLength > 0 else { return }
            take(Array(UnsafeBufferPointer(start: ch[0], count: Int(out.frameLength))))
        }

        private func take(_ chunk: [Int16]) {
            var sum = 0.0
            for v in chunk { sum += Double(v) * Double(v) }
            let rms = (sum / Double(chunk.count)).squareRoot()
            if !speaking { noise = noise * 0.95 + rms * 0.05 }
            let loud = rms > max(500, noise * 3)
            let r = Int(HostTaigi.rate)
            if !speaking {
                pre = Array((pre + chunk).suffix(r * 3 / 10))
                if loud { speaking = true; buf = pre; quiet = 0 }
                return
            }
            buf += chunk
            quiet = loud ? 0 : quiet + chunk.count
            if quiet >= r * 7 / 10 || buf.count >= r * 15 { flushLocked() }
        }

        /// 停止時：還在說的那句也送出。
        func flush() { lock.lock(); defer { lock.unlock() }; flushLocked() }

        private func flushLocked() {
            guard speaking else { return }
            speaking = false
            let out = Array(buf.prefix(max(0, buf.count - min(quiet, buf.count))))
            buf = []; quiet = 0; pre = []
            if out.count >= Int(HostTaigi.rate) * 4 / 10 { onSentence(out) }
        }
    }
}
