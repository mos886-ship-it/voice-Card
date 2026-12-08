import Foundation
import ImageIO
import UserNotifications

final class PhotoNotificationService: UNNotificationServiceExtension {
    override func didReceive(_ request: UNNotificationRequest, withContentHandler handler: @escaping (UNNotificationContent) -> Void) {
        guard let content = request.content.mutableCopy() as? UNMutableNotificationContent,
              content.userInfo["t"] as? String == "photo_wake",
              let preview = content.userInfo["preview"] as? String, preview.count <= 2_400,
              let jpg = Data(base64Encoded: preview),
              let image = CGImageSourceCreateWithData(jpg as CFData, nil),
              let properties = CGImageSourceCopyPropertiesAtIndex(image, 0, nil) as? [CFString: Any],
              let width = properties[kCGImagePropertyPixelWidth] as? Int,
              let height = properties[kCGImagePropertyPixelHeight] as? Int,
              (1...96).contains(width), (1...96).contains(height) else {
            handler(request.content)
            return
        }
        let file = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".jpg")
        do {
            try jpg.write(to: file, options: .atomic)
            content.attachments = [try UNNotificationAttachment(identifier: "photo-preview", url: file)]
        } catch {
            handler(request.content)
            return
        }
        handler(content)
    }
}
