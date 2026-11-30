import SwiftUI

@main
struct DylanHostAdmin: App {
    @State private var releases = ReleaseLedger()

    var body: some Scene {
        WindowGroup("大D的主機") {
            HostView().environment(releases)
        }
        .defaultSize(width: 1050, height: 840)
        Window("版本發布管理", id: "release-tracker") {
            ReleaseTrackerView().environment(releases)
        }
        .defaultSize(width: 1020, height: 650)
    }
}

enum AppAppearance: String, CaseIterable, Identifiable {
    case system, light, dark

    var id: Self { self }

    var title: LocalizedStringKey {
        switch self {
        case .system: "跟隨系統"
        case .light: "淺色"
        case .dark: "深色"
        }
    }

    var colorScheme: ColorScheme? {
        switch self {
        case .system: nil
        case .light: .light
        case .dark: .dark
        }
    }
}

private struct HostView: View {
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage("dashboardAppearance") private var appearance: AppAppearance = .system
    @AppStorage("dashboardTileOrder") private var savedTileOrder = ""
    @AppStorage("dashboardTilePositions") private var savedTilePositions = ""
    @State private var tileFrames: [DashboardTile: CGRect] = [:]
    @State private var tileDrag: DashboardDrag?
    @State private var editingLayout = false
    @State private var systemResources = SystemResources.read()
    @State private var manualConnection: HostConnection?
    @State private var snapshot: HostSnapshot?
    @State private var updated: Date?
    @State private var error: String?
    @State private var loading = false

    @State private var jobFilter: JobStatus?
    @State private var jobPage = 0
    @State private var showingQueue = false
    private let pageSize = 2
    @State private var showingConnection = false
    @State private var draftPort = "8765"
    @State private var draftToken = ""
    @State private var serviceState: LocalService.State?
    @State private var serviceBusy = false
    @State private var confirmRestart = false
    @State private var serviceMessage: String?
    @State private var showingLogs = false
    @State private var logEvents: [LocalService.LogEvent] = []
    @State private var logUnavailable = false
    private let localService = LocalService.shared

    @State private var activeConnection: HostConnection?
    @State private var pendingChange: AdminChange?
    @State private var adminBusy = false
    @State private var adminMessage: String?

    private struct AdminChange {
        let action: HostClient.Change
        let title: String
        let detail: String
        var destructive: Bool {
            switch action {
            case .revokeDevice, .deleteJob, .endCall: true
            default: false
            }
        }
    }

    private var canManage: Bool {
        snapshot?.health.admin == true && activeConnection != nil
    }

    private var canSubmitChange: Bool {
        canManage && !adminBusy && !serviceBusy
    }

    private enum JobStatus: String, CaseIterable, Identifiable {
        case queued, running, done, error, unknown
        var id: Self { self }
        var title: String {
            switch self {
            case .queued: "排隊中"
            case .running: "處理中"
            case .done: "完成"
            case .error: "失敗"
            case .unknown: "未知"
            }
        }
        var color: Color {
            switch self {
            case .queued: .orange
            case .running: .blue
            case .done: .green
            case .error: .red
            case .unknown: .gray
            }
        }

        init(state: String) {
            self = Self(rawValue: state) ?? .unknown
        }
    }

