#!/usr/bin/env python3
"""大D Android：用 Google Play Developer API 把已簽署 AAB 發布到內部測試軌。

只用標準函式庫＋系統 openssl（簽 JWT）。服務帳戶金鑰 JSON 放
~/Library/Application Support/Dylan/Signing/play-api.json（權限 600），內容不印出。

  python3 -I tools/store/play_release.py check
  python3 -I tools/store/play_release.py upload <signed.aab> --version-code 412 --name 1.1.412 [--notes 文字]

upload 流程：建立 edit → 上傳 AAB → 核對 versionCode → 內部測試軌設為這一版（completed）→ commit。
任何一步失敗就不 commit（edit 自動作廢），Play 上的內測版不受影響。
"""
import argparse, base64, json, os, stat, subprocess, sys, tempfile, time, urllib.error, urllib.parse, urllib.request

PACKAGE = "tw.dylan.wristai"
TRACK = "internal"
KEY_PATH = os.path.expanduser("~/Library/Application Support/Dylan/Signing/play-api.json")
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}"
UPLOAD = f"https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/{PACKAGE}"
SCOPE = "https://www.googleapis.com/auth/androidpublisher"


def b64url(b: bytes) -> str:
    return base64.urlsafe_b64encode(b).rstrip(b"=").decode()


def load_key() -> dict:
    if not os.path.exists(KEY_PATH):
        sys.exit(f"找不到服務帳戶金鑰：{KEY_PATH}（見 交接/STORE_API.md）")
    mode = stat.S_IMODE(os.stat(KEY_PATH).st_mode)
    if mode & 0o077:
        sys.exit(f"金鑰權限是 {oct(mode)}，請先 chmod 600")
    with open(KEY_PATH, encoding="utf-8") as f:
        k = json.load(f)
    for field in ("client_email", "private_key", "token_uri"):
        if not k.get(field):
            sys.exit(f"金鑰 JSON 缺 {field}")
    return k


def rs256(pem: str, data: bytes) -> bytes:
    # 私鑰只寫進 600 的暫存檔給 openssl 讀，用完即刪
    fd, path = tempfile.mkstemp(suffix=".pem")
    try:
        os.fchmod(fd, 0o600)
        os.write(fd, pem.encode())
        os.close(fd)
        return subprocess.run(["openssl", "dgst", "-sha256", "-sign", path], input=data,
                              capture_output=True, check=True).stdout
    finally:
        os.unlink(path)


def token(k: dict) -> str:
    now = int(time.time())
    head = b64url(json.dumps({"alg": "RS256", "typ": "JWT"}).encode())
    body = b64url(json.dumps({"iss": k["client_email"], "scope": SCOPE, "aud": k["token_uri"],
                              "iat": now, "exp": now + 3000}).encode())
    signing = f"{head}.{body}".encode()
    jwt = f"{head}.{body}.{b64url(rs256(k['private_key'], signing))}"
    form = urllib.parse.urlencode({"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
                                   "assertion": jwt}).encode()
    return call("POST", k["token_uri"], None, form, "application/x-www-form-urlencoded")["access_token"]


def call(method, url, tok, data=None, ctype="application/json", timeout=120):
    req = urllib.request.Request(url, data=data, method=method)
    if tok:
        req.add_header("Authorization", f"Bearer {tok}")
    if data is not None:
        req.add_header("Content-Type", ctype)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            raw = r.read()
    except urllib.error.HTTPError as e:
        detail = e.read().decode(errors="replace")[:800]
        sys.exit(f"{method} {url.split('?')[0]} → HTTP {e.code}\n{detail}")
    return json.loads(raw) if raw else {}


def jbody(obj) -> bytes:
    return json.dumps(obj, ensure_ascii=False).encode()


def show_track(tok, edit):
    t = call("GET", f"{API}/edits/{edit}/tracks/{TRACK}", tok)
    for r in t.get("releases", []):
        print(f"  {TRACK}: {r.get('name', '?')} versionCodes={r.get('versionCodes')} status={r.get('status')}")


def cmd_check(_):
    k = load_key()
    tok = token(k)
    edit = call("POST", f"{API}/edits", tok, jbody({}))["id"]
    print(f"服務帳戶可存取 {PACKAGE}")
    show_track(tok, edit)
    call("DELETE", f"{API}/edits/{edit}", tok)


def cmd_upload(a):
    if not os.path.isfile(a.aab):
        sys.exit(f"找不到 AAB：{a.aab}")
    k = load_key()
    tok = token(k)
    edit = call("POST", f"{API}/edits", tok, jbody({}))["id"]
    print("目前內測軌：")
    show_track(tok, edit)
    size = os.path.getsize(a.aab)
    print(f"上傳 {os.path.basename(a.aab)}（{size:,} bytes）…")
    with open(a.aab, "rb") as f:
        data = f.read()
    b = call("POST", f"{UPLOAD}/edits/{edit}/bundles?uploadType=media", tok, data,
             "application/octet-stream", timeout=1800)
    vc = int(b.get("versionCode", -1))
    print(f"Play 收到 versionCode {vc}，sha256 {b.get('sha256', '?')[:16]}…")
    if vc != a.version_code:
        call("DELETE", f"{API}/edits/{edit}", tok)
        sys.exit(f"versionCode 不符（預期 {a.version_code}），已作廢這次 edit")
    release = {"name": a.name, "versionCodes": [str(vc)], "status": "completed"}
    if a.notes:
        release["releaseNotes"] = [{"language": "zh-TW", "text": a.notes}]
    call("PUT", f"{API}/edits/{edit}/tracks/{TRACK}", tok, jbody({"track": TRACK, "releases": [release]}))
    call("POST", f"{API}/edits/{edit}:commit", tok, jbody({}))
    print("已發布。內測軌現在：")
    edit2 = call("POST", f"{API}/edits", tok, jbody({}))["id"]
    show_track(tok, edit2)
    call("DELETE", f"{API}/edits/{edit2}", tok)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)
    sub.add_parser("check", help="確認金鑰與權限，列出內測軌目前版本（不改任何東西）").set_defaults(fn=cmd_check)
    u = sub.add_parser("upload", help="上傳 AAB 並發布到內部測試軌")
    u.add_argument("aab")
    u.add_argument("--version-code", type=int, required=True)
    u.add_argument("--name", required=True, help="版本名稱，例如 1.1.412")
    u.add_argument("--notes", help="版本說明（zh-TW），可省略")
    u.set_defaults(fn=cmd_upload)
    a = p.parse_args()
    a.fn(a)


if __name__ == "__main__":
    main()
