"""遠距對話（兩地即時翻譯）：大D的主機當中繼站，轉送文字與每句的原聲片段。

流程：
- 配對過的裝置開一間房（POST /v1/talk）→ 拿到房號 room、邀請碼 code、自己的房間存取碼 token。
- 對方用邀請連結 dylan://talk?url=…&lan=…&room=…&code=… 加入（POST /v1/talk/join）→ 拿到只能用在這間房的 token。
  對方不用跟主機配對、不能用主機的其他功能（報告、模型…）。
- 每支手機只送「自己說的話」的原文＋語言（final=false 是還在說的暫時句，用同一個 line 覆蓋）；
  說完的那句可以先傳原聲片段（POST /v1/talk/<room>/audio → aid），再在 final 那則帶 audio=aid。
  收到的一方在自己手機上翻成自己的語言、播原聲再唸翻譯（主機不翻譯）。
- GET /v1/talk/<room>?after=N&wait=25：等新訊息（長輪詢），回 msgs、members、ended。

通話對象（聯絡人）：
- 開房、加入時會拿到一個長期的「聯絡人身分」contact {id, token}（token 只回一次，主機只存雜湊）。之後帶 contact token 開房 / 加入，就是同一個人。
- 同一間房待過的人互相成為「通話過的對象」（peers），存在 talk_contacts.json（只有名字、語言、雜湊、對象清單；沒有對話內容）。
- POST /v1/talk/presence（X-Contact-Token）{watch:[id…]}：我上線了（App 開著時大約每 20 秒一次），回這些對象誰在線上、誰打給我。
  「在線上」＝ 90 秒內有回報。主機沒辦法叫醒關著的 App（那要 Google / Apple 的推播），所以對方沒開 App 就是「未接」。
- POST /v1/talk/call（X-Contact-Token）{to, name, lang}：直接打給通話過的對象：開一間房、在對方那邊留來電（2 分鐘內接都可以）。

使用者 ID（加好友）：
- POST /v1/talk/register：取得自己的使用者 ID（8 碼，像 K7MX-29QP，好念好打）。配對過的裝置（Authorization）或已經有通話身分（X-Contact-Token）的人才能註冊。
- POST /v1/talk/friend（X-Contact-Token）{id: "K7MX-29QP"}：輸入對方的 ID → 對方收到好友邀請；對方接受後互相成為好友（＝可以互打）。
  對方也加過我 → 直接成為好友。
- POST /v1/talk/friend/answer {from, accept}：接受 / 拒絕好友邀請。POST /v1/talk/unfriend {id}：刪除好友（雙方都拿掉）。
- 上線回報多回：自己的 uid、收到的好友邀請 requests、我送出還沒被接受的 pending。

點對點直連（WebRTC）：
- 開房、加入、撥打時帶 p2p=true 表示這支 App 會直連；成員清單帶 p2p。
- POST /v1/talk/<room>/sig {to, data}：轉送直連的信令（SDP、ICE 候選）給同一間房的某個人。只有收件人的長輪詢收得到（msg 帶 sig），
  不會出現在別人那邊。直連打通後，文字和原聲就不經過主機；打不通照舊用 /msg、/audio 轉送。
- 主機另外開 STUN（stun.py，UDP 3478），讓手機知道自己在外面的位址；主機不轉送直連的資料（不是 TURN）。

個人資料：
- POST /v1/talk/profile（X-Contact-Token）{bio, place, work, langs:[…], tz}：自己的簡介、所在地、工作、也會說的語言、時區（App 自動帶）。
  存在 talk_contacts.json 的 contact["profile"]（每欄有長度上限），pv = 版本（換的時間）。
- GET /v1/talk/profile/<id>：跟頭貼一樣，只有自己、好友、互相有邀請的人看得到。上線回報的 peers 帶 pv。
- 暱稱只存在各自的手機，主機不知道。

頭貼：
- POST /v1/talk/avatar（X-Contact-Token，body = JPEG，最多 64 KB）換自己的頭貼；body 空的 = 刪掉。存在 talk_avatars/<id>.jpg（不放進 talk_contacts.json）。
- GET /v1/talk/avatar/<id>（X-Contact-Token）：只有自己、好友、互相有邀請的人拿得到。
- 上線回報、好友邀請、來電都帶 av（頭貼版本 = 換的時間；0 = 沒有），App 看版本變了才重抓。

安全與限制（主機對外開放）：
- 房號 12 字、邀請碼 8 字、token 32 字，都是 secrets 隨機產生；邀請碼錯太多次（同房 10 次）就作廢。
- 只能打給「同一間房待過」的人；每人 10 秒最多打一通。
- 每間房最多 6 人、主機最多 30 間房；一句最多 1000 字；每人每秒最多 8 則；只留最近 300 則。
- 原聲片段一段最多 400 KB、每間房最多 30 MB（超過丟最舊的）；只在記憶體。
- 房間 3 小時沒人說話自動關閉；開房的人離開 = 關房。對話內容只在記憶體，不寫硬碟、不寫紀錄檔。
"""
from copy import deepcopy
import re
import hashlib
import os
import secrets
import string
import threading
import time

from talk_presence import Presence
from talk_store import JsonStore

MAX_ROOMS = 30
MAX_MEMBERS = 6
MAX_TEXT = 1000
MAX_MSGS = 300
IDLE_SECONDS = 3 * 3600
RATE_PER_SEC = 8
MAX_JOIN_FAILS = 10
MAX_AUDIO = 400_000
# 照片中繼（手機直連不通時）：發件手機先用收件人的裝置公鑰加密（格式 DP1，見 交接/HANDOFF.md「照片中繼」），
# 主機只存看不懂的密文，收件人取走並回 ack 就刪，最多留 48 小時。
RELAY_MAX = 1_600_000
RELAY_KEEP = 48 * 3600
RELAY_MAGIC = b"DP1\x00"
RELAY_MIN = 4 + 65 + 12 + 16
MAX_ROOM_AUDIO = 30_000_000
ONLINE_SECONDS = 90
GROUP_ACTIVITY_SECONDS = 40
RING_SECONDS = 60       # 響 60 秒沒人接就算未接（App 那邊撥出的人也是等 60 秒）
CALL_GAP = 3            # 每人 3 秒最多撥一通（按錯掛掉可以馬上重撥）
PRESENCE_WAIT = 20      # 上線回報最多等幾秒（有來電、來電取消就馬上回）
MAX_CONTACTS = 2000
CODE_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"   # 不用 0 O 1 I L，口頭念也不會搞混
UID_LEN = 8
FRIEND_GAP = 2          # 加好友：每人 2 秒最多一次
MAX_REQUESTS = 50       # 每人最多掛 50 個沒處理的好友邀請
MAX_SIG = 8_000         # 一則信令（SDP 大約 1～3 KB）
SIG_PER_SEC = 30        # ICE 候選會一次來好幾個
PROFILE_FIELDS = {"bio": 120, "place": 60, "work": 80, "tz": 40}
MAX_PROFILE_LANGS = 8
MAX_PROFILE_NAME = 40
MAX_GROUP_EVENTS = 20
GROUP_KINDS = ("friend", "activity")
GROUP_SAMPLES = ("dinner", "hiking", "cycling", "badminton", "golf", "care", "custom")
EVENT_SCOPES = ("all", "selected", "friends")
EVENT_STATUSES = ("draft", "open", "confirmed", "done", "cancelled", "archived")
MAX_AVATAR = 64_000     # 頭貼一張最多 64 KB（App 縮成 256×256 JPEG，大約 15 KB）
# 群組（好友組成，最多 6 人；文字、貼圖、位置放在主機 7 天，給沒開 App 的人上線再看；不收照片）
MAX_GROUP_MEMBERS = 6
MAX_GROUPS = 50             # 每人最多幾個群組
MAX_GROUP_MSGS = 2000       # 每個群組最多留幾則
GROUP_KEEP = 7 * 86400      # 留 7 天
MAX_GROUP_TEXT = 2000
GROUP_PER_SEC = 5           # 每人每秒最多 5 則
STICKER_RE = 40             # 貼圖代號最長（App 內建的一套，只傳代號）
# 表情回應（長按訊息；使用者 2026-12-07 要比 LINE、Kakao 好用）：固定幾個，不算新訊息、不增加未讀
REACTIONS = ("👍", "❤️", "😂", "😮", "😢", "🙏")
CONTENT_KINDS = ("text", "sticker", "location", "voice", "photo", "video")
MAX_VOICE_SECONDS = 300


def norm_uid(s):
    """使用者輸入的 ID → 標準寫法（大寫、去掉 - 和空白；容易混的 0→O 不用處理，因為 ID 裡根本沒有）。"""
    return "".join(ch for ch in str(s or "").upper() if ch in CODE_CHARS)[:UID_LEN]


def show_uid(uid):
    return f"{uid[:4]}-{uid[4:]}" if uid and len(uid) == UID_LEN else (uid or "")


def _rand(n, chars=string.ascii_letters + string.digits):
    return "".join(secrets.choice(chars) for _ in range(n))


def _hash(token):
    return hashlib.sha256(str(token).encode("utf-8")).hexdigest()


class TalkError(Exception):
    def __init__(self, code, msg):
        super().__init__(msg)
        self.code = code


LANG_RE = re.compile(r"[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8}){0,2}")


