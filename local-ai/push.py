"""來電推播：App 關掉時也能響（iOS：APNs VoIP 推播 → CallKit；Android：FCM 高優先資料訊息 → Telecom）。

不加新的 Python 套件：簽章用系統的 openssl、APNs（只能 HTTP/2）用系統的 curl、FCM 用 urllib。
設定放在 ~/dylan-local/push/（不進 repo、權限 600）；沒有設定檔 = 不送（App 照舊，開著才收得到來電）：

    push/apns.json   {"key_file": "AuthKey_XXXXXXXXXX.p8", "key_id": "XXXXXXXXXX", "team_id": "XXXXXXXXXX",
                      "topic": "tw.dylan.wristai.voip"}
                     （key_file 相對於 push/；.p8 是 Apple Developer → Keys 建的 APNs 金鑰）
    push/fcm.json    Firebase 專案的服務帳號金鑰（Firebase 主控台 → 專案設定 → 服務帳號 → 產生新的私密金鑰）

每個 token 帶 env：sandbox（Xcode 直接裝的）或 prod（TestFlight／App Store）。
"""
import base64
import hashlib
import json
import os
import subprocess
import tempfile
import threading
import time
import urllib.error
import urllib.parse
import urllib.request

FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging"


def b64url(data):
    if isinstance(data, str):
        data = data.encode()
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def openssl_sign(key_path, data):
    """用 openssl 對 data 做 SHA-256 簽章（EC 回 DER、RSA 回原始簽章）。"""
    p = subprocess.run(["openssl", "dgst", "-sha256", "-sign", key_path], input=data,
                       stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=10)
    if p.returncode != 0:
        raise RuntimeError("openssl: " + p.stderr.decode(errors="replace")[:200])
    return p.stdout


def der_to_raw(der, size=32):
    """ECDSA 的 DER 簽章 → JWT 要的 r‖s（各 32 位元組）。"""
    if len(der) < 8 or der[0] != 0x30:
        raise ValueError("bad DER")
    i = 2 if der[1] < 0x80 else 2 + (der[1] & 0x7F)
    out = b""
    for _ in range(2):
        if der[i] != 0x02:
            raise ValueError("bad DER")
        n = der[i + 1]
        v = der[i + 2:i + 2 + n].lstrip(b"\x00")
        if len(v) > size:
            raise ValueError("bad DER")
        out += v.rjust(size, b"\x00")
        i += 2 + n
    return out


def jwt_es256(key_path, kid, claims):
    head = b64url(json.dumps({"alg": "ES256", "kid": kid}, separators=(",", ":")))
    body = b64url(json.dumps(claims, separators=(",", ":")))
    msg = (head + "." + body).encode()
    return head + "." + body + "." + b64url(der_to_raw(openssl_sign(key_path, msg)))


def jwt_rs256(key_path, claims):
    head = b64url(json.dumps({"alg": "RS256", "typ": "JWT"}, separators=(",", ":")))
    body = b64url(json.dumps(claims, separators=(",", ":")))
    msg = (head + "." + body).encode()
    return head + "." + body + "." + b64url(openssl_sign(key_path, msg))


