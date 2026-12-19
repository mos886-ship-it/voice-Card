# 發佈版本（Android＋iOS）與登入方式

## App 網域與商店封存

Android Play 預填與 iOS 商店封存共用標籤版 `gradle.properties` 的 `dylanStoreHost`。Mac 先用 `tools/store/release.sh <tag> --no-upload` 建候選，核對兩端都使用 `https://chat.bluemagpie.app`。商店 AAB 需另核對簽章、版本碼及實際設定頁；iOS 腳本會核對封存 Info.plist。發布仍須同版雙端實機驗收，再上指定測試軌。網域未通過 health 401、join 200、內部管理 404 時，發布腳本在上傳前停止。更新既有安裝時保留已儲存主機，實機驗收後再手動切換。

Android / iOS 的商店內測操作與簽章保管請見[商店內測發行交接](STORE_HANDOFF.md)。

> 每次「裝手機／發版」照這份做。會變的狀態（誰在做什麼、裝到哪一版）寫在 `NOW.md`；這份只放固定的做法。
> **金鑰、存取碼、密碼、固定 IP 不寫在這裡**，只寫「放在哪、誰登入」。

商店版目前只走內部測試。上傳目的地、簽章與版本追蹤見 [STORE.md](STORE.md)。

## 0. 原則
- **安裝到手機要使用者在當下的對話裡打字同意**（別的 session 轉達的不算）。推上 GitHub、部署主機不用問（見 AGENTS.md）。
- **新版產品編號從200起編，之後201、202…遞增**（使用者最新指示）。這是下一個新版開始使用的編號，不改歷史成品，不自動發包。產品編號與平台系統建置號分開：建置號保持遞增，不將既有445等較大值倒退為200；顯示版號與標籤在候選版本共同定號時按新系列確定，舊 `v1.1.N` 範例不是要求沿用445之後的產品編號。
- **Android 和 iOS 共同定號**。根目錄 `gradle.properties` 的 `dylanReleaseVersion` 是顯示版號，`dylanReleaseBuild` 是正整數建置號；每次對外發行或需要覆蓋既有成品時，確認新建置號能覆蓋兩端已發出的版本。
- 分工（AGENTS.md）：Windows 的 Claude 寫程式、定發版 commit、建 Android、裝 Fold5／手錶；Mac 的 Claude 建 iOS、部署大D的主機、裝 iPhone／iPad。
- 兩平台的來源 commit 各自記錄。單純提交程式或交接文件不會更動版號。

- **少出商店版**（2026-12-07 使用者同意）：只改大D的主機的修正部署主機就好，不出 App。App 的修正先側載 Fold5／開發版裝 iPad 測，穩了再累積成一版商店版（約一週一次），不要每修一個就出一版。
- **一個指令發版**（2026-12-07 使用者同意，Mac 準備中）：目標是 Mac 上一個指令從標籤建 Android AAB＋iOS，並上傳 Play 和 TestFlight。iOS 需要 App Store Connect API 金鑰（使用者自己建立、下載，只存 Mac）。

