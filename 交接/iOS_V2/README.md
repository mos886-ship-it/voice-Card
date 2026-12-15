# iOS V2 移植（Mac Claude，分支 `claude/ios-v2`）

2026-12-14 使用者：「接手做 ios V2版」。基線 `codex/v2-development` cd47ec51（Windows 基線 bc293c5）。只做模擬器；裝實機、發包要使用者當下同意。

## 怎麼開
2026-12-15 起 V2 是預設（所有版本），啟動參數 `-v1` 才看舊版。V2 外殼蓋在現行 App 上。資料存在 UserDefaults `v2-simulation-1.*`。

## 做法
- 共用規則全用 talkcore（`V2Workspace`、`todayCards`、`CardText`…），iOS 只寫畫面，檔案在 `ios/Dylan/V2/`，一個 Android 檔對一個 Swift 檔、名字相同。
- Kotlin 沒標 `@Throws` 的例外在 iOS 會讓 App 結束；iOS 呼叫會失敗的工作區動作時，經 `talkcore/.../V2Apple.kt` 的 `@Throws` 轉呼叫（新檔，不改別人的檔）。
- 圖示：`ios/Shared/Assets.xcassets/V2/`（Android `res/raw/v2_*.svg` 原檔，保留向量）。

- 資料檔：`ios/Dylan/V2/Data/` 是 Android `res/raw/v2_suggestions.json`、`v2_activities.json` 的複本，Android 改了要再複製一次。
- 主題換色：`v2Tint(0xAARRGGBB)`＝Android `tint(Color(...))`（避開 SwiftUI 的 `.tint`）。
- 截圖：啟動參數 `-v2page <路由>` 直接開某頁，`-v2fan YES` 打開扇形選單。

- 一般頁面（我的、手錶、車機…）用 `PlainPage`：照 Android Material 外殼的返回鍵＋藍鵲大D＋「模擬 · 名字」膠囊；今天／建議／佈告用 Logo 行。
- 跟 Android 的差異：底欄中間「大D」在一般頁也開扇形選單（Android 一般頁是開「大D」按鈕清單）；「安裝到手錶」iOS 開 Watch App（`itms-watchs://`）。

- TalkCore 建置：`./gradlew --max-workers=2 :talkcore:assembleTalkCoreReleaseXCFramework`（七個目標一起連結會記憶體不足）。

