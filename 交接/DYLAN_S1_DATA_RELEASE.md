# S1 Redis 與 Kafka 正式候選

候選分支 `codex/s1-data-release` 合併已部署管理頁 `0622709` 與資料整合 `3002b15`。正式 `server.py`、`talk.py`、`talk_store.py`、`push.py`、`s1_admin.py`、`admin/index.html` 的檔案內容已比對基線。管理頁與 Mac AI 摘要處理保留。這輪只準備交付，正式服務仍運行舊版。Mac App 入口及假模型測試入口沿用現況。

## 唯讀預檢

- S1 正式單元為 `dylan-s1-non-ai-system.service`，執行帳號 `dylan-s1-service`，程式位於 `/opt/dylan-s1/non-ai`，環境檔 `/etc/dylan-s1/non-ai.env` 權限為 root 0600。
- S1 管理頁與本機免密碼摘要為 200、匿名授權摘要為 401。原 App 埠的 health 匿名為 401、管理摘要為 404。
- Kafka 單機 KRaft 原啟動配置為 `/etc/kafka/server.properties`。本輪最後複查，9092 與 9093 都已只聽 loopback，磁碟配置也已符合。較早取樣觀察到 1 條已建立連線且對端是本機。S1 現有 App 的可讀單元和程式未找到 Kafka 設定。取樣只能證明當時的連線，管理員仍需向可能使用 S1 Kafka 的設備確認，再在維護窗口重查。
- PostgreSQL 18、Redis、Kafka 都 active，系統 Python 具有 psycopg、redis、confluent-kafka。Redis 本機端點有認證要求。

## 維護窗口與管理員指令

管理員在 S1 終端執行。先讀過本文件和候選程式，確認遠端 Kafka 客戶端已排除，再備份。指令中的 `candidate` 路徑必須指向本次 release checkout 並固定在已審閱的 commit。各段出錯即停，按下方回復。

```bash
sudo -i
set -euo pipefail
umask 077
candidate=/home/mos886/.codex/worktrees/s1-data-integration/voice-Card
app=/opt/dylan-s1/non-ai
envfile=/etc/dylan-s1/non-ai.env
backup=$(mktemp -d /var/backups/dylan-s1-data.XXXXXXXX)
printf 'Backup path %s\n' "$backup"
ss -Htn state established '( sport = :9092 or sport = :9093 )'
cp -a /etc/kafka/server.properties "$backup/kafka.properties"
cp -a "$envfile" "$backup/non-ai.env"
install -d -m 0700 "$backup/app"
for file in server.py talk.py talk_store.py; do
    cp -a "$app/$file" "$backup/app/"
done
for file in talk_presence.py talk_outbox.py; do
    test ! -e "$app/$file"
done
test "$(sha256sum "$app/server.py" | cut -d' ' -f1)" = dc589ddde60ad4c6f89c752033e825c8b2f7d5841b59447cff82ae25b2b7eb86
```

### Kafka

先完成上述備份。只改已檢查的三個 endpoint 設定，保留既有 KRaft 與資料目錄。若 quorum 顯示非預期節點或 leader 無法建立，停止並回復原設定。是否需重新配置既有 voter 端點，要由管理員依實際 quorum 狀態判斷，避免重建叢集。

```bash
python3 "$candidate/local-ai/deploy/s1_kafka_loopback.py" "$backup/kafka.properties" > "$backup/kafka.loopback"
if ! cmp -s "$backup/kafka.properties" "$backup/kafka.loopback"; then
    cmp -s "$backup/kafka.properties" /etc/kafka/server.properties
    cp -a "$backup/kafka.properties" /etc/kafka/.server.properties.s1-new
    cat "$backup/kafka.loopback" > /etc/kafka/.server.properties.s1-new
    mv -T /etc/kafka/.server.properties.s1-new /etc/kafka/server.properties
    systemctl restart kafka.service
fi
ss -Hltn '( sport = :9092 or sport = :9093 )'
/opt/kafka/bin/kafka-metadata-quorum.sh --bootstrap-server 127.0.0.1:9092 describe --status
/opt/kafka/bin/kafka-topics.sh --bootstrap-server 127.0.0.1:9092 --list
```

