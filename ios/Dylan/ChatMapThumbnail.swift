import MapKit
import SwiftUI

/// 聊天位置訊息的地圖縮圖（使用者 2026-12-07：位置改用縮圖，不要只有文字；跟 Android ChatMapThumbnail 一樣 130 高、中心紅點白邊）。
/// 用 Apple 地圖 MKMapSnapshotter（免費、不用另外標 OSM，Apple 的標示在圖上）。同一個座標（小數第 5 位）在記憶體快取，連續位置只在座標變了才重拍。
struct ChatMapThumbnail: View {
    let coordinate: CLLocationCoordinate2D
    @State private var image: UIImage?

    private var key: String { String(format: "%.5f,%.5f", coordinate.latitude, coordinate.longitude) }

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 10).fill(Brand.textMuted.opacity(0.15))
            if let image {
                Image(uiImage: image).resizable().scaledToFill()
                    .frame(maxWidth: .infinity).frame(height: 130).clipped()
                Circle().fill(.white).frame(width: 14, height: 14)
                Circle().fill(Color(red: 229 / 255, green: 57 / 255, blue: 53 / 255)).frame(width: 10, height: 10)
            } else {
                Text("地圖".tr).foregroundStyle(Brand.textMuted)
            }
        }
        .frame(maxWidth: .infinity).frame(height: 130)
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .accessibilityLabel("地圖".tr)
        .task(id: key) { image = await MapThumbs.image(for: coordinate, key: key) }
    }
}

@MainActor
private enum MapThumbs {
    private static let memory: NSCache<NSString, UIImage> = { let c = NSCache<NSString, UIImage>(); c.countLimit = 24; return c }()

    static func image(for coordinate: CLLocationCoordinate2D, key: String) async -> UIImage? {
        if let cached = memory.object(forKey: key as NSString) { return cached }
        let options = MKMapSnapshotter.Options()
        // 約等於 Android 的 zoom 16（420×230 圖塊範圍）
        options.region = MKCoordinateRegion(center: coordinate, latitudinalMeters: 500, longitudinalMeters: 900)
        options.size = CGSize(width: 320, height: 130)
        options.pointOfInterestFilter = .excludingAll
        guard let snapshot = try? await MKMapSnapshotter(options: options).start() else { return nil }
        memory.setObject(snapshot.image, forKey: key as NSString)
        return snapshot.image
    }
}
