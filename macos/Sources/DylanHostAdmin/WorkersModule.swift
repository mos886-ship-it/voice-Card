import SwiftUI

struct WorkersModule: View {
    let health: HostSnapshot.Health

    var body: some View {
        DashboardModule(title: "工作機", icon: "desktopcomputer", tint: .teal) {
            VStack(alignment: .leading, spacing: 8) {
                if let dispatch = health.workerDispatch {
                    HStack(spacing: 16) {
                        dispatchStatus("台語辨識", enabled: dispatch.asr)
                        dispatchStatus("AI 翻譯", enabled: dispatch.chat)
                        dispatchStatus("錄音報告", enabled: dispatch.reports)
                    }
                    .accessibilityElement(children: .contain)
                }

                if let workers = health.workers {
                    if workers.isEmpty {
                        Text("尚無工作機")
                            .font(DashboardTypography.note)
                            .foregroundStyle(.secondary)
                    }
                    ForEach(workers) { worker in
                        workerRow(worker)
                    }
                }
            }
        }
    }

    private func dispatchStatus(_ title: String, enabled: Bool) -> some View {
        Label("\(title)派工\(enabled ? "開啟" : "關閉")",
              systemImage: enabled ? "checkmark.circle" : "minus.circle")
            .font(DashboardTypography.note)
            .foregroundStyle(.secondary)
    }

    private func workerRow(_ worker: HostSnapshot.Health.Worker) -> some View {
        let status = worker.online ? (worker.busy ? "忙碌" : "可接工作") : "離線"
        let icon = worker.online ? (worker.busy ? "clock" : "checkmark.circle") : "minus.circle"
        return HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 2) {
                Text(worker.name).fontWeight(.medium)
                if !worker.caps.isEmpty {
                    Text(worker.caps.joined(separator: "、"))
                        .font(DashboardTypography.note)
                        .foregroundStyle(.secondary)
                }
            }
            Spacer()
            Label(status, systemImage: icon)
                .font(DashboardTypography.note)
                .foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
    }
}
