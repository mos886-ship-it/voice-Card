"""Test Mac AI authorization against an isolated real S1 pairing authority."""
from contextlib import ExitStack
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import socket
import subprocess
import sys
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request

from identity_adapter import IdentityAdapter

HERE = Path(__file__).resolve().parent


def available_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def request(port, path, *, token="", value=None, headers=None, method="GET"):
    headers = {"Authorization": "Bearer " + token, **(headers or {})}
    if value is not None:
        if not isinstance(value, bytes):
            headers["Content-Type"] = "application/json"
            value = json.dumps(value).encode()
    query = urllib.request.Request(f"http://127.0.0.1:{port}" + path, headers=headers, data=value, method=method)
    try:
        response = urllib.request.urlopen(query, timeout=4)
    except urllib.error.HTTPError as exc:
        response = exc
    with response:
        return response.status, json.load(response)


def wait_for(port, token):
    for _ in range(80):
        try:
            if request(port, "/v1/health", token=token)[0] == 200:
                return
        except urllib.error.URLError:
            pass
        time.sleep(.05)
    raise AssertionError("fixture HTTP service did not start")


def launch(stack, script, args, env):
    process = stack.enter_context(subprocess.Popen(
        [sys.executable, str(HERE / script), *args], env=env,
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
    ))

    def stop():
        if process.poll() is None:
            process.terminate()
        process.wait(timeout=5)

    stack.callback(stop)
    return stop


