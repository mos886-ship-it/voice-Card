import SwiftUI

struct PrimaryModuleRow: Layout {
    var leadingColumns = 1
    private let spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        guard !subviews.isEmpty else { return .zero }
        let width = proposal.width ?? 906
        let widths = widths(total: width, count: subviews.count)
        let height = zip(subviews, widths).map { child, column in
            child.sizeThatFits(ProposedViewSize(width: column, height: nil)).height
        }.max() ?? 0
        return CGSize(width: width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        guard !subviews.isEmpty else { return }
        var x = bounds.minX
        for (child, column) in zip(subviews, widths(total: bounds.width, count: subviews.count)) {
            child.place(at: CGPoint(x: x, y: bounds.minY), anchor: .topLeading,
                        proposal: ProposedViewSize(width: column, height: bounds.height))
            x += column + spacing
        }
    }

    private func widths(total: CGFloat, count: Int) -> [CGFloat] {
        let columns = count + leadingColumns - 1
        let unit = max(0, (total - CGFloat(columns - 1) * spacing) / CGFloat(columns))
        return [CGFloat(leadingColumns) * unit + CGFloat(leadingColumns - 1) * spacing]
            + Array(repeating: unit, count: count - 1)
    }
}
