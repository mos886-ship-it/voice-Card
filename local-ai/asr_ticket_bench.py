"""Measure an isolated burst against the persistent quick ASR endpoint."""

import argparse
from concurrent.futures import ThreadPoolExecutor
import json
import math
import os
from pathlib import Path
import time
from urllib.parse import urlsplit

from load_test import Client, TestFailure, percentile
from worker_asr_check import distance, normalize, read_cases


def burst(client, cases, count, timeout):
    started = time.monotonic()
    deadline = started + timeout

    def submit(index):
        _, expected, audio = cases[index % len(cases)]
        request_start = time.monotonic()
        with client.open("POST", "/v1/asr/jobs", audio, binary=True) as response:
            ticket = json.load(response)
            if response.status != 202 or not ticket.get("id"):
                raise TestFailure("辨識工作未受理")
        return ticket["id"], normalize(expected), time.monotonic() - request_start

    with ThreadPoolExecutor(max_workers=count) as pool:
        tickets = list(pool.map(submit, range(count)))
    pending = {jid: expected for jid, expected, _ in tickets}
    if len(pending) != count:
        raise TestFailure("工作編號重複")
    succeeded, edits, chars, failed = [], 0, 0, 0
    while pending and time.monotonic() < deadline:
        for jid, expected in list(pending.items()):
            with client.open("GET", "/v1/asr/jobs/" + jid) as response:
                result = json.load(response)
            if result["state"] == "done":
                if result.get("id") != jid or not result.get("purged"):
                    raise TestFailure("結果未對應原工作或輸入尚未清理")
                succeeded.append(time.monotonic() - started)
                edits += distance(expected, normalize(result["text"]))
                chars += len(expected)
                del pending[jid]
            elif result["state"] in ("error", "cancelled", "expired"):
                failed += 1
                del pending[jid]
        if pending:
            time.sleep(.1)
    return {"submitted": count, "done": len(succeeded), "failed": failed, "pending": len(pending),
            "accept_p95_ms": round(percentile([latency for _, _, latency in tickets], .95) * 1000),
            "observed_done_p95_ms": round(percentile(succeeded, .95) * 1000) if succeeded else None,
            "observed_drain_ms": round((time.monotonic() - started) * 1000),
            "cer": edits / chars if chars else None, "distinct_samples": min(count, len(cases))}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cases", type=Path, required=True, help="worker_asr_check.py 句組 JSON")
    parser.add_argument("--count", type=int, default=20)
    parser.add_argument("--timeout", type=float, default=60)
    args = parser.parse_args()
    url = urlsplit(os.environ.get("DYLAN_TEST_URL", ""))
    token = os.environ.get("DYLAN_TEST_TOKEN")
    if (url.scheme not in ("http", "https") or not url.hostname or url.username is not None
            or url.query or url.fragment or url.path not in ("", "/") or not token):
        parser.error("請在環境變數設定隔離 DYLAN_TEST_URL 與 DYLAN_TEST_TOKEN")
    if not 1 <= args.count <= 20 or not math.isfinite(args.timeout) or args.timeout <= 0:
        parser.error("count 須為 1–20，timeout 須為正的有限值")
    try:
        cases = list(read_cases(args.cases))
        result = burst(Client(url.geturl(), token, min(5, args.timeout), use_proxy=False),
                       cases, args.count, args.timeout)
    except (KeyError, ValueError, OSError, TestFailure) as error:
        parser.exit(1, f"隔離測試失敗（{type(error).__name__}）。\n")
    print(json.dumps(result, ensure_ascii=False))
    return int(result["done"] != args.count)


if __name__ == "__main__":
    raise SystemExit(main())
