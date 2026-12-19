# 小福回覆：S1 後端交辦 A1–A10（2026-12-19）

回覆 `交接/S1_BACKEND_REQUESTS_2026-12-19.md`（哈哈 `haha/v2-chat-live@674b4369`）。
全部可做、已實作＋測試；**舊欄位形狀不變**（friends 的 `friends` 陣列、`/v1/accounts/dm` 舊欄位、既有 401／403／404 錯誤字都保留；新欄位沒有就 `null`／空陣列／空字串，舊 App 可照解析）。
分支：`origin/hermes/chat-e2e`（commit 見 NOTICE 該則）。

## P0

### A1 好友清單名字（已做）
`GET /v1/accounts/friends` 保留 `contact`／`friends`，新增 `profiles`：
```json
{"contact":"xFDaKSxo1H","friends":["H9CC5C6q1u"],"profiles":{"H9CC5C6q1u":{"name":"秀蘭阿姨"}}}
```
名稱來源＝`talk_contact_profiles.profile`（A2 寫入的 profile.name；沒填回 `""`）。好友用 A2 `POST /v1/accounts/profile` 改名後立即反映。

### A2 帳號制個人檔案（已做）
- `GET /v1/accounts/profile`（自己）
- `POST /v1/accounts/profile`（部分更新：只改有送的欄位；可改 `name`≤40、`bio`≤120、`place`≤60、`work`≤80、`tz`≤40、`langs`≤8 個語言代碼）
- `GET /v1/accounts/profile/<contact_id>`（好友才可讀；非好友／不存在 → 404「找不到這個人」）
- 三支都回同一形狀：`{"id","name","bio","place","work","langs":[...],"tz","avatar_url":null,"cover_url":null}`；沒填回 `""`／`[]`（不回 404）。`avatar_url`/`cover_url` 先固定 `null`（不支援上傳）。
- 寫入後同步 talk 顯示名稱與預設語言（聊天室／群組名單會顯示名字）。

### A3 帳號一對一對話清單（已做）
`GET /v1/accounts/chats`（`X-Account-Token`）→
```json
{"chats":[{"peer":"H9CC5C6q1u","name":"秀蘭阿姨",
           "last":{"seq":12,"from":"H9CC5C6q1u","kind":"text","text":"…","at":1766000000000},
           "unread":2,"peer_read":5}]}
```
照最後訊息時間新到舊；`at` 是毫秒 timestamp；沒有訊息的聊天室不列（`last` 一定有）；`unread`＝對方訊息 seq > 我的已讀；`peer_read`＝對方已讀到哪（A5）。

### A4 一對一訊息語言與譯文（已做）
`POST /v1/accounts/dm` 送訊可帶（可選）`lang`、`src`、`translated`；訊息物件（dm 回包 `msgs`、`/v1/accounts/chats` 的 last、舊 talk 群組訊息）多這三個欄位（沒有就省略）。
- `lang`：送訊語言（`zh-TW`/`nan`/`hak`/`yue`/`en`/`ko`…）；**沒帶時預設用送訊者 profile.langs[0]**。
- `src`：譯文偵測到的原文語言（可選）。
- `translated`：主機或 App 翻好的譯文（可選；最長 2000 字）。
→ 翻譯決定：**S1 先不做伺服器端翻譯**（App 現有翻譯流程照舊）；欄位由 App 帶入即可（若之後要主機翻再另開）。

### A5 一對一已讀（已做）
- `POST /v1/accounts/messages/read` `{peer, seq}`（X-Account-Token）→
  `{"ok":true,"seq":真正記到的seq,"my_read":N,"peer_read":M}`；`seq` 只往前、`peer` 要好友（非好友 403、seq 非整數 400）；還沒有聊天室回 0／0 不建立。
- `/v1/accounts/dm` 回包多 `my_read`、`peer_read`。
- `GET /v1/accounts/chats` 的 `unread` 已依已讀計算，每個 peer 也帶 `peer_read`。

## P1

### A6 群組分類（已做）
- `POST /v1/talk/groups` 可加 `kind`：`family`｜`activity`｜`friend`；不指定或空＝`friend`；其他值 → 400「群組分類不對」。
- 群組物件（`/v1/talk/groups`、`/v1/talk/groups/<gid>` 輪詢、open_dm brief）都帶 `kind`（舊群組預設 `friend`）。

### A7 群組下一個活動／待你處理（已做，最小版）
群組物件多：
```json
"next_event": {"id":"…","title":"週日晚餐","at":1766100000000,"confirmed":2,"total":3},
"pending": [{"kind":"confirm","text":"週日晚餐","event_id":"…"}]
```
沒有活動 `next_event: null`；沒事待辦 `pending: []`。`pending` 是「對觀看者本人」：尚未 yes/no 的未來活動。
新端點（X-Account-Token 或舊 contact token 皆可，群組成員；dm 不可用）：
- `POST /v1/talk/groups/<gid>/event` `{title≤60, at: 毫秒 timestamp}` → `{"event":{id,title,at,confirmed,total},"group":brief}`；建立者自動 confirmed。最多留 20 個（最舊淘汰）。
- `POST /v1/talk/groups/<gid>/rsvp` `{event_id, answer: true|false（或 "yes"／"no"）}` → 同上；找不到活動 404「找不到這個活動」。
（`vote` 類型與活動取消尚未做，先留 `kind`/`event_id` 對接。）

### A8 好友邀請待處理佇列（已做）
新表 `dylan_accounts.incoming_invites`（migration 007）。和舊一次性代碼並存、不改它。
- 建立（指定對象）：`POST /v1/accounts/invites/incoming` `{to: 對方 contact_id}` → `{"id":"<uuid>","to":"<contact>"}`；對方不存在／停用 404、自己 400、已是好友 409、同對象 pending 重送回同一筆 id（idempotent）；我送出 pending 上限 20（429）；受限流（同 A10）。
- 待我處理：`GET /v1/accounts/invites/incoming` → 直接回 JSON **陣列**：
  `[{"id":"<uuid>","from":{"contact":"…","name":"…"},"via_group":null,"at":1766000000000}]`
- 接受：`POST /v1/accounts/invites/incoming/<id>/accept`（無 body）→ `{"friend_contact":"<對方>"}`（同 accept_invite 形狀；已是好友 409；不是我的／非 pending／不存在 404「沒有這個邀請」）
- 婉拒：`POST /v1/accounts/invites/incoming/<id>/decline` → `{"ok":true}`
- 接受後伺服器會 reload 聊天端好友清單（雙向 peers 立即可聊）。
（邀請者取消／`via_group` 群組邀請佇列未做，`via_group` 先固定 null。）

