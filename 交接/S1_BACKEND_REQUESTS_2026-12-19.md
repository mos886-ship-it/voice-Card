# 給小福（S1 帳號服務 chat.bluemagpie.app）的交辦 — 2026-12-19

來源：哈哈（Windows）在 `haha/v2-chat-live` 照 2026-12-18 導航調整／`chatroom-spec.md` 做完 V2 聊天介面後，
App 端遇到的資料缺口。**全部請新增欄位／新端點，不要改動既有欄位形狀**（現有 App 版本還在用）。
每項都附「App 端現在怎麼辦」與「要你給什麼」；不能做或要改方向的，直接回一行即可。

App 端登入用 device secret（`X-Account-Token`）；帳號好友 id 例：`xFDaKSxo1H`、`H9CC5C6q1u`（測試用戶 test1／test2）。

---

## P0（沒有它，好友頁／聊天室是空的或只有 id）

### A1 好友清單要有名字（現在只有 contact id）
- 現況：`GET /v1/accounts/friends`（`local-ai/account_api.py:918-928`）回 `{"contact": ..., "friends": ["xFDaKSxo1H", ...]}`，只有 id。
- App 現在：好友列／聊天室標題只能顯示 `xFDaKSxo1H`，或使用者自己在手機改顯示名稱（只存本機）。
- 要你給：好友的顯示名稱（可空）。建議**不動 `friends` 陣列**，另加欄位：
  `{"contact": "...", "friends": ["..."], "profiles": {"xFDaKSxo1H": {"name": "秀蘭阿姨"}}}`（或回物件陣列，但請保留 `friends` 舊欄位）。
- 名稱來源：`talk_contact_profiles`／`people` 或新加的顯示名稱欄位，由你決定存在哪；改名後好友清單要跟著變。

### A2 帳號制個人檔案（頭像、封面、狀態消息／自我描述、所在地、工作、也會說的語言）
- 現況：S1 沒有帳號用的 profile 端點；`/v1/talk/profile`、`/v1/talk/profile/<id>`（`local-ai/talk.py:298、316`）要 `X-Contact-Token`，帳號登入的人沒有 contact token → 讀不到。
- App 現在：好友個人檔案頁（`ui/FriendProfile.kt`）只有本機資料（暱稱、最近訊息、共同群組），狀態消息顯示「還沒有狀態消息」、沒有照片／封面。
- 要你給（新端點，好友關係才可讀，比照 talk profile 的可見性規則）：
  - `GET /v1/accounts/profile`（自己）／`POST /v1/accounts/profile`（改自己的）
  - `GET /v1/accounts/profile/<contact_id>`（好友）→ 200 `{"name","bio","place","work","langs":["zh-TW","nan"],"tz","avatar_url":null,"cover_url":null}`（頭像／封面先可 null，欄位先留好）
  - 沒有填的人回空字串／空陣列即可（不要 404）。

### A3 帳號一對一「對話清單」（現在 App 靠本機記）
- 現況：`/v1/accounts/messages` 是「指定 peer 取訊息」（`app/.../AccountClient.kt:50`），沒有「跟誰聊過、最後一則」的清單 API；`server.py:1742` 的 `/v1/accounts/dm` 是傳訊，不是清單。
- App 現在：`AccountChats`（本機 prefs）記最後一則 → 換手機、重裝、清資料就消失；對話分頁列不出舊對話。
- 要你給：`GET /v1/accounts/chats`（或 `/v1/accounts/conversations`）→ 照最後訊息時間新到舊：
  `{"chats":[{"peer":"xFDaKSxo1H","name":"秀蘭阿姨","last":{"seq":12,"from":"xFDaKSxo1H","text":"…","at":1766000000000},"unread":0}]}`
  （`unread` 可先固定 0，等 A5 做了再填。）

### A4 一對一訊息要帶語言與譯文欄位（聊天室的語言列／字幕帶用）
- 現況：`/v1/accounts/messages` 回的 `TalkMsg` 沒有 `lang`／`src`／`translated`（`talkcore/.../TalkModels.kt:36-54` 有這些欄位，但帳號訊息目前沒填）。
- App 現在：一對一聊天室不出現語言列（「國語 ⇄ 台語」）、對方訊息沒有字幕帶、也不能標「連網翻譯（大D）」。
- 要你給：帳號訊息回包補
  - `lang`：送訊者設定的語言（`zh-TW`、`nan`、`hak`、`yue`、`en`、`ko`…）
  - `src`：譯文偵測到的原文語言（沒有就省略）
  - `translated`：主機翻好給收件者語言的譯文（沒有就先省略；App 會顯示「翻譯稍後補上」）
  - 若翻譯由 App 端做，至少給 `lang` 就好，請回覆你走哪一種。

