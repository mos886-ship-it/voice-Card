#!/usr/bin/python3
"""S1 帳號管理 CLI（root）：封裝本機 Unix socket 管理 API＋健檢 doctor。

安裝：/usr/local/bin/dylan-admin（見 deploy/dylan_admin.py）。只走 /run/dylan-s1-account-admin/account-admin.sock，
不經公開 HTTP；需要 root（socket peer UID 白名單預設只 root）。

常用：
  dylan-admin                    # 摘要（units、settings、備份）
  dylan-admin doctor             # 一鍵健檢（units／socket／遷移／備份／log／磁碟）
  dylan-admin people [搜尋]      dylan-admin person <uuid>      dylan-admin disable|enable <uuid>
  dylan-admin devices [uuid]     dylan-admin revoke-device <id> dylan-admin revoke-all <uuid>
  dylan-admin invites [all]      dylan-admin revoke-invite <hex>
  dylan-admin campaigns          dylan-admin campaign-new <名稱> dylan-admin campaign-close <uuid>
  dylan-admin settings [key=值 …]  dylan-admin issuing on|off
  dylan-admin audit [limit] [--person uuid]   dylan-admin prune
  dylan-admin web [port]         # 起臨時 127.0.0.1 轉送管理頁（帶一次性 key cookie；預設 8888）
  dylan-admin snapshot [備註]    # 快照目前程式／units／CLI → /opt/dylan-s1/releases/（留 10 份）
  dylan-admin releases           # 列快照
  dylan-admin rollback <快照>    # 還原程式＋units＋CLI、重啟服務、跑健檢（會先自動快照）
  dylan-admin alerts [筆數]      # 最近告警（OnFailure 寫入 /var/lib/dylan-s1/alerts.jsonl）
  dylan-admin help
危險操作（停用、撤銷、prune、改設定、issuing off）要互動確認或 --yes。
"""
import datetime
import hashlib
import json
import os
import secrets
import shutil
import socket
import stat
import subprocess
import sys
import threading

SOCK = os.environ.get("DYLAN_ACCOUNT_ADMIN_SOCKET") or "/run/dylan-s1-account-admin/account-admin.sock"
UNITS = ("dylan-s1-non-ai-system.service", "dylan-s1-account-admin.service",
         "dylan-s1-chat-tls-gateway.service", "dylan-s1-ingress.service")
ENV_FILE = os.environ.get("DYLAN_DOCTOR_ENV_FILE", "/etc/dylan-s1/non-ai.env")
MIGRATION_DIR = os.environ.get("DYLAN_DOCTOR_MIGRATIONS_DIR", "/opt/dylan-s1/migration/datastore/accounts")
BACKUP_STATUS = os.environ.get("DYLAN_DOCTOR_BACKUP_STATUS", "/var/lib/dylan-s1/backup-status.json")
RELEASES_DIR = os.environ.get("DYLAN_RELEASES_DIR") or "/opt/dylan-s1/releases"
APP_DIR = os.environ.get("DYLAN_APP_DIR") or "/opt/dylan-s1/non-ai"
INGRESS_DIR = os.environ.get("DYLAN_INGRESS_DIR") or "/opt/dylan-s1/ingress"
SYSTEMD_DIR = os.environ.get("DYLAN_SYSTEMD_DIR") or "/etc/systemd/system"
BIN_PATH = os.environ.get("DYLAN_BIN_PATH") or "/usr/local/bin/dylan-admin"
ALERTS_LOG = os.environ.get("DYLAN_ALERTS_LOG") or "/var/lib/dylan-s1/alerts.jsonl"
SNAPSHOT_KEEP = int(os.environ.get("DYLAN_SNAPSHOT_KEEP", "10"))


def api(method, path, body=None):
    """HTTP over AF_UNIX（stdlib）→ (status, dict|str)。"""
    data = json.dumps(body).encode("utf-8") if body is not None else None
    head = f"{method} {path} HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n"
    if data is not None:
        head += f"Content-Type: application/json\r\nContent-Length: {len(data)}\r\n"
    req = head.encode("utf-8") + b"\r\n" + (data or b"")
    s = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
    s.settimeout(10)
    try:
        s.connect(SOCK)
        s.sendall(req)
        chunks = []
        while True:
            part = s.recv(65536)
            if not part:
                break
            chunks.append(part)
    finally:
        s.close()
    raw = b"".join(chunks)
    header, _, payload = raw.partition(b"\r\n\r\n")
    try:
        status = int(header.split(b" ")[1])
    except (IndexError, ValueError):
        raise SystemExit("管理 socket 回應看不懂（權限？root？）")
    text = payload.decode("utf-8", "replace")
    try:
        return status, json.loads(text)
    except ValueError:
        return status, text


