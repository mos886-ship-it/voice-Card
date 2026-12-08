import CoreImage
import SwiftUI

/// 照片編輯（使用者 2026-12-08，照三星相簿／Kakao 的「編輯後發送」；跟 Android 1.1.442 PhotoEditor 一樣）：
/// 濾鏡、旋轉＋裁切比例、文字、貼圖、畫筆、復原，下面可打一句描述，右上「發送」。
/// 文字、貼圖、筆畫都用相對圖片的比例座標（0～1）存，大小也跟圖寬走，所以預覽看到的就是送出的。
enum PhotoEdit {
    static let penWidth: CGFloat = 0.012
    static let textSize: CGFloat = 0.075
    static let emojiSize: CGFloat = 0.14
    static let highlight = Color(red: 1, green: 0xD4 / 255, blue: 0x3B / 255)

    static let colors: [UIColor] = [.white, .black,
        UIColor(red: 1, green: 0x4D / 255, blue: 0x4F / 255, alpha: 1), UIColor(red: 1, green: 0xD4 / 255, blue: 0x3B / 255, alpha: 1),
        UIColor(red: 0x51 / 255, green: 0xCF / 255, blue: 0x66 / 255, alpha: 1), UIColor(red: 0x33 / 255, green: 0x9A / 255, blue: 0xF0 / 255, alpha: 1),
        UIColor(red: 0xCC / 255, green: 0x5D / 255, blue: 0xE8 / 255, alpha: 1)]
    static let emojis = ["😀", "😂", "😍", "🥰", "😎", "🤩", "😭", "😡", "👍", "👏", "🙏", "💪", "❤️", "🔥", "🎉", "⛳", "🍺", "🍜", "📍", "⭐", "🌸", "🐶", "✌️", "💯"]
    static let aspects: [(String, CGFloat?)] = [("原始", nil), ("1:1", 1), ("4:3", 4.0 / 3), ("3:4", 3.0 / 4), ("16:9", 16.0 / 9)]
    static let filters = ["原圖", "黑白", "鮮豔", "暖色", "冷色", "復古"]

    private static let context = CIContext()

    /// 跟 Android 的 ColorMatrix 一樣（偏移從 0～255 換成 0～1）
    static func filtered(_ image: UIImage, _ index: Int) -> UIImage {
        guard index > 0, let cg = image.cgImage else { return image }
        var input = CIImage(cgImage: cg)
        func matrix(_ r: [CGFloat], _ g: [CGFloat], _ b: [CGFloat], bias: [CGFloat] = [0, 0, 0]) -> CIImage? {
            let f = CIFilter(name: "CIColorMatrix")
            f?.setValue(input, forKey: kCIInputImageKey)
            f?.setValue(CIVector(x: r[0], y: r[1], z: r[2], w: 0), forKey: "inputRVector")
            f?.setValue(CIVector(x: g[0], y: g[1], z: g[2], w: 0), forKey: "inputGVector")
            f?.setValue(CIVector(x: b[0], y: b[1], z: b[2], w: 0), forKey: "inputBVector")
            f?.setValue(CIVector(x: 0, y: 0, z: 0, w: 1), forKey: "inputAVector")
            f?.setValue(CIVector(x: bias[0] / 255, y: bias[1] / 255, z: bias[2] / 255, w: 0), forKey: "inputBiasVector")
            return f?.outputImage
        }
        let out: CIImage?
        switch index {
        case 1: out = matrix([0.299, 0.587, 0.114], [0.299, 0.587, 0.114], [0.299, 0.587, 0.114])
        case 2:
            let f = CIFilter(name: "CIColorControls")
            f?.setValue(input, forKey: kCIInputImageKey)
            f?.setValue(1.5, forKey: kCIInputSaturationKey)
            out = f?.outputImage
        case 3: out = matrix([1.1, 0, 0], [0, 1.02, 0], [0, 0, 0.88], bias: [10, 0, 0])
        case 4: out = matrix([0.9, 0, 0], [0, 1, 0], [0, 0, 1.12], bias: [0, 0, 10])
        default: out = matrix([0.393, 0.769, 0.189], [0.349, 0.686, 0.168], [0.272, 0.534, 0.131])
        }
        input = out ?? input
        guard let result = context.createCGImage(input, from: input.extent) else { return image }
        return UIImage(cgImage: result)
    }

