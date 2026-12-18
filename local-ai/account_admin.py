"""S1 本機主機管理程式（帳號／裝置／邀請／招募／設定／紀錄）——只走 Unix socket，不對外開 HTTP。

母規格 交接/DYLAN_ACCOUNT_REGISTRATION.md「主機管理端」：
- 獨立程式；管理頁只由主機本機管理入口開啟，操作需要本機系統管理權限。
- 公開 gateway、公開 HTTPS、一般 App API 都不路由到這裡（server.py 沒有任何管理路由）。
- 權限：socket 檔 0600，連線端 UID 預設只允許 root（不自動含服務帳號；要用其他帳號
  請設 DYLAN_ACCOUNT_ADMIN_ALLOW_UIDS=uid1,uid2）。HTTP 只回 JSON，不回憑證、不回聊天內容。
- 操作全部寫 dylan_accounts.audit（actor＝本機使用者、target、result；不含秘密）。

用法：
    DYLAN_ACCOUNT_PG_URL=... python3 account_admin.py --socket /run/dylan-s1/account-admin.sock
    curl --unix-socket /run/dylan-s1/account-admin.sock http://localhost/v1/admin/settings

管理頁：GET /（瀏覽器用；需透過本機 Unix socket 轉送，如 socat TCP-LISTEN:8888,fork UNIX-CONNECT:<socket>）
路由（全部 /v1/admin/*）：
    GET  /v1/admin/people?query=&limit=
    GET  /v1/admin/people/<uuid>            （含裝置、未接受邀請）
    POST /v1/admin/people/<uuid>/disable    ↓停用（立即擋登入／聊天憑證）
    POST /v1/admin/people/<uuid>/enable
    POST /v1/admin/people/<uuid>/revoke-devices   （全部裝置＋永久撤銷舊 X-Contact-Token）
    GET  /v1/admin/devices?person=
    POST /v1/admin/devices/<uuid>/revoke
    GET  /v1/admin/invites?person=
    POST /v1/admin/invites/<hex>/revoke
    GET  /v1/admin/campaigns
    POST /v1/admin/campaigns               {"label": "…"}（id 就是招募連結代碼；GET 另含去識別統計 joins／by_age）
    POST /v1/admin/campaigns/<uuid>/close
    GET  /v1/admin/settings
    POST /v1/admin/settings                {"issuing": true, "min_age": 13, "invite_ttl_sec": 604800,
                                            "device_limit": 10, "audit_retention_days": 365}
    GET  /v1/admin/audit?limit=&person=
    POST /v1/admin/audit/prune            依 settings.audit_retention_days 清舊紀錄
"""
import argparse
import json
import os
import pwd
import re
import socket
import socketserver
import struct
import sys
from pathlib import Path
from http.server import BaseHTTPRequestHandler
from urllib.parse import parse_qs, urlsplit

try:
    import psycopg
except ImportError:  # pragma: no cover
    psycopg = None

MAX_BODY = 65536
UUID_RE = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
HEX64_RE = re.compile(r"^[0-9a-f]{64}$")
INT_RANGES = {"min_age": (13, 120), "invite_ttl_sec": (60, 2592000), "device_limit": (1, 100),
              "audit_retention_days": (1, 3650)}


class AdminError(Exception):
    def __init__(self, code, msg):
        super().__init__(msg)
        self.code = code
        self.msg = msg


def _dsn_from_env():
    # 與 account_api 相同：沒設 DYLAN_ACCOUNT_PG_URL 就沿用 S1 服務環境的 DYLAN_TALK_PG。
    dsn = os.environ.get("DYLAN_ACCOUNT_PG_URL") or os.environ.get("DYLAN_TALK_PG") or None
    if not dsn:
        user, db, pw = (os.environ.get(k) for k in ("PG_USER", "PG_DB", "PG_PASSWORD"))
        if user and db and pw:
            dsn = f"host=127.0.0.1 dbname={db} user={user} password={pw}"
    return dsn


