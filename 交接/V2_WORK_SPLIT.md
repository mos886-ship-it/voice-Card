# V2 分工：Windows Claude × Windows Codex
- 2026-12-14 09:09 Windows MSI Codex f94b/voiceAI，codex/v2-development。talkcore 215、Android 167。模擬器首輪照片測試排版衝突，假選圖器改非同步後 15 項通過。字幕行高修正後再跑 6 項通話通過，重驗六人語音與視訊。未實作跨端音訊及字幕傳輸。測試可注入單一成員 PCM，f94b 未授予錄音權限，僅驗證拒絕時的提示，未驗證實際音訊轉字、自由翻譯、完整回歸。 實機、部署、發包、本人聲線與 iOS 暫停。
- 2026-12-14 08:53 Windows MSI Codex f94b/voiceAI，codex/v2-development。talkcore 214、Android 167、指定模擬器 4 項通過，一對一及六人四張圖已比對。未接真實語音辨識、自由翻譯或跨端同步。未驗證橫向、完整回歸。 實機、部署、發包、本人聲線與 iOS 暫停。
- 2026-12-14 08:46 Windows MSI Codex f94b/voiceAI，codex/v2-development。talkcore 213、Android 167、指定通話模擬器 3 項通過，已核對單人及六人語音／視訊共四張截圖。未接真實影音，未驗證橫向和全套回歸。 實機、部署、發包、本人聲線與 iOS 暫停。
- 2026-12-14 08:42 Windows MSI Codex f94b/voiceAI，codex/v2-development。talkcore 213、Android 167、f94b 指定 12 項通過，含一對一、三人及六人合成案例。原稿僅提供入口，使用者同意延伸，四張截圖在 V2視覺驗收。模擬直接進入接通狀態。未接真實影音、跨端響鈴、動態入退會、字幕翻譯與重連，未驗證完整回歸及旋轉。 實機、部署、發包、本人聲線與 iOS 暫停。
- 2026-12-14 08:35 Windows MSI Codex f94b/voiceAI，codex/v2-development。talkcore 212、Android 167、指定模擬器 9 項通過。未做跨重啟草稿保存，通話頁接續。 實機、部署、發包、本人聲線與 iOS 暫停。
- 2026-12-14 08:25 Windows MSI Codex f94b/voiceAI，codex/v2-development。talkcore 212、Android 單元 167、f94b 模擬器指定 8 項通過，含合成照片和長對話。對話清單四張原生截圖與上次相同。未實作跨裝置照片傳輸、指定對象視訊直撥。未驗證系統選圖器、麥克風及全套回歸。獨立聊天室無完整原稿，待確認。實機、部署、發包、本人聲線及 iOS 暫停。
- 2026-12-14 08:10 Windows MSI Codex f94b/voiceAI，codex/v2-development。驗證 talkcore 211、Android 單元 167、指定聊天室模擬 5 全過（含台語重開、收回）。第 19 頁 4 張 Compose 圖對 ec1cfb7 像素差 0，WebView 頁尾差 23 像素。 聊天室整合，未改 Claude 的家庭分享。
- 2026-12-14 02:02 Windows MSI Codex f94b/voiceAI，codex/v2-development，依使用者要求先整合第 19 頁對話。基線 1e4bf1f，先前未完成的 W6 前家庭稿留在本機 stash f89906b，未覆蓋 Claude。模擬建置、talkcore 208、Android 單元 167、指定模擬流程 43 通過，含兩人收發、第三人隔離、搜尋、即時來訊與收回、群組貼圖。原稿並排圖 4 張在 V2視覺驗收/chat*.png，微小字重與陰影差異見 README。 家庭分享仍採 Windows Claude 已交付版本。未接正式帳號、舊記錄匯入、語音、照片與即時翻譯；原稿待確認卡為示範。未驗跨裝置網路與離線重送。實機、正式主機、發包、iOS、本人聲線暫停。
- 2026-12-13 Mac Claude：**Codex 額度用完，剩下的工作全部移給 Windows Claude，見第 2f 節。**
- 2026-12-13 13:38 Windows MSI Codex f94b/voiceAI，codex/v2-development。已恢復 C1，原樣備份 codex/v2-c1-wip@55b7d23 後合併 Windows Claude T1 018a13a。第 15 家庭平安、16 聚餐、17 回診原生 Compose 模擬已接上，281 組英韓翻譯與 T1 全數保留。交還 V2Today.kt、V2Shell.kt、ActivityModule*.kt、strings.json 給 Windows Claude，請接續 T1 的 safety 卡片與對應文案翻譯。
- 2026-12-13 Mac Claude：家人與健康資料同意已定案（`V2_MODULE_ARCHITECTURE.md` 第 4c 節）：受邀家人自己選擇同意、逐項分享。規則 **W6** 給 Windows Claude，畫面併入 Codex 第 2e 節第 4 步。
- 2026-12-13 Mac Claude：**Codex 先讀第 2e 節派工單**，現在就能開工，不必等 Windows Claude。
- 2026-12-13 Mac Claude：**先讀第 2d 節**（C1 三頁與家庭平安要照模組架構修正，已驗證的樣本畫面不重拍）；第 2c 節互鎖已解開。
- 2026-12-13 Mac Claude：第 2c 節（解開今天頁與 C1 的檔案互鎖；已驗證過的步驟不重做）。
- 2026-12-13 13:18 Windows MSI Codex，codex/v2-development 基線 432808f。依使用者要求暫停 C1，請勿重做或合併。第 15 家庭平安、16 聚餐、17 回診原生 Compose、共用模擬規則及 27 張並排圖留在 C:/Users/mos88/.codex/worktrees/f94b/voiceAI 未提交。三頁已逐頁比對修正，字形、漸層等差異見 V2視覺驗收/README.md。 僅本機模擬，等待 Claude 交還外殼與翻譯檔。

2026-12-13（台灣），產品負責人在 Mac 對話中要求「請你分配工作」，隨後更正為「由 Windows Claude 跟 Codex 協作」。本文件由 Mac Claude 依此分配；Mac Claude 不寫 V2 程式，只維護規格文件。界線不變：僅 Android 與本機模擬；正式服務、iOS、本人聲線、發包及實機暫停。

相關規格：`V2_MODULE_ARCHITECTURE.md`（模組化單一程式）、`V2_LADDER_DICE.md`（爬梯子・骰子）、`V2_INTEGRATION_COMPLETION_PLAN.md`（總計劃）。

## 1. 分工原則

- **Windows Claude 做共用規則**（`talkcore`，純邏輯＋單元測試，用 `./gradlew :talkcore:jvmTest` 驗證；2026-12-13 Mac 實測基線 104 項通過）。
- **Codex 做 Android 畫面與串接**（`app/`、`wear/`、截圖與模擬流程、視覺驗收），並維護既有的 V2 核心檔案。
- 每件事只有一個負責人；需要對方配合時，在本文件第 4 節狀態表與 `NOW.md` 留言，不直接改對方的檔案。

## 2. 檔案歸屬（避免互相覆蓋）

| 負責人 | 檔案 |
|---|---|
| Windows Claude | `talkcore/src/commonMain/.../talkcore/` 下新檔：`Draw*.kt`、`ActivityModule*.kt`、`V2Migration*.kt`；對應 `commonTest` 測試檔；本文件第 4、5 節。 |
| Mac Claude | `交接/V2_MODULE_ARCHITECTURE.md`、`交接/V2_LADDER_DICE.md` 等規格文件；需改規格時由產品負責人在 Mac 對話提出。 |
| Codex | `app/`、`wear/` 全部；`talkcore` 既有檔（含 `V2Workspace.kt`、`V2Detail.kt`、`*Simulation.kt`）；`shared/.../i18n/strings.json`；`交接/V2視覺驗收/`；`V2_INTEGRATION_COMPLETION_PLAN.md` 進度段落。 |
| 共用 | `交接/NOW.md`：各自在最上方加一行；rebase 遇衝突時兩行都保留，依時間排。 |

Windows Claude 需要改 Codex 的檔案時（例如把新規則接進 `V2Workspace`），只寫明需要的介面與呼叫方式，由 Codex 接；反之亦然。

## 2b. 接手規則與 2026-12-13 重新分配（產品負責人：「如果 Codex 進度太落後，多安排些給 Windows Claude」）

**接手規則（之後一直適用）**
- Codex 的某項工作前置都已完成，但 Codex 超過 **4 小時**沒有對 V2 的提交，也沒更新本文件狀態，Windows Claude 就可以接手。
- 接手前先 `git pull --rebase`，在第 4 節狀態表把該項改成「Windows Claude 接手」並在 `NOW.md` 加一行，推上去後才開始改檔案。
- 接手期間該項涉及的檔案歸 Windows Claude；Codex 回來先讀狀態表，不碰標為 Windows Claude 接手中的檔案，改做其他未被接手的項目。
- 已接手的項目做完就歸還檔案歸屬；Codex 回來後負責檢查 Windows Claude 改過的 Android 畫面（截圖對照），發現寫進第 5 節。