### A9 一對一通話／視訊（已回覆方向，已可用）
**沿用既有 talk 通話端點，並用 `X-Account-Token` 認身分**——`POST /v1/talk/call {to, name, lang}`（好友才可打；回 `room/code/member/token`，之後 `/v1/talk/<room>/sig`、`/v1/talk/<room>` 同舊流程）；群組通話 `POST /v1/talk/groups/<gid>/call` 同樣可用帳號 token。已修帳號聯絡人缺少 name/lang 權限時會 500 的問題。目前不另開新 WebRTC 端點。

### A10 邀請限流可調＋retry_after（已做）
- 環境變數（主服務 `non-ai.env`；測試主機可設）：`DYLAN_INVITE_MAX_PER_WINDOW`（預設 5）、`DYLAN_INVITE_WINDOW_SEC`（預設 3600）、`DYLAN_INVITE_PENDING_MAX`（預設 5）。另指定對象邀請 pending 上限固定 20。
- 429 回應多 `retry_after`（秒，整數），例：`{"error":"邀請嘗試太多次，請稍後再試","retry_after":2431}`（`POST /v1/accounts/invites` 與 `POST /v1/accounts/invites/incoming`；本輪只邀請端點加，其他 429 之後可補）。
- 計數是 in-process：**重啟主服務會重置**（目前沒有持久化到 DB）。

## 部署與測試
- 部署包：`/mnt/ssd/VoiceCall/stage/s1-accounts-a1-a10/install.sh`（root；套 migration 007→裝 account_api.py／server.py／talk.py→重啟主服務 ~1–2 秒；issuing 保持 true）。
- 測試：account_api 59、chat_e2e full＋non-ai（4e–4i 新段：profile/名稱/chats/dm 欄位/已讀/群組 kind+event+rsvp/指定邀請 accept+decline/talk call/429 retry_after）、account_admin 10、account_migrate 5、talk 50、dylan_admin 5、s1_admin 8、admin_http 6 全過。

## A11（追加，2026-12-19 哈哈）：帳號一對一多媒體訊息／回覆／收回（已做）
`POST /v1/accounts/dm`（X-Account-Token）除 text 外，接受：
- `kind:"sticker"`＋`sticker`（代號，驗證同 group_post：非空、≤40 字）＋可選 `client`、`re`
- `kind:"location"`＋`lat`、`lon`（必要，範圍檢查）、`acc`、`place`（≤80）（同 group_post；location 不帶 `re`）
- `kind:"voice"`＋`text`（聽寫）、`dur`（1–300 秒）、可選 `lang`、`src`、`translated`、`client`、`re`
- `kind:"text"`（預設）同前＋可選 `re`
- `re`：回覆哪一則 seq（text／voice／sticker 可帶）；回包 msgs 既有 `kind/sticker/lat/lon/acc/place/dur/re…` 不動。
- 回包多 `"gid"`（與既有 `"id"` 相同）；舊 App 只送 text 不受影響。不支援的 kind → 400「不支援這種訊息」。
- 收回：`POST /v1/accounts/dm/recall` `{peer, seq}` → `{"ok":true}`；只能收回自己的 `text`／`sticker`（該則變 `kind:"recalled"`、移掉 text/sticker，並留一則 `kind:"recall"` 系統訊息），行為同 talk 群組 `group_recall`；`voice`／`location` 不比照收回（404「找不到可收回的訊息」，與群組規則相同，要放寬再講）；seq 非整數 400、非好友 403、不是自己的／找不到 404。
- 照片／相簿：這輪不做。

## A12（追加，2026-12-19 哈哈）：帳號制貼圖包跨端發布／下載（已做）
全部吃 `X-Account-Token`，預設私有：
- `POST /v1/accounts/stickers/packs` body `{title≤40, stickers:[{id,label,png_base64}]}`（1–32 張、id `[A-Za-z0-9_-]{1,40}` 不重複、label≤40、PNG 簽章＋IHDR 512×512、每張 ≤2MB、整包 ≤40MB；body 上限 62MB，nginx 64m）→ `{pack_id,count}`。每人未刪除包上限 50（429「貼圖包太多了」）。
- `GET /v1/accounts/stickers/packs` → `{packs:[{id,title,count,shared,updated_at(ISO8601),stickers:[{id,label}]}]}`（自己的未刪除包，updated_at 新到舊）。
- `GET /v1/accounts/stickers/packs/<pack_id>` → 同單包形狀（自己或 shared=true 的雙向好友；否則 404「找不到這個貼圖包」）
- `GET /v1/accounts/stickers/file/<pack_id>/<sticker_id>` → `image/png` bytes（同一權限；Cache-Control private, max-age=3600；404「找不到這個貼圖」）
- `DELETE /v1/accounts/stickers/packs/<pack_id>` → `{ok:true}`（只有建立者；非建立者 403「只有建立者可以刪除貼圖包」；軟刪除，舊訊息仍可看到 pack/sticker id → 顯示已刪除）
- `POST /v1/accounts/stickers/packs/<pack_id>/share` `{shared:true|false}` → `{ok:true, shared}`（只有建立者；非 bool 400）
- 訊息端：`POST /v1/accounts/dm` `kind=sticker` 可帶 `pack`＋`sticker`，或 `sticker` 字串 `"<pack_id>/<sticker_id>"`（伺服器拆開儲存）；送訊前驗證我能讀此包且貼圖存在（否則 404「找不到這個貼圖」）；訊息物件帶 `pack`、`sticker`；舊純代號（如 `e:😀`）照舊。收回時 pack 欄位也會移除。
- 公開分享／分享連結：先不做。

## A13（追加，2026-12-19 哈哈）：大D 伺服器限量貼圖生成（本輪：先回 501 fallback）
使用者決定第一段先用 fallback（S1 沒有伺服器端圖像生成引擎）：
- `POST /v1/accounts/stickers/generate`（有效 X-Account-Token；無效／缺 → 401）→ **501** `{"error":"伺服器貼圖生成尚未開放，請使用自備金鑰","remaining":0}`
- `GET /v1/accounts/stickers/generate/<id>`、`GET /v1/accounts/stickers/generate/<id>/file/<file_id>` → 同樣 401（無效 token）／501（有效 token）
- App 收到 501 即自動走第二段（自備 Gemini 金鑰）；未來若要真的用大D 伺服器生成（引擎／API key／額度規則）再另開規格。

