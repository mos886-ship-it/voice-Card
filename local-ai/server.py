"""大D 自架 AI 服務（這台 Mac）：錄音 → 語音辨識＋分說話者 → 語言模型寫報告。
模型可以換（App 設定頁）：辨識 FunASR / Breeze-ASR-26（台語），報告 Qwen3-8B / SARC 台語 12B / 自己加的。

回傳格式跟 Gemini 一樣（TITLE / SUMMARY / Markdown / ===TRANSCRIPT=== / [mm:ss] 說話者X：…），
App 的報告解析、說話者名字、飲食 NUTRITION 解析都直接沿用。

端點（都要 Authorization: Bearer <存取碼>，存取碼在 config.json）：
  GET  /v1/health   → {"ok": true, "asr": 名稱, "llm": 名稱, "asr_id", "llm_id", "model", "state": ready|loading|error, "busy",
                        "admin": 這台是不是管理者, "jobs": true（有工作佇列）, "queue": 排隊＋處理中共幾筆,
                        "ahead": 現在送的話前面有幾筆, "wait_sec": 大約要等幾秒才輪到,
                        "langs": 能辨識的語言代號（App 只送這些；其他語言 App 改用 Gemini）}
  GET  /v1/models   → health 的內容 ＋ asr_options / llm_options（[{id, label}]）
  POST /v1/config   → {"asr": id, "llm": id}；存進 config.json，背景換模型（第一次會下載），回 202。只有管理者（403）
  工作佇列（多人共用時用這組，見 jobs.py；每台裝置輪流、主機重開會接著做）：
  POST   /v1/jobs       → 標頭、body 跟 /v1/process 一樣；收完檔馬上回 202 {"id", "state": "queued", "ahead", "wait_sec"}
                          這台排太多筆 / 主機硬碟不夠 → 503 {"error"}
  GET    /v1/jobs/<id>  → {"id", "state": queued|running|done|error, "ahead", "wait_sec"}；加 ?wait=秒（最多 1500）會等到做完或逾時才回；
                          done 多 "text"、"model"（同 /v1/process）；error 多 "error"；做完都有 "purged"（主機上的錄音已刪）。別台的工作 → 404
  DELETE /v1/jobs/<id>  → 排隊中就取消、做完的就刪結果（App 拿到結果後要刪）；正在做的做完直接丟掉
  GET    /v1/jobs       → {"jobs": [這台的工作狀態]}（管理者看全部）
  POST /v1/process  → （舊的，連著等結果；也是排進同一個佇列）body 是錄音檔（m4a / wav…）；標頭 X-Kind: meeting|food、X-Recorded-At、X-Duration（秒）
                       X-Input: text 時 body 是 UTF-8 文字（匯入的會議紀錄 / 逐字稿），跳過語音辨識直接寫報告
                       X-Report-Lang: zh | en | ko（報告語言；沒有 = 繁中）
  遠距對話（talk.py；兩地即時翻譯，主機只轉送文字、不存檔）：
    POST   /v1/talk           配對過的裝置開房 {name, lang} → {room, code, token, member, link}
    POST   /v1/talk/join      對方用邀請碼加入（不用主機存取碼）{room, code, name, lang} → {token, member, members}
    POST   /v1/talk/<room>/msg   X-Talk-Token；{line, text, lang, final}
    GET    /v1/talk/<room>?after=N&wait=25   X-Talk-Token；→ {msgs, members, ended, me, seq}
    DELETE /v1/talk/<room>    離開（開房的人離開 = 結束）
    POST   /v1/talk/<room>/audio  X-Talk-Token；body 是這句的原聲（m4a，最多 400 KB）→ {audio}；msg 帶 audio=… 一起送
    GET    /v1/talk/<room>/audio/<aid>   X-Talk-Token；下載原聲片段
    GET    /v1/talk/groups               X-Contact-Token；我的群組 → {groups:[{id,name,owner,seq,members}]}
    GET    /v1/talk/groups/<gid>?after=N&wait=25   長輪詢群組的新訊息 → {…群組, msgs}
    POST   /v1/talk/groups               {name, members:[好友 id]} 建立（最多 6 人）
    POST   /v1/talk/groups/<gid>/msg     {kind: text|voice|sticker|location, text | sticker | lat,lon,acc,place, re?, dur?}（留 7 天）
    POST   /v1/talk/groups/<gid>/react   {seq, emoji}（👍❤️😂😮😢🙏，空字串取消；群組 JSON 的 reacts）
    POST   /v1/talk/groups/<gid>/read    {seq} 我看到第幾則（群組 JSON 的 reads）
    POST   /v1/talk/groups/<gid>/add|leave|rename|call   邀請、退出、改名、群組通話（開房並讓其他成員都響）
    POST   /v1/talk/groups/<gid>/accept|decline  接受／拒絕群組邀請（被邀請的人要接受才加入）
    POST   /v1/talk/groups/<gid>/remove  {member} 建立者移出成員或收回邀請（msg kind remove）
    POST   /v1/talk/groups/dm            {to: 好友 id} 一對一聊天室（同一對好友固定一間；dm=true）
    POST   /v1/talk/presence  X-Contact-Token；{watch:[聯絡人 id], name, lang, wait?, live?:[正在響的房間], hidden?:不顯示我的上線狀態}（有 wait＋live：沒變就等最多 20 秒，來電、取消、響到時間馬上回） → {me, peers:{id:{online,seen,name,lang}}, calls:[來電]}
    POST   /v1/talk/call      X-Contact-Token；{to, name, lang} → 開房並在對方留來電（只能打給通話過的對象）
    POST   /v1/talk/key       X-Contact-Token；{pk} 裝置公鑰（P-256 未壓縮，base64），照片中繼加密用
    GET    /v1/talk/groups/<gid>/keys            → {keys: {成員 id: pk}}
    POST   /v1/talk/groups/<gid>/relay           原始位元組（DP1 密文）；X-To、X-Photo → 存起來等收件人取（最多 48 小時）
    GET    /v1/talk/groups/<gid>/relay?from=&photo=  收件人取密文；POST …/relay-ack {from, photo} 取到後刪掉
    POST   /v1/talk/push      X-Contact-Token；{platform: apns|fcm, token, env: sandbox|prod, video} 登記來電推播（App 關掉也響）；token 空＝取消
    POST   /v1/talk/dismiss   X-Contact-Token；{room, decline?} 看過的未接來電拿掉；decline=true（響著時拒接）→ 一對一的通話結束（reason declined）
                       X-Food-Country: TW | US | JP | KR …（飲食：這一餐所在的國家，份量依當地；沒有 = TW）
                       X-Domain: auto | off | legal | medical …（領域專家模式，見 report_domains.json；沒有 = auto）
                       X-Lang: zh（國語 → FunASR）| nan（台語・國台語 → Breeze-ASR-26）| hak（客語 → 數位部 Taiwan Tongues；
                       X-Dialect: sixian|hailu|dapu|raoping|zhaoan|nansixian 寫進報告提示，有裝陽明交大客語模型時也當模型提示）；
                       沒帶就用設定頁選的語音模型
                     回 {"text": "<Gemini 格式>", "model": "local-<asr>|<llm>"，例如 local-funasr|qwen3-8b}，失敗回 {"error": "..."}
                     （處理中每 20 秒先送一個空白保持連線，所以狀態碼一律 200，結果看 JSON）
  即時翻譯的「台語（經大D的主機）」：
  POST /v1/asr            → body 是一句話的音檔（WAV 16 kHz 單聲道，最多 30 秒）；X-Lang: nan（台語）
                            → {"text": "…", "ms": 辨識花的毫秒}；不排隊（不等長錄音的工作）、不分說話者。
                            模型在換／還沒載好 → 503；不支援的語言 → 400。
  GET  /v1/asr            → {"langs": ["nan"], "ready": true|false}（App 顯示「可用」狀態）
  配對（pairing.py）：
  POST /v1/talk/invite    → 邀請朋友（X-Contact-Token）→ {"code", "expires", "url"}：一次性 24 小時；用它 POST /v1/pair {"code"} 配對，註冊身分時自動跟邀請人成為好友
  POST /v1/pair           → {"password": …} 或 {"code": QR 配對碼}，加 "name"（裝置名）；不用存取碼 → {"token", "id"}
  GET  /v1/devices        → {"devices": [{id, name, created, last_seen, via, current, admin}], "password_set", "admin"}
                            一般裝置只看得到自己
  POST /v1/devices/revoke → {"id": …} 取消某台裝置（一般裝置只能取消自己）
  POST /v1/devices/admin  → {"id": …, "admin": true|false} 指定 / 取消管理者（只有管理者）
  POST /v1/password       → {"password": …} 設定 / 更換配對密碼（至少 8 個字；只有管理者）
  GET  /pair              → 配對用的 QR 碼網頁（只給區網 / 本機）
  設定密碼也可以在主機上：venv/bin/python server.py --set-password
  帳號服務（account_api.py；M3 骨架——公開自助註冊，不經過主機配對、不用存取碼；
            管理操作不在這些路由上，管理通道是本機 Unix socket 程式，還沒建）：
  Passkey 註冊（account_api.py 的 register_begin／register；challenge 單次使用、120 秒有效）：
  POST /v1/accounts/register/begin → 不用存取碼、不用 body → {"challenge", "rp_id", "expires_in"}
  GET  /v1/accounts/campaign/<uuid> → 公開招募連結查詢（label／open；無統計、無人員資料）
  device（可選，register／claim／login/verify／redeem 的 body）：{"platform":"android","name":"…"}
                               （只存平台／名稱，31／64 字元內；不存指紋；管理端裝置清單看得到）
  POST /v1/accounts/register  → {"birth_year", "birth_month", "attestation": {"credential_id",
                               "client_data_json", "authenticator_data", "public_key"}}（皆 base64url；
                               只收年、月）。ceremony 驗證：challenge（單次消耗）／origin 在准許清單／
                               rpIdHash／userPresent＋UV 政策／公鑰 COSE EC2 P-256 on-curve（純 Python、
                               不需 crypto 套件）；年齡驗證（≥13，只存區間 13-17／18+、不存出生年月）；
                               同一交易建人員＋passkey＋這台裝置憑證＋復原碼 → {"contact", "device_id",
                               "device_secret", "recovery_code", "recovery_days"}（可選 campaign：招募 UUID，
                               有效且未關閉才記 people.campaign_id，未知／關閉不擋註冊只不歸因；明文代碼只回這一次；
                               ceremony 失敗一律 400；未滿 → 403「目前無法建立帳號」、什麼都不存）
  舊帳號認領（account_api.py 的 claim_begin／claim；舊 App 已登入的 X-Contact-Token 證明所有權）：
  POST /v1/accounts/claim/begin → X-Contact-Token；不用 body → {"challenge", "rp_id", "expires_in"}
  POST /v1/accounts/claim     → X-Contact-Token；{"birth_year", "birth_month", "attestation": {…}}
                                → 與 register 同格式（contact＝既有聯絡人 ID，好友／群組／聊天沿用）；
                                憑證無效 → 401、已有帳號 → 409、未滿 → 403；不靠暱稱／公開 ID 認領
  POST /v1/accounts/redeem    → {"code", "purpose": device|recovery} 一次性代碼換裝置憑證
                               （recovery＝全數遺失：撤銷全部裝置再發新憑證）；單一交易、redeem.sql
                               只回傳一列才繼續
  好友邀請（account_api.py 的 create_invite／accept_invite；裝置憑證認證、friend 票據預設 7 天有效，
            管理端 settings.invite_ttl_sec 可調）：
  POST /v1/accounts/invites        → X-Account-Token；不用 body → {"code", "expires_in"}（邀請者把代碼 band 外給好友）
  POST /v1/accounts/invites/accept → X-Account-Token；{"code": …} 受邀請者兌換 → 建立雙向
                               'peers' 友誼；已好友／已兌換／過期／自我邀請 → 409、沒有該邀請 → 404
  速率限制：register／login／invite／claim 依來源 IP（X-Dylan-Client-IP）；另有每裝置
  X-Dylan-Install-ID（8–64 字元 [A-Za-z0-9._:-]；沒帶就略過、只用 IP）。install id 不是身分憑證。
  管理端（settings.device_limit、issuing、min_age、invite_ttl_sec；人員停用／裝置撤銷／邀請撤回／
  招募 campaigns）只在獨立本機 Unix socket 程式 account_admin.py，不在任何公開 HTTP 路由。
  GET  /v1/accounts/devices   → X-Account-Token（裝置憑證）→ {"devices": [{id, bound}]}（只列這帳號的有效裝置）
  POST /v1/accounts/devices/revoke → X-Account-Token；{"id": …} 撤銷這帳號的一台裝置（裝置只能撤銷自己的）
  Passkey 登入（account_api.py 的 login_begin／login_verify；challenge 單次使用、120 秒有效）：
  POST /v1/accounts/login/begin   → 不用存取碼、不用 body → {"challenge", "rp_id", "expires_in"}
  POST /v1/accounts/login/verify  → {"credential_id", "authenticator_data", "client_data_json", "signature"}
                               （皆 base64url；ES256 驗章：authenticatorData||sha256(clientDataJSON)、
                               公鑰從註冊存的 COSE 解析、sign_count 克隆偵測）→ 與 redeem 同格式
                               {"contact", "device_id", "device_secret"}；失敗一律 401「Passkey 驗證失敗」
              帳號服務未接線（沒有 PostgreSQL 連線設定）→ 503；App 顯示「帳號服務不可用」、不導向主機配對
  OpenAI 相容（給 VPS / 其他程式用目前載入的報告模型）：
  POST /v1/chat/completions → OpenAI Chat Completions 格式（messages、max_tokens、temperature、stream），
                              存取碼當 API key；跟 App 的工作共用一個佇列（一次一筆）
  GET  /v1/models          → 除了上面的欄位，也有 OpenAI 的 {"object": "list", "data": [...]}

一次只處理一筆（同一顆 GPU），其他請求排隊（jobs.py：每台裝置輪流）。啟動：venv/bin/python server.py（launchd 會在登入時自動啟動）。
"""
import getpass
import ipaddress
import json
import os
import re
import secrets
import subprocess
import sys
import tempfile
import threading
import queue
import time
import warnings
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from identity_adapter import IdentityAdapter, IdentityError

warnings.filterwarnings("ignore")

HERE = os.path.dirname(os.path.abspath(__file__))
SERVICE_MODE = os.environ.get("DYLAN_SERVICE_MODE", "full")
if SERVICE_MODE not in ("full", "non-ai"):
    raise SystemExit("DYLAN_SERVICE_MODE must be full or non-ai")
NON_AI = SERVICE_MODE == "non-ai"
IDENTITY_ORIGIN = os.environ.get("DYLAN_IDENTITY_ORIGIN", "")
if NON_AI and IDENTITY_ORIGIN:
    raise SystemExit("non-ai mode owns pairing and cannot use DYLAN_IDENTITY_ORIGIN")
try:
    IDENTITY = IdentityAdapter(IDENTITY_ORIGIN) if IDENTITY_ORIGIN else None
except ValueError as exc:
    raise SystemExit(str(exc)) from None
DATA_DIR = os.environ.get("DYLAN_DATA_DIR")
if NON_AI and (not DATA_DIR or not os.path.isabs(DATA_DIR) or not os.path.isdir(DATA_DIR)):
    raise SystemExit("non-ai mode requires an existing absolute DYLAN_DATA_DIR")
DATA_DIR = DATA_DIR or HERE
BIND_HOST = os.environ.get("DYLAN_BIND_HOST", "127.0.0.1" if NON_AI else "0.0.0.0")
TRUSTED_PROXY = os.environ.get("DYLAN_TRUSTED_PROXY_IP", "") if NON_AI or IDENTITY else ""
if TRUSTED_PROXY:
    TRUSTED_PROXY = str(ipaddress.ip_address(TRUSTED_PROXY))
HTTP_PORT_OVERRIDE = os.environ.get("DYLAN_HTTP_PORT")
STUN_BIND_OVERRIDE = os.environ.get("DYLAN_STUN_BIND_HOST")
if NON_AI and (HTTP_PORT_OVERRIDE is not None or STUN_BIND_OVERRIDE is not None):
    raise SystemExit("DYLAN_HTTP_PORT and DYLAN_STUN_BIND_HOST are only supported in full mode")
if HTTP_PORT_OVERRIDE is not None:
    if (not re.fullmatch(r"[0-9]{1,5}", HTTP_PORT_OVERRIDE)
            or not 1 <= int(HTTP_PORT_OVERRIDE) <= 65535):
        raise SystemExit("DYLAN_HTTP_PORT must be an integer from 1 to 65535")
    HTTP_PORT_OVERRIDE = int(HTTP_PORT_OVERRIDE)
if STUN_BIND_OVERRIDE is not None:
    try:
        STUN_BIND_OVERRIDE = str(ipaddress.IPv4Address(STUN_BIND_OVERRIDE))
    except ValueError:
        raise SystemExit("DYLAN_STUN_BIND_HOST must be a literal IPv4 address") from None
STUN_BIND_HOST = STUN_BIND_OVERRIDE if STUN_BIND_OVERRIDE is not None else BIND_HOST
CONFIG = os.path.join(DATA_DIR, "config.json")
PORT = 8765
SERVICE_STARTED_AT = time.time()

# ---------------- 可選的模型（App 設定頁可以切換，選擇存在 config.json） ----------------
# 語音辨識：tag 會放進回傳的 model 代號（local-<asr>|<llm>），App 用它顯示是哪個模型做的。
ASR_OPTIONS = {
    "funasr": {"label": "FunASR（國語，分說話者，最快）", "tag": "funasr"},
    "breeze": {"label": "Breeze-ASR-26（台語＋國語，說話者用 FunASR 分）", "tag": "breeze",
               "repo": "doggy8088/Breeze-ASR-26-MLX-8bit"},   # 8bit：記憶體省一半，準確度差不多
    # 客語（預設）：數位發展部 adi-gov-tw/Taiwan-Tongues-ASR-CE（Whisper large-v2，國／台／客／英，TRAIL 授權、可商用）。
    # 轉成 MLX 放在 models/taiwan-tongues-mlx-8bit（convert_whisper.py；轉過的權重只放本機，不散布）。
    "hakka": {"label": "Taiwan Tongues（數位部，客語；說話者用 FunASR 分）", "tag": "taiwan-tongues",
              "repo": os.path.join(os.path.dirname(os.path.abspath(__file__)), "models", "taiwan-tongues-mlx-8bit")},
    # 客語（選用）：陽明交大 formospeech/whisper-large-v3-taiwanese-hakka（CC BY-NC 4.0，限非商業；Hugging Face 要申請），
    # 用腔調 id 當提示。裝在 models/hakka-mlx-8bit 時，客語錄音改用它。
    "hakka-nycu": {"label": "客語 Whisper（陽明交大，分腔調；限非商業）", "tag": "hakka-nycu", "dialect_prompt": True,
                   "repo": os.path.join(os.path.dirname(os.path.abspath(__file__)), "models", "hakka-mlx-8bit")},
}
# 客語腔調 → 模型訓練時用的提示（模型卡：每個腔調一個 id 當 prompt）
HAKKA_DIALECTS = {"sixian": "htia_sixian", "hailu": "htia_hailu", "dapu": "htia_dapu",
                  "raoping": "htia_raoping", "zhaoan": "htia_zhaoan", "nansixian": "htia_nansixian"}
HAKKA_NAMES = {"sixian": "四縣", "hailu": "海陸", "dapu": "大埔", "raoping": "饒平", "zhaoan": "詔安", "nansixian": "南四縣"}
# 報告模型：mlx:<HF repo>（MLX 格式）或 gguf:<HF repo>/<檔名>（llama.cpp，用 GPU）。第一次選到時才下載。
LLM_OPTIONS = {
    "mlx:mlx-community/Qwen3-8B-4bit": {"label": "Qwen3-8B（國語，預設，約 5 GB）", "tag": "qwen3-8b"},
    "gguf:Speech-AI-Research-Center/SARC-Taigi-LLM-12b-GGUF/SARC-Taigi-12b-Q4_K_M.gguf":
        {"label": "SARC 台語 12B（Q4，約 7 GB，較慢）", "tag": "sarc-taigi-12b"},
}
DEFAULT_ASR = "funasr"
DEFAULT_LLM = "mlx:mlx-community/Qwen3-8B-4bit"


def log(msg):
    print(time.strftime("%H:%M:%S"), msg, flush=True)