## 0.5 切回「目前使用的版本」（隨時可以）
- **每次發版都打標籤** `v1.1.N`（`git tag -a v1.1.N <commit> -m "裝了哪些裝置、主機 bakN"` → `git push origin v1.1.N`）。開發中的功能在分支上做（例如 `feature/worker-host`），**不動 main 和這些標籤**。
- **2026-12-20 新系列候選：`v2.0.200`（2.0.200，build 446）**——新產品編號從 200 起編（顯示版號用 2.0.200 以高於舊 1.1.445）；Android APK 讀回 versionCode=446、versionName=2.0.200；兩端共用 gradle.properties 版號（iOS 建置腳本讀同一檔）；標籤 `v2.0.200`，`tools/store/release.sh` 已接受 `v2.0.200` 與舊 `v1.1.N`。尚未上傳。
- **目前使用的版本：`v1.1.412`**（2026-12-07，商店內測 1.1.412，build 412）。兩平台都從同一個 commit 建：`v1.1.412` → main `6b1a8ce`（fix/direct-photo@31f1636 合併；Fold5 側載與 iPad 實機驗過）。大D的主機已部署 31f1636，備份 bak29。
  - Android：Google Play 內部測試軌 1.1.412（412）已發布（2026-12-07，用 `tools/store/play_release.py`，見 STORE_API.md）。
  - iOS：TestFlight build 412（Internal Only）已完成出口合規並加入「大D 內部測試」，狀態「正在測試」（2026-12-07）。
  - 前一版：`v1.1.411`（`-android` 2b48af4、`-ios` d94338d、main 合併 commit）。
  - 上一個：`v1.1.327`（655bb4c，2026-11-30）。正式的大D的主機目前是 12-05 部署的 86f2c5e（Android 1.1.401 對應），備份 `~/dylan-local/backup-android-401-20261205-000858`。
- **切回步驟**（只在新版出問題時；裝手機仍要使用者當下同意）：
  1. 程式：另開資料夾，不影響手上的工作——`git worktree add ../voiceAI-v1.1.327 v1.1.327`（Mac：`git worktree add ~/dylan-app-v1.1.327 v1.1.327`）。
  2. Android（Windows）：在那個資料夾建 `gradlew :app:assembleDebug`（`firebase.properties` 從 `D:\AI_RUN\voiceAI-claude` 複製過去；同一台 Windows 建，簽章才一樣、不用解除安裝），照第 2 節裝。
     注意：舊版號碼較小，`adb install -r` 會說版本降級 → 加 `-d`（`adb install -r -d …`，保留資料）。
  3. iOS（Mac）：在那個資料夾照第 3 節建、裝（舊版號碼較小也能裝，資料保留）。
  4. 主機：照 AGENTS.md 部署步驟，但用那個資料夾的 `local-ai/setup.sh`；或直接還原備份 `cp ~/dylan-local/server.py.bakN ~/dylan-local/server.py`（talk.py 等同理）再重啟。`push/`、`config.json`、`talk_contacts.json` 不會被動到。
  5. 回到新版：刪掉那個資料夾（`git worktree remove …`），照平常發版。
- 資料（錄音、聊天記錄、好友）在手機和主機上，切版本不會刪；但新版改過資料格式時舊版可能讀不懂新資料 → 新功能要改格式，要在 HANDOFF 寫清楚「能不能退回」。

## 1. 發版流程
1. **Windows 與 Mac**：確認本次發版功能一致，在 `NOW.md` 記錄共同版號與建置號，以及兩端來源 commit。
2. **主機有改**（`local-ai/`）→ **Mac Claude** 先部署大D的主機（第 4 節），跑主機測試。
3. **Android（Windows）**：從確認的來源建置，讀回 APK 版號與建置號，取得同意後裝機。
4. **iOS（Mac）**：從確認的來源建置，讀回 Info.plist 版號與建置號，與 Android 成品比對，取得同意後裝機。
5. 兩端從裝置讀回版本，更新 `NOW.md` 和 `VERSIONS.md`，通知對方。

