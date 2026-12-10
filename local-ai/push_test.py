"""push.py 的測試：用本機產生的假金鑰驗證 JWT 簽章，APNs／FCM 的送出用假的 curl／HTTP 檢查格式。不會連到 Apple／Google。

    python push_test.py   （要有 openssl）
"""
import base64
import json
import os
import subprocess
import tempfile
import unittest
from unittest import mock

import push


def unb64(s):
    return base64.urlsafe_b64decode(s + "=" * (-len(s) % 4))


def raw_to_der(raw):
    def integer(b):
        b = b.lstrip(b"\x00") or b"\x00"
        if b[0] & 0x80:
            b = b"\x00" + b
        return b"\x02" + bytes([len(b)]) + b
    body = integer(raw[:32]) + integer(raw[32:])
    return b"\x30" + bytes([len(body)]) + body


def openssl(*args, data=None):
    return subprocess.run(["openssl", *args], input=data, stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=False)


class PushTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.mkdtemp()
        self.ec = os.path.join(self.dir, "AuthKey_TEST.p8")
        openssl("genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256", "-out", self.ec)
        self.ec_pub = os.path.join(self.dir, "ec.pub")
        openssl("pkey", "-in", self.ec, "-pubout", "-out", self.ec_pub)
        self.rsa = os.path.join(self.dir, "rsa.pem")
        openssl("genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:2048", "-out", self.rsa)
        self.rsa_pub = os.path.join(self.dir, "rsa.pub")
        openssl("pkey", "-in", self.rsa, "-pubout", "-out", self.rsa_pub)

    def verify(self, pub, msg, sig):
        p = os.path.join(self.dir, "sig.bin")
        with open(p, "wb") as f:
            f.write(sig)
        return openssl("dgst", "-sha256", "-verify", pub, "-signature", p, data=msg).returncode == 0

    def test_es256_jwt_verifies(self):
        for _ in range(5):   # r、s 偶爾有前導 0／最高位元，多試幾次
            jwt = push.jwt_es256(self.ec, "KID123", {"iss": "TEAM", "iat": 1})
            h, b, s = jwt.split(".")
            self.assertEqual(json.loads(unb64(h)), {"alg": "ES256", "kid": "KID123"})
            self.assertEqual(json.loads(unb64(b))["iss"], "TEAM")
            self.assertEqual(len(unb64(s)), 64)
            self.assertTrue(self.verify(self.ec_pub, (h + "." + b).encode(), raw_to_der(unb64(s))))

    def test_rs256_jwt_verifies(self):
        jwt = push.jwt_rs256(self.rsa, {"iss": "svc@x", "aud": "https://oauth2.googleapis.com/token"})
        h, b, s = jwt.split(".")
        self.assertEqual(json.loads(unb64(h))["alg"], "RS256")
        self.assertTrue(self.verify(self.rsa_pub, (h + "." + b).encode(), unb64(s)))

    def test_no_config_means_no_send(self):
        p = push.Push(self.dir, log=lambda m: None)
        self.assertEqual(p.status(), {"apns": False, "fcm": False})
        self.assertEqual(p.send({"p": "apns", "t": "ab", "env": "prod"}, {"t": "ring"}), "fail")
        self.assertEqual(p.send({"p": "fcm", "t": "x"}, {"t": "ring"}), "fail")

    def test_apns_request_shape_and_gone(self):
        with open(os.path.join(self.dir, "apns.json"), "w") as f:
            json.dump({"key_file": "AuthKey_TEST.p8", "key_id": "KID123", "team_id": "TEAM", "topic": "tw.dylan.wristai.voip"}, f)
        p = push.Push(self.dir, log=lambda m: None)
        self.assertTrue(p.status()["apns"])
        seen = {}
        real_run = subprocess.run

        def fake_run(cmd, **kw):
            if cmd[0] != "curl":
                return real_run(cmd, **kw)
            seen["cmd"] = cmd
            seen["cfg"] = open(cmd[cmd.index("-K") + 1], encoding="utf-8").read()
            seen["body"] = kw["input"]
            return subprocess.CompletedProcess(cmd, 0, seen.get("reply", b"\n200"), b"")

        with mock.patch.object(push.subprocess, "run", fake_run):
            self.assertEqual(p.send({"p": "apns", "t": "AB12cd", "env": "sandbox"}, {"t": "ring", "room": "r1"}), "ok")
            self.assertIn("--http2", seen["cmd"])
            self.assertIn("https://api.sandbox.push.apple.com/3/device/AB12cd", seen["cfg"])
            self.assertIn("apns-push-type: voip", seen["cfg"])
            self.assertIn("apns-topic: tw.dylan.wristai.voip", seen["cfg"])
            self.assertEqual(json.loads(seen["body"])["room"], "r1")
            chat = {"t": "chat", "me": "m", "gid": "g", "seq": 42}
            self.assertEqual(p.send({"p": "apns-chat", "t": "AB12cd", "env": "sandbox"}, chat), "ok")
            self.assertIn("apns-topic: tw.dylan.wristai", seen["cfg"])
            self.assertEqual(p.send({"p": "apns-chat", "t": "AB12cd", "bundle": "app.bluemagpie.chat"}, chat), "ok")
            self.assertIn("apns-topic: app.bluemagpie.chat", seen["cfg"])
            self.assertEqual(p.send({"p": "apns", "t": "AB12cd", "bundle": "app.bluemagpie.chat"}, {"t": "ring"}), "ok")
            self.assertIn("apns-topic: app.bluemagpie.chat.voip", seen["cfg"])
            self.assertEqual(p.send({"p": "apns-chat", "t": "AB12cd", "env": "sandbox"}, chat), "ok")
            self.assertNotIn("tw.dylan.wristai.voip", seen["cfg"])
            self.assertIn("apns-push-type: alert", seen["cfg"])
            self.assertIn("apns-collapse-id:", seen["cfg"])
            self.assertEqual(json.loads(seen["body"])["aps"]["alert"]["loc-key"], "DYLAN_CHAT_NOTIFICATION")
            self.assertEqual(p.send({"p": "apns-chat", "t": "AB12cd"}, {"t": "ring"}), "fail")
            wake = {"t": "photo_wake", "me": "m", "gid": "g", "photo": "f" * 32, "from": "sender"}
            self.assertEqual(p.send({"p": "apns-chat", "t": "AB12cd", "env": "sandbox"}, wake), "ok")
            self.assertIn("apns-push-type: background", seen["cfg"])
            self.assertIn("apns-priority: 5", seen["cfg"])
            self.assertEqual(json.loads(seen["body"])["aps"], {"content-available": 1})
            manual = {"p": "apns-chat", "t": "AB12cd", "env": "sandbox", "photo_auto": False}
            self.assertEqual(p.send(manual, {**wake, "preview": "fixture"}), "ok")
            self.assertIn("apns-push-type: alert", seen["cfg"])
            offer = json.loads(seen["body"])
            self.assertEqual(offer["aps"]["mutable-content"], 1)
            self.assertEqual(offer["aps"]["alert"]["loc-key"], "DYLAN_CHAT_PHOTO_OFFER")
            self.assertEqual(offer["preview"], "fixture")
            self.assertNotIn("content-available", offer["aps"])
            self.assertEqual(p.send({**manual, "photo_auto": True}, {**wake, "offer": "1", "preview": "fixture"}), "ok")
            self.assertIn("apns-push-type: alert", seen["cfg"])
            automatic = json.loads(seen["body"])
            self.assertEqual(automatic["aps"]["content-available"], 1)
            self.assertEqual(automatic["aps"]["mutable-content"], 1)
            self.assertEqual(p.send(manual, {"t": "photo_request", "me": "m", "gid": "g", "photo": "f" * 32}), "ok")
            self.assertIn("apns-push-type: background", seen["cfg"])
            relay = {"t": "photo_relay", "me": "m", "gid": "g", "photo": "f" * 32, "from": "sender"}
            self.assertEqual(p.send({"p": "apns-chat", "t": "AB12cd", "env": "sandbox"}, relay), "ok")
            self.assertIn("apns-push-type: background", seen["cfg"])
            self.assertEqual(json.loads(seen["body"])["aps"], {"content-available": 1})
            seen["reply"] = b'{"reason":"BadDeviceToken"}\n400'
            self.assertEqual(p.send({"p": "apns", "t": "AB12cd", "env": "prod"}, {"t": "ring"}), "gone")
            self.assertIn("https://api.push.apple.com/3/device/", seen["cfg"])
        # 設定檔（含 JWT）用完就刪
        self.assertFalse(os.path.exists(seen["cmd"][seen["cmd"].index("-K") + 1]))

    def test_fcm_request_shape_and_gone(self):
        with open(self.rsa, encoding="utf-8") as f:
            key = f.read()
        with open(os.path.join(self.dir, "fcm.json"), "w") as f:
            json.dump({"type": "service_account", "project_id": "dylan-test", "private_key": key,
                       "client_email": "svc@dylan-test.iam.gserviceaccount.com", "token_uri": "https://oauth2.googleapis.com/token"}, f)
        p = push.Push(self.dir, log=lambda m: None)
        calls = []

        class Resp:
            def __init__(self, body):
                self.body = body

            def read(self):
                return self.body

            def __enter__(self):
                return self

            def __exit__(self, *a):
                return False

        def fake_open(req, timeout=0):
            calls.append(req)
            if "oauth2" in req.full_url:
                return Resp(json.dumps({"access_token": "AT", "expires_in": 3600}).encode())
            if calls and getattr(fake_open, "gone", False):
                raise push.urllib.error.HTTPError(req.full_url, 404, "nf", {}, mock.Mock(read=lambda: b'{"error":{"status":"NOT_FOUND","details":[{"errorCode":"UNREGISTERED"}]}}'))
            return Resp(b"{}")

        with mock.patch.object(push.urllib.request, "urlopen", fake_open), mock.patch.object(push.json, "load", lambda r: json.loads(r.read())):
            self.assertEqual(p.send({"p": "fcm", "t": "tok1"}, {"t": "ring", "room": "r1", "gname": None, "at": 1.5}), "ok")
            send = calls[-1]
            self.assertEqual(send.full_url, "https://fcm.googleapis.com/v1/projects/dylan-test/messages:send")
            self.assertEqual(send.headers["Authorization"], "Bearer AT")
            msg = json.loads(send.data)["message"]
            self.assertEqual(msg["token"], "tok1")
            self.assertEqual(msg["android"]["priority"], "HIGH")
            self.assertEqual(msg["data"], {"t": "ring", "room": "r1", "at": "1.5"})   # 都是字串；None 不送
            # FCM 不收 data 的 "from"（保留字，整則 400）：改名 sender
            self.assertEqual(p.send({"p": "fcm", "t": "tok1"}, {"t": "photo_relay", "photo": "p1", "from": "abc"}), "ok")
            self.assertEqual(json.loads(calls[-1].data)["message"]["data"], {"t": "photo_relay", "photo": "p1", "sender": "abc"})
            fake_open.gone = True
            self.assertEqual(p.send({"p": "fcm", "t": "tok1"}, {"t": "ring"}), "gone")
            self.assertEqual(sum("oauth2" in c.full_url for c in calls), 1)   # 存取權杖重用


if __name__ == "__main__":
    unittest.main()
