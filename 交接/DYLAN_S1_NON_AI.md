# Mac 正式入口與 dylan-s1 非 AI 後端

2026-12-10。Mac 保留 App 公開入口和 AI。dylan-s1 的隔離實作沿用 `server.py` 的配對、通話、聊天、附件及通知處理。正式切換前，Mac 和 S1 必須驗證同一套身分和資料契約。

## 隔離啟動

以獨立測試目錄放合成的 `config.json`，含測試主存取碼、未佔用 TCP port 和合成 `public_url`。以下命令只啟動背景推播佇列與非 AI HTTP 服務：

```sh
umask 077
DYLAN_SERVICE_MODE=non-ai DYLAN_DATA_DIR=/absolute/fixture-data \
  DYLAN_TRUSTED_PROXY_IP=127.0.0.1 python3 local-ai/server.py
```

預設只聽 loopback。需要關聯式 PostgreSQL 時，以本機受控設定提供 `DYLAN_TALK_PG` 和 `DYLAN_TALK_PG_RELATIONAL=1`，並在隔離資料庫先套用 002。設定 `DYLAN_ENABLE_STUN=1` 才會在 S1 啟動 STUN，UDP 綁定與 HTTP 相同的位址，可用 `DYLAN_STUN_PORT` 指定測試埠。若 UDP 仍由 Mac 承接，S1 可用 `DYLAN_PUBLIC_STUN_PORT` 公告已驗證的公開埠，即使其本機 STUN 關閉。需要正式常駐時，`local-ai/deploy/dylan-s1-non-ai.service.example` 是非特權 systemd 使用者服務範例，路徑應配合部署目錄調整。尚未安裝或啟用該 unit。

## Mac 路由與狀態歸屬

| 行為 | 端點與要求 |
| --- | --- |
| 配對與裝置信任 | S1 處理 `POST /v1/pair`、`GET /v1/devices`、`POST /v1/devices/{setup-code,revoke,admin}`、`POST /v1/password`。Mac 代理邀請頁 `GET /join`，連結使用 S1 設定中的 Mac 公開 `public_url`。舊 HTML `GET /pair` 在 S1 回 403，避免把內部代理的來源位址當成外部使用者仍在家中。需保留 QR 管理入口時，Mac 先做本地限制，再用 S1 的已驗證管理端點核發。 |
| Mac AI 的授權 | S1 是配對設定及裝置身分的唯一寫入端。Mac 從受控傳輸呼叫 S1 `GET /internal/v1/identity`，送原始 Bearer 並取得目前裝置 ID 與管理旗標，保留撤銷及重新配對語義。端點僅接受設定的可信代理來源，仍要求有效 Bearer。Mac 不應把該路徑轉送給公開客戶端；S1 不可達時 AI 請求應失敗關閉。Mac 的 AI 服務可選用下節的身分 adapter。 |
| 聊天、通話與附件 | 整個 `/v1/talk` 和 `/v1/talk/*` 按原方法和 query 轉給同一 S1 程序，包含好友、邀請、註冊、presence、頭貼、群組、直接信令、音訊、中繼與 ack、push 註冊及管理統計。S1 持有聯絡人與群組 DB，`talk_avatars/` 和 `talk_relay/` 仍是 S1 私有檔案。通話、presence、即時信令和部分快取存在程序記憶體，切換時先讓進行中通話結束。 |
| 通知 | 生產 APNs VoIP、APNs 聊天及 FCM 發送配置應由受控途徑放在 S1 私有 `push/`；S1 為唯一派送者，遷移時不要讓兩邊同時發送。測試已覆蓋推播註冊及模擬傳送，真實裝置收件待驗證。既有派送依賴 OpenSSL、支援 HTTP/2 的 curl 或相應 HTTPS 路徑。 |
| 用量、回饋、下載 | S1 提供 `GET /v1/usage`、`/v1/usage/{directory,detail,users}`、`POST /v1/usage/assign`、`POST /v1/feedback` 和 `POST /v1/fetch_url`。用量 SQLite 現由 Mac 的 AI 執行器本地寫入；在建立受控事件回傳與去重前，不可把 S1 的空用量報表當正式來源。下載要核對 yt-dlp、ffmpeg 和外連策略。 |
| AI、背景任務與健康 | `/v1/asr`、`/v1/models`、`/v1/config`、`/v1/chat/completions`、`/v1/process` 與 `/v1/jobs` 整族由 Mac 處理，S1 對已驗證的直接請求回 503，且不會啟動或載入工作佇列。既有 jobs 用同一 GPU 執行報告。若同批需要把佇列或可分離背景工作搬 S1，須先補持久派工至 Mac、結果回傳、租約與重送去重，驗證已送出工作重啟可續跑後再遷移。外部 `/v1/health` 保持 Mac 的 AI 相容格式，S1 健康僅供後端查詢。 |

### 負載、標頭與協定

