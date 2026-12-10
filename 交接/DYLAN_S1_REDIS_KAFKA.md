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
