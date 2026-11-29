import SwiftUI

@main
struct DylanHostAdmin: App {
    var body: some Scene {
        WindowGroup("大D的主機") {
            HostView()
        }
        .defaultSize(width: 1050, height: 565)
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
    @State private var jobPage = 0
    @State private var devicePage = 0
    private let pageSize = 2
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
        dashboard(snapshot)
            .padding(12)
            .frame(minWidth: 930, minHeight: 550, alignment: .top)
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
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                Text("主機總覽").font(.title2.bold())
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
                HStack(alignment: .top, spacing: 8) {
                    timingModule("後台服務", icon: "server.rack", tint: .blue,
                                 date: data.health.serviceStartedAt, event: "啟動",
                                 fallback: "尚未回報啟動時間",
                                 status: data.health.busy ? "處理中" : "閒置",
                                 detail: data.health.admin ? "管理者" : "一般裝置")
                    timingModule("模型上線", icon: "cpu", tint: .purple,
                                 date: data.health.modelsReadyAt, event: "就緒",
                                 fallback: "尚未回報就緒時間",
                                 status: modelState(data.health.state))
                    queueSummary(data.health)
                }
                HStack(alignment: .top, spacing: 8) {
                    modelModule("語音辨識", current: data.models.asr, icon: "waveform",
                                tint: .teal, options: data.models.asrOptions)
                    modelModule("語言模型", current: data.models.llm, icon: "cpu",
                                tint: .purple, options: data.models.llmOptions)
                    workChart(data.jobs)
                }
                HStack(alignment: .top, spacing: 8) {
                    workModule(data.jobs)
                    deviceModule(data.devices)
                }
            } else {
                connectionPrompt
            }
        }
    }

    private func timingModule(
        _ title: String, icon: String, tint: Color, date: Date?,
        event: String, fallback: String, status: String, detail: String? = nil
    ) -> some View {
        DashboardModule(title: title, icon: icon, tint: tint) {
            VStack(alignment: .leading, spacing: 4) {
                if let date {
                    TimelineView(.periodic(from: .now, by: 60)) { context in
                        let minutes = max(0, Int(context.date.timeIntervalSince(date)) / 60)
                        Text("\(minutes / 1440) 天 \(minutes % 1440 / 60) 時 \(minutes % 60) 分")
                            .font(.headline.monospacedDigit())
                    }
                    Text("\(event) \(date.formatted(date: .abbreviated, time: .shortened))")
                        .font(.caption).foregroundStyle(.secondary)
                } else {
                    Text(fallback).font(.caption).foregroundStyle(.secondary)
                }
                HStack(spacing: 8) {
                    Label(status, systemImage: "circle.fill").foregroundStyle(tint)
                    if let detail { Text(detail).foregroundStyle(.secondary) }
                }
                .font(.caption)
            }
        }
    }

    private func queueSummary(_ health: HostSnapshot.Health) -> some View {
        DashboardModule(title: "排隊與處理中", icon: "tray.full", tint: .blue) {
            HStack(spacing: 16) {
                VStack(alignment: .leading, spacing: 3) {
                    Text("\(health.queue) 筆").font(.title3.bold().monospacedDigit())
                    Text("進行中").font(.caption).foregroundStyle(.secondary)
                }
                Divider().frame(height: 30)
                VStack(alignment: .leading, spacing: 3) {
                    Text(waitLabel(health.waitSec)).font(.title3.bold().monospacedDigit())
                    Text("新工作估計等待").font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }

    private func workChart(_ jobs: [HostSnapshot.Job]) -> some View {
        DashboardModule(title: "工作分布", icon: "chart.bar", tint: .blue) {
            if jobs.isEmpty {
                Text("目前沒有工作").font(.caption).foregroundStyle(.secondary)
            } else {
                let counts = Dictionary(grouping: jobs) { JobStatus(state: $0.state) }
                    .mapValues(\.count)
                let largest = counts.values.max() ?? 1
                VStack(spacing: 2) {
                    ForEach(JobStatus.allCases) { status in
                        if let count = counts[status] {
                            HStack(spacing: 6) {
                                Text(status.title).frame(width: 34, alignment: .leading)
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
                            .font(.caption2)
                            .accessibilityElement(children: .combine)
                        }
                    }
                }
                .accessibilityLabel("可見工作的狀態分布")
            }
        }
    }

    private func modelModule(
        _ title: String, current: String, icon: String, tint: Color, options: [HostSnapshot.Model]
    ) -> some View {
        DashboardModule(title: title, icon: icon, tint: tint) {
            VStack(alignment: .leading, spacing: 4) {
                Text(current).font(.callout.weight(.semibold))
                    .lineLimit(2)
                    .help(current)
                    .accessibilityLabel("目前使用 \(current)")
                if options.isEmpty {
                    Text("主機未回報可用模型").font(.caption).foregroundStyle(.secondary)
                } else {
                    ModelOptionsButton(options: options)
                }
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
                        .font(.caption).foregroundStyle(.secondary)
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
        }
        .font(.caption)
        .padding(.vertical, 4)
        .padding(.horizontal, 6)
        .background(.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 5))
    }

    private func deviceModule(_ data: HostSnapshot.Devices) -> some View {
        DashboardModule(title: "配對裝置", icon: "iphone", tint: .teal) {
            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 7) {
                    pagination(count: data.devices.count, page: $devicePage, unit: "台")
                    Spacer(minLength: 5)
                    Label(data.passwordSet ? "已設定配對密碼" : "尚未設定配對密碼",
                          systemImage: data.passwordSet ? "lock.fill" : "lock.open")
                        .foregroundStyle(.secondary)
                }
                .font(.caption)
                if data.devices.isEmpty {
                    Text("沒有可見的配對裝置").font(.caption).foregroundStyle(.secondary)
                } else {
                    ForEach(pageItems(data.devices, page: devicePage)) { device in
                        HStack(spacing: 6) {
                            Text(device.name).fontWeight(.medium)
                                .lineLimit(1).help(device.name)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Label(device.admin ? "管理者" : "一般裝置",
                                  systemImage: device.admin ? "person.badge.key" : "person")
                                .fixedSize()
                            if let lastSeen = device.lastSeen {
                                Text(lastSeen, format: .dateTime.month().day().hour().minute())
                                    .fixedSize().help("最後連線")
                            } else {
                                Text("無連線紀錄").foregroundStyle(.secondary).fixedSize()
                            }
                        }
                        .font(.caption)
                        .padding(.vertical, 4)
                        .padding(.horizontal, 6)
                        .background(.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 5))
                    }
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
        .font(.caption)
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

    private func clearSnapshot() {
        snapshot = nil
        updated = nil
        error = nil
        jobPage = 0
        devicePage = 0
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


private struct ModelOptionsButton: View {
    let options: [HostSnapshot.Model]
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
                    Label(option.label, systemImage: "cpu").font(.callout)
                }
            }
            .padding(12)
            .frame(maxWidth: 360, alignment: .leading)
        }
    }
}