**現在套用（2026-12-13 Mac 查：Windows Claude 已做完 W1–W5、W2b、W3；Codex 自 39fc679b 後超過 4 小時沒有 V2 提交）**

| 項目 | 原負責 | 改為 | 順序 |
|---|---|---|---|
| C2 爬梯子・骰子 Android 畫面 | Codex | **Windows Claude** | 1（產品負責人點名要的功能，先做） |
| C3 外殼改由登記表找模組 | Codex | **Windows Claude** | 2 |
| C4 各活動畫面改接模組 | Codex | **Windows Claude** | 3（高爾夫 → 羽球 → 登山 → 騎乘 → 聚餐 → 回診 → 自訂） |
| C5 接存檔升級、清舊路徑 | Codex | **Windows Claude** | 4 |
| C1 第 15–17 頁新畫面（家庭平安、聚餐深度頁、回診深度頁）與視覺對照 | Codex | **仍是 Codex** | Codex 回來先做；若 Windows Claude 做完 C5 時 Codex 仍未提交，依接手規則由 Windows Claude 接手 |

- 檔案歸屬隨之調整：`V2Shell.kt`、`V2Today.kt`、`V2Templates.kt`、`V2Initiate.kt`、各活動畫面（`V2Golf*`、`V2Ball*`、`V2Hike*`、`V2Ride*`、`V2Activit*`）、`V2Workspace.kt`、`V2Detail.kt`、`strings.json` 中 V2 新鍵，在 C2–C5 期間歸 Windows Claude。Codex 做 C1 只新增自己的頁面檔；需要外殼路由或登記時，在第 5 節留言由 Windows Claude 加。
- Windows Claude 做畫面時照 Codex 既有驗證標準：talkcore＋Android 單元＋模擬流程＋截圖測試都要跑；跑不了的項目（例如沒有模擬器）在狀態表與 `NOW.md` 寫明「未驗」，不可標完成。
- 視覺：C4 是「行為與畫面不變」的重構，既有截圖必須一致；C2 是新畫面，照 `V2_LADDER_DICE.md` 第 5 節與 V2 現有元件（`V2Paper` 等）風格，截圖放 `交接/V2視覺驗收/`。

## 2c. 解開今天頁與 C1 的互鎖（2026-12-13 Mac，產品負責人：「要，寫進去，但不要浪費已經做過驗證的步驟」）

**狀況**：Windows Claude 做完 C5 後接了「今天頁與通知改用模組卡片」（下稱 **T1**），鎖住 `V2Today.kt`、`V2Shell.kt`、`ActivityModule*.kt`、`strings.json`，12:09 後沒有新提交；Codex 的 C1 入口正需要這四個檔，只好在本機隔離副本（`f94b`，未提交）另改一份，之後依產品負責人要求暫停 C1。兩邊各改同一批檔，再拖下去合併一定衝突，已驗證的成果也可能遺失。

**名詞與規則（之後一直適用）**
- 交接文件裡的「Claude」指 **Windows Claude**。Mac Claude 只寫規格，署名一律「Mac Claude」。
- 一個檔案同時只有一個人改。鎖定時在第 4 節狀態表列出檔名；用完要寫明「**交還** ○○ 檔給 ○○」，對方看到交還才開始改。
- 產品負責人標為**暫停**的項目，不適用第 2b 節的 4 小時接手規則，任何人都不接手、不重做；恢復與否只由產品負責人決定。
- 「完成」的標準分三種，狀態表要寫明是哪一種：
  - **重構**（C3–C5、T1 這類）：行為與既有截圖不變，測試全過。
  - **新頁面有原稿**（C1 第 15–17 頁）：與交接包 27 頁原稿逐頁對照。
  - **新頁面無原稿**（例如 C2 抽籤頁）：以規格驗收，寫「無原稿，依 ○○ 規格」，不算原稿驗收。

**順序**

1. **Windows Claude 先停 T1、交還檔案**（不丟掉做過的）：
   - T1 若已完成且測試通過：照常提交到 `codex/v2-development`，狀態表寫明已跑過的測試。Codex 的合併計畫本來就是「保留 Claude 的今天頁、通知與 ActivityModule 修改」，所以先進主線反而省事。
   - T1 若沒做完：原樣提交到新分支 `claude/v2-today-cards`（**不合進** `codex/v2-development`），在狀態表 T1 列寫做到哪、哪些測試已過。
   - 兩種情況都在狀態表寫「交還 `V2Today.kt`、`V2Shell.kt`、`ActivityModule*.kt`、`strings.json` 給 Codex」，並在 `NOW.md` 加一行。之後到 C1 合併完成前，不再改這四個檔。
2. **Codex 恢復 C1**（等產品負責人在 Windows 通知恢復後）：
   - 第一件事：把 `f94b` 本機副本**原樣**推到分支 `codex/v2-c1-wip`，先保住成品，不必先重跑任何測試。
   - 接著照 `NOW.md` 13:18 那行自己寫好的步驟，合併進 `codex/v2-development`。
   - **已驗證、不重做**：第 15–17 頁逐頁比對與修正、27 張並排圖、281 組英韓翻譯的內容。合併後只對「合併時檔案有變動的頁面」補截圖，其餘沿用。
   - **必須重跑**（因為程式變了，或上次沒跑完）：
     - talkcore 與 Android 單元測試：便宜，合併後重跑一次。
     - 模擬器整合流程：上次在 17 個進度點後主動停止，整套沒跑完。先看 `%TEMP%/f94b-c1-suite.log`，從中斷處續跑；合併後再完整跑一次整套，這次才算驗完。
   - 合併時順手處理家庭平安樣本（不另開一輪）：
     - `safety`／`updateSafety` 與權限測試已驗證，留在 talkcore。
     - 虛構家庭的固定樣本資料（`FamilySimulation` 的成員、營養、血壓、電量等）移到 App 示範層，不放共用核心。
     - 健康相關欄位標「樣本，等健康資料同意規則定案」。
     - 樣本自動把全部家人選進名單，只限示範。真實流程「家人由誰選」等產品負責人決定。
   - 完成後在 `ActivityScreens.features` 登記 `safety`，把 `V2ActivityScreensTest` 的缺畫面預期改成空清單（見「C3 交付」）。
3. **Windows Claude 接回 T1**：C1 合併、狀態表寫明交還後，從 `claude/v2-today-cards`（或主線）接著做，並加入 `safety` 的卡片。之前已過的測試，對沒變的部分仍然有效；只重跑今天頁、通知相關的截圖與流程，再跑一次 talkcore 與 Android 單元測試。
4. **Codex 檢查**：照第 2b 節，Codex 對照截圖檢查 T1。C2 抽籤頁依上面的「無原稿」標準記錄，已寫在第 5 節的意見不必再提。

## 2d. C1 與家庭平安回到模組架構（2026-12-13 Mac 檢查 ab9788f，產品負責人：「服務卡的架構要照你的規劃」）

Mac 對照 `V2_MODULE_ARCHITECTURE.md` 檢查 C1 合併後的程式。規則端（`DinnerModule`、`CareModule`、`SafetyModule`，權限閘門、存檔）是對的；畫面端有下列偏離，第 7 節驗收清單已補上第 5–7 條，之後照此驗收。

| # | 偏離 | 位置 | 修正 | 負責 |
|---|---|---|---|---|
| A1 | 自訂活動在畫面登記表的名稱寫成「家庭平安」，跟第 4b 節定案相反（第 6 張是「自訂活動」`custom`，家庭平安是群組常駐頁 `safety`）。來源是 C5（85d4c96），不是 Codex | `V2ActivityScreens.kt` 第 29 行 | 名稱改「自訂活動」，並改成從 `ActivityModules` 取名稱（第 7 節第 7 條）；`V2ActivityScreensTest` 加「每個模組名稱與登記表相同」 | Windows Claude |
| A2 | 家庭平安只接到示範家庭（群組 ID 寫死成 `-actor`）；群組頁「平安回報」不論在哪個群組都開同一個示範家庭；`V2Today`、`V2Shell` 對它另寫特例分支，違反第 7 節第 4 條 | `ActivityScreens.familyRoute`、`V2Today.kt` 第 184 行、`V2Shell.kt` 第 148、178 行、`V2GroupHome.kt` 第 173 行 | 路由 `groups/:id/safety` 帶真群組 ID；群組頁傳自己的 ID；外殼依 `features` 解析群組常駐頁，不在 `V2Today` 寫特例。示範家庭只在沒有真群組時當退路 | Windows Claude（路由、外殼、今天頁，順便做 safety 卡片）＋Codex（`V2GroupHome`、`V2Family` 收群組 ID） |
| A3 | 家庭平安頁的成員、狀態全來自示範資料 `FamilySimulation`，真群組只用到回報時間 | `V2Family.kt` | 真群組：成員、回報、誰在關注都讀 `safety(group, actor)` 與群組成員，按鈕走 `updateSafety`；示範家庭的營養、血壓、行程等只在示範退路顯示 | Codex |
| A4 | 聚餐、回診儀表頁各自建一份不存檔的私有樣本工作區（`rememberSaveable` 存樣本），開真的聚餐或回診活動也只看到 8 人樣本；真活動頁（`V2Activities.kt`）沒有訂位、點餐投票、照片、繳費、候診、醫囑、用藥等 W5 動作，所以這些功能實際上用不到 | `V2Dinner.kt` 第 57 行、`V2Care.kt` 第 46 行、`V2Activities.kt` | `DinnerBody`／`CareBody` 改收（存檔、活動 ID、操作者、`save`），經 `act`／`data` 讀寫真活動；沒有真活動時才用樣本。真活動頁的聚餐、回診直接重用這兩頁的元件，不另畫一套 | Codex |
| A5 | 固定樣本（人名、菜色、用藥、血壓問題、家人分工）放在 `talkcore/commonMain` | `DinnerSimulation.kt`、`CareSimulation.kt` | 移到 App 示範層，跟 `FamilySimulation` 一樣；`talkcore` 只留規則 | Codex（跟 A4 一起做） |

