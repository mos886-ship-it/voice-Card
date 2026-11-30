"""Check transcripts and routing on an isolated Dylan coordinator."""

import argparse
import getpass
import io
import json
import os
from pathlib import Path
import re
from queue import Empty, Queue
import subprocess
import sys
import threading
import time
import unicodedata
from urllib.parse import urlsplit
import warnings
import wave

from load_test import Client, TestFailure
from worker import READY_LINE


def normalize(text):
    return "".join(char for char in unicodedata.normalize("NFKC", text).casefold() if char.isalnum())


def distance(reference, actual):
    previous = list(range(len(actual) + 1))
    for index, expected in enumerate(reference, 1):
        row = [index]
        for column, received in enumerate(actual, 1):
            row.append(min(row[-1] + 1, previous[column] + 1,
                           previous[column - 1] + (expected != received)))
        previous = row
    return previous[-1]


def read_cases(manifest):
    cases = json.loads(manifest.read_text(encoding="utf-8"))
    if not isinstance(cases, list) or not cases:
        raise ValueError("測試句組需至少有一筆")
    seen = set()
    for case in cases:
        name, expected = case["id"], case["text"]
        if not re.fullmatch(r"[A-Za-z0-9_-]{1,60}", name) or name in seen:
            raise ValueError("樣本 ID 格式不符或重複")
        if not normalize(expected):
            raise ValueError("逐字稿不可為空")
        seen.add(name)
        path = (manifest.parent / case["wav"]).resolve()
        if not path.is_relative_to(manifest.parent.resolve()):
            raise ValueError("音檔須位於句組資料夾中")
        if not 44 < path.stat().st_size <= 30 * 16000 * 2 + 4096:
            raise ValueError("音檔大小超出範圍")
        data = path.read_bytes()
        with wave.open(io.BytesIO(data), "rb") as sample:
            frames = sample.getnframes()
            if ((sample.getnchannels(), sample.getsampwidth(), sample.getframerate()) != (1, 2, 16000)
                    or not 0 < frames <= 30 * 16000 or len(sample.readframes(frames)) != frames * 2):
                raise ValueError("音檔須為完整的 16 kHz 單聲道 16-bit PCM WAV")
        yield name, expected, data


def run(client, cases, route):
    rows = []
    for name, expected, data in cases:
        start = time.monotonic()
        try:
            with client.open("POST", "/v1/asr", data, binary=True) as response:
                actual_route = response.headers.get("X-Dylan-ASR-Route")
                actual = json.load(response)["text"]
            if not isinstance(actual, str):
                raise ValueError
            error = None
        except (OSError, TestFailure, ValueError, KeyError):
            actual_route = actual = None
            error = "辨識請求失敗"
        reference = normalize(expected)
        rows.append(dict(id=name, route=actual_route, elapsed_ms=round((time.monotonic() - start) * 1000),
                         expected=expected, actual=actual, reference_chars=len(reference),
                         edits=None if actual is None else distance(reference, normalize(actual)),
                         error=error))
    routed = [row for row in rows if row["route"] == route and row["edits"] is not None]
    return dict(expected_route=route, samples=rows, route_passed=len(routed), total=len(rows),
                cer=sum(row["edits"] for row in routed) / sum(row["reference_chars"] for row in routed)
                if routed else None)


def cycle(client, cases, command, ready_timeout=90):
    baseline = run(client, cases, "local")
    report = {"baseline": baseline, "worker": None, "fallback": None, "error": None}
    if baseline["route_passed"] != baseline["total"]:
        report["error"] = "總機單機路徑未通過"
        return report

    signals = Queue(maxsize=2)
    worker_env = {**os.environ, "PYTHONIOENCODING": "utf-8"}
    worker_env.pop("DYLAN_TEST_TOKEN", None)
    with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          text=True, encoding="utf-8", errors="replace",
                          env=worker_env) as process:
        def read_until_exit():
            for line in process.stdout:
                if line.strip() == READY_LINE:
                    signals.put(True)
            signals.put(False)

        reader = threading.Thread(target=read_until_exit, daemon=True)
        reader.start()
        try:
            try:
                ready = signals.get(timeout=ready_timeout)
            except Empty:
                ready = False
            if not ready:
                report["error"] = "工作機未在驗收時限內就緒"
                return report
            report["worker"] = run(client, cases, "worker")
        finally:
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait(timeout=5)
            reader.join(timeout=5)

    if report["worker"]["route_passed"] != report["worker"]["total"]:
        report["error"] = "工作機路徑未通過"
        return report
    # Send immediately so the first request observes a recently disconnected worker.
    report["fallback"] = run(client, cases[:1], "local")
    if report["fallback"]["route_passed"] != 1:
        report["error"] = "停止工作機後總機未如預期接手"
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("route", choices=("local", "worker", "cycle"))
    parser.add_argument("output", type=Path)
    parser.add_argument("--isolated", action="store_true", help="確認目標是隔離總機")
    parser.add_argument("--worker-config", type=Path, help="cycle 模式使用的本機工作機設定")
    parser.add_argument("--cuda-bin", action="append", default=[])
    args = parser.parse_args()
    url = os.environ.get("DYLAN_TEST_URL", "")
    try:
        target = urlsplit(url)
        port = target.port
    except ValueError:
        parser.error("DYLAN_TEST_URL 格式不符")
    if (not args.isolated or target.scheme not in ("http", "https") or not target.hostname
            or not port or port == 8765 or target.username is not None
            or target.path not in ("", "/") or target.query or target.fragment):
        parser.error("請用 --isolated 並以 DYLAN_TEST_URL 指定使用獨立測試埠的隔離總機")
    if args.output.exists():
        parser.error("報告檔案已存在")
    if (args.route == "cycle") != (args.worker_config is not None):
        parser.error("cycle 模式需要 --worker-config")
    try:
        cases = list(read_cases(args.manifest))
        token = os.environ.get("DYLAN_TEST_TOKEN")
        if not token:
            with warnings.catch_warnings():
                warnings.simplefilter("error", getpass.GetPassWarning)
                token = getpass.getpass("隔離總機管理者存取碼：")
        if not token:
            raise ValueError
        client = Client(url, token, 30, use_proxy=False)
        if args.route == "cycle":
            config = json.loads(args.worker_config.read_text(encoding="utf-8"))
            host = config.get("host") if isinstance(config, dict) else None
            if not isinstance(host, str) or host.rstrip("/") != url.rstrip("/"):
                parser.error("工作機和驗收工具必須使用同一台隔離總機")
            command = [sys.executable, str(Path(__file__).with_name("worker.py")),
                       "--config", str(args.worker_config)]
            for directory in args.cuda_bin:
                command.extend(("--cuda-bin", directory))
            report = cycle(client, cases, command)
        else:
            report = run(client, cases, args.route)
        with args.output.open("x", encoding="utf-8") as stream:
            json.dump(report, stream, ensure_ascii=False, indent=2)
    except (OSError, ValueError, TypeError, KeyError, EOFError, wave.Error, getpass.GetPassWarning):
        parser.exit(1, "無法讀取句組、取得存取碼或寫入報告。\n")
    if args.route == "cycle":
        print(report["error"] or "總機單機、工作機派工及停止後回退均已通過。")
        return int(report["error"] is not None)
    print(f"派工路徑符合 {report['route_passed']}/{report['total']}，CER={report['cer']}")
    return int(report["route_passed"] != report["total"])


if __name__ == "__main__":
    sys.exit(main())
