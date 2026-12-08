import SwiftUI

/// 定格圈選／一起看照片的畫面（跟 Android VideoBoardUi 一樣）：上 縮小｜頁數｜結束分享；中間照片（縮放或圈選）；
/// 分享者有上一張／下一張；字幕；下 圈選／縮放、清除標記、離開視訊。
struct VideoBoardScreen: View {
    @ObservedObject var direct: ChatDirect
    @ObservedObject var board: VideoBoard
    let minimize: () -> Void
    @State private var drawing = false
    @State private var scale: CGFloat = 1
    @State private var baseScale: CGFloat = 1
    @State private var offset = CGSize.zero
    @State private var baseOffset = CGSize.zero
    @State private var last: CGPoint?

    var body: some View {
        if let view = board.view {
            VStack(spacing: 0) {
                HStack {
                    VideoPill(title: "縮小".tr, compact: true, action: minimize)
                    Spacer()
                    Text("\(view.page.index + 1) / \(view.page.total)").foregroundStyle(.white)
                    Spacer()
                    VideoPill(title: "結束分享".tr, compact: true) { board.end() }
                }
                .padding(.horizontal, 8).padding(.vertical, 4)
                GeometryReader { geo in
                    if let image = view.image {
                        let ratio = image.size.width / max(1, image.size.height)
                        let w = min(geo.size.width, geo.size.height * ratio), h = w / ratio
                        ZStack(alignment: .topLeading) {
                            Image(uiImage: image).resizable().frame(width: w, height: h)
                            Canvas { ctx, size in
                                let width = size.width * 0.012
                                for m in view.marks {
                                    let a = CGPoint(x: m.start.x * size.width, y: m.start.y * size.height)
                                    let b = CGPoint(x: m.end.x * size.width, y: m.end.y * size.height)
                                    if a == b {
                                        ctx.fill(Path(ellipseIn: CGRect(x: a.x - width / 2, y: a.y - width / 2, width: width, height: width)), with: .color(.red))
                                    } else {
                                        var p = Path(); p.move(to: a); p.addLine(to: b)
                                        ctx.stroke(p, with: .color(.red), style: StrokeStyle(lineWidth: width, lineCap: .round))
                                    }
                                }
                            }
                            .frame(width: w, height: h)
                        }
                        .frame(width: w, height: h)
                        .contentShape(Rectangle())
                        .gesture(drawing ? drawGesture(w, h) : nil)
                        .scaleEffect(scale)
                        .offset(offset)
                        .gesture(drawing ? nil : zoomGesture)
                        .position(x: geo.size.width / 2, y: geo.size.height / 2)
                        .onChange(of: view.page.page) { _ in scale = 1; baseScale = 1; offset = .zero; baseOffset = .zero }
                    } else {
                        Text("正在接收照片".tr).foregroundStyle(.white).frame(maxWidth: .infinity, maxHeight: .infinity)
                    }
                }
                .clipped()
                if view.owner == nil, view.page.total > 1 {
                    HStack {
                        Button("上一張".tr) { board.select(view.page.index - 1) }.disabled(view.page.index == 0)
                        Spacer()
                        Button("下一張".tr) { board.select(view.page.index + 1) }.disabled(view.page.index >= view.page.total - 1)
                    }
                    .padding(.horizontal, 40).padding(.vertical, 6).tint(.white)
                }
                VideoCaptionPanel(captions: direct.captions, direct: direct).padding(.vertical, 4)
                HStack(spacing: 8) {
                    VideoPill(title: (drawing ? "縮放" : "圈選").tr, compact: true) { drawing.toggle() }
                    VideoPill(title: "清除標記".tr, compact: true) { board.clear() }
                    VideoPill(title: "離開視訊".tr, color: Color(red: 0.86, green: 0.2, blue: 0.18), compact: true) {
                        direct.leaveVideo("leave button (board)")
                    }
                }
                .padding(.bottom, 8)
            }
            .font(.labelLarge).foregroundStyle(.white)
            .background(Color.black.ignoresSafeArea())
        }
    }

    /// 圈選：拖一段（≥3pt）送一條線；點一下送一個點
    private func drawGesture(_ w: CGFloat, _ h: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { v in
                let p = v.location
                guard let prev = last else { last = p; return }
                if hypot(p.x - prev.x, p.y - prev.y) >= 3 {
                    board.mark(CGPoint(x: prev.x / w, y: prev.y / h), CGPoint(x: p.x / w, y: p.y / h))
                    last = p
                }
            }
            .onEnded { v in
                if v.translation == .zero {
                    let p = CGPoint(x: v.location.x / w, y: v.location.y / h)
                    board.mark(p, p)
                }
                last = nil
            }
    }

    private var zoomGesture: some Gesture {
        MagnificationGesture()
            .onChanged { scale = min(5, max(1, baseScale * $0)) }
            .onEnded { _ in baseScale = scale; if scale == 1 { offset = .zero; baseOffset = .zero } }
            .simultaneously(with: DragGesture()
                .onChanged { v in
                    guard scale > 1 else { return }
                    offset = CGSize(width: baseOffset.width + v.translation.width, height: baseOffset.height + v.translation.height)
                }
                .onEnded { _ in baseOffset = offset })
    }
}