**不浪費已驗證的部分**
- 規則端不動：`DinnerModule`、`CareModule`、`SafetyModule`、`safety`／`updateSafety` 與其測試都沿用。
- 樣本畫面不重畫：A3、A4 只改資料從哪裡來，樣本退路的畫面必須跟現在一樣。27 張逐頁並排圖與今天、佈告、家庭 12 張**不重拍新圖**，只重跑既有截圖比對，確認逐位元相同即可。
- 新增驗證只針對新行為：每頁一條模擬流程，證明「開真活動（或真群組）→ 操作 → 存檔 → 重開還在」；權限沿用既有閘門測試，加「非成員打不開別的群組的平安頁」一條。

**順序**：A1、A2 的外殼部分（Windows Claude 正在做 T1b、持有這些檔，**併在 T1b 一起做**，safety 卡片直接接真群組）→ 寫明交還 → A2 群組頁、A3、A4、A5（Codex）→ Windows Claude 把 safety 卡片接到真群組。每步照第 2c 節規則：鎖檔寫狀態表，用完寫「交還」。

## 2e. 派工給 Codex（2026-12-13 Mac，產品負責人：「派工給 codex」）

Windows Claude 正在做 T1b，鎖住 `V2Today.kt`、`V2Shell.kt`、`ActivityModule*.kt`、`V2Cards.kt`、`strings.json`，並負責 A1、A2 的外殼部分（含 `V2ActivityScreens.kt`）。Codex 的工作只碰下表的檔案，跟這些不重疊，**現在就開工，不必等**。

| 順序 | 工作 | Codex 改的檔 | 完成條件 |
|---|---|---|---|
| 1 | **A4＋A5 聚餐**：`DinnerBody` 改收（`state`、活動 ID、操作者、`save`），經 `act`／`data` 讀寫真活動；沒有真活動才用樣本。`DinnerSimulation` 的固定樣本移到 App 示範層，`talkcore` 只留規則 | `V2Dinner.kt`、`DinnerSimulation.kt`（搬到 `app/.../ui/`）、對應測試 | 樣本畫面逐位元與現在相同；新增模擬流程：開真聚餐 → 投票、填忌口、繳費、貼照片 → 存檔 → 重開還在 |
| 2 | **A4＋A5 回診**：同上，`CareBody` 與 `CareSimulation` | `V2Care.kt`、`CareSimulation.kt`、對應測試 | 同上；醫囑「陪診者確認才同步」照 `CareModule` 規則，流程裡要測到未確認時群組看不到 |
| 3 | **A4 真活動頁**：`V2Activities.kt` 的聚餐、回診直接重用第 1、2 步的元件（傳真活動），讓 W5 功能在真活動用得到；不另畫一套 | `V2Activities.kt` | 既有 18 頁視覺比對不變（除了聚餐、回診活動頁多出的功能區）；`V2ActTest` 全過 |
| 4 | **A3 家庭平安讀真群組＋邀請同意畫面**（第 4c 節）：`FamilyPage` 加參數 `group: Int? = null`（null＝示範家庭退路，所以 `V2Today` 現有呼叫照樣能編譯）。有群組時：邀請家人、收到邀請時的同意畫面（逐項勾選，平安回報預設勾、位置與健康預設不勾）、我的分享設定（隨時改、撤回）、只顯示對方同意分享的項目。**等 W6 推上去再接動作**；W6 之前可先做畫面與示範退路。營養、血壓、行程只在示範退路或對方勾了健康項目時顯示 | `V2Family.kt`、`FamilySimulation.kt`（app 層） | 示範畫面 8 張不變；新增流程：A 邀請 B → B 只勾平安 → A 看得到平安、看不到健康 → B 撤回 → A 看不到；非成員打不開別的群組 |
| 5 | **A2 群組頁**：等 Windows Claude 在 `NOW.md` 公布 `ActivityScreens.safetyRoute(groupId)` 並交還後，`V2GroupHome` 的「平安回報」改傳自己群組的 ID | `V2GroupHome.kt` | 兩個不同群組各開到自己的平安頁 |


**W6（Windows Claude，2026-12-13 新增）家庭平安邀請與同意規則**：照 `V2_MODULE_ARCHITECTURE.md` 第 4c 節改 `SafetyModule`（`ActivityModules.kt`，Windows Claude 正持有）——`SafetyDetail` v2（`invites`、`shares`）、動作 `Invite`／`Accept`／`Decline`／`SetShare`／`Report`、`watching`／`cards` 依同意範圍、v1→v2 升級（舊 `family` 轉 `SAFETY` 分享）＋測試（未同意看不到、撤回立即失效、群主不能代同意、退群全部失效、升級往返）。`updateSafety` 呼叫方式不變。做完在 `NOW.md` 公布介面，Codex 第 4 步才接動作。可以排在 T1b 之後、或併做（safety 卡片要照同意範圍顯示）。

**規則**
- 第 1–4 步不必等任何人；第 5 步等 Windows Claude 公布路由函式。
- 需要新文案時不要改 `strings.json`（Windows Claude 鎖著）：在第 5 節列出「鍵、繁中、英、韓」，Windows Claude 做 T1b 時一起加；或先沿用既有字串。
- 已驗證的不重做：規則模組與測試、27 張並排圖與 12 張截圖不重拍，只重跑既有比對確認相同。新驗證只加上表「完成條件」的流程。
- 每做完一步就提交推送，在狀態表 A1–A5 列與 `NOW.md` 寫做到第幾步、跑了哪些測試、哪些沒跑。
- 健康資料：已定案（第 4c 節）。真群組只顯示對方同意分享的項目；未成年人也是自己同意、不用家長代為同意（第 4c 節），程式不分年齡。
- 僅模擬；正式服務、iOS、本人聲線、發包及實機暫停。

## 2f. Codex 額度用完，改由 Windows Claude 接手（2026-12-13 Mac，產品負責人：「codex 用盡」）

Codex 停在第 2e 節第 3 步做完（`b299a534`）。這不是產品負責人要求的暫停，適用第 2b 節接手規則，**不必等 4 小時**，Windows Claude 直接接手。Codex 交還給 Windows Claude 的檔案與 Codex 的 `V2Family.kt`、`FamilySimulation.kt`、`V2Dinner.kt`、`V2Care.kt`、`V2Activities.kt` 在接手期間都歸 Windows Claude。

**Mac 已驗**：在 `b299a534` 重跑 `:talkcore:jvmTest` 162 項、`:app:testDebugUnitTest` 166 項全過；聚餐、回診的固定樣本已不在 `talkcore/commonMain`。（模擬流程與截圖未在 Mac 跑。）

**Windows Claude 依序做**

| 順序 | 工作 | 備註 |
|---|---|---|
| 1 | **W6** 家庭平安邀請與同意規則（第 2e 節 W6、架構文件第 4c 節） | talkcore，可在沒有模擬器時先做 |
| 2 | **第 2e 節第 4 步**：`FamilyPage` 加 `group`，邀請、同意、分享設定畫面，只顯示對方同意的項目 | 呼叫處在 `ActivityScreens.groupPages["safety"]` |
| 3 | **第 2e 節第 5 步**：`V2GroupHome.kt` 第 173 行改 `safetyRoute(自己的群組 ID)` | 一行 |
| 4 | **補驗證（一次跑完，不分批重跑）**：模擬流程整套（含 T1b 未驗的 `todayShowsFamilySafetyCard`、`V2DeepSimulationTest` 改點「自訂活動」、Codex 第 1–3 步的聚餐回診流程、第 2 步新流程）＋視覺比對 18 頁與 C1 頁面 | 已驗的截圖只比對不重拍 |


**W7（Windows Claude，2026-12-13 新增，排在第 2f 節 4 步之後）爬梯子・骰子擴大到所有能用的地方**（`V2_LADDER_DICE.md` 第 2、2b 節）：
1. `V2Templates.kt` 登山、回診兩個樣本的模組清單**最後**加「爬梯子・骰子」，預設不開；`V2ActivityScreensTest`／登記檢查更新。
2. 群組頁抽籤：`draw` 也登記成群組常駐功能（`ActivityModules.groupFeatures`、`ActivityScreens.groupPages`，路由 `groups/<ID>/draw`），群組任何成員可發起，存 `groupModules["draw"]`，揭曉寫群組佈告；群組頁加入口。規則直接重用 `Draw.kt`，不複製一份。
3. 測試：登山、回診可發起；群組成員可發起、非成員打不開；舊活動與舊草稿的模組勾選不錯位（V2Migration 往返）。視覺：只有發起頁登山、回診兩張與群組頁會變，其他頁只比對。
4. 聊天室版本**不做**（暫緩，見規格第 2b 節）。

