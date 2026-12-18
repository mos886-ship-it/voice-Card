import SwiftUI
import TalkCore

/// 「我的 → 外觀主題」（照 Android `V2ThemePage`）：內建主題、匯入的主題（檔案或貼上 JSON）、匯出目前主題套件、複製目前主題當範本。
struct V2ThemePage: View {
    @ObservedObject private var look = V2Look.shared
    @State private var message = ""
    @State private var pasted = ""
    @State private var picking = false

    var body: some View {
        Panel {
            Head("內建主題")
            ForEach(V2Theme.allCases) { th in
                ThemeRow(key: th.rawValue, name: th.label.tr, note: th.note.tr, k: th.tokens, on: look.key == th.rawValue) { look.choose(th.rawValue) }
            }
        }
        Panel {
            Head("匯入的主題")
            if look.custom.isEmpty { Note("還沒有匯入的主題") }
            ForEach(look.custom, id: \.id) { spec in
                ThemeRow(key: spec.id, name: spec.name, note: "以「{0}」為底".tr.replacingOccurrences(of: "{0}", with: (V2Theme(rawValue: spec.base) ?? .paper).label.tr),
                         k: spec.tokens, on: look.key == spec.id) { look.choose(spec.id) }
                Act("移除「{0}」".tr.replacingOccurrences(of: "{0}", with: spec.name)) { look.remove(spec.id) }
            }
            Act("匯入主題套件", primary: true) { picking = true }
            Note("套件是 zip：theme.json，可附背景圖與 icons/ 圖示；也可以只匯入 theme.json")
            V2Input(label: "貼上主題 JSON", value: $pasted)
            if !pasted.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Act("匯入貼上的主題") { if load(Data(pasted.utf8)) { pasted = "" } }
            }
            ShareLink(item: ThemeZip(name: look.name + ".dylantheme.zip"), preview: SharePreview(look.name + ".dylantheme.zip")) {
                V2Label("匯出目前主題套件", 15, Paper.navy, 700, 21).frame(maxWidth: .infinity).padding(.vertical, 13)
                    .background(Paper.round(14).fill(Paper.card)).overlay(Paper.round(14).stroke(Paper.darkLine, lineWidth: 1))
            }
            .buttonStyle(.plain).accessibilityIdentifier("themeExport")
            Act("複製目前主題當範本") {
                UIPasteboard.general.string = V2ThemeImport.exportText()
                message = "已複製，改代號、名稱與顏色後再匯入".tr
            }
            if !message.isEmpty { Note(message, literal: true) }
        }
        #if DEBUG
        // 測試：-v2themeFile <路徑> 匯入那個檔；-v2themeRoundtrip YES 匯出目前主題套件再匯入
        .onAppear {
            let u = UserDefaults.standard
            if let path = u.string(forKey: "v2themeFile"), let data = FileManager.default.contents(atPath: path) { _ = load(data) }
            if u.bool(forKey: "v2themeRoundtrip") { _ = load(V2ThemeImport.exportPackage()) }
        }
        #endif
        .fileImporter(isPresented: $picking, allowedContentTypes: [.zip, .json, .plainText, .data]) { result in
            guard case .success(let url) = result else { return }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            // 套件最多 8 MB，太大的檔不讀
            let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
            guard size <= 9 * 1024 * 1024, let data = try? Data(contentsOf: url) else { message = "無法匯入：".tr + "套件太大".tr; return }
            _ = load(data)
        }
    }

    private func load(_ data: Data) -> Bool {
        do {
            let spec = try V2ThemeImport.importAny(data)
            message = "已匯入「{0}」".tr.replacingOccurrences(of: "{0}", with: spec.name)
            return true
        } catch {
            message = "無法匯入：".tr + V2ThemeImport.message(error).tr
            return false
        }
    }
}

/// 一列主題：用那個主題自己的顏色、圓角、選擇鈕、功能鈕畫預覽。
private struct ThemeRow: View {
    let key, name, note: String
    let k: V2Tokens
    let on: Bool
    let choose: () -> Void
    var body: some View {
        let pill = AnyShape(k.pillRadius.map { RoundedRectangle(cornerRadius: $0, style: .continuous) } ?? RoundedRectangle(cornerRadius: 999, style: .continuous))
        let r = k.radiusMax.map { min(16 * k.radiusScale, $0) } ?? 16 * k.radiusScale
        let card = RoundedRectangle(cornerRadius: r, style: .continuous)
        let design: Font.Design = k.serif ? .serif : .default
        Button(action: choose) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 6) {
                    Text((on ? "✓ " : "") + name).font(.system(size: 16, weight: .black, design: design)).foregroundStyle(k.navy)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Text("選中".tr).font(.system(size: 12, weight: .heavy, design: design)).foregroundStyle(k.onSel)
                        .padding(.horizontal, 12).padding(.vertical, 4).background(pill.fill(k.sel))
                    Text("選項".tr).font(.system(size: 12, weight: .bold, design: design)).foregroundStyle(k.second)
                        .padding(.horizontal, 12).padding(.vertical, 4).background(pill.fill(k.card)).overlay(pill.stroke(k.darkLine, lineWidth: 1))
                }
                Text(note).font(.system(size: 12.5, weight: .medium, design: design)).foregroundStyle(k.muted)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Text("功能按鈕".tr).font(.system(size: 13, weight: .black, design: design)).foregroundStyle(k.onAction)
                    .frame(maxWidth: .infinity).padding(8).background(card.fill(k.action))
            }
            .padding(12)
            .background(card.fill(k.ground))
            .overlay(card.stroke(on ? k.sel : k.darkLine, lineWidth: on ? 3 : 1))
            .contentShape(card)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("theme_" + key)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}
