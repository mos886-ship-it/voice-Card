import SwiftUI

struct ServiceSignal: View {
    enum Level {
        case normal, pending, stopped

        var color: Color {
            switch self {
            case .normal: .green
            case .pending: .yellow
            case .stopped: .red
            }
        }

        var symbol: String {
            switch self {
            case .normal: "checkmark"
            case .pending: "ellipsis"
            case .stopped: "xmark"
            }
        }
    }

    let title: String
    let level: Level

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: level.symbol)
                .font(.system(size: 17, weight: .heavy))
                .foregroundStyle(.black.opacity(0.85))
                .frame(width: 36, height: 36)
                .background(level.color.gradient, in: Circle())
                .overlay {
                    Circle().strokeBorder(.primary.opacity(0.18))
                }
                .accessibilityHidden(true)
            Text(title)
                .font(.title3.weight(.semibold))
                .lineLimit(1)
                .minimumScaleFactor(0.85)
        }
        .accessibilityElement(children: .combine)
    }
}
