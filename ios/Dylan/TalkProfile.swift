import SwiftUI

/// 遠距對話的個人資料與暱稱（照 Android `TalkProfile.kt`）：
/// - 自己的資料（簡介、所在地、工作、也會說的語言；時區自動）存在手機，傳到大D的主機（只有好友看得到）。
/// - 好友的名片：打開時跟主機拿（`fetch`），手機留一份。
/// - 暱稱：只存在這支手機，整個 App 都顯示暱稱；名片上看得到原名。
@MainActor
final class TalkProfile: ObservableObject {
    static let shared = TalkProfile()

    struct Profile: Codable, Equatable {
        var bio = "", place = "", work = ""
        var langs: [String] = []
        var tz = ""
        var isEmpty: Bool { bio.isEmpty && place.isEmpty && work.isEmpty && langs.isEmpty }
        var json: [String: Any] { ["bio": bio, "place": place, "work": work, "langs": langs, "tz": tz] }
        static func from(_ o: [String: Any]?) -> Profile {
            guard let o else { return Profile() }
            return Profile(bio: o["bio"] as? String ?? "", place: o["place"] as? String ?? "", work: o["work"] as? String ?? "",
                           langs: (o["langs"] as? [String] ?? []).filter { !$0.isEmpty }, tz: o["tz"] as? String ?? "")
        }
    }

    /// 對方的名片：主機給的名字、語言、ID ＋ 個人資料。
    struct Card: Codable, Equatable { var name: String, lang: String, uid: String, profile: Profile }

    @Published private(set) var aliases: [String: String] = [:]
    private let d = UserDefaults.standard

    init() { aliases = (d.dictionary(forKey: "talk_aliases") as? [String: String]) ?? [:] }

    private static func key(_ base: String, _ id: String) -> String {
        var h: UInt32 = 5381
        for b in base.utf8 { h = (h &* 33) ^ UInt32(b) }
        return String(h, radix: 16) + "_" + id
    }

    // MARK: 自己的

    var mine: Profile {
        (d.data(forKey: "talk_my_profile")).flatMap { try? JSONDecoder().decode(Profile.self, from: $0) } ?? Profile()
    }

    /// 存自己的資料並傳到每台有身分的主機；每台都失敗才回錯誤訊息。
    func setMine(_ p0: Profile) async -> String? {
        var p = p0
        p.tz = TimeZone.current.identifier
        d.set(try? JSONEncoder().encode(p), forKey: "talk_my_profile")
        var ok = false, err: String?
        for b in TalkStore.bases {
            guard let id = TalkStore.identity(b) else { continue }
            guard let (code, j) = try? await RemoteTalk.shared.http("POST", b + "/v1/talk/profile", body: p.json, contactToken: id.token) else {
                err = "連不到大D的主機，之後再同步".tr; continue
            }
            let e = j["error"] as? String ?? ""
            if code == 200 { ok = true; d.set(true, forKey: "talk_prof_pushed:\(b)") }
            else if code == 404 && e.isEmpty { err = "大D的主機還沒有個人資料功能：請在 Mac 上重新部署大D的主機".tr }
            else { err = e.isEmpty ? "儲存失敗".tr : e }
        }
        return ok || TalkStore.bases.isEmpty ? nil : err
    }

    /// 這台主機還沒收到過我的資料：補傳（只有時區也傳，好友才看得到當地時間）。
    func pushIfNeeded(_ base: String) {
        guard !d.bool(forKey: "talk_prof_pushed:\(base)"), let id = TalkStore.identity(base) else { return }
        var p = mine
        p.tz = TimeZone.current.identifier
        Task {
            if let (code, _) = try? await RemoteTalk.shared.http("POST", base + "/v1/talk/profile", body: p.json, contactToken: id.token), code == 200 {
                d.set(true, forKey: "talk_prof_pushed:\(base)")
            }
        }
    }

    // MARK: 好友的名片

    func cached(_ base: String, _ id: String) -> Card? {
        d.data(forKey: "talk_card:" + Self.key(base, id)).flatMap { try? JSONDecoder().decode(Card.self, from: $0) }
    }

    /// 跟主機拿對方的名片（拿不到就回手機上留的那份）。
    func fetch(_ base: String, _ id: String) async -> Card? {
        guard let me = TalkStore.identity(base), let u = URL(string: "\(base)/v1/talk/profile/\(id)") else { return cached(base, id) }
        var r = URLRequest(url: u, timeoutInterval: 10)
        r.setValue(me.token, forHTTPHeaderField: "X-Contact-Token")
        guard let (data, resp) = try? await URLSession.shared.data(for: r), (resp as? HTTPURLResponse)?.statusCode == 200,
              let o = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { return cached(base, id) }
        let c = Card(name: o["name"] as? String ?? "", lang: o["lang"] as? String ?? "", uid: o["uid"] as? String ?? "",
                     profile: .from(o["profile"] as? [String: Any]))
        d.set(try? JSONEncoder().encode(c), forKey: "talk_card:" + Self.key(base, id))
        return c
    }

    // MARK: 暱稱（只在這支手機）

