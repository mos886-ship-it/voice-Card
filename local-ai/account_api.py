"""帳號服務（M3）：公開自助註冊＋Passkey 登入驗證（challenge／assertion）＋裝置／復原一次性代碼。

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

已完成：
- 帳號註冊（register_begin／register：註冊 ceremony——challenge 單次使用、attestation
  驗證 challenge／origin／rpIdHash／userPresent＋UV 政策／公鑰 COSE EC2 P-256 on-curve）。
- Passkey 登入驗證（login_begin／login_verify：challenge、assertion 驗章（標準 WebAuthn
  DER 或 raw r‖s）、sign_count 更新）。
- 好友邀請（create_invite／accept_invite：friend 票據＋redeem.sql friend 分支＋同一交易
  寫 talk_contact_relationships 'peers' 雙向）。

還沒接線：
- 舊帳號認領、招募連結（campaigns）、主機管理程式＝M4＋。
- 每裝置（安裝 ID）速率限制：等 M2 用戶端給穩定安裝識別；現在照來源 IP 限流。
"""
import base64
import hashlib
import json
import math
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

try:
    from cryptography.hazmat.primitives.asymmetric import ec
    from cryptography.hazmat.primitives.asymmetric.utils import encode_dss_signature, decode_dss_signature
    from cryptography.hazmat.primitives import hashes
    from cryptography.exceptions import InvalidSignature
    HAVE_CRYPTO = True
except ImportError:
    ec = None
    encode_dss_signature = None
    decode_dss_signature = None
    hashes = None
    InvalidSignature = None
    HAVE_CRYPTO = False

# ---- 程式常數（管理端可調的是資料庫 settings 值；這些是程式的下限／預設） ----
MIN_AGE_FLOOR = 13                    # 母規格：最低年齡可調高、不可調低到這以下
DEFAULT_MIN_AGE = 13
REGISTER_WINDOW_SEC = 3600            # 速率限制視窗（1 小時）
REGISTER_MAX_PER_WINDOW = 10          # 每來源每視窗最多幾次註冊嘗試（骨架版 in-process；資料層完成後改 Redis）
TICKET_DEVICE_TTL_SEC = 3600          # 裝置一次性代碼：1 小時（與 account_sandbox 契約同）
TICKET_RECOVERY_TTL_SEC = 30 * 86400  # 復原碼：30 天（暂定值；產品要改就改這裡——見 NOTICE）
RECOVERY_REISSUE_MAX_PER_WINDOW = 10  # 補發／重置復原碼：每來源每小時上限
RECOVERY_REISSUE_WINDOW_SEC = 3600
STICKER_MAX_PACKS_PER_PERSON = 50     # 每人（未刪除）貼圖包上限（A12）
STICKER_PACK_MAX_ITEMS = 32           # 每包 1..32 張
STICKER_PNG_MAX_BYTES = 2 * 1024 * 1024
STICKER_PACK_MAX_BYTES = 40 * 1024 * 1024
STICKER_ID_RE = re.compile(r"^[A-Za-z0-9_-]{1,40}$")
PNG_SIG = b"\x89PNG\r\n\x1a\n"
DM_MEDIA_QUOTA_BYTES = 500 * 1024 * 1024    # A14：每位帳號媒體總用量上限 500MB
DM_MEDIA_PHOTO_MAX = 10 * 1024 * 1024       # 照片 ≤10MB（JPEG/PNG/WebP）
DM_MEDIA_VIDEO_MAX = 50 * 1024 * 1024       # 影片 ≤50MB（MP4 H.264/AAC）
DM_MEDIA_THUMB_MAX = 512 * 1024             # 縮圖 JPEG ≤512KB（App 端 320px）
DM_PHOTO_MIMES = ("image/jpeg", "image/png", "image/webp")
DM_MEDIA_MAX_BODY = 72 * 1024 * 1024        # JSON base64 body 上限（50MB 原檔→約 67MB）
DM_MEDIA_DIR_DEFAULT = "/mnt/hdd/dylan-s1/media"   # 檔案放 /mnt/hdd（DB 只存中繼資料）
TICKET_MAX_PER_PERSON = 5             # 每人未消耗票據上限（與 account_sandbox 契約同）
CONTACT_ID_LEN = 10                   # 與 talk.py _rand(10) 同格式
ID_CHARS = string.ascii_letters + string.digits
MAX_TOKEN_LEN = 200                   # 用戶端出示的裝置憑證／兌換碼上限
MAX_PASSKEY_CRED_LEN = 1024           # passkey credential_id 上限（解碼後位元組數）
MAX_PASSKEY_PUB_LEN = 4096            # passkey public_key 上限（解碼後位元組數）
CHALLENGE_TTL_SEC = 120               # 登入 challenge 有效秒數（ceremony 很短；重試就重發）
MAX_CHALLENGES = 4096                 # in-memory challenge 上限（超過時移除最舊的）
DEFAULT_RP_ID = "chat.bluemagpie.app"     # 整合點：env DYLAN_ACCOUNT_RP_ID 可改（哈哈的 M2 要對齊）
DEFAULT_ORIGIN = "https://chat.bluemagpie.app"  # env DYLAN_ACCOUNT_ORIGINS（逗號分隔清單）可改
LOGIN_WINDOW_SEC = 3600               # 登入速率限制視窗（1 小時）
LOGIN_MAX_PER_WINDOW = 30             # 每來源每視窗最多幾次 login begin／verify（骨架版 in-process）
TICKET_FRIEND_TTL_SEC = 7 * 86400     # 好友邀請代碼：7 天（暂定值；產品要改就改這裡——見 NOTICE）
INVITE_WINDOW_SEC = 3600              # 建立邀請的速率限制視窗（1 小時）
INVITE_MAX_PER_WINDOW = 5             # 每來源每視窗最多建立幾次邀請（骨架版 in-process）
INVITE_PENDING_MAX = 5                # 每人 pending 好友邀請上限（防邀請洗頻）
TARGETED_PENDING_MAX = 20             # 指定對象邀請（incoming_invites）每人 pending 上限
INVITE_ENV_MAX = "DYLAN_INVITE_MAX_PER_WINDOW"
INVITE_ENV_WINDOW = "DYLAN_INVITE_WINDOW_SEC"
INVITE_ENV_PENDING = "DYLAN_INVITE_PENDING_MAX"


def _env_positive_int(name, default):
    """環境變數覆寫（正整數）；沒設／格式不對 → default（A10 邀請限流可調）。"""
    try:
        value = int(str(os.environ.get(name, "")).strip())
    except ValueError:
        return default
    return value if value > 0 else default
MAX_AUTH_DATA_LEN = 1024              # authenticatorData 解碼後上限（bytes）
MAX_CLIENT_DATA_LEN = 8192            # clientDataJSON 解碼後上限（bytes）
REQUIRE_UV: bool = False             # UV 政策（明訂）：目前要求 userPresent（UP, 0x01）、不強制
                                      # userVerified（UV, 0x04）——與登入一致、方便優先。要更嚴格
                                      # 的註冊／登入驗證就設 True（用戶端需相對在 create／get 要求 UV）。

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
    """服務錯誤：code 是 HTTP 狀態碼，msg 給用戶端看（不含內部細節）。

    log 是給伺服器日誌用的安全診斷字（只放原因分類／origin／flags；絕不放憑證、公鑰、簽章、代碼）。
    """

    def __init__(self, code, msg, log=None, retry_after=None):
        super().__init__(msg)
        self.code = code
        self.log = log or ""
        self.retry_after = retry_after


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


def _device_info(device):
    """可選的用戶端裝置資訊 {platform, name} → (platform, name)；只做長度檢查，不存任何指紋。"""
    if device is None:
        return None, None
    if not isinstance(device, dict):
        raise AccountError(400, "裝置資訊格式不對")
    out = []
    for key, limit in (("platform", 32), ("name", 64)):
        value = device.get(key)
        if value is None:
            out.append(None)
            continue
        if not isinstance(value, str) or len(value) > limit:
            raise AccountError(400, "裝置資訊格式不對")
        out.append(value.strip() or None)
    return out[0], out[1]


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


def _b64url_decode(raw, maxlen):
    """base64url（無填充）→ bytes；格式／長度錯誤 → 400。"""
    if not isinstance(raw, str) or not raw or len(raw) > maxlen * 2 + 2:
        raise AccountError(400, "Passkey 資料格式不對")
    try:
        data = base64.urlsafe_b64decode(raw + "=" * (-len(raw) % 4))
    except ValueError:
        raise AccountError(400, "Passkey 資料格式不對")
    if not data or len(data) > maxlen:
        raise AccountError(400, "Passkey 資料格式不對")
    return data


def _parse_passkey(passkey):
    """檢查並解碼 base64url → (credential_id, public_key, sign_count)。

    格式錯誤回 400；內容不印、不記（passkey 是登入憑據材料）。sign_count 可省略＝0。
    所有權驗證（assertion 驗章）在 login_verify；這裡先照 schema 收存。
    """
    if not isinstance(passkey, dict):
        raise AccountError(400, "Passkey 資料缺漏")
    cred = _b64url_decode(passkey.get("credential_id"), MAX_PASSKEY_CRED_LEN)
    pub = _b64url_decode(passkey.get("public_key"), MAX_PASSKEY_PUB_LEN)
    count = passkey.get("sign_count", 0)
    if isinstance(count, bool) or not isinstance(count, int) or count < 0 or count > 2**63 - 1:
        raise AccountError(400, "sign_count 無效")
    return cred, pub, count


# ---- Passkey 登入驗證：CBOR／COSE 解析、assertion 解碼、rp 設定 ----

def _cbor_decode(data, depth=0):
    """最小 CBOR（RFC 8949）解碼器：只處理 COSE 公鑰需要的子集——
     definite-length 的地圖、整數（含負數）、位元組串、文字串、陣列。
    不定長度、過深巢狀、過大集合、其他 major type → ValueError。
    回傳（物件，消費位元組數）；呼叫端負責檢查沒有殘留資料。"""
    if depth > 6 or not data:
        raise ValueError("CBOR 資料無效")
    head = data[0]
    major, info = head >> 5, head & 0x1F
    if info == 31:
        raise ValueError("不接受不定長度 CBOR")
    pos = 1
    if info < 24:
        arg = info
    elif info == 24:
        if len(data) < 2:
            raise ValueError("CBOR 資料不完整")
        arg = data[1]; pos = 2
    elif info == 25:
        if len(data) < 3:
            raise ValueError("CBOR 資料不完整")
        arg = int.from_bytes(data[1:3], "big"); pos = 3
    elif info == 26:
        if len(data) < 5:
            raise ValueError("CBOR 資料不完整")
        arg = int.from_bytes(data[1:5], "big"); pos = 5
    elif info == 27:
        if len(data) < 9:
            raise ValueError("CBOR 資料不完整")
        arg = int.from_bytes(data[1:9], "big"); pos = 9
    else:
        raise ValueError("CBOR 資料無效")
    if major == 7 and info in (20, 21):
        return info == 21, pos                       # false／true
    if major == 0:
        return arg, pos                            # 正整數
    if major == 1:
        return -1 - arg, pos                       # 負整數
    if major == 2:
        if len(data) < pos + arg:
            raise ValueError("CBOR 資料不完整")
        return bytes(data[pos:pos + arg]), pos + arg           # 位元組串
    if major == 3:
        if len(data) < pos + arg:
            raise ValueError("CBOR 資料不完整")
        return bytes(data[pos:pos + arg]).decode("utf-8", "replace"), pos + arg
    if major == 4:
        if arg > 64:
            raise ValueError("CBOR 陣列過大")
        items = []
        for _ in range(arg):
            item, n = _cbor_decode(data[pos:], depth + 1)
            pos += n
            items.append(item)
        return items, pos
    if major == 5:
        if arg > 64:
            raise ValueError("CBOR 地圖過大")
        out = {}
        for _ in range(arg):
            k, n = _cbor_decode(data[pos:], depth + 1)
            pos += n
            v, n = _cbor_decode(data[pos:], depth + 1)
            pos += n
            if not isinstance(k, (int, str, bytes)):
                raise ValueError("CBOR 地圖鍵無效")
            if k in out:
                raise ValueError("CBOR 地圖鍵重複")
            out[k] = v
        return out, pos
    raise ValueError("CBOR 資料無效")


def _cose_key(cose):
    """COSE_KEY（RFC 8152／9053）必須是一個 definite-length 地圖、無殘留資料 → dict。"""
    if not isinstance(cose, (bytes, bytearray)) or not cose or len(cose) > MAX_PASSKEY_PUB_LEN:
        raise ValueError("COSE 公鑰無效")
    obj, pos = _cbor_decode(bytes(cose))
    if pos != len(cose):
        raise ValueError("COSE 公鑰後面有殘留資料")
    if not isinstance(obj, dict):
        raise ValueError("COSE 公鑰不是地圖")
    return obj


def _cose_ec2_p256(cose):
    """解析 COSE EC2 P-256 公鑰 → (x, y) -big-endian 整數；不合 → ValueError。

    標籤照 IANA COSE 登錄庫（RFC 9053）：kty（標籤 1）＝2（EC2）、
    crv（標籤 -1）＝1（P-256）、x（標籤 -2）、y（標籤 -3）各 32 位元組 bstr。
    """
    key = _cose_key(cose)
    if key.get(1) != 2 or key.get(-1) != 1:
        raise ValueError("COSE 公鑰不是 EC2 P-256")
    x, y = key.get(-2), key.get(-3)
    if not isinstance(x, bytes) or not isinstance(y, bytes) or len(x) != 32 or len(y) != 32:
        raise ValueError("COSE 座標無效")
    return int.from_bytes(x, "big"), int.from_bytes(y, "big")


# P-256（secp256r1）曲線參數：y² = x³ - 3x + b（mod p）。
# p 用定義式算（SEC2：2^256 − 2^224 + 2^192 + 2^96 − 1），不靠記憶的十六進位；
# b 是曲線常數。兩者都用 cryptography 庫產生的點交叉驗證（account_api_test.py）。
_P256_P = 2**256 - 2**224 + 2**192 + 2**96 - 1
_P256_B = 0x5AC635D8AA3A93E7B3EBBD55769886BC651D06B0CC53B0F63BCE3C3E27D2604B


def _p256_on_curve(x, y):
    """點是否在 P-256 曲線上（y² = x³ − 3x + b；含座標範圍檢查；擋 invalid-curve／退化點）。"""
    return 1 <= x < _P256_P and 1 <= y < _P256_P and (y * y - x * x * x + 3 * x - _P256_B) % _P256_P == 0


def _ec_public_key(x, y):
    """(x, y) → cryptography 的 EC 公鑰（P-256）；不在曲線上／套件 unavailable → ValueError。"""
    if not HAVE_CRYPTO:
        raise ValueError("沒有 cryptography 套件")
    if not _p256_on_curve(x, y):
        raise ValueError("public key 點不在曲線上")
    return ec.EllipticCurvePublicNumbers(x, y, ec.SECP256R1()).public_key()


def _es256_rs(sig):
    """ES256 簽章 → (r, s) 整數。

    標準 WebAuthn／Android Credential Manager 回 DER 編碼的 ECDSA-Sig-Value
    （W3C WebAuthn §4.2；P-256 約 70–72 bytes）——這是用戶端實際上給的格式。
    也收 raw r‖s（恰 64 bytes；某些用戶端／測試用）。其他長度或格式 → ValueError。
    驗章由呼叫端用 encode_dss_signature(r, s) 送給 cryptography（成熟函式庫，不自訂格式）。
    """
    if len(sig) == 64:
        return int.from_bytes(sig[:32], "big"), int.from_bytes(sig[32:], "big")
    if not HAVE_CRYPTO:
        raise ValueError("沒有 cryptography 套件")
    try:
        r, s = decode_dss_signature(sig)
    except ValueError:
        raise ValueError("ES256 簽章格式不對")
    return r, s


