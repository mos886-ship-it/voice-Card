# S1 在線狀態與背景事件

使用者指定善用 Redis 與 Kafka，兩者放 S1。依使用者最新指示，這輪只做實作與基本功能確認。

## Redis

先做可選用的在線狀態層，保留 App 現有 90 秒在線判定與隱藏設定。以裝置為單位更新帶 TTL 的活動和閘道對應，兩個 S1 程序驗證跨程序讀取、舊連線清理不影響新連線，以及 Redis 斷線時仍可聊天、狀態降級。近期對話熱點只試最新序號或未讀摘要，核對 PostgreSQL 一致性。

## Kafka

先從 S1 推播事件做隔離通路。聊天訊息與 outbox 在同一個 PostgreSQL 交易提交。派送器把事件送到 Kafka，以聊天室 ID 作為分區鍵，消費端以事件 ID 去重並處理重試。Kafka 事件只含必要識別碼，消費端按權限取資料。原 App 照原有聊天室序號補同步；Kafka 停止時聊天仍可寫入，outbox 保留待送事件。回復後核對積壓排空及外部推播結果，確認重送情境。

## 交付

以合成資料確認在線狀態相容、推播事件成功派送、Kafka 暫停仍能寫入聊天，以及恢復後可補送。請 S1 回報實作分支與功能結果。本輪排除量測、壓測及資源採樣。

## 最終硬體配置與開工

S1 採第一線通訊入口及 PostgreSQL、Redis、Kafka，Mac 透過內網提供 AI。現行 Mac 公開入口到 S1 的分流，作為既有 App 的相容路徑，待 S1 入口完成 HTTPS、配對、聊天、推播與 TURN 驗收後協調切流。既有假模型留至資料層接通並成功完成基本功能驗收。

三套一次接入架構。S1 安裝交接記錄已有 PostgreSQL（SSD、8 GB shared_buffers）、Redis（SSD、4 GB maxmemory）與 Apache Kafka 4.4.0 KRaft（HDD、2 GB JVM heap）。先執行 `bash local-ai/datastore/s1_runtime_check.sh` 確認現況；沿用既有資料目錄，勿以首次安裝工具重建正式叢集。若 Python 缺套件，以 Ubuntu 官方套件補齊（sudo 由使用者輸入）。沿用關聯式 PostgreSQL，整合 Redis 在線候選與 Kafka 推播 outbox。要求僅基本功能確認，S1 請回報缺項及接入進度。

## 2026-12-10 S1 隔離交付

分支 `codex/s1-data-integration` 基於 `07d0668`，整合 Mac Redis 候選 `e50b0cb`。重跑方式為進入 `local-ai` 後執行 `python3 datastore/s1_outbox_rehearsal.py`。腳本使用臨時 PostgreSQL 18 與 Redis Unix socket、臨時 loopback Kafka broker/controller、合成裝置和假推播供應商。

- 兩個 Rooms 共用 Redis 在線狀態，確認記錄具有 TTL。在線判定保留 90 秒、隱藏設定及 Redis 中斷時的程序內備援。
- 故意讓 outbox INSERT 失敗，確認 PostgreSQL 訊息及 outbox 回滾，程序內也沒有留下該訊息。
- 正常派送後重播同一事件，供應商僅收到一次。停止 Kafka 後聊天仍寫入，outbox 保留未送狀態。重啟原隔離 broker 後補送一次。
- 回歸共執行 83 項，82 通過、1 項為須指定關聯式測試 DSN 的既有案例而跳過。隔離演練另外直接覆蓋關聯式 PostgreSQL。

## 正式啟用條件

S1 現行 Redis 只聽本機。Kafka 的 broker 9092 與 controller 9093 都有非 loopback 監聽。服務位於 `/etc/systemd/system/kafka.service`，配置為 `/etc/kafka/server.properties`。正式部署前由管理員先確認沒有遠端 Kafka 依賴、備份配置，再將 `listeners` 的 broker/controller、broker 的 `advertised.listeners` 和 `controller.quorum.bootstrap.servers` 一併調為 loopback。保留既有叢集 ID、節點 ID 和資料目錄。在核准窗口以 root 重啟 Kafka，核對兩個埠都只聽 loopback 且 metadata 可讀。若啟動失敗，還原原配置並重啟。這輪未改正式 Kafka。

在現有關聯式 schema 先備份，再以單一交易執行 `003_talk_push_outbox.sql`。部署完整相容的 Python 模組，預先建立專用 Kafka topic，再於 S1 non-AI 單一寫入程序設定 `DYLAN_TALK_REDIS_URL`、`DYLAN_TALK_KAFKA` 和 `DYLAN_TALK_KAFKA_TOPIC`。既有 `DYLAN_TALK_PG` 與 `DYLAN_TALK_PG_RELATIONAL=1` 繼續使用。啟用前另確認正式推播及 outbox 保留清理方式。回復時可取消兩個選用服務的設定並重新啟動 App 後端，保留 PostgreSQL 聊天與 outbox，另行處理尚未送出的通知。

Kafka 事件只攜帶群組 ID 作分區鍵與事件 UUID。消費端會重查群組成員、訊息及目前裝置設定。一般聊天待送期限為一小時，視訊邀請為一分鐘。外部供應商接受推播至 PostgreSQL 標記完成之間若程序中斷，可能重送。完成記錄目前由維運保留或依部署時決定的週期清理。
