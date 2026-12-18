import SwiftUI
import TalkCore
import MapKit

/// 深色儀表頁共用元件（照 Android `V2Ride.kt` 上半、`V2ShareCard.kt`）：登山、騎乘、球類共用。

func nightTint(_ argb: UInt32) -> Color { v2Tint(argb, night: true) }
var v2Night: Color { nightTint(0xFF121E33) }
var v2Slate: Color { nightTint(0xFF93A6C4) }
var v2Cyan: Color { nightTint(0xFF3EC6E8) }
var v2Track: Color { nightTint(0xFF22334F) }
var v2Orange: Color { nightTint(0xFFFF963C) }

func v2F(_ v: Double, _ n: Int = 1) -> String { String(format: "%.\(n)f", v) }
func v2Grouped(_ n: Int) -> String { let f = NumberFormatter(); f.numberStyle = .decimal; f.locale = Locale(identifier: "en_US"); return f.string(from: NSNumber(value: n)) ?? "\(n)" }

struct NightHead: View {
    let title: String
    let live: String
    var red: Bool? = nil
    var compact = false
    let back: () -> Void
    var body: some View {
        let isRed = red ?? (live == "LIVE")
        let color = isRed ? v2Coral : v2Amber
        HStack(spacing: compact ? 7 : 9) {
            Button(action: back) {
                Ink("‹ 活動詳情", compact ? 13.44 : 14.08, v2Ice, 900).padding(.horizontal, compact ? 11 : 14).frame(minHeight: 40)
                    .background(Capsule().fill(nightTint(0xFF16233C))).overlay(Capsule().stroke(nightTint(0xFF2A3C5E), lineWidth: 1.14))
            }
            .buttonStyle(.plain)
            V2Label(title, compact ? 17.92 : 20.8, v2Snow, 700, spacing: 0.04, serif: true).frame(maxWidth: .infinity, alignment: .leading)
            HStack(spacing: 6) {
                Circle().fill(color).frame(width: 8, height: 8)
                V2Label(live, compact ? 11.84 : 12.48, isRed ? nightTint(0xFFFF9B9B) : v2Amber, 900, 20.6, spacing: 0.08)
            }
            .padding(.horizontal, compact ? 9 : 12).padding(.vertical, compact ? 4 : 5)
            .background(Capsule().fill(color.opacity(0.16))).overlay(Capsule().stroke(color.opacity(0.55), lineWidth: 1.14)).fixedSize()
        }
    }
}

struct NightCard<Content: View>: View {
    var height: CGFloat = 0
    var pad: CGFloat = 16
    var top: CGFloat = 16
    @ViewBuilder let content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .padding(.horizontal, pad).padding(.top, top).padding(.bottom, 14)
            .frame(maxWidth: .infinity, minHeight: height, alignment: .topLeading)
            .background(RoundedRectangle(cornerRadius: pad == 14 ? 16 : 18).fill(v2Night))
            .overlay(RoundedRectangle(cornerRadius: pad == 14 ? 16 : 18).stroke(nightTint(0xFF24365A), lineWidth: 1.14))
    }
}

struct NightTitle: View {
    let title: String
    let sub: String
    var body: some View {
        HStack {
            Ink(title, 16).frame(maxWidth: .infinity, alignment: .leading)
            Ink(sub, 12, v2Slate, 700)
        }
        .frame(minHeight: 27)
    }
}

struct Meter: View {
    let fraction: Double
    let color: Color
    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule().fill(v2Track)
                Capsule().fill(color).frame(width: geo.size.width * min(max(fraction, 0), 1))
            }
        }
        .frame(height: 9)
    }
}

