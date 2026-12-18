import SwiftUI
import Compression
import UniformTypeIdentifiers
import TalkCore

/// 匯入主題（照 Android `V2Look.importAny`／`exportPackage`）：zip 套件（theme.json＋背景圖＋icons/）或單一主題檔（JSON）。
/// 檔名、大小、要留哪些檔的規則在 talkcore `ThemePackage`；這裡只解壓與存檔。
enum V2ThemeImport {
    struct Failure: Error { let message: String }

    /// 套件檔放在 Application Support/v2-themes/<代號>/。
    static var root: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("v2-themes", isDirectory: true)
    }
    static func dir(_ id: String) -> URL { root.appendingPathComponent(id, isDirectory: true) }

    /// Kotlin 例外的訊息（給使用者看，照 Android 翻譯）。
    static func message(_ error: Error) -> String {
        if let f = error as? Failure { return f.message }
        return ((error as NSError).userInfo["KotlinException"] as? KotlinThrowable)?.message ?? "套件壞了"
    }

    /// 匯入檔案內容；回傳主題（已存好）。
    @MainActor
    static func importAny(_ data: Data) throws -> ThemeSpec {
        guard data.count >= 4, data[data.startIndex] == 0x50, data[data.startIndex + 1] == 0x4B else {
            return try V2Look.shared.add(V2AppleKt.themeParseChecked(text: String(decoding: data, as: UTF8.self)))
        }
        let files = try ThemeZipFile.read(data)
        guard let manifest = files[ThemePackage.shared.MANIFEST] else { throw Failure(message: "套件裡沒有 theme.json") }
        let spec = try V2AppleKt.themeParseChecked(text: String(decoding: manifest, as: UTF8.self))
        let keep = try V2AppleKt.themePlanChecked(spec: spec, entries: files.mapValues { KotlinLong(value: Int64($0.count)) })
        let fm = FileManager.default
        let temp = root.appendingPathComponent(".import-" + spec.id, isDirectory: true)
        try? fm.removeItem(at: temp)
        for name in keep {
            let url = temp.appendingPathComponent(name)
            try fm.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try files[name]!.write(to: url)
        }
        try fm.createDirectory(at: temp, withIntermediateDirectories: true)
        try? fm.removeItem(at: dir(spec.id))
        do { try fm.moveItem(at: temp, to: dir(spec.id)) } catch { throw Failure(message: "無法儲存主題套件") }
        return try V2Look.shared.add(spec)
    }

    /// 目前主題寫成主題檔（範本：改代號、名稱、顏色後再匯入）。
    @MainActor static func exportText() -> String { ThemeFiles.shared.encode(spec: spec(icons: [:], background: nil)) }

    /// 目前主題寫成套件：theme.json＋全部圖示（內建藍鵲圖轉成 PNG，或套件裡的圖）＋背景圖。
    @MainActor
    static func exportPackage() -> Data {
        let k = V2Look.t
        var entries: [(String, Data)] = []
        var icons: [String: String] = [:]
        for name in ThemeFiles.shared.iconKeys {
            if let file = k.iconFiles[name], let data = try? Data(contentsOf: file) {
                let path = "icons/" + name + "." + file.pathExtension
                entries.append((path, data)); icons[name] = path
            } else if let image = UIImage(named: "V2/v2_" + name) {
                let size = CGSize(width: 256, height: 256)
                let png = UIGraphicsImageRenderer(size: size).pngData { _ in image.draw(in: CGRect(origin: .zero, size: size)) }
                entries.append(("icons/" + name + ".png", png)); icons[name] = "icons/" + name + ".png"
            }
        }
        var background: String?
        if let f = k.backgroundFile, let data = try? Data(contentsOf: f) {
            background = "background." + f.pathExtension
            entries.append((background!, data))
        }
        entries.append((ThemePackage.shared.MANIFEST, Data(ThemeFiles.shared.encode(spec: spec(icons: icons, background: background)).utf8)))
        return ThemeZipFile.write(entries)
    }

    @MainActor
    private static func spec(icons: [String: String], background: String?) -> ThemeSpec {
        let k = V2Look.t
        func h(_ c: Color) -> String { ThemeFiles.shared.hex(argb: Int64(c.v2Argb)) }
        let colors: [String: String] = [
            "ground": h(k.ground), "inset": h(k.inset), "navy": h(k.navy), "second": h(k.second), "muted": h(k.muted),
            "gold": h(k.gold), "cream": h(k.cream), "blue": h(k.blue), "red": h(k.red), "green": h(k.green), "line": h(k.line),
            "darkLine": h(k.darkLine), "goldFrame": h(k.goldFrame), "blueFrame": h(k.blueFrame), "redFrame": h(k.redFrame),
            "greenFrame": h(k.greenFrame), "card": h(k.card), "sel": h(k.sel), "onSel": h(k.onSel), "check": h(k.check ?? k.sel),
            "onCheck": h(k.onCheck ?? k.onSel), "action": h(k.action), "onAction": h(k.onAction), "shellInk": h(k.shellInk),
            "shellAccent": h(k.shellAccent), "shellSoft": h(k.shellSoft), "shellBg": h(k.shellBg), "shellNote": h(k.shellNote),
            "tagGold": h(k.tagGold), "tagGoldText": h(k.tagGoldText), "tagBlue": h(k.tagBlue)]
        let look = V2Look.shared
        let base = look.custom.first { $0.id == look.key }?.base ?? look.key
        let art = v2Arts.first { $0.value == k.art }?.key ?? "none"
        let scene = k.scene.map { SceneSpec(darkL: Float($0.darkL), lightL: Float($0.lightL), invert: $0.invert, satKeep: Float($0.satKeep),
                                            tintHue: Float($0.tintHue), tintSat: Float($0.tintSat), tintMix: Float($0.tintMix)) }
        return V2AppleKt.themeExportSpec(name: "我的主題".tr, base: base, colors: colors, dark: k.dark, serif: k.serif,
                                         radiusScale: Float(k.radiusScale), radiusMax: k.radiusMax.map { KotlinFloat(value: Float($0)) },
                                         pillRadius: Float(k.pillRadius ?? -1), art: art, scene: scene, icons: icons, background: background)
    }
}

