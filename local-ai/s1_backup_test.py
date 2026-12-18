"""s1_backup.py 的純邏輯測試（不連 DB）：python3 s1_backup_test.py"""
import json
import os
import stat
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "deploy"))
import s1_backup


class BackupHelpersTest(unittest.TestCase):
    def test_pg_env_from_conninfo_without_argv_exposure(self):
        old = dict(os.environ)
        try:
            for k in list(os.environ):
                if k.startswith("PG") or k.startswith("DYLAN_"):
                    os.environ.pop(k, None)
            os.environ["DYLAN_TALK_PG"] = ("host=/var/run/postgresql port=5432 dbname=dylan user=dylan "
                                           "password=s3cret options='-c search_path=talk_x'")
            env = s1_backup.pg_env()
            self.assertEqual(env["PGHOST"], "/var/run/postgresql")
            self.assertEqual(env["PGDATABASE"], "dylan")
            self.assertEqual(env["PGUSER"], "dylan")
            self.assertEqual(env["PGPASSWORD"], "s3cret")
            self.assertEqual(env["PGOPTIONS"], "-c search_path=talk_x")
            self.assertTrue(env["PATH"])
        finally:
            os.environ.clear()
            os.environ.update(old)

    def test_pg_env_missing_dsn(self):
        old = dict(os.environ)
        try:
            for k in ("DYLAN_ACCOUNT_PG_URL", "DYLAN_TALK_PG"):
                os.environ.pop(k, None)
            with self.assertRaises(RuntimeError):
                s1_backup.pg_env()
        finally:
            os.environ.clear()
            os.environ.update(old)

    def test_write_status_is_0600_json(self):
        d = tempfile.mkdtemp(prefix="bk-status-")
        p = os.path.join(d, "backup-status.json")
        s1_backup.write_status(p, True, file="dylan-x.dump", bytes=1)
        self.assertEqual(stat.S_IMODE(os.stat(p).st_mode), 0o600)
        doc = json.load(open(p, encoding="utf-8"))
        self.assertEqual((doc["schema_version"], doc["ok"], doc["file"]), (1, True, "dylan-x.dump"))
        self.assertIn("finished_at", doc)
        s1_backup.write_status(p, False, error="RuntimeError")
        self.assertFalse(json.load(open(p, encoding="utf-8"))["ok"])


class PruneDeployBackupsTest(unittest.TestCase):
    def test_prunes_only_old_and_beyond_keep_min(self):
        import time as _t
        root = tempfile.mkdtemp(prefix="bk-root-")
        old_ts = _t.time() - 40 * 86400
        new_ts = _t.time() - 2 * 86400
        names = ["dylan-s1-dep-old1", "dylan-s1-dep-old2", "dylan-s1-dep-old3", "dylan-s1-dep-old4",
                 "dylan-s1-dep-old5", "dylan-s1-dep-old6", "dylan-s1-fresh", "dylan-s1-db", "unrelated"]
        for n in names:
            os.makedirs(os.path.join(root, n))
        # 除了 fresh 外全部超過 30 天；keep_min=5 → 最新 5 個不看年齡都保留
        for n in names:
            ts = new_ts if n == "dylan-s1-fresh" else old_ts
            os.utime(os.path.join(root, n), (ts, ts))
        removed = s1_backup.prune_deploy_backups(root=root, keep_days=30, keep_min=5)
        # 7 個 dylan-s1-*（不含 dylan-s1-db）→ 最新 5 個保留，其餘 2 個舊的才刪
        self.assertEqual(len(removed), 2)
        left = sorted(os.listdir(root))
        self.assertIn("dylan-s1-db", left)
        self.assertIn("unrelated", left)
        self.assertIn("dylan-s1-fresh", left)
        self.assertEqual(len([x for x in left if x.startswith("dylan-s1-") and x != "dylan-s1-db"]), 5)


if __name__ == "__main__":
    unittest.main()
