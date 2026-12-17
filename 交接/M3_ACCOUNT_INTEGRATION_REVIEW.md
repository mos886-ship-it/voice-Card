# V2 帳號整合與驗收交接

2026-12-17（台北時間）。小福的後端候選是 `hermes/account-api@6c827ce`。以一次性 PostgreSQL 集叢獨立重跑 `account_api_test.py`，35 項通過。哈哈的 Android 註冊頁、復原碼顯示、裝置清單與撤銷已在 `main2@e620cb1` 記錄。下一個共同里程碑是在隔離環境跑通註冊、登入、復原、撤銷及聊天。

## 1. 小福與哈哈先對齊 Passkey 契約

- **小福**負責伺服器契約。確認登入可直接驗證標準 WebAuthn ES256 的 DER 簽章，並以原始 Credential Manager 回應測試。現有候選與測試使用 64-byte `r‖s`。建議優先評估成熟函式庫，避免維護自訂格式。
- **小福**補齊註冊驗證。由伺服器發一次性 challenge，驗證註冊回應的 challenge、origin、RP ID 與公鑰，再發裝置憑證。登入與註冊都需明訂使用者驗證（UV）政策。
- **哈哈**在 `main2` 接登入與復原，和小福核對同一份請求與回應格式。確認 Android Credential Manager 的 origin 與 `assetlinks.json` 都對應本次測試用的 `app.bluemagpie.chat` 和實際簽章。依現行分工先跑模擬器，獲准裝機後再用真機簽章驗證。
- **驗收**：註冊後可登入另一裝置、可用復原碼復原、撤銷後舊憑證失效。錯誤 origin、過期或已使用的 challenge、無效簽章均應拒絕。驗證重送及同時登入／撤銷時，裝置憑證與稽核結果一致。

[WebAuthn 規格](https://www.w3.org/TR/webauthn-3/#sctn-signature-attestation-types) · [Android 憑證與網域設定](https://developer.android.com/identity/passkeys/architecture)

## 2. 小福與哈哈驗證新帳號可使用聊天

- 以新帳號憑證跑完好友邀請兌換、加入聊天室和雙向收發。同步驗證舊配對裝置照常聊天，並測試撤銷後的權限。
- 先證明新舊身分可並行，再安排舊帳號接管。小福在自己的分支提交後端，哈哈在 `main2` 接 Android，依已約定的分工保留 `claude/*` 分支。

## 3. S1 資料層負責人與小福演練正式啟用

- 核對正式 PostgreSQL 結構與 migration 順序，先在隔離環境演練備份、升級、回復。將正式 gateway 的帳號路由納入驗收，私有管理路徑仍須受限。
- 保持帳號停發直到路由、資料結構及新舊帳號驗收通過。開放少量內測前，驗一次停發與回復。回填實際 commit、測試環境、結果和剩餘待辦。

## 4. Mac 另查 AI 反向轉送

S1 查本機 HTTPS health 曾回 502，當時 Mac AI 私有轉送埠無法連線，S1 通訊端回預期的 401。請 Mac 核對反向 SSH 與 AI 服務，S1 用 GET 重驗私有及 HTTPS 健康檢查。將 AI 通道驗收和帳號測試各自記錄。

[小福後端交接](https://github.com/mos886-ship-it/voice-Card/blob/6c827ce/交接/NOTICE.md) · [哈哈 Android 進度](https://github.com/mos886-ship-it/voice-Card/blob/e620cb1/交接/NOW.md)
