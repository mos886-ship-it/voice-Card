"""大D的主機負載測試。僅用 Python 標準函式庫，使用方式見 LOAD_TEST.md。"""
import argparse
import concurrent.futures
import csv
import html
import hashlib
import itertools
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
    def __init__(self, url, token, timeout, *, use_proxy=True):
        self.url = url.rstrip("/")
        self.token = token
        self.timeout = timeout
        # 不跟隨轉址，避免憑證被轉送至其他主機。
        class NoRedirect(urllib.request.HTTPRedirectHandler):
            def redirect_request(self, *args, **kwargs):
                return None
        handlers = [NoRedirect]
        if not use_proxy:
            handlers.append(urllib.request.ProxyHandler({}))
        self.opener = urllib.request.build_opener(*handlers)

    def open(self, method, path, body=None, token=None, binary=False):
        headers = {}
        if token is None:
            headers["Authorization"] = "Bearer " + self.token
        else:
            headers["X-Talk-Token"] = token
        if body is not None:
            headers["Content-Type"] = "application/json"
            if binary:
                headers["Content-Type"] = "audio/wav" if path == "/v1/asr" else "audio/mp4"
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
        self.active = {}
        self.peaks = {}
        self.memory_samples = []

    def enter(self, mode, users, operation):
        key = (mode, users, operation)
        with self.lock:
            self.active[key] = self.active.get(key, 0) + 1
            self.peaks[key] = max(self.peaks.get(key, 0), self.active[key])

    def exit(self, mode, users, operation):
        with self.lock:
            self.active[(mode, users, operation)] -= 1

    def add(self, mode, users, operation, elapsed, ok=True, error=""):
        with self.lock:
            self.rows.append(dict(mode=mode, users=users, operation=operation,
                                  seconds=elapsed, ok=ok, error=error))

    def measure(self, mode, users, operation, action):
        start = time.perf_counter()
        self.enter(mode, users, operation)
        try:
            result = action()
        except Exception as error:
            # 不記錄伺服器回應、URL、憑證、翻譯文字。
            label = str(error) if isinstance(error, TestFailure) else type(error).__name__
            self.add(mode, users, operation, time.perf_counter() - start, False, label)
            raise
        finally:
            self.exit(mode, users, operation)
        self.add(mode, users, operation, time.perf_counter() - start)
        return result


def translate(client, args, recorder, users, text, *, model=None):
    start = time.perf_counter()
    body = {"messages": [
        {"role": "system", "content": f"Translate from {args.source} to {args.target}. Return only the translation."},
        {"role": "user", "content": text}], "stream": True,
        "temperature": 0, "max_tokens": args.max_tokens}
    if model:
        body["model"] = model
    first = None
    finished = False
    done = False
    with client.open("POST", "/v1/chat/completions", body) as response:
        if args.require_route and response.headers.get("X-Dylan-Chat-Route") != args.require_route:
            raise TestFailure("翻譯處理路徑與預期不符")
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
                delta = choice.get("delta", {})
                # 已部署主機可能直接把文字放在 delta；舊版使用 content 物件。
                if isinstance(delta, str):
                    content = delta
                elif isinstance(delta, dict):
                    content = delta.get("content")
                else:
                    raise TestFailure("不支援的翻譯片段格式")
                if content and first is None:
                    first = time.perf_counter() - start
                reason = choice.get("finish_reason")
                if reason == "length":
                    raise TestFailure("翻譯達輸出長度上限")
                if reason == "stop":
                    finished = True
    if first is None or not done or not finished:
        raise TestFailure("翻譯串流不完整或沒有文字")
    recorder.add("translation", users, "first_text", first)


def call(client, args, recorder, users, stop, audio, until=None):
    measure = lambda op, action: recorder.measure("call", users, op, action)
    owner = None
    connected = False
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
        recorder.enter("call", users, "connected_call")
        connected = True
        with concurrent.futures.ThreadPoolExecutor(max_workers=args.members - 1) as receivers:
            rounds = itertools.count() if until is not None else range(args.messages)
            for index in rounds:
                if stop.is_set() or until is not None and time.perf_counter() >= until:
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
        if connected:
            recorder.exit("call", users, "connected_call")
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


