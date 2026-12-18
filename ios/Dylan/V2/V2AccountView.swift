import SwiftUI
import TalkCore

struct V2AccountEntry: View {
    #if DEBUG && targetEnvironment(simulator)
    @State private var shown = ProcessInfo.processInfo.arguments.contains("-v2AccountTest")
    #else
    @State private var shown = false
    #endif
    var body: some View {
        Act("帳號與裝置", primary: true) { shown = true }
            .sheet(isPresented: $shown) { V2AccountView() }
    }
}

private struct V2AccountView: View {
    @ObservedObject var service = V2AccountService.shared
    @Environment(\.dismiss) var dismiss
    @State private var year = ""
    @State private var month = ""
    @State private var code = ""
    @State private var confirmation = ""
    @State private var pending: (() async throws -> Void)?
    @State private var registering = false

    private func confirm(_ message: String, _ action: @escaping () async throws -> Void) {
        confirmation = message.tr
        pending = action
    }
    var body: some View {
        NavigationStack {
            Form {
                if !service.recovery.isEmpty {
                    Section("你的復原碼".tr) {
                        Text("這組復原碼只會顯示這一次。請立刻記下或複製；遺失所有裝置時，用它找回帳號。".tr)
                        Text(verbatim: service.recovery).monospaced().textSelection(.enabled).privacySensitive()
                        Button("完成".tr) { service.recovery = "" }
                    }
                } else if let session = service.session {
                    Section("我的帳號".tr) {
                        Text(verbatim: session.contact).textSelection(.enabled)
                        NavigationLink("好友".tr) { AccountContacts() }
                        Button("補發／重置復原碼".tr) {
                            confirm("舊的復原碼會立即失效，並產生新的復原碼（只顯示一次）。確定繼續？") { try await service.reissue() }
                        }
                        Button("登出".tr, role: .destructive) {
                            confirm("確定登出？這台裝置會從帳號移除，本機的帳號資料也會清除。") { try await service.logout() }
                        }
                    }
                    Section("裝置".tr) {
                        ForEach(service.devices, id: \.id) { device in
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(verbatim: String(device.id.prefix(8)))
                                    Text(verbatim: device.bound).font(.caption)
                                }
                                Spacer()
                                if device.id == session.device { Text("這台裝置".tr) }
                                else {
                                    Button("撤銷".tr, role: .destructive) {
                                        confirm("確定撤銷這台裝置？撤銷後它不能再使用大D。") { try await service.revoke(device.id) }
                                    }
                                }
                            }
                        }
                        Button("重新整理".tr) { service.perform { try await service.loadDevices() } }
                    }
                    .task(id: session.device) {
                        do { try await service.loadDevices() } catch { if !Task.isCancelled { service.problem = error.localizedDescription } }
                    }
                } else {
                    Section {
                        Button("登入".tr) { service.perform { try await service.authenticate() } }
                        DisclosureGroup("建立帳號".tr, isExpanded: $registering) {
                            TextField("出生年份".tr, text: $year).keyboardType(.numberPad)
                            TextField("出生月份".tr, text: $month).keyboardType(.numberPad)
                            Button("建立帳號".tr) {
                                guard let y = Int32(year), let m = Int32(month) else { return }
                                year = ""; month = ""
                                service.perform { try await service.authenticate(year: y, month: m) }
                            }.disabled(Int32(year) == nil || Int32(month) == nil)
                        }
                    }
                    Section("使用復原碼".tr) {
                        SecureField("你的復原碼".tr, text: $code).textInputAutocapitalization(.never).autocorrectionDisabled()
                        Button("復原帳號".tr) {
                            confirm("復原碼只能使用一次。復原後會撤銷所有原有裝置，確定繼續？") {
                                try await service.recover(code.trimmingCharacters(in: .whitespacesAndNewlines))
                                code = ""
                            }
                        }.disabled(code.isEmpty)
                    }
                }
                if !service.problem.isEmpty { Text(service.problem).foregroundColor(.red) }
            }
            .disabled(service.busy)
            .overlay { if service.busy { ProgressView() } }
            .navigationTitle("帳號與裝置".tr)
            .toolbar {
                if service.recovery.isEmpty {
                    Button("完成".tr) { dismiss() }.disabled(service.busy)
                }
            }
            .confirmationDialog(confirmation, isPresented: Binding(get: { pending != nil }, set: { if !$0 { pending = nil } }), titleVisibility: .visible) {
                Button("確定".tr, role: .destructive) { if let action = pending { service.perform(action) } }
                Button("取消".tr, role: .cancel) { pending = nil }
            }
        }
        .interactiveDismissDisabled(service.busy || !service.recovery.isEmpty)
    }
}

