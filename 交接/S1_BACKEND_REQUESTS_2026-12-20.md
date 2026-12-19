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

## A26（2026-12-20 哈哈，Dylan 同意）：S1 帳號模式的語音通話與視訊通話（一對一＋群組）

背景：現在「語音／視訊通話」只走舊「大D主機配對」那條（App `V2RealCall` → `RemoteTalk`／`ChatDirectVideo`，需 `TalkStore.bases` 主機通話身分）；S1 帳號模式（X-Account-Token）沒有任何通話、來電、signaling、推播端點，`AccountConversation` 頂欄也先藏起來（程式註解 P0-3）。Dylan 要做帳號模式的語音＋視訊通話。App 端等這份上線後接（AudioManager/WebRTC 引擎 App 已有，缺 S1  Signaling／來電／推播）。

共同規則：全部吃 `X-Account-Token`；只限好友（一對一）或同群成員（群組）；失敗回 `{error:"中文"}`；封存團不影響通話（通話是即時，不是訊息）；不吃 `X-Contact-Token`。名字欄位一律 `contact`（帳號 ID）＋`name`（顯示名）。

### 1) 撥打與來電
- `POST /v1/accounts/calls` body `{to?:"<contact>", gid?:"<gid>", video:true|false}`（to 與 gid 二選一；to 必須是好友、gid 必須是成員；gid 只能 2–4 人團先支援群組通話，超過回 400「這個群組太大，先支援 4 人」）→ `{call:{id, room, kind:"dm"|"group", to?, gid?, from, from_name, video, state:"ringing", members:[{contact,name,state:"joined"|"ringing"}], created_at, expires_at}}`。呼叫者自動 joined；對方（或群組其他成員）ringing；ringing 最多 60 秒未接 → state `"missed"`（由伺服器或後續查詢判定，請寫明）。
- 來電長輪詢：`POST /v1/accounts/calls/presence` body `{wait?:20, live?:["<call id>", …]}` → `{calls:[{id, room, kind, to?, gid?, from, from_name, video, state, members, created_at}]}`：回「正在響我、且我還沒回應」的來電＋我 `live` 清單裡狀態有變的通話（有人加入／接通／拒接／掛斷／未接）；沒變就等最多 20 秒（跟舊 `/v1/talk/presence` 同模式）。
- `POST /v1/accounts/calls/<cid>/answer`（被叫者）→ `{call:{…state:"active", members:[…joined]}}`；`POST …/decline`（被叫者，一對一→ state "declined"，群組→該成員 "declined"，其他人還在響／進行照舊）→ `{call}`；`POST …/hangup`（任何人：一對一→ state "ended"；群組→自己 leave；最後一人走就 "ended"）→ `{call}`；`POST …/cancel`（呼叫者在 ringing 中取消）→ `{call, state:"cancelled"}`；`GET /v1/accounts/calls/<cid>`（成員）→ `{call}`（重連用）。
- 群組 4 人內 mesh：每位加入者對每位 joined 者各自 WebRTC 連線（App 自己處理），S1 只轉 signaling。

### 2) WebRTC signaling（不持久化，短效）
- `POST /v1/accounts/calls/<cid>/signal` body `{to:"<contact>", signal:{type:"offer"|"answer"|"candidate"|"caption"|"bye", sdp?, c?, mid?, idx?, text?, lang?}}` → `{ok:true, seq}`：只轉給 `to`（同通話成員）；offer/answer 的 sdp 長度上限 64KB；candidate 同上限；`caption`＝即時字幕（text ≤ 500、lang），讓對方 App 翻譯顯示（語音通話翻譯用；不強制，群組可廣播：`to:"*"` 轉給其他 joined 成員）。訊號 TTL 60 秒、每人最多排 256 筆，滿了丟最舊（跟舊 direct_signals 一樣，不寫 DB）。
- 收訊號：`POST /v1/accounts/calls/<cid>/signals` body `{after?:<seq>, wait?:20}` → `{signals:[{from, seq, signal, at}]}`：長輪詢（有新的就回，沒變最多等 20 秒）；只回 `to=我` 或 `to="*"` 的。
- ICE：`GET /v1/accounts/calls/ice` → `{ice_servers:[{urls:[…], username?, credential?}], ttl_sec}`（若 S1 有 TURN／STUN；沒有就回 STUN-only 或空陣列、App 走 P2P，請寫明哪一種）。