/// 三顆動作鈕＋狀態句（第一顆金色，第三顆可標成警示）。
struct NightActions: View {
    let labels: [String]
    let subs: [String]
    let status: String
    var group = false
    var warning: Bool? = nil
    let action: (Int) -> Void
    var body: some View {
        let warn = warning ?? !group
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top, spacing: 9) {
                ForEach(Array(labels.enumerated()), id: \.offset) { i, text in
                    Button { action(i) } label: {
                        VStack(spacing: 0) {
                            Ink(text, 16.32, i == 0 ? Paper.navy : i == 2 && warn ? nightTint(0xFFFF9B9B) : v2Snow, 900, 22, center: true)
                            Ink(subs[i], 11.52, i == 0 ? Paper.navy : v2Slate, 700, 17, center: true)
                        }
                        .padding(.horizontal, 6).padding(.vertical, 10)
                        .frame(maxWidth: .infinity, maxHeight: .infinity).frame(minHeight: group ? 86 : 64)
                        .background(Paper.round(14).fill(i == 0 ? AnyShapeStyle(LinearGradient(colors: [v2Amber, nightTint(0xFFE5AB37)], startPoint: .top, endPoint: .bottom)) : AnyShapeStyle(v2Night)))
                        .overlay(Paper.round(14).stroke(i == 0 ? v2Amber : i == 2 && warn ? v2Coral.opacity(0.55) : v2Track, lineWidth: 1))
                    }
                    .buttonStyle(.plain).layoutPriority(i == 0 ? 1.25 : 1).accessibilityIdentifier(text)
                }
            }
            .fixedSize(horizontal: false, vertical: true)
            Ink(status, 14.4, nightTint(0xFF9FD8B4), 800, 23).padding(.horizontal, 2)
        }
        .padding(.top, 13)
    }
}

// MARK: - 位置共享卡（共用 talkcore LocationShare）

private func etaText(_ r: ShareRow) -> String {
    let eta = Int(r.eta?.int32Value ?? 0)
    return r.resting ? "休息中".tr + " · " + "出發後約 {0} 分到".trf(eta) : "約 {0} 分到".trf(eta)
}
private func kmh(_ v: Double) -> String { String(format: v >= 10 ? "%.0f" : "%.1f", v) }

private func statusItems(_ k: ShareRank, _ target: SharePlace?, _ total: Int) -> [(String, String)] {
    let r = k.row, m = r.member
    let state: String = r.eta == nil ? (m.me && !m.sharing ? "已停止共享".tr : "沒在共享".tr)
        : r.resting ? "休息中 · 已停 {0} 分".trf(Int(m.stoppedSec) / 60)
        : r.near ? "快到了".tr : (m.how.isEmpty ? "移動中".tr : m.how.tr)
    var out = [("名次".tr, "第 {0} 名 · 共 {1} 人".trf(Int(k.place), total)), ("狀態".tr, state)]
    if r.eta != nil {
        out.append((target.map { "距{0}".trf($0.name.tr) } ?? "距你".tr, "{0} 公里".trf(r.kmText)))
        out.append(("預計".tr, etaText(r)))
    }
    if let a = m.avgKmh?.doubleValue, a > 0 { out.append(("平均速度".tr, "{0} 公里／時".trf(kmh(a)))) }
    if let s = m.speedKmh?.doubleValue { out.append(("目前速度".tr, "{0} 公里／時".trf(kmh(s)))) }
    return out
}

