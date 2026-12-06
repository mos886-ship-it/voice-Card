#!/bin/bash
# 大D 視訊中繼（coturn）安裝／重建：在 Mac mini（大D的主機那台）執行。
# - 密鑰：~/dylan-local/turn/secret（第一次產生，之後沿用；權限 600）。不印出來、不進 repo。
# - 設定：照 turnserver.conf.example 產生 ~/dylan-local/turn/turnserver.conf（權限 600）。
#   區網 IP 取 en0／en1；對外 IP 取 ~/dylan-local/config.json 的 public_url（主機名稱必須是 IP）。
# - 開機啟動：~/Library/LaunchAgents/com.dylan.turn.plist（launchd，使用者層級，不用 sudo）。
# 路由器要轉發到這台 Mac：UDP 3479、TCP 3479、UDP 49160–49200（路由器由使用者自己設）。
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
DIR="$HOME/dylan-local/turn"
command -v turnserver >/dev/null || HOMEBREW_NO_AUTO_UPDATE=1 brew install coturn
umask 077
mkdir -p "$DIR"; chmod 700 "$DIR"
LAN="$(ipconfig getifaddr en0 || ipconfig getifaddr en1)"
LAN="$LAN" DIR="$DIR" TEMPLATE="$HERE/turnserver.conf.example" python3 -I - <<'EOF'
import ipaddress, json, os, re, secrets
d, lan = os.environ["DIR"], os.environ["LAN"]
ipaddress.ip_address(lan)
sp = os.path.join(d, "secret")
if not os.path.exists(sp):
    with open(sp, "w") as f: f.write(secrets.token_urlsafe(32) + "\n")
os.chmod(sp, 0o600)
sec = open(sp).read().strip()
url = json.load(open(os.path.expanduser("~/dylan-local/config.json"))).get("public_url") or ""
m = re.match(r"\w+://([^/:]+)", url)
if not m: raise SystemExit("config.json 沒有 public_url")
pub = m[1]; ipaddress.ip_address(pub)
conf = open(os.environ["TEMPLATE"], encoding="utf-8").read()
conf = (conf.replace("<對外固定 IP>", pub).replace("<Mac 的區網 IP>", lan)
            .replace("<setup_turn.sh 產生，存在 ~/dylan-local/turn/secret>", sec)
            .replace("~/", os.path.expanduser("~") + "/"))
path = os.path.join(d, "turnserver.conf")
with open(path, "w", encoding="utf-8") as f: f.write(conf)
os.chmod(path, 0o600)
print("turnserver.conf written")
EOF
PLIST="$HOME/Library/LaunchAgents/com.dylan.turn.plist"
cat > "$PLIST" <<PL
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>Label</key><string>com.dylan.turn</string>
  <key>ProgramArguments</key><array>
    <string>$(command -v turnserver)</string><string>-c</string><string>$DIR/turnserver.conf</string>
  </array>
  <key>RunAtLoad</key><true/>
  <key>KeepAlive</key><true/>
  <key>ThrottleInterval</key><integer>10</integer>
  <key>StandardErrorPath</key><string>$DIR/launchd.err</string>
</dict></plist>
PL
launchctl bootout "gui/$(id -u)/com.dylan.turn" 2>/dev/null || true
for _ in 1 2 3 4 5 6 7 8 9 10; do launchctl print "gui/$(id -u)/com.dylan.turn" >/dev/null 2>&1 || break; sleep 1; done   # 等舊的停完，不然 bootstrap 會回 5
launchctl bootstrap "gui/$(id -u)" "$PLIST"
sleep 2
launchctl list | grep com.dylan.turn && echo "coturn running on :3479"