    var body: some View {
        dashboard(snapshot)
            .padding(12)
            .frame(minWidth: 930, minHeight: 820, alignment: .top)
        .toolbar {
            ToolbarItemGroup {
                if editingLayout {
                    Button("還原排列", systemImage: "arrow.uturn.backward") {
                        tileDrag = nil
                        savedTileOrder = ""
                        savedTilePositions = ""
                    }
                    .disabled(savedTileOrder.isEmpty && savedTilePositions.isEmpty)
                }
                Button(editingLayout ? "完成" : "排列方塊",
                       systemImage: editingLayout ? "checkmark" : "square.grid.2x2") {
                    tileDrag = nil
                    editingLayout.toggle()
                }
                .help(editingLayout ? "完成排列" : "拖曳排列方塊")
                if loading {
                    ProgressView().controlSize(.small)
                        .accessibilityLabel("正在讀取主機")
                }
                Button {
                    Task { await refresh() }
                } label: {
                    Label("重新整理", systemImage: "arrow.clockwise")
                }
                .help("重新整理")
                .keyboardShortcut("r")
                .disabled(loading || serviceBusy || adminBusy)
                Menu {
                    Picker("外觀", selection: $appearance) {
                        ForEach(AppAppearance.allCases) { option in
                            Text(option.title).tag(option)
                        }
                    }
                } label: {
                    Label("外觀", systemImage: "circle.lefthalf.filled")
                }
                .help("切換外觀")
                Button(action: configureConnection) {
                    Label("本機連線設定", systemImage: "slider.horizontal.3")
                }
                .help("本機連線設定")
            }
        }
        .preferredColorScheme(appearance.colorScheme)
        .sheet(isPresented: $showingConnection) {
            connectionSheet
        }
        .task(id: scenePhase) {
            guard scenePhase == .active else { return }
            while !Task.isCancelled {
                systemResources = .read()
                do { try await Task.sleep(for: .seconds(5)) }
                catch { break }
            }
        }
        .task(id: scenePhase) {
            guard scenePhase == .active else { return }
            while !Task.isCancelled {
                if !showingConnection && !serviceBusy && !adminBusy && pendingChange == nil { await refresh() }
                do { try await Task.sleep(for: .seconds(8)) }
                catch { break }
            }
        }
        .confirmationDialog(
            pendingChange?.title ?? "確認操作",
            isPresented: Binding(
                get: { pendingChange != nil },
                set: { if !$0 { pendingChange = nil } }
            ),
            titleVisibility: .visible,
            presenting: pendingChange
        ) { change in
            Button(change.title, role: change.destructive ? .destructive : nil) {
                Task { await apply(change) }
            }
            Button("取消", role: .cancel) {}
        } message: { change in
            Text(change.detail)
        }
        .alert("管理操作", isPresented: Binding(
            get: { adminMessage != nil },
            set: { if !$0 { adminMessage = nil } }
        )) {
            Button("好", role: .cancel) { adminMessage = nil }
        } message: { Text(adminMessage ?? "") }

    }

    private var connectionSheet: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("本機連線設定").font(DashboardTypography.title)
            Button("使用本機主機設定") {
                Task {
                    manualConnection = nil
                    clearSnapshot()
                    await refresh()
                    if snapshot != nil { showingConnection = false }
                }
            }
            .disabled(loading || serviceBusy || adminBusy)
            Divider()
            Grid(alignment: .leading, horizontalSpacing: 14, verticalSpacing: 12) {
                GridRow {
                    Text("連接埠")
                    TextField("8765", text: $draftPort)
                        .accessibilityLabel("連接埠")
                }
                GridRow {
                    Text("主機存取碼")
                    SecureField("輸入存取碼", text: $draftToken)
                        .accessibilityLabel("主機存取碼")
                }
            }
            if let error {
                Label(error, systemImage: "exclamationmark.triangle")
                    .foregroundStyle(.red)
            }
            HStack {
                if loading { ProgressView().controlSize(.small) }
                Spacer()
                Button("關閉") { showingConnection = false }
                    .keyboardShortcut(.cancelAction)
                Button("手動連線") {
                    guard let port = Int(draftPort),
                          let connection = HostConnection(
                            port: port, token: draftToken.trimmingCharacters(in: .whitespacesAndNewlines)
                          ) else {
                        error = "請檢查連接埠與存取碼格式。"
                        return
                    }
                    Task {
                        manualConnection = connection
                        clearSnapshot()
                        await refresh()
                        if snapshot != nil { showingConnection = false }
                    }
                }
                .keyboardShortcut(.defaultAction)
                .disabled(loading || serviceBusy || adminBusy || draftToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
        .padding(24)
        .frame(width: 410)
        .onDisappear { draftToken = "" }
    }

    private func configureConnection() {
        draftPort = String(manualConnection?.port ?? 8765)
        draftToken = ""
        showingConnection = true
    }

    private func dashboard(_ data: HostSnapshot?) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline) {
                Text("主機總覽").font(DashboardTypography.title)
                    .accessibilityAddTraits(.isHeader)
                Spacer()
                if let updated {
                    Label("更新於 \(updated.formatted(date: .omitted, time: .standard))",
                          systemImage: "checkmark.circle")
                        .foregroundStyle(.secondary)
                }
            }