def capacity_levels(args):
    """轉為既有引擎的並行數；通話容量以總人數輸入，整通測試。"""
    unit = args.members if args.mode == "call" else 1
    current = args.start_users or unit
    if current % unit or args.step_users % unit:
        raise ValueError("通話的起始人數與增量須為每通人數的整數倍")
    if current < unit or args.max_users < current:
        raise ValueError("最大人數須大於或等於起始人數")
    maximum = args.max_users // unit * unit
    levels = []
    while True:
        levels.append(current // unit)
        if current == maximum:
            return levels
        current = min(maximum, current + args.step_users if args.step_users else current * 2)


def assess_capacity(rows, users, args, peak, memory=None):
    primary = "session" if args.mode == "call" else "complete"
    latency_op = "delivery" if args.mode == "call" else "complete"
    completed = [r for r in rows if r["operation"] == primary]
    successful_latencies = [r["seconds"] for r in rows if r["operation"] == latency_op and r["ok"]]
    health = [r for r in rows if r["operation"] == "health"]
    failure_rate = sum(not r["ok"] for r in completed) / max(1, len(completed))
    p95 = percentile(successful_latencies, .95)
    health_p95 = percentile([r["seconds"] for r in health if r["ok"]], .95)
    reasons = []
    if failure_rate > args.max_failure_rate:
        reasons.append("完整操作失敗率超標")
    if p95 is not None and p95 > args.p95_limit:
        reasons.append("主要操作 P95 延遲超標")
    if any(not r["ok"] for r in health) or health_p95 is not None and health_p95 > args.health_p95_limit:
        reasons.append("健康 API 失敗或 P95 延遲超標")
    if memory:
        if memory["min_available_fraction"] is not None and memory["min_available_fraction"] < args.min_memory_headroom:
            reasons.append("全機記憶體餘裕低於設定門檻")
        if memory["swap_growth_bytes"] is not None and memory["swap_growth_bytes"] > args.max_swap_growth_mb * 1024**2:
            reasons.append("Swap 增長超過設定門檻")
        if memory.get("pressure_critical"):
            reasons.append("系統回報記憶體壓力 critical")
    status = "failed" if reasons else "passed"
    if not reasons and (len(completed) < users or len(successful_latencies) < args.min_samples or not health or peak < users):
        status = "inconclusive"
        reasons.append("樣本不足或未達目標並行數，請延長階段時間重測")
    if memory and status == "passed" and (memory["errors"] or memory["samples"] < 2 or
                                          memory["min_available_fraction"] is None or memory["peak_process_rss_bytes"] is None):
        status = "inconclusive"
        reasons.append("伺服器記憶體採樣不完整")
    return dict(status=status, reasons=reasons, failure_rate=failure_rate, latency_p95=p95,
                health_p95=health_p95, peak_concurrency=peak)


def capacity_conclusion(stages, args, interrupted):
    passed = [s for s in stages if s.get("capacity", {}).get("status") == "passed"]
    failed_stages = [s for s in stages if s.get("capacity", {}).get("status") == "failed"]
    failed = min(failed_stages, key=lambda s: s["concurrent_users"], default=None)
    largest = max((s["concurrent_users"] for s in passed), default=None)
    best = max(passed, key=lambda s: s["concurrent_users"], default={})
    if interrupted:
        status = "interrupted"
    elif any(s.get("capacity", {}).get("status") == "inconclusive" for s in stages) or not stages:
        status = "inconclusive"
    elif failed:
        status = "bounded" if largest is not None else "baseline_failed"
    else:
        status = "at_least"
    return dict(status=status, highest_passed_users=largest,
                highest_passed_successful_per_minute=best.get("successful_per_minute"),
                highest_passed_input_characters_per_minute=best.get("input_characters_per_minute"),
                highest_observed_successful_per_minute=max((s.get("successful_per_minute", 0) for s in stages), default=None),
                first_failed_users=failed["concurrent_users"] if failed else None,
                requested_max_users=args.max_users,
                note="通過級別為本次條件下已測下界；通過設定上限時仍未找到極限。峰值並行不代表全程維持，請留意測試端資源與網路瓶頸。" +
                     ("包含伺服器記憶體採樣與門檻。" if getattr(args, "server_pid", None) else "本次未採樣伺服器記憶體。"))


def check_health(client):
    data = client.json("GET", "/v1/health")
    if data.get("state", "ready") != "ready":
        raise TestFailure("模型尚未就緒")
    return data


def report(directory, recorder, stages, args, interrupted):
    directory.mkdir(parents=True, exist_ok=False)
    summary = summarize(recorder.rows)
    metadata = dict(mode=args.mode, source=args.source, target=args.target, levels=args.levels,
                    requests=args.requests, members=args.members, messages=args.messages,
                    interval=args.interval, timeout=args.timeout, max_tokens=args.max_tokens,
                    duration=args.duration, warmup=args.warmup,
                    cooldown=args.cooldown,
                    memory_sampling=bool(args.server_pid), memory_baseline_seconds=args.memory_baseline,
                    memory_recovery_seconds=args.memory_recovery,
                    min_memory_headroom=args.min_memory_headroom, max_swap_growth_mb=args.max_swap_growth_mb,
                    workload=args.workload, model=args.model, require_route=args.require_route,
                    server_label=args.label, capacity_mode=args.capacity,
                    thresholds=dict(p95_limit=args.p95_limit, health_p95_limit=args.health_p95_limit,
                                    max_failure_rate=args.max_failure_rate, min_samples=args.min_samples),
                    audio_enabled=bool(args.audio), interrupted=interrupted,
                    generated_at=time.strftime("%Y-%m-%dT%H:%M:%S%z"))
    data = dict(settings=metadata, stages=stages, summary=summary, samples=recorder.rows)
    if args.server_pid:
        import memory_probe
        data["memory_samples"] = recorder.memory_samples
        data["memory_summary"] = {phase: memory_probe.summarize([s for s in recorder.memory_samples if s["phase"] == phase])
                                  for phase in ("baseline", "load", "recovery")}
    if args.capacity:
        data["capacity"] = capacity_conclusion(stages, args, interrupted)
        if any(r["operation"] == "preflight" and not r["ok"] for r in recorder.rows):
            data["capacity"]["status"] = "inconclusive"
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
<p>translation 測主機 LLM 文字翻譯，asr 測主機台語短句辨識，兩者都包含網路與 GPU 等待。手機端語音辨識與翻譯、P2P 音訊品質及來電推播未測量。
call 的 users 是同時通話數，每通人數由 members 設定。delivery 包含發送與收件端輪詢時間。</p>
<table><tr><th>模式</th><th>並行數</th><th>操作</th><th>樣本</th><th>失敗</th><th>P50</th><th>P95</th><th>P99</th></tr>'''
    chart_rows = [r for r in summary if r["operation"] in ("complete", "delivery") and r["p95"] is not None]
    maximum = max((r["p95"] for r in chart_rows), default=1) or 1
    bars = "".join(f'<p>{cell(r["users"])} 並行 · {cell(r["operation"])} '
                   f'<meter min="0" max="{maximum}" value="{r["p95"]}" style="width:45%"></meter> '
                   f'{cell(r["p95"])} 秒</p>' for r in chart_rows)
    capacity_html = ""
    if args.capacity:
        conclusion = data["capacity"]
        names = dict(bounded="已找到通過與失敗級別", baseline_failed="起始負載即超標",
                     at_least="設定上限內全部通過，尚未找到極限", inconclusive="證據不足，請延長測試", interrupted="測試已中止")
        capacity_html = "<h2>同時使用人數</h2><p>" + names[conclusion["status"]] + "</p><p>最高通過 " + cell(
            conclusion["highest_passed_users"]) + " 人，第一個失敗級別 " + cell(conclusion["first_failed_users"]) + " 人。</p>"
        capacity_html += "<p>" + html.escape(conclusion["note"]) + "</p>"
        capacity_html += "<p>最高通過人數對應每分鐘成功 " + cell(conclusion["highest_passed_successful_per_minute"]) + " 次，輸入字數 " + cell(
            conclusion["highest_passed_input_characters_per_minute"]) + " 字／分鐘。</p>"
    page += table + "</table>" + capacity_html + "<h2>P95 延遲隨負載變化</h2>" + bars
    page += "<h2>設定與各階段吞吐量</h2><pre>" + html.escape(json.dumps(
        dict(settings=metadata, stages=stages), ensure_ascii=False, indent=2)) + "</pre></html>"
    if args.server_pid:
        page = page.replace("</html>", "<h2>伺服器記憶體</h2><p>由本機指定的服務程序採樣。RSS與全機占用不相加；未知欄位以null表示。</p><pre>" +
                            html.escape(json.dumps(data["memory_summary"], ensure_ascii=False, indent=2)) + "</pre></html>")
    (directory / "report.html").write_text(page, encoding="utf-8")


def parser():
    p = argparse.ArgumentParser(description="大D 翻譯／台語辨識／通話負載測試（Python 3.9+）")
    p.add_argument("mode", choices=["translation", "asr", "call"])
    p.add_argument("--url", default=os.environ.get("DYLAN_TEST_URL"))
    p.add_argument("--token-env", default="DYLAN_TEST_TOKEN")
    p.add_argument("--levels", default="1,2,5", help="逐級並行使用者／通話數")
    p.add_argument("--requests", type=int, default=3, help="每個並行 worker 的翻譯次數／通話數")
    p.add_argument("--members", type=int, default=2, help="每通人數，2 到 6")
    p.add_argument("--messages", type=int, default=5, help="每通傳送幾句")
    p.add_argument("--interval", type=float, default=1, help="每句／每次翻譯之間等待秒數")
    p.add_argument("--timeout", type=float)
    p.add_argument("--duration", type=float, default=0, help="每級停止新增工作的秒數，0 表示僅以 requests 限制")
    p.add_argument("--warmup", type=int, default=1, help="翻譯暖機次數，不計入統計")
    p.add_argument("--max-tokens", type=int, default=512)
    p.add_argument("--source", default="zh-TW")
    p.add_argument("--target", default="en")
    p.add_argument("--samples", type=Path, help="UTF-8 文字檔，每行一句；未指定用內建短句")
    p.add_argument("--audio", type=Path, help="asr 必填台語 WAV，通話可選 m4a 片段")
    p.add_argument("--require-route", choices=("local", "worker"),
                   help="使用管理者測試存取碼，將未經指定路徑的翻譯或 ASR 計為失敗")
    p.add_argument("--output", type=Path, default=Path("build/load-tests"))
    p.add_argument("--max-failure-rate", type=float, default=.01)
    p.add_argument("--capacity", action="store_true", help="自動升壓尋找同時使用人數上限")
    p.add_argument("--start-users", type=int, default=0, help="起始總人數，0 為 1 人／一通")
    p.add_argument("--max-users", type=int, default=64, help="容量測試最高總人數")
    p.add_argument("--step-users", type=int, default=0, help="每級增加人數，0 表示倍增")
    p.add_argument("--p95-limit", type=float, help="翻譯完成／通話送達 P95 上限秒數，預設 10／0.5")
    p.add_argument("--health-p95-limit", type=float, default=2)
    p.add_argument("--min-samples", type=int, default=20, help="每級至少成功的翻譯完成／訊息送達延遲樣本數")
    p.add_argument("--label", default="未命名主機", help="報告使用的主機別名，請勿填 IP 或憑證")
    p.add_argument("--profile", type=Path, help="讀取可攜的 JSON 測試設定")
    p.add_argument("--save-profile", type=Path, help="儲存設定供其他主機重測，省略網址與憑證")
    p.add_argument("--cooldown", type=float, help="容量模式各級間隔秒數，通話預設 65 秒以避開已結束房間保留期")
    p.add_argument("--server-pid", type=int, help="本機伺服器程序PID，啟用每秒記憶體採樣；只允許回送網址")
    p.add_argument("--memory-baseline", type=float, default=10, help="記憶體空載採樣秒數")
    p.add_argument("--memory-recovery", type=float, default=10, help="負載結束後採樣秒數")
    p.add_argument("--min-memory-headroom", type=float, default=.1, help="全機記憶體最低餘裕比例")
    p.add_argument("--max-swap-growth-mb", type=float, default=256, help="每級允許Swap增長MiB")
    return p


PROFILE_KEYS = ("capacity", "levels", "requests", "members", "messages", "interval", "timeout",
                "duration", "warmup", "max_tokens", "source", "target", "max_failure_rate",
                "start_users", "max_users", "step_users", "p95_limit", "health_p95_limit", "min_samples", "cooldown",
                "memory_baseline", "memory_recovery", "min_memory_headroom", "max_swap_growth_mb")


def main(argv=None):
    p = parser()
    preliminary = argparse.ArgumentParser(add_help=False)
    preliminary.add_argument("--profile", type=Path)
    profile = preliminary.parse_known_args(argv)[0].profile
    if profile:
        try:
            settings = json.loads(profile.read_text(encoding="utf-8"))
            if not isinstance(settings, dict) or set(settings) - set(PROFILE_KEYS):
                raise ValueError()
            # 設定檔與 CLI 相同型別，避免布林值／清單變成錯誤並行數。
            for key, value in settings.items():
                action = next(a for a in p._actions if a.dest == key)
                expected = action.type or (bool if key == "capacity" else str)
                if value is None and key not in ("p95_limit", "cooldown"):
                    raise ValueError()
                if value is not None and (isinstance(value, bool) and expected is not bool or
                                          not isinstance(value, (int, float) if expected is float else expected)):
                    raise ValueError()
            p.set_defaults(**settings)
        except (OSError, ValueError, TypeError):
            p.error("測試設定檔無法讀取或含不支援的欄位／型別")
    args = p.parse_args(argv)
    if args.require_route and args.mode == "call":
        p.error("--require-route 只用於 translation 或 asr")
    if args.timeout is None:
        args.timeout = 30 if args.mode == "asr" else 120
    if args.p95_limit is None:
        args.p95_limit = {"translation": 10, "asr": 6, "call": .5}[args.mode]
    if args.cooldown is None:
        args.cooldown = 65 if args.capacity and args.mode == "call" else 0
    if args.capacity:
        if not args.duration:
            args.duration = 60
        args.requests = 1_000_000
    try:
        args.levels = [int(v) for v in args.levels.split(",")]
    except ValueError:
        p.error("levels 必須是以逗號分隔的整數")
    if not args.levels or any(v < 1 for v in args.levels):
        p.error("並行數須為正整數")
    if not 2 <= args.members <= 6 or min(args.requests, args.messages, args.max_tokens) < 1:
        p.error("人數須為 2 到 6，次數和 max-tokens 須大於零")
    if not math.isfinite(args.interval) or not math.isfinite(args.timeout) or args.interval < 0 or args.timeout <= 0:
        p.error("interval 須為非負有限數，timeout 須為正有限數")
    if not 0 <= args.max_failure_rate <= 1:
        p.error("失敗率須為 0 到 1")
    if not math.isfinite(args.duration) or args.duration < 0 or args.warmup < 0:
        p.error("duration 與 warmup 須為非負數")
    if args.min_samples < 1 or args.start_users < 0 or args.step_users < 0 or args.max_users < 1:
        p.error("min-samples 與 max-users 須大於零，起始人數與增量須為非負")
    if any(not math.isfinite(v) or v <= 0 for v in (args.p95_limit, args.health_p95_limit)):
        p.error("延遲上限須為正有限秒數")
    if not math.isfinite(args.cooldown) or args.cooldown < 0:
        p.error("cooldown 須為非負有限秒數")
    if any(not math.isfinite(v) or v < 0 for v in (args.memory_baseline, args.memory_recovery, args.max_swap_growth_mb)):
        p.error("記憶體採樣時間與Swap增長上限須為非負有限數")
    if not 0 <= args.min_memory_headroom <= 1:
        p.error("記憶體餘裕須為0到1")
    if args.capacity:
        try:
            args.levels = capacity_levels(args)
        except ValueError as error:
            p.error(str(error))
    if args.save_profile:
        settings = {key: getattr(args, key) for key in PROFILE_KEYS}
        settings["levels"] = ",".join(map(str, args.levels))
        args.save_profile.write_text(json.dumps(settings, ensure_ascii=False, indent=2), encoding="utf-8")
    url = urllib.parse.urlsplit(args.url or "")
    if url.scheme not in ("http", "https") or not url.hostname or url.username or url.password or url.query or url.fragment:
        p.error("請透過 DYLAN_TEST_URL 或 --url 提供 http(s) 主機，勿在網址內放憑證")
    if args.server_pid is not None:
        if args.server_pid < 1 or url.hostname not in ("localhost", "127.0.0.1", "::1"):
            p.error("server-pid 須大於零，且工具必須在伺服器同一台電腦以回送網址執行")
        import memory_probe
    token = os.environ.get(args.token_env, "")
    if not token:
        p.error("請先設定指定的 token 環境變數")
    try:
        samples = [s.strip() for s in args.samples.read_text(encoding="utf-8").splitlines() if s.strip()] if args.samples else [
            "請問最近的車站怎麼走？", "我們明天下午三點開會，請準備產品測試結果。"]
        audio = args.audio.read_bytes() if args.audio else None
    except OSError:
        p.error("無法讀取測試樣本")
    if args.mode == "asr":
        import io
        import wave
        if not audio or not 44 < len(audio) <= 30 * 16000 * 2 + 4096:
            p.error("asr 需要 --audio 指定 30 秒以內的 WAV")
        try:
            with wave.open(io.BytesIO(audio), "rb") as wav:
                if (wav.getnchannels(), wav.getsampwidth(), wav.getframerate()) != (1, 2, 16000):
                    raise ValueError
                frames = wav.getnframes()
                if not 0 < frames <= 30 * 16000 or len(wav.readframes(frames)) != frames * 2:
                    raise ValueError
        except (EOFError, ValueError, wave.Error):
            p.error("asr 音檔必須是完整的 16 kHz 單聲道 16-bit PCM WAV")
    elif not samples or audio is not None and not 0 < len(audio) <= 400_000:
        p.error("樣本不可為空，音檔須為 1 到 400000 bytes")
    args.workload = dict(sample_count=len(samples), characters=[len(s) for s in samples],
                         samples_sha256=hashlib.sha256("\n".join(samples).encode()).hexdigest(),
                         audio_bytes=len(audio) if audio else 0)
    if args.mode == "asr":
        args.workload = dict(sample_count=1, audio_bytes=len(audio), audio_seconds=frames / 16000,
                             samples_sha256=hashlib.sha256(audio).hexdigest())
    args.model = {}
    client, recorder, stop = Client(args.url, token, args.timeout), Recorder(), threading.Event()
    stages = []
    interrupted = False

    def recognize_sample():
        with client.open("POST", "/v1/asr", audio, binary=True) as response:
            if args.require_route and response.headers.get("X-Dylan-ASR-Route") != args.require_route:
                raise TestFailure("ASR 處理路徑與預期不符")
            reply = json.load(response)
        if not isinstance(reply, dict) or not isinstance(reply.get("text"), str) or not reply["text"].strip():
            raise TestFailure("辨識回應沒有文字")

    def memory_sample(phase, users=0):
        if args.server_pid:
            recorder.memory_samples.append(dict(phase=phase, users=users, **memory_probe.snapshot(args.server_pid)))

    def memory_period(seconds, phase):
        if not args.server_pid:
            return
        deadline = time.perf_counter() + seconds
        memory_sample(phase)
        while time.perf_counter() < deadline:
            stop.wait(min(1, max(0, deadline - time.perf_counter())))
            memory_sample(phase)

    try:
        health = check_health(client)
        args.model = {key: health[key] for key in ("asr_id", "llm_id") if key in health}
        memory_period(args.memory_baseline, "baseline")
        for _ in range(args.warmup if args.mode != "call" else 0):
            if args.mode == "asr":
                recognize_sample()
            else:
                translate(client, args, Recorder(), 1, samples[0])
        for level_index, users in enumerate(args.levels):
            if level_index and args.capacity and args.cooldown:
                print(f"等待 {args.cooldown:g} 秒，讓上一級連線退出與房間到期。", flush=True)
                stop.wait(args.cooldown)
            print(f"開始 {args.mode}，並行 {users}", flush=True)
            start = time.perf_counter()
            offset = len(recorder.rows)
            memory_offset = len(recorder.memory_samples)
            stage_deadline = start + args.duration if args.duration else None
            monitor_stop = threading.Event()

            def monitor():
                while not monitor_stop.is_set():
                    try:
                        recorder.measure(args.mode, users, "health", lambda: check_health(client))
                    except Exception:
                        pass
                    monitor_stop.wait(2)

            monitor_thread = threading.Thread(target=monitor, daemon=True)
            monitor_thread.start()
            memory_thread = None
            if args.server_pid:
                def memory_monitor():
                    while not monitor_stop.is_set():
                        memory_sample("load", users)
                        monitor_stop.wait(1)
                memory_thread = threading.Thread(target=memory_monitor, daemon=True)
                memory_thread.start()
            ready = threading.Barrier(users)

            def worker(number):
                ready.wait(timeout=args.timeout)
                for attempt in range(args.requests):
                    if stop.is_set() or stage_deadline is not None and time.perf_counter() >= stage_deadline:
                        return
                    try:
                        if args.mode == "translation":
                            recorder.measure(args.mode, users, "complete", lambda: translate(
                                client, args, recorder, users, samples[(number + attempt) % len(samples)]))
                        elif args.mode == "asr":
                            recorder.measure(args.mode, users, "complete", recognize_sample)
                        else:
                            recorder.measure(args.mode, users, "session", lambda: call(
                                client, args, recorder, users, stop, audio,
                                until=stage_deadline if args.capacity else None))
                    except Exception:
                        pass  # measure 已記錄，繼續收集本階段失敗率。
                    stop.wait(args.interval)

            pool = concurrent.futures.ThreadPoolExecutor(max_workers=users)
            try:
                futures = [pool.submit(worker, n) for n in range(users)]
                for future in futures:
                    future.result()
            except BaseException:
                stop.set()
                ready.abort()
                raise
            finally:
                pool.shutdown(wait=True)
                monitor_stop.set()
                monitor_thread.join()
                if memory_thread:
                    memory_thread.join()
                    memory_sample("load", users)
            elapsed = time.perf_counter() - start
            operation = "session" if args.mode == "call" else "complete"
            stage_rows = recorder.rows[offset:]
            completed = [r for r in stage_rows if r["operation"] == operation]
            failed = sum(not r["ok"] for r in completed)
            stage = dict(users=users, concurrent_users=users * args.members if args.mode == "call" else users,
                         seconds=elapsed, completed=len(completed), failed=failed,
                         successful_per_minute=60 * (len(completed) - failed) / elapsed)
            stage["input_characters_per_minute"] = None
            if args.mode == "translation" and len(set(args.workload["characters"])) == 1:
                stage["input_characters_per_minute"] = stage["successful_per_minute"] * args.workload["characters"][0]
            memory = memory_probe.summarize(recorder.memory_samples[memory_offset:]) if args.server_pid else None
            if memory:
                stage["memory"] = memory
            if args.capacity:
                peak_op = "connected_call" if args.mode == "call" else "complete"
                peak = recorder.peaks.get((args.mode, users, peak_op), 0)
                stage["capacity"] = assess_capacity(stage_rows, users, args, peak, memory)
                stage["capacity"]["peak_concurrent_users"] = peak * args.members if args.mode == "call" else peak
            stages.append(stage)
            print(f"完成 {len(completed)}，失敗 {failed}，耗時 {elapsed:.1f} 秒", flush=True)
            if args.capacity:
                print(f'總人數 {stage["concurrent_users"]}，容量判定 {stage["capacity"]["status"]}', flush=True)
                if stage["capacity"]["status"] == "inconclusive":
                    break
                passed_users = [s["users"] for s in stages if s["capacity"]["status"] == "passed"]
                failed_users = [s["users"] for s in stages if s["capacity"]["status"] == "failed"]
                if failed_users:
                    # 已找到失敗界線，改在通過／失敗之間二分搜尋。
                    del args.levels[level_index + 1:]
                    if not passed_users or min(failed_users) - max(passed_users) <= 1:
                        break
                    args.levels.append((min(failed_users) + max(passed_users)) // 2)
                    continue
            if failed / max(1, len(completed)) > args.max_failure_rate:
                print("超過失敗率門檻，停止升壓。", flush=True)
                break
        memory_period(args.memory_recovery, "recovery")
    except KeyboardInterrupt:
        interrupted = True
        stop.set()
    except Exception as error:
        label = str(error) if isinstance(error, TestFailure) else type(error).__name__
        recorder.add(args.mode, 0, "preflight", 0, False, label)
    directory = args.output / (time.strftime("%Y%m%d-%H%M%S") + "-" + uuid.uuid4().hex[:8])
    report(directory, recorder, stages, args, interrupted)
    print("報告已產生於 " + str(directory / "report.html"))
    capacity_failed = False
    if args.capacity:
        conclusion = capacity_conclusion(stages, args, interrupted)
        if any(r["operation"] == "preflight" and not r["ok"] for r in recorder.rows):
            conclusion["status"] = "inconclusive"
        print(f'最高通過 {conclusion["highest_passed_users"]} 人，第一個失敗級別 {conclusion["first_failed_users"]} 人，{conclusion["status"]}')
        capacity_failed = conclusion["status"] != "at_least"
    memory_failed = any("error" in sample for sample in recorder.memory_samples)
    return 1 if interrupted or capacity_failed or memory_failed or any(not r["ok"] for r in recorder.rows) else 0


if __name__ == "__main__":
    raise SystemExit(main())
