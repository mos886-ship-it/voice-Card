import AVFoundation
import AudioToolbox
import WebRTC

/// 視訊通話的音訊裝置（給 WebRTC 用的 RTCAudioDevice）：自己開 VoiceProcessingIO（回音消除跟 WebRTC 內建的一樣），
/// 麥克風的 PCM 交給 WebRTC 之外，同一份也交給視訊字幕的語音辨識（Android 1.1.443：不另開一個跟通話搶麥克風的 session）。
/// 只有加入視訊時（`setEnabled(true)`）才真的開音訊；預協商的直連不會動到麥克風（取代原本 RTCAudioSession.isAudioEnabled）。
/// 格式固定 48 kHz、單聲道、16-bit。
final class VideoAudioDevice: NSObject, RTCAudioDevice {
    static let shared = VideoAudioDevice()
    static let rate: Double = 48_000

    private let lock = NSLock()
    /// 開關音訊單元一次只做一個（WebRTC 的執行緒和主執行緒都會叫）
    private let ops = NSRecursiveLock()
    private var delegate: RTCAudioDeviceDelegate?
    private var unit: AudioUnit?
    private var enabled = false
    private var playoutInitialized = false, recordingInitialized = false
    private var wantPlay = false, wantRecord = false
    private var running = false
    private var buffer: UnsafeMutablePointer<Int16>
    private static let maxFrames = 4_096
    /// 字幕的收音（在音訊執行緒呼叫，要很快）
    private var tap: ((UnsafePointer<Int16>, Int) -> Void)?
    /// 字幕防回音（Android 1.1.444）：每段時間的「麥克風有聲」「對方正在播」「麥克風明顯比喇叭大」次數
    private var stats = EchoStats()
    private var playLevel: Double = 0

    struct EchoStats { var voiced = 0, clear = 0, far = 0 }