def _parse_assertion(assertion):
    """解碼登入 assertion：{credential_id, authenticator_data, client_data_json, signature}
    （皆 base64url 文字）→ (credential_id, authenticatorData, clientDataJSON, signature) bytes。

    signature 是 ES256：標準 WebAuthn DER（約 70–72 bytes）或 raw r‖s（恰 64 bytes）。
    格式／長度錯誤 → 400；內容不印、不記。
    """
    if not isinstance(assertion, dict):
        raise AccountError(400, "登入 assertion 缺漏")
    cred = _b64url_decode(assertion.get("credential_id"), MAX_PASSKEY_CRED_LEN)
    auth = _b64url_decode(assertion.get("authenticator_data"), MAX_AUTH_DATA_LEN)
    cjson = _b64url_decode(assertion.get("client_data_json"), MAX_CLIENT_DATA_LEN)
    sig = _b64url_decode(assertion.get("signature"), 80)
    if len(auth) < 37 or len(sig) < 64:
        raise AccountError(400, "登入 assertion 格式不對")
    return cred, auth, cjson, sig


def registration_response(data):
    """從 Codex app 送來的 3 欄位註冊資料取得 credential_id、authData 與 ES256 公鑰。

    契約（2026-12-18 與哈哈／Codex 對齊，統一走 attestation_object）：
      {credential_id, client_data_json, attestation_object}（皆 base64url 文字）
    伺服端解析 attestation_object（CBOR map：fmt／attStmt／authData）：
      - 只收 fmt="none"、attStmt={}（系統 Passkey 的 none attestation）
      - authData 必含 UP+UV+AT 位（0x45），內嵌 credential_id 要與外层一致，
        attestedCredentialData 的 COSE 公鑰 alg=-7（ES256）；有 ED 旗標時 extension 要合法
    回傳正規化成內部 4 欄位形狀（客戶端不再自己拆 CBOR）：
      {credential_id, client_data_json, authenticator_data, public_key}（皆 base64url 文字）
    格式錯 → 400「註冊資料格式不對」；內容不印、不記。
    """
    if not isinstance(data, dict):
        raise AccountError(400, "註冊資料不完整", "data 不是物件")
    try:
        cred = _b64url_decode(data.get("credential_id"), MAX_PASSKEY_CRED_LEN)
        raw = _b64url_decode(data.get("attestation_object"), 8192)
    except AccountError as e:
        raise AccountError(e.code, str(e), "base64url 解碼失敗（credential_id／attestation_object）") from None
    reason = ""
    try:
        obj, length = _cbor_decode(raw)
        if length != len(raw) or not isinstance(obj, dict):
            reason = "attestation_object 不是完整的 CBOR map"
            raise ValueError()
        if obj.get("fmt") != "none":
            reason = f"fmt={obj.get('fmt')!r}（只收 none）"
            raise ValueError()
        if obj.get("attStmt") != {}:
            reason = "attStmt 非空（只收 none attestation）"
            raise ValueError()
        auth = obj.get("authData")
        if not isinstance(auth, bytes) or len(auth) < 56:
            reason = f"authData 長度不對（{len(auth) if isinstance(auth, bytes) else type(auth).__name__}）"
            raise ValueError()
        if auth[32] & 0x45 != 0x45:
            reason = f"flags=0x{auth[32]:02x}（要 UP+UV+AT=0x45）"
            raise ValueError()
        size = int.from_bytes(auth[53:55], "big")
        if size != len(cred) or auth[55:55 + size] != cred:
            reason = f"credential_id 與 authData 不符（外 {len(cred)}B／內 {size}B）"
            raise ValueError()
        tail = auth[55 + size:]
        key, used = _cbor_decode(tail)
        if not isinstance(key, dict):
            reason = "COSE 公鑰不是 map"
            raise ValueError()
        if key.get(3) != -7:
            reason = f"COSE alg={key.get(3)!r}（只收 -7 ES256）"
            raise ValueError()
        if auth[32] & 0x80:
            ext, n = _cbor_decode(tail[used:])
            if not isinstance(ext, dict) or used + n != len(tail):
                reason = "ED extension 格式不對"
                raise ValueError()
        elif used != len(tail):
            reason = "authData 尾端有多餘位元組"
            raise ValueError()
    except (ValueError, IndexError) as e:
        if not reason:
            reason = f"CBOR／欄位解析失敗（{type(e).__name__}）"
        raise AccountError(400, "註冊資料格式不對", reason) from None
    return {"credential_id": data["credential_id"], "client_data_json": data.get("client_data_json"),
            "authenticator_data": base64.urlsafe_b64encode(auth).decode("ascii"),
            "public_key": base64.urlsafe_b64encode(tail[:used]).decode("ascii")}


def _parse_attestation(attestation):
    """解碼註冊／認領 attestation（3 欄位 attestation_object 契約；Codex app 格式）。

    {credential_id, client_data_json, attestation_object}（皆 base64url 文字）
    → 先經 registration_response() 解析成正規化 4 欄位，再解 base64url →
    (credential_id, authenticatorData, clientDataJSON, public_key-COSE) bytes。
    舊 4 欄位格式（用戶端自拆 client_data_json／authenticator_data／public_key）已停用 → 400。
    sign_count 由呼叫端從 authenticatorData[33:37] 讀。內容不印、不記。
    """
    if not isinstance(attestation, dict):
        raise AccountError(400, "註冊 attestation 缺漏")
    if "attestation_object" not in attestation:
        if "authenticator_data" in attestation or "public_key" in attestation:
            raise AccountError(400, "註冊 attestation 格式不對（舊 4 欄位格式已停用，請送 attestation_object）")
        raise AccountError(400, "註冊 attestation 缺漏")
    data = registration_response(attestation)
    cred = _b64url_decode(data.get("credential_id"), MAX_PASSKEY_CRED_LEN)
    auth = _b64url_decode(data.get("authenticator_data"), MAX_AUTH_DATA_LEN)
    cjson = _b64url_decode(data.get("client_data_json"), MAX_CLIENT_DATA_LEN)
    pub = _b64url_decode(data.get("public_key"), MAX_PASSKEY_PUB_LEN)
    if len(auth) < 37:
        raise AccountError(400, "註冊 attestation 格式不對")
    return cred, auth, cjson, pub


def _rp_settings():
    """(rp_id, origins)。整合點：env DYLAN_ACCOUNT_RP_ID／DYLAN_ACCOUNT_ORIGINS
    （逗號分隔清單）可改；預設是上面的常數（要和哈哈的 M2 對齊）。"""
    rp = os.environ.get("DYLAN_ACCOUNT_RP_ID") or DEFAULT_RP_ID
    raw = os.environ.get("DYLAN_ACCOUNT_ORIGINS") or DEFAULT_ORIGIN
    origins = tuple(o.strip() for o in raw.split(",") if o.strip()) or (DEFAULT_ORIGIN,)
    return rp, origins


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

    def retry_after(self, key):
        """還要等幾秒才能再試（給 429 的 retry_after）；沒有卡住 → 1。"""
        now = time.time()
        with self._lock:
            hits = [t for t in self._hits.get(key, ()) if t > now - self.window]
            if not hits:
                return 1
            return max(1, int(math.ceil(hits[0] + self.window - now)))


class ChallengeStore:
    """登入 challenge 的 in-memory 儲存（骨架版；資料層階段改 Redis TTL）。

    單次使用：login_verify 消耗時立刻移除——即使之後驗章失敗，challenge 也已作廢，
    用戶端要重跑 login_begin（ceremony 很短、重發成本低，也防重放）。
    過期項在存取時清掉；超過上限移除最舊的。程式重啟清空（骨架階段可接受）。
    """

    def __init__(self, ttl=CHALLENGE_TTL_SEC, cap=MAX_CHALLENGES):
        self.ttl = ttl
        self.cap = cap
        self._lock = threading.Lock()
        self._items = {}                          # challenge 文字 → (issued_at, rp_id)

    def issue(self, rp_id):
        # base64url 無尾端填充（WebAuthn 標準；Android clientDataJSON.challenge 也是無填充，
        # 有 "=" 會對不上）
        text = base64.urlsafe_b64encode(secrets.token_bytes(32)).decode("ascii").rstrip("=")
        now = time.time()
        with self._lock:
            self._sweep(now)
            self._items[text] = (now, rp_id)
            while len(self._items) > self.cap:
                self._items.pop(min(self._items, key=lambda k: self._items[k][0]))
        return text

    def consume(self, text):
        if not isinstance(text, str) or not text or len(text) > 128:
            return None
        text = text.rstrip("=")          # 容忍用戶端回帶填充的等價字串
        now = time.time()
        with self._lock:
            self._sweep(now)
            item = self._items.pop(text, None)
        if item is None or now - item[0] > self.ttl:
            return None
        return item

    def _sweep(self, now):
        for k in [k for k, v in self._items.items() if now - v[0] > self.ttl]:
            del self._items[k]