確認兩個埠都只聽 loopback 且原單節點 quorum 健康後，建立專用 topic。預期新 topic 只有一個 partition、一份 replica，保留七天。若同名 topic 已存在，先查來源與資料再繼續。

```bash
topic=dylan-s1-chat-push-v1
/opt/kafka/bin/kafka-topics.sh --bootstrap-server 127.0.0.1:9092 --create \
    --topic "$topic" --partitions 1 --replication-factor 1 --config retention.ms=604800000
/opt/kafka/bin/kafka-topics.sh --bootstrap-server 127.0.0.1:9092 --describe --topic "$topic"
```

### PostgreSQL

先在管理員終端用正式服務帳號執行唯讀預檢，輸出 DB、schema、角色與遷移版本。指令透過 systemd 讀取既有環境檔，無需開啟檔案或抄錄 DSN。

```bash
install -d -o root -g root -m 0755 /run/dylan-s1-data-release
install -o root -g root -m 0644 "$candidate/local-ai/deploy/check_s1_outbox_pg.py" \
    /run/dylan-s1-data-release/check_s1_outbox_pg.py
systemd-run --quiet --collect --wait --pipe \
    -p User=dylan-s1-service -p "EnvironmentFile=$envfile" \
    /usr/bin/python3 /run/dylan-s1-data-release/check_s1_outbox_pg.py
```

預期遷移版本為 2、應用角色具有 schema CREATE 權限。確認系統 postgres 帳號能經既有本機 socket 備份。如果原 DSN 指定非預設 socket/port，備份與 psql 加入其本機連線參數。以下提示只輸入唯讀預檢印出的名稱。

```bash
read -r -p 'Existing app database: ' db
read -r -p 'Existing app schema: ' schema
read -r -p 'Existing app PostgreSQL role: ' app_role
test -n "$db" && test -n "$schema" && test -n "$app_role"
sudo -u postgres pg_dump --format=custom --dbname="$db" > "$backup/app-postgres.dump"
pg_restore --list "$backup/app-postgres.dump" > "$backup/app-postgres.contents"
rg 'TABLE .*talk_schema_migrations|TABLE .*talk_group_messages' "$backup/app-postgres.contents"
sudo -u postgres psql --no-psqlrc --single-transaction --set=ON_ERROR_STOP=1 \
    --dbname="$db" -v schema="$schema" -v app_role="$app_role" \
    -f - < <(
        printf '%s\n' 'SET LOCAL ROLE :"app_role";' 'SET LOCAL search_path TO :"schema";'
        printf '%s\n' 'SELECT 1 / count(*) FROM talk_schema_migrations WHERE version = 2;'
        cat "$candidate/local-ai/datastore/migrations/003_talk_push_outbox.sql"
    )
sudo -u postgres psql --no-psqlrc --set=ON_ERROR_STOP=1 --dbname="$db" \
    -v schema="$schema" -v app_role="$app_role" <<'SQL'
SET ROLE :"app_role";
SET search_path TO :"schema";
SELECT max(version) FROM talk_schema_migrations;
SELECT count(*) FROM talk_push_outbox;
SQL
```

預期輸出版本 3、outbox 筆數 0。應用程式使用原本的關聯式 DSN，003 只新增 outbox 與遷移記錄。備份含正式資料，保留於 root 私有目錄。

### 正式候選與選用設定

先在私有終端以 `sudoedit /etc/dylan-s1/non-ai.env` 準備環境檔。保留現有設定，設定下列三個鍵各一次。Redis URL 使用既有 Redis 管理方式取得的應用認證，格式為 `redis://使用者:經 URL 編碼的密碼@127.0.0.1:6379/0`，若使用預設 Redis 使用者則留空使用者名稱。把值填進檔案，避免放在命令列或聊天。Kafka 及 topic 值如下。