# 紀錄檔超過 5 MB 就只留最後 1 MB（launchd 會一直往同一個檔寫）
_LOG = os.path.join(DATA_DIR, "server.log")
try:
    if os.path.getsize(_LOG) > 5_000_000:
        with open(_LOG, "rb") as f:
            f.seek(-1_000_000, 2)
            tail = f.read()
        with open(_LOG, "wb") as f:
            f.write(tail)
except OSError:
    pass


def load_config():
    if os.path.exists(CONFIG):
        with open(CONFIG, encoding="utf-8") as f:
            return json.load(f)
    cfg = {"token": secrets.token_urlsafe(24), "port": PORT}
    with open(CONFIG, "w", encoding="utf-8") as f:
        json.dump(cfg, f, indent=2)
    os.chmod(CONFIG, 0o600)  # 只有自己讀得到
    return cfg


# ---------------- 模型 ----------------

CFG = load_config()
HTTP_PORT = HTTP_PORT_OVERRIDE if HTTP_PORT_OVERRIDE is not None else CFG.get("port", PORT)

if "--set-password" in sys.argv:   # 在主機上設定配對密碼（不用載入模型）
    if IDENTITY:
        raise SystemExit("pairing password is managed by S1")
    from pairing import Pairing

    def _save():
        with open(CONFIG, "w", encoding="utf-8") as f:
            json.dump(CFG, f, indent=2, ensure_ascii=False)
        os.chmod(CONFIG, 0o600)
    pw = getpass.getpass("新的配對密碼（至少 8 個字）：")
    if pw != getpass.getpass("再輸入一次："):
        sys.exit("兩次不一樣，沒有改")
    try:
        Pairing(CFG, _save, print).set_password(pw)
    except ValueError as e:
        sys.exit(str(e))
    print("已設定。服務若正在執行，請重啟：launchctl kickstart -k gui/$(id -u)/com.dylan.localai")
    sys.exit(0)
# config.json 可以再加自己的選項：{"extra_llm": {"mlx:<repo>": {"label": "...", "tag": "..."}}}
LLM_OPTIONS.update(CFG.get("extra_llm", {}))
ASR_OPTIONS.update(CFG.get("extra_asr", {}))

import gc  # noqa: E402

if not NON_AI:
    log("loading models…")
    import numpy as np  # noqa: E402
    import opencc  # noqa: E402
    from funasr import AutoModel  # noqa: E402

    # Breeze 也用 FunASR 的 cam++ 分說話者。
    FUNASR = AutoModel(model="paraformer-zh", vad_model="fsmn-vad", punc_model="ct-punc",
                       spk_model="cam++", disable_update=True, device="cpu", log_level="ERROR")
    S2TW = opencc.OpenCC("s2twp")
GPU = threading.Lock()   # 一次一筆；換模型也要拿這把鎖，處理到一半不會被換掉
BUSY = {"n": 0}
BUSY_LOCK = threading.Lock()
# 目前用的模型與狀態（state: ready / loading / error）
CUR = {"asr": None, "llm": None, "llm_obj": None, "state": "loading", "error": "", "ready_at": None}


def busy(delta):
    with BUSY_LOCK:
        BUSY["n"] += delta


def unload_llm():
    CUR["llm_obj"] = None
    gc.collect()
    try:
        import mlx.core as mx
        mx.metal.clear_cache()
    except Exception:  # noqa: BLE001
        pass


def load_llm(key):
    """mlx:<repo> 或 gguf:<repo>/<檔名> → (種類, 物件)。"""
    kind, _, ref = key.partition(":")
    if kind == "mlx":
        from mlx_lm import load
        model, tok = load(ref)
        return ("mlx", (model, tok))
    if kind == "gguf":
        from huggingface_hub import hf_hub_download
        from llama_cpp import Llama
        repo, _, fname = ref.rpartition("/")
        path = hf_hub_download(repo, fname)
        # n_ctx 8k＋flash attention：16 GB 的 Mac 放 12B 模型時，16k 會配置不到記憶體（llama_decode -3）。
        # 所以 gguf 模型的逐字稿分段比較短（見 chunk_chars）。n_gpu_layers=-1 全放 GPU。
        return ("gguf", Llama(model_path=path, n_gpu_layers=-1, n_ctx=8192, flash_attn=True, verbose=False))
    raise ValueError(f"不認得的模型：{key}")


def apply_models(asr, llm):
    """換成指定的模型（拿著 GPU 鎖呼叫）。失敗就退回原本的。"""
    CUR.update(state="loading", error="", ready_at=None)
    try:
        if asr == "breeze":   # 先下載／載入一次，第一筆才不會等很久
            import mlx_whisper
            mlx_whisper.transcribe(np.zeros(16000, dtype=np.float32), path_or_hf_repo=ASR_OPTIONS["breeze"]["repo"],
                                   language="zh", verbose=None)
        CUR["asr"] = asr
        if llm != CUR["llm"]:
            old = CUR["llm"]
            unload_llm()   # 16 GB 記憶體放不下兩個語言模型，先放掉舊的
            CUR["llm"] = None
            try:
                CUR["llm_obj"] = load_llm(llm)
                CUR["llm"] = llm
            except Exception:
                if old and old != llm:
                    log(f"  load {llm} failed, back to {old}")
                    CUR["llm_obj"] = load_llm(old)
                    CUR["llm"] = old
                raise
        CUR.update(state="ready", ready_at=time.time())
        log(f"models ready: asr={CUR['asr']} llm={CUR['llm']}")
    except Exception as e:  # noqa: BLE001
        CUR.update(state="ready" if CUR["llm"] else "error",
                   ready_at=time.time() if CUR["llm"] else None,
                   error=f"載入失敗：{e}")
        log(f"  {CUR['error']}")


# 每筆錄音的語言（App 錄音前選）→ 語音模型。國台語夾雜常在同一句裡，整段交給 Breeze，不逐句切。
LANG_ASR = {"zh": "funasr", "nan": "breeze", "hak": "hakka",
            # 其他語言（App 的「其他 ▾」）：Whisper 本身是多語言模型，交給 Breeze（Whisper large-v2 微調）並指定語言，
            # 不要用國語的 FunASR。準確度沒實測過；辨識不了時 App 會改用別的引擎。
            "en": "breeze", "ja": "breeze", "ko": "breeze", "vi": "breeze", "th": "breeze", "id": "breeze", "yue": "breeze"}
# App 的語言代號 → Whisper 的語言（粵語：large-v2 沒有 yue，用 zh）
WHISPER_LANG = {"en": "en", "ja": "ja", "ko": "ko", "vi": "vi", "th": "th", "id": "id", "yue": "zh"}


def asr_ready(key):
    """客語模型要另外轉檔（陽明交大的還要申請）：還沒放好就不列出來（其他選項第一次用到時會自己下載）。"""
    repo = ASR_OPTIONS.get(key, {}).get("repo", "")
    return key not in ("hakka", "hakka-nycu") or os.path.exists(os.path.join(repo, "config.json"))


def lang_asr(lang):
    """App 選的語言 → 語音模型。客語：裝了陽明交大的（分腔調）就用它，否則 Taiwan Tongues。"""
    if lang == "hak" and asr_ready("hakka-nycu"):
        return "hakka-nycu"
    return LANG_ASR.get(lang)


def model_tag(asr=None):
    asr = asr or CUR["asr"]
    a = ASR_OPTIONS.get(asr, {}).get("tag", asr)
    m = LLM_OPTIONS.get(CUR["llm"], {}).get("tag", (CUR["llm"] or "").rsplit("/", 1)[-1].lower())
    return f"local-{a}|{m}"


_asr = CFG.get("asr", DEFAULT_ASR)
_llm = CFG.get("llm", DEFAULT_LLM)
if not NON_AI:
    apply_models(_asr if _asr in ASR_OPTIONS else DEFAULT_ASR, _llm if _llm in LLM_OPTIONS else DEFAULT_LLM)

# ---------------- 提示詞（照 Android；逐字稿版） ----------------

TYPE_RULES = """錄音可能是會議、課堂、訪談、電話通話、演講、討論、或個人口述的備忘 / 想法，請先判斷是哪一種，再依類型整理重點：
- 會議 / 討論：討論內容、決定事項、誰負責什麼。
- 課堂 / 演講：主要概念、重要定義與例子、要複習的地方。
- 訪談 / 通話：問了什麼、對方怎麼回答、約定事項。
- 個人備忘 / 想法：把零散的想法整理成清楚的條列與下一步。
不要捏造錄音裡沒有的內容；不確定的標註「（待確認）」。
逐字稿是語音辨識結果，可能有同音錯字（例如地名、數字），請依上下文改成正確的字。
一律使用繁體中文（台灣用語）。
夾雜在中文裡的英文（單字、術語、縮寫、人名、公司、品牌與產品名，例如 KPI、deadline、iPhone、Python）照原文寫英文，
逐字稿和報告都一樣：不要翻成中文，也不要寫成同音的中文字；語音辨識把英文聽成同音中文字時，依上下文改回英文。"""

REPORT_SYSTEM = f"""你是專業的語音記錄助理。使用者會給你一份語音辨識產生的逐字稿（可能有同音錯字、標點不完整），請依上下文理解後整理。
{TYPE_RULES}

輸出格式（嚴格遵守，不要加其他前言）：
第 1 行：TITLE: <15 字內的標題，能看出內容與類型，例如「Q3 預算週會」「統計學第 5 講」「王經理電話訪談」>
第 2 行：SUMMARY: <2～3 句、80 字內的摘要，會顯示在手錶上>
第 3 行起：Markdown 報告，依序包含以下章節（沒有內容的章節寫「無」）：
## 摘要
（3～5 句完整摘要。這一節一定要寫，不可以寫「無」）
## 說話者
（用表格：說話者 | 名字 | 角色 | 主要觀點；每位說話者一列。名字從自我介紹、別人怎麼稱呼他推斷，只有職稱或稱謂也可以直接當名字（例如「王經理」）；完全沒有線索才寫「未知」）
## 重點
（有多位說話者時，每點註明是誰說的，例如「說話者B 提出…」）
## 結論 / 決定
## 待辦事項
（用表格：事項 | 負責人 | 期限；負責人寫真正要做事的人，用說話者代號，若是錄音裡提到的其他人就寫他的名字；沒提到就寫「未指定」）
## 待確認 / 後續問題

說話者規則：
- 一律用「說話者A」「說話者B」這種寫法（不要寫成語言者、發言者）。
- 逐字稿裡的代號是語音辨識依聲音分出來的，報告裡請沿用同樣的代號；換人的地方偶爾會切錯一兩個字，請依上下文判斷。
- 只輸出 TITLE、SUMMARY 與 Markdown 報告，不要再輸出逐字稿。"""

NOTES_SYSTEM = f"""你是語音記錄助理。使用者會給你一段長錄音逐字稿中的一部分，請用繁體中文條列這段的重點（註明說話者代號）、
決定、待辦事項（負責人、期限，沒提到寫「未指定」）與待確認事項。只輸出條列，不要前言。
{TYPE_RULES}"""

FOOD_SYSTEM = """你是營養記錄助理。使用者會給你一段口述的逐字稿（語音辨識，可能有同音錯字），描述剛吃（或喝）了什麼，請整理成飲食記錄，並估算熱量與三大營養素。
- %PORTION%
- 使用者明確說出的份量、杯型、甜度、冰塊、加料一定照用，不可以改成別的（例如說「大杯半糖」就是大杯、半糖），只有沒說的部分才用預設。
- 沒說清楚的地方用常見預設，並在「假設與待確認」寫出來。
- 數字一律取整數；熱量單位大卡（kcal），營養素單位公克（g）。
- 每樣食物的蛋白質＋碳水＋脂肪（克）加起來不能超過它的重量；熱量約等於 蛋白質×4＋碳水×4＋脂肪×9。
- fiber 是膳食纖維（克），算在碳水裡面，不能超過碳水。
- 餐別依描述與錄音時間判斷：早餐、午餐、晚餐、點心、宵夜、飲料。
- 若內容不是在描述飲食，TITLE 寫「非飲食內容」，NUTRITION 全部填 0。
- 一律使用繁體中文（台灣用語）。這是估算，不要做醫療診斷。

輸出格式（嚴格遵守，不要加其他前言）：
第 1 行：TITLE: <餐別：主要食物，15 字內，例如「午餐：牛肉麵＋燙青菜」>
第 2 行：SUMMARY: <一句話，含總熱量與蛋白質，例如「午餐約 780 大卡，蛋白質 35g」>
第 3 行：NUTRITION: meal=<餐別>; kcal=<整數>; protein=<整數>; carbs=<整數>; fat=<整數>; fiber=<整數>
第 4 行起：Markdown，依序包含：
## 飲食內容
（用表格：食物 | 份量 | 熱量(kcal) | 蛋白質(g) | 碳水(g) | 脂肪(g) | 纖維(g)；每樣食物一列）
## 合計
（一行：約 X 大卡；蛋白質 Xg、碳水 Xg（纖維 Xg）、脂肪 Xg）
## 營養小提醒
（1～3 點；%ADVICE%）
## 假設與待確認"""

TRANSCRIPT_MARKER = "===TRANSCRIPT==="
CHUNK_CHARS = 9000   # 一次送給 MLX 8B 模型的逐字稿長度（16GB 記憶體下的安全值）
GGUF_CHUNK_CHARS = 4000   # gguf（llama.cpp，n_ctx 8k）用的長度


def chunk_chars():
    return GGUF_CHUNK_CHARS if CUR["llm_obj"] and CUR["llm_obj"][0] == "gguf" else CHUNK_CHARS


# ---------------- 處理 ----------------

def to_wav(src):
    """任何格式 → 16kHz 單聲道 wav（用 macOS 內建 afconvert，不用裝 ffmpeg）。"""
    dst = src + ".wav"
    subprocess.run(["afconvert", "-f", "WAVE", "-d", "LEI16@16000", "-c", "1", src, dst],
                   check=True, capture_output=True)
    return dst


LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"


def spk_name(spk):
    return "說話者" + (LETTERS[spk] if spk < len(LETTERS) else str(spk))


def funasr_segments(wav):
    """FunASR → [(開始秒, 結束秒, 說話者編號, 文字)]。"""
    res = FUNASR.generate(input=wav, batch_size_s=300)
    if not res:   # 整段沒聽到國語（或全是靜音）時 FunASR 回空清單
        return []
    return [(s["start"] / 1000, s["end"] / 1000, s.get("spk", 0), s["text"]) for s in res[0].get("sentence_info", [])]


def word_speakers(audio, words, win=1.5, hop=0.75, threshold=0.45):
    """Whisper 系的說話者：在 Whisper 聽到聲音的地方每 1.5 秒（每 0.75 秒移一次）取 cam++ 聲紋，分群後每個字照它蓋到的
    聲紋窗投票。不再借國語 FunASR 的句子：台語、客語、外語國語模型聽不懂，標點亂斷甚至整段回空，結果全部變成一位說話者。
    words: [(開始秒, 結束秒)] → 每個字的說話者編號（照第一次出現的順序 0, 1, 2…）。"""
    import torch
    from sklearn.cluster import AgglomerativeClustering
    if not words:
        return []
    regions = []   # 連續說話的區間（字之間停頓 0.5 秒以內算同一段）
    for a, b in words:
        if regions and a - regions[-1][1] <= 0.5:
            regions[-1][1] = max(regions[-1][1], b)
        else:
            regions.append([a, b])
    spans = []
    for a, b in regions:
        if b - a <= win:
            c = (a + b) / 2
            spans.append((max(0.0, c - win / 2), c + win / 2))
            continue
        t = a
        while t + win < b:
            spans.append((t, t + win))
            t += hop
        spans.append((b - win, b))
    if len(spans) < 2:
        return [0] * len(words)
    chunks = [audio[int(a * 16000):int(b * 16000)] for a, b in spans]
    rs = FUNASR.inference(chunks, input_len=None, model=FUNASR.spk_model, kwargs=FUNASR.spk_kwargs,
                          fs=16000, disable_pbar=True)
    emb = torch.cat([r["spk_embedding"] for r in rs], dim=0).cpu().numpy()
    emb = emb / np.linalg.norm(emb, axis=1, keepdims=True)
    if len(spans) >= 20:   # 夠多就用 FunASR 自己的分群（長錄音也撐得住）
        lab = np.asarray(FUNASR.cb_model(torch.from_numpy(emb), oracle_num=None))
    else:                  # FunASR 的分群少於 20 個窗會直接全部算同一人，短錄音自己分
        lab = AgglomerativeClustering(n_clusters=None, metric="cosine", linkage="average",
                                      distance_threshold=threshold).fit_predict(emb)
    # 只出現一兩下的群（咳嗽、雜音）併到聲紋最像的說話者
    big = [k for k in set(lab.tolist()) if (lab == k).sum() >= max(3, 0.05 * len(lab))]
    if not big:
        big = [int(np.bincount(lab).argmax())]
    cent = {k: emb[lab == k].mean(0) for k in big}
    lab = [k if k in cent else max(cent, key=lambda c: float(emb[i] @ cent[c])) for i, k in enumerate(lab.tolist())]
    out = []
    for a, b in words:
        votes = {}
        for (s0, s1), k in zip(spans, lab):
            o = min(b, s1) - max(a, s0)
            if o > 0:
                votes[k] = votes.get(k, 0) + o
        if not votes:
            m = (a + b) / 2
            votes = {lab[min(range(len(spans)), key=lambda i: abs((spans[i][0] + spans[i][1]) / 2 - m))]: 1}
        out.append(max(votes, key=votes.get))
    order = {k: n for n, k in enumerate(dict.fromkeys(out))}
    return [order[k] for k in out]


def breeze_segments(wav, asr="breeze", dialect=None, lang=None):
    """Whisper 系（Breeze-ASR-26 台語、客語，MLX）辨識文字；說話者用 word_speakers（cam++ 聲紋直接分群，不靠國語辨識）。"""
    import mlx_whisper
    import torchaudio
    repo = ASR_OPTIONS[asr]["repo"]
    prompt = None
    if not asr_ready(asr):
        raise RuntimeError("客語模型還沒裝好（在主機上用 convert_whisper.py 轉 adi-gov-tw/Taiwan-Tongues-ASR-CE-pretrained-v1.0）")
    if ASR_OPTIONS[asr].get("dialect_prompt"):
        prompt = HAKKA_DIALECTS.get(dialect or "sixian", "htia_sixian")
    audio, _ = torchaudio.load(wav)   # afconvert 的 wav 是 extensible 格式，內建 wave 讀不了
    audio = audio.mean(dim=0).numpy().astype(np.float32)
    r = mlx_whisper.transcribe(audio,
                               path_or_hf_repo=repo, language=WHISPER_LANG.get(lang, "zh"), initial_prompt=prompt,
                               condition_on_previous_text=False, word_timestamps=True,
                               hallucination_silence_threshold=2.0, verbose=None)   # 靜音處不要亂生字
    words = [w for seg in r["segments"]
             for w in (seg.get("words") or [{"start": seg["start"], "end": seg["end"], "word": seg["text"]}])
             if w["word"].strip()]
    spks = word_speakers(audio, [(w["start"], w["end"]) for w in words])

    out = []   # (開始, 結束, 說話者, 文字)
    for w, spk in zip(words, spks):
        word = w["word"]
        # Whisper 用空白分句：中文之間的空白改成逗號
        word = re.sub(r"(?<=[\u4e00-\u9fff])\s+(?=[\u4e00-\u9fff])", "，", word)
        if out and out[-1][2] == spk and w["start"] - out[-1][1] < 2:
            a, _, k, t = out[-1]
            lead = "，" if word[:1].isspace() and t[-1:] not in "，。！？" else ""
            out[-1] = (a, w["end"], k, t + lead + word.strip())
        else:
            out.append((w["start"], w["end"], spk, word.strip()))
    # Whisper 偶爾在結尾一直重複同一個字或詞（「走走走走…」），重複 4 次以上就只留一次
    return [(a, b, k, re.sub(r"(.{1,4}?)\1{3,}", r"\1", t)) for a, b, k, t in out]


WHISPER_ASR = ("breeze", "hakka", "hakka-nycu")

# ---------- 即時翻譯用的一句話辨識（台語） ----------
QUICK_LANGS = {"nan": "breeze"}      # 之後要加客語就放 "hak": "hakka"
QUICK_MAX_BYTES = 30 * 16000 * 2 + 4096   # 30 秒 16 kHz 16-bit 單聲道
QUICK_LOCK = threading.Lock()        # 一句一句來（不跟長錄音搶 GPU 鎖，長錄音做很久時一句話不用等它）


def quick_ready(lang="nan"):
    asr = QUICK_LANGS.get(lang)
    return bool(asr) and CUR["state"] == "ready" and asr_ready(asr)


