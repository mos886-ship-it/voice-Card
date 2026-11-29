"""大D的主機負載測試。僅用 Python 標準函式庫，使用方式見 LOAD_TEST.md。"""
import argparse
import concurrent.futures
import csv
import html
import hashlib
import json
import math
import os
from pathlib import Path
import statistics
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid


class TestFailure(Exception):
    pass


class Client:
    def __init__(self, url, token, timeout):
        self.url = url.rstrip("/")
        self.token = token
        self.timeout = timeout
        # 不跟隨轉址，避免憑證被轉送至其他主機。
        class NoRedirect(urllib.request.HTTPRedirectHandler):
            def redirect_request(self, *args, **kwargs):
                return None
        self.opener = urllib.request.build_opener(NoRedirect)

    def open(self, method, path, body=None, token=None, binary=False):
        headers = {}
        if token is None:
            headers["Authorization"] = "Bearer " + self.token
        else:
            headers["X-Talk-Token"] = token
        if body is not None:
            headers["Content-Type"] = "audio/mp4" if binary else "application/json"
            if not binary:
                body = json.dumps(body).encode("utf-8")
        request = urllib.request.Request(self.url + path, data=body, headers=headers, method=method)
        try:
            return self.opener.open(request, timeout=self.timeout)
        except urllib.error.HTTPError as error:
            error.close()
            raise TestFailure("HTTP " + str(error.code)) from None
        except (OSError, urllib.error.URLError):
            raise TestFailure("連線失敗或逾時") from None

    def json(self, method, path, body=None, token=None, binary=False):
        with self.open(method, path, body, token, binary) as response:
            data = json.load(response)
        if not isinstance(data, dict) or data.get("error"):
            raise TestFailure("API 回傳錯誤")
        return data


class Recorder:
    def __init__(self):
        self.rows = []
        self.lock = threading.Lock()

    def add(self, mode, users, operation, elapsed, ok=True, error=""):
        with self.lock:
            self.rows.append(dict(mode=mode, users=users, operation=operation,
                                  seconds=elapsed, ok=ok, error=error))

    def measure(self, mode, users, operation, action):
        start = time.perf_counter()
        try:
            result = action()
        except Exception as error:
            # 不記錄伺服器回應、URL、憑證、翻譯文字。
            label = str(error) if isinstance(error, TestFailure) else type(error).__name__
            self.add(mode, users, operation, time.perf_counter() - start, False, label)
            raise
        self.add(mode, users, operation, time.perf_counter() - start)
        return result


def translate(client, args, recorder, users, text):
    start = time.perf_counter()
    body = {"messages": [
        {"role": "system", "content": f"Translate from {args.source} to {args.target}. Return only the translation."},
        {"role": "user", "content": text}], "stream": True,
        "temperature": 0, "max_tokens": args.max_tokens}
    first = None
    finished = False
    done = False
    with client.open("POST", "/v1/chat/completions", body) as response:
        for line in response:
            if time.perf_counter() - start > args.timeout:
                raise TestFailure("翻譯總時間逾時")
            if not line.startswith(b"data:"):
                continue
            payload = line[5:].strip()
            if payload == b"[DONE]":
                done = True
                break
            item = json.loads(payload)
            if item.get("error"):
                raise TestFailure("串流回傳錯誤")
            for choice in item.get("choices", []):
                if choice.get("delta", {}).get("content") and first is None:
                    first = time.perf_counter() - start
                reason = choice.get("finish_reason")
                if reason == "length":
                    raise TestFailure("翻譯達輸出長度上限")
                if reason == "stop":
                    finished = True
    if first is None or not done or not finished:
        raise TestFailure("翻譯串流不完整或沒有文字")
    recorder.add("translation", users, "first_text", first)


