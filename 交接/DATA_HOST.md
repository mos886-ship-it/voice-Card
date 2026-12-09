# 新主機 dylan-s1：前線＋資料層（PostgreSQL＋Redis＋Kafka）

更新：2026-12-09 22:58（Claude，在 dylan-s1 上寫）。**使用者指定：資料層重寫交給 Codex 做。**

> **給 Codex：** 這份是新主機與架構改變的交接。讀完先看最後的「下一步」。不寫進 repo：密碼、對外 IP、存取碼。

---

## 1. 架構決定（使用者 2026-12-09）

| 機器 | 角色（新） | 原本 |
|---|---|---|
| **dylan-s1**（Linux，區網 192.168.0.25） | **第一線通訊服務**（talk 中繼、配對、佇列、推播、STUN）＋**資料層**（PostgreSQL 訊息資料庫、Redis 在線狀態快取、Kafka 訊息佇列） | 無（新加入） |
| Mac mini（192.168.0.23） | **只做 AI 推論節點**（FunASR、Breeze、Qwen MLX、台語 12B、客語），透過區網給 dylan-s1 呼叫 | 全部服務（正式主機） |
| Windows（`D:\AI_RUN\voiceAI*`） | 開發基準，不變 | 同左 |
| VPS（diasilx.de） | 只放 bluemagpie.app 網站，不變 | 同左 |

**目前正式主機仍是 Mac mini。** 路由器（48765、UDP 3478）還指向 Mac。切換要等資料層重寫驗證完，而且每一步都要使用者同意（見第 5 節）。

---

## 2. dylan-s1 硬體與環境

| 項目 | 值 |
|---|---|
| 系統 | Ubuntu 26.04.1 LTS（MATE 桌面），主機名稱 `dylan-s1` |
| CPU | Intel Xeon E3-1220 v6，4 核 4 緒，AVX2，**沒有獨立顯卡**（ASPEED 內顯） |
| 記憶體 | 32 GB（系統可用約 30 GB）＋ 8 GB swap |
| 硬碟 | NVMe 477 GB（`/` 只分配 100 GB LVM，其餘在 VG 未分配）；Intel 企業級 SSD 447 GB 在 `/mnt/ssd`；Seagate 企業級 HDD 1 TB 在 `/mnt/hdd` |
| 網路 | 有線 eno3，區網 192.168.0.25 |
| 工具 | Python 3.14（沒有 pip／venv）、git、ffmpeg、curl、openssl、gcc |
| 權限 | 使用者帳號 `mos886`，sudo 要密碼 → **需要 sudo 的指令列給使用者自己執行** |

### 不能在這台跑的
MLX 相關全部不行（Apple 晶片限定）：Qwen MLX、Breeze（mlx_whisper）、Taiwan Tongues。所以 AI 留在 Mac。
torch 2.8（requirements.txt 固定版本）沒有 Python 3.14 的 wheel；這台若要跑 FunASR 要另裝 Python 3.12／3.13（目前決定不在這台跑模型）。

---

## 3. 目前在 dylan-s1 跑的東西

### 3a. 假模型測試主機（基準對照用，使用者要求保留）
- `local-ai/fake_host.py`（真的 server.py，模型換假的），用系統 Python 3.14 直接跑，不用裝套件。
- TCP 8765、UDP 3478（STUN），聽所有介面、只在區網。沒有設開機啟動。
- 資料與主存取碼：`/mnt/ssd/VoiceCall/host-data/`（權限 700；`config.json`、`fake_host.log`、`pid`）。
- 停止：`kill $(cat /mnt/ssd/VoiceCall/host-data/pid)`
- 驗證過：`/v1/health` 從區網回 401（沒帶存取碼）、帶存取碼回 ready＋admin；`/v1/talk/stats` 正常。
- 這台用系統 Python 跑過的測試**全過**：`talk_test`、`jobs_test`、`push_test`、`stun_test`、`fetchurl_test`、`admin_http_test`、`load_test_test`、`memory_probe_test`。

### 3b. 資料層三套（**已安裝、已驗證**，2026-12-09 22:56）
腳本：`local-ai/datastore/datastore_setup.sh`（這台的工作副本在 `/mnt/ssd/VoiceCall/setup/`，執行紀錄 `datastore_setup.log`）。可重跑，已裝好的會略過。
第一次執行遇到兩個 initdb 問題，已修進腳本：地區設定（改固定 C.UTF-8）、`/mnt/ssd/postgresql/18` 被建成 root 擁有（改成整個 chown 給 postgres）。