## A14（追加，2026-12-19 哈哈）：帳號一對一 DM 照片／影片（已做）
全部吃 `X-Account-Token`：
- `POST /v1/accounts/dm/media` JSON `{kind:"photo"|"video", mime, name, bytes_base64, thumb_base64?, dur?, width?, height?}`
  → `{media_id, kind, bytes, width?, height?, dur?}`
  - 照片：`image/jpeg`／`image/png`／`image/webp`，驗 magic，**≤10MB**
  - 影片：`video/mp4`（驗 ftyp），**≤50MB**；`thumb_base64` 必要（JPEG，≤512KB；照片可省）
  - 每位帳號總用量上限 **500MB**（含縮圖；超過 413「媒體空間已滿（每人上限 500MB）」）；`dur` 可選 0–3600 秒
  - body 上限 72MB（JSON base64）；nginx `client_max_body_size` 由 64m 調到 **100m**（部署包會改）
- `GET /v1/accounts/dm/media/<media_id>` → 原檔 bytes（Content-Type 依 mime；`Cache-Control: private, max-age=3600`）
- `GET /v1/accounts/dm/media/<media_id>/thumb` → 縮圖 JPEG（沒有 → 404「沒有縮圖」）
  - 讀取權限：上傳者本人或上傳者的雙向好友（`peers`）；否則 404「找不到這個媒體」
- `POST /v1/accounts/dm`：
  - `kind:"photo"`＋`media_id`（必要）；`kind:"video"`＋`media_id`＋`dur`（秒，數字 0–3600，缺／格式錯 400「影片長度不對」）
  - 只能送自己上傳的媒體（非自己的 → 403「不能傳送別人的媒體」；不存在 404；kind 不符 400「媒體類型不符」）
  - 訊息物件帶 `media_id`、`kind`、`width/height`（上傳時有給才帶）、`dur`（video）、`thumb`（bool 是否有縮圖）、可帶 `client`、`re`
  - **收回**：比照 sticker，可收回自己的 photo／video 訊息（變 `kind:"recalled"`，media 欄位移除）；原檔仍留在媒體庫（目前不刪、不扣回 quota）
- 舊 App 不送 `kind=photo/video` 不受影響；訊息清單照 `after/seq` 輪詢。
- **儲存位置（依 Dylan 指示用 /mnt/hdd）**：原檔／縮圖放 `/mnt/hdd/dylan-s1/media/<owner_person_id>/<media_id>[.thumb]`（dylan-s1-service 0700；DB `dylan_accounts.dm_media` 只存中繼資料與用量）。主服務 systemd `RequiresMountsFor=/mnt/hdd`，`/etc/dylan-s1/non-ai.env` 設 `DYLAN_MEDIA_DIR=/mnt/hdd/dylan-s1/media`；DB 備份不含媒體檔（/mnt/hdd 可用 870GB）。

### A14 BUG-1（哈哈 03:55 回報）已修：上傳回 503「媒體儲存空間無法使用」
- 真因：主服務 systemd `ProtectSystem=strict`，`ReadWritePaths` 只有 `/var/lib/dylan-s1`；`/mnt/hdd` 在 sandbox 內是唯讀 → 寫檔 OSError EROFS（errno=30）→ 503。
- 修正：`/etc/systemd/system/dylan-s1-non-ai-system.service.d/30-media-dir.conf` 加 `[Service] ReadWritePaths=/mnt/hdd/dylan-s1/media`（`RequiresMountsFor=/mnt/hdd` 不變）；寫檔失敗 journal 會多記 `errno=…`。
- 部署包 `stage/s1-a14-media-rw/`（只換 account_api.py＋drop-in＋重啟主服務；不動 DB／nginx／ingress／admin）。

## A15–A21（追加，2026-12-19 哈哈 6-11 頁檢討；已全部實作）
- **A15**：`POST /v1/accounts/dm/react {peer,seq,emoji}` → `{reacts:{seq:{contact:emoji}}}`（空 emoji 取消；不支援表情 400；DM 回包 `reacts` 同步）；`POST /v1/accounts/report {peer,seq,reason}` → `{ok:true}`（只寫 audit `reported`，不存內容）。**`/v1/accounts/notes` 未做**（App 先用本機）。
- **A16**：`POST /v1/accounts/dm`／群組 `kind=location` 原樣收發 `live`（bool）、`until`（ms int）、`session`（字串≤64）；舊欄位不變。
- **A17**：群組 JSON 加 `can_host`（`all|admin`，預設 all）、`pinned_samples`（陣列，限 samples：dinner/hiking/cycling/badminton/golf/care/custom）、`event_date`（ms int 或 `YYYY-MM-DD` 或 null）、`archived`＋`archived_at`；`POST /v1/talk/groups`、`/rename`、新 `POST /v1/talk/groups/<gid>/settings` 接受；`presence` 的 `group_invites[]` 每筆加 `kind`、`members_count`。
- **A18**：`GET /v1/talk/groups/join/<code>`（code＝群組 id）或 `POST /v1/talk/groups/preview {code}` → `{id,name,kind,from,from_name,members_count,members,invited_to_me}`（不加入）；`POST /v1/talk/groups/join {code}` → 群組 JSON（已封存 400「這個群組已封存」；活動團不檢查好友；已加入直接回）。
- **A19**：`POST /v1/talk/groups/<gid>/media`（同 A14 JSON base64 格式；吃 X-Account-Token、限成員）→ `{media_id,…}`；`GET /v1/talk/groups/<gid>/media/<id>` 與 `/thumb`（限成員，非成員 404）；群組 `POST /msg` 收 `kind:photo`＋`media_id`、`kind:video`＋`media_id`＋`dur`（驗自己的上傳且在該群組；回傳 media_id/dur/thumb）；群組 `kind:sticker` 收 `{pack,sticker}` 或 `"pack/sticker"`（驗 A12 分享包權限）；群組 `recall`／`react` 吃 X-Account-Token（沿用）；群組媒體檔存 `/mnt/hdd/dylan-s1/media/<owner>/<media_id>[.thumb]`，DB 加 `dm_media.group_gid`（migration 011）。
- **A20**：`GET /v1/talk/groups/<gid>/events` → `{events:[…]}`；`POST …/events` body `{title, sample?, sample_modules?/modules?, at?, poll?, invite_scope, invited?, place?, capacity?, fee?, min_people?, recurrence?, publish?}`（`publish:false` → draft；必填 title，invite_scope 預設 all）；`PATCH …/events/<eid>`（host/群管理者）；`POST …/events/<eid>/rsvp {answer:"yes"|"no"|"maybe", contact?}`（主辦人可改他人）；`POST …/reschedule {at|poll:true}`、`/cancel {scope:"this"|"series", reason（必填）}`、`/duplicate {at?}`（新場 open、帶清單、舊資料保留）、`/archive`（status archived＋archived_at）；定期（`recurrence:{freq:"weekly",weekday:0-6}`）建立時自動產生下一場並回 `next_event_id`；活動事件對 `POST …/events/<eid>/cancel` 等主辦人動作僅 host 或群 owner 可做（403）。A7 `next_event`/`pending` 仍保留（不含 cancelled/archived/draft）。
- **A21**：`GET /v1/talk/groups/<gid>/events/<eid>` 回 `attendees:{going,declined,waitlist,not_replied?(僅 host/owner 見名單；其他人只回 not_replied_count)}`、`packing`、`expenses`、`polls`、`photos`、`gps_share`（預設 `{active:false}`）、`fee_paid`、`meeting_at`、`archived_at`；`weather` 有存才回（不放假資料）。

