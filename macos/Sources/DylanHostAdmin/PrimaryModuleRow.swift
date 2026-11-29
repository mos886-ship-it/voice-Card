import SwiftUI

struct PrimaryModuleRow: Layout {
    private let spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        guard !subviews.isEmpty else { return .zero }
        let width = proposal.width ?? 906
        let column = columnWidth(total: width, count: subviews.count)
        let height = subviews.map {
            $0.sizeThatFits(ProposedViewSize(width: column, height: nil)).height
        }.max() ?? 0
        return CGSize(width: width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        guard !subviews.isEmpty else { return }
        let column = columnWidth(total: bounds.width, count: subviews.count)
        for (index, child) in subviews.enumerated() {
            let x = bounds.minX + CGFloat(index) * (column + spacing)
            child.place(at: CGPoint(x: x, y: bounds.minY), anchor: .topLeading,
                        proposal: ProposedViewSize(width: column, height: bounds.height))
        }
    }

    private func columnWidth(total: CGFloat, count: Int) -> CGFloat {
        max(0, (total - CGFloat(count - 1) * spacing) / CGFloat(count))
    }
}
