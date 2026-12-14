# iOS V2 移植（Mac Claude，分支 `claude/ios-v2`）

2026-12-14 使用者：「接手做 ios V2版」。基線 `codex/v2-development` cd47ec51（Windows 基線 bc293c5）。只做模擬器；裝實機、發包要使用者當下同意。

## 怎麼開
Debug 版加啟動參數 `-v2`（`xcrun simctl launch <模擬器> app.bluemagpie.chat -v2`），V2 外殼蓋在現行 App 上，不影響現行畫面。資料存在 UserDefaults `v2-simulation-1.*`。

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
| 1 | V2Look、V2Paper、V2Shell 外殼（Logo 行、底欄）、V2Today | V2Look/V2Paper/V2Shell/V2Today.swift | ✅ 模擬器看過（[today.png](today.png)）；扇形選單、其他頁是占位 |
| 2 | V2Fan、V2Suggestions、V2Board（＋V2Devices 的 WatchRemind／WatchSuggestCard） | V2Fan/V2Suggestions/V2Board/V2Devices.swift | ✅ 模擬器看過（[suggestions](suggestions.png)、[board](board.png)、[fan](fan.png)）；扇形四項點了先進占位頁 |
| 3 | 聯絡人：V2Contacts、V2Friends、V2Conversations、V2Chat（＋Drafts、Media） | V2Contacts/V2Friends/V2Conversations/V2Chat.swift | ✅ 模擬器看過（[groups](groups.png)、[friends](friends.png)、[chats](chats.png)、[chat](chat.png)，送一句驗過：存檔、已讀、顯示）。iOS 沒有貼圖草稿（Android StickerDrafts），貼圖區只顯示提示；翻譯用已裝好的 Apple 翻譯，模擬器不翻。測試：`-v2send <文字>` 進聊天室自動送一句 |
| 4 | 群組：V2GroupHome、V2Join、V2CreatePage、V2Initiate、V2Templates | | 待做 |
| 5 | 活動：V2Activities、V2ActivityPreview、V2ActivityScreens、V2Draw、各儀表（Golf/Ball/Hike/Ride/Dinner/Care）、V2Family | | 待做 |
| 6 | 我的、主題、裝置：V2Personal（V2Me）、V2ThemePage、V2Devices（我的裝置、手錶版大D頁、車機版大D頁） | V2Personal/V2ThemePage/V2Devices.swift | ✅ 模擬器看過（[me](me.png)、[watch](watch.png)、[car](car.png)、[theme](theme.png)）。未做：飲食頁、V2ShareCard、V2Notify、主題匯入／匯出、翻譯語言包（Android 開舊版頁）、車機三個畫面（第 9 步） |
| 7 | 通話：V2Call、V2RealCall、V2CallSpeech | | 待做 |
| 8 | 手錶：WatchV2、WatchPagesV2、V2WatchLink → DylanWatch | DylanWatch/V2/*、Dylan/V2/V2WatchLink.swift | 🟡 建置通過，手錶模擬器還沒核對（等使用者給權限）；記錄明細、辨識語言頁未做 |
| 9 | 車機：V2CarScreens | | 待做 |
