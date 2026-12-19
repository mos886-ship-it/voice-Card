# 給小福的 S1 後端需求（2026-12-20 起）

規則不變：都吃 X-Account-Token、限群組成員、群組封存 409「已封存，只能查看」、一對一 400；回錯誤用既有格式 `{error:"中文"}`。

## A24（2026-12-19 哈哈）：活動深度專頁七頁改吃真活動資料（Dylan 定案：七頁全部接真資料）

背景：App 現在七個活動深度頁（騎乘儀表、登山儀表、羽球記分板、高爾夫記分卡、聚餐深度頁、回診照顧頁、家庭平安頁）只有設計稿示範資料；Dylan 決定七頁全部改成真活動／真群組資料，App 入口在「真的 S1 活動詳情」（依活動 sample 顯示「開啟〈樣本〉深度頁」）。下面是一個 event 一份 `deep` 狀態，欄位形狀盡量沿用 App 示範頁用到的欄位，方便兩邊對照。

共用：
- `GET /v1/talk/groups/<gid>/events/<eid>/deep` → `{deep:{schema:1, updated_at:<ms>, <module>:{…}}}`；只回這場活動 sample 對應的那一塊（dinner / hiking / cycling / badminton / golf / care；custom 目前不回）。活動不存在 404「找不到這個活動」；封存團允許 GET。
- 寫入：`POST /v1/talk/groups/<gid>/events/<eid>/deep/<module>/<action>`（下方逐項）；成功一律回 `{deep:{…更新後該 module 區塊}}`；寫操作封存團 409、一對一 400；要主辦人／群 owner 的寫入非本人 403「只有主辦人或群管理者可以操作」；涉及自己的資料（心率、回報、記分等）成員可寫，物件裡記 `by`（contact）與 `at`（ms）。
- 明細帶 `contact`（帳號 ID）＋`name`（顯示名稱，App 直接顯示）；App 端會 fallback 顯示 contact。

### 1) badminton（羽球記分板，P1 先做）
`deep.badminton`：
```
{ doubles:true, target:21, best_of:3, court:"3 號場", venue_fee:0,
  matches:[{id, round:1, game:1, court:1, sides:{a:["<contact>","<contact>"], b:[…]},
            score:{a:[21,18], b:[18,15]}, ends:[{a:21,b:18}], serving:"<contact>",
            done:false, created_at, ended_at?}],
  roster:[{contact, name, played:2, wins:2, points:14, resting:false}],
  next_round:{ sides:{a:[…], b:[…]}, resting:[…] } | null }
```
動作：`POST …/deep/badminton/setup {target?, best_of?, court?, doubles?}`（host/owner）；`POST …/deep/badminton/score {match_id, side:"a"|"b", points?:1}` → 加分、達 target 且差≥2/3局2勝時該局結束、`ends` 追加、`matches[].score` 更新、`roster` 的 played/wins/points 由伺服器重算並回新 `next_round`（或 needs_rotation）；`POST …/deep/badminton/end {match_id}`；`POST …/deep/badminton/next {sides:{a,b}, resting}`（host/owner 定下一輪出賽與休息）；`POST …/deep/badminton/venue_fee {amount}`。

### 2) dinner（聚餐深度頁，P1）
`deep.dinner`：
```
{ reservation:{at, party_size, place, held_until, by, at_updated} | null,
  dietary:[{contact, name, tags:["素食","不吃牛"], note}],
  polls:[ 同 A23 polls 形狀，另加 scope:"dinner" ｜ 點餐投票沿用 A23 端點即可],
  bill:{ currency:"TWD", total, items:[{id,label,amount}], payers:[{contact,name,amount,paid_at}] },
  checkins:[ 同 A23.5 event photos 形狀 {id,media_id,by,at,width,height,thumb,caption?} ] }
```
動作：`POST …/deep/dinner/reservation {at?, party_size?, place?, held_until?}`（host/owner；at 過期自動視 null）；`POST …/deep/dinner/dietary {tags:[…], note?}`（自己）；`POST …/deep/dinner/bill {items:[{label,amount}], total?, currency?}`（host/owner；total 省略＝items 加總）；`POST …/deep/dinner/paid {amount}`（自己，重繳取代）；`POST …/deep/dinner/checkin {media_id, caption?}`（同 A23.5 photos 驗證）。

### 3) care（回診照顧頁，P1）
`deep.care`：
```
{ clinic, doctor,
  queue:{ current:28, my_number:35, eta_min:14, updated_at, updated_by },
  meds:[{id, name, dose, times:["早","晚"], note, taken_at?}],
  orders:[{id, text, by, at}],
  duties:[{contact, name, role:"陪診", note}],
  reminders:[{id, at, text}] }
```
動作：`POST …/deep/care/queue {current?, my_number?, eta_min?, clinic?, doctor?}`；`…/meds {name,dose,times?,note?}` 新增、`…/meds/taken {id}` 打勾；`…/orders {text}`；`…/duties {contact, role, note?}`；`…/reminders {at, text}`。

### 4) cycling / hiking（騎乘儀表、登山儀表，P2：手錶／GPS 資料）
`deep.cycling` 與 `deep.hiking` 同形狀：
```
{ sessions:[{contact, name, started_at, at,
             speed_kmh?, distance_km?, elevation_m?, climb_m?, summit_pct?,
             heart_rate?, cadence?, power?, slope?, pace?, lag_m?,
             lat?, lon?, active:true}],
  finish:[{contact, name, at, summary:{…}}] }
```
動作：`POST …/deep/<cycling|hiking>/report {speed_kmh?, distance_km?, elevation_m?, climb_m?, summit_pct?, heart_rate?, cadence?, power?, slope?, pace?, lag_m?, lat?, lon?}`（自己；伺服器填 at；可帶 `contact` 限 host/owner 幫別人補）；`POST …/deep/<cycling|hiking>/finish {}`（自己 active:false、摘要進 finish）。

### 5) golf（高爾夫記分卡，P2）
`deep.golf`：
```
{ teams:[{id:"A", name:"A 組", tee_time, hole:7, par:4}],
  players:[{contact, name, group:"A", handicap?, strokes:{ "1":5, "2":4, … }}],
  started_at, ended_at? }
```
動作：`POST …/deep/golf/setup {teams:[{id,name,tee_time?,hole?}], players:[{contact, group}]}`（host/owner）；`POST …/deep/golf/stroke {hole, strokes}`（自己；strokes 是該洞累計桿數）；`POST …/deep/golf/next_hole {team?}`；`POST …/deep/golf/finish {}`。

### 6) family（家庭平安頁，P3，群組常駐）
`GET /v1/talk/groups/<gid>/deep/safety` → `{safety:{statuses:[{contact,name,state:"ok"|"help"|"home"|"unknown",at,message?}], week:["2026-12-14 3 次", …7 天], next_appointments:[{at,title,contact}]}}`；`POST …/deep/safety/report {state:"ok"|"help"|"home", message?}`（自己）；`GET` 只回同群；沒有資料回空陣列＋`state:"unknown"`。

### 優先序
1. **badminton、dinner、care**（一般群最常用，App 先接）→ 2. cycling、hiking（手錶／GPS 回報）→ 3. golf、family。小福可以一段一段上，每段上線通知 App，App 依段接。每段上線請標明 module、欄位與 action 名稱是否照本文件（有增減請寫在回覆）。
