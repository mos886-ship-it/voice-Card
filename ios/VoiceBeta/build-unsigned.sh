#!/bin/bash
set -euo pipefail

source_dir="$(cd "$(dirname "$0")" && pwd)"
output_dir="${1:?Provide an output directory for the unsigned app}"
app_dir="$output_dir/VoiceBeta.app"
mkdir -p "$app_dir" "$output_dir/module-cache"

xcrun --sdk iphoneos swiftc -parse-as-library -O \
    -target arm64-apple-ios16.0 \
    -sdk "$(xcrun --sdk iphoneos --show-sdk-path)" \
    -module-cache-path "$output_dir/module-cache" \
    "$source_dir/VoiceBeta.swift" -o "$app_dir/VoiceBeta"

cat > "$app_dir/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "https://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleDisplayName</key><string>大D 語音內測</string>
    <key>CFBundleExecutable</key><string>VoiceBeta</string>
    <key>CFBundleIdentifier</key><string>app.bluemagpie.voice.beta.ios</string>
    <key>CFBundlePackageType</key><string>APPL</string>
    <key>CFBundleShortVersionString</key><string>0.2.0</string>
    <key>CFBundleVersion</key><string>2</string>
    <key>MinimumOSVersion</key><string>16.0</string>
    <key>UIDeviceFamily</key><array><integer>1</integer><integer>2</integer></array>
    <key>UILaunchScreen</key><dict/>
</dict>
</plist>
PLIST
plutil -lint "$app_dir/Info.plist"
xcrun vtool -show-build "$app_dir/VoiceBeta"