## 2. Android（Windows 電腦）
- 位置：`D:\AI_RUN\voiceAI-claude`（main 的 worktree）。Codex 用 `D:\AI_RUN\voiceAI`（分支 `codex/claude-integration`），不要混用。
- 建置：`gradlew :app:assembleDebug :wear:assembleDebug`；測試 `gradlew :app:testDebugUnitTest`、`gradlew :talkcore:jvmTest`。
- 安裝（Fold5，無線偵錯；IP 和連接埠每次會變）：
  ```
  adb mdns services | grep RFCW71          # 找 Fold5 的 _adb-tls-connect 位址（IP:埠）
  adb connect <IP:埠>
  adb -s <IP:埠> install -r app/build/outputs/apk/debug/app-debug.apk
  adb -s <IP:埠> shell dumpsys package com.example.wristai | grep versionName   # 確認版本
  ```
  - 一定要 `-s`：模擬器常常同時開著。找不到 Fold5 → 請使用者打開「開發人員選項 → 無線偵錯」。
  - 確認推播有登記：打開 App 後 `adb -s <IP:埠> logcat -d -s TalkPush` 要看到 `register on host: 200`。
  - 手錶用 `wear/build/outputs/apk/debug/wear-debug.apk`，同樣先 `adb connect`。
  - 手錶只能 Wi‑Fi 無線偵錯：配對埠看 `adb mdns services` 的 `_adb-tls-pairing`；Wi‑Fi 擋裝置互連時改用 Fold5 熱點（細節：HANDOFF「手錶連電腦」）。
  - Fold5 雙螢幕：截圖 `adb exec-out screencap -d <display id>`。
- 簽章：手機直接裝的是 **debug 簽章**；Google Play 內測用的 upload key 已建（2026-12，Codex，見 STORE.md，金鑰只在本機）。debug 版沒有正式上架用的 keystore（`.jks`／`.keystore` 在 `.gitignore`）。debug keystore 在 Windows 的 `%USERPROFILE%\.android\debug.keystore`：**這個檔不能弄丟、別台電腦建的 APK 簽章不同**，蓋不過 Fold5 上現有的 App（要先解除安裝＝手機上的資料會不見）。所以 Android 一律在這台 Windows 建。要上 Google Play 時再建 upload key，Play 上傳金鑰已由使用者指定改在 Mac 建立與保管（2026-12-04）。私鑰檔留在 Mac 的 Dylan 專用簽章資料夾，密碼在 macOS 登入鑰匙圈。Windows 側載用 debug keystore 沿用原位置。
- 推播（FCM）設定：repo 根目錄 `firebase.properties`（**不進 git**）：`fcm.appId`、`fcm.apiKey`、`fcm.projectId=dylan-talk`、`fcm.senderId`（從哪裡抄見 HANDOFF「來電推播：設定完成」）。沒有這個檔 → App 照常，但關掉時收不到來電。

## 3. iOS（Mac mini）
- 位置：`~/dylan-app`（main）。Codex 用 `~/dylan-app-codex`（`codex/mac`）。
- 需要：Xcode、JDK 17+（Homebrew `openjdk@21`；Xcode 的「TalkCore」target 會自己跑 Gradle 建共用框架）。
- 建置（實機）：
  ```
  cd ios && xcodebuild -project Dylan.xcodeproj -scheme Dylan -destination "generic/platform=iOS" \
    -configuration Debug -allowProvisioningUpdates -derivedDataPath <暫存資料夾> build
  ```
  模擬器：`-destination "id=<模擬器 UDID>" -derivedDataPath build/sim`。
- 安裝與確認：
  ```
  xcrun devicectl list devices
  xcrun devicectl device install app --device <UDID> <暫存資料夾>/Build/Products/Debug-iphoneos/Dylan.app
  xcrun devicectl device info apps --device <UDID> --bundle-id tw.dylan.wristai
  ```
  - 裝置：iPad Pro 11（2nd）、iPhone 13 Pro Max、Angelina（iPhone 15 Pro Max）。UDID 用 `devicectl list devices` 查。
  - 常見錯誤：CoreDevice 4016／4000／3002＝裝置鎖住、睡著或 Wi‑Fi 斷 → 請使用者解鎖、靠近 Mac，最穩是**插線**。