**W8（Windows Claude，2026-12-13 新增，排在 W7 之後）角色權限第 1 版**：照 `V2_ROLES.md` 第 6 節改 talkcore（`V2Group.admins`、`adminsInvite`，邀請、移除、取消活動、抽籤發起的檢查，新增轉移群主、轉移主辦、指派／撤銷管理者、佈告置頂與刪文、群主退出時自動轉移），每個表格格子至少一條允許或拒絕的測試；群組設定頁加「管理者」與「只有管理者能邀請」。新欄位都有預設值，舊存檔照讀，不升 schema。訪客不做。

**模擬器**：用自己的 `emulator-5554`（關了就重開）；**不要用 Codex 的 5582**，那是 Codex 隔離環境，Codex 回來還要用。開不起來就照第 2b 節寫「未驗」，不可標完成。

**Codex 回來時**：先讀本節與狀態表，不重做 Windows Claude 已接手的步驟；改做檢查（對照原稿看第 15–17 頁與家庭平安新畫面），發現寫進第 5 節。

## 3. 工作項目與順序

| 代號 | 負責 | 內容 | 前置 |
|---|---|---|---|
| W1 | Windows Claude | 爬梯子・骰子規則：`Draw.kt`（種子推導橫槓與點數、一對一、同點加擲、比大／比小、揭曉鎖定、重抽留紀錄、逾時代擲／排除、受邀範圍檢查）＋`DrawTest.kt` | 無，**立即開始** |
| C1 | Codex | 照原進度做第 15–17 頁（家庭平安、聚餐、回診）；新頁的資料與規則放各自新檔，不再往 `V2Detail` 加欄位 | 無，繼續進行 |
| C2 | Codex | 爬梯子・骰子 Android 畫面；`V2Templates.kt` 各樣本模組清單**最後**加「爬梯子・骰子」；把 `DrawDetail` 存進活動；模擬流程與截圖 | W1 |
| W2 | Windows Claude | 模組契約與登記表：`ActivityModule.kt`、`ActivityModules.kt`（代號、資料版本、能力宣告、人數上限、卡片／記錄摘要）＋登記一致性測試；把 W1 的抽籤登記為第一個共用模組 | W1 |
| C3 | Codex | `V2Shell`／`V2Today` 改由登記表找模組，行為不變，既有截圖與流程全過 | W2 |
| W4 | Windows Claude | **（2026-12-13 新增，由 C4 拆出規則端）** 高爾夫 → 羽球 → 登山 → 騎乘逐一在 `talkcore` 新增模組檔（例 `GolfModule.kt`）：各自的資料類別（從 `V2Detail` 拆出對應欄位）、`encode/decode`、`apply` 動作（行為照 `V2Workspace`／`V2Detail` 現有規則，不改玩法）、`cards`／`summary`＋測試；在 `ActivityModules.activities` 換掉對應那一行。**不改** `V2Workspace.kt`、`V2Detail.kt`、`app/`。 | W2，**立即開始** |
| W5 | Windows Claude | **（2026-12-13 新增）** 第 16 頁聚餐、第 17 頁回診的規則端：`dinner`、`care` 模組（聚餐：訂位、點餐投票、忌口彙整、分帳、美食打卡；回診：陪診分工、候診進度、用藥清單、醫囑整理且需陪診者確認才同步）＋測試，先於 Codex 畫面完成，介面寫在第 4 節 | W2，W4 之後 |
| C4 | Codex | 畫面端：高爾夫、羽球、登山、騎乘頁改讀寫 W4 的模組（經 `ActionContext.of` → `apply`），行為不變；第 15–17 頁改接 `safety`、W5 模組；既有截圖與流程全過 | W4（各活動完成一個接一個）、C3 |
| W3 | Windows Claude | 存檔 schema 1 → 2：`V2Migration.kt`（`V2Detail` 依活動拆開、`FAMILY → custom`、`V2LaunchDraft.sample`／`modules` 索引改存代號）＋往返與回復測試 | W4 |
| C5 | Codex | 接上 W3，清掉 `V2Kind` 字串分支與舊路徑 | W3 |
| R | Windows Claude | 每次 Codex 推送 V2 相關提交後，對照規格檢查並把發現寫進本文件第 5 節（不直接改 Codex 檔案） | 持續 |

## 4. 狀態

