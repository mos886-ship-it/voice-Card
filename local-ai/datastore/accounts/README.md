# S1 帳號資料層模擬

在儲存庫根目錄執行，需有 S1 發版 commit 220fe3df0387d1c95e1de9ab415d3e29849594de 的 Git 物件。

```powershell
$prefix = Join-Path $env:TEMP 'voiceai-accounts-test'
npm.cmd install --prefix $prefix --ignore-scripts --no-audit --no-fund @electric-sql/pglite@0.6.3
node local-ai/datastore/accounts/test.mjs $prefix
python local-ai/account_sandbox_test.py
```

測試使用一次性記憶體 PostgreSQL（PGlite），從 Git 讀取原始 002、003 遷移。沒有正式資料、連線設定或自動部署入口。

- 001_accounts.sql 由呼叫端在單一交易執行一次。獨立 schema 保持推播要求的聊天版本 3。預設停止核發，沒有自動認領。既有聯絡人被綁定後，外鍵會阻擋直接刪除該聯絡人，接入 S1 前須驗證舊版移除流程。
- 模擬測試直接指定已驗證身分。正式寫入必須由 S1 驗證舊登入所有權、使用者確認、登入方式及裝置，不能信任客戶端提供的 ID。active_devices 只供新憑證查詢，未涵蓋舊聊天憑證。
- redeem.sql 參數為摘要、用途與人員 UUID。好友邀請須由已登入受邀者確認。裝置和復原流程的人員由服務端解析。只有回傳一列時才可繼續，兌換、業務寫入、稽核必須同一交易，失敗一併回復。招募連結不可兌換。
- pause.sql 為保留資料的停發操作，保留已發憑證查詢及撤銷。恢復模擬見 test.mjs。這不會卸載資料表。正式整合前還需服務入口停用、權限隔離、備份還原、平行交易與舊新憑證撤銷測試。