def call(client, args, recorder, users, stop, audio):
    measure = lambda op, action: recorder.measure("call", users, op, action)
    owner = None
    try:
        owner = measure("create", lambda: client.json("POST", "/v1/talk",
                        {"name": "LoadTest", "lang": args.source}))
        path = "/v1/talk/" + urllib.parse.quote(owner["room"], safe="")
        members = [owner]
        for _ in range(args.members - 1):
            members.append(measure("join", lambda: client.json("POST", "/v1/talk/join",
                           {"room": owner["room"], "code": owner["code"],
                            "name": "LoadTest", "lang": args.target})))
        sequences = [client.json("GET", path + "?wait=0", token=m["token"])["seq"] for m in members]
        with concurrent.futures.ThreadPoolExecutor(max_workers=args.members - 1) as receivers:
            for index in range(args.messages):
                if stop.is_set():
                    break
                sender_index = index % len(members)
                sender = members[sender_index]
                line = uuid.uuid4().hex
                aid = None
                if audio:
                    aid = measure("audio_upload", lambda: client.json("POST", path + "/audio", audio,
                                  sender["token"], binary=True))["audio"]

                def receive(member_index, sent_at):
                    deadline = time.perf_counter() + args.timeout
                    while time.perf_counter() < deadline:
                        result = client.json("GET", path + f"?after={sequences[member_index]}&wait=1",
                                             token=members[member_index]["token"])
                        sequences[member_index] = result["seq"]
                        if any(m.get("line") == line for m in result["msgs"]):
                            return time.perf_counter() - sent_at
                        if result.get("ended"):
                            raise TestFailure("通話提早結束")
                    raise TestFailure("訊息送達逾時")

                sent_at = time.perf_counter()
                pending = [(i, receivers.submit(receive, i, sent_at)) for i in range(len(members)) if i != sender_index]
                measure("send", lambda: client.json("POST", path + "/msg",
                        {"line": line, "text": "Load test message", "lang": args.source,
                         "final": True, "audio": aid}, sender["token"]))
                for member_index, future in pending:
                    try:
                        elapsed = future.result()
                        recorder.add("call", users, "delivery", elapsed)
                    except Exception as error:
                        label = str(error) if isinstance(error, TestFailure) else type(error).__name__
                        recorder.add("call", users, "delivery", time.perf_counter() - sent_at, False, label)
                        raise
                    if aid:
                        def download():
                            with client.open("GET", path + "/audio/" + aid,
                                             token=members[member_index]["token"]) as response:
                                if response.read() != audio:
                                    raise TestFailure("原聲內容不一致")
                        measure("audio_download", download)
                stop.wait(args.interval)
    finally:
        if owner:
            measure("leave", lambda: client.json("DELETE", "/v1/talk/" + owner["room"], token=owner["token"]))


def percentile(values, fraction):
    ordered = sorted(values)
    return ordered[max(0, math.ceil(len(ordered) * fraction) - 1)] if ordered else None


def summarize(rows):
    groups = {}
    for row in rows:
        groups.setdefault((row["mode"], row["users"], row["operation"]), []).append(row)
    output = []
    for (mode, users, operation), items in groups.items():
        values = [r["seconds"] for r in items if r["ok"]]
        output.append(dict(mode=mode, users=users, operation=operation, count=len(items),
                           failed=sum(not r["ok"] for r in items),
                           p50=statistics.median(values) if values else None,
                           p95=percentile(values, .95), p99=percentile(values, .99)))
    return output