    func alias(_ base: String?, _ id: String?) -> String? {
        guard let base, let id else { return nil }
        return aliases[Self.key(base, id)]
    }

    func setAlias(_ base: String, _ id: String, _ a0: String) {
        let a = String(a0.trimmingCharacters(in: .whitespacesAndNewlines).prefix(30))
        if a.isEmpty { aliases.removeValue(forKey: Self.key(base, id)) } else { aliases[Self.key(base, id)] = a }
        d.set(aliases, forKey: "talk_aliases")
    }

    /// 顯示用的名字：有暱稱用暱稱。
    func display(_ k: TalkStore.Contact) -> String { alias(k.base, k.id) ?? k.name }
    func display(base: String?, id: String?, name: String) -> String { alias(base, id) ?? name }

    /// 對方的當地時間（HH:mm）和跟我差幾小時；時區不認得回 nil。
    static func localTime(_ tz: String, now: Date = Date()) -> (String, Int)? {
        guard let zone = TimeZone(identifier: tz) else { return nil }
        let f = DateFormatter(); f.timeZone = zone; f.dateFormat = "HH:mm"
        let diff = (zone.secondsFromGMT(for: now) - TimeZone.current.secondsFromGMT(for: now)) / 3600
        return (f.string(from: now), diff)
    }
}

/// 我的 →「個人資料」卡。
struct MyProfileCard: View {
    @State private var p = TalkProfile.shared.mine
    @State private var adding = false
    @State private var note: String?
    @State private var saving = false

    var body: some View {
        GlassCard {
            Text("個人資料".tr).font(.titleSmall).foregroundStyle(Brand.text)
            Text("好友點你的頭貼就看得到（陌生人看不到）；都可以不填。".tr).font(.bodySmall).foregroundStyle(Brand.textMuted).padding(.bottom, 6)
            field("簡介".tr, "例如：在台北做貿易，常跟日本客戶開會".tr, $p.bio, 120, multi: true)
            field("所在地".tr, "例如：台北".tr, $p.place, 60)
            field("工作（公司／職稱）".tr, "", $p.work, 80)
            Text("也會說的語言".tr).font(.labelMedium).foregroundStyle(Brand.textMuted).padding(.top, 6)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(p.langs, id: \.self) { l in
                        Button { p.langs.removeAll { $0 == l } } label: {
                            Label(TranslateLangs.name(l), systemImage: "xmark").font(.labelLarge)
                                .padding(.horizontal, 10).padding(.vertical, 6).background(Capsule().fill(Brand.surfaceHigh))
                        }
                        .buttonStyle(.plain).foregroundStyle(Brand.text)
                    }
                    if p.langs.count < 8 {
                        Button { adding = true } label: {
                            Text("＋ " + "新增".tr).font(.labelLarge).foregroundStyle(Brand.cyan)
                                .padding(.horizontal, 10).padding(.vertical, 6).background(Capsule().fill(Brand.accentSoft))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            Text("時區：{0}（自動，好友看得到你的當地時間）".trf(TimeZone.current.identifier))
                .font(.labelMedium).foregroundStyle(Brand.textFaint).padding(.top, 6)
            if let note { Text(note).font(.labelMedium).foregroundStyle(Brand.cyan).padding(.top, 4) }
            GradientButton(text: saving ? "連線中…".tr : "儲存個人資料".tr, enabled: !saving) {
                saving = true
                Task {
                    note = await TalkProfile.shared.setMine(p) ?? "個人資料已儲存".tr
                    saving = false
                }
            }
            .padding(.top, 8)
        }
        .sheet(isPresented: $adding) {
            LangSheet(side: .target, current: "") { l in if !p.langs.contains(l) && p.langs.count < 8 { p.langs.append(l) } }
        }
    }

    private func field(_ title: String, _ hint: String, _ v: Binding<String>, _ max: Int, multi: Bool = false) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title).font(.labelMedium).foregroundStyle(Brand.textMuted)
            TextField(hint, text: Binding(get: { v.wrappedValue }, set: { v.wrappedValue = String($0.prefix(max)) }),
                      axis: multi ? .vertical : .horizontal)
                .lineLimit(multi ? 2...4 : 1...1).textFieldStyle(.roundedBorder)
        }
        .padding(.top, 4)
    }
}

/// 好友名片（從好友清單、通話中點對方頭像打開）。inCall = 通話中（沒有撥打／移除）。
struct FriendCardSheet: View {
    let base: String
    let id: String
    let fallbackName: String
    var inCall = false
    var contact: TalkStore.Contact?
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var profiles = TalkProfile.shared
    @ObservedObject private var talk = RemoteTalk.shared
    @ObservedObject private var friends = TalkFriends.shared
    @State private var card: TalkProfile.Card?
    @State private var editing = false
    @State private var nick = ""
    @State private var removing = false
    @State private var note: String?
    @FocusState private var focused: Bool

