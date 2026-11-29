"""以真實 Rooms 與隔離 HTTP 介面驗證負載工具，不載入模型。"""
import contextlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import io
import json
import os
from pathlib import Path
import tempfile
import threading
import time
import unittest
from unittest.mock import patch
import urllib.parse

import load_test
import talk


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def reply(self, data, code=200):
        body = json.dumps(data).encode()
        self.send_response(code)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def stream_reply(self):
        limiter = getattr(self.server, "translation_slots", None)
        acquired = limiter is None or limiter.acquire(blocking=False)
        if not acquired:
            return self.reply({"error": "capacity exceeded"}, 503)
        try:
            if self.server.stream_mode == "http_error":
                return self.reply({"error": "secret-token"}, 503)
            self.send_response(200)
            self.end_headers()
            chunks = [{"choices": [{"delta": {"role": "assistant"}}]},
                      {"choices": [{"delta": {"content": "Hello"}}]},
                      {"choices": [{"delta": {}, "finish_reason": "stop"}]}]
            if self.server.stream_mode == "string_delta":
                chunks[1]["choices"][0]["delta"] = "Hello"
            for chunk in chunks:
                self.wfile.write(b"data: " + json.dumps(chunk).encode() + b"\n\n")
                self.wfile.flush()
                time.sleep(getattr(self.server, "stream_delay", .002))
            if self.server.stream_mode != "truncated":
                self.wfile.write(b"data: [DONE]\n\n")
        finally:
            if limiter:
                limiter.release()

    def do_GET(self):
        parsed = urllib.parse.urlsplit(self.path)
        if parsed.path == "/v1/health":
            return self.reply({"state": "ready"})
        parts = parsed.path.split("/")
        token = self.headers.get("X-Talk-Token")
        if len(parts) == 6 and parts[4] == "audio":
            audio, _ = self.server.rooms.get_audio(parts[3], token, parts[5])
            self.send_response(200)
            self.end_headers()
            return self.wfile.write(audio)
        query = urllib.parse.parse_qs(parsed.query)
        self.reply(self.server.rooms.poll(parts[3], token, int(query.get("after", [0])[0]),
                                         float(query.get("wait", [0])[0])))

    def do_POST(self):
        raw = self.rfile.read(int(self.headers.get("Content-Length", 0)))
        parts = self.path.split("/")
        token = self.headers.get("X-Talk-Token")
        if self.path.endswith("/audio"):
            return self.reply(self.server.rooms.put_audio(parts[3], token, raw))
        body = json.loads(raw)
        if self.path == "/v1/chat/completions":
            return self.stream_reply()
        rooms = self.server.rooms
        if self.path == "/v1/talk":
            return self.reply(rooms.create("load-device", body["name"], body["lang"]))
        if self.path == "/v1/talk/join":
            return self.reply(rooms.join(body["room"], body["code"], body["name"], body["lang"]))
        self.reply(rooms.post(parts[3], token, body["line"], body["text"], body["lang"],
                              body["final"], body.get("audio")))

    def do_DELETE(self):
        self.reply(self.server.rooms.leave(self.path.split("/")[3], self.headers.get("X-Talk-Token")))