def report(directory, recorder, stages, args, interrupted):
    directory.mkdir(parents=True, exist_ok=False)
    summary = summarize(recorder.rows)
    metadata = dict(mode=args.mode, source=args.source, target=args.target, levels=args.levels,
                    requests=args.requests, members=args.members, messages=args.messages,
                    interval=args.interval, timeout=args.timeout, max_tokens=args.max_tokens,
                    duration=args.duration, warmup=args.warmup,
                    workload=args.workload, model=args.model,
                    audio_enabled=bool(args.audio), interrupted=interrupted,
                    generated_at=time.strftime("%Y-%m-%dT%H:%M:%S%z"))
    data = dict(settings=metadata, stages=stages, summary=summary, samples=recorder.rows)
    (directory / "results.json").write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
    with (directory / "samples.csv").open("w", newline="", encoding="utf-8-sig") as stream:
        writer = csv.DictWriter(stream, fieldnames=["mode", "users", "operation", "seconds", "ok", "error"])
        writer.writeheader()
        writer.writerows(recorder.rows)
    def cell(value):
        return html.escape(f"{value:.3f}" if isinstance(value, float) else str(value if value is not None else "—"))
    table = "".join("<tr>" + "".join("<td>" + cell(r[k]) + "</td>" for k in
                    ("mode", "users", "operation", "count", "failed", "p50", "p95", "p99")) + "</tr>" for r in summary)
    page = '''<!doctype html><html lang="zh-Hant"><meta charset="utf-8"><title>大D 負載測試</title>
<style>body{font:16px system-ui;max-width:1100px;margin:40px auto;padding:16px}table{border-collapse:collapse;width:100%}td,th{padding:10px;border-bottom:1px solid #ccc;text-align:left}pre{white-space:pre-wrap}</style>
<h1>大D 負載測試報告</h1><p>時間單位為秒，百分位僅統計成功樣本。少量樣本的 P99 僅供參考。</p>
<p>translation 使用主機 LLM 文字翻譯，包含網路與 GPU 等待。手機端語音辨識與翻譯、P2P 音訊品質及來電推播未測量。
call 的 users 是同時通話數，每通人數由 members 設定。delivery 包含發送與收件端輪詢時間。</p>
<table><tr><th>模式</th><th>並行數</th><th>操作</th><th>樣本</th><th>失敗</th><th>P50</th><th>P95</th><th>P99</th></tr>'''
    chart_rows = [r for r in summary if r["operation"] in ("complete", "delivery") and r["p95"] is not None]
    maximum = max((r["p95"] for r in chart_rows), default=1) or 1
    bars = "".join(f'<p>{cell(r["users"])} 並行 · {cell(r["operation"])} '
                   f'<meter min="0" max="{maximum}" value="{r["p95"]}" style="width:45%"></meter> '
                   f'{cell(r["p95"])} 秒</p>' for r in chart_rows)
    page += table + "</table><h2>P95 延遲隨負載變化</h2>" + bars
    page += "<h2>設定與各階段吞吐量</h2><pre>" + html.escape(json.dumps(
        dict(settings=metadata, stages=stages), ensure_ascii=False, indent=2)) + "</pre></html>"
    (directory / "report.html").write_text(page, encoding="utf-8")


def parser():
    p = argparse.ArgumentParser(description="大D 翻譯／通話負載測試（Python 3.9+）")
    p.add_argument("mode", choices=["translation", "call"])
    p.add_argument("--url", default=os.environ.get("DYLAN_TEST_URL"))
    p.add_argument("--token-env", default="DYLAN_TEST_TOKEN")
    p.add_argument("--levels", default="1,2,5", help="逐級並行使用者／通話數")
    p.add_argument("--requests", type=int, default=3, help="每個並行 worker 的翻譯次數／通話數")
    p.add_argument("--members", type=int, default=2, help="每通人數，2 到 6")
    p.add_argument("--messages", type=int, default=5, help="每通傳送幾句")
    p.add_argument("--interval", type=float, default=1, help="每句／每次翻譯之間等待秒數")
    p.add_argument("--timeout", type=float, default=120)
    p.add_argument("--duration", type=float, default=0, help="每級停止新增工作的秒數，0 表示僅以 requests 限制")
    p.add_argument("--warmup", type=int, default=1, help="翻譯暖機次數，不計入統計")
    p.add_argument("--max-tokens", type=int, default=512)
    p.add_argument("--source", default="zh-TW")
    p.add_argument("--target", default="en")
    p.add_argument("--samples", type=Path, help="UTF-8 文字檔，每行一句；未指定用內建短句")
    p.add_argument("--audio", type=Path, help="通話可選 m4a 片段，最多 400 KB")
    p.add_argument("--output", type=Path, default=Path("build/load-tests"))
    p.add_argument("--max-failure-rate", type=float, default=.2)
    return p


