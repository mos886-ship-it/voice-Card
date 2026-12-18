#!/usr/bin/python3
"""systemd OnFailure 告警（dylan-s1-alert@<unit>.service 呼叫）。

- 寫 /var/lib/dylan-s1/alerts.jsonl（0600，一行一筆：at/unit/state/result/exit/message）
- 同時印到 journal（systemd 會收）
- 可選 webhook：環境變數 DYLAN_ALERT_WEBHOOK，或 /etc/dylan-s1/alert.env 裡 WEBHOOK=...
  POST {"text": "..."}（Slack/Discord/generic 都吃文字）；失敗只記 journal，不遞迴告警。
不收集任何憑證／聊天內容；只 unit 狀態欄位。
"""
import datetime
import json
import os
import subprocess
import sys
import urllib.request

ALERTS_LOG = os.environ.get("DYLAN_ALERTS_LOG", "/var/lib/dylan-s1/alerts.jsonl")
ALERT_ENV = os.environ.get("DYLAN_ALERT_ENV", "/etc/dylan-s1/alert.env")


def unit_props(unit):
    props = "ActiveState,Result,ExecMainStatus,SubState"
    try:
        out = subprocess.run(["systemctl", "show", f"--property={props}", "--value", unit],
                             capture_output=True, text=True, timeout=5).stdout
        values = out.splitlines()
        return {"state": values[0].strip() if len(values) > 0 else "",
                "result": values[1].strip() if len(values) > 1 else "",
                "exit": values[2].strip() if len(values) > 2 else "",
                "sub": values[3].strip() if len(values) > 3 else ""}
    except Exception as e:  # noqa: BLE001
        return {"state": "", "result": "", "exit": "", "sub": "", "error": type(e).__name__}


def webhook_url():
    url = os.environ.get("DYLAN_ALERT_WEBHOOK", "").strip()
    if url:
        return url
    try:
        with open(ALERT_ENV, encoding="utf-8") as f:
            for line in f:
                line = line.strip()
                if line.startswith("WEBHOOK="):
                    return line.split("=", 1)[1].strip().strip('"').strip("'")
    except OSError:
        pass
    return ""


def build_record(unit):
    info = unit_props(unit)
    now = datetime.datetime.now(datetime.timezone.utc).isoformat(timespec="seconds")
    message = (f"[S1 告警] {unit} 失敗：state={info.get('state')} result={info.get('result')} "
               f"exit={info.get('exit')} sub={info.get('sub')}（{now}）")
    return {"at": now, "unit": unit, "state": info.get("state", ""), "result": info.get("result", ""),
            "exit": info.get("exit", ""), "message": message}


def append_record(record, path=None):
    path = path or ALERTS_LOG
    os.makedirs(os.path.dirname(path), exist_ok=True)
    line = json.dumps(record, ensure_ascii=False) + "\n"
    with open(path, "a", encoding="utf-8") as f:
        f.write(line)
    try:
        os.chmod(path, 0o600)
    except OSError:
        pass


def send_webhook(message, url):
    if not url:
        return False
    try:
        data = json.dumps({"text": message}).encode("utf-8")
        req = urllib.request.Request(url, data=data, method="POST",
                                     headers={"Content-Type": "application/json"})
        with urllib.request.urlopen(req, timeout=5) as resp:
            return 200 <= resp.status < 300
    except Exception as e:  # noqa: BLE001
        print("webhook 失敗：" + type(e).__name__, file=sys.stderr)
        return False


def main(argv=None):
    argv = sys.argv[1:] if argv is None else argv
    unit = argv[0] if argv else "unknown"
    if not unit.endswith((".service", ".timer", ".socket", ".target")):
        unit += ".service"           # OnFailure 的 %i 不帶 type 後綴
    record = build_record(unit)
    try:
        append_record(record)
    except OSError as e:
        print("alerts log 寫不進去：" + type(e).__name__, file=sys.stderr)
    print(record["message"])
    url = webhook_url()
    if url and "不發送" not in url and not url.startswith("file://"):
        send_webhook(record["message"], url)
    return 0


if __name__ == "__main__":
    sys.exit(main())
