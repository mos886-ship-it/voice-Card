"""Read-only health summary for the dedicated S1 management listener."""

from concurrent.futures import ThreadPoolExecutor, wait
from datetime import datetime, timezone
import json
from pathlib import Path
import subprocess
import threading


PATH = "/internal/v1/admin/summary"
VERSION = 1
PROBE_TIMEOUT = 1.5


def utc_now():
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def unit_status(unit):
    state = subprocess.run(
        ["systemctl", "show", "--property=ActiveState", "--value", unit],
        capture_output=True, text=True, check=True, timeout=1,
    ).stdout.strip()
    if state == "active":
        return {"status": "ok"}
    if state in {"inactive", "failed", "activating", "deactivating", "reloading", "maintenance"}:
        return {"status": "degraded", "reason": "unit_not_active"}
    return {"status": "unknown", "reason": "missing_data"}


def postgres_status(dsn, relational):
    if not dsn:
        return {"status": "unknown", "reason": "not_configured"}
    import psycopg

    with psycopg.connect(dsn, connect_timeout=2, autocommit=True) as conn:
        conn.execute("SET statement_timeout = '750ms'")
        conn.execute("SELECT 1").fetchone()
    return {"status": "ok", "storage": "relational" if relational else "jsonb"}


def push_status(read_status):
    config = read_status()
    fields = {key: config.get(key) for key in ("apns", "fcm")}
    if any(type(value) is not bool for value in fields.values()):
        return {"status": "unknown", "reason": "missing_data"}
    if not all(fields.values()):
        return {"status": "degraded", "reason": "not_configured", **fields}
    return {"status": "ok", **fields}


def backup_status(marker):
    try:
        with Path(marker).open(encoding="utf-8") as stream:
            content = stream.read(4097)
    except FileNotFoundError:
        return {"status": "unknown", "reason": "missing_data"}

    if len(content) > 4096:
        return {"status": "unknown", "reason": "invalid_data"}
    try:
        data = json.loads(content)
        if type(data.get("schema_version")) is not int or data["schema_version"] != 1:
            return {"status": "unknown", "reason": "unsupported_version"}
        if type(data["ok"]) is not bool:
            raise ValueError
        finished = datetime.fromisoformat(data["finished_at"])
        if finished.utcoffset() is None or finished > datetime.now(timezone.utc):
            raise ValueError
    except (AttributeError, KeyError, TypeError, ValueError, OverflowError):
        return {"status": "unknown", "reason": "invalid_data"}

    result = {"status": "ok" if data["ok"] else "degraded",
              "finished_at": finished.astimezone(timezone.utc).isoformat(timespec="seconds")}
    if not data["ok"]:
        result["reason"] = "backup_failed"
    return result


def run_probe(probe):
    try:
        return probe()
    except (TimeoutError, subprocess.TimeoutExpired):
        return {"status": "unknown", "reason": "timeout"}
    except Exception:
        # Driver and OS errors can contain DSNs, private paths, or host details.
        return {"status": "unknown", "reason": "probe_failed"}


class Summary:
    def __init__(self, probes, timeout=PROBE_TIMEOUT):
        self.probes = probes
        self.timeout = timeout
        self.executor = ThreadPoolExecutor(max_workers=len(probes), thread_name_prefix="s1-admin")
        self.pending = {}
        self.lock = threading.Lock()

    def read(self):
        with self.lock:
            for name, probe in self.probes.items():
                if name not in self.pending or self.pending[name].done():
                    self.pending[name] = self.executor.submit(run_probe, probe)
            pending = self.pending.copy()
        complete, _ = wait(pending.values(), timeout=self.timeout)
        return {
            "schema_version": VERSION,
            "generated_at": utc_now(),
            "services": {
                name: future.result() if future in complete else {"status": "unknown", "reason": "timeout"}
                for name, future in pending.items()
            },
        }
