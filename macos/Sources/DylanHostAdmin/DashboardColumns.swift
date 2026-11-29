import SwiftUI

struct DashboardColumns: Layout {
    private let spacing: CGFloat = 10
    private let proportions: [CGFloat] = [0.32, 0.43, 0.25]

    func sizeThatFits(
        proposal: ProposedViewSize, subviews: Subviews, cache: inout ()
    ) -> CGSize {
        guard subviews.count == proportions.count else { return .zero }
        let width = proposal.width ?? 906
        let widths = columnWidths(total: width)
        let height = zip(subviews, widths).map { view, column in
            view.sizeThatFits(ProposedViewSize(width: column, height: nil)).height
        }.max() ?? 0
        return CGSize(width: width, height: height)
    }

    func placeSubviews(
        in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()
    ) {
        guard subviews.count == proportions.count else { return }
        var x = bounds.minX
        for (view, width) in zip(subviews, columnWidths(total: bounds.width)) {
            view.place(at: CGPoint(x: x, y: bounds.minY), anchor: .topLeading,
                       proposal: ProposedViewSize(width: width, height: nil))
            x += width + spacing
        }
    }

    private func columnWidths(total: CGFloat) -> [CGFloat] {
        let available = max(0, total - CGFloat(proportions.count - 1) * spacing)
        return proportions.map { available * $0 }
    }
}
