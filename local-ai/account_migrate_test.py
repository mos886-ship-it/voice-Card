"""帳號資料層遷移工具（datastore/accounts/migrate_accounts.py）的測試：python3 account_migrate_test.py

一次性 PostgreSQL 叢集；先套 talk 基準 002／003，再驗 --check／--apply、版本記錄表、
舊安裝（沒有 schema_migrations）的自動補記錄、前置不成立時拒絕。
"""
import os
import sys
import unittest

import account_api_test as t
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "datastore", "accounts"))
import migrate_accounts as mig


def _talk_base(conn):
    """只建 public 聊天基準（002 relational → 003 outbox），不建 dylan_accounts。"""
    cur = conn.cursor()
    cur.execute("CREATE TABLE IF NOT EXISTS talk_contacts (id text PRIMARY KEY, data jsonb)")
    cur.execute("CREATE TABLE IF NOT EXISTS talk_groups (id text PRIMARY KEY, data jsonb)")
    cur.execute(t._git_show("002_talk_relational.sql"))
    cur.execute(t._git_show("003_talk_push_outbox.sql"))
    conn.commit()


class MigrateAccountsTest(unittest.TestCase):
    def setUp(self):
        if not t.HAVE_PSG:
            raise unittest.SkipTest("沒有 psycopg；遷移測試跳過")
        self.cluster = t.TempCluster()
        self.addCleanup(self.cluster.close)
        self.conn = t._pg_connect(self.cluster.dsn)
        self.addCleanup(self.conn.close)

    def test_apply_from_scratch_and_idempotent(self):
        # 只有 talk 基準：三個版本都待套用。
        _talk_base(self.conn)
        talk, outbox, present, pending, warnings = mig.inspect(self.conn)
        self.assertEqual((talk, outbox, present, pending), (3, True, set(), [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16]))
        self.assertEqual(warnings, [])
        # --check --strict 有缺 → 1
        old = os.environ.get("DYLAN_ACCOUNT_PG_URL")
        os.environ["DYLAN_ACCOUNT_PG_URL"] = self.cluster.dsn
        try:
            self.assertEqual(mig.main(["--check", "--strict"]), 1)
            self.assertEqual(mig.main(["--check"]), 0)
            applied = mig.apply(self.conn)
            self.assertEqual(applied, [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16])
            self.assertEqual(mig.main(["--check", "--strict"]), 0)
        finally:
            if old is None:
                os.environ.pop("DYLAN_ACCOUNT_PG_URL", None)
            else:
                os.environ["DYLAN_ACCOUNT_PG_URL"] = old
        # 版本表、欄位、預設停發都在。
        cur = self.conn.cursor()
        versions = {r[0] for r in cur.execute("SELECT version FROM dylan_accounts.schema_migrations").fetchall()}
        self.assertEqual(versions, {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16})
        self.conn.commit()
        row = cur.execute("SELECT issuing, min_age, invite_ttl_sec, device_limit "
                          "FROM dylan_accounts.settings WHERE version = 1").fetchone()
        self.assertEqual(row, (False, 13, 604800, 10))
        cols = mig._cols(self.conn, "dylan_accounts")
        self.assertTrue(mig.AGE_COLS <= cols and mig.ADMIN_COLS <= cols and mig.CAMPAIGN_COLS <= cols
                        and mig.AUDIT_DEVICE_COLS <= cols and mig.LEGACY_REVOKE_COLS <= cols)
        self.conn.rollback()
        # 再跑一次：不重跑、不報錯。
        self.assertEqual(mig.apply(self.conn), [])
        self.assertEqual(mig.inspect(self.conn)[3], [])

    def test_legacy_install_without_migrations_table_gets_recorded(self):
        _talk_base(self.conn)
        # 模擬舊安裝：用 account_api_test 的順序直接套三個 SQL（沒有 schema_migrations）。
        cur = self.conn.cursor()
        for name in ("001_accounts.sql", "002_accounts_age.sql", "003_accounts_admin.sql",
                     "004_accounts_campaigns.sql", "005_accounts_audit_device.sql", "006_accounts_legacy_revoke.sql", "007_accounts_incoming_invites.sql", "008_accounts_stickers.sql", "009_accounts_dm_media.sql", "010_accounts_dm_media_files.sql", "011_dm_media_group.sql", "012_accounts_friend_tokens_prefs.sql", "013_account_push_tokens.sql", "014_account_sound_prefs.sql", "015_account_blocks_call_log.sql", "016_a32_voice_media.sql"):
            with open(os.path.join(t.ACCOUNTS, name), encoding="utf-8") as f:
                cur.execute(f.read())
        self.conn.commit()
        talk, outbox, present, pending, warnings = mig.inspect(self.conn)
        self.assertEqual((present, pending), ({1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16}, []))
        self.assertTrue(any("schema_migrations" in w for w in warnings))
        self.assertEqual(mig.apply(self.conn), [])                  # 不重跑任何 SQL
        cur = self.conn.cursor()
        versions = {r[0] for r in cur.execute("SELECT version FROM dylan_accounts.schema_migrations").fetchall()}
        self.assertEqual(versions, {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16})

    def test_applies_in_custom_search_path_schema(self):
        # 正式 S1：DSN 的 search_path 是 talk_cutover_*，不是 public。所有 SQL 用相對名稱。
        cur = self.conn.cursor()
        cur.execute("CREATE SCHEMA talk_cutover_x")
        cur.execute("SET search_path TO talk_cutover_x")
        self.conn.commit()
        _talk_base(self.conn)
        talk, outbox, present, pending, warnings = mig.inspect(self.conn)
        self.assertEqual((talk, outbox, present, pending), (3, True, set(), [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16]))
        self.assertEqual(mig.apply(self.conn), [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16])
        self.assertEqual(mig.inspect(self.conn)[3], [])
        # 聯絡人 profile 的 FK 指向 custom schema 的 talk_contact_profiles（不是 public）。
        cur.execute("SELECT count(*) FROM dylan_accounts.people p "
                    "JOIN talk_contact_profiles t ON t.id = p.contact_id")
        self.assertEqual(cur.fetchone()[0], 0)
        self.conn.commit()

    def test_refuses_when_talk_base_missing(self):
        with self.assertRaises(mig.MigrateError):
            mig.apply(self.conn)                                     # 連 talk_schema_migrations 都沒有
        self.assertEqual(mig.inspect(self.conn)[3], [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16])

    def test_partial_age_columns_refused(self):
        _talk_base(self.conn)
        cur = self.conn.cursor()
        with open(os.path.join(t.ACCOUNTS, "001_accounts.sql"), encoding="utf-8") as f:
            cur.execute(f.read())
        cur.execute("ALTER TABLE dylan_accounts.settings ADD COLUMN min_age integer NOT NULL DEFAULT 13")
        self.conn.commit()
        with self.assertRaises(mig.MigrateError):
            mig.apply(self.conn)                                     # 半套年齡欄位 → 人工檢查，不亂補


if __name__ == "__main__":
    unittest.main()
