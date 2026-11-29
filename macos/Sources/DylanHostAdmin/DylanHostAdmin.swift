import Charts
import SwiftUI

@main
struct DylanHostAdmin: App {
    var body: some Scene {
        WindowGroup("大D的主機") {
            HostView()
        }
        .defaultSize(width: 1060, height: 700)
    }
}

private struct HostView: View {
    @State private var port = "8765"
    @State private var token = ""
    @State private var snapshot: HostSnapshot?
    @State private var updated: Date?
    @State private var error: String?
    @State private var loading = false

    @State private var jobFilter: JobStatus?
    @State private var showingConnection = false
    @State private var draftPort = ""
    @State private var draftToken = ""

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
        ScrollView {
            dashboard(snapshot)
                .padding(22)
                .frame(maxWidth: 1320)
                .frame(maxWidth: .infinity)
        }
        .frame(minWidth: 760, minHeight: 520)
        .toolbar {
            ToolbarItemGroup {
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
                .disabled(loading || token.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                Button(action: configureConnection) {
                    Label("本機連線設定", systemImage: "slider.horizontal.3")
                }
                .help("本機連線設定")
            }
        }
        .sheet(isPresented: $showingConnection) {
            connectionSheet
        }
    }

    private var connectionSheet: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("本機連線設定").font(.title2.bold())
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
                Button("連線") {
                    Task {
                        if port != draftPort || token != draftToken {
                            clearSnapshot()
                        }
                        port = draftPort
                        token = draftToken
                        await refresh()
                        if snapshot != nil { showingConnection = false }
                    }
                }
                .keyboardShortcut(.defaultAction)
                .disabled(loading || draftToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
        .padding(24)
        .frame(width: 410)
        .onDisappear { draftToken = "" }
    }

    private func configureConnection() {
        draftPort = port
        draftToken = token
        showingConnection = true
    }

