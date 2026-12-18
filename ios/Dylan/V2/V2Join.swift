import SwiftUI
import TalkCore

/// 加入群組（照 Android `V2Join.kt`）。answer(群組 ID 或 nil＝範例登山團, 是否接受)。
struct JoinBody: View {
    let invites: [V2Group]
    let joined: Bool
    let answer: (Int32?, Bool) -> Void
    @State private var entering = false
    @State private var code = ""

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                V2Label("加入群組", 21.6, Paper.navy, 700, 35.64, serif: true).padding(.top, 6).padding(.bottom, 14)
                SheetCard {
                    VStack(spacing: 0) {
                        V2Label("▦", 41.6, Paper.second, 400, 41.6, literal: true).frame(height: 41.6)
                        V2Label("掃描 QR Code", 16, Paper.navy, 700, 26.4).padding(.top, 10)
                        BodyNote(text: "或從 LINE 邀請卡、邀請連結進來").multilineTextAlignment(.center)
                    }
                    .frame(maxWidth: .infinity).padding(.vertical, 11.5)
                }
                if entering {
                    SheetCard {
                        V2Label("輸入邀請碼", 16, Paper.navy, 700)
                        TextField("", text: Binding(get: { code }, set: { code = String($0.prefix(16)) }))
                            .font(.system(size: 16)).foregroundStyle(Paper.navy).padding(12)
                            .overlay(Paper.round(12).stroke(Paper.line, lineWidth: 1)).padding(.vertical, 12)
                            .accessibilityIdentifier("inviteCode")
                        if !invites.contains(where: { String($0.id) == code.trimmingCharacters(in: .whitespaces) }) {
                            V2Label("沒有待接受的邀請", 14.4, Paper.muted, 700)
                        }
                    }
                    .padding(.top, 12)
                }
                if !entering && invites.isEmpty {
                    SheetCard {
                        PaperTag(text: "加入前先預覽", blue: true).padding(.top, 3)
                        V2Label("週六登山團邀請你", 16, Paper.navy, 700, 26.4).padding(.top, 8)
                        BodyNote(text: "12 位成員 · 每週六健行。加入後群組看得到你的出席與平安回報，看不到你的健康資料。").padding(.trailing, 5)
                        ChipFlow(spacing: 8) {
                            ForEach(Array(["出席狀態", "平安回報", "健康資料（不分享）"].enumerated()), id: \.offset) { i, text in
                                V2Label(text, 14.4, i < 2 ? Paper.card : Paper.second, 700, 23.76)
                                    .padding(.horizontal, 16.45).padding(.vertical, 9.2)
                                    .background(Capsule().fill(i < 2 ? Paper.navy : Paper.card))
                                    .overlay(Capsule().stroke(i < 2 ? Paper.navy : Paper.darkLine, lineWidth: 1.14))
                            }
                        }
                        .padding(.top, 10)
                    }
                    .padding(.top, 12)
                    JoinButton(text: joined ? "已加入" : "確認加入") { answer(nil, true) }
                }
                ForEach(invites.filter { !entering || String($0.id) == code.trimmingCharacters(in: .whitespaces) }, id: \.id) { g in
                    SheetCard {
                        PaperTag(text: "加入前先預覽", blue: true)
                        V2Label(g.name, 16, Paper.navy, 700, 26.4, literal: true).padding(.top, 8)
                        BodyNote(text: "邀請者".tr + " · " + v2Name(g.owner))
                        BodyNote(text: "成員".tr + " · \(g.members.count)")
                    }
                    .padding(.top, 12)
                    JoinButton(text: "確認加入") { answer(g.id, true) }
                    JoinButton(text: "拒絕", outline: true) { answer(g.id, false) }
                }
                JoinButton(text: "輸入邀請碼", outline: true) { entering.toggle() }
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("joinBody")
    }
}

private struct JoinButton: View {
    let text: String
    var outline = false
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            V2Label(text, 16.32, outline ? Paper.navy : Paper.card, 900, 23)
                .frame(maxWidth: .infinity, minHeight: outline ? 58 : 56).padding(.horizontal, 16)
                .background(Paper.round(16).fill(outline ? Paper.card : Paper.navy))
                .overlay(Paper.round(16).stroke(outline ? Paper.darkLine : .clear, lineWidth: 1.14))
        }
        .buttonStyle(.plain).padding(.top, 14)
    }
}