驗證結果：`postgresql@18-main`、`redis-server`、`kafka` 都 active；PostgreSQL 18.7 用 dylan 帳號從 127.0.0.1 登入成功、shared_buffers 8GB；Redis PONG、maxmemory 4294967296、dir /mnt/ssd/redis；Kafka 4.4 可連（目前沒有 topic）。裝完全機約用 6 GB 記憶體。

| 服務 | 版本 | 資料位置 | 記憶體 | 埠 |
|---|---|---|---|---|
| PostgreSQL | 18（Ubuntu 套件） | `/mnt/ssd/postgresql/18/main` | shared_buffers 8GB，effective_cache_size 16GB | 127.0.0.1:5432 |
| Redis | 8（Ubuntu 套件） | `/mnt/ssd/redis`（AOF everysec） | maxmemory 4gb，volatile-lru | 127.0.0.1:6379 |
| Kafka | 4.4.0（Apache 官方檔，核對 SHA-512），KRaft 單機，無 ZooKeeper | `/opt/kafka`，日誌 `/mnt/hdd/kafka-logs` | JVM -Xms2G -Xmx2G | 127.0.0.1:9092（broker）、9093（controller） |
| Java | OpenJDK 21 headless | — | — | — |

- **三套都只聽 127.0.0.1**：前線程式也在這台，不用開對外埠、不改防火牆。之後如果前線要分到別台，再改 listen 並用 ufw 只放行那台。
- PostgreSQL：資料庫 `dylan`、帳號 `dylan`。Redis 有 requirepass。Kafka 只聽本機，沒有加認證。
- 密碼自動產生，存在 `~/.config/dylan-datastore/secrets.env`（權限 600，欄位 `PG_USER`、`PG_DB`、`PG_PASSWORD`、`REDIS_PASSWORD`、`KAFKA_BOOTSTRAP`）。**不要印出、不要進 repo。**
- 開機自動啟動：`postgresql@18-main`、`redis-server`、`kafka`（systemd）。
- Kafka 設 `auto.create.topics.enable=false`：topic 要由程式或部署腳本明確建立。

驗證（執行完後）：
```bash
systemctl is-active postgresql@18-main redis-server kafka
```
```bash
ss -tlnp | grep -E ':(5432|6379|9092|9093) '
```

---

## 3c. 還沒裝：Python 連線套件
系統 Python 3.14 還沒有 PostgreSQL／Redis／Kafka 的連線程式庫。已請使用者執行（要 sudo，使用者自己打）：
```bash
sudo apt install -y python3-psycopg python3-redis python3-confluent-kafka
```
確認：`python3 -c "import psycopg, redis, confluent_kafka"`。用 Ubuntu 套件，不用建 venv（服務程式也用系統 Python 跑）。

### 程式怎麼拿連線資訊
- 秘密檔：`~/.config/dylan-datastore/secrets.env`（mos886，權限 600）。欄位：`PG_USER`、`PG_DB`、`PG_PASSWORD`、`PG_URL_HOST`、`REDIS_PASSWORD`、`KAFKA_BOOTSTRAP`。**不要印出、不要複製進 repo 或交接文件。**
- 用法：`set -a; . ~/.config/dylan-datastore/secrets.env; set +a`，再讓程式讀環境變數（PostgreSQL 可以用 `PGPASSWORD`）。之後做 systemd 服務時用 `EnvironmentFile=` 指向這個檔。
- 測試用的資料庫：在 `dylan` 資料庫裡另開 schema（例如 `talk_test`）或測完 DROP，不要碰之後的正式表。

## 4. 資料層重寫計畫（talk.py）

### 現在資料存在哪
| 資料 | 現在 | 改到 |
|---|---|---|
| 聯絡人、好友、頭貼、個人資料 | `talk_contacts` JSON 檔＋頭貼檔 | PostgreSQL |
| 群組、群組訊息（7 天、每群 2000 則）、已讀、表情回應 | `talk_groups.json` 一個檔 | PostgreSQL |
| 照片中繼密文（DP1，48 小時，收到就刪） | `talk_relay/` 資料夾 | 先留檔案（放 /mnt/ssd），metadata 進 PostgreSQL |
| 上線狀態（90 秒）、來電響鈴、通話信令、限流 | 只在記憶體 | Redis（TTL） |
| 長輪詢叫醒（`threading.Condition`） | 同一程序內 | Redis pub/sub（前線才能多台） |
| 寫入訊息流程 | 直接寫檔 | Kafka（前線發佈 → 這台消費寫進 PostgreSQL；推播也從這裡接） |
| 用量（`usage.py`） | SQLite | PostgreSQL（較後） |
| 配對裝置（`config.json` 的 devices）、工作佇列（`jobs/`） | JSON | 先不動 |