## A22（追加，2026-12-19 哈哈 14:10；已做）
- **kind 收斂**：新建立只收 `friend`／`activity`（`family` → 400）；舊資料回傳 `family` 會正規化成 `friend`；`kind` 建後不可改（settings 改 kind → 400「群組種類不能改」）。
- **整團封存**：`POST /v1/talk/groups/<gid>/archive`（owner；非 owner 403）→ 群組 JSON `archived:true`＋`archived_at`(ms)；同時把該團未結束活動（`open`／`confirmed`／`draft`）改成 `archived`＋`archived_at`（已完成／取消維持）；`POST .../unarchive`（owner）→ `archived:false`、`archived_at:null`。`POST …/settings {archived:true|false}` 仍可用（true 同樣封存活動）。
- **封存唯讀**：訊息、RSVP、媒體上傳、改活動（PATCH／reschedule／cancel／duplicate 非 new_team／archive）、新邀請（add）、rename／settings、react、舊 A7 event／rsvp → 409「已封存，只能查看」；`GET` 群組／訊息／媒體／活動詳情照常可讀；封存後不再產定期下一場、不推播。
- **列表**：`GET /v1/talk/groups` 與 `presence` 的 `groups` 一律回全部（含 `archived:true`），App 自行分區／列記錄；`group_invites` 不含封存團。
- **再發起一次（封存團）**：`POST /v1/talk/groups/<gid>/events/<eid>/duplicate` body `{new_team:true, at?, name?}` → `{event, group}`：建新 `activity` 群組（新 gid、owner＝呼叫者需原團 owner／host、`name` 可用指定或 event title、`event_date=at`、`archived:false`），原團成員全部自動加入（`invited:[]`），複製活動設定（title／sample／place／packing／fee／capacity／recurrence／modules），新團活動 `status:"open"`；原團保持封存不變。封存狀態下允許呼叫（唯一例外）。不帶 `new_team` 的 duplicate 行為不變。

## A23（追加，2026-12-19 哈哈 18:50；已做）
- **建立投票**：`POST /v1/talk/groups/<gid>/events/<eid>/polls` body `{question, options:[text|{text,at}], kind?}`（host／owner，否則 403「只有主辦人或群管理者可以建立投票」）；`question` 去空白後 1–80 字；`options` 2–10 個、每項 1–40 字、去重空白；`kind` 預設 `"general"`，可 `"time"`（每項需 `at` ms 整數）；每活動最多 20 個投票；回 `{poll:{id,question,kind,options:[{id,text,votes:0,at?}],my_vote:null,closed:false,created_at}}`，寫進活動 `polls`。
- **投票**：`POST …/polls/<pid>/vote` body `{option_id}`（成員皆可）；重投改票只算最後一票；`closed:true` → 409「投票已截止」；不存在 → 404「找不到這個投票」；壞選項 → 400「投票選項不對」；回 `{poll:{…, votes/my_vote}}`。
- **截止／刪除**：`POST …/polls/<pid>/close`（host／owner）→ `closed:true`；`DELETE …/polls/<pid>`（host／owner）→ `{ok:true,deleted:<pid>}`。
- **事件詳情 `polls[]`**：每 option 補 `votes`（整數）；`polls[]` 每筆有 `my_vote`（呼叫者投的 option id 或 null）、`kind`、`created_at`、`closed`、`options`；舊投票缺 `votes` 視 0。
- **限制**：都要 `X-Account-Token`、限群組成員；一對一 → 400「一對一聊天沒有活動投票」；封存團 → 409「已封存，只能查看」。
- **尚未做（可選、不阻塞）**：`fee/pay`、`photos` 打卡、`gps_share` 寫入（A23 第 5 點）；App 目前維持只顯示。

## A23 第 5 點（追加，已做）
- **費用繳費**：`POST /v1/talk/groups/<gid>/events/<eid>/fee/pay` body `{amount?}`（成員）；`amount` 省略時用活動 `fee`（沒有則 0）、須 0–1,000,000；同一人重繳取代自己的金額不累加；`fee_paid`＝全員合計；回 `{event, fee_paid, amount, my_fee_paid}`；事件詳情另帶 `fee_paid`（合計）、`fee_payers:[{contact,name,amount}]`、`my_fee_paid`。
- **活動照片打卡**：`POST .../events/<eid>/photos` body `{media_id, caption?}`（成員）；media 必須是自己上傳到同一團的 A19 `photo` 媒體（別人的 → 403「不能傳送別人的媒體」、找不到 → 404「找不到這個媒體」、類型不符 → 400「媒體類型不符」）；同一 `media_id` 重複呼叫不重複加；每活動最多 200 張；回 `{photo:{id,media_id,by,at,width,height,thumb,caption?}, event}`；`event.photos[]` 帶相同欄位。
- **GPS 共享**：`POST .../events/<eid>/gps_share` body `{active:true|false, until?:ms}`（成員）；`active:true` 時 `until` 可省略或需為未來 ms（否則 400「共享時間不對」）；存 `{active, by, at, until?}`；`active:false` 清除為 `{active:false}`；到 `until` 後詳情視為 `active:false`；回 `{event, gps_share}`。
- 三者：都要 `X-Account-Token`、限群組成員、封存團 409「已封存，只能查看」、一對一 400。

