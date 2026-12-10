"""Render a reviewed loopback replacement for the S1 single-node Kafka config."""

import re
import sys
from pathlib import Path

EXPECTED = {
    "process.roles": {"broker,controller", "controller,broker"},
    "controller.listener.names": {"CONTROLLER"},
    "inter.broker.listener.name": {"PLAINTEXT"},
    "listener.security.protocol.map": {
        "CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT",
        "PLAINTEXT:PLAINTEXT,CONTROLLER:PLAINTEXT",
    },
}
REPLACEMENTS = {
    "listeners": "PLAINTEXT://127.0.0.1:9092,CONTROLLER://127.0.0.1:9093",
    "advertised.listeners": "PLAINTEXT://127.0.0.1:9092",
    "controller.quorum.bootstrap.servers": "127.0.0.1:9093",
}
EXTRA = {"controller.quorum.voters"}


def render(source):
    records = {}
    lines = source.splitlines(keepends=True)
    for index, line in enumerate(lines):
        if not line.strip() or line.lstrip().startswith(("#", "!")):
            continue
        match = re.fullmatch(r"([\w.-]+)=(.*)", line.strip())
        if not match or line.rstrip().endswith("\\"):
            raise ValueError("Unsupported Kafka properties syntax")
        name, value = match.groups()
        if name in records:
            raise ValueError(f"Duplicate Kafka property: {name}")
        records[name] = index, value.strip()
    if EXTRA.intersection(records):
        raise ValueError("Review static quorum configuration manually")
    for name, accepted in EXPECTED.items():
        if name not in records or records[name][1] not in accepted:
            raise ValueError(f"Unexpected Kafka property: {name}")
    for name, value in REPLACEMENTS.items():
        if name not in records:
            raise ValueError(f"Missing Kafka property: {name}")
        index, _ = records[name]
        lines[index] = f"{name}={value}\n"
    return "".join(lines)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("Usage: s1_kafka_loopback.py INPUT.properties")
    try:
        sys.stdout.write(render(Path(sys.argv[1]).read_text()))
    except (OSError, ValueError) as exc:
        raise SystemExit(str(exc)) from None
