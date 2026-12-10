#!/usr/bin/env bash
set -euo pipefail
umask 077
export PATH=/usr/sbin:/usr/bin:/sbin:/bin

[[ $EUID == 0 ]] || { printf 'Run on S1 as administrator.\n' >&2; exit 1; }
[[ $# == 0 ]] || { printf 'Usage: stage_s1_ingress_lan.sh\n' >&2; exit 1; }
source_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
app=/opt/dylan-s1/ingress
unit=/etc/systemd/system/dylan-s1-ingress.service
if [[ -e "$app" || -L "$app" || -e "$unit" || -L "$unit" ]]; then
    printf 'Ingress candidate path already exists. Inspect it before staging.\n' >&2
    exit 1
fi

lan="$(ip -j -4 route get 1.1.1.1 | python3 -c '
import ipaddress, json, sys
routes = json.load(sys.stdin)
if len(routes) != 1:
    raise SystemExit("Expected one IPv4 route.")
address = ipaddress.IPv4Address(routes[0]["prefsrc"])
if not any(address in ipaddress.IPv4Network(block) for block in (
    "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16"
)):
    raise SystemExit("No private IPv4 default-route source found.")
print(address)
')"
[[ -z "$(ss -Hltn '( sport = :48767 )')" ]] ||
    { printf 'TCP 48767 is busy.\n' >&2; exit 1; }
for backend in 48768 48769; do
    status="$(curl --silent --max-time 4 -o /dev/null -w '%{http_code}' "http://127.0.0.1:$backend/v1/health")"
    [[ $status == 401 ]] || { printf 'Upstream on port %s is not ready.\n' "$backend" >&2; exit 1; }
done
/usr/bin/python3 -c 'import aiohttp'
template="$source_dir/deploy/dylan-s1-ingress.service.example"
[[ -f "$template" && -f "$source_dir/split_gateway.py" ]]

scratch="$(mktemp -d /run/dylan-s1-ingress.XXXXXX)"
created_app=0
created_unit=0
success=0
cleanup() {
    local status=$?
    trap - EXIT
    if (( ! success )); then
        if (( created_unit )); then
            systemctl stop dylan-s1-ingress.service || true
            rm -f -- "$unit"
            systemctl daemon-reload || true
        fi
        if (( created_app )); then
            rm -f -- "$app/split_gateway.py"
            rmdir -- "$app" || true
        fi
    fi
    rm -f -- "$scratch/dylan-s1-ingress.service"
    rmdir -- "$scratch"
    return "$status"
}
trap cleanup EXIT

sed -e 's/isolated split HTTP ingress candidate/LAN split HTTP ingress candidate/' \
    -e "s/--host 127\.0\.0\.1 --port 48767/--host $lan --port 48767 --allow-public-http/" \
    "$template" > "$scratch/dylan-s1-ingress.service"
grep -Fq -- "--host $lan --port 48767 --allow-public-http" "$scratch/dylan-s1-ingress.service"
mkdir -m 0755 "$app"
created_app=1
install -o root -g root -m 0644 "$source_dir/split_gateway.py" "$app/split_gateway.py"
systemd-analyze verify "$scratch/dylan-s1-ingress.service"
created_unit=1
install -o root -g root -m 0644 "$scratch/dylan-s1-ingress.service" "$unit"
systemctl daemon-reload
systemctl start dylan-s1-ingress.service

for _ in {1..12}; do
    if [[ "$(curl --silent --max-time 3 -o /dev/null -w '%{http_code}' "http://$lan:48767/v1/health")" == 401 ]]; then
        break
    fi
    sleep 1
done
while read -r path expected; do
    status="$(curl --silent --max-time 4 -o /dev/null -w '%{http_code}' "http://$lan:48767$path")"
    [[ $status == "$expected" ]] || { printf 'Unexpected HTTP %s for %s.\n' "$status" "$path" >&2; exit 1; }
    printf 'HTTP %s %s\n' "$status" "$path"
done <<'ROUTES'
/v1/health 401
/v1/talk/groups 401
/internal/v1/identity 404
/internal/v1/admin/local-summary 404
ROUTES
success=1
printf 'S1 LAN candidate active on TCP 48767. Router mapping has not changed.\n'