## A24（追加，2026-12-19 哈哈 21:20；全部 module 已做）
規則照 A24 文件；以下是實作確認與細節：
- `GET /v1/talk/groups/<gid>/events/<eid>/deep` → `{deep:{schema:1, updated_at, <module>:{…}}}`；只回該活動 sample 對應那塊；`custom` 只回 `{schema,updated_at}`；封存團可讀；一對一 400「一對一聊天沒有深度專頁」。
- 寫入 `POST …/deep/<module>/<action>` → `{deep:{該 module 更新後區塊}}`（不是整包 deep）；封存團 409「已封存，只能查看」；module 與活動 sample 不符 → 400「這個活動沒有這種深度頁」；host/owner 限定動作非本人 403「只有主辦人或群管理者可以操作」；其餘成員可寫，物件記 `by`/`at`（ms）。名字皆為 `contact`（帳號 ID）＋`name`（顯示名稱，App fallback contact）。
- **badminton**：`setup {target,best_of,court,doubles}`（host/owner；target 1–99、best_of 1/3/5）、`venue_fee {amount}`（host/owner）、`next {sides:{a,b}, resting}`（host/owner；建新 match 並設 next_round）、`score {match_id, side, points?:1}`（任何成員；每局達 target 且差≥2 結束，`ends` 追加；`best_of` 勝場數到齊 `done:true`＋`ended_at`；`roster` played/wins/points 重算；完賽後 `next_round:null`＋`needs_rotation:true`）、`end {match_id}`（host/owner；done/ended_at、needs_rotation）；重複計分已結束 → 400「這場比賽已結束」、找不到比賽 404「找不到這場比賽」。
- **dinner**：`reservation {at?,party_size?,place?,held_until?}`（host/owner；at 過期或過去 → null；記 by/at_updated）、`dietary {tags,note?}`（自己，重送取代自己那筆、tags 去重）、`bill {items:[{label,amount}], total?, currency?}`（host/owner；total 省略＝items 加總；payers 保留）、`paid {amount}`（自己，重繳取代自己那筆）、`checkin {media_id, caption?}`（需自己上傳到同團的 A19 photo 媒體；別人的 403、找不到 404、同媒體不重複、上限 200）；`polls` 由 A23 端點建立，GET deep 時帶進 dinner.polls 並加 `scope:"dinner"`。
- **care**：`queue {current?,my_number?,eta_min?,clinic?,doctor?}`（支援局部更新；記 updated_at/updated_by）、`meds {name,dose,times?,note?}`、`meds/taken {id}`（找不到 404「找不到這個藥物」）、`orders {text}`、`duties {contact,role,note?}`（同 contact 取代）、`reminders {at,text}`。
- **cycling / hiking**：`report {speed_kmh?,distance_km?,elevation_m?,climb_m?,summit_pct?,heart_rate?,cadence?,power?,slope?,pace?,lag_m?,lat?,lon?}`（自己；可帶 `contact` 限 host/owner；同人 active session upsert，首次填 started_at；lat/lon 範圍驗證）、`finish {}`（自己 active:false，摘要進 finish 陣列；沒有 active session 404「還沒有開始回報」）。
- **golf**：`setup {teams:[{id,name,tee_time?,hole?,par?}], players:[{contact,group,handicap?}]}`（host/owner；保留同 contact 既有 strokes）、`stroke {hole,strokes}`（自己；累計桿數寫入 `strokes["<hole>"]`）、`next_hole {team?}`（host/owner；有 team 推進該組、省略推進全部，最多 18；找不到組 404「找不到這組」）、`finish {}`（host/owner；ended_at）。
- **family safety**：`GET /v1/talk/groups/<gid>/deep/safety` → `{safety:{statuses:[{contact,name,state,at,message?}], week:[7 天 "YYYY-MM-DD N 次"], next_appointments:[]}}`；statuses 以群組成員為底，尚未回報者 `state:"unknown"`、at null；`POST …/deep/safety/report {state:"ok"|"help"|"home", message?}`（自己；封存團 409；壞 state 400「狀態不對」；保留最近 500 筆）。
- 尚未有 action 的欄位：`care` 的 `next_appointments`（family safety 同）目前固定空陣列，沒有設定端點；其餘照文件形狀。

## A25（追加，2026-12-19 哈哈 23:05；已做；migration 012）
- **好友 QR／連結 token**
  - `POST /v1/accounts/friend-tokens {kind:"qr"|"link"}` → `{token, url, expires_at}`；`qr` 10 分、`link` 7 天；`url`＝`https://chat.bluemagpie.app/invite/<token>`；同帳號同 kind 建立時舊的立刻撤銷（revoked → 預覽 expired）。
  - `POST /v1/accounts/friend-tokens/pause {paused:true|false}` → `{paused}`（只影響 qr；link 不受暫停影響也不被撤銷）。
  - `DELETE /v1/accounts/friend-tokens` → `{ok:true}`（撤銷該帳號全部 token）。
  - `GET /v1/accounts/friend-tokens/<token>`（公開；可帶 X-Account-Token 判斷自己掃）→ **一律 HTTP 200**，`{contact, name, status:"ok"|"paused"|"expired"|"used", kind}`；`status` 判定順序：已撤銷／已過期 → `expired`；qr 且對方暫停 → `paused`；呼叫者就是 token 主人 → `used`；否則 `ok`；不存在／對方停用 → 404「找不到這個邀請」。
  - `POST /v1/accounts/friend-tokens/<token>/accept`（需 X-Account-Token）→ `{friends:[邀請者 contact], contact:邀請者 contact}`，同一交易寫雙向 `peers` 並 `TALK.reload_contacts()`；**token 不消耗**：qr 10 分內可多人掃、link 7 天內可多人用（依哈哈規則）。錯誤：暫停 qr → 403「對方已暫停讓人加好友」；已過期 → 410「邀請已過期」；已撤銷 → 410「邀請已失效」；自己掃自己 → 409「不能加自己為好友」（預覽為 `used`）；已是好友 → 409「你們已經是好友了」；不存在 → 404「找不到這個邀請」。
  - 公開落地頁：`GET /invite/<token>`（HTML，預覽邀請者名字／暫停／過期／自己的邀請；無效顯示「邀請連結無效」）。已更新兩個 ingress 閘道（S1_PREFIXES 加 `/invite/`、S1_PATHS 加 `/invite`）。
- **手機聯絡人比對**：`POST /v1/accounts/contacts/match {hashes:[sha256(E.164) hex, …]}`（最多 1000 個、每個 16–64 hex，大小寫皆收）→ `{matches:[{hash,contact,name}]}`；壞格式 400「電話雜湊不對」、超過 1000 400「格式不對」。**目前沒有任何來源寫入電話雜湊（registration 不收電話），所以 `matches` 會是空陣列**；資料表 `dylan_accounts.contact_hashes` 已備好，等之後有電話綁定再填。不存 raw 電話。
- **我的常用活動**：`GET /v1/accounts/prefs` → `{prefs:{favorites:[], updated_at:null|ms, has_favorites:false|true}}`（從未設定：`favorites:[]`、`updated_at:null`、`has_favorites:false`）；`PUT /v1/accounts/prefs {favorites:[…]}` → `{prefs:{favorites, updated_at, has_favorites:true}}`；keys 限 `ride,hiking,ball,golf,dinner,care,family`、依序去重、最多 4 個；未知 key → 400「不認識的活動」、超過 4 個 → 400「常用活動最多 4 個」、非陣列 → 400「格式不對」。
- 資料表：`friend_tokens`（只存 sha256 digest）、`friend_token_settings`（qr_paused）、`prefs`（favorites jsonb）、`contact_hashes`（預留）。migration 012 只新增表。

