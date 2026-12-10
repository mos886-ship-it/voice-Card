# Mac 與 dylan-s1 正式遷移交接報告

本文件記錄第一階段遷移。現行入口、Redis／Kafka 與正式驗收請見 [大D 現行系統架構與交接](DYLAN_SYSTEM_HANDOFF.md)。

2026-12-10，台北時間。**正式遷移已完成。** Mac 繼續承接 App 的公開入口、AI 和 STUN。dylan-s1 是配對與聊天的唯一寫入端，並承接正式推播與 TURN。S1 的非 AI、TURN 與 PostgreSQL 目前均為 `enabled`、`active`。Mac 已停用舊 TURN，保留原設定與 LaunchAgent 供回復。 [Mac 正式收尾紀錄](https://github.com/mos886-ship-it/voice-Card/commit/193f8bf)

## 正式服務分工

| 功能 | 正式位置與交接重點 |
| --- | --- |
| App 公開入口 | Mac 的 split gateway，維持原有公開入口。經受限 SSH 把配對、裝置、聊天、附件與通話信令交給 S1。 |
| AI、背景報告與用量 | Mac 處理模型、推論串流及現有 AI jobs／usage。AI 的 HTTP 綁本機，逐請求以 S1 裝置身分完成授權。 |
| 配對、聊天與附件 | S1 的 `dylan-s1-non-ai-system.service`。HTTP 只聽 loopback，配對由 S1 單一寫入，聊天使用 PostgreSQL 關聯式表，頭貼與待領加密照片由 S1 私有檔案目錄管理。 |
| 推播 | APNs／FCM 正式配置已安裝於 S1 私有服務目錄。S1 為派送端。 |
| 媒體 | STUN 留 Mac。TURN 控制與 UDP relay 由 S1 的 `dylan-s1-turn.service` 承接。舊 Mac TURN 已停用及卸載。 |

[正式分流與 AI 驗收](https://github.com/mos886-ship-it/voice-Card/commit/9f70a4a) · [S1 systemd 狀態](https://github.com/mos886-ship-it/voice-Card/commit/4e42f69) · [Mac／S1 路由契約](DYLAN_S1_NON_AI.md)

## 遷移與驗收證據

- **最終快照**：Mac 停寫後重新取樣，經既有受限 SSH、一次性 CMS 加密與 Mac SSH 簽章交付。S1 驗收六個正式資料檔，含三個頭貼和零個待領中繼檔。關聯式 schema 版本 2 匯入 **7 位聯絡人、10 個聊天室、126 則訊息**，並比對匯入前後完整物件與摘要。前一輪 Mac 曾恢復寫入，該輪快照作廢，未用於正式切換。 [S1 匯入結果](https://github.com/mos886-ship-it/voice-Card/commit/64cf243) · [快照作廢紀錄](https://github.com/mos886-ship-it/voice-Card/commit/531fb07)
- **入口與身分**：Mac 到 S1 正式 health 和內部身分查詢均回 HTTP 200。正式公開入口未授權 health 回 401，公開內部身分路徑回 404。有授權可讀模型、S1 裝置和聊天統計。聊天統計按 API 的實際篩選條件與快照相符；該值不能直接當成資料庫全量筆數。 [正式入口切換](https://github.com/mos886-ship-it/voice-Card/commit/9f70a4a)
- **AI 與 TURN**：Mac 真實 AI 串流回 HTTP 200，產生內容並正常結束。舊 Mac TURN 停用後，Mac UDP STUN 與 S1 公開 TURN 的 UDP／TCP Binding、兩個獨立的短效 Allocation 和釋放均通過；公告位址符合公開名稱，中繼埠在核准範圍。此次正式 TURN 驗收未傳送媒體。 [正式收尾紀錄](https://github.com/mos886-ship-it/voice-Card/commit/193f8bf)
- **重啟與備份**：合成 systemd 服務曾完成 S1 未登入冷啟動、配對身分和訊息保留驗收。正式 unit 已設定自啟，切換後尚未重開實體主機。合成快照的 JSON→關聯匯入及 SSD→HDD 備份還原均通過完整摘要核對。 [冷啟動驗收](https://github.com/mos886-ship-it/voice-Card/commit/956bef8) · [合成匯入與回復演練](DYLAN_S1_FORMAL_STAGE.md)

## 仍待驗收

| 項目 | 現況與結案條件 |
| --- | --- |
| 正式推播 | 隔離驗收時 Fold5 與 iPad 均收到 S1 普通通知。正式切換後尚待用正式 App 聊天通知再驗一次。來電推播需另驗。 [隔離真機推播](DYLAN_S1_PUSH_FIXTURE.md) |
| 完整 TURN 視訊中繼 | 真機短窗中兩台視訊正常，S1 有一個 allocation 出現雙向 peer 封包。現有計數無法區分 ICE 探測與視訊媒體。結案前需核對兩台選中的 ICE relay 為 S1，並對照持續的雙向媒體計數。 [媒體驗收方法](DYLAN_S1_TURN.md) |
| iPad 聊天閃退 | 另案追蹤。先取得 crash log、發生時間與重現步驟，再定位原因。 [Mac 交接](https://github.com/mos886-ship-it/voice-Card/commit/193f8bf) |
| 正式重開與極限測試 | 正式 unit 已啟用自啟，仍待核准維護時段驗證重開。極限壓測尚未開始。 |

## 故障處理與回復

1. 先查 S1 的 `dylan-s1-non-ai-system.service`、`dylan-s1-turn.service`、`postgresql@18-main.service` 與 `ssh.socket`，再查 Mac 的 split gateway、AI 和常駐受限轉送。公開入口故障時，另外核對內部身分請求、公開 TURN 控制面和 Mac STUN。回報狀態、時間及去識別計數即可。
2. 要回切之前，先停止新配對、聊天寫入與通知派送，保留 S1 PostgreSQL、配置、頭貼和待領密文的一致快照。若切換後已有正式寫入，從 S1 關聯表匯回切換後的變更，核對配對、聊天、已讀、反應與附件，確認 Mac 已取得同一狀態。單純啟動舊 Mac 程序會遺漏新資料。
3. S1 資料已對帳後，才恢復 Mac 為唯一寫入與派送端。若 TURN 也回切，使用保留的 Mac TURN 設定，協調還原對應映射，再驗 Allocation 和真機通話。待入口、授權、聊天和派送驗證完成後才結束停寫窗口。 [停寫、匯入與回復操作](DYLAN_S1_FORMAL_STAGE.md) · [TURN 回復](DYLAN_S1_TURN.md)

正式設定與密鑰存放在各服務的受控私有路徑。最後一輪快照私有暫存原排程於台北時間 14:34:16 自動清理。切換收件器已關閉。Redis／Kafka 未接入本次正式路徑。
