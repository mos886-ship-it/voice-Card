# 給小福的 S1 後端需求（2026-12-20 起）

規則不變：都吃 X-Account-Token、失敗回 `{error:"中文"}`。

## A24（2026-12-19 哈哈）：活動深度專頁七頁真資料（已上線 0cbf1c80／部署 e85e7a7e，App 分輪接）
- 已接：badminton 真資料（score／next／setup／venue_fee／排行）。
- 待接：dinner／care／cycling／hiking／golf／family safety（App 下一輪）。
- 備註：動作回包 `{deep:<module 區塊>}`、GET 回 `{deep:{schema,updated_at,<module>}}`，App 已相容。

## A25（2026-12-19 哈哈，依 `hermes-delta-2026-12-19.md` 09:13／09:27）：加好友 QR／邀請連結／聯絡人比對／我的常用活動同步

一次補齊「加好友」「我的 QR」「我的常用活動」需要的伺服器行為：

1. **可撤銷的好友 QR／邀請連結**
   - `POST /v1/accounts/friend-tokens` body `{kind:"qr"|"link"}` → `{token, url, expires_at}`：
     - `qr`：10 分鐘有效（App 倒數，過期自動換新）；`link`：7 天有效。
     - `url`：QR 內文＝`https://chat.bluemagpie.app/invite/<token>`（HTML 落地頁先預覽邀請者）。
     - 舊 token 規則：`link` 重新產生後舊連結立刻失效（同帳號同 kind 只留最新一個）；已暫停的 QR 掃了不成立。
     - 暫停／恢復：`POST /v1/accounts/friend-tokens/pause {paused:true|false}` → `{paused}`；暫停時該帳號所有 `qr` token 掃描都回 403「對方已暫停讓人加好友」；可撤銷：`DELETE /v1/accounts/friend-tokens`（全部撤銷）。
   - 掃描／點連結先預覽（不用 token？用 token）：`GET /v1/accounts/friend-tokens/<token>` → `{contact, name, status:"ok"|"paused"|"expired"|"used", kind}`（只回名字，不回其他資料；過期／暫停／已用分別是 410／403／409 或 status 欄位都可以，請寫明哪一種）。
   - 接受：`POST /v1/accounts/friend-tokens/<token>/accept`（呼叫者需 X-Account-Token）→ `{friends:[contact], contact}`：直接成為好友（不用再等對方接受，因為對方本來就在等我加他）；`qr` token 可給多個朋友掃（10 分鐘內），`link` token 也可以多人用（到 7 天到期或重新產生），`used` 只在「自己掃自己的 QR」或超出上限時出現——請依此規則做，若要一次一人才可接受（掃完即失效）請回覆。
   - 既有 `POST /v1/accounts/invites`／`/invites/accept` 保留不動。
2. **手機聯絡人比對（只送雜湊）**
   - `POST /v1/accounts/contacts/match` body `{hashes:[sha256(E.164 電話), …]}`（最多 1000 個、16–64 hex）→ `{matches:[{hash, contact, name}]}`：只回已在藍鵲大D的；不回未註冊、不存 raw 電話（可只留統計）。
3. **我的常用活動（跨裝置同步）**
   - `GET /v1/accounts/prefs` → `{prefs:{favorites:["ride","hiking","ball", …], updated_at}}`（沒有回 `favorites:[]`？請回空陣列，App 區分「從未設定」用 `has_favorites:false` 或 null 區分，若做不到就回空陣列、App 自己判斷）。
   - `PUT /v1/accounts/prefs` body `{favorites:[…]}` → `{prefs:{favorites, updated_at}}`：keys 限 `ride,hiking,ball,golf,dinner,care,family`，最多 4 個、依序（順序＝首頁展示順序），重複去重；超過 4 或未知 key → 400「常用活動最多 4 個」／「不認識的活動」。
   - 其餘 prefs 欄位先不收，只做 favorites（之後要加 UI 語言、語速等再擴充）。

優先序：1 → 3 → 2。每段上線請在回覆寫明端點、欄位、錯誤碼；App 目前先用現有 `POST /v1/accounts/invites`（單次邀請碼）＋本機儲存，A25 上線後改接。
