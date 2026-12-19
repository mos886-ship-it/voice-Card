import PhotosUI
import SwiftUI

/// 拍（補齊 8 頁 data-screen="photo"，照 Android `V2Photo.kt`）：拍照或從相簿選（最多 3 張）→「存進飲食並打卡」建一筆飲食記錄
/// 交給大D 辨識（跟舊的拍照記錄同一條：FoodPhotos.createPhotoOnly），辨識完在「辨識結果」卡顯示真的估算。
/// 原稿取景框裡的框選標籤是示意，不畫。待補（灰）：切換鏡頭、份量、改餐別、貼佈告欄、公開熱量、只打卡、拍藥袋等。
struct V2PhotoPage: View {
    let back: () -> Void
    let open: (String) -> Void
    @ObservedObject private var store = MeetingStore.shared
    @State private var staged: [Data] = []
    @State private var busy = false
    @State private var camera = false
    @State private var picks: [PhotosPickerItem] = []
    @State private var savedId: String?
    @State private var note: String?

    private let goldInk = v2Tint(0xFF6B4E08), goldLine = v2Tint(0xFFDEC98F)

    var body: some View {
        let room = staged.count < FoodPhotos.max && !busy
        let saved = savedId.flatMap { id in store.meetings.first { $0.id == id } }
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                DailyTitle(back: "‹ " + "返回".tr, icon: "photo", title: "拍照打卡".tr, tag: "拍美食・拍打卡".tr, tagBg: Daily.goldSoft, tagFg: v2Tint(0xFF7A5A06), onBack: back)
                viewfinder
                HStack(spacing: 25) {
                    PhotosPicker(selection: $picks, maxSelectionCount: max(FoodPhotos.max - staged.count, 1), matching: .images) {
                        side("🖼 " + "相簿".tr, dim: !room)
                    }
                    .disabled(!room).accessibilityIdentifier("ph:album")
                    Button { if room { camera = true } } label: {
                        Circle().fill(Daily.card).overlay(Circle().stroke(goldLine, lineWidth: 2.67))
                            .overlay(Circle().stroke(v2Tint(0xFFE4D3A3), lineWidth: 2).padding(5)).frame(width: 72, height: 72)
                            .opacity(room ? 1 : 0.45)
                    }
                    .buttonStyle(.plain).accessibilityLabel("拍照".tr).accessibilityIdentifier("ph:shutter")
                    Button { note = "切換鏡頭待補：請在相機畫面裡切換。".tr } label: { side("🔄 " + "鏡頭".tr, dim: true) }
                        .buttonStyle(.plain).accessibilityIdentifier("ph:lens")
                }
                .frame(maxWidth: .infinity).padding(.top, 16)
                V2Label(busy ? "處理照片中…".tr : staged.isEmpty ? "對準食物拍照，存進飲食後大D 辨識熱量與營養".tr
                        : "已選 {0} 張（最多 {1} 張），可以再拍或存進飲食".trf(staged.count, FoodPhotos.max),
                        14.72, Daily.green, 900, 23.55, align: .center, literal: true)
                    .frame(maxWidth: .infinity).padding(.top, 12).accessibilityIdentifier("ph:status")
                result(saved).padding(.top, 14)
                DCard {
                    DH4(text: "不只拍食物".tr)
                    DP(text: "拍藥袋整理用藥提醒、拍記分卡帶入球場 par 與碼數、拍活動照片貼佈告欄：待補，目前只辨識食物。".tr)
                }
                .padding(.top, 12)
                V2Label("照片會縮小、去掉位置資訊後交給大D 辨識；照片和拍攝地點留在這支手機的記錄裡。".tr, 14.08, Daily.muted, 400, 23.23, literal: true)
                    .padding(.top, 12)
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("photoBody")
        .onAppear { GeoLocator.shared.startPhotoFix() }
        .onDisappear { if savedId == nil { GeoLocator.shared.cancelPhotoFix() } }
        .onChange(of: picks) { items in
            guard !items.isEmpty else { return }
            busy = true
            Task {
                for item in items where staged.count < FoodPhotos.max {
                    if let d = try? await item.loadTransferable(type: Data.self), let img = UIImage(data: d), let jpg = FoodPhotos.shrink(img) { staged.append(jpg) }
                }
                picks = []; savedId = nil; note = nil; busy = false
            }
        }
        .fullScreenCover(isPresented: $camera) {
            CameraPicker { img in
                if let img, let jpg = FoodPhotos.shrink(img), staged.count < FoodPhotos.max { staged.append(jpg); savedId = nil; note = nil }
                camera = false
            }
            .ignoresSafeArea()
        }
    }

