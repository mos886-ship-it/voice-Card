# V2 分工：Windows Claude × Windows Codex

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

## 3. 工作項目與順序

| 代號 | 負責 | 內容 | 前置 |
|---|---|---|---|
| W1 | Windows Claude | 爬梯子・骰子規則：`Draw.kt`（種子推導橫槓與點數、一對一、同點加擲、比大／比小、揭曉鎖定、重抽留紀錄、逾時代擲／排除、受邀範圍檢查）＋`DrawTest.kt` | 無，**立即開始** |
| C1 | Codex | 照原進度做第 15–17 頁（家庭平安、聚餐、回診）；新頁的資料與規則放各自新檔，不再往 `V2Detail` 加欄位 | 無，繼續進行 |
| C2 | Codex | 爬梯子・骰子 Android 畫面；`V2Templates.kt` 各樣本模組清單**最後**加「爬梯子・骰子」；把 `DrawDetail` 存進活動；模擬流程與截圖 | W1 |
| W2 | Windows Claude | 模組契約與登記表：`ActivityModule.kt`、`ActivityModules.kt`（代號、資料版本、能力宣告、人數上限、卡片／記錄摘要）＋登記一致性測試；把 W1 的抽籤登記為第一個共用模組 | W1 |
| C3 | Codex | `V2Shell`／`V2Today` 改由登記表找模組，行為不變，既有截圖與流程全過 | W2 |
| C4 | Codex | 高爾夫 → 羽球 → 登山 → 騎乘逐一搬成模組；第 15–17 頁改接契約 | W2、C3 |
| W3 | Windows Claude | 存檔 schema 1 → 2：`V2Migration.kt`（`V2Detail` 依活動拆開、`V2LaunchDraft.sample`／`modules` 索引改存代號）＋往返與回復測試 | C4 各活動資料類別定案 |
| C5 | Codex | 接上 W3，清掉 `V2Kind` 字串分支與舊路徑 | W3 |
| R | Windows Claude | 每次 Codex 推送 V2 相關提交後，對照規格檢查並把發現寫進本文件第 5 節（不直接改 Codex 檔案） | 持續 |

## 4. 狀態

| 代號 | 狀態 | 更新 |
|---|---|---|
| W1 | **完成**（Windows Claude）：`Draw.kt`＋`DrawTest.kt`，talkcore 115 項通過；介面見下方「W1 介面」，C2 可以開始 | 2026-12-13 |
| C1 | 進行中（Codex，第 15 頁家庭） | 2026-12-13 |
| C2、W2、C3、C4、W3、C5 | 未開始 | — |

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
- 尚未接：`DrawDetail` 存進活動（C2 決定放哪；W3 存檔升級時再歸到模組資料）、模組登記（W2）。

## 5. 檢查發現（R）

（尚無）

## 6. 協作流程

1. 開工前 `git pull --rebase origin codex/v2-development`。
2. 小步提交，只改自己的檔案；推送前跑自己負責範圍的測試（Windows Claude：`./gradlew :talkcore:jvmTest`；Codex：talkcore＋Android 單元＋模擬流程＋截圖）。
3. 推到 `codex/v2-development`；推送被拒就 rebase 後重推，不 force push。
4. 介面改變（新類別、函式簽名）在本文件第 4 節與 `NOW.md` 寫清楚，對方接手前不必猜。
5. 發版、實機、iOS、正式主機都不在此分工內，仍需產品負責人另行同意。
