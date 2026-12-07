import SwiftUI
import UIKit

struct RadialState {
    enum Level { case home, feature, section }
    var level = Level.home
    var open = false
    var target: Tab?
}

struct RadialNavigation: View {
    let tab: Tab
    @Binding var state: RadialState
    let select: (Tab) -> Void
    @AppStorage("radial_left") private var left = false
    @AppStorage("talk_tab") private var talkSection = 0
    @AppStorage("hub_records") private var records = 0
    @AppStorage("hub_food") private var food = 0
    @AppStorage("hub_translate") private var translate = 0
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var hover: String?
    @State private var moving = false
    @State private var displacement: CGFloat = 0

    private struct Item: Identifiable {
        let id: String
        let title: String
        let icon: String
        let x: CGFloat
        let y: CGFloat
        var inner = false
        let action: () -> Void
    }

    /// 2026-12-07 使用者回報「不知道該按哪個」：全部排在同一條弧上（半徑 200，從正上方到正側邊等角度），每顆旁邊有文字。
    private static let radius: CGFloat = 200
    private static let labelGap: CGFloat = 48

    private static func arc(_ n: Int) -> [(CGFloat, CGFloat)] {
        (0..<n).map { i in
            let a = (90.0 - 90.0 * Double(i) / Double(max(n - 1, 1))) * .pi / 180
            return (radius * CGFloat(cos(a)), -radius * CGFloat(sin(a)))
        }
    }

    private var section: Int {
        switch tab {
        case .records: records
        case .food: food
        case .translate: translate
        case .talk: talkSection
        default: 0
        }
    }

    private var sections: [(String, String)] {
        switch tab {
        case .records: Array(zip(Pillar.records.tabs, ["waveform", "chart.bar", "folder", "gearshape"]))
        case .food: Array(zip(Pillar.food.tabs, ["fork.knife", "list.bullet", "chart.bar", "gearshape"]))
        case .translate: Array(zip(Pillar.translate.tabs, ["character.bubble", "list.bullet", "chart.bar", "gearshape"]))
        case .talk: [("好友".tr,"person.2"),("聊天".tr,"bubble.left.and.bubble.right"),("通話".tr,"phone"),("設定".tr,"gearshape")]
        default: []
        }
    }

    private func icon(_ tab: Tab) -> String {
        switch tab {
        case .home: "house.fill"
        case .records: "waveform"
        case .food: "fork.knife"
        case .translate: "character.bubble"
        case .talk: "bubble.left.and.bubble.right.fill"
        case .settings: "gearshape.fill"
        }
    }

    private func feature(_ next: Tab) {
        state.target = next
        select(next)
        state.level = next == .home || next == .settings ? .home : .feature
        state.open = state.level == .feature
    }

    private func choose(_ index: Int) {
        switch tab {
        case .records: records = index
        case .food: food = index
        case .translate: translate = index
        case .talk: talkSection = index
        default: break
        }
        state.level = .section
        state.open = false
    }

    private var items: [Item] {
        if state.level == .home {
            let positions = Self.arc(Tab.allCases.count)
            return zip(Tab.allCases, positions).map { next, point in
                Item(id: next.rawValue, title: next.label, icon: icon(next), x: point.0, y: point.1) { feature(next) }
            }
        }
        // 子分頁在前，最後是「上一層」「回首頁」（靠近側邊、拇指最好按）
        let positions = Self.arc(sections.count + 2)
        let n = sections.count
        return sections.enumerated().map { index, entry in
            Item(id: "section-\(index)", title: entry.0, icon: entry.1, x: positions[index].0, y: positions[index].1) { choose(index) }
        } + [
            Item(id: "up", title: "上一層".tr, icon: "arrow.backward", x: positions[n].0, y: positions[n].1, inner: true) {
                state.level = state.level == .section ? .feature : .home
            },
            Item(id: "home", title: "回首頁".tr, icon: icon(.home), x: positions[n + 1].0, y: positions[n + 1].1, inner: true) { feature(.home) }
        ]
    }

    private func activate(_ item: Item) {
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        item.action()
    }

