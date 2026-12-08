import AVFoundation
import AVKit
import SwiftUI
import TalkCore

/// 收音、聲音用哪個裝置（iOS 這邊；照 Android `AudioRoutes.kt`、交接/HANDOFF.md「聲音裝置：收音、聲音隨時切換」）。
/// 要用哪一個的判斷在 talkcore `AudioRoute`；這裡只列出連著的裝置、記住使用者點的、真的去切換。
///
/// iOS 的限制：
/// - 輸出不能列出「所有」連著的裝置，只看得到現在這條路（currentRoute）＋手機喇叭／聽筒；
///   藍牙輸出也不能用程式指定 → 面板的聲音那排放系統的 AVRoutePickerView。
/// - 選了收音麥克風（非藍牙）：category 拿掉 `.allowBluetooth`（HFP）只留 `.allowBluetoothA2DP`，藍牙才不會搶麥克風。
/// - 手錶（Apple Watch）錄音另有入口，這裡不列手錶。
@MainActor
final class AudioRoutes: ObservableObject {
    static let shared = AudioRoutes()
    static let text = AppTalkText()

    private static let kIn = "audio_in", kOut = "audio_out", kMigrated = "audio_route_migrated"

    @Published private(set) var scene: AudioScene = .read
    @Published private(set) var choice = AudioChoice(input: nil, output: nil, inputMissing: false, outputMissing: false)
    @Published private(set) var inputs: [AudioDev] = []
    @Published private(set) var outputs: [AudioDev] = []
    /// 一次性的提示（已切到…、選的沒連著…）。
    @Published var notice: String?
    /// 剛連上、要問「改用…收音嗎？」的藍牙麥克風。
    @Published var ask: AudioDev?

    /// 換了裝置要重新套用的功能（錄音、翻譯、通話）。
    private var listeners: [String: () -> Void] = [:]
    private var ports: [String: AVAudioSessionPortDescription] = [:]
    private var lastNotice: String?
    private var observer: NSObjectProtocol?

    private init() {
        observer = NotificationCenter.default.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { _ in
            Task { @MainActor in AudioRoutes.shared.changed() }
        }
        refresh()
    }

    func listen(_ id: String, _ f: @escaping () -> Void) { listeners[id] = f }
    func unlisten(_ id: String) { listeners[id] = nil }

    // MARK: 選擇（存在手機裡）

    var pick: AudioPick {
        let d = UserDefaults.standard
        if !d.bool(forKey: Self.kMigrated) {
            // 舊版設定「車上・藍牙」→ 任何藍牙麥克風
            d.set(true, forKey: Self.kMigrated)
            if d.string(forKey: CarMode.micKey) == "car" { d.set(AudioRoute.shared.ANY_BLUETOOTH, forKey: Self.kIn) }
        }
        return AudioPick(input: d.string(forKey: Self.kIn), output: d.string(forKey: Self.kOut))
    }

    private func save(_ p: AudioPick) {
        let d = UserDefaults.standard
        if let v = p.input { d.set(v, forKey: Self.kIn) } else { d.removeObject(forKey: Self.kIn) }
        if let v = p.output { d.set(v, forKey: Self.kOut) } else { d.removeObject(forKey: Self.kOut) }
    }

    /// 使用者在面板點了裝置（dev = nil → 那一邊改回自動）。
    func select(isInput: Bool, _ dev: AudioDev?) {
        save(AudioRoute.shared.select(scene: activeScene, pick: pick, isInput: isInput, dev: dev))
        ask = nil
        refresh()
        applyNow()
    }

    // MARK: 裝置清單

    private static func kind(_ t: AVAudioSession.Port) -> AudioKind? {
        switch t {
        case .builtInMic, .builtInSpeaker: return .phone
        case .builtInReceiver: return .earpiece
        case .headsetMic, .headphones, .lineIn, .lineOut: return .wired
        case .usbAudio: return .usb
        case .bluetoothHFP, .bluetoothA2DP, .carAudio: return .bluetooth
        case .bluetoothLE: return .hearingAid
        default: return nil
        }
    }

    private static func dev(_ p: AVAudioSessionPortDescription) -> AudioDev? {
        guard let k = kind(p.portType) else { return nil }
        return AudioDev(kind: k, name: (k == .phone || k == .earpiece) ? "" : p.portName)
    }