class AdminStore:
    """管理操作（單一 DB 連線 per 呼叫；所有變更寫 audit）。"""

    def __init__(self, dsn=None):
        self._dsn = dsn or _dsn_from_env()

    @property
    def available(self):
        return bool(self._dsn) and psycopg is not None

    def _connect(self):
        if not self.available:
            raise AdminError(503, "帳號資料層尚未接線")
        try:
            return psycopg.connect(self._dsn, connect_timeout=5)
        except psycopg.Error:
            raise AdminError(503, "帳號資料層無法使用")

    def _read(self, sql, params=()):
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                cur.execute(sql, params)
                return cur.fetchall()
        except psycopg.Error:
            raise AdminError(500, "查詢失敗")
        finally:
            conn.close()

    def _tx(self, fn):
        conn = self._connect()
        try:
            with conn.transaction():
                with conn.cursor() as cur:
                    return fn(conn, cur)
        except AdminError:
            raise
        except psycopg.Error as e:
            if getattr(e, "sqlstate", None) == "23514":
                raise AdminError(400, "設定值超出允許範圍")
            raise AdminError(500, "管理操作失敗")
        finally:
            conn.close()

    @staticmethod
    def _audit(cur, actor, event, person_id=None, target=None, result=None):
        cur.execute(
            "INSERT INTO dylan_accounts.audit (person_id, event, actor, target, result) "
            "VALUES (%s, %s, %s, %s, %s::jsonb)",
            (person_id, event, actor, target, json.dumps(result or {}, ensure_ascii=False)))

    @staticmethod
    def _uuid(value, name="ID"):
        value = str(value or "")
        if not UUID_RE.match(value):
            raise AdminError(400, f"{name} 格式不對")
        return value

    # ---------- 人員 ----------
    _PERSON_COLS = (
        "p.id::text, p.contact_id, p.created_at, p.disabled_at, p.age_band, p.age_confirmed_at, "
        "t.profile->>'name' AS name, t.profile->>'uid' AS uid, "
        "(SELECT count(*) FROM dylan_accounts.devices d WHERE d.person_id = p.id AND d.revoked_at IS NULL), "
        "(SELECT count(*) FROM dylan_accounts.devices d WHERE d.person_id = p.id)")

    @staticmethod
    def _person_dict(row):
        return {"id": row[0], "contact": row[1], "created": row[2].isoformat(), "disabled": row[3].isoformat() if row[3] else None,
                "age_band": row[4], "age_confirmed": row[5].isoformat() if row[5] else None,
                "name": row[6], "uid": row[7], "active_devices": row[8], "total_devices": row[9]}

    def list_people(self, query="", limit=50, offset=0):
        q = str(query or "").strip()[:64]
        try:
            limit = max(1, min(int(limit or 50), 200))
            offset = max(0, int(offset or 0))
        except (TypeError, ValueError):
            raise AdminError(400, "參數格式不對")
        sql = (f"SELECT {self._PERSON_COLS} FROM dylan_accounts.people p "
               "LEFT JOIN talk_contact_profiles t ON t.id = p.contact_id ")
        params = []
        if q:
            sql += ("WHERE p.id::text LIKE %s OR p.contact_id LIKE %s OR t.profile->>'name' ILIKE %s "
                    "OR t.profile->>'uid' = %s ")
            params = [q + "%", q + "%", "%" + q + "%", q]
        sql += "ORDER BY p.created_at DESC, p.id LIMIT %s OFFSET %s"
        rows = self._read(sql, params + [limit, offset])
        return {"people": [self._person_dict(r) for r in rows], "limit": limit, "offset": offset}

    def get_person(self, person_id):
        pid = self._uuid(person_id, "人員 ID")
        rows = self._read(
            f"SELECT {self._PERSON_COLS} FROM dylan_accounts.people p "
            "LEFT JOIN talk_contact_profiles t ON t.id = p.contact_id WHERE p.id = %s", (pid,))
        if not rows:
            raise AdminError(404, "沒有這個人員")
        out = self._person_dict(rows[0])
        out["devices"] = self.list_devices(pid)
        out["invites"] = self.list_invites(pid)
        out["audit"] = self.list_audit(50, pid)
        return out

    def set_person_disabled(self, person_id, disabled, actor):
        pid = self._uuid(person_id, "人員 ID")
        disabled = bool(disabled)

        def tx(conn, cur):
            if disabled:
                cur.execute("UPDATE dylan_accounts.people SET disabled_at = clock_timestamp() "
                            "WHERE id = %s AND disabled_at IS NULL RETURNING id", (pid,))
            else:
                cur.execute("UPDATE dylan_accounts.people SET disabled_at = NULL "
                            "WHERE id = %s AND disabled_at IS NOT NULL RETURNING id", (pid,))
            if cur.fetchone() is None:
                exists = cur.execute("SELECT 1 FROM dylan_accounts.people WHERE id = %s", (pid,)).fetchone()
                if exists is None:
                    raise AdminError(404, "沒有這個人員")
                return {"ok": True, "disabled": disabled, "changed": False}
            self._audit(cur, actor, "admin_person_disabled" if disabled else "admin_person_enabled",
                        pid, pid, {"disabled": disabled})
            return {"ok": True, "disabled": disabled, "changed": True}

        return self._tx(tx)

    # ---------- 裝置 ----------
    def list_devices(self, person_id=None):
        sql = ("SELECT d.id::text, d.person_id::text, d.bound_at, d.revoked_at, p.contact_id, "
               "d.platform, d.name, d.last_used_at "
               "FROM dylan_accounts.devices d JOIN dylan_accounts.people p ON p.id = d.person_id ")
        params = ()
        if person_id:
            sql += "WHERE d.person_id = %s "
            params = (self._uuid(person_id, "人員 ID"),)
        sql += "ORDER BY d.bound_at DESC, d.id"
        rows = self._read(sql, params)
        return [{"id": r[0], "person": r[1], "bound": r[2].isoformat(),
                 "revoked": r[3].isoformat() if r[3] else None, "active": r[3] is None,
                 "contact": r[4], "platform": r[5], "name": r[6],
                 "last_used": r[7].isoformat() if r[7] else None} for r in rows]

    def revoke_device(self, device_id, actor):
        did = self._uuid(device_id, "裝置 ID")

        def tx(conn, cur):
            cur.execute("UPDATE dylan_accounts.devices SET revoked_at = clock_timestamp() "
                        "WHERE id = %s AND revoked_at IS NULL RETURNING person_id", (did,))
            row = cur.fetchone()
            if row is None:
                exists = cur.execute("SELECT 1 FROM dylan_accounts.devices WHERE id = %s", (did,)).fetchone()
                if exists is None:
                    raise AdminError(404, "沒有這台裝置")
                return {"ok": True, "changed": False}
            self._audit(cur, actor, "admin_device_revoked", str(row[0]), did, {"revoked": True})
            return {"ok": True, "changed": True}

        return self._tx(tx)

    def revoke_person_devices(self, person_id, actor):
        pid = self._uuid(person_id, "人員 ID")

        def tx(conn, cur):
            if cur.execute("SELECT 1 FROM dylan_accounts.people WHERE id = %s", (pid,)).fetchone() is None:
                raise AdminError(404, "沒有這個人員")
            cur.execute("UPDATE dylan_accounts.devices SET revoked_at = clock_timestamp() "
                        "WHERE person_id = %s AND revoked_at IS NULL", (pid,))
            n = cur.rowcount
            # 「撤銷全部裝置」也永久停用舊 X-Contact-Token（撤銷單台無法分辨舊 token 是哪台）。
            cur.execute("SELECT t.profile ? 'hash' FROM talk_contact_profiles t "
                        "JOIN dylan_accounts.people p ON p.contact_id = t.id WHERE p.id = %s", (pid,))
            row = cur.fetchone()
            legacy = bool(row and row[0])
            if legacy:
                cur.execute("UPDATE dylan_accounts.people SET legacy_revoked_at = COALESCE("
                            "legacy_revoked_at, clock_timestamp()) WHERE id = %s", (pid,))
            if n or legacy:
                self._audit(cur, actor, "admin_person_devices_revoked", pid, pid,
                            {"revoked": n, "legacy_token_revoked": legacy})
            return {"ok": True, "revoked": n, "legacy_token_revoked": legacy}

        return self._tx(tx)

    # ---------- 邀請（friend 票據；只回摘要，不回代碼） ----------
    def list_invites(self, person_id=None, include_finished=False):
        sql = ("SELECT encode(t.digest, 'hex'), t.person_id::text, p.contact_id, t.issued_at, t.expires_at, "
               "t.consumed_at, t.revoked_at, CASE WHEN t.consumed_at IS NOT NULL THEN 'consumed' "
               "WHEN t.revoked_at IS NOT NULL THEN 'revoked' "
               "WHEN t.expires_at <= clock_timestamp() THEN 'expired' ELSE 'active' END "
               "FROM dylan_accounts.tickets t "
               "JOIN dylan_accounts.people p ON p.id = t.person_id WHERE t.purpose = 'friend' ")
        params = []
        if person_id:
            sql += "AND t.person_id = %s "
            params.append(self._uuid(person_id, "人員 ID"))
        if not include_finished:
            sql += "AND t.consumed_at IS NULL AND t.revoked_at IS NULL AND t.expires_at > clock_timestamp() "
        sql += "ORDER BY t.issued_at DESC LIMIT 200"
        rows = self._read(sql, tuple(params))
        return [{"id": r[0], "person": r[1], "contact": r[2], "issued": r[3].isoformat(),
                 "expires": r[4].isoformat(), "consumed": r[5].isoformat() if r[5] else None,
                 "revoked": r[6].isoformat() if r[6] else None, "state": r[7]} for r in rows]

    def revoke_invite(self, digest_hex, actor):
        value = str(digest_hex or "").lower()
        if not HEX64_RE.match(value):
            raise AdminError(400, "邀請 ID 格式不對")

        def tx(conn, cur):
            cur.execute("UPDATE dylan_accounts.tickets SET revoked_at = clock_timestamp() "
                        "WHERE digest = decode(%s, 'hex') AND purpose = 'friend' "
                        "AND consumed_at IS NULL AND revoked_at IS NULL RETURNING person_id", (value,))
            row = cur.fetchone()
            if row is None:
                exists = cur.execute("SELECT consumed_at, revoked_at FROM dylan_accounts.tickets "
                                     "WHERE digest = decode(%s, 'hex') AND purpose = 'friend'", (value,)).fetchone()
                if exists is None:
                    raise AdminError(404, "沒有這個邀請")
                raise AdminError(409, "這個邀請已使用或已撤回")
            self._audit(cur, actor, "admin_invite_revoked", str(row[0]), value[:16], {"revoked": True})
            return {"ok": True}

        return self._tx(tx)

    # ---------- 招募 campaigns ----------
    def list_campaigns(self):
        """招募清單＋去識別加入統計（只計數、按年齡區間；不回任何人員 ID／聯絡人）。"""
        rows = self._read(
            "SELECT c.id::text, c.label, c.closed_at, c.created_at, "
            "COALESCE(j.total, 0), COALESCE(j.teens, 0), COALESCE(j.adults, 0) "
            "FROM dylan_accounts.campaigns c LEFT JOIN ("
            "SELECT campaign_id, count(*) AS total, "
            "count(*) FILTER (WHERE age_band = '13-17') AS teens, "
            "count(*) FILTER (WHERE age_band = '18+') AS adults "
            "FROM dylan_accounts.people WHERE campaign_id IS NOT NULL GROUP BY campaign_id"
            ") j ON j.campaign_id = c.id ORDER BY c.created_at DESC, c.id")
        return [{"id": r[0], "label": r[1], "closed": r[2].isoformat() if r[2] else None,
                 "created": r[3].isoformat(), "joins": r[4],
                 "by_age": {"13-17": r[5], "18+": r[6]}} for r in rows]

    def create_campaign(self, label, actor):
        label = str(label or "").strip()
        if not 1 <= len(label) <= 80:
            raise AdminError(400, "名稱長度要在 1–80 字")

        def tx(conn, cur):
            cur.execute("INSERT INTO dylan_accounts.campaigns (label) VALUES (%s) "
                        "RETURNING id::text, created_at", (label,))
            cid, created = cur.fetchone()
            self._audit(cur, actor, "admin_campaign_created", None, cid, {"label": label})
            return {"id": cid, "label": label, "closed": None, "created": created.isoformat()}

        return self._tx(tx)

    def close_campaign(self, campaign_id, actor):
        cid = self._uuid(campaign_id, "招募 ID")

        def tx(conn, cur):
            cur.execute("UPDATE dylan_accounts.campaigns SET closed_at = clock_timestamp() "
                        "WHERE id = %s AND closed_at IS NULL RETURNING id::text", (cid,))
            if cur.fetchone() is None:
                if cur.execute("SELECT 1 FROM dylan_accounts.campaigns WHERE id = %s", (cid,)).fetchone() is None:
                    raise AdminError(404, "沒有這個招募")
                return {"ok": True, "changed": False}
            self._audit(cur, actor, "admin_campaign_closed", None, cid, {"closed": True})
            return {"ok": True, "changed": True}

        return self._tx(tx)

    # ---------- 設定 ----------
    def get_settings(self):
        rows = self._read("SELECT issuing, min_age, invite_ttl_sec, device_limit, audit_retention_days "
                          "FROM dylan_accounts.settings WHERE version = 1")
        if not rows:
            raise AdminError(503, "帳號資料層尚未就緒")
        r = rows[0]
        return {"issuing": r[0], "min_age": r[1], "invite_ttl_sec": r[2], "device_limit": r[3],
                "audit_retention_days": r[4]}

    def update_settings(self, patch, actor):
        if not isinstance(patch, dict) or not patch:
            raise AdminError(400, "要帶要改的設定")
        unknown = set(patch) - ({"issuing"} | set(INT_RANGES))
        if unknown:
            raise AdminError(400, "不認得的設定：" + "、".join(sorted(unknown)))
        clean = {}
        if "issuing" in patch:
            if type(patch["issuing"]) is not bool:
                raise AdminError(400, "issuing 要是 true/false")
            clean["issuing"] = patch["issuing"]
        for key, (lo, hi) in INT_RANGES.items():
            if key in patch:
                value = patch[key]
                if type(value) is not int or not lo <= value <= hi:
                    raise AdminError(400, f"{key} 要在 {lo}–{hi}")
                clean[key] = value

        def tx(conn, cur):
            cur.execute("SELECT issuing, min_age, invite_ttl_sec, device_limit, audit_retention_days "
                        "FROM dylan_accounts.settings WHERE version = 1 FOR UPDATE")
            row = cur.fetchone()
            if row is None:
                raise AdminError(503, "帳號資料層尚未就緒")
            before = {"issuing": row[0], "min_age": row[1], "invite_ttl_sec": row[2], "device_limit": row[3],
                      "audit_retention_days": row[4]}
            after = {**before, **clean}
            cur.execute("UPDATE dylan_accounts.settings SET issuing = %s, min_age = %s, "
                        "invite_ttl_sec = %s, device_limit = %s, audit_retention_days = %s WHERE version = 1",
                        (after["issuing"], after["min_age"], after["invite_ttl_sec"], after["device_limit"],
                         after["audit_retention_days"]))
            changed = {k: {"from": before[k], "to": after[k]} for k in clean if before[k] != after[k]}
            if changed:
                self._audit(cur, actor, "admin_settings_updated", None, "settings", changed)
            return {"ok": True, "settings": after, "changed": sorted(changed)}

        return self._tx(tx)

    # ---------- 紀錄 ----------
    def prune_audit(self, actor):
        """依 settings.audit_retention_days 清掉太舊的操作紀錄；本身留一筆 admin_audit_pruned。"""
        def tx(conn, cur):
            cur.execute("SELECT audit_retention_days FROM dylan_accounts.settings WHERE version = 1 FOR SHARE")
            row = cur.fetchone()
            if row is None:
                raise AdminError(503, "帳號資料層尚未就緒")
            days = int(row[0])
            cur.execute("DELETE FROM dylan_accounts.audit WHERE happened_at < "
                        "clock_timestamp() - make_interval(days => %s)", (days,))
            deleted = cur.rowcount
            self._audit(cur, actor, "admin_audit_pruned", None, "audit",
                        {"deleted": deleted, "retention_days": days})
            return {"ok": True, "deleted": deleted, "retention_days": days}

        return self._tx(tx)

    # ---------- 紀錄 ----------
    def list_audit(self, limit=100, person_id=None, before=None):
        try:
            limit = max(1, min(int(limit or 100), 500))
        except (TypeError, ValueError):
            raise AdminError(400, "參數格式不對")
        sql = ("SELECT sequence, happened_at, person_id::text, event, actor, target, result "
               "FROM dylan_accounts.audit ")
        params = []
        where = []
        if person_id:
            where.append("person_id = %s")
            params.append(self._uuid(person_id, "人員 ID"))
        if before:
            try:
                where.append("sequence < %s")
                params.append(int(before))
            except (TypeError, ValueError):
                raise AdminError(400, "參數格式不對")
        if where:
            sql += "WHERE " + " AND ".join(where) + " "
        sql += "ORDER BY sequence DESC LIMIT %s"
        rows = self._read(sql, tuple(params) + (limit,))
        return [{"sequence": r[0], "at": r[1].isoformat(), "person": r[2], "event": r[3],
                 "actor": r[4], "target": r[5], "result": r[6]} for r in rows]