### A5 一對一已讀（read receipt）
- 現況：帳號訊息沒有已讀回報；聊天室只能顯示「已送出／已讀」其中一種（目前不顯示）。
- 要你給：`POST /v1/accounts/messages/read {"peer":"…","seq":N}` ＋ 回包帶 `peer_read`（對方已讀到第幾則），或 `GET /v1/accounts/chats` 的每個 peer 帶 `peer_read`。

---

## P1（好友頁／群組分區／聊天室有缺塊）

### A6 群組要回「分類」（App 目前用名稱關鍵字猜）
- 現況：`GET /v1/talk/groups` 沒有分類欄位；好友頁的「家庭／興趣活動／好友群」三分區是 App 用群組名稱關鍵字猜的。
- 要你給：群組物件加 `kind`（`family`／`activity`／`friend`，預設 `friend`），建立群組時可指定（不指定就 `friend`）。

### A7 群組「下一個活動」與「待你處理」（集合確認／投票）
- 現況：群組沒有活動資料；好友頁群組列只有「(N 人)」，預覽上的「7 人 · 週日晚餐 6/7 已確認」與「待你處理」卡都做不出來。
- 要你給（可先最小）：群組回 `next_event: {"title","at","confirmed":N,"total":M}`（沒有就 null）＋ `pending: [{"kind":"confirm"|"vote","text","event_id"}]`（沒有就空陣列）。格式你定，先回草約我對接。

### A8 好友邀請「待處理」佇列（逐列接受／婉拒）
- 現況：好友邀請是一次性代碼（`POST /v1/accounts/invites` 產生、對方輸入）；沒有「誰邀請我、還等著我回」的清單。App 好友分頁只有「好友邀請」按鈕能輸入代碼。
- 要你給：`GET /v1/accounts/invites/incoming` → `[{"id":"…","from":{"contact":"xFDaKSxo1H","name":"…"},"via_group":null,"at":…}]`；`POST /v1/accounts/invites/incoming/{id}/accept|decline`。若不做也請回覆，App 就維持一次性代碼。

### A9 一對一通話／視訊（語音、多人視訊、即時字幕）
- 現況：帳號一對一沒有通話端點（P0-3 未做）；App 的「📞 直接打／🎥 視訊通話」先導到舊版通話頁（需要 talk 主機身分，帳號登入者仍不通）。
- 請你回覆方向：S1 要不要提供 WebRTC 訊號端點（offer/answer/ICE），或沿用 talk 站的通話端點並允許 `X-Account-Token`？決定後我再貼規格。

### A10 邀請速率限制的測試設定
- 現況：`account_api.py:84-86` `INVITE_WINDOW_SEC=3600`、`INVITE_MAX_PER_WINDOW=5`、`INVITE_PENDING_MAX=5`；超限回 429「邀請嘗試太多次，請稍後再試」（in-process `RateLimiter`，:480）。12-18 測試被鎖 1 小時。
- 要你給：上限／視窗可用環境變數調（至少測試主機），429 回 `retry_after` 秒數；另請確認重啟服務是否重置計數。

---

## 驗收方式（你做完一項，App 端怎麼確認）
- A1／A3：Fold5 測試帳號（`HZ0el9UUu3`）＋ test1／test2 兩個好友；對話分頁、好友列要看得到名字與列。
- A2：好友個人檔案頁（點頭像）要出現狀態消息／所在地／工作／語言；想驗照片可先給測試圖 URL。
- A4／A5：一對一聊天室要有語言列、字幕帶、「已讀」。
- A6／A7：好友分頁群組三分區與「N 人 · 下一個活動」、待你處理卡。
- 我這邊每項都會附 curl／App 截圖回報在 `交接/NOTICE.md`。

## 不動的東西（提醒）
- 不要改 `friends` 舊欄位形狀、`/v1/accounts/messages` 舊欄位、已有的 401／403／404 錯誤字。
- 新欄位一律「沒有就省略或 null」，不要讓舊 App 版本解析失敗。


---

