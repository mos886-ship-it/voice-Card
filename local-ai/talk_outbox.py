"""Persist chat notifications in PostgreSQL and forward their IDs through Kafka."""

import hashlib
import json
import os
import re
import threading
import time
from uuid import UUID, uuid4


def target_key(target):
    return hashlib.sha256(f"{target['p']}\0{target['t']}".encode()).hexdigest()


def enqueue(cursor, jobs):
    cursor.executemany("""
        INSERT INTO talk_push_outbox
            (id, group_id, message_seq, contact_id, target_key, payload, expires_at)
        VALUES (%s, %s, %s, %s, %s, %s::jsonb, now() + %s * interval '1 second')
        ON CONFLICT (group_id, message_seq, contact_id, target_key) DO NOTHING
    """, [
        (uuid4(), payload["gid"], payload["seq"], payload["me"], target_key(target),
         json.dumps(payload, ensure_ascii=False),
         60 if payload["t"] == "video" or payload.get("k") == "video" else 3600)
        for target, payload in jobs
    ])


def publish_one(conn, send):
    """The durable published marker follows broker acknowledgement."""
    with conn.transaction():
        row = conn.execute("""
            SELECT id, group_id, expires_at <= now()
              FROM talk_push_outbox
             WHERE published_at IS NULL AND completed_at IS NULL
             ORDER BY sequence LIMIT 1 FOR UPDATE
        """).fetchone()
        if row is None:
            return False
        event, group, expired = row
        if expired:
            conn.execute("UPDATE talk_push_outbox SET completed_at = now() WHERE id = %s", (event,))
            return True
        if not send(group, str(event)):
            return False
        conn.execute("UPDATE talk_push_outbox SET published_at = now() WHERE id = %s", (event,))
        return True


def consume_one(conn, group, event, dispatch):
    """Re-read membership and push registration; deduplicate broker replay per device."""
    try:
        event = UUID(event)
        if not group:
            return True
    except (ValueError, TypeError, AttributeError):
        return True
    with conn.transaction():
        notice = conn.execute("""
            SELECT contact_id, message_seq, target_key, payload, expires_at <= now(), completed_at
              FROM talk_push_outbox WHERE id = %s AND group_id = %s FOR UPDATE
        """, (event, group)).fetchone()
        if notice is None or notice[5] is not None:
            return True
        contact, seq, fingerprint, payload, expired, _ = notice
        target = None
        if not expired:
            row = conn.execute("""
                SELECT p.profile -> 'push'
                  FROM talk_contact_profiles p
                 WHERE p.id = %s
                   AND EXISTS (SELECT 1 FROM talk_group_members
                                WHERE group_id = %s AND contact_id = p.id AND kind = 'members')
                   AND EXISTS (SELECT 1 FROM talk_group_messages WHERE group_id = %s AND seq = %s)
            """, (contact, group, group, seq)).fetchone()
            if row and row[0]:
                target = next((item for item in row[0] if item.get("p") and item.get("t")
                               and target_key(item) == fingerprint), None)
                if target is not None:
                    flag = "video" if payload["t"] == "video" else "chat"
                    if not target.get(flag):
                        target = None
        if target is not None and dispatch(target, payload) not in ("ok", "gone"):
            return False
        conn.execute("UPDATE talk_push_outbox SET completed_at = now() WHERE id = %s", (event,))
    return True


def start_worker(dsn, broker, topic, dispatch, log):
    import psycopg
    from confluent_kafka import Consumer, KafkaException, Producer, TopicPartition

    producer = Producer({"bootstrap.servers": broker, "enable.idempotence": True,
                         "message.timeout.ms": 1500, "log_level": 0})
    consumer = Consumer({"bootstrap.servers": broker, "group.id": f"{topic}-push-v1",
                         "enable.auto.commit": False, "auto.offset.reset": "earliest",
                         "log_level": 0})
    consumer.subscribe([topic])
    stopped = threading.Event()

    def send(group, event):
        delivered = []

        def on_delivery(error, _message):
            delivered.append(error is None)

        try:
            producer.produce(topic, key=group, value=event, on_delivery=on_delivery)
            return producer.flush(2) == 0 and delivered == [True]
        except (BufferError, KafkaException):
            return False

    def consume(conn):
        message = consumer.poll(.25)
        if message is None or message.error():
            return
        try:
            group = message.key().decode("utf-8")
            event = message.value().decode("ascii")
        except (AttributeError, UnicodeError):
            group, event = "", ""
        try:
            if consume_one(conn, group, event, dispatch):
                consumer.commit(message=message, asynchronous=False)
                return
        except (psycopg.Error, KafkaException):
            log("chat push outbox: delivery or acknowledgement interrupted")
        try:
            consumer.seek(TopicPartition(message.topic(), message.partition(), message.offset()))
        except KafkaException:
            # Rejoin at the last committed offset if assignment changed during delivery.
            consumer.unsubscribe()
            consumer.subscribe([topic])
        time.sleep(.25)

    def work():
        try:
            while not stopped.is_set():
                try:
                    with psycopg.connect(dsn, autocommit=True, connect_timeout=3) as conn:
                        while not stopped.is_set():
                            publish_one(conn, send)
                            consume(conn)
                except (psycopg.Error, KafkaException):
                    log("chat push outbox: retrying after an unavailable service")
                    stopped.wait(2)
        finally:
            consumer.close()

    thread = threading.Thread(target=work, name="chat-push-outbox", daemon=True)
    thread.start()
    return stopped, thread


def worker_config(store):
    broker = os.environ.get("DYLAN_TALK_KAFKA", "")
    if not broker:
        return None
    from talk_store import RelationalPgStore

    topic = os.environ.get("DYLAN_TALK_KAFKA_TOPIC", "")
    dsn = os.environ.get("DYLAN_TALK_PG", "")
    if not isinstance(store, RelationalPgStore) or not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]{0,119}", topic):
        raise SystemExit("Kafka chat push requires relational PostgreSQL and an explicit Kafka topic")
    with store.conn.transaction():
        latest = store.conn.execute("SELECT max(version) FROM talk_schema_migrations").fetchone()[0]
        if latest != 3:
            raise SystemExit("Kafka chat push requires the outbox schema migration")
    return dsn, broker, topic