class AccountStore:
    """帳號服務 talks to PostgreSQL（schema dylan_accounts）。

    連線資訊不進 repo：from_env() 讀 DYLAN_ACCOUNT_PG_URL；沒設就用資料層祕密
    PG_USER／PG_DB／PG_PASSWORD（與 ~/.config/dylan-datastore/secrets.env 同源，
    服務程式用 EnvironmentFile 載入）。都沒有 → available=False，端點回 503
    （App 顯示「帳號服務不可用」，不導向主機配對——母規格）。
    """

    def __init__(self, dsn=None, media_dir=None):
        self._dsn = dsn
        self.media_dir = media_dir or os.environ.get("DYLAN_MEDIA_DIR") or "/mnt/hdd/dylan-s1/media"
        self._register_rate = RateLimiter(REGISTER_MAX_PER_WINDOW, REGISTER_WINDOW_SEC)
        self._recovery_rate = RateLimiter(RECOVERY_REISSUE_MAX_PER_WINDOW, RECOVERY_REISSUE_WINDOW_SEC)
        self._register_begin_rate = RateLimiter(REGISTER_MAX_PER_WINDOW, REGISTER_WINDOW_SEC)
        self._challenges = ChallengeStore()
        self._login_begin_rate = RateLimiter(LOGIN_MAX_PER_WINDOW, LOGIN_WINDOW_SEC)
        self._login_verify_rate = RateLimiter(LOGIN_MAX_PER_WINDOW, LOGIN_WINDOW_SEC)
        self.invite_max = _env_positive_int(INVITE_ENV_MAX, INVITE_MAX_PER_WINDOW)
        self.invite_window = _env_positive_int(INVITE_ENV_WINDOW, INVITE_WINDOW_SEC)
        self.invite_pending_max = _env_positive_int(INVITE_ENV_PENDING, INVITE_PENDING_MAX)
        self._invite_rate = RateLimiter(self.invite_max, self.invite_window)
        self._claim_begin_rate = RateLimiter(REGISTER_MAX_PER_WINDOW, REGISTER_WINDOW_SEC)
        self._claim_rate = RateLimiter(REGISTER_MAX_PER_WINDOW, REGISTER_WINDOW_SEC)
        self._install_limiters = {}    # (bucket, max, window) → RateLimiter（X-Dylan-Install-ID 分桶；無 install id 略過）

    @classmethod
    def from_env(cls):
        # S1 正式服務環境（non-ai.env）只有 DYLAN_TALK_PG（關聯式聊天同一本 DB）；
        # 帳號服務沒另外設 DYLAN_ACCOUNT_PG_URL 時沿用它。
        dsn = os.environ.get("DYLAN_ACCOUNT_PG_URL") or os.environ.get("DYLAN_TALK_PG") or None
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

    def _install_ok(self, bucket, install, max_hits, window):
        """每裝置速率限制（X-Dylan-Install-ID）：同一裝置在視窗內最多 max_hits 次。

        沒帶／格式錯（空）→ 略過（來源 IP 的 RateLimiter 仍是主閘門）；install id 是輔助鍵，
        不是身分憑證（不可用於授權）。"""
        install = str(install or "").strip()[:64]
        if not install:
            return True
        key = (bucket, max_hits, window)
        limiter = self._install_limiters.get(key)
        if limiter is None:
            limiter = self._install_limiters[key] = RateLimiter(max_hits, window)
        return limiter.allow(install)

    def settings(self):
        """(issuing, min_age)。"""
        rows = self._read("SELECT issuing, min_age FROM dylan_accounts.settings WHERE version = 1")
        if not rows:
            raise AccountError(503, "帳號資料層尚未就緒")
        return rows[0]

    @staticmethod
    def _campaign_uuid(campaign):
        """招募代碼（UUID）格式檢查；空／格式錯 → None（不擋註冊，只是不歸因）。"""
        raw = str(campaign or "").strip()
        if not raw:
            return None
        try:
            return str(uuid.UUID(raw))
        except (ValueError, AttributeError):
            return None

    @staticmethod
    def _campaign_id(cur, campaign):
        """有效且未關閉的招募 UUID → id；未知／已關閉 → None（不擋註冊，不洩漏哪些代碼有效）。"""
        cid = AccountStore._campaign_uuid(campaign)
        if not cid:
            return None
        cur.execute("SELECT id FROM dylan_accounts.campaigns WHERE id = %s AND closed_at IS NULL", (cid,))
        row = cur.fetchone()
        return row[0] if row else None

    def campaign_info(self, campaign):
        """公開招募連結查詢（只回名稱與是否開放，不含任何統計／人員資料）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        cid = self._campaign_uuid(campaign)
        if not cid:
            raise AccountError(400, "招募代碼格式不對")
        rows = self._read("SELECT label, closed_at IS NULL FROM dylan_accounts.campaigns WHERE id = %s", (cid,))
        if not rows:
            raise AccountError(404, "沒有這個招募")
        return {"id": cid, "label": rows[0][0], "open": bool(rows[0][1])}

    def register_begin(self, source, install=None):
        """發出註冊 challenge（Passkey 註冊 ceremony 第一步）。

        challenge 是 32 隨機位元組（base64url 文字）、單次使用、有效 CHALLENGE_TTL_SEC 秒；
        用戶端拿它請 authenticator 建立新 Passkey（clientDataJSON 帶這個 challenge），再呼叫
        register。每來源速率限制。服務未接線或停發中 → 503，不發無法完成的 challenge。
        （註冊驗證用純 Python CBOR／曲線檢查，不需要 crypto 套件——與登入不同。）
        """
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        source = str(source or "")[:64] or "unknown"
        if not self._register_begin_rate.allow(source):
            raise AccountError(429, "註冊嘗試太多次，請稍後再試")
        if not self._install_ok("register_begin", install, REGISTER_MAX_PER_WINDOW, REGISTER_WINDOW_SEC):
            raise AccountError(429, "註冊嘗試太多次，請稍後再試")
        if not self.settings()[0]:               # 停發中：註冊也停
            raise AccountError(503, "帳號服務暫時停發中")
        rp_id, _ = _rp_settings()
        return {"challenge": self._challenges.issue(rp_id), "rp_id": rp_id,
                "expires_in": CHALLENGE_TTL_SEC}

    def register(self, birth_year, birth_month, attestation, source, campaign=None, install=None,
                 device=None):
        """建立新帳號（Passkey 註冊 ceremony；公開自助、不經主機配對、不用存取碼）。

        第一步 register_begin 取單次 challenge；用戶端建立 Passkey 後送 attestation（3 欄位）：
        {credential_id, client_data_json, attestation_object}（皆 base64url；伺服端解 attestation_object）。
        驗證（ceremony 失敗一律同一 400，不洩漏哪一步——用戶端應重跑 ceremony）：
        1. clientDataJSON：type='webauthn.create'、challenge 是本服務發的（單次消耗）、
           origin 在准許清單；
        2. authenticatorData：rpIdHash = sha256(rp_id)、userPresent 有設、UV 依 REQUIRE_UV；
        3. public_key 是 COSE EC2 P-256 且在曲線上（純 Python，不需 crypto 套件）；
        4. 年齡區間（既有）：未滿／停發／超限 → 拒絕，伺服器什麼都不存。
        同一交易：people＋passkeys＋裝置憑證＋復原碼票據＋audit。
        回傳：contact、device_id、device_secret、recovery_code（明文只回這一次）、recovery_days。
        """
        source = str(source or "")[:64] or "unknown"
        if not self._register_rate.allow(source):
            raise AccountError(429, "註冊嘗試太多次，請稍後再試")
        if not self._install_ok("register", install, REGISTER_MAX_PER_WINDOW, REGISTER_WINDOW_SEC):
            raise AccountError(429, "註冊嘗試太多次，請稍後再試")
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        cred_id, pub_key, sign_count = self._verify_attestation(attestation)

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
            campaign_id = self._campaign_id(cur, campaign)
            cur.execute("INSERT INTO dylan_accounts.people (contact_id, age_band, age_confirmed_at, campaign_id) "
                        "VALUES (%s, %s, clock_timestamp(), %s) RETURNING id", (cid, band, campaign_id))
            person = cur.fetchone()[0]
            cur.execute("INSERT INTO dylan_accounts.passkeys (credential_id, person_id, public_key, sign_count) "
                        "VALUES (%s, %s, %s, %s)", (cred_id, person, pub_key, sign_count))
            secret_text = base64.urlsafe_b64encode(secrets.token_bytes(32)).decode("ascii")
            plat, dname = _device_info(device)
            cur.execute("INSERT INTO dylan_accounts.devices (person_id, credential_digest, platform, name) "
                        "VALUES (%s, %s, %s, %s) RETURNING id", (person, digest32(secret_text), plat, dname))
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

    def _verify_attestation(self, attestation):
        """註冊／認領共用的 Passkey 建立 ceremony 驗證（純 Python CBOR／曲線檢查）。

        1) clientDataJSON：type='webauthn.create'、challenge 是本服務發的（單次消耗）、origin 在准許清單；
        2) authenticatorData：rpIdHash = sha256(rp_id)、userPresent 有設、UV 依 REQUIRE_UV；
        3) public_key 是 COSE EC2 P-256 且在曲線上。
        回傳 (credential_id bytes, public_key COSE bytes, sign_count)。失敗一律 400，不洩漏哪一步。
        """
        cred_id, auth_data, client_json, pub_key = _parse_attestation(attestation)
        rp_id, origins = _rp_settings()
        try:
            cdata = json.loads(client_json.decode("utf-8"))
        except (ValueError, UnicodeDecodeError):
            raise AccountError(400, "註冊 attestation 格式不對", "clientDataJSON 不是 JSON")
        if not isinstance(cdata, dict):
            raise AccountError(400, "註冊 attestation 驗證失敗", "clientDataJSON 不是物件")
        if cdata.get("type") != "webauthn.create":
            raise AccountError(400, "註冊 attestation 驗證失敗", f"type={cdata.get('type')!r}")
        if not isinstance(cdata.get("challenge"), str):
            raise AccountError(400, "註冊 attestation 驗證失敗", "challenge 不是字串")
        if cdata.get("origin") not in origins:
            raise AccountError(400, "註冊 attestation 驗證失敗",
                               f"origin={cdata.get('origin')!r} 不在允許清單")
        if self._challenges.consume(cdata["challenge"]) is None:
            raise AccountError(400, "註冊 challenge 無效或已過期，請重新執行註冊流程", "challenge 無效或已過期")
        if auth_data[:32] != hashlib.sha256(rp_id.encode("utf-8")).digest():
            raise AccountError(400, "註冊 attestation 驗證失敗", "rpIdHash 不符")
        if not auth_data[32] & 0x01:
            raise AccountError(400, "註冊 attestation 驗證失敗", f"UP 未設 flags=0x{auth_data[32]:02x}")
        if REQUIRE_UV and not auth_data[32] & 0x04:
            raise AccountError(400, "註冊 attestation 驗證失敗", f"UV 未設 flags=0x{auth_data[32]:02x}")
        sign_count = int.from_bytes(auth_data[33:37], "big")
        try:
            x, y = _cose_ec2_p256(pub_key)
        except ValueError:
            raise AccountError(400, "註冊 attestation 驗證失敗", "COSE EC2 P-256 解析失敗")
        if not _p256_on_curve(x, y):
            raise AccountError(400, "註冊 attestation 驗證失敗", "公鑰不在 P-256 曲線上")
        return cred_id, pub_key, sign_count

    def _legacy_contact(self, contact_token):
        """舊聊天身分（X-Contact-Token）→ 舊 talk 聯絡人 id（必須有 hash 對得上、且還沒有帳號）。

        舊身分憑證就是當時 talk.py 發的 X-Contact-Token；資料層只存 sha256 hex。
        回傳 (contact_id, contact_hash)。憑證錯或不是舊通話身分 → 401；
        已經建立過帳號 → 409。
        """
        token = str(contact_token or "")
        if not token or len(token) > MAX_TOKEN_LEN:
            raise AccountError(401, "通話身分無效")
        want = hashlib.sha256(token.encode("utf-8")).hexdigest()
        rows = self._read(
            "SELECT p.id, p.profile->>'hash', "
            "EXISTS (SELECT 1 FROM dylan_accounts.people a WHERE a.contact_id = p.id) "
            "FROM talk_contact_profiles p WHERE p.profile->>'hash' = %s", (want,))
        if not rows:
            raise AccountError(401, "通話身分無效")
        cid, got_hash, claimed = rows[0]
        if got_hash != want:
            raise AccountError(401, "通話身分無效")
        if claimed:
            raise AccountError(409, "這個身分已經有帳號了")
        return cid, want

    def claim_begin(self, contact_token, source, install=None):
        """舊帳號認領第一步：用舊聊天身分換 Passkey 註冊 challenge。

        規格：舊使用者從仍已登入的舊 App 發起「保留原身分並建立帳號」；伺服器驗證
        當前聊天身分所有權（X-Contact-Token→talk 聯絡人），保留聯絡人 ID／好友／群組／聊天。
        不能靠暱稱或公開 ID 認領。
        """
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        if not HAVE_CRYPTO:
            raise AccountError(503, "帳號服務缺少 Passkey 驗證依賴")
        source = str(source or "")[:64] or "unknown"
        if not self._claim_begin_rate.allow(source):
            raise AccountError(429, "認領嘗試太多次，請稍後再試")
        if not self._install_ok("claim_begin", install, REGISTER_MAX_PER_WINDOW, REGISTER_WINDOW_SEC):
            raise AccountError(429, "認領嘗試太多次，請稍後再試")
        if not self.settings()[0]:
            raise AccountError(503, "帳號服務暫時停發中")
        self._legacy_contact(contact_token)            # 401／409 在這裡先擋
        rp_id, _ = _rp_settings()
        return {"challenge": self._challenges.issue(rp_id), "rp_id": rp_id,
                "expires_in": CHALLENGE_TTL_SEC}

    def claim(self, contact_token, birth_year, birth_month, attestation, source, install=None,
              device=None):
        """舊帳號認領第二步：Passkey attestation＋年齡確認 → 綁定既有 talk 聯絡人建立帳號。

        舊聊天身分（X-Contact-Token）由伺服器解析成 contact_id，不信任用戶端自報 ID。
        同一交易：people（contact_id＝既有聯絡人，不新建 profile）＋passkeys＋裝置憑證＋
        復原碼票據＋audit('claimed')；既有好友 peers／群組／聊天都在同一個 contact_id 上沿用。
        """
        source = str(source or "")[:64] or "unknown"
        if not self._claim_rate.allow(source):
            raise AccountError(429, "認領嘗試太多次，請稍後再試")
        if not self._install_ok("claim", install, REGISTER_MAX_PER_WINDOW, REGISTER_WINDOW_SEC):
            raise AccountError(429, "認領嘗試太多次，請稍後再試")
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        cid, want_hash = self._legacy_contact(contact_token)
        cred_id, pub_key, sign_count = self._verify_attestation(attestation)

        def tx(conn, cur):
            cur.execute("SELECT issuing, min_age FROM dylan_accounts.settings WHERE version = 1 FOR SHARE")
            row = cur.fetchone()
            if row is None:
                raise AccountError(503, "帳號資料層尚未就緒")
            issuing, min_age = row
            band = age_band(birth_year, birth_month, min_age)
            if band is None:
                raise AccountError(403, "目前無法建立帳號")
            if not issuing:
                raise AccountError(503, "新註冊暫時停發中")
            # 交易內再確認：同一個 contact 還是那個 hash、還沒被別的交易認領（鎖住 profile 列）。
            cur.execute("SELECT 1 FROM talk_contact_profiles WHERE id = %s AND profile->>'hash' = %s "
                        "FOR UPDATE", (cid, want_hash))
            if cur.fetchone() is None:
                raise AccountError(401, "通話身分無效")
            if cur.execute("SELECT 1 FROM dylan_accounts.people WHERE contact_id = %s", (cid,)).fetchone():
                raise AccountError(409, "這個身分已經有帳號了")
            cur.execute("INSERT INTO dylan_accounts.people (contact_id, age_band, age_confirmed_at) "
                        "VALUES (%s, %s, clock_timestamp()) RETURNING id", (cid, band))
            person = cur.fetchone()[0]
            cur.execute("INSERT INTO dylan_accounts.passkeys (credential_id, person_id, public_key, sign_count) "
                        "VALUES (%s, %s, %s, %s)", (cred_id, person, pub_key, sign_count))
            secret_text = base64.urlsafe_b64encode(secrets.token_bytes(32)).decode("ascii")
            plat, dname = _device_info(device)
            cur.execute("INSERT INTO dylan_accounts.devices (person_id, credential_digest, platform, name) "
                        "VALUES (%s, %s, %s, %s) RETURNING id", (person, digest32(secret_text), plat, dname))
            dev_id = cur.fetchone()[0]
            code = secrets.token_urlsafe(24)
            cur.execute("INSERT INTO dylan_accounts.tickets (digest, purpose, person_id, expires_at) "
                        "VALUES (%s, 'recovery', %s, clock_timestamp() + %s * interval '1 second')",
                        (digest32(code), person, TICKET_RECOVERY_TTL_SEC))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'claimed')", (person,))
            return {"contact": cid, "device_id": str(dev_id), "device_secret": secret_text,
                    "recovery_code": code, "recovery_days": TICKET_RECOVERY_TTL_SEC // 86400}

        return self._tx(tx)

    def reissue_recovery_code(self, token, source=None, install=None):
        """補發／重置復原碼（已登入的裝置）：撤銷舊的未用復原碼、發新的（明文只回這一次）。

        規格「可重建的單次復原碼」：需要有效裝置憑證 X-Account-Token（失效／撤銷／停用 → 401）。
        同一交易：把這個人所有未用、未撤銷的 recovery 票據設 revoked_at（舊碼立即失效）→
        INSERT 新 recovery 票據（有效 TICKET_RECOVERY_TTL_SEC）→ audit('recovery_reissued')。
        回 {"recovery_code", "recovery_days"}。每來源限流；停發中 trigger 55000 → 503。
        """
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        src = str(source or "")[:64] or "unknown"
        if not self._recovery_rate.allow(src):
            raise AccountError(429, "補發復原碼次數太多次，請稍後再試")
        if not self._install_ok("recovery_code", install, RECOVERY_REISSUE_MAX_PER_WINDOW,
                                RECOVERY_REISSUE_WINDOW_SEC):
            raise AccountError(429, "補發復原碼次數太多次，請稍後再試")
        token = str(token or "")
        dg_token = digest32(token) if token and len(token) <= MAX_TOKEN_LEN else None

        def tx(conn, cur):
            if dg_token is None:
                raise AccountError(401, "裝置憑證無效")
            cur.execute("SELECT d.id, p.id FROM dylan_accounts.devices d "
                        "JOIN dylan_accounts.people p ON p.id = d.person_id "
                        "WHERE d.credential_digest = %s AND d.revoked_at IS NULL AND p.disabled_at IS NULL",
                        (dg_token,))
            row = cur.fetchone()
            if row is None:
                raise AccountError(401, "裝置憑證無效")
            person = row[1]
            cur.execute("UPDATE dylan_accounts.tickets SET revoked_at = clock_timestamp() "
                        "WHERE person_id = %s AND purpose = 'recovery' "
                        "AND revoked_at IS NULL AND consumed_at IS NULL", (person,))
            code = secrets.token_urlsafe(24)
            cur.execute("INSERT INTO dylan_accounts.tickets (digest, purpose, person_id, expires_at) "
                        "VALUES (%s, 'recovery', %s, clock_timestamp() + %s * interval '1 second')",
                        (digest32(code), person, TICKET_RECOVERY_TTL_SEC))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) "
                        "VALUES (%s, 'recovery_reissued')", (person,))
            return {"recovery_code": code, "recovery_days": TICKET_RECOVERY_TTL_SEC // 86400}

        return self._tx(tx)

    def redeem(self, code, purpose, device=None):
        """兌換一次性代碼：device（新裝置憑證）或 recovery（全數遺失：撤銷全部裝置再發新憑證）。

        代碼就是憑證：伺服器從票據解析人，不信任用戶端給的人員 ID。
        單一交易；redeem.sql 只回傳一列才繼續（停發閘門、未過期、未消耗、未撤銷、
        人員一致）；business 寫入（撤銷舊裝置／建裝置憑證／audit）在同一交易。
        好友邀請走 accept_invite（另一方法、同一個 redeem.sql friend 契約）；
        這裡只處理 device／recovery。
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
            cur.execute("SELECT device_limit FROM dylan_accounts.settings WHERE version = 1")
            limit_row = cur.fetchone()
            if limit_row is not None:
                cur.execute("SELECT count(*) FROM dylan_accounts.devices "
                            "WHERE person_id = %s AND revoked_at IS NULL", (person,))
                if cur.fetchone()[0] >= int(limit_row[0]):
                    raise AccountError(409, "已達到裝置數上限")
            secret_text = base64.urlsafe_b64encode(secrets.token_bytes(32)).decode("ascii")
            plat, dname = _device_info(device)
            cur.execute("INSERT INTO dylan_accounts.devices (person_id, credential_digest, platform, name) "
                        "VALUES (%s, %s, %s, %s) RETURNING id", (person, digest32(secret_text), plat, dname))
            dev_id = cur.fetchone()[0]
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, %s)",
                        (person, "redeemed_" + purpose))
            return {"contact": got[0][1], "device_id": str(dev_id), "device_secret": secret_text}

        return self._tx(tx)

    def create_invite(self, token, source, install=None):
        """邀請者建立好友邀請（公開自助；裝置憑證認證）。

        產生 friend 票據（purpose='friend'、有效 TICKET_FRIEND_TTL_SEC 秒）並回一次性
        兌換碼；邀請者把代碼給好友（band 外、聊天 App 等），好友用 accept_invite 兌換。
        每來源速率限制＋每人 pending 好友邀請上限；停發／未接線 → 503。
        回傳：{code, expires_in}。
        """
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        source = str(source or "")[:64] or "unknown"
        if not self._invite_rate.allow(source):
            raise AccountError(429, "邀請嘗試太多次，請稍後再試", retry_after=self._invite_rate.retry_after(source))
        if not self._install_ok("invite", install, self.invite_max, self.invite_window):
            raise AccountError(429, "邀請嘗試太多次，請稍後再試", retry_after=self._invite_rate.retry_after(source))

        def tx(conn, cur):
            cur.execute("SELECT issuing, invite_ttl_sec FROM dylan_accounts.settings WHERE version = 1 FOR SHARE")
            row = cur.fetchone()
            if row is None:
                raise AccountError(503, "帳號資料層尚未就緒")
            if not row[0]:
                raise AccountError(503, "帳號服務暫時停發中")
            invite_ttl = int(row[1])
            cur.execute("SELECT count(*) FROM dylan_accounts.tickets "
                        "WHERE person_id = %s AND purpose = 'friend' AND consumed_at IS NULL "
                        "AND revoked_at IS NULL AND expires_at > clock_timestamp()", (me[1],))
            if cur.fetchone()[0] >= self.invite_pending_max:
                raise AccountError(409, "你已有多個未接受的邀請")
            code = secrets.token_urlsafe(24)
            cur.execute("INSERT INTO dylan_accounts.tickets (digest, purpose, person_id, expires_at) "
                        "VALUES (%s, 'friend', %s, clock_timestamp() + %s * interval '1 second')",
                        (digest32(code), me[1], invite_ttl))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'invite_created')",
                        (me[1],))
            return {"code": code, "expires_in": invite_ttl}

        return self._tx(tx)

    def create_targeted_invite(self, token, to_contact, source, install=None):
        """建立「指定對象」的好友邀請（A8：App 好友邀請待處理佇列）。

        和傳統一次性代碼（create_invite）並存、不改它。{to: 對方 contact_id}：
        對方存在且未停用、不是自己、還不是好友；重複送同一對象的 pending 邀請 → 回既有那一筆（idempotent）。
        每人 pending（我送出未處理）上限 TARGETED_PENDING_MAX；audit('invite_created')。
        回 {"id": uuid, "to": contact_id}。
        """
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        src = str(source or "")[:64] or "unknown"
        if not self._invite_rate.allow(src):
            raise AccountError(429, "邀請嘗試太多次，請稍後再試", retry_after=self._invite_rate.retry_after(src))
        if not self._install_ok("invite", install, self.invite_max, self.invite_window):
            raise AccountError(429, "邀請嘗試太多次，請稍後再試", retry_after=self._invite_rate.retry_after(src))
        target = str(to_contact or "").strip()
        if not target or target == me[2]:
            raise AccountError(400, "邀請對象不對")

        def tx(conn, cur):
            cur.execute("SELECT issuing FROM dylan_accounts.settings WHERE version = 1 FOR SHARE")
            row = cur.fetchone()
            if row is None:
                raise AccountError(503, "帳號資料層尚未就緒")
            if not row[0]:
                raise AccountError(503, "帳號服務暫時停發中")
            cur.execute("SELECT id, disabled_at FROM dylan_accounts.people WHERE contact_id = %s", (target,))
            trow = cur.fetchone()
            if trow is None or trow[1] is not None:
                raise AccountError(404, "找不到這個人")
            target_person = trow[0]
            cur.execute("SELECT 1 FROM dylan_accounts.blocks WHERE (blocker_id = %s AND blocked_id = %s) "
                        "OR (blocker_id = %s AND blocked_id = %s)",
                        (me[1], target_person, target_person, me[1]))
            if cur.fetchone() is not None:
                raise AccountError(404, "找不到這個人")
            cur.execute("SELECT 1 FROM talk_contact_relationships WHERE kind = 'peers' AND "
                        "((contact_id = %s AND peer_id = %s) OR (contact_id = %s AND peer_id = %s))",
                        (me[2], target, target, me[2]))
            if cur.fetchone() is not None:
                raise AccountError(409, "你們已經是好友了")
            cur.execute("SELECT id FROM dylan_accounts.incoming_invites "
                        "WHERE from_person_id = %s AND to_person_id = %s AND status = 'pending'",
                        (me[1], target_person))
            existing = cur.fetchone()
            if existing is not None:
                return {"id": str(existing[0]), "to": target}
            cur.execute("SELECT count(*) FROM dylan_accounts.incoming_invites "
                        "WHERE from_person_id = %s AND status = 'pending'", (me[1],))
            if cur.fetchone()[0] >= TARGETED_PENDING_MAX:
                raise AccountError(429, "你已有多個未接受的邀請")
            cur.execute("INSERT INTO dylan_accounts.incoming_invites (from_person_id, to_person_id) "
                        "VALUES (%s, %s) RETURNING id", (me[1], target_person))
            inv_id = cur.fetchone()[0]
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'invite_created')",
                        (me[1],))
            return {"id": str(inv_id), "to": target}

        return self._tx(tx)

    def incoming_invites(self, token):
        """待我處理的好友邀請（A8）：[{"id","from":{"contact","name"},"via_group":null,"at"}...]。

        只列 status='pending'、邀請者未停用；依建立時間新到舊；at＝毫秒 timestamp。
        """
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        rows = self._read(
            "SELECT i.id, i.created_at, fp.contact_id, "
            "COALESCE(tp.profile -> 'profile' ->> 'name', tp.profile ->> 'name', '') "
            "FROM dylan_accounts.incoming_invites i "
            "JOIN dylan_accounts.people fp ON fp.id = i.from_person_id "
            "LEFT JOIN talk_contact_profiles tp ON tp.id = fp.contact_id "
            "WHERE i.to_person_id = %s AND i.status = 'pending' AND fp.disabled_at IS NULL "
            "AND NOT EXISTS (SELECT 1 FROM dylan_accounts.blocks b "
            "WHERE (b.blocker_id = %s AND b.blocked_id = i.from_person_id) "
            "   OR (b.blocker_id = i.from_person_id AND b.blocked_id = %s)) "
            "ORDER BY i.created_at DESC", (me[1], me[1], me[1]))
        return [{"id": str(r[0]), "from": {"contact": r[2], "name": r[3] or ""},
                 "via_group": None, "at": int(r[1].timestamp() * 1000)} for r in rows]

    def respond_incoming_invite(self, token, invite_id, accept):
        """接受／婉拒指定對象的好友邀請（A8）。接受 → 同一交易寫雙向 peers＋audit。

        id 格式錯／不是我的／不是 pending → 404「沒有這個邀請」（不洩漏）。
        已是好友 → 409「你們已經是好友了」。回傳接受：{"friend_contact": …}；婉拒：{"ok": True}。
        """
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        try:
            inv_uuid = uuid.UUID(str(invite_id or ""))
        except (ValueError, AttributeError):
            raise AccountError(404, "沒有這個邀請")

        def tx(conn, cur):
            cur.execute("SELECT i.from_person_id, i.status, fp.contact_id, fp.disabled_at "
                        "FROM dylan_accounts.incoming_invites i "
                        "JOIN dylan_accounts.people fp ON fp.id = i.from_person_id "
                        "WHERE i.id = %s AND i.to_person_id = %s FOR UPDATE OF i",
                        (inv_uuid, me[1]))
            row = cur.fetchone()
            if row is None or row[1] != "pending" or row[3] is not None:
                raise AccountError(404, "沒有這個邀請")
            from_person, from_contact = row[0], row[2]
            cur.execute("SELECT 1 FROM dylan_accounts.blocks WHERE (blocker_id = %s AND blocked_id = %s) "
                        "OR (blocker_id = %s AND blocked_id = %s)",
                        (me[1], from_person, from_person, me[1]))
            if cur.fetchone() is not None:
                raise AccountError(404, "沒有這個邀請")
            if not accept:
                cur.execute("UPDATE dylan_accounts.incoming_invites SET status = 'declined', "
                            "resolved_at = clock_timestamp() WHERE id = %s", (inv_uuid,))
                cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) "
                            "VALUES (%s, 'invite_declined')", (me[1],))
                return {"ok": True}
            cur.execute("SELECT 1 FROM talk_contact_relationships WHERE kind = 'peers' AND "
                        "((contact_id = %s AND peer_id = %s) OR (contact_id = %s AND peer_id = %s))",
                        (from_contact, me[2], me[2], from_contact))
            if cur.fetchone() is not None:
                raise AccountError(409, "你們已經是好友了")
            cur.execute("SELECT COALESCE(MAX(position), 0) + 1 FROM talk_contact_relationships "
                        "WHERE contact_id = %s AND kind = 'peers'", (from_contact,))
            pos_from = cur.fetchone()[0]
            cur.execute("SELECT COALESCE(MAX(position), 0) + 1 FROM talk_contact_relationships "
                        "WHERE contact_id = %s AND kind = 'peers'", (me[2],))
            pos_me = cur.fetchone()[0]
            cur.execute("INSERT INTO talk_contact_relationships (contact_id, kind, position, peer_id) "
                        "VALUES (%s, 'peers', %s, %s)", (from_contact, pos_from, me[2]))
            cur.execute("INSERT INTO talk_contact_relationships (contact_id, kind, position, peer_id) "
                        "VALUES (%s, 'peers', %s, %s)", (me[2], pos_me, from_contact))
            cur.execute("UPDATE dylan_accounts.incoming_invites SET status = 'accepted', "
                        "resolved_at = clock_timestamp() WHERE id = %s", (inv_uuid,))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'friend_accepted')",
                        (me[1],))
            return {"friend_contact": from_contact}

        return self._tx(tx)

    def accept_invite(self, token, code):
        """受邀請者兌換好友邀請代碼（裝置憑證認證）；建立雙向友誼。

        redeem.sql friend 分支：票據的人（邀請者）≠ 受邀請者、受邀請者存在且未停用、
        未過期／未消耗／未撤銷、issuing 開；回傳邀請者的 (person_id, contact_id)。同一
        交易寫 talk_contact_relationships 'peers' 雙向（position＝各自目前 max＋1、1-based）。
        已經是好友 → 409（交易回復、邀請者票據保留未消耗）。同時兌換撞 PK 得 409、
        用戶端重試。回傳：{friend_contact}。
        """
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        code = str(code or "")
        if not code or len(code) > MAX_TOKEN_LEN:
            raise AccountError(400, "邀請代碼格式不對")
        dg = digest32(code)

        def tx(conn, cur):
            cur.execute("SELECT 1 FROM dylan_accounts.tickets WHERE digest = %s AND purpose = 'friend'",
                        (dg,))
            if cur.fetchone() is None:
                raise AccountError(404, "沒有這個邀請")
            cur.execute(REDEEM_SQL_PSYCOPG, {"digest": dg, "purpose": "friend", "person": me[1]})
            got = cur.fetchall()
            if len(got) != 1:
                raise AccountError(409, "這個邀請無效、已失效或已被接受")
            inviter_person, inviter_contact = got[0]
            cur.execute("SELECT 1 FROM dylan_accounts.blocks WHERE (blocker_id = %s AND blocked_id = %s) "
                        "OR (blocker_id = %s AND blocked_id = %s)",
                        (me[1], inviter_person, inviter_person, me[1]))
            if cur.fetchone() is not None:
                raise AccountError(404, "沒有這個邀請")
            # 已經是好友（雙向任一方向）→ 拒絕（交易回復、邀請者票據保留未消耗）。
            cur.execute("SELECT 1 FROM talk_contact_relationships WHERE kind = 'peers' AND "
                        "((contact_id = %s AND peer_id = %s) OR (contact_id = %s AND peer_id = %s))",
                        (inviter_contact, me[2], me[2], inviter_contact))
            if cur.fetchone() is not None:
                raise AccountError(409, "你們已經是好友了")
            # 寫 'peers' 雙向：邀請者↔受邀請者（position＝各自目前 max＋1、1-based）。
            cur.execute("SELECT COALESCE(MAX(position), 0) + 1 FROM talk_contact_relationships "
                        "WHERE contact_id = %s AND kind = 'peers'", (inviter_contact,))
            pos_inv = cur.fetchone()[0]
            cur.execute("SELECT COALESCE(MAX(position), 0) + 1 FROM talk_contact_relationships "
                        "WHERE contact_id = %s AND kind = 'peers'", (me[2],))
            pos_rec = cur.fetchone()[0]
            cur.execute("INSERT INTO talk_contact_relationships (contact_id, kind, position, peer_id) "
                        "VALUES (%s, 'peers', %s, %s)", (inviter_contact, pos_inv, me[2]))
            cur.execute("INSERT INTO talk_contact_relationships (contact_id, kind, position, peer_id) "
                        "VALUES (%s, 'peers', %s, %s)", (me[2], pos_rec, inviter_contact))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'friend_accepted')",
                        (me[1],))
            return {"friend_contact": inviter_contact}

        return self._tx(tx)

    # ---------- A25：可撤銷好友 QR／連結 token、聯絡人雜湊比對、我的常用活動 ----------
    FRIEND_TOKEN_TTL = {"qr": 600, "link": 7 * 24 * 3600}
    FAVORITE_KEYS = ("ride", "hiking", "ball", "golf", "dinner", "care", "family")

    def _public_base(self):
        return (os.environ.get("DYLAN_PUBLIC_BASE") or "https://chat.bluemagpie.app").rstrip("/")

    def create_friend_token(self, token, kind):
        """A25：建立好友 QR／連結 token（qr 10 分、link 7 天；同帳號同 kind 只留最新一個）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        kind = str(kind or "")
        if kind not in self.FRIEND_TOKEN_TTL:
            raise AccountError(400, "邀請形式不對")
        ttl = self.FRIEND_TOKEN_TTL[kind]

        def tx(conn, cur):
            cur.execute("SELECT issuing FROM dylan_accounts.settings WHERE version = 1 FOR SHARE")
            row = cur.fetchone()
            if row is None:
                raise AccountError(503, "帳號資料層尚未就緒")
            if not row[0]:
                raise AccountError(503, "帳號服務暫時停發中")
            cur.execute("UPDATE dylan_accounts.friend_tokens SET revoked_at = clock_timestamp() "
                        "WHERE person_id = %s AND kind = %s AND revoked_at IS NULL", (me[1], kind))
            plain = secrets.token_urlsafe(24)
            cur.execute("INSERT INTO dylan_accounts.friend_tokens (person_id, kind, digest, expires_at) "
                        "VALUES (%s, %s, %s, clock_timestamp() + %s * interval '1 second') "
                        "RETURNING (extract(epoch FROM expires_at) * 1000)::bigint",
                        (me[1], kind, digest32(plain), ttl))
            exp = int(cur.fetchone()[0])
            return {"token": plain, "url": f"{self._public_base()}/invite/{plain}", "expires_at": exp}

        return self._tx(tx)

    def pause_friend_tokens(self, token, paused):
        """A25：暫停／恢復這個帳號的 QR 被掃（link 不受影響）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if not isinstance(paused, bool):
            raise AccountError(400, "格式不對")

        def tx(conn, cur):
            cur.execute("INSERT INTO dylan_accounts.friend_token_settings (person_id, qr_paused, updated_at) "
                        "VALUES (%s, %s, clock_timestamp()) "
                        "ON CONFLICT (person_id) DO UPDATE SET qr_paused = EXCLUDED.qr_paused, "
                        "updated_at = clock_timestamp()", (me[1], paused))
            return {"paused": paused}

        return self._tx(tx)

    def revoke_friend_tokens(self, token):
        """A25：撤銷這個帳號所有好友 QR／連結 token。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")

        def tx(conn, cur):
            cur.execute("UPDATE dylan_accounts.friend_tokens SET revoked_at = clock_timestamp() "
                        "WHERE person_id = %s AND revoked_at IS NULL", (me[1],))
            return {"ok": True}

        return self._tx(tx)

    def friend_token_preview(self, token_value, viewer_token=None):
        """A25：預覽好友 token（公開；不回其他資料）。status: ok／paused／expired／used。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        value = str(token_value or "")
        if not value or len(value) > 256:
            raise AccountError(404, "找不到這個邀請")
        viewer = self.person_for_token(viewer_token) if viewer_token else None
        rows = self._read(
            "SELECT ft.kind, ft.expires_at, ft.revoked_at, p.id, p.contact_id, p.disabled_at, "
            "COALESCE(tp.profile -> 'profile' ->> 'name', tp.profile ->> 'name', ''), "
            "COALESCE((SELECT qr_paused FROM dylan_accounts.friend_token_settings s "
            "WHERE s.person_id = p.id), false) "
            "FROM dylan_accounts.friend_tokens ft JOIN dylan_accounts.people p ON p.id = ft.person_id "
            "LEFT JOIN talk_contact_profiles tp ON tp.id = p.contact_id "
            "WHERE ft.digest = %s", (digest32(value),))
        if not rows or rows[0][5] is not None:
            raise AccountError(404, "找不到這個邀請")
        kind, expires_at, revoked_at, owner_person, owner_contact, _, name, paused = rows[0]
        now = time.time()
        if revoked_at is not None or expires_at.timestamp() <= now:
            status = "expired"
        elif kind == "qr" and paused:
            status = "paused"
        elif viewer is not None and viewer[1] == owner_person:
            status = "used"
        else:
            status = "ok"
        return {"contact": owner_contact, "name": name or "", "status": status, "kind": kind}

    def accept_friend_token(self, token, token_value):
        """A25：掃 QR／點連結加好友（直接建立雙向 peers；token 不消耗、可多人用到過期）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        value = str(token_value or "")
        if not value or len(value) > 256:
            raise AccountError(404, "找不到這個邀請")

        def tx(conn, cur):
            cur.execute(
                "SELECT ft.id, ft.person_id, ft.kind, ft.expires_at, ft.revoked_at, "
                "p.contact_id, p.disabled_at, "
                "COALESCE((SELECT qr_paused FROM dylan_accounts.friend_token_settings s "
                "WHERE s.person_id = p.id), false) "
                "FROM dylan_accounts.friend_tokens ft JOIN dylan_accounts.people p ON p.id = ft.person_id "
                "WHERE ft.digest = %s FOR UPDATE OF ft", (digest32(value),))
            row = cur.fetchone()
            if row is None or row[6] is not None:
                raise AccountError(404, "找不到這個邀請")
            _, owner_person, kind, expires_at, revoked_at, owner_contact, _, paused = row
            cur.execute("SELECT clock_timestamp() >= %s", (expires_at,))
            expired = cur.fetchone()[0]
            if revoked_at is not None:
                raise AccountError(410, "邀請已失效")
            if expired:
                raise AccountError(410, "邀請已過期")
            if kind == "qr" and paused:
                raise AccountError(403, "對方已暫停讓人加好友")
            if owner_person == me[1]:
                raise AccountError(409, "不能加自己為好友")
            cur.execute("SELECT 1 FROM dylan_accounts.blocks WHERE (blocker_id = %s AND blocked_id = %s) "
                        "OR (blocker_id = %s AND blocked_id = %s)",
                        (me[1], owner_person, owner_person, me[1]))
            if cur.fetchone() is not None:
                raise AccountError(404, "找不到這個邀請")
            cur.execute("SELECT 1 FROM talk_contact_relationships WHERE kind = 'peers' AND "
                        "((contact_id = %s AND peer_id = %s) OR (contact_id = %s AND peer_id = %s))",
                        (owner_contact, me[2], me[2], owner_contact))
            if cur.fetchone() is not None:
                raise AccountError(409, "你們已經是好友了")
            cur.execute("SELECT COALESCE(MAX(position), 0) + 1 FROM talk_contact_relationships "
                        "WHERE contact_id = %s AND kind = 'peers'", (owner_contact,))
            pos_owner = cur.fetchone()[0]
            cur.execute("SELECT COALESCE(MAX(position), 0) + 1 FROM talk_contact_relationships "
                        "WHERE contact_id = %s AND kind = 'peers'", (me[2],))
            pos_me = cur.fetchone()[0]
            cur.execute("INSERT INTO talk_contact_relationships (contact_id, kind, position, peer_id) "
                        "VALUES (%s, 'peers', %s, %s)", (owner_contact, pos_owner, me[2]))
            cur.execute("INSERT INTO talk_contact_relationships (contact_id, kind, position, peer_id) "
                        "VALUES (%s, 'peers', %s, %s)", (me[2], pos_me, owner_contact))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'friend_accepted')",
                        (me[1],))
            return {"friends": [owner_contact], "contact": owner_contact}

        return self._tx(tx)

    def match_contacts(self, token, hashes):
        """A25：手機聯絡人雜湊比對（只收 sha256(E.164) hex；不存 raw 電話）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if not isinstance(hashes, list) or len(hashes) > 1000:
            raise AccountError(400, "格式不對")
        norm = []
        for h in hashes:
            if not isinstance(h, str) or not re.fullmatch(r"[0-9a-fA-F]{16,64}", h):
                raise AccountError(400, "電話雜湊不對")
            norm.append(h.lower())
        if not norm:
            return {"matches": []}
        uniq = sorted(set(norm))
        rows = self._read(
            "SELECT encode(h.hash, 'hex'), p.contact_id, "
            "COALESCE(tp.profile -> 'profile' ->> 'name', tp.profile ->> 'name', '') "
            "FROM dylan_accounts.contact_hashes h JOIN dylan_accounts.people p ON p.id = h.person_id "
            "LEFT JOIN talk_contact_profiles tp ON tp.id = p.contact_id "
            "WHERE p.disabled_at IS NULL AND encode(h.hash, 'hex') = ANY(%s::text[]) "
            "AND NOT EXISTS (SELECT 1 FROM dylan_accounts.blocks b "
            "WHERE (b.blocker_id = %s AND b.blocked_id = p.id) OR (b.blocker_id = p.id AND b.blocked_id = %s))", (uniq, me[1], me[1]))
        return {"matches": [{"hash": r[0], "contact": r[1], "name": r[2] or ""} for r in rows]}

    def get_prefs(self, token):
        """A25：我的常用活動（favorites）。沒有資料回空陣列＋has_favorites:false。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        rows = self._read(
            "SELECT favorites, (extract(epoch FROM updated_at) * 1000)::bigint "
            "FROM dylan_accounts.prefs WHERE person_id = %s", (me[1],))
        if not rows:
            return {"prefs": {"favorites": [], "updated_at": None, "has_favorites": False}}
        fav = rows[0][0] if isinstance(rows[0][0], list) else []
        return {"prefs": {"favorites": fav, "updated_at": int(rows[0][1]), "has_favorites": True}}

    def set_prefs(self, token, body):
        """A25：更新常用活動 {favorites:[keys]}（keys 限 7 種、最多 4、去重保留順序）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if not isinstance(body, dict):
            raise AccountError(400, "格式不對")
        favs = body.get("favorites")
        if not isinstance(favs, list):
            raise AccountError(400, "格式不對")
        out = []
        for k in favs:
            if not isinstance(k, str) or k not in self.FAVORITE_KEYS:
                raise AccountError(400, "不認識的活動")
            if k not in out:
                out.append(k)
        if len(out) > 4:
            raise AccountError(400, "常用活動最多 4 個")

        def tx(conn, cur):
            cur.execute("INSERT INTO dylan_accounts.prefs (person_id, favorites, updated_at) "
                        "VALUES (%s, %s::jsonb, clock_timestamp()) "
                        "ON CONFLICT (person_id) DO UPDATE SET favorites = EXCLUDED.favorites, "
                        "updated_at = clock_timestamp() "
                        "RETURNING favorites, (extract(epoch FROM updated_at) * 1000)::bigint",
                        (me[1], json.dumps(out, ensure_ascii=False)))
            r = cur.fetchone()
            fav = r[0] if isinstance(r[0], list) else out
            return {"prefs": {"favorites": fav, "updated_at": int(r[1]), "has_favorites": True}}

        return self._tx(tx)

    # ---------- A27：鈴聲與提醒音設定同步（sound_prefs） ----------
    SOUND_CALL_IDS = ("magpie", "morning", "stream", "wave", "gong", "silent")
    SOUND_MSG_IDS = ("chirp", "drop", "wood", "chime", "silent")
    SOUND_REMIND_DEFAULTS = {"safety": "alarm", "meet": "horn", "care": "dingdong",
                             "vote": "wood3", "suggest": "chime"}
    SOUND_REMIND_IDS = ("alarm", "horn", "dingdong", "wood3", "chime", "silent")
    SOUND_VIB_IDS = ("rhythm", "strong", "light", "off")

    def _sound_defaults(self):
        return {"call": "magpie", "msg": "chirp", "remind": dict(self.SOUND_REMIND_DEFAULTS),
                "targets": {}, "labels": {}, "vib": "rhythm", "night": True, "fade": True, "own": []}

    def get_sound_prefs(self, token):
        """A27：鈴聲設定（沒有資料回預設＋has_sounds:false）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        rows = self._read(
            "SELECT sounds, (extract(epoch FROM updated_at) * 1000)::bigint "
            "FROM dylan_accounts.sound_prefs WHERE person_id = %s", (me[1],))
        if not rows:
            return {"sounds": {**self._sound_defaults(), "updated_at": None, "has_sounds": False}}
        stored = rows[0][0] if isinstance(rows[0][0], dict) else {}
        out = {**self._sound_defaults(), **stored}
        out["remind"] = {**self.SOUND_REMIND_DEFAULTS, **(stored.get("remind") or {})}
        out["updated_at"] = int(rows[0][1])
        out["has_sounds"] = True
        return {"sounds": out}

    def set_sound_prefs(self, token, body):
        """A27：更新鈴聲設定（白名單驗證；音檔不上傳，只同步 own id／名字）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if not isinstance(body, dict) or not isinstance(body.get("sounds"), dict):
            raise AccountError(400, "鈴聲設定不對")
        s = body["sounds"]
        allowed = {"call", "msg", "remind", "targets", "labels", "vib", "night", "fade", "own",
                   "updated_at", "has_sounds"}
        if set(s) - allowed:
            raise AccountError(400, "鈴聲設定不對")
        # own（最多 10、名稱 1–24、只存 id/name）
        own_out, own_ids = [], set()
        own_raw = s.get("own", [])
        if own_raw is not None and not isinstance(own_raw, list):
            raise AccountError(400, "鈴聲設定不對")
        for item in (own_raw or []):
            if not isinstance(item, dict):
                raise AccountError(400, "鈴聲設定不對")
            oid = item.get("id")
            name = item.get("name")
            if not isinstance(oid, str) or not re.fullmatch(r"[A-Za-z0-9_.-]{1,64}", oid):
                raise AccountError(400, "鈴聲設定不對")
            if not isinstance(name, str) or not (1 <= len(name.strip()) <= 24):
                raise AccountError(400, "鈴聲設定不對")
            if oid in own_ids:
                raise AccountError(400, "鈴聲設定不對")
            own_ids.add(oid)
            own_out.append({"id": oid, "name": name.strip()})
        if len(own_out) > 10:
            raise AccountError(400, "鈴聲設定不對")
        call = s.get("call", "magpie")
        if not isinstance(call, str) or (call not in self.SOUND_CALL_IDS and call not in own_ids):
            raise AccountError(400, "不認識的聲音")
        msg = s.get("msg", "chirp")
        if not isinstance(msg, str) or msg not in self.SOUND_MSG_IDS:
            raise AccountError(400, "不認識的聲音")
        remind = dict(self.SOUND_REMIND_DEFAULTS)
        rem_in = s.get("remind", {})
        if rem_in is not None and not isinstance(rem_in, dict):
            raise AccountError(400, "鈴聲設定不對")
        for k, v in (rem_in or {}).items():
            if k not in self.SOUND_REMIND_DEFAULTS:
                raise AccountError(400, "鈴聲設定不對")
            if v == "silent" and k == "safety":
                raise AccountError(400, "平安異常不能設靜音")
            if not isinstance(v, str) or v not in self.SOUND_REMIND_IDS:
                raise AccountError(400, "不認識的聲音")
            remind[k] = v
        vib = s.get("vib", "rhythm")
        if not isinstance(vib, str) or vib not in self.SOUND_VIB_IDS:
            raise AccountError(400, "鈴聲設定不對")
        night = s.get("night", True)
        fade = s.get("fade", True)
        if not isinstance(night, bool) or not isinstance(fade, bool):
            raise AccountError(400, "鈴聲設定不對")
        targets_in = s.get("targets", {})
        if targets_in is not None and not isinstance(targets_in, dict):
            raise AccountError(400, "鈴聲設定不對")
        targets = {}
        for k, v in (targets_in or {}).items():
            if not isinstance(k, str) or not (k.startswith("c:") or k.startswith("g:")) or len(k) <= 2 or len(k) > 100:
                raise AccountError(400, "鈴聲設定不對")
            if not isinstance(v, str):
                raise AccountError(400, "不認識的聲音")
            if v == "default" or v in self.SOUND_CALL_IDS or v in own_ids:
                targets[k] = v
            else:
                raise AccountError(400, "不認識的聲音")
        labels_in = s.get("labels", {})
        if labels_in is not None and not isinstance(labels_in, dict):
            raise AccountError(400, "鈴聲設定不對")
        labels = {}
        for k, v in (labels_in or {}).items():
            if not isinstance(k, str) or not (k.startswith("c:") or k.startswith("g:")) or len(k) <= 2 or len(k) > 100:
                raise AccountError(400, "鈴聲設定不對")
            if not isinstance(v, str) or len(v.strip()) > 40:
                raise AccountError(400, "鈴聲設定不對")
            labels[k] = v.strip()
        norm = {"call": call, "msg": msg, "remind": remind, "targets": targets, "labels": labels,
                "vib": vib, "night": night, "fade": fade, "own": own_out}

        def tx(conn, cur):
            cur.execute("INSERT INTO dylan_accounts.sound_prefs (person_id, sounds, updated_at) "
                        "VALUES (%s, %s::jsonb, clock_timestamp()) "
                        "ON CONFLICT (person_id) DO UPDATE SET sounds = EXCLUDED.sounds, "
                        "updated_at = clock_timestamp() "
                        "RETURNING (extract(epoch FROM updated_at) * 1000)::bigint",
                        (me[1], json.dumps(norm, ensure_ascii=False)))
            ms = int(cur.fetchone()[0])
            return {"sounds": {**norm, "updated_at": ms, "has_sounds": True}}

        return self._tx(tx)

    # ---------- A26：帳號模式來電推播 token ----------
    def contact_names(self, contacts):
        """contacts → {contact_id: 顯示名稱}（通話顯示用）。"""
        ids = [str(c) for c in (contacts or []) if c]
        if not ids or not self.available:
            return {}
        rows = self._read(
            "SELECT p.contact_id, COALESCE(tp.profile -> 'profile' ->> 'name', tp.profile ->> 'name', '') "
            "FROM dylan_accounts.people p LEFT JOIN talk_contact_profiles tp ON tp.id = p.contact_id "
            "WHERE p.contact_id = ANY(%s::text[])", (ids,))
        return {r[0]: (r[1] or "") for r in rows}

    def set_account_push(self, token, body):
        """A26：登記帳號模式來電推播 {platform: fcm|apns, token, env?, call?, video?}；token 空＝取消該平台。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if not isinstance(body, dict):
            raise AccountError(400, "格式不對")
        platform = body.get("platform")
        if platform not in ("fcm", "apns"):
            raise AccountError(400, "不認得的推播平台")
        tok = body.get("token")
        if tok is not None and not isinstance(tok, str):
            raise AccountError(400, "格式不對")
        tok = str(tok or "").strip()[:512]
        env = "sandbox" if body.get("env") == "sandbox" else "prod"
        call_enabled = body.get("call", True)
        video = body.get("video", False)
        if not isinstance(call_enabled, bool) or not isinstance(video, bool):
            raise AccountError(400, "格式不對")

        def tx(conn, cur):
            if not tok:
                cur.execute("DELETE FROM dylan_accounts.push_tokens WHERE person_id = %s AND platform = %s",
                            (me[1], platform))
                return {"ok": True}
            cur.execute("DELETE FROM dylan_accounts.push_tokens "
                        "WHERE platform = %s AND token = %s AND person_id <> %s", (platform, tok, me[1]))
            cur.execute("INSERT INTO dylan_accounts.push_tokens "
                        "(person_id, platform, token, env, call_enabled, video, updated_at) "
                        "VALUES (%s, %s, %s, %s, %s, %s, clock_timestamp()) "
                        "ON CONFLICT (person_id, platform, token) DO UPDATE SET env = EXCLUDED.env, "
                        "call_enabled = EXCLUDED.call_enabled, video = EXCLUDED.video, "
                        "updated_at = clock_timestamp()", (me[1], platform, tok, env, call_enabled, video))
            return {"ok": True}

        return self._tx(tx)

    def account_push_targets(self, contacts):
        """A26：這些 contact 的來電推播 token 清單（內部用；不回傳到 API）。"""
        ids = [str(c) for c in (contacts or []) if c]
        if not ids or not self.available:
            return []
        rows = self._read(
            "SELECT p.contact_id, t.platform, t.token, t.env, t.call_enabled, t.video "
            "FROM dylan_accounts.push_tokens t JOIN dylan_accounts.people p ON p.id = t.person_id "
            "WHERE p.disabled_at IS NULL AND p.contact_id = ANY(%s::text[])", (ids,))
        return [{"contact": r[0], "platform": r[1], "token": r[2], "env": r[3],
                 "call": bool(r[4]), "video": bool(r[5])} for r in rows]

    def drop_account_push_token(self, platform, token):
        """A26：推播服務說 token 失效 → 刪掉（內部用）。"""
        if not self.available or not token:
            return
        try:
            self._tx(lambda conn, cur: cur.execute(
                "DELETE FROM dylan_accounts.push_tokens WHERE platform = %s AND token = %s",
                (platform, token)))
        except AccountError:
            pass

    def login_begin(self, source, install=None):
        """發出登入 challenge（Passkey ceremony 第一步）。

        challenge 是 32 隨機位元組（base64url 文字）、單次使用、有效 CHALLENGE_TTL_SEC 秒；
        用戶端拿它請 authenticator 簽章，再呼叫 login_verify。每來源速率限制（骨架版
        in-process）。服務未接線（沒有 DSN／缺 crypto 依賴）或停發中 → 503，
        不發無法完成的 challenge。
        """
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        if not HAVE_CRYPTO:
            raise AccountError(503, "帳號服務缺少 Passkey 驗證依賴")
        source = str(source or "")[:64] or "unknown"
        if not self._login_begin_rate.allow(source):
            raise AccountError(429, "登入嘗試太多次，請稍後再試")
        if not self._install_ok("login_begin", install, LOGIN_MAX_PER_WINDOW, LOGIN_WINDOW_SEC):
            raise AccountError(429, "登入嘗試太多次，請稍後再試")
        if not self.settings()[0]:               # 停發中：登入也停（驗證要發裝置憑證，trigger 是後備閘門）
            raise AccountError(503, "帳號服務暫時停發中")
        rp_id, _ = _rp_settings()
        return {"challenge": self._challenges.issue(rp_id), "rp_id": rp_id,
                "expires_in": CHALLENGE_TTL_SEC}

    def login_verify(self, assertion, source, install=None, device=None):
        """Passkey 登入驗證（ceremony 第二步）：驗章證明所有權，並發這台裝置的憑證。

        assertion：{credential_id, authenticator_data, client_data_json, signature}（皆 base64url）。
        驗證順序（除了格式錯誤，所有失敗都是同一個 401「Passkey 驗證失敗」——
        不洩漏細節、不洩漏 credential 是否存在）：
        1. clientDataJSON 是合法 JSON：type='webauthn.get'、challenge 是本服務發的、
           origin 在准許清單；challenge 消耗（單次使用——之後即使驗章失敗，
           用戶端也要重跑 login_begin）；
        2. authenticatorData：rpIdHash = sha256(rp_id)、userPresent flag 有設；
        3. credential 存在且未撤銷、人不停用（公鑰以 COSE 存在 passkeys 表）；
        4. ES256 驗章：簽章資料 = authenticatorData || sha256(clientDataJSON)，
           簽章是標準 WebAuthn DER（也收 raw r‖s 64 bytes），公鑰從 COSE 解析
           （kty=2、crv=P-256）且要在曲線上；
        5. sign_count 克隆偵測：0＝該 authenticator 不回報計數（不 penalize）；
           其餘出示值未遞增（<= 且 stored > 0）→ 拒絕；成功時同一交易更新。
        同一交易：sign_count 更新＋這台裝置憑證＋audit('login')。回傳與 redeem 同格式：
        {contact, device_id, device_secret}。
        """
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        if not HAVE_CRYPTO:
            raise AccountError(503, "帳號服務缺少 Passkey 驗證依賴")
        source = str(source or "")[:64] or "unknown"
        if not self._login_verify_rate.allow(source):
            raise AccountError(429, "登入嘗試太多次，請稍後再試")
        if not self._install_ok("login_verify", install, LOGIN_MAX_PER_WINDOW, LOGIN_WINDOW_SEC):
            raise AccountError(429, "登入嘗試太多次，請稍後再試")
        if not self.settings()[0]:
            raise AccountError(503, "帳號服務暫時停發中")
        cred, auth_data, client_json, sig = _parse_assertion(assertion)
        rp_id, origins = _rp_settings()

        # 1) clientDataJSON 語意＋challenge 單次消耗
        try:
            cdata = json.loads(client_json.decode("utf-8"))
        except (ValueError, UnicodeDecodeError):
            raise AccountError(400, "登入 assertion 格式不對")
        if (not isinstance(cdata, dict) or cdata.get("type") != "webauthn.get"
                or not isinstance(cdata.get("challenge"), str)
                or cdata.get("origin") not in origins):
            raise AccountError(401, "Passkey 驗證失敗")
        if self._challenges.consume(cdata["challenge"]) is None:
            raise AccountError(401, "Passkey 驗證失敗")

        # 2) authenticatorData：rpIdHash＋userPresent（flag 0x01）＋UV 政策（REQUIRE_UV）
        if auth_data[:32] != hashlib.sha256(rp_id.encode("utf-8")).digest() or not auth_data[32] & 0x01:
            raise AccountError(401, "Passkey 驗證失敗")
        if REQUIRE_UV and not auth_data[32] & 0x04:
            raise AccountError(401, "Passkey 驗證失敗")
        sign_count = int.from_bytes(auth_data[33:37], "big")

        # 3) credential 與人狀態（唯讀；不存在／撤銷／停用都回同一 401）
        rows = self._read("SELECT k.person_id, p.contact_id, k.public_key, k.sign_count "
                          "FROM dylan_accounts.passkeys k JOIN dylan_accounts.people p ON p.id = k.person_id "
                          "WHERE k.credential_id = %s AND k.revoked_at IS NULL AND p.disabled_at IS NULL",
                          (cred,))
        if not rows:
            raise AccountError(401, "Passkey 驗證失敗")
        person, contact, pub_cose, stored_count = rows[0]

        # 4) ES256 驗章（COSE 公鑰 → 在曲線上 → verify）。簽章收標準 DER 或 raw r‖s。
        try:
            x, y = _cose_ec2_p256(pub_cose)
            pub = _ec_public_key(x, y)
        except ValueError:
            raise AccountError(401, "Passkey 驗證失敗")
        try:
            r, s = _es256_rs(sig)
        except ValueError:
            raise AccountError(400, "登入 assertion 格式不對")     # 簽章非 DER 也非 64 bytes raw
        try:
            pub.verify(encode_dss_signature(r, s),
                       auth_data + hashlib.sha256(client_json).digest(),
                       ec.ECDSA(hashes.SHA256()))
        except InvalidSignature:
            raise AccountError(401, "Passkey 驗證失敗")

        # 5) sign_count 克隆偵測（stored=0 或出示 0＝不計數，收並保持；其餘必須遞增）
        if stored_count > 0 and sign_count > 0 and sign_count <= stored_count:
            raise AccountError(401, "Passkey 驗證失敗")
        new_count = sign_count if stored_count == 0 or sign_count > stored_count else stored_count

        def tx(conn, cur):
            if cur.execute("UPDATE dylan_accounts.passkeys SET sign_count = %s WHERE credential_id = %s",
                           (new_count, cred)).rowcount == 0:
                raise AccountError(401, "Passkey 驗證失敗")          # 驗證期間被撤銷
            cur.execute("SELECT device_limit FROM dylan_accounts.settings WHERE version = 1")
            limit_row = cur.fetchone()
            if limit_row is not None:
                cur.execute("SELECT count(*) FROM dylan_accounts.devices "
                            "WHERE person_id = %s AND revoked_at IS NULL", (person,))
                if cur.fetchone()[0] >= int(limit_row[0]):
                    raise AccountError(409, "已達到裝置數上限")
            secret_text = base64.urlsafe_b64encode(secrets.token_bytes(32)).decode("ascii")
            plat, dname = _device_info(device)
            cur.execute("INSERT INTO dylan_accounts.devices (person_id, credential_digest, platform, name) "
                        "VALUES (%s, %s, %s, %s) RETURNING id", (person, digest32(secret_text), plat, dname))
            dev_id = cur.fetchone()[0]
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'login')", (person,))
            return {"contact": contact, "device_id": str(dev_id), "device_secret": secret_text}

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

    def contact_for_token(self, token):
        """裝置憑證 → 聊天聯絡人 ID（talk.py 的 account_lookup 用：X-Account-Token 認聊天身分）。"""
        me = self.person_for_token(token)
        return me[2] if me else None

    def contact_enabled(self, contact_id):
        """聊天身分是否有效：有人員記錄就看 disabled_at（停用→False）；舊聯絡人沒有帳號照舊有效。"""
        rows = self._read("SELECT disabled_at FROM dylan_accounts.people WHERE contact_id = %s",
                          (str(contact_id),))
        return rows[0][0] is None if rows else True

    def legacy_active(self, contact_id):
        """舊聊天憑證（X-Contact-Token）是否可用：管理端「撤銷全部裝置」設 legacy_revoked_at → 永久 False。"""
        rows = self._read("SELECT legacy_revoked_at FROM dylan_accounts.people WHERE contact_id = %s",
                          (str(contact_id),))
        return rows[0][0] is None if rows else True

    def touch_device(self, token):
        """記這台裝置最後使用時間（帳號 API 呼叫時；聊天每請求不寫，避免放大）。失敗不影響主流程。"""
        token = str(token or "")
        if not token or len(token) > MAX_TOKEN_LEN:
            return
        try:
            self._tx(lambda conn, cur: cur.execute(
                "UPDATE dylan_accounts.devices SET last_used_at = clock_timestamp() "
                "WHERE credential_digest = %s AND revoked_at IS NULL", (digest32(token),)))
        except AccountError:
            pass

    def friends(self, token):
        """這個帳號的好友清單（App「帳號與裝置」→好友；聊天 authorization 用）。

        裝置憑證認人（無效／撤銷／停用 → 401）；只回 'peers' 且雙向都有紀錄、對方的帳號未停用。
        回 {"contact": 我的聯絡人ID, "friends": [好友聯絡人ID…]}。
        """
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        rows = self._read(
            "SELECT r.peer_id, COALESCE(tp.profile -> 'profile' ->> 'name', "
            "tp.profile ->> 'name', '') "
            "FROM talk_contact_relationships r "
            "JOIN dylan_accounts.people p ON p.contact_id = r.peer_id AND p.disabled_at IS NULL "
            "JOIN talk_contact_relationships reverse ON reverse.contact_id = r.peer_id "
            "AND reverse.peer_id = r.contact_id AND reverse.kind = 'peers' "
            "LEFT JOIN talk_contact_profiles tp ON tp.id = r.peer_id "
            "WHERE r.contact_id = %s AND r.kind = 'peers' "
            "AND NOT EXISTS (SELECT 1 FROM dylan_accounts.blocks b "
            "JOIN dylan_accounts.people mp ON mp.id = b.blocker_id "
            "JOIN dylan_accounts.people bp ON bp.id = b.blocked_id "
            "WHERE (mp.contact_id = %s AND bp.contact_id = r.peer_id) "
            "   OR (bp.contact_id = %s AND mp.contact_id = r.peer_id)) "
            "ORDER BY r.position", (me[2], me[2], me[2]))
        friends = [row[0] for row in rows]
        profiles = {row[0]: {"name": row[1] or ""} for row in rows}
        return {"contact": me[2], "friends": friends, "profiles": profiles}

    # ---------- A31：解除好友／封鎖 ----------
    def remove_friend(self, token, body):
        """A31：解除好友（雙向 peers 刪除；不通知對方；共同群組不動）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if not isinstance(body, dict):
            raise AccountError(400, "格式不對")
        peer = body.get("peer")
        if not isinstance(peer, str) or not peer or peer == me[2] or len(peer) > 128:
            raise AccountError(400, "格式不對")

        def tx(conn, cur):
            cur.execute("DELETE FROM talk_contact_relationships WHERE kind = 'peers' AND "
                        "((contact_id = %s AND peer_id = %s) OR (contact_id = %s AND peer_id = %s))",
                        (me[2], peer, peer, me[2]))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'friend_removed')",
                        (me[1],))
            return {"ok": True}

        return self._tx(tx)

    def list_blocks(self, token):
        """A31：我的封鎖名單 {blocks:[{contact,name,at}]}。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        rows = self._read(
            "SELECT bp.contact_id, COALESCE(tp.profile -> 'profile' ->> 'name', tp.profile ->> 'name', ''), "
            "b.created_at FROM dylan_accounts.blocks b "
            "JOIN dylan_accounts.people bp ON bp.id = b.blocked_id "
            "LEFT JOIN talk_contact_profiles tp ON tp.id = bp.contact_id "
            "WHERE b.blocker_id = %s ORDER BY b.created_at DESC", (me[1],))
        return {"blocks": [{"contact": r[0], "name": r[1] or "",
                            "at": int(r[2].timestamp() * 1000)} for r in rows]}

    def block_user(self, token, body):
        """A31：封鎖 {peer}（不通知對方；共同群組訊息照常）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if not isinstance(body, dict):
            raise AccountError(400, "格式不對")
        peer = body.get("peer")
        if not isinstance(peer, str) or not peer or peer == me[2] or len(peer) > 128:
            raise AccountError(400, "格式不對")

        def tx(conn, cur):
            cur.execute("SELECT id, disabled_at FROM dylan_accounts.people WHERE contact_id = %s", (peer,))
            row = cur.fetchone()
            if row is None or row[1] is not None:
                raise AccountError(404, "找不到這個人")
            cur.execute("INSERT INTO dylan_accounts.blocks (blocker_id, blocked_id) VALUES (%s, %s) "
                        "ON CONFLICT (blocker_id, blocked_id) DO NOTHING", (me[1], row[0]))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'blocked')",
                        (me[1],))
            return {"ok": True}

        return self._tx(tx)

    def unblock_user(self, token, contact):
        """A31：解除封鎖（不自動加回好友）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        peer = str(contact or "")[:128]
        if not peer:
            raise AccountError(400, "格式不對")

        def tx(conn, cur):
            cur.execute("DELETE FROM dylan_accounts.blocks b USING dylan_accounts.people bp "
                        "WHERE b.blocked_id = bp.id AND b.blocker_id = %s AND bp.contact_id = %s",
                        (me[1], peer))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'unblocked')",
                        (me[1],))
            return {"ok": True}

        return self._tx(tx)

    def blocked_between(self, a_contact, b_contact):
        """A31：任一方封鎖对方 → True（server 用來擋 DM／邀請／QR，不回「你被封鎖」）。"""
        if not self.available or not a_contact or not b_contact:
            return False
        rows = self._read(
            "SELECT 1 FROM dylan_accounts.blocks b "
            "JOIN dylan_accounts.people ap ON ap.id = b.blocker_id "
            "JOIN dylan_accounts.people bp ON bp.id = b.blocked_id "
            "WHERE (ap.contact_id = %s AND bp.contact_id = %s) "
            "   OR (bp.contact_id = %s AND ap.contact_id = %s) LIMIT 1",
            (str(a_contact), str(b_contact), str(a_contact), str(b_contact)))
        return bool(rows)

    # ---------- A30：通話紀錄（跨裝置保存） ----------
    CALL_LOG_FIELDS = ("id", "call_id", "member_contact", "peer", "gid", "from", "name", "kind",
                       "ptt", "dir", "at", "dur_sec", "ring_sec", "participants", "translated",
                       "returned", "reminded")

    def sync_call_log(self, rows):
        """A30：把通話狀態機算出的每位成員紀錄寫入 call_log（idempotent；保留 returned／reminded）。"""
        if not self.available or not rows:
            return 0
        clean = []
        for r in rows:
            if not isinstance(r, dict) or not r.get("call_id") or not r.get("member_contact"):
                continue
            if r.get("kind") not in ("voice", "video") or r.get("dir") not in (
                    "missed", "in", "out", "out_missed", "declined"):
                continue
            clean.append(r)
        if not clean:
            return 0

        def tx(conn, cur):
            for r in clean:
                cur.execute(
                    "INSERT INTO dylan_accounts.call_log "
                    "(call_id, member_contact, peer_contact, gid, initiator, name, kind, ptt, dir, at, "
                    " dur_sec, ring_sec, participants, translated) "
                    "VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s) "
                    "ON CONFLICT (call_id, member_contact) DO UPDATE SET "
                    "peer_contact = EXCLUDED.peer_contact, gid = EXCLUDED.gid, initiator = EXCLUDED.initiator, "
                    "name = EXCLUDED.name, kind = EXCLUDED.kind, ptt = EXCLUDED.ptt, dir = EXCLUDED.dir, "
                    "at = EXCLUDED.at, dur_sec = EXCLUDED.dur_sec, ring_sec = EXCLUDED.ring_sec, "
                    "participants = EXCLUDED.participants, translated = EXCLUDED.translated",
                    (r["call_id"], r["member_contact"], r.get("peer"), r.get("gid"), r.get("from"),
                     str(r.get("name") or "")[:120], r["kind"], bool(r.get("ptt")), r["dir"],
                     int(r.get("at") or 0), int(r.get("dur_sec") or 0), int(r.get("ring_sec") or 0),
                     int(r.get("participants") or 0), bool(r.get("translated"))))
            return len(clean)

        return self._tx(tx)

    @staticmethod
    def _call_log_entry(row):
        return {"id": str(row[0]), "call_id": row[1], "member_contact": row[2], "peer": row[3],
                "gid": row[4], "from": row[5], "name": row[6] or "", "kind": row[7],
                "ptt": bool(row[8]), "dir": row[9], "at": int(row[10]),
                "dur_sec": int(row[11] or 0), "ring_sec": int(row[12] or 0),
                "participants": int(row[13] or 0), "translated": bool(row[14]),
                "returned": bool(row[15]), "reminded": bool(row[16])}

    def get_call_log(self, token, query):
        """A30：GET /v1/accounts/call-log（新到舊；只回自己的列；群組不洩漏別人的 missed）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        flt = str((query or {}).get("filter") or "all")
        if flt not in ("all", "missed", "in", "out"):
            raise AccountError(400, "格式不對")
        q = str((query or {}).get("q") or "").strip()[:100]
        before_raw = (query or {}).get("before")
        before = None
        if before_raw not in (None, ""):
            try:
                before = int(before_raw)
            except (TypeError, ValueError):
                raise AccountError(400, "格式不對")
        try:
            limit = int((query or {}).get("limit") or 50)
        except (TypeError, ValueError):
            raise AccountError(400, "格式不對")
        limit = max(1, min(limit, 200))
        where = ["member_contact = %s"]
        params = [me[2]]
        if flt == "missed":
            where.append("dir IN ('missed', 'out_missed')")
        elif flt == "in":
            where.append("dir IN ('in', 'declined')")
        elif flt == "out":
            where.append("dir = 'out'")
        if q:
            where.append("name ILIKE %s")
            params.append("%" + q.replace("%", "\\%").replace("_", "\\_") + "%")
        if before is not None:
            where.append("at < %s")
            params.append(before)
        sql = ("SELECT id, call_id, member_contact, peer_contact, gid, initiator, name, kind, ptt, "
               "dir, at, dur_sec, ring_sec, participants, translated, returned, reminded "
               "FROM dylan_accounts.call_log WHERE " + " AND ".join(where) +
               " ORDER BY at DESC, id DESC LIMIT %s")
        rows = self._read(sql, tuple(params + [limit]))
        un = self._read(
            "SELECT count(*) FROM dylan_accounts.call_log WHERE member_contact = %s "
            "AND dir = 'missed' AND returned = false", (me[2],))
        return {"entries": [self._call_log_entry(r) for r in rows],
                "missed_unreturned": int(un[0][0] if un else 0)}

    def call_log_for_dialog(self, token, peer=None, gid=None, limit=100):
        """A30：timeline 用：某好友或某群組的全部通話紀錄（只回自己的列）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if peer:
            rows = self._read(
                "SELECT id, call_id, member_contact, peer_contact, gid, initiator, name, kind, ptt, "
                "dir, at, dur_sec, ring_sec, participants, translated, returned, reminded "
                "FROM dylan_accounts.call_log WHERE member_contact = %s AND peer_contact = %s "
                "ORDER BY at ASC LIMIT %s", (me[2], str(peer), int(limit)))
        elif gid:
            rows = self._read(
                "SELECT id, call_id, member_contact, peer_contact, gid, initiator, name, kind, ptt, "
                "dir, at, dur_sec, ring_sec, participants, translated, returned, reminded "
                "FROM dylan_accounts.call_log WHERE member_contact = %s AND gid = %s "
                "ORDER BY at ASC LIMIT %s", (me[2], str(gid), int(limit)))
        else:
            rows = []
        return [self._call_log_entry(r) for r in rows]

    def mark_call_returned(self, token, log_id, returned=True):
        """A30：標記單筆通話已回撥（只改自己的列）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        try:
            uid = uuid.UUID(str(log_id or ""))
        except (ValueError, AttributeError):
            raise AccountError(404, "找不到這筆通話紀錄")

        def tx(conn, cur):
            cur.execute("UPDATE dylan_accounts.call_log SET returned = %s "
                        "WHERE id = %s AND member_contact = %s", (bool(returned), str(uid), me[2]))
            if cur.rowcount == 0:
                raise AccountError(404, "找不到這筆通話紀錄")
            return {"ok": True}

        return self._tx(tx)

    def mark_call_reminded(self, token, log_id):
        """A30：標記未接提醒已顯示（跨裝置只提醒一次）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        try:
            uid = uuid.UUID(str(log_id or ""))
        except (ValueError, AttributeError):
            raise AccountError(404, "找不到這筆通話紀錄")

        def tx(conn, cur):
            cur.execute("UPDATE dylan_accounts.call_log SET reminded = true "
                        "WHERE id = %s AND member_contact = %s", (str(uid), me[2]))
            if cur.rowcount == 0:
                raise AccountError(404, "找不到這筆通話紀錄")
            return {"ok": True}

        return self._tx(tx)

    def mark_missed_returned(self, token, peer=None, gid=None):
        """A30：撥出時，同 peer／gid 的未接且未回撥 → 自動 returned=true。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if not peer and not gid:
            return {"updated": 0}

        def tx(conn, cur):
            if peer:
                # 一對一：自己撥回去 → 自己的 out_missed 與對方的 missed 都算已回撥
                cur.execute("UPDATE dylan_accounts.call_log SET returned = true "
                            "WHERE dir IN ('missed', 'out_missed') AND returned = false AND "
                            "((member_contact = %s AND peer_contact = %s) OR "
                            " (member_contact = %s AND peer_contact = %s))",
                            (me[2], str(peer), str(peer), me[2]))
            else:
                cur.execute("UPDATE dylan_accounts.call_log SET returned = true "
                            "WHERE member_contact = %s AND gid = %s "
                            "AND dir IN ('missed', 'out_missed') AND returned = false", (me[2], str(gid)))
            return {"updated": cur.rowcount}

        return self._tx(tx)

    def logout(self, token):
        """登出本機：撤銷呼叫端這台裝置的憑證（X-Account-Token）。

        App 的「登出」若只清本機，舊裝置紀錄會留在伺服器（下次登入又發新的 → 清單變成兩台）。
        登出前呼叫這支即可把這台撤銷；同一交易寫 audit('logout')。憑證無效 → 401。
        """
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")

        def tx(conn, cur):
            cur.execute("UPDATE dylan_accounts.devices SET revoked_at = clock_timestamp() "
                        "WHERE id = %s AND revoked_at IS NULL", (me[0],))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'logout')",
                        (me[1],))
            return {"ok": True}

        return self._tx(tx)

    # ---------- A12：帳號制貼圖包（同帳號同步；預設私有；可發布給好友） ----------
    @staticmethod
    def _sticker_pack_id(value):
        try:
            return uuid.UUID(str(value or ""))
        except (ValueError, AttributeError):
            raise AccountError(404, "找不到這個貼圖包")

    @staticmethod
    def _decode_sticker_png(raw):
        """base64（可帶換行）→ PNG bytes；驗簽章／IHDR 512×512／≤2MB。"""
        if not isinstance(raw, str) or not raw.strip():
            raise AccountError(400, "貼圖 PNG 格式不對")
        text = "".join(raw.split())
        if len(text) > 3_000_000:
            raise AccountError(413, "貼圖太大了")
        data = None
        for decoder in (base64.b64decode, base64.urlsafe_b64decode):
            try:
                candidate = decoder(text, validate=True) if decoder is base64.b64decode else \
                    base64.b64decode(text.replace("-", "+").replace("_", "/"), validate=True)
                data = candidate
                break
            except Exception:
                continue
        if data is None:
            raise AccountError(400, "貼圖 PNG 格式不對")
        if not data or len(data) > STICKER_PNG_MAX_BYTES:
            raise AccountError(413, "貼圖太大了")
        if len(data) < 33 or data[:8] != PNG_SIG or data[12:16] != b"IHDR":
            raise AccountError(400, "貼圖 PNG 格式不對")
        width = int.from_bytes(data[16:20], "big")
        height = int.from_bytes(data[20:24], "big")
        if (width, height) != (512, 512):
            raise AccountError(400, "貼圖要是 512×512 PNG")
        return data

    @staticmethod
    def _sticker_pack_view(row, files):
        pid, title, shared, updated = row
        stickers = [{"id": r[0], "label": r[1]} for r in files]
        return {"id": str(pid), "title": title, "count": len(stickers), "shared": bool(shared),
                "updated_at": updated.isoformat(), "stickers": stickers}

    def _sticker_visible(self, cur, me, pack):
        """pack = (owner_person_id, owner_contact, shared)；自己或（shared 且雙向好友）可讀。"""
        owner_person, owner_contact, shared = pack
        if owner_person == me[1]:
            return True
        if not shared:
            return False
        cur.execute("SELECT 1 FROM talk_contact_relationships a "
                    "JOIN talk_contact_relationships b ON b.contact_id = a.peer_id "
                    "AND b.peer_id = a.contact_id AND b.kind = 'peers' "
                    "WHERE a.contact_id = %s AND a.peer_id = %s AND a.kind = 'peers'",
                    (me[2], owner_contact))
        return cur.fetchone() is not None

    def create_sticker_pack(self, token, body):
        """建立貼圖包（A12）：{title≤40, stickers:[{id,label,png_base64}]} → {pack_id, count}。

        1..32 張、id 格式 [A-Za-z0-9_-]{1,40} 且不重複、PNG 512×512 ≤2MB／張、整包 ≤40MB；
        預設私有（shared=false）。每人未刪除包上限 50。
        """
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if not isinstance(body, dict):
            raise AccountError(400, "格式不對")
        title = str(body.get("title") or "").strip()
        if not title:
            raise AccountError(400, "貼圖包名稱不能空白")
        if len(title) > 40:
            raise AccountError(400, "貼圖包名稱太長")
        items = body.get("stickers")
        if not isinstance(items, list) or not (1 <= len(items) <= STICKER_PACK_MAX_ITEMS):
            raise AccountError(400, f"貼圖包要 1～{STICKER_PACK_MAX_ITEMS} 張")
        parsed, seen, total = [], set(), 0
        for item in items:
            if not isinstance(item, dict):
                raise AccountError(400, "貼圖格式不對")
            sid = str(item.get("id") or "").strip()
            if not STICKER_ID_RE.fullmatch(sid):
                raise AccountError(400, "貼圖 ID 格式不對")
            if sid in seen:
                raise AccountError(400, "貼圖 ID 重複")
            label = str(item.get("label") or "").strip()
            if len(label) > 40:
                raise AccountError(400, "貼圖標籤太長")
            png = self._decode_sticker_png(item.get("png_base64"))
            total += len(png)
            if total > STICKER_PACK_MAX_BYTES:
                raise AccountError(413, "貼圖包太大了")
            seen.add(sid)
            parsed.append((sid, label, png))

        def tx(conn, cur):
            cur.execute("SELECT count(*) FROM dylan_accounts.sticker_packs "
                        "WHERE owner_person_id = %s AND deleted_at IS NULL", (me[1],))
            if cur.fetchone()[0] >= STICKER_MAX_PACKS_PER_PERSON:
                raise AccountError(429, "貼圖包太多了")
            cur.execute("INSERT INTO dylan_accounts.sticker_packs (owner_person_id, title) "
                        "VALUES (%s, %s) RETURNING id", (me[1], title))
            pack_id = cur.fetchone()[0]
            for pos, (sid, label, png) in enumerate(parsed, 1):
                cur.execute("INSERT INTO dylan_accounts.sticker_files "
                            "(pack_id, sticker_id, position, label, png) VALUES (%s, %s, %s, %s, %s)",
                            (pack_id, sid, pos, label, png))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) "
                        "VALUES (%s, 'sticker_pack_created')", (me[1],))
            return {"pack_id": str(pack_id), "count": len(parsed)}

        return self._tx(tx)

    def list_sticker_packs(self, token):
        """我的貼圖包清單（A12；只列自己的未刪除包，含 stickers:[{id,label}]）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        packs = self._read("SELECT id, title, shared, updated_at FROM dylan_accounts.sticker_packs "
                           "WHERE owner_person_id = %s AND deleted_at IS NULL "
                           "ORDER BY updated_at DESC", (me[1],))
        files = self._read("SELECT f.pack_id, f.sticker_id, f.label FROM dylan_accounts.sticker_files f "
                           "JOIN dylan_accounts.sticker_packs p ON p.id = f.pack_id "
                           "WHERE p.owner_person_id = %s AND p.deleted_at IS NULL "
                           "ORDER BY f.pack_id, f.position", (me[1],))
        by_pack = {}
        for pid, sid, label in files:
            by_pack.setdefault(pid, []).append((sid, label))
        return {"packs": [self._sticker_pack_view(row, by_pack.get(row[0], [])) for row in packs]}

    def _read_sticker_pack(self, cur, pack_id):
        cur.execute("SELECT p.id, p.title, p.shared, p.updated_at, p.owner_person_id, o.contact_id, "
                    "p.deleted_at FROM dylan_accounts.sticker_packs p "
                    "JOIN dylan_accounts.people o ON o.id = p.owner_person_id WHERE p.id = %s",
                    (pack_id,))
        row = cur.fetchone()
        if row is None or row[6] is not None:
            raise AccountError(404, "找不到這個貼圖包")
        return row

    def get_sticker_pack(self, token, pack_id):
        """貼圖包詳情（A12）：自己或已發布（shared=true）的好友可讀；否則 404。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        pid = self._sticker_pack_id(pack_id)
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                row = self._read_sticker_pack(cur, pid)
                if not self._sticker_visible(cur, me, (row[4], row[5], row[2])):
                    raise AccountError(404, "找不到這個貼圖包")
                cur.execute("SELECT sticker_id, label FROM dylan_accounts.sticker_files "
                            "WHERE pack_id = %s ORDER BY position", (pid,))
                files = cur.fetchall()
        finally:
            conn.close()
        return self._sticker_pack_view((row[0], row[1], row[2], row[3]), files)

    def get_sticker_file(self, token, pack_id, sticker_id):
        """取貼圖 PNG bytes（A12）；權限同 get_sticker_pack；找不到 → 404。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        pid = self._sticker_pack_id(pack_id)
        sid = str(sticker_id or "")
        if not STICKER_ID_RE.fullmatch(sid):
            raise AccountError(404, "找不到這個貼圖")
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                row = self._read_sticker_pack(cur, pid)
                if not self._sticker_visible(cur, me, (row[4], row[5], row[2])):
                    raise AccountError(404, "找不到這個貼圖")
                cur.execute("SELECT png FROM dylan_accounts.sticker_files "
                            "WHERE pack_id = %s AND sticker_id = %s", (pid, sid))
                frow = cur.fetchone()
        finally:
            conn.close()
        if frow is None:
            raise AccountError(404, "找不到這個貼圖")
        return bytes(frow[0])

    def delete_sticker_pack(self, token, pack_id):
        """刪除自己的貼圖包（A12；軟刪除，聊天舊訊息仍可顯示已刪除）。非自己 → 403。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        pid = self._sticker_pack_id(pack_id)

        def tx(conn, cur):
            cur.execute("SELECT owner_person_id, deleted_at FROM dylan_accounts.sticker_packs "
                        "WHERE id = %s FOR UPDATE", (pid,))
            row = cur.fetchone()
            if row is None or row[1] is not None:
                raise AccountError(404, "找不到這個貼圖包")
            if row[0] != me[1]:
                raise AccountError(403, "只有建立者可以刪除貼圖包")
            cur.execute("UPDATE dylan_accounts.sticker_packs SET deleted_at = clock_timestamp(), "
                        "updated_at = clock_timestamp() WHERE id = %s", (pid,))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) "
                        "VALUES (%s, 'sticker_pack_deleted')", (me[1],))
            return {"ok": True}

        return self._tx(tx)

    def share_sticker_pack(self, token, pack_id, shared):
        """發布／收回貼圖包給好友（A12）：body {shared: bool}；只有建立者 → 否則 403。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if not isinstance(shared, bool):
            raise AccountError(400, "格式不對")
        pid = self._sticker_pack_id(pack_id)

        def tx(conn, cur):
            cur.execute("SELECT owner_person_id, deleted_at FROM dylan_accounts.sticker_packs "
                        "WHERE id = %s FOR UPDATE", (pid,))
            row = cur.fetchone()
            if row is None or row[1] is not None:
                raise AccountError(404, "找不到這個貼圖包")
            if row[0] != me[1]:
                raise AccountError(403, "只有建立者可以發布貼圖包")
            cur.execute("UPDATE dylan_accounts.sticker_packs SET shared = %s, "
                        "updated_at = clock_timestamp() WHERE id = %s", (shared, pid))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, %s)",
                        (me[1], "sticker_pack_shared" if shared else "sticker_pack_unshared"))
            return {"ok": True, "shared": shared}

        return self._tx(tx)

    def sticker_send_check(self, token, pack_id, sticker_id):
        """送訊息貼圖前檢查（A12）：我能讀這個包（自己或已發布好友）且該 sticker 存在 → (pack_id, sticker_id)。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        pid = self._sticker_pack_id(pack_id)
        sid = str(sticker_id or "")
        if not STICKER_ID_RE.fullmatch(sid):
            raise AccountError(404, "找不到這個貼圖")
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                row = self._read_sticker_pack(cur, pid)
                if not self._sticker_visible(cur, me, (row[4], row[5], row[2])):
                    raise AccountError(404, "找不到這個貼圖")
                cur.execute("SELECT 1 FROM dylan_accounts.sticker_files WHERE pack_id = %s "
                            "AND sticker_id = %s", (pid, sid))
                if cur.fetchone() is None:
                    raise AccountError(404, "找不到這個貼圖")
        finally:
            conn.close()
        return str(pid), sid

    # ---------- A14：帳號一對一 DM 照片／影片媒體 ----------
    @staticmethod
    def _decode_b64_limited(raw, max_bytes, too_big="檔案太大了", bad="檔案格式不對"):
        if not isinstance(raw, str) or not raw.strip():
            raise AccountError(400, bad)
        text = "".join(raw.split())
        if len(text) > (max_bytes * 4) // 3 + 1024:
            raise AccountError(413, too_big)
        data = None
        for candidate in (text, text.replace("-", "+").replace("_", "/")):
            try:
                data = base64.b64decode(candidate, validate=True)
                break
            except Exception:
                continue
        if not data:
            raise AccountError(400, bad)
        if len(data) > max_bytes:
            raise AccountError(413, too_big)
        return data

    def _media_paths(self, owner_person_id, media_id):
        base = os.path.join(self.media_dir, str(owner_person_id), str(media_id))
        return base, base + ".thumb"

    def _write_media_file(self, path, data):
        try:
            os.makedirs(os.path.dirname(path), mode=0o700, exist_ok=True)
            tmp = path + ".tmp"
            with open(tmp, "wb") as f:
                f.write(data)
            os.chmod(tmp, 0o600)
            os.replace(tmp, path)
        except OSError as exc:
            raise AccountError(503, "媒體儲存空間無法使用",
                               log=f"媒體寫入失敗 errno={exc.errno}") from None

    def create_dm_media(self, token, body, group_gid=None):
        """上傳 DM 照片／影片（A14）：JSON {kind, mime, name, bytes_base64, thumb_base64?, dur?, width?, height?}。

        檔案放 <media_dir>/<owner>/<media_id>[.thumb]（正式 /mnt/hdd/dylan-s1/media；service user 0700），
        DB 只存中繼資料與用量（bytes／thumb_bytes）。照片 JPEG/PNG/WebP ≤10MB（驗 magic）；
        影片 MP4 ≤50MB（驗 ftyp）；縮圖 JPEG ≤512KB（影片必要、照片可省）。
        每位帳號總用量上限 500MB（超過 413）；回 {media_id, kind, bytes, width?, height?, dur?}。
        """
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if not isinstance(body, dict):
            raise AccountError(400, "格式不對")
        kind = str(body.get("kind") or "").strip()
        if kind not in ("photo", "video", "voice"):
            raise AccountError(400, "媒體類型不對")
        mime = str(body.get("mime") or "").strip().lower()
        if kind == "photo":
            if mime not in DM_PHOTO_MIMES:
                raise AccountError(400, "照片格式不對（只收 JPEG／PNG／WebP）")
            data = self._decode_b64_limited(body.get("bytes_base64"), DM_MEDIA_PHOTO_MAX,
                                            "照片太大了（上限 10MB）", "照片格式不對")
            magic_ok = ((mime == "image/jpeg" and data[:3] == b"\xff\xd8\xff")
                        or (mime == "image/png" and data[:8] == PNG_SIG)
                        or (mime == "image/webp" and len(data) >= 12
                            and data[:4] == b"RIFF" and data[8:12] == b"WEBP"))
            if not magic_ok:
                raise AccountError(400, "照片格式不對")
        elif kind == "video":
            if mime != "video/mp4":
                raise AccountError(400, "影片格式不對（只收 MP4）")
            data = self._decode_b64_limited(body.get("bytes_base64"), DM_MEDIA_VIDEO_MAX,
                                            "影片太大了（上限 50MB）", "影片格式不對")
            if len(data) < 12 or data[4:8] != b"ftyp":
                raise AccountError(400, "影片格式不對")
        else:  # A32 voice（登山語音廣播；≤10MB）
            if mime not in ("audio/mp4", "audio/m4a", "audio/x-m4a", "audio/aac", "audio/mpeg",
                            "audio/ogg", "audio/webm"):
                raise AccountError(400, "語音格式不對")
            data = self._decode_b64_limited(body.get("bytes_base64"), DM_MEDIA_PHOTO_MAX,
                                            "語音太大了（上限 10MB）", "語音格式不對")
            magic_ok = (data[4:8] == b"ftyp" or data[:4] == b"OggS" or data[:3] == b"ID3"
                        or data[:2] in (b"\xff\xfb", b"\xff\xf3", b"\xff\xf2")
                        or data[:4] == b"\x1a\x45\xdf\xa3")
            if not magic_ok:
                raise AccountError(400, "語音格式不對")
        thumb = None
        raw_thumb = body.get("thumb_base64")
        if raw_thumb not in (None, ""):
            thumb = self._decode_b64_limited(raw_thumb, DM_MEDIA_THUMB_MAX,
                                             "縮圖太大了（上限 512KB）", "縮圖格式不對")
            if thumb[:3] != b"\xff\xd8\xff":
                raise AccountError(400, "縮圖要是 JPEG")
        elif kind == "video":
            raise AccountError(400, "影片要附縮圖")
        dur = body.get("dur")
        if dur is not None:
            if isinstance(dur, bool) or not isinstance(dur, (int, float)) or dur < 0 or dur > 3600:
                raise AccountError(400, "影片長度不對")
            dur = float(dur)
        width = body.get("width")
        height = body.get("height")
        width = int(width) if isinstance(width, int) and not isinstance(width, bool) and 0 < width <= 20000 else None
        height = int(height) if isinstance(height, int) and not isinstance(height, bool) and 0 < height <= 20000 else None
        name = str(body.get("name") or "").strip()[:120]
        media_id = uuid.uuid4()
        size = len(data) + (len(thumb) if thumb else 0)
        path, thumb_path = self._media_paths(me[1], media_id)
        group_gid = (str(group_gid)[:64] if group_gid not in (None, "") else None)

        def tx(conn, cur):
            cur.execute("SELECT COALESCE(SUM(bytes + COALESCE(thumb_bytes, 0)), 0) "
                        "FROM dylan_accounts.dm_media WHERE owner_person_id = %s", (me[1],))
            used = int(cur.fetchone()[0] or 0)
            if used + size > DM_MEDIA_QUOTA_BYTES:
                raise AccountError(413, "媒體空間已滿（每人上限 500MB）")
            cur.execute("INSERT INTO dylan_accounts.dm_media "
                        "(id, owner_person_id, kind, mime, name, bytes, width, height, dur, thumb_bytes, group_gid) "
                        "VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)",
                        (media_id, me[1], kind, mime, name, len(data), width, height, dur,
                         (len(thumb) if thumb else None), group_gid))
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) "
                        "VALUES (%s, 'dm_media_uploaded')", (me[1],))
            out = {"media_id": str(media_id), "kind": kind, "bytes": len(data)}
            if width is not None:
                out["width"] = width
            if height is not None:
                out["height"] = height
            if dur is not None:
                out["dur"] = dur
            return out

        # 先寫檔（唯一 uuid 路徑）再交易；交易失敗（配額等）就把檔案清掉
        self._write_media_file(path, data)
        try:
            if thumb:
                self._write_media_file(thumb_path, thumb)
            return self._tx(tx)
        except Exception:
            for p in (path, thumb_path):
                try:
                    os.remove(p)
                except OSError:
                    pass
            raise

    def create_group_media(self, token, gid, body):
        """A19：群組媒體上傳（同 A14 格式；group_gid 記錄所屬群組，權限由 server 驗群組成員）。"""
        return self.create_dm_media(token, body, group_gid=gid)

    def _dm_media_row(self, cur, media_id):
        try:
            mid = uuid.UUID(str(media_id or ""))
        except (ValueError, AttributeError):
            raise AccountError(404, "找不到這個媒體")
        cur.execute("SELECT m.owner_person_id, o.contact_id, m.kind, m.mime, m.width, m.height, m.dur, "
                    "m.bytes, m.thumb_bytes, m.group_gid FROM dylan_accounts.dm_media m "
                    "JOIN dylan_accounts.people o ON o.id = m.owner_person_id WHERE m.id = %s", (mid,))
        row = cur.fetchone()
        if row is None:
            raise AccountError(404, "找不到這個媒體")
        return row

    def _dm_media_visible(self, cur, me, owner_person, owner_contact):
        if owner_person == me[1]:
            return True
        cur.execute("SELECT 1 FROM talk_contact_relationships a "
                    "JOIN talk_contact_relationships b ON b.contact_id = a.peer_id "
                    "AND b.peer_id = a.contact_id AND b.kind = 'peers' "
                    "WHERE a.contact_id = %s AND a.peer_id = %s AND a.kind = 'peers'",
                    (me[2], owner_contact))
        return cur.fetchone() is not None

    def _dm_media_locate(self, token, media_id, thumb=False):
        """驗權限並回 (檔案路徑, mime)；找不到／沒權限 → 404。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                row = self._dm_media_row(cur, media_id)
                if not self._dm_media_visible(cur, me, row[0], row[1]):
                    raise AccountError(404, "找不到這個媒體")
        finally:
            conn.close()
        if row[9] is not None:
            raise AccountError(404, "找不到這個媒體")   # 群組媒體不能當一對一媒體讀
        path, thumb_path = self._media_paths(row[0], uuid.UUID(str(media_id)))
        if thumb:
            if row[8] is None:
                raise AccountError(404, "沒有縮圖")
            if not os.path.isfile(thumb_path):
                raise AccountError(404, "找不到這個媒體")
            return thumb_path, "image/jpeg"
        if not os.path.isfile(path):
            raise AccountError(404, "找不到這個媒體")
        return path, row[3]

    def _group_media_locate(self, token, gid, media_id, thumb=False):
        """A19：群組媒體檔案路徑（呼叫端─server─已驗證呼叫者是該群成員）。回 (path, mime)。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                row = self._dm_media_row(cur, media_id)
        finally:
            conn.close()
        if str(gid) != str(row[9] or ""):
            raise AccountError(404, "找不到這個媒體")
        path, thumb_path = self._media_paths(row[0], uuid.UUID(str(media_id)))
        if thumb:
            if row[8] is None:
                raise AccountError(404, "沒有縮圖")
            if not os.path.isfile(thumb_path):
                raise AccountError(404, "找不到這個媒體")
            return thumb_path, "image/jpeg"
        if not os.path.isfile(path):
            raise AccountError(404, "找不到這個媒體")
        return path, row[3]

    def get_group_media_file(self, token, gid, media_id, thumb=False):
        return self._group_media_locate(token, gid, media_id, thumb)

    def get_group_media(self, token, gid, media_id, thumb=False):
        path, mime = self._group_media_locate(token, gid, media_id, thumb)
        try:
            with open(path, "rb") as f:
                return f.read(), mime
        except OSError:
            raise AccountError(404, "找不到這個媒體") from None

    def group_media_check(self, token, gid, media_id, kind=None):
        """A19：群組送媒體訊息前檢查：自己的上傳、屬於此群組、類型相符。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                row = self._dm_media_row(cur, media_id)
        finally:
            conn.close()
        if str(gid) != str(row[9] or ""):
            raise AccountError(404, "找不到這個媒體")
        if row[0] != me[1]:
            raise AccountError(403, "不能傳送別人的媒體")
        if kind is not None and row[2] != kind:
            raise AccountError(400, "媒體類型不符")
        return {"media_id": str(media_id), "kind": row[2], "mime": row[3],
                "width": row[4], "height": row[5],
                "dur": (float(row[6]) if row[6] is not None else None),
                "bytes": row[7], "has_thumb": row[8] is not None}

    def report(self, token, body):
        """A15：檢舉訊息（POST /v1/accounts/report {peer, seq, reason}）→ 只寫 audit（不存內容）。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        if not isinstance(body, dict):
            raise AccountError(400, "格式不對")
        peer, seq, reason = body.get("peer"), body.get("seq"), str(body.get("reason") or "").strip()
        if not isinstance(peer, str) or not peer or type(seq) is not int or seq < 0 or not reason or len(reason) > 200:
            raise AccountError(400, "檢舉格式不對")

        def tx(conn, cur):
            cur.execute("INSERT INTO dylan_accounts.audit (person_id, event) VALUES (%s, 'reported')",
                        (me[1],))
            return {"ok": True}

        return self._tx(tx)

    def dm_media_file(self, token, media_id, thumb=False):
        """取媒體實體檔路徑（server 串流用）；回 (path, mime)。"""
        return self._dm_media_locate(token, media_id, thumb)

    def get_dm_media(self, token, media_id, thumb=False):
        """取媒體原檔或縮圖 bytes（A14）：上傳者或其好友可讀，否則 404。回 (bytes, mime)。"""
        path, mime = self._dm_media_locate(token, media_id, thumb)
        try:
            with open(path, "rb") as f:
                return f.read(), mime
        except OSError:
            raise AccountError(404, "找不到這個媒體") from None

    def dm_media_check(self, token, media_id, kind=None):
        """送 DM 照片／影片前檢查（A14）：必須是自己的上傳、類型相符 → 回媒體資訊。"""
        if not self.available:
            raise AccountError(503, "帳號服務尚未接線")
        me = self.person_for_token(token)
        if me is None:
            raise AccountError(401, "裝置憑證無效")
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                row = self._dm_media_row(cur, media_id)
        finally:
            conn.close()
        if row[9] is not None:
            raise AccountError(404, "找不到這個媒體")
        if row[0] != me[1]:
            raise AccountError(403, "不能傳送別人的媒體")
        if kind is not None and row[2] != kind:
            raise AccountError(400, "媒體類型不符")
        return {"media_id": str(media_id), "kind": row[2], "mime": row[3],
                "width": row[4], "height": row[5],
                "dur": (float(row[6]) if row[6] is not None else None),
                "bytes": row[7], "has_thumb": row[8] is not None}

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