- 保留原 HTTP 方法、路徑、query、Bearer、`X-Contact-Token`、`X-Talk-Token`、`X-To`、`X-Photo`、Content-Type、二進位內容及標準回應碼。保留 `Cache-Control: no-store`、下載的 `X-Title` 和 MIME。需依原限制接收內容大小；S1 目前使用 Content-Length，串流上傳時要送出可用長度。
- Mac 覆蓋任何客戶端自帶的 `X-Dylan-Client-IP`，只傳由 Mac 驗證的實際來源。S1 只從 `DYLAN_TRUSTED_PROXY_IP` 指定的一個連線來源採信單一合法位址，讓配對與 Bearer 限流維持每來源的行為。其他客戶端的同名標頭不生效。代理通道應使用既有受控傳輸。
- 通話與群組長輪詢最多 25 秒，代理讀取逾時需留餘裕，且不可快取。Mac 的 jobs 長輪詢最多 1,500 秒；舊同步 process 有心跳，AI 串流需維持原回傳方式。
- UDP STUN 不走 HTTP 代理。Mac 保持公開 UDP 路徑時，S1 廣告該公開埠；若之後用 S1 回 STUN，公開 UDP 必須以保持實際來源的方式送達 S1 並先從外部驗證。TURN 是獨立的 coturn 控制與媒體中繼，群組請求才按既有流程發短效設定。移交需驗證連線、短效憑證、relay 埠和雙向媒體，HTTP 路由不能替代 UDP 或 TURN。

## Mac AI 身分 adapter

Mac 啟動 `server.py` 時可設 `DYLAN_IDENTITY_ORIGIN=http://127.0.0.1:<local-tunnel-port>`（或 IPv6 loopback），指向受控的 S1 HTTP 轉送。只接受明確的 loopback IP 和 port，不接受網域、額外路徑、帳密、query 或 fragment，不跟隨重導，也不讀環境代理。S1 的 `DYLAN_TRUSTED_PROXY_IP` 對應受控轉送在 S1 的來源；Mac 的同名設定只在確定入口會清除並覆蓋來源標頭時，指向 Mac 入口端的可信代理。

Mac AI 每次請求以原 Bearer 向 S1 查驗。成功後採用 S1 回傳的裝置 ID 與管理旗標，供工作所有權、配額、用量和管理判斷。S1 拒絕或限流維持 401／429，異常、無法連線、重導或畸形回應回 503。Mac 不查詢舊配對檔作為替代。S1 的 `/internal/v1/inventory` 供 Mac 的 `GET /v1/devices`、用量使用者清單和用量指派做明確讀取。管理者才可取得聯絡人活動，普通裝置僅能看自己的裝置。公開入口仍須阻擋 `/internal/` 並把配對、裝置寫入及聊天路由直接送 S1。

```sh
cd local-ai
python3 -m unittest identity_http_test
```

用真實 S1 非 AI 程序及隔離 Mac 模型替身對照。測試涵蓋新裝置立即生效、撤銷 401、管理旗標更新、裝置所有權、即時裝置清單、來源偽造無法繞過限流 429、斷線／畸形／重導回 503、舊本機 Bearer 無法退回。分流入口的整合驗收由 Mac 繼續執行。

## 冒煙驗證與回復

```sh
cd local-ai
python3 -m unittest non_ai_http_test talk_test jobs_test admin_http_test push_test stun_test fetchurl_test
DYLAN_NON_AI_HTTP_TEST_STUN=1 python3 -m unittest non_ai_http_test
```

測試用真實非 AI 程序，未用模型替身。JSON 和獨立 PostgreSQL 關聯式模式皆驗過配對、身分查詢、邀請、聊天、頭貼、DP1 二進位中繼與 ack、推播註冊、用量管理和 AI 路徑拒絕。STUN 另以 UDP Binding request 驗證。尚未驗證 Mac 正式入口代理或正式推播、TURN、外部連線。

回復時先暫停新的突變請求及派送，留存 S1 切換後的配對、聊天、附件及其他正式寫入，核對並回移後再由 Mac 恢復單一寫入。若還沒有切換後寫入，可直接恢復 Mac 路由及原本的服務。正式切換的同批驗收需包含 Mac 的後端授權、用量及背景工作依賴。

## Mac AI 的獨立 HTTP 與 STUN 監聽

Mac full mode 可用 `DYLAN_BIND_HOST` 綁住 AI 的 loopback，並由 `DYLAN_HTTP_PORT` 指定獨立 TCP 埠。它只影響該程序的監聽埠，`config.json` 原本的 port 和 App 公開入口維持原值。若需要保留 Mac 的實際公開 UDP STUN，單獨指定 `DYLAN_STUN_BIND_HOST` 為已核准的 IPv4 監聽介面。未提供時維持原本的 HTTP 設定和共用 bind 行為。非法或超範圍 HTTP 埠與非 IPv4 STUN 監聽值，會在載入模型和讀入配置前阻止啟動。S1 non-ai 拒絕這兩個覆寫，繼續由原本的受控啟動條件限埠與介面。

`python3 -m unittest listener_config_test identity_http_test non_ai_http_test` 會啟動真實入口和隔離模型替身，驗證獨立 TCP／UDP、AI 健康、空佇列容量、模型與配置 API、正確 STUN Binding、設定檔 port 維持，以及錯誤值與非 AI 覆寫在啟動前拒絕。
