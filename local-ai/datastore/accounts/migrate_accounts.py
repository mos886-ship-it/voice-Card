"""S1 帳號資料層遷移工具（dylan_accounts）：只做檢查與套用，不刪欄位、不碰聊天資料。

順序（固定）：
  talk 基準 002_talk_relational → 003_talk_push_outbox（S1 資料層既有，本工具只檢查版本 3；
  全部用 current_schema／search_path 的相對名稱——正式 schema 是 DSN 指定的 talk_cutover_* 也可以）
  → dylan_accounts 001_accounts → 002_accounts_age → 003_accounts_admin
版本記在 dylan_accounts.schema_migrations（沒有這張表時依既有欄位推斷，不會重跑 001）。

連線字串（不從命令列帶、不印出）：DYLAN_ACCOUNT_PG_URL → DYLAN_TALK_PG（S1 服務環境）
→ PG_USER／PG_DB／PG_PASSWORD。

用法：
  python3 migrate_accounts.py --check      # 唯讀；印出目前版本與待套用清單
  python3 migrate_accounts.py --check --strict   # 有缺就 exit 1（預檢用）
  python3 migrate_accounts.py --apply      # 套用缺少的版本（每步單一交易）
"""
import argparse
import os
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ACCOUNTS = HERE
FILES = {1: "001_accounts.sql", 2: "002_accounts_age.sql", 3: "003_accounts_admin.sql",
         4: "004_accounts_campaigns.sql", 5: "005_accounts_audit_device.sql",
         6: "006_accounts_legacy_revoke.sql", 7: "007_accounts_incoming_invites.sql",
         8: "008_accounts_stickers.sql", 9: "009_accounts_dm_media.sql",
         10: "010_accounts_dm_media_files.sql", 11: "011_dm_media_group.sql",
         12: "012_accounts_friend_tokens_prefs.sql",
         13: "013_account_push_tokens.sql",
         14: "014_account_sound_prefs.sql",
         15: "015_account_blocks_call_log.sql",
         16: "016_a32_voice_media.sql"}
NAME = {1: "001_accounts", 2: "002_accounts_age", 3: "003_accounts_admin",
        4: "004_accounts_campaigns", 5: "005_accounts_audit_device",
        6: "006_accounts_legacy_revoke", 7: "007_accounts_incoming_invites",
        8: "008_accounts_stickers", 9: "009_accounts_dm_media",
        10: "010_accounts_dm_media_files", 11: "011_dm_media_group",
        12: "012_accounts_friend_tokens_prefs",
        13: "013_account_push_tokens",
        14: "014_account_sound_prefs",
        15: "015_account_blocks_call_log",
        16: "016_a32_voice_media"}
AGE_COLS = {("settings", "min_age"), ("people", "age_band"), ("people", "age_confirmed_at")}
ADMIN_COLS = {("settings", "invite_ttl_sec"), ("settings", "device_limit"),
              ("audit", "actor"), ("audit", "target"), ("audit", "result")}
CAMPAIGN_COLS = {("people", "campaign_id"), ("campaigns", "created_at")}
AUDIT_DEVICE_COLS = {("settings", "audit_retention_days"), ("devices", "platform"),
                     ("devices", "name"), ("devices", "last_used_at")}
LEGACY_REVOKE_COLS = {("people", "legacy_revoked_at")}
INCOMING_INVITE_COLS = {("incoming_invites", "from_person_id"), ("incoming_invites", "to_person_id"),
                        ("incoming_invites", "status"), ("incoming_invites", "created_at")}
STICKER_COLS = {("sticker_packs", "owner_person_id"), ("sticker_packs", "shared"),
                ("sticker_packs", "deleted_at"), ("sticker_files", "pack_id"),
                ("sticker_files", "sticker_id"), ("sticker_files", "png")}
DM_MEDIA_OLD_COLS = {("dm_media", "owner_person_id"), ("dm_media", "kind"), ("dm_media", "mime"),
                     ("dm_media", "data"), ("dm_media", "thumb"), ("dm_media", "bytes")}
DM_MEDIA_COLS = {("dm_media", "owner_person_id"), ("dm_media", "kind"), ("dm_media", "mime"),
                 ("dm_media", "thumb_bytes"), ("dm_media", "bytes"), ("dm_media", "created_at")}
