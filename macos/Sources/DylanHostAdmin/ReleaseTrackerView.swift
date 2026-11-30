import AppKit
import SwiftUI
import UniformTypeIdentifiers

struct ReleaseTrackerView: View {
    @AppStorage("dashboardAppearance") private var appearance: AppAppearance = .system
    @State private var ledger = ReleaseLedger()
    @State private var selection: UUID?
    @State private var channel: ReleaseChannel?
    @State private var status: ReleaseStatus?
    @State private var search = ""
    @State private var editor: Editor?
    @State private var error: String?

    private struct Editor: Identifiable {
        var id = UUID()
        var record: ReleaseRecord?
    }

    private var visible: [ReleaseRecord] {
        ledger.records.filter { item in
            (channel == nil || item.channel == channel) &&
            (status == nil || item.current?.status == status) &&
            (search.isEmpty || [item.label, item.channel.title, item.current?.owner ?? "",
                                item.current?.nextAction ?? ""].contains {
                $0.localizedStandardContains(search)
            })
        }.sorted { ($0.current?.date ?? .distantPast) > ($1.current?.date ?? .distantPast) }
    }

    var body: some View {
        VStack(spacing: 12) {
            HStack(alignment: .top, spacing: 10) {
                overview(.appStore, icon: "iphone")
                overview(.playProduction, icon: "apps.iphone")
                DashboardModule(title: "待跟進", icon: "calendar.badge.clock", tint: .orange) {
                    let pending = ledger.records.compactMap(\.current).filter { $0.status.actionable }
                    let today = Calendar.current.startOfDay(for: .now)
                    let overdue = pending.filter { ($0.followUp ?? .distantFuture) < today }
                    Text("\(pending.count) 筆待處理").font(.title2.weight(.semibold))
                    Text("\(overdue.count) 筆已逾期")
                        .foregroundStyle(overdue.isEmpty ? Color.secondary : Color.orange)
                }
            }
            HStack {
                TextField("搜尋版本、建置號、負責人", text: $search)
                    .textFieldStyle(.roundedBorder)
                Picker("通路", selection: $channel) {
                    Text("所有通路").tag(nil as ReleaseChannel?)
                    ForEach(ReleaseChannel.allCases) { Text($0.title).tag(Optional($0)) }
                }
                Picker("狀態", selection: $status) {
                    Text("所有狀態").tag(nil as ReleaseStatus?)
                    ForEach(ReleaseStatus.allCases) { Text($0.title).tag(Optional($0)) }
                }
            }
            HSplitView {
                List(visible, selection: $selection) { record in
                    VStack(alignment: .leading, spacing: 3) {
                        Text(record.label).font(.headline)
                        Text(record.channel.title + " · " + (record.current?.status.title ?? "未知"))
                            .foregroundStyle(.secondary)
                    }
                    .padding(.vertical, 4)
                    .tag(record.id)
                }
                .overlay {
                    if visible.isEmpty {
                        ContentUnavailableView(
                            ledger.readError ? "讀取失敗" : (ledger.records.isEmpty ? "尚無發行紀錄" : "沒有符合的紀錄"),
                            systemImage: "tray",
                            description: Text(ledger.readError ? "原始資料檔已保留。" : "可新增版本或調整篩選條件。")
                        )
                    }
                }
                .frame(minWidth: 280, idealWidth: 330)
                Group {
                    if let selected = visible.first(where: { $0.id == selection }) {
                        detail(selected)
                    } else {
                        ContentUnavailableView("選取發行紀錄", systemImage: "clock.arrow.circlepath")
                    }
                }
                .frame(minWidth: 390, maxWidth: .infinity, maxHeight: .infinity)
            }
            HStack {
                Label("人工更新 · 紀錄保存在這台 Mac", systemImage: "externaldrive")
                Spacer()
                Link("App Store Connect", destination: ReleaseChannel.appStore.console)
                Link("Google Play Console", destination: ReleaseChannel.playProduction.console)
            }
            .font(.callout)
        }
        .padding(16)
        .frame(minWidth: 850, minHeight: 560)
        .preferredColorScheme(appearance.colorScheme)
        .toolbar {
            Button("匯出 JSON", systemImage: "square.and.arrow.up", action: export)
                .disabled(ledger.records.isEmpty || ledger.readError)
            Button("新增版本", systemImage: "plus") { editor = Editor() }
                .disabled(ledger.readError)
        }
        .sheet(item: $editor) { item in
            ReleaseEditorView(record: item.record) { channel, version, build, update in
                let id = try ledger.save(id: item.record?.id, channel: channel, version: version,
                                         build: build, update: update)
                if !visible.contains(where: { $0.id == id }) {
                    channelFilterReset()
                }
                selection = id
            }
        }
        .alert("匯出失敗", isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
            Button("好") { error = nil }
        } message: { Text(error ?? "") }
    }

