#!/usr/bin/env bash
# Use after verifying chat.bluemagpie.app from a phone on cellular.
set -Eeuo pipefail
umask 077
[[ $EUID -eq 0 ]] || { echo "Run this from the S1 administrator terminal." >&2; exit 1; }
domain=chat.bluemagpie.app
origin=https://$domain
unit=dylan-s1-non-ai-system.service
config=/var/lib/dylan-s1/config.json
tls=(--noproxy '*' --resolve "$domain:443:127.0.0.1" --max-time 8)
probe() { curl "${tls[@]}" -sS -o /dev/null -w '%{http_code}' "$1"; }
[[ $(probe "$origin/v1/health") == 401 && $(probe "$origin/join") == 200 ]]
[[ -f $config && ! -L $config ]]
systemctl is-active --quiet "$unit"
backup=$(mktemp -d /var/backups/dylan-s1-public-url.XXXXXXXX)

rollback() {
    trap - ERR
    set +e
    systemctl stop "$unit"
    if [[ -f $backup/config.json ]]; then
        cp -a -- "$backup/config.json" "$config"
    fi
    systemctl start "$unit"
    echo "Unable to activate the new invitation URL. Original settings retained." >&2
    exit 1
}
trap rollback ERR
systemctl stop "$unit"
cp -a -- "$config" "$backup/config.json"
python3 - "$config" "$origin" <<'PY'
import json
import os
from pathlib import Path
import stat
import sys
import tempfile

path = Path(sys.argv[1])
data = json.loads(path.read_text(encoding="utf-8"))
info = path.stat()
data["public_url"] = sys.argv[2]
with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=path.parent, delete=False) as stream:
    try:
        os.fchown(stream.fileno(), info.st_uid, info.st_gid)
        os.fchmod(stream.fileno(), stat.S_IMODE(info.st_mode))
        json.dump(data, stream, indent=2, ensure_ascii=False)
        stream.flush()
        os.fsync(stream.fileno())
        os.replace(stream.name, path)
    finally:
        Path(stream.name).unlink(missing_ok=True)
PY
systemctl start "$unit"
ready=0
for attempt in {1..15}; do
    if curl "${tls[@]}" -fsS "$origin/join" | grep -F "$origin" >/dev/null; then
        ready=1
        break
    fi
    sleep 1
done
[[ $ready == 1 ]]
trap - ERR
echo "Invitation links use $origin. Private rollback copy: $backup"