### 3) 來電推播（App 不在前景也要響）
- `POST /v1/accounts/push` body `{platform:"fcm"|"apns", token, env?:"sandbox"|"prod", call?:true, video?:true}`（`token` 空＝取消；`call:true` 收來電推播）→ `{ok:true}`；不打 token 到 log。
- 伺服器在建立 call 時對 ringing 對象推播：FCM high-priority data `{type:"call", call_id, from, from_name, video, kind, gid?}`（Android 用高優先權通知；App 已在前景就收 presence 就好）／APNs VoIP（沿用 `push.py` 的 APNs 設定，payload `{t:"call", cid, from, name, video, gid?}`）——S1 目前只有 APNs/ FCM 給舊 talk 用（`/v1/talk/push`），帳號模式請另存一份帳號推播 token（表 `account_push_tokens`，migration 013）。沒有推播 token 的人就只靠 presence 長輪詢（App 在前景時）。

### 4) 先不做（列第二階段，App 先不接）
- 通話錄音／逐字稿保存到記錄（App 端先本地存）；車機語音通話；手錶通話；通話中邀請第三人；超過 4 人群組通話；SIP/電信整合。

### 優先序與回覆
1. calls 撥打／presence／answer／decline／hangup／cancel／GET（含群組）→ 2. signal/signals 長輪詢＋ICE → 3. push（FCM 先、APNs 可後）。每段上線請寫明：端點、欄位、狀態機（ringing→active→ended/declined/cancelled/missed）、錯誤碼，以及「ringing 幾秒算 missed」「presence 回的 calls 是全部還在響的還是只回 live 有變的」這兩個細節。

## A26 實測回報（2026-12-20 10:50 哈哈；App 已接、Fold5 已驗，三點請小福看）

已驗 OK（API＋Fold5）：
- 一對一：Dylan 撥阿三 → test3 presence 看到 ringing（from_name Dylan）→ test3 answer → Dylan presence active（雙方 joined）→ Dylan 送 offer（3682 字）＋candidates，test3 `/signals` 收到；test3 hangup → Dylan 收到 `ended`、App 顯示「對方已掛斷」。
- 來電：test1 撥 Dylan → Fold5 全螢幕來電（阿明 語音通話）→ 接聽 → active、offer＋candidates 送到 test1；test1 hangup → App 收掉。
- 視訊：Dylan 撥阿三 video:true → test3 presence `video:true`、answer 後收到 offer（SDP 有 `m=video`）。
- 群組：Dylan 在 4 人「測試群組」按通話 → test1/2/3 都 presence ringing、`from_name: Dylan`；test1 answer → active（阿明 joined，阿美／阿三 ringing）→ Dylan 送 offer 給阿明（test1 收到 seq 17 offer＋6 candidates）。

請小福確認／修：
1. **群組第二人接不起來**：test1 已 answer、call 已是 `active` 後，test2 對同一通 `POST /v1/accounts/calls/<cid>/answer` 回 **409「這通電話已結束」**（實際通話還 active、members 阿美還是 ringing）。規格寫「answer（被叫者 ringing→joined，call state active）」，看起來實作把「call 不是 ringing」擋掉了 → 群組通話只能一人接。請讓「成員 state=ringing 且 call state∈{ringing,active}」都能 answer；只有 ended/cancelled/missed/declined（一對一）才 409。錯誤字也請改成「這通電話已結束」只在真的結束時。
2. **ICE 空陣列**：`GET /v1/accounts/calls/ice` 回 `{ice_servers: [], ttl_sec: 3600}`（S1 沒設 STUN/TURN env）。同網段 host 候選還能通，跨網（行動網路）大概連不上；請看 S1 要不要開 STUN（udp 3478）＋TURN（`DYLAN_CHAT_TURN_URL/SECRET`，用短效 HMAC 憑證）。
3. **來電推播**：S1 `/var/lib/dylan-s1/push` 還沒 fcm.json／apns.json，所以背景來電目前只靠 App 前景 presence；App 這頭等 push 好了再加登記 token（POST /v1/accounts/push，FCM data 讀 `sender`）。

（另外：Dylan 掛斷群組後，其他仍在 ringing 的成員會等 60 秒 lazy missed；沒問題，只是提醒。）

