# S1 帳號服務 管理使用說明書（大D／Dylan）

適用：S1 主機（dylan-s1）的帳號服務、聊天後端、公開閘道、備份。
維護：小福（S1 Hermes）；正式資料層變更窗口：S1 Codex。文件版本：2026-12-18（部署狀態：帳號服務上線、issuing=true、管理面 P0 已上線）。

---

## 1. 權限與原則（先看）

- **管理入口只在本機**：Unix socket `/run/dylan-s1-account-admin/account-admin.sock`（0600，目錄 0700，owner `dylan-s1-service`）。
- **只有 root 能連**（peer UID 白名單預設 `{0}`）。應用程式帳號 `dylan-s1-service` 沒有管理權（實測會被 403）。
  要讓其他帳號能連，得在 `/etc/dylan-s1/non-ai.env` 設 `DYLAN_ACCOUNT_ADMIN_ALLOW_UIDS=uid1,uid2` 並重啟 admin unit（通常不需要）。
- **不要**把管理端接上公開閘道（`/v1/admin/*` 在公開 HTTPS 必須是 404）；`/v1/accounts/*` 是公開端點，不含管理操作。
- **憑證／DSN 不進 repo、不進對話、不貼 log**。env 檔 `/etc/dylan-s1/non-ai.env` 是 root:root 0600，不要 `cat`；
  檢查設定用 `sudo dylan-admin doctor` / `status`。
- 所有管理操作都寫 audit（保留天數由 `audit_retention_days` 設定，預設 365）。
- 危險操作（停用、撤銷裝置、撤銷全部、清 audit、改設定、停發）在 CLI 要互動確認或加 `--yes`；網頁版有確認框。

---

## 2. 三個入口

### 2.1 CLI：`sudo dylan-admin ...`（最常用）

```bash
sudo dylan-admin                 # 摘要：4 個 unit、settings、最近備份
sudo dylan-admin doctor          # 一鍵健檢（見 §5）
sudo dylan-admin help            # 全部指令
```

### 2.2 管理網頁：`sudo dylan-admin web [port]`

```bash
sudo dylan-admin web             # 預設 http://127.0.0.1:8888/<一次性 key>/
sudo dylan-admin web 8899        # 換 port
```

- 開瀏覽器貼它印出的**含 key 網址**；第一次進入會設 HttpOnly cookie 後導向 `/`。
- 其他人就算連 `127.0.0.1:8888` 也是 **403**（沒有 key／cookie）。
- 只綁 loopback；`Ctrl-C` 結束。需要 SSH 到 S1 再開（或 SSH 轉送該 port）。
- 網頁功能：設定、人員搜尋／詳情／停用／恢復、裝置撤銷、招募建立／關閉／**複製代碼**、
  未接受邀請、操作紀錄（**匯出 CSV**）。

### 2.3 管理摘要（loopback 管理 listener）

- 既有 S1 管理摘要（`/internal/v1/admin/summary`）現在除了 non_ai／postgresql／turn／push／backup／accounts，
  還多了 **account_admin**（管理程式 unit）與 **gateway**（公開閘道兩個 unit 都要 active）；
  backup 區塊會顯示最近一次備份時間（讀 `/var/lib/dylan-s1/backup-status.json`）。
- 需要原本管理 listener 的認證方式連（照舊，不在公開 HTTPS）。

### 2.4 系統指令

```bash
systemctl status  dylan-s1-non-ai-system dylan-s1-account-admin dylan-s1-chat-tls-gateway dylan-s1-ingress
systemctl status  dylan-s1-backup.timer dylan-s1-backup.service
journalctl -u dylan-s1-non-ai-system -n 100 --no-pager
journalctl -u dylan-s1-account-admin -n 50 --no-pager
journalctl -u dylan-s1-backup.service -n 50 --no-pager
```

---

## 3. 日常操作

### 3.1 發放開關（新註冊／新裝置登入）

```bash
sudo dylan-admin issuing on          # 開放
sudo dylan-admin issuing off         # 停發（非互動要加 --yes）
```

