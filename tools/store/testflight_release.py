#!/usr/bin/env python3
"""大D iOS：用 App Store Connect API 上傳 TestFlight（內部＋外部都能用），並把組建加進「大D 內部測試」。

只用標準函式庫＋系統 openssl（簽 ES256 JWT）＋xcodebuild。金鑰放
~/Library/Application Support/Dylan/Signing/：
  asc-api.p8          App Store Connect API 私鑰（權限 600）
  asc-api.properties  兩行：keyId=…、issuerId=…（權限 600）
內容不印出。

  python3 -I tools/store/testflight_release.py check
  python3 -I tools/store/testflight_release.py upload <Dylan-1.1.412.xcarchive>
  python3 -I tools/store/testflight_release.py add-group --version 1.1.412 --build 412 [--wait 1800]

add-group：等 Apple 處理完（VALID）→ 出口合規未申報就停下（由帳戶持有人在 App Store Connect 回答）
→ 加入群組 → 核對 internalBuildState。
"""
import argparse, base64, json, os, plistlib, stat, subprocess, sys, tempfile, time, urllib.error, urllib.parse, urllib.request

APP_ID = None
BUNDLE_ID = os.environ.get("DYLAN_RELEASE_APP_ID", "app.bluemagpie.chat")
TEAM_ID = "PBG6YY45S2"
GROUP = "大D 內部測試"
EXTERNAL_GROUP = "大D 朋友測試"
DIR = os.path.expanduser("~/Library/Application Support/Dylan/Signing")
P8 = os.path.join(DIR, "asc-api.p8")
PROPS = os.path.join(DIR, "asc-api.properties")
API = "https://api.appstoreconnect.apple.com"


def b64url(b: bytes) -> str:
    return base64.urlsafe_b64encode(b).rstrip(b"=").decode()


def private(path):
    if not os.path.exists(path):
        sys.exit(f"找不到 {path}（見 交接/STORE_API.md）")
    mode = stat.S_IMODE(os.stat(path).st_mode)
    if mode & 0o077:
        sys.exit(f"{path} 權限是 {oct(mode)}，請先 chmod 600")


def creds():
    private(P8); private(PROPS)
    kv = {}
    with open(PROPS, encoding="utf-8") as f:
        for line in f:
            if "=" in line and not line.lstrip().startswith("#"):
                k, v = line.split("=", 1)
                kv[k.strip()] = v.strip()
    if not kv.get("keyId") or not kv.get("issuerId"):
        sys.exit("asc-api.properties 要有 keyId= 和 issuerId=")
    return kv["keyId"], kv["issuerId"]


def der_to_raw(der: bytes) -> bytes:
    # ECDSA DER: 30 len 02 lr r 02 ls s → r||s 各 32 bytes
    if der[0] != 0x30:
        raise ValueError("not DER")
    i = 2 if der[1] < 0x80 else 2 + (der[1] & 0x7F)
    out = b""
    for _ in range(2):
        assert der[i] == 0x02
        n = der[i + 1]
        v = der[i + 2:i + 2 + n].lstrip(b"\x00")
        out += v.rjust(32, b"\x00")
        i += 2 + n
    return out


def jwt():
    kid, iss = creds()
    now = int(time.time())
    head = b64url(json.dumps({"alg": "ES256", "kid": kid, "typ": "JWT"}).encode())
    body = b64url(json.dumps({"iss": iss, "iat": now, "exp": now + 1100, "aud": "appstoreconnect-v1"}).encode())
    signing = f"{head}.{body}".encode()
    der = subprocess.run(["openssl", "dgst", "-sha256", "-sign", P8], input=signing,
                         capture_output=True, check=True).stdout
    return f"{head}.{body}.{b64url(der_to_raw(der))}"


def call(method, path, data=None):
    req = urllib.request.Request(API + path, method=method,
                                 data=json.dumps(data).encode() if data is not None else None)
    req.add_header("Authorization", f"Bearer {jwt()}")
    if data is not None:
        req.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            raw = r.read()
    except urllib.error.HTTPError as e:
        sys.exit(f"{method} {path.split('?')[0]} → HTTP {e.code}\n{e.read().decode(errors='replace')[:800]}")
    return json.loads(raw) if raw else {}


def q(params):
    return urllib.parse.urlencode(params, safe="[],")


def find_group(name=GROUP):
    r = call("GET", f"/v1/apps/{APP_ID}/betaGroups?" + q({"limit": 50}))
    for g in r.get("data", []):
        if g["attributes"].get("name") == name:
            return g["id"], g["attributes"].get("isInternalGroup", True)
    sys.exit(f"找不到群組「{name}」")


def find_build(version, build):
    r = call("GET", "/v1/builds?" + q({"filter[app]": APP_ID, "filter[version]": str(build),
                                       "filter[preReleaseVersion.version]": version, "limit": 5}))
    data = r.get("data", [])
    return data[0] if data else None