    private func snapshot() -> (inputs: [AudioDev], outputs: [AudioDev]) {
        let s = AVAudioSession.sharedInstance()
        var ins: [AudioDev] = [], outs: [AudioDev] = []
        ports = [:]
        for p in s.availableInputs ?? [] {
            guard let d = Self.dev(p), !ins.contains(where: { $0.key == d.key }) else { continue }
            ins.append(d); ports[d.key] = p
        }
        // 輸出：現在這條路上的＋手機喇叭（iPhone 另有聽筒）＋藍牙麥克風那副耳機（同名）
        for p in s.currentRoute.outputs {
            if let d = Self.dev(p), !outs.contains(where: { $0.key == d.key }) { outs.append(d) }
        }
        for d in ins where d.kind == .bluetooth && !outs.contains(where: { $0.key == d.key }) { outs.append(d) }
        if !outs.contains(where: { $0.kind == .phone }) { outs.append(AudioDev(kind: .phone, name: "")) }
        if UIDevice.current.userInterfaceIdiom == .phone, !outs.contains(where: { $0.kind == .earpiece }) {
            outs.append(AudioDev(kind: .earpiece, name: ""))
        }
        return (ins, outs)
    }

    /// 現在在用聲音的是哪個功能（面板要照它的規則）。
    var activeScene: AudioScene {
        if RemoteTalk.shared.room != nil { return .call }
        if PhoneRecorder.shared.isRecording { return .record }
        if LiveCaptions.shared.running { return .translate }
        return .read
    }

    func choose(_ scene: AudioScene? = nil) -> AudioChoice {
        let snap = snapshot()
        return AudioRoute.shared.choose(scene: scene ?? activeScene, inputs: snap.inputs, outputs: snap.outputs, pick: pick)
    }

    /// 重新看一次（開面板、開始錄音或翻譯時也叫）。
    func refresh(announce: Bool = false) {
        let sc = activeScene
        let snap = snapshot()
        let c = AudioRoute.shared.choose(scene: sc, inputs: snap.inputs, outputs: snap.outputs, pick: pick)
        scene = sc
        inputs = AudioRoute.shared.inputsFor(scene: sc, inputs: snap.inputs)
        outputs = AudioRoute.shared.outputsFor(scene: sc, outputs: snap.outputs, inputs: snap.inputs)
        choice = c
        if announce, sc != .read, let n = AudioRoute.shared.fallbackNote(c: c, text: Self.text), n != lastNotice {
            notice = n
        }
        lastNotice = AudioRoute.shared.fallbackNote(c: c, text: Self.text)
    }

    /// 插拔：看新連上的要不要提示或問。
    private func changed() {
        let beforeIn = inputs, beforeOut = outputs, before = choice
        refresh(announce: true)
        guard scene != .read, !(beforeIn.isEmpty && beforeOut.isEmpty) else { return }
        for d in inputs where !beforeIn.contains(where: { $0.key == d.key }) {
            switch AudioRoute.shared.reactToNew(scene: scene, added: d, isInput: true, before: before, after: choice) {
            case .switched: notice = "收音已切換至 {0}".trf(AudioRoute.shared.label(d: d, isInput: true, text: Self.text))
            case .ask: ask = d
            default: break
            }
        }
        for d in outputs where !beforeOut.contains(where: { $0.key == d.key }) {
            if AudioRoute.shared.reactToNew(scene: scene, added: d, isInput: false, before: before, after: choice) == .switched {
                notice = "聲音已切換至 {0}".trf(AudioRoute.shared.label(d: d, isInput: false, text: Self.text))
            }
        }
        if let a = ask, !inputs.contains(where: { $0.key == a.key }) { ask = nil }
        if before.input?.key != choice.input?.key || before.output?.key != choice.output?.key { applyNow() }
    }

    private func applyNow() {
        for f in listeners.values { f() }
    }

    // MARK: 套用到 AVAudioSession

