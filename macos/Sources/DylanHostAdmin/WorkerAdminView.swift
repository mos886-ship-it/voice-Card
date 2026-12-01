import SwiftUI
import UniformTypeIdentifiers

struct WorkerAdminView: View {
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage("workerNodeProfiles") private var serializedProfiles = Data()
    @State private var nodeQuery = ""
    @State private var nodeStatus: WorkerAvailability?
    @State private var openNodes: Set<String> = []
    @State private var editor: NodeEditor?
    @State private var coordinatorPort: Int?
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
                    dispatch(health.workerDispatch, fleet: health.workers.map(WorkerFleet.init))
                    coordinator(health)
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
        .sheet(item: $editor) { item in
            WorkerNodeEditor(title: item.title, editModels: item.editModels, profile: item.profile) { profile in
                var profiles = nodeProfiles
                profiles[item.id] = profile
                if let data = try? JSONEncoder().encode(profiles) { serializedProfiles = data }
            }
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
        let counts = status.workers.map(WorkerFleet.init)?.counts()
        let unreported = status.workers?.filter { $0.reported == false }.count
        return HStack(alignment: .top, spacing: 10) {
            DashboardModule(title: "總機狀態", icon: "server.rack", tint: .blue) {
                Text(state(status.state)).font(.title2.bold())
                Text(status.busy ? "總機忙碌" : "總機閒置").foregroundStyle(.secondary)
            }
            DashboardModule(title: "工作機上線", icon: "desktopcomputer", tint: .teal) {
                Text(counts.map { "\($0.online) 台" } ?? "未回報").font(.title2.bold()).monospacedDigit()
                Text(counts.map { "\($0.idle) 可接 · \($0.busy) 忙碌 · \($0.offline) 離線" } ?? "等待工作機資料")
                    .foregroundStyle(.secondary)
                if let unreported, unreported > 0 {
                    Text("\(unreported) 台已登記、未回報").font(.caption).foregroundStyle(.secondary)
                }
            }
            DashboardModule(title: "工作佇列", icon: "tray.full", tint: .orange) {
                Text("\(status.queue) 筆").font(.title2.bold()).monospacedDigit()
                Text("總機回報").foregroundStyle(.secondary)
            }
        }
    }

    private func dispatch(_ configuration: HostSnapshot.Health.WorkerDispatch?, fleet: WorkerFleet?) -> some View {
        DashboardModule(title: "派工與工作機覆蓋", icon: "arrow.triangle.branch", tint: .indigo) {
            if let configuration {
                HStack(spacing: 10) {
                    ForEach(WorkerCapability.allCases) { capability in
                        route(capability, enabled: capability.enabled(in: configuration),
                              counts: fleet?.counts(for: capability), slots: fleet?.onlineSlots(for: capability))
                    }
                }
            } else {
                Text("總機未回報派工設定").foregroundStyle(.secondary)
            }
        }
    }

    private func route(_ capability: WorkerCapability, enabled: Bool, counts: WorkerFleet.Counts?, slots: (active: Int, total: Int)?) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Label(capability.title, systemImage: capability.icon).font(.headline)
            if let counts {
                let freeSlots = slots.map { max(0, $0.total - $0.active) }
                let available = freeSlots.map { $0 > 0 } ?? (counts.idle > 0)
                let title = !enabled ? "未啟用" : counts.online == 0 ? "沒有相容工作機在線"
                    : freeSlots.map { $0 > 0 ? "\($0) 個回報空槽" : "相容工作機已滿載" }
                        ?? (counts.idle == 0 ? "相容工作機全忙碌" : "\(counts.idle) 台可接工作")
                let icon = !enabled ? "minus.circle" : counts.online == 0 ? "exclamationmark.triangle"
                    : !available ? "clock" : "checkmark.circle.fill"
                Label(title, systemImage: icon)
                    .foregroundStyle(!enabled ? Color.secondary : !available ? .orange : .green)
                Text("\(counts.online) 在線 · \(counts.busy) 忙碌 · \(counts.offline) 離線")
                    .font(.caption).foregroundStyle(.secondary)
            } else {
                Text(enabled ? "已啟用 · 未回報工作機" : "未啟用")
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(10)
        .background(.primary.opacity(0.045), in: RoundedRectangle(cornerRadius: 9))
    }

    private struct NodeEditor: Identifiable {
        let id: String
        let title: String
        let profile: WorkerNodeProfile
        let editModels: Bool
    }

