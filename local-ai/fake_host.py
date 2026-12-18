"""假的大D的主機：跑真正的 server.py（HTTP、配對、管理者、工作佇列），只把模型換成假的，哪台電腦都能跑。
給測 App 用（Android 模擬器：adb reverse tcp:8765 tcp:8765，App 位址填 http://127.0.0.1:8765）。

    python fake_host.py [--port 8765] [--seconds 8] [--password testpass123]

- 每筆「處理」等 --seconds 秒，回固定格式的報告（標題寫第幾筆、哪台裝置送的）。
- server.py / pairing.py / jobs.py 複製到暫存資料夾再載入：config.json、jobs/ 都寫在那裡，不會弄髒 repo。
- 啟動時印出主存取碼；有給 --password 就設好配對密碼。
"""
import argparse
import os
import shutil
import sys
import tempfile
import threading
import time
import types

HERE = os.path.dirname(os.path.abspath(__file__))
ap = argparse.ArgumentParser()
ap.add_argument("--port", type=int, default=8765)
ap.add_argument("--seconds", type=float, default=8)
ap.add_argument("--password", default="")
ap.add_argument("--dir", default="", help="用這個資料夾（重開時保留佇列，測重開機接著做）")
ap.add_argument("--board-test", action="store_true", help="一次性、僅本機的照片佈告測試")
ap.add_argument("--account-test", action="store_true", help="一次性 PostgreSQL 帳號測試，限本機")
args = ap.parse_args()
if args.account_test and (args.dir or args.board_test):
    ap.error("帳號測試限獨立暫存目錄")
if args.board_test and args.dir:
    ap.error("照片測試必須使用全新暫存目錄")

work = args.dir or tempfile.mkdtemp(prefix="dylan-fake-")
os.makedirs(work, exist_ok=True)
shutil.copy(os.path.join(HERE, "..", "shared", "src", "main", "assets", "report_domains.json"), work)   # 領域專家模式清單
for f in ("server.py", "account_api.py", "pairing.py", "jobs.py", "usage.py", "talk.py", "fetchurl.py", "stun.py", "push.py"):
    shutil.copy(os.path.join(HERE, f), work)
cfg = os.path.join(work, "config.json")
if not os.path.exists(cfg):
    with open(cfg, "w", encoding="utf-8") as f:
        f.write('{"token": "fake-main-token-' + os.urandom(6).hex() + '", "port": %d}' % args.port)

# 模型相關的套件換成空殼（server.py 載入時會用到）
for name in ("numpy", "opencc"):
    sys.modules[name] = types.ModuleType(name)
sys.modules["opencc"].OpenCC = lambda *_: types.SimpleNamespace(convert=lambda t: t)
funasr = types.ModuleType("funasr")
funasr.AutoModel = lambda **_: None
sys.modules["funasr"] = funasr
sys.argv = [sys.argv[0]]
sys.path.insert(0, work)
for key in ("DYLAN_ACCOUNT_PG_URL", "PG_PASSWORD"):
    os.environ.pop(key, None)
import server as S  # noqa: E402

S.CUR.update({"asr": "funasr", "llm": S.DEFAULT_LLM, "llm_obj": ("fake", None), "state": "ready", "error": "", "ready_at": time.time()})
COUNT = {"n": 0}
LOCK = threading.Lock()


