# 大D 商店內測發行交接

2026-12-07 更新。Mac 負責 Android 商店簽章及 iOS 封存上傳。Windows 可交付 Android 候選 commit 和驗證結果。發行紀錄分支為 `codex/app-store-release`。本流程使用既有測試群組；公開上架需另行安排。

## 發行前確認

1. 從 [NOW.md](NOW.md) 取得兩端候選 commit，在個別 worktree 建置。核對 Android 和 iOS 的功能版本、測試結果，以及商店的最新組建號。Android `versionCode` 必須可供此 Play App 上傳，iOS 的組建號須可供該版本上傳。
2. 先完成兩端可在上傳前驗證的項目。需要從商店安裝才能驗的項目，依本輪使用者授權在推出後驗收，並在交接列為待驗。
3. 共同顯示版號用 `dylanReleaseVersion`，各端組建號用 `dylanReleaseBuild`。iOS 請改候選 worktree 根目錄的 `gradle.properties`，Android 可用 Gradle 參數覆寫。升版時使用本輪的新號碼。

## 簽章金鑰與設定保管

| 用途 | 在哪裡 | 取用方式 |
| --- | --- | --- |
| Android Play 上傳私鑰 | Mac 的 `~/Library/Application Support/Dylan/Signing/play-upload.p12`，PKCS#12 | Alias 為 `dylan-play-upload`。Mac「鑰匙圈存取」的登入鑰匙圈項目為 `Dylan Google Play upload key`，由持有人解鎖，供簽章時輸入。 |
| Android 上傳公開憑證 | 同資料夾的 `play-upload-cert.pem` | 比對 Play Console「應用程式完整性」中的**上傳金鑰憑證** SHA-256。公開憑證可用於核對或依 Play 的金鑰重設流程提交。 |
| Android Play App 簽署金鑰 | Google Play App Signing | 由 Play 為使用者下載的 APK 簽署。Google Drive OAuth 等需核對安裝包簽章的服務，使用 Play 的**應用程式簽署憑證**。 |
| Android Play 推播客戶端設定 | 同資料夾的 `firebase.play.properties` | 複製到 Android 發行 worktree 根目錄。對應 `tw.dylan.wristai`，確認 `fcm.appId`、`fcm.apiKey`、`fcm.projectId`、`fcm.senderId` 均已配置。 |
| iOS 內測簽章 | Xcode 登入的 Apple Developer 團隊 `PBG6YY45S2`；本機簽章身分由 macOS 鑰匙圈保管 | 維持 Xcode Automatic Signing。依 Organizer 的分發簽章選項辦理；需要登入、信任或簽章權限時，由帳戶持有人操作。411 使用 Organizer 完成分發，流程無需 App Store Connect API 私鑰。 |
| 主機推播憑證 | 主機 `~/dylan-local/push/` | APNs／FCM 由大D的主機使用。沿用主機的憑證保管和部署流程。 |

Mac 的 `Signing` 目錄權限為 700，檔案為 600。私鑰、密碼與含金鑰的設定留在保管位置；Git、聊天及發行日誌只記保管方式和公開憑證指紋。換 Mac 時，由持有人用加密管道移交 PKCS#12，密碼以另一受控管道交付，並用公開憑證比對。Android 上傳金鑰遺失時，由 Play 帳戶持有人走上傳金鑰重設。iOS 換機先讓使用者在 Xcode 登入原團隊，再檢查 Organizer 可用的分發簽章。

## Android → Google Play 內部測試

1. 確認 Mac 上有 JDK 21 及 Android SDK Platform 37（411 的建置環境）。設定本機 SDK 路徑，並在發行 worktree 執行下列指令。將範例版號及組建號換成本輪值。

   ```sh
   signing_dir="$HOME/Library/Application Support/Dylan/Signing"
   install -m 600 "$signing_dir/firebase.play.properties" ./firebase.play.properties
   export JAVA_HOME=/opt/homebrew/opt/openjdk@21
   ./gradlew -PdylanPlayBuild=true \
     -PdylanReleaseVersion=1.1.411 -PdylanReleaseBuild=411 \
     :app:testDebugUnitTest :talkcore:jvmTest :app:bundleRelease :app:assembleRelease
   ```