class Rooms:
    def __init__(self, clock=time.time, contacts_path=None, *, store=None, presence=None, chat_outbox=False,
                 account_lookup=None, contact_active=None, legacy_active=None):
        self.clock = clock
        self.rooms = {}
        self.cond = threading.Condition()
        self.path = contacts_path
        self.store = store
        if self.store is None and contacts_path:
            self.store = JsonStore(contacts_path)
        self.contacts = {}      # id → {name, lang, hash, dev, peers:[id]}
        self.by_hash = {}       # 雜湊 → id
        self.by_dev = {}        # 配對裝置 → id
        self.by_uid = {}        # 使用者 ID → id
        self.mem_avatars = {}   # 沒有存檔路徑（測試）時頭貼放記憶體
        self.last_friend = {}
        self.seen = Presence() if presence is None else presence
        self.rings = {}         # id → [{room, code, from, name, lang, at}]（不存檔）
        self.last_call = {}
        self.groups = {}        # gid → {id, name, owner, members:[cid], created, seq, msgs:[…]}
        self.group_activity = {}  # contact → (group, last successful poll)
        self.group_sent = {}    # cid → [最近送出的時間]（不存檔）
        self.group_ver = {}     # gid → 已讀／表情回應變了幾次（長輪詢看到變了就回；不存檔）
        self.direct_signals = {}  # (group, recipient) → short-lived signaling only; never persisted
        self.relay = {}           # (gid, sender, to, photo) → {size, expires}；密文在 talk_relay/（測試時放記憶體）
        self.relay_mem = {}
        self.relay_acks = {}      # (gid, sender) → [{to, photo, expires}]（不存檔）
        self.photo_wakes = {}  # 短效照片接收訊號去重，不含照片內容
        self.location_slots = {}  # group → sharer → expiry; no coordinates
        self.fg = {}            # cid → App 開在前面、正在長輪詢到這個時間（不存檔；這段時間來電不推播）
        self.on_ring = None     # 來電推播：fn([(目標, 內容)])，主機設定；在另一個執行緒叫
        self.chat_outbox = chat_outbox
        self.account_lookup = account_lookup   # 帳號裝置憑證（X-Account-Token）→ contact_id；None＝沒有帳號身分
        self.contact_active = contact_active   # contact_id → bool（帳號停用時聊天身分立即失效）；None＝全部有效
        self.legacy_active = legacy_active     # contact_id → bool（舊 X-Contact-Token 被撤銷）；None＝全部有效
        self.on_chat = None     # 只接受排入背景佇列，不在聊天室鎖內送網路請求
        self._load()
        self._load_groups()
        self._load_relay()

    # ---------- 聯絡人（存檔：只有名字、語言、雜湊、對象） ----------
    def _load(self):
        if self.store is None:
            return
        self.contacts = self.store.load_contacts()
        # 帳號服務建的聯絡人（talk_contact_profiles 的 profile 可能是 {}）沒有 hash：
        # 他們用帳號裝置憑證（account_lookup）認身分，不進 by_hash。
        self.by_hash, self.by_dev, self.by_uid = {}, {}, {}
        for cid, c in self.contacts.items():
            h = c.get("hash")
            if h:
                self.by_hash[h] = cid
            if c.get("dev"):
                self.by_dev[c["dev"]] = cid
            if c.get("uid"):
                self.by_uid[c["uid"]] = cid

    def reload_contacts(self):
        """重新讀取聯絡人（帳號服務在另一個連線寫入新聯絡人／好友 'peers' 後呼叫）。"""
        with self.cond:
            self._load()

    def _save(self):
        if self.store is not None:
            self.store.save_contacts(self.contacts)

    def _contact(self, token):
        if not token:
            return None
        legacy = False
        cid = self.by_hash.get(_hash(token))
        if cid:
            legacy = True                  # 舊聊天憑證（X-Contact-Token）
        elif self.account_lookup is not None:
            try:
                cid = self.account_lookup(token)
            except Exception:  # noqa: BLE001 — 帳號服務掛了不能讓聊天端點 500
                return None
        if not cid or cid not in self.contacts:
            return None
        if self.contact_active is not None:
            try:
                if not self.contact_active(cid):
                    return None            # 帳號停用：舊聊天憑證也立即失效（管理程式停用時）
            except Exception:  # noqa: BLE001 — 查不到就照舊（不讓聊天全掛）
                pass
        if legacy and self.legacy_active is not None:
            try:
                if not self.legacy_active(cid):
                    return None            # 撤銷全部裝置：舊聊天憑證永久失效（要用 Passkey 重新登入）
            except Exception:  # noqa: BLE001
                pass
        return cid

    def contact_id(self, token):
        with self.cond:
            return self._contact(token)

    def has_contact(self, token):
        with self.cond:
            return bool(self._contact(token))

    def _ensure_contact(self, token, name, lang, dev=None):
        """帶 token → 同一個人（更新名字、語言）；沒有 → 新的（配對裝置沿用它自己的身分，換一把新 token）。
        回 (id, 新 token 或 None)。"""
        cid = self._contact(token)
        new_token = None
        if not cid and dev and dev in self.by_dev:
            cid = self.by_dev[dev]
            new_token = _rand(32)
            self.by_hash.pop(self.contacts[cid]["hash"], None)
            self.contacts[cid]["hash"] = _hash(new_token)
            self.by_hash[_hash(new_token)] = cid
        if not cid:
            if len(self.contacts) >= MAX_CONTACTS:
                raise TalkError(503, "主機上的通話對象太多了")
            cid = _rand(10)
            new_token = _rand(32)
            self.contacts[cid] = {"name": "", "lang": "", "hash": _hash(new_token), "dev": dev, "peers": []}
            self.by_hash[_hash(new_token)] = cid
            if dev:
                self.by_dev[dev] = cid
        c = self.contacts[cid]
        c["name"] = (str(name or "")[:30] or c.get("name") or "?")
        c["lang"] = str(lang or c.get("lang") or "")[:20]
        self.seen.record(cid, self.clock())
        self._save()
        return cid, new_token

    def _link(self, room, cid):
        """同一間房的人互相成為通話過的對象。"""
        changed = False
        for m in room["members"].values():
            other = m.get("contact")
            if other and other != cid and other in self.contacts:
                for a, b in ((cid, other), (other, cid)):
                    if b not in self.contacts[a].setdefault("peers", []):
                        self.contacts[a]["peers"].append(b)
                        changed = True
        if changed:
            self._save()

    def _uid(self, cid):
        """這個人的使用者 ID（第一次用到才產生）。"""
        c = self.contacts[cid]
        if not c.get("uid"):
            while True:
                uid = _rand(UID_LEN, CODE_CHARS)
                if uid not in self.by_uid:
                    break
            c["uid"] = uid
            self.by_uid[uid] = cid
            self._save()
        return c["uid"]

    def _brief(self, cid):
        c = self.contacts[cid]
        return {"id": cid, "name": c.get("name"), "lang": c.get("lang"), "uid": show_uid(c.get("uid")), "av": c.get("av", 0)}

    # ---------- 頭貼 ----------
    def _avatar_path(self, cid):
        if not self.path:
            return None
        d = os.path.join(os.path.dirname(os.path.abspath(self.path)), "talk_avatars")
        os.makedirs(d, exist_ok=True)
        return os.path.join(d, cid + ".jpg")

    def set_avatar(self, contact_token, data):
        """換自己的頭貼（JPEG）；data 空的 = 刪掉。回新的版本。"""
        with self.cond:
            cid = self._contact(contact_token)
            if not cid:
                raise TalkError(401, "不認得這個通話身分")
            if data and len(data) > MAX_AVATAR:
                raise TalkError(413, "頭貼太大")
            if data and not data.startswith(b"\xff\xd8"):
                raise TalkError(400, "頭貼要是 JPEG")
            path = self._avatar_path(cid)
            c = self.contacts[cid]
            if data:
                if path:
                    tmp = path + ".tmp"
                    with open(tmp, "wb") as f:
                        f.write(data)
                    os.replace(tmp, path)
                else:
                    self.mem_avatars[cid] = bytes(data)
                c["av"] = int(self.clock() * 1000)
            else:
                if path and os.path.exists(path):
                    os.remove(path)
                self.mem_avatars.pop(cid, None)
                c["av"] = 0
            self._save()
            return {"av": c["av"]}

    def _may_see(self, me, cid):
        c = self.contacts.get(me, {})
        return cid == me or cid in c.get("peers", []) or cid in c.get("req_in", []) or cid in c.get("req_out", [])

    def _account_profile_view(self, cid, c):
        c = c or {}
        p = c.get("profile") if isinstance(c.get("profile"), dict) else {}
        return {"id": cid,
                "name": str(p.get("name") or c.get("name") or ""),
                "bio": str(p.get("bio") or ""),
                "place": str(p.get("place") or ""),
                "work": str(p.get("work") or ""),
                "langs": [str(x) for x in (p.get("langs") or []) if x][:MAX_PROFILE_LANGS],
                "tz": str(p.get("tz") or ""),
                "avatar_url": None, "cover_url": None}

    def account_get_profile(self, identity, contact_id=None):
        """帳號制個人檔案（A2）：自己或好友可讀；沒填的欄位回空字串／空陣列（不回 404）。

        好友判斷用 identity["friends"]（account_api.friends 現查 DB peers）∪ 記憶體 peers：
        全新帳號的 viewer 可能還沒被 TALK reload 進 contacts，或 contacts[me].peers 還是舊的；
        先用 self.contacts.get(me, {}) 會誤判 404。viewer 不在 contacts 時也建檔（不存檔，等下次 save）。
        """
        with self.cond:
            me = identity["contact"]
            cid = str(contact_id) if contact_id else me
            mine = self.contacts.get(me)
            if mine is None:
                mine = self.contacts.setdefault(me, {"name": "", "lang": "",
                                                     "peers": list(identity.get("friends") or []),
                                                     "hash": _hash(_rand(48))})
            if cid != me:
                known = set(mine.get("peers") or []) | set(identity.get("friends") or [])
                if cid not in self.contacts or cid not in known:
                    raise TalkError(404, "找不到這個人")
            c = self.contacts.get(cid)
            if c is None:
                if cid != me:
                    raise TalkError(404, "找不到這個人")
                c = mine
            return self._account_profile_view(cid, c)

    def account_set_profile(self, identity, body):
        """改自己的帳號個人檔案（A2）：只更新有送的欄位，其餘保留。

        可改：name（顯示名稱≤40）、bio／place／work／tz（同 talk 上限）、langs（語言代碼清單≤8）。
        avatar_url／cover_url 先固定 null（欄位留好，不支援上傳）。寫進 contact['profile']，
        並同步 contact['name']／['lang']（好友清單、聊天室顯示名稱會跟著變）；pv 更新。
        """
        with self.cond:
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            me = identity["contact"]
            c = self.contacts.get(me)
            if c is None:
                c = self.contacts.setdefault(me, {"name": "", "lang": "",
                                                  "peers": list(identity.get("friends") or []),
                                                  "hash": _hash(_rand(48))})
            prof = dict(c.get("profile") or {}) if isinstance(c.get("profile"), dict) else {}
            if "name" in body:
                name = str(body.get("name") or "").strip()[:MAX_PROFILE_NAME]
                prof["name"] = name
                c["name"] = name
            for k, n in PROFILE_FIELDS.items():
                if k in body:
                    prof[k] = str(body.get(k) or "").strip()[:n]
            if "langs" in body:
                langs = []
                if isinstance(body.get("langs"), list):
                    for x in body["langs"]:
                        code = str(x or "").strip()
                        if code and LANG_RE.fullmatch(code) and code not in langs:
                            langs.append(code)
                        if len(langs) >= MAX_PROFILE_LANGS:
                            break
                prof["langs"] = langs
                if langs:
                    c["lang"] = langs[0]
            c["profile"] = prof
            c["pv"] = int(self.clock() * 1000)
            self._save()
            return self._account_profile_view(me, c)

    def set_profile(self, contact_token, body):
        """換自己的個人資料（只留認得的欄位，每欄截到上限）。回新的版本。"""
        with self.cond:
            cid = self._contact(contact_token)
            if not cid:
                raise TalkError(401, "不認得這個通話身分")
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            prof = {k: str(body.get(k) or "").strip()[:n] for k, n in PROFILE_FIELDS.items() if body.get(k)}
            langs = body.get("langs") or []
            if isinstance(langs, list):
                prof["langs"] = [str(x)[:20] for x in langs if x][:MAX_PROFILE_LANGS]
            c = self.contacts[cid]
            c["profile"] = prof
            c["pv"] = int(self.clock() * 1000)
            self._save()
            return {"pv": c["pv"]}

    def get_profile(self, contact_token, cid):
        with self.cond:
            me = self._contact(contact_token)
            if not me:
                raise TalkError(401, "不認得這個通話身分")
            cid = str(cid)
            if cid not in self.contacts or not self._may_see(me, cid):
                raise TalkError(404, "找不到這個人")
            c = self.contacts[cid]
            return {"id": cid, "name": c.get("name"), "lang": c.get("lang"), "uid": show_uid(c.get("uid")),
                    "av": c.get("av", 0), "pv": c.get("pv", 0), "profile": c.get("profile", {})}

    def get_avatar(self, contact_token, cid):
        """拿頭貼：自己、好友、互相有邀請的人才可以。"""
        with self.cond:
            me = self._contact(contact_token)
            if not me:
                raise TalkError(401, "不認得這個通話身分")
            cid = str(cid)
            c = self.contacts.get(me, {})
            allowed = cid == me or cid in c.get("peers", []) or cid in c.get("req_in", []) or cid in c.get("req_out", [])
            if not allowed or cid not in self.contacts or not self.contacts[cid].get("av"):
                raise TalkError(404, "沒有頭貼")
            path = self._avatar_path(cid)
            if path:
                try:
                    with open(path, "rb") as f:
                        return f.read()
                except OSError:
                    raise TalkError(404, "沒有頭貼")
            data = self.mem_avatars.get(cid)
            if not data:
                raise TalkError(404, "沒有頭貼")
            return data

    def _befriend(self, a, b):
        for x, y in ((a, b), (b, a)):
            cx = self.contacts[x]
            if y not in cx.setdefault("peers", []):
                cx["peers"].append(y)
            for k in ("req_in", "req_out"):
                if y in cx.get(k, []):
                    cx[k].remove(y)

    def register(self, contact_token, name, lang, dev=None, invited_by=None):
        """取得使用者 ID。有通話身分就用它；沒有的話要是配對過的裝置（[dev]）才給新的。
        [invited_by]：用「邀請朋友」的邀請碼配對來的 → 第一次建立身分時直接跟邀請人成為好友。"""
        with self.cond:
            if not self._contact(contact_token) and not dev:
                raise TalkError(401, "要先跟大D的主機配對，或先用邀請連結加入過一次對話")
            fresh = not self._contact(contact_token) and not (dev and dev in self.by_dev)
            cid, tok = self._ensure_contact(contact_token, name, lang, dev=dev)
            if fresh and invited_by and invited_by in self.contacts and invited_by != cid:
                self._befriend(cid, invited_by)
                self._save()
            return {"contact": self._contact_out(cid, tok), "uid": show_uid(self._uid(cid))}

    def add_friend(self, contact_token, uid):
        with self.cond:
            cid = self._contact(contact_token)
            if not cid:
                raise TalkError(401, "不認得這個通話身分")
            now = self.clock()
            if now - self.last_friend.get(cid, 0) < FRIEND_GAP:
                raise TalkError(429, "太快了，等一下再試")
            self.last_friend[cid] = now
            u = norm_uid(uid)
            if len(u) != UID_LEN:
                raise TalkError(400, "ID 是 8 個英文字母或數字，例如 K7MX-29QP")
            to = self.by_uid.get(u)
            if not to or to not in self.contacts:
                raise TalkError(404, "找不到這個 ID")
            if to == cid:
                raise TalkError(400, "這是你自己的 ID")
            me, them = self.contacts[cid], self.contacts[to]
            if to in me.get("peers", []):
                status = "friends"
            elif to in me.get("req_in", []):          # 對方也加過我 → 直接成為好友
                self._befriend(cid, to)
                status = "friends"
            else:
                inbox = them.setdefault("req_in", [])
                if cid not in inbox:
                    if len(inbox) >= MAX_REQUESTS:
                        raise TalkError(429, "對方的好友邀請太多了，請稍後再試")
                    inbox.append(cid)
                out = me.setdefault("req_out", [])
                if to not in out:
                    out.append(to)
                status = "pending"
            self._save()
            return {"status": status, "friend": self._brief(to)}

    def answer_friend(self, contact_token, frm, accept):
        with self.cond:
            cid = self._contact(contact_token)
            if not cid:
                raise TalkError(401, "不認得這個通話身分")
            frm = str(frm)
            me = self.contacts[cid]
            if frm not in me.get("req_in", []) or frm not in self.contacts:
                raise TalkError(404, "沒有這個好友邀請")
            if accept:
                self._befriend(cid, frm)
            else:
                me["req_in"].remove(frm)
                out = self.contacts[frm].get("req_out", [])
                if cid in out:
                    out.remove(cid)
            self._save()
            return {"ok": True, "friend": self._brief(frm) if accept else None}

    def unfriend(self, contact_token, other):
        with self.cond:
            cid = self._contact(contact_token)
            if not cid:
                raise TalkError(401, "不認得這個通話身分")
            other = str(other)
            for x, y in ((cid, other), (other, cid)):
                cx = self.contacts.get(x)
                if not cx:
                    continue
                for k in ("peers", "req_in", "req_out"):
                    if y in cx.get(k, []):
                        cx[k].remove(y)
            self._save()
            return {"ok": True}

    def _contact_out(self, cid, token):
        return {"id": cid, "token": token} if token else {"id": cid}

    # ---------- 房間 ----------
    def _sweep(self):
        now = self.clock()
        for rid in [r for r, v in self.rooms.items() if now - v["last"] > IDLE_SECONDS or (v["ended"] and now - v["last"] > 60)]:
            self.rooms.pop(rid, None)

    def _member(self, room, token):
        if not token:
            return None
        for mid, m in room["members"].items():
            if secrets.compare_digest(m["token"], token):
                return mid
        return None

    def _public_members(self, room):
        return [{"id": mid, "name": m["name"], "lang": m["lang"], "owner": m["owner"], "contact": m.get("contact"),
                 "p2p": bool(m.get("p2p"))} for mid, m in room["members"].items()]

    def _new_room(self, dev):
        if len(self.rooms) >= MAX_ROOMS:
            raise TalkError(503, "主機上的對話房間太多，請稍後再試")
        rid = _rand(12)
        room = {"id": rid, "code": _rand(8, CODE_CHARS), "dev": dev, "members": {}, "msgs": [], "seq": 0,
                "last": self.clock(), "ended": False, "fails": 0, "audio": {}, "audio_order": [], "audio_bytes": 0}
        self.rooms[rid] = room
        return room

    def create(self, dev, name, lang, contact=None, p2p=False):
        with self.cond:
            self._sweep()
            cid, ctok = self._ensure_contact(contact, name, lang, dev=dev)
            room = self._new_room(dev)
            mid, token = self._add(room, name, lang, owner=True, contact=cid, p2p=p2p)
            return {"room": room["id"], "code": room["code"], "member": mid, "token": token,
                    "members": self._public_members(room), "contact": self._contact_out(cid, ctok)}

    def _add(self, room, name, lang, owner=False, contact=None, p2p=False):
        if len(room["members"]) >= MAX_MEMBERS:
            raise TalkError(403, "這個對話人數已滿")
        mid = _rand(6)
        token = _rand(32)
        room["members"][mid] = {"name": (str(name or "")[:30] or "?"), "lang": str(lang or "")[:20], "token": token,
                                "owner": owner, "sent": [], "contact": contact, "p2p": bool(p2p), "sigs": [],
                                "active_at": self.clock()}
        if contact:
            self._link(room, contact)
        self._system(room, "join", mid)
        return mid, token

    def join(self, rid, code, name, lang, contact=None, p2p=False):
        with self.cond:
            self._sweep()
            room = self.rooms.get(str(rid))
            if not room or room["ended"] or room["code"] is None:
                raise TalkError(404, "找不到這個對話，或已經結束")
            if not secrets.compare_digest(room["code"], str(code or "").strip().upper()):
                room["fails"] += 1
                if room["fails"] >= MAX_JOIN_FAILS:
                    room["code"] = None   # 一直猜錯：邀請碼作廢（開房的人可以重開一間）
                raise TalkError(403, "邀請碼不對")
            cid, ctok = self._ensure_contact(contact, name, lang)
            mid, token = self._add(room, name, lang, contact=cid, p2p=p2p)
            # 接了來電：把這通的來電拿掉
            self.rings[cid] = [r for r in self.rings.get(cid, []) if r["room"] != room["id"]]
            self.cond.notify_all()
            return {"room": rid, "member": mid, "token": token, "members": self._public_members(room),
                    "contact": self._contact_out(cid, ctok)}

    def _system(self, room, kind, mid):
        room["seq"] += 1
        room["msgs"].append({"seq": room["seq"], "sys": kind, "from": mid,
                             "name": room["members"].get(mid, {}).get("name", ""), "at": self.clock()})
        del room["msgs"][:-MAX_MSGS]
        room["last"] = self.clock()

    def _room_for(self, rid, token):
        room = self.rooms.get(str(rid))
        if not room:
            raise TalkError(404, "找不到這個對話，或已經結束")
        mid = self._member(room, token)
        if not mid:
            raise TalkError(401, "不是這個對話的成員")
        return room, mid

    # ---------- 訊息 ----------
    def post(self, rid, token, line, text, lang, final, audio=None):
        with self.cond:
            room, mid = self._room_for(rid, token)
            if room["ended"]:
                raise TalkError(410, "對話已經結束")
            text = str(text or "")[:MAX_TEXT]
            now = self.clock()
            sent = [t for t in room["members"][mid]["sent"] if now - t < 1.0]
            if len(sent) >= RATE_PER_SEC:
                raise TalkError(429, "送太快了")
            sent.append(now)
            room["members"][mid]["sent"] = sent
            line = str(line or "")[:40]
            # 同一句的暫時版本：舊的拿掉，只留最新（省流量；最後 final 的那則一定會留著）
            room["msgs"] = [m for m in room["msgs"] if not (m.get("line") == line and m.get("from") == mid and not m.get("final"))]
            room["seq"] += 1
            msg = {"seq": room["seq"], "from": mid, "name": room["members"][mid]["name"], "line": line,
                   "text": text, "lang": str(lang or room["members"][mid]["lang"])[:20], "final": bool(final), "at": now}
            if audio and str(audio) in room["audio"]:
                msg["audio"] = str(audio)
            room["msgs"].append(msg)
            del room["msgs"][:-MAX_MSGS]
            room["last"] = now
            self.cond.notify_all()
            return {"seq": room["seq"]}

    def sig(self, rid, token, to, data):
        """直連信令：只轉給同一間房的 [to]。"""
        with self.cond:
            room, mid = self._room_for(rid, token)
            if room["ended"]:
                raise TalkError(410, "對話已經結束")
            to = str(to or "")
            if to not in room["members"] or to == mid:
                raise TalkError(404, "對方不在這個對話裡")
            body = data if isinstance(data, str) else __import__("json").dumps(data)
            if len(body) > MAX_SIG:
                raise TalkError(413, "信令太大")
            now = self.clock()
            sent = [t for t in room["members"][mid]["sigs"] if now - t < 1.0]
            if len(sent) >= SIG_PER_SEC:
                raise TalkError(429, "送太快了")
            room["members"][mid]["sigs"] = sent + [now]
            room["seq"] += 1
            room["msgs"].append({"seq": room["seq"], "from": mid, "to": to, "sig": body, "at": now})
            del room["msgs"][:-MAX_MSGS]
            room["last"] = now
            self.cond.notify_all()
            return {"seq": room["seq"]}

    def put_audio(self, rid, token, data, mime="audio/mp4"):
        with self.cond:
            room, mid = self._room_for(rid, token)
            if room["ended"]:
                raise TalkError(410, "對話已經結束")
            if not data or len(data) > MAX_AUDIO:
                raise TalkError(413, "原聲片段太大")
            aid = _rand(10)
            room["audio"][aid] = {"data": bytes(data), "mime": str(mime)[:40], "from": mid}
            room["audio_order"].append(aid)
            room["audio_bytes"] += len(data)
            while room["audio_bytes"] > MAX_ROOM_AUDIO and room["audio_order"]:
                old = room["audio"].pop(room["audio_order"].pop(0), None)
                if old:
                    room["audio_bytes"] -= len(old["data"])
            room["last"] = self.clock()
            return {"audio": aid}

    def get_audio(self, rid, token, aid):
        with self.cond:
            room, _ = self._room_for(rid, token)
            a = room["audio"].get(str(aid))
            if not a:
                raise TalkError(404, "原聲片段已經不在了")
            return a["data"], a["mime"]

    def poll(self, rid, token, after, wait):
        deadline = self.clock() + max(0.0, min(float(wait or 0), 25.0))
        with self.cond:
            while True:
                room, mid = self._room_for(rid, token)
                member = room["members"][mid]
                if not room["ended"]:
                    active_at = self.clock()
                    member["active_at"] = active_at
                    if member.get("contact"):
                        self.seen.record(member["contact"], active_at)   # 在對話裡也算上線
                msgs = [m for m in room["msgs"] if m["seq"] > after and m.get("to", mid) == mid]
                if msgs or room["ended"] or self.clock() >= deadline:
                    return {"msgs": msgs, "members": self._public_members(room), "ended": room["ended"],
                            "reason": room.get("reason") if room["ended"] else None, "me": mid, "seq": room["seq"]}
                self.cond.wait(timeout=max(0.05, deadline - self.clock()))

    def leave(self, rid, token):
        with self.cond:
            room, mid = self._room_for(rid, token)
            owner = room["members"][mid]["owner"]
            joined = len(room["members"]) > 1
            self._system(room, "leave", mid)
            room["members"].pop(mid, None)
            # 開房的人走了 → 結束；一對一的通話剩一個人 → 也結束（不要讓另一個人自己留在裡面）
            if owner or not room["members"] or (room.get("one") and len(room["members"]) <= 1):
                self._end_room(room, "hangup" if joined else "cancel")
            self.cond.notify_all()
            return {"ended": room["ended"]}

    def _end_room(self, room, reason=None):
        """結束通話；[reason] 告訴還在的人為什麼：declined（拒接）、hangup（對方掛斷）、cancel（撥的人取消）。"""
        room["ended"] = True
        room["reason"] = room.get("reason") or reason
        room["last"] = self.clock()
        room["code"] = None
        room["audio"].clear()
        room["audio_order"].clear()
        room["audio_bytes"] = 0

    def admin_end_call(self, rid):
        with self.cond:
            self._sweep()
            room = self.rooms.get(str(rid))
            if not room or room["ended"]:
                raise TalkError(404, "通話已結束或不存在")
            self._end_room(room)
            self.cond.notify_all()
            return {"ended": True}

    def admin_activity(self, people=False):
        with self.cond:
            now = self.clock()
            calls = []
            call_rooms = {}
            for room in self.rooms.values():
                if room["ended"] or now - room["last"] > IDLE_SECONDS:
                    continue
                members = [member for member in room["members"].values()
                           if now - member.get("active_at", room["last"]) <= ONLINE_SECONDS]
                if members and people:
                    for cid in {member.get("contact") for member in members} - {None}:
                        call_rooms.setdefault(cid, []).append(room["id"])
                if members and not people:
                    group = self.groups.get(room.get("group"))
                    calls.append({"id": room["id"], "group_name": group["name"] if group else room.get("group_name"),
                                  "participants": [member["name"] for member in members]})

            chats = {}
            active_chat = {}
            for cid, (gid, seen) in self.group_activity.items():
                group = self.groups.get(gid)
                if (group and cid in group["members"] and cid in self.contacts
                        and now - seen <= GROUP_ACTIVITY_SECONDS):
                    if people:
                        active_chat[cid] = gid
                    else:
                        chats.setdefault(gid, []).append(self.contacts[cid].get("name", ""))
            seen_by_contact = self.seen.lookup(self.contacts)
            if people:
                return [{"id": cid, "name": contact.get("name", ""), "device": contact.get("dev"),
                         "last_seen": seen_by_contact.get(cid),
                         "online": cid in seen_by_contact and now - seen_by_contact[cid] <= ONLINE_SECONDS,
                         "call_rooms": call_rooms.get(cid, []), "chat_room": active_chat.get(cid)}
                        for cid, contact in self.contacts.items()]
            group_chats = [{"id": gid, "name": self.groups[gid]["name"],
                            "direct": bool(self.groups[gid].get("dm")), "participants": participants}
                           for gid, participants in chats.items()]
            users = [{"id": cid, "name": self.contacts[cid].get("name", ""), "last_seen": seen}
                     for cid, seen in seen_by_contact.items() if cid in self.contacts and now - seen <= ONLINE_SECONDS]
            users.sort(key=lambda user: user["last_seen"], reverse=True)
            return {"calls": calls, "group_chats": group_chats, "online_users": users}

    # ---------- 上線、來電 ----------
    def presence(self, contact_token, watch, name=None, lang=None, wait=0, live=None, fg=None, hidden=None):
        """上線回報。[wait] > 0 且給了 [live]（App 知道正在響的來電房間）：沒變就等（最多 PRESENCE_WAIT 秒），
        有新來電、來電取消、響到時間就馬上回，鈴聲才不會晚 20 秒才響、取消了還一直響。"""
        deadline = self.clock() + max(0.0, min(float(wait or 0), PRESENCE_WAIT))
        known = set(str(x) for x in live) if isinstance(live, list) else None
        with self.cond:
            me = self._contact(contact_token)
            # 不顯示上線狀態（使用者 2026-12-08）：照常回報（來電、推播要用），只是朋友看到的一律「不在線上」、沒有最後上線時間
            if me and hidden is not None and bool(self.contacts[me].get("hidden")) != bool(hidden):
                if hidden:
                    self.contacts[me]["hidden"] = True
                else:
                    self.contacts[me].pop("hidden", None)
                self._save()
            # App 在前面（fg）：長輪詢的這段時間來電直接回給它，不用推播；App 說到背景了 → 之後的來電要推播
            if me and fg is not None:
                if fg:
                    self.fg[me] = deadline + 5
                else:
                    self.fg.pop(me, None)
            while True:
                out = self._presence_once(contact_token, watch, name, lang)
                if me and fg and self.fg.get(me, 0) > self.clock():
                    self.fg[me] = max(self.fg[me], self.clock() + 8)   # 回了之後 App 馬上會再問
                now_live = {c["room"] for c in out["calls"] if c["live"]}
                if known is None or now_live != known or self.clock() >= deadline:
                    return out
                # 響著的來電：到時間（變成未接）也要回
                cid = out["me"]
                ends = [r["at"] + RING_SECONDS for r in self.rings.get(cid, []) if r["room"] in now_live]
                until = min([deadline] + ends)
                self.cond.wait(timeout=max(0.05, until - self.clock()))

    def _presence_once(self, contact_token, watch, name=None, lang=None):
        with self.cond:
            self._sweep()
            cid = self._contact(contact_token)
            if not cid:
                raise TalkError(401, "不認得這個通話身分")
            now = self.clock()
            self.seen.record(cid, now)
            c = self.contacts[cid]
            if name:
                c["name"] = str(name)[:30]
            if lang:
                c["lang"] = str(lang)[:20]
            peers = set(c.get("peers", []))
            out = set(c.get("req_out", []))
            status = {}
            watched = [str(w) for w in (watch or [])[:200]]
            seen_by_contact = self.seen.lookup({w for w in watched if w in peers})
            for w in watched:
                if w in peers and w in self.contacts:
                    t = None if self.contacts[w].get("hidden") else seen_by_contact.get(w)
                    status[w] = {"online": bool(t and now - t <= ONLINE_SECONDS), "seen": t,
                                 "name": self.contacts[w].get("name"), "lang": self.contacts[w].get("lang"),
                                 "uid": show_uid(self.contacts[w].get("uid")), "av": self.contacts[w].get("av", 0), "pv": self.contacts[w].get("pv", 0)}
                elif w in out and w in self.contacts:   # 我加了、對方還沒接受
                    status[w] = {"online": False, "pending": True, **{k: v for k, v in self._brief(w).items() if k != "id"}}
            requests = [self._brief(r) for r in c.get("req_in", []) if r in self.contacts]
            rings = [r for r in self.rings.get(cid, []) if now - r["at"] <= 24 * 3600]
            self.rings[cid] = rings[-20:]
            calls = []
            for r in rings:
                room = self.rooms.get(r["room"])
                live = bool(room and not room["ended"] and room["code"] and now - r["at"] <= RING_SECONDS)
                calls.append({**r, "live": live, "av": self.contacts.get(r.get("from"), {}).get("av", 0)})
            # A32：登山私下提醒（nudge）待收清單（只給被提醒者；不進群組 timeline）
            nudges = []
            for gg in self.groups.values():
                for n in (gg.get("nudges") or []):
                    if n.get("to") == cid and not n.get("acked"):
                        nudges.append({"id": n.get("id"), "from": n.get("from"),
                                       "fromName": n.get("fromName", ""), "kind": n.get("kind"),
                                       "at": n.get("at"), "gid": gg.get("id"), "eid": n.get("eid")})
            return {"me": cid, "uid": show_uid(self._uid(cid)), "av": c.get("av", 0), "peers": status, "calls": calls, "requests": requests,
                    "groups": self.group_seqs(cid), "group_invites": self.group_invites(cid),
                    "nudges": nudges[-20:]}

    # ---------- 來電推播（App 關掉也能響） ----------
    def set_push(self, contact_token, platform, token, env=None, chat=False, sound=None, photo=False, photo_auto=True, video=False, *, bundle=None):
        """登記這支手機的推播 token（platform：apns＝iOS VoIP、fcm＝Android）；token 空＝取消。每人最多 4 支。
        video：iOS 1.1.418 起視訊邀請像來電響（apns 收 VoIP 視訊邀請、apns-chat 不再收 k=video 的一般通知）。"""
        platform = str(platform or "")
        if platform not in ("apns", "apns-chat", "fcm"):
            raise TalkError(400, "不認得的推播平台")
        bundle = "app.bluemagpie.chat" if platform in ("apns", "apns-chat") and bundle == "app.bluemagpie.chat" else None
        token = str(token or "").strip()[:512]
        env = "sandbox" if env == "sandbox" else "prod"
        with self.cond:
            cid = self._contact(contact_token)
            if not cid:
                raise TalkError(401, "不認得這個通話身分")
            # 同一個 token 只屬於一個人（手機換帳號、重裝）
            for other in self.contacts.values():
                if other.get("push"):
                    other["push"] = [t for t in other["push"] if t["t"] != token]
            c = self.contacts[cid]
            lst = c.get("push", [])
            if token:
                lst = [t for t in lst if t["t"] != token] + [{"p": platform, "t": token, "env": env, "at": int(self.clock()),
                                                            **({"bundle": bundle} if bundle else {}),
                                                            "chat": platform in ("fcm", "apns-chat") and chat is True,
                                                            "photo": platform in ("fcm", "apns-chat") and photo is True,
                                                            "photo_auto": photo_auto is not False,
                                                            "video": platform in ("apns", "apns-chat") and video is True,
                                                            "sound": "DylanChatChime.caf" if platform == "apns-chat" and sound == "DylanChatChime.caf" else "default"}]
            else:
                lst = [t for t in lst if t["p"] != platform or t.get("bundle") != bundle]
            c["push"] = ([t for t in lst if t["p"] != "apns-chat"][-4:]
                         + [t for t in lst if t["p"] == "apns-chat"][-4:])
            self._save()
            return {"ok": True, "count": len(c["push"])}

    def drop_push(self, token):
        """推播服務說這個 token 失效了 → 刪掉。"""
        with self.cond:
            changed = False
            for c in self.contacts.values():
                if any(t["t"] == token for t in c.get("push", [])):
                    c["push"] = [t for t in c["push"] if t["t"] != token]
                    changed = True
            if changed:
                self._save()

    def _ring_push(self, to, ring):
        """在 self.cond 裡叫：對方的 App 不在前面 → 把來電推到他的手機（另一個執行緒送）。"""
        if not self.on_ring or self.fg.get(to, 0) > self.clock():
            return
        targets = [target for target in self.contacts.get(to, {}).get("push", []) if target["p"] != "apns-chat"]
        if not targets:
            return
        payload = {"t": "ring", "me": to, "room": ring["room"], "code": ring["code"], "from": ring["from"],
                   "name": ring["name"], "lang": ring["lang"], "at": ring["at"], "gname": ring.get("gname")}
        jobs = [(t, payload) for t in targets]
        threading.Thread(target=self.on_ring, args=(jobs,), daemon=True, name="talk-push").start()

    def dismiss(self, contact_token, room_id, decline=False):
        """看過的未接來電拿掉。[decline] = 響著的時候按「拒接」：一對一的通話結束，撥的人看到「對方拒接」。"""
        with self.cond:
            cid = self._contact(contact_token)
            if not cid:
                raise TalkError(401, "不認得這個通話身分")
            self.rings[cid] = [r for r in self.rings.get(cid, []) if r["room"] != str(room_id)]
            room = self.rooms.get(str(room_id))
            if decline and room and room.get("one") and room.get("ring_to") == cid and not room["ended"] and len(room["members"]) <= 1:
                self._end_room(room, "declined")
            self.cond.notify_all()
            return {"ok": True}

    def call(self, contact_token, to, name, lang, p2p=False):
        with self.cond:
            self._sweep()
            cid = self._contact(contact_token)
            if not cid:
                raise TalkError(401, "不認得這個通話身分")
            to = str(to)
            if to not in self.contacts.get(cid, {}).get("peers", []):
                raise TalkError(403, "只能打給通話過的對象")
            now = self.clock()
            if now - self.last_call.get(cid, 0) < CALL_GAP:
                raise TalkError(429, "打太快了，等幾秒再試")
            self.last_call[cid] = now
            c = self.contacts.setdefault(cid, {"peers": [], "hash": _hash(_rand(48))})
            c.setdefault("name", ((c.get("profile") or {}).get("name") or "") if isinstance(c.get("profile"), dict) else "")
            c.setdefault("lang", "")
            if name:
                c["name"] = str(name)[:30]
            if lang:
                c["lang"] = str(lang)[:20]
            self.seen.record(cid, now)
            room = self._new_room(c.get("dev"))
            room["one"] = True          # 一對一的來電（拒接、有人掛斷就整通結束）
            room["ring_to"] = to
            mid, token = self._add(room, c["name"], c["lang"], owner=True, contact=cid, p2p=p2p)
            self.rings.setdefault(to, []).append({"room": room["id"], "code": room["code"], "from": cid,
                                                   "name": c["name"], "lang": c["lang"], "at": now})
            self._ring_push(to, self.rings[to][-1])
            self.cond.notify_all()
            return {"room": room["id"], "code": room["code"], "member": mid, "token": token,
                    "members": self._public_members(room), "contact": {"id": cid}}

    # ---------- 群組 ----------
    def admin_stats(self):
        """只回傳彙總數字，不回傳身分、對話內容或存取碼。"""
        with self.cond:
            now = self.clock()
            online = sum(cid in self.contacts and now - seen <= ONLINE_SECONDS
                         for cid, seen in self.seen.lookup(self.contacts).items())
            friendships = {
                tuple(sorted((cid, peer)))
                for cid, contact in self.contacts.items()
                for peer in contact.get("peers", [])
                if peer != cid and peer in self.contacts
            }
            groups = [group for group in self.groups.values() if not group.get("dm")]
            cutoff = now - GROUP_KEEP
            messages = sum(
                msg.get("at", 0) >= cutoff and msg.get("kind") in set(CONTENT_KINDS)
                for group in groups for msg in group.get("msgs", [])
            )
            group_file_bytes = self.store.groups_bytes() if self.store is not None else 0
            return {"online": online, "friendships": len(friendships), "groups": len(groups),
                    "group_messages": messages, "group_file_bytes": group_file_bytes}

    def _load_groups(self):
        if self.store is not None:
            self.groups = self.store.load_groups()

    def _save_groups(self):
        if self.store is not None:
            self.store.save_groups(self.groups)

    def _me(self, contact_token):
        cid = self._contact(contact_token)
        if not cid:
            raise TalkError(401, "不認得這個通話身分")
        self.seen.record(cid, self.clock())
        return cid

    def _group(self, gid, cid):
        g = self.groups.get(str(gid))
        if not g or cid not in g["members"]:
            raise TalkError(404, "找不到這個群組")
        return g

    def group_is_member(self, cid, gid):
        """A19：只有群組成員可用群組媒體（server 先驗身分再呼叫）。"""
        with self.cond:
            g = self.groups.get(str(gid))
            if not g or g.get("dm") or cid not in g.get("members", []):
                raise TalkError(404, "找不到這個群組")
            return True

    @staticmethod
    def _group_kind(g):
        k = g.get("kind")
        return k if k in ("friend", "activity") else "friend"

    @staticmethod
    def _ensure_writable(g):
        if g.get("archived"):
            raise TalkError(409, "已封存，只能查看")

    @staticmethod
    def _archive_group_events(g, now_ms):
        for ev in g.get("events") or []:
            if (ev.get("status") or "open") in ("open", "confirmed", "draft"):
                ev["status"] = "archived"
                ev["archived_at"] = now_ms

    def group_call_info(self, cid, gid):
        """A26：帳號模式群組通話用：成員 [{contact,name}]（需為群組成員；一對一不可）。"""
        with self.cond:
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天不是群組")
            return {"id": g["id"], "name": g.get("name", ""),
                    "members": [{"contact": m, "name": self.contacts.get(m, {}).get("name", "")}
                                for m in g.get("members", [])]}

    def group_writable(self, cid, gid):
        """A22：上傳／寫入前檢查：需為成員且群組未封存。"""
        with self.cond:
            g = self.groups.get(str(gid))
            if not g or g.get("dm") or cid not in g.get("members", []):
                raise TalkError(404, "找不到這個群組")
            self._ensure_writable(g)
            return True

    def _gtrim(self, g):
        cut = self.clock() - GROUP_KEEP
        g["msgs"] = [m for m in g["msgs"] if m["at"] >= cut][-MAX_GROUP_MSGS:]
        if g.get("reacts"):
            alive = {str(m["seq"]) for m in g["msgs"]}
            g["reacts"] = {k: v for k, v in g["reacts"].items() if k in alive and v}

    def _gpost(self, g, cid, kind, **fields):
        g["seq"] += 1
        c = self.contacts.get(cid, {})
        m = {"seq": g["seq"], "from": cid, "name": c.get("name", ""), "lang": c.get("lang", ""), "kind": kind,
             "at": self.clock(), **{k: v for k, v in fields.items() if v is not None}}
        g["msgs"].append(m)
        self._gtrim(g)
        self.cond.notify_all()
        return m

    def _event_view(self, g, ev):
        conf = set(ev.get("confirmed") or [])
        return {"id": ev.get("id"), "title": ev.get("title", ""), "at": ev.get("at"),
                "confirmed": sum(1 for m in g.get("members", []) if m in conf),
                "total": len(g.get("members", []))}

    def _gbrief(self, g, viewer=None):
        now_ms = int(self.clock() * 1000)
        events = [e for e in (g.get("events") or [])
                  if isinstance(e.get("at"), int) and e.get("at") >= now_ms
                  and (e.get("status") or "open") not in ("cancelled", "archived", "draft")]
        next_event = None
        if events:
            next_event = self._event_view(g, min(events, key=lambda e: e["at"]))
        pending = []
        if viewer and viewer in g.get("members", []):
            for ev in events:
                if viewer not in (ev.get("confirmed") or []) and viewer not in (ev.get("declined") or []):
                    pending.append({"kind": "confirm", "text": ev.get("title", ""),
                                    "event_id": ev.get("id")})
        return {"id": g["id"], "name": g["name"], "owner": g["owner"], "seq": g["seq"], "dm": bool(g.get("dm")),
                "kind": self._group_kind(g),
                "can_host": g.get("can_host") or "all",
                "pinned_samples": list(g.get("pinned_samples") or []),
                "event_date": g.get("event_date"),
                "archived": bool(g.get("archived")),
                "archived_at": g.get("archived_at"),
                "dissolved": bool(g.get("dissolved")),
                "dissolved_at": g.get("dissolved_at"),
                "members": [self._brief(m) for m in g["members"] if m in self.contacts],
                "invited": [self._brief(m) for m in g.get("invited", []) if m in self.contacts],
                # 每個成員看到第幾則（已讀）、每則的表情回應 {seq: {成員: 表情}}
                "reads": {m: n for m, n in g.get("reads", {}).items() if m in g["members"]},
                "reacts": g.get("reacts", {}),
                "next_event": next_event, "pending": pending}

    def _check_friends(self, cid, ids):
        peers = set(self.contacts[cid].get("peers", []))
        out = []
        for i in ids or []:
            i = str(i)
            if i == cid or i in out:
                continue
            if i not in peers or i not in self.contacts:
                raise TalkError(403, "只能加自己的好友")
            out.append(i)
        return out

    @staticmethod
    def _group_settings_fields(g, body, *, creating=False):
        """A17：群組設定欄位（can_host／pinned_samples／event_date／archived…）驗證並寫入 g。"""
        if not isinstance(body, dict):
            raise TalkError(400, "格式不對")
        if "can_host" in body:
            v = body.get("can_host")
            if v not in ("all", "admin"):
                raise TalkError(400, "權限設定不對")
            g["can_host"] = v
        if "pinned_samples" in body:
            v = body.get("pinned_samples")
            if not isinstance(v, list) or len(v) > 20:
                raise TalkError(400, "釘選樣本不對")
            out = []
            for x in v:
                if not isinstance(x, str) or x not in GROUP_SAMPLES:
                    raise TalkError(400, "釘選樣本不對")
                if x not in out:
                    out.append(x)
            g["pinned_samples"] = out
        if "event_date" in body:
            v = body.get("event_date")
            if v in (None, ""):
                g["event_date"] = None
            elif type(v) is int and v > 0:
                g["event_date"] = v
            elif isinstance(v, str) and re.fullmatch(r"\d{4}-\d{2}-\d{2}", v):
                g["event_date"] = v
            else:
                raise TalkError(400, "活動日期不對")
        if "archived" in body:
            v = body.get("archived")
            if not isinstance(v, bool):
                raise TalkError(400, "封存設定不對")
            g["archived"] = v
            if v:
                g["archived_at"] = g.get("archived_at") or int(time.time() * 1000)
            else:
                g["archived_at"] = None
        if creating:
            g.setdefault("can_host", "all")
            g.setdefault("pinned_samples", [])
            g.setdefault("event_date", None)
            g.setdefault("archived", False)
            g.setdefault("archived_at", None)
        return g

    def create_group(self, contact_token, name, members, kind=None, extra=None):
        with self.cond:
            cid = self._me(contact_token)
            kind = "friend" if kind in (None, "") else kind
            if kind not in GROUP_KINDS:
                raise TalkError(400, "群組分類不對（只收 friend／activity）")
            mine = [g for g in self.groups.values() if cid in g["members"] and not g.get("dm")]
            if len(mine) >= MAX_GROUPS:
                raise TalkError(429, "群組太多了")
            others = self._check_friends(cid, members)
            if not others:
                raise TalkError(400, "至少要選一位好友")
            if len(others) + 1 > MAX_GROUP_MEMBERS:
                raise TalkError(400, "群組最多 6 人")
            gid = _rand(10)
            # 其他人先是「邀請中」，對方接受才加入（看得到訊息、會響）
            g = {"id": gid, "name": (str(name or "").strip()[:40] or "群組"), "owner": cid,
                 "members": [cid], "invited": others, "created": self.clock(), "seq": 0, "msgs": [],
                 "kind": kind}
            self._group_settings_fields(g, extra or {}, creating=True)
            self.groups[gid] = g
            self._gpost(g, cid, "created")
            for m in others:
                self._gpost(g, cid, "invite", who=m, who_name=self.contacts[m].get("name", ""))
            self._save_groups()
            self._push_group_invites(g, others)
            return self._gbrief(g, cid)

    def list_groups(self, contact_token):
        with self.cond:
            cid = self._me(contact_token)
            return {"groups": [self._gbrief(g, cid) for g in self.groups.values() if cid in g["members"]]}

    def group_add(self, contact_token, gid, members):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一的聊天不能加人")
            self._ensure_writable(g)
            inv = g.setdefault("invited", [])
            new = [m for m in self._check_friends(cid, members) if m not in g["members"] and m not in inv]
            if len(g["members"]) + len(inv) + len(new) > MAX_GROUP_MEMBERS:
                raise TalkError(400, "群組最多 6 人")
            for m in new:
                inv.append(m)
                self._gpost(g, cid, "invite", who=m, who_name=self.contacts[m].get("name", ""))
            self._save_groups()
            self._push_group_invites(g, new)
            return self._gbrief(g, cid)

    def _push_group_invites(self, group, recipients):
        """Invitation recipients are not members yet, so ordinary chat pushes exclude them."""
        if not self.on_chat:
            return
        jobs = []
        for member in recipients:
            payload = {"t": "group_invite", "me": member, "gid": group["id"], "seq": group["seq"]}
            jobs.extend((target, payload) for target in self.contacts.get(member, {}).get("push", [])
                        if target["p"] in ("fcm", "apns-chat") and target.get("chat"))
        if jobs:
            self.on_chat(jobs)

    def group_answer(self, contact_token, gid, accept):
        """接受／拒絕群組邀請。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self.groups.get(str(gid))
            if not g or cid not in g.get("invited", []):
                raise TalkError(404, "沒有這個群組邀請")
            if accept:
                self._ensure_writable(g)
            g["invited"].remove(cid)
            if accept:
                if len(g["members"]) >= MAX_GROUP_MEMBERS:
                    raise TalkError(400, "群組最多 6 人")
                g["members"].append(cid)
                self._gpost(g, cid, "join")
            else:
                self._gpost(g, cid, "decline")
            self._save_groups()
            return self._gbrief(g, cid) if accept else {"ok": True}

    def group_invites(self, cid):
        out = []
        for g in self.groups.values():
            if cid in g.get("invited", []) and not g.get("archived"):
                o = self.contacts.get(g["owner"], {})
                out.append({"id": g["id"], "name": g["name"], "kind": self._group_kind(g),
                            "members_count": len(g["members"]),
                            "from": g["owner"], "from_name": o.get("name", ""),
                            "av": o.get("av", 0), "members": [self.contacts[m].get("name", "") for m in g["members"] if m in self.contacts]})
        return out

    def group_preview(self, contact_token, code):
        """A18：加入前預覽（不加入）。code＝群組 id（邀請碼／QR 用）。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self.groups.get(str(code or ""))
            if not g or g.get("dm"):
                raise TalkError(404, "找不到這個群組")
            o = self.contacts.get(g["owner"], {})
            return {"id": g["id"], "name": g["name"], "kind": self._group_kind(g),
                    "from": g["owner"], "from_name": o.get("name", ""),
                    "members_count": len(g["members"]),
                    "members": [self.contacts[m].get("name", "") for m in g["members"] if m in self.contacts],
                    "invited_to_me": cid in g.get("invited", [])}

    def group_join(self, contact_token, code):
        """A18：用邀請碼加入群組（好友群／活動團皆可；活動團不檢查好友）。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self.groups.get(str(code or ""))
            if not g or g.get("dm"):
                raise TalkError(404, "找不到這個群組")
            if cid in g["members"]:
                return self._gbrief(g, cid)
            if g.get("archived"):
                raise TalkError(409, "已封存，只能查看")
            if len(g["members"]) >= MAX_GROUP_MEMBERS:
                raise TalkError(400, "群組最多 6 人")
            if cid in g.get("invited", []):
                g["invited"].remove(cid)
            g["members"].append(cid)
            self._gpost(g, cid, "join")
            self._save_groups()
            return self._gbrief(g, cid)

    def account_chats(self, identity):
        """帳號一對一對話清單（A3）：照最後訊息時間新到舊；帶 unread（A5）與 peer_read。

        last.at 是毫秒 timestamp；text 取該則 text（沒有就空字串）；沒有訊息的聊天室不列。
        """
        with self.cond:
            cid = identity["contact"]
            chats = []
            for g in self.groups.values():
                if not g.get("dm") or cid not in g.get("members", []):
                    continue
                peer = next((m for m in g["members"] if m != cid), None)
                if not peer:
                    continue
                msgs = g.get("msgs") or []
                if not msgs:
                    continue
                last = msgs[-1]
                pc = self.contacts.get(peer, {})
                pprof = pc.get("profile") if isinstance(pc.get("profile"), dict) else {}
                name = str(pprof.get("name") or pc.get("name") or "")
                reads = g.get("reads", {})
                my_read = int(reads.get(cid, 0) or 0)
                peer_read = int(reads.get(peer, 0) or 0)
                unread = sum(1 for m in msgs if m.get("from") == peer
                             and int(m.get("seq", 0)) > my_read)
                chats.append({"peer": peer, "name": name,
                              "last": {"seq": last.get("seq"), "from": last.get("from"),
                                       "kind": last.get("kind"), "text": last.get("text") or "",
                                       "at": int(float(last.get("at", 0)) * 1000)},
                              "unread": unread, "peer_read": peer_read})
            chats.sort(key=lambda x: x["last"]["at"], reverse=True)
            return {"chats": chats}

    def account_read(self, identity, body):
        """帳號一對一已讀回報（A5）：POST /v1/accounts/messages/read {peer, seq}。

        seq 只往前（同 group_read）；peer 要是好友。回 my_read（我已讀到）與 peer_read（對方已讀到）。
        還沒有聊天室 → 不建立，回 0／0。已讀更新會 bump 群組版本讓長輪詢看到。
        """
        cid, peer = identity["contact"], body.get("peer")
        if not isinstance(peer, str) or peer == cid or peer not in identity["friends"]:
            raise TalkError(403, "只能傳給自己的好友")
        seq = body.get("seq")
        if type(seq) is not int or seq < 0:
            raise TalkError(400, "不正確的訊息識別碼")
        with self.cond:
            g = next((x for x in self.groups.values()
                      if x.get("dm") and set(x.get("members", [])) == {cid, peer}), None)
            if g is None:
                return {"ok": True, "seq": 0, "my_read": 0, "peer_read": 0}
            self._gtrim(g)
            seq = min(seq, int(g.get("seq", 0)))
            reads = g.setdefault("reads", {})
            if seq > int(reads.get(cid, 0) or 0):
                reads[cid] = seq
                self._bump(g)
                self._save_groups()
            return {"ok": True, "seq": int(reads.get(cid, 0) or 0),
                    "my_read": int(reads.get(cid, 0) or 0),
                    "peer_read": int(reads.get(peer, 0) or 0)}

    def account_dm(self, identity, body):
        """帳號專用的好友私訊端點（POST /v1/accounts/dm 用）。

        identity 由 account_api.friends(token) 現查（contact 與 friends 清單），不信任 body 的身分。
        只能傳給自己的好友（非好友／自己 → 403）；after 非負整數、text 要有 client → 400。
        用暫時的隨機 handle 走既有 open_dm／group_post／group_poll（不把裝置憑證寫進 contacts／存檔）。
        回傳 group_poll 的結果（msgs／seq…），no-store。
        """
        cid, peer = identity["contact"], body.get("peer")
        if not isinstance(peer, str) or peer == cid or peer not in identity["friends"]:
            raise TalkError(403, "只能傳給自己的好友")
        after = body.get("after", 0)
        if type(after) is not int or after < 0:
            raise TalkError(400, "格式不對")
        with self.cond:
            for who in (cid, peer):
                self.contacts.setdefault(who, {"name": who, "lang": "zh-TW", "peers": [],
                                               "hash": _hash(_rand(48))})
            self.contacts[cid]["peers"] = list(identity["friends"])
            handle = _rand(48)
            digest = _hash(handle)
            self.by_hash[digest] = cid
            try:
                gid = self.open_dm(handle, peer)["id"]
                # A11：比照 group_post 支援 text／sticker／location／voice＋re（回覆）；舊 App 只送 text。
                has_msg = any(k in body for k in ("kind", "text", "sticker", "lat"))
                if has_msg:
                    kind = str(body.get("kind") or "text")
                    if kind == "text":
                        if not isinstance(body.get("text"), str) or not body.get("client"):
                            raise TalkError(400, "訊息格式不對")
                        msg = {"kind": "text", "text": body["text"], "client": body["client"]}
                        for key in ("lang", "src", "translated", "re"):
                            if key in body:
                                msg[key] = body[key]
                        if "lang" not in msg:
                            prof = self.contacts.get(cid, {}).get("profile") or {}
                            langs = prof.get("langs") if isinstance(prof, dict) else None
                            if isinstance(langs, list) and langs:
                                msg["lang"] = langs[0]
                    elif kind == "voice":
                        msg = {"kind": "voice", "text": body.get("text"), "client": body.get("client")}
                        for key in ("lang", "dur", "src", "translated", "re"):
                            if key in body:
                                msg[key] = body[key]
                    elif kind == "sticker":
                        msg = {"kind": "sticker", "sticker": body.get("sticker"),
                               "client": body.get("client"), "re": body.get("re")}
                        if "pack" in body:                       # A12：跨端貼圖包（pack/sticker）
                            msg["pack"] = body.get("pack")
                    elif kind == "location":
                        msg = {"kind": "location", "lat": body.get("lat"), "lon": body.get("lon"),
                               "acc": body.get("acc"), "place": body.get("place")}
                        for key in ("live", "until", "session"):   # A16：連續分享位置（選填）
                            if key in body:
                                msg[key] = body[key]
                    elif kind in ("photo", "video"):
                        msg = {"kind": kind, "media_id": body.get("media_id"),
                               "client": body.get("client"), "re": body.get("re"),
                               "thumb": bool(body.get("thumb"))}
                        for key in ("width", "height", "dur"):
                            if key in body and body.get(key) is not None:
                                msg[key] = body.get(key)
                    else:
                        raise TalkError(400, "不支援這種訊息")
                    self.group_post(handle, gid, msg)
                res = self.group_poll(handle, gid, after, 0)
                res["gid"] = gid
                res["my_read"] = int((res.get("reads") or {}).get(cid, 0) or 0)
                res["peer_read"] = int((res.get("reads") or {}).get(peer, 0) or 0)
                return res
            finally:
                self.by_hash.pop(digest, None)

    def account_recall(self, identity, body):
        """帳號一對一收回訊息（A11）：POST /v1/accounts/dm/recall {peer, seq}。

        行為同 group_recall：只能收回自己的 text／sticker 訊息（該則變 kind='recalled'、移掉 text／sticker），
        並留一則 kind='recall' 系統訊息；找不到／不是自己的 → 404；seq 非整數 → 400；非好友 → 403。
        """
        cid, peer = identity["contact"], body.get("peer")
        if not isinstance(peer, str) or peer == cid or peer not in identity["friends"]:
            raise TalkError(403, "只能傳給自己的好友")
        seq = body.get("seq")
        if type(seq) is not int:
            raise TalkError(400, "不正確的訊息識別碼")
        with self.cond:
            g = next((x for x in self.groups.values()
                      if x.get("dm") and set(x.get("members", [])) == {cid, peer}), None)
            if g is None:
                raise TalkError(404, "找不到可收回的訊息")
            self._gtrim(g)
            original = next((m for m in g["msgs"] if m["seq"] == seq), None)
            if original is None or original.get("from") != cid \
                    or original.get("kind") not in ("text", "sticker", "photo", "video", "recalled"):
                raise TalkError(404, "找不到可收回的訊息")
            if original.get("kind") == "recalled":
                return {"ok": True}
            now = self.clock()
            sent = [t for t in self.group_sent.get(cid, []) if now - t < 1.0]
            if len(sent) >= GROUP_PER_SEC:
                raise TalkError(429, "送太快了")
            self.group_sent[cid] = sent + [now]
            for key in ("text", "sticker", "pack", "media_id", "width", "height", "dur", "thumb"):
                original.pop(key, None)
            original["kind"] = "recalled"
            self._gpost(g, cid, "recall", who=f"msg:{seq}")
            self._save_groups()
            return {"ok": True}

    def account_react(self, identity, body):
        """A15：帳號一對一表情回應（POST /v1/accounts/dm/react {peer,seq,emoji}；空 emoji＝取消）。"""
        cid, peer = identity["contact"], body.get("peer")
        if not isinstance(peer, str) or peer == cid or peer not in identity["friends"]:
            raise TalkError(403, "只能傳給自己的好友")
        seq = body.get("seq")
        emoji = body.get("emoji") or ""
        if type(seq) is not int:
            raise TalkError(400, "不正確的訊息識別碼")
        if not isinstance(emoji, str) or (emoji and emoji not in REACTIONS):
            raise TalkError(400, "不支援這個表情")
        with self.cond:
            g = next((x for x in self.groups.values()
                      if x.get("dm") and set(x.get("members", [])) == {cid, peer}), None)
            if g is None:
                raise TalkError(404, "找不到這則訊息")
            self._gtrim(g)
            if not any(m["seq"] == seq and m.get("kind") in CONTENT_KINDS for m in g["msgs"]):
                raise TalkError(404, "找不到這則訊息")
            now = self.clock()
            sent = [t for t in self.group_sent.get(cid, []) if now - t < 1.0]
            if len(sent) >= GROUP_PER_SEC:
                raise TalkError(429, "送太快了")
            self.group_sent[cid] = sent + [now]
            mine = g.setdefault("reacts", {}).setdefault(str(seq), {})
            if emoji:
                mine[cid] = emoji
            else:
                mine.pop(cid, None)
            if not mine:
                g["reacts"].pop(str(seq), None)
            self._save_groups()
            self._bump(g)
            return {"reacts": g.get("reacts", {}).get(str(seq), {})}

    def open_dm(self, contact_token, to):
        """一對一聊天（打字、貼圖、位置）：好友之間一個固定的聊天室，不用邀請。"""
        with self.cond:
            cid = self._me(contact_token)
            to = str(to)
            self._check_friends(cid, [to])
            for g in self.groups.values():
                if g.get("dm") and set(g["members"]) == {cid, to}:
                    return self._gbrief(g, cid)
            mine = [g for g in self.groups.values() if cid in g["members"]]
            if len(mine) >= MAX_GROUPS + 200:
                raise TalkError(429, "聊天室太多了")
            gid = _rand(10)
            g = {"id": gid, "name": "", "owner": cid, "members": [cid, to], "invited": [], "dm": True,
                 "created": self.clock(), "seq": 0, "msgs": []}
            self.groups[gid] = g
            self._save_groups()
            return self._gbrief(g, cid)

    def group_leave(self, contact_token, gid, body=None):
        """A31：退出群組；owner 需先轉讓或解散（409 owner_must_transfer_or_dissolve）。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一的聊天不能退出")
            if g.get("owner") == cid:
                raise TalkError(409, "owner_must_transfer_or_dissolve")
            name = self.contacts.get(cid, {}).get("name", "")
            g["members"].remove(cid)
            for ev in g.get("events") or []:
                if cid in (ev.get("confirmed") or []):
                    ev["confirmed"].remove(cid)
                if cid in (ev.get("declined") or []):
                    ev["declined"].remove(cid)
            self._gpost(g, cid, "leave", who=cid, who_name=name, whoName=name,
                        text=f"{name or '成員'} 離開群組")
            self._bump(g)
            self._save_groups()
            return {"ok": True}

    def group_transfer(self, contact_token, gid, body):
        """A31：轉讓群主／主辦人 {to}；只有現任 owner；to 需為目前成員。回 {group}。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一的聊天不能轉讓")
            if g.get("owner") != cid:
                raise TalkError(403, "只有群組建立者可以轉讓")
            if g.get("archived"):
                raise TalkError(409, "已封存，只能查看")
            to = str((body or {}).get("to") or "") if isinstance(body, dict) else ""
            if not to or to not in g.get("members", []):
                raise TalkError(400, "接手的人不在群組裡")
            if to == cid:
                raise TalkError(400, "不能轉讓給自己")
            g["owner"] = to
            nm = self.contacts.get(to, {}).get("name", "")
            self._gpost(g, cid, "transfer", who=to, who_name=nm, whoName=nm,
                        text=f"群主已轉讓給 {nm or '成員'}")
            self._bump(g)
            self._save_groups()
            return {"group": self._gbrief(g, cid), "ok": True}

    def group_dissolve(self, contact_token, gid, body=None):
        """A31：解散全群（只有 owner）→ archived＋dissolved；不刪資料列、不可復原。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一的聊天不能解散")
            if g.get("owner") != cid:
                raise TalkError(403, "只有群組建立者可以解散")
            if g.get("dissolved"):
                return {"ok": True, "group": self._gbrief(g, cid)}
            now_ms = int(self.clock() * 1000)
            g["archived"] = True
            g["archived_at"] = g.get("archived_at") or now_ms
            g["dissolved"] = True
            g["dissolved_at"] = now_ms
            self._archive_group_events(g, now_ms)
            self._gpost(g, cid, "dissolve", text="群組已解散")
            self._bump(g)
            self._save_groups()
            return {"ok": True, "group": self._gbrief(g, cid)}

    def group_remove(self, contact_token, gid, member):
        """建立者把成員移出群組，或收回還沒接受的邀請。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一的聊天不能移除成員")
            self._ensure_writable(g)
            if g["owner"] != cid:
                raise TalkError(403, "只有建立群組的人可以移除成員")
            m = str(member or "")
            if m == cid:
                raise TalkError(400, "要離開請用退出群組")
            if m in g["members"]:
                g["members"].remove(m)
            elif m in g.get("invited", []):
                g["invited"].remove(m)
            else:
                raise TalkError(404, "這個人不在群組裡")
            self._gpost(g, cid, "remove", who=m, who_name=self.contacts.get(m, {}).get("name", ""))
            self._save_groups()
            return self._gbrief(g, cid)

    def group_rename(self, contact_token, gid, name, extra=None):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一的聊天不能改名")
            self._ensure_writable(g)
            n = str(name or "").strip()[:40]
            settings = extra if isinstance(extra, dict) else {}
            has_settings = any(k in settings for k in ("can_host", "pinned_samples", "event_date", "archived"))
            if not n and not has_settings:
                raise TalkError(400, "群組名稱不能空白")
            if n:
                g["name"] = n
                self._gpost(g, cid, "rename", text=n)
            if has_settings:
                self._group_settings_fields(g, settings)
            self._save_groups()
            return self._gbrief(g, cid)

    def group_settings(self, contact_token, gid, body):
        """A17／A22：更新群組設定 {can_host, pinned_samples, event_date, archived}；kind 不可改。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一的聊天不能改設定")
            self._ensure_writable(g)
            if "kind" in body and body.get("kind") != self._group_kind(g):
                raise TalkError(400, "群組種類不能改")
            was_archived = bool(g.get("archived"))
            if g.get("dissolved") and "archived" in body and not body.get("archived"):
                raise TalkError(409, "已解散，不能復原")
            self._group_settings_fields(g, body)
            if g.get("archived") and not was_archived:
                now_ms = int(self.clock() * 1000)
                g["archived_at"] = g.get("archived_at") or now_ms
                self._archive_group_events(g, g["archived_at"])
            self._bump(g)
            self._save_groups()
            return self._gbrief(g, cid)

    def group_archive(self, contact_token, gid, archived=True):
        """A22：整團封存／解封（只有 owner）；封存時未結束活動一併 archived，之後唯讀。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天不能封存")
            if g["owner"] != cid:
                raise TalkError(403, "只有群組建立者可以封存")
            if archived:
                if not g.get("archived"):
                    now_ms = int(self.clock() * 1000)
                    g["archived"] = True
                    g["archived_at"] = now_ms
                    self._archive_group_events(g, now_ms)
            else:
                if g.get("dissolved"):
                    raise TalkError(409, "已解散，不能復原")
                g["archived"] = False
                g["archived_at"] = None
            self._bump(g)
            self._save_groups()
            return self._gbrief(g, cid)

    def group_post(self, contact_token, gid, body):
        """送一則：kind = text（text）/ voice（text＝聽寫、dur）/ sticker（sticker 代號）/ location（lat、lon、acc、place）/
        video（視訊邀請，沒有內容）/ videoend（state＝ended／cancelled，標到最後一則視訊邀請）。text、voice、sticker 可以帶 re（回覆哪一則的 seq）。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            self._ensure_writable(g)
            previous = deepcopy(g) if self.chat_outbox else None
            self._gtrim(g)
            client = body.get("client")
            if client is not None:
                if not isinstance(client, str) or not re.fullmatch(r"[0-9a-f]{32}", client):
                    raise TalkError(400, "不正確的訊息識別碼")
                prior = next((m for m in g["msgs"] if m["from"] == cid and m.get("client") == client), None)
                if prior:
                    return {"seq": prior["seq"]}
            now = self.clock()
            sent = [t for t in self.group_sent.get(cid, []) if now - t < 1.0]
            if len(sent) >= GROUP_PER_SEC:
                raise TalkError(429, "送太快了")
            self.group_sent[cid] = sent + [now]
            kind = str(body.get("kind") or "text")
            src = str(body.get("src") or "").strip()
            src = src if LANG_RE.fullmatch(src) else None
            translated = body.get("translated")
            translated = (translated.strip()[:MAX_GROUP_TEXT]
                          if isinstance(translated, str) and translated.strip() else None)
            if kind == "text":
                text = str(body.get("text") or "").strip()
                if not text:
                    raise TalkError(400, "訊息是空的")
                # 這則的語言（傳送端偵測打的字）：只收像 en、zh-TW、nan-TW 的代碼；沒給就用對方設定的說話語言
                lang = str(body.get("lang") or "").strip()
                lang = lang if LANG_RE.fullmatch(lang) else None
                m = self._gpost(g, cid, "text", text=text[:MAX_GROUP_TEXT], lang=lang, client=client,
                                src=src, translated=translated, re=self._reply_to(g, body))
            elif kind == "voice":
                # 語音訊息：手機先轉成文字（text＝聽寫結果、dur＝秒數），收件人看到文字＋翻譯，可以唸出來
                text = str(body.get("text") or "").strip()
                if not text:
                    raise TalkError(400, "訊息是空的")
                lang = str(body.get("lang") or "").strip()
                lang = lang if LANG_RE.fullmatch(lang) else None
                dur = body.get("dur")
                dur = max(1, min(MAX_VOICE_SECONDS, int(dur))) if isinstance(dur, (int, float)) and not isinstance(dur, bool) else None
                m = self._gpost(g, cid, "voice", text=text[:MAX_GROUP_TEXT], lang=lang, dur=dur, client=client,
                                src=src, translated=translated, re=self._reply_to(g, body))
            elif kind == "sticker":
                st = str(body.get("sticker") or "").strip()
                if not st or len(st) > STICKER_RE:
                    raise TalkError(400, "貼圖不對")
                pack = str(body.get("pack") or "").strip()
                pack = pack if re.fullmatch(r"[A-Za-z0-9_-]{1,64}", pack) else None
                m = self._gpost(g, cid, "sticker", sticker=st, pack=pack, client=client,
                                re=self._reply_to(g, body))
            elif kind == "location":
                try:
                    lat, lon = float(body.get("lat")), float(body.get("lon"))
                except (TypeError, ValueError):
                    raise TalkError(400, "位置不對")
                if not (-90 <= lat <= 90 and -180 <= lon <= 180):
                    raise TalkError(400, "位置不對")
                acc = body.get("acc")
                extra_loc = {}
                if isinstance(body.get("live"), bool):
                    extra_loc["live"] = body["live"]
                if type(body.get("until")) is int and body["until"] > 0:
                    extra_loc["until"] = body["until"]
                if isinstance(body.get("session"), str) and body["session"].strip():
                    extra_loc["session"] = body["session"].strip()[:64]
                m = self._gpost(g, cid, "location", lat=round(lat, 6), lon=round(lon, 6),
                                acc=int(acc) if isinstance(acc, (int, float)) else None,
                                place=str(body.get("place") or "")[:80] or None, **extra_loc)
            elif kind in ("photo", "video") and body.get("media_id"):
                # A14：帳號一對一媒體訊息（photo／video）；media_id 由帳號服務驗證所有權/存在
                media_id = str(body.get("media_id") or "").strip()
                if not re.fullmatch(r"[0-9a-fA-F-]{36}", media_id):
                    raise TalkError(400, "媒體格式不對")
                fields = {"media_id": media_id, "thumb": bool(body.get("thumb"))}
                for key in ("width", "height"):
                    val = body.get(key)
                    if type(val) is int and val > 0:
                        fields[key] = val
                dur = body.get("dur")
                if type(dur) in (int, float) and not isinstance(dur, bool) and 0 <= dur <= 3600:
                    fields["dur"] = dur
                m = self._gpost(g, cid, kind, client=client, re=self._reply_to(g, body), **fields)
            elif kind == "video":
                # 視訊邀請（聊天直連的視訊）：放進對話、推播「邀請你視訊」（使用者 2026-12-07）
                m = self._gpost(g, cid, "video", client=client)
            elif kind == "videoend":
                # 視訊結束：標到最後一則還沒結果的視訊邀請上（ended＝有人加入過、cancelled＝沒人加入），
                # 雙方的邀請卡改成「已結束／已取消」；不推播（使用者 2026-12-08）
                state = body.get("state")
                if state not in ("ended", "cancelled"):
                    raise TalkError(400, "不正確的狀態")
                target = next((x for x in reversed(g["msgs"]) if x["kind"] == "video"), None)
                if target is None or target.get("state"):
                    return {"seq": None}
                target["state"] = state
                m = self._gpost(g, cid, "videoend", re=target["seq"], state=state)
                self._save_groups()
                return {"seq": m["seq"]}
            else:
                raise TalkError(400, "不支援這種訊息")
            jobs = []
            if self.on_chat or self.chat_outbox:
                for member in g["members"]:
                    if member == cid:
                        continue
                    payload = {"t": "chat", "me": member, "gid": gid, "seq": m["seq"]}
                    if kind == "video":
                        # at：手機收到太晚（例如剛開機才收到）就不當來電響
                        payload["k"] = "video"
                        payload["at"] = m["at"]
                    targets = self.contacts.get(member, {}).get("push", [])
                    ring = kind == "video" and any(t["p"] == "apns" and t.get("video") for t in targets)
                    if ring:
                        # iOS 1.1.418 起：視訊邀請走 VoIP 推播 → CallKit 響（App 沒開也響），一般通知就不送那幾支
                        voip = {"t": "video", "me": member, "gid": gid, "seq": m["seq"], "at": m["at"], "from": cid,
                                "name": self.contacts.get(cid, {}).get("name") or "", "gname": None if g.get("dm") else g.get("name")}
                        jobs.extend((target, voip) for target in targets if target["p"] == "apns" and target.get("video"))
                    jobs.extend((target, payload) for target in targets if target["p"] in ("fcm", "apns-chat") and target.get("chat")
                                and not (ring and target["p"] == "apns-chat" and target.get("video")))
            if self.chat_outbox:
                try:
                    self.store.save_groups_with_chat(self.groups, jobs)
                except Exception:
                    self.groups[gid] = previous
                    self.group_sent[cid] = sent
                    raise
            else:
                self._save_groups()
                if jobs and self.on_chat:
                    self.on_chat(jobs)
            return {"seq": m["seq"]}

    @staticmethod
    def _reply_to(g, body):
        """回覆哪一則（re＝那則的 seq）：要是群組裡還在、看得到內容的訊息，不然就當沒回覆。"""
        re_ = body.get("re")
        if type(re_) is not int:
            return None
        return re_ if any(m["seq"] == re_ and m["kind"] in CONTENT_KINDS for m in g["msgs"]) else None

    def _bump(self, g):
        self.group_ver[g["id"]] = self.group_ver.get(g["id"], 0) + 1
        self.cond.notify_all()

    def group_react(self, contact_token, gid, body):
        """長按訊息按表情：{seq, emoji}；emoji 空字串 = 取消。不算新訊息（不增加未讀、不推播）。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            self._ensure_writable(g)
            self._gtrim(g)
            seq, emoji = body.get("seq"), body.get("emoji") or ""
            if type(seq) is not int or not any(m["seq"] == seq and m["kind"] in CONTENT_KINDS for m in g["msgs"]):
                raise TalkError(404, "找不到這則訊息")
            if emoji and emoji not in REACTIONS:
                raise TalkError(400, "不支援這個表情")
            now = self.clock()
            sent = [t for t in self.group_sent.get(cid, []) if now - t < 1.0]
            if len(sent) >= GROUP_PER_SEC:
                raise TalkError(429, "送太快了")
            self.group_sent[cid] = sent + [now]
            mine = g.setdefault("reacts", {}).setdefault(str(seq), {})
            if emoji:
                mine[cid] = emoji
            else:
                mine.pop(cid, None)
            if not mine:
                g["reacts"].pop(str(seq), None)
            self._save_groups()
            self._bump(g)
            return {"reacts": g.get("reacts", {}).get(str(seq), {})}

    def group_read(self, contact_token, gid, body):
        """我看到第幾則（已讀）：{seq}。只會往前，不會倒退。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            seq = body.get("seq")
            if type(seq) is not int or seq < 0:
                raise TalkError(400, "不正確的訊息識別碼")
            seq = min(seq, g["seq"])
            reads = g.setdefault("reads", {})
            if seq > reads.get(cid, 0):
                reads[cid] = seq
                self._save_groups()
                self._bump(g)
            return {"ok": True}

    def group_recall(self, contact_token, gid, body):
        with self.cond:
            cid = self._me(contact_token)
            group = self._group(gid, cid)
            self._gtrim(group)
            seq, photo = body.get("seq"), body.get("photo")
            original = None
            if type(seq) is int and photo is None:
                original = next((m for m in group["msgs"] if m["seq"] == seq), None)
                if original is None or original["from"] != cid \
                        or original["kind"] not in ("text", "sticker", "photo", "video", "recalled"):
                    raise TalkError(404, "找不到可收回的訊息")
                if original["kind"] == "recalled":
                    return {"ok": True}
                target = f"msg:{seq}"
            elif seq is None and isinstance(photo, str) and re.fullmatch(r"[0-9a-f]{32}", photo):
                target = f"photo:{photo}"
                if any(m["kind"] == "recall" and m["from"] == cid and m.get("who") == target for m in group["msgs"]):
                    return {"ok": True}
            else:
                raise TalkError(400, "不正確的訊息識別碼")
            now = self.clock()
            sent = [t for t in self.group_sent.get(cid, []) if now - t < 1.0]
            if len(sent) >= GROUP_PER_SEC:
                raise TalkError(429, "送太快了")
            self.group_sent[cid] = sent + [now]
            if original is not None:
                for key in ("text", "sticker", "pack", "media_id", "width", "height", "dur", "thumb"):
                    original.pop(key, None)
                original["kind"] = "recalled"
            self._gpost(group, cid, "recall", who=target)
            self._save_groups()
            return {"ok": True}

    # ---------- 照片中繼（加密後經主機；主機看不到內容） ----------
    def set_device_key(self, contact_token, pk):
        """裝置公鑰（P-256 未壓縮 65 位元組，base64）。發件人用它加密照片。"""
        import base64
        import binascii
        try:
            raw = base64.b64decode(str(pk or ""), validate=True)
        except (ValueError, binascii.Error):
            raise TalkError(400, "公鑰格式不對")
        if len(raw) != 65 or raw[0] != 4:
            raise TalkError(400, "公鑰格式不對")
        with self.cond:
            cid = self._contact(contact_token)
            if not cid:
                raise TalkError(401, "不認得這個通話身分")
            if self.contacts[cid].get("pk") != pk:
                self.contacts[cid]["pk"] = pk
                self._save()
            return {"ok": True}

    def group_keys(self, contact_token, gid):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            return {"keys": {m: self.contacts[m]["pk"] for m in g["members"]
                             if m != cid and m in self.contacts and self.contacts[m].get("pk")}}

    def _relay_dir(self):
        return os.path.join(os.path.dirname(os.path.abspath(self.path)), "talk_relay") if self.path else None

    @staticmethod
    def _relay_name(key):
        return "_".join(key) + ".bin"

    def _load_relay(self):
        d = self._relay_dir()
        if not d or not os.path.isdir(d):
            return
        for name in os.listdir(d):
            parts = name[:-4].split("_") if name.endswith(".bin") else []
            path = os.path.join(d, name)
            if len(parts) != 4:
                continue
            try:
                st = os.stat(path)
            except OSError:
                continue
            self.relay[tuple(parts)] = {"size": st.st_size, "expires": st.st_mtime + RELAY_KEEP}

    def _relay_drop(self, key):
        self.relay.pop(key, None)
        self.relay_mem.pop(key, None)
        d = self._relay_dir()
        if d:
            try:
                os.remove(os.path.join(d, self._relay_name(key)))
            except OSError:
                pass

    def _relay_sweep(self):
        now = self.clock()
        for key in [k for k, v in self.relay.items() if v["expires"] <= now]:
            self._relay_drop(key)
        for k, rows in list(self.relay_acks.items()):
            live = [r for r in rows if r["expires"] > now]
            if live:
                self.relay_acks[k] = live
            else:
                del self.relay_acks[k]

    def group_relay_put(self, contact_token, gid, to, photo, data):
        with self.cond:
            sender = self._me(contact_token)
            g = self._group(gid, sender)
            if (not isinstance(to, str) or to == sender or to not in g["members"]
                    or not isinstance(photo, str) or not re.fullmatch(r"[a-f0-9]{32}", photo)):
                raise TalkError(400, "不支援的照片中繼")
            if not isinstance(data, (bytes, bytearray)) or not RELAY_MIN <= len(data) <= RELAY_MAX or not data.startswith(RELAY_MAGIC):
                raise TalkError(413 if isinstance(data, (bytes, bytearray)) and len(data) > RELAY_MAX else 400, "照片中繼格式不對")
            self._relay_sweep()
            key = (str(gid), sender, to, photo)
            if key not in self.relay:
                if sum(k[1] == sender for k in self.relay) >= 40 or len(self.relay) >= 2000:
                    raise TalkError(429, "照片中繼忙碌")
            d = self._relay_dir()
            if d:
                os.makedirs(d, exist_ok=True)
                tmp = os.path.join(d, self._relay_name(key) + ".tmp")
                with open(tmp, "wb") as f:
                    f.write(bytes(data))
                try:
                    os.chmod(tmp, 0o600)
                except OSError:
                    pass
                os.replace(tmp, os.path.join(d, self._relay_name(key)))
            else:
                self.relay_mem[key] = bytes(data)
            self.relay[key] = {"size": len(data), "expires": self.clock() + RELAY_KEEP}
            self.cond.notify_all()
            targets = [t for t in self.contacts.get(to, {}).get("push", []) if t["p"] in ("fcm", "apns-chat") and t.get("photo")]
            if self.on_chat and targets:
                payload = {"t": "photo_relay", "me": to, "gid": str(gid), "photo": photo, "from": sender}
                self.on_chat([(t, payload) for t in targets])
            return {"ok": True}

    def group_relay_get(self, contact_token, gid, sender, photo):
        with self.cond:
            cid = self._me(contact_token)
            self._group(gid, cid)
            self._relay_sweep()
            key = (str(gid), str(sender), cid, str(photo))
            if key not in self.relay:
                raise TalkError(404, "找不到這張照片")
            if key in self.relay_mem:
                return self.relay_mem[key]
            d = self._relay_dir()
            try:
                with open(os.path.join(d, self._relay_name(key)), "rb") as f:
                    return f.read()
            except (OSError, TypeError):
                self._relay_drop(key)
                raise TalkError(404, "找不到這張照片")

    def group_relay_ack(self, contact_token, gid, body):
        with self.cond:
            cid = self._me(contact_token)
            self._group(gid, cid)
            sender, photo = body.get("from"), body.get("photo")
            if not isinstance(sender, str) or not isinstance(photo, str) or not re.fullmatch(r"[a-f0-9]{32}", photo):
                raise TalkError(400, "不支援的照片中繼")
            key = (str(gid), sender, cid, photo)
            existed = key in self.relay
            self._relay_drop(key)
            if existed:
                rows = self.relay_acks.setdefault((str(gid), sender), [])
                rows.append({"to": cid, "photo": photo, "expires": self.clock() + 86400})
                self.relay_acks[(str(gid), sender)] = rows[-100:]
                self.cond.notify_all()
            return {"ok": True}

    def _prune_direct_signals(self):
        now = self.clock()
        for key, queue in list(self.direct_signals.items()):
            live = [s for s in queue if s["expires"] > now]
            if live:
                self.direct_signals[key] = live
            else:
                del self.direct_signals[key]

    def group_photo_wake(self, contact_token, gid, body):
        with self.cond:
            sender = self._me(contact_token)
            group = self._group(gid, sender)
            to, photo = body.get("to"), body.get("photo")
            preview = body.get("preview")
            is_offer = body.get("offer") is True or preview is not None
            if (not isinstance(to, str) or to == sender or to not in group["members"]
                    or not isinstance(photo, str) or not re.fullmatch(r"[a-f0-9]{32}", photo)):
                raise TalkError(400, "不支援的照片接收訊號")
            if preview is not None:
                import base64
                import binascii
                if not isinstance(preview, str) or not 1 <= len(preview) <= 2400:
                    raise TalkError(400, "照片縮圖格式不對")
                try:
                    jpeg = base64.b64decode(preview, validate=True)
                except (ValueError, binascii.Error):
                    raise TalkError(400, "照片縮圖格式不對")
                if not jpeg.startswith(b"\xff\xd8") or not jpeg.endswith(b"\xff\xd9"):
                    raise TalkError(400, "照片縮圖格式不對")
            if is_offer:
                offers = [o for o in group.get("photo_offers", []) if o["expires"] > self.clock()]
                if not any(o["from"] == sender and o["to"] == to and o["photo"] == photo for o in offers):
                    offers.append({"from": sender, "to": to, "photo": photo, "expires": self.clock() + 86400})
                    group["photo_offers"] = offers[-150:]
                    self._save_groups()
            now = self.clock()
            self.photo_wakes = {key: expiry for key, expiry in self.photo_wakes.items() if expiry > now}
            key = (sender, to, gid, photo)
            targets = [t for t in self.contacts.get(to, {}).get("push", []) if t["p"] in ("fcm", "apns-chat") and t.get("photo")]
            if key in self.photo_wakes:
                return {"queued": True, **({"offered": True} if is_offer else {})}
            if not self.on_chat or not targets:
                return {"queued": False, **({"offered": True} if is_offer else {})}
            if len(self.photo_wakes) >= 160 or sum(k[0] == sender for k in self.photo_wakes) >= 12:
                raise TalkError(429, "照片接收訊號忙碌")
            self.photo_wakes[key] = now + 25
            payload = {"t": "photo_wake", "me": to, "gid": gid, "photo": photo}
            if is_offer:
                payload.update({"offer": "1", "from": sender})
                if preview is not None:
                    payload["preview"] = preview
            self.on_chat([(target, {**payload, "from": sender} if target["p"] == "apns-chat" else payload) for target in targets])
            return {"queued": True, **({"offered": True} if is_offer else {})}

    def group_photo_status(self, contact_token, gid, body):
        with self.cond:
            recipient = self._me(contact_token)
            group = self._group(gid, recipient)
            sender, photo, status = body.get("from"), body.get("photo"), body.get("status")
            if status not in ("preview", "requested", "paused", "declined"):
                raise TalkError(400, "不支援的照片狀態")
            if not isinstance(sender, str) or sender not in group["members"]:
                raise TalkError(404, "找不到照片")
            offer = next((o for o in group.get("photo_offers", []) if o["from"] == sender
                          and o["to"] == recipient and o["photo"] == photo and o["expires"] > self.clock()), None)
            if offer is None:
                raise TalkError(404, "找不到照片")
            if status == "preview":
                if offer.get("preview_received"):
                    return {"ok": True}
                offer["preview_received"] = True
            elif offer.get("decision") != "declined":
                # Repeated requests are idempotent; stale device updates cannot reopen a refusal.
                if status == offer.get("decision"):
                    return {"ok": True}
                offer["decision"] = status
            else:
                return {"ok": True}
            self._save_groups()
            return {"ok": True}

    def group_photo_request(self, contact_token, gid, body):
        with self.cond:
            recipient = self._me(contact_token)
            group = self._group(gid, recipient)
            sender, photo = body.get("from"), body.get("photo")
            if not isinstance(sender, str) or not isinstance(photo, str) or sender not in group["members"]:
                raise TalkError(404, "找不到照片")
            now = self.clock()
            offer = next((o for o in group.get("photo_offers", []) if o["from"] == sender
                          and o["to"] == recipient and o["photo"] == photo and o["expires"] > now), None)
            if offer is None or offer.get("decision") == "declined" or any(m["kind"] == "recall" and m["from"] == sender
                                    and m.get("who") == f"photo:{photo}" for m in group["msgs"]):
                raise TalkError(404, "找不到照片")
            if offer.get("decision") != "requested":
                offer["decision"] = "requested"
                self._save_groups()
            targets = [t for t in self.contacts.get(sender, {}).get("push", [])
                       if t["p"] in ("fcm", "apns-chat") and t.get("photo")]
            if not targets or not self.on_chat:
                return {"queued": False}
            if now - offer.get("requested_at", 0) < 10:
                return {"queued": True}
            offer["requested_at"] = now
            self._save_groups()
            payload = {"t": "photo_request", "me": sender, "gid": gid, "photo": photo}
            self.on_chat([(target, payload) for target in targets])
            return {"queued": True}

    def group_direct_signal(self, contact_token, gid, body):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            recipient, sid, signal = body.get("to"), body.get("sid"), body.get("signal")
            if (not isinstance(recipient, str) or recipient == cid or recipient not in g["members"]
                    or not isinstance(sid, str) or not re.fullmatch(r"[a-f0-9]{32}", sid)
                    or not isinstance(signal, dict)):
                raise TalkError(400, "不支援的直連信令")
            kind = signal.get("type")
            if kind in ("offer", "answer"):
                sdp = signal.get("sdp")
                if not isinstance(sdp, str) or not sdp.startswith("v=0") or len(sdp) > 24_000:
                    raise TalkError(400, "不支援的直連信令")
                signal = {"type": kind, "sdp": sdp}
            elif kind == "cand":
                candidate, mid, index = signal.get("c"), signal.get("mid"), signal.get("idx")
                if (not isinstance(candidate, str) or not candidate.startswith("candidate:") or len(candidate) > 1024
                        or not isinstance(mid, str) or len(mid) > 32 or type(index) is not int or not 0 <= index < 8):
                    raise TalkError(400, "不支援的直連信令")
                signal = {"type": kind, "c": candidate, "mid": mid, "idx": index}
            else:
                raise TalkError(400, "不支援的直連信令")
            self._prune_direct_signals()
            key = (gid, recipient)
            if key not in self.direct_signals and len(self.direct_signals) >= 128:
                raise TalkError(429, "直連信令忙碌")
            mailbox = self.direct_signals.setdefault(key, [])
            if len(mailbox) >= 40:
                raise TalkError(429, "直連信令忙碌")
            mailbox.append({"from": cid, "sid": sid, "signal": signal, "expires": self.clock() + 30})
            return {"ok": True}

    def group_direct_poll(self, contact_token, gid, relay_url=None, relay_secret=None):
        with self.cond:
            cid = self._me(contact_token)
            group = self._group(gid, cid)
            self._prune_direct_signals()
            result = {"signals": self.direct_signals.pop((gid, cid), [])}
            self._relay_sweep()
            waiting = [{"from": k[1], "photo": k[3], "size": v["size"]} for k, v in self.relay.items() if k[0] == str(gid) and k[2] == cid]
            if waiting:
                result["relay_photos"] = waiting[:20]
            acks = self.relay_acks.pop((str(gid), cid), [])
            if acks:
                result["relay_acks"] = [{"to": a["to"], "photo": a["photo"]} for a in acks]
            statuses = [{"to": o["to"], "photo": o["photo"], "preview": o.get("preview_received", False),
                         "decision": o.get("decision", "")}
                        for o in group.get("photo_offers", []) if o["from"] == cid and o["to"] in group["members"]
                        and o["expires"] > self.clock() and (o.get("preview_received") or o.get("decision"))]
            if statuses:
                result["photo_status"] = statuses
            if relay_url and relay_secret and re.fullmatch(
                    r"turns?:[a-zA-Z0-9.-]+:[0-9]{1,5}(?:\?transport=(?:udp|tcp))?", relay_url):
                import base64
                import hashlib
                import hmac
                expires = (int(self.clock()) // 600 + 2) * 600
                username = f"{expires}:{cid}"
                password = base64.b64encode(hmac.new(relay_secret.encode(), username.encode(), hashlib.sha1).digest())
                result["relay"] = {"url": relay_url, "username": username, "password": password.decode("ascii")}
            return result

    def group_location_slot(self, contact_token, gid, active):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            now = self.clock()
            for room, members in list(self.location_slots.items()):
                fresh = {member: expires for member, expires in members.items() if expires > now}
                if fresh:
                    self.location_slots[room] = fresh
                else:
                    del self.location_slots[room]
            slots = self.location_slots.setdefault(gid, {})
            for member in list(slots):
                if member not in g["members"]:
                    del slots[member]
            if active is True:
                if cid not in slots and len(slots) >= MAX_GROUP_MEMBERS:
                    return {"active": False}
                slots[cid] = now + 25
                return {"active": True}
            slots.pop(cid, None)
            if not slots:
                self.location_slots.pop(gid, None)
            return {"active": False}

    def timeline_messages(self, identity, target):
        """A30：timeline 用：好友（DM）或群組的訊息（需為好友／成員）；回 [{type:"message", ...}]。"""
        with self.cond:
            cid = identity["contact"]
            target = str(target or "")
            g = None
            if target in self.groups and not self.groups[target].get("dm"):
                g = self.groups[target]
                if cid not in g.get("members", []):
                    raise TalkError(404, "找不到這個群組")
            else:
                for cand in self.groups.values():
                    if cand.get("dm") and cid in cand.get("members", []) and target in cand.get("members", []):
                        g = cand
                        break
                if g is None:
                    return []
            out = []
            for m in g.get("msgs", []):
                if m.get("kind") in ("leave", "transfer", "dissolve"):
                    continue
                item = dict(m)
                item["at"] = int(float(m.get("at") or 0) * 1000)
                item["type"] = "message"
                out.append(item)
            return out

    def group_poll(self, contact_token, gid, after, wait):
        deadline = self.clock() + max(0.0, min(float(wait or 0), 25.0))
        with self.cond:
            cid = self._me(contact_token)
            group = self._group(gid, cid)
            self.group_activity[cid] = (group["id"], self.clock())
            ver = self.group_ver.get(group["id"], 0)
            while True:
                g = self._group(gid, cid)
                self._gtrim(g)
                msgs = [m for m in g["msgs"] if m["seq"] > after]
                if msgs or self.clock() >= deadline or self.group_ver.get(g["id"], 0) != ver:
                    return {**self._gbrief(g, cid), "msgs": msgs}
                self.cond.wait(timeout=max(0.05, deadline - self.clock()))

    def group_event_create(self, contact_token, gid, body):
        """建立群組活動／集合確認（A7）：{title, at}（at＝毫秒 timestamp）。

        回 {"event": {...}, "group": brief}；建立者自動算已確認。群組最多留 MAX_GROUP_EVENTS 個（最舊淘汰）。
        """
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天不能建立活動")
            self._ensure_writable(g)
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            title = str(body.get("title") or "").strip()[:60]
            if not title:
                raise TalkError(400, "活動名稱不能空白")
            at = body.get("at")
            if type(at) is not int or at <= 0:
                raise TalkError(400, "活動時間不對")
            events = g.setdefault("events", [])
            while len(events) >= MAX_GROUP_EVENTS:
                events.pop(0)
            ev = {"id": _rand(10), "title": title, "at": at,
                  "created": int(self.clock() * 1000), "created_by": cid,
                  "confirmed": [cid], "declined": []}
            events.append(ev)
            self._bump(g)
            self._save_groups()
            return {"event": self._event_view(g, ev), "group": self._gbrief(g, cid)}

    def group_event_rsvp(self, contact_token, gid, body):
        """回覆群組活動（A7）：{event_id, answer: true|false（或 "yes"／"no"）}。

        回 {"event": {...}, "group": brief}；找不到活動 → 404。
        """
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天不能回覆活動")
            self._ensure_writable(g)
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            answer = body.get("answer")
            if answer is True or answer == "yes":
                yes = True
            elif answer is False or answer == "no":
                yes = False
            else:
                raise TalkError(400, "回覆格式不對")
            ev_id = str(body.get("event_id") or "")
            ev = next((e for e in (g.get("events") or []) if e.get("id") == ev_id), None)
            if ev is None:
                raise TalkError(404, "找不到這個活動")
            conf = list(ev.get("confirmed") or [])
            dec = list(ev.get("declined") or [])
            if yes:
                if cid not in conf:
                    conf.append(cid)
                if cid in dec:
                    dec.remove(cid)
            else:
                if cid not in dec:
                    dec.append(cid)
                if cid in conf:
                    conf.remove(cid)
            ev["confirmed"], ev["declined"] = conf, dec
            self._bump(g)
            self._save_groups()
            return {"event": self._event_view(g, ev), "group": self._gbrief(g, cid)}

    # ---------- A20／A21：Events API（好友群／活動團） ----------
    def _event_or_404(self, g, eid):
        ev = next((e for e in (g.get("events") or []) if e.get("id") == str(eid)), None)
        if ev is None:
            raise TalkError(404, "找不到這個活動")
        return ev

    def _event_target(self, g, ev):
        members = list(g.get("members") or [])
        if (ev.get("invite_scope") or "all") == "selected":
            inv = set(ev.get("invited") or [])
            sel = [m for m in members if m in inv]
            if sel:
                return sel
        return members

    def _event_lists(self, g, ev):
        members = list(g.get("members") or [])
        conf = [m for m in members if m in (ev.get("confirmed") or [])]
        dec = [m for m in members if m in (ev.get("declined") or [])]
        may = [m for m in members if m in (ev.get("maybe") or [])]
        target = self._event_target(g, ev)
        seen = set(conf) | set(dec) | set(may)
        not_rep = [m for m in target if m not in seen]
        return conf, dec, may, not_rep

    def _event_person(self, g, ev, cid):
        p = {"contact": cid, "name": self.contacts.get(cid, {}).get("name", "")}
        if cid == (ev.get("host") or ev.get("created_by")):
            p["role"] = "host"
        elif cid == g.get("owner"):
            p["role"] = "owner"
        return p

    def _event_summary(self, g, ev, viewer):
        conf, dec, may, not_rep = self._event_lists(g, ev)
        out = {"id": ev.get("id"), "title": ev.get("title", ""),
               "sample": ev.get("sample") or "custom",
               "status": ev.get("status") or "open",
               "at": ev.get("at"), "poll": bool(ev.get("poll")),
               "place": ev.get("place"),
               "invite_scope": ev.get("invite_scope") or "all",
               "series_id": ev.get("series_id"),
               "recurrence": ev.get("recurrence"),
               "going": len(conf), "maybe": len(may), "declined": len(dec),
               "not_replied": len(not_rep),
               "host": ev.get("host") or ev.get("created_by"),
               "created_at": ev.get("created") or ev.get("created_at"),
               "modules": ev.get("modules") or [],
               "meeting_at": ev.get("meeting_at"),
               "archived_at": ev.get("archived_at")}
        for key in ("capacity", "fee", "min_people"):
            if ev.get(key) is not None:
                out[key] = ev.get(key)
        if ev.get("invited") is not None:
            out["invited"] = ev.get("invited")
        if ev.get("next_event_id"):
            out["next_event_id"] = ev.get("next_event_id")
        if ev.get("cancel_reason"):
            out["cancel_reason"] = ev.get("cancel_reason")
        return out

    def _event_detail(self, g, ev, viewer):
        out = self._event_summary(g, ev, viewer)
        conf, dec, may, not_rep = self._event_lists(g, ev)
        host = ev.get("host") or ev.get("created_by")
        manager = viewer in (host, g.get("owner"))
        attendees = {"going": [self._event_person(g, ev, m) for m in conf],
                     "declined": [self._event_person(g, ev, m) for m in dec],
                     "waitlist": [self._event_person(g, ev, m) for m in (ev.get("waitlist") or []) if m in g["members"]]}
        if manager:
            attendees["not_replied"] = [self._event_person(g, ev, m) for m in not_rep]
        else:
            attendees["not_replied_count"] = len(not_rep)
        out["attendees"] = attendees
        out["fee_paid"] = ev.get("fee_paid", 0)
        pay_map = ev.get("fee_payments") or {}
        out["fee_payers"] = [{"contact": m, "name": self.contacts.get(m, {}).get("name", ""),
                              "amount": pay_map[m]} for m in g.get("members", []) if m in pay_map]
        out["my_fee_paid"] = pay_map.get(viewer, 0)
        out["packing"] = ev.get("packing") or []
        out["expenses"] = ev.get("expenses") or []
        out["polls"] = [self._poll_view(pl, viewer) for pl in (ev.get("polls") or [])]
        out["photos"] = ev.get("photos") or []
        gps = dict(ev.get("gps_share") or {"active": False})
        if gps.get("active") and type(gps.get("until")) is int and gps["until"] <= int(self.clock() * 1000):
            gps["active"] = False
        out["gps_share"] = gps
        if ev.get("weather") is not None:
            out["weather"] = ev.get("weather")
        return out

    @staticmethod
    def _event_apply_fields(body, ev, *, creating=False):
        if not isinstance(body, dict):
            raise TalkError(400, "格式不對")
        if creating or "title" in body:
            title = str(body.get("title") or "").strip()[:80]
            if not title:
                raise TalkError(400, "活動名稱不能空白")
            ev["title"] = title
        if "sample" in body:
            if body.get("sample") not in GROUP_SAMPLES:
                raise TalkError(400, "活動樣本不對")
            ev["sample"] = body.get("sample")
        elif creating:
            ev.setdefault("sample", "custom")
        if "at" in body or creating:
            at = body.get("at")
            if at is not None and (type(at) is not int or at <= 0):
                raise TalkError(400, "活動時間不對")
            ev["at"] = at
        if "poll" in body:
            if not isinstance(body.get("poll"), bool):
                raise TalkError(400, "投票設定不對")
            ev["poll"] = body.get("poll")
        elif creating:
            ev.setdefault("poll", False)
        if "meeting_at" in body:
            ma = body.get("meeting_at")
            if ma is not None and (type(ma) is not int or ma <= 0):
                raise TalkError(400, "集合時間不對")
            ev["meeting_at"] = ma
        if "place" in body:
            pl = body.get("place")
            if pl is None:
                ev["place"] = None
            else:
                if not isinstance(pl, dict):
                    raise TalkError(400, "地點不對")
                try:
                    lat, lon = float(pl.get("lat")), float(pl.get("lon"))
                except (TypeError, ValueError):
                    raise TalkError(400, "地點不對")
                if not (-90 <= lat <= 90 and -180 <= lon <= 180):
                    raise TalkError(400, "地點不對")
                ev["place"] = {"name": str(pl.get("name") or "")[:80], "lat": round(lat, 6), "lon": round(lon, 6)}
        for key in ("capacity", "min_people"):
            if key in body:
                v = body.get(key)
                if v is not None and (type(v) is not int or v < 0 or v > 100000):
                    raise TalkError(400, "人數設定不對")
                ev[key] = v
        if "fee" in body:
            v = body.get("fee")
            if v is not None and (isinstance(v, bool) or not isinstance(v, (int, float)) or v < 0):
                raise TalkError(400, "費用不對")
            ev["fee"] = v
        if creating or "invite_scope" in body:
            scope = body.get("invite_scope") if "invite_scope" in body else "all"
            if scope not in EVENT_SCOPES:
                raise TalkError(400, "邀請範圍不對")
            ev["invite_scope"] = scope
        if "invited" in body:
            inv = body.get("invited")
            if inv is not None and (not isinstance(inv, list) or len(inv) > 40):
                raise TalkError(400, "邀請名單不對")
            ev["invited"] = [str(x)[:64] for x in (inv or [])]
        if "recurrence" in body:
            rec = body.get("recurrence")
            if rec is None:
                ev["recurrence"] = None
            else:
                if not isinstance(rec, dict) or rec.get("freq") != "weekly" \
                        or type(rec.get("weekday")) is not int or not (0 <= rec["weekday"] <= 6):
                    raise TalkError(400, "定期設定不對")
                ev["recurrence"] = {"freq": "weekly", "weekday": rec["weekday"]}
        if "modules" in body or "sample_modules" in body:
            mods = body.get("modules") if "modules" in body else body.get("sample_modules")
            if mods is None:
                ev["modules"] = []
            elif not isinstance(mods, list) or len(mods) > 50:
                raise TalkError(400, "活動模組不對")
            else:
                ev["modules"] = mods
        return ev

    @staticmethod
    def _poll_or_404(ev, pid):
        poll = next((p for p in (ev.get("polls") or []) if p.get("id") == str(pid)), None)
        if poll is None:
            raise TalkError(404, "找不到這個投票")
        return poll

    @staticmethod
    def _poll_view(poll, viewer):
        votes_map = poll.get("votes") or {}
        counts = {o.get("id"): 0 for o in (poll.get("options") or [])}
        for oid in votes_map.values():
            if oid in counts:
                counts[oid] += 1
        opts = []
        for o in (poll.get("options") or []):
            item = {"id": o.get("id"), "text": o.get("text", ""), "votes": counts.get(o.get("id"), 0)}
            if o.get("at") is not None:
                item["at"] = o.get("at")
            opts.append(item)
        return {"id": poll.get("id"), "question": poll.get("question", ""),
                "kind": poll.get("kind") or "general", "options": opts,
                "my_vote": votes_map.get(viewer), "closed": bool(poll.get("closed")),
                "created_at": poll.get("created_at")}

    def _event_defaults(self, ev):
        for key, val in (("packing", []), ("expenses", []), ("polls", []), ("photos", []), ("fee_payments", {}),
                         ("confirmed", []), ("declined", []), ("maybe", []), ("waitlist", []),
                         ("gps_share", {"active": False}), ("fee_paid", 0), ("modules", [])):
            ev.setdefault(key, val)
        return ev

    def _event_ensure_next(self, g, ev):
        """定期活動：自動產生下一場（同 series_id、at + 7 天）並回 next_event_id。"""
        rec, at = ev.get("recurrence"), ev.get("at")
        if not isinstance(rec, dict) or rec.get("freq") != "weekly" or type(at) is not int or at <= 0:
            return None
        if ev.get("next_event_id"):
            return ev["next_event_id"]
        nxt_at = at + 7 * 86400 * 1000
        events = g.setdefault("events", [])
        existing = next((e for e in events if e.get("series_id") and e.get("series_id") == ev.get("series_id")
                         and e.get("at") == nxt_at), None)
        if existing is not None:
            ev["next_event_id"] = existing["id"]
            return existing["id"]
        if len(events) >= MAX_GROUP_EVENTS:
            return None
        nxt = {"id": _rand(10), "title": ev["title"], "sample": ev.get("sample") or "custom",
               "status": "open", "at": nxt_at, "poll": bool(ev.get("poll")),
               "place": deepcopy(ev.get("place")), "capacity": ev.get("capacity"), "fee": ev.get("fee"),
               "min_people": ev.get("min_people"), "invite_scope": ev.get("invite_scope") or "all",
               "invited": deepcopy(ev.get("invited")), "series_id": ev.get("series_id"),
               "recurrence": deepcopy(ev.get("recurrence")), "modules": deepcopy(ev.get("modules") or []),
               "created": int(self.clock() * 1000), "created_by": ev.get("host") or ev.get("created_by"),
               "host": ev.get("host") or ev.get("created_by"),
               "confirmed": [], "declined": [], "maybe": [], "waitlist": [],
               "packing": [], "expenses": [], "polls": [], "photos": [],
               "gps_share": {"active": False}, "fee_paid": 0, "archived_at": None}
        events.append(nxt)
        ev["next_event_id"] = nxt["id"]
        return nxt["id"]

    def group_events_list(self, contact_token, gid):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天沒有活動")
            return {"events": [self._event_summary(g, self._event_defaults(e), cid)
                               for e in (g.get("events") or [])]}

    def group_event_get(self, contact_token, gid, eid):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天沒有活動")
            ev = self._event_defaults(self._event_or_404(g, eid))
            return {"event": self._event_detail(g, ev, cid)}

    def group_events_create(self, contact_token, gid, body):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天不能建立活動")
            self._ensure_writable(g)
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            ev = {"id": _rand(10), "created": int(self.clock() * 1000), "created_by": cid, "host": cid}
            self._event_apply_fields(body, ev, creating=True)
            publish = body.get("publish", True)
            if not isinstance(publish, bool):
                raise TalkError(400, "發布設定不對")
            ev["status"] = "open" if publish else "draft"
            if ev.get("recurrence"):
                ev["series_id"] = _rand(10)
            if publish:
                ev["confirmed"] = [cid]
            self._event_defaults(ev)
            events = g.setdefault("events", [])
            while len(events) >= MAX_GROUP_EVENTS:
                events.pop(0)
            events.append(ev)
            if publish and ev.get("recurrence"):
                self._event_ensure_next(g, ev)
            self._bump(g)
            self._save_groups()
            return {"event": self._event_detail(g, ev, cid)}

    def group_event_patch(self, contact_token, gid, eid, body):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            self._ensure_writable(g)
            ev = self._event_defaults(self._event_or_404(g, eid))
            if cid not in (ev.get("host") or ev.get("created_by"), g.get("owner")):
                raise TalkError(403, "只有主辦人或群管理者可以修改活動")
            self._event_apply_fields(body, ev, creating=False)
            self._bump(g)
            self._save_groups()
            return {"event": self._event_detail(g, ev, cid)}

    def group_event_rsvp_new(self, contact_token, gid, eid, body):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            self._ensure_writable(g)
            ev = self._event_defaults(self._event_or_404(g, eid))
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            answer = body.get("answer")
            if answer not in ("yes", "no", "maybe"):
                raise TalkError(400, "回覆格式不對")
            target = cid
            if body.get("contact") not in (None, ""):
                target = str(body.get("contact"))
                if cid not in (ev.get("host") or ev.get("created_by"), g.get("owner")):
                    raise TalkError(403, "只有主辦人或群管理者可以改別人的出席")
                if target not in g.get("members", []):
                    raise TalkError(404, "這個人不在群組裡")
            for key in ("confirmed", "declined", "maybe", "waitlist"):
                lst = ev.setdefault(key, [])
                if target in lst:
                    lst.remove(target)
            if answer == "yes":
                ev["confirmed"].append(target)
                if isinstance(ev.get("capacity"), int) and ev["capacity"] > 0 \
                        and len(ev["confirmed"]) > ev["capacity"] and target not in ev["waitlist"]:
                    ev["confirmed"].remove(target)
                    ev["waitlist"].append(target)
            elif answer == "no":
                ev["declined"].append(target)
            else:
                ev["maybe"].append(target)
            self._bump(g)
            self._save_groups()
            return {"event": self._event_detail(g, ev, cid)}

    # ---- A24：活動深度專頁（badminton／dinner／care／cycling／hiking／golf／family safety） ----
    DEEP_SAMPLE_MODULES = {"badminton": "badminton", "dinner": "dinner", "care": "care",
                           "cycling": "cycling", "hiking": "hiking", "golf": "golf"}

    def _deep_name(self, cid):
        return self.contacts.get(cid, {}).get("name", "")

    def _deep_require_manager(self, g, ev, cid):
        if cid not in (ev.get("host") or ev.get("created_by"), g.get("owner")):
            raise TalkError(403, "只有主辦人或群管理者可以操作")

    @staticmethod
    def _deep_num(v, lo=None, hi=None):
        if isinstance(v, bool) or not isinstance(v, (int, float)):
            raise TalkError(400, "格式不對")
        if lo is not None and v < lo:
            raise TalkError(400, "格式不對")
        if hi is not None and v > hi:
            raise TalkError(400, "格式不對")
        return round(float(v), 3) if isinstance(v, float) else v

    def _deep_member(self, g, cid, msg="這個人不在群組裡"):
        if cid not in g.get("members", []):
            raise TalkError(404, msg)
        return cid

    def _deep_badminton_default(self, g, ev):
        conf = [m for m in g.get("members", []) if m in (ev.get("confirmed") or [])]
        src = conf or list(g.get("members", []))
        return {"doubles": True, "target": 21, "best_of": 3, "court": "", "venue_fee": 0,
                "matches": [], "roster": [{"contact": m, "name": self._deep_name(m), "played": 0,
                                           "wins": 0, "points": 0, "resting": False} for m in src],
                "next_round": None, "needs_rotation": False}

    def _deep_badminton_recompute(self, g, ev, block):
        members = list(g.get("members", []))
        existing = {r.get("contact"): r for r in block.get("roster") or []}
        next_rest = set(((block.get("next_round") or {}).get("resting")) or [])
        roster = []
        for m in members:
            played = wins = points = 0
            for match in block.get("matches") or []:
                sides = match.get("sides") or {}
                side = "a" if m in (sides.get("a") or []) else ("b" if m in (sides.get("b") or []) else None)
                if side is None:
                    continue
                if match.get("done") or match.get("ends") or any((match.get("score") or {}).get(side) or []):
                    played += 1
                sc = (match.get("score") or {}).get(side) or []
                points += sum(x for x in sc if isinstance(x, (int, float)))
                if match.get("done"):
                    ends = match.get("ends") or []
                    other = "b" if side == "a" else "a"
                    my_w = sum(1 for x in ends if x.get(side, 0) > x.get(other, 0))
                    op_w = sum(1 for x in ends if x.get(other, 0) > x.get(side, 0))
                    if my_w > op_w:
                        wins += 1
            roster.append({"contact": m, "name": self._deep_name(m), "played": played, "wins": wins,
                           "points": points, "resting": m in next_rest or bool((existing.get(m) or {}).get("resting")) and m in next_rest})
        block["roster"] = roster

    def _deep_ensure(self, g, ev):
        deep = ev.get("deep")
        if not isinstance(deep, dict):
            deep = {}
            ev["deep"] = deep
        deep.setdefault("schema", 1)
        deep.setdefault("updated_at", int(self.clock() * 1000))
        mod = self.DEEP_SAMPLE_MODULES.get(ev.get("sample"))
        if mod == "badminton":
            block = deep.setdefault("badminton", self._deep_badminton_default(g, ev))
            for key, val in self._deep_badminton_default(g, ev).items():
                block.setdefault(key, val)
        elif mod == "dinner":
            block = deep.setdefault("dinner", {})
            block.setdefault("reservation", None)
            block.setdefault("dietary", [])
            block.setdefault("bill", {"currency": "TWD", "total": 0, "items": [], "payers": []})
            block["bill"].setdefault("currency", "TWD")
            block["bill"].setdefault("total", 0)
            block["bill"].setdefault("items", [])
            block["bill"].setdefault("payers", [])
            block.setdefault("checkins", [])
        elif mod == "care":
            block = deep.setdefault("care", {})
            block.setdefault("clinic", "")
            block.setdefault("doctor", "")
            block.setdefault("queue", {"current": None, "my_number": None, "eta_min": None,
                                       "updated_at": None, "updated_by": None})
            for key in ("meds", "orders", "duties", "reminders"):
                block.setdefault(key, [])
        elif mod in ("cycling", "hiking"):
            block = deep.setdefault(mod, {})
            block.setdefault("sessions", [])
            block.setdefault("finish", [])
            if mod == "hiking":
                block.setdefault("broadcasts", [])
        elif mod == "golf":
            block = deep.setdefault("golf", {})
            block.setdefault("teams", [])
            block.setdefault("players", [])
            block.setdefault("started_at", None)
            block.setdefault("ended_at", None)
        return deep

    def _deep_block(self, g, ev, module, viewer):
        deep = self._deep_ensure(g, ev)
        if module == "badminton":
            block = deep["badminton"]
            self._deep_badminton_recompute(g, ev, block)
            return block
        if module == "dinner":
            block = deep["dinner"]
            block["polls"] = [{**self._poll_view(pl, viewer), "scope": "dinner"}
                              for pl in (ev.get("polls") or [])]
            res = block.get("reservation")
            if isinstance(res, dict):
                res2 = dict(res)
                if type(res2.get("at")) is int and res2["at"] <= int(self.clock() * 1000):
                    res2["at"] = None
                block["reservation"] = res2
            return block
        return deep[module]

    def _deep_view(self, g, ev, viewer):
        deep = self._deep_ensure(g, ev)
        out = {"schema": 1, "updated_at": deep.get("updated_at")}
        mod = self.DEEP_SAMPLE_MODULES.get(ev.get("sample"))
        if mod:
            out[mod] = self._deep_block(g, ev, mod, viewer)
        return out

    # ---------- A34：群組佈告欄（貼文與群組對話分開） ----------
    @staticmethod
    def _board_post_view(post):
        out = {"id": post.get("id"), "by": post.get("by"), "byName": post.get("byName", ""),
               "at": post.get("at"), "kind": post.get("kind"), "text": post.get("text", "")}
        if post.get("media_id"):
            out["media_id"] = post["media_id"]
            for k in ("width", "height", "thumb"):
                if post.get(k) is not None:
                    out[k] = post.get(k)
        if post.get("public_nutrition"):
            if post.get("kcal") is not None:
                out["kcal"] = post["kcal"]
            if post.get("protein") is not None:
                out["protein"] = post["protein"]
        if post.get("public_place") and post.get("lat") is not None and post.get("lon") is not None:
            out["lat"] = post["lat"]
            out["lon"] = post["lon"]
        return out

    def group_board(self, contact_token, gid):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天沒有佈告欄")
            posts = sorted((g.get("board") or []), key=lambda p: (p.get("at") or 0, p.get("id") or ""), reverse=True)
            return {"posts": [self._board_post_view(p) for p in posts]}

    def group_board_post(self, contact_token, gid, body, media_info=None):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天沒有佈告欄")
            self._ensure_writable(g)
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            kind = body.get("kind")
            if kind not in ("food", "text", "photo"):
                raise TalkError(400, "格式不對")
            text = str(body.get("text") or "").strip()[:500]
            if kind in ("food", "text") and not text:
                raise TalkError(400, "內容不能是空的")
            vals = {}
            for key, lo, hi in (("kcal", 0, 100000), ("protein", 0, 10000)):
                if body.get(key) is not None:
                    v = body.get(key)
                    if isinstance(v, bool) or not isinstance(v, (int, float)) or not (lo <= v <= hi):
                        raise TalkError(400, "格式不對")
                    vals[key] = round(float(v), 1) if isinstance(v, float) else v
            lat, lon = body.get("lat"), body.get("lon")
            if lat is not None or lon is not None:
                if (isinstance(lat, bool) or isinstance(lon, bool) or
                        not isinstance(lat, (int, float)) or not isinstance(lon, (int, float)) or
                        not (-90 <= lat <= 90) or not (-180 <= lon <= 180)):
                    raise TalkError(400, "格式不對")
                vals["lat"], vals["lon"] = round(float(lat), 6), round(float(lon), 6)
            media_id = body.get("media_id")
            if media_id is not None:
                if not isinstance(media_id, str) or not media_id or len(media_id) > 80:
                    raise TalkError(400, "找不到這個媒體")
            board = g.setdefault("board", [])
            if len(board) >= 500:
                raise TalkError(400, "佈告欄滿了")
            post = {"id": _rand(12), "by": cid, "byName": self._deep_name(cid),
                    "at": int(self.clock() * 1000), "kind": kind, "text": text,
                    "public_nutrition": bool(body.get("public_nutrition")),
                    "public_place": bool(body.get("public_place")), **vals}
            if media_id:
                post["media_id"] = media_id
                post["width"] = (media_info or {}).get("width")
                post["height"] = (media_info or {}).get("height")
                post["thumb"] = bool((media_info or {}).get("has_thumb"))
            board.append(post)
            self._bump(g)
            self._save_groups()
            return {"post": self._board_post_view(post), "ok": True}

    def group_board_delete(self, contact_token, gid, pid):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天沒有佈告欄")
            board = g.get("board") or []
            post = next((p for p in board if p.get("id") == str(pid)), None)
            if post is None:
                raise TalkError(404, "找不到這篇貼文")
            if post.get("by") != cid and g.get("owner") != cid:
                raise TalkError(403, "只有作者或群管理者可以刪除")
            g["board"] = [p for p in board if p is not post]
            self._bump(g)
            self._save_groups()
            return {"ok": True, "deleted": str(pid)}

    # ---------- A32：登山私下提醒／語音廣播 ----------
    def group_hiking_nudge(self, contact_token, gid, eid, body):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天沒有深度專頁")
            self._ensure_writable(g)
            ev = self._event_defaults(self._event_or_404(g, eid))
            if self.DEEP_SAMPLE_MODULES.get(ev.get("sample")) != "hiking":
                raise TalkError(400, "這個活動沒有這種深度頁")
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            to = str(body.get("to") or "")
            kind = body.get("kind") or "sweep"
            if kind != "sweep":
                raise TalkError(400, "格式不對")
            conf = set(ev.get("confirmed") or [])
            if cid not in conf or to not in conf or to == cid:
                raise TalkError(403, "只有參加的人才可以提醒")
            self._deep_member(g, to)
            now_ms = int(self.clock() * 1000)
            n = {"id": _rand(12), "gid": gid, "eid": str(eid), "from": cid,
                 "fromName": self._deep_name(cid), "to": to, "kind": kind, "at": now_ms, "acked": False}
            g.setdefault("nudges", []).append(n)
            if len(g["nudges"]) > 500:
                del g["nudges"][:len(g["nudges"]) - 500]
            self._bump(g)
            self._save_groups()
            block = self._deep_block(g, ev, "hiking", cid)
            public = {k: v for k, v in n.items() if k not in ("acked",)}
            return {"deep": block, "nudge": public, "ok": True}

    def group_hiking_nudge_ack(self, contact_token, gid, eid, nid):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天沒有深度專頁")
            ev = self._event_defaults(self._event_or_404(g, eid))
            n = next((x for x in (g.get("nudges") or []) if x.get("id") == str(nid) and x.get("eid") == str(eid)), None)
            if n is None or n.get("to") != cid:
                raise TalkError(404, "找不到這則提醒")
            n["acked"] = True
            n["acked_at"] = int(self.clock() * 1000)
            self._bump(g)
            self._save_groups()
            return {"ok": True, "deep": self._deep_block(g, ev, "hiking", cid)}

    def group_event_deep_get(self, contact_token, gid, eid):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天沒有深度專頁")
            ev = self._event_defaults(self._event_or_404(g, eid))
            return {"deep": self._deep_view(g, ev, cid)}

    def group_event_deep_action(self, contact_token, gid, eid, module, action, body, media_info=None):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天沒有深度專頁")
            self._ensure_writable(g)
            ev = self._event_defaults(self._event_or_404(g, eid))
            want = self.DEEP_SAMPLE_MODULES.get(ev.get("sample"))
            if module not in ("badminton", "dinner", "care", "cycling", "hiking", "golf") or module != want:
                raise TalkError(400, "這個活動沒有這種深度頁")
            body = body if isinstance(body, dict) else {}
            deep = self._deep_ensure(g, ev)
            block = deep[module]
            now_ms = int(self.clock() * 1000)
            if module == "badminton":
                self._deep_badminton_action(g, ev, block, action, body, cid, now_ms)
            elif module == "dinner":
                self._deep_dinner_action(g, ev, block, action, body, cid, now_ms, media_info)
            elif module == "care":
                self._deep_care_action(g, block, action, body, cid, now_ms)
            elif module in ("cycling", "hiking"):
                self._deep_track_action(g, ev, block, action, body, cid, now_ms, media_info)
            elif module == "golf":
                self._deep_golf_action(g, ev, block, action, body, cid, now_ms)
            else:
                raise TalkError(404, "not found")
            deep["updated_at"] = now_ms
            self._bump(g)
            self._save_groups()
            return {"deep": self._deep_block(g, ev, module, cid)}

    def _deep_badminton_action(self, g, ev, block, action, body, cid, now_ms):
        if action in ("setup", "venue_fee", "next"):
            self._deep_require_manager(g, ev, cid)
        if action == "setup":
            if "target" in body:
                t = body.get("target")
                if type(t) is not int or not (1 <= t <= 99):
                    raise TalkError(400, "格式不對")
                block["target"] = t
            if "best_of" in body:
                bo = body.get("best_of")
                if type(bo) is not int or bo not in (1, 3, 5):
                    raise TalkError(400, "格式不對")
                block["best_of"] = bo
            if "court" in body:
                block["court"] = str(body.get("court") or "").strip()[:40]
            if "doubles" in body:
                if not isinstance(body.get("doubles"), bool):
                    raise TalkError(400, "格式不對")
                block["doubles"] = body["doubles"]
            return
        if action == "venue_fee":
            amt = self._deep_num(body.get("amount"), 0, 1000000)
            block["venue_fee"] = amt
            return
        if action == "end":
            mid = body.get("match_id")
            match = next((m for m in block.get("matches") or [] if m.get("id") == str(mid)), None)
            if match is None:
                raise TalkError(404, "找不到這場比賽")
            match["done"] = True
            match["ended_at"] = now_ms
            block["next_round"] = None
            block["needs_rotation"] = True
            self._deep_badminton_recompute(g, ev, block)
            return
        if action == "next":
            sides = body.get("sides")
            if not isinstance(sides, dict) or not isinstance(sides.get("a"), list) or not isinstance(sides.get("b"), list):
                raise TalkError(400, "格式不對")
            a = [self._deep_member(g, str(x)) for x in sides["a"]]
            b = [self._deep_member(g, str(x)) for x in sides["b"]]
            if not a or not b or len(a) > 2 or len(b) > 2:
                raise TalkError(400, "格式不對")
            rest_raw = body.get("resting") or []
            if not isinstance(rest_raw, list):
                raise TalkError(400, "格式不對")
            resting = [self._deep_member(g, str(x)) for x in rest_raw]
            match = {"id": _rand(10), "round": len(block.get("matches") or []) + 1, "game": 1, "court": 1,
                     "sides": {"a": a, "b": b}, "score": {"a": [], "b": []}, "ends": [],
                     "serving": a[0], "done": False, "created_at": now_ms}
            block.setdefault("matches", []).append(match)
            block["next_round"] = {"sides": {"a": a, "b": b}, "resting": resting}
            block["needs_rotation"] = False
            self._deep_badminton_recompute(g, ev, block)
            return
        if action == "score":
            mid, side = body.get("match_id"), body.get("side")
            if side not in ("a", "b"):
                raise TalkError(400, "格式不對")
            pts = body.get("points", 1)
            if type(pts) is not int or not (1 <= pts <= 99):
                raise TalkError(400, "格式不對")
            match = next((m for m in block.get("matches") or [] if m.get("id") == str(mid)), None)
            if match is None:
                raise TalkError(404, "找不到這場比賽")
            if match.get("done"):
                raise TalkError(400, "這場比賽已結束")
            target = int(block.get("target") or 21)
            best_of = int(block.get("best_of") or 3)
            sc = match.setdefault("score", {"a": [], "b": []})
            ends = match.setdefault("ends", [])
            idx = len(ends)
            for sk in ("a", "b"):
                arr = sc.setdefault(sk, [])
                while len(arr) <= idx:
                    arr.append(0)
            sc[side][idx] += pts
            match["game"] = idx + 1
            a, b = sc["a"][idx], sc["b"][idx]
            if max(a, b) >= target and abs(a - b) >= 2:
                ends.append({"a": a, "b": b})
                wa = sum(1 for x in ends if x["a"] > x["b"])
                wb = sum(1 for x in ends if x["b"] > x["a"])
                need = (best_of // 2) + 1
                if wa >= need or wb >= need:
                    match["done"] = True
                    match["ended_at"] = now_ms
                    block["next_round"] = None
                    block["needs_rotation"] = True
                else:
                    match["game"] = len(ends) + 1
            self._deep_badminton_recompute(g, ev, block)
            return
        raise TalkError(404, "not found")

    def _deep_dinner_action(self, g, ev, block, action, body, cid, now_ms, media_info=None):
        if action in ("reservation", "bill"):
            self._deep_require_manager(g, ev, cid)
        if action == "reservation":
            at = body.get("at")
            if at is not None and (type(at) is not int or at <= 0):
                raise TalkError(400, "格式不對")
            ps = body.get("party_size")
            if ps is not None and (type(ps) is not int or not (1 <= ps <= 100)):
                raise TalkError(400, "格式不對")
            place = body.get("place")
            if place is not None:
                place = str(place).strip()[:120]
            hu = body.get("held_until")
            if hu is not None and (type(hu) is not int or hu <= 0):
                raise TalkError(400, "格式不對")
            if at is not None and at <= now_ms:
                at = None
            block["reservation"] = {"at": at, "party_size": ps, "place": place,
                                    "held_until": hu, "by": cid, "at_updated": now_ms}
            return
        if action == "dietary":
            tags_raw = body.get("tags") or []
            if not isinstance(tags_raw, list) or len(tags_raw) > 10:
                raise TalkError(400, "格式不對")
            tags = []
            for t in tags_raw:
                ts = str(t).strip()[:20]
                if ts and ts not in tags:
                    tags.append(ts)
            note = str(body.get("note") or "").strip()[:100]
            entry = {"contact": cid, "name": self._deep_name(cid), "tags": tags, "note": note}
            lst = block.setdefault("dietary", [])
            block["dietary"] = [x for x in lst if x.get("contact") != cid] + [entry]
            return
        if action == "bill":
            items_raw = body.get("items")
            if not isinstance(items_raw, list) or len(items_raw) > 50:
                raise TalkError(400, "格式不對")
            items = []
            for it in items_raw:
                if not isinstance(it, dict):
                    raise TalkError(400, "格式不對")
                label = str(it.get("label") or "").strip()[:40]
                if not label:
                    raise TalkError(400, "格式不對")
                amount = self._deep_num(it.get("amount"), 0, 1000000)
                items.append({"id": _rand(8), "label": label, "amount": amount})
            total = body.get("total")
            if total is None:
                total = sum(float(x["amount"]) for x in items)
                total = int(total) if total.is_integer() else round(total, 2)
            else:
                total = self._deep_num(total, 0, 100000000)
            cur = str(body.get("currency") or block.get("bill", {}).get("currency") or "TWD").strip()[:8] or "TWD"
            bill = block.setdefault("bill", {"currency": cur, "total": 0, "items": [], "payers": []})
            bill["currency"], bill["total"], bill["items"] = cur, total, items
            bill.setdefault("payers", [])
            return
        if action == "paid":
            amount = self._deep_num(body.get("amount"), 0, 1000000)
            bill = block.setdefault("bill", {"currency": "TWD", "total": 0, "items": [], "payers": []})
            payers = [x for x in (bill.get("payers") or []) if x.get("contact") != cid]
            payers.append({"contact": cid, "name": self._deep_name(cid), "amount": amount, "paid_at": now_ms})
            bill["payers"] = payers
            return
        if action == "checkin":
            media_id = body.get("media_id")
            if not isinstance(media_id, str) or not media_id:
                raise TalkError(400, "找不到這個媒體")
            checkins = block.setdefault("checkins", [])
            existing = next((p for p in checkins if p.get("media_id") == media_id), None)
            if existing is not None:
                return
            if len(checkins) >= 200:
                raise TalkError(400, "活動照片太多了")
            photo = {"id": _rand(10), "media_id": media_id, "by": cid, "at": now_ms,
                     "width": (media_info or {}).get("width"), "height": (media_info or {}).get("height"),
                     "thumb": bool((media_info or {}).get("has_thumb"))}
            cap = str(body.get("caption") or "").strip()[:80]
            if cap:
                photo["caption"] = cap
            checkins.append(photo)
            return
        raise TalkError(404, "not found")

    def _deep_care_action(self, g, block, action, body, cid, now_ms):
        if action == "queue":
            q = block.setdefault("queue", {})
            for key in ("current", "my_number", "eta_min"):
                if key in body and body.get(key) is not None:
                    v = body.get(key)
                    if type(v) is not int or v < 0:
                        raise TalkError(400, "格式不對")
                    q[key] = v
                elif key in body:
                    q[key] = None
            for key in ("clinic", "doctor"):
                if key in body:
                    block[key] = str(body.get(key) or "").strip()[:80]
            q["updated_at"] = now_ms
            q["updated_by"] = cid
            return
        if action == "meds":
            name = str(body.get("name") or "").strip()[:40]
            if not name:
                raise TalkError(400, "格式不對")
            dose = str(body.get("dose") or "").strip()[:40]
            times_raw = body.get("times") or []
            if not isinstance(times_raw, list) or len(times_raw) > 10:
                raise TalkError(400, "格式不對")
            times = [str(x).strip()[:20] for x in times_raw if str(x).strip()]
            note = str(body.get("note") or "").strip()[:100]
            block.setdefault("meds", []).append({"id": _rand(10), "name": name, "dose": dose,
                                                 "times": times, "note": note})
            return
        if action in ("meds/taken", "meds_taken"):
            mid = str(body.get("id") or "")
            med = next((m for m in block.get("meds") or [] if m.get("id") == mid), None)
            if med is None:
                raise TalkError(404, "找不到這個藥物")
            med["taken_at"] = now_ms
            return
        if action == "orders":
            text = str(body.get("text") or "").strip()[:120]
            if not text:
                raise TalkError(400, "格式不對")
            block.setdefault("orders", []).append({"id": _rand(10), "text": text, "by": cid, "at": now_ms})
            return
        if action == "duties":
            contact = str(body.get("contact") or "")
            self._deep_member(g, contact)
            role = str(body.get("role") or "").strip()[:40]
            if not role:
                raise TalkError(400, "格式不對")
            note = str(body.get("note") or "").strip()[:100]
            entry = {"contact": contact, "name": self._deep_name(contact), "role": role, "note": note}
            block["duties"] = [x for x in (block.get("duties") or []) if x.get("contact") != contact] + [entry]
            return
        if action == "reminders":
            at = body.get("at")
            if type(at) is not int or at <= 0:
                raise TalkError(400, "格式不對")
            text = str(body.get("text") or "").strip()[:80]
            if not text:
                raise TalkError(400, "格式不對")
            block.setdefault("reminders", []).append({"id": _rand(10), "at": at, "text": text})
            return
        raise TalkError(404, "not found")

    def _deep_track_action(self, g, ev, block, action, body, cid, now_ms, media_info=None):
        is_hiking = ev.get("sample") == "hiking"
        fields = ("speed_kmh", "distance_km", "elevation_m", "climb_m", "summit_pct",
                  "heart_rate", "cadence", "power", "slope", "pace", "lag_m", "lat", "lon")
        hiking_fields = ("alt", "dist_km", "remain_km", "climb_m", "remain_climb_m", "hr", "hr_max",
                         "hr_zone", "steps", "kcal", "moving_sec", "elapsed_sec", "rest_sec", "pace",
                         "summit", "split")
        sessions = block.setdefault("sessions", [])
        if action == "report":
            target = str(body.get("contact") or cid)
            if target != cid:
                self._deep_require_manager(g, ev, cid)
            self._deep_member(g, target)
            vals = {}
            keys = tuple(dict.fromkeys(fields + (hiking_fields if is_hiking else ())))
            num_limits = {
                "speed_kmh": (0, 200), "distance_km": (0, 1000), "elevation_m": (-500, 9000),
                "climb_m": (0, 20000), "summit_pct": (0, 100), "heart_rate": (0, 300),
                "cadence": (0, 300), "power": (0, 5000), "slope": (-100, 100), "pace": (0, 100),
                "lag_m": (0, 100000), "alt": (-500, 9000), "dist_km": (0, 1000),
                "remain_km": (0, 1000), "remain_climb_m": (0, 20000), "hr": (0, 300),
                "hr_max": (0, 300), "kcal": (0, 20000),
            }
            int_limits = {"hr_zone": (1, 5), "steps": (0, 200000), "kcal": (0, 20000),
                          "moving_sec": (0, 604800), "elapsed_sec": (0, 604800), "rest_sec": (0, 604800)}
            for key in keys:
                if key not in body or body.get(key) is None:
                    continue
                v = body.get(key)
                if key == "split":
                    if not isinstance(v, list) or len(v) > 10:
                        raise TalkError(400, "格式不對")
                    out_split = []
                    for it in v:
                        if not isinstance(it, dict):
                            raise TalkError(400, "格式不對")
                        km = it.get("km")
                        pace = it.get("pace")
                        if isinstance(km, bool) or not isinstance(km, (int, float)) or not (0 <= km <= 1000):
                            raise TalkError(400, "格式不對")
                        if isinstance(pace, bool) or not isinstance(pace, (int, float)) or not (0 <= pace <= 100):
                            raise TalkError(400, "格式不對")
                        out_split.append({"km": round(float(km), 3), "pace": round(float(pace), 3)})
                    vals["split"] = out_split
                    continue
                if key == "summit":
                    if not isinstance(v, bool):
                        raise TalkError(400, "格式不對")
                    vals["summit"] = v
                    continue
                if key in int_limits:
                    if isinstance(v, bool) or not isinstance(v, int):
                        raise TalkError(400, "格式不對")
                    lo, hi = int_limits[key]
                    if not (lo <= v <= hi):
                        raise TalkError(400, "格式不對")
                    vals[key] = v
                    continue
                if isinstance(v, bool) or not isinstance(v, (int, float)):
                    raise TalkError(400, "格式不對")
                if key == "lat" and not (-90 <= v <= 90):
                    raise TalkError(400, "格式不對")
                if key == "lon" and not (-180 <= v <= 180):
                    raise TalkError(400, "格式不對")
                if key in num_limits:
                    lo, hi = num_limits[key]
                    if not (lo <= v <= hi):
                        raise TalkError(400, "格式不對")
                vals[key] = v
            sess = next((s for s in sessions if s.get("contact") == target and s.get("active")), None)
            if sess is None:
                sess = {"contact": target, "name": self._deep_name(target), "started_at": now_ms,
                        "at": now_ms, "active": True}
                sessions.append(sess)
            sess["name"] = self._deep_name(target)
            sess["at"] = now_ms
            sess["active"] = True
            sess.update(vals)
            return
        if action == "finish":
            target = cid
            sess = next((s for s in sessions if s.get("contact") == target and s.get("active")), None)
            if sess is None:
                raise TalkError(404, "還沒有開始回報")
            sess["active"] = False
            summary_keys = tuple(dict.fromkeys(fields + (("alt", "dist_km", "steps", "kcal", "hr_max",
                                                          "elapsed_sec", "hr", "remain_km", "climb_m",
                                                          "remain_climb_m", "moving_sec", "rest_sec",
                                                          "hr_zone", "summit", "summit_at", "resting")
                                                         if is_hiking else ())))
            summary = {k: sess[k] for k in summary_keys if k in sess}
            summary["started_at"] = sess.get("started_at")
            summary["last_at"] = sess.get("at")
            block.setdefault("finish", []).append({"contact": target, "name": self._deep_name(target),
                                                   "at": now_ms, "summary": summary})
            return
        if action in ("rest", "summit") and is_hiking:
            target = str(body.get("contact") or cid)
            if target != cid:
                self._deep_require_manager(g, ev, cid)
            sess = next((s for s in sessions if s.get("contact") == target and s.get("active")), None)
            if sess is None:
                raise TalkError(404, "還沒有開始回報")
            if action == "rest":
                on = body.get("on")
                if not isinstance(on, bool):
                    raise TalkError(400, "格式不對")
                sess["resting"] = on
                return
            # summit
            for k, lo, hi in (("lat", -90, 90), ("lon", -180, 180)):
                if body.get(k) is not None:
                    v = body.get(k)
                    if isinstance(v, bool) or not isinstance(v, (int, float)) or not (lo <= v <= hi):
                        raise TalkError(400, "格式不對")
                    sess[k] = v
            sess["summit_at"] = now_ms
            sess["summit"] = True
            return
        if action == "broadcast" and is_hiking:
            media_id = body.get("media_id")
            if not isinstance(media_id, str) or not media_id:
                raise TalkError(400, "找不到這個媒體")
            dur = body.get("dur_sec")
            if dur is not None:
                if isinstance(dur, bool) or not isinstance(dur, (int, float)) or not (0 <= dur <= 3600):
                    raise TalkError(400, "格式不對")
                dur = round(float(dur), 1)
            msg = self._gpost(g, cid, "hiking_voice", media_id=media_id, dur=dur,
                              width=(media_info or {}).get("width"), height=(media_info or {}).get("height"),
                              thumb=bool((media_info or {}).get("has_thumb")),
                              text=str(body.get("text") or "")[:120] or None)
            rec = {"id": msg["seq"], "seq": msg["seq"], "media_id": media_id, "dur": dur,
                   "by": cid, "byName": self._deep_name(cid), "at": now_ms}
            block.setdefault("broadcasts", []).append(rec)
            if len(block["broadcasts"]) > 200:
                del block["broadcasts"][:len(block["broadcasts"]) - 200]
            return
        raise TalkError(404, "not found")

    def _deep_golf_action(self, g, ev, block, action, body, cid, now_ms):
        if action in ("setup", "next_hole", "finish"):
            self._deep_require_manager(g, ev, cid)
        if action == "setup":
            teams_raw = body.get("teams")
            players_raw = body.get("players")
            if not isinstance(teams_raw, list) or not teams_raw or len(teams_raw) > 8:
                raise TalkError(400, "格式不對")
            teams, team_ids = [], set()
            for t in teams_raw:
                if not isinstance(t, dict):
                    raise TalkError(400, "格式不對")
                tid = str(t.get("id") or "").strip()[:8]
                name = str(t.get("name") or "").strip()[:40]
                if not tid or not name or tid in team_ids:
                    raise TalkError(400, "格式不對")
                hole = t.get("hole", 1)
                if type(hole) is not int or not (1 <= hole <= 18):
                    raise TalkError(400, "格式不對")
                tee = t.get("tee_time")
                if tee is not None and not isinstance(tee, (str, int)):
                    raise TalkError(400, "格式不對")
                teams.append({"id": tid, "name": name, "tee_time": tee, "hole": hole, "par": t.get("par", 4)})
                team_ids.add(tid)
            if not isinstance(players_raw, list) or not players_raw or len(players_raw) > 40:
                raise TalkError(400, "格式不對")
            old = {p.get("contact"): p for p in (block.get("players") or [])}
            players = []
            for p in players_raw:
                if not isinstance(p, dict):
                    raise TalkError(400, "格式不對")
                pc = str(p.get("contact") or "")
                self._deep_member(g, pc)
                if p.get("group") not in team_ids:
                    raise TalkError(400, "組別不對")
                prev = old.get(pc) or {}
                pl = {"contact": pc, "name": self._deep_name(pc), "group": p.get("group"),
                      "strokes": prev.get("strokes") or {}}
                if p.get("handicap") is not None:
                    pl["handicap"] = self._deep_num(p.get("handicap"), 0, 100)
                elif prev.get("handicap") is not None:
                    pl["handicap"] = prev["handicap"]
                players.append(pl)
            block["teams"], block["players"] = teams, players
            block["started_at"] = block.get("started_at") or now_ms
            block["ended_at"] = None
            return
        if action == "stroke":
            hole, strokes = body.get("hole"), body.get("strokes")
            if type(hole) is not int or not (1 <= hole <= 18):
                raise TalkError(400, "格式不對")
            if type(strokes) is not int or not (0 <= strokes <= 99):
                raise TalkError(400, "格式不對")
            player = next((p for p in (block.get("players") or []) if p.get("contact") == cid), None)
            if player is None:
                raise TalkError(404, "找不到這個球員")
            player.setdefault("strokes", {})[str(hole)] = strokes
            return
        if action == "next_hole":
            teams = block.get("teams") or []
            tid = body.get("team")
            targets = teams
            if tid is not None:
                targets = [t for t in teams if t.get("id") == str(tid)]
                if not targets:
                    raise TalkError(404, "找不到這組")
            for t in targets:
                if type(t.get("hole")) is int and t["hole"] < 18:
                    t["hole"] += 1
            return
        if action == "finish":
            block["ended_at"] = now_ms
            return
        raise TalkError(404, "not found")

    def group_deep_safety_get(self, contact_token, gid, week=False):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天沒有平安頁")
            out = self._safety_view(g)
            if week:
                wf = (g.get("safety") or {}).get("week_food")
                out["week_food"] = wf if isinstance(wf, dict) else {}
            return {"safety": out}

    def group_safety_appointments(self, contact_token, gid, body):
        """A33：新增回診／重要日期（群組成員；最多 20 筆；next_appointments 由 deep/safety 回）。"""
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天沒有平安頁")
            self._ensure_writable(g)
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            title = str(body.get("title") or "").strip()[:80]
            if not title:
                raise TalkError(400, "要填標題")
            at = body.get("at")
            if type(at) is not int or at <= 0:
                raise TalkError(400, "時間不對")
            note = str(body.get("note") or "").strip()[:200]
            who = body.get("who")
            if who is not None:
                who = str(who)
                if who not in g.get("members", []):
                    raise TalkError(404, "這個人不在群組裡")
            appts = g.setdefault("appointments", [])
            if len(appts) >= 20:
                raise TalkError(400, "回診日期太多了")
            appt = {"id": _rand(10), "title": title, "at": at, "note": note, "who": who,
                    "made_by": cid, "created_at": int(self.clock() * 1000)}
            appts.append(appt)
            self._bump(g)
            self._save_groups()
            return {"ok": True, "appointment": appt, "safety": self._safety_view(g)}

    def group_deep_safety_report(self, contact_token, gid, body):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            if g.get("dm"):
                raise TalkError(400, "一對一聊天沒有平安頁")
            self._ensure_writable(g)
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            state = body.get("state")
            if state not in ("ok", "help", "home", "out"):
                raise TalkError(400, "狀態不對")
            msg = str(body.get("message") or "").strip()[:100]
            safety = g.setdefault("safety", {})
            reports = safety.setdefault("reports", [])
            rep = {"contact": cid, "name": self._deep_name(cid), "state": state,
                   "at": int(self.clock() * 1000)}
            if msg:
                rep["message"] = msg
            if "batt" in body and body.get("batt") is not None:
                batt = body.get("batt")
                if isinstance(batt, bool) or not isinstance(batt, int) or not (0 <= batt <= 100):
                    raise TalkError(400, "格式不對")
                rep["batt"] = batt
            reports.append(rep)
            if len(reports) > 500:
                del reports[:len(reports) - 500]
            return {"safety": self._safety_view(g)}

    def _safety_view(self, g):
        import time as _time
        safety = g.get("safety") or {}
        reports = safety.get("reports") or []
        latest = {}
        for r in reports:
            latest[r.get("contact")] = r
        statuses = []
        for m in g.get("members", []):
            r = latest.get(m)
            batt = r.get("batt") if r and type(r.get("batt")) is int and 0 <= r["batt"] <= 100 else None
            item = {"contact": m, "name": self._deep_name(m),
                    "state": r.get("state") if r else "unknown", "at": r.get("at") if r else None,
                    "batt": batt}
            if r and r.get("message"):
                item["message"] = r.get("message")
            statuses.append(item)
        now = _time.time()
        week = []
        for i in range(6, -1, -1):
            day = _time.strftime("%Y-%m-%d", _time.localtime(now - i * 86400))
            cnt = sum(1 for r in reports if isinstance(r.get("at"), int)
                      and _time.strftime("%Y-%m-%d", _time.localtime(r["at"] / 1000.0)) == day)
            week.append(f"{day} {cnt} 次")
        now_ms = int(now * 1000)
        appts = []
        for a in (g.get("appointments") or []):
            if not isinstance(a, dict) or type(a.get("at")) is not int or a["at"] < now_ms - 86400000:
                continue
            appts.append({"id": a.get("id"), "title": a.get("title", ""), "at": a.get("at"),
                          "note": a.get("note", ""), "who": a.get("who"),
                          "made_by": a.get("made_by"), "created_at": a.get("created_at")})
        appts.sort(key=lambda x: x["at"])
        if not appts:
            appts = [a for a in (safety.get("next_appointments") or []) if isinstance(a, dict)]
        return {"statuses": statuses, "week": week, "next_appointments": appts[:12]}

    # ---- A23：活動投票（建立／投票／截止／刪除） ----
    def _event_poll_scope(self, gid, eid, cid):
        """回 (g, ev)；需為成員、群組未封存、非一對一。"""
        g = self._group(gid, cid)
        if g.get("dm"):
            raise TalkError(400, "一對一聊天沒有活動投票")
        self._ensure_writable(g)
        return g, self._event_defaults(self._event_or_404(g, eid))

    def group_event_poll_create(self, contact_token, gid, eid, body):
        with self.cond:
            cid = self._me(contact_token)
            g, ev = self._event_poll_scope(gid, eid, cid)
            if cid not in (ev.get("host") or ev.get("created_by"), g.get("owner")):
                raise TalkError(403, "只有主辦人或群管理者可以建立投票")
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            question = body.get("question")
            if not isinstance(question, str) or not (1 <= len(question.strip()) <= 80):
                raise TalkError(400, "投票問題不對")
            question = question.strip()
            kind = body.get("kind") or "general"
            if kind not in ("general", "time"):
                raise TalkError(400, "投票種類不對")
            opts = body.get("options")
            if not isinstance(opts, list) or not (2 <= len(opts) <= 10):
                raise TalkError(400, "投票選項不對")
            parsed, seen, out_opts = [], set(), []
            for raw in opts:
                if isinstance(raw, dict):
                    text, at = raw.get("text"), raw.get("at")
                else:
                    text, at = raw, None
                if not isinstance(text, str):
                    raise TalkError(400, "投票選項不對")
                text = text.strip()
                if not (1 <= len(text) <= 40):
                    raise TalkError(400, "投票選項不對")
                if text in seen:
                    raise TalkError(400, "投票選項不對")
                seen.add(text)
                item = {"id": _rand(8), "text": text}
                if kind == "time":
                    if type(at) is not int or at <= 0:
                        raise TalkError(400, "投票選項不對")
                    item["at"] = at
                elif at is not None:
                    if type(at) is not int or at <= 0:
                        raise TalkError(400, "投票選項不對")
                    item["at"] = at
                out_opts.append(item)
            polls = ev.setdefault("polls", [])
            if len(polls) >= 20:
                raise TalkError(400, "投票太多了")
            poll = {"id": _rand(10), "question": question, "kind": kind, "options": out_opts,
                    "votes": {}, "closed": False, "created_at": int(self.clock() * 1000)}
            polls.append(poll)
            self._bump(g)
            self._save_groups()
            return {"poll": self._poll_view(poll, cid)}

    def group_event_poll_vote(self, contact_token, gid, eid, pid, body):
        with self.cond:
            cid = self._me(contact_token)
            g, ev = self._event_poll_scope(gid, eid, cid)
            poll = self._poll_or_404(ev, pid)
            if poll.get("closed"):
                raise TalkError(409, "投票已截止")
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            oid = body.get("option_id")
            if not isinstance(oid, str) or oid not in [o.get("id") for o in (poll.get("options") or [])]:
                raise TalkError(400, "投票選項不對")
            poll.setdefault("votes", {})[cid] = oid
            self._bump(g)
            self._save_groups()
            return {"poll": self._poll_view(poll, cid)}

    def group_event_poll_close(self, contact_token, gid, eid, pid, body):
        with self.cond:
            cid = self._me(contact_token)
            g, ev = self._event_poll_scope(gid, eid, cid)
            if cid not in (ev.get("host") or ev.get("created_by"), g.get("owner")):
                raise TalkError(403, "只有主辦人或群管理者可以截止投票")
            poll = self._poll_or_404(ev, pid)
            poll["closed"] = True
            self._bump(g)
            self._save_groups()
            return {"poll": self._poll_view(poll, cid)}

    def group_event_poll_delete(self, contact_token, gid, eid, pid):
        with self.cond:
            cid = self._me(contact_token)
            g, ev = self._event_poll_scope(gid, eid, cid)
            if cid not in (ev.get("host") or ev.get("created_by"), g.get("owner")):
                raise TalkError(403, "只有主辦人或群管理者可以刪除投票")
            poll = self._poll_or_404(ev, pid)
            ev["polls"] = [p for p in (ev.get("polls") or []) if p is not poll]
            self._bump(g)
            self._save_groups()
            return {"ok": True, "deleted": poll.get("id")}

    # ---- A23.5：費用繳費／活動照片打卡／GPS 共享 ----
    def group_event_fee_pay(self, contact_token, gid, eid, body):
        with self.cond:
            cid = self._me(contact_token)
            g, ev = self._event_poll_scope(gid, eid, cid)
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            amount = body.get("amount")
            if amount is None:
                fee = ev.get("fee")
                amount = fee if isinstance(fee, (int, float)) and not isinstance(fee, bool) else 0
            if isinstance(amount, bool) or not isinstance(amount, (int, float)) or amount < 0 or amount > 1000000:
                raise TalkError(400, "金額不對")
            amount = int(amount) if float(amount).is_integer() else round(float(amount), 2)
            pays = ev.setdefault("fee_payments", {})
            pays[cid] = amount
            total = sum(float(x) for x in pays.values())
            total = int(total) if total.is_integer() else round(total, 2)
            ev["fee_paid"] = total
            self._bump(g)
            self._save_groups()
            return {"event": self._event_detail(g, ev, cid), "fee_paid": total,
                    "amount": amount, "my_fee_paid": amount}

    def group_event_photo_add(self, contact_token, gid, eid, media_id, info, caption=None):
        with self.cond:
            cid = self._me(contact_token)
            g, ev = self._event_poll_scope(gid, eid, cid)
            if not isinstance(media_id, str) or not media_id:
                raise TalkError(400, "找不到這個媒體")
            photos = ev.setdefault("photos", [])
            existing = next((p for p in photos if p.get("media_id") == media_id), None)
            if existing is not None:
                return {"photo": existing, "event": self._event_detail(g, ev, cid)}
            if len(photos) >= 200:
                raise TalkError(400, "活動照片太多了")
            now_ms = int(self.clock() * 1000)
            photo = {"id": _rand(10), "media_id": media_id, "by": cid, "at": now_ms,
                     "width": (info or {}).get("width"), "height": (info or {}).get("height"),
                     "thumb": bool((info or {}).get("has_thumb"))}
            cap = str(caption or "").strip()[:80]
            if cap:
                photo["caption"] = cap
            photos.append(photo)
            self._bump(g)
            self._save_groups()
            return {"photo": photo, "event": self._event_detail(g, ev, cid)}

    def group_event_gps_share(self, contact_token, gid, eid, body):
        with self.cond:
            cid = self._me(contact_token)
            g, ev = self._event_poll_scope(gid, eid, cid)
            if not isinstance(body, dict):
                raise TalkError(400, "格式不對")
            active = body.get("active")
            if not isinstance(active, bool):
                raise TalkError(400, "格式不對")
            now_ms = int(self.clock() * 1000)
            if active:
                until = body.get("until")
                if until is not None and (type(until) is not int or until <= now_ms):
                    raise TalkError(400, "共享時間不對")
                state = {"active": True, "by": cid, "at": now_ms}
                if until is not None:
                    state["until"] = until
                ev["gps_share"] = state
            else:
                ev["gps_share"] = {"active": False}
            self._bump(g)
            self._save_groups()
            return {"event": self._event_detail(g, ev, cid), "gps_share": ev["gps_share"]}

    def group_event_action(self, contact_token, gid, eid, action, body):
        with self.cond:
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            body = body if isinstance(body, dict) else {}
            new_team = action == "duplicate" and body.get("new_team") is True
            if not new_team:
                self._ensure_writable(g)
            ev = self._event_defaults(self._event_or_404(g, eid))
            if cid not in (ev.get("host") or ev.get("created_by"), g.get("owner")):
                raise TalkError(403, "只有主辦人或群管理者可以操作活動")
            now_ms = int(self.clock() * 1000)
            if new_team:
                # A22：封存活動團「再發起一次」＝建立新的活動團（原成員自動加入；原團保持封存）
                at = body.get("at") if type(body.get("at")) is int and body.get("at") > 0 else ev.get("at")
                new_gid = _rand(10)
                ng = {"id": new_gid,
                      "name": (str(body.get("name") or ev.get("title") or "活動團").strip()[:40] or "活動團"),
                      "owner": cid, "members": list(g.get("members") or []), "invited": [],
                      "created": self.clock(), "seq": 0, "msgs": [], "kind": "activity"}
                self._group_settings_fields(ng, {"can_host": g.get("can_host") or "all",
                                                 "pinned_samples": [], "event_date": at,
                                                 "archived": False}, creating=True)
                self.groups[new_gid] = ng
                newev = {"id": _rand(10), "title": ev.get("title", ""),
                         "sample": ev.get("sample") or "custom", "status": "open", "at": at,
                         "poll": bool(ev.get("poll")), "place": deepcopy(ev.get("place")),
                         "capacity": ev.get("capacity"), "fee": ev.get("fee"),
                         "min_people": ev.get("min_people"), "invite_scope": "all", "invited": [],
                         "series_id": None, "recurrence": deepcopy(ev.get("recurrence")),
                         "modules": deepcopy(ev.get("modules") or []), "created": now_ms,
                         "created_by": cid, "host": cid, "confirmed": [cid], "declined": [],
                         "maybe": [], "waitlist": [], "packing": deepcopy(ev.get("packing") or []),
                         "expenses": [], "polls": [], "photos": [], "gps_share": {"active": False},
                         "fee_paid": 0, "archived_at": None}
                ng["events"] = [newev]
                self._gpost(ng, cid, "created")
                if newev.get("recurrence") and isinstance(at, int):
                    self._event_ensure_next(ng, newev)
                self._bump(ng)
                self._save_groups()
                return {"event": self._event_detail(ng, newev, cid), "group": self._gbrief(ng, cid)}
            if action == "reschedule":
                if body.get("poll") is True:
                    ev["poll"] = True
                    ev["at"] = None
                else:
                    at = body.get("at")
                    if type(at) is not int or at <= 0:
                        raise TalkError(400, "活動時間不對")
                    ev["at"] = at
                    ev["poll"] = False
                ev["status"] = "open"
            elif action == "cancel":
                reason = str(body.get("reason") or "").strip()[:200]
                if not reason:
                    raise TalkError(400, "要寫取消原因")
                scope = body.get("scope") or "this"
                if scope not in ("this", "series"):
                    raise TalkError(400, "取消範圍不對")
                targets = ([e for e in (g.get("events") or [])
                            if ev.get("series_id") and e.get("series_id") == ev.get("series_id")]
                           if scope == "series" else [ev])
                for t in targets:
                    t["status"] = "cancelled"
                    t["cancelled_at"] = now_ms
                    t["cancel_reason"] = reason
            elif action == "duplicate":
                at = body.get("at") if type(body.get("at")) is int and body.get("at") > 0 else ev.get("at")
                events = g.setdefault("events", [])
                while len(events) >= MAX_GROUP_EVENTS:
                    events.pop(0)
                new = {"id": _rand(10), "title": ev.get("title", ""), "sample": ev.get("sample") or "custom",
                       "status": "open", "at": at, "poll": bool(ev.get("poll")),
                       "place": deepcopy(ev.get("place")), "capacity": ev.get("capacity"),
                       "fee": ev.get("fee"), "min_people": ev.get("min_people"),
                       "invite_scope": ev.get("invite_scope") or "all", "invited": deepcopy(ev.get("invited")),
                       "series_id": ev.get("series_id") if ev.get("recurrence") else None,
                       "recurrence": deepcopy(ev.get("recurrence")),
                       "modules": deepcopy(ev.get("modules") or []),
                       "created": now_ms, "created_by": cid, "host": cid,
                       "confirmed": [cid], "declined": [], "maybe": [], "waitlist": [],
                       "packing": deepcopy(ev.get("packing") or []), "expenses": [], "polls": [], "photos": [],
                       "gps_share": {"active": False}, "fee_paid": 0, "archived_at": None}
                events.append(new)
                ev = new
            elif action == "archive":
                ev["status"] = "archived"
                ev["archived_at"] = now_ms
            else:
                raise TalkError(404, "找不到這個操作")
            self._bump(g)
            self._save_groups()
            return {"event": self._event_detail(g, ev, cid)}

    def group_call(self, contact_token, gid, name=None, lang=None, p2p=False):
        """群組通話：開一間房（我是 owner），群組裡其他人都響；聊天室留一則「通話」。"""
        with self.cond:
            self._sweep()
            cid = self._me(contact_token)
            g = self._group(gid, cid)
            now = self.clock()
            if now - self.last_call.get(cid, 0) < CALL_GAP:
                raise TalkError(429, "打太快了，等幾秒再試")
            self.last_call[cid] = now
            c = self.contacts.setdefault(cid, {"peers": [], "hash": _hash(_rand(48))})
            c.setdefault("name", ((c.get("profile") or {}).get("name") or "") if isinstance(c.get("profile"), dict) else "")
            c.setdefault("lang", "")
            if name:
                c["name"] = str(name)[:30]
            if lang:
                c["lang"] = str(lang)[:20]
            room = self._new_room(c.get("dev"))
            room["group"] = g["id"]
            room["group_name"] = g["name"]
            mid, token = self._add(room, c["name"], c["lang"], owner=True, contact=cid, p2p=False)   # 群組不用直連
            for m in g["members"]:
                if m != cid:
                    self.rings.setdefault(m, []).append({"room": room["id"], "code": room["code"], "from": cid,
                                                          "name": c["name"], "lang": c["lang"], "at": now,
                                                          "group": g["id"], "gname": g["name"]})
                    self._ring_push(m, self.rings[m][-1])
            self._gpost(g, cid, "call", room=room["id"], code=room["code"])
            self._save_groups()
            return {"room": room["id"], "code": room["code"], "member": mid, "token": token,
                    "members": self._public_members(room), "contact": {"id": cid}, "group": g["id"]}

    def group_seqs(self, cid):
        return {g["id"]: {"seq": g["seq"], "name": g["name"], "dm": bool(g.get("dm"))} for g in self.groups.values() if cid in g["members"]}
