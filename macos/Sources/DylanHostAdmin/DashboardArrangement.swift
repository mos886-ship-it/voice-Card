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

    static func arrangement(from saved: String) -> [Self] {
        var seen = Set<Self>()
        let existing = saved.split(separator: ",").compactMap { Self(rawValue: String($0)) }
        return (existing + allCases).filter { seen.insert($0).inserted }
    }
}

struct DashboardTileIdentity: LayoutValueKey {
    static let defaultValue: DashboardTile? = nil
}

struct DashboardTileFrames: PreferenceKey {
    static let defaultValue: [DashboardTile: CGRect] = [:]

    static func reduce(value: inout [DashboardTile: CGRect], nextValue: () -> [DashboardTile: CGRect]) {
        value.merge(nextValue(), uniquingKeysWith: { _, new in new })
    }
}

enum DashboardSnap {
    static let spacing: CGFloat = 8
    private static let threshold: CGFloat = 10

    static func origin(for frame: CGRect, near neighbors: [CGRect]) -> CGPoint {
        func closest(_ candidates: [CGFloat]) -> CGFloat {
            candidates.filter { abs($0) <= threshold }.min { abs($0) < abs($1) } ?? 0
        }

        var horizontal: [CGFloat] = []
        var vertical: [CGFloat] = []
        let nearby = threshold + spacing
        for other in neighbors {
            if frame.minY <= other.maxY + nearby && frame.maxY >= other.minY - nearby {
                horizontal += [other.minX - frame.minX, other.maxX - frame.maxX,
                               other.maxX + spacing - frame.minX, other.minX - spacing - frame.maxX]
            }
            if frame.minX <= other.maxX + nearby && frame.maxX >= other.minX - nearby {
                vertical += [other.minY - frame.minY, other.maxY - frame.maxY,
                             other.maxY + spacing - frame.minY, other.minY - spacing - frame.maxY]
            }
        }
        return CGPoint(x: max(0, frame.minX + closest(horizontal)),
                       y: max(0, frame.minY + closest(vertical)))
    }

    static func avoidingOverlaps(_ frames: [CGRect], prioritizing index: Int? = nil) -> [CGRect] {
        let order = frames.indices.sorted { left, right in
            if left == right { return false }
            if left == index { return true }
            if right == index { return false }
            if frames[left].minY == frames[right].minY { return left < right }
            return frames[left].minY < frames[right].minY
        }
        var resolved = frames
        var placed: [CGRect] = []
        for item in order {
            var frame = frames[item]
            while let nextY = placed.compactMap({ other -> CGFloat? in
                guard frame.minX < other.maxX, frame.maxX > other.minX,
                      frame.minY < other.maxY + spacing, frame.maxY + spacing > other.minY else {
                    return nil
                }
                return other.maxY + spacing
            }).max() {
                frame.origin.y = nextY
            }
            resolved[item] = frame
            placed.append(frame)
        }
        return resolved
    }
}

struct DashboardArrangement: Layout {
    let viewportWidth: CGFloat
    let positions: [String: CGPoint]
    private let spacing = DashboardSnap.spacing
    private let columns = 4

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let items = frames(subviews: subviews)
        return CGSize(width: max(viewportWidth, items.map(\.maxX).max() ?? 0),
                      height: items.map(\.maxY).max() ?? 0)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        for (tile, frame) in zip(subviews, frames(subviews: subviews)) {
            tile.place(at: CGPoint(x: bounds.minX + frame.minX, y: bounds.minY + frame.minY),
                       anchor: .topLeading, proposal: ProposedViewSize(frame.size))
        }
    }

    private func frames(subviews: Subviews) -> [CGRect] {
        let unit = max(0, (viewportWidth - CGFloat(columns - 1) * spacing) / CGFloat(columns))
        var bottoms = Array(repeating: CGFloat.zero, count: columns)
        let preferred = subviews.map { tile in
            let identity = tile[DashboardTileIdentity.self]
            let span = identity?.columns ?? 1
            let candidates = (0...(columns - span)).map { start in
                (start: start, y: bottoms[start..<(start + span)].max() ?? 0)
            }
            let position = candidates.min { $0.y < $1.y }!
            let tileWidth = CGFloat(span) * (unit + spacing) - spacing
            let height = tile.sizeThatFits(ProposedViewSize(width: tileWidth, height: nil)).height
            for column in position.start..<(position.start + span) {
                bottoms[column] = position.y + height + spacing
            }
            let fallback = CGPoint(x: CGFloat(position.start) * (unit + spacing), y: position.y)
            let origin = identity.flatMap { positions[$0.rawValue] } ?? fallback
            return CGRect(origin: origin, size: CGSize(width: tileWidth, height: height))
        }
        return DashboardSnap.avoidingOverlaps(preferred)
    }
}

struct DashboardTileEditor<Content: View>: View {
    let tile: DashboardTile
    let editing: Bool
    let moving: Bool
    let drag: (CGSize, Bool) -> Void
    @ViewBuilder let content: Content

    var body: some View {
        content
            .disabled(editing)
            .overlay {
                if editing {
                    RoundedRectangle(cornerRadius: 15)
                        .strokeBorder(moving ? Color.accentColor : .secondary.opacity(0.30),
                                      lineWidth: moving ? 2 : 1)
                        .shadow(color: moving ? .accentColor.opacity(0.28) : .clear, radius: 7)
                        .allowsHitTesting(false)
                }
            }
            .overlay(alignment: .topTrailing) {
                if editing {
                    Image(systemName: "line.3.horizontal.decrease")
                        .font(.callout.weight(.semibold))
                        .foregroundStyle(moving ? Color.accentColor : .secondary)
                        .frame(width: 27, height: 24)
                        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 7))
                        .overlay {
                            RoundedRectangle(cornerRadius: 7).strokeBorder(.secondary.opacity(0.18))
                        }
                        .padding(5)
                        .gesture(
                            DragGesture(coordinateSpace: .named("dashboardCanvas"))
                                .onChanged { drag($0.translation, false) }
                                .onEnded { drag($0.translation, true) }
                        )
                        .help("拖曳\(tile.title)")
                        .accessibilityLabel("移動\(tile.title)")
                }
            }
    }
}