```ini
DYLAN_TALK_REDIS_URL=redis://<由管理員在本機填寫>@127.0.0.1:6379/0
DYLAN_TALK_KAFKA=127.0.0.1:9092
DYLAN_TALK_KAFKA_TOPIC=dylan-s1-chat-push-v1
```

透過臨時 systemd unit 用正式服務相同身份檢查 Redis，不列出 URL 或例外內容。成功後才部署五個整合檔案。現行管理檔與 unit 無需更新。

```bash
chown root:root "$envfile"
chmod 0600 "$envfile"
systemd-run --quiet --collect --wait --pipe \
    -p User=dylan-s1-service -p "EnvironmentFile=$envfile" \
    /usr/bin/python3 -c 'import os,sys,redis; url=os.getenv("DYLAN_TALK_REDIS_URL"); exec("try:\n assert url and redis.Redis.from_url(url, socket_connect_timeout=2).ping()\nexcept Exception:\n sys.exit(1)")'
for file in talk_presence.py talk_outbox.py talk_store.py talk.py server.py; do
    install -o root -g root -m 0644 "$candidate/local-ai/$file" "$app/.$file.s1-new"
    mv -T "$app/.$file.s1-new" "$app/$file"
done
systemctl restart dylan-s1-non-ai-system.service
systemctl is-active dylan-s1-non-ai-system.service
curl --fail --silent --show-error --output /dev/null http://127.0.0.1:48770/
curl --fail --silent --show-error --output /dev/null http://127.0.0.1:48770/internal/v1/admin/local-summary
```

Mac 以原 App 入口和既有受限管理通道驗證。先確認授權摘要 200、匿名摘要 401、公開 App 埠的管理路徑 404，原配對及聊天可讀。再用已核准的兩個測試身分確認在線、送一則普通測試聊天、接收者實收一次，以及對應 outbox 有 `published_at` 與 `completed_at`。只在隔離環境演練停 Kafka 與重播。正式功能驗收無需停 broker 或做壓測。

### 回復與保留

保留上述 root shell 的 `backup` 路徑。先回復原 env 及程式並重啟，避免既有聊天走兩個推播流程。新增模組可留供復查。003 和 topic 保留，停用期間需單獨記錄與處理先前已排隊的通知。只有 Kafka 設定有問題才回復 Kafka 配置。一般回復不還原整庫，以保留備份之後寫入的聊天。

```bash
cp -a "$backup/non-ai.env" /etc/dylan-s1/.non-ai.env.s1-restore
mv -T /etc/dylan-s1/.non-ai.env.s1-restore "$envfile"
for file in talk_store.py talk.py server.py; do
    cp -a "$backup/app/$file" "$app/.$file.s1-restore"
    mv -T "$app/.$file.s1-restore" "$app/$file"
done
systemctl restart dylan-s1-non-ai-system.service
systemctl is-active dylan-s1-non-ai-system.service
```

若須回復 Kafka，執行下列獨立步驟，再核對原本監聽、quorum 與 metadata。

```bash
cp -a "$backup/kafka.properties" /etc/kafka/.server.properties.s1-restore
mv -T /etc/kafka/.server.properties.s1-restore /etc/kafka/server.properties
systemctl restart kafka.service
systemctl is-active kafka.service
```

Kafka 重播以完成標記去重。若供應商剛接受推播，程序卻在 PostgreSQL 寫下完成標記前中斷，該通知可能重送。上線初期保留已完成 outbox 14 天，涵蓋 topic 的七天重播窗口。每日用已驗證的 app schema 查三類筆數：尚未發布、已發布尚未完成、已完成；超過 `expires_at` 的未完成列先查原因。只以小批次清除已完成超過 14 天的列，保留其餘列供恢復；接續批次直到影響列數低於 1000。

```sql
WITH old AS (
    SELECT id FROM talk_push_outbox
    WHERE completed_at < now() - interval '14 days'
    ORDER BY completed_at
    LIMIT 1000
    FOR UPDATE SKIP LOCKED
)
DELETE FROM talk_push_outbox
USING old
WHERE talk_push_outbox.id = old.id;
```