    override init() {
        buffer = .allocate(capacity: Self.maxFrames)
        super.init()
        let center = NotificationCenter.default
        center.addObserver(self, selector: #selector(interrupted(_:)), name: AVAudioSession.interruptionNotification, object: nil)
        center.addObserver(self, selector: #selector(routeChanged(_:)), name: AVAudioSession.routeChangeNotification, object: nil)
        center.addObserver(self, selector: #selector(mediaReset(_:)), name: AVAudioSession.mediaServicesWereResetNotification, object: nil)
    }

    // MARK: App 這邊

    /// 加入視訊＝true、離開＝false
    func setEnabled(_ on: Bool) {
        lock.lock(); enabled = on; lock.unlock()
        update()
    }

    func setTap(_ tap: ((UnsafePointer<Int16>, Int) -> Void)?) {
        lock.lock(); self.tap = tap; stats = EchoStats(); lock.unlock()
    }

    /// 取出從上次到現在的統計並歸零（字幕一句結束時用）
    func takeEchoStats() -> EchoStats {
        lock.lock(); defer { stats = EchoStats(); lock.unlock() }
        return stats
    }

    static let voicedLevel = 250.0, farLevel = 300.0

    private static func rms(_ p: UnsafePointer<Int16>, _ n: Int) -> Double {
        guard n > 0 else { return 0 }
        var sum = 0.0
        for i in 0..<n { let v = Double(p[i]); sum += v * v }
        return (sum / Double(n)).squareRoot()
    }

    // MARK: RTCAudioDevice

    var deviceInputSampleRate: Double { Self.rate }
    var inputIOBufferDuration: TimeInterval { AVAudioSession.sharedInstance().ioBufferDuration }
    var inputNumberOfChannels: Int { 1 }
    var inputLatency: TimeInterval { AVAudioSession.sharedInstance().inputLatency }
    var deviceOutputSampleRate: Double { Self.rate }
    var outputIOBufferDuration: TimeInterval { AVAudioSession.sharedInstance().ioBufferDuration }
    var outputNumberOfChannels: Int { 1 }
    var outputLatency: TimeInterval { AVAudioSession.sharedInstance().outputLatency }

    var isInitialized: Bool { lock.lock(); defer { lock.unlock() }; return delegate != nil }

    func initialize(with delegate: RTCAudioDeviceDelegate) -> Bool {
        lock.lock(); self.delegate = delegate; lock.unlock()
        return true
    }

    func terminateDevice() -> Bool {
        lock.lock()
        wantPlay = false; wantRecord = false; playoutInitialized = false; recordingInitialized = false
        lock.unlock()
        update()
        lock.lock(); delegate = nil; lock.unlock()
        return true
    }

    var isPlayoutInitialized: Bool { lock.lock(); defer { lock.unlock() }; return playoutInitialized }
    func initializePlayout() -> Bool { lock.lock(); playoutInitialized = true; lock.unlock(); return true }
    var isPlaying: Bool { lock.lock(); defer { lock.unlock() }; return wantPlay }
    func startPlayout() -> Bool { lock.lock(); wantPlay = true; lock.unlock(); update(); return true }
    func stopPlayout() -> Bool { lock.lock(); wantPlay = false; lock.unlock(); update(); return true }

    var isRecordingInitialized: Bool { lock.lock(); defer { lock.unlock() }; return recordingInitialized }
    func initializeRecording() -> Bool { lock.lock(); recordingInitialized = true; lock.unlock(); return true }
    var isRecording: Bool { lock.lock(); defer { lock.unlock() }; return wantRecord }
    func startRecording() -> Bool { lock.lock(); wantRecord = true; lock.unlock(); update(); return true }
    func stopRecording() -> Bool { lock.lock(); wantRecord = false; lock.unlock(); update(); return true }

    // MARK: 開關音訊單元

    private func update() {
        ops.lock(); defer { ops.unlock() }
        lock.lock()
        let need = enabled && (wantPlay || wantRecord) && delegate != nil
        let isRunning = running
        lock.unlock()
        if need && !isRunning { start() } else if !need && isRunning { stop() }
    }

    private func start() {
        if unit == nil { unit = makeUnit() }
        guard let unit else { DirectLog.log("video audio: unit setup failed"); return }
        let status = AudioOutputUnitStart(unit)
        lock.lock(); running = status == noErr; let d = delegate; lock.unlock()
        DirectLog.log("video audio: start \(status == noErr ? "ok" : "failed \(status)")")
        d?.dispatchAsync { d?.notifyAudioInputParametersChange(); d?.notifyAudioOutputParametersChange() }
    }

    private func stop() {
        if let unit { AudioOutputUnitStop(unit) }
        lock.lock(); running = false; lock.unlock()
        DirectLog.log("video audio: stop")
    }

    private func dispose() {
        stop()
        if let unit { AudioUnitUninitialize(unit); AudioComponentInstanceDispose(unit) }
        unit = nil
    }

    private func makeUnit() -> AudioUnit? {
        var desc = AudioComponentDescription(componentType: kAudioUnitType_Output, componentSubType: kAudioUnitSubType_VoiceProcessingIO,
                                             componentManufacturer: kAudioUnitManufacturer_Apple, componentFlags: 0, componentFlagsMask: 0)
        guard let component = AudioComponentFindNext(nil, &desc) else { return nil }
        var made: AudioUnit?
        guard AudioComponentInstanceNew(component, &made) == noErr, let au = made else { return nil }
        var one: UInt32 = 1
        let size32 = UInt32(MemoryLayout<UInt32>.size)
        AudioUnitSetProperty(au, kAudioOutputUnitProperty_EnableIO, kAudioUnitScope_Input, 1, &one, size32)
        AudioUnitSetProperty(au, kAudioOutputUnitProperty_EnableIO, kAudioUnitScope_Output, 0, &one, size32)
        var format = AudioStreamBasicDescription(mSampleRate: Self.rate, mFormatID: kAudioFormatLinearPCM,
                                                 mFormatFlags: kLinearPCMFormatFlagIsSignedInteger | kLinearPCMFormatFlagIsPacked,
                                                 mBytesPerPacket: 2, mFramesPerPacket: 1, mBytesPerFrame: 2, mChannelsPerFrame: 1,
                                                 mBitsPerChannel: 16, mReserved: 0)
        let fsize = UInt32(MemoryLayout<AudioStreamBasicDescription>.size)
        AudioUnitSetProperty(au, kAudioUnitProperty_StreamFormat, kAudioUnitScope_Output, 1, &format, fsize)
        AudioUnitSetProperty(au, kAudioUnitProperty_StreamFormat, kAudioUnitScope_Input, 0, &format, fsize)
        let me = Unmanaged.passUnretained(self).toOpaque()
        var input = AURenderCallbackStruct(inputProc: { ref, flags, ts, bus, frames, _ in
            Unmanaged<VideoAudioDevice>.fromOpaque(ref).takeUnretainedValue().recorded(flags, ts, bus, frames)
        }, inputProcRefCon: me)
        AudioUnitSetProperty(au, kAudioOutputUnitProperty_SetInputCallback, kAudioUnitScope_Global, 1, &input, UInt32(MemoryLayout<AURenderCallbackStruct>.size))
        var render = AURenderCallbackStruct(inputProc: { ref, flags, ts, bus, frames, data in
            Unmanaged<VideoAudioDevice>.fromOpaque(ref).takeUnretainedValue().playout(flags, ts, bus, frames, data)
        }, inputProcRefCon: me)
        AudioUnitSetProperty(au, kAudioUnitProperty_SetRenderCallback, kAudioUnitScope_Input, 0, &render, UInt32(MemoryLayout<AURenderCallbackStruct>.size))
        guard AudioUnitInitialize(au) == noErr else { AudioComponentInstanceDispose(au); return nil }
        return au
    }

    // MARK: 音訊執行緒

    private func recorded(_ flags: UnsafeMutablePointer<AudioUnitRenderActionFlags>, _ ts: UnsafePointer<AudioTimeStamp>,
                          _ bus: UInt32, _ frames: UInt32) -> OSStatus {
        guard let unit, Int(frames) <= Self.maxFrames else { return noErr }
        var list = AudioBufferList(mNumberBuffers: 1, mBuffers: AudioBuffer(mNumberChannels: 1, mDataByteSize: frames * 2,
                                                                            mData: UnsafeMutableRawPointer(buffer)))
        let status = AudioUnitRender(unit, flags, ts, bus, frames, &list)
        guard status == noErr else { return status }
        // VPIO 處理過（已消回音）的麥克風聲音：同一份給 WebRTC 和字幕
        let mic = Self.rms(UnsafePointer(buffer), Int(frames))
        lock.lock()
        let d = delegate, record = wantRecord, tap = self.tap
        if tap != nil {
            let farOn = playLevel > Self.farLevel
            if farOn { stats.far += 1 }
            if mic > Self.voicedLevel {
                stats.voiced += 1
                if !farOn || mic > playLevel * 0.5 { stats.clear += 1 }
            }
        }
        lock.unlock()
        if record, let d { _ = d.deliverRecordedData(flags, ts, Int(bus), frames, &list, nil, nil) }
        tap?(UnsafePointer(buffer), Int(frames))
        return noErr
    }

    private func playout(_ flags: UnsafeMutablePointer<AudioUnitRenderActionFlags>, _ ts: UnsafePointer<AudioTimeStamp>,
                         _ bus: UInt32, _ frames: UInt32, _ data: UnsafeMutablePointer<AudioBufferList>?) -> OSStatus {
        guard let data else { return noErr }
        lock.lock(); let d = delegate, play = wantPlay; lock.unlock()
        if play, let d {
            let status = d.getPlayoutData(flags, ts, Int(bus), frames, data)
            let list = UnsafeMutableAudioBufferListPointer(data)
            if let p = list.first?.mData {
                let level = Self.rms(p.assumingMemoryBound(to: Int16.self), Int(frames))
                // 對方聲音會留在房間一下：上升立刻跟、下降慢慢退
                lock.lock(); playLevel = max(level, playLevel * 0.85); lock.unlock()
            }
            return status
        }
        lock.lock(); playLevel = 0; lock.unlock()
        for b in UnsafeMutableAudioBufferListPointer(data) { if let p = b.mData { memset(p, 0, Int(b.mDataByteSize)) } }
        return noErr
    }

    // MARK: 系統事件

    @objc private func interrupted(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
              let type = AVAudioSession.InterruptionType(rawValue: raw) else { return }
        lock.lock(); let d = delegate; lock.unlock()
        if type == .began {
            DirectLog.log("video audio: interrupted")
            ops.lock(); stop(); ops.unlock()
            d?.dispatchAsync { d?.notifyAudioInputInterrupted(); d?.notifyAudioOutputInterrupted() }
        } else {
            try? AVAudioSession.sharedInstance().setActive(true)
            update()
        }
    }

    @objc private func routeChanged(_ note: Notification) {
        lock.lock(); let d = delegate, isRunning = running; lock.unlock()
        guard isRunning else { return }
        d?.dispatchAsync { d?.notifyAudioInputParametersChange(); d?.notifyAudioOutputParametersChange() }
    }

    @objc private func mediaReset(_ note: Notification) {
        DirectLog.log("video audio: media services reset")
        ops.lock(); dispose(); ops.unlock()
        update()
    }
}