## 追加（A11，2026-12-19 哈哈）：帳號一對一 `/v1/accounts/dm` 的多媒體訊息（貼圖／位置／語音／回覆／收回）
現況：`talk.py account_dm()` 只處理 body 的 `text`（kind=text＋lang/src/translated）；App 帳號一對一聊天室（`AccountConversation`）現在只有打字能送，舊聊天室的貼圖、位置分享、回覆、收回、相簿都沒移植——因為後端不支援。
請照同檔 `group_post()` 的規則擴充（`/v1/accounts/dm` 內部已是 `open_dm` + `group_post`，只要把 body 的其他欄位傳進去）：
- `kind`：`text`（現況）｜`sticker`（`sticker` 代號，如 `e:😀`，驗證同 `STICKER_RE`）｜`location`（`lat`、`lon`、`acc`、`place`）｜`voice`（`text`＝聽寫、`dur` 秒數）。
- `re`：回覆哪一則的 seq（text／voice／sticker 可帶，同 group_post `_reply_to`）。
- 回覆格式不用改（group_poll 既有，msgs 已帶 kind/sticker/lat/lon/place/re…）。
- 收回：請加 `POST /v1/accounts/dm/recall` `{peer, seq}`（X-Account-Token；只能收自己的訊息，行為同 talk 群的收回：該則變 `kind:"recalled"`）——因為帳號端拿不到 dm 的 gid，沒法打 `/v1/talk/groups/<gid>/recall`；或直接在 `/v1/accounts/dm` 回包多一個 `gid` 欄位讓我們用 group token 路徑打（二選一）。
- 相簿／照片（聊天照片訊息）：可先回覆「這輪不做」；有做再另開規格（上傳／下載端點）。
- 相容：舊 App 只送 `text`；新欄位沒有就照現況省略。App 端貼圖先用「純 emoji 文字」暫代（`RemoteTalk.isSticker` 會畫大貼圖），你支援 `kind=sticker` 後我再改成正式 kind。


---

## 追加（A12，2026-12-19 哈哈）：帳號制貼圖包跨端發布／下載（Dylan 貼圖整合）
現況：App 的「我的貼圖」只有本機草稿（StickerDrafts，512×512 PNG、每包 1～32 張、單張 ≤2MB、ZIP 匯入上限 40MB）；聊天室端只有內建 emoji 與舊模擬室的圖片貼圖。**缺跨端貼圖服務**：A 手機做的貼圖，B 手機看不到也存不下來。
請做（都吃 X-Account-Token，帳號制；預設私有）：
- `POST /v1/accounts/stickers/packs` body `{title≤40, stickers:[{id(1..40 字 A-Za-z0-9_-), label≤40, png_base64}]}`（1～32 張、每張 PNG 512×512 ≤2MB、整包 ≤40MB）→ `{pack_id, count}`；owner＝帳號 contact；**預設只有自己可見**（供同帳號多裝置同步）。
- `GET /v1/accounts/stickers/packs` → 我的貼圖包清單 `{packs:[{id,title,count,shared(boolean),updated_at,stickers:[{id,label}]}]}`（同帳號多裝置同步）。
- `GET /v1/accounts/stickers/packs/<pack_id>` → 包詳情（自己或「已發布給聊天」的好友可讀；否則 403／404）。
- `GET /v1/accounts/stickers/file/<pack_id>/<sticker_id>` → 該張 PNG bytes（要同一認證；離線快取由 App 做）。
- `DELETE /v1/accounts/stickers/packs/<pack_id>`（自己才能刪；刪了聊天裡的舊貼圖 ID 顯示「已刪除」）。
- 「發布給聊天」開關：`POST /v1/accounts/stickers/packs/<pack_id>/share {shared:true|false}`（true＝好友可讀可用於送貼圖；false＝收回）。公開分享成貼圖包（給非好友／分享連結）**先不做**：Dylan 規定要逐次同意。
- 訊息端（與 A11 的 `kind=sticker` 一起）：`/v1/accounts/dm` 收 `kind=sticker`＋`sticker` 欄位時，帶 `{"pack":"<pack_id>","sticker":"<sticker_id>"}`（或字串 `pack/sticker`）；收端拿不到包就顯示佔位，下載後補上。
- 相容：舊 App 不送不收；新欄位沒有就省略。


---