    /// 旋轉（90° 的倍數）後置中裁成 aspect（寬/高）
    static func transform(_ src: UIImage, rotation: Int, aspect: CGFloat?) -> UIImage {
        var image = src
        let size = src.size
        if rotation % 360 != 0 {
            let quarter = (rotation / 90) % 2 == 1
            let out = quarter ? CGSize(width: size.height, height: size.width) : size
            let format = UIGraphicsImageRendererFormat(); format.scale = 1
            image = UIGraphicsImageRenderer(size: out, format: format).image { ctx in
                let c = ctx.cgContext
                c.translateBy(x: out.width / 2, y: out.height / 2)
                c.rotate(by: CGFloat(rotation) * .pi / 180)
                src.draw(in: CGRect(x: -size.width / 2, y: -size.height / 2, width: size.width, height: size.height))
            }
        }
        guard let aspect else { return normalized(image) }
        let w = image.size.width, h = image.size.height
        let crop = w / h > aspect ? CGSize(width: (h * aspect).rounded(), height: h) : CGSize(width: w, height: (w / aspect).rounded())
        let format = UIGraphicsImageRendererFormat(); format.scale = 1
        return UIGraphicsImageRenderer(size: crop, format: format).image { _ in
            image.draw(at: CGPoint(x: -(w - crop.width) / 2, y: -(h - crop.height) / 2))
        }
    }

    /// 方向轉正、scale 1（之後的像素尺寸＝size）
    private static func normalized(_ image: UIImage) -> UIImage {
        if image.imageOrientation == .up, image.scale == 1 { return image }
        let format = UIGraphicsImageRendererFormat(); format.scale = 1
        let px = CGSize(width: image.size.width * image.scale, height: image.size.height * image.scale)
        return UIGraphicsImageRenderer(size: px, format: format).image { _ in image.draw(in: CGRect(origin: .zero, size: px)) }
    }

    static func font(_ size: CGFloat) -> UIFont { .systemFont(ofSize: size, weight: .bold) }

    /// 原尺寸畫好：濾鏡、筆畫、文字／貼圖 → JPEG
    static func render(base: UIImage, filter: Int, strokes: [PhotoEditModel.Stroke], items: [PhotoEditModel.Item]) -> Data? {
        let image = filtered(base, filter)
        let w = base.size.width, h = base.size.height
        let format = UIGraphicsImageRendererFormat(); format.scale = 1; format.opaque = true
        let result = UIGraphicsImageRenderer(size: base.size, format: format).image { ctx in
            image.draw(in: CGRect(origin: .zero, size: base.size))
            for s in strokes where !s.points.isEmpty {
                let path = UIBezierPath()
                path.lineWidth = w * penWidth; path.lineCapStyle = .round; path.lineJoinStyle = .round
                path.move(to: CGPoint(x: s.points[0].x * w, y: s.points[0].y * h))
                for p in s.points.dropFirst() { path.addLine(to: CGPoint(x: p.x * w, y: p.y * h)) }
                if s.points.count == 1 { path.addLine(to: CGPoint(x: s.points[0].x * w + 0.1, y: s.points[0].y * h)) }
                s.color.setStroke(); path.stroke()
            }
            for item in items {
                let size = w * (item.emoji ? emojiSize : textSize)
                let shadow = NSShadow()
                shadow.shadowBlurRadius = w * 0.008
                shadow.shadowColor = item.color == .black ? UIColor.white : UIColor.black
                let text = NSAttributedString(string: item.text, attributes: [.font: font(size), .foregroundColor: item.color, .shadow: shadow])
                let b = text.size()
                ctx.cgContext.saveGState()
                text.draw(at: CGPoint(x: item.x * w - b.width / 2, y: item.y * h - b.height / 2))
                ctx.cgContext.restoreGState()
            }
        }
        return result.jpegData(compressionQuality: 0.92)
    }
}

@MainActor
final class PhotoEditModel: ObservableObject {
    struct Stroke: Identifiable { let id = UUID(); let color: UIColor; var points: [CGPoint] }
    struct Item: Identifiable { let id = UUID(); let text: String; let color: UIColor; let emoji: Bool; var x: CGFloat; var y: CGFloat }
    enum Mode { case none, filter, crop, draw, sticker }

    let source: UIImage
    @Published private(set) var rotation = 0 { didSet { rebuild() } }
    @Published private(set) var aspect: CGFloat? { didSet { rebuild() } }
    @Published private(set) var filter = 0 { didSet { refreshPreview() } }
    @Published var mode = Mode.none
    @Published var pen = UIColor.white
    @Published var strokes: [Stroke] = []
    @Published var items: [Item] = []
    @Published var current: [CGPoint] = []
    /// 做過的動作（復原用；Android 1.1.445 起濾鏡、裁切／旋轉也能復原）
    enum Step { case mark(UUID), filter(Int), crop(Int, CGFloat?) }
    @Published var history: [Step] = []
    @Published private(set) var base: UIImage
    @Published private(set) var preview: UIImage
    @Published private(set) var thumbs: [UIImage] = []

