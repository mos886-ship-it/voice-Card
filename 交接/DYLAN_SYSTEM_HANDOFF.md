# 大D 現行系統架構與交接

2026-12-10 台北時間。**公開 App HTTP 入口在 dylan-s1，Mac 保留 AI 與 STUN。** App 沿用原 HTTP 網址。S1 是配對及通訊的唯一寫入端，閉環包含 PostgreSQL、Redis、Kafka 與推播。Mac 舊 split gateway 已停用，保留啟動設定供回切。[入口切換與 Mac 收尾](DYLAN_S1_INGRESS.md)

## 流量與資料流

```mermaid
flowchart LR
    App["Fold5 / iPad / 其他 App"] -->|"原 HTTP URL · 公開 TCP 48765"| Gateway["S1 split gateway · LAN TCP 48767"]
    Gateway -->|"配對、裝置、聊天、附件、信令"| Talk["S1 非 AI · loopback 48769"]
    Gateway -->|"AI、jobs、usage"| Relay["S1 loopback 48768 · Mac 專用反向 SSH"]
    Relay --> AI["Mac AI · loopback 48778"]
    AI -->|"逐請求身分查驗 · 既有受限 SSH"| Talk
    Talk -->|"聊天＋outbox 同交易"| PG["S1 PostgreSQL"]
    Talk -->|"在線狀態與 TTL"| Redis["S1 Redis"]
    PG --> Publish["S1 outbox 派送器"]
    Publish --> Kafka["S1 Kafka"]
    Kafka --> Worker["S1 推播消費端"]
    Worker -->|"重查資格、寫入完成標記"| PG
    Worker --> Providers["APNs / FCM"]
    Providers --> App
    App -->|"STUN 探測 · 3478"| STUN["Mac STUN"]
    App -->|"TURN 控制 3479 · UDP relay 49160–49200"| TURN["S1 TURN"]
```

## 主機分工

| 位置 | 正式服務與維運重點 |
| --- | --- |
| 路由器 | 公開 App TCP `48765` 轉送至 S1 TCP `48767`。Mac STUN `3478` 及 S1 TURN `3479` TCP／UDP、relay `49160–49200` UDP 沿用既有映射。 |
| S1 公開入口 | `dylan-s1-ingress.service`，綁 LAN TCP `48767`。依既有 App 路徑分流。匿名 health／聊天需授權，內部身分及管理路徑在公開入口回 404。 |
| S1 通訊 | `dylan-s1-non-ai-system.service`，loopback TCP `48769`。配對、裝置、聊天、附件與通話信令由 S1 處理；頭貼與待領密文由 S1 私有檔案管理。 |
| S1 資料層 | `postgresql@18-main.service`，loopback TCP `5432`，正式關聯式 schema 已套用 003；Redis TCP `6379`、Kafka broker／controller TCP `9092／9093` 皆只聽 loopback。Redis 保存在線活動與 TTL。 |
| S1 推播與媒體 | 聊天 outbox 經 Kafka `dylan-s1-chat-push-v1` 送至 S1 消費端，使用 APNs／FCM 派送。`dylan-s1-turn.service` 提供媒體中繼。 |
| Mac AI | Mac 私有 HTTP TCP `48778` 處理模型、SSE、AI 工作與用量。Mac 發起專用 SSH reverse forwarding，使 S1 可經 loopback `48768` 存取。Mac 另沿既有受限 SSH 到 S1 驗證裝置身分。 |
| 管理 | S1 管理頁 TCP `48770` 綁 loopback；Mac 的 Dylan Host Admin 分別走私有 AI 與 S1 管理通道。S1 `ssh.socket` 已啟用，既有身分、管理與新增反向 AI 通道各自受限。 |

## 聊天照片的暫存與保存位置