## A27（2026-12-20 11:05 哈哈；Dylan 附 delta「鈴聲／提醒音／對講機」）：鈴聲設定同步＋對講機 signalling

### 1) 訊號類型加 `ptt`（對講機頻道占用，App 已送但 S1 目前回 400「訊號格式不對」）
- `POST /v1/accounts/calls/<cid>/signal` 的 `signal.type` 多一種 `"ptt"`，body `{type:"ptt", state:"start"|"stop"}`（不需其他欄位）。
- 轉送規則跟 caption 一樣：`to` 必須同通話成員、不能自己；群組 `to:"*"` 送其他 joined 成員；讀取時不含 sender 自己；TTL 60 秒／每人 256 筆不持久化；通話結束 409。
- 用途：按住說話送 `start`，放開送 `stop`；對方收到 `start` 顯示「XX 正在說話」並鎖住按鈕（一次一人不蓋台），收到 `stop` 解鎖。App 已實作送出＋接收＋嗶聲；S1 放行後即可跨裝置。

### 2) 鈴聲設定跨裝置同步（delta：「正式版鈴聲設定依用戶持久保存、跨裝置同步」）
- `GET /v1/accounts/sound-prefs`（X-Account-Token）→ `{sounds:{call:"magpie", msg:"chirp", remind:{safety:"alarm",meet:"horn",care:"dingdong",vote:"wood3",suggest:"chime"}, targets:{"c:<contact>":"morning","g:<gid>":"gong"}, labels:{"c:<contact>":"阿明"}, vib:"rhythm", night:true, fade:true, own:[{id:"own…", name:"名稱"}], updated_at:null|ms, has_sounds:false|true}}`（從未設定：預設值＋has_sounds:false）
- `PUT /v1/accounts/sound-prefs {sounds:{…同上…}}` → `{sounds:{…, updated_at, has_sounds:true}}`；只收白名單：
  - call ∈ 內建 call 清單＋`own*` id；msg ∈ chirp/drop/wood/chime/silent；remind key 限 safety/meet/care/vote/suggest，值 ∈ remind 清單（`safety` 不可 `"silent"`，否則 400「平安異常不能設靜音」）；vib ∈ rhythm/strong/light/off；night/fade bool；targets 的 key 限 `c:`/`g:` 開頭，值 ∈ 內建 call 清單或 `default` 或自己的 `own*` id（不可指向別人的音檔 id；查無 → 400「不認識的聲音」）。
  - `own` 只同步「名字」與 id（音檔依規格只存在手機、不上傳）；最多 10 個，name 1–24 字。
  - 表 `sound_prefs`（migration 014，一帳號一列 jsonb）；`has_sounds` 區分從未設定（App 才不會用預設覆蓋本機自訂）。
- 沒同步前 App 只存本機 `dylan_sounds`（已可離線用）；上線後 App 登入時 GET（has_sounds 才套用）＋每次改設定 PUT。

## A28（2026-12-20 12:10 哈哈；接 A26／A27）：通話訊號再加 `reaction`（視訊快捷反應）
- `POST /v1/accounts/calls/<cid>/signal` 的 `signal.type` 再多一種 `"reaction"`，body `{type:"reaction", id:"heart"|"laugh"|"party"|"got_it"|"again"|"slower"}`（只有 id）。
- 轉送規則跟 caption／ptt 一樣（to 限同通話成員／群組 `"*"`、不含 sender、TTL 60 秒、通話結束 409）。
- App 已實作送出（`AccountCall.sendReaction`）＋接收（`onSignal "reaction"` → 畫面上方 emoji／片語橫幅、浮動視窗 emoji 閃一下、送出端本機先顯示）。
- 現況實測：`{"type":"reaction","id":"heart"}` 回 **400「訊號格式不對」**（`ptt` 一樣，見 A27）→ 跨裝置的快捷反應、對講機頻道狀態都等 S1 放行。