    init(_ image: UIImage) {
        source = image
        let start = PhotoEdit.transform(image, rotation: 0, aspect: nil)
        base = start
        preview = start
        makeThumbs()
    }

    private func rebuild() {
        base = PhotoEdit.transform(source, rotation: rotation, aspect: aspect)
        refreshPreview()
        makeThumbs()
    }

    private func refreshPreview() { preview = PhotoEdit.filtered(base, filter) }

    private func makeThumbs() {
        let side: CGFloat = 112
        let scale = side / min(base.size.width, base.size.height)
        let size = CGSize(width: base.size.width * scale, height: base.size.height * scale)
        let format = UIGraphicsImageRendererFormat(); format.scale = 1
        let small = UIGraphicsImageRenderer(size: size, format: format).image { _ in base.draw(in: CGRect(origin: .zero, size: size)) }
        thumbs = PhotoEdit.filters.indices.map { PhotoEdit.filtered(small, $0) }
    }

    func add(_ item: Item) { items.append(item); history.append(.mark(item.id)) }

    func setFilter(_ index: Int) {
        guard index != filter else { return }
        history.append(.filter(filter)); filter = index
    }

    func rotate() {
        history.append(.crop(rotation, aspect)); rotation = (rotation + 90) % 360
    }

    func setAspect(_ value: CGFloat?) {
        guard value != aspect else { return }
        history.append(.crop(rotation, aspect)); aspect = value
    }

    func endStroke() {
        guard !current.isEmpty else { return }
        let s = Stroke(color: pen, points: current)
        strokes.append(s); history.append(.mark(s.id))
        current = []
    }

    func undo() {
        guard let last = history.popLast() else { return }
        switch last {
        case .mark(let id):
            strokes.removeAll { $0.id == id }
            items.removeAll { $0.id == id }
        case .filter(let previous):
            filter = previous
        case .crop(let r, let a):
            if r != rotation { rotation = r }
            if a != aspect { aspect = a }
        }
    }
}

struct PhotoEditor: View {
    @StateObject private var model: PhotoEditModel
    let dismiss: () -> Void
    let send: (Data, String) -> Void
    @State private var caption = ""
    @State private var askText = false
    @State private var draftText = ""
    @State private var draftColor = UIColor.white
    @State private var sending = false
    @State private var dragStart: [UUID: CGPoint] = [:]
    @FocusState private var textFocused: Bool