    /// 錄音、翻譯、通話開始前（和用到一半換了）呼叫：設 category、偏好的麥克風、喇叭或聽筒。
    /// call = 遠距通話（voiceChat）；回傳記錄用的麥克風代碼（phone、usb:名、wired:名、car:名:取樣率）。
    @discardableResult
    func apply(_ scene: AudioScene, mode: AVAudioSession.Mode = .default) throws -> String {
        let s = AVAudioSession.sharedInstance()
        // 先用允許藍牙通話（HFP）的設定列一次，才看得到藍牙麥克風
        try s.setCategory(.playAndRecord, mode: mode, options: [.allowBluetooth, .allowBluetoothA2DP, .defaultToSpeaker])
        let c = choose(scene)
        let btIn = c.input?.kind == .bluetooth
        // 沒選藍牙麥克風：拿掉 HFP 只留 A2DP，藍牙耳機才不會把麥克風搶走（通話照舊用 HFP）
        var opts: AVAudioSession.CategoryOptions = [.allowBluetoothA2DP]
        if btIn || scene == .call { opts.insert(.allowBluetooth) }
        if c.output?.kind != .earpiece { opts.insert(.defaultToSpeaker) }
        try s.setCategory(.playAndRecord, mode: mode, options: opts)
        try s.setActive(true)
        if let d = c.input, let p = ports[d.key] ?? (s.availableInputs ?? []).first(where: { Self.dev($0)?.key == d.key }) {
            try? s.setPreferredInput(p)
        } else {
            try? s.setPreferredInput(nil)
        }
        switch c.output?.kind {
        case .phone?: try? s.overrideOutputAudioPort(.speaker)
        default: try? s.overrideOutputAudioPort(.none)
        }
        refresh()
        return Self.code(c.input, rate: s.sampleRate)
    }

    /// 報告「基本資料」用的麥克風代碼（跟 Android 一樣）。
    static func code(_ d: AudioDev?, rate: Double) -> String {
        guard let d else { return "phone" }
        switch d.kind {
        case .usb: return "usb:" + d.name
        case .wired: return "wired:" + d.name
        case .bluetooth: return "car:\(d.name):\(Int(rate))"
        default: return "phone"
        }
    }
}

// MARK: - 畫面