/// 登山、騎乘的位置共享卡：你距目的地多遠、誰最快到；導航交給地圖 App。
struct ShareNavCard: View {
    let target: SharePlace
    let rows: [ShareRow]
    var totalKm: Double? = nil
    var body: some View {
        let me = rows.first { $0.member.me }
        let first = LocationShare.shared.whoIsClose(rows: rows.filter { !$0.member.me }, you: "你").first
        let rest = rows.filter { $0.resting && !$0.member.me }
        NightCard(height: 150) {
            NightTitle(title: "📍 位置共享", sub: "交給導航 App 帶路")
            if let me { Ink("你：距{0} {1} 公里".trf(target.name.tr, me.kmText) + " · " + etaText(me), 13.6, v2Ice, 800, 20).padding(.top, 8) }
            if let first {
                Ink("最快到：{0} · 約 {1} 分".trf(first.first as? String ?? "", Int((first.second as? NSNumber)?.intValue ?? 0)), 12.5, v2Steel, 500, 19)
            }
            if !rest.isEmpty {
                Ink("休息中：{0}".trf(rest.map { "{0}（出發後約 {1} 分）".trf($0.member.name, Int($0.eta?.int32Value ?? 0)) }.joined(separator: "、")), 12.5, v2Amber, 600, 19)
            }
            ShareRankChart(target: target, ranks: LocationShare.shared.ranking(rows: rows, totalKm: totalKm.map { KotlinDouble(value: $0) })).padding(.top, 12)
            Button {
                let item = MKMapItem(placemark: MKPlacemark(coordinate: CLLocationCoordinate2D(latitude: target.lat, longitude: target.lng)))
                item.name = target.name.tr
                item.openInMaps(launchOptions: [MKLaunchOptionsDirectionsModeKey: MKLaunchOptionsDirectionsModeDefault])
            } label: {
                Ink("🧭 導航到{0}".trf(target.name.tr), 14.4, Paper.navy, 900).frame(maxWidth: .infinity, minHeight: 44).background(Paper.round(12).fill(v2Mint))
            }
            .buttonStyle(.plain).padding(.top, 10).accessibilityIdentifier("share-nav")
        }
        .accessibilityIdentifier("share-nav-card")
    }
}

private func dotMark(_ name: String) -> String {
    name.unicodeScalars.contains { (0x2E80...0x9FFF).contains($0.value) } ? String(name.suffix(1)) : String(name.prefix(1)).uppercased()
}
private func rankColor(_ k: ShareRank) -> Color {
    k.row.member.me ? Color(argb: 0xFFFFD54F) : k.row.resting ? Color(argb: 0xFFF2994A) : k.row.near ? Color(argb: 0xFF3ED598) : Color(argb: 0xFF7EB6F2)
}