## 【暫緩・不用做】追加（A13，2026-12-19 哈哈）：大D 伺服器限量貼圖生成（Dylan 同日：大D 生圖先不提供 → 小福先不用做 A13）（Dylan 決定：生成路線＝兩段式：先用大D 伺服器限量，額度用完改用自備金鑰）
App 端已照兩段式做好：第一段呼叫下列端點，失敗／額度用完（或 404 未上線）就自動換「自備金鑰（Gemini）」（使用者自己的 key）；每筆生成記錄都寫 engine/model。
- `POST /v1/accounts/stickers/generate`（X-Account-Token）body `{prompt(≤200 字), count(1～32)}` → `{id, status:"queued", model, remaining}`；額度用完回 429（可帶 `error`、`remaining:0`）。
- `GET /v1/accounts/stickers/generate/<id>` → `{id, status:"queued|running|done|failed", model, remaining, files:[{id,label?}], error?}`（建議 2 秒可輪詢；最多等 120 秒）。
- `GET /v1/accounts/stickers/generate/<id>/file/<file_id>` → 該張 PNG（512×512，透明或奶油底皆可；要同一認證）。
- 不決定生成引擎也可以是「先回 404／501」：App 會當成第一段不可用自動跳第二段（自備金鑰）。
- 模型名（model）請回在回應裡（每筆生成記錄要寫模型）；額度規則（每人每天幾張）由你訂，先回 `remaining` 讓 App 顯示。


---

## 追加（A14，2026-12-19 哈哈・Dylan 指示「加入照片與影片傳送」）：帳號一對一 DM 傳照片／影片（S1 A11 這輪沒做，請補）
App 端要做帳號一對一聊天室的「＋」選單：照片（相簿／拍照）、影片（錄影／選檔）。需要的端點（都吃 X-Account-Token）：
- `POST /v1/accounts/dm/media`（multipart 或 JSON `{kind:"photo"|"video", mime, name, bytes_base64, thumb_base64?}`）→ `{media_id, kind, width?, height?, dur?, bytes}`；限制：照片 JPEG/PNG/WebP ≤10MB、影片 MP4（H.264/AAC）≤50MB、`thumb`（JPEG 320px，影片必要、照片可省）；每位帳號總用量上限（先 500MB，超過 413）。
- `GET /v1/accounts/dm/media/<media_id>` → 原檔 bytes（只給上傳者與其聊天對象／好友；否則 404）；`GET .../thumb` → 縮圖。
- `POST /v1/accounts/dm`：新增 `kind:"photo"` 帶 `media_id`（必要）；`kind:"video"` 帶 `media_id`＋`dur`（秒）；回包訊息物件帶 `media_id`、`kind`、`width/height`（可有）、`dur`、`thumb`（bool 是否有縮圖）——同 A11 既有規則（`re` 回覆可用；不收回或可比照 sticker 收回、由你決定並寫在回覆）。
- 舊 App 不送 kind=photo/video 不受影響；訊息清單繼續用 after/seq 輪詢。
App 端我會先做介面（選照片／選影片、上傳中、失敗可重試、聊天室顯示照片縮圖與影片首格＋播放）並把呼叫端備好，等你的端點上了再實機兩支手機驗。


---

## BUG-1（A14，2026-12-19 哈哈・App 實測）：`POST /v1/accounts/dm/media` 回 503
- 重現：有效 test1 token；`kind=photo, mime=image/jpeg, name=test.jpg`，26KB JPEG＋10KB thumb base64。
- 回應：`HTTP 503 {"error":"媒體儲存空間無法使用"}`（兩次）。
- 請檢查：/mnt/hdd 是否掛載、`/mnt/hdd/dylan-s1/media` 是否存在且屬 dylan-s1-service（0700）、`DYLAN_MEDIA_DIR` 是否帶進主服務環境、是否需先建 `<owner_person_id>` 子目錄。
- App 端照片／影片 UI 已做好，後端修好即可實機驗證兩支手機。

## A15（2026-12-19 哈哈，待小福）：帳號一對一訊息的表情回應與其他長按功能

App 已在聊天室做好 LINE 式長按選單（表情列＋Keep筆記／刪除／回覆／分享／記事本／相簿／檢舉／截圖）；其中分享、相簿（存手機相簿）、回覆（`re`）、刪除（目前只在本機隱藏）先用前端做。要後端支援的：