    init(image: UIImage, dismiss: @escaping () -> Void, send: @escaping (Data, String) -> Void) {
        _model = StateObject(wrappedValue: PhotoEditModel(image))
        self.dismiss = dismiss
        self.send = send
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Button(action: dismiss) {
                    Image(systemName: "arrow.left").font(.system(size: 22, weight: .medium)).frame(width: 44, height: 44)
                }.accessibilityLabel("返回".tr)
                Spacer()
                if !model.history.isEmpty { Button("復原".tr) { model.undo() } }
                Button {
                    sending = true
                    let base = model.base, filter = model.filter, strokes = model.strokes, items = model.items
                    let text = caption.trimmingCharacters(in: .whitespacesAndNewlines)
                    Task {
                        let data = PhotoEdit.render(base: base, filter: filter, strokes: strokes, items: items)
                        sending = false
                        if let data { send(data, text) }
                    }
                } label: {
                    if sending { ProgressView().tint(.white) } else { Text("發送".tr).font(.system(size: 18, weight: .bold)) }
                }
                .disabled(sending).padding(.leading, 12)
            }
            .foregroundStyle(.white).padding(.horizontal, 8).padding(.vertical, 4)
            canvas
            options
            TextField("", text: $caption, prompt: Text("輸入簡短描述。".tr).foregroundColor(.white.opacity(0.6)))
                .foregroundStyle(.white).tint(.white).padding(.horizontal, 16).padding(.vertical, 12)
            HStack {
                tool("camera.filters", "濾鏡".tr, model.mode == .filter) { toggle(.filter) }
                tool("crop.rotate", "裁切".tr, model.mode == .crop) { toggle(.crop) }
                tool("textformat", "文字".tr, false) { model.mode = .none; draftText = ""; draftColor = .white; askText = true }
                tool("face.smiling", "貼圖".tr, model.mode == .sticker) { toggle(.sticker) }
                tool("pencil.tip", "畫筆".tr, model.mode == .draw) { toggle(.draw) }
            }
            .padding(.vertical, 8)
        }
        .background(Color.black.ignoresSafeArea())
        // 文字：用半高 sheet（原本疊在畫面上的對話框，點輸入框會穿透到後面的暗底而關掉）
        .sheet(isPresented: $askText) { textDialog.presentationDetents([.height(250)]) }
    }

    private func toggle(_ m: PhotoEditModel.Mode) { model.mode = model.mode == m ? .none : m }

    // MARK: 圖＋疊上去的東西

    private var canvas: some View {
        GeometryReader { geo in
            let img = model.preview
            let ratio = img.size.width / max(1, img.size.height)
            let fit = ratio > geo.size.width / max(1, geo.size.height)
                ? CGSize(width: geo.size.width, height: geo.size.width / ratio)
                : CGSize(width: geo.size.height * ratio, height: geo.size.height)
            ZStack(alignment: .topLeading) {
                Image(uiImage: img).resizable().frame(width: fit.width, height: fit.height)
                Canvas { ctx, size in
                    func draw(_ color: UIColor, _ pts: [CGPoint]) {
                        guard let first = pts.first else { return }
                        var path = Path()
                        path.move(to: CGPoint(x: first.x * size.width, y: first.y * size.height))
                        for p in pts.dropFirst() { path.addLine(to: CGPoint(x: p.x * size.width, y: p.y * size.height)) }
                        if pts.count == 1 { path.addLine(to: CGPoint(x: first.x * size.width + 0.1, y: first.y * size.height)) }
                        ctx.stroke(path, with: .color(Color(color)), style: StrokeStyle(lineWidth: size.width * PhotoEdit.penWidth, lineCap: .round, lineJoin: .round))
                    }
                    for s in model.strokes { draw(s.color, s.points) }
                    draw(model.pen, model.current)
                }
                .frame(width: fit.width, height: fit.height)
                .allowsHitTesting(model.mode == .draw)
                .gesture(DragGesture(minimumDistance: 0)
                    .onChanged { v in
                        model.current.append(CGPoint(x: v.location.x / fit.width, y: v.location.y / fit.height))
                    }
                    .onEnded { _ in model.endStroke() })
                ForEach(model.items) { item in
                    Text(item.text)
                        .font(Font(PhotoEdit.font(fit.width * (item.emoji ? PhotoEdit.emojiSize : PhotoEdit.textSize))))
                        .foregroundStyle(Color(item.color))
                        .shadow(color: item.color == .black ? .white : .black, radius: fit.width * 0.004)
                        .fixedSize()
                        .position(x: item.x * fit.width, y: item.y * fit.height)
                        .gesture(DragGesture()
                            .onChanged { v in
                                guard let i = model.items.firstIndex(where: { $0.id == item.id }) else { return }
                                let start = dragStart[item.id] ?? CGPoint(x: item.x, y: item.y)
                                dragStart[item.id] = start
                                model.items[i].x = min(1, max(0, start.x + v.translation.width / fit.width))
                                model.items[i].y = min(1, max(0, start.y + v.translation.height / fit.height))
                            }
                            .onEnded { _ in dragStart[item.id] = nil })
                        .allowsHitTesting(model.mode != .draw)
                }
            }
            .frame(width: fit.width, height: fit.height)
            .clipped()
            .position(x: geo.size.width / 2, y: geo.size.height / 2)
        }
    }

    // MARK: 各模式的選項

    @ViewBuilder private var options: some View {
        switch model.mode {
        case .filter:
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(PhotoEdit.filters.indices, id: \.self) { i in
                        Button { model.setFilter(i) } label: {
                            VStack(spacing: 3) {
                                Group {
                                    if model.thumbs.indices.contains(i) { Image(uiImage: model.thumbs[i]).resizable().scaledToFill() } else { Color.gray }
                                }
                                .frame(width: 56, height: 56).clipShape(RoundedRectangle(cornerRadius: 8))
                                .overlay(RoundedRectangle(cornerRadius: 8).stroke(PhotoEdit.highlight, lineWidth: i == model.filter ? 2 : 0))
                                Text(PhotoEdit.filters[i].tr).font(.labelSmall).foregroundStyle(.white)
                            }
                        }.buttonStyle(.plain)
                    }
                }.padding(.horizontal, 12)
            }.padding(.vertical, 8)
        case .crop:
            HStack {
                chip("↻90°", false) { model.rotate() }
                ForEach(PhotoEdit.aspects.indices, id: \.self) { i in
                    let (label, value) = PhotoEdit.aspects[i]
                    chip(label.tr, model.aspect == value) { model.setAspect(value) }
                }
            }.padding(.vertical, 8).padding(.horizontal, 8)
        case .draw:
            HStack {
                ForEach(PhotoEdit.colors.indices, id: \.self) { i in
                    let c = PhotoEdit.colors[i]
                    Circle().fill(Color(c)).frame(width: 30, height: 30)
                        .overlay(Circle().stroke(c == model.pen ? PhotoEdit.highlight : .gray, lineWidth: c == model.pen ? 3 : 1))
                        .frame(maxWidth: .infinity)
                        .onTapGesture { model.pen = c }
                }
            }.padding(.vertical, 10)
        case .sticker:
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 4) {
                    ForEach(PhotoEdit.emojis, id: \.self) { e in
                        Button { model.add(.init(text: e, color: .white, emoji: true, x: 0.5, y: 0.5)) } label: {
                            Text(e).font(.system(size: 30)).padding(6)
                        }.buttonStyle(.plain)
                    }
                }.padding(.horizontal, 12)
            }.padding(.vertical, 8)
        case .none:
            EmptyView()
        }
    }

    private func tool(_ icon: String, _ label: String, _ active: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 3) {
                Image(systemName: icon).font(.system(size: 22, weight: .semibold))
                Text(label).font(.labelSmall)
            }
            .foregroundStyle(active ? PhotoEdit.highlight : .white.opacity(0.85))
            .frame(maxWidth: .infinity)
        }.buttonStyle(.plain)
    }

    private func chip(_ label: String, _ selected: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label).font(.labelLarge).foregroundStyle(selected ? .black : .white).lineLimit(1).minimumScaleFactor(0.6)
                .padding(.horizontal, 10).padding(.vertical, 6)
                .background(Capsule().fill(selected ? PhotoEdit.highlight : Color.white.opacity(0.15)))
        }
        .buttonStyle(.plain).frame(maxWidth: .infinity)
    }

    // MARK: 文字對話框（文字＋7 色）

    private var textDialog: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("文字".tr).font(.titleMedium.bold()).foregroundStyle(Brand.text)
            TextField("", text: $draftText).textFieldStyle(.roundedBorder).focused($textFocused)
                .submitLabel(.done).onSubmit(addText)
            HStack {
                ForEach(PhotoEdit.colors.indices, id: \.self) { i in
                    let c = PhotoEdit.colors[i]
                    Button { draftColor = c } label: {
                        Circle().fill(Color(c)).frame(width: 26, height: 26)
                            .overlay(Circle().stroke(c == draftColor ? Brand.cyan : .gray, lineWidth: c == draftColor ? 3 : 1))
                    }
                    .buttonStyle(.plain).frame(maxWidth: .infinity)
                }
            }
            HStack {
                Spacer()
                Button("取消".tr) { askText = false }
                Button("完成".tr, action: addText).padding(.leading, 16)
            }.tint(Brand.cyan)
        }
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(Brand.surface.ignoresSafeArea())
        .onAppear { textFocused = true }
    }

    private func addText() {
        askText = false
        let t = draftText.trimmingCharacters(in: .whitespacesAndNewlines)
        if !t.isEmpty { model.add(.init(text: t, color: draftColor, emoji: false, x: 0.5, y: 0.5)) }
    }
}