def call(method, path, body=None, ok=(200,)):
    status, out = api(method, path, body)
    if status not in ok:
        msg = out.get("error") if isinstance(out, dict) else str(out)[:200]
        print(f"✗ {status} {msg or ''}", file=sys.stderr)
        if status == 403:
            print("（管理 socket 只允許 root；請用 sudo）", file=sys.stderr)
        raise SystemExit(1)
    return out


def show(obj):
    print(json.dumps(obj, ensure_ascii=False, indent=1))


def confirm(prompt, yes=False):
    if yes:
        return True
    if not sys.stdin.isatty():
        print("要確認：非互動模式請加 --yes", file=sys.stderr)
        return False
    return input(f"{prompt} [y/N] ").strip().lower() in ("y", "yes")


def unit_active(name):
    try:
        r = subprocess.run(["systemctl", "is-active", name], capture_output=True, text=True, timeout=5)
        return r.stdout.strip()
    except OSError:
        return "unknown"


def read_env_file(path):
    out = {}
    try:
        with open(path, encoding="utf-8") as f:
            for line in f:
                line = line.strip()
                if not line or line.startswith("#") or "=" not in line:
                    continue
                k, v = line.split("=", 1)
                out[k.strip()] = v.strip().strip('"').strip("'")
    except OSError:
        pass
    return out


def cmd_status():
    print("== 服務 ==")
    for u in UNITS:
        print(f"  {u:42s} {unit_active(u)}")
    try:
        st = call("GET", "/v1/admin/settings")
        print("== 設定 ==")
        s = st["settings"]
        print(f"  issuing={'true' if s['issuing'] else 'false'}  min_age={s['min_age']}  "
              f"invite_ttl_sec={s['invite_ttl_sec']}  device_limit={s['device_limit']}  "
              f"audit_retention_days={s['audit_retention_days']}")
    except SystemExit:
        print("  （讀不到管理設定；要用 sudo）")
    print("== 備份 ==")
    try:
        with open(BACKUP_STATUS, encoding="utf-8") as f:
            b = json.load(f)
        print(f"  ok={b.get('ok')} finished_at={b.get('finished_at')} file={b.get('file', '')}")
    except OSError:
        print("  尚無 backup-status.json（backup timer 可能還沒跑）")


