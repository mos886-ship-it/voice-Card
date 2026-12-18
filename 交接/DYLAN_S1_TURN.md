# S1 獨立 TURN 媒體路徑

2026-12-10。Mac 保留 App 正式 HTTP 入口。S1 的獨立 coturn 驗證使用隔離客戶端和 UDP echo peer。媒體封包直接經 coturn relay，HTTP 不在測試資料路徑內。

## S1 測試結果

Ubuntu 的 coturn 4.6.1 套件和所缺的共享函式庫以 `apt download` 下載至暫存工作區，再用 `dpkg-deb -x` 解開。未以 apt 安裝，也未啟用系統服務。測試程式從現有 `Rooms.group_direct_poll` 取得 App 同格式的短效 TURN 帳號與 HMAC 密碼，交給 `turnutils_uclient`。每輪驗證客戶端計數與合成 peer 的接收來源，只有由指定 relay 範圍送達的 UDP 封包才會得到回送。

| 客戶端到 TURN | TURN 到 peer | 驗證結果 |
| --- | --- | --- |
| UDP | UDP relay | Allocation 成功，送出、echo、收回各 8 封包 |
| TCP | UDP relay | Allocation 成功，送出、echo、收回各 8 封包 |

隔離設定只聽 loopback。測試用的 loopback peer 例外不得帶入正式設定。臨時密碼每次生成，臨時服務、設定與資料庫在測完後清理。

## 重跑

若套件已安裝，從 repo 根目錄跑：

```sh
python3 local-ai/turn/turn_s1_smoke.py
```

也可使用使用者目錄中解開的套件，以 `--turnserver` 和 `--client` 指定執行檔，並將解開的共享函式庫目錄加到該程序的 `LD_LIBRARY_PATH`。腳本會檢查 fixture 所需埠未被佔用，預設用 TCP／UDP 53480 和 UDP relay 55040–55055。

## 正式銜接與剩餘驗收

- S1 的群組 direct API 依現有 `DYLAN_CHAT_TURN_URL`／`DYLAN_CHAT_TURN_SECRET` 發出單一 TURN URL 和短效帳密。Mac 代理 API 原樣傳回並保留 `Cache-Control: no-store`。App ICE 依該 URL 直接連媒體服務。部署時才將 S1 與 coturn 接到同一受控密鑰來源。App 目前回應只有一個 TURN URL，雙傳輸測通並未驗證 App 的 UDP／TCP 自動備援。
- 目前未獲提供 S1 的隔離外部映射。實際外網仍待核對公開 TURN control（UDP／TCP）、UDP relay 埠範圍、對外與 relay 位址的映射，以及兩個不同網路上的真實 App 通話、視訊和照片中繼。這些結果不由 loopback 驗收推定。
- 正式外部 TURN 持續使用原路徑。正式部署需使用既有正式樣板的 peer 位址限制和配額，核對臨時憑證及內網 peer 拒絕，再安排外網驗證。若驗收失敗，回復原 TURN URL 與其受控密鑰提供來源，重新建立 ICE 連線。沒有任何路由器、防火牆、正式監聽或正式金鑰變更。

## S1 正式候選與外網驗收

2026-12-10 唯讀盤點未偵測 S1 coturn 套件安裝、候選 unit 或 TURN 控制埠監聽。本機沒有可驗證的已授權外網映射；路由器規則待網管確認。現有正式 TURN 仍由原路徑承接，這次未改入口或監聽。

待管理員審查的模板為 `local-ai/turn/turnserver.s1-candidate.conf.example` 與 `dylan-s1-turn.service.example`。服務採獨立非管理員帳號 `dylan-s1-turn`，不使用 root 運行、不允許程序提權。安裝 coturn 後，將 unit 放到系統 unit 目錄，把 `check_s1_turn.py` 與原始 configuration template 放到 `/usr/libexec/dylan-s1-turn/` 且由 root 擁有。另在 `/etc/dylan-s1-turn/` 以已核准的本機中繼介面、公開映射和受控 REST 密鑰渲染 `turn.conf`，使用 root／專用群組及 0640。保留原範本的私網、保留位址、loopback 和多播 peer 禁止規則。除非管理員已完成外網驗收準備且明確核准，不放入由 root 擁有、內容是 `ENABLE_S1_TURN` 加換行的 `armed`。啟動檢查會拒絕未渲染或偏離樣板的配置。候選限制每用戶 12 個、全局 60 個 allocation，並限制單會話及總頻寬。TCP 只作控制備援，媒體走 UDP relay。

最小外網映射是 UDP 3479 與 UDP relay 49160–49200。在確定需要 TCP 控制備援時加 TCP 3479。保留 UDP 回程與公開 relay 位址映射。STUN 留在 Mac，不另開 S1 STUN 映射；Mac HTTP 也不代理 TURN 媒體。此候選停用 TLS／DTLS 與 TCP relay。

隔離 coturn 4.6.1 重跑：

```sh
python3 local-ai/turn/turn_s1_policy_test.py
python3 local-ai/turn/turn_s1_smoke.py
```

