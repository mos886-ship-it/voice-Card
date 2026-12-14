# V2 Android 模擬版逐頁對照

2026-12-13，Windows MSI，隔離工作樹 f94b/voiceAI。以使用者提供的新版「藍鵲大D-Codex交接包.zip」內 預覽頁/index.html 為唯一視覺基準，SHA-256 見 V2VisualTest。App 使用原生 Compose。HTML 只在 androidTest 的隔離 WebView 讀取，外部字型與網路被攔截。截圖對照只取手機內容，不重繪網站外框與作業系統狀態列。比較時停用原稿動畫，把系統安全邊距留給手機處理。左原稿、右原生，同一台 API 37 手機模擬器，376 × 640 dp，繁中。

## 01 今天

> 2026-12-14 使用者改版今天頁（一眼一件事、淺藍大卡、安靜清單、無紅徽章），本節為舊版比對，已不適用；新規格見 HANDOFF「V2 今天頁與通知」。

[首屏](today.png) · [內容底部](today-end.png) · [中央扇形](today-fan.png)

- 版面與間距。修正問候卡與回診卡少折一行、摘要卡上移、底欄安全邊距差異、扇形下緣和關閉鈕裁切。最終逐張核對標題、卡片、底欄、按鈕與行數。原生文字光柵化、筆畫、陰影和邊框取整仍有細微差異，不主張像素完全相等。
- 顏色。paper #F6EFDC，navy #141C2D，frameGold #C79A1E，frameRed #CE5B64，frameAzure #4E94B5，frameGreen #4E9A76，line #C4B48C。卡片圓角 18，摘要 14。
- 圖示。原始 C1 PNG、dad-contacts、records、center、food、mine、bulletin-board、say、photo、recording-report、translate SVG。保留原稿本身的文字符號。
- 文案。繁中使用原稿的回診、餐次、群組與徽章範例。這些是本機展示用情境，尚未全面連動帳號資料。四個扇形動作有路由測試，尚未逐一驗收到舊功能完成。
- 其他尺寸、英韓排版、動態字級與實際資料狀態另驗。先前功能試作的其他分頁未經本流程不能視為已驗收。

## C2 爬梯子・骰子（新畫面，無原稿圖）

[爬梯子揭曉前](C2/draw-ladder-before.png) · [走線中](C2/draw-ladder-during.png) · [揭曉後](C2/draw-ladder-after.png) · [骰子進行中](C2/draw-dice-rolling.png) · [骰子結果](C2/draw-dice-result.png)

- 2026-12-13 Windows Claude，同一台 API 37 模擬器，繁中，由 `V2DrawSimulationTest` 在流程中截圖（`files/draw-*.png` 用 adb 取回）。規格照 `V2_LADDER_DICE.md` 第 5 節，元件用活動頁現有的 `Panel`／`Act`。
- 已看過：揭曉前不畫橫槓、上下遮住；走線與 talkcore `Draw.path` 同一規則，走到的結果跟下方文字一致；骰子結果排名與加擲點數。
- 未驗：英韓、其他尺寸、大字、深色。

## 重跑

以 -PdylanSimulationBuild=true 建置 app:assembleDebug 和 app:assembleDebugAndroidTest，僅在指定 Android 模擬器安裝兩個測試成品。用 PowerShell 7 執行下列命令，核對預覽壓縮檔與 HTML 雜湊後才會擷取畫面。輸出同寬圖，需目視核對，測試完成本身不代表視覺一致。

```powershell
./tools/v2_compare.ps1 -Serial emulator-5554 -Archive "$env:USERPROFILE\Downloads\藍鵲大D-Codex交接包.zip" -Screen today
```

## 02 建議

[首屏](suggest.png) · [手錶與投票](suggest-358.png) · [投票與家庭](suggest-730.png) · [家庭與登山](suggest-1080.png) · [登山與飲食](suggest-1410.png) · [飲食與羽球](suggest-1740.png) · [羽球與佈告](suggest-2020.png) · [頁尾](suggest-end.png)

