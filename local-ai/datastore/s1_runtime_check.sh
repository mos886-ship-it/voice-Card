#!/usr/bin/env bash
# Read-only inventory for dylan-s1. No service changes or credential output.
set -euo pipefail

for path in /mnt/ssd /mnt/hdd; do
    if mountpoint -q "$path"; then
        printf '%s mounted\n' "$path"
    else
        printf '%s missing mount\n' "$path"
    fi
done

for service in postgresql@18-main redis-server kafka dylan-s1-non-ai-system; do
    printf '%s %s\n' "$service" "$(systemctl is-active "$service" 2>/dev/null || true)"
done

python3 - <<'PY'
from importlib.util import find_spec
for name in ("psycopg", "redis", "confluent_kafka"):
    print(name, "available" if find_spec(name) else "missing")
PY

if [[ -x /opt/kafka/bin/kafka-topics.sh ]]; then
    printf 'Kafka version: '
    /opt/kafka/bin/kafka-topics.sh --version
fi