## 進度
| 順序 | Android 檔 | iOS | 狀態 |
|---|---|---|---|
| 1 | V2Look、V2Paper、V2Shell 外殼（Logo 行、底欄）、V2Today | V2Look/V2Paper/V2Shell/V2Today.swift | ✅ 模擬器看過（[today.png](today.png)） |
| 2 | V2Fan、V2Suggestions、V2Board（＋V2Devices 的 WatchRemind／WatchSuggestCard） | V2Fan/V2Suggestions/V2Board/V2Devices.swift | ✅ 模擬器看過（[suggestions](suggestions.png)、[board](board.png)、[fan](fan.png)）；扇形四項（說話記錄／拍照打卡／錄音報告／即時翻譯）開第 10 列的新版頁，模擬器看過；舊頁還在 `legacy/records`、`legacy/food`、`legacy/translate` |
| 3 | 聯絡人：V2Contacts、V2Friends、V2Conversations、V2Chat（＋Drafts、Media） | V2Contacts/V2Friends/V2Conversations/V2Chat.swift | ✅ 模擬器看過（[groups](groups.png)、[friends](friends.png)、[chats](chats.png)、[chat](chat.png)，送一句驗過：存檔、已讀、顯示）。iOS 沒有貼圖草稿（Android StickerDrafts），貼圖區只顯示提示；翻譯用已裝好的 Apple 翻譯，模擬器不翻。測試：`-v2send <文字>` 進聊天室自動送一句 |
| 4 | 群組：V2GroupHome、V2Join、V2CreatePage、V2Initiate、V2Templates | V2GroupHome/V2Join/V2Create 等 | ✅ 已移植、建置通過（這份表之前沒更新；本輪沒有再逐頁截圖） |
| 5 | 活動：V2Activities、V2ActivityPreview、V2ActivityScreens、V2Draw、各儀表（Golf/Ball/Hike/Ride/Dinner/Care）、V2Family、V2ShareCard | V2Activities/V2ActivityPreview/V2Dinner/V2Care/V2Hike/V2Ride/V2Ball/V2Golf/V2Night/V2Family.swift | ✅ 模擬器看過（各儀表單人／群組、活動預覽、存檔的聚餐頁）。位置共享卡（ShareNavCard、排位圖、點人看狀態）在 V2Night。未做：群組登山／騎乘把隊友位置發布給車機（Android TrackShare，iOS CarPlay 沒有這塊） |
| 6 | 我的、主題、裝置、飲食、通知：V2Personal（V2Me、V2Food）、V2ThemePage、V2Devices、V2Notify | V2Personal/V2Food/V2ThemePage/V2ThemeImport/V2Devices/V2Notify.swift | ✅ 模擬器看過（[me](me.png)、[watch](watch.png)、[car](car.png)、[theme](theme.png)、飲食、翻譯語言包、第一次問裝手錶）。主題匯入（zip 套件／JSON／貼上）、匯出套件、複製範本：用測試套件與匯出再匯入驗過；套件裡的 SVG 圖示 iOS 畫不出來，改用內建藍鵲圖（PNG／WebP 可用）。V2Notify：活動急件→系統通知＋報平安／參加／不參加／出席按鈕，建置通過、沒在模擬器觸發過 |
| 7 | 通話：V2Call、V2RealCall、V2CallSpeech | V2Call.swift | 🟡 模擬通話（語音名單、視訊格子、字幕、按鍵、縮小回到通話）模擬器看過。**未做**：V2RealCall 橋接（接上 RemoteTalk 真通話、真的擴音與鏡頭切換、系統來電接聽開 V2 通話頁）——要兩台裝置配對主機才能驗 |
| 8 | 手錶：WatchV2、WatchPagesV2、V2WatchLink → DylanWatch | DylanWatch/V2/*（WatchRecords.swift 新增）、Dylan/V2/V2WatchLink.swift、Dylan/WatchRecords.swift | ✅ 手錶模擬器（Series 12 46mm，配 iPhone 18 Pro Max 模擬器）看過：錄音頁、辨識語言（選客語留在頁上選腔調、選完回錄音頁；手錶改語言手機跟著改，手機的設定連上時推回手錶）、記錄清單（全部／飲食／月份／清除）、記錄內容（標題、時間、語言、AI、重點、說話者改名、待辦卡）、右滑返回、手錶開停手機錄音（手錶自動切到手機錄音中畫面）。搜尋開得到輸入框，模擬器打不了中文所以沒實際搜，手機端比對已自測。手機回覆在模擬器約 6 秒 |
| 9 | 車機：V2CarScreens | V2CarScreens.swift | ✅ 模擬器看過（首頁、GPS 共享、對話；App 只能直向，畫面轉 90° 畫） |
| 10 | 補齊 8 頁（Windows a5da814）：V2RecDetail、V2Record、V2FoodLog、V2FoodAnalysis（talkcore FoodWeek）、V2Photo、V2Translate、V2TranslateSettings、V2Say | V2Daily（共用元件）/V2RecDetail/V2Record/V2FoodLog/V2FoodAnalysis/V2Photo/V2Translate/V2TranslateSettings/V2Say.swift | ✅ 七頁＋錄音明細都在 iPhone 18 Pro 模擬器看過（假資料：一段錄音、兩餐）。點過：扇形→錄音報告→最近一筆→錄音明細；翻譯設定改對方語言→翻譯頁跟著變。錄音明細的播放、倍速、跳句、刪除驗過。**沒驗**：真的錄一段（說／錄音頁的麥克風）、拍照（模擬器沒鏡頭）、即時翻譯與打字翻譯（模擬器沒 Apple 翻譯語言包）、分析頁匯出報告。翻譯頁 iOS 用 Apple 翻譯（Android 用 ML Kit）；飲食記錄的「語音補記」開舊飲食頁（說話記錄不記飲食，跟 Android 一樣） |
