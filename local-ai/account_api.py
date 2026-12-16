"""帳號服務（M3 骨架）：公開自助註冊＋裝置／復原一次性代碼。

小福（S1 Hermes）依 交接/M1_ACCOUNT_REGISTRATION_HANDOFF.md 第 4 節寫；
母規格 交接/DYLAN_ACCOUNT_REGISTRATION.md。資料層：local-ai/datastore/accounts/
（001_accounts.sql 的 dylan_accounts schema＋002_accounts_age.sql 年齡區間）。

鐵律（AGENTS.md 與母規格）：
- 主機 token／Gemini／APNs／Firebase 金鑰：不能印出、不能進 repo、不能貼到對話。
- 出生年月不存：只存年齡區間（'13-17'／'18+'）與確認時間。
- 復原碼與一次性兌換碼：儲存端只存 sha256 摘要；明文只組一次、只回給用戶端。
- 業務寫入全部同一交易（people＋passkeys＋devices＋tickets＋audit）；
  失敗整筆回復，不留半成品（未滿年齡＝伺服器什麼都不記錄）。
- 公開註冊不經過大D的主機配對、不用主機存取碼；氾濫由速率限制＋停發開關
  （settings.issuing，001 的 trigger 是後備閘門）控制。
- 公開 HTTP 不路由到管理通道：停發、最低年齡、停用帳號等管理操作由本機
  Unix socket 管理程式做（母規格「主機管理端」），本模組不提供任何管理端點。

還沒接線（後續里程碑，別在半成品上跑正式流量）：
- Passkey 登入驗證（challenge／assertion、所有權驗證、sign_count 更新）＝M3 的「再」半段。
- 好友邀請兌換＋talk 友誼寫入（redeem.sql 已支援 purpose='friend'）＝M4。
- 舊帳號認領、招募連結（campaigns）、主機管理程式＝M4＋。
- 每裝置（安裝 ID）速率限制：等 M2 用戶端給穩定安裝識別；現在照來源 IP 限流。
"""
import base64
import hashlib
import os
import re
import secrets
import string
import threading
import time
import uuid

try:
    import psycopg
    HAVE_PSG = True
except ImportError:
    psycopg = None
    HAVE_PSG = False

# ---- 程式常數（管理端可調的是資料庫 settings 值；這些是程式的下限／預設） ----
MIN_AGE_FLOOR = 13                    # 母規格：最低年齡可調高、不可調低到這以下
DEFAULT_MIN_AGE = 13
REGISTER_WINDOW_SEC = 3600            # 速率限制視窗（1 小時）
REGISTER_MAX_PER_WINDOW = 10          # 每來源每視窗最多幾次註冊嘗試（骨架版 in-process；資料層完成後改 Redis）
TICKET_DEVICE_TTL_SEC = 3600          # 裝置一次性代碼：1 小時（與 account_sandbox 契約同）
TICKET_RECOVERY_TTL_SEC = 30 * 86400  # 復原碼：30 天（暂定值；產品要改就改這裡——見 NOTICE）
TICKET_MAX_PER_PERSON = 5             # 每人未消耗票據上限（與 account_sandbox 契約同）
CONTACT_ID_LEN = 10                   # 與 talk.py _rand(10) 同格式
ID_CHARS = string.ascii_letters + string.digits
MAX_TOKEN_LEN = 200                   # 用戶端出示的裝置憑證／兌換碼上限
MAX_PASSKEY_CRED_LEN = 1024           # passkey credential_id 上限（解碼後位元組數）
MAX_PASSKEY_PUB_LEN = 4096            # passkey public_key 上限（解碼後位元組數）