    /// 原稿 .viewfinder：230 高、圓角 18、金色漸層、四角白框；有照片就顯示照片（可刪），沒有就放「拍」的鳥。
    private var viewfinder: some View {
        ZStack {
            LinearGradient(colors: [v2Tint(0xFFF3E3BC), v2Tint(0xFFE8C98F), v2Tint(0xFFD9A85C)], startPoint: .topLeading, endPoint: .bottomTrailing)
            if let first = staged.first, let img = UIImage(data: first) {
                Image(uiImage: img).resizable().scaledToFill().frame(maxWidth: .infinity, maxHeight: .infinity).clipped()
                HStack(spacing: 6) {
                    ForEach(staged.indices, id: \.self) { i in
                        Button { staged.remove(at: i) } label: {
                            V2Label("第 {0} 張 ✕".trf(i + 1), 12.8, Daily.navy, 900, 21.12, literal: true)
                                .padding(.horizontal, 11).padding(.vertical, 3)
                                .background(Capsule().fill(v2Tint(0xF0FFFCF3))).overlay(Capsule().stroke(goldLine, lineWidth: Daily.hair))
                        }
                        .buttonStyle(.plain).accessibilityIdentifier("ph:photo:\(i)")
                    }
                }
                .frame(maxHeight: .infinity, alignment: .bottom).padding(.bottom, 12)
            } else {
                Bird("photo", 96).opacity(busy ? 0.5 : 1)
            }
            Corners().stroke(v2Tint(0xE6FFFCF3), lineWidth: 2.67).padding(13).allowsHitTesting(false)
        }
        .frame(maxWidth: .infinity).frame(height: 230)
        .clipShape(RoundedRectangle(cornerRadius: 18)).overlay(RoundedRectangle(cornerRadius: 18).stroke(goldLine, lineWidth: Daily.hair))
        .accessibilityIdentifier("ph:viewfinder")
    }

    private struct Corners: Shape {
        func path(in r: CGRect) -> Path {
            let s: CGFloat = 30
            var p = Path()
            for (o, dx, dy) in [(CGPoint(x: r.minX, y: r.minY), 1.0, 1.0), (CGPoint(x: r.maxX, y: r.minY), -1.0, 1.0),
                                (CGPoint(x: r.minX, y: r.maxY), 1.0, -1.0), (CGPoint(x: r.maxX, y: r.maxY), -1.0, -1.0)] {
                p.move(to: CGPoint(x: o.x + dx * s, y: o.y)); p.addLine(to: o); p.addLine(to: CGPoint(x: o.x, y: o.y + dy * s))
            }
            return p
        }
    }

    private func side(_ label: String, dim: Bool) -> some View {
        V2Label(label, 14.08, Daily.navy2, 900, 20, literal: true)
            .padding(.horizontal, 15).padding(.vertical, 9).frame(minHeight: 44)
            .background(Capsule().fill(Daily.card)).overlay(Capsule().stroke(Daily.line2, lineWidth: Daily.hair)).opacity(dim ? 0.45 : 1)
    }

