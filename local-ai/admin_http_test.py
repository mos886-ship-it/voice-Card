"""在隔離的本機假主機測試管理 API。"""
import io
import json
from concurrent.futures import ThreadPoolExecutor
import os
from pathlib import Path
import secrets
import socket
import subprocess
import sys
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request
import wave

from worker import ASRMicrobatch, WorkerClient
from workers import token_digest
from worker_asr_check import cycle, read_cases, run
from load_test import Client

HERE = Path(__file__).resolve().parent
LOOPBACK_LAUNCHER = """
import os, runpy, socketserver, sys
bind = socketserver.TCPServer.server_bind
serve = socketserver.TCPServer.serve_forever
def bind_local(server):
    server.server_address = ("127.0.0.1", server.server_address[1])
    server.request_queue_size = 64  # Allow the 20-client burst to reach the handler.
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
    if not module.COORDINATOR_ONLY:
        module.CUR["llm_obj"] = module.load_llm(None)
    if os.environ.get("DYLAN_TEST_METER_JOBS") == "1":
        module.process = lambda *args: module.chat("system", "chunk one") + module.chat("system", "chunk two")
    serve(server)
socketserver.TCPServer.server_bind = bind_local
socketserver.TCPServer.serve_forever = serve_without_models
sys.argv = sys.argv[1:]
runpy.run_path(sys.argv[0], run_name="__main__")
"""


class ASRMicrobatchTest(unittest.TestCase):
    def test_one_decode_with_distinct_outputs_and_expired_row_excluded(self):
        batches = []

        def decode(features, budget):
            batches.append((list(features), budget))
            return [f"result-{feature}" for feature in features]

        batch = ASRMicrobatch(2, decode, window=.3)
        gate = threading.Barrier(2)

        def call(feature):
            gate.wait(timeout=2)
            return batch.transcribe((4, 32), feature, time.monotonic() + 2)

        with ThreadPoolExecutor(2) as pool:
            self.assertEqual(list(pool.map(call, ("a", "b"))), ["result-a", "result-b"])
        self.assertEqual(len(batches), 1)
        self.assertCountEqual(batches[0][0], ["a", "b"])
        self.assertEqual(batches[0][1], 32)
        with self.assertRaises(TimeoutError):
            batch.transcribe((4, 32), "expired", time.monotonic() - 1)
        self.assertEqual(len(batches), 1)


