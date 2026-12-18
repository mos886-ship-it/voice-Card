"""Exercise backup and restore with synthetic data in a disposable PostgreSQL cluster."""

import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
import math
from pathlib import Path
import secrets
import subprocess
import tempfile
import time

import psycopg
from psycopg.conninfo import make_conninfo
from psycopg.types.json import Jsonb


TABLES = (
    "talk_contacts", "talk_groups", "talk_contact_profiles", "talk_contact_relationships",
    "talk_group_headers", "talk_group_members", "talk_group_messages", "talk_group_reads",
    "talk_group_reactions", "talk_schema_migrations",
)


def command(*args):
    return subprocess.run(args, check=True, capture_output=True, text=True).stdout.strip()


def device(path):
    return command("findmnt", "-n", "-o", "SOURCE", "--target", str(path))


def verify_disk(path, rotating):
    source = device(path)
    rotation = command("lsblk", "-dnro", "ROTA", source)
    if rotation != str(rotating):
        raise ValueError(f"{path} is not on the requested disk type")
    return source


def snapshot(disks):
    cpu = list(map(int, Path("/proc/stat").read_text().splitlines()[0].split()[1:9]))
    memory = {line.split()[0].rstrip(":"): int(line.split()[1])
              for line in Path("/proc/meminfo").read_text().splitlines()}
    disk_names = {item: Path(item).name for item in disks}
    io = {}
    for line in Path("/proc/diskstats").read_text().splitlines():
        fields = line.split()
        if fields[2] in disk_names.values():
            io[fields[2]] = {"read_sectors": int(fields[5]), "write_sectors": int(fields[9]),
                             "busy_ms": int(fields[12])}
    return time.monotonic(), cpu, memory, io


def load_guard(initial):
    load = float(Path("/proc/loadavg").read_text().split()[0])
    if load > max(3.0, initial + 1.5):
        raise RuntimeError("Host load exceeded the rehearsal guard")
    memory = snapshot(())[2]
    if memory["MemAvailable"] < 4 * 1024**2:
        raise RuntimeError("Available host RAM fell below 4 GiB")


def summarize(before, after, memory_samples):
    elapsed = after[0] - before[0]
    cpu = [end - start for start, end in zip(before[1], after[1])]
    return {
        "elapsed_seconds": round(elapsed, 3),
        "host_cpu_busy_pct": round(100 * (sum(cpu) - cpu[3] - cpu[4]) / max(sum(cpu), 1), 2),
        "host_io_wait_pct": round(100 * cpu[4] / max(sum(cpu), 1), 2),
        "host_ram_available_min_mib": round(min(m["MemAvailable"] for m in memory_samples) / 1024, 1),
        "host_swap_used_start_mib": (before[2]["SwapTotal"] - before[2]["SwapFree"]) // 1024,
        "host_swap_used_end_mib": (after[2]["SwapTotal"] - after[2]["SwapFree"]) // 1024,
        "disk_deltas": {
            disk: {
                "read_mib": round((end["read_sectors"] - before[3][disk]["read_sectors"]) / 2048, 3),
                "write_mib": round((end["write_sectors"] - before[3][disk]["write_sectors"]) / 2048, 3),
                "busy_pct": round((end["busy_ms"] - before[3][disk]["busy_ms"]) / elapsed / 10, 2),
            }
            for disk, end in after[3].items()
        },
    }


def fingerprint(dsn):
    result = {}
    with psycopg.connect(dsn, options="-c timezone=UTC") as conn:
        for table in TABLES:
            digest = hashlib.sha256()
            count = 0
            with conn.cursor(name="digest_rows") as cursor:
                cursor.execute(f"SELECT to_jsonb(t)::text FROM {table} t ORDER BY 1")
                for row, in cursor:
                    digest.update(row.encode("utf-8") + b"\n")
                    count += 1
            result[table] = {"rows": count, "sha256": digest.hexdigest()}
    return result


def populate(dsn, root):
    import sys

    sys.path.insert(0, str(root))
    from talk_store import PgStore

    store = PgStore(dsn)
    with store.conn:
        store.save_contacts({
            "fixture-a": {"name": "合成 A", "hash": "fixture-a", "peers": ["fixture-b"]},
            "fixture-b": {"name": "合成 B", "hash": "fixture-b", "peers": ["fixture-a"]},
        })
        store.save_groups({
            f"fixture-{group}": {
                "id": f"fixture-{group}", "owner": "fixture-a", "members": ["fixture-a", "fixture-b"],
                "invited": [], "seq": 250, "reads": {"fixture-a": 20}, "reacts": {"10": {"fixture-b": "👍"}},
                "msgs": [{"seq": seq, "from": "fixture-a", "kind": "text", "at": 1_000_000 + seq,
                          "text": secrets.token_hex(520)} for seq in range(1, 251)],
            }
            for group in range(40)
        })
        migration = root / "datastore/migrations/002_talk_relational.sql"
        store.conn.execute(migration.read_text(encoding="utf-8"))


def p95(values):
    return round(sorted(values)[math.ceil(len(values) * .95) - 1], 3)