2. 使用 `bundletool dump manifest` 驗證 AAB 為 `tw.dylan.wristai`、版號正確。用同一次建置、DEX 一致的 Release APK 做冷啟動檢查，確認無啟動崩潰。模擬器 APK 若需簽章，可用測試用簽章，商店 AAB 則用下列指令。由持有人在提示時輸入鑰匙圈保管的密碼。

   ```sh
   build_dir="$HOME/Library/Application Support/Dylan/Internal Builds"
   mkdir -p "$build_dir"
   signed_aab="$build_dir/Dylan-1.1.411-internal.aab"
   "$JAVA_HOME/bin/jarsigner" -keystore "$signing_dir/play-upload.p12" \
     -storetype PKCS12 -signedjar "$signed_aab" \
     app/build/outputs/bundle/release/app-release.aab dylan-play-upload
   "$JAVA_HOME/bin/jarsigner" -verify "$signed_aab"
   "$JAVA_HOME/bin/keytool" -printcert -jarfile "$signed_aab"
   openssl x509 -in "$signing_dir/play-upload-cert.pem" -noout -fingerprint -sha256
   ```

   確認驗簽成功，且 AAB 簽署憑證 SHA-256 與 PEM 及 Play Console 的上傳金鑰憑證相同。411 的上傳憑證為 `EE:9C:0A:9E:79:EC:89:93:2C:7E:3B:EE:B8:3E:5C:35:44:6A:5F:A9:A8:3C:41:4C:38:CE:6B:83:E5:62:A4:8B`。
3. 開啟[大D Google Play 內部測試軌](https://play.google.com/console/u/0/developers/5104549677649885259/app/4974489138979134009/tracks/4700648134585233173?tab=releases)，建立新版本，選擇已簽署 AAB。等套件最佳化完成，核對版號、版本說明和既有測試者範圍。點「下一步」並檢查警告與相容裝置，確認目的地為內部測試，再點「儲存並發布」。
4. 回內測軌確認新版本顯示「提供給內部測試人員」。Fold5 用已加入測試的 Google 帳號在 Play 商店更新，核對大D的版本與冷啟動。

## iOS → TestFlight 內部測試

1. 用 Mac 在 iOS 候選 worktree 更新根目錄 `gradle.properties`。編譯 TalkCore Release 框架，再封存大D。

   ```sh
   export JAVA_HOME=/opt/homebrew/opt/openjdk@21
   ./gradlew :talkcore:jvmTest :talkcore:assembleTalkCoreReleaseXCFramework
   release_dir="$(mktemp -d "${TMPDIR:-/tmp}/dylan-testflight.XXXXXX")"
   xcodebuild -project ios/Dylan.xcodeproj -scheme Dylan -configuration Release \
     -destination 'generic/platform=iOS' -derivedDataPath "$release_dir/DerivedData" \
     -archivePath "$release_dir/Dylan.xcarchive" archive
   open "$release_dir/Dylan.xcarchive"
   ```

2. 核對封存的主 App `tw.dylan.wristai`、Apple Watch 及該版擴充功能的版本、建置號、簽章與 entitlement。411 包含廣播、小工具及照片通知擴充。Xcode 的 **Window → Organizer → Archives → Distribute App → TestFlight Internal Only** 完成上傳。保存上傳結果，區分 Apple 驗證錯誤與符號檔警告。
3. 等 [App Store Connect 的 iOS 建置版本](https://appstoreconnect.apple.com/apps/6842674882/testflight/ios) 出現。若顯示「缺少出口合規資訊」，由持有人核對本輪加密實作及發行地區後填寫。411 的填報紀錄為使用 Apple 系統之外的標準加密及本輪不在法國發佈。填完確認狀態變成「準備測試」。
4. 在 TestFlight → **內部測試 → 大D 內部測試 → 建置版本 → 新增建置版本至群組** 選本輪 build，確認群組中顯示「正在測試」。既有測試員在 iPhone 打開 TestFlight 更新，核對版號與冷啟動。

## 最近一次發行

| 平台 | 1.1.411（411） | 需追蹤 |
| --- | --- | --- |
| Android | 來源 `2b48af4`，171 項單元測試、AAB 驗簽與 API 36 模擬器冷啟動通過。Play Console 已確認內測發布。 | Play 提示缺少原生偵錯符號。 |
| iOS | 來源 `d94338d`，已確認在既有 3 人群組「正在測試」。 | 上傳有 WebRTC dSYM 警告。 |

照片雙向傳送、背景 APNs／FCM 及商店包的實機驗收待補。每輪在 [NOW.md](NOW.md) 登記版號、來源、兩站狀態及實機結果。
