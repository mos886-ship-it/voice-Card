# V2 模組化單一程式規則

2026-12-13（台灣），Mac Claude 撰寫。產品負責人在本機對話中比較「拆成小程式」與「整合在單一程式」後，選定**單一程式、內部按模組切開**，並要求寫入 V2 計劃交給 Codex 實作。本文件只定架構規則，不改變 V2 現行界線：僅 Android 與本機模擬；正式服務、iOS、本人聲線、發包及實機仍暫停。

基線：`codex/v2-development` 39fc679b（第 14 頁高爾夫完成，下一頁家庭）。

## 1. 決定

| 項目 | 做法 |
|---|---|
| 大D App | 一個 App、一個帳號、一個外殼。各種活動是 App 內的模組，不做小程式平台、不分開安裝或分開發版。 |
| 主機 | 一個通訊服務，內部分帳號、群組、活動三區，對外一套有版本號的 API。 |
| 刻意獨立的程式（維持現狀） | 主機管理程式（只在 S1 本機開，見 `DYLAN_ACCOUNT_REGISTRATION.md`「主機管理端」）；`voice-engine` 離線語音引擎；手錶 `wear/` 與日後車機各自的殼。這些仍共用 `talkcore` 規則。 |

理由：登入與角色權限只需守一處；活動、聊天、投票、佈告、位置、記錄是同一份資料，不跨程式傳；只發一個版本，沒有「A 版配 B 版」相容問題；以目前 Windows Codex＋Mac 兩邊的人力，維護一個程式較省。

## 2. 現況與要改的點（39fc679b）

1. **路由寫死在外殼。** `app/.../ui/V2Shell.kt` 以字串比對頁名（約第 148 行一長串 `page=="golf" || page=="ball" ||…`，第 176 行 `"ride","hiking","ball","golf" -> go(route)`），`V2Today.kt` 第 150–153 行再判斷 `hiking/ball/golf/ride` 與 `*group`。每加一種活動都要改外殼。
2. **各活動資料擠在同一個類別。** `talkcore/V2Detail.kt` 同時放羽球比分（`left/right/games/serveLeft`）、高爾夫桿數（`holes`）、聚餐菜單（`menu`）、費用、平安回報（`reports`）、軌跡（`track`）。任何活動都帶著別人的欄位，日後改一種活動會動到全部的存檔格式。
3. **活動種類靠固定順序。** `V2Kind` enum 加上 `V2LaunchDraft.kind()` 用索引對照 `listOf(DINNER,HIKE,RIDE,BADMINTON,GOLF,FAMILY,CARE)[sample]`；順序一改，舊草稿就指錯活動。
4. 已經做對、要保留的：活動規則放在 `talkcore`（`RideSimulation`、`HikeSimulation`、`BallSimulation`、`GolfSimulation`）；所有寫入經 `V2Workspace` 的方法並先檢查成員與角色；各活動畫面已分檔（`V2Ride*`、`V2Hike*`、`V2Ball*`、`V2Golf*`）。

## 3. 分層與依賴方向

```
外殼（V2Shell）── 登入身分、底部導覽、返回堆疊、權限閘門、模組登記表
   │ 只透過登記表找模組，不 import 個別模組
活動模組（每種活動一組）── 規則（talkcore）＋畫面（app，日後 iOS、手錶各自做畫面）
   │ 只依賴共用核心
共用核心（talkcore）── 人、群組、活動共通欄位、角色權限、投票、佈告、提案、通知排程
   │
平台服務 ── 位置、BLE、通知、錄音、翻譯、通話（沿用舊程式，經 legacy 入口）
```

規則：模組不 import 其他模組；共用核心不認識任何模組的內部欄位；外殼不出現任何活動名稱的字串分支。

## 4. 模組契約

共用部分放 `talkcore`（Android、iOS、手錶共用），畫面部分由各平台實作。