## A29（2026-12-20 12:20 哈哈）：通話訊號再加 `board`（視訊畫布：一起看照片、圈選）
- `POST /v1/accounts/calls/<cid>/signal` 的 `signal.type` 再多一種 `"board"`，body 是 JSON：`{type:"board", op:"show"|"image"|"mark"|"clear"|"end", board, page?, i?, n?, d?, x?, y?, u?, v?}`。
- 轉送規則跟 caption 一樣（to 限同通話成員／群組 `"*"`、不含 sender、TTL 60 秒不持久化、通話結束 409）。
- 大小：`image` 分片 base64 每片 4,000 字（一張照片約幾十片），單筆 signal 請容許 ≥ 8KB（現在 offer SDP 已超過，應該沒問題，但請確認上限與速率限制）。
- 用途：視訊中「🖼 畫布」選照片（最多 10 張）→ 分享者送 show＋image 分片；雙方畫紅線（mark）、清除（clear）、換頁（show）、結束（end）。參加者的 mark 只送回分享者，由分享者轉給其他人。
- 現況：App 已實作全部傳送／接收；S1 放行後即可跨裝置一起看照片圈選（本機端分享、換頁、畫線、清除、結束已可操作）。

## A30（2026-12-20 12:45 哈哈；Dylan 附 delta「未接來電與通話紀錄」）：通話紀錄（跨裝置保存＋聊天串 timeline）
App 已先做本機版（`AccountCallLog`：每一通未接／已接／撥出／拒接、語音／視訊／對講機、時長、響鈴秒數、是否已回撥、翻譯旗標、群組人數；通話紀錄頁、對話頁未接列、對話串小卡、對話列表紅字、建議欄提醒一次、徽章都讀這份）。要跨裝置一致（換手機／另一台也要看得到未接與紀錄）請 S1 加：
1. 自動記錄：通話狀態轉換（answered→active、ended、declined、missed、cancelled）時，對「每位成員」寫一列通話紀錄：`{id, call_id, member_contact, peer?, gid?, name, kind:"voice"|"video", ptt:bool(收到 ptt start 過), dir:"missed"|"in"|"out"|"out_missed"|"declined"（依 member 視角）, at(開始ms), dur_sec(接通秒數), ring_sec(響鈴秒數), participants(群組人數), translated:bool(有 caption 過), returned:false}`；一對一缺席（對方沒上線）也要寫 caller 端 `out_missed`、callee 端 `missed`。
2. 查詢：`GET /v1/accounts/call-log?filter=all|missed|in|out&q=&before=&limit=` → `{entries:[…], missed_unreturned:N}`；排序新到舊。
3. 回撥清除：`POST /v1/accounts/calls`（撥出）時，若同 peer/gid 有 `missed && !returned`，自動設 `returned=true`；另 `POST /v1/accounts/call-log/<id>/returned` 供單筆標記。
4. 聊天串 timeline：DM（`/v1/accounts/dm`）與群組（`/v1/talk/groups/<gid>`）的訊息列表要能含通話事件（`kind:"call"`，帶上面的紀錄欄位；或給 `GET /v1/accounts/dialog/<peer|gid>/timeline` 合併訊息＋通話），不然 App 只能用本機紀錄拼（現在就是）。
5. 建議欄未接提醒「只提醒一次」：App 端目前本機記 `reminded`；若要跨裝置一致可回 `reminded:bool` 欄位＋ `POST /v1/accounts/call-log/<id>/reminded`（可選）。
6. 群組通話「只顯示誰發起、幾人參加、不公開誰沒接」：查詢別人的成員狀態請只回發起者與參加人數，member 層級的 missed 清單只回自己的那列。
7. 未接推播（背景／離線）：沿用 A26 的 push（FCM/APNs，push 尚未設定）——missed 事件送「{name} 來電未接（語音/視訊）」。

