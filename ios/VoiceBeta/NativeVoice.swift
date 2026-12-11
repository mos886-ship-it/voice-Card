import AVFAudio
import Foundation

final class NativeVoice: @unchecked Sendable {
    static let shared = NativeVoice()
    static let talker = "qwen-talker-0.6b-base-Q4_K_M.gguf"
    static let tokenizer = "qwen-tokenizer-12hz-Q4_K_M.gguf"
    static var documents: URL { URL.documentsDirectory }

    private let queue = DispatchQueue(label: "app.bluemagpie.voice.beta.native", qos: .userInitiated)
    private var context: OpaquePointer?

    private init() {}

    struct Failure: LocalizedError {
        let message: String
        var errorDescription: String? { message }
    }

    static func embedding(personal: Bool) -> URL {
        documents.appendingPathComponent(personal ? "personal.bin" : "synthetic.bin")
    }

    static var modelsPresent: Bool {
        [(talker, 628_905_056), (tokenizer, 254_974_752)].allSatisfy { name, bytes in
            size(of: documents.appendingPathComponent(name)) == bytes
        }
    }

    static func size(of url: URL) -> Int? {
        (try? url.resourceValues(forKeys: [.fileSizeKey]))?.fileSize
    }

    private func load() throws -> OpaquePointer {
        if let context { return context }
        guard Self.modelsPresent else { throw Failure(message: "缺少完整 GGUF 模型（共 883.9 MB）。") }
        guard let created = qwen3_tts_init() else { throw Failure(message: "無法建立本機引擎。") }
        guard qwen3_tts_load_models_with_name(created, Self.documents.path, Self.talker) == 0 else {
            let error = engineError(created)
            qwen3_tts_free(created)
            throw error
        }
        context = created
        return created
    }

    private func engineError(_ context: OpaquePointer) -> Failure {
        guard let detail = qwen3_tts_get_last_error(context) else {
            return Failure(message: "本機語音引擎未完成工作。")
        }
        defer { qwen3_tts_free_string(detail) }
        return Failure(message: String(cString: detail))
    }

    func generate(text: String, language: String, personal: Bool, output: URL) async throws {
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            queue.async {
                do {
                    try self.render(text: text, language: language, personal: personal, output: output)
                    continuation.resume()
                } catch {
                    continuation.resume(throwing: error)
                }
            }
        }
    }

    private func render(text: String, language: String, personal: Bool, output: URL) throws {
        let embedding = Self.embedding(personal: personal)
        guard Self.size(of: embedding) == 4096 else {
            throw Failure(message: "缺少 4,096 bytes 的 Qwen 聲線檔。")
        }
        let engine = try load()
        var params = qwen3_tts_params_t()
        params.n_threads = 4
        params.max_audio_tokens = 256
        params.temperature = 0.9
        params.top_p = 1
        params.top_k = 50
        params.repetition_penalty = 1.05
        params.language_id = ["zh-TW": 2055, "ko-KR": 2064][language] ?? 2050
        let result = qwen3_tts_synthesize_with_speaker_embedding(engine, text, embedding.path, params)
        defer { qwen3_tts_free_result(result) }
        guard result.success != 0, result.audio_len > 0, result.sample_rate > 0,
              let audio = result.audio,
              let format = AVAudioFormat(standardFormatWithSampleRate: Double(result.sample_rate), channels: 1),
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: UInt32(result.audio_len)),
              let channel = buffer.floatChannelData?[0] else {
            throw Failure(message: result.error_msg.map { String(cString: $0) } ?? "模型沒有產生音訊。")
        }
        buffer.frameLength = UInt32(result.audio_len)
        channel.update(from: audio, count: Int(result.audio_len))
        let file = try AVAudioFile(forWriting: output, settings: [
            AVFormatIDKey: kAudioFormatLinearPCM,
            AVSampleRateKey: Double(result.sample_rate),
            AVNumberOfChannelsKey: 1,
            AVLinearPCMBitDepthKey: 16
        ])
        try file.write(from: buffer)
    }
}