#if DEBUG
/// 模擬器測照片編輯器用：`-photoEditorTest` 啟動就直接開編輯器（彩色漸層＋格線的測試圖）
struct PhotoEditorTest: View {
    @State private var open = true
    private static let image: UIImage = {
        let size = CGSize(width: 1200, height: 900)
        let format = UIGraphicsImageRendererFormat(); format.scale = 1
        return UIGraphicsImageRenderer(size: size, format: format).image { ctx in
            let colors = [UIColor.systemRed.cgColor, UIColor.systemYellow.cgColor, UIColor.systemBlue.cgColor] as CFArray
            let gradient = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: colors, locations: nil)!
            ctx.cgContext.drawLinearGradient(gradient, start: .zero, end: CGPoint(x: size.width, y: size.height), options: [])
            UIColor.white.setStroke()
            for x in stride(from: 0, through: size.width, by: 100) { UIBezierPath(rect: CGRect(x: x, y: 0, width: 1, height: size.height)).stroke() }
            for y in stride(from: 0, through: size.height, by: 100) { UIBezierPath(rect: CGRect(x: 0, y: y, width: size.width, height: 1)).stroke() }
        }
    }()

    var body: some View {
        // 跟聊天室一樣用 fullScreenCover 開
        Color.clear.fullScreenCover(isPresented: $open) {
            PhotoEditor(image: Self.image, dismiss: { open = false }) { data, text in
                DirectLog.log("photo editor test: sent \(data.count) bytes, caption \(text.count) chars")
                open = false
            }
        }
    }
}
#endif