# redeem.sql 契約（local-ai/datastore/accounts/redeem.sql，哈哈寫）。嵌在這裡讓部署的
# 模組不依賴 repo 的資料檔；account_api_test.py 驗證此常數與契約檔一致（換行正規化後）。
REDEEM_SQL = """\
-- Use only after the caller verifies the login / invitation confirmation.
-- Bind digest, expected purpose and authenticated person (target for friend).
-- Apply the corresponding action in the SAME transaction, only for one returned row.
WITH gate AS (SELECT issuing FROM dylan_accounts.settings WHERE issuing FOR SHARE)
UPDATE dylan_accounts.tickets t
SET consumed_at = clock_timestamp()
FROM dylan_accounts.people p, gate s
WHERE t.digest = $1 AND t.purpose = $2 AND t.person_id = p.id
  AND p.disabled_at IS NULL AND s.issuing
  AND t.consumed_at IS NULL AND t.revoked_at IS NULL AND t.expires_at > clock_timestamp()
  AND CASE WHEN t.purpose = 'friend' THEN
      p.id <> $3 AND EXISTS (SELECT 1 FROM dylan_accounts.people recipient
                             WHERE recipient.id = $3 AND recipient.disabled_at IS NULL)
      ELSE p.id = $3 END
RETURNING t.person_id, p.contact_id;
"""
# 契約檔用 $1/$2/$3（PGlite／Node 的寫法，test.mjs 那套）；psycopg 用命名占位符。
# $3 在 friend 分支出現三次，定位 %s 會接錯——命名版重複使用同一參數沒問題。
REDEEM_PARAM_NAMES = ("digest", "purpose", "person")      # $1、$2、$3（契約檔的參數順序）
REDEEM_SQL_PSYCOPG = re.sub(r"\$(\d+)",
                            lambda m: "%(" + REDEEM_PARAM_NAMES[int(m.group(1)) - 1] + ")s",
                            REDEEM_SQL)


class AccountError(Exception):
    """服務錯誤：code 是 HTTP 狀態碼，msg 給用戶端看（不含內部細節）。"""

    def __init__(self, code, msg):
        super().__init__(msg)
        self.code = code


def digest32(data):
    """憑證／代碼的單向摘要（sha256，32 位元組＝schema digest 欄位長度）。

    一律對「用戶端出示的字串」做摘要（UTF-8），不是對原始位元組——
    用戶端拿到的是 base64url 文字，出示的也是同一文字。
    """
    if isinstance(data, str):
        data = data.encode("utf-8")
    return hashlib.sha256(data).digest()


def _rand_id(n=CONTACT_ID_LEN):
    return "".join(secrets.choice(ID_CHARS) for _ in range(n))


def age_band(birth_year, birth_month, min_age=DEFAULT_MIN_AGE, today=None):
    """出生年、月 → 年齡區間；未達 min_age → None（呼叫端拒絕，伺服器不存任何資料）。

    - 只收年、月（沒有日），年齡以月粒度估算（與母規格的選單 UI 相同）。
    - 伺服器只存 '13-17'／'18+' 與確認時間；出生年月永不落地。
    - min_age 是管理端目前的值（>= MIN_AGE_FLOOR）；設定無效回 500（不是用戶端錯誤）。
    - 未滿門檻的 24 小時擋重填是用戶端本機的事（只存本機、不上傳），伺服器端
      拒絕後不留任何紀錄，本來就擋不了重填——這是有意的（不收集資料）。
    """
    if isinstance(birth_year, bool) or isinstance(birth_month, bool) \
            or not isinstance(birth_year, int) or not isinstance(birth_month, int):
        raise AccountError(400, "出生年、月格式不對")
    if min_age < MIN_AGE_FLOOR:
        raise AccountError(500, "最低註冊年齡設定無效")
    now = today or time.localtime()
    year = now.tm_year
    if not (1900 <= birth_year <= year) or not (1 <= birth_month <= 12):
        raise AccountError(400, "出生年、月格式不對")
    age = year - birth_year - (1 if birth_month > now.tm_mon else 0)
    if age < min_age:
        return None               # 未滿：「目前無法建立帳號」；不說明門檻、不收集資料
    return "13-17" if age < 18 else "18+"


