"""Read the private S1 summary and local Linux service/resource status."""

from datetime import datetime
from http.client import HTTPConnection, HTTPException
import json
import os
from pathlib import Path
import shutil
import subprocess

SUMMARY_PORT = 48770
AI_PORT = 48768

UNITS = {
    "nginx": "nginx.service",
    "tls_gateway": "dylan-s1-chat-tls-gateway.service",
    "ingress": "dylan-s1-ingress.service",
    "non_ai": "dylan-s1-non-ai-system.service",
    "postgresql": "postgresql@18-main.service",
    "redis": "redis-server.service",
    "kafka": "kafka.service",
    "turn": "dylan-s1-turn.service",
    "renewal": "certbot.timer",
    "account_admin": "dylan-s1-account-admin.service",
    "backup_job": "dylan-s1-backup.service",
    "backup_timer": "dylan-s1-backup.timer",
}

REASONS = {
    "not_configured": "尚未設定",
    "waiting_for_sample": "等待 Mac 回報",
    "stale_sample": "Mac 回報已逾時",
    "missing_data": "尚無紀錄",
    "timeout": "查詢逾時",
    "upstream_auth": "上游驗證失敗",
    "probe_failed": "無法取得狀態",
    "unit_not_active": "服務未運行",
    "link_unreachable": "私有通道未連通",
    "unexpected_response": "私有端點回應異常",
    "unsupported_version": "狀態版本不支援",
    "invalid_data": "狀態資料格式有誤",
    "backup_failed": "最近一次備份失敗",
}


def get(port, path, *, read_body=False):
    connection = HTTPConnection("127.0.0.1", port, timeout=2)
    try:
        # The production Python backends do not support HEAD.
        connection.request("GET", path)
        with connection.getresponse() as response:
            return response.status, response.read(65537) if read_body else b""
    finally:
        connection.close()


def read_summary():
    status, body = get(SUMMARY_PORT, "/internal/v1/admin/local-summary", read_body=True)
    if status != 200 or len(body) > 65536:
        raise ValueError("管理摘要無法讀取")
    result = json.loads(body)
    if not isinstance(result, dict) or type(result.get("schema_version")) is not int or result["schema_version"] != 1:
        raise ValueError("管理摘要版本不支援")
    services = result.get("services")
    if not isinstance(services, dict):
        raise ValueError("管理摘要缺少服務資料")
    return {key: value for key, value in services.items() if isinstance(value, dict)}


def read_units():
    result = subprocess.run(
        ["systemctl", "show", "--property=Id,LoadState,ActiveState,SubState,UnitFileState,Result,ExecMainStatus,ExecMainExitTimestamp", *UNITS.values()],
        capture_output=True, text=True, timeout=2,
    )
    # systemctl may return a nonzero exit code if one unit has not been installed.
    units = {}
    for section in result.stdout.split("\n\n"):
        fields = dict(line.split("=", 1) for line in section.splitlines() if "=" in line)
        if "Id" in fields:
            units[fields["Id"]] = fields
    return units


def unit_entry(fields):
    state = fields.get("ActiveState")
    if state == "active":
        return {"status": "ok", "detail": "systemd 服務運行中"}
    if fields.get("LoadState") == "not-found":
        return {"status": "unknown", "detail": "尚未安裝服務"}
    if state in {"inactive", "failed", "activating", "deactivating", "reloading", "maintenance"}:
        return {"status": "degraded", "detail": "systemd 服務未就緒"}
    return {"status": "unknown", "detail": "無法取得 systemd 狀態"}


def backup_job_entry(fields):
    if fields.get("ActiveState") in {"activating", "active"}:
        return {"status": "unknown", "detail": "備份進行中"}
    finished = fields.get("ExecMainExitTimestamp")
    if fields.get("LoadState") != "loaded" or not finished or finished == "n/a":
        return {"status": "unknown", "detail": "尚未讀到備份執行結果"}
    result = fields.get("Result")
    status = "ok" if result == "success" and fields.get("ExecMainStatus") == "0" else "degraded"
    return {"status": status, "detail": f"systemd 備份完成時間 {finished}"}


def read_ai_link():
    code, _ = get(AI_PORT, "/v1/health")
    if code in (200, 401):
        return {"status": "ok", "detail": "私有 AI HTTP 可達"}
    return {"status": "degraded", "detail": "私有 AI HTTP 回應異常"}


def read_resources():
    rows = {}
    try:
        mem = {}
        for line in Path("/proc/meminfo").read_text().splitlines():
            if line.startswith(("MemTotal:", "MemAvailable:")):
                key, amount = line.split()[:2]
                mem[key.rstrip(":")] = int(amount) * 1024
        total = mem["MemTotal"]
        if total > 0:
            rows["memory"] = (min(total, max(0, total - mem["MemAvailable"])), total)
    except (OSError, ValueError, KeyError):
        pass
    for key, location in (("root", "/"), ("ssd", "/mnt/ssd"), ("hdd", "/mnt/hdd")):
        try:
            if key != "root" and not os.path.ismount(location):
                continue
            disk = shutil.disk_usage(location)
            rows[key] = (disk.used, disk.total)
        except OSError:
            pass
    try:
        rows["uptime"] = int(float(Path("/proc/uptime").read_text().split()[0]))
        rows["load"] = os.getloadavg()[0]
    except (OSError, ValueError, IndexError):
        pass
    return rows


def snapshot():
    errors = []
    try:
        summary = read_summary()
        summary_ok = True
    except (OSError, HTTPException, ValueError) as exc:
        summary = {}
        summary_ok = False
        errors.append(str(exc) if type(exc) is ValueError else "無法讀取 S1 管理摘要")

    try:
        units = read_units()
    except (OSError, subprocess.TimeoutExpired):
        units = {}
        errors.append("無法讀取 systemd 服務狀態")

    entries = {key: unit_entry(units.get(unit, {})) for key, unit in UNITS.items()}
    for key in ("non_ai", "postgresql", "turn", "push", "backup", "mac_ai", "accounts", "account_admin", "gateway"):
        if key in summary:
            entries[key] = summary[key]
    backup_job = backup_job_entry(units.get(UNITS["backup_job"], {}))
    entries["backup_job"] = backup_job
    if backup_job["status"] != "unknown" and entries.get("backup", {}).get("status") not in {"ok", "degraded"}:
        entries["backup"] = {**backup_job, "detail": backup_job["detail"] + " · 摘要標記無法讀取"}
    try:
        entries["mac_ai_link"] = read_ai_link()
    except (OSError, HTTPException):
        entries["mac_ai_link"] = {"status": "degraded", "detail": "尚未取得私有 AI HTTP 回應"}
    entries["mac_stun"] = {"status": "unprobed"}
    return {
        "checked_at": datetime.now().astimezone(),
        "summary_ok": summary_ok, "errors": errors, "units": units,
        "resources": read_resources(), "entries": entries,
    }