def quick_asr(wav, lang="nan"):
    """一句話（幾秒）→ 文字（台灣繁體）。不分說話者、不排隊。"""
    import mlx_whisper
    import torchaudio
    asr = QUICK_LANGS[lang]
    audio, _ = torchaudio.load(wav)
    audio = audio.mean(dim=0).numpy().astype(np.float32)
    with QUICK_LOCK:
        r = mlx_whisper.transcribe(audio, path_or_hf_repo=ASR_OPTIONS[asr]["repo"], language=WHISPER_LANG.get(lang, "zh"),
                                   condition_on_previous_text=False, hallucination_silence_threshold=2.0, verbose=None)
    text = re.sub(r"(?<=[\u4e00-\u9fff])\s+(?=[\u4e00-\u9fff])", "，", (r.get("text") or "").strip())
    text = re.sub(r"(.{1,4}?)\1{3,}", r"\1", text)
    return tw(text)


def transcribe(wav, asr=None, dialect=None, lang=None):
    """→ [mm:ss] 說話者X：內容（同一人連續說的話合併成一行，最長約 30 秒一段）。"""
    asr = asr or CUR["asr"]
    segs = breeze_segments(wav, asr, dialect, lang) if asr in WHISPER_ASR else funasr_segments(wav)
    # 日文、韓文、英文…不要做簡轉繁（會改到日文漢字）；粵語照樣轉成台灣繁體
    keep = lang in WHISPER_LANG and lang != "yue"
    lines, cur = [], None
    for start, _, spk, text in segs:
        name = spk_name(spk)
        text = text if keep else tw(text)
        if cur and cur["name"] == name and start - cur["start"] < 30:
            sep = "" if re.search(r"[，。！？、,.!?]$", cur["text"]) else "，"
            cur["text"] += (sep if asr in WHISPER_ASR else "") + text
        else:
            cur = {"start": start, "name": name, "text": text}
            lines.append(cur)
    out = []
    for c in lines:
        sec = int(c["start"])
        stamp = f"{sec // 3600}:{sec // 60 % 60:02d}:{sec % 60:02d}" if sec >= 3600 else f"{sec // 60:02d}:{sec % 60:02d}"
        out.append(f"[{stamp}] {c['name']}：{c['text']}")
    return "\n".join(out)


def tw(text):
    """簡體 → 台灣繁體；「臺」統一成「台」。"""
    return S2TW.convert(text).replace("臺", "台")


def chat(system, user, max_tokens=2500):
    messages = [{"role": "system", "content": system}, {"role": "user", "content": user}]
    out, _, _, _ = metered_generate(messages, max_tokens, 0.2, False)
    out = re.sub(r"<think>.*?</think>", "", out, flags=re.S).strip()
    # 有的模型寫成「TITLE : …」「**TITLE:** …」，統一成 App 認得的「TITLE: …」
    out = re.sub(r"(?m)^[*#\s]*(TITLE|SUMMARY|NUTRITION)[*\s]*[:：][*\s]*", r"\1: ", out)
    # 小模型偶爾把「說話者」改寫成別的詞，改回來（App 靠這個找說話者表格）
    return tw(out).replace("語言者", "說話者").replace("發言者", "說話者")


# ---------------- OpenAI 相容 ----------------
OA_MAX_TOKENS = 8192


def llm_tag():
    return LLM_OPTIONS.get(CUR["llm"], {}).get("tag", (CUR["llm"] or "").rsplit("/", 1)[-1].lower())


def oa_messages(raw):
    """OpenAI 的 messages → 模型的對話。content 可以是字串或 [{type: text, text}]；tool 等其他角色當成 user。"""
    out = []
    for m in raw if isinstance(raw, list) else []:
        if not isinstance(m, dict):
            continue
        c = m.get("content", "")
        if isinstance(c, list):
            c = "".join(p.get("text", "") for p in c if isinstance(p, dict) and p.get("type", "text") == "text")
        role = m.get("role", "user")
        out.append({"role": role if role in ("system", "user", "assistant") else "user", "content": str(c or "")})
    return out


def oa_generate(messages, max_tokens, temperature, think, on_text=None, on_usage=lambda *_: None):
    """用目前載入的報告模型回答。on_text(片段) 有給就邊產生邊回呼（串流）。回傳 (全文, prompt tokens, 產生 tokens, finish)。"""
    kind, obj = CUR["llm_obj"]
    parts, n_prompt, n_gen, finish = [], 0, 0, "stop"
    if kind == "gguf":
        if on_text is None:
            result = obj.create_chat_completion(messages=messages, temperature=temperature, max_tokens=max_tokens)
            choice = result["choices"][0]
            counts = result.get("usage") or {}
            n_prompt, n_gen = counts.get("prompt_tokens"), counts.get("completion_tokens")
            if isinstance(n_prompt, int) and isinstance(n_gen, int):
                on_usage(n_prompt, n_gen, "reported")
            text = choice["message"].get("content") or ""
            return text, n_prompt or 0, n_gen or 0, choice.get("finish_reason") or "stop"

        def estimate():
            try:
                output = len(obj.tokenize("".join(parts).encode("utf-8"), add_bos=False))
                prompt = len(obj.tokenize("".join(m["content"] for m in messages).encode("utf-8")))
                on_usage(prompt, output, "estimated")
                return prompt, output
            except Exception:  # noqa: BLE001
                return 0, 0

        stream = obj.create_chat_completion(messages=messages, temperature=temperature, max_tokens=max_tokens, stream=True)
        try:
            for chunk in stream:
                choice = chunk["choices"][0]
                piece = choice.get("delta", {}).get("content") or ""
                if piece:
                    parts.append(piece)
                    on_text(piece)
                if choice.get("finish_reason"):
                    finish = choice["finish_reason"]
        finally:
            if parts:
                n_prompt, n_gen = estimate()
        return "".join(parts), n_prompt, n_gen, finish
    from mlx_lm import stream_generate
    from mlx_lm.sample_utils import make_sampler
    model, tok = obj
    try:   # Qwen3：預設關掉「思考」，要的話 enable_thinking: true
        prompt = tok.apply_chat_template(messages, add_generation_prompt=True, enable_thinking=think, tokenize=False)
    except TypeError:
        prompt = tok.apply_chat_template(messages, add_generation_prompt=True, tokenize=False)
    for r in stream_generate(model, tok, prompt=prompt, max_tokens=max_tokens, sampler=make_sampler(temp=temperature)):
        n_prompt, n_gen = r.prompt_tokens, r.generation_tokens
        on_usage(n_prompt, n_gen, "reported")
        if r.text:
            parts.append(r.text)
            if on_text:
                on_text(r.text)
        if r.finish_reason:
            finish = "length" if r.finish_reason == "length" else "stop"
    text = "".join(parts)
    if not think:
        text = re.sub(r"<think>.*?</think>\s*", "", text, flags=re.S)
    return text, n_prompt, n_gen, finish


def metered_generate(messages, max_tokens, temperature, think, on_text=None, context=None):
    counts = (None, None, "unknown")
    status = "failed"
    model = llm_tag()

    def capture(prompt, output, quality):
        nonlocal counts
        counts = (prompt, output, quality)

    try:
        result = oa_generate(messages, max_tokens, temperature, think, on_text, capture)
        status = "ok"
        return result
    except (BrokenPipeError, ConnectionResetError):
        status = "interrupted"
        raise
    finally:
        try:
            USAGE.record(context or USAGE_CURRENT.get(), model, counts, status)
        except sqlite3.Error:
            log("usage: could not record model usage")


def chunks(text, size):
    out, cur = [], ""
    for line in text.split("\n"):
        if cur and len(cur) + len(line) + 1 > size:
            out.append(cur)
            cur = ""
        cur += ("\n" if cur else "") + line
    if cur:
        out.append(cur)
    return out


# ---------------- 報告語言（照 Android / iOS ReportLang）----------------
# App 送 X-Report-Lang：zh / en / ko。提示詞只有中文一份，換語言時把章節標題、表頭、說話者代號、固定字換掉，最後加一條規則。

REPORT_LANGS = {"zh": ("說話者", "繁體中文（台灣用語）"), "en": ("Speaker ", "English"), "ko": ("화자 ", "한국어")}
_HEADINGS = [
    ("摘要", "Summary", "요약"), ("說話者", "Speakers", "화자"), ("重點", "Key points", "핵심 내용"),
    ("結論 / 決定", "Conclusions / Decisions", "결론 / 결정"), ("待辦事項", "Action items", "할 일"),
    ("待確認 / 後續問題", "Open questions / Follow-ups", "확인 필요 / 후속 질문"), ("討論重點", "Discussion", "논의 내용"),
    ("決議事項", "Decisions", "결정 사항"), ("營養小提醒", "Nutrition tips", "영양 팁"),
    ("假設與待確認", "Assumptions to check", "가정 및 확인 필요"), ("專業重點", "Expert notes", "전문가 관점"),
    ("心智圖大綱", "Mind map outline", "마인드맵 개요"), ("名詞解釋", "Glossary", "용어 설명"), ("複習題", "Review questions", "복습 문제"),
]
_PHRASES = [
    ("說話者 | 名字 | 角色 | 主要觀點", "Speaker | Name | Role | Main points", "화자 | 이름 | 역할 | 주요 의견"),
    ("事項 | 負責人 | 期限", "Item | Owner | Due", "항목 | 담당자 | 기한"),
    ("「未知」", "「Unknown」", "「미상」"), ("「未指定」", "「Unassigned」", "「미지정」"), ("「無」", "「None」", "「없음」"),
    ("「本人」", "「Me」", "「본인」"), ("「（聽不清）」", "「(inaudible)」", "「(잘 안 들림)」"),
    ("「（待確認）」", "「(to confirm)」", "「(확인 필요)」"),
    # 領域專家模式
    ("「## 專業重點」", "「## Expert notes」", "「## 전문가 관점」"), ("「領域：○○」", "「Domain: …」", "「분야: …」"),
    ("「（建議諮詢專業人員）」", "「(consult a professional)」", "「(전문가 상담 권장)」"),
    # 課堂講座
    ("「## 心智圖大綱」", "「## Mind map outline」", "「## 마인드맵 개요」"), ("「## 名詞解釋」", "「## Glossary」", "「## 용어 설명」"),
    ("「## 複習題」", "「## Review questions」", "「## 복습 문제」"), ("「名詞：一句白話解釋」", "「Term: one-line plain explanation」", "「용어: 쉬운 한 줄 설명」"),
    ("「答：」", "「A:」", "「답:」"),
]


# ---------------- 領域專家模式（法律、醫療…）----------------
# 清單跟 App 共用：shared/src/main/assets/report_domains.json（setup.sh 會複製到服務目錄）。
# App 送 X-Domain：auto（自動判斷，一般對話不加）/ off / 領域 id。跟 App 的 ReportDomain 一樣。
def _load_domains():
    here = os.path.dirname(os.path.abspath(__file__))
    for path in (os.path.join(here, "report_domains.json"),
                 os.path.join(here, "..", "shared", "src", "main", "assets", "report_domains.json")):
        try:
            with open(path, encoding="utf-8") as f:
                return json.load(f)
        except (OSError, ValueError):
            continue
    return None


DOMAINS = _load_domains()


def domain_rules(setting):
    t = DOMAINS
    if not t or setting == "off":
        return ""
    ds = t["domains"]
    if setting in ("", None, "auto"):
        focus = "\n".join(f"- {d['name']}：{d['focus']}" + (f"（報告最後加一行：「{d['disclaimer']}」）" if d.get("disclaimer") else "")
                          for d in ds)
        return t["auto"].replace("{names}", "、".join(d["name"] for d in ds)).replace("{focus}", focus)
    d = next((d for d in ds if d["id"] == setting), None)
    if not d:
        return ""
    out = t["common"].replace("【領域專家模式】", f"【領域專家模式：{d['name']}】") + f"\n這個領域要注意的事項：{d['focus']}。"
    if d.get("extra"):
        out += "\n" + d["extra"]
    if d.get("disclaimer"):
        out += f"\n報告最後加一行：「{d['disclaimer']}」"
    return out


# 飲食：這一餐在哪個國家（App 送 X-Food-Country：TW / US / JP / KR …；沒有 = TW），份量依當地習慣估算。跟 App 的 FoodRegion.portionRule 一樣。
FOOD_PORTIONS = {
    "TW": "依台灣常見的份量與做法估算（便當、小吃、麵店、手搖飲、便利商店等）。",
    "US": "這一餐在美國：依美國常見的份量與做法估算（餐廳份量通常較大；漢堡、三明治、沙拉、披薩、咖啡店飲料的 tall/grande/venti、汽水杯型等），單位換算成克（1 cup 約 240 ml、1 oz 約 28 g）。",
    "JP": "這一餐在日本：依日本常見的份量與做法估算（定食、丼飯、拉麵、便利商店便當與飯糰、居酒屋小菜等），食物名稱可以用日文原名並附中文。",
    "KR": "這一餐在韓國：依韓國常見的份量與做法估算（白飯一碗約 210 克、湯鍋、拌飯、韓式烤肉、小菜（반찬）、便利商店餐點等），食物名稱可以用韓文原名並附中文。",
}


# 健康目標（App 送 X-Food-Goal：balanced / lose / muscle / sugar）：營養小提醒照目標講重點。跟 App 的 FoodGoals.adviceRule 一樣。
FOOD_ADVICE = {
    "lose": "使用者的目標是減脂控卡：營養小提醒以熱量、份量、油脂與含糖飲料為重點，提出下一餐可以怎麼少一點熱量但吃得飽。",
    "muscle": "使用者的目標是增肌高蛋白：營養小提醒以這餐蛋白質夠不夠為重點，建議下一餐補什麼蛋白質來源（豆漿、蛋、雞胸、魚、豆腐等）。",
    "sugar": "使用者的目標是控糖穩血糖（適合銀髮族與三高）：營養小提醒特別標出精緻澱粉、含糖飲料與甜點的份量，建議穩定血糖的吃法（先吃菜和蛋白質、換成全穀、無糖）。",
}


def food_system(country, goal=None):
    cc = (country or "TW").upper()[:2]
    rule = FOOD_PORTIONS.get(cc, f"這一餐在國家代碼 {cc} 的地方：依當地常見的份量與做法估算。")
    advice = FOOD_ADVICE.get(goal or "", "給均衡飲食的簡短建議")
    return FOOD_SYSTEM.replace("%PORTION%", rule).replace("%ADVICE%", advice)


def vocab_rule(b64):
    """App 送 X-Vocab（base64、UTF-8、一行一個）：使用者的專有名詞與常見人名。跟 App 的 Vocab.rule 一樣。"""
    if not b64:
        return ""
    try:
        import base64
        words = [w.strip() for w in base64.b64decode(b64).decode("utf-8").split("\n") if w.strip()][:200]
    except Exception:  # noqa: BLE001
        return ""
    if not words:
        return ""
    return "【使用者的專有名詞與常見人名】辨識和整理時，聽到同音或相近的詞，優先用這些寫法：" + "、".join(words) + "。沒出現的不要硬套。"


def with_vocab(prompt, b64):
    rule = vocab_rule(b64)
    if not rule or "## 待辦事項" not in prompt:
        return prompt
    return prompt.rstrip() + "\n\n" + rule


def with_domain(prompt, setting):
    """報告提示詞（有「待辦事項」章節）才加；飲食、分段筆記不加。"""
    rules = domain_rules(setting)
    if not rules or "## 待辦事項" not in prompt or "NUTRITION" in prompt:
        return prompt
    return prompt.rstrip() + "\n\n" + rules


def report_lang(code):
    return code if code in REPORT_LANGS else "zh"


def speaker_code(lang, letter):
    return REPORT_LANGS[report_lang(lang)][0] + letter


def localize(prompt, lang):
    """中文提示詞 → 這個報告語言的格式（zh 原樣回傳）。跟 App 的 ReportLang.localize 一樣。"""
    lang = report_lang(lang)
    if lang == "zh":
        return prompt
    i = 1 if lang == "en" else 2
    p = prompt
    for h in _HEADINGS:
        p = re.sub(r"(?m)^(\s*)## " + re.escape(h[0]) + r"\s*$", lambda m, t=h[i]: m.group(1) + "## " + t, p)
    for ph in _PHRASES:
        p = p.replace(ph[0], ph[i])
    p = re.sub(r"說話者([A-Z?])", lambda m: REPORT_LANGS[lang][0] + m.group(1), p)
    p = p.replace("一律使用繁體中文（台灣用語）。", "")
    name = REPORT_LANGS[lang][1]
    return (p.rstrip() + "\n\n【報告語言（最優先，覆蓋前面所有「繁體中文」的要求）】TITLE、SUMMARY、Markdown 報告（章節標題照上面給的寫法）"
            f"一律用 {name} 撰寫；說話者代號寫成「{speaker_code(lang, 'A')}、{speaker_code(lang, 'B')}…」。逐字稿照錄音原本的語言寫，不要翻譯。"
            f"飲食的 NUTRITION 與 ITEM 行維持原本的欄位格式（欄位名稱與餐別用中文），只有標題、摘要與報告文字用 {name}。")


def process(audio_path, kind, recorded_at, duration, text_input=False, asr=None, dialect=None, rlang="zh", lang=None, domain="auto",
            country=None, goal=None, vocab=None):
    t0 = time.time()
    if text_input:
        with open(audio_path, encoding="utf-8", errors="replace") as f:
            transcript = f.read().strip()
        header = f"這是一份匯入的文字記錄（會議紀錄、逐字稿或筆記，不是錄音），時間：{recorded_at}。"
    else:
        wav = to_wav(audio_path)
        transcript = transcribe(wav, asr, dialect, lang)
        if report_lang(rlang) != "zh":   # 逐字稿的說話者代號跟報告語言一樣（Speaker A / 화자 A）
            transcript = re.sub(r"說話者([A-Z?0-9]+)", lambda m: speaker_code(rlang, m.group(1)), transcript)
        header = f"錄音時間：{recorded_at}，長度約 {duration / 60:.1f} 分鐘。"
        if (asr or CUR["asr"]) in ("hakka", "hakka-nycu"):
            header += (f"這段錄音是客語（{HAKKA_NAMES.get(dialect or 'sixian', '四縣')}腔，可能夾雜國語），逐字稿可能有用字不一的客語漢字或同音字；"
                       "報告請用台灣繁體華語寫，依上下文理解原意，不要自己補沒說過的內容。")
        elif lang in WHISPER_LANG:
            header += (f"這段錄音主要是 {lang} 語言（App 語言代號），逐字稿照原文；報告照報告語言的規定寫，"
                       "依上下文理解原意，不要自己補沒說過的內容。")
        elif (asr or CUR["asr"]) == "breeze":
            header += ("這段錄音有台語（可能國台語夾雜），逐字稿已用華語字寫出，台語詞可能被寫成意思相近或同音的華語字；"
                       "請依上下文理解原意來整理，不要逐字照抄可疑的字，也不要自己補沒說過的內容。")
    t1 = time.time()
    if not transcript.strip():
        report = "TITLE: 沒有聽到內容\nSUMMARY: 這段錄音沒有辨識到說話內容。\n## 摘要\n這段錄音沒有辨識到說話內容。"
    elif kind == "food":
        report = chat(localize(food_system(country, goal), rlang), f"{header}\n\n逐字稿：\n{transcript}", max_tokens=1500)
    elif len(transcript) <= chunk_chars():
        report = chat(localize(with_vocab(with_domain(REPORT_SYSTEM, domain), vocab), rlang), f"{header}\n\n<transcript>\n{transcript}\n</transcript>")
    else:
        # 長錄音：分段做筆記再合併（照 Android LongMeeting 的做法）
        parts = chunks(transcript, chunk_chars())
        notes = []
        for i, p in enumerate(parts):
            log(f"  notes {i + 1}/{len(parts)}")
            notes.append(f"【第 {i + 1} 部分】\n" + chat(localize(NOTES_SYSTEM, rlang), p, max_tokens=1200))
        report = chat(localize(with_vocab(with_domain(REPORT_SYSTEM, domain), vocab), rlang), f"{header}\n以下是長錄音各部分整理好的筆記（不是逐字稿），請整合成一份報告：\n\n" + "\n\n".join(notes))
    t2 = time.time()
    log(f"  asr {t1 - t0:.1f}s, llm {t2 - t1:.1f}s, transcript {len(transcript)} chars")
    return f"{report}\n\n{TRANSCRIPT_MARKER}\n{transcript}"


# ---------------- HTTP ----------------


