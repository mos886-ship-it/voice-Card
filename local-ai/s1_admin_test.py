"""Synthetic verification of S1 management health probes."""
from datetime import datetime
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
from pathlib import Path
import subprocess
import tempfile
import threading
import unittest
from unittest.mock import patch

import s1_admin


class S1AdminTest(unittest.TestCase):
    def test_sections_survive_probe_failure_and_timeout(self):
        blocked = threading.Event()

        def broken():
            raise OSError("private values")

        summary = s1_admin.Summary({
            "non_ai": lambda: {"status": "ok"},
            "postgresql": broken,
            "turn": lambda: blocked.wait() or {},
            "push": lambda: s1_admin.push_status(lambda: {"apns": True}),
            "backup": lambda: {"status": "ok"},
        }, timeout=.1)
        self.addCleanup(summary.executor.shutdown)
        self.addCleanup(blocked.set)
        result = summary.read()
        self.assertEqual(result["schema_version"], 1)
        self.assertIsNotNone(datetime.fromisoformat(result["generated_at"]).utcoffset())
        self.assertEqual(result["services"], {
            "non_ai": {"status": "ok"},
            "postgresql": {"status": "unknown", "reason": "probe_failed"},
            "turn": {"status": "unknown", "reason": "timeout"},
            "push": {"status": "unknown", "reason": "missing_data"},
            "backup": {"status": "ok"},
        })
        pending = summary.pending["turn"]
        summary.read()
        self.assertIs(summary.pending["turn"], pending)

    def test_units_status(self):
        old = s1_admin.unit_status
        try:
            s1_admin.unit_status = lambda unit: {"status": "ok"}
            self.assertEqual(s1_admin.units_status(("a.service", "b.service")), {"status": "ok"})
            s1_admin.unit_status = lambda unit: {"status": "degraded", "reason": "unit_not_active"}
            self.assertEqual(s1_admin.units_status(("a.service",)), {"status": "degraded", "reason": "unit_not_active"})
        finally:
            s1_admin.unit_status = old

    def test_accounts_status(self):
        self.assertEqual(s1_admin.accounts_status(""), {"status": "unknown", "reason": "not_configured"})
        try:
            import psycopg  # noqa: F401
            import account_api_test as t
        except ImportError:
            self.skipTest("沒有 psycopg；accounts probe 測試跳過")
        cluster = t.TempCluster()
        try:
            conn = t._pg_connect(cluster.dsn)
            try:
                t._apply_accounts_schema(conn)       # 沒有任何 people 列
            finally:
                conn.close()
            st = s1_admin.accounts_status(cluster.dsn)
            self.assertEqual(st, {"status": "ok", "people": 0, "disabled": 0, "issuing": False})
        finally:
            cluster.close()

    def test_turn_state_and_command_timeout(self):
        with patch("s1_admin.subprocess.run") as run:
            run.return_value.stdout = "active\n"
            self.assertEqual(s1_admin.unit_status("fixture.service"), {"status": "ok"})
            run.return_value.stdout = "failed\n"
            self.assertEqual(s1_admin.unit_status("fixture.service")["reason"], "unit_not_active")
            run.side_effect = subprocess.TimeoutExpired("systemctl", 1)
            self.assertEqual(s1_admin.run_probe(lambda: s1_admin.unit_status("fixture.service"))["reason"], "timeout")

    @patch("s1_admin.time.monotonic")
    def test_mac_ai_sample_expires(self, clock):
        cache = s1_admin.MacAISample()
        self.assertEqual(cache.read()["reason"], "waiting_for_sample")
        clock.return_value = 50
        cache.publish({"state": "ready", "busy": True, "private": "redacted"})
        clock.return_value = 139
        self.assertEqual(cache.read(), {"status": "ok", "model_state": "ready", "busy": True})
        clock.return_value = 140
        self.assertEqual(cache.read()["reason"], "stale_sample")

    def test_mac_ai_health_over_loopback(self):
        inputs = [
            (200, {"ok": True, "jobs": True, "state": "ready", "busy": True, "queue": 2,
                   "error": "private details", "model": "private model"}),
            (200, {"ok": True, "jobs": True, "state": "loading"}),
            (200, {"ok": True, "jobs": False, "state": "ready"}),
            (401, {}),
        ]

        class FixtureHandler(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def do_GET(self):
                if self.path != "/v1/health" or self.headers.get("Authorization") != "Bearer fixture":
                    self.send_error(400)
                    return
                status, data = inputs.pop(0)
                self.send_response(status)
                self.end_headers()
                self.wfile.write(json.dumps(data).encode())

        with HTTPServer(("127.0.0.1", 0), FixtureHandler) as server, tempfile.TemporaryDirectory() as folder:
            credential = Path(folder, "credential")
            credential.write_text("fixture\n")
            thread = threading.Thread(target=server.serve_forever)
            thread.start()
            try:
                port = server.server_port
                self.assertEqual(s1_admin.mac_ai_status(port, credential), {
                    "status": "ok", "model_state": "ready", "busy": True, "queue": 2,
                })
                self.assertEqual(s1_admin.mac_ai_status(port, credential), {
                    "status": "degraded", "model_state": "loading",
                })
                self.assertEqual(s1_admin.mac_ai_status(port, credential)["reason"], "unexpected_service")
                self.assertEqual(s1_admin.mac_ai_status(port, credential)["reason"], "upstream_auth")
            finally:
                server.shutdown()
                thread.join()

    def test_push_uses_only_configuration_flags(self):
        result = s1_admin.push_status(lambda: {"apns": True, "fcm": False, "secret": "hidden"})
        self.assertEqual(result, {"status": "degraded", "reason": "not_configured", "apns": True, "fcm": False})

    def test_backup_marker_validation_and_version(self):
        with tempfile.TemporaryDirectory() as folder:
            marker = Path(folder, "backup-status.json")
            self.assertEqual(s1_admin.backup_status(marker)["reason"], "missing_data")
            data = {"schema_version": 1, "ok": True, "finished_at": "2026-01-01T08:00:00+08:00",
                    "future_field": "/private/path"}
            marker.write_text(json.dumps(data))
            self.assertEqual(s1_admin.backup_status(marker), {
                "status": "ok", "finished_at": "2026-01-01T00:00:00+00:00",
            })
            marker.write_text(json.dumps(dict(data, ok=False)))
            self.assertEqual(s1_admin.backup_status(marker)["reason"], "backup_failed")
            marker.write_text(json.dumps(dict(data, schema_version=2)))
            self.assertEqual(s1_admin.backup_status(marker)["reason"], "unsupported_version")
            marker.write_text(json.dumps(dict(data, finished_at="unknown")))
            self.assertEqual(s1_admin.backup_status(marker)["reason"], "invalid_data")


if __name__ == "__main__":
    unittest.main()
