# S1 接管大D公開 HTTP 入口

使用者指示將入口移到 S1，並量出 Mac 可釋放的記憶體。正式資料與單一寫入端已在 S1，原 App 網址繼續使用。Mac 保留 AI 推論及 STUN，本輪不移動 UDP 媒體映射。

## 切換前量測

Mac 的入口有 6 條已建立 TCP 連線。vmmap physical footprint 為入口 31.3 MiB、S1 App SSH 通道約 3.0 MiB、Mac AI 8.8 GiB。入口停用約可釋放 31 MiB；既有 SSH 通道仍用於 Mac AI 的 S1 身分核驗，因此不列入預估。另設通道的成本要從實測差額扣除。這筆為當下快照，沒有估計高流量尖峰。

## S1 準備及切換

1. S1 先準備新 HTTP 入口候選，以現行 S1 通訊服務為本機後端。AI 請求透過專用受限通道送到 Mac 私有 AI 後端，Mac 繼續向 S1 驗證裝置。管理、資料庫、Redis、Kafka 都不納入公開路由。請核對現有對外公開方式、HTTP 與 UDP 映射是否可分別調整、現有網域及 TLS 整備方式；需要路由器或安全設定時列出確切必要步驟，由使用者操作。
2. 先在隔離入口驗既有配對、聊天與長輪詢、附件、AI SSE、管理路徑拒絕及真機通話。確認 S1 可接入原有 App 流量後，才切換正式 HTTP 入口。Mac 舊入口保留作切回目標，切流驗收通過後才停用。
3. 正式讀寫仍由 S1，切回只讓舊 Mac gateway 重新轉送，不另外啟用 Mac 聊天寫入。切換後 Mac 以同樣 vmmap 口徑回報入口相關程序的 footprint 差額，包含新增代理或通道。基本功能驗收之外不做壓測。

## S1 隔離候選與現場預檢

S1 候選分支 `codex/s1-ingress` 基於已啟用 Redis／Kafka 的 `220fe3d`，移植 Mac 的 split gateway 路由和測試。S1 目前有 App 通訊 48769、私有管理 48770、TURN 3479，現場未見 TCP 80 或 443 監聽。Mac 已核對目前公開 App URL 為 `http://` 加明示 TCP 埠，匿名 health 為 401，無 HTTPS 轉址。S1 切換時保留原 scheme、主機名稱和公開 TCP 埠。路由器管理員需核對該 TCP 規則與既有 STUN／TURN 端口是否獨立。

`local-ai/deploy/dylan-s1-ingress.service.example` 提供 loopback 48767 的隔離候選，48769 為 S1 通訊後端，48768 為預留的 S1 本機 AI 轉送埠。系統 Python 目前沒有 aiohttp，正式候選裝機由管理員執行 `sudo apt install python3-aiohttp`。隔離測試以 Ubuntu 套件解包至暫存位置執行，無須調整系統套件。候選的非 loopback 監聽需明確指定 `--allow-public-http` 才能沿用原 App URL；隔離 TLS 僅證明候選另支援 TLS，正式切換不變更 App 網址或協定。維護窗口前以 loopback 跑完整驗收。這輪未接公網。

隔離回歸 6 項通過，涵蓋長輪詢與 AI 容量分離、二進位附件、帶完成標記的 AI SSE、轉送來源、私有路徑拒絕及非 loopback HTTP 明確啟用。以臨時 TLS 憑證走 S1 真通訊端點時，匿名群組查詢 401、管理路徑 404、未接 AI 隧道的 AI health 502。systemd unit 語法檢查通過。

### 受限 AI 通道

Mac 已確認未見 SSH 服務監聽，Mac AI 只聽 127.0.0.1:48778。S1 使用既有 SSH 監聽，另建專用非管理員帳號 `dylan-mac-ai-reverse` 和獨立金鑰。Mac 主動發起反向轉送，S1 入口只讀取 127.0.0.1:48768。Mac → S1 舊帳號、TURN、路由器和防火牆規則都無需為這條 AI 隧道更動。