- 版面與文案。依原稿七張卡的次序與文字，四個篩選依寬度換行。修正標題字型、說明虛線框、按鈕間距與逐卡累積高度差。原生排字、陰影、虛線節距仍有細微差異。
- 顏色與圖示。延用第 1 頁圖示和 Logo 行。生活、確認、群組分別用 frameAzure／frameRed／frameGreen，佈告欄編輯標籤依原稿改為 goldSoft 搭 #7A5A06。保留預覽文字內的符號。
- 互動。已驗篩選、延後投票不扣件數、投票後扣件、切頁保留與重送防重。使用者不會收到真通知。卡片是預覽的合成情境，回覆與提醒狀態只在本機，並未連結正式帳號與排程。舊流程中手動新增的待發布草稿仍保留原有審核入口，該狀態尚未視覺驗收。

## 03 佈告欄

[首屏](bulletin.png) · [置頂與美食](bulletin-380.png) · [美食與登山](bulletin-770.png) · [投票](bulletin-1150.png) · [頁尾](bulletin-end.png)

- 版面、間距與文案。使用原稿的說明、四篇合成貼文、成員範圍和按鈕。校正作者與標籤欄寬、標籤文字顏色、日期換行、照片漸層方向、木框及圖釘位置。對照仍見原生陰影、字形邊緣、底紋與圓點渲染細差。
- 圖示與顏色。dad-bulletin-board、C1 和五個底欄角色。木框 #7C4A21、內框 #A9713A、軟木 #E3B878、置頂金框 frameGold、貼文依群組使用 frameAzure、frameGreen、frameRed。
- 模擬器驗證群組篩選和按讚／取消。既有合成活動有實際貼文時仍沿用原本的活動貼文檢視，此狀態以及從留言進入的頁面尚未完成視覺對照。

## 04 聯絡人・群組

[首屏](groups.png) · [380](groups-380.png) · [760](groups-760.png) · [頁尾](groups-end.png)

左原稿、右 Compose。修正待處理副標橫排、好友群摘要截斷、角標字色與分區間距。376×640 繁中對照，字型、邊線與陰影仍有細微渲染差。範例名單為合成資料，另列本機模擬群組。

## 05 聯絡人・好友

[首屏](friends.png) · [380](friends-380.png) · [760](friends-760.png) · [1140](friends-1140.png) · [頁尾](friends-end.png)

左原稿、右 Compose。調整邀請標題下緣與頁尾按鈕間隔，沿用群組的雙行列、操作按鈕與名單框。376×640 繁中，字形與卡片陰影仍有渲染差異。邀請為預覽範例，接受不會新增正式好友。QR 為本機模擬識別碼。

## 06 建立群組

[首屏](create.png) · [380](create-380.png) · [頁尾](create-end.png)

修正標題字型、聯絡人亮起、藍色標籤折行及原稿執行後補上的釘選文字。376×640 繁中仍有細微字型與陰影差異。底部接既有三步建群表單，表單無對應原稿，不計入對照。

## 07 加入群組

[首屏](join.png) · [120](join-120.png) · [頁尾](join-end.png)

修正 QR 字形裁切、首張卡片高度、隱私說明折行、標籤與次按鈕高度。376×640 繁中，字形垂直位置與陰影有細微差。空清單顯示合成範例，確認僅記錄範例狀態。有待處理邀請時用本機群組資料，輸入群組編號只篩選本人有效邀請。尚未接 QR 掃描及 LINE。

## 08 群組首頁

[首屏](grouphome.png) · [400](grouphome-400.png) · [800](grouphome-800.png) · [1200](grouphome-1200.png) · [1450](grouphome-1450.png) · [頁尾](grouphome-end.png)

修正發起活動副標與摘要的換行、提醒按鈕字級、活動狀態標籤顏色及歷史活動列高。376×640 繁中有細微字形和陰影差。家庭範例從群組清單「我們這一家」進入，提醒僅關閉範例，改期與取消僅更新原稿說明，無對外通知。範例詳情與地點暫接活動清單；本機群組使用目前成員可見的活動資料，保留管理、對話和群組佈告入口。

