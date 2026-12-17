# S1 資料層接手與 V2 帳號準備

2026-12-17（台北時間）。依使用者指示，由 S1 Codex 接替 Claude 負責 S1 正式資料層，包括 PostgreSQL schema、備份、遷移、回復，以及 Redis／Kafka 的既有通訊依賴。工作分支為 `codex/s1-account-data`，以目前正式資料版 `codex/s1-data-release@220fe3d` 為基準。原 `claude/*` 分支交接規則維持適用。

小福負責帳號 API 與好友邀請契約，哈哈負責 Android 接線和整合測試。Codex 負責正式資料預檢、遷移演練與切換。第一批程式參考小福 `hermes/account-api@6c827ce`，對接進度依各自新提交重新核對。

## 唯讀預檢

本機已查到 PostgreSQL 18、Redis、Kafka、S1 通訊 unit 都 active。正式發行紀錄記載聊天 schema 003 已部署。上線前由 Codex 使用既有正式服務環境，執行 `local-ai/deploy/check_s1_accounts_pg.py` 再核實。S1 系統帳號權限與讀取環境檔的方式沿用 [正式資料發行預檢](DYLAN_S1_DATA_RELEASE.md)。預檢只讀 schema 版本、必要表、帳號遷移狀態及停發旗標，輸出不含連線資訊與使用者列。

## 帳號遷移與回復演練

1. 確認正式 schema 在 `public`、版本為 003，且通訊及推播正常。已有 002／003 的資料庫只檢查版本。
2. 在隔離集叢保留既有聊天樣本，套用 `001_accounts.sql` 與 `002_accounts_age.sql`，驗證帳號資料預設停發、舊資料仍可讀、APP 角色權限及正常回復。001 依賴現有 `public.talk_contact_profiles` 和 outbox。
3. 小福和哈哈完成 Passkey 契約及新舊身分並行驗收後，Codex 再安排正式備份、遷移窗口與停止發證的回復演練。回復時先停止發證並回到已驗證的應用版本，保留窗口後的正式聊天寫入，整庫還原另按故障狀況評估。
