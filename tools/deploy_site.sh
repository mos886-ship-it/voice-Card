#!/usr/bin/env bash
set -euo pipefail

repo_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
site_dir="$repo_dir/bluemagpie.app"
host=bluemagpie-vps
web_dir=/var/www/bluemagpie.app/html

if [[ ! -f "$site_dir/index.html" ]]; then
  printf 'Missing website entry point: %s\n' "$site_dir/index.html" >&2
  exit 1
fi

backup=$(ssh -o BatchMode=yes -o StrictHostKeyChecking=yes "$host" bash -s <<'REMOTE'
set -euo pipefail
umask 077
backup_dir="$HOME/bluemagpie-backups"
mkdir -p -- "$backup_dir"
snapshot=$(mktemp -d "$backup_dir/$(date -u +%Y%m%dT%H%M%SZ).XXXXXXXX")
tar -C /var/www/bluemagpie.app/html -czf "$snapshot/site.tar.gz" .
printf '%s\n' "$snapshot/site.tar.gz"
REMOTE
)
printf 'VPS backup: %s\n' "$backup"

rsync -rt --omit-dir-times --exclude "*.md" \
  -e 'ssh -o BatchMode=yes -o StrictHostKeyChecking=yes' \
  "$site_dir/" "$host:$web_dir/"

status=$(curl --silent --show-error --max-time 20 --output /dev/null \
  --write-out '%{http_code}' https://bluemagpie.app/)
if [[ "$status" != 200 ]]; then
  printf 'HTTPS returned %s. VPS backup: %s\n' "$status" "$backup" >&2
  exit 1
fi
printf 'https://bluemagpie.app/ returned HTTP 200.\n'