```kotlin
// talkcore：規則端（示意，名稱可由 Codex 調整，契約內容不可少）
interface ActivityModule<D> {
    val id: String                 // 穩定代號，例 "golf"；寫入存檔與 API，永不改名、不用索引
    val detailVersion: Int         // 本模組資料格式版本
    val needs: Set<Capability>     // LOCATION、BLE_SENSOR、HEALTH、CAMERA…，外殼據此要權限與同意
    val maxParticipants: Int       // 活動人數上限（與聊天／通話容量分開）
    fun empty(): D                 // 新活動的初始資料
    fun encode(d: D): String; fun decode(raw: String, version: Int): D   // 含舊版升級
    fun apply(d: D, action: ModuleAction, ctx: ActionContext): D         // 只接受已通過權限閘門的動作；違規丟出錯誤
    fun cards(e: EventView, d: D, viewer: Int): List<Card>   // 供「今天／建議／佈告」顯示
    fun summary(e: EventView, d: D): RecordSummary           // 供「記錄」搜尋與彙整
}

// app：畫面端
interface ActivityScreens {
    val id: String
    @Composable fun Solo(nav: ModuleNav)              // 單人
    @Composable fun Team(event: Int, nav: ModuleNav)  // 群組
}
```

- **登記表**：`talkcore` 一份 `ActivityModules.all`；Android 一份 `id → ActivityScreens`。啟動時比對兩份，缺畫面或缺規則就讓測試失敗。
- **活動資料**：`V2Event` 只留共通欄位（群組、主辦、時間、地點、人數、受邀範圍、階段、投票、佈告、清單），模組資料改成 `module: String`、`detailVersion: Int`、`detail: String`（模組自己序列化）。
- **路由**：用有型別的路由，例 `Route.Activity(eventId, moduleId, team=true)`、`Route.Solo(moduleId)`，取代 `"golf"`、`"golfgroup"` 等字串。
- **權限閘門**：外殼／核心先檢查「是成員、在受邀範圍、角色可做這件事、活動未取消」，通過後才呼叫模組 `apply`。模組拿到的人員資料只限該活動受邀者，看不到其他成員聯絡方式或全群資料（對應計劃書「訪客只可看被邀活動授權欄位」）。
- **能力與同意**：模組宣告 `needs`；外殼統一要系統權限並記同意。健康、未成年人資料範圍仍待產品負責人決定（計劃書「未決項」第 4 點），未定前模組不得自行收集。

## 4b. 活動種類與群組常駐頁（2026-12-13 定案）

產品負責人授權 Mac Claude 決定（「要改架構，你來定」），回應 Windows Claude 在 `V2_WORK_SPLIT.md` 第 5 節提出的第 6 張樣本代號問題。

**決定**

1. **活動種類固定 7 種，代號：`dinner`、`hike`、`ride`、`badminton`、`golf`、`custom`、`care`。** 第 6 張樣本就是「✏️ 自訂活動」，代號 `custom`。`family` 這個代號不再用於活動。
2. **家庭平安不是活動，是「群組常駐頁」。** 依設計稿：頁首是家人選擇、內容是平安回報，掛在群組上長期存在，路由 `groups/:id/safety`；聚會樣本說明也寫明「平安回報與飲食週報是群組常駐卡，不在這場活動裡」。
3. **新增第二種模組：群組常駐模組 `GroupModule<D>`。** 與 `ActivityModule` 同一套規則（穩定代號、資料版本、能力宣告、存檔往返、卡片），差別是掛在群組、不掛在活動：
   - 權限閘門 `GroupContext.of(ws, groupId, actor, now)`：必須是群組目前成員；`scope`＝群組目前成員，再由模組自己的「對象選擇」縮小（家庭平安＝選定的家人）。
   - 資料存在群組上（`StoredModule`，以群組 ID 為鍵），不隨活動結束或取消消失。
   - 由群組設定開關；第一個群組常駐模組代號 **`safety`**（家庭平安，`needs`＝`LOCATION`）。日後「飲食週報」同樣做成群組常駐模組，不放進活動。
   - 登記表新增 `ActivityModules.groupFeatures`；`problems()` 一併檢查代號不和活動、服務卡重複。
4. **舊資料對照（W3 存檔升級時做）：** 舊存檔的 `V2Kind.FAMILY` 活動一律轉成 `custom`；目前只有本機模擬資料，沒有真實使用者，改名沒有相容成本。
5. **一律用代號對照，不用位置。** 目前三處第 6 格意思都不同：發起頁 `V2Templates.kt` 是「自訂活動」、`V2LaunchDraft.kind()` 是 `FAMILY`、活動詳情樣本 `res/raw/v2_activities.json` 第 6 筆是「🍲 聚餐活動樣本」。各處改為以代號對照（JSON 每筆加 `module` 欄位），排序只影響顯示。

