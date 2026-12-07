import AVFoundation
import SwiftUI

struct DashboardDevices: View {
    let watchConnected: Bool
    let recording: Bool
    @State private var detail: String?
    @State private var routes = false
    @State private var route = AVAudioSession.sharedInstance().currentRoute

    var body: some View {
        HStack(spacing: 2) {
            indicator("applewatch", "智慧手錶".tr, watchConnected)
            indicator("headphones", "耳機".tr, route.outputs.contains {
                [.headphones, .bluetoothA2DP, .bluetoothHFP, .bluetoothLE, .usbAudio].contains($0.portType)
            })
            indicator("mic.fill", "麥克風".tr, recording || !route.inputs.isEmpty, active: recording)
        }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.routeChangeNotification)) { _ in
            route = AVAudioSession.sharedInstance().currentRoute
        }
        .sheet(isPresented: $routes) { AudioRoutePanel() }
        .alert(detail ?? "", isPresented: Binding(get: { detail != nil }, set: { if !$0 { detail = nil } })) {
            Button("關閉".tr, role: .cancel) {}
        }
    }

    private func indicator(_ icon: String, _ name: String, _ connected: Bool, active: Bool = false) -> some View {
        let state = active ? "錄音中".tr : (connected ? "已連線".tr : "未連線".tr)
        // 耳機、麥克風：點了開「聲音裝置」面板（照 Android 首頁右上）
        return Button { if icon == "applewatch" { detail = name + " · " + state } else { routes = true } } label: {
            Image(systemName: icon)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(active ? .white : Brand.text)
                .frame(width: 27, height: 27)
                .background(Circle().fill(active ? Brand.recording : .clear))
                .overlay(alignment: .bottomTrailing) {
                    if connected { Circle().fill(Brand.success).frame(width: 6, height: 6) }
                    else { Image(systemName: "line.diagonal").font(.system(size: 13)).foregroundStyle(Brand.textMuted) }
                }
                .frame(minWidth: 30, minHeight: 44)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(name)
        .accessibilityValue(state)
    }
}
