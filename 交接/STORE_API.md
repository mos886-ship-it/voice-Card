# 商店內測：API 自動上傳設定

**狀態（2026-12-07）**：Google Play 已設好並用來發布 1.1.412——服務帳戶 `dylan-play-release@dylan-talk.iam.gserviceaccount.com`（Cloud 無角色；Play 只給大D的「查看應用程式資訊」與「將應用程式發布至測試群組」）。金鑰用 Mac 已登入的 `gcloud iam service-accounts keys create` 直接寫進 Signing（瀏覽器下載會被內建瀏覽器丟掉；組織政策禁止上傳公開金鑰）。App Store Connect API 金鑰尚未建立。

**封閉測試（2026-12-07）**：服務帳戶權限改為 查看資訊、查看品質、發布至測試群組、管理測試群組（政策聲明／深層連結／正式版都不勾）。alpha 軌已有 412 **草稿**、測試人員 Google 群組 `dylan-app-testers@googlegroups.com`、178 個國家/地區。App 從未上架（draft app），alpha 只能建 draft；送 Google 審查前要由帳戶持有人在 Play Console 完成：資訊主頁設定步驟、完整說明、登入詳細資料（審查員怎麼進 App）、金融功能、前景服務、全螢幕意圖、健康聲明。之後在「發布總覽」送審。`testers` 指令目前 403（新權限可能還在生效中），群組已在 Console 設好。

```bash
python3 -I tools/store/play_release.py promote --version-code N --name 1.1.N --track alpha --status draft
```

```bash
python3 -I tools/store/play_release.py testers --track alpha
```

2026-12-07 建立。目的：Mac 上的 Claude 不用瀏覽器就能發 Android 內部測試軌與 TestFlight 內部測試。金鑰由帳戶持有人建立、下載並放到 Mac；Claude 只用、不印、不進 Git、不貼到聊天。

腳本：`tools/store/play_release.py`（Google Play）、`tools/store/testflight_release.py`（App Store Connect）。只用 Python 標準函式庫與系統 `openssl`／`xcodebuild`。

金鑰位置（資料夾 700，檔案 600）：`~/Library/Application Support/Dylan/Signing/`

| 檔案 | 內容 |
|---|---|
| `play-api.json` | Google Play 服務帳戶 JSON 金鑰 |
| `asc-api.p8` | App Store Connect API 私鑰 |
| `asc-api.properties` | `keyId=…` 與 `issuerId=…` 兩行 |

## 一、Google Play（帳戶持有人做一次）

