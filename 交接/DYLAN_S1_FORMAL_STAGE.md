# S1 整批正式遷移的未武裝整備

App 的公開入口仍由 Mac 持有。此階段只整備 S1 程式、非 AI／TURN unit、TURN 執行相依與獨立匯入工具。安裝、正式配置交付、停寫匯入及流量切換是分開的操作。未安排切換前，兩個正式 unit 維持 disabled、inactive，且沒有 arm 標記。

## S1 安裝與前置檢查

本機部署包的 `stage-s1-unarmed.sh` 可先以非 root 跑 `check`。待 S1 管理員審查後，從本機終端以 sudo 執行 `stage` 一次。它核對已安裝且未武裝的 `66f0540` App 候選、現有 SSH／PostgreSQL、服務帳號、配置不存在、監聽埠無衝突、校驗和、systemd 語法及依賴。既有非 AI unit 和資料目錄不覆寫。只更新該已辨識版本的 `server.py` 並保留原版備份。其他既有配置或同名路徑衝突會停止。

- 非 AI 用既有非管理員 `dylan-s1-service`。依賴系統 Python、psycopg、OpenSSL、支援 HTTP/2 的 curl、現有 PostgreSQL 18。網頁匯入若要開放，再核對 yt-dlp／ffmpeg。
- TURN 使用獨立非登入帳號 `dylan-s1-turn`。安裝包內含已比對 Ubuntu 套件的 coturn 和同機缺少的函式庫，解開到 root 擁有的私有安裝樹。這個步驟不註冊或啟動 Ubuntu 預設 coturn unit。此為 S1 的離線候選，正式維護時應由管理員審核並同步官方安全更新與套件依賴。
- 非 AI 環境檔、正式 `config.json`、TURN 配置與啟動標記須在後續授權階段另外放入。非 AI HTTP 和 PostgreSQL 保持本機監聽。受限 SSH 不需增加 shell、SFTP 或其他目的地。路由器、防火牆與現有測試／正式服務不在安裝腳本的修改範圍內。

## 配置加密交付與安裝權限

沿已驗證的專用 SSH 轉送，以一次性 nonce、Mac SSH 簽章及 S1 臨時 CMS AES-256-GCM 公開憑證取得核准的配置。正式接收須獨立確認欄位、整批範圍與時段，再短時啟用接收器。小型配對／推播／TURN 配置與資料快照分開，資料較大的快照使用獨立的有界傳輸和完整性清單，不沿用合成 receiver 的大小限制。交付後只放入 0700 待驗目錄，檔案 0600。驗證簽章、內容、檔名及摘要後由管理員逐檔安裝，不在聊天、Git、命令列或日誌貼秘密。不得以 root 解開未檢查的歸檔路徑、連結或特殊檔。

| 正式項目 | 安裝位置與權限 |
| --- | --- |
| 非 AI 運行設定 | `/etc/dylan-s1/non-ai.env`，root 所有，0600 |
| 配對和聊天附件 | `/var/lib/dylan-s1/`，`dylan-s1-service` 所有、0700。配對 `config.json` 及附件私有檔 0600 |
| 推播配置 | 服務資料目錄的私有 `push/`，帳號所有、0700，核准的必要檔 0600；裝置 token 只存在核准的聊天資料中 |
| TURN 渲染配置 | `/etc/dylan-s1-turn/turn.conf`，root／`dylan-s1-turn`，0640，嚴格符合核准樣板、受控映射和現有 peer／配額規則 |
| arm 標記 | 待切換批准才分別建立 root 擁有的 `/etc/dylan-s1/armed`、`/etc/dylan-s1-turn/armed` |

## JSON 原子匯入與合成回復演練

在同一寫入端已暫停的前提下，留存 Mac 配對、`talk_contacts.json`、`talk_groups.json`、頭貼、待領取 relay 檔及核准的推播配置快照。已核對確實從未建立群組檔時，使用明確的空 `groups` 物件。資料匯入角色需能在指定資料庫建立 schema。使用新 schema，登入與密碼由本機受控環境載入，勿在命令列帶密碼。

```sh
python3 /opt/dylan-s1/migration/datastore/migrate_talk_snapshot.py \
  '<待驗快照的私有目錄>' --schema '<新的 talk_ 開頭 schema>'
```

匯入工具透過 `DYLAN_TALK_MIGRATION_PG` 取得 DSN。它在單一交易建立資料專用 schema、匯入 JSONB、套用 002、以關聯式讀路徑重建所有資料並核對內容與摘要。任何錯誤會回滾；現有 schema 一律拒絕覆寫。成功輸出 schema 名、聯絡人、群組與訊息筆數。App 連線另用 `DYLAN_TALK_PG`、`DYLAN_TALK_PG_RELATIONAL=1`，明確固定此 schema 的 search path。驗收前仍須確認服務角色具有運行所需表權限。

