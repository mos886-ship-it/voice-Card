"""Benchmark one OpenAI-compatible translation engine on Ubuntu loopback."""

import argparse
from concurrent.futures import ThreadPoolExecutor
import math
import os
from pathlib import Path
import subprocess
import threading
import time
from urllib.parse import urlsplit

from load_test import Client, Recorder, TestFailure, percentile, translate


def gpu_memory(gpu):
    result = subprocess.run(
        ["nvidia-smi", "-i", gpu, "--query-gpu=memory.used",
         "--format=csv,noheader,nounits"],
        capture_output=True, text=True, check=True, timeout=3,
    )
    return int(result.stdout.strip())


def benchmark(client, args, samples, users):
    recorder = Recorder()
    memory = [gpu_memory(args.gpu)]
    stop = threading.Event()

    def sample_gpu():
        while not stop.wait(.25):
            try:
                memory.append(gpu_memory(args.gpu))
            except (OSError, ValueError, subprocess.SubprocessError):
                memory.append(None)

    sampler = threading.Thread(target=sample_gpu)
    sampler.start()
    try:
        with ThreadPoolExecutor(max_workers=users) as pool:
            started = time.monotonic()
            deadline = started + args.duration

            def send(user):
                index = user
                while time.monotonic() < deadline:
                    sample = samples[index % len(samples)]
                    try:
                        recorder.measure("translation", users, "complete", lambda: translate(
                            client, args, recorder, users, sample, model=args.model,
                        ))
                    except Exception:
                        pass  # Recorder records the failure without logging response data.
                    index += 1

            list(pool.map(send, range(users)))
        elapsed = time.monotonic() - started
        memory.append(gpu_memory(args.gpu))
    finally:
        stop.set()
        sampler.join()
    completed = [row for row in recorder.rows if row["operation"] == "complete"]
    successful = [row["seconds"] for row in completed if row["ok"]]
    first = [row["seconds"] for row in recorder.rows if row["operation"] == "first_text"]
    rejected = sum(row["error"] == "HTTP 429" for row in completed)
    peak = None if None in memory else max(memory)
    return (len(completed), len(successful), rejected, len(successful) * 60 / elapsed,
            percentile(first, .95), percentile(successful, .95), peak)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", required=True, help="引擎的本機根網址，不含 /v1")
    parser.add_argument("--model", required=True, help="引擎對外提供的模型名稱")
    parser.add_argument("--samples", required=True, type=Path, help="UTF-8，每行一句")
    parser.add_argument("--duration", type=float, default=60, help="每級發送秒數")
    parser.add_argument("--timeout", type=float, default=30)
    parser.add_argument("--max-tokens", type=int, default=128)
    parser.add_argument("--source", default="zh-TW")
    parser.add_argument("--target", default="en")
    parser.add_argument("--gpu", default="0", help="nvidia-smi GPU 索引或 UUID")
    args = parser.parse_args()
    url = urlsplit(args.url)
    if (url.scheme not in ("http", "https") or url.hostname not in ("127.0.0.1", "::1", "localhost")
            or url.username or url.password or url.path not in ("", "/") or url.query or url.fragment):
        parser.error("--url 須為回送位址的引擎根網址")
    if not all(math.isfinite(value) and value > 0 for value in (args.duration, args.timeout, args.max_tokens)):
        parser.error("duration、timeout、max-tokens 須為正數")
    args.require_route = None
    try:
        samples = [line.strip() for line in args.samples.read_text(encoding="utf-8").splitlines() if line.strip()]
        if not samples:
            parser.error("句組不得為空")
        client = Client(args.url.rstrip("/"), os.environ.get("DYLAN_ENGINE_TOKEN", "local"), args.timeout)
        translate(client, args, Recorder(), 1, samples[0], model=args.model)
        print("| 並行 | 成功／總數 | 429 | 成功句／分 | 首字 P95 (秒) | 整句 P95 (秒) | GPU 峰值 (MiB) |", flush=True)
        print("|---:|---:|---:|---:|---:|---:|---:|", flush=True)
        for users in (8, 16, 24, 32):
            total, ok, rejected, rate, first, complete, peak = benchmark(client, args, samples, users)
            metrics = ["—" if value is None else f"{value:.3f}" for value in (first, complete)]
            print(f"| {users} | {ok}/{total} | {rejected} | {rate:.1f} | "
                  f"{metrics[0]} | {metrics[1]} | {peak if peak is not None else '—'} |", flush=True)
    except (ValueError, OSError, subprocess.SubprocessError, TestFailure) as error:
        parser.exit(1, f"直測失敗（{type(error).__name__}）。\n")


if __name__ == "__main__":
    main()
