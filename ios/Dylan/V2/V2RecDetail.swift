import AVFoundation
import SwiftUI
import TalkCore

/// 錄音明細（補齊 8 頁 data-screen="recdetail"，照 Android `V2RecDetail.kt`）：點一筆錄音進來——
/// 播放（進度、1×／1.5×／2×）、重點摘要、決議與待辦、逐字稿（點一句跳播）、分享與匯出（先確認）、刪除（先確認）。
/// 「標記這裡」「分享給群組」還沒有功能：顯示待補（變灰）。內容由 talkcore `RecDetail` 整理，沒有的顯示待補，不編。
struct V2RecDetail: View {
    let id: String
    let back: () -> Void
    @ObservedObject private var store = MeetingStore.shared
    @StateObject private var player = PlayerState()
    @State private var status: String?
    @State private var askDelete = false
    @State private var exportNote: String?
    @State private var exporting = false
    @State private var done = ActionItems.done
    @State private var bars: [Float] = []

    var body: some View {
        if let m = store.meetings.first(where: { $0.id == id }) {
            page(m)
        } else {
            Color.clear.onAppear(perform: back)
        }
    }

    private func page(_ m: Meeting) -> some View {
        let report = store.report(id)
        let text = store.transcript(id).flatMap { $0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : $0 }
        let content = RecDetail.shared.parse(markdown: report, transcript: text)
        let audio = audioURL(m)
        let durationSec = m.durationSec > 0 ? Int(m.durationSec) : Int(player.duration)
        let posSec = Int(player.time)
        let lines = content.transcript
        let active = audio != nil && (player.playing || player.time > 0) ? Int(RecDetail.shared.activeLine(lines: lines, sec: Int32(posSec))) : -1
        return ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                VStack(alignment: .leading, spacing: 0) {
                    DailyTitle(back: "‹ " + "記錄".tr, icon: "recording_report", title: "錄音明細".tr, tag: "錄音報告".tr, onBack: back)
                    head(m, content, audio: audio, hasText: text != nil, durationSec: durationSec, posSec: posSec)
                }
                summary(m, content)
                todos(m, content)
                transcript(m, lines, audio: audio, active: active)
                share(m, report: report, text: text, audio: audio)
            }
            .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 18)
        }
        .accessibilityIdentifier("recdetailBody")
        .task(id: audio) {
            guard let audio else { bars = []; return }
            player.load(audio)
            let levels = await Task.detached { v2AudioLevels(audio, 144) }.value
            bars = RecDetail.shared.bars(levels: levels.map { KotlinFloat(float: $0) }, n: 36).map { $0.floatValue }
        }
        .onChange(of: player.playing) { playing in
            if !playing, player.duration > 0, player.time >= player.duration - 0.6 { status = "✓ 播完了。".tr }
        }
        .onDisappear { player.stop() }
        .confirmationDialog("匯出逐字稿".tr, isPresented: $exporting, titleVisibility: .visible) {
            let md = exportMarkdown(m, report: report, text: text)
            ForEach(ReportExport.Format.allCases) { f in
                Button(f.label) { export(m, md, f) }
            }
            if let audio { Button("錄音檔（m4a）".tr) { ReportExport.share([audio]) } }
            Button("存到 Notion".tr) { saveToNotion(m, md) }
            Button("取消".tr, role: .cancel) {}
        }
    }

    // MARK: 卡 1：標題、播放、速度、狀態

    private func head(_ m: Meeting, _ c: RecDetail.Content, audio: URL?, hasText: Bool, durationSec: Int, posSec: Int) -> some View {
        DCard(frame: Daily.azureFrame) {
            DH4(text: m.title)
            DP(text: recMeta(m, c, hasText))
            HStack(spacing: 13) {
                Button {
                    guard audio != nil else { status = "這筆沒有錄音檔，只能看文字。".tr; return }
                    player.toggle()
                    status = player.playing ? "▶ 播放中…".tr : "⏸ 已暫停在 {0}。".trf(RecDetail.shared.clock(sec: Int32(player.time)))
                } label: {
                    V2Label(player.playing ? "⏸\u{FE0E}" : "▶\u{FE0E}", 20, Daily.navy, 400, 24, literal: true)
                        .frame(width: 58, height: 58)
                        .background(Circle().fill(Daily.azureSoft)).overlay(Circle().stroke(Daily.azureLine, lineWidth: Daily.hair))
                        .opacity(audio == nil ? 0.45 : 1)
                }
                .buttonStyle(.plain).padding(.vertical, 2)
                .accessibilityIdentifier("rd:play").accessibilityLabel(player.playing ? "暫停".tr : "播放".tr)
                VStack(spacing: 0) {
                    wave(durationSec > 0 ? Double(posSec) / Double(durationSec) : 0)
                    HStack {
                        V2Label(RecDetail.shared.clock(sec: Int32(posSec)), 12.8, Daily.muted, 400, 21.12, literal: true)
                        Spacer()
                        V2Label(durationSec > 0 ? RecDetail.shared.clock(sec: Int32(durationSec)) : "--", 12.8, Daily.muted, 400, 21.12, literal: true)
                    }
                }
            }
            .padding(.top, 14)
            ChipFlow(spacing: 8) {
                ForEach([Float(1), 1.5, 2], id: \.self) { s in
                    // 原稿的 × 是全形寬（思源黑體）：用原稿算出的鈕寬
                    DPill(label: s == 1.5 ? "1.5×" : "\(Int(s))×", on: player.rate == s, minWidth: s == 1.5 ? 67 : 53.5) { player.useRate(s) }
                        .accessibilityIdentifier("rd:speed:\(s)")
                }
                DPill(label: "⭐ " + "標記這裡".tr, pending: true) { status = "⭐ 標記重點待補：之後錄音中、播放中都能標，標記的時間點會留在明細。".tr }
                    .accessibilityIdentifier("rd:mark")
            }
            .padding(.top, 10)
            DStatus(text: status ?? recState(m) ?? (audio == nil ? "這筆沒有錄音檔，只能看文字。".tr : "點逐字稿任一句，從那裡開始播。".tr))
                .accessibilityIdentifier("rd:status")
        }
    }

    /// 原稿 .wave：36 根、寬 4 間距 3、高 38；播過的變淺藍。音量從錄音檔算，沒有錄音檔就不畫。
    private func wave(_ played: Double) -> some View {
        let doneBars = Int(played * Double(bars.count))
        return HStack(spacing: 3) {
            if bars.isEmpty {
                Capsule().fill(Daily.line2).frame(height: 2)
            } else {
                ForEach(bars.indices, id: \.self) { i in
                    Capsule().fill(i < doneBars ? Daily.played : Daily.line2).frame(width: 4, height: 8 + 22 * CGFloat(bars[i]))
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading).frame(height: 38)
        .accessibilityHidden(true)
    }

    // MARK: 重點摘要

    private func summary(_ m: Meeting, _ c: RecDetail.Content) -> some View {
        DCard {
            DH4(text: "重點摘要".tr)
            if c.summary.isEmpty { DP(text: busy(m) ? "整理好就會出現在這裡。".tr : "待補：這筆還沒有重點摘要。".tr) }
            ForEach(Array(c.summary.enumerated()), id: \.offset) { i, s in
                HStack(alignment: .top, spacing: 10) {
                    V2Label("•", 13.6, Daily.muted, 400, 19.72, align: .center, literal: true).frame(width: 14)
                    V2Label(Speakers.apply(s, m.speakerNames ?? [:]), 16, Daily.navy, 700, 22.4, literal: true)
                }
                .padding(.horizontal, 2).padding(.vertical, 11)
                DRule(show: i < c.summary.count - 1)
            }
        }
        .accessibilityIdentifier("rd:summary")
    }

    // MARK: 決議與待辦

    private func todos(_ m: Meeting, _ c: RecDetail.Content) -> some View {
        DCard {
            DH4(text: "決議與待辦".tr)
            if c.todos.isEmpty { DP(text: busy(m) ? "整理好就會出現在這裡。".tr : "待補：這筆沒有整理出決議或待辦。".tr) }
            ForEach(Array(c.todos.enumerated()), id: \.offset) { i, t in
                let item = ActionItems.Item(meetingId: id, task: t.text, owner: nil, due: nil)
                let checked = t.decision || done.contains(item.key)
                Button {
                    guard !t.decision else { return }
                    ActionItems.setDone(item, !checked); done = ActionItems.done
                } label: {
                    HStack(alignment: .top, spacing: 10) {
                        DBox(done: checked).padding(.top, 2)
                        VStack(alignment: .leading, spacing: 0) {
                            V2Label((t.decision ? "決議：{0}" : "待辦：{0}").trf(Speakers.apply(t.text, m.speakerNames ?? [:])), 16, Daily.navy, 700, 23.2, literal: true)
                            if let sub = t.sub { V2Label(Speakers.apply(sub, m.speakerNames ?? [:]), 13.6, Daily.muted, 400, 19.72, literal: true) }
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 2).padding(.vertical, 9).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("rd:todo:\(i)").accessibilityAddTraits(checked ? .isSelected : [])
                DRule(show: i < c.todos.count - 1)
            }
            DP(text: "待辦可一鍵進建議欄提醒負責人；傳到群組前先讓你確認。".tr).padding(.top, 8)
        }
        .accessibilityIdentifier("rd:todos")
    }

    // MARK: 逐字稿

    private func transcript(_ m: Meeting, _ lines: [RecDetail.Line], audio: URL?, active: Int) -> some View {
        DCard(top: 6, bottom: 6) {
            DH4(text: "逐字稿".tr).padding(.top, 9)
            if lines.isEmpty { DP(text: busy(m) ? "整理好就會出現在這裡。".tr : "待補：這筆沒有逐字稿。".tr).padding(.bottom, 9) }
            ForEach(Array(lines.enumerated()), id: \.offset) { i, l in
                Button {
                    guard let s = l.seconds?.intValue else { return }
                    guard audio != nil else { status = "這筆沒有錄音檔，只能看文字。".tr; return }
                    player.seek(Double(s))
                    status = "已跳到 {0}，按播放從這裡聽。".trf(l.time ?? RecDetail.shared.clock(sec: Int32(s)))
                } label: {
                    HStack(alignment: .top, spacing: 11) {
                        V2Label(l.time ?? "", 13.12, Daily.goldText, 900, 20.99, maxLines: 1, literal: true).fixedSize().frame(width: 46, alignment: .leading).padding(.top, 2)
                        VStack(alignment: .leading, spacing: 0) {
                            if let sp = l.speaker { V2Label(m.speakerNames?[sp] ?? sp, 14.08, Daily.navy, 700, 22.53, literal: true) }
                            V2Label(l.text, 14.88, Daily.navy2, 400, 23.81, literal: true)
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 2).padding(.vertical, 11)
                    .background { if i == active { Paper.round(10).fill(Daily.goldSoft) } }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain).accessibilityIdentifier("rd:line:\(i)")
                DRule(show: i < lines.count - 1)
            }
        }
        .accessibilityIdentifier("rd:transcript")
    }

    // MARK: 分享與匯出、刪除

    private func share(_ m: Meeting, report: String?, text: String?, audio: URL?) -> some View {
        DCard {
            DH4(text: "分享與匯出".tr)
            DP(text: "預設只在你的記錄裡。分享摘要或逐字稿到群組、LINE，都要你逐次確認。".tr)
            DExportRow(items: [("分享給群組".tr, "先確認再貼佈告欄".tr, true), ("匯出逐字稿".tr, "PDF＋錄音檔".tr, report == nil && text == nil)],
                       ids: ["rd:shareGroup", "rd:export"]) { i in
                askDelete = false
                if i == 0 { exportNote = "分享給群組待補：之後先給你看確認卡，確認了才貼到群組佈告欄。".tr }
                else if report == nil && text == nil { exportNote = "這筆還沒有報告或逐字稿可以匯出。".tr }
                else { exportNote = nil; exporting = true }
            }
            DStatus(text: exportNote)
            if askDelete {
                DStatus(text: "確定要刪除嗎？錄音、逐字稿與摘要一起刪，刪了不能復原。".tr, color: Daily.dangerInk)
                DExportRow(items: [("取消".tr, "留著這筆".tr, false), ("刪除".tr, "不能復原".tr, false)], ids: ["rd:deleteNo", "rd:deleteYes"]) { i in
                    if i == 0 { askDelete = false } else { player.stop(); store.delete(id); back() }
                }
            } else {
                DWide(label: "刪除這筆錄音".tr, danger: true) { exportNote = nil; askDelete = true }.accessibilityIdentifier("rd:delete")
            }
        }
        .accessibilityIdentifier("rd:share")
    }

    // MARK: 輔助

    private func audioURL(_ m: Meeting) -> URL? {
        let u = MeetingStore.audioURL(id)
        let size = (try? FileManager.default.attributesOfItem(atPath: u.path)[.size] as? Int) ?? 0
        return size > 1024 && m.status != .recording ? u : nil
    }

    private func busy(_ m: Meeting) -> Bool { m.status != .done && m.status != .failed }

    /// 還沒整理好、錄音中、失敗：放在狀態列。
    private func recState(_ m: Meeting) -> String? {
        switch m.status {
        case .recording: return "還在錄音，錄完大D 會自動整理。".tr
        case .failed: return "整理失敗：{0}".trf(m.error ?? "未知錯誤".tr)
        case .done: return nil
        default: return m.aiStep.map { "大D 正在整理：{0}".trf($0.tr) } ?? "大D 正在整理這段錄音…".tr
        }
    }

    /// 原稿：「昨天 16:00 · 42 分鐘 · 說話者 4 人 · 國語逐字稿」。
    private func recMeta(_ m: Meeting, _ c: RecDetail.Content, _ hasText: Bool) -> String {
        let cal = Calendar.current
        let day = cal.startOfDay(for: m.createdAt), today = cal.startOfDay(for: Date())
        let diff = cal.dateComponents([.day], from: day, to: today).day ?? 99
        let week = ["週日", "週一", "週二", "週三", "週四", "週五", "週六"]
        let label: String = diff == 0 ? "今天".tr : diff == 1 ? "昨天".tr : (0..<7).contains(diff) ? week[cal.component(.weekday, from: day) - 1].tr
            : "{0}月{1}日".trf(cal.component(.month, from: day), cal.component(.day, from: day))
        let min = Int((m.durationSec / 60).rounded())
        return [
            label + " " + Fmt.stamp(m.createdAt, "HH:mm"),
            m.durationSec > 0 ? (min < 1 ? "不到 1 分鐘".tr : "{0} 分鐘".trf(min)) : nil,
            c.speakers > 0 ? "說話者 {0} 人".trf(Int(c.speakers)) : nil,
            hasText ? "{0}逐字稿".trf(m.langLabel) : nil,
        ].compactMap { $0 }.joined(separator: " · ")
    }

    private func exportMarkdown(_ m: Meeting, report: String?, text: String?) -> String {
        let names = m.speakerNames ?? [:]
        var md = report.map { Speakers.apply($0, names) } ?? ""
        if let text { md += "\n\n## " + "逐字稿".tr + "\n" + Speakers.apply(text, names) }
        return md
    }

    private func export(_ m: Meeting, _ md: String, _ f: ReportExport.Format) {
        let footer = "由大D產生 · {0}".trf(Fmt.stamp(m.createdAt, "yyyy/M/d HH:mm"))
        if f == .text { ReportExport.share([m.title + "\n\n" + ReportExport.plain(md)]) }
        else if let u = ReportExport.write(title: m.title, md: md, format: f, footer: footer) { ReportExport.share([u]) }
    }

    private func saveToNotion(_ m: Meeting, _ md: String) {
        guard NotionExport.configured else { exportNote = "先到「錄音 → 設定」填 Notion 金鑰與頁面連結".tr; return }
        exportNote = "存到 Notion 中…".tr
        Task {
            do {
                let url = try await NotionExport.save(title: m.title, md: md)
                exportNote = "已存到 Notion".tr
                if let u = URL(string: url) { await UIApplication.shared.open(u) }
            } catch { exportNote = "存到 Notion 失敗：{0}".trf(error.localizedDescription) }
        }
    }
}

/// 錄音檔的音量包絡：平均取 n 個點，每點讀一小段算 RMS（m4a 也行，長錄音不用整檔解碼）。
func v2AudioLevels(_ url: URL, _ n: Int) -> [Float] {
    guard let f = try? AVAudioFile(forReading: url), f.length > 4096 else { return [] }
    let fmt = f.processingFormat
    let win: AVAudioFrameCount = 2048
    guard let buf = AVAudioPCMBuffer(pcmFormat: fmt, frameCapacity: win) else { return [] }
    return (0..<n).map { i in
        f.framePosition = (f.length - AVAudioFramePosition(win)) * AVAudioFramePosition(i) / AVAudioFramePosition(n)
        guard (try? f.read(into: buf, frameCount: win)) != nil, let ch = buf.floatChannelData?[0], buf.frameLength > 0 else { return 0 }
        var sum: Float = 0
        for k in 0..<Int(buf.frameLength) { sum += ch[k] * ch[k] }
        return (sum / Float(buf.frameLength)).squareRoot()
    }
}