- 簽章：**付費 Apple Developer Program（個人），Team ID `PBG6YY45S2`**（2026-11-30 由原本的免費團隊升級，Xcode 不用換團隊）；Automatic signing、`-allowProvisioningUpdates` 自動拿描述檔，**一年有效**（到 2027-11-30）。Bundle ID `tw.dylan.wristai`（＋`.watchkitapp`、`.widget`、`.broadcast`）。年費續約日見 Apple Developer → Membership。
- 推播（APNs VoIP）：Xcode 直接裝的走 **sandbox**；TestFlight／App Store 走 **prod**（App 登記時自己帶 env）。
- 還沒做：TestFlight／App Store（要 App Store Connect 建 App；上架前 Debug 改 Release、aps-environment 會自動變 production）。
- 推播出問題時：App 的 `Documents/push_log.txt` 可拿回 Mac：
  `xcrun devicectl device copy from --device <UDID> --domain-type appDataContainer --domain-identifier tw.dylan.wristai --source Documents/push_log.txt --destination <檔案>`

### iOS 16 的手機（iPhone X）／要給別人裝：做 IPA
- `devicectl` 只支援 iOS 17 以上；iPhone X 最高 iOS 16 → 改給 IPA，使用者用 Finder（側欄選手機、把 IPA 拖進去）或 Apple Configurator 裝。
- 新手機要先登記：USB 序號就是 UDID（`ioreg -p IOUSB -l -w0 | grep -A60 "o iPhone@" | grep '"USB Serial Number"'`）→ **使用者**在 developer.apple.com → Devices → + 登記。
- 封存用 **Debug**（Release 的 App 會報 env=prod，但 development 簽章走 sandbox，推播會失敗）：
  ```
  xcodebuild -project Dylan.xcodeproj -scheme Dylan -configuration Debug -destination "generic/platform=iOS" \
    -archivePath <暫存>/Dylan.xcarchive -allowProvisioningUpdates archive
  xcodebuild -exportArchive -archivePath <暫存>/Dylan.xcarchive -exportPath <暫存>/out \
    -exportOptionsPlist <export.plist> -allowProvisioningUpdates
  ```
  export.plist：`method=debugging`、`teamID=PBG6YY45S2`、`signingStyle=automatic`。
- 檢查：解開 IPA，`security cms -D -i Payload/Dylan.app/embedded.mobileprovision` 裡要有那支手機的 UDID（擴充功能、手錶的描述檔也要有）。
- 傳 IPA 也要使用者同意。

## 4. 大D的主機（Mac mini，`~/dylan-local`，launchd `com.dylan.localai`）
照 AGENTS.md「部署大D的主機」：確認 `~/dylan-local/jobs` 只有 `stats.json` → 比對檔案沒被別人先部署 → `cp server.py server.py.bakN`（talk.py 也是）→ `bash local-ai/setup.sh` → 沒起來就 `launchctl bootstrap gui/$(id -u) ~/Library/LaunchAgents/com.dylan.localai.plist` → `curl localhost:8765/v1/health`（401＝有在跑）→ `server.log` 有 `listening on :8765`、`stun on udp :3478`。開機後約 40 秒模型才載完。
測試：`cd local-ai && ~/dylan-local/venv/bin/python talk_test.py`（還有 push_test、admin_http_test、jobs_test、stun_test、fetchurl_test）。

## 4b. Ubuntu 機器（原 Windows 電腦，2026-12-01 起雙系統）
- 名稱 `dylan-ubuntu`（區網 `dylan-ubuntu.local`，avahi-daemon），使用者 `dylan`。Ubuntu 26.04.1 LTS、x86_64、16 核、61 GB RAM。
- Mac 連過去：`ssh dylan@dylan-ubuntu.local`（Mac 的 `~/.ssh/id_ed25519`，標籤 `dylan-mac-mini-to-ubuntu`，免密碼）。密碼只有使用者知道（sudo 要用）。
- 開機選單：BIOS 開機順序 ubuntu 要排在 Windows Boot Manager 前面才會出現 GRUB。
- Claude Code 2.1.333 已裝（2026-12-01，官方安裝程式，`~/.local/bin/claude`，`~/.profile` 會加進 PATH）；登入（`claude` → /login）由使用者做。
- 桌面：`ubuntu-desktop-minimal`（GNOME，2026-12-01），開機進圖形登入畫面（graphical.target）。
- 還沒做：Android 建置環境、GitHub 登入與 repo、Codex、排程（04:48 腳本備份在 Mac `~/dylan-backup-windows/codex-wake/`）。

