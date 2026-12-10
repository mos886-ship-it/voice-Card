"""Exercise the real non-AI entry point with a temporary fixture."""
import json
import os
from pathlib import Path
import socket
import struct
import subprocess
import sys
import tempfile
import time
import unittest
import urllib.error
import urllib.request

from s1_admin import PATH as SUMMARY_PATH
from talk import RELAY_MAGIC, RELAY_MIN


class NonAIHTTPTest(unittest.TestCase):
    def test_pairing_chat_and_backend_boundaries(self):
        tokens = "synthetic-host-access"
        with tempfile.TemporaryDirectory() as work, socket.socket() as reservation:
            reservation.bind(("127.0.0.1", 0))
            port = reservation.getsockname()[1]
            reservation.close()
            base = f"http://127.0.0.1:{port}"
            Path(work, "config.json").write_text(json.dumps({
                "token": tokens, "port": port, "public_url": "https://mac-fixture.invalid",
            }), encoding="utf-8")
            env = dict(os.environ, DYLAN_SERVICE_MODE="non-ai", DYLAN_DATA_DIR=work,
                       DYLAN_BIND_HOST="127.0.0.1", DYLAN_ENABLE_STUN="0",
                       DYLAN_TRUSTED_PROXY_IP="127.0.0.1",
                       DYLAN_TALK_PG=os.environ.get("DYLAN_NON_AI_HTTP_TEST_PG", ""))
            with socket.socket() as admin_reservation:
                admin_reservation.bind(("127.0.0.1", 0))
                admin_port = admin_reservation.getsockname()[1]
            env["DYLAN_S1_ADMIN_PORT"] = str(admin_port)
            local_ui = os.environ.get("DYLAN_TEST_ADMIN_LOCAL_UI", "1")
            env["DYLAN_S1_ADMIN_LOCAL_UI"] = local_ui
            env["DYLAN_S1_MAC_AI_PUBLISH"] = "1"
            env.pop("DYLAN_S1_ADMIN_AI_LINK_PORT", None)
            env.pop("DYLAN_S1_MAC_AI_PORT", None)
            env.pop("DYLAN_S1_MAC_AI_TOKEN_FILE", None)
            admin_base = f"http://127.0.0.1:{admin_port}"
            test_stun = os.environ.get("DYLAN_NON_AI_HTTP_TEST_STUN") == "1"
            with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as udp_reservation:
                udp_reservation.bind(("127.0.0.1", 0))
                stun_port = udp_reservation.getsockname()[1]
            env.update(DYLAN_ENABLE_STUN=str(int(test_stun)), DYLAN_STUN_PORT=str(stun_port),
                       DYLAN_PUBLIC_STUN_PORT="0" if test_stun else "3478")
            if not env["DYLAN_TALK_PG"]:
                env.pop("DYLAN_TALK_PG_RELATIONAL", None)

            def request(path, *, token=None, contact=None, method="GET", value=None,
                        expected=200, extra_headers=None, origin=base):
                headers = dict(extra_headers or {})
                if token is not None:
                    headers["Authorization"] = "Bearer " + token
                if contact is not None:
                    headers["X-Contact-Token"] = contact
                if isinstance(value, bytes):
                    body = value
                    headers["Content-Type"] = "application/octet-stream"
                else:
                    body = json.dumps(value).encode() if value is not None else None
                    headers["Content-Type"] = "application/json"
                req = urllib.request.Request(origin + path, headers=headers, data=body, method=method)
                try:
                    response = urllib.request.urlopen(req, timeout=2)
                except urllib.error.HTTPError as exc:
                    response = exc
                with response:
                    self.assertEqual(response.status, expected, path)
                    data = response.read()
                    if response.headers.get_content_type() == "application/json":
                        return json.loads(data)
                    return data

            server = Path(__file__).with_name("server.py")
            with subprocess.Popen([sys.executable, str(server)], env=env, stdout=subprocess.DEVNULL,
                                  stderr=subprocess.PIPE, text=True) as process:
                try:
                    for _ in range(50):
                        if process.poll() is not None:
                            self.fail(process.stderr.read())
                        try:
                            health = request("/v1/health", token=tokens)
                            break
                        except urllib.error.URLError:
                            time.sleep(.05)
                    else:
                        self.fail("non-AI host did not start")

                    self.assertFalse(health["ai_enabled"])
                    self.assertFalse(health["jobs"])
                    self.assertEqual(request("/v1/talk/stats", token=tokens)["stun_running"], test_stun)
                    if test_stun:
                        request_packet = struct.pack("!HHI12s", 1, 0, 0x2112A442, b"fixture-test")
                        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as peer:
                            peer.settimeout(2)
                            peer.sendto(request_packet, ("127.0.0.1", stun_port))
                            response_packet, _ = peer.recvfrom(2048)
                        self.assertEqual(response_packet[:2], b"\x01\x01")
                        self.assertEqual(response_packet[8:20], request_packet[8:20])
                    self.assertFalse(Path(work, "jobs").exists())
                    code = request("/v1/devices/setup-code", token=tokens, method="POST")["code"]
                    device = request("/v1/pair", method="POST", value={"code": code, "name": "Fixture A"})
                    identity = request("/internal/v1/identity", token=device["token"])
                    self.assertEqual(identity["device"], device["id"])
                    request("/internal/v1/identity", expected=401)
                    request("/pair", expected=403)

                    first = request("/v1/talk/register", token=device["token"], method="POST",
                                    value={"name": "Fixture A", "lang": "en"})["contact"]
                    room = request("/v1/talk", token=device["token"], method="POST",
                                   value={"name": "Fixture A", "lang": "en", "contact": first["token"]})
                    self.assertEqual(room["stun_port"], stun_port if test_stun else 3478)
                    invite = request("/v1/talk/invite", contact=first["token"], method="POST")
                    self.assertEqual(invite["url"], "https://mac-fixture.invalid")
                    self.assertIn(b"https://mac-fixture.invalid", request("/join"))
                    second_device = request("/v1/pair", method="POST",
                                            value={"code": invite["code"], "name": "Fixture B"})
                    page = request("/", origin=admin_base)
                    self.assertIn(b'<form id="login"', page)
                    self.assertIn(b'id="fixture">null', page)
                    self.assertNotIn(tokens.encode(), page)
                    local_path = "/internal/v1/admin/local-summary"
                    request(local_path, expected=404)
                    if local_ui == "1":
                        local_summary = request(local_path, origin=admin_base)
                        self.assertEqual(local_summary["services"]["non_ai"], {"status": "ok"})
                        request(local_path, expected=403, origin=admin_base,
                                extra_headers={"Host": "example.invalid"})
                        request(local_path, expected=403, origin=admin_base,
                                extra_headers={"Sec-Fetch-Site": "cross-site"})
                    else:
                        request(local_path, expected=404, origin=admin_base)
                    request(SUMMARY_PATH, expected=401, origin=admin_base)
                    request(SUMMARY_PATH, token="invalid", expected=401, origin=admin_base)
                    request(SUMMARY_PATH, token=second_device["token"], expected=403, origin=admin_base)
                    request(SUMMARY_PATH, token=tokens, expected=404)
                    request("/v1/health", token=tokens, expected=404, origin=admin_base)
                    request(SUMMARY_PATH, token=tokens, method="POST", expected=404, origin=admin_base)
                    config = Path(work, "config.json").read_bytes()
                    summary = request(SUMMARY_PATH, token=device["token"], origin=admin_base)
                    self.assertEqual(Path(work, "config.json").read_bytes(), config)
                    self.assertEqual(summary["schema_version"], 1)
                    self.assertEqual(summary["services"]["non_ai"], {"status": "ok"})
                    self.assertEqual(set(summary["services"]), {"ingress", "non_ai", "redis", "kafka", "mac_ai_link",
                                      "mac_ai", "postgresql", "turn", "push", "backup"})
                    self.assertEqual(summary["services"]["mac_ai_link"]["reason"], "not_configured")
                    self.assertEqual(summary["services"]["mac_ai"]["reason"], "waiting_for_sample")
                    sample_path = "/internal/v1/admin/mac-ai-sample"
                    sample = {"state": "ready", "queue": 1, "busy": True, "error": "fixture-secret"}
                    request(sample_path, method="POST", value=sample, expected=401, origin=admin_base)
                    request(sample_path, token=second_device["token"], method="POST", value=sample,
                            expected=403, origin=admin_base)
                    request(sample_path, token=tokens, method="POST", value={"state": "unsupported"},
                            expected=400, origin=admin_base)
                    request(sample_path, token=tokens, method="POST", value=sample, origin=admin_base)
                    updated = request(SUMMARY_PATH, token=tokens, origin=admin_base)
                    self.assertEqual(updated["services"]["mac_ai"], {
                        "status": "ok", "model_state": "ready", "busy": True, "queue": 1,
                    })
                    self.assertEqual(summary["services"]["backup"]["reason"], "missing_data")
                    self.assertEqual(summary["services"]["postgresql"]["status"],
                                     "ok" if env["DYLAN_TALK_PG"] else "unknown")
                    for private in (tokens, device["id"], device["token"], "Fixture A"):
                        self.assertNotIn(private, json.dumps(summary))
                    second = request("/v1/talk/register", token=second_device["token"], method="POST",
                                     value={"name": "Fixture B", "lang": "en"})["contact"]
                    group = request("/v1/talk/groups", contact=first["token"], method="POST",
                                    value={"name": "Fixture Group", "members": [second["id"]]})
                    group_path = "/v1/talk/groups/" + group["id"]
                    request(group_path + "/accept", contact=second["token"], method="POST")
                    request(group_path + "/msg", contact=first["token"], method="POST",
                            value={"kind": "text", "text": "Synthetic message"})
                    response = request(group_path + "?after=0", contact=second["token"])
                    self.assertTrue(any(m.get("text") == "Synthetic message" for m in response["msgs"]))
                    request("/v1/talk/push", contact=first["token"], method="POST",
                            value={"platform": "fcm", "token": "synthetic-token"})

                    jpeg = b"\xff\xd8synthetic-avatar"
                    request("/v1/talk/avatar", contact=first["token"], method="POST", value=jpeg)
                    self.assertEqual(request("/v1/talk/avatar/" + first["id"], contact=second["token"]), jpeg)
                    photo_id = "1" * 32
                    relay = RELAY_MAGIC.ljust(RELAY_MIN, b"x")
                    request(group_path + "/relay", contact=first["token"], method="POST", value=relay,
                            extra_headers={"X-To": second["id"], "X-Photo": photo_id})
                    relay_path = group_path + "/relay?from=" + first["id"] + "&photo=" + photo_id
                    self.assertEqual(request(relay_path, contact=second["token"]), relay)
                    request(group_path + "/relay-ack", contact=second["token"], method="POST",
                            value={"from": first["id"], "photo": photo_id})
                    request(relay_path, contact=second["token"], expected=404)

                    request("/v1/usage/directory", token=tokens)
                    for method, path in (
                        ("GET", "/v1/models"), ("GET", "/v1/asr"), ("GET", "/v1/jobs/a?wait=1"),
                        ("POST", "/v1/asr"), ("POST", "/v1/config"), ("POST", "/v1/process"),
                        ("POST", "/v1/jobs"), ("POST", "/v1/chat/completions"), ("DELETE", "/v1/jobs/a"),
                    ):
                        request(path, token=tokens, method=method, expected=503)
                finally:
                    if process.poll() is None:
                        process.terminate()
                    process.wait(timeout=5)


if __name__ == "__main__":
    unittest.main()