class IdentityHTTPTest(unittest.TestCase):
    def test_loopback_origin_only(self):
        for url in (
            "http://localhost:8080", "http://192.0.2.1:8080", "http://127.0.0.1",
            "http://127.0.0.1:8080/admin", "http://secret@127.0.0.1:8080",
            "http://127.0.0.1:8080/?x=y", "https://127.0.0.1:8080",
        ):
            with self.subTest(url=url), self.assertRaises(ValueError):
                IdentityAdapter(url)
        self.assertEqual(IdentityAdapter("http://[::1]:8080").host, "::1")

    def test_remote_pairing_is_authoritative_and_fails_closed(self):
        with ExitStack() as stack:
            s1_port, mac_port = available_port(), available_port()
            s1 = Path(stack.enter_context(tempfile.TemporaryDirectory()))
            mac = Path(stack.enter_context(tempfile.TemporaryDirectory()))
            s1_key, old_mac_key = "fixture-s1-authority", "fixture-old-mac"
            Path(s1, "config.json").write_text(json.dumps({"token": s1_key, "port": s1_port}))
            mac_config = Path(mac, "config.json")
            mac_config.write_text(json.dumps({"token": old_mac_key, "port": mac_port}))
            mac_before = mac_config.read_bytes()
            env = {**os.environ, "DYLAN_BIND_HOST": "127.0.0.1", "DYLAN_STUN_PORT": "0",
                   "DYLAN_ENABLE_STUN": "0", "DYLAN_TALK_PG": "", "DYLAN_IDENTITY_ORIGIN": ""}
            s1_env = {**env, "DYLAN_SERVICE_MODE": "non-ai", "DYLAN_DATA_DIR": str(s1),
                      "DYLAN_TRUSTED_PROXY_IP": "127.0.0.1"}
            stop_s1 = launch(stack, "server.py", [], s1_env)
            wait_for(s1_port, s1_key)
            mac_env = {**env, "DYLAN_SERVICE_MODE": "full", "DYLAN_DATA_DIR": str(mac),
                       "DYLAN_TRUSTED_PROXY_IP": "",
                       "DYLAN_IDENTITY_ORIGIN": f"http://127.0.0.1:{s1_port}"}
            launch(stack, "fake_host.py", ["--bind", "127.0.0.1", "--no-stun",
                   "--dir", str(mac), "--port", str(mac_port), "--seconds", ".05"], mac_env)
            wait_for(mac_port, s1_key)

            def pair(name):
                status, data = request(s1_port, "/v1/devices/setup-code", token=s1_key, method="POST")
                self.assertEqual(status, 200)
                status, data = request(s1_port, "/v1/pair", value={"code": data["code"], "name": name}, method="POST")
                self.assertEqual(status, 200)
                return data

            admin, user, other = pair("Admin"), pair("New"), pair("Other")
            self.assertTrue(request(mac_port, "/v1/health", token=admin["token"])[1]["admin"])
            code, health = request(mac_port, "/v1/health", token=user["token"])
            self.assertEqual(code, 200)
            self.assertFalse(health["admin"])
            self.assertEqual(request(mac_port, "/v1/health", token=old_mac_key)[0], 401)
            self.assertEqual(request(mac_port, "/v1/config", token=user["token"], method="POST")[0], 403)
            self.assertEqual(request(mac_port, "/v1/devices/setup-code", token=s1_key, method="POST")[0], 503)

            code, inventory = request(mac_port, "/v1/devices", token=user["token"])
            self.assertEqual(code, 200)
            self.assertEqual([device["id"] for device in inventory["devices"]], [user["id"]])
            code, listing = request(mac_port, "/v1/usage/users?start=1&end=2", token=s1_key)
            self.assertEqual(code, 200)
            self.assertIn(user["id"], {item["id"] for user_row in listing["users"] for item in user_row["devices"]})

            code, job = request(mac_port, "/v1/jobs", token=user["token"], method="POST", value=b"fixture notes",
                                headers={"X-Input": "text", "Content-Type": "application/octet-stream"})
            self.assertEqual(code, 202)
            job_path = "/v1/jobs/" + job["id"]
            self.assertEqual(request(mac_port, job_path, token=other["token"])[0], 404)
            self.assertEqual(request(mac_port, job_path + "?wait=2", token=user["token"])[0], 200)
            self.assertEqual(request(mac_port, job_path, token=admin["token"])[0], 200)

            self.assertEqual(request(s1_port, "/v1/devices/admin", token=s1_key, method="POST",
                                     value={"id": user["id"], "admin": True})[0], 200)
            self.assertTrue(request(mac_port, "/v1/health", token=user["token"])[1]["admin"])
            self.assertEqual(request(s1_port, "/v1/devices/revoke", token=s1_key, method="POST",
                                     value={"id": user["id"]})[0], 200)
            self.assertEqual(request(mac_port, job_path, token=user["token"])[0], 401)
            self.assertEqual(request(mac_port, "/v1/health", token=s1_key)[0], 200)
            for attempt in range(11):
                status, _ = request(mac_port, "/v1/health", token="incorrect",
                                    headers={"X-Dylan-Client-IP": f"192.0.2.{attempt + 1}"})
                self.assertEqual(status, 401 if attempt < 10 else 429)
            self.assertEqual(request(mac_port, "/v1/health", token=s1_key)[0], 429)
            self.assertEqual(mac_config.read_bytes(), mac_before)

            stop_s1()
            self.assertEqual(request(mac_port, "/v1/health", token=old_mac_key)[0], 503)

            class BrokenAuthority(BaseHTTPRequestHandler):
                redirects_hit = 0
                response = b'{"device":"main","admin":"false"}'
                redirect = False

                def do_GET(self):
                    if self.path == "/redirect-hit":
                        type(self).redirects_hit += 1
                    elif self.redirect:
                        self.send_response(302)
                        self.send_header("Location", "/redirect-hit")
                        self.end_headers()
                        return
                    body = self.response
                    self.send_response(200)
                    self.send_header("Content-Type", "application/json")
                    self.send_header("Content-Length", str(len(body)))
                    self.end_headers()
                    self.wfile.write(body)

                def log_message(self, *_):
                    pass

            with ThreadingHTTPServer(("127.0.0.1", s1_port), BrokenAuthority) as mock:
                thread = threading.Thread(target=mock.serve_forever, daemon=True)
                thread.start()
                try:
                    self.assertEqual(request(mac_port, "/v1/health", token=old_mac_key)[0], 503)
                    BrokenAuthority.response = b'{"device":"main","admin":true}'
                    self.assertEqual(request(mac_port, "/v1/devices", token=s1_key)[0], 503)
                    BrokenAuthority.redirect = True
                    self.assertEqual(request(mac_port, "/v1/health", token=s1_key)[0], 503)
                    self.assertEqual(BrokenAuthority.redirects_hit, 0)
                finally:
                    mock.shutdown()
                    thread.join(timeout=2)


if __name__ == "__main__":
    unittest.main()
