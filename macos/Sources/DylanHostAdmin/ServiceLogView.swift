import SwiftUI

struct ServiceLogView: View {
    let events: [LocalService.LogEvent]
    let fileUnavailable: Bool
    @State private var errorsOnly = true

    var body: some View {
        let visible = events.filter { !errorsOnly || $0.kind.isError }
        VStack(alignment: .leading, spacing: 8) {
            Toggle("只看錯誤", isOn: $errorsOnly)
            if fileUnavailable {
                Text("無法讀取紀錄").foregroundStyle(.secondary)
            } else if visible.isEmpty {
                Text("最近沒有符合的紀錄").foregroundStyle(.secondary)
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 6) {
                        ForEach(visible) { event in
                            HStack(spacing: 8) {
                                Text(event.time.isEmpty ? "—" : event.time)
                                    .monospacedDigit()
                                    .foregroundStyle(.secondary)
                                    .frame(width: 58, alignment: .leading)
                                Label(title(event.kind), systemImage: event.kind.isError
                                      ? "exclamationmark.circle" : "checkmark.circle")
                                    .foregroundStyle(event.kind.isError ? Color.orange : Color.secondary)
                            }
                        }
                    }
                }
                .font(DashboardTypography.body)
                .frame(height: 230)
            }
        }
        .padding(12)
        .frame(width: 275, alignment: .leading)
    }

    private func title(_ kind: LocalService.LogEvent.Kind) -> String {
        switch kind {
        case .startup: "服務開始接收請求"
        case .modelsReady: "模型已就緒"
        case .modelFailure: "模型載入失敗"
        case .jobFailure: "工作處理失敗"
        case .uploadFailure: "檔案上傳失敗"
        case .chatFailure: "對話處理失敗"
        case .downloadFailure: "連結下載失敗"
        case .stunFailure: "STUN 連接埠被占用"
        case .httpFailure: "HTTP 請求失敗"
        case .error: "主機回報錯誤"
        }
    }
}