停發時公開 `POST /v1/accounts/register/begin`、`login/begin` 回 **503「帳號服務暫時停發中」**；已在線的聊天不受影響。

### 3.2 設定

```bash
sudo dylan-admin settings                       # 看目前值
sudo dylan-admin settings device_limit=12 --yes # 改一項（多項用空白隔開）
```

| key | 意義 | 備註 |
|---|---|---|
| `issuing` | 是否發放新註冊／登入 | 用 `issuing on/off` |
| `min_age` | 最低年齡（預設 13） | 註冊時擋 |
| `invite_ttl_sec` | 邀請有效期秒數（預設 604800=7 天） | 新建立邀請用新值 |
| `device_limit` | 每人裝置上限（預設 10） | 超過回 409 |
| `audit_retention_days` | audit 保留天數（預設 365） | `prune` 依此清 |

### 3.3 人員

```bash
sudo dylan-admin people              # 全部（最多 100）
sudo dylan-admin people 阿明         # 搜尋 ID/contact/名字
sudo dylan-admin person <uuid>       # 詳情（含裝置清單）
sudo dylan-admin disable <uuid>      # 停用：新舊聊天憑證立刻 401
sudo dylan-admin enable  <uuid>      # 恢復
sudo dylan-admin devices [<uuid>]    # 裝置清單（全部或某人）
```

### 3.4 裝置／撤銷

```bash
sudo dylan-admin revoke-device <device-uuid>   # 單台裝置（不影響舊 App 的 X-Contact-Token）
sudo dylan-admin revoke-all <person-uuid>      # 全部裝置＋永久停用舊 X-Contact-Token
```

`revoke-all` 的意義（已定案）：撤銷全部裝置時，**舊聊天憑證（X-Contact-Token）永久失效**（`people.legacy_revoked_at`），
舊 App 要重新用 Passkey 登入拿新裝置憑證。單台撤銷無法分辨舊 token 是哪台，所以不影響舊 token。

### 3.5 邀請

```bash
sudo dylan-admin invites             # 未接受／有效中的邀請（只回摘要，不顯示代碼）
sudo dylan-admin invites all         # 含已到期／已用
sudo dylan-admin revoke-invite <id>  # 撤回邀請（要前 16 碼以上完整 id）
```

### 3.6 招募（campaigns）

```bash
sudo dylan-admin campaigns                 # 清單＋去識別統計（joins、13-17/18+）
sudo dylan-admin campaign-new 春季招募     # 建立 → 印出 UUID（招募代碼）
sudo dylan-admin campaign-close <uuid>     # 關閉（要確認）
```

把「招募代碼」UUID 給 App／宣傳端（App 註冊時帶 `campaign`）；公開查詢 `GET /v1/accounts/campaign/<uuid>` 回 `{id,label,open}`。
未知或關閉的代碼不擋註冊，只是不歸因。

### 3.7 操作紀錄

```bash
sudo dylan-admin audit                 # 最近 50 筆（含 actor/event/target/result）
sudo dylan-admin audit 200             # 最近 200 筆
sudo dylan-admin audit --person <uuid> # 只看某人
sudo dylan-admin prune --yes           # 依 audit_retention_days 清舊紀錄
```

---

## 4. 健康檢查（doctor）

```bash
sudo dylan-admin doctor
```

12 項：4 個 unit active、管理 socket 0600、admin API 200、issuing 狀態、遷移版本（systemd-run 以服務帳號跑
`migrate_accounts.py --check --strict`）、env 檔權限 root 0600、備份狀態/新鮮度（>36h WARN）、最近 24h Traceback、磁碟剩餘。
退出碼：0 全好、1 有 WARN、2 有 FAIL。

