"""Synthetic verification of S1 management health probes."""
from datetime import datetime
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

    def test_turn_state_and_command_timeout(self):
        with patch("s1_admin.subprocess.run") as run:
            run.return_value.stdout = "active\n"
            self.assertEqual(s1_admin.unit_status("fixture.service"), {"status": "ok"})
            run.return_value.stdout = "failed\n"
            self.assertEqual(s1_admin.unit_status("fixture.service")["reason"], "unit_not_active")
            run.side_effect = subprocess.TimeoutExpired("systemctl", 1)
            self.assertEqual(s1_admin.run_probe(lambda: s1_admin.unit_status("fixture.service"))["reason"], "timeout")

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
