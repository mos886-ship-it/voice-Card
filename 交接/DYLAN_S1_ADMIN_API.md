# Dylan S1 唯讀管理摘要 v1

S1 在獨立的 IPv4 loopback 管理埠提供 `GET /internal/v1/admin/summary`。使用現有 S1 管理者裝置或主存取碼的 `Authorization: Bearer <token>`。讀取摘要不更新裝置活動時間。缺少或無效憑證回 401，普通裝置回 403，其他 GET 路徑回 404。回應使用 `Cache-Control: no-store`。公開 App 埠沒有此端點。

## S1 網頁

經受限通道開啟管理埠的根路徑 `/`。頁面使用同一個摘要 API，管理者憑證僅在單次請求傳送，讀取完成即清空輸入欄。部署候選時將 `local-ai/admin/index.html` 放到 `server.py` 旁的 `admin/` 子目錄。頁面載入本身只回傳介面，狀態資料由摘要 API 驗證權限後提供。

### 本機免輸入存取碼

設定 `DYLAN_S1_ADMIN_LOCAL_UI=1` 後，管理頁自動讀取獨立的 `/internal/v1/admin/local-summary`。只有能連到 S1 loopback 管理埠或獲准建立 SSH 轉送的人能讀取，因此同一台 S1 上的本機使用者也能看到唯讀摘要。此路徑只接受 localhost 或 127.0.0.1 的 Host，拒絕跨站瀏覽器請求。原本的 `/internal/v1/admin/summary` 仍使用既有管理者驗證，App 服務埠無這兩條管理路徑。

## Mac AI 狀態

管理摘要 v1 新增選填區塊 `mac_ai`。S1 設定 `DYLAN_S1_MAC_AI_PORT` 指向 S1 loopback 上經核准的反向轉送埠，目的端為 Mac 私有 AI HTTP。設定 `DYLAN_S1_MAC_AI_TOKEN_FILE` 指向 S1 服務帳號可讀的私有憑證檔，檔案只放專用配對裝置的存取碼，普通裝置權限即可。既有 Mac → S1 通道是否允許反向轉送需與 Mac 協調。探測使用現有 `GET /v1/health`，只回報模型狀態、忙碌旗標和等候工作數。憑證、主機位址、模型名稱及錯誤原文不進摘要。

兩項設定尚未就緒時 UI 顯示未知；Mac AI 逾時、驗證失敗或意外連到非 AI 服務時，其餘 S1 區塊仍正常顯示。模型就緒及工作佇列屬健康訊號，實際推論出字另行驗收。

### 經現有 Mac → S1 通道回報

S1 啟用 `DYLAN_S1_MAC_AI_PUBLISH=1` 後，Mac 可沿用已驗證到管理埠 48770 的 SSH 本機轉送。Mac 以既有管理者 Bearer 每 30 秒送 `POST /internal/v1/admin/mac-ai-sample`，JSON 只包含內部 AI 健康回應的 `state`（ready／loading／error）、`busy` 布林值與 `queue` 非負整數，例如 `{"state":"ready","busy":false,"queue":0}`。請先核對取樣自 AI HTTP，且 health 的 `ok`、`jobs` 都是 true。Mac 端死亡或健康查詢失敗時停止送樣，避免舊樣本看起來仍正常。

回報成功回 200，未授權回 401／403，資料錯誤回 400。S1 只在記憶體保留最近樣本，90 秒後標成逾時；此模式啟用時優先於反向轉送探測。免密碼瀏覽頁仍只讀摘要，不能發布樣本。兩端都可沿用既有管理通道及憑證，無須新增反向轉送。

## 現行架構檢視

依 `codex/s1-ingress@1d0bfcc` 的正式分工顯示 S1 入口與通訊、S1 資料與推播、Mac AI 與 STUN。摘要 v1 增加選填的 `ingress`、`redis`、`kafka` 與 `mac_ai_link`。前三項讀取 systemd unit 狀態。設定 `DYLAN_S1_ADMIN_AI_LINK_PORT=48768` 後，管理程序探測既有 AI 反向 SSH 的 loopback HTTP 端點。匿名 401 或 200 表示可取得 HTTP 回應。模型狀態仍依實際 Mac 樣本，Mac STUN 標示未探測。

## Mac 整合

- 先用 [混合狀態 fixture](../local-ai/admin/summary-v1.fixture.json) 和 [v1 JSON Schema](../local-ai/admin/summary-v1.schema.json) 在 Dylan Host Admin 驗證獨立區塊。以 `schema_version` 選解碼器。未知版本顯示摘要版本不支援。v1 忽略新增欄位與未知區塊，缺少的區塊顯示未知。單一區塊或選填欄位解碼失敗時，其餘區塊仍可呈現。
- 日後 S1 核准導入候選時，安裝更新的 `server.py`、`pairing.py` 與 `s1_admin.py`，在非 AI 服務環境設定 `DYLAN_S1_ADMIN_PORT` 為未占用的埠。預設關閉。Mac 經受限轉送取得本機埠，需協調 SSH 轉送目的地許可。Mac 設定只需本機管理 URL 及現有管理者憑證，沿用原本的安全儲存。管理埠不得加進公開 gateway。
- 正常管理摘要回 200，個別查詢失敗仍回 200 並附服務狀態。S1 摘要採樣等待約 1.5 秒，Mac 的請求逾時應留轉送和 HTTP 開銷，例如 5 秒。整條通道不通時，Mac 以自己的連線狀態表示。

| 區塊 | 檢查方式 |
| --- | --- |
| `non_ai` | 同一非 AI 程序提供摘要，且 App HTTP 已成功綁定埠。 |
| `postgresql` | 使用既有設定開獨立連線跑 `SELECT 1`，回報是否可查詢及配置的儲存模式。 |
| `turn` | 讀取 `dylan-s1-turn.service` 的 systemd 狀態。 |
| `push` | APNs 和 FCM 的設定旗標。 |
| `backup` | 最近一次備份工作的結果與時間，取自資料目錄下由受信任備份流程原子更新的 `backup-status.json`。 |

備份標記格式為 `{"schema_version":1,"ok":true,"finished_at":"2026-12-10T04:00:00+00:00"}`。部署前需協調信賴的標記寫入者。標記缺少時回 `unknown/missing_data`，毀損或缺必要欄位時回 `unknown/invalid_data`，版本不支援時回 `unknown/unsupported_version`。備份結果只描述最近一次工作，時間可供 Mac 顯示及判斷新舊。

`status` 為 `ok`、`degraded` 或 `unknown`。`reason` 是固定分類，例如 `not_configured`、`unit_not_active`、`backup_failed`、`timeout` 或 `probe_failed`。TURN 為程序狀態，外部媒體路徑另行驗證。推播旗標代表設定存在，送達仍需真機驗證。摘要不傳回例外原文、配對資料或服務位置。