def save_config():
    with open(CONFIG, "w", encoding="utf-8") as f:
        json.dump(CFG, f, indent=2, ensure_ascii=False)
    os.chmod(CONFIG, 0o600)


def status(dev=None, *, admin=None):
    """[dev] = 發請求的裝置（"main" = 主存取碼）：加上它是不是管理者、現在送的話要排多久。"""
    if admin is None:
        admin = PAIR.is_admin(dev)
    if NON_AI:
        return {"ok": True, "state": "ready", "ai_enabled": False, "jobs": False,
                "talk_stats": True, "talk_activity": True, "ai_usage": USAGE.available,
                "usage_users": USAGE.available, "admin": admin,
                "service_started_at": SERVICE_STARTED_AT}
    with BUSY_LOCK:
        n = BUSY["n"]
    q = JOBS.preview(dev or "main")
    current = CUR.copy()
    return {"ok": True, "asr": ASR_OPTIONS.get(CUR["asr"], {}).get("label", CUR["asr"]),
            "llm": LLM_OPTIONS.get(CUR["llm"], {}).get("label", CUR["llm"]),
            "asr_id": CUR["asr"], "llm_id": CUR["llm"], "model": model_tag(),
            "state": current["state"], "error": current["error"], "busy": n > 0 or q["queue"] > 0,
            "service_started_at": SERVICE_STARTED_AT,
            "models_ready_at": current["ready_at"] if current["state"] == "ready" else None,
            "admin": admin, "jobs": True, "talk_stats": True, "talk_activity": True, "ai_usage": USAGE.available, "usage_users": USAGE.available, "langs": sorted(LANG_ASR), **q}


sys.path.insert(0, HERE)
from pairing import Pairing  # noqa: E402

PAIR = None if IDENTITY else Pairing(CFG, save_config, log)

from jobs import Jobs, QueueFull  # noqa: E402
from usage import CURRENT as USAGE_CURRENT, Usage  # noqa: E402

USAGE = Usage(os.path.join(DATA_DIR, "usage.sqlite3"))


def usage_subject(device):
    try:
        return USAGE.subject(device)
    except sqlite3.Error:
        log("usage: could not read device attribution")
        return "shared" if device == "main" else "device:" + device



def run_job(j, path):
    """佇列裡的一筆：拿 GPU 鎖處理（換模型、OpenAI 相容的請求也用這把鎖，輪流用）。"""
    asr = j.get("asr")
    if asr and asr not in ASR_OPTIONS:
        asr = None
    device = j["dev"]
    subject = j.get("usage_subject", "shared" if device == "main" else "device:" + device)
    scope = USAGE_CURRENT.set((j["id"], "nutrition" if j["kind"] == "food" else "report", device, subject))
    busy(1)
    try:
        with GPU:
            if not CUR["llm_obj"]:
                raise RuntimeError(CUR["error"] or "模型還沒載入")
            tag = model_tag(asr)
            if j.get("text_input"):   # 沒用到語音辨識：代號的辨識部分寫 text
                tag = "local-text|" + tag.split("|", 1)[-1]
            log(f"job {j['id']} {j['kind']}{' text' if j.get('text_input') else ''} {j.get('size', 0) // 1024} KB, "
                f"{float(j.get('duration') or 0):.0f}s, asr={asr or CUR['asr']}")
            text = process(path, j["kind"], j.get("recorded_at", ""), float(j.get("duration") or 0),
                           bool(j.get("text_input")), asr, j.get("dialect"), j.get("report_lang") or "zh", j.get("lang"),
                           j.get("domain") or "auto", j.get("country"), j.get("goal"), j.get("vocab"))
        return {"text": text, "model": tag}
    except Exception as e:  # noqa: BLE001
        log(f"  failed: {e}")
        raise RuntimeError(f"大D的主機處理失敗：{e}") from e
    finally:
        USAGE_CURRENT.reset(scope)
        busy(-1)


JOBS = None if NON_AI else Jobs(os.path.join(DATA_DIR, "jobs"), run_job, log)


def lan_url():
    if NON_AI:
        return CFG.get("public_url") or f"http://localhost:{CFG.get('port', PORT)}"
    try:
        name = subprocess.run(["scutil", "--get", "LocalHostName"], capture_output=True, text=True).stdout.strip()
    except OSError:
        name = ""
    return f"http://{name or 'localhost'}.local:{PORT}"


# 防猜存取碼：同一個來源 IP 錯 10 次就封 1 小時（服務透過固定 IP 對外開放，誰都連得到）
MAX_FAILS = 10
BLOCK_SECONDS = 3600
import shutil  # noqa: E402
import sqlite3  # noqa: E402
from urllib.parse import urlparse  # noqa: E402
import fetchurl  # noqa: E402  從連結抓音訊、翻譯錯誤回報
import push as pushmod  # noqa: E402  來電推播（APNs VoIP／FCM；設定在 push/，沒有就不送）
import talk  # noqa: E402  遠距對話（兩地即時翻譯）的中繼
import account_api  # noqa: E402  帳號服務（M3 骨架：公開註冊／裝置／復原一次性代碼；dylan_accounts 資料層）
import account_calls  # noqa: E402  A26：帳號模式通話（in-memory 狀態機＋signaling）

from talk_outbox import start_worker, worker_config
from talk_presence import from_env as talk_presence_from_env
from talk_store import from_env as talk_store_from_env  # noqa: E402

TALK_CONTACTS_PATH = os.path.join(DATA_DIR, "talk_contacts.json")
TALK_STORE = talk_store_from_env(TALK_CONTACTS_PATH)
CHAT_OUTBOX = worker_config(TALK_STORE) if NON_AI else None
TALK = talk.Rooms(
    contacts_path=TALK_CONTACTS_PATH,
    store=TALK_STORE,
    presence=talk_presence_from_env() if NON_AI else None,
    chat_outbox=CHAT_OUTBOX is not None,
)
ACCOUNT = account_api.AccountStore.from_env()   # 帳號服務（連線設定走環境變數／EnvironmentFile；沒設 → 端點回 503）
CALLS = account_calls.AccountCalls()   # A26：帳號模式通話狀態（不持久化；重啟清空）
TALK.account_lookup = ACCOUNT.contact_for_token   # X-Account-Token 也能認聊天身分（M3 好友＋聊天整合）
TALK.contact_active = ACCOUNT.contact_enabled   # 帳號停用 → 舊聊天憑證也立即失效（M4 管理整合）
TALK.legacy_active = ACCOUNT.legacy_active     # 撤銷全部裝置 → 舊 X-Contact-Token 永久失效（M4 管理整合）
PUSH = pushmod.Push(os.path.join(DATA_DIR, "push"), log=lambda m: print(m, flush=True))


def _send_rings(jobs):
    """來電推播（talk.py 在另一個執行緒叫）：失效的 token 刪掉。"""
    for target, payload in jobs:
        res = PUSH.send(target, payload)
        print(f"push: {target.get('p')}/{target.get('env')} ring {payload.get('room')} → {res}", flush=True)
        if res == "gone":
            TALK.drop_push(target["t"])


TALK.on_ring = _send_rings

# A26：帳號模式來電推播（FCM／APNs；token 不印 log；失效 token 刪掉）
_call_push_jobs = queue.Queue(maxsize=256)


def _send_account_call_push():
    while True:
        target, payload, platform, token = _call_push_jobs.get()
        try:
            res = PUSH.send(target, payload)
            if res == "gone":
                ACCOUNT.drop_account_push_token(platform, token)
        except Exception as e:   # noqa: BLE001
            print(f"account call push: {platform} 失敗：{type(e).__name__}", flush=True)
        finally:
            _call_push_jobs.task_done()


threading.Thread(target=_send_account_call_push, name="account-call-push", daemon=True).start()


def _queue_account_call_push(call):
    """建立通話時對 ringing 成員排來電推播（有登記 call 推播 token 才送）。"""
    ring = [m.get("contact") for m in call.get("members", []) if m.get("state") == "ringing"]
    if not ring:
        return
    try:
        targets = ACCOUNT.account_push_targets(ring)
    except Exception:   # noqa: BLE001
        return
    for t in targets:
        if not t.get("call") or not t.get("token"):
            continue
        if t["platform"] == "fcm":
            payload = {"type": "call", "call_id": call["id"], "from": call.get("from"),
                       "from_name": call.get("from_name", ""),
                       "video": "true" if call.get("video") else "false",
                       "kind": call.get("kind", "dm")}
            if call.get("gid"):
                payload["gid"] = call["gid"]
            target = {"p": "fcm", "t": t["token"], "env": t.get("env", "prod")}
        else:
            payload = {"t": "call", "cid": call["id"], "from": call.get("from"),
                       "name": call.get("from_name", ""), "video": bool(call.get("video"))}
            if call.get("gid"):
                payload["gid"] = call["gid"]
            target = {"p": "apns", "t": t["token"], "env": t.get("env", "prod")}
        try:
            _call_push_jobs.put_nowait((target, payload, t["platform"], t["token"]))
        except queue.Full:
            pass


_chat_push_jobs = queue.Queue(maxsize=256)


def _queue_chat_push(jobs):
    for job in jobs:
        try:
            _chat_push_jobs.put_nowait(job)
        except queue.Full:
            break


def _send_chat_push():
    while True:
        target, payload = _chat_push_jobs.get()
        try:
            if PUSH.send(target, payload) == "gone":
                TALK.drop_push(target["t"])
        finally:
            _chat_push_jobs.task_done()


TALK.on_chat = _queue_chat_push
threading.Thread(target=_send_chat_push, name="chat-push", daemon=True).start()


def _dispatch_outbox(target, payload):
    result = PUSH.send(target, payload)
    if result == "gone":
        TALK.drop_push(target["t"])
    return result


FEEDBACK_PATH = os.path.join(DATA_DIR, "feedback.jsonl")
import stun  # noqa: E402  直連用的 STUN（UDP 3478）
STUN_PORT = int(os.environ.get("DYLAN_STUN_PORT", "3478"))
PUBLIC_STUN_PORT = int(os.environ.get("DYLAN_PUBLIC_STUN_PORT", "0")) if NON_AI else 0
if not 0 <= PUBLIC_STUN_PORT <= 65535:
    raise SystemExit("DYLAN_PUBLIC_STUN_PORT must be between 0 and 65535")
STUN_OK = False


def advertised_stun_port():
    return PUBLIC_STUN_PORT or (STUN_PORT if STUN_OK else 0)


def start_stun():
    """開 STUN（UDP）；連接埠被佔用就不開（直連照樣會試，只是沒有主機的 STUN）。"""
    global STUN_OK
    if NON_AI and os.environ.get("DYLAN_ENABLE_STUN") != "1":
        return
    STUN_OK = stun.StunServer(port=STUN_PORT, host=STUN_BIND_HOST).start()
    log(f"stun on udp :{STUN_PORT}" if STUN_OK else f"stun: udp {STUN_PORT} busy, direct calls use host candidates only")   # App 送來的翻譯錯誤回報（只存在這台主機）

FAILS = {}   # ip → [錯幾次, 封到何時]
FAILS_LOCK = threading.Lock()


