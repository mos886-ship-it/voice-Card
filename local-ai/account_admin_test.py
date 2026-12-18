"""S1 本機管理程式（account_admin.py，Unix socket）的測試：python3 account_admin_test.py

一次性 PostgreSQL 叢集＋暫存 socket；不碰正式資料。涵蓋：socket 權限 0600／非 /v1/admin 路
404、人員查詢／停用／恢復、裝置清單／撤銷、邀請清單／撤回、招募、設定（issuing／min_age／
invite_ttl_sec／device_limit）、audit（actor／target／不含憑證）。
"""
import hashlib
import http.client
import json
import os
import shutil
import socket
import stat
import tempfile
import threading
import unittest

import account_api as api
import account_api_test as t
import account_admin as admin


class UnixHTTPConnection(http.client.HTTPConnection):
    def __init__(self, path, timeout=5):
        super().__init__("localhost", timeout=timeout)
        self._path = path

    def connect(self):
        self.sock = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
        self.sock.settimeout(self.timeout)
        self.sock.connect(self._path)


class AdminUnixTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if not t.HAVE_PSG:
            raise unittest.SkipTest("沒有 psycopg；管理程式測試跳過")
        cls.cluster = t.TempCluster()
        cls.dsn = cls.cluster.dsn
        conn = t._pg_connect(cls.dsn)
        try:
            t._apply_accounts_schema(conn)
        finally:
            conn.close()
        cls.tmp = tempfile.mkdtemp(prefix="dylan-admin-")
        cls.socket_path = os.path.join(cls.tmp, "account-admin.sock")
        cls.store = api.AccountStore(cls.dsn)
        cls.admin_store = admin.AdminStore(cls.dsn)
        cls.server = admin.serve(cls.socket_path, cls.admin_store, allowed_uids={os.geteuid()})
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()
        cls.thread.join(timeout=5)
        shutil.rmtree(cls.tmp, ignore_errors=True)
        cls.cluster.close()

    def setUp(self):
        conn = t._pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("TRUNCATE dylan_accounts.people, dylan_accounts.passkeys, dylan_accounts.devices, "
                        "dylan_accounts.tickets, dylan_accounts.audit, dylan_accounts.campaigns, "
                        "dylan_accounts.incoming_invites, dylan_accounts.sticker_files, "
                        "dylan_accounts.sticker_packs, dylan_accounts.dm_media")
            cur.execute("DELETE FROM talk_contact_relationships")
            cur.execute("DELETE FROM talk_contact_profiles WHERE id NOT IN ('old', 'peer')")
            cur.execute("UPDATE dylan_accounts.settings SET issuing = true, min_age = 13, "
                        "invite_ttl_sec = 604800, device_limit = 10, audit_retention_days = 365 "
                        "WHERE version = 1")
            conn.commit()
        finally:
            conn.close()

    # ---- 小工具 ----
    def _call(self, path, method="GET", body=None):
        conn = UnixHTTPConnection(self.socket_path)
        try:
            headers = {}
            data = None
            if body is not None:
                data = json.dumps(body).encode("utf-8")
                headers["Content-Type"] = "application/json"
            conn.request(method, path, body=data, headers=headers)
            r = conn.getresponse()
            raw = r.read().decode("utf-8")
            try:
                return r.status, json.loads(raw)
            except ValueError:
                return r.status, raw
        finally:
            conn.close()

    def _register(self, source="10.1.0.1", cred=b"cred-1", birth=None, campaign=None, device=None):
        begin = self.store.register_begin(source)
        att = t._attestation(cred, t._TEST_PUB_COSE, begin["challenge"], count=0)
        birth = birth or t.ADULT
        return self.store.register(birth[0], birth[1], att, source, campaign=campaign, device=device)

    def _count(self, sql, params=()):
        conn = t._pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute(sql, params)
            return cur.fetchone()[0]
        finally:
            conn.close()

    # ---- 測試 ----
    def test_socket_is_private_and_unknown_paths_404(self):
        mode = stat.S_IMODE(os.stat(self.socket_path).st_mode)
        self.assertEqual(mode, 0o600)
        code, body = self._call("/v1/accounts/devices")
        self.assertEqual(code, 404)
        code, body = self._call("/v1/admin/nope")
        self.assertEqual(code, 404)

    def test_admin_page_served(self):
        conn = UnixHTTPConnection(self.socket_path)
        try:
            conn.request("GET", "/")
            r = conn.getresponse()
            page = r.read().decode("utf-8")
            self.assertEqual(r.status, 200)
            self.assertIn("text/html", r.getheader("Content-Type"))
            self.assertIn("大D 帳號管理", page)
            self.assertIn("/v1/admin/settings", page)
        finally:
            conn.close()

    def test_settings_get_and_update(self):
        code, body = self._call("/v1/admin/settings")
        self.assertEqual(code, 200)
        self.assertEqual(body["settings"], {"issuing": True, "min_age": 13,
                                            "invite_ttl_sec": 604800, "device_limit": 10,
                                            "audit_retention_days": 365})
        # 停發 → register_begin 503
        code, body = self._call("/v1/admin/settings", "POST", {"issuing": False})
        self.assertEqual(code, 200)
        self.assertFalse(body["settings"]["issuing"])
        self.assertIn("issuing", body["changed"])
        with self.assertRaises(api.AccountError) as e:
            self.store.register_begin("10.1.0.9")
        self.assertEqual(e.exception.code, 503)
        # 調高 min_age 16
        code, body = self._call("/v1/admin/settings", "POST", {"issuing": True, "min_age": 16})
        self.assertEqual(code, 200)
        self.assertEqual((body["settings"]["issuing"], body["settings"]["min_age"]), (True, 16))
        # 非法值 → 400，不改動
        for bad in ({"min_age": 12}, {"device_limit": 0}, {"invite_ttl_sec": 10},
                    {"audit_retention_days": 0}, {"audit_retention_days": 3651},
                    {"issuing": "yes"}, {"unknown": 1}, {}):
            code, body = self._call("/v1/admin/settings", "POST", bad)
            self.assertEqual(code, 400, f"應 400: {bad} -> {body}")
        code, body = self._call("/v1/admin/settings")
        self.assertEqual(body["settings"]["min_age"], 16)
        # 邀請有效期跟設定
        a = self._register(source="10.1.0.10", cred=b"cred-ttl")
        code, body = self._call("/v1/admin/settings", "POST", {"invite_ttl_sec": 120})
        self.assertEqual(code, 200)
        inv = self.store.create_invite(a["device_secret"], "10.1.0.11")
        self.assertEqual(inv["expires_in"], 120)
        # audit 有 admin_settings_updated，含 actor
        code, audit = self._call("/v1/admin/audit")
        events = [x["event"] for x in audit["audit"]]
        self.assertIn("admin_settings_updated", events)
        me = __import__("pwd").getpwuid(os.geteuid()).pw_name
        admin_rows = [x for x in audit["audit"] if x["event"].startswith("admin_")]
        self.assertTrue(admin_rows)
        self.assertTrue(all(x["actor"] == me for x in admin_rows))

    def test_people_list_detail_disable_enable(self):
        a = self._register(source="10.1.1.1", cred=b"cred-a")
        b = self._register(source="10.1.1.2", cred=b"cred-b")
        code, body = self._call("/v1/admin/people")
        self.assertEqual(code, 200)
        self.assertEqual(len(body["people"]), 2)
        row = next(x for x in body["people"] if x["contact"] == a["contact"])
        self.assertEqual(row["active_devices"], 1)
        pid = row["id"]
        # 查詢：contact 前綴
        code, body = self._call(f"/v1/admin/people?query={a['contact'][:4]}")
        self.assertEqual(code, 200)
        self.assertTrue(any(x["id"] == pid for x in body["people"]))
        # 詳情：含裝置、邀請、audit；不含憑證字串
        code, detail = self._call(f"/v1/admin/people/{pid}")
        self.assertEqual(code, 200)
        self.assertEqual(detail["contact"], a["contact"])
        self.assertEqual(len(detail["devices"]), 1)
        self.assertNotIn(a["device_secret"], json.dumps(detail))
        # 停用 → 裝置憑證立即失效（person_for_token None）；再停用 changed False；不存在 404
        code, body = self._call(f"/v1/admin/people/{pid}/disable", "POST", {})
        self.assertEqual(code, 200)
        self.assertTrue(body["disabled"])
        self.assertIsNone(self.store.person_for_token(a["device_secret"]))
        self.assertIsNotNone(self.store.person_for_token(b["device_secret"]))
        code, body = self._call(f"/v1/admin/people/{pid}/disable", "POST", {})
        self.assertEqual(code, 200)
        self.assertFalse(body["changed"])
        code, body = self._call("/v1/admin/people/00000000-0000-0000-0000-000000000000/disable",
                                "POST", {})
        self.assertEqual(code, 404)
        code, body = self._call("/v1/admin/people/not-a-uuid/disable", "POST", {})
        self.assertEqual(code, 400)
        # 恢復 → 憑證又能用
        code, body = self._call(f"/v1/admin/people/{pid}/enable", "POST", {})
        self.assertEqual(code, 200)
        self.assertIsNotNone(self.store.person_for_token(a["device_secret"]))
        events = [x["event"] for x in self._call("/v1/admin/audit?person=" + pid)[1]["audit"]]
        self.assertIn("admin_person_disabled", events)
        self.assertIn("admin_person_enabled", events)

    def test_devices_and_revoke(self):
        a = self._register(source="10.1.2.1", cred=b"cred-a",
                           device={"platform": "android", "name": "Fold5"})
        self.store.touch_device(a["device_secret"])
        code, body = self._call("/v1/admin/devices?person=" + a["contact"])
        self.assertEqual(code, 400)                       # 不是人員 UUID
        code, body = self._call("/v1/admin/people?query=" + a["contact"])
        pid = body["people"][0]["id"]
        code, body = self._call("/v1/admin/devices?person=" + pid)
        self.assertEqual(code, 200)
        self.assertEqual(len(body["devices"]), 1)
        dev_id = body["devices"][0]["id"]
        self.assertTrue(body["devices"][0]["active"])
        self.assertEqual((body["devices"][0]["platform"], body["devices"][0]["name"]),
                         ("android", "Fold5"))
        self.assertIsNotNone(body["devices"][0]["last_used"])
        code, body = self._call(f"/v1/admin/devices/{dev_id}/revoke", "POST", {})
        self.assertEqual(code, 200)
        self.assertTrue(body["changed"])
        self.assertIsNone(self.store.person_for_token(a["device_secret"]))
        code, body = self._call(f"/v1/admin/devices/{dev_id}/revoke", "POST", {})
        self.assertEqual(code, 200)
        self.assertFalse(body["changed"])
        # 全部撤銷（此測試只有一台，已撤銷 → revoked 0）
        code, body = self._call(f"/v1/admin/people/{pid}/revoke-devices", "POST", {})
        self.assertEqual(code, 200)
        self.assertEqual(body["revoked"], 0)

    def test_invites_list_and_revoke(self):
        a = self._register(source="10.1.3.1", cred=b"cred-a")
        b = self._register(source="10.1.3.2", cred=b"cred-b")
        inv = self.store.create_invite(a["device_secret"], "10.1.3.3")
        code, body = self._call("/v1/admin/invites")
        self.assertEqual(code, 200)
        self.assertEqual(len(body["invites"]), 1)
        item = body["invites"][0]
        self.assertEqual(item["state"], "active")
        self.assertEqual(item["contact"], a["contact"])
        self.assertNotIn(inv["code"], json.dumps(body))      # 不回明文代碼
        code, body = self._call(f"/v1/admin/invites/{item['id']}/revoke", "POST", {})
        self.assertEqual(code, 200)
        code, body = self._call(f"/v1/admin/invites/{item['id']}/revoke", "POST", {})
        self.assertEqual(code, 409)
        code, body = self._call("/v1/admin/invites/" + "0" * 64 + "/revoke", "POST", {})
        self.assertEqual(code, 404)
        code, body = self._call("/v1/admin/invites/not-hex/revoke", "POST", {})
        self.assertEqual(code, 400)
        # 被撤回的邀請 B 不能兌換
        with self.assertRaises(api.AccountError) as e:
            self.store.accept_invite(b["device_secret"], inv["code"])
        self.assertEqual(e.exception.code, 409)
        # audit 有 admin_invite_revoked，target 只有摘要前綴（不是邀請碼）
        audit = self._call("/v1/admin/audit")[1]["audit"]
        revoked = [x for x in audit if x["event"] == "admin_invite_revoked"]
        self.assertEqual(len(revoked), 1)
        self.assertEqual(len(revoked[0]["target"]), 16)
        self.assertNotIn(inv["code"], json.dumps(audit))

    def test_campaigns_create_list_close(self):
        code, body = self._call("/v1/admin/campaigns", "POST", {"label": "春季招募"})
        self.assertEqual(code, 200)
        cid = body["id"]
        self.assertEqual(body["label"], "春季招募")
        self.assertIn("created", body)
        code, body = self._call("/v1/admin/campaigns")
        self.assertEqual(code, 200)
        self.assertEqual(len(body["campaigns"]), 1)
        item = body["campaigns"][0]
        self.assertIsNone(item["closed"])
        self.assertEqual((item["joins"], item["by_age"]), (0, {"13-17": 0, "18+": 0}))
        # 兩個註冊（一成年、一未成年）帶招募 → 去識別統計只回數量。
        a = self._register(source="10.1.5.1", cred=b"cred-camp-a", campaign=cid)
        b = self._register(source="10.1.5.2", cred=b"cred-camp-b", birth=t.TEEN, campaign=cid)
        code, body = self._call("/v1/admin/campaigns")
        item = body["campaigns"][0]
        self.assertEqual(item["joins"], 2)
        self.assertEqual(item["by_age"], {"13-17": 1, "18+": 1})
        blob = json.dumps(body)
        self.assertNotIn(a["device_secret"], blob)
        self.assertNotIn(b["device_secret"], blob)
        self.assertNotIn(a["contact"], blob)                       # 統計不回人員／聯絡人
        # 關閉後：不能再歸因、但建立／關閉流程照舊。
        code, body = self._call(f"/v1/admin/campaigns/{cid}/close", "POST", {})
        self.assertEqual(code, 200)
        self.assertTrue(body["changed"])
        code, body = self._call("/v1/admin/campaigns")
        item = body["campaigns"][0]
        self.assertIsNotNone(item["closed"])
        self.assertEqual(item["joins"], 2)
        self._register(source="10.1.5.3", cred=b"cred-camp-c", campaign=cid)
        self.assertEqual(self._call("/v1/admin/campaigns")[1]["campaigns"][0]["joins"], 2)
        code, body = self._call(f"/v1/admin/campaigns/{cid}/close", "POST", {})
        self.assertEqual(body["changed"], False)
        code, body = self._call("/v1/admin/campaigns", "POST", {"label": "  "})
        self.assertEqual(code, 400)

    def test_revoke_all_devices_revokes_legacy_token(self):
        token = "legacy-admin-token-1"
        h = hashlib.sha256(token.encode()).hexdigest()
        conn = t._pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("INSERT INTO talk_contact_profiles (id, profile) VALUES ('legacyAdm', %s::jsonb)",
                        (json.dumps({"name": "舊人", "hash": h}),))
            conn.commit()
        finally:
            conn.close()
        begin = self.store.claim_begin(token, "10.1.6.1")
        att = t._attestation(b"cred-legacy-adm", t._TEST_PUB_COSE, begin["challenge"], count=0)
        res = self.store.claim(token, t.ADULT[0], t.ADULT[1], att, "10.1.6.2")
        self.assertEqual(res["contact"], "legacyAdm")
        self.assertTrue(self.store.legacy_active("legacyAdm"))
        pid = self._call("/v1/admin/people?query=legacyAdm")[1]["people"][0]["id"]
        code, body = self._call(f"/v1/admin/people/{pid}/revoke-devices", "POST", {})
        self.assertEqual(code, 200)
        self.assertEqual((body["revoked"], body["legacy_token_revoked"]), (1, True))
        self.assertFalse(self.store.legacy_active("legacyAdm"))     # 舊 X-Contact-Token 永久失效
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.devices "
                                     "WHERE person_id = %s::uuid AND revoked_at IS NULL", (pid,)), 0)
        # audit 有 admin_person_devices_revoked（含 legacy_token_revoked）
        audit = self._call("/v1/admin/audit?person=" + pid)[1]["audit"]
        revoked = [x for x in audit if x["event"] == "admin_person_devices_revoked"]
        self.assertEqual(len(revoked), 1)
        self.assertTrue(revoked[0]["result"]["legacy_token_revoked"])

    def test_audit_retention_prune(self):
        a = self._register(source="10.1.4.1", cred=b"cred-a")
        code, body = self._call("/v1/admin/settings", "POST", {"audit_retention_days": 30})
        self.assertEqual(code, 200)
        self.assertEqual(body["settings"]["audit_retention_days"], 30)
        # 造一筆 40 天前的舊紀錄 → prune 只刪它
        conn = t._pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event, happened_at) "
                        "SELECT id, 'old_event', clock_timestamp() - interval '40 days' "
                        "FROM dylan_accounts.people LIMIT 1")
            conn.commit()
        finally:
            conn.close()
        code, body = self._call("/v1/admin/audit/prune", "POST", {})
        self.assertEqual(code, 200)
        self.assertEqual(body["retention_days"], 30)
        self.assertGreaterEqual(body["deleted"], 1)
        events = {x["event"] for x in self._call("/v1/admin/audit?limit=500")[1]["audit"]}
        self.assertNotIn("old_event", events)
        self.assertIn("admin_audit_pruned", events)
        self.assertIn("registered", events)                  # 新的紀錄留著
        # 再 prune：沒事可刪（deleted 0）
        code, body = self._call("/v1/admin/audit/prune", "POST", {})
        self.assertEqual((code, body["deleted"]), (200, 0))

    def test_unavailable_store(self):
        s = admin.AdminStore("")
        self.assertFalse(s.available)
        with self.assertRaises(admin.AdminError) as e:
            s.list_people()
        self.assertEqual(e.exception.code, 503)


if __name__ == "__main__":
    unittest.main()