def benchmark(dsn, disks, duration, backup, guard, root):
    import sys

    sys.path.insert(0, str(root))
    from talk_store import RelationalPgStore

    store = RelationalPgStore(dsn)
    saved = store.load_groups()
    group = saved["fixture-0"]
    reads, writes, memory = [], [], []
    with store.conn, ThreadPoolExecutor(max_workers=1) as executor:
        before = snapshot(disks)
        deadline = before[0] + duration
        job = None
        next_backup = before[0]
        count = 0
        overlaps = 0
        dump_seconds = []
        while time.monotonic() < deadline:
            guard()
            if job is not None and job.done():
                dump_seconds.append(job.result())
                job = None
            if backup and job is None and time.monotonic() >= next_backup:
                job = executor.submit(backup)
                next_backup = time.monotonic() + 1
            if job is not None and not job.done():
                overlaps += 1
            start = time.monotonic()
            with store.conn.transaction():
                row = store.conn.execute(
                    "SELECT body FROM talk_group_messages WHERE group_id = %s ORDER BY position DESC LIMIT 1",
                    ("fixture-0",),
                ).fetchone()
                if row is None:
                    raise AssertionError("Fixture group messages missing")
            reads.append((time.monotonic() - start) * 1000)
            start = time.monotonic()
            group["reads"]["fixture-a"] = count + 21
            store.save_groups(saved)
            writes.append((time.monotonic() - start) * 1000)
            count += 1
            memory.append(snapshot(())[2])
            time.sleep(max(0, .1 - (time.monotonic() - start) - reads[-1] / 1000))
        if job is not None:
            dump_seconds.append(job.result())
        after = snapshot(disks)
    return dict(summarize(before, after, memory), read_p95_ms=p95(reads), write_p95_ms=p95(writes),
                samples=count, operations_started_during_dump=overlaps, background_dump_seconds=dump_seconds)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ssd", type=Path, required=True)
    parser.add_argument("--hdd", type=Path, required=True)
    parser.add_argument("--seconds", type=int, choices=range(3, 16), default=5)
    parser.add_argument("--pg-bin", type=Path, default=Path("/usr/lib/postgresql/18/bin"))
    args = parser.parse_args()
    ssd = verify_disk(args.ssd, 0)
    hdd = verify_disk(args.hdd, 1)
    root = Path(__file__).resolve().parents[1]
    initial_load = float(Path("/proc/loadavg").read_text().split()[0])

    def guard():
        load_guard(initial_load)

    guard()
    with tempfile.TemporaryDirectory(prefix="dylan-rehearsal-", dir=args.ssd) as work, \
         tempfile.TemporaryDirectory(prefix="dylan-rehearsal-", dir=args.hdd) as backup_dir, \
         tempfile.TemporaryDirectory(prefix="dylan-pg-socket-") as sock:
        data = Path(work) / "data"
        archive = Path(backup_dir) / "fixture.dump"

        def pg(binary, *params):
            return command(str(args.pg_bin / binary), *map(str, params))

        def dump(path):
            start = time.monotonic()
            pg("pg_dump", "--format=custom", "--compress=0", "--file", path, src)
            return round(time.monotonic() - start, 3)

        pg("initdb", "-D", data, "--username=fixture_admin", "--auth-local=trust",
           "--auth-host=reject", "--locale=C.UTF-8")
        try:
            pg("pg_ctl", "-D", data, "-l", Path(work) / "postgres.log", "-w", "start",
               "-o", f"-c listen_addresses= -c unix_socket_directories={sock} "
                     "-c port=55486 -c shared_buffers=32MB -c max_connections=8")
            guard()
            admin = make_conninfo(host=sock, port=55486, user="fixture_admin", dbname="postgres")
            with psycopg.connect(admin, autocommit=True) as conn:
                conn.execute("CREATE DATABASE source_fixture")
                conn.execute("CREATE DATABASE restored_fixture")
            src = make_conninfo(admin, dbname="source_fixture")
            dst = make_conninfo(admin, dbname="restored_fixture")
            populate(src, root)
            before = fingerprint(src)
            dump_seconds = dump(archive)
            guard()
            start = time.monotonic()
            pg("pg_restore", "--exit-on-error", "--single-transaction", "--dbname", dst, archive)
            restore_seconds = round(time.monotonic() - start, 3)
            if fingerprint(dst) != before or fingerprint(src) != before:
                raise AssertionError("Restore and original data must match the source baseline")
            baseline = benchmark(src, (ssd, hdd), args.seconds, None, guard, root)
            mixed = benchmark(src, (ssd, hdd), args.seconds,
                              lambda: dump(Path(backup_dir) / "background.dump"), guard, root)
            print(json.dumps({
                "ssd_device": ssd, "hdd_device": hdd, "archive_bytes": archive.stat().st_size,
                "dump_seconds": dump_seconds, "restore_seconds": restore_seconds,
                "restored_and_original_match": True, "table_fingerprints": before,
                "chat_only": baseline, "chat_and_backup": mixed,
            }, indent=2))
        finally:
            if (data / "postmaster.pid").exists():
                pg("pg_ctl", "-D", data, "-m", "fast", "-w", "stop")


if __name__ == "__main__":
    main()
