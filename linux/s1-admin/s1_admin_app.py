#!/usr/bin/python3
"""Native, read-only GTK console for Dylan S1."""

import argparse
from datetime import datetime
from http.client import HTTPException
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
from local_directory import PAGE_SIZE, directory_rows, read_directory, search_page

GROUPS = (
    ("S1 · 入口與通訊", (
        ("nginx", "公開 HTTPS · nginx"),
        ("tls_gateway", "HTTPS 分流"),
        ("ingress", "舊 HTTP 入口"),
        ("non_ai", "通訊服務"),
        ("gateway", "入口整體狀態"),
        ("turn", "TURN 媒體中繼"),
    )),
    ("S1 · 資料與推播", (
        ("postgresql", "PostgreSQL"),
        ("redis", "Redis 在線狀態"),
        ("kafka", "Kafka 推播事件"),
        ("push", "APNs／FCM"),
        ("backup", "最近備份"),
        ("backup_timer", "備份排程"),
        ("renewal", "TLS 憑證續期排程"),
    )),
    ("S1 · V2 帳號", (
        ("accounts", "帳號服務"),
        ("account_admin", "本機帳號管理"),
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
    elif key == "accounts":
        people, disabled, issuing = entry.get("people"), entry.get("disabled"), entry.get("issuing")
        if type(people) is int and type(disabled) is int:
            yield f"帳號 {people} 個 · 停用 {disabled} 個"
        if type(issuing) is bool:
            yield "發證開放中" if issuing else "發證暫停"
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


class DirectoryView(Gtk.Box):
    COLUMNS = {
        "users": ("名稱", "使用者 ID", "狀態", "配對裝置 ID", "最後上線"),
        "devices": ("裝置名稱", "裝置 ID", "角色", "配對方式", "配對時間", "最後上線"),
    }

    def __init__(self, kind, title):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=10)
        self.kind = kind
        self.rows = []
        self.index = 0
        self.error = "正在讀取本機名錄"
        for edge in ("start", "end", "top", "bottom"):
            getattr(self, "set_margin_" + edge)(24)
        self.append(label(title, "headline"))
        prompt = "搜尋名稱、ID 或狀態" if kind == "users" else "搜尋名稱、ID 或角色"
        self.search = Gtk.SearchEntry(placeholder_text=prompt)
        self.search.update_property([Gtk.AccessibleProperty.LABEL], [prompt])
        self.search.connect("search-changed", self.search_changed)
        self.append(self.search)
        headers = self.row(self.COLUMNS[kind], "directory-head")
        self.append(headers)
        self.table = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
        scroll = Gtk.ScrolledWindow(vexpand=True)
        scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.AUTOMATIC)
        scroll.set_child(self.table)
        self.append(scroll)
        footer = Gtk.Box(spacing=10)
        self.count = label("", "detail")
        self.count.set_hexpand(True)
        self.previous = Gtk.Button(label="上一頁")
        self.next = Gtk.Button(label="下一頁")
        self.number = label("", "detail")
        self.previous.connect("clicked", lambda _button: self.go(-1))
        self.next.connect("clicked", lambda _button: self.go(1))
        for widget in (self.count, self.previous, self.number, self.next):
            footer.append(widget)
        self.append(footer)
        self.render()

    def row(self, cells, style):
        row = Gtk.Box(spacing=10, homogeneous=True)
        row.add_css_class(style)
        for cell in cells:
            widget = label(cell, "detail" if style == "directory-head" else None)
            widget.set_selectable(style != "directory-head")
            widget.set_width_chars(8)
            widget.set_max_width_chars(20)
            row.append(widget)
        return row

    def search_changed(self, _entry):
        self.index = 0
        self.render()

    def go(self, offset):
        self.index += offset
        self.render()

    def load(self, entries, error):
        rows = directory_rows(self.kind, entries)
        if rows == self.rows and error == self.error:
            return
        self.rows, self.error = rows, error
        self.render()

    def render(self):
        page, count, self.index, pages = search_page(self.rows, self.search.get_text(), self.index)
        clear(self.table)
        if self.error:
            self.table.append(label(self.error, "detail"))
        elif not page:
            self.table.append(label("找不到符合的資料" if self.search.get_text().strip() else "暫無資料", "detail"))
        else:
            for row in page:
                self.table.append(self.row(row, "unit-row"))
        start = self.index * PAGE_SIZE
        self.count.set_text(f"第 {start + 1}–{start + len(page)} 筆，共 {count} 筆" if count else "0 筆")
        self.number.set_text(f"{self.index + 1} / {pages}")
        self.previous.set_sensitive(self.index > 0)
        self.next.set_sensitive(self.index + 1 < pages)


class AdminWindow(Gtk.ApplicationWindow):
    def __init__(self, application, capture_path=None):
        super().__init__(application=application, title="大D的主機 · S1")
        self.set_default_size(1200, 860)
        self.capture_path = capture_path
        self.loading = False
        self.directory_loading = False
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
        self.stack = Gtk.Stack(vexpand=True)
        tabs = Gtk.StackSwitcher(stack=self.stack, halign=Gtk.Align.START)
        navigation = Gtk.Box()
        navigation.add_css_class("nav")
        navigation.append(tabs)
        root.append(navigation)
        root.append(self.stack)

        overview, self.overview = page()
        services, self.services = page()
        self.directories = {
            "users": DirectoryView("users", "使用者"),
            "devices": DirectoryView("devices", "配對裝置"),
        }
        self.stack.add_titled(overview, "overview", "總覽")
        for kind, directory in self.directories.items():
            self.stack.add_titled(directory, kind, "使用者" if kind == "users" else "配對裝置")
        self.stack.add_titled(services, "services", "系統服務")
        self.stack.connect("notify::visible-child-name", lambda *_args: self.refresh_directory())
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
        self.refresh_directory()
        if self.loading:
            return
        self.loading = True
        self.refresh_button.set_sensitive(False)

        def load():
            result = snapshot()
            GLib.idle_add(self.show_snapshot, result)

        threading.Thread(target=load, daemon=True, name="s1-status").start()

    def refresh_directory(self):
        if self.directory_loading or self.stack.get_visible_child_name() not in self.directories:
            return
        self.directory_loading = True

        def load():
            try:
                rows = read_directory()
                error = None
            except FileNotFoundError:
                rows = {}
                error = "S1 本機名錄目前沒有監聽。請檢查非 AI 服務的名錄設定。"
            except PermissionError:
                rows = {}
                error = "這個 Linux 帳號沒有名錄權限"
            except (OSError, HTTPException, ValueError):
                rows = {}
                error = "無法讀取名錄。請確認已用獲准的 S1 本機帳號登入。"
            GLib.idle_add(self.show_directory, rows, error)

        threading.Thread(target=load, daemon=True, name="s1-directory").start()

    def show_directory(self, rows, error):
        self.directory_loading = False
        if not self.closed:
            for kind, view in self.directories.items():
                view.load(rows.get(kind, []), error)
        return GLib.SOURCE_REMOVE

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
            if unit == UNITS["backup_job"]:
                row.append(state_label(result["entries"]["backup_job"]))
                row.append(label(result["entries"]["backup_job"]["detail"], "detail"))
                self.services.append(row)
                continue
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
