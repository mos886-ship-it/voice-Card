#!/bin/bash
# 大D 一個指令發商店內測版（Mac）：從標籤建 Android AAB＋iOS，上傳 Google Play 與 TestFlight。
#
#   tools/store/release.sh v2.0.200              # 兩邊都建、都上傳（新系列從 200 起編；舊標籤 v1.1.N 仍可用）
#   tools/store/release.sh v2.0.200 --alpha      # Play 另外把封閉測試（alpha）設成這版
#   tools/store/release.sh v2.0.200 --no-upload  # 只建置和檢查，不上傳（試跑）
#   tools/store/release.sh v2.0.200 --android-only | --ios-only
#
# 一律在暫存 worktree（/private/tmp/dylan-release-1.1.N）裡建，不動手上的 main。
# 金鑰都在 ~/Library/Application Support/Dylan/Signing/（600），密碼在登入鑰匙圈；本腳本不印出任何金鑰或密碼。
# 說明：交接/STORE_API.md「一個指令發版」。
set -euo pipefail

TAG="${1:-}"; shift || true
[[ "$TAG" =~ ^v(1\.1|2\.[0-9]+)\.[0-9]+$ ]] || { echo "用法：tools/store/release.sh v2.0.N（或舊標籤 v1.1.N） [--alpha] [--no-upload] [--android-only|--ios-only]" >&2; exit 2; }
ALPHA=0; UPLOAD=1; DO_ANDROID=1; DO_IOS=1
for a in "$@"; do
  case "$a" in
    --alpha) ALPHA=1 ;;
    --no-upload) UPLOAD=0 ;;
    --android-only) DO_IOS=0 ;;
    --ios-only) DO_ANDROID=0 ;;
    *) echo "不認得的選項：$a" >&2; exit 2 ;;
  esac
done

REPO="$(cd "$(dirname "$0")/../.." && pwd)"
SIGN="$HOME/Library/Application Support/Dylan/Signing"
OUTDIR="$HOME/Library/Application Support/Dylan/Internal Builds"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
if [ -z "${ANDROID_HOME:-}" ]; then
  for d in "$HOME/Library/Android/sdk" /private/tmp/dylan-android-sdk.*; do [ -d "$d/platforms" ] && { ANDROID_HOME="$d"; break; }; done
fi
export ANDROID_HOME="${ANDROID_HOME:-}"
PY="python3 -I"
SUMMARY=()
note() { echo "▶ $*"; }
sum() { SUMMARY+=("$*"); }

# ---------- 1. 標籤 → 暫存 worktree ----------
git -C "$REPO" fetch -q --tags origin
COMMIT="$(git -C "$REPO" rev-parse --verify -q "refs/tags/$TAG^{commit}")" || { echo "找不到標籤 $TAG（Windows 打了標籤要先 push）" >&2; exit 1; }
VER="${TAG#v}"
WT="/private/tmp/dylan-release-$VER"
if [ -d "$WT" ]; then
  [ "$(git -C "$WT" rev-parse HEAD)" = "$COMMIT" ] || { echo "$WT 已存在但不是 $TAG，請先 git worktree remove $WT" >&2; exit 1; }
else
  git -C "$REPO" worktree add -q --detach "$WT" "$COMMIT"
fi
PV="$(sed -n 's/^dylanReleaseVersion=//p' "$WT/gradle.properties")"
BUILD="$(sed -n 's/^dylanReleaseBuild=//p' "$WT/gradle.properties")"
[ "$PV" = "$VER" ] || { echo "gradle.properties 版號 $PV 跟標籤 $VER 不同" >&2; exit 1; }
[[ "$BUILD" =~ ^[0-9]+$ ]] || { echo "dylanReleaseBuild 不是數字" >&2; exit 1; }
note "$TAG = ${COMMIT:0:7}，版號 $VER，建置號 $BUILD，worktree $WT"

DYLAN_RELEASE_APP_ID="$(sed -n 's/^dylanStoreAppId=//p' "$WT/gradle.properties")"
DYLAN_RELEASE_APP_ID="${DYLAN_RELEASE_APP_ID:-tw.dylan.wristai}"
[[ "$DYLAN_RELEASE_APP_ID" = "tw.dylan.wristai" || "$DYLAN_RELEASE_APP_ID" = "app.bluemagpie.chat" ]]
export DYLAN_RELEASE_APP_ID
if [[ "$DYLAN_RELEASE_APP_ID" = "tw.dylan.wristai" ]]; then
  IOS_LAST="$OUTDIR/ios-last-build"
  PLAY_FIREBASE="firebase.play.properties"
else
  IOS_LAST="$OUTDIR/ios-last-build-$DYLAN_RELEASE_APP_ID"
  PLAY_FIREBASE="firebase.play.$DYLAN_RELEASE_APP_ID.properties"
