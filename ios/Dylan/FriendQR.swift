import CoreImage.CIFilterBuiltins
import SwiftUI

private enum FriendQR {
    static func image(_ id: String) -> UIImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(id.utf8)
        filter.correctionLevel = "H"
        guard let code = filter.outputImage,
              let bitmap = CIContext().createCGImage(code, from: code.extent) else { return nil }
        let scale = 12
        let side = CGFloat((bitmap.width + 8) * scale)
        return UIGraphicsImageRenderer(size: CGSize(width: side, height: side)).image { renderer in
            let context = renderer.cgContext
            UIColor.white.setFill()
            context.fill(CGRect(x: 0, y: 0, width: side, height: side))
            context.interpolationQuality = .none
            UIImage(cgImage: bitmap).draw(in: CGRect(x: 48, y: 48, width: CGFloat(bitmap.width * scale), height: CGFloat(bitmap.height * scale)))
            let badge = CGRect(x: (side - 60) / 2, y: (side - 60) / 2, width: 60, height: 60)
            context.fillEllipse(in: badge)
            UIImage(named: "Logo")?.draw(in: badge.insetBy(dx: 3, dy: 3))
        }
    }
}

struct FriendQRThumbnail: View {
    let id: String
    var body: some View {
        HStack(spacing: 5) {
            VStack(alignment: .trailing, spacing: 1) {
                Text("我的 ID".tr).font(.caption2)
                Text(id).font(.system(.caption2, design: .monospaced)).bold()
            }
            if let image = FriendQR.image(id) {
                Image(uiImage: image).interpolation(.none).resizable().frame(width: 34, height: 34)
            }
        }
        .padding(5)
        .foregroundStyle(Brand.text)
        .accessibilityElement(children: .combine)
    }
}

struct FriendQRSheet: View {
    let id: String
    @Environment(\.dismiss) private var dismiss
    @State private var share: URL?

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                if let image = FriendQR.image(id) {
                    Image(uiImage: image).interpolation(.none).resizable().scaledToFit()
                        .frame(maxWidth: 270).accessibilityLabel("我的 ID".tr + " " + id)
                }
                Text(id).font(.system(.title2, design: .monospaced)).textSelection(.enabled)
                if let share {
                    ShareLink(item: share, message: Text(id)) { Label("分享".tr, systemImage: "square.and.arrow.up") }
                }
            }
            .padding()
            .navigationTitle("我的 ID".tr)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("關閉".tr) { dismiss() } } }
        }
        .task {
            let url = FileManager.default.temporaryDirectory.appendingPathComponent("Dylan-Friend-QR-\(UUID().uuidString).png")
            if let png = FriendQR.image(id)?.pngData(), (try? png.write(to: url, options: .atomic)) != nil {
                share = url
            }
        }
    }
}