            if let error, !showingConnection {
                Label(error, systemImage: "exclamationmark.triangle")
                    .foregroundStyle(.red)
            }

            GeometryReader { viewport in
                ScrollView([.horizontal, .vertical]) {
                    DashboardArrangement(viewportWidth: viewport.size.width, positions: tilePositions) {
                        ForEach(DashboardTile.arrangement(from: savedTileOrder)) { tile in
                            DashboardTileEditor(tile: tile, editing: editingLayout,
                                                moving: tileDrag?.tile == tile, drag: { translation, finished in
                                dragTile(tile, by: translation, finished: finished)
                            }) {
                                tileContent(tile, data: data)
                            }
                            .background {
                                GeometryReader { geometry in
                                    Color.clear.preference(key: DashboardTileFrames.self,
                                                           value: [tile: geometry.frame(in: .named("dashboardCanvas"))])
                                }
                            }
                            .layoutValue(key: DashboardTileIdentity.self, value: tile)
                            .zIndex(tileDrag?.tile == tile ? 1 : 0)
                        }
                    }
                    .coordinateSpace(name: "dashboardCanvas")
                    .onPreferenceChange(DashboardTileFrames.self) { tileFrames = $0 }
                    .padding(.bottom, 2)
                }
            }
        }
    }

    private struct DashboardDrag {
        let tile: DashboardTile
        let frames: [DashboardTile: CGRect]
        var positions: [String: CGPoint]
    }

    private var storedTilePositions: [String: CGPoint] {
        (try? JSONDecoder().decode([String: CGPoint].self, from: Data(savedTilePositions.utf8))) ?? [:]
    }

    private var tilePositions: [String: CGPoint] {
        guard let tileDrag else { return storedTilePositions }
        return tileDrag.positions
    }

    private func dragTile(_ tile: DashboardTile, by translation: CGSize, finished: Bool) {
        guard editingLayout, tileDrag == nil || tileDrag?.tile == tile,
              let original = (tileDrag?.frames ?? tileFrames)[tile] else { return }
        var drag = tileDrag ?? DashboardDrag(tile: tile, frames: tileFrames, positions: storedTilePositions)
        let ordered = DashboardTile.arrangement(from: savedTileOrder).filter { drag.frames[$0] != nil }
        guard let index = ordered.firstIndex(of: tile) else { return }
        var frames = ordered.compactMap { drag.frames[$0] }
        var proposed = original.offsetBy(dx: translation.width, dy: translation.height)
        let neighbors = frames.enumerated().filter { $0.offset != index }.map(\.element)
        proposed.origin = DashboardSnap.origin(for: proposed, near: neighbors)
        frames[index] = proposed
        let resolved = DashboardSnap.avoidingOverlaps(frames, prioritizing: index)
        for (item, frame) in zip(ordered, resolved) {
            drag.positions[item.rawValue] = frame.origin
        }
        if finished {
            if let data = try? JSONEncoder().encode(drag.positions) {
                savedTilePositions = String(decoding: data, as: UTF8.self)
            }
            tileDrag = nil
        } else {
            tileDrag = drag
        }
    }

    @ViewBuilder
    private func tileContent(_ tile: DashboardTile, data: HostSnapshot?) -> some View {
        switch tile {
        case .service: serviceModule(data?.health)
        case .models: modelStatusModule(data)
        case .stun: stunStatusModule(data?.talk)
        case .versions: SoftwareVersionsView()
        case .uptime, .storage, .memory: SystemResourcesView(tile: tile, resources: systemResources)
        case .talk:
            TalkStatsModule(stats: data?.talk, activity: data?.activity, admin: data?.health.admin,
                            canEndCall: canSubmitChange) { room in
                pendingChange = AdminChange(action: .endCall(room.id), title: "結束通話",
                                            detail: "通話會立即中斷，已儲存的聊天紀錄會保留。")
            }
        case .modelSettings:
            DashboardModule(title: "模型設定", icon: "cpu", tint: .purple) {
                if let data {
                    VStack(alignment: .leading, spacing: 5) {
                        modelOptionRow("語音辨識", options: data.models.asrOptions,
                                       currentID: data.models.asrId, speech: true)
                        modelOptionRow("語言模型", options: data.models.llmOptions,
                                       currentID: data.models.llmId, speech: false)
                    }
                } else {
                    waitingForConnection
                }
            }
        case .reports:
            if let data { reportsModule(data) }
            else { DashboardModule(title: "報告與工作", icon: "doc.text", tint: .orange) { waitingForConnection } }
        case .users:
            if let data { usageModule(data) }
            else {
                DashboardModule(title: "使用者", icon: "person.2", tint: .teal) {
                    Button("設定連線", action: configureConnection)
                }
            }
        case .devices:
            if let data { deviceModule(data.devices) }
            else { DashboardModule(title: "配對裝置", icon: "iphone", tint: .blue) { waitingForConnection } }
        }
    }

    private var waitingForConnection: some View {
        Text("等待主機連線").font(DashboardTypography.note).foregroundStyle(.secondary)
    }

    @ViewBuilder
    private func usageModule(_ data: HostSnapshot) -> some View {
        if data.health.admin, data.health.aiUsage == true, let client = activeConnection?.client {
            UserOverview(users: data.usageUsers?.users, total: data.usageToday,
                         client: client, devices: data.devices.devices)
        } else {
            DashboardModule(title: "使用者", icon: "person.2", tint: .teal) {
                Text(data.health.admin ? "主機未提供用量資料" : "僅管理者可查看")
                    .font(DashboardTypography.note).foregroundStyle(.secondary)
            }
        }
    }

    private func serviceModule(_ health: HostSnapshot.Health?) -> some View {
        DashboardModule(title: "後台服務", icon: "server.rack", tint: .blue, fillsHeight: true) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 7) {
                    ServiceSignal(title: serviceStateTitle, level: serviceSignalLevel)
                    Spacer(minLength: 0)
                    Button {
                        if serviceState == .running {
                            confirmRestart = true
                        } else {
                            Task { await recoverService(allowRestart: false) }
                        }
                    } label: {
                        Label(serviceState == .running ? "重新啟動" : "啟動", systemImage: "power")
                    }
                    .help(serviceState == .running ? "重新啟動" : "啟動")
                    .disabled(serviceBusy || loading || adminBusy || serviceState == nil || serviceState == .unavailable)
                    Button {
                        Task { await loadServiceLogs() }
                    } label: {
                        Label("錯誤紀錄", systemImage: "doc.text.magnifyingglass")
                    }
                    .help("錯誤紀錄")
                    .popover(isPresented: $showingLogs, arrowEdge: .bottom) {
                        ServiceLogView(events: logEvents, fileUnavailable: logUnavailable)
                    }
                }
                .labelStyle(.iconOnly)
                .controlSize(.small)
                HStack(spacing: 5) {
                    if let start = health?.serviceStartedAt {
                        compactElapsed(since: start, event: "啟動")
                    } else if health != nil {
                        Text("尚未回報啟動時間").font(DashboardTypography.note).foregroundStyle(.secondary)
                    }
                    if let health {
                        Spacer(minLength: 0)
                        Text(health.busy ? "處理中" : "閒置")
                            .font(DashboardTypography.note)
                            .foregroundStyle(.secondary)
                            .help(health.admin ? "管理者" : "一般裝置")
                    }
                }
            }
        }
        .confirmationDialog("重新啟動後台？", isPresented: $confirmRestart) {
            Button("重新啟動", role: .destructive) {
                Task { await recoverService(allowRestart: true) }
            }
        } message: {
            Text("後台會短暫中斷。有排隊、處理中或上傳中的工作時會取消操作。")
        }
        .alert("後台服務", isPresented: Binding(
            get: { serviceMessage != nil },
            set: { if !$0 { serviceMessage = nil } }
        )) {
            Button("好", role: .cancel) { serviceMessage = nil }
        } message: {
            Text(serviceMessage ?? "")
        }
    }

    private var serviceSignalLevel: ServiceSignal.Level {
        switch serviceState {
        case .running: .normal
        case .loaded, .unloaded: .stopped
        case .unavailable, nil: .pending
        }
    }

    private var serviceStateTitle: String {
        switch serviceState {
        case .running: "執行中"
        case .loaded: "已載入・未執行"
        case .unloaded: "尚未載入"
        case .unavailable: "無法取得服務狀態"
        case nil: "正在檢查"
        }
    }

    private func recoverService(allowRestart: Bool) async {
        guard !serviceBusy else { return }
        serviceBusy = true
        defer { serviceBusy = false }
        do {
            let recovered = try await localService.recover(allowRestart: allowRestart, hostBusy: snapshot?.health.busy == true)
            serviceState = await localService.state()
            if recovered {
                clearSnapshot()
                await refresh()
            }
        } catch {
            serviceState = await localService.state()
            switch error {
            case LocalService.ServiceError.activeJobs:
                serviceMessage = "仍有工作在排隊或處理中。等工作完成後再重新啟動。"
            case LocalService.ServiceError.unreadableJobs:
                serviceMessage = "無法確認佇列是否空閒，可能仍有檔案上傳。這次沒有重新啟動。"
            case LocalService.ServiceError.missingAgent:
                serviceMessage = "找不到大D的主機啟動設定，請確認主機已安裝。"
            case LocalService.ServiceError.statusUnavailable:
                serviceMessage = "無法讀取 launchd 狀態，請確認正在使用安裝主機的 macOS 帳號。"
            default:
                serviceMessage = "launchd 未能啟動後台。請查看錯誤紀錄。"
            }
        }
    }

    private func loadServiceLogs() async {
        do {
            logEvents = try await localService.recentEvents()
            logUnavailable = false
        } catch {
            logEvents = []
            logUnavailable = true
        }
        showingLogs = true
    }

    private func modelStatusModule(_ data: HostSnapshot?) -> some View {
        let health = data?.health
        let level: ServiceSignal.Level = switch health?.state {
        case "ready": .normal
        case "error": .stopped
        default: .pending
        }
        return DashboardModule(title: "模型上線", icon: "cpu", tint: .purple, fillsHeight: true) {
            VStack(alignment: .leading, spacing: 4) {
                ServiceSignal(title: health.map { modelState($0.state) } ?? "等待主機連線", level: level)
                if let models = data?.models {
                    primaryModelName("語音辨識", model: models.asr)
                    primaryModelName("語言模型", model: models.llm)
                }
                if let date = health?.modelsReadyAt {
                    compactElapsed(since: date, event: "就緒")
                } else if health?.state == "ready" {
                    Text("尚未回報就緒時間").font(DashboardTypography.note).foregroundStyle(.secondary)
                }
            }
        }
    }

    private func primaryModelName(_ title: String, model: String) -> some View {
        let name = model.components(separatedBy: "（").first ?? model
        return HStack(spacing: 6) {
            Text(title).foregroundStyle(.secondary)
            Text(name).fontWeight(.semibold).help(model)
        }
        .font(DashboardTypography.note)
        .lineLimit(1)
        .minimumScaleFactor(0.85)
    }

    private func stunStatusModule(_ stats: HostSnapshot.TalkStats?) -> some View {
        DashboardModule(title: "STUN", icon: "network", tint: .teal, fillsHeight: true) {
            VStack(alignment: .leading, spacing: 4) {
                if let stats {
                    ServiceSignal(title: stats.stunRunning ? "執行中" : "未啟動",
                                  level: stats.stunRunning ? .normal : .stopped)
                } else {
                    ServiceSignal(title: "尚未取得狀態", level: .pending)
                }
                Text("遠距通話直連輔助")
                    .font(DashboardTypography.note.weight(.semibold))
                Text("預設連接埠 UDP 3478")
                    .font(DashboardTypography.note).foregroundStyle(.secondary)
                if stats?.stunRunning == true {
                    Text("主機已啟動，外網可達性未檢測")
                        .font(DashboardTypography.note).foregroundStyle(.secondary)
                        .lineLimit(1).minimumScaleFactor(0.8)
                }
            }
        }
    }

    private func compactElapsed(since date: Date, event: String) -> some View {
        TimelineView(.periodic(from: .now, by: 60)) { context in
            let minutes = max(0, Int(context.date.timeIntervalSince(date)) / 60)
            let timestamp = "\(event) \(date.formatted(.dateTime.month().day().hour().minute()))"
            HStack(spacing: 6) {
                Text("\(minutes / 1440) 天 \(minutes % 1440 / 60) 時 \(minutes % 60) 分")
                    .monospacedDigit()
                Text(timestamp).foregroundStyle(.secondary)
            }
            .font(DashboardTypography.note)
            .lineLimit(1)
            .minimumScaleFactor(0.8)
            .help(timestamp)
        }
    }

    private func reportsModule(_ data: HostSnapshot) -> some View {
        DashboardModule(title: "報告與飲食分析", icon: "doc.text", tint: .blue) {
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 6) {
                    Text("排隊與處理中 \(data.health.queue) 筆").fontWeight(.semibold)
                    Spacer(minLength: 4)
                    Label(waitLabel(data.health.waitSec), systemImage: "clock")
                        .foregroundStyle(.secondary)
                        .help("新工作估計等待")
                        .accessibilityLabel("新工作估計等待 \(waitLabel(data.health.waitSec))")
                }
                .font(DashboardTypography.note)
                workChart(data.jobs)
                Button("工作佇列") { showingQueue = true }
                    .controlSize(.mini)
                    .popover(isPresented: $showingQueue, arrowEdge: .bottom) {
                        workModule(data.jobs)
                            .padding(10)
                            .frame(width: 500)
                    }
            }
        }
    }

    @ViewBuilder
    private func workChart(_ jobs: [HostSnapshot.Job]) -> some View {
        if jobs.isEmpty {
            Text("目前沒有工作").font(DashboardTypography.note).foregroundStyle(.secondary)
        } else {
            let counts = Dictionary(grouping: jobs) { JobStatus(state: $0.state) }
                .mapValues(\.count)
            let largest = counts.values.max() ?? 1
            VStack(spacing: 2) {
                ForEach(JobStatus.allCases) { status in
                    if let count = counts[status] {
                        HStack(spacing: 6) {
                            Text(status.title).frame(width: 44, alignment: .leading)
                            GeometryReader { bar in
                                Capsule().fill(status.color.opacity(0.14))
                                    .overlay(alignment: .leading) {
                                        Capsule().fill(status.color.gradient)
                                            .frame(width: bar.size.width * CGFloat(count) / CGFloat(largest))
                                    }
                            }
                            .frame(height: 4)
                            .accessibilityHidden(true)
                            Text(count, format: .number).monospacedDigit()
                                .frame(minWidth: 19, alignment: .trailing)
                        }
                        .font(DashboardTypography.note)
                        .accessibilityElement(children: .combine)
                    }
                }
            }
            .accessibilityLabel("可見工作的狀態分布")
        }
    }

    private func modelOptionRow(
        _ title: String, options: [HostSnapshot.Model], currentID: String?, speech: Bool
    ) -> some View {
        HStack {
            Text(title).font(DashboardTypography.body.weight(.medium))
            Spacer(minLength: 4)
            if options.isEmpty {
                Text("主機未回報可用模型").font(DashboardTypography.note).foregroundStyle(.secondary)
            } else {
                ModelOptionsButton(
                    options: options, currentID: currentID,
                    select: canManage ? { model in
                        pendingChange = AdminChange(action: speech ? .asr(model.id) : .llm(model.id),
                                                    title: "切換模型", detail: model.label)
                    } : nil
                )
                .disabled(adminBusy || serviceBusy || snapshot?.health.state == "loading")
            }
        }
    }

    private func workModule(_ jobs: [HostSnapshot.Job]) -> some View {
        let visible = jobs.filter { jobFilter == nil || JobStatus(state: $0.state) == jobFilter }
            .sorted { $0.created > $1.created }

        return DashboardModule(title: "工作佇列", icon: "list.bullet.rectangle", tint: .blue) {
            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 7) {
                    pagination(count: visible.count, page: $jobPage, unit: "筆")
                    Spacer(minLength: 5)
                    Picker("狀態", selection: $jobFilter) {
                        Text("全部").tag(nil as JobStatus?)
                        ForEach(JobStatus.allCases) { Text($0.title).tag(Optional($0)) }
                    }
                    .controlSize(.small)
                    .labelsHidden()
                    .fixedSize()
                    .onChange(of: jobFilter) { jobPage = 0 }
                }
                if visible.isEmpty {
                    Text(jobFilter == nil ? "目前沒有工作" : "沒有符合篩選的工作")
                        .font(DashboardTypography.note).foregroundStyle(.secondary)
                } else {
                    ForEach(pageItems(visible, page: jobPage)) { job in jobRow(job) }
                }
            }
        }
    }

    private func jobRow(_ job: HostSnapshot.Job) -> some View {
        let state = JobStatus(state: job.state)
        return HStack(spacing: 6) {
            Label(state.title, systemImage: "circle.fill")
                .foregroundStyle(state.color)
                .fixedSize()
            Text(job.id).monospaced()
                .lineLimit(1).truncationMode(.middle).help(job.id)
                .textSelection(.enabled)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let ahead = job.ahead {
                Text("前方 \(ahead) 筆").fixedSize()
            }
            if let seconds = job.waitSec {
                Text(waitLabel(seconds)).fixedSize().help("預估剩餘")
            }
            Text(job.created, format: .dateTime.month().day().hour().minute())
                .fixedSize().help("建立時間")
            if canManage {
                Button {
                    pendingChange = AdminChange(
                        action: .deleteJob(job.id), title: "刪除工作",
                        detail: "將取消或刪除主機上的這筆工作與結果。此操作無法復原。"
                    )
                } label: {
                    Image(systemName: "trash")
                }
                .buttonStyle(.borderless)
                .help("刪除工作")
                .accessibilityLabel("刪除工作")
                .disabled(!canSubmitChange)
            }
        }
        .font(DashboardTypography.note)
        .padding(.vertical, 4)
        .padding(.horizontal, 6)
        .background(.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 5))
    }

    private func deviceModule(_ data: HostSnapshot.Devices) -> some View {
        DashboardModule(title: "配對裝置", icon: "iphone", tint: .teal) {
            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 7) {
                    Text("\(data.devices.count) 台").foregroundStyle(.secondary)
                    Spacer(minLength: 5)
                    Label(data.passwordSet ? "已設定配對密碼" : "尚未設定配對密碼",
                          systemImage: data.passwordSet ? "lock.fill" : "lock.open")
                        .foregroundStyle(.secondary)
                }
                .font(DashboardTypography.note)
                if data.devices.isEmpty {
                    Text("沒有可見的配對裝置").font(DashboardTypography.note).foregroundStyle(.secondary)
                } else {
                    ScrollView {
                        LazyVStack(spacing: 4) {
                            ForEach(data.devices) { device in
                                HStack(spacing: 6) {
                                    VStack(alignment: .leading, spacing: 3) {
                                        Text(device.name).font(DashboardTypography.body.weight(.semibold))
                                            .lineLimit(1).help(device.name)
                                        HStack(spacing: 5) {
                                            Text(device.admin ? "管理者" : "一般裝置")
                                            if let lastSeen = device.lastSeen {
                                                Text(lastSeen, format: .dateTime.month().day().hour().minute())
                                                    .help("最後連線")
                                            } else {
                                                Text("無連線紀錄")
                                            }
                                        }
                                        .font(DashboardTypography.note).foregroundStyle(.secondary)
                                        .lineLimit(1)
                                        .minimumScaleFactor(0.8)
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    if canManage {
                                        Menu {
                                            Button(device.admin ? "改為一般裝置" : "設為管理者") {
                                                pendingChange = AdminChange(
                                                    action: .deviceRole(device.id, !device.admin),
                                                    title: device.admin ? "改為一般裝置" : "設為管理者",
                                                    detail: device.name
                                                )
                                            }
                                            Button("停用裝置", role: .destructive) {
                                                pendingChange = AdminChange(
                                                    action: .revokeDevice(device.id), title: "停用裝置",
                                                    detail: "「\(device.name)」將失去存取權，必須重新配對。"
                                                )
                                            }
                                        } label: {
                                            Image(systemName: "ellipsis.circle")
                                        }
                                        .menuStyle(.borderlessButton)
                                        .menuIndicator(.hidden)
                                        .fixedSize()
                                        .accessibilityLabel("管理裝置")
                                        .disabled(!canSubmitChange)
                                    }
                                }
                                .font(DashboardTypography.note)
                                .padding(.vertical, 4)
                                .padding(.horizontal, 6)
                                .background(.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 5))
                            }
                        }
                    }
                    .frame(height: min(CGFloat(data.devices.count) * 50, 154))
                }
            }
        }
    }

    private func pageItems<Item>(_ items: [Item], page: Int) -> ArraySlice<Item> {
        let index = min(page, lastPage(for: items.count))
        return items.dropFirst(index * pageSize).prefix(pageSize)
    }

    private func lastPage(for count: Int) -> Int {
        max(0, (count - 1) / pageSize)
    }

    private func pagination(count: Int, page: Binding<Int>, unit: String) -> some View {
        let last = lastPage(for: count)
        let index = min(page.wrappedValue, last)
        return HStack(spacing: 5) {
            Text("\(count) \(unit)").foregroundStyle(.secondary)
            if last > 0 {
                Button { page.wrappedValue = index - 1 } label: {
                    Image(systemName: "chevron.left")
                }
                .accessibilityLabel("上一頁")
                .disabled(index == 0)
                Text("\(index + 1)/\(last + 1)").monospacedDigit()
                Button { page.wrappedValue = index + 1 } label: {
                    Image(systemName: "chevron.right")
                }
                .accessibilityLabel("下一頁")
                .disabled(index == last)
            }
        }
        .font(DashboardTypography.note)
        .controlSize(.mini)
    }

    private func modelState(_ state: String) -> String {
        switch state {
        case "ready": "就緒"
        case "loading": "載入中"
        case "error": "模型錯誤"
        default: "未知"
        }
    }

    private func waitLabel(_ seconds: Int?) -> String {
        guard let seconds else { return "—" }
        if seconds < 60 { return "\(seconds) 秒" }
        return "\(seconds / 60) 分 \(seconds % 60) 秒"
    }

    private func apply(_ change: AdminChange) async {
        guard canSubmitChange, let connection = activeConnection else { return }
        adminBusy = true
        defer { adminBusy = false }
        do {
            try await connection.client.apply(change.action)
            // Any in-flight foreground read may represent the pre-change state.
            while loading {
                try await Task.sleep(for: .milliseconds(100))
            }
            await refresh()
        } catch HostError.http(400) {
            adminMessage = "主機拒絕這項變更，請檢查模型或裝置權限。"
        } catch HostError.http(404) {
            adminMessage = "這筆資料已不存在，請重新整理。"
        } catch {
            adminMessage = "操作未完成，請先重新整理以確認主機狀態。"
        }
    }

    private func clearSnapshot() {
        snapshot = nil
        activeConnection = nil
        updated = nil
        error = nil
        jobPage = 0
    }

    private func refresh() async {
        guard !loading, !Task.isCancelled else { return }
        loading = true
        defer { loading = false }

        let state = await localService.state()
        guard !Task.isCancelled else { return }
        serviceState = state

        let connection: HostConnection
        if let manualConnection {
            connection = manualConnection
        } else {
            guard state == .running else {
                clearSnapshot()
                return
            }
            do {
                connection = try HostConnection.local()
            } catch {
                clearSnapshot()
                self.error = "無法讀取本機主機設定，可改用手動連線。"
                return
            }
        }

        do {
            let result = try await connection.client.snapshot()
            guard !Task.isCancelled else { return }
            snapshot = result
            activeConnection = connection
            updated = .now
            error = nil
        } catch {
            guard !Task.isCancelled else { return }
            clearSnapshot()
            switch error {
            case let hostError as HostError: self.error = hostError.localizedDescription
            case is DecodingError: self.error = HostError.invalidResponse.localizedDescription
            default: self.error = "無法連上本機的大D主機，請確認服務已啟動且連接埠正確。"
            }
        }
    }
}


private struct ModelOptionsButton: View {
    let options: [HostSnapshot.Model]
    let currentID: String?
    let select: ((HostSnapshot.Model) -> Void)?
    @State private var showing = false

    var body: some View {
        Button {
            showing.toggle()
        } label: {
            Label("\(options.count) 個可用模型", systemImage: "list.bullet")
        }
        .controlSize(.small)
        .popover(isPresented: $showing, arrowEdge: .bottom) {
            VStack(alignment: .leading, spacing: 8) {
                ForEach(options) { option in
                    if let select, option.id != currentID {
                        Button {
                            showing = false
                            select(option)
                        } label: {
                            Label(option.label, systemImage: "cpu").font(DashboardTypography.body)
                        }
                    } else {
                        Label(option.label, systemImage: option.id == currentID ? "checkmark.circle.fill" : "cpu")
                            .font(DashboardTypography.body)
                    }
                }
            }
            .padding(12)
            .frame(maxWidth: 360, alignment: .leading)
        }
    }
}
