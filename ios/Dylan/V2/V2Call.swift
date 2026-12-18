import SwiftUI
import TalkCore

/// V2 通話頁（照 Android `V2Call.kt`）：模擬通話——名單、靜音／擴音／鏡頭／掛斷、視訊格、雙語字幕。
/// 字幕用 talkcore `captionAt` 的固定句子（台語、客語、英文、韓文輪流），不開麥克風、不連網路。

func v2NowMono() -> Int64 { Int64(ProcessInfo.processInfo.systemUptime * 1000) }

extension V2SimCall {
    /// Swift 沒有 copy(...)：只改給的欄位。
    func with(muted: Bool? = nil, speaker: Bool? = nil, video: Bool? = nil, camera: Bool? = nil, captions: Bool? = nil,
              captionMode: V2CaptionMode? = nil, largeText: Bool? = nil) -> V2SimCall {
        doCopy(room: room, started: started, muted: muted ?? self.muted, speaker: speaker ?? self.speaker, video: video ?? self.video,
               camera: camera ?? self.camera, pinned: pinned, captions: captions ?? self.captions,
               captionMode: captionMode ?? self.captionMode, largeText: largeText ?? self.largeText, twoWay: twoWay, splitVideo: splitVideo)
    }
    static func start(room: Int32, video: Bool) -> V2SimCall {
        V2SimCall(room: room, started: v2NowMono(), muted: false, speaker: video, video: video, camera: true, pinned: nil,
                  captions: true, captionMode: .both, largeText: false, twoWay: false, splitVideo: false)
    }
}

private func callName(_ id: Int32) -> String { id < 0 ? (v2DemoNames[Int(-id)] ?? "").tr : v2Name(id) }
private func callColor(_ i: Int) -> Color { [Paper.navy, Paper.blue, Paper.green, Paper.red][((i % 4) + 4) % 4] }

struct V2CallPage: View {
    let state: V2Workspace
    let actor: Int32
    let call: V2SimCall
    let change: (V2SimCall) -> Void
    let end: () -> Void
    let mini: () -> Void
    @State private var now = v2NowMono()
    private let tick = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    var body: some View {
        let roster = v2Ints(state.callRoster(actor: actor, room: call.room))
        let title = v2ChatTitle(state, actor, call.room)
        let cue = call.captionAt(now: now, roster: roster.map { KotlinInt(int: $0) })
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 6) {
                V2Label(title, 18, Paper.navy, 900, literal: true).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
                PaperPill(label: call.video ? "切換語音" : "切換視訊", small: true) { change(call.switchMode()) }
                PaperPill(label: "縮小", small: true, click: mini)
            }
            .padding(.top, 12)
            V2Label((call.video ? "視訊通話" : "語音通話").tr + " · " + "模擬通話".tr + "  ·  " + "%d 人".tr.v2Format("\(roster.count)") + "  ·  " + call.elapsed(now: now),
                    14, Paper.second, 700, literal: true).padding(.top, 5)
            Group {
                if call.video { VideoGrid(roster: roster, actor: actor, call: call, change: change) }
                else { voiceList(roster) }
            }
            .padding(.top, 12)
            if roster.count > 1 { CallSubtitles(call: call, cue: cue, roster: roster, change: change).padding(.top, 8) }
            HStack(spacing: 7) {
                CallKey(tag: "mute", label: call.muted ? "解除靜音" : "靜音", on: call.muted) { change(call.with(muted: !call.muted)) }
                CallKey(tag: "speaker", label: call.speaker ? "關閉擴音" : "擴音", on: call.speaker) { change(call.with(speaker: !call.speaker)) }
                if call.video { CallKey(tag: "camera", label: call.camera ? "關閉鏡頭" : "開啟鏡頭", on: !call.camera) { change(call.with(camera: !call.camera)) } }
                CallKey(tag: "hangup", label: "掛斷", on: true, action: end)
            }
            .padding(.top, 10).padding(.bottom, 14)
        }
        .padding(.horizontal, 18)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(Paper.ground.ignoresSafeArea())
        .v2ThemeArt()
        .accessibilityIdentifier("fullscreenCall")
        .onReceive(tick) { _ in now = v2NowMono() }
    }

    private func voiceList(_ roster: [Int32]) -> some View {
        ScrollView {
            VStack(spacing: 0) {
                Spacer(minLength: 0)
                if roster.count == 2 {
                    Circle().fill(callColor(1)).frame(width: 106, height: 106)
                        .overlay(V2Label(String(callName(roster.last!).prefix(1)), 42, Paper.card, 900, literal: true)).padding(.bottom, 20)
                }
                VStack(spacing: 0) {
                    ForEach(Array(roster.enumerated()), id: \.offset) { i, id in
                        if i > 0 { Rectangle().fill(Paper.line).frame(height: 1) }
                        HStack(spacing: 12) {
                            let name = callName(id)
                            Circle().fill(callColor(i)).frame(width: 38, height: 38).overlay(V2Label(String(name.prefix(1)), 17, Paper.card, 900, literal: true))
                            V2Label(name, 16, Paper.navy, 800, literal: true).frame(maxWidth: .infinity, alignment: .leading)
                            let muted = id == actor && call.muted
                            V2Label(muted ? "已靜音" : roster.count == 1 ? "沒有其他成員" : "通話中", 14, muted ? Paper.red : Paper.green, 800)
                        }
                        .padding(.vertical, 6).accessibilityIdentifier("participant\(id)")
                    }
                }
                .padding(.horizontal, 14).padding(.vertical, 8)
                .background(Paper.round(18).fill(Paper.card)).overlay(Paper.round(18).stroke(Paper.line, lineWidth: 1))
            }
            .frame(maxWidth: .infinity)
        }
        .frame(maxHeight: .infinity)
    }
}

