#!/bin/bash
set -euo pipefail

project="$(cd "$(dirname "$0")" && pwd)"
output="$project/build"
app="$output/Dylan Host Admin.app"
swift build --package-path "$project" --scratch-path "$output/swift"
binary_dir="$(swift build --package-path "$project" --scratch-path "$output/swift" --show-bin-path)"

mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources"
icon_source="$project/Assets/AppIcon.png"
iconset="$output/DylanHostAdmin.iconset"
mkdir -p "$iconset"
for points in 16 32 128 256 512; do
    pixels=$((points * 2))
    sips -z "$points" "$points" "$icon_source" --out "$iconset/icon_${points}x${points}.png" >/dev/null
    sips -z "$pixels" "$pixels" "$icon_source" --out "$iconset/icon_${points}x${points}@2x.png" >/dev/null
done
iconutil --convert icns --output "$app/Contents/Resources/DylanHostAdmin.icns" "$iconset"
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
    <key>CFBundleIconFile</key>
    <string>DylanHostAdmin.icns</string>
    <key>CFBundleExecutable</key>
    <string>DylanHostAdmin</string>
    <key>CFBundlePackageType</key>
    <string>APPL</string>
    <key>LSMinimumSystemVersion</key>
    <string>14.0</string>
</dict>
</plist>
PLIST
awk -F '|' '
    /^## 最近確認$/ { in_summary = 1; print; next }
    in_summary && /^## / { exit }
    in_summary && $2 ~ /^ (iOS|iPadOS|Android|watchOS|Wear OS) $/ {
        print "|" $2 "|" $3 "|"
    }
' "$project/../交接/VERSIONS.md" > "$app/Contents/Resources/VERSIONS.md"
base="$(sed -n 's/^dylanVersion=//p' "$project/../gradle.properties")"
build="$(git -C "$project" rev-list --count HEAD)"
/usr/libexec/PlistBuddy -c "Add :CFBundleShortVersionString string $base.$build" "$app/Contents/Info.plist"
/usr/libexec/PlistBuddy -c "Add :CFBundleVersion string $build" "$app/Contents/Info.plist"
codesign --force --sign - "$app"
printf '%s\n' "$app"
