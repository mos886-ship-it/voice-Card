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