def cmd_check(_):
    app = call("GET", f"/v1/apps/{APP_ID}")
    print(f"API 金鑰可存取 App：{app['data']['attributes'].get('bundleId')}")
    gid, _ = find_group()
    r = call("GET", f"/v1/betaGroups/{gid}/builds?" + q({"limit": 3, "sort": "-uploadedDate"}))
    print(f"群組「{GROUP}」最近的組建：")
    for b in r.get("data", []):
        a = b["attributes"]
        print(f"  build {a.get('version')} {a.get('processingState')} uploaded {a.get('uploadedDate', '')[:16]}")


def cmd_latest(_):
    """印出 App Store Connect 上最大的建置號（只讀）：一行數字，給 release.sh 用。"""
    r = call("GET", "/v1/builds?" + q({"filter[app]": APP_ID, "sort": "-uploadedDate", "limit": 50}))
    nums = [int(b["attributes"]["version"]) for b in r.get("data", []) if str(b["attributes"].get("version", "")).isdigit()]
    print(max(nums) if nums else 0)


def cmd_upload(a):
    kid, iss = creds()
    with tempfile.TemporaryDirectory() as tmp:
        opts = os.path.join(tmp, "ExportOptions.plist")
        with open(opts, "wb") as f:
            plistlib.dump({"method": "app-store-connect", "destination": "upload", "teamID": TEAM_ID,
                           "signingStyle": "automatic", "testFlightInternalTestingOnly": False,
                           "manageAppVersionAndBuildNumber": False, "uploadSymbols": True}, f)
        cmd = ["xcodebuild", "-exportArchive", "-archivePath", a.archive, "-exportOptionsPlist", opts,
               "-exportPath", os.path.join(tmp, "out"), "-allowProvisioningUpdates",
               "-authenticationKeyPath", P8, "-authenticationKeyID", kid, "-authenticationKeyIssuerID", iss]
        sys.exit(subprocess.run(cmd).returncode)


def cmd_add_group(a):
    gid, internal = find_group(a.group)
    deadline = time.time() + a.wait
    while True:
        b = find_build(a.version, a.build)
        state = b["attributes"].get("processingState") if b else "NOT_FOUND"
        if state == "VALID":
            break
        if state in ("FAILED", "INVALID"):
            sys.exit(f"build {a.build} 處理失敗：{state}")
        if time.time() > deadline:
            sys.exit(f"等待逾時，build {a.build} 狀態 {state}")
        print(f"build {a.build}：{state}，60 秒後再查…")
        time.sleep(60)
    bid = b["id"]
    if b["attributes"].get("usesNonExemptEncryption") is None:
        sys.exit(f"build {a.build} 已處理，等出口合規申報：請帳戶持有人在 App Store Connect → TestFlight 回答後再跑一次")
    call("POST", f"/v1/betaGroups/{gid}/relationships/builds", {"data": [{"type": "builds", "id": bid}]})
    if not internal:
        # 外部群組：要 Beta App Review；已送過就不重送
        try:
            call("POST", "/v1/betaAppReviewSubmissions", {"data": {"type": "betaAppReviewSubmissions",
                 "relationships": {"build": {"data": {"type": "builds", "id": bid}}}}})
            print("已送 Beta App Review")
        except SystemExit as e:
            print(f"送審沒成功（可能已送過或不需要）：{str(e)[:200]}")
    d = call("GET", f"/v1/builds/{bid}/buildBetaDetail")
    attrs = d["data"]["attributes"]
    print(f"build {a.build} 已加入「{a.group}」，internal={attrs.get('internalBuildState')} external={attrs.get('externalBuildState')}")


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)
    sub.add_parser("latest", help="印出最大的建置號（只讀）").set_defaults(fn=cmd_latest)
    sub.add_parser("check", help="確認金鑰，列出群組最近組建（不改任何東西）").set_defaults(fn=cmd_check)
    u = sub.add_parser("upload", help="xcodebuild 匯出並上傳 TestFlight（內部＋外部都能用）")
    u.add_argument("archive")
    u.set_defaults(fn=cmd_upload)
    g = sub.add_parser("add-group", help="等處理完後加入內測群組")
    g.add_argument("--version", required=True)
    g.add_argument("--build", type=int, required=True)
    g.add_argument("--wait", type=int, default=1800, help="最多等幾秒（預設 1800）")
    g.add_argument("--group", default=GROUP, help=f"群組名稱（預設「{GROUP}」；外部「{EXTERNAL_GROUP}」會順便送 Beta 審查）")
    g.set_defaults(fn=cmd_add_group)
    a = p.parse_args()
    global APP_ID
    if BUNDLE_ID not in {"app.bluemagpie.chat", "tw.dylan.wristai"}:
        p.error("Unrecognized App Store bundle ID")
    matches = call("GET", "/v1/apps?" + q({"filter[bundleId]": BUNDLE_ID})).get("data", [])
    if len(matches) != 1:
        p.error(f"Could not find the App Store Connect app record for {BUNDLE_ID}")
    APP_ID = matches[0]["id"]
    a.fn(a)


if __name__ == "__main__":
    main()
