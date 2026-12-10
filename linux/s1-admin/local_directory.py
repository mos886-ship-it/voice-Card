"""Client and display helpers for the S1 local directory."""

from datetime import datetime
from http.client import HTTPConnection
import json
import socket


SOCKET = "/run/dylan-s1-directory/inventory.sock"
PATH = "/v1/local-directory"
PAGE_SIZE = 50


class LocalConnection(HTTPConnection):
    def __init__(self, path):
        super().__init__("localhost", timeout=3)
        self.path = path

    def connect(self):
        self.sock = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
        self.sock.settimeout(self.timeout)
        self.sock.connect(self.path)


def read_directory(path=SOCKET):
    connection = LocalConnection(path)
    try:
        connection.request("GET", PATH)
        with connection.getresponse() as response:
            if response.status != 200:
                raise ValueError("名錄服務暫時無法讀取")
            data = response.read(8 * 1024**2 + 1)
    finally:
        connection.close()
    if len(data) > 8 * 1024**2:
        raise ValueError("名錄超出可顯示的容量")
    document = json.loads(data)
    if not isinstance(document, dict) or type(document.get("schema_version")) is not int or document["schema_version"] != 1:
        raise ValueError("名錄資料版本不支援")
    result = {}
    for key in ("users", "devices"):
        rows = document.get(key)
        if not isinstance(rows, list):
            raise ValueError("名錄缺少必要資料")
        result[key] = [row for row in rows if isinstance(row, dict)]
    return result


def timestamp(value):
    if type(value) in (float, int):
        try:
            return datetime.fromtimestamp(value).strftime("%Y-%m-%d %H:%M")
        except (OSError, OverflowError, ValueError):
            pass
    return "—"


def text(value, fallback="—"):
    return value if isinstance(value, str) and value else fallback


def directory_rows(kind, entries):
    config = {"qr": "QR 碼", "invite": "邀請", "password": "存取碼"}
    rows = []
    for entry in entries:
        name = text(entry.get("name"), "未命名")
        row_id = text(entry.get("id"))
        if kind == "users":
            online = entry.get("online")
            status = "上線" if online is True else "離線" if online is False else "未知"
            row = (name, row_id, status, text(entry.get("device")), timestamp(entry.get("last_seen")))
        else:
            admin = entry.get("admin")
            role = "管理者" if admin is True else "一般裝置" if admin is False else "未知"
            via = text(entry.get("via"))
            row = (name, row_id, role, config.get(via, via),
                   timestamp(entry.get("created")), timestamp(entry.get("last_seen")))
        rows.append(row)
    return sorted(rows, key=lambda row: (row[0].casefold(), row[1]))


def search_page(rows, query, page, size=PAGE_SIZE):
    terms = query.casefold().split()
    matching = [row for row in rows if all(term in " ".join(row).casefold() for term in terms)]
    count = len(matching)
    pages = max(1, (count + size - 1) // size)
    page = min(max(page, 0), pages - 1)
    start = page * size
    return matching[start:start + size], count, page, pages