    var body: some View {
        GeometryReader { geometry in
            let centerX = left ? 46.0 : geometry.size.width - 46
            let centerY = geometry.size.height - 46
            let direction: CGFloat = left ? 1 : -1
            let currentIcon = (state.level == .section || section != 0) && sections.indices.contains(section)
                ? sections[section].1 : icon(tab)
            ZStack {
                if state.open {
                    Color.black.opacity(0.55).ignoresSafeArea()
                        .onTapGesture { state.open = false }.accessibilityHidden(true)
                }
                ForEach(items) { item in
                    let selected = item.id == tab.rawValue || item.id == "section-\(section)"
                    Button { activate(item) } label: {
                        Image(systemName: item.icon)
                            .font(.system(size: 20, weight: .semibold))
                            .foregroundStyle(item.inner || selected ? Brand.bg : Brand.text)
                            .frame(width: 50, height: 50)
                            .background(Circle().fill(item.inner || selected ? Brand.text : Brand.surface))
                            .overlay(Circle().strokeBorder(.white.opacity(hover == item.id ? 0.85 : 0.2), lineWidth: hover == item.id ? 3 : 1))
                            .shadow(color: .black.opacity(0.25), radius: 6, y: 4)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(item.title)
                    .accessibilityAddTraits(selected ? .isSelected : [])
                    .accessibilityHidden(!state.open)
                    .allowsHitTesting(state.open)
                    .scaleEffect(state.open ? (hover == item.id ? 1.18 : 1) : 0.4)
                    .opacity(state.open ? 1 : 0)
                    .position(x: centerX + (state.open ? direction * item.x : 0), y: centerY + (state.open ? item.y : 0))
                }
                // 每顆泡泡的文字（外側、往畫面中間），點文字也可以；對無障礙隱藏（泡泡本身已有說明）
                ForEach(items) { item in
                    let selected = item.id == tab.rawValue || item.id == "section-\(section)"
                    let r = max(hypot(item.x, item.y), 1)
                    let k = (r + Self.labelGap) / r
                    Text(item.title)
                        .font(.labelLarge).lineLimit(1).fixedSize()
                        .foregroundStyle(selected ? Brand.bg : Brand.text)
                        .padding(.horizontal, 8).padding(.vertical, 3)
                        .background(RoundedRectangle(cornerRadius: 10).fill((selected ? Brand.text : Brand.surface).opacity(0.92)))
                        .onTapGesture { activate(item) }
                        .accessibilityHidden(true)
                        .allowsHitTesting(state.open)
                        .opacity(state.open ? 1 : 0)
                        .position(x: min(geometry.size.width - 44, max(44, centerX + (state.open ? direction * item.x * k : 0))),
                                  y: centerY + (state.open ? item.y * k : 0))
                }
                Button { state.open.toggle() } label: {
                    // 打開時是 ✕（收起）；收著時是所在頁的圖示＋「選單」，免得跟弧上的「今天」房子搞混
                    Group {
                        if state.open {
                            Image(systemName: "xmark").font(.system(size: 22, weight: .bold))
                        } else {
                            VStack(spacing: 1) {
                                Image(systemName: currentIcon).font(.system(size: 20, weight: .semibold))
                                Text("選單".tr).font(.system(size: 10, weight: .semibold)).lineLimit(1)
                            }
                        }
                    }
                        .foregroundStyle(Brand.bg)
                        .frame(width: 60, height: 60)
                        .background(Circle().fill(Brand.text))
                        .shadow(color: .black.opacity(0.25), radius: 7, y: 4)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(state.open ? "關閉選單".tr : "開啟選單".tr)
                .accessibilityValue(tab.label)
                .simultaneousGesture(LongPressGesture(minimumDuration: 0.23, maximumDistance: 12)
                    .onEnded { _ in if !moving { state.open = true } })
                .simultaneousGesture(DragGesture(minimumDistance: 12, coordinateSpace: .global)
                    .onChanged { value in
                        let delta = value.translation
                        if !state.open && (moving || abs(delta.width) > abs(delta.height) * 1.8) {
                            moving = true
                            displacement = min(geometry.size.width - 46, max(46, centerX + delta.width)) - centerX
                            return
                        }
                        state.open = true
                        let next = items.first { hypot(delta.width - direction * $0.x, delta.height - $0.y) <= 25 }?.id
                        if next != hover, next != nil { UISelectionFeedbackGenerator().selectionChanged() }
                        hover = next
                    }
                    .onEnded { value in
                        if moving {
                            left = centerX + value.translation.width < geometry.size.width / 2
                        } else if let choice = items.first(where: { $0.id == hover }) {
                            activate(choice)
                        }
                        moving = false
                        displacement = 0
                        hover = nil
                    })
                .position(x: centerX + displacement, y: centerY)
            }
            .accessibilityAction(.escape) {
                if state.level == .home { state.open = false }
                else { state.level = state.level == .section ? .feature : .home }
            }
            .animation(reduceMotion ? nil : .easeOut(duration: state.open ? 0.21 : 0.15), value: state.open)
        }
    }
}