## 5. 登入方式與金鑰放哪（不寫金鑰內容）

| 用途 | 帳號／登入方式 | 誰操作 | 金鑰／設定放哪 |
|---|---|---|---|
| GitHub（`mos886-ship-it/voice-Card`） | HTTPS。Windows：GitHub CLI 登入（`gh auth login`，帳號 mos886-ship-it），git 用 `gh auth git-credential` 當認證（設在 `~/.gitconfig`）；Mac：macOS 鑰匙圈 `osxkeychain`，沒裝 `gh` | 使用者第一次登入 | 只在各電腦的鑰匙圈（Windows 認證管理員／macOS 鑰匙圈） |
| Apple Developer／Xcode 簽章 | 使用者的 Apple ID，登在 Xcode → Settings → Accounts（付費團隊 `PBG6YY45S2`） | **使用者**（Apple ID、密碼、雙重認證、條款都由使用者做） | 簽章憑證在 Mac 鑰匙圈；描述檔 `~/Library/Developer/Xcode/UserData/Provisioning Profiles/` |
| iPhone／iPad 裝 App | 裝置已和這台 Mac 配對（開發者模式開著） | 使用者（第一次信任這台 Mac） | — |
| APNs（iOS 來電推播） | Apple Developer → Keys，Key ID `U989NDBS28` | 使用者建金鑰；Mac Claude 放設定 | `~/dylan-local/push/AuthKey_U989NDBS28.p8`＋`apns.json`（權限 600） |
| Google Cloud／Firebase | `gcloud auth login`（使用者的 Google 帳號，Mac 已登入）；Firebase 專案 **`dylan-talk`**（組織 mos886-org，免費方案），Android App `com.example.wristai` | 使用者登入；建金鑰要使用者同意 | 主機：`~/dylan-local/push/fcm.json`（firebase-adminsdk 服務帳號金鑰，600）；App：Windows 的 `firebase.properties` |
| Google 雲端硬碟備份（Android） | App 內「連結」用 Google 自己的帳號畫面，只拿 `drive.file` 權限 | 使用者在手機上授權 | 授權在手機上；一次性 Cloud 專案設定見 `DRIVE_BACKUP.md` |
| 大D的主機（App 連線） | 配對：掃主機的 QR 碼或輸入配對密碼（`HOST_CONNECT.md`） | 使用者在手機上配對 | 主機：`~/dylan-local/config.json`（主存取碼、配對密碼雜湊，600）；手機：iOS 鑰匙圈／Android 加密儲存 |
| 主機管理（macOS 管理 App） | 在主機那台 Mac 上自動讀 `config.json` 的存取碼 | — | 不另外存 |
| Gemini、Notion 金鑰 | 使用者在 App 設定裡貼上 | 使用者 | 只在手機的鑰匙圈／加密儲存 |
| Android 手機／手錶偵錯 | Fold5：無線偵錯（這台 Windows 已配對過，重開無線偵錯後用 `adb mdns services` 找）；手錶：Wi‑Fi 無線偵錯配對碼 | 使用者在裝置上允許 | 配對記錄在 Windows `%USERPROFILE%\.android\` |
| Android 簽章（debug） | 不用登入 | — | Windows `%USERPROFILE%\.android\debug.keystore`（見第 2 節，不能弄丟） |

- **不能做**：替使用者登入 Apple ID、接受條款、按權限視窗、輸入密碼；把上表任何金鑰印出、寫進 repo、貼進對話。
- 固定 IP、主存取碼只在主機本機和使用者手上（`HOST_CONNECT.md`）。
