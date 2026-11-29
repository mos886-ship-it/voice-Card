import SwiftUI

struct UsagePanel: View {
    let client: HostClient
    let devices: [HostSnapshot.Device]

    @State private var assigning = false
    @State private var directory = UsageDirectory(people: [], assignments: [:])
    @State private var rangeEnd = Date.now
    @State private var days = 1
    @State private var subject: String
    @State private var feature = ""
    @State private var page = 0
    @State private var summary: UsageSummary?
    @State private var selection: UsageSummary.Operation?
    @State private var detail: UsageDetail?
    @State private var detailError = false
    @State private var device = ""
    @State private var owner = ""
    @State private var newName = ""
    @State private var saving = false
    @State private var error: String?
    @State private var revision = 0

    init(client: HostClient, devices: [HostSnapshot.Device], subject: String = "") {
        self.client = client
        self.devices = devices
        _subject = State(initialValue: subject)
    }

    private var filter: UsageFilter {
        .init(end: rangeEnd, days: days, subject: subject, feature: feature, page: page)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("AI 用量").font(DashboardTypography.section)
                Spacer()
                Picker("顯示", selection: $assigning) {
                    Text("用量明細").tag(false)
                    Text("使用者與裝置").tag(true)
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                .fixedSize()
            }
            if let error { Label(error, systemImage: "exclamationmark.circle").foregroundStyle(.red) }
            if assigning {
                assignment
            } else {
                usage
            }
            Spacer(minLength: 0)
        }
        .padding(14)
        .frame(width: 600, height: 475, alignment: .topLeading)
        .task(id: revision) { await loadDirectory() }
        .task(id: filter) { await loadSummary() }
        .task(id: selection?.id) { await loadDetail() }
    }

    private var subjectOptions: [String] {
        var options = summary?.subjects ?? []
        if !subject.isEmpty && !options.contains(subject) { options.append(subject) }
        return options
    }

    private var usage: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                DatePicker("截止日", selection: $rangeEnd, displayedComponents: .date)
                Picker("期間", selection: $days) {
                    Text("1 天").tag(1)
                    Text("7 天").tag(7)
                    Text("30 天").tag(30)
                }
                .fixedSize()
                Button {
                    Task { await loadSummary() }
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .accessibilityLabel("重新整理")
            }
            HStack {
                Picker("使用者", selection: $subject) {
                    Text("全部").tag("")
                    ForEach(subjectOptions, id: \.self) { id in
                        Text(directory.name(for: id, devices: devices)).tag(id)
                    }
                }
                Picker("功能", selection: $feature) {
                    Text("全部").tag("")
                    ForEach(UsageFeature.allCases) { Text($0.title).tag($0.rawValue) }
                }
            }
            .onChange(of: subject) { page = 0 }
            .onChange(of: feature) { page = 0 }
            .onChange(of: rangeEnd) { page = 0 }
            .onChange(of: days) { page = 0 }

            if let summary {
                HStack {
                    Label("\(summary.total.inputTokens) 輸入", systemImage: "arrow.down")
                    Label("\(summary.total.outputTokens) 輸出", systemImage: "arrow.up")
                    Text("\(summary.total.calls) 次呼叫")
                    Spacer()
                    if summary.total.estimated > 0 { Text("\(summary.total.estimated) 次估算") }
                    if summary.total.unknown > 0 { Text("\(summary.total.unknown) 次未取得") }
                    if summary.total.failed > 0 { Text("\(summary.total.failed) 次未完成") }
                }
                .font(DashboardTypography.note.monospacedDigit())
                if summary.operations.isEmpty {
                    ContentUnavailableView("這段期間沒有可見用量", systemImage: "chart.bar")
                } else if let selection {
                    operationDetail(selection)
                } else {
                    ScrollView {
                        LazyVStack(spacing: 4) {
                            ForEach(summary.operations) { operation in
                                operationRow(operation)
                            }
                        }
                    }
                    HStack {
                        Button("上一頁") { page -= 1 }.disabled(page == 0)
                        Text("\(page + 1)").monospacedDigit()
                        Button("下一頁") { page += 1 }.disabled(!summary.hasMore)
                    }
                    .controlSize(.small)
                }
            } else if error == nil {
                ProgressView().controlSize(.small)
            }
        }
    }

    private func operationRow(_ operation: UsageSummary.Operation) -> some View {
        Button {
            detail = nil
            detailError = false
            selection = operation
        } label: {
            HStack {
                VStack(alignment: .leading, spacing: 3) {
                    Text(UsageFeature(rawValue: operation.feature)?.title ?? operation.feature)
                    Text(directory.name(for: operation.subject, devices: devices))
                        .font(DashboardTypography.note).foregroundStyle(.secondary)
                }
                Spacer()
                Text(operation.at, format: .dateTime.month().day().hour().minute())
                Text(operation.unknown == operation.calls ? "未取得" : "\(operation.inputTokens + operation.outputTokens) token")
                    .monospacedDigit()
                Image(systemName: "chevron.right")
            }
            .padding(5)
            .background(.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 5))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .font(DashboardTypography.body)
    }

    private func operationDetail(_ operation: UsageSummary.Operation) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Button("返回用量清單") { selection = nil }
                Text(operation.id).font(DashboardTypography.note.monospaced()).textSelection(.enabled)
            }
            if let detail {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 4) {
                        ForEach(detail.events) { event in
                            HStack(spacing: 8) {
                                Text(event.model)
                                Spacer()
                                Text(event.inputTokens.map(String.init) ?? "—").monospacedDigit()
                                Text(event.outputTokens.map(String.init) ?? "—").monospacedDigit()
                                Text(quality(event.quality)).foregroundStyle(.secondary)
                                if event.status != "ok" { Text("未完成").foregroundStyle(.orange) }
                            }
                            .font(DashboardTypography.note)
                            .padding(5)
                        }
                    }
                }
                .safeAreaInset(edge: .top) {
                    Text("模型 · 輸入 token · 輸出 token · 計量來源")
                        .font(DashboardTypography.note).foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            } else if detailError {
                Text("無法讀取呼叫明細").foregroundStyle(.secondary)
            } else {
                ProgressView().controlSize(.small)
            }
        }
    }

    private var assignment: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("裝置歸屬只影響之後送出的工作。").foregroundStyle(.secondary)
            Picker("配對裝置", selection: $device) {
                Text("選擇裝置").tag("")
                ForEach(devices) { Text($0.name).tag($0.id) }
            }
            .onChange(of: device) { selectCurrentOwner() }
            if !device.isEmpty {
                Picker("使用者", selection: $owner) {
                    Text("未歸屬").tag("")
                    ForEach(directory.people) { Text($0.name).tag($0.id) }
                    Text("建立使用者").tag("new")
                }
                if owner == "new" {
                    TextField("使用者名稱", text: $newName)
                }
                Button("儲存歸屬") { Task { await saveAssignment() } }
                    .disabled(saving || (owner == "new" && nameToSave.isEmpty))
            }
        }
    }

    private var nameToSave: String { newName.trimmingCharacters(in: .whitespacesAndNewlines) }

    private func selectCurrentOwner() {
        owner = directory.assignments[device] ?? ""
        newName = ""
    }

    private func loadDirectory() async {
        do {
            directory = try await client.usageDirectory()
            if assigning && !device.isEmpty { selectCurrentOwner() }
        } catch {
            if !Task.isCancelled { self.error = "無法讀取使用者與裝置歸屬" }
        }
    }

    private func loadSummary() async {
        let request = filter
        selection = nil
        do {
            let result = try await client.usage(filter: request)
            guard request == filter, !Task.isCancelled else { return }
            summary = result
            if !assigning { error = nil }
        } catch {
            guard request == filter, !Task.isCancelled else { return }
            summary = nil
            self.error = "無法讀取 AI 用量"
        }
    }

    private func loadDetail() async {
        guard let id = selection?.id else { return }
        do {
            let result = try await client.usageEvents(operation: id)
            if selection?.id == id, !Task.isCancelled { detail = result }
        } catch {
            if selection?.id == id, !Task.isCancelled { detailError = true }
        }
    }

    private func saveAssignment() async {
        saving = true
        defer { saving = false }
        do {
            try await client.assignUsage(device: device, person: owner.isEmpty || owner == "new" ? nil : owner,
                                         name: owner == "new" ? nameToSave : nil)
            error = nil
            revision += 1
        } catch {
            self.error = "無法儲存裝置歸屬"
        }
    }

    private func quality(_ value: String) -> String {
        switch value {
        case "reported": "模型回報"
        case "estimated": "估算"
        default: "未取得"
        }
    }
}