`talk.py` 約 1700 行、97 個函式，全部資料在一個 `Rooms` 物件裡、一把鎖保護。

### 存檔的接縫（已確認）
talk.py 存檔只經過四個地方：`Rooms._load()`／`_save()`（聯絡人）、`_load_groups()`／`_save_groups()`（群組），加上 `admin_stats()` 讀 talk_groups.json 的大小。`Rooms.__init__` 最後呼叫 `_load()`、`_load_groups()`、`_load_relay()`。server.py 第 956 行建立 `talk.Rooms(contacts_path=...)`。頭貼（`talk_avatars/`）和照片中繼（`talk_relay/`）是另外的檔案。

**草稿可參考**：`local-ai/talk_store.py`（Claude 寫到一半交出來的，**沒接進 talk.py、沒測過**）：`JsonStore`（照原本 JSON 檔）、`PgStore`（每筆聯絡人／群組一列 JSONB，存檔時只寫有變的列）、`from_env()`（有 `DYLAN_TALK_PG` 就用 PostgreSQL）、`import_json()`（把 Mac 的 JSON 搬進 PostgreSQL）。要用就接，不合適就改或丟掉。

### 測試方式
- 每一階段 `python3 talk_test.py` 45 項全過（JSON 模式，行為不變）。
- 加一組同樣的測試跑 PostgreSQL 模式（`DYLAN_TALK_PG` 有設才跑，沒設就 skip，Windows／Mac 不受影響）；重開 Rooms 後資料要一樣（照 talk_test 裡 r2 = Rooms(...) 那些重載測試）。
- 其他主機測試也要過：`jobs_test`、`admin_http_test`、`push_test`、`stun_test`、`fetchurl_test`（dylan-s1 系統 Python 都能直接跑）。
- 整合：`fake_host.py` 加上 `DYLAN_TALK_PG`，用 load_test.py 的 call 模式打一輪。

### 分階段（每階段都要 `talk_test.py` 45 項全過，行為不變）
1. **儲存介面**：把 `Rooms` 的讀寫抽成介面（`JsonStore` 照舊、`PgStore` 新增），預設仍是 JSON。測試對兩種都跑。
2. **PostgreSQL**：schema（contacts、friendships、groups、group_members、group_messages、reactions、reads、relay_meta）、migration、從現有 JSON 匯入的工具（Mac 的正式資料之後用它搬）。
3. **Redis**：在線狀態、響鈴、信令、限流改用 Redis TTL；長輪詢改 pub/sub。
4. **Kafka**：訊息寫入走 topic（例如 `talk.group-messages`），消費者寫 PostgreSQL；確認順序與重送不會重複（以訊息 id 去重）。
5. **前線改成多程序安全**，再談切換。

Python 套件（之後要的）：`psycopg[binary]`、`redis`、Kafka client（`confluent-kafka` 或 `kafka-python`）。系統 Python 3.14 沒有 pip → 用 uv 或 `apt install python3-venv python3-pip`（要使用者同意）。

---

## 5. 從 Mac 切換到 dylan-s1（還沒做，每一步都要問使用者）
- 路由器：TCP 48765 → 192.168.0.25:8765；UDP 3478 → 192.168.0.25。
- TURN（視訊中繼）：`local-ai/turn/` 的 `host_env.sh` 是 macOS 專用（PlistBuddy、launchd），要改成 systemd 環境檔。
- 推播金鑰（`~/dylan-local/push/`）、`config.json`（主存取碼、配對裝置、public_url）、聯絡人與群組資料從 Mac 搬過來。
- 開機啟動：`com.dylan.localai.plist`（launchd）要改寫成 systemd 服務。
- Mac 的 server.py 要有「只做 AI」模式，dylan-s1 的前線把 `/v1/process`、`/v1/jobs`、翻譯、`/v1/chat/completions` 轉給 Mac（可參考 `交接/WORKER_PLAN.md` 的工作機協定）。

---

## 6. 下一步（Codex）
1. 確認使用者裝好 3c 的三個套件。
2. 從 `claude/data-host`（[PR 1](https://github.com/mos886-ship-it/voice-Card/pull/1)）開自己的分支，做第 4 節階段 1～2（儲存介面＋PostgreSQL），照上面的測試方式驗證。Windows 是開發基準：在 Windows 做就用本機 PostgreSQL 測；整合測試在 dylan-s1 跑。
3. 每段照 AGENTS.md：推自己的分支、NOTICE.md 寫一行。
4. 不要動：路由器、Mac 正式主機、dylan-s1 上的假模型主機（使用者要留著當基準，資料層驗證完才停）。