def doctor_checks():
    """回 [(level, text, suggestion?)]；level: OK/WARN/FAIL。"""
    out = []
    for u in UNITS:
        st = unit_active(u)
        out.append(("OK" if st == "active" else "FAIL", f"unit {u}: {st}",
                    "systemctl status --no-pager " + u if st != "active" else None))
    # socket
    try:
        st = os.stat(SOCK)
        mode = stat.S_IMODE(st.st_mode)
        ok = mode == 0o600
        out.append(("OK" if ok else "WARN", f"管理 socket {SOCK} mode {oct(mode)}",
                    None if ok else "應為 0600（重啟 dylan-s1-account-admin.service）"))
    except OSError:
        out.append(("FAIL", f"管理 socket 不存在: {SOCK}", "systemctl restart dylan-s1-account-admin.service"))
    # admin API + settings
    try:
        code, body = api("GET", "/v1/admin/settings")
        if code == 200:
            s = body["settings"]
            out.append(("OK", f"管理 API 200（issuing={'true' if s['issuing'] else 'false'}, min_age={s['min_age']}）", None))
            if s["issuing"]:
                out.append(("OK", "新註冊發放中（issuing=true）", None))
            else:
                out.append(("WARN", "新註冊停發中（issuing=false）", "要開：sudo dylan-admin issuing on"))
        elif code == 403:
            out.append(("FAIL", "管理 API 403（不是 root？）", "用 sudo 執行"))
        else:
            out.append(("FAIL", f"管理 API 回應 {code}", "journalctl -u dylan-s1-account-admin.service -n 30"))
    except SystemExit:
        raise
    except Exception as e:  # noqa: BLE001
        out.append(("FAIL", f"管理 API 連不上: {type(e).__name__}", "systemctl status dylan-s1-account-admin.service"))
    # 遷移版本：用 systemd-run 以服務帳號＋同一 EnvironmentFile 跑 migrate_accounts.py --check --strict
    # （交給 systemd 解 env 檔，doctor 不自己解析 DSN）；非 root／systemd-run 不可用時退回直接讀 DB。
    try:
        mig_script = os.path.join(MIGRATION_DIR, "migrate_accounts.py")
        r = None
        if os.geteuid() == 0:
            try:
                r = subprocess.run(
                    ["systemd-run", "--quiet", "--collect", "--wait", "--pipe",
                     "-p", "User=dylan-s1-service", "-p", f"EnvironmentFile={ENV_FILE}",
                     "/usr/bin/python3", mig_script, "--check", "--strict"],
                    capture_output=True, text=True, timeout=25)
            except (OSError, subprocess.TimeoutExpired):
                r = None
        if r is not None:
            lines = [x.strip() for x in (r.stdout or "").splitlines() if x.strip()]
            if r.returncode == 0 and "pending: none" in lines:
                accounts_line = next((x for x in lines if x.startswith("dylan_accounts:")), "dylan_accounts")
                talk_line = next((x for x in lines if x.startswith("talk_schema:")), "")
                out.append(("OK", f"遷移最新（{talk_line} {accounts_line}；pending: none）", None))
            else:
                tails = " / ".join(lines[-3:])[:240] or f"rc={r.returncode}"
                out.append(("FAIL", f"遷移檢查未過：{tails}",
                            "python3 /opt/dylan-s1/migration/datastore/accounts/migrate_accounts.py --check"))
        else:
            env = read_env_file(ENV_FILE)
            dsn = env.get("DYLAN_ACCOUNT_PG_URL") or env.get("DYLAN_TALK_PG")
            if not dsn:
                out.append(("FAIL", "env 檔沒有 DB 連線設定", "檢查 /etc/dylan-s1/non-ai.env（root 0600）"))
            else:
                import psycopg
                if MIGRATION_DIR not in sys.path:
                    sys.path.insert(0, MIGRATION_DIR)
                import migrate_accounts as mig
                with psycopg.connect(dsn, connect_timeout=5) as conn:
                    talk, outbox, present, pending, warnings = mig.inspect(conn)
                if talk == 3 and outbox and not pending and not warnings:
                    out.append(("OK", f"遷移最新：talk v3 + accounts v{max(present)}（{sorted(present)}）", None))
                else:
                    out.append(("FAIL", f"遷移未完成：talk={talk} outbox={outbox} pending={pending} warn={warnings}",
                                "python3 /opt/dylan-s1/migration/datastore/accounts/migrate_accounts.py --check"))
    except Exception as e:  # noqa: BLE001 — 不印可能含 DSN 的細節（最多型別＋短訊息）
        out.append(("FAIL", f"遷移檢查失敗: {type(e).__name__} {str(e)[:120]}", "migrate_accounts.py --check"))
    # env 權限
    try:
        st = os.stat(ENV_FILE)
        ok = st.st_uid == 0 and stat.S_IMODE(st.st_mode) == 0o600
        out.append(("OK" if ok else "WARN", f"{ENV_FILE} 權限 {oct(stat.S_IMODE(st.st_mode))} owner {st.st_uid}",
                    None if ok else "應 root:root 0600"))
    except OSError:
        out.append(("WARN", f"讀不到 {ENV_FILE}", None))
    # 備份狀態
    try:
        with open(BACKUP_STATUS, encoding="utf-8") as f:
            b = json.load(f)
        age = None
        try:
            fin = datetime.datetime.fromisoformat(b["finished_at"])
            if fin.tzinfo is None:
                fin = fin.replace(tzinfo=datetime.timezone.utc)
            age = (datetime.datetime.now(datetime.timezone.utc) - fin).total_seconds() / 3600.0
        except Exception:  # noqa: BLE001
            pass
        if not b.get("ok"):
            out.append(("FAIL", f"最近備份失敗：{b.get('finished_at')} error={b.get('error', '?')}",
                        "journalctl -u dylan-s1-backup.service -n 30"))
        elif age is not None and age > 36:
            out.append(("WARN", f"備份已 {age:.1f} 小時沒更新", "systemctl start dylan-s1-backup.service"))
        else:
            out.append(("OK", f"備份 ok（{b.get('finished_at')}，{b.get('file', '')}）", None))
    except OSError:
        out.append(("WARN", "沒有 backup-status.json（backup timer 還沒跑過）", "systemctl start dylan-s1-backup.service"))
    # 最近 24h traceback
    try:
        r = subprocess.run(["journalctl", "-u", "dylan-s1-non-ai-system.service",
                            "-u", "dylan-s1-account-admin.service",
                            "--since", "24 hours ago", "--no-pager"],
                           capture_output=True, text=True, timeout=15)
        n = sum(1 for line in r.stdout.splitlines() if "Traceback" in line)
        out.append(("OK" if n == 0 else "WARN", f"最近 24h Traceback：{n}",
                    None if n == 0 else "journalctl -u dylan-s1-non-ai-system.service --since '24 hours ago' | grep -A5 Traceback"))
    except OSError:
        out.append(("WARN", "讀不到 journal", None))
    # 磁碟
    try:
        du = shutil.disk_usage("/")
        free_pct = du.free / du.total * 100.0
        out.append(("OK" if free_pct >= 10 else "WARN", f"根分割區剩 {du.free / 2**30:.1f} GiB（{free_pct:.0f}%）",
                    None if free_pct >= 10 else "清舊備份／journal"))
    except OSError:
        pass
    return out