class Handler(BaseHTTPRequestHandler):
    timeout = 120   # 連上來卻不送資料的連線 2 分鐘後斷掉，不會一直佔著

    def _bytes(self, code, data, content_type, headers=None):
        """二進位回應（貼圖 PNG）。"""
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(data)))
        for key, value in (headers or {}).items():
            self.send_header(key, value)
        self.end_headers()
        try:
            self.wfile.write(data)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def _file(self, code, path, content_type, headers=None):
        """把檔案串流回應（照片／影片原檔可能 50MB，不整檔讀進記憶體）。"""
        try:
            size = os.path.getsize(path)
            handle = open(path, "rb")
        except OSError:
            return self._json(404, {"error": "找不到這個媒體"})
        with handle:
            self.send_response(code)
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(size))
            for key, value in (headers or {}).items():
                self.send_header(key, value)
            self.end_headers()
            try:
                while True:
                    chunk = handle.read(256 * 1024)
                    if not chunk:
                        break
                    self.wfile.write(chunk)
            except OSError:
                pass

    def _body_large(self, max_bytes):
        """大 body 讀取（貼圖包上傳用；_body 上限 10KB）。"""
        n = int(self.headers.get("Content-Length", "0") or 0)
        if n <= 0 or n > max_bytes:
            raise ValueError("too big")
        return json.loads(self.rfile.read(n).decode("utf-8"))

    def _sticker_generate_unavailable(self):
        """A13：伺服器貼圖生成未開放 → 501（App 自動跳自備金鑰）；token 無效仍 401。"""
        try:
            ACCOUNT.friends(self.headers.get("X-Account-Token", ""))
        except account_api.AccountError as e:
            return self._account_error(e)
        return self._json(501, {"error": "伺服器貼圖生成尚未開放，請使用自備金鑰", "remaining": 0},
                          no_store=True)

    def _account_error(self, e, *, no_store=False):
        """帳號服務錯誤 → JSON；429 若有限流等待秒數一併回 retry_after（A10）。"""
        body = {"error": str(e)}
        if getattr(e, "retry_after", None):
            body["retry_after"] = int(e.retry_after)
        return self._json(e.code, body, no_store=no_store)

    def _json(self, code, obj, *, no_store=False):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        if no_store:
            self.send_header("Cache-Control", "no-store")
        self.end_headers()
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            pass   # 用戶端長輪詢／presence 已斷線：不記 Traceback

    def _quick_asr(self):
        """即時翻譯的一句話辨識（台語）：不排隊、不分說話者。"""
        if not self._authorized():
            return
        lang = (self.headers.get("X-Lang", "") or "nan").strip().lower()
        if lang not in QUICK_LANGS:
            return self._json(400, {"error": "這個語言不能即時辨識"})
        n = int(self.headers.get("Content-Length", "0") or 0)
        if n <= 44 or n > QUICK_MAX_BYTES:
            return self._json(400, {"error": "音檔太短或太長（最多 30 秒）"})
        data = self.rfile.read(n)
        if not quick_ready(lang):
            return self._json(503, {"error": "大D的主機的台語模型還沒準備好"})
        import tempfile
        t0 = time.time()
        with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as f:
            f.write(data)
            path = f.name
        try:
            text = quick_asr(path, lang)
        except Exception as e:   # noqa: BLE001
            return self._json(500, {"error": f"辨識失敗：{e}"})
        finally:
            try:
                os.remove(path)
            except OSError:
                pass
        return self._json(200, {"text": text, "ms": int((time.time() - t0) * 1000)})

    def _client_ip(self):
        peer = self.client_address[0]
        if peer == TRUSTED_PROXY:
            forwarded = self.headers.get_all("X-Dylan-Client-IP", [])
            if len(forwarded) == 1:
                try:
                    return str(ipaddress.ip_address(forwarded[0]))
                except ValueError:
                    pass
        return peer

    def _authorized(self, *, inventory=False):
        ip = self._client_ip()
        if IDENTITY:
            try:
                self.remote_identity = IDENTITY.resolve(
                    self.headers.get("Authorization", ""), ip, inventory=inventory
                )
            except IdentityError as exc:
                error = {401: "存取碼不對", 429: "存取碼錯太多次，請一小時後再試",
                         503: "目前無法向配對主機驗證身分"}
                self._json(exc.status, {"error": error[exc.status]}, no_store=True)
                return False
            self.device_id = self.remote_identity["device"]
            return True
        now = time.time()
        with FAILS_LOCK:
            rec = FAILS.get(ip)
            if rec and rec[1] > now:
                blocked = True
            else:
                blocked = False
                if rec and rec[1] and rec[1] <= now:
                    FAILS.pop(ip, None)   # 封鎖時間過了，重新計算
        if blocked:
            self._json(429, {"error": "存取碼錯太多次，請一小時後再試"})
            return False
        # 主存取碼或配對過的裝置存取碼（固定時間比對：不能從回應快慢猜出存取碼）
        ok, dev = PAIR.check(self.headers.get("Authorization", ""))
        if ok:
            self.device_id = dev
            with FAILS_LOCK:
                FAILS.pop(ip, None)
            return True
        with FAILS_LOCK:
            rec = FAILS.setdefault(ip, [0, 0])
            rec[0] += 1
            if rec[0] >= MAX_FAILS:
                rec[1] = now + BLOCK_SECONDS
                log(f"blocked {ip} for {BLOCK_SECONDS // 60} min after {rec[0]} wrong codes")
        self._json(401, {"error": "存取碼不對"})
        return False

    def _body(self):
        n = int(self.headers.get("Content-Length", "0") or 0)
        if n > 10_000:
            raise ValueError("too big")
        return json.loads(self.rfile.read(n) or b"{}")

    def _dev(self):
        return getattr(self, "device_id", None)

    def _fetch_url(self):
        """從連結抓音訊（yt-dlp），整個檔案回傳給 App 匯入。"""
        try:
            url = str(self._body().get("url", ""))
        except ValueError:
            return self._json(400, {"error": "格式不對"})
        log(f"fetch_url {urlparse(url).netloc}")
        busy(1)
        try:
            path, title, mime, tmp = fetchurl.fetch(url)
        except ValueError as e:
            return self._json(400, {"error": str(e)})
        except FileNotFoundError as e:
            return self._json(501, {"error": str(e)})
        except RuntimeError as e:
            return self._json(422, {"error": str(e)})
        finally:
            busy(-1)
        try:
            size = os.path.getsize(path)
            self.send_response(200)
            self.send_header("Content-Type", mime)
            self.send_header("Content-Length", str(size))
            self.send_header("X-Title", fetchurl.title_header(title))
            self.end_headers()
            with open(path, "rb") as f:
                shutil.copyfileobj(f, self.wfile, 256 * 1024)
        except (ConnectionError, OSError) as e:
            log(f"  fetch_url send failed: {e}")
        finally:
            shutil.rmtree(tmp, ignore_errors=True)

    def _is_admin(self):
        return self.remote_identity["admin"] if IDENTITY else PAIR.is_admin(self._dev())

    def _devices(self):
        return self.remote_identity["devices"] if IDENTITY else PAIR.devices(self._dev())

    def _s1_owned(self, path):
        return IDENTITY and (
            path in ("/join", "/pair", "/v1/pair", "/v1/password", "/v1/talk")
            or path.startswith(("/v1/talk/", "/v1/devices/"))
        )

    def _s1_only(self):
        self._json(503, {"error": "這項服務由 S1 提供，請使用正式入口"}, no_store=True)

    def _admin_only(self):
        """只有管理者能做的事（換模型、改配對密碼、管別台裝置）。不是 → 回 403。"""
        if self._is_admin():
            return True
        self._json(403, {"error": "只有大D的主機的管理者可以做這件事"})
        return False

    def _upload(self):
        """/v1/jobs、/v1/process 共用：讀標頭 → (參數, 錯誤訊息)。body 還沒讀。"""
        try:
            length = int(self.headers.get("Content-Length", "0") or 0)
        except ValueError:
            length = 0
        if length <= 0 or length > 1_000_000_000:
            return None, "沒有錄音檔或檔案太大"
        asr = lang_asr(self.headers.get("X-Lang", ""))   # None → 設定頁選的
        if asr and asr not in ASR_OPTIONS:
            asr = None
        dialect = self.headers.get("X-Dialect", "")   # 客語腔調：sixian / hailu / dapu / raoping / zhaoan / nansixian
        try:
            duration = float(self.headers.get("X-Duration", "0") or 0)
        except ValueError:
            duration = 0.0
        kind = self.headers.get("X-Kind", "meeting")
        return {"size": length, "kind": kind if kind in ("meeting", "food") else "meeting",
                "text_input": self.headers.get("X-Input", "") == "text",
                "recorded_at": self.headers.get("X-Recorded-At", "")[:40], "duration": duration,
                "asr": asr, "dialect": dialect if dialect in HAKKA_DIALECTS else None,
                "report_lang": report_lang(self.headers.get("X-Report-Lang", "")),
                "lang": (self.headers.get("X-Lang", "") or "")[:8] or None,
                "domain": (self.headers.get("X-Domain", "") or "auto")[:24],
                "country": (self.headers.get("X-Food-Country", "") or "")[:2].upper() or None,
                "goal": (self.headers.get("X-Food-Goal", "") or "")[:12] or None,
                "vocab": (self.headers.get("X-Vocab", "") or "")[:6000] or None}, None

    def _receive(self, params):
        """把上傳的內容寫進佇列（JOBS.submit）。"""
        def write(path):
            left = params["size"]
            with open(path, "wb") as f:
                while left > 0:
                    buf = self.rfile.read(min(1 << 20, left))
                    if not buf:
                        raise ConnectionError("上傳中斷")
                    f.write(buf)
                    left -= len(buf)
        device = self._dev() or "main"
        params["usage_subject"] = usage_subject(device)
        return JOBS.submit(device, params, write)

    def _jobs_post(self):
        params, err = self._upload()
        if err:
            return self._json(400, {"error": err})
        try:
            j = self._receive(params)
        except QueueFull as e:
            return self._json(503, {"error": str(e)})
        except (ConnectionError, OSError) as e:
            log(f"  upload failed: {e}")
            return
        self._json(202, JOBS.view(j))

    def _job_id(self):
        return self.path.split("?")[0][len("/v1/jobs/"):]

    def _local_only(self):
        """配對頁只給區網 / 本機：從外面（經路由器轉埠）看不到 QR 碼。"""
        try:
            ip = ipaddress.ip_address(self.client_address[0])
        except ValueError:
            return False
        return ip.is_private or ip.is_loopback

    # ---------- 遠距對話（talk.py）：房間存取碼放在 X-Talk-Token，不是主機的存取碼 ----------
    def _contact_token(self):
        """聊天身分憑證：X-Contact-Token（舊通話身分）或 X-Account-Token（帳號裝置憑證，M3 整合）。"""
        t = self.headers.get("X-Contact-Token", "")
        return t or self.headers.get("X-Account-Token", "")

    def _install_id(self):
        """用戶端安裝 ID（X-Dylan-Install-ID）——只用於每裝置速率限制，不是身分憑證。

        空／格式不對 → 回 ""（該裝置限制略過，來源 IP 限制仍是主閘門）。8–64 字元 [A-Za-z0-9._:-]。
        """
        raw = self.headers.get("X-Dylan-Install-ID", "").strip()
        if 8 <= len(raw) <= 64 and all(c.isalnum() or c in "._:-" for c in raw):
            return raw
        return ""

    def _talk_room(self):
        parts = self.path.split("?")[0].strip("/").split("/")   # v1 talk <room> [msg]
        return parts[2] if len(parts) >= 3 else ""

    def _talk(self, fn, *, no_store=False):
        try:
            res = fn()
            if isinstance(res, dict) and "room" in res and advertised_stun_port():
                res["stun_port"] = advertised_stun_port()   # 直連用：App 拿主機的位址＋這個連接埠問 STUN
            return self._json(200, res, no_store=no_store)
        except talk.TalkError as e:
            return self._json(e.code, {"error": str(e)})
        except (ValueError, TypeError):
            return self._json(400, {"error": "格式不對"})

    def _talk_link(self, res):
        import urllib.parse
        res["link"] = "dylan://talk?" + urllib.parse.urlencode({
            "url": CFG.get("public_url") or lan_url(), "lan": lan_url(), "room": res["room"], "code": res["code"]})
        return res

    def _acct_identity(self):
        token = self.headers.get("X-Account-Token", "")
        identity = ACCOUNT.friends(token)
        return token, identity

    def _call_error(self, e, label="帳號通話失敗"):
        if isinstance(e, account_api.AccountError):
            log(f"  {label} {e.code}: {getattr(e, 'log', '') or str(e)}")
            return self._account_error(e)
        return self._json(e.code, {"error": str(e)})

    def _call_log_sync(self):
        """A30：把通話狀態機已定案的列寫進 call_log（missed lazy、掛斷等）。失敗不影響通話。"""
        try:
            rows = CALLS.log_rows()
            if rows:
                ACCOUNT.sync_call_log(rows)
        except Exception as e:
            log(f"  通話紀錄同步失敗：{type(e).__name__}")

    def _account_ice(self, contact):
        """A26：ICE 設定（STUN 用主機 STUN；有 TURN 環境變數就用短效 HMAC 憑證，不印密鑰）。"""
        import base64 as _b64
        import hashlib as _hl
        import hmac as _hm
        servers = []
        ttl = 3600
        # S1 的 dylan-s1-turn（coturn）常駐提供 STUN UDP 3478；主服務不一定自己開 STUN，
        # 所以預設仍公告 STUN（可用 DYLAN_PUBLIC_STUN_PORT 覆寫埠；DYLAN_ICE_STUN=0 可關）。
        port = advertised_stun_port() or 3478
        if os.environ.get("DYLAN_ICE_STUN", "") != "0":
            host = os.environ.get("DYLAN_PUBLIC_HOST") or "chat.bluemagpie.app"
            servers.append({"urls": [f"stun:{host}:{port}"]})
        turn_url = os.environ.get("DYLAN_CHAT_TURN_URL", "")
        turn_secret = os.environ.get("DYLAN_CHAT_TURN_SECRET", "")
        if turn_url and turn_secret and re.fullmatch(
                r"turns?:[a-zA-Z0-9.-]+:[0-9]{1,5}(?:\?transport=(?:udp|tcp))?", turn_url):
            expires = (int(time.time()) // 600 + 2) * 600
            username = f"{expires}:{contact}"
            password = _b64.b64encode(_hm.new(turn_secret.encode(), username.encode(), _hl.sha1).digest()).decode("ascii")
            servers.append({"urls": [turn_url], "username": username, "credential": password})
            ttl = max(60, expires - int(time.time()))
        return {"ice_servers": servers, "ttl_sec": ttl}

    def _invite_page(self, token):
        """A25：公開好友邀請落地頁（https://chat.bluemagpie.app/invite/<token>）。"""
        import html as _html
        try:
            info = ACCOUNT.friend_token_preview(token)
        except account_api.AccountError:
            info = None
        if not info:
            title, body = "邀請連結無效", "找不到這個邀請，請對方重新產生 QR 或連結。"
        elif info["status"] == "ok":
            who = info["name"] or "朋友"
            title = f"{who} 邀請你加入大D"
            body = "打開大D App，到「加好友」掃描或貼上邀請即可成為好友。"
        elif info["status"] == "paused":
            title, body = "對方已暫停讓人加好友", "請稍後再試，或請對方重新開啟 QR。"
        elif info["status"] == "expired":
            title, body = "這個邀請已過期", "請對方重新產生 QR 或邀請連結。"
        else:
            title, body = "這是你自己的邀請", "把這個 QR 或連結分享給朋友，對方就能加你。"
        page = ("<!doctype html><html lang=\"zh-Hant\"><head><meta charset=\"utf-8\">"
                "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                "<title>" + _html.escape(title) + "｜大D</title>"
                "<style>body{font-family:-apple-system,'Noto Sans TC',sans-serif;background:#f6f3ec;color:#1d2b3a;"
                "margin:0;display:flex;min-height:100vh;align-items:center;justify-content:center}"
                "main{max-width:420px;margin:24px;padding:28px;background:#fff;border-radius:18px;"
                "box-shadow:0 8px 30px rgba(0,0,0,.08)}h1{font-size:22px;margin:0 0 12px}"
                "p{font-size:16px;line-height:1.6;margin:0;color:#51606f}</style></head><body><main>"
                "<h1>" + _html.escape(title) + "</h1><p>" + _html.escape(body) + "</p></main></body></html>")
        data = page.encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'")
        self.end_headers()
        try:
            self.wfile.write(data)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def _group_get(self):
        """GET /v1/talk/groups（我的群組）、/v1/talk/groups/<gid>?after=N&wait=25（長輪詢新訊息）。"""
        import urllib.parse
        u = urllib.parse.urlparse(self.path)
        parts = u.path.strip("/").split("/")   # v1 talk groups [gid]
        ct = self._contact_token()
        if len(parts) == 3:
            return self._talk(lambda: TALK.list_groups(ct))
        if len(parts) == 5 and parts[4] == "keys":
            return self._talk(lambda: TALK.group_keys(ct, parts[3]), no_store=True)
        if len(parts) == 5 and parts[4] == "direct":
            wants_relay = urllib.parse.parse_qs(u.query).get("relay") == ["1"]
            return self._talk(lambda: {
                **TALK.group_direct_poll(ct, parts[3],
                    os.environ.get("DYLAN_CHAT_TURN_URL") if wants_relay else None,
                    os.environ.get("DYLAN_CHAT_TURN_SECRET") if wants_relay else None),
                "stun_port": advertised_stun_port(),
            }, no_store=wants_relay)
        if len(parts) == 5 and parts[3] == "join":
            return self._talk(lambda: TALK.group_preview(ct, parts[4]), no_store=True)
        if len(parts) == 5 and parts[4] == "events":
            return self._talk(lambda: TALK.group_events_list(ct, parts[3]), no_store=True)
        if len(parts) == 6 and parts[4] == "events":
            return self._talk(lambda: TALK.group_event_get(ct, parts[3], parts[5]), no_store=True)
        if len(parts) == 7 and parts[4] == "events" and parts[6] == "deep":
            return self._talk(lambda: TALK.group_event_deep_get(ct, parts[3], parts[5]), no_store=True)
        if len(parts) == 5 and parts[4] == "board":
            # A34：群組佈告欄貼文
            return self._talk(lambda: TALK.group_board(ct, parts[3]), no_store=True)
        if len(parts) == 6 and parts[4] == "deep" and parts[5] == "safety":
            want_week = urllib.parse.parse_qs(u.query).get("week") == ["1"]
            return self._talk(lambda: TALK.group_deep_safety_get(ct, parts[3], week=want_week), no_store=True)
        if len(parts) in (6, 7) and parts[4] == "media":
            # A19：群組媒體原檔／縮圖（限群組成員；吃 X-Account-Token）
            token = self.headers.get("X-Account-Token", "")
            try:
                identity = ACCOUNT.friends(token)
            except account_api.AccountError as e:
                log(f"  群組媒體讀取失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
            try:
                TALK.group_is_member(identity["contact"], parts[3])
                thumb = len(parts) == 7 and parts[6] == "thumb"
                if len(parts) == 7 and not thumb:
                    return self._json(404, {"error": "not found"})
                fpath, mime = ACCOUNT.get_group_media_file(token, parts[3], parts[5], thumb=thumb)
                return self._file(200, fpath, mime, {"Cache-Control": "private, max-age=3600"})
            except talk.TalkError as e:
                return self._json(e.code, {"error": str(e)})
            except account_api.AccountError as e:
                log(f"  群組媒體讀取失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        q = urllib.parse.parse_qs(u.query)
        return self._talk(lambda: TALK.group_poll(ct, parts[3], int((q.get("after") or ["0"])[0]), float((q.get("wait") or ["0"])[0])))

    def _group_post(self):
        """POST /v1/talk/groups（建立）、/v1/talk/groups/<gid>/{msg,add,leave,rename,settings,call,media,events/...}。"""
        parts = self.path.split("?")[0].strip("/").split("/")
        ct = self._contact_token()
        is_large = len(parts) == 5 and parts[4] == "media" and parts[3] not in ("join", "preview")
        try:
            b = self._body_large(account_api.DM_MEDIA_MAX_BODY) if is_large else self._body()
        except (ValueError, AttributeError):
            if len(parts) == 5 and parts[4] in ("archive", "unarchive"):
                b = {}
            elif len(parts) == 9 and parts[6] == "polls" and parts[8] == "close":
                b = {}
            else:
                return self._json(400, {"error": "格式不對"})
        if not isinstance(b, dict):
            return self._json(400, {"error": "格式不對"})
        if len(parts) == 4 and parts[3] == "dm":   # POST /v1/talk/groups/dm {to}：一對一聊天室
            return self._talk(lambda: TALK.open_dm(ct, b.get("to")))
        if len(parts) == 4 and parts[3] == "preview":
            return self._talk(lambda: TALK.group_preview(ct, b.get("code")), no_store=True)
        if len(parts) == 4 and parts[3] == "join":
            return self._talk(lambda: TALK.group_join(ct, b.get("code")), no_store=True)
        if len(parts) == 3:
            return self._talk(lambda: TALK.create_group(ct, b.get("name"), b.get("members") or [],
                                                        kind=b.get("kind"), extra=b))
        gid, act = parts[3], (parts[4] if len(parts) > 4 else "")
        if len(parts) == 5 and act == "media":
            # A19：群組媒體上傳（同 A14 格式；限群組成員，吃 X-Account-Token）
            token = self.headers.get("X-Account-Token", "")
            try:
                identity = ACCOUNT.friends(token)
            except account_api.AccountError as e:
                log(f"  群組媒體上傳失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
            try:
                TALK.group_writable(identity["contact"], gid)
                return self._json(200, ACCOUNT.create_group_media(token, gid, b), no_store=True)
            except talk.TalkError as e:
                return self._json(e.code, {"error": str(e)})
            except account_api.AccountError as e:
                log(f"  群組媒體上傳失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e, no_store=True)
        if len(parts) == 5 and act == "board":
            # A34：發佈欄貼文（可帶 A19 群組照片 media_id；熱量只在 public_nutrition 公開）
            token = self.headers.get("X-Account-Token", "")
            info = None
            if b.get("media_id"):
                try:
                    identity = ACCOUNT.friends(token)
                except account_api.AccountError as e:
                    log(f"  佈告欄媒體驗證失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                    return self._account_error(e)
                try:
                    TALK.group_is_member(identity["contact"], gid)
                    info = ACCOUNT.group_media_check(token, gid, b.get("media_id"), "photo")
                except talk.TalkError as e:
                    return self._json(e.code, {"error": str(e)})
                except account_api.AccountError as e:
                    log(f"  佈告欄媒體驗證失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                    return self._account_error(e)
            return self._talk(lambda: TALK.group_board_post(ct, gid, b, media_info=info), no_store=True)
        if len(parts) == 5 and act == "appointments":
            # A33：家庭平安回診／重要日期
            return self._talk(lambda: TALK.group_safety_appointments(ct, gid, b), no_store=True)
        if len(parts) >= 5 and act == "events":
            if len(parts) == 5:
                return self._talk(lambda: TALK.group_events_create(ct, gid, b), no_store=True)
            # A32：登山私下提醒 ack（…/deep/hiking/nudge/<id>/ack）
            if len(parts) == 11 and parts[6] == "deep" and parts[7] == "hiking" and parts[8] == "nudge" and parts[10] == "ack":
                return self._talk(lambda: TALK.group_hiking_nudge_ack(ct, gid, parts[5], parts[9]), no_store=True)
            if len(parts) == 7:
                eid, action = parts[5], parts[6]
                if action == "polls":
                    return self._talk(lambda: TALK.group_event_poll_create(ct, gid, eid, b), no_store=True)
                if action == "gps_share":
                    return self._talk(lambda: TALK.group_event_gps_share(ct, gid, eid, b), no_store=True)
                if action == "photos":
                    token = self.headers.get("X-Account-Token", "")
                    try:
                        identity = ACCOUNT.friends(token)
                    except account_api.AccountError as e:
                        log(f"  活動照片打卡失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                        return self._account_error(e)
                    try:
                        TALK.group_writable(identity["contact"], gid)
                        mid = b.get("media_id")
                        if not isinstance(mid, str) or not mid:
                            return self._json(400, {"error": "找不到這個媒體"})
                        info = ACCOUNT.group_media_check(token, gid, mid, "photo")
                        return self._json(200, TALK.group_event_photo_add(
                            ct, gid, eid, mid, info, b.get("caption")), no_store=True)
                    except talk.TalkError as e:
                        return self._json(e.code, {"error": str(e)})
                    except account_api.AccountError as e:
                        log(f"  活動照片打卡失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                        return self._account_error(e)
                if action == "rsvp":
                    return self._talk(lambda: TALK.group_event_rsvp_new(ct, gid, eid, b), no_store=True)
                if action in ("reschedule", "cancel", "duplicate", "archive"):
                    return self._talk(lambda: TALK.group_event_action(ct, gid, eid, action, b), no_store=True)
            if len(parts) == 9 and parts[6] == "polls":
                eid, pid, action = parts[5], parts[7], parts[8]
                if action == "vote":
                    return self._talk(lambda: TALK.group_event_poll_vote(ct, gid, eid, pid, b), no_store=True)
                if action == "close":
                    return self._talk(lambda: TALK.group_event_poll_close(ct, gid, eid, pid, b), no_store=True)
            if len(parts) == 8 and parts[6] == "fee" and parts[7] == "pay":
                return self._talk(lambda: TALK.group_event_fee_pay(ct, gid, parts[5], b), no_store=True)
            if len(parts) in (9, 10) and parts[6] == "deep":
                eid, module, action = parts[5], parts[7], "/".join(parts[8:])
                if module == "hiking" and action == "nudge" and len(parts) == 9:
                    return self._talk(lambda: TALK.group_hiking_nudge(ct, gid, eid, b), no_store=True)
                if module == "hiking" and action == "broadcast" and len(parts) == 9:
                    token = self.headers.get("X-Account-Token", "")
                    try:
                        identity = ACCOUNT.friends(token)
                    except account_api.AccountError as e:
                        log(f"  登山廣播失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                        return self._account_error(e)
                    try:
                        TALK.group_writable(identity["contact"], gid)
                        mid = b.get("media_id")
                        if not isinstance(mid, str) or not mid:
                            return self._json(400, {"error": "找不到這個媒體"})
                        info = ACCOUNT.group_media_check(token, gid, mid, "voice")
                        return self._json(200, TALK.group_event_deep_action(
                            ct, gid, eid, "hiking", "broadcast", b, media_info=info), no_store=True)
                    except talk.TalkError as e:
                        return self._json(e.code, {"error": str(e)})
                    except account_api.AccountError as e:
                        log(f"  登山廣播失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                        return self._account_error(e)
                if module == "dinner" and action == "checkin":
                    token = self.headers.get("X-Account-Token", "")
                    try:
                        identity = ACCOUNT.friends(token)
                    except account_api.AccountError as e:
                        log(f"  聚餐打卡失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                        return self._account_error(e)
                    try:
                        TALK.group_writable(identity["contact"], gid)
                        mid = b.get("media_id")
                        if not isinstance(mid, str) or not mid:
                            return self._json(400, {"error": "找不到這個媒體"})
                        info = ACCOUNT.group_media_check(token, gid, mid, "photo")
                        return self._json(200, TALK.group_event_deep_action(
                            ct, gid, eid, module, action, b, media_info=info), no_store=True)
                    except talk.TalkError as e:
                        return self._json(e.code, {"error": str(e)})
                    except account_api.AccountError as e:
                        log(f"  聚餐打卡失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                        return self._account_error(e)
                return self._talk(lambda: TALK.group_event_deep_action(ct, gid, eid, module, action, b), no_store=True)
            return self._json(404, {"error": "not found"})
        if act == "msg":
            token = self.headers.get("X-Account-Token", "")
            if b.get("kind") in ("photo", "video") and b.get("media_id"):
                try:
                    identity = ACCOUNT.friends(token)
                except account_api.AccountError as e:
                    log(f"  群組媒體訊息失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                    return self._account_error(e)
                try:
                    TALK.group_is_member(identity["contact"], gid)
                    info = ACCOUNT.group_media_check(token, gid, b.get("media_id"), b.get("kind"))
                except talk.TalkError as e:
                    return self._json(e.code, {"error": str(e)})
                except account_api.AccountError as e:
                    log(f"  群組媒體訊息失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                    return self._account_error(e)
                dur = b.get("dur")
                if b.get("kind") == "video":
                    if isinstance(dur, bool) or not isinstance(dur, (int, float)) or dur < 0 or dur > 3600:
                        return self._json(400, {"error": "影片長度不對"})
                else:
                    dur = None
                b = {**b, "media_id": info["media_id"], "width": info.get("width"),
                     "height": info.get("height"), "dur": dur, "thumb": info["has_thumb"]}
            if b.get("kind") == "sticker":
                pack, sticker = b.get("pack"), b.get("sticker")
                if not pack and isinstance(sticker, str) and "/" in sticker:
                    pack, sticker = sticker.split("/", 1)
                if pack:
                    try:
                        pack, sticker = ACCOUNT.sticker_send_check(token, str(pack), str(sticker))
                    except account_api.AccountError as e:
                        log(f"  群組貼圖訊息失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                        return self._account_error(e)
                    b = {**b, "pack": pack, "sticker": sticker}
        if len(parts) == 7 and parts[4] == "deep" and parts[5] == "safety" and parts[6] == "report":
            return self._talk(lambda: TALK.group_deep_safety_report(ct, gid, b), no_store=True)
        fn = {"msg": lambda: TALK.group_post(ct, gid, b),
              "recall": lambda: TALK.group_recall(ct, gid, b),
              "react": lambda: TALK.group_react(ct, gid, b),
              "read": lambda: TALK.group_read(ct, gid, b),
              "direct": lambda: TALK.group_direct_signal(ct, gid, b),
              "photo-status": lambda: TALK.group_photo_status(ct, gid, b),
              "photo-request": lambda: TALK.group_photo_request(ct, gid, b),
              "photo-wake": lambda: TALK.group_photo_wake(ct, gid, b),
              "relay-ack": lambda: TALK.group_relay_ack(ct, gid, b),
              "location-slot": lambda: TALK.group_location_slot(ct, gid, b.get("active")),
              "add": lambda: TALK.group_add(ct, gid, b.get("members") or []),
              "leave": lambda: TALK.group_leave(ct, gid, b),
              "transfer": lambda: TALK.group_transfer(ct, gid, b),
              "dissolve": lambda: TALK.group_dissolve(ct, gid, b),
              "rename": lambda: TALK.group_rename(ct, gid, b.get("name"), extra=b),
              "settings": lambda: TALK.group_settings(ct, gid, b),
              "archive": lambda: TALK.group_archive(ct, gid, True),
              "unarchive": lambda: TALK.group_archive(ct, gid, False),
              "remove": lambda: TALK.group_remove(ct, gid, b.get("member")),
              "accept": lambda: TALK.group_answer(ct, gid, True),
              "decline": lambda: TALK.group_answer(ct, gid, False),
              "call": lambda: TALK.group_call(ct, gid, b.get("name"), b.get("lang")),
              "event": lambda: TALK.group_event_create(ct, gid, b),
              "rsvp": lambda: TALK.group_event_rsvp(ct, gid, b)}.get(act)
        if not fn:
            return self._json(404, {"error": "not found"})
        return self._talk(fn)

    def _usage(self, path, query):
        if not self._authorized(inventory=path == "/v1/usage/users") or not self._admin_only():
            return
        if not USAGE.available:
            return self._json(503, {"error": "用量資料庫不可用"})
        try:
            if path == "/v1/usage/directory":
                result = USAGE.directory()
            elif path == "/v1/usage/detail":
                result = USAGE.detail(query.get("operation", [""])[0])
            elif path == "/v1/usage/users":
                result = USAGE.users(
                    int(query.get("start", ["0"])[0]), int(query.get("end", ["0"])[0]),
                    self._devices(),
                    self.remote_identity["contacts"] if IDENTITY else TALK.admin_activity(people=True),
                )
            else:
                result = USAGE.summary(
                    int(query.get("start", ["0"])[0]), int(query.get("end", ["0"])[0]),
                    query.get("subject", [None])[0], query.get("feature", [None])[0],
                    int(query.get("page", ["0"])[0]), query.get("totals", ["0"])[0] == "1",
                )
            return self._json(200, result)
        except ValueError as e:
            return self._json(400, {"error": str(e)})
        except sqlite3.Error:
            return self._json(503, {"error": "用量資料庫不可用"})

    def _ai_unavailable(self):
        if self._authorized():
            self._json(503, {"error": "這項服務請使用 Mac 的正式入口"}, no_store=True)

    def do_GET(self):
        path = self.path.partition("?")[0]
        if path.startswith("/invite/"):
            return self._invite_page(path[len("/invite/"):])
        if NON_AI and path in ("/internal/v1/identity", "/internal/v1/inventory"):
            if self.client_address[0] != TRUSTED_PROXY:
                return self._json(404, {"error": "not found"})
            if not self._authorized():
                return
            admin = self._is_admin()
            result = {"device": self._dev(), "admin": admin}
            if path == "/internal/v1/inventory":
                result.update(devices=self._devices(), password_set=PAIR.has_password,
                              contacts=TALK.admin_activity(people=True) if admin else [])
            return self._json(200, result, no_store=True)
        if self._s1_owned(path):
            return self._s1_only()
        if NON_AI and (path in ("/v1/asr", "/v1/models", "/v1/jobs") or path.startswith("/v1/jobs/")):
            return self._ai_unavailable()
        if self.path == "/v1/asr":
            if not self._authorized():
                return
            return self._json(200, {"langs": sorted(QUICK_LANGS), "ready": quick_ready("nan")})
        if self.path.startswith("/v1/usage"):
            from urllib.parse import parse_qs, urlsplit
            parsed = urlsplit(self.path)
            if parsed.path in ("/v1/usage", "/v1/usage/directory", "/v1/usage/detail", "/v1/usage/users"):
                return self._usage(parsed.path, parse_qs(parsed.query))
        if self.path == "/v1/talk/activity":
            if not self._authorized() or not self._admin_only():
                return
            return self._json(200, TALK.admin_activity())
        if self.path == "/v1/talk/stats":
            if not self._authorized() or not self._admin_only():
                return
            return self._json(200, {**TALK.admin_stats(), "stun_running": STUN_OK})
        if self.path.startswith("/v1/talk/groups/") and self.path.split("?")[0].endswith("/relay"):
            import urllib.parse
            u = urllib.parse.urlparse(self.path)
            q = urllib.parse.parse_qs(u.query)
            gid = u.path.strip("/").split("/")[3]
            try:
                data = TALK.group_relay_get(self._contact_token(), gid,
                                            (q.get("from") or [""])[0], (q.get("photo") or [""])[0])
            except talk.TalkError as e:
                return self._json(e.code, {"error": str(e)})
            self.send_response(200)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(data)
            return
        if self.path.split("?")[0] == "/v1/talk/groups" or self.path.startswith("/v1/talk/groups/"):
            return self._group_get()
        if self.path.startswith("/v1/talk/profile/"):
            cid = self.path.split("?")[0].rstrip("/").split("/")[-1]
            return self._talk(lambda: TALK.get_profile(self._contact_token(), cid))
        if self.path.startswith("/v1/talk/avatar/"):
            cid = self.path.split("?")[0].rstrip("/").split("/")[-1]
            try:
                data = TALK.get_avatar(self._contact_token(), cid)
            except talk.TalkError as e:
                return self._json(e.code, {"error": str(e)})
            self.send_response(200)
            self.send_header("Content-Type", "image/jpeg")
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(data)
            return
        if self.path.startswith("/v1/talk/") and "/audio/" in self.path:
            parts = self.path.split("?")[0].strip("/").split("/")   # v1 talk <room> audio <aid>
            try:
                data, mime = TALK.get_audio(parts[2], self.headers.get("X-Talk-Token", ""), parts[4] if len(parts) > 4 else "")
            except talk.TalkError as e:
                return self._json(e.code, {"error": str(e)})
            self.send_response(200)
            self.send_header("Content-Type", mime)
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(data)
            return
        if self.path.startswith("/v1/talk/"):
            import urllib.parse
            q = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
            return self._talk(lambda: TALK.poll(self._talk_room(), self.headers.get("X-Talk-Token", ""),
                                                int((q.get("after") or ["0"])[0]), float((q.get("wait") or ["0"])[0])))
        if self.path.split("?")[0] == "/join":   # 邀請連結開的頁面（公開、沒有秘密；邀請碼在 # 後面不會送來）
            from urllib.parse import parse_qs, urlsplit
            chat_edition = parse_qs(urlsplit(self.path).query).get("edition") == ["chat"]
            links = CFG.get("store_links_chat" if chat_edition else "store_links") or {}
            if chat_edition and not (links.get("ios") and links.get("play_optin")):
                return self._json(503, {"error": "新測試版的商店連結尚未啟用"}, no_store=True)
            body = PAIR.join_page(CFG.get("public_url") or lan_url(), links, chat_edition=chat_edition).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        if self.path.split("?")[0] == "/pair":
            if NON_AI or not self._local_only():
                return self._json(403, {"error": "配對頁只能在家裡的網路打開"})
            body = PAIR.page(CFG.get("public_url") or lan_url(), lan_url()).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        if self.path == "/v1/devices":
            if not self._authorized(inventory=True):
                return
            password_set = self.remote_identity["password_set"] if IDENTITY else PAIR.has_password
            return self._json(200, {"devices": self._devices(), "password_set": password_set,
                                    "admin": self._is_admin()}, no_store=bool(IDENTITY))
        if self.path.split("?")[0] == "/v1/jobs" or self.path.startswith("/v1/jobs/"):
            if not self._authorized():
                return
            admin = self._is_admin()
            if self.path.startswith("/v1/jobs/"):
                j = JOBS.get(self._job_id(), self._dev(), admin)
                # ?wait=秒（最多 1500）：還沒做完就先等著，做完或逾時才回（iPhone 在背景只能靠這種長等待拿結果）
                m = re.search(r"[?&]wait=(\d+)", self.path)
                if j and m and j["state"] not in ("done", "error"):
                    JOBS.wait(j["id"], min(int(m.group(1)), 1500))
                    j = JOBS.get(self._job_id(), self._dev(), admin)
                return self._json(200, JOBS.view(j)) if j else self._json(404, {"error": "找不到這筆工作（可能已經過期被刪掉）"})
            with JOBS.cond:
                mine = [j for j in JOBS.jobs.values() if admin or j["dev"] == self._dev()]
            return self._json(200, {"jobs": [{k: v for k, v in JOBS.view(j).items() if k != "text"} for j in mine]})
        if self.path.split("?")[0] == "/v1/accounts/call-log":
            # A30：通話紀錄查詢（filter/q/before/limit；只回自己的列）
            import urllib.parse as _up
            qs = _up.parse_qs(self.path.partition("?")[2])
            q = {k: v[0] for k, v in qs.items() if v}
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                self._call_log_sync()
                return self._json(200, ACCOUNT.get_call_log(
                    self.headers.get("X-Account-Token", ""), q), no_store=True)
            except account_api.AccountError as e:
                log(f"  通話紀錄查詢失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if self.path.split("?")[0].startswith("/v1/accounts/dialog/") and self.path.split("?")[0].endswith("/timeline"):
            # A30：合併訊息＋通話事件的 timeline（好友或群組）
            parts = self.path.split("?")[0].strip("/").split("/")
            if len(parts) == 5:
                target = parts[3]
                try:
                    token, identity = self._acct_identity()
                    self._call_log_sync()
                    msgs = TALK.timeline_messages(identity, target)
                    is_group = False
                    try:
                        TALK.group_is_member(identity["contact"], target)
                        is_group = True
                    except talk.TalkError:
                        pass
                    calls = ACCOUNT.call_log_for_dialog(token, gid=target if is_group else None,
                                                        peer=None if is_group else target, limit=200)
                    items = [{"kind": "message", "at": int(m.get("at") or 0), "msg": m} for m in msgs]
                    items += [{"kind": "call", "at": int(c.get("at") or 0), "call": c} for c in calls]
                    items.sort(key=lambda x: x["at"])
                    return self._json(200, {"target": target, "is_group": is_group, "timeline": items},
                                      no_store=True)
                except talk.TalkError as e:
                    return self._json(e.code, {"error": str(e)})
                except account_api.AccountError as e:
                    return self._account_error(e)
        if self.path == "/v1/accounts/blocks":
            # A31：我的封鎖名單
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.list_blocks(self.headers.get("X-Account-Token", "")), no_store=True)
            except account_api.AccountError as e:
                return self._account_error(e)
        if self.path == "/v1/accounts/friends":
            try:
                return self._json(200, ACCOUNT.friends(self.headers.get("X-Account-Token", "")))
            except account_api.AccountError as e:
                log(f"  帳號好友查詢失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._json(e.code, {"error": str(e)})
        if self.path.split("?")[0] == "/v1/accounts/chats":
            # A3：帳號一對一對話清單（照最後訊息時間新到舊；unread／peer_read 為 A5）
            try:
                identity = ACCOUNT.friends(self.headers.get("X-Account-Token", ""))
            except account_api.AccountError as e:
                log(f"  帳號對話清單失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
            return self._talk(lambda: TALK.account_chats(identity), no_store=True)
        if self.path.split("?")[0].startswith("/v1/accounts/profile"):
            # A2：帳號制個人檔案（自己 GET /v1/accounts/profile；好友 GET /v1/accounts/profile/<contact_id>）
            parts = self.path.split("?")[0].strip("/").split("/")
            target = parts[3] if len(parts) >= 4 else None
            try:
                identity = ACCOUNT.friends(self.headers.get("X-Account-Token", ""))
            except account_api.AccountError as e:
                log(f"  帳號個人檔案失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
            return self._talk(lambda: TALK.account_get_profile(identity, target), no_store=True)
        if self.path.split("?")[0] == "/v1/accounts/invites/incoming":
            # A8：待我處理的好友邀請佇列
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.incoming_invites(self.headers.get("X-Account-Token", "")),
                                  no_store=True)
            except account_api.AccountError as e:
                log(f"  帳號邀請佇列失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if self.path.split("?")[0].startswith("/v1/accounts/dm/media/"):
            # A14：取 DM 媒體原檔或縮圖（上傳者或其好友）
            parts = self.path.split("?")[0].strip("/").split("/")   # v1 accounts dm media id [thumb]
            if len(parts) in (5, 6) and (len(parts) == 5 or parts[5] == "thumb"):
                try:
                    fpath, mime = ACCOUNT.dm_media_file(
                        self.headers.get("X-Account-Token", ""), parts[4], thumb=(len(parts) == 6))
                    return self._file(200, fpath, mime, {"Cache-Control": "private, max-age=3600"})
                except account_api.AccountError as e:
                    log(f"  帳號媒體讀取失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                    return self._account_error(e)
            return self._json(404, {"error": "not found"})
        if self.path.split("?")[0].startswith("/v1/accounts/stickers/generate"):
            # A13：伺服器貼圖生成未開放（501；GET 狀態／檔案同）
            return self._sticker_generate_unavailable()
        if self.path.split("?")[0] == "/v1/accounts/stickers/packs":
            # A12：我的貼圖包清單
            try:
                return self._json(200, ACCOUNT.list_sticker_packs(self.headers.get("X-Account-Token", "")),
                                  no_store=True)
            except account_api.AccountError as e:
                log(f"  貼圖包清單失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if self.path.split("?")[0].startswith("/v1/accounts/stickers/packs/"):
            # A12：貼圖包詳情（自己或已發布好友）
            parts = self.path.split("?")[0].strip("/").split("/")   # v1 accounts stickers packs id
            if len(parts) == 5:
                try:
                    return self._json(200, ACCOUNT.get_sticker_pack(
                        self.headers.get("X-Account-Token", ""), parts[4]), no_store=True)
                except account_api.AccountError as e:
                    log(f"  貼圖包查詢失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                    return self._account_error(e)
            return self._json(404, {"error": "not found"})
        if self.path.split("?")[0].startswith("/v1/accounts/stickers/file/"):
            # A12：貼圖 PNG bytes
            parts = self.path.split("?")[0].strip("/").split("/")   # v1 accounts stickers file pack sticker
            if len(parts) == 6:
                try:
                    data = ACCOUNT.get_sticker_file(
                        self.headers.get("X-Account-Token", ""), parts[4], parts[5])
                    return self._bytes(200, data, "image/png",
                                       {"Cache-Control": "private, max-age=3600"})
                except account_api.AccountError as e:
                    log(f"  貼圖檔案失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                    return self._account_error(e)
            return self._json(404, {"error": "not found"})
        if self.path.split("?")[0] == "/v1/accounts/devices":
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, {"devices": ACCOUNT.devices(self.headers.get("X-Account-Token", ""))})
            except account_api.AccountError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path.startswith("/v1/accounts/campaign/"):
            # 公開招募連結查詢（只回名稱／是否開放；不含統計或人員資料）。
            cid = self.path.split("?")[0][len("/v1/accounts/campaign/"):]
            try:
                return self._json(200, ACCOUNT.campaign_info(cid))
            except account_api.AccountError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path.split("?")[0] == "/v1/accounts/calls/ice":
            try:
                _, identity = self._acct_identity()
                return self._json(200, self._account_ice(identity["contact"]), no_store=True)
            except account_api.AccountError as e:
                return self._call_error(e, "ICE 查詢失敗")
        if self.path.split("?")[0].startswith("/v1/accounts/calls/"):
            parts = self.path.split("?")[0].strip("/").split("/")
            if len(parts) == 4:
                try:
                    _, identity = self._acct_identity()
                    self._call_log_sync()
                    return self._json(200, {"call": CALLS.get(identity["contact"], parts[3])}, no_store=True)
                except (account_api.AccountError, account_calls.CallError) as e:
                    return self._call_error(e)
            return self._json(404, {"error": "not found"})
        if self.path.split("?")[0].startswith("/v1/accounts/friend-tokens/"):
            # A25：預覽好友 QR／連結 token（公開；回 contact/name/status/kind）
            parts = self.path.split("?")[0].strip("/").split("/")
            if len(parts) == 4:
                try:
                    return self._json(200, ACCOUNT.friend_token_preview(
                        parts[3], self.headers.get("X-Account-Token", "")), no_store=True)
                except account_api.AccountError as e:
                    return self._account_error(e)
            return self._json(404, {"error": "not found"})
        if self.path.split("?")[0] == "/v1/accounts/prefs":
            # A25：我的常用活動（favorites）
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.get_prefs(self.headers.get("X-Account-Token", "")), no_store=True)
            except account_api.AccountError as e:
                return self._account_error(e)
        if self.path.split("?")[0] == "/v1/accounts/sound-prefs":
            # A27：鈴聲與提醒音設定（GET）
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.get_sound_prefs(self.headers.get("X-Account-Token", "")), no_store=True)
            except account_api.AccountError as e:
                log(f"  鈴聲設定查詢失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if self.path not in ("/v1/health", "/v1/models"):
            return self._json(404, {"error": "not found"})
        if not self._authorized():
            return
        if self.path == "/v1/health":
            return self._json(200, status(self._dev(), admin=self._is_admin()))
        opts = lambda d: [{"id": k, "label": v["label"]} for k, v in d.items() if asr_ready(k)]  # noqa: E731
        oa = [{"id": llm_tag(), "object": "model", "created": 0, "owned_by": "dylan"}]
        self._json(200, {**status(self._dev(), admin=self._is_admin()), "asr_options": opts(ASR_OPTIONS), "llm_options": opts(LLM_OPTIONS),
                         "langs": [k for k in LANG_ASR if asr_ready(lang_asr(k))],
                         "object": "list", "data": oa})

    def _config(self):
        """POST /v1/config {"asr": id, "llm": id} → 存起來，背景換模型（可能要下載，先回 202，App 用 /v1/health 看進度）。"""
        try:
            n = int(self.headers.get("Content-Length", "0") or 0)
            if n > 10_000:
                return self._json(400, {"error": "格式不對"})
            body = json.loads(self.rfile.read(n) or b"{}")
        except ValueError:
            return self._json(400, {"error": "格式不對"})
        asr, llm = body.get("asr", CUR["asr"]), body.get("llm", CUR["llm"])
        if asr not in ASR_OPTIONS or llm not in LLM_OPTIONS or not asr_ready(asr):
            return self._json(400, {"error": "沒有這個模型"})
        CFG["asr"], CFG["llm"] = asr, llm
        save_config()
        if asr == CUR["asr"] and llm == CUR["llm"]:
            return self._json(200, status(self._dev(), admin=self._is_admin()))
        CUR.update(state="loading", ready_at=None)

        def work():
            with GPU:   # 正在處理的那筆做完才換
                apply_models(asr, llm)
        threading.Thread(target=work, daemon=True).start()
        self._json(202, status(self._dev(), admin=self._is_admin()))

    def _pair(self):
        ip = self._client_ip()
        try:
            body = self._body()
        except ValueError:
            return self._json(400, {"error": "格式不對"})
        try:
            token, dev = PAIR.pair(ip, password=body.get("password"), code=body.get("code"), name=body.get("name", ""))
        except PermissionError as e:
            return self._json(429 if "一小時" in str(e) else 401, {"error": str(e)})
        self._json(200, {"token": token, "id": dev})

    def _chat(self):
        """POST /v1/chat/completions（OpenAI 相容）。"""
        def err(code, msg, kind="invalid_request_error"):
            self._json(code, {"error": {"message": msg, "type": kind}})
        try:
            n = int(self.headers.get("Content-Length", "0") or 0)
            if n <= 0 or n > 400_000:
                return err(400, "請求太大或是空的（上限 400 KB）")
            body = json.loads(self.rfile.read(n))
        except ValueError:
            return err(400, "格式不對（要 JSON）")
        messages = oa_messages(body.get("messages"))
        if not messages:
            return err(400, "messages 是空的")
        max_tokens = int(body.get("max_tokens") or body.get("max_completion_tokens") or 1024)
        max_tokens = max(1, min(max_tokens, OA_MAX_TOKENS))
        temperature = float(body.get("temperature", 0.7) if body.get("temperature") is not None else 0.7)
        think = bool(body.get("enable_thinking", False))
        stream = bool(body.get("stream", False))
        cid = "chatcmpl-" + secrets.token_hex(12)
        device = self._dev() or "main"
        context = (cid, "ai_api", device, usage_subject(device))
        created = int(time.time())
        t0 = time.time()
        busy(1)
        try:
            with GPU:   # 跟 App 的錄音報告排同一個隊
                if not CUR["llm_obj"]:
                    return err(503, CUR["error"] or "模型還沒載入，請稍後再試", "server_error")
                tag = llm_tag()
                if not stream:
                    text, n_p, n_g, finish = metered_generate(messages, max_tokens, temperature, think, context=context)
                    self._json(200, {"id": cid, "object": "chat.completion", "created": created, "model": tag,
                                     "choices": [{"index": 0, "message": {"role": "assistant", "content": text},
                                                  "finish_reason": finish}],
                                     "usage": {"prompt_tokens": n_p, "completion_tokens": n_g, "total_tokens": n_p + n_g}})
                else:
                    self.send_response(200)
                    self.send_header("Content-Type", "text/event-stream; charset=utf-8")
                    self.send_header("Cache-Control", "no-cache")
                    self.send_header("Connection", "close")
                    self.end_headers()

                    def send(delta, finish=None):
                        chunk = {"id": cid, "object": "chat.completion.chunk", "created": created, "model": tag,
                                 "choices": [{"index": 0, "delta": delta, "finish_reason": finish}]}
                        self.wfile.write(b"data: " + json.dumps(chunk, ensure_ascii=False).encode("utf-8") + b"\n\n")
                        self.wfile.flush()
                    send({"role": "assistant", "content": ""})
                    _, n_p, n_g, finish = metered_generate(
                        messages, max_tokens, temperature, think, on_text=lambda text: send(text), context=context
                    )
                    send({}, finish)
                    self.wfile.write(b"data: [DONE]\n\n")
                    self.wfile.flush()
                log(f"  chat {len(messages)} msgs, {n_p}+{n_g} tokens, {time.time() - t0:.1f}s{' stream' if stream else ''}")
        except (BrokenPipeError, ConnectionResetError):
            log("  chat client gone")
        except Exception as e:  # noqa: BLE001
            log(f"  chat failed: {e}")
            try:
                err(500, f"大D的主機處理失敗：{e}", "server_error")
            except OSError:
                pass
        finally:
            busy(-1)

    def do_POST(self):
        path = self.path.partition("?")[0]
        if self._s1_owned(path):
            return self._s1_only()
        if NON_AI and path in (
            "/v1/asr", "/v1/chat/completions", "/v1/config", "/v1/jobs", "/v1/process"
        ):
            return self._ai_unavailable()
        if self.path == "/v1/asr":
            return self._quick_asr()
        if self.path == "/v1/usage/assign":
            if not self._authorized(inventory=True) or not self._admin_only():
                return
            if not USAGE.available:
                return self._json(503, {"error": "用量資料庫不可用"})
            try:
                body = self._body()
                device = body.get("device")
                if not any(item["id"] == device for item in self._devices()):
                    return self._json(404, {"error": "找不到配對裝置"})
                USAGE.assign(device, person=body.get("person"), name=body.get("name"))
                return self._json(200, {"ok": True})
            except (ValueError, AttributeError):
                return self._json(400, {"error": "使用者或裝置資料無效"})
            except sqlite3.Error:
                return self._json(503, {"error": "用量資料庫不可用"})
        if self.path == "/v1/talk/activity/end":
            if not self._authorized() or not self._admin_only():
                return
            try:
                room = self._body().get("room")
            except (AttributeError, ValueError):
                return self._json(400, {"error": "格式不對"})
            return self._talk(lambda: TALK.admin_end_call(room))
        if self.path == "/v1/talk":
            if not self._authorized():
                return
            return self._talk(lambda: self._talk_link(self._talk_create()))
        if self.path == "/v1/talk/join":
            return self._talk(lambda: (lambda b: TALK.join(b.get("room"), b.get("code"), b.get("name"), b.get("lang"),
                                                            contact=b.get("contact"), p2p=bool(b.get("p2p"))))(self._body()))
        if self.path.startswith("/v1/talk/groups/") and self.path.split("?")[0].endswith("/relay"):
            n = int(self.headers.get("Content-Length", "0") or 0)
            if n <= 0 or n > talk.RELAY_MAX:
                return self._json(413, {"error": "照片太大"})
            data = self.rfile.read(n)
            gid = self.path.split("?")[0].strip("/").split("/")[3]
            return self._talk(lambda: TALK.group_relay_put(self._contact_token(), gid,
                                                           self.headers.get("X-To", ""), self.headers.get("X-Photo", ""), data))
        if self.path == "/v1/talk/key":
            return self._talk(lambda: TALK.set_device_key(self._contact_token(), self._body().get("pk")))
        if self.path == "/v1/talk/groups" or self.path.startswith("/v1/talk/groups/"):
            return self._group_post()
        if self.path == "/v1/talk/profile":
            return self._talk(lambda: TALK.set_profile(self._contact_token(), self._body()))
        if self.path == "/v1/talk/avatar":
            n = int(self.headers.get("Content-Length", "0") or 0)
            if n > talk.MAX_AVATAR:
                return self._json(413, {"error": "頭貼太大"})
            data = self.rfile.read(n) if n > 0 else b""
            return self._talk(lambda: TALK.set_avatar(self._contact_token(), data))
        if self.path == "/v1/talk/register":
            # 已經有通話身分 → 用它；沒有 → 要是配對過的裝置
            ct = self._contact_token()
            dev = None
            if not TALK.has_contact(ct):
                if not self._authorized():
                    return
                dev = self._dev() or "main"
            inviter = PAIR.invited_by(dev) if dev else None
            return self._talk(lambda: (lambda b: TALK.register(ct, b.get("name"), b.get("lang"), dev=dev, invited_by=inviter))(self._body()))
        if self.path == "/v1/talk/invite":
            # 邀請朋友：已加入的人產生一次性邀請碼；App 組成 dylan://pair?url=…&code=… 分享出去（點了就配對＋自動成為好友）
            cid = TALK.contact_id(self._contact_token())
            if not cid:
                return self._json(401, {"error": "不認得這個通話身分"})
            chat_edition = self._body().get("edition") == "chat"
            links = CFG.get("store_links_chat") or {}
            if chat_edition and not (links.get("ios") and links.get("play_optin")):
                return self._json(503, {"error": "新測試版的商店連結尚未啟用"}, no_store=True)
            code, exp = PAIR.new_invite(cid)
            base = CFG.get("public_url") or lan_url()
            join_path = "/join?edition=chat" if chat_edition else "/join"
            return self._json(200, {"code": code, "expires": exp, "url": base,
                                    "link": base.rstrip("/") + join_path + "#c=" + code}, no_store=True)
        if self.path in ("/v1/talk/friend", "/v1/talk/friend/answer", "/v1/talk/unfriend"):
            ct = self._contact_token()
            if self.path == "/v1/talk/friend":
                return self._talk(lambda: TALK.add_friend(ct, self._body().get("id")))
            if self.path == "/v1/talk/friend/answer":
                return self._talk(lambda: (lambda b: TALK.answer_friend(ct, b.get("from"), bool(b.get("accept"))))(self._body()))
            return self._talk(lambda: TALK.unfriend(ct, self._body().get("id")))
        if self.path == "/v1/talk/push":
            ct = self._contact_token()
            return self._talk(lambda: (lambda b: {**TALK.set_push(ct, b.get("platform"), b.get("token"), b.get("env"), b.get("chat"), b.get("sound"), b.get("photo"), b.get("photo_auto", True), b.get("video") is True, bundle=b.get("bundle")),
                                                  "enabled": PUSH.status()})(self._body()))
        if self.path in ("/v1/talk/presence", "/v1/talk/call", "/v1/talk/dismiss"):
            ct = self._contact_token()
            if self.path == "/v1/talk/presence":
                return self._talk(lambda: (lambda b: TALK.presence(ct, b.get("watch") or [], b.get("name"), b.get("lang"),
                                                                    wait=b.get("wait") or 0, live=b.get("live"),
                                                                    fg=b.get("fg"), hidden=b.get("hidden")))(self._body()))
            if self.path == "/v1/talk/call":
                return self._talk(lambda: (lambda b: TALK.call(ct, b.get("to"), b.get("name"), b.get("lang"), p2p=bool(b.get("p2p"))))(self._body()))
            return self._talk(lambda: (lambda b: TALK.dismiss(ct, b.get("room"), decline=bool(b.get("decline"))))(self._body()))
        if self.path.startswith("/v1/talk/") and self.path.endswith("/audio"):
            n = int(self.headers.get("Content-Length", "0") or 0)
            if n <= 0 or n > talk.MAX_AUDIO:
                return self._json(413, {"error": "原聲片段太大"})
            data = self.rfile.read(n)
            return self._talk(lambda: TALK.put_audio(self._talk_room(), self.headers.get("X-Talk-Token", ""), data,
                                                     self.headers.get("Content-Type", "audio/mp4")))
        if self.path.startswith("/v1/talk/") and self.path.endswith("/sig"):
            return self._talk(lambda: (lambda b: TALK.sig(self._talk_room(), self.headers.get("X-Talk-Token", ""),
                                                           b.get("to"), b.get("data")))(self._body()))
        if self.path.startswith("/v1/talk/") and self.path.endswith("/msg"):
            return self._talk(lambda: (lambda b: TALK.post(self._talk_room(), self.headers.get("X-Talk-Token", ""),
                                                            b.get("line"), b.get("text"), b.get("lang"), b.get("final"),
                                                            audio=b.get("audio")))(self._body()))
        if self.path == "/v1/chat/completions":
            return self._chat() if self._authorized() else None
        if self.path == "/v1/fetch_url":
            return self._fetch_url() if self._authorized() else None
        if self.path == "/v1/feedback":
            if not self._authorized():
                return
            try:
                fetchurl.save_feedback(FEEDBACK_PATH, self._body(), self._dev())
            except ValueError as e:
                return self._json(400, {"error": str(e)})
            return self._json(200, {"ok": True})
        if self.path == "/v1/devices/setup-code":
            if not self._authorized() or not self._admin_only():
                return
            return self._json(200, {"code": PAIR.new_code()}, no_store=True)
        if self.path == "/v1/pair":
            return self._pair()
        if self.path in ("/v1/password", "/v1/devices/revoke", "/v1/devices/admin"):
            if not self._authorized():
                return
            try:
                body = self._body()
            except ValueError:
                return self._json(400, {"error": "格式不對"})
            target = str(body.get("id", ""))
            # 一般裝置只能取消自己；其他都要管理者
            if not (self.path == "/v1/devices/revoke" and target == self._dev()) and not self._admin_only():
                return
            if self.path == "/v1/devices/admin":
                try:
                    ok = PAIR.set_admin(target, bool(body.get("admin")))
                except ValueError as e:
                    return self._json(400, {"error": str(e)})
                return self._json(200, {"ok": True}) if ok else self._json(404, {"error": "沒有這台裝置"})
            if self.path == "/v1/password":
                try:
                    PAIR.set_password(str(body.get("password", "")))
                except ValueError as e:
                    return self._json(400, {"error": str(e)})
                return self._json(200, {"ok": True})
            if not PAIR.revoke(target):
                return self._json(404, {"error": "沒有這台裝置"})
            return self._json(200, {"ok": True})
        if self.path == "/v1/config":
            return self._config() if self._authorized() and self._admin_only() else None
        if self.path == "/v1/jobs":
            return self._jobs_post() if self._authorized() else None
        if self.path == "/v1/accounts/recovery-code":
            # 補發／重置復原碼（需要已登入裝置憑證；明文只回這一次；no-store）
            source = self.headers.get("X-Dylan-Client-IP") or self.client_address[0]
            try:
                return self._json(200, ACCOUNT.reissue_recovery_code(
                    self.headers.get("X-Account-Token", ""), source, install=self._install_id()),
                    no_store=True)
            except account_api.AccountError as e:
                log(f"  帳號補發復原碼失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._json(e.code, {"error": str(e)}, no_store=True)
        if self.path == "/v1/accounts/logout":
            try:
                return self._json(200, ACCOUNT.logout(self.headers.get("X-Account-Token", "")))
            except account_api.AccountError as e:
                log(f"  帳號登出失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/dm/media":
            # A14：上傳 DM 照片／影片（JSON base64；body 上限 72MB；nginx 100m）
            try:
                body = self._body_large(account_api.DM_MEDIA_MAX_BODY)
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                return self._json(200, ACCOUNT.create_dm_media(
                    self.headers.get("X-Account-Token", ""), body), no_store=True)
            except account_api.AccountError as e:
                log(f"  帳號媒體上傳失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e, no_store=True)
        if self.path == "/v1/accounts/dm/recall":
            # A11：帳號一對一收回自己的訊息 {peer, seq}
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                identity = ACCOUNT.friends(self.headers.get("X-Account-Token", ""))
            except account_api.AccountError as e:
                log(f"  帳號收回訊息失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
            try:
                return self._json(200, TALK.account_recall(identity, body), no_store=True)
            except talk.TalkError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/dm/react":
            # A15：一對一表情回應 {peer, seq, emoji}（空 emoji 取消）
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                identity = ACCOUNT.friends(self.headers.get("X-Account-Token", ""))
            except account_api.AccountError as e:
                log(f"  帳號表情失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
            try:
                return self._json(200, TALK.account_react(identity, body), no_store=True)
            except talk.TalkError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/report":
            # A15：檢舉訊息 {peer, seq, reason}（只寫 audit）
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                return self._json(200, ACCOUNT.report(
                    self.headers.get("X-Account-Token", ""), body), no_store=True)
            except account_api.AccountError as e:
                log(f"  帳號檢舉失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e, no_store=True)
        if self.path == "/v1/accounts/friends/remove":
            # A31：解除好友 {peer, delete_history}
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                res = ACCOUNT.remove_friend(self.headers.get("X-Account-Token", ""), body)
                TALK.reload_contacts()
                return self._json(200, res, no_store=True)
            except account_api.AccountError as e:
                log(f"  解除好友失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if self.path == "/v1/accounts/blocks":
            # A31：封鎖 {peer}
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.block_user(
                    self.headers.get("X-Account-Token", ""), body), no_store=True)
            except account_api.AccountError as e:
                log(f"  封鎖失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if self.path.startswith("/v1/accounts/call-log/"):
            # A30：單筆標記 returned／reminded
            parts = self.path.split("?")[0].strip("/").split("/")
            if len(parts) == 5 and parts[4] in ("returned", "reminded"):
                try:
                    body = self._body()
                    if not isinstance(body, dict):
                        body = {}
                except (ValueError, AttributeError):
                    body = {}
                try:
                    token = self.headers.get("X-Account-Token", "")
                    ACCOUNT.touch_device(token)
                    if parts[4] == "reminded":
                        res = ACCOUNT.mark_call_reminded(token, parts[3])
                    else:
                        res = ACCOUNT.mark_call_returned(token, parts[3], bool(body.get("returned", True)))
                    return self._json(200, res, no_store=True)
                except account_api.AccountError as e:
                    return self._account_error(e)
            return self._json(404, {"error": "not found"})
        if self.path == "/v1/accounts/dm":
            token = self.headers.get("X-Account-Token", "")
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                identity = ACCOUNT.friends(token)
            except account_api.AccountError as e:
                log(f"  帳號私訊失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._json(e.code, {"error": str(e)})
            try:
                peer_chk = body.get("peer")
                if isinstance(peer_chk, str) and (peer_chk not in (identity.get("friends") or [])
                                                  or ACCOUNT.blocked_between(identity["contact"], peer_chk)):
                    return self._json(403, {"error": "不是好友"})
            except account_api.AccountError as e:
                return self._account_error(e)
            if body.get("kind") in ("photo", "video"):
                try:
                    info = ACCOUNT.dm_media_check(token, body.get("media_id"), body.get("kind"))
                except account_api.AccountError as e:
                    log(f"  帳號媒體訊息失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                    return self._account_error(e)
                dur = body.get("dur")
                if body.get("kind") == "video":
                    if isinstance(dur, bool) or not isinstance(dur, (int, float)) or dur < 0 or dur > 3600:
                        return self._json(400, {"error": "影片長度不對"})
                else:
                    dur = None
                body = {**body, "media_id": info["media_id"],
                        "width": info.get("width"), "height": info.get("height"),
                        "dur": dur, "thumb": info["has_thumb"]}
            if body.get("kind") == "sticker":
                pack, sticker = body.get("pack"), body.get("sticker")
                if not pack and isinstance(sticker, str) and "/" in sticker:
                    pack, sticker = sticker.split("/", 1)
                if pack:
                    try:
                        pack, sticker = ACCOUNT.sticker_send_check(token, str(pack), str(sticker))
                    except account_api.AccountError as e:
                        log(f"  帳號貼圖訊息失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                        return self._account_error(e)
                    body = {**body, "pack": pack, "sticker": sticker}
            try:
                return self._talk(lambda: TALK.account_dm(identity, body), no_store=True)
            except talk.TalkError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/register/begin":
            # 公開註冊第一步：發 challenge（不用存取碼；速率限制＋停發開關在模組內）。
            source = self.headers.get("X-Dylan-Client-IP") or self.client_address[0]
            try:
                return self._json(200, ACCOUNT.register_begin(source, self._install_id()))
            except account_api.AccountError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/register":
            # 公開自助註冊（Passkey ceremony 第二步）：不經過主機配對、不用存取碼（母規格 2026-12-12）；
            # 先 register/begin 取 challenge、用戶端建立 Passkey 後送 attestation；速率限制是閘門。
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            source = self.headers.get("X-Dylan-Client-IP") or self.client_address[0]
            try:
                res = ACCOUNT.register(body.get("birth_year"), body.get("birth_month"),
                                       body.get("attestation"), source, campaign=body.get("campaign"),
                                       install=self._install_id(), device=body.get("device"))
                TALK.reload_contacts()   # 新聯絡人 profile 寫進資料層了，聊天端要重新讀
                return self._json(200, res)
            except account_api.AccountError as e:
                log(f"  帳號註冊失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/claim/begin":
            # 舊帳號認領第一步：舊聊天身分（X-Contact-Token）換 Passkey challenge；
            # 憑證無效 401、已有帳號 409（不新建聯絡人）。
            source = self.headers.get("X-Dylan-Client-IP") or self.client_address[0]
            try:
                return self._json(200, ACCOUNT.claim_begin(self.headers.get("X-Contact-Token", ""), source,
                                                           install=self._install_id()))
            except account_api.AccountError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/claim":
            # 舊帳號認領第二步：Passkey attestation＋年齡確認 → 綁定既有 contact_id（好友／聊天沿用）。
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            source = self.headers.get("X-Dylan-Client-IP") or self.client_address[0]
            try:
                res = ACCOUNT.claim(self.headers.get("X-Contact-Token", ""), body.get("birth_year"),
                                    body.get("birth_month"), body.get("attestation"), source,
                                    install=self._install_id(), device=body.get("device"))
                TALK.reload_contacts()   # 新裝置憑證之後認的是同一個 contact_id（舊 token 仍有效）
                return self._json(200, res)
            except account_api.AccountError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/redeem":
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                return self._json(200, ACCOUNT.redeem(body.get("code"), body.get("purpose"),
                                                     device=body.get("device")))
            except account_api.AccountError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/devices/revoke":
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                ACCOUNT.revoke_device(self.headers.get("X-Account-Token", ""), body.get("id"))
                return self._json(200, {"ok": True})
            except account_api.AccountError as e:
                log(f"  帳號認領失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/login/begin":
            # 公開登入第一步：發 challenge（不用存取碼；速率限制＋停發開關在模組內）。
            source = self.headers.get("X-Dylan-Client-IP") or self.client_address[0]
            try:
                return self._json(200, ACCOUNT.login_begin(source, self._install_id()))
            except account_api.AccountError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/login/verify":
            # 公開登入第二步：assertion 驗章（所有權驗證）；成功發這台裝置的憑證。
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            source = self.headers.get("X-Dylan-Client-IP") or self.client_address[0]
            try:
                return self._json(200, ACCOUNT.login_verify(body, source, install=self._install_id(),
                                                              device=body.get("device")))
            except account_api.AccountError as e:
                log(f"  帳號登入失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/stickers/generate":
            # A13：伺服器貼圖生成未開放 → 501（先讀掉小 body 保持連線正常；App 接著走自備金鑰）
            try:
                self._body()
            except (ValueError, AttributeError):
                pass
            return self._sticker_generate_unavailable()
        if self.path == "/v1/accounts/stickers/packs":
            # A12：建立貼圖包（body 可到 60MB＋base64；nginx 上限 64m）
            try:
                body = self._body_large(62 * 1024 * 1024)
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                return self._json(200, ACCOUNT.create_sticker_pack(
                    self.headers.get("X-Account-Token", ""), body), no_store=True)
            except account_api.AccountError as e:
                log(f"  貼圖包建立失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if self.path.startswith("/v1/accounts/stickers/packs/") and \
                self.path.endswith("/share"):
            # A12：發布／收回貼圖包給好友 {shared: bool}
            parts = self.path.split("?")[0].strip("/").split("/")   # v1 accounts stickers packs id share
            if len(parts) != 6:
                return self._json(404, {"error": "not found"})
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                return self._json(200, ACCOUNT.share_sticker_pack(
                    self.headers.get("X-Account-Token", ""), parts[4], body.get("shared")))
            except account_api.AccountError as e:
                log(f"  貼圖包分享失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if self.path == "/v1/accounts/profile":
            # A2：改自己的帳號個人檔案（部分更新：只改有送的欄位）
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                identity = ACCOUNT.friends(self.headers.get("X-Account-Token", ""))
            except account_api.AccountError as e:
                log(f"  帳號個人檔案更新失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
            try:
                return self._json(200, TALK.account_set_profile(identity, body))
            except talk.TalkError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/messages/read":
            # A5：一對一已讀回報 {peer, seq} → {ok, seq, my_read, peer_read}
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                identity = ACCOUNT.friends(self.headers.get("X-Account-Token", ""))
            except account_api.AccountError as e:
                log(f"  帳號已讀回報失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
            try:
                return self._json(200, TALK.account_read(identity, body), no_store=True)
            except talk.TalkError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/invites/incoming":
            # A8：建立指定對象的好友邀請 {to: contact_id} → {id, to}
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            source = self.headers.get("X-Dylan-Client-IP") or self.client_address[0]
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.create_targeted_invite(
                    self.headers.get("X-Account-Token", ""), body.get("to"), source,
                    install=self._install_id()))
            except account_api.AccountError as e:
                log(f"  帳號指定邀請失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if self.path.startswith("/v1/accounts/invites/incoming/"):
            # A8：接受／婉拒指定對象邀請：/v1/accounts/invites/incoming/<id>/accept|decline
            parts = self.path.split("?")[0].strip("/").split("/")   # v1 accounts invites incoming id action
            if len(parts) == 6 and parts[5] in ("accept", "decline"):
                try:
                    ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                    res = ACCOUNT.respond_incoming_invite(self.headers.get("X-Account-Token", ""),
                                                          parts[4], parts[5] == "accept")
                    if parts[5] == "accept":
                        TALK.reload_contacts()   # 好友 peers 寫進資料層了，聊天端重新讀
                    return self._json(200, res)
                except account_api.AccountError as e:
                    log(f"  帳號回覆邀請失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                    return self._account_error(e)
            return self._json(404, {"error": "not found"})
        if self.path == "/v1/accounts/invites":
            # 邀請者建立好友邀請（裝置憑證認證；不用 body）。速率限制＋pending 上限在模組內。
            source = self.headers.get("X-Dylan-Client-IP") or self.client_address[0]
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.create_invite(self.headers.get("X-Account-Token", ""), source,
                                                             install=self._install_id()))
            except account_api.AccountError as e:
                return self._account_error(e)
        if self.path == "/v1/accounts/invites/accept":
            # 受邀請者兌換好友邀請代碼（裝置憑證認證）；建立雙向友誼。
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                res = ACCOUNT.accept_invite(self.headers.get("X-Account-Token", ""), body.get("code"))
                TALK.reload_contacts()   # 好友 'peers' 關係寫進資料層了，聊天端要重新讀
                return self._json(200, res)
            except account_api.AccountError as e:
                return self._json(e.code, {"error": str(e)})
        if self.path == "/v1/accounts/push":
            # A26：帳號模式來電推播 token 登記（不印 token）
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.set_account_push(
                    self.headers.get("X-Account-Token", ""), body), no_store=True)
            except account_api.AccountError as e:
                log(f"  帳號推播登記失敗 {e.code}")
                return self._account_error(e)
        if self.path == "/v1/accounts/calls":
            # A26：撥打通話 {to?|gid?, video}
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                _, identity = self._acct_identity()
                me = identity["contact"]
                to, gid = body.get("to"), body.get("gid")
                if bool(to) == bool(gid):
                    raise account_calls.CallError(400, "格式不對")
                video = body.get("video", False)
                if not isinstance(video, bool):
                    raise account_calls.CallError(400, "格式不對")
                if to:
                    if not isinstance(to, str):
                        raise account_calls.CallError(400, "格式不對")
                    if to == me:
                        raise account_calls.CallError(400, "不能打給自己")
                    if to not in (identity.get("friends") or []):
                        raise account_calls.CallError(403, "只能打給自己的好友")
                    if ACCOUNT.blocked_between(me, to):
                        raise account_calls.CallError(403, "只能打給自己的好友")
                    names = ACCOUNT.contact_names([me, to])
                    try:
                        ACCOUNT.mark_missed_returned(self.headers.get("X-Account-Token", ""), peer=to)
                    except account_api.AccountError:
                        pass
                    call = CALLS.create(me, names.get(me, ""), "dm", to=to,
                                        to_name=names.get(to, ""), video=video)
                else:
                    info = TALK.group_call_info(me, str(gid))
                    members = info.get("members") or []
                    if len(members) < 2:
                        raise account_calls.CallError(400, "群組人數不足")
                    if len(members) > 4:
                        raise account_calls.CallError(400, "這個群組太大，先支援 4 人")
                    names = ACCOUNT.contact_names([me])
                    try:
                        ACCOUNT.mark_missed_returned(self.headers.get("X-Account-Token", ""), gid=str(gid))
                    except account_api.AccountError:
                        pass
                    call = CALLS.create(me, names.get(me, ""), "group", gid=str(gid),
                                        members=members, video=video,
                                        group_name=info.get("name") or "")
                _queue_account_call_push(call)
                self._call_log_sync()
                return self._json(200, {"call": call}, no_store=True)
            except (account_api.AccountError, talk.TalkError, account_calls.CallError) as e:
                return self._call_error(e)
        if self.path == "/v1/accounts/calls/presence":
            # A26：來電／狀態長輪詢 {wait?, live?}
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                body = {}
            try:
                _, identity = self._acct_identity()
                res = CALLS.presence(identity["contact"], body.get("wait", 20), body.get("live") or [])
                self._call_log_sync()
                return self._json(200, res, no_store=True)
            except account_api.AccountError as e:
                return self._call_error(e)
        if self.path.startswith("/v1/accounts/calls/"):
            parts = self.path.split("?")[0].strip("/").split("/")
            if len(parts) == 5 and parts[4] in ("answer", "decline", "hangup", "cancel"):
                try:
                    body = self._body()
                    if not isinstance(body, dict):
                        raise ValueError("格式不對")
                except (ValueError, AttributeError):
                    body = {}
                try:
                    _, identity = self._acct_identity()
                    call = CALLS.action(identity["contact"], parts[3], parts[4])
                    self._call_log_sync()
                    return self._json(200, {"call": call}, no_store=True)
                except (account_api.AccountError, account_calls.CallError) as e:
                    return self._call_error(e)
            if len(parts) == 5 and parts[4] == "signal":
                try:
                    body = self._body()
                    if not isinstance(body, dict):
                        raise ValueError("格式不對")
                except (ValueError, AttributeError):
                    return self._json(400, {"error": "格式不對"})
                try:
                    _, identity = self._acct_identity()
                    res = CALLS.signal(identity["contact"], parts[3], body.get("to"), body.get("signal"))
                    self._call_log_sync()
                    return self._json(200, res, no_store=True)
                except (account_api.AccountError, account_calls.CallError) as e:
                    return self._call_error(e)
            if len(parts) == 5 and parts[4] == "signals":
                try:
                    body = self._body()
                    if not isinstance(body, dict):
                        raise ValueError("格式不對")
                except (ValueError, AttributeError):
                    body = {}
                try:
                    _, identity = self._acct_identity()
                    return self._json(200, CALLS.signals(identity["contact"], parts[3],
                                                         body.get("after", 0), body.get("wait", 20)),
                                      no_store=True)
                except (account_api.AccountError, account_calls.CallError) as e:
                    return self._call_error(e)
            return self._json(404, {"error": "not found"})
        if self.path == "/v1/accounts/friend-tokens":
            # A25：建立好友 QR／連結 token {kind: qr|link} → {token,url,expires_at}
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.create_friend_token(
                    self.headers.get("X-Account-Token", ""), body.get("kind")), no_store=True)
            except account_api.AccountError as e:
                log(f"  好友 token 建立失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if self.path == "/v1/accounts/friend-tokens/pause":
            # A25：暫停／恢復 QR 被掃 {paused}
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.pause_friend_tokens(
                    self.headers.get("X-Account-Token", ""), body.get("paused")), no_store=True)
            except account_api.AccountError as e:
                log(f"  好友 token 暫停失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if self.path.startswith("/v1/accounts/friend-tokens/") and self.path.endswith("/accept"):
            # A25：接受好友 token（直接成好友）
            parts = self.path.split("?")[0].strip("/").split("/")
            if len(parts) == 5:
                try:
                    ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                    res = ACCOUNT.accept_friend_token(self.headers.get("X-Account-Token", ""), parts[3])
                    TALK.reload_contacts()
                    return self._json(200, res, no_store=True)
                except account_api.AccountError as e:
                    log(f"  好友 token 接受失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                    return self._account_error(e)
            return self._json(404, {"error": "not found"})
        if self.path == "/v1/accounts/contacts/match":
            # A25：手機聯絡人雜湊比對 {hashes:[sha256 hex,...]}
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.match_contacts(
                    self.headers.get("X-Account-Token", ""), body.get("hashes")), no_store=True)
            except account_api.AccountError as e:
                log(f"  聯絡人比對失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if self.path != "/v1/process":
            return self._json(404, {"error": "not found"})
        if not self._authorized():
            return
        params, err = self._upload()
        if err:
            return self._json(400, {"error": err})
        try:
            j = self._receive(params)
        except QueueFull as e:
            return self._json(503, {"error": str(e)})
        except (ConnectionError, OSError) as e:
            log(f"  upload failed: {e}")
            return
        # 長錄音在這台 Mac 上可能要半小時以上（還要排隊）：先回 200，等待期間每 20 秒送一個空白（JSON 前面的空白是合法的），
        # App 的連線才不會因為太久沒資料而逾時；結果（或錯誤）最後用 JSON 送出。
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Connection", "close")
        self.end_headers()
        while True:
            done = JOBS.wait(j["id"], 20)
            if done is not None:
                break
            try:
                self.wfile.write(b" ")
                self.wfile.flush()
            except OSError:
                # App 斷線了：這筆照樣做完，結果留著（24 小時後刪）
                return log(f"  client gone while waiting for {j['id']}")
        v = JOBS.view(done)
        result = {"text": v["text"], "model": v["model"]} if v["state"] == "done" else {"error": v.get("error") or "大D的主機處理失敗"}
        try:
            self.wfile.write(json.dumps(result, ensure_ascii=False).encode("utf-8"))
            self.wfile.flush()
            JOBS.cancel(j["id"], None, admin=True)   # 結果已經送到，不用留
        except OSError:
            log("  client gone before result was sent")

    def _talk_create(self):
        b = self._body()
        return TALK.create(self._dev(), b.get("name"), b.get("lang"), contact=b.get("contact"), p2p=bool(b.get("p2p")))

    def do_PATCH(self):
        path = self.path.partition("?")[0]
        if self._s1_owned(path):
            return self._s1_only()
        if path.startswith("/v1/talk/groups/"):
            parts = path.strip("/").split("/")
            if len(parts) == 6 and parts[4] == "events":
                try:
                    body = self._body()
                    if not isinstance(body, dict):
                        raise ValueError("格式不對")
                except (ValueError, AttributeError):
                    return self._json(400, {"error": "格式不對"})
                return self._talk(lambda: TALK.group_event_patch(self._contact_token(), parts[3], parts[5], body),
                                  no_store=True)
        return self._json(404, {"error": "not found"})

    def do_PUT(self):
        path = self.path.partition("?")[0]
        if self._s1_owned(path):
            return self._s1_only()
        if path == "/v1/accounts/prefs":
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.set_prefs(
                    self.headers.get("X-Account-Token", ""), body), no_store=True)
            except account_api.AccountError as e:
                log(f"  常用活動更新失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        if path == "/v1/accounts/sound-prefs":
            try:
                body = self._body()
                if not isinstance(body, dict):
                    raise ValueError("格式不對")
            except (ValueError, AttributeError):
                return self._json(400, {"error": "格式不對"})
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.set_sound_prefs(
                    self.headers.get("X-Account-Token", ""), body), no_store=True)
            except account_api.AccountError as e:
                log(f"  鈴聲設定更新失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                return self._account_error(e)
        return self._json(404, {"error": "not found"})

    def do_DELETE(self):
        if self._s1_owned(self.path.partition("?")[0]):
            return self._s1_only()
        path = self.path.partition("?")[0]
        if path.startswith("/v1/accounts/stickers/packs/") and not path.endswith("/share"):
            # A12：刪除自己的貼圖包（軟刪除）
            parts = path.strip("/").split("/")
            if len(parts) == 5:
                try:
                    return self._json(200, ACCOUNT.delete_sticker_pack(
                        self.headers.get("X-Account-Token", ""), parts[4]))
                except account_api.AccountError as e:
                    log(f"  貼圖包刪除失敗 {e.code}: {getattr(e, 'log', '') or str(e)}")
                    return self._account_error(e)
            return self._json(404, {"error": "not found"})
        if NON_AI and self.path.startswith("/v1/jobs/"):
            return self._ai_unavailable()
        if path.startswith("/v1/accounts/blocks/"):
            # A31：解除封鎖
            contact = path[len("/v1/accounts/blocks/"):]
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.unblock_user(
                    self.headers.get("X-Account-Token", ""), contact), no_store=True)
            except account_api.AccountError as e:
                return self._account_error(e)
        if path == "/v1/accounts/friend-tokens":
            # A25：撤銷全部好友 QR／連結 token
            try:
                ACCOUNT.touch_device(self.headers.get("X-Account-Token", ""))
                return self._json(200, ACCOUNT.revoke_friend_tokens(self.headers.get("X-Account-Token", "")), no_store=True)
            except account_api.AccountError as e:
                return self._account_error(e)
        if path.startswith("/v1/talk/groups/"):
            parts = path.strip("/").split("/")
            if len(parts) == 6 and parts[4] == "board":
                ct = self._contact_token()
                return self._talk(lambda: TALK.group_board_delete(ct, parts[3], parts[5]), no_store=True)
            if len(parts) == 8 and parts[4] == "events" and parts[6] == "polls":
                ct = self._contact_token()
                gid, eid, pid = parts[3], parts[5], parts[7]
                return self._talk(lambda: TALK.group_event_poll_delete(ct, gid, eid, pid), no_store=True)
        if self.path.startswith("/v1/talk/"):
            return self._talk(lambda: TALK.leave(self._talk_room(), self.headers.get("X-Talk-Token", "")))
        if not self.path.startswith("/v1/jobs/"):
            return self._json(404, {"error": "not found"})
        if not self._authorized():
            return
        if not JOBS.cancel(self._job_id(), self._dev(), self._is_admin()):
            return self._json(404, {"error": "找不到這筆工作"})
        self._json(200, {"ok": True})

    def log_message(self, fmt, *args):
        log(f"http {self.client_address[0]} " + fmt % args)


def start_s1_admin():
    """Bind an opt-in admin-only listener that shares the existing pairing state."""
    port = os.environ.get("DYLAN_S1_ADMIN_PORT")
    if not NON_AI or not port:
        return
    from pathlib import Path

    import s1_admin

    page = Path(__file__).with_name("admin") / "index.html"
    local_ui = os.environ.get("DYLAN_S1_ADMIN_LOCAL_UI") == "1"
    mac_ai = s1_admin.MacAISample() if os.environ.get("DYLAN_S1_MAC_AI_PUBLISH") == "1" else None
    summary = s1_admin.Summary({
        "non_ai": lambda: {"status": "ok"},
        "mac_ai": mac_ai.read if mac_ai is not None else lambda: s1_admin.mac_ai_status(
            os.environ.get("DYLAN_S1_MAC_AI_PORT"),
            os.environ.get("DYLAN_S1_MAC_AI_TOKEN_FILE"),
        ),
        "postgresql": lambda: s1_admin.postgres_status(
            os.environ.get("DYLAN_TALK_PG", "").strip(),
            os.environ.get("DYLAN_TALK_PG_RELATIONAL") == "1",
        ),
        "turn": lambda: s1_admin.unit_status("dylan-s1-turn.service"),
        "push": lambda: s1_admin.push_status(PUSH.status),
        "backup": lambda: s1_admin.backup_status(os.path.join(DATA_DIR, "backup-status.json")),
        "accounts": lambda: s1_admin.accounts_status(
            (os.environ.get("DYLAN_ACCOUNT_PG_URL") or os.environ.get("DYLAN_TALK_PG", "")).strip()),
        "account_admin": lambda: s1_admin.unit_status("dylan-s1-account-admin.service"),
        "gateway": lambda: s1_admin.units_status(
            ("dylan-s1-chat-tls-gateway.service", "dylan-s1-ingress.service")),
    })

    class AdminHandler(BaseHTTPRequestHandler):
        timeout = 5
        _json = Handler._json

        def log_message(self, format, *args):
            pass

        def do_GET(self):
            if self.path == "/":
                try:
                    body = page.read_bytes()
                except OSError:
                    return self._json(503, {"error": "page_unavailable"}, no_store=True)
                self.send_response(200)
                self.send_header("Content-Type", "text/html; charset=utf-8")
                self.send_header("Content-Length", str(len(body)))
                self.send_header("Cache-Control", "no-store")
                self.send_header("X-Frame-Options", "DENY")
                self.send_header("Referrer-Policy", "no-referrer")
                self.end_headers()
                return self.wfile.write(body)
            if local_ui and self.path == "/internal/v1/admin/local-summary":
                host = self.headers.get("Host", "").lower()
                if host.split(":", 1)[0] not in {"127.0.0.1", "localhost"}:
                    return self._json(403, {"error": "forbidden"}, no_store=True)
                if self.headers.get("Sec-Fetch-Site") not in (None, "same-origin", "none"):
                    return self._json(403, {"error": "forbidden"}, no_store=True)
                return self._json(200, summary.read(), no_store=True)
            if self.path != s1_admin.PATH:
                return self._json(404, {"error": "not_found"}, no_store=True)
            if self._admin_authorized():
                return self._json(200, summary.read(), no_store=True)

        def _admin_authorized(self):
            authenticated, device = PAIR.check(self.headers.get("Authorization", ""), record_activity=False)
            if not authenticated:
                self._json(401, {"error": "unauthorized"}, no_store=True)
                return False
            if not PAIR.is_admin(device):
                self._json(403, {"error": "forbidden"}, no_store=True)
                return False
            return True

        def do_POST(self):
            if mac_ai is None or self.path != s1_admin.MAC_AI_SAMPLE_PATH:
                return self._json(404, {"error": "not_found"}, no_store=True)
            if not self._admin_authorized():
                return
            try:
                size = int(self.headers.get("Content-Length", ""))
                if not 1 <= size <= 1024 or self.headers.get("Transfer-Encoding"):
                    raise ValueError
                mac_ai.publish(json.loads(self.rfile.read(size)))
            except (ValueError, UnicodeError, TimeoutError):
                return self._json(400, {"error": "invalid_sample"}, no_store=True)
            return self._json(200, {"ok": True}, no_store=True)

    try:
        port = int(port)
        if not 1 <= port <= 65535:
            raise ValueError
        listener = ThreadingHTTPServer(("127.0.0.1", port), AdminHandler)
    except (ValueError, OSError, OverflowError):
        log("S1 management listener could not bind")
        return
    threading.Thread(target=listener.serve_forever, name="s1-admin-http", daemon=True).start()


if __name__ == "__main__":
    if CHAT_OUTBOX is not None:
        start_worker(*CHAT_OUTBOX, _dispatch_outbox, log)
    if JOBS is not None:
        JOBS.start()   # 一個執行緒依序處理佇列（重開前沒做完的會接著做）
    start_stun()
    srv = ThreadingHTTPServer((BIND_HOST, HTTP_PORT), Handler)
    start_s1_admin()
    log(f"listening on :{HTTP_PORT}")
    srv.serve_forever()