## 09 發起活動

[首屏](initiate.png) · [350](initiate-350.png) · [700](initiate-700.png) · [1000](initiate-1000.png) · [1200](initiate-1200.png) · [頁尾](initiate-end.png)

修正樣本標題字級、卡片行高、回診樣本換行及模組按鈕寬度。376×640 繁中對照仍有字型與陰影差。草稿依身分、群組保存，發布接既有活動表單，帶入類別和指定成員模式。時間投票、訪客連結、模組執行、複製來源和正式通知未接。

- 2026-12-13 Windows Claude 重跑（C4 時發現）：原生側模組清單最後多一顆「爬梯子・骰子」、計數 6／7 → 6／8，是 C2 照 `V2_LADDER_DICE.md`「加在各樣本模組清單最後」刻意加的，原稿沒有；350、700、1000、1200 四張因此往下位移。原稿側與首屏、頁尾不變。

## 10 活動詳情

[首屏](activity.png) · [400](activity-400.png) · [800](activity-800.png) · [1200](activity-1200.png) · [1600](activity-1600.png) · [2000](activity-2000.png) · [2400](activity-2400.png) · [2800](activity-2800.png) · [3200](activity-3200.png) · [頁尾](activity-end.png)

修正樣本四欄、主卡標題及間距、名單換行、清單勾號、地圖路徑與圖釘。取用原稿 SVG 及七組合成資料，預設聚會樣本 376×640 繁中對照，字形、陰影、圖釘仍有微差。切換七樣本保留本頁出席、清單及投票。其餘六樣本未逐圖驗收。提醒、定位、導航、照片、費用及主辦操作僅模擬，未連正式帳戶或裝置。深度頁依序接續，原稿範例資料仍為繁中。

## 11 騎乘儀表

單人 [首屏](ride.png) · [400](ride-400.png) · [800](ride-800.png) · [1200](ride-1200.png) · [1600](ride-1600.png) · [頁尾](ride-end.png)

群組 [首屏](ridegroup.png) · [400](ridegroup-400.png) · [800](ridegroup-800.png) · [1200](ridegroup-1200.png) · [1600](ridegroup-1600.png) · [頁尾](ridegroup-end.png)

固定初始一秒的 376×640 繁中原稿與 Compose。修正路線符號、速度高度、排行高亮、距離數值對齊、區間比例和排行列高。Emoji、字寬、陰影與小圖曲線有細微渲染差異。模擬器以合成值逐秒更新；可切換模式、趨勢、心率分享、暫停及二次確認結束。感測器、手錶、廣播、落隊提醒、熱量記錄與多人 GPS 皆未連線，感測器入口暫接「我的」。

## 12 登山儀表

單人 [首屏](hiking.png) · [350](hiking-350.png) · [700](hiking-700.png) · [頁尾](hiking-end.png)

群組 [首屏](hikinggroup.png) · [400](hikinggroup-400.png) · [800](hikinggroup-800.png) · [1200](hikinggroup-1200.png) · [1600](hikinggroup-1600.png) · [頁尾](hikinggroup-end.png)

初始合成步道資料依預覽頁載入後計算，943 m、68%、11 分鐘。修正海拔欄位、分段長條、攻頂按鈕、排行間距與提醒線。376×640 繁中仍有字形和小圖渲染微差，隊伍位置文字沿用原稿密集排列。語音回報、提醒、打卡、手錶與定位皆為模擬。

## 13 羽球記分板

左為交接包原始 HTML，右為 Android Compose。固定 376 × 640 dp、繁中、模擬計時 24:10。單人 [首屏](ball.png)／[球場與得分](ball-400.png)／[熱量與六週勝場](ball-800.png)／[頁尾](ball-end.png)。群組 [首屏](ballgroup.png)／[球場](ballgroup-400.png)／[排行前段](ballgroup-800.png)／[排行中段](ballgroup-1200.png)／[排行末段](ballgroup-1600.png)／[輪替與操作](ballgroup-end.png)。