若使用解開的官方套件，依本文件的重跑節以執行檔旗標指定。政策測試直接沿用候選 peer 規則，六個私網、CGNAT、鏈路本地與 loopback peer 均收到 403。以縮小的隔離測試配額驗證每用戶及全局超額均收到 486，釋放後恢復配額。媒體冒煙使用另一個只聽 loopback 的 fixture，允許合成 echo peer，UDP 和 TCP 控制各建立一次 allocation。coturn 的 `peer usage` 計數顯示兩個雙向 session 各 8 封包、800 bytes，合計每方向 16 封包、1600 bytes。候選 unit 以解開的 coturn 執行檔做 systemd 靜態檢查，並未安裝或啟用。

### Fold5／iPad 媒體實走 S1 的驗收條件

1. 只在獲授權的獨立窗口為兩台實機下發 S1 TURN 候選，保持 Mac 公開 HTTP 入口不變。先用服務日誌核對兩個專用短效憑證的 allocation 成功。在兩個不同外部網路上分別確認 Fold5／iPad 選定的 ICE pair 為 relay，且該 relay 是指定的 S1 候選。若 App 仍選直連，該次不能計入。
2. 在通話期間讓兩邊各發一段有可觀察雙向音訊／視訊的內容，取得前後的 WebRTC 媒體封包與 byte 計數。結束通話或釋放 allocation，等待 coturn 寫出最終 `peer usage`。該計數只用 peer media 欄位，不採計含 STUN 控制封包的 client usage。
3. 僅對這次窗口、同一次服務程序與兩個已知測試 allocation 身分做統計。測試 username 寫在本機 0600 清單，raw journal 留在受限主機。以下命令只輸出去識別的 session、封包與 byte 數。兩個 session 的收／送封包與 bytes 均須大於零，且與兩台實機的 relay 檢查一致。

```sh
journalctl -u dylan-s1-turn.service -b --since '<測試開始時間>' --until '<測試結束時間>' -o cat |
  python3 local-ai/turn/turn_peer_counters.py --usernames-file '<私有測試身分清單>' --require-sessions 2
```

若只確認 allocation 或只有控制流量，或單邊採直連，不列為兩台媒體驗收通過。若失敗，撤下候選的 arm 標記、停用候選，讓新通話繼續使用原 Mac TURN；未取得證據前保持正式路徑。

### 已核對的外網控制路徑

2026-12-10 台北時間 02:07:59 前後，Mac 對現有公開名稱的 UDP、TCP Binding 各 2 次成功，S1 日誌對帳共 4 次。未設公開映射時，Mac 與 S1 對帳兩個 Allocation 及兩個 Refresh 釋放成功，但回傳的 relay 位址與公開 DNS 不符。之後 Mac 經受限 SSH 提交單次簽章的公開 IPv4，S1 只重啟隔離 coturn 並輪換合成秘密。02:12:45 啟動的映射候選，Mac 複驗 UDP／TCP relay 位址都符合公開 DNS，relay 埠在核准區間。S1 對帳又有 2 個 Allocation、2 個 Refresh 成功，雙向 peer media 記錄為 0。這輪證明外網控制和 relay 位址公告，未做真機媒體。映射候選設定為運作 10 分鐘後自動停止並清理。公開位址和臨時秘密均未記進 Git。

### 下一輪真機短窗開關

先以同一份候選樣板做合成配置：用受控映射資料和本機生成的合成秘密替換三個佔位符，保留 peer 禁止和配額，用 `check_s1_turn.validate_config` 核對渲染內容。本機隔離重跑使用本文件的 policy 與 smoke 命令。正式簽發密鑰屬另一項授權，尚未收到該授權前不開收件或配置現有候選。

真機窗口核准後，先確認舊測試已關閉、正式 coturn 與非 AI 候選仍未啟用，已授權埠無佔用。用獨立 0700 目錄存單次測試配置，0600 權限。若當次主要驗收需要 Mac 現有 App 簽發金鑰，在獨立授權和受限 SSH 內用已驗的一次性 CMS、短時 nonce 與 Mac SSH 簽章交付；密鑰不要放進身分回應、環境輸出或 unit 命令列。配置校驗成功再啟動同一份模板的單獨 transient unit。窗口不得啟用永久 unit，也不應調整 S1 正式配置。操作範例，以本機變數指向已審查的 coturn 執行檔與該次私有配置；解開套件時另對該程序提供其函式庫路徑。

```sh
systemd-run --user --unit=dylan-turn-device-fixture \
  --property=RuntimeMaxSec=10min --property=UMask=0077 \
  --property="ExecStopPost=/usr/bin/find $fixture_dir -depth -delete" \
  "$turnserver" -c "$fixture_dir/turn.conf"
```

其中 `fixture_dir` 必須是本輪新建且由測試帳號擁有的暫存目錄，不能指向任何正式或共用目錄。結束後提前執行 `systemctl --user stop dylan-turn-device-fixture.service`，並確認測試 listener 與暫存目錄均已消失。若到期則由 systemd 自動執行同樣清理。只保留去識別的 Allocation／Refresh 成功計數、雙向 peer 媒體封包和 bytes、測試時段及兩台的 ICE relay 驗收結論。原始 journal 留在受限主機，不貼出映射值、使用者名稱或完整 provider/relay 日誌。