## A31（2026-12-20 17:30 哈哈；Dylan 附 delta「解除好友・退群刪群」14:19）：解除好友／封鎖／退群／轉讓／解散（P0-1 帳號＋P0-4 群組的真實權限）
App 已照預覽 12「解除好友・退群刪群」做好整頁（入口：好友頁各區「管理」、好友群／活動團首頁「群組管理」、聊天室 ⋮、「我的」；確認卡講清通知誰、紀錄留不留、能不能復原；危險動作用淡紅）。目前實測 S1 沒有這些端點（App 收到 404 會顯示「S1 後端還沒開放這個動作」、不改任何資料，**不假裝成功**）。要真的做出權限，請加：
1. **解除好友**：`POST /v1/accounts/friends/remove`（X-Account-Token）body `{peer, delete_history:bool}` → 200 `{ok:true}`。做兩件事：把 `friends` 的雙向關係刪掉（兩邊好友清單同步消失）；**不推播、不寫任何通知給對方**；共同群組不動（members 照舊）；`delete_history:false` 時 DM 紀錄保留（後續 `/v1/accounts/dm` 不再接受非好友互傳，回 403「不是好友」）。
2. **封鎖**：`POST /v1/accounts/blocks` body `{peer}` → 200 `{ok:true}`；`GET /v1/accounts/blocks` → `{blocks:[{contact, name, at}]}`；`DELETE /v1/accounts/blocks/<contact>` → `{ok:true}`。封鎖後：對方 `POST /v1/accounts/dm`、`POST /v1/accounts/calls`（to=被鎖者）、好友邀請（`invites`）、搜尋／QR 比對（A25）一律當作「找不到／送不到」（403 或空結果均可，但**不要**回「你被封鎖」）；被封者**不收到任何通知**；共同群組的群組訊息照常；解除封鎖**不自動加回好友**。被封鎖者查 `friends` 也要看不到被封鎖者嗎？請照你的資料模型：保留好友列但擋通訊，或一併隱藏，二選一並回覆。
3. **退出群組**：`POST /v1/talk/groups/<gid>/leave` body `{reason?, delete_history:bool}` → 200 `{ok:true}`。權限：只有自己（owner 打這支回 409 `{error:"owner_must_transfer_or_dissolve"}`）。做：把該成員從 `members` 移到「已退出」（或移除），在群組 timeline 寫一則系統訊息 `kind:"leave", who, whoName`（App 既有「{0} 離開群組」），之後 `/v1/talk/groups` 清單與長輪詢對他不再回這個群；活動 `attendees.going` 自動取消一筆；**不**自動讓他變成任何人的好友。`delete_history:true` 時可只記旗標（App 端本機隱藏）。
4. **轉讓群主／主辦人**：`POST /v1/talk/groups/<gid>/transfer` body `{to:<contact>}` → 200 `{group}`（owner 改成 to）。權限：只有現任 owner；to 必須是目前 `members` 裡的人；否則 403／400。做：`owner=to`，timeline 寫系統訊息（可加 `kind:"transfer"`，或沿用 `rename` 風格；App 已支援 fallback 文字）＋推播全群「群主已轉讓」。轉讓後原 owner 就是一般成員、可以 `leave`。
5. **解散全群**：`POST /v1/talk/groups/<gid>/dissolve` body `{reason?, delete_history:bool}` → 200 `{ok:true}`。權限：只有 owner（其他人 403）。做：`archived:true`＋`dissolved_at`（或新增 `dissolved:true` 欄位；**不要真的刪資料列**，佈告、活動、投票、媒體都留著給每個人「記錄」唯讀讀取），所有未結束活動一併 `archived`；對全體成員寫系統通知（可用現有 `push`；沒有 push 也要在下次 `GET /v1/talk/groups` 回 `dissolved:true`），`GET /v1/talk/groups` 對非 owner 可不列（或列 archived 由 App 挪到記錄）。解散**不能復原**。AA（聚餐 deep 的 bill/payers）紀錄不要跟著刪。
6. 回應建議：每一支成功都回 `{ok:true, ...}`；失敗用現有的 `{error:"代碼"}`＋ HTTP 4xx（App 會看 404/405 顯示「還沒開放」、403 顯示權限不足）。
7. 驗收（delta 要求兩支手機）：解除好友後對方 `GET /v1/accounts/friends` 同步消失且**沒有任何通知**；退群後 `GET /v1/talk/groups` 不再列、長輪詢不再收新訊息；解散後每位成員收到通知（或下次拉清單看到 dissolved）；owner 打 leave 被拒、transfer 後才可 leave。App 這一頁的每個確認卡都已可用；S1 這幾支一上線就直接通。

