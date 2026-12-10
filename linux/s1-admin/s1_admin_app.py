#!/usr/bin/python3
"""Native, read-only GTK console for Dylan S1."""

import argparse
from datetime import datetime
from pathlib import Path
import sys
import threading
import zipfile

import gi
gi.require_version("Gtk", "4.0")
gi.require_version("Gdk", "4.0")
gi.require_version("Graphene", "1.0")
from gi.repository import Gdk, Gio, GLib, Graphene, Gtk

from host_status import REASONS, UNITS, snapshot

GROUPS = (
    ("S1 · 入口與通訊", (
        ("nginx", "公開 HTTPS · nginx"),
        ("tls_gateway", "HTTPS 分流"),
        ("ingress", "舊 HTTP 入口"),
        ("non_ai", "通訊服務"),
        ("turn", "TURN 媒體中繼"),
    )),
    ("S1 · 資料與推播", (
        ("postgresql", "PostgreSQL"),
        ("redis", "Redis 在線狀態"),
        ("kafka", "Kafka 推播事件"),
        ("push", "APNs／FCM"),
        ("backup", "最近備份"),
        ("renewal", "TLS 憑證續期排程"),
    )),
    ("Mac · AI 與 STUN", (
        ("mac_ai_link", "私有 AI 通道"),
        ("mac_ai", "Mac AI 推論"),
        ("mac_stun", "Mac STUN"),
    )),
)
STATES = {
    "ok": ("正常", "ok"),
    "degraded": ("需注意", "degraded"),
    "unknown": ("未知", "unknown"),
    "unprobed": ("未探測", "unknown"),
}


def label(text, style=None):
    widget = Gtk.Label(label=text, xalign=0)
    widget.set_wrap(True)
    if style:
        widget.add_css_class(style)
    return widget


def clear(box):
    while child := box.get_first_child():
        box.remove(child)


def flow(cards):
    grid = Gtk.FlowBox(
        selection_mode=Gtk.SelectionMode.NONE,
        homogeneous=True, min_children_per_line=1, max_children_per_line=6,
        column_spacing=10, row_spacing=10,
    )
    for card in cards:
        item = Gtk.FlowBoxChild()
        item.set_focusable(False)
        item.set_child(card)
        grid.append(item)
    return grid


def card(title):
    block = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=4)
    block.set_size_request(174, -1)
    block.add_css_class("card")
    block.append(label(title, "card-title"))
    return block


def state_label(entry):
    status = entry.get("status")
    title, style = STATES.get(status, STATES["unknown"]) if isinstance(status, str) else STATES["unknown"]
    badge = label("●  " + title, "badge")
    badge.add_css_class(style)
    return badge


def details(key, entry):
    reason = entry.get("reason")
    message = REASONS.get(reason) if isinstance(reason, str) else None
    if message:
        yield message
    if entry.get("detail"):
        yield entry["detail"]
    if key == "push":
        for key, name in (("apns", "APNs"), ("fcm", "FCM")):
            value = entry.get(key)
            if type(value) is bool:
                yield name + (" 已設定" if value else " 未設定")
    elif key == "postgresql" and entry.get("storage") == "relational":
        yield "關聯式儲存"
    elif key == "backup":
        finished = entry.get("finished_at")
        if isinstance(finished, str):
            try:
                yield datetime.fromisoformat(finished).astimezone().strftime("%Y-%m-%d %H:%M")
            except ValueError:
                pass
    elif key == "mac_ai":
        state = entry.get("model_state")
        if state in ("ready", "loading", "error"):
            yield {"ready": "模型就緒", "loading": "模型載入中", "error": "模型載入失敗"}[state]
        busy, queue = entry.get("busy"), entry.get("queue")
        if type(busy) is bool:
            yield "正在處理" if busy else "目前閒置"
        if type(queue) is int and queue >= 0:
            yield f"等候工作 {queue} 件"


def service_card(key, title, entry):
    block = card(title)
    block.append(state_label(entry))
    for detail in details(key, entry):
        block.append(label(detail, "detail"))
    return block


def resource_cards(values):
    cards = []
    for key, title in (("memory", "記憶體"), ("root", "系統磁碟"), ("ssd", "資料 SSD"), ("hdd", "資料 HDD")):
        if key not in values:
            continue
        used, total = values[key]
        if total <= 0:
            continue
        block = card(title)
        gib = 1024**3
        block.append(label(f"{used/gib:.1f} / {total/gib:.1f} GiB", "detail"))
        progress = Gtk.ProgressBar(fraction=min(1.0, used / total))
        progress.add_css_class("progress")
        block.append(progress)
        cards.append(block)
    if "uptime" in values and "load" in values:
        minutes = values["uptime"] // 60
        block = card("主機運作")
        block.append(label(f"已開機 {minutes // 1440} 天 {(minutes // 60) % 24} 小時", "detail"))
        block.append(label(f"1 分鐘負載 {values['load']:.2f}", "detail"))
        cards.append(block)
    return cards


def page():
    content = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10)
    content.set_margin_start(28)
    content.set_margin_end(28)
    content.set_margin_top(18)
    content.set_margin_bottom(24)
    scroll = Gtk.ScrolledWindow()
    scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
    scroll.set_child(content)
    return scroll, content