    var body: some View {
        let real = card?.name.isEmpty == false ? card!.name : fallbackName
        let alias = profiles.alias(base, id)
        ScrollView {
            VStack(spacing: 12) {
                TalkAvatar(name: real, size: 96, base: base, id: id).padding(.top, 24)
                Text(alias ?? real).font(.system(size: 26, weight: .bold)).foregroundStyle(Brand.text)
                if alias != nil { Text("原名：{0}".trf(real)).font(.bodySmall).foregroundStyle(Brand.textMuted) }
                Text(statusLine).font(.labelMedium).foregroundStyle(Brand.textMuted)
                if let bio = card?.profile.bio, !bio.isEmpty {
                    Text("「" + bio + "」").font(.bodyMedium).foregroundStyle(Brand.text).multilineTextAlignment(.center)
                }
                info
                nicknameRow
                if let note { Text(note).font(.labelMedium).foregroundStyle(Brand.cyan) }
                if !inCall, let k = contact {
                    HStack(spacing: 10) {
                        GradientButton(text: "撥打".tr, systemImage: "phone.fill") { dismiss(); talk.call(k) }
                            .disabled(friends.isPending(k) || talk.busy)
                        GhostButton(text: "聊天".tr, systemImage: "bubble.left.fill", tint: Brand.cyan) {
                            dismiss(); Task { await TalkGroups.shared.openDM(k) }
                        }
                        .disabled(friends.isPending(k))
                        GhostButton(text: "移除好友".tr, tint: Brand.warning) { removing = true }
                    }
                }
            }
            .padding(20)
        }
        .background(AppBackdrop())
        .presentationDetents([.medium, .large])
        .task { card = profiles.cached(base, id); card = await profiles.fetch(base, id) ?? card }
        .confirmationDialog("移除 {0}？".trf(alias ?? real), isPresented: $removing, titleVisibility: .visible) {
            Button("移除好友".tr, role: .destructive) { if let k = contact { Task { await friends.remove(k) } }; dismiss() }
            Button("取消".tr, role: .cancel) {}
        } message: { Text("移除後雙方都不能再互相撥打（要再加好友）；以前的對話記錄會留著。".tr) }
    }

    private var statusLine: String {
        var parts: [String] = []
        if let k = contact {
            parts.append(friends.isPending(k) ? "等待對方接受".tr : (talk.isOnline(k) ? "上線中".tr : "離線".tr))
        }
        if let uid = card?.uid ?? contact?.uid, !uid.isEmpty { parts.append(uid) }
        return parts.joined(separator: " · ")
    }

    @ViewBuilder private var info: some View {
        let pr = card?.profile ?? TalkProfile.Profile()
        VStack(alignment: .leading, spacing: 8) {
            if let (t, diff) = TalkProfile.localTime(pr.tz) {
                row("當地時間".tr, t + "（" + (diff == 0 ? "跟你同時區".tr : (diff > 0 ? "比你快 {0} 小時".trf(diff) : "比你慢 {0} 小時".trf(-diff))) + "）")
            }
            let lang = card?.lang ?? contact?.lang ?? ""
            if !lang.isEmpty { row("說的語言".tr, TranslateLangs.name(lang)) }
            if !pr.langs.isEmpty { row("也會說".tr, pr.langs.map { TranslateLangs.name($0) }.joined(separator: "、")) }
            if !pr.place.isEmpty { row("所在地".tr, pr.place) }
            if !pr.work.isEmpty { row("工作".tr, pr.work) }
            if pr.isEmpty { Text("對方還沒有填個人資料。".tr).font(.bodySmall).foregroundStyle(Brand.textFaint) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 14).fill(Brand.surfaceHigh))
    }

    private func row(_ k: String, _ v: String) -> some View {
        HStack(alignment: .top) {
            Text(k).font(.bodySmall).foregroundStyle(Brand.textFaint).frame(width: 76, alignment: .leading)
            Text(v).font(.bodyMedium).foregroundStyle(Brand.text)
        }
    }

    @ViewBuilder private var nicknameRow: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("暱稱（只有你看得到）".tr).font(.labelMedium).foregroundStyle(Brand.textMuted)
            if editing {
                TextField("暱稱".tr, text: $nick).textFieldStyle(.roundedBorder).focused($focused)
                    .task {   // 鍵盤馬上出來（等欄位放進畫面再設焦點）
                        try? await Task.sleep(nanoseconds: 450_000_000)
                        focused = true
                    }
                HStack {
                    GradientButton(text: "儲存".tr) {
                        profiles.setAlias(base, id, nick)
                        note = nick.trimmingCharacters(in: .whitespaces).isEmpty ? "已改回原名".tr : "暱稱已儲存".tr
                        editing = false
                    }
                    GhostButton(text: "取消".tr, tint: Brand.textMuted) { editing = false }
                }
            } else {
                HStack {
                    Text(profiles.alias(base, id) ?? "沒有（顯示原名）".tr).font(.bodyMedium).foregroundStyle(Brand.text)
                    Spacer()
                    Button(profiles.alias(base, id) == nil ? "取暱稱".tr : "修改".tr) { nick = profiles.alias(base, id) ?? ""; editing = true }
                        .tint(Brand.cyan)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 14).fill(Brand.surfaceHigh))
    }
}
