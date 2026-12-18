# S1 帳號服務＋本機管理程式 部署 Runbook（2026-12-18，小福）

範圍：把 V2 帳號服務（`account_api.py`）、聊天身分整合（`talk.py` `account_lookup`／`contact_active`）、
本機管理程式（`account_admin.py`，Unix socket）與帳號資料層遷移（`dylan_accounts` 001→002→003）
部署到 S1 正式服務。分支：`hermes/chat-e2e`（＝`origin/main2`＋S1 資料層 `codex/s1-account-data`＋帳號／管理）。

前置（不變）：正式服務是 `dylan-s1-non-ai-system.service`（`/opt/dylan-s1/non-ai`、`dylan-s1-service`、
`/etc/dylan-s1/non-ai.env` root 0600）。管理員指令在 S1 終端執行；env 內容不貼出、不進 repo。

## 0. 預檢（唯讀）

```bash
# 既有資料層預檢（唯讀；check_s1_accounts_pg.py 已改成跟着 search_path 的 schema，不硬寫 public）
systemd-run --quiet --collect --wait --pipe -p User=dylan-s1-service -p EnvironmentFile=/etc/dylan-s1/non-ai.env \
  /usr/bin/python3 /opt/dylan-s1/non-ai/deploy/check_s1_accounts_pg.py

# 帳號遷移狀態（唯讀；--strict 有缺 → exit 1）
systemd-run --quiet --collect --wait --pipe -p User=dylan-s1-service -p EnvironmentFile=/etc/dylan-s1/non-ai.env \
  /usr/bin/python3 /opt/dylan-s1/migration/datastore/accounts/migrate_accounts.py --check --strict
```

預期：`Verified: chat schema <目前 search_path 的 schema，正式是 talk_cutover_…> at 003, contact profiles and push outbox.`
（正式 DSN 的 search_path 是 `talk_cutover_20261210_053815`，不是 public；所有帳號 SQL 用相對名稱）；
`migrate_accounts --check --strict` 回 0（已最新）或列出待套用。
注意：舊 `check_s1_outbox_pg.py` 是 003 之前（期待 migration 2）的歷史腳本，正式已在 3 → 不要拿它當預檢。

## 1. 備份

照 `交接/DYLAN_S1_DATA_RELEASE.md` 既有備份步驟（`pg_dump` 到 root-only 備份目錄）＋記錄還原驗證：
另外在一次性叢集還原一次確認可讀。不放棄既有 `talk_schema_migrations`、`talk_*`、`dylan_accounts` 任何資料。

## 2. 套遷移（issue 維持停發）

```bash
# 先確認 settings.issuing 是 false（新安裝預設 false）：
# migrate_accounts --apply 只補缺少的版本；每步單一交易；不刪欄位、不動聊天資料。
systemd-run --quiet --collect --wait --pipe -p User=dylan-s1-service -p EnvironmentFile=/etc/dylan-s1/non-ai.env \
  /usr/bin/python3 /opt/dylan-s1/migration/datastore/accounts/migrate_accounts.py --apply
```

預期輸出 `applied: 002_accounts_age, 003_accounts_admin, 004_accounts_campaigns, 005_accounts_audit_device, 006_accounts_legacy_revoke`（或含 001_accounts）→ `pending: none`。
順序固定：talk 002→003（既有）→ `001_accounts` → `002_accounts_age` → `003_accounts_admin` → `004_accounts_campaigns` → `005_accounts_audit_device` → `006_accounts_legacy_revoke`。
版本記在 `dylan_accounts.schema_migrations`（舊安裝沒有這張表時，`--apply` 依欄位推斷補記錄、不重跑 SQL）。
`003_accounts_admin` 欄位：`settings.invite_ttl_sec`、`settings.device_limit`、`audit.actor/target/result`；
`004_accounts_campaigns` 欄位：`campaigns.created_at`、`people.campaign_id`（招募歸因，只計數不回個資）；
`005_accounts_audit_device` 欄位：`settings.audit_retention_days`、`devices.platform/name/last_used_at`；
`006_accounts_legacy_revoke` 欄位：`people.legacy_revoked_at`（撤銷全部裝置時同時永久停用舊 X-Contact-Token）。