private struct CallKey: View {
    let tag: String
    let label: String
    let on: Bool
    let action: () -> Void
    var body: some View {
        let fill = tag == "hangup" ? Paper.red : on ? Paper.navy : Paper.card
        Button(action: action) {
            V2Label(label, 14, on ? Paper.card : Paper.navy, 900, align: .center).padding(.vertical, 8)
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(Paper.round(18).fill(fill)).overlay(Paper.round(18).stroke(on ? fill : Paper.line, lineWidth: 1))
        }
        .buttonStyle(.plain).accessibilityIdentifier(tag)
    }
}

private struct VideoGrid: View {
    let roster: [Int32]
    let actor: Int32
    let call: V2SimCall
    let change: (V2SimCall) -> Void
    var body: some View {
        let pin = (call.pinned as NSNumber?).map { Int32($0.intValue) }.flatMap { roster.contains($0) ? $0 : nil }
        let ids = pin.map { [$0] } ?? (roster.count == 2 ? roster.reversed() : roster)
        let columns = ids.count <= 2 ? 1 : 2
        let rows = stride(from: 0, to: ids.count, by: columns).map { Array(ids[$0..<min($0 + columns, ids.count)]) }
        GeometryReader { geo in
            let height = max(92, (geo.size.height - 8 * CGFloat(rows.count - 1)) / CGFloat(max(1, rows.count)))
            ScrollView {
                VStack(spacing: 8) {
                    ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                        HStack(spacing: 8) {
                            ForEach(row, id: \.self) { id in tile(id, pin: pin).frame(height: height) }
                        }
                    }
                }
            }
        }
        .frame(maxHeight: .infinity)
    }

    private func tile(_ id: Int32, pin: Int32?) -> some View {
        let color = callColor(roster.firstIndex(of: id) ?? 0)
        let off = id == actor && !call.camera
        return Button { change(call.focusOn(id: id)) } label: {
            VStack(spacing: 0) {
                ZStack {
                    color.opacity(0.1)
                    if off { V2Label("鏡頭已關閉", 14, Paper.second, 800) }
                    else {
                        // 模擬的人像：沒有鏡頭、沒有網路
                        GeometryReader { g in
                            let unit = min(g.size.width / 1.25, g.size.height)
                            ZStack {
                                Circle().fill(color).frame(width: unit * 0.42, height: unit * 0.42).position(x: g.size.width / 2, y: g.size.height - unit * 0.62)
                                Ellipse().fill(color).frame(width: unit * 0.86, height: unit * 0.66).position(x: g.size.width / 2, y: g.size.height - unit * 0.33 + unit * 0.33)
                            }
                        }
                        .clipped()
                    }
                }
                HStack {
                    V2Label(callName(id), 14, Paper.navy, 800, literal: true).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
                    if id == actor && call.muted { V2Label("已靜音", 12, Paper.red, 800) }
                    if pin != nil { V2Label("顯示全部", 13, Paper.blue, 800) }
                }
                .padding(.horizontal, 10).frame(height: 30).background(Paper.card)
            }
            .frame(maxWidth: .infinity)
            .clipShape(Paper.round(18)).overlay(Paper.round(18).stroke(pin == nil ? Paper.line : Paper.goldFrame, lineWidth: 1))
        }
        .buttonStyle(.plain).accessibilityIdentifier("tile\(id)")
    }
}

private struct CallSubtitles: View {
    let call: V2SimCall
    let cue: V2CallCaption?
    let roster: [Int32]
    let change: (V2SimCall) -> Void
    var body: some View {
        if !call.captions {
            HStack { Spacer(); PaperPill(label: "開啟字幕", small: true) { change(call.with(captions: true)) } }
        } else if let cue {
            let fg = call.video ? Paper.card : Paper.navy
            let bg = call.video ? Paper.navy : Paper.card
            let size: CGFloat = call.largeText ? 21 : 16
            let target = I18n.lang == "en" || I18n.lang == "ko" ? I18n.lang : "zh"
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 6) {
                    Circle().fill(callColor(roster.firstIndex(of: cue.speaker) ?? 0)).frame(width: 10, height: 10)
                    V2Label(callName(cue.speaker), 14, fg, 900, literal: true).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading).accessibilityIdentifier("captionSpeaker")
                    control("captionMode", call.captionMode.label.tr, fg) { change(call.with(captionMode: call.captionMode.next())) }
                    control("captionSize", call.largeText ? "A−" : "A+", fg) { change(call.with(largeText: !call.largeText)) }
                    control("captionOff", "字幕".tr + " ×", fg) { change(call.with(captions: false)) }
                }
                if call.captionMode != .translated {
                    V2Label(cue.original, size, fg, 500, literal: true).accessibilityIdentifier("original")
                }
                if call.captionMode != .original {
                    V2Label(cue.translation(target: target), size, call.video ? Paper.cream : Paper.blue, 900, literal: true).accessibilityIdentifier("translated")
                }
            }
            .padding(.horizontal, 12).padding(.vertical, 6)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Paper.round(16).fill(bg)).overlay(Paper.round(16).stroke(Paper.line, lineWidth: 1))
            .accessibilityIdentifier("captions")
        } else {
            HStack {
                V2Label("等待語音", 14, Paper.navy, 800).frame(maxWidth: .infinity, alignment: .leading)
                PaperPill(label: "關閉字幕", small: true) { change(call.with(captions: false)) }
            }
        }
    }

    private func control(_ tag: String, _ text: String, _ fg: Color, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            V2Label(text, 14, fg, 800, literal: true).padding(.horizontal, 9).frame(minWidth: 40, minHeight: 36)
                .background(Capsule().fill(fg.opacity(0.1)))
        }
        .buttonStyle(.plain).accessibilityIdentifier(tag)
    }
}
