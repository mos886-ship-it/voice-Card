#!/usr/bin/env bash
# 在 S1 建立 chat.bluemagpie.app 的 HTTPS 入口：nginx 反向代理 48767 + Let's Encrypt。
#
# 用法（在 S1 的 repo 目錄）：
#   sudo bash local-ai/deploy/install_s1_chat_tls.sh --email=你的信箱
#   sudo bash local-ai/deploy/install_s1_chat_tls.sh --email=你的信箱 --dry-run   # 只驗，不真的申請
#
# 前提：DNS chat.bluemagpie.app 已指向這個家的固定 IP；路由器 TCP 80/443 已轉到 S1。
# 不改 App 入口 48767、不動 48765 的既有 TCP 規則、不動 STUN/TURN 的 UDP 規則。
# 可以重複執行：設定會覆蓋，憑證沒到期不會重簽。
set -euo pipefail

DOMAIN=chat.bluemagpie.app
EMAIL=""
DRY=0

for a in "$@"; do
  case "$a" in
    --email=*) EMAIL="${a#--email=}" ;;
    --email)   shift; EMAIL="${1:-}" ;;
    --dry-run) DRY=1 ;;
    -h|--help) sed -n '2,12p' "$0"; exit 0 ;;
    *) echo "不認得的參數：$a" >&2; exit 64 ;;
  esac
done

[ "$(id -u)" -eq 0 ] || { echo "請用 sudo 執行" >&2; exit 64; }
say() { printf '\n== %s\n' "$*"; }

say "1/6 檢查 DNS 是否指向這個家的對外位址"
resolved=$(getent ahostsv4 "$DOMAIN" | awk 'NR==1{print $1}')
[ -n "$resolved" ] || { echo "$DOMAIN 查不到 A 記錄，先在 Namecheap 設好" >&2; exit 2; }
public=$(curl -fsS -m 10 https://api.ipify.org 2>/dev/null || true)
if [ -n "$public" ] && [ "$resolved" != "$public" ]; then
  echo "DNS 指到 ${resolved}，本機對外是 ${public}：不一致，Let's Encrypt 驗不過，先修 DNS" >&2
  exit 2
fi
echo "DNS 與本機對外位址一致"

say "2/6 找 S1 上的 App 入口（48767）"
UP=""
LAN_IPS=$(ip -4 -o addr show scope global 2>/dev/null | awk '{print $4}' | cut -d/ -f1)
for ip in 127.0.0.1 $LAN_IPS; do
  code=$(curl -s -o /dev/null -m 4 -w '%{http_code}' "http://$ip:48767/v1/health" || true)
  if [ "$code" = "401" ] || [ "$code" = "200" ]; then UP="$ip:48767"; break; fi
done
[ -n "$UP" ] || { echo "48767 沒有回應（health 既不是 401 也不是 200）：先確認 S1 公開入口服務是 active" >&2; exit 3; }
echo "上游 = http://$UP"

say "3/6 安裝 nginx 與 certbot（已裝就跳過）"
export DEBIAN_FRONTEND=noninteractive
if ! command -v nginx >/dev/null 2>&1; then
  apt-get update -y && apt-get install -y nginx
fi
if ! command -v certbot >/dev/null 2>&1; then
  apt-get install -y certbot
fi
dpkg -s python3-certbot-nginx >/dev/null 2>&1 || apt-get install -y python3-certbot-nginx

say "4/6 寫入 nginx 設定"
SRC="$(cd "$(dirname "$0")" && pwd)/nginx_chat_bluemagpie.conf.example"
[ -f "$SRC" ] || { echo "找不到 $SRC" >&2; exit 4; }
SITE="/etc/nginx/sites-available/$DOMAIN"
if [ -f "$SITE" ]; then
  bak="$SITE.bak.$(date +%Y%m%dT%H%M%S)"
  cp -a "$SITE" "$bak"
  echo "舊設定已備份到 $bak"
fi
sed "s|__UPSTREAM__|$UP|g" "$SRC" > "$SITE"
ln -sf "$SITE" "/etc/nginx/sites-enabled/$DOMAIN"
nginx -t
systemctl enable nginx >/dev/null 2>&1 || true
systemctl reload nginx
echo "nginx 已載入 $SITE"

say "5/6 本機先驗一次（不經憑證）"
code80=$(curl -s -o /dev/null -m 8 -w '%{http_code}' -H "Host: $DOMAIN" http://127.0.0.1/v1/health || true)
echo "本機 HTTP health = ${code80}（預期 401；000 表示 nginx 沒起來或上游不通）"

say "6/6 申請憑證"
CERT_ARGS=(--nginx -d "$DOMAIN" --redirect --agree-tos --non-interactive)
if [ -n "$EMAIL" ]; then CERT_ARGS+=(-m "$EMAIL"); else CERT_ARGS+=(--register-unsafely-without-email); fi
if [ "$DRY" -eq 1 ]; then
  certbot "${CERT_ARGS[@]}" --dry-run
  echo "乾跑通過：憑證驗證沒問題，拿掉 --dry-run 再跑一次就會真的簽發"
  exit 0
fi
certbot "${CERT_ARGS[@]}"

echo
echo "== 驗證"
curl -s -o /dev/null -w "本機 HTTPS health = %{http_code}（預期 401）\n" \
  --resolve "$DOMAIN:443:127.0.0.1" "https://$DOMAIN/v1/health" || true
systemctl list-timers --all 2>/dev/null | grep -Ei 'certbot' || echo "（找不到 certbot 續期 timer，請確認系統的憑證續期排程）"
echo
echo "外部驗證（一定要做）：手機關 Wi-Fi 用行動網路開 https://$DOMAIN/v1/health"
echo "  預期 {\"error\":\"unauthorized\"} 或 401；不是 401 就是路由器 80/443 或 ISP 封鎖的問題。"
echo "回復：rm /etc/nginx/sites-enabled/$DOMAIN && systemctl reload nginx（憑證與 site 檔留著不影響）"
