"""遠距對話（talk.py）的存檔層：聯絡人與群組放哪裡。

- JsonStore：原本的做法，talk_contacts.json＋talk_groups.json（預設，Mac 主機照舊）。
- PgStore：PostgreSQL（dylan-s1 資料層，見 交接/DATA_HOST.md）。第一階段每筆聯絡人／群組存成一列 JSONB，
  存檔時只寫有變的列（新增、修改、刪除），行為跟 JSON 檔完全一樣；之後的階段再把群組訊息拆成自己的表。

Rooms 一律在自己的鎖裡呼叫 save_*，所以這裡不用再管多執行緒的順序；PgStore 仍加一把鎖保護連線。
頭貼、照片中繼密文還是放檔案（跟 contacts_path 同一個資料夾）。

選 PostgreSQL：環境變數 DYLAN_TALK_PG（連線字串，例如 "host=127.0.0.1 dbname=dylan user=dylan"；
密碼用 PGPASSWORD 或 ~/.pgpass，不要寫進設定檔或 repo）。需要 python3-psycopg。
"""
from copy import deepcopy
import json
import os
import threading


def _dump(obj):
    return json.dumps(obj, ensure_ascii=False, sort_keys=True)


class JsonStore:
    def __init__(self, contacts_path):
        self.contacts_path = contacts_path
        self.groups_path = os.path.join(os.path.dirname(os.path.abspath(contacts_path)), "talk_groups.json")

    @staticmethod
    def _read(path, key):
        if not os.path.exists(path):
            return {}
        try:
            with open(path, encoding="utf-8") as f:
                return json.load(f).get(key, {})
        except (OSError, ValueError):
            return {}

    @staticmethod
    def _write(path, key, data):
        tmp = path + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump({key: data}, f, ensure_ascii=False)
        try:
            os.chmod(tmp, 0o600)
        except OSError:
            pass
        os.replace(tmp, path)

    def load_contacts(self):
        return self._read(self.contacts_path, "contacts")

    def save_contacts(self, contacts):
        self._write(self.contacts_path, "contacts", contacts)

    def load_groups(self):
        return self._read(self.groups_path, "groups")

    def save_groups(self, groups):
        self._write(self.groups_path, "groups", groups)

    def groups_bytes(self):
        try:
            return os.path.getsize(self.groups_path)
        except OSError:
            return 0


SCHEMA = """
CREATE TABLE IF NOT EXISTS talk_contacts (id text PRIMARY KEY, data jsonb NOT NULL, updated_at timestamptz NOT NULL DEFAULT now());
CREATE TABLE IF NOT EXISTS talk_groups   (id text PRIMARY KEY, data jsonb NOT NULL, updated_at timestamptz NOT NULL DEFAULT now());
"""
TABLES = {"contacts": "talk_contacts", "groups": "talk_groups"}


class PgStore:
    def __init__(self, dsn, connect=None):
        if connect is None:
            import psycopg
            connect = psycopg.connect
        self.conn = connect(dsn)
        self.lock = threading.Lock()
        self.last = {"contacts": {}, "groups": {}}   # id → 上次寫進去的 JSON 字串（比對有沒有變）
        with self.lock, self.conn.transaction():
            self.conn.execute(SCHEMA)

    def _load(self, kind):
        with self.lock:
            rows = self.conn.execute(f"SELECT id, data::text FROM {TABLES[kind]}").fetchall()
            self.conn.commit()
        out = {k: json.loads(v) for k, v in rows}
        self.last[kind] = {k: _dump(v) for k, v in out.items()}
        return out

    def _save(self, kind, data):
        now = {k: _dump(v) for k, v in data.items()}
        old = self.last[kind]
        changed = [(k, s) for k, s in now.items() if old.get(k) != s]
        gone = [k for k in old if k not in now]
        if not changed and not gone:
            return
        table = TABLES[kind]
        with self.lock, self.conn.transaction():
            if changed:
                with self.conn.cursor() as cur:
                    cur.executemany(
                        f"INSERT INTO {table} (id, data) VALUES (%s, %s::jsonb) "
                        "ON CONFLICT (id) DO UPDATE SET data = EXCLUDED.data, updated_at = now()", changed)
            if gone:
                self.conn.execute(f"DELETE FROM {table} WHERE id = ANY(%s)", (gone,))
        self.last[kind] = now

    def load_contacts(self):
        return self._load("contacts")

    def save_contacts(self, contacts):
        self._save("contacts", contacts)

    def load_groups(self):
        return self._load("groups")

    def save_groups(self, groups):
        self._save("groups", groups)

    def groups_bytes(self):
        with self.lock:
            n = self.conn.execute("SELECT pg_total_relation_size('talk_groups')").fetchone()[0]
            self.conn.commit()
        return int(n or 0)