| 看到 | 意思 | 怎麼處理 |
|---|---|---|
| unit ... inactive/failed | 服務沒起來 | `systemctl status --no-pager <unit>`；看 journal；必要 `systemctl restart <unit>` |
| socket 不存在／不是 0600 | admin 服務沒跑或設定跑掉 | `systemctl restart dylan-s1-account-admin` |
| admin API 403 | 不是 root | 用 `sudo` |
| 遷移 FAIL | talk 不是 v3、缺 outbox、或 accounts pending | 看 `migrate_accounts.py --check` 輸出；**不要手動改 schema**，找 S1 Codex／小福 |
| env 權限 WARN | 不是 root 0600 | `sudo chown root:root /etc/dylan-s1/non-ai.env && sudo chmod 600 …` |
| 備份 FAIL／已 >36h | 備份失敗或 timer 沒跑 | `journalctl -u dylan-s1-backup -n 30`；看 `/var/lib/dylan-s1/backup-status.json` 的 `error_detail`；手動 `sudo systemctl start dylan-s1-backup` |
| Traceback >0 | 服務有例外 | `journalctl -u dylan-s1-non-ai-system --since '24 hours ago' \| grep -A5 Traceback` |
| 磁碟 <10% | 空間不足 | 清舊備份（保留 14 份原則）／journal |

---

## 5. 備份與還原

### 5.1 自動備份

- timer：`dylan-s1-backup.timer` 每天 **04:30±10 分**（Persistent：主機關機錯過會在開機補跑）。
- 動作（`/opt/dylan-s1/non-ai/deploy/s1_backup.py`，root）：
  1. `pg_dump --format=custom` → `/var/backups/dylan-s1-db/dylan-YYYYMMDD-HHMMSS.dump`（留最近 14 份）。
  2. **還原驗證**：用 `postgres` 系統帳號把 dump 還原到臨時 DB，數 `dylan_accounts.people`、`talk_contact_profiles`，之後刪掉臨時 DB。
  3. 狀態寫 `/var/lib/dylan-s1/backup-status.json`（`ok`、`finished_at`、`file`、`bytes`、`sha256`、`restore_ok`；失敗有 `error`／`error_detail`）。
- 手動跑一次：`sudo systemctl start dylan-s1-backup.service`，然後 `sudo cat /var/lib/dylan-s1/backup-status.json`。

### 5.2 還原

先停發並停主服務，避免寫入：
```bash
sudo dylan-admin issuing off
sudo systemctl stop dylan-s1-non-ai-system
```

還原到「新 DB」最安全（不覆蓋現場）：
```bash
# 找最新 dump（root）
sudo ls -lt /var/backups/dylan-s1-db/ | head
# 建新 DB（postgres 帳號；名字自訂）
sudo -u postgres createdb dylan_restore_20261218
sudo -u postgres pg_restore --no-owner --no-privileges --exit-on-error \
  -d dylan_restore_20261218 /var/backups/dylan-s1-db/dylan-<時間>.dump
```
確認資料在（以 postgres 查）→ 記下新 DB 的 schema／角色權限（原本 `dylan` 角色要能讀寫；如需要 `GRANT`／`ALTER SCHEMA … OWNER TO dylan`），
備份 `/etc/dylan-s1/non-ai.env`（root 0600），把 `DYLAN_TALK_PG` 的 `dbname=` 指到新 DB（或還原到同名 DB），
重啟 `dylan-s1-non-ai-system`、`dylan-s1-account-admin`，跑 `sudo dylan-admin doctor`，最後 `issuing on`。

> 直接覆蓋正式 DB 前，一定先手動 `pg_dump` 一份目前狀態；正式 DB 還原屬 S1 Codex 窗口（必要時找他）。
> 程式回復：`/var/backups/dylan-s1-accounts-*`、`/var/backups/dylan-s1-gateway-*`、`/var/backups/dylan-s1-adminops-*`、`-backupfix-*`、`-doctorfix-*`、`-p1-*` 內有當時舊檔。

---

## 6. 常見故障排除