Mac 的專用公鑰已由 `fd34770` 交接。S1 管理員可一次執行以下指令，建立獨立帳號與 drop-in。安裝器會檢查 48768 可用、正式 sshd 完整語法、兩個帳號的有效配置，再 reload。若檢查或 reload 失敗，安裝器撤除本次新檔與帳號。

```bash
sudo /usr/bin/bash /home/mos886/.codex/worktrees/s1-data-integration/voice-Card/local-ai/deploy/install_s1_mac_ai_reverse.sh
```

- 需由 S1 管理員安裝 [專用 Match 模板](../local-ai/deploy/dylan-s1-mac-ai-reverse.sshd.conf.example)。確認現有 sshd 確實 Include 這份 drop-in 路徑；保留既有配置。使用獨立的非管理員帳號，shell 設 `/usr/sbin/nologin`、無密碼登入。只加入 Mac 新專用公鑰，獨立 public key 檔位於 `/etc/ssh/dylan-mac-ai-reverse.authorized_keys`，由 root 擁有並以 0644 提供 sshd 使用，逐 key 選項使用 `restrict,port-forwarding,permitlisten="127.0.0.1:48768"`。Match 明確禁止 local forwarding、Unix socket forwarding、所有 sessions 及遠端非 loopback 綁定。
- 用 `sudo sshd -t` 核對完整正式配置，再用 `sudo sshd -T -C user=dylan-mac-ai-reverse,host=localhost,addr=127.0.0.1` 確認 `allowtcpforwarding remote`、`permitlisten 127.0.0.1:48768`、`gatewayports no`、`maxsessions 0` 與 `permitopen none`，並比較舊帳號的有效值是否與變更前一致。只在檢查通過後保留原登入並 `sudo systemctl reload ssh.service`。模板已在隔離主機金鑰下通過語法與實效設定檢查，尚未在正式 sshd 套用。
- Mac 使用本機指定金鑰與已核對的主機金鑰檔，先在前景執行下列指令。S1 主機與現有 SSH 埠沿用 Mac 私有 SSH 設定；`s1-ai-reverse` 是指向專用帳號的獨立本機別名。

```bash
ssh -N -T -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes \
    -o ExitOnForwardFailure=yes -o ServerAliveInterval=15 -o ServerAliveCountMax=3 \
    -R 127.0.0.1:48768:127.0.0.1:48778 s1-ai-reverse
```

反向轉送的 Mac 目標由 Mac 的 ssh 程序指定；S1 以專用金鑰和固定 loopback 監聽約束該連線。試跑時確認 48768 只綁 loopback、指定轉送可用、shell 及其他 TCP 轉送被拒。先用合成裝置驗 S1 入口的配對、長輪詢、附件、真 Mac AI SSE、撤銷身分及管理路徑 404，再讓 Fold5／iPad 用原 App 驗聊天、通知和通話。正式切流完成前保留 Mac gateway 為回復目標。

回復 AI 隧道時，先停止 Mac 專用 ssh 程序或其 LaunchAgent，確認 S1 48768 已關閉；再由 S1 管理員僅撤除 `/etc/ssh/dylan-mac-ai-reverse.authorized_keys` 與 `/etc/ssh/sshd_config.d/99-dylan-mac-ai-reverse.conf`，做 `sshd -t` 後 reload。若要移除本次帳號，執行 `sudo userdel dylan-mac-ai-reverse`。原通道繼續運作。若已切換公開流量，先將唯一被修改的 WAN HTTP TCP 規則改回 Mac，再停止 S1 公開入口。Mac 的 STUN、S1 的 TURN 控制埠與 UDP relay 映射保留原值。正式入口及真機測試待專用 AI 隧道就緒。

## Mac 反向轉送已接通

