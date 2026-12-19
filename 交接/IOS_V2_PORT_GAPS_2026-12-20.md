# iOS V2 移植缺口盤點（2026-12-20，給 Mac Codex）

Dylan：「main2 整合是否不完全，mac codex 做出的 iOS 版介面與內容還是有差異」。

## 結論

- **Android 側的 main2 整合是完整的**：`main2`（`9ccb4de0`）＝ `origin/main2`（`23af2723`）＋ 合併 `haha/v2-chat-live`（merge commit `7320a16a`，133 個 commit 全進）；
  `git diff haha/v2-chat-live main2 -- app/src/main shared/src talkcore/src` 為空；`main2` 與 `origin/main2` 無落後。
- **差異不在整合，而在 iOS 端移植進度**：Mac 的 `origin/codex/main2-ios` 是以 `main2@9ccb4de0` 為底再 7 個 commit（最後 `b3472e6f` 2026-12-20 00:55「bigD Record signed main2 iOS candidate installed on iPad」）。
  `ios/Dylan/i18n/strings.json` 與 Android `shared/src/main/assets/i18n/strings.json` 同步（Android 有的 key 全有、en/ja/ko/vi 一致），
  但 **Swift 畫面端沒有跟上 2026-12-19～20 的 Android V2 改動**（用 `git grep` 在 `ios/Dylan` 排除 `*.json` 查）。

## 缺口（Android main2 有、iOS Swift 無或仍是舊版）

| # | 功能（Android 檔案） | iOS 現況證據（origin/codex/main2-ios） |
|---|---|---|
| 1 | 記錄頁重建：時間軸總庫、篩選（飲食／錄音報告／通話／已完成活動）、日期分組（今天／昨天／本週稍早）、新手提示卡、匯出與備份（`ui/V2Records.kt`） | `ios/Dylan/V2/V2Activities.swift:573` `struct V2Records` 仍是舊的 `Head("記錄")`＋搜尋＋活動卡＋餐點＋meetings 清單；grep 飲食摘要／新手提示／匯出全部記錄／本週稍早 = 0 |
| 2 | 騎乘感測器頁：四台裝置（踏頻／心率／功率／速度）狀態＋連接／中斷＋常見品牌範例＋數據來源說明（`ui/V2Sensors.kt`） | Swift grep：騎乘感測器／常見品牌範例／數據來源說明／連接中… ＝ 0（只有 `V2Ride.swift:178` 示範字「藍牙踏頻感測器」） |
| 3 | AI 模型頁：大D 內建／Gemini／Groq／OpenRouter／Qwen＋本地＋進階、各引擎金鑰欄與「立即驗證」（`ui/V2AiModels.kt`、`ai/AiConfig.kt` 的 GROQ／OPENROUTER） | Swift grep：Groq／OpenRouter／選引擎／立即驗證／大D 內建 ＝ 0（Gemini 的 218 筆是既有引擎設定字） |
| 4 | 介面語言真頁（跟系統／繁中／English／한국어／日本語／Tiếng Việt＋✓）（`ui/V2UiLang.kt`、`AppLocale.OPTIONS`） | 有 `uilang` route（`V2Personal.swift:15,30`），但 Swift grep：App 畫面顯示的語言／跟著手機的語言設定 ＝ 0（字串表有，畫面沒用） |
| 5 | 我說的語言可多選（國語／台語／客語／日語／越南語／韓語 pill、`meList`、翻譯頁「我說的 · N 種」＋點選切換）（`V2TranslateSettings.kt`、`V2Translate.kt`） | Swift grep：可多選＝0、我說的語言（點哪個就用哪個說）＝0；只有 `V2TranslateSettings.swift:78` 單一「我說的語言」與 `meList` 3 筆（未見多選 pill 列） |
| 6 | 分享打卡改對外分享（對外預覽、帶照片最多 3 張、選群組、`🔥 約 …`、貼到佈告欄）（`ui/V2FoodHome.kt`） | Swift grep：對外分享／對外預覽／要分享到哪個群組／🔥 約 ＝ 0 |
| 7 | EMA 繪馬木牌外框與紅吊繩圖示（`EmaIcon`／`EmaPlaque`，`ui/V2Bulletin.kt`） | Swift grep：EmaIcon／EmaPlaque／繪馬／EMA（Swift）＝ 0（EMA 字串在 strings.json，Swift 畫面沒用；別忘了／🔔 已有） |
| 8 | 四個主頁（首頁／聊天／記錄／我的）左右滑循環＋slide+fade 翻頁（`V2Today`／`V2Shell` pointerInput＋`pageTurnSpec`） | `V2Shell.swift`／`V2Today.swift` 無 DragGesture；pageTurn＝0（Swift 的 DragGesture 只在影片／照片／RemoteTalk） |

## 備註

- **TalkCore 要重建**：`TwChatSlang`／`ChatSlang` 在 `talkcore/src/commonMain`（commonMain 新程式），Mac 需跑 `./gradlew :talkcore:assembleTalkCoreXCFramework` 才會進 iOS 的 `TalkCore.xcframework`（strings.json 已同步不影響）。
- 「別忘了＋🔔」iOS 已有（`V2Suggestions.swift:58`、`V2Today.swift:69`、`V2Shell.swift:448`）。
- 另有兩條舊 Android 分支未在 main2（非本次 iOS 差異）：`origin/codex/v2-settings`（`d7172795`，把舊設定入口換成主題化 V2 設定分區，`V2SettingsScreen` 不在 main2）、`origin/hermes/chat-e2e`（`b50d00d7`，其檔案 main2 都有了）；要不要收進 main2 由 Dylan 決定。