## 3. 部署程式檔並重啟主服務

安裝到 `/opt/dylan-s1/non-ai/`（以 `hermes/chat-e2e` 版為準）：
`server.py`、`account_api.py`、`talk.py`、`talk_store.py`、`talk_presence.py`、`talk_outbox.py`、
`push.py`、`pairing.py`、`jobs.py`、`usage.py`、`fetchurl.py`、`stun.py`、`identity_adapter.py`、
`s1_admin.py`、`admin/index.html`、`account_admin.py`；另
`deploy/check_s1_accounts_pg.py`、`deploy/dylan-s1-account-admin.service.example`；
遷移檔放 `/opt/dylan-s1/migration/datastore/accounts/`（`001…006.sql`＋`migrate_accounts.py`）。

環境檔（`/etc/dylan-s1/non-ai.env`）：不需要新增變數——
`account_api.from_env()`／`account_admin._dsn_from_env()` 會依序讀 `DYLAN_ACCOUNT_PG_URL` → `DYLAN_TALK_PG`
→ `PG_USER/PG_DB/PG_PASSWORD`；正式 S1 已有 `DYLAN_TALK_PG`（＋`DYLAN_TALK_PG_RELATIONAL=1`）。

```bash
systemctl restart dylan-s1-non-ai-system.service
```

## 3b. 公開閘道路由（split gateway：/v1/accounts/ → S1）

公開 HTTPS 由 nginx → `dylan-s1-chat-tls-gateway.service`（`/opt/dylan-s1/ingress/split_gateway_https.py`）
與 LAN `dylan-s1-ingress.service`（`split_gateway.py`）分流；舊白名單沒有 `/v1/accounts/` → 公開
`/v1/accounts/*` 會 404。更新 `split_gateway.py`（S1_PREFIXES 加 `/v1/accounts/`）到兩個檔案並重啟兩個閘道：

```bash
# 部署包：/mnt/ssd/VoiceCall/stage/s1-gateway-accounts/install.sh（會備份舊檔、重啟、冒煙）
sudo bash /mnt/ssd/VoiceCall/stage/s1-gateway-accounts/install.sh
```

驗收：公開 `POST /v1/accounts/register/begin` → 503（停發中）；`GET /v1/admin/settings` → 404（管理端不經公開閘道）；
`/v1/talk/groups` 401、`/join` 200 不變。

## 4. 管理程式（Unix socket，獨立 unit）

```bash
install -m 0644 /opt/dylan-s1/non-ai/deploy/dylan-s1-account-admin.service.example \
  /etc/systemd/system/dylan-s1-account-admin.service
systemctl daemon-reload
systemctl enable --now dylan-s1-account-admin.service
systemctl is-active dylan-s1-account-admin.service
stat -c '%a %U %n' /run/dylan-s1-account-admin /run/dylan-s1-account-admin/account-admin.sock   # 0700 / 0600
```

- 只有 root（或 `DYLAN_ACCOUNT_ADMIN_ALLOW_UIDS` 白名單 UID）連得上；公開 HTTP 沒有 `/v1/admin/*`。
- 操作範例（root）：
  `curl --unix-socket /run/dylan-s1-account-admin/account-admin.sock http://localhost/v1/admin/settings`
  `curl --unix-socket … -X POST -d '{"issuing":true}' -H 'Content-Type: application/json' http://localhost/v1/admin/settings`