## A26（追加，2026-12-20 哈哈 01:05；已做；migration 013）
全部吃 `X-Account-Token`；錯誤 `{error:"中文"}`。通話與 signaling 都 **in-memory 不持久化**（重啟清空）；推播 token 存 DB。
- **撥打**：`POST /v1/accounts/calls` body `{to?|gid?, video?:bool}`（`to` 與 `gid` 二選一；`to` 必須是好友否則 403「只能打給自己的好友」；不能打給自己 400「不能打給自己」；`gid` 必須是成員、2–4 人，<2 400「群組人數不足」、>4 400「這個群組太大，先支援 4 人」；封存團不擋）→ `{call:{id,room,kind:"dm"|"group",to?,gid?,from,from_name,video,state:"ringing",members:[{contact,name,state:"joined"|"ringing"}],created_at,expires_at}}`；`expires_at - created_at = 60000`。
- **狀態機**：`ringing` → `active`（有人 answer）→ `ended`（一對一任一 hangup；群組最後一人離開）；`ringing` → `missed`（**60 秒**沒人接，**lazy 判定**：任何 GET／presence／action 存取時檢查，presence 長輪詢會在到期後 ≤1 秒回來）；`ringing` → `declined`（一對一被叫 decline）；`ringing` → `cancelled`（呼叫者 cancel）。群組：decline 只改該成員 `declined`、其他人照舊；全員 declined（剩呼叫者）→ `ended`；hangup 是該成員 `left`，還有其他 joined／ringing 就繼續（state active 或 ringing），最後一個走才 `ended`。成員 state 會出現 `joined`／`ringing`／`declined`／`left`／`missed`。
- **presence**：`POST /v1/accounts/calls/presence {wait?:20, live?:[ids]}` → `{calls:[…]}`：回「正在響我且我未回應」的來電 ＋ `live` 裡我還是成員的通話目前狀態（即使沒變也回，方便重連）；一開始就沒有響我的來電且 live 快照沒變就等最多 20 秒，有響我／有人 answer／decline／hangup／cancel／missed 或 live 清單狀態有變馬上回；最多 50 個 live id。
- **動作**：`POST …/calls/<cid>/answer`（被叫者 ringing→joined，call state active；非 ringing 409「這通電話已結束」／409「不能接聽這通電話」）、`/decline`、`/hangup`、`/cancel`（只有呼叫者、需 ringing，否則 403「只有撥打者可以取消」／409）；`GET …/calls/<cid>`（成員）→ `{call}`；非成員 403「你不在這通電話裡」、不存在 404「找不到這通電話」。
- **signaling**：`POST …/calls/<cid>/signal {to, signal:{type, sdp?, c?, mid?, idx?, text?, lang?}}` → `{ok:true, seq}`（`seq` 全域遞增）；`type` 限 `offer|answer|candidate|caption|bye`；offer/answer 需 `sdp`（≤64KB）、candidate 需 `c`（≤64KB）、caption 需 `text` 1–500 字＋可選 `lang`≤20；`to` 必須同通話成員、不能自己（400）；`to:"*"` 只限群組，送給其他 joined 成員（caption 廣播用；讀取時過濾 sender 自己）；通話已結束 409「這通電話已結束」。
- **收訊號**：`POST …/calls/<cid>/signals {after?:<seq>, wait?:20}` → `{signals:[{from,seq,signal,at}]}`；只回 `to=我` 或群組 `*`（不含自己送出的）；有新的就回，沒變等最多 20 秒；訊號 TTL 60 秒、每人每通話最多 256 筆（滿了丟最舊），不寫 DB。
- **ICE**：`GET /v1/accounts/calls/ice` → `{ice_servers:[…], ttl_sec}`；S1 有 STUN（UDP 3478）→ `{"urls":["stun:chat.bluemagpie.app:3478"]}`（`DYLAN_PUBLIC_STUN_PORT` 有設用該埠）；有 `DYLAN_CHAT_TURN_URL`／`DYLAN_CHAT_TURN_SECRET` 時另加短效 TURN 憑證（HMAC，`ttl_sec`＝憑證剩餘秒數）；兩者都沒有就 `ice_servers:[]`（App 走 P2P）。所需帳號憑證。
- **來電推播**：`POST /v1/accounts/push {platform:"fcm"|"apns", token, env?:"sandbox"|"prod", call?:true, video?:true}`→ `{ok:true}`； `token` 空＝取消該平台這帳號全部 token；同 token 會從其他帳號移除；壞平台 400「不認得的推播平台」；不印 token。新表 `push_tokens`（migration 013）。
- 建立 call 時對 ringing 對象推播（各自 `call` 開啟才送）：FCM 高優先 data `{type:"call", call_id, sender（＝from；push.py 因 FCM 保留字把 from 改名 sender，App 請讀 sender 或相容 from）, from_name, video:"true"|"false", kind, gid?}`、ttl 60s；APNs VoIP `{t:"call", cid, from, name, video:bool, gid?}`。S1 目前 `push/` 有設定才真的送（`PUSH.status`），沒設定或沒 token 就只靠 presence（不影響回包）。
- 不支援（第二階段）：錄音／逐字稿保存、車機／手錶、通話中邀第三人、>4 人群組、SIP/電信。群組每通話最多 2–4 人；mesh 由 App 處理，S1 只轉 signaling。