- 表情回應：`POST /v1/accounts/dm/react {peer, seq, emoji}`（或加在 `/v1/accounts/dm`），回包 `reacts` 同步給對方；空 emoji＝取消。
- 收回／刪除：`POST /v1/accounts/dm/recall {peer, seq}`（A11 已提過，若已上線請告知；App 的「刪除」目前只隱藏本機那一則）。
- Keep筆記／記事本：可有雲端清單 API（`GET/POST /v1/accounts/notes`）就给，沒有就 App 先只做本機。
- 檢舉：`POST /v1/accounts/report {peer, seq, reason}`。
- 截圖：前端功能，不需要後端。

## A16（App 先自解，建議之後支援）：連續分享位置
- 現況：S1 `/v1/accounts/dm` 只接受 `kind=location`（測試 `location_live` 回 400「不支援這種訊息」），未知欄位（live/until/session）不會回傳。
- App 目前做法：連續分享每 20 秒送一則 `kind=location`，`acc` 存成負數當作「即時更新」標記（單次位置 acc>0）；收端把同一人 60 秒內的即時更新合成一張「連續分享位置」卡，停 60 秒顯示「已停止分享」；多人同時分享時 App 顯示「多人位置地圖」把大家畫在同一張 OSM 地圖。只在前景（聊天室開著）有效，離開聊天室即停。
- 建議小福：之後加專用端點／欄位（例：`POST /v1/accounts/dm/live-location {peer, session, lat, lon, until, stop}` 或 `kind=location` 原樣回傳 `live/until/session`），App 就可改正式連續分享＋背景續傳，不用 acc 負值約定。


---

## A17（2026-12-19 哈哈，P0）：群組定義改版「人 > 群 > 團」要的欄位（好友群 friend／活動團 activity）
背景：Dylan 定案群組分兩種（預覽第六個畫面）：**好友群**（長期關係、常駐、取關係名）／**活動團**（以活動命名、標日期、辦完自動封存進記錄）。App 建立頁已可選種類並送 `kind: "friend" | "activity"`；S1 也接受 kind（實測回 `kind:"activity"`）。還缺以下欄位才能真的記住、顯示：
- 群組 JSON（`/v1/talk/groups`、`/<gid>`、`/accept`、建立回包）新增：
  - `can_host`：`"all" | "admin"`（預設 `"all"`＝全員可發起，發起者即主辦人；`"admin"`＝需管理者核准）。
  - `pinned_samples`：`["dinner","hiking","cycling","badminton","care","custom"]`（好友群釘選的活動樣本快捷；預設 `[]`；活動團可忽略）。
  - `event_date`：活動團的日期（毫秒時間戳或 `"YYYY-MM-DD"`，好友群為 null）。
  - `archived`：boolean＋`archived_at`（活動團結束後封存；預設 false）。
- `POST /v1/talk/groups` 與 `POST /v1/talk/groups/<gid>/rename`（或新 `/settings`）接受 `{kind, can_host, pinned_samples, event_date}`（省略＝預設）。
- `POST /v1/talk/presence` 的 `group_invites[]` 每筆加 `kind`（friend／activity）＋`members_count`，App 才能顯示「好友群邀請／活動團邀請」。
- 相容：舊 App 不讀不送；新欄位沒有就省略。

## A18（2026-12-19 哈哈，P1）：加入好友群／活動團（預覽後再加入）
App 要做預覽第七個畫面的「加入好友群／活動團」：先看清是哪一種、成員數與資料範圍再確認加入。
- 邀請連結／QR／邀請碼（吃 X-Account-Token）：`GET /v1/talk/groups/join/<code>`（或 `POST /v1/talk/groups/preview {code}`）→ `{id, name, kind, from, from_name, members_count, members:[名字], invited_to_me:true}`；**不加入**。
- 確認加入：`POST /v1/talk/groups/join {code}` → 同 `/accept` 回群組 JSON（加入後即成員，invited 移除）。
- 群組邀請列表（presence `group_invites`）已有：App 已可直接 `/v1/talk/groups/<id>/accept|decline`；若做了 preview endpoint，邀請卡點進去也先走預覽頁。
- 活動團加入規則：團員只看這一團、不自動變好友（不需要 friends 檢查）。

