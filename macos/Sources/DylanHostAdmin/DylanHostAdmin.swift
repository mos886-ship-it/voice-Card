import SwiftUI

@main
struct DylanHostAdmin: App {
    var body: some Scene {
        WindowGroup("大D的主機") {
            HostView()
        }
        .defaultSize(width: 760, height: 630)
    }
}

private struct HostView: View {
    @State private var port = "8765"
    @State private var token = ""
    @State private var snapshot: HostSnapshot?
    @State private var updated: Date?
    @State private var error: String?
    @State private var loading = false

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .firstTextBaseline) {
                Text("大D的主機").font(.largeTitle.bold())
                Spacer()
                if let updated {
                    Text("更新於 \(updated.formatted(date: .omitted, time: .standard))")
                        .foregroundStyle(.secondary)
                }
            }
            HStack {
                Label("本機", systemImage: "desktopcomputer")
                TextField("連接埠", text: $port).frame(width: 75)
                    .accessibilityLabel("連接埠")
                SecureField("主機存取碼", text: $token)
                Button(snapshot == nil ? "連線" : "重新整理") {
                    Task { await refresh() }
                }
                .keyboardShortcut(.defaultAction)
                .disabled(loading || token.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                if loading {
                    ProgressView().controlSize(.small)
                        .accessibilityLabel("正在讀取主機")
                }
            }
            .onChange(of: port) { clearSnapshot() }
            .onChange(of: token) { clearSnapshot() }

            if let error {
                Label(error, systemImage: "exclamationmark.triangle")
                    .foregroundStyle(.red)
            }

            if let snapshot {
                TabView {
                    overview(snapshot).tabItem { Label("概況", systemImage: "gauge") }
                    queue(snapshot.jobs).tabItem { Label("工作", systemImage: "list.bullet") }
                    devices(snapshot.devices).tabItem { Label("裝置", systemImage: "iphone") }
                }
            } else {
                ContentUnavailableView("尚未讀取主機", systemImage: "server.rack",
                                       description: Text("輸入存取碼以查看這台 Mac 上的大D主機。"))
                    .frame(maxHeight: .infinity)
            }
        }
        .padding(22)
        .frame(minWidth: 590, minHeight: 460)
    }

    private func overview(_ data: HostSnapshot) -> some View {
        Form {
            Section("服務") {
                LabeledContent("模型狀態", value: modelState(data.health.state))
                LabeledContent("工作狀態", value: data.health.busy ? "處理中" : "閒置")
                LabeledContent("排隊與處理中", value: "\(data.health.queue) 筆")
                LabeledContent("新工作估計等待", value: waitLabel(data.health.waitSec))
                LabeledContent("存取權限", value: data.health.admin ? "管理者" : "一般裝置")
            }
            Section("模型") {
                LabeledContent("語音辨識", value: data.models.asr)
                LabeledContent("語言模型", value: data.models.llm)
                if !data.models.asrOptions.isEmpty {
                    LabeledContent("可用語音模型", value: data.models.asrOptions.map(\.label).joined(separator: "、"))
                }
                if !data.models.llmOptions.isEmpty {
                    LabeledContent("可用語言模型", value: data.models.llmOptions.map(\.label).joined(separator: "、"))
                }
            }
        }
        .formStyle(.grouped)
    }

    @ViewBuilder
    private func queue(_ jobs: [HostSnapshot.Job]) -> some View {
        if jobs.isEmpty {
            ContentUnavailableView("目前沒有工作", systemImage: "tray")
        } else {
            Table(jobs.sorted { $0.created > $1.created }) {
                TableColumn("工作編號", value: \.id)
                TableColumn("狀態") { Text(jobState($0.state)) }.width(75)
                TableColumn("前方工作") { job in
                    Text(job.ahead.map { "\($0) 筆" } ?? "—")
                }.width(72)
                TableColumn("預估剩餘") { Text(waitLabel($0.waitSec)) }.width(94)
                TableColumn("建立時間") { Text($0.created, format: .dateTime.month().day().hour().minute()) }
            }
        }
    }

    private func devices(_ data: HostSnapshot.Devices) -> some View {
        VStack(alignment: .leading) {
            Label(data.passwordSet ? "配對密碼已設定" : "尚未設定配對密碼",
                  systemImage: data.passwordSet ? "lock" : "lock.open")
                .padding(10)
            if data.devices.isEmpty {
                ContentUnavailableView("沒有可見的配對裝置", systemImage: "iphone")
            } else {
                Table(data.devices) {
                    TableColumn("裝置", value: \.name)
                    TableColumn("權限") { Text($0.admin ? "管理者" : "一般裝置") }
                    TableColumn("最後連線") { device in
                        if let lastSeen = device.lastSeen {
                            Text(lastSeen, format: .dateTime.month().day().hour().minute())
                        } else {
                            Text("—")
                        }
                    }
                }
            }
        }
    }

    private func modelState(_ state: String) -> String {
        switch state {
        case "ready": "就緒"
        case "loading": "載入中"
        case "error": "模型錯誤"
        default: "未知"
        }
    }

    private func jobState(_ state: String) -> String {
        switch state {
        case "queued": "排隊中"
        case "running": "處理中"
        case "done": "完成"
        case "error": "失敗"
        default: "未知"
        }
    }

    private func waitLabel(_ seconds: Int?) -> String {
        guard let seconds else { return "—" }
        if seconds < 60 { return "\(seconds) 秒" }
        return "\(seconds / 60) 分 \(seconds % 60) 秒"
    }

    private func clearSnapshot() {
        snapshot = nil
        updated = nil
        error = nil
    }

    private func refresh() async {
        guard !loading else { return }
        error = nil
        let submittedPort = port
        let submittedToken = token
        guard let number = Int(submittedPort), (1...65535).contains(number) else {
            error = HostError.invalidPort.localizedDescription
            return
        }
        loading = true
        defer { loading = false }

        do {
            let result = try await HostClient(
                port: number, token: submittedToken.trimmingCharacters(in: .whitespacesAndNewlines)
            ).snapshot()
            guard port == submittedPort, token == submittedToken else { return }
            snapshot = result
            updated = .now
        } catch {
            guard port == submittedPort, token == submittedToken else { return }
            snapshot = nil
            updated = nil
            switch error {
            case let hostError as HostError: self.error = hostError.localizedDescription
            case is DecodingError: self.error = HostError.invalidResponse.localizedDescription
            default: self.error = "無法連上本機的大D主機，請確認服務已啟動且連接埠正確。"
            }
        }
    }
}