/// 「聲音裝置」按鈕：一行字寫現在用的收音和聲音（🎤 收音麥克風 · 🔊 AirPods），點開是選裝置的面板。
/// 錄音卡、即時翻譯、通話、設定都放同一顆；剛連上藍牙麥克風會在按鈕下面問「要改用…收音嗎？」。
struct AudioRouteButton: View {
    @ObservedObject private var routes = AudioRoutes.shared
    @State private var open = false

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Button {
                routes.refresh(); open = true
            } label: {
                HStack(spacing: 4) {
                    Text(AudioRoute.shared.summary(c: routes.choice, text: AudioRoutes.text))
                        .font(.labelLarge).foregroundStyle(Brand.text).lineLimit(1).truncationMode(.middle)
                    Text("▾").font(.labelLarge).foregroundStyle(Brand.textMuted)
                }
                .padding(.horizontal, 12).padding(.vertical, 7)
                .background(Capsule().fill(Brand.surface))
                .overlay(Capsule().stroke(Brand.outline, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("聲音裝置".tr)
            if let dev = routes.ask {
                HStack(spacing: 6) {
                    Text("要改用{0}收音嗎？".trf(AudioRoute.shared.label(d: dev, isInput: true, text: AudioRoutes.text)))
                        .font(.bodySmall).foregroundStyle(Brand.textMuted)
                    Button("改用".tr) { routes.select(isInput: true, dev) }.font(.labelLarge).tint(Brand.cyan)
                    Button("不用".tr) { routes.ask = nil }.font(.labelLarge).tint(Brand.textMuted)
                }
            }
            if let n = routes.notice {
                Text(n).font(.bodySmall).foregroundStyle(Brand.cyan)
                    .task { try? await Task.sleep(nanoseconds: 3_000_000_000); if routes.notice == n { routes.notice = nil } }
            }
        }
        .onAppear { routes.refresh() }
        .sheet(isPresented: $open) { AudioRoutePanel() }
    }
}

/// 選裝置的面板：兩排，收音、聲音；只列現在連著的，點一下就切（用到一半也可以）。
struct AudioRoutePanel: View {
    @ObservedObject private var routes = AudioRoutes.shared
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    Text(hint).font(.bodySmall).foregroundStyle(Brand.textMuted)
                    section("收音".tr, routes.inputs, routes.choice.input, routes.pick.input, true).padding(.top, 16)
                    section("聲音".tr, routes.outputs, routes.choice.output, routes.pick.output, false).padding(.top, 14)
                    HStack(spacing: 8) {
                        RoutePicker().frame(width: 28, height: 28)
                        Text("其他藍牙或 AirPlay 裝置".tr).font(.bodySmall).foregroundStyle(Brand.textMuted)
                    }
                    .padding(.top, 10)
                    if routes.choice.btCall {
                        Text("藍牙耳機的麥克風是電話音質（較不清楚），聲音也會從同一副耳機出來；音樂會暫停。".tr)
                            .font(.bodySmall).foregroundStyle(Brand.warning).padding(.top, 12)
                    }
                }
                .padding(20)
            }
            .navigationTitle("聲音裝置".tr)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成".tr) { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
        .onAppear {
            // 沒在用麥克風時，切到能收音、允許藍牙的設定才列得出藍牙麥克風（不啟用、不影響播放）
            if routes.scene == .read {
                try? AVAudioSession.sharedInstance().setCategory(.playAndRecord, mode: .default,
                                                                 options: [.allowBluetooth, .allowBluetoothA2DP, .defaultToSpeaker])
            }
            routes.refresh()
        }
    }

    private var hint: String {
        switch routes.scene {
        case .record: return "錄音中：點一下就換，錄音不會中斷".tr
        case .translate: return "翻譯中：點一下就換".tr
        case .call: return "通話中：藍牙耳機會同時當麥克風和聲音；藍牙喇叭只能播放，通話不能用".tr
        default: return "錄音、翻譯、通話都用這組；沒連著時自動改用手機".tr
        }
    }

    private func section(_ title: String, _ devs: [AudioDev], _ used: AudioDev?, _ picked: String?, _ isInput: Bool) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text((isInput ? "🎤 " : "🔊 ") + title).font(.titleSmall).foregroundStyle(Brand.text)
            ChipFlow(spacing: 8) {
                chip("自動".tr, picked == nil) { if picked != nil { routes.select(isInput: isInput, nil) } }
                // 點過、但現在沒連著的：留一顆實心的「（沒連著）」，知道自己選過什麼；連上就會自動用它
                if let p = picked, !devs.contains(where: { AudioRoute.shared.matches(saved: p, d: $0) }),
                   let ghost = Self.ghost(p) {
                    chip(AudioRoute.shared.label(d: ghost, isInput: isInput, text: AudioRoutes.text) + "（" + "沒連著".tr + "）", true) {}
                }
                ForEach(devs, id: \.key) { d in
                    // 實心 = 使用者點的；✓ = 自動挑的（或點的那個沒連著、暫時改用的）
                    let on = picked.map { AudioRoute.shared.matches(saved: $0, d: d) } == true && used?.key == d.key
                    chip(AudioRoute.shared.label(d: d, isInput: isInput, text: AudioRoutes.text) + (!on && used?.key == d.key ? " ✓" : ""), on) {
                        routes.select(isInput: isInput, d)
                    }
                }
            }
        }
    }

    private static func ghost(_ key: String) -> AudioDev? {
        let parts = key.split(separator: ":", maxSplits: 1).map(String.init)
        guard let k = AudioKind.entries.first(where: { $0.name.lowercased() == parts.first }) else { return nil }
        let name = parts.count > 1 ? parts[1] : ""
        return AudioDev(kind: k, name: name == "*" ? "" : name)
    }

    private func chip(_ text: String, _ on: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(text).font(.labelLarge).foregroundStyle(on ? Color.white : Brand.text)
                .padding(.horizontal, 12).padding(.vertical, 8)
                .background(Capsule().fill(on ? Brand.cyan : Brand.surface))
                .overlay(Capsule().stroke(on ? Brand.cyan : Brand.outline, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }
}

/// 系統的輸出選擇（藍牙、AirPlay）：iOS 不能用程式指定藍牙輸出。
private struct RoutePicker: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let v = AVRoutePickerView()
        v.tintColor = UIColor(Brand.cyan)
        v.activeTintColor = UIColor(Brand.cyan)
        return v
    }
    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {}
}

/// 換行排列的 chip（iOS 16 起有 Layout）。
struct ChipFlow: Layout {
    var spacing: CGFloat = 8
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? .infinity
        var x: CGFloat = 0, y: CGFloat = 0, row: CGFloat = 0, maxX: CGFloat = 0
        for s in subviews {
            let sz = s.sizeThatFits(.unspecified)
            if x > 0, x + sz.width > width { x = 0; y += row + spacing; row = 0 }
            x += sz.width + spacing; row = max(row, sz.height); maxX = max(maxX, x - spacing)
        }
        return CGSize(width: proposal.width ?? maxX, height: y + row)
    }
    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX, y = bounds.minY, row: CGFloat = 0
        for s in subviews {
            let sz = s.sizeThatFits(.unspecified)
            if x > bounds.minX, x + sz.width > bounds.maxX { x = bounds.minX; y += row + spacing; row = 0 }
            s.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(sz))
            x += sz.width + spacing; row = max(row, sz.height)
        }
    }
}