def cmd_doctor():
    checks = doctor_checks()
    n_fail = n_warn = 0
    for item in checks:
        level, text = item[0], item[1]
        suggestion = item[2] if len(item) > 2 else None
        print(f"[{level}] {text}")
        if suggestion:
            print(f"        → {suggestion}")
        n_fail += level == "FAIL"
        n_warn += level == "WARN"
    print(f"\n合計：{len(checks)} 項，FAIL {n_fail}、WARN {n_warn}")
    return 2 if n_fail else (1 if n_warn else 0)


def _web_handle(client, sock_path, key):
    """管理頁轉送：/‹key›/ 設 HttpOnly cookie 後導向 /；其他路徑要帶 cookie，否則 403。"""
    try:
        client.settimeout(20)
        buf = b""
        while b"\r\n\r\n" not in buf and len(buf) < 65536:
            d = client.recv(4096)
            if not d:
                break
            buf += d
        head, sep, rest = buf.partition(b"\r\n\r\n")
        if not sep:
            return
        lines = head.split(b"\r\n")
        try:
            method, target, version = lines[0].decode("latin-1").split(" ", 2)
        except ValueError:
            return
        cookie = ""
        for line in lines[1:]:
            t = line.decode("latin-1")
            if t.lower().startswith("cookie:"):
                cookie += " " + t.split(":", 1)[1]
        prefix = "/" + key
        if target == prefix or target.startswith(prefix + "/") or target.startswith(prefix + "?"):
            loc = "/" if target == prefix or target == prefix + "/" else "/" + target[len(prefix) + 1:]
            body = b"ok"
            client.sendall(
                b"HTTP/1.1 302 Found\r\nLocation: " + loc.encode("latin-1") +
                b"\r\nSet-Cookie: dyweb=" + key.encode("latin-1") +
                b"; Path=/; HttpOnly; SameSite=Strict\r\nContent-Length: " +
                str(len(body)).encode() + b"\r\nConnection: close\r\n\r\n" + body)
            return
        if f"dyweb={key}" not in cookie:
            body = b"403: open the URL printed by dylan-admin web (one-time key)\n"
            client.sendall(
                b"HTTP/1.1 403 Forbidden\r\nContent-Type: text/plain; charset=utf-8\r\n"
                b"Content-Length: " + str(len(body)).encode() + b"\r\nConnection: close\r\n\r\n" + body)
            return
        up = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
        up.settimeout(20)
        up.connect(sock_path)
        # 每個請求都強制 Connection: close（上游／下游都一樣）：避免 keep-alive 重用連線繞過 cookie 檢查。
        hdrs = []
        for line in lines[1:]:
            t = line.decode("latin-1").lower()
            if t.startswith(("connection:", "proxy-", "keep-alive:")):
                continue
            hdrs.append(line)
        hdrs.append(b"Connection: close")
        up.sendall(lines[0] + b"\r\n" + b"\r\n".join(hdrs) + b"\r\n\r\n" + rest)

        done = threading.Event()

        def back():
            try:
                pending = b""
                sent_head = False
                while True:
                    d = up.recv(65536)
                    if not d:
                        break
                    if not sent_head:
                        pending += d
                        if b"\r\n\r\n" not in pending:
                            if len(pending) > 65536:
                                break
                            continue
                        head2, _, rest2 = pending.partition(b"\r\n\r\n")
                        if b"connection:" not in head2.lower():
                            head2 += b"\r\nConnection: close"
                        client.sendall(head2 + b"\r\n\r\n" + rest2)
                        sent_head = True
                        pending = b""
                    else:
                        client.sendall(d)
            except OSError:
                pass
            finally:
                try:
                    client.shutdown(socket.SHUT_WR)
                except OSError:
                    pass
                done.set()

        t = threading.Thread(target=back, daemon=True)
        t.start()
        client.settimeout(1)
        while True:
            try:
                d = client.recv(65536)
            except socket.timeout:
                if done.is_set():
                    break
                continue
            except OSError:
                break
            if not d:
                break
            try:
                up.sendall(d)
            except OSError:
                break
            if done.is_set():
                break
        t.join(timeout=5)
        try:
            up.close()
        except OSError:
            pass
    except OSError:
        pass
    finally:
        try:
            client.close()
        except OSError:
            pass