| 路徑 | 照片存放與清理 |
| --- | --- |
| 手機 App 私有目錄 | Android 使用 `filesDir/direct-chat/<聊天室鍵雜湊>/`，iOS 使用 App 沙盒的 `Documents/chat-direct/<聊天室鍵雜湊>/`。傳送端保留待送照片，收件端存入自己的 App 目錄。 |
| WebRTC 直連或經 TURN 轉送封包 | S1 TURN 轉送媒體封包。這條路徑不會在 S1 建立照片檔。 |
| 直連未完成，改用主機照片中繼 | 手機先加密，再經 S1 通訊服務上傳。S1 暫存於 `/var/lib/dylan-s1/talk_relay/`，內容是待領的加密 `.bin`。寫入時先使用同目錄的 `.bin.tmp`，完成後原子改名。收件端確認已保存並回 ACK 時刪除；未領檔案自上傳起 48 小時到期，由中繼流程巡檢時清掃。 |
| 聊天頭貼 | S1 的 `/var/lib/dylan-s1/talk_avatars/`，由 S1 通訊服務管理。頭貼屬個人資料，與傳照中繼及其 48 小時期限分開。 |

聊天照片的中繼檔屬於 S1 通訊服務的私有資料目錄。PostgreSQL 儲存聊天資料與相關狀態；中繼照片檔落在上述檔案目錄。Mac AI 不處理或保存聊天傳照檔。移機或備份時，待領密文應與 S1 聊天資料一致保全，避免遺失尚未確認收取的照片。

## Mac AI 與 STUN 現場補充

現場核對：2026-12-11 01:30（台北）。Mac 正式 server.py 的 Git blob 指紋為 `b1522b388a940366e7f5c486fd2061a29cb8fac5`。

- **AI 輸入**：錄音／文字報告先收至 `~/dylan-local/jobs/<id>/input`，處理中可產生同目錄的轉檔。短句 ASR 在 macOS 程序暫存目錄建立 WAV，正常完成或推論拋錯時以 finally 嘗試刪除；程序被強制終止時這段清理無法保證。現行 Mac 報告上傳只分錄音或文字，未找到獨立的 AI 圖片上傳路徑；聊天傳照和頭貼由 S1 通訊服務負責。
- **清理與復原**：報告成敗皆會嘗試移除原輸入及轉檔，只留 `job.json`；`purged` 反映實際是否清完。結果與錯誤由佇列清理程序保留約 24 小時，領取後可由有權者刪除。排隊中的取消直接清除，執行中的取消標記後由收尾處理。重啟時未完成的 running 工作重新排隊，清理取消或缺工作資料的中斷上傳目錄。
- **模型與用量**：模型快取位於執行帳號的 Hugging Face／ModelScope 快取目錄，工作狀態與結果由 Mac 的 jobs 目錄持久化。用量是 Mac 的 `~/dylan-local/usage.sqlite3`，記模型、功能、狀態、歸屬與 token 計數，資料庫 schema 不包含輸入內容或回答正文。以授權 GET health 和管理者用量 API 查核，無需讀取錄音或報告正文。
- **服務與隧道**：Mac 正式 AI、S1 身分 HTTP 轉送、AI 反向轉送、管理轉送均由使用者 LaunchAgent 管理且在運行。Mac 私有 AI 和 S1 身分服務的授權 GET health 均回 200；本次 Mac 對 STUN UDP 3478 送 Binding，回覆類型與交易 ID 正確。外網 STUN 及 S1 到 Mac 的真 AI SSE 沿用下節的正式驗收紀錄，本次未重跑外網／推論。
- **S1 定期摘要**：2026-12-11 01:29:34 台北首筆正式 POST 200。Mac 新增 `com.dylan.s1-ai-sample` LaunchAgent，登入載入後啟動，每 30 秒執行 `tools/publish_mac_ai_health.py` 的已安裝副本，經原管理隧道只送 state、busy、queue。取樣失敗即跳過，S1 約 90 秒後將舊資料標為逾時。已重讀 S1 授權摘要，Mac AI 為 ok／ready、閒置、佇列 0。正式 AI 或 S1 服務無須重啟。
- **維運**：發布程式安裝在 Mac 使用者的 `Library/Application Support/Dylan S1 AI Monitor/`，憑證仍由既有本機設定讀取。以 launchctl 查看執行次數及退出碼；如需停用定期回報，只卸載 `com.dylan.s1-ai-sample`，保留 AI 及原有 SSH 服務。