/// 主題檔的背景畫名稱 → iOS InkBG 檔名。
let v2Arts: [String: String] = [
    "taiwan_island": "taiwan_bg_island", "taiwan_wafer": "taiwan_bg_wafer", "taiwan_city": "taiwan_bg_city",
    "ukiyoe_geisha": "ukiyoe_bg_geisha", "ukiyoe_crane": "ukiyoe_bg_crane", "ukiyoe_castle": "ukiyoe_bg_castle",
    "ink_boat": "ink_bg_boat", "ink_lotus": "ink_bg_lotus", "ink_shrimp": "ink_bg_shrimp"]

extension Color {
    /// 0xAARRGGBB（sRGB）。
    var v2Argb: UInt32 {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        UIColor(self).getRed(&r, green: &g, blue: &b, alpha: &a)
        func by(_ v: CGFloat) -> UInt32 { UInt32(max(0, min(255, (v * 255).rounded()))) }
        return by(a) << 24 | by(r) << 16 | by(g) << 8 | by(b)
    }
}

extension ThemeSpec {
    /// 匯入的主題＝底稿主題＋覆寫（照 Android `ThemeSpec.tokens()`）。
    var tokens: V2Tokens {
        var t = (V2Theme(rawValue: base) ?? .paper).tokens
        let map = (colors as? [String: String]) ?? [:]
        func c(_ key: String) -> Color? { map[key].map { Color(argb: UInt32(truncatingIfNeeded: ThemeFiles.shared.argb(value: $0))) } }
        let paths: [WritableKeyPath<V2Tokens, Color>] = [\.ground, \.inset, \.navy, \.second, \.muted, \.gold, \.cream, \.blue, \.red, \.green,
            \.line, \.darkLine, \.goldFrame, \.blueFrame, \.redFrame, \.greenFrame, \.card, \.sel, \.onSel, \.action, \.onAction,
            \.shellInk, \.shellAccent, \.shellSoft, \.shellBg, \.shellNote, \.tagGold, \.tagGoldText, \.tagBlue]
        let keys = ["ground", "inset", "navy", "second", "muted", "gold", "cream", "blue", "red", "green", "line", "darkLine",
                    "goldFrame", "blueFrame", "redFrame", "greenFrame", "card", "sel", "onSel", "action", "onAction",
                    "shellInk", "shellAccent", "shellSoft", "shellBg", "shellNote", "tagGold", "tagGoldText", "tagBlue"]
        for (p, k) in zip(paths, keys) { if let v = c(k) { t[keyPath: p] = v } }
        if let v = c("check") { t.check = v }
        if let v = c("onCheck") { t.onCheck = v }
        if let v = dark?.boolValue { t.dark = v }
        if let v = serif?.boolValue { t.serif = v }
        if let v = radiusScale?.floatValue { t.radiusScale = CGFloat(v) }
        if let v = radiusMax?.floatValue { t.radiusMax = CGFloat(v) }
        if let v = pillRadius?.floatValue { t.pillRadius = v < 0 ? nil : CGFloat(v) }
        if let a = art { t.art = a == "none" ? nil : v2Arts[a] }
        if let s = scene {
            t.scene = V2Scene(darkL: Double(s.darkL), lightL: Double(s.lightL), invert: s.invert, satKeep: Double(s.satKeep),
                              tintHue: Double(s.tintHue), tintSat: Double(s.tintSat), tintMix: Double(s.tintMix))
        }
        let d = V2ThemeImport.dir(id), fm = FileManager.default
        // SVG 圖示 iOS 畫不出來，用內建藍鵲圖；PNG／WebP 用套件的
        t.iconFiles = ((icons as? [String: String]) ?? [:]).compactMapValues { name in
            let u = d.appendingPathComponent(name)
            return u.pathExtension.lowercased() != "svg" && fm.fileExists(atPath: u.path) ? u : nil
        }
        t.backgroundFile = background.map { d.appendingPathComponent($0) }.flatMap { fm.fileExists(atPath: $0.path) ? $0 : nil }
        return t
    }
}