def _curl_quote(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"') + '"'


class Push:
    def __init__(self, folder, log=print):
        self.dir = folder
        self.log = log
        self.lock = threading.Lock()
        self._apns_jwt = (None, 0.0)
        self._fcm_tok = (None, 0.0)
        self._fcm_key = None   # 服務帳號私鑰寫成的暫存 PEM（openssl 要檔案）

    # ---------- 設定 ----------
    def _read(self, name):
        p = os.path.join(self.dir, name)
        if not os.path.exists(p):
            return None
        try:
            with open(p, encoding="utf-8") as f:
                return json.load(f)
        except (OSError, ValueError) as e:
            self.log(f"push: {name} 讀不到（{e}）")
            return None

    def status(self):
        a, f = self._read("apns.json"), self._read("fcm.json")
        return {"apns": bool(a and a.get("key_id") and a.get("team_id")), "fcm": bool(f and f.get("private_key"))}

    # ---------- 送 ----------
    def send(self, target, payload):
        """target = {"p": "apns"|"fcm", "t": token, "env": "sandbox"|"prod"}；回 "ok"、"gone"（token 失效，該刪）或 "fail"。"""
        try:
            if target.get("p") == "apns-chat":
                return self._apns(target, payload) if payload.get("t") in ("chat", "photo_wake", "photo_request", "photo_relay") else "fail"
            if target.get("p") == "apns":
                return self._apns(target, payload)
            if target.get("p") == "fcm":
                return self._fcm(target, payload)
        except Exception as e:   # noqa: BLE001  推播失敗不能影響通話
            self.log(f"push: {target.get('p')} 失敗：{e}")
        return "fail"

    def _apns(self, target, payload):
        cfg = self._read("apns.json")
        if not cfg:
            return "fail"
        with self.lock:
            jwt, at = self._apns_jwt
            if not jwt or time.time() - at > 45 * 60:   # Apple：20～60 分鐘換一次
                key = os.path.join(self.dir, cfg["key_file"])
                jwt = jwt_es256(key, cfg["key_id"], {"iss": cfg["team_id"], "iat": int(time.time())})
                self._apns_jwt = (jwt, time.time())
        host = "api.sandbox.push.apple.com" if target.get("env") == "sandbox" else "api.push.apple.com"
        tok = "".join(c for c in str(target["t"]) if c in "0123456789abcdefABCDEF")
        chat = target.get("p") == "apns-chat"
        topic = cfg.get("topic", "tw.dylan.wristai.voip")
        offer = chat and payload.get("t") == "photo_wake" and (payload.get("offer") == "1" or target.get("photo_auto") is False)
        wake = chat and not offer and payload.get("t") in ("photo_wake", "photo_request", "photo_relay")   # 中繼照片：背景叫醒去取密文
        if chat:
            topic = cfg.get("chat_topic", topic.removesuffix(".voip"))
            thread = hashlib.sha256(f'{payload["me"]}|{payload["gid"]}'.encode()).hexdigest()
            if wake: payload = {**payload, "aps": {"content-available": 1}}
            else: payload = {**payload, "aps": {"alert": {"title": "大D", "loc-key": "DYLAN_CHAT_PHOTO_OFFER" if offer else "DYLAN_CHAT_VIDEO_INVITE" if payload.get("k") == "video" else "DYLAN_CHAT_NOTIFICATION"},
                                          "sound": "DylanChatChime.caf" if target.get("sound") == "DylanChatChime.caf" else "default",
                                          "thread-id": thread}}
            if offer:
                payload["aps"]["mutable-content"] = 1
                if target.get("photo_auto") is not False:
                    payload["aps"]["content-available"] = 1
            collapse = hashlib.sha256(f'{thread}|{payload["photo"]}'.encode()).hexdigest() if offer else thread
        if target.get("bundle") == "app.bluemagpie.chat":
            topic = "app.bluemagpie.chat" if chat else "app.bluemagpie.chat.voip"
        conf = "\n".join([
            "url = " + _curl_quote(f"https://{host}/3/device/{tok}"),
            "header = " + _curl_quote("authorization: bearer " + jwt),
            "header = " + _curl_quote("apns-topic: " + topic),
            "header = " + _curl_quote("apns-push-type: " + ("background" if wake else "alert" if chat else "voip")),
            "header = " + _curl_quote("apns-priority: " + ("5" if wake else "10")),
            "header = " + _curl_quote("apns-expiration: " + (str(int(time.time()) + 3600) if chat and not wake else "0")),
        ] + (["header = " + _curl_quote("apns-collapse-id: " + collapse)] if chat and not wake else [])) + "\n"
        fd, path = tempfile.mkstemp(prefix="apns-", suffix=".cfg")
        try:
            os.write(fd, conf.encode())
            os.close(fd)
            p = subprocess.run(["curl", "--http2", "-sS", "-K", path, "--data-binary", "@-", "-w", "\n%{http_code}"],
                               input=json.dumps(payload).encode(), stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=15)
        finally:
            os.unlink(path)
        out = p.stdout.decode(errors="replace").rsplit("\n", 1)
        code = out[-1].strip() if out else ""
        if code == "200":
            return "ok"
        body = out[0] if len(out) > 1 else ""
        self.log(f"push: APNs {code} {body[:120]} {p.stderr.decode(errors='replace')[:120]}")
        if code == "410" or "BadDeviceToken" in body or "DeviceTokenNotForTopic" in body:
            return "gone"
        if code == "403" and "ExpiredProviderToken" in body:
            self._apns_jwt = (None, 0.0)
        return "fail"

    def _fcm_access(self, sa):
        with self.lock:
            tok, exp = self._fcm_tok
            if tok and time.time() < exp - 120:
                return tok
            if not self._fcm_key or not os.path.exists(self._fcm_key):
                fd, self._fcm_key = tempfile.mkstemp(prefix="fcm-", suffix=".pem")
                os.write(fd, sa["private_key"].encode())
                os.close(fd)
            now = int(time.time())
            uri = sa.get("token_uri") or "https://oauth2.googleapis.com/token"
            assertion = jwt_rs256(self._fcm_key, {"iss": sa["client_email"], "scope": FCM_SCOPE, "aud": uri,
                                                   "iat": now, "exp": now + 3600})
            data = urllib.parse.urlencode({"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
                                           "assertion": assertion}).encode()
            with urllib.request.urlopen(urllib.request.Request(uri, data=data), timeout=15) as r:
                j = json.load(r)
            self._fcm_tok = (j["access_token"], time.time() + float(j.get("expires_in", 3600)))
            return j["access_token"]

    def _fcm(self, target, payload):
        sa = self._read("fcm.json")
        if not sa:
            return "fail"
        access = self._fcm_access(sa)
        # FCM 保留 data 的 "from"（還有 notification、message_type、google.*、gcm.*）：帶了整則回 400
        # 「Invalid data payload key: from」→ Android 收不到照片、來電推播。改名成 sender（App 先讀 sender 再讀 from）。
        data = {("sender" if k == "from" else k): str(v) for k, v in payload.items() if v is not None}
        msg = {"message": {"token": target["t"], "data": data,
                           "android": {"priority": "HIGH", "ttl": "3600s" if payload.get("t") == "chat" else "60s"}}}
        req = urllib.request.Request(f"https://fcm.googleapis.com/v1/projects/{sa['project_id']}/messages:send",
                                     data=json.dumps(msg).encode(),
                                     headers={"Authorization": "Bearer " + access, "Content-Type": "application/json"})
        try:
            with urllib.request.urlopen(req, timeout=15):
                return "ok"
        except urllib.error.HTTPError as e:
            body = e.read().decode(errors="replace")
            self.log(f"push: FCM {e.code} {body[:160]}")
            if e.code == 404 or "UNREGISTERED" in body or (e.code == 400 and "registration token" in body.lower()):
                return "gone"
            if e.code == 401:
                self._fcm_tok = (None, 0.0)
            return "fail"
