"""Offline push rehearsal for the two approved device slots."""

import json
from pathlib import Path
import socket
import subprocess
import tempfile
import unittest
from unittest import mock

from push import Push


class TwoDevicePushFixture(unittest.TestCase):
    def test_two_fixed_slots_sign_and_dispatch_without_network(self):
        sent = []
        provider_calls = []
        messages = {"Fold5": {"t": "chat", "me": "fold-fixture", "gid": "fixture", "seq": 1},
                    "iPad": {"t": "chat", "me": "ipad-fixture", "gid": "fixture", "seq": 1}}
        android_token = "fixture-not-a-fcm-device"
        apple_token = "a" * 64
        real_run = subprocess.run

        def fake_provider(req, *, timeout):
            provider_calls.append(req.full_url)
            if req.full_url == "https://oauth2.googleapis.com/token":
                self.assertIn(b"assertion=", req.data)
                return mock.mock_open(read_data='{"access_token":"synthetic-oauth","expires_in":3600}')()
            self.assertEqual(req.full_url, "https://fcm.googleapis.com/v1/projects/fixture/messages:send")
            message = json.loads(req.data)["message"]
            self.assertEqual(message["token"], android_token)
            self.assertEqual(message["data"]["gid"], "fixture")
            sent.append("Fold5")
            return mock.mock_open()()

        def fake_curl(cmd, **kwargs):
            if cmd[0] == "openssl":
                return real_run(cmd, **kwargs)
            self.assertEqual(cmd[0], "curl")
            config = Path(cmd[cmd.index("-K") + 1])
            self.assertEqual(config.parent, root)
            self.assertEqual(config.stat().st_mode & 0o777, 0o600)
            request = config.read_text(encoding="utf-8")
            self.assertIn("https://api.sandbox.push.apple.com/3/device/" + apple_token, request)
            self.assertIn("apns-topic: fixture.chat", request)
            self.assertIn("apns-push-type: alert", request)
            self.assertEqual(json.loads(kwargs["input"])["aps"]["alert"]["loc-key"], "DYLAN_CHAT_NOTIFICATION")
            sent.append("iPad")
            return subprocess.CompletedProcess(cmd, 0, b"\n200", b"")

        logs = []
        with tempfile.TemporaryDirectory(prefix="dylan-two-device-push-") as scratch:
            root = Path(scratch)
            self.assertEqual(root.stat().st_mode & 0o777, 0o700)
            ec = root / "fixture-apns.p8"
            real_run(["openssl", "genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256",
                      "-out", str(ec)], capture_output=True, check=True)
            rsa = real_run(["openssl", "genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:2048"],
                           capture_output=True, check=True, text=True).stdout
            for filename, value in (
                ("apns.json", {"key_file": ec.name, "key_id": "fixture-key", "team_id": "fixture-team",
                               "chat_topic": "fixture.chat"}),
                ("fcm.json", {"private_key": rsa, "client_email": "fixture@example.invalid",
                              "project_id": "fixture", "token_uri": "https://oauth2.googleapis.com/token"}),
            ):
                path = root / filename
                path.touch(mode=0o600)
                path.write_text(json.dumps(value), encoding="utf-8")
            transport = Push(str(root), log=logs.append)
            with (mock.patch.object(tempfile, "tempdir", str(root)),
                  mock.patch.object(socket.socket, "connect", side_effect=AssertionError("Unexpected network access")),
                  mock.patch("push.subprocess.run", fake_curl),
                  mock.patch("push.urllib.request.urlopen", fake_provider)):
                self.assertEqual(transport.send({"p": "fcm", "t": android_token}, messages["Fold5"]), "ok")
                self.assertEqual(transport.send({"p": "apns-chat", "t": apple_token, "env": "sandbox"},
                                                messages["iPad"]), "ok")
            self.assertEqual(sent, ["Fold5", "iPad"])
            self.assertEqual(len(provider_calls), 2)
            self.assertEqual(logs, [])
            self.assertEqual(list(root.glob("apns-*.cfg")), [])
            self.assertEqual(len(list(root.glob("fcm-*.pem"))), 1)
        self.assertFalse(root.exists())


if __name__ == "__main__":
    unittest.main()
