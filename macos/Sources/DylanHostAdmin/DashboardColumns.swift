import SwiftUI

struct DashboardColumns: Layout {
    private let spacing: CGFloat = 12

    func sizeThatFits(
        proposal: ProposedViewSize, subviews: Subviews, cache: inout ()
    ) -> CGSize {
        guard subviews.count == 2 else { return .zero }
        let width = proposal.width ?? 906
        let (left, right) = widths(for: width, subviews: subviews)
        let height = max(
            subviews[0].sizeThatFits(ProposedViewSize(width: left, height: nil)).height,
            subviews[1].sizeThatFits(ProposedViewSize(width: right, height: nil)).height
        )
        return CGSize(width: width, height: height)
    }

    func placeSubviews(
        in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()
    ) {
        guard subviews.count == 2 else { return }
        let (left, right) = widths(for: bounds.width, subviews: subviews)
        subviews[0].place(at: bounds.origin, anchor: .topLeading,
                          proposal: ProposedViewSize(width: left, height: nil))
        subviews[1].place(at: CGPoint(x: bounds.minX + left + spacing, y: bounds.minY),
                          anchor: .topLeading, proposal: ProposedViewSize(width: right, height: nil))
    }

    private func widths(for width: CGFloat, subviews: Subviews) -> (CGFloat, CGFloat) {
        let available = max(0, width - spacing)
        let usersIdeal = subviews[1].sizeThatFits(.unspecified).width
        let minimum = min(available * 0.49, max(410, available * 0.45))
        let right = min(available * 0.49, max(minimum, usersIdeal))
        return (available - right, right)
    }
}
