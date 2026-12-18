"""Read-only health summary for the dedicated S1 management listener."""

from concurrent.futures import ThreadPoolExecutor, wait
from datetime import datetime, timezone
from http.client import HTTPConnection
import json
from pathlib import Path
import subprocess
import threading
import time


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


def units_status(units):
    """多個 unit 都要 active 才算 ok。"""
    for unit in units:
        try:
            st = unit_status(unit)
        except Exception:  # noqa: BLE001
            return {"status": "unknown", "reason": "missing_data"}
        if st.get("status") != "ok":
            return {"status": "degraded", "reason": "unit_not_active"}
    return {"status": "ok"}


def postgres_status(dsn, relational):
    if not dsn:
        return {"status": "unknown", "reason": "not_configured"}
    import psycopg

    with psycopg.connect(dsn, connect_timeout=2, autocommit=True) as conn:
        conn.execute("SET statement_timeout = '750ms'")
        conn.execute("SELECT 1").fetchone()
    return {"status": "ok", "storage": "relational" if relational else "jsonb"}


def accounts_status(dsn):
    """帳號服務健康（只總數、無 PII）：人員數／停用數／是否發放中。"""
    if not dsn:
        return {"status": "unknown", "reason": "not_configured"}
    import psycopg

    with psycopg.connect(dsn, connect_timeout=2, autocommit=True) as conn:
        conn.execute("SET statement_timeout = '750ms'")
        exists = conn.execute(
            "SELECT to_regclass('dylan_accounts.people') IS NOT NULL, "
            "to_regclass('dylan_accounts.settings') IS NOT NULL").fetchone()
        if not (exists and exists[0] and exists[1]):
            return {"status": "unknown", "reason": "missing_data"}
        row = conn.execute(
            "SELECT (SELECT count(*) FROM dylan_accounts.people), "
            "(SELECT count(*) FROM dylan_accounts.people WHERE disabled_at IS NOT NULL), "
            "(SELECT issuing FROM dylan_accounts.settings WHERE version = 1)").fetchone()
    if row is None or row[2] is None:
        return {"status": "unknown", "reason": "missing_data"}
    return {"status": "ok", "people": int(row[0]), "disabled": int(row[1]), "issuing": bool(row[2])}


MAC_AI_SAMPLE_PATH = "/internal/v1/admin/mac-ai-sample"
MAC_AI_SAMPLE_TTL = 90


def mac_ai_sample(data):
    """Return only the public summary fields from a Mac AI health response."""
    if not isinstance(data, dict):
        raise ValueError("invalid health summary")
    state = data.get("state")
    if state not in ("ready", "loading", "error"):
        raise ValueError("invalid model state")
    result = {"status": "ok" if state == "ready" else "degraded", "model_state": state}
    busy = data.get("busy")
    if type(busy) is bool:
        result["busy"] = busy
    queue = data.get("queue")
    if type(queue) is int and queue >= 0:
        result["queue"] = queue
    return result


class MacAISample:
    def __init__(self):
        self.lock = threading.Lock()
        self.latest = None

    def publish(self, payload):
        sample = mac_ai_sample(payload)
        with self.lock:
            self.latest = (time.monotonic(), sample)

    def read(self):
        with self.lock:
            latest = self.latest
        if latest is None:
            return {"status": "unknown", "reason": "waiting_for_sample"}
        received, sample = latest
        if time.monotonic() - received >= MAC_AI_SAMPLE_TTL:
            return {"status": "unknown", "reason": "stale_sample"}
        return sample


def mac_ai_status(port, credential_file):
    if not port or not credential_file:
        return {"status": "unknown", "reason": "not_configured"}
    try:
        port = int(port)
        if not 1 <= port <= 65535:
            raise ValueError
    except ValueError:
        return {"status": "unknown", "reason": "invalid_data"}

    with Path(credential_file).open(encoding="ascii") as stream:
        token = stream.read(4097).strip()
    if not token or len(token) > 4096 or not token.isprintable() or any(ch.isspace() for ch in token):
        return {"status": "unknown", "reason": "invalid_data"}

    conn = HTTPConnection("127.0.0.1", port, timeout=1)
    try:
        conn.request("GET", "/v1/health", headers={"Authorization": "Bearer " + token})
        with conn.getresponse() as response:
            if response.status in (401, 403):
                return {"status": "unknown", "reason": "upstream_auth"}
            if response.status != 200:
                return {"status": "unknown", "reason": "probe_failed"}
            body = response.read(16385)
    finally:
        conn.close()

    try:
        if len(body) > 16384:
            raise ValueError
        data = json.loads(body)
        if not isinstance(data, dict):
            raise ValueError
    except (ValueError, UnicodeError):
        return {"status": "unknown", "reason": "invalid_data"}

    if data.get("ok") is not True or data.get("jobs") is not True or data.get("ai_enabled") is False:
        return {"status": "unknown", "reason": "unexpected_service"}
    try:
        return mac_ai_sample(data)
    except ValueError:
        return {"status": "unknown", "reason": "missing_data"}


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