## 正式驗收與限制

- Fold5 走行動網路，使用原 App 網址完成聊天、AI 回覆及與 iPad 的視訊，雙方音畫正常。S1 已驗真 Mac AI SSE 回 `200`、有內容且收到 `DONE`。Mac 停用舊 gateway 後，原 App URL 的授權 AI／聊天仍回 `200`，公開管理回 `404`，Mac STUN Binding 通過。[入口紀錄](DYLAN_S1_INGRESS.md)
- 正式推播驗收中，Fold5 送一則聊天，iPad 恰好顯示一次系統通知，對應 outbox 已發布並完成。此次盤點 Kafka 已提交 offset 與 log end 均為 4，lag 0。隔離演練已驗 Kafka 暫停時聊天照常寫入、恢復後補送及重播去重。一般通知已驗，來電推播另驗。[資料交接](DYLAN_S1_DATA_RELEASE.md) · [正式推播紀錄](https://github.com/mos886-ship-it/voice-Card/commit/220fe3d)
- S1 入口、通訊、TURN、PostgreSQL、Redis、Kafka 都是 `enabled`、`active`。本次切換後未重開實體 S1。真機視訊已證實端到端通話，是否全程選用 S1 TURN relay 仍需以 ICE 選路和持續媒體計數驗證。[TURN 驗收方法](DYLAN_S1_TURN.md)
- Mac 回報舊入口停用前 physical footprint 為 31.4 MiB，新增的 AI 反向 SSH 為 2656 KiB，估算淨釋放約 28.8 MiB。這是兩項程序的差額估算，尚無整機或高負載對照。[Mac 收尾紀錄](https://github.com/mos886-ship-it/voice-Card/commit/8b8ccfd)

## 接手後的檢查與回復

```bash
systemctl is-active dylan-s1-ingress.service dylan-s1-non-ai-system.service \
  dylan-s1-turn.service postgresql@18-main.service redis-server.service kafka.service ssh.socket
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:48768/v1/health
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:48770/internal/v1/admin/local-summary
/opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server 127.0.0.1:9092 \
  --group dylan-s1-chat-push-v1-push-v1 --describe
```

預期 AI 匿名 health `401`、本機管理摘要 `200`。公開入口由原 App URL 驗證。若只有 AI 失敗，先查 S1 `48768`、Mac AI 與反向 SSH。若聊天可寫但通知未到，依序核對 PostgreSQL outbox 的未發布／未完成筆數、Kafka group lag 和推播供應商。推播供應商成功回覆到資料庫標記完成之間若程序中斷，仍可能重送。Kafka topic 保留七天，交接建議已完成 outbox 保留十四天，再小批次清理；未完成列先查原因。[部署、復原與清理指令](DYLAN_S1_DATA_RELEASE.md)

- **只回切公開入口**：Mac 依保留的 LaunchAgent 恢復舊 gateway，先驗它仍可透過既有 SSH 轉送 S1 通訊，再將同一條 WAN TCP `48765` 規則改回原 Mac 目標。S1 繼續作為資料寫入端，Mac AI、STUN 與 S1 TURN 保持既有配置。[入口回復](DYLAN_S1_INGRESS.md)
- **資料層故障**：先保全 S1 最新 PostgreSQL、配置及附件。003 部署有 PostgreSQL 備份，合成環境曾做備份還原演練。若需恢復舊應用版本，依資料交接回復程式與私有環境，保留聊天資料、003 與 outbox。若連資料寫入端也要回切，另行安排停寫、資料同步與對帳。[資料回復](DYLAN_S1_DATA_RELEASE.md) · [正式遷移歷史](DYLAN_S1_MIGRATION_REPORT.md)

其他交接入口：[S1 管理 API](DYLAN_S1_ADMIN_API.md) · [備份演練](DYLAN_S1_BACKUP_REHEARSAL.md) · [非 AI 路由契約](DYLAN_S1_NON_AI.md)。正式憑證維持於各服務的私有設定，交接不含固定主機位址、存取碼或裝置 token。