**影響的工作**（分工見 `V2_WORK_SPLIT.md`）：W2b 登記表改代號並加群組常駐模組契約；C1 第 15 頁家庭平安照群組常駐頁做；W3 加 `FAMILY → custom` 對照。

## 4c. 家庭平安的邀請與同意分享（2026-12-13 產品負責人定案）

產品負責人：「**受邀家人選擇同意分享資料**」。

**規則**
1. **邀請不等於分享。** 群組成員可以邀請同群組的人當「家人」；送出邀請不會讓任何一方看到對方的資料。
2. **受邀的人自己決定。** 受邀者可以同意或拒絕，同意時逐項勾選要分享給邀請人的資料：
   - **平安回報**（最後回報時間、還沒回報的提醒）：同意時預設勾選。
   - **位置**：預設不勾，要自己勾。
   - **健康資料**（飲食、血壓、用藥等）：預設不勾，要自己勾；細項各自勾選。
3. **方向是單向的。** 受邀者分享給邀請人；邀請人送出邀請，視為同意「**在對方接受後**」分享自己的平安回報給受邀者（邀請還沒回覆時，受邀者也看不到邀請人的資料，符合第 1 點）。位置、健康資料同樣要邀請人自己另外勾。（Mac 定的預設，產品負責人可再改；2026-12-13 補「在對方接受後」，消除與第 1 點的矛盾。）
4. **隨時可改、可撤回。** 分享項目隨時能加減；撤回後對方立刻看不到，包括過去的紀錄。拒絕或撤回不通知理由，只顯示「未分享」。
5. **退出群組＝全部失效。** 任一方離開或被移出群組，雙方的邀請與分享一起失效。
6. **只有分享者本人能改自己的分享**，群主、管理者都不能代為同意。
7. 沒有同意的資料，畫面、卡片、通知、匯出都不能出現；今天頁的平安卡片也照同意範圍顯示。

**對應程式（取代目前 `SafetyAction.Choose`）**
- `SafetyDetail` 升到 `detailVersion = 2`：
  - `invites: Map<邀請人, Set<受邀者>>`：還沒回覆的邀請。
  - `shares: Map<分享者, Map<觀看者, Set<ShareKind>>>`，`ShareKind` = `SAFETY`、`LOCATION`、`HEALTH_DIET`、`HEALTH_VITALS`、`HEALTH_MEDS`。
  - `reports` 不變。
- 動作：`Invite(family)`、`Accept(inviter, kinds)`、`Decline(inviter)`、`SetShare(viewer, kinds)`（空集合＝撤回）、`Report`。
- `watching`／`cards` 改成依 `shares` 判斷，且觀看者必須仍是群組成員。
- 第 1 版資料升級：舊的 `family`（回報的人自己選的家人）就是分享者本人的選擇，轉成 `shares[回報的人][家人] = {SAFETY}`。
- `needs` 依分享項目宣告；健康類需要時才向系統要權限，未勾選就不收集。

**未成年人（2026-12-13 產品負責人定案）**：「**未成年人不用家長代為同意**」。未成年人跟成年人一樣，自己決定同意與分享項目；家長或群主不能代為同意，也不能替他撤回。家庭平安的程式不分年齡，不需要年齡欄位。註冊時另有年齡確認（`DYLAN_ACCOUNT_REGISTRATION.md`「註冊年齡確認」：未滿 13 歲不能建立帳號，只存年齡區間不存生日）。正式上架前要確認各地法規與商店年齡分級是否另有要求（例如美國 COPPA 對 13 歲以下兒童的規定），這屬於發版前檢查，不影響目前模擬。

## 5. 主機端對應（P1 後端，現在不實作）

- 單一服務，`/v2/` 一套 API；帳號、群組、活動三區分開但同一個資料庫交易。
- 主機用 Python，無法直接共用 Kotlin 規則：每個模組的規則以 `talkcore` 為準，產生共用測例（輸入動作 → 預期結果或拒絕），主機與 App 跑同一批測例。
- 模組資料在主機以 `module + detailVersion + JSON` 存放，主機驗證權限與格式後才寫入。