| 徵兆 | 先看 | 處理 |
|---|---|---|
| 公開 `POST /v1/accounts/register/begin` → 503 | `sudo dylan-admin status` | `issuing=false` → `sudo dylan-admin issuing on`；DB 掛→看 postgresql unit／doctor |
| 公開 `/v1/accounts/*` → 404 | `/opt/dylan-s1/ingress/split_gateway_https.py` 的 `S1_PREFIXES` | 要有 `/v1/accounts/`；沒有就重套 `/mnt/ssd/VoiceCall/stage/s1-gateway-accounts/install.sh` |
| 公開 `/v1/admin/*` → 200 | **嚴重**：管理端不該在公開閘道 | 立刻改回 404（閘道白名單）；check `split_gateway.py` |
| 使用者說被停用／要撤銷 | `sudo dylan-admin person <id>` | `enable`／`revoke-device`／`revoke-all`；警告 revoke-all 會殺舊 token |
| 管理 CLI 403 | | 用 `sudo`（只有 root） |
| `dylan-admin web` 綁不到 port | | 換 port：`sudo dylan-admin web 8899`；或關掉舊的 |
| 備份失敗 | `backup-status.json` error_detail＋`journalctl -u dylan-s1-backup -n 30` | 常見：磁碟滿、postgres 沒起、pg_dump 版本；修好後 `systemctl start dylan-s1-backup` |
| 聊天大量 401 | `journalctl -u dylan-s1-non-ai-system` | 帳號停用（`contact_active`）、撤銷全部（`legacy_revoked_at`）、憑證過期；用 admin 查該人員 |

---

## 7. 更新／部署流程

1. 小福（或任何人）把新程式做成部署包放 `/mnt/ssd/VoiceCall/stage/<名稱>/`：內含要換的檔案、`MANIFEST.sha256`（`sha256sum` 清單）、`install.sh`（root：完整性→備份→安裝→重啟→冒煙）、`README.txt`。
2. 以 root 跑 `sudo bash /mnt/ssd/VoiceCall/stage/<名稱>/install.sh`；舊檔會備份到 `/var/backups/dylan-s1-<主題>-<時間>/`。
3. 跑完貼輸出；小福（或管理員）用 `sudo dylan-admin doctor`＋公開冒煙（health 401、register/begin 200、talk/groups 401、admin 404）確認。
4. 更新主服務 `dylan-s1-non-ai-system` 會重啟約 1–2 秒（只有當下 in-flight 請求受影響；盡量避開真機測試高峰）。
   管理程式 `dylan-s1-account-admin` 可獨立重啟；管理網頁 HTML 每次讀檔，換檔不用重啟。
5. 回滾：把備份目錄舊檔覆蓋回去 → `systemctl daemon-reload` → 重啟對應 unit → doctor。
6. 遷移（`dylan_accounts`）原則是 additive、不刪欄位；新版本用 `migrate_accounts.py --apply`（正式只由窗口執行）。

---

## 8. 檔案位置總表

| 位置 | 內容 |
|---|---|
| `/opt/dylan-s1/non-ai/` | 主程式（server.py、account_api.py、talk*.py、s1_admin.py、account_admin.py、admin/、deploy/） |
| `/opt/dylan-s1/migration/datastore/accounts/` | `001..006.sql`、`migrate_accounts.py` |
| `/opt/dylan-s1/ingress/` | `split_gateway.py`、`split_gateway_https.py`（公開閘道） |
| `/etc/dylan-s1/non-ai.env` | 環境檔（root 0600；含 DB DSN，**不要 cat**） |
| `/etc/systemd/system/dylan-s1-*.service`／`.timer` | main／account-admin／gateway／ingress／backup 等 unit 與 timer |
| `/run/dylan-s1-account-admin/account-admin.sock` | 管理 Unix socket（root only） |
| `/usr/local/bin/dylan-admin` | 管理 CLI（root） |
| `/var/backups/dylan-s1-db/` | 每日 DB dump（留 14 份，root 0600） |
| `/var/lib/dylan-s1/backup-status.json` | 備份狀態（root 0600） |
| `/var/backups/dylan-s1-*/` | 各次部署的舊程式備份 |
| `/opt/dylan-s1/doc/S1_ADMIN_MANUAL.md` | 本說明書（部署後在 S1 也有一份） |
| `交接/S1_ACCOUNT_DEPLOY.md` | 首次部署／遷移 runbook（步驟細節） |
| `交接/NOW.md`、`交接/NOTICE.md` | 交接現況與最新公告 |