1. 開 [Google Cloud Console](https://console.cloud.google.com/)，選大D既有的 Firebase 專案（或任一自己的專案）。
2. 「API 和服務 → 程式庫」搜尋 **Google Play Android Developer API**，按「啟用」。
3. 「IAM 與管理 → 服務帳戶 → 建立服務帳戶」，名稱填 `dylan-play-release`。Cloud 角色不用選，直接完成。
4. 點進該服務帳戶 →「金鑰 → 新增金鑰 → 建立新的金鑰 → JSON」，瀏覽器會下載一個 `.json`。複製服務帳戶的 email（`…@….iam.gserviceaccount.com`）。
5. 開 [Play Console](https://play.google.com/console) →「使用者和權限 → 邀請新使用者」，貼上該 email。
   - 「應用程式權限」只加 **大D**。
   - 權限勾：**查看應用程式資訊（唯讀）**、**將應用程式發布至測試群組**。不要勾正式版發布、財務或管理使用者。
   - 送出邀請（服務帳戶不用接受）。
6. 在 Mac 終端機把下載的檔案移過去並鎖權限（檔名換成實際下載的）：

```bash
mv ~/Downloads/你的金鑰檔名.json "$HOME/Library/Application Support/Dylan/Signing/play-api.json"
```

```bash
chmod 600 "$HOME/Library/Application Support/Dylan/Signing/play-api.json"
```

7. 告訴 Claude「Play 金鑰好了」。Claude 會跑 `check`（只讀，列出內測軌目前版本）確認。新加的權限有時要幾分鐘到一小時才生效。

## 二、App Store Connect（帳戶持有人做一次）

1. 開 [App Store Connect](https://appstoreconnect.apple.com/) →「使用者與存取權限 → 整合 → App Store Connect API」。第一次使用要先按「要求存取權」並同意條款（帳戶持有人）。
2. 「團隊金鑰」按 **＋**，名稱填 `大D release`，存取權選 **App 管理**（上傳組建與管理 TestFlight 群組都需要）。
3. 按「下載 API 金鑰」。**.p8 只能下載一次**。同頁記下「金鑰 ID」和上方的「Issuer ID」。
4. 在 Mac 終端機（檔名換成實際下載的 `AuthKey_XXXX.p8`）：

```bash
mv ~/Downloads/AuthKey_XXXXXXXXXX.p8 "$HOME/Library/Application Support/Dylan/Signing/asc-api.p8"
```

```bash
printf 'keyId=金鑰ID\nissuerId=IssuerID\n' > "$HOME/Library/Application Support/Dylan/Signing/asc-api.properties"
```

```bash
chmod 600 "$HOME/Library/Application Support/Dylan/Signing/asc-api.p8" "$HOME/Library/Application Support/Dylan/Signing/asc-api.properties"
```

5. 告訴 Claude「ASC 金鑰好了」。Claude 會跑 `check`（只讀，列出群組最近組建）確認。

## 一個指令發版（2026-12-07，RELEASE.md §0「少出商店版」）

Windows 定好發版 commit、改 `gradle.properties`（`dylanReleaseVersion`／`dylanReleaseBuild`）、打標籤 `v1.1.N` 並 push 後，Mac 上：

```bash
tools/store/release.sh v1.1.N
```

- 先試跑（只建置、核對，不上傳）：`tools/store/release.sh v1.1.N --no-upload`。Play 封閉測試一起換：加 `--alpha`。只做一邊：`--android-only`／`--ios-only`。
- 做的事：標籤 → 暫存 worktree `/private/tmp/dylan-release-1.1.N` → 核對版號跟標籤一致、建置號大於 Play（API 查）與 TestFlight（有 ASC 金鑰就 API 查，沒有就看本機記錄 `Internal Builds/ios-last-build`）→ Android：bundleRelease、用 upload key 簽（密碼從鑰匙圈「Dylan Google Play upload key」）、核對憑證指紋、`play_release.py upload`（內部測試軌）→ iOS：先建 TalkCore xcframework（避開 Xcode 平行建置的衝突）、Release 封存、核對 Info.plist、上傳 TestFlight（可給內部和外部）→ 最後列出摘要。
- **沒有 ASC API 金鑰時**：iOS 用 Xcode 已登入的 Apple ID 上傳（1.1.412／413 就是這樣），但「加入群組」「送外部 Beta 審查」要在 App Store Connect 網頁做（Claude 用 Mac 內建瀏覽器）。有金鑰後腳本會自動加「大D 內部測試」、加「大D 朋友測試」並送 Beta 審查。出口合規仍由帳戶持有人回答。
- 紀錄檔：`~/Library/Application Support/Dylan/Internal Builds/release-1.1.N-{android,ios}.log`。
- Android SDK：`ANDROID_HOME`，沒設就找 `~/Library/Android/sdk`，再找 `/private/tmp/dylan-android-sdk.*`。
- 發完更新 STORE.md、RELEASE.md「目前使用的版本」、NOW.md。

## 三、之後每次發內測（Claude 做）

Android（已簽署 AAB，簽章流程見 STORE_HANDOFF／RELEASE）：

```bash
python3 -I tools/store/play_release.py upload "$HOME/Library/Application Support/Dylan/Internal Builds/Dylan-1.1.N-internal.aab" --version-code N --name 1.1.N
```

腳本會先核對 Play 收到的 versionCode，對了才把內部測試軌設成這版（completed）並 commit。不符就作廢，不影響現有內測版。

iOS（Release 封存後）：

```bash
python3 -I tools/store/testflight_release.py upload ~/Library/Developer/Xcode/Archives/日期/Dylan-1.1.N.xcarchive
```

```bash
python3 -I tools/store/testflight_release.py add-group --version 1.1.N --build N
```

`add-group` 會等 Apple 處理完。**出口合規**若還沒申報會停下並提示，由帳戶持有人在 App Store Connect 回答（加密用途的判斷屬持有人）；之後再跑一次就會加入「大D 內部測試」並回報 `internalBuildState`。

## 安全

- 金鑰被誤傳或外流：Play 到 Cloud Console 刪掉該服務帳戶金鑰並在 Play Console 移除使用者；Apple 到「整合」撤銷該 API 金鑰。再照上面重做。
- 腳本只開內部測試權限；正式版發布仍由使用者在後台操作。
- 換 Mac：重新下載新金鑰比搬舊檔安全（Apple .p8 不能重新下載，就撤銷重建）。
