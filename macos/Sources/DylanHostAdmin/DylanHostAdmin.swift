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

    @State private var page: Page? = .overview
    @State private var jobFilter: JobStatus?
    @State private var showingConnection = false
    @State private var draftPort = ""
    @State private var draftToken = ""

    private enum Page: String, CaseIterable, Identifiable {
        case overview = "主機概況"
        case jobs = "工作佇列"
        case devices = "配對裝置"
        case models = "模型"

        var id: Self { self }

        var icon: String {
            switch self {
            case .overview: "gauge.with.dots.needle.50percent"
            case .jobs: "list.bullet.rectangle"
            case .devices: "desktopcomputer.and.iphone"
            case .models: "cpu"
            }
        }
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
        NavigationSplitView {
            List(Page.allCases, selection: $page) { item in
                Label(item.rawValue, systemImage: item.icon).tag(item)
            }
            .listStyle(.sidebar)
            .navigationSplitViewColumnWidth(min: 175, ideal: 205)
            .safeAreaInset(edge: .bottom) {
                HStack(spacing: 8) {
                    Circle()
                        .fill(snapshot == nil ? Color.secondary : Color.green)
                        .frame(width: 7, height: 7)
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(snapshot == nil ? "尚未連線" : "本機主機")
                            .font(.callout.weight(.medium))
                        if let updated {
                            Text("更新於 \(updated.formatted(date: .omitted, time: .standard))")
                                .font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    Spacer()
                }
                .padding(14)
            }
        } detail: {
            VStack(alignment: .leading, spacing: 0) {
                if let error, !showingConnection {
                    Label(error, systemImage: "exclamationmark.triangle")
                        .foregroundStyle(.red)
                        .padding(.horizontal, 22).padding(.top, 12)
                }
                switch (page ?? .overview, snapshot) {
                case (.overview, _): overview(snapshot)
                case (.jobs, let data?): workPage(data.jobs)
                case (.devices, let data?): devices(data.devices)
                case (.models, let data?): models(data.models)
                default: connectionPrompt
                }
            }
            .navigationTitle((page ?? .overview).rawValue)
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
                    .disabled(loading || snapshot == nil)
                    Button(action: configureConnection) {
                        Label("本機連線設定", systemImage: "slider.horizontal.3")
                    }
                    .help("本機連線設定")
                }
            }
        }
        .frame(minWidth: 810, minHeight: 520)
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

    private func overview(_ data: HostSnapshot?) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                SystemResourcesView()
                if let data {
                    hostOverview(data)
                } else {
                    connectionPrompt
                }
            }
            .padding(22)
        }
    }

    private func hostOverview(_ data: HostSnapshot) -> some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack(spacing: 12) {
                metric("模型狀態", modelState(data.health.state), "cpu")
                metric("排隊與處理中", "\(data.health.queue) 筆", "tray.full")
                metric("新工作估計等待", waitLabel(data.health.waitSec), "clock")
                metric("可見裝置", "\(data.devices.devices.count) 台", "desktopcomputer.and.iphone")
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
        ScrollView {
            HStack(alignment: .top, spacing: 12) {
                modelModule("語音辨識", current: models.asr, icon: "waveform",
                            tint: .teal, options: models.asrOptions)
                modelModule("語言模型", current: models.llm, icon: "cpu",
                            tint: .purple, options: models.llmOptions)
            }
            .padding(22)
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

    private func workPage(_ jobs: [HostSnapshot.Job]) -> some View {
        let visible = jobs.filter { jobFilter == nil || JobStatus(state: $0.state) == jobFilter }
        return VStack(alignment: .leading, spacing: 0) {
            HStack {
                Text("\(visible.count) 筆工作").foregroundStyle(.secondary)
                Spacer()
                Picker("狀態", selection: $jobFilter) {
                    Text("全部").tag(nil as JobStatus?)
                    ForEach(JobStatus.allCases) { Text($0.title).tag(Optional($0)) }
                }
                .fixedSize()
            }
            .padding(12)
            Divider()
            queue(visible)
        }
    }

    @ViewBuilder
    private func queue(_ jobs: [HostSnapshot.Job]) -> some View {
        if jobs.isEmpty {
            ContentUnavailableView("目前沒有工作", systemImage: "tray")
        } else {
            Table(jobs.sorted { $0.created > $1.created }) {
                TableColumn("工作編號", value: \.id)
                TableColumn("狀態") { job in
                    let state = JobStatus(state: job.state)
                    Label(state.title, systemImage: "circle.fill")
                        .foregroundStyle(state.color)
                }.width(85)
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