class RelationalPgStore(PgStore):
    """Version 2 storage. Deploy the migration before enabling this backend."""

    PARENTS = {"contacts": ("talk_contact_profiles", "profile"),
               "groups": ("talk_group_headers", "metadata")}
    LISTS = {"contacts": ("talk_contact_relationships", "contact_id", "peer_id",
                          ("peers", "req_in", "req_out")),
             "groups": ("talk_group_members", "group_id", "contact_id", ("members", "invited"))}

    def __init__(self, dsn, connect=None):
        if connect is None:
            from psycopg import connect
        self.conn = connect(dsn)
        self.lock = threading.Lock()
        self.last = {"contacts": {}, "groups": {}}
        try:
            with self.conn.transaction():
                if not self.conn.execute(
                    "SELECT 1 FROM talk_schema_migrations WHERE version = 2"
                ).fetchone():
                    raise ValueError("PostgreSQL talk schema version 2 is required")
        except Exception:
            self.conn.close()
            raise

    def _load(self, kind):
        parent, column = self.PARENTS[kind]
        connection_table, owner, target, _ = self.LISTS[kind]
        # A single statement snapshot keeps headers and child rows consistent
        # even when another connection commits while the process is loading.
        group_columns = """
            , COALESCE((SELECT jsonb_agg(body ORDER BY position) FROM talk_group_messages
                        WHERE group_id = p.id), '[]')
            , COALESCE((SELECT jsonb_object_agg(contact_id, seq) FROM talk_group_reads
                        WHERE group_id = p.id), '{}')
            , COALESCE((SELECT jsonb_object_agg(seq, entries) FROM (
                SELECT seq, jsonb_object_agg(contact_id, emoji) AS entries
                  FROM talk_group_reactions WHERE group_id = p.id GROUP BY seq
              ) AS reactions), '{}')
        """ if kind == "groups" else ""
        with self.lock, self.conn.transaction():
            rows = self.conn.execute(f"""
                SELECT p.id, p.{column},
                       COALESCE((SELECT jsonb_object_agg(kind, entries) FROM (
                           SELECT kind, jsonb_agg({target} ORDER BY position) AS entries
                             FROM {connection_table} WHERE {owner} = p.id GROUP BY kind
                       ) AS lists), '{{}}')
                       {group_columns}
                FROM {parent} AS p
                """).fetchall()
            result = {}
            for key, header, lists, *group_values in rows:
                header.update(lists)
                for field, value in zip(("msgs", "reads", "reacts"), group_values):
                    if field in header or value:
                        header[field] = value
                result[key] = header
            self.last[kind] = deepcopy(result)
        return result

    def _save(self, kind, data, *, jobs=()):
        parent, column = self.PARENTS[kind]
        connection_table, owner, target, fields = self.LISTS[kind]
        with self.lock:
            old = self.last[kind]
            changed = {key: value for key, value in data.items() if old.get(key) != value}
            deleted = old.keys() - data.keys()
            if not changed and not deleted and not jobs:
                return
            with self.conn.transaction(), self.conn.cursor() as cursor:
                for key in sorted(set(changed) | deleted):
                    cursor.execute(f"SELECT 1 FROM {parent} WHERE id = %s FOR UPDATE", (key,))
                    if kind == "groups" and key in changed and key in old:
                        if self._save_reads_only(cursor, key, old[key], changed[key]):
                            continue
                    cursor.execute(f"DELETE FROM {connection_table} WHERE {owner} = %s", (key,))
                    if kind == "groups":
                        for table in ("talk_group_reactions", "talk_group_reads", "talk_group_messages"):
                            cursor.execute(f"DELETE FROM {table} WHERE group_id = %s", (key,))
                    if key in deleted:
                        cursor.execute(f"DELETE FROM {parent} WHERE id = %s", (key,))
                        continue

                    value = data[key]
                    header = value.copy()
                    for field in fields:
                        if field in header:
                            header[field] = []
                    if kind == "groups":
                        for field, empty in (("msgs", []), ("reads", {}), ("reacts", {})):
                            if field in header:
                                header[field] = empty
                    cursor.execute(
                        f"INSERT INTO {parent} (id, {column}) VALUES (%s, %s::jsonb) "
                        f"ON CONFLICT (id) DO UPDATE SET {column} = EXCLUDED.{column}",
                        (key, _dump(header)),
                    )
                    cursor.executemany(
                        f"INSERT INTO {connection_table} ({owner}, kind, position, {target}) "
                        "VALUES (%s, %s, %s, %s)",
                        [(key, field, pos, member) for field in fields
                         for pos, member in enumerate(value.get(field, []), 1)],
                    )
                    if kind == "groups":
                        self._save_group_children(cursor, key, value)
                if jobs:
                    from talk_outbox import enqueue
                    enqueue(cursor, jobs)
            for key in deleted:
                del old[key]
            old.update(deepcopy(changed))

    def save_groups_with_chat(self, groups, jobs):
        self._save("groups", groups, jobs=jobs)

    @staticmethod
    def _save_reads_only(cursor, key, previous, current):
        if "reads" not in current or (
            {field: value for field, value in previous.items() if field != "reads"}
            != {field: value for field, value in current.items() if field != "reads"}
        ):
            return False

        old_reads = previous.get("reads", {})
        new_reads = current["reads"]
        if "reads" not in previous:
            cursor.execute(
                "UPDATE talk_group_headers SET metadata = jsonb_set(metadata, '{reads}', '{}') WHERE id = %s",
                (key,),
            )
        removed = old_reads.keys() - new_reads.keys()
        if removed:
            cursor.execute(
                "DELETE FROM talk_group_reads WHERE group_id = %s AND contact_id = ANY(%s)",
                (key, sorted(removed)),
            )
        cursor.executemany(
            "INSERT INTO talk_group_reads (group_id, contact_id, seq) VALUES (%s, %s, %s) "
            "ON CONFLICT (group_id, contact_id) DO UPDATE SET seq = EXCLUDED.seq",
            [(key, contact, seq) for contact, seq in new_reads.items() if old_reads.get(contact) != seq],
        )
        return True

    @staticmethod
    def _save_group_children(cursor, key, group):
        cursor.executemany(
            "INSERT INTO talk_group_messages (group_id, seq, position, body) VALUES (%s, %s, %s, %s::jsonb)",
            [(key, msg.get("seq"), pos, _dump(msg)) for pos, msg in enumerate(group.get("msgs", []), 1)],
        )
        cursor.executemany(
            "INSERT INTO talk_group_reads (group_id, contact_id, seq) VALUES (%s, %s, %s)",
            [(key, reader, seq) for reader, seq in group.get("reads", {}).items()],
        )
        cursor.executemany(
            "INSERT INTO talk_group_reactions (group_id, seq, contact_id, emoji) VALUES (%s, %s, %s, %s)",
            [(key, int(seq), contact, emoji) for seq, entries in group.get("reacts", {}).items()
             for contact, emoji in entries.items()],
        )

    def groups_bytes(self):
        with self.lock, self.conn.transaction():
            return int(self.conn.execute("""
                SELECT pg_total_relation_size('talk_group_headers')
                     + pg_total_relation_size('talk_group_members')
                     + pg_total_relation_size('talk_group_messages')
                     + pg_total_relation_size('talk_group_reads')
                     + pg_total_relation_size('talk_group_reactions')
                """).fetchone()[0])


