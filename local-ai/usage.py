"""Local model usage. Stores counters and attribution, never model inputs or replies."""
from contextlib import closing
from contextvars import ContextVar
import os
import sqlite3
import time
import uuid

CURRENT = ContextVar("model_usage", default=None)
FEATURES = {"report", "nutrition", "ai_api"}
TOTALS = """COUNT(*) AS calls,
            COALESCE(SUM(input_tokens), 0) AS input_tokens,
            COALESCE(SUM(output_tokens), 0) AS output_tokens,
            SUM(quality = 'estimated') AS estimated,
            SUM(quality = 'unknown') AS unknown,
            SUM(status != 'ok') AS failed"""


class Usage:
    def __init__(self, path):
        self.path = path
        try:
            fd = os.open(path, os.O_CREAT | os.O_RDONLY, 0o600)
            os.close(fd)
            with self.connect() as db, db:
                db.executescript("""
                    CREATE TABLE IF NOT EXISTS people (
                        id TEXT PRIMARY KEY, name TEXT NOT NULL
                    );
                    CREATE TABLE IF NOT EXISTS assignments (
                        device TEXT PRIMARY KEY, person TEXT NOT NULL REFERENCES people(id)
                    );
                    CREATE TABLE IF NOT EXISTS events (
                        id INTEGER PRIMARY KEY, at INTEGER NOT NULL, operation TEXT NOT NULL,
                        feature TEXT NOT NULL, device TEXT NOT NULL, subject TEXT NOT NULL,
                        model TEXT NOT NULL, input_tokens INTEGER, output_tokens INTEGER,
                        quality TEXT NOT NULL, status TEXT NOT NULL
                    );
                    CREATE INDEX IF NOT EXISTS event_date ON events(at);
                    CREATE INDEX IF NOT EXISTS event_operation ON events(operation);
                """)
            self.available = True
        except (OSError, sqlite3.Error):
            self.available = False

    def connect(self):
        db = sqlite3.connect(self.path, timeout=2)
        db.row_factory = sqlite3.Row
        return closing(db)

    def subject(self, device):
        if device == "main":
            return "shared"
        if self.available:
            with self.connect() as db:
                row = db.execute("SELECT person FROM assignments WHERE device = ?", (device,)).fetchone()
                if row:
                    return row["person"]
        return "device:" + device

    def assign(self, device, person=None, name=None):
        with self.connect() as db, db:
            if name is not None:
                if not isinstance(name, str) or not (1 <= len(name.strip()) <= 60):
                    raise ValueError("使用者名稱須為 1 至 60 字")
                if person is not None:
                    raise ValueError("請選擇現有使用者或輸入新名稱")
                person = uuid.uuid4().hex
                db.execute("INSERT INTO people VALUES (?, ?)", (person, name.strip()))
            if person is None:
                db.execute("DELETE FROM assignments WHERE device = ?", (device,))
            else:
                if not isinstance(person, str) or not db.execute("SELECT 1 FROM people WHERE id = ?", (person,)).fetchone():
                    raise ValueError("找不到使用者")
                db.execute("INSERT OR REPLACE INTO assignments VALUES (?, ?)", (device, person))

    def directory(self):
        with self.connect() as db:
            people = [dict(row) for row in db.execute("SELECT * FROM people ORDER BY name, id")]
            assignments = {row["device"]: row["person"] for row in db.execute("SELECT * FROM assignments")}
        return {"people": people, "assignments": assignments}

    def record(self, context, model, counts, status):
        if not self.available or not context:
            return
        operation, feature, device, subject = context
        input_tokens, output_tokens, quality = counts
        with self.connect() as db, db:
            db.execute("""
                INSERT INTO events(at, operation, feature, device, subject, model, input_tokens, output_tokens, quality, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, (int(time.time()), operation, feature, device, subject, model, input_tokens, output_tokens, quality, status))

    def summary(self, start, end, subject=None, feature=None, page=0, totals_only=False):
        if not 0 <= start < end <= start + 32 * 86400 or not 0 <= page <= 1000:
            raise ValueError("用量查詢範圍無效")
        clauses, params = ["at >= ?", "at < ?"], [start, end]
        if subject:
            clauses.append("subject = ?")
            params.append(subject)
        if feature:
            if feature not in FEATURES:
                raise ValueError("未知功能")
            clauses.append("feature = ?")
            params.append(feature)
        where = " AND ".join(clauses)
        with self.connect() as db:
            total = dict(db.execute(f"SELECT {TOTALS} FROM events WHERE {where}", params).fetchone())
            for key in ("estimated", "unknown", "failed"):
                total[key] = total[key] or 0
            if totals_only:
                return total
            subjects = [row["subject"] for row in db.execute(
                "SELECT DISTINCT subject FROM events WHERE at >= ? AND at < ? ORDER BY subject", (start, end)
            )]
            rows = db.execute(f"""
                SELECT operation AS id, feature, subject, MIN(at) AS at, {TOTALS}
                FROM events WHERE {where} GROUP BY operation, feature, subject
                ORDER BY MIN(at) DESC, operation DESC LIMIT 26 OFFSET ?
            """, (*params, page * 25)).fetchall()
        return {"total": total, "subjects": subjects, "operations": [dict(row) for row in rows[:25]], "has_more": len(rows) > 25}

    def users(self, start, end, devices, contacts):
        if not 0 <= start < end <= start + 32 * 86400:
            raise ValueError("用量查詢範圍無效")
        with self.connect() as db:
            db.execute("BEGIN")
            people = {row["id"]: row["name"] for row in db.execute("SELECT * FROM people")}
            assignments = {row["device"]: row["person"] for row in db.execute("SELECT * FROM assignments")}
            totals = {row["subject"]: dict(row) for row in db.execute(
                f"SELECT subject, {TOTALS} FROM events WHERE at >= ? AND at < ? GROUP BY subject", (start, end)
            )}

        users = {}

        def row(subject, name, tracked):
            if subject not in users:
                users[subject] = {"id": subject, "name": name, "tracks_usage": tracked, "devices": [],
                                  "availability": "untracked", "last_seen": None, "calls": set(), "chats": set()}
            return users[subject]

        for subject, name in people.items():
            row(subject, name, True)
        for device in devices:
            device_id = device["id"]
            subject = assignments.get(device_id, "device:" + device_id)
            user = row(subject, device["name"], True)
            user["devices"].append({"id": device_id, "name": device["name"]})
        for contact in contacts:
            device_id = contact["device"]
            # A shared access code cannot identify the individual using it.
            if device_id and device_id != "main":
                subject = assignments.get(device_id, "device:" + device_id)
                user = row(subject, contact["name"], True)
            else:
                user = row("talk:" + contact["id"], contact["name"], False)
            if contact["online"]:
                user["availability"] = "online"
            elif user["availability"] == "untracked":
                user["availability"] = "offline"
            if contact["last_seen"] is not None:
                user["last_seen"] = max(user["last_seen"] or 0, contact["last_seen"])
            user["calls"].update(contact["call_rooms"])
            if contact["chat_room"]:
                user["chats"].add(contact["chat_room"])
        for subject in totals:
            if subject == "shared":
                row(subject, "共用／未歸屬", True)
            elif subject not in users:
                row(subject, "未歸屬裝置 " + subject.removeprefix("device:"), True)

        empty = dict(calls=0, input_tokens=0, output_tokens=0, estimated=0, unknown=0, failed=0)
        for subject, user in users.items():
            user["calls"] = len(user["calls"])
            user["chats"] = len(user["chats"])
            user["usage"] = {key: totals.get(subject, empty)[key] for key in empty} if user["tracks_usage"] else None
            if subject.startswith("device:") and not user["devices"]:
                user["tracks_usage"] = subject in totals
                if not user["tracks_usage"]:
                    user["usage"] = None
        priority = {"online": 0, "offline": 1, "untracked": 2}
        return {"users": sorted(users.values(), key=lambda user: (
            priority[user["availability"]], user["name"].casefold(), user["id"]
        ))}

    def detail(self, operation):
        with self.connect() as db:
            rows = db.execute("""
                SELECT id, at, model, input_tokens, output_tokens, quality, status
                FROM events WHERE operation = ? ORDER BY id
            """, (operation,))
            return {"events": [dict(row) for row in rows]}