def _parse_passkey(passkey):
    """檢查並解碼 base64url → (credential_id, public_key, sign_count)。

    格式錯誤回 400；內容不印、不記（passkey 是登入憑據材料）。sign_count 可省略＝0。
    所有權驗證（assertion 驗章）在後續里程碑；這裡先照 schema 收存。
    """
    if not isinstance(passkey, dict):
        raise AccountError(400, "Passkey 資料缺漏")

    def decode(name, maxlen):
        raw = passkey.get(name)
        if not isinstance(raw, str) or not raw or len(raw) > maxlen * 2 + 2:
            raise AccountError(400, "Passkey 資料格式不對")
        try:
            data = base64.urlsafe_b64decode(raw + "=" * (-len(raw) % 4))
        except ValueError:
            raise AccountError(400, "Passkey 資料格式不對")
        if not data or len(data) > maxlen:
            raise AccountError(400, "Passkey 資料格式不對")
        return data

    cred = decode("credential_id", MAX_PASSKEY_CRED_LEN)
    pub = decode("public_key", MAX_PASSKEY_PUB_LEN)
    count = passkey.get("sign_count", 0)
    if isinstance(count, bool) or not isinstance(count, int) or count < 0 or count > 2**63 - 1:
        raise AccountError(400, "sign_count 無效")
    return cred, pub, count


class RateLimiter:
    """in-process 滑動視窗限流（骨架版）。每來源一桶；超過 → False（429）。

    程序重啟會清空——骨架階段可接受；資料層階段（Redis TTL）再常態化。
    """

    def __init__(self, max_hits, window_sec):
        self.max_hits = max_hits
        self.window = window_sec
        self._lock = threading.Lock()
        self._hits = {}

    def allow(self, key):
        now = time.time()
        with self._lock:
            hits = [t for t in self._hits.get(key, ()) if t > now - self.window]
            if len(hits) >= self.max_hits:
                self._hits[key] = hits
                return False
            hits.append(now)
            self._hits[key] = hits
            return True