## A26 修正（2026-12-20 哈哈回報三點）
1. **群組第二人接聽 409**：已修。`answer` 現在接受「成員 state=ringing 且 call state ∈ {ringing, active}」，接聽後成員 joined、call 維持 active；只有 `ended`／`cancelled`／`missed`／一對一 `declined` 才回 409「這通電話已結束」；非 ringing 成員（已 joined／declined／left）回 409「不能接聽這通電話」。群組 3 人第二、第三人接聽已加 e2e／單元測試。
2. **ICE 空陣列**：已修。S1 的 `dylan-s1-turn`（coturn）已有 STUN UDP 3478；`GET /v1/accounts/calls/ice` 現在**預設公告** `{"urls":["stun:chat.bluemagpie.app:3478"]}`（`DYLAN_PUBLIC_STUN_PORT` 可改埠、`DYLAN_ICE_STUN=0` 可關）；部署腳本會讀 `/etc/dylan-s1-turn/turn.conf`，若啟用 `use-auth-secret`＋`static-auth-secret`，自動把 `DYLAN_CHAT_TURN_URL=turn:<realm>:<port>?transport=udp` 與 `DYLAN_CHAT_TURN_SECRET` 寫入 `/etc/dylan-s1/non-ai.env`（不顯示密鑰），ICE 會多一筆 TURN 短效 HMAC 憑證（`username: <expires>:<contact>`、`credential`、`ttl_sec`＝憑證剩餘秒數）。若 turn.conf 不是共用密鑰模式就只公告 STUN（部署輸出會寫「只公告 STUN」）。
3. **來電推播（更正）**：依 `交接/DYLAN_S1_MIGRATION_REPORT.md`，S1 的 APNs／FCM 正式配置已安裝在私有服務目錄（`/var/lib/dylan-s1` 是 service 專用 0700，先前 ls 失敗誤判為沒有）。journal 證實既有 talk 推播正常：`push: apns/prod ring … → ok`（12-19 10:26）。所以**不用等金鑰**：App 只要呼叫 `POST /v1/accounts/push` 登記 FCM／APNs token，帳號模式來電推播就會用同一組設定送出。FCM data 讀 `sender`（`from` 經 push.py 改名）；APNs VoIP `{t:"call",cid,from,name,video,gid?}`。待驗：用正式 App 登記 token 後在背景／關閉狀態測一對一與群組來電響鈴（報告列為「來電推播需另驗」）。
4. 提醒：群組通話中 Dylan 掛斷後，其他仍在 ringing 的成員維持 ringing 到 60 秒 lazy missed（符合原規則，未變更）。

## A27（追加，2026-12-20 11:05 哈哈；已做；migration 014）
1. **對講機 ptt 訊號**：`POST /v1/accounts/calls/<cid>/signal` 接受 `signal.type="ptt"`、body `{type:"ptt", state:"start"|"stop"}`；轉送規則同 caption（`to` 必須同通話成員、不能自己；群組 `to:"*"` 送其他 joined；讀取不含 sender；TTL 60 秒／每人每通話 256 筆；通話結束 409「這通電話已結束」）；`state` 非 start/stop → 400「訊號格式不對」。`signals` 回傳的 `signal` 就是 `{type:"ptt", state:"start"|"stop"}`。
2. **鈴聲設定同步**（新表 `sound_prefs`，migration 014，一帳號一列 jsonb）：
   - `GET /v1/accounts/sound-prefs`（X-Account-Token）→ `{sounds:{call:"magpie", msg:"chirp", remind:{safety:"alarm",meet:"horn",care:"dingdong",vote:"wood3",suggest:"chime"}, targets:{}, labels:{}, vib:"rhythm", night:true, fade:true, own:[], updated_at:null, has_sounds:false}}`；從未設定 `has_sounds:false`、`updated_at:null`；有設定回存的值＋`updated_at`(ms)、`has_sounds:true`。
   - `PUT /v1/accounts/sound-prefs {sounds:{…}}` → 同形狀（`has_sounds:true`、`updated_at` ms）；只收白名單欄位（`updated_at`／`has_sounds` 若回傳會忽略）：
     - `call`：內建 call 清單 `magpie/morning/stream/wave/gong/silent` 或自己的 `own` id（不是 `default`）；否則 400「不認識的聲音」。
     - `msg`：`chirp/drop/wood/chime/silent`；否則 400「不認識的聲音」。
     - `remind`：key 限 `safety/meet/care/vote/suggest`（缺的補預設），值限 `alarm/horn/dingdong/wood3/chime/silent`；`safety:"silent"` → 400「平安異常不能設靜音」；未知 key → 400「鈴聲設定不對」。
     - `vib`：`rhythm/strong/light/off`；`night`／`fade`：bool。
     - `targets`：key 限 `c:`／`g:` 開頭（2–100 字），值限內建 call 清單、`"default"`、或自己的 `own` id；查無 → 400「不認識的聲音」。
     - `labels`：key 同樣 `c:`／`g:`，值字串≤40 字（顯示用名字）。
     - `own`：最多 10 個、`{id,name}`（id 1–64 字英數._-、name 去空白後 1–24 字、id 不重複），只存 id／名字（音檔不上傳）。
     - 其他格式／未知最上層欄位 → 400「鈴聲設定不對」。

## A28（追加，2026-12-20 12:10 哈哈；已做；無 migration）
- `POST /v1/accounts/calls/<cid>/signal` 接受 `signal.type="reaction"`，body `{type:"reaction", id}`；`id` 限 `heart`／`laugh`／`party`／`got_it`／`again`／`slower`（其他或缺少 id → 400「訊號格式不對」）。
- 轉送規則同 caption／ptt：`to` 限同通話成員或群組 `"*"`（送其他 joined、不含 sender 自己）；TTL 60 秒、每人每通話 256 筆；通話結束 409「這通電話已結束」。

## A29（追加，2026-12-20 12:20 哈哈；已做；無 migration）
- `POST /v1/accounts/calls/<cid>/signal` 接受 `signal.type="board"`：`{type:"board", op:"show"|"image"|"mark"|"clear"|"end", board, page?, i?, n?, d?, x?, y?, u?, v?}`。
- 驗證：`op` 限五種；`board` 字串 1–100 字；`page` 若給需字串 ≤300；`i`／`n` 若給需整數；`image` 需 `d` 非空字串 ≤64KB（4,000 字分片可）、`i<n`（0–10000）；`mark` 的 `x/y/u/v` 若給需有限數字；壞格式 → 400「訊號格式不對」。單筆有 64KB 上限空間，8KB 以上沒問題（HTTP body 上限遠高於此）。
- 轉送規則同 caption／ptt／reaction：`to` 限同通話成員或群組 `"*"`（送其他 joined、不含 sender）；TTL 60 秒、每人每通話 256 筆；通話結束 409「這通電話已結束」。

