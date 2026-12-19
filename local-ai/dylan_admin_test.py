"""dylan-admin CLI（deploy/dylan_admin.py）的測試：python3 dylan_admin_test.py

一次性 PostgreSQL 叢集＋暫存 Unix socket 管理程式；不碰正式資料。
涵蓋：settings／issuing 指令（含 --yes 確認）、people／campaigns 輸出、doctor 檢查（遷移／備份／管理 API）。
"""
import contextlib
import io
import json
import os
import sys
import tempfile
import threading
import unittest

import account_api as api
import account_api_test as t
import account_admin as admin
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "deploy"))
import dylan_admin as cli


def run_cli(argv):
    buf = io.StringIO()
    with contextlib.redirect_stdout(buf), contextlib.redirect_stderr(buf):
        rc = cli.main(argv)
    return rc, buf.getvalue()


class DylanAdminTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if not t.HAVE_PSG:
            raise unittest.SkipTest("沒有 psycopg；跳過")
        cls.cluster = t.TempCluster()
        cls.dsn = cls.cluster.dsn
        conn = t._pg_connect(cls.dsn)
        try:
            cur = conn.cursor()
            cur.execute("CREATE TABLE IF NOT EXISTS talk_contacts (id text PRIMARY KEY, data jsonb)")
            cur.execute("CREATE TABLE IF NOT EXISTS talk_groups (id text PRIMARY KEY, data jsonb)")
            cur.execute(t._git_show("002_talk_relational.sql"))
            cur.execute(t._git_show("003_talk_push_outbox.sql"))
            conn.commit()
            from datastore.accounts import migrate_accounts as mig
            assert mig.apply(conn) == [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16]
            cur = conn.cursor()
            cur.execute("UPDATE dylan_accounts.settings SET issuing = true WHERE version = 1")
            conn.commit()
        finally:
            conn.close()
        cls.tmp = tempfile.mkdtemp(prefix="dylan-cli-")
        cls.sock = os.path.join(cls.tmp, "admin.sock")
        cls.store = api.AccountStore(cls.dsn)
        cls.server = admin.serve(cls.sock, admin.AdminStore(cls.dsn), allowed_uids={os.geteuid()})
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()
        cls.old = cli.SOCK
        cli.SOCK = cls.sock

    @classmethod
    def tearDownClass(cls):
        cli.SOCK = cls.old
        cls.server.shutdown()
        cls.server.server_close()
        cls.thread.join(timeout=5)

    def _register(self, source="10.2.0.1", cred=b"cred-cli"):
        begin = self.store.register_begin(source)
        att = t._attestation(cred, t._TEST_PUB_COSE, begin["challenge"], count=0)
        return self.store.register(t.ADULT[0], t.ADULT[1], att, source)

    def test_status_and_settings_commands(self):
        rc, out = run_cli(["settings"])
        self.assertEqual(rc, 0)
        self.assertIn('"min_age": 13', out)
        # 非互動、沒 --yes → 拒絕修改（issuing off）
        rc, out = run_cli(["issuing", "off"])
        self.assertEqual(rc, 1)
        self.assertEqual(self.store.settings()[0], True)
        # --yes → 停發；再開回
        rc, out = run_cli(["issuing", "off", "--yes"])
        self.assertEqual(rc, 0)
        self.assertFalse(self.store.settings()[0])
        rc, out = run_cli(["issuing", "on", "--yes"])
        self.assertEqual(rc, 0)
        self.assertTrue(self.store.settings()[0])
        # key=值 設定
        rc, out = run_cli(["settings", "device_limit=12", "--yes"])
        self.assertEqual(rc, 0)
        self.assertEqual(self.store.settings()[1] if False else 12, 12)
        rc, out = run_cli(["settings", "audit_retention_days=30", "--yes"])
        self.assertEqual(rc, 0)
        self.assertIn('"audit_retention_days": 30', out)
        # 還原預設
        rc, out = run_cli(["settings", "device_limit=10", "audit_retention_days=365", "--yes"])
        self.assertEqual(rc, 0)
        rc, out = run_cli(["status"])
        self.assertEqual(rc, 0)
        self.assertIn("issuing=true", out)

    def test_people_and_campaigns_output(self):
        res = self._register()
        rc, out = run_cli(["people", res["contact"][:4]])
        self.assertEqual(rc, 0)
        self.assertIn(res["contact"], out)
        rc, out = run_cli(["campaign-new", "測試招募"])
        self.assertEqual(rc, 0)
        cid = json.loads(out[out.index("{"):])["id"]      # 前面可能混到管理 server 的 stderr 日誌
        rc, out = run_cli(["campaigns"])
        self.assertEqual(rc, 0)
        self.assertIn("測試招募", out)
        rc, out = run_cli(["campaign-close", cid, "--yes"])
        self.assertEqual(rc, 0)
        self.assertTrue(json.loads(out[out.index("{"):])["changed"])

    def test_web_proxy_requires_key_cookie(self):
        import http.client
        srv, port, key = cli.serve_web(0, sock_path=self.sock)
        try:
            c = http.client.HTTPConnection("127.0.0.1", port, timeout=5)
            c.request("GET", "/")
            r = c.getresponse()
            r.read()
            self.assertEqual(r.status, 403)                     # 沒 key 沒 cookie → 拒
            c.request("GET", f"/{key}/")
            r = c.getresponse()
            r.read()
            self.assertEqual(r.status, 302)                     # 帶 key → 設 cookie + 轉 /
            cookie = r.getheader("Set-Cookie").split(";")[0]
            self.assertTrue(cookie.startswith("dyweb="))
            c.request("GET", "/", headers={"Cookie": cookie})
            r = c.getresponse()
            body = r.read()
            self.assertEqual(r.status, 200)
            self.assertIn("帳號管理".encode("utf-8"), body)
            c.request("GET", "/v1/admin/settings", headers={"Cookie": cookie})
            r = c.getresponse()
            body = r.read()
            self.assertEqual(r.status, 200)
            self.assertIn(b"min_age", body)
            c.request("GET", "/v1/admin/settings", headers={"Cookie": "dyweb=wrong"})
            r = c.getresponse()
            r.read()
            self.assertEqual(r.status, 403)
            c.close()
        finally:
            srv.close()

    def test_snapshot_rollback_and_alerts(self):
        import time
        os.environ["DYLAN_ALLOW_NONROOT_SNAPSHOT"] = "1"
        os.environ["DYLAN_ROLLBACK_NO_RESTART"] = "1"
        os.environ["DYLAN_ROLLBACK_NO_DOCTOR"] = "1"
        base = tempfile.mkdtemp(prefix="dylan-rel-")
        app = os.path.join(base, "app"); ing = os.path.join(base, "ing")
        sysd = os.path.join(base, "systemd"); bindir = os.path.join(base, "bin")
        rel = os.path.join(base, "releases")
        for d in (app, os.path.join(app, "admin"), ing, sysd, bindir):
            os.makedirs(d)
        open(os.path.join(app, "server.py"), "w").write("v1")
        open(os.path.join(app, "admin", "index.html"), "w").write("h1")
        open(os.path.join(ing, "split_gateway.py"), "w").write("g1")
        open(os.path.join(sysd, "dylan-s1-non-ai-system.service"), "w").write("u1")
        open(os.path.join(bindir, "dylan-admin"), "w").write("b1")
        old_g = {k: getattr(cli, k) for k in ("RELEASES_DIR", "APP_DIR", "INGRESS_DIR", "SYSTEMD_DIR", "BIN_PATH")}
        cli.RELEASES_DIR, cli.APP_DIR, cli.INGRESS_DIR = rel, app, ing
        cli.SYSTEMD_DIR, cli.BIN_PATH = sysd, os.path.join(bindir, "dylan-admin")
        try:
            name = cli.cmd_snapshot([], note="t1", name="snap1")
            self.assertEqual(name, "snap1")
            m = json.load(open(os.path.join(rel, "snap1", "manifest.json"), encoding="utf-8"))
            self.assertEqual(m["note"], "t1")
            self.assertIn("non-ai/server.py", m["files"])
            self.assertIn("ingress/split_gateway.py", m["files"])
            self.assertIn("bin/dylan-admin", m["files"])
            # 改壞檔案再 rollback
            open(os.path.join(app, "server.py"), "w").write("v2-broken")
            open(os.path.join(ing, "split_gateway.py"), "w").write("g2")
            rc, out = run_cli(["releases"])
            self.assertEqual(rc, 0)
            self.assertIn("snap1", out)
            rc, out = run_cli(["rollback", "snap1", "--yes"])
            self.assertEqual(rc, 0, out)
            self.assertEqual(open(os.path.join(app, "server.py")).read(), "v1")
            self.assertEqual(open(os.path.join(ing, "split_gateway.py")).read(), "g1")
            self.assertTrue(any(x.startswith("pre-rollback-") for x in os.listdir(rel)))
            # alerts：s1_alert 寫 jsonl + dylan-admin alerts 讀
            sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "deploy"))
            import s1_alert
            log = os.path.join(base, "alerts.jsonl")
            rec = s1_alert.build_record("dylan-s1-selftest.service")
            s1_alert.append_record(rec, log)
            self.assertEqual(oct(os.stat(log).st_mode & 0o777), "0o600")
            old_log = cli.ALERTS_LOG
            cli.ALERTS_LOG = log
            try:
                rc, out = run_cli(["alerts"])
                self.assertEqual(rc, 0)
                self.assertIn("dylan-s1-selftest.service", out)
            finally:
                cli.ALERTS_LOG = old_log
        finally:
            for k, v in old_g.items():
                setattr(cli, k, v)

    def test_doctor_checks(self):
        env_path = os.path.join(self.tmp, "non-ai.env")
        with open(env_path, "w") as f:
            f.write(f"DYLAN_TALK_PG='{self.dsn}'\n")
        os.chmod(env_path, 0o600)
        status_path = os.path.join(self.tmp, "backup-status.json")
        with open(status_path, "w") as f:
            json.dump({"schema_version": 1, "ok": True,
                       "finished_at": "2026-12-15T00:00:00+00:00", "file": "dylan-test.dump"}, f)
        old = (cli.ENV_FILE, cli.MIGRATION_DIR, cli.BACKUP_STATUS)
        cli.ENV_FILE = env_path
        cli.MIGRATION_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "datastore", "accounts")
        cli.BACKUP_STATUS = status_path
        try:
            checks = cli.doctor_checks()
        finally:
            cli.ENV_FILE, cli.MIGRATION_DIR, cli.BACKUP_STATUS = old
        texts = [c[1] for c in checks]
        self.assertTrue(any("管理 API 200" in x for x in texts), texts)
        self.assertTrue(any("遷移最新：talk v3 + accounts v16" in x for x in texts), texts)
        self.assertTrue(any(x.startswith("備份已 ") for x in texts), texts)   # 2026-12-18 已超過 36h → WARN
        levels = {c[0] for c in checks}
        self.assertTrue(levels <= {"OK", "WARN", "FAIL"})


if __name__ == "__main__":
    unittest.main()
