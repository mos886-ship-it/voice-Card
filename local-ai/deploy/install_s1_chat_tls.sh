#!/usr/bin/env bash
# TLS setup for the S1 App domain. Run from a root-capable S1 terminal.
set -euo pipefail

DOMAIN=chat.bluemagpie.app
ROOT="$(cd "$(dirname "$0")" && pwd)"
UNIT=dylan-s1-chat-tls-gateway.service
SITE="/etc/nginx/sites-available/$DOMAIN"
LINK="/etc/nginx/sites-enabled/$DOMAIN"
EMAIL=""
DRY=0
CHECK=0

for arg in "$@"; do
    case "$arg" in
        --email=*) EMAIL="${arg#--email=}" ;;
        --dry-run) DRY=1 ;;
        --check) CHECK=1 ;;
        *) echo "Usage: sudo bash install_s1_chat_tls.sh [--email=address] [--dry-run|--check]" >&2; exit 2 ;;
    esac
done
[[ -r $ROOT/../split_gateway.py && -r $ROOT/$UNIT && -r $ROOT/nginx_chat_bluemagpie.conf.example ]]
systemctl is-active --quiet dylan-s1-ingress.service
systemctl is-active --quiet dylan-s1-non-ai-system.service

resolved=$(getent ahostsv4 "$DOMAIN" | awk 'NR==1 {print $1}')
public=$(curl --noproxy '*' -fsS --max-time 10 https://api.ipify.org)
[[ -n $resolved && $resolved == "$public" ]] || { echo "App domain DNS does not resolve to the S1 public address." >&2; exit 1; }

if [[ $CHECK == 1 ]]; then
    echo "S1 ingress and domain DNS verified. No files changed."
    exit 0
fi
[[ $EUID -eq 0 ]] || { echo "Run this from the S1 administrator terminal." >&2; exit 1; }

if ! command -v nginx >/dev/null || ! command -v certbot >/dev/null ||
    ! dpkg -s python3-certbot-nginx >/dev/null 2>&1; then
    export DEBIAN_FRONTEND=noninteractive
    apt-get update
    apt-get install -y nginx certbot python3-certbot-nginx
fi

# Install only the independent HTTPS-side gateway. Do not replace the live legacy ingress.
install -m 0644 "$ROOT/../split_gateway.py" /opt/dylan-s1/ingress/split_gateway_https.py
install -m 0644 "$ROOT/$UNIT" "/etc/systemd/system/$UNIT"
systemctl daemon-reload
systemctl enable --now "$UNIT"

probe() {
    curl --noproxy '*' -sS --connect-timeout 2 --max-time 6 -o /dev/null -w '%{http_code}' "$@"
}
code=000
for attempt in {1..15}; do
    code=$(probe -H 'X-Real-IP: 127.0.0.1' http://127.0.0.1:48772/v1/health || true)
    [[ $code != 401 ]] || break
    sleep 1
done
[[ $code == 401 ]]

# Keep any existing Certbot-managed TLS configuration on repeat runs.
if [[ ! -e $SITE ]]; then
    install -m 0644 "$ROOT/nginx_chat_bluemagpie.conf.example" "$SITE"
fi
if ! grep -Fq 'proxy_pass http://127.0.0.1:48772;' "$SITE"; then
    echo "Existing nginx site differs from this deployment. Review it before continuing." >&2
    exit 1
fi
linked=0
if [[ ! -e $LINK && ! -L $LINK ]]; then
    ln -s "$SITE" "$LINK"
    linked=1
else
    [[ $(readlink -f "$LINK") == "$SITE" ]]
fi
if ! nginx -t; then
    if [[ $linked == 1 ]]; then unlink "$LINK"; fi
    exit 1
fi
systemctl enable --now nginx
systemctl reload nginx
for attempt in {1..15}; do
    code=$(probe -H "Host: $DOMAIN" http://127.0.0.1/v1/health 2>/dev/null || true)
    if [[ $code == 401 || $code == 301 || $code == 308 ]]; then
        break
    fi
    sleep 1
done
if [[ $code != 401 && $code != 301 && $code != 308 ]]; then
    echo "nginx HTTP health returned $code after reload. ACME was not attempted." >&2
    exit 1
fi
echo "nginx health check passed ($code)."

args=(--nginx -d "$DOMAIN" --agree-tos --non-interactive)
if [[ -n $EMAIL ]]; then
    args+=(--email "$EMAIL")
else
    args+=(--register-unsafely-without-email)
fi
if [[ $DRY == 1 ]]; then
    certbot certonly "${args[@]}" --dry-run
    echo "ACME staging verification passed. Repeat without --dry-run to enable HTTPS."
    exit 0
fi
certbot run "${args[@]}" --redirect --keep-until-expiring
origin="https://$DOMAIN"
local_tls=(--resolve "$DOMAIN:443:127.0.0.1")
[[ $(probe "${local_tls[@]}" "$origin/v1/health") == 401 ]]
[[ $(probe "${local_tls[@]}" "$origin/join") == 200 ]]
[[ $(probe "${local_tls[@]}" "$origin/internal/v1/admin/local-summary") == 404 ]]
systemctl enable --now certbot.timer
systemctl is-active --quiet certbot.timer
echo "Local HTTPS verified (health 401, join 200, private admin 404). Verify from a phone on cellular before applying public_url."