/// 最小的 zip：讀（stored／deflate，先看中央目錄的大小再解，防壓縮炸彈）、寫（stored）。
enum ThemeZipFile {
    static func read(_ data: Data) throws -> [String: Data] {
        let bytes = [UInt8](data)
        func u16(_ i: Int) -> Int { i + 2 <= bytes.count ? Int(bytes[i]) | Int(bytes[i + 1]) << 8 : 0 }
        func u32(_ i: Int) -> Int { u16(i) | u16(i + 2) << 16 }
        let bad = V2ThemeImport.Failure(message: "套件壞了")
        guard bytes.count >= 22, let end = stride(from: bytes.count - 22, through: max(0, bytes.count - 22 - 65535), by: -1)
            .first(where: { u32($0) == 0x06054b50 }) else { throw bad }
        let count = u16(end + 10)
        guard count <= ThemePackage.shared.MAX_FILES else { throw V2ThemeImport.Failure(message: "套件檔案太多") }
        var at = u32(end + 16), files: [String: Data] = [:], total = 0
        for _ in 0..<count {
            guard u32(at) == 0x02014b50 else { throw bad }
            let method = u16(at + 10), packed = u32(at + 20), size = u32(at + 24)
            let nameLen = u16(at + 28), extra = u16(at + 30), comment = u16(at + 32), local = u32(at + 42)
            guard at + 46 + nameLen <= bytes.count else { throw bad }
            let name = String(decoding: bytes[(at + 46)..<(at + 46 + nameLen)], as: UTF8.self)
            at += 46 + nameLen + extra + comment
            if name.hasSuffix("/") { continue }
            guard size <= ThemePackage.shared.MAX_FILE else { throw V2ThemeImport.Failure(message: "套件裡的檔案太大：" + name) }
            total += size
            guard total <= ThemePackage.shared.MAX_TOTAL else { throw V2ThemeImport.Failure(message: "套件太大") }
            guard u32(local) == 0x04034b50 else { throw bad }
            let start = local + 30 + u16(local + 26) + u16(local + 28)
            guard start + packed <= bytes.count else { throw bad }
            let raw = Array(bytes[start..<(start + packed)])
            switch method {
            case 0: guard packed == size else { throw bad }; files[name] = Data(raw)
            case 8:
                var out = [UInt8](repeating: 0, count: max(size, 1))
                let n = compression_decode_buffer(&out, out.count, raw, raw.count, nil, COMPRESSION_ZLIB)
                guard n == size else { throw bad }
                files[name] = Data(out.prefix(n))
            default: throw bad
            }
        }
        return files
    }

    static func write(_ entries: [(String, Data)]) -> Data {
        var out = Data(), central = Data()
        func le16(_ v: Int) -> [UInt8] { [UInt8(v & 0xFF), UInt8(v >> 8 & 0xFF)] }
        func le32(_ v: UInt32) -> [UInt8] { [UInt8(v & 0xFF), UInt8(v >> 8 & 0xFF), UInt8(v >> 16 & 0xFF), UInt8(v >> 24 & 0xFF)] }
        for (name, data) in entries {
            let n = Array(name.utf8), crc = crc32(data), size = UInt32(data.count), offset = UInt32(out.count)
            out.append(contentsOf: le32(0x04034b50) + le16(20) + le16(0) + le16(0) + le16(0) + le16(0x21) + le32(crc) + le32(size) + le32(size)
                       + le16(n.count) + le16(0) + n)
            out.append(data)
            central.append(contentsOf: le32(0x02014b50) + le16(20) + le16(20) + le16(0) + le16(0) + le16(0) + le16(0x21) + le32(crc)
                           + le32(size) + le32(size) + le16(n.count) + le16(0) + le16(0) + le16(0) + le16(0) + le32(0) + le32(offset) + n)
        }
        let start = UInt32(out.count)
        out.append(central)
        out.append(contentsOf: le32(0x06054b50) + le16(0) + le16(0) + le16(entries.count) + le16(entries.count)
                   + le32(UInt32(central.count)) + le32(start) + le16(0))
        return out
    }

    private static let table: [UInt32] = (0..<256).map { i in
        (0..<8).reduce(UInt32(i)) { c, _ in c & 1 == 1 ? 0xEDB88320 ^ (c >> 1) : c >> 1 }
    }
    static func crc32(_ data: Data) -> UInt32 {
        ~data.reduce(~UInt32(0)) { c, b in table[Int((c ^ UInt32(b)) & 0xFF)] ^ (c >> 8) }
    }
}

/// 匯出套件用的檔案（ShareLink／存到檔案）。
struct ThemeZip: Transferable {
    let name: String
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .zip) { item in
            let url = FileManager.default.temporaryDirectory.appendingPathComponent(item.name)
            try await MainActor.run { try V2ThemeImport.exportPackage().write(to: url) }
            return SentTransferredFile(url)
        }
    }
}