fi
STORE_HOST="$(sed -n 's/^dylanStoreHost=//p' "$WT/gradle.properties")"
if [ -n "$STORE_HOST" ]; then
  [[ "$STORE_HOST" =~ ^https://[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)+$ ]] || {
    echo "dylanStoreHost 必須是 HTTPS 網域" >&2; exit 1;
  }
  if [ "$UPLOAD" = 1 ]; then
    for check in '/v1/health 401' '/join 200' '/internal/v1/admin/local-summary 404'; do
      read -r path expected <<< "$check"
      status="$(curl -sS --connect-timeout 5 --max-time 15 -o /dev/null -w '%{http_code}' "$STORE_HOST$path")"
      [ "$status" = "$expected" ] || { echo "商店主機 $path 回 $status，預期 $expected" >&2; exit 1; }
    done
    join_page="$(curl -fsS --connect-timeout 5 --max-time 15 "$STORE_HOST/join")"
    [[ "$join_page" == *"$STORE_HOST"* ]] || {
      echo "邀請頁仍使用舊主機，請先更新 S1 public_url" >&2; exit 1;
    }
  fi
fi

# ---------- 2. 建置號要大於兩邊商店已有的 ----------
if [ $DO_ANDROID = 1 ] && [ $UPLOAD = 1 ]; then
  PLAY_MAX="$($PY "$REPO/tools/store/play_release.py" latest)"
  [ "$BUILD" -gt "$PLAY_MAX" ] || { echo "建置號 $BUILD 不大於 Play 上的 $PLAY_MAX" >&2; exit 1; }
  note "Play 目前最大 versionCode $PLAY_MAX"
fi
HAVE_ASC=0; [ -f "$SIGN/asc-api.p8" ] && [ -f "$SIGN/asc-api.properties" ] && HAVE_ASC=1
if [ $DO_IOS = 1 ] && [ $UPLOAD = 1 ]; then
  if [ $HAVE_ASC = 1 ]; then IOS_MAX="$($PY "$REPO/tools/store/testflight_release.py" latest)"
  else IOS_MAX="$(cat "$IOS_LAST" 2>/dev/null || echo 0)"; fi
  [ "$BUILD" -gt "$IOS_MAX" ] || { echo "建置號 $BUILD 不大於 TestFlight 上的 $IOS_MAX" >&2; exit 1; }
  note "TestFlight 目前最大建置號 $IOS_MAX$([ $HAVE_ASC = 1 ] || echo '（本機記錄，沒有 ASC API 金鑰）')"
fi

# ---------- 3. Android：AAB → 簽 upload key → Play ----------
if [ $DO_ANDROID = 1 ]; then
  [ -n "$ANDROID_HOME" ] || { echo "找不到 Android SDK（設 ANDROID_HOME）" >&2; exit 1; }
  cp "$SIGN/$PLAY_FIREBASE" "$WT/$PLAY_FIREBASE"
  note "建 Play AAB（gradle bundleRelease）…"
  LOG="$OUTDIR/release-$VER-android.log"; mkdir -p "$OUTDIR"
  (cd "$WT" && ./gradlew -q --no-daemon -PdylanPlayBuild=true "-PdylanDefaultHost=$STORE_HOST" :app:bundleRelease) > "$LOG" 2>&1 || { tail -20 "$LOG"; exit 1; }
  AAB="$OUTDIR/Dylan-$VER-internal.aab"
  DYLAN_PLAY_UPLOAD_PASSWORD="$(security find-generic-password -a mac -s 'Dylan Google Play upload key' -w)" \
    "$JAVA_HOME/bin/jarsigner" -keystore "$SIGN/play-upload.p12" -storetype PKCS12 -storepass:env DYLAN_PLAY_UPLOAD_PASSWORD \
    -signedjar "$AAB" "$WT/app/build/outputs/bundle/release/app-release.aab" dylan-play-upload > /dev/null
  GOT="$("$JAVA_HOME/bin/keytool" -printcert -jarfile "$AAB" 2>/dev/null | sed -n 's/^[[:space:]]*SHA256: //p' | head -1)"
  WANT="$(openssl x509 -in "$SIGN/play-upload-cert.pem" -noout -fingerprint -sha256 | sed 's/^.*=//')"
  [ -n "$GOT" ] && [ "$GOT" = "$WANT" ] || { echo "AAB 簽章跟 Play upload key 不符" >&2; exit 1; }
  note "AAB 已簽署並核對 upload key：$AAB"
  if [ $UPLOAD = 1 ]; then
    $PY "$REPO/tools/store/play_release.py" upload "$AAB" --version-code "$BUILD" --name "$VER"
    sum "Android $VER ($BUILD)：Google Play 內部測試軌已發布"
    if [ $ALPHA = 1 ]; then
      # App 還沒上架（draft app）時 alpha 只能是草稿，要到 Play Console「發布總覽」送審
      if $PY "$REPO/tools/store/play_release.py" promote --version-code "$BUILD" --name "$VER" --track alpha 2>/dev/null; then
        sum "Android：封閉測試（alpha）已發布 $BUILD"
      else
        $PY "$REPO/tools/store/play_release.py" promote --version-code "$BUILD" --name "$VER" --track alpha --status draft
        sum "Android：封閉測試（alpha）設為 $BUILD 草稿（App 尚未上架，要在 Play Console 送審）"
      fi
    fi
  else
    sum "Android $VER ($BUILD)：AAB 已建好（--no-upload，未上傳）"
  fi
fi

# ---------- 4. iOS：Release 封存 → 上傳 TestFlight → 加群組 ----------
if [ $DO_IOS = 1 ]; then
  note "先建 TalkCore xcframework（避免 Xcode 平行建置撞在一起）…"
  LOG="$OUTDIR/release-$VER-ios.log"; mkdir -p "$OUTDIR"
  (cd "$WT" && ./gradlew -q --no-daemon :talkcore:assembleTalkCoreReleaseXCFramework) > "$LOG" 2>&1 || { tail -20 "$LOG"; exit 1; }
  ARCH="$HOME/Library/Developer/Xcode/Archives/$(date +%Y-%m-%d)/Dylan-$VER-$BUILD.xcarchive"
  rm -rf "$ARCH"
  note "iOS Release 封存…"
  (cd "$WT/ios" && xcodebuild -project Dylan.xcodeproj -scheme Dylan -configuration Release -destination generic/platform=iOS \
     -archivePath "$ARCH" "DYLAN_DEFAULT_HOST=$STORE_HOST" -allowProvisioningUpdates archive) >> "$LOG" 2>&1 || { grep -E "error:" "$LOG" | sort -u | head; exit 1; }
  AV="$(/usr/libexec/PlistBuddy -c 'Print :ApplicationProperties:CFBundleShortVersionString' "$ARCH/Info.plist")"
  AB="$(/usr/libexec/PlistBuddy -c 'Print :ApplicationProperties:CFBundleVersion' "$ARCH/Info.plist")"
  [ "$AV" = "$VER" ] && [ "$AB" = "$BUILD" ] || { echo "封存版號 $AV ($AB) 跟 $VER ($BUILD) 不同" >&2; exit 1; }
  if [ -n "$STORE_HOST" ]; then
    APP_PATH="$(/usr/libexec/PlistBuddy -c 'Print :ApplicationProperties:ApplicationPath' "$ARCH/Info.plist")"
    BUILT_HOST="$(/usr/libexec/PlistBuddy -c 'Print :DylanDefaultHost' "$ARCH/Products/$APP_PATH/Info.plist")"
    [ "$BUILT_HOST" = "$STORE_HOST" ] || { echo "iOS 封存入口與發布設定不同" >&2; exit 1; }
  fi
  ARCHIVE_ID="$(/usr/libexec/PlistBuddy -c 'Print :ApplicationProperties:CFBundleIdentifier' "$ARCH/Info.plist")"
  [ "$ARCHIVE_ID" = "$DYLAN_RELEASE_APP_ID" ] || { echo "iOS 識別碼與目標商店項目不符" >&2; exit 1; }
  note "封存完成：$ARCH"
  if [ $UPLOAD = 1 ]; then
    if [ $HAVE_ASC = 1 ]; then
      $PY "$REPO/tools/store/testflight_release.py" upload "$ARCH"
    else
      # 沒有 API 金鑰：用 Xcode 已登入的 Apple ID 上傳（1.1.412／413 就是這樣傳的）
      EO="$(mktemp -d)"
      /usr/libexec/PlistBuddy -c "Add :method string app-store-connect" -c "Add :destination string upload" \
        -c "Add :teamID string PBG6YY45S2" -c "Add :signingStyle string automatic" \
        -c "Add :testFlightInternalTestingOnly bool false" -c "Add :manageAppVersionAndBuildNumber bool false" "$EO/ExportOptions.plist" > /dev/null
      xcodebuild -exportArchive -archivePath "$ARCH" -exportOptionsPlist "$EO/ExportOptions.plist" -exportPath "$EO/out" \
        -allowProvisioningUpdates >> "$LOG" 2>&1 || { grep -iE "error" "$LOG" | tail -5; rm -rf "$EO"; exit 1; }
      rm -rf "$EO"
    fi
    echo "$BUILD" > "$IOS_LAST"
    sum "iOS $VER ($BUILD)：已上傳 TestFlight"
    if [ $HAVE_ASC = 1 ]; then
      $PY "$REPO/tools/store/testflight_release.py" add-group --version "$VER" --build "$BUILD" \
        && sum "iOS：已加入「大D 內部測試」" || sum "iOS：加入內部群組沒完成（多半是出口合規要帳戶持有人回答），見上面訊息"
      $PY "$REPO/tools/store/testflight_release.py" add-group --version "$VER" --build "$BUILD" --group "大D 朋友測試" --wait 60 \
        && sum "iOS：已加入「大D 朋友測試」（外部，需 Beta 審查）" || sum "iOS：外部群組沒加成，見上面訊息"
    else
      sum "iOS：沒有 App Store Connect API 金鑰，處理完後請在 App Store Connect 把 $BUILD 加入「大D 內部測試」「大D 朋友測試」"
    fi
  else
    sum "iOS $VER ($BUILD)：封存已建好（--no-upload，未上傳）"
  fi
fi

echo; echo "===== $TAG（${COMMIT:0:7}）====="
for s in "${SUMMARY[@]}"; do echo "- $s"; done
echo "接著：更新 STORE.md、RELEASE.md「目前使用的版本」、NOW.md；用完可 git worktree remove $WT"
