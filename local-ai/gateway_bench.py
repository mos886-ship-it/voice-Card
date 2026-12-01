"""Measure SSE latency and TCP reuse against the isolated coordinator."""

import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from http.client import HTTPConnection, HTTPException, HTTPSConnection
import json
import math
import os
import threading
import time
from urllib.parse import urlsplit

from load_test import percentile

SAMPLES = ("請問最近的車站怎麼走？", "我們明天下午三點開會，請準備產品測試結果。")


def exercise(args, url, token):
    base = HTTPSConnection if url.scheme == "https" else HTTPConnection

    class Connection(base):
        connects = 0

        def connect(self):
            self.connects += 1
            super().connect()

    bodies = [json.dumps({
        "messages": [{"role": "system", "content": "Translate from zh-TW to en. Return only the translation."},
                     {"role": "user", "content": text}],
        "stream": True, "temperature": 0, "max_tokens": 128,
    }).encode() for text in SAMPLES]
    headers = {"Authorization": "Bearer " + token, "Content-Type": "application/json"}
    if args.close:
        headers["Connection"] = "close"
    ready = threading.Event()
    schedule = {}

    def run(user):
        connection = Connection(url.hostname, url.port, timeout=args.timeout)
        rows = []
        ready.wait()
        next_send = schedule["start"]
        if args.period:
            next_send += user * args.period / args.users
        try:
            while next_send < schedule["end"]:
                delay = next_send - time.monotonic()
                if delay > 0:
                    time.sleep(delay)
                started = time.monotonic()
                if started >= schedule["end"]:
                    break
                first, reason = None, ""
                try:
                    connection.request("POST", "/v1/chat/completions", bodies[user % len(bodies)], headers)
                    with connection.getresponse() as response:
                        status = str(response.status)
                        if response.status == 200:
                            route = response.getheader("X-Dylan-Chat-Route")
                            done = False
                            finished = False
                            for line in response:
                                if not line.startswith(b"data:"):
                                    continue
                                payload = line[5:].strip()
                                if payload == b"[DONE]":
                                    done = True
                                    continue
                                for choice in json.loads(payload).get("choices", ()):
                                    delta = choice.get("delta")
                                    content = delta.get("content") if isinstance(delta, dict) else delta
                                    if content and first is None:
                                        first = time.monotonic() - started
                                    finished |= choice.get("finish_reason") == "stop"
                            if route != "worker" or not done or not finished or first is None:
                                status = "invalid_stream_or_route"
                        else:
                            payload = response.read()
                            if response.status == 429:
                                reason = json.loads(payload).get("error", {}).get("code") or "unspecified"
                except (OSError, HTTPException, ValueError, AttributeError) as error:
                    status = type(error).__name__
                    connection.close()
                finally:
                    if args.close:
                        connection.close()
                ended = time.monotonic()
                rows.append((status, ended - started, first, reason))
                next_send = next_send + args.period if args.period else ended + 1
        finally:
            connection.close()
        return rows, connection.connects

    with ThreadPoolExecutor(max_workers=args.users) as pool:
        pending = [pool.submit(run, user) for user in range(args.users)]
        schedule["start"] = time.monotonic()
        schedule["end"] = schedule["start"] + args.duration
        ready.set()
        outcomes = [future.result() for future in pending]
    rows = [row for samples, _ in outcomes for row in samples]
    success = [row for row in rows if row[0] == "200"]
    rejected = [row for row in rows if row[0] == "429"]
    elapsed = time.monotonic() - schedule["start"]
    return {
        "users": args.users, "sent": len(rows), "worker_done": len(success),
        "status": dict(Counter(row[0] for row in rows)),
        "reject_reasons": dict(Counter(row[3] for row in rejected)),
        "tcp_connect_attempts": sum(connects for _, connects in outcomes),
        "success_per_min": round(len(success) * 60 / elapsed, 1),
        "complete_p95_s": percentile([row[1] for row in success], .95),
        "first_p95_s": percentile([row[2] for row in success], .95),
        "reject_p95_s": percentile([row[1] for row in rejected], .95),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--users", type=int, default=500)
    parser.add_argument("--period", type=float, default=40, help="每人固定發送週期，0 為回覆後等一秒")
    parser.add_argument("--duration", type=float, default=60)
    parser.add_argument("--timeout", type=float, default=12)
    parser.add_argument("--close", action="store_true", help="每次請求後關閉連線，供對照")
    args = parser.parse_args()
    url = urlsplit(os.environ.get("DYLAN_TEST_URL", ""))
    token = os.environ.get("DYLAN_TEST_TOKEN")
    if (url.scheme not in ("http", "https") or not url.hostname or url.username is not None
            or url.query or url.fragment or url.path not in ("", "/") or not token):
        parser.error("請設定隔離 DYLAN_TEST_URL 和 DYLAN_TEST_TOKEN")
    if (not 1 <= args.users <= 500 or not all(math.isfinite(n) for n in (args.period, args.duration, args.timeout))
            or args.period < 0 or args.duration <= 0 or args.timeout <= 0):
        parser.error("使用者上限 500，時間參數須為有限數")
    print(json.dumps(exercise(args, url, token), ensure_ascii=False))


if __name__ == "__main__":
    main()
