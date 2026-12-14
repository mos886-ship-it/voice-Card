import CoreImage.CIFilterBuiltins
import SwiftUI
import TalkCore

enum FriendQR {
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

/// 邀請 QR 碼（照 Android 10a1f85 `InviteQrDialog`）：朋友用手機相機掃 → 開 /join 頁照步驟安裝 → 開啟大D就配好主機、自動成為好友。
/// 畫面開著時螢幕不變暗；主機沒有對外網址時提醒朋友連同一個 Wi‑Fi。連結只在記憶體，不存相簿、不寫 log。
struct InviteQRSheet: View {
    let link: String
    @Environment(\.dismiss) private var dismiss
    @State private var idleBefore = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    if let image = FriendQR.image(link) {
                        Image(uiImage: image).interpolation(.none).resizable().scaledToFit()
                            .frame(maxWidth: 260).accessibilityLabel("邀請 QR 碼".tr)
                    }
                    Text("請朋友用手機相機掃描。24 小時內有效、只能用一次。".tr)
                        .font(.bodySmall).foregroundStyle(Brand.textMuted).multilineTextAlignment(.center)
                    if InviteLink.shared.lanOnly(link: link) {
                        Text("朋友要連到同一個 Wi‑Fi 才能用。".tr)
                            .font(.bodySmall.weight(.semibold)).foregroundStyle(.orange).multilineTextAlignment(.center)
                    }
                    Button {
                        ReportExport.share(["一起來用大D：點這個連結安裝並加入（24 小時內有效、只能用一次）\n{0}".trf(link)])
                    } label: { Label("分享連結".tr, systemImage: "square.and.arrow.up") }
                }
                .padding()
                .frame(maxWidth: .infinity)
            }
            .navigationTitle("邀請 QR 碼".tr).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成".tr) { dismiss() } } }
        }
        .onAppear { idleBefore = UIApplication.shared.isIdleTimerDisabled; UIApplication.shared.isIdleTimerDisabled = true }
        .onDisappear { UIApplication.shared.isIdleTimerDisabled = idleBefore }
    }
}

/// 掃到的邀請／配對 QR（`https://主機/join#c=…`、`dylan://pair?…`、`dylan-chat://pair?…`）。
enum InviteScan {
    static func parse(_ raw: String) -> InviteLink.Invite? {
        var s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        // talkcore 只認 dylan://pair；iOS 新版 App 的配對連結是 dylan-chat://pair，換成同一格式再解析
        if s.lowercased().hasPrefix("dylan-chat://pair?") { s = "dylan://" + s.dropFirst("dylan-chat://".count) }
        return InviteLink.shared.parse(raw: s)
    }
}
