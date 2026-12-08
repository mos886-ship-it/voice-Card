# 大D 商店內部測試

- 2026-12-07 Android 1.1.412（412，v1.1.412 = main 6b1a8ce）已在 Google Play 內部測試軌發布，API 回讀 internal 軌為 1.1.412 completed（取代 411）。改用服務帳戶 `dylan-play-release@dylan-talk` 經 Play Developer API 上傳（STORE_API.md）。簽章憑證 SHA-256 與上傳金鑰相符。

- 2026-12-07 iOS 1.1.412（412，同一 commit）TestFlight Internal Only 上傳成功（WebRTC dSYM 警告）。出口合規依前例申報（Apple 以外的標準加密、不在法國發布），已加入「大D 內部測試」，App Store Connect 顯示「正在測試」。

- 2026-12-05 Android 1.1.408（409，75400e0，建置自 457db40）已在 Google Play 內部測試軌發布。Play 套件已登記至主機既有 Firebase 專案，簽章、AAB 內四項 FCM 設定與 168 項測試通過；鎖屏來電及背景訊息待實機驗。Google Play 提示缺原生偵錯符號。

- 2026-12-05 14:35（台灣）Android 1.1.408（408，75400e0，建置自交接 457db40）已在 Google Play 內部測試軌發布，控制台顯示提供給內部測試人員。Android 146 項及 talkcore 22 項測試通過，Play 上傳簽章已核對。Play 套件未配置 FCM，控制台提示缺原生偵錯符號。

- 2026-12-05 14:21 iOS 1.1.408（408，96d2a7c）TestFlight Internal Only 上傳成功；Apple 已處理，待使用者完成出口合規再加入現有內測群組。WebRTC 缺 dSYM 警告。

- 2026-12-05 14:10（台灣）Android 1.1.407（407，4b90d90）已在 Google Play 內部測試軌發布，控制台顯示「提供給內部測試人員」，與 TestFlight 內部測試的 iOS 1.1.407（407，abb1338）對齊。Android 146 項及 talkcore 22 項測試通過，AAB 已核對 Play 上傳簽章。Play 套件未配置 FCM，背景推播待驗；Play 提示缺原生偵錯符號。

- 2026-12-05 iOS 1.1.407（407，abb1338）以 TestFlight Internal Only 上傳。使用者完成出口合規申報，已加入既有「大D 內部測試」群組，Apple 顯示正在測試。WebRTC 缺 dSYM 警告，上傳成功。
Android / iOS 的商店內測操作與簽章保管請見[商店內測發行交接](STORE_HANDOFF.md)。

2026-12-04 使用者指定目前只發內測版。公開商店資料與送審清單留待後續階段。

| 平台 | 本階段上傳目的地 | 測試者 |
|---|---|---|
| iOS | Xcode Organizer → Distribute App → TestFlight Internal Only | App Store Connect 內部測試群組的指定成員 |
| Android | Play Console → Testing → Internal testing | 內部測試軌指定的 Google 帳號，透過加入連結分發 |

**上傳門檻**：上傳任一端前，先在交接核對 Android 與 iOS 同一功能版本、兩端候選 commit，以及該輪各功能與修正的驗證結果。任一端落後、缺功能或驗證未完成，Google Play 與 TestFlight 兩邊都不傳。對外顯示的功能版號一致，平台的技術組建編號可各自遞增。

兩站驗收時確認上傳版本號與候選 commit 一致，並在後台確認組建只出現在指定內測群組或軌道。公開發行、外部邀請及其他測試軌暫緩。

上傳前先核對 App 記錄和簽章。Mac 鑰匙圈目前未找到有效的本機 Apple Distribution 身分，需由使用者在 Xcode 確認分發簽章（含 Organizer 可用的雲端簽章）。Android 需使用具 SDK 37 及 Play upload key 的建置環境。iOS 與 Android 均已完成首次內測上傳。