| 代號 | 狀態 | 更新 |
|---|---|---|
| W1 | **完成**（Windows Claude）：`Draw.kt`＋`DrawTest.kt`，talkcore 115 項通過；介面見下方「W1 介面」，C2 可以開始 | 2026-12-13 |
| C1 | **已整合，標準為新頁面有原稿**。原副本接續 10 項通過。合併後 talkcore 165、Android 單元 160、獨立模擬器 5582 整合 28 全過。沿用 27 張逐頁並排圖，另拍今天 3、佈告 5、家庭 4，12 張與既有並排 PNG 完全相同。T1 檢查未見新增偏移，原稿與 Compose 仍有字形、漸層、陰影差異。交還 V2Today.kt、V2Shell.kt、ActivityModule*.kt、strings.json 給 Windows Claude，請接續 T1 的 safety 卡片與對應文案翻譯。 | 2026-12-13 |
| W2 | **完成**（Windows Claude）：`ActivityModule.kt`＋`ActivityModules.kt`＋`ActivityModulesTest.kt`，talkcore 122 項通過；介面見下方「W2 介面」，C3 可以開始 | 2026-12-13 |
| W2b | **完成**（Windows Claude）：第 6 張改 `custom`；新增 `GroupModule` 契約、`GroupContext.of` 閘門、`ActivityModules.groupFeatures` 與 `SafetyModule`（`safety`）；talkcore 123 項通過。介面見下方「W2b 介面」，C1 第 15 頁可接 `safety` | 2026-12-13 |
| W4 | **完成**（Windows Claude）：`GolfModule`、`BadmintonModule`、`TrackModule`（`HikeModule`、`RideModule`）已換進登記表；talkcore 131 項通過。介面見下方「W4 介面」，**C4 可以一個一個接** | 2026-12-13 |
| W5 | **完成**（Windows Claude）：`DinnerModule`、`CareModule`、`CustomModule`；七種活動全部是模組，`LegacyActivity` 已移除；登記表記下發起頁各勾選項代號（`parts`）。介面見下方「W5 介面」 | 2026-12-13 |
| W3 | **完成**（Windows Claude）：`V2Migration.kt` 存檔 schema 1 → 2 與回復，v1→v2→v1 完全還原；talkcore 142 項通過。格式見下方「W3 存檔格式」，**C5 可以開始** | 2026-12-13 |
| C2 | **完成（模擬）**（Windows Claude）：活動頁抽籤卡＋`draw` 頁、`V2Templates` 五個樣本最後加「爬梯子・骰子」（羽球預設開）、`V2Event.features["draw"]` 存抽籤、揭曉寫佈告；talkcore 145、Android 單元、模擬流程 4＋既有 18 通過；截圖在 `交接/V2視覺驗收/C2/`。未做見下方「C2 交付」 | 2026-12-13 |
| C3 | **完成**（Windows Claude）：新增 Android 畫面登記表 `ActivityScreens`；`V2Shell`、`V2Today`、活動預覽深度連結不再比對活動字串；視覺對照 10 頁 100 張與改版前逐位元相同（ballgroup 僅 HTML 原稿那半邊 4 像素雜訊）、模擬流程 22、Android 單元全過。見下方「C3 交付」 | 2026-12-13 |
| C4 | **現有畫面完成**（Windows Claude）：七種活動深度頁的讀寫全部經模組（`V2Workspace.act`／`data`），畫面不再自己改 `V2Detail`；新舊寫法逐動作比對相同（`V2ActTest`）；視覺對照 18 頁全跑、與改版前相同（發起頁 4 張是 C2 刻意加的「爬梯子・骰子」）；模擬流程 23、Android 單元、talkcore 153 全過。第 15–17 頁接 `safety`／W5 模組等 C1 畫面。見下方「C4 交付」 | 2026-12-13 |
| C5 | **完成**（Windows Claude）：存檔一律 schema 2（讀舊檔自動升級）、活動與個人資料存 `StoredModule`、草稿存代號；`report`／`menu`／`updateDetail`／`detail` 已移除；活動頁改依模組分支。模擬器上 288 份 C5 前真存檔（229 場、七種活動、含 20 場抽籤）升級→存→降級逐份還原；talkcore 154、Android 單元、模擬流程 23、視覺 18 頁全過。見下方「C5 交付」 | 2026-12-13 |
| T1 | **完成**（Windows Claude，標準：重構；設計稿樣本畫面不變，有真活動才顯示卡片）。已提交 `codex/v2-development`。已跑：talkcore 160、Android 單元、模擬流程 24（含新增今天頁卡片與通知流程）、視覺 17 頁與改版前相同（只有原稿半邊 WebView 雜訊 4 點）；佈告頁（bulletin）截圖步驟在模擬器上一直逾時、這輪沒拍成，佈告頁程式沒動。**交還** `V2Today.kt`、`V2Shell.kt`、`ActivityModule*.kt`、`strings.json` 給 Codex。未做：`safety` 卡片（C1 合併後接回時做）、建議／佈告頁吃模組卡、手錶 | 2026-12-13 |
| T1b＋A1＋A2 外殼 | **程式完成，模擬器流程與截圖未驗**（Windows Claude，標準：重構）。**T1b**：talkcore `todayCards` 加群組常駐模組卡（依 `ActivityModules.groupFeatures`，只列自己所在且有資料的真群組，排在活動之後，`event` 為 null）；`CardText` 加 `safety.card.self／report／missing`（英韓已補）；平安卡不是急件不發通知；今天頁不再對示範家庭寫特例。**A1**：`ActivityInfo.label` 為活動名稱唯一來源（第 6 張「自訂活動」），`ActivityScreens.label` 改讀它（`V2ActivityScreensTest.labelsComeFromRegistry`）。**A2 外殼**：`familyRoute` 拿掉；群組常駐頁路由 `groups/<群組 ID>/<代號>`：`ActivityScreens.groupPages`（代號 → 畫面）、`groupRoute`、**`safetyRoute(groupId)`（第 2e 節第 5 步用）**、`parseGroupRoute`、`canOpenGroup`（真群組要是成員；示範家庭只能開自己的）、`defaultGroup`（沒帶 ID 時：目前群組 → 第一個所在群組 → 示範家庭）；`V2Shell`、`V2Today` 只依登記表解析，沒有 safety 特例。`FamilyPage` 現在從 `ActivityScreens.groupPages["safety"]` 呼叫（不在 `V2Today`），第 2e 節第 4 步加 `group` 參數時改那一行。`V2GroupHome.kt` 第 173 行為了編譯改一行：「平安回報」開 `groups/:id/safety`，外殼補成目前群組；第 5 步改成 `safetyRoute(自己的 ID)`。已跑：talkcore 166、Android 單元 162 全過。**未驗**：模擬流程（`todayShowsFamilySafetyCard` 改成真群組、`V2DeepSimulationTest` 改點「自訂活動」）與截圖——Windows Claude 用的 emulator-5554 已關閉，沒有自行重開、也沒用 Codex 的 5582。**交還** `V2Today.kt`、`V2Shell.kt`、`V2ActivityScreens.kt`、`V2GroupHome.kt`、`ActivityModule*.kt`、`V2Cards.kt`、`strings.json` 給 Codex | 2026-12-13 |
| W6＋第 2e 節第 4、5 步＋補驗證 | **完成**（Windows Claude，第 2f 節第 1–4 步）。①W6 talkcore `SafetyDetail` v2（邀請、逐項同意、撤回、退群失效、v1 升級）＋`SafetyConsentTest` 7 項。②`FamilyPage(group)` 真群組走 `FamilyGroupBody`，示範家庭維持設計稿。③真群組頁「🏠 家庭平安頁」開 `safetyRoute(群組 ID)`。④emulator-5554（f35515d）整套模擬流程 54 項 52 過，2 項整批時序失敗、單獨重跑通過並已加等待；視覺 25 頁 126 張逐像素比對與已驗收圖相同（只有縮圖雜訊），未重拍。talkcore 169、Android 單元 166 全過 | 2026-12-13 |
| W7 | **完成**（Windows Claude，第 2f 節第 5 步）：登山、回診加爬梯子・骰子（清單最後、預設不開）；`GroupDrawModule` 群組頁抽籤，任何成員可發起，存 `groupModules["draw"]`，揭曉貼群組佈告（`groupPosts`）；路由 `groups/<ID>/draw`。聊天室不做。talkcore 196、Android 單元 167 全過；emulator-5554：`groupPageLadderByMemberPostsGroupBoard`、`hikeAndCareOfferDraw`、`onlyHostOrAdminStartsAndHikeHasDraw` 通過；整套 57 項 56 過（唯一失敗是舊測試預期登山沒抽籤，已改並單跑通過）；視覺 initiate、grouphome 逐像素與已驗收圖相同 | 2026-12-13 |
| W8 | **完成**（Windows Claude，第 2f 節第 6 步）：`V2Group.admins`、`adminsInvite`；轉移群主、設／撤管理者、移除、退出、解散、改名、群組設定；轉移主辦、群主與管理者可取消活動；佈告欄發文、置頂、刪文。舊存檔照讀、不升 schema；訪客不做；`GroupPermissions.kt` 沒動。`V2RolesTest` 26 項（表上每格至少一條）；emulator-5554：`rolesManagePage`、`groupBoardPostPinDelete` 通過 | 2026-12-13 |
| A1–A5 | Windows Claude 負責 A1、A2 外殼。Codex 第 2e 節已至步驟 3。活動詳情沿用聚餐、回診元件，群組與個人分開存檔。V2ActTest 8 項全過，聚餐、回診從 V2EventPage 進入及既有深度流程共 3 項通過。既有驗收圖未改，未重拍整批 18 頁。接下來家庭群組，等 W6 才接分享動作。 正式環境、實機、發包、iOS、本人聲線暫停。 | 2026-12-13 |

狀態改變時更新本表，並在 `NOW.md` 加一行。

### W1 介面（給 C2，Codex 接）

檔案 `talkcore/.../Draw.kt`。資料類別照規格第 4 節：`DrawType`、`DrawRound`、`DrawDetail`（都可序列化，`DrawDetail()` 為空）。全部是不可變的值，每個動作回傳新的 `DrawDetail`；不合規則丟 `IllegalArgumentException`（同 `V2Workspace`）。

| 呼叫 | 用途 |
|---|---|
| `Draw.canStart(actor, host, owner, anyoneHosts, going)` | 誰能發起（主辦、群組管理者；群組「任何人都能發起」時已出席成員也可） |
| `d.ladder(actor, people, outcomes, scope, now, seed, minutes=10)` | 開始爬梯子（2–12 人，結果數＝人數，空字串＝空白／沒事） |
| `d.dice(actor, people, dice, high, scope, now, seed, minutes=10)` | 開始骰子（2–50 人、1–3 顆、high＝比大） |
| `d.pick(actor, lane, scope)` | 自己選起點（不能改、不能重複） |
| `d.reveal(actor, scope, now)` | 爬梯子揭曉：都選好後參加者可按；期限到發起人可按，沒選的依序代選（`proxy`＝true） |
| `d.roll(actor, scope)` | 骰子擲；點數由種子決定；只有 `waitingFor()` 裡的人能擲；順序完整時自動揭曉 |
| `d.settle(actor, person, proxy, now)` | 期限到，發起人替沒擲的人代擲（true）或排除（false） |
| `d.current` | 進行中那一筆（null＝沒有，可再抽；上一筆未揭曉不能開新的） |
| `r.waitingFor()`、`r.standing()` | 還沒選／該擲的人；骰子即時排行（一層多人＝同點待加擲或還沒擲） |
| `r.outcomeOf(person)` | 爬梯子分到的結果；揭曉前回 null |
| `r.result`、`r.no`、`r.verified()` | 鎖定結果；第幾次；依種子重算驗證 |
| `Draw.ladder(seed, n)`、`Draw.walk(rungs, lane)` | 畫梯子與走線動畫用 |
| `d.visibleTo(viewer, scope)` | 看不看得到 |

- `scope`＝活動受邀範圍裡、仍在群組內的人（例如 `event.audience ∩ group.members`）；被移出的人不在 scope，就不能擲也看不到。預設參加者帶 `event.going`。
- `seed`：Android 用 `java.security.SecureRandom().nextLong()` 產生後傳入，**不可用時間**。
- `minutes` 1–60，預設 10。揭曉後寫活動佈告、通知等屬於畫面串接（C2）。
- 尚未接：`DrawDetail` 存進活動（C2 決定放哪；W3 存檔升級時再歸到模組資料）。模組登記已在 W2 完成（代號 `draw`）。

### W2 介面（給 C2、C3、C4，Codex 接）

檔案 `talkcore/.../ActivityModule.kt`（契約）、`ActivityModules.kt`（登記表、抽籤模組）。

