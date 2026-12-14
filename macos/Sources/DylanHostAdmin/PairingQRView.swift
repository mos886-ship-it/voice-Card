import AppKit
import CoreImage.CIFilterBuiltins
import SwiftUI

/// 配對新裝置的 QR 碼（2026-12-14 使用者要）：跟 S1 要一次性配對碼，組成 App 認得的 dylan://pair 連結。
enum PairingLink {
    static let lifetime: TimeInterval = 10 * 60

    static func make(publicURL: String, code: String) -> String? {
        guard URL(string: publicURL)?.host != nil, !code.isEmpty else { return nil }
        var parts = URLComponents()
        parts.scheme = "dylan"
        parts.host = "pair"
        parts.queryItems = [URLQueryItem(name: "url", value: publicURL), URLQueryItem(name: "code", value: code)]
        // URLComponents 不會編碼 query 裡的「:」「/」，App 端用 URLComponents 解析，結果一樣
        parts.percentEncodedQuery = parts.queryItems?.map {
            "\($0.name)=\($0.value?.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "")"
        }.joined(separator: "&")
        return parts.string
    }

    static func image(_ text: String, size: CGFloat = 300) -> NSImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage else { return nil }
        let scale = max(1, (size / output.extent.width).rounded(.down))
        let scaled = output.transformed(by: CGAffineTransform(scaleX: scale, y: scale))
        guard let cg = CIContext().createCGImage(scaled, from: scaled.extent) else { return nil }
        return NSImage(cgImage: cg, size: NSSize(width: scaled.extent.width, height: scaled.extent.height))
    }
}

struct PairingQRView: View {
    let connection: HostConnection
    @Environment(\.dismiss) private var dismiss
    @State private var image: NSImage?
    @State private var expires: Date?
    @State private var error: String?
    @State private var loading = false

    var body: some View {
        VStack(spacing: 14) {
            Text("配對新裝置").font(.title2.weight(.semibold))
            Text("用 iPhone／iPad 的相機掃描，點「在大D中打開」；或在大D App「設定 → 大D的主機 → 掃描 QR 碼」。")
                .font(.callout).foregroundStyle(.secondary).multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
            ZStack {
                RoundedRectangle(cornerRadius: 14).fill(.white)
                if let image {
                    Image(nsImage: image).interpolation(.none).resizable().scaledToFit().padding(16)
                        .accessibilityLabel("配對 QR 碼")
                } else if loading {
                    ProgressView()
                } else if let error {
                    Text(error).foregroundStyle(.red).multilineTextAlignment(.center).padding()
                }
            }
            .frame(width: 300, height: 300)
            TimelineView(.periodic(from: .now, by: 1)) { context in
                Text(statusLine(now: context.date)).font(.callout).monospacedDigit().foregroundStyle(.secondary)
            }
            HStack {
                Button("產生新的") { Task { await load() } }.disabled(loading)
                Spacer()
                Button("完成") { dismiss() }.keyboardShortcut(.defaultAction)
            }
        }
        .padding(24)
        .frame(width: 380)
        .task { await load() }
        .onDisappear { image = nil }
    }

    private func statusLine(now: Date) -> String {
        guard let expires else { return " " }
        let left = Int(expires.timeIntervalSince(now))
        if left <= 0 { return "已過期，請按「產生新的」" }
        return String(format: "%d:%02d 內有效、只能用一次", left / 60, left % 60)
    }

    private func load() async {
        loading = true
        error = nil
        image = nil
        expires = nil
        defer { loading = false }
        guard let publicURL = connection.publicURL else {
            error = "這台 Mac 的主機設定沒有對外位址（public_url），無法產生配對 QR。"
            return
        }
        do {
            let code = try await connection.client.setupCode()
            guard let link = PairingLink.make(publicURL: publicURL, code: code),
                  let qr = PairingLink.image(link) else { throw HostError.invalidResponse }
            image = qr
            expires = Date().addingTimeInterval(PairingLink.lifetime)
        } catch {
            self.error = error.localizedDescription
        }
    }
}