def fake_process(path, kind, recorded_at, duration, text_input=False, asr=None, dialect=None, rlang="zh", lang=None,
                 domain="auto", country=None, goal=None, vocab=None, *_rest, **_kw):
    with LOCK:
        COUNT["n"] += 1
        n = COUNT["n"]
    time.sleep(args.seconds)
    size = os.path.getsize(path)
    if text_input:   # 匯入的文字 / 翻譯記錄：回報收到什麼、領域專家模式有沒有載入
        with open(path, encoding="utf-8", errors="replace") as f:
            first = f.read().strip().splitlines()[0][:40]
        rules = S.with_domain(S.REPORT_SYSTEM, domain)[len(S.REPORT_SYSTEM):].strip()
        return (f"TITLE: 假主機文字第 {n} 筆\nSUMMARY: 收到文字記錄（領域設定 {domain}）。\n## 摘要\n開頭：{first}\n"
                f"## 重點\n- 領域規則：{rules[:60] or '（無）'}\n## 專業重點\n領域：測試\n")
    if kind == "food":
        return (f"TITLE: 午餐：假餐點 {n}\nSUMMARY: 午餐約 600 大卡，蛋白質 30g\n"
                f"NUTRITION: meal=午餐; kcal=600; protein=30; carbs=70; fat=20\n## 飲食內容\n假資料\n\n"
                f"{S.TRANSCRIPT_MARKER}\n[00:00] 說話者A：我吃了假餐點")
    return (f"TITLE: 假主機第 {n} 筆\nSUMMARY: 假主機處理的第 {n} 筆（{kind}，{duration:.0f} 秒，{size // 1024} KB，"
            f"{asr or 'funasr'}）。\n## 摘要\n這是假的大D的主機產生的報告，第 {n} 筆，錄音時間 {recorded_at}。\n"
            f"## 說話者\n| 說話者 | 名字 | 角色 | 主要觀點 |\n|---|---|---|---|\n| 說話者A | 測試員 | 測試 | 排隊測試 |\n"
            f"## 重點\n- 排隊第 {n} 筆\n\n{S.TRANSCRIPT_MARKER}\n[00:00] 說話者A：這是第 {n} 筆測試錄音。")


S.process = fake_process
# 即時翻譯的台語：假辨識（依音檔長度回固定的句子），模型當作已經準備好
S.asr_ready = lambda *_a, **_k: True
FAKE_TAIGI = ["我們明天去夜市吃東西", "今天的天氣很好", "你吃飽了嗎", "這個多少錢"]
S.quick_asr = lambda path, lang="nan": FAKE_TAIGI[(os.path.getsize(path) // 32000) % len(FAKE_TAIGI)]
if args.password:
    S.PAIR.set_password(args.password)
print("work dir:", work, flush=True)
print("main token:", S.CFG["token"], flush=True)
S.JOBS.start()
if args.account_test:
    import account_api_test as fixture
    with_cluster = fixture.TempCluster()
    try:
        os.environ["DYLAN_ACCOUNT_RP_ID"] = "127.0.0.1"
        os.environ["DYLAN_ACCOUNT_ORIGINS"] = "https://account.test"
        with fixture._pg_connect(with_cluster.dsn) as db:
            fixture._apply_accounts_schema(db)
            db.execute("UPDATE dylan_accounts.settings SET issuing=true WHERE version=1")
        S.ACCOUNT = S.account_api.AccountStore(with_cluster.dsn)
        srv = S.ThreadingHTTPServer(("127.0.0.1", args.port), S.Handler)
        print("account fixture ready", flush=True)
        # Stop when the local test runner closes stdin.
        def finish():
            sys.stdin.readline()
            srv.shutdown()
        threading.Thread(target=finish, daemon=True).start()
        srv.serve_forever()
    finally:
        with_cluster.close()
    sys.exit(0)
if args.board_test:
    a = S.TALK.register(None, "Alpha", "zh-TW", dev="alpha")["contact"]
    other = S.TALK.register(None, "Beta", "en-US", dev="beta")
    b = other["contact"]
    S.TALK.add_friend(a["token"], other["uid"])
    S.TALK.answer_friend(b["token"], a["id"], True)
    gid = S.TALK.create_group(a["token"], "Test", [b["id"]])["id"]
    S.TALK.group_answer(b["token"], gid, True)

    class Fixture(S.Handler):
        def do_GET(self):
            if self.path == "/board-fixture":
                return self._json(200, {"a": a, "b": b, "gid": gid}, no_store=True)
            return super().do_GET()

    srv = S.ThreadingHTTPServer(("127.0.0.1", args.port), Fixture)
else:
    S.start_stun()
    srv = S.ThreadingHTTPServer(("0.0.0.0", args.port), S.Handler)
print(f"fake host on :{args.port}, {args.seconds}s per job", flush=True)
srv.serve_forever()
