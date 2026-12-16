"""帳號服務（account_api.py）的測試：python3 account_api_test.py

兩類測試：
- 純邏輯（年齡區間、速率限制、摘要、參數檢查、redeem.sql 契約一致）：哪裡都跑。
- 資料庫整合：需要 PostgreSQL。設了 DYLAN_ACCOUNT_PG（連線字串，指到專供測試的
  資料庫）就直接用它；否則這台有 initdb 就自動起一個一次性集群（暫存目錄、
  只聽 127.0.0.1 隨機埠、測完拆掉）——不碰任何正式資料。皆無 → 資料庫測試 skip。

基準遷移 002／003 從 git 物件 220fe3df 讀（與 datastore/accounts/test.mjs 同一來源）。
"""
import base64
import glob
import os
import pwd
import shutil
import socket
import subprocess
import tempfile
import time
import unittest

import account_api as api

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE)
ACCOUNTS = os.path.join(HERE, "datastore", "accounts")
BASELINE_COMMIT = "220fe3df0387d1c95e1de9ab415d3e29849594de"

try:
    import psycopg
    HAVE_PSG = True
except ImportError:
    psycopg = None
    HAVE_PSG = False


def _pg_connect(dsn):
    """測試用連線（psycopg 缺時 skip；型別窄化在這裡）。"""
    if psycopg is None:
        raise unittest.SkipTest("沒有 psycopg；資料庫測試跳過")
    return psycopg.connect(dsn, connect_timeout=5)


def _git_show(relpath):
    """從 git 讀基準遷移（test.mjs 的同一做法）。"""
    r = subprocess.run(["git", "-C", REPO, "show", f"{BASELINE_COMMIT}:local-ai/datastore/migrations/{relpath}"],
                       capture_output=True, timeout=30)
    if r.returncode != 0:
        return None
    return r.stdout.decode("utf-8")


def _find_initdb():
    for cand in sorted(glob.glob("/usr/lib/postgresql/*/bin/initdb"), reverse=True):
        if os.access(cand, os.X_OK):
            return cand
    for d in os.get_exec_path():
        p = os.path.join(d, "initdb")
        if os.path.exists(p) and os.access(p, os.X_OK):
            return p
    return None


def _free_port():
    s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    s.bind(("127.0.0.1", 0))
    port = s.getsockname()[1]
    s.close()
    return port


class TempCluster:
    """一次性 PostgreSQL 集群（只聽 127.0.0.1、暫存目錄）。close() 拆掉。"""

    def __init__(self):
        self.initdb = _find_initdb()
        self.dir = tempfile.mkdtemp(prefix="dylan-acctest-")
        self.port = _free_port()
        self.user = pwd.getpwuid(os.getuid()).pw_name
        # initdb：固定 C.UTF-8（DATA_HOST.md 的教訓）、trust（只限這個暫存集群）。
        r = subprocess.run([self.initdb, "-D", self.dir, "-A", "trust", "--locale=C.UTF-8"],
                           capture_output=True, timeout=180)
        if r.returncode != 0:
            raise RuntimeError(f"initdb 失敗：{r.stderr.decode('utf-8', 'replace')[-400:]}")
        pgctl = os.path.join(os.path.dirname(self.initdb), "pg_ctl")
        # -k 把 unix socket 鎖檔也放在暫存目錄（Ubuntu 預設 /var/run/postgresql，一般帳號不能寫）。
        r = subprocess.run([pgctl, "-D", self.dir, "-l", os.path.join(self.dir, "pg.log"),
                            "-o", f"-p {self.port} -h 127.0.0.1 -k {self.dir}", "-w", "start"],
                           capture_output=True, timeout=120)
        if r.returncode != 0:
            raise RuntimeError(f"pg_ctl start 失敗：{r.stderr.decode('utf-8', 'replace')[-400:]}")
        self.dsn = f"host=127.0.0.1 port={self.port} dbname=postgres user={self.user}"

    def close(self):
        pgctl = os.path.join(os.path.dirname(self.initdb), "pg_ctl")
        subprocess.run([pgctl, "-D", self.dir, "-m", "immediate", "-w", "stop"],
                       capture_output=True, timeout=60)
        shutil.rmtree(self.dir, ignore_errors=True)


