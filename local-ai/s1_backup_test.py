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


if __name__ == "__main__":
    unittest.main()