    private var nodeProfiles: [String: WorkerNodeProfile] {
        (try? JSONDecoder().decode([String: WorkerNodeProfile].self, from: serializedProfiles)) ?? [:]
    }

    private func profileKey(worker: String?) -> String {
        let role = worker.map { "worker:" + $0 } ?? "coordinator"
        return "\(coordinatorPort ?? 0):\(role)"
    }

    private func coordinator(_ status: HostSnapshot.Health) -> some View {
        let name = Host.current().localizedName ?? "Mac 總機"
        let key = profileKey(worker: nil)
        let profile = nodeProfiles[key] ?? WorkerNodeProfile()
        return DashboardModule(title: "總機明細", icon: "server.rack", tint: .blue) {
            VStack(alignment: .leading, spacing: 8) {
                nodeHeading(name, profile: profile, key: key, status: state(status.state), editModels: false,
                            color: status.state == "ready" ? .green : .orange)
                detail("位置", profile.location.nilIfBlank ?? "本機 Mac · 位置未登錄")
                detail("工作", status.coordinatorOnly == true ? "純協調總機 · 由工作機推論" : "派工協調、本機語音辨識、翻譯與報告生成")
                detail("語音辨識模型", modelLabel(status.asr, id: status.asrId))
                detail("語言模型", modelLabel(status.llm, id: status.llmId))
            }
        }
    }

    private func workers(_ nodes: [HostSnapshot.Health.Worker]?) -> some View {
        DashboardModule(title: "工作機明細", icon: "desktopcomputer", tint: .teal) {
            VStack(alignment: .leading, spacing: 8) {
                if nodes == nil {
                    Label("目前總機未提供工作機回報", systemImage: "exclamationmark.circle")
                        .foregroundStyle(.secondary)
                    Text("請連線到支援工作機清冊的總機。")
                        .font(.callout).foregroundStyle(.secondary)
                }
                HStack {
                    TextField("搜尋名稱、位置或功能", text: $nodeQuery)
                        .textFieldStyle(.roundedBorder)
                    Picker("狀態", selection: $nodeStatus) {
                        Text("全部").tag(nil as WorkerAvailability?)
                        ForEach(WorkerAvailability.allCases) { state in
                            Text(state.title).tag(Optional(state))
                        }
                    }
                }
                let matching = (nodes ?? []).filter {
                    (nodeStatus == nil || nodeStatus == WorkerAvailability($0)) &&
                    matchesQuery($0)
                }.sorted {
                    let order = WorkerAvailability.allCases
                    let left = order.firstIndex(of: WorkerAvailability($0))
                    let right = order.firstIndex(of: WorkerAvailability($1))
                    if left != right { return (left ?? 0) < (right ?? 0) }
                    return $0.name.localizedStandardCompare($1.name) == .orderedAscending
                }
                if matching.isEmpty, nodes != nil {
                    Text(nodes?.isEmpty == true ? "總機沒有已登記的工作機" : "沒有符合條件的工作機")
                        .foregroundStyle(.secondary)
                }
                ForEach(matching) { node in workerDetails(node) }
            }
        }
    }

    private func matchesQuery(_ node: HostSnapshot.Health.Worker) -> Bool {
        let query = nodeQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else { return true }
        let profile = mergedProfile(node)
        return ([node.name, profile.alias, profile.location] + (node.caps + (node.configuredCaps ?? [])).map(capability))
            .contains { $0.localizedStandardContains(query) }
    }

    private func workerDetails(_ node: HostSnapshot.Health.Worker) -> some View {
        let key = profileKey(worker: node.name)
        let profile = mergedProfile(node)
        return VStack(alignment: .leading, spacing: 8) {
            nodeHeading(node.name, profile: profile, key: key,
                        status: WorkerAvailability(node).title,
                        color: node.online ? (node.busy ? .orange : .green) : .secondary, centrallyManaged: node.profile != nil)
            detail("位置", profile.location.nilIfBlank ?? "未登錄")
            if let active = node.active, let slots = node.slots {
                detail("回報使用中／並行槽", "\(active)／\(slots)")
            }
            if let active = node.asrActive, let slots = node.asrSlots {
                detail("辨識使用中／專用槽", "\(active)／\(slots)")
            }
            if let configured = node.configuredCaps, !configured.isEmpty {
                detail("規劃功能", configured.map(capability).joined(separator: "、"))
            }
            detail("回報功能", node.caps.isEmpty ? "未回報" : node.caps.map(capability).joined(separator: "、"))
            DisclosureGroup("模型明細", isExpanded: Binding(get: { openNodes.contains(key) }, set: { expanded in
                if expanded { openNodes.insert(key) } else { openNodes.remove(key) }
            })) {
                modelDetails(node, profile: profile)
            }
        }
        .padding(10)
        .background(.primary.opacity(0.045), in: RoundedRectangle(cornerRadius: 9))
    }

