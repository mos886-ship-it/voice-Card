# S1 Fold5／iPad 隔離推播驗收

本文件記錄離線演練及後續一次性真機接收器的契約。真機回報另記供應端接受與裝置收件。

## 離線演練重跑

```sh
cd local-ai
python3 -m unittest -v push_isolated_fixture_test
```

測試在 0700 私有暫存目錄產生合成 EC／RSA 金鑰，以原本的 `Push` 實作簽 JWT。Apple HTTP/2 curl、Google OAuth 和 FCM 發送均以模擬回應替代，並攔截任何實際 socket 連線。模擬的兩個固定目標各收到一次，驗證 APNs topic／push type／環境、FCM 請求格式和收件範圍。APNs 的 curl 設定檔由既有程式清理；FCM 私鑰暫存檔仍會留到程序結束，這裡用獨立 TMPDIR，離開時整個目錄一起移除。測試日誌沒有憑證、token 或供應商回應內容。

這是合成 APNs 聊天通知加 FCM 的演練。真機時使用 Mac 基準上實際確認的 APNs 類型、topic（VoIP 或聊天）和 sandbox／production，不從機型推定。

## 兩台真機驗收的前置及順序

1. 在 Mac 的現有授權設定中核對使用者指定的 Fold5 和 iPad，各選一個與本次測試類型相符的最新 token。以已驗證的裝置註冊歸屬核對，不用顯示名稱批次篩選。等兩台實機確認 Mac 基準收到通知，記下供應商、類型、環境和測試標記。先確認原配置的 APNs／FCM 憑證範圍和帳號允許這次暫時使用。
2. 收件程式使用既有受限 SSH 轉送的唯一目的地，短時只綁該 loopback 埠。保留已驗證的 CMS AES-256-GCM、臨時憑證指紋、一次性 nonce、密文 SHA-256 及 Mac SSH 簽章。下一輪為推播演練設定獨立簽章目的與有限大小，驗簽後才解密。先前的收件器只接受固定合成 JSON；下節另有專用兩台真機的收件程式。
3. 待核准的推播包只包含兩個固定槽位：Fold5 的單一 FCM token，及 iPad 的單一 APNs token、環境和通道類型。必要憑證限於該專案的 Google OAuth 簽章身分，以及該 APNs topic 需要的簽章身分和公稱欄位。不帶完整裝置清單、聯絡人、配對配置、正式資料庫或其他 App 設定。驗證後只寫入 S1 專屬短時的 0700 目錄，金鑰和設定 0600，固定檔名，不接受外來路徑或 URL。Google OAuth 對端固定為既有正式端點。
4. 使用單次發送程序，固定兩台的允許清單、每台最多一則，無廣播、無重送、無其他工作程序。程式的設定與 TMPDIR 都指向同一私有臨時目錄。抑制 `Push` 原始供應端錯誤日誌，僅保留裝置別名、HTTP 確認狀態與測試標記；不記錄 JWT、回應正文、私鑰、token 或含 token 的 URL。若要測 VoIP 來電，先建立隔離 App 可實際查驗的合成房間；單送 APNs 成功不代表來電能接起。
5. 分別記錄 Fold5、iPad 的供應端接受結果、裝置實際收到與時間。供應端 200 和真機收件要分開判定。錯誤時停止，先釐清裝置環境、topic 或註冊狀態。
6. 結束後先關接收與發送程序，確認測試埠關閉。釋放暫存 OAuth token，清理含 CMS 臨時私鑰、明文設定、APNs／FCM 簽章資料和程序衍生檔案的整個私有目錄，只保留前述去識別結果。常駐受限 SSH 與正式服務維持原狀。設定短時限，逾時同樣清理。

兩台的 Mac 基準已由使用者確認。S1 的一次性窗口按當次通知核對臨時 CMS 指紋。


## 一次性普通通知接收器

`local-ai/push_fixture_receiver.py` 的測試使用 `python3 -m unittest push_fixture_receiver_test push_isolated_fixture_test`，驗證普通 APNs 警示、FCM notification、固定端點、兩台各一次，以及簽章、nonce、AES-GCM、第三台／prod／VoIP 拒絕。模擬上游失敗不重試。

JSON 明文只允許 `purpose = dylan-s1-two-device-push`、`version = 1` 與兩個槽位。Fold5 槽位只能含 `token`、`project_id`、`client_email`、`private_key`。iPad 槽位只能含 `token`、`environment`（sandbox）、`topic`（iPad App bundle）、`key_id`、`team_id`、`private_key`。兩個 token 由 Mac 簽章方依實機註冊確認。兩台只發固定普通通知「大D S1 推播測試」，不產生房間、來電或聊天事件。

經受限 SSH 抓 `GET /fixture/cert.pem` 與 `GET /fixture/nonce`。用 OpenSSL CMS AES-256-GCM（binary、DER）封裝。簽章原文依序為 nonce、小寫十六進位 DER SHA-256、固定 purpose，每行以 LF 終止。SSH namespace 為 `dylan-push-fixture`。在 `POST /fixture/submit` 傳 JSON，欄位只允許 `nonce`、`ciphertext`（Base64 DER）、`signature`（Base64 SSH 簽章檔）。再送不會重試。

日誌與 HTTP 回應只保留兩台的供應端 HTTP 結果，以及 Fold5 的 OAuth HTTP 結果。若通信失敗，JSON 內為 null。單次接收驗簽後即消耗 nonce。簽章私鑰副本只短暫用於本機簽章，任何供應端請求前即移除；HTTP header 暫存完整清理由同一私有目錄管理。驗收服務結束後由 transient unit 清理臨時 CMS 私鑰和全部暫存檔案。

## 真機驗收結果

2026-12-10，已用受限 SSH 完成一次性 CMS 與簽章驗收，S1 只處理一份提交。Fold5 的 Google OAuth 和 FCM 均回 HTTP 200，iPad 的 APNs sandbox 普通通知回 HTTP 200。Mac 端回報兩台實機皆收到「大D S1 推播測試」。沒有重送。

S1 接收器已自動關閉，測試監聽已停止，臨時配置、CMS 私鑰及簽章材料所在目錄已清理。正式非 AI 服務仍停用且未武裝；現有 SSH 及 PostgreSQL 繼續運作。