- 初版大比分偏小，球場標記及提示垂直位置偏移，kcal 和第 10、11 名折行。已調整字級、位置、寬度、排行起點與輪替間距，重截確認。
- 字型筆畫、數字基線、球員陰影和 emoji 還有渲染差異。截圖只覆蓋載入狀態。比分變更、切換、輪替、結束後重置另用流程測試。
- 原稿文字寫 3 人下一輪上場，原稿 JS 實際移動 2 人。照稿保留文字及操作，3 號場不動。僅合成資料，不寫入真實佈告、健康紀錄，不錄音、不收費。

## 14 高爾夫記分卡

左原稿、右 Android Compose，376 × 640 dp 繁中，時間固定 1:38:24。單人 [第 8 洞](golf.png)／[四張數據卡](golf-400.png)／[前後九洞](golf-800.png)／[頁尾](golf-end.png)。群組 [四小組](golfgroup.png)／[成員](golfgroup-400.png)／[團體賽](golfgroup-800.png)／[個人排行 1](golfgroup-1200.png)／[2](golfgroup-1600.png)／[3](golfgroup-2000.png)／[4](golfgroup-2400.png)／[節奏](golfgroup-2800.png)／[獎項](golfgroup-3200.png)／[費用與操作](golfgroup-end.png)。

- 原稿載入後動態差點指數為 9。初版頁首過寬、推桿按鈕低約 15 dp，團體與費用說明換行造成下移。調整頁首、洞號區、字級與卡框繪製順序。原稿的推桿框本身延伸到右邊界，保留按鈕位置。
- 尚有字形、文字基線、漸層及個別換行差異。僅本機記分，GPS 碼數、語音、通知、佈告、獎金及費用都是示範，沒有真實廣播或交易。

## 15 家庭平安頁

左交接包原稿、右原生 Compose，獨立模擬器繁中 376 × 640 dp。媽媽 [首屏](family.png)／[週報](family-400.png)／[重要日期](family-800.png)／[通話](family-end.png)。本人 [首屏](familyme.png)／[週報](familyme-400.png)／[重要日期](familyme-800.png)／[回報](familyme-end.png)。

- 初版日期欄寬、字級讓回診說明少換一行，通話卡提早約 20 dp。調整後三筆日期、通話卡、本人回報按鈕位置已對齊。Logo 行與家人列可分別切換，保留不同成員選項。字重、陰影及部分字距仍有渲染差異。
- 獨立頁測試包含妹妹、小芬、本人、媽媽切換與重新解碼，儲存採群組模組。原稿週報與回診均為合成樣本，語音與視訊只有示意文字，不建立通話。

## 16 聚餐深度頁

左原稿、右原生 Compose，376 × 640 dp 繁中。單人 [訂位與投票](dinner.png)／[忌口](dinner-400.png)／[分帳及熱量](dinner-800.png)／[打卡](dinner-end.png)。群組 [票數](dinnergroup.png)／[忌口](dinnergroup-400.png)／[彙整](dinnergroup-800.png)／[到店](dinnergroup-1200.png)／[分帳](dinnergroup-1600.png)／[提醒](dinnergroup-2000.png)／[頁尾](dinnergroup-end.png)。

- 修正忌口摘要強調色、付款狀態粗體與付款按鈕位置，仍有字重、換行、emoji 及漸層差異。第 6 筆預覽用 dinner 代號，避免誤接發起頁的第 6 張自訂活動。
- 樣本在獨立 V2Workspace 使用 DinnerModule，票數基準取原稿統計，付款由合成主辦人確認；未連接真實支付、餐廳、相機與通知。忌口顯示沿用原稿合成清單，不能據此公開真實個人資料。

## 17 回診照顧頁

左交接包原稿、右原生 Compose。376 × 640 dp 繁中。單人 [叫號](care.png)／[用藥與清單](care-400.png)／[醫囑](care-800.png)／[提問](care-end.png)。群組 [叫號](caregroup.png)／[分工](caregroup-400.png)／[提醒](caregroup-800.png)／[同步](caregroup-end.png)。