class LoadTestTest(unittest.TestCase):
    def setUp(self):
        self.work = tempfile.TemporaryDirectory()
        self.addCleanup(self.work.cleanup)
        self.host = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.host.rooms = talk.Rooms()
        self.host.stream_mode = "ok"
        thread = threading.Thread(target=self.host.serve_forever, daemon=True)
        thread.start()
        self.addCleanup(self.host.server_close)
        self.addCleanup(self.host.shutdown)
        self.environment = patch.dict(os.environ, {"DYLAN_TEST_TOKEN": "secret-token"})
        self.environment.start()
        self.addCleanup(self.environment.stop)

    def run_tool(self, mode, *extra):
        output = Path(self.work.name) / "reports"
        argv = [mode, "--url", f"http://127.0.0.1:{self.host.server_port}", "--output", str(output),
                "--levels", "1,2", "--requests", "2", "--interval", "0", "--messages", "2", "--timeout", "2", "--cooldown", "0"]
        with contextlib.redirect_stdout(io.StringIO()):
            result = load_test.main(argv + list(extra))
        folder = next(output.iterdir())
        data = json.loads((folder / "results.json").read_text(encoding="utf-8"))
        for path in folder.iterdir():
            self.assertNotIn("secret-token", path.read_text(encoding="utf-8-sig"))
            self.assertNotIn("127.0.0.1", path.read_text(encoding="utf-8-sig"))
        return result, data

    def test_translation_stream_and_concurrent_levels(self):
        result, data = self.run_tool("translation")
        self.assertEqual(result, 0)
        self.assertEqual([s["completed"] for s in data["stages"]], [2, 4])
        self.assertEqual(sum(r["operation"] == "first_text" for r in data["samples"]), 6)
        self.assertTrue(all(r["ok"] for r in data["samples"]))

    def test_deployed_server_string_delta(self):
        self.host.stream_mode = "string_delta"
        result, data = self.run_tool("translation")
        self.assertEqual(result, 0)
        self.assertEqual(sum(r["operation"] == "first_text" for r in data["samples"]), 6)

    def test_group_delivery_and_audio_integrity(self):
        audio = Path(self.work.name) / "sample.m4a"
        audio.write_bytes(b"test-audio" * 20)
        result, data = self.run_tool("call", "--members", "3", "--audio", str(audio))
        self.assertEqual(result, 0)
        self.assertEqual(sum(r["operation"] == "delivery" for r in data["samples"]), 24)
        self.assertEqual(sum(r["operation"] == "audio_download" for r in data["samples"]), 24)
        self.assertTrue(all(room["ended"] for room in self.host.rooms.rooms.values()))

    def test_incomplete_stream_is_failure_and_stops_ramp(self):
        self.host.stream_mode = "truncated"
        result, data = self.run_tool("translation", "--warmup", "0")
        self.assertEqual(result, 1)
        self.assertEqual(len(data["stages"]), 1)
        self.assertEqual(data["stages"][0]["failed"], 2)

    def test_http_errors_are_redacted(self):
        self.host.stream_mode = "http_error"
        result, data = self.run_tool("translation", "--warmup", "0")
        self.assertEqual(result, 1)
        self.assertTrue(any(r["error"] == "HTTP 503" for r in data["samples"]))

    def test_duration_drains_inflight_translation(self):
        result, data = self.run_tool("translation", "--duration", "0.001", "--warmup", "0")
        self.assertEqual(result, 0)
        self.assertTrue(all(s["completed"] <= s["users"] for s in data["stages"]))

    def test_percentiles_and_failures(self):
        rows = [dict(mode="call", users=1, operation="delivery", seconds=v, ok=True) for v in [1, 2, 3, 4]]
        rows.append(dict(mode="call", users=1, operation="delivery", seconds=100, ok=False))
        summary = load_test.summarize(rows)[0]
        self.assertEqual((summary["p50"], summary["p95"], summary["failed"]), (2.5, 4, 1))

    def test_warmup_failure_still_writes_report(self):
        self.host.stream_mode = "http_error"
        result, data = self.run_tool("translation")
        self.assertEqual(result, 1)
        self.assertEqual(data["stages"], [])
        self.assertEqual(data["samples"][0]["operation"], "preflight")

    def test_interrupt_writes_partial_report(self):
        with patch.object(load_test, "translate", side_effect=KeyboardInterrupt):
            result, data = self.run_tool("translation", "--warmup", "0")
        self.assertEqual(result, 1)
        self.assertTrue(data["settings"]["interrupted"])

    def test_capacity_all_passed_reports_only_lower_bound(self):
        result, data = self.run_tool("translation", "--capacity", "--max-users", "2",
                                     "--duration", "0.12", "--min-samples", "1", "--warmup", "0")
        self.assertEqual(result, 0)
        self.assertEqual(data["capacity"]["status"], "at_least")
        self.assertEqual(data["capacity"]["highest_passed_users"], 2)
        self.assertIsNone(data["capacity"]["first_failed_users"])

    def test_capacity_latency_threshold_and_minimum_samples(self):
        args = load_test.parser().parse_args(["translation"])
        args.p95_limit = .01
        rows = [dict(operation="complete", ok=True, seconds=.1),
                dict(operation="health", ok=True, seconds=.001)]
        outcome = load_test.assess_capacity(rows, 1, args, 1)
        self.assertEqual(outcome["status"], "failed")
        args.p95_limit = 1
        outcome = load_test.assess_capacity(rows, 1, args, 1)
        self.assertEqual(outcome["status"], "inconclusive")

    def test_memory_limits_change_capacity_result(self):
        args = load_test.parser().parse_args(["translation", "--min-samples", "1", "--p95-limit", "10"])
        rows = [dict(operation="complete", ok=True, seconds=1), dict(operation="health", ok=True, seconds=.01)]
        memory = dict(samples=2, errors=0, min_available_fraction=.05, swap_growth_bytes=0,
                      pressure_warning=False, peak_process_rss_bytes=100)
        self.assertEqual(load_test.assess_capacity(rows, 1, args, 1, memory)["status"], "failed")
        memory["min_available_fraction"] = .5
        self.assertEqual(load_test.assess_capacity(rows, 1, args, 1, memory)["status"], "passed")
        memory["errors"] = 1
        self.assertEqual(load_test.assess_capacity(rows, 1, args, 1, memory)["status"], "inconclusive")

    def test_memory_mode_records_server_process(self):
        result, data = self.run_tool("translation", "--server-pid", str(os.getpid()),
                                     "--memory-baseline", "0", "--memory-recovery", "0")
        self.assertEqual(result, 0)
        self.assertTrue(data["memory_samples"])
        self.assertGreater(data["stages"][0]["memory"]["peak_process_rss_bytes"], 0)

    def test_missing_memory_sample_cannot_pass(self):
        with patch("memory_probe.snapshot", return_value={"time_unix": 1, "error": "OSError"}):
            result, data = self.run_tool("translation", "--server-pid", str(os.getpid()),
                                         "--memory-baseline", "0", "--memory-recovery", "0")
        self.assertEqual(result, 1)
        self.assertGreater(data["memory_summary"]["load"]["errors"], 0)

    def test_capacity_failed_baseline_stops(self):
        self.host.stream_mode = "http_error"
        result, data = self.run_tool("translation", "--capacity", "--max-users", "8",
                                     "--duration", ".3", "--min-samples", "1", "--warmup", "0")
        self.assertEqual(result, 1)
        self.assertEqual(data["capacity"]["status"], "baseline_failed")
        self.assertEqual(data["capacity"]["first_failed_users"], 1)
        self.assertEqual(len(data["stages"]), 1)

    def test_capacity_call_levels_are_total_people(self):
        args = load_test.parser().parse_args(["call", "--capacity", "--members", "3", "--max-users", "15"])
        self.assertEqual(load_test.capacity_levels(args), [1, 2, 4, 5])
        stages = [dict(concurrent_users=6, capacity={"status": "passed"}),
                  dict(concurrent_users=12, capacity={"status": "failed"})]
        outcome = load_test.capacity_conclusion(stages, args, False)
        self.assertEqual(outcome["highest_passed_users"], 6)
        self.assertEqual(outcome["first_failed_users"], 12)

    def test_capacity_finds_known_concurrent_server_limit(self):
        self.host.translation_slots = threading.BoundedSemaphore(2)
        self.host.stream_delay = .03
        result, data = self.run_tool("translation", "--capacity", "--max-users", "8",
                                     "--duration", ".5", "--min-samples", "1", "--warmup", "0")
        self.assertEqual(result, 1)
        self.assertEqual(data["capacity"]["status"], "bounded")
        self.assertEqual(data["capacity"]["highest_passed_users"], 2)
        self.assertEqual(data["capacity"]["first_failed_users"], 3)

    def test_call_capacity_reports_connected_people(self):
        result, data = self.run_tool("call", "--capacity", "--members", "3", "--start-users", "3",
                                     "--max-users", "6", "--duration", ".3", "--min-samples", "1", "--interval", ".05")
        self.assertEqual(result, 0)
        self.assertEqual(data["capacity"]["highest_passed_users"], 6)
        self.assertEqual([s["capacity"]["peak_concurrent_users"] for s in data["stages"]], [3, 6])
        self.assertEqual(sum(s["completed"] for s in data["stages"]), 3)
        self.assertEqual(len(self.host.rooms.rooms), 3)

    def test_ended_rooms_remain_for_sixty_seconds(self):
        clock = [1000.0]
        rooms = talk.Rooms(clock=lambda: clock[0])
        for _ in range(talk.MAX_ROOMS):
            owner = rooms.create("load-device", "LoadTest", "en")
            rooms.leave(owner["room"], owner["token"])
        with self.assertRaises(talk.TalkError) as caught:
            rooms.create("load-device", "LoadTest", "en")
        self.assertEqual(caught.exception.code, 503)
        clock[0] += 61
        rooms.create("load-device", "LoadTest", "en")
        self.assertEqual(len(rooms.rooms), 1)

    def test_profile_round_trip_omits_credentials_and_url(self):
        profile = Path(self.work.name) / "profile.json"
        result, _ = self.run_tool("translation", "--save-profile", str(profile))
        self.assertEqual(result, 0)
        text = profile.read_text(encoding="utf-8")
        self.assertNotIn("secret-token", text)
        self.assertNotIn("127.0.0.1", text)
        self.assertNotIn('"url"', text)
        with contextlib.redirect_stdout(io.StringIO()):
            result = load_test.main(["translation", "--profile", str(profile), "--levels", "1",
                        "--requests", "1", "--url", f"http://127.0.0.1:{self.host.server_port}",
                        "--output", str(Path(self.work.name) / "second")])
        self.assertEqual(result, 0)


if __name__ == "__main__":
    unittest.main()