/// 全員排位圖：起點到目的地一條線，隊伍佔的那段亮起來；圓點照前後排，太近就往上疊（最多三層）；下面列名次。
struct ShareRankChart: View {
    let target: SharePlace
    let ranks: [ShareRank]
    @State private var picked: ShareRank?
    var body: some View {
        let on = ranks.filter { $0.row.eta != nil }
        VStack(alignment: .leading, spacing: 0) {
            HStack { Ink("🏁 排位", 13.6, v2Snow, 900).frame(maxWidth: .infinity, alignment: .leading); Ink("點人看狀態", 11.5, v2Slate, 600) }
            if !on.isEmpty {
                let lo = on.map(\.progress).min() ?? 0, hi = on.map(\.progress).max() ?? 0
                HStack(spacing: 6) {
                    Ink("起點", 11, v2Steel, 600)
                    GeometryReader { geo in
                        ZStack(alignment: .leading) {
                            Capsule().fill(v2Track).frame(height: 4)
                            Capsule().fill(v2Mint.opacity(0.45)).frame(width: geo.size.width * hi, height: 4)
                            Capsule().fill(v2Amber).frame(width: max(10, geo.size.width * (hi - lo)), height: 10).offset(x: geo.size.width * lo)
                        }
                        .frame(maxHeight: .infinity)
                    }
                    .frame(height: 10)
                    Ink("🚩 " + target.name.tr, 11, v2Steel, 600)
                }
                .padding(.top, 6)
            }
            GeometryReader { geo in
                let dot: CGFloat = 26, gap: CGFloat = 28
                let width = geo.size.width - dot
                let lanes = laneOf(on, width: width, gap: gap)
                let laneCount = (lanes.values.max() ?? 0) + 1
                ZStack(alignment: .bottomLeading) {
                    Capsule().fill(v2Track).frame(height: 3).padding(.horizontal, dot / 2).padding(.vertical, dot / 2 - 1.5)
                    ForEach(Array(on.enumerated()), id: \.offset) { _, k in
                        Button { picked = k } label: {
                            Circle().fill(rankColor(k)).frame(width: dot, height: dot)
                                .overlay(Ink(k.row.member.me ? "你".tr : dotMark(k.row.member.name.tr), 11.5, Paper.navy, 900))
                        }
                        .buttonStyle(.plain)
                        .offset(x: width * k.lead, y: -CGFloat(lanes[ObjectIdentifier(k)] ?? 0) * 30)
                    }
                }
                .frame(width: geo.size.width, height: CGFloat(laneCount * 30 + 4), alignment: .bottomLeading)
            }
            .frame(height: CGFloat(((laneOf(on, width: 300, gap: 28).values.max() ?? 0) + 1) * 30 + 4))
            .padding(.top, 10)
            if on.count > 1 {
                HStack {
                    Ink("最後 {0} 公里".trf(LocationShare.shared.kmText(km: on.map(\.row.km).max() ?? 0)), 11, v2Steel, 600).frame(maxWidth: .infinity, alignment: .leading)
                    Ink("最前 {0} 公里 → 🚩".trf(LocationShare.shared.kmText(km: on.map(\.row.km).min() ?? 0)), 11, v2Steel, 600)
                }
                .padding(.top, 3)
            }
            ForEach(Array(ranks.enumerated()), id: \.offset) { _, k in
                let r = k.row
                let right = r.eta == nil ? "沒在共享".tr : r.resting ? "{0} 公里".trf(r.kmText) + " · " + "休息中".tr
                    : "{0} 公里".trf(r.kmText) + " · " + "約 {0} 分到".trf(Int(r.eta?.int32Value ?? 0))
                Button { picked = k } label: {
                    HStack(spacing: 9) {
                        Circle().fill(rankColor(k)).frame(width: 22, height: 22).overlay(Ink("\(k.place)", 11.5, Paper.navy, 900))
                        Ink(r.member.me ? "你".tr : r.member.name.tr, 13.4, r.member.me ? v2Amber : v2Snow, 800).frame(maxWidth: .infinity, alignment: .leading)
                        Ink(right, 12.4, r.resting ? v2Amber : v2Ice, 600)
                        Ink("›", 14, v2Slate, 700)
                    }
                    .frame(minHeight: 34).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            .padding(.top, 8)
        }
        .sheet(item: Binding(get: { picked.map(Picked.init) }, set: { picked = $0?.rank })) { p in
            let k = p.rank
            VStack(alignment: .leading, spacing: 8) {
                Ink((k.row.member.me ? "你".tr : k.row.member.name.tr) + " · " + "第 {0} 名".trf(Int(k.place)), 17, v2Snow, 900)
                ForEach(Array(statusItems(k, target, ranks.count).enumerated()), id: \.offset) { _, item in
                    HStack(alignment: .top) {
                        Ink(item.0, 13, v2Steel, 600).frame(width: 96, alignment: .leading)
                        Ink(item.1, 13.6, k.row.resting ? v2Amber : v2Ice, 700)
                    }
                }
                Button { picked = nil } label: {
                    Ink("知道了", 14, Paper.navy, 900).frame(maxWidth: .infinity, minHeight: 42).background(Paper.round(12).fill(v2Mint))
                }
                .buttonStyle(.plain).padding(.top, 4)
            }
            .padding(18).frame(maxHeight: .infinity, alignment: .top).background(v2Night.ignoresSafeArea())
            .presentationDetents([.medium])
        }
    }

    private struct Picked: Identifiable { let rank: ShareRank; var id: ObjectIdentifier { ObjectIdentifier(rank) } }

    private func laneOf(_ on: [ShareRank], width: CGFloat, gap: CGFloat) -> [ObjectIdentifier: Int] {
        var lanes: [ObjectIdentifier: Int] = [:]
        var lastX: [CGFloat] = [-999, -999, -999]
        for k in on.sorted(by: { $0.lead < $1.lead }) {
            let x = width * k.lead
            let lane = (0..<3).first { x - lastX[$0] >= gap } ?? (0..<3).min { lastX[$0] < lastX[$1] }!
            lastX[lane] = x; lanes[ObjectIdentifier(k)] = lane
        }
        return lanes
    }
}