class AdminWindow(Gtk.ApplicationWindow):
    def __init__(self, application, capture_path=None):
        super().__init__(application=application, title="大D的主機 · S1")
        self.set_default_size(1200, 860)
        self.capture_path = capture_path
        self.loading = False
        self.closed = False

        header = Gtk.HeaderBar()
        title = label("Dylan Host Admin · S1", "card-title")
        title.set_wrap(False)
        header.set_title_widget(title)
        self.refresh_button = Gtk.Button(label="重新整理")
        self.refresh_button.connect("clicked", lambda _button: self.refresh())
        header.pack_end(self.refresh_button)
        self.set_titlebar(header)
        root = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
        self.set_child(root)
        stack = Gtk.Stack(vexpand=True)
        tabs = Gtk.StackSwitcher(stack=stack, halign=Gtk.Align.START)
        navigation = Gtk.Box()
        navigation.add_css_class("nav")
        navigation.append(tabs)
        root.append(navigation)
        root.append(stack)

        overview, self.overview = page()
        services, self.services = page()
        stack.add_titled(overview, "overview", "總覽")
        stack.add_titled(services, "services", "系統服務")
        self.overview.append(label("正在讀取 S1 狀態", "headline"))
        self.services.append(label("正在讀取 systemd 狀態", "headline"))

        timer = GLib.timeout_add_seconds(8, self.refresh_if_visible)
        self.connect("close-request", self.close_window, timer)
        self.refresh()

    def close_window(self, _window, timer):
        self.closed = True
        GLib.source_remove(timer)
        return False

    def refresh_if_visible(self):
        if self.is_active():
            self.refresh()
        return GLib.SOURCE_CONTINUE

    def refresh(self):
        if self.loading:
            return
        self.loading = True
        self.refresh_button.set_sensitive(False)

        def load():
            result = snapshot()
            GLib.idle_add(self.show_snapshot, result)

        threading.Thread(target=load, daemon=True, name="s1-status").start()

    def show_snapshot(self, result):
        if self.closed:
            return GLib.SOURCE_REMOVE
        self.loading = False
        self.refresh_button.set_sensitive(True)
        clear(self.overview)
        clear(self.services)
        checked = result["checked_at"].strftime("%H:%M:%S")
        self.overview.append(label("S1 主機總覽", "headline"))
        status = "本機管理摘要已連線" if result["summary_ok"] else "本機管理摘要無法取得"
        self.overview.append(label(f"{status}  ·  最近更新 {checked}", "detail"))
        for error in result["errors"]:
            self.overview.append(label(error, "degraded"))
        for title, group in GROUPS:
            self.overview.append(label(title, "section-title"))
            self.overview.append(flow([
                service_card(key, name, result["entries"].get(key, {})) for key, name in group
            ]))
        resources = resource_cards(result["resources"])
        if resources:
            self.overview.append(label("S1 系統資源", "section-title"))
            self.overview.append(flow(resources))
        self.services.append(label("S1 系統服務", "headline"))
        self.services.append(label(f"systemd 讀取時間 {checked}", "detail"))
        for unit in UNITS.values():
            fields = result["units"].get(unit, {})
            row = Gtk.Box(spacing=12)
            row.add_css_class("unit-row")
            name = label(unit, "card-title")
            name.set_hexpand(True)
            row.append(name)
            active = fields.get("ActiveState", "未知")
            detail = fields.get("SubState")
            start = {"enabled": "開機啟用", "disabled": "未設開機啟用", "static": "由其他單元啟動"}
            text = "/".join(value for value in (active, detail) if value)
            row.append(label(text, "ok" if active == "active" else "detail"))
            row.append(label(start.get(fields.get("UnitFileState"), "啟用狀態未知"), "detail"))
            self.services.append(row)
        if self.capture_path:
            GLib.timeout_add(300, self.capture)
        return GLib.SOURCE_REMOVE

    def capture(self):
        width, height = self.get_width(), self.get_height()
        image = Gtk.WidgetPaintable.new(self)
        capture = Gtk.Snapshot.new()
        image.snapshot(capture, width, height)
        node = capture.to_node()
        if node is not None:
            rect = Graphene.Rect()
            rect.init(0, 0, width, height)
            self.get_renderer().render_texture(node, rect).save_to_png(self.capture_path)
        self.get_application().quit()
        return GLib.SOURCE_REMOVE


class AdminApp(Gtk.Application):
    def __init__(self, capture_path):
        super().__init__(
            application_id="app.bluemagpie.s1admin",
            flags=Gio.ApplicationFlags.NON_UNIQUE if capture_path else Gio.ApplicationFlags.FLAGS_NONE,
        )
        self.capture_path = capture_path

    def do_activate(self):
        window = self.get_active_window()
        if window is None:
            provider = Gtk.CssProvider()
            css_path = Path(__file__).with_name("admin.css")
            if css_path.is_file():
                style = css_path.read_text(encoding="utf-8")
            else:
                with zipfile.ZipFile(sys.argv[0]) as archive:
                    style = archive.read("admin.css").decode()
            provider.load_from_string(style)
            Gtk.StyleContext.add_provider_for_display(
                Gdk.Display.get_default(), provider, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION,
            )
            Gtk.Settings.get_default().set_property("gtk-application-prefer-dark-theme", True)
            window = AdminWindow(self, self.capture_path)
        window.present()


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--snapshot", help="Render the local dashboard to a PNG for verification")
    args = parser.parse_args()
    raise SystemExit(AdminApp(args.snapshot).run())