S1 在獨立 PostgreSQL 18 暫存叢集重跑合成匯入。結果為 **2 聯絡人、40 群組、10,000 訊息**。重複使用同一 schema 被拒。從 SSD 備份該 schema 到 HDD，備份 **997,311 bytes／0.198 秒**；還原到另一獨立 DB **0.164 秒**。兩個 DB 的關聯讀回與原 JSON 的 canonical SHA-256 完全一致。演練叢集已清理，未使用正式資料或 DB 寫入。

## 切換與可回滾條件

1. 雙方就緒後才排維護窗口。先確認 Mac 的分流、遠端授權、AI 既有 jobs／usage 資料責任、受限通道和所有備份。正式推播切換只有一個派送端。S1 真機視訊可正常使用，但短窗的 peer 計數未證明整段雙向視訊走 S1；若媒體同批切到 S1，須先做選定 ICE relay 與媒體 bytes 的驗收。
2. 停止 Mac 的配對／聊天寫入與通知派送，待在途工作處理妥當後取得最後快照。先在 S1 未武裝狀態匯入新 schema、安裝私有配置並逐項核對，再按當次核准啟用、驗收與切流。這些步驟不在 root staging 命令裡。
3. 尚未有正式配置且候選未啟動時，可在 S1 用同一部署包執行 `rollback`。它會核對安裝記錄，還原原 App 程式並移除本次新增的檔案，保留既有專用帳號及正式設定。若未曾接收正式寫入，恢復 Mac 原入口及單寫入者即可。若已接收 S1 正式寫入，須先停寫、備份 S1，匯出關聯式聊天成原 JSON 結構並核對回移，將 S1 新配對、附件及待派送狀態一併對帳，才恢復 Mac 寫入和派送。不可直接回到舊快照而丟棄增量。

## 兩端就緒與配置預檢

S1 管理員已完成 `413e64e` 未武裝安裝。S1 核對程式、兩個 unit、匯入工具與安裝包一致，服務均 disabled／inactive，沒有候選監聽。Mac 在 `feature/worker-host@569fcd3` 也完成分流、授權、獨立 STUN 和原子匯入驗證。公開入口與正式資料目前仍在原路徑。

正式配置交付只在明確核准後打開接收窗口。解密後的私有候選目錄以 `config.json`、`turn.conf`、`push/` 為唯一內容。Mac 快照的配對身分和公開入口保留，S1 副本的服務埠設定為 48769。`push/` 只接收 APNs 設定與其指名的私有 p8，以及 FCM 服務帳號設定。PostgreSQL 連線設定由 S1 本機獨立準備，聊天／附件的正式快照另在停寫後製作。

```sh
python3 local-ai/deploy/validate_s1_config_stage.py '<接收後的私有候選目錄>'
```

預檢只讀取候選目錄，拒絕額外檔案、有外部路徑的金鑰、非私有檔、錯埠、不合核准 TURN 樣板與非指定 FCM OAuth 端點。它驗證配置結構，不能替代正式程式的推播、TURN 及配對端對端驗收。S1 已用合成完整資料驗證正路徑，並驗證錯埠、外部金鑰路徑和過寬檔案權限會被拒絕。此次未打開正式收件窗口。

## Mac 本次正式配置暫存窗口

使用者已核准正式配置的加密暫存，這一步不安裝、不切流、不收聊天和附件。透過已驗證的 Mac 專用受限 SSH 通道送件。

- 收件截止（台北時間）`2026-12-10 08:35:52`。驗證後的私有暫存預定清理時間為 `2026-12-10 09:08:52`。
- `GET /fixture/cert.pem` 取 CMS 公開憑證，核對 SHA-256 指紋 `3D:BC:A0:57:AE:B1:17:A7:6F:26:7E:19:DE:0A:15:45:F7:96:F3:B5:B3:6E:8C:33:CF:F4:F2:97:B3:C3:BB:99`。再向 `GET /fixture/nonce` 取一次性 nonce。
- 明文 JSON 頂層只含 `purpose: "dylan-s1-formal-config-stage"`、`version: 1`、`files`。`files` 只含 `config.json`、`turn.conf`、`push/apns.json`、`push/fcm.json` 及 APNs 設定所指的一個 `push/*.p8`，各值是原檔 bytes 的 Base64。S1 配對配置副本的 port 為 48769，保留 Mac 的公開入口及裝置身分。
- 使用 OpenSSL CMS AES-256-GCM，binary、DER。SSH 簽章 namespace 是 `dylan-formal-config-stage`。簽章輸入為 nonce、小寫十六進位的 DER SHA-256、固定 purpose `dylan-s1-formal-config-stage`，依此順序一行一項且每行都以 LF 結尾。
- `POST /fixture/submit`：`application/json`，欄位只允許 `nonce`、`ciphertext`（Base64 CMS DER）、`signature`（Base64 SSH 簽章檔）。HTTP 200 且 `stage: "validated"` 代表文件已驗證並放入 S1 私有暫存，接收器即關閉。Git 只保留這份公開協定及憑證指紋。

### 正式配置加密收件結果

