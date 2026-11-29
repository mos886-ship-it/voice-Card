#!/bin/bash
set -euo pipefail

project="$(cd "$(dirname "$0")" && pwd)"
output="$project/build"
app="$output/Dylan Host Admin.app"
disk="$output/Dylan Host Admin.dmg"
bash "$project/build-app.sh"

staging="$(mktemp -d "$output/dmg.XXXXXX")"
trap 'rm -rf "$staging"' EXIT
mkdir "$staging/contents"
ditto "$app" "$staging/contents/Dylan Host Admin.app"
ln -s /Applications "$staging/contents/Applications"
codesign --verify --strict "$staging/contents/Dylan Host Admin.app"
hdiutil create -quiet -format UDZO -volname "Dylan Host Admin" -srcfolder "$staging/contents" "$staging/installer.dmg"
hdiutil verify -quiet "$staging/installer.dmg"
mv -f "$staging/installer.dmg" "$disk"
printf '%s\n' "$disk"