def from_env(contacts_path):
    """server.py 用：有設 DYLAN_TALK_PG 就用 PostgreSQL，不然照舊用 JSON 檔。"""
    dsn = os.environ.get("DYLAN_TALK_PG", "").strip()
    if not dsn:
        return JsonStore(contacts_path)
    if os.environ.get("DYLAN_TALK_PG_RELATIONAL") == "1":
        return RelationalPgStore(dsn)
    return PgStore(dsn)


def import_json(contacts_path, dsn):
    """把現有的 talk_contacts.json＋talk_groups.json 搬進 PostgreSQL（Mac 正式資料搬家用；不刪原檔）。"""
    src = JsonStore(contacts_path)
    with open(src.contacts_path, encoding="utf-8") as f:
        contacts = json.load(f)["contacts"]
    with open(src.groups_path, encoding="utf-8") as f:
        groups = json.load(f)["groups"]
    if not isinstance(contacts, dict) or not isinstance(groups, dict):
        raise ValueError("匯入來源的 contacts 和 groups 必須是物件")

    dst = PgStore(dsn)
    with dst.conn, dst.conn.transaction():
        for table in TABLES.values():
            dst.conn.execute(f"LOCK TABLE {table} IN SHARE ROW EXCLUSIVE MODE")
            if dst.conn.execute(f"SELECT 1 FROM {table} LIMIT 1").fetchone():
                raise ValueError("匯入目標已有資料，請使用空白的 PostgreSQL schema")
        dst.save_contacts(contacts)
        dst.save_groups(groups)
    return len(contacts), len(groups)


if __name__ == "__main__":
    import argparse
    ap = argparse.ArgumentParser(description="把 talk 的 JSON 檔匯入 PostgreSQL（連線字串讀 DYLAN_TALK_PG）")
    ap.add_argument("contacts_json", help="talk_contacts.json 的路徑（talk_groups.json 要在同一個資料夾）")
    a = ap.parse_args()
    dsn = os.environ.get("DYLAN_TALK_PG", "").strip()
    if not dsn:
        raise SystemExit("請先設定 DYLAN_TALK_PG")
    n_c, n_g = import_json(a.contacts_json, dsn)
    print(f"匯入完成：聯絡人 {n_c} 筆、群組 {n_g} 個")
