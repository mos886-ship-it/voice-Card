"""Import a quiesced JSON chat snapshot into a new PostgreSQL relational schema."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import sys

import psycopg
from psycopg import sql

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from talk_store import PgStore, RelationalPgStore


def read_snapshot(path, key):
    def distinct(pairs):
        obj = dict(pairs)
        if len(obj) != len(pairs):
            raise ValueError("duplicate JSON key")
        return obj

    with path.open(encoding="utf-8") as source:
        data = json.load(source, object_pairs_hook=distinct)
    if not isinstance(data, dict) or set(data) != {key} or not isinstance(data[key], dict):
        raise ValueError("unexpected snapshot structure")
    return data[key]


def digest(value):
    data = json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"), allow_nan=False)
    return hashlib.sha256(data.encode("utf-8")).hexdigest()


def use_schema(conn, schema):
    conn.execute("SELECT pg_catalog.set_config('search_path', %s, true)", (schema,))


def migrate(snapshot_dir, dsn, schema):
    if not re.fullmatch(r"talk_[a-z0-9_]{1,58}", schema):
        raise ValueError("use a new talk_ schema with a lowercase ASCII name")
    contacts = read_snapshot(snapshot_dir / "talk_contacts.json", "contacts")
    groups = read_snapshot(snapshot_dir / "talk_groups.json", "groups")
    expected = digest({"contacts": contacts, "groups": groups})
    migration = Path(__file__).with_name("migrations") / "002_talk_relational.sql"
    with psycopg.connect(dsn) as conn, conn.transaction():
        # CREATE without IF NOT EXISTS makes retries safe even if the previous command committed.
        conn.execute(sql.SQL("CREATE SCHEMA {}").format(sql.Identifier(schema)))
        use_schema(conn, schema)
        legacy = PgStore(dsn, connect=lambda _dsn: conn)
        legacy.save_contacts(contacts)
        legacy.save_groups(groups)
        conn.execute(migration.read_text(encoding="utf-8"))
        relational = RelationalPgStore(dsn, connect=lambda _dsn: conn)
        restored = {"contacts": relational.load_contacts(), "groups": relational.load_groups()}
        if restored != {"contacts": contacts, "groups": groups} or digest(restored) != expected:
            raise ValueError("relational data does not match the source snapshot")

    return {
        "schema": schema, "contacts": len(contacts), "groups": len(groups),
        "messages": sum(len(group.get("msgs", [])) for group in groups.values()),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("snapshot_dir", type=Path, help="private directory containing both source JSON files")
    parser.add_argument("--schema", required=True, help="a new talk_ schema; an existing target is refused")
    args = parser.parse_args()
    dsn = os.environ.get("DYLAN_TALK_MIGRATION_PG", "")
    if not dsn:
        raise SystemExit("DYLAN_TALK_MIGRATION_PG is required.")
    try:
        result = migrate(args.snapshot_dir, dsn, args.schema)
    except (OSError, psycopg.Error, TypeError, ValueError, KeyError, AttributeError, RecursionError) as error:
        raise SystemExit(f"Import did not commit ({type(error).__name__}). No source data printed.") from None
    print(json.dumps(result, sort_keys=True))


if __name__ == "__main__":
    main()