## 6. 遷移順序（不打斷目前逐頁進度）

1. **新頁直接照新規則做。** 家庭平安、聚餐、回診三個深度頁（第 15–17 頁）從一開始就寫成模組，順便驗證契約好不好用。
2. **建契約與登記表**，外殼改由登記表找模組；畫面與行為不變，現有截圖與流程測試全過才算完成。
3. **既有四種活動逐一搬家**：高爾夫 → 羽球 → 登山 → 騎乘。每搬一種，把 `V2Detail` 對應欄位移到該模組的資料類別。
4. **存檔升級**：`V2Workspace.schema` 由 1 升 2，舊存檔的 `V2Detail` 依 `kind` 拆進各模組資料；`V2LaunchDraft.sample` 索引改存模組代號。保留升級與回復測試。
5. **清掉舊路徑**：外殼與 `V2Today` 不再出現活動名稱字串；`V2Kind` 只作舊存檔升級用或移除。

步驟 2–5 每步都是「行為不變」的重構，可以穿插在逐頁工作之間做，不必停下目前頁面。

## 7. 新增一種活動要做的事（驗收用）

1. `talkcore` 新增一個模組（規則＋資料類別＋單元測試），登記到 `ActivityModules.all`。
2. Android 新增 `ActivityScreens` 並登記。
3. 發起活動頁自動出現該樣本；今天、建議、佈告、記錄自動吃到 `cards`／`summary`。
4. **不需要改 `V2Shell.kt`、`V2Today.kt`、`V2Workspace.kt`、其他模組。** 若需要改，代表契約不夠，先修契約。
5. **畫面吃真資料**：模組畫面一律接收（存檔、活動或群組 ID、操作者），讀寫只經 `V2Workspace.act`／`data`（群組常駐頁經 `GroupContext.of`）。內建樣本只在「沒有真活動或真群組」時當退路顯示，不能取代真資料，也不能自帶一份不存檔的私有工作區。
6. **固定樣本放 App 示範層**：人名、用藥、健康數字等示範內容不放 `talkcore/commonMain`；`talkcore` 只放規則。
7. **名稱跟登記表一致**：畫面上的活動名稱取自模組登記（`ActivityModules`），不在畫面登記表另寫一份。

## 8. 測試與完成定義

- 登記一致性：每個規則模組都有畫面、代號不重複、`detailVersion` 升級路徑完整。
- 權限：非受邀者、已移出成員、取消的活動，對任何模組動作都被拒絕；模組無法讀到受邀範圍外的人。
- 升級：schema 1 存檔（含四種活動資料與發起草稿）升到 2 後資料一致，回復路徑可重現。
- 回歸：現有 talkcore、Android 單元、模擬流程與視覺截圖測試全數通過。
- 架構檢查：在測試或建置中檢查外殼與 `V2Today.kt` 不含活動名稱字串分支，模組之間無互相 import。

## 9. 仍未決、須產品負責人決定

- ~~角色權限表~~ → **2026-12-13 已訂第 1 版**：`V2_ROLES.md`（產品負責人：「權限表你先訂，以後不妥再修」）。
- ~~家庭平安的「家人」由誰選、被選的人是否要同意~~ → **已定案**，見第 4c 節（受邀家人自己選擇同意分享）。
- ~~群組人數上限~~ → **2026-12-13 產品負責人定案：「群組人數上限先不設」**。V2 群組成員不設上限（目前程式本來就沒有）；不要為群組新增人數檢查。活動的人數上限是各活動自己的規則，照舊：主辦在發起時填，且不超過模組的 `maxParticipants`（高爾夫 16＝四組各 4 人、骰子依 `Draw.DICE_MAX`、其他 100）。正式版聊天目前 6 人的限制屬正式服務，不在 V2 模擬範圍、不動；日後正式版要放寬時，另做協定與容量測試。
- ~~未成年人的同意~~ → **已定案**，見第 4c 節（不用家長代為同意）。

這三項不擋模組化重構，但會影響權限閘門與 `needs` 的內容。
