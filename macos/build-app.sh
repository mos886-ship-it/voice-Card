#!/bin/bash
set -euo pipefail

project="$(cd "$(dirname "$0")" && pwd)"
output="$project/build"
case "${1:-host}" in
    host) name="Dylan Host Admin" ;;
    worker) name="Dylan Worker Admin" ;;
    *) printf 'Usage: %s [host|worker]\n' "$0" >&2; exit 2 ;;
esac
app="$output/$name.app"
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
install -m 644 "$project/software-versions.json" "$app/Contents/Resources/software-versions.json"
base="$(sed -n 's/^dylanVersion=//p' "$project/../gradle.properties")"
build="$(git -C "$project" rev-list --count HEAD)"
/usr/libexec/PlistBuddy -c "Add :CFBundleShortVersionString string $base.$build" "$app/Contents/Info.plist"
/usr/libexec/PlistBuddy -c "Add :CFBundleVersion string $build" "$app/Contents/Info.plist"
if [ "${1:-host}" = worker ]; then
    plist="$app/Contents/Info.plist"
    /usr/libexec/PlistBuddy -c 'Set :CFBundleIdentifier tw.dylan.wristai.workeradmin' "$plist"
    /usr/libexec/PlistBuddy -c 'Set :CFBundleName Dylan Worker Admin' "$plist"
    /usr/libexec/PlistBuddy -c 'Set :CFBundleDisplayName 大D主從管理' "$plist"
    /usr/libexec/PlistBuddy -c 'Add :DylanWorkerEdition bool true' "$plist"
fi
codesign --force --sign - "$app"
printf '%s\n' "$app"