- 管理程式會把操作寫進 `dylan_accounts.audit`（actor＝本機使用者、target、result；不含憑證）。
- 管理頁（HTML）：`GET /`（需經本機 Unix socket 轉送，例：`socat TCP-LISTEN:8888,fork UNIX-CONNECT:/run/dylan-s1-account-admin/account-admin.sock` 後只在本機開 `http://127.0.0.1:8888/`；或 SSH `-L 8888:/run/…/account-admin.sock` 不支援雙向時用 socat）。頁面用同一組 /v1/admin/* API。
- 管理 API 另有：`POST /v1/admin/audit/prune`（依 settings.audit_retention_days 清舊 audit）、
  裝置清單回 platform／name／last_used（用戶端可在 register／claim／login/verify／redeem body 加
  `device: {"platform":"android","name":"Fold5"}`；未帶則空）。
- 速率限制：register／login／invite／claim 除來源 IP 外，另看 `X-Dylan-Install-ID`（8–64 字元
  [A-Za-z0-9._:-]；沒帶或格式錯就只用 IP；install id 不是身分憑證）。

## 4b. 管理面 P0（admin socket 只 root＋Restart＋每日備份驗證＋dylan-admin CLI／doctor）

部署包 `/mnt/ssd/VoiceCall/stage/s1-admin-ops/install.sh`（root；**不重啟主服務**，只重啟 admin unit）：

- `account_admin.py` 預設 `allowed_uids = {0}`：管理 socket 只有 root 能連（服務帳號 `dylan-s1-service`
  不再自動有管理權；要加白名單用 `DYLAN_ACCOUNT_ADMIN_ALLOW_UIDS=uid1,uid2`）。安裝時會驗證：
  root→200、`runuser -u dylan-s1-service -- curl --unix-socket …` → 403。
- `dylan-s1-account-admin.service` 加 `Restart=on-failure`／`RestartSec=3`。
- 每日備份：`dylan-s1-backup.timer`（04:30±10m，Persistent）→ `deploy/s1_backup.py`：
  `pg_dump --format=custom` → `/var/backups/dylan-s1-db/dylan-<時間>.dump`（留 14 份）→ 用 postgres 帳號還原到
  臨時 DB 驗證（talk_contact_profiles、dylan_accounts.people 計數）→ 寫
  `/var/lib/dylan-s1/backup-status.json`（s1_admin 摘要頁「備份」看得到）。DSN 只放 pg_dump 的環境變數，不放命令列。
- `/usr/local/bin/dylan-admin`（root CLI）：`status`／`doctor`／`people`／`person`／`disable|enable`／
  `devices`／`revoke-device`／`revoke-all`／`invites`／`revoke-invite`／`campaigns`／`campaign-new`／
  `campaign-close`／`settings [key=值 --yes]`／`issuing on|off`／`audit`／`prune`。
  `doctor` 檢查：4 個 unit active、socket 0600、admin API、遷移版本（talk v3＋accounts v6）、env 檔權限、
  最近備份狀態/新鮮度（>36h WARN）、24h Traceback、磁碟剩餘；FAIL 退出碼 2。

## 4c. 管理面 P2（告警／release 快照＋rollback／舊備份清理）

部署包 `/mnt/ssd/VoiceCall/stage/s1-p2-ops/install.sh`（root；**不重啟 main／admin／閘道**，只 daemon-reload drop-in）：

- OnFailure 告警：5 個 unit 各加 drop-in `/etc/systemd/system/<unit>.d/alert.conf`
  （`OnFailure=dylan-s1-alert@%n`）；service 失敗時跑 `deploy/s1_alert.py` → 寫 `/var/lib/dylan-s1/alerts.jsonl`
  （root 0600）＋ journal；可選 `/etc/dylan-s1/alert.env` 的 `WEBHOOK=` 外送（POST `{"text": ...}`）。看：`sudo dylan-admin alerts`。
- 版本快照：`sudo dylan-admin snapshot "備註"`（存 `/opt/dylan-s1/releases/<UTC時間>/`：non-ai、ingress、
  dylan-s1-*.service/.timer 與 .d drop-in、/usr/local/bin/dylan-admin；含 manifest.json sha256；留最新 10 份）；
  `dylan-admin releases` 列；`dylan-admin rollback <名稱>` 還原＋重啟 4 個服務＋doctor（會先自動快照 pre-rollback-*）。
- 舊部署備份清理：`s1_backup.py` 成功後清 `/var/backups/dylan-s1-*`（不含 `dylan-s1-db`）：保留最新至少 5 份，
  其餘 >30 天才刪；刪除清單記在 `backup-status.json` 的 `pruned_deploy_backups`。
- 手冊：`交接/S1_ADMIN_MANUAL.md` §9。

## 5. 冒煙（issuing 還是 false）

```bash
curl -s -o /dev/null -w '%{http_code}\n' https://chat.bluemagpie.app/v1/health          # 401
curl -s -o /dev/null -w '%{http_code}\n' -X POST https://chat.bluemagpie.app/v1/accounts/register/begin  # 503（停發中）
curl -s -o /dev/null -w '%{http_code}\n' https://chat.bluemagpie.app/v1/talk/groups    # 401（沒帶憑證）
journalctl -u dylan-s1-non-ai-system.service -n 50 | grep -E 'listening|stun'
```

## 6. 開啟新註冊／登入（issuing=true）

```bash
curl --unix-socket /run/dylan-s1-account-admin/account-admin.sock \
  -X POST -H 'Content-Type: application/json' -d '{"issuing":true}' http://localhost/v1/admin/settings
curl -s -o /dev/null -w '%{http_code}\n' -X POST https://chat.bluemagpie.app/v1/accounts/register/begin  # 200 + challenge
```

之後由哈哈／Mac 用真機完成：註冊 ceremony→好友邀請→雙向聊天→舊帳號認領（Passkey＋年齡確認）→多裝置登入／撤銷。
招募：管理端 `POST /v1/admin/campaigns {"label":…}` 建招募（回傳 id＝招募連結代碼，可重複分享）；
`GET /v1/admin/campaigns` 見去識別統計（joins／by_age）；App 註冊 body 可選 `campaign: <uuid>`（未知／關閉不擋註冊）；
公開查詢 `GET /v1/accounts/campaign/<uuid>` 回 `{id,label,open}`（無統計、無人員資料）。

## 7. 回復（rollback）

1. `POST /v1/admin/settings {"issuing": false}` 停發（登入也停，不再發憑證）。
2. `systemctl disable --now dylan-s1-account-admin.service`（管理通道可先停）。
3. 還原 `/opt/dylan-s1/non-ai/server.py`、`talk.py`、`account_api.py` 等程式檔備份，`systemctl restart dylan-s1-non-ai-system.service`。
4. DB 遷移是 additive（只加 schema／表／欄位）：程式舊版可直接跑、不用降回；只有整庫損壞才用第 1 步備份整庫還原。
5. 驗收：health 401、舊聊天可用、管理摘要 200/401 不變；記一筆 NOW.md。

## 8. 已知限制／注意

- 舊聊天憑證 `X-Contact-Token` 是整個 contact 一把（策略 2026-12-18 定案）：
  `admin disable` 立即全斷（`talk.contact_active`，恢復後可用）；「撤銷全部裝置」永久停用舊 token
  （設 `people.legacy_revoked_at`、`talk.legacy_active`，舊 App 需重新用 Passkey 登入取得新裝置憑證）；
  撤銷「單台」新裝置無法分辨舊 token 是哪台裝置，所以不影響舊 token。
- 管理摘要（s1_admin loopback）新增 `accounts` 區塊：只回總數（people／disabled／issuing）、無 PII。
- 正式是 NON_AI 模式；`chat_e2e_test.py` 已加 `DYLAN_E2E_NON_AI=1` 跑同一套流程（本機演練通過）。
- 聊天層在記憶體有聯絡人快照：好友寫入（帳號服務）後靠 `TALK.reload_contacts()`；目前部署是單程序
  （server.py 內同時有 ACCOUNT 與 TALK），不要拆成兩個程序共用 DB 寫入。
- 版本表：`dylan_accounts.schema_migrations`（v1/v2/v3）；預檢腳本相容舊安裝（欄位推斷）。

## 9. 隔離演練紀錄（本機，未碰正式）

- `python3 account_api_test.py` 52 OK、`account_admin_test.py` 10 OK、`account_migrate_test.py` 4 OK、
  `talk_test.py` 49 OK、`chat_e2e_test.py`（full 模式）全過、`DYLAN_E2E_NON_AI=1 python3 chat_e2e_test.py`
  （非 AI 模式）全過、既有 10 套全過。
- 一次性 PG 叢集：talk 002→003→001_accounts→002_accounts_age→003_accounts_admin 全鏈套用、版本記錄、
  重複 --apply 不重跑、舊安裝無版本表可自動補記錄、半套欄位拒絕。