| 名稱 | 用途 |
|---|---|
| `ActivityModule<D>` | 契約：`id`、`detailVersion`、`needs: Set<Capability>`、`maxParticipants`、`empty/encode/decode(raw, version)`、`apply(d, action, ctx)`、`cards(e, d, viewer)`、`summary(e, d)` |
| `ActivityModules.activities` | 七種活動，**順序＝發起頁樣本順序**（跟 `V2LaunchDraft.kind()` 一致，有測試鎖住）；代號 `dinner`、`hike`、`ride`、`badminton`、`golf`、`custom`、`care`（W2b 起第 6 張為 `custom`）。每種附 `features`（可掛的服務卡與是否預設勾選） |
| `ActivityModules.features` | 共用服務卡，目前只有 `DrawModule`（代號 `draw`） |
| `ActivityModules.byId(id)`、`activity(id)`、`activity(kind)`、`forSample(i)`、`sampleOf(id)` | C3 外殼用這些找模組，取代 `"golf"`、`"golfgroup"` 等字串比對 |
| `ActivityModules.missingScreens(screens)` | Android 畫面登記表（`id → ActivityScreens`）做好後，在 Android 單元測試呼叫，回傳空才算齊 |
| `ActivityModules.problems()` | 登記一致性（代號唯一、格式、版本、存檔往返、拒絕未來版本、七種活動一對一、服務卡存在） |
| `ActionContext.of(ws, eventId, actor, now)` | 權限閘門：群組成員、在受邀範圍、活動未取消；`scope`＝受邀 ∩ 目前成員。**呼叫模組 `apply` 前一定先過這裡** |
| `DrawAction.Ladder/Dice/Pick/Reveal/Roll/Settle` | 抽籤動作，給 `DrawModule.apply`；發起資格由模組用 `Draw.canStart` 檢查 |
| `ModuleCard(module, key, args, people, urgent)`、`RecordSummary` | 卡片與記錄回傳 strings.json 的鍵＋參數，文字由畫面組 |
| `StoredModule(module, version, detail)` | 存檔裡的一份模組資料（W3 會用） |
| `Capability` | `LOCATION`、`BLE_SENSOR`、`HEALTH`、`CAMERA`；外殼依 `needs` 統一要權限 |

- 抽籤卡片的鍵（C2 要補進 `strings.json`，含 en、ko）：`draw.card.idle`、`draw.card.waiting`（類型、已完成、總數、期限）、`draw.card.your_turn`（類型）、`draw.card.result`（類型、第幾次、結果）、`draw.record`（次數）；類型參數為 `ladder`／`dice`。另 `v2.record.activity`（標題、地點）給尚未搬家的活動。
- 七種活動目前是 `LegacyActivity`：資料仍是 `V2Detail`，`apply` 一律拒絕（動作照舊走 `V2Workspace`），`cards` 空。**C4 搬家時**：在 `talkcore` 新增該活動的模組檔（例 `GolfModule.kt`），把 `ActivityModules.activities` 裡對應那一行換成新模組（**只改那一行，Codex 可直接改**），順序不可動；`problems()` 與 `ActivityModulesTest` 要保持通過（Legacy 的 `kind` 檢查屆時改由 W3 的對照表負責，我會配合調整測試）。
- 能力宣告是依現有功能先填的保守值：騎乘 `LOCATION`＋`BLE_SENSOR`＋`HEALTH`；登山、聚餐、`custom` 為 `LOCATION`；其他空。健康資料同意範圍仍待產品負責人決定。

### W5 介面（給 C4 第 16、17 頁與自訂活動，Codex 接）

| 代號 | 物件 | 資料 | 動作（誰能做） |
|---|---|---|---|
| `dinner` | `DinnerModule` | `DinnerDetail(booking, dishes, picks, voteUntil, votes, diet, expense, paid, photos, notes)`；`tally()`、`voteOpen(now)`、`split(n)` | 主辦：`Book`、`Unbook`、`Menu(dishes, picks=3, until)`（會清舊票）、`Expense`、`Paid(person, paid)`、`Note`；受邀者：`Vote(dishes)`（最多 picks 道、截止前；空＝收回）、`Diet(text)`（空＝刪）、`Photo(caption)` |
| `care` | `CareModule` | `CareDetail(companions, duties, queue, meds, orders, notes)`；`ordersFor(viewer, host)`、`ahead` | 主辦：`Escort(person, on)`、`Duty(person, task)`、`Note`；主辦或陪診者：`Queue(number, current)`、`AddMed`、`RemoveMed`、`AddOrder(text, source)`；**陪診者**：`ConfirmOrder(index)` |
| `custom` | `CustomModule` | `CustomDetail(reports)`；`fresh(person, now)` | 受邀者：`Report`（照 `V2Workspace.report`） |

- 醫囑：陪診者手寫的直接算確認；主辦手寫或 AI 整理（`OrderSource.AI`）都要陪診者 `ConfirmOrder` 後，其他家人才看得到（`ordersFor`）。
- 活動結束後全部不能改；個人資料（`solo`）自己改，回診個人資料的陪診只能勾自己（照舊畫面）。
- 新欄位（訂位、投票、照片、繳費、分工、候診、用藥、醫囑）**舊格式存不下**，`toLegacy` 只帶回舊有欄位；要用這些新功能須等 C5 改成 schema 2 存檔。
- 卡片鍵（補 strings.json，含 en、ko）：`dinner.card.vote_me`、`dinner.card.vote`、`dinner.card.booking`、`dinner.card.unpaid`、`dinner.card.split`、`dinner.record`；`care.card.confirm`、`care.card.duty`、`care.card.queue`、`care.card.orders`、`care.record`；`custom.card.report_me`、`custom.card.reported`、`custom.record`（參數見各模組檔頭註解）。
- `ActivityInfo.parts`：各樣本勾選項代號，順序與 `app/.../V2Templates.kt` 的 `modules` 清單一一對應（**改那邊的清單要同步改這裡**）；`options`＝`parts`＋服務卡（`draw`）。C2 在模組清單最後加「爬梯子・骰子」正好對到 `options` 最後一個。

### W3 存檔格式（給 C5，Codex 接）

`V2Migration.upgrade(raw)`／`downgrade(raw)`／`schema(raw)`／`read(module, stored)`。schema 2 跟 1 的差別（其他欄位不變）：

- `events[]`：沒有 `kind`、`detail`；有 `module`（代號）與 `data`（`StoredModule`）；少數有 `legacyDetail`（舊 detail 混到別的活動欄位時原樣保留，降級還原）。`FAMILY` → `custom`。
- `personal`：`"人:活動"` → `StoredModule`；找不到活動的放 `personalLegacy`。
- `launchDrafts`：`{module, parts, time, scope}`（取代 `sample`、`modules` 索引）；索引超出範圍時多一個 `legacyModules`。
- 預留：`events[].features`（服務卡資料，代號 → `StoredModule`，例如 `draw`）、根層 `groupModules`（群組 ID → 代號 → `StoredModule`，例如 `safety`）。
- C5 做法建議：`V2Workspace.decode` 先 `V2Migration.upgrade`，再用 schema 2 的類別讀；寫入一律 schema 2。降級只在需要回到舊版時用，schema 2 才有的資料會丟掉。

### W4 介面（給 C4，Codex 接）

四種活動已是正式模組（`ActivityModules.activities` 裡已換好，不用再改那幾行）。玩法完全照舊：測試逐一比對 `V2Detail.stroke`／`point`／`reading`／`arrived`／`ascent` 結果相同。

| 代號 | 物件 | 資料 | 動作 |
|---|---|---|---|
| `golf` | `GolfModule` | `GolfDetail(holes)`；`total(p)`、`played(p)`、`leaders()` | `GolfAction.Stroke(player 0–15, hole 0–17, strokes 1–99)` |
| `badminton` | `BadmintonModule` | `BadmintonDetail(left,right,games,leftWins,rightWins,serveLeft,doubles)`；`over`、`fresh` | `BadmintonAction.Point(a)`、`BadmintonAction.Doubles(on)`（只在開打前） |
| `hike`／`ride` | `HikeModule`／`RideModule`（同一個 `TrackModule` 類別） | `TrackDetail(track)`；`reading(now)`、`arrived(radius, now)`、`ascent` | `TrackAction.Add(sample)` |

- **編輯權限**（照 `V2Workspace.updateDetail`）：群組資料只有主辦能改；個人資料用 `ActionContext.of(ws, eventId, actor, now, solo = true)`，自己改；活動 `DONE` 或取消後都不能改。
- **W3 之前怎麼存**：資料還在 `V2Event.detail`／`personal`（`V2Detail`）。每個模組都有 `fromLegacy(v2Detail)` 與 `toLegacy(d, base)`，畫面可以：`val d = GolfModule.fromLegacy(state.detail(actor,id,solo))` → `GolfModule.apply(d, action, ActionContext.of(...))` → `updateDetail(actor,id,solo, GolfModule.toLegacy(next, 原本的 V2Detail))`。`toLegacy` 不會動到別的活動欄位。W3 升級存檔後改存 `StoredModule`，介面會再寫在這裡。
- 卡片鍵（C4 補 strings.json，含 en、ko）：`golf.card.leader`（位置 0–15、總桿、洞數）、`golf.record`（球員數、領先位置、總桿）；`badminton.card.score`（A 分、B 分、A 局、B 局、發球方）、`badminton.card.final`（A 局、B 局）、`badminton.record`（各局比分）；`track.card.arrived`（hike／ride）、`track.card.reading`（類型、公尺、時速、剩餘公尺）、`track.record`（類型、爬升、筆數）。登山、騎乘的卡片要現在時間判斷一分鐘內讀數，用 `TrackModule.cards(e, d, viewer, now)`。
- 畫面上的月例賽、雙打、登山、騎乘儀表樣本（`GolfSimulation`、`BallSimulation`、`HikeSimulation`、`RideSimulation`）是展示用固定資料，不在模組裡，維持原樣。
- 契約小改（向下相容）：`EventView` 多了 `limit`、`radius`；`ActionContext` 多了 `solo` 與 `requireEditor()`；`ActivityInfo` 第一個參數改為舊種類 `kind`（`ActivityInfo(kind, module, features)`）；`LegacyActivity` 不再帶 `kind`。

