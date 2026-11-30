import SwiftUI

enum DashboardTile: String, CaseIterable, Identifiable {
    case service, models, stun, versions, uptime, storage, memory, talk, modelSettings, reports, users, devices

    var id: Self { self }

    var title: String {
        switch self {
        case .service: "後台服務"
        case .models: "模型"
        case .stun: "STUN"
        case .versions: "軟體版本"
        case .uptime: "Mac 開機至今"
        case .storage: "儲存空間"
        case .memory: "記憶體"
        case .talk: "遠距對話"
        case .modelSettings: "模型設定"
        case .reports: "報告與工作"
        case .users: "使用者"
        case .devices: "配對裝置"
        }
    }

    var columns: Int {
        switch self {
        case .talk: 4
        case .users: 2
        default: 1
        }
    }

    private static let dragPrefix = "tw.dylan.hostadmin.dashboard/"

    var dragValue: String { Self.dragPrefix + rawValue }

    init?(dragValue: String) {
        guard dragValue.hasPrefix(Self.dragPrefix) else { return nil }
        self.init(rawValue: String(dragValue.dropFirst(Self.dragPrefix.count)))
    }

    static func arrangement(from saved: String) -> [Self] {
        var seen = Set<Self>()
        let existing = saved.split(separator: ",").compactMap { Self(rawValue: String($0)) }
        return (existing + allCases).filter { seen.insert($0).inserted }
    }
}

struct DashboardTileColumns: LayoutValueKey {
    static let defaultValue = 1
}

struct DashboardArrangement: Layout {
    private let spacing: CGFloat = 8
    private let columns = 4

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 906
        let items = frames(width: width, subviews: subviews)
        return CGSize(width: width, height: items.map(\.maxY).max() ?? 0)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        for (tile, frame) in zip(subviews, frames(width: bounds.width, subviews: subviews)) {
            tile.place(at: CGPoint(x: bounds.minX + frame.minX, y: bounds.minY + frame.minY),
                       anchor: .topLeading, proposal: ProposedViewSize(frame.size))
        }
    }

    private func frames(width: CGFloat, subviews: Subviews) -> [CGRect] {
        let unit = max(0, (width - CGFloat(columns - 1) * spacing) / CGFloat(columns))
        var bottoms = Array(repeating: CGFloat.zero, count: columns)
        return subviews.map { tile in
            let span = min(columns, max(1, tile[DashboardTileColumns.self]))
            let candidates = (0...(columns - span)).map { start in
                (start: start, y: bottoms[start..<(start + span)].max() ?? 0)
            }
            let position = candidates.min { $0.y < $1.y }!
            let tileWidth = CGFloat(span) * (unit + spacing) - spacing
            let height = tile.sizeThatFits(ProposedViewSize(width: tileWidth, height: nil)).height
            for column in position.start..<(position.start + span) {
                bottoms[column] = position.y + height + spacing
            }
            return CGRect(x: CGFloat(position.start) * (unit + spacing), y: position.y,
                          width: tileWidth, height: height)
        }
    }
}

struct DashboardTileEditor<Content: View>: View {
    let tile: DashboardTile
    let editing: Bool
    let move: (DashboardTile) -> Bool
    let nudge: (Int) -> Void
    @ViewBuilder let content: Content
    @State private var targeted = false

    var body: some View {
        content
            .disabled(editing)
            .overlay(alignment: .topTrailing) {
                if editing {
                    dragHandle
                }
            }
            .overlay {
                if editing {
                    RoundedRectangle(cornerRadius: 14)
                        .strokeBorder(targeted ? Color.accentColor : .secondary.opacity(0.35),
                                      style: StrokeStyle(lineWidth: targeted ? 3 : 1, dash: [5, 3]))
                        .allowsHitTesting(false)
                }
            }
            .dropDestination(for: String.self) { values, _ in
                guard editing, let value = values.first,
                      let source = DashboardTile(dragValue: value) else { return false }
                return move(source)
            } isTargeted: {
                targeted = editing && $0
            }
    }

    private var dragHandle: some View {
        Image(systemName: "line.3.horizontal")
            .font(.callout.weight(.semibold))
            .padding(7)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 6))
            .padding(5)
            .draggable(tile.dragValue)
            .help("拖曳\(tile.title)")
            .accessibilityLabel("移動\(tile.title)")
            .contextMenu {
                Button("往前移") { nudge(-1) }
                Button("往後移") { nudge(1) }
            }
            .accessibilityAction(named: "往前移") { nudge(-1) }
            .accessibilityAction(named: "往後移") { nudge(1) }
    }
}