def main(argv=None):
    p = parser()
    args = p.parse_args(argv)
    try:
        args.levels = [int(v) for v in args.levels.split(",")]
    except ValueError:
        p.error("levels 必須是以逗號分隔的整數")
    if not args.levels or any(v < 1 or v > 100 for v in args.levels):
        p.error("並行數須為 1 到 100")
    if not 2 <= args.members <= 6 or min(args.requests, args.messages, args.max_tokens) < 1:
        p.error("人數須為 2 到 6，次數和 max-tokens 須大於零")
    if not math.isfinite(args.interval) or not math.isfinite(args.timeout) or args.interval < 0 or args.timeout <= 0:
        p.error("interval 須為非負有限數，timeout 須為正有限數")
    if not 0 <= args.max_failure_rate <= 1:
        p.error("失敗率須為 0 到 1")
    if not math.isfinite(args.duration) or args.duration < 0 or args.warmup < 0:
        p.error("duration 與 warmup 須為非負數")
    url = urllib.parse.urlsplit(args.url or "")
    if url.scheme not in ("http", "https") or not url.hostname or url.username or url.password or url.query or url.fragment:
        p.error("請透過 DYLAN_TEST_URL 或 --url 提供 http(s) 主機，勿在網址內放憑證")
    token = os.environ.get(args.token_env, "")
    if not token:
        p.error("請先設定指定的 token 環境變數")
    try:
        samples = [s.strip() for s in args.samples.read_text(encoding="utf-8").splitlines() if s.strip()] if args.samples else [
            "請問最近的車站怎麼走？", "我們明天下午三點開會，請準備產品測試結果。"]
        audio = args.audio.read_bytes() if args.audio else None
    except OSError:
        p.error("無法讀取測試樣本")
    if not samples or audio is not None and not 0 < len(audio) <= 400_000:
        p.error("樣本不可為空，音檔須為 1 到 400000 bytes")
    args.workload = dict(sample_count=len(samples), characters=[len(s) for s in samples],
                         samples_sha256=hashlib.sha256("\n".join(samples).encode()).hexdigest(),
                         audio_bytes=len(audio) if audio else 0)
    args.model = {}
    client, recorder, stop = Client(args.url, token, args.timeout), Recorder(), threading.Event()
    stages = []
    interrupted = False
    try:
        health = client.json("GET", "/v1/health")
        args.model = {key: health[key] for key in ("asr_id", "llm_id") if key in health}
        for _ in range(args.warmup if args.mode == "translation" else 0):
            translate(client, args, Recorder(), 1, samples[0])
        for users in args.levels:
            print(f"開始 {args.mode}，並行 {users}", flush=True)
            start = time.perf_counter()
            offset = len(recorder.rows)
            stage_deadline = start + args.duration if args.duration else None
            monitor_stop = threading.Event()

            def monitor():
                while not monitor_stop.is_set():
                    try:
                        recorder.measure(args.mode, users, "health", lambda: client.json("GET", "/v1/health"))
                    except Exception:
                        pass
                    monitor_stop.wait(2)

            monitor_thread = threading.Thread(target=monitor, daemon=True)
            monitor_thread.start()

            def worker(number):
                for attempt in range(args.requests):
                    if stop.is_set() or stage_deadline is not None and time.perf_counter() >= stage_deadline:
                        return
                    try:
                        if args.mode == "translation":
                            recorder.measure(args.mode, users, "complete", lambda: translate(
                                client, args, recorder, users, samples[(number + attempt) % len(samples)]))
                        else:
                            recorder.measure(args.mode, users, "session", lambda: call(
                                client, args, recorder, users, stop, audio))
                    except Exception:
                        pass  # measure 已記錄，繼續收集本階段失敗率。
                    stop.wait(args.interval)

            pool = concurrent.futures.ThreadPoolExecutor(max_workers=users)
            try:
                futures = [pool.submit(worker, n) for n in range(users)]
                for future in futures:
                    future.result()
            except KeyboardInterrupt:
                stop.set()
                raise
            finally:
                pool.shutdown(wait=True)
                monitor_stop.set()
                monitor_thread.join()
            elapsed = time.perf_counter() - start
            operation = "complete" if args.mode == "translation" else "session"
            completed = [r for r in recorder.rows[offset:] if r["operation"] == operation]
            failed = sum(not r["ok"] for r in completed)
            stages.append(dict(users=users, seconds=elapsed, completed=len(completed), failed=failed,
                               successful_per_minute=60 * (len(completed) - failed) / elapsed))
            print(f"完成 {len(completed)}，失敗 {failed}，耗時 {elapsed:.1f} 秒", flush=True)
            if failed / max(1, len(completed)) > args.max_failure_rate:
                print("超過失敗率門檻，停止升壓。", flush=True)
                break
    except KeyboardInterrupt:
        interrupted = True
        stop.set()
    except Exception as error:
        label = str(error) if isinstance(error, TestFailure) else type(error).__name__
        recorder.add(args.mode, 0, "preflight", 0, False, label)
    directory = args.output / (time.strftime("%Y%m%d-%H%M%S") + "-" + uuid.uuid4().hex[:8])
    report(directory, recorder, stages, args, interrupted)
    print("報告已產生於 " + str(directory / "report.html"))
    return 1 if interrupted or any(not r["ok"] for r in recorder.rows) else 0


if __name__ == "__main__":
    raise SystemExit(main())