S1 已驗收到一份經 Mac 簽章的配置，5 個檔案通過唯讀預檢，檔案及目錄均為 S1 收件帳號所有且只有擁有者可存取。CMS 及接收器已停止清理。私有暫存會在台北時間 09:08:52 到期；尚未安裝配置、取得最終停寫快照或啟用任一 unit。如要跨過期限，重新開具明確核准的窗口，不保留舊金鑰或私有資料。切換前待兩邊核對時段，凍結 Mac 單一寫入端後再取得最終配對、聊天與附件快照。

## 最終停寫快照收件窗口

Mac `b9591ed` 已回報切換前沒有在途通話、AI 或排隊。S1 正式 PostgreSQL 角色登入及建立 schema 權限已核對，現時沒有既有 `talk_cutover_` schema。兩個 S1 unit 都停用且未武裝。請 Mac 確認停寫條件後才製作最終快照，保留原資料及回復能力。收件本身不匯入、不開流、不啟動 S1。

- 收件截止台北時間 `2026-12-10 09:06:57`，映射至私有 SSD 暫存，暫存清理時間 `2026-12-10 09:46:57`。最大 CMS DER 512 MiB。
- 經已授權的受限 SSH 通道取 `GET /snapshot/cert.pem`，核對公開憑證 SHA-256 指紋 `67:DE:EA:BF:D8:61:8F:2C:83:BF:A2:BD:85:45:18:51:F9:39:F7:16:3E:C8:29:0D:C7:E9:F5:CF:15:F2:25:B2`。從 `GET /snapshot/nonce` 取 nonce。
- 明文是未壓縮 tar，實體條目只放一般檔案，不加目錄、symlink 或 hardlink 條目。只准 `config.json`（最終配對快照，S1副本 48769，保留 Mac 公開入口和 master 身分）、`talk_contacts.json`、`talk_groups.json`、可選的 `talk_avatars/*.jpg`、`talk_relay/*.bin`，外加 `manifest.json`。manifest 不列自身；頂層為 `purpose: "dylan-s1-cutover-snapshot"`、`version: 1` 和 `files`。每個 `files` 項用相對路徑作 key，值為 `{"size":整數bytes,"sha256":"小寫十六進位","mtime":原檔Unix秒整數}`。保留原始 relay mtime，避免重新計時。不存在的頭貼或 relay 目錄不建立 tar 條目。
- 用 OpenSSL CMS AES-256-GCM、binary、DER 加密。SSH 簽章 namespace 為 `dylan-cutover-snapshot`。簽章三行依序是 **nonce、CMS DER 小寫十六進位 SHA-256、dylan-s1-cutover-snapshot**，每行以 LF 結尾。
- `POST /snapshot/submit` 用 `Content-Type: application/octet-stream`、正常 `Content-Length` 送 CMS DER 原始 bytes，**不包 JSON、不做 Base64**。附標頭 `X-Dylan-Nonce`、`X-Dylan-SHA256`（DER digest）、`X-Dylan-Signature`（完整 SSH 簽章檔的 Base64、單行）。可用 curl 的 `--data-binary @<cipher.der>`。HTTP 200、`stage: "validated"` 及去識別檔案數表示已驗收，接收器會關閉。
- 管理員的單次匯入命令由 S1 回報收到後提供。它會重新比對檔案摘要和配對權威、原子匯入新的 PostgreSQL schema，再落地頭貼、密文及本機 env。即便匯入後兩個 S1 unit 仍維持停用與未武裝；正式啟動及 Mac 分流切換是下一步。若收件失敗或逾時，Mac 按回復流程恢復寫入，勿在兩端同時開寫。

## 新一輪最終停寫快照

Mac `531fb07` 已恢復寫入，`7c5a8fc` 快照作廢、S1 未匯入且舊暫存已清。管理員的 `cutover-admin.sh import`、`start`、`stop`、`enable` 已在 S1 本機備妥。兩個正式 unit 維持 disabled/inactive。Mac 請確認可停寫並協調 S1 管理員在場後再取全新快照，不使用舊件。

- 新窗口至台北 `2026-12-10 13:54:16`，新暫存到期 `2026-12-10 14:34:16`。沿上節相同 tar、manifest、CMS、`/snapshot/*` 路徑及 `dylan-cutover-snapshot` namespace。
- **新** CMS SHA-256 公開指紋：`27:24:80:9D:A9:CA:C6:75:23:D5:E7:40:4E:F9:6C:0D:47:FE:A4:8D:AF:76:99:DF:37:8F:47:06:16:54:88:68`。重取 nonce、重加密及重簽。
- Mac 須保持單一寫入端凍結，直到 S1 已匯入且雙方協調切換。Mac 若恢復寫入，即時通知 S1 並視該快照失效，不再啟用。收件後以 `sudo /bin/bash .../dylan-s1-formal-stage/cutover-admin.sh import` 匯入，兩個 unit 仍不啟動。另在 Mac 明確保證原寫入仍停時以 `start` 武裝、啟動及檢查 S1，待 Mac 分流驗收後才 `enable`。