class AdminHandler(BaseHTTPRequestHandler):
    server_version = "DylanAccountAdmin/1"
    protocol_version = "HTTP/1.1"

    def log_message(self, format, *args):   # noqa: A002 — 不寫 query/body（可能有 ID）
        sys.stderr.write("admin: %s %s %s\n" % (self.command, urlsplit(self.path).path,
                                                (args[1] if len(args) > 1 else "")))

    def address_string(self):
        return "local"

    def _peer_uid(self):
        creds = self.connection.getsockopt(socket.SOL_SOCKET, socket.SO_PEERCRED, struct.calcsize("3i"))
        _pid, uid, _gid = struct.unpack("3i", creds)
        return uid

    def _allowed(self):
        return self._peer_uid() in self.server.allowed_uids

    def _actor(self):
        try:
            return pwd.getpwuid(self._peer_uid()).pw_name
        except KeyError:
            return f"uid:{self._peer_uid()}"

    def _json(self, code, obj):
        data = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def _html(self, body, code=200):
        data = body.encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Frame-Options", "DENY")
        self.end_headers()
        self.wfile.write(data)

    def _body(self):
        try:
            length = int(self.headers.get("Content-Length") or 0)
        except ValueError:
            raise AdminError(400, "格式不對")
        if length < 0 or length > MAX_BODY:
            raise AdminError(400, "格式不對")
        raw = self.rfile.read(length) if length else b"{}"
        try:
            data = json.loads(raw.decode("utf-8") or "{}")
        except (ValueError, UnicodeDecodeError):
            raise AdminError(400, "格式不對")
        if not isinstance(data, dict):
            raise AdminError(400, "格式不對")
        return data

    def _handle(self, method):
        if not self._allowed():
            return self._json(403, {"error": "需要本機系統管理權限"})
        u = urlsplit(self.path)
        parts = [p for p in u.path.split("/") if p]
        q = parse_qs(u.query)
        if method == "GET" and u.path in ("/", "/index.html"):
            try:
                page = Path(__file__).with_name("admin").joinpath("account-admin.html").read_text(encoding="utf-8")
            except OSError:
                return self._json(503, {"error": "管理頁檔案不存在"})
            return self._html(page)
        if parts[:2] != ["v1", "admin"]:
            return self._json(404, {"error": "not found"})
        store = self.server.store
        actor = self._actor()
        one = lambda k, d=None: (q.get(k) or [d])[0]   # noqa: E731
        try:
            if method == "GET":
                if parts == ["v1", "admin", "people"]:
                    return self._json(200, store.list_people(one("query", ""), one("limit", 50), one("offset", 0)))
                if len(parts) == 4 and parts[2] == "people":
                    return self._json(200, store.get_person(parts[3]))
                if parts == ["v1", "admin", "devices"]:
                    return self._json(200, {"devices": store.list_devices(one("person"))})
                if parts == ["v1", "admin", "invites"]:
                    rows = store.list_invites(one("person"), one("all", "") == "1")
                    return self._json(200, {"invites": rows})
                if parts == ["v1", "admin", "campaigns"]:
                    return self._json(200, {"campaigns": store.list_campaigns()})
                if parts == ["v1", "admin", "settings"]:
                    return self._json(200, {"settings": store.get_settings()})
                if parts == ["v1", "admin", "audit"]:
                    return self._json(200, {"audit": store.list_audit(one("limit", 100), one("person"), one("before"))})
                return self._json(404, {"error": "not found"})
            if method == "POST":
                body = self._body()
                if len(parts) == 5 and parts[2] == "people" and parts[4] in ("disable", "enable"):
                    return self._json(200, store.set_person_disabled(parts[3], parts[4] == "disable", actor))
                if len(parts) == 5 and parts[2] == "people" and parts[4] == "revoke-devices":
                    return self._json(200, store.revoke_person_devices(parts[3], actor))
                if len(parts) == 5 and parts[2] == "devices" and parts[4] == "revoke":
                    return self._json(200, store.revoke_device(parts[3], actor))
                if len(parts) == 5 and parts[2] == "invites" and parts[4] == "revoke":
                    return self._json(200, store.revoke_invite(parts[3], actor))
                if parts == ["v1", "admin", "campaigns"]:
                    return self._json(200, store.create_campaign(body.get("label"), actor))
                if len(parts) == 5 and parts[2] == "campaigns" and parts[4] == "close":
                    return self._json(200, store.close_campaign(parts[3], actor))
                if parts == ["v1", "admin", "settings"]:
                    return self._json(200, store.update_settings(body, actor))
                if parts == ["v1", "admin", "audit", "prune"]:
                    return self._json(200, store.prune_audit(actor))
                return self._json(404, {"error": "not found"})
            return self._json(405, {"error": "method not allowed"})
        except AdminError as e:
            return self._json(e.code, {"error": e.msg})

    def do_GET(self):   # noqa: N802
        self._handle("GET")

    def do_POST(self):  # noqa: N802
        self._handle("POST")


