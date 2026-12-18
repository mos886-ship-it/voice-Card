#!/usr/bin/python3
"""S1 每日 PostgreSQL 備份＋還原驗證（root；systemd timer 呼叫）。

- pg_dump（custom format）→ /var/backups/dylan-s1-db/dylan-<時間>.dump
- 還原驗證：用 postgres 系統帳號把 dump 還原到臨時 DB，數 talk_contact_profiles／dylan_accounts.people 後刪掉臨時 DB
- 寫 /var/lib/dylan-s1/backup-status.json（s1_admin 摘要頁「備份」用：{schema_version:1, ok, finished_at}）
- 保留最近 KEEP 份（預設 14）；順便清掉 30 天前、且不是最新 5 份的舊部署備份 /var/backups/dylan-s1-*（不含 dylan-s1-db）
- 錯誤只寫型別，不寫 DSN／密碼
環境（systemd EnvironmentFile=/etc/dylan-s1/non-ai.env 提供 DSN）：
  DYLAN_ACCOUNT_PG_URL 或 DYLAN_TALK_PG；DYLAN_BACKUP_DIR；DYLAN_BACKUP_KEEP；DYLAN_DATA_DIR
"""
import datetime
import glob
import hashlib
import json
import os
import shutil
import subprocess
import sys
import time

DSN_ENV = ("DYLAN_ACCOUNT_PG_URL", "DYLAN_TALK_PG")
DSN_MAP = {"host": "PGHOST", "port": "PGPORT", "dbname": "PGDATABASE", "user": "PGUSER",
           "password": "PGPASSWORD", "sslmode": "PGSSLMODE", "options": "PGOPTIONS"}
CLEAN_ENV = {"PATH": os.environ.get("PATH", "/usr/bin:/bin"), "LANG": "C.UTF-8"}


def pg_env():
    """DSN → PG* 環境變數（不把 DSN 放進命令列，避免 /proc 洩漏密碼）。"""
    dsn = ""
    for name in DSN_ENV:
        dsn = os.environ.get(name, "").strip()
        if dsn:
            break
    if not dsn:
        raise RuntimeError("missing_dsn")
    if "=" in dsn:
        from psycopg.conninfo import conninfo_to_dict
        info = conninfo_to_dict(dsn)
    else:   # postgresql:// URI
        from psycopg.conninfo import conninfo_to_dict
        info = conninfo_to_dict(dsn)
    env = {k: v for k, v in os.environ.items() if not k.startswith("PG")}
    env["PATH"] = os.environ.get("PATH", "/usr/bin:/bin")
    env["LANG"] = "C.UTF-8"
    for key, env_name in DSN_MAP.items():
        if info.get(key) not in (None, ""):
            env[env_name] = str(info[key])
    return env


def prune_deploy_backups(root=None, keep_days=30, keep_min=5):
    """清 /var/backups/dylan-s1-*（部署舊檔備份）中：超過 keep_days 且不是最新 keep_min 份的。回傳刪掉的名字。"""
    root = root or os.environ.get("DYLAN_BACKUP_ROOT", "/var/backups")
    keep_days = float(os.environ.get("DYLAN_BACKUP_PRUNE_DAYS", keep_days))
    try:
        names = os.listdir(root)
    except OSError:
        return []
    cands = []
    for name in names:
        if not name.startswith("dylan-s1-") or name == "dylan-s1-db":
            continue
        p = os.path.join(root, name)
        if os.path.islink(p) or not os.path.isdir(p):
            continue
        try:
            cands.append((os.path.getmtime(p), p))
        except OSError:
            pass
    cands.sort(reverse=True)
    now = time.time()
    removed = []
    for i, (mtime, p) in enumerate(cands):
        if i < keep_min:
            continue
        if now - mtime > keep_days * 86400:
            shutil.rmtree(p, ignore_errors=True)
            removed.append(os.path.basename(p))
    return removed


def write_status(path, ok, **extra):
    doc = {"schema_version": 1, "ok": bool(ok),
           "finished_at": datetime.datetime.now(datetime.timezone.utc).isoformat(timespec="seconds"),
           **extra}
    tmp = path + ".tmp"
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(doc, f, ensure_ascii=False)
    os.chmod(tmp, 0o600)
    os.replace(tmp, path)


