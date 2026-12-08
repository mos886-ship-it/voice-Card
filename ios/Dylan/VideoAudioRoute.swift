import AVFoundation
import SwiftUI

/// 視訊中的聲音輸出（跟 Android VideoAudioRoute 1.1.429 一樣）：擴音、聽筒、藍牙、有線／USB 耳機。
/// 預設：有耳機用耳機，不然擴音。使用者選的這通視訊內保留；視訊中接上新耳機改用耳機；選的不見了回預設。
@MainActor
final class VideoAudioRoute: ObservableObject {
    static let shared = VideoAudioRoute()

    struct Out: Identifiable, Equatable {
        let id: String       // "speaker"、"receiver" 或輸入埠的 uid
        let label: String
        let icon: String
    }

    @Published private(set) var outs: [Out] = []
    @Published private(set) var current = "speaker"
    private var chosen: String?
    private var observer: NSObjectProtocol?

    private static let headsetTypes: Set<AVAudioSession.Port> = [.bluetoothHFP, .headsetMic, .usbAudio, .carAudio, .bluetoothLE]

    func start() {
        chosen = nil
        if observer == nil {
            observer = NotificationCenter.default.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { note in
                let raw = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt ?? 0
                let reason = AVAudioSession.RouteChangeReason(rawValue: raw)
                Task { @MainActor in VideoAudioRoute.shared.routeChanged(reason) }
            }
        }
        refresh(headsetAdded: false)
    }

    func stop() {
        if let observer { NotificationCenter.default.removeObserver(observer) }
        observer = nil
        chosen = nil
        try? AVAudioSession.sharedInstance().overrideOutputAudioPort(.none)
    }

    func select(_ id: String) {
        chosen = id
        apply(id)
    }

    private func routeChanged(_ reason: AVAudioSession.RouteChangeReason?) {
        guard observer != nil else { return }
        switch reason {
        case .newDeviceAvailable: refresh(headsetAdded: true)
        case .oldDeviceUnavailable: refresh(headsetAdded: false)
        default: list()   // 類別改變、覆寫等：只更新清單與目前
        }
    }

    private func list() {
        let session = AVAudioSession.sharedInstance()
        var all = [Out(id: "speaker", label: "擴音".tr, icon: "speaker.wave.2")]
        if UIDevice.current.userInterfaceIdiom == .phone {
            all.append(Out(id: "receiver", label: "聽筒".tr, icon: "iphone"))
        }
        for port in session.availableInputs ?? [] where Self.headsetTypes.contains(port.portType) {
            let name = port.portName.trimmingCharacters(in: .whitespaces)
            let (label, icon): (String, String) = switch port.portType {
            case .bluetoothHFP, .bluetoothLE: (name.isEmpty ? "藍牙耳機".tr : name, "headphones")
            case .usbAudio: (name.isEmpty ? "USB 耳機".tr : name, "cable.connector")
            case .carAudio: (name.isEmpty ? "藍牙耳機".tr : name, "car")
            default: ("有線耳機".tr, "headphones")
            }
            all.append(Out(id: port.uid, label: label, icon: icon))
        }
        if outs != all { outs = all }
        // 目前實際的輸出
        let out = session.currentRoute.outputs.first?.portType
        let input = session.currentRoute.inputs.first
        let now: String
        if out == .builtInSpeaker { now = "speaker" }
        else if out == .builtInReceiver { now = "receiver" }
        else if let input, Self.headsetTypes.contains(input.portType) { now = input.uid }
        else if let o = session.currentRoute.outputs.first,
                let match = all.first(where: { $0.label == o.portName }) { now = match.id }
        else { now = current }
        if current != now { current = now }
    }

    private func refresh(headsetAdded: Bool) {
        list()
        let headset = outs.first(where: { $0.id != "speaker" && $0.id != "receiver" })
        if headsetAdded, let headset {
            chosen = headset.id
            apply(headset.id)
            return
        }
        if let chosen, outs.contains(where: { $0.id == chosen }) {
            apply(chosen)
        } else {
            chosen = nil
            apply(headset?.id ?? "speaker")
        }
    }

    private func apply(_ id: String) {
        let session = AVAudioSession.sharedInstance()
        let builtIn = session.availableInputs?.first(where: { $0.portType == .builtInMic })
        do {
            switch id {
            case "speaker":
                if session.mode != .videoChat { try session.setMode(.videoChat) }
                try session.setPreferredInput(builtIn)
                try session.overrideOutputAudioPort(.speaker)
            case "receiver":
                // videoChat 模式預設擴音；聽筒要 voiceChat
                if session.mode != .voiceChat { try session.setMode(.voiceChat) }
                try session.setPreferredInput(builtIn)
                try session.overrideOutputAudioPort(.none)
            default:
                guard let port = session.availableInputs?.first(where: { $0.uid == id }) else { return }
                if session.mode != .videoChat { try session.setMode(.videoChat) }
                try session.overrideOutputAudioPort(.none)
                try session.setPreferredInput(port)
            }
            DirectLog.log("video audio → \(id == "speaker" || id == "receiver" ? id : (outs.first { $0.id == id }?.label ?? "headset"))")
        } catch {
            DirectLog.log("video audio \(id) failed: \(error.localizedDescription)")
        }
        list()
    }
}

/// 視訊畫面下排的「🔊 擴音 ▾」
struct VideoAudioMenu: View {
    @ObservedObject private var route = VideoAudioRoute.shared

    var body: some View {
        let now = route.outs.first { $0.id == route.current } ?? route.outs.first
        Menu {
            ForEach(route.outs) { o in
                Button { route.select(o.id) } label: {
                    if o.id == route.current { Label(o.label, systemImage: "checkmark") } else { Label(o.label, systemImage: o.icon) }
                }
            }
        } label: {
            HStack(spacing: 4) {
                Image(systemName: now?.icon ?? "speaker.wave.2")
                Text(now?.label ?? "擴音".tr).lineLimit(1).minimumScaleFactor(0.7)
                Image(systemName: "chevron.down").font(.caption2)
            }
            .padding(.horizontal, 16).frame(minHeight: 44)
            .background(Capsule().fill(.black.opacity(0.55)))
        }
    }
}
