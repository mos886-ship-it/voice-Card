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
disk="$output/$name.dmg"
bash "$project/build-app.sh" "${1:-host}"

staging="$(mktemp -d "$output/dmg.XXXXXX")"
trap 'rm -rf "$staging"' EXIT
mkdir "$staging/contents"
ditto "$app" "$staging/contents/${name}.app"
ln -s /Applications "$staging/contents/Applications"
codesign --verify --strict "$staging/contents/${name}.app"
hdiutil create -quiet -format UDZO -volname "$name" -srcfolder "$staging/contents" "$staging/installer.dmg"
hdiutil verify -quiet "$staging/installer.dmg"
mv -f "$staging/installer.dmg" "$disk"
printf '%s\n' "$disk"
