import SwiftUI
import UniformTypeIdentifiers

struct WorkerAdminView: View {
    @Environment(\.scenePhase) private var scenePhase
    @State private var selectedConfig: URL?
    @State private var showingConfigPicker = false
    @State private var health: HostSnapshot.Health?
    @State private var updatedAt: Date?
    @State private var failure: String?
    @State private var loading = false
    @State private var refreshID = UUID()

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                header
                if let health {
                    metrics(health)
                    dispatch(health.workerDispatch)
                    workers(health.workers)
                } else {
                    ContentUnavailableView(
                        failure ?? "正在讀取總機",
                        systemImage: failure == nil ? "network" : "exclamationmark.triangle"
                    )
                    .frame(minHeight: 260)
                }
            }
            .padding(22)
            .frame(maxWidth: 1160)
            .frame(maxWidth: .infinity)
        }
        .background(Color(nsColor: .windowBackgroundColor))
        .frame(minWidth: 760, minHeight: 480)
        .toolbar {
            ToolbarItemGroup {
                Button("選擇隔離總機設定", systemImage: "folder") { showingConfigPicker = true }
                if selectedConfig != nil {
                    Button("切回本機總機", systemImage: "desktopcomputer") { selectConfiguration(nil) }
                }
                Button("重新整理", systemImage: "arrow.clockwise") { refreshID = UUID() }
                    .disabled(loading)
                    .keyboardShortcut("r")
            }
        }
        .fileImporter(isPresented: $showingConfigPicker, allowedContentTypes: [.json]) { result in
            if case .success(let url) = result { selectConfiguration(url) }
        }
        .task(id: RefreshCycle(active: scenePhase == .active, id: refreshID)) {
            guard scenePhase == .active else { return }
            while !Task.isCancelled {
                await refresh()
                do { try await Task.sleep(for: .seconds(5)) } catch { break }
            }
        }
    }

    private struct RefreshCycle: Equatable {
        let active: Bool
        let id: UUID
    }

    private var header: some View {
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 4) {
                Text("主從管理").font(.largeTitle.bold())
                Label(selectedConfig == nil ? "本機總機" : "隔離總機設定", systemImage: "server.rack")
                    .foregroundStyle(.secondary)
            }
            Spacer()
            if loading { ProgressView().controlSize(.small).accessibilityLabel("更新中") }
            if let updatedAt {
                Text(updatedAt, format: .dateTime.hour().minute().second())
                    .monospacedDigit().foregroundStyle(.secondary)
                    .accessibilityLabel("最後更新時間")
            }
        }
    }

    private func metrics(_ status: HostSnapshot.Health) -> some View {
        let online = status.workers?.filter(\.online)
        return HStack(alignment: .top, spacing: 10) {
            DashboardModule(title: "總機狀態", icon: "server.rack", tint: .blue) {
                Text(state(status.state)).font(.title2.bold())
                Text(status.busy ? "總機忙碌" : "總機閒置").foregroundStyle(.secondary)
            }
            DashboardModule(title: "工作機上線", icon: "desktopcomputer", tint: .teal) {
                Text(online.map { "\($0.count) 台" } ?? "未回報").font(.title2.bold()).monospacedDigit()
                Text(online.map { "\($0.filter(\.busy).count) 台忙碌" } ?? "等待工作機資料")
                    .foregroundStyle(.secondary)
            }
            DashboardModule(title: "工作佇列", icon: "tray.full", tint: .orange) {
                Text("\(status.queue) 筆").font(.title2.bold()).monospacedDigit()
                Text("總機回報").foregroundStyle(.secondary)
            }
        }
    }

    private func dispatch(_ configuration: HostSnapshot.Health.WorkerDispatch?) -> some View {
        DashboardModule(title: "派工設定", icon: "arrow.triangle.branch", tint: .indigo) {
            if let configuration {
                HStack(spacing: 10) {
                    route("台語辨識", icon: "waveform", enabled: configuration.asr)
                    route("AI 翻譯", icon: "character.bubble", enabled: configuration.chat)
                    route("報告生成", icon: "doc.text", enabled: configuration.reports)
                }
            } else {
                Text("總機未回報派工設定").foregroundStyle(.secondary)
            }
        }
    }

    private func route(_ title: String, icon: String, enabled: Bool) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Label(title, systemImage: icon).font(.headline)
            Label(enabled ? "已啟用" : "未啟用", systemImage: enabled ? "checkmark.circle.fill" : "minus.circle")
                .foregroundStyle(enabled ? Color.green : .secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(10)
        .background(.primary.opacity(0.045), in: RoundedRectangle(cornerRadius: 9))
    }

    private func workers(_ nodes: [HostSnapshot.Health.Worker]?) -> some View {
        DashboardModule(title: "工作機", icon: "point.3.connected.trianglepath.dotted", tint: .teal) {
            if let nodes, !nodes.isEmpty {
                ForEach(nodes) { node in
                    HStack {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(node.name).font(.headline)
                            Text(node.caps.map(capability).joined(separator: " · "))
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Label(node.online ? (node.busy ? "忙碌" : "可接工作") : "離線",
                              systemImage: "circle.fill")
                            .font(.callout.weight(.medium))
                            .foregroundStyle(node.online ? (node.busy ? Color.orange : .green) : .secondary)
                    }
                    .padding(10)
                    .background(.primary.opacity(0.045), in: RoundedRectangle(cornerRadius: 9))
                }
            } else {
                Text(nodes == nil ? "這個總機未提供工作機資訊" : "尚無工作機上線回報")
                    .foregroundStyle(.secondary)
            }
        }
    }

    private func state(_ value: String) -> String {
        switch value {
        case "ready": "就緒"
        case "loading": "模型載入中"
        case "error": "模型異常"
        default: "狀態未知"
        }
    }

    private func capability(_ value: String) -> String {
        switch value {
        case "quick_asr": "台語辨識"
        case "chat": "AI 翻譯"
        case "report": "報告生成"
        default: value
        }
    }

    private func selectConfiguration(_ file: URL?) {
        selectedConfig = file
        health = nil
        failure = nil
        updatedAt = nil
        refreshID = UUID()
    }

    private func refresh() async {
        loading = true
        defer {
            if !Task.isCancelled { loading = false }
        }

        let connection: HostConnection
        do {
            if let selectedConfig {
                let scoped = selectedConfig.startAccessingSecurityScopedResource()
                defer { if scoped { selectedConfig.stopAccessingSecurityScopedResource() } }
                connection = try .configuration(at: selectedConfig)
            } else {
                connection = try .local()
            }
        } catch {
            if !Task.isCancelled {
                health = nil
                updatedAt = nil
                failure = "無法讀取總機設定"
            }
            return
        }

        do {
            let next = try await connection.client.health()
            guard !Task.isCancelled else { return }
            health = next.admin ? next : nil
            failure = next.admin ? nil : "需要總機管理者權限"
            updatedAt = next.admin ? .now : nil
        } catch {
            guard !Task.isCancelled else { return }
            health = nil
            updatedAt = nil
            failure = (error as? HostError)?.errorDescription ?? "無法連線至總機"
        }
    }
}