def _run(cmd, env=None):
    subprocess.run(cmd, check=True, capture_output=True, text=True, env=env or CLEAN_ENV)


def _psql_postgres(db, sql):
    return subprocess.run(["runuser", "-u", "postgres", "--", "psql", "-tAc", sql, db],
                          check=True, capture_output=True, text=True, env=CLEAN_ENV).stdout.strip()


def main():
    backup_dir = os.environ.get("DYLAN_BACKUP_DIR", "/var/backups/dylan-s1-db")
    keep = int(os.environ.get("DYLAN_BACKUP_KEEP", "14"))
    data_dir = os.environ.get("DYLAN_DATA_DIR", "/var/lib/dylan-s1")
    status_path = os.path.join(data_dir, "backup-status.json")
    if os.geteuid() != 0:
        print("要 root 執行（systemd service）", file=sys.stderr)
        return 1
    ts = time.strftime("%Y%m%d-%H%M%S")
    out = os.path.join(backup_dir, f"dylan-{ts}.dump")
    tmp = out + ".tmp"
    verify_db = f"dylan_restore_check_{ts.replace('-', '_')}"
    created = False
    try:
        pg_env_vars = pg_env()
        os.makedirs(backup_dir, exist_ok=True)
        os.chmod(backup_dir, 0o700)
        _run(["pg_dump", "--format=custom", "--file", tmp], env=pg_env_vars)
        os.chmod(tmp, 0o600)
        os.replace(tmp, out)

        # 還原驗證（postgres 系統帳號、獨立臨時 DB）
        _run(["runuser", "-u", "postgres", "--", "createdb", verify_db])
        created = True
        try:
            # 用 stdin 把 dump 餵給 pg_restore：備份檔／目錄是 root 0700/0600，postgres 帳號讀不到路徑。
            with open(out, "rb") as fh:
                subprocess.run(["runuser", "-u", "postgres", "--", "pg_restore", "--no-owner",
                                "--no-privileges", "--exit-on-error", "--dbname", verify_db],
                               stdin=fh, check=True, capture_output=True, text=True, env=CLEAN_ENV)
            schema = _psql_postgres(
                verify_db, "SELECT schemaname FROM pg_tables WHERE tablename='talk_contact_profiles' LIMIT 1")
            if not schema:
                raise RuntimeError("restore_missing_talk_schema")
            counts = _psql_postgres(
                verify_db,
                f'SELECT (SELECT count(*) FROM dylan_accounts.people), '
                f'(SELECT count(*) FROM "{schema}".talk_contact_profiles)')
        finally:
            if created:
                subprocess.run(["runuser", "-u", "postgres", "--", "dropdb", "--if-exists", verify_db],
                               capture_output=True, env=CLEAN_ENV)

        with open(out, "rb") as f:
            digest = hashlib.sha256(f.read()).hexdigest()
        dumps = sorted(glob.glob(os.path.join(backup_dir, "dylan-*.dump")))
        for old in dumps[:-keep]:
            try:
                os.unlink(old)
            except OSError:
                pass
        pruned = prune_deploy_backups()
        write_status(status_path, True, file=os.path.basename(out), bytes=os.path.getsize(out),
                     sha256=digest, restore_ok=True, keep=keep, pruned_deploy_backups=pruned)
        print("backup ok:", os.path.basename(out), "counts(people,contacts)=", counts,
              ("pruned=" + ",".join(pruned)) if pruned else "")
        return 0
    except Exception as e:   # noqa: BLE001
        try:
            os.unlink(tmp)
        except OSError:
            pass
        detail = ""
        stderr = getattr(e, "stderr", None)
        if isinstance(stderr, str) and stderr.strip():
            detail = " / ".join(line.strip() for line in stderr.strip().splitlines()[-3:])[:300]
        write_status(status_path, False, error=type(e).__name__, error_detail=detail)
        print("backup failed:", type(e).__name__, detail, file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