struct AccountContacts: View {
    var showInvite = true
    @ObservedObject var service = V2AccountService.shared
    @State private var code = ""
    @State private var query = ""
    @State private var errorText = ""
    var body: some View {
        List {
            if service.session != nil {
                if showInvite { Section {
                    Button("產生好友邀請碼".tr) { service.perform { try await service.invite() } }
                    if !service.ticket.isEmpty { Text(verbatim: service.ticket).textSelection(.enabled).privacySensitive() }
                    TextField("邀請碼".tr, text: $code).autocorrectionDisabled().textInputAutocapitalization(.never)
                    Button("接受好友邀請".tr) {
                        service.perform {
                            try await service.accept(code.trimmingCharacters(in: .whitespacesAndNewlines))
                            code = ""
                        }
                    }.disabled(code.isEmpty)
                }.disabled(service.busy) }
                if !service.problem.isEmpty { Text(service.problem).foregroundColor(.red) }
                if !errorText.isEmpty { Text(errorText).foregroundColor(.red) }
                Section("好友".tr) {
                    TextField("搜尋好友".tr, text: $query)
                    ForEach(service.friends.filter { query.isEmpty || $0.localizedCaseInsensitiveContains(query) }, id: \.self) { peer in
                        NavigationLink(peer) { AccountThread(peer: peer) }
                    }
                }
            } else { V2AccountEntry() }
        }
        .navigationTitle(showInvite ? "好友".tr : "對話".tr)
        .navigationBarTitleDisplayMode(.inline)
        .task(id: service.session?.device) { await refresh() }
        .refreshable { await refresh() }
    }
    private func refresh() async {
        guard service.session != nil else { return }
        do { try await service.loadFriends(); errorText = "" }
        catch { if !Task.isCancelled { errorText = error.localizedDescription } }
    }
}

private struct AccountThread: View {
    let peer: String
    @Environment(\.scenePhase) var phase
    @ObservedObject var service = V2AccountService.shared
    @State private var messages: [TalkMsg] = []
    @State private var draft = ""
    @State private var retry: (String, String)?
    @State private var sending = false
    @State private var sendError = ""
    @State private var readError = ""

    var body: some View {
        VStack {
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(spacing: 10) {
                        ForEach(messages, id: \.seq) { msg in
                            let mine = msg.from == service.session?.contact
                            Text(verbatim: msg.text ?? "").padding(12)
                                .background(mine ? Color.accentColor.opacity(0.18) : Color.secondary.opacity(0.12), in: RoundedRectangle(cornerRadius: 16))
                                .frame(maxWidth: .infinity, alignment: mine ? .trailing : .leading)
                                .id(msg.seq)
                        }
                    }
                }.onChange(of: messages.last?.seq) { if let seq = $0 { proxy.scrollTo(seq, anchor: .bottom) } }
            }
            if !readError.isEmpty { Text(readError).foregroundColor(.red) }
            if !sendError.isEmpty { Text(sendError).foregroundColor(.red) }
            HStack {
                TextField("訊息".tr, text: $draft, axis: .vertical).lineLimit(1...5).textFieldStyle(.roundedBorder)
                Button("傳送".tr) {
                    let text = draft.trimmingCharacters(in: .whitespacesAndNewlines)
                    let client = retry?.0 == text ? retry!.1 : UUID().uuidString.replacingOccurrences(of: "-", with: "")
                    retry = (text, client)
                    sending = true
                    Task {
                        defer { sending = false }
                        do {
                            try await exchange(text, client)
                            draft = ""; retry = nil; sendError = ""
                        } catch { sendError = error.localizedDescription }
                    }
                }.disabled(draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }.disabled(sending || service.session == nil)
        }
        .padding().navigationTitle(peer).navigationBarTitleDisplayMode(.inline)
        .task(id: phase) {
            while phase == .active && !Task.isCancelled && service.session != nil {
                do { try await exchange(); readError = "" }
                catch { if !Task.isCancelled { readError = error.localizedDescription } }
                try? await Task.sleep(nanoseconds: 2_000_000_000)
            }
        }
    }
    private func exchange(_ text: String? = nil, _ client: String? = nil) async throws {
        let incoming = try await service.messages(peer: peer, after: messages.last?.seq ?? 0, text: text, client: client)
        var seen = Set(messages.map(\.seq))
        messages = Array((messages + incoming.filter { seen.insert($0.seq).inserted }).sorted { $0.seq < $1.seq }.suffix(300))
    }
}