    private var connectionPrompt: some View {
        ContentUnavailableView {
            Label("連線至大D的主機", systemImage: "server.rack")
        } description: {
            Text("輸入本機連接埠及主機存取碼，開始查看服務狀態。")
        } actions: {
            Button("設定連線", action: configureConnection)
                .buttonStyle(.borderedProminent)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func dashboard(_ data: HostSnapshot?) -> some View {
        LazyVStack(alignment: .leading, spacing: 20) {
            HStack(alignment: .firstTextBaseline) {
                Text("主機總覽").font(.largeTitle.bold())
                    .accessibilityAddTraits(.isHeader)
                Spacer()
                if let updated {
                    Label("更新於 \(updated.formatted(date: .omitted, time: .standard))",
                          systemImage: "checkmark.circle")
                        .foregroundStyle(.secondary)
                }
            }

            SystemResourcesView()

            if let error, !showingConnection {
                Label(error, systemImage: "exclamationmark.triangle")
                    .foregroundStyle(.red)
            }

            if let data {
                serviceTiming(data.health)
                hostOverview(data)
                models(data.models)
                workModule(data.jobs)
                deviceModule(data.devices)
            } else {
                connectionPrompt
            }
        }
    }

    private func serviceTiming(_ health: HostSnapshot.Health) -> some View {
        HStack(spacing: 12) {
            timingModule("後台服務", icon: "server.rack", tint: .blue,
                         date: health.serviceStartedAt, event: "啟動",
                         elapsedLabel: "已運作", unavailable: "主機未回報啟動時間")
            timingModule("模型上線", icon: "cpu", tint: .purple, date: health.modelsReadyAt,
                         event: "就緒", elapsedLabel: "已就緒",
                         unavailable: health.state == "ready" ? "主機未回報就緒時間" : modelState(health.state))
        }
    }

    private func timingModule(
        _ title: String, icon: String, tint: Color, date: Date?,
        event: String, elapsedLabel: String, unavailable: String
    ) -> some View {
        DashboardModule(title: title, icon: icon, tint: tint, minHeight: 121) {
            if let date {
                TimelineView(.periodic(from: .now, by: 60)) { context in
                    let minutes = max(0, Int(context.date.timeIntervalSince(date)) / 60)
                    VStack(alignment: .leading, spacing: 6) {
                        Text("\(minutes / 1440) 天 \(minutes % 1440 / 60) 時 \(minutes % 60) 分")
                            .font(.title2.bold().monospacedDigit())
                            .accessibilityLabel("\(elapsedLabel) \(minutes / 1440) 天 \(minutes % 1440 / 60) 小時 \(minutes % 60) 分")
                        Text("\(event)於 \(date.formatted(date: .abbreviated, time: .standard))")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                }
            } else {
                Label(unavailable, systemImage: "clock")
                    .font(.callout).foregroundStyle(.secondary)
            }
        }
    }

    private func hostOverview(_ data: HostSnapshot) -> some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack(spacing: 12) {
                metric("模型狀態", modelState(data.health.state), "cpu")
                metric("排隊與處理中", "\(data.health.queue) 筆", "tray.full")
                metric("新工作估計等待", waitLabel(data.health.waitSec), "clock")
                metric("可見裝置", "\(data.devices.devices.count) 台", "iphone")
            }

            VStack(alignment: .leading, spacing: 14) {
                Text("可見工作的狀態分布").font(.headline)
                if data.jobs.isEmpty {
                    ContentUnavailableView("目前沒有工作", systemImage: "chart.bar")
                        .frame(height: 155)
                } else {
                    let counts = Dictionary(grouping: data.jobs) { JobStatus(state: $0.state) }
                    let statuses = JobStatus.allCases.filter { counts[$0] != nil }
                    Chart(statuses) { status in
                        BarMark(
                            x: .value("筆數", counts[status]?.count ?? 0),
                            y: .value("狀態", status.title)
                        )
                        .foregroundStyle(status.color.gradient)
                        .cornerRadius(4)
                        .annotation(position: .trailing) {
                            Text("\(counts[status]?.count ?? 0)")
                                .font(.caption.monospacedDigit())
                        }
                    }
                    .chartXScale(range: .plotDimension(endPadding: 30))
                    .chartXAxis { AxisMarks(values: .automatic(minimumStride: 1, desiredCount: 4)) }
                    .frame(height: 155)
                }
            }
            .padding(17)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 12))

            HStack(spacing: 12) {
                metric("工作狀態", data.health.busy ? "處理中" : "閒置", "waveform.path", tint: .teal)
                metric("存取權限", data.health.admin ? "管理者" : "一般裝置", "person.badge.key", tint: .orange)
            }
        }
    }

    private func metric(
        _ label: String, _ value: String, _ icon: String, tint: Color = .accentColor
    ) -> some View {
        DashboardModule(title: label, icon: icon, tint: tint, minHeight: 90) {
            Text(value)
                .font(.title2.bold().monospacedDigit())
                .lineLimit(1)
                .minimumScaleFactor(0.75)
        }
        .accessibilityElement(children: .combine)
    }

    private func models(_ models: HostSnapshot.Models) -> some View {
        HStack(alignment: .top, spacing: 12) {
            modelModule("語音辨識", current: models.asr, icon: "waveform",
                        tint: .teal, options: models.asrOptions)
            modelModule("語言模型", current: models.llm, icon: "cpu",
                        tint: .purple, options: models.llmOptions)
        }
    }

    private func modelModule(
        _ title: String, current: String, icon: String, tint: Color, options: [HostSnapshot.Model]
    ) -> some View {
        DashboardModule(title: title, icon: icon, tint: tint, minHeight: 170) {
            VStack(alignment: .leading, spacing: 10) {
                Label(current, systemImage: "checkmark.circle.fill")
                    .font(.headline)
                    .foregroundStyle(tint)
                    .accessibilityLabel("目前使用 \(current)")
                Divider()
                if options.isEmpty {
                    Text("主機未回報可用模型").font(.callout).foregroundStyle(.secondary)
                } else {
                    Text("可用模型").font(.caption).foregroundStyle(.secondary)
                    ForEach(options) { option in
                        Label(option.label, systemImage: "circle.grid.2x2")
                            .font(.callout)
                    }
                }
            }
        }
    }

    private var detailColumns: [GridItem] {
        [GridItem(.adaptive(minimum: 195), spacing: 12, alignment: .top)]
    }

    private func workModule(_ jobs: [HostSnapshot.Job]) -> some View {
        let visible = jobs.filter { jobFilter == nil || JobStatus(state: $0.state) == jobFilter }
            .sorted { $0.created > $1.created }

        return DashboardModule(title: "工作佇列", icon: "list.bullet.rectangle", tint: .blue, minHeight: 120) {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text("\(visible.count) 筆工作").foregroundStyle(.secondary)
                    Spacer()
                    Picker("狀態", selection: $jobFilter) {
                        Text("全部").tag(nil as JobStatus?)
                        ForEach(JobStatus.allCases) { Text($0.title).tag(Optional($0)) }
                    }
                    .fixedSize()
                }
                if visible.isEmpty {
                    Label(jobFilter == nil ? "目前沒有工作" : "沒有符合篩選的工作", systemImage: "tray")
                        .foregroundStyle(.secondary)
                } else {
                    LazyVGrid(columns: detailColumns, spacing: 12) {
                        ForEach(visible) { job in
                            let state = JobStatus(state: job.state)
                            DashboardModule(title: state.title, icon: "circle.fill", tint: state.color, minHeight: 124) {
                                VStack(alignment: .leading, spacing: 5) {
                                    Text(job.id)
                                        .font(.caption.monospaced())
                                        .textSelection(.enabled)
                                        .lineLimit(1)
                                        .truncationMode(.middle)
                                        .help(job.id)
                                    Label {
                                        Text(job.created, format: .dateTime.month().day().hour().minute())
                                    } icon: {
                                        Image(systemName: "calendar")
                                    }
                                    .accessibilityLabel("建立時間 \(job.created.formatted())")
                                    if let ahead = job.ahead {
                                        Label("前方 \(ahead) 筆", systemImage: "tray.full")
                                    }
                                    if let seconds = job.waitSec {
                                        Label("預估 \(waitLabel(seconds))", systemImage: "clock")
                                    }
                                }
                                .font(.caption)
                            }
                        }
                    }
                }
            }
        }
    }

    private func deviceModule(_ data: HostSnapshot.Devices) -> some View {
        DashboardModule(title: "配對裝置", icon: "iphone", tint: .teal, minHeight: 120) {
            VStack(alignment: .leading, spacing: 12) {
                Label(data.passwordSet ? "配對密碼已設定" : "尚未設定配對密碼",
                      systemImage: data.passwordSet ? "lock.fill" : "lock.open")
                    .foregroundStyle(.secondary)
                if data.devices.isEmpty {
                    Label("沒有可見的配對裝置", systemImage: "iphone")
                        .foregroundStyle(.secondary)
                } else {
                    LazyVGrid(columns: detailColumns, spacing: 12) {
                        ForEach(data.devices) { device in
                            DashboardModule(title: device.name, icon: "iphone", tint: .teal, minHeight: 103) {
                                VStack(alignment: .leading, spacing: 6) {
                                    Label(device.admin ? "管理者" : "一般裝置",
                                          systemImage: device.admin ? "person.badge.key" : "person")
                                    if let lastSeen = device.lastSeen {
                                        Text("最後連線 \(lastSeen.formatted(date: .abbreviated, time: .shortened))")
                                            .foregroundStyle(.secondary)
                                    } else {
                                        Text("無最後連線紀錄").foregroundStyle(.secondary)
                                    }
                                }
                                .font(.caption)
                            }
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