## A30（追加，2026-12-20 12:45 哈哈；已做；與 A31 同批；migration 015）
- 自動通話紀錄（每位成員一列，寫在 `dylan_accounts.call_log`；`answered→active` 就寫、之後 ended／declined／missed／cancelled 更新）：`{id, call_id, member_contact, peer?, gid?, from(發起者), name, kind:"voice"|"video", ptt, dir:"missed"|"in"|"out"|"out_missed"|"declined", at(開始ms), dur_sec, ring_sec, participants, translated, returned:false, reminded:false}`。一對一：caller 未接通時 `out_missed`、callee 未接 `missed`、拒接 `declined`。群組：發起者 `out`、接聽 `in`、拒接 `declined`、未接 `missed`；`peer` 為 null、`from` 是發起者、`name` 是群名。
- `GET /v1/accounts/call-log?filter=all|missed|in|out&q=&before=&limit=` → `{entries:[…], missed_unreturned:N}`（新到舊；只回自己的列；missed 含 missed＋out_missed、in 含 in＋declined；群組不洩漏其他人的列）。
- `POST /v1/accounts/call-log/<id>/returned {returned?}`（預設 true）、`POST /v1/accounts/call-log/<id>/reminded`；`POST /v1/accounts/calls` 撥出時，同 peer 的未接（含對方的 missed）自動 `returned=true`；群組撥出清自己的未接。
- Timeline：`GET /v1/accounts/dialog/<peer|gid>/timeline` → `{target, is_group, timeline:[{kind:"message",at,msg},{kind:"call",at,call}]}`（新到舊反過來由 App 決定，目前 at 升序）。
- 未接推播沿用 A26 push 機制（S1 push 尚未設定，未送）。

## A31（追加，2026-12-20 17:30 哈哈；已做；與 A30 同批；migration 015）
- 解除好友：`POST /v1/accounts/friends/remove {peer, delete_history}` → `{ok:true}`；雙向刪 peers、不通知、共同群組不動；之後非好友 DM → 403「不是好友」（紀錄保留；delete_history 由 App 本機隱藏）。
- 封鎖：`POST /v1/accounts/blocks {peer}` → `{ok:true}`；`GET /v1/accounts/blocks` → `{blocks:[{contact,name,at}]}`；`DELETE /v1/accounts/blocks/<contact>` → `{ok:true}`。封鎖後雙方好友清單互相隱藏（二選一：採「一併隱藏」）、DM／通話／邀請／QR 比對視為找不到／送不到（不回「你被封鎖」）、被封者無通知、共同群組訊息照常、解除封鎖不自動加回好友。
- 退出群組：`POST /v1/talk/groups/<gid>/leave {reason?, delete_history}` → `{ok:true}`；owner 打這支 → 409 `{error:"owner_must_transfer_or_dissolve"}`；移出 members、timeline 系統訊息 `kind:"leave", who, whoName, text`、events 的 confirmed 取消該人；之後清單／長輪詢不再回該群。
- 轉讓：`POST /v1/talk/groups/<gid>/transfer {to}` → `{ok:true, group}`；只有現任 owner（403）、to 需現有成員（400）；寫系統訊息 `kind:"transfer"`；原 owner 之後可 leave。
- 解散：`POST /v1/talk/groups/<gid>/dissolve {reason?, delete_history}` → `{ok:true, group}`；只有 owner（403）；`archived:true`＋`dissolved:true`＋`dissolved_at`，未結束活動 archived、系統訊息 `kind:"dissolve"`；資料列／投票／媒體／AA 全保留唯讀、不可復原（unarchive／settings archived:false → 409「已解散，不能復原」）；`GET /v1/talk/groups` 仍回該團並帶 `dissolved:true` 供 App 挪到記錄。

## A32（2026-12-20 18:20 哈哈；已做；migration 016）
- `POST …/deep/hiking/report` 白名單新增：`alt, dist_km, remain_km, climb_m, remain_climb_m, hr, hr_max, hr_zone(1–5), steps, kcal, moving_sec, elapsed_sec, rest_sec, split:[{km,pace}](≤10), pace, summit`；session 帶回，舊欄位照收。
- `finish` 的 summary 加上 alt／dist_km／steps／kcal／hr_max／elapsed_sec 等（有就帶）。
- `POST …/deep/hiking/rest {on}` → session `resting`；`POST …/deep/hiking/summit {lat?,lon?}` → session `summit_at`（＋`summit:true`）。
- `POST …/deep/hiking/nudge {to, kind:"sweep"}`：呼叫者與 to 都要是 going；寫在群組 nudges、不進 timeline；`POST /v1/talk/presence` 回 `nudges:[{id,from,fromName,kind,at,gid,eid}]`（只給被提醒者）；`POST …/dead/hiking/nudge/<id>/ack`（實際路徑 `…/deep/hiking/nudge/<id>/ack`）清除。
- `POST …/deep/hiking/broadcast {media_id, dur_sec}` → 群組訊息 `kind:"hiking_voice"`（media_id、dur、width、height、thumb）；語音用 A19 群組媒體上傳 `kind:"voice"`、mime audio/mp4（m4a）等 ≤10MB；migration 016 放寬 dm_media kind 檢查加 `voice`；deep.hiking.broadcasts 留紀錄。
- `GET …/events/<eid>` 仍帶 `place:{name,lat,lon}`。

## A33（2026-12-20 19:15 哈哈；已做；與 A32／A34 同批）
- `POST /v1/talk/groups/<gid>/appointments {title, at(ms), note?, who?}`（群組成員；title 1–80、note≤200、who 需成員或 null；最多 20 筆）→ `{ok:true, appointment:{id,title,at,note,who,made_by,created_at}, safety}`；`GET …/deep/safety` 的 `next_appointments` 只回 `at >= now-1d`、依 at 排序、最多 12 筆。
- `statuses[].batt`：0–100 或 null；`POST …/deep/safety/report` 可帶 `batt`（0–100）；`state` 多接受 `out`。
- `GET …/deep/safety?week=1` 加 `week_food`（目前回 `{}`；尚無群組飲食聚合資料）。

## A34（2026-12-20 15:40 哈哈；已做；與 A32／A33 同批）
- `GET /v1/talk/groups/<gid>/board` → `{posts:[{id, by, byName, at, kind:"food"|"text"|"photo", text, kcal?, protein?, media_id?, width?, height?, thumb?, lat?, lon?}]}`（新到舊；成員可讀，封存可讀；群組一對一沒有佈告欄）。
- `POST …/board {kind, text, kcal?, protein?, media_id?, lat?, lon?, public_nutrition, public_place}`（成員；text≤500，food/text 不可空；kcal/protein 只在 public_nutrition=true 回；lat/lon 只在 public_place=true 回；media_id 需自己上傳到同團的 A19 照片）；回 `{ok:true, post}`。
- `DELETE …/board/<id>`（作者或 owner；否則 403；找不到 404）→ `{ok:true, deleted}`。
- 佈告欄與群組對話分開（貼文不會多一則 msg）；每團上限 500 篇。
