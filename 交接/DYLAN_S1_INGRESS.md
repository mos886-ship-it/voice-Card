# S1 接管大D公開 HTTP 入口

使用者指示將入口移到 S1，並量出 Mac 可釋放的記憶體。正式資料與單一寫入端已在 S1，原 App 網址繼續使用。Mac 保留 AI 推論及 STUN，本輪不移動 UDP 媒體映射。

## 切換前量測

Mac 的入口有 6 條已建立 TCP 連線。vmmap physical footprint 為入口 31.3 MiB、S1 App SSH 通道約 3.0 MiB、Mac AI 8.8 GiB。入口停用約可釋放 31 MiB；既有 SSH 通道仍用於 Mac AI 的 S1 身分核驗，因此不列入預估。另設通道的成本要從實測差額扣除。這筆為當下快照，沒有估計高流量尖峰。

## S1 準備及切換

1. S1 先準備新 HTTP 入口候選，以現行 S1 通訊服務為本機後端。AI 請求透過專用受限通道送到 Mac 私有 AI 後端，Mac 繼續向 S1 驗證裝置。管理、資料庫、Redis、Kafka 都不納入公開路由。請核對現有對外公開方式、HTTP 與 UDP 映射是否可分別調整、現有網域及 TLS 整備方式；需要路由器或安全設定時列出確切必要步驟，由使用者操作。
2. 先在隔離入口驗既有配對、聊天與長輪詢、附件、AI SSE、管理路徑拒絕及真機通話。確認 S1 可接入原有 App 流量後，才切換正式 HTTP 入口。Mac 舊入口保留作切回目標，切流驗收通過後才停用。
3. 正式讀寫仍由 S1，切回只讓舊 Mac gateway 重新轉送，不另外啟用 Mac 聊天寫入。切換後 Mac 以同樣 vmmap 口徑回報入口相關程序的 footprint 差額，包含新增代理或通道。基本功能驗收之外不做壓測。

## S1 隔離候選與現場預檢

S1 候選分支 `codex/s1-ingress` 基於已啟用 Redis／Kafka 的 `220fe3d`，移植 Mac 的 split gateway 路由和測試。S1 目前有 App 通訊 48769、私有管理 48770、TURN 3479，現場未見 TCP 80 或 443 監聽。這只能證明 S1 現況，尚待 Mac／路由器管理員確認現有公開 HTTPS 終止方式、對外 TCP 端口、網域憑證續期及 TCP／UDP 是否有綁定規則。

`local-ai/deploy/dylan-s1-ingress.service.example` 提供 loopback 48767 的隔離候選，48769 為 S1 通訊後端，48768 為預留的 S1 本機 AI 轉送埠。系統 Python 目前沒有 aiohttp，正式候選裝機由管理員執行 `sudo apt install python3-aiohttp`。隔離測試以 Ubuntu 套件解包至暫存位置執行，無須調整系統套件。候選若直接對非 loopback 位址監聽，需指定 `--tls-cert` 與 `--tls-key`，TLS 從 1.2 起。請先沿用現行 HTTPS 主機名稱及信任鏈，確認續期機制；資料與金鑰只透過受控交付。若現有 App 網址實際使用其他終止方式，先核對是否應在 S1 延續同一種終止。這輪未接公網。

隔離回歸 4 項通過，涵蓋長輪詢與 AI 容量分離、二進位附件、帶完成標記的 AI SSE、轉送來源及私有路徑拒絕。以臨時 TLS 憑證走 S1 真通訊端點時，匿名群組查詢 401、管理路徑 404、未接 AI 隧道的 AI health 502。systemd unit 語法檢查通過。

### 受限 AI 通道

- 建議由 S1 使用本機服務專用金鑰對 Mac 專用 OpenSSH 帳號建立 `-N -T -L 127.0.0.1:48768:127.0.0.1:<Mac-AI實際私有埠>`。Mac 需先提供既有可用受控通道，或授權獨立的非管理員帳號與 `Match User`，限制 publickey、`AllowTcpForwarding local`、`PermitOpen` 僅該私有 AI 埠、`PermitListen none`、`MaxSessions 0`，關閉代理轉送、PTY、X11 與 tunnel。用已核對主機金鑰、`StrictHostKeyChecking=yes` 與 `ExitOnForwardFailure=yes`。Mac 現有到 S1 的方向繼續供 AI 核驗身分，無須放寬現有 SSH 權限。
- 真機驗收前，S1 透過 loopback 48767 用合成配對和附件測長輪詢、AI SSE、斷線時 AI 502 與聊天分流、私有管理和身分路徑 404。Mac 需確認經受限通道到真 AI 串流並維持 S1 配對撤銷生效。測試完成後，按已核准窗口從兩台真機驗 TLS、聊天／附件／通知與現有通話路徑。
- 路由器僅在確認 WAN 的公開 HTTP(S) **TCP** 端口與目標後，將該條映射從 Mac 的公開入口改指 S1 同協定服務，測試前先記錄原 TCP 規則。保留外部 Mac STUN 與 S1 TURN 的端口和 UDP 映射。回復時將該 TCP 規則改回 Mac，回驗原 App 網址及 S1 單一寫入端。真正的公網 TLS、受限 AI 通道與切流都還未執行。