def serve_web(port=8888, key=None, sock_path=None):
    """起 127.0.0.1 管理頁轉送（測試可直接呼叫；回 (srv, port, key)）。"""
    key = key or secrets.token_urlsafe(16)
    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("127.0.0.1", port))
    srv.listen(32)
    actual_port = srv.getsockname()[1]
    target_sock = sock_path or SOCK

    def loop():
        while True:
            try:
                client, _ = srv.accept()
            except OSError:
                return
            threading.Thread(target=_web_handle, args=(client, target_sock, key), daemon=True).start()

    threading.Thread(target=loop, daemon=True).start()
    return srv, actual_port, key


def cmd_web(args):
    if os.geteuid() != 0:
        print("管理頁轉送要以 root 執行（sudo dylan-admin web）", file=sys.stderr)
        return 2
    port = 8888
    for a in args:
        if a.isdigit():
            port = int(a)
    try:
        srv, actual, key = serve_web(port)
    except OSError as e:
        print(f"✗ 綁不到 127.0.0.1:{port}（{e}）；可換 port：dylan-admin web 8899", file=sys.stderr)
        return 1
    print(f"管理頁（本機）：http://127.0.0.1:{actual}/{key}/")
    print("  ※ 這條網址含一次性 key，會設 HttpOnly cookie；其他人就算連 127.0.0.1 也被 403。Ctrl-C 結束。", flush=True)
    try:
        threading.Event().wait()
    except KeyboardInterrupt:
        print()
    finally:
        srv.close()
    return 0



def _sha_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def _copy_tree(src, dst, skip=("__pycache__",)):
    """複製目錄樹，跳過 __pycache__／.pyc。回傳檔案數。"""
    n = 0
    for root, dirs, files in os.walk(src):
        dirs[:] = [d for d in dirs if d not in skip]
        rel = os.path.relpath(root, src)
        out_dir = dst if rel == "." else os.path.join(dst, rel)
        os.makedirs(out_dir, exist_ok=True)
        for f in files:
            if f.endswith(".pyc"):
                continue
            shutil.copy2(os.path.join(root, f), os.path.join(out_dir, f))
            n += 1
    return n


def _snapshot_source(files=None):
    """快照目前的程式／ingress／dylan-s1 units／CLI。回傳 manifest（相對路徑→sha256）。"""
    files = files or {}
    for src, key in ((APP_DIR, "non-ai"), (INGRESS_DIR, "ingress")):
        if os.path.isdir(src):
            for root, dirs, fs in os.walk(src):
                dirs[:] = [d for d in dirs if d != "__pycache__"]
                for f in fs:
                    if f.endswith(".pyc"):
                        continue
                    p = os.path.join(root, f)
                    rel = os.path.join(key, os.path.relpath(p, src))
                    files[rel] = _sha_file(p)
    if os.path.isdir(SYSTEMD_DIR):
        for f in sorted(os.listdir(SYSTEMD_DIR)):
            if f.startswith("dylan-s1-") and (f.endswith(".service") or f.endswith(".timer")):
                p = os.path.join(SYSTEMD_DIR, f)
                if os.path.isfile(p):
                    files[os.path.join("systemd", f)] = _sha_file(p)
        for d in sorted(os.listdir(SYSTEMD_DIR)):
            if d.startswith("dylan-s1-") and d.endswith(".d"):
                dp = os.path.join(SYSTEMD_DIR, d)
                if os.path.isdir(dp):
                    for f in sorted(os.listdir(dp)):
                        p = os.path.join(dp, f)
                        if os.path.isfile(p):
                            files[os.path.join("systemd", d, f)] = _sha_file(p)
    if os.path.isfile(BIN_PATH):
        files["bin/dylan-admin"] = _sha_file(BIN_PATH)
    return files