[Apple 內部測試](https://developer.apple.com/help/app-store-connect/test-a-beta-version/add-internal-testers) · [Google Play 測試軌](https://support.google.com/googleplay/android-developer/answer/9845334)

## 個人裝置更版測試（2026-12-04）

本輪只供使用者本人的 Android 與 iOS 實機測試。候選版以本機開發安裝分發，暫停上傳 TestFlight 或 Google Play，也不增加測試人員。已發行的組建保留原狀。

| 順序 | 項目 | 通過條件 |
|---|---|---|
| 1 | 大D的主機自動連線 | 新裝置啟動後自動連到指定隔離測試環境，免手動輸入配對碼；不上傳正式主機憑證，測試環境離線有提示。 |
| 1 | Google Drive 備份（Android） | 依實際安裝包的套件與簽章登記測試 OAuth，使用指定 Google 帳號完成連結、備份及還原。Play 簽章另行驗證。 |
| 1 | Android 使用者名稱入口 | 可從好友頁找到編輯自己的名稱，修改後對方看得到。 |
| 1 | iOS 名稱鍵盤與返回 | 按完成可收起鍵盤，鍵盤顯示時也可返回，重新開啟仍保留名稱。 |
| 1 | 雙平台 Home 鈕 | 淺色、深色及錄音畫面都看得清楚；首次短暫提示，啟用系統減少動態效果時使用靜態提示。 |
| 1 | 即時翻譯斷句及標點 | 先保留語音辨識提供的標點；測試中文與英文的定稿、問句與長句，確認字幕及翻譯不重複，且保有低延遲。 |
| 2 | 照片傳遞 | 一對一直連，後續測小群；內容不經大D主機。每位收件者分別顯示已送達或待傳，離線照片留在發送者手機。 |
| 2 | 群組多人即時 GPS | 試行最多 4 人同時分享，各自開啟或停止；預設 15 分鐘，位移時約每 10 秒更新，靜止降頻；座標手機直傳，只顯示最新位置、更新時間及過時狀態。主機不留座標。第一輪只驗證前景。 |
| 2 | 未讀訊息通知 | 好友私訊與群組的新未讀訊息可在背景及鎖屏通知。點通知開對應聊天室，讀取後更新未讀數；同一則訊息不得重複提醒，正在看的聊天室直接更新。 |
| 2 | 來電與訊息通知音效 | 來電鈴聲與訊息通知音可分開選擇及試聽，保留系統預設選項。變更其中一種不影響另一種，重開 App 後仍有效，遵循系統靜音、勿擾及通知權限。 |
| 3 | 視訊對話 | 先一對一，再測最多三人直連；預設不錄影。大D主機只協調，額外 TURN 或 SFU 待確認後另作測試。 |

2026-12-04 使用者指定第二、三輪合做 Android 個人裝置候選版。先以隔離主機驗證，候選版仍限本人裝置。

先驗收既有問題修正和啟動回歸，再逐項接入直連功能。每輪記錄實際 commit、版號、裝置及結果。以上尚未進入本機候選組建。

## Android 1.1.408 Google Play 內測（2026-12-05）

使用者指定將 Android 1.1.408 上傳至現有 Internal testing。Windows UI 來源為 `457db40`；Mac 以隔離 worktree 建置，沿用套件 `tw.dylan.wristai` 與原 Play upload key。Android 146 項、talkcore 22 項測試通過，AAB 驗簽和相同 DEX 的 API 36 模擬器冷啟動通過，核對 build 408。聊天照片排版、長按及選單觸控區使用 Windows 已驗證的來源。

沒有找到可核對的新套件 Firebase 設定，Firebase 專案查詢回 HTTP 403；AAB 沿用不載入 Play Firebase 設定的建置，背景 FCM 尚未驗證。已在 Google Play Console 驗證 1.1.408 為內測軌最新版本，顯示「提供給內部測試人員」，發布時間為 2026-12-05 14:35（台灣時間）。

## 第一輪內測驗收

以「錄下內容，找得到要重聽的重點」為第一個產品任務。接著驗證翻譯和飲食，另用兩支手機驗證背景來電。測試素材使用自製的短錄音與虛構資料，每個平台安排一位沒用過大D的測試者獨立完成前三項，再由熟悉流程的人跑升級及失敗情境。

| 任務 | 通過條件 |
|---|---|
| 初次開啟 | 從內測管道安裝後可啟動；拒絕麥克風權限時知道如何重試，且仍可瀏覽其他功能 |
| 錄音與報告 | 錄一段包含決議與待辦的短會議，儲存後重新開啟仍可播放；配對主機後能產出摘要並從重點跳回原音；主機離線時原音保留並可重試 |
| 翻譯與飲食 | 完成一組支援語言的雙語字幕；新增一筆餐點並在重開 App 後仍找得到；健康同步拒絕授權時仍可記錄 |
| 遠距對話 | 兩支手機配對測試主機；接收方鎖屏時能收到來電；接聽和拒接結果正確 |
| 安裝與升級 | 各平台驗證首次安裝與同一商店測試軌更新，更新前後的測試錄音仍可讀取；另驗證 Android 側載版與商店版並存及匯出／匯入路徑 |

遇到啟動崩潰、錄音遺失、誤傳資料、無法安裝或主要任務無法完成，先停在內測並修復。每筆回報記錄平台、裝置、OS、大D版本、重現步驟、預期與結果。畫面與附件只用測試資料。

**測試者說明草稿**

這一版請先錄一段約一分鐘的模擬會議，包含一個決定和一個待辦。儲存後找回錄音、產出報告，再從摘要跳回原音。接著試一次雙語翻譯和新增餐點。若有步驟卡住，請回報做到哪一步、畫面上看到什麼，以及手機型號和大D版本。

## 已確認的上傳缺口

- iOS 候選基準 `76eb58c`（1.1.343，build 343）已通過 Release 無簽章封存，內含手機、手錶、小工具及廣播擴充功能。封存可見 WebRTC 的隱私宣告，App 自身宣告尚待補核。後續基準 `d49988e`（1.1.344，build 344）已完成開發簽章封存。以 TestFlight Internal Only 模式嘗試分發時，Xcode 回報缺 Apple Distribution 憑證或可用的私鑰，以及手機、手錶、小工具和廣播擴充功能共四份 App Store 描述檔；上傳未完成。

- App Store Connect 已建立「大D」（Apple ID 6842674882、Bundle ID `tw.dylan.wristai`、主要語言繁體中文、SKU `dylan-ios`）。TestFlight 已建立「大D 內部測試」群組，關閉自動分發，帳戶持有人完成 build 346 的出口合規設定。已驗證 1.1.346 加入群組，群組有 1 個組建、0 位測試者，待確認邀請名單。
- Play Console 的個人開發者帳戶尚無 App 記錄。Google Play 查詢確認 `com.example.wristai` 已被占用，`tw.dylan.wristai` 可申請，尚未保留。建議作為手機與 Wear OS 共用的商店 applicationId，保留目前的程式 namespace 與既有 debug 版本識別碼。協調實作後驗證 Data Layer、Firebase／FCM、Google Drive OAuth、依套件名稱衍生的 authority 或回呼，並驗證側載版資料如何轉移。
- Play Console 建立 App 時要求開發者政策、Play App Signing 條款及出口法規聲明。由帳戶持有人核對後提交。售價決策留待確定商業模式；本輪只驗證內測分發。

Xcode Organizer 後續完成分發簽章，Apple 拒絕 build 344 的 watchOS `WKBackgroundModes=audio`。上架分支改用 `UIBackgroundModes=audio`。build 346 重建後 Xcode 顯示上傳完成。WebRTC 缺 dSYM 為獨立警告，尚待取得相同 UUID 的供應商符號檔。

iOS 1.1.397（build 397，`14aa55d`）包含新版圓弧 Home 鈕與首頁手錶、耳機、麥克風裝置列。已完成 Release 封存與 TestFlight Internal Only 上傳，Apple 後台處理中。build 346 仍是群組內現有版本。

## Android 內測候選版 1.1.397

已把 Fold5 的新版圓弧 Home 鈕、首頁裝置狀態與好友介面匯入上架分支。Play 候選版使用 `-PdylanPlayBuild=true`，手機與 Wear OS 共用 `tw.dylan.wristai`。原本的側載建置沿用其套件 ID，可與 Play 版並存。Play 版是獨立的 Android 應用程式，既有私有資料需另外驗證匯出與匯入。

```sh
./gradlew -PdylanPlayBuild=true :app:bundleRelease
```

使用者已指定由 Mac 保管 Play upload key，私鑰檔與密碼在版本庫外，密碼放 macOS 登入鑰匙圈。用 upload key 簽署 AAB，再以 Play Console 的 Internal testing 軌上傳。Play 版推播使用獨立的 `firebase.play.properties`，需先登記新套件的 Firebase Android App；Google Drive OAuth 需核對 Play 簽署憑證。先驗收手機，Wear OS 發行另依裝置類別配置。帳戶持有人已建立 Play Console 的「大D」，已核對 Internal testing 軌可用。Mac 已安裝 SDK 37 並成功建置。1.1.397（build 397，基準 `330ce01`）通過 146 項單元測試，合併後 manifest 的套件與版號正確，AAB 已簽署並通過 jarsigner 驗證。Google Play 已驗證並推出到 Internal testing；後台顯示「提供給內部測試人員」。目前未指定測試人員，Play 另提示原生程式碼缺少偵錯符號，兩者均未阻擋推出。

## 內測回報與驗收（2026-12-04）

| 回報 | 已確認的現況 | 修正與驗收 |
|---|---|---|
| 大D的主機要預設連線 | iOS 與 Android 現有流程要求配對或已有裝置憑證 | 為內測版預設隔離測試主機，讓測試者首次啟動可直接使用，無須在 App 手動輸入配對碼。使用範圍限測試資料；需確認測試主機入口與裝置授權方式。驗收乾淨安裝、自動連線及離線提示。 |
| Google Drive 備份無法測試 | 交接的 OAuth 設定是側載套件與 debug 簽章；Play 版需要獨立登記。目前 iOS 尚無 Drive 備份。 | 在既有 Google Cloud 專案核對 `tw.dylan.wristai` 與 Play App Signing 憑證 SHA-1 的 Android OAuth 用戶端及測試使用者。用 Play 安裝版驗證連結、備份和取回。 |
| Android 找不到使用者名稱 | 現有入口在「對話 → 圓弧選單 → 設定 → 你的名字（對方會看到）」。 | 評估在好友頁自己的個人資料入口加上可辨識的「編輯名稱」。驗收首次使用者能找到，且修改後對方看見新名稱。 |
| iOS 編輯使用者名稱後無法返回 | 名稱欄位逐字儲存，目前無明確的完成及鍵盤收合操作。 | 加上「完成」以收起鍵盤，確保返回控制項在輸入時仍可用。驗收不改文字、改名及鍵盤顯示時均能返回，重開仍保留設定。 |
| Home 鈕不顯眼 | 兩平台以角落的圓弧按鈕操作。 | 先提高按鈕與背景對比，再測低幅度光圈提示。動態只在首次引導短暫播放，系統啟用減少動態效果時使用靜態提示。驗收淺色、深色及錄音時可辨識。 |

以上是待修與待實機確認項目，尚未納入已分發的內測組建。

## 後續公開階段備用資料

## 商店文案草稿（繁體中文）

- **名稱** 大D
- **App Store 副標題** 錄音報告、即時翻譯與飲食記錄
- **Google Play 簡短說明** 整理錄音與會議重點、查看雙語字幕，記下每天的飲食。
- **完整說明**

大D把錄音、翻譯和飲食記錄放在同一個 App。

錄下會議或匯入音檔，將內容整理成逐字稿、摘要和待辦清單。查看重點時，可以回到對應的原音片段，也能匯出報告。

使用即時翻譯查看雙語字幕。記錄每天的餐點、查看營養統計，也可在授權後同步營養資料到手機的健康服務。

部分辨識、AI 報告及遠距對話功能需要連線並完成服務設定。可用的語言和功能依裝置與設定而異。

## 資料與權限盤點

依首發候選版、實際啟用的服務及第三方 SDK 確認下表，再填 Apple App Privacy 與 Google Play 資料安全性表單。

| 功能／資料 | 已有實作 | 送審前確認 |
|---|---|---|
| 錄音、媒體、逐字稿、報告 | 本機錄音與匯入，依選用功能送主機或 AI 服務 | 每條上傳路徑的接收方、傳輸保護、保留期限及刪除方式 |
| 翻譯 | 裝置端翻譯；台語辨識可經大D的主機 | 語音辨識各語種的實際處理位置，以及拍照、語音及修正回報的傳輸路徑 |
| 飲食及健康 | 飲食記錄與營養資料；依授權寫入 HealthKit 或 Health Connect | 釐清 AI 飲食分析與健康資料同步的資料界線，完成 Play 健康應用程式聲明 |
| 位置 | Android 宣告精確、概略和背景位置權限；錄音有位置記錄功能 | 決定首發是否需要背景位置；保留時準備用途、告知與審查證據 |
| 對話及身份 | 主機配對、使用者 ID、個人資料、好友、聊天及來電推播 | 盤點訊息與頭像留存、APNs／FCM token、帳號刪除規則是否適用，以及封鎖、檢舉和處理流程 |
| 選用備份及匯出 | Google Drive 備份、Notion 匯出 | 逐平台核對可用性、授權範圍與撤銷／刪除方式 |

## 公開隱私頁草稿

大D可在裝置上保存錄音、翻譯與飲食記錄。當你使用需要主機或第三方服務的功能時，該功能會傳送處理所需的內容。例如，使用主機語音辨識會傳送音訊，使用遠距對話會傳送通話或聊天所需的資料。啟用健康同步時，大D會依你授予的權限寫入營養資料。使用雲端備份或 Notion 匯出時，所選內容會傳送至你連結的服務。

發布前補齊並核對營運者與聯絡方式、實際接收者與用途、位置及通知資料處理、各類資料的留存與刪除流程、使用者權利與生效日期。備妥公開的隱私政策與支援網址，以及 App 內可達的隱私政策入口。

## 審查與建置

- 準備一份無個資的錄音和截圖資料。截圖優先涵蓋錄音與報告、雙語字幕、飲食記錄，再按兩站後台要求補尺寸及裝置類別。
- 審查備註提供錄音和翻譯的操作路徑。受限功能準備隔離的示範主機、短期可用的配對方式和測試身份，由商店審查欄位提供。測試背景來電時另外核對 APNs production／FCM。
- 資料安全性表單先按實際連線驗證。iOS 目前允許任意載入，Android 目前允許明文流量。確認候選版會使用哪些 HTTP／HTTPS 路徑，再填傳輸加密聲明。
- iOS 使用 `Dylan` 的 Release 設定做 distribution archive，再以 Xcode Organizer 驗證、上傳至 TestFlight Internal Only。核對封存內各目標的簽章、推播 entitlement、隱私宣告及第三方 SDK。版本由同一候選 commit 產生。
- Android 在具備 SDK 37 的建置環境執行 `./gradlew :app:bundleRelease`，驗證 AAB 已用 Play upload key 簽署後上傳 Internal testing。Wear OS 若列入首發，先確認其 Play 發行方式與共用套件 ID 的簽章安排。
- Play 正式版之前依帳號狀態安排測試。2023-11-13 後建立的個人開發者帳號須至少 12 名測試者連續加入封閉測試 14 天，再申請正式版存取權。[Google 官方說明](https://support.google.com/googleplay/android-developer/answer/14151465)

| 平台 | 套件識別碼 | 候選版本／商店進度 |
|---|---|---|
| App Store | `tw.dylan.wristai` | 1.1.346 已加入「大D 內部測試」，待確認邀請名單 |
| Google Play | `tw.dylan.wristai` | 1.1.398（398）已推出至 Internal testing，修正 build 397 啟動崩潰，實機待驗 |

[Apple 審查說明](https://developer.apple.com/app-store/review/) · [Apple 隱私標籤](https://developer.apple.com/app-store/app-privacy-details/) · [Apple 隱私宣告檔](https://developer.apple.com/documentation/bundleresources/privacy-manifest-files) · [Play App Signing](https://support.google.com/googleplay/android-developer/answer/9842756)

2026-12-04：基準 `f5861b5`（1.1.341）在 Xcode 27.2 通過 iOS Release 無簽章建置。正式封存、簽章、上傳及實機測試待驗。Mac 未配置 Android SDK，AAB 待在具備 SDK 37 的環境建置。