class AdminServer(socketserver.ThreadingUnixStreamServer):
    daemon_threads = True
    allow_reuse_address = True

    def __init__(self, socket_path, store, allowed_uids=None):
        self.store = store
        # 預設只允許 root（本機系統管理權限）。服務帳號（應用程式）不自動有管理權：
        # 要用非 root 管理員請在 serve() 傳 allowed_uids 或設 DYLAN_ACCOUNT_ADMIN_ALLOW_UIDS。
        self.allowed_uids = set(allowed_uids) if allowed_uids else {0}
        if os.path.exists(socket_path):
            os.unlink(socket_path)   # 只能由自己清（socket 在 0700 目錄）
        super().__init__(socket_path, AdminHandler)
        os.chmod(socket_path, 0o600)

    def handle_error(self, request, client_address):
        pass   # 不印 traceback 到終端（可能含內部路徑）


def serve(socket_path, store=None, allowed_uids=None):
    store = store or AdminStore()
    if not store.available:
        raise SystemExit("帳號資料層尚未接線（需要 DYLAN_ACCOUNT_PG_URL 或 PG_USER／PG_DB／PG_PASSWORD）")
    extra = os.environ.get("DYLAN_ACCOUNT_ADMIN_ALLOW_UIDS", "")
    allow = {0}
    for piece in extra.split(","):
        piece = piece.strip()
        if piece.isdigit():
            allow.add(int(piece))
    if allowed_uids:
        allow |= set(allowed_uids)
    return AdminServer(socket_path, store, allow)


def main(argv=None):
    ap = argparse.ArgumentParser(description="S1 本機帳號管理程式（Unix socket）")
    ap.add_argument("--socket", default=os.environ.get("DYLAN_ACCOUNT_ADMIN_SOCKET", ""),
                    help="Unix socket 路徑（或設 DYLAN_ACCOUNT_ADMIN_SOCKET）")
    args = ap.parse_args(argv)
    if not args.socket:
        raise SystemExit("要指定 --socket <path>（或 DYLAN_ACCOUNT_ADMIN_SOCKET）")
    server = serve(args.socket)
    sys.stderr.write("account_admin listening on unix:%s (mode 0600)\n" % args.socket)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
