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
import os, runpy, socketserver, sys
bind = socketserver.TCPServer.server_bind
serve = socketserver.TCPServer.serve_forever
def bind_local(server):
    server.server_address = ("127.0.0.1", server.server_address[1])
    bind(server)
class TestModel:
    def tokenize(self, raw, **kwargs):
        return raw.split()

    def create_chat_completion(self, messages, stream=False, **kwargs):
        if stream:
            return iter([{"choices": [{"delta": {"content": "synthetic reply"}}]},
                         {"choices": [{"delta": {}, "finish_reason": "stop"}]}])
        return {"choices": [{"message": {"content": "synthetic reply"}, "finish_reason": "stop"}],
                "usage": {"prompt_tokens": 11, "completion_tokens": 4}}

def serve_without_models(server):
    module = sys.modules["server"]
    module.load_llm = lambda _key: ("gguf", TestModel())
    module.CUR["llm_obj"] = module.load_llm(None)
    if os.environ.get("DYLAN_TEST_METER_JOBS") == "1":
        module.process = lambda *args: module.chat("system", "chunk one") + module.chat("system", "chunk two")
    serve(server)
socketserver.TCPServer.server_bind = bind_local
socketserver.TCPServer.serve_forever = serve_without_models
sys.argv = sys.argv[1:]
runpy.run_path(sys.argv[0], run_name="__main__")
"""


class AdminHTTPTest(unittest.TestCase):
    meter_jobs = False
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
            env={**os.environ, "DYLAN_STUN_PORT": "0", "DYLAN_TEST_METER_JOBS": str(int(cls.meter_jobs))},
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

    def test_invite_link_pairs_new_device_and_befriends_inviter(self):
        def call(path, body, contact=None, token=None):
            h = {"Content-Type": "application/json"}
            if contact:
                h["X-Contact-Token"] = contact
            if token:
                h["Authorization"] = "Bearer " + token
            r = urllib.request.Request(f"http://127.0.0.1:{self.port}{path}", data=json.dumps(body).encode(),
                                       headers=h, method="POST")
            try:
                with urllib.request.urlopen(r, timeout=3) as resp:
                    return resp.status, json.load(resp)
            except urllib.error.HTTPError as e:
                with e:
                    return e.code, json.load(e)
        status, me = call("/v1/talk/register", {"name": "Inviter", "lang": "zh-TW"}, token=self.normal["token"])
        self.assertEqual(status, 200)
        self.assertEqual(call("/v1/talk/invite", {})[0], 401)
        status, inv = call("/v1/talk/invite", {}, contact=me["contact"]["token"])
        self.assertEqual(status, 200)
        self.assertRegex(inv["code"], r"^[A-Za-z0-9_-]{12}$")
        self.assertTrue(inv["link"].endswith("/join#c=" + inv["code"]))
        with urllib.request.urlopen(f"http://127.0.0.1:{self.port}/join", timeout=3) as page:   # 公開、不用登入
            html = page.read().decode()
        self.assertIn("加入大D", html)
        self.assertNotIn(inv["code"], html)
        status, dev = call("/v1/pair", {"name": "Friend", "code": inv["code"]})
        self.assertEqual(status, 200)
        self.assertNotEqual(call("/v1/pair", {"name": "Again", "code": inv["code"]})[0], 200)
        status, friend = call("/v1/talk/register", {"name": "Friend", "lang": "en-US"}, token=dev["token"])
        self.assertEqual(status, 200)
        status, out = call("/v1/talk/friend", {"id": me["uid"]}, contact=friend["contact"]["token"])
        self.assertEqual(status, 200)
        self.assertEqual(out["status"], "friends")

    def test_quick_taiwanese_recognition(self):
        # 即時翻譯的台語：配對過的裝置才能用；不排隊、直接回文字（假主機回固定句子）
        self.assertEqual(self.request("asr")[0], 401)
        status, info = self.request("asr", self.normal["token"])
        self.assertEqual(status, 200)
        self.assertEqual(info["langs"], ["nan"])
        self.assertTrue(info["ready"])
        wav = b"RIFF" + bytes(40) + bytes([0, 1]) * 16000      # 約 1 秒
        status, out = self.request("asr", self.normal["token"], body=wav, method="POST")
        self.assertEqual(status, 200)
        self.assertTrue(out["text"])
        self.assertEqual(self.request("asr", self.normal["token"], body=b"tiny", method="POST")[0], 400)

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

class UsageHTTPTest(unittest.TestCase):
    def test_tokens_grouping_attribution_and_admin_access(self):
        class MeterHost(AdminHTTPTest):
            meter_jobs = True

        self.addCleanup(MeterHost.doClassCleanups)
        MeterHost.setUpClass()
        host = MeterHost
        code, caps = host.request("health", host.token)
        self.assertEqual(code, 200)
        self.assertTrue(caps["ai_usage"])
        now = int(time.time())
        query = f"usage?start={now - 60}&end={now + 600}"
        self.assertEqual(host.request(query, host.normal["token"])[0], 403)
        self.assertEqual(host.request("usage/directory")[0], 401)

        a = host.normal
        b = host.pair("second test device")
        first_assignment = {"device": a["id"], "name": "Owner One"}
        self.assertEqual(host.request("usage/assign", a["token"], first_assignment, "POST")[0], 403)
        self.assertEqual(host.request("usage/assign", host.token, first_assignment, "POST")[0], 200)
        _, directory = host.request("usage/directory", host.token)
        person = directory["assignments"][a["id"]]
        self.assertEqual(host.request("usage/assign", host.token, {"device": b["id"], "person": person}, "POST")[0], 200)
        code, room = host.request("talk", a["token"], {"name": "linked talk alias"}, "POST")
        self.assertEqual(code, 200)
        code, _ = host.request("talk/join", body={"room": room["room"], "code": room["code"], "name": "guest"},
                               method="POST")
        self.assertEqual(code, 200)
        code, member = host.request("talk/register", b["token"], {"name": "other device alias"}, "POST")
        self.assertEqual(code, 200)
        code, _ = host.request("talk/join", body={
            "room": room["room"], "code": room["code"], "name": "other device alias",
            "contact": member["contact"]["token"],
        }, method="POST")
        self.assertEqual(code, 200)
        user_query = query.replace("usage?", "usage/users?")
        self.assertEqual(host.request(user_query, host.normal["token"])[0], 403)
        _, users = host.request(user_query, host.token)
        primary = next(item for item in users["users"] if item["id"] == person)
        self.assertEqual(primary["name"], "Owner One")
        self.assertEqual(primary["availability"], "online")
        self.assertEqual(primary["calls"], 1)
        self.assertEqual({device["id"] for device in primary["devices"]}, {a["id"], b["id"]})
        guest = next(item for item in users["users"] if item["name"] == "guest")
        self.assertEqual(guest["availability"], "online")
        self.assertIsNone(guest["usage"])
        self.assertFalse(guest["tracks_usage"])
        unknown = next(item for item in users["users"] if item["id"] == "device:" + host.admin_device["id"])
        self.assertEqual(unknown["availability"], "untracked")


        payload = {"messages": [{"role": "user", "content": "test prompt"}]}
        for credential in (a["token"], b["token"], host.token):
            code, completion = host.request("chat/completions", credential, payload, "POST")
            self.assertEqual(code, 200)
            self.assertEqual(completion["usage"]["total_tokens"], 15)
        code, job = host.request("jobs", b["token"], b"synthetic audio", "POST")
        self.assertEqual(code, 202)
        for _ in range(30):
            _, status = host.request("jobs/" + job["id"], b["token"])
            if status["state"] == "done":
                break
            time.sleep(0.1)
        else:
            self.fail("Metered report did not complete")

        self.assertEqual(host.request(
            "usage/assign", host.token, {"device": a["id"], "name": "Owner Two"}, "POST"
        )[0], 200)
        self.assertEqual(host.request("chat/completions", a["token"], payload, "POST")[0], 200)
        _, data = host.request(query + "&subject=" + person, host.token)
        self.assertEqual(data["total"]["calls"], 4)
        self.assertEqual(data["total"]["input_tokens"], 44)
        self.assertEqual(data["total"]["output_tokens"], 16)
        self.assertEqual(len(data["operations"]), 3)
        _, joined = host.request(user_query, host.token)
        former = next(item for item in joined["users"] if item["id"] == person)
        current = next(item for item in joined["users"] if item["name"] == "Owner Two")
        self.assertEqual(former["usage"]["calls"], 4)
        self.assertEqual(current["usage"]["calls"], 1)
        self.assertEqual(current["availability"], "online")
        self.assertEqual(former["availability"], "online")

        _, report = host.request(query + "&feature=report", host.token)
        self.assertEqual(report["operations"][0]["id"], job["id"])
        self.assertEqual(report["total"]["calls"], 2)
        _, shared = host.request(query + "&subject=shared&totals=1", host.token)
        self.assertEqual(shared["calls"], 1)
        _, detail = host.request("usage/detail?operation=" + job["id"], host.token)
        self.assertEqual([event["quality"] for event in detail["events"]], ["reported", "reported"])
        self.assertEqual(set(detail["events"][0]), {
            "id", "at", "model", "input_tokens", "output_tokens", "quality", "status"
        })

        body = json.dumps({**payload, "stream": True}).encode()
        request = urllib.request.Request(
            f"http://127.0.0.1:{host.port}/v1/chat/completions", data=body,
            headers={"Authorization": "Bearer " + host.token, "Content-Type": "application/json"},
        )
        with urllib.request.urlopen(request, timeout=3) as response:
            self.assertIn(b"[DONE]", response.read())
        _, shared = host.request(query + "&subject=shared&totals=1", host.token)
        self.assertEqual((shared["calls"], shared["estimated"]), (2, 1))



if __name__ == "__main__":
    unittest.main()