class AccountStore:
    """帳號服務 talks to PostgreSQL（schema dylan_accounts）。

    連線資訊不進 repo：from_env() 讀 DYLAN_ACCOUNT_PG_URL；沒設就用資料層祕密
    PG_USER／PG_DB／PG_PASSWORD（與 ~/.config/dylan-datastore/secrets.env 同源，
    服務程式用 EnvironmentFile 載入）。都沒有 → available=False，端點回 503
    （App 顯示「帳號服務不可用」，不導向主機配對——母規格）。
    """

    def __init__(self, dsn=None):
        self._dsn = dsn
        self._register_rate = RateLimiter(REGISTER_MAX_PER_WINDOW, REGISTER_WINDOW_SEC)

    @classmethod
    def from_env(cls):
        dsn = os.environ.get("DYLAN_ACCOUNT_PG_URL") or None
        if not dsn:
            user = os.environ.get("PG_USER")
            db = os.environ.get("PG_DB")
            pw = os.environ.get("PG_PASSWORD")
            if user and db and pw:
                dsn = f"host=127.0.0.1 dbname={db} user={user} password=***"
        return cls(dsn)

    @property
    def available(self):
        return bool(self._dsn) and HAVE_PSG

    def _connect(self):
        if not self._dsn or psycopg is None:      # available 已查 HAVE_PSG；這裡是雙重保險＋型別窄化
            raise AccountError(503, "帳號服務尚未接線")
        try:
            return psycopg.connect(self._dsn, connect_timeout=5)
        except psycopg.Error as e:
            raise AccountError(503, "帳號服務無法使用") from e

    def _read(self, sql, params=()):
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                cur.execute(sql, params)
                return cur.fetchall()
        finally:
            conn.close()

    def _tx(self, fn):
        """單一交易：fn(conn, cur) 執行並回傳結果；成功 commit、任何例外整筆回復。"""
        if psycopg is None:
            raise AccountError(503, "帳號服務尚未接線")
        conn = self._connect()
        try:
            with conn.transaction():
                with conn.cursor() as cur:
                    return fn(conn, cur)
        except AccountError:
            raise
        except psycopg.Error as e:
            state = getattr(e, "sqlstate", None)
            if state == "55000":       # 停發開關的 trigger 後備閘門
                raise AccountError(503, "新註冊暫時停發中") from e
            if state == "23505":       # 重複（passkey credential_id、票據摘要…）
                raise AccountError(409, "已經存在或已使用，請再試一次") from e
            raise AccountError(500, "帳號服務處理失敗") from e
        finally:
            conn.close()

    def settings(self):
        """(issuing, min_age)。"""
        rows = self._read("SELECT issuing, min_age FROM dylan_accounts.settings WHERE version = 1")
        if not rows:
            raise AccountError(503, "帳號資料層尚未就緒")
        return rows[0]

    def register(self, birth_year, birth_month, passkey, source):
        """建立新帳號（公開自助；不經主機配對、不用存取碼）。

        輸入：出生年、月（只收年與月）；passkey {credential_id, public_key, sign_count}
        （base64url；伺服器只收存、不印、不記）。source：用戶端真實 IP（閘進的
        X-Dylan-Client-IP；速率限制桶）。
        同一交易：people（年齡區間＋確認時間）＋passkeys＋本機裝置憑證＋復原碼票據
        ＋audit。未滿年齡／超限／停發 → 拒絕，伺服器什麼都不存。
        回傳：contact（聊天身分 ID，沿用 talk 格式）、device_id、device_secret、
        recovery_code（明文只回這一次）、recovery_days。
        """
        source = str(source or "")[:64] or "unknown"
        if not self._register_rate.allow(source):
            raise AccountError(429, "註冊嘗試太多次，請稍後再試")
        cred_id, pub_key, sign_count = _parse_passkey(passkey)

        def tx(conn, cur):
            cur.execute("SELECT issuing, min_age FROM dylan_accounts.settings WHERE version = 1 FOR SHARE")
            row = cur.fetchone()
            if row is None:
                raise AccountError(503, "帳號資料層尚未就緒")
            issuing, min_age = row
            band = age_band(birth_year, birth_month, min_age)
            if band is None:
                raise AccountError(403, "目前無法建立帳號")     # 未滿：不說明、不收集資料
            if not issuing:
                raise AccountError(503, "新註冊暫時停發中")
            cid = _rand_id()
            if cur.execute("SELECT 1 FROM talk_contact_profiles WHERE id = %s", (cid,)).fetchone():
                raise AccountError(500, "聯絡人 ID 撞到，請再試一次")   # 機率可忽略；不在交易內重試
            cur.execute("INSERT INTO talk_contact_profiles (id, profile) VALUES (%s, '{}'::jsonb)", (cid,))
            cur.execute("INSERT INTO dylan_accounts.people (contact_id, age_band, age_confirmed_at) "
                        "VALUES (%s, %s, clock_timestamp()) RETURNING id", (cid, band))
            person = cur.fetchone()[0]
            cur.execute("INSERT INTO dylan_accounts.passkeys (credential_id, person_id, public_key, sign_count) "
                        "VALUES (%s, %s, %s, %s)", (cred_id, person, pub_key, sign_count))
            secret_text = base64.urlsafe_b64encode(secrets.token_bytes(32)).decode("ascii")
            cur.execute("INSERT INTO dylan_accounts.devices (person_id, credential_digest) "
                        "VALUES (%s, %s) RETURNING id", (person, digest32(secret_text)))
            dev_id = cur.fetchone()[0]
            code = secrets.token_urlsafe(24)
            cur.execute("INSERT INTO dylan_accounts.tickets (digest, purpose, person_id, expires_at) "
                        "VALUES (%s, 'recovery', %s, clock_timestamp() + %s * interval '1 second')",
                        (digest32(code), person, TICKET_RECOVERY_TTL_SEC))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'registered')", (person,))
            return {"contact": cid, "device_id": str(dev_id),
                    "device_secret": secret_text, "recovery_code": code,
                    "recovery_days": TICKET_RECOVERY_TTL_SEC // 86400}

        return self._tx(tx)

    def redeem(self, code, purpose):
        """兌換一次性代碼：device（新裝置憑證）或 recovery（全數遺失：撤銷全部裝置再發新憑證）。

        代碼就是憑證：伺服器從票據解析人，不信任用戶端給的人員 ID。
        單一交易；redeem.sql 只回傳一列才繼續（停發閘門、未過期、未消耗、未撤銷、
        人員一致）；business 寫入（撤銷舊裝置／建裝置憑證／audit）在同一交易。
        好友邀請（purpose='friend'）在 M4 接線，這裡先不處理。
        """
        code = str(code or "")
        if not code or len(code) > MAX_TOKEN_LEN:
            raise AccountError(400, "兌換碼格式不對")
        if purpose not in ("device", "recovery"):
            raise AccountError(400, "這種代碼不能在這裡兌換")    # friend：M4
        dg = digest32(code)

        def tx(conn, cur):
            cur.execute("SELECT person_id FROM dylan_accounts.tickets WHERE digest = %s AND purpose = %s",
                        (dg, purpose))
            row = cur.fetchone()
            if row is None:
                raise AccountError(404, "這個代碼無效")
            person = row[0]                       # 人由票據在伺服器端解析
            cur.execute(REDEEM_SQL_PSYCOPG, {"digest": dg, "purpose": purpose, "person": person})
            got = cur.fetchall()
            if len(got) != 1:
                raise AccountError(409, "這個代碼已經用過或已失效")
            if purpose == "recovery":
                cur.execute("UPDATE dylan_accounts.devices SET revoked_at = clock_timestamp() "
                            "WHERE person_id = %s AND revoked_at IS NULL", (person,))
            secret_text = base64.urlsafe_b64encode(secrets.token_bytes(32)).decode("ascii")
            cur.execute("INSERT INTO dylan_accounts.devices (person_id, credential_digest) "
                        "VALUES (%s, %s) RETURNING id", (person, digest32(secret_text)))
            dev_id = cur.fetchone()[0]
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, %s)",
                        (person, "redeemed_" + purpose))
            return {"contact": got[0][1], "device_id": str(dev_id), "device_secret": secret_text}

        return self._tx(tx)

    def person_for_token(self, token):
        """裝置憑證（X-Account-Token 明文）→ (device_id, person_id, contact_id)；無效／撤銷／停用 → None。"""
        token = str(token or "")
        if not token or len(token) > MAX_TOKEN_LEN:
            return None
        rows = self._read(
            "SELECT d.id, p.id, p.contact_id FROM dylan_accounts.devices d "
            "JOIN dylan_accounts.people p ON p.id = d.person_id "
            "WHERE d.credential_digest = %s AND d.revoked_at IS NULL AND p.disabled_at IS NULL",
            (digest32(token),))
        return rows[0] if rows else None

    def devices(self, token):
        """這個帳號的有效裝置清單（撤銷／停用不顯示；照 active_devices 的精神）。"""
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        rows = self._read("SELECT id, bound_at FROM dylan_accounts.devices "
                          "WHERE person_id = %s AND revoked_at IS NULL ORDER BY bound_at", (me[1],))
        return [{"id": str(r[0]), "bound": r[1].isoformat()} for r in rows]

    def revoke_device(self, token, device_id):
        """撤銷這個帳號的指定裝置（裝置只能撤銷自己的；與舊 /v1/devices/revoke 同規則）。"""
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        device_id = str(device_id or "")
        try:
            uuid.UUID(device_id)
        except (ValueError, AttributeError):
            raise AccountError(400, "裝置 ID 格式不對")

        def tx(conn, cur):
            cur.execute("UPDATE dylan_accounts.devices SET revoked_at = clock_timestamp() "
                        "WHERE id = %s AND person_id = %s AND revoked_at IS NULL RETURNING id",
                        (device_id, me[1]))
            if cur.fetchone() is None:
                raise AccountError(404, "沒有這台裝置或已經撤銷")
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'device_revoked')",
                        (me[1],))
            return True

        self._tx(tx)
        return True

    def pending_tickets(self, person_id):
        """這個人员未消耗、未撤銷、未過期的票據數（發放上限查核用；與 sandbox 契約同）。"""
        rows = self._read("SELECT count(*) FROM dylan_accounts.tickets "
                          "WHERE person_id = %s AND consumed_at IS NULL AND revoked_at IS NULL "
                          "AND expires_at > clock_timestamp()", (person_id,))
        return rows[0][0]