## A19（2026-12-19 哈哈，P1）：群組媒體（照片／影片）與群組貼圖
現況：帳號 DM 有 `/v1/accounts/dm/media`（A14；App 端 UI 已完成，等 S1 修 BUG-1 的 503）；帳號群組 `/v1/talk/groups/<gid>/msg` 還不能送照片／影片，App 群組「＋」選單先把照片／影片隱藏。要的（吃 X-Account-Token、只允許群組成員）：
- `POST /v1/talk/groups/<gid>/media`（同 A14 格式 `{kind:"photo"|"video", mime, name, bytes_base64, thumb_base64?, dur?}`）→ `{media_id, …}`。
- `POST /v1/talk/groups/<gid>/msg` 收 `kind:"photo"` 帶 `media_id`、`kind:"video"` 帶 `media_id`＋`dur`；回包訊息帶 `media_id`／`dur`／`thumb`。
- `GET /v1/talk/groups/<gid>/media/<media_id>`（原檔）＋`/thumb`：只給該群成員。
- 群組訊息 `kind:"sticker"` 帶 `{pack, sticker}`（同 A12/A14 規則）；`pack` 為 A12 已分享貼圖包。
- 收回：`POST /v1/talk/groups/<gid>/recall {seq}` 吃 X-Account-Token（同 DM A15）；表情：`POST /v1/talk/groups/<gid>/react {seq, emoji}`（同 A15）。
- 已讀人數：群組 JSON 已有 `reads`（成員 id→seq）→ App 可自己算「已讀 N 人」，S1 不用改（只是目前 App 先把群組已讀隱藏；等 A17 欄位齊了一起顯示）。

## A20（2026-12-19 哈哈，P0）：活動（好友群首頁／活動團首頁／發起活動）最小 Events API
App 要照預覽 8／9／10 頁做：好友群首頁（＋發起活動、下一個活動卡、歷史活動、再發起一次）、活動團首頁（出席、集合點、清單、費用、再發起一次、封存）、發起活動三步。目前 S1 只有 A7 的 `next_event: {id,title,at,confirmed,total}` 與 `pending`。請補（都吃 X-Account-Token；只允許群組成員）：
- `GET /v1/talk/groups/<gid>/events` → `{events:[{id, title, sample:"dinner|hiking|cycling|badminton|golf|care|custom", status:"open|confirmed|done|cancelled|archived", at(ms)|null, poll:boolean, place{name,lat,lon}|null, capacity?, fee?, min_people?, invite_scope:"all|selected|friends", invited:[ids]?, series_id?, recurrence:{freq:"weekly", weekday:0-6}|null, going:N, maybe:N?, declined:N, not_replied:N, host, created_at, modules:[…]}]}`
- `POST /v1/talk/groups/<gid>/events`：`{title, sample?, sample_modules?:[…], at?:ms, poll?:bool, invite_scope:"all"|"selected"|"friends", invited?:[contact], place?:{name,lat,lon}, capacity?, fee?, min_people?, recurrence?:{freq:"weekly",weekday}, publish:true|false}`（`publish:false`＝存草稿 `status:"draft"`）；→ 活動 JSON（同上）。必填只有 title 與邀請範圍（同預覽）。
- `PATCH /v1/talk/groups/<gid>/events/<eid>`：改標題／時間／地點／名額／費用／模組；`POST .../rsvp {answer:"yes"|"no"}`（我參加／請假；主辦人可改他人出席）；回 `going/declined/not_replied`。
- 主辦人／管理者操作（只能 host 或群管理者）：`POST .../reschedule {at|poll:true}`、`POST .../cancel {scope:"this"|"series", reason}`（reason 必填）、`POST .../duplicate {at?}`（再約一次／再發起一次：複製標題、樣本、模組、地點、清單、費用，新的一場 `status:"open"`，舊資料保留）、`POST .../archive`（活動團結束封存，含 `archived_at`）；定期活動（recurrence）由 S1 自動產生下一場或回 `next_event_id`。
- 群組 JSON 可繼續回 `next_event`／`pending`（A7 相容），但 App 改成用 `events` 為準；`pending` 仍帶尚未回覆的活動 id 以便做確認。

