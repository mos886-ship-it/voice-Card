# S1 系統級非 AI 服務候選

2026-12-10。此候選由系統 systemd 啟動，開機時不依賴使用者登入或 linger。Mac 仍是 App 正式入口。S1 的 HTTP 只會綁 loopback 的專用 48769 TCP 埠，沿用已驗證的受限 SSH 通道。S1 的 STUN 啟動開關固定關閉。

## 安裝前置

以 `local-ai/deploy/dylan-s1-non-ai-system.service` 為系統級 unit。盤點未發現適合重用的既有非管理員 App 服務帳號。現有 SSH 專用帳號繼續只做轉送，資料庫等既有服務各自保留原 UID。待管理員佈建獨立的 `dylan-s1-service` 非管理員帳號及同名群組，使用 nologin、無 sudo 或管理群組。若另有核准的既有 App 服務帳號，需在審查時同步調整 unit 的 User 和 Group，以及資料目錄所有權。

固定路徑與權限如下：

| 項目 | 路徑 | 權限 |
| --- | --- | --- |
| 候選程式 | `/opt/dylan-s1/non-ai` | root 擁有，服務帳號唯讀 |
| 環境檔 | `/etc/dylan-s1/non-ai.env` | root 擁有，模式 0600。由 systemd 載入 |
| 服務資料 | `/var/lib/dylan-s1` | 專用服務帳號擁有，目錄 0700，`config.json` 0600 |
| 啟動核准 | `/etc/dylan-s1/armed` | root 擁有的普通檔案，模式 0644，唯一內容為 `ENABLE_S1_NON_AI` 加換行 |

`config.json` 要有實際打算保留的 Mac 公開入口、受控的配對主存取碼和明確的 48769。合成驗收使用獨立私有目錄與測試值，不能用它覆蓋正式資料。如果環境檔選用 PostgreSQL，需先確認對應 DB、角色與 schema；再由管理員依核准設定提供連線資訊，不寫進 Git。

在已審查的候選 checkout 根目錄，管理員可先安裝程式和 **未武裝** 的 unit。先確認候選路徑沒有舊檔或其他服務，若已有內容，需先核對再覆寫。

```sh
sudo install -d -o root -g root -m 0755 /opt/dylan-s1/non-ai/deploy /etc/dylan-s1
sudo install -o root -g root -m 0644 \
  local-ai/server.py local-ai/identity_adapter.py local-ai/pairing.py \
  local-ai/talk.py local-ai/talk_store.py local-ai/jobs.py local-ai/usage.py \
  local-ai/fetchurl.py local-ai/push.py local-ai/stun.py /opt/dylan-s1/non-ai/
sudo install -o root -g root -m 0644 local-ai/deploy/check_s1_activation.py /opt/dylan-s1/non-ai/deploy/
sudo install -o root -g root -m 0644 local-ai/deploy/dylan-s1-non-ai-system.service \
  /etc/systemd/system/dylan-s1-non-ai-system.service
sudo systemd-analyze --man=no verify /etc/systemd/system/dylan-s1-non-ai-system.service
sudo systemctl daemon-reload
```

預設不建立啟動核准檔，不 enable，也不啟動服務。缺環境檔、設定或核准檔時 systemd 跳過啟動。核准檔有不安全的權限、是 symlink、內容不符，或配置不具備私有權限和預期 port 時，啟動檢查會拒絕。執行程序沒有提權能力，程式目錄唯讀，只向服務資料目錄寫入。

## 開機驗證與回復

管理員只在隔離資料完成遷移演練並得到明確核准後，才建立核准檔，執行 `systemctl enable --now dylan-s1-non-ai-system.service`。保留既有管理連線，先確認 unit 以專用 UID 運作、僅監聽 loopback、Mac 隧道健康；用原 Bearer 驗配對、聊天及附件可讀。隔離演練或核准的維護窗口再重開實體機，S1 不登入任何帳號，由 Mac 驗隧道和健康，並由管理員確認 systemd unit 是本次開機啟動。此次驗收未重開實體機。

若需停止，撤下啟動核准檔，再執行 `systemctl disable --now dylan-s1-non-ai-system.service`。清理 unit 後再 daemon-reload。保留環境、配對和關聯資料、附件及快照供核對。若 S1 曾接收新寫入，先停寫、匯回並核對變更，再恢復 Mac 的單一寫入。若尚未切入，保留 Mac 既有正式路徑即可。

## 既有 Mac TURN 與 S1 媒體映射

以固定合成時鐘、身分、URL 和密鑰對照，S1 與目前 main 的簽發結果逐位元組一致。隔離 coturn 亦接受同格式帳密並驗證 UDP／TCP Allocation 及 UDP 雙向媒體。現有 Mac 正式 TURN 可以繼續承接媒體。要實測該正式 TURN 而不搬密鑰，可由 Mac 既有簽發端針對已授權的隔離測試對象發短效憑證，私下讓測試客戶端測 Allocation。這只驗現有服務的相容性。要證明 S1 自行簽發的憑證能被正式 coturn 接受，仍需已核准的共用秘密來源或另行設計受控簽發代理；此次未存取正式密鑰，也未觸碰正式 TURN。

未來如將媒體搬 S1，依目前樣板的最小外網需求是：

| 用途 | 協定及樣板埠 |
| --- | --- |
| TURN Allocation／控制 | UDP 3479，若提供已驗證的 TCP 客戶端控制備援，再同時開 TCP 3479 |
| UDP 媒體 relay | UDP 49160–49200，保留該配置中實際核准的範圍，驗證對等端回程和 coturn 的公開映射 |
| STUN | 維持 Mac 現有 UDP 3478；只有另行把 STUN 移到 S1 才需要相應 UDP 映射 |

目前樣板關閉 TLS 和 TCP relay，不需要為此開相應埠。App 入口、S1 HTTP 與 PostgreSQL 不在媒體公開映射清單內。最終以跨網路真機測試確認，不從 loopback 推定外網可用。
