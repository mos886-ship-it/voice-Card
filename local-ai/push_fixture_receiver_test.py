"""Mock-provider tests. No credentials, device tokens or real requests."""
import json
from pathlib import Path
import socket
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import push_fixture_receiver as receiver


def openssl(*args, data=None):
    return subprocess.run(["/usr/bin/openssl", *args], input=data, capture_output=True,
                          check=True).stdout


def fixture():
    return {
        "purpose": receiver.PURPOSE, "version": 1,
        "Fold5": {
            "token": "fixture-fcm-synthetic-token", "project_id": "fixture-project",
            "client_email": "fixture@fixture-project.iam.gserviceaccount.com",
            "private_key": openssl("genpkey", "-algorithm", "RSA",
                                   "-pkeyopt", "rsa_keygen_bits:2048").decode("ascii"),
        },
        "iPad": {
            "token": "a" * 64, "environment": "sandbox", "topic": "tw.dylan.wristai",
            "key_id": "TESTKEY001", "team_id": "TESTTEAM01",
            "private_key": openssl("genpkey", "-algorithm", "EC",
                                   "-pkeyopt", "ec_paramgen_curve:P-256").decode("ascii"),
        },
    }


class PushFixtureTest(unittest.TestCase):
    def test_exact_two_ordinary_alerts_and_no_retries(self):
        inputs = fixture()
        calls = []

        def fake_https(host, path, body, headers, *, read_body=False):
            calls.append((host, path))
            self.assertEqual(list(directory.iterdir()), [])
            if host == receiver.GOOGLE_OAUTH:
                self.assertIn(b"assertion=", body)
                self.assertTrue(read_body)
                return 200, b'{"access_token":"synthetic"}'
            self.assertEqual(host, receiver.GOOGLE_FCM)
            self.assertEqual(headers["Authorization"], "Bearer synthetic")
            message = json.loads(body)["message"]
            self.assertEqual(message["notification"], {"body": receiver.NOTICE})
            self.assertEqual(message["token"], inputs["Fold5"]["token"])
            self.assertNotIn("data", message)
            return 503, b"not a real provider response"

        def fake_curl(directory, argv, *, data=None):
            calls.append((receiver.APPLE, "plain alert"))
            self.assertEqual(argv[0], "/usr/bin/curl")
            self.assertIn("--http2", argv)
            self.assertNotIn("--location", argv)
            config = Path(argv[argv.index("--config") + 1])
            self.assertEqual(config.stat().st_mode & 0o777, 0o600)
            self.assertIn("apns-push-type: alert", config.read_text())
            self.assertIn("apns-topic: tw.dylan.wristai", config.read_text())
            self.assertEqual(json.loads(data), {"aps": {"alert": {"body": receiver.NOTICE}}})
            return subprocess.CompletedProcess(argv, 0, b"200", b"")

        with tempfile.TemporaryDirectory() as work:
            directory = Path(work)
            with (patch.object(socket.socket, "connect", side_effect=AssertionError("unexpected network I/O")),
                  patch.object(receiver, "post_https", fake_https), patch.object(receiver, "run", fake_curl)):
                result = receiver.send_pair(directory, json.dumps(inputs).encode())
            self.assertEqual(list(directory.iterdir()), [])
        self.assertEqual(result, {"Fold5": {"oauth_http": 200, "http": 503}, "iPad": {"http": 200}})
        self.assertEqual(calls, [(receiver.GOOGLE_OAUTH, "/token"),
                                 (receiver.GOOGLE_FCM, "/v1/projects/fixture-project/messages:send"),
                                 (receiver.APPLE, "plain alert")])

    def test_invalid_shape_and_environment_cannot_send(self):
        data = fixture()
        changed = dict(data)
        changed["third-device"] = changed["Fold5"]
        bad_topic = {**data, "iPad": {**data["iPad"], "topic": "tw.dylan.wristai.voip"}}
        bad_env = {**data, "iPad": {**data["iPad"], "environment": "prod"}}
        redirects = {**data, "Fold5": {**data["Fold5"], "token_uri": "https://example.invalid"}}
        with tempfile.TemporaryDirectory() as work, patch.object(receiver, "post_https") as network:
            for invalid in (changed, bad_topic, bad_env, redirects):
                with self.assertRaises(ValueError):
                    receiver.send_pair(Path(work), json.dumps(invalid).encode())
            network.assert_not_called()

    def test_signed_cms_requires_nonce_and_aead(self):
        with tempfile.TemporaryDirectory() as work:
            root = Path(work)
            openssl("req", "-x509", "-newkey", "rsa:2048", "-noenc", "-days", "1",
                    "-subj", "/CN=fixture", "-out", str(root / "cert.pem"), "-keyout", str(root / "key.pem"))
            subprocess.run(["/usr/bin/ssh-keygen", "-q", "-t", "ed25519", "-N", "",
                            "-f", str(root / "signer")], check=True)
            (root / "allowed_signers").write_text("mac-fixture " + (root / "signer.pub").read_text())
            data = b"synthetic CMS bytes"
            cmd = ["cms", "-encrypt", "-binary", "-outform", "DER"]
            encrypted = openssl(*cmd, "-aes-256-gcm", str(root / "cert.pem"), data=data)
            nonce = "a" * 64
            signed = subprocess.run(
                ["/usr/bin/ssh-keygen", "-Y", "sign", "-n", receiver.NAMESPACE, "-f", str(root / "signer")],
                input=receiver.signed_bytes(nonce, encrypted), capture_output=True, check=True,
            ).stdout
            self.assertTrue(receiver.verified(root, nonce, encrypted, signed))
            self.assertFalse(receiver.verified(root, "b" * 64, encrypted, signed))
            self.assertFalse(receiver.verified(root, nonce, encrypted + b"x", signed))
            self.assertEqual(receiver.decrypt(root, encrypted), data)
            cbc = openssl(*cmd, "-aes-256-cbc", str(root / "cert.pem"), data=data)
            with self.assertRaises(ValueError):
                receiver.decrypt(root, cbc)


if __name__ == "__main__":
    unittest.main()