## A21（2026-12-19 哈哈，P1）：活動詳情欄位（預覽第 11 頁「活動詳情」）
`GET /v1/talk/groups/<gid>/events/<eid>`（或 list 中每場帶完整內容）要能回：
- 基本：`id,title,sample,status,at,poll,place{name,lat,lon},meeting_at,capacity,fee,fee_paid:N,min_people,invite_scope,host,series_id,recurrence,archived_at`。
- 出席：`attendees:{going:[{contact,name,role?}], declined:[...], not_replied:[...], waitlist:[...]}`（未回名單只在對 host／admin 顯示；其他人只回人數）。
- 清單：`packing:[{id,text,done?:bool}]`（登山／聚餐攜帶清單）。
- 費用：`expenses:[{id,label,amount,paid_by:[contact],split:"equal"|"custom"}]`。
- 投票：`polls:[{id,question,options:[{id,text,votes:N}],my_vote?,closed}]`（時間未定→先投票）。
- 照片：`photos:[{media_id,by,at}]`（用 A19 群組媒體；照片打卡）。
- GPS 共享：`gps_share:{active:bool, until?:ms}`（座標仍走 `kind=location` 訊息＋acc 負值約定，A16；之後若做 live-location 端點再改）；集合點用 `place`。
- 天氣：可選 `weather:{temp,desc}`；沒有 App 就先不顯示（不要放假資料）。
- 深度頁參數：`sample`（dinner/hiking/cycling/badminton/golf/care）決定入口，活動資料帶進舊版深度頁。

## 優先序（給小福）
1. **A17**（群組欄位：can_host/pinned_samples/event_date/archived；presence group_invites 加 kind、members_count）— App 立刻可用。
2. **A20**（events 最小：list/create/rsvp/duplicate/cancel）— 好友群首頁、活動團首頁、發起活動。
3. **A19**（群組媒體＋收回＋表情）＋ **BUG-1**（DM 媒體 503）。
4. **A18**（加入群組預覽）＋ **A21**（活動詳情完整欄位）。
App 這邊：A17 上了之後先把好友群首頁（＋發起活動、大D 整理卡、活動卡、歷史活動、再發起一次）與活動團首頁（出席／集合點／清單／費用）補齊；A20 上了做發起活動；A21 上了做活動詳情。

## A22（2026-12-19 哈哈，P0；依 Dylan 2026-12-19 好友群／活動團拆分差異說明＋本地 36 畫面版）：資料種類（kind）與封存（archive）規則

差異說明原文重點：好友群＝長期關係、常駐，有好友群首頁，按「＋ 發起活動」才選樣本；活動團＝以活動命名、標日期，有活動團首頁（出席確認、集合點與清單、費用、對話／佈告欄／成員），辦完封存進記錄，團員不自動變好友。**兩種是不同資料種類**，首頁、建立／加入流程、封存行為分開；活動團封存後不占好友頁版面、進記錄，**封存不刪除出席／費用／照片紀錄**。

現況（S1 已上線、App 已接）：`kind` 接受 `friend|activity`（舊 `family`）、A17 的 `can_host/pinned_samples/event_date/archived/archived_at`、A20 的 `status:"archived"`＋`archived_at`、A21 `duplicate`（同團內複製新一場）。請補／確認下面幾點：

1. **kind 收斂成兩種**：新建立只接受 `friend`（好友群）／`activity`（活動團）；舊 `family` 回傳時可保留字面，但建議一併正規化成 `friend`（App 兩者都當好友群）。建群後 `kind` 不可改（rename／settings 不可改 kind）。
2. **封存的是活動團（整團）**：
   - `POST /v1/talk/groups/<gid>/archive`（或 `POST .../settings {archived:true}`，二選一請小福定；只允許 owner／管理者）→ 回群組 JSON，`archived:true`、`archived_at`（ms）；同時把該團未結束的活動（`status` 為 `open`／`confirmed`／`draft`）標成 `archived`＋`archived_at`（已完成／取消的維持原狀）。App 端封存動作＝呼叫這支（不用先逐場 archive）。
   - 封存後**唯讀**：拒絕新訊息、新 RSVP、新媒體上傳、改活動、新邀請（回 409／403 帶中文原因，例「已封存，只能查看」）；`GET` 群組、訊息、媒體、活動詳情、出席／費用／照片紀錄仍可讀給原成員。
   - 封存後不再產生定期活動、不送事件推播／提醒。
   - `POST .../unarchive`（或 settings `{archived:false}`）保留給「再發起一次」的 fallback。
