import SwiftUI

struct DashboardModule<Content: View>: View {
    let title: String
    let icon: String
    let tint: Color
    var fillsHeight = false
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 7) {
            HStack(spacing: 8) {
                Image(systemName: icon)
                    .font(.callout.weight(.semibold))
                    .foregroundStyle(tint)
                    .frame(width: 23, height: 23)
                    .background(tint.opacity(0.12).gradient, in: RoundedRectangle(cornerRadius: 7))
                    .overlay {
                        RoundedRectangle(cornerRadius: 7).strokeBorder(tint.opacity(0.14))
                    }
                    .accessibilityHidden(true)
                Text(title).font(DashboardTypography.card)
            }
            .accessibilityAddTraits(.isHeader)

            content
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(10)
        .frame(maxWidth: .infinity, maxHeight: fillsHeight ? .infinity : nil, alignment: .topLeading)
        .background {
            let shape = RoundedRectangle(cornerRadius: 15)
            shape.fill(.regularMaterial)
                .overlay {
                    shape.fill(LinearGradient(colors: [tint.opacity(0.065), .clear],
                                              startPoint: .topLeading, endPoint: .bottomTrailing))
                }
                .shadow(color: .black.opacity(0.12), radius: 4, x: 0, y: 2)
        }
        .overlay {
            RoundedRectangle(cornerRadius: 15)
                .strokeBorder(LinearGradient(colors: [.primary.opacity(0.16), .primary.opacity(0.07)],
                                             startPoint: .topLeading, endPoint: .bottomTrailing))
                .allowsHitTesting(false)
        }
    }
}
