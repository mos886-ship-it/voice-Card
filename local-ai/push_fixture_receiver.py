"""One signed, encrypted submission for the Fold5/iPad push rehearsal."""

import base64
import hashlib
import http.client
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import tempfile
import time
from urllib.parse import urlencode

from push import _curl_quote, jwt_es256, jwt_rs256

PURPOSE = "dylan-s1-two-device-push"
NAMESPACE = "dylan-push-fixture"
NOTICE = "大D S1 推播測試"
APPLE = "api.sandbox.push.apple.com"
GOOGLE_OAUTH = "oauth2.googleapis.com"
GOOGLE_FCM = "fcm.googleapis.com"
MAX_BODY = 32768


def read_object(raw):
    def distinct(pairs):
        obj = dict(pairs)
        if len(obj) != len(pairs):
            raise ValueError("duplicate JSON key")
        return obj

    try:
        obj = json.loads(raw, object_pairs_hook=distinct)
    except RecursionError:
        raise ValueError("JSON nesting too deep") from None
    if not isinstance(obj, dict):
        raise ValueError("JSON object required")
    return obj


def match(value, pattern):
    return isinstance(value, str) and re.fullmatch(pattern, value) is not None


def pem(value):
    return (match(value, r"-----BEGIN (?:EC |RSA )?PRIVATE KEY-----\n[A-Za-z0-9+/=\n]+"
                         r"-----END (?:EC |RSA )?PRIVATE KEY-----\n?")
            and len(value) <= 6000)


def validate_payload(raw):
    data = read_object(raw)
    if (set(data) != {"purpose", "version", "Fold5", "iPad"} or data["purpose"] != PURPOSE
            or type(data["version"]) is not int or data["version"] != 1):
        raise ValueError("invalid fixture schema")
    fold, ipad = data["Fold5"], data["iPad"]
    if (not isinstance(fold, dict) or set(fold) != {"token", "project_id", "client_email", "private_key"}
            or not match(fold["token"], r"[A-Za-z0-9:_-]{20,4096}")
            or not match(fold["project_id"], r"[a-z][a-z0-9-]{4,62}")
            or not match(fold["client_email"], r"[a-zA-Z0-9_.-]+@[a-zA-Z0-9-]+\.iam\.gserviceaccount\.com")
            or len(fold["client_email"]) > 254 or not pem(fold["private_key"])):
        raise ValueError("invalid Fold5 fixture")
    if (not isinstance(ipad, dict)
            or set(ipad) != {"token", "environment", "topic", "key_id", "team_id", "private_key"}
            or not match(ipad["token"], r"(?:[A-Fa-f0-9]{2}){16,128}")
            or ipad["environment"] != "sandbox" or ipad["topic"] != "tw.dylan.wristai"
            or not match(ipad["key_id"], r"[A-Z0-9]{10}") or not match(ipad["team_id"], r"[A-Z0-9]{10}")
            or not pem(ipad["private_key"])):
        raise ValueError("invalid iPad fixture")
    return fold, ipad


def run(directory, argv, *, data=None):
    return subprocess.run(argv, cwd=directory, input=data, capture_output=True,
                          timeout=12, check=False)


def signed_bytes(nonce, ciphertext):
    return f"{nonce}\n{hashlib.sha256(ciphertext).hexdigest()}\n{PURPOSE}\n".encode("ascii")


def verified(directory, nonce, ciphertext, signature):
    with tempfile.NamedTemporaryFile(dir=directory) as sig:
        sig.write(signature)
        sig.flush()
        result = run(directory, ["/usr/bin/ssh-keygen", "-Y", "verify", "-f",
                     str(directory / "allowed_signers"), "-I", "mac-fixture", "-n", NAMESPACE,
                     "-s", sig.name], data=signed_bytes(nonce, ciphertext))
    return result.returncode == 0


def decrypt(directory, ciphertext):
    options = ["/usr/bin/openssl", "cms", "-inform", "DER"]
    info = run(directory, options + ["-cmsout", "-print"], data=ciphertext)
    if (info.returncode or not re.search(rb"contentType:\s+id-smime-ct-authEnvelopedData\b", info.stdout)
            or not re.search(rb"algorithm:\s+aes-256-gcm\b", info.stdout)):
        raise ValueError("AES-256-GCM authenticated CMS required")
    clear = run(directory, options + ["-decrypt", "-binary", "-recip", "cert.pem", "-inkey", "key.pem"],
                data=ciphertext)
    if clear.returncode:
        raise ValueError("invalid CMS")
    return clear.stdout


def post_https(host, path, payload, headers, *, read_body=False):
    conn = http.client.HTTPSConnection(host, timeout=8)
    try:
        conn.request("POST", path, payload, headers)
        result = conn.getresponse()
        return result.status, result.read(16385) if read_body else b""
    finally:
        conn.close()


def fcm_send(target, assertion):
    oauth, fcm = None, None
    try:
        oauth, raw = post_https(GOOGLE_OAUTH, "/token", urlencode({
            "grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": assertion,
        }).encode("ascii"), {"Content-Type": "application/x-www-form-urlencoded"}, read_body=True)
        if oauth != 200 or len(raw) > 16384:
            return {"oauth_http": oauth, "http": None}
        access = read_object(raw).get("access_token")
        if not match(access, r"[A-Za-z0-9._~+/=-]{1,8192}"):
            return {"oauth_http": oauth, "http": None}
        msg = {"message": {"token": target["token"], "notification": {"body": NOTICE},
                           "android": {"priority": "HIGH", "ttl": "60s"}}}
        fcm, _ = post_https(
            GOOGLE_FCM, f"/v1/projects/{target['project_id']}/messages:send", json.dumps(msg).encode(),
            {"Authorization": "Bearer " + access, "Content-Type": "application/json"},
        )
    except (OSError, ValueError, http.client.HTTPException):
        pass
    return {"oauth_http": oauth, "http": fcm}


