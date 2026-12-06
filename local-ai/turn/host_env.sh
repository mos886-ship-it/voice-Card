#!/bin/bash
# 把視訊中繼（TURN）的位址和密鑰加進大D的主機的 launchd 環境變數。
# setup.sh 每次部署都會從樣板重寫 com.dylan.localai.plist，所以部署完要再跑這支（setup.sh 最後會自動呼叫）。
# 值從 ~/dylan-local/turn/ 讀（setup_turn.sh 產生），不印出來；plist 權限改成 600（含密鑰）。
# 沒有裝 TURN（沒有 ~/dylan-local/turn/secret）就什麼都不做。
set -euo pipefail
DIR="$HOME/dylan-local/turn"
PLIST="$HOME/Library/LaunchAgents/com.dylan.localai.plist"
[ -f "$DIR/secret" ] && [ -f "$DIR/turnserver.conf" ] && [ -f "$PLIST" ] || { echo "host_env: no TURN set up, skipped"; exit 0; }
PUB="$(sed -n 's#^external-ip=\([^/]*\)/.*#\1#p' "$DIR/turnserver.conf")"
PORT="$(sed -n 's#^listening-port=##p' "$DIR/turnserver.conf")"
[ -n "$PUB" ] && [ -n "${PORT:-}" ] || { echo "host_env: turnserver.conf missing external-ip/listening-port" >&2; exit 1; }
PB=/usr/libexec/PlistBuddy
$PB -c "Print :EnvironmentVariables" "$PLIST" >/dev/null 2>&1 || $PB -c "Add :EnvironmentVariables dict" "$PLIST"
for k in DYLAN_CHAT_TURN_URL DYLAN_CHAT_TURN_SECRET; do $PB -c "Delete :EnvironmentVariables:$k" "$PLIST" 2>/dev/null || true; done
$PB -c "Add :EnvironmentVariables:DYLAN_CHAT_TURN_URL string turn:$PUB:$PORT" "$PLIST"
$PB -c "Add :EnvironmentVariables:DYLAN_CHAT_TURN_SECRET string $(cat "$DIR/secret")" "$PLIST"
chmod 600 "$PLIST"
echo "host_env: TURN settings added to com.dylan.localai.plist"