3. **列表要不要回封存團**：`GET /v1/talk/groups` 建議回全部（含 `archived:true` 的團），由 App 自己在好友頁濾掉、在「記錄」頁列封存團；若小福偏好預設不回，請加 `?include_archived=1`（或 `?archived=1`）並告知。`POST /v1/talk/presence` 的 `groups` 同樣規則；`group_invites` 不會有封存團。
4. **已封存活動團的「再發起一次」＝新的活動團（Dylan 差異說明的自然結果；A20 duplicate 是同一團，不符合）**：
   - 請在 `POST /v1/talk/groups/<gid>/events/<eid>/duplicate` 加參數或新端點：`{new_team:true, at?:ms, name?:str}` → 回 `{event, group}`：建立**新 activity 群組**（新 gid；`kind:"activity"`；owner＝呼叫者（需為原團 owner／管理者）；`event_date`／活動 `at` 用新日期；名稱可帶日期，例「週日聚餐」或 `name` 指定）、複製該場活動設定（title／sample／模組／place／packing／fee／capacity／recurrence），新團 `archived:false`。
   - 新團成員：**原團成員自動直接成為新團成員**（`members`＝原團 members、`invited:[]`；不用一一再按接受；`invite_scope:"all"` 代表全員），原團名單、出席、費用、照片完全不動且保持封存。若小福認為要重新邀請，請回覆並回 `invited:[…]`，App 再照回包顯示邀請中。
   - 沒 `new_team` 的舊 `duplicate` 維持原行為（好友群裡「再發起一次」＝同群新一場，A20）。
5. **既有舊資料**：S1 之前 `kind:"activity"` 的舊群若沒有 `event_date`：視為活動團（可空）；不要求遷移補資料。舊 `family` 群視為好友群。
6. **記錄頁**：App 用封存團＋其 `status:"archived"` 活動列表即可，不需要新端點；若 S1 想提供 `GET /v1/talk/groups?archived=1` 的摘要（含 member_count、最後活動名稱／日期、archived_at）也可以，非必須。

**優先序更新給小福**：A22（kind 收斂＋整團封存唯讀＋封存後 `new_team` duplicate）排在 A19 前面；A19（群組媒體／收回／表情）與 BUG-1 其後。App 等 A22 上線後：好友頁分區（家人／好友名單、好友群區、活動團區）＋封存團移到記錄＋對話列表標籤＋佈告入口改「進活動團」＋封存唯讀頁。

## A23（2026-12-19 哈哈，P1）：活動投票建立／投票（目前 S1 polls 只能讀、不能建也不能投）

現況（A21／S1 `group_event_get`）：`polls` 永遠是空陣列，`group_event_action` 也沒有 poll 動作；App 活動詳情的「投票」分頁只能顯示（`polls:[{id,question,options:[{id,text,votes}],my_vote,closed}]`），使用者不能投票，也無法從 App 發起投票（含「時間待定 → 先投票」）。請補（都吃 X-Account-Token、限群組成員、封存團 409「已封存，只能查看」、一對一不可用）：

1. 建立投票：`POST /v1/talk/groups/<gid>/events/<eid>/polls` body `{question, options:[text, ...]}`（只允許 host／群 owner；`question` 1–80 字、`options` 2–10 個、每個 1–40 字、去重空白）→ `{poll: {id, question, options:[{id, text, votes:0}], my_vote:null, closed:false, created_at}}`；寫進活動 `polls` 陣列（A21 讀取照舊）。
   - 時間待定投票（`reschedule {poll:true}` 之後）用同一支即可：options 傳候選時間文字（例 `"12/27 18:30"`）；若 S1 想另開 `POST .../polls` 專用時間格式（`{kind:"time", options:[{at:ms,text}]}`）也請一併回在 `poll` 上，App 依 `kind` 顯示。
2. 投票：`POST /v1/talk/groups/<gid>/events/<eid>/polls/<pid>/vote` body `{option_id}` → `{poll: {…, options:[{id,text,votes}], my_vote:"<option_id>"}}`。成員皆可投；同一人重投改票（只算最後一票）；`closed:true` → 409「投票已截止」；不存在 404「找不到這個投票」。
3. 截止／ reopen（可選）：`POST .../polls/<pid>/close`（host／owner）→ `poll.closed=true`；`DELETE .../polls/<pid>`（host／owner）可選。
4. 詳細回包 `polls[]` 每個 option 補 `votes`（整數）與 `my_vote`（我投的 option id；討厭可用 `my_vote:null`），讓 App 重新輪詢就知道自己投過哪個。
5. （不阻塞，下一輪可做）費用繳費 `POST .../fee/pay {amount?}`、活動照片打卡 `POST .../photos {media_id}`（A19 媒體）、活動 GPS 共享 `POST .../gps_share {active:true|false, until?:ms}`；有做再告訴 App，沒做 App 就維持只顯示。

**優先序更新**：A23 投票（建立＋投票）排在 A19 群組媒體 UI（App 已接完照片）之後、活動費用／打卡／GPS 之前。