### W2b 介面（給 C1 第 15 頁家庭平安，Codex 接）

依 `V2_MODULE_ARCHITECTURE.md` 第 4b 節。檔案同上兩支。

| 名稱 | 用途 |
|---|---|
| `GroupModule<D>` | 群組常駐模組契約：`id`、`detailVersion`、`needs`、`empty/encode/decode`、`apply(d, action, ctx: GroupContext)`、`cards(g: GroupView, d, viewer)` |
| `GroupContext.of(ws, groupId, actor, now)` | 權限閘門：必須是群組目前成員；`scope`＝群組目前成員 |
| `ActivityModules.groupFeatures`、`groupById(id)`、`ids` | 群組常駐模組清單；`ids` 是三類模組全部代號（`missingScreens` 用它，所以 Android 畫面登記表也要有 `draw`、`safety`） |
| `SafetyModule`（`safety`，`needs`＝`LOCATION`） | 資料 `SafetyDetail(family: 回報者→家人, reports: 回報者→最後回報時間)`；動作 `SafetyAction.Choose(family)`（群組成員、不含自己；空集合＝不分享）、`SafetyAction.Report`（記現在時間）；`watching(g, d, viewer)`＝選了 viewer 且仍在群組的人 |
| 卡片鍵（C1 補 strings.json，含 en、ko） | `safety.card.self`（最後回報時間，沒報過為空字串）、`safety.card.report`（回報者、時間）、`safety.card.missing`（回報者）＝選了你但還沒報過 |

- 存法：`StoredModule.of(SafetyModule, d)`，以群組 ID 為鍵存在群組上（存在 `V2Workspace` 哪個欄位由 Codex 決定；W3 會納入 schema 2）。開關由群組設定。
- 被移出群組的人：他的回報不再顯示、他也看不到別人的回報（`cards`／`watching` 依 `GroupView.members` 過濾）。
- 目前是空殼規則：還沒有位置、抵達判斷、提醒；「家人」由誰選、對方要不要同意仍待產品負責人決定（架構文件第 9 節）。

### C2 交付（給 C3、C4、C5 與 Codex 檢查）

- 存檔：`V2Event.features: Map<String,StoredModule>`（預設空、不寫進 JSON，舊檔照讀）；`event.draw` 讀出 `DrawDetail`，`event.drawEnabled` 依登記表 `ActivityInfo.features`（聚餐、騎乘、羽球、高爾夫、自訂活動有；登山、回診沒有）。schema 1 起就有，`V2Migration` 升降級都原樣保留（原先預留在 schema 2 的 `events[].features` 改為 schema 1 起就有）。
- 動作：`V2Workspace.draw(actor,id,DrawAction,now,describe)`——經 `ActionContext.of` 閘門與 `DrawModule.apply`；某一筆揭曉時用 `describe` 產生的文字**同一次存檔**加一則活動佈告（任何參加者揭曉都寫，不限主辦；佈告原本的 `add` 只給主辦）。種子用 `SecureRandom`。
- `Draw.path(rungs,lane)`：每列走完所在的線，畫走線用，最後一個等於 `walk`（iOS 也用這個畫，不要自己再寫一份）。
- 畫面（`app/.../ui/V2Draw.kt`）：活動頁佈告上方「爬梯子・骰子」卡（無進行中→說明；進行中→已選／已擲 x／y 人＋期限、輪到你了；揭曉後→最新結果）→「打開爬梯子・骰子」到 `draw` 頁：發起（主辦或群組管理者；可勾參加的人、爬梯子填結果、骰子 1–3 顆、比大／比小、期限 5／10／30 分）、爬梯子選線（揭曉前不畫橫槓、上下都遮住）、揭曉（名單都選完任何參加者可按；期限到發起人可按，由大D 代選）、走線動畫可略過、骰子大顆＋排行（同點只列同點的人並給「同點加擲」）、期限到發起人可逐人代擲或排除、所有揭曉紀錄由新到舊。
- 模擬流程 `V2DrawSimulationTest`：聚餐爬梯子 4 人選線→揭曉→佈告；羽球骰子 4 人同點加擲→結果→再抽顯示「第 2 次」；高爾夫同分決勝只勾 2 人；一般成員不能發起、登山沒有抽籤卡。
- **未做／未驗**：模擬身分只有 4 人，「羽球 6 人」只在 talkcore 測（`DrawTest`）；手錶「輪到你擲」未做；輪到你、揭曉的通知未做（今天頁與通知改由模組卡顯示是 C3 的事，`draw.card.*` 鍵到時補）；期限到不會自動代選，要發起人按；英、韓文字串已補但未截圖；其他尺寸、深色、大字未驗；抽籤卡用活動頁現有元件（`Panel`／`Act`），非 `V2Paper` 原稿樣式（V2_LADDER_DICE 沒有原稿圖）。

### C3 交付（給 C4 與 Codex）

- `app/.../ui/V2ActivityScreens.kt`：`ActivityScreens.byModule`（模組代號 → `ActivityScreen(route, teamRoute, dashboard)`）；聚餐、自訂活動、回診目前沒有儀表頁（`route=null`，活動預覽連到「全部」）。`features`：服務卡／群組常駐模組的路由（目前 `draw`）。`routes`、`forRoute(page)`、`deepLink(sample)`。
- 外殼 `V2Shell` 用 `ActivityScreens.routes`，今天頁 `V2Today` 用 `forRoute` 取儀表與單人／群組，活動預覽深度連結用 `deepLink`（依登記表的樣本順序）。
- `V2ActivityScreensTest`：每個模組都有畫面（`ActivityModules.missingScreens`）、路由與改版前相同、預覽連結相同。**`safety` 目前被列為缺畫面**（Codex 的 C1 第 15 頁）：做好後在 `ActivityScreens.features` 加 `"safety" to "<路由>"`，並把測試的預期改成空清單。
- 還沒動（屬 C4）：活動頁 `V2EventPage`／`V2Deep` 依 `V2Kind` 分支、`kinds` 名稱表；今天頁與通知改用模組卡片（`cards`，含 `draw.card.*` 等鍵）也在 C4 各活動接模組時一起做。

### C4 交付（給 C5、C1 與 Codex）

- talkcore `V2Workspace.act(actor, id, solo, action, now)`：閘門 `ActionContext.of` → 該活動模組 `apply` → 寫回（目前經 `LegacyBridge` 存回 `V2Detail`；沒變就不升版本）。誰能做由模組判斷：主辦改群組資料、本人改個人資料、受邀者回報平安（`CustomAction.Report`）與分享忌口偏好（`DinnerAction.Diet`）。
- talkcore `V2Workspace.data(actor, id, solo, module)`：畫面讀模組資料型別（`GolfDetail`、`TrackDetail`…）。**C5 只要改這兩個方法的存取（改存 `StoredModule`），畫面不用動。**
- Android `V2Deep`（`V2Activities.kt`）：七種活動的按鈕全改成模組動作（`GolfAction.Stroke`、`BadmintonAction.Point/Doubles`、`TrackAction.Add`、`CustomAction.Report`、`DinnerAction.Diet/Expense/Note`、`CareAction.Escort/Note`），讀取全改 `state.data(...)`；`updateDetail`、`report`、`menu` 畫面已不用（talkcore 仍保留給舊測試，C5 一併移除）。
- 與舊版的細微差異（照模組規則）：聚餐偏好與備註會去掉前後空白；聚餐、回診備註最多 50 則；個人資料也要在受邀範圍內（畫面本來只給受邀者看）。
- 測試：`V2ActTest`（每個畫面動作新舊寫法存檔結果逐字相同、該擋的照擋）、`V2DeepSimulationTest`（一般受邀者回報平安、分享偏好、不能改高爾夫群組記分但能記個人分）。
- **未做**：第 15–17 頁（家庭平安 `safety`、聚餐 W5 新功能如訂位與點餐投票、回診醫囑確認）要等 C1 的畫面；今天頁與通知改用模組卡片（`cards`、各模組的 `*.card.*` 鍵）未做，因為會改變現有畫面，建議等 C1 一起排。

### C5 交付（存檔 schema 2）