def apns_send(directory, target, jwt):
    headers = ("authorization: bearer " + jwt, "apns-topic: " + target["topic"],
               "apns-push-type: alert", "apns-priority: 10", "apns-expiration: 0",
               "content-type: application/json")
    with tempfile.NamedTemporaryFile(dir=directory) as conf:
        conf.write(("url = " + _curl_quote(f"https://{APPLE}/3/device/{target['token']}") + "\n"
                    + "".join("header = " + _curl_quote(header) + "\n" for header in headers)).encode())
        conf.flush()
        try:
            response = run(directory, ["/usr/bin/curl", "--disable", "--http2", "--noproxy", "*",
                           "--proto", "=https", "--connect-timeout", "4", "--max-time", "10",
                           "--silent", "--output", "/dev/null", "--write-out", "%{http_code}",
                           "--config", conf.name, "--data-binary", "@-"],
                           data=json.dumps({"aps": {"alert": {"body": NOTICE}}}).encode())
        except (OSError, subprocess.SubprocessError):
            return {"http": None}
    code = response.stdout.decode("ascii", errors="replace")
    return {"http": int(code) if not response.returncode and match(code, "[1-5][0-9]{2}") else None}


def send_pair(directory, raw):
    fold, ipad = validate_payload(raw)
    # Sign both credentials before any provider requests. Private files are removed before network I/O.
    with tempfile.TemporaryDirectory(prefix="signing-", dir=directory) as work:
        apple_key, google_key = Path(work) / "apple.pem", Path(work) / "google.pem"
        apple_key.write_text(ipad["private_key"], encoding="ascii")
        google_key.write_text(fold["private_key"], encoding="ascii")
        now = int(time.time())
        jwt = jwt_es256(apple_key, ipad["key_id"], {"iss": ipad["team_id"], "iat": now})
        assertion = jwt_rs256(google_key, {"iss": fold["client_email"],
                               "scope": "https://www.googleapis.com/auth/firebase.messaging",
                               "aud": f"https://{GOOGLE_OAUTH}/token", "iat": now, "exp": now + 300})
    return {"Fold5": fcm_send(fold, assertion), "iPad": apns_send(directory, ipad, jwt)}


def decoded(value, limit):
    if not isinstance(value, str):
        raise ValueError("invalid envelope field")
    raw = base64.b64decode(value, validate=True)
    if not 0 < len(raw) <= limit:
        raise ValueError("invalid envelope length")
    return raw


def serve(directory, seconds):
    nonce = secrets.token_hex(32)
    expires_at = int(time.time()) + seconds
    deadline = time.monotonic() + seconds
    finished = False

    class Handler(BaseHTTPRequestHandler):
        timeout = 5

        def log_message(self, *_):
            pass

        def reply(self, code, value, media="application/json"):
            raw = value if isinstance(value, bytes) else json.dumps(value).encode()
            self.send_response(code)
            self.send_header("Content-Type", media)
            self.send_header("Content-Length", str(len(raw)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            try:
                self.wfile.write(raw)
            except OSError:
                pass

        def do_GET(self):
            if self.path == "/fixture/cert.pem":
                return self.reply(200, (directory / "cert.pem").read_bytes(), "application/x-pem-file")
            if self.path == "/fixture/nonce":
                return self.reply(200, {"nonce": nonce, "purpose": PURPOSE, "expires_at": expires_at})
            return self.reply(404, {"ok": False})

        def do_POST(self):
            nonlocal finished
            if self.path != "/fixture/submit":
                return self.reply(404, {"ok": False})
            if finished or time.monotonic() >= deadline:
                return self.reply(410, {"ok": False})
            sizes = self.headers.get_all("Content-Length", [])
            if (len(sizes) != 1 or not match(sizes[0], r"[0-9]{1,5}")
                    or not 0 < int(sizes[0]) <= MAX_BODY or self.headers.get("Transfer-Encoding")):
                return self.reply(413, {"ok": False})
            if self.headers.get_content_type() != "application/json":
                return self.reply(415, {"ok": False})
            try:
                body = read_object(self.rfile.read(int(sizes[0])))
                if set(body) != {"nonce", "ciphertext", "signature"}:
                    raise ValueError("invalid envelope")
                if not match(body["nonce"], r"[a-f0-9]{64}") or not secrets.compare_digest(body["nonce"], nonce):
                    return self.reply(403, {"ok": False})
                der = decoded(body["ciphertext"], 22528)
                sig = decoded(body["signature"], 2048)
            except (ValueError, TypeError, OSError):
                return self.reply(400, {"ok": False})
            try:
                if not verified(directory, nonce, der, sig):
                    return self.reply(403, {"ok": False})
            except (OSError, subprocess.SubprocessError):
                return self.reply(503, {"ok": False})

            if time.monotonic() >= deadline:
                return self.reply(410, {"ok": False})
            finished = True
            try:
                results = send_pair(directory, decrypt(directory, der))
            except (OSError, RuntimeError, ValueError, subprocess.SubprocessError):
                print("signed submission rejected before delivery", flush=True)
                return self.reply(422, {"ok": False})
            print(json.dumps(results, sort_keys=True), flush=True)
            return self.reply(200, results)

    with HTTPServer(("127.0.0.1", 48769), Handler) as server:
        server.timeout = 1
        while not finished and time.monotonic() < deadline:
            server.handle_request()


if __name__ == "__main__":
    os.umask(0o077)
    serve(Path(sys.argv[1]).resolve(), int(sys.argv[2]))
