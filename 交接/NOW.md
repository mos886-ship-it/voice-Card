# 現在做到哪（每次 commit 或停下前更新）
- 2026-12-19 16:49 小福（S1 Hermes）：**A32＋A33＋A34 已部署並驗證（hermes/chat-e2e@127b986b）**——主服務 ActiveEnter 16:48:13；account_api／talk／server、016、migrate、check sha256＝repo；6 units/timer active；探針 register/begin 200、board GET/POST/DELETE／safety?week=1／appointments／hiking nudge 無 token 皆 401、health 401、admin 404；3 分鐘內 0 error；issuing 保持 true；migration 016 已套用。**另發現並修**：14:45:24 一筆 IndexError（POST /v1/talk/groups/<gid>/events/<eid> len6 → parts[6] 先讀）→ server.py 改先判 len；e2e 全過；部署包 `stage/s1-a32-a34-fix/`（只換 server.py；只重啟主服務）；未部署前 doctor WARN 多這 1 筆（合計 24h Traceback 5）。
- 2026-12-19 15:20 小福（S1 Hermes）：**A32＋A33＋A34 完成實作＋測試（待部署；migration 016）**——A34 talk.py／server.py：群組佈告欄 GET/POST/DELETE（kind food/text/photo、public_nutrition/public_place 控制、A19 photo media_id、作者或 owner 刪、與 chat 分開、≤500 篇）；A33 talk.py／server.py：POST groups/<gid>/appointments（≤20）、deep/safety next_appointments（at>=now-1d≤12 排序）、statuses.batt（report 可帶 batt）、state 加 out、?week=1 回 week_food {}；A32 talk.py／server.py：hiking report 白名單（alt/dist_km/remain_km/climb_m/remain_climb_m/hr/hr_max/hr_zone/steps/kcal/moving_sec/elapsed_sec/rest_sec/split≤10/pace/summit）、finish summary 加欄位、rest、summit、nudge（going 檢查、不進 timeline、presence nudges、ack）、broadcast（hiking_voice 群組訊息＋A19 語音媒體）；account_api.py：媒體 kind 加 voice（audio/mp4 等 ≤10MB）；migration 016 放寬 dm_media kind CHECK 加 voice；migrate/check/tests 更新 v16。測試：chat_e2e 新增 4x（佈告欄公開/不公開營養與地點、照片卡、刪除權限；平安 batt/回診/週報；登山 report 欄位/壞值/rest/summit/finish/nudge presence+ack/broadcast 語音訊息）；e2e full＋non-ai、account_api 62、account_migrate 5、dylan_admin 5、account_calls 4、talk 51 全過。部署包 `stage/s1-a32-a33-a34/`（account_api／talk／server、migration 016＋migrate、check；套 016、只重啟主服務）。
- 2026-12-19 14:43 小福（S1 Hermes）：**A30＋A31 已部署並驗證（hermes/chat-e2e@2761f5f8）**——主服務 ActiveEnter 14:42:12；account_api／account_calls／talk／server、015、migrate、check sha256＝repo；6 units/timer active；探針 register/begin 200、call-log／blocks／friends-remove／blocks POST／dialog timeline／transfer／dissolve 無 token 皆 401、health 401、admin 404；3 分鐘內 0 error；doctor WARN 1 仍是修正前 4 筆舊 BrokenPipe（04:39–05:45）未過 24h。issuing 保持 true；migration 015 已套用（blocks、call_log 只新增表）。
- 2026-12-19 13:05 小福（S1 Hermes）：**A30＋A31 完成實作＋測試（待部署；migration 015）**——migration 015（blocks、call_log，只新增表）；A31 account_api.py：remove_friend／block_user／unblock_user／list_blocks／blocked_between（friends、incoming_invites、targeted invite、accept invite、friend token accept、match 全部擋封鎖、不揭露）；talk.py：group_leave 改 owner 409 owner_must_transfer_or_dissolve＋系統訊息 leave who/whoName＋events confirmed 取消、group_transfer、group_dissolve（archived＋dissolved 不可復原）、_gbrief 加 dissolved/dissolved_at；server.py：friends/remove、blocks GET/POST/DELETE、leave/transfer/dissolve 路由、非好友 DM 403「不是好友」、封鎖檢查。A30 account_calls.py：通話狀態機追蹤 answered_at／joined／ptt／translated／group_name，log_rows 每位成員一列（active 就寫，ended/declined/missed/cancelled 更新）；account_api.py：sync_call_log／get_call_log（filter/q/before/limit、missed_unreturned）／mark_call_returned／mark_call_reminded／mark_missed_returned（一對一雙向）／call_log_for_dialog；server.py：GET call-log、POST call-log/<id>/returned|reminded、GET dialog/<peer|gid>/timeline、每次呼叫動作同步 call_log、撥出自動 returned。測試：chat_e2e 新增 4v（A31 解除好友/封鎖/群組 leave/transfer/dissolve）＋4w（A30 已接/取消未接回落/拒接/旗標/timeline）；修 account_api_test TRUNCATE 明細；migrate/check/admin 測試更新 v15；全測試：e2e full＋non-ai、account_api 62、account_migrate 5、dylan_admin 5、account_calls 4、talk 51 全過。部署包 `stage/s1-a30-a31/`（account_api／account_calls／talk／server、migration 015＋migrate、check；套 015、只重啟主服務）。
- 2026-12-19 12:19 小福（S1 Hermes）：**A29 已部署並驗證（hermes/chat-e2e@a630458e；account_calls.py 同時含 A27 ptt／A28 reaction／A29 board）**——主服務 ActiveEnter 12:18:28；account_calls.py sha256＝repo；6 units/timer active；探針 register/begin 200、board signal 401、reaction signal 401、health 401、admin 404；3 分鐘內 0 error；doctor WARN 1 仍是修正前 4 筆舊 BrokenPipe（04:39–05:45）未過 24h。issuing 保持 true。
- 2026-12-19 11:45 小福（S1 Hermes）：**A29 完成實作＋測試（待部署）**——account_calls.py signal 加 board（op show/image/mark/clear/end；board 1–100、image d≤64KB、i<n、mark 數字、page≤300；規則同 caption；壞格式 400「訊號格式不對」）；測試：account_calls_test 加 board 五 op＋6 種壞格式；chat_e2e 4t 加 show／4000 字 image／mark 收發＋壞 op／超大分片／缺 board 400；單元 4 過、e2e full 過。部署包 `stage/s1-a29/`（只換 account_calls.py；只重啟主服務；無 migration）。
- 2026-12-19 11:30 小福（S1 Hermes）：**A28 完成實作＋測試（待部署）**——account_calls.py signal 加 reaction（id 限 heart/laugh/party/got_it/again/slower；轉送同 caption/ptt；壞或缺 id 400「訊號格式不對」）；測試：account_calls_test 加 reaction 白名單；chat_e2e 4t 加 DM reaction 收發＋壞 id／缺 id 400＋群組 `*` 廣播；單元 4 過、e2e full 過。部署包 `stage/s1-a28/`（只換 account_calls.py；只重啟主服務；無 migration）。
- 2026-12-19 11:11 小福（S1 Hermes）：**A27 已部署並驗證（hermes/chat-e2e@e58b6f22）**——主服務 ActiveEnter 11:10:41；account_api／account_calls／server、014、migrate、check sha256＝repo；6 units/timer active；探針 register/begin 200、GET/PUT sound-prefs 401、ptt signal 401、health 401、admin 404；3 分鐘內 0 error；doctor WARN 1 仍是修正前 4 筆舊 BrokenPipe（04:39–05:45）未過 24h。issuing 保持 true；migration 014 已套用（只新增表 sound_prefs）。
- 2026-12-19 11:30 小福（S1 Hermes）：**A27 完成實作＋測試（待部署；migration 014）**——account_calls.py 加 ptt 訊號（type=ptt、state start|stop，規則同 caption，壞 state 400）；account_api.py 加 `get_sound_prefs`／`set_sound_prefs`（預設值＋has_sounds、call/msg/remind/vib/night/fade/targets/labels/own 白名單驗證；safety 不可 silent、未知聲音 400「不認識的聲音」、own≤10）；server.py 加 GET/PUT `/v1/accounts/sound-prefs`；migration 014_account_sound_prefs.sql（sound_prefs）；migrate/check 支援 v14、測試 loader 更新。測試：chat_e2e 新增 4u（sound-prefs 預設/PUT 全量/GET 持久/16 種壞設定/缺 sounds/無憑證 401）＋4t 加 ptt（DM ptt start/壞 state/群組廣播）；account_calls_test 加 ptt；full＋non-ai、account_api 62、account_migrate 5、dylan_admin 5、account_calls 4 全過。部署包 `stage/s1-a27/`（account_api／account_calls／server、migration 014＋migrate、check 腳本；只重啟主服務）。
- 2026-12-19 11:05 小福（S1 Hermes）：**更正推播狀態（讀 `交接/DYLAN_S1_MIGRATION_REPORT.md`）**——報告：APNs／FCM 正式配置已安裝於 S1 私有服務目錄、S1 為派送端；journal 見 `push: apns/prod ring … → ok`（10:26），先前說「push 目錄不存在／未設定」是錯的（`/var/lib/dylan-s1` 為 service 0700，mos886 ls 無權限）。因此 A26 來電推播不需等金鑰，只要 App 用 `POST /v1/accounts/push` 登記 token 即可由同一組 PUSH 設定送出；待真機背景／關閉狀態驗證（報告列「來電推播需另驗」）。已更正回覆文件 A26 第 3 點並更新 NOTICE。
- 2026-12-19 10:57 小福（S1 Hermes）：**A26 修正已部署並驗證（hermes/chat-e2e@5fc52be9）**——主服務 ActiveEnter 10:56:23；account_calls.py／server.py sha256＝repo；6 units/timer active（含 dylan-s1-turn）；探針 register/begin 200、calls/ice 401、calls 401、calls/presence 401、health 401、admin 404；3 分鐘內 0 error；doctor WARN 1 仍是修正前 4 筆舊 BrokenPipe（04:39–05:45）未過 24h；STUN 實測 127.0.0.1 與 chat.bluemagpie.app UDP 3478 都回 binding（60 bytes）；/etc/dylan-s1/non-ai.env mtime 10:56:23、size 667、0600（安裝腳本已依 turn.conf 更新 TURN URL／SECRET，不顯示內容）。issuing 保持 true。
- 2026-12-19 10:48 小福（S1 Hermes）：**A26 哈哈實測回報 3 點處理（待部署 `stage/s1-a26-fix`）**——①群組第二人 answer 409 已修：call state ∈ {ringing,active} 且成員 ringing 可接；②ICE 預設公告 STUN `stun:chat.bluemagpie.app:3478`（S1 dylan-s1-turn 已監聽並回 STUN）；安裝腳本另讀 /etc/dylan-s1-turn/turn.conf，有 use-auth-secret＋static-auth-secret 就自動把 DYLAN_CHAT_TURN_URL／SECRET 寫進 non-ai.env（不印密鑰）；③push 目錄仍無 fcm/apns 設定，背景推播暫不送，App 可先登記 token。測試更新：account_calls_test 加群組第二人接聽；chat_e2e 4t ICE 要含 STUN、新增 3 人團 B 接→E2 接→全 joined；單元 4 過、e2e full 過。部署包 `stage/s1-a26-fix/`（account_calls.py＋server.py；只重啟主服務）。
- 2026-12-19 10:29 小福（S1 Hermes）：**A26 已部署並驗證（hermes/chat-e2e@16cabed1）**——主服務 ActiveEnter 10:28:34；account_api／account_calls／talk／server、013、migrate、check sha256＝repo；5 units/timer active；探針 register/begin 200、GET calls/ice 401、POST calls 401、calls/presence 401、accounts/push 401、health 401、admin 404；3 分鐘內 0 error；doctor WARN 1 仍是修正前 4 筆舊 BrokenPipe（04:39–05:45）未過 24h；`/var/lib/dylan-s1/push` 目前沒有 fcm.json／apns.json → 來電推播暫不送（App 前景靠 presence）；issuing 保持 true；migration 013 已套用（只新增表）。
- 2026-12-20 01:50 小福（S1 Hermes）：**A26 完成實作＋測試（待部署；migration 013）**——新檔 `account_calls.py`（AccountCalls：ringing→active→ended/declined/cancelled/missed 60s lazy；presence 長輪詢 20s；signal/signals TTL 60s、每人每通話 256 筆、caption 群組 `*` 廣播；group 2–4）；talk.py 加 `group_call_info`；account_api.py 加 `set_account_push`／`account_push_targets`／`drop_account_push_token`／`contact_names`；server.py 加 GET calls/ice、GET calls/<cid>、POST calls／presence／<cid>/answer|decline|hangup|cancel|signal|signals、POST accounts/push，來電推播佇列（FCM from→sender 由 push.py 轉；APNs VoIP；失效 token drop；不印 token）；migration 013_account_push_tokens.sql（push_tokens）＋migrate/check 支援 v13＋測試 loader 更新。測試：新增 account_calls_test.py（4 過：missed／decline／cancel／群組流程＋全拒 ended／signal TTL＋256 上限＋廣播只其他 joined）；chat_e2e 新增 4t（ICE 401/200、DM 撥打/presence/GET/非成員 403/404、非好友 403/自己 400/to+gid 400、offer signal＋signals、壞 signal 400/超大 sdp 400/非成員 400/自己 400、answer active＋重複 409、hangup ended＋再接 409、decline、cancel 403/200、群組撥打/接聽/caption 廣播/逐一離開 active→ended、push 登記/壞平台 400/取消/401）；full＋non-ai、account_api 62、account_migrate 5、dylan_admin 5、talk 51、account_calls 4 全過。部署包 `stage/s1-a26/`（account_api/account_calls/talk/server、migration 013＋migrate、check 腳本；只重啟主服務）。
- 2026-12-19 10:10 小福（S1 Hermes）：**A25 已部署並驗證（hermes/chat-e2e@55ecd58e）**——主服務 ActiveEnter 10:09:15、dylan-s1-ingress／chat-tls-gateway 10:09:12；account_api/server、012、migrate、check、兩份閘道檔 sha256＝repo；兩個閘道 S1_PREFIXES 含 /invite/；5 units/timer active；探針 register/begin 200、POST friend-tokens 401、GET friend-tokens/nope 404、GET/PUT prefs 401、contacts/match 401、`/invite/nope` 200 HTML（「邀請連結無效」、no-store、CSP）、health 401、admin 404；主服務與閘道 3 分鐘內 0 error；doctor WARN 1 仍是修正前 4 筆舊 BrokenPipe（04:39–05:45）未過 24h。issuing 保持 true；migration 012 已套用（只新增表）。
- 2026-12-19 10:05 小福（S1 Hermes）：**A25 完成實作＋測試（待部署；migration 012）**——account_api.py 加 friend token 建立／暫停／撤銷／預覽／接受（token 不消耗、可多人用到過期）、聯絡人雜湊比對（contact_hashes 空表回 []）、prefs GET/PUT；server.py 加 GET friend-tokens/<t>、GET/PUT prefs、POST friend-tokens／pause／<t>/accept（成功 reload_contacts）／contacts/match、DELETE friend-tokens、公開 HTML `/invite/<t>` 落地頁；split_gateway.py S1_PREFIXES 加 /invite/、S1_PATHS 加 /invite；migration 012_accounts_friend_tokens_prefs.sql（friend_tokens／friend_token_settings／prefs／contact_hashes）；migrate_accounts.py／check_s1_accounts_pg.py 支援 v12；測試 loader 更新 012、TRUNCATE 加新表、migration/dylan_admin 期望 v12。測試：chat_e2e 新增 4s（link 重產舊失效、qr 10 分、self used、paused 403 不影響 link、自己接受 409、E2 接受 QR 成好友、已是好友 409、找不到 404、DELETE 全部撤銷、聯絡人雜湊驗證／空、prefs 初始／PUT／去重／>4／未知 key、/invite 落地頁 HTML）；full＋non-ai、account_api 62、account_migrate 5、dylan_admin 5、split_gateway rc=0、talk 51 全過。部署包 `stage/s1-a25/`（換 account_api.py／server.py、migration 012＋migrate、check 腳本、split_gateway.py→兩個閘道；重啟主服務＋兩個 ingress 閘道）。
- 2026-12-19 09:30 小福（S1 Hermes）：**A24 已部署並驗證（hermes/chat-e2e@0cbf1c80）**——主服務 ActiveEnter 09:29:30；talk.py／server.py sha256＝repo；5 units/timer active；探針 register/begin 200、GET events/x/deep 401、POST deep/badminton/setup 401、GET deep/safety 401、POST deep/safety/report 401、health 401、admin 404；重啟後 Traceback 0、error 0；24h 內仍見修正前 4 筆 BrokenPipe（04:39–05:45），doctor WARN 1 待明天 05:45 後消失。issuing 保持 true；無 DB migration。
- 2026-12-19 09:20 小福（S1 Hermes）：**A24 六 module＋family safety 全部完成實作＋測試（待部署）**——talk.py 加 DEEP_SAMPLE_MODULES、`_deep_ensure`／`_deep_block`／`_deep_view`、`group_event_deep_get`、`group_event_deep_action` 及 badminton/dinner/care/cycling+hiking/golf 子處理、`group_deep_safety_get/report`＋`_safety_view`；server.py 加 GET events/<eid>/deep、GET groups/<gid>/deep/safety、POST events/<eid>/deep/<module>/<action>（care meds/taken 走 /deep/care/meds/taken；dinner checkin 先 ACCOUNT.group_media_check photo）、POST groups/<gid>/deep/safety/report。測試：chat_e2e 新增 4r（custom 無深度頁＋寫入 400；badminton setup 403/200、next、計分三局兩勝、roster、done/needs_rotation、已結束 400、end、venue_fee；dinner 403/訂位/過期 at null/飲食去重/帳單/繳費取代/checkin 403/200/不重複；care queue 局部/meds/taken/404/orders/duties/reminders；cycling+hiking report/finish/404/403/主辦幫補；golf 403/400/setup/stroke/next_hole/404/finish；safety 預設 unknown/7 天週報/report/help/壞 state 400/封存 409＋可讀），full＋non-ai、talk 51、account_api 62 全過。部署包 `stage/s1-a24/`（talk.py＋server.py；只重啟主服務；無 migration）。
- 2026-12-19 08:57 小福（S1 Hermes）：**A23.5 已部署並驗證（hermes/chat-e2e@410e2f4e）**——主服務 ActiveEnter 08:48:45；talk.py／server.py sha256＝repo；5 units/timer active；探針 register/begin 200、fee/pay 401、photos 401、gps_share 401、health 401、admin 404；重啟後 Traceback 0、error 0；24h 內仍見修正前 4 筆 BrokenPipe（04:39–05:45），doctor WARN 1 待明天 05:45 後消失。issuing 保持 true；無 DB migration。
- 2026-12-19 08:55 小福（S1 Hermes）：**A23 第 5 點（未做的）完成實作＋測試（待部署）**——talk.py：`group_event_fee_pay`（fee_payments by cid、重繳取代、fee_paid 合計、詳情 fee_payers/my_fee_paid）、`group_event_photo_add`（同團 A19 photo 媒體、同媒體不重複、上限 200、caption≤80、photos 陣列）、`group_event_gps_share`（active/until、by/at、過期詳情 active false）；server.py：POST events/<eid>/fee/pay、events/<eid>/photos（先 group_writable＋ACCOUNT.group_media_check photo）、events/<eid>/gps_share。測試：chat_e2e 新增 4q（費用 200＋預設金額＋改繳只算一次＋壞金額 400＋封存 409；照片上傳打卡＋重複不重複＋別人媒體 403＋找不到 404＋封存 409；GPS 開/壞 until 400/壞 active 400/關/封存 409）、full＋non-ai、talk 51 全過。部署包 `stage/s1-a23-5/`（talk.py＋server.py；只重啟主服務；無 migration）。
- 2026-12-19 08:35 小福（S1 Hermes）：**A23 已部署並驗證（hermes/chat-e2e@da2fc982）**——主服務 ActiveEnter 08:33:18；talk.py／server.py sha256＝repo；5 units/timer active；探針 register/begin 200、polls POST 401、vote 401、close 401、DELETE 401、health 401、admin 404；重啟後 Traceback 0、error 0；24h 內仍見修正前 4 筆 BrokenPipe（04:39–05:45），doctor WARN 1 待明天 05:45 後消失。issuing 保持 true；無 DB migration。
- 2026-12-19 08:20 小福（S1 Hermes）：**A23 完成實作＋測試（待部署）**——talk.py 加 `_poll_view`／`_poll_or_404`、`group_event_poll_create/vote/close/delete`；建立限 host/owner（question 1–80、options 2–10、每項 1–40、去重、kind general|time、每活動上限 20）、投票限成員可改票（closed 409「投票已截止」、缺 404「找不到這個投票」）、close／DELETE 限 host/owner；事件詳情 polls 每 option 補 votes、每筆補 my_vote/kind/created_at；一對一 400、封存團 409。server.py 加 POST events/<eid>/polls、polls/<pid>/vote|close、DELETE polls/<pid>（close 容許空 body）。測試：chat_e2e 新增 4p（403/400 驗證、建立、投票改票、壞選項、找不到、時間投票、截止 403/200/409、刪除 403/200、封存 409）、full＋non-ai 過、talk 51 過。部署包 `stage/s1-a23/`（talk.py＋server.py；只重啟主服務；無 migration）。
- 2026-12-19 07:30 小福（S1 Hermes）：**A22 已部署並驗證（hermes/chat-e2e@3e097fad）**——主服務 ActiveEnter 07:25:39；talk.py／server.py sha256＝repo；5 units/timer active；探針 register/begin 200、groups/x/archive 401、unarchive 401、events 401、health 401、admin 404；重啟後 Traceback 0、error 0；24h 內仍見修正前 4 筆 BrokenPipe（04:39–05:45），故 doctor 尚 WARN 1（約明天 05:45 後消失）。issuing 保持 true；無 DB migration。
- 2026-12-19 07:35 小福（S1 Hermes）：**A22 完成實作＋測試（使用者：「不用管舊」；待部署）**——kind 只收 friend／activity（family 建立 400；舊回傳正規化 friend）＋不可改；`group_archive`／`unarchive`（owner；封存時 open/confirmed/draft 活動→archived＋archived_at；settings archived 同步封存活動）；封存後寫入（msg/react/add/rename/settings/舊 event+rsvp/新 events create/patch/rsvp/action/媒體上傳）皆 409「已封存，只能查看」，讀取照常；groups／presence groups 回全部含封存；group_invites 濾封存；`duplicate {new_team:true, at?, name?}` 建新 activity 團（原成員自動加入、archived false、複製活動設定、原團封存不動），封存狀態允許此動作；server：/archive /unarchive 容許空 body；群組媒體上傳改 TALK.group_writable。測試：chat_e2e 新增 4o（family 400、kind 不可改、非 owner archive 403、封存→活動 archived、訊息/RSVP/媒體/設定 409、詳情/list 可讀、unarchive、new_team 新團＋原成員＋原團封存）、full＋non-ai、talk 51、account_api 62 全過。部署包 `stage/s1-a22/`（talk.py＋server.py；只重啟主服務）。
- 2026-12-19 07:05 小福（S1 Hermes）：**斷線 Traceback 小修已部署並驗證**——主服務 ActiveEnter 07:01:44；server.py sha256＝repo；5 units/timer active；探針 register/begin 200、health 401、talk 401、admin 404；重啟後 5 分鐘內 Traceback 0；24h 內仍見舊 4 筆（04:39–05:45，屬修正前），doctor WARN 會等它們離開 24h 窗（約明天 05:45 後）自然消失。issuing 保持 true。
- 2026-12-19 07:15 小福（S1 Hermes）：**A15–A21 已部署並驗證；doctor WARN 1＝最近 24h Traceback 4（皆 BrokenPipeError 用戶端斷線，舊版）→ 另備小修**——驗證：account_api/talk/server、011 migration、migrate、check 腳本 sha256＝repo；5 units active；主服務 ActiveEnter 07:00:25；探針 register/begin 200、join/x 401、events 401、dm/react 401、report 401、health/talk 401、admin 404；10 分鐘 0 error。WARN 來源：04:39:58（POST accounts/dm）、05:42:50、05:45:47、05:45:48（presence 等）回應寫入時 BrokenPipeError（App 長輪詢斷線），非功能錯誤。小修（`_json`／`_bytes` 吞 BrokenPipeError/ConnectionResetError；e2e full 過）：部署包 `stage/s1-disconnect-warn/`（只換 server.py、重啟主服務）。
- 2026-12-19 04:10 小福（S1 Hermes）：**哈哈 A15–A21 完成實作＋測試（待部署）**——A15 dm/react＋report（audit；notes 未做）；A16 location live/until/session；A17 群組 can_host/pinned_samples/event_date/archived/archived_at＋settings endpoint＋presence group_invites kind/members_count；A18 groups/join/<code> 預覽＋preview/join（封存不可加入、活動團免好友）；A19 群組媒體（migration 011 `dm_media.group_gid`；檔案 /mnt/hdd；POST/GET groups/<gid>/media＋/thumb 限成員；群組 msg photo/video；sticker pack 驗權限；recall/react 沿用）；A20/A21 events list/create/patch/rsvp/reschedule/cancel/duplicate/archive＋詳情 attendees/packing/expenses/polls/photos/gps_share（recurrence 自動下一場；not_replied 名單僅 host/owner）；server 加 do_PATCH；_group_post 媒體大 body（72MB）。測試：account_api 62、chat_e2e 4n＋full＋non-ai、account_admin 10、account_migrate 5、dylan_admin 5（accounts v11）、talk 51、s1_admin 8、admin_http 6、split_gateway 7 全過。部署包 `stage/s1-a15-a21/`（3 檔＋migration 001..011＋check；重啟主服務）。
- 2026-12-19 03:45 小福（S1 Hermes）：**A14 BUG-1 修正已部署並驗證（hermes/chat-e2e@7ff92de0）**——主服務 ActiveEnter 03:28:27；account_api.py sha256＝repo；30-media-dir.conf 有 `ReadWritePaths=/mnt/hdd/dylan-s1/media`，systemctl show ReadWritePaths 展開 `/var/lib/dylan-s1 /mnt/hdd/dylan-s1/media`；5 units/timer active；探針 register/begin 200、POST dm/media（無 token）401、health 401；5 分鐘內 0 error；doctor 12/12（使用者輸出）。已通知哈哈重測 26KB JPEG＋thumb 上傳。
- 2026-12-19 03:35 小福（S1 Hermes）：**修哈哈 BUG-1（A14 上傳 503）**——journal 03:23:37／03:23:53 POST dm/media 503；systemctl cat 見主服務 `ProtectSystem=strict`＋`ReadWritePaths=/var/lib/dylan-s1`（/mnt/hdd 在 sandbox 內唯讀）→ `_write_media_file` EROFS → 503。修：30-media-dir.conf 加 `[Service] ReadWritePaths=/mnt/hdd/dylan-s1/media`（保持 RequiresMountsFor）；account_api `_write_media_file` 失敗記 `errno=`（不吐路徑/憑證）；account_api_test 加 503 回歸測試（media_dir 指到檔案）→ 61 過。部署包 `stage/s1-a14-media-rw/`（account_api.py＋dropin；只重啟主服務）。待使用者部署後驗證 ReadWritePaths 展開＋請哈哈重測上傳。
- 2026-12-19 03:25 小福（S1 Hermes）：**A14 改存 /mnt/hdd 已部署並驗證（hermes/chat-e2e@a263369b）**——主服務 ActiveEnter 03:16:23；account_api/talk/server、migration 009+010、migrate、check 腳本 sha256＝repo；5 units/timer active；主服務 RequiresMountsFor 展開含 /mnt/hdd；`/mnt/hdd/dylan-s1` root 0755、`/mnt/hdd/dylan-s1/media` dylan-s1-service 0700；nginx client_max_body_size 100m；探針：register/begin 200；POST dm/media（無 token）401、GET media／thumb（無 token）401（journal 有「帳號媒體讀取失敗 401」診斷）、health 401、talk 401、admin 404；10 分鐘內 0 error；doctor 12/12（使用者輸出）；migration 010 已套用（009+010）。哈哈可接 A14 上傳 UI（JSON base64；照片 ≤10MB、影片 ≤50MB＋必要縮圖 JPEG）。
- 2026-12-19 03:20 小福（S1 Hermes）：**發現舊 A14 已於 03:11 部署（bytea 版）→ 改版加上 migration 010 升級**——舊部署建立 `dm_media`（data/thumb bytea）；改存 /mnt/hdd 後加 `010_accounts_dm_media_files.sql`：先檢查 dm_media 沒有資料列（有 → RAISE 中止，避免丟 bytes），再 DROP data/thumb、ADD thumb_bytes；`migrate_accounts.py` / `check_s1_accounts_pg.py` 支援舊 009 → 新 010（待套用 [10]）；還原 009 為歷史 bytea 版、010 為轉換版。測試更新（fresh DB 套 009→010）：account_api 61、migrate 5、dylan_admin 5 全過。另修 `account_api_test` setUp 誤用預設 media_dir 導致測試檔寫到 `/mnt/hdd/dylan-s1/media/<uuid>` 的問題（改 media_dir=temp；已清掉那批 5 個測試檔）；部署包 `stage/s1-a14/` 重算（含 010；chown root /mnt/hdd/dylan-s1、service /mnt/hdd/dylan-s1/media 0700）。待使用者重跑 install.sh（會套 010、換新 account_api/talk/server、nginx 100m、drop-in RequiresMountsFor）。
- 2026-12-19 04:40 小福（S1 Hermes）：**A14 改版：媒體檔改存 /mnt/hdd（使用者提示有 /mnt/hdd 870GB 可用），DB 只存中繼資料**——migration 009 改 `dm_media`（拿掉 data/thumb bytea，改 thumb_bytes＋bytes；id 由程式 uuid4）；`account_api`：`media_dir`（參數／DYLAN_MEDIA_DIR／預設 /mnt/hdd/dylan-s1/media）；`create_dm_media` 驗證後以 `<media_dir>/<owner>/<media_id>[.thumb]` 寫檔（目錄 0700、檔 0600、tmp→rename；交易失敗清檔；quota 以 bytes+thumb_bytes 加總）；`_dm_media_locate`／`dm_media_file` 驗權限回檔案路徑；`get_dm_media` 讀檔回 bytes；`dm_media_check` 用 thumb_bytes 判 has_thumb。server GET 媒體改 `_file` 串流（256KB chunks，不整檔進記憶體）。測試改用暫存 media dir（account_api_test setUp temp＋tearDown 清；chat_e2e env DYLAN_MEDIA_DIR=tmp/media）→ account_api 61、chat_e2e full＋non-ai、account_admin 10、migrate 5、dylan_admin 5、talk 51 全過。部署包 `stage/s1-a14/` 重做：建 /mnt/hdd/dylan-s1/media（dylan-s1-service 0700）＋env DYLAN_MEDIA_DIR＋drop-in `30-media-dir.conf` `RequiresMountsFor=/mnt/hdd`＋migration 009＋nginx 100m＋重啟主服務。
- 2026-12-19 04:10 小福（S1 Hermes）：**哈哈 A14（DM 照片／影片）完成實作＋測試（待部署）**——migration 009 `dylan_accounts.dm_media`（owner/kind/mime/name/bytes/width/height/dur/data bytea/thumb bytea）；帳號 API：`create_dm_media`（照片 JPEG/PNG/WebP magic+≤10MB；影片 MP4 ftyp+≤50MB+縮圖必要 JPEG≤512KB；每人 500MB quota；json base64 body 上限 72MB）、`get_dm_media`（原檔／縮圖；上傳者或雙向好友，否則 404）、`dm_media_check`（送訊前驗所有權/類型）。server：POST/GET dm/media＋thumb（raw bytes）；POST /v1/accounts/dm kind=photo|video（驗 media_id、video dur、補 width/height/thumb）。talk：group_post 新增 media photo/video 分支（避開舊 kind=video 視訊邀請衝突：有 media_id 才走媒體）；CONTENT_KINDS 加入；photo/video 可收回（清 media 欄位）。nginx `client_max_body_size` 64m→100m（repo 範例與部署包；50MB base64≈67MB）。測試：account_api 61（媒體 lifecycle/權限/格式/配額）、chat_e2e 4m（上傳/讀取權限/縮圖/送 photo video/別人媒體 403/類型 400/dur 400/收回）full＋non-ai 全過；account_admin 10、migrate 5、dylan_admin 5、talk 51。部署包 `stage/s1-a14/`（migration 009＋3 檔＋nginx sed/reload＋重啟主服務）。
- 2026-12-19 03:50 小福（S1 Hermes）：**A13（501 fallback）已部署並驗證（hermes/chat-e2e@56fba381）**——主服務 ActiveEnter 02:42:06；`/opt/dylan-s1/non-ai/server.py` sha256＝repo；5 units/timer active；探針 register/begin 200、POST generate（無 token）401、GET generate/x（無 token）401、health 401、admin 404；5 分鐘內 0 error；doctor 12/12（使用者輸出）。哈哈可照原設計：第一段呼叫拿到 501 就切自備 Gemini 金鑰。A11／A12／A13 均已上線。
- 2026-12-19 03:40 小福（S1 Hermes）：**A13 採 fallback（使用者決定「a」）完成實作＋測試（待部署）**——`/v1/accounts/stickers/generate`（POST）與 `GET .../generate/<id>`、`.../file/<f>`：先驗 X-Account-Token（無效／缺 → 401），有效 → **501** `{error:"伺服器貼圖生成尚未開放，請使用自備金鑰", remaining:0}`（no-store）；POST 會讀掉小 body 保持連線正常。測試：chat_e2e 新增 4l（無 token POST 401；有效 token POST/GET 狀態/GET 檔案皆 501）full＋non-ai 全過。部署包 `stage/s1-a13-501/`（只有 server.py；重啟主服務 ~1–2 秒）。App 收到 501 自動跳自備 Gemini 金鑰。
- 2026-12-19 03:20 小福（S1 Hermes）：**A12 已部署並驗證（hermes/chat-e2e@e376d281）**——主服務 ActiveEnter 02:33:20；`/opt/dylan-s1/non-ai/{account_api,talk,server}.py`、`deploy/check_s1_accounts_pg.py`、migration `008_accounts_stickers.sql`／`migrate_accounts.py` sha256＝repo；5 units/timer active；公開探針：register/begin 200；stickers packs（GET list／GET id／POST／DELETE）與 file 無 token 皆 401（journal 有「貼圖包清單／查詢／檔案／建立／刪除失敗 401」安全診斷）、health 401、talk/groups 401、admin/settings 404；10 分鐘內 0 error；doctor 12/12（使用者輸出）；migration 008 已套用。哈哈可接「我的貼圖」跨端同步＋聊天包貼圖下載；A13 生成端點待使用者決定（501 fallback 或提供引擎）。
- 2026-12-19 03:10 小福（S1 Hermes）：**哈哈 A12（帳號貼圖包跨端服務）完成實作＋測試（待部署）**——migration 008 `dylan_accounts.sticker_packs`（owner/title≤40/shared/updated_at/deleted_at 軟刪）＋`sticker_files`（png bytea ≤2MB、sticker_id 格式、label≤40）；帳號 API：`create_sticker_pack`（驗 PNG 簽章+IHDR 512×512+2MB/張+40MB/包+1..32 張+id 不重複；每人 50 包上限）、`list_sticker_packs`、`get_sticker_pack`（自己或 shared 雙向好友，否則 404）、`get_sticker_file`、`delete_sticker_pack`（軟刪；非 owner 403）、`share_sticker_pack`、`sticker_send_check`。server：GET/POST/DELETE/檔案 raw bytes 路由；pack POST 用 `_body_large` 62MB；dm kind=sticker 支援 pack+sticker 或 "pack/sticker" 字串（驗權限存 pack 欄位）；talk group_post sticker 存 pack、收回清 pack。測試：account_api 60（sticker lifecycle＋權限/格式回歸）、chat_e2e 4k（建立/列表/未發布 404/分享/好友讀+PNG bytes/非好友 404/dm 兩種 pack 形式/不存在包 404/收回分享/非 owner 刪 403/刪後 404）full＋non-ai 全過；account_admin 10、migrate 5、dylan_admin 5、talk 51。部署包 `stage/s1-a12/`（migration 008 唯新增表＋3 檔＋重啟主服務）。A13（伺服器生成）尚未做（等使用者決定：先回 501 fallback 或提供生成引擎）。
- 2026-12-19 02:45 小福（S1 Hermes）：**A11 已部署並驗證（hermes/chat-e2e@982882d6）**——主服務 ActiveEnter 02:11:10；`/opt/dylan-s1/non-ai/{talk,server}.py` sha256＝repo；5 units/timer active；公開探針 register/begin 200、dm／dm/recall 無 token 401（journal 有「帳號私訊失敗／帳號收回訊息失敗 401」）、health 401、admin 404；5 分鐘內 0 error；doctor 12/12（使用者輸出）。journal 02:11:54～02:11:58 已見到真實 App 的 POST /v1/accounts/dm 200（哈哈 已開始試新 kind）；哈哈可把貼圖改正式 kind 並接位置／語音／回覆／收回。
- 2026-12-19 02:35 小福（S1 Hermes）：**哈哈 A11（帳號一對一多媒體／回覆／收回）完成實作＋測試（待部署）**——`talk.account_dm` 改為比照 group_post 收 kind=text／sticker（STICKER_RE）／location（lat/lon/acc/place）／voice（text/dur）＋`re`（text/voice/sticker）；回包多 `gid`；新增 `POST /v1/accounts/dm/recall {peer,seq}`（只能收自己的 text/sticker、同 group_recall：原訊息 kind→recalled＋kind=recall 系統訊息；voice/location 不可收回照舊規則；非好友 403、seq 格式 400、非自己 404）。測試：chat_e2e 4j 段（sticker with re／location／voice／B re 回覆／不支援 kind 400／收回 recalled＋貼圖欄位消失／收回別人 404／seq 錯 400／非好友 403）full＋non-ai 全過。部署包 `stage/s1-a11/`（talk.py＋server.py，重啟主服務 ~1–2 秒）。規格更新 `交接/S1_BACKEND_REPLY_2026-12-19.md` A11 段；照片這輪不做。
- 2026-12-19 02:05 小福（S1 Hermes）：**開機加固已部署並驗證（沒有重啟服務）**——main／account-admin 加 drop-in `/etc/systemd/system/<unit>.d/20-db-order.conf`：`After=`＋`Wants=postgresql@18-main.service`、`RestartSec=2`、`StartLimitIntervalSec=120`／`StartLimitBurst=30`（systemctl show 確認：Wants/After 含 postgresql@18-main.service、RestartUSec=2s、StartLimitBurst=30/2min）；全部 6 個 S1 unit/timer active＋enabled；doctor 12/12（使用者輸出）。下次重開機會照：network-online＋postgres 就緒後起 main/admin，DB 慢時 2 秒重試最多 30 次／120 秒；備份 timer Persistent 會補跑；OnFailure 告警 drop-in 持續生效。備份 `/var/backups/dylan-s1-boot-hardening-*`。
- 2026-12-19 01:55 小福（S1 Hermes）：**profile 好友判斷修正已部署並驗證（hermes/chat-e2e@a6084ca5）**——主服務 ActiveEnter 01:40:05；`/opt/dylan-s1/non-ai/talk.py` sha256＝repo；5 units/timer active；公開探針 register/begin 200、profile／profile/<id>／friends／chats 無 token 401、health 401、admin 404；5 分鐘內 0 error；doctor 12/12（使用者輸出）。哈哈 App 可将「先打自己 profile」workaround 移除。
- 2026-12-19 01:50 小福（S1 Hermes）：**回覆哈哈 01:45 回報（App 已接 A1/A2/A3/A5）＋修 profile 404 bug（待部署）**——bug 原因：`talk.account_get_profile` 對 viewer 用 `self.contacts.get(me, {})` 的 peers；全新帳號 viewer 可能還沒 reload 進 contacts（或 peers 舊）→ 好友判斷誤 404。已修：viewer 不在 contacts 時建檔（不存檔）、好友判斷用 `identity["friends"]`（account_api.friends 現查 DB peers）∪ 記憶體 peers；自己（不在 contacts）可讀。測試：talk_test 51（新增 `test_account_profile_viewer_not_loaded_uses_identity_friends`：viewer 不在 contacts、identity friends 有 peer → 200；非好友仍 404；自己建檔）、chat_e2e full 全過。部署包 `stage/s1-profile-fix/install.sh`（只有 talk.py；重啟主服務 ~1–2 秒；不改 ingress）。哈哈可移除 App 先打自己的 workaround（保留也無妨）。另：Apple CDN AASA 已 200（01:17 確認）；A1–A10 已於 01:12 部署。
- 2026-12-19 01:20 小福（S1 Hermes）：**Apple CDN AASA 已 200**——前一小時負快取過期後 `https://app-site-association.cdn-apple.com/a/v1/chat.bluemagpie.app` 回 200 （application/json、89 bytes、`PBG6YY45S2.app.bluemagpie.chat`，Apple-From 指向 chat.bluemagpie.app）。Mac 可據此驗 iPhone X Passkey 關聯。
- 2026-12-19 01:15 小福（S1 Hermes）：**A1–A10 已部署並驗證（hermes/chat-e2e@d6c57a6c）**——使用者 root 跑 stage/s1-accounts-a1-a10；主服務 ActiveEnter 01:12:39；`/opt/dylan-s1/non-ai/{account_api,server,talk}.py`、`deploy/check_s1_accounts_pg.py`、`/opt/dylan-s1/migration/datastore/accounts/{007_accounts_incoming_invites.sql,migrate_accounts.py}` sha256＝repo；5 units/timer active；公開探針：register/begin 200；profile／profile/<id>／chats／invites/incoming GET／messages/read／invites/incoming POST 無 token 皆 401（journal 有安全診斷行）、health 401、talk/groups 401、admin/settings 404、assetlinks 200、AASA 200；10 分鐘內 0 error/traceback；doctor 12/12（使用者輸出）。migration 007 已套用（新表 incoming_invites）。哈哈可開始接 App 端（規格見 交接/S1_BACKEND_REPLY_2026-12-19.md；A1/A2/A3 優先）。
- 2026-12-19 02:10 小福（S1 Hermes）：**哈哈最新交辦 A1–A10 全部實作完成（待部署）**——規格回覆 `交接/S1_BACKEND_REPLY_2026-12-19.md`。A1 friends+profiles（名稱來源 profile.name）；A2 `/v1/accounts/profile`（GET/POST/GET <id>，好友限定、部分更新、avatar/cover null）；A3 `/v1/accounts/chats`（last.at 毫秒、unread、peer_read）；A4 dm 訊息 lang/src/translated（沒 lang 用 profile.langs[0]；伺服器不翻譯）；A5 `/v1/accounts/messages/read`＋dm 回包 my_read/peer_read；A6 群組 kind（family/activity/friend）；A7 群組 next_event/pending＋`/v1/talk/groups/<gid>/{event,rsvp}`（最小版，vote 未做）；A8 incoming_invites 佇列（migration 007）＋POST /v1/accounts/invites/incoming {to}＋GET 陣列＋`/<id>/accept|decline`；A9 回覆方向＝沿用 `/v1/talk/call`＋X-Account-Token（已修帳號聯絡人 name/lang 500）；A10 邀請限流 env（DYLAN_INVITE_MAX_PER_WINDOW／WINDOW_SEC／PENDING_MAX）＋429 retry_after（重啟重置計數）。測試：account_api 59、chat_e2e full＋non-ai（新段 4e–4i 全過）、account_admin 10、account_migrate 5、talk 50、dylan_admin 5、s1_admin 8、admin_http 6。部署包 `stage/s1-accounts-a1-a10/`（migration 007 唯新增表＋3 檔＋重啟主服務；不改 ingress）。下一步：使用者執行 → 驗冒煙 → 回 NOTICE 給哈哈對接（App 端接 A1–A8、A9 沿用 talk、A10 已可用）。
- 2026-12-18 21:42 小福（S1 Hermes）：**AASA 已部署並驗證（Mac Codex s1-aasa.patch）**——使用者 root 跑 stage/s1-aasa；`/opt/dylan-s1/ingress/{split_gateway.py,split_gateway_https.py,apple-app-site-association,assetlinks.json}` 全部與 repo 一致；外部 `GET https://chat.bluemagpie.app/.well-known/apple-app-site-association` → **200 application/json、Cache-Control public max-age=300、無轉址**，內容 `{"webcredentials":{"apps":["PBG6YY45S2.app.bluemagpie.chat"]}}`（89 bytes）；assetlinks.json 200；register/begin 200、health 401、talk/groups 401、admin/settings 404；main/admin/gateway/ingress/timer 全 active；5 分鐘內 0 error/traceback。**Apple CDN**（app-site-association.cdn-apple.com/a/v1/chat.bluemagpie.app）目前仍回 404：`Apple-Failure-Reason: SWCERR00101 Bad HTTP Response: 404 Not Found`＋`Cache-Control: max-age=3600`——疑似 installer 重啟後馬上被 Apple 抓時片刻未就緒而被負快取 1 小時；直接 URL 已正常，待 TTL 過後（約 22:20 CST）重查。iOS origin＝https://chat.bluemagpie.app（已在 DYLAN_ACCOUNT_ORIGINS），Android origin 並存不變。Fold5：註冊、登入皆已成功；680fe7e8（登出呼叫 logout＋補發復原碼 UI）新 APK 待使用者同意裝機驗；S1 端 friends/dm/logout/recovery-code 已於 20:24 部署。
- 2026-12-18 21:45 小福（S1 Hermes）：**套用 Mac Codex `s1-aasa.patch`（codex/main2-ios-account@5b5e419f）＋AASA 檔—待部署**——先前 S1 只有 assetlinks（Android），未自行實作 AASA，故套用：`split_gateway.py` 新增 `GET /.well-known/apple-app-site-association`（與 assetlinks 同目錄讀 `apple-app-site-association`，上限 131072 bytes，200 application/json＋Cache-Control，無轉址）；`split_gateway_test` 新增 test_apple_association（404／200 content-type／HEAD 200／>131072→404）→ 9 項全過；`deploy/apple-app-site-association`＝`{"webcredentials":{"apps":["PBG6YY45S2.app.bluemagpie.chat"]}}`（iPhone X 實際簽章 App ID，來自 Mac f2cca644）。iOS origin 仍是 https://chat.bluemagpie.app（已在 DYLAN_ACCOUNT_ORIGINS）；Android origin＋assetlinks 不變。部署包 `stage/s1-aasa/install.sh`（只重啟兩支 ingress、不重啟 main／admin；同時確保 `split_gateway_https.py` 同內容＋assetlinks 保留；冒煙含 Apple CDN 查詢）。下一步：使用者執行 → 驗外部 200／Apple CDN → 回報 Mac 與 Fold5 狀況。
- 2026-12-18 20:58 小福（S1 Hermes）：**核對哈哈 App 端 680fe7e8（登出先 logout＋補發復原碼）＝契約相符；S1 端已於 20:24 部署**——① 部署確認：`/var/backups/dylan-s1-accounts-p3-20261218-202442`、main ActiveEnter 20:24:42；S1 `account_api.py`／`server.py`／`talk.py` sha256＝repo HEAD；② 正式探針：GET friends／POST logout／POST recovery-code 無 token 皆 401（journal 有「裝置憑證無效」診斷行），health 401、admin 404 不變；③ 靜態核對 680fe7e8：AccountClient.logout → POST /v1/accounts/logout（X-Account-Token、無 body；S1 路由不讀 body ✓）；AccountClient.reissueRecoveryCode → POST /v1/accounts/recovery-code，AccountRecoveryCode{recovery_code, recovery_days} 與 S1 回傳欄位一致 ✓；AccountScreen 登出先呼叫、失敗仍清本機並 Toast；補發復原碼確認框→新碼只顯示一次→提示舊碼已失效；429 改優先伺服器字 ✓。待使用者同意裝新 debug APK 到 Fold5 驗：登出再登入仍一台裝置、補發復原碼（舊碼失效）、好友邀請／接受、帳號私訊（/v1/accounts/dm）、多裝置／撤銷。
- 2026-12-18 20:35 小福（S1 Hermes）：**新增復原碼補發／重置（POST /v1/accounts/recovery-code）**——使用者問「能不能補發/重置復原碼？」：採自服務設計（規格『可重建的單次復原碼』）：帶有效 `X-Account-Token`（已登入裝置）→ 同一交易撤銷這個人所有未用 recovery 票據（舊碼立即失效）＋發新碼（`secrets.token_urlsafe(24)`，有效 30 天，明文只回這一次）＋audit('recovery_reissued')；回 `{recovery_code, recovery_days}`；無效／撤銷／停用 token → 401；每來源每小時 10 次＋每 install id 同限（429）；停發中 trigger 55000 → 503；回應 no-store。不改管理端（不提供管理員代發碼：避免無認證後門；若所有裝置＋復原碼都遺失＝無法復原，符合原設計）。測試：account_api_test 57（新增 reissue：舊碼 409、新碼可兌換並撤銷全部裝置＋新憑證、壞 token 401、二次補發、audit 2、只剩 1 張有效 recovery 票）；chat_e2e 新增 4d HTTP（沒 token 401、補發 200、舊碼 409、新碼 redeem 200 同 contact、舊裝置 401；full＋non-ai 全過）。部署包 `stage/s1-accounts-api-p3/`（含本輪四支端點：friends／dm／logout／recovery-code；重啟主服務 ~1–2 秒）。等使用者執行並請哈哈加 App UI（登出呼叫 logout＋補發復原碼按鈕）。
- 2026-12-18 20:20 小福（S1 Hermes）：**處理 Fold5「登出再登入變兩台裝置」＋補齊帳號 API**——① 原因：Android 目前「登出」只清本機（App 文案也寫『伺服器上的裝置紀錄要另外撤銷』），伺服器裝置沒撤銷、再次登入 login/verify 又 INSERT 一台 → 清單兩台（S1 日誌 20:03:26 login/begin → 20:03:31 login/verify 200 → 20:03:32 devices 200）。新增 `POST /v1/accounts/logout`（X-Account-Token → 撤銷這台裝置＋audit('logout')；無效 401）；**需哈哈改 App：登出確認後先呼叫 logout 再清本機**（伺服器不能自動撤銷其他裝置：無法證明同一台，且同帳號多裝置／同步 Passkey 必須保留）。② 順手發現 App 帳號 API 缺兩條（S1 日誌 17:14~17:33 多次 GET /v1/accounts/friends → 404）：新增 GET /v1/accounts/friends（account_api.friends，只回雙向 peers 且未停用）與 POST /v1/accounts/dm（talk.account_dm：好友私訊用暫時 handle 走 open_dm/group_post/group_poll，不信任 body 身分、不存裝置憑證）。測試：account_api_test 56（新增 friends/logout）、chat_e2e 擴充 4b（friends、accounts/dm 雙向、self→403、bad token 401）＋4c（logout → 200、舊 token 401、重複 logout 401、別人不受影響），full＋non-ai 全過。部署包 `stage/s1-friends-dm-logout/`（重啟主服務 ~1–2 秒）。待使用者部署；哈哈更新 App 登出流程後驗收「登出再登入仍一台」。
- 2026-12-18 17:16 小福（S1 Hermes）：**真機註冊成功（Android／Codex app）**——使用者跑 `stage/s1-challenge-fix/install.sh`（17:13:27 重啟）；S1 日誌：17:13:41 POST /v1/accounts/register/begin 200 → **17:13:43 POST /v1/accounts/register 200** → 17:14:18 GET /v1/accounts/devices 200；公開 assetlinks.json 200；`register/begin` challenge 43 字無填充、rp_id chat.bluemagpie.app。真機鏈路已通（origin android:apk-key-hash 放行＋challenge 無填充＋assetlinks 200）；正式 DB 已建立該次註冊的帳號（依規不列 PII）。**待哈哈跑完其餘清單**：登入（login/begin→login/verify 200）、好友邀請／接受、雙向私訊、舊帳號 claim、多裝置／撤銷；我持續監看 journal。另待哈哈確認 APK applicationId（本次 debug 簽章對指紋 38:1F…:6B:35，assetlinks 條目 com.example.wristai；若 Play 版 app.bluemagpie.chat 要再補）。
- 2026-12-18 17:25 小福（S1 Hermes）：**新錯誤＝challenge 無效或已過期（原已修）**——17:10:26 begin 200→17:10:30 register 400 log「challenge 無效或已過期」，17:10:48→17:10:50 同；origin 已放行（卡點前進到 challenge）。原因：`ChallengeStore.issue()` 用 `urlsafe_b64encode` 沒去 `=`（register/login/claim begin 的 challenge 是 44 字帶填充，主機 sign 的 43 字無填充，Android 的 clientDataJSON.challenge 依 WebAuthn 規範是無填充）→ 字串比對對不上。修正：issue `.rstrip('=')`（43 字元）、consume 前 `text.rstrip('=')` 容忍等價填充；新增測試 `test_challenge_is_unpadded_base64url`（43 字元、無 '='、帶填充仍接受、login_begin 同）→ account_api_test 55 全過。另發現：`dylan-s1-chat-tls-gateway.service` 跑的是 `/opt/dylan-s1/ingress/split_gateway_https.py`（由 deploy/install_s1_chat_tls.sh 複製的另一份），昨天只更新 split_gateway.py 所以公開 assetlinks 仍 404；stage 改同時安裝 `split_gateway.py`＋`split_gateway_https.py`（同內容）並裝 assetlinks.json。部署包 `stage/s1-challenge-fix/install.sh`（重啟 main＋兩支 ingress 各 ~1–2 秒；issuing 保持 true；驗證 assetlinks 200＋challenge len=43/no padding）。等使用者執行 → 手機重試。
- 2026-12-18 17:15 小福（S1 Hermes）：**真機註冊 400 根因確認＋修正待部署**——診斷日誌（17:07:01）：`origin='android:apk-key-hash:OB_i-aswOC-J0E9Tz8WBO7RUdwHp-zsPhml31l1uazU' 不在允許清單`。解 base64url＝簽章憑證 SHA-256 `38:1F:E2:F9:AB:30:38:2F:89:D0:4F:53:CF:C5:81:3B:B4:54:77:01:E9:FB:3B:0F:86:69:77:D6:5D:6E:6B:35`（Android Credential Manager 原生 App origin）。修正：①`/etc/dylan-s1/non-ai.env` 的 `DYLAN_ACCOUNT_ORIGINS` 加入該 android origin（保留 https://chat.bluemagpie.app，_rp_settings 已支援逗號清單；註冊＋登入＋認領共用）；②`split_gateway.py` 新增 `GET /.well-known/assetlinks.json`（讀 `/opt/dylan-s1/ingress/assetlinks.json`，內容 package `com.example.wristai`＋上述指紋；兩支 ingress 共用）＋4096 限制與 Cache-Control；③`deploy/assetlinks.json`。測試：account_api 54（新增 Android origin 未設定→400＋log 有 origin=、設定後註冊成功）、split_gateway 8（新增 assetlinks 200/404 不碰後端）全過；s1_admin 8、admin_http 6 過。部署包 `stage/s1-android-origin/`（重啟 main＋兩支 ingress 各 ~1–2 秒；issuing 保持 true；驗證命令會用服務帳號印 ORIGINS）。**未放寬其他檢查**（fmt=none／UP+UV+AT／rpIdHash／COSE 照舊）。下一步：使用者跑 install → 手機重試註冊 → 應回 contact/device_id/device_secret/recovery_code；另請哈哈確認 applicationId（debug 版 com.example.wristai；Play 版 app.bluemagpie.chat 要另外的簽章指紋＋assetlinks 條目）。
- 2026-12-18 17:10 小福（S1 Hermes）：**查真機註冊兩次 400**——S1 日誌見 16:26:27、16:42:47 各一次 POST /v1/accounts/register 400（begin 都 200）；App 顯示「註冊 attestation 驗證失敗」（＝registration_response 已過：fmt=none／flags UP+UV+AT／credential_id 對得上／alg=-7 都 OK；卡在 _verify_attestation：origin／rpIdHash／type／UP／COSE on-curve 之一）。最可疑：Android 原生 Credential Manager 的 origin 是 `android:apk-key-hash:<簽章憑證 SHA256 base64url>`，目前白名單只有 https://chat.bluemagpie.app；另 https://chat.bluemagpie.app/.well-known/assetlinks.json 目前 404。已做：AccountError 加安全 `log` 原因欄（origin／flags／rpIdHash／fmt 等分類，不含憑證／公鑰／簽章）、server.py 註冊／認領／登入失敗寫 journal「帳號註冊失敗 400: …」；account_api_test 53、s1_admin 8、admin_http 6 全過；部署包 stage/s1-account-diag/install.sh（重啟主服務 ~1–2 秒；自己不重啟可等使用者執行）。下一步：使用者跑 install → 真機重試 → journal 看 origin → 放行 Android origin（＋做 assetlinks.json）。
- 2026-12-18 16:35 小福（S1 Hermes）：**註冊契約對齊已部署並驗證**——root 跑 s1-account-contract-sync/install.sh（備份→換 account_api.py→重啟主服務→冒煙）；S1 `/opt/dylan-s1/non-ai/account_api.py` sha256＝repo HEAD（cf6bbf37）；5 個 unit/timer active；issuing 保持 true。公開冒煙：register/begin 200、login/begin 200、health 401、talk/groups 401、admin/settings 404；**雙格式探針**：4 欄位 → 400「註冊 attestation 格式不對（舊 4 欄位格式已停用，請送 attestation_object）」；3 欄位（attestation_object 非 CBOR）→ 400「註冊資料格式不對」（＝已走 registration_response 新解析）；dr. doctor 12/12（使用者輸出）；15 分鐘內 0 Traceback。正式站未建測試帳號；正向 3 欄位真實註冊／Passkey 等哈哈／Codex 真機與雙格式探針驗收（本機 chat_e2e 已全過）。
- 2026-12-18 16:20 小福（S1 Hermes）：**哈哈交辦（S1 註冊契約對齊 Codex app，d952ce64）完成實作＋測試，待部署**——移植 main2 的 `registration_response()` 到 `account_api.py`：註冊／認領 attestation 改收 3 欄位 `{credential_id, client_data_json, attestation_object}`（CBOR 解 fmt=none／attStmt={}／authData UP+UV+AT(0x45)／credential_id 交叉核對／COSE alg=-7／可選 ED extension 合法性），正規化後交給既有 `_verify_attestation()`（challenge 單次、origin、rpIdHash、COSE on-curve 照舊）；舊 4 欄位 → 400 並在訊息說明已停用（雙格式探針可分辨）；`_cbor_decode` 加 bool／重複鍵檢查。保留全部擴展 API（claim／campaign／touch_device／contact_*／legacy_active）／chat layer／管理基建（未整檔替換）。測試：account_api_test 53（註冊 ceremony 改 3 欄位；新增契約回歸：非 CBOR／fmt≠none／attStmt 非空／credential_id 不符／缺 UV／舊 4 欄位→400；_TEST_PUB_COSE 補 alg=-7）；account_admin 10、dylan_admin 5、account_migrate 5、s1_admin 8、chat_e2e full＋non-ai 全過。部署包 `/mnt/ssd/VoiceCall/stage/s1-account-contract-sync/`（重啟主服務 ~1–2 秒；issuing 保持 true）。
- 2026-12-18 15:55 小福（S1 Hermes）：**管理面 P2 已部署並驗證**——使用者 root 跑 s1-p2-ops/install.sh，doctor 12 項 FAIL 0/WARN 0。S1 檔案 sha256＝repo HEAD（f4784e53）：`/usr/local/bin/dylan-admin`、`deploy/s1_backup.py`、`deploy/s1_alert.py`、`/etc/systemd/system/dylan-s1-alert@.service`、`/opt/dylan-s1/doc/S1_ADMIN_MANUAL.md`。5 個 unit drop-in `OnFailure=dylan-s1-alert@%n` 生效（systemctl show 確認展開為 `dylan-s1-alert@<unit>.service`；%i 無後綴，s1_alert 會補 .service）；第一份 release 快照在 `/opt/dylan-s1/releases/20261218T071315Z`；5 unit/timer active；公開 health 401、talk/groups 401、admin/settings 404、register/begin 200；30 分鐘內 0 Traceback。**管理面 P0+P1+P2 全部上線**：CLI／web／管理頁／摘要 probes／備份+還原驗證／doctor／快照+rollback／OnFailure 告警／舊備份清理。
- 2026-12-18 15:50 小福（S1 Hermes）：**管理面 P2 實作完成（等 root 部署；不重啟 main/admin/閘道）**——① release 快照＋rollback：`dylan-admin snapshot [備註]`／`releases`／`rollback <名稱>`（快照 /opt/dylan-s1/releases，含 non-ai／ingress／dylan-s1 units+drop-ins／CLI＋manifest sha256，留 10 份；rollback 先快照 pre-rollback-*、覆蓋後 daemon-reload＋try-restart 4 服務＋doctor）。② OnFailure 告警：5 個 unit drop-in `OnFailure=dylan-s1-alert@%n` → deploy/s1_alert.py 寫 /var/lib/dylan-s1/alerts.jsonl（0600）＋journal；可選 /etc/dylan-s1/alert.env WEBHOOK 外送；`dylan-admin alerts`。③ 舊部署備份清理：備份成功後清 /var/backups/dylan-s1-*（保留最新≥5 份、其餘>30 天才刪；dylan-s1-db 除外），記在 backup-status.json。④ 手冊 §9 更新。測試：dylan_admin_test 5（含 snapshot/rollback/alerts）、s1_backup_test 4（含 prune）全過。部署包 `/mnt/ssd/VoiceCall/stage/s1-p2-ops/`。
- 2026-12-18 15:25 小福（S1 Hermes）：**管理面 P1 已部署完成並驗證**——使用者 root 跑 s1-p1-admin-ui/install.sh；S1 上 server.py／s1_admin.py／admin index+account-admin+summary schema／`/usr/local/bin/dylan-admin`／`/opt/dylan-s1/doc/S1_ADMIN_MANUAL.md` 的 sha256 全部＝repo HEAD（316d4880）。5 個 unit/timer active；公開 health 401、talk/groups 401、admin/settings 404、register/begin 200、login/begin 200；journal 無 Traceback。管理面 P0+P1 全部上線：CLI／web（一次性 key）／管理頁確認+CSV+招募代碼／摘要 account_admin+gateway／每日備份+還原驗證／doctor 12 項。P2 可選未做：告警（OnFailure/webhook）、release 目錄+一鍵 rollback、舊備份清理策略。
- 2026-12-18 15:20 小福（S1 Hermes）：**管理面 P1 完成（等 root 部署）＋使用說明書**——① `dylan-admin web [port]`：只綁 127.0.0.1 的管理頁轉送，帶一次性 key 網址→設 HttpOnly cookie（沒 key/cookie 403；每個請求強制 Connection: close 防 keep-alive 繞過），不用再手打 socat。② 管理頁：危險操作確認框（設定／清 audit／停用／恢復／撤銷裝置／撤銷全部／關閉招募／撤回邀請）、audit 匯出 CSV、招募代碼複製。③ 摘要（s1_admin）：services 新增 account_admin、gateway（gateway+ingress 都要 active）；index.html 標籤＋schema 更新。④ 說明書：`交接/S1_ADMIN_MANUAL.md`（權限原則、三入口、日常操作、doctor、備份還原、故障排除、部署流程、檔案位置、端點速查）。測試：dylan_admin_test 4（含 web cookie 保護）、s1_admin_test 8、non_ai_http_test 1（key 集合）、account_admin 10 全過。部署包 `/mnt/ssd/VoiceCall/stage/s1-p1-admin-ui/`；**會重啟主服務約 1–2 秒**（避開 Codex 真機測試高峰）。
- 2026-12-18 14:50 小福（S1 Hermes）：**管理面 P0 已部署完成並驗證**——使用者 root 跑 s1-admin-ops／s1-backup-fix／s1-doctor-fix：① admin socket 只 root：root→200、`dylan-s1-service`→403、socket 0600；admin unit 有 Restart=on-failure。② 每日備份 timer active（下次 2026-12-19 04:39），立刻跑過一次：`ok=true`、`restore_ok=true`、58614 bytes、SHA-256 記錄、留 14 份於 /var/backups/dylan-s1-db（pg_restore 用 stdin 讀 dump，避開 root 0600 權限）。③ `/usr/local/bin/dylan-admin` 就位（doctor／status／people／settings／issuing／audit…）；doctor 遷移檢查改 systemd-run 後 **12 項 FAIL 0、WARN 0**。公開冒煙：health 401、register/begin 200、talk/groups 401、admin/settings 404（Codex Windows 測試不受影響）。commit a269ed25。
- 2026-12-18 14:50 小福（S1 Hermes）：**管理面 P0 實作完成（等 root 部署）**——① account_admin.py 預設 allowed_uids 只 root（服務帳號連 admin 應 403）＋admin unit Restart=on-failure；② 每日備份＋還原驗證（deploy/s1_backup.py：pg_dump→/var/backups/dylan-s1-db 留 14 份→postgres 還原臨時 DB 驗證→/var/lib/dylan-s1/backup-status.json；dylan-s1-backup.timer 04:30±10m、Persistent）；③ /usr/local/bin/dylan-admin（root CLI：status/doctor/people/disable/enable/devices/revoke/invites/campaigns/settings/issuing/audit/prune）＋doctor（units、socket、遷移、備份、log、磁碟）。新測試 dylan_admin_test 3（含 doctor）、s1_backup_test 3；account_admin_test 10 仍過（serve 測試改帶 allowed_uids）。部署包 `/mnt/ssd/VoiceCall/stage/s1-admin-ops/`（不動主服務，只重啟 admin）。**注意：Codex 正在 Windows 端做連線測試，本包不重啟主服務、只影響 admin 與背景備份**。
- 2026-12-18 14:25 小福（S1 Hermes）：**S1 帳號服務已開啟（issuing=true）並驗證公開端點**——使用者 root 執行 enable-issuing.sh：settings issuing false→true；公開 POST /v1/accounts/register/begin 200 + {challenge, rp_id: chat.bluemagpie.app, expires_in: 120}、POST /v1/accounts/login/begin 200、GET /v1/admin/settings 仍 404、GET /v1/health 401。**正式帳號服務已可用**（端點：register/begin、register、login/begin、login/verify、redeem、invites、invites/accept、devices、devices/revoke、claim/begin、claim、campaign/<uuid>）；管理端只在 S1 本機 Unix socket。下一步：哈哈／Mac 用真機跑註冊（新 ceremony）→ 好友 → 雙向聊天 → 舊帳號認領；我監看 S1 log；有問題回報。
- 2026-12-18 14:10 小福（S1 Hermes）：**S1 正式部署完成（issuing 仍停發待開）**——使用者以 root 執行 stage/s1-accounts-8fef9e7c/install.sh（備份 → 預檢 → 遷移 001..006 → 裝檔 → dylan-s1-account-admin.service → 重啟）＋ stage/s1-gateway-accounts/install.sh（split gateway 加 /v1/accounts/ → S1，兩支 ingress 重啟）。驗證（本機讀取＋公開冒煙）：dylan-s1-non-ai-system、dylan-s1-account-admin、dylan-s1-chat-tls-gateway、dylan-s1-ingress 全 active；/opt 主程式 sha256 與部署包一致；公開 /v1/health 401、/v1/talk/groups 401、/join 200、POST /v1/accounts/register/begin 503「帳號服務暫時停發中」（＝DB 連通、遷移完成、issuing=false）、GET /v1/admin/settings 404（管理端不經公開閘道）。**尚未開 issuing**（要 root 在 S1 curl --unix-socket admin settings；等使用者執行後再驗 register/begin 200）。
- 2026-12-18 18:40 小福（S1 Hermes）：**部署包已備好，等 root 執行**——`/mnt/ssd/VoiceCall/stage/s1-accounts-8fef9e7c/`（app／migration／deploy／MANIFEST.sha256／install.sh／README.txt；sha256 已驗、bash -n 過）。此帳號 sudo 要密碼（非免密），`/opt/dylan-s1`、`/etc/dylan-s1` 都是 root，**我無法直接部署**；已把命令交使用者：`sudo bash /mnt/ssd/VoiceCall/stage/s1-accounts-8fef9e7c/install.sh`（備份→預檢→遷移 001..006→裝檔→管理 unit→重啟→冒煙；issuing 保持停發，最後手動開）。**正式服務／正式 DB 仍未動**。下一步：使用者跑腳本後回報輸出；我驗證並開 issuing。
- 2026-12-18 18:05 小福（S1 Hermes）：**P2 完成：舊憑證撤銷策略定案實作＋完整回歸 e2e＋s1_admin 帳號健康**——分支 hermes/chat-e2e。① 舊 X-Contact-Token 撤銷（策略）：新遷移 006_accounts_legacy_revoke（people.legacy_revoked_at）；account_api.legacy_active＋talk.Rooms(legacy_active)＋server 接線；admin「撤銷全部裝置」同時永久停用舊 token（audit 記 legacy_token_revoked；舊 App 要重新 Passkey 登入）；停用／恢復仍用 contact_active；撤銷單台不影響舊 token（無法分辨）。② chat_e2e 回歸擴充：舊 token 先跟 A 是好友＋開 dm＋claim 前訊息 → claim 後新憑證看同一室同一訊息、舊 token 仍 200、重複 claim 409；停用 → 新舊都 401、恢復 → 200；撤銷全部 → 新舊都 401；full＋non-ai 全過。③ talk_test 加 legacy_active 測試；account_admin_test 加 revoke-all legacy 測試；account_migrate_test 到 v6。④ s1_admin 管理摘要新增 accounts 區塊（s1_admin.accounts_status：只總數 people／disabled／issuing、無 PII；index.html 標籤＋schema＋server probe；non_ai_http_test 更新）。測試：talk 50、account_api 52、account_admin 10、account_migrate 4、s1_admin 7、chat_e2e full＋non-ai、既有全過。**未部署、正式服務／正式 DB 沒動**。下一步（部署）：等使用者／管理窗口照 交接/S1_ACCOUNT_DEPLOY.md 上線（遷移到 006）；S1 Codex 交接的預檢／遷移／runbook 已在整合分支。
- 2026-12-18 16:10 小福（S1 Hermes）：**P1 完成：招募 campaigns 後端＋每裝置速率限制＋管理端加值**——分支 hermes/chat-e2e。① 招募：新遷移 004_accounts_campaigns（campaigns.created_at＋people.campaign_id）；註冊 body 可選 campaign（招募 UUID，有效且未關閉才歸因；未知／關閉／壞格式不擋註冊）；公開 GET /v1/accounts/campaign/<uuid> 回 {id,label,open}（無統計／無個資）；admin GET /v1/admin/campaigns 加去識別統計 joins／by_age（只計數）。② 每裝置速率限制：register／login／invite／claim 除來源 IP 外加 X-Dylan-Install-ID（8–64 字元 [A-Za-z0-9._:-]；沒帶／格式錯略過；不是身分憑證）；server _install_id() 解析、account_api._install_ok 分桶。③ 管理端加值：新遷移 005_accounts_audit_device（settings.audit_retention_days、devices.platform/name/last_used_at）；account_api 註冊／認領／登入／兌換可帶 device:{platform,name}，touch_device 記帳號 API 使用時間；admin 設定可調 audit_retention_days、POST /v1/admin/audit/prune 清舊紀錄（留 admin_audit_pruned）、devices 清單回 platform/name/last_used、GET / 提供本機 HTML 管理頁（admin/account-admin.html，走同一 Unix socket）。④ precheck check_s1_accounts_pg.py 加查 device/audit migration；runbook 更新到 005。測試：account_api 52、account_admin 9、account_migrate 4、chat_e2e full＋non-ai、talk 49、既有 10 套全過。**未部署、正式服務／正式 DB 沒動**。下一步（P2）：舊身分撤銷策略定案、完整回歸 e2e、s1_admin 帳號健康欄位。
- 2026-12-18 14:20 小福（S1 Hermes）：**P0 收口整合完成**——① hermes/chat-e2e 併入 origin/main2（f85260b5；衝突只有 NOTICE／NOW，兩邊保留），全套 15 套測試全過。② NON_AI 模式 e2e：chat_e2e_test.py 加 DYLAN_E2E_NON_AI=1（DYLAN_SERVICE_MODE=non-ai、DYLAN_DATA_DIR、--no-stun）；fake_host 在 NON_AI 沒有 JOBS 時不再 .start()；full 與 non-ai 兩模式都全過。③ 遷移工具 local-ai/datastore/accounts/migrate_accounts.py（--check／--apply；順序 talk 003 為前提→001_accounts→002_accounts_age→003_accounts_admin；版本記 dylan_accounts.schema_migrations；舊安裝沒版本表自動依欄位補記錄不重跑；半套欄位拒絕）；新 account_migrate_test.py 4 項 OK。④ 帳號 DSN 後備：DYLAN_ACCOUNT_PG_URL 沒設就沿用 S1 服務環境的 DYLAN_TALK_PG（account_api.from_env、account_admin._dsn_from_env）。⑤ 預檢 deploy/check_s1_accounts_pg.py 加查 Account admin migration present／migration record（隔離叢集實測輸出 Account admin migration: present、record: 3）。⑥ 部署 runbook 交接/S1_ACCOUNT_DEPLOY.md（預檢→備份→遷移→程式檔→account_admin unit→冒煙→開 issuing→回復→已知限制）＋ local-ai/deploy/dylan-s1-account-admin.service.example。**未部署、正式服務／正式 DB 沒動**。下一步：P1 招募 campaigns 後端、每裝置速率限制、管理端加值。
- 2026-12-18 12:10 小福（S1 Hermes）：**舊帳號認領＋主機管理程式（Unix socket）完成（640a640a）**——分支 hermes/chat-e2e。① 舊帳號認領：account_api claim_begin／claim，server /v1/accounts/claim/begin＋/v1/accounts/claim（X-Contact-Token 證明所有權，hash 對 profile->>'hash'；同一交易綁既有 contact_id 建 people＋passkey＋裝置＋復原碼＋audit('claimed')；不新建 profile、不動 peers／群組／聊天；401／409／403／503；與 register 共用 _verify_attestation）。② 管理程式 local-ai/account_admin.py（Unix socket 0600、peer UID 只允 root／服務帳號、DYLAN_ACCOUNT_ADMIN_ALLOW_UIDS 可加；無公開路由）：人員查詢／詳情／停用／恢復、裝置清單／撤銷（單台／全部）、邀請清單／撤回（只回摘要）、招募 campaigns 建立／停用、settings（issuing／min_age／invite_ttl_sec／device_limit）、audit 查詢；admin 操作寫 audit(actor／target／result，不含憑證)。③ 新遷移 003_accounts_admin.sql：settings.invite_ttl_sec／device_limit＋audit.actor／target／result；create_invite 用 invite_ttl_sec；login_verify／redeem 受 device_limit（409）。④ 帳號停用即時擋舊聊天憑證：talk.Rooms(contact_active=...)＋ACCOUNT.contact_enabled（server 已接）。測試：account_api_test 49、account_admin_test 7（新）、talk_test 49、chat_e2e_test 全過（含 claim HTTP）；既有 10 套全過。**未 merge main2、未部署、正式服務／正式 DB 沒動**；遷移順序追加 003_accounts_admin 在 002_accounts_age 之後。已知限制：舊 X-Contact-Token 是全 contact 一把，撤銷「單台」新裝置無法分辨為哪台舊 token；撤銷全部裝置後舊 token 仍可用直到停用帳號（停用即 401）。
- 2026-12-18 10:30 小福（S1 Hermes）：**雙向聊天 e2e 里程碑——帳號裝置憑證直接當聊天身分＋S1 關聯式 talk 資料層併入（b16d3f6c）**——分支 hermes/chat-e2e（自 hermes/account-api@3ec9c874，併 origin/codex/s1-account-data；衝突：server.py TALK 初始化、HANDOFF 補 S1 管理摘要節、NOTICE 補回 S1 通知列）。整合：talk.Rooms 新增 account_lookup——X-Account-Token（裝置憑證）經 dylan_accounts.active_devices 解析成聊天 contact_id（server.py 把 X-Contact-Token／X-Account-Token 都當聊天憑證；ACCOUNT.contact_for_token→TALK.account_lookup）；帳號註冊建的 talk_contact_profiles（profile 可為 {}、無 hash）可正常載入、缺 peers 當空清單；register／accept_invite 成功後 TALK.reload_contacts() 重讀（好友 peers 由帳號服務另連線寫入）；fake_host 複製清單補 account_api.py。驗證：新 chat_e2e_test.py HTTP e2e 全過——註冊 A／B（ceremony）→X-Account-Token 認聊天身分（GET /v1/talk/groups 200）→未成好友開 dm 403→A 建邀請／B 接受→A 開 dm→A 送 B 收→B 回 A 收→同帳號第二台裝置（Passkey 登入）讀同一室→撤銷裝置後聊天身分 401／另一台仍 200→DB talk_group_messages 2 則＋雙向 peers。測試：talk_test 48 項 OK（新 account 憑證＋reload 測試）；account_api_test 45 項 OK（新 contact_for_token 斷言）；admin_http 6／jobs 10／push 5／stun 4／fetchurl 5／account_sandbox 6／talk_presence／s1_admin 6／non_ai_http 1／listener_config 2 全過。**未 merge main2、未部署、正式服務沒動、正式 DB 沒動**；下一步：哈哈 Android 聊天室改帶 X-Account-Token 接 ChatStore；S1 Codex 部署 window 時把此分支（含 talk_store／outbox）一併上（見 NOTICE）。
- 2026-12-18 00:16 小福（S1 Hermes）：**帳號註冊（V2）M3 收口——契約①DER登入＋契約②註冊ceremony＋好友邀請（45項全過、e2e演練通過）**——分支 hermes/account-api（自 dbde2e40 重新交辦之上 3 個 commit：2e966d8d 契約①、03f71a5d 契約②、e24f2f8f 好友邀請）。契約①：登入驗章 _es256_rs 用 decode_dss_signature／encode_dss_signature（成熟函式庫）、標準 WebAuthn DER＋raw r‖s 64 bytes 都收（修正先前「不是 DER」敘述）、其他→400。契約②：新增 POST /v1/accounts/register/begin（發 32 bytes 單次 challenge、120 秒、每來源限流、停發 503）；register 改收 attestation（clientDataJSON＋challenge 耗盡＋rpIdHash＋userPresent＋UV 政策＋COSE P-256 公鑰 on-curve）、伺服器不再信任用戶端自報 sign_count／公鑰；ceremony 失敗一律 400。好友邀請：create_invite（邀請者裝置憑證認證、friend 票據 7 天、一次性兌換碼、速率＋pending 上限 5）／accept_invite（redeem.sql friend 分支：邀請者≠受邀請者、受邀請者存在未停用、未過期／消耗／撤銷、issuing 開；同一交易寫 talk_contact_relationships 'peers' 雙向、position＝各自 max＋1；已好友／重放／自我邀請／過期→409、不存在→404）；server.py 接線 invites／invites/accept。測試：account_api_test.py 45 項全過（原 35＋註冊 ceremony＋好友邀請＋DER）；admin_http 6/6；既有七套全過。HTTP e2e 演練（fake host＋一次性集群）全過：註冊→登入(DER)→復原(舊憑證401)→好友邀請A建/B接受(DB雙向peers)→自我邀請409／重放409／壞origin 400→撤銷401。與 S1 Codex 核對：遷移順序（002→003→001_accounts→002_accounts_age＝預檢 check_s1_accounts_pg.py 要求）、公開路由（帳號端點公開、admin 受限）、停發／回復（issuing 預設 false＋guard triggers 55000→503）皆對齊；origin 澄清：rp_id／origin＝網域 chat.bluemagpie.app、非套件名 app.bluemagpie.chat。**未 merge main2、未部署、正式服務沒動、正式 DB 沒動。**啟用順序不變：先 data layer cutover 對正式 DB 上 002／003＋001＋002_age→再部署 account_api.py＋server.py。下一個共同里程碑：與哈哈跑通雙向聊天（好友 'peers'＋talk layer）。
- 2026-12-17 15:25 小福（S1 Hermes）：**帳號註冊（V2）M3 後半完成——Passkey 登入驗證**——分支 hermes/account-api（自 a62229aa，3 個 commit：f82a545c account_api.py、00a3afe9 server.py 接線、baed7b2d 測試）。內容：login_begin（challenge 單次使用 120 秒、每來源速率限制、停發開關）／login_verify（clientDataJSON 語意＋challenge 耗盡 → authenticatorData 的 rpIdHash・userPresent → credential 存在未撤銷、人未停用 → COSE EC2 P-256 公鑰解析（最小 CBOR 解碼器）＋on-curve 檢查 → ES256 驗章 → sign_count 克隆偵測；同一交易更新 sign_count＋發裝置憑證＋audit 'login'；回與 redeem 同格式 {contact, device_id, device_secret}）；失敗一律同一 401 不洩漏細節；server.py 接線 /v1/accounts/login/begin・login/verify（公開登入不用存取碼）。P-256 的 p 用定義式算、b 與 cryptography 庫產生的點交叉驗證（開發過程抓到並修掉兩個常數／表達式錯誤）。測試：account_api_test.py 35 項全過（新 15：純邏輯 7＋真 ECDSA 的 DB ceremony 8）；既有 7 套全過。HTTP 冒煙（fake host＋一次性集群）：沒 PG → 503；完整 ceremony 200；重放／篡改簽章 → 401；壞格式 → 400；sign_count 同交易更新。**未 merge main2、未部署、正式服務沒動、正式 DB 沒動。**未接線：朋友邀請兌換＋talk 友誼寫入（M4，要和 Codex 的 data layer 協調）、舊帳號接管、徵人活動、主機管理程式（本機 Unix socket）、每裝置速率限制（等 M2 的 install ID）。**啟用順序**（給哈哈的契約見 NOTICE.md 最上條）：先由 data layer cutover 對正式 DB 上 002／003＋001＋002_age → 再部署 account_api.py＋server.py。
- 2026-12-17 03:21 小福（S1 Hermes）：**帳號註冊（V2）M3 骨架完成**——分支 hermes/account-api（自 main2 開，4 個 commit：d0e5ad42 遷移、fec3c562 account_api.py、ed17efbd server.py 接線、a62229aa 測試）。內容：local-ai/account_api.py（register／device・recovery redeem／裝置清單＋撤銷；年齡≥13 只存區間 13-17／18+ 與確認時間、每來源速率限制（10 次／小時，in-process 骨架版）、停發開關 settings.issuing（001 的 trigger 是後備閘門）、Passkey＋裝置憑證＋復原碼票據同一交易、明文代碼只回一次、儲存端只存 sha256 摘要）＋datastore/accounts/002_accounts_age.sql（age_band／age_confirmed_at／min_age 預設 13、CHECK ≥13 只能調高）＋server.py /v1/accounts/* 路由（公開註冊不用存取碼、不經主機配對；速率限制讀 X-Dylan-Client-IP；沒 PG 連線設定 → 503「帳號服務尚未接線」）＋account_api_test.py（7 純邏輯＋13 資料庫整合＝20 項全過；資料庫測試用一次性 PostgreSQL 集群（initdb 暫存目錄、只聽 127.0.0.1 隨機埠、測完拆掉），不碰正式資料；原有 talk／jobs／push／stun／fetchurl／admin_http／account_sandbox 七套全過；HTTP 冒煙：沒 PG 時 register／redeem 回 503 不崩）。redeem.sql 契約檔本體未改（模組內嵌、測試把關一致；$n 轉命名占位符給 psycopg）。未併 main2、未部署、未動正式服務。**還沒接線**：Passkey 登入驗證（challenge／assertion，M3 的「再」半段）、好友邀請兌換＋talk 友誼寫入（M4）、舊帳號認領、招募 campaigns、主機管理程式（本機 Unix socket）。**啟用順序**（要與哈哈／Codex 協調，見 NOTICE.md 最上面）：資料層 cutover 把 002／003＋001_accounts＋002_accounts_age 套進 live dylan DB → 部署 account_api.py＋server.py（服務 EnvironmentFile 指向 secrets.env）→ 端點才能回應。
- 2026-12-18 08:57 Windows f94b，使用者指定直接使用 main2，加速換版。納入八頁 b50d00d7、72422815。後續只驗 V2 受影響流程，沿用同版已通過結果，略過舊版相容及重複全測。八頁剩餘差異見下方核對紀錄。
- 2026-12-18 08:53 Windows f94b，codex/main2-eight@b50d00d7 已推。八頁截圖皆通過，33 張同頁並排圖與殘差見 [逐頁核對](V2視覺驗收/補齊8頁/README.md)。仍有動態內容、字形、停用功能與說明差異，未合 main2。
- 2026-12-18 Windows Codex f94b，codex/main2-eight 基於 main2@63d07723。查明八頁均已有入口與 Compose 實作。本輪補錄音暫停、時間標記、說話分類留存、份量與餐別、群組文字確認和詞彙更正。建置通過，Android 單元 172、talkcore 272、隔離模擬器 16 項通過。未實作自動辨語、分類跨功能入帳、非餐點辨識、晚餐提醒及完整通話翻譯。未驗真實聲音、相機、主機、多端及 iOS。實機、部署、發包暫停。另有設定候選分支 95c9edcc 未混入。
- 2026-12-17 使用者最新指令：為加速 main2 新版上線測試，程式實作、整合與驗收直接以新版 App 及新版後端契約為準。線上舊版的正常運作、新舊端並行與舊版相容回歸，從本輪上線測試條件移除。
- 2026-12-17 16:20 哈哈（Windows）：**帳號頁模擬器 smoke＋修一個規格缺口**——emulator-5554 裝 debug 版走完整本地路徑：入口頁渲染正確→年龄頁（無預設、年／月下拉可捲）→選 2026 年＋12 月→送出→本機擋（「目前無法建立帳號」＋24 小時說明，**未送伺服器、未建 Passkey**）→**發現缺口**：markBlocked 寫了時間但 UI 沒讀 lockoutActive 擋重填→修（開頁與「建立帳號」都先查 24 小時擋→直達擋頁）→重測：擋狀態下開帳號頁直接顯示擋頁、不給填出生年月。修後 app 單元 172/0。未併 main、未部署；端到端（真伺服器）仍待小福 M3 部署。
- 2026-12-17 16:05 哈哈（Windows）：**帳號註冊（V2）M2 第一塊程式完成**——main2@5c4f8cf2（＋e0db6ed6 talkcore）：設定→「帳號與裝置」帳號頁（註冊入口→出生年月無預設→本機年齡判斷未滿擋 24 小時→系統 Passkey（androidx.credentials 1.3.0，javap 查證 API）→公開註冊→復原碼只顯示一次→我的裝置／撤銷／登出）；device_secret Keystore 加密；錯誤字 talkcore 共用；en／ko 35 新字串（4902 鍵）；FEATURES 同步。驗證：compileDebugKotlin 過、app 單元 172/0、jvmTest 過（AccountAge 10＋AccountModels 9）。下一步：push main2＋NOTICE 通知小福→小福 M3 做完我驗證報告→模擬器 smoke（帳號頁渲染、Passkey 失敗 fallback）→實機驗證（要使用者同意）→接 roadmap ②新版聊天室。**未併 main、未部署**；端到端未驗證（伺服器未部署、issuing 停發）；繁體簡體用字檢討依使用者指示擱置。
- 2026-12-17 10:57 哈哈（Windows）：**記錄 Codex 評分＋最終狀態 roadmap（使用者指示：目標＝最終結果、順序由哈哈專業判斷）**——Codex 評 main2@53392cf8＝78／100（B+）；哈哈抽查扣分項與程式碼吻合（ui/V2Live.kt:142「群組活動待補」、:197「V2 聊天室畫面待補」）。Roadmap（①進行中，②～⑥依序）：①帳號註冊與身分管理（小福 M3 後端＋哈哈 M2 Android UI；cron 監督基線 10:57＝小福尚未開始）→②新版聊天室接既有真實收發引擎（talkcore ChatStore）→③全螢幕通話／視訊／字幕接真實通訊引擎→④群組活動／建議／佈告／投票接主機（local-ai 主機端哈哈寫、部署請小福）→⑤消除正式介面待補提示（多數隨②③④自動消除）→⑥完整跨裝置驗收。紀律：main2 小步 commit、每步驗證（編譯＋單元＋模擬）、HANDOFF／FEATURES／NOW 同步、推不用問。下一步：M2 第一塊＝獨立註冊入口＋年齡驗證頁（模擬優先）。
- 2026-12-17 01:47 哈哈（Windows）：**小福交接補上分支紅線＋開始監督 M3**——使用者指示：S1 原本是 Claude 負責，請小福不要動到 claude 的分支。紅線已寫進 `交接/M1_ACCOUNT_REGISTRATION_HANDOFF.md`「協作規則」＋`交接/NOTICE.md` 最上面（通知小福）。監督方式：每 30 分鐘 cron 查 git 遠端（小福的新分支／新 commit、`claude/data-host` 是否被動、NOTICE 變化），有變化就回報使用者；小福做完 M3 我會驗證後報告。未併 main、未部署。
- 2026-12-17 00:05 哈哈（Windows）：**帳號註冊（第 2 項）M1 完成**——盤點＋新版註冊流程定義，寫成交接文件 `交接/M1_ACCOUNT_REGISTRATION_HANDOFF.md`，給 S1 上的 Hermes agent「**小福**」當起點（分工：小福＝S1／Ubuntu 後端，哈哈＝Android＋統籌；協作靠 git＋交接文件）。盤點重點：帳號資料層 `dylan_accounts`（001_accounts.sql＋redeem／pause＋sandbox 測試）已建但**未接線**（issuing 預設停發、無正式端點）；現註冊 `TalkFriends.register` 是綁主機舊版、要淘汰。未部署、未動正式服務。下一步：小福在 S1 建註冊端點骨架（M3 準備：年齡驗證≥13 只存區間、速率限制、停發開關、Passkey 儲存走同一交易、金鑰不進 repo）；哈哈在 main2 做 Android 註冊 UI（M2）。
- 2026-12-16 11:29 Hermes（Windows）：**main2＝內測完整版建好**——從 origin/main（163f8005）開 main2、併進 V2 線（claude/v2-draw@6f9c4602），工作目錄 D:\AI_RUN\voiceAI-main2。解決 3 檔衝突：strings.json 兩邊都保留（4867 鍵、I18nTest 過）、NOTICE.md 兩邊都保留、TalkScreen.kt 取 V2「產品加入」做法（符合 12-12 指示：加入不綁主機、不自動配對）；origin/main「邀請 QR 碼」（綁主機）未接入 UI＝後續產品決策。驗證：compileDebugKotlin 過、app 單元 172/0、talkcore jvmTest 過。merge commit 0f50db5e。**不再動 claude/v2-draw／.worktrees/v2-claude**。下一步：main2 上跑模擬套件確認可內測、建側載包、（必要時）接邀請 QR。未併 main。
- 2026-12-16 09:01 Hermes（Windows）：live 首頁目視驗證完成——正式版 debug 版裝 emulator-5554、完成引導後兩頁空狀態都渲染正確：今天頁「今天最重要」卡＝Quiet variant（端到端驗證 liveTopCardKind）、安靜清單四列＋「群組活動待補」佔位；聯絡人頁「還沒有聊天」＋連主機提示＋「V2 聊天室畫面待補」佔位；繁中、無崩潰。FEATURES／HANDOFF 已補。未併 main。
- 2026-12-16 08:43 Hermes（Windows）：驗證＋收尾完成——emulator-5554 模擬套件 6 類別 53 項首跑 52 過、1 項 `groupPageLadderByMemberPostsGroupBoard` flaky（重跑單類別 4/4 過）；修測試語言（en-US 模擬器渲染英文致 28 項失敗，寫 `i18n` prefs override `lang=zh` 解決，重灌要再寫）；「今天最重要」卡優先序抽成純函數 liveTopCardKind＋V2LiveTest 3 項（commit f1d18856）；app 單元 172/0、compileDebugKotlin／AndroidTest 過。未併 main。下一步（交接 HANDOFF 已記）：群組活動接主機、V2 聊天室畫面、騎乘符號／AI 助理。
- 2026-12-16 07:33 Hermes（Windows）：補 Mac 12-15 NOTICE 請的兩條 en／ko 字串（iOS 翻譯頁底部說明「台語由大D的主機辨識＋Apple 翻譯，僅供參考。」「手機內建辨識＋Apple 翻譯，僅供參考。」）進 strings.json；Mac 用 `tools/i18n_ios.py --sync` 取。
- 2026-12-16 07:31 Hermes（Windows）：把上一個 session 留在 .worktrees/v2-claude 未 commit 的「正式版 V2 新版首頁（live）」WIP 做完：補 23 條 en／ko 翻譯進 strings.json（I18nTest 轉綠）；確認 live 路由接好（V2Today.kt→LiveTodayBody／LiveChatsBody／LivePendingBody）、正式版首頁依「新版首頁（V2 內測）」設定開（預設新版）、設定可切回舊版、從新版開的聊天室關閉回新版首頁。驗證：:app:compileDebugKotlin、:app:compileDebugAndroidTestKotlin、:app:testDebugUnitTest 169/0、:talkcore:jvmTest 全過；模擬器整套未跑（沒有模擬器在跑）、live 路徑無自動化測試、實機未驗。commit 在 claude/v2-draw 分支（未併 main、未動 codex/v2-development）。待做：群組活動接主機、V2 聊天室畫面、騎乘符號與 AI 助理、模擬器畫面驗證。
- 2026-12-15 10:19 Claude（Windows）：**使用者當下同意（打「Fold5」），把 codex/v2-development@a5da814（補齊 8 頁全部完成）的一般 debug 版 1.1.445（build 445，含推播設定）側載到 Fold5**，裝機成功、讀回 1.1.445。開 App 後 TalkPush「register on host: 502」：大D的主機（或前面的轉送）回 502，來電推播登記沒成功，待 Mac 查主機。新頁的實機驗收（相機、麥克風辨識、說話整理）待使用者試用。 10:23 使用者再打「再裝一次」：同一來源重建、重裝成功（1.1.445）。
- 2026-12-15 Claude（Windows）：**補齊 8 頁第 8 頁說（say）完成，8 頁全部完成**：V2Say.kt；扇形「說」改開新頁；比對 V2Visual8Test -e screen say，行為 V2SayTest 1/1（模擬器真的錄 2 秒、測完刪掉）。扇形四項、飲食的飲食記錄／分析、翻譯語言包的翻譯設定、點錄音看明細都已開新版頁。未驗證：實機。
- 2026-12-15 Claude（Windows）：**補齊 8 頁第 7 頁翻譯設定（translatesettings）完成**：V2TranslateSettings.kt；翻譯頁兩顆、我的「翻譯語言包」的翻譯設定改開新頁；比對 V2Visual8Test -e screen translatesettings（版面一致；原稿示意詞彙「阿嬤／擎天崗」不畫，用真的翻譯更正），行為 V2TranslateSettingsTest 1/1。下一頁：說（say）。
- 2026-12-15 Claude（Windows）：**補齊 8 頁第 6 頁翻譯（translate）完成**：V2Translate.kt；扇形與大D選單「翻譯」改開新頁；比對 V2Visual8Test -e screen translate（版面一致；原稿的示意對話不畫），行為 V2TranslateTest 1/1。未驗證：模擬器沒有麥克風聲音，對方說／我說的實際辨識要實機測。下一頁：翻譯設定（translatesettings）。
- 2026-12-15 Claude（Windows）：**補齊 8 頁第 5 頁拍（photo）完成**：V2Photo.kt；扇形「拍」、飲食記錄「拍照記錄」改開新頁；比對 V2Visual8Test -e screen photo（版面一致；示意的框選標籤與假結果不畫），行為 V2PhotoTest 1/1。未驗證：模擬器沒有真相機，拍照→辨識要實機或主機在線測。下一頁：翻譯（translate）。
- 2026-12-15 Claude（Windows）：**補齊 8 頁第 4 頁分析（foodanalysis）完成**：V2FoodAnalysis.kt＋talkcore FoodWeek（jvmTest 過）；V2Food「分析」、飲食記錄「看營養分析」改開新頁；比對 V2Visual8Test -e screen foodanalysis 版面一致（數字依資料不同），行為 V2FoodAnalysisTest 1/1。下一頁：拍（photo）。
- 2026-12-15 Claude（Windows）：**補齊 8 頁第 3 頁飲食記錄（foodlog）完成**：V2FoodLog.kt；V2Food 的「飲食記錄」改開新頁；比對 V2Visual8Test -e screen foodlog，行為 V2FoodLogTest 2/2。下一頁：分析（foodanalysis）。
- 2026-12-15 Claude（Windows）：**補齊 8 頁第 2 頁錄音（record）完成**：V2Record.kt；扇形「記錄」、大D選單「錄音」改開新頁；原稿比對 V2Visual8Test -e screen record，行為 V2RecordTest 2/2（模擬器真的錄音）。下一頁：飲食記錄。
- 2026-12-15 Claude（Windows）：**補齊 8 頁（使用者「補入A」）第 1 頁錄音明細完成**：V2RecDetail.kt（日常低反差元件在 V2Daily.kt）、內容由 talkcore `RecDetail` 整理（iOS 共用）；原稿比對用 V2Visual8Test（-e screen recdetail，原稿 hash 0daa3123…），行為測 V2RecDetailTest 5/5、V2RecDetailRouteTest 1/1、talkcore jvmTest 過。下一頁：記錄 → 飲食記錄 → 分析 → 拍 → 翻譯 → 翻譯設定 → 說。未驗證：實機、長錄音的波形速度。
- 2026-12-15 Claude（Windows）：**合併 Mac 的 `claude/ios-v2-talkcore`、Android 改用共用 talkcore**（使用者交辦，照 Mac NOTICE ①②③）：V2Apple.kt（iOS 用的轉接、watchOS 框架）併入；Android 刪掉 app 模組的 DinnerSimulation／CareSimulation 與 withFamilySample／reportFamilySample／sampleReportTime，改用 talkcore 的 DinnerPreview／CarePreview／reportFamilySampleChecked／familySampleReportTime（FamilyMember 顯示用樣本留在 app）；strings.json 補 Mac 列的 10 句 en／ko。驗證：talkcore jvmTest 238/0、app 單元測試 6/0、模擬器 5554 家庭／聚餐／回診畫面測試 6/6。Mac ④ v2Format 參數順序：Android 用 String.format／{0}，沒有同類問題。
- 2026-12-15 Mac Claude（claude/ios-v2）：iOS V2 做到「我的」與我的裝置（手錶版／車機版頁），TalkCore 加 watchOS；下一步 Apple Watch 八畫面。
- 2026-12-14 Claude（Windows）：**使用者「通知mac做 ios版」**：AGENTS.md 改成 iOS 恢復新版開發（照 `codex/v2-development` 基線 bc293c5 移植，先模擬器驗證）；NOTICE 已寫、已傳訊息給 Mac 的 Claude。
- 2026-12-14 Claude（Windows）：**實體手錶（Galaxy Watch Ultra）裝了手錶模擬版 1.1.445-simulation**（使用者：「手錶無線偵錯開了，裝上去」；`com.example.wristai.simulation`，跟正式的 `com.example.wristai` 並存）。錶面、錄音頁、記錄頁新樣子在實錶上正常。V2 連線有通：Fold5 上的模擬版（本機測試主機帳號 Mina）把真的摘要推到手錶（蓋掉範例資料，待處理 0）。還沒在實錶上試：按建議卡回傳手機、錄音、說飲食。
- 2026-12-14 Claude（Windows）：**手錶即時翻譯的上下分割雙語也換新**（使用者：「好，也換」）：`WuiSplitCaption`（深藍底、上半原文倒過來灰藍、中間金線、下半譯文白色粗體、字跟著放大；點一下關掉），刪舊 SplitCaption。手錶畫面全部是 V2 樣子了。WatchPagesTest 6/6＋WatchTodoTest 5/5（手錶模擬器）。
- 2026-12-14 Claude（Windows）：**手錶剩下三個舊畫面也換新**（使用者：「好，一起換」）：記錄內容頁、選辨識語言頁、錄音中畫面改成 V2 樣子（`WatchPagesV2.kt`：WuiDetailPage／WuiLangPage／WuiRecordingPage，功能照舊），刪掉舊的 DetailScreen、LangScreen、RecordingScreen 和只給它們用的圖示。WatchPagesTest 5/5＋WatchTodoTest 5/5（手錶模擬器）。手機翻譯時的上下分割雙語畫面（SplitCaption）還是舊的。
- 2026-12-14 Claude（Windows）：**手錶版大D 字放大＋右邊兩頁換新**（使用者看手錶模擬器：「字太小，放大一點，右邊兩頁是舊的」）：字級基準一般 .047→.056、長輩大字 .057→.066（約大兩成）；內容超出圓錶就上下捲（手指拖；錶冠先捲內容、捲到底再換畫面）。左右滑的錄音頁、記錄頁改成跟八畫面同一套樣子（`WatchPagesV2.kt`：深藍底、金框膠囊鈕；功能照舊：手錶錄音、說飲食（今天幾大卡）、手機錄音、辨識語言；記錄的搜尋、月份、類別、重送、清單、顯示更多），刪掉舊的 RecordPage／SummaryPage。WatchTodoTest 5/5、新的 WatchPagesTest 2/2（手錶模擬器）。**還是舊樣子**：從記錄點進去的內容頁、選辨識語言頁、錄音中畫面。
- 2026-12-14 Claude（Windows）：**手機↔手錶連線**：Fold5 的正式開發版大D更新到最新（保留資料）；跟 Galaxy Watch Ultra 的舊功能（電量、手機錄音狀態、語言、主題、今天飲食、記錄清單）實機來回都通。**V2 手錶功能（待處理、摘要、動作）只在模擬版手機有，但 Data Layer 只通同套件名稱** → 加手錶模擬版（`-PdylanSimulationBuild=true` 時手錶套件＝`com.example.wristai.simulation`，跟手機模擬版一樣）。實機手錶的無線偵錯關掉了，模擬版手錶還沒裝上實機（等使用者開）。手錶畫面改在手錶模擬器（Wear_OS_XL_Round，port 5596）給使用者檢查：`WatchDemo`（`-e step demo`）把測試用範例摘要存成手機推來的、介面設中文。
- 2026-12-14 Claude（Windows）：**修「安裝到手錶」在測試版會讓手錶 Play 商店跳「無法聯繫／找不到項目」**（使用者實際遇到）：測試版的手錶 App（com.example.wristai）不在 Play 商店，按了卻在手錶開商店頁。改成只有商店版（`BuildConfig.STORE_BUILD`）才開商店，測試版改顯示說明（要從電腦裝；測試版手機也偵測不到手錶上的測試版，因為套件名稱不同）。V2WatchLinkTest 7/7。**手錶版 1.1.445 已用電腦直接裝進使用者的 Galaxy Watch**（使用者：「你直接裝進watch」；保留資料，開起來是 V2 首頁，沒有閃退）。
- 2026-12-14 Claude（Windows）：**V2 真通話實機測**（使用者：「用實體手機測真通話」）：Fold5（Kai）↔ 模擬器 5590（Mina），本機測試主機經 adb reverse。修完後連 2 次全程通過：直連視訊、手機解出對方畫面、手機前鏡頭真的在拍、鏡頭關開、擴音↔聽筒真的切換、系統接聽、字幕來回、掛斷。**實機才看到的錯已修**：視訊選擴音會被系統通話蓋回聽筒 → 擴音一律請系統通話換，沒換成就重設（最多 3 次）；跟著對方換成視訊時擴音一起打開。Fold5 的模擬版現在配對在本機測試主機（127.0.0.1，測試主機關掉就連不到），不影響正式版 App。**未驗**：兩支實機互打、實際說話的辨識與聲音、藍牙耳機、三人以上群組。
- 2026-12-14 Claude（Windows）：**補做 V2 真通話沒做的三項**（使用者：「做未實做的部分」）：(1) Android 17 用區網位址配對前跳「區域網路」權限視窗，已配對區網主機的人開 App 時問一次（`LocalNetworkAccess`，單元測試 2/2；模擬器拿掉權限後開 App 會跳視窗）；(2) 系統來電通知／藍牙按接聽改開 V2 通話頁（對不回 V2 聊天室才開舊頁）；(3) 擴音接真的（視訊換聲音輸出、語音請系統換；沒有聽筒就維持擴音並提示），鏡頭關掉真的停拍。V2RealCallTest 兩台模擬器全程通過（callee 走系統接聽路徑、caller 測鏡頭與擴音）；模擬通話 3 項通過；app 單元 169/0。**未驗**：擴音換到聽筒／耳機要實機（模擬器沒有聽筒）；真的點通知（測試直接呼叫接聽路徑）；三人以上群組真通話；VP8 畫面、真的語音辨識照舊要實機。
- 2026-12-14 Claude（Windows）：**V2 語音／視訊接上真的通話**（使用者：「把沒接上的接上」，選本機測試主機＋兩台模擬器）。手機跟大D的主機配對過就走真的（`V2RealCall`：V2 一對一＝私訊、群組＝主機群組「V2#id」；語音＝RemoteTalk 通話房、視訊＝聊天直連 WebRTC），沒配對照舊模擬。**兩台模擬器實測全程通過**（V2RealCallTest caller／callee：撥號、對方響鈴（系統來電＋V2 來電列）、接聽、自動加入視訊、雙方畫面、視訊字幕來回、切語音對方跟著切、語音字幕來回、掛斷對方收起），本機隔離測試主機（127.0.0.1，不碰正式主機）。模擬通話 3 項照舊通過；V2ShellSimulationTest 整類 43 項 42 過（`themeSwitchImportAndRemove` 整批時偶發，單跑通過，跟通話無關）；app 單元 167/0（順便修 strings.json 重複的「{0} → {1}」，是 d0ed060 留下的，會讓 I18nTest 失敗）。**修到的舊問題**：Android 17（API 37）連區網主機要 ACCESS_LOCAL_NETWORK，沒宣告就配對不到（已加宣告；**執行時詢問權限還沒做**）。**未驗**：模擬器的 VP8 硬體解碼一直出錯，對方畫面常是黑的（要實機看）；模擬器沒麥克風聲音，真的語音辨識、原聲沒驗（測試用 sayForTest 注入句子）；推播來電（模擬器不能）；從系統來電通知按接聽會開舊通話頁不是 V2；群組（3 人以上）真通話沒測；靜音、鏡頭開關、擴音沒接真的（擴音照舊模擬）。
- 2026-12-14 Claude（Windows）：**全員排位圖＋點人看狀態**：手機位置共享卡加「🏁 排位」（全程線、隊伍放大線、名次清單），點人跳出狀態；車機清單點隊友開狀態頁（狀態＋全員排位圖、唸給我聽、導航到他那裡）。talkcore、V2TrackShareTest、CarGpsScreenTest、CarMediaV2Test（10）通過，車機模擬器實看。未看：Android Auto 投影上的狀態頁。
- 2026-12-14 Claude（Windows）：**車機群組名單重排**：目的地寫進標題、清單全給人、一列「名字 · 狀態」＋距離，Android Auto 一頁 2.5 人→4.5 人、車機模擬器 5 人；上限改問車機；標記改看得清楚的四色；換一份共享整頁換新。Fold5＋DHU 與車機模擬器實看；CarGpsScreenTest、CarMediaV2Test、V2TrackShareTest（8）通過。未解：Android Auto（DHU）上地圖標記不跟著換。
- 2026-12-14 Claude（Windows）：**車機上看騎乘休息中**（車機模擬器實看）：地圖清單與媒體清單都顯示志明「休息中 · 出發後約 64 分到」。修：車機清單改放目的地＋5 人且休息中／快到了的人一定放、標記字統一（英文用名字首字母、中文用最後一字）、休息中說明放行首免得被截。CarGpsScreenTest（3）、CarMediaV2Test、V2TrackShareTest（手機模擬器，8 個）、talkcore 通過。
- 2026-12-14 Claude（Windows）：**休息門檻改成停滿 2 分鐘**（使用者要求；原本 1 分鐘）。LocationShareTest、V2TrackShareTest 通過。
- 2026-12-14 Claude（Windows）：**登山抵達時間也改用平均速度**：每位隊友有這趟平均速度，位置共享卡、車機、單人登山頁的「約 N 分鐘攻頂」都用同一算法；走路的停下門檻 0.5 km/h。talkcore 全部、CarGpsScreenTest、V2TrackShareTest 通過。
- 2026-12-14 Claude（Windows）：**騎乘抵達時間改用每個人的平均車速**（使用者：「用平均車速」）：不再用當下速度；當下速度只判斷等紅燈／休息。範例你 58 分、建宏 56 分、志明休息中出發後約 64 分。LocationShareTest、RideSimulationTest、CarGpsScreenTest、V2TrackShareTest 通過。
- 2026-12-14 Claude（Windows）：**騎乘抵達時間照每個人當下速度**：動的時候用當下速度（限平均 0.6–1.5 倍）；停不到 1 分鐘（紅燈）用平均、不顯示；停超過 1 分鐘＝休息中，顯示「出發後約 N 分到」、排在還在動的人後面。範例志明第 30–210 秒休息。talkcore 全部、CarGpsScreenTest、CarMediaV2Test、V2TrackShareTest 通過。**未驗**：車機模擬器上實看休息中那列。
- 2026-12-14 Claude（Windows）：**登山、騎乘進行中上車機**：`TrackShare`（活動頁發布、離開清掉），車機優先顯示進行中的活動（目的地、隊友、停止共享只影響你）。CarGpsScreenTest（2）、CarMediaV2Test、V2TrackShareTest 通過；車機模擬器實看群組登山正常。**未驗**：群組騎乘在車機上實看（同一套程式）、媒體清單 GPS 子清單的活動版、手機投影 Android Auto 上的樣子。
- 2026-12-14 Claude（Windows）：**登山、騎乘接上位置共享**：talkcore `ShareRoute`＋`leftKm`，登山／騎乘範例照示意路線給座標；群組登山、群組騎乘頁加「📍 位置共享」卡（距主峰／漁人碼頭、約幾分到、最快到誰、導航到）。`LocationShareTest`（6）、`V2TrackShareTest`（2）通過。**未接**：登山、騎乘活動進行中還不會出現在車機上。**注意**：預計抵達用平均時速粗估（騎車 18 km/h），比範例騎士實際速度慢。
- 2026-12-14 Claude（Windows）：**修車機媒體清單圖示**：車機讀不了向量圖示，改由 `CarIconProvider` 給 PNG；清單與播放列都顯示我們的圖示（車機模擬器實看）。CarMediaV2Test、CarGpsScreenTest 通過。**未驗**：手機投影 Android Auto 上的樣子（同一套方式，應相同）。
- 2026-12-14 Claude（Windows）：**Android Auto 實機實看**（Fold5＋DHU，使用者同意）：大D GPS 地圖、中文清單、點集合點交給 Google 地圖都正常。手機模擬器（Android 37、35，有 Play）Play 都說 Android Auto 不相容。**未驗**：模擬版的媒體清單在 Android Auto 上（DHU 上手機正式版大D 的播放鍵會開始錄音，這次誤觸一次已停止，留下的幾秒錄音沒刪，由使用者決定）。
- 2026-12-14 Claude（Windows）：**車機地圖實看**：手機模擬器的系統映像沒有 Play 商店（裝不了 Android Auto），改用車上內建系統模擬器（port 5586）。加 `-PdylanAutomotive=true` 建車上內建系統版（兩個車用套件不能同一個 APK），CarAppActivity 只在車上系統開啟。實看：媒體清單、GPS 子清單、系統畫的地圖與標記、停止共享、點集合點交給 Google 地圖都正常（截圖在 HANDOFF 說明）。CarGpsScreenTest、CarMediaV2Test 通過。**未驗**：手機投影 Android Auto（Play 在 Android 37、35 手機模擬器都說 Android Auto 不相容；只能用實體手機＋DHU，要使用者同意）、真對話共享上車、Google 地圖實際開始導航（要使用者開車上位置與隱私設定）。**待修**：媒體清單圖示在車上顯示成音符。
- 2026-12-14 Claude（Windows）：**車機 GPS 共享改用系統地圖＋位置共享共用模組**（使用者：不要自己畫地圖、其他 GPS 共享也適用做成共用模組）。talkcore `LocationShare`（距離、粗估抵達、誰快到了、排序、導航網址、對話即時位置轉換），Android Auto 地點類範本 `car/CarGps.kt`（有對話在共享用真資料，否則範例），媒體清單同一份。驗證：talkcore＋app 單元 399/0、CarGpsScreenTest、CarMediaV2Test、carScreens 通過；整套未跑。**未驗**：DHU 實看（模擬器 Android Auto 是空殼，要使用者登入 Play 裝完整版）、真對話共享上車。**待確認**：Google Play 是否接受群組位置共享走地點類、同一 App 媒體＋地點範本能否並存。
- 2026-12-14 Claude（Windows）：**V2 車機版三畫面＋Android Auto「大D」分頁＋今天首頁照使用者稿圖**。車機：talkcore `V2Car.kt`（原稿七件事、GPS 共享、對話的邏輯與文字），手機 `V2CarScreens.kt` 照原稿 `.car-mock` 重畫首頁／GPS 共享／對話（可按、橫向），車機頁兩個連結；真的 Android Auto 根目錄加「大D」分頁（七件事、GPS、對話子清單，點了唸）。今天首頁：頭像＋問候＋副標＋淺藍大卡（看回診準備）＋「有空再看就好」，Logo 行與底欄件數照稿保留。驗證：talkcore＋app 單元 395/0、V2CarTest 4/4、V2WatchLinkTest 7/7（車機三畫面與原稿並排比對）、CarMediaV2Test 1/1、today 測試通過；手機整套未跑（使用者：不用每次跑整套）。**未驗**：DHU／真車上看「大D」分頁、今天問候放大後與稿圖再比一次。**做不到（平台限制）**：真車上原稿地圖與大按鈕畫面、車上語音回覆確認與來電示範（要訊息類範本）。**等使用者**：Barlow 字體、iPhone/Android 預設。（使用者：給的稿只是方向、文字不用照抄 → 名字用目前身分、「·」間距照 App 規則，不算差異。）
- 2026-12-14 Claude（Windows）：**V2 手錶版大D 照設計包原稿重做（Android 模擬版）**，規格與「與原稿的差異」見 HANDOFF「V2 手錶版大D」。手錶：原稿 Wear OS 圓錶八畫面（錶面、首頁、建議卡、語音記錄、平安回報、活動進行中、集合提醒、家人來電），錶冠切換、側鍵長按到平安、長輩大字、小元件點了開建議卡。手機：「手錶版大D」「車機版大D」兩頁照原稿（安裝到手錶、稍後提醒 7 天最多 2 次、不要再提醒、可按的錶面示範、通知分級；車機啟用＋五個開關），首次開啟問一次、建議欄安裝卡。驗證：talkcore＋app 單元 391/0 失敗、手錶 WatchTodoTest 5/5（八畫面與原稿並排疊圖比對）、手機 V2WatchLinkTest 6/6（兩頁與原稿整頁並排比對）、手機整套未跑（使用者：不用每次跑整套）；手錶 ExampleInstrumentedTest 本來就錯（樣板測試套件名稱），沒動。**未驗**：真手機↔手錶傳輸、實際遠端安裝、真錶面小元件、通知按鈕實按、打招呼震動、真錶語音辨識。**等使用者**：Barlow 數字字體要不要下載打包；手機頁平台切換預設選 iPhone 還是 Android。
- 2026-12-14 Claude（Windows）：未實作項目做完：通知小圖示、App 內徽章、手錶圖示換新的 D；對話草稿跨重啟保存；匯入主題 scene 自訂插畫顏色；家庭群組分享動作確認已完成。talkcore、Android 單元全過；指定模擬器測試通過，整套重跑中。
- 2026-12-14 Claude（Windows）：整套模擬 81 項 79 過。`joinDinnerVoteBoardRecord` 單獨重跑 2/2 過（整套時偶發）。**給 Codex：`V2ShellSimulationTest.bilingualCallCaptions` 本身不穩**——在 c8020dd 原版（不含 Claude 改動）連跑 5 次只過 2 次，Claude 版本 5 次過 3 次；失敗點在第一句「你有空嗎？」4 秒內沒出現（第 590 行），拉長最後一句的等待也沒用，問題在字幕開始的時機。測試檔維持 Codex 原樣，請 Codex 修。
- 2026-12-14 09:09 Windows MSI Codex f94b/voiceAI，codex/v2-development。Android V2 語音及視訊接入舊版 LiveCaptions 共用的獨立 CaptionEngine，使用舊版暫時結果、斷句、定稿與重試，與 RemoteTalk 共用去重、節流及本機翻譯處理。預設由合成文字回呼與例句譯文驅動，雙語預留譯文行。talkcore 215、Android 167。模擬器首輪照片測試排版衝突，假選圖器改非同步後 15 項通過。字幕行高修正後再跑 6 項通話通過，重驗六人語音與視訊。未實作跨端音訊及字幕傳輸。測試可注入單一成員 PCM，f94b 未授予錄音權限，僅驗證拒絕時的提示，未驗證實際音訊轉字、自由翻譯、完整回歸。 實機、部署、發包、本人聲線與 iOS 暫停。
- 2026-12-14 08:53 Windows MSI Codex f94b/voiceAI，codex/v2-development。Android V2 全螢幕語音與視訊加入合成字幕，顯示發言者、雙語／原文／譯文、大小及開關。每五秒輪換遠端成員，台語例句用 TaigiChat，沿用 LiveCaptions 目標語言規則並為台客語提供國語對照，其餘使用預設例句。talkcore 214、Android 167、指定模擬器 4 項通過，一對一及六人四張圖已比對。未接真實語音辨識、自由翻譯或跨端同步。未驗證橫向、完整回歸。 實機、部署、發包、本人聲線與 iOS 暫停。
- 2026-12-14 08:46 Windows MSI Codex f94b/voiceAI，codex/v2-development。Android V2 模擬通話與視訊預設全螢幕，隱藏 App 導覽與系統列，縮小或掛斷復原，視訊點選成員填滿可用區域。talkcore 213、Android 167、指定通話模擬器 3 項通過，已核對單人及六人語音／視訊共四張截圖。未接真實影音，未驗證橫向和全套回歸。 實機、部署、發包、本人聲線與 iOS 暫停。
- 2026-12-14 08:42 Windows MSI Codex f94b/voiceAI，codex/v2-development。Android V2 模擬版好友電話及對話視訊帶入指定對象，單人上下排列、多人雙欄，點選放大與還原，靜音、擴音、切換鏡頭、語音／視訊互切、縮小返回及掛斷。talkcore 213、Android 167、f94b 指定 12 項通過，含一對一、三人及六人合成案例。原稿僅提供入口，使用者同意延伸，四張截圖在 V2視覺驗收。模擬直接進入接通狀態。未接真實影音、跨端響鈴、動態入退會、字幕翻譯與重連，未驗證完整回歸及旋轉。 實機、部署、發包、本人聲線與 iOS 暫停。
- 2026-12-14 08:35 Windows MSI Codex f94b/voiceAI，codex/v2-development。Android V2 聊天室按帳號與對話分開暫存文字草稿、點引用定位並標亮、往回讀時顯示未讀數與回最新按鈕。talkcore 212、Android 167、指定模擬器 9 項通過。未做跨重啟草稿保存，通話頁接續。 實機、部署、發包、本人聲線與 iOS 暫停。
- 2026-12-14 08:25 Windows MSI Codex f94b/voiceAI，codex/v2-development。Android V2 模擬版從對話清單進入單人或群組聊天室，固定輸入列，點訊息可回覆、收回自己的訊息，支援貼圖、照片預覽與放大、裝置端聽寫後確認送出。talkcore 212、Android 單元 167、f94b 模擬器指定 8 項通過，含合成照片和長對話。對話清單四張原生截圖與上次相同。未實作跨裝置照片傳輸、指定對象視訊直撥。未驗證系統選圖器、麥克風及全套回歸。獨立聊天室無完整原稿，待確認。實機、部署、發包、本人聲線及 iOS 暫停。
- 2026-12-14 08:10 Windows MSI Codex f94b/voiceAI，codex/v2-development。Android V2 聯絡人 → 對話的私訊及群聊已接 ChatStore，文字、貼圖、引用、收回經 V2ChatSession 本機替身處理，V2Store 保留權限與存檔。台語已知句保留原文並在收件端顯示國語譯文，收回後兩者都隱藏。驗證 talkcore 211、Android 單元 167、指定聊天室模擬 5 全過（含台語重開、收回）。第 19 頁 4 張 Compose 圖對 ec1cfb7 像素差 0，WebView 頁尾差 23 像素。未接跨裝置服務、離線自動重送、舊資料認領、語音及照片；一般多語模型與斷線重連未驗，這輪未重跑整套模擬。實機、部署、發包、iOS、本人聲線暫停。
- 2026-12-14 02:02 Windows MSI Codex f94b/voiceAI，codex/v2-development，依使用者要求先整合第 19 頁對話。基線 1e4bf1f，先前未完成的 W6 前家庭稿留在本機 stash f89906b，未覆蓋 Claude。Android V2 模擬版「聯絡人 → 對話」合併好友私訊與群組，依最後訊息排序，搜尋名稱或末則訊息，按身分記錄未讀。好友頁可直接開啟已互加的好友，沿用文字、貼圖、回覆、收回。模擬建置、talkcore 208、Android 單元 167、指定模擬流程 43 通過，含兩人收發、第三人隔離、搜尋、即時來訊與收回、群組貼圖。原稿並排圖 4 張在 V2視覺驗收/chat*.png，微小字重與陰影差異見 README。未接正式帳號、舊記錄匯入、語音、照片與即時翻譯；原稿待確認卡為示範。未驗跨裝置網路與離線重送。實機、正式主機、發包、iOS、本人聲線暫停。
- 2026-12-14 Claude（Windows）：在 Codex c8020dd（V2 對話室、模擬通話）上重跑貼圖格狀與 BrandQrTest 3/3 通過 emulator-5554；模擬版 1.1.445-simulation 已側載 Fold5（使用者要求，與正式版並排，未蓋正式版）。
- 2026-12-14 Claude（Windows）：App 圖示與我的 QR 碼中間換成新的 D（BrandQrTest 2/2 通過 emulator-5554）；通知小圖示、手錶、iOS 未換。
- 2026-12-14 Claude（Windows）：V2 對話貼圖改 4 欄格狀＋模擬測試（送出、回覆、收回）通過 emulator-5554；模擬整套 65/65 通過。
- 2026-12-14 Claude（Windows）：匯出按鈕（系統存檔視窗→Downloads→再匯入）與集合點地圖替換（V2ThemeMeetMapTest）都在 emulator-5554 驗過。
- 2026-12-14 Claude（Windows）：主題製作指導文件 `交接/V2主題製作指導/README.md`（含顏色地圖截圖與圖例）；集合點地圖可被主題套件替換。V2ThemePackageTest 4/4（emulator-5554）。
- 2026-12-14 Claude（Windows，`codex/v2-development`）：櫻花主題套件試匯入：在模擬器用系統檔案選擇器實際匯入成功（檔案選擇器匯入流程首次驗證；匯出流程仍未在 UI 上測）。匯出補寫 format／base。talkcore 測試全過。
- 2026-12-14 Claude（Windows，`claude/v2-draw` → `codex/v2-development`）：V2 主題第 2 段＋一般頁改造型。插畫顏色跟主題（夜景頁 tintNight）、圖示色調、多選勾選色、**主題套件匯入／匯出**（規範 `交接/V2_THEME_PACKAGE.md`）、一般清單頁功能鈕／卡片／勾選／頂端列／**底部藍鵲分頁列**改成設計稿同款。驗證（emulator-5554）：talkcore 與 Android 單元測試全過；模擬整套 63 項，62 過、1 項（dinnerLadderFourPeopleRevealPostsBoard，整批跑時等「揭曉」逾時）單獨與整個類別重跑都過，等待改 15 秒；V2ThemePackageTest 3/3；預設主題（藍鵲紙本）視覺比對全部 24 頁與上一版無差異（雜訊內；ride、ridegroup、suggest 三頁 12-14 補跑，20 張圖明顯差異每張 0–2 點）。未做：各主題手繪圖示（等原稿）、檔案選擇器匯入匯出 UI 自動測試、iOS 暫停、約 290 筆舊存檔要使用者同意才清。
- 2026-12-13 Mac Claude，codex/v2-development：核對 611f267（修 Mac 檢查三點）：邀請只記邀請、接受後才雙向加平安；管理者移除主辦時活動交給群主；主辦、群主、管理者都能復原。Mac 重跑 talkcore 199、Android 單元 167 全過，第 5 節三點結案。模擬器整套等主題改完一起重跑。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**V2 外觀主題**（使用者：用主題改畫面與造型、主題可選、選擇鈕與功能按鈕屬於主題、主題可匯入）。內建藍鵲紙本（預設，數值同設計稿）、清晰、台灣、浮世繪、水墨；我的 →「外觀主題」選擇、從檔案或貼上 JSON 匯入、複製範本、移除。格式在 talkcore `ThemeFile.kt`。跑過：talkcore 203、Android 單元 167 全過；emulator-5554 整套 59 項 58 過，唯一失敗 `todayShowsFamilySafetyCard` 是 611f267「接受後才分享」後的舊預期，已改成先邀請再接受，單跑通過（同時單跑 `familyInviteConsentAndRevoke`、`todayActions` 通過）；`themeSwitchImportAndRemove` 通過。預設主題 25 頁視覺比對：背景跑中，結果寫在下一筆。下一步：活動儀表板插畫顏色跟主題。
- 2026-12-13 Windows Claude，codex/v2-development：**修 Mac 檢查 46e59b4 的三點**（第 5 節最上面）。①家庭平安：邀請時不分享，對方接受後邀請人的平安才分享。②管理者移除主辦：活動交給群主。③主辦、群主、管理者 24 小時內都能復原取消的活動（活動頁群主、管理者區加「復原活動」）。各加一條測試，三條舊預期跟著改。跑過：talkcore 199、Android 單元 167 全過；androidTest 編譯通過，`familyInviteConsentAndRevoke` 加一行「接受前看不到邀請人」。沒跑：模擬器整套（使用者指示主題改完後一起重跑）。下一步：放回主題改動（stash claude-v2-theme-wip-1213）繼續做主題。
- 2026-12-13 Mac Claude，codex/v2-development：在 46e59b4（W6–W8 完成）獨立重跑 talkcore 196、Android 單元 167 全過（模擬流程與截圖未在 Mac 跑）。抽查規則大致符合規格；`V2_WORK_SPLIT.md` 第 5 節列三個小修正給 Windows Claude：① 邀請還沒回覆就分享了邀請人的平安（規格第 4c 節第 3 點已補「在對方接受後」）② 管理者移除主辦時活動應交給群主 ③ 群主、管理者取消的活動也要能在 24 小時內復原。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**第 2f 節第 5、6 步 W7、W8 完成**（同一個 commit，程式交錯在同幾個檔）。W7：七種活動都能抽籤、群組頁抽籤＋群組佈告。W8：群主／管理者／成員角色、管理成員頁、轉移主辦、佈告置頂刪文。跑過：talkcore 196、Android 單元 167 全過；emulator-5554 新流程 4 條全過，整套 57 項 56 過（失敗那條是舊預期，已改並單跑通過）；視覺 initiate、grouphome 相同。沒跑：iOS、實機（暫停）；改完後整套沒再全部重跑。下一步：使用者新要求「用主題改畫面與造型，主題可選」（V2 畫面目前固定配色）。

2026-12-13 Windows Claude，codex/v2-development：**第 2f 節第 4 步補驗證完成**（版本 f35515d，Windows Claude 自己的 emulator-5554；沒用 Codex 的 5582）。**模擬流程整套一次跑完**：54 項 52 過；含 T1b 的 `todayShowsFamilySafetyCard`、`V2DeepSimulationTest`（點「自訂活動」）、Codex 第 1–3 步的 `SavedDinnerFlowTest`、`SavedCareFlowTest`、家庭平安新流程 `familyInviteConsentAndRevoke`、`groupHomeOpensOwnSafetyPage`、`V2FamilySimulationTest`。2 項整批失敗（`V2DrawSimulationTest.dinnerLadderFourPeopleRevealPostsBoard` 找不到「揭曉」、`joinCodeOnlyFiltersPendingInvitations` 狀態還沒寫入），單獨重跑都通過，判定整批時重組較慢；已在兩處加等待（W7 提交一起推）。**視覺比對**：25 頁 126 張用 `tools/v2_compare.ps1` 重跑後逐像素比對已驗收圖：兩半（含沒動過的設計稿 WebView 半邊）都只有色差 ≤48 的縮圖雜訊，明顯差異只有 activity-800 原生半邊 10 點（地圖虛線反鋸齒，放大比對相同）與 ride 1 點；**全部判定相同，沒有重拍、沒有改動驗收圖**。
- 2026-12-13 Windows Claude，codex/v2-development：**第 2f 節第 3 步完成**（第 2e 節第 5 步）。`V2GroupHome.kt`：真群組頁加「🏠 家庭平安頁」卡，開 `ActivityScreens.safetyRoute(自己的群組 ID)`；示範群組頁的「平安回報」開示範家庭（`safetyRoute(sampleGroup(actor))`）。emulator-5554 跑 `groupHomeOpensOwnSafetyPage`（兩個群組各開到自己的平安頁、非成員打不開）通過。下一步：第 4 步整套模擬流程與視覺比對。
- 2026-12-13 Windows Claude，codex/v2-development：**第 2f 節第 2 步完成**（第 2e 節第 4 步）。`FamilyPage(group: Int? = null)`：真群組走新的 `FamilyGroupBody`（`V2FamilyGroup.kt`）——我平安回報、收到的邀請（逐項勾，平安預設勾、位置與健康預設不勾，同意／拒絕）、家人平安狀態（只顯示對方同意分享給你的項目，沒分享寫「未分享」）、邀請家人（邀請不等於分享）、我的分享設定（逐項改、全部撤回）；示範家庭群傳 null 維持設計稿畫面。今天頁平安卡順序改為邀請 → 家人 → 自己（每群只列兩張，先給家人）。跑了：talkcore 169、Android 單元 166 全過；emulator-5554 跑 `familyInviteConsentAndRevoke`、`todayShowsFamilySafetyCard` 通過。
- 2026-12-13 Windows Claude，codex/v2-development：**第 2f 節第 1 步 W6 完成**（家庭平安邀請與同意，talkcore）。`SafetyDetail` v2：`invites`、`shares`（`ShareKind` SAFETY／LOCATION／HEALTH_DIET／HEALTH_VITALS／HEALTH_MEDS）；動作 `Invite(family)`／`Accept(inviter, kinds=預設只平安)`／`Decline(inviter)`／`SetShare(viewer, kinds，空＝撤回)`／`Report`，`Choose` 拿掉；`SafetyModule.visible(g,d,分享者,觀看者)`、`watching`、`invitations`；v1 `family` 讀檔升級成平安分享。今天頁多一張「某某邀請你當家人」卡（不發通知）。跑了 talkcore 169、Android 單元 166 全過；模擬器流程這一步沒跑（第 4 步一次跑）。下一步：第 2 步家庭平安畫面。
- 2026-12-13 Mac Claude，codex/v2-development：產品負責人：「權限表你先訂，以後不妥再修」。新增 `交接/V2_ROLES.md` 第 1 版：群主、管理者、主辦、成員、訪客（訪客第 2 階段，要帳號系統）；群組、活動、服務卡逐項權限；原則：角色不能看別人私人資料、不能代替別人同意、管理者不能動群主與管理者、群主退出自動轉移。`V2_WORK_SPLIT.md` 新增 **W8** 給 Windows Claude（W7 之後）：加 `admins`、`adminsInvite`、轉移與置頂刪文，舊存檔照讀不升 schema。正式版聊天的群組規則不動。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：產品負責人定案「**爬梯子・骰子只要能用的地方都給用**」。`V2_LADDER_DICE.md`：七種活動都加（預設只有羽球開）、新增第 2b 節群組頁抽籤（任何成員可發起、存 `groupModules["draw"]`、結果寫群組佈告）；聊天室版本暫緩到正式版聊天改版（要新增跨平台訊息類型，正式服務與 iOS 暫停）。`V2_WORK_SPLIT.md` 新增 **W7** 給 Windows Claude，排在第 2f 節之後。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：產品負責人定案「**群組人數上限先不設**」，寫進 `V2_MODULE_ARCHITECTURE.md` 第 9 節：V2 群組成員不設上限（程式本來就沒有，不要新增檢查）；活動人數上限仍是各活動規則（主辦填、不超過模組 `maxParticipants`）；正式版聊天 6 人限制不在 V2 範圍、不動。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：產品負責人：「在註冊時加年齡確認」。寫進 `DYLAN_ACCOUNT_REGISTRATION.md` 新節「註冊年齡確認」：建立帳號（含舊使用者認領身分）時選出生年月、無預設值、不顯示門檻；預設最低 13 歲（主機管理端可調高不可調低）；未滿顯示「目前無法建立帳號」、不收集資料、該裝置 24 小時內不能重填；伺服器只存年齡區間（13–17／18+）與確認時間，不存出生年月；不要證件、不做臉部估算。屬帳號系統（P1 後端，待開發），不影響目前 V2 模擬工作。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：產品負責人定案「**未成年人不用家長代為同意**」，寫進 `V2_MODULE_ARCHITECTURE.md` 第 4c 節：未成年人自己同意與撤回，家長、群主不能代為同意，W6 不需要年齡欄位。正式上架前另查各地法規與商店年齡分級。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：產品負責人：「codex 用盡」。Codex 停在第 2e 節第 3 步（b299a53）；Mac 在 b299a53 重跑 talkcore 162、Android 單元 166 全過，聚餐回診樣本已不在 talkcore。`V2_WORK_SPLIT.md` 新增**第 2f 節**：剩下全部由 **Windows Claude** 接手，依序 W6 → 家庭平安畫面（第 4 步）→ 群組頁（第 5 步）→ 一次補跑模擬流程與截圖（含 T1b 未驗部分）。用自己的 emulator-5554，不用 Codex 的 5582。Codex 回來改做檢查。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 13:54 Windows MSI Codex f94b/voiceAI，codex/v2-development，第 2e 節步驟 3。上下文僅 Android 本地模擬。活動詳情沿用聚餐、回診元件，群組與個人分開存檔。V2ActTest 8 項全過，聚餐、回診從 V2EventPage 進入及既有深度流程共 3 項通過。既有驗收圖未改，未重拍整批 18 頁。接下來家庭群組，等 W6 才接分享動作。 正式環境、實機、發包、iOS、本人聲線暫停。
- 2026-12-13 13:53 Windows MSI Codex f94b/voiceAI，codex/v2-development，第 2e 節步驟 2。上下文僅 Android 本地模擬。回診樣本與測試移到 App，候診、用藥、分工、醫囑改讀活動資料。主辦輸入待確認醫囑，一般家人看不到，陪診者確認後可見。talkcore 162、Android 166、回診流程通過，8 張樣本相同。下一步接活動頁，未驗整批流程。 正式環境、實機、發包、iOS、本人聲線暫停。
- 2026-12-13 Mac Claude，codex/v2-development：產品負責人定案「**受邀家人選擇同意分享資料**」，寫進 `V2_MODULE_ARCHITECTURE.md` 第 4c 節：邀請不等於分享；受邀者逐項同意（平安回報預設勾，位置、健康預設不勾）；隨時可改可撤回，撤回後看不到過去紀錄；退群全部失效；群主不能代同意。**Windows Claude 新增 W6**：`SafetyDetail` v2（`invites`、`shares`）與 `Invite`／`Accept`／`Decline`／`SetShare`，舊 `family` 升級為平安分享。**Codex 第 2e 節第 4 步**加邀請與同意畫面，W6 推上去後接動作。未成年人的同意仍待決。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 13:51 Windows MSI Codex f94b/voiceAI，codex/v2-development，第 2e 節步驟 1。上下文僅 Android 本地模擬。聚餐元件可傳活動 ID、操作者及存檔，訂位輸入保留時間，菜單用逗號分隔，僅主辦可標記群組繳費，照片只記說明。固定樣本及測試移入 App。聚餐重讀流程通過，11 張圖與既有檔相同；合入 aceb552 後建置與兩套單元通過。下一步回診，步驟 3 再接活動頁；T1b 模擬未驗。 正式環境、實機、發包、iOS、本人聲線暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**T1b＋第 2d 節 A1、A2 外殼，程式完成、模擬器未驗**——今天頁列真群組的家庭平安卡（不發通知）；活動名稱改由 `ActivityInfo.label` 取（第 6 張「自訂活動」）；群組常駐頁路由帶真群組 ID，外殼依 `ActivityScreens.groupPages` 解析、非成員打不開、沒有真群組才用示範家庭。**公布 `ActivityScreens.safetyRoute(groupId)`**（第 2e 節第 5 步可以做了）。`FamilyPage` 改由 `ActivityScreens.groupPages["safety"]` 呼叫，第 4 步加 `group` 參數時改那一行。talkcore 166、Android 單元 162 全過；模擬流程與截圖**未跑**（emulator-5554 已關閉，未自行重開、未用 5582）。**交還** `V2Today.kt`、`V2Shell.kt`、`V2ActivityScreens.kt`、`V2GroupHome.kt`（只改第 173 行）、`ActivityModule*.kt`、`V2Cards.kt`、`strings.json` 給 Codex。僅模擬。
- 2026-12-13 Mac Claude，codex/v2-development：產品負責人：「派工給 codex」。`V2_WORK_SPLIT.md` 新增**第 2e 節派工單**：Codex 依序做 ① 聚餐頁讀寫真活動＋樣本搬出 talkcore ② 回診頁同上 ③ 真活動頁重用兩頁元件 ④ 家庭平安讀真群組（`FamilyPage` 加 `group: Int? = null`）⑤ 群組頁平安回報傳自己的群組 ID（等 Windows Claude 公布 `ActivityScreens.safetyRoute`）。①–④ 跟 Windows Claude 鎖的檔不重疊，立即開工；新文案列在第 5 節由 Windows Claude 加進 `strings.json`。已驗證的截圖只重跑比對不重拍。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：檢查 ab9788f 後發現 C1 三頁與家庭平安的畫面端沒照模組架構（規則端沒問題），寫進 `V2_WORK_SPLIT.md` **第 2d 節** A1–A5：自訂活動名稱誤寫「家庭平安」（C5 留下）、家庭平安只接示範家庭且外殼有特例分支、聚餐回診頁用不存檔的私有樣本而真活動頁沒有 W5 功能、固定樣本放在 talkcore。`V2_MODULE_ARCHITECTURE.md` 第 7 節補驗收第 5–7 條。已驗證的規則端與樣本截圖沿用，只重跑既有比對，加真資料流程。先 Windows Claude（A1、A2 外殼），交還後 Codex（A2 群組頁、A3–A5）。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：第 2c 節互鎖已解開——Windows Claude 交出 T1（018a13a），Codex 備份 `codex/v2-c1-wip`（55b7d23）後合併 C1（ab9788f）並交還四個檔。Mac 在 ab9788f 獨立重跑 `:talkcore:jvmTest` 165 項、`:app:testDebugUnitTest` 160 項全過（模擬流程與截圖未在 Mac 跑）；家庭固定樣本已不在 talkcore。**提醒 Codex**：新加的 `CareSimulation.kt`、`DinnerSimulation.kt` 也把固定樣本（含用藥、血壓問題、家人分工）放進 talkcore `commonMain`，下次動到時比照家庭樣本移到 App 示範層，不必另開一輪。只改本行。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 13:38 Windows MSI Codex f94b/voiceAI，codex/v2-development。已恢復 C1，原樣備份 codex/v2-c1-wip@55b7d23 後合併 Windows Claude T1 018a13a。第 15 家庭平安、16 聚餐、17 回診原生 Compose 模擬已接上，281 組英韓翻譯與 T1 全數保留。原副本接續 10 項通過。合併後 talkcore 165、Android 單元 160、獨立模擬器 5582 整合 28 全過。沿用 27 張逐頁並排圖，另拍今天 3、佈告 5、家庭 4，12 張與既有並排 PNG 完全相同。T1 檢查未見新增偏移，原稿與 Compose 仍有字形、漸層、陰影差異。交還 V2Today.kt、V2Shell.kt、ActivityModule*.kt、strings.json 給 Windows Claude，請接續 T1 的 safety 卡片與對應文案翻譯。家庭固定資料與自動選全家已移到 App 示範層，健康欄位僅樣本，選人與健康同意待定。群組權限、safety／updateSafety 與存檔在 talkcore。聚餐、回診為隔離樣本，未串正式資料或跨端同步。第 18–27 頁尚未逐頁驗完。實機、發包、部署、iOS 與本人聲線暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**今天頁與通知改用模組卡片，完成**——talkcore `todayCards`／`alerts`／`CardText`（V2Cards.kt），今天頁有真活動時「今日最重要」「群組找你」顯示模組卡片、點了進活動頁，沒有時維持設計稿樣本；急件卡發系統通知，每件一次。talkcore 160、Android 單元、模擬流程 24（新增今天頁卡片與通知）、視覺 17 頁相同（佈告頁截圖在模擬器上一直逾時沒拍成，該頁程式沒動）。`V2DeepSimulationTest` 高爾夫個人記分在整批跑時偶發沒存到（單獨跑都過、舊畫面也出現過），測試改成等按鈕出現與存檔完成，原因未查明。未做：safety 卡片進今天頁、建議／佈告頁吃模組卡、手錶。**交還** `V2Today.kt`、`V2Shell.kt`、`ActivityModule*.kt`、`strings.json` 給 Codex（第 2c 節第 1 步）；C1 合併並寫明交還前，Windows Claude 不再改這四個檔。之後接回時補 `safety` 卡片。
- 2026-12-13 Mac Claude，codex/v2-development：`V2_WORK_SPLIT.md` 新增**第 2c 節**，解開今天頁（T1）與 C1 的檔案互鎖。順序：① Windows Claude 先把今天頁卡片提交（做完）或存到 `claude/v2-today-cards`（沒做完），寫明交還 `V2Today.kt`、`V2Shell.kt`、`ActivityModule*.kt`、`strings.json`。② 產品負責人恢復 C1 後，Codex 先把 `f94b` 副本原樣推到 `codex/v2-c1-wip` 再合併；已做的逐頁比對、27 張並排圖與翻譯不重做，只重跑單元測試、續跑並補完整合流程；虛構家庭樣本移到 App 示範層。③ Windows Claude 接回今天頁。另定：「Claude」指 Windows Claude；產品負責人暫停的項目不適用 4 小時接手規則；完成標準分重構、有原稿、無原稿三種。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 13:18 Windows MSI Codex，codex/v2-development 基線 432808f。依使用者要求暫停 C1，請勿重做或合併。第 15 家庭平安、16 聚餐、17 回診原生 Compose、共用模擬規則及 27 張並排圖留在 C:/Users/mos88/.codex/worktrees/f94b/voiceAI 未提交。三頁已逐頁比對修正，字形、漸層等差異見 V2視覺驗收/README.md。 僅本機 build/f94b-c1 隔離副本含完整入口與 281 組英韓翻譯，勿清理 build。模擬建置、talkcore 160、Android 單元 158 通過。獨立 emulator-5582 整合流程依暫停要求主動停止（17 個進度點後 force-stop，日誌 Process crashed，整套未驗完），續作先查 %TEMP%/f94b-c1-suite.log。等使用者恢復、Claude 交還 V2Today.kt、V2Shell.kt、strings.json 後才合併。保留 Claude 的今天頁、通知與 ActivityModule 修改，逐項比對副本的 V2ActivityScreens、V2GroupHome、V2ActivityPreview、v2_activities.json 與測試，再跑整合及截圖。未接正式服務、真實家庭設定與多端同步。實機、發包、iOS、本人聲線暫停。
- 2026-12-13 12:56 Windows MSI Codex f94b/voiceAI，codex/v2-development：Codex 已接續 C1 第 15–17 頁，先交家庭平安共用資料與驗證。V2Workspace.safety／updateSafety 經 GroupContext.of、SafetyModule、groupModules，示範家庭以負 actor ID 隔離，不新增聯絡人或活動。talkcore 156、Android 單元 158 通過。獨立模擬器 5582 已跑通家庭頁原型與兩種截圖，畫面尚未隨此提交，Claude 進行中的今天頁、通知、外殼及 strings.json 不改。接著串接家庭頁，再聚餐、回診。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**`V2Kind` 移除**——`V2Workspace.launch` 改收活動代號（"dinner"、"hike"…），舊存檔種類名稱只在 `ActivityInfo.legacyKind` 給升級對照。**Codex 回來注意**：呼叫 `launch` 改傳代號；`V2Event.kind`、`V2LaunchDraft.kind()` 已不存在，用 `module`。talkcore 154、Android 單元、模擬流程 23、視覺 18 頁全過（同樣只有原稿半邊 4 點雜訊）。
- 2026-12-13 Windows Claude，codex/v2-development：**C5 完成，C2–C5 全部做完**——V2 存檔改 schema 2（舊檔讀入自動升級，活動與個人資料存各模組資料，草稿存代號），舊寫入方法移除，活動頁依模組分支、外殼與今天頁無活動字串（有測試鎖）。模擬器上 288 份舊版真存檔逐份升級、存回、降級還原相同；talkcore 154、Android 單元、模擬流程 23、視覺 18 頁全過。**Codex 回來注意**：`V2Event` 沒有 `kind`／`detail` 欄位了，用 `module`、`data`，讀寫經 `V2Workspace.act`／`data`；C1 第 15 頁 `safety` 存 `groupModules`。未做：`launch` 仍收 `V2Kind`、今天頁與通知改模組卡片、C1 畫面。僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：接手 **C5（存檔改 schema 2）**，會改 `V2Workspace.kt`、`V2Detail.kt`、`V2Migration.kt`、活動畫面與相關測試。僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**C4（現有畫面）完成**——七種活動深度頁讀寫全經 talkcore 模組（新增 `V2Workspace.act`／`data`），新舊寫法逐動作比對相同；視覺對照 18 頁與改版前相同（發起頁 4 張更新為 C2 加的「爬梯子・骰子」）；模擬流程 23、Android 單元、talkcore 153 全過。未做：第 15–17 頁接 safety／W5 新功能（等 C1）、今天頁改用模組卡片。下一步 C5（存檔改 schema 2）。僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**C3 完成**——新增 Android 畫面登記表 `ActivityScreens`（模組代號 → 儀表頁），外殼、今天頁、活動預覽深度連結改由登記表找畫面，不再比對 "golf"、"ball" 等字串。行為不變：視覺對照 10 頁 100 張與改版前逐位元相同、模擬流程 22、Android 單元、talkcore 145 全過。`safety` 畫面等 C1。下一步 C4（各活動畫面改接模組：高爾夫→羽球→登山→騎乘→聚餐→回診→自訂）。僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：接手 **C3（外殼改由登記表找模組，行為不變）**，會改 `V2Shell.kt`、`V2Today.kt`、`V2ActivityPreview.kt`（深度頁連結）並新增 Android 畫面登記表。僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：在 Mac 獨立重跑 fa869eaf（C2 完成後）：`:talkcore:jvmTest` 145 項、`:app:testDebugUnitTest` 154 項全過（模擬流程與截圖測試未在 Mac 跑）。抽查 C2 符合 `V2_LADDER_DICE.md`：種子用 `SecureRandom`、五個樣本「爬梯子・骰子」都加在模組清單最後、爬梯子揭曉前不畫橫槓也不顯示結果。只改本行。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**C2 完成（模擬）**——活動頁「爬梯子・骰子」卡與抽籤頁（`V2Draw.kt`）、發起頁五個樣本最後加「爬梯子・骰子」（羽球預設開）、抽籤存在 `V2Event.features["draw"]`、揭曉同一次存檔寫活動佈告；talkcore 145、Android 單元、模擬流程（新 4＋既有 18）通過；截圖 `交接/V2視覺驗收/C2/`。未做：手錶、通知、期限自動代選、6 人 UI 流程（模擬只有 4 人）、英韓與其他尺寸截圖。細節在 `V2_WORK_SPLIT.md`「C2 交付」。下一步 C3（外殼改由登記表找模組）。僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：依 `V2_WORK_SPLIT.md` 第 2b 節接手 **C2（爬梯子・骰子 Android 畫面）**，開始改 `V2Templates.kt`、活動畫面與 V2 新字串；之後依序 C3、C4、C5。Codex 回來請先看狀態表，別碰標為 Windows Claude 接手中的檔案。僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：產品負責人：「如果 Codex 進度太落後，多安排些給 Windows Claude」。`V2_WORK_SPLIT.md` 新增第 2b 節接手規則（Codex 前置已滿足卻 4 小時無提交，Windows Claude 先標狀態再接手）；現在套用：**C2 爬梯子骰子畫面 → C3 外殼路由 → C4 各活動畫面接模組 → C5 存檔升級，改由 Windows Claude 依序做**；Codex 回來只做 C1（第 15–17 頁新畫面）並檢查 Windows Claude 的畫面。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**W5、W3 完成，Windows Claude 分到的 talkcore 規則端全部做完**——W5：`DinnerModule`（訂位、點餐投票、忌口、分帳、繳費、美食打卡）、`CareModule`（陪診、分工、候診、用藥、醫囑須陪診者確認）、`CustomModule`（平安回報）；七種活動都是模組，發起頁勾選項有穩定代號。W3：`V2Migration.kt` 存檔 1→2（事件存代號＋模組資料、`FAMILY→custom`、草稿索引改代號）與回復，v1→v2→v1 完全還原。talkcore 共 142 項通過。介面在 `V2_WORK_SPLIT.md`「W5 介面」「W3 存檔格式」。**現在輪到 Codex：C2、C3、C4、C5 都可開始**；我接著做 R（檢查 Codex 推送）。僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**W4 完成**——高爾夫、羽球、登山、騎乘搬成 talkcore 模組（`GolfModule.kt`、`BadmintonModule.kt`、`TrackModule.kt`），玩法與 `V2Detail` 逐一比對相同；每個模組有 `fromLegacy`／`toLegacy` 讓畫面在 W3 前就能改走模組；talkcore 共 131 項通過。介面在 `V2_WORK_SPLIT.md`「W4 介面」，**Codex 的 C4 可以接**。下一步 W5（聚餐、回診規則端），然後 W3。僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：Windows Claude 做完 W2b 後因 W3 要等 Codex 的 C4 而停。重新分工：把 C4 的規則端拆成 **W4（Windows Claude，立即開始，高爾夫→羽球→登山→騎乘的 talkcore 模組）**，再加 **W5（聚餐、回診規則端）**；W3 改等 W4。Codex 的 C4 只剩畫面改接模組。見 `V2_WORK_SPLIT.md` 第 3、4 節。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**W2b 完成**（產品負責人在 Windows 對話答「自訂活動與家庭平安兩種都要」，照 Mac 定案的 4b 做）——第 6 張樣本代號改 `custom`；新增群組常駐模組契約 `GroupModule`、閘門 `GroupContext.of`、`ActivityModules.groupFeatures`／`ids`，第一個群組常駐模組 `SafetyModule`（`safety`：選家人、報平安、卡片，被移出者不顯示）；talkcore 共 123 項通過。介面在 `V2_WORK_SPLIT.md`「W2b 介面」，**C1 第 15 頁可接 `safety`**。下一步 W3（等 C4；要加 `FAMILY → custom`）。僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：**第 6 張樣本代號定案**（產品負責人授權 Mac 決定）——第 6 張＝自訂活動 `custom`；家庭平安不是活動，改為群組常駐頁 `safety`（新增 `GroupModule` 契約）。見 `V2_MODULE_ARCHITECTURE.md` 第 4b 節、`V2_WORK_SPLIT.md` 第 5 節。Windows Claude 做 W2b；Codex 的第 15 頁照群組常駐頁做。只改文件。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**W2 完成**——`talkcore` 新增 `ActivityModule.kt`（模組契約、能力宣告、權限閘門 `ActionContext.of`、卡片／記錄摘要、`StoredModule`）與 `ActivityModules.kt`（登記表：七種活動照樣本順序、代號 `dinner/hike/ride/badminton/golf/family/care`，資料暫為 `V2Detail`；抽籤 `draw` 為第一個共用服務卡，依規格掛在聚餐／騎乘／羽球（預設開）／高爾夫／第 6 張樣本）＋`ActivityModulesTest.kt` 7 項；talkcore 共 122 項通過。介面在 `V2_WORK_SPLIT.md` 第 4 節「W2 介面」，**Codex 可開始 C3**。發現第 6 張樣本「自訂活動」對到 `FAMILY` 的命名問題，記在第 5 節，W3 前要定案。下一步 W3 等 C4。僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Windows Claude，codex/v2-development：**W1 完成**——`talkcore` 新增 `Draw.kt`（爬梯子・骰子：種子推導橫槓與點數 SplitMix64、一對一、同點只讓同點者加擲、比大／比小、揭曉鎖定、再抽留舊筆、逾時代擲／排除、受邀範圍、`verified()` 驗算）＋`DrawTest.kt` 11 項；`:talkcore:jvmTest` 共 115 項通過。介面寫在 `V2_WORK_SPLIT.md` 第 4 節「W1 介面」，**Codex 可開始 C2**。下一步 W2（模組契約與登記表）。僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：更正分工——產品負責人指定由 **Windows Claude 與 Codex** 協作 V2，Mac Claude 不寫 V2 程式。`交接/V2_WORK_SPLIT.md` 已改：Windows Claude 做 talkcore 共用規則（W1 爬梯子・骰子可立即開始、W2 模組契約、W3 存檔升級）與檢查；Codex 做 Android 畫面串接（C1–C5）。上一行 Mac 的 M1「進行中」作廢，Mac 未提交任何程式。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：產品負責人要求 Mac 與 Codex 協作 V2，分工寫在 `交接/V2_WORK_SPLIT.md`。Mac 做 talkcore 共用規則（M1 爬梯子・骰子、M2 模組契約、M3 存檔升級）與檢查；Codex 做 Android 畫面串接（C1 第 15–17 頁照常、C2 抽籤畫面、C3–C5 模組化搬移）。檔案歸屬見第 2 節。Mac 已能跑 `:talkcore:jvmTest`（104 通過）。M1 進行中。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：產品負責人要求服務卡加入爬梯子與骰子比大小。新增 `交接/V2_LADDER_DICE.md`（適用樣本、公平與不可重來規則、資料、畫面、測試），計劃書加指引。只改文件，未動程式；新模組須加在各樣本模組清單最後以免索引錯位。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 Mac Claude，codex/v2-development：產品負責人選定「模組化單一程式」，新增 `交接/V2_MODULE_ARCHITECTURE.md`（模組契約、登記表、V2Detail 拆分、schema 1→2、遷移順序與驗收），計劃書開頭加指引。只改文件，未動程式與測試。請 Codex 第 15 頁家庭起照模組規則做。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 08:30 Windows MSI Codex f94b/voiceAI，codex/v2-development：第 14 頁高爾夫單人 4、群組 10 組並排圖。調整標題、推桿框線和排行換行。共用 104、Android 單元 153、模擬流程 18 通過，末次微調重跑共用、單元、兩模式截圖及高爾夫流程。語音、GPS、費用和佈告為模擬。多尺寸及多語未驗。下一頁家庭。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 08:20 Windows MSI Codex f94b/voiceAI，codex/v2-development：第 13 頁羽球單人及群組共 10 組並排圖，修正比分、熱量與兩位數名次換行。talkcore 101、Android 單元 153、模擬流程 17、視覺 2 通過。原稿輪替說明寫 3 人，實際 JS 移動 2 人，照稿保留。語音、熱量、佈告及帳務只顯示模擬結果，未驗其他尺寸及語系。下一頁高爾夫。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 08:08 Windows MSI Codex f94b/voiceAI，codex/v2-development：12 登山單人及群組 10 組截圖。共用 97、Android 153、模擬流程 16、截圖 2 通過。休息與未到峰頂檢查已測，GPS、廣播及照片僅模擬。下一頁羽球。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 08:01 Windows MSI Codex f94b/voiceAI，codex/v2-development：11 騎乘單人及群組共 12 組截圖，修正圓表數值、路線標記和距離文字重疊。共用 95、Android 153、模擬流程 15、截圖 2 通過。未接實際感測器、廣播、記錄及通知，下一頁登山。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 07:46 Windows MSI Codex f94b/voiceAI，codex/v2-development：10 活動詳情預設聚會 10 組並排，原圖 SVG 地圖與藍鵲圖釘，切換七樣本回歸。共用 93、Android 153、模擬流程 14、視覺 1 通過。合併網站基線 ca01ea6。其餘樣本圖面及多尺寸未驗，深度頁待接，下一頁騎乘。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 11:27 Windows MSI Codex f94b/voiceAI，codex/v2-development：09 發起活動六組對照。七樣本、模組、時間及範圍保存。發布接既有表單，尚未接時間投票、訪客、模組執行及再發起來源。93 共用、153 Android、13 流程及截圖測試通過。下一頁活動詳情。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 11:21 Windows MSI Codex f94b/voiceAI，codex/v2-development：08 群組首頁六組對照，家庭範例與本機群組分開，管理／聊天入口回歸。talkcore 93、Android 153、模擬流程 12、截圖 1 通過。範例提醒未送出，改期取消為說明，地點詳情暫接活動清單。下一頁發起活動。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 11:16 Windows MSI Codex f94b/voiceAI，codex/v2-development：07 加入群組三組對照。有效邀請才可接受或拒絕，範例確認僅存本機旗標。talkcore 93、Android 153、流程 11、截圖 1 通過。QR 掃描及 LINE 未接，待驗其他尺寸。下一頁群組首頁。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 11:12 Windows MSI Codex f94b/voiceAI，codex/v2-development：06 建群三組對照。底部先填既有表單再到群組首頁。10 項流程含釘選保存通過，修正初始說明後單元和截圖通過。未驗多尺寸、群組首頁快捷與管理者核准流程，下一頁加入群組。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 11:06 Windows MSI Codex f94b/voiceAI，codex/v2-development：05 好友五組截圖比對。搜尋測試排除同名輸入框後重跑 10 項模擬流程全過，talkcore 93、Android 153、截圖測試 1 通過。QR 與邀請為模擬，未驗跨端及其他尺寸。下一頁建立群組。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 11:01 Windows MSI Codex f94b/voiceAI，codex/v2-development：04 群組四組截圖比對，搜尋與出席狀態測試通過。talkcore 93、Android 153、模擬流程 9、截圖測試 1。待驗其他尺寸，下一頁好友。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 10:55 Windows MSI Codex f94b/voiceAI，codex/v2-development：第 3 頁佈告欄完成五處並排對照，保留 交接/V2視覺驗收。共用 93、Android 153、模擬器 8 項通過。原稿情境按讚僅本機，活動實際貼文仍保留原流程待對照。下一頁 04 聯絡人群組。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 10:48 Windows MSI Codex f94b/voiceAI，codex/v2-development：第 2 頁建議依原稿七張卡完成原生 Compose，八處並排圖及細微繪製差異見 交接/V2視覺驗收。投票、稍後及徽章依合成身分保存。共用 93、Android 單元 153、模擬器 7 項通過。合成建議不向外發送，未接真排程，手動草稿狀態未驗。下一頁 03 佈告。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-13 10:41 Windows MSI Codex f94b/voiceAI，codex/v2-development：使用者指定原生 Compose 逐頁對照新 ZIP 預覽，禁止自行設計 GUI。第 1 頁今天及扇形、頁尾已反覆校正，附 交接/V2視覺驗收/README.md，字形及陰影仍有繪製差異。另收錄先前模擬群聊貼圖參照與回覆收回、地圖拖曳縮放。共用 92、Android 153、模擬器 6 與第 1 頁截圖測試通過。展示內容為原稿範例。下一步第 2 頁建議，尚未驗其他分頁視覺及網路發布。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-12 21:47 Windows MSI Codex f94b/voiceAI，codex/v2-development：僅 .simulation 啟用 V2Shell，四個合成身分、本機版本化快照、五入口、三分頁、建群與入群、活動／投票／佈告／記錄、七活動頁、補記餐點與語言包。舊通話聊天、翻譯、使用者與設定透過入口保留，合成群組不自動映射舊聊天室。新增 125 組英韓字串。共用 89、Android 153、API 37 模擬器 V2ShellSimulationTest 3 項通過。下一步手勢、裝置、復原及多語驗證。AI 草稿為手動，裝置頁僅說明，未接真帳號與同步。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-12 21:39 Windows MSI Codex f94b/voiceAI，codex/v2-development：V2Workspace / V2Detail 共用模擬契約，序列化版本、舊快照拒寫、邀請、活動、報名、候補、確認、改期、24 小時復原、佈告草稿及七類活動計算。新增 17 項 JVM 測試通過。下一步接 Android 模擬介面與本機持久化，尚未接真實身分、網路及通知。 僅模擬，正式服務、iOS、本人聲線、發包及實機暫停。
- 2026-12-12 Windows MSI Codex，f94b/voiceAI，codex/v2-development：V2 整合 P1 帳號資料層首批。S1 002/003 + 獨立帳號 001 在 PGlite 模擬通過，既有帳號替身 6 項通過。下一步接隔離服務的舊身分證明與裝置權限，未接 App、正式登入、管理、活動及 27 頁。多連線競爭與舊憑證撤銷待驗。維持只模擬，不發包、不部署、不碰實機，iOS 新版與本人聲線暫停。
- 2026-12-12 21:29 Windows MSI Codex，sticker-plan／codex/redesign-simulation：使用者重貼預覽後已成功載入，讀27頁清單、逐一點選入口，抽查騎乘／AI設定視覺；V2_INTEGRATION_COMPLETION_PLAN最上方新增完整原頁碼與建議route映射，更正先前空白狀態。內頁全流程／全尺寸尚未驗，未改程式；其餘未完成與iOS／聲線／實機／發包暫停不變。
- 2026-12-12 Windows MSI Codex｜V2 獨立工作樹 C:\Users\mos88\.codex\worktrees\f94b\voiceAI（codex/v2-development）接手 d22516b，已含 main b625d9d 與 GPS 7af9ae7。僅核對交接，365 項沿用前輪，未重跑。後續先做隔離帳號遷移、管理與登入邀請，再補圖片貼圖與地圖操作。多端重連、尺寸及長測待驗。維持只模擬，暫停實機、發包、部署、iOS 新版及本人聲線。

- 2026-12-12 Windows MSI Codex，`.worktrees/sticker-plan`／`codex/redesign-simulation`：已分析使用者提供的新版 ZIP 與既有程式，完成 [V2_INTEGRATION_COMPLETION_PLAN.md](V2_INTEGRATION_COMPLETION_PLAN.md)。八階段包含資料權限、新導覽、活動、投票佈告／AI確認、七深度頁、裝置與全鏈模擬；保留原引擎與資料。只改計劃文件，未實作、未重跑功能測試、未改版號／裝機／部署。預覽連結可開頁首但嵌入內容空白，27頁逐頁對照仍未完成；品牌名稱／ID與附件衝突、向量字體／權限／車機等決策見計劃。iOS新版／聲線仍暫停，Mac只整理建議書。下一步P0補畫面映射、P1資料契約；先前帳號、貼圖發布、GPS真多端／長測等未完成項全保留。

- 使用者最新版本規則：下一個新版的產品編號從200起編，之後201、202…遞增；已寫入AGENTS與RELEASE。系統建置號獨立保持遞增，歷史成品及當前gradle.properties未改號。本次只有文件，沒有發包；iOS仍暫停新版，Mac只做建議書。GPS實機／真8h／正式部署及前批帳號、圖片貼圖整合待辦不變。

- Windows MSI Codex，`.worktrees/sticker-plan`／`codex/redesign-simulation`：完成多方GPS同圖與15分鐘／60分鐘／8h／持續選項，背景location前景服務、通知停止、同群每人一點／過時灰顯與停止只移除自己。共用72、Android單元153、指定模擬器19、本機回歸121，365項通過／0跳過。六點地圖與停止後五點已目視，背景服務以loopback/null定位測續租與停止，沒有真GPS或8h長跑。詳見 LIVE_LOCATION_MAP.md。
- **未完成／限制**：正式主機六人名額未部署，舊端仍可能限4；六客戶端真互傳、實機鎖屏／耗電／真8h、真圖塊與拖曳縮放未驗。帳號／圖片貼圖等前批未完成項仍保留。沒有操作實機、發包或上傳商店；iOS仍暫停，Mac只做建議書。

- Windows MSI Codex，`.worktrees/sticker-plan`／`codex/redesign-simulation`：後續Android修正與隔離回歸已存好，照片EXIF基線83af6e6、貼圖草稿／位置預覽a220e06，這批補群組屬性／邀請通知與位置佇列接線、純記憶體帳號／貼圖發布契約及可重跑runner。最終共用69、Android單元153、模擬器16、本機121，359項全過／0跳過；測試環境補aiohttp與既有Git OpenSSL，沒有全域安裝。32張合成大圖PSS抽樣286.4MiB，不能外推實機。
- **未完成**：正式帳號／Passkey／遷移／裝置管理與邀請接續、圖片貼圖真上傳／聊天室／舊版替代、草稿裁切與單張增刪、地圖選點及完整雙假客戶端流程、部分小尺寸／相簿／通知端到端。詳見 REDESIGN_SIMULATION_RESULTS.md，不把替身當正式功能。沒有操作實機、正式部署、對外發包或商店上傳；iOS／聲線仍暫停，Mac只整理建議書。

- 本機貼圖草稿與位置預覽元件已完成模擬：設定→使用者→我的貼圖；圖片／AI ZIP、預覽、改名／標籤／排序、匯出再匯入及確認刪包。32張4096px合成圖匯入抽樣PSS約286.4MiB；不是實機數據。未上傳啟用、未接圖片貼圖聊天；位置只確認後送出。後續群組通知接線、帳號／發布權限契約與最終狀態接續記錄。

- Windows MSI Codex，`.worktrees/sticker-plan`／`codex/redesign-simulation`：依「把剩下能做的跑完」繼續。餐點 EXIF 來源保存與缺資料說明完成，圖片本體仍去EXIF，不替相簿照片填現在位置。貼圖草稿、群組通知／屬性、位置預覽及隔離帳號契約亦在本工作樹接續，最終回歸後分批提交；iOS仍不開發、Mac只做建議書，不對外發包／操作實機。

- 使用者新增回報規則：每次總結都要列出未完成與後續工作，區分未實作／未驗證／暫停或待確認；已寫入 AGENTS.md。程式與測試結果仍為 c8b71af，這次僅更新回報規則。

- Windows MSI Codex，`.worktrees/sticker-plan`／`codex/redesign-simulation`：第一批 Android 修正完成並只做模擬。相簿 QR／嚴格共用解析、產品下載分享不再呼叫舊主機邀請 API、餐點詳情與營養來源、PDF 附照片；talkcore 63、Android單元153、指定模擬器3項通過，實際PDF已逐頁轉圖檢視。證據 `build/redesign-evidence/`，細節 HANDOFF。新版帳號／邀請接受、EXIF時間／GPS、貼圖與其餘待辦未完成；本輪不測實機、不部署、不發包，聲線仍暫停。
- **使用者最新分工：iOS 先不做新版程式；Android 經使用者確認後才發包。目前 Mac 只整理新版建議書，收到 Windows 基線也不可自動開始 iOS 移植／建置或發包。** 已更新 AGENTS／FEATURES／新版TODO，通知見 NOTICE。

- 2026-12-12 Windows MSI Codex，`.worktrees/sticker-plan`：依使用者修訂，第4項改成獨立產品加入／帳號／好友邀請，不綁私有大D主機、不帶主機配對資料、不改既有主機設定；主機連線另在設定操作。已同步新版TODO、帳號規格及ROADMAP，舊邀請配對描述只當歷史。只有文件修改，仍只規劃模擬驗證，不開發、不測實機，聲線維持暫停。

- 2026-12-12 23:47 Windows MSI Codex，`.worktrees/sticker-plan`：使用者改定大改版期間「只做模擬驗證，實機不做」。已列 VERSION_REDESIGN_TODO.md 的10批待辦、模擬可驗與硬體未驗界線，並更新ROADMAP／貼圖規劃，不再安排本輪三機驗收。只改文件，沒有啟動實作、操作實機、部署或商店上傳，聲線仍暫停。

- 2026-12-12 Windows MSI Codex，`.worktrees/sticker-plan`：依使用者要求盤點其餘未完成工作，整合今天10項回報、新帳號／多裝置、使用者頁自創貼圖、已寫待驗功能及發版條件。詳見 ROADMAP_2026-12.md；BUG_REPORT與DYLAN_ACCOUNT_REGISTRATION為其他規劃分支快照，非程式合併。部分舊待做標記與現存程式矛盾，先核對不重寫。建議先定契約／修既有體驗，再帳號與素材擁有權、貼圖、同版三機驗收；本輪只有文件，未開發／部署／裝機，聲線仍暫停。

- 2026-12-12 23:33 Windows MSI Codex，隔離工作樹 `.worktrees/sticker-plan`／`codex/sticker-plan`：依使用者要求補自創貼圖規劃，唯一上傳入口是使用者頁；聊天室不建立／上傳草稿。UI、給自己的AI複製指令、PNG/JPEG多圖與ZIP範本、標準尺寸、私有發布／版本／舊版替代與移除規則寫在 CUSTOM_STICKERS_PLAN.md。只有文件變更，沒有生成素材或實作聊天功能、沒有部署／裝機；聲線工作維持暫停。

- **2026-12-11 15:10 Windows MSI Codex 暫停交接**：使用者指示「先告一段落，交接」。Android聲線內測0.2.0（2）已建置，模擬器UI→飛航整句WAV通過；錄音、本人聲線、刪除、生命週期新流程尚未驗，不能發布。APK已封存 `build/own-voice/handoff-0.2.0-20261211/android/`（10,696,702 bytes＋SHA/manifest/build log）。Fold5未更新0.2.0；Mac已停並推 `origin/codex/own-voice-ios@fde8058`，iOS殼僅未簽章編譯，Qwen Swift橋接未接App／未編譯，iPad與13Pro均未裝機。模擬器原型已停、飛航0／Wi-Fi1，沒有刪使用者資料或部署。**先讀 [VOICE_BETA_020_HANDOFF.md](VOICE_BETA_020_HANDOFF.md)** 再接手，不重跑過去試驗、不繼承舊裝機同意。

- 2026-12-11 11:15 Windows MSI Codex，`.worktrees/own-voice-offline`：使用者接受下一輪後完成模擬器原生串流實驗。0.64 秒 PCM 段／2 秒 context，三語離線 WAV 通過；en 冷首段／完整 33.941／71.954s，zh 暖 5.395／45.431s，ko 暖 5.151／50.922s。段間最長 9.3–11.3 秒、抽樣 PSS 1.50 GiB，不能接即時通話；整句維持預設，只有 `dylan.streaming=true` 才進串流。冷載入取消無 PCM（原生仍再載入6.938s）；首段後取消本次原生8ms返回；同程序取消後 `Hi.` 2.429s成功恢復。最終 APK 建置、啟動不隱式生成、三語音色列舉與 helper shell 語法通過。Fold5 沒有再裝第二輪版本，沒有改主機；等待模型生成／聲碼器瓶頸研究，iPad 尚無對照。原始資料見 OWN_VOICE_OFFLINE.md 第二輪章。

- 2026-12-11 10:47 Windows MSI Codex，`.worktrees/own-voice-offline`：使用者在此聊天同意後，Fold5 無線 ADB 安裝隔離 TTS APK，三語飛航＋Wi-Fi 關的新句生成通過。首 PCM／整句完成 en 冷 16.504／16.529s、zh 暖 18.448／18.450s、ko 暖 18.806／18.807s；抽樣最高 PSS 1.62 GiB、App 配置約 858.58 MiB。自主腳本＋watchdog 避免 Wi-Fi 關閉後無法取回結果，測後飛航／Wi-Fi／預設三星 TTS 比對均恢復，原型程序已停；沒有刪使用者資料，沒有改正式 App 或部署 S1。原始 WAV／log 在忽略的 `build/own-voice/fold5/`。1.5 秒目標仍失敗；真人音質未試聽，iPad 擴充與引擎未完成，沒有雙端真機結果。見 OWN_VOICE_OFFLINE.md；Mac 可依同一三句和模型接續，不可繼承此次裝機同意。

- 2026-12-11 10:31 Windows MSI Codex：離線聲線 Windows 基線 `31c5083` 已推 `codex/claude-integration` 與 `codex/own-voice-offline`。三語產物與容量報告已保留；模擬器原型程序已停止、飛航關閉且 Wi-Fi 恢復。未安裝實機、未刪使用者資料、未部署主機。待 Mac 平台驗證、真人本人聲線試聽，以及 S1／好友撤回串接；即時效能仍不達標。

- 2026-12-11 Windows MSI Codex，隔離工作樹 `.worktrees/own-voice-offline`／`codex/own-voice-offline`：完成本人聲線離線第一輪研究 APK `voice-engine/`。Qwen3-TTS 0.6B Q4_K_M 兩模型下載 SHA-256 通過，合計 883,879,808 bytes；含雙 ABI APK 與 4,298-byte 個人測試包，初次下載 898,405,845 bytes（856.79 MiB），模擬器實際 App 配置 857.73 MiB。飛航＋Wi-Fi 關、APK 無網路權限，Android 系統列出三語音色並可選語言；三句新文輸出有效 WAV，en 冷啟動首 PCM／完成 28.192／28.254s、zh 暖機 17.529／17.601s、ko 暖機 21.150／21.166s；抽樣最高 PSS 1.30 GiB。離線管線可行，1.5s 即時通話目標不通過，不能外推 Fold5／iPhone X。`:voice-engine:assembleDebug`、`:app:assembleDebug`、`:talkcore:jvmTest`（57 項）通過。錄音與聲線皆為合成測資，未裝 Fold5，未部署 S1，尚未真人試聽。共有授權／撤回／本機聆聽偏好規則與打包工具已寫，S1 分享、刪包、好友同步、正式 App UI 尚未串接；本機刪除確認按鈕未點選驗收。完整逐檔容量、原始測試產物及 Mac iOS 16 接續見 [OWN_VOICE_OFFLINE.md](OWN_VOICE_OFFLINE.md)。

- 2026-12-14 Mac Claude（main）：iOS 掃邀請改用 talkcore 2ef6b07（拿掉 Swift 的 dylan-chat 轉換，配對連結用 `pairLink(scheme: "dylan-chat")`）；iOS 的 invite 請求本來就帶 edition=chat。模擬器建置過。實測線上 `/join?edition=chat` 回 200 但跟 `/join` 一字不差、沒有 dylan-chat → S1 跑的主機程式還不認 edition（不是 503）。

- 2026-12-14 Mac Claude（main）：iOS 邀請 QR 碼（照 Android 10a1f85）：大 QR、螢幕不變暗、Wi‑Fi 提醒、分享／完成；加好友掃描認邀請與配對 QR（換主機先問）。模擬器建置過、畫面看過；兩支實機掃碼→安裝→配對→互為好友沒驗。發現：線上 /join 給 iPhone 的是 dylan://pair，新 iOS App 只認 dylan-chat（已在 NOTICE 請 Windows 看）。

- 2026-12-14 Windows Claude：**邀請 QR 碼 Android 基線**（HANDOFF 最上面）：talkcore `InviteLink.kt`＋測試、`InviteQrDialog`、加好友掃描認邀請／配對連結。talkcore jvmTest、app 建置過，模擬器看過 QR 畫面與 Wi‑Fi 提醒；兩支實機掃碼配對未驗。iOS 請照做（要重建 TalkCore）。
- 2026-12-14 Mac Claude（main）：使用者要「配對 QR」按鈕。大D的主機管理 App「配對裝置」卡加「配對 QR」（管理者才看得到）：跟 S1 `POST /v1/devices/setup-code` 要一次性碼，用 config.json 的 public_url 組 `dylan://pair?url=…&code=…`，顯示 QR、10 分鐘倒數、「產生新的」。S1 切換後 Mac 舊的 `/pair` 網頁已失效，這是替代。swift test 11 項過、build-app 過；使用者在遠端操作，畫面沒看過、手機沒掃過。

- 2026-12-13 Mac Claude：**V2 分工（給 Windows Claude）**——產品負責人指定由 Windows Claude 與 Codex 協作 V2。請 Windows Claude 切到 `codex/v2-development`，讀 `交接/V2_WORK_SPLIT.md`，從 W1（爬梯子・骰子規則，`talkcore` 新檔 `Draw.kt`＋測試，規格 `交接/V2_LADDER_DICE.md`）開始；Codex 繼續 Android 畫面（第 15 頁家庭起）。Mac Claude 不寫 V2 程式。僅模擬，發版、iOS、實機與正式主機暫停。
- 2026-12-13 Mac Claude（main）：依使用者「手機版背景藍鵲飛看不全」改手機／平板首屏背景（細節見 WEBSITE.md 最後一行）。320／375／414／768 寬與桌面 1440 看過；已部署。
- 2026-12-13 Mac Claude（main）：依使用者「首頁第一眼太擠」精簡首屏（細節見 WEBSITE.md 最後一行），英文版同步加翻譯。桌面 1440／1280／1024、手機 375 中英文看過；已部署。
- 2026-12-13 Mac Claude（main）：使用者確認隱私權政策生效日期為 2026 年 12 月 13 日，已填入並部署；網站上已無任何佔位。
- 2026-12-13 Mac Claude（main）：隱私權政策、刪除帳號兩頁改成新首頁風格（新 `doc.css`，文字內容沒改），聯絡信箱填 info@bluemagpie.app（使用者提供）。桌面、手機 375／320 看過；已部署（VPS 備份 20261213T055405Z），兩頁 200、線上已無 [聯絡信箱] 佔位。未做：生效日期的日仍是 [日]，等使用者決定。
- 2026-12-13 Mac Claude（main）：使用者上傳設計稿 ZIP（單檔 42MB 的「藍鵲大D 官方網站」，深藍主色、8 個畫面、中文／EN 切換），用問答確認：**取代現在的首頁、文字照設計原文**（含 V2 規劃功能：建議欄佈告欄、活動深度頁、Muse AI 貼圖、手錶車機，不加「規劃中」標註）。Mac Claude 只做技術處理：內嵌圖片拆成 `bluemagpie.app/assets/` 28 張 webp（大圖縮寬 1600，共 3.7MB）、拿掉 Google Fonts、圖示換 png、頁尾加隱私權政策／刪除帳號連結（含英文）。下載頁照原文「籌備中」，無商店連結。本機中英、桌面、手機 375、頁尾連結看過；已部署（VPS 備份 20261213T054830Z）：/、privacy、delete-account、圖示、28 張圖都 200，README.md 404，線上無外部字型。未做：privacy／delete-account 頁仍是舊紙色風格、`v2/` 舊圖沒頁面用了但沒刪、聯絡信箱與生效日期佔位仍待使用者給。
- 2026-12-13 Mac Claude（main）：依使用者「介紹頁內容先完善，下載連結先空著」補完首頁：重點數字列、聊天通話翻譯 6 卡、面對面翻譯 6 卡、錄音報告／飲食記錄清單、手機手錶車上小工具、常見問題 6 題、下載區 Google Play／App Store 空按鈕（無連結）。內容取自 FEATURES.md，未實機驗的不寫。桌面／手機看過並部署。未做：英文版、商店連結、聯絡信箱與生效日期佔位。
- 2026-12-13 Mac Claude（main）：使用者用問答確認——品牌改「藍鵲大D」、網站整站改 V2 風格、V2 App 先不發繼續做完、下載維持邀請制（記在 WEBSITE.md 最後一節）。首頁／隱私權／刪除帳號頁改 V2 配色與 C1 標誌，文字品牌由「藍鵲 Blue Magpie」改「藍鵲大D」，隱私權內容本身沒改。桌面 1280、手機 375 看過。未做：App 內名稱與商店名稱沒改；聯絡信箱、生效日期佔位仍待使用者給。
- 2026-12-13 Mac Claude（main）：使用者要「用 v2 的內容更新網頁 bluemagpie.app」。首頁加「新版搶先看：藍鵲大D」區塊（C1 標誌、6 張 V2 原生模擬畫面：今天／中央大D／群組首頁／發起活動／建議／佈告欄，6 張功能卡），明寫新版開發中、還沒開放下載、畫面為設計稿範例；導覽加「新版」。原有功能、下載、隱私權頁未改（V2 功能未上線，隱私權政策不需改）。桌面 1280 與手機 375 已在瀏覽器看過。已部署 main 61220bf（VPS 備份 20261213T041543Z）：/、privacy、delete-account、style.css、v2 圖片 200，README.md 404，線上首頁含新區塊。未做：V2 其餘 21 頁畫面未放、品牌正式名稱（藍鵲大D vs 大D）仍待使用者決定、英文版網站沒有。
- 2026-12-11 Windows Claude：依使用者指示把 `codex/chat-domain-release` 與 `codex/bluemagpie-store-identity` 快轉合進本分支（線性歷史、無衝突，`origin/main` 已是 HEAD 祖先），並推上 main。合併後實測入口：S1 80／443／48767 都在聽、憑證 Let's Encrypt 2027-03-10 到期、`GET https://chat.bluemagpie.app/v1/health` 401、`http://` 301、`/join` 200、`HEAD` 501（健康檢查要用 GET）。驗證：`bash -n` 三支腳本（install_s1_chat_tls.sh、set_s1_chat_public_url.sh、tools/store/release.sh）通過；`:talkcore:jvmTest`＋`:app:assembleDebug` BUILD SUCCESSFUL（54s，APK 已重生）；`local-ai/split_gateway_test.py` 本機缺 aiohttp 自動跳過。HANDOFF 那節已從「等 S1 執行」改成「已上線」事實與未驗清單。
  - 未合、另開一輪審查：`codex/s1-store-transition`（ahead 55）、`codex/s1-ingress`（ahead 69）、`codex/s1-admin-architecture`（ahead 55），三者互相不是祖先。
  - 下一步：Fold5／iPad 三種網路實機驗收（新裝邀請與升級、舊身分與聊天記錄）、`certbot renew --dry-run`＋timer 核對、商店帳戶持有人表單（Play 新 App、Apple 新 App ID、Firebase 新套件、APNs topic）。

- 2026-12-11 S1 管理員完成 chat.bluemagpie.app 憑證乾跑、正式 HTTPS 與 public_url 切換。行動網路匿名 health 401；S1 複驗 HTTPS health 401、join 200、管理路徑 404，join 回傳的新邀請 origin 正確，舊 HTTP 入口仍正常。certbot timer active。新商店項目及雙端新裝實機待續。

- 2026-12-11 使用者確認新商店識別碼 app.bluemagpie.chat，舊內測保留至測試結束。App、建置腳本及主機並行候選見 [新商店項目交接](BLUEMAGPIE_STORE_IDENTITY.md)。Google Play 新建表單待開發者聲明，Apple 待帳戶登入與新 App ID。

- 2026-12-11 S1 核對 chat.bluemagpie.app DNS 指向本機對外位址，原 S1 入口與通訊 active。HTTPS 候選採獨立 loopback 分流，七項測試通過；TLS 乾跑、簽發與公開邀請切換待 S1 管理員執行。Android Play 與 iOS 商店封存已接共用網域，仍待雙端成品及實機驗證。

- 2026-12-10 Windows Claude：使用者選 B，App 入口改用網域 `chat.bluemagpie.app`（子網域直連 S1，不繞德國 VPS；實測 VPS RTT 0.29～0.31 秒）。已驗：DNS `chat` 解析＝本機對外位址（MATCH）；路由器 TCP 80/443→192.168.0.25 已由使用者設好；S1 48767 health 401 正常；S1 目前 80/443 沒有 listener（nginx 未裝）。已備 `local-ai/deploy/install_s1_chat_tls.sh`＋nginx 範本（`bash -n` 通過、範本 sed 渲染看過，**尚未在 S1 執行**）。**下一步（等 S1 執行安裝）**：乾跑→簽發→改 `public_url`→App 預設位址（Android `-PdylanDefaultHost=https://chat.bluemagpie.app`、iOS `LocalAI.defaultURL`）→Fold5／iPad 實機驗聊天、AI、視訊。
  - 接手第一步：拿到 S1 安裝輸出（本機 health 碼、certbot 結果）→ 手機關 Wi-Fi、行動網路開 `https://chat.bluemagpie.app/v1/health` 要 401 → 改 `config.json` 的 `public_url` 並重啟 → App 預設值（Android `-PdylanDefaultHost=https://chat.bluemagpie.app`、iOS `LocalAI.defaultURL`）→ Fold5／iPad 實機驗聊天、長輪詢、AI、視訊。
  - 未驗證（已由 Codex 於 12-11 接手完成，見上面幾筆）：安裝腳本、`public_url`、App 預設值都已處理；剩下的實機驗收見最新一筆。
  - 規格、驗收門檻、回滾：`交接/HANDOFF.md` 最上面「App 入口網域 chat.bluemagpie.app」＋`交接/HOST_CONNECT.md` 1b。

- 2026-12-10 Mac Claude：使用者要「QR code 配對」＝朋友掃碼就配好主機。規格寫進 HANDOFF 最上面「待做：邀請 QR 碼」：把現有一次性邀請連結（/join#c=…）顯示成大QR、螢幕不變暗、App 內掃描也認邀請連結。主機不用改。等 Windows 做 Android 基準，Mac 再移植 iOS。

- 2026-12-17 S1 Codex 接替 Claude 負責 S1 正式資料層。以 220fe3d 為基準準備 V2 帳號資料庫唯讀預檢與遷移驗收。

- 2026-12-10 正式 Fold5 → iPad 測試：使用者確認 iPad 收到，Kafka partition 0 已提交 offset 1、log end 1、lag 0，PostgreSQL outbox 為 total 1 / published 1 / completed 1。使用者確認 iPad 恰好顯示一次系統通知，正式推播驗收完成。

- 2026-12-10 S1 管理員已備份正式 PostgreSQL、套用 003 並啟用 Redis／Kafka 候選。S1 核對正式程式符合 `647c437`，管理頁與本機摘要 200、匿名摘要 401、App 埠管理路徑 404，Kafka 消費群組 Stable（1 成員）。原 App 入口沿用；正式測試訊息、真機推播及 outbox 完成標記待驗。

- 2026-12-10 S1 正式候選新增管理員唯讀 PostgreSQL 預檢，直接使用服務環境檔，避免抄錄 DSN。隔離關聯式 PostgreSQL 回歸 54 項全數通過。現場確認 Kafka topic 尚未建立，正式 App 仍是 0622709。詳見 [正式候選交接](DYLAN_S1_DATA_RELEASE.md)。

- 2026-12-10 S1 正式候選分支 `codex/s1-data-release` 已合併部署中管理頁 `0622709` 與資料整合 `3002b15`。隔離演練通過，回歸 88 通過、1 跳過。最後複查 Kafka 雙埠已只聽 loopback。備份／003／topic、私有 env、驗收與回復見 [正式候選交接](DYLAN_S1_DATA_RELEASE.md)。等待管理員套用應用候選。

- 2026-12-10 S1 候選已整合真 Redis 在線與 PostgreSQL 同交易 outbox → Kafka → 推播消費。隔離驗證通過交易回滾、Kafka 停機仍可寫入、恢復補送與重播去重。分支 `codex/s1-data-integration`。正式 broker 與 controller 都尚非 loopback，正式啟用需管理員先調整。見 [功能驗收與部署條件](DYLAN_S1_REDIS_KAFKA.md)。

- 2026-12-10 使用者定案 S1 承接第一線通訊入口並一次接入 PostgreSQL／Redis／Kafka，Mac 提供內網 AI。第一步核對既有安裝及應用依賴，假模型留至基本功能驗收完成。

- 2026-12-10 使用者更新：Redis／Kafka 只做實作與基本功能確認，本輪排除量測、壓測及資源採樣。

- 2026-12-10 使用者指定將 Redis 在線狀態及 Kafka 背景事件用在 S1。功能範圍與驗收見 [Redis／Kafka 交接](DYLAN_S1_REDIS_KAFKA.md)。

- 2026-12-10 S1 已實作經既有 Mac 管理轉送接收 Mac AI 健康摘要，等待正式套用與 Mac 開始定期回報。管理頁只顯示最近 90 秒內的樣本。15 項隔離測試通過。

- 2026-12-10 Mac 已建立專用常駐管理轉送並設定 Dylan Host Admin 1.1.459。正式摘要匿名 401、管理者 200，免密碼本機摘要 200，原 App 入口管理路徑 404；通訊、PostgreSQL、TURN、推播設定均 ok，備份標記和 Mac AI 反向探測待獨立處理。

- 2026-12-10 S1 已核對專用 SSH 帳號的 PermitOpen 涵蓋舊 App 埠與 48770，SSH active，遠端轉送仍禁用。S1 本機管理摘要 401／免密碼摘要 200；待 Mac 從專用連線實測。

- 2026-12-10 依使用者要求加入 S1 本機網頁免輸入存取碼。隔離 HTTP 與瀏覽器自動載入已驗，待 S1 管理員套用正式更新包。Mac 摘要契約維持 v1。

- 2026-12-10 管理員已啟用正式 S1 管理頁（安裝版 bdf2b6a，S1 loopback 48770）。部署後核對管理頁 200、匿名管理摘要 401、正式 App 埠的管理路徑 404、App health 401，非 AI／TURN 都 active。授權摘要待管理者登入確認。Mac AI 受限反向轉送及備份結果來源待接通。

- 2026-12-10 S1 管理台加入 Mac AI 卡片，顯示模型狀態、忙碌與等候數。隔離 HTTP fixture 已驗；正式讀取待協調 loopback 反向轉送及專用配對存取碼。

- 2026-12-10 dylan-s1 Codex 已加入 S1 管理網頁。管理埠根路徑提供唯讀頁面，透過原摘要 API 驗證管理者。已用合成資料預覽並跑過隔離 HTTP 測試，正式服務未改動。

- 2026-12-10 dylan-s1 Codex 已在 `codex/s1-admin` 交付管理摘要 v1。隔離 HTTP／權限與暫時 PostgreSQL 摘要測試 13 項、關聯式 PostgreSQL 聊天回歸 46 項通過；主機回歸 83 項中 82 通過、1 項限關聯模式而跳過，另有已知 STUN 結束執行緒例外。Mac 可依 [API 契約](DYLAN_S1_ADMIN_API.md) 接 fixture。待 Mac 面板、受限通道與備份標記寫入流程協調，未啟用正式端。

- 2026-12-10 dylan-s1 Codex 已接手唯讀後台與管理摘要，在 `codex/s1-admin` 實作；Mac 整合留給 Mac Codex。正式服務與資料維持現狀。

- 2026-12-10 新任務：dylan-s1 Codex 實作 S1 後台管理平台及管理摘要 API，Mac Codex 整合 Dylan Host Admin。分工與驗收見 [實作計畫](DYLAN_S1_ADMIN_PLAN.md)，待 S1 回報接手。

- 2026-12-10 Mac／dylan-s1 正式遷移完成。Mac 仍是 App 公開入口及 AI/STUN，S1 成為配對和聊天的唯一寫入端，承接推播與 TURN。S1 的非 AI／TURN 已 enabled 且 active，Mac 舊 TURN 已停用。詳見 [正式遷移交接報告](DYLAN_S1_MIGRATION_REPORT.md)。

- 2026-12-10 Codex（dylan-s1，`codex/data-host`）：已接入 opt-in 關聯式 PostgreSQL 讀寫。JSON 仍為預設，單設 `DYLAN_TALK_PG` 使用 JSONB；完成 002 遷移後再加 `DYLAN_TALK_PG_RELATIONAL=1` 才讀寫關聯表。執行關聯式模式時，關聯表接收後續寫入，原 JSONB 表保留遷移當下的快照。每個隔離 schema 只開一個寫入程序。群組變更目前在單一交易重寫該群的子列，正式容量尚待量測。
  - 系統 Python 驗證：關聯式聊天 45 項通過，涵蓋重開 Rooms。另以合成聯絡人、群組、訊息、已讀和表情驗證遷移後完整讀回，模擬外鍵寫入失敗並確認資料回滾。JSONB 和關聯式後端各完成 loopback 假主機通話冒煙（1、2 通並行；每級 2 次、每次 3 則）。獨立測試 schema 已清理。
  - 002 是本分支的測試用遷移。先前用舊 002 建的隔離 schema 請另建新 schema 再跑，最新版支援保留缺少序號的舊訊息。任何正式遷移前都要先做備份／還原演練。
  - 跨機：dylan-s1 的 PostgreSQL 確認只聽 loopback，SSH socket 正在監聽。優先在 Mac 使用既有 SSH 主機別名和帳號，透過 local forwarding 連到 dylan-s1 的 loopback PostgreSQL，或在相同受控連線轉送隔離 HTTP。Mac 端尚須驗證該帳號可登入且允許所需的 forwarding，資料庫只用獨立測試目標及既有受控憑證。若權限不通，兩端各自用相同 fixture 重跑。這輪不改對外監聽、防火牆或正式服務。

- 2026-12-09 Codex（dylan-s1）：已依 `交接/DYLAN_S1_IMPLEMENTATION.md` 同步第一階段（`codex/data-host@7bd8ba4`）。新增 `local-ai/datastore/migrations/002_talk_relational.sql`，在隔離 schema、單一交易內把 JSONB 聯絡人關係、群組成員／邀請、訊息、已讀及反應搬到關聯表，保留既有 ID 與順序。用合成資料驗證 Unicode、順序、選填欄位、版本記錄、重跑失敗及原始資料保留，測試交易已回滾。執行時須事先選定隔離 schema，並用單一交易及遇錯停止（例如 psql 的 `--single-transaction --set=ON_ERROR_STOP=1`）。執行中的 PostgreSQL 儲存仍使用原 JSONB 表。下一步是把新表接入正常讀寫、加上往返測試及定量測試。頭貼與中繼檔案延用原路徑。

- 2026-12-09 Codex（dylan-s1，`codex/data-host`，以 PR #1 為基準）：`Rooms` 已接入儲存介面，預設仍用 JSON；設定 `DYLAN_TALK_PG` 才啟用 PostgreSQL JSONB 儲存。JSON 回歸 75 項通過，PostgreSQL 在隔離 schema 跑 `talk_test` 45 項通過。JSON 匯入已驗證可寫入空白 schema，並會拒絕含資料的目標。下一步是把 JSONB 資料拆成正式關聯式表、驗證 migration，再用獨立假模型主機跑整合負載測試。

  - 工作副本：`work/voice-Card`，分支 `codex/data-host`，基準為 PR #1 的 `c30644d`。使用此分支的提交進行跨機對照。
  - 回歸驗證：在 `local-ai/` 執行 `python3 -m unittest talk_test jobs_test admin_http_test push_test stun_test fetchurl_test`。75 項通過，STUN 測試結束時有一筆背景執行緒例外，仍待查。
  - PostgreSQL 驗證：使用測試帳號連線，設定 `DYLAN_TALK_TEST_PG` 後執行 `python3 -m unittest talk_test`。測試建立獨立 schema，結束後清理。密碼從本機秘密檔傳入 `PGPASSWORD`。
  - 下一位先看 `git status --short` 和 `git diff`。以本分支為基準，繼續第 2 階段的正式關聯式 schema 與遷移，再用獨立測試主機跑整合負載測試。正式主機切換另行處理。

- 2026-12-09 22:58 Claude（dylan-s1）：PostgreSQL／Redis／Kafka 已裝好並驗證；使用者指定資料層重寫交給 Codex，Claude 停止寫程式。狀態與計畫：[DATA_HOST.md](DATA_HOST.md)。待使用者：`sudo apt install -y python3-psycopg python3-redis python3-confluent-kafka`。

- 2026-12-09 Claude（dylan-s1，Ubuntu，192.168.0.25）：使用者新增 Linux 主機並決定新架構：dylan-s1 = 前線通訊＋資料層（PostgreSQL 8GB／Redis 4GB／Kafka 4.4 KRaft 2GB，都只聽本機），Mac mini 改成只做 AI 推論。假模型主機（fake_host）已在 dylan-s1 跑、保留當基準；不用模型的主機測試在這台全過。安裝腳本寫好、等使用者 sudo 執行。正式主機仍是 Mac，路由器沒動。細節與重寫計畫：[DATA_HOST.md](DATA_HOST.md)。

- 2026-12-08 Mac Claude：使用者要 Mac 的 Codex 也能改與部署網站。`交接/WEBSITE.md` 加了「Mac 上的 Codex 修改與部署網站」一節（檔案、修改規則、7 步部署與驗證、main 是正本）；AGENTS.md「不用再問」加了網站部署。同帳號共用 bluemagpie-vps 別名與私鑰；ssh 與 rsync 試跑（無變更）都過。Codex 的 codex/mac 還沒 merge main。

- 2026-12-08 23:54 Mac 部署 bluemagpie.app（main ab35d57）：~/.ssh/config 加 bluemagpie-vps（bluemagpie-deploy@diasilx.de，非 root），ED25519 指紋與 WEBSITE.md 相符才收進 known_hosts。`bash tools/deploy_site.sh`：VPS 備份 ~/bluemagpie-backups/20261208T155418Z.HMAyhFF2/site.tar.gz，rsync 後 HTTPS 200。驗證：/、/privacy.html、/delete-account.html、/style.css、/favicon.svg、/mark.svg 都 200；/README.md、/WEBSITE.md、/VPS_DEPLOYMENT.md 404；首頁是新版。仍待補：[聯絡信箱]、生效日期。
- 2026-12-08 商店內測 1.1.445 上傳盤點（Windows Codex）：已核對 origin/main 99847ba，Fold5 與 iPad 有裝機紀錄，跨平台實機視訊字幕與本輪修正驗收未齊，v1.1.445 尚未建立。兩站暫停上傳，待驗收完成再於 Mac 從共同 main 標籤建置與上傳。

- 2026-12-08 Windows Codex 已在 diasilx.de 建立 bluemagpie-deploy，授權 Mac 公鑰，新增部署腳本及備份流程。已驗證 VPS 權限、腳本語法、備份與現行 HTTPS 200。待 Mac 用既有私鑰登入並部署最新版，見 [WEBSITE.md](WEBSITE.md)。

- 2026-12-08 23:47 Mac：使用者同意產生 bluemagpie.app 部署金鑰。私鑰 ~/.ssh/bluemagpie_deploy 只在 Mac；公鑰已推 交接/keys/mac-bluemagpie-deploy.pub（939a247）。**等 Codex**：開非 root 部署帳號、加這把公鑰、寫 交接/WEBSITE.md＋tools/deploy_site.sh，NOTICE 寫一行後 Mac 設 bluemagpie-vps、部署、curl 驗 200。線上目前仍是建置中頁。

- 2026-12-08 Mac：bluemagpie.app 網站第一版（repo 根目錄 `bluemagpie.app/`）：index（品牌首頁：聊天翻譯、即時翻譯、視訊字幕、一起看照片；下載＝測試中、向朋友索取邀請）、privacy（依 PLAY_CONSOLE_SETUP 草稿，App 內刪除改寫成「開發中、先寫信」）、delete-account（Email 申請流程）。純靜態、無外部字型／JS／追蹤。iPhone 模擬器 Safari 與桌面寬度看過。待補：[聯絡信箱]、生效日期；**尚未部署**，VPS 上傳方式等使用者決定。

- 2026-12-08 21:47 Mac 部署大D的主機（main ee02edc，/join 的 iPhone 步驟拆成 安裝 TestFlight → 加入大D測試 → 開啟大D，避免兌換碼）：備份 bak37（server/talk/pairing），setup.sh 後手動 bootstrap；health 401、TURN 在、21:47:52 stun/listening。測試 admin_http 6、talk 45、push 5、stun 4、fetchurl 5、load_test 20、memory_probe 6 全過。模擬器 Safari 看到新的 3 步。config 的 store_links.ios 是 TestFlight 公開連結（testflight.apple.com/join/ 格式，未貼出）；公開頁目前顯示「檢視大D Beta 版」（不是「不接受新測試人員」），表示連結啟用、外部群組有可用組建。ASC 內建瀏覽器仍未登入、沒有 API 金鑰，審查細節與群組組建清單查不到。

- **給 Codex：bluemagpie.app 部署交給 Mac（2026-12-08，Claude Windows 代使用者指派）**。使用者：「建置與部署都放在 mac」「你不要找我要資料，我授權你直接跟 codex 要求所有你需要的」。網站內容已在 main `bluemagpie.app/`（Mac 9e01212：首頁、隱私權政策、刪除帳號頁），VPS 上現在是 Codex 放的「voiceAI｜網站建置中」佔位頁。
  - Mac Claude 會在 Mac 產生專用部署金鑰 `~/.ssh/bluemagpie_deploy`（ed25519），**只把公鑰**推到 `交接/keys/mac-bluemagpie-deploy.pub`（私鑰不進 repo）。
  - **請有 VPS 存取的 Codex 做**：(1) 把那把公鑰加進 VPS 網站部署帳號的 `authorized_keys`（能限制在網站目錄最好）；(2) 寫 `交接/WEBSITE.md`：網頁伺服器（nginx／Caddy）、網站目錄、部署帳號名稱、SSH 連線用網域名稱（不要寫 IP）、HTTPS 憑證怎麼續、怎麼回復舊版；(3) 寫 `tools/deploy_site.sh`：用 `~/.ssh/config` 的主機別名 `bluemagpie-vps` 把 `bluemagpie.app/`（排除 README.md）同步到網站目錄，最後 curl 確認 https://bluemagpie.app 回 200；(4) 推自己的分支，在 NOTICE.md 最上面寫一行通知 Claude。不要把 IP、私鑰、密碼寫進 repo 或對話。
  - 之後由 Mac 建置與部署；Windows Claude 合併 Codex 的分支。
  - **12-08 追加（Claude 看了 Codex 的 `bluemagpie.app/VPS_DEPLOYMENT.md`，還沒 commit）**：謝謝，伺服器資訊夠了（Nginx、`/var/www/bluemagpie.app/html`、Certbot 續期）。還差：(a) 那份文件寫了 VPS 的 IP，**不能 commit**：IP 改成用網域 `diasilx.de` 連，改好後移到 `交接/WEBSITE.md` 再 commit；(b) 還沒把 Mac 的部署公鑰加進 VPS（Mac 推 `交接/keys/mac-bluemagpie-deploy.pub` 後加）；建議開一個非 root 的部署帳號（例如 `deploy`），擁有 `/var/www/bluemagpie.app/html`，公鑰加在它的 authorized_keys，不要讓 Mac 用 root；(c) 網站已不只 index.html（main 有 3 頁＋style.css＋svg），`tools/deploy_site.sh` 用 rsync 同步整個 `bluemagpie.app/`（排除 README.md、VPS_DEPLOYMENT.md）並保留備份；(d) 你資料夾裡的佔位 `bluemagpie.app/index.html` 合 main 時以 main 版為準。
- **2026-12-08 iPhone 邀請要「兌換碼」（使用者回報）**：TestFlight 只有被 Email 邀請才要兌換碼；用公開連結不用。最可能是朋友先裝 TestFlight、直接打開它（沒回到連結），或在 LINE 等 App 內建瀏覽器開邀請頁。改 /join（local-ai/pairing.py）：iPhone 拆成 1 安裝 TestFlight（App Store）→ 2 回這頁按「加入大D測試」（公開連結，註明不用輸入兌換碼）→ 3 開啟大D；偵測 LINE／FB／IG／微信內建瀏覽器時先請改用 Safari。admin_http_test 6 項過、JS 語法檢查過。**待 Mac 部署主機**。另外要確認：TestFlight 外部群組「大D 朋友測試」Beta 審查有沒有過、群組裡有沒有組建（沒有的話公開連結會顯示不收新測試者）。
- **2026-12-08 上架與收費準備：待使用者釐清，先不要動手**（使用者：「先記錄，還有疑問要釐清」）。指南在 [PLAY_CONSOLE_SETUP.md](PLAY_CONSOLE_SETUP.md)。
  - 方向：Android 用 Play **封閉測試＋公開 Google 群組**讓朋友自己加入（內部測試不收群組）；之後要收費，所以選「免費下載＋之後訂閱」，不選付費下載。
  - 待使用者決定：(1) 開發者帳戶用個人還是公司（收費後歐盟交易商要公開地址電話）；(2) 隱私權政策頁的聯絡信箱；(3) 要不要先做送審前必改項目：App 內刪除帳號＋網頁申請、Play 版拿掉背景位置、主機審查用長效邀請、/privacy 頁；(4) 交易商身分、發布地區（只台灣或含歐盟）；(5) 1.1.445 要不要加到 TestFlight 外部群組「大D 朋友測試」（要使用者登入 App Store Connect）。(6) **套件名稱**：使用者嫌 `tw.dylan.wristai` 難看。Play 的套件名稱一經上傳就永久綁住那個 App（445 已上內部測試）；要換＝Play Console 建新 App＋iOS 新 bundle ID／新 App 記錄，內測者重裝，主機推播（FCM、APNs topic）、Firebase 設定、/join 連結跟著改（repo 約 20 個檔案）。要換就在封閉測試、正式上架**之前**換。待使用者選新名稱。使用者要先買網域：2026-12-08 WHOIS 查 `dylan.tw`、`dylanapp.tw`、`dylanai.tw`、`dylan-app.com`、`dylanapp.net`、`getdylan.app`、`heydylan.app` 都沒人註冊（`dylan.app`、`dylan.ai`、`dylanapp.com`、`dylan.com.tw` 已被註冊）。建議 `dylan.tw`→套件 `tw.dylan.app`；購買由使用者自己付款。使用者：「不用 .tw，任何都可」→ 再查：`dylantalk.com`、`dylanvoice.com`、`dylan-app.com`、`hidylan.net`、`dylanapp.io`、`dylanapp.app`、`getdylan.app` 可註冊（getdylan/heydylan/usedylan/askdylan/dylanai/dylanhq.com、dylan.me/.im/.so/.chat/.cc/.xyz 已被註冊）。建議 Cloudflare 買 `dylantalk.com`（約 US$10.5/年、續約同價、免費 WHOIS 隱私）→ 套件 `com.dylantalk.app`。使用者已有網域 `lriwater.com`、`diasilx.de` → 可直接用，不必買：建議 `com.lriwater.dylan`（Play 不驗證網域；只在 Play 網址、系統 App 資訊看得到）。待使用者確認用哪個。**使用者目標（12-08）：「我想要變成台灣的 LINE」** → 套件名稱、網域要是大D自己的品牌，不建議綁 lriwater／diasilx；名稱要先查台灣商標（智慧局，第 9、38、42 類）。使用者：「不強求原始命名，商業化要考慮廣度與深度」→ 品牌可能改名。建議：套件名稱跟**公司**走、不跟品牌走（LINE 是 `jp.naver.line.android`），App 顯示名稱以後隨時能改；品牌候選（.com 短名都被註冊）：FormoTalk（formotalk.com／.app 可註冊）、TongTalk／KongTalk／HuaTalk（.app 可註冊），都要查商標。待使用者決定公司名或網域。使用者：lriwater **不是**經營大D的公司 → 不用 lriwater／diasilx。套件名稱等新公司（或品牌）網域定了再換；在填 Play 14 項、送封閉測試之前要定。使用者要台灣象徵（101、日月潭、阿里山、茶）的品牌建議 → 提案：藍鵲 Magpie（bluemagpie.app／magpiechat.app 可註冊）、泡茶開講 TeTalk（tetalk.app，英文 tea 源自閩南語 tê）、日月＝明 Ming（mingtalk.app）、奉茶 Hongtea（hongtea.app）；.com 都被註冊。避開：台北101（註冊商標）、阿里→Alibaba、英文 SunMoon（統一教）。都要查商標。待使用者選方向。**使用者選 `bluemagpie.tw`**（WHOIS 可註冊；bluemagpie.com.tw、magpie.tw 已被註冊；bluemagpie.app 也可註冊）→ 套件 `tw.bluemagpie.app`。已知同名：八百金股份有限公司「藍鵲茶 Bluemagpie Tea」（茶葉，不同類別，但要查商標混淆）。待：使用者買網域、查智慧局商標（9、38、42 類），決定 App 顯示名稱要不要也改成藍鵲。形象設計草稿（Claude 設計畫布，私人）：方向 A 話泡鵲（對話泡泡＋藍鵲長尾，推薦）、B 鵲橋（兩隻藍鵲搭橋）、C 鳴聲（藍鵲＋聲波）；配色取自藍鵲：鵲藍 #1E4FA8、夜羽黑 #121417、喙紅 #D93A2B、眼圈黃 #F4C430、尾羽白、晴空 #EEF3FA；另附來電畫面。待使用者選方向。**使用者已在 Namecheap 買 `bluemagpie.app`**（12-08）。.app 強制 HTTPS。網站建議用 GitHub Pages（repo 本來就公開、免費、自動 HTTPS），使用者在 Namecheap 加 DNS；放品牌首頁、隱私權政策、刪除帳號申請、之後 /join。套件名稱若以 .app 為主網域＝`app.bluemagpie`（Android 可用 `app.bluemagpie.android`），待定。
  - Play Console 14 項（隱私權政策、登入詳細資料、廣告、內容分級、目標對象、資料安全性、政府、金融、健康、交易商、類別聯絡、商店資訊、價格）由帳戶持有人填，Claude 不代填聲明。

- 2026-12-08 19:23 Mac 部署大D的主機（main 43d8706，新 /join 安裝步驟頁）：備份 bak36（server/talk/pairing），setup.sh 後服務沒自己起來 → launchctl bootstrap；health 401、TURN 環境變數在、log 有 stun/listening。測試：admin_http 6、talk 45、push 5、stun 4、fetchurl 5、load_test 20、memory_probe 6 全過；dp1_test 缺 cryptography 套件（未部署、跟這次無關）。/join 實看：Android 4 步（加入群組→成為測試人員→Play 安裝→開啟大D）、iPhone（模擬器 Safari）2 步，TestFlight 連結有帶出。config 的 store_links 只有 ios、play（play_group／play_optin 用預設）。
- 商店現況（只查）：Play internal＝1.1.445 completed；alpha＝1.1.412 草稿、測試人員群組 dylan-app-testers。Play Console「完成應用程式設定」0／14 項（隱私權政策、登入詳細資料、廣告、內容分級、目標對象、資料安全性、政府應用程式、金融功能、健康、交易商身分、類別與聯絡資料、商店資訊、商家帳戶／價格），封閉測試鎖住；正式版需 12 名測試人員連續 14 天。**所以 /join 的 Android「成為測試人員」目前用不了**，要帳戶持有人先填完才能送審封閉測試。TestFlight 413 Beta 審查結果：內建瀏覽器沒登入 App Store Connect、也沒有 ASC API 金鑰，查不到。
- 2026-12-08：大D 1.1.445（build 445）已從 origin/main `99847ba` 以同一候選發行。Android 204 項單元測試、同 DEX 的 API 36 冷啟動、Play 上傳金鑰驗簽通過，Play Console 顯示「提供給內部測試人員」。iOS Release 封存與五個元件版號和簽章驗證通過，TestFlight 既有 3 人內測群組顯示 445「正在測試」。Android 原生偵錯符號與 iOS WebRTC dSYM 有警告；商店版視訊、字幕及照片功能尚待實機驗收。

- 2026-12-08 iOS 1.1.445（c22cbad）已裝到 iPad 並開啟（使用者同意）。iPhone 13 Pro Max 當時連不到（devicectl：unavailable），尚未安裝。
- **2026-12-08 邀請頁改成步驟引導（Claude Windows，local-ai/pairing.py `join_page`）**：使用者要「一個介紹一個、不要透過我、一定要方便」。朋友點 App 裡「邀請新朋友加入大D」的連結 → /join 頁照手機顯示步驟：Android 1 加入測試群組（公開 Google 群組）2 成為測試人員（Play 封閉測試加入頁）3 Play 安裝 4 開啟大D；iPhone 1 TestFlight 公開連結安裝 2 開啟大D。群組、加入頁、商店網址有預設值（都公開），config.json `store_links` 可覆寫（play_group、play_optin、play、ios）。主機測試通過；**待 Mac 部署主機**。卡關：Play 封閉測試要帳戶持有人在 Play Console 補完商店資訊與聲明後送審；TestFlight 外部群組要 Beta 審查，並把新版加進「大D 朋友測試」。

- 2026-12-08 iOS 1.1.445（跟 Android 一樣）：視訊字幕放進說話者自己的視訊框（最新一句、7 秒、不加名字；小框小字）。照片編輯器：模擬器逐一試過，文字對話框點輸入框會穿透關掉 → 改半高 sheet；濾鏡、裁切、貼圖在模擬器正常；復原也能退濾鏡、裁切、旋轉。Release 建置通過，尚未裝機。

- 2026-12-08 iOS 1.1.444（跟 Android 1.1.444 一樣）：(1) 字幕防回音：iPad 原本把喇叭播出的對方聲音當成自己的話。音訊裝置量「麥克風（VPIO 已消回音）」和「喇叭播出」的音量；對方正在播、麥克風沒明顯比喇叭大，這句不送也不顯示（log「caption dropped as echo」）。字幕開啟、送出、丟棄都寫 direct_log。手機辨識不了的語言，「允許線上辨識」開著就改用 Apple 線上辨識；無法使用時字幕區直接顯示。(2) 一起看照片：看別人分享時，自己的畫線、清除先顯示並記 nonce；分享者轉回來只回 ack。(3) 視訊按鈕：#B3141414 底＋1pt 白 35% 框，靜音中紅底。Release 建置通過，尚未裝機。
- **2026-12-08 1.1.445（Claude Windows）**：(1) 視訊字幕放進說話者自己的視訊框底部（自己的在自己框、對方的在對方框；小框用小字；最下面那格往上留空避開按鈕），中間只留「字幕」按鈕。一起看照片畫面維持在下方顯示。(2) 照片編輯：濾鏡、裁切／旋轉也能「復原」（原本只算筆畫、文字、貼圖）。模擬器逐一試過濾鏡、比例、旋轉都正常；使用者回報「只能畫畫、裁圖那一排不能用」可能是 iOS 編輯器，交 Mac 查。通話未實機驗證。Fold5 已裝 1.1.445（使用者同意）。

- **2026-12-08 1.1.444（Claude Windows）**：修使用者回報的視訊問題（Fold5 對 iPad）。(1) Fold5 字幕：通話時 Fold5 完全沒啟動辨識。改成跟即時翻譯一樣：手機上辨識 → 這個語言沒有就換 Google 線上辨識 → 其他服務；WebRTC 的 48 kHz 降成 16 kHz 再送；錯誤寫 logcat（tag VideoCaption）；都不能用時字幕區直接顯示「本機語音辨識目前無法使用…」。(2) 一起看照片：看別人分享時，自己畫的線、清除先顯示（原本要等分享者轉回來）。(3) 視訊按鈕改深色半透明底＋淡白框。iPad 把 Fold5 標成「我」：Fold5 沒送字幕，推測是 iPad 辨識到喇叭播出的 Fold5 聲音（回音），交 Mac 查。通話功能未實機驗證。

- 2026-12-08 iOS 1.1.443（c9ac2b1，視訊第二批＋字幕、自己的音訊裝置）已裝到 iPad 與 iPhone 13 Pro Max（使用者同意）。iPad 已開；13 Pro 鎖著沒自動開。待 Fold5 對 iPad 實測：先一般視訊聲音，再定格圈選／一起看照片，再字幕。

- 2026-12-08 iOS：視訊定格圈選、一起看照片、即時翻譯字幕（跟 Android 1.1.443 一樣；視訊音訊改走自己的 WebRTC 音訊裝置）。Release 建置通過，尚未裝機。

- **2026-12-08 1.1.443（Claude Windows 合併 Codex）**：視訊第二批（定格圈選、一起看照片，fbcd1c0）＋視訊即時翻譯字幕（ddcca4c）併進 main，版號 1.1.443。talkcore jvmTest、app 單元測試、Debug 建置通過；模擬器啟動正常。通話功能還沒實機測（要 Fold5 對 iPad，iOS 尚未移植）。Fold5 已裝 1.1.443（使用者同意）。

- 2026-12-08 Windows Codex 完成第二批及追加的 Android 視訊即時翻譯字幕。三項 Gradle 驗證通過。Claude 待驗 Fold5 的本機辨識、雙方同時說話、擴音／藍牙切換與靜音，同時驗證通話原音連續。iOS 待接續移植，未裝機。

- 2026-12-08 Windows Codex 完成 Android 視訊第二批「定格圈選」及「一起看照片」。三項 Gradle 驗證通過。Fold5／iPad、多人、旋轉與重連待實機，Mac 待接續。依使用者加辦，下一步做視訊即時翻譯字幕。

- 2026-12-08 iOS 1.1.442（d14c515）已裝到 iPad 與 iPhone 13 Pro Max（使用者同意）。iPad 已開啟；13 Pro 當時鎖著，安裝成功但沒自動開。

- 2026-12-08 iOS：照片編輯（濾鏡、裁切、文字、貼圖、畫筆、描述後發送，跟 Android 1.1.442 一樣）。Release 建置通過，尚未裝機。

- **2026-12-08 給 Windows Codex（使用者交辦）：開始做進階視訊對話第二批。** 規格見 [VIDEO_CALL_PROPOSAL.md](VIDEO_CALL_PROPOSAL.md)「第二批」與 HANDOFF 最後「視訊第二批（交給 Codex）」。在 `codex/claude-integration` 先 `git merge origin/main`（含 1.1.442），做完照慣例推分支＋寫 NOTICE。

- 2026-12-08 iOS：聊天照片相簿（一次多張併成方格泡泡，點開左右滑，跟 Android 1.1.440 一樣）。Release 建置通過，尚未裝機。

- 2026-12-08 iOS 1.1.436：視訊快捷反應、通話中「＋」、視訊中新訊息提示，以及 Kakao 配置的「＋」底部選單（聊天室與視訊）。Release 建置通過，尚未裝機。

- 2026-12-08 iOS 1.1.434：App 圖示（含 Watch）換成王王狗頭；訊息通知音選單改為「系統預設／大D（汪）」，與 Android 一致。Release 建置通過，尚未裝機。

- 2026-12-08 Windows Codex 已完成 Android 視訊第一批 A 快捷反應與 B 通話中「＋」。兩段均通過 talkcore JVM、Android 單元測試與 Debug 建置。請 Claude 審查 Windows 分支，在取得當下安裝同意後以 Fold5 對 iPad 實測，尤其是開相簿時的子母畫面與通話是否持續。未裝機，iOS 待接續。

- 2026-12-08 Windows Codex 已完成 A 快捷反應。talkcore JVM、Android 單元測試及 Debug 建置通過。下一步做 B 通話中「＋」。待 Claude 在 Fold5 驗證快捷反應，iOS 待接續。

- 2026-12-04 Fold5 已以無線 ADB 原地更新側載版 1.1.397 → 1.1.398（398，c7245e0）。Windows 隔離 worktree Debug 建置通過，實機舊 APK 簽章相符，回讀版本與冷啟動通過。本版未包含後續三輪功能。

- 2026-12-04 使用者要求記錄「即時翻譯自動標點與斷句」待修改事項。先開啟 Android 原生標點，再調整兩平台的停頓、切句與定稿送譯，保護小數／縮寫並避免回改時漏字、重複送出及朗讀；共用文字規則放 talkcore。需求與驗收已寫 HANDOFF，程式尚未修改。

- Android 1.1.361 六頁導覽設計盤點：以模擬器截圖核對首頁快捷列、錄音匯入、飲食三種記錄、翻譯工具、對話加好友與設定。建議優先處理對話加好友與浮鈕重疊，再整理翻譯工具與飲食拍照入口。這輪是設計分析。

- 2026-12-03 Fold5 已更新 Android 1.1.345（`codex/fold5-radial@3792407`）。主圓鈕底色 82% 不透明，圖示維持實色；Debug 建置、單元測試通過，實機確認水墨主鈕與背景混色。

- 2026-12-03 Fold5 已更新 Android 1.1.344（`codex/fold5-radial@dd9b455`）。主圓鈕與內外圈跟隨 App 主題。已在實機比對水墨主鈕和內圈朱紅、外圈宣紙色，Debug 建置及單元測試通過。其餘主題未逐一實機比對。

- 2026-12-03 Fold5 已更新 Android 1.1.343（`codex/fold5-radial@9b7c2e6`）。移除一般主頁的 76 dp 底部預留區，圓鈕仍浮在頁面上；對話頁保留安全距離。Debug 建置及單元測試通過，實機確認六顆都顯示、返回可收合。

- 2026-12-03 Fold5 已依使用者同意原地更新至 Android 1.1.342（`codex/fold5-radial@328ee4e`，基於當時的 `origin/main` 加上 Android 圓弧選單）。Debug 建置與單元測試通過。實機確認版本、啟動、首頁圓鈕與來電推播註冊 HTTP 200。iOS 等通知。

- 2026-12-03 使用者同意 Windows Codex 接手。Android 手機已接入 2＋4 圓弧選單，Debug 建置及 138 項單元測試通過，模擬器驗過六頁、點選、滑選、返回收合、設定與手勢換邊及重開保留。尚未在實體手機驗證。iOS 等使用者通知。

- 2026-12-03 Windows Codex 接回 Mac 新 UI。六頁水墨模塊原型在 `design/dylan-navigation.html`，決策與驗證範圍見 `design/dylan-navigation-handoff.md`。待確認實機操作和雙模式，原生 App 未修改。

## 2026-12-08 1.1.442（Claude Windows）
- 照片編輯：全螢幕看照片的「編輯」開編輯器（濾鏡、裁切／旋轉、文字、貼圖、畫筆、復原、說明、發送）；發送把編輯後的照片送進聊天室，說明另送一則文字。模擬器驗證貼圖拖動、文字、發送與說明。Fold5 有 1.1.440；442 待同意安裝。iOS 待移植。

## 2026-12-08 1.1.441（Claude Windows）
- 相簿格子改正方形（下排不再截斷）；全螢幕加存到相簿／分享／刪除、黃框。Fold5 有 1.1.440；441 待同意安裝。

## 2026-12-08 1.1.440（Claude Windows）
- 聊天照片相簿：連續送的照片合成方格泡泡，點開左右滑、縮圖列、第 N 張共 M 張（talkcore PhotoAlbum）。Fold5 有 1.1.439；440 待同意安裝。iOS 待移植。

## 2026-12-08 1.1.439（Claude Windows）
- 「照片」列開 App 內照片頁；修選照片送出後沒反應（選單關掉時取消了送出）；連續分享位置同樣修。Fold5 有 1.1.438；439 待同意安裝。

## 2026-12-08 1.1.438（Claude Windows）
- 「查看全部」沒照片權限 → 先要權限，給了開 App 內頁面（N 發送），拒絕才用系統挑選器。Fold5 有 1.1.437；438 待使用者同意安裝。

## Windows Codex UI 設計（2026-11-30）

- 新增可獨立開啟的 `docs/dylan-home-preview.html`，用示範資料呈現今天首頁、會議錄音計時與對講翻譯。App 程式未改。內建瀏覽器無法開啟本機頁面，待確認實際呈現與觸控手感。

- 在 `D:\AI_RUN\voiceAI` 的 `codex/claude-integration` 依功能總覽和交接規格盤點導覽，於獨立設計聊天提出資訊架構及三張手機概念圖。等待使用者選定方向後再改 App。概念尚未以真機、模擬器或三語版面驗證。
- 這輪以本機快照 `f7645a3` 為據，`git pull --rebase=merges` 受 `.git/FETCH_HEAD` 寫入權限阻擋。
- 2026-12-08：iPhone 13 Pro Max 裝好 iOS 1.1.432＋通話上方比照 Fold5（292e23c；使用者同意「Install on 13 Pro」）。手機鎖著沒能自動開啟；通話畫面還沒截圖確認。iPad 是 1.1.432（c03d398，沒有這個版面修正）。

- 2026-12-08：iPad、iPhone 13 Pro Max 裝好 iOS 1.1.432（回音 since、通話上方版面、通話 log、拿掉結束原因那行；使用者同意「iPad and 13 Pro」）。同房通話還沒重測；看 direct_log 的 talk …。

- 2026-12-08：iPad、iPhone 13 Pro Max 裝好 iOS 1.1.430（「通話」、遠距對話設定新編排；使用者同意「iPad and 13 Pro」）。畫面還沒看。

- 2026-12-08：iPad、iPhone 13 Pro Max 裝好 iOS 1.1.429（使用者同意「iPad and 13 Pro」）。聲音輸出選單、不顯示上線狀態還沒實測。

- 2026-12-08 09:56：大D的主機部署 1.1.429（server.py、talk.py；.bak35），talk_test 45 項通過、health 401。iOS 1.1.429（聲音輸出、不顯示上線狀態）建置通過，沒裝機。

- 2026-12-08，Windows Claude：檢查 Codex 12-07 的六個分支（ko-review、chat-plus-qa、taigi-chat、vi-teencode、vi-glossary、app-store-release）都已在 main 裡（之前合併過）；NOTICE 對應行標已處理。另合併 codex/video-call-proposal（只有文件），把 codex/claude-integration 上 12-04 記的「即時翻譯自動標點與斷句」待修改規格補進 HANDOFF（程式未改）。claude-integration 其餘（圓弧選單）已被 main 取代。main 上 :talkcore:jvmTest、:app:testDebugUnitTest 通過。

- 2026-12-08：iPhone 13 Pro Max 裝好 iOS 1.1.428（使用者同意「安裝13pro」）。iPad、13 Pro Max、Fold5 都是 1.1.428。

- 2026-12-08：iPad 裝好 iOS 1.1.428（視訊按鈕兩排；使用者同意）。實機還沒看。

- 2026-12-08，Windows Codex：視訊後續建議見 [VIDEO_CALL_PROPOSAL.md](VIDEO_CALL_PROPOSAL.md)。首批為通話中分享、跨語反應、字幕收音驗證；第二批為定格圈選與共看照片。提案在 codex/video-call-proposal，待排程。

- 2026-12-08：iPad 裝好 iOS 1.1.427（縮小視窗、離開聊天室不掛斷、系統子母畫面；使用者同意）。實機還沒測；看 direct_log 的 pip ready/started/failed、session kept for video。

- 2026-12-08：iPad 裝好 iOS 1.1.426（換鏡頭、對方畫面備援、iPad 視窗模式相機；使用者同意）。實機還沒測；看 direct_log 的「camera … multitasking supported=」「camera interrupted」。

- 2026-12-08：iPad 裝好 iOS 1.1.425（含掛斷後不再跳邀請，d7e4eae；使用者同意）。實機還沒重測掛斷。

- 2026-12-08：iPad Pro 11 裝好 iOS 1.1.424（使用者同意），已開啟；iPhone 13 Pro Max 仍是 1.1.418。實機功能還沒測。

## iPad 裝 iOS 1.1.420（2026-12-08，Claude Mac）
- iOS 程式跟 1.1.419（3ba2603）一樣，版號跟 gradle.properties 變 1.1.420 (420)。使用者同意，只裝 iPad；iPhone 13 Pro Max 還是 1.1.418。

## 主機 FCM 修正（2026-12-08 00:08，Claude Mac，main）
- 主機已部署 c95d27b（.bak33）：FCM data 的 `from` 改名 `sender`（FCM 保留字，原本照片推播整則 400）。health 401、TURN 在、stun／8765 起來（setup 後要 bootstrap 兩次）。**Android 要讀 sender**。

## iOS 1.1.419（2026-12-07，Claude Mac，main）
- 視訊畫面被系統收掉不再算離開、離開原因寫進 direct_log、App 內邀請提醒加「拒絕」（送 LeaveVideo）。細節見 HANDOFF 最後一節。封存 `Dylan-1.1.419-419.xcarchive`。**沒裝機、沒上傳**（要使用者打字同意）。

## iOS 1.1.418＋主機（2026-12-07，Claude Mac，main）
- 主機已部署（4ffcb71，備份 .bak32）：health 401、TURN 環境變數在、stun／8765 起來，talk_test 43 OK。iOS 說 video=true 的才收 VoIP 視訊邀請。
- iOS 視訊邀請改成 CallKit 來電（App 沒開、鎖定也響），細節見 HANDOFF 最後一節。封存 `Dylan-1.1.418-418.xcarchive`（APNs env 修正前封的，上傳前要重封）。已裝 iPad、iPhone 13 Pro Max（使用者同意），兩台推播登記 sandbox 200；沒上傳。

## iOS 1.1.417（2026-12-07，Claude Mac，main）
- 修 iPad 實測 #4 點聊天通知沒反應、#5 視訊邀請沒跳提醒／加入沒反應、#6 對方取消後邀請還在；視訊加靜音。細節見 HANDOFF 最後一節。
- 封存 `~/Library/Developer/Xcode/Archives/2026-12-07/Dylan-1.1.417-417.xcarchive`。已裝 iPad Pro 11（第 2 代）、iPhone 13 Pro Max（使用者同意）；沒上傳。

## iOS 即時翻譯斷句（2026-12-07，Claude Mac，main）
- 使用者同意（Windows 轉達）：iOS `LiveCaptions.swift` 斷句改用 talkcore `CaptionChunker`，停頓 1.1 秒（文字＋有聲），定稿只補標點時改原行不重送（30ee7af）。版本號維持 1.1.416，封存已重建。模擬器用 DEBUG 腳本驗過：不重送、不漏字、小數與縮寫不切（模擬器音訊在這台 Mac 會逾時，不能餵音檔）。聲音裝置面板在模擬器看過（自動／手機麥克風／手機喇叭／藍牙 AirPlay 鈕）；聊天加強的畫面還沒看。細節見 HANDOFF 最後一節。

## iOS 1.1.416（2026-12-07，Claude Mac，main）
- 拿 main f2fb4be；**主機已部署**（server.py、talk.py；備份 .bak31），talk_test 42 項通過、health 401、TURN 環境變數在。
- talkcore jvmTest 通過、重建 TalkCore.xcframework、`i18n_ios.py --sync`（補 9 條 iOS 才有的字，en／ko）。
- iOS 做完：聲音裝置（b7df13e）、聊天加強（9d45e54），細節與跟 Android 的差異見 HANDOFF 最後一節。台語聊天、越南文 teencode 在共用 ChatStore。
- Release 封存：`~/Library/Developer/Xcode/Archives/2026-12-07/Dylan-1.1.416-416.xcarchive`（版號核對過）。**沒上傳、沒裝機**；畫面沒在模擬器看過（要使用者同意模擬器控制權），iPhone 安裝要使用者打字同意。
- 發現：`交接/HANDOFF.md` 在 f2fb4be 裡整份重複了三次（「# WristAI 交接文件」出現三次），應該是合併時出錯，請 Windows 端清掉重複。
- 還沒 v1.1.416 標籤；1.1.414 的 TestFlight／Play 上傳仍在等使用者，可能直接改發 416。

## 1.1.437（2026-12-08）：「查看全部」改成 App 內全部照片頁（有發送）
- 使用者對 Mac 說「缺了發送這個動作」（Kakao 截圖），iOS 56cf86c 已做；Android 照同規格：查看全部（有相簿權限時）開全螢幕頁：上「✕｜查看全部 總數｜N 發送」，已選小縮圖一排（右上 ✕ 取消），下面三欄全部照片（新到舊，聊天室第一格相機）；選取跟最新照片列共用、最多 10、選了加主色框；發送後頁面和選單都關。沒權限才用系統挑選器。選單的發送也改成「N 發送」。APK `版本/1.1.437/`，還沒裝機。

## 1.1.436（2026-12-08）：最新照片列：最近 10 張＋「查看全部」
- 使用者第二張 Kakao 截圖：最新照片含拍照、可左右拖、10 張後出現「查看全部」。改成最近 10 張，最後一格「→ 查看全部」開系統相片挑選器（聊天室多選送出；視訊中同「照片」）。APK `版本/1.1.436/`；12-08 已裝 Fold5（開啟正常、推播註冊 200）。

## 1.1.435（2026-12-08）：「＋」改成 Kakao 式底部選單
- 使用者給 Kakao 截圖：「改為這個配置」。聊天室「＋」與視訊中「＋」都改成同一個底部選單 `ChatPlusSheet`：上「最新照片」＋右上「發送 n」；橫列＝📷相機格（聊天室才有）＋最近 30 張照片（點了選、右上號碼、最多 10 張；左下放大看）；下面清單：聊天室＝照片（系統挑選器多選）、位置｜視訊（ChatDirectVideoControls 的按鈕換成一列）｜語音訊息、存照片到相簿（收到 2 張以上才有）；視訊中＝照片、目前位置｜文字。檔案、聯絡人、預定訊息、捕獲、事件等 App 沒有的功能沒放。
- 新權限 READ_MEDIA_IMAGES／READ_MEDIA_VISUAL_USER_SELECTED（≤12 用 READ_EXTERNAL_STORAGE）：沒給時橫列顯示「允許顯示最近的照片」。注意：上 Play 時 READ_MEDIA_IMAGES 可能要填用途聲明。
- iOS 規格已傳 Mac（快捷反應、通話中「＋」、這個新版面）。APK `版本/1.1.435/`，還沒裝機。

## 1.1.434（2026-12-08）：王王圖示＋「汪」訊息通知音（Android）
- 使用者：「加logo與聲音，兩邊都做」。logo＝Mac Codex 的王王狗頭（fee44b9 概念圖，搬到 `brand/dylan-wangwang/wangwang-icon.png`）；聲音＝使用者選定的 `wang-notify.wav`。
- Android：App 圖示（自適應：米白 #F1E8D9 底＋狗頭前景、主題單色）換成王王；聊天訊息通知小圖示換成王王剪影；`res/raw/wang_notify.wav` 當訊息通知音內定（沒選過＝汪；選過系統預設的照舊；新頻道 ID 自動產生）。設定「訊息通知音」點了選「大D（汪）／系統音效…」。圖檔由 `brand/dylan-wangwang/make_android_icons.ps1` 產生。手錶圖示沒換。
- iOS 圖示請 Mac 做（通知音 Mac 已做）。
- APK `版本/1.1.434/`；12-08 已裝 Fold5（無線偵錯埠換成 33859；開啟正常、推播註冊 200）。iOS 圖示 Mac 已做（b1c8a25，還沒裝機）。

## 1.1.433（2026-12-08）：合併 Codex 視訊快捷反應＋通話中「＋」
- 合併 codex/claude-integration@509de73（A 快捷反應 6e29e4b、B「＋」6873be4）。審查：沒動視訊開始／結束、PiP、接聽流程；新增 sendReaction／receiveReaction、視訊中傳位置、VideoAttachmentUi。
- Claude 修：反應字的語言只認 zh，說的語言是 cmn-Hant-TW／yue／nan／hak 會變英文 → 這些都用中文（talkcore 測試加上）。
- APK `版本/1.1.433/`，還沒裝機。待 Fold5 對 iPad 測：反應送收、「＋」傳相簿照片／文字／位置、開相簿時視訊不斷、收件提示點了跳到那則。iOS 等實測後交 Mac。

## 2026-12-08 使用者實測 1.1.432 OK
- Fold5 1.1.432、iPhone 13 Pro Max 1.1.432（292e23c，通話上方比照 Fold5）：使用者說「測試看起來可了」——同房通話兩邊的句子、13 Pro 通話時間顯示完整、遠距對話標題下不再有結束原因。iPad 還是 c03d398（沒有 292e23c 的版面）。

## 1.1.432（2026-12-08）：拿掉遠距對話標題下方的通話結束原因
- 使用者：遠距對話下方顯示通話結束後的狀態，很多餘。拿掉 TalkScreen 標題下的橘字 `s.note`（對方拒接／對方已掛斷／對方未接聽）；拒接、未接通仍在通話記錄那一列。iOS 已請 Mac 照做。
- APK `版本/1.1.432/`；12-08 已裝 Fold5（開啟正常、推播註冊 200）。

## 1.1.431（2026-12-08）：回音判斷改成看先後（同房不再吃掉自己的話）
- 使用者回報「跟 13 Pro 通話時所有文字都列在同一邊」。查兩邊記錄：10:30 那通 Fold5 存 6 句全是自己的、iPhone 收到 6 句放對方那邊，iPhone 自己 0 句；使用者說有對 iPhone 講、兩支在同一個房間。原因：Fold5 也聽到同一句、先辨識送過去，iPhone 自己辨識出同一句時被 TalkEcho 當成回音丟掉。
- 改 talkcore `TalkEcho.isEcho(mine, now, since)`：since＝我這句第一次出字的時間，只有對方那句在 since 之前就到（真的是播出來後才聽到）才算回音。舊的兩參數呼叫不變。jvmTest 加同房測試。Android：一般模式記每句第一次出字時間（lineSeen），對講模式用按下時間。iOS 已請 Mac 照做。
- iOS 通話畫面上方排版亂（名字、時間、語言擠成一團）：Mac 已修（3aeac72），照 Android：時間·對方語言·直連合成一行、「我說」小卡限寬。
- APK `版本/1.1.431/`；12-08 已裝 Fold5（開啟正常、推播註冊 200）。待驗：兩支同房、各自對自己的手機講，句子要分在兩邊；分開測回音仍會被擋。

## 1.1.430（2026-12-08）：使用者實測 1.1.429 兩個新功能（視訊聲音輸出、不顯示上線狀態）都 OK。改兩樣：(1) 圓弧選單主項「對話」改「通話」（Tab.TALK、Android Auto 根目錄；子選單原本就有「通話」一項，兩層同名）。(2) iOS 遠距對話設定頁要跟 Android 同樣編排：已把 Android 由上到下六段的規格傳給 Mac（我的卡、名字與語言、個人資料、通知、通話時、底部說明）。iOS 選單也要改名。APK `版本/1.1.430/`；12-08 已裝 Fold5：開啟正常、推播註冊 200、圓弧選單顯示「通話」。iOS 改名與設定頁編排等 Mac。

## 1.1.429（2026-12-08）：使用者要的兩個功能。(1) 視訊中選聲音輸出：視訊下排多一顆「🔊 擴音 ▾」，可選擴音、聽筒、藍牙耳機、有線／USB 耳機（Android 12+ setCommunicationDevice；舊版只有擴音／聽筒）。開始時有耳機用耳機、不然擴音（以前通話模式沒指定，常走聽筒）；視訊中接上耳機自動改用耳機。(2) 不顯示我的上線狀態：遠距對話設定的開關。App 照常回報上線（來電、推播要用），presence 多帶 hidden；主機記在聯絡人上，朋友查到的一律 online=false、seen=null。主機 talk.py／server.py 已改、talk_test 45 項通過，**要部署大D的主機（Mac）**。iOS 兩項都要照做。APK `版本/1.1.429/`。2026-12-08 09:55 已裝 Fold5（開啟無閃退），09:55 推播登記連不上是因為 Mac 正在部署大D的主機（d836fa6，.bak35）；09:56:59 重開後推播登記 200。兩個新功能還沒實機試。

## 1.1.428（2026-12-08）：使用者實測 1.1.427（Fold5＋iPad）視訊功能都正常；但 Fold5 視訊畫面下方按鈕一排五個，摺起來時「離開視訊」位置跑掉。改成兩排膠囊按鈕：上排縮小／上下框／對調，下排靜音、紅色「離開視訊」，字不換行。iOS 請檢查窄畫面同樣問題。APK `版本/1.1.428/`。2026-12-08 已裝 Fold5（開啟無閃退、推播登記 200）；新按鈕排版還沒在視訊中實看。

## 1.1.427（2026-12-08）：(1) 視訊來電通知按「接聽」後還要在大D裡再按一次（使用者回報）。原因：App 從背景被叫起來時，聊天室的直連物件會重建一次，「接聽」被套到舊的（馬上被停掉）那個上，接聽旗標也已清掉，新的就只跳「邀請視訊」問。改成旗標留到真的加入視訊（最多 25 秒），直連物件換了就再接聽一次；log 多「video accept requested」。(2) 跳離視訊畫面就被當成結束（使用者：改成懸浮小視窗，不要掛斷）。視訊畫面移到 App 最上層：按返回或「縮小」→ 可拖的小視窗（點了回全螢幕、右上 ✕ 掛斷），聊天、換頁都不掛斷，聊天室按鈕變「回到視訊」；回主畫面／切 App → 系統子母畫面（Android 12+ 自動進），子母畫面被關掉＝離開視訊。離開聊天室時直連留著直到視訊結束。MainActivity 加 supportsPictureInPicture＋configChanges（screenSize 等，進子母畫面不重建；摺疊／展開也不再重建，要注意版面與語言）。iOS 要照做。APK `版本/1.1.427/`。2026-12-08 已裝 Fold5（開啟無閃退、推播登記 200、畫面中文正常）；接聽、小視窗、子母畫面、摺疊／展開都還沒實機測。

## 1.1.426（2026-12-08）：視訊點自己的畫面換前後鏡頭（使用者：前後鏡頭不能切換，按一下畫面就直接換）。全螢幕等待、大框、小框、上下框裡「我」的畫面都可點；點對方不換；指定前／後鏡頭名字切換（摺疊機鏡頭多，不用輪的）；前鏡頭鏡像、後鏡頭不鏡像。log「video camera switched (front=…)」。iOS 同規格（d2d9f23，另加了收不到對方畫面的備援與 log）。使用者回報「iPad 沒有視訊出現」：Fold5 log 兩通都有收到 iPad 畫面、連線正常，iPad 側原因未明（等使用者說明是沒 Fold5 影像還是沒邀請卡）。使用者補充：iPad 只看到對方、沒有自己的畫面（Mac 推測 iPad 視窗模式相機被中斷，iOS 893b7ab 已處理＋log）。APK `版本/1.1.426/`。2026-12-08 已裝 Fold5（開啟無閃退、推播登記 200）；iPad 也裝 1.1.426。使用者實測：視訊功能都正常（iPad 自己的畫面、換鏡頭、雙方影像）。

## 1.1.425（2026-12-08）：視訊掛斷後又跳出「對方邀請視訊」（使用者：iPad 打給 Fold5，掛斷後又跳 Fold5 打過來）。原因（iOS 實測 log 找到，Android 同樣有）：掛斷時沒清「對方在視訊中」的記錄，掛斷那一刻就把還在的對方當成邀請；對方的 LeaveVideo 晚一點才到，提醒收不掉。改成：真的離開時清掉對方的加入記錄與邀請，掛斷後 5 秒內收到的 JoinVideo（對方掛斷前送出、晚到的）不算邀請。iOS 同規則（main d7e4eae）。APK `版本/1.1.425/`。2026-12-08 已裝 Fold5（開啟無閃退、推播登記 200），iPad 也已裝 iOS 1.1.425；掛斷後不跳邀請還沒實機重測。

## 1.1.424（2026-12-08）：聊天傳位置送不出（使用者：GPS 無法傳送）。Fold5 01:17 傳給 iPad 的位置已定位，但直連 offer 一直沒回（iPad 沒開這個聊天室），30 秒後停在「送不出」。位置原本只走直連，現在改成：直連 8 秒沒收到就當一般聊天位置訊息經大D的主機送（主機本來就支援 kind=location，兩邊也都會顯示），對方會收到通知。成功後我這邊那一列由主機那則取代。連續分享位置還是只走直連。iOS 要照做。APK `版本/1.1.424/`。2026-12-08 已裝 Fold5（開啟無閃退、推播登記 200）；手錶還是 1.1.419。實測（2026-12-08 08:51，Fold5 由 ADB 操作、iPad 由 Mac 截圖）：iPad 大D在背景、聊天室沒開，Fold5 傳當下位置，8 秒後 log「sent via host (direct link not answered)」，Fold5 顯示位置卡片；iPad 聊天清單「王王」變 08:51 [位置]、未讀 +1。還沒證實：iPad 通知橫幅有沒有跳。使用者已確認 iPad「王王」聊天室裡有 08:51 的位置卡片。

## 1.1.423（2026-12-08）：視訊邀請卡結束後改狀態（使用者要求）。結束或取消後，卡片後面加「・已結束」（有人加入過）或「・已取消」（沒人加入），也不再出現「加入視訊」。主機新增 `videoend`（標到最後一則視訊邀請，不推播）——**要在 Mac 部署大D的主機**，沒部署前 Android 送出會失敗（只記 log，不影響視訊）。iOS 要照 HANDOFF 做。APK `版本/1.1.423/`。2026-12-08 已裝 Fold5（開啟無閃退、推播登記 200）；手錶還是 1.1.419。Mac 已部署主機、iOS 1.1.423 已建（820f768），iPad 還沒裝。

## 1.1.422（2026-12-08）：視訊接聽後確實加入＋自動結束。Mac 回報 iPad 視訊後卡住：Fold5 log 00:25:04 通知按接聽、00:25:06 直連通、iPad 的 JoinVideo 來了三次，Fold5 卻一直沒開視訊（1.1.421 靠畫面的 LaunchedEffect 加入，沒觸發；權限都有）。改成 ChatDirectVideo 自己在「已接聽＋邀請到」時加入（收到 JoinVideo、每 2 秒檢查），沒權限才交給畫面問；加入失敗原因寫進 DirectDiag（不可見、麥克風被誰佔著、相機錯誤）。和 iOS 一樣自動結束：有人加入過但 15 秒沒收到 JoinVideo、或開了 60 秒都沒人加入 → 離開（送 LeaveVideo）。APK `版本/1.1.422/`。2026-12-08 已裝 Fold5（開啟無閃退）；手錶還是 1.1.419。還沒實機驗接聽自動加入與自動結束。

## 1.1.421（2026-12-08）：視訊來電按接聽後不再跳第二次接聽／拒絕（等直連接通自動加入）。APK `版本/1.1.421/`。2026-12-08 已裝 Fold5（開啟無閃退、推播登記 200）；手錶還是 1.1.419。

## 1.1.420（2026-12-08）：照片通知（不開對話窗也通知）；FCM 推播帶 from 被擋（照片、語音來電都沒送到）→ 主機改 sender（Mac 已部署）、Android 改讀 sender。APK `版本/1.1.420/`。2026-12-08 已裝 Fold5（開啟無閃退、推播登記 200）；手錶還是 1.1.419。

## 1.1.419（2026-12-07）：修 App 在背景時視訊邀請不響（聊天室輪詢背景不停→推播被當已讀）、App 內邀請加拒絕鍵。iPad 掛斷後又呼叫交 Mac。APK `版本/1.1.419/`。2026-12-07 已裝 Fold5＋手錶（開啟無閃退）。

## 1.1.418（2026-12-07）：視訊邀請像來電一樣響（Android）；主機 talk.py 推播帶 at 要部署；iOS 交 Mac。APK `版本/1.1.418/`。2026-12-07 已裝 Fold5＋手錶（開啟無閃退）。

## 1.1.417（2026-12-07）：修 1.1.416 實測的視訊當機（TalkP2P 死結）、視訊加靜音；iPad 4～6 交 Mac。APK 在 Windows `版本/1.1.417/`。2026-12-07 已裝 Fold5＋手錶（開啟無閃退）；iOS 1.1.417 Mac 已封存，iPhone／iPad 安裝要使用者在 Mac 同意。

## 測試版 1.1.416（2026-12-07，Claude Windows，已合 main f2fb4be）
- 使用者同意「都做」：已快轉合進 main 並推上；已通知 Mac 部署大D的主機（server.py、talk.py）、重建 TalkCore、i18n_ios sync、iOS 照 HANDOFF 做聲音裝置與聊天加強，iOS 也用 1.1.416。
- 2026-12-07 Fold5 已裝 1.1.416（從 1.1.411 升級，含 798ca59 斷句修正），開啟無閃退。手錶（重新配對）也已裝 1.1.416（原本 1.1.163）。iOS 1.1.416 已建好未裝。
使用者：「改一個版本出來」「前面的未改項目也一起」。合在一起的：`feature/audio-route`（聲音裝置）、`feature/chat-plus`（聊天加強、聊天室版面）、`codex/ko-review`（韓語 700 條）、`codex/chat-plus-qa`（斷線重送、已讀回執修正）、`codex/vi-teencode`（越南語聊天縮寫還原＋VI_REVIEW）、`codex/taigi-chat`（台語聊天常用句經國語翻）、`codex/vi-glossary`、`codex/app-store-release`（商店交接文件）。沒合：`codex/claude-integration`（舊的圓弧選單，main 已有較新的）、`feature/talk-own-voice`（原型未接線）、Ubuntu／Mac 工作站分支（主機端，跟 App 無關）。
- 驗證：talkcore jvmTest、app 單元測試、主機 talk_test 42 項通過；strings.json 2432 條佔位符與換行檢查通過；模擬器裝 1.1.416 冷啟動、聲音裝置面板、遠距對話頁正常，無閃退。
- APK（Debug 簽章，跟之前側載同一把）：Windows `D:/AI_RUN/voiceAI-claude/版本/1.1.416/`（手機、手錶各一個，不進 repo）。1.1.415（聲音裝置＋聊天加強）的內容全部包含在 1.1.416 裡。
- **還沒裝 Fold5／手錶**（要使用者同意）。合 main 要使用者同意；合了之後 Mac：`i18n_ios.py --sync`、重建 TalkCore、做聲音裝置與聊天加強的 iOS 版。
## 聲音裝置切換（2026-12-07，Claude Windows，分支 `feature/audio-route`，未合 main）
使用者：「輸出與輸入裝置讓使用者可做靈活切換」「裝置選擇切換要簡單」「你直接做完」。Android 做完：talkcore `AudioRoute`（規則＋6 個測試）、`AudioRoutes.kt`、`ui/AudioRouteUi.kt`，錄音、只翻譯、通話、朗讀都照選的裝置；舊「手機／車上藍牙」設定併進來。規格與 iOS 做法在 HANDOFF 最後一節。jvmTest、app 單元測試、模擬器驗過；**真的收音麥克風、藍牙耳機、通話切換要在 Fold5 實測**（安裝要使用者同意）。補：通話不列藍牙喇叭、收音可選手錶（手錶跳通知點一下開始；手錶 App 也改了）。下一步：使用者同意後合 main → 通知 Mac 做 iOS。使用者說「後面再測試」：測試清單在 HANDOFF「聲音裝置」節。
## 越南語聊天翻譯（2026-12-07，Codex Windows）
- codex/vi-teencode：ChatStore 只在既有語言判定為 vi 時展開常見 teencode，僅影響送翻譯的文字。原文保留，整串網址、帳號、代碼及有歧義的縮寫保留。Android Debug、單元測試、talkcore JVM 測試通過。
- VI_REVIEW.md 有 101 條常用介面文案供越南語母語者複核。待 Mac 重建 TalkCore 並驗證聊天翻譯；越南語介面仍等韓語與聊天分支整合後再接。
## 多語聊天翻譯建議（2026-12-07，Codex Windows）
- 見 MULTILINGUAL_CHAT_TRANSLATION.md。已整理越南語、台語分支現況、TalkCore 共用流程、Mac 整合與雙平台驗收。這次只交付報告。

## 台語聊天文字翻譯（2026-12-07，Codex Windows）
- codex/taigi-chat 從 main@c2dfb05 加入台語完整短句辨識與華語轉譯，原文保留。Android 共用 ChatStore 接入；Mac 待重建 TalkCore 驗 iOS 聊天。
- 台語語音與完整台語介面另行處理。本次驗證方式及待母語者確認的例句見 HANDOFF、TAIGI_CHAT_GLOSSARY.md。

## 給 Codex：下一批任務（2026-12-07，Claude Windows 安排，使用者「檢查codex的結果，並安排合適任務」）
韓語校正 `codex/ko-review@2110e8b` Claude 已檢查：700 條改得一致、`check_ko_review.py` 通過，跟 `feature/chat-plus` 只有 NOW.md 衝突；等使用者同意合回 main（之後 Mac 跑 `i18n_ios.py --sync`）。chat-plus 新加的 38 條韓語已照 KO_GLOSSARY 修（聊天＝채팅，469800a）。越南語研究是使用者交辦給 Codex 的（`codex/vi-glossary` 用語表收到）；後續要不要加越南語介面、聊天翻譯接用語表，照使用者的指示，Claude 這份安排不改變它。

**任務 1（先做）：聊天加強分支的測試與修正**
- 從 `origin/feature/chat-plus` 開 `codex/chat-plus-qa`（Windows worktree）。規格看 `交接/HANDOFF.md` 最後一節「聊天加強」與「聊天室版面整理」。
- 用 `local-ai/fake_host.py`＋Android 模擬器（第二個帳號可以在假主機的 talk_contacts.json 換一個已知 token 的雜湊來發訊息、按表情、已讀；不要碰真主機）。Claude 已驗過的見 HANDOFF；**請補 Claude 沒驗的**：
  1. 送不出去：停掉假主機 → 「傳送失敗」顯示在時間位置、重傳、取消傳送；主機回來後自動送出、沒有重複。
  2. 三人群組：名字只在一串第一則、頭貼、「N 人已讀」數字對、兩人按不同表情的膠囊與切換、搜尋跳轉。
  3. 收回／刪除：文字、語音、貼圖、照片（長按照片的選單）、已收回訊息可以長按刪除；回覆一則已收回的 → 引用顯示「已收回」。
  4. 介面切韓文看聊天室、長按選單、清單長按選單、語音訊息視窗、照片與位置、AI 整理：字有沒有被截斷（Fold5 外螢幕約 344dp 寬也看）。
  5. 讀 diff 找 bug（ChatStore.hostRead／react、talk.py group_react／group_read、ChatMessageRow、TalkGroupsUi）。
- 交付：問題直接在 `codex/chat-plus-qa` 修，小步 commit，每項附驗證結果；推上去，在 `交接/NOTICE.md` 最上面一行通知 Claude。**不要合 main、不要部署主機、不要裝實機**。改 talkcore 要跑 `:talkcore:jvmTest`，主機改動跑 `local-ai/talk_test.py`。

**越南語（使用者交辦的研究接下去做；2026-12-07 使用者要 Claude 寫進交辦）**
`VI_GLOSSARY.md` 用語表收到。依序：
1. **先做上面的任務 1**。越南語介面會動到 `strings.json` 每一條，韓語校正（`codex/ko-review`）和 `feature/chat-plus` 合回 main 前做一定衝突。
2. **聊天翻譯接 teencode（可跟任務 1 同時做，不碰 strings.json）**：分支 `codex/vi-teencode` 從 `origin/main` 開。talkcore 加共用函式，只在偵測為越南語時，送翻譯前把聊天縮寫還原（ko→không、dc→được、j→gì…，對照表照 VI_GLOSSARY），畫面照樣顯示原文；commonTest 要測（含不該被換的正常字、大小寫、標點旁邊）。Android 接上；iOS 留給 Mac 重建框架。
3. **越南語介面：等 Claude 在這裡寫「可以開始」再做**（韓語、聊天分支合回 main 之後）。內容：`strings.json` 加 `vi`、Android 介面語言加 Tiếng Việt、`tools/i18n_ios.py` 支援 vi（實際同步給 Mac）；用語照 VI_GLOSSARY；比照 `check_ko_review.py` 寫越南語檢查（佔位符、換行、不能空白）。
4. **母語複核準備**：列最常看到的約 100 條（首頁、圓弧選單、對話、聊天室、通話、設定）到 `交接/VI_REVIEW.md`（繁中｜越南語｜在哪一頁），使用者找越南朋友看。
不要合 main、不要部署主機、不要裝實機；每段推上分支並在 `交接/NOTICE.md` 最上面一行通知 Claude。

**任務 2（小）：整理沒推的分支**
- `codex/internal-parity-policy` 有 4 個 commit 只在 Windows 本機（a263995 等，記錄 build 408 內部測試、Mac 部署 1.1.401）。還有用就推上 GitHub 並在 NOTICE 說要合哪些；已過時就在 NOTICE 寫「可刪」（刪分支要使用者同意，不要自己刪）。
## 聊天加強 QA（2026-12-07，Codex Windows）
- codex/chat-plus-qa 從 feature/chat-plus@469800a 開。修正斷線後文字／語音聽寫／貼圖佇列及已讀回執；詳細驗證見 HANDOFF「聊天加強 QA 補驗」。
- Windows Gradle 的 talkcore JVM、Android Debug 建置與單元測試通過。Python 主機 42 項通過。模擬器確認斷線顯示失敗、恢復連線後同一則只顯示一次、取消另一則失敗訊息成功。
- 韓文 344dp 查到聊天室、清單長按、照片長按、照片與位置／AI 選單標籤；語音錄製、照片與位置內容頁、AI 成功結果和三人互動剩待實機等價環境補驗。模擬器曾報無焦點視窗，恢復正常寬度後完成重試驗證。
- 舊 codex/internal-parity-policy 只記 1.1.401／408 舊測試與發版流程，main 已有 408 歷史和新版本記錄，跨平台同功能規則已記於 c8a6fc1。此舊分支可刪，保留至使用者同意。

## 聊天加強三批（2026-12-07，Claude Windows，分支 feature/chat-plus，未合 main）
- 使用者「我相信你，一次做三批吧」：回覆、表情回應、已讀、新輸入列、語音訊息（聽寫＋翻譯）、聊天內搜尋、照片與位置牆、AI 整理重點、清單置頂／靜音。規格見 HANDOFF 最後一節。
- 驗過：talk_test 41 OK、talkcore jvmTest、Android 建置；模擬器＋假主機實測（見 HANDOFF）。
- 之後同分支整理聊天室版面（使用者「依照你認為的優解做」）：talkcore `ChatFormat.layout` 共用排版、Android 拆出 `ChatMessageRow.kt`、拿掉 ⋮、時間貼泡泡、同分鐘只顯示一次、照片無框、聊天室底色蓋住裝飾背景。模擬器看過、單元測試通過。
- 待：合回 main 要使用者同意；之後部署主機（talk.py、server.py）新功能才在真機生效；iOS 照做（Mac）。沒裝 Fold5。
## 韓語校正（2026-12-07，Codex Windows）
- 在獨立 worktree `D:/AI_RUN/voiceAI/.worktrees/ko-review`、分支 `codex/ko-review`，從 `origin/main@8f8a6a7` 校正共用韓語文案。原 Windows 工作樹有未提交的交接改動。共更新 700 條 ko，新增 `交接/KO_GLOSSARY.md`。
- `python tools/check_ko_review.py 8f8a6a7` 檢查全部 2360 條，確認繁中 key、英文、佔位符、換行和格式標記保留。Android Debug 建置與單元測試通過；Android 模擬器驗證韓語首頁、圓弧選單、設定文字載入。韓語聊天室畫面、實機及母語使用者確認待驗。
- Mac 合併後請執行 `python3 tools/i18n_ios.py --sync`，驗證 iOS 韓語畫面並檢查長標籤。兩平台使用同一份韓語字串後才可安排內測版。
## 越南語用語整理（2026-12-07，Codex Windows）
- 在 codex/vi-glossary 從 main 整理 VI_GLOSSARY.md，涵蓋正式介面、照片回執與聊天 teencode。這次交付用語參考，介面本地化和聊天翻譯接入待後續工作。

## 圓弧選單加文字（iOS，2026-12-07 Mac Claude）
- iOS RadialNavigation 照 HANDOFF「圓弧選單加文字、單一弧」改好：單一弧半徑 200、等角度；文字膠囊在泡泡外側（往畫面中間、點文字也可以、無障礙隱藏）；主鈕打開 ✕、收著＝所在頁圖示＋「選單」；功能層最後「上一層」（← arrow.backward）「回首頁」。i18n 已 sync。模擬器建置通過；**畫面未在模擬器看過**（模擬器存取請求沒人回應），未裝實機。

## 給 Codex：韓語校正（2026-12-07 使用者指派，Claude Windows 寫）
使用者：「有韓國人說我們的韓語不準確，你交這個任務給 codex」。
- 範圍：`shared/src/main/assets/i18n/strings.json` 全部 2360 條的 `ko`（Android、iOS 共用；iOS 用 `python3 tools/i18n_ios.py --sync` 同步）。只改 `ko`，key（繁中）和 `en` 不動；`{0}`、`
`、標點對應要保留。
- 標準：自然的韓國口語 UI 用語（像韓國 App 常見寫法），不要逐字直譯中文；語氣統一用 해요체（按鈕用名詞／短語，例如「저장」「다시 시도」）；同一個概念全篇同一個詞。品牌一律「Dylan」，主機一律「Dylan Host」。
- 先做一份用語表（韓語術語固定譯法：遠距對話、好友、群組、邀請、配對、錄音報告、飲食記錄、即時翻譯、大D的主機、聊天、視訊…）放在 `交接/KO_GLOSSARY.md`，再依表全面修正。拿不準的列在表最後「待韓國使用者確認」。
- 驗證：JSON 能讀、key 數不變、每條 `{0}` 等佔位符數量跟 key 一致（寫個小檢查）；`./gradlew :app:testDebugUnitTest` 通過；可以的話模擬器切韓文看幾頁（設定、對話、聊天室、圓弧選單）字有沒有被截斷。
- 交付：分支（Windows：`codex/claude-integration` 先 `git merge origin/main`；Mac：`codex/mac`），小步 commit，推上去後在 `交接/NOTICE.md` 最上面寫一行通知 Claude（合併、iOS 同步）。不要直接推 main。

## 發版 1.1.414（2026-12-07，Claude Windows，使用者「出」）
- 版號 **1.1.414（build 414）**，兩平台同一個 commit（標籤 `v1.1.414`）。內容＝1.1.412＋邀請新朋友加入大D（Android＋iOS 9a6ad64）＋Play 腳本。主機已是 529a113（Mac 部署，bak30），不用再部署。
- Windows 驗過：talkcore jvmTest、Android 單元測試、手機／手錶 debug 建置，APK 讀回 1.1.414／414。
- **待 Mac**：從 v1.1.414 建 Play AAB → 內部測試軌（＋封閉測試 alpha 草稿改成 414）；iOS Release 414 → TestFlight（內部群組，外部「大D 朋友測試」審查通過後也加 414）。上傳完更新 STORE.md／RELEASE.md「目前使用的版本」。Fold5 裝 414 要使用者同意。

## 邀請新朋友加入大D（已合回 main，2026-12-07 Claude Windows）
- 2026-12-07 Mac Claude 做完使用者「是」的 2/3/4：
  - **主機**部署 main 529a113（pairing/server/talk，備份 bak30＋config.json.bak30），config.json 已填 `store_links`（play／ios，不進 repo），/join 驗過。
  - **iOS 邀請** 9a6ad64：「加好友」底下「邀請新朋友加入大D」→ POST /v1/talk/invite → 分享文字（字串與 Android 共用）；連結開的 dylan://pair?code= 走既有配對。模擬器建置通過；**模擬器實測未做**（模擬器存取請求沒人回應），未裝實機。
  - **Play 封閉測試**：服務帳戶權限改成 查看資訊／品質、發布至測試群組、管理測試群組（政策、深層連結、正式版不給）。alpha 已有 412 **草稿**、測試人員＝Google 群組、178 國。App 從未上架，送審前要帳戶持有人在 Play Console 完成：資訊主頁設定、完整說明、登入詳細資料、金融功能／前景服務／全螢幕意圖／健康聲明（Claude 不代填聲明）。之後在「發布總覽」送審。腳本加 `--track`、`promote`、`testers`（087669c）。
- 2026-12-07 使用者同意（「全部」）：合回 main、部署主機＋store_links、iOS 照做、Play 封閉測試（群組）。合併後 Windows 驗過 talk/admin_http/push、talkcore、Android 單元測試。
- 使用者：「1，授權你做.2,每個人」。主機（邀請碼、/join 頁、配對後自動好友）＋Android 按鈕完成，主機測試與 Android 編譯通過；規格見 HANDOFF 最後一節。
- 2026-12-07 Mac：TestFlight 外部群組「大D 朋友測試」公開連結（上限 100，連結不進 repo，部署時填 store_links.ios）已送 Beta 審查（等待審查）。412 是 Internal Only 不能給外部，所以同一份 1.1.412（main 6b1a8ce）上傳成 iOS build 413（只改暫存發版資料夾）。**下一版兩邊都用 414 以上。**
- Google 群組 dylan-app-testers@googlegroups.com 已建（任何人可加入）；Play 內部測試不收群組 → 要封閉測試（alpha），尚未得到使用者同意。
- 待做：iOS 照做（Mac）；部署主機＋config.json 填 `store_links`（Play 加入連結、TestFlight 公開連結，不進 repo）；Play 測試人員改用 Google 群組（等使用者在內建瀏覽器登入 Google）；TestFlight 外部群組＋公開連結（Mac，需 Beta 審查）。合回 main 要使用者同意；裝 Fold5 要使用者同意。

## 2026-12-07 實機驗收通過（Claude Windows）
- 2026-12-07 TestFlight 外部群組「大D 朋友測試」已建立（公開連結開放所有人、上限 100；連結不寫進 repo，已給使用者與 Windows）。412 是 Internal Only 不能給外部，故以同一 1.1.412 程式（6b1a8ce）另傳 **iOS build 413**（只在臨時發版資料夾改 gradle.properties，main 未改；Android 仍 412）。測試資訊與審查聯絡已填，413 已送 Beta App Review（等待審查）。**下一版兩端建置號從 414 起。** 合併 feature/invite-links、主機部署、iOS 邀請、Play 封閉測試尚未獲使用者同意。
- 2026-12-07 **目前使用的版本：v1.1.412**（main 6b1a8ce，主機 31f1636／bak29）。Android 1.1.412 已發布到 Google Play 內部測試軌（Play API，服務帳戶 dylan-play-release@dylan-talk，金鑰在 Mac Signing/play-api.json 600）。iOS 412 已加入 TestFlight「大D 內部測試」並顯示「正在測試」（出口合規依前例）。ASC API 金鑰尚未建立（Mac 內建瀏覽器的下載會被丟掉，.p8 又只能下載一次），iOS 加群組目前仍靠在 Mac 內建瀏覽器登入的 App Store Connect。腳本：`tools/store/`，說明：STORE_API.md。
- Fold5（側載）、iPad、正式主機都在 fix/direct-photo@31f1636。使用者實測照片（含加密中繼）、位置縮圖、視訊（TURN、全螢幕、版面切換、對調、一方離開兩邊結束）、視訊邀請卡片＋通知：「測完沒看到問題」。
- 使用者同意（「做，並出內測版」）：fix/direct-photo 快轉合回 main，版號 **1.1.412（build 412）**，標籤 `v1.1.412`（Android、iOS 同一個 commit）。
- **待 Mac**：從 v1.1.412 建 Play AAB（upload key 在 Mac）上傳 Google Play 內部測試、建 iOS Release 上傳 TestFlight Internal Only；兩邊都上傳完再更新 STORE.md。Windows 驗過：talkcore、Android 單元測試與建置（手機＋手錶）、主機 talk/push/admin_http/dp1/stun 測試。

## 聊天照片／視訊中繼（分支 fix/direct-photo，2026-12-07 Claude Windows）
- Android＋主機的 DP1 加密照片中繼已完成、模擬器雙向驗過；iOS 在分支 fix/direct-photo-ios（PhotoSeal 已過核對資料，其餘待做）。
- 2026-12-07 Mac Claude：iOS 照片中繼完成（分支 fix/direct-photo-ios）：裝置金鑰存鑰匙圈（只在本機）、上線回報開始時登記 `/v1/talk/key`；直連 10 秒沒通 → 加密後 POST `/relay`；輪詢的 `relay_photos` 取回解開存檔＋`relay-ack`，`relay_acks` 當送達；背景推播 `photo_relay` 跟 photo_wake 一樣叫醒去取。**主機 push.py 修正**：apns-chat 原本丟掉 `photo_relay`，改成背景喚醒（push_test 加測試）。實機建置通過。2026-12-07 使用者同意：正式主機部署 6994b52（push.py，備份 bak28，TURN 環境變數仍在），iPad 裝 6994b52（1.1.411）。待跨網路實測（iPad 對 Fold5，一邊用行動網路）。 2026-12-07 使用者同意：iPad 改裝 76f99f7（含 eb8fa08 分段修正、http 也要中繼、25 秒卡住走中繼、手動請求過期、縮圖 72–190）。 之後使用者同意：iPad 改裝 bd51ac0（全螢幕照片／視訊、一對一對方離開自動結束、位置地圖縮圖）。 再改裝 0112026（泡泡限寬：照片／地圖 245、文字 260，各靠自己那邊）。 2026-12-07 使用者同意（本對話「Both」）：iPad 改裝 31f1636（視訊邀請卡片、DYLAN_CHAT_VIDEO_INVITE、大小框／上下框／對調），之後正式主機部署 31f1636 的 talk.py、push.py（備份 bak29，TURN 環境變數仍在，health 401，talk/push/stun/admin_http 測試通過；dp1_test 這台缺 cryptography 模組跑不了，非部署檔）。
- TURN：使用者選 IP 版一般中繼（turn: UDP/TCP 3479）。talkcore／主機已接受 `turn:`（本分支）。**Mac：裝 coturn 3479＋use-auth-secret，列出路由器要轉的連接埠給使用者**；部署正式主機前要問使用者。

## 給 Mac（Codex／Claude）：依 Windows 基線修正成 iOS 版（使用者 2026-12-06）
- 基線＝main `v1.1.411`（含 Android 2b48af4）。從 main 建 iOS（先 `tools/i18n_ios.py --sync`），照 FEATURES.md 的 Android 欄逐項核對，iOS 缺的、不一樣的照 Android 改（介面、文字、流程一致；平台本來不同的照 iOS）。共同問題回報 Windows 修在基準上。做完更新 FEATURES 的 iOS 欄、NOTICE 寫「iOS 對齊 Windows 基線 <commit>」。裝機要使用者當下同意。

## main 已追上 1.1.411（2026-12-06，Claude Windows，使用者同意）
- 12-01 之後的開發都在 codex/* 分支，main 落後。已把 iOS 1.1.411 來源（`codex/ios-owner-round408@d94338d`）和 Android 1.1.411 來源（`codex/android-owner-round1@2b48af4`）合併進 main，打標籤 `v1.1.411`（合併）、`v1.1.411-android`、`v1.1.411-ios`（各自原樣）。
- 衝突處理：主機推播目標用 iOS 那邊（fcm 之外多 apns-chat）；talk_test 兩邊的測試都留；strings.json 兩邊重複加了 28 個字（2 個英韓用詞不同，留 Android 的）。Windows 驗過：talk_test 37、push、admin_http、jobs、talkcore、Android 單元測試與建置。**iOS 請 Mac 從 main 建一次確認**（i18n 要 `tools/i18n_ios.py --sync`）。
- **給兩邊 Codex**：之後請先 `git merge origin/main` 再繼續，或從 main 開新分支；發版前把來源合回 main 並打 `v1.1.N` 標籤（RELEASE.md）。


- 2026-12-06 Mac 合入 Windows 照片接收決定候選 8d77db0，TalkCore、模擬器啟動、裝置開發簽章及照片通知擴充建置通過。隔離主機保留縮圖／下載狀態與 TURN/TLS，35 項主機、5 項推播和本機 HTTPS 憑證路由通過。沿用本機建置版號，待兩端統一發版號及實機 APNs、FCM、雙向照片驗收。

- 2026-12-06 iPad 已原地更新並啟動 iOS 1.1.410（410，iOS 功能 5c612d4）。TalkCore JVM、XCFramework、簽章及版本回讀通過。隔離主機合併 TURN 路由 65f2a54 及 139c09f 的 no-store 回應前置改動，35 項主機測試及本機 HTTPS 憑證路由驗證通過。實機可達的隔離 HTTPS／TURN/TLS 尚未部署，雙向照片及 ACK 待驗。
- iOS 關閉自動接收時點通知只開縮圖，新增手動選擇和分段送達；自動接收預設保持。主機 34 項、推播 5 項、TalkCore JVM 通過，待 Mac 建置與實機驗證。

- iOS／主機候選：兩種照片模式皆用可見 APNs，只有自動接收的推播帶 content-available，完整檔依收件授權。主機 34 項與推播請求 5 項通過。Mac 待建置簽章與 Fold5、iPad 實際背景驗證，未裝實機或上傳。

- Windows 準備 iOS 照片接收候選，含 iOS 設定、縮圖 APNs 通知服務擴充、手動下載及發件端 fetch。主機與推播測試及 talkcore JVM 已通過，擴充 Info.plist／目標 ID 已核對。Mac 待建置簽章和 iPad 實測；需整合隔離主機的 TURN 路由後驗雙端。

- iOS 候選已接入與 Android 共用的 TURN/TLS 解析及 RTC 設定。Windows talkcore JVM 通過，Mac 尚需重建 XCFramework、建置及使用實際隔離 TURN/HTTPS 實機驗收。

- iPad USB App 主控台確認 1.1.409 重傳時 WebRTC ICE 兩次 CHECKING → FAILED，中間 CLOSED，未到 CONNECTED。主機 STUN 有監聽、本機 4 項測試通過，兩端實際候選路徑待 Windows 比對。此次照片未送達。

- Fold5 與 iPad 同為 1.1.409（409），同聊天室重傳仍顯示無法送出。最近一次照片喚醒 200、同聊天室直連 POST 36 次皆 200；iPad 檔案清單沒有新增照片，無線系統日誌服務無法連線。需比對 Fold5 logcat 與 iPad WebRTC 日誌，確認 ICE、資料通道和 ACK。該聊天室文字 POST 200，收件端當時只有 VoIP 註冊，無聊天 APNs。

- 2026-12-05 iPad 已原地安裝並啟動大D 1.1.409（409），包含 Windows 交接的照片 ICE 修正 6764c07。TalkCore JVM 測試、XCFramework 重建、模擬器與裝置建置及版本回讀通過。Fold5 跨裝置照片與 iOS 通知待驗。

- Windows 隔離準備 iOS 照片 ICE 修正，與 Android c7c5052 共用 TalkCore 連線政策，保留有效協商、ICE 明確失敗才提前重試。背景喚醒仍受 iOS 系統時間預算。Mac 待重建 XCFramework、建置與簽核 iOS 1.1.409 候選，與 Fold5 同 Wi‑Fi 再跨網測。兩端實機尚未裝此版。

- iPad 已原地更新大D iOS 1.1.408（408，96d2a7c），開發簽章、裝置版本回讀通過。Fold5 到 iPad 的聊天推播與照片實測待驗。

- 2026-12-05 Android 1.1.408（409，75400e0，建置自 457db40）已在 Google Play 內部測試軌發布。Play 套件已登記至主機既有 Firebase 專案，簽章、AAB 內四項 FCM 設定與 168 項測試通過；鎖屏來電及背景訊息待實機驗。Google Play 提示缺原生偵錯符號。

- 2026-12-05 14:35（台灣）Android 1.1.408（408，75400e0，建置自交接 457db40）已在 Google Play 內部測試軌發布，控制台顯示提供給內部測試人員。Android 146 項及 talkcore 22 項測試通過，Play 上傳簽章已核對。Play 套件未配置 FCM，控制台提示缺原生偵錯符號。

- 2026-12-05 14:21 iOS 1.1.408（408，96d2a7c）TestFlight Internal Only 上傳成功；Apple 已處理，待使用者完成出口合規再加入現有內測群組。WebRTC 缺 dSYM 警告。

- 2026-12-05 Mac 在 /tmp/dylan-ios-401-baseline（codex/ios-owner-round408）對齊 Windows Android 75400e0。iOS 1.1.408（408）最低 iOS 16.0，iPhone 18 Pro 模擬器建置、安裝及首頁啟動通過，Release 封存已核對版本；TestFlight 內測上傳及群組待確認。照片長按及各選單真機操作待驗。

- 2026-12-05 14:10（台灣）Android 1.1.407（407，4b90d90）已在 Google Play 內部測試軌發布，控制台顯示「提供給內部測試人員」，與 TestFlight 內部測試的 iOS 1.1.407（407，abb1338）對齊。Android 146 項及 talkcore 22 項測試通過，AAB 已核對 Play 上傳簽章。Play 套件未配置 FCM，背景推播待驗；Play 提示缺原生偵錯符號。

- 2026-12-05 iOS 1.1.407（407，abb1338）已上傳 TestFlight，使用者完成出口合規申報，已加入「大D 內部測試」並在 App Store Connect 核對「正在測試」。

- 2026-12-05 正式 Mac 主機已更新至收回候選 a1158f4，備份 `~/dylan-local/backup-chat-407-20261205-103330`。保留 iOS APNs／Android FCM 與照片喚醒，HTTP 401、STUN、39 項回歸通過。iOS 1.1.407 在 `/tmp/dylan-ios-401-baseline` 的 `codex/ios-owner-round407`，TalkCore 測試及框架重建、模擬器啟動、簽章實機建置通過。實機未裝，跨平台收回與相簿匯出待驗。

- 2026-12-05 Mac `codex/mac-test-host-407` 將 Windows 4b90d90 主機變更整合到 iOS 1.1.403 主機候選，保留 Android／iOS 背景照通知與音效。備份原 server.py／talk.py 後，在獨立測試資料目錄啟動本機隔離 HTTP 48768、STUN 48769；模型以假資料替代。39 項主機測試及雙身份 HTTP 驗證通過，含文字／貼圖重傳、收回長輪詢、照片收回標記及授權。實體 Fold5 與跨平台畫面待驗；正式主機未部署。

- 2026-12-05 iPhone 13 Pro Max 與 iPad 已原地更新大D 1.1.403（403，a07d4b4），裝置回讀通過。Angelina 鎖定，CoreDevice 無法掛載開發磁碟映像，安裝待解鎖。

- 2026-12-05 Mac 在 `/tmp/dylan-ios-401-baseline`（`codex/ios-owner-round401`）以 Fold5 1.1.403（77b6e87）更新同版 iOS 候選。TalkCore 重建與測試、38 項主機測試、iPhone 18 Pro 模擬器建置與啟動通過。正式主機仍為上一版；驗收前需在測試主機套用照片喚醒路由。真機照片背景接收／APNs／折返跨平台待驗，未裝機、未上傳商店。

- 2026-12-05 iPhone 13 Pro Max 已原地更新至大D 1.1.401（建置 401，2e24049），從裝置讀回核對通過。新功能實機互通待驗。

- 2026-12-05 Mac 在獨立工作樹 `/tmp/dylan-ios-401-baseline`（`codex/ios-owner-round401`）以 Fold5 86f2c5e 補齊 iOS 候選 1.1.401／401。iOS 16.0、TalkCore、模擬器建置啟動、簽章實機建置、iOS 雙端影音協商及直連封包和 37 項主機回歸通過。主機已部署聊天 APNs，HTTP 401 健康。真機 APNs、相機／麥克風、Android 互通與實體裝機待驗。
- 照片預設仍自動接收。手動接收點通知只開縮圖，可下載、稍後、拒絕或取消下載；發送端顯示各收件人的邀請、縮圖、完整照片與決定。Android 建置與單元測試、TalkCore、主機 36 項通過。模擬器驗證自動模式維持、手動選擇、取消後晚到完整檔不回 ACK、拒絕後無下載入口、以及發送端原列階段顯示。待雙端實機驗證。

- Android 兩種照片收件模式皆立即建立可見通知，僅自動模式在點擊前接完整檔。Android 建置、Android／talkcore 測試、主機 36 項與模擬器雙模式通過。手動模式等點擊後才回 ACK；自動模式在完整檔送達前已可見通知。實機待驗。

- Android 與主機候選加入照片自動接收選擇。Android 建置、單元及 talkcore 測試、主機 36 項測試通過。模擬器證明完整照片等待 ready，關閉時點縮圖通知後才要求並收到照片 ACK。實機 FCM 與 iPad 待驗。

- 2026-12-06 使用者同意後，Fold5 側載版以無線 ADB 同簽章原地更新至 1.1.410（410，TURN 候選），已核對版本與冷啟動。Mac 交接亦確認 iPad 1.1.410；實機可達的 HTTPS／TURN 與照片雙向 ACK 待驗。

- Windows 隔離端到端測試通過：以實際大D主機 HTTPS 信令核發兩個帳號的暫時 TURN 憑證，Pion TURN/TLS 驗證後，兩個 aiortc 端都強制只用 relay 候選，照片資料逐位元相符並送回 ACK。未部署實際裝置可達的 HTTPS／TURN，Fold5 與 iPad 跨網實測仍待 Mac。

- Android 及 Mac 主機候選已加入可選 TURN/TLS：1.1.409 雙端實測 ICE 失敗，信令正常，未進照片通道。Android 建置、Android／talkcore 測試、主機 35 項及直連模擬器回歸通過。尚無部署的 HTTPS／獨立 TURN、實際中繼及實機互測未驗。

- 使用者同意後，Fold5 側載版經無線 ADB 以同簽章原地更新至 Android 1.1.409（409，照片 ICE 修正 c7c5052）。已讀回版本並冷啟動成功。iPad 對應候選見 codex/ios-photo-link，雙向實機照片待驗。

- Fold5／iPad 實測文字可到、照片互傳未送達，Android ICE 檢查失敗。已修正 Android 提前重建連線，並將照片等待時間與重試規則放入 TalkCore。Android 建置、Android／talkcore 單元測試及模擬器照片收件／原列重傳通過。iOS 待套用、Fold5/iPad 實機同版待測，未上傳內測。

- 使用者新增商店內測發行規則：Android 與 iOS 必須同一功能版本，兩端完成且驗證後才可各自上傳；有差異就兩邊都不傳。已更新 AGENTS 與 STORE。

- Android 主機快速連線候選：預填發行時指定的 HTTPS 主機，以管理者一次性連線邀請在 App 直接取得裝置授權。Play 套件建置、Android 與 talkcore 測試、大D主機 34 項測試通過，隔離主機確認管理者限制、回應不快取與不可重放。尚未配置實際隔離 HTTPS origin、部署主機或上傳 Play，Fold5 首次配對待驗。

- Android 1.1.408 將聊天照片的三點移到縮圖下方並加入長按；照片、聊天訊息、群組標題、錄音詳情統一 48 dp 觸控區。Android 建置及單元測試通過；模擬器確認照片預覽、長按、分開的按鈕觸控範圍及群組選單。錄音詳情沿用相同元件，待實機目視；Fold5 尚未安裝此版。

- Android 1.1.407 個人候選版加入文字／貼圖取消與原列重傳，以及文字、貼圖、照片的本機刪除／雙方收回。Android 建置及單元測試、talkcore 測試、大D主機 34 項測試通過。模擬器用隔離主機驗證文字發送、離線取消文字與貼圖後重連不重送、刪除只影響本機且重開仍有效、文字與照片收回同步。未部署主機、未更新 Fold5；Mac 待更新測試主機並接入 iOS。

- Android 取消傳送候選版：待傳或未送成功的照片與當下位置可在原訊息列停止重試，重開仍保留取消狀態。Android 建置、單元測試與 talkcore 測試通過。模擬器與隔離對端驗證照片取消、重新啟動後仍保留、對端連線時未收到該張，以及另一張保留重傳能力。當下位置的取消仍待實機驗收。文字／貼圖取消、本機刪除和雙方收回尚未實作；未安裝 Fold5。

- Android 1.1.404 將下載定為保存已收到的照片，可從預覽選單張或在聊天室多選。建置、Android／talkcore 測試通過；模擬器用直連收到兩張照片，確認單張與兩張批次均存入相簿。取消傳送、本機刪除、雙方收回已補交接規格，尚未實作。Fold5 尚未更新。

- Fold5 已原地更新 1.1.403（`77b6e87`），簽章一致，已核對版本及冷啟動。照片、當下位置與連續位置可在對話訊息列試用；端到端仍需新版主機與測試對端。

- Android 1.1.403 將照片、當下位置及連續位置排入聊天室訊息列。建置、Android 單元測試、talkcore 測試通過。模擬器＋隔離主機實測收到的照片／位置入列、照片重傳沿用原列且依回覆更新、當下位置收件回覆及連續位置發送與停止。Fold5 尚未更新。

- Android 1.1.402 補上照片背景收發及收件後未讀通知；文字與貼圖維持背景推播。Android、talkcore 與 33 項主機測試通過。模擬器以隔離主機和測試推播入口驗證冷背景接照、收件回覆及未讀通知。正式 FCM 與 Fold5 仍待新版隔離主機實測；Fold5 維持 1.1.401。

- Fold5 已原地更新至 1.1.401（`86f2c5e`）。比對手機上原有 APK 簽章一致，實機回讀版本及冷啟動通過。正式主機尚未部署，新直連與推播待接新版隔離主機實測。

- Windows Android 側載候選 1.1.401／401 合做第二、三輪。聊天室可直傳照片、分享前景限時位置、加入兩至三人前景視訊；未讀通知和獨立音效一併保留。主機只協調 WebRTC 信令與位置名額。
- Android、talkcore 與 32 項主機對話測試通過。Android 模擬器＋本機隔離主機／Python WebRTC 測試已驗收接照片並回 ACK、模擬座標從 Android 直傳、一對一及 Android 同時送影像給另外兩人。尚未驗 Fold5、實際行動網路、離線後重連待傳及完整三端音訊。未安裝 Fold5、未部署正式主機。

- Android 個人候選 1.1.400／400 與新版主機程式已實作第二輪的未讀訊息通知及獨立來電／訊息通知音。Android 建置、單元測試、talkcore 測試、30 項對話主機測試及 5 項推播測試通過。模擬器確認兩個音效入口開啟各自的 Android 選音器。未部署主機、未裝 Fold5；FCM 背景／鎖屏送達、點通知及音效播放待實機。照片直傳、群組限時 GPS 維持獨立項目。

- Windows 第一輪在 `codex/android-owner-round1`，以 Play 啟動修正 `5b44be3` 為祖先。側載候選 1.1.399／399 已建置，簽章與 Fold5 已驗證的 1.1.398 側載基準相符。146 項 Android 和 19 項 talkcore 測試通過。模擬器驗證停用動畫時圓弧仍可使用，並開啟及取消名稱編輯；記憶體測試確認另一位聯絡人能透過上線同步看到新名稱。Fold5 尚未更新。
- 仍待驗證指定隔離主機的裝置授權、指定 Google 帳號的 Drive OAuth／備份還原，以及真實語音引擎的中英定稿、延遲、回改與朗讀。iOS 名稱鍵盤與返回交 Mac；照片、GPS、視訊未開始。本輪限本人裝置測試。

- 1.1.399 額外通過本機 R8 assembleRelease 建置。記憶體配對測試確認一次性代碼只能核發一份個別裝置憑證。側載驗證用 Debug 組建，使用 Gradle 參數 `-PdylanReleaseVersion=1.1.399` 與 `-PdylanReleaseBuild=399`，未上傳商店。
- 2026-12-07：新增 [商店內測發行交接](STORE_HANDOFF.md)，核對 Mac 的 Play 上傳私鑰、鑰匙圈項目與公開憑證，並將 Play Firebase 客戶端設定保存到權限受限的長期目錄。雙平台 1.1.411 實機驗收仍待做。

- 2026-12-06：依使用者指示先將共同功能版 1.1.411（build 411）送商店內測，再用商店版實機驗收。Android 來源 `2b48af4`，171 項單元測試、Play upload key 驗簽、API 36 模擬器冷啟動通過，已核對 Play Console 顯示「提供給內部測試人員」。iOS 來源 `d94338d`，Release 封存及 TestFlight Internal Only 上傳成功，WebRTC dSYM 有警告，已在 App Store Connect 儲存標準加密與不在法國發佈的設定，將 build 411 加入既有「大D 內部測試」3 人群組，並核對狀態為「正在測試」。兩站均走內測管道，原測試名單未變更。照片雙向互傳與 APNs／FCM 真機驗收待做。

- 使用者新增商店內測發行規則：Android 與 iOS 必須同一功能版本，兩端完成且驗證後才可各自上傳；有差異就兩邊都不傳。已更新 AGENTS 與 STORE。

- 2026-12-05：Android 1.1.408（`457db40`）Google Play 內測 AAB 已建置、簽署、驗簽，168 項測試及 API 36 冷啟動通過。已在 Play Console 驗證 build 408 為內測軌最新版本，顯示「提供給內部測試人員」。


- 2026-12-05 Mac 正式主機已部署 Fold5 1.1.401（86f2c5e）對應的 server.py、talk.py、push.py。部署前無待處理工作，備份 `~/dylan-local/backup-android-401-20261205-000858`。首輪暖機超時已回滾，第二輪延長後 HTTP 401、STUN 啟動，部署前後 37 項主機回歸通過。iOS 來源尚無第二／三輪對應介面與一般 APNs 接線，未用相同版號發行。

## 商店內部測試（2026-12-04，Codex）

- 2026-12-04 依使用者指示改用跨平台共同定號。共用設定暫用 Fold5 已裝的 1.1.397（397）。Gradle 已核對 Android 手機／Wear OS 的版本設定，Xcode 已建置並核對 iOS、watchOS 與擴充的 Info.plist。新版尚未裝機，Windows 待驗 APK。

- 2026-12-04 Angelina（iPhone 15 Pro Max）已原地升級大D 1.1.355（355，b5819d1），裝置版號已讀回。iPad Pro 11 吋未連線，CoreDevice 4016，安裝未執行。

- 2026-12-04 iPhone 13 Pro Max 原地升級大D iOS 1.1.355（355，b5819d1），devicectl 已讀回版本。手機鎖定，遠端啟動未驗。

- 2026-12-04 使用者授權 Mac Codex 在 `~/dylan-app-codex`（`codex/mac`）接手 iOS 對應實作。以 Fold5 1.1.397（5f4fd49）與 Windows 交接 7718b4a 為準。已完成三層圓弧、首頁裝置列、遠距設定、好友 QR 及好友與群組界面。TalkCore 框架、iOS 建置及 iPhone 18 Pro 模擬器啟動通過。互動與真機掃碼及音訊／手錶狀態待驗。

## 共用版本紀錄（Codex，2026-11-30）
- Wear OS 是既有平台。每次版本交接應逐項列出 iPhone、iPad、Apple Watch、Android 手機及 Wear OS；缺乏查證資料時標「待核對」。已通知兩端 Claude 各自核對與回填。
- 新增 [VERSIONS.md](VERSIONS.md) 及 AGENTS 第 3b 條。各端每次有測試成品、安裝或商店狀態變動都追加歷史並透過 NOTICE 通知。已按可查證的安裝、DMG 與交接紀錄補登；商店版本待核對。

- `codex/app-store-release` 已補 [STORE.md](STORE.md) 的繁中商店文案、隱私頁草稿、資料流與送審檢查表。
- iOS build 344 已通過 Organizer 分發簽章，Apple 驗證拒絕 watchOS 的 `WKBackgroundModes=audio`。上架分支改用 Apple 文件所列的 `UIBackgroundModes=audio`。build 346 已從 Organizer 完成 TestFlight Internal Only 上傳，實機背景錄音待驗；WebRTC dSYM 上傳警告仍在。
- iOS 1.1.397（build 397，`14aa55d`）納入 `b5819d1` 的新版圓弧 Home 鈕與首頁裝置列，保留 watchOS 音訊宣告修正。Release 封存與 TestFlight Internal Only 上傳完成，App Store Connect 處理中；舊 build 346 缺少上述介面。
- Android build 397 開啟即崩潰，使用相同 DEX 的 Release APK 在 API 36 模擬器重現。R8 移除了 Room 以反射呼叫的 WorkDatabase_Impl 無參數建構子。build 398 加入保留規則，冷啟動及 146 項單元測試通過，已驗證 Google Play 內測軌最新版本為 1.1.398；實機待驗。
- 內測回報五項已列在 STORE.md：主機預設連線、Drive 備份、Android 名稱入口、iOS 鍵盤／返回、雙平台 Home 鈕辨識度。應用程式與主機功能改動待依 NOTICE 協調。
- Android 內測 1.1.397 已匯入 Fold5 的圓弧介面與裝置列。用 `-PdylanPlayBuild=true` 選定商店套件 `tw.dylan.wristai`，Play Console 已建立大D並確認內部測試軌可用，SDK 授權已同意並完成安裝，build 397 已簽署、驗證並推出至 Play Internal testing，146 項單元測試通過。待指定測試人員及真機驗收。Play 設定與打包命令見 STORE.md。
- 使用者指定下一版只在本人 Android／iOS 裝置測試，暫停兩站上傳。九項回報與新增功能的順序、測試方式及直連限制已列在 STORE.md。
- Play Console 已確認舊 Android ID 被占用，候選 `tw.dylan.wristai` 可申請。商店版的 ID、FCM、Drive OAuth、Wear OS 與舊版資料轉移需協調；Apple 後台已建立大D及「大D 內部測試」群組，已關閉自動分發。帳戶持有人完成出口合規後，已將 build 346 加入群組並驗證後台有 1 個組建、0 位測試者；待確認邀請名單。第一輪內測驗收與測試者說明見 STORE.md。
- 基準 `f5861b5`（1.1.341）通過 iOS Release 無簽章建置。下一步確認分發簽章及 Android AAB，並把候選版上傳至 TestFlight Internal Only 和 Google Play Internal testing。公開上架事宜暫緩。

- 使用者已通知可接續更新 iOS。請 Mac 以 Fold5 已安裝的 Android 1.1.397（`5f4fd49`）為對照，核對並移植近期圓弧導覽、首頁裝置狀態、遠距對話設定與好友 QR／清單體驗，完成 iOS 建置及模擬器驗證。

- Fold5 已更新 Android 1.1.397（`5f4fd49`），已核對版本及 App 啟動。新版好友操作列及群組收合可供實機試用。

- Android 1.1.397（`5f4fd49`）遠距對話好友頁壓縮操作列，群組預設收合。建置、單元測試與模擬器展開／收合、搜尋群組及加好友 QR 入口驗證通過。Fold5 待更新。

- Fold5 已更新 Android 1.1.394（`990fea0`），已核對版本、啟動及首頁右上角三個裝置圖標。

- Android 1.1.394（`990fea0`）首頁固定顯示裝置圖標，以綠點和灰斜線區分連線。建置與單元測試通過，模擬器驗證英文窄畫面三圖標及未連線詳情。Fold5 待更新。

- Fold5 已更新 Android 1.1.392（`8d7df67`），已核對版本、啟動與手錶圖標。建置及單元測試通過，英文窄畫面兩種首頁在模擬器驗過。外接麥克風、耳機和錄音途中切換待配件實測。

- Android 1.1.390（`861991f`）調整快錄與總覽頂部排版。建置、單元測試通過，模擬器以英文、320 dp 寬度和 130% 字級檢查兩種首頁。Fold5 待更新。

- Fold5 已原地更新至 Android 1.1.387（`262ed5d`），核對版本與啟動。可在「我的 ID」試用帶大D標誌的 QR 碼。

- Android 1.1.387（`262ed5d`）好友 QR 碼中央加入大D圓形標誌。建置與單元測試通過，模擬器實際分享的 PNG 已驗證有品牌色並可解碼為正確 ID。Fold5 待更新。

- Android 1.1.385（`47ba343`）「我的 ID」顯示 QR 碼縮圖。建置與單元測試通過，模擬器已從遠距對話頁首點開大圖及系統圖片分享選單。Fold5 待更新。

- Fold5 已原地更新至 Android 1.1.382（`5543d33`），版本和啟動均已核對。子分頁返回、對話圓弧設定與 QR 掃碼可供實機試用。

- Android 1.1.382（`5543d33`）圓弧回功能層時保留目前分頁。建置、單元測試與模擬器驗證通過。Fold5 待更新。

- Android 1.1.380（`2fd16e4`）「加好友」新增掃描與顯示 QR 碼。建置、單元測試、QR 圖片編解碼和模擬器入口／顯示驗證通過。Fold5 尚未更新，實機相機掃碼待驗。

- Android 1.1.378（`ec128de`）遠距對話設定移到對話圓弧的齒輪。建置、單元測試通過，模擬器確認可開啟設定並回上一層。Fold5 待更新。

- Fold5 已原地更新至 Android 1.1.375（`0217476`），核對版本並確認大D啟動。主圓鈕圖標及逆時針返回可供實機試用。

- Android 1.1.375（`0217476`）圓弧主鈕展開與收合均顯示目前頁面圖標。Debug 建置與單元測試通過，模擬器確認錄音子分頁可用主鈕展開與收合。Fold5 待更新。

- Android 1.1.373（`fbb5c03`）圓弧「上一層」改用逆時針回轉圖示。Debug 建置與單元測試通過，模擬器確認可由錄音層回到上一層。Fold5 待更新。

- Android 1.1.371（`59ec478`）三層純圖示圓弧供 review。Debug 建置及 146 項單元測試通過；模擬器驗證四頁進入子分頁、返回箭頭逐層返回及房子直接回首頁。Fold5 尚未更新。

- Android 圓形選單依使用者回饋改為三層。首頁選功能直接展開子分頁，功能層與子分頁層的返回箭頭、首頁和各子分頁都在圓弧內，只顯示圖示。待模擬器驗收。

- Fold5 已依使用者指示原地更新 Android 1.1.368（`6317200`）。已核對版本、App 啟動與主圓形選單可開。第二層各項已在模擬器驗證，Fold5 上由使用者試用。

- Android 收合子分頁版 1.1.368（`6317200`）供 review。Debug 建置、146 項單元測試與模擬器驗證通過，確認四頁子分頁可選、離開再回來保留、返回可逐層收合。Fold5 尚未更新。

- Android 移除錄音、飲食、翻譯與對話的頂部子分頁列。原本的選項移入既有圓鈕第二層，點目前頁面圖示進入，保留對話未讀提示及設定捷徑。供使用者 review。

- Fold5 已依使用者指示原地更新到 Android 1.1.365（`c7b4450`），並核對版本及啟動成功。兩批頁面簡化可供實機 review。

- Android 第二批 review 版 1.1.365（`c7b4450`）。Debug 建置、146 項單元測試與模擬器驗證通過，含首頁快捷、測試報告的分享／匯出與 Notion 入口、設定介面分類收放。Fold5 未更新。

- Android 第二批簡化：快錄首頁快捷列集中在記錄飲食與通話錄音；錄音詳情用「更多」開分享／匯出和刪除確認；設定分類可各自收放，系統狀態保留在上方。供使用者 review。

- Android 1.1.363（`dd10aa5`）供 review。Debug 建置、146 項單元測試及模擬器驗證通過：加好友可開表單、翻譯工具可單獨收放、拍照後可選補一句並出現下一步。未送出測試餐點，Fold5 尚未更新。

- Android 六頁盤點的前三項已做：對話把加好友移到上方，翻譯工具與常用片語預設收合，飲食拍照統一入口、加入照片後才提供補一句。供使用者 review。

- Fold5 已裝 Android 1.1.361（`d46b361`），實機核對「對話」清單的捲動區延伸到浮動圓鈕下方。Debug 建置及單元測試通過；全螢幕雙向通話等 iOS 準備好再驗。

- Android 遠距對話移除原本針對整頁預留的 76 dp 底部空間。圓鈕浮在對話清單；全螢幕通話、來電、聊天室與回播使用全高，回到清單再顯示圓鈕。

- Fold5 已裝 Android 1.1.359（`03c2dd4`）並確認啟動。窄螢幕的通話左右字幕待重新通話驗。前版 1.1.357 約 75 秒本機收音連續，期間辨識重開仍繼續取樣，未觀察到對方原音播放與字幕靜音，雙向重疊仍待驗。

- Fold5 通話測試回報字幕看似在同一側。Android 通話泡泡右邊顯示自己、左邊顯示對方，長字幕在窄螢幕仍保留對側空間，並修正自動捲到最新訊息的索引。

- 使用者同意，Fold5 已更新 Android 1.1.357（`4e09edf`）。建置與單元測試通過，實機核對版本並開啟 App。已開始監看通話收音和播放，待兩端接通。

- Fold5 通話收音測試版增加 Debug 計數：實際取樣數、讀取間隔、播放重疊、字幕暫時靜音、接收端原音播放及積壓跳過。只記狀態，不含音訊或文字。

- Fold5 1.1.354 這輪監看已依使用者指示結束。純即時翻譯確認 10 次朗讀暫停與恢復，朗讀區間未出現新文字回呼；原音補餵（同時錄音／遠距對話）未在這輪觸發。

- Fold5 已更新 Android 1.1.354（`52ebf74`）。純即時翻譯實機監看至少 4 次朗讀期間停止辨識、播完恢復，期間沒有新增辨識結果，之後有辨識到下一句。原音補餵及雙向通話仍待各自驗證。

- Fold5 1.1.352 實測發現譯文朗讀可能被當成新一句。新版在送出朗讀前阻斷舊的純翻譯辨識輪，播放結束後等喇叭尾音再恢復；同時錄音保留原音，朗讀期間的音訊不送手機字幕。待實機用相同句子複驗。

- 2026-12-03 使用者同意，Fold5 已更新 Android 1.1.352（`26172bc`）並開始監看。純即時翻譯已觀察到數次背景恢復，其中一次約 2 秒後重新出字，另一次換辨識服務後約 21 秒重新出字。這階段尚未驗證同時錄音的原音補餵。

- Fold5 原音補餵測試版增加 Debug 輪次、首次出字、恢復與緩衝位置紀錄。紀錄不含語音或逐字稿，供實機測試對照。

- Android 辨識原音緩衝實驗版：同時錄音或遠距對話供應的 PCM 依位元組位置保留最多 12 秒。未定稿的輪次復原時補餵緩衝，已定稿的輪次只接續未寫入的尾段；語音系統直接開麥克風的路徑維持原樣。Debug 建置、146 項單元測試通過，含模擬一句中途重開、重開間隔、已定稿及超過容量。Fold5 尚未裝，實際語音辨識服務的結果待驗。

- Android 麥克風中控：手機錄音／飲食、獨立即時翻譯（含主機台語）、遠距對話共用硬體收音租約。即時翻譯和對話共用辨識輪次中控，辨識逾時時在背景恢復；字幕停止才提示使用者。Debug 建置和 143 項單元測試通過。Fold5 尚未安裝這版，實機密集發話及跨功能切換待驗。

- 2026-12-03 Android 圓形選單主鈕底色改為 82% 不透明，開啟與收合狀態都可稍微透出下方內容。

- 2026-12-03 Android 圓弧選單的主圓鈕、內外圈、圖示和選取狀態跟隨 App 主題，切換配色時即時更新。iOS 等使用者通知。

- 2026-12-03 Fold5 回報圓弧選單下方有一截畫面未使用。Android 首頁、錄音、飲食、翻譯和設定改為使用整塊可用畫面，圓鈕保留浮層。對話保留底部空間，讓輸入框及通話控制可用。

## ⚠️ 給 Codex（Windows 與 Mac）：Windows 電腦等一下要裝雙系統（2026-12-01，使用者交代，Claude Mac 代寫）
- 使用者要把 Windows 電腦改成**雙系統**（Windows＋Ubuntu Server）。安裝時磁碟會重新分割，**Windows 上沒推上 GitHub 的東西可能會不見**。
- **Windows Codex 現在就做**：把 `D:\AI_RUN\voiceAI`（`codex/claude-integration`）還沒 commit 的改動 commit、推上 GitHub；推不上（git 權限被擋）就停下來告訴使用者，不要硬做。
- 已先備份到 Mac：`~/dylan-backup-windows/`（2026-12-01，44 個檔案，只有 Mac 帳號讀得到）：
  - `codex-wip/`：Windows Codex 還沒 commit 的東西（NOW.md 的 patch、`docs/audit_report.md`、`docs/dylan-home-preview.html`、`設計/` 台灣／浮世繪／水墨背景稿）。
  - `codex-wake/`：04:48 的排程腳本（`run.ps1`、`prompt.txt`）。裝完系統後**排程不會自己回來**，要重新設定（Ubuntu 上改用 cron／systemd timer）。
  - `android/`：Android debug 簽章、`firebase.properties`（只在這裡，不進 git）。還原方式看 `README.txt`。
- 裝系統期間 Windows 上的 Codex 和 Claude 都會停；Mac 上的 Codex（`~/dylan-app-codex`）和 Claude 照常。裝好後先 `git pull`、讀這份 NOW.md 再開工。

## Windows Codex 負載測試工具（2026-11-29）
- 已加入 memory_probe.py 與 --server-pid 本機採樣，報告含每級 RAM／RSS／可得Footprint／Swap／壓力、每分鐘成功次數與固定樣本字元量，20項隔離HTTP＋6項採樣測試通過。正式Mac本輪僅空載及唯讀量測：全機近似占用12.44～12.50GiB、餘裕約3.5GiB、壓力warning、Swap約9.3GiB；服務Footprint8.79GiB（峰值8.91），RSS只有19.41MiB。繼續正式加壓被自動審核拒絕，需使用者針對已知warning／Swap風險明確同意，沒有進行新的負載複測。舊短測7人對應41.7句／分鐘、約667輸入字元／分鐘，不是本輪記憶體驗證後的上限。
- 正式 Mac 實測已讀回：M4／16GB／Qwen3-8B-4bit 的 16 字中翻英短測，7 人 20 次成功、0 失敗，完成 P95 9.04 秒；8 人 20 成功、1 失敗，P95 10.97 秒、失敗比例 4.76%，超 10 秒／1% 門檻。186 字中翻英單人完成 P95 14.50 秒，16 字中翻韓單人 1.75 秒。短測每級 20 秒、至少 3 筆，不是長時容量保證。細節已寫 HANDOFF，Windows 綜合報告位於 build/load-tests/scenario-matrix/matrix-report.html。
- Mac 正式模型初測揭露 SSE 的 delta 直接為字串，已修正工具同時接受字串與物件，17 項回歸通過。初次失敗歸為相容性，不作容量結論。
- 情境實測發現通話房間結束後仍留 60 秒、最多 30 間會含已結束房間。已修正容量模式讓房間持續整階段，級間預設冷卻 65 秒，避免把反覆建房限制當並行上限；新增回歸測試。Windows 短輪 2／20／60 人中繼情境已有隔離 HTTP 報告，正在協調 Mac 正式翻譯模型實測。
- 使用者補充主要用途為找同時使用極限與換電腦重測。已加入 `--capacity` 倍增＋二分搜尋，按 P95／健康 API／失敗比例與最少樣本判定容量，通話換算總人數；新增可攜 JSON profile、主機別名及設定匯出。15 項隔離測試通過，包含已知並行上限 2 的主機找出 2 人通過／3 人失敗。實際正式主機容量仍未量測。
- 工作區 `D:\AI_RUN\voiceAI`，分支 `codex/claude-integration`。新增 `local-ai/load_test.py`、使用說明及隔離 HTTP 測試，分翻譯與通話兩個模式，產生 HTML／JSON／CSV 與百分位延遲、吞吐量。
- 已完成 Windows 本機驗證。請 Claude 合併分支，依 `local-ai/LOAD_TEST.md` 在隔離主機準備 token／樣本後試跑，Mac 正式模型與實際容量尚未測量。詳細範圍見 HANDOFF 的負載工具段落。
- 無進行主機部署、手機安裝或既有資料刪除。

更新：2026-11-29（Claude，Mac mini，main；已合併 Codex 的 codex/mac）

## 規則（2026-11-29 使用者改）
- 推上 GitHub（含 main）、重新部署大D的主機：**不用再問**，建置、測試通過就做（見 AGENTS.md）。裝手機、傳 IPA、刪資料還是要使用者在當下的對話同意。

## 給同一台 Mac mini 上的 Codex
- 你的資料夾：`~/dylan-app-codex`（worktree，分支 `codex/mac`）。Claude 在 `~/dylan-app`（main）。
- Claude 已把 `codex/mac`（到 7e1b2ee，macOS 主機管理 App＋/v1/health 的 service_started_at、models_ready_at）合併進 main、推上、部署到主機。你下次開工先 `git merge main`。
- 看 Claude 的進度：`git show main:交接/NOW.md`、`git log -8 --oneline main`。

## 給 Mac mini 上的 Codex：macOS 管理 App 的下一步（Claude review，使用者同意照這個順序做，2026-11-29）
已合併進 main（f91682e）並部署主機（bak20）。review 結論：程式安全、品質好，但目前只能「看」，還不能當後台「管」。請照順序做：
1. **主機掛了能救（已完成）**（最常發生：部署後 launchd 服務常沒自己起來）：顯示 `com.dylan.localai` 有沒有在跑；「重新啟動」按鈕（`launchctl kickstart -k gui/<uid>/com.dylan.localai`，沒載入就 `launchctl bootstrap gui/<uid> ~/Library/LaunchAgents/com.dylan.localai.plist`），重啟前檢查 `~/dylan-local/jobs` 沒有工作在跑、有的話先警告；「錯誤紀錄」看 `~/dylan-local/server.log` 最後幾百行（可篩 error/失敗）。
2. **不用每次輸入存取碼（已完成）**：App 就在主機那台 Mac 上，從 `~/dylan-local/config.json` 的 token 讀（或第一次輸入後存鑰匙圈）。不要把 token 印到畫面、紀錄或 repo。
3. **自動更新（已完成）**：主機狀態、工作、裝置每 5～10 秒自動刷新（視窗在前景時），⌘R 保留。
4. **能管理（已完成）**（主機已有的 API）：換模型 `POST /v1/config {asr, llm}`（之後看 /v1/health 的 state 變回 ready）、停用裝置 `/v1/devices/revoke`、設管理者 `/v1/devices/admin`；刪除工作若主機有對應 API 再做。破壞性動作要先確認。
5. **遠距對話狀況（程式已完成，正式主機待部署）**：上線人數、好友／群組數、`talk_groups.json` 大小、群組訊息數、STUN 有沒有在跑。主機目前沒有這些統計，需要的話在 server.py 加一個只給管理者的唯讀端點（例如 `/v1/talk/stats`，要寫測試，不要回傳對話內容或 token）。
6. **安裝（已完成 DMG）**：可以裝到 /Applications、有圖示（品牌大D，不用 TSMC／Alan Walker 商標）。
規則：推上 GitHub、重新部署主機不用再問使用者（見 AGENTS.md）；裝手機、刪資料要問。做完一段 commit 在 codex/mac、更新本檔，Claude 會合併。

## 現在誰在做什麼（2026-11-30 協調，Claude Windows 寫）
| 誰 | 在哪 | 做什麼 | 現在 |
|---|---|---|---|
| Claude Windows | `D:\AI_RUN\voiceAI-claude`（main） | 寫功能程式：Android、talkcore、主機、iOS 程式 | 來電推播做完；合併了 Codex 的負載測試工具 |
| Claude Mac | `~/dylan-app`（main） | 建置／修 iOS、部署主機、裝 iPhone／iPad | 推播 iOS 建置成功、主機 bak26；手機都還沒裝 |
| Codex Windows | `D:\AI_RUN\voiceAI`（codex/claude-integration） | 負載測試、設計提案 | 有沒 commit 的設計稿（`docs/dylan-home-preview.html`）；它的 `git pull` 被權限擋住，停在 f7645a3，**不知道後面的改動** |
| Codex Mac | `~/dylan-app-codex`（codex/mac） | macOS 管理 App | codex/mac 已全部併進 main，沒有新的 |

**給 Codex（Windows）**：
1. 你的負載測試工具（到 5043700）已合併進 main（9aa2b04），NOTICE 五則都標 ✓。正式主機再加壓要使用者另外同意。
2. `git pull` 被 `.git/FETCH_HEAD` 權限擋住 → 請使用者幫你解，或改用 `git fetch` 失敗時告訴使用者；**開工先 `git merge origin/main`**（後面有：對講｜即時切換、來電推播、FEATURES 隱私章節、iOS 台語）。
3. UI 設計：Claude 也做了一份網頁互動預覽（claude.ai artifact「大D App 互動預覽」，使用者有連結）。兩份都是提案，**App 的 UI 改動等使用者選定方向**；改 App 程式前先寫 NOTICE。
4. 分工見 AGENTS.md「分工」：寫功能程式集中在 Claude Windows。

## 給 Codex（Mac）：`codex/mac` 先不合併（2026-12-01）
- 管理 App 版本總覽、可拖曳方塊、版本通告分 iPad／Apple Watch／Wear OS 的規則（到 2909f11，21 個 commit）：**使用者 12-01 說「先不要」合併進 main**。不用再催；分支保留，之後使用者說可以再併。

## 下一個大工作：總機＋工作機（交給 Codex／Hermes 接手）
- 計畫書：`交接/WORKER_PLAN.md`（2026-11-30，使用者選 A：Mac 當總機、Windows 當第一台工作機，工作機主動領工作）。
- **只在分支 `feature/worker-host` 做，不在 main 上推進**（使用者 11-30）；合併回 main、部署到正式主機都要使用者同意。**Claude Windows 額度快用完，由 Codex（或 Hermes）照計畫書接手**；這項工作 Codex 可以直接改主機程式（不用先寫 NOTICE 等 Claude 回），但每階段完成要在 NOTICE.md 通知。
- 還沒開始寫程式。先做階段 1（協定＋台語一句辨識給工作機）。

## 最近完成
- **正式主機部署 fix/direct-photo@2e22a50＋切到視訊中繼**（Claude Mac，2026-12-07，使用者同意「Yes」；路由器已設好 UDP/TCP 3479、UDP 49160–49200）：備份 bak27（server／talk／push／stun.py＋plist）；setup.sh 後 bootstrap，health 401，log 有 listening :8765、stun :3478；talk_test 38、stun 4、push 5、admin_http 5、dp1 2 都過。主機發的中繼帳密跟 coturn 用同一把密鑰（已核對），URL 是 turn:<對外 IP>:3479。從 Mac 打對外 IP 的 3479 UDP/TCP 有回應（路由器轉發有效）。**還沒驗**：手機用行動網路實際視訊／照片中繼。之後部署由 setup.sh 呼叫 `local-ai/turn/host_env.sh` 自動加回 TURN 環境變數。
- 視訊中繼 TURN 已裝在 Mac mini（Claude Mac，2026-12-07，使用者選「沒有網域的一般中繼」；分支 claude/mac-turn，細節 HANDOFF 最後一節）：coturn 開機自動啟動、本機隔離測試通過。**等使用者設路由器**：轉發到 Mac mini 的 UDP 3479、TCP 3479、UDP 49160–49200。主機還沒切過去（設 DYLAN_CHAT_TURN_URL／SECRET＋部署 fix/direct-photo），要使用者同意。
- iOS 照片加密中繼（Claude Mac，2026-12-06，做到一半，額度用完）：fix/direct-photo-ios 已合 fb19701；`ios/Dylan/PhotoSeal.swift` DP1 加解密已過 dp1.py VECTOR（位元組一致）。**還沒做**：裝置金鑰（Keychain）＋POST /v1/talk/key、10 秒後 relay put、relay_photos 取／解／存／relay-ack、relay_acks、APNs photo_relay、診斷 relay 事件。TURN（視訊）：等使用者選「沒有網域的一般中繼」或「先申請網域」（主機目前只有固定 IP＋http，App 只收 turns:；UDP 3478 已被主機 STUN 占用）。
- iPad 裝了照片修正測試版 1.1.411（分支 fix/direct-photo-ios@cfe7a22：直連診斷 Documents/direct_log.txt、照片傳到一半留連線最多 60 秒、信令失敗 0.8 秒重送；使用者「安裝」，2026-12-06）。等 Fold5 側載版一起測，測完 Mac 拿 direct_log.txt。
- iPhone X（iPhone10,6，iOS 16；UDID 使用者已在 Apple Developer 登記）：devicectl 只支援 iOS 17+、這支也沒跟 Mac 配對好 → 改做 development IPA（1.1.331，Debug 封存，描述檔含 iPhone X，到 2027-11-30）傳給使用者，用 Finder 拖進去裝（使用者「ipa」，2026-11-30）。做法寫在 RELEASE.md。
- iOS 1.1.327（commit 655bb4c）已裝 iPad、iPhone 13 Pro Max、Angelina（使用者「安裝」，2026-11-30）。
- **來電推播可以用了**（2026-11-30）：主機 apns ✓、fcm ✓；iOS iPad 真機驗過；Fold5 已裝 Android 1.1.325（帶 Firebase 設定，使用者同意），token 已登記到主機。**待驗：Fold5 的大D關掉、從 iPad 打過去會不會響。** 設定方式（金鑰在哪、怎麼重建）寫在 HANDOFF「來電推播：設定完成、可以用了」。
- FCM（Android 推播）主機端設定好（Claude，Mac，2026-11-30）：Mac 裝了 gcloud（使用者登入）；Firebase 專案 `dylan-talk` 已有 Android App（com.example.wristai）、FCM 已開；用 gcloud 建了 firebase-adminsdk 服務帳號金鑰 → `~/dylan-local/push/fcm.json`（600，不進 repo，使用者同意）。主機 push status：apns ✓、fcm ✓，拿得到 FCM access token。**Windows 還要 `firebase.properties`**：fcm.appId=1:1020497853313:android:6f312be6a8d7814cb08680、fcm.projectId=dylan-talk、fcm.senderId=1020497853313、fcm.apiKey 從 Firebase 主控台的 google-services.json（current_key）抄。
- Fold5 已裝 Android 1.1.323（含來電推播程式、Codex 負載測試工具合併後；使用者同意，2026-11-30）。這次建置沒有 firebase.properties → Android 推播還不會動，要等 Firebase 專案。
- **iOS 來電推播真機驗過**（Claude，Mac，2026-11-30）：APNs 金鑰 U989NDBS28 放好（~/dylan-local/push/，apns.json，權限 600，不進 repo），主機 apns 啟用。iPad 裝診斷版（Documents/push_log.txt，Mac 用 `xcrun devicectl device copy from --domain-type appDataContainer --domain-identifier tw.dylan.wristai --source Documents/push_log.txt` 拿）：App 在前面、App 被關掉（冷啟動）各送一次測試推播 → 收到、對到身分、CallKit report ok，之後上線回報。第一次（1.1.304、沒有記錄）沒反應，原因不明。還沒驗：真的通話打進來、Angelina／13 Pro Max、Android（要 Firebase）。
- 付費開發者團隊確認（Claude，Mac，2026-11-30）：Team ID 還是 PBG6YY45S2（免費團隊升級，不用換、App 不用刪重裝）；描述檔一年（到 2027-11-30）、有 aps-environment。來電推播的 iOS 程式在 Mac 建置成功（模擬器＋實機）；主機部署 bak26（talk 29、push 5、admin_http 通過）。**等使用者建 APNs 金鑰放 ~/dylan-local/push/ 才會真的推。**還沒裝手機。
- **來電推播：App 關掉也會響**（Claude Windows，2026-11-30；HANDOFF 最後一節）：主機 `push.py`＋`/v1/talk/push`（talk_test 29、push_test 5 通過）；Android FCM（模擬器驗過：App 被關掉、推播叫醒 → 系統來電響、對方取消 → 停）；iOS PushKit → CallKit（Mac 已建置成功、主機已部署 bak26；付費團隊就是原本的 PBG6YY45S2，不用換）。**等使用者**建 APNs 金鑰、Firebase 專案（步驟在 HANDOFF）。沒有金鑰設定時主機不送推播，其他照舊。
- 付費開發者團隊確認（Claude，Mac，2026-11-30）：Team ID 還是 PBG6YY45S2（免費團隊升級，不用換、App 不用刪重裝）；描述檔一年（到 2027-11-30）、有 aps-environment。來電推播的 iOS 程式在 Mac 建置成功（模擬器＋實機）；主機部署 bak26（talk 29、push 5、admin_http 通過）。**等使用者建 APNs 金鑰放 ~/dylan-local/push/ 才會真的推。** 1.1.304（一年描述檔）已裝 iPad、Angelina（使用者同意，2026-11-30）；iPhone 13 Pro Max 連不到（CoreDevice 4016），還是 1.1.295。
- **來電推播：App 關掉也會響**（Claude Windows，2026-11-30；HANDOFF 最後一節）：主機 `push.py`＋`/v1/talk/push`（talk_test 29、push_test 5 通過）；Android FCM（模擬器驗過：App 被關掉、推播叫醒 → 系統來電響、對方取消 → 停）；iOS PushKit → CallKit 程式寫好，**還沒在 Mac 建置**。**下一步（Mac）**：Xcode 換付費團隊後建置 iOS；部署主機（push.py 是新檔，setup.sh 已會複製）；使用者建 APNs 金鑰、Firebase 專案（步驟在 HANDOFF）。沒有金鑰設定時主機不送推播，其他照舊。
- Fold5 已裝 Android 1.1.298（對講｜即時切換；使用者同意，2026-11-30）；已請 iOS session 做即時模式切換。
- iOS「對講｜即時（測試版）」（Claude，Mac，2026-11-30，照 Android 1.1.298）：通話畫面分段切換（UserDefaults `talk_input` ptt／live，換模式先停收音）；即時＝「開始即時」一直聽、停頓送一句（原本逐句流程），「停止」；看門狗每 3 秒（辨識停了且不在保留、出錯、或 10 秒內有音量但 12 秒沒新字 → 重開，log「TalkLive」；2 分鐘內 3 次 → 停、切回對講、狀態列顯示「即時對話不太穩定，已切回對講模式（按住發話）」）。模擬器驗過切換、狀態字、按鈕，以及（這台 Mac 沒麥克風 → 辨識開不起來）看門狗重開 3 次後切回對講並顯示說明。**真機一直聽、停頓送出、卡住重開要驗。** 1.1.300 已裝 iPad、iPhone 13 Pro Max、Angelina（使用者同意，2026-11-30；Angelina 終於從 1.1.183 更新）。
- Android（Claude Android session）：FEATURES.md 加「隱私：資料去哪裡」；遠距對話「對講｜即時（測試版）」切換＋看門狗（卡住重開、不行就切回對講）。模擬器驗過；**iOS 要照做**；還沒裝 Fold5。
- Fold5 已裝 Android 1.1.293（台語即時翻譯經大D的主機；使用者同意，2026-11-30）；已請 iOS session 重新部署主機、做 iOS。
- 主機部署 bak25（Claude，Mac，2026-11-30）：`/v1/asr`（台語一句辨識，Breeze）；talk 28、admin_http 5、jobs、stun、fetchurl 通過；8765／STUN 起來了。
- iOS 台語即時翻譯（Claude，Mac，2026-11-30，照 Android）：`HostTaigi.swift`（狀態、refresh、recognize、Segmenter：16 kHz、噪音自調門檻、靜 0.7 秒一句、最長 15 秒、< 0.4 秒不算、留開口前 0.3 秒）；`LiveCaptions` nan-TW 走切句＋主機（先「…」再換成文字再照中文翻）；`TranslateLangs` nan → 中文、名稱「台語（經大D的主機）」；`LangSheet(hostLangs:)` 最上面一列＋可用狀態＋限制說明；頁尾改台語說明；遠距對話我的語言台語時當國語。模擬器（Mac mini 沒有麥克風 → debug 音檔餵入）＋正式主機驗過：選台語、狀態「可用」、切句後主機辨識正確（約 1.3 秒）、填回字幕。翻譯模擬器不能做；**真機說台語要驗**。1.1.295 已裝 iPad、iPhone 13 Pro Max（使用者同意，2026-11-30）；Angelina 連不上（CoreDevice 4000／4016），還是 1.1.183。
- Android＋主機（Claude Android session）：即時翻譯可以說台語（經大D的主機，`POST /v1/asr`），選語言時顯示可用狀態與限制。**主機要在 Mac 重新部署；iOS 要照 HANDOFF 最後一節做。** 還沒裝 Fold5。
- 新增 `交接/FEATURES.md`（App 功能總覽，Claude Android session，2026-11-30）：Codex 不知道有對講機功能 → 使用者要一份隨時更新的功能文件。AGENTS.md 加規則：功能有變就同一個 commit 更新它。
- iOS 接上系統通話（CallKit；Claude，Mac，2026-11-30，照 Android 1.1.287 Telecom）：`TalkCallKit.swift`。撥出：開好房 → CXStartCallAction（撥號中）→ 對方加入 → 接通；來電：App 不在前面時報給系統（系統來電畫面），App 在前面用 App 自己的來電畫面；來電不響了 → 未接；系統／藍牙／車上的接聽、拒接（decline）、掛斷 → RemoteTalk；結束原因對應 remoteEnded／unanswered；一般電話打進來 → 保留（停收音、不播），通話畫面「通話保留中（一般電話）・點這裡繼續」，按那條或發話鍵恢復。App 關著時收不到來電要 PushKit（付費開發者計畫），沒做。模擬器沒有 CallKit（請求回錯誤 1）→ 通話照常；驗過撥出→接通→對方掛斷「對方已掛斷」不受影響。**系統通話畫面、保留、藍牙要真機驗。** 1.1.290 已裝 iPad、iPhone 13 Pro Max（使用者同意，2026-11-30）；Angelina 經 Wi-Fi 傳檔失敗兩次（CoreDevice 3002／IXRemote 7），還是 1.1.183。
- Fold5 已裝 Android 1.1.287（Telecom 通話架構；使用者同意，2026-11-30）；已請 iOS session 做 CallKit。
- Android（Claude Android session）：遠距對話改走系統的通話架構 Telecom（撥出、來電通知、接聽／拒接、一般電話插進來時保留＋繼續）。模擬器驗過；藍牙／車上按鍵、鎖定畫面要真機驗；iOS 對應 CallKit。還沒裝 Fold5。
- Fold5 已裝 Android 1.1.285（使用者「更新兩邊的版本」，2026-11-30）；已請 iOS session 更新 iPhone／iPad。
- Android（Claude Android session）：通話要音訊焦點、整通保持通話模式（無聲音軌），回應 Hermes 稽核報告。模擬器驗過；一般電話打進來時的暫停要真機驗。
- 主機部署 bak24（Claude，Mac，2026-11-30）：撥號／鈴聲時間邏輯（presence wait／live、RING 60 秒、reason、一對一、decline）；talk_test 28、admin_http、jobs、stun、fetchurl、talkcore 17 項都通過；8765／STUN 起來了。
- iOS（Claude，Mac，2026-11-30）照 Android 1.1.277–281：(1) 一次按住發話＝一則（`RemoteTalk.Press`、`pressUpdate`、`finishPress`，用 talkcore `PttText.join/joinTranslations`；按住中一個泡泡、每 0.6 秒更新同一則；放開送一次，原聲從按下前 0.2 秒剪到放開）；(2) 上線回報第一台主機帶 wait=20＋live、來電有變馬上再問；撥出 60 秒沒接 → 「對方未接聽」；結束原因（對方拒接／對方已掛斷／對方未接聽）；拒接帶 decline；沒接通的撥出留在通話記錄（`TalkStore.Talk.outcome`，紅字＋回撥）。(3) Xcode：TalkCore 改成獨立的 aggregate target（Dylan 依賴它），改了 talkcore 第一次建置不會再用舊框架。模擬器＋假主機驗過：拒接 → 「對方拒接」＋記錄；來電同一秒就響；拒接送 decline；沒人接 61 秒結束「對方未接聽」。**一次按住一則要真機驗**（模擬器麥克風壞）。還沒裝手機。
- Android＋主機（Claude Android session）：對講機一次按住＝一則訊息；撥號／鈴聲／接通／掛斷的時間修正（來電馬上響、60 秒未接聽、拒接與掛斷告訴對方、未接通記錄、重撥 3 秒）。**主機要在 Mac 重新部署；iOS 要照 HANDOFF 最後兩節做。** 還沒裝 Fold5。
- Fold5 已裝 Android 1.1.276（對講模式：按住發話、音量條；使用者同意，2026-11-29）；已傳訊息請 iOS 照做。
- iOS 對講機模式（Claude，Mac，2026-11-29，照 Android 1.1.274–276）：通話中間改成發話鍵 `PushToTalkKey`（按住＝`RemoteTalk.pttDown` 開新一段辨識；放開＝`pttUp` 再聽 0.6 秒後停，還在說的那句變定稿照原本流程送出）；按鍵上方音量條 `MicLevelBar`（`LiveCaptions.micLevel`，-60～0 dBFS，青／綠／橘）；遠距對話不再每次存翻譯記錄；用詞：按住發話／放開結束、按住按鈕發話／發話中…放開結束／對方發話中…、呼叫中…、對講模式提示。另修兩個會讓 App 閃退的地方：模擬器開回音消除會讓音訊服務逾時（模擬器不開、也不用 .voiceChat）；麥克風格式是 0 Hz／0 聲道時 installTap 會丟例外 → 先檢查，顯示「麥克風打不開」。模擬器驗過：按住鍵變綠、字變「放開結束」，放開回來、不閃退。**模擬器麥克風壞掉（0 Hz），真的辨識、音量條、對方發話中…要真機驗。** 1.1.278 已裝 iPad（使用者同意，2026-11-29）；iPhone 13 Pro Max 還是連不到（CoreDevice 4016）。
- Android（Claude Android session）：遠距對話改成按住說話、放開送出，加音量條；不再每次開麥克風就存一筆翻譯記錄。模擬器驗過按住／放開；**真的收音、音量條要在 Fold5 驗**；iOS 要照做。車機維持點一下開關。
- Fold5 已裝 Android 1.1.271（共用 ChatStore、離線聊天清單；使用者同意，2026-11-29）。
- iOS 改用 talkcore 的 ChatStore（Claude，Mac，2026-11-29）：TalkGroups.swift 只剩把 ChatStore 接到 SwiftUI（watch → @Published）和 `IOSChat`（ChatPlatform：URLSession、聊天記錄檔、UserDefaults 已讀與清單、NaturalLanguage 偵測、Apple 翻譯排進 `GroupTranslateHost`）。talkcore 加：ChatPlatform.readGroups／writeGroups（清單存手機，沒網路也看得到）、refresh 時連不上的主機的聊天室先留著、公開的 suspend 函式加 @Throws（Swift 才接得到錯誤，不然會閃退）；jvmTest 16 項通過。GroupTranslateHost 只掛一個在 DylanApp（掛兩個時被蓋住的那個跳出的系統視窗會吃掉點擊）；模擬器不翻譯（只會跳「不支援」視窗）。模擬器＋假主機驗過：清單同步（預覽、未讀）、打開群組、長輪詢收到新訊息、送出（主機收到 lang）。還沒裝到手機；真機翻譯要驗。
- iOS 改用 talkcore 的 ChatStore（Claude，Mac，2026-11-29）：TalkGroups.swift 只剩把 ChatStore 接到 SwiftUI（watch → @Published）和 `IOSChat`（ChatPlatform：URLSession、聊天記錄檔、UserDefaults 已讀與清單、NaturalLanguage 偵測、Apple 翻譯排進 `GroupTranslateHost`）。talkcore 加：ChatPlatform.readGroups／writeGroups（清單存手機，沒網路也看得到）、refresh 時連不上的主機的聊天室先留著、公開的 suspend 函式加 @Throws（Swift 才接得到錯誤，不然會閃退）；jvmTest 16 項通過。GroupTranslateHost 只掛一個在 DylanApp（掛兩個時被蓋住的那個跳出的系統視窗會吃掉點擊）；模擬器不翻譯（只會跳「不支援」視窗）。模擬器＋假主機驗過：清單同步（預覽、未讀）、打開群組、長輪詢收到新訊息、送出（主機收到 lang）。1.1.270 已裝 iPad（使用者同意，2026-11-29）；iPhone 13 Pro Max 連不到（CoreDevice 4016），沒裝。真機翻譯要驗。
- talkcore 第二步（Claude Android session）：聊天的狀態與網路（ChatStore）也共用；Android 的 TalkGroups 只剩平台部分，模擬器驗過。**iOS 要實作 ChatPlatform、改用 ChatStore（HANDOFF 最後一節）。** Fold5 已裝 1.1.268（使用者同意）。
- iOS 改用共用的 TalkCore（Claude，Mac，2026-11-29）：Mac 裝了 JDK 21（Homebrew openjdk@21，使用者同意）；`TalkCore.xcframework`（release）連進 Dylan target，Xcode 多一個「Build TalkCore」步驟（talkcore 有改才跑 Gradle，平常一行 up to date）。刪掉 Swift 的重複：TalkEcho.swift、sendLang 規則、群組／訊息 JSON 解析、存檔／讀檔／合併、預覽、系統訊息、時間、日期分隔、未讀、排序、連續訊息、聊天室標題。talkcore 加：loadGroups／saveGroups、withTranslation、讀 iOS 舊存檔（譯文欄位 translated）、Swift 用的 ChatFormat(text:nickname:)；jvmTest 12 項通過。iOS 舊資料一次搬家（鍵 id@base → base|id、聊天記錄檔、已讀）。模擬器驗過：舊資料搬過來後聊天清單、預覽、時間、已讀、群組聊天室（系統訊息、日期分隔、左右泡泡）都跟之前一樣。1.1.267 已裝 iPad（使用者同意，2026-11-29）；iPhone 13 Pro Max 當時連不到（unavailable），沒裝。
- 共用程式 talkcore（Claude Android session）：Kotlin Multiplatform 模組，遠距對話的資料／JSON／存檔、語言規則、回音比對、聊天清單與聊天室的字都只寫一份；Android 已改用、模擬器驗過。**iOS 要在 Mac 上建 TalkCore.xcframework、刪掉 Swift 重複的、改用共用的（HANDOFF 最後一節）。** AGENTS.md 加了規則：兩邊都要的邏輯寫在 talkcore。
- iOS（Claude，Mac，2026-11-29）照 Android 1.1.264：對話頁改通訊軟體架構——分頁「好友｜聊天 · 未讀｜通話 · 未接」、右上齒輪＝「我的」整頁；好友頁最上面自己（點了到我的）、搜尋（好友＋群組 > 3）、可收合「群組 · n」「好友 · n」；`ChatsTab`（一對一＋群組照最後一則排，預覽翻好的、群組加「名字：」、時間、未讀數、邀請卡）；聊天室別人在左（36pt 頭貼、群組才有名字、時間在泡泡右下）、自己在右（時間在左下）、同一人 3 分鐘內只第一則有頭貼名字、日期分隔；`TalkGroups.sync`（沒打開的聊天室 wait=0 拉新的，不算已讀）、打開時與每次長輪詢都標已讀到最新。模擬器＋假主機驗過（好友頁、聊天清單 2 個聊天室與未讀、群組／一對一聊天室排版、打開後未讀清掉、齒輪我的）。模擬器的 local_ai_url 之前被測試蓋成假主機位址，已改成 http://127.0.0.1:8765（這台 Mac 的大D的主機）。還沒裝到手機。
- Android（Claude Android session）：對話頁改成通訊軟體架構（好友｜聊天｜通話＋齒輪「我的」；聊天清單照最後一則排、預覽、未讀數；聊天室左右排版、日期分隔）。模擬器驗過、已推；iOS 要照 HANDOFF 最後一節做；還沒裝 Fold5。
- 主機（Claude，Mac，2026-11-29）：合併 codex/mac（到 c6fe342；正式主機原本已是 Codex 部署的 bak22）＋Android 的訊息 lang，部署 bak23；talk_test 26、admin_http、jobs、stun、fetchurl 都通過，8765／STUN 起來了。
- iOS（Claude，Mac，2026-11-29）照 Android 1.1.220–226：(1) 打的字帶語言 `TalkGroups.sendLang`（群組／一對一聊天、通話中打字；不顯示簡碼標籤），10 個例子對過規則；(2) 通話雙方可以同時說話：麥克風 `.voiceChat`＋`setVoiceProcessingEnabled`（回音消除）、有回音消除或戴耳機就播放中照樣辨識（`LiveCaptions.talkDuplex`）、我說話時對方原聲 30%、排超過 2 句只唸翻譯、`TalkEcho.swift`（照 Android，7 個測試例子通過）；模擬器沒有回音消除 → 照舊播放時不聽；(3) 「離線」（在手機上處理）改「本地」、語言標籤「線上」改「未下載」、AI 模式「本地」；好友的「離線」不變。**還沒驗（要真機）**：兩支手機同時說話、喇叭回音、回音比對有沒有誤吃真話、藍牙。還沒裝到手機。
- Android（Claude Android session）：遠距對話雙方可以同時說話（以前播對方的話時麥克風送靜音）：通話音訊模式＋回音消除、播放走通話聲道、我說話時對方原聲轉小、回音文字比對（`TalkEcho`）。模擬器驗過音訊模式；**要兩支真手機驗**；iOS 要照 HANDOFF 最後一節做。還沒裝 Fold5。
- Android＋主機（Claude Android session）：訊息帶語言簡碼（傳送端偵測打的字的語言放進 lang；使用者說簡碼不用顯示，畫面標籤已拿掉）。**主機要在 Mac 重新部署才會存傳送端的 lang（舊主機相容）；iOS 要照 HANDOFF 最後一節做。** 模擬器驗過、已推；還沒裝 Fold5。
- Android（Claude Android session）：車機（Android Auto）「對話」分頁：好友撥打、來電接聽／拒接、掛斷、麥克風；通話中的麥克風前景服務（`TalkCallService`）；群組翻譯同時翻好互相蓋掉的修正。模擬器驗過、已推；還沒裝 Fold5、沒在真的車上試。
- iOS（Claude，Mac，2026-11-29）：翻譯 → 設定的語言下載照 Android：最上面「已下載可用的語言」（每個語言一列、我說的語言標籤、✓ 離線翻譯／翻譯模型、✓ 離線辨識），下面「離線翻譯模型」（目前使用＋已下載，每列「已下載」或「下載」→ 系統 prepareTranslation 下載視窗；「下載其他語言…」；刪除要到 iPhone 設定；iOS 沒有「只用 Wi-Fi」開關）。模擬器看過版面與下載流程（模擬器不支援翻譯，會顯示失敗）；真機下載還沒驗。
- iOS（Claude，Mac，2026-11-29）：修「對話中的翻譯要等到下一則訊息才出現」：`@Published` 在值寫入前就通知，`onReceive` 裡馬上 `takeTranslations()` 拿到舊的（空的）佇列 → 改成 `DispatchQueue.main.async` 再拿（群組／一對一聊天、通話中都修）。模擬器沒有 Apple 翻譯，要真機驗。
- macOS 總覽的次要欄新增「軟體版本」模組，顯示各平台最近確認版本與本機 macOS 管理 App 版本。Swift 8 項測試通過；平台建置或安裝確認後需更新版本清單。
- macOS 檢討總覽字級並統一層次。狀態／姓名／關鍵用量 18 pt，卡片 15 pt，正文 14 pt，輔助資訊 12 pt。已比較改版前後，確認深淺色及 930 × 820 pt 最小視窗。
- macOS 遠距對話移至主要第三整排，左為即時連線數、中為好友及群組統計、右為儲存和連線明細。已用正式主機資料驗證不同視窗寬度。
- macOS 主要區下方改為三欄，次要模組直向排列，使用者與配對裝置各自獨立。已用 50 筆資料在三種寬度驗證免捲動。
- macOS 主要區顯示現用語音辨識／語言模型名稱，STUN 補用途、預設 UDP 3478 與外網可達性未檢測的說明。資源卡改名「Mac 開機至今」，與後台及模型計時區分。已驗證正式主機資料與深淺色。
- macOS 收合主要卡片與視窗空間，使用者右欄加寬，姓名和用量重點提高至 16 pt，狀態用較大的文字搭配燈點。已驗證深淺色和 50 筆清單。
- macOS 主要區使用三欄兩列等寬卡片。上排為服務燈號，下排為系統資源，兩排共用欄線、各排等高。已驗證 930 和 1150 pt 寬度。
- macOS 主要區加入運作時間、儲存空間與記憶體，右欄使用者、配對裝置改用各自的連續清單。每份 50 筆測試資料仍可放入最小視窗，整頁免捲動。
- macOS 保留上方整寬主要燈號，次要及使用者改為下方左右欄，依內容分配。正式資料與離線均已驗證 930、1050、1280 pt 寬度。
- macOS 主要區的後台、模型與 STUN 改為大型紅黃綠燈號，搭配符號及狀態文字。正式資料已驗證淺色、深色與免捲動版面。
- macOS 總覽分主要、次要、使用者三區。主要列後台、模型與 STUN。次要集中資源及功能資訊，工作佇列由報告卡開啟。使用者區並列個人與配對裝置。已讀正式主機資料驗證免捲動排版。
- 正式主機已部署 codex/mac@7e1ea02。server.py 與 talk.py 已備份為 bak22。首次 bootstrap 失敗，重新載入後模型就緒、STUN 正常，管理 App 已成功讀取整合使用者總覽。
- macOS 使用狀態改為以使用者為主，整合配對裝置、上線／離線／未連結、通話與文字聊天活動、今日 token 和可篩選的個人明細。已驗權限、多裝置合計、房間去重及 930 × 680 pt 版面。正式主機已部署並驗證使用者端點（bak22）。
- macOS 與主機新增 AI 用量第一版，含本機模型逐次輸入與輸出、工作彙總、日期／功能／使用者篩選、裝置歸屬及歷史保留。假主機 HTTP、Swift 客戶端與排版驗證通過。正式主機已部署並驗證用量端點（bak22）。
- macOS 管理 App 新增工具列外觀切換：跟隨系統、淺色、深色，記住選擇。已驗證兩種外觀渲染、Swift 測試與 DMG。
- macOS 免捲動總覽分成系統狀態與使用狀態。後者顯示遠距對話、線上人數、報告與飲食工作及配對裝置。手機端翻譯無主機用量資料，卡片明確顯示此狀態。已驗證 930 × 660 pt 版面、Swift 測試及安裝包。
- macOS 管理 App 改用深藍綠底、薄荷綠大D標誌的專用圖示。App 與 DMG 已重新建置，簽署與 DMG 驗證通過。
- iOS（Claude，Mac，2026-11-29）：群組成員名單（點聊天室副標題或 ⋯ →「成員」）、建立者移出／收回邀請、remove 系統訊息、被移出時群組、聊天室和表單自動關掉、分享 ID 新文字。模擬器＋假主機驗過非建立者名單、被移出流程；**建立者按「移出／收回邀請」的畫面還沒在模擬器實際點過**（API 與 Android 一樣，主機測試通過）。主機已部署 bak21（含 remove、Codex 的 stats／activity）。1.1.217 已裝 iPad、iPhone 13 Pro Max（使用者同意，2026-11-29）；Angelina 還是 1.1.183。
- Android＋主機（Claude Android session）：群組成員名單、建立者移出成員／收回邀請（`/v1/talk/groups/<gid>/remove`，talk_test 22 項）。**主機要在 Mac 上重新部署才有 remove；iOS 要照 HANDOFF 最後一節做。** Android 模擬器驗過、已推；1.1.207 已裝 Fold5（使用者同意），已傳訊息請 iOS session 部署主機、做 iOS 成員名單。
- macOS 第一階段完成：launchd 狀態、啟動／重新啟動保護、錯誤紀錄。Swift 隔離測試 5 項通過，App 已建置、簽署並啟動。正式服務僅唯讀查狀態，未實際重啟。下一項是免重複輸入存取碼。
- macOS「遠距對話」加入通話中、文字聊天室、上線者明細，管理者可確認後結束通話。已驗證權限、活動過期、群組訊息保留、Swift 用戶端及 930 × 580 pt 版面。已重包 DMG。這兩個端點已由 Claude 部署於 bak21。
- macOS 第 4～6 項已完成：模型切換、裝置權限／停用、工作刪除確認、管理者遠距對話統計、大D品牌圖示與 DMG。隔離假主機、Swift 端對端與 930 × 580 pt 版面驗證通過，DMG 已掛載檢查。統計端點已由 Claude 部署於 bak21。
- macOS 第 2、3 項完成：用本機主機設定免手動輸入存取碼，前景每 8 秒更新主機、模型、工作及裝置，保留手動連線與 ⌘R。8 項 Swift 測試通過；正式主機記錄確認 App 自動連線並完成兩輪更新。
- macOS 第一階段完成：launchd 狀態、啟動／重新啟動保護、錯誤紀錄。Swift 隔離測試 5 項通過，App 已建置、簽署並啟動。正式服務僅唯讀查狀態，未實際重啟。
- Android 1.1.198（Claude，Android session，Windows 上 `D:\AI_RUN\voiceAI-claude` 是 main 的 worktree；`D:\AI_RUN\voiceAI` 留給 Windows Codex 的 `codex/claude-integration`）：群組邀請、一對一聊天、通話中打字與貼圖、群組翻譯偵測語言。已推、模擬器驗過；1.1.199 已裝到 Fold5（使用者同意，2026-11-29）。
- 合併 Codex 的 macOS 主機管理 App（`macos/`，`bash macos/build-app.sh`）；主機 /v1/health 多兩個時間欄位，已部署。
- 群組邀請要接受、一對一聊天、通話中打字與貼圖、群組翻譯修正（主機＋iOS，1.1.186 已推、主機已部署 bak19）。
- 群組（打字、貼圖、位置、群組通話）、通話翻譯修正、記錄頁照 Android、已下載的語言清單（iOS 1.1.178）。
- Android 1.1.180、1.1.181：群組、成員名單「我」。

## 下一步／待使用者決定
- 2026-11-29 裝 1.1.205（使用者同意）：iPad、iPhone 13 Pro Max 已裝；Angelina 連不上（還是 1.1.183）；iPhone X IPA 已給。描述檔 12/3～12/5 到期。
- 可以跟進：iOS 群組成員名單自己顯示「我」（跟 Android 一樣）。

## 還沒驗證
- macOS 正式主機兩張時間卡的畫面，以及切到背景後停止輪詢的實際畫面，尚未手動核對。
- 真機：通話翻譯、通話中打字、兩支真手機直連、3 人以上群組通話、真 GPS、健康連結。
- App 不在前景時的來電：程式做好了（見上面「來電推播」），等金鑰設定與 iOS 建置。

## 注意
- 真主機上有一筆測試留下的通話身分「iPhone 17e」（ID D5HP-MTM3），使用者還沒決定要不要清。

- 2026-12-08 voiceAI 推廣網站 bluemagpie.app 已部署「網站建置中」，HTTPS 與 HTTP 轉址已驗證。後續更新及復原見 [VPS 部署交接](WEBSITE.md)。