def cmd_snapshot(args, note=None, name=None):
    """建立快照。name 預設 UTC 時間；note 文字。回傳快照名。"""
    if os.geteuid() != 0 and not os.environ.get("DYLAN_ALLOW_NONROOT_SNAPSHOT"):
        print("快照要 root（sudo dylan-admin snapshot）", file=sys.stderr)
        return None
    os.makedirs(RELEASES_DIR, exist_ok=True)
    ts = datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    snap_name = name or ts
    snap_dir = os.path.join(RELEASES_DIR, snap_name)
    if os.path.exists(snap_dir):
        snap_name = f"{snap_name}-{os.getpid()}"
        snap_dir = os.path.join(RELEASES_DIR, snap_name)
    os.makedirs(snap_dir, exist_ok=False)
    os.chmod(snap_dir, 0o700)
    files = _snapshot_source()
    if os.path.isdir(APP_DIR):
        _copy_tree(APP_DIR, os.path.join(snap_dir, "non-ai"))
    if os.path.isdir(INGRESS_DIR):
        _copy_tree(INGRESS_DIR, os.path.join(snap_dir, "ingress"))
    if os.path.isdir(SYSTEMD_DIR):
        os.makedirs(os.path.join(snap_dir, "systemd"), exist_ok=True)
        for f in sorted(os.listdir(SYSTEMD_DIR)):
            if f.startswith("dylan-s1-") and (f.endswith(".service") or f.endswith(".timer")):
                p = os.path.join(SYSTEMD_DIR, f)
                if os.path.isfile(p):
                    shutil.copy2(p, os.path.join(snap_dir, "systemd", f))
            elif f.startswith("dylan-s1-") and f.endswith(".d") and os.path.isdir(os.path.join(SYSTEMD_DIR, f)):
                _copy_tree(os.path.join(SYSTEMD_DIR, f), os.path.join(snap_dir, "systemd", f), skip=())
    if os.path.isfile(BIN_PATH):
        os.makedirs(os.path.join(snap_dir, "bin"), exist_ok=True)
        shutil.copy2(BIN_PATH, os.path.join(snap_dir, "bin", "dylan-admin"))
    manifest = {"schema_version": 1, "name": snap_name,
                "created_at": datetime.datetime.now(datetime.timezone.utc).isoformat(timespec="seconds"),
                "note": note or " ".join(args or []), "files": files}
    with open(os.path.join(snap_dir, "manifest.json"), "w", encoding="utf-8") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=1)
    os.chmod(os.path.join(snap_dir, "manifest.json"), 0o600)
    # 清理舊快照（留最新 SNAPSHOT_KEEP 份）
    names = sorted(d for d in os.listdir(RELEASES_DIR)
                   if os.path.isdir(os.path.join(RELEASES_DIR, d)) and not d.startswith("pre-rollback-"))
    for old in names[:-SNAPSHOT_KEEP] if len(names) > SNAPSHOT_KEEP else []:
        shutil.rmtree(os.path.join(RELEASES_DIR, old), ignore_errors=True)
    return snap_name


def cmd_releases():
    if not os.path.isdir(RELEASES_DIR):
        print("（還沒快照；sudo dylan-admin snapshot 建立第一份）")
        return 0
    names = sorted(d for d in os.listdir(RELEASES_DIR) if os.path.isdir(os.path.join(RELEASES_DIR, d)))
    if not names:
        print("（沒有快照）")
        return 0
    for name in names:
        d = os.path.join(RELEASES_DIR, name)
        try:
            with open(os.path.join(d, "manifest.json"), encoding="utf-8") as f:
                m = json.load(f)
            size = sum(os.path.getsize(os.path.join(r, fn)) for r, _, fs in os.walk(d) for fn in fs)
            print(f"{name:28s} {m.get('created_at', ''):25s} {len(m.get('files', {})):3d} 檔  "
                  f"{size / 1024:.0f} KiB  {m.get('note', '')}")
        except (OSError, ValueError):
            print(f"{name:28s} (manifest 壞掉)")
    return 0