- 原稿開啟後重新計算 9 位、36 分鐘。初版進度條下偏 5 dp，藥名偏粗，已調整間距、號碼單位及字重，保留原稿用詞。仍有字形、陰影與強調字級差異。
- 模擬資料經 CareModule，按更新每次前進 3 號，候診中按同步只顯示提示，不送出資料。無實際醫療建議、錄音、叫號連線或通知。未確認的 AI 模擬醫囑不對其他家人顯示。

## 19 聯絡人・對話（2026-12-14 優先整合）

376 × 640 dp，左為交接包的 chat、右為原生 Compose。[頁首](chat.png)／[最近對話](chat-380.png)／[訊息](chat-760.png)／[頁尾](chat-end.png)。

- 首輪待確認卡白底、首顆大按鈕太短、最近對話偏高、翻譯換行。第二輪已修底色、高度與翻譯，首顆按鈕文字仍垂直置中。第三輪改靠上、調整泡泡圓角與頭像，仍有陰影、字重、分隔線末端與少量像素差異。
- 首次示範沿用原稿合成對話。已有模擬好友或群組時按存檔呈現；點列開啟該對話，沒有把原稿的台語翻譯當成語音或自動翻譯測試。既有聊天室內的輸入、回覆、貼圖與收回沿用 V2Chat。

## 19 聊天室
[原稿與聊天室](chatroom.png) · [實際模擬收發](conversation-active.png)

原稿僅有清單下方的對話區。右圖獨立開啟後標題上移，新增返回與貼圖控制，自己送出的泡泡靠右、使用奶油底。已調整首則間距及長串訊息定位。字型、陰影和翻譯分隔線仍有差異，未認定整頁一致。

翻譯分隔線已改成原稿虛線，清單和內頁共用。新增[往回讀收到新訊息](conversation-unread.png)。

## 20 語音與 21 視訊（手機接通後延伸頁）

原預覽 27 頁只有通話入口。使用者同意以紙卡與配色延伸。左邊為 HTML 對話頁入口，右邊為 Compose 接通後狀態。依使用者指示，接通後改為全螢幕，移除 Logo 行與 App 分頁，保留原稿卡片線條和字色。接通畫面無一對一原稿。Android 系統列隱藏與復原另由模擬器測試確認。

- [六人語音](voicecall.png) · [單人語音](directvoice.png)。首版六人第六列部分被裁，縮減列距，376 × 640 已可同時顯示六列。
- [六人視訊](videocall.png) · [單人視訊](directvideo.png)。多人兩欄，兩人上下排列。以合成頭像代替影像。觸碰格子放大，再點還原。
- 重拍使用 tools/v2_compare.ps1 的 voicecall、directvoice、videocall、directvideo。僅限隔離模擬器。

### 全螢幕通話字幕
語音白卡、視訊深色字幕區，放在成員和操作列之間。發言人姓名與色點對應成員。點雙語依序切原文、譯文，再回雙語。A+ 放大、A− 還原，字幕 × 關閉。本通話切換模式或縮小後保留選擇。
字幕每五秒輪換一位遠端合成成員，台語例句使用 TaigiChat，其餘使用固定對照句。這些畫面僅驗證合成字幕。

### 通話辨識接線驗收
V2CallSpeech 將合成的暫時結果與定稿交給 LiveCaptions 共用的 CaptionEngine，電話頁只讀辨識後的狀態。舊版 RemoteTalk 和 V2 共用 TalkCaptionGate。合成例句仍帶固定譯文，畫面不可作為音訊辨識成功的證據。測試端可透過 V2Shell 的 audio 參數注入指定房間、單一遠端成員的 V2SyntheticAudio。需 Android 13 以上、權限及本機辨識服務。未提供權限時顯示離線辨識不可用，不請求權限、不改用網路。這輪未啟用麥克風。
