#!/bin/bash
set -euo pipefail

project="$(cd "$(dirname "$0")" && pwd)"
output="$project/build"
app="$output/Dylan Host Admin.app"
swift build --package-path "$project" --scratch-path "$output/swift"
binary_dir="$(swift build --package-path "$project" --scratch-path "$output/swift" --show-bin-path)"

mkdir -p "$app/Contents/MacOS"
install -m 755 "$binary_dir/DylanHostAdmin" "$app/Contents/MacOS/DylanHostAdmin"
cat > "$app/Contents/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleIdentifier</key>
    <string>tw.dylan.wristai.hostadmin</string>
    <key>CFBundleName</key>
    <string>Dylan Host Admin</string>
    <key>CFBundleDisplayName</key>
    <string>大D的主機</string>
    <key>CFBundleExecutable</key>
    <string>DylanHostAdmin</string>
    <key>CFBundlePackageType</key>
    <string>APPL</string>
    <key>LSMinimumSystemVersion</key>
    <string>14.0</string>
</dict>
</plist>
PLIST
codesign --force --sign - "$app"
printf '%s\n' "$app"