def _apply_accounts_schema(conn):
    """依 S1 導入順序：002／003（基準）→ 001_accounts → 002_accounts_age。"""
    base002 = _git_show("002_talk_relational.sql")
    base003 = _git_show("003_talk_push_outbox.sql")
    if base002 is None or base003 is None:
        raise unittest.SkipTest(f"找不到基準遷移（git 物件 {BASELINE_COMMIT}）；資料庫測試跳過")
    cur = conn.cursor()
    cur.execute("CREATE TABLE IF NOT EXISTS talk_contacts (id text PRIMARY KEY, data jsonb)")
    cur.execute("CREATE TABLE IF NOT EXISTS talk_groups (id text PRIMARY KEY, data jsonb)")
    cur.execute("INSERT INTO talk_contacts VALUES ('old', '{\"peers\":[]}'), ('peer', '{}') "
                "ON CONFLICT DO NOTHING")
    cur.execute(base002)
    cur.execute(base003)
    with open(os.path.join(ACCOUNTS, "001_accounts.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "002_accounts_age.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    conn.commit()


def _b64(data):
    return base64.urlsafe_b64encode(data).decode("ascii")


def _passkey(cred=b"credential-1", pub=b"public-key-material", count=0):
    return {"credential_id": _b64(cred), "public_key": _b64(pub), "sign_count": count}


NOW = time.localtime()
ADULT = (NOW.tm_year - 30, NOW.tm_mon)      # 成年：18+
TEEN = (NOW.tm_year - 15, NOW.tm_mon)       # 15 歲：13-17
CHILD = (NOW.tm_year - 11, NOW.tm_mon)      # 11 歲：未滿門檻


class PureLogicTest(unittest.TestCase):
    def test_age_band_boundaries(self):
        # 月粒度估算：出生月 > 現在月 → 生日還沒到，少一歲。
        self.assertEqual(api.age_band(2000, 5, 13, NOW), "18+")
        self.assertEqual(api.age_band(NOW.tm_year - 13, NOW.tm_mon, 13, NOW), "13-17")   # 剛滿 13
        self.assertEqual(api.age_band(NOW.tm_year - 17, NOW.tm_mon, 13, NOW), "13-17")   # 17 歲
        self.assertEqual(api.age_band(NOW.tm_year - 18, NOW.tm_mon, 13, NOW), "18+")     # 剛滿 18
        # 生日未到（出生月在現在月之後）→ 保守少一歲。用固定的「現在」測（12月沒有之後的月份）。
        march = time.struct_time((2026, 3, 15, 0, 0, 0, 0, 0, -1))
        self.assertIsNone(api.age_band(2013, 5, 13, march))     # 2026-03：5月生日還沒到 → 12歲
        self.assertEqual(api.age_band(2013, 2, 13, march), "13-17")   # 2月已過 → 13歲
        # 未滿 → None（拒絕、不存任何資料）。
        self.assertIsNone(api.age_band(NOW.tm_year - 11, NOW.tm_mon, 13, NOW))
        self.assertIsNone(api.age_band(NOW.tm_year - 12, NOW.tm_mon, 13, NOW))

    def test_age_band_raised_min(self):
        # 管理端調高：16 → 15 歲被擋、16 歲照常（區間仍是 13-17／18+ 兩塊）。
        self.assertIsNone(api.age_band(NOW.tm_year - 15, NOW.tm_mon, 16, NOW))
        self.assertEqual(api.age_band(NOW.tm_year - 16, NOW.tm_mon, 16, NOW), "13-17")
        self.assertEqual(api.age_band(NOW.tm_year - 18, NOW.tm_mon, 16, NOW), "18+")
        # 不可調低到 13 以下：設定無效是 500（不是用戶端錯誤）。
        with self.assertRaises(api.AccountError) as e:
            api.age_band(2000, 5, 12, NOW)
        self.assertEqual(e.exception.code, 500)

    def test_age_band_invalid_input(self):
        for bad in [(1899, 5), (NOW.tm_year + 1, 5), (2000, 0), (2000, 13), ("2000", 5), (2000, "5"),
                    (True, 5), (2000.0, 5)]:
            with self.assertRaises(api.AccountError) as e:
                api.age_band(*bad, 13, NOW)
            self.assertEqual(e.exception.code, 400)

    def test_rate_limiter_window(self):
        rl = api.RateLimiter(2, 0.2)
        self.assertTrue(rl.allow("ip1"))
        self.assertTrue(rl.allow("ip1"))
        self.assertFalse(rl.allow("ip1"))            # 超過上限
        self.assertTrue(rl.allow("ip2"))             # 別的來源不受影響
        time.sleep(0.25)
        self.assertTrue(rl.allow("ip1"))             # 視窗滑過，重新計數

    def test_digest32(self):
        self.assertEqual(len(api.digest32("abc")), 32)
        self.assertEqual(api.digest32("abc"), api.digest32(b"abc"))       # 字串＝UTF-8 位元組
        self.assertNotEqual(api.digest32("abc"), api.digest32("abd"))

    def test_parse_passkey(self):
        cred, pub, count = api._parse_passkey(_passkey(count=7))
        self.assertEqual(cred, b"credential-1")
        self.assertEqual(pub, b"public-key-material")
        self.assertEqual(count, 7)
        self.assertEqual(api._parse_passkey({"credential_id": _b64(b"x"), "public_key": _b64(b"y")})[2], 0)
        for bad in [None, {}, {"credential_id": "", "public_key": _b64(b"y")},
                    {"credential_id": _b64(b"x"), "public_key": "not-base64!!"},
                    {"credential_id": _b64(b"x"), "public_key": _b64(b"y"), "sign_count": -1},
                    {"credential_id": _b64(b"x"), "public_key": _b64(b"y"), "sign_count": "3"},
                    {"credential_id": _b64(b"x"), "public_key": _b64(b"y"), "sign_count": True}]:
            with self.assertRaises(api.AccountError) as e:
                api._parse_passkey(bad)
            self.assertEqual(e.exception.code, 400)

    def test_redeem_sql_matches_contract(self):
        # 嵌入的 REDEEM_SQL 必須與哈哈的契約檔一致（換行正規化後）——契約檔改了測試會提醒。
        with open(os.path.join(ACCOUNTS, "redeem.sql"), encoding="utf-8") as f:
            contract = f.read().replace("\r\n", "\n")
        self.assertEqual(api.REDEEM_SQL.replace("\r\n", "\n"), contract)
        # psycopg 版本：$n 全部轉成命名占位符、各參數個數對得上契約檔。
        self.assertNotIn("$", api.REDEEM_SQL_PSYCOPG)
        self.assertEqual(api.REDEEM_SQL_PSYCOPG.count("%(digest)s"), contract.count("$1"))
        self.assertEqual(api.REDEEM_SQL_PSYCOPG.count("%(purpose)s"), contract.count("$2"))
        self.assertEqual(api.REDEEM_SQL_PSYCOPG.count("%(person)s"), contract.count("$3"))

    def test_constants(self):
        self.assertEqual(api.MIN_AGE_FLOOR, 13)
        self.assertEqual(api.TICKET_DEVICE_TTL_SEC, 3600)
        self.assertLessEqual(api.TICKET_MAX_PER_PERSON, 5)
        self.assertEqual(api.CONTACT_ID_LEN, 10)
        self.assertEqual(len(api._rand_id()), 10)
        self.assertTrue(all(ch in api.ID_CHARS for ch in api._rand_id()))


class AccountStoreDbTest(unittest.TestCase):
    """資料庫整合：一次性集群（或 DYLAN_ACCOUNT_PG）。每個測試前重置狀態。"""

    @classmethod
    def setUpClass(cls):
        cls.cluster = None
        if not HAVE_PSG:
            raise unittest.SkipTest("沒有 psycopg；資料庫測試跳過")
        env_dsn = os.environ.get("DYLAN_ACCOUNT_PG")
        if env_dsn:
            cls.dsn = env_dsn
        elif _find_initdb():
            try:
                cls.cluster = TempCluster()
            except RuntimeError as e:
                raise unittest.SkipTest(f"一次性集群起不來：{e}")
            cls.dsn = cls.cluster.dsn
        else:
            raise unittest.SkipTest("沒有 PostgreSQL 也沒有 initdb；資料庫測試跳過")
        conn = _pg_connect(cls.dsn)
        try:
            _apply_accounts_schema(conn)
        finally:
            conn.close()

    @classmethod
    def tearDownClass(cls):
        if cls.cluster:
            cls.cluster.close()

    def setUp(self):
        self.store = api.AccountStore(self.dsn)
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("TRUNCATE dylan_accounts.people, dylan_accounts.passkeys, "
                        "dylan_accounts.devices, dylan_accounts.tickets, dylan_accounts.audit")
            cur.execute("DELETE FROM talk_contact_profiles WHERE id NOT IN ('old', 'peer')")
            cur.execute("UPDATE dylan_accounts.settings SET issuing = true, min_age = 13 WHERE version = 1")
            conn.commit()
        finally:
            conn.close()

    def _count(self, sql, params=()):
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute(sql, params)
            return cur.fetchone()[0]
        finally:
            conn.close()

    def _rows(self, sql, params=()):
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute(sql, params)
            return cur.fetchall()
        finally:
            conn.close()

    def _register(self, source="1.2.3.4", birth=ADULT, cred=b"credential-1"):
        return self.store.register(birth[0], birth[1], _passkey(cred=cred), source)

    def test_register_happy_path(self):
        res = self._register(source="10.0.0.1")
        # 回傳：contact（talk 格式 10 字）、裝置憑證、一次性復原碼。
        self.assertEqual(len(res["contact"]), api.CONTACT_ID_LEN)
        self.assertGreaterEqual(len(res["device_secret"]), 20)
        self.assertGreaterEqual(len(res["recovery_code"]), 20)
        self.assertEqual(res["recovery_days"], api.TICKET_RECOVERY_TTL_SEC // 86400)
        # 同一交易寫入的所有表都齊了。
        person = self._rows("SELECT id, age_band, age_confirmed_at IS NOT NULL FROM dylan_accounts.people")[0]
        self.assertEqual(person[1], "18+")                     # 30 歲 → 18+
        self.assertTrue(person[2])
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.passkeys"), 1)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.devices"), 1)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.tickets"), 1)
        # 票據：用途 recovery、只存 sha256 摘要（不等於明文）。
        self.assertEqual(self._rows("SELECT purpose FROM dylan_accounts.tickets")[0][0], "recovery")
        stored = self._rows("SELECT digest FROM dylan_accounts.tickets")[0][0]
        self.assertEqual(len(stored), 32)
        self.assertEqual(stored, api.digest32(res["recovery_code"]))
        self.assertNotEqual(stored, res["recovery_code"].encode("utf-8"))   # 摘要 ≠ 明文
        # 裝置憑證摘要＝出示文字的 sha256（用戶端拿 base64url 文字、出示同一文字）。
        dev_digest = self._rows("SELECT credential_digest FROM dylan_accounts.devices")[0][0]
        self.assertEqual(dev_digest, api.digest32(res["device_secret"]))
        # 聯絡人 Profile 已建（FK 成立）、audit 有紀錄。
        self.assertEqual(self._count("SELECT count(*) FROM talk_contact_profiles WHERE id = %s", (res["contact"],)), 1)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.audit WHERE event = 'registered'"), 1)
        # 出生年月沒落地：people 只有區間與確認時間（schema 根本沒有生日欄位）。
        cols = [r[0] for r in self._rows(
            "SELECT column_name FROM information_schema.columns "
            "WHERE table_schema = 'dylan_accounts' AND table_name = 'people'")]
        self.assertIn("age_band", cols)
        self.assertNotIn("birth_year", cols)
        self.assertNotIn("birth_month", cols)

    def test_underage_stores_nothing(self):
        with self.assertRaises(api.AccountError) as e:
            self.store.register(CHILD[0], CHILD[1], _passkey(), "10.0.0.2")
        self.assertEqual(e.exception.code, 403)
        self.assertIn("無法建立帳號", str(e.exception))
        # 「不收集任何資料」：任何表都沒有這個人（Profile 也不建）。
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.people"), 0)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.passkeys"), 0)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.devices"), 0)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.tickets"), 0)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.audit"), 0)
        self.assertEqual(self._count("SELECT count(*) FROM talk_contact_profiles"), 2)   # 只有基準的 old／peer

    def test_issuing_paused_blocks_register(self):
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("UPDATE dylan_accounts.settings SET issuing = false WHERE version = 1")
            conn.commit()
        finally:
            conn.close()
        with self.assertRaises(api.AccountError) as e:
            self._register(source="10.0.0.3")
        self.assertEqual(e.exception.code, 503)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.people"), 0)
        # trigger 是後備閘門：即使繞過服務端檢查直接寫入，也擋（55000）。
        conn = _pg_connect(self.dsn)
        try:
            try:
                conn.cursor().execute("INSERT INTO dylan_accounts.people (contact_id) VALUES ('x')")
                self.fail("停發時直接寫入應該被擋")
            except Exception as e:
                self.assertEqual(getattr(e, "sqlstate", None), "55000")
        finally:
            conn.close()
        # pause.sql 的恢復：issuing=true 後可註冊。
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("UPDATE dylan_accounts.settings SET issuing = true WHERE version = 1")
            conn.commit()
        finally:
            conn.close()
        self._register(source="10.0.0.4")

    def test_min_age_from_settings(self):
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("UPDATE dylan_accounts.settings SET min_age = 16 WHERE version = 1")
            conn.commit()
            try:
                cur.execute("UPDATE dylan_accounts.settings SET min_age = 12 WHERE version = 1")
                self.fail("min_age 應該不能調到 13 以下（CHECK 約束）")
            except Exception as e:
                self.assertEqual(getattr(e, "sqlstate", None), "23514")   # check_violation
            conn.rollback()
        finally:
            conn.close()
        with self.assertRaises(api.AccountError):            # 15 歲 < 16 → 擋
            self.store.register(TEEN[0], TEEN[1], _passkey(), "10.0.0.5")
        self.store.register(NOW.tm_year - 16, NOW.tm_mon, _passkey(cred=b"cred-2"), "10.0.0.6")
        band = self._rows("SELECT age_band FROM dylan_accounts.people")[0][0]
        self.assertEqual(band, "13-17")

    def test_duplicate_passkey_rolls_back_everything(self):
        self._register(source="10.0.0.7", cred=b"same-credential")
        with self.assertRaises(api.AccountError) as e:      # 同一 credential_id 再註冊 → 409
            self.store.register(ADULT[0] - 1, ADULT[1], _passkey(cred=b"same-credential"), "10.0.0.8")
        self.assertEqual(e.exception.code, 409)
        # 第二個註冊的人整筆回復：沒有 people／devices／tickets／Profile 殘留。
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.people"), 1)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.devices"), 1)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.tickets"), 1)
        self.assertEqual(self._count("SELECT count(*) FROM talk_contact_profiles"), 3)    # old＋peer＋第一個人

    def test_device_ticket_redeem(self):
        res = self._register(source="10.0.0.9")
        person = self._rows("SELECT id FROM dylan_accounts.people")[0][0]
        code = "device-ticket-code-1"
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("INSERT INTO dylan_accounts.tickets (digest, purpose, person_id, expires_at) "
                        "VALUES (%s, 'device', %s, clock_timestamp() + interval '1 hour')",
                        (api.digest32(code), person))
            conn.commit()
        finally:
            conn.close()
        out = self.store.redeem(code, "device")
        self.assertEqual(out["contact"], res["contact"])
        self.assertNotEqual(out["device_id"], res["device_id"])
        # 票據已消耗（同一交易）；新裝置憑證摘要正確。
        self.assertIsNotNone(self._rows("SELECT consumed_at FROM dylan_accounts.tickets "
                                        "WHERE digest = %s", (api.digest32(code),))[0][0])
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.devices"), 2)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.devices "
                                     "WHERE credential_digest = %s", (api.digest32(out["device_secret"]),)), 1)
        # 再用一次 → 409（只回傳一列才繼續的原則）。
        with self.assertRaises(api.AccountError) as e:
            self.store.redeem(code, "device")
        self.assertEqual(e.exception.code, 409)
        # 不存在的代碼 → 404；friend 兌換在 M4（這裡先擋）。
        with self.assertRaises(api.AccountError) as e:
            self.store.redeem("no-such-code", "device")
        self.assertEqual(e.exception.code, 404)
        with self.assertRaises(api.AccountError) as e:
            self.store.redeem(code, "friend")
        self.assertEqual(e.exception.code, 400)

    def test_expired_ticket_rejected(self):
        self._register(source="10.0.0.10")
        person = self._rows("SELECT id FROM dylan_accounts.people")[0][0]
        code = "expired-code"
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("INSERT INTO dylan_accounts.tickets (digest, purpose, person_id, issued_at, expires_at) "
                        "VALUES (%s, 'device', %s, clock_timestamp() - interval '2 hours', clock_timestamp() - interval '1 hour')",
                        (api.digest32(code), person))
            conn.commit()
        finally:
            conn.close()
        with self.assertRaises(api.AccountError) as e:
            self.store.redeem(code, "device")
        self.assertEqual(e.exception.code, 409)             # redeem.sql：過期 → 0 列
        self.assertIsNone(self._rows("SELECT consumed_at FROM dylan_accounts.tickets "
                                     "WHERE digest = %s", (api.digest32(code),))[0][0])   # 沒有消耗

    def test_recovery_revokes_all_devices(self):
        res = self._register(source="10.0.0.11")
        code = res["recovery_code"]                          # 註冊發的復原碼直接兌換
        out = self.store.redeem(code, "recovery")
        # 舊裝置全部撤銷、新裝置憑證有效（active_devices 只剩新的）。
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.devices WHERE revoked_at IS NOT NULL"), 1)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.active_devices"), 1)
        self.assertEqual(self._rows("SELECT credential_digest FROM dylan_accounts.active_devices")[0][0],
                         api.digest32(out["device_secret"]))
        # 票據已消耗；新憑證可以解析出同一個人。
        me = self.store.person_for_token(out["device_secret"])
        self.assertIsNotNone(me)
        self.assertEqual(me[2], res["contact"])

    def test_token_auth_and_revoke(self):
        res = self._register(source="10.0.0.12")
        me = self.store.person_for_token(res["device_secret"])
        self.assertIsNotNone(me)
        self.assertEqual(me[1], self._rows("SELECT id FROM dylan_accounts.people")[0][0])
        self.assertIsNone(self.store.person_for_token("wrong-token"))
        self.assertIsNone(self.store.person_for_token(""))
        # 撤銷自己的裝置 → 憑證失效；再撤 → 401（憑證已撤銷）。
        self.assertTrue(self.store.revoke_device(res["device_secret"], res["device_id"]))
        self.assertIsNone(self.store.person_for_token(res["device_secret"]))
        with self.assertRaises(api.AccountError) as e:
            self.store.revoke_device(res["device_secret"], res["device_id"])
        self.assertEqual(e.exception.code, 401)
        # 别人的憑證撤銷不了这台（person_id 比對）→ 404。
        other = self._register(source="10.0.0.13", cred=b"cred-other")
        with self.assertRaises(api.AccountError) as e:
            self.store.revoke_device(other["device_secret"], res["device_id"])
        self.assertEqual(e.exception.code, 404)
        # 裝置 ID 格式。
        with self.assertRaises(api.AccountError) as e:
            self.store.revoke_device(other["device_secret"], "not-a-uuid")
        self.assertEqual(e.exception.code, 400)

    def test_devices_list(self):
        res = self._register(source="10.0.0.14")
        self.assertEqual(len(self.store.devices(res["device_secret"])), 1)
        # 用第二台裝置的兌換（同一個人）→ 清單變兩台；撤銷一台 → 一台。
        person = self._rows("SELECT id FROM dylan_accounts.people")[0][0]
        code = "second-device-code"
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("INSERT INTO dylan_accounts.tickets (digest, purpose, person_id, expires_at) "
                        "VALUES (%s, 'device', %s, clock_timestamp() + interval '1 hour')",
                        (api.digest32(code), person))
            conn.commit()
        finally:
            conn.close()
        out = self.store.redeem(code, "device")
        self.assertEqual(len(self.store.devices(res["device_secret"])), 2)
        self.store.revoke_device(res["device_secret"], out["device_id"])
        self.assertEqual(len(self.store.devices(res["device_secret"])), 1)
        with self.assertRaises(api.AccountError):
            self.store.devices("wrong-token")

    def test_rate_limit_per_source(self):
        # 同一來源 10 次註冊嘗試都過；第 11 次 → 429。別的來源不受影響。
        for i in range(api.REGISTER_MAX_PER_WINDOW):
            self._register(source="10.9.9.9", cred=f"cred-{i}".encode())
        with self.assertRaises(api.AccountError) as e:
            self._register(source="10.9.9.9", cred=b"one-too-many")
        self.assertEqual(e.exception.code, 429)
        self._register(source="10.8.8.8")                   # 別的來源還能註冊

    def test_pending_tickets(self):
        res = self._register(source="10.0.0.15")
        person = self._rows("SELECT id FROM dylan_accounts.people")[0][0]
        self.assertEqual(self.store.pending_tickets(person), 1)      # 註冊發的復原碼
        self.store.redeem(res["recovery_code"], "recovery")
        self.assertEqual(self.store.pending_tickets(person), 0)      # 消耗後不算


if __name__ == "__main__":
    unittest.main(verbosity=2)