    private func mergedProfile(_ node: HostSnapshot.Health.Worker) -> WorkerNodeProfile {
        var profile = nodeProfiles[profileKey(worker: node.name)] ?? WorkerNodeProfile()
        if let central = node.profile {
            profile.alias = central.alias ?? profile.alias
            profile.location = central.location ?? profile.location
            profile.asr = central.asr ?? profile.asr
            profile.chat = central.chat ?? profile.chat
            profile.report = central.report ?? profile.report
        }
        return profile
    }

    private func modelDetails(_ node: HostSnapshot.Health.Worker, profile: WorkerNodeProfile) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            if node.caps.contains("quick_asr") || profile.asr.nilIfBlank != nil {
                detail("台語辨識模型（登記）", profile.asr.nilIfBlank ?? "未登錄")
            }
            if node.caps.contains("chat") || profile.chat.nilIfBlank != nil {
                detail("翻譯模型（登記）", profile.chat.nilIfBlank ?? "未登錄")
            }
            if node.caps.contains("report") || profile.report.nilIfBlank != nil {
                detail("報告模型（登記）", profile.report.nilIfBlank ?? "未登錄")
            }
        }
        .padding(.top, 4)
    }

    private func nodeHeading(_ name: String, profile: WorkerNodeProfile, key: String,
                             status: String, editModels: Bool = true, color: Color, centrallyManaged: Bool = false) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(profile.alias.nilIfBlank ?? name).font(.headline)
                if profile.alias.nilIfBlank != nil {
                    Text(name).font(.caption).foregroundStyle(.secondary)
                }
            }
            Spacer()
            Label(status, systemImage: "circle.fill").font(.callout.weight(.medium)).foregroundStyle(color)
            if centrallyManaged {
                Text("總機清冊").font(.caption).foregroundStyle(.secondary)
            } else {
                Button("編輯資料", systemImage: "pencil") {
                    editor = NodeEditor(id: key, title: name, profile: profile, editModels: editModels)
                }
                .controlSize(.small)
            }
        }
    }

    private func detail(_ title: String, _ value: String) -> some View {
        LabeledContent(title) {
            Text(value).textSelection(.enabled)
        }
        .font(.callout)
    }

    private func modelLabel(_ name: String?, id: String?) -> String {
        let values = [name, id].compactMap { $0?.nilIfBlank }
        if values.count == 2, values[0] != values[1] { return values.joined(separator: " · ") }
        return values.first ?? "總機未回報"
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
        WorkerCapability(rawValue: value)?.title ?? value
    }

    private func selectConfiguration(_ file: URL?) {
        selectedConfig = file
        coordinatorPort = nil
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
            coordinatorPort = connection.port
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


private struct WorkerNodeProfile: Codable {
    var alias = ""
    var location = ""
    var asr = ""
    var chat = ""
    var report = ""
}

private struct WorkerNodeEditor: View {
    @Environment(\.dismiss) private var dismiss
    let title: String
    let editModels: Bool
    @State var profile: WorkerNodeProfile
    let save: (WorkerNodeProfile) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text(title).font(.title2.bold())
            Form {
                TextField("顯示名稱", text: $profile.alias)
                TextField("位置", text: $profile.location, prompt: Text("例如 工作室・Windows 主機"))
                if editModels {
                    TextField("台語辨識模型", text: $profile.asr)
                    TextField("翻譯模型", text: $profile.chat)
                    TextField("報告模型", text: $profile.report)
                }
            }
            Text("資料保存在這台 Mac。總機的模型以即時回報為準。")
                .font(.callout).foregroundStyle(.secondary)
            HStack {
                Spacer()
                Button("取消") { dismiss() }.keyboardShortcut(.cancelAction)
                Button("儲存") {
                    save(profile)
                    dismiss()
                }
                .keyboardShortcut(.defaultAction)
            }
        }
        .padding(22)
        .frame(width: 480)
    }
}

private extension String {
    var nilIfBlank: String? {
        let trimmed = trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }
}