class AdminHTTPTest(unittest.TestCase):
    meter_jobs = False
    worker_chat = False
    worker_reports = False
    worker_report_workers = None
    worker_audio_reports = False
    coordinator_only = False
    worker_queue_capacity = 8
    worker_chat_admission_limit = None
    worker_asr_timing = False
    worker_asr_jobs = False
    worker_translation_cache_revision = None
    @classmethod
    def setUpClass(cls):
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            cls.port = sock.getsockname()[1]
        cls.token = secrets.token_hex(24)
        cls.password = secrets.token_hex(12)
        cls.worker_tokens = [secrets.token_hex(24), secrets.token_hex(24)]
        work = tempfile.TemporaryDirectory(prefix="dylan-admin-test-")
        cls.addClassCleanup(work.cleanup)
        config = Path(work.name) / "config.json"
        config.write_text(json.dumps({"token": cls.token, "port": cls.port, "worker_chat": cls.worker_chat,
                                      "worker_report_workers": cls.worker_report_workers,
                                      "worker_reports": cls.worker_reports, "worker_audio_reports": cls.worker_audio_reports,
                                      "coordinator_only": cls.coordinator_only,
                                      "worker_queue_capacity": cls.worker_queue_capacity,
                                      "worker_chat_admission_limit": cls.worker_chat_admission_limit,
                                      "worker_asr_timing": cls.worker_asr_timing,
                                      "worker_asr_jobs": cls.worker_asr_jobs,
                                      "worker_translation_cache_revision": cls.worker_translation_cache_revision,
                                      "worker_tokens": {
            f"test-worker-{i}": token_digest(token) for i, token in enumerate(cls.worker_tokens)
        }}))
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

    def test_accepts_up_to_32_worker_slots(self):
        class SlotHost(AdminHTTPTest):
            _class_cleanups = []

        self.addCleanup(SlotHost.doClassCleanups)
        SlotHost.setUpClass()
        worker = WorkerClient(f"http://127.0.0.1:{SlotHost.port}", SlotHost.worker_tokens[0])
        for slots in (8, 16, 24, 32):
            result = worker.request("hello", {"caps": {"quick": True, "slots": slots}})
            self.assertTrue(result["ok"])
            _, health = SlotHost.request("health", SlotHost.token)
            self.assertEqual(health["workers"][0]["slots"], slots)
        for slots in (0, 33, True, "32"):
            with self.assertRaises(urllib.error.HTTPError) as error:
                worker.request("hello", {"caps": {"quick": True, "slots": slots}})
            self.assertEqual(error.exception.code, 400)
            error.exception.close()

    def test_worker_dispatch_lease_and_fallback(self):
        host = f"http://127.0.0.1:{self.port}"
        worker, other = [WorkerClient(host, token) for token in self.worker_tokens]
        caps = {"caps": {"quick": True}}
        with self.assertRaises(urllib.error.HTTPError) as denied:
            WorkerClient(host, self.token).request("hello", caps)
        self.assertEqual(denied.exception.code, 401)
        self.assertEqual(self.request("asr", self.worker_tokens[0])[0], 401)
        worker.request("hello", caps)
        audio = b"RIFF" + bytes(32040)
        with ThreadPoolExecutor() as pool:
            pending = pool.submit(self.request, "asr", self.normal["token"], audio, "POST")
            task = worker.request("next", caps)
            code, parallel = self.request("asr", self.normal["token"], audio, "POST")
            self.assertEqual(code, 200)
            self.assertEqual(parallel["text"], "今天的天氣很好")
            with self.assertRaises(urllib.error.HTTPError) as denied:
                other.request(f"input/{task['id']}", lease=task["lease"], audio=True)
            self.assertEqual(denied.exception.code, 404)
            with self.assertRaises(urllib.error.HTTPError) as denied:
                worker.request(f"input/{task['id']}", audio=True)
            self.assertEqual(denied.exception.code, 404)

            def recognize(data):
                if data != audio:
                    raise AssertionError("worker input differs from submitted audio")
                return "工作機辨識"

            self.assertTrue(worker.run_task(task, recognize))
            self.assertEqual(pending.result(timeout=2)[1]["text"], "工作機辨識")
            with self.assertRaises(urllib.error.HTTPError) as denied:
                worker.request(f"input/{task['id']}", lease=task["lease"], audio=True)
            self.assertEqual(denied.exception.code, 404)

            pending = pool.submit(self.request, "asr", self.normal["token"], audio, "POST")
            task = worker.request("next", caps)
            worker.request(f"result/{task['id']}", {"error": "test-failure"}, lease=task["lease"])
            code, result = pending.result(timeout=2)
            self.assertEqual(code, 200)
            self.assertEqual(result["text"], "今天的天氣很好")

    def test_load_cli_measures_taigi_wav(self):
        with tempfile.TemporaryDirectory(prefix="dylan-asr-load-test-") as directory:
            root = Path(directory)
            audio = root / "sample.wav"
            output = root / "report"
            with wave.open(str(audio), "wb") as wav:
                wav.setparams((1, 2, 16000, 0, "NONE", ""))
                wav.writeframes(bytes(32000))
            subprocess.run([sys.executable, str(HERE / "load_test.py"), "asr", "--audio", str(audio),
                            "--levels", "1", "--requests", "2", "--interval", "0", "--require-route", "local",
                            "--output", str(output)],
                           env={**os.environ, "DYLAN_TEST_URL": f"http://127.0.0.1:{self.port}",
                                "DYLAN_TEST_TOKEN": self.token},
                           capture_output=True, check=True, timeout=10)
            report = json.loads(next(output.glob("*/results.json")).read_text(encoding="utf-8"))
            self.assertEqual(report["settings"]["workload"]["audio_seconds"], 1)
            self.assertEqual(report["stages"][0]["completed"], 2)
            self.assertEqual(report["stages"][0]["failed"], 0)

    def test_asr_tickets_accept_twenty_and_reuse_quick_workers(self):
        class TicketHost(AdminHTTPTest):
            _class_cleanups = []
            coordinator_only = True
            worker_asr_jobs = True

        self.addCleanup(TicketHost.doClassCleanups)
        TicketHost.setUpClass()
        host = f"http://127.0.0.1:{TicketHost.port}"
        token = TicketHost.normal["token"]
        worker = WorkerClient(host, TicketHost.worker_tokens[0])
        audio = io.BytesIO()
        with wave.open(audio, "wb") as wav:
            wav.setparams((1, 2, 16000, 0, "NONE", ""))
            wav.writeframes(b"\x00\x00" * 1600)

        def submit(key, wav=audio.getvalue()):
            request = urllib.request.Request(host + "/v1/asr/jobs", data=wav, headers={
                "Authorization": "Bearer " + token, "Idempotency-Key": key})
            with urllib.request.urlopen(request, timeout=5) as response:
                return response.status, json.load(response)["id"]

        with ThreadPoolExecutor(max_workers=20) as pool:
            tickets = list(pool.map(lambda i: submit(str(i)), range(20)))
        self.assertTrue(all(status == 202 for status, _ in tickets))
        self.assertEqual(len({jid for _, jid in tickets}), 20)
        jid = tickets[0][1]
        self.assertEqual(submit("0"), (200, jid))
        with self.assertRaises(urllib.error.HTTPError) as error:
            submit("0", audio.getvalue()[:-1] + b"\x01")
        self.assertEqual(error.exception.code, 409)
        error.exception.close()
        self.assertEqual(TicketHost.request("asr/jobs/" + jid, TicketHost.token)[0], 404)
        self.assertEqual(TicketHost.request("asr/jobs/" + jid, TicketHost.token, method="DELETE")[0], 404)

        caps = {"caps": {"quick": True}}
        for index in range(20):
            claim = worker.request("next", caps)
            self.assertEqual(claim["type"], "quick_asr")
            if index < 10:
                reply = worker.request(f"result/{claim['id']}", {"text": "測試文字", "model": "qwen3-asr-1.7b"},
                                       lease=claim["lease"])
                self.assertTrue(reply["ok"])
            else:
                self.assertTrue(worker.run_task(claim, lambda data: "測試文字"))
        deadline = time.monotonic() + 4
        while True:
            results = [TicketHost.request("asr/jobs/" + jid, token)[1] for _, jid in tickets]
            if all(result.get("purged") for result in results) or time.monotonic() >= deadline:
                break
            time.sleep(.05)
        self.assertTrue(all(result.get("purged") and result.get("text") == "測試文字" for result in results))
        self.assertEqual(sum(result.get("model") == "qwen3-asr-1.7b" for result in results), 10)
        self.assertEqual(sum(result.get("model") == "breeze-ct2-int8" for result in results), 10)
        self.assertEqual(TicketHost.request("asr/jobs/" + jid, token, method="DELETE")[0], 200)
        self.assertEqual(TicketHost.request("asr/jobs/" + jid, token)[1]["state"], "cancelled")
        self.assertEqual(submit("0"), (200, jid))

    def test_isolated_asr_check_requires_admin_and_expected_route(self):
        host = f"http://127.0.0.1:{self.port}"
        with tempfile.TemporaryDirectory() as directory:
            manifest = Path(directory) / "cases.json"
            manifest.write_text(json.dumps([{"id": "sample", "wav": "test.wav", "text": "今天的天氣很好。"}]),
                                encoding="utf-8")
            with wave.open(str(manifest.parent / "test.wav"), "wb") as wav:
                wav.setparams((1, 2, 16000, 0, "NONE", ""))
                wav.writeframes(bytes(32000))
            cases = list(read_cases(manifest))
            admin = Client(host, self.token, 2)
            normal = Client(host, self.normal["token"], 2)
            report = run(admin, cases, "local")
            self.assertEqual(report["route_passed"], 1)
            self.assertEqual(report["cer"], 0)
            self.assertEqual(run(normal, cases, "local")["route_passed"], 0)

            worker = WorkerClient(host, self.worker_tokens[0])
            caps = {"caps": {"quick": True}}
            worker.request("hello", caps)
            with ThreadPoolExecutor() as pool:
                result = pool.submit(run, admin, cases, "worker")
                task = worker.request("next", caps)
                worker.run_task(task, lambda _data: "今天的天氣很好")
                report = result.result(timeout=2)
                self.assertEqual(report["route_passed"], 1)
                self.assertEqual(report["cer"], 0)
                result = pool.submit(run, admin, cases, "local")
                task = worker.request("next", caps)
                worker.request(f"result/{task['id']}", {"error": "test-failure"}, lease=task["lease"])
                self.assertEqual(result.result(timeout=2)["route_passed"], 1)

    def test_isolated_cycle_starts_and_stops_worker_process(self):
        class CycleHost(AdminHTTPTest):
            _class_cleanups = []

        self.addCleanup(CycleHost.doClassCleanups)
        CycleHost.setUpClass()
        host = f"http://127.0.0.1:{CycleHost.port}"
        script = """
import json
import sys
from worker import WorkerClient
with open(sys.argv[1], encoding="utf-8") as stream:
    config = json.load(stream)
WorkerClient(config["host"], config["token"]).run(lambda _data: "工作機驗收")
"""
        with tempfile.TemporaryDirectory() as directory:
            config = Path(directory) / "worker.json"
            config.write_text(json.dumps({"host": host, "token": CycleHost.worker_tokens[0]}), encoding="utf-8")
            cases = [("sample", "工作機驗收", b"RIFF" + bytes(32040))]
            report = cycle(Client(host, CycleHost.token, 30), cases,
                           [sys.executable, "-B", "-c", script, str(config)], ready_timeout=5)
        self.assertIsNone(report["error"])
        self.assertEqual(report["baseline"]["route_passed"], 1)
        self.assertEqual(report["worker"]["cer"], 0)
        self.assertEqual(report["fallback"]["route_passed"], 1)

    def test_exact_translation_cache_is_paired_opt_in_and_replays_sse(self):
        class CacheHost(AdminHTTPTest):
            _class_cleanups = []
            coordinator_only = True
            worker_chat = True
            worker_translation_cache_revision = "test-model-v1"

        self.addCleanup(CacheHost.doClassCleanups)
        CacheHost.setUpClass()
        host = f"http://127.0.0.1:{CacheHost.port}"
        worker = WorkerClient(host, CacheHost.worker_tokens[0])
        caps = {"caps": {"chat": True}}
        worker.request("hello", caps)
        body = {"messages": [{"role": "user", "content": "Test source"}], "temperature": 0}

        def request(token, *, data=None, stream=False, opt_in=True):
            headers = {"Authorization": "Bearer " + token}
            if opt_in:
                headers["X-Dylan-Translation-Cache"] = "exact"
            payload = json.dumps({**(body if data is None else data), "stream": stream}).encode()
            req = urllib.request.Request(host + "/v1/chat/completions", data=payload, headers=headers)
            with urllib.request.urlopen(req, timeout=9) as response:
                return response.read().decode()

        def dispatch(pending):
            task = worker.request("next", caps)
            def translate(_params):
                yield {"event": "delta", "text": "Test answer", "model": "test-model"}
                yield {"event": "done", "prompt_tokens": 1, "completion_tokens": 2, "finish": "stop"}
            worker.run_task(task, None, translate)
            return pending.result(timeout=2)

        token = CacheHost.normal["token"]
        with ThreadPoolExecutor() as pool:
            self.assertIn("Test answer", dispatch(pool.submit(request, token)))
            cached = request(token, stream=True)
            self.assertIn("Test answer", cached)
            self.assertIn("[DONE]", cached)
            health = CacheHost.request("health", CacheHost.token)[1]["translation_cache"]
            self.assertEqual((health["hit"], health["miss"]), (1, 1))
            self.assertNotIn("translation_cache", CacheHost.request("health", token)[1])
            for credential, options in ((CacheHost.admin_device["token"], {}),
                                        (token, {"data": {**body, "target_language": "ko"}}),
                                        (token, {"data": {"messages": body["messages"]}}),
                                        (token, {"opt_in": False}),
                                        (CacheHost.token, {})):
                dispatch(pool.submit(request, credential, **options))
            health = CacheHost.request("health", CacheHost.token)[1]["translation_cache"]
            self.assertEqual((health["hit"], health["miss"]), (1, 3))

    def test_worker_chat_preserves_stream_and_fallback_boundary(self):
        class ChatHost(AdminHTTPTest):
            _class_cleanups = []
            worker_chat = True

        self.addCleanup(ChatHost.doClassCleanups)
        ChatHost.setUpClass()
        host = f"http://127.0.0.1:{ChatHost.port}"
        worker = WorkerClient(host, ChatHost.worker_tokens[0])
        client = Client(host, ChatHost.token, 15)
        caps = {"caps": {"chat": True}}
        worker.request("hello", caps)
        body = {"messages": [{"role": "user", "content": "translate"}], "stream": True}

        def stream():
            with client.open("POST", "/v1/chat/completions", body) as response:
                return response.headers.get("X-Dylan-Chat-Route"), response.read().decode()

        delta = {"event": "delta", "seq": 0, "text": "remote text", "model": "win-test"}
        done = {"event": "done", "seq": 1, "finish": "stop", "prompt_tokens": 5, "completion_tokens": 2}
        with ThreadPoolExecutor() as pool:
            request = pool.submit(stream)
            task = worker.request("next", caps)
            path, lease = f"result/{task['id']}", task["lease"]
            self.assertEqual(task["type"], "chat")
            with self.assertRaises(urllib.error.HTTPError) as out_of_order:
                worker.request(path, {**delta, "seq": 1}, lease=lease)
            self.assertEqual(out_of_order.exception.code, 409)
            out_of_order.exception.close()
            worker.request(path, delta, lease=lease)
            worker.request(path, delta, lease=lease)
            worker.request(path, done, lease=lease)
            route, output = request.result(timeout=2)
            self.assertEqual(route, "worker")
            self.assertEqual(output.count("remote text"), 1)
            self.assertTrue(output.endswith("data: [DONE]\n\n"))

            request = pool.submit(stream)
            task = worker.request("next", caps)
            worker.request(f"result/{task['id']}", {"event": "error", "seq": 0}, lease=task["lease"])
            route, output = request.result(timeout=2)
            self.assertEqual(route, "local")
            self.assertIn("synthetic reply", output)

            request = pool.submit(stream)
            task = worker.request("next", caps)
            path, lease = f"result/{task['id']}", task["lease"]
            worker.request(path, delta, lease=lease)
            worker.request(path, {"event": "error", "seq": 1}, lease=lease)
            route, output = request.result(timeout=2)
            self.assertEqual(route, "worker")
            self.assertIn("remote text", output)
            self.assertNotIn("[DONE]", output)
            self.assertNotIn("synthetic reply", output)

            request = pool.submit(client.json, "POST", "/v1/chat/completions", {**body, "stream": False})
            task = worker.request("next", caps)
            def translate(_params):
                yield {key: value for key, value in delta.items() if key != "seq"}
                yield {key: value for key, value in done.items() if key != "seq"}
            self.assertTrue(worker.run_task(task, None, translate))
            result = request.result(timeout=2)
            self.assertEqual(result["choices"][0]["message"]["content"], "remote text")
            self.assertEqual(result["usage"]["total_tokens"], 7)

    def test_coordinator_never_infers_and_reassigns_before_first_text(self):
        class Coordinator(AdminHTTPTest):
            _class_cleanups = []
            coordinator_only = True
            worker_chat = True
            worker_queue_capacity = 2
            worker_chat_admission_limit = 1
            worker_audio_reports = True  # Must remain unavailable in a pure coordinator.

        self.addCleanup(Coordinator.doClassCleanups)
        Coordinator.setUpClass()
        host = f"http://127.0.0.1:{Coordinator.port}"
        client = Client(host, Coordinator.token, 12)
        first, second = (WorkerClient(host, token) for token in Coordinator.worker_tokens)
        chat = {"messages": [{"role": "user", "content": "Test"}]}
        path = "/v1/chat/completions"
        self.assertTrue(client.json("GET", "/v1/health")["coordinator_only"])
        self.assertEqual(client.json("GET", "/v1/models")["data"], [])
        self.assertEqual(client.json("GET", "/v1/asr")["ready"], False)
        self.assertEqual(Coordinator.request("chat/completions", Coordinator.token, chat, "POST")[0], 503)
        self.assertEqual(Coordinator.request("config", Coordinator.token, {}, "POST")[0], 409)
        for endpoint in ("process", "jobs"):
            self.assertEqual(Coordinator.request(endpoint, Coordinator.token, b"audio", "POST")[0], 503)
        caps = {"caps": {"chat": True}}
        first.request("hello", caps)
        second.request("hello", {"caps": {"quick": True}})
        self.assertTrue(client.json("GET", "/v1/asr")["ready"])

        def send(task, worker, event):
            return worker.request(f"result/{task['id']}", event, lease=task["lease"])

        delta = {"event": "delta", "seq": 0, "text": "worker result", "model": "remote-test"}
        done = {"event": "done", "seq": 1, "finish": "stop", "prompt_tokens": 2, "completion_tokens": 2}
        with ThreadPoolExecutor() as pool:
            pending = pool.submit(client.json, "POST", path, chat)
            claimed = first.request("next", caps)
            status, rejection = Coordinator.request("chat/completions", Coordinator.token, chat, "POST")
            self.assertEqual(status, 429)
            self.assertEqual(rejection["error"]["code"], "admission_full")
            self.assertGreater(claimed["first_remaining_ms"], 0)
            self.assertGreater(claimed["remaining_ms"], claimed["first_remaining_ms"])
            self.assertTrue(first.run_chat({**claimed, "first_remaining_ms": 0},
                                           lambda _: self.fail("Expired task started inference")))
            second.request("hello", caps)
            send(claimed, first, {"event": "error", "seq": 0})
            reassigned = second.request("next", caps)
            self.assertEqual(reassigned["id"], claimed["id"])
            self.assertNotEqual(reassigned["lease"], claimed["lease"])
            send(reassigned, second, delta)
            send(reassigned, second, done)
            self.assertEqual(pending.result(timeout=3)["choices"][0]["message"]["content"], "worker result")

    def test_persistent_reports_only_use_configured_workers(self):
        class ReportHost(AdminHTTPTest):
            _class_cleanups = []
            coordinator_only = True
            worker_reports = True
            worker_report_workers = ["test-worker-1"]

        self.addCleanup(ReportHost.doClassCleanups)
        ReportHost.setUpClass()
        host = f"http://127.0.0.1:{ReportHost.port}"
        gpu, cpu = (WorkerClient(host, token) for token in ReportHost.worker_tokens)
        caps = {"caps": {"report": True}}
        gpu.request("hello", caps)

        def submit():
            req = urllib.request.Request(
                host + "/v1/jobs", data=b"synthetic transcript",
                headers={"Authorization": "Bearer " + ReportHost.token, "X-Input": "text"},
            )
            with urllib.request.urlopen(req, timeout=2) as response:
                self.assertEqual(response.status, 202)
                return json.load(response)["id"]

        with self.assertRaises(urllib.error.HTTPError) as unavailable:
            submit()
        self.assertEqual(unavailable.exception.code, 503)
        unavailable.exception.close()
        cpu.request("hello", caps)
        jid = submit()
        claim = cpu.request("next", caps)
        self.assertEqual((claim["type"], claim["id"]), ("report", jid))
        cpu.request("report-result/" + jid, {"text": "TITLE: CPU report", "model": "cpu-test"},
                    lease=claim["lease"])
        status, result = ReportHost.request(f"jobs/{jid}", ReportHost.token)
        self.assertEqual((status, result["state"], result["model"]), (200, "done", "local-text|cpu-test"))
        self.assertTrue(result["purged"])

    def test_worker_text_report_preserves_job_and_falls_back(self):
        class ReportHost(AdminHTTPTest):
            _class_cleanups = []
            worker_reports = True
            worker_audio_reports = True

        self.addCleanup(ReportHost.doClassCleanups)
        ReportHost.setUpClass()
        host = f"http://127.0.0.1:{ReportHost.port}"
        worker = WorkerClient(host, ReportHost.worker_tokens[0])
        other = WorkerClient(host, ReportHost.worker_tokens[1])
        client = Client(host, ReportHost.token, 10)
        caps = {"caps": {"report": True}}
        worker.request("hello", caps)

        def submit():
            req = urllib.request.Request(host+"/v1/jobs", data="逐字稿內容".encode(),
                                         headers={"Authorization": "Bearer "+ReportHost.token, "X-Input": "text"})
            with urllib.request.urlopen(req, timeout=2) as response:
                self.assertEqual(response.status, 202)
                return json.load(response)["id"]

        job = submit()
        task = worker.request("next", caps)
        self.assertEqual((task["type"], task["id"]), ("report", job))
        self.assertIn("逐字稿內容", task["params"]["messages"][1]["content"])
        with self.assertRaises(urllib.error.HTTPError) as denied:
            other.request(f"report-heartbeat/{job}", {}, lease=task["lease"])
        self.assertEqual(denied.exception.code, 404)
        denied.exception.close()
        worker.request(f"report-heartbeat/{job}", {}, lease=task["lease"])
        info = client.json("GET", "/v1/health")
        self.assertTrue(info["workers"][0]["busy"])
        self.assertTrue(info["worker_dispatch"]["reports"])
        normal = Client(host, ReportHost.normal["token"], 2)
        self.assertNotIn("workers", normal.json("GET", "/v1/health"))

        def report(_params):
            yield {"event": "delta", "text": "TITLE: 遠端報告\nSUMMARY: 摘要", "model": "qwen-test"}
            yield {"event": "done", "finish": "stop"}
        self.assertTrue(worker.run_task(task, None, report))
        with client.open("GET", f"/v1/jobs/{job}?wait=3") as response:
            self.assertEqual(response.headers.get("X-Dylan-Report-Route"), "worker")
            result = json.load(response)
        self.assertEqual(result["id"], job)
        self.assertTrue(result["purged"])
        self.assertIn("逐字稿內容", result["text"])
        self.assertEqual(result["model"], "local-text|qwen-test")

        job = submit()
        task = worker.request("next", caps)
        self.assertEqual(task["id"], job)
        worker.request(f"report-result/{job}", {"error": True}, lease=task["lease"])
        with client.open("GET", f"/v1/jobs/{job}?wait=3") as response:
            self.assertEqual(response.headers.get("X-Dylan-Report-Route"), "local")
            result = json.load(response)
        self.assertEqual(result["id"], job)
        self.assertEqual(result["state"], "done")
        self.assertNotEqual(result.get("model"), "local-text|qwen-test")

        req = urllib.request.Request(host+"/v1/jobs", data=b"test-audio",
                                     headers={"Authorization": "Bearer "+ReportHost.token, "X-Duration": "1"})
        with urllib.request.urlopen(req, timeout=2) as response:
            audio_job = json.load(response)["id"]
        task = worker.request("next", caps)
        self.assertEqual(task["type"], "report_llm")
        self.assertIn("測試錄音逐字稿", task["params"]["messages"][1]["content"])
        def generate_audio_report(_params):
            yield {"event": "delta", "text": "TITLE: 錄音報告\nSUMMARY: 測試", "model": "qwen-test"}
            yield {"event": "done", "finish": "stop", "prompt_tokens": 4, "completion_tokens": 2}
        self.assertTrue(worker.run_task(task, None, generate_audio_report))
        with client.open("GET", f"/v1/jobs/{audio_job}?wait=3") as response:
            self.assertEqual(response.headers.get("X-Dylan-Report-Route"), "worker")
            result = json.load(response)
        self.assertEqual(result["id"], audio_job)
        self.assertTrue(result["purged"])
        self.assertIn("測試錄音逐字稿", result["text"])
        self.assertTrue(result["model"].endswith("|qwen-test"))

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
