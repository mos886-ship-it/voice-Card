"""Basic end-to-end check with private PostgreSQL, Redis and a loopback Kafka broker."""

import argparse
from collections import Counter
import os
from pathlib import Path
import queue
import socket
import subprocess
import sys
import tempfile
import time

import psycopg
from confluent_kafka import Producer
from confluent_kafka.admin import AdminClient, NewTopic
from redis import Redis, RedisError

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
import talk
from talk_outbox import start_worker
from talk_presence import KEY_PREFIX, Presence
from talk_store import PgStore, RelationalPgStore


def run(*cmd, env=None):
    return subprocess.run(cmd, env=env, capture_output=True, text=True, check=True).stdout.strip()


def wait_until(check, *, timeout=20):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if value := check():
            return value
        time.sleep(.15)
    raise RuntimeError("Timed out waiting for fixture state")


def ports():
    with socket.socket() as broker, socket.socket() as controller:
        for sock in (broker, controller):
            sock.bind(("127.0.0.1", 0))
        return broker.getsockname()[1], controller.getsockname()[1]


def stop_process(process):
    if process and process.poll() is None:
        process.terminate()
        try:
            process.wait(timeout=20)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait()


def rehearse(work, pg, kafka):
    pgdata = work / "postgres"
    pg_socket = work / "pg-socket"
    pg_socket.mkdir()
    run(pg/"initdb", "-D", pgdata, "-U", "fixture_admin", "--auth-local=trust",
        "--auth-host=reject", "--locale=C.UTF-8")
    run(pg/"pg_ctl", "-D", pgdata, "-l", work/"postgres.log", "-w", "start",
        "-o", f"-c listen_addresses= -c unix_socket_directories={pg_socket} -c port=55487")
    redis_socket = work / "redis.sock"
    redis_process = subprocess.Popen(["redis-server", "--port", "0", "--unixsocket", str(redis_socket),
                                      "--unixsocketperm", "700", "--save", "", "--appendonly", "no"],
                                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    broker = None
    worker = None
    try:
        redis = Redis(unix_socket_path=str(redis_socket), socket_timeout=.2)
        def ready_redis():
            try:
                return redis.ping()
            except RedisError:
                return False
        wait_until(ready_redis)
        dsn = f"host={pg_socket} port=55487 user=fixture_admin dbname=postgres"
        with PgStore(dsn).conn as conn:
            for migration in ("002_talk_relational.sql", "003_talk_push_outbox.sql"):
                conn.execute((ROOT/"datastore/migrations"/migration).read_text())

        broker_port, controller_port = ports()
        address = f"127.0.0.1:{broker_port}"
        config = work / "broker.properties"
        config.write_text(f"""process.roles=broker,controller
node.id=1
controller.quorum.bootstrap.servers=127.0.0.1:{controller_port}
listeners=PLAINTEXT://{address},CONTROLLER://127.0.0.1:{controller_port}
advertised.listeners=PLAINTEXT://{address}
listener.security.protocol.map=PLAINTEXT:PLAINTEXT,CONTROLLER:PLAINTEXT
controller.listener.names=CONTROLLER
inter.broker.listener.name=PLAINTEXT
log.dirs={work/'kafka-data'}
num.partitions=1
offsets.topic.num.partitions=1
offsets.topic.replication.factor=1
transaction.state.log.replication.factor=1
transaction.state.log.min.isr=1
group.initial.rebalance.delay.ms=0
auto.create.topics.enable=false
""")
        java = {**os.environ, "KAFKA_HEAP_OPTS": "-Xms256m -Xmx512m", "LOG_DIR": str(work/"logs")}
        storage = kafka/"kafka-storage.sh"
        cluster = run(storage, "random-uuid", env=java)
        run(storage, "format", "--standalone", "-t", cluster, "-c", config, env=java)
        def boot_broker():
            with (work/"broker.log").open("ab") as output:
                return subprocess.Popen([kafka/"kafka-server-start.sh", config], env=java,
                                        stdout=output, stderr=subprocess.STDOUT)
        def ready_broker():
            try:
                return AdminClient({"bootstrap.servers": address, "log_level": 0}).list_topics(timeout=.5).brokers
            except Exception:
                return None
        broker = boot_broker()
        wait_until(ready_broker)
        topic = "synthetic-chat-push"
        admin = AdminClient({"bootstrap.servers": address, "log_level": 0})
        admin.create_topics(
            [NewTopic(topic, num_partitions=1, replication_factor=1)]
        )[topic].result(timeout=10)

        events = queue.Queue()
        calls = Counter()
        def provider(target, payload):
            assert target["t"] == "synthetic-push"
            calls[payload["seq"]] += 1
            events.put(payload["seq"])
            return "ok"

        store = RelationalPgStore(dsn)
        rooms = talk.Rooms(store=store, presence=Presence(redis, RedisError), chat_outbox=True)
        first = rooms.register("", "Fixture A", "en", dev="a")["contact"]
        second = rooms.register("", "Fixture B", "en", dev="b", invited_by=first["id"])["contact"]
        rooms.set_push(second["token"], "fcm", "synthetic-push", chat=True)
        group = rooms.open_dm(first["token"], second["id"])["id"]

        other = talk.Rooms(store=RelationalPgStore(dsn), presence=Presence(redis, RedisError))
        assert other.presence(first["token"], [second["id"]])["peers"][second["id"]]["online"]
        assert redis.ttl(KEY_PREFIX + second["id"]) > 0
        print("Redis: two Rooms share online state with expiry.", flush=True)

        with psycopg.connect(dsn, autocommit=True) as conn:
            before = conn.execute("SELECT count(*) FROM talk_group_messages WHERE group_id = %s",
                                  (group,)).fetchone()
            conn.execute("ALTER TABLE talk_push_outbox ADD CONSTRAINT reject_fixture CHECK (false)")
            try:
                rooms.group_post(first["token"], group, {"text": "must roll back"})
            except psycopg.errors.CheckViolation:
                pass
            else:
                raise AssertionError("A failed outbox insert must abort the chat write")
            assert conn.execute("SELECT count(*) FROM talk_group_messages WHERE group_id = %s",
                                (group,)).fetchone() == before
            assert conn.execute("SELECT count(*) FROM talk_push_outbox").fetchone() == (0,)
            assert all(message.get("text") != "must roll back" for message in rooms.groups[group]["msgs"])
            conn.execute("ALTER TABLE talk_push_outbox DROP CONSTRAINT reject_fixture")
        print("PostgreSQL: a failed outbox insert rolls back the chat message.", flush=True)

        worker = start_worker(dsn, address, topic, provider, lambda _: None)
        one = rooms.group_post(first["token"], group, {"text": "before outage"})["seq"]
        assert events.get(timeout=20) == one
        with psycopg.connect(dsn, autocommit=True) as conn:
            def complete(seq):
                return conn.execute("""SELECT id FROM talk_push_outbox
                                        WHERE group_id = %s AND message_seq = %s AND completed_at IS NOT NULL""",
                                    (group, seq)).fetchone()
            event_id, = wait_until(lambda: complete(one))
            producer = Producer({"bootstrap.servers": address, "log_level": 0})
            producer.produce(topic, key=group, value=str(event_id))
            assert producer.flush(5) == 0
            stop_process(broker)
            broker = None
            two = rooms.group_post(first["token"], group, {"text": "during outage"})["seq"]
            assert conn.execute("SELECT 1 FROM talk_group_messages WHERE group_id = %s AND seq = %s",
                                (group, two)).fetchone()
            assert conn.execute("""SELECT published_at, completed_at FROM talk_push_outbox
                                   WHERE group_id = %s AND message_seq = %s""", (group, two)).fetchone() == (None, None)
            broker = boot_broker()
            wait_until(ready_broker)
            assert events.get(timeout=30) == two
            wait_until(lambda: complete(two))
            assert calls == {one: 1, two: 1}
        print("Kafka: live dispatch and replay deduplication passed; chat committed while broker stopped; queued push delivered after restart.", flush=True)
    finally:
        if worker:
            worker[0].set()
            worker[1].join(timeout=8)
        stop_process(broker)
        stop_process(redis_process)
        run(pg/"pg_ctl", "-D", pgdata, "-m", "fast", "-w", "stop")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pg-bin", type=Path, default=Path("/usr/lib/postgresql/18/bin"))
    parser.add_argument("--kafka-bin", type=Path, default=Path("/opt/kafka/bin"))
    args = parser.parse_args()
    os.umask(0o077)
    with tempfile.TemporaryDirectory(prefix="dylan-s1-outbox-") as directory:
        rehearse(Path(directory), args.pg_bin, args.kafka_bin)