## A32（2026-12-20 18:20 哈哈；Dylan「做登山儀表深度」）：deep.hiking 補手錶資料＋私下提醒／語音廣播（預覽 data-screen="hiking"）
App 已把「登山儀表」改吃真資料（`LiveDeepHiking`：sessions/finish、report/finish，單人／群組切換在 Logo 行），Fold5 實測：手機 GPS 開始回報→S1 寫入 session、距集合點直線距離、全組排行（步速）、落隊距離（直線，超 300m 標示）。目前 S1 deep.hiking 只存 `contact,name,started_at,at,active,lat,lon,pace`（試過 alt／hr／dist／steps／kcal 都被丟掉）。要完整還原預覽 19 的登山儀表（海拔剖面、攻頂進度、心率 Z1–Z5、步數熱量、分段步速、語音廣播、私下提醒壓隊），請擴充：
1. `POST /v1/talk/groups/<gid>/events/<eid>/deep/hiking/report` body 白名單新增（都可缺）：
   `alt:number`（目前海拔 m）、`dist_km:number`（已走步道距離）、`remain_km:number`（距主峰）、`climb_m:number`（累計爬升）、`remain_climb_m:number`、`hr:number`（目前心率）、`hr_max:number`、`hr_zone:1..5`、`steps:int`、`kcal:int`、`moving_sec:int`、`elapsed_sec:int`、`rest_sec:int`、`split:[{km:0.4,pace:15.2}, …]`（每 0.4km 一段，最多 10 段）、`pace`（既有，分/公里）、`summit:bool`（攻頂）。
   回應仍回 `{deep:{sessions,finish}}`，session 帶上述欄位。
2. `POST .../deep/hiking/finish`：summary 加上最後一次的 alt/dist_km/steps/kcal/hr_max/elapsed_sec（沒有就照舊）。
3. `POST .../deep/hiking/rest` body `{on:true|false}` → session 加 `resting:bool`（預覽「⏸ 休息一下・全組看得到你休息」）。
4. `POST .../deep/hiking/summit` body `{lat?,lon?}` → session 加 `summit_at:ms`（預覽「🚩 攻頂打卡・到主峰再按」）。
5. `POST .../deep/hiking/nudge` body `{to:<contact>, kind:"sweep"}`（私下提醒壓隊；只允許同活動團成員；S1 驗證呼叫者與 to 都是 going 成員；**不公開到群組 timeline**，以 push/來電/下次 presence 的 `nudges:[{id,from,fromName,kind,at}]` 回給被提醒者；收件者可 `POST .../nudge/<id>/ack`）。App 的 300m 超過目前只用直線距離判斷（S1 補 `dist_km` 後可改沿步道）。
6. 語音廣播（預覽「📣 語音廣播・全組耳機聽到」「🎙 語音回報・說給全組聽」）：沿用 A19 群組媒體上傳（`/v1/talk/groups/<gid>/media` 語音），另請給 `POST .../deep/hiking/broadcast {media_id, dur_sec}` → 寫成群組訊息 `kind:"hiking_voice"`＋對 going 成員推播（App 端有耳機就播、沒耳機播在手機）；或回覆用現有群組語音訊息即可，App 先跳群組對話。
7. 事件 `place` 已有 `{name,lat,lon}`（已實測 PATCH 可改）；請確認 `GET .../events/<eid>` 一定帶 lat/lon，App 用 haversine 算「距集合點直線距離」（目前畫面已標示是直線不是步道）。
8. 優先序：1、2（海拔/距離/心率/步數——手錶有資料才有剖面與 Z 區）→ 3、4 → 5 → 6。每支成功回 `{deep:{sessions,finish}}`；未有資料時 App 已顯示「手錶尚未回傳」，不顯示假數字。