    private func overview(_ channel: ReleaseChannel, icon: String) -> some View {
        let published = ledger.records.filter { $0.channel == channel && $0.current?.status == .available }
            .max { ($0.publishedAt ?? .distantPast) < ($1.publishedAt ?? .distantPast) }
        let progress = ledger.records.filter { $0.channel == channel && $0.current?.status.actionable == true }
            .max { ($0.current?.date ?? .distantPast) < ($1.current?.date ?? .distantPast) }
        return DashboardModule(title: channel.isApple ? "iOS · App Store" : "Android · Google Play",
                               icon: icon, tint: channel.isApple ? .blue : .green) {
            Text(published?.label ?? "尚無上架紀錄").font(.title2.weight(.semibold))
            if let progress, let latest = progress.current {
                Text("\(progress.label) · \(latest.status.title)").lineLimit(1)
            } else {
                Text("沒有進行中的正式版本").foregroundStyle(.secondary)
            }
        }
    }

    private func detail(_ record: ReleaseRecord) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(record.label).font(.title2.bold())
                        Text(record.channel.title).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button("記錄更新", systemImage: "plus.circle") { editor = Editor(record: record) }
                }
                if let current = record.current {
                    DashboardModule(title: "目前狀態", icon: "checkmark.circle", tint: .blue) {
                        Text(current.status.title + (current.rollout.map { " · \($0)%" } ?? "")).font(.headline)
                        if !current.owner.isEmpty { LabeledContent("負責人", value: current.owner) }
                        if !current.nextAction.isEmpty { LabeledContent("下一步", value: current.nextAction) }
                        if let due = current.followUp {
                            LabeledContent("跟進日期", value: due.formatted(date: .abbreviated, time: .omitted))
                        }
                    }
                }
                Text("狀態歷程").font(.headline)
                ForEach(record.updates.reversed()) { update in
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text(update.status.title + (update.rollout.map { " · \($0)%" } ?? "")).bold()
                            Spacer()
                            Text(update.date.formatted()).foregroundStyle(.secondary)
                        }
                        if !update.owner.isEmpty { Text(update.owner).foregroundStyle(.secondary) }
                        if !update.nextAction.isEmpty { Text(update.nextAction) }
                        if !update.notes.isEmpty { Text(update.notes).textSelection(.enabled) }
                    }
                    Divider()
                }
            }
            .padding(14)
        }
    }

    private func channelFilterReset() {
        channel = nil
        status = nil
        search = ""
    }

    private func export() {
        let panel = NSSavePanel()
        panel.allowedContentTypes = [.json]
        panel.nameFieldStringValue = "Dylan-Releases.json"
        guard panel.runModal() == .OK, let url = panel.url else { return }
        do { try ledger.export(to: url) } catch { self.error = error.localizedDescription }
    }
}

private struct ReleaseEditorView: View {
    @Environment(\.dismiss) private var dismiss
    let record: ReleaseRecord?
    let save: (ReleaseChannel, String, String, ReleaseUpdate) throws -> Void
    @State private var channel: ReleaseChannel = .appStore
    @State private var version = ""
    @State private var build = ""
    @State private var update = ReleaseUpdate()
    @State private var rollout = 10
    @State private var hasFollowUp = false
    @State private var followUp = Date()
    @State private var error: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(record == nil ? "新增發行紀錄" : "記錄狀態更新").font(.title2.bold())
            Form {
                if let record {
                    LabeledContent(record.channel.title, value: record.label)
                } else {
                    Picker("發行通路", selection: $channel) {
                        ForEach(ReleaseChannel.allCases) { Text($0.title).tag($0) }
                    }
                    TextField("版本", text: $version, prompt: Text("1.1.325"))
                    TextField("建置號", text: $build, prompt: Text("325"))
                }
                Picker("狀態", selection: $update.status) {
                    ForEach(ReleaseStatus.allCases) { Text($0.title).tag($0) }
                }
                if update.status == .rollingOut {
                    Stepper("發布比例 \(rollout)%", value: $rollout, in: 1...99)
                }
                TextField("負責人", text: $update.owner)
                TextField("下一步", text: $update.nextAction)
                Toggle("設定跟進日期", isOn: $hasFollowUp)
                if hasFollowUp {
                    DatePicker("跟進日期", selection: $followUp, displayedComponents: [.date])
                }
                LabeledContent("備註") {
                    TextEditor(text: $update.notes)
                        .frame(height: 85)
                        .border(Color.secondary.opacity(0.2))
                        .accessibilityLabel("備註")
                }
            }
            if let error { Text(error).foregroundStyle(.red) }
            HStack {
                Spacer()
                Button("取消") { dismiss() }.keyboardShortcut(.cancelAction)
                Button("儲存") {
                    var draft = update
                    draft.followUp = hasFollowUp ? followUp : nil
                    draft.rollout = rollout
                    do {
                        try save(record?.channel ?? channel, record?.version ?? version,
                                 record?.build ?? build, draft)
                        dismiss()
                    } catch { self.error = error.localizedDescription }
                }
                .keyboardShortcut(.defaultAction)
            }
        }
        .padding(22)
        .frame(width: 500)
        .onAppear {
            if let current = record?.current {
                update = current
                update.notes = ""
                rollout = current.rollout ?? 10
                hasFollowUp = current.followUp != nil
                followUp = current.followUp ?? .now
            }
        }
    }
}