A25_COLS = {("friend_tokens", "digest"), ("friend_tokens", "kind"), ("friend_tokens", "expires_at"),
            ("friend_tokens", "revoked_at"), ("friend_token_settings", "qr_paused"),
            ("prefs", "favorites"), ("prefs", "updated_at"),
            ("contact_hashes", "hash"), ("contact_hashes", "person_id")}
A26_COLS = {("push_tokens", "platform"), ("push_tokens", "token"), ("push_tokens", "env"),
            ("push_tokens", "call_enabled"), ("push_tokens", "video")}
A27_COLS = {("sound_prefs", "sounds"), ("sound_prefs", "updated_at")}
A30_A31_COLS = {("blocks", "blocker_id"), ("blocks", "blocked_id"), ("blocks", "created_at"),
                ("call_log", "call_id"), ("call_log", "member_contact"), ("call_log", "dir"),
                ("call_log", "kind"), ("call_log", "at"), ("call_log", "returned"),
                ("call_log", "reminded"), ("call_log", "participants"), ("call_log", "translated")}


class MigrateError(Exception):
    pass


def dsn_from_env():
    dsn = os.environ.get("DYLAN_ACCOUNT_PG_URL") or os.environ.get("DYLAN_TALK_PG") or None
    if not dsn:
        user, db, pw = (os.environ.get(k) for k in ("PG_USER", "PG_DB", "PG_PASSWORD"))
        if user and db and pw:
            dsn = f"host=127.0.0.1 dbname={db} user={user} password={pw}"
    return dsn


def connect(dsn=None):
    dsn = dsn or dsn_from_env()
    if not dsn:
        raise MigrateError("沒有連線設定（DYLAN_ACCOUNT_PG_URL／DYLAN_TALK_PG／PG_*）")
    try:
        import psycopg
    except ImportError:
        raise MigrateError("缺少 psycopg")
    try:
        return psycopg.connect(dsn, connect_timeout=5)
    except psycopg.Error:
        raise MigrateError("資料庫連不上（連線設定不印出）")


def _cols(conn, schema):
    rows = conn.execute(
        "SELECT table_name, column_name FROM information_schema.columns WHERE table_schema = %s",
        (schema,)).fetchall()
    return {(r[0], r[1]) for r in rows}


def inspect(conn):
    """回 (talk_version, has_outbox, present_versions, pending, warnings)。純唯讀後 rollback。"""
    cur = conn.cursor()
    try:
        cur.execute("SET TRANSACTION READ ONLY")
        has_talk = cur.execute("SELECT to_regclass('talk_schema_migrations') IS NOT NULL").fetchone()[0]
        talk_version = None
        if has_talk:
            talk_version = cur.execute("SELECT max(version) FROM talk_schema_migrations").fetchone()[0]
        has_outbox = cur.execute("SELECT to_regclass('talk_push_outbox') IS NOT NULL").fetchone()[0]
        has_accounts = cur.execute("SELECT to_regnamespace('dylan_accounts') IS NOT NULL").fetchone()[0]
        present, warnings = set(), []
        if has_accounts:
            cols = _cols(conn, "dylan_accounts")
            has_v1 = {("settings", "issuing"), ("people", "contact_id"), ("devices", "credential_digest")} <= cols
            if has_v1:
                present.add(1)
            if AGE_COLS <= cols:
                present.add(2)
            if ADMIN_COLS <= cols:
                present.add(3)
            if CAMPAIGN_COLS <= cols:
                present.add(4)
            if AUDIT_DEVICE_COLS <= cols:
                present.add(5)
            if LEGACY_REVOKE_COLS <= cols:
                present.add(6)
            if INCOMING_INVITE_COLS <= cols:
                present.add(7)
            if STICKER_COLS <= cols:
                present.add(8)
            dm_cols = {column for table, column in cols if table == "dm_media"}
            if {"owner_person_id", "kind", "mime", "bytes"} <= dm_cols and \
                    ({"data", "thumb"} <= dm_cols or "thumb_bytes" in dm_cols):
                present.add(9)
            if {"owner_person_id", "kind", "mime", "bytes", "thumb_bytes"} <= dm_cols and \
                    "data" not in dm_cols and "thumb" not in dm_cols:
                present.add(10)
            if "group_gid" in dm_cols and "thumb_bytes" in dm_cols and "data" not in dm_cols:
                present.add(11)
            if A25_COLS <= cols:
                present.add(12)
            if A26_COLS <= cols:
                present.add(13)
            if A27_COLS <= cols:
                present.add(14)
            if A30_A31_COLS <= cols:
                present.add(15)
            try:
                vrow = cur.execute(
                    "SELECT pg_get_constraintdef(oid) FROM pg_constraint "
                    "WHERE conrelid = 'dylan_accounts.dm_media'::regclass AND contype = 'c' "
                    "AND conname = 'dm_media_kind_check'").fetchone()
            except Exception:
                vrow = None
            if vrow and "voice" in str(vrow[0]):
                present.add(16)
            if ("schema_migrations", "version") in cols:
                recorded = {r[0] for r in cur.execute(
                    "SELECT version FROM dylan_accounts.schema_migrations").fetchall()}
                if recorded != present:
                    warnings.append(f"紀錄 {sorted(recorded)} 與實際欄位 {sorted(present)} 不一致")
            elif present:
                warnings.append("schema_migrations 尚未建立（--apply 會補記錄推斷結果）")
        pending = sorted(set(FILES) - present)
        if talk_version != 3 or not has_outbox:
            warnings.append("目前 search_path 的聊天 schema 不是 v3 或缺 talk_push_outbox（001_accounts 前置不成立）")
        return talk_version, has_outbox, present, pending, warnings
    finally:
        conn.rollback()