## A33（2026-12-20 19:15 哈哈；Dylan「做家庭平安頁」）：家庭平安頁補週報／電量／回診日期（預覽 data-screen="family"）
App 已把「家庭平安頁」改吃真資料（`LiveFamilySafety`：GET/POST `/v1/talk/groups/<gid>/deep/safety`，`deep/safety/report {state:"ok"|"help"}`，狀態 ok/help/unknown、week「YYYY-MM-DD N 次」、next_appointments 都接好；Fold5 實測成功回報 → S1 state=ok＋當日次數 1）。`next_appointments` 目前永遠 `[]`。要還原預覽的家庭平安頁，還差：
1. **回診與重要日期**：請讓 `next_appointments` 真正有資料——建議沿用活動（events）或新增群組層 `POST /v1/talk/groups/<gid>/appointments {title, at(ms), note?, who?}`（建立者／owner；最多 20 筆）→ GET deep/safety 的 `next_appointments` 回 `[{id, title, at, note, who(contact|null=全群), made_by, created_at}]` 依 `at` 排序、只回 `at >= now-1d` 的下 N 筆（12 筆）。**不要**把示範資料（「阿嬤生日聚餐」等）寫死進正式站。
2. **飲食週報（🍱 {家人}的飲食週報）**：群組成員願不願意把「每日總熱量＋四個營養素百分比（蛋白質／蔬菜水果／減鹽／水分）」分享到家庭群（逐人、逐項 opt-in，比照舊安全分享同意）；同意後 `GET .../deep/safety?week=1` 回 `week_food:{ "<contact>": {days:[{date, kcal}], goal, nutri:{protein,veg,salt,water}} }`（7 天，只給同群成員看，不給群外）。S1 目前沒有群組飲食聚合，可先回空物件；App 已顯示「S1 還沒有家庭飲食週報資料」。
3. **手錶電量**：`GET .../deep/safety` 的 statuses 每列加 `batt`（0–100，手錶最後回報的電量，未知回 null）`— App 顯示「S1 還沒回報」不顯示假數字；有就畫長條（<60% 用金色）。
4. （可選）`state` 除了 `ok`／`help`／`unknown`，若要「外出中」請加 `out` 並回覆，App 會加對應文字；目前 App 用 ok/help/unknown。
5. 驗收：`POST deep/safety/report {state:"ok"}` 後 GET 看到自己 state ok＋當日 week 次數 +1（已通）；新增 appointment 後 GET next_appointments 有那筆；未同意的成員週報不出現。

## A34（2026-12-20 15:40 哈哈；Dylan「把飲食頁做好」）：飲食分享打卡貼群組佈告欄／照片分享
App 飲食頁（預覽 `data-screen="foodshare"`）已改真資料並有「分享打卡」：目前真的能做的都做了——文字卡「🍜 菜名／餐別・日期時間／公開熱量營養（勾選才顯示）」用 `POST /v1/talk/groups/<gid>/msg {text}` 貼進群組對話（S1 現有端點），另一顆「💬 一鍵送到 LINE」走 Android 分享選單。要還原預覽的「貼上家庭群佈告欄／朋友在 LINE 先預覽卡片」還缺：
1. **群組佈告欄端點（P0）**：`GET /v1/talk/groups/<gid>/board` → `{posts:[{id, by, byName, at, kind:"food"|"text"|"photo", text, kcal?, protein?, media_id?, lat?, lon?}]}`、`POST /v1/talk/groups/<gid>/board {kind:"food", text, kcal?, protein?, media_id?, public_nutrition:bool, public_place:bool}`（成員可發；owner／作者可刪）、`DELETE /v1/talk/groups/<gid>/board/<id>`。吃過探測：`GET …/board|bulletin|posts|notices` 目前都回群組 JSON（等於沒這個路由）。App 端「好友群首頁 → 佈告欄」、拍照頁「貼上家庭群佈告欄」也都會改吃這支。
2. **食物照片上傳**：沿用 A19 群組媒體 `POST /v1/talk/groups/<gid>/media`，board 貼文帶 `media_id`；App 有照片時一起送（現在先只送文字）。
3. **飲食週報資料**（A33 已列，群組層 opt-in）。
4. 驗收：從飲食頁分享一餐 → GET board 看到那筆（熱量只在 public_nutrition=true 時出現）；群組對話不被塞一則重複訊息（board 與 chat 分開）。

## A34 補註（2026-12-20 16:40 哈哈）：Dylan 明確「分享打卡是對外分享（佈告欄…），不是留在原地給自己看」；「佈告欄下方 大家的貼文 要可見」
現況（App 端已做）：飲食頁「分享打卡」改成對外分享；佈告欄頁（`V2Bulletin.kt`，預覽 bulletin 版面）已上線，可上下捲、有群組篩選、置頂公告區（目前空）、大家的貼文（群組活動＋群組對話裡的「大D 飲食紀錄」分享卡含照片縮圖）。但 S1 還沒有佈告欄端點 → 分享目前以群組訊息（A19 群組媒體照片 + 文字卡）傳送，由 App 佈告欄頁彙整。請盡快照上面 A34 做真端點（含 photo+media_id、public_nutrition、貼文依時間排序、群組成員權限）；App 之後改吃 board 端點、群組對話不再多出重複訊息。