Mac 已回報專用 LaunchAgent 啟動，S1 實測 48768 只聽 127.0.0.1。以臨時 loopback gateway 連真後端測試，Mac health 和匿名 AI SSE 回 401，S1 裝置清單、無效配對和匿名群組回 401，內部身分與管理路徑回 404。合成配對／非 AI HTTP 回歸 3 項通過。

S1 管理員已使用既有私有憑證執行單次冒煙。裝置清單、聊天活動、Mac health 都回 200，兩個私有路徑回 404。真 Mac AI SSE 回 200、有內容且收到 DONE。腳本只印驗收狀態，使用後關閉臨時入口。正式通訊保持運行。

```bash
sudo apt install python3-aiohttp
sudo /usr/bin/python3 /home/mos886/.codex/worktrees/s1-data-integration/voice-Card/local-ai/deploy/check_s1_ingress_live.py
```

真 AI 與兩台真機驗證通過後，路由器只需要更改目前 App URL 對應的那條 WAN **TCP** port forwarding。WAN 外部 TCP 埠與公開名稱沿用，內部目標從 Mac 改成 S1 的 LAN 介面，內部埠設為 S1 公開 HTTP 候選的監聽埠，本方案用 TCP 48767。切換前需要 S1 公開候選已用該 LAN 介面與 `--allow-public-http` 啟動並可從 LAN 測到。留存 Mac 舊 TCP 目標以便回復，保留所有 STUN／TURN 映射和 Mac 舊 gateway。


### S1 LAN 試跑

S1 管理員可用下列指令將候選設為獨立 systemd 服務。安裝器選用 S1 的 IPv4 預設路由來源位址，限私有 LAN 位址，僅監聽 TCP 48767。啟動前確認兩個回送後端正常。開機自啟、路由器 WAN TCP 規則及 STUN／TURN 映射先維持現狀。

```bash
sudo /usr/bin/bash /home/mos886/.codex/worktrees/s1-data-integration/voice-Card/local-ai/deploy/stage_s1_ingress_lan.sh
```

候選啟動後，先從同一 LAN 上以 S1 位址與 TCP 48767 核對 health、配對與既有聊天，再安排兩台真機通話。若 App 不支援暫時指定 LAN 入口，先用原 App 入口確認既有通話，在核准切換窗口改 TCP 映射後立即重驗，可按原規則切回 Mac。未切流前可執行 `sudo systemctl stop dylan-s1-ingress.service` 停止候選。

### 正式 TCP 切換驗收

使用者已將原 App WAN TCP 48765 轉送改為 S1 TCP 48767，並以 Fold5 行動網路驗證對 iPad 聊天、AI 完整回覆及視訊音畫，三項通過。S1 觀察到兩個公開 TCP 對端，入口、通訊及 TURN 均 active。S1 管理員已將入口 unit 設為隨開機啟用，並拉入 network-online target。S1 已複查 enabled／active，這輪未重開實體機。以下為已執行指令。

```bash
sudo systemctl add-wants dylan-s1-ingress.service network-online.target
sudo systemctl enable dylan-s1-ingress.service
systemctl is-enabled dylan-s1-ingress.service
systemctl is-active dylan-s1-ingress.service
```

S1 已確認 enabled／active，Mac 可在保留回復配置的前提下停舊 HTTP gateway，保留 Mac AI、STUN、到 S1 的身分通道和 Mac AI 反向轉送。再用原 App URL 驗一次，Mac 以交接既有口徑實測 RAM 差額。

## 切換後 Mac 收尾

S1 入口已通過外網真機驗收且設開機自啟。Mac 停用現有 split gateway 的 LaunchAgent 並保留 plist 供回切。以停用前入口 31.4 MiB 減去新增 AI 反向通道 2656 KiB，估算淨釋放約 28.8 MiB physical footprint。原 AI、STUN、身分查驗通道與專用管理通道仍保留。停用後原 App URL 授權 AI／聊天回 200、公開管理路徑回 404，Mac 的 STUN Binding 正常。Mac 管理 App 透過本機兩個上游可查 AI 與 S1。
