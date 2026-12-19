"""帳號服務（account_api.py）的測試：python3 account_api_test.py

兩類測試：
- 純邏輯（年齡區間、速率限制、摘要、參數檢查、redeem.sql 契約一致、
  CBOR／COSE 解析、assertion 解碼、challenge store、rp 設定）：哪裡都跑。
- 資料庫整合：需要 PostgreSQL。設了 DYLAN_ACCOUNT_PG（連線字串，指到專供測試的
  資料庫）就直接用它；否則這台有 initdb 就自動起一個一次性集群（暫存目錄、
  只聽 127.0.0.1 隨機埠、測完拆掉）——不碰任何正式資料。皆無 → 資料庫測試 skip。
  Passkey 登入 ceremony（真 ECDSA 簽章＋驗章）也要 cryptography；沒有就 skip 那些項。

基準遷移 002／003 從 git 物件 220fe3df 讀（與 datastore/accounts/test.mjs 同一來源）。
"""
import base64
import glob
import hashlib
import json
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

try:
    from cryptography.hazmat.primitives.asymmetric import ec
    from cryptography.hazmat.primitives.asymmetric.utils import decode_dss_signature, encode_dss_signature
    from cryptography.hazmat.primitives import hashes
    HAVE_CRYPTO = True
except ImportError:
    ec = None
    decode_dss_signature = None
    encode_dss_signature = None
    hashes = None
    HAVE_CRYPTO = False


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
    """依 S1 導入順序：002／003（基準）→ 001_accounts → 002_accounts_age → 003_accounts_admin → 004_accounts_campaigns → 005_accounts_audit_device → 006_accounts_legacy_revoke。"""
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
    with open(os.path.join(ACCOUNTS, "003_accounts_admin.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "004_accounts_campaigns.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "005_accounts_audit_device.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "006_accounts_legacy_revoke.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "007_accounts_incoming_invites.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "008_accounts_stickers.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "009_accounts_dm_media.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "010_accounts_dm_media_files.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "011_dm_media_group.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "012_accounts_friend_tokens_prefs.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "013_account_push_tokens.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "014_account_sound_prefs.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "015_account_blocks_call_log.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    with open(os.path.join(ACCOUNTS, "016_a32_voice_media.sql"), encoding="utf-8") as f:
        cur.execute(f.read())
    conn.commit()


def _b64(data):
    return base64.urlsafe_b64encode(data).decode("ascii")


def _passkey(cred=b"credential-1", pub=b"public-key-material", count=0):
    return {"credential_id": _b64(cred), "public_key": _b64(pub), "sign_count": count}


# ---- 測試用 CBOR／COSE／assertion 產生器（Passkey 登入 ceremony）----

def _cbor_head(major, arg):
    """CBOR 前額編碼（account_api._cbor_decode 的反向，只覆蓋用到的子集）。"""
    if arg < 24:
        return bytes([(major << 5) | arg])
    if arg < 256:
        return bytes([(major << 5) | 24, arg])
    if arg < 65536:
        return bytes([(major << 5) | 25]) + arg.to_bytes(2, "big")
    return bytes([(major << 5) | 26]) + arg.to_bytes(4, "big")


def _cose_p256(x, y, kty=2, crv=1, xlen=32, ylen=32):
    """COSE EC2 P-256 公鑰編碼（標籤照 IANA：kty 鍵 1、alg 鍵 3=-7、crv 鍵 -1、x 鍵 -2、y 鍵 -3）。

    alg=-7（ES256）是 registration_response() 要求的欄位（真實 WebAuthn COSE 金鑰也有）。
    kty／crv／座標長度都是參數——測試用來做「不合規」負樣本。
    """
    out = _cbor_head(5, 5) + _cbor_head(0, 1) + _cbor_head(0, kty)
    out += _cbor_head(0, 3) + _cbor_head(1, 6)        # alg: -7 = -(1+6)
    out += _cbor_head(1, 0) + _cbor_head(0, crv)
    out += _cbor_head(1, 1) + _cbor_head(2, xlen) + x.to_bytes(xlen, "big")
    out += _cbor_head(1, 2) + _cbor_head(2, ylen) + y.to_bytes(ylen, "big")
    return out


# 註冊測試用固定 on-curve P-256 公鑰（COSE EC2）：計算＋庫驗證過、不憑記憶。
# 註冊驗證用純 Python CBOR／曲線檢查，所以註冊測試不需 crypto 函式庫（與 production 路徑一致）。
_LEGACY_TEST_PUB_COSE = base64.urlsafe_b64decode(
    "pAECIAEhWCC4g9mBQkEZCszTu3HFifC35eeKBUzhTN9no9_nDhUu2iJYINI5PNdXqkBOinv0MNz9xmPsS7bGEeFikx18X3ap5Iul")
_TEST_X, _TEST_Y = api._cose_ec2_p256(_LEGACY_TEST_PUB_COSE)
_TEST_PUB_COSE = _cose_p256(_TEST_X, _TEST_Y)          # 同一把鑰匙，補上 alg=-7（ES256）

def _fake_png(width=512, height=512, extra=b""):
    """最小 PNG 標頭（簽章＋IHDR 尺寸）＋padding；帳號貼圖驗證只讀這些。"""
    return (b"\x89PNG\r\n\x1a\n" + (13).to_bytes(4, "big") + b"IHDR"
            + width.to_bytes(4, "big") + height.to_bytes(4, "big")
            + b"\x08\x06\x00\x00\x00" + b"\x00" * 4 + extra)


def _assertion(priv, cred, challenge, count=1, rp_id=None, origin=None,
               ctype="webauthn.get", flags=0x01, tamper=False, der=False):
    """模擬 authenticator 產生登入 assertion（ES256）。

    簽章資料 = authenticatorData || sha256(clientDataJSON)（W3C WebAuthn L2 §7.2）。
    簽章格式：der=True → 標準 DER（Credential Manager 實際回的格式）；否則 raw r‖s
    （64 bytes）。tamper=True 翻轉 r 的一個位元——DER／raw 都結構合法但簽章錯誤，
    負樣本因此一律 401（驗證失敗），不會掉進 400（格式錯誤）。
    """
    rp_id = rp_id or api.DEFAULT_RP_ID
    origin = origin or api.DEFAULT_ORIGIN
    auth = hashlib.sha256(rp_id.encode("utf-8")).digest() + bytes([flags]) + count.to_bytes(4, "big")
    cjson = json.dumps({"type": ctype, "challenge": challenge, "origin": origin,
                        "crossOrigin": False}).encode("utf-8")
    der_sig = priv.sign(auth + hashlib.sha256(cjson).digest(), ec.ECDSA(hashes.SHA256()))
    r, s = decode_dss_signature(der_sig)
    if tamper:
        r ^= 0x1
    sig = encode_dss_signature(r, s) if der else r.to_bytes(32, "big") + s.to_bytes(32, "big")
    return {"credential_id": _b64(cred), "authenticator_data": _b64(auth),
            "client_data_json": _b64(cjson), "signature": _b64(sig)}


def _cbor_enc(v):
    """CBOR 編碼（帳號服務 _cbor_decode 的反向；夠測試產生 attestationObject 用）。"""
    if isinstance(v, bool):
        return bytes([0xF5 if v else 0xF4])
    if isinstance(v, int):
        return _cbor_head(0, v) if v >= 0 else _cbor_head(1, -1 - v)
    if isinstance(v, (bytes, bytearray)):
        return _cbor_head(2, len(v)) + bytes(v)
    if isinstance(v, str):
        b = v.encode("utf-8")
        return _cbor_head(3, len(b)) + b
    if isinstance(v, list):
        return _cbor_head(4, len(v)) + b"".join(_cbor_enc(x) for x in v)
    if isinstance(v, dict):
        return _cbor_head(5, len(v)) + b"".join(_cbor_enc(k) + _cbor_enc(val) for k, val in v.items())
    raise TypeError(type(v))


def _attestation(cred, pub_cose, challenge, count=0, rp_id=None, origin=None,
                 ctype="webauthn.create", flags=0x05, fmt="none", att_stmt=None, at=True):
    """建立註冊 attestation（3 欄位 Codex app 契約）：
    {credential_id, client_data_json, attestation_object}（皆 base64url）。
    attestation_object = CBOR map {fmt, attStmt, authData}；authData =
    rpIdHash(32) + flags + signCount(4) + attestedCredentialData（aaguid 16 + credIdLen + cred + COSE 公鑰）。
    flags 預設 0x05（UP+UV）；at=True 會自動加 AT(0x40) → 0x45（registration_response 要求 UP+UV+AT）。
    參數（rp_id／origin／ctype／flags／count／fmt／att_stmt／at）用來做「不合規」負樣本或特定 sign_count。
    """
    rp_id = rp_id or api.DEFAULT_RP_ID
    origin = origin or api.DEFAULT_ORIGIN
    flags_byte = flags | (0x40 if at else 0x00)
    auth = hashlib.sha256(rp_id.encode("utf-8")).digest() + bytes([flags_byte]) + count.to_bytes(4, "big")
    auth += b"\x00" * 16 + len(cred).to_bytes(2, "big") + cred + pub_cose
    cjson = json.dumps({"type": ctype, "challenge": challenge, "origin": origin,
                        "crossOrigin": False}).encode("utf-8")
    obj = {"fmt": fmt, "attStmt": {} if att_stmt is None else att_stmt, "authData": auth}
    return {"credential_id": _b64(cred), "client_data_json": _b64(cjson),
            "attestation_object": _b64(_cbor_enc(obj))}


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

    def test_parse_attestation(self):
        good = _attestation(b"cred", _TEST_PUB_COSE, "chal", count=0)
        cred, auth, cjson, pub = api._parse_attestation(good)
        self.assertEqual(cred, b"cred")
        self.assertEqual(pub, _TEST_PUB_COSE)
        self.assertEqual(auth[:32], hashlib.sha256(api.DEFAULT_RP_ID.encode("utf-8")).digest())
        self.assertEqual(auth[32] & 0x45, 0x45)
        self.assertEqual(int.from_bytes(auth[33:37], "big"), 0)
        self.assertEqual(json.loads(cjson)["challenge"], "chal")
        # 舊 4 欄位格式（用戶端自拆）→ 400 拒絕（契約已統一成 attestation_object）。
        old_shape = {"credential_id": _b64(b"cred"), "client_data_json": _b64(b"{}"),
                     "authenticator_data": _b64(auth), "public_key": _b64(_TEST_PUB_COSE)}
        with self.assertRaises(api.AccountError) as e:
            api._parse_attestation(old_shape)
        self.assertEqual(e.exception.code, 400)
        self.assertIn("attestation_object", str(e.exception))
        # 拒絕：非 dict、空 dict、缺欄位、壞 base64。
        for bad in [None, {}, {"credential_id": _b64(b"c")},
                    {"credential_id": "not-base64!!", "client_data_json": _b64(b"{}"),
                     "attestation_object": _b64(b"x")},
                    {"credential_id": _b64(b"c"), "client_data_json": _b64(b"{}"),
                     "attestation_object": _b64(b"\xa1\x63fmt\x64none")}]:   # 缺 authData
            with self.assertRaises(api.AccountError) as e:
                api._parse_attestation(bad)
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


class PasskeyCryptoTest(unittest.TestCase):
    """Passkey 登入驗證的純邏輯（無資料庫）：CBOR／COSE 解析、assertion 解碼、
    challenge store、rp 設定、曲線常數交叉驗證、未接線時的 503。"""

    def test_cbor_decode_subset(self):
        # 整數（含負數）、位元組串、地圖的 round-trip；消費位元組數＝全長。
        data = _cose_p256(0x0A0B, 0x0C0D)
        obj, pos = api._cbor_decode(data)
        self.assertEqual(pos, len(data))
        self.assertEqual(obj[1], 2)                       # kty = EC2
        self.assertEqual(obj[-1], 1)                      # crv = P-256
        self.assertEqual(obj[-2], (0x0A0B).to_bytes(32, "big"))
        self.assertEqual(obj[-3], (0x0C0D).to_bytes(32, "big"))
        # 拒絕：不定長度、過深巢狀（>6 層）、空資料。
        with self.assertRaises(ValueError):
            api._cbor_decode(b"\x5f")
        with self.assertRaises(ValueError):
            api._cbor_decode(b"\x81" * 8)
        with self.assertRaises(ValueError):
            api._cbor_decode(b"")

    def test_cose_ec2_p256_parse(self):
        x = int.from_bytes(bytes(range(32)), "big")
        y = int.from_bytes(bytes(range(32, 64)), "big")
        self.assertEqual(api._cose_ec2_p256(_cose_p256(x, y)), (x, y))
        # 拒絕：kty 非 2、crv 非 1、座標長度非 32、不是地圖、有殘留資料、空資料。
        with self.assertRaises(ValueError):
            api._cose_ec2_p256(_cose_p256(x, y, kty=1))
        with self.assertRaises(ValueError):
            api._cose_ec2_p256(_cose_p256(x, y, crv=2))
        with self.assertRaises(ValueError):
            api._cose_ec2_p256(_cose_p256(1, 2, xlen=31, ylen=31))
        with self.assertRaises(ValueError):
            api._cose_key(_cbor_head(4, 1) + _cbor_head(0, 1))       # 陣列不是地圖
        with self.assertRaises(ValueError):
            api._cose_key(_cose_p256(x, y) + b"\x00")                # 殘留資料
        with self.assertRaises(ValueError):
            api._cose_ec2_p256(b"")

    @unittest.skipUnless(HAVE_CRYPTO, "沒有 cryptography；曲線常數交叉驗證跳過")
    def test_curve_constants_match_library(self):
        # p 用定義式算、b 是常數——用函式庫產生的點交叉驗證（防記憶常數打錯字）。
        priv = ec.generate_private_key(ec.SECP256R1())
        nums = priv.public_key().public_numbers()
        self.assertTrue(api._p256_on_curve(nums.x, nums.y))
        self.assertEqual((nums.y * nums.y - nums.x * nums.x * nums.x + 3 * nums.x) % api._P256_P,
                         api._P256_B)
        # 不在曲線上的點：拒絕（invalid-curve 防護）。
        self.assertFalse(api._p256_on_curve(nums.x, (nums.y + 1) % api._P256_P))
        with self.assertRaises(ValueError):
            api._ec_public_key(nums.x, (nums.y + 1) % api._P256_P)

    def test_parse_assertion(self):
        auth = hashlib.sha256(b"rp").digest() + b"\x01" + (9).to_bytes(4, "big")
        cjson = json.dumps({"type": "webauthn.get"}).encode()
        sig = bytes(range(64))
        good = {"credential_id": _b64(b"cred"), "authenticator_data": _b64(auth),
                "client_data_json": _b64(cjson), "signature": _b64(sig)}
        self.assertEqual(api._parse_assertion(good), (b"cred", auth, cjson, sig))
        # 拒絕：非 dict、壞 base64、簽章非 64 bytes、authenticatorData 短於 37。
        for bad in [None, {}, dict(good, signature=_b64(bytes(63))),
                    dict(good, authenticator_data=_b64(auth[:36])),
                    dict(good, credential_id="not-base64!!")]:
            with self.assertRaises(api.AccountError) as e:
                api._parse_assertion(bad)
            self.assertEqual(e.exception.code, 400)

    @unittest.skipUnless(HAVE_CRYPTO, "沒有 cryptography；ES256 簽章解析測試跳過")
    def test_es256_rs_der_and_raw(self):
        # ES256 簽章解析：標準 DER（Credential Manager 實際回的格式）與
        # raw r‖s（恰 64 bytes）都收；其他（空、截斷 DER、垃圾）→ ValueError。
        # 驗章由呼叫端用函式庫 encode_dss_signature——不自訂格式。
        priv = ec.generate_private_key(ec.SECP256R1())
        der = priv.sign(b"sign-this-payload", ec.ECDSA(hashes.SHA256()))
        r, s = decode_dss_signature(der)
        raw = r.to_bytes(32, "big") + s.to_bytes(32, "big")
        self.assertEqual(api._es256_rs(der), (r, s))          # 標準 DER
        self.assertEqual(api._es256_rs(raw), (r, s))          # raw r‖s 相容
        self.assertNotEqual(len(der), 64)                     # P-256 DER ≠ 64 bytes（與 raw 區隔）
        for bad in [b"", b"\x30\x00", bytes(range(70))]:      # 空／截斷 DER／70 bytes 垃圾
            with self.assertRaises(ValueError):
                api._es256_rs(bad)

    def test_challenge_store(self):
        cs = api.ChallengeStore(ttl=0.05, cap=3)
        t1 = cs.issue("rp.example")
        self.assertGreaterEqual(len(t1), 40)               # 32 位元組的 base64url 文字
        self.assertIsNotNone(cs.consume(t1))
        self.assertIsNone(cs.consume(t1))                  # 單次使用
        t2 = cs.issue("rp.example")
        time.sleep(0.1)
        self.assertIsNone(cs.consume(t2))                  # 過期
        self.assertIsNone(cs.consume(""))                  # 空字串
        self.assertIsNone(cs.consume("x" * 200))           # 過長字串
        # 超過上限移除最舊的。
        cs2 = api.ChallengeStore(ttl=60, cap=3)
        ts = [cs2.issue("r") for _ in range(4)]
        self.assertIsNone(cs2.consume(ts[0]))
        for t in ts[1:]:
            self.assertIsNotNone(cs2.consume(t))

    def test_rp_settings(self):
        saved = {k: os.environ.get(k) for k in ("DYLAN_ACCOUNT_RP_ID", "DYLAN_ACCOUNT_ORIGINS")}
        try:
            for k in saved:
                os.environ.pop(k, None)
            self.assertEqual(api._rp_settings(), (api.DEFAULT_RP_ID, (api.DEFAULT_ORIGIN,)))
            os.environ["DYLAN_ACCOUNT_RP_ID"] = "example.org"
            os.environ["DYLAN_ACCOUNT_ORIGINS"] = "https://a.example,https://b.example"
            self.assertEqual(api._rp_settings(), ("example.org", ("https://a.example", "https://b.example")))
        finally:
            for k, v in saved.items():
                if v is not None:
                    os.environ[k] = v

    def test_login_endpoints_need_service(self):
        # 未接線（沒有 DSN）→ 兩個登入端點都 503（不崩、不發 challenge）。
        store = api.AccountStore(None)
        with self.assertRaises(api.AccountError) as e:
            store.login_begin("1.2.3.4")
        self.assertEqual(e.exception.code, 503)
        with self.assertRaises(api.AccountError) as e:
            store.login_verify({"credential_id": _b64(b"x")}, "1.2.3.4")
        self.assertEqual(e.exception.code, 503)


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
        self.media_tmp = tempfile.mkdtemp(prefix="dylan-media-test-")
        self.store = api.AccountStore(self.dsn, media_dir=self.media_tmp)
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("TRUNCATE dylan_accounts.people, dylan_accounts.passkeys, "
                        "dylan_accounts.devices, dylan_accounts.tickets, dylan_accounts.audit, "
                        "dylan_accounts.incoming_invites, dylan_accounts.sticker_files, "
                        "dylan_accounts.sticker_packs, dylan_accounts.dm_media, "
                        "dylan_accounts.friend_tokens, dylan_accounts.friend_token_settings, "
                        "dylan_accounts.prefs, dylan_accounts.contact_hashes, "
                        "dylan_accounts.push_tokens, dylan_accounts.sound_prefs, "
                "dylan_accounts.blocks, dylan_accounts.call_log")
            cur.execute("DELETE FROM talk_contact_relationships")   # 先清好友關係，再清 profiles（FK）
            cur.execute("DELETE FROM talk_contact_profiles WHERE id NOT IN ('old', 'peer')")
            cur.execute("UPDATE dylan_accounts.settings SET issuing = true, min_age = 13 WHERE version = 1")
            conn.commit()
        finally:
            conn.close()

    def tearDown(self):
        shutil.rmtree(getattr(self, "media_tmp", ""), ignore_errors=True)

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
        # 完整註冊 ceremony：register_begin 取 challenge → 固定 on-curve 公鑰 attestation → register。
        # 不需 crypto 函式庫（公鑰預先計算過）；與 production 註冊路徑一致。
        begin = self.store.register_begin(source)
        att = _attestation(cred, _TEST_PUB_COSE, begin["challenge"], count=0)
        return self.store.register(birth[0], birth[1], att, source)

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
            self._register(source="10.0.0.2", birth=CHILD)     # ceremony 過、未滿 → 403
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
            self._register(source="10.0.0.5", birth=TEEN)
        self._register(source="10.0.0.6", birth=(NOW.tm_year - 16, NOW.tm_mon), cred=b"cred-2")
        band = self._rows("SELECT age_band FROM dylan_accounts.people")[0][0]
        self.assertEqual(band, "13-17")

    def test_duplicate_passkey_rolls_back_everything(self):
        self._register(source="10.0.0.7", cred=b"same-credential")
        with self.assertRaises(api.AccountError) as e:      # 同一 credential_id 再註冊 → 409
            self._register(source="10.0.0.8", birth=(ADULT[0] - 1, ADULT[1]), cred=b"same-credential")
        self.assertEqual(e.exception.code, 409)
        # 第二個註冊的人整筆回復：沒有 people／devices／tickets／Profile 殘留。
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.people"), 1)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.devices"), 1)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.tickets"), 1)
        self.assertEqual(self._count("SELECT count(*) FROM talk_contact_profiles"), 3)    # old＋peer＋第一個人

    def test_register_begin(self):
        # register_begin：發單次 challenge（rp_id／expires_in／長度正確）；拿到後可註冊。
        begin = self.store.register_begin("10.0.0.30")
        self.assertEqual(begin["rp_id"], api.DEFAULT_RP_ID)
        self.assertEqual(begin["expires_in"], api.CHALLENGE_TTL_SEC)
        self.assertGreaterEqual(len(begin["challenge"]), 40)
        att = _attestation(b"cred-begin", _TEST_PUB_COSE, begin["challenge"], count=0)
        res = self.store.register(ADULT[0], ADULT[1], att, "10.0.0.30")
        self.assertEqual(len(res["contact"]), api.CONTACT_ID_LEN)
        # 同一 challenge 重放 → 已消耗 → 400。
        att2 = _attestation(b"cred-begin2", _TEST_PUB_COSE, begin["challenge"], count=0)
        with self.assertRaises(api.AccountError) as e:
            self.store.register(ADULT[0], ADULT[1], att2, "10.0.0.31")
        self.assertEqual(e.exception.code, 400)

    def test_register_rejects_bad_attestation(self):
        # 每種無效 attestation 都是同一 400（不洩漏哪一步失敗）；什麼都不存。
        def expect_400(att, source):
            with self.assertRaises(api.AccountError) as e:
                self.store.register(ADULT[0], ADULT[1], att, source)
            self.assertEqual(e.exception.code, 400)
        # 錯誤 challenge（不是本服務發的）。
        expect_400(_attestation(b"c1", _TEST_PUB_COSE, "not-a-server-challenge"), "10.0.0.32")
        # origin 不在准許清單。
        b = self.store.register_begin("10.0.0.33")
        expect_400(_attestation(b"c2", _TEST_PUB_COSE, b["challenge"], origin="https://evil.example"), "10.0.0.33")
        # rp_id 不合（authenticatorData 的 rpIdHash）。
        b = self.store.register_begin("10.0.0.34")
        expect_400(_attestation(b"c3", _TEST_PUB_COSE, b["challenge"], rp_id="evil.example"), "10.0.0.34")
        # type 不是 webauthn.create。
        b = self.store.register_begin("10.0.0.35")
        expect_400(_attestation(b"c4", _TEST_PUB_COSE, b["challenge"], ctype="webauthn.get"), "10.0.0.35")
        # userPresent 未設。
        b = self.store.register_begin("10.0.0.36")
        expect_400(_attestation(b"c5", _TEST_PUB_COSE, b["challenge"], flags=0x00), "10.0.0.36")
        # 公鑰不在曲線上（invalid-curve 防護；純 Python 構造離曲線點）。
        b = self.store.register_begin("10.0.0.37")
        x, y = api._cose_ec2_p256(_TEST_PUB_COSE)
        expect_400(_attestation(b"c6", _cose_p256(x, (y + 1) % api._P256_P), b["challenge"]), "10.0.0.37")
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.people"), 0)

    def test_register_attestation_object_contract_regressions(self):
        # 3 欄位 attestation_object 契約的回歸：非 CBOR／fmt≠none／attStmt 非空／
        # credential_id 不符／authData 缺 UV／AT 位／舊 4 欄位格式 → 一律 400，不存資料。
        def expect_400(att, source):
            with self.assertRaises(api.AccountError) as e:
                self.store.register(ADULT[0], ADULT[1], att, source)
            self.assertEqual(e.exception.code, 400)
        b = self.store.register_begin("10.0.12.1")
        expect_400(_attestation(b"c1", _TEST_PUB_COSE, b["challenge"], fmt="packed"), "10.0.12.1")
        b = self.store.register_begin("10.0.12.2")
        expect_400(_attestation(b"c2", _TEST_PUB_COSE, b["challenge"], att_stmt={"alg": -7}), "10.0.12.2")
        b = self.store.register_begin("10.0.12.3")
        # 非 CBOR 的 attestation_object
        cjson = json.dumps({"type": "webauthn.create", "challenge": b["challenge"],
                            "origin": api.DEFAULT_ORIGIN, "crossOrigin": False}).encode()
        expect_400({"credential_id": _b64(b"c3"), "client_data_json": _b64(cjson),
                    "attestation_object": _b64(b"not-cbor-bytes")}, "10.0.12.3")
        # 外層 credential_id 與 authData 裡的不一致
        b = self.store.register_begin("10.0.12.4")
        att = _attestation(b"real-cred", _TEST_PUB_COSE, b["challenge"])
        att["credential_id"] = _b64(b"other-cred")
        expect_400(att, "10.0.12.4")
        # 缺 UV 位（flags UP+AT）→ 400（移植的 registration_response 政策）
        b = self.store.register_begin("10.0.12.5")
        expect_400(_attestation(b"c5", _TEST_PUB_COSE, b["challenge"], flags=0x01), "10.0.12.5")
        # 舊 4 欄位格式（舊 S1／Mac）→ 400
        b = self.store.register_begin("10.0.12.6")
        old_shape = _attestation(b"c6", _TEST_PUB_COSE, b["challenge"])
        cred, auth, cj, pub = api._parse_attestation(old_shape)
        old_request = {"credential_id": _b64(cred), "client_data_json": _b64(cj),
                       "authenticator_data": _b64(auth), "public_key": _b64(pub)}
        expect_400(old_request, "10.0.12.6")
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.people"), 0)

    def test_challenge_is_unpadded_base64url(self):
        # WebAuthn 的 challenge 是 base64url 無填充；Android clientDataJSON 會用無填充，
        # 伺服器若發帶 "=" 的字串，真機會在 challenge 比對失敗（challenge 無效或已過期）。
        b = self.store.register_begin("10.0.15.1")
        self.assertEqual(len(b["challenge"]), 43)
        self.assertNotIn("=", b["challenge"])
        # 用戶端若回帶填充的等價字串也接受（consume 正規化）
        att = _attestation(b"pad-cred", _TEST_PUB_COSE, b["challenge"] + "=")
        res = self.store.register(ADULT[0], ADULT[1], att, "10.0.15.1")
        self.assertEqual(len(res["contact"]), api.CONTACT_ID_LEN)
        # login_begin／claim_begin 也是無填充
        lb = self.store.login_begin("10.0.15.2")
        self.assertNotIn("=", lb["challenge"])
        self.assertEqual(len(lb["challenge"]), 43)

    def test_register_accepts_configured_android_origin(self):
        # Android 原生 App（Credential Manager）的 clientDataJSON.origin 是
        # android:apk-key-hash:<簽章憑證 SHA-256 base64url>；由 DYLAN_ACCOUNT_ORIGINS 設定放行
        # （正式站放的是 debug 簽章憑證算出的那個值）。沒設定時要拒絕。
        origin = "android:apk-key-hash:OB_i-aswOC-J0E9Tz8WBO7RUdwHp-zsPhml31l1uazU"
        b = self.store.register_begin("10.0.14.1")
        att = _attestation(b"android-cred", _TEST_PUB_COSE, b["challenge"], origin=origin)
        with self.assertRaises(api.AccountError) as e:
            self.store.register(ADULT[0], ADULT[1], att, "10.0.14.1")
        self.assertEqual(e.exception.code, 400)
        self.assertIn("origin=", e.exception.log)
        saved = os.environ.get("DYLAN_ACCOUNT_ORIGINS")
        try:
            os.environ["DYLAN_ACCOUNT_ORIGINS"] = api.DEFAULT_ORIGIN + "," + origin
            b = self.store.register_begin("10.0.14.2")
            att = _attestation(b"android-cred2", _TEST_PUB_COSE, b["challenge"], origin=origin)
            res = self.store.register(ADULT[0], ADULT[1], att, "10.0.14.2")
            self.assertEqual(len(res["contact"]), api.CONTACT_ID_LEN)
            self.assertIn("device_secret", res)
        finally:
            if saved is None:
                os.environ.pop("DYLAN_ACCOUNT_ORIGINS", None)
            else:
                os.environ["DYLAN_ACCOUNT_ORIGINS"] = saved

    def test_register_uv_policy(self):
        # 明訂 UV 政策：REQUIRE_UV=True → 註冊需 userVerified（0x04）；缺 → 400。
        # 預設 False → 只要求 userPresent（與登入現行行為一致）。
        old = api.REQUIRE_UV
        try:
            api.REQUIRE_UV = True
            b = self.store.register_begin("10.0.0.40")
            with self.assertRaises(api.AccountError) as e:      # flags=0x01 只 UP、無 UV → 400
                self.store.register(ADULT[0], ADULT[1],
                                    _attestation(b"c-uv", _TEST_PUB_COSE, b["challenge"], flags=0x01),
                                    "10.0.0.40")
            self.assertEqual(e.exception.code, 400)
            b = self.store.register_begin("10.0.0.41")
            res = self.store.register(ADULT[0], ADULT[1],       # flags=0x05 UP+UV → 成功
                                      _attestation(b"c-uv2", _TEST_PUB_COSE, b["challenge"], flags=0x05),
                                      "10.0.0.41")
            self.assertEqual(len(res["contact"]), api.CONTACT_ID_LEN)
        finally:
            api.REQUIRE_UV = old

    def test_reissue_recovery_code(self):
        # 補發／重置復原碼：已登入裝置（X-Account-Token）可重設；舊未用復原碼立即失效，新碼可兌換。
        a = self._register(source="10.0.17.1", cred=b"cred-rec")
        old_code = a["recovery_code"]
        out = self.store.reissue_recovery_code(a["device_secret"], "10.0.17.2")
        self.assertNotEqual(out["recovery_code"], old_code)
        self.assertGreater(len(out["recovery_code"]), 20)
        self.assertEqual(out["recovery_days"], api.TICKET_RECOVERY_TTL_SEC // 86400)
        # 舊碼已被撤銷 → 409（不能再用）
        with self.assertRaises(api.AccountError) as e:
            self.store.redeem(old_code, "recovery")
        self.assertEqual(e.exception.code, 409)
        # 新碼兌換：撤銷全部裝置＋新裝置憑證；舊 token 之後 401
        res = self.store.redeem(out["recovery_code"], "recovery")
        self.assertEqual(res["contact"], a["contact"])
        self.assertIsNone(self.store.person_for_token(a["device_secret"]))
        self.assertIsNotNone(self.store.person_for_token(res["device_secret"]))
        # 憑證無效 → 401
        for bad in ("", "bad-token", "x" * 5000):
            with self.assertRaises(api.AccountError) as e:
                self.store.reissue_recovery_code(bad, "10.0.17.3")
            self.assertEqual(e.exception.code, 401)
        # 新裝置可再補發一次（舊新碼 consumed，不影響）
        out2 = self.store.reissue_recovery_code(res["device_secret"], "10.0.17.4")
        self.assertNotEqual(out2["recovery_code"], out["recovery_code"])
        events = [r[0] for r in self._rows("SELECT event FROM dylan_accounts.audit WHERE event = 'recovery_reissued'")]
        self.assertEqual(len(events), 2)
        # 重設不會讓 old 舊碼復活；未用票據只剩一張未撤銷
        n_active = self._count("SELECT count(*) FROM dylan_accounts.tickets WHERE purpose = 'recovery' "
                               "AND consumed_at IS NULL AND revoked_at IS NULL")
        self.assertEqual(n_active, 1)

    def test_friends_and_logout(self):
        # GET /v1/accounts/friends：好友清單（只回雙向 peers、自己的 contact）。
        a = self._register(source="10.0.16.1", cred=b"cred-fa")
        b = self._register(source="10.0.16.2", cred=b"cred-fb")
        inv = self.store.create_invite(a["device_secret"], "10.0.16.10")
        self.store.accept_invite(b["device_secret"], inv["code"])
        fa = self.store.friends(a["device_secret"])
        self.assertEqual(fa, {"contact": a["contact"], "friends": [b["contact"]],
                              "profiles": {b["contact"]: {"name": ""}}})
        fb = self.store.friends(b["device_secret"])
        self.assertEqual(fb, {"contact": b["contact"], "friends": [a["contact"]],
                              "profiles": {a["contact"]: {"name": ""}}})
        with self.assertRaises(api.AccountError) as e:
            self.store.friends("bad-token")
        self.assertEqual(e.exception.code, 401)
        # 登出本機：撤銷呼叫端這台裝置＋audit('logout')；之後舊 token 401、其他裝置不受影響。
        out = self.store.logout(a["device_secret"])
        self.assertEqual(out, {"ok": True})
        self.assertIsNone(self.store.person_for_token(a["device_secret"]))
        self.assertIsNotNone(self.store.person_for_token(b["device_secret"]))
        events = [r[0] for r in self._rows("SELECT event FROM dylan_accounts.audit WHERE event = 'logout'")]
        self.assertEqual(len(events), 1)
        with self.assertRaises(api.AccountError) as e:
            self.store.logout(a["device_secret"])
        self.assertEqual(e.exception.code, 401)

    def test_invite_create_and_accept(self):
        # 邀請者 A 建立邀請、受邀請者 B 兌換 → 雙向 'peers'＋audit＋票據消耗。
        a = self._register(source="10.0.2.1", cred=b"cred-a")
        b = self._register(source="10.0.2.2", cred=b"cred-b")
        inv = self.store.create_invite(a["device_secret"], "10.0.2.10")
        self.assertGreater(len(inv["code"]), 20)
        self.assertEqual(inv["expires_in"], api.TICKET_FRIEND_TTL_SEC)
        res = self.store.accept_invite(b["device_secret"], inv["code"])
        self.assertEqual(res["friend_contact"], a["contact"])          # B 拿到 A 的 contact
        # 雙向 'peers'：A↔B（position 從 1 起）。
        peers = {(r[0], r[3]) for r in self._rows(
            "SELECT contact_id, kind, position, peer_id FROM talk_contact_relationships "
            "WHERE kind = 'peers'")}
        self.assertIn((a["contact"], b["contact"]), peers)
        self.assertIn((b["contact"], a["contact"]), peers)
        # audit：invite_created（A）＋friend_accepted（B）；票據已消耗。
        events = {r[0] for r in self._rows("SELECT event FROM dylan_accounts.audit")}
        self.assertIn("invite_created", events)
        self.assertIn("friend_accepted", events)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.tickets "
                                     "WHERE purpose = 'friend' AND consumed_at IS NOT NULL"), 1)

    def test_invite_rejects_bad(self):
        a = self._register(source="10.0.2.3", cred=b"cred-c")
        b = self._register(source="10.0.2.4", cred=b"cred-d")
        # 不存在的邀請代碼 → 404。
        with self.assertRaises(api.AccountError) as e:
            self.store.accept_invite(b["device_secret"], "no-such-code")
        self.assertEqual(e.exception.code, 404)
        # 自我邀請（A 邀、A 兌換）→ redeem.sql friend 分支 p.id <> $3 不過 → 409。
        inv = self.store.create_invite(a["device_secret"], "10.0.2.11")
        with self.assertRaises(api.AccountError) as e:
            self.store.accept_invite(a["device_secret"], inv["code"])
        self.assertEqual(e.exception.code, 409)
        # 正常兌換 → 成功；同一代碼再兌換 → 409（已消耗）。
        res = self.store.accept_invite(b["device_secret"], inv["code"])
        self.assertEqual(res["friend_contact"], a["contact"])
        with self.assertRaises(api.AccountError) as e:
            self.store.accept_invite(b["device_secret"], inv["code"])
        self.assertEqual(e.exception.code, 409)
        # 已經是好友：A 再建邀請、B 再兌換 → 409（交易回復、票據保留未消耗）。
        inv2 = self.store.create_invite(a["device_secret"], "10.0.2.12")
        with self.assertRaises(api.AccountError) as e:
            self.store.accept_invite(b["device_secret"], inv2["code"])
        self.assertEqual(e.exception.code, 409)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.tickets "
                                     "WHERE purpose = 'friend' AND digest = %s "
                                     "AND consumed_at IS NULL", (api.digest32(inv2["code"]),)), 1)

    def test_group_media_and_report(self):
        # A19：群組媒體（群組歸屬、類型檢查、不能當 DM 媒體讀）；A15：檢舉 audit。
        a = self._register(source="10.0.21.1", cred=b"cred-gm-a")
        b = self._register(source="10.0.21.2", cred=b"cred-gm-b")
        jpg = b"\xff\xd8\xff\xe0" + b"groupjpeg" * 8
        res = self.store.create_group_media(a["device_secret"], "grp1", {
            "kind": "photo", "mime": "image/jpeg", "name": "g.jpg", "bytes_base64": _b64(jpg)})
        mid = res["media_id"]
        self.assertEqual(self.store.get_group_media(a["device_secret"], "grp1", mid), (jpg, "image/jpeg"))
        # account_api 只看 group_gid；server 會先驗群組成員
        self.assertEqual(self.store.get_group_media(b["device_secret"], "grp1", mid), (jpg, "image/jpeg"))
        for fn, code in (
            (lambda: self.store.get_group_media(a["device_secret"], "grp2", mid), 404),
            (lambda: self.store.get_dm_media(a["device_secret"], mid), 404),
            (lambda: self.store.dm_media_check(a["device_secret"], mid, "photo"), 404),
            (lambda: self.store.group_media_check(b["device_secret"], "grp1", mid, "photo"), 403),
            (lambda: self.store.group_media_check(a["device_secret"], "grp2", mid, "photo"), 404),
            (lambda: self.store.group_media_check(a["device_secret"], "grp1", mid, "video"), 400),
        ):
            with self.assertRaises(api.AccountError) as e:
                fn()
            self.assertEqual(e.exception.code, code)
        info = self.store.group_media_check(a["device_secret"], "grp1", mid, "photo")
        self.assertEqual(info["media_id"], mid)
        self.assertFalse(info["has_thumb"])
        before = self._count("SELECT count(*) FROM dylan_accounts.audit WHERE event = 'reported'")
        self.assertEqual(self.store.report(a["device_secret"], {"peer": "x", "seq": 1, "reason": "spam"}),
                         {"ok": True})
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.audit WHERE event = 'reported'"), before + 1)
        for bad in ({"peer": "x", "seq": 1, "reason": ""}, {"peer": "x", "seq": -1, "reason": "r"},
                    {"peer": "x", "seq": "1", "reason": "r"}):
            with self.assertRaises(api.AccountError) as e:
                self.store.report(a["device_secret"], bad)
            self.assertEqual(e.exception.code, 400)
        with self.assertRaises(api.AccountError) as e:
            self.store.report("bad-token", {"peer": "x", "seq": 1, "reason": "r"})
        self.assertEqual(e.exception.code, 401)

    def test_dm_media_lifecycle(self):
        # A14：DM 照片／影片上傳、權限讀取、縮圖、送訊前檢查、格式與配額。
        a = self._register(source="10.0.20.1", cred=b"cred-md-a")
        b = self._register(source="10.0.20.2", cred=b"cred-md-b")
        c = self._register(source="10.0.20.3", cred=b"cred-md-c")
        inv = self.store.create_invite(a["device_secret"], "10.0.20.10")
        self.store.accept_invite(b["device_secret"], inv["code"])
        jpg = b"\xff\xd8\xff\xe0" + b"jpegdata" * 10
        png = _fake_png(512, 512, b"p")
        webp = b"RIFF" + (20).to_bytes(4, "little") + b"WEBPVP8 " + b"x" * 16
        mp4 = b"\x00\x00\x00\x18ftypmp42" + b"video" * 50
        thumb = b"\xff\xd8\xff\xe0" + b"thumb" * 20
        # 照片（JPEG）上傳；沒附縮圖 ok
        res = self.store.create_dm_media(a["device_secret"], {
            "kind": "photo", "mime": "image/jpeg", "name": "a.jpg", "bytes_base64": _b64(jpg)})
        self.assertEqual(res["kind"], "photo")
        self.assertEqual(res["bytes"], len(jpg))
        mid = res["media_id"]
        # 自己與好友可讀原檔；非好友 404；照片無縮圖 → 404
        self.assertEqual(self.store.get_dm_media(a["device_secret"], mid), (jpg, "image/jpeg"))
        self.assertEqual(self.store.get_dm_media(b["device_secret"], mid), (jpg, "image/jpeg"))
        for tok, fn in ((c["device_secret"], lambda: self.store.get_dm_media(c["device_secret"], mid)),
                        (a["device_secret"], lambda: self.store.get_dm_media(a["device_secret"], mid, thumb=True))):
            with self.assertRaises(api.AccountError) as e:
                fn()
            self.assertEqual(e.exception.code, 404)
        # PNG／WebP 也收
        for mime, data in (("image/png", png), ("image/webp", webp)):
            r = self.store.create_dm_media(a["device_secret"], {
                "kind": "photo", "mime": mime, "bytes_base64": _b64(data)})
            self.assertEqual(r["kind"], "photo")
        # 影片要縮圖；有縮圖才成功；thumb 可讀
        with self.assertRaises(api.AccountError) as e:
            self.store.create_dm_media(a["device_secret"], {
                "kind": "video", "mime": "video/mp4", "bytes_base64": _b64(mp4)})
        self.assertEqual(e.exception.code, 400)
        with self.assertRaises(api.AccountError) as e:
            self.store.create_dm_media(a["device_secret"], {
                "kind": "video", "mime": "video/mp4", "bytes_base64": _b64(mp4),
                "thumb_base64": _b64(png)})
        self.assertEqual(e.exception.code, 400)
        rv = self.store.create_dm_media(a["device_secret"], {
            "kind": "video", "mime": "video/mp4", "name": "v.mp4", "bytes_base64": _b64(mp4),
            "thumb_base64": _b64(thumb), "dur": 3.5})
        self.assertEqual(rv["kind"], "video")
        self.assertEqual(rv["dur"], 3.5)
        vid = rv["media_id"]
        self.assertEqual(self.store.get_dm_media(b["device_secret"], vid), (mp4, "video/mp4"))
        self.assertEqual(self.store.get_dm_media(b["device_secret"], vid, thumb=True), (thumb, "image/jpeg"))
        # 送訊前檢查：自己的才行、類型要對
        info = self.store.dm_media_check(a["device_secret"], vid, "video")
        self.assertEqual(info["kind"], "video")
        self.assertTrue(info["has_thumb"])
        self.assertEqual(info["dur"], 3.5)
        with self.assertRaises(api.AccountError) as e:
            self.store.dm_media_check(a["device_secret"], vid, "photo")
        self.assertEqual(e.exception.code, 400)
        with self.assertRaises(api.AccountError) as e:
            self.store.dm_media_check(b["device_secret"], vid, "video")
        self.assertEqual(e.exception.code, 403)
        with self.assertRaises(api.AccountError) as e:
            self.store.dm_media_check(a["device_secret"], "00000000-0000-0000-0000-000000000000", "photo")
        self.assertEqual(e.exception.code, 404)
        # 格式／大小／配額
        for bad in (
            {"kind": "photo", "mime": "image/gif", "bytes_base64": _b64(jpg)},
            {"kind": "photo", "mime": "image/jpeg", "bytes_base64": _b64(png)},
            {"kind": "video", "mime": "video/mp4", "bytes_base64": _b64(jpg),
             "thumb_base64": _b64(thumb)},
            {"kind": "video", "mime": "video/mp4", "bytes_base64": _b64(mp4),
             "thumb_base64": _b64(thumb), "dur": -1},
        ):
            with self.assertRaises(api.AccountError) as e:
                self.store.create_dm_media(a["device_secret"], bad)
            self.assertEqual(e.exception.code, 400)
        huge = b"\xff\xd8\xff\xe0" + b"x" * (10 * 1024 * 1024)
        with self.assertRaises(api.AccountError) as e:
            self.store.create_dm_media(a["device_secret"], {
                "kind": "photo", "mime": "image/jpeg", "bytes_base64": _b64(huge)})
        self.assertEqual(e.exception.code, 413)
        old_quota = api.DM_MEDIA_QUOTA_BYTES
        try:
            api.DM_MEDIA_QUOTA_BYTES = 1
            with self.assertRaises(api.AccountError) as e:
                self.store.create_dm_media(a["device_secret"], {
                    "kind": "photo", "mime": "image/jpeg", "bytes_base64": _b64(jpg)})
            self.assertEqual(e.exception.code, 413)
        finally:
            api.DM_MEDIA_QUOTA_BYTES = old_quota
        with self.assertRaises(api.AccountError) as e:
            self.store.create_dm_media("bad-token", {"kind": "photo"})
        self.assertEqual(e.exception.code, 401)
        # 儲存目錄不可寫（例如 systemd ProtectSystem=strict 沒放 ReadWritePaths）→ 503，且不改 DB
        blocker = os.path.join(self.media_tmp, "blocker")
        with open(blocker, "wb") as f:
            f.write(b"x")
        bad_store = api.AccountStore(self.dsn, media_dir=blocker)
        before = self._count("SELECT count(*) FROM dylan_accounts.dm_media")
        with self.assertRaises(api.AccountError) as e:
            bad_store.create_dm_media(a["device_secret"], {
                "kind": "photo", "mime": "image/jpeg", "bytes_base64": _b64(jpg)})
        self.assertEqual(e.exception.code, 503)
        self.assertIn("errno=", e.exception.log)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.dm_media"), before)

    def test_sticker_packs_lifecycle(self):
        # A12：建立／列表／詳情／PNG／發布給好友／刪除＋權限與格式驗證。
        a = self._register(source="10.0.19.1", cred=b"cred-st-a")
        b = self._register(source="10.0.19.2", cred=b"cred-st-b")
        c = self._register(source="10.0.19.3", cred=b"cred-st-c")
        inv = self.store.create_invite(a["device_secret"], "10.0.19.10")
        self.store.accept_invite(b["device_secret"], inv["code"])
        png1 = _fake_png(512, 512, b"one")
        png2 = _fake_png(512, 512, b"two")
        res = self.store.create_sticker_pack(a["device_secret"], {
            "title": "我的貼圖", "stickers": [
                {"id": "s_1", "label": "笑臉", "png_base64": _b64(png1)},
                {"id": "s-2", "label": "", "png_base64": _b64(png2).replace("", "\n")},
            ]})
        self.assertEqual(res["count"], 2)
        pack_id = res["pack_id"]
        # 列表（自己的）
        packs = self.store.list_sticker_packs(a["device_secret"])["packs"]
        self.assertEqual(len(packs), 1)
        self.assertEqual(packs[0]["id"], pack_id)
        self.assertEqual(packs[0]["title"], "我的貼圖")
        self.assertEqual(packs[0]["count"], 2)
        self.assertIs(packs[0]["shared"], False)
        self.assertEqual(packs[0]["stickers"], [{"id": "s_1", "label": "笑臉"},
                                                {"id": "s-2", "label": ""}])
        self.assertIn("updated_at", packs[0])
        # 自己讀詳情／PNG
        detail = self.store.get_sticker_pack(a["device_secret"], pack_id)
        self.assertEqual(detail["id"], pack_id)
        self.assertEqual(len(detail["stickers"]), 2)
        self.assertEqual(self.store.get_sticker_file(a["device_secret"], pack_id, "s_1"), png1)
        # 好友未發布前讀不到；非好友也讀不到
        for tok in (b["device_secret"], c["device_secret"]):
            with self.assertRaises(api.AccountError) as e:
                self.store.get_sticker_pack(tok, pack_id)
            self.assertEqual(e.exception.code, 404)
            with self.assertRaises(api.AccountError) as e:
                self.store.get_sticker_file(tok, pack_id, "s_1")
            self.assertEqual(e.exception.code, 404)
        # 非建立者不能發布／刪除
        with self.assertRaises(api.AccountError) as e:
            self.store.share_sticker_pack(b["device_secret"], pack_id, True)
        self.assertEqual(e.exception.code, 403)
        with self.assertRaises(api.AccountError) as e:
            self.store.delete_sticker_pack(b["device_secret"], pack_id)
        self.assertEqual(e.exception.code, 403)
        # 發布 → 好友可讀可取 PNG；非好友仍不行；收回後又不行的
        self.assertEqual(self.store.share_sticker_pack(a["device_secret"], pack_id, True),
                         {"ok": True, "shared": True})
        self.assertEqual(self.store.get_sticker_pack(b["device_secret"], pack_id)["title"], "我的貼圖")
        self.assertEqual(self.store.get_sticker_file(b["device_secret"], pack_id, "s-2"), png2)
        with self.assertRaises(api.AccountError) as e:
            self.store.get_sticker_pack(c["device_secret"], pack_id)
        self.assertEqual(e.exception.code, 404)
        self.assertEqual(self.store.sticker_send_check(a["device_secret"], pack_id, "s_1"), (pack_id, "s_1"))
        self.assertEqual(self.store.sticker_send_check(b["device_secret"], pack_id, "s_1"), (pack_id, "s_1"))
        with self.assertRaises(api.AccountError) as e:
            self.store.sticker_send_check(c["device_secret"], pack_id, "s_1")
        self.assertEqual(e.exception.code, 404)
        self.assertEqual(self.store.share_sticker_pack(a["device_secret"], pack_id, False),
                         {"ok": True, "shared": False})
        with self.assertRaises(api.AccountError) as e:
            self.store.get_sticker_pack(b["device_secret"], pack_id)
        self.assertEqual(e.exception.code, 404)
        # 格式驗證：256×256 / 非 PNG / 超大 / 壞 ID / 重複 ID / 空標題 / 共用 bad token
        bad_cases = [
            {"title": "", "stickers": [{"id": "a", "png_base64": _b64(png1)}]},
            {"title": "x" * 41, "stickers": [{"id": "a", "png_base64": _b64(png1)}]},
            {"title": "x", "stickers": []},
            {"title": "x", "stickers": [{"id": "bad/id", "png_base64": _b64(png1)}]},
            {"title": "x", "stickers": [{"id": "a", "png_base64": _b64(_fake_png(256, 256))}]},
            {"title": "x", "stickers": [{"id": "a", "png_base64": _b64(b"not-png")}]},
            {"title": "x", "stickers": [{"id": "a", "png_base64": "!!!"}]},
            {"title": "x", "stickers": [{"id": "a", "png_base64": _b64(png1)},
                                         {"id": "a", "png_base64": _b64(png1)}]},
        ]
        for bad in bad_cases:
            with self.assertRaises(api.AccountError) as e:
                self.store.create_sticker_pack(a["device_secret"], bad)
            self.assertEqual(e.exception.code, 400, bad.get("title"))
        with self.assertRaises(api.AccountError) as e:
            self.store.create_sticker_pack(a["device_secret"],
                                           {"title": "x", "stickers": [{"id": "a", "png_base64": _b64(png1)}] * 33})
        self.assertEqual(e.exception.code, 400)
        big = _fake_png(512, 512, b"x" * (2 * 1024 * 1024))
        with self.assertRaises(api.AccountError) as e:
            self.store.create_sticker_pack(a["device_secret"],
                                           {"title": "big", "stickers": [{"id": "a", "png_base64": _b64(big)}]})
        self.assertEqual(e.exception.code, 413)
        with self.assertRaises(api.AccountError) as e:
            self.store.share_sticker_pack(a["device_secret"], pack_id, "yes")
        self.assertEqual(e.exception.code, 400)
        with self.assertRaises(api.AccountError) as e:
            self.store.list_sticker_packs("bad-token")
        self.assertEqual(e.exception.code, 401)
        # 刪除（軟刪）→ 列表空、詳情／PNG／送圖檢查皆 404；再刪 404
        self.assertEqual(self.store.delete_sticker_pack(a["device_secret"], pack_id), {"ok": True})
        self.assertEqual(self.store.list_sticker_packs(a["device_secret"])["packs"], [])
        for call in (lambda: self.store.get_sticker_pack(a["device_secret"], pack_id),
                     lambda: self.store.get_sticker_file(a["device_secret"], pack_id, "s_1"),
                     lambda: self.store.delete_sticker_pack(a["device_secret"], pack_id),
                     lambda: self.store.sticker_send_check(a["device_secret"], pack_id, "s_1")):
            with self.assertRaises(api.AccountError) as e:
                call()
            self.assertEqual(e.exception.code, 404)

    def test_incoming_invites_queue(self):
        # A8：指定對象邀請佇列——create → incoming 列表 → accept/decline；重送同對象 idempotent。
        a = self._register(source="10.0.18.1", cred=b"cred-ti-a")
        b = self._register(source="10.0.18.2", cred=b"cred-ti-b")
        c = self._register(source="10.0.18.3", cred=b"cred-ti-c")
        inv = self.store.create_targeted_invite(a["device_secret"], b["contact"], "10.0.18.10")
        self.assertTrue(inv["id"])
        again = self.store.create_targeted_invite(a["device_secret"], b["contact"], "10.0.18.11")
        self.assertEqual(again["id"], inv["id"])            # 同對象 pending idempotent
        with self.assertRaises(api.AccountError) as e:
            self.store.create_targeted_invite(a["device_secret"], a["contact"], "10.0.18.12")
        self.assertEqual(e.exception.code, 400)
        with self.assertRaises(api.AccountError) as e:
            self.store.create_targeted_invite(a["device_secret"], "no-such-contact", "10.0.18.13")
        self.assertEqual(e.exception.code, 404)
        incoming = self.store.incoming_invites(b["device_secret"])
        self.assertEqual(len(incoming), 1)
        self.assertEqual(incoming[0]["id"], inv["id"])
        self.assertEqual(incoming[0]["from"]["contact"], a["contact"])
        self.assertEqual(incoming[0]["from"]["name"], "")
        self.assertIsNone(incoming[0]["via_group"])
        self.assertIsInstance(incoming[0]["at"], int)
        self.assertEqual(self.store.incoming_invites(c["device_secret"]), [])
        with self.assertRaises(api.AccountError) as e:
            self.store.incoming_invites("bad")
        self.assertEqual(e.exception.code, 401)
        # 不是邀請對象的人不能回覆 → 404；婉拒不建立好友
        with self.assertRaises(api.AccountError) as e:
            self.store.respond_incoming_invite(c["device_secret"], inv["id"], True)
        self.assertEqual(e.exception.code, 404)
        self.assertEqual(self.store.respond_incoming_invite(b["device_secret"], inv["id"], False), {"ok": True})
        self.assertEqual(self.store.incoming_invites(b["device_secret"]), [])
        self.assertEqual(self.store.friends(b["device_secret"])["friends"], [])
        with self.assertRaises(api.AccountError) as e:
            self.store.respond_incoming_invite(b["device_secret"], inv["id"], True)
        self.assertEqual(e.exception.code, 404)            # 已處理不能再回覆
        # 新邀請 → 接受 → 雙向好友＋audit
        inv2 = self.store.create_targeted_invite(a["device_secret"], b["contact"], "10.0.18.14")
        res = self.store.respond_incoming_invite(b["device_secret"], inv2["id"], True)
        self.assertEqual(res, {"friend_contact": a["contact"]})
        self.assertEqual(self.store.friends(a["device_secret"])["friends"], [b["contact"]])
        self.assertEqual(self.store.friends(b["device_secret"])["friends"], [a["contact"]])
        with self.assertRaises(api.AccountError) as e:
            self.store.create_targeted_invite(a["device_secret"], b["contact"], "10.0.18.15")
        self.assertEqual(e.exception.code, 409)            # 已是好友
        events = [r[0] for r in self._rows("SELECT event FROM dylan_accounts.audit")]
        self.assertIn("invite_declined", events)
        self.assertIn("friend_accepted", events)

    def test_invite_limits_env_and_retry_after(self):
        # A10：環境變數調邀請限流；429 帶 retry_after。
        a = self._register(source="10.0.18.20", cred=b"cred-env")
        saved = {k: os.environ.get(k) for k in
                 ("DYLAN_INVITE_MAX_PER_WINDOW", "DYLAN_INVITE_WINDOW_SEC", "DYLAN_INVITE_PENDING_MAX")}
        try:
            os.environ["DYLAN_INVITE_MAX_PER_WINDOW"] = "2"
            os.environ["DYLAN_INVITE_WINDOW_SEC"] = "120"
            os.environ["DYLAN_INVITE_PENDING_MAX"] = "2"
            store = api.AccountStore(self.dsn)
            self.assertEqual((store.invite_max, store.invite_window, store.invite_pending_max), (2, 120, 2))
            for _ in range(2):
                store.create_invite(a["device_secret"], "10.0.18.21")
            with self.assertRaises(api.AccountError) as e:
                store.create_invite(a["device_secret"], "10.0.18.21")
            self.assertEqual(e.exception.code, 429)
            self.assertGreater(e.exception.retry_after, 0)
            self.assertLessEqual(e.exception.retry_after, 120)
        finally:
            for k, v in saved.items():
                if v is None:
                    os.environ.pop(k, None)
                else:
                    os.environ[k] = v

    def test_invite_rate_limit(self):
        # 同一來源超過 INVITE_MAX_PER_WINDOW 次建立邀請 → 429。
        a = self._register(source="10.0.2.5", cred=b"cred-e")
        for _ in range(api.INVITE_MAX_PER_WINDOW):
            self.store.create_invite(a["device_secret"], "10.0.2.20")
        with self.assertRaises(api.AccountError) as e:
            self.store.create_invite(a["device_secret"], "10.0.2.20")
        self.assertEqual(e.exception.code, 429)
        self.assertIsInstance(e.exception.retry_after, int)
        self.assertGreater(e.exception.retry_after, 0)
        self.assertLessEqual(e.exception.retry_after, api.INVITE_WINDOW_SEC)

    def test_invite_pending_cap(self):
        # 每人 pending 好友邀請上限：一個來源建 5 張（pending=5）、第 6 張從別來源 → 409。
        a = self._register(source="10.0.2.6", cred=b"cred-f")
        for _ in range(api.INVITE_PENDING_MAX):
            self.store.create_invite(a["device_secret"], "10.0.2.21")
        with self.assertRaises(api.AccountError) as e:
            self.store.create_invite(a["device_secret"], "10.0.2.22")
        self.assertEqual(e.exception.code, 409)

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
        self.assertEqual(self.store.contact_for_token(res["device_secret"]), res["contact"])   # 聊天身分對應同一個 contact
        self.assertIsNone(self.store.contact_for_token("wrong-token"))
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

    def test_install_id_rate_limit(self):
        # 每裝置（X-Dylan-Install-ID）速率限制：同一 install、不同來源 IP 也擋（超過 register 上限）。
        install = "install-abc-123"
        for i in range(api.REGISTER_MAX_PER_WINDOW):
            self.assertIn("challenge", self.store.register_begin(f"10.9.0.{i}", install=install))
        with self.assertRaises(api.AccountError) as e:
            self.store.register_begin("10.9.9.9", install=install)
        self.assertEqual(e.exception.code, 429)
        # 沒帶 install id（或空）→ 略過裝置限制，只吃來源 IP 限制（新 IP 可繼續）。
        self.assertIn("challenge", self.store.register_begin("10.9.1.1"))
        self.assertIn("challenge", self.store.register_begin("10.9.1.2", install=""))
        # 另一個 install id 不受影響。
        self.assertIn("challenge", self.store.register_begin("10.9.1.3", install="install-other-1"))
        # login begin 也吃同一套（上限 LOGIN_MAX_PER_WINDOW）。
        for i in range(api.LOGIN_MAX_PER_WINDOW):
            self.assertIn("challenge", self.store.login_begin(f"10.9.2.{i % 200}", install="install-login-1"))
        with self.assertRaises(api.AccountError) as e:
            self.store.login_begin("10.9.3.1", install="install-login-1")
        self.assertEqual(e.exception.code, 429)

    # ---- 招募 campaigns（M4）：註冊帶 campaign 歸因 ----

    def test_campaign_attribution_and_public_info(self):
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("INSERT INTO dylan_accounts.campaigns (label) VALUES ('春季招募') RETURNING id::text")
            cid = cur.fetchone()[0]
            conn.commit()
        finally:
            conn.close()
        info = self.store.campaign_info(cid)
        self.assertEqual((info["id"], info["label"], info["open"]), (cid, "春季招募", True))
        with self.assertRaises(api.AccountError) as e:
            self.store.campaign_info("not-a-uuid")
        self.assertEqual(e.exception.code, 400)
        with self.assertRaises(api.AccountError) as e:
            self.store.campaign_info("00000000-0000-0000-0000-000000000000")
        self.assertEqual(e.exception.code, 404)

        def reg(source, campaign):
            begin = self.store.register_begin(source)
            att = _attestation(b"cred-" + source.encode(), _TEST_PUB_COSE, begin["challenge"], count=0)
            return self.store.register(ADULT[0], ADULT[1], att, source, campaign=campaign)

        a = reg("10.0.8.1", cid)                      # 有效招募 → 歸因
        rows = self._rows("SELECT contact_id, campaign_id::text FROM dylan_accounts.people "
                          "WHERE contact_id = %s", (a["contact"],))
        self.assertEqual(rows[0][1], cid)
        # 關閉招募 → 註冊照常但不歸因；公開查詢 open=False。
        conn = _pg_connect(self.dsn)
        try:
            conn.cursor().execute("UPDATE dylan_accounts.campaigns SET closed_at = clock_timestamp() WHERE id = %s",
                                  (cid,))
            conn.commit()
        finally:
            conn.close()
        self.assertFalse(self.store.campaign_info(cid)["open"])
        b = reg("10.0.8.2", cid)
        self.assertIsNone(self._rows("SELECT campaign_id FROM dylan_accounts.people WHERE contact_id = %s",
                                     (b["contact"],))[0][0])
        # 奇怪字串也不擋註冊（不洩漏代碼有效與否）。
        c = reg("10.0.8.3", "not-a-uuid")
        self.assertIsNone(self._rows("SELECT campaign_id FROM dylan_accounts.people WHERE contact_id = %s",
                                     (c["contact"],))[0][0])

    # ---- 舊帳號認領（M4）：舊 X-Contact-Token → 既有 contact_id ----

    def _legacy_contact(self, cid, token, name="老A"):
        h = hashlib.sha256(token.encode()).hexdigest()
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("INSERT INTO talk_contact_profiles (id, profile) VALUES (%s, %s::jsonb) "
                        "ON CONFLICT (id) DO UPDATE SET profile = EXCLUDED.profile",
                        (cid, json.dumps({"name": name, "lang": "zh", "hash": h})))
            cur.execute("INSERT INTO talk_contact_relationships (contact_id, kind, position, peer_id) "
                        "SELECT %s, 'peers', COALESCE(MAX(position), 0) + 1, 'peer' "
                        "FROM talk_contact_relationships WHERE contact_id = %s AND kind = 'peers' "
                        "HAVING NOT EXISTS (SELECT 1 FROM talk_contact_relationships "
                        "WHERE contact_id = %s AND kind = 'peers' AND peer_id = 'peer')",
                        (cid, cid, cid))
            conn.commit()
        finally:
            conn.close()
        return h

    def test_claim_legacy_identity(self):
        token = "legacy-chat-token-A"
        h = self._legacy_contact("legacyA", token)
        with self.assertRaises(api.AccountError) as e:
            self.store.claim_begin("wrong-token", "10.0.4.1")
        self.assertEqual(e.exception.code, 401)
        begin = self.store.claim_begin(token, "10.0.4.1")
        self.assertGreaterEqual(len(begin["challenge"]), 40)
        att = _attestation(b"cred-claim", _TEST_PUB_COSE, begin["challenge"], count=0)
        res = self.store.claim(token, ADULT[0], ADULT[1], att, "10.0.4.2")
        self.assertEqual(res["contact"], "legacyA")                 # 沿用既有聯絡人 ID
        self.assertGreaterEqual(len(res["device_secret"]), 20)
        self.assertIn("recovery_code", res)
        person = self._rows("SELECT id, contact_id, age_band FROM dylan_accounts.people")
        self.assertEqual(len(person), 1)
        self.assertEqual((person[0][1], person[0][2]), ("legacyA", "18+"))
        self.assertEqual(self.store.contact_for_token(res["device_secret"]), "legacyA")
        events = {r[0] for r in self._rows("SELECT event FROM dylan_accounts.audit")}
        self.assertIn("claimed", events)
        # 既有好友 peers 還在、profile 名字／hash 沒被覆寫（沒有新建 profile）。
        peers = {(r[0], r[1]) for r in self._rows(
            "SELECT contact_id, peer_id FROM talk_contact_relationships WHERE kind = 'peers'")}
        self.assertIn(("legacyA", "peer"), peers)
        name, got_hash = self._rows(
            "SELECT profile->>'name', profile->>'hash' FROM talk_contact_profiles WHERE id = 'legacyA'")[0]
        self.assertEqual((name, got_hash), ("老A", h))
        # 認領過不能再認領（begin 與 claim 都 409）、也不能用錯的 token。
        with self.assertRaises(api.AccountError) as e:
            self.store.claim_begin(token, "10.0.4.3")
        self.assertEqual(e.exception.code, 409)
        with self.assertRaises(api.AccountError) as e:
            self.store.claim("other-token", ADULT[0], ADULT[1], att, "10.0.4.4")
        self.assertEqual(e.exception.code, 401)

    def test_claim_age_and_issuing_gates(self):
        token = "legacy-chat-token-B"
        self._legacy_contact("legacyB", token)
        begin = self.store.claim_begin(token, "10.0.5.1")
        att_young = _attestation(b"cred-young", _TEST_PUB_COSE, begin["challenge"], count=0)
        with self.assertRaises(api.AccountError) as e:
            self.store.claim(token, 2020, 1, att_young, "10.0.5.1")     # 未滿 13 → 403，什麼都不留
        self.assertEqual(e.exception.code, 403)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.people"), 0)
        conn = _pg_connect(self.dsn)
        try:
            conn.cursor().execute("UPDATE dylan_accounts.settings SET issuing = false WHERE version = 1")
            conn.commit()
        finally:
            conn.close()
        with self.assertRaises(api.AccountError) as e:
            self.store.claim_begin(token, "10.0.5.2")                    # 停發中 → 503
        self.assertEqual(e.exception.code, 503)
        conn = _pg_connect(self.dsn)
        try:
            conn.cursor().execute("UPDATE dylan_accounts.settings SET issuing = true WHERE version = 1")
            conn.commit()
        finally:
            conn.close()
        begin = self.store.claim_begin(token, "10.0.5.3")
        res = self.store.claim(token, ADULT[0], ADULT[1],
                               _attestation(b"cred-claim2", _TEST_PUB_COSE, begin["challenge"], count=0), "10.0.5.3")
        self.assertEqual(res["contact"], "legacyB")

    @unittest.skipUnless(HAVE_CRYPTO, "沒有 cryptography；Passkey 登入測試跳過")
    def test_claim_then_passkey_login_same_contact(self):
        token = "legacy-chat-token-C"
        self._legacy_contact("legacyC", token)
        priv = ec.generate_private_key(ec.SECP256R1())
        nums = priv.public_key().public_numbers()
        begin = self.store.claim_begin(token, "10.0.6.1")
        res = self.store.claim(token, ADULT[0], ADULT[1],
                               _attestation(b"cred-claimC", _cose_p256(nums.x, nums.y), begin["challenge"], count=0),
                               "10.0.6.2")
        lb = self.store.login_begin("10.0.6.3")
        out = self.store.login_verify(_assertion(priv, b"cred-claimC", lb["challenge"], count=1, der=True),
                                      "10.0.6.3")
        self.assertEqual(out["contact"], "legacyC")
        self.assertNotEqual(out["device_id"], res["device_id"])
        self.assertEqual(self.store.contact_for_token(out["device_secret"]), "legacyC")

    def test_settings_invite_ttl_and_device_limit(self):
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("UPDATE dylan_accounts.settings SET invite_ttl_sec = 120, device_limit = 1 WHERE version = 1")
            conn.commit()
        finally:
            conn.close()
        a = self._register(source="10.0.7.1", cred=b"cred-lim-a")
        inv = self.store.create_invite(a["device_secret"], "10.0.7.2")
        self.assertEqual(inv["expires_in"], 120)                       # 邀請有效期跟 settings 走
        # 裝置上限 1：已有一台 → 第二台登入 409；撤銷後可再登入。
        if HAVE_CRYPTO:
            priv = ec.generate_private_key(ec.SECP256R1())
            nums = priv.public_key().public_numbers()
            b = self.store.register_begin("10.0.7.3")
            reg = self.store.register(ADULT[0], ADULT[1],
                                      _attestation(b"cred-lim-b", _cose_p256(nums.x, nums.y), b["challenge"]),
                                      "10.0.7.4")
            lb = self.store.login_begin("10.0.7.5")
            with self.assertRaises(api.AccountError) as e:
                self.store.login_verify(_assertion(priv, b"cred-lim-b", lb["challenge"], count=1), "10.0.7.5")
            self.assertEqual(e.exception.code, 409)
            self.store.revoke_device(reg["device_secret"], reg["device_id"])
            lb = self.store.login_begin("10.0.7.6")
            out = self.store.login_verify(_assertion(priv, b"cred-lim-b", lb["challenge"], count=2), "10.0.7.6")
            self.assertEqual(out["contact"], reg["contact"])
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("UPDATE dylan_accounts.settings SET invite_ttl_sec = 604800, device_limit = 10 WHERE version = 1")
            conn.commit()
        finally:
            conn.close()

    # ---- 裝置資訊（M4 管理端欄位）----

    def test_device_info_and_touch(self):
        begin = self.store.register_begin("10.0.10.1")
        att = _attestation(b"cred-dev", _TEST_PUB_COSE, begin["challenge"], count=0)
        res = self.store.register(ADULT[0], ADULT[1], att, "10.0.10.1",
                                  device={"platform": "android", "name": "Fold5"})
        row = self._rows("SELECT platform, name, last_used_at FROM dylan_accounts.devices "
                         "WHERE id = %s", (res["device_id"],))[0]
        self.assertEqual((row[0], row[1], row[2]), ("android", "Fold5", None))
        self.store.touch_device(res["device_secret"])
        self.assertIsNotNone(self._rows("SELECT last_used_at FROM dylan_accounts.devices WHERE id = %s",
                                        (res["device_id"],))[0][0])
        # 不合格式 → 400，整筆交易回復（不留 people）。
        before = self._count("SELECT count(*) FROM dylan_accounts.people")
        begin = self.store.register_begin("10.0.10.2")
        att = _attestation(b"cred-dev2", _TEST_PUB_COSE, begin["challenge"], count=0)
        with self.assertRaises(api.AccountError) as e:
            self.store.register(ADULT[0], ADULT[1], att, "10.0.10.2", device={"platform": "x" * 33})
        self.assertEqual(e.exception.code, 400)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.people"), before)

    # ---- Passkey 登入（M3「再」半段）：真 ECDSA ceremony ----

    def _register_cose(self, source="10.0.0.20", cred=b"cred-cose", count=0):
        """用真 COSE 公鑰註冊（Passkey 登入測試用）；回傳（私鑰，註冊結果）。"""
        priv = ec.generate_private_key(ec.SECP256R1())
        nums = priv.public_key().public_numbers()
        begin = self.store.register_begin(source)
        att = _attestation(cred, _cose_p256(nums.x, nums.y), begin["challenge"], count=count)
        return priv, self.store.register(ADULT[0], ADULT[1], att, source)

    def _sign_count(self, cred):
        return self._rows("SELECT sign_count FROM dylan_accounts.passkeys WHERE credential_id = %s",
                          (cred,))[0][0]

    @unittest.skipUnless(HAVE_CRYPTO, "沒有 cryptography；Passkey 登入測試跳過")
    def test_login_full_ceremony(self):
        priv, res = self._register_cose(source="10.0.0.20")
        begin = self.store.login_begin("10.0.0.20")
        self.assertEqual(begin["rp_id"], api.DEFAULT_RP_ID)
        self.assertEqual(begin["expires_in"], api.CHALLENGE_TTL_SEC)
        self.assertGreaterEqual(len(begin["challenge"]), 40)
        out = self.store.login_verify(_assertion(priv, b"cred-cose", begin["challenge"], count=3),
                                      "10.0.0.20")
        # 與 redeem 同格式：同一個人、新裝置憑證可解析出人。
        self.assertEqual(out["contact"], res["contact"])
        self.assertNotEqual(out["device_id"], res["device_id"])
        me = self.store.person_for_token(out["device_secret"])
        self.assertIsNotNone(me)
        self.assertEqual(me[2], res["contact"])
        # 同一交易的副作用：sign_count 更新、audit 有 login、這帳號兩台裝置。
        self.assertEqual(self._sign_count(b"cred-cose"), 3)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.audit WHERE event = 'login'"), 1)
        self.assertEqual(self._count("SELECT count(*) FROM dylan_accounts.devices"), 2)

    @unittest.skipUnless(HAVE_CRYPTO, "沒有 cryptography；Passkey 登入測試跳過")
    def test_login_der_signature(self):
        # Credential Manager 實際回的簽章格式（標準 WebAuthn DER，約 70–72 bytes）
        # 必須直接通過驗章；r 被篡改的 DER（結構合法、簽章錯）→ 401，不是 400。
        priv, res = self._register_cose(source="10.0.9.1", cred=b"cred-der")
        b = self.store.login_begin("10.0.9.1")
        out = self.store.login_verify(_assertion(priv, b"cred-der", b["challenge"], count=1, der=True),
                                      "10.0.9.1")
        self.assertEqual(out["contact"], res["contact"])
        self.assertEqual(self._sign_count(b"cred-der"), 1)
        b = self.store.login_begin("10.0.9.1")
        with self.assertRaises(api.AccountError) as e:
            self.store.login_verify(_assertion(priv, b"cred-der", b["challenge"], count=1,
                                               der=True, tamper=True),
                                    "10.0.9.1")
        self.assertEqual(e.exception.code, 401)

    @unittest.skipUnless(HAVE_CRYPTO, "沒有 cryptography；Passkey 登入測試跳過")
    def test_login_rejects_bad_assertions(self):
        priv, res = self._register_cose(source="10.0.0.21")
        # 每種失敗都是同一個 401「Passkey 驗證失敗」（不洩漏細節）；
        # challenge 單次使用——每次失敗後重發。
        def expect_401(assertion):
            with self.assertRaises(api.AccountError) as e:
                self.store.login_verify(assertion, "10.0.0.21")
            self.assertEqual(e.exception.code, 401)
            self.assertIn("驗證失敗", str(e.exception))
        # 簽章被篡改。
        b = self.store.login_begin("10.0.0.21")
        expect_401(_assertion(priv, b"cred-cose", b["challenge"], count=1, tamper=True))
        # 用別人的私鑰簽（公鑰比對不上）。
        other = ec.generate_private_key(ec.SECP256R1())
        b = self.store.login_begin("10.0.0.21")
        expect_401(_assertion(other, b"cred-cose", b["challenge"], count=1))
        # rp_id 不合（authenticatorData 的 rpIdHash）。
        b = self.store.login_begin("10.0.0.21")
        expect_401(_assertion(priv, b"cred-cose", b["challenge"], count=1, rp_id="evil.example"))
        # origin 不在准許清單。
        b = self.store.login_begin("10.0.0.21")
        expect_401(_assertion(priv, b"cred-cose", b["challenge"], count=1, origin="https://evil.example"))
        # type 不是 webauthn.get。
        b = self.store.login_begin("10.0.0.21")
        expect_401(_assertion(priv, b"cred-cose", b["challenge"], count=1, ctype="webauthn.create"))
        # userPresent 未設。
        b = self.store.login_begin("10.0.0.21")
        expect_401(_assertion(priv, b"cred-cose", b["challenge"], count=1, flags=0x00))
        # 不存在的 credential（與「撤銷／停用」回同一 401，不洩漏存在性）。
        b = self.store.login_begin("10.0.0.21")
        expect_401(_assertion(priv, b"no-such-cred", b["challenge"], count=1))

    @unittest.skipUnless(HAVE_CRYPTO, "沒有 cryptography；Passkey 登入測試跳過")
    def test_login_challenge_single_use_and_expiry(self):
        priv, res = self._register_cose(source="10.0.0.22")
        begin = self.store.login_begin("10.0.0.22")
        assertion = _assertion(priv, b"cred-cose", begin["challenge"], count=1)
        self.store.login_verify(assertion, "10.0.0.22")               # 成功一次
        with self.assertRaises(api.AccountError) as e:                # 同一 assertion 再用 → challenge 已耗盡
            self.store.login_verify(assertion, "10.0.0.22")
        self.assertEqual(e.exception.code, 401)
        # 過期的 challenge → 401（縮短 TTL 等它過期）。
        self.store._challenges.ttl = 0.05
        begin2 = self.store.login_begin("10.0.0.22")
        time.sleep(0.1)
        with self.assertRaises(api.AccountError) as e:
            self.store.login_verify(_assertion(priv, b"cred-cose", begin2["challenge"], count=2),
                                    "10.0.0.22")
        self.assertEqual(e.exception.code, 401)

    @unittest.skipUnless(HAVE_CRYPTO, "沒有 cryptography；Passkey 登入測試跳過")
    def test_login_sign_count_clone_detection(self):
        priv, res = self._register_cose(source="10.0.0.23", count=5)
        # 出示值未大於儲存值（且儲存值 > 0）→ 克隆偵測 → 401。
        for presented in (3, 5):
            b = self.store.login_begin("10.0.0.23")
            with self.assertRaises(api.AccountError) as e:
                self.store.login_verify(_assertion(priv, b"cred-cose", b["challenge"], count=presented),
                                        "10.0.0.23")
            self.assertEqual(e.exception.code, 401)
        # 出示 0（不計數的 authenticator）→ 不 penalize、儲存值不動。
        b = self.store.login_begin("10.0.0.23")
        self.store.login_verify(_assertion(priv, b"cred-cose", b["challenge"], count=0), "10.0.0.23")
        self.assertEqual(self._sign_count(b"cred-cose"), 5)
        # 大於儲存值 → 通過，更新。
        b = self.store.login_begin("10.0.0.23")
        self.store.login_verify(_assertion(priv, b"cred-cose", b["challenge"], count=6), "10.0.0.23")
        self.assertEqual(self._sign_count(b"cred-cose"), 6)

    @unittest.skipUnless(HAVE_CRYPTO, "沒有 cryptography；Passkey 登入測試跳過")
    def test_login_revoked_or_disabled(self):
        priv, res = self._register_cose(source="10.0.0.25")
        # credential 撤銷 → 401。
        conn = _pg_connect(self.dsn)
        try:
            conn.cursor().execute("UPDATE dylan_accounts.passkeys SET revoked_at = clock_timestamp() "
                                  "WHERE credential_id = %s", (b"cred-cose",))
            conn.commit()
        finally:
            conn.close()
        b = self.store.login_begin("10.0.0.25")
        with self.assertRaises(api.AccountError) as e:
            self.store.login_verify(_assertion(priv, b"cred-cose", b["challenge"], count=1), "10.0.0.25")
        self.assertEqual(e.exception.code, 401)
        # 人停用 → 也 401（恢復 credential、停用 person）。
        self.assertTrue(self.store.contact_enabled(res["contact"]))          # 停用前聊天身分有效
        conn = _pg_connect(self.dsn)
        try:
            cur = conn.cursor()
            cur.execute("UPDATE dylan_accounts.passkeys SET revoked_at = NULL WHERE credential_id = %s",
                        (b"cred-cose",))
            cur.execute("UPDATE dylan_accounts.people SET disabled_at = clock_timestamp()")
            conn.commit()
        finally:
            conn.close()
        self.assertFalse(self.store.contact_enabled(res["contact"]))         # 停用後聊天身分立即失效
        b = self.store.login_begin("10.0.0.25")
        with self.assertRaises(api.AccountError) as e:
            self.store.login_verify(_assertion(priv, b"cred-cose", b["challenge"], count=1), "10.0.0.25")
        self.assertEqual(e.exception.code, 401)

    @unittest.skipUnless(HAVE_CRYPTO, "沒有 cryptography；Passkey 登入測試跳過")
    def test_login_issuing_paused(self):
        priv, res = self._register_cose(source="10.0.0.26")
        conn = _pg_connect(self.dsn)
        try:
            conn.cursor().execute("UPDATE dylan_accounts.settings SET issuing = false WHERE version = 1")
            conn.commit()
        finally:
            conn.close()
        # 停發中：登入也停（驗證要發裝置憑證；001 的 trigger 是後備閘門）。
        with self.assertRaises(api.AccountError) as e:
            self.store.login_begin("10.0.0.26")
        self.assertEqual(e.exception.code, 503)
        with self.assertRaises(api.AccountError) as e:
            self.store.login_verify({"credential_id": _b64(b"cred-cose")}, "10.0.0.26")
        self.assertEqual(e.exception.code, 503)
        # 恢復後照常。
        conn = _pg_connect(self.dsn)
        try:
            conn.cursor().execute("UPDATE dylan_accounts.settings SET issuing = true WHERE version = 1")
            conn.commit()
        finally:
            conn.close()
        b = self.store.login_begin("10.0.0.26")
        out = self.store.login_verify(_assertion(priv, b"cred-cose", b["challenge"], count=1), "10.0.0.26")
        self.assertEqual(out["contact"], res["contact"])

    @unittest.skipUnless(HAVE_CRYPTO, "沒有 cryptography；Passkey 登入測試跳過")
    def test_login_verify_bad_format(self):
        # 格式錯誤 → 400（在查 credential 之前；與 401「驗證失敗」區開）。
        with self.assertRaises(api.AccountError) as e:
            self.store.login_verify({"credential_id": "not-base64!!"}, "10.0.0.29")
        self.assertEqual(e.exception.code, 400)
        with self.assertRaises(api.AccountError) as e:
            self.store.login_verify(None, "10.0.0.29")
        self.assertEqual(e.exception.code, 400)

    @unittest.skipUnless(HAVE_CRYPTO, "沒有 cryptography；Passkey 登入測試跳過")
    def test_login_rate_limit(self):
        # 同一來源 LOGIN_MAX_PER_WINDOW 次 begin 都過；下一次 → 429。別的來源不受影響。
        for i in range(api.LOGIN_MAX_PER_WINDOW):
            self.store.login_begin("10.0.0.27")
        with self.assertRaises(api.AccountError) as e:
            self.store.login_begin("10.0.0.27")
        self.assertEqual(e.exception.code, 429)
        self.store.login_begin("10.0.0.28")


if __name__ == "__main__":
    unittest.main(verbosity=2)