---

## 9. 版本快照／回復與告警（P2）

### 9.1 快照與 rollback

```bash
sudo dylan-admin snapshot "P2 上線前"     # 快照目前程式／ingress／dylan-s1 units／dylan-admin CLI
sudo dylan-admin releases                # 列快照（時間、檔數、大小、備註；留最新 10 份）
sudo dylan-admin rollback <快照名稱>      # 還原（會先自動快照 pre-rollback-*；重啟 4 個服務；跑 doctor）
```

- 快照放 `/opt/dylan-s1/releases/<時間>/`（root 0700；含 `manifest.json` 記錄每個檔 sha256）。
- `rollback` 完成會 `systemctl daemon-reload`、`try-restart` main／admin／gateway／ingress，然後 doctor；
  資料庫遷移不回溯（additive）。**動之前建議先 `sudo dylan-admin snapshot "before-<原因>"`**（rollback 自己也會先快照）。
- 第一次快照已於 2026-12-18 P2 上線時建立（`initial-p2` 之類名稱，看 `releases`）。

### 9.2 告警（OnFailure）

- 五個 unit（`dylan-s1-non-ai-system`、`dylan-s1-account-admin`、`dylan-s1-chat-tls-gateway`、`dylan-s1-ingress`、`dylan-s1-backup`）
  用 drop-in（`/etc/systemd/system/<unit>.d/alert.conf`）加 `OnFailure=dylan-s1-alert@%n.service`；service 失敗時跑
  `/opt/dylan-s1/non-ai/deploy/s1_alert.py <unit>`。
- 告警寫 `/var/lib/dylan-s1/alerts.jsonl`（root 0600：時間、unit、state、result、exit、訊息）＋ journal。
- 看最近告警：`sudo dylan-admin alerts [筆數]`。
- 要外送 webhook（Slack/Discord/generic，POST `{"text": "..."}`）：
  `sudo nano /etc/dylan-s1/alert.env` 加一行 `WEBHOOK=https://...`（root 0600），`dylan-s1-alert@` unit 會讀；
  沒設就只寫本機 log＋journal。webhook 失敗不會再觸發告警（避免迴圈）。
- 自行測試：`sudo /usr/bin/python3 /opt/dylan-s1/non-ai/deploy/s1_alert.py dylan-s1-selftest` 後 `sudo dylan-admin alerts`。

### 9.3 舊備份清理

- 每日備份成功後會順手清 `/var/backups/dylan-s1-*`（部署舊檔備份）：**保留最新至少 5 份**，其餘只有超過 **30 天**才刪；
  `/var/backups/dylan-s1-db`（DB dump）不在此列（由 dump 自己的 keep=14 管）。刪了什麼會記在 `backup-status.json` 的
  `pruned_deploy_backups`。
- 想調整：service 環境加 `DYLAN_BACKUP_PRUNE_DAYS`（天）／`DYLAN_BACKUP_KEEP`（dump 份數）。

## 10. 公開／管理端點速查

- 公開（HTTPS `https://chat.bluemagpie.app`，經 split gateway → S1）：
  `/v1/accounts/register/begin`、`/register`、`/login/begin`、`/login/verify`、`/redeem`、`/invites`、`/invites/accept`、
  `/devices`、`/devices/revoke`、`/claim/begin`、`/claim`、`/campaign/<uuid>`；聊天 `/v1/talk/*`；`/join`。
- 管理（只在 S1 本機 Unix socket）：`/v1/admin/settings`、`/people`、`/people/<id>`（disable／enable／revoke-devices）、
  `/devices`、`/devices/<id>/revoke`、`/invites`、`/invites/<id>/revoke`、`/campaigns`（建立／關閉）、`/audit`、`/audit/prune`。
- 管理摘要（S1 loopback 管理 listener）：`/internal/v1/admin/summary`（見 §2.3）。

如有不懂或異常：先跑 `sudo dylan-admin doctor`，把輸出（不要貼 env／DSN）交給小福或 S1 Codex。