def cmd_rollback(args):
    if not args:
        print("用法：dylan-admin rollback <快照名稱> [--yes]", file=sys.stderr)
        return 2
    if os.geteuid() != 0 and not os.environ.get("DYLAN_ALLOW_NONROOT_SNAPSHOT"):
        print("rollback 要 root（sudo dylan-admin rollback <名稱>）", file=sys.stderr)
        return 2
    name = args[0]
    snap = os.path.join(RELEASES_DIR, name)
    if not os.path.isdir(snap):
        print(f"✗ 沒有快照 {name}（看 dylan-admin releases）", file=sys.stderr)
        return 1
    if not confirm(f"還原快照 {name}？會先自動快照目前狀態，再覆蓋程式／units／CLI 並重啟服務。", yes=("--yes" in args)):
        return 1
    pre = None
    try:
        pre = cmd_snapshot([], note=f"pre-rollback to {name}",
                           name="pre-rollback-" + datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%dT%H%M%SZ"))
    except Exception:  # noqa: BLE001
        pass
    print(f"目前狀態已快照：{pre}" if pre else "（目前狀態快照失敗，繼續還原）")
    restored = 0
    for key, target in (("non-ai", APP_DIR), ("ingress", INGRESS_DIR)):
        src = os.path.join(snap, key)
        if os.path.isdir(src):
            restored += _copy_tree(src, target)
    sysd = os.path.join(snap, "systemd")
    if os.path.isdir(sysd):
        for f in os.listdir(sysd):
            sp = os.path.join(sysd, f)
            if f.endswith(".d") and os.path.isdir(sp):
                restored += _copy_tree(sp, os.path.join(SYSTEMD_DIR, f), skip=())
            elif os.path.isfile(sp):
                shutil.copy2(sp, os.path.join(SYSTEMD_DIR, f))
                restored += 1
    bin_src = os.path.join(snap, "bin", "dylan-admin")
    if os.path.isfile(bin_src):
        os.makedirs(os.path.dirname(BIN_PATH), exist_ok=True)
        shutil.copy2(bin_src, BIN_PATH)
        os.chmod(BIN_PATH, 0o755)
        restored += 1
    print(f"已還原 {restored} 個檔案 ← {name}")
    if os.environ.get("DYLAN_ROLLBACK_NO_RESTART") != "1":
        subprocess.run(["systemctl", "daemon-reload"], check=False)
        for unit in ("dylan-s1-non-ai-system.service", "dylan-s1-account-admin.service",
                     "dylan-s1-chat-tls-gateway.service", "dylan-s1-ingress.service"):
            subprocess.run(["systemctl", "try-restart", unit], check=False)
            print(f"  try-restart {unit}: {unit_active(unit)}")
    if os.environ.get("DYLAN_ROLLBACK_NO_DOCTOR") != "1":
        print("== doctor ==")
        try:
            return cmd_doctor()
        except Exception as e:  # noqa: BLE001
            print(f"doctor 跑不起來：{type(e).__name__}")
    return 0


def cmd_alerts(args):
    try:
        limit = int(args[0]) if args else 20
    except ValueError:
        limit = 20
    try:
        with open(ALERTS_LOG, encoding="utf-8") as f:
            rows = [json.loads(line) for line in f if line.strip()]
    except OSError:
        print("（還沒有告警紀錄）")
        return 0
    for r in rows[-limit:]:
        print(f"{r.get('at', '')}  {r.get('unit', '')}  state={r.get('state', '')} result={r.get('result', '')} "
              f"exit={r.get('exit', '')}  {r.get('message', '')}")
    print(f"共 {len(rows)} 筆（{ALERTS_LOG}）")
    return 0


def parse_int_setting(key, value):

    if key == "issuing":
        if value.lower() in ("1", "true", "on", "yes"):
            return True
        if value.lower() in ("0", "false", "off", "no"):
            return False
        raise ValueError(key)
    return int(value)


def main(argv=None):
    argv = list(sys.argv[1:] if argv is None else argv)
    yes = "--yes" in argv or "-y" in argv
    argv = [a for a in argv if a not in ("--yes", "-y")]
    cmd = argv[0] if argv else "status"
    args = argv[1:]

    if cmd in ("help", "-h", "--help"):
        print(__doc__)
        return 0
    if cmd == "status":
        cmd_status()
        return 0
    if cmd == "doctor":
        return cmd_doctor()
    if cmd == "web":
        return cmd_web(args)
    if cmd == "snapshot":
        name = cmd_snapshot(args)
        if not name:
            return 1
        print("快照完成：" + name + f"（{RELEASES_DIR}）")
        return 0
    if cmd == "releases":
        return cmd_releases()
    if cmd == "rollback":
        return cmd_rollback(args + (["--yes"] if yes else []))
    if cmd == "alerts":
        return cmd_alerts(args)
    if cmd == "settings":
        if not args:
            show(call("GET", "/v1/admin/settings")["settings"])
            return 0
        patch = {}
        for item in args:
            if "=" not in item:
                print(f"格式：key=值（收到 {item}）", file=sys.stderr)
                return 2
            k, v = item.split("=", 1)
            try:
                patch[k.strip()] = parse_int_setting(k.strip(), v.strip())
            except ValueError:
                print(f"值不對：{item}", file=sys.stderr)
                return 2
        cur = call("GET", "/v1/admin/settings")["settings"]
        print("變更：", {k: (cur.get(k), patch[k]) for k in patch})
        if not confirm("確定要改設定？", yes):
            return 1
        show(call("POST", "/v1/admin/settings", patch))
        return 0
    if cmd == "issuing":
        if len(args) != 1 or args[0] not in ("on", "off"):
            print("用法：dylan-admin issuing on|off [--yes]", file=sys.stderr)
            return 2
        on = args[0] == "on"
        if not on and not confirm("停發新註冊／新裝置（issuing=false）？", yes):
            return 1
        show(call("POST", "/v1/admin/settings", {"issuing": on}))
        return 0
    if cmd == "people":
        q = "&".join(f"query={x}" for x in args[:1])
        res = call("GET", "/v1/admin/people" + (f"?{q}" if q else ""))
        for p in res["people"]:
            flag = "停用" if p["disabled"] else "正常"
            print(f"{p['id']}  contact={p['contact']}  {p.get('name') or ''}  {p.get('age_band') or ''}  "
                  f"dev={p['active_devices']}/{p['total_devices']}  {flag}")
        print(f"共 {len(res['people'])} 筆")
        return 0
    if cmd == "person" and len(args) == 1:
        show(call("GET", "/v1/admin/people/" + args[0]))
        return 0
    if cmd in ("disable", "enable") and len(args) == 1:
        if not confirm(f"{'停用' if cmd == 'disable' else '恢復'} {args[0]}？", yes):
            return 1
        show(call("POST", f"/v1/admin/people/{args[0]}/{cmd}", {}))
        return 0
    if cmd == "devices":
        q = f"?person={args[0]}" if args else ""
        res = call("GET", "/v1/admin/devices" + q)
        for d in res["devices"]:
            flag = "有效" if d["active"] else "已撤銷"
            print(f"{d['id']}  person={d['person']}  {d.get('platform') or ''} {d.get('name') or ''}  "
                  f"bound={d['bound']}  last={d.get('last_used') or '-'}  {flag}")
        return 0
    if cmd == "revoke-device" and len(args) == 1:
        if not confirm(f"撤銷裝置 {args[0]}？", yes):
            return 1
        show(call("POST", f"/v1/admin/devices/{args[0]}/revoke", {}))
        return 0
    if cmd == "revoke-all" and len(args) == 1:
        if not confirm(f"撤銷 {args[0]} 全部裝置（也會永久停用舊 X-Contact-Token）？", yes):
            return 1
        show(call("POST", f"/v1/admin/people/{args[0]}/revoke-devices", {}))
        return 0
    if cmd == "invites":
        q = "?all=1" if args[:1] == ["all"] else ""
        res = call("GET", "/v1/admin/invites" + q)
        for i in res["invites"]:
            print(f"{i['id'][:16]}…  contact={i['contact']}  state={i['state']}  expires={i['expires']}")
        return 0
    if cmd == "revoke-invite" and len(args) == 1:
        if not confirm(f"撤回邀請 {args[0][:16]}…？", yes):
            return 1
        show(call("POST", f"/v1/admin/invites/{args[0]}/revoke", {}))
        return 0
    if cmd == "campaigns":
        res = call("GET", "/v1/admin/campaigns")
        for c in res["campaigns"]:
            print(f"{c['id']}  {c['label']}  {'已關閉' if c['closed'] else '開放'}  joins={c['joins']}  "
                  f"13-17:{c['by_age']['13-17']} 18+:{c['by_age']['18+']}")
        return 0
    if cmd == "campaign-new" and len(args) >= 1:
        show(call("POST", "/v1/admin/campaigns", {"label": " ".join(args)}))
        return 0
    if cmd == "campaign-close" and len(args) == 1:
        if not confirm(f"關閉招募 {args[0]}？", yes):
            return 1
        show(call("POST", f"/v1/admin/campaigns/{args[0]}/close", {}))
        return 0
    if cmd == "audit":
        person = None
        if "--person" in args:
            i = args.index("--person")
            person = args[i + 1] if i + 1 < len(args) else None
            args = args[:i] + args[i + 2:]
        limit = args[0] if args else "50"
        path = f"/v1/admin/audit?limit={limit}" + (f"&person={person}" if person else "")
        res = call("GET", path)
        for a in res["audit"]:
            print(f"#{a['sequence']} {a['at']} actor={a.get('actor') or ''} {a['event']} target={a.get('target') or ''} "
                  f"{json.dumps(a.get('result') or {}, ensure_ascii=False)}")
        return 0
    if cmd == "prune":
        if not confirm("依 audit_retention_days 清舊紀錄？", yes):
            return 1
        show(call("POST", "/v1/admin/audit/prune", {}))
        return 0
    print(f"不認得的指令：{cmd}\n", file=sys.stderr)
    print(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main())
