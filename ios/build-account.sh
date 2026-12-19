#!/bin/bash
# Build an account-enabled V2 candidate using the same HTTPS origin as Android.
set -euo pipefail
cd "$(dirname "$0")/.."
store_host=$(sed -n 's/^dylanStoreHost=//p' gradle.properties)
store_host=${store_host%/}
origin=${DYLAN_ACCOUNT_ORIGIN:-$store_host}
origin=${origin%/}
[[ "$origin" =~ ^https://[a-zA-Z0-9-]+(\.[a-zA-Z0-9-]+)+$ ]] || { echo 'Invalid account HTTPS origin' >&2; exit 1; }
tmp=$(mktemp -d)
trap 'rm -f "$tmp/Dylan.entitlements"; rmdir "$tmp"' EXIT
cp ios/Config/Dylan.entitlements "$tmp/Dylan.entitlements"
/usr/libexec/PlistBuddy -c 'Add :com.apple.developer.associated-domains array' \
    -c "Add :com.apple.developer.associated-domains:0 string webcredentials:${origin#https://}" "$tmp/Dylan.entitlements"
xcodebuild -project ios/Dylan.xcodeproj -scheme Dylan \
    DYLAN_DEFAULT_HOST="$store_host" DYLAN_ACCOUNT_ORIGIN="$origin" DYLAN_ACCOUNT_ENTITLEMENTS="$tmp/Dylan.entitlements" "$@"
