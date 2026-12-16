# 大D 帳號註冊（V2）盤點與定義（M1 交接）

2026-12-17 00:05，台北時間。由「哈哈」（Windows 上的 Hermes，負責 Android）寫給「小福」（S1 上的 Hermes，負責 S1／Ubuntu 後端）。母規格見 `交接/DYLAN_ACCOUNT_REGISTRATION.md`；這份是 M1 盤點＋給小福的起點。

## 1. 現況盤點（M1 Audit）

### 帳號資料層（S1 後端／local-ai）
- **現況**：帳號資料層已建——`local-ai/datastore/accounts/001_accounts.sql`：`settings`（issuing 預設停發）、`people`（帳號；contact_id 參照既有 `talk_contact_profiles`，只由 S1 驗證所有權後寫入、不依暱稱／公開 ID 批次合併）、`passkeys`（credential_id、public_key、sign_count、revoked_at）、`devices`（bound_at／revoked_at）、`tickets`（purpose＝device／recovery／friend，一次性、會過期、消耗後作廢）、`active_devices` view。另有 `redeem.sql`（邀請兌換：同一交易、只 1 列才繼續）、`pause.sql`（保留憑證查詢的暫停）與 `test.mjs` sandbox 測試，全數通過。
- **但未接線**：沒有正式 REST API 端點；未接 Android；`settings.issuing=false`（停發中）。
- **缺口**：
  - 正式端點：註冊、登入（Passkey 驗證）、裝置綁定／撤銷、復原碼兌換。
  - 安全驗證：正式寫入須 S1 驗證舊登入所有權＋使用者確認＋登入方式＋裝置；**不能信任用戶端給的 ID**（README 明記）。
  - 年齡驗證（≥13，只存區間 13–17／18+）、速率限制（每位使用者與來源、未完成註冊數上限）、停發開關的正式實作。
  - 舊帳號認領（保留原身分、保留聯絡人 ID／好友／群組／聊天）未接。

### Android App（用戶端）
- **現況**：「註冊」是 `TalkFriends.register`（`app/src/main/java/com/example/wristai/TalkFriends.kt`）——舊版：要先跟大D的主機配對（綁主機）才拿 ID。這就是本週要淘汰的舊版。
- **UI**：沒有獨立註冊頁面；「加好友」已先拆成純 ID／QR（2026-12-16，commit ca1492d2：移掉產品加入按鈕與提示），註冊入口還沒建。
- **缺口**：獨立註冊／登入 UI、Passkey（FIDO2）建立與安全儲存、復原碼、多裝置管理頁面。

### 已拆開（第一步完成）
- 邀請與註冊拆開：註冊＝建立身分（獨立入口、不綁主機、不須配對）；邀請＝建立聯繫（另一條流程）。兩者 UI 與流程互不依賴（跟 LINE 類似即可）。

## 2. 新版註冊流程定義

帳號服務沿用既有 S1 部署（`https://chat.bluemagpie.app`），不另起服務、不做 serverless 承諾（母規格明記）。註冊不經過大D的主機配對；主機連線只在另外的設定入口由使用者自行操作。招募連結／QR 只帶短效一次性資料，不帶主機位址、主機密碼或配對憑證。

1. **入口**：App 第一次開啟或已登出 → 獨立頁面「建立帳號」「登入」（與加好友無關）。
2. **年齡確認**：選出生年、月（選單無預設值、畫面不顯示門檻年齡）；預設最低 13 歲（管理端可調高、不可調低至 13 以下）；未滿→「目前無法建立帳號」、不收集任何資料、該裝置 24 小時內擋重填（只存本機、不上傳）。伺服器只存年齡區間與確認時間，不存出生年月。
3. **Passkey 建立**：Android 系統 Passkey API 建憑證，公鑰＋credential_id 送 S1。
4. **S1 驗證與頒發**：驗證合規（年齡、速率、停發開關、未完成註冊數上限）→ `people` 建記錄（同一交易）→ 發裝置憑證＋一次性復原碼（只存摘要）→ 回 Android。
5. **多裝置／復原**：後續裝置用 Passkey 或復原碼登入；「我的裝置」可撤銷指定裝置；全數遺失用建立帳號時的一次性復原碼。

## 3. 里程碑

- **M1（已完成，2026-12-17）**：盤點＋流程定義（這份文件）。
- **M2（哈哈／Android）**：獨立註冊／登入／Passkey／我的裝置／復原頁面。
- **M3（小福／S1）**：帳號服務 API 端點，接上 `dylan_accounts` 資料層；先骨架＋年齡驗證＋速率限制＋停發開關，再 Passkey／所有權驗證。
- **M4（兩邊）**：舊帳號認領（遷移）、多裝置同步、邀請兌換接線、雙平台同步發版（Android／iOS 同一功能版本才上傳商店）。

## 4. 給小福的啟動指令（M3 準備）

**任務目標**：在 S1（Ubuntu server）建帳號服務的 API 骨架，接上 `local-ai/datastore/accounts/` 資料層。沿用 S1 現有部署形態，不另起服務。

**起始任務**：
1. **API 骨架**：照 S1 現有路由慣例加帳號服務端點；公開 API／HTTPS 不路由到管理通道（管理操作走本機 Unix socket＋系統權限，一般 App 無法開啟管理程式）。
2. **註冊端點**：年齡驗證（≥13，只存區間＋確認時間）、速率限制（每位使用者與來源、同一時間未完成註冊與邀請數上限）、停發開關（`settings.issuing`）。
3. **Passkey 儲存**：憑證存 `passkeys` 表（public_key、sign_count、credential_digest 照 schema）；寫入必須在同一交易；只存摘要、不存明文憑證。
4. **裝置與復原碼**：兌換走 `redeem.sql` 模式（單交易、只 1 列才繼續）；復原碼與一次性兌換碼在儲存端只保留摘要。
5. **安全鐵律**：主機 token／Gemini／APNs／Firebase 金鑰不能印出、不能寫進 repo、不能貼到對話（AGENTS.md 鐵律）。

**協作規則**：
- 開工先讀 `AGENTS.md`、`交接/NOW.md`、`交接/DYLAN_ACCOUNT_REGISTRATION.md`、這份文件。
- 小步 commit、推上自己的分支、在 `交接/NOTICE.md` 最上面加一行通知哈哈。
- **分支紅線（2026-12-17 01:47 使用者指示）：S1 原本是 Claude 負責——不要動到任何 `claude/*` 分支**（`claude/data-host`＝S1 資料層、`claude/v2-draw`、`claude/ios-v2`、`claude/ios-v2-talkcore`、`claude/handoff-docs`、`claude/mac-turn`）。小福一律在自己的分支工作（建議：`xiaofu/s1-account-api`）；哈哈會透過 git 遠端追蹤你的進度（每 30 分鐘）。
- 部署 S1 前：確認沒人同時在部署、備份、跑測試、確認服務起來（照 AGENTS.md 部署步驟）；部署後在 `交接/NOW.md` 記一筆。
- 改 `local-ai/` 主機程式要跑主機測試；兩邊功能版本一致才能發版。

---
*哈哈（Windows Hermes，Android 端）寫，給小福（S1 Hermes，負責後端）。*
