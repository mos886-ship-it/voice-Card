"""在隔離的本機假主機測試管理 API。"""
import json
import os
from pathlib import Path
import secrets
import socket
import subprocess
import sys
import tempfile
import time
import unittest
import urllib.error
import urllib.request

HERE = Path(__file__).resolve().parent
LOOPBACK_LAUNCHER = """
import runpy, socketserver, sys
bind = socketserver.TCPServer.server_bind
serve = socketserver.TCPServer.serve_forever
def bind_local(server):
    server.server_address = ("127.0.0.1", server.server_address[1])
    bind(server)
def serve_without_models(server):
    sys.modules["server"].load_llm = lambda _key: ("fake", None)
    serve(server)
socketserver.TCPServer.server_bind = bind_local
socketserver.TCPServer.serve_forever = serve_without_models
sys.argv = sys.argv[1:]
runpy.run_path(sys.argv[0], run_name="__main__")
"""


class AdminHTTPTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            cls.port = sock.getsockname()[1]
        cls.token = secrets.token_hex(24)
        cls.password = secrets.token_hex(12)
        work = tempfile.TemporaryDirectory(prefix="dylan-admin-test-")
        cls.addClassCleanup(work.cleanup)
        config = Path(work.name) / "config.json"
        config.write_text(json.dumps({"token": cls.token, "port": cls.port}))
        config.chmod(0o600)
        host = subprocess.Popen(
            [sys.executable, "-c", LOOPBACK_LAUNCHER, str(HERE / "fake_host.py"), "--port", str(cls.port),
             "--dir", work.name, "--password", cls.password, "--seconds", "0.1"],
            env={**os.environ, "DYLAN_STUN_PORT": "0"},
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )

        def stop():
            if host.poll() is None:
                host.terminate()
            host.wait(timeout=5)

        cls.addClassCleanup(stop)
        for _ in range(80):
            if host.poll() is not None:
                raise RuntimeError("Fake host exited")
            try:
                if cls.request("health", cls.token)[0] == 200:
                    break
            except urllib.error.URLError:
                pass
            time.sleep(0.1)
        else:
            raise RuntimeError("Fake host did not start")

        cls.admin_device = cls.pair("測試管理者")
        cls.normal = cls.pair("測試一般裝置")

    @classmethod
    def request(cls, endpoint, token=None, body=None, method="GET"):
        data = None if body is None else body if isinstance(body, bytes) else json.dumps(body).encode()
        headers = {"Content-Type": "application/octet-stream" if isinstance(body, bytes) else "application/json"}
        if token is not None:
            headers["Authorization"] = "Bearer " + token
        request = urllib.request.Request(f"http://127.0.0.1:{cls.port}/v1/{endpoint}",
                                         headers=headers, data=data, method=method)
        try:
            with urllib.request.urlopen(request, timeout=2) as response:
                return response.status, json.load(response)
        except urllib.error.HTTPError as error:
            with error:
                return error.code, json.load(error)

    @classmethod
    def pair(cls, name):
        status, device = cls.request("pair", body={"name": name, "password": cls.password}, method="POST")
        if status != 200:
            raise RuntimeError("Fake device did not pair")
        return device

    def test_stats_are_admin_only_and_contain_only_aggregates(self):
        _, health = self.request("health", self.token)
        self.assertTrue(health["talk_stats"])
        self.assertEqual(self.request("talk/stats")[0], 401)
        self.assertEqual(self.request("talk/stats", self.normal["token"])[0], 403)
        status, stats = self.request("talk/stats", self.admin_device["token"])
        self.assertEqual(status, 200)
        self.assertEqual(set(stats), {
            "online", "friendships", "groups", "group_messages", "group_file_bytes", "stun_running",
        })
        self.assertTrue(stats["stun_running"])

    def test_live_activity_access_and_end_call(self):
        _, health = self.request("health", self.token)
        self.assertTrue(health["talk_activity"])
        self.assertEqual(self.request("talk/activity")[0], 401)
        self.assertEqual(self.request("talk/activity", self.normal["token"])[0], 403)
        code, call = self.request("talk", self.token, {"name": "活動測試"}, "POST")
        self.assertEqual(code, 200)
        body = {"room": call["room"]}
        response, activity = self.request("talk/activity", self.admin_device["token"])
        self.assertEqual(response, 200)
        active = next(room for room in activity["calls"] if room["id"] == call["room"])
        self.assertEqual(set(active), {"id", "group_name", "participants"})
        self.assertEqual(active["participants"], ["活動測試"])
        self.assertEqual(self.request("talk/activity/end", self.normal["token"], body, "POST")[0], 403)
        self.assertEqual(self.request("talk/activity/end", self.token, body, "POST"), (200, {"ended": True}))
        _, activity = self.request("talk/activity", self.token)
        self.assertNotIn(call["room"], [room["id"] for room in activity["calls"]])
        self.assertEqual(self.request("talk/activity/end", self.token, body, "POST")[0], 404)

    def test_desktop_management_operations(self):
        code, models = self.request("models", self.token)
        self.assertEqual(code, 200)
        choice = next(option["id"] for option in models["llm_options"] if option["id"] != models["llm_id"])
        self.assertEqual(self.request("config", self.normal["token"], {"llm": choice}, "POST")[0], 403)
        self.assertEqual(self.request("config", self.token, {"llm": choice}, "POST")[0], 202)
        for _ in range(30):
            _, health = self.request("health", self.token)
            if health["state"] == "ready" and health["llm_id"] == choice:
                break
            time.sleep(0.1)
        else:
            self.fail("Fake model did not switch")

        device = self.pair("暫時裝置")
        for promoted in (True, False):
            code, _ = self.request("devices/admin", self.token, {"id": device["id"], "admin": promoted}, "POST")
            self.assertEqual(code, 200)
            _, data = self.request("devices", self.token)
            current = next(item for item in data["devices"] if item["id"] == device["id"])
            self.assertIs(current["admin"], promoted)
        self.assertEqual(self.request("devices/revoke", self.token, {"id": device["id"]}, "POST")[0], 200)
        self.assertEqual(self.request("health", device["token"])[0], 401)

        code, job = self.request("jobs", self.token, b"synthetic audio", "POST")
        self.assertEqual(code, 202)
        endpoint = "jobs/" + job["id"]
        self.assertEqual(self.request(endpoint, self.token, method="DELETE")[0], 200)
        for _ in range(30):
            if self.request(endpoint, self.token)[0] == 404:
                break
            time.sleep(0.1)
        else:
            self.fail("Canceled test job still exists")


if __name__ == "__main__":
    unittest.main()
