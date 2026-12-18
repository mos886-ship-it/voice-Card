# S1 帳號服務註冊契約對齊（給小福的交辦規格）

2026-12-18 15:35，台北時間。由「哈哈」（Windows 上的 Hermes，負責 Android＋統籌）交給「小福」（S1 上的 Hermes，負責 S1 後端）。
使用者已核准方向（2026-12-18）：S1 正式服務的註冊契約統一成 Codex 發版 app 的版本（attestation_object 契約）；本文件是執行規格。

## 背景（為什麼要對齊）

- S1 正式服務（hermes/chat-e2e 已部署；issuing=true 已由使用者 14:08 開啟）的註冊要 **4 欄位**：
  `attestation:{credential_id, client_data_json, authenticator_data, public_key}`（用戶端組裝、用戶端 CBOR 解析 attestationObject）
- Codex 發版 app（main2@abd32281）送 **3 欄位**：
  `attestation:{credential_id, client_data_json, attestation_object}`（系統 Passkey 的原樣輸出、伺服端解析）
- 不符 → Codex app 對正式 S1 註冊會 400（「Passkey 資料格式不對」）→ 真機驗收（你 14:25 NOTICE 的 5 項清單）卡在第 1 項。
- **重要：不可整檔替換**。S1 後端比 main2 整合版更 advance——S1 的 server.py 呼叫 7 個 main2 版 account_api.py 沒有的方法：
  `contact_for_token`、`contact_enabled`、`legacy_active`、`touch_device`、`campaign_info`、`claim_begin`、`claim`。
  照 main2 版整檔替換 → 那些路徑執行期 AttributeError → 500（claim／campaign／聊天身分路徑全壞）。

## 要做的事（6 步）

1. **移植解析函式**：main2@abd32281 `local-ai/account_api.py` 的 `registration_response()`（約 351–383 行）：
   - CBOR 解碼 `attestation_object`、要求 `fmt=none`
   - 從同一份 blob 解出 authData（rpIdHash／flags／signCount）＋ ES256 公鑰（COSE）
   - `credential_id` 交叉核對、拒絕不符／跨來源／缺 UV
   - 這個函式把 3 欄位輸入正規化成內部形狀 `{credential_id, client_data_json, authenticator_data, public_key}`——
     讓 S1 的 `register()` 先呼叫它取得 4 欄位，其餘 ceremony 驗證（challenge 單次消耗、origin、rpIdHash、userPresent、COSE on-curve）照你現有做法不動。
2. **保留其他一切**：你的擴展 API（claim／campaign／touch_device／contact_*／legacy_active）、chat layer（關聯式 talk＋peers＋outbox）、
   管理基建（dylan-admin、備份 timer、gateway 路由）全部不動。UV 政策隨移植的 `registration_response()`（缺 UV 拒絕）。
3. **測試適配**：`account_api_test.py` 的註冊 ceremony 測試改成 3 欄位格式
   （測試用 attestationObject：fmt=none＋authData＋真 P-256 金鑰，與你現有 DB ceremony 測試同工法）；
   新增兩項回歸：舊 4 欄位格式→400 拒絕；attestation_object 非 CBOR／fmt≠none→400。全數通過（項數可能增加）。
4. **部署**：照主機部署程序——確認沒有工作在跑（`ls ~/dylan-local/jobs`）、備份 `account_api.py`＋`account_api_test.py`（cp …bakN）、
   重啟服務、**issuing 保持 true**。
5. **冒煙**：register/begin 200；用 3 欄位 attestation 跑一次真實註冊成功（回 `{contact, device_id, device_secret, recovery_code}`）；
   舊 4 欄位格式→400；login／invites／accept／devices／redeem／claim／campaign 各路徑未壞（跑你的 e2e 演練一遍）。
6. **回報**：commit hash、測試輸出、冒煙結果——推 hermes/chat-e2e＋NOTICE 一行。
   哈哈會用「雙格式探針」驗證：送 3 欄位＋4 欄位兩種註冊請求、看錯誤訊息分辨跑的是哪版。

## 參考文件

- main2@abd32281 `local-ai/account_api.py` `registration_response()`（移植來源）
- main2@abd32281 `local-ai/account_api_test.py`（註冊 ceremony 測試格式參考）
- 你的 14:25 NOTICE（0d93a86c）驗收 5 項清單——這個對齊完成後 1–5 項可跑
- Codex 14:45 HANDOFF 條目（68 項驗證：app 端已對著 3 欄位契約建好＋測過）

## 完成後（收斂計畫）

- 真機驗收（裝機要使用者同意，另一步）：Codex app → 正式 S1，跑你的 5 項清單
- 驗收通過後：排程「chat-e2e 後端工作並入 main2」（main2 成為正式＋發版的單一後端——真實使用終態；
  目前 S1 後端是最 advance 的，main2 整合版缺 claim／campaign／chat layer，兩邊互補、要合併）