    private func result(_ saved: Meeting?) -> some View {
        DCard {
            HStack {
                let dish = saved.map { FoodRepeat.dish($0.title) }.flatMap { $0.isEmpty ? nil : $0 }
                V2Label(dish.map { "辨識結果 · {0}".trf($0) } ?? "辨識結果".tr, 16, Daily.navy, 700, 26.4, literal: true)
                Spacer()
                V2Label("AI 估算".tr, 12, v2Tint(0xFF7A5A06), 900, 19.8, literal: true).padding(.horizontal, 9).padding(.vertical, 2).background(Capsule().fill(Daily.goldSoft))
            }
            if let saved {
                if saved.status == .failed {
                    DP(text: "辨識失敗：{0}".trf(saved.error ?? "--")).padding(.top, 4).accessibilityIdentifier("ph:resultNote")
                } else if let n = saved.nutrition {
                    HStack(alignment: .top) {
                        VStack(alignment: .leading, spacing: 0) {
                            V2Label(FoodRepeat.dish(saved.title).isEmpty ? "這一餐".tr : FoodRepeat.dish(saved.title), 16, Daily.navy, 700, 22.4, literal: true)
                            V2Label("蛋白質 {0} g · 碳水 {1} g · 脂肪 {2} g".trf(n.protein, n.carbs, n.fat), 13.6, Daily.muted, 400, 19.72, literal: true)
                        }
                        Spacer()
                        V2Label("約 {0} 大卡".trf(n.kcal), 16, Daily.navy, 700, 22.4, literal: true)
                    }
                    .padding(.top, 4).padding(.horizontal, 2).padding(.vertical, 11).accessibilityIdentifier("ph:item")
                    DRule(show: true)
                    HStack {
                        V2Label("這一餐".tr, 14.88, Daily.muted, 400, 24.55, literal: true)
                        Spacer()
                        V2Label("約 {0} 大卡（估算）".trf(n.kcal), 14.88, Daily.navy, 700, 24.55, literal: true).accessibilityIdentifier("ph:kcal")
                    }
                    .padding(.horizontal, 2).padding(.vertical, 9)
                    DRule(show: true)
                } else {
                    DP(text: "辨識中…完成後這裡會更新，也會出現在飲食記錄。".tr).padding(.top, 4).accessibilityIdentifier("ph:resultNote")
                }
            } else {
                DP(text: staged.isEmpty ? "拍好照片按「存進飲食並打卡」，大D 辨識完會在這裡列出估算熱量與營養。".tr
                   : "按「存進飲食並打卡」，大D 開始辨識這 {0} 張照片。".trf(staged.count)).padding(.top, 4).accessibilityIdentifier("ph:resultNote")
            }
            ChipFlow(spacing: 8) {
                ForEach(["小份", "正常份量", "大份"], id: \.self) { p in
                    DPill(label: p.tr, on: p == "正常份量", pending: true, minWidth: 60) { note = "改份量待補：存好後在飲食記錄裡改。".tr }
                }
            }
            .padding(.top, 10)
            let meal = saved?.nutrition.map { $0.meal.trimmingCharacters(in: .whitespaces) }.flatMap { $0.isEmpty ? nil : $0 } ?? FoodRepeat.mealNow()
            ChipFlow(spacing: 8) {
                ForEach(["早餐", "午餐", "晚餐", "點心"], id: \.self) { m in
                    DPill(label: m.tr, on: m == meal, pending: true, minWidth: 60) { note = "改餐別待補：大D 依拍照時間判斷。".tr }
                }
            }
            .padding(.top, 10).padding(.bottom, 6)
            DSwitchRow(title: "貼上家庭群佈告欄".tr, sub: "分享好吃，熱量預設不公開".tr, on: false, pending: true) { note = "貼佈告欄待補。".tr }
            DRule(show: true)
            DSwitchRow(title: "公開熱量營養".tr, sub: "勾選才公開，預設只留給自己".tr, on: false, pending: true) { note = "公開熱量待補：目前只留給自己。".tr }
            DRule(show: true)
            DCta(label: "存進飲食並打卡".tr, bg: Daily.goldSoft, line: goldLine, ink: goldInk) {
                guard !staged.isEmpty, !busy else { note = "先拍照或從相簿選照片。".tr; return }
                savedId = FoodPhotos.createPhotoOnly(staged)
                staged = []
                note = "已存進飲食記錄，大D 辨識中。".tr
            }
            .opacity(!staged.isEmpty && !busy ? 1 : 0.45).accessibilityIdentifier("ph:save")
            DCta(label: "只打卡，不記熱量".tr, bg: Daily.card, line: Daily.line2) { note = "只打卡待補。".tr }.opacity(0.45).accessibilityIdentifier("ph:checkin")
            DStatus(text: note).accessibilityIdentifier("ph:note")
            if saved != nil {
                Button { open("food") } label: { V2Label("回飲食頁 ›".tr, 14.4, Daily.azure, 900, 23.76, literal: true) }
                    .buttonStyle(.plain).padding(.top, 8).accessibilityIdentifier("ph:food")
                Button { open("foodlog") } label: { V2Label("到飲食記錄看 ›".tr, 14.4, Daily.azure, 900, 23.76, literal: true) }
                    .buttonStyle(.plain).padding(.top, 8).accessibilityIdentifier("ph:log")
            }
        }
        .accessibilityIdentifier("ph:result")
    }
}