def print_status(result):
    talk_version, has_outbox, present, pending, warnings = result
    print("talk_schema:", f"v{talk_version}" if talk_version else "missing", "| push_outbox:", "yes" if has_outbox else "no")
    if present:
        print("dylan_accounts:", " ".join(f"v{v}={NAME[v]}" for v in sorted(present)))
    else:
        print("dylan_accounts: absent")
    print("pending:", ", ".join(NAME[v] for v in pending) if pending else "none")
    for w in warnings:
        print("warning:", w)


def _ensure_migrations_table(cur):
    cur.execute("CREATE TABLE IF NOT EXISTS dylan_accounts.schema_migrations ("
                "version integer PRIMARY KEY, applied_at timestamptz NOT NULL DEFAULT now())")


def apply(conn):
    """套用缺少的版本；每步一個交易。回傳已套用的版本清單。"""
    talk_version, has_outbox, present, pending, _ = inspect(conn)
    if talk_version != 3 or not has_outbox:
        raise MigrateError("目前 search_path 的聊天 schema 必須先是 v3（002_talk_relational→003_talk_push_outbox）")
    applied = []
    with conn.transaction():
        cur = conn.cursor()
        if 1 not in present:
            cur.execute((ACCOUNTS / FILES[1]).read_text(encoding="utf-8"))
            _ensure_migrations_table(cur)
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (1) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(1)
        else:
            _ensure_migrations_table(cur)
            for v in sorted(present):
                cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (%s) "
                            "ON CONFLICT (version) DO NOTHING", (v,))
        if 2 not in present:
            cols = _cols(conn, "dylan_accounts")
            if AGE_COLS & cols and not AGE_COLS <= cols:
                raise MigrateError("年齡欄位部分存在（002_accounts_age 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[2]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (2) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(2)
        if 3 not in present:
            cols = _cols(conn, "dylan_accounts")
            if ADMIN_COLS & cols and not ADMIN_COLS <= cols:
                raise MigrateError("管理欄位部分存在（003_accounts_admin 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[3]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (3) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(3)
        if 4 not in present:
            cols = _cols(conn, "dylan_accounts")
            if CAMPAIGN_COLS & cols and not CAMPAIGN_COLS <= cols:
                raise MigrateError("招募欄位部分存在（004_accounts_campaigns 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[4]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (4) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(4)
        if 5 not in present:
            cols = _cols(conn, "dylan_accounts")
            if AUDIT_DEVICE_COLS & cols and not AUDIT_DEVICE_COLS <= cols:
                raise MigrateError("裝置資訊欄位部分存在（005_accounts_audit_device 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[5]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (5) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(5)
        if 6 not in present:
            cols = _cols(conn, "dylan_accounts")
            if LEGACY_REVOKE_COLS & cols and not LEGACY_REVOKE_COLS <= cols:
                raise MigrateError("舊憑證欄位部分存在（006_accounts_legacy_revoke 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[6]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (6) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(6)
        if 7 not in present:
            cols = _cols(conn, "dylan_accounts")
            if INCOMING_INVITE_COLS & cols and not INCOMING_INVITE_COLS <= cols:
                raise MigrateError("邀請佇列欄位部分存在（007_accounts_incoming_invites 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[7]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (7) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(7)
        if 8 not in present:
            cols = _cols(conn, "dylan_accounts")
            if STICKER_COLS & cols and not STICKER_COLS <= cols:
                raise MigrateError("貼圖表欄位部分存在（008_accounts_stickers 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[8]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (8) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(8)
        if 9 not in present:
            cols = _cols(conn, "dylan_accounts")
            if DM_MEDIA_COLS & cols and not DM_MEDIA_COLS <= cols:
                raise MigrateError("媒體表欄位部分存在（009_accounts_dm_media 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[9]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (9) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(9)
        if 10 not in present:
            cols = _cols(conn, "dylan_accounts")
            dm_cols = {column for table, column in cols if table == "dm_media"}
            if "thumb_bytes" in dm_cols and "data" not in dm_cols:
                pass
            elif DM_MEDIA_OLD_COLS & cols and not DM_MEDIA_OLD_COLS <= cols:
                raise MigrateError("媒體表欄位部分存在（010_accounts_dm_media_files 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[10]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (10) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(10)
        if 11 not in present:
            cols = _cols(conn, "dylan_accounts")
            dm_cols = {column for table, column in cols if table == "dm_media"}
            if dm_cols and "thumb_bytes" not in dm_cols:
                raise MigrateError("媒體表還是舊格式（011 前要先用 010 轉換）")
            cur.execute((ACCOUNTS / FILES[11]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (11) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(11)
        if 12 not in present:
            cols = _cols(conn, "dylan_accounts")
            if A25_COLS & cols and not A25_COLS <= cols:
                raise MigrateError("A25 欄位部分存在（012_accounts_friend_tokens_prefs 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[12]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (12) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(12)
        if 13 not in present:
            cols = _cols(conn, "dylan_accounts")
            if A26_COLS & cols and not A26_COLS <= cols:
                raise MigrateError("A26 欄位部分存在（013_account_push_tokens 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[13]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (13) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(13)
        if 14 not in present:
            cols = _cols(conn, "dylan_accounts")
            if A27_COLS & cols and not A27_COLS <= cols:
                raise MigrateError("A27 欄位部分存在（014_account_sound_prefs 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[14]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (14) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(14)
        if 15 not in present:
            cols = _cols(conn, "dylan_accounts")
            if A30_A31_COLS & cols and not A30_A31_COLS <= cols:
                raise MigrateError("A30／A31 欄位部分存在（015_account_blocks_call_log 半套）——先人工檢查")
            cur.execute((ACCOUNTS / FILES[15]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (15) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(15)
        if 16 not in present:
            cur.execute((ACCOUNTS / FILES[16]).read_text(encoding="utf-8"))
            cur.execute("INSERT INTO dylan_accounts.schema_migrations (version) VALUES (16) "
                        "ON CONFLICT (version) DO NOTHING")
            applied.append(16)
    return applied


def main(argv=None):
    ap = argparse.ArgumentParser(description="S1 帳號資料層遷移（dylan_accounts）")
    g = ap.add_mutually_exclusive_group(required=True)
    g.add_argument("--check", action="store_true", help="唯讀檢查")
    g.add_argument("--apply", action="store_true", help="套用缺少的遷移")
    ap.add_argument("--strict", action="store_true", help="--check 時有缺就 exit 1")
    args = ap.parse_args(argv)
    try:
        conn = connect()
        try:
            if args.check:
                result = inspect(conn)
                print_status(result)
                _, _, _, pending, warnings = result
                if args.strict and (pending or any("不是 v3" in w for w in warnings)):
                    return 1
                return 0
            applied = apply(conn)
            result = inspect(conn)
            print("applied:", ", ".join(NAME[v] for v in applied) if applied else "none")
            print_status(result)
            return 0
        finally:
            conn.close()
    except MigrateError as e:
        print("error:", e, file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