- `V2Workspace`：`schema` 預設 2 且一律寫出（schema 1 的檔沒有這個欄位）；`decode` 先 `V2Migration.upgrade`，舊檔自動升級，壞檔丟 `IllegalArgumentException`（`V2Store` 照舊保留原檔）。
- `V2Event`：`kind`、`detail` 換成 `module`（代號）、`data: StoredModule?`（null＝還沒資料；空資料一律省略，只有一種寫法）、`legacyDetail`（舊檔混到別的活動欄位時保留）；`kind` 仍可讀（由代號推，只給名稱與發起樣本用）。`V2Kind.module` 取代號。
- `personal: Map<String,StoredModule>`、`personalLegacy`（找不到活動的舊個人資料）、`groupModules`（群組常駐模組資料，C1 的 `safety` 存這裡）。
- `V2LaunchDraft(module, parts, time, scope, legacyModules)`：畫面仍以樣本序號與索引操作，用 `V2LaunchDraft.of(...)` 建、`sample`／`modules` 讀。
- 移除：`V2Workspace.report`、`menu`、`updateDetail`、`detail`、`applyLegacy`。活動資料只能經 `act`／`data`。
- `V2Migration.downgrade` 不再寫 `"schema":1`（還原與舊檔逐字相同）、允許沒有 `data` 的活動；`emptyOf(module)` 給「空資料」判斷。
- 畫面：活動頁依模組物件分支（`when(module)`），活動名稱改由 `ActivityScreens.label(代號)`；`V2Shell`、`V2Today` 不含活動代號、路由字串或 `V2Kind`，`V2ActivityScreensTest.shellHasNoActivityStrings` 鎖住。
- 新功能資料（聚餐訂位、點餐投票、照片、繳費、回診分工、候診、用藥、醫囑）現在存得住（`V2ActTest.dinnerNewFeaturesNowSaved`），等 C1 畫面接。
- **後續（同日）已做**：`V2Workspace.launch(actor, group, module: String, …)` 改收活動代號，人數上限取 `module.maxParticipants`（高爾夫 16，其他 100），未知代號丟錯。`V2Kind` 整個移除；舊存檔的種類名稱改由 `ActivityInfo.legacyKind`（"RIDE"…"CARE"）與 `ActivityModules.byLegacyKind` 對照，只給 `V2Migration` 用，登記表檢查七個舊名稱一對一。舊發起表單 `V2Launch` 改用 `ActivityScreens.launchChoices`（順序、預設聚餐與改版前相同），名稱一律 `ActivityScreens.label`；`V2Shell` 的 `kinds` 清單拿掉。`V2LaunchDraft.kind()` 拿掉，用 `draft.module`。
- **今天頁與通知改用模組卡片（同日已做）**：talkcore `V2Cards.kt`——`todayCards(actor, now)` 收集看得到、未結束未取消的活動卡（模組 `cards` 加爬梯子・骰子服務卡，抽籤 idle 不列），急件在前再依日期；`alerts(actor, now, sent)` 回傳要發通知的急件卡與要記下的代號（`活動:模組:鍵`，卡片消失就從記錄拿掉，所以下一輪輪到你、新醫囑會再通知）；`CardText.of` 給每個 `*.card.*` 鍵的繁中樣板與參數（25 句已補 strings.json 含 en、ko）。`ActivityModule.cards(e,d,viewer,now)` 預設呼叫三參數版，聚餐、自訂、軌跡覆寫。畫面：`V2Today` 有卡片時「今日最重要」放第一張急件、「群組找你」磚與清單換成真活動（點了進活動頁），沒有卡片時維持設計稿樣本（視覺驗收不變）；`V2Notify` 用 `alerts` 發系統通知（頻道「活動提醒」，沒權限不記為已發），已通知代號存在同一個 prefs 的 `alerts-<身分>`。
- **未做**：群組常駐模組（`safety`）的卡片還沒接進今天頁（C1 畫面做時一起）；建議頁、佈告頁還沒吃模組卡；手錶。

## 5. 檢查發現（R）

- 2026-12-13 Mac Claude 檢查 46e59b4（W6–W8）：Mac 重跑 `:talkcore:jvmTest` 196、`:app:testDebugUnitTest` 167 全過。規則大致符合第 4c 節與 `V2_ROLES.md`（受邀者逐項同意、只有本人能改分享、退群一起失效、v1 升級；管理者不能移除群主與管理者、群主退出自動轉移、取消活動與抽籤含管理者）。**三點已由 Windows Claude 在 611f267 修好，Mac 核對程式差異並重跑 talkcore 199、Android 單元 167 全過（已結案）。** 原列：（小改，各加一條測試，不必重跑整套視覺）——**2026-12-13 Windows Claude 已修**：①`invite` 不再分享，`accept` 時才加邀請人的 `SAFETY`、`decline` 只撤邀請（`SafetyConsentTest.invitersSafetySharedOnlyAfterAccept`）；②`remove` 改 `drop(g,target,g.owner)`（`V2RolesTest.adminRemovingHostHandsEventsToOwner`）；③`restore` 開放主辦、群主、管理者，24 小時內（`V2RolesTest.restoreByHostOwnerOrAdminWithin24h`），活動頁群主、管理者那區也有「復原活動」。舊預期一併改：`V2CardsTest`、`FamilySimulationTest`、`V2RolesTest.removeMembers`。talkcore 199、Android 單元 167 全過；模擬器整套等主題改完一起重跑：
  1. **邀請時就分享了邀請人的平安**（`SafetyDetail.invite` 第 255 行）：邀請還沒回覆，受邀者已看得到邀請人的平安回報，違反第 4c 節第 1 點「邀請不等於分享」。規格第 3 點已補「在對方接受後」：改成 `accept` 時才加邀請人的 `SAFETY`，`decline` 不需再拿掉。舊存檔若已有這種分享，升級不必處理（只有模擬資料）。
  2. **管理者移除主辦時，活動交給管理者本人**（`remove` 用 `drop(g,target,actor)`）：`V2_ROLES.md` 第 5 節第 5 點是交給**群主**。改成 `drop(g,target,g.owner)`。
  3. **群主、管理者取消的活動無法復原**（`restore` 走 `change(actor,id,true)`，只有主辦）：能取消的人（主辦、群主、管理者）在 24 小時內都能復原。

- Windows Codex 已核對 C2 五張模擬截圖，揭曉前、動畫中、揭曉後與骰子兩狀態均有圖。外框仍是舊版模擬導覽（文字頁籤、右上角模擬帳號），部分英文活動名與繁中混排。交接包 27 頁沒有此子頁的獨立原稿，不能計作原稿驗收完成。

- 2026-12-13 Windows Codex 接續 C1。新增 FamilyPage(state,actor,save,page,open) 及群組層 V2Workspace.safety／updateSafety。Windows Claude 正在改今天頁與通知期間，Codex 不改 V2Today.kt、V2Shell.kt、ActivityModule*.kt、strings.json。請在今天頁完成後交還這幾個檔案給 Codex 串接 C1，避免重複開工。Codex 只用獨立模擬器 emulator-5582，請 Claude 使用原來的模擬器。

- 2026-12-13 Windows Claude（W2 時發現，**待產品負責人或 Codex 定案，W3 前要決定**）：發起頁第 6 張樣本標題是「✏️ 自訂活動」，但 `V2LaunchDraft.kind()` 把它對到 `V2Kind.FAMILY`，而 C1 正在做的第 15 頁是「家庭平安」。登記表暫用代號 `family`（跟舊存檔一致）。代號寫進存檔後永不改名，請在 W3 前確認：第 6 張是「自訂活動」還是「家庭平安」？若兩者都要，需要新增一種活動與代號（例 `custom`），樣本順序也要一起定。

- 2026-12-13 Mac Claude（**已定案**，產品負責人授權 Mac 決定）：第 6 張是「自訂活動」，代號 **`custom`**；家庭平安**不是活動**，改為**群組常駐頁**（代號 **`safety`**，路由 `groups/:id/safety`）。詳細見 `V2_MODULE_ARCHITECTURE.md` 第 4b 節。後續：
  - **W2b（Windows Claude）**：`ActivityModules.activities` 第 6 行改 `LegacyActivity("custom",V2Kind.FAMILY,…)`（`V2Kind` 名稱先不動，W3 再處理）；新增 `GroupModule<D>` 契約、`GroupContext.of(ws, groupId, actor, now)` 權限閘門、`ActivityModules.groupFeatures`（先登記 `safety` 的空殼：`needs`＝`LOCATION`、資料可先只有「選定的家人」與「最後回報時間」），`problems()` 檢查三類代號互不重複；更新測試。
  - **C1（Codex）**：第 15 頁家庭平安照**群組常駐頁**做（頁首選家人、平安回報），不要做成活動樣本或活動詳情；資料先放新檔，等 W2b 後接 `safety` 模組。第 16 聚餐、第 17 回診照原計劃仍是活動深度頁。
  - **W3（Windows Claude）**：存檔升級加 `FAMILY → custom`；`v2_activities.json` 樣本改以 `module` 代號對照（JSON 由 Codex 加欄位）。

## 6. 協作流程

1. 開工前 `git pull --rebase origin codex/v2-development`。
2. 小步提交，只改自己的檔案；推送前跑自己負責範圍的測試（Windows Claude：`./gradlew :talkcore:jvmTest`；Codex：talkcore＋Android 單元＋模擬流程＋截圖）。
3. 推到 `codex/v2-development`；推送被拒就 rebase 後重推，不 force push。
4. 介面改變（新類別、函式簽名）在本文件第 4 節與 `NOW.md` 寫清楚，對方接手前不必猜。
5. 發版、實機、iOS、正式主機都不在此分工內，仍需產品負責人另行同意。
