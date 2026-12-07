# WristAI 交接文件

- Mac 整合照片分段回覆與 TURN 時，直連 GET 同時保留 photo_status 與依請求回傳的短效 relay，使用既有 no-store 支援。隔離測試均通過，正式主機未更新。

- Mac 將 65f2a54 的 TURN 路由套到現行 Mac 主機副本時，必須一併套入 139c09f 的 Handler._json no_store 支援。只套 TURN 路由會讓直連 GET 回 HTTP 400。隔離 HTTPS 回歸同時確認原呼叫、兩個成員可取不快取的短效憑證，以及非成員拒絕。
- 主機 `POST /v1/talk/groups/<gid>/photo-status` 回報縮圖和接收選擇；完整照片仍以收件端寫入後的 ACK 為準。iOS 僅通知擴充顯示縮圖時尚未回報，主 App 取得照片邀請後才回報縮圖。自動接收維持預設開啟。

- 照片分兩階段：共用 photo_offer（含最多 2,400 字元的低解析縮圖）、photo_ready（收件裝置允許完整圖）、photo_fetch（點通知後要求喚醒的已授權對端）、既有 photo/ACK。自動收完整照片預設開啟。兩種模式的照片邀請都發可見通知；開啟時背景授權、完整圖可到收件端，關閉時完整圖留在發件端，點通知只開縮圖；明確點下載才允許指定聊天室／發件人／照片。可稍後、拒絕，下載中可取消。發件端收到 ready 前不送完整圖；通知不代表已取得檔案。主機只暫留邀請識別資料最多 24 小時，不存縮圖或完整圖；縮圖由 APNs/FCM 與 WebRTC 傳遞。發件端需可執行或能被系統喚醒；舊端沒有 ready，須與新版一起測。本次不安裝、不上傳商店。

- 照片直連候選版：Fold5 記錄 ICE 曾 CHECKING、FAILED、CLOSED。iOS 已在獨立分支套用 Android c7c5052 共用 `DirectChatConnection` 規則。iOS SDK 背景執行預算仍由系統控制。Mac 需重建 TalkCore.xcframework 並使用獨立 DerivedData 建置。實機以同功能版 1.1.409 先同 Wi‑Fi 再測 Wi‑Fi／4G，兩端記錄 ICE 狀態與照片 ACK。

- iOS 1.1.408 對照 Android 75400e0：聊天照片保留比例並使用卡片內容寬度，短按預覽，長按與縮圖右下方三點共用操作。聊天訊息、群組頁首與錄音詳情共用 48×48 pt 三點按鈕，群組通話間隔 10 pt。錄音分享、匯出、存到 Notion（適用時）、刪除均在更多選單。沿用 407 的聊天重傳、取消、本機刪除、收回及匯出契約。

## iOS 1.1.407 個人候選

- 文字與貼圖持久保留原送件 ID，失敗在同列重傳，使用新版主機去重；已送出後可收回。待傳照片與當下位置可在原列取消，已出網的收據可繼續更新。照片及文字／貼圖可從本機訊息列刪除或由原發件人收回。已收回照片不顯示預覽，收回事件依發件人及照片 ID 套用。
- 收件照片支援單張與多選匯出至系統相簿。照片與訊息選單採 48 pt 觸控目標；Android 後續 1.1.408 的全頁選單細節未納入此版。
- 沿用 Windows 4b90d90 共用 ChatStore／TalkModels。主機已部署 Mac 合成候選 a1158f4，保留照片 APNs／FCM 喚醒。維持 iOS 16.0。符合作品版號與簽章，實機互通和完整 UI 操作仍待驗。

## iOS 1.1.403 候選

- 聊天時間軸合併既有文字及貼圖、照片、當下位置和連續位置。選照片先預覽並確認。30 秒內等收件回執；失敗重傳用同一 ID、時間和本地照片。當下位置同樣單筆入列並依 ACK 更新。連續位置以 session 更新原列，可從列內停止，位置列保留最後一次更新。
- iOS 背景照片由一般 APNs `background` 通知帶聊天室、照片 ID、發送及接收身分。系統給予背景執行機會時，只嘗試接收該已知聊天室的指定照片，寫入後傳 ACK 並加未讀，點通知定位照片。共用主機路由相容 Android FCM，VoIP 保留來電。iOS 主動關閉 App 或系統延後推播時，仍須回聊天室直連或由原列重試。
- 共用 DirectChatPacket 從 Windows 77b6e87 同步。最小 iOS 16.0，個人測試分支；主機改動留在候選分支，背景推播實機及畫面流程待驗。

## iOS 個人候選 1.1.401（2026-12-05）

- iOS 用獨立一般 APNs token 收聊天通知。VoIP token 只收來電。訊息 payload 帶聊天室、收件身分及流水號，通知不顯示聊天內容。前景比對既有已讀及流水號，點通知開聊天室，讀取時清除已送達通知。使用者可從對話設定啟用。
- iOS 的來電與訊息各可選預設或大D內附提示音，內附音可試聽，背景播放交由 CallKit／APNs。好友列可編輯名稱，提供取消、儲存與鍵盤完成。
- iOS 使用 TalkCore 的 DirectChatPacket。照片重編碼 JPEG、保存在裝置，收到 ACK 才解除收件人待傳。定位前景 15 分鐘，使用主機分享名額，座標走直連。小型視訊需各人自行加入才開啟相機與麥克風；離開聊天室或切背景會停止。WebRTC 預協商影音時使用手動音訊，避免開通資料通道前取用音訊裝置。
- iOS 最低 16.0。模擬器已啟動，並以兩個獨立 iOS Simulator 端點測到含影音協商的資料通道可傳封包。簽章實機編譯通過。已部署主機一般 APNs 相容層，部署備份 `~/dylan-local/backup-ios-chat-401-20261205-002852`，HTTP 健康檢查通過。iOS 實機 APNs／相機／音訊及 Fold5 互通待驗。
- 照片分兩階段：共用 photo_offer（含最多 2,400 字元的低解析縮圖）、photo_ready（收件裝置允許完整圖）、photo_fetch（點通知後要求喚醒的已授權對端）、既有 photo/ACK。自動收完整照片預設開啟。兩種模式的照片邀請都發可見通知；開啟時背景授權、完整圖可到收件端，關閉時完整圖留在發件端，點通知只開縮圖；明確點下載才允許指定聊天室／發件人／照片。可稍後、拒絕，下載中可取消。發件端收到 ready 前不送完整圖；通知不代表已取得檔案。主機只暫留邀請識別資料最多 24 小時，不存縮圖或完整圖；縮圖由 APNs/FCM 與 WebRTC 傳遞。發件端需可執行或能被系統喚醒；舊端沒有 ready，須與新版一起測。本次不安裝、不上傳商店。

- Android 照片與當下位置待傳時，原列提供「取消傳送」，失敗時並列「重傳」。取消標記先原子寫入本機，再停止照片分片／背景 WorkManager 或位置重試。已送進網路的資料仍可能收到確認，各收件人確認後照常更新。連續位置維持「停止分享」。既有記錄缺少取消欄位時視為未取消。iOS 需依相同規則接入；文字／貼圖目前直接提交主機，待加入有識別碼的本機送件佇列。

- 主機 `POST /v1/talk/groups/<gid>/photo-status` 記錄實際縮圖回覆及決定（requested、paused、declined）；拒絕是該邀請的終態。直連訊號 GET 對發件者透出各收件人的狀態。完整照片仍以收件端寫入後的資料通道 ACK 為準。iOS 僅通知擴充顯示時不宣告縮圖回覆，主 App 收到或開啟訊息後才能回報。自動接收預設 true，維持舊行為。

## Android 大D的主機首次連線

- Android 內測建置可用未入庫的 Gradle 參數 `dylanDefaultHost` 指定隔離主機的公開 HTTPS DNS origin，設定頁先填該位址；已配對裝置繼續使用保存的來源與裝置授權。建置只放位址。
- 管理者用原有主機認證呼叫 `POST /v1/devices/setup-code` 取得既有的十分鐘一次性配對碼，回應不快取。以 URL 編碼的 HTTPS origin 與配對碼組成 `dylan-play://pair?url=…&code=…`（側載包用 `dylan-local`），私下給本人。不公開連結或憑證，不記錄完整邀請。單點連結在 App 直接交換可撤銷的 Keystore 裝置授權，不要求手填、不跳設定。App 只接受編入的 origin、拒絕 HTTP 或重新導向；有既有配對時保留。舊 QR 流程可照常使用。
- Mac 待確認隔離 HTTPS DNS、部署主機端、使用該 origin 建 Play 候選版並驗證本人 Fold5 的首次開啟邀請。只從商店開 App 時無法知道該裝置是否獲授權，仍需這個一次性邀請。沒有在 App 放共用或正式存取碼。

## Fold5 與 iPad 照片連線診斷

- Fold5 側載 1.1.408 已收到 iPad 文字，實機照片雙向未見送達，Fold5 原列多次失敗。Fold5 WebRTC 日誌出現 ICE CHECKING、FAILED、CLOSED，沒有觀察到 CONNECTED。遇到這種狀態先驗兩端在同一個 Wi‑Fi 且都開啟同個聊天室，再測不同網路，區分協商與 STUN／NAT 可達性問題。既有主機只提供信令及 STUN。
- Android 將 ICE 等待與失敗重試分開。ICE 未完成會保留最多 32 秒，確認失敗可提前重試（至少 3 秒間隔），同時發 offer 使用現有身分順序解衝突。照片發送 45 秒、背景收件 55 秒。移除 15 秒固定重開。Mac 需將 iOS `ChatDirect.swift`／`TalkP2P.swift` 接到 talkcore `DirectChatConnection` 的相同規則，管理 ICE failed 與 disconnected 狀態，再用同版互測。此修正保留端到端直連，網路間無可用路徑時仍可能無法傳送。

- 1.1.409 雙實機重測仍失敗。iPad 與 Fold5 的 ICE 都停在 CHECKING／FAILED，主機照片喚醒和信令 API 回 200，Windows 可收到同一主機的 STUN binding reply。故障位於兩端資料路徑，尚無證據可區分 NAT、Wi‑Fi 隔離、或候選路徑過濾。
- 隔離內測加入可選 TURN/TLS 路徑。用支援 TURN REST auth 的獨立 coturn（建議可達的 TCP 443）配置 relay quota 與使用範圍。大D測試主機以私有程序環境設定 `DYLAN_CHAT_TURN_URL`（`turns:<DNS>:<port>?transport=tcp`）和 `DYLAN_CHAT_TURN_SECRET`。僅對既有聊天室成員及指定查詢回暫時憑證；客戶端只用 HTTPS 對話來源索取，保留既有 STUN。候選由 WebRTC 選擇，照片仍用原本的加密資料通道和 ACK，大D的主機只提供信令和暫時憑證。需由 Mac 配置隔離 HTTPS 入口與獨立中繼，重建 iOS framework，驗收時分別檢查同 Wi‑Fi 直連及阻斷直連的 TURN/TLS 傳送。現場 HTTP 來源與未配置環境不會啟用。

- Windows 隔離測試以 Pion TURN/TLS 和兩端 aiortc 強制 relay-only，驗證現行主機 HTTPS 回應的憑證可建立資料通道、傳送測試圖且收到 ACK。兩端連線 SDP 僅含 relay 候選。此測試驗證協定和主機憑證，下一個驗收點是實機可達的 TURN/TLS 與雙平台所裝同功能版。

## 個人裝置更版第二輪

- 使用者已確認照片照常背景接收並發未讀通知，下載是把已收到的單張或多張照片匯出到手機相簿。Android 1.1.404 支援這兩個入口。
- Android 1.1.407 個人候選版：文字、貼圖先入本機聊天室佇列，尚未提交前或失敗後可以取消，失敗可原列重傳。網路請求進行時會等回覆，避免把主機已接受的訊息當作取消；若回覆遺失，重傳用同一個 32 碼訊息 ID，由新版主機按聊天室與發件人去重。
- 文字、貼圖與照片的「⋮」選單提供「刪除」，只從這台裝置的聊天室移除。自己已送出的文字、貼圖和收到送達回覆的照片可「收回」，原訊息列顯示「已收回」。已匯出至相簿的檔案照常保留。收回照片時停止尚在等待的傳送。 Android 1.1.408 將照片選單放在縮圖下方右側，圖示 20 dp、觸控區 48 × 48 dp。縮圖使用訊息卡內容寬度，保持照片比例；短按預覽，長按開同一選單。 聊天訊息、群組標題及錄音詳情的三點按鈕共用 48 dp 觸控元件，群組頁首和通話鈕間留 10 dp。
- 主機契約：原 POST /v1/talk/groups/<gid>/msg 可加 client，回原有 seq；POST /v1/talk/groups/<gid>/recall 接受 seq 或 photo。文字／貼圖只允許原作者，主機清除原文或貼圖代號並追加排序事件 kind=recall、who=msg:<seq>。照片只記錄發件人與 who=photo:<id>，由接收端依發件人與 ID 套用。talkcore 清除原文及快取翻譯。Android 記住已同步的照片收回標記，排除於預覽和多選。收回同步走現有長輪詢與重開同步，主機受既有聊天保留上限（最長 7 天及每組訊息量）約束。
- Mac 接手：先更新測試用大D的主機，再重建 TalkCore.xcframework。iOS 仍須接入原列選單、持久送件佇列及照片收回；iOS 16 維持。

- Android 1.1.403 起照片與位置混入同一個訊息時間軸，點照片先選圖並確認送出。失敗的照片或當下位置在原訊息按重傳，沿用本機識別和原排序。當下位置以直連封包傳送，收件寫入後回覆；連續位置用同一分享識別就地更新一列，可從該列停止，結束後保留最後位置。照片通知點開會定位到聊天室中的照片。

- Android 1.1.402：文字與貼圖沿用既有聊天同步及未讀推播。照片另以僅含 ID 的 FCM 喚醒接收端，手機在 WorkManager 的短時任務嘗試 WebRTC。發送方和接收方的前後景任務在同一聊天室共用單一信令輪詢。收件手機寫入後回覆收據，才會跳未讀照片通知，點通知開照片清單。
- 照片每個收件者以 ACK 判定「已送出」。30 秒內顯示傳送進度，未收到 ACK 顯示「無法送出」，原照片留在發送端供重試。無網路或無法建立直連時不把照片改傳主機，FCM 實機背景喚醒仍待部署後驗證。

- 第二、三輪合做 Android 1.1.401。聊天室「照片」的 JPEG 重新編碼移除 EXIF，經 WebRTC 直連分塊，每個收件者寫入後回 ACK。待傳照片留在發送裝置，雙方開啟該聊天室時重試。照片與收件狀態只存在裝置。
- 「即時位置」每人各自選擇、預設 15 分鐘；主機只核發 25 秒可續期的分享名額，最多四人。裝置約每 10 秒檢查移動，靜止約 30 秒傳一次，位置與更新時間走資料通道。逾 45 秒沒更新顯示過時，離開畫面、切背景或到期停止。新版 Android 將舊的單次位置發送入口換成這個直連入口；既有訊息仍可閱讀。
- 視訊支援兩或三人成員的前景聊天室。各人自己按加入後才開鏡頭與麥克風，WebRTC 只對同樣已加入的成員送影音，不錄影、不經主機。尚未做跨室或背景響鈴，無 TURN/SFU 中繼。加入視訊不影響既有遠距語音通話功能。
- 新版主機的 `/v1/talk/groups/<gid>/direct` 信令短期放記憶體，只允許現有成員；`location-slot` 只記名額，不接收座標。共用 `DirectChatPacket` 定義手機間封包。現階段只建置 Android，本人真機與 iOS 待後續驗證。

- Android 聊天通知使用獨立 FCM 資料訊息。主機只送給支援的其他成員，推播只帶聊天室、收件身分與流水號，通知不顯示內容。Android 依既有已讀值及流水號去重，背景暫停聊天室標讀；點通知打開該聊天室並沿既有讀取流程清除通知。iOS 需另接一般 APNs，VoIP token 保留給通話。
- Android「對話 → 設定」用系統選音器分別試聽、設定及恢復預設。來電與訊息分開使用通知頻道，系統決定播放、勿擾及權限。主機部署與 Fold5 實際 FCM／鎖屏待驗。

- 未讀訊息通知沿用共用聊天未讀狀態。私訊與群組都要驗證前景、背景、鎖屏、去重、開啟對應聊天室與清除已讀；來電通知維持自己的流程。
- 設定提供來電鈴聲與訊息通知音兩個獨立選項。可試聽、回預設並保留選擇，平台原生鈴聲與通知限制由 Android 與 iOS 各自實作及驗證。

## 個人裝置更版第一輪（Android）

- Windows 在獨立 worktree 的 `codex/android-owner-round1` 以 `c7245e0`／`5b44be3` 為基準。Android UI 與共用斷句由 Windows 先做，iOS 名稱鍵盤、返回及框架重建交 Mac，其他 Claude 工作樹維持各自範圍。
- 好友頁自己的名稱旁新增編輯入口，用既有 `talk_name` 與上線同步。首頁圓鈕改為 94% 不透明加描邊，第一次顯示時短暫呼吸，系統停用動畫時短暫顯示靜態描邊。
- 接續 `3cf1d60`／`f74b002`：Android 13+ 請求低延遲原生標點，既有語音引擎仍可回傳單筆。共用 `CaptionChunker` 優先切出第一個完整句子，保護小數與常見縮寫。文字及有聲時間都穩定 1.1 秒才以停頓提交。若定稿只補句尾標點，更新原字幕行並避免重複送譯或朗讀。固定音檔、引擎回改字詞、跨裝置與首段延遲仍待真實辨識服務比對。
- 主機目前以短效配對碼或配對密碼交換可撤銷的個別裝置憑證，Android 以 Keystore 保護存取碼。要免手動輸入可沿用短效配對連結；要在首次啟動零操作，仍需指定隔離主機和專屬裝置的核發交付方式。禁止在候選包內放正式憑證。
- Drive 既有 Google 授權流程使用 `drive.file`。Fold5 側載包與 Play 包分別使用既有側載及 Play 套件／簽章；是否已在 Google Cloud 登記與測試帳號授權，須以該 Console 和實際帳號核對。

## iOS 對應 Fold5 圓弧與遠距好友介面（2026-12-04）

- 手機導覽維持 iOS 16.0。圓弧與三個 Hub、遠距對話共用既有頁面與選擇值。功能與子分頁可逐層回上一層、保留畫面，房子可回主頁；換角落由設定或橫拖主鈕。使用 SF Symbols、UIKit 觸覺回饋和 Reduce Motion。
- 首頁右上用 WatchConnectivity 既有狀態和 AVAudioSession 路由顯示手錶、耳機、麥克風。iOS 耳機圖示反映目前音訊路由。
- 遠距「我的」從對話圓弧齒輪進入；好友操作在同一列。群組預設收合，搜尋群組可獨立切換。現有使用者先前保存的群組展開偏好保留。
- 好友 QR 用 Core Image 高錯誤修正及既有 Logo 資產，沿用 AVFoundation QRScanner。掃到合規 ID 只填欄位，仍需確認邀請。UIKit 分享使用 PNG，另附 ID。模擬器相機顯示不可用。
- 共用的遠距對話邏輯沿用 talkcore。未修改 Android 功能程式或正式環境。

## Android 遠距對話好友清單

- 好友清單頂部一列放小頭像、名稱、搜尋及加好友。搜尋欄在同列展開，關閉清空查詢。群組預設收合、整列標題可切換，搜尋時顯示符合的群組並可另行收合。

## Android 首頁頂部排版

- 三種裝置圖標固定位置，以綠點表示連線、灰色斜線表示未連線，錄音中的麥克風另加主題色底。輔助使用會讀出裝置及狀態，點圖標可查看詳情。

- 快錄和總覽共用日期與右上裝置狀態。音訊裝置連線由 Android 回呼更新，麥克風用實際手機錄音路由判斷使用中；切換收音來源會短暫提示。耳機圖標表示 Android 偵測到可用裝置。裝置名稱和手錶電量只在點開時顯示。

- 快錄及總覽讓問候內文使用整行。英文長句與較大系統字級可換行，快錄設定鈕與日期排在同一行。今日回顧的統計說明可換行，並對齊同排卡片高度。

## Android 掃 QR 碼加好友

- QR 碼中央使用大D既有的圓形標誌，縮圖、放大和分享共用同一張圖。使用高等級錯誤修正，中央徽章含底色只佔五個模組寬，保留定位角與白色留邊。

- 頁首及對話設定的「我的 ID」顯示 QR 碼縮圖。點 ID 或縮圖開啟共用放大畫面，可用系統分享 QR 的 PNG 與 ID 文字。

- 遠距對話 → 好友 → 加好友。用 Google Play 服務掃 QR 碼，讀到 8 碼英數好友 ID（可在中間帶連字號）就填入原欄位。仍要點「加好友」才送出，對方接受後才成為好友。只有已取得 ID 才可顯示「我的 QR 碼」。QR 內容是原本的公開好友 ID，邀請通話連結則走既有的通話邀請入口。

## Android 圓弧主鈕

- 子分頁點逆時針箭頭回到功能層選單時，保留目前分頁內容。再點一次回到首頁選單，弧內房子可直接回首頁。

- 遠距對話的個人資料、語言與播放設定從對話圓弧的齒輪進入，沿用原設定內容。好友頁的個人資料摘要保留顯示，頁首保留可分享的 ID。

- 圓弧展開與收合均顯示所在位置圖標。主頁或功能層用該頁圖標，子分頁層用子分頁圖標。點主鈕切換展開與收合，回首頁仍由弧內房子圖標操作。

## Android 麥克風與辨識中控（2026-12-03）

- 硬體收音用 `MicrophoneControl` 獨占租約。手機錄音與飲食共用 PhoneRecordingService；遠距對話的原聲由 TalkAudio 持有；獨立翻譯（含大D的主機台語）持有自己的租約。同時錄音翻譯、遠距對話字幕只收指定來源提供的 PCM。離線音檔轉錄及語言能力查詢使用各自的音檔或查詢介面。
- `RecognitionRounds` 由主執行緒管理輪次與重開資格；每輪只結束一次，停止取消舊工作，延遲回呼依輪次忽略。音訊位元組綁當輪輸出管線。連續錯誤三次依既有線上辨識偏好換引擎。即時對話只處理最終降級，重建由 LiveCaptions 單獨負責。
- 偵測到的聲音結束 4 秒或一輪持續 8 秒無文字進度會在背景嘗試重連，未就緒 8 秒也重連。重試狀態與錯誤碼留在診斷紀錄。字幕停止時才顯示可採取的下一步，錄音仍在進行時明確告知。門檻以原音能量（外部 PCM）或系統回呼判定，仍須以實機驗證。重連保留已顯示字幕及手機錄音。
- 單元測試涵蓋重複結束、舊回呼／重啟、一般安靜、短句後無結果、持續有聲無字幕及租約互斥。Fold5 密集發話、鎖屏、藍牙切換、錄音與通話互切尚待驗證。
- PCM 補餵實驗：外部收音按連續位元組位置放進每次字幕工作階段的記憶體緩衝（16 kHz 單聲道 PCM 最多 12 秒）。關閉辨識 pipe 時仍可收原音。未定稿輪次故障後從舊起點重餵可用資料，已定稿則從未寫入 pipe 的位置接著送。超過容量從最舊仍可用的位置接續，缺口留在診斷紀錄。pipe 寫入位置是本機進度，系統辨識器沒有提供聲音與輸出文字的精確對應。因此已定稿輪內送進 pipe 但尚未轉成文字的尾段仍可能遺漏。重播不影響遠端原音播放，以 Fold5 實際辨識與通話驗證為準。
- 譯文朗讀：Speaker 在加入 TTS 佇列前發佈新的播放世代。純翻譯的辨識器在播放時關閉，舊世代的暫時／定稿／重開回呼都不採用。播完 300 ms 後恢復。手機原音檔持續錄，手機字幕及獨立台語辨識避開朗讀時段。此版本手機喇叭朗讀時講的話可能要等朗讀結束再說，尚未導入全雙工回音消除。

更新：2026-11-17

## 一句话

**預設（使用者手機 Galaxy Z Fold5）：** 手錶按「錄音」→ 停止後錄音自動傳到手機 → 轉成 m4a 存進三星「錄音機」（`Recordings/Voice Recorder/`）→ 通知「點此開啟錄音機」→ 使用者在錄音機按「轉錄」「摘要」，由 Galaxy AI 處理。

**自動報告（有填免費 Gemini API Key 時，優先）：** 存進錄音機之後，再把錄音（16kHz/32kbps m4a）上傳 Gemini Files API → Gemini 直接聽錄音，一次產出報告 + 分說話者逐字稿 → 推摘要回手錶 + 手機通知「會議報告完成」。上傳的檔案用完立刻刪除。模型 `gemini-3.8-flash`，額度用完（429）自動改用 `gemini-3.5-flash-lite`。不需要手機的語音辨識，也不限 Android 13。

**選用（只填 Claude API Key 時）：** 系統語音辨識 → Claude 整理報告 → 摘要推回手錶。

### 為什麼不直接呼叫 Galaxy AI（2026-11-17 調查）
- 三星沒有開放 Galaxy AI 給第三方 App 呼叫的公開 API。
- Google ML Kit GenAI（Gemini Nano，免 Key、離線）只支援 S25 / S26 / Z Fold7 / Flip7 之後的機型，**Z Fold5 不在名單**。
- 所以在 Fold5 上用 Galaxy AI 的唯一方法是交給三星自己的「錄音機」App（Transcript Assist，支援繁中、分說話者、摘要需登入三星帳號）。每場會議要在錄音機手動按兩下。
- 若之後換到支援機型，可改用 ML Kit GenAI Prompt API（`com.google.mlkit:genai-prompt`）做全自動離線報告。

## 目前狀態

| 項目 | 狀態 |
|---|---|
| `gradlew :app:assembleDebug :wear:assembleDebug` | ✅ 編譯通過（2026-11-17） |
| 模擬器：轉 m4a 存進 `Recordings/Voice Recorder/` + 通知 | ✅ 12 秒測試檔 → 101KB m4a，系統讀得到長度 12.2 秒 |
| **Fold5 真機：匯入 → m4a 存進錄音機 → 錄音機列出 → Galaxy AI 轉錄** | ✅ 2026-11-17 實測，繁中轉錄正確、自動標「語者 1」（摘要需三星帳號，未測） |
| 單元測試 `gradlew :app:testDebugUnitTest` | ✅ 8/8（WAV 檔頭、分段數、報告解析、空 Key 檢查、三星錄音標記 ×2） |
| 模擬器：手機 App 匯入音檔 → 重採樣 → 系統語音辨識（線上） | ✅ 12 秒中文測試音檔辨識成功，走到報告步驟（缺 API Key 停下，符合預期） |
| 模擬器：手錶錄音 → 存檔 → 找不到手機時保留並可重送 | ✅ |
| 手錶 → 手機實際傳輸（Data Layer） | ❌ 模擬器未配對（需 Wear OS App + Google 帳號），要真機驗證 |
| **真機：手錶錄音 → Data Layer 傳到手機 → 存進錄音機 → 手錶顯示結果** | ✅ 2026-11-18，Galaxy Watch Ultra（SM-L705F, API 36）+ Fold5，29 秒錄音全自動跑通 |
| 轉檔速度 | ✅ 29 秒錄音 1.1 秒（修正前 13.7 秒），一小時約 2 分多 |
| Gemini 報告：上傳端點、錯誤處理 | ✅ Fold5 用假 Key 實測，Google 回「API key not valid」，App 顯示「Gemini API Key 無效，請到設定重新貼上」 |
| Gemini 報告：用真的 Key 產生報告 | ✅ 2026-11-18 13:38 Fold5 實測：上傳 6 秒 + gemini-3.8-flash 串流 8.5 秒，全程約 17 秒產生完整報告（標題、摘要、重點、逐字稿）。503 時會自動換 `gemini-3.5-flash-lite` |
| 手錶錄音 → 手機 Gemini 報告 → 手錶摘要卡（完整流程） | ✅ 2026-11-18 13:44 真機實測：30 秒錄音，手機收到後約 21 秒出報告，手錶摘要卡已由使用者確認 |
| 分說話者記錄 | ✅ 2026-11-18：Prompt 加強說話者辨識規則 + 報告新增「與會者」表格；逐字稿頁有說話者面板（發言占比、點名字改名，名字存 meta.json `speakerNames`，報告／分享／手錶摘要都會換成名字）。Fold5 實測：單人錄音正確判為 1 人；2 分 36 秒的雙人談話節目正確分出 A（主持）／B（來賓），換人時間點正確，上傳＋分析約 23 秒 |
| 商業化 UI（手機 + 手錶） | ✅ 2026-11-18 模擬器截圖驗證：首頁、詳情（報告 / 逐字稿）、設定、啟動畫面、App 圖示、手錶待機 / 錄音中 / 失敗 / 摘要卡 |
| Claude API 實際呼叫 | ❌ 尚未用真的 API Key 跑過 |
| Release（R8 混淆）版本 | ❌ 沒測，Jackson/anthropic-java 可能需要 keep 規則 |
| 長會議（4～6 小時）：手錶分段 AAC 邊錄邊傳 + Gemini 分段分析 | ✅ 2026-11-18 真機實測（用 20 秒分段 / 60 秒分析段加速測試）：4 分 29 秒錄成 14 段，中途手機收不到時分段留在手錶、修好後自動補傳且順序正確；錄音中已先分析 4/5 段，停止後約 1 分鐘出完整報告；分段直接接成 m4a 存進錄音機（1.6MB，長度正確）。⚠️ 真實 5 分鐘分段 / 30 分鐘分析段、以及數小時的耐久（電量、熄屏）尚未實測 |
| 手機錄音（`PhoneRecordingService`） | ✅ 2026-11-18 Fold5：3 分 07 秒手機錄音，停止後約 1 分鐘出報告 |
| 手錶遙控手機錄音（手機鎖屏） | ✅ 2026-11-18 Fold5 鎖屏 + 未開「顯示在其他應用程式上層」：手錶按「用手機錄音」→ 全螢幕通知直接開啟透明畫面 → 前台啟動麥克風服務（不用解鎖、不用點）→ 手錶顯示「手機錄音中」→ 手錶按停止，34 秒錄音有正常音量（RMS 3123，無削波） |
| 自動整理通話錄音（`CallRecordingWatcher`） | ✅ 2026-11-18 模擬器：模擬電話 App 在 Recordings/Call 新增錄音 → 約 8 秒內自動匯入成「通話」會議；App 在背景連續兩通都各匯入一次；App 被強制停止期間的錄音，下次開 App 會補匯入。Fold5 尚未開啟此功能（需使用者在設定開啟並允許讀取音訊）|
| 單元測試 | ✅ 14/14 |

## 架構

```
手錶 wear/                         手機 app/
─────────────────                  ─────────────────────────────────
MainActivity  按鈕 錄音/停止
RecordingService 前台服務
  AudioRecord 16kHz mono PCM → WAV
  └─ PhoneLink ── ChannelClient ──→ AudioReceiverService  存成 meetings/<id>/audio.wav
                  /wristai/audio/<id>   └─ ProcessMeetingWorker (WorkManager)
                                             0. VoiceRecorderExporter  WAV→m4a 存進三星錄音機 + ReadyNotification
                                                （沒填 Claude Key 就到此為止，狀態 EXPORTED）
                                             1. SpeechTranscriber  每 120 秒一段辨識 → transcript.txt
                                             2. ReportGenerator    Claude → report.md
PhoneMessageListenerService ←─ MessageClient ─┘ 3. WatchNotifier    進度 / 摘要
  /wristai/status   進度文字
  /wristai/summary  標題+摘要 JSON → 手錶震動並顯示
```

`shared/`：協議常數（`WristAiProtocol`）、音訊格式（`AudioSpec`）、WAV 讀寫（`WavFile`）、AAC 邊錄邊壓 / 解碼 / 不重編碼串接（`AacCodec`）、手錶摘要模型（`MeetingSummary`）。

### 長會議（4～6 小時）設計（2026-11-18）

```
手錶 RecordingService                         手機
AudioRecord → AacWriter（48kbps，約 22MB/小時）
每 5 分鐘一段 pending/<id>__<seq>__<樣本數>__more|end.m4a
  └─ PhoneLink.sendPending ── /wristai/seg/<id>/<seq>/<樣本數>/<more|end> ──→ AudioReceiverService
       手機存好後回傳 1 byte 確認，手錶收到才刪檔                             └─ SegmentAssembler
       失敗：留在手錶，20 秒後重試；手機重新連上也會自動補傳                       解碼、依序接進 audio.wav（重複/亂序都安全）
                                                                                 狀態 RECORDING → 最後一段到齊改 RECEIVED
                                                                          ProcessMeetingWorker
                                                                            錄音中：LongMeeting 先分析已滿 30 分鐘的段
                                                                            錄完：分段直接接成 m4a 存錄音機（不重編碼）
                                                                                  → 剩下的段 → Gemini 合成報告
```

- **手錶空間**：開始錄音前至少要 100MB，錄音中剩不到 30MB 會自動停止並傳送（已錄的都保留）。正常情況手錶上只有正在錄的那一段；手機整場不在身邊時 6 小時約 130MB。
- **為什麼要分段給 Gemini**：6 小時的逐字稿約 7 萬字，超過 Gemini 一次能輸出的長度。每 30 分鐘一段（`LongMeeting`，結果存 `gemini/chunk_<k>.txt`，可斷點續做），前段認出的說話者名單（代號、名字、聲音特徵）帶給下一段讓代號一致，最後用純文字把各段筆記合成報告。超過 1 小時的會議逐字稿時間用 h:mm:ss。
- **WorkManager 10 分鐘上限**：每開始新的一段前檢查，這次任務跑超過 5 分鐘就排接續任務。免費額度每分鐘次數用完（429）會等 40 秒再試 3 次。
- **AAC 每段開頭的補零**：路徑裡帶了每段的 PCM 樣本數，手機解碼後把多出來的開頭靜音切掉，接起來不會累積時間誤差。
- **測試用設定（沒有 UI）**：手錶 `shared_prefs/wristai_watch.xml` 的 `segment_seconds`、手機 `shared_prefs/wristai_settings.xml` 的 `gemini_chunk_sec`，可改短加速測試。**測完要刪掉**。

## 關鍵決定與原因

- **手機和手錶的 applicationId 都是 `com.example.wristai`。** Wear Data Layer 只在「同 applicationId、同簽名」的 App 之間傳資料。兩個 APK 必須用同一個簽名金鑰（debug 版預設就是同一把）。
- **錄音檔用 ChannelClient 傳**，不用 MessageClient（MessageClient 上限約 100KB，錄音 1 分鐘就約 1.9MB）。
- **語音辨識用手機系統的 `SpeechRecognizer` 讀檔案**（`EXTRA_AUDIO_SOURCE`），不用 API Key，但**需要 Android 13+**。先試離線辨識，失敗再用線上辨識。要換成 Whisper / 雲端 STT，只需換掉 `SpeechTranscriber.transcribeChunk()`。
- **Claude API 不接受音訊輸入**，所以必須先轉文字再給 Claude。
- **WorkManager 單次任務上限 10 分鐘**，所以辨識每跑約 7 分鐘就存進度並排接續任務。長會議可以做完，App 被殺也能從斷點繼續。
- **Claude 模型 `claude-opus-5-5`**，用官方 Java SDK（`com.anthropic:anthropic-java`），用串流（長逐字稿不會逾時）、自動重試 4 次，並開啟 server-side fallback（被安全分類器拒絕時自動改用備用模型）。
- **API Key 由使用者在手機 App 的設定欄輸入**，存在本機 SharedPreferences，不寫在程式碼裡。
- **手機 App 需要麥克風權限**：雖然只是辨識檔案，系統語音辨識服務仍要求呼叫方有 RECORD_AUDIO，否則回 `ERROR_INSUFFICIENT_PERMISSIONS`（模擬器實測發現並已修正）。
- **三星錄音機只列出帶「錄音標記」的檔案**（Fold5 實機查出）：錄音機只認 m4a 的 `moov/udta/smta` 裡有 `saut` box 的檔案（它自己錄的、Galaxy Watch 同步來的都有）。沒有這個標記，就算放在 `Recordings/Voice Recorder/` 也不會出現；檔名、擁有者 App、取樣率都不是原因（對照實驗排除）。`SamsungRecordingTag` 在轉檔後補上這個標記，只改檔尾的 moov，不動音訊資料。三星錄音機改版後若又不列出，先比對新版錄音檔的 udta。
- **匯出格式 48kHz / 128kbps AAC**：跟錄音機自己錄的一致，Galaxy AI 轉錄是用這個格式驗證的。
- **免費 API 選 Gemini**（使用者要求免費）：Google AI Studio 免費方案、不用信用卡，而且能直接收音訊（Claude API 不收音訊）。代價：免費方案的內容會被 Google 用於改進產品（App 設定畫面有寫明），每日次數有限。用 REST `generateContent` + Files API，只靠 Android 內建 HttpURLConnection/org.json，不加依賴。Google 新推 Interactions API，但官方說 generateContent 仍完整支援。
- **轉檔迴圈不能每輪等待輸出**：送資料時用 timeout 0 把輸出全部取走，只有送完後才等。原本每輪等 10ms，一小時會議會超過 WorkManager 10 分鐘上限。
- **手錶連電腦**：Galaxy Watch 只能 Wi‑Fi 無線偵錯。配對埠以 `adb mdns services` 裡 `_adb-tls-pairing` 顯示的為準（使用者看到的可能是連線埠），配對後再 `adb connect <IP>:<連線埠>`。
- **電腦連不到手機 / 手錶的 Wi‑Fi（2026-11-18）**：有些 Wi‑Fi（公司、訪客網路）會阻擋裝置互連，ping 回「目的地主機無法連線」、`adb mdns services` 也是空的。解法：開 Fold5 行動熱點，電腦和手錶都連上去；手錶 IP 用 `adb -s <手機> shell ip neigh` 查（swlan0 介面），無線偵錯的埠號改變時可以掃 30000–49999 找開著的埠。手錶螢幕一關，無線偵錯常會自己斷：請使用者停在「無線偵錯」畫面再連。手錶 Wear OS 5 不支援藍牙除錯。
- **Fold5 是雙螢幕**：`adb exec-out screencap` 要加 `-d <display id>`（`dumpsys SurfaceFlinger --display-id` 查）。
- **手機重新連上時手錶自動補傳**：`PhoneMessageListenerService.onCapabilityChanged`，不用手動按重送。
- **模擬器的離線辨識不支援 zh-TW**，會自動退回線上辨識；線上辨識輸出可能是簡體、有同音錯字，Claude 會依上下文修正並一律用繁體輸出。

## UI 設計（2026-11-18 商業化改版）

品牌風格：深空藍底 + 青→藍→紫漸層（`Brand` 物件，手機 `app/.../ui/theme/Color.kt`、手錶 `wear/.../ui/theme/Brand.kt` 數值一致），固定深色主題，不跟系統動態取色。

**手機（3 層）**
- 首頁 `ui/HomeScreen.kt`：品牌頂欄 + 設定鈕 → 「系統狀態」卡（AI 報告引擎、手錶連線，未設定時有「啟用免費 AI 自動報告」主按鈕）→ 統計（會議數 / 總時長 / 報告數）→ 會議列表（狀態標籤，處理中會有掃描進度條）。
- 會議詳情 `ui/DetailScreen.kt`：標題 + 時間 + 狀態 → 狀態卡（分析中 / 失敗可重試 / 已存錄音機引導）→ 主要操作（產生 / 重新產生報告、開啟錄音機）→ 「報告 / 逐字稿」分段切換。報告用 `ui/ReportViews.kt` 排版（章節色條、條列、待辦表格改成卡片），逐字稿依說話者分色。分享、刪除（有確認對話框）在頂欄。
- 設定 `ui/SettingsScreen.kt`：AI 報告引擎（Gemini 免費、Claude 選用）、Galaxy AI 同步開關、隱私說明。
- 共用元件 `ui/Components.kt`：GlassCard、GradientButton、GhostButton、StatusChip、ScanningBar、BrandMark…

**2026-11-18 商業化方向**：目標個人專業人士、台灣 / 繁中優先、AI 以裝置端（Galaxy AI）為主，雲端 Gemini 為選用；收費方式之後再談，先把 UI 做好。據此新增：
- 第一次使用引導 `ui/OnboardingScreen.kt`：介紹 → 權限（麥克風、通知）→ 手錶連線 → 選擇「裝置端 Galaxy AI（推薦）」或「雲端自動報告」（選雲端會直接帶去設定填金鑰）。完成旗標 `Settings.onboarded`。
- 會議詳情加播放器 `ui/AudioPlayer.kt`（播放 / 暫停、拖拉、±15 秒、1 / 1.5 / 2 倍速），逐字稿點一句就跳到該時間播放，播放中的那句會反白；標題點一下可改名。
- 首頁：搜尋（標題 + 報告 / 逐字稿內容）、來源篩選（手錶 / 手機 / 通話 / 匯入，`Meeting.origin()`），列表標示來源。
- 設定：「裝置端 AI（推薦）」排第一，「雲端自動報告（選用）」第二；首頁 Galaxy AI 視為已就緒，不再顯示「啟用免費 AI」按鈕（非三星手機才會）。
- 模擬器截圖確認：引導第 1、4 頁、首頁搜尋與篩選、詳情播放器、逐字稿點擊播放與反白。

**2026-11-18 用詞改為多用途**：介面上的「會議」都改成「錄音」（例如最近的錄音、錄音詳情、預設標題「錄音 11/18 15:00」），品牌副標改為 AI VOICE INTELLIGENCE，手錶標題改「一鍵錄音」、摘要卡改「最新摘要」。AI 報告格式也改成通用：提示詞先判斷錄音類型（會議、課堂、訪談、通話、演講、個人備忘），章節改為 摘要 / 說話者 / 重點 / 結論・決定 / 待辦事項 / 待確認；`Speakers` 同時認新版「說話者」與舊版「與會者」章節。程式內部的類別名稱（Meeting、ProcessMeetingWorker…）沒改。

**2026-11-18 分頁**：使用者覺得首頁太雜，改成底部三個分頁（`ui/BottomNav.kt`，路由 `tab:records / tab:food / tab:settings`，從詳情返回回到原分頁）：
- 錄音（`HomeScreen`）：頂欄品牌 + 手錶連線小標籤（點了到設定）、手機錄音卡、搜尋、來源篩選、列表；不含飲食記錄。AI 沒設定時才顯示提醒卡。
- 飲食（`ui/FoodScreen.kt`）：「記錄這一餐」大按鈕、今日熱量圓環、依日期分組的歷史（每天合計）。`PhoneRecordCard(foodMode = true)`。
- 設定：最上面是系統狀態卡（AI 引擎、手錶），沒有返回鍵。
- Fold5 實測三個分頁截圖正常；使用者已從手錶實際記錄兩餐（蛋糕＋奶茶 450 大卡、西瓜＋啤酒 270 大卡）。

**2026-11-18 四個分頁 + 主題**：
- 底部分頁改為 主頁 / 錄音 / 飲食 / 設定（`Tab`，預設 `tab:home`）。主頁（`ui/DashboardScreen.kt`）只放總覽：問候 + 日期、手錶連線標籤、「開始錄音 / 記錄飲食」快捷鍵（錄音中變成計時卡）、今天統計、處理中、最新報告摘要。錄音分頁只放錄音按鈕、搜尋、篩選、列表。
- 設定「外觀」可選 深色 / 淺色 / 水墨 / 自動（跟隨系統）（`Settings.themeMode`，預設深色）。**水墨**（`InkPalette`）：宣紙底、墨黑字、朱紅／黛藍／赭石點綴、按鈕是墨色漸層，和 logo 同一套；標題設成 serif，但三星系統沒有中文襯線字型，實際會顯示一般字體（要真的宋體需內嵌字型，約 5–10MB）。`Brand` 的顏色改成依 `Brand.isDark`（Compose 狀態）回傳深 / 淺色盤，所以全部畫面自動跟著換；狀態列圖示也跟著換（`MainActivity.applySystemBars`）。漸層按鈕兩種主題共用。啟動畫面與手錶維持深色。Fold5 已截圖確認淺色主頁與設定。

**2026-11-18 品牌改名**：英文 **Dylan**、中文 **大D**。App 名稱用語系切換（`values/strings.xml` = Dylan；`values-zh-rTW / zh-rHK / zh` = 大D，手機與手錶都是），介面文字的「WristAI」都改成「大D」，手錶頂端改「DYLAN」，存進錄音機的檔名前綴改成 `Dylan_`（舊檔仍是 `WristAI_`）。程式套件名、類別名、資料夾名都沒改。Logo 定稿（2026-11-18）：**王羲之草書風格 dw（更奔放版）直書——d 在上、w 在下——宣紙底黑墨，左下一枚直立長方白文印（紅底白字，「大」在上、「D」在下）**（dw = Dylan Wang，印 = 大D）。全部由 `design/gen/logo_final.py` 產生（預覽 `design/logo_final.html` ＋手機／手錶的 `ic_launcher_background / foreground / monochrome.xml` 與 App 內 `ic_logo.xml`），要改就改腳本重跑，不要手改 XML。注意：印裡的「大」用等粗圓頭線條、頂端那筆必須從正中央垂直上來，用毛筆斜筆尖畫會變成像「犬」。過程中的選項在 `design/logo_*.html`。

**App 圖示 / 啟動畫面**：兩個 App 都用 adaptive icon（`res/drawable/ic_launcher_background.xml` 漸層 + `ic_launcher_foreground.xml` 五道聲波），`themes.xml` 改為深色底 + Android 12 splash，啟動不再閃白屏；手機狀態列用淺色圖示（`SystemBarStyle.dark`）。

**手錶主題（2026-11-18）**：手錶跟著手機的主題——手機選「水墨」→ 手錶水墨（宣紙底、墨黑錄音鍵、錄音中朱紅、松綠／朱紅膠囊鍵）；其他（深色／淺色／自動）→ 手錶深色（OLED 省電）。手機在換主題、App 啟動、手錶打開時（CMD_QUERY）用 `/wristai/theme` 訊息推 "ink"/"dark"（`WatchNotifier.broadcastTheme`），手錶 `Brand.apply()` 存在 `wristai_watch` 偏好。頂端改成 dw 印章小 logo ＋「大D」（`wear/res/drawable/ic_logo.xml`，由 `design/gen/logo_final.py` 一起產生）。真機已截圖確認兩種主題與來回切換。

**手錶**（`wear/.../MainActivity.kt`，單一畫面，內容都落在圓形錶面內）：品牌字 → 標題 / 錄音計時 → 中央圓形鍵（待機漸層麥克風、錄音中紅色停止 + 擴散光環、傳送中旋轉弧）→ 一行狀態說明 → 往下滑：重送按鈕、最新會議摘要卡。手錶文字一律要短，長訊息在圓形邊緣會被切掉。

## 手機錄音 / 手錶遙控 / 通話錄音（2026-11-18）

- **手機錄音** `PhoneRecordingService`（前台服務，microphone 類型）：PCM 寫進 `audio.wav`，同時每 5 分鐘寫一段 AAC 到 `segments/`，跟手錶長會議同一套流程（錄音中先分析、錄完分段直接接成 m4a 存錄音機）。用 `AudioSource.MIC`（有自動增益，手機放桌上收整個會議室）。首頁「手機錄音」卡（`ui/PhoneRecordCard.kt`）、通知列有「停止錄音」。
- **手錶遙控**：手錶按「用手機錄音」→ MessageClient `/wristai/phone_rec/cmd`（start / stop / query）→ 手機 `AudioReceiverService.onMessageReceived`；手機把狀態 `/wristai/phone_rec/state`（開始時間）推回手錶，手錶主按鈕變成「停止手機錄音」並顯示計時。
- **為什麼要透明跳板畫面** `RemoteRecordActivity`：Android 14 起 App 在背景不能開麥克風。使用者在設定開「顯示在其他應用程式上層」後，App 可從背景開 Activity，由它在前台啟動錄音再關掉（鎖屏也行，螢幕會亮一下）。沒開時用**全螢幕通知**（`setFullScreenIntent`，像鬧鐘 / 來電）：手機鎖屏或熄屏時系統直接開啟這個畫面，不用解鎖、不用點（Fold5 實測可用）；手機正在使用中時會變成浮動通知，點一下開始。⚠️ 用 adb 拉二進位檔要用 `adb exec-out`，`adb shell cat` 會把換行改掉、資料變成雜訊（量音量時踩過）。
- **通話錄音**：Android 10 起第三方 App 錄不到通話聲音；LINE / WhatsApp / Telegram / WeChat 等網路通話中，其他 App 的麥克風會被靜音，連三星電話也錄不了。能做的是：
  - 一般電話 → 三星「電話」→ 設定 →「錄製通話」自動錄音（存 `Recordings/Call/`），`CallRecordingWatcher` 用 WorkManager content URI 觸發監看媒體庫，新錄音自動匯入（id `call_…`、`source = "call"`），Gemini 提示詞會說明是兩人通話；通話錄音不會再另存一份到錄音機。開機由 `BootReceiver` 重新排程。
  - 網路通話 → 開擴音，用手錶錄（另一台裝置，不受限制）。設定頁有寫明。

## 飲食記錄（2026-11-18）

- 手錶「飲食記錄」按鈕 / 手機錄音卡「記錄飲食」→ 錄音 id 以 `food_` 開頭（`FoodLog.ID_PREFIX`），其餘傳輸流程照舊。
- `ProcessMeetingWorker.processFood`：不存錄音機，直接用 `FoodLog.PROMPT` 送 Gemini。模型第 3 行輸出機讀行 `NUTRITION: meal=…; kcal=…; protein=…; carbs=…; fat=…`，解析後存 `Meeting.nutrition`，報告裡移除這行。沒有 Gemini 金鑰時標為失敗並提示啟用雲端 AI（Galaxy AI 做不到結構化熱量）。
- 首頁「今日飲食」卡（`ui/FoodCard.kt`）：熱量 / 每日目標圓環、三大營養素、今天每一餐；有用過飲食記錄才顯示，點卡片篩選「飲食」。詳情頁上方顯示這餐的熱量與營養素。每日目標在設定「飲食記錄」（預設 2000 大卡）。
- ✅ 2026-11-18 Fold5 實測：用 Windows 內建 zh-TW 語音（Microsoft Hanhan）合成「中午吃了一碗紅燒牛肉麵，加了一份燙青菜，還有一杯半糖的珍珠奶茶，大杯的」→ 980 大卡、蛋白質 28g、碳水 140g、脂肪 34g，首頁「今日飲食」卡正確加總。同時首次在真機看到 gemini-3.8-flash 503 → 自動改用 gemini-3.5-flash-lite 成功。
- ⚠️ flash-lite 把使用者講的「大杯半糖」改成「中杯微糖」，已在提示詞加上「明確說出的份量、杯型、甜度一定照用」，新版提示詞尚未重跑驗證。

## 不用手錶也能用：匯入音檔

手機 App 首頁的「匯入音檔」可選任何音訊檔（m4a / mp3 / wav…），或從錄音機 App 用「分享 → WristAI」。
`AudioImporter` 會用 MediaCodec 解碼、混成單聲道、重採樣到 16kHz，之後走同一條辨識 + 報告流程。

## 一鍵安裝

```powershell
.\install.ps1            # 編譯並安裝到所有已連線設備（自動分辨手機 / 手錶）
.\install.ps1 -NoBuild   # 直接安裝
.\install.ps1 -Logs      # 安裝後持續顯示兩邊的 log
```

## 怎麼測

1. 手機（Android 13+）安裝 `app/build/outputs/apk/debug/app-debug.apk`，手錶安裝 `wear/build/outputs/apk/debug/wear-debug.apk`。
2. 手機 App 輸入 Claude API Key、辨識語言（預設 `zh-TW`）並按儲存。
3. 手錶 App 按「錄音」，允許麥克風權限，說話一段時間後按「停止」。
4. 手錶應顯示「已傳送」→ 進度訊息 → 最後收到摘要並震動；手機 App 清單會出現該錄音，點進去看「報告」和「逐字稿」。
5. 看 log：`adb logcat -s RecordingService PhoneLink AudioReceiver ProcessMeetingWorker SpeechTranscriber`

## 已知風險 / 待辦

- [ ] 真機跑一次完整流程（最優先）。
- [ ] 各廠牌手機的語音辨識服務對 `EXTRA_AUDIO_SOURCE` + 分段模式的支援程度不一；若辨識結果是空的或報錯，考慮換 Whisper 等雲端 STT。
- [ ] 離線辨識需要先在系統設定下載對應語言包，否則會退回線上辨識。
- [ ] 長會議用真實參數（5 分鐘分段 / 30 分鐘分析段）實測 1 小時以上，觀察手錶電量與熄屏下錄音是否穩定。
- [ ] 舊版手錶 App 傳來的整段 WAV 仍可接收（向下相容），但手錶端已全面改為分段。
- [ ] Release 版加 R8 keep 規則並測試。
- [x] 手錶 UI 已改用 Wear Compose Material3 1.6.2（2026-11-18）：AppScaffold＋彎曲時間（TimeText，顏色跟主題）、ScreenScaffold＋TransformingLazyColumn（表圈可捲動、邊緣縮放），中央大圓錄音鈕 RecordCircle、下方 飲食記錄／用手機錄音／重送 按鈕、最新摘要 TitleCard。錄音中改成不捲動的全螢幕錄音畫面（RecordingScreen：錄音中紅點、大計時、停止鈕、同步提示），避免內容被捲到時間底下。已在 Galaxy Watch Ultra 實機驗證（水墨）。

## 之前的問題（給接手的人）

Locmodel 先前產生的 `shared` 程式碼無法編譯（用了不存在的 API `Wearable.getClient()`、不存在的套件 `wear-phone-connect`、錯誤的 `play-services-wear:19.0.0`），app / wear 也沒有接上 shared；它還聲稱建立了 `交接` 資料夾，但實際上並不存在。這些已全部重寫，舊檔備份在 session 暫存區，不需要保留。

- **匯入時間與錄音時間分開記（2026-11-18）**：Meeting 新增 `importedAt`（null = 不是匯入的）；`createdAt` 一律是「錄音時間」。匯入時 `AudioImporter.recordedAtOf` 依序從 檔名日期（`timeFromName`，支援 20241118_195656、241118_195656、2025-01-02 14.30）→ MediaStore DATE_TAKEN → 音檔 metadata 建立日期 → 檔案修改時間減長度 → 呼叫端 fallbackEnd 減長度 推回錄音時間，都沒有才用匯入時間。id 改用匯入時間（不會撞名）。詳情頁顯示「錄音 …」與「匯入 …」兩行；匯入 Toast 會說出推回的錄音時間。通話錄音也走同一套（fallbackEnd = DATE_ADDED）。舊的匯入紀錄沒有原檔資訊，維持原樣。單元測試 `ImportTimeTest`。

- **手錶改成左右滑三頁（2026-11-18）**：HorizontalPagerScaffold＋HorizontalPager＋AnimatedPage，底部頁點指示。① 錄音（主頁，不捲動：logo、狀態、中央大圓鈕）② 飲食（綠色碗鈕＋外圈今天熱量/目標進度環，超標變橘）③ 最近（可捲動：用手機錄音、重送、最近 5 筆摘要 TitleCard）。錄音中仍是不能滑走的全螢幕 RecordingScreen；停止後回到原本那頁。新協定 `PATH_FOOD_TODAY`（手機→手錶，"已吃/目標/餐數"）：手機在手錶查詢（CMD_QUERY）和每次飲食記錄完成時推送（`WatchNotifier.broadcastFoodToday`）；手錶存在 prefs `food_today`（附當天 0 點，跨日自動歸零）。手錶摘要改存最近 5 筆（prefs `summaries`）。已在 Wear OS 模擬器驗證兩種主題、三頁、飲食錄音開始/停止；2026-11-19 在 Watch Ultra 實機驗證：三頁顯示正常、手錶開啟時收到手機推來的熱量（跨午夜正確歸零 0/2000/0）；非零熱量的同步路徑尚待下次飲食記錄時確認。
- **手錶改為兩頁（2026-11-19，取代上面的三頁）**：① 錄音頁＝所有錄音都在這頁：中央大圓鈕＝手錶錄音（自繪 WatchGlyph：錶面＋錶帶＋錄音點）、左小鈕＝飲食記錄（外圈今天熱量進度環，下方顯示「N 大卡」）、右小鈕＝用手機錄音（自繪 PhoneGlyph：手機＋錄音點）；② 摘要頁＝重送（有待傳時）＋最近 5 筆摘要（TitleCard，日期在 subtitle）。元件：`RecordPage`、`SideAction`、`SummaryPage`。已在 Watch Ultra 實機驗證兩頁與手錶錄音開始/停止。
- **手錶看摘要明細（2026-11-19）**：摘要頁點卡片 → `DetailScreen`，手錶送 `PATH_DETAIL_REQ`（payload = 錄音 id），手機 `WatchNotifier.sendDetail` 回 `PATH_DETAIL`（JSON：id/title/status/markdown/durationSec/createdAt，報告套用說話者名字，>80 KB 截斷）。手錶把 Markdown 轉成小塊（`reportBlocks`：段落標題、項目符號、表格每列一張小卡；只有「無」的段落略過），整理好的明細存 `files/details/<id>.json`，沒連手機也能看；向右滑回摘要頁（BackHandler）。手機 manifest 加 `/wristai/detail` message filter。
- **錄音時間戳記與報告時間分開（2026-11-19）**：`MeetingSummary` 加 `recordedAt`、`durationSec`（`sendSummary` 從 Meeting 補上）。手錶摘要卡顯示「錄音 M/d HH:mm · 長度」；明細頁兩行「錄音 M/d HH:mm:ss · 長度」「報告 M/d HH:mm」。舊摘要沒有錄音時間先顯示「整理於」，打開明細後自動補上。
- **手錶摘要清單精簡（2026-11-19）**：清單每筆只顯示標題＋錄音時間戳記（Wear `Button`，飲食記錄有碗圖示），摘要文字與完整報告點進去（`DetailScreen`）才顯示。
- **錄音鍵一律用紅點（2026-11-19）**：手機 `RecordDot`（白框紅點，Components.kt）用在「開始手機錄音」「記錄這一餐」按鈕（`GradientButton(recordDot = true)`）與主頁「開始錄音 / 記錄飲食」磚，不再用播放三角形；手錶的手錶 / 手機圖示中間的點改紅色。
- **手錶摘要頁改用手機的錄音清單（2026-11-19，取代「最近 5 筆摘要」）**：滑到摘要頁就送 `PATH_LIST_REQ`（/wristai/detail/list_req），手機 `WatchNotifier.sendList` 回 `PATH_LIST`：最近 40 筆 [{id,title,recordedAt,durationSec,kind,status}]（kind = watch/phone/food/call/import；status = DONE/整理中/錄音中/失敗/已存錄音機）。手錶存 prefs `recordings`，依「今天 / 昨天 / M/d 週X」分組，每列＝來源圖示＋標題（2 行）＋「HH:mm · 長度」（未完成加狀態），點了才開 `DetailScreen`。手機每送出一筆摘要也會順便推清單。
- **錄音起訖時間＋左右滑返回（2026-11-19）**：手機 `recordingRange(m)`（HomeScreen.kt）＝「yyyy/MM/dd HH:mm:ss – HH:mm:ss（長度）」，結束＝開始＋長度（最後錄到的時間），跨日會寫結束日期；詳情頁標題下顯示「錄音 起 – 訖（長度）」，分享的報告用 `withRecordingTime` 在標題下加「錄音時間：…」（匯入的再加匯入時間）。手錶明細頁顯示「錄音 M/d HH:mm:ss – HH:mm:ss」與「長度 · 報告時間」；明細頁往左或往右滑（橫向 >56dp）都回到清單（`detectHorizontalDragGestures`，系統返回手勢也照舊）。
- **手錶用詞與時間格式（2026-11-19）**：摘要頁標題改為「報告書」；手錶所有時間戳記一律帶兩位數年份（`stamp()` = yy/M/d HH:mm，分組標題「今天 26/11/19」「昨天 26/11/18」「26/11/17 週一」）。
- **報告書可搜尋 / 依月份 / 分類 / 分頁（2026-11-19）**：`PATH_LIST_REQ` payload 改成查詢 JSON {q, kind(all/rec/food), month("2026-11"), offset, limit(≤60), key}，手機 `sendList` 回 {key, total, offset, months:[{ym,count}], items}。關鍵字以空白分隔、每個都要出現，比對標題＋報告＋逐字稿＋說話者名字（在手機端做）。手錶：標題列「🔍 報告書 📅」（`HeaderIconButton`），🔍 開 Wear 標準輸入（`androidx.wear:wear-input` RemoteInputIntentHelper：語音 / 注音鍵盤 / 手寫），📅 切換月份清單（每月幾筆），類別膠囊 全部 / 錄音 / 飲食，篩選中顯示「「關鍵字」· 26年11月　共 N 筆 · 點此清除」，一次載入 30 筆、底部「顯示更多（還有 N 筆）」。各查詢結果依 key 存在 `WatchState.lists`，預設清單存 prefs。返回手勢先關月份模式 / 清除篩選。實機驗證：月份、飲食篩選、搜尋「x」找到 3 筆（含報告內容）、返回手勢；「顯示更多」因目前只有 14 筆尚未實測。
- **錄音 GPS 戳記（2026-11-19）**：shared `GeoFix`（lat/lon/accuracy/at/place，`current()` 同時問融合 / GPS / 網路定位、HIGH_ACCURACY、最多 30 秒，拿不到就用 10 分鐘內的最後位置）。手錶：開始錄音時用手錶 GPS 定位，存 `pending/<id>.geo`，送 `PATH_GEO`（/wristai/geo）給手機，送不出去會在 sendPending 補傳。手機錄音：PhoneRecordingService 開始時定位。兩邊錄音服務在有定位權限時加 `FOREGROUND_SERVICE_TYPE_LOCATION`（manifest microphone|location＋FOREGROUND_SERVICE_LOCATION），螢幕關了也能完成定位。手機存在會議資料夾 `geo.json`（`MeetingStore.saveGeo` 會用 Geocoder 反查地名）。顯示：手機詳情頁「地點 …（±N m）›」點了開地圖；分享報告加「錄音地點：… 地圖連結」；手錶明細頁「📍 地名」；報告書搜尋也比對地名；AI 提示的錄音時間後面加「錄音地點：…」。權限：手錶在錄音時一併請求；手機在第一次按開始錄音時請求一次（`rememberRecordStarter`，拒絕也能錄）。Wear 模擬器實測 4 秒拿到 GPS 並存檔；實機尚待使用者授權後驗證。
- **GPS 以聯動手機為主要來源（2026-11-19）**：手錶開始錄音 → 送 `PATH_GEO_REQ`（/wristai/geo/req，payload = 錄音 id）→ 手機 `GeoFix.current`（20 秒）存 `geo.json`（source = "phone"）並回 `PATH_GEO_ACK`（"id|1/0"）。手錶等回報最多 30 秒；手機連不上 / 回 0 / 沒回，才用手錶 GPS（source = "watch"）。`MeetingStore.saveGeo`：已有手機定位就不讓手錶的蓋掉。手機錄音一樣用手機定位。手錶錄音時手機 App 多半在背景，要「一律允許」（ACCESS_BACKGROUND_LOCATION）才拿得到 → 設定頁新增「錄音地點」區塊：顯示目前狀態（已開啟 / 只在使用時 / 未開啟），按鈕「允許定位」→「改成「一律允許」」（系統權限頁由使用者選）。注意：上架 Google Play 時背景定位需要在 Play Console 說明用途。實機待使用者授權後驗證。
- **GPS 實機驗證（2026-11-19）**：手機開「一律允許」後，手錶錄音（20261119_011900）由手機定位：source = phone、±13 m、開始錄音後約 1 秒取得；手機詳情頁與手錶明細頁都顯示地點。地名組法改為 `MeetingStore.placeName`：去重（忽略大小寫與空白）、中文直接相連、外文用「, 」分隔（單元測試 `PlaceNameTest`）。
- **說話者名字與摘要「無」（2026-11-19）**：①名字規則放寬：自我介紹、別人稱呼、職稱/稱謂（王經理、李老師、媽）、新聞署名都可當名字；判斷得出錄音者就寫「本人」；完全沒線索才寫「未知」（單段與長錄音分段提示都改）。手機報告的說話者卡片：「未知」等空白欄位不顯示，卡片可點來命名（「＋ 命名」/「改名」，沿用逐字稿的改名對話框，`ReportView(names, onRenameSpeaker)`）。②摘要常被寫「無」：原因是 SUMMARY 行已先寫過，模型以為「## 摘要」是空章節。提示改為「3～5 句、不可寫無」；`fillEmptySummary` 在解析時若摘要仍是「無」就用 SUMMARY 行補上（單元測試 `SummaryFillTest`）。舊報告沒存原始輸出，無法自動補，摘要是「無」時改顯示「這份報告沒有摘要，按上方「重新產生」可以補上」。重新產生驗證尚未做（手機鎖屏）。
- **報告基本資料、AI 欄位（2026-11-19）**：報告分頁最上面「基本資料」卡（`ReportFacts`）：時間（起 – 訖、長度）、地點（點了開地圖）、來源、AI、匯入時間；資料來自錄音本身，舊報告也有。不顯示 GPS 來源（使用者要求）。`Meeting.aiModel` 在四條產生路徑（單段 / 長錄音 / Claude / 飲食）完成時記錄（Gemini 的 `lastModel`），`aiModelLabel` 轉成「Google Gemini 3.8 Flash」等；舊報告顯示「未記錄（舊報告）」；分享報告加「報告整理：…」。實機驗證：手機錄音 20261119_013229 記到 gemini-3.5-flash-lite（3.8 忙碌時退回）、摘要完整、地點 Phnom Penh, Khan Sen Sok。
- **搜尋優化（2026-11-19）**：新 `SearchIndex`（手機錄音頁與手錶報告書共用）：可搜標題、日期（2026/11/19、11/19、11月19日）、來源、地點、說話者名字（套用改名）、報告、逐字稿；有快取（檔案沒變不重讀）；空白分隔多關鍵字、全部要出現、順序不拘、不分大小寫。手機錄音頁：打字停 250ms 才搜、「找到 N 筆」、依月份分組（「2026年11月 · N 筆」）、每筆顯示在哪找到＋前後文並標亮關鍵字（`SearchIndex.snippet`）。單元測試 `SearchIndexTest`。
- **多家 AI 引擎（2026-11-19）**：設定頁「AI 引擎」三種模式（`ai/AiConfig.kt`）：Gemini 一站式／組合式（語音辨識＋報告模型，可混搭）／只用 Galaxy AI。語音辨識（`ai/Stt.kt`）：①阿里百煉 Fun-ASR（getPolicy → 上傳 OSS 臨時空間 oss:// → 非同步任務 diarization_enabled → 查詢 → 下載結果 JSON；區域 intl 新加坡 / cn 北京，金鑰不通用；模型預設 fun-asr，可改）②科大訊飛錄音文件轉寫（raasr.xfyun.cn/v2/api upload＋getResult，signa = Base64(HmacSHA1(secret, MD5(appId+ts)))，roleType=1）③OpenAI（gpt-4o-transcribe-diarize、diarized_json、chunking_strategy=auto，25MB 上限 → 每段 85 分）。報告模型（`ai/Llm.kt`）：OpenAI 相容 chat/completions 一套搞定 通義千問（dashscope(-intl)/compatible-mode/v1，qwen-plus）、訊飛星火（spark-api-open.xf-yun.com/v1，Bearer APIPassword，4.0Ultra）、Meta Llama（api.llama.com/compat/v1，端點可改）、OpenAI GPT（gpt-5-mini）；Claude 走官方 Java SDK（`ReportGenerator.chat`）。模型名稱都可在設定改。流程（`ai/Pipeline.kt`）：依服務上限切段（Fun-ASR 110 分、OpenAI 85 分、訊飛 4.5 小時）→ 進度與排隊中的任務編號存 `stt_state.json`（WorkManager 10 分鐘上限，下次接著做；重新產生時同家同模型沿用逐字稿）→ 逐字稿「[mm:ss] 說話者A：…」（每段代號重編並提示 AI 合併）→ 報告（`GeminiReportGenerator.TEXT_REPORT_PROMPT`，跟 Gemini 同章節；超過模型字數上限就先分段筆記再合併）。飲食記錄也支援（`FoodLog.TEXT_PROMPT`）。Meeting.aiModel 存「語音辨識模型|報告模型」，報告 AI 欄位顯示兩段。單元測試 `AiProvidersTest`（依官方文件範例格式解析）；測試加 `org.json:json`。尚未用真實金鑰實測任何新服務商（需使用者自行申請金鑰）；訊飛 getResult 文件寫 GET/POST 不一致，程式先 POST、405 再 GET。
- **手機 UI 檢查修正（2026-11-21，封面螢幕 904×2316）**：AI 引擎選項改 FlowRow 換行（原本橫捲，第三個選項看不到）；模型欄標籤改「模型（留空用預設）」＋灰色預設值提示；Gemini / Claude 金鑰打了就存；報告表格只有「無」時顯示一行淡色「無」不再是空卡片；今天錄音時長不到 1 分鐘顯示秒（21s）；熱量格改「0/2000」＋「大卡」、StatTile 標籤一行、長數字縮小字；清單日期今年省略年份（`shortWhen`）；飲食清單營養素不在數字中間斷行。手錶也檢查過：錄音頁、報告書（清單、日期分組、搜尋輸入）、明細頁都正常；報告書類別膠囊縮小，「飲食」不再被圓形螢幕切掉。
- **AI 處理步驟視覺化＋中斷（2026-11-21）**：Meeting 加 `steps`、`step`、`stepDetail`、`stepStartedAt`、`processStartedAt`、`processEndedAt`。Worker 開始時 `plan()` 依模式排出步驟：Gemini 短錄音「接收錄音→(存入錄音機)→上傳音檔→AI 聆聽整理」、Gemini 長錄音「…→分段分析→整合報告」、組合式「…→語音辨識→報告整理」、飲食「接收錄音→上傳音檔/語音辨識→估算熱量」；各步 `stepTo()`、完成 `finishSteps()`。Gemini `generate(onListening=)` 在上傳完成後回呼。詳情頁 `ProcessSteps`（ui/ProcessSteps.kt）：完成打勾、進行中閃爍＋這步秒數＋說明、失敗打叉、中斷黃色停止方塊；標題列總經過時間；清單狀態膠囊顯示目前步驟名；基本資料加「耗時」。「中斷處理」按鈕：`ProcessMeetingWorker.cancel()` 取消 unique work、標 FAILED＋error = `CANCELED`（「已手動中斷處理」），顯示「已中斷」、按「重試」接著做；worker 的 catch 遇到 isStopped 不覆寫狀態。實機驗證：步驟即時更新、中斷後維持已中斷、失敗卡顯示「「AI 聆聽整理」這一步失敗」。完成狀態與耗時列因當時 Gemini 連線逾時未驗證。

## iOS 版（iPhone + Apple Watch，2026-11-22，Mac mini）

計畫與 Android 對照見 `交接/IOS_PORT.md`。程式在 `ios/`（Xcode 27.2，iOS 17+ / watchOS 10+）：`Dylan`（iPhone）、`DylanWatch`（手錶）、`Shared`（協議、配色、logo）。用 Xcode 開 `ios/Dylan.xcodeproj`：跑 iPhone 選 scheme **Dylan**，跑手錶選 **DylanWatch**（選錯 scheme，另一種裝置會顯示「平台不符」）。

| 項目 | 狀態 |
|---|---|
| 里程碑 1：手錶錄音（16kHz AAC，每 5 分鐘一段）→ 手機收齊接成 audio.m4a | ✅ 模擬器 |
| 手錶等手機「存好」的確認才刪檔（`/wristai/seg/ack`）；沒確認會重送 | ✅ 模擬器 |
| 手錶被打斷 / 收音停住自動恢復、熄屏續錄 | 🟡 已寫，要真機驗證 |
| UI 照 Android：手機四分頁、主頁、錄音清單、詳情（播放器、報告 / 逐字稿）、設定；手錶三鍵正三角＋報告書頁 | ✅ 模擬器 |
| 外觀：深色 / 淺色 / 水墨 / 自動；手錶跟手機的水墨（applicationContext `/wristai/theme`） | ✅ 模擬器 |
| AI 引擎依用途選（`AiCapability`，2026-11-22 使用者決定）：錄音報告 Gemini（分說話者）；Apple 不分說話者 → 當輔助、即時預覽、隱私模式、飲食 | 偵測 ✅（設定頁分「錄音報告 / 輔助 / 飲食」顯示） |
| Apple 引擎（`AppleAI`）：SpeechTranscriber 逐字稿；私有雲 / 裝置端模型整理（長的分段）；飲食用 `@Generable` 結構化營養 | 語音 ✅ Mac 實測（53 秒 1.3 秒）；整理與飲食 ❌ 這台 Mac 與模擬器都沒有 Apple 模型，要真機 |
| 飲食記錄：手錶「飲食」鍵（id `food_`）→ Apple 優先、Gemini 備援（照抄 Android FoodLog.PROMPT）→ 飲食分頁、主頁熱量格、詳情營養卡 | ✅ 模擬器（Gemini：牛肉麵＋燙青菜＋大杯半糖珍奶 → 1150 大卡；手錶飲食鍵整條流程） |
| 即時預覽（Gemini 跑的同時先出 Apple 逐字稿）、Apple 輔助（沒金鑰 / Gemini 失敗改用 Apple） | 🟡 已寫；模擬器沒有語音模型不會觸發，要真機 |
| 隱私模式（設定頁「只在手機上處理」，一律 Apple、不上傳） | ✅ 模擬器（沒有 Apple 語音時清楚報錯，不會上傳） |
| **自架引擎（使用者自己的 Mac）**：`local-ai/`（FunASR 分說話者＋Qwen3-8B on MLX），App `LocalAI.swift`；有設定時錄音報告優先用 Mac，連不到改 Gemini → Apple | ✅ 模擬器：53 秒對話約 45 秒、說話者正確；手錶 → 手機 → Mac → 手錶「報告完成」；Mac 關掉時 1 秒內改用 Gemini |
| **自架模型可切換**：設定頁「語音辨識」FunASR / Breeze-ASR-26（台語）、「報告模型」Qwen3-8B / SARC 台語 12B（GGUF），也可在 Mac 的 config.json 自己加；`/v1/models`、`/v1/config` | ✅ 各組合在模擬器＋curl 都跑過；換模型時 App 顯示載入中，記錄上標示用了哪組模型。台語實錄準確度未測 |
| 里程碑 2：Gemini 報告（提示詞照抄 Android，3.8-flash → 3.5-flash-lite 備援），金鑰存 Keychain | ✅ 模擬器（53 秒兩人對話 → 7 秒出報告，說話者名字正確） |
| 背景處理：上傳與 generateContent 交給系統背景傳輸（`GeminiJobs`），鎖屏 / App 在背景 / 被系統關掉都會完成 | ✅ 模擬器（鎖屏、殺 App 都測過） |
| 完整流程：手錶錄音 → 手機（鎖屏、App 沒開）→ 背景 Gemini → 手錶「✓ 報告完成」 | ✅ 模擬器 25 秒 |
| 真機（2026-11-23）| ✅ iPad Pro 11 吋第 2 代（iPadOS 27.2）：安裝、手機錄音 → 固定 IP → 大D的主機出報告；iPhone 15 Pro Max（iOS 26.7）：安裝、手機錄音 → Gemini 報告。手錶真機未測 |
| 手機 / iPad 錄音、匯入音檔 / 影片 / 文字、從別的 App 分享進來、錄通話（畫面廣播只留聲音）、商用 / 科技介面模式、iPad 全螢幕兩欄版面、來源顯示裝置名字＋型號 | ✅（通話錄音尚未實際通話測試）。**給 Android 的完整總結：`交接/IOS_TO_ANDROID.md`** |

注意事項：
- **模擬器的手錶傳檔是壞的**（Xcode 27.2）：`transferFile`、`transferUserInfo` 會被轉成沒附件的訊息、手機的 wcd 直接丟掉，只有 `sendMessage` 會到。所以模擬器上（`#if targetEnvironment(simulator)`）分段改成切 32KB 用 sendMessage 傳、手機拼回原檔；真機仍用 transferFile。
- **這版 Xcode 沒有獨立的 Simulator App**，Claude 的模擬器面板也只顯示 iPhone；手錶畫面用 `xcrun simctl io <watch> screenshot` 看，或在 Xcode 用 DylanWatch scheme 執行。
- **模擬器沒有語音辨識模型**（`SpeechTranscriber.supportedLocales` 是空的），設定頁顯示「繁中語音辨識：不支援」是正常的；Mac 上實測 zh-TW 支援。
- 測試用開關（只在 Debug）：手錶 `-autoRecordSeconds N` 自動錄 N 秒；手機 `-processId <錄音id>` 啟動就分析；手錶分段長度可用 UserDefaults `segment_seconds` 改短（測完刪掉）。
- 強制關閉 App（在 App 切換器滑掉）時 iOS 會取消背景傳輸，下次開 App 會自動重新分析。
- 測試用開關（只在 Debug）另有：手錶 `-autoRecordFood YES` 讓自動錄音變成飲食記錄；手機 `-localToken <存取碼>` 直接存自架 Mac 的存取碼（模擬器剪貼簿不能用）。
- **大D的主機（自架 Mac）**：安裝 `bash local-ai/setup.sh`，說明見 `local-ai/README.md`；**連線與維護見 `交接/HOST_CONNECT.md`**。服務登入時自動啟動（LaunchAgent `com.dylan.localai`），存取碼在 `~/dylan-local/config.json`（不進 repo）。背景傳輸遇到連不到的主機不會失敗、只會一直等，所以送出前先做 5 秒的 health 檢查；Mac 用自己的背景 session，總時限 1 小時。
- 還沒做：手錶報告書清單 / 明細、手錶今日熱量環（`/wristai/food_today`）、長錄音分段分析（目前太長只會提示逐字稿被截斷）、GPS、搜尋、組合式引擎、處理步驟視覺化、說話者改名。

## Android 跟上 iOS（2026-11-23，依 `交接/IOS_TO_ANDROID.md` 的高優先項目）

- **大D的主機**（`ai/LocalHost.kt`）：跟 iOS `LocalAI.swift` 同一組 API（`/v1/health`、`/v1/models`、`/v1/config`、`/v1/process`）。位址存設定檔，存取碼用 Android Keystore（AES-GCM）加密後才存；`usesCleartextTraffic=true`（主機只有 http）。路由（`ProcessMeetingWorker.tryLocalHost`）：有設定就優先（錄音、飲食都是），先做 5 秒 health；回應格式跟 Gemini 一樣，直接用 `GeminiReportGenerator.parse`。失敗時：有別的引擎（組合式 / Gemini / 錄音機）就把原因寫進 `Meeting.engineNote`（「…。這次改用 X。」）再交給原本的路由；沒有就標失敗。處理中升成前台工作（長錄音可能超過 10 分鐘）。步驟「上傳到大D的主機 → 大D的主機整理」。`aiModelLabel` 認 `local-` 開頭：「大D的主機：FunASR ＋ Qwen3-8B」。`AiConfig.canReport` 有主機就算可以產生報告（被改用錄音機的記錄可以按「產生 AI 報告」再給主機）。
- **設定頁**：最上面「介面模式」商用 / 科技（`ui/UiMode.kt`，存 `ui_mode`）；「大D的主機」卡（`ui/LocalHostSettings.kt`）：位址、存取碼（畫面只顯示「已設定」）、測試連線、清除；科技模式多主機模型選單（選了打 `/v1/config`，每 3 秒查 `/v1/models` 直到載入完）。系統狀態：有主機就是綠燈；手錶那行商用模式只在有連線時顯示。
- **錄音清單改版**（`ui/RecordRow.kt`）：來源圖示（手錶 / 手機 / 通話 / 匯入）、標題＋右上 HH:mm、一行摘要（報告「摘要」段，`summaryOf`）；沒報告時「來源 · 長度」；狀態膠囊只在處理中 / 失敗；依「今天 / 昨天 / 11月20日 週五」分組（不是今年加年份）；長按 → 打開 / 刪除（確認「刪除後無法復原」）；長度「16 秒 / 2 分 / 1 小時 5 分」（`humanDuration`）。科技模式：摘要兩行＋細節行（來源 · 長度 · AI · 耗時）。
- **主頁**：科技模式多一行「AI：目前的引擎」；手錶膠囊商用模式只在有連線時顯示。
- **基本資料**：AI 兩種模式都顯示；耗時、編號、引擎切換原因只在科技模式。還沒有報告時，`engineNote` 兩種模式都顯示在詳情頁。
- 測試：`ListFormatTest`（摘要、長度、日期分組）、`AiLabelTest` 加主機名稱與位址整理。模擬器用假主機（照 API 回固定報告，`adb reverse tcp:8765`）實測：設定 → 測試連線 → 換模型 → 手機錄音 → 主機出報告；主機關掉 → 改用錄音機並寫原因 → 主機開回來按「產生 AI 報告」成功；商用 / 科技切換；長按刪除。**還沒有接真正的大D的主機（Mac mini）測**，需要使用者在手機設定填位址與存取碼。
- IOS_TO_ANDROID.md 的中優先項目（匯入文字檔、分享進來、錄線上通話、裝置名字＋型號、Fold5 展開兩欄、主機模型以外的 meta 欄位）還沒做。

## Android：大D的主機配對（2026-11-23，跟 iOS 的 QR / 密碼配對一樣）

- `ai/LocalHost.kt`：`pair(url, password | code)` 打 `POST /v1/pair`（不帶存取碼，送裝置名「名字（型號）」，`deviceLabel` / `modelName`）→ 存位址、這台自己的存取碼（Keystore 加密）、裝置 id；`parseLink` / `pairLink` 解析 `dylan://pair?url=&lan=&code=`，先試 url，**連不到**（`Unreachable`）才試 lan，主機回錯誤就直接顯示；`devices()`、`revoke(id)`、`setPassword()`、`unpair()`（通知主機作廢這台，連不到也清本機）。手動貼主存取碼時沒有裝置 id。
- 設定頁「大D的主機」卡（`ui/LocalHostSettings.kt`）：還沒連 →「掃描主機上的 QR 碼」（Google Play 服務的掃碼畫面 `play-services-code-scanner`，不用相機權限）或填位址＋配對密碼；科技模式另有「進階：直接貼主存取碼」。已連上 →「已連上大D的主機」、測試連線、取消配對、配對密碼設定 / 更換；科技模式多模型選單與「已配對的裝置」（配對 / 最後使用時間、QR / 密碼，可個別取消，「這台」等於取消配對）。
- `dylan://pair` 連結：MainActivity intent-filter（VIEW、BROWSABLE、scheme dylan、host pair）→ `PendingPair.link` → 切到設定頁自動配對。
- 測試：`PairLinkTest`（連結解析、重複位址、非配對連結、型號）。模擬器用 repo 的**真正** `local-ai/pairing.py` 做假主機實測：QR 連結（對外位址連不到 → 自動改區網位址）配對成功；密碼錯顯示「密碼不對」、對了配對成功；裝置清單、取消別台、取消這台（主機端作廢）；App 內更換密碼後新密碼可配對；用配對拿到的存取碼送錄音、主機出報告。**未測**：真的用相機掃 QR（模擬器沒辦法）、接真正的 Mac mini 主機。

## Android：辨識語言＋錄音音量條（2026-11-24，IOS_TO_ANDROID 第 12、13 項 / 3b、3c 節）

- **辨識語言**（`SpeechLang.kt`）：國語 `zh`（預設，舊資料＝國語）/ 台語・國台語 `nan`，設定 `speech_lang`，Compose 狀態（主頁、錄音頁的選擇器同步）。`Meeting.lang` 在建立錄音時存當下的選擇（手機錄音、手錶錄音、長錄音分段、匯入）。大D的主機送 `X-Lang`（文字輸入不帶）；Gemini 在 `nan` 時提示詞加台語說明（跟 iOS 一字不差，`GeminiReportGenerator(note=)`，短錄音與長錄音分段都加）。
- 畫面（`ui/LangAndLevel.kt` 的 `LangPicker`）：主頁錄音鍵上方、「錄音」分頁手機錄音卡、錄音詳情頁（標題區下方）。詳情頁已有報告時換語言 → 確認「改用「X」重新產生？」（台語提醒較慢）→ 更新 lang 並重新產生；還沒有報告就只改 lang。錄音中的卡片顯示「手機錄音中 · 台語／國語」。
- **音量條**（`AudioLevel.kt`＋`LevelMeter`）：`PhoneRecordingService` 的 AudioRecord 迴圈每段 PCM `AudioLevel.feed`，湊滿約 85 ms 算一次 RMS → 一根柱，留 56 根；高度 `((dB+52)/44)` 夾 0…1 再平方；畫的時候除以最近最大值（至少 0.3）×0.92；左右對稱、越新越亮、太大聲最新 6 根琥珀色。狀態：收音正常 / 聲音太大（峰值 >0.97 後 1.2 秒）/ 幾乎沒有聲音（4 秒都 < -45 dB）；科技模式顯示 dB。Android 沒有 iOS 的「收音中斷」狀態（錄音被打斷時目前會直接停止）。手錶錄音不顯示。
- 順手修：手機錄音中的狀態原本寫「手錶錄音中」「手錶正在錄音」，改成依來源顯示「手機」。
- 測試：`LangLevelTest`（語言代碼、台語提示、dB 刻度、每 85 ms 一根、太大聲）。模擬器＋假主機：主頁選台語 → 錄音卡顯示「台語」與音量條（模擬器麥克風沒聲音，顯示「幾乎沒有聲音」-60 dB）→ 主機收到 `X-Lang: nan`；詳情頁改國語 → 確認 → 重新產生，主機收到 `X-Lang: zh`、meta 存 `zh`。**未測**：真機有聲音時柱子的動態、真正主機的 Breeze-ASR-26。

## Android：設定 →「關於與授權」（2026-11-24）

- `ui/AboutScreen.kt`（設定頁最下面「關於與授權」按鈕）：AI 內容免責、開放原始碼套件（依授權分組、可展開看清單）、Apache 2.0 / MIT 全文、各套件 NOTICE、Google 服務（Play 服務、ML Kit 條款連結）、雲端 AI 服務（Gemini / Anthropic / OpenAI 條款連結；百煉、訊飛、Meta 只列名稱）、大D的主機的模型（連到原始頁面）、商標說明。
- 授權資料在 `app/src/main/assets/licenses/`，由 `python tools/gen_licenses.py` 從 Gradle 實際打包的套件產生（讀 POM 授權、從 jar / aar 取 NOTICE 與 Apache 全文；兩個 MIT 套件沒附全文，腳本照 POM 的著作權人寫標準 MIT 條文）。**加 / 升級套件後要重跑**。目前 161 個套件：Apache 2.0 150、Android SDK License 5（Play 服務）、ML Kit 條款 4、MIT 2（slf4j、standardwebhooks）。build.gradle 的 packaging 會排除 META-INF/LICENSE*、NOTICE*，所以要靠這頁附上。
- 更正：Anthropic Java SDK 是 Apache 2.0（不是 MIT）。
- **還沒確認授權**：FunASR 模型、Breeze-ASR-26（含 doggy8088 的 MLX 轉換）、SARC 台語 12B——頁面寫「依模型頁的授權」並連到原始頁面；商用前要逐一確認（特別是 SARC 是否有底層模型的使用條款與商用限制）。iOS 還沒有這一頁。

## Android：客語＋腔調（2026-11-24，IOS_TO_ANDROID 3b「客語」）

- `SpeechLang` 加 `HAK`（客語）；`HakkaDialect`：四縣 `sixian`（預設）、海陸、大埔、饒平、詔安、南四縣，設定 `hakka_dialect`。`Meeting.dialect` 在建立錄音時存（只有客語才存）。主機送 `X-Lang: hak` ＋ `X-Dialect`；Gemini 提示詞加客語說明（跟 iOS 一字不差，含腔調名）；主機模型名稱認 `hakka` →「客語 Whisper」。
- 畫面：`LangChooser`（主頁、「錄音」分頁）＝三選一＋下面一行說明，選客語時右邊「四縣腔 ▾」選單；錄音卡「手機錄音中 · 客語・海陸」；詳情頁選客語時多一行「辨識語言：客語・X腔」＋腔調選單，已有報告時換語言或腔調都要確認再重新產生（客語提醒比較慢、主機沒裝模型會改用 Gemini）。
- 測試：`LangLevelTest.hakka`。模擬器＋假主機（照目前真主機的行為：客語回「客語模型還沒裝好」）：選客語・海陸 → 錄音 → 主機收到 `hak` / `hailu` → 主機失敗 → 改用其他引擎並寫進 engineNote；meta 存 `lang=hak`、`dialect=hailu`。主機的客語模型授權是 CC BY-NC 4.0（只能非商業使用），還在等 Hugging Face 申請。

## Android：客語改用 Taiwan Tongues（2026-11-24，跟主機同步）

- 大D的主機的客語模型改成數位部 `adi-gov-tw/Taiwan-Tongues-ASR-CE`（Whisper large-v2，本機轉 MLX 8bit、不散布；TRAIL v0.1 授權，可商用但有使用限制，例如要標示 AI 產生內容）。主機的評估與決定見 `HOST_CONNECT.md`、`IOS_TO_ANDROID.md` 3b。台語仍用 Breeze-ASR-26、國語仍用 FunASR，沒有「自動」語言。
- Android 只改顯示：`aiModelLabel` 認 `taiwan-tongues` →「大D的主機：Taiwan Tongues ＋ Qwen3-8B」；客語提示文字改「數位部 Taiwan Tongues 模型」；「關於與授權」的主機模型清單加這個模型（授權 TRAIL v0.1）。X-Dialect 照送（Taiwan Tongues 沒有腔調提示，主機只把腔調放進報告提示詞）。

## 手錶（Wear OS）：辨識語言、音量條、AI 欄位（2026-11-24）

- **辨識語言跟手機同一個設定**：手錶錄音頁中間多一顆「國語 ▾」小膠囊 → 全螢幕清單選 國語 / 台語 / 客語（選客語後下面再選腔調）。手錶改 → `PATH_LANG_SET`（`/wristai/phone_rec/lang`，沿用手機的 message filter）→ 手機 `SpeechLang.set`；手機改或手錶開 App（`CMD_QUERY`）→ 手機推 `PATH_LANG`（`/wristai/lang`）。payload `zh` / `nan` / `hak|hailu`（`shared/SpeechLangs`）。手機不在時手錶記 `speech_lang_dirty`，下次傳錄音前（`PhoneLink.sendPending` 一開始）先補傳，所以手機建立這筆錄音時已經是新語言；手錶有沒傳出的修改時，手機推來的舊值不蓋掉、改把手錶的送過去。手錶錄音照舊在手機建立 Meeting 時存 `lang` / `dialect`。
- **音量條**：`AudioLevel` 從 app 搬到 `shared`（手機、手錶共用同一套刻度）。手錶 `RecordingService` 每段 PCM `feed`；錄音畫面在計時與停止鈕之間畫最近 24 根，下面一行在太大聲 / 幾乎沒聲音時改成提示。手錶遙控手機錄音時不顯示（音量在手機上看）。錄音畫面標題「錄音中 · 客語・海陸」。
- **報告書 / 明細**：手機的清單每筆多 `lang`（國語不帶），手錶清單第二行顯示「· 台語」；明細 JSON 多 `lang`、`ai`（`aiModelLabel`，整理好才有）、`note`（engineNote），手錶明細顯示「語言 …」「AI：大D的主機：…」，改用備援引擎時用琥珀色顯示原因。明細手機回了就不再顯示「正在取得」（原本固定等 8 秒）。
- 測試：`LangLevelTest.watchLangPayload`。Wear OS 模擬器（沒配對手機）：選台語、客語・海陸 → 存檔且標記未同步、重開 App 還在；錄音畫面音量條＋「幾乎沒聲音」；假資料的清單與明細顯示語言與 AI。**未測**：真手錶與手機之間的同步（模擬器沒配對）、真手錶有聲音時的柱子。iOS / watchOS 還沒有這些。

## Android：逐字稿語言標籤（2026-11-24，IOS_TO_ANDROID 3b「逐字稿語言標籤」）

- 逐字稿每一段說話者名字前一個小膠囊：國（灰 `TextMuted`）、台（綠 `Success`）、客（琥珀 `Warning`），淡色底＋細框。無障礙朗讀「國語」「台語」「客語海陸腔」（客語帶腔調）。依 `Meeting.lang`（舊資料＝國）。`SpeechLang.tag` / `tagLabel(dialect)`、`ui/ReportViews.kt` 的 `TranscriptView(langTag, dialect)`、`langTagColor`。
- 匯入的文字記錄（錄音資料夾有 `input.txt`）不標；Android 目前還沒有文字匯入，先照 iOS 的規則留著判斷。
- 標的是使用者選的辨識語言，不是逐句判斷（Breeze、Taiwan Tongues 都沒有台語／客語語言標記）。
- 測試：`LangLevelTest.transcriptTag`；模擬器看過國（灰）、客・海陸（琥珀、朗讀「客語海陸腔」）。

## 大D的主機：多人共用的工作佇列＋管理者（2026-11-24）

- **主機**（`local-ai/jobs.py`、`server.py`、`pairing.py`，說明見 `local-ai/README.md`「多人共用」）：`POST /v1/jobs` 送出就回工作編號，`GET /v1/jobs/<id>` 查排隊 / 結果，`DELETE` 刪。每台裝置輪流（不是先送先做）、每台最多 20 筆、工作存硬碟（重開接著做）、結果 24 小時沒拿就刪、預估等待時間會自己學。舊的 `/v1/process` 照樣能用（也走佇列），iOS 不改也不會壞。
- **管理者**：只有管理者能換模型、改配對密碼、管別台；一般裝置只看得到自己。原本配對的裝置都自動是管理者。
- **Android**（`LocalHost.submit/job/deleteJob`、`ProcessMeetingWorker.hostJob`）：新主機走佇列，舊主機（health 沒有 `jobs`）照舊 `/v1/process`。工作編號存在錄音資料夾 `host_job.txt`，Worker 被停掉再跑時接著查、不重傳；主機找不到這筆就重送一次；連不到超過 15 分鐘才改用別的引擎。處理步驟顯示「排隊中：前面還有 N 筆，約 X 分鐘」，手錶只在筆數變了才通知。做完再多兩步「主機刪除錄音」（主機回 `purged` 確認錄音與轉檔都刪了）、「傳回報告」（拿到後刪掉主機上的報告，顯示「主機上的報告也已刪除」）；舊主機也顯示這兩步。結果存在 `Meeting.hostCleanup`，報告「基本資料」多一行「隱私：大D的主機上的錄音與報告都已刪除」（沒確認到的會寫「24 小時內自動刪除」），兩種介面模式都顯示。「中斷處理」會通知主機丟掉這筆。設定頁：一般使用者看不到模型選單、配對密碼、別台裝置，多一行說明；管理者在裝置清單可「設管理者 / 改一般」。
- **驗證**：`jobs_test.py` 10/10；用 `fake_host.py`（真正的 server.py、假模型）跑 HTTP 測試全過（輪流順序、權限、舊端點）；Android 模擬器以一般使用者配對 → 兩台假裝置塞滿佇列 → 手機錄音顯示「排隊中：前面還有 1 筆，約 2 分鐘」→ 輪到後出報告；中斷處理後主機上那筆確實刪掉。**未做**：部署到真正的 Mac mini（要把 `jobs.py` 一起複製過去）、iOS 改用佇列與管理者介面。

## Android：Google 雲端硬碟備份與取回（2026-11-24）

設定頁「Google 雲端硬碟備份」：連結帳號（`drive.file`，只碰 App 自己建的檔案）→ 每筆錄音一個 zip 放在雲端硬碟「大D 錄音備份」資料夾（報告、逐字稿、meta、可選錄音 m4a）；自動備份（報告完成時，可只用 Wi-Fi）、立即備份（增量）、從雲端取回（只補手機沒有的，錄音解回 wav）。**要先在 Google Cloud 登記 OAuth 用戶端才能用**，步驟、指紋、限制、未驗證項目見 `交接/DRIVE_BACKUP.md`。

## 錄音編號加裝置代碼（2026-11-25）

新錄音編號 = `[food_|imp_|call_]yyyyMMdd_HHmmss_<裝置代碼>`，例 `20261125_001317_gt24`。裝置代碼是每台裝置（手機、手錶各一）第一次用時隨機產生的 4 碼（shared `RecordingIds`，存在 prefs `dylan_ids`）。目的：多台裝置共用 Google 雲端硬碟備份時不會撞號互相覆蓋。舊編號照用；`RecordingIds.timeOf` 新舊都認得（SegmentAssembler 用它推錄音時間）。手錶分段檔名用 `__` 分隔，不受影響。單元測試 `RecordingIdsTest`。iOS 之後也要用同一格式。


## iOS 跟上：佇列、管理者、裝置代碼、飲食語言、「檔案」分頁（2026-11-25，Mac mini）

- **大D的主機已部署**新版（`server.py`、`pairing.py`、`jobs.py`），`jobs_test.py` 10/10；真主機用 `/v1/jobs` 跑一筆真錄音：排隊 → 完成（`purged=true`）→ DELETE。原本配對的兩台都自動是管理者。
- **主機小改**：`GET /v1/jobs/<id>?wait=秒`（最多 1500）會等到做完或逾時才回。iPhone 在背景只能用系統的背景下載任務，沒辦法每幾秒查一次，所以用長等待拿結果；不帶 `wait` 跟以前一樣馬上回（Android 不受影響）。
- **錄音編號**：`RecordingID.make(prefix:)` = `[food_|imp_|call_]yyyyMMdd_HHmmss_<4碼>`，代碼存在各自的 UserDefaults（iPhone、Apple Watch 各一組）。匯入改加 `imp_`；通話錄音（廣播擴充寫的資料夾名還是時間）收進來時改成 `call_…_<代碼>`。`RecordingID.date(of:)` 新舊格式都認得。
- **佇列**（`LocalAI`、`GeminiJobs`）：health 有 `jobs` → 背景上傳到 `/v1/jobs`，工作編號存 `host_job.txt`，用背景下載任務查 `?wait=20`（App 在前景）/ `?wait=1500`（背景）；App 被停掉 / 強制關閉後重開，有 `host_job.txt` 就接著查、不重傳；主機回 404 重送一次；連不到超過 15 分鐘改用 Gemini / Apple；做完 DELETE。分析中的說明顯示「排隊中：前面還有 N 筆，約 X 分鐘」。報告「基本資料」多「隱私」行（`Meeting.hostCleanup`，文字跟 Android `cleanupText` 一樣；舊主機也寫「都已刪除」）。刪除還在排隊的錄音會通知主機丟掉。
- **管理者**：health / devices 回 `admin=false` 時，設定頁不顯示配對密碼、模型選單、裝置清單，多一行說明；管理者在裝置清單（科技模式）可「設管理者／改一般」。
- **飲食語言**：飲食頁「記錄這一餐」上方 國語／台語・國台語／客語＋腔調（跟主頁同一個設定）；飲食詳情頁本來就能換語言重新產生；Gemini 飲食也帶台語／客語說明（同一個 prompt）。台語、客語的飲食不走 Apple 裝置上的模型（聽不懂）。
- **「檔案」分頁**（`FilesView.swift`）：摘要、雲端備份卡（目前寫「準備中」）、全部／錄音／飲食篩選、每筆大小；點一筆：打開、分享錄音檔（m4a）、只刪錄音檔（保留報告）、刪除整筆，刪除前都確認。底部五個分頁平分寬度。
- **驗證**：模擬器配真主機：匯入一段錄音 → `imp_20261125_003533_9pgp` → 主機佇列 → 完成 → 主機上那筆已刪、報告有「隱私」行；「檔案」分頁、只刪錄音檔、飲食頁語言選擇看過。**未做**：Google 雲端硬碟備份（要先在 Google Cloud 建 iOS OAuth 用戶端）；真機上背景長等待；Apple Watch 錄音的新編號只編譯過、沒實測。

## iOS 介面重新設計：主題 A 清晰／C 暖和日常、新分頁（2026-11-25）

設計稿（三個方向的比較，使用者選 A、C）：Claude 的設計畫布「大D 介面重新設計」。**Android 也要跟上**，數值照下面：

- **主題**（設定 → 外觀主題，兩個選項；舊的深色 / 淺色 / 水墨 / 自動先拿掉，舊設定值一律變「清晰」；手錶維持深色）：
  - **清晰**（預設）：底 `#F5F6F8`、卡片白、框線 `#E3E6EB`、字 `#101828` / 次要 `#5D6675`、重點藍 `#1F5BD8`（單色，不用漸層）、錄音紅 `#D0312D`、成功 `#1E7A4C`、警告 `#A35A00`；卡片圓角 16。
  - **暖和日常**：底 `#FBF8F4`、卡片白、框線 `#EDE6DD`、字 `#2B2622` / 次要 `#6E655D`、重點＝錄音 珊瑚紅 `#C4492C`、飲食 / 成功 鼠尾草綠 `#3E7A58`；卡片圓角 22。
  - 新主題的小標題不再用大寫等寬字；語言選擇改成灰軌道＋白色滑塊（iOS 分段控制的樣子）。
- **底部分頁**：今天｜資料庫｜（中間錄音鍵）｜飲食｜設定。中間鍵任何分頁一按就錄、錄音中變停止鍵、長按可選「記錄飲食」。「檔案」分頁移到資料庫右上角的「管理」（同樣的功能，用 sheet 打開）。
- **今天**：日期＋「今天」大標；一張「開始錄音」卡（紅色錄音鍵、辨識語言、飲食／通話／匯入三個小按鈕）；處理中（顯示排隊位置）；今天的記錄清單（時間、國／台／客 或「餐」標籤、標題、摘要；右上今日熱量）。錄音中卡片改成一般卡片底：計時、語言、音量條（重點色）、紅色停止鍵。
- 未做：錄音中的全螢幕畫面（設計稿 A 的第 2 張）、報告頁改成分頁（重點／逐字稿／待辦／資訊）、資料庫把飲食也合進來。模擬器麥克風這次打不開，錄音中卡片沒實際看到。

**Android 已跟上（2026-11-25）**：`ui/theme/Color.kt` 的 `ClearPalette` / `WarmPalette`（同上色碼），`ThemeMode` 只剩 清晰 / 暖和日常（舊值當清晰），`Brand.CardRadius` 16 / 22；手錶一律推 dark。底部分頁 `BottomNav.kt`：今天｜資料庫｜中間錄音鍵（長按「記錄飲食」）｜飲食｜設定；「檔案」分頁改成資料庫右上「管理」（route `files`）。「今天」= `DashboardScreen.kt`（開始錄音卡、處理中含排隊、今天的記錄＋今日熱量）。語言選擇改成灰軌道白滑塊（`Segmented`）；錄音中卡片改一般卡片＋紅色停止鍵。啟動畫面改淺色。未做的項目同 iOS。

**排布與配色分開（2026-11-25，使用者要求，Android 已做，iOS 要跟上）**：設定裡兩個獨立選項，任意組合。
- **排布**（`layout_mode`：`quick` 預設 / `overview`；名字照用途取，**不要叫新版 / 舊版**，之後還會加其他排布）：**快錄**＝今天｜資料庫｜中間錄音鍵｜飲食｜設定（檔案在資料庫「管理」）；**總覽**＝主頁｜錄音｜飲食｜檔案｜設定（主頁是問候、快捷方塊、今日統計、最新報告，錄音頁有手機錄音卡，選中分頁是漸層膠囊）。1.1.87 存的 `new` / `classic` 讀成快錄 / 總覽。Android：`LayoutMode`、`OverviewDashboard.kt`、`BottomNav.kt` 的 `OverviewBottomNav`。
- **配色**（`theme_mode`：`clear` 預設 / `warm` / `dark` / `ink`，兩行兩格選）：深色、水墨用原本的調色盤（深色有漸層，水墨標題用襯線字）；手錶：水墨→水墨，其他→深色。舊值 light / system 當清晰。卡片圓角：清晰 16、暖和 22、深色 / 水墨 20。
- **iOS 已跟上（2026-11-25）**：`LayoutMode`（`layout_mode`：`quick` / `overview`，`RootView.swift`；1.1.87 的 `new` / `classic` 啟動時換成新值）、`OverviewDashboard.swift`（原本的主頁原樣搬回）、`OverviewBottomNav`；設定頁「排布」（快錄／總覽）＋「配色」（兩行兩格）。總覽時資料庫標題是「錄音」、沒有「管理」（有「檔案」分頁）。手錶：水墨→水墨，其他→深色。模擬器看過 快錄＋暖和日常、總覽＋深色。

**設定「介面」整合（2026-11-25，使用者要求）**：原本分開的「介面模式」「排布」「配色」三個區塊合成一個「介面」卡，裡面三列：排布（快錄 / 總覽）、資訊量（商用 / 科技，原介面模式，存值不變 ui_mode）、配色（四格）；三個選擇各自獨立。放在系統狀態卡後面。iOS 照做。
- **iOS 已跟上**：設定頁一張「介面」卡（系統狀態卡後面），三列 排布／資訊量／配色；存值不變。

## 飲食同步到健康（1.1.90）

- 設定 →「健康同步」：一個開關「飲食同步到健康」，預設關。打開時跳系統授權（只要求「寫入營養」，不讀任何健康資料）。
- **Android**：寫 Health Connect（`HealthSync.kt`，`androidx.health.connect:connect-client:1.1.0`）。每筆飲食一筆 `NutritionRecord`：時間＝錄音時間、餐別（早/午/晚/點心）、名稱、熱量、蛋白質、碳水、脂肪；`clientRecordId` ＝ 記錄 id（重複同步是更新不是重複），刪除記錄也從健康刪除。觸發點在 `MeetingStore.update`（飲食變成 DONE 或營養改了）與 `MeetingStore.delete`。打開開關時與「同步過去的記錄」會補寫所有已完成的飲食。
- **Google** ＝ Health Connect 本身；**Samsung Health** 沒開放一般 App 直接寫入，靠 Samsung Health → 設定 → Health Connect 同步（卡片上有「開啟」按鈕帶過去）。
- **Apple 健康**：只在 iOS，用 HealthKit 寫 `dietaryEnergyConsumed`、`dietaryProtein`、`dietaryCarbohydrates`、`dietaryFatTotal`（同一個 HKCorrelation food，metadata 放記錄 id 以便更新 / 刪除）。設定卡片一樣叫「健康同步」，列出 Apple 健康；Android 卡片上 Apple 那列只寫「只在 iPhone 版」。
- 隱私說明頁：`HealthPrivacyActivity`（Health Connect 授權畫面的「privacy policy」連結會開它）。

- **iOS 已跟上**：`HealthSync.swift`（HealthKit，只要求寫入 4 種營養、`read: []`）。每筆一個 `HKCorrelation(.food)`，correlation 與四個樣本都帶 `HKMetadataKeySyncIdentifier`＝記錄 id、`HKMetadataKeySyncVersion`＝現在毫秒，`HKMetadataKeyFoodType`＝標題「：」後面；kcal＝0 不寫（之前寫過就刪）。觸發：`MeetingStore.save`（飲食變 DONE 或營養/標題/時間改了）、`MeetingStore.delete`。設定「健康同步」卡在「介面」卡後面（iOS 沒有飲食記錄區塊），列 Apple 健康 / Google 健康 / Samsung Health（後兩個寫「只在 Android 版（Health Connect）」），「同步過去的記錄」、「上次同步 M/d HH:mm · N 筆」。entitlement `com.apple.developer.healthkit`，`NSHealthUpdateUsageDescription` / `NSHealthShareUsageDescription`（繁中）。模擬器驗過：授權畫面只有寫入、補寫、重複同步是更新不是重複、刪除記錄健康也刪。真機簽章需要 App ID 有 HealthKit（Xcode 自動簽章會加；使用者自己按）。

## 飲食熱量改用食藥署資料（1.1.92）

- App 內建 `app/src/main/assets/nutrition/tfnd.json`（278 KB，2,122 種食物，每 100 克的熱量、蛋白質、脂肪、碳水、纖維、糖、鈉）。來源：衛福部食藥署「食品營養成分資料集」（政府資料開放授權條款－第1版，可商用、要標示來源；「關於與授權」→「內建資料」有寫）。更新：下載 ZIP 後跑 `python -I tools/gen_tfnd.py <zip>`（同一食物不同取樣月份會合併取平均）。
- 提示詞（`FoodLog.PROMPT` / `TEXT_PROMPT`）附上資料庫名稱清單（約 1.3 萬字），AI 把一餐拆成食材，每樣一行 `ITEM: 食物=…; 份量=…; 克=…; 對照=<清單完全相同的名稱或 無>; kcal=…; protein=…; carbs=…; fat=…`，油、糖、醬料另列一行。
- `FoodLog.finish`：對照名稱完全相同、而且跟 AI 自己估的熱量差在 0.4～2.5 倍內，才用資料庫數字（克數 × 每 100 克）；否則用 AI 的。App 自己產生「## 飲食內容」表格（多一欄「來源」：食藥署：名稱 / AI 估算）與「## 合計」，摘要改成「午餐約 X 大卡，蛋白質 Yg」。沒有 ITEM 行（舊格式、大D的主機目前的提示詞）就照舊。
- 大D的主機的飲食提示詞還沒改（Qwen3-8B 多 1.3 萬字清單會慢），之後再評估。
- iOS 要照做：同一份 tfnd.json、同樣的提示詞與 ITEM 格式、同樣的 0.4～2.5 倍檢查與表格。測試：`FoodDbTest`。

- **iOS 已跟上**：`ios/Dylan/Nutrition/tfnd.json`（同一份，複製過來；更新時兩邊一起換）、`FoodDB.swift`（`FoodDB.find` / `promptList`，`FoodLog.parseItems` / `finish`，同樣的完全相同名稱＋0.4～2.5 倍檢查、表格「來源」欄、合計、摘要）、`GeminiClient.foodPrompt`（有資料就用 `foodDBPrompt`，照抄 Android dbPrompt；舊版留 `legacyFoodPrompt`）、`MeetingStore.geminiReplied` 走 `FoodLog.finish`（大D的主機沒 ITEM 行 → 照舊）。Apple 裝置端模型（飲食用 `AppleAI.food`）沒有帶清單（1.3 萬字超過它的上下文），照舊 AI 估。設定最下面「內建資料」卡（iOS 沒有關於頁）。FoodDbTest 的案例用 Swift 跑過全過；真的 Gemini 飲食錄音還沒在 iOS 跑過。

## 拍照記錄飲食（1.1.93）

- 入口：快錄的中間錄音鍵長按 → 選單「說：記錄飲食」「拍：拍照記錄」「拍＋說：拍照再補一句」；飲食分頁「記錄這一餐」下面多一顆「拍照記錄（最多 3 張）」（兩種排布都有）。拍照畫面可以切換「只拍照 / 拍照＋口述」，相機或相簿，一餐最多 3 張。
- 照片：系統相機（FileProvider，不需要相機權限）或系統照片選擇器（不需要權限）。一律轉正、縮成長邊 768 px、JPEG 品質 80（約 60–120 KB），重新編碼順便去掉 EXIF（GPS）。存成記錄資料夾的 `photo_1.jpg`…（`FoodPhotos.kt`），Drive 備份自動包含。
- 只拍照：建一筆 `food_` 記錄，`source = "photo"`、長度 0，詳情頁顯示「拍照 時間」、不顯示辨識語言。拍＋說：照片先放 `FoodPhotos.pendingForVoice`，手機錄音開始時接進那筆飲食記錄。
- 處理：有照片一律走 Gemini（`gemini-3.8-flash` / `3.5-flash-lite`，免費額度就夠；768 以內一張約 258 token），照片用 `inline_data` 夾在請求裡，有錄音照舊上傳。大D的主機與組合式還看不懂圖片，有照片時不走。沒有 Gemini 金鑰 → 失敗訊息「照片辨識飲食需要 Gemini（免費）」。
- 提示詞多兩條：依照片估份量、照片與口述不同以口述為準；看到包裝「營養標示」就照標示算，「對照」填「營養標示」→ 表格來源欄寫「營養標示」，合計寫幾樣依營養標示。其他照樣對照食藥署資料。
- 詳情頁上方顯示照片（點一下全螢幕）。iOS 要照做（PHPicker / 相機需要 NSCameraUsageDescription）。

- **iOS 已跟上**：`FoodPhotos.swift`（縮圖：`UIGraphicsImageRenderer` 轉正、長邊 768、`jpegData(0.8)` 重新編碼不帶 GPS；`FoodPhotoSheet` 只拍照／拍照＋口述、相機＋`PhotosPicker`、最多 3 張；`FoodPhotoStrip` 詳情頁最上面、點一下全螢幕）。入口：快錄中間錄音鍵長按「說：記錄飲食」「拍：拍照記錄」「拍＋說：拍照再補一句」，飲食分頁「拍照記錄（最多 3 張）」。只拍照 source = photo、長度 0、沒有 lang，詳情「拍照 時間」、沒有辨識語言；拍＋說照片放 `FoodPhotos.pendingForVoice`，`PhoneRecorder.begin` 接進記錄（錄不了音就改成只拍照的記錄）。有照片一律 Gemini（只有照片時跳過上傳直接 generate，`generateBody` 夾 inline_data；免費 flash 模型），隱私模式或沒金鑰就失敗並寫原因。提示詞兩條、對照=營養標示 → 來源「營養標示」、合計寫幾樣依營養標示。NSCameraUsageDescription 繁中。模擬器驗過：相簿選 2 張 → 768 px、沒有 GPS；沒金鑰的失敗訊息；詳情照片與全螢幕。真的 Gemini 照片辨識、相機（模擬器沒有）、拍＋說（模擬器麥克風不能錄）還沒驗。
- **iOS 拍攝地點／錄音地點（跟 Android 4e3146d）**：iOS 之前完全沒有地點，這次一起補：`ios/Dylan/Geo.swift`（`GeoFix` 存記錄資料夾 `geo.json`，欄位跟 Android 一樣 lat/lon/accuracy/at/place/source；`GeoStore.save` 用 CLGeocoder 繁中反查，`placeName` 照 Android 去重與中外文接法；`GeoLocator` 用 CLLocationManager 要一次新定位、最多 20 秒，拿不到用 10 分鐘內的最後位置）。權限 NSLocationWhenInUseUsageDescription（繁中），第一次按錄音或打開拍照時問一次（`asked_location`），拒絕照樣錄 / 拍、只是沒有地點。手機錄音（含拍＋說）開始時定位；只拍照：打開拍照畫面就開始定位，送出後最多再等 5 秒存進記錄再交給 AI（取消或選拍＋說就停掉）。AI 提示詞時間後面加「，錄音地點：…」（只拍照是「，拍攝地點：…」）。顯示：詳情頁標題下「地點 …（±N m）›」、報告「基本資料」加「地點」，點了開 Apple 地圖。手錶錄音在 iOS 還沒有地點（Android 由手機代為定位）。模擬器驗過：地名組法 4 例、放一個 geo.json 後詳情與基本資料都顯示地點；真的定位（要使用者允許定位）還沒驗。

## 不到 1 秒的錄音不送辨識（1.1.94）

- 手機錄音（會議、飲食口述）一按就停、不到 1 秒（`PhoneRecordingService.MIN_RECORDING_SEC`）：整筆刪掉、不送辨識，錄音卡顯示「錄音不到 1 秒，沒有送出辨識」，手錶遙控的會收到「錄音不到 1 秒，已取消」。「拍＋說」有照片時口述太短 → 當成只有照片照樣處理。
- 手錶錄音也一樣：`ProcessMeetingWorker` 開頭在分段全部到齊後檢查 audio.wav 長度，不到 1 秒就刪掉。匯入的檔案、通話錄音不受影響。iOS 要照做。

- **iOS 已跟上**：`MeetingStore.assemble` 分段接好後檢查（`minRecordingSec` = 1.0，只看 source phone / watch）：飲食有照片 → 刪錄音、長度 0，當成只有照片處理；否則整筆刪掉，手機錄的 `PhoneRecorder.tooShort()` 顯示「錄音不到 1 秒，沒有送出辨識」（跟「沒有錄到聲音」同一個提示），手錶錄的回報「錄音不到 1 秒，已取消」。模擬器用兩筆 0.5 秒的假分段驗過（手錶那筆刪掉、飲食＋照片那筆變只有照片）。

## 水墨背景畫（1.1.95）

- 水墨配色多一個「背景畫」選擇（設定 → 介面 → 配色選水墨才出現）：孤舟（預設）/ 荷塘 / 魚蝦 / 無，存在 `ink_bg`（boat / lotus / shrimp / none）。
- 畫是原創、程式產生的（`tools/ink_bg.py`，`設計/水墨背景` 有 SVG 原圖與比較圖；一共畫了 5 張，使用者選了孤舟寒江、荷塘清趣、魚蝦戲水）。App 用 1080×2400 WebP（`res/drawable-nodpi/ink_bg_*.webp`，各約 20 KB），鋪滿整個螢幕（含狀態列後面），ContentScale.Crop，捲動時背景不動。
- 有背景畫時：卡片底色 86% 不透明、分頁列 90%，畫隱約透出來，字照樣清楚。畫都放在邊角與下方，日期、標題、卡片位置留白。
- iOS 要照做：同樣三張 WebP（iOS 14+ 支援）、同樣的選擇與透明度。

- **iOS 已跟上**：`ios/Dylan/InkBG/ink_bg_{boat,lotus,shrimp}.webp`（同三張，複製過來）；`InkBg`（`ink_bg`，預設 boat）與 `AppBackdrop`（`ThemeStore.swift`：宣紙底＋畫 aspect-fill 鋪滿含狀態列、捲動不動）；`Brand.painting` / `Brand.cardFill`（卡片 86%）、兩種分頁列 90%。設定「配色」下面水墨才出現「背景畫」分段＋說明。換畫不會整頁重畫（只有切到 / 切離「無」才重畫，因為卡片透明度要變）。模擬器看過三張畫、快錄與總覽。

## 深色改成浮世繪（1.1.96）

- 配色「深色」（dark）拿掉，改成「浮世繪」（`ukiyoe`）。舊的 `theme_mode = dark` 讀成浮世繪。手錶照樣是深色（OLED 省電；只有水墨會推到手錶）。
- 浮世繪是淺色版畫風：和紙底 #F0E4C8、卡片 #F8F2E4、墨字 #2A2522、重點普魯士藍 #1E3A6E、錄音朱紅 #C8402B、成功松綠 #2F5E4C；卡片圓角 12；標題用襯線字（跟水墨一樣）。`UkiyoePalette`、`Brand.isUkiyoe`。
- 背景畫（設定 → 介面 → 配色選浮世繪才出現「背景畫」）：藝伎武士（預設）/ 靈鶴 / 大阪城 / 無，存在 `ukiyoe_bg`（geisha / crane / castle / none）。圖在 `res/drawable-nodpi/ukiyoe_bg_*.webp`（1080×2400，各約 40–50 KB），原創、`tools/ukiyoe_bg.py` 產生（`設計/浮世繪背景` 有 6 張 SVG 與比較圖；使用者選了後三張）。
- 畫的最上面一道普魯士藍漸層（版畫天空），只在狀態列後面 → 有背景畫時狀態列改淺色圖示（導航列維持深色圖示）。`AppTheme.art` 是目前要鋪的畫（水墨或浮世繪），卡片 86%、分頁列 90%。
- iOS 要照做。

- **iOS 已跟上**：`ThemeMode.ukiyoe`（取代 dark；存的 dark 讀成 ukiyoe；`Palette.dark` 只剩手錶用）、`Palette.ukiyoe`（照上面的色碼，平塗、圓角 12、`Brand.serifTitles` 襯線標題、`isNew` 樣式）、`UkiyoeBg`（`ukiyoe_bg`，預設 geisha）、`ios/Dylan/InkBG/ukiyoe_bg_*.webp`；`ThemeStore.art` 是要鋪的畫（水墨或浮世繪）。狀態列：SwiftUI 沒有 API，`StatusBar`（ThemeStore.swift）把根 UIHostingController 的 preferredStatusBarStyle 換成依 `statusOnDark` 回答（有浮世繪畫 → 淺色圖示，其他 → 深色圖示）。模擬器看過：舊的深色開起來是浮世繪＋藝伎武士、狀態列白字；選「無」變回深色字。

## 飲食內容改成清單（1.1.97）

- 報告裡有「熱量」欄的表格（飲食內容）不再一欄一欄排（7 欄擠在一行，「來源」被擠成一字一行），改成一張卡、一樣食物一段：「食物名 …… 366 大卡」／「一碗 · 約 200g · 蛋白質 6g · 碳水 82g · 脂肪 1g」／來源小標籤（食藥署：名稱＝綠、營養標示＝藍、AI 估算＝灰）。欄位用表頭名字找，舊格式（沒有來源欄）也適用。`ReportViews.kt` 的 `FoodTable`。
- 其他表格的欄位改成自動換行（FlowRow），不會擠成直排。iOS 要照做。

- **iOS 已跟上**：`ReportViews.swift` 的 `FoodList`（`ReportView.grouped` 把有「熱量」欄的連續列合成一張卡；欄位用表頭名字找；來源標籤 食藥署＝success、營養標示＝blue、AI 估算＝faint，各 10% 底色）。其他表格 iOS 本來就是一列一張小卡、一欄一行（不會擠），沒改。模擬器看過三種來源。

## 首頁問候（1.1.98）

- 快錄的「今天」頁大標不再寫「今天」，改成有溫度的問候（`ui/Greeting.kt` 的 `greetingFor`）：大標依時段（早安 / 週末早安 / 午安 / 下午好 / 傍晚好 / 晚上好 / 夜深了），下面一句小字依時段、星期與今天記了什麼（中午沒記午餐會問「午餐吃了嗎？」、晚上說今天記了幾筆、吃超過目標會提醒明天清淡一點、星期五打氣、週末放鬆）。同一天同一時段固定同一句，每分鐘檢查時段。總覽排布的主頁也用同一套（取代原本只有早安 / 午安 / 晚安）。底部分頁名字照樣叫「今天」。測試：`GreetingTest`。iOS 要照做。

- **iOS 已跟上**：`ios/Dylan/Greeting.swift`（`Greeting.at` 照抄 greetingFor 的時段、星期與句子，依一年中的第幾天挑；`Greeting.now` 照 Android 呼叫處算今天的記錄數、午／晚餐、熱量）。快錄的「今天」：日期、問候大標（水墨／浮世繪用襯線字）、一句小字；總覽主頁：大標、小字、日期（淡色）。都用 `TimelineView(.everyMinute)` 每分鐘更新。GreetingTest 的案例用 Swift 跑過全過；模擬器看過兩種排布。

## 暖和改成台灣（1.1.99）

- 配色「暖和」（warm）拿掉，改成「台灣」（`taiwan`），以科技為主題的夜藍深色——現在唯一的深色配色。舊的 `theme_mode = warm` 讀成台灣。手錶照樣深色。
- 配色 `TaiwanPalette`：底 #08121D、卡片 #12212F、surfaceHigh #1A2D3E、surfaceHigher #223A4F、框線 #24435A、重點晶片青 #2CC8D8、藍 #4F9BE0、梅花紅 #E0475B（錄音、violet）、成功 #3DD6A0、警告金 #E9B949、錯誤 #FF6B6B、字 #E6F1F5 / #8FA8B6 / #5E7685；主要按鈕底 #178C9C（白字）。卡片圓角 16、單色重點。`Brand.isDark`＝台灣。
- 深色：狀態列、導航列都用淺色圖示（`WristAI_ProjectTheme(onBarsChanged = (statusDark, navDark))`；浮世繪有背景畫時只有狀態列淺色）。
- 背景畫（配色選台灣才出現「背景畫」）：島嶼電路（預設）/ 晶圓 / 夜城 / 無，存在 `taiwan_bg`（island / wafer / city / none）。圖在 `res/drawable-nodpi/taiwan_bg_*.webp`（各約 26–34 KB），原創、`tools/taiwan_bg.py` 產生，不用任何公司名稱或商標；島嶼電路是照實際海岸經緯度畫的點陣台灣、北回歸線、台北—新竹—台中—台南—高雄的連線。
- iOS 要照做。
- **iOS 已跟上**：`ThemeMode.taiwan`（取代 warm；存的 warm 讀成 taiwan）、`Palette.taiwan`（照上面色碼，isDark、accent 單色 #178C9C 給按鈕、cyan #2CC8D8 當重點字色、圓角 16、isNew 樣式）、`TaiwanBg`（`taiwan_bg`，預設 island）、`ios/Dylan/InkBG/taiwan_bg_*.webp`。深色 → `preferredColorScheme(.dark)`（home indicator 淺色），`statusOnDark` 對任何深色配色都成立（狀態列淺色圖示）。模擬器看過三張畫、狀態列白字，換回浮世繪後狀態列照舊。

## 國語夾英文、更多辨識語言（2026-11-26）

- **國語夾英文**：Gemini 共用規則（`GeminiReportGenerator.TYPE_RULES`）加一句：夾在中文裡的英文（術語、縮寫、人名、品牌、產品名）逐字稿和報告都照原文寫英文，不翻譯、不寫成同音字。國語提示文字改「夾雜英文也選這個」。
- **其他語言**（`SpeechLang`）：英語 `en`、日語 `ja`、韓語 `ko`、粵語 `yue`、越南語 `vi`、泰語 `th`、印尼語 `id`；每個有一字標籤（英日韓粵越泰印）、手機內建辨識的 `locale`（en-US…）。`other` = 這七個。
  - 選單：國語 / 台語 / 客語 / 其他 ▾（分段控制第 4 格，點了開選單，選了顯示語言名；`Segmented(reclickable=)`）。主頁、飲食、詳情頁共用 `LangPicker`。
  - Gemini：`geminiNote` 要求逐字稿照原文（粵語寫粵語字），標題、摘要、報告用繁體中文。
  - 大D的主機：health 多 `langs`（陣列）才送；舊主機沒有這欄 = 只有 zh/nan/hak，其他語言會寫「大D的主機還不能辨識英語。這次改用 Gemini。」
  - 舊的手機內建辨識（Claude 路線）用該語言的 locale。三星錄音機（Galaxy AI）的語言在錄音機自己設。
  - 手錶：`SpeechLangs.LANGS` 加同一組代號，手錶語言頁自動列出。
- **待做**：主機端（Mac mini）英語等語言的辨識（例如 Whisper / SenseVoice）與國語夾英文的改善、Qwen 報告提示詞同樣規則；iOS 跟上。
- **iOS 已跟上**：`SpeechLang`（UIMode.swift）加 en/ja/ko/yue/vi/th/id，`label` / `short` / `tag` / `hint` / `locale` / `spoken` / `other` 照 Android；`geminiNote` 一字不差（`GeminiClient.prompt` 改用它）；`typeRules` 加國語夾英文那兩行。`LangPicker`：國語 | 台語 | 客語 | 其他 ▾（第 4 格是 SwiftUI `Menu`，選了顯示語言名、打勾），主頁兩種排布、詳情頁共用。大D的主機：`Health.langs`（沒有這欄 = zh/nan/hak），不支援就不送，engineNote 寫「大D的主機還不能辨識英語。這次改用 Gemini。」。Apple 備援：其他語言用該語言的 locale 辨識（`AppleAI.transcribe(locale:)`）。逐字稿語言標籤顏色：其他語言用重點色。Apple Watch：iOS 手錶沒有語言清單，手錶錄音用 iPhone 上選的語言，新語言自動適用。模擬器看過選單、選粵語後那格與說明。
- **主機（local-ai/server.py）已做一部分**：health 加 `"langs"`（目前 zh/nan/hak，跟以前一樣；要加別的語言時把代號放進 `LANG_ASR`）；Qwen 報告共用規則加國語夾英文那兩行（多一句：辨識把英文聽成同音中文字時依上下文改回英文）。還沒做：多語言語音辨識（Whisper / SenseVoice 要先下載模型、實測），以及 FunASR paraformer-zh 夾英文的實測。主機上執行中的那份要重新部署、重啟才生效。

## 報告語言、介面語言設定（2026-11-26）

- **報告語言**（`ReportLang.kt`，設定 `report_lang`：auto / zh / en / ko；auto = 跟介面語言：中文 → 繁中、韓文 → 한국어、其他 → English）。`ProcessMeetingWorker.doWork` 開頭設 `ReportLang.active`。
  - 提示詞只有中文一份：`ReportLang.localize` 換章節標題（## Summary / ## 요약…）、表頭、說話者代號（Speaker A / 화자 A）、「未知」「無」等固定字，最後加一條「報告語言」規則（覆蓋前面的繁中要求；逐字稿照原文；NUTRITION/ITEM 行維持中文欄位與餐別）。Gemini（`generateContent` 的 systemInstruction）、組合式（`Pipeline`）、Claude（`ReportGenerator`）都套用。
  - 解析三種語言都認得：`Speakers.namesFromReport`、`ReportViews`（說話者表格、摘要「無」、飲食表格欄位）、`LongMeeting` 名單。
  - 飲食報告 App 自己產生的「飲食內容 / 合計 / 來源 / 摘要」跟著報告語言（`FoodWords`）；NUTRITION 的餐別一律中文（健康同步、問候語靠它）。
  - 大D的主機：送 `X-Report-Lang`（主機還沒實作，照舊中文）。
  - 測試：`ReportLangTest`。
- **iOS 已跟上（報告語言）**：`ios/Dylan/ReportLang.swift`（`ReportLang` 照 Android：`localize` 換章節標題、表頭、說話者代號、固定字，規則文字一字不差；`isSpeakerHeading` / `isSummaryHeading` / `isNone` / `isSpeakerColumn` / `isNameColumn` / `isSpeakerCode` / `isUnknownName`；`FoodWords` 三種語言）。Gemini 的 systemInstruction 套 `ReportLang.current.localize`；`FoodLog.finish` 用 `FoodWords`；`Speakers.names`、`fillEmptySummary`、`summarySection`、報告表格（飲食欄位別名、「None / 없음」當空白）、逐字稿說話者（Speaker A / 화자 A）三種都認得；大D的主機送 `X-Report-Lang`。Apple 裝置端整理的報告還是中文標題（Apple 模型那條沒改）。
- **主機（local-ai/server.py）已做**：讀 `X-Report-Lang`（zh/en/ko，沒有 = 繁中），`localize()` 套在 Qwen 的報告、長錄音筆記、飲食提示詞；逐字稿的說話者代號跟著換成 Speaker A / 화자 A。主機上執行中的那份要重新部署、重啟才生效。
- **介面語言**（`AppLocale.kt`）：跟系統 / 繁體中文 / English / 한국어。13+ 用系統的個別 App 語言（`LocaleManager`，`res/xml/locales_config.xml`），12 以下存設定、`MainActivity.attachBaseContext` 套用。設定頁「介面」卡最上面兩個選擇。字串抽到 `strings.xml` 的工作接著做。

## 介面多語言：繁中 / English / 한국어（2026-11-26）

- **做法**：程式照舊寫中文，顯示前查表。`shared/.../I18n.kt`：`"中文".tr`、`"今天記了 {0} 筆".trf(n)`（{0}{1} 可換順序）；查不到 → 原文。對照表 `shared/src/main/assets/i18n/strings.json`（{"中文": {"en", "ko"}}，約 920 句），**iOS 直接用同一份**。
- `I18n.lang` 在 `WristAiApp` / `WearApp` 啟動時依介面語言設好；介面語言換了 → `WristAiApp.restartIfLanguageChanged` 重啟 App（列舉、一開始就算好的字才會換；錄音中不重啟）。日期：`I18n.locale`、`I18n.weekdayShort`。
- 手錶跟手機的介面語言：`PATH_UI_LANG`（跟主題一起推），手錶存成 override，畫面開著就重開。
- **不翻的**：提示詞、存檔用的識別字（步驟名稱、餐別、`hostCleanup` 存中文原文、顯示時 `.tr`）、比對用的字（`== "…"`、`in setOf`、表格欄位名）。
- 工具：`tools/i18n_wrap.py`（把顯示用中文包成 `.tr`/`.trf`，有排除規則）、`tools/i18n_keys.py --missing`（列出沒翻的句子）。新增文字：寫中文加 `.tr`，跑 `--missing`，把英文、韓文補進 strings.json。`I18nTest` 會檢查每句都有翻、參數一致。
- 名稱：大D → Dylan；大D的主機 → Dylan Host / Dylan 호스트。
- 模擬器英文、韓文、繁中逐頁看過（今天、資料庫、飲食、設定、詳情）；App 內切語言會重啟並生效。手錶畫面沒在模擬器看（只有編譯）。
- **iOS 已跟上（介面語言）**：`ios/Dylan/I18n.swift`（`"中文".tr`、`"…{0}…".trf(x)`，查 `ios/Dylan/i18n/strings.json`——共用表的複本，改了共用表要跑 `python3 tools/i18n_ios.py --sync`）。語言設定 `ui_lang`（auto / zh / en / ko；auto 跟系統：中文 → 繁中、韓文 → 한국어、其他 → English），啟動時決定；iOS 不能自己重啟，換了會提示「從 App 切換器把大D 往上滑關掉，再重新開啟」。日期：`Fmt.locale` 啟動時設成 `I18n.locale`。設定「介面」卡最上面「介面語言」「報告語言」兩個分段選擇。
  - 工具 `tools/i18n_ios.py`：`--wrap 檔案…`（把顯示用中文包成 .tr / .trf，`\(x)` 換成 {0}；不包比對、鍵、步驟名稱、原始字串、提示詞）、`--missing`、`--sync`。iOS 獨有的 242 句已補進共用表（英文、韓文）。
  - 不翻的：提示詞（Gemini、Apple、geminiNote）、存檔的步驟名稱（aiStep；顯示時 `.tr`，排隊文字 `LocalAI.isQueueText` 中文與目前語言都認得）、比對用的字。
  - 還沒做：Apple Watch（iOS 手錶 App 還是中文；Android 手錶跟手機介面語言）、系統權限說明文字（相機、定位、健康、麥克風仍是中文，要加 InfoPlist.strings）。模擬器看過英文的主頁、錄音清單、詳情、設定，以及切回繁中；韓文沒逐頁看。

## 即時翻譯（2026-11-26，獨立一頁）

- **頁面** `ui/LiveTranslateScreen.kt`（route `translate`）：說的語言（同錄音的辨識語言）、翻譯成（繁中 / English / 한국어 / 日本語，預設介面語言，跟來源一樣就中↔英）、開始錄音並翻譯 / 開始翻譯（目前的錄音）/ 停止翻譯 / 停止錄音、字幕清單（原文小字、譯文大字，新的在下面自動捲）。入口：主頁錄音卡的「文A 翻譯」、手機錄音中卡片的「即時翻譯」（`TranslatePage.open()`）。
- **引擎** `LiveCaptions.kt`：`PhoneRecordingService` 錄音迴圈 `LiveCaptions.feed` → 佇列 → pipe → 手機內建辨識（`EXTRA_AUDIO_SOURCE` + 分段 + 暫時結果，Android 13+），一段結束 / 出錯自動接下一段，錄音不受影響。一句辨識完 → ML Kit 裝置端翻譯（`com.google.mlkit:translate`，每種語言第一次下載約 30 MB）；翻成中文是簡體 → ICU `Hans-Hant` 轉繁體。錄音停止時字幕一起停。
- 離線語音沒有那個語言：`triggerModelDownload`（系統詢問下載，同一語言這次開 App 只問一次），這次改用線上辨識，畫面寫「聲音會傳到 Google 辨識」。台語、客語、粵語不支援（手機辨識不了）。
- **手錶**：每句譯文 `PATH_CAPTION` 推給手錶，手機錄音中畫面顯示最新一句（最多 3 行）。
- 測試：debug 版可用 `adb shell am start -n com.example.wristai/.MainActivity --es debug_caption_wav <app 內的 wav> --es debug_caption_lang en --es debug_caption_target zh` 餵一個 16 kHz 單聲道 WAV（模擬器沒辦法說話）。模擬器實測：Windows TTS 英文 → 線上辨識 → 繁中譯文正確。手錶顯示沒在模擬器看過。

- **2026-11-26 修正**：三星手機預設的辨識服務可能不接受直接送錄音（Fold5 中→英沒有字幕）。`LiveCaptions.engines`：離線 → Google 線上服務（明確指定元件）→ 其他服務；同一個服務連續出錯 3 次而且一句都沒聽到就換下一個，全部不行才顯示錯誤代碼。翻譯成多了越南語（Tiếng Việt）。
- **大D的主機語言**：不再依 health 的 `langs` 擋掉英語等語言，一律送給主機（`X-Lang`），主機辨識不了會回錯誤、再改用別的引擎。

## iOS：從相簿選影片匯入（2026-11-26，只有 iOS）

- 「匯入」按鈕改成先選來源：「從檔案選（錄音、影片、文字）」或「從相簿選影片」（`ImportSources`，AudioImport.swift；主頁快錄的匯入方塊、錄音頁的「匯入」）。相簿用系統的 `photosPicker`（私密取用，不用照片權限），一次最多 5 段；`VideoFile`（Transferable）把影片複製到暫存（檔名不變，標題就是影片檔名），照一般檔案匯入：`CallInbox.mix` 只取音軌，影像不存，暫存用完就刪。
- 原本「檔案」選檔、從別的 App 分享 / 打開方式送來的影片本來就能匯入（`public.movie`）。
- 選單掛在頁面層的 background（同一個 view 上同時掛 fileImporter / confirmationDialog 會互相吃掉）。
- 模擬器驗過：相簿放一段 7 秒、有國語語音的影片 → 匯入成一筆只有 AAC 聲音的記錄 → 大D的主機產生報告（標題、摘要正確）。Android 沒有這個入口（Android 可以從相簿分享給 App）。

## iOS：即時翻譯、語言都送主機（跟 Android decfa47、9b5d011）

- **即時翻譯頁**（`ios/Dylan/LiveTranslateView.swift`，全螢幕；`TranslatePage.shared.open()`）：說的語言（同錄音的辨識語言）、翻譯成（繁中 / English / 한국어 / 日本語 / Tiếng Việt；預設介面語言，跟來源一樣就中↔英）、開始錄音並翻譯 / 開始翻譯（目前的錄音）/ 停止翻譯 / 停止錄音、字幕清單（原文小字、譯文大字，自動捲到最新）。入口：快錄主頁錄音卡「文A 翻譯」、總覽主頁「文A 即時翻譯」、兩種錄音中卡片的「即時翻譯」。
- **引擎**（`ios/Dylan/LiveCaptions.swift`）：PhoneRecorder 的音訊 tap → `LiveCaptions.feed` → `SFSpeechAudioBufferRecognitionRequest`（先手機上辨識；手機上起不來就改 Apple 線上辨識並寫說明），句尾標點或停頓 1.5 秒算一句，一段結束自動接下一段。翻譯用 Apple「翻譯」框架：`LiveTranslateHost` 掛在 App 最外層，iOS 18 以上 `.translationTask` 拿 session 一句句翻（第一次用某語言系統會問要不要下載）；iOS 17 以下只顯示原文。錄音停止字幕一起停。連續 3 次出錯又沒聽到東西就停字幕並顯示「手機的語音辨識沒辦法邊錄邊辨識（錯誤 N）…」（沒人說話 1110、取消 216/301 不算）。台語、客語、粵語不支援。權限：`NSSpeechRecognitionUsageDescription`（繁中，第一次開始翻譯時問）。
- **手錶**：每句譯文 `pathCaption`（/wristai/caption）推給手錶，手錶錄音頁的狀態文字顯示「文A 最新一句」。
- **語言都送大D的主機**：iOS 拿掉 `Health.langs` 的擋（主機辨識不了會回錯誤，照常改用別的引擎）；詳情頁選其他語言時多一行「逐字稿照X原文寫，報告用報告語言；大D的主機辨識不了時會改用其他引擎。」
- **主機（server.py）**：en/ja/ko/vi/th/id/yue 交給 Breeze（Whisper）並指定 Whisper 語言（粵語用 zh），不再用國語的 FunASR；這些語言的逐字稿不做簡轉繁（粵語照轉）；health 的 langs 列出全部。英文等的準確度沒實測；主機上執行中的要重新部署才生效。
- 測試：debug 版放 `Documents/debug_caption.json`（{"file","lang","target"}）會把那個音檔照實際速度餵進字幕。模擬器的語音辨識起不來（kLSRErrorDomain 300，手機上辨識與線上都一樣），所以字幕與翻譯只在模擬器驗過頁面、失敗時的說明與改線上；真的字幕要在 iPhone 上試。

## 膳食纖維（2026-11-27）

- `Nutrition.fiber`（JSON `fiber`，舊記錄 0）、`Item.fiber`、`FoodDb.Entry.fiber`（tfnd.json 的 `fib`）。提示詞 NUTRITION / ITEM 行多 `fiber=<整數>`，規則「fiber 是膳食纖維（克），算在碳水裡面，不能超過碳水」。
- `fit` 縮小碳水時纖維同比例縮、不超過碳水；表格多「纖維(g)」欄（三語），合計行「碳水 Xg（纖維 Xg）」。AI 自己寫的表格有纖維欄也會讀。
- 顯示：詳情頁頂端第 4 格「纖維」（舊記錄顯示 —）、今日飲食多一行、飲食清單每筆（0 不顯示）。Health Connect 寫入 `dietaryFiber`。
- 營養素不能超過重量：`FoodLog.fit`（蛋白質＋碳水＋脂肪 ≤ 克數，超過依比例縮、熱量照 4/4/9 重算），ITEM 與 AI 自己寫的表格（`fixTable`，克數從份量欄）都套用；舊記錄啟動時修一次（`nutrition_repair_v2`）。

## iOS：飲食營養修正（跟 Android bc57634、d183692）

- `GeminiClient.parseNutrition` 照 Android 放寬：全形＝／：、逗號分隔、中文欄位（餐別／熱量／蛋白質／碳水／脂肪）、粗體 **NUTRITION：**；`stripNutrition` 一樣認得這些寫法。
- `FoodLog`（FoodDB.swift）：`fit`（蛋白質＋碳水＋脂肪超過重量就依比例縮小、熱量照 4／4／9 重算）套在 AI 與營養標示的 ITEM 行；沒有 ITEM 行（大D的主機、舊格式）時 `fixTable` 修 AI 寫的表格（份量欄的克數、拿掉 AI 合計列、換掉合計那一行、摘要重寫），沒改就 `fillFromTable` 用表格加總補 NUTRITION 缺的數字。兩個飲食提示詞加「每樣食物的蛋白質＋碳水＋脂肪（克）加起來不能超過它的重量…」。
- 開 App 時修舊記錄一次（`MeetingStore.repairNutrition`，`nutrition_repair_v2`；存檔時健康同步跟著更新）。
- 主機 server.py 的 FOOD_SYSTEM 加同一條規則（要重新部署才生效）。
- 驗證：照 NutritionParseTest 的 11 個情況用 swiftc 跑過全部通過；模擬器開一次 App，修正跑過、旗標設好，三筆飲食記錄不需要改。

## iOS：膳食纖維（跟 Android c725a7b）

- `AppleAI.Nutrition.fiber`（舊記錄沒有 → 0；自訂解碼，缺欄位不會整筆讀不到）、`FoodDB.Entry.fiber`（tfnd.json 的 fib）、`FoodLog.Item.fiber`；`fit` 之後纖維用 `fiberWithin` 跟碳水同比例縮、不超過碳水；`fixTable` / `fillFromTable` 讀寫纖維欄。
- 提示詞：NUTRITION、ITEM 行加 `; fiber=<整數>`，資料庫版加「fiber 是膳食纖維（克），算在碳水裡面，不能超過碳水。」；舊版表格加纖維(g)、合計「碳水 Xg（纖維 Xg）」。`parseNutrition` 認 fiber / 纖維 / 膳食纖維。App 產生的表格多一欄（纖維(g) / Fiber (g) / 식이섬유(g)），合計三種語言照 Android。
- 畫面：詳情頁第 4 格「纖維」（0 顯示 —）、飲食頁今日多「纖維」、清單與飲食清單卡 > 0 才顯示「纖維 Xg」。順便修：飲食清單卡找欄位的鍵被翻譯（`cell(r, "份量".tr)`），英文 / 韓文介面會找不到中文報告的欄位。
- Apple 健康：另外要 dietaryFiber 權限；之前只給四種的人照常同步（只是沒寫纖維），有權限才寫。刪除也一起刪纖維。
- 主機 FOOD_SYSTEM：NUTRITION 行、表格欄、合計行加纖維，加同一條規則（要重新部署）。
- 驗證：swiftc 跑 16 個情況（含 Android 新增的纖維測試、舊記錄沒有 fiber 的解碼）全過；模擬器看過飲食頁纖維列、舊記錄詳情第 4 格「—」。

## 三大主軸各自的頁面（Android；iOS 還沒跟，等使用者說了才通知 Mac）

三大主軸：錄音報告、飲食記錄、即時翻譯，一樣重要，各有一個分頁。
- 分頁列：快錄是「今天｜錄音｜（錄音鍵）｜飲食｜翻譯」，設定在「今天」右上的齒輪；總覽是「主頁｜錄音｜飲食｜翻譯｜設定」。原本的「檔案」分頁和「資料庫 → 管理」併進「錄音 → 管理」。舊的路由（tab:files、files、translate）會自動轉過去。
- 每個主軸頁上面一排小分頁（`ui/Hub.kt` 的 `HubScaffold`；選到哪個記在 `Hubs`）：
  - 錄音：錄音（清單，右上「匯入」）｜分析｜管理（檔案管理）｜設定。
  - 飲食：今天｜記錄｜分析｜設定。
  - 翻譯：翻譯（即時字幕）｜記錄｜分析｜設定。
- 分析：
  - 錄音：近 7／30 天的段數、總長、平均，每天分鐘長條圖。待辦總覽（`ActionItems` 讀報告的「待辦事項」表格或條列，三種語言；打勾記在本機）。來源、常出現的人、失敗要重試的；科技模式多顯示 AI 模型。
  - 飲食：平均大卡、未超標天數、有記錄的天，每天熱量長條（虛線＝目標）。蛋白質、纖維對目標；熱量來源比例（4/4/9）；餐別。
  - 翻譯：次數、時間、句數，每天分鐘，語言組合、翻譯完成率。
- 設定拆開（`ui/SettingsCards.kt`，都是改了就存；共用設定頁拿掉「儲存設定」按鈕）：
  - 錄音：錄音語言、報告語言、目前 AI（連到全部設定）、通話、Galaxy AI、地點、手錶遙控。
  - 飲食：每日目標（熱量、新的蛋白質 60g、纖維 25g）、健康同步、拍照地點。
  - 翻譯：預設翻成（存起來）、字幕大小、手錶字幕開關、自動存記錄開關、離線翻譯模型（ML Kit 下載／刪除，英文內建）。
  - 共用設定頁多一張「功能設定」卡，連到三個主軸的設定。
- 翻譯記錄（新）：`TranslationStore`，每次開始到停止存成 files/translations/<id>.json（原文、譯文、語言、時間、同時錄的那段錄音）。停止時存一次，3 秒後補存晚到的翻譯。可以查看、分享文字、刪除、打開那段錄音的報告。
- 飲食記錄可以匯出 CSV（含 BOM，Excel 打得開），用系統分享。
- 測試：`ActionItemsTest`；模擬器看過三個主軸的各小分頁，用 zh.wav 跑國語翻英文，翻譯記錄有存到也能打開。
- 還沒做：手錶上開始翻譯的入口（現在手錶只顯示最新一句字幕）；iOS 同樣的頁面。

## 即時翻譯：手機支援的語言都能用（Android；iOS 還沒跟）

- 語言不再寫死：`TranslateLangs` 直接問手機。
  - 翻成：ML Kit 全部（`TranslateLanguage.getAllLanguages()`，59 種）。
  - 說的：Android 13+ 用 `checkRecognitionSupport` 問離線辨識器和 Google 辨識服務，分成離線已裝／可下載離線／線上，而且要 ML Kit 翻得了。模擬器問到 53 種。問不到時用 `DEFAULT_TAGS`。
  - 說的語言存辨識代碼（zh-TW、cmn-Hant-TW、en-GB…，可以選地區口音）；翻成存 ML Kit 代碼。粵語、cmn 都當中文翻，iw→he、in→id、fil→tl、nb→no。
  - 預設口音：最近用過 → 手機地區 → 台灣（中文）→ 常見的（en-US…）。
- 翻譯的「說的語言」跟錄音語言分開（`translate_source`；第一次沿用錄音語言）。
- 兩種聽法（`LiveCaptions.start(..., fromRecording)`）：
  - 只翻譯：辨識器自己開麥克風，一句結束接下一句。不用 Android 13，比較省電。安靜時的 no match／斷線就繼續聽。
  - 錄音中／勾「同時錄音」：照舊把錄音的聲音送進辨識器，錄完照常產生報告。
- 翻譯頁：
  - 上面「說的 ⇄ 翻成」兩個按鈕，標離線／線上。點下去是選語言的底部面板：搜尋、最近使用、全部、地區口音，翻成的語言標「已下載」。
  - ⇄ 對調方向，翻譯中也可以，字幕保留，記錄各自分開存。
  - 工具列：A−／A+（四段字大小）、原文開關、朗讀開關、放大、清除。
  - 每句可以按 🔊 念、長按複製。
  - 放大：全螢幕只顯示最新一句，可以翻轉 180° 給對面的人看，也可以對調、朗讀。
  - 翻譯中螢幕保持亮著。
- 朗讀：`Speaker`（手機 TextToSpeech）。正在念的時候聽到的聲音不當成新的一句。
- 翻譯 → 設定，分成：
  - 語言：說的、翻成。
  - 語音辨識：目前口音的狀態、「下載離線語音」（系統視窗，使用者自己按）、離線／可下載／線上各幾種、允許線上辨識開關。
  - 顯示：字大小、原文、螢幕亮著、手錶字幕。
  - 朗讀：自動朗讀、速度、這個語言能不能念、試聽。
  - 錄音與記錄：同時錄音、自動存記錄。
  - 離線翻譯模型：目前用到的和已下載的，下載／刪除／下載其他語言，只用 Wi-Fi 下載。
- 不再自動跳系統的「下載離線語音」視窗（之前每個語言會跳一次），改成設定裡的按鈕。
- 測試：`TranslateLangsTest`。模擬器跑過：選語言面板（53 種、中文 5 種口音）、cmn-Hant-TW → 英文、放大＋對調、只翻譯（麥克風）模式可以開始和停止。
- 不要提示聲（`QuietMode`）：手機辨識每次開始聽會「叮」一聲（只翻譯模式一句一次）。翻譯中把媒體、系統、通知聲音暫時靜音，停止就恢復；只恢復自己靜音的。App 被關掉沒恢復的話，下次開 App 會恢復。朗讀在靜音時改走鬧鐘聲道，還聽得到。設定「顯示 → 不要提示聲」預設開。模擬器量過：翻譯中 MUSIC／NOTIFICATION 靜音，停止後恢復。
- 邊說邊翻（`Chunker`＋停頓計時）：辨識器常要等人停很久才給一句。還在說的那行先用暫時譯文（斜體）顯示；主要靠停頓切句：文字約 0.7 秒沒變（換氣、講完一個意思）就把這段定下來翻。出現句號、問號也切；一直沒停頓又太長（中日韓約 40 字、其他約 20 個字）才在逗號或空白處硬切。切出去的一句照常翻譯、推手錶、朗讀。麥克風模式停頓 1 秒算一句。模擬器用有自然停頓（0.8 秒）的中英文語音測過：每個停頓切成一句，沒有漏字或重複。
- 下載離線語音後：Android 14+ 用 ModelDownloadListener 顯示進度，下載好立刻重查清單；Android 13 每 5 秒查一次最多 3 分鐘；翻譯頁與設定頁回到前景也會重查。重查到已裝好的語言，`LiveCaptions` 不再記著「沒有離線」（之前要關掉 App 才會改用離線）。模擬器驗過：按下載出現系統視窗、取消後按鈕恢復；實際下載完成變「離線」未驗（沒按下載）。

## 主機：台語（Whisper 系）說話者改用 cam++ 聲紋直接分群

- 問題：Breeze／客語／其他語言的逐字稿常只有「1 位說話者」。原本每個字的說話者借國語 FunASR（paraformer-zh＋cam++，`punc_segment`）的句子：國語模型聽不懂台語、日文等，標點亂斷、幾個人的話落在同一句，甚至整段回空清單 → 全部變說話者A。
- 改法（`local-ai/server.py` 的 `word_speakers`）：在 Whisper 有字的地方（字間停頓 ≤0.5 秒算同一段）每 1.5 秒、每 0.75 秒移一次取 cam++ 聲紋；≥20 個窗用 FunASR 自己的分群（`FUNASR.cb_model`），少於 20 個（約 15 秒以下）改用 sklearn 平均連結、餘弦距離 0.45（FunASR 的分群少於 20 個窗會全部算同一人）；只出現一兩下的小群併到最像的人；每個字照它蓋到的窗加權投票。Whisper 路徑不再跑整段 FunASR 國語辨識（比較快）。國語（FunASR）路徑不變；`funasr_segments` 回空清單時不再當掉。
- 實測（主機上的模型，Breeze 8bit）：日文 3 種聲音 42 秒：舊 1 人（字的時間正確率 36%）→ 新 3 人、100%；日文 2 人 33 秒：舊 53% → 新 94%；15 秒 2 人：舊 61% → 新 95%；國語對話 53 秒走 Breeze：跟 FunASR 自己的分法 97% 一致（差在一個換人的邊界，新的較合理）。距離門檻 0.4～0.5 結果一樣。測試音檔是 macOS 語音合成，**還沒用真人台語多人錄音驗過**。
- 主機上執行中的是舊版，要重新部署才生效。

## 領域專家模式（報告）
- 清單與規則：`shared/src/main/assets/report_domains.json`（App、大D的主機共用；iOS 之後也讀這份）。設定 `report_domain`：auto（預設，AI 自動判斷，一般對話不加）/ off / legal、medical、finance、business、tech、academic、realestate、insurance、hr、construction。
- App：`ReportDomain.prepare` 在 ProcessMeetingWorker 開始時設好規則；`ReportLang.localize` 先 `ReportDomain.applyTo`（只加在有「## 待辦事項」的報告提示詞，飲食、分段筆記不加），再換報告語言（「## 專業重點」→ Expert notes / 전문가 관점）。所以 Gemini、組合式、Claude 都吃得到。
- 報告多一節「## 專業重點」：第一行「領域：○○」＋該領域要注意的事項；法律、醫療、財務加「不構成專業意見」一行。
- 大D的主機：讀 `X-Domain` 標頭（沒有 = auto），`with_domain(REPORT_SYSTEM, domain)`；`report_domains.json` 由 setup.sh 複製到服務目錄（找不到時讀 repo 路徑）。**主機要重新部署才生效**；舊主機會忽略標頭。
- 設定在「錄音 → 設定 → 領域專家模式」。iOS 還沒做（等使用者說再通知 Mac）。
- 翻譯記錄做報告：翻譯 → 記錄 → 點一筆 →「產生報告」（沒連到錄音的才有）。`TranslationReport.create` 建一筆 `tr_` 報告（source = translation，沒有音檔），transcript.txt 放說明＋原文/→譯文；`ProcessMeetingWorker.processText`：大D的主機（X-Input: text）→ 組合式報告模型 → Gemini（`completeText`）→ Claude，都沒有就失敗。報告語言、領域專家模式照樣套用。詳情頁不顯示辨識語言，列表標「譯」，來源「翻譯」。
- `ReportLang.localize` / `ReportDomain.applyTo` 可以重複呼叫（已換過、已加過就不再加）。
- 模擬器用 fake_host（--dir 沿用已配對的資料夾）驗過：文字送到主機、X-Domain=auto 收到、領域規則有載入、報告回來顯示。fake_host 的 fake_process 補上新參數（之前就少 lang），文字輸入會回報收到的開頭與領域規則。

## 錄音麥克風（車上試用版）
- 錄音 → 設定 → 麥克風：手機（預設）／車上・藍牙（`MicRoute`）。選車上而且連著藍牙通話麥克風（TYPE_BLUETOOTH_SCO）：錄音來源改 VOICE_COMMUNICATION、`setCommunicationDevice`（API 31+；舊的 startBluetoothSco）、`setPreferredDevice`；錄完 / 服務結束 `clearCommunicationDevice`。沒連著就用手機，記成 `phone:fallback`。
- 每筆錄音存 `Meeting.mic`（phone / phone:fallback / car:裝置名:取樣率），報告「基本資料」顯示「麥克風」，8 kHz 標「電話音質」。手錶、匯入、翻譯報告沒有這欄。
- 模擬器驗過：沒藍牙時選車上 → phone:fallback。真車（藍牙 / 有線 Android Auto）還沒測；有線 Android Auto 的車上麥克風不是 SCO，這版不會用到它。
- 還沒做：偵測 8 kHz 時主機改用電話音質模型。

## 車用（設定 → 車用）
- `CarMode`：報告做好時朗讀（關／連著藍牙時（預設）／一律）、連待辦一起唸、朗讀速度；`readLatest`（最新報告標題＋摘要）、`readTodos`（今天沒打勾的待辦）。從 `ReadyNotification.showReport` 觸發。`Speaker.speak` 多了 rate 參數。
- App 捷徑（res/xml/shortcuts.xml → `CarShortcuts`）：開始錄音、停止錄音、記錄飲食、唸最新報告、唸今天待辦。長按圖示、三星「模式與日常」（連上車子藍牙 → 開始錄音）都能用。模擬器驗過：5 個捷徑都註冊、開始→停止錄音、朗讀有啟動 TTS。
- 研究結論（2026/11）：
  - Android Auto 沒有「錄音／語音助理」類別（只有媒體、通訊、導航、POI、IoT、天氣，停車時遊戲等）；做成媒體類＋錄音按鈕技術上可行，但上架審查可能不過。側載：Android Auto 開發者模式 → 未知來源，只適用媒體 / 訊息通知類，Car App Library 的 App 在真車要走 Play 內部測試。`CarAudioRecord`（Car API 5）可錄車上麥克風但只適合短語音。
  - CarPlay：iOS 26.4 起有「voice-based conversational apps」類別（entitlement com.apple.developer.carplay-voice-based-conversation，Apple 逐案核准）。
  - 語音助理：側載 App 的 App Actions 不會被 Google 註冊（要上傳 Play Console）；「Hey Google，開啟大D」可以。

## 桌面小工具（HomeWidget）
- 4×2，RemoteViews（沒加新套件）：日期＋最新報告標題（錄音中改紅色計時 Chronometer）、右邊錄音／停止鍵；今天幾段錄音、大卡 / 目標、幾項待辦；下排記錄飲食、翻譯、唸待辦。點標題開最新報告。
- 按鈕都開 MainActivity 走 `CarShortcuts`（TOGGLE、FOOD、TRANSLATE、READ_TODOS、OPEN_LATEST）：麥克風前台服務要 App 在前景才能開。
- 更新：`PhoneRecordingService.broadcastState`（錄音開始 / 停止）、`MeetingStore.update` 狀態或營養變了、`ActionItems.setDone`；系統每 30 分鐘。
- 模擬器驗過：加到桌面、數字正確、按錄音 → 計時 → 再按停止。
- 懸浮翻譯（`FloatingCaptionService`）：小工具「懸浮翻譯」→ 浮在其他 App 上的字幕框（可拖曳；⇄ 對調、⏸/▶、✕ 關閉），顯示最新一句譯文（邊說邊翻的暫時譯文較淡）＋原文。麥克風前景服務，App 退到背景也繼續聽；用 `LiveCaptions`（同一套設定、記錄、不要提示聲）。沒有「顯示在其他應用程式上層」權限時帶使用者去設定（使用者自己允許）。小工具按鈕會變「關閉懸浮」。模擬器驗過：開啟、字幕即時更新、✕ 關閉。

## 車機畫面（Android Auto，媒體類）
- `CarMediaService`（MediaBrowserServiceCompat＋MediaSessionCompat，androidx.media 1.7.0）：分頁「今天」（開始／停止錄音、唸今天待辦、唸最新報告、記錄飲食）、「報告」（最近 15 份，點了唸標題＋摘要＋待辦）；播放器上有「錄音／停止」自訂動作；「Hey Google，播放大D」→ onPlayFromSearch 唸待辦＋最新報告。朗讀走 `Speaker`（`onIdle` 回呼更新播放狀態）。
- 只讓 Android Auto（gearhead 等）、系統、自己瀏覽（報告是私人資料）。res/xml/automotive_app_desc.xml `<uses name="media"/>`。
- 錄音：App 在背景時 Android 不准開麥克風前景服務（模擬器實測被擋）→ 改走 `RemoteRecordActivity.requestFromWatch(…, null, food)`：有「顯示在其他應用程式上層」就把錄音畫面叫到前面一下再開始（模擬器實測成功）；沒有就跳全螢幕通知。
- 側載要在 Android Auto 開發人員模式 → 不明來源；設定 → 車用 有步驟與「去允許」懸浮權限按鈕。
- 測試：debug 版 intent `--es debug_car_play <mediaId|delay:mediaId>` 模擬 Android Auto 瀏覽與播放，結果在 logcat「CarTest」。真車／DHU 尚未測。

## 飲食：依所在國家選營養資料庫
- `FoodRegion`：這一餐的國家 = 設定指定（飲食 → 設定 → 營養資料庫：自動／台灣／美國／日本／韓國）→ 這一餐 GPS（`GeoFix.country`，Geocoder 反查；沒網路用座標框粗判 TW/KR/JP/US）→ 電信網路 → SIM → 手機地區。`portionRule` 依國家改提示詞的份量規則（不再寫死台灣）。
- `FoodDb`：每國一份（assets/nutrition/tfnd.json TW、us.json US、jp.json JP；kr.json 還沒有），`use(country)` 設 `active`；`label` 給提示詞與報告。`FoodDbNames` 依資料庫與報告語言寫表格來源與合計那行。沒有內建資料的國家 → AI 估算＋當地份量。
- 資料：
  - US：`tools/gen_usda.py <SR Legacy 資料夾>`（FDC SR Legacy 2018-04，CC0）。名稱取前兩段＋raw/cooked/dried，2,892 項、名稱約 7.4 萬字。Foundation 2026-10 版的 zip 沒有 food.csv，先沒用。
  - JP：`tools/gen_mext.py <本表 xlsx>`（八訂増補2023、2026-03-27 修正版；公共データ利用規約 1.0，要寫「…を加工して作成」）。2,481 項、約 3.8 萬字。
  - KR：`tools/gen_mfds.py <CSV>`（公共資料入口網站「전국통합식품영양성분정보(음식)표준데이터」15100070，2026-10-06；網站只讓瀏覽器下載，由使用者下載）。去掉連鎖品牌商品（1.5 萬筆）與農村振興廳來源（公共누리 2 型不可商用），留 2,057 道一般菜色、約 1.7 萬字。**商用前要向食藥處書面確認授權**。
- 大D的主機：`X-Food-Country` → `food_system(country)` 依國家換份量規則（要重新部署）。關於頁加 USDA、文部科學省出處。

## iOS：領域專家模式、飲食依國家的份量（跟 Android）
- `ios/Dylan/ReportDomain.swift`：讀 `ios/Dylan/report_domains.json`（`tools/i18n_ios.py --sync` 從 shared 複製），`rules` 跟 Android／主機一字不差（swiftc 對過 auto、legal、tech、off、不認得的 id）。`ReportLang.localize` 先 `ReportDomain.applyTo`（只加在有「## 待辦事項」的提示詞），已經換過報告語言的不再換；「專業重點」等三語對照加進 headings／phrases。送大D的主機帶 `X-Domain`。
- 設定（目前在「介面」卡，報告語言下面）：領域專家模式 選單（自動判斷／關閉／各領域）。
- `ios/Dylan/FoodRegion.swift`：設定 → 這一餐的 geo.json `country`（GeoFix 新增，反查的 isoCountryCode）→ 座標框 → 手機地區。`GeminiClient.foodPrompt(country:)`：台灣用食藥署版，其他國家用 AI 估算版＋當地份量規則；送主機帶 `X-Food-Country`。設定「飲食 → 用餐的國家」。
- iOS 還沒有美、日、韓的內建資料庫（Android 的 us/jp/kr.json）；AppleAI（裝置端）提示詞還是台灣份量。

## iOS：三大主軸各自的頁面（跟 Android）
- 分頁列：快錄「今天｜錄音｜（錄音鍵）｜飲食｜翻譯」，設定在「今天」右上齒輪；總覽「主頁｜錄音｜飲食｜翻譯｜設定」。「檔案」分頁併進「錄音 → 管理」。舊的「即時翻譯」入口（`TranslatePage.open()`）改成跳到「翻譯」分頁。
- `ios/Dylan/Hub.swift`：`HubScaffold`（上面一排小分頁，選到的記在 `hub_<主軸>`）。
  - 錄音：錄音（清單＋匯入）｜分析（近 7／30 天段數、總長、平均、每天分鐘長條；待辦總覽可打勾、點開報告；來源、常出現的人、科技模式顯示 AI 模型；失敗的）｜管理（FilesView）｜設定（錄音語言、報告語言、領域專家模式）。
  - 飲食：今天（FoodView）｜記錄（依日期、CSV 匯出含 BOM）｜分析（平均大卡、未超標天數、每天熱量長條＋目標虛線、蛋白質／纖維對目標、熱量來源 4/4/9、餐別；0 大卡的「非飲食內容」不算）｜設定（每日目標 熱量／蛋白質 60／纖維 25、用餐的國家、健康同步）。
  - 翻譯：翻譯（即時翻譯頁，嵌在分頁裡）｜記錄｜分析（次數、時間、句數、每天分鐘、語言組合、翻譯完成率）｜設定（預設翻成、字幕大小、手錶字幕、自動存記錄）。
- `ActionItems.swift`：照 Android 解析「待辦事項 / Action items / 할 일」表格或條列；打勾存 UserDefaults `action_items_done`。
- `TranslationStore.swift`：每次開始到停止存 Documents/translations/<id>.json（原文、譯文、語言、時間、同時錄的錄音）；停止時存，3 秒後補存晚到的翻譯。記錄頁可看、分享文字、刪除、打開那段錄音的報告。
- 模擬器看過：錄音分析（待辦 14 項從報告讀出）、飲食分析、翻譯分頁。翻譯記錄實際存檔沒驗（模擬器沒有語音辨識）。
- 還沒做：翻譯記錄做報告（文字送主機）、即時翻譯的全部語言／只翻譯（麥克風）模式／朗讀／邊說邊翻／不要提示聲、美日韓營養資料庫、車用、小工具。

## iOS：即時翻譯升級、翻譯記錄做報告、美日韓營養資料庫（跟 Android）
- 語言（`TranslateLangs.swift`）：說的 = `SFSpeechRecognizer.supportedLocales()`（存辨識代碼 zh-TW、en-GB…，標手機上／線上，`translate_source` 跟錄音語言分開，最近用過 `translate_recent`）；翻成 = iOS 18 `LanguageAvailability().supportedLanguages`（zh-Hant／zh-Hans／語言碼），問不到用常見 10 種。粵語、cmn 當中文翻。
- `LiveCaptions`：source/target 改成字串；沒在錄音時自己開麥克風（只翻譯模式，AVAudioEngine，playAndRecord＋藍牙）；錄音中照舊吃錄音的聲音、錄音停了字幕才停（只翻譯模式不受影響）。邊說邊翻：還在說的那行每 0.8 秒送暫時翻譯（斜體）；停頓 0.7 秒（只翻譯 1 秒）切句，句號問號也切；太長（中日韓 40 字、其他 20 個字）在逗號或空白硬切。對調方向 `swap()`、`clear()`。翻譯中螢幕保持亮著。不允許線上辨識時，沒有手機上辨識的語言直接說明。
- 朗讀（`Speaker.swift`，AVSpeechSynthesizer）：自動朗讀譯文、每句 🔊、速度；念的時候 `Speaker.busy`，音訊 tap 不送辨識（不把自己的聲音當新的一句）。
- 不要提示聲：iOS 的語音辨識不會「叮」，不用做。
- 翻譯頁：說的 ⇄ 翻成（可搜尋的語言面板、最近使用）、同時錄音開關、工具列（A−／A+、原文、朗讀、放大、清除）、長按複製、放大頁（最新一句、可翻轉 180°、對調、朗讀）。翻譯設定：預設翻成（Apple 翻譯支援的全部）、字幕大小、原文、手錶字幕、自動存記錄、允許線上辨識、自動朗讀、速度、試聽。
- 翻譯記錄做報告：`TranslationReport.create` 建 tr_ 報告（source = translation，「翻譯」），input.txt 放說明＋原文/→譯文，走文字路徑（大D的主機 X-Input: text 等）；記錄頁「產生報告」／「打開報告」。
- 營養資料庫依這一餐的國家：`FoodDB.use(country)`（TW tfnd、US us、JP jp、KR kr，跟 Android 同一份檔），提示詞的清單名稱與報告「來源」／合計那行的名稱跟著換（`FoodWords.dbTag/dbFull`）；Gemini 送出前與結果回來重算前都用這一餐的國家。設定 → 內建資料加 USDA、文部科学省（を加工して作成）、식약처出處。
- 模擬器沒有語音辨識：麥克風模式、邊說邊翻、朗讀沒在真機驗過；美日韓資料庫沒用真的一餐驗過。

## iOS：車用、Siri 捷徑、小工具、即時動態（跟 Android 的車用、HomeWidget、懸浮翻譯）
- `CarMode.swift`：設定 → 車用。報告做好時朗讀（關／連著藍牙或 CarPlay 時（預設）／一律，`MeetingStore.finish` 呼叫）、連待辦一起唸、速度；唸最新報告、唸今天待辦（`Speaker`）。錄音麥克風：手機／車上・藍牙（playAndRecord＋allowBluetooth，`setPreferredInput` 藍牙 HFP；沒連就手機，記 phone:fallback），存每筆錄音資料夾的 mic.txt，報告基本資料顯示「麥克風」，8 kHz 標電話音質。
- Siri／捷徑（App Intents，不用 entitlement）：開始錄音、停止錄音、記錄飲食（openAppWhenRun，麥克風要前景）、唸最新報告、唸今天待辦；`DylanShortcuts` 有中英文說法。捷徑 App 可以設「連上車子藍牙 → 開始錄音」。CarPlay 語音對話類要 Apple 核准，沒做。
- 小工具（新 target `DylanWidget`，ios/DylanWidget/，bundle `<id>.widget`，App Group 同 App）：中／小尺寸，日期＋最新報告標題（錄音中紅色計時）、錄音／停止鍵；今天幾段、大卡／目標、幾項待辦；記錄飲食、翻譯、唸待辦。按鈕是 `dylan://action/…` 連結（打開 App 做，`WidgetBridge.handle`）。資料：App 寫 App Group UserDefaults 的 `widget_snapshot`（`WidgetShared.swift`，App 與小工具各一份、內容要一樣），錄音開始／停止、存記錄、打勾待辦、回到前景時更新。
- 即時動態（Live Activity，Phone-Info.plist `NSSupportsLiveActivities`）：錄音中計時（鎖定畫面、動態島，停止鍵）；即時翻譯中顯示最新一句譯文＋原文（iOS 沒有懸浮視窗，這是最接近的）。
- 模擬器驗過：小工具加到主畫面、數字正確（14 項待辦、最新報告）、按錄音鍵打開 App 開始錄音。真機的即時動態、藍牙麥克風、Siri 說法還沒驗。
- iOS 不做：Android Auto 媒體服務、懸浮視窗、三星日常。

## 遠距對話（兩地即時翻譯）
- 主機 `local-ai/talk.py`（`talk_test.py` 6 項）：大D的主機只轉送文字、不翻譯、不存檔（只在記憶體）。配對過的裝置開房 `POST /v1/talk` → 房號＋邀請碼＋邀請連結 `dylan://talk?url=&lan=&room=&code=`；對方 `POST /v1/talk/join` 不用配對，拿到只限這間房的 token（`X-Talk-Token`）；`POST /v1/talk/<room>/msg`、`GET /v1/talk/<room>?after=&wait=25` 長輪詢、`DELETE` 離開（開房的人離開 = 結束）。限制：每房 6 人、30 間、一句 1000 字、每人每秒 8 則、留 300 則、3 小時沒說話關房、邀請碼錯 10 次作廢。setup.sh 會複製 talk.py。**主機要重新部署**。
- Android `RemoteTalk` ＋ `ui/TalkScreen`（翻譯分頁右上「遠距對話」；dylan://talk 連結直接開）：自己說的話用 `LiveCaptions`（麥克風模式、停頓切句）每句送原文＋語言；對方的話用 ML Kit 翻成自己的語言（第一次自動下載模型），可朗讀、推手錶。邀請用分享選單傳（LINE 等）。
- 模擬器＋fake_host（8767）驗過：連結開啟 → 加入 → 收到中文翻成英文；模擬器說英文 6 句（照停頓）→ 對方收到定稿與語言。
- 注意：外面連主機是 http（固定 IP:48765），文字沒加密；對方要裝大D。iOS 還沒做。

## iOS：遠距對話（跟 Android d89d133、5b917c2）
- `ios/Dylan/RemoteTalk.swift`：`RemoteTalk`（開房 POST /v1/talk 要配對過；加入 POST /v1/talk/join 先試 lan 再試 url；長輪詢 GET wait=25 記 seq；離開 DELETE）、`TalkTranslateHost`（對方的句子用 Apple 翻譯翻成自己的語言，依來源語言換 session；iOS 17 以下只顯示原文；翻不了 → 先顯示原文並說明）、`TalkView`（推一頁；名字、開新對話、貼上邀請連結加入；房間裡：邀請連結分享／複製、成員、對方大字譯文＋小字原文、自己的話＋對方大概看到的、加入／離開系統行、朗讀開關、開始／暫停說話、錯誤用醒目的色塊；舊主機 404 not found → 請重新部署）。
- 自己說的話：`LiveCaptions` 只翻譯模式（翻成對方的語言），每句送原文＋辨識代碼，暫時句最多每 0.6 秒一次（line = m<行號>）。
- 入口：「翻譯」分頁右上「遠距對話」（對話中顯示「遠距對話中」）；dylan://talk 連結直接打開這頁並填好邀請。
- 同時修：翻譯分頁嵌的即時翻譯頁多畫了一層背景（ignoresSafeArea），蓋住分頁上面的按鈕和小分頁 → 嵌在分頁時不畫。翻譯佇列空的時候不再重設（之前會無限重畫卡住）。台語／客語錄音的人，翻譯「說的」預設改成台灣國語（之前會變成 zh-Hant-CN）。
- 模擬器用 fake_host（--port 48766）驗過：連結打開、加入、成員與系統行、收到英文句子、翻譯走到 Apple 翻譯（模擬器不支援翻譯，要真機）；對舊主機開房顯示「請重新部署」。真機的翻譯與兩支手機對講還沒驗。
- 遠距對話 v2：原聲＋翻譯（逐句）、通話對象、上線綠點、撥打 / 來電 / 未接、對話記錄回播。
  - 主機 talk.py：聯絡人身分（talk_contacts.json，只存名字、語言、token 雜湊、對象）、`/v1/talk/presence`（90 秒內＝上線，回來電）、`/v1/talk/call`（只能打給同房待過的人）、`/v1/talk/dismiss`、`/v1/talk/<room>/audio`（原聲片段，記憶體，每段 400 KB、每房 30 MB）。talk_test.py 9 項。**要重新部署主機**。
  - Android：`TalkAudio`（自己收音 VOICE_COMMUNICATION → 餵辨識＋剪每句原聲 m4a；播放原聲→唸翻譯，播放時送靜音給辨識）、`TalkStore`（對象、每台主機的身分、files/talks 記錄）、`RemoteTalk`（身分、撥打、上線回報每 20 秒）、`TalkScreen`（來電、未接、對象綠點、新對話、以前的對話回播）。
  - 模擬器驗過：加入 → 收到中文帶原聲 → 下載並播放 → 存進記錄。**還沒驗**：撥打 / 來電畫面、回播畫面、自己的原聲剪輯（模擬器麥克風沒聲音）、兩支真手機。iOS 還沒做。

## 留存功能（第一批，依產品規劃書）
- 今天：時間軸把即時翻譯（沒連錄音的）、遠距對話也排進「今天的記錄」；晚上 9 點到清晨 4 點顯示「今日回顧」卡（幾場錄音、熱量／蛋白質達標率、還沒做的待辦）。`ui/TodayExtras.kt`。
- 飲食：`FoodRepeat` 常吃的（30 天內同一道 ≥2 次）一鍵再記一次（照抄、換現在的餐別，不問 AI）；`FoodGoals` 健康目標（均衡／減脂控卡／增肌高蛋白／控糖穩血糖）套用每日目標預設，控糖加每日碳水上限 180 g，營養小提醒照目標講重點（App 提示詞＋主機 X-Food-Goal）。
- 錄音：`Vocab` 個人詞庫（錄音 → 設定）＋常替說話者取的名字，加進報告提示詞（Gemini、組合式、主機 X-Vocab base64）；說話者改名對話框有「常用的名字」一鍵選。
- 測試：RetentionFeaturesTest。主機改動要重新部署。

## 第二批：翻譯情境、報告匯出、就醫週報、AI 模式（依產品規劃書）
- 翻譯情境（`TranslateScene`，即時翻譯頁的情境列）：一般／照護居家（大字、慢速 0.8 朗讀）／商務（原文對照、不朗讀）／旅遊（朗讀）。選了就套字幕設定。常用片語＋自訂片語（長按刪除），點一下用 ML Kit 翻成對方的語言（「說的／翻成」裡不是畫面語言的那邊）、放大、念出來、可翻轉 180°。旅遊多「拍菜單／選照片」：照片 → Gemini（`GeminiReportGenerator.completeImages`，不加報告語言規則）翻成畫面語言。
- 手錶上下分割雙語：手機送字幕時帶原文（`原文\u001F譯文`），手錶沒在錄音時顯示分割畫面（上半原文倒過來給對面看），點一下關掉。
- 報告匯出（`ReportExport`）：詳情頁分享 → 文字／PDF（PdfDocument，A4）／Word（自己組的 docx zip）／Markdown。都在手機產生。
- 課堂講座模板：`report_domains.json` 新增 lecture（含選填 `extra` 欄位：心智圖大綱、名詞解釋、複習題）。App、主機的 domain_rules 都會加 extra；三個新章節標題有英韓對照。
- 就醫週報（`FoodReport`）：飲食 → 分析 → 「就醫週報」，近 7／30 天 → PDF／Word（摘要、平均對目標、每天一列含熱量長條、熱量來源、常吃的、控糖碳水超標天數）。
- AI 模式三選一（設定 → AI 引擎）：雲端（Gemini；進階可換組合式）／離線（Galaxy AI）／私有主機（大D的主機設定移到這裡面）。選雲端或離線時 `LocalHost.paused`，報告不交給主機（`LocalHost.active`），遠距對話照常用主機。
- 測試：ExportFeaturesTest。主機要重新部署（lecture extra、新章節標題）。

## 第三批：摘要跳原音、翻譯更正、手錶電量
- 摘要跳原音（`ui/ReportSeek`）：報告每個條列在手機上跟逐字稿比對（中日韓兩字一組、其他用單字，連續 1～3 段一起比），夠像就在後面顯示「▶ mm:ss」，點了播放器跳過去。不改提示詞，各家 AI 和舊報告都適用；逐字稿沒有時間就不顯示。
- 翻譯更正（`TranslateFixes`）：翻譯記錄長按一句 → 改譯文，也可以存「翻錯的詞 → 正確的詞」（依翻成的語言）。之後的即時翻譯、遠距對話、情境片語都會自動換掉。翻譯 → 設定 有清單可以刪。
- 手錶電量：手錶 App 打開時送 `/wristai/battery`（"百分比,充電中"），手機「今天」的手錶標籤顯示（6 小時內的才顯示，低於 20% 變色）。手機 manifest 有加這個路徑。
- 測試：SeekAndFixesTest。

## 第四批：對話自動換邊、從連結匯入、存到 Notion、翻譯錯誤回報
- 對話模式（即時翻譯工具列「⇄ 自動換邊」，`Settings.conversationMode`）：一句說完、譯文念完、安靜 1.6 秒（`LiveCaptions.TURN_MS`）就自動對調方向；還在說（有新的部分結果）就不換。沒有用語言偵測（各家辨識器支援不一），靠輪流說。
- 從連結匯入（`LinkImport`、`ui/ImportChooser`）：「匯入」改成選單——選檔案（音檔、影片）或貼連結（剪貼簿有連結會先填好）。直接的媒體檔連結手機自己下載（最多 300 MB）；其他網頁（YouTube 等）請大D的主機抓：`POST /v1/fetch_url`（`local-ai/fetchurl.py`，用 yt-dlp 只抓音訊、不轉檔，回傳檔案＋X-Title）。也可以從別的 App 分享連結（text/plain）或影片給大D。
- 存到 Notion（`NotionExport`）：錄音 → 設定 填 Notion 內部整合金鑰＋頁面連結；分享報告 →「存到 Notion」，存成子頁面（標題、條列、表格、段落；超過 90 個區塊分批加）。
- 翻譯錯誤回報：更正翻譯時「也回報給大D的主機」→ `POST /v1/feedback`，主機存到 `~/dylan-local/feedback.jsonl`（只留原文、譯文、更正、語言、版本、裝置 id）。
- 主機：requirements 加 yt-dlp（不固定版本；抓不到時 `~/dylan-local/venv/bin/pip install -U yt-dlp`），setup.sh 複製 fetchurl.py。測試：`python local-ai/fetchurl_test.py`。
- 測試：LinkAndNotionTest（SeekAndFixesTest.kt 裡）。

## iOS：遠距對話 v2、第一～四批（跟 Android ac7e1ec～e849caa）
- 遠距對話 v2：`TalkStore`（通話對象、每台主機的身分：id 在 UserDefaults、token 在鑰匙圈；記錄存 Documents/talks/<id>/talk.json＋原聲）、`TalkAudio`（`TalkClip` 從即時翻譯的音訊 tap 存最近 30 秒，一句說完剪成 AAC m4a；`TalkPlayer` 先播原聲再唸翻譯，播的時候辨識不聽）、`RemoteTalk`（開房／加入／接聽都帶 contact、撥打、拒接、上線回報：App 在前景每 20 秒）、`TalkView`（來電卡、未接、通話對象綠點、撥打、以前的對話＋回播）。App 其他畫面上方有來電橫幅（`IncomingCallBanner`）。
- 第一批：「今天」時間軸排進即時翻譯（沒連錄音的）與遠距對話、晚上 9 點到清晨 4 點「今日回顧」（快錄、總覽兩種排布都有）；飲食「常吃的」一鍵再記（`FoodRepeat`）；健康目標四選一＋碳水上限（`FoodGoals`，提示詞營養小提醒照目標、主機 X-Food-Goal）；個人詞庫（錄音 → 設定，`Vocab`，報告提示詞＋主機 X-Vocab）。iOS 沒有說話者改名對話框，所以「常用的名字」只用在詞庫。
- 第二批：翻譯情境列＋片語（`TranslateScenes.swift`，片語用 Apple 翻譯、iOS 18 以上）；旅遊「拍菜單／選照片」→ Gemini；手錶上下分割雙語（`原文\u{1F}譯文`，手錶沒在錄音時顯示，點一下關）；報告分享選單：文字／PDF（HTML → 系統列印引擎，A4）／Word（自己組的 zip）／Markdown／存到 Notion；課堂講座 extra 與三個新章節標題；就醫週報（飲食 → 分析，PDF／Word）；AI 模式三選一（設定，雲端／離線／私有主機：`LocalAI.paused`、`LocalAI.active`，遠距對話照常用主機）。
- 第三批：報告條列「▶ mm:ss」跳原音（`ReportSeek`，跟 Android 同規則）；翻譯記錄長按 → 更正譯文、存「翻錯的 → 正確的」（`TranslateFixes`，即時翻譯、遠距對話、片語都套用；翻譯 → 設定有清單）；手錶電量（手錶打開時 transferUserInfo `/wristai/battery`，手錶標籤顯示，6 小時內）。
- 第四批：即時翻譯工具列「自動換邊」（譯文念完＋安靜 1.6 秒對調）；匯入選單「貼上連結」（直接媒體手機下載，其他請主機 /v1/fetch_url）；翻譯更正可勾「也回報給大D的主機」（/v1/feedback）；Notion 金鑰存鑰匙圈。iOS 還沒有分享延伸功能，別的 App 分享「連結」給大D這條沒做（檔案照舊可以用「打開方式」）。
- 模擬器用 fake_host 驗過：邀請連結加入（帶聯絡人身分）、收到對方原聲＋同語言句子 → 下載原聲、存記錄；對方掛斷後撥打 → 20 秒內出現來電卡與綠點 → 接聽進房；情境列、AI 模式、匯出 PDF（中文、表格正常）。**還沒驗**：真機的 Apple 翻譯、自己的原聲剪輯（模擬器麥克風沒聲音）、兩支真手機、拍菜單、Notion、連結匯入、手錶分割字幕與電量。

## 遠距對話：使用者 ID 與加好友
- 每個人有一個 8 碼使用者 ID（像 K7MX-29QP，不用 0 O 1 I L）：遠距對話頁最上面「我的 ID」（取得、分享）。`talk.py` 的 contact 多 `uid`、`req_in`、`req_out`。
- 輸入對方 ID → `POST /v1/talk/friend`：對方收到好友邀請（上線回報的 `requests`），接受（`/v1/talk/friend/answer`）後雙方互為 peers ＝ 可以互打；對方也加過我 → 直接成為好友。還沒接受時我這邊顯示「等待對方接受」、不能撥打。
- 刪除好友 `/v1/talk/unfriend`：雙方都拿掉（要再加好友）。
- 註冊 `POST /v1/talk/register`：已有通話身分（X-Contact-Token）或配對過的裝置（Authorization）才能拿 ID；沒配對的人先用邀請連結加入一次對話就有身分。用主存取碼的都算同一台（dev "main"）。
- 限制：加好友每人 2 秒一次、每人最多 50 個沒處理的邀請；ID 有 31^8 種，猜不到。
- App：`TalkFriends`（註冊、加好友、接受 / 拒絕、刪除、上線回報的結果）；ID 欄位用英文全大寫鍵盤（注音鍵盤打不出來）。
- 測試：talk_test.py（12 個）；模擬器＋假主機走過：取得 ID → 對方用 ID 加我 → 接受 → 上線綠點、ID 顯示 → 撥打（對方收到來電）→ 刪除 → 用 ID 加回去（等待對方接受）。

## 遠距對話：獨立一頁
- 不再放在「翻譯」分頁裡：路由 `talk`（MainActivity），入口：主頁右上 📞（有來電、未接、好友邀請時紅色數字，`TalkEntryButton`）、翻譯頁「遠距對話」、邀請連結 dylan://talk、時間軸。全部只要設 `TalkPage.open = true`。
- 版面（`ui/TalkScreen.kt`）：頁首（標題＋我的 ID，點了分享）→ 分頁「好友｜最近｜我的」。
  - 好友：邀請連結卡、好友邀請（接受 / 拒絕）、上線中、其他好友（頭像依名字配色、綠點、ID、圓形撥打鈕；點一列可撥打或移除）、底部固定「＋ 加好友」；沒有 ID 的人走「用邀請連結」對話框（開新對話 / 貼連結）。
  - 最近：未接來電（回撥）、以前的對話依日期分組（時間、句數、分鐘、對方最後一句）→ 回播。
  - 我的：大字 ID（分享、複製、取得）、名字、說的語言、通話時「先播原聲」「唸出翻譯」開關。
- 來電：整頁來電畫面（頭像呼吸動畫、語言 ⇄、紅色拒接、綠色接聽）。App 開著（有通話身分）就回報上線，朋友打來不管在哪一頁都直接跳到來電畫面。
- 通話中：上方返回＋對方頭像、計時（對方加入才開始）與語言 ⇄；中間對話泡泡；下方三顆圓鈕：原聲（外框開關）、說話（大）、掛斷（紅）。電話圖示用 Material Call（掛斷＝轉 135°），不用 emoji（深色底看不清楚）。

## iOS：遠距對話使用者 ID、加好友、獨立一頁（跟 Android aaf8d21、2760085）
- `TalkFriends.swift`：註冊拿 ID（有身分用 X-Contact-Token，沒有就用配對的存取碼）、加好友、接受／拒絕、刪除；上線回報帶回 uid、requests、pending。`TalkStore.Contact` 多 `uid`。用哪台主機：配對過的那台，沒配對就用有身分的第一台。
- 遠距對話頁（`RemoteTalk.swift` 的 `TalkView`）：沒通話 → `TalkHome`（頁首＋我的 ID 點了分享、好友｜最近｜我的、底部固定「＋ 加好友」、「用邀請連結」對話框）；通話中 → `InCallView`（返回、頭像、計時從對方加入算、語言 ⇄、泡泡、原聲／說話／掛斷三顆圓鈕，用 SF Symbols 電話圖示）。加好友的 ID 欄位用英文鍵盤、自動大寫並排成 XXXX-XXXX。
- 來電：`IncomingCallView` 整頁蓋在 App 最上層（任何畫面），頭像呼吸動畫、語言、紅色拒接、綠色接聽。主頁右上 `TalkEntryButton`（快錄、總覽兩種排布都有）紅色數字＝來電＋未接＋好友邀請。翻譯分頁右上的「遠距對話」照留。
- 模擬器＋假主機走過：邀請連結加入 → 通話畫面計時 → 取得 ID → 對方用 ID 加我 → 主頁紅點 → 接受（主機雙方 peers）→ 對方撥打 → 整頁來電 → 接聽進房 → 掛斷。**還沒驗**：兩支真手機、自己用 ID 加別人（等待對方接受）、刪除好友。
- 更新：遠距對話改成底部分頁「對話」（`Tab.TALK`，跟翻譯一樣是獨立的功能），圖示是兩個對話泡泡（`TalkGlyph`，跟「通話」錄音的電話圖示分開），有來電、未接、好友邀請時加紅點。「今天」的功能列多一顆「對話」（跟翻譯並排）；翻譯頁不再有遠距對話按鈕，主頁右上的電話鈕拿掉。當分頁時頁首沒有返回鍵。
- iOS 跟上（Android 1.1.162）：底部分頁多「對話」（`Tab.talk`，快錄：今天｜錄音｜錄音鍵｜飲食｜翻譯｜對話；總覽也有），圖示兩個泡泡（`TalkGlyph`），有來電、未接、好友邀請時紅點；分頁裡的遠距對話頁沒有返回鍵、不畫自己的背景。今天的錄音卡在「翻譯」旁加「對話」，總覽在「即時翻譯」旁加「對話」。拿掉翻譯頁的「遠距對話」鈕與主頁右上的電話鈕。邀請連結、時間軸、來電接聽都切到「對話」分頁（`TalkPage.shared.presented`）。
- 修正：通話中按返回（系統返回鍵或左上箭頭）不再跳到「今天」，而是留在「對話」的好友清單、通話繼續，上面一條綠色「通話中：○○　回到通話 →」；不在通話時按返回才回「今天」。切到別的分頁時「對話」圖示是綠點（通話中）。每一通新的來電都會自動跳到來電畫面（之前那通還在響也一樣）。
- 換自己的語言：通話畫面右上「我說 ○○ ▾」點了選語言（`RemoteTalk.setMyLanguage`：存成「翻譯 → 說的」，麥克風開著就用新語言重新聽；之後對方的話也翻成新語言）；「對話 → 我的」的「我說的語言」也可以點了改。每句話本來就帶語言代碼，所以通話中換語言對方照樣翻得對。
- 鈴聲（`TalkRing`）：撥出去等接聽 → 回鈴音（ToneGenerator TONE_SUP_RINGTONE，媒體聲道）；有人打來 → 手機的來電鈴聲（循環）＋震動，照系統的鈴聲模式（靜音不響不震、震動只震）；接聽、拒接、掛斷、離開畫面就停。manifest 加 VIBRATE。
- 頭貼：「對話 → 我的」點頭像 → 選照片（系統相片挑選器，不用相簿權限）或移除。App 裁正中間正方形、縮成 256×256 JPEG（`TalkAvatars.square`），存 files/talk_av/me.jpg，傳到每台有身分的主機 `POST /v1/talk/avatar`（body JPEG，最多 64 KB，空的 = 刪掉）；主機存 talk_avatars/<id>.jpg，contact 記 `av`（版本＝時間）。`GET /v1/talk/avatar/<id>`（X-Contact-Token）只有自己、好友、互相有邀請的人拿得到。上線回報（peers、requests、calls）都帶 av，App 版本變了才抓（`TalkAvatars.sync`），主機上沒有自己的就補傳（`pushIfMissing`）。好友清單、邀請、未接、以前的對話、來電、通話中都顯示照片，沒有就用名字第一個字。talk_test.py 13 個。
- iOS 跟上（Android 1.1.164～1.1.166）：通話中左上返回或從左邊滑 → 縮小（`RemoteTalk.minimized`），回到好友清單、通話繼續，上方綠條「通話中：名字　回到通話 →」；沒通話時好友清單的返回回「今天」。通話中在別的分頁，「對話」圖示綠點。新的來電（新房間）重新響。通話中右上「我說 語言 ▾」、我的「我說的語言／更改 ▾」→ `changeLanguage`（存成翻譯的「說的」，麥克風開著就用新語言重聽）。`TalkRing`：撥出等接聽回鈴音（440＋480 Hz），來電鈴聲＋震動（ambient 類別，靜音開關就不響；iOS 不讓 App 用系統鈴聲，所以是合成的）。`TalkAvatars`：我的點頭像直接開相簿（選單裡再開相簿在 iOS 會被吃掉）、裁正方形 256 JPEG 0.85、傳到每台主機（全部失敗才報錯）、版本變了才抓好友的；好友、邀請、未接、最近（依名字）、來電、通話中都顯示。
- 模擬器＋假主機驗過：返回縮小、綠條、分頁綠點、換語言鈕、上傳頭貼、好友換頭貼後自動抓下來顯示、移除頭貼（每台主機都刪）。**還沒驗**：真機的鈴聲與震動、通話中換語言後重新辨識、從左邊滑。

## 遠距對話：點對點直連（WebRTC 資料通道）
- 主機只做「介紹」：STUN（`local-ai/stun.py`，UDP 3478，只回 XOR-MAPPED-ADDRESS，不轉送資料、不是 TURN）＋信令 `POST /v1/talk/<room>/sig {to, data}`（只有收件人的長輪詢收得到）。開房 / 加入 / 撥打帶 `p2p=true`，成員清單有 `p2p`，回應帶 `stun_port`。
- App（`TalkP2P`，io.github.webrtc-sdk:android:150.7871.04）：開房 / 撥打的人（owner）看到對方 p2p=true 就發 offer；對方收到 offer 才建 PeerConnection 回 answer；ICE 候選逐個送（trickle）。STUN 位址 = 主機位址的 host ＋ stun_port。
- 打通後（通話頁上方顯示「直連」）：文字和原聲片段走資料通道（JSON 文字框；原聲每塊 12 KB base64，`clip` 在那句 `line` 之前送完），主機看不到。打不通或斷了（顯示「經主機」）就照舊走 /msg、/audio。同一句兩條路都收到不會重複（`receiveLine` 看定稿就跳過）。
- 對方是舊版（p2p=false）就不發起直連。
- 通話結束一律走 `RemoteTalk.endCall()`（自己掛、對方掛 ended=true、長輪詢回 404/401＝房間不在了）：停麥克風、關直連、清掉「重新連線中」等錯誤。泡泡：翻譯跟原文一樣（兩邊同語言）只顯示一次。
- 直連只給兩個人的通話用（`directLink()`：通道開著而且房間剛好 2 人）。第三個人加入就關掉直連、全部經主機；他離開後開房的人會再發起直連。（之前三人時直連的兩人互傳就不經主機，第三個人收不到。）
- 路由器：外面的手機要問得到 STUN，家裡路由器要把 UDP 3478 轉到 Mac（跟 TCP 8765 一樣的位址）。沒轉的話同一個網路還是能直連，外面的大多會退回經主機。
- 測試：stun_test.py（4）、talk_test.py（14）；`local-ai/p2p_test_peer.py`（電腦上用 aiortc 扮另一支手機）＋模擬器：雙向直連文字、手機送 470 KB 原聲分 41 塊都收到。測試版 intent：`--es debug_talk_say 文字 [--es debug_talk_clip 檔案]`。

## 遠距對話：個人資料、好友名片、暱稱
- 個人資料（`TalkProfile`）：「對話 → 我的」的「個人資料」卡：簡介（120 字）、所在地、工作（公司／職稱）、也會說的語言（最多 8 個，用翻譯語言清單選）；時區自動（TimeZone.getDefault）。存在手機，`POST /v1/talk/profile` 傳到每台主機（contact["profile"]、pv 版本）；`GET /v1/talk/profile/<id>` 跟頭貼一樣只有自己、好友、互相有邀請的人拿得到。主機上還沒有就在上線回報時補傳（至少時區）。
- 好友名片（`ui/TalkProfileUi.kt` FriendProfileSheet）：點好友那一列或頭貼、通話中點對方頭貼 → 底部名片：大頭貼、暱稱 / 原名、ID、上線、當地時間（比你快 / 慢幾小時）、說的語言、也會說、所在地、工作、簡介；可以取暱稱（點了直接跳鍵盤）、撥打、移除好友（會再確認）。通話中打開的名片沒有撥打 / 移除。
- 暱稱只存在這支手機（talk_store 的 alias:<主機雜湊>_<id>），好友清單、未接、以前的對話、來電、通話中都顯示暱稱；名片上看得到原名。
- 測試：talk_test.py 15 個、TalkProfileTest（當地時間差、JSON）；模擬器：Ana 的資料顯示在名片、取暱稱 ProfeAna、我的所在地傳到主機 Ana 看得到。
- iOS 跟上（Android 1.1.168～1.1.169）：
  - 點對點直連：WebRTC 用 SPM `stasel/WebRTC` 157.0.0（exactVersion）。`TalkP2P.swift` 同樣的信令格式與資料通道訊息；開房／加入／撥打帶 p2p:true；owner 看到對方 p2p 就發 offer；通話標題列顯示「直連」／「經主機」；直連時部分句、定稿（含原聲分塊）直接送，不行就照舊 /msg、/audio；`receiveLine` 同一句已定稿就跳過。注意：Xcode 下載 binary artifact 曾卡住，可以把 zip 放到 ~/Library/Caches/org.swift.swiftpm/artifacts/（檔名照 URL 換底線）再建置。
  - 個人資料、好友名片、暱稱：`TalkProfile.swift`（我的 →「個人資料」卡、上線回報時每台主機補傳一次時區、`FriendCardSheet` 從好友列和通話中點頭像打開、暱稱只存手機並顯示在好友、未接、最近、來電、通話中）。通話中的換語言與名片合成一個 sheet（同一個 view 掛兩個 sheet 打不開）。
  - 模擬器＋假主機＋ p2p_test_peer.py（aiortc）驗過：來電 → 接聽 → DATA CHANNEL OPEN、標題「直連」、收到直連的一句；名片、暱稱（標題列與原名）；時區自動補傳。**還沒驗**：手機送出直連（模擬器沒麥克風）、原聲分塊直連、兩支真手機、外網直連（要路由器轉 UDP 3478）。

## 翻譯：已下載可用的語言
- 翻譯 → 設定 最上面「已下載可用的語言」（`DownloadedLangsCard`）：手機上有翻譯模型的語言（英文內建）＋有離線語音辨識的語言，每個標「離線翻譯」（我的語言和它的模型都在）、「離線辨識」（手機裝好離線語音）；我說的語言標「翻譯模型」。我的語言模型沒下載會提醒。對應 iOS 的選項 A。
## 遠距對話：群組（打字、貼圖、位置、群組通話；不傳照片）
- 主機（talk.py、server.py；talk_test.py 19 項）：好友組成群組，最多 6 人、每人最多 50 個群組。文字、貼圖、位置放在主機 7 天（每群最多 2000 則），存在 ~/dylan-local/talk_groups.json（600 權限）；沒開 App 的人上線再拿。**主機會暫存群組內容**（使用者同意）。
  - `GET /v1/talk/groups`（X-Contact-Token）→ {groups:[{id,name,owner,seq,members:[{id,name,lang,uid,av}]}]}
  - `GET /v1/talk/groups/<gid>?after=N&wait=25` 長輪詢 → {…群組, msgs:[{seq,from,name,lang,kind,at,…}]}
  - `POST /v1/talk/groups` {name, members:[好友 id]}；`POST /v1/talk/groups/<gid>/msg` {kind:"text",text} / {kind:"sticker",sticker:"e:👍"} / {kind:"location",lat,lon,acc,place}；`/add` {members}、`/leave`、`/rename` {name}、`/call` {name,lang}
  - msg kind 另有系統事件：created、add（who, who_name）、leave、rename（text）、call（room, code）。每人每秒最多 5 則；不收照片（kind 只認 text/sticker/location）。
  - 群組通話：`/call` 開一間房（不用直連），其他成員的上線回報 calls 裡多 `group`、`gname`；聊天室留一則 call（3 小時內可以「加入通話」= 一般 /v1/talk/join）。
  - 上線回報多 `groups`：{gid:{seq,name}}，App 用來算未讀、發現新群組。
- 修：3 人以上時直連只送給一個人 → 直連只在房間剛好 2 人時用，第 3 人加入就關掉（iOS、Android 1.1.171 都修了）。
- iOS（`TalkGroups.swift`）：對話頁分頁「好友｜群組｜最近｜我的」，群組有未讀紅點（「對話」分頁圖示也算）；建立群組／加人選好友（同一台主機）；聊天室：打字（別人的字在手機上用 Apple 翻譯翻成自己的語言，下面小字原文）、內建 24 個 emoji 貼圖（只傳代號）、傳位置（先確認、只傳一次，地圖卡點了開 Apple 地圖）、群組通話（右上電話鈕；整頁來電顯示「群組：名稱」）、改名、退出。聊天記錄手機留最後 2000 則。
- Android（`TalkGroups.kt`、`ui/TalkGroupsUi.kt`）：對話頁分頁「好友｜群組｜最近｜我的」，群組有未讀時顯示「●」、群組列有紅色未讀數，「對話」分頁圖示的紅點也算群組未讀；建立群組／加人（選同一台主機的好友，建立最多 5 位、加人補到 6 人）；聊天室：別人的字用 ML Kit 翻成我的語言（下面小字原文、套用翻譯更正）、24 個 emoji 貼圖（e:代號）、傳位置（先要權限、再確認、只傳一次，地圖卡點了開地圖 App）、群組通話（右上綠色電話鈕 → 主機開房讓其他人都響；聊天室的「通話」卡 3 小時內可以「加入通話」）、⋯ 選單（改名、加人、退出）；整頁來電顯示「群組：名稱」。打開的群組長輪詢，其他群組靠上線回報的 groups 算未讀；聊天記錄存 files/talk_groups，留最後 2000 則。
- 模擬器＋假主機驗過：別人建群組 → 未讀數 → 文字、貼圖顯示；手機送貼圖、位置（主機收到含地名）；群組通話響鈴、接聽、經主機。**還沒驗**：真機翻譯、3 人以上真的一起通話、兩支真手機。

## 遠距對話：群組邀請要接受、一對一聊天、通話中打字與貼圖、群組翻譯修正
- 主機（talk.py、server.py；talk_test.py 21 項）：
  - 建群組、加人改成「邀請」：被邀請的人在 `invited`，**接受才變成成員**（看得到訊息、群組通話會響）。`POST /v1/talk/groups/<gid>/accept`、`/decline`；上線回報多 `group_invites:[{id,name,from,from_name,av,members:[名字]}]`。群組 JSON 多 `invited`、`dm`。msg kind 多 `invite`（who, who_name）、`join`、`decline`（舊的 `add` 不再產生）。人數上限算成員＋邀請中。
  - 一對一聊天：`POST /v1/talk/groups/dm {to: 好友 id}` → 同一對好友固定一間（`dm: true`，不用邀請、不能加人、不能改名，不算在 50 個群組上限）。訊息格式跟群組一樣（text / sticker / location）。上線回報 groups 裡也有，`dm: true`。
- iOS：
  - 群組分頁：上面是邀請卡「○○ 邀請你加入「名稱」」＋成員＋「加入／拒絕」（加入後直接打開聊天室）；清單不列一對一聊天；成員列多「邀請中：…」。
  - 好友列多藍色「聊天」鈕（有未讀紅點）、好友名片多「聊天」：打開一對一聊天室（標題是對方名字，右上直接撥打）。
  - 通話中（一對一或群組）多打字列＋貼圖：打的字、貼圖當成一句送（一般 /msg，對方照常翻譯；Android 不用改也收得到），只有 emoji 的句子放大顯示。
  - 群組翻譯修正：先用 NaturalLanguage 偵測打的字是什麼語言（設中文、打英文也會翻），以前沒翻好的打開聊天室時重新排隊翻譯。
  - 修：邀請連結在頁面剛出現時打不開（延後開）、看過的邀請連結回頁面又跳出來；「對話」分頁鍵盤會把打字列推上來。
- 模擬器＋假主機驗過：邀請連結加入通話、通話中送貼圖（對方收到）、一對一聊天雙向（貼圖、英文字）、群組邀請卡→加入→聊天室。**還沒驗**：真機翻譯（模擬器沒有）、通話中打字（模擬器注音鍵盤）、Android 端的邀請／一對一（Android 要照做）。
- Android（1.1.198；`TalkGroups.kt`、`ui/TalkGroupsUi.kt`、`ui/TalkScreen.kt`、`RemoteTalk.kt`）照做：
  - 群組分頁上面是邀請卡（「○○ 邀請你加入「名稱」」、成員、加入／拒絕；邀請人有暱稱就用暱稱），加入後直接打開聊天室；「群組 ●」也算邀請。清單不列一對一。聊天室副標題多「邀請中：…」；加人、上限算成員＋邀請中。系統訊息 invite／join／decline，自己寫「我」。
  - 好友列多藍色聊天鈕（信封圖示，有未讀紅點），好友名片多「聊天」；一對一聊天室標題是對方（暱稱）＋頭貼，右上直接撥打，沒有 ⋯ 選單。聊天室（群組或一對一）現在由 `TalkGroups.chat` 決定，整頁顯示。
  - 通話中：貼圖鈕＋打字列（`RemoteTalk.sendTyped`：一般定稿句子，直連就走直連），只有 emoji 的句子放大顯示（`RemoteTalk.isSticker`）。
  - 群組翻譯：ML Kit language-id（`com.google.mlkit:language-id:17.0.6`，內建模型）偵測打的字，偵測不出來才用對方設定的語言；打開聊天室時，最後 200 則裡沒翻好的重新翻。
  - 模擬器＋假主機驗過：邀請卡 → 加入 → 聊天室（英文翻成中文、貼圖）；一對一：建立、對方西班牙文（設定是英文）偵測後翻成中文、我送出；通話中送貼圖和打字（主機收到）。**還沒驗**：兩支真手機、通話中對方收到打字句的翻譯（舊路徑，應該不變）。
## macOS：大D的主機管理 App（2026-11-29，Codex）
- `macos/` 是 macOS 14 以上的 SwiftUI App。從 worktree 根目錄執行 `bash macos/build-app.sh`，開啟 `macos/build/Dylan Host Admin.app`。
- 第一版為本機唯讀管理介面，使用 `GET /v1/health`、`/v1/models`、`/v1/jobs`、`/v1/devices`。顯示主機與模型狀態、排隊筆數、預估等待、工作狀態及配對裝置權限。App 只連回送位址，可選埠，存取碼只在記憶體保留，手動重新整理。
- 驗證：App 編譯、打包、簽署檢查與啟動；Swift 用戶端對 `fake_host.py` 讀取四個端點，驗過模型、處理中的測試工作、已配對裝置及錯誤存取碼。正式主機及 App 逐頁畫面未驗。
- 圖形化介面改版：macOS 原生側欄分主機概況、工作佇列、配對裝置與模型。概況顯示摘要卡及 Swift Charts 長條圖，圖表只統計登入身分有權讀取的工作。工作表可依狀態篩選，連線在獨立視窗設定，工具列支援 ⌘R 重新整理。新版編譯、簽署檢查及啟動通過；新版連線後畫面待驗。
- 主機概況新增「Mac 系統資源」：開機時間及已運作時間取自 macOS 本機開機時間，儲存空間以家目錄磁碟為準，記憶體顯示全機實體 RAM 使用量估計（含壓縮與有線記憶體，排除可清除及檔案快取）。概況開啟時每 5 秒更新，未連線也可查看；已驗證實機讀值、SwiftUI 面板渲染、App 建置簽署及啟動。
- macOS 圖形模組：系統資源分成三張卡，運作時間以天、時、分呈現，儲存與記憶體以圓環及容量數字呈現。服務指標和模型頁沿用同一套卡片，工作及裝置明細保留原生表格。系統資源卡已渲染檢查，App 已重新打包、簽署並啟動。
- macOS 單頁總覽：側欄頁籤合併為垂直捲動總覽，模型、工作與配對裝置均使用卡片，工作篩選與工具列重新整理保留。已以模擬資料在 760 pt 寬度渲染全頁檢查。
- `/v1/health` 新增 `service_started_at`、`models_ready_at`（Unix 秒）。前者為後台程序開始初始化，後者為當前模型組最近就緒時間，載入或不可用回 null。macOS 單頁用獨立卡顯示時間與經過時間，舊主機無欄位時照常顯示其他資訊。已驗隔離假主機端點、Swift 解碼（含舊版回應）及畫面。jobs_test 10/10、talk_test 19/19。正式主機尚未部署。
- macOS 緊湊總覽：移除主視窗 ScrollView，內容卡依內容高度配置。工作和裝置每頁兩筆，既有工作篩選保留，任一頁可用前後按鈕，模型選項在卡片內按鈕展開。已使用多筆資料測最小視窗 930 × 550 pt 的渲染，以及未連線畫面。
- macOS 後台復原：`LocalService` 讀取本機使用者域 `com.dylan.localai` 狀態。停止時以不帶 `-k` 的 kickstart 啟動，未載入且存在該 LaunchAgent 設定時 bootstrap；執行中需確認且僅在工作檔與最近 API 狀態都未顯示忙碌時 kickstart -k。無法讀佇列或疑似上傳時阻擋中斷。錯誤紀錄讀取最後 128 KiB／250 行，只顯示分類和時間並可篩錯誤。測試以注入的 launchctl 驗證 5 項情況；真主機僅唯讀查狀態，未實際重啟。

## 遠距對話：群組成員名單、建立者移出成員／收回邀請（2026-11-29，Claude Android）
- 使用者回報「無法顯示與管理群組成員」。
- 主機（talk.py、server.py；talk_test 22 項）：`POST /v1/talk/groups/<gid>/remove {member}`：只有建立者（owner）可以；對象是成員就移出，是邀請中就收回邀請；不能移除自己（要用 /leave）；一對一不行。回傳群組（同 /add）。群組留一則 msg kind `remove`（who, who_name）。被移出的人：群組從上線回報 groups 與 /v1/talk/groups 消失，讀取回 404。**要在 Mac 上重新部署大D的主機才有。**
- Android（`ui/TalkGroupsUi.kt` 的 `MembersDialog`、`TalkGroups.remove`）：聊天室點標題（或 ⋯ →「成員」）打開成員名單：頭貼、名字（好友有暱稱用暱稱，自己寫「我」）、語言、ID、「建立者」標籤；下面「邀請中」（等待對方接受）。建立者每列有「移出」／「收回邀請」（先確認）；別人看到「只有建立群組的人可以移出成員。」；還有空位就有「加人」。系統訊息「{0} 把 {1} 移出群組」；被邀請／被移出的人名字一律先用好友暱稱。
- 另修：分享我的 ID 的文字改成「在大D →「對話」→「加好友」輸入」（舊的寫「翻譯 → 遠距對話」；舊 key 留著給 iOS）。
- iOS 要照做：成員名單（點聊天室標題）、建立者移出／收回邀請、remove 系統訊息、分享 ID 的新文字（新 key 已有 en、ko）。
- 模擬器＋假主機驗過：非建立者看名單（只有說明、沒有移出鈕）；建立者建群組 → 收回 Bob 的邀請 → 移出 Ana（Ana 讀取變 404）；對方（建立者 Ana）把我移出 → 我的群組清單少了那個群組。
- **iOS 已照做（2026-11-29，Claude iOS）**：`TalkGroups.swift` 的 `GroupMembersSheet`、`TalkGroups.remove(_:member:)`；聊天室點副標題（成員那行）或 ⋯ →「成員」打開；建立者有「移出」／「收回邀請」（先確認）；系統訊息 remove；上線回報裡沒有的群組就從手機拿掉（打開中的聊天室與表單會自己關掉，不會剩空白頁）；分享 ID 用新文字。模擬器＋假主機驗過：非建立者看名單（建立者標籤、只有說明＋加人）、被建立者移出 → 表單與聊天室關掉、群組清單少了那個群組。主機已部署（bak21）。
- macOS 自動連線與刷新：本機 launchd 服務執行時從 `~/dylan-local/config.json` 讀取連接埠和存取碼。App 不另存或顯示自動讀取的存取碼，只連本機回送位址。手動連線可供本機測試主機使用。前景立即抓取一輪，間隔 8 秒再抓取服務、模型、工作與裝置，離開前景時取消輪詢，保留 ⌘R。Swift 測試 8 項通過，正式主機已觀察到 App 完成兩輪本機認證與刷新。
- macOS 管理操作：管理者可在模型卡切換語音／語言模型、由配對裝置列設定或取消管理者及停用裝置，以及從工作列取消／刪除工作。操作均需確認。App 使用既有 `/v1/config`、`/v1/devices/admin`、`/v1/devices/revoke` 與 `DELETE /v1/jobs/<id>`，成功後刷新，模型載入狀態由既有輪詢更新。
- 遠距對話統計：`/v1/health` 宣告 `talk_stats` 能力，`GET /v1/talk/stats` 僅限管理者，回傳 90 秒內活躍、去重好友關係、群組與保留期訊息、群組檔案大小及 STUN 狀態。統計群組及訊息排除一對一，訊息計數包含文字／貼圖／位置。舊主機仍可顯示其餘資料。
- macOS 自用安裝包：`bash macos/package-app.sh` 產生 DMG，內含附大D圖示的 App 與 Applications 捷徑。驗證：Swift 測試 8 項、jobs 10 項、talk 22 項、管理 HTTP 2 項、Swift 用戶端對假主機測試、最小視窗排版、DMG 掛載與簽署。正式主機尚未部署統計端點。
- 遠距對話連線管理：管理者的唯讀 `GET /v1/talk/activity` 回通話參與者、最近 40 秒內有輪詢的文字聊天室，以及 90 秒內活躍的上線者與時間。文字聊天室狀態來自既有手機 API 的輪詢，沒有收集鍵盤輸入或訊息內容。管理者確認後可用 `POST /v1/talk/activity/end {room}` 結束通話，手機收到既有 `ended=true`，群組成員和已存訊息保留。macOS 頁面維持免捲動，連線明細使用彈出視窗。已驗證 talk 24 項、管理 HTTP 3 項、Swift 測試 8 項及假主機的 Swift 用戶端與版面。

## 翻譯與通話負載工具（2026-11-29，Codex Windows）

- 記憶體／量更新：`memory_probe.py` 用標準函式庫與平台原生命令唯讀採樣，Windows可用實體記憶體＋Working Set、Linux MemAvailable／VmRSS、macOS沿用SystemResources近似占用＋可得Physical Footprint／壓縮／Swap／壓力。RSS、Footprint、全機用量不相加。`--server-pid`僅能搭配回送網址，PID不進可攜profile。採樣獨立於health輪詢，分baseline/load/recovery；容量額外判全機餘裕（預設10%）、Swap每級增長（預設256MiB）、critical與採樣完整性。warning如實保留，未知欄位null。20項HTTP＋6項probe測試通過，修正極短測試窗口造成的排程不穩定。
- 最高通過級別附成功次／分鐘與固定等長樣本輸入字元／分鐘，混合長度不外推，分列最高觀測吞吐量與達服務門檻的吞吐量。Mac讀回前次7人41.7句／分鐘，16字樣本約667字元／分鐘（11.1字元／秒）；6人40.5句／分鐘，8人39.7句／分鐘且不達延遲／錯誤門檻。
- 本輪正式記憶體僅空載30秒與停止後30秒：全機占用峰值12.44／12.50GiB、最低餘裕3.56／3.50GiB、壓縮峰值6.71／6.64GiB、Swap約9.32／9.31GiB、每段30筆皆warning（level2）。另以footprint與vmmap確認服務Physical Footprint8.79GiB、生命期峰值8.91GiB，RSS19.41MiB不代表完整負擔。模型／GPU各別歸因未知。
- 本次在已知warning且約9GiB Swap背景下再做1～8人正式壓測，被自動審核以可能造成服務退化、未獲使用者針對該已知風險明確批准而拒絕；沒有以其他路徑重試加壓，只完成唯讀診斷。含記憶體的持續翻譯容量仍待當下使用者批准後實測，不能沿用舊7人作新結論。

- 正式主機情境結果（Mac Codex 執行，Windows 讀回，2026-11-29）：Mac mini Apple M4、10 核 CPU、16 GB 統一記憶體，`mlx:mlx-community/Qwen3-8B-4bit`，本機 loopback HTTP，開始前確認就緒與無工作。單人固定樣本各 3 次／逾時 60 秒：16 字中翻英首段 P95 1.21 秒、完成 2.15 秒；186 字中翻英 1.66／14.50 秒；16 字中翻韓 0.62／1.75 秒，均 3 成功、0 失敗。
- 正式短句中翻英容量短測：每級新增請求 20 秒，使用者完成後停 1 秒，最少成功樣本改為 3。完成 P95（秒）依並行 1／2／4／6／7／8 人為 1.54／2.75／5.57／8.66／9.04／10.97。7 人 20 成功、0 失敗；8 人 20 成功、1 失敗（4.76%），完成 P95 與失敗率都超出 10 秒／1% 門檻，故本輪界線為 7 通過、8 失敗。這不是長時容量保證，長句與韓文只有單人，未測 STT、翻譯品質、手機本機模型或跨網路。
- Windows 隔離 HTTP 使用真實 Rooms 的單輪通話觀測：2 人 12 筆送達 P95 18.1 ms；20 人／10 通一對一 120 筆 P95 509.2 ms；60 人／10 通六人群組 600 筆 P95 1028.0 ms；60 人群組附 69632 bytes 合成原聲，600 筆 P95 511.8 ms、600 次原聲下載比對通過。所有訊息皆送達，但三種多人情境超過 500 ms 目標；各只跑數秒，不能認證正式容量或推論附音訊更快。

- 正式 Mac 主機初測發現新版串流使用 `choices[].delta` 字串，測試工具原先只認 `delta.content` 物件。已同時支援兩種格式並新增回歸，原始解析失敗不能當硬體容量結果。連同通話持續在線與保留期修正，共 17 項測試通過。

- 情境驗證修正：主機 MAX_ROOMS=30 包含結束後暫留 60 秒的房間。通話 capacity 改為整階段保持同一批房間連線，持續傳訊，級間預設 cooldown 65 秒；一般模式保留原本固定句數與反覆開房行為。新測試覆蓋每級只建立目標房間數，以及 30 次快速關房後受限／虛擬時鐘 61 秒後恢復。Windows 的 2／20／60 人短輪報告只代表隔離 HTTP 與真實 Rooms 邏輯，不能當正式主機容量。

- 容量模式更新：`--capacity` 自動倍增至首次超標，再二分到相鄰人數／通話數。依成功主要操作 P95、完整操作失敗率、health 與模型就緒狀態、最少樣本、實測峰值並行判定 passed／failed／inconclusive。報告顯示最高通過與最低失敗總人數；到設定上限全過只回報已測下界。預設翻譯 P95 10 秒、通話送達 P95 0.5 秒、health P95 2 秒、失敗比例 1%、20 筆成功延遲樣本，每級 60 秒。樣本不足須延長測試，峰值不能推論全程維持。
- `load_profiles/translation.json`、`call.json` 可跨 Windows／Mac／Linux 沿用，`--profile`／`--save-profile` 支援 CLI 覆寫；設定不含憑證／網址／樣本路徑。複製單支程式、profiles 與樣本即可重測，`--label` 識別主機。15 項隔離 HTTP 測試通過，已知並行上限為 2 的主機被工具測出 2 人通過、3 人失敗。正式模型與硬體極限未驗，測試端執行緒／頻寬也可能構成瓶頸。

- `local-ai/load_test.py`，Python 3.9+ 標準函式庫，Windows／Mac CLI。`translation` 透過既有 chat completions SSE 測主機 LLM 翻譯，記錄第一段非空文字與完整回應延遲；`call` 測房間建立、2～6 人加入、輪流發訊與其他成員並行長輪詢，可選原聲上下載逐位元組比對，finally 離開自己的測試房間。
- 支援並行級別、每位次數、階段持續時間、句間停頓、暖機、請求逾時與失敗比例停止升壓。固定並行閉迴路，每兩秒測 health，輸出離線 HTML（含 P95 圖）、JSON、CSV。失敗與中止結束碼 1。報告省略憑證、URL、房號、文字與音檔內容，保存模型 ID、樣本字數與 SHA256 供比對。
- 首版範圍：尚未測手機端辨識／翻譯、翻譯品質、好友來電通知、群組邀請、P2P SDP/ICE 或音訊延遲／抖動／遺失，無 CPU/GPU 採樣或混合模式。測試開房會依既有 API 建立聯絡人，建議用隔離主機。
- 使用說明 `local-ai/LOAD_TEST.md`。驗證使用真實 `talk.Rooms` 加隔離 localhost HTTP，覆蓋並行串流、群組投遞、原聲完整性、503 脫敏、串流中斷、時限、暖機失敗、使用者中止與百分位計算。正式主機負載與 Mac 執行尚未驗證；未修改或部署主機 API。
## 車機（Android Auto）上的遠距對話通話（2026-11-29，Claude Android）
- 使用者問「車機上能用通話功能嗎」→ 做了。只有 Android（iOS 的 CarPlay 不在這次範圍）。
- `CarMediaService` 多一個分頁「對話」（今天｜對話｜報告）：
  - 通話中：「掛斷」、「開／關麥克風」。
  - 來電：「接聽：○○」（群組通話副標題是「群組：名稱」）。
  - 未接來電（一對一、對方是好友）：「未接：○○」，點了回撥。
  - 好友（上線中在前，最多 20 位；還沒接受的不列）：點了撥打。
- 播放器：來電時響鈴（`TalkRing`）＋標題「來電：○○」，按播放＝接聽、按暫停＝拒接（dismiss）。通話中標題「通話中：○○」，自訂按鈕「掛斷」「開／關麥克風」，按暫停＝掛斷。掛斷後標題回到「大D」。
- 車機服務一開就 `RemoteTalk.startPresence`（App 沒開也收得到來電）。
- Android 不讓 App 在背景開麥克風 → `TalkCarActivity`（透明跳板，跟 `RemoteRecordActivity` 同一招；鎖屏也能開）：撥打／接聽 → 等接上 → 開 `TalkCallService` → 自動開麥克風（開車不用按）→ 關掉。需要「顯示在其他應用程式上層」，沒有就發全螢幕通知，在手機點一下。
- 新的 `TalkCallService`：遠距對話通話中的麥克風前景服務（通知「遠距對話通話中」＋「掛斷」）。通話畫面出現時也會開，所以在手機上通話時退到背景、關螢幕，麥克風也不會被系統靜音。通話結束自己關。
- 測試用（debug 版）：`am start -n com.example.wristai/.MainActivity --es debug_car_play <id>`，id 可以是 `play`、`pause`、`action:talk_mic`、`action:talk_hangup`、`talk_call:<聯絡人 id>@<主機>`，前面加 `delay:` 會等 5 秒（先按 Home 測背景）；logcat「CarTest」印出各分頁內容。
- 模擬器＋假主機驗過（App 在背景）：對話分頁清單；Ana 來電 → 播放器「來電：Ana」→ 播放接聽 → 通話中、麥克風自動開（AudioRecord active、silenced:false）→ 關／開麥克風 → 暫停掛斷（主機收到 DELETE、前景服務關、麥克風釋放）；從車機撥給 Ana → 接上、麥克風開 → 掛斷鈕。**還沒驗**：真的車機（Android Auto 要開發者模式「未知來源」）、車上喇叭／麥克風的回音、手機鎖著時的跳板。
- 另修（iOS 回報「翻譯晚一則才出現」時順便查的）：Android 群組聊天好幾則同時翻好時，`_msgs` 讀改寫會互相蓋掉，有一則一直沒譯文 → 改成 `MutableStateFlow.update` 原子更新（輪詢合併時也保留已經翻好的譯文）。驗過：三則同時到，三則都有譯文。
## 翻譯 → 設定：語言下載顯示（2026-11-29，Claude iOS，照 Android `TranslateHub.kt`）
- `TranslateLangs.swift`：`AppleTranslateModels`（Apple 翻譯跟「我說的語言」互翻的狀態：installed／downloadable／busy；`download()` → `PrepareTranslationHost` 用 translationTask 呼叫 `prepareTranslation()`，同一組語言重下載用 `config.invalidate()`）、`DownloadedLangsCard`（= Android DownloadedLangsCard）、`OfflineModelsCard`（= Android OfflineModelsCard，少了刪除與只用 Wi-Fi：iOS 由系統管理）、`LangBadge`。
- `Hub.swift` 的 `TranslateSettingsView`：最上面「已下載可用的語言」，朗讀下面「離線翻譯模型」。

## 遠距對話：訊息帶語言簡碼（2026-11-29，Claude Android）
- 使用者要求：傳的訊息加上語言種類的簡碼，讓對方知道，方便多方翻譯。
- 主機（talk.py；talk_test 26 項）：群組／一對一的文字訊息收 `lang`（像 en、zh-TW、nan-TW，`LANG_RE`；不合格式或沒給就用對方設定的說話語言，跟以前一樣）。通話的句子本來就有 lang。**要在 Mac 上重新部署才會存傳送端給的 lang**（舊主機會忽略，不會壞）。
- 傳送端決定語言（`TalkGroups.sendLang`）：ML Kit language-id 偵測打的字；跟我設定的說話語言一樣就送完整設定（zh-TW），不一樣送偵測到的（en、es…）。偵測不出來（太短）：看文字（韓文 ko、假名 ja、漢字 zh）；只有拉丁字母、而我說的是中日韓等非拉丁文字 → en；其他 → 我的設定。`ar-Latn` 這種羅馬拼音猜測不算（Hello Ana 曾被猜成 ar-Latn）。通話中打字（`RemoteTalk.sendTyped`）也用同一套；貼圖用設定的語言。
- **2026-11-29 使用者改：簡碼不用顯示出來** → 畫面上的標籤拿掉了（訊息裡照樣帶 lang，接收端翻譯照樣用）；下面「顯示」這段只是當時的做法，現在不顯示。iOS 也不用做標籤，只要送出時帶 lang。
- （已拿掉）顯示：簡碼 `TranslateLangs.code`（zh-TW → ZH、en-US → EN、nan-TW → NAN），小框標籤 `LangTag`。
  - 群組／一對一聊天：時間旁邊「EN → ZH」（翻過）或「EN」（沒翻、自己的）。原文語言用接收端偵測到的（Msg.src，存在手機），沒有才用訊息的 lang。打開聊天室時，還沒標語言的舊訊息會偵測一次（自己的只標、不翻）。
  - 通話泡泡：下面一樣有「ES → ZH」／「ZH」。
- 翻譯：接收端還是先偵測、偵測不出來才用訊息的 lang。
- iOS 要照做（同樣的送出 lang、標籤；NaturalLanguage 偵測太短時的規則照上面）。
- **iOS 已做（2026-11-29）**：`TalkGroups.sendLang(_:mine:)`（NLLanguageRecognizer；太短看文字：韓 ko、假名 ja、漢字 zh；拉丁字母＋我說非拉丁文字 → en），`TalkGroups.send` 的 text、`RemoteTalk.sendTyped` 都帶；不顯示標籤。
- 模擬器＋假主機驗過：Ana 送 en（EN → ZH）、es（ES → ZH）、沒帶 lang 的法文（偵測 FR → ZH）；我打 Good night everyone → 主機存 en、標 EN；Ok thanks（太短偵測不出來）→ en、EN。**還沒驗**：通話泡泡的標籤畫面、真機。

## 遠距對話：雙方可以同時說話（2026-11-29，Claude Android）
- 使用者回報：通話時（直連）無法接受同時語音傳入。原因（主機轉送也一樣，直連只是句子、原聲來得更快更密）：
  1. 播對方的原聲＋翻譯時，`TalkAudio.Mic` 送**靜音**給辨識（防止把喇叭的聲音當成自己說的）→ 播放期間我說的話全部丟掉。
  2. 每句先播原聲、再唸翻譯，一句 5～10 秒；對方一直說就一直在播 → 我一直說不進去。
  3. 翻譯朗讀走媒體聲道（`USAGE_MEDIA`），手機的回音消除管不到。
- 改法（Android）：
  - `TalkAudio.Route`：通話開始切 `MODE_IN_COMMUNICATION`，沒戴耳機用喇叭、有耳機（有線／USB／藍牙／車上）走耳機；通話結束改回一般。Android 會在通話模式的 App 幾秒沒錄音也沒播放時自己改回一般 → 開麥克風、每次播放前再確認一次（`Route.apply`）。需要 `MODIFY_AUDIO_SETTINGS`（一般權限，已加進 manifest；沒有的話 setMode 會被系統拒絕）。
  - `Mic`：明確打開 `AcousticEchoCanceler`、`NoiseSuppressor`。**有回音消除或戴耳機就不再送靜音**；兩個都沒有（例如模擬器）才退回舊做法。
  - `Player`：原聲、翻譯朗讀都走 `USAGE_VOICE_COMMUNICATION`（`Speaker.speak` 多 `usage` 參數）；我在說話（麥克風 RMS > 1800，0.7 秒內）時原聲降到 30% 音量；排著的超過 2 句就只唸翻譯、不播原聲。
  - 漏網的回音：`TalkEcho`（新檔，純 Kotlin，`TalkEchoTest` 3 項）：記住最近 20 秒播出來的對方原文、翻譯；我辨識出來的句子跟其中一句的字兩兩組合（bigram）重疊 ≥ 60%（用短的那句當分母，聽到一部分也算）就當回音，不送、不顯示。少於 4 個字不判斷（「好」「OK」不會被吃掉）。
- iOS 要照做：通話時 AVAudioSession `.playAndRecord` + `.voiceChat` 模式（內建回音消除）、`.defaultToSpeaker`，播放時不要停辨識；同樣的回音文字比對規則。
- **iOS 已做（2026-11-29）**：`LiveCaptions.talkCall`（RemoteTalk 開麥克風時設）→ `.voiceChat`＋`inputNode.setVoiceProcessingEnabled(true)`（iOS 17 起不壓低我們自己的播放）；有回音消除或耳機 → `talkDuplex`：播放中照樣送辨識、原聲片段不再剪成靜音；`TalkPlayer`：我在說話（RMS > 0.05，0.7 秒內）原聲 30%、通話中排 ≥ 2 句就只唸翻譯；`TalkEcho.swift` 同 Android。模擬器沒有回音消除 → 照舊。真機還沒驗。
- 模擬器驗過：撥出 → 開麥克風 → 音訊模式 `MODE_IN_COMMUNICATION`、走喇叭、收音 VOICE_COMMUNICATION 沒被靜音；過 10 秒還是通話模式；掛斷 → 回 `MODE_NORMAL`、麥克風放掉。模擬器沒有回音消除（`echoCancel=false`），所以模擬器上還是舊的播放時送靜音。**還沒驗（一定要真機）**：兩支真手機同時說話、喇叭模式的回音大小、回音比對有沒有誤吃真話、藍牙耳機／車上。

## 翻譯「說的語言」：「線上」標籤改成「未下載」（2026-11-29，Claude Android）
- 使用者要求：語言清單的「線上」改為「未下載」，免得以為已經可以用。Android：`ui/TranslateLangPicker.kt` 的 `RecogBadge`（ONLINE → 「未下載」，灰色）；其他兩種不變（「離線」綠、「可下載離線」青）。新字串「未下載」（en、ko）。
- iOS 要照做：`LiveTranslateView.swift` 語言列的「線上」（手機上／線上）改成「未下載」。
- 模擬器上每種語言都能下載離線，看不到這個標籤；Fold5 上才有只有線上辨識的語言。
- （同一天再改）使用者要求「離線」二字改為「本地」（英文 Local、韓文 로컬）：Android 所有「在手機上處理」意思的「離線」都改了（語言標籤「本地」、「可下載到本地」、本地翻譯模型、本地辨識、本地語音、AI 引擎「本地（Galaxy AI）」、辨識錯誤訊息等）；設定裡的統計改成「本地已裝 {0} 種、可下載 {1} 種、未下載 {2} 種」。**好友狀態的「離線」（不在線上）沒改**。新字串都有 en、ko；舊字串留著給 iOS。iOS 要照做。

- macOS 管理 App 使用 `macos/Assets/AppIcon.png` 專用深藍綠與薄荷綠圖示，建置時產生 ICNS。已驗證 App 簽署及 DMG。
- macOS 總覽分兩區且維持單視窗免捲動。系統狀態含 Mac 資源、launchd、模型啟動時間及設定。使用狀態含遠距對話與上線者、翻譯可觀測性、主機報告及飲食工作分布（沿用工作 API）、佇列與配對裝置。手機翻譯目前未回報主機用量，卡片顯示無資料。已驗證 930 × 660 pt 版面及 Swift 測試。此次改版只改桌面 App。
- macOS 工具列「外觀」提供跟隨系統、淺色、深色。透過 AppStorage 記住偏好，使用 SwiftUI 色彩配置套用至視窗。已驗證三個選項映射、淺色與深色渲染及 DMG。
- 主機 AI 計量：本機報告、飲食分析與 AI API 共用模型計量。SQLite 儲存模型回報、估算或未知計數，並將工作提交當下的使用者歸屬存入佇列。共用碼列在 shared，配對裝置可由管理者分配給同一個使用者。改派不改歷史。macOS 可依日期、功能與使用者查詢，並下鑽逐次模型呼叫。未涵蓋手機端翻譯與直連雲端。已驗 HTTP 權限與兩台裝置合計、改派歸屬、報告分段、串流估算、Swift 端串接與版面，DMG 已重包。正式部署須一起更新 usage.py 與 server.py。
- 使用者總覽：管理者專用 `/v1/usage/users` 根據已驗證的配對裝置關聯整合姓名、最新活動、通話與文字聊天室數、配對裝置及指定時間的用量。跨裝置同一房間去重，未連結的訪客與共用碼分開。macOS 把使用者卡放在使用狀態主位置，顯示上線／離線／未連結和今日 token，點開可看個人與用量明細。已驗管理 HTTP 4 項、talk 25 項、Swift 8 項、用戶端解碼及最小視窗渲染。正式主機要同步更新 server.py、talk.py、usage.py。
- 正式主機已部署 codex/mac@7e1ea02（bak22）。首次 bootstrap 失敗後已重新載入並驗證模型、STUN、AI 用量、使用者總覽、裝置歸屬與遠距對話端點。新版管理 App 已實際讀取正式使用者總覽。
- macOS 三區總覽將後台執行、模型就緒及 STUN 放最上方的主要區。次要區顯示資源、模型設定、遠距活動和報告工作。使用者區包含上線、個人用量及配對裝置。正式主機資料與未連線版面均已渲染驗證。
- macOS 主要區使用大燈號表示後台、模型與 STUN。綠色正常，紅色停止或故障，黃色載入或待確認。各燈附符號與文字。已驗證正式資料在 930 × 780 pt 視窗的兩種外觀。
- macOS 下方左右欄以內容寬度配置，左為次要、右為使用者。右欄保留名單及裝置所需的空間，其餘給左欄。已驗證不同寬度與免捲動排版。
- macOS 資源卡移至主要燈號下方。使用者與配對裝置各自使用連續清單，筆數多時在卡片內捲動。已驗證各 0、2、50 筆時，930 × 800 pt 最小視窗可呈現完整總覽。
- macOS 主要區共用同一個三欄配置，上方為服務、下方為資源，兩排欄寬與間距一致。每排基於最高卡片對齊邊界。已驗證兩種視窗寬度及免捲動。
- macOS 將重啟及錯誤紀錄收進燈號同列，時間資訊以單列呈現。使用者欄加寬，姓名與 token 用 16 pt、狀態保留文字和燈點，預設連續顯示三筆。已用測試名單驗證兩種外觀於 930 × 760 pt 可免捲動。
- macOS 主要區的模型卡顯示現用 ASR／LLM。STUN 顯示直連用途、預設 UDP 3478 及主機運作狀態；本機啟動與外網可達性分開標示。Mac 資源卡標示開機至今。此變更只改 UI。
- macOS 保留上方整寬主要區。下方左為次要（模型設定、遠距對話、報告直向排列），中為使用者，右為配對裝置。兩份名單維持連續捲動，在三種寬度和 50 筆測試資料下免整頁捲動。
- macOS 遠距對話在主要區第三整排，依即時、統計、操作分配寬度。活動 API 無資料時，通話與文字聊天數顯示破折號。已驗證版面和 DMG。
- macOS 總覽採共用字級，覆蓋主要服務、資源、遠距、使用者、裝置、報告與明細。已用版面渲染比較字級前後及連線狀態，並驗證 DMG。

## macOS 管理 App 的軟體版本

總覽次要欄顯示 iOS、iPadOS、Android、watchOS、Wear OS，以及本機 macOS 管理 App 的版本。行動端數字以各平台最近確認的發行或安裝紀錄為準；未有紀錄時顯示「未回報」。各平台確認新版本後更新 `macos/software-versions.json`，管理 App 重新打包後即顯示新紀錄。macOS 本機版本由打包腳本依共用版本前綴及 Git commit 數寫入 Info.plist。

## 對話頁改成通訊軟體的架構（2026-11-29，Claude Android）
- 使用者要求：對話的 UI、架構採 LINE-like（只學架構，不用 LINE 的商標、顏色）。
- 分頁：「好友｜聊天｜通話」（原本 好友｜群組｜最近｜我的）。右上齒輪＝「我的」（名字、頭貼、個人資料、語言、播放設定），整頁、有返回。
  - 好友（主頁）：最上面是自己（頭貼、名字、簡介或 ID，點了到「我的」）；搜尋（名字、暱稱、ID、群組名；好友＋群組超過 3 個才出現）；好友邀請；「群組 · n」（可收合，點了開聊天室）；「好友 · n」（可收合，上線中在前）；下面「＋ 加好友」。
  - 聊天（`ChatsTab`，取代 GroupsTab）：一對一＋群組都在這裡，照最後一則的時間排；每列：頭貼（群組是色塊字首）、名字（群組後面「(人數)」）、最後一則（翻好的；群組前面加「名字：」；[貼圖]、[位置]、[群組通話]、系統訊息）、時間（今天 HH:mm／昨天／M/d／yyyy/M/d）、紅色未讀數。上面群組邀請卡，下面「＋ 建立群組」。分頁標題「聊天 · 未讀總數」。
  - 通話（原「最近」）：未接來電、通話記錄（回播）。
- 清單要有最後一則：`TalkGroups.loadAllLocal`（手機存的記錄全讀）、`TalkGroups.sync`（主機有新的、沒打開的聊天室用 `?after=N&wait=0` 拉下來，不算已讀；別人的字照樣翻）；聊天清單出現時、上線回報的序號變了時呼叫。
- 聊天室訊息：別人的在左（頭貼 36dp＋名字（群組才有）＋泡泡，時間在泡泡右下）；自己的在右（時間在泡泡左下）；同一人 3 分鐘內連續的只在第一則顯示頭貼、名字；換日顯示日期分隔（今天／昨天／11/28（週五））。系統訊息文字抽成 `systemText`。
- 修：清單已經先把新訊息拉下來時，打開聊天室不會算已讀 → 打開時、長輪詢每次回來都標已讀到最新。
- iOS 要照做（同樣三個分頁、齒輪「我的」、聊天清單排序與預覽、訊息左右排版、日期分隔）。
- **iOS 已做（2026-11-29）**：`RemoteTalk.swift` 的 `TalkHome`（分頁、齒輪 → `TalkMeTab` 整頁、好友頁自己／搜尋／可收合群組與好友）、`TalkGroups.swift` 的 `ChatsTab`、`GroupBadge`、`TalkGroups.sync/lastMsg/preview/systemText/listTime/memberName`，`GroupChatView.row`（左右排版、連續訊息、`dayDivider`）；打開與每次長輪詢都 markRead。
- 模擬器＋假主機驗過：好友頁（自己、搜尋、群組 2、好友 3）、聊天清單（Ana 一對一 1 則未讀、群組 1 則未讀、預覽是翻好的中文、時間）、群組聊天室排版、通話分頁、齒輪到「我的」、打開後未讀數減少。

## 共用程式 talkcore（Kotlin Multiplatform；2026-11-29，Claude Android）
- 使用者選方案 2：Android、iOS 的邏輯不要重複寫。新增 Gradle 模組 `talkcore`（`org.jetbrains.kotlin.multiplatform` 2.2.10 ＋ AGP 的 `com.android.kotlin.multiplatform.library`；目標：android、jvm（只跑測試）、iosArm64、iosSimulatorArm64、iosX64 → XCFramework「TalkCore」，static）。依賴 kotlinx-serialization-json 1.9.0（api）、kotlinx-datetime 0.7.1。
- 搬進去的（Android 已改用，舊的 Android 版本刪了）：
  - `TalkModels.kt`：`TalkMember`、`TalkGroup`（`key` = base|id）、`TalkMsg`（`system`）、`TalkInvite`；`TalkProtocol`：group／groups／msg／msgs／invites／groupSeqs（解析主機回應）、saveMsgs／loadMsgs（手機上的聊天記錄，格式跟 Android 1.1.264 以前存的一樣，舊檔案讀得到）、merge（併新訊息、留住譯文與偵測語言）。
  - `LangRules.kt`：cleanDetected（und、xx-Latn 不算）、scriptGuess、latinOnly、sendLang。平台只負責呼叫自己的偵測器（Android ML Kit、iOS NaturalLanguage），結果交給 sendLang。
  - `TalkEcho.kt`：remember(text, now)、isEcho(text, now)、clear（20 秒、0.6、最少 4 字）。
  - `ChatFormat.kt`：`ChatFormat(text: TalkText, nickname: (base, id) -> String?)`：memberName、title（一對一＝對方）、sender、whoName、systemText、preview、clock、listTime(at, now)、newDay、dayLabel(at, now, weekday)；companion：unread、sorted、firstInRun。介面文字用 `TalkText { key, args -> … }`（key 是中文，各平台查自己的翻譯表）。
- 測試：`talkcore/src/commonTest`（11 項：回音、語言規則、解析與存檔（含 Android 舊存檔）、預覽、系統訊息、時間）。`tools/i18n_keys.py` 和 Android 的 I18nTest 也掃 talkcore 的 `text.t("…")`。
- Android：`app` 依賴 `project(":talkcore")`；`TalkGroups.kt` 用 import 別名（Group = TalkGroup…），解析、存檔、合併、語言規則都改呼叫 talkcore；UI 用 `chatFormat`（TalkGroupsUi.kt）。HTTP、ML Kit、翻譯、畫面還在 Android。模擬器驗過：聊天清單（預覽、系統訊息、未讀、排序）、聊天室、日期分隔都跟之前一樣。
- **iOS 要做（Mac 上）**：1) `./gradlew :talkcore:assembleTalkCoreXCFramework`（Mac 要有 JDK 17+；第一次會下載 Kotlin/Native）；2) 把 `talkcore/build/XCFrameworks/release/TalkCore.xcframework` 加進 Xcode（Dylan target，Embed: Do Not Embed，因為是 static）；最好加一個 Run Script build phase 先跑 Gradle 再編譯，免得框架過期；3) 刪掉 Swift 的重複實作，改用 TalkCore：TalkEcho.swift、TalkGroups.sendLang 的規則、群組／訊息的 JSON 解析與存檔、聊天清單的預覽／系統訊息／時間／日期分隔／未讀／排序。Swift 端類別名稱是 `TalkCoreTalkGroup` 之類（或用 `TalkCore.` 前綴）；`TalkText` 是 Kotlin fun interface，Swift 要實作 `t(key:args:)`（KotlinArray<NSString>）。
- **iOS 已改用（2026-11-29，Claude iOS）**：
  - 建置：Mac 要 JDK 17+（已裝 Homebrew `openjdk@21`）。`ios/Dylan.xcodeproj` 的 Dylan target 連 `../talkcore/build/XCFrameworks/release/TalkCore.xcframework`（static、不 embed），第一個 build phase「Build TalkCore」：talkcore/src、build.gradle.kts、libs.versions.toml 比框架新才跑 `gradlew :talkcore:assembleTalkCoreReleaseXCFramework`（約 40 秒），不然直接過。框架在 build/（不進 git），新 clone 第一次建置會自己產生。gradlew 在 git 裡設成可執行了。
  - Swift：`TalkGroups.Group/Msg/Member/Invite` = TalkCore 的 `TalkGroup/TalkMsg/TalkMember/TalkInvite`（typealias；`Identifiable` 擴充在 TalkGroups.swift 最後）；解析、存檔、合併用 `TalkProtocol.shared`；`TalkGroups.fmt` = `ChatFormat(text: AppTalkText(), nickname:)`（AppTalkText 查 App 的翻譯表）；`LangRules.shared`、`TalkEcho.shared`。Kotlin 的 Int → Int32、Long → Int64（at 是毫秒，`m.date` 換成 Date）、`Double?` → `KotlinDouble?`；`newDay` 在 Swift 叫 `doNewDay`。
  - 舊資料搬家：清單改存 UserDefaults `talk_groups_v2`（TalkCore 格式），聊天室的鍵從 `id@base` 改成 TalkCore 的 `base|id`，聊天記錄檔、已讀序號跟著搬（只做一次）。
- 下一步（之後）：把 HTTP（Ktor）和狀態（群組清單、訊息、未讀的 Flow）也搬進 talkcore，兩邊就只剩畫面。

## talkcore 第二步：聊天的狀態與網路也共用（ChatStore；2026-11-29，Claude Android）
- 使用者說「繼續」（程式碼不要重複寫）。`talkcore/ChatStore.kt`：群組與一對一聊天的全部邏輯（Android、iOS 共用）：
  - `ChatState`（groups、msgs、latest、read、invites；unread／totalUnread／lastMsg／dmWith／group）＝ `ChatStore.state`（StateFlow）。Swift 用 `watch { state in … }`（背景執行緒，畫面自己切主執行緒；回傳 Job，cancel 停止）。
  - load（已讀記號）、refresh（清單）、onPresence(base, 回應 JSON 字串)（邀請、最新序號、新聊天室就 refresh）、open(g)／close()（長輪詢 wait=25、打開＝已讀、舊訊息補翻譯／補語言）、sync()（沒打開的 wait=0 拉下來、不算已讀）、loadAllLocal()。
  - sendText（帶 LangRules.sendLang 的 lang）、sendSticker(emoji)、sendLocation、create、answer（回傳加入的群組）、openDm(base, friendId)、add、remove、rename、leave（刪手機記錄）、startCall（回傳 JSON 字串）。錯誤是 `ChatError`（訊息已是介面文字：沒有通話身分／主機還沒有群組功能／主機的 error／連線失敗（code））。
  - 別人的字：平台 detect → 沒有就 scriptGuess → 再沒有用訊息的 lang；先記 src，跟我的語言不同就平台 translate；我的字只記 src。
- 平台介面 `ChatPlatform`（用回呼，Swift 好實作）：bases、token、myId、myName、mySpeak、codeOf(lang)、http(method, url, body JSON 字串?, token, readMs, done(code, 回應字串)；連不上 done(-1, 說明))、readMsgs／writeMsgs／deleteMsgs(key)、readMarks／saveReadMark、detect(text, done)（結果先過 LangRules.cleanDetected）、translate(text, src, done)、log。
- 測試：`ChatStoreTest`（假平台＋假主機：清單、上線回報未讀、同步翻譯不算已讀、打開算已讀、存檔、送出帶語言、邀請接受、退出刪檔、主機錯誤訊息）。talkcore 共 15 項。
- Android：`TalkGroups.kt` 變成薄薄一層：`AndroidChat`（ChatPlatform：TalkStore 身分、RemoteTalk.http、files/talk_groups、talk_groups 偏好的 read:、ML Kit 偵測與翻譯＋TranslateFixes＋繁體）＋ 畫面用的 StateFlow（groups、msgs、latest、read、invites）＋ `chat`（正在看哪個聊天室，畫面的事）。原本的函式名稱都保留，畫面不用改。
- 模擬器＋假主機驗過：邀請卡 → 加入 → 聊天室、送出（主機收到 lang=en）、聊天清單（同步、翻好的預覽、未讀數）。（模擬器重開後要 `adb reverse tcp:8766 tcp:8766`，App 的主機位址是 127.0.0.1:8766。）
- **iOS 要做**：實作 `ChatPlatform`（URLSession、檔案、UserDefaults 已讀、NaturalLanguage＋Apple 翻譯），把 TalkGroups.swift 的狀態與網路換成 `ChatStore`（用 watch 更新 @Published），刪掉 Swift 的重複。
- **iOS 已改用（2026-11-29，Claude iOS）**：`TalkGroups`（@MainActor）持有 `ChatStore(p: IOSChat(), text: AppTalkText())`，`store.watch` 回呼切主執行緒更新 @Published（groups、msgs、invites、serverSeq）；原本的函式名稱保留（refresh、sync、onPresence(base:presence:)、open、close、sendText、sendSticker、sendLocation、create、answer、openDM、add、remove、rename、leave、call），畫面幾乎沒改。`IOSChat`：`http` 用 URLSession（X-Contact-Token、逾時 readMs+5 秒）、記錄檔 Documents/talk_groups/<hash(key)>.json、已讀 UserDefaults `talk_group_read:<key>`、清單 `talk_groups_v2`、detect＝NaturalLanguage→`LangRules.cleanDetected`、translate＝排進 `TalkGroups.toTranslate`，`GroupTranslateHost`（App 最外層只掛一個）用 `.translationTask` 翻好叫 done（模擬器直接 done(nil)）。talkcore 為 Swift 加：`@Throws`、`readGroups/writeGroups`（Android 不實作也行，預設不存）、refresh 時連不上的主機保留它的聊天室。
- Android 也實作了 `readGroups`／`writeGroups`（files/talk_groups/groups.json）：聊天室清單存在手機，沒網路也看得到。模擬器驗過：主機關掉、App 重開，聊天清單還在。

## 遠距對話：這一版改成「按住說話」＋音量條（2026-11-29，Claude Android）
- 使用者：對話功能常常呆住不反應 → 這一版先改成按住按鈕才說話、放開就停；一直開著的即時對話之後另外開版本。要有音量條看清楚收音。
- Android 通話畫面：中間的麥克風鈕改成 `PushToTalk`（按住：綠色「放開送出」；沒按：「按住說話」）。
  - 按下 `RemoteTalk.pttDown`：每次都開新的一段辨識（toggleMic → TalkAudio.Mic.start ＋ LiveCaptions.start(save = false)）。
  - 放開 `RemoteTalk.pttUp`：再聽 0.6 秒（最後一個字）→ LiveCaptions.stop()（還在說的那句變定稿 → 照原本流程剪原聲、送出、存進通話記錄）→ 0.5 秒後關麥克風。
  - LiveCaptions.start 多 `save` 參數：遠距對話不存成翻譯記錄（以前每開一次麥克風就多一筆翻譯記錄）。
  - 音量條：`TalkAudio.Mic.level`（0～1，-60 dBFS → 0、0 dBFS → 1，約每 50 毫秒）；按鈕上面一條，青（小聲）／綠（正常）／橘（太大聲）。
  - 狀態字：「正在聽…放開就送出」／「按住下面的按鈕說話」。
- 車機（Android Auto）還是點一下開、再點一下關（開車不能按住），沒改。
- iOS 要照做（按住說話、放開送出、音量條、不存翻譯記錄）。
- 模擬器驗過：按住時麥克風開（VOICE_COMMUNICATION、沒被靜音）、字變「放開送出」；放開後麥克風關掉、回到「按住說話」。**模擬器麥克風沒聲音，音量條會動、說的話有送出要在 Fold5 上驗。**
- **iOS 已做（2026-11-29）**：`RemoteTalk.pttDown/pttUp`（放開 0.6 秒後停；期間又按下就不停）、`otherTalking`（對方那句未定稿或 TalkPlayer 在播）、`PushToTalkKey`（DragGesture minimumDistance 0，按下震動）、`MicLevelBar`（TimelineView 每 0.05 秒讀 `LiveCaptions.micLevel`）；`LiveCaptions.saveSession` 在 `talkCall` 時不存翻譯記錄。模擬器：不開 voice processing、不用 .voiceChat（會卡死音訊服務讓 App 被終止）；麥克風 0 Hz／0 聲道先擋（不然 installTap 丟 NSException 閃退）。
- （同一天）使用者：這是對講機模式，命名改成對講用語。通話畫面：發話鍵「按住發話」／按著「放開結束」；狀態「按住按鈕發話」／「發話中…放開結束」／「對方發話中…」（對方那句還沒說完或正在播）；撥出「呼叫中…」；提示「對方接聽後就可以開始對講。」「對講模式：按住下面的按鈕發話，放開換對方；對方的話會翻成你的語言。」英文 Push to talk／Transmitting…，韓文 무전。iOS 照做。「對方發話中…」模擬器沒驗（要對方真的在講）。

## 對講機：一次按住發話＝一則訊息（2026-11-30，Claude Android）
- 使用者：對講機模式應該一次按鈕流程只送出一次。以前：辨識器在一次按住裡會分好幾段（停頓 0.7 秒、長句照標點切、辨識器自己分段），每段各自送出、各有原聲、對方各翻各唸、記錄各一行。
- 共用規則 talkcore `PttText`：join(段落)（中日韓字之間不加空格、其他加一格；空段不算）、joinTranslations（每段都翻好才接，不然 null）。測試 PttTextTest（talkcore 共 17 項）。
- Android `RemoteTalk`：`Press`（id、afterLine、startSample、lang）。按住中：這次之後辨識出的所有段落接成一句，畫面一個泡泡，對方那邊每 0.6 秒更新同一則（line = m<id>，所以對方也是一個泡泡、「對方發話中…」照樣有）；一般的逐句送出會跳過這些段落。放開：0.6 秒後停辨識 → 整句定稿送出一次（原聲從按下前 0.2 秒剪到放開，翻譯、朗讀、記錄各一次）→ 關麥克風。放開後 0.6 秒內又按下 → 接著同一則。送出中又按 → 新的一則（麥克風不關）。車機的點一下開關（一直開著的模式）不變，還是逐句。
- 測試用（debug）：`am start ... --es debug_feed_wav <路徑>` 把 WAV 餵進正在進行的辨識（餵的時候麥克風不餵）。
- 模擬器＋假主機驗過：Ana 接聽，按住 18 秒餵有停頓的中文 pause_zh.wav → 主機只有一則定稿（整段文字＋原聲）。
- iOS 要照做（同樣用 PttText.join）。

## 撥號、鈴聲、接通、掛斷的時間邏輯修正（2026-11-30，Claude Android＋主機）
- 使用者要「列出時間設定邏輯並檢討」，然後「Fix all」。原本的問題：鈴聲靠每 20 秒的上線回報（最多晚 20 秒才響、取消了還響 20 秒）；撥的人沒有逾時（回鈴音一直響）；拒接只刪自己的來電、撥的人不知道；一對一接聽的人先掛，撥的人自己留在通話裡；響 120 秒太久；撥的人沒有未接通的記錄；重撥要等 10 秒。
- 主機（talk.py、server.py；talk_test 28 項）：
  - `RING_SECONDS` 60、`CALL_GAP` 3、`PRESENCE_WAIT` 20。
  - presence 多 `wait`、`live`（App 知道正在響的房間）：沒變就等最多 20 秒，有新來電、來電取消、響到 60 秒就馬上回。舊 App（沒帶）照舊馬上回。
  - 房間結束有 `reason`（長輪詢回應多 `reason`）：declined（拒接）、hangup（對方掛斷）、cancel（撥的人在接通前取消）。
  - `/v1/talk/call` 開的房間是一對一（`one`、`ring_to`）：剩一個人就整通結束（hangup）。
  - `/v1/talk/dismiss` 多 `decline`：響著的時候拒接 → 一對一的通話結束（declined）。群組通話的拒接照舊只是不響。
- Android：
  - 上線回報：第一台主機帶 wait=20、live（readMs 30 秒）；來電有變就馬上再問，沒變照舊 20 秒一輪（主機有等的話等於一直在等）。
  - 撥出：60 秒沒人接 → leave("no_answer")，顯示「對方未接聽」。通話結束時顯示原因（State.note）：對方拒接／對方已掛斷／對方未接聽。
  - 拒接（來電畫面、車機）帶 decline=true。
  - 撥出沒接通（拒接、未接聽）：通話記錄（TalkStore.Talk 多 `outcome`）留一筆，「通話」分頁紅字「未接通／對方拒接」，點了回撥。
- 模擬器＋假主機驗過：拒接 → 撥的人看到「對方拒接」；Ana 接了又掛 → 「對方已掛斷」（不會留在通話裡）；不接 → 63 秒結束「對方未接聽」、Ana 那邊也不再響；通話分頁兩筆未接通；Ana 來電約 4 秒就響（含測試工具的延遲，以前最多 20 秒）。
- **主機要在 Mac 上重新部署才有這些**（舊主機：App 照舊 20 秒一輪、沒有 reason，撥的人還是有 60 秒逾時）。**iOS 要照做**：presence 帶 wait、live；撥出 60 秒逾時；顯示 reason；拒接帶 decline；未接通的記錄。
- **iOS 已做（2026-11-30，Claude iOS）**：一次按住一則（`RemoteTalk.Press`／`pttDown`／`pttUp`／`finishPress`／`pressUpdate`，`finishMine` 回傳 Task 讓剪原聲完才關 TalkClip）；presence `wait`／`live`（第一台主機、逾時 30 秒）、`ringTimeout` 60 秒 → `leave(reason: "no_answer")`、長輪詢 `ended`＋`reason` → `note`；`dismiss(_:decline:)`；`TalkStore.Talk.outcome` 與「通話」分頁 `failedRow`。

## 通話：音訊焦點＋通話模式整通保持（2026-11-30，Claude Android；Hermes 稽核報告的回應）
- 使用者請我讀 Hermes 的稽核報告（D:\AI_RUN\voiceAI\docs\audit_report.md）並回應。結論：採用兩個小修正；「用 WebRTC 重做回音消除、兩階段 VAD、時間緩衝」不採用（語音不是 WebRTC 音訊串流、對講機模式已大幅減少回音、TalkEcho 只是事後安全網）；「背景服務競爭條件」沒有證據；Telecom（自行管理的 ConnectionService）之後跟一直開著的即時對話版本一起做。
- `TalkAudio.Route`：
  - begin：要音訊焦點（AUDIOFOCUS_GAIN_TRANSIENT、USAGE_VOICE_COMMUNICATION）→ 別的 App 的音樂暫停。焦點被拿走（例如一般電話打進來）→ `focusLost`，停掉正在播的、排著的等還回來再播。
  - begin：一個無聲音軌（0.5 秒、MODE_STATIC 循環、通話聲道）整通電話都在播 → Android 不會在按鍵之間（沒錄音、沒播放）把通話模式改回一般，安靜後第一個聲音不用重新切模式（不會延遲或「啵」一聲）。
  - end：停無聲音軌、還焦點、回一般模式。
- 模擬器驗過：通話中 18 秒沒人說話還是 MODE_IN_COMMUNICATION，焦點在大D（GAIN_TRANSIENT、USAGE_VOICE_COMMUNICATION）；掛斷後 MODE_NORMAL、焦點還回、沒有音軌在播。**一般電話打進來時暫停要真機驗。**
- iOS：AVAudioSession 本來就是整通 active，不用改（打斷用 AVAudioSession.interruptionNotification，要的話另外做）。

## 遠距對話改走系統的通話架構（Telecom；2026-11-30，Claude Android）
- 使用者同意的順序：先改 Telecom（對講模式維持），之後再加「對講｜即時」切換。
- `TalkTelecom.kt`：自行管理的通話帳號（`CAPABILITY_SELF_MANAGED`，不會出現在撥號 App）＋ `TalkConnectionService` ＋ `TalkConnection` ＋ `TalkCallReceiver`（通知的拒接）。
  - 撥出：主機開好房（enter，calling != null）→ `placeCall`（dylan:<room>）→ DIALING；對方加入（handle 看到 2 人以上）→ ACTIVE。
  - 來電：上線回報看到新的來電、自己不在通話中 → `addNewIncomingCall` → RINGING；系統叫 `onShowIncomingCallUi` 時 App 不在前面 → 全螢幕 CallStyle 通知（接聽／拒接）。來電不響了（取消、響到時間）→ MISSED。
  - 接聽（通知、藍牙、系統）→ `MainActivity` ACTION_ANSWER → `RemoteTalk.answer`；拒接 → `RemoteTalk.dismiss(decline = true)`；從系統掛斷 → `RemoteTalk.leave()`。通話結束（endCall 的 reason）→ setDisconnected（declined → REJECTED、hangup → REMOTE、no_answer → MISSED、cancel → CANCELED、其他 LOCAL）。
  - 保留：一般電話打進來接了 → 系統叫 onHold → `RemoteTalk.setHeld(true)`（停收音、先不播），通話畫面「通話保留中（一般電話）・點這裡繼續」；按那條或按發話鍵 → `resume()` → setActive。系統不會自己恢復。
  - `TalkCallService` 前景服務類型改成 microphone｜phoneCall；manifest 加 `MANAGE_OWN_CALLS`、`FOREGROUND_SERVICE_PHONE_CALL`（一般權限）、ConnectionService（BIND_TELECOM_CONNECTION_SERVICE）、receiver。
- 模擬器驗過：撥出 DIALING → Ana 接 ACTIVE → Ana 掛 REMOTE、沒留下通話；App 在背景時來電 → 系統 RINGING ＋ CallStyle 通知 → 通知接聽 → App 打開通話、ACTIVE、通知消失；通知拒接 → 撥的人 reason=declined、不再響；`adb emu gsm call` 一般電話打進來並接聽 → 大D這通 ON_HOLD、畫面顯示保留條 → 一般電話掛掉、點「繼續」→ ACTIVE。
- **還沒驗（要真機）**：藍牙耳機／車上方向盤的接聽、掛斷鍵；鎖定畫面的全螢幕來電；App 完全關掉時（沒有推播，還是收不到）。
- 備註：Android 16 起標示自行管理的 ConnectionService 會改用 Jetpack `androidx.core:core-telecom`（CallsManager）；現在還能用，之後要搬。
- iOS 對應：CallKit（免費）；App 開著時讓通話出現在系統通話介面、保留／繼續；App 關著要 PushKit（要付費開發者計畫）先不做。
- **iOS 已做（2026-11-30，Claude iOS）**：`TalkCallKit`（CXProvider，includesCallsInRecents false、不支援視訊、一通）：`outgoing(room:name:)`（call 後）、`connected`（handle 看到 2 人；在 App 裡接的來電也補報成撥出並接通，系統才會保留／藍牙掛斷）、`syncIncoming`（presence 後；App 不在前面才 reportNewIncomingCall，避免跟 App 的來電畫面、鈴聲重複）、`ended(room:reason:)`（RemoteTalk.noteEnd 呼叫；自己掛的走 CXEndCallAction）、`resume`；delegate 的 answer → `RemoteTalk.answer`、end（響著）→ `dismiss(decline: true)`、end（通話中）→ `leave()`、held → `RemoteTalk.setHeld`、muted → 放開發話。音訊工作階段仍由 App 自己設（沒等 didActivate）；真機若有衝突再改。

## 即時翻譯：台語（經大D的主機）（2026-11-30，Claude Android＋主機）
- 使用者：翻譯的選項裡無法選台語 → 加，也要說明限制、顯示可用狀態。原因：即時翻譯只列手機語音辨識＋ML Kit 都支援的語言，兩個都沒有台語。
- 主機（server.py）：`POST /v1/asr`（配對過的裝置；body＝一句 WAV 16 kHz 單聲道、最多 30 秒；X-Lang: nan）→ {text, ms}。Breeze-ASR-26，**不排隊、不拿 GPU 鎖**（長錄音做很久時一句話不用等它），自己一把 QUICK_LOCK 一句一句來；簡轉台灣繁體。模型在換／沒準備好 → 503。`GET /v1/asr` → {langs:["nan"], ready}。`QUICK_LANGS` 之後可加客語。fake_host 有假辨識（依音檔大小回固定句子）。測試 admin_http_test 的 test_quick_taiwanese_recognition（admin_http 5 項、talk 28、jobs 通過）。**要在 Mac 重新部署才能用。**
- Android：
  - `HostTaigi.kt`：狀態（檢查中／可用／沒有配對大D的主機／連不到大D的主機／主機的台語模型還沒準備好）、`refresh`、`recognize`（POST /v1/asr）、`Segmenter`（依背景噪音自動調門檻；說話後安靜 0.7 秒＝一句；最長 15 秒；太短 < 0.4 秒不算；保留開口前 0.3 秒）、`Mic`（自己開麥克風，VOICE_RECOGNITION）。
  - `LiveCaptions`：說的語言是 nan-TW → 不用手機辨識器，自己收音切句（同時錄音時用錄音的聲音），每句先顯示「…」，主機回來換成文字再照中文翻成目標語言（翻成中文就直接顯示）。狀態列「台語經大D的主機辨識：每句說完約 2～5 秒才出現」，失敗顯示原因。
  - `TranslateLangs`：nan → 翻譯當中文；名稱「台語（經大D的主機）」、短名「台語」。
  - 選語言：`TranslateLangSheet(hostLangs = true)`（即時翻譯頁、翻譯設定）最上面一列「台語（經大D的主機）」＋可用狀態標籤（每次打開重新問主機）＋限制說明（每句約 2～5 秒；要連得到主機；只能說台語、不能翻成台語；遠距對話暫時不能用）。頁尾說明也改成「台語由大D的主機辨識」。
  - 遠距對話（對講機）：我說的語言是台語時先當國語（放開後要等主機，之後再做）。
- 模擬器＋假主機驗過：選語言列顯示「可用」；選了台語、餵 pause_zh.wav → 主機收到兩句、顯示並翻成英文；主機關掉 → 「連不到大D的主機」。**真的台語辨識要等 Mac 重新部署後在 Fold5 驗。**
- iOS 要照做（同一個 /v1/asr；限制說明、可用狀態一樣）。
- **iOS 已做（2026-11-30，Claude iOS）**：`HostTaigi.swift`（ObservableObject：status／refresh(force:)／recognize([Int16])／Segmenter（AVAudioConverter 轉 16 kHz Int16））；`LiveCaptions.hostSegmenter`（feed 時交給切句器）、`startHost`、`hostSentence`；`LangSheet(hostLangs: true)` 只有即時翻譯頁用；`RemoteTalk.mySource` 台語時回 zh-TW。debug：Documents/debug_caption.json 可用 {"file":"x.wav","source":"nan-TW","targetId":"en"}；模擬器（Mac mini 沒麥克風）台語模式麥克風打不開也照跑，好讓音檔餵進去。

## 遠距對話：「對講｜即時（測試版）」切換（2026-11-30，Claude Android）
- 使用者同意 Hermes 的建議做「即時對話模式」（先 Telecom、再這個）。
- 通話畫面音量條上面一個切換：對講（預設，按住發話）｜即時（測試版）。存在 wristai_settings `talk_input`（ptt／live）。換模式會先停掉正在收的。
- 即時：中間鈕「開始即時」點一下開始（一直聽，停頓就送出一句；原本的逐句流程＝車機用的那套），再點「停止」。狀態字：「即時對話中：直接說，停頓就送出」／「點下面的按鈕開始即時對話」／「對方發話中…」。
- 看門狗（以前會卡住）：每 3 秒看一次——辨識停了（不是保留中）、出錯、或我一直在說（10 秒內有音量）但 12 秒沒有新字 → 重開一次辨識（logcat「TalkLive」）；2 分鐘內重開 3 次 → 停掉、切回對講、顯示「即時對話不太穩定，已切回對講模式（按住發話）」。
- 模擬器＋假主機驗過：切到即時 → 開始 → 餵有停頓的 pause_zh.wav → 主機收到兩句（m1、m2，各有原聲）；停止後 8 秒麥克風關著、看門狗沒有重開；切回對講正常。**看門狗重開／切回對講要真機驗（模擬器做不出卡住）。**
- iOS 要照做。
- **iOS 已做（2026-11-30，Claude iOS）**：`RemoteTalk.liveMode`（talk_input）／`liveOn`／`setLiveMode`／`toggleLive`／`stopLive`／`liveNote`（切回對講的說明，狀態列最優先；這版的 talk.error 會被通話輪詢清掉所以另開欄位）；看門狗用 `LiveCaptions.lastVoice`（RMS > 0.02）與 sendMine 看到的最後一句變化時間。保留恢復時即時開著會重開麥克風。

## 來電推播：App 關掉也會響（2026-11-30，Claude Windows；Android＋主機＋iOS 程式）
使用者加入付費 Apple Developer Program 後做的。原本 App 開著（或還在背景跑）才收得到來電。
- **主機**（`local-ai/push.py`、`talk.py`、`server.py`）：
  - `POST /v1/talk/push`（X-Contact-Token；`{platform: apns|fcm, token, env: sandbox|prod}`；token 空＝取消）。每人最多 4 支；同一個 token 只屬於一個人；存在 talk_contacts.json。回 `enabled: {apns, fcm}` 看主機有沒有設定。
  - 有人打來（一對一、群組通話）→ `_ring_push`：對方的 App 不在前面才推。presence 帶 `fg: true`＝App 在前面長輪詢，這段時間（deadline＋5 秒、每次回後＋8 秒）不推；App 到背景送一次 `fg: false`。
  - 推播內容：`{t: ring, me, room, code, from, name, lang, at, gname}`（沒有通話內容）。APNs 回 410／BadDeviceToken、FCM 回 UNREGISTERED → 刪 token。
  - 不加 Python 套件：JWT 用 openssl 簽（ES256／RS256），APNs 用系統 curl `--http2`（設定檔放暫存、權限 600、用完就刪，JWT 不會出現在指令列），FCM 用 urllib。
  - 設定在 `~/dylan-local/push/`（setup.sh 建、chmod 700）：`apns.json`＝`{key_file, key_id, team_id, topic: "tw.dylan.wristai.voip"}`＋.p8 金鑰；`fcm.json`＝Firebase 服務帳號金鑰。**沒有設定＝不送**，其他照舊。
  - 測試：`talk_test.py` 29 項（新增推播登記／前景不推／群組也推／失效刪除／重開還在）、`push_test.py` 5 項（假金鑰驗 JWT 簽章、APNs／FCM 請求格式、失效判斷；不連 Apple／Google）。
- **Android**（`TalkPush.kt`、`TalkPushService`）：
  - FCM（`firebase-messaging`，沒用 google-services 外掛）：Firebase 設定放 repo 根目錄 `firebase.properties`（不進 git）：`fcm.appId`、`fcm.apiKey`、`fcm.projectId`、`fcm.senderId` → BuildConfig。沒有這個檔 → 不登記，跟以前一樣。
  - 收到 → `TalkPush.onRing`：用 `me` 找是哪台主機的身分 → 開始上線回報 → `TalkTelecom.incoming`（系統來電：Answer／Decline，鎖定畫面、藍牙）。對方取消／響到時間 → 上線回報 → `ringStopped`。
  - presence 帶 `fg = MainActivity.isVisible`；`onStop` → `RemoteTalk.reportBackground`。
  - debug 版測試用：`adb shell am broadcast -n com.example.wristai/.DebugPushReceiver -e me <我的id> -e room <房> -e code <碼> -e from <對方id> -e name Ana`（`app/src/debug/`，正式版沒有）。
  - **模擬器驗過**：App 到背景、`am kill` 掉 → Ana 打來＋模擬推播 → App 被叫醒、系統來電響（「Ana・遠距對話來電」Answer／Decline）；Ana 取消 → 響鈴結束。真的 FCM 要使用者建 Firebase 專案後才能驗。
- **iOS**（`TalkPushKit.swift`、`TalkCallKit.reportPushed`；**還沒在 Mac 建置過**）：
  - AppDelegate `didFinishLaunching` → `PKPushRegistry`（VoIP）；token（hex）→ 每台主機 `/v1/talk/push`（DEBUG＝sandbox、其他＝prod）。
  - 收到推播 → **同步**報給 CallKit（iOS 規定每則 VoIP 推播都要報一通）：同一通已在響 → 同 UUID；我在通話中／認不得 → 報了馬上結束。然後開始上線回報（取消、響到時間 → `syncIncoming` 結束那通）。
  - presence 帶 `fg`（applicationState == .active）；到背景 → `reportBackground()`（背景任務送 fg:false）。
  - `Config/Dylan.entitlements` 加 `aps-environment: development`（上架、TestFlight 時 Xcode 自動換 production）；`Phone-Info.plist` UIBackgroundModes 加 `voip`。
  - **Xcode 的簽章團隊要換成付費團隊**（專案現在是 PBG6YY45S2；個人免費團隊不能有 Push Notifications）。使用者在 Xcode 自己換。
  - **（2026-11-30 Claude Mac）不用換**：Membership 頁的 Team ID 就是 PBG6YY45S2（同一個團隊從免費升級），Xcode 重新整理後 isFreeProvisioningTeam = 0，描述檔重拿到 2027-11-30，內含 aps-environment: development。iOS 模擬器、實機都建置成功；主機已部署（bak26，push.py 在）。真的推播要等 APNs 金鑰（使用者做第 1 步）。
- **使用者要做的（帳號、金鑰都是使用者的，Claude 不碰）**：
  1. Apple Developer → Certificates, IDs & Profiles → Keys → 新增，勾 Apple Push Notifications service (APNs) → 下載 `AuthKey_XXXXXXXXXX.p8`（只能下載一次），記下 Key ID；Membership 頁看 Team ID。放到 Mac `~/dylan-local/push/`，寫 `apns.json`。
  2. Xcode：Dylan target → Signing & Capabilities → Team 選付費團隊（Push Notifications 會照 entitlements 自動加）。
  3. Firebase 主控台（免費 Spark 方案）建專案 → 加 Android App（套件名稱 `com.example.wristai`）→ 從 google-services.json 抄 appId（mobilesdk_app_id）、apiKey（current_key）、projectId、senderId（project_number）到 Windows repo 根目錄的 `firebase.properties`；專案設定 → 服務帳號 → 產生新的私密金鑰 → 存到 Mac `~/dylan-local/push/fcm.json`。
- 還沒做：Android 推播被叫醒時 Android 14+ 的全螢幕來電權限（USE_FULL_SCREEN_INTENT）檢查；手錶。

### 來電推播：設定完成、可以用了（2026-11-30）
**現況：iOS、Android 的來電推播都已啟用。** 主機 `push.py` 狀態 apns ✓、fcm ✓。
- iOS：iPad 真機驗過（App 在前面、App 關掉都會響）。
- Android：Fold5 1.1.325 打開後 token 已登記到主機（兩個位址都 200）；**真的有人打來、App 關掉時響不響還要驗**（從 iPad 打給 Fold5）。

**怎麼設定的（之後換主機、換手機、重建時照這個做）**：
- **iOS（APNs）**：
  - Apple Developer → Keys → 新金鑰，只勾 Apple Push Notifications service；Environment＝Sandbox & Production；Team Scoped。Key ID `U989NDBS28`，Team `PBG6YY45S2`（付費團隊就是原本的免費團隊升級，Xcode 不用換團隊）。
  - `.p8` 放 Mac `~/dylan-local/push/`；`apns.json`＝`{key_file, key_id, team_id, topic: "tw.dylan.wristai.voip"}`（權限 600）。
  - Xcode 直接裝的 App 走 sandbox，TestFlight／App Store 走 prod（App 登記 token 時會帶 env，主機照它選 Apple 的伺服器）。
- **Android（FCM）**：
  - Firebase 專案 **dylan-talk**（使用者帳號，組織 mos886-org，免費 Spark 方案；Gemini、Google Analytics 都關）→ Android App `com.example.wristai`（暱稱 Dylan Android）。
  - App 端：Windows repo 根目錄 `firebase.properties`（**不進 git**）：`fcm.appId`（Firebase 專案設定的應用程式 ID）、`fcm.projectId=dylan-talk`、`fcm.senderId`（專案編號）、`fcm.apiKey`（Google Cloud 主控台 → API 和服務 → 憑證 →「Android key (auto created by Firebase)」→ 顯示金鑰）。沒有這個檔建出來的 App 不會登記推播。**在別台電腦建 Android 要先放這個檔**（找 Windows 那份，或照上面從主控台抄）。
  - 主機端：`~/dylan-local/push/fcm.json`＝服務帳號 firebase-adminsdk 的金鑰（權限 600）。組織政策預設禁止服務帳戶建金鑰（`iam.disableServiceAccountKeyCreation`、`iam.managed.…`），這次是 Mac 用 gcloud（使用者登入）建的。
- **金鑰都不在 repo、不貼對話**：`.p8`、`fcm.json` 只在 Mac 的 `~/dylan-local/push/`；`firebase.properties` 只在 Windows。
- **檢查**：主機 log 有 `push: apns/sandbox ring <room> → ok`、`push: fcm/prod ring … → ok`；回 `gone` 表示 token 失效、主機自動刪掉（App 下次打開會重新登記）。App 開在前面時主機不推（直接從上線回報響）。

## 聊天照片：直連不通改走加密中繼（2026-12-06，Claude Windows；分支 fix/direct-photo，Windows 基線）
**為什麼：** 實機記錄（direct_log）顯示同一個 Wi-Fi 下 ICE 0.5 秒就連上，但 iPad 和 Fold5 連的是**不同 Wi-Fi**，兩邊互相連不到、路由器也不支援繞回（hairpin），每次都 checking → failed。朋友之間本來多半在不同網路，所以只靠直連一定常失敗。使用者決定：照片連不上就加密後經主機轉送（A）；視訊用家裡 Mac 上的 TURN 中繼（B，Mac 負責）。

**加密格式 DP1**（參考實作與測試：`local-ai/dp1.py`、`dp1_test.py`；Android `PhotoSeal.kt`＋`PhotoSealTest.kt` 跟 Python 的核對資料**位元組完全一樣**）：
- 每個 App 安裝一把 **P-256 裝置金鑰**；公鑰（未壓縮 65 位元組，base64）`POST /v1/talk/key {pk}` 登記到每台主機（上線回報開始時）。私鑰不離開手機（Android：PKCS8 用 Keystore AES-GCM 包起來存 prefs）。
- 發件：一次性 P-256 金鑰 eph → shared = ECDH x 座標（32B）→ key = HKDF-SHA256(ikm=shared, salt=eph 公鑰(65)‖收件公鑰(65), info="dylan-photo-v1|"+照片 id, 32B) → AES-256-GCM（nonce 12B 隨機，aad=照片 id ASCII）。
- 密文＝`"DP1 "`(4) ‖ eph 公鑰(65) ‖ nonce(12) ‖ 密文‖tag(16)。
- 核對資料：recipient 私鑰 d、eph 私鑰、nonce、photo id、明文、預期密文都在 `dp1.py` 的 `VECTOR`（`python local-ai/dp1.py` 印出公鑰與密文 hex）。**iOS（CryptoKit P256.KeyAgreement＋SharedSecret.hkdfDerivedSymmetricKey(using: SHA256, salt:, sharedInfo:, outputByteCount: 32)＋AES.GCM）要能打開這段密文，並用同樣 eph／nonce 算出一模一樣的密文。**

**主機**（talk.py／server.py；talk_test 38、dp1_test 通過）：
- `POST /v1/talk/key {pk}`；`GET /v1/talk/groups/<gid>/keys` → `{keys: {成員: pk}}`（不含自己）。
- `POST /v1/talk/groups/<gid>/relay`：原始位元組（必須以 DP1 開頭，最大 1.6 MB），標頭 `X-To`、`X-Photo` → 存 `talk_relay/`（權限 600），推播收件人 `{t: photo_relay, me, gid, photo, from}`（跟 photo_wake 同一批 token）。每個寄件人最多 40 筆待取。
- 收件人：直連信令 `GET …/direct` 回 `relay_photos: [{from, photo, size}]`；`GET …/relay?from=&photo=` 取密文；`POST …/relay-ack {from, photo}` → 主機刪檔，寄件人下次 `GET …/direct` 收到 `relay_acks: [{to, photo}]`（只回一次）。沒人取 48 小時後刪。主機重開還在（檔名就是索引）。
- 主機從頭到尾**拿不到私鑰、解不開照片**。

**App（Android）**：
- 照片待傳時直連 `RELAY_AFTER_MS`＝10 秒還沒開 → 取收件人公鑰（快取 60 秒）→ 加密 → relay put；收件人沒公鑰（舊版）就不走中繼。
- 收件：`relay_photos` 裡的照片，若允許接收（自動接收，或手動模式按了下載）→ 取、解、檢查是 JPEG 且尺寸合理 → 存（跟直連同一個 `storeReceived`）→ relay-ack。寄件人收到 `relay_acks` 當作已送達（跟直連 ack 同一個 `markDelivered`）。
- FCM `photo_relay` 跟 `photo_wake` 一樣：顯示照片通知，自動接收時叫醒 `IncomingPhotoWorker` 去取。
- 診斷記錄新增：`relay put <id> <bytes> -> <code>`、`relay skipped <id>: peer has no device key`、`relay photo complete <id> <bytes>`、`relay open failed`、`relay get <id> -> <code>`。
- **模擬器＋假主機驗過兩個方向**（`scratchpad/relay_peer.py` 當另一支手機，有自己的裝置金鑰）：對方加密送來 → 模擬器約 1.5 秒取到、解開、存、ack；模擬器送出 → 10 秒連不上 → 加密上傳 → 對方解開是正確的 JPEG → 模擬器顯示「完整照片已送達：Ana」。
- 同一個分支還有：診斷記錄 direct_log（跟 iOS 同格式）、聊天直連不開麥克風（按視訊才開）、有照片在傳時背景先留 60 秒、信令 POST 失敗重送一次、acceptsOffer 舊連線 10 秒沒連上讓給新 offer（talkcore）、MAX_BUNDLE。

**iOS 要照做**（Mac）：裝置金鑰（Keychain 存私鑰）、登記 `/v1/talk/key`、DP1 加解密（先通過上面的核對資料）、10 秒 fallback、`relay_photos`／`relay_acks` 處理、APNs `photo_relay`。介面不用改（沿用照片列的狀態文字）。
**視訊／直連的中繼（TURN）**：大D的主機對外只有固定 IP、沒有網域和憑證，UDP 3478 已給 STUN。2026-12-07 使用者選「先用 IP 架一般中繼」：coturn 開 **UDP／TCP 3479**、`use-auth-secret`（主機環境變數 `DYLAN_CHAT_TURN_URL=turn:<IP>:3479`、`DYLAN_CHAT_TURN_SECRET`，不進 repo）。talkcore `DirectChatConnection.relayFromPoll` 與主機 `group_direct_poll` 現在接受 `turn:` 和 `turns:`（`?transport=udp|tcp` 可選）。內容仍是 DTLS-SRTP／DTLS 端對端加密，中繼看不到。之後有網域再換 `turns:` 5349，App 不用改。iOS 要重建 TalkCore 框架。
**還沒做：** 正式主機部署（要先問使用者）；coturn 安裝與路由器轉發（Mac 架、使用者開連接埠）；手機實機驗證。

## 視訊中繼 TURN（coturn，Mac mini；2026-12-07，Claude Mac；分支 claude/mac-turn）
**為什麼：** 朋友多半在不同網路，直連常連不上（見上一節）。使用者選「沒有網域的一般中繼」：主機對外只有固定 IP＋http、沒有網域和憑證，所以用 `turn:`（UDP／TCP），不用 `turns:`。影音本身是 WebRTC 端對端加密（DTLS-SRTP），中繼看不到內容。talkcore `relayFromPoll` 與主機 `group_direct_poll` 已在 fix/direct-photo@2e22a50 改成也接受 `turn:`。

**裝在哪：**
- coturn 4.19.2（Homebrew）。設定 `~/dylan-local/turn/turnserver.conf`、密鑰 `~/dylan-local/turn/secret`（都 600，不進 repo）。樣板與安裝腳本：`local-ai/turn/turnserver.conf.example`、`local-ai/turn/setup_turn.sh`（可重跑，密鑰沿用）。
- launchd `com.dylan.turn`（`~/Library/LaunchAgents/com.dylan.turn.plist`，開機自動、掛了自動重開）。log：`~/dylan-local/turn/turn.log`（simple-log）。
- 埠：TCP／UDP 3479（3478 已被主機自己的 STUN 用）、relay UDP 49160–49200。沒有 TLS 埠、沒有管理介面（4.19 預設不開 CLI）。
- 登入：`use-auth-secret`，帳號＝`<到期時間>:<聯絡人 id>`、密碼＝HMAC-SHA1(密鑰, 帳號) 的 base64，由主機發（talk.py，約 10～20 分鐘有效）。
- 限制：每個帳號 12 個 allocation、全部 60 個（原本 4／40 太緊：一次測試就會 486）、每條 3 Mbps、總共 40 MB/s；不轉 TCP（no-tcp-relay）。
- 不轉到內網：`denied-peer-ip` 擋 0/8、10/8、100.64/10、127/8、169.254/16、172.16/12、192.0.0/24、192.168/16、198.18/15、224/3、::1、fc00::/7、fe80::/10。
  - 已知：coturn 會讓「轉到 Mac 自己的區網位址」通過（內建行為，拿掉 allowed-peer-ip 也一樣），所以拿到中繼帳號的人可以送 UDP 到這台 Mac 自己的服務（主機 STUN、mDNS、RustDesk 等）。帳號只發給已登入的聯絡人，風險低；要完全擋需要 macOS pf 防火牆規則（系統設定，由使用者決定）。

**驗證過（2026-12-07，本機隔離）：** turnutils_uclient 用主機同樣的方式算帳號密碼：轉到公網位址 UDP／TCP 成功；兩個用戶都走中繼互傳 20/20、0 遺失；轉到路由器、Ubuntu、10.x 都被拒（403）；過期帳號、錯的密鑰被拒；另開隔離實例實際轉送資料 40/40。**還沒驗：** 從外面網路連進來（要先設路由器）、手機實測。

**使用者要做（路由器，我們不能動）：** 轉發到 Mac mini 的區網 IP：**UDP 3479、TCP 3479、UDP 49160–49200**。

**主機切換（要使用者當下同意才做）：** 在 `com.dylan.localai` 的 launchd 環境變數加 `DYLAN_CHAT_TURN_URL=turn:<對外固定 IP>:3479`、`DYLAN_CHAT_TURN_SECRET=<~/dylan-local/turn/secret 的內容>`，並部署含 relay 程式的主機（fix/direct-photo）。IP 和密鑰只放在本機 plist（權限 600），不進 repo、不印出來。

**2026-12-07 第一次跨網實測（Fold5 4G ↔ iPad Wi-Fi，主機 6994b52）後的修正**（Claude Windows）
- 中繼從沒用到：兩平台只在主機網址是 https 才帶 `?relay=1`，正式主機是 http → 沒拿到 TURN 帳密。改成 http 也要（聯絡人 token 本來就走同一條連線，帳密短效有配額）。
- 照片：通道開著但分段一直湊不齊、沒 ack → 原本只在「通道沒開」才走中繼。新增：對方已要（ready）但 25 秒沒 ack，就同時走加密中繼（直連照樣重試，先到的算；收件端用照片 id 去重）。Android `STUCK_RELAY_MS`、iOS `stuckRelay`。
- Android 診斷補：收到分段被丟的原因（不允許／聊天照片滿 100 張／格式）、最後一段到了還缺幾段、視訊 join／leave 收到、對方影像軌到了沒。
- 還在查：Fold5 看不到 iPad 影像（iPad 看得到雙方）；分段湊不齊的根因。要 Fold5 的 direct_log。
- **第二次實測（04:10，這次是側載版）**：照片 1（Fold5→iPad，直連不通）**10 秒後走加密中繼送達** ✅。照片 2（iPad→Fold5）Fold5 一直「photo decode failed」：iOS 傳的照片長邊最大 1200，Android 收件只接受 768（FoodPhotos.LONG_EDGE）→ 改成 talkcore `DirectChatPacket.MAX_RECEIVED_EDGE = 2048`。照片 3（Fold5→iPad，IPv6 直連開著）Fold5 送 14/14 分段多次，iPad 沒 ack → 待看 iPad log；新版 25 秒沒 ack 會改走中繼。
- **照片 3 的根因**（Mac 從 iPad log 找到）：Android 用 org.json 送／收直連封包，"/" 會變成 "\/"；滿的分段（12000 字 base64）跳脫後常超過 talkcore `decode` 的外層長度上限（MAX_BASE64+256）→ 靜靜丟掉，約六成的分段收不到，重送也是同樣的位元組 → 照片永遠湊不齊。Android 收件也會把收到的 JSONObject 再 toString 一次，所以 iOS→Android 也中。修正：talkcore `decode` 外層放寬到 2×MAX_BASE64+512（解析後 "d" 仍限 MAX_BASE64），加測試；Android 送出改用 `TalkP2P.sendPacketText(packet.encode())` 不經 org.json。iOS 程式不用改，要重建 TalkCore。
- 聊天照片顯示（使用者 2026-12-07）：對話裡放縮圖、點了看全圖。Android 本來就是（泡泡高度 72–190dp）；iOS 原本撐滿寬度、不限高度，iPad 上看起來像全圖 → `ChatDirectTimeline` 改成高度 72–190。
- **第三次實測後的介面修正**（使用者 2026-12-07，Android 先做，iOS 照做）：
  - 點聊天照片：改成**全螢幕黑底**、照片照比例放到最大，底部按鈕（完成／存到相簿；草稿是取消／送出）。原本是對話框，而且用 inSampleSize=4 解碼，很小。
  - 視訊畫面：改成**全螢幕**；對方的影像照比例佔滿（三人時上下各半），名字在左上；自己的小畫面在右上角 108×144、填滿裁切、疊在上面；「離開視訊」在下方。原本是對話框裡兩個固定高度的框。
  - **一對一視訊：對方離開，我也自動結束**（收到 video_leave 且聊天只有一位對方）。三人時照舊留著。
- **聊天位置改用地圖縮圖**（使用者 2026-12-07）：位置泡泡上方放 130dp 高的地圖縮圖（以位置為中心、紅點），點了開地圖 App（原本的「查看地圖」按鈕拿掉）；下面照舊顯示時間、分享狀態。Android 用 OpenStreetMap 公開圖塊（zoom 16，拼 2×2 後裁切，圖塊存 cacheDir/osm_tiles 30 天，帶 User-Agent，右下標「© OpenStreetMap」）；`ui/ChatMapThumbnail.kt`。**iOS 照做：用 MKMapSnapshotter**（Apple 免費），同樣大小、紅點、點了開 Apple 地圖。隱私：地圖服務只知道看了哪一帶的圖，看不到聊天內容。新字串「地圖」。
- 聊天照片／位置泡泡寬度（使用者 2026-12-07）：泡泡只佔自己那一邊、最寬 245（Android 原本就是 `widthIn(max = 245.dp)`）；iOS 原本照片、地圖會撐滿，iPad 上看不出是誰送的 → `ChatDirectTimeline` 內容限寬 229＋padding 8。
- **視訊邀請放進對話＋通知；視訊版面可切換**（使用者 2026-12-07，Android 先做）：
  - 主機：`POST …/msg` 新增 `kind: "video"`（沒有內容），跟一般訊息一樣推播，payload 多帶 `"k": "video"`；APNs 用 `loc-key: DYLAN_CHAT_VIDEO_INVITE`（**iOS 要在 Localizable 加這個 key**：「{名字}邀請你視訊」或「有人邀請你視訊」）。talk_test 有測。
  - talkcore：`TalkMsg.system` 不含 video；`ChatFormat.preview` → 「[視訊邀請]」；`ChatStore.sendVideoInvite(g)`。
  - Android：我**先開**視訊（不是加入別人的）→ 送一則 video；對話裡顯示卡片「{0} 邀請視訊」，對方 2 分鐘內有「加入視訊」按鈕（走跟視訊按鈕一樣的權限＋加入流程）；推播 k=video 時通知文字「有人邀請你視訊」。
  - 視訊畫面底部：「上下框／大小框」切換、「對調」、「離開視訊」。大小框＝一個佔滿（照比例）、另一個右上 108×144；上下框＝每人一格（填滿裁切）；對調＝自己變大的／自己換到最上面。等待對方時自己的畫面佔滿。
  - 舊版 App 收到 video 會顯示空白泡泡（只影響還沒更新的）。**要部署主機**（talk.py、push.py）。

## 邀請新朋友加入大D（2026-12-07，Claude Windows，分支 feature/invite-links）
使用者：新使用者不要每次都到 Mac 掃 QR；每個人都能邀請。
- **主機**：`POST /v1/talk/invite`（要 `X-Contact-Token`）→ `{"code","expires","url","link"}`，不快取。邀請碼 12 字（`token_urlsafe(9)`，跟一鍵配對連結同格式）、一次性、24 小時；config.json 只存雜湊（`invites`），每人最多 10 個有效碼（多了作廢最舊的）。`link` = `<public_url>/join#c=<碼>`。
- `GET /join`：公開、不用登入、沒有秘密的頁面。碼在 `#` 後面不會送到主機也不進記錄；頁面用 JS 組按鈕：Android「開啟大D」= `intent://pair?url=…&code=…#Intent;scheme=dylan-play;package=tw.dylan.wristai;S.browser_fallback_url=<Play 連結>;end`（沒裝會去商店），iPhone／iPad「開啟大D」= `dylan://pair?url=…&code=…`，另有下載按鈕。商店／TestFlight 公開連結放 config.json 的 `store_links`（`{"play": …, "ios": …}`），**不寫進 repo**。
- `/v1/pair` 收到不是 QR 碼的 code 會試邀請碼：裝置記 `invited_by`（邀請人的通話身分 id），回應 `via=invite`。這台裝置第一次 `/v1/talk/register` 建新身分時，主機直接讓兩人成為好友（不用再接受）。已有身分再註冊不會重加。
- **Android**：加好友視窗多一行說明＋「邀請新朋友加入大D」→ `TalkFriends.invite()` → 分享選單傳「一起來用大D：…
<link>」。Play 版收到 `dylan-play://pair` 走原本的一鍵配對（只收編入的 HTTPS 主機、已配對就不動）。
- **iOS 要照做**：加好友畫面同樣的按鈕與分享文字（strings.json 已有英韓）；`dylan://pair?url=&code=` 原本的配對流程就能用邀請碼，確認 TestFlight 新裝的 App 點了會配對、之後註冊通話身分。
- 測試：talk_test `test_invite_code_pairs_once_and_befriends_inviter`、admin_http_test `test_invite_link_pairs_new_device_and_befriends_inviter`（邀請→/join→配對一次→註冊→已是好友）。
- 還要：部署主機、在 config.json 填 `store_links`；Play 測試人員開放加入（Google 群組）、TestFlight 外部測試公開連結。

## 圓弧選單加文字、單一弧（2026-12-07，Claude Windows，分支 feature/arc-labels）
使用者轉述抱怨：「不知該按哪個」。原因：純圖示、兩圈交錯；主鈕在首頁是房子、弧上「今天」也是房子；「上一層」用的是旋轉箭頭圖示。
- 所有泡泡排在**同一條弧**（半徑 200dp，從正上方排到正側邊，等角度）。首頁層 6 顆：今天、錄音、飲食、翻譯、對話、設定；功能層：各子分頁，最後「上一層」「回首頁」（靠側邊、拇指最好按）。
- 每顆泡泡**外側（往畫面中間）有文字**膠囊（labelLarge），所在頁那顆用主色。點文字等於點泡泡；文字對無障礙隱藏（泡泡本身已有說明）。
- 主鈕：收著＝所在頁圖示＋小字「選單」；打開＝✕。
- 上一層改用 ← 箭頭（AutoMirrored ArrowBack）。
- 拖曳選取、換左右角、第一次提示圈都照舊。Fold5 外螢幕（約 344dp 寬）最遠的文字約距邊 330dp，放得下。
- **iOS 要照做**（RadialNavigation.swift）：同樣的單一弧、文字、✕、「選單」字、← 上一層。新字只有「選單」（strings.json 已有英韓）。


## 聲音裝置：收音、聲音隨時切換（2026-12-07，Claude Android，分支 feature/audio-route）
使用者要「輸出與輸入裝置可以靈活切換，選擇要簡單」，並特別問「收音麥克風收音、朗讀用藍牙」可不可以 → 可以，這是主要情境。

**規則在 talkcore `AudioRoute.kt`（iOS 直接用）**：`AudioKind`（PHONE、EARPIECE、WIRED、USB、BLUETOOTH、HEARING_AID）、`AudioDev(kind, name)`（key＝`種類:名稱`，存「上次選的」）、`AudioScene`（RECORD、TRANSLATE、CALL、READ）、`AudioPick`（收音、聲音各一個 key；null＝自動；全部情境共用）。
- `choose()`：自動收音＝USB > 有線 > 手機（**藍牙麥克風不自動選**，電話音質）；自動聲音＝藍牙 > 助聽器 > 有線 > USB > 手機喇叭；聽筒只在通話列出。藍牙麥克風 → 聲音拉到同一副耳機（`btCall`）。通話中聲音走藍牙 → 收音也用那副耳機。選的沒連著 → 自動挑一個，`inputMissing/outputMissing`，`fallbackNote()` 提示一次。
- `select()`：使用者點的那一邊優先，跟另一邊衝突就把另一邊改回自動（點藍牙麥克風 → 聲音改自動；收音是藍牙時點喇叭 → 收音改自動；通話點藍牙聲音 → 收音改自動）。
- `reactToNew()`：裝置剛連上，自動選到它 → SWITCHED（提示「已切換至…」）；錄音或翻譯中連上藍牙麥克風 → ASK（按鈕下面問「要改用…收音嗎？」）。
- `label()`、`summary()`（按鈕上的「🎤 X · 🔊 Y」）。測試 `AudioRouteTest`。
- 舊設定 `mic_source=car` 第一次讀時搬成 `bluetooth:*`（任何藍牙麥克風）。

**Android**：`AudioRoutes.kt`（列裝置、插拔監聽、存選擇、套用）、`ui/AudioRouteUi.kt`（`AudioRouteButton`、`AudioRoutePanel`）。
- 按鈕位置：錄音卡（開始前、錄音中）、即時翻譯（開始／停止下面）、通話畫面（下方圓鈕上面）、首頁右上的麥克風／耳機圖示（點了開面板）、設定「聲音裝置」卡（取代舊的手機／車上藍牙）。
- 面板：收音、聲音兩排 chip，「自動」＋連著的裝置；實心＝使用者點的，✓＝自動挑的；點過但沒連著的顯示「…（沒連著）」。
- 錄音：AudioRecord 用 `setPreferredDevice`；藍牙走 VOICE_COMMUNICATION＋`setCommunicationDevice`。用到一半換 → 重新指定，錄音不中斷；報告 `Meeting.mic` 接「;秒數=代碼」，「基本資料」顯示「1:35 換成 手機」（代碼：phone、usb:名、wired:名、car:名:取樣率）。
- 只翻譯：使用者指定了麥克風（Android 13+）→ 自己開 AudioRecord 餵給辨識器（`LiveCaptions.State.ownMic`，走跟「錄音中翻譯」同一條 pcm 路），台語經主機也一樣；換了選擇會用同樣語言重開。沒指定 → 照舊由辨識器自己開麥克風。
- 朗讀（`Speaker`）：選了聲音裝置、或接著 USB 音訊（收音麥克風的接收器常把聲音搶走）→ `synthesizeToFile` 再用 MediaPlayer `setPreferredDevice` 播；其餘照舊直接念。
- 通話（`TalkAudio.Route.apply(force)`）：`setCommunicationDevice` 用選的聲音（喇叭、聽筒、耳機）；非藍牙時麥克風也 `setPreferredDevice`。面板換了 → 立即重設。
- 驗證（模擬器）：面板開關、自動／指定切換、舊設定搬家與「（沒連著）」、只翻譯用自己開的麥克風（輸入執行緒有在跑）、錄音中換設定不中斷、報告記 `phone`、指定喇叭時朗讀走音檔＋MediaPlayer。**沒驗（模擬器沒有）**：真的 USB 收音麥克風、藍牙耳機（A2DP／SCO 切換、插拔提示）、通話中切聽筒／喇叭、錄到一半真的換裝置的報告記錄 → 要在 Fold5 實測。

**iOS 照做（Mac）**：重建 TalkCore 框架，規則用 `AudioRoute`。列裝置用 `AVAudioSession.availableInputs`＋`currentRoute.outputs`；收音 `setPreferredInput`；選了收音麥克風（非藍牙）時 category 選項**拿掉 `.allowBluetooth`（HFP）只留 `.allowBluetoothA2DP`**，藍牙才不會搶麥克風（LiveCaptions.swift 現在用 `.allowBluetooth`）；喇叭／聽筒 `overrideOutputAudioPort`；藍牙等輸出 iOS 不能用程式指定 → 面板的聲音那排點藍牙時顯示 `AVRoutePickerView`。插拔用 `routeChangeNotification`。字串已在 strings.json。

**補充（同日，使用者的裝置：耳機、手機、手錶、藍牙喇叭、USB 收音麥克風、其他藍牙聲音裝置）**
- 通話不列藍牙喇叭：`outputsFor(CALL, outputs, inputs)` 只留有同名藍牙麥克風的（耳機、車上）；通話中選過喇叭 → 自動、提示一次。錄音、翻譯、朗讀照樣能選藍牙喇叭（例如收音麥克風收音、藍牙喇叭放譯文給對方聽）。
- 藍牙麥克風把聲音拉到「同名」的耳機；名字對不上時只有一個藍牙輸出才用它，不會挑到藍牙喇叭。
- 手錶是收音的一個選項（`AudioKind.WATCH`，`inputsFor` 只在沒在錄音／翻譯／通話時列出，自動永遠不選）：選了手錶，錄音按鈕變「用手錶錄音」，按了手機送 `PATH_WATCH_REC_CMD`（start／start_food／stop）。手錶在背景不能開麥克風（系統限制）→ 手錶 `WatchRecRequest` 震動＋通知「點一下開始錄音」，點了用 `PendingIntent.getForegroundService` 開 `RecordingService`，錄完照舊傳回手機。翻譯、通話選了手錶也照自動用手機，不提示。手錶連線用 CapabilityClient 監聽。
- 兩個藍牙輸出同時連著（耳機＋喇叭）：朗讀照選的 `setPreferredDevice`；Android 一般同時只有一個藍牙在出聲音，三星「雙重音訊」時能不能指定要 Fold5 實測。
- **沒驗**：手錶通知與開始錄音（沒有手錶模擬器）、藍牙喇叭／耳機實機行為。手錶 App 要重裝才有新指令（要使用者同意）。

## 聊天加強：回覆、表情回應、已讀、語音訊息、搜尋、照片牆、AI 重點、置頂／靜音（2026-12-07，Claude Windows，分支 feature/chat-plus）
使用者：「你參考 line 與 kakao 的界面，我要比他們好用」→「我相信你，一次做三批吧」。
- **主機**（talk.py／server.py，要部署）：
  - text／sticker／voice 可帶 `re`（被回覆那則的 seq，不存在就忽略）。
  - 新 `kind: "voice"`：`text`＝聽寫的字、`lang`、`dur`（1～300 秒）。不傳聲音檔，對方看字＋翻譯，可按「唸出來」。
  - `POST /v1/talk/groups/<gid>/react {seq, emoji}`：emoji 只收 👍 ❤️ 😂 😮 😢 🙏，空字串＝取消；存在群組的 `reacts` `{"seq": {成員id: emoji}}`。
  - `POST …/read {seq}`：我看到第幾則，只會往前、最多到 g.seq；存在 `reads` `{成員id: seq}`。
  - react／read **不是訊息**：不加 seq、不算未讀、不推播；但會叫醒等待中的長輪詢（group_ver）。群組 JSON 多 `reads`、`reacts`。
  - 測試：`test_chat_replies_voice_reactions_and_reads`、`test_group_poll_wakes_on_reaction`。
- **talkcore**：`TalkGroup.reads／reacts`、`TalkMsg.re／dur`（存檔也有）；`ChatFormat.reactions／myReaction／readCount／search／transcript／REACTIONS`、`readLabel`（一對一「已讀」、群組「{0} 人已讀」）、`quote`（「原訊息已不在」）、`duration`（0:07）、voice 預覽「[語音] …」；`ChatStore.react()`、打開聊天室與每次長輪詢回來時 POST read（同一則不重送）、`sendQueued(..., re, dur)`；voice 跟 text 一樣翻譯。
- **Android 畫面**（`ui/ChatPlusUi.kt`、`ui/TalkGroupsUi.kt`）：
  - 長按訊息 → 選單：上排 6 個表情、回覆、複製、唸出來、收回（自己的）、刪除。
  - 泡泡下方表情膠囊（emoji＋人數，我按過的有框；點了切換）。
  - 回覆：輸入框上方「回覆 名字：內容」＋✕；送出的泡泡上方有引用框，點引用跳到原訊息。
  - 自己最後一則旁邊顯示「已讀」／「N 人已讀」（時間上方）。
  - 輸入列：＋（照片、位置）、輸入框、☺ 貼圖、右邊有字＝送出、沒字＝麥克風（語音訊息：系統語音辨識、即時顯示、說完按送出；台語／客語用國語辨識）。
  - 語音泡泡：🎤 語音 0:07 ▶ 唸出來＋文字＋翻譯。
  - 標題列 🔍 搜尋：搜原文與翻譯，↑↓ 跳、目前那則有黃框、顯示 1/3。
  - ⋮ 選單（一對一也有）：「照片與位置」（照片格子＋位置清單，點了看大圖／開地圖）、「AI 整理重點」（最後 150 則用大D的主機 `/v1/chat/completions`，沒連主機就用設定的 AI；用介面語言回）。
  - 聊天清單：長按 → 置頂／取消置頂、關閉通知／開啟通知；置頂排最上面有 📌、靜音有 🔕、未讀數變灰、不跳通知（照片邀請照跳）。存在手機（prefs `chat_list_prefs`），不上主機。
- 模擬器驗過（假主機＋Ana 帳號）：清單置頂／靜音、語音預覽翻譯、回覆引用、語音泡泡、長按選單、❤️ 送到主機、對方 👍 與「已讀」出現、搜尋跳轉、照片牆。AI 整理在 Windows 假主機沒有 mlx_lm 會顯示錯誤（真主機有）。
- **iOS 要照做**：同樣的主機 API、talkcore 已共用（重建框架）；畫面照上面清單做，字串都已在 strings.json（en、ko）。
- 舊版 App 收到 voice 會當文字顯示（有 text），收到 re 不顯示引用；不會壞。
- **聊天室版面整理（同一分支，使用者「依照你認為的優解做」）**：
  - **共用排版規則** `ChatFormat.layout(List<RowSpot>) → List<RowLayout(first, showTime)>`（talkcore，有測試）：一串的第一則（同一人 3 分鐘內）才有頭貼、群組名字、泡泡尖角；同一人同一分鐘連續的只在最後一則顯示時間，已讀跟著時間顯示；系統訊息自己一列、前後斷開。照片、位置也算一列（from＝sender，自己的用 me）。**iOS 的 ChatDirectTimeline 要改用這個**，不要自己判斷。
  - Android 拆檔：`ui/ChatMessageRow.kt` ＝ `ChatTokens`（泡泡最寬 260、照片 230、頭貼 36、圓角 18／尖角 4、串內間距 2、新串 8、照片圓角 14、聊天室底色不透明度 0.94）、`MessageRow`（左右對齊、頭貼名字、時間＋已讀貼泡泡底邊、下面放表情膠囊／傳送狀態）、`MessageContent`（依種類畫）、`SystemLine`、`bubbleShape`。原本的 `GroupMsgRow` 拿掉。
  - 畫面修正：聊天室底色蓋住首頁裝飾背景（台灣點陣、梅花）；**拿掉每則旁邊的 ⋮**，長按是唯一操作入口（文字、已收回的也能長按刪除；照片長按開刪除／收回）；時間緊貼泡泡；照片沒有外框，固定寬 230、照原比例（0.66～1.8 之外裁切）、圓角；「完整照片已送達」只在還有人沒收到時顯示；傳送中／失敗顯示在時間的位置，重傳／取消在泡泡下面。
  - iOS 照做：同樣的尺寸、時間位置、不放 ⋮、照片無框。

# WristAI 交接文件

- Mac 整合照片分段回覆與 TURN 時，直連 GET 同時保留 photo_status 與依請求回傳的短效 relay，使用既有 no-store 支援。隔離測試均通過，正式主機未更新。

- Mac 將 65f2a54 的 TURN 路由套到現行 Mac 主機副本時，必須一併套入 139c09f 的 Handler._json no_store 支援。只套 TURN 路由會讓直連 GET 回 HTTP 400。隔離 HTTPS 回歸同時確認原呼叫、兩個成員可取不快取的短效憑證，以及非成員拒絕。
- 主機 `POST /v1/talk/groups/<gid>/photo-status` 回報縮圖和接收選擇；完整照片仍以收件端寫入後的 ACK 為準。iOS 僅通知擴充顯示縮圖時尚未回報，主 App 取得照片邀請後才回報縮圖。自動接收維持預設開啟。

- 照片分兩階段：共用 photo_offer（含最多 2,400 字元的低解析縮圖）、photo_ready（收件裝置允許完整圖）、photo_fetch（點通知後要求喚醒的已授權對端）、既有 photo/ACK。自動收完整照片預設開啟。兩種模式的照片邀請都發可見通知；開啟時背景授權、完整圖可到收件端，關閉時完整圖留在發件端，點通知只開縮圖；明確點下載才允許指定聊天室／發件人／照片。可稍後、拒絕，下載中可取消。發件端收到 ready 前不送完整圖；通知不代表已取得檔案。主機只暫留邀請識別資料最多 24 小時，不存縮圖或完整圖；縮圖由 APNs/FCM 與 WebRTC 傳遞。發件端需可執行或能被系統喚醒；舊端沒有 ready，須與新版一起測。本次不安裝、不上傳商店。

- 照片直連候選版：Fold5 記錄 ICE 曾 CHECKING、FAILED、CLOSED。iOS 已在獨立分支套用 Android c7c5052 共用 `DirectChatConnection` 規則。iOS SDK 背景執行預算仍由系統控制。Mac 需重建 TalkCore.xcframework 並使用獨立 DerivedData 建置。實機以同功能版 1.1.409 先同 Wi‑Fi 再測 Wi‑Fi／4G，兩端記錄 ICE 狀態與照片 ACK。

- iOS 1.1.408 對照 Android 75400e0：聊天照片保留比例並使用卡片內容寬度，短按預覽，長按與縮圖右下方三點共用操作。聊天訊息、群組頁首與錄音詳情共用 48×48 pt 三點按鈕，群組通話間隔 10 pt。錄音分享、匯出、存到 Notion（適用時）、刪除均在更多選單。沿用 407 的聊天重傳、取消、本機刪除、收回及匯出契約。

## iOS 1.1.407 個人候選

- 文字與貼圖持久保留原送件 ID，失敗在同列重傳，使用新版主機去重；已送出後可收回。待傳照片與當下位置可在原列取消，已出網的收據可繼續更新。照片及文字／貼圖可從本機訊息列刪除或由原發件人收回。已收回照片不顯示預覽，收回事件依發件人及照片 ID 套用。
- 收件照片支援單張與多選匯出至系統相簿。照片與訊息選單採 48 pt 觸控目標；Android 後續 1.1.408 的全頁選單細節未納入此版。
- 沿用 Windows 4b90d90 共用 ChatStore／TalkModels。主機已部署 Mac 合成候選 a1158f4，保留照片 APNs／FCM 喚醒。維持 iOS 16.0。符合作品版號與簽章，實機互通和完整 UI 操作仍待驗。

## iOS 1.1.403 候選

- 聊天時間軸合併既有文字及貼圖、照片、當下位置和連續位置。選照片先預覽並確認。30 秒內等收件回執；失敗重傳用同一 ID、時間和本地照片。當下位置同樣單筆入列並依 ACK 更新。連續位置以 session 更新原列，可從列內停止，位置列保留最後一次更新。
- iOS 背景照片由一般 APNs `background` 通知帶聊天室、照片 ID、發送及接收身分。系統給予背景執行機會時，只嘗試接收該已知聊天室的指定照片，寫入後傳 ACK 並加未讀，點通知定位照片。共用主機路由相容 Android FCM，VoIP 保留來電。iOS 主動關閉 App 或系統延後推播時，仍須回聊天室直連或由原列重試。
- 共用 DirectChatPacket 從 Windows 77b6e87 同步。最小 iOS 16.0，個人測試分支；主機改動留在候選分支，背景推播實機及畫面流程待驗。

## iOS 個人候選 1.1.401（2026-12-05）

- iOS 用獨立一般 APNs token 收聊天通知。VoIP token 只收來電。訊息 payload 帶聊天室、收件身分及流水號，通知不顯示聊天內容。前景比對既有已讀及流水號，點通知開聊天室，讀取時清除已送達通知。使用者可從對話設定啟用。
- iOS 的來電與訊息各可選預設或大D內附提示音，內附音可試聽，背景播放交由 CallKit／APNs。好友列可編輯名稱，提供取消、儲存與鍵盤完成。
- iOS 使用 TalkCore 的 DirectChatPacket。照片重編碼 JPEG、保存在裝置，收到 ACK 才解除收件人待傳。定位前景 15 分鐘，使用主機分享名額，座標走直連。小型視訊需各人自行加入才開啟相機與麥克風；離開聊天室或切背景會停止。WebRTC 預協商影音時使用手動音訊，避免開通資料通道前取用音訊裝置。
- iOS 最低 16.0。模擬器已啟動，並以兩個獨立 iOS Simulator 端點測到含影音協商的資料通道可傳封包。簽章實機編譯通過。已部署主機一般 APNs 相容層，部署備份 `~/dylan-local/backup-ios-chat-401-20261205-002852`，HTTP 健康檢查通過。iOS 實機 APNs／相機／音訊及 Fold5 互通待驗。
- 照片分兩階段：共用 photo_offer（含最多 2,400 字元的低解析縮圖）、photo_ready（收件裝置允許完整圖）、photo_fetch（點通知後要求喚醒的已授權對端）、既有 photo/ACK。自動收完整照片預設開啟。兩種模式的照片邀請都發可見通知；開啟時背景授權、完整圖可到收件端，關閉時完整圖留在發件端，點通知只開縮圖；明確點下載才允許指定聊天室／發件人／照片。可稍後、拒絕，下載中可取消。發件端收到 ready 前不送完整圖；通知不代表已取得檔案。主機只暫留邀請識別資料最多 24 小時，不存縮圖或完整圖；縮圖由 APNs/FCM 與 WebRTC 傳遞。發件端需可執行或能被系統喚醒；舊端沒有 ready，須與新版一起測。本次不安裝、不上傳商店。

- Android 照片與當下位置待傳時，原列提供「取消傳送」，失敗時並列「重傳」。取消標記先原子寫入本機，再停止照片分片／背景 WorkManager 或位置重試。已送進網路的資料仍可能收到確認，各收件人確認後照常更新。連續位置維持「停止分享」。既有記錄缺少取消欄位時視為未取消。iOS 需依相同規則接入；文字／貼圖目前直接提交主機，待加入有識別碼的本機送件佇列。

- 主機 `POST /v1/talk/groups/<gid>/photo-status` 記錄實際縮圖回覆及決定（requested、paused、declined）；拒絕是該邀請的終態。直連訊號 GET 對發件者透出各收件人的狀態。完整照片仍以收件端寫入後的資料通道 ACK 為準。iOS 僅通知擴充顯示時不宣告縮圖回覆，主 App 收到或開啟訊息後才能回報。自動接收預設 true，維持舊行為。

## Android 大D的主機首次連線

- Android 內測建置可用未入庫的 Gradle 參數 `dylanDefaultHost` 指定隔離主機的公開 HTTPS DNS origin，設定頁先填該位址；已配對裝置繼續使用保存的來源與裝置授權。建置只放位址。
- 管理者用原有主機認證呼叫 `POST /v1/devices/setup-code` 取得既有的十分鐘一次性配對碼，回應不快取。以 URL 編碼的 HTTPS origin 與配對碼組成 `dylan-play://pair?url=…&code=…`（側載包用 `dylan-local`），私下給本人。不公開連結或憑證，不記錄完整邀請。單點連結在 App 直接交換可撤銷的 Keystore 裝置授權，不要求手填、不跳設定。App 只接受編入的 origin、拒絕 HTTP 或重新導向；有既有配對時保留。舊 QR 流程可照常使用。
- Mac 待確認隔離 HTTPS DNS、部署主機端、使用該 origin 建 Play 候選版並驗證本人 Fold5 的首次開啟邀請。只從商店開 App 時無法知道該裝置是否獲授權，仍需這個一次性邀請。沒有在 App 放共用或正式存取碼。

## Fold5 與 iPad 照片連線診斷

- Fold5 側載 1.1.408 已收到 iPad 文字，實機照片雙向未見送達，Fold5 原列多次失敗。Fold5 WebRTC 日誌出現 ICE CHECKING、FAILED、CLOSED，沒有觀察到 CONNECTED。遇到這種狀態先驗兩端在同一個 Wi‑Fi 且都開啟同個聊天室，再測不同網路，區分協商與 STUN／NAT 可達性問題。既有主機只提供信令及 STUN。
- Android 將 ICE 等待與失敗重試分開。ICE 未完成會保留最多 32 秒，確認失敗可提前重試（至少 3 秒間隔），同時發 offer 使用現有身分順序解衝突。照片發送 45 秒、背景收件 55 秒。移除 15 秒固定重開。Mac 需將 iOS `ChatDirect.swift`／`TalkP2P.swift` 接到 talkcore `DirectChatConnection` 的相同規則，管理 ICE failed 與 disconnected 狀態，再用同版互測。此修正保留端到端直連，網路間無可用路徑時仍可能無法傳送。

- 1.1.409 雙實機重測仍失敗。iPad 與 Fold5 的 ICE 都停在 CHECKING／FAILED，主機照片喚醒和信令 API 回 200，Windows 可收到同一主機的 STUN binding reply。故障位於兩端資料路徑，尚無證據可區分 NAT、Wi‑Fi 隔離、或候選路徑過濾。
- 隔離內測加入可選 TURN/TLS 路徑。用支援 TURN REST auth 的獨立 coturn（建議可達的 TCP 443）配置 relay quota 與使用範圍。大D測試主機以私有程序環境設定 `DYLAN_CHAT_TURN_URL`（`turns:<DNS>:<port>?transport=tcp`）和 `DYLAN_CHAT_TURN_SECRET`。僅對既有聊天室成員及指定查詢回暫時憑證；客戶端只用 HTTPS 對話來源索取，保留既有 STUN。候選由 WebRTC 選擇，照片仍用原本的加密資料通道和 ACK，大D的主機只提供信令和暫時憑證。需由 Mac 配置隔離 HTTPS 入口與獨立中繼，重建 iOS framework，驗收時分別檢查同 Wi‑Fi 直連及阻斷直連的 TURN/TLS 傳送。現場 HTTP 來源與未配置環境不會啟用。

- Windows 隔離測試以 Pion TURN/TLS 和兩端 aiortc 強制 relay-only，驗證現行主機 HTTPS 回應的憑證可建立資料通道、傳送測試圖且收到 ACK。兩端連線 SDP 僅含 relay 候選。此測試驗證協定和主機憑證，下一個驗收點是實機可達的 TURN/TLS 與雙平台所裝同功能版。

## 個人裝置更版第二輪

- 使用者已確認照片照常背景接收並發未讀通知，下載是把已收到的單張或多張照片匯出到手機相簿。Android 1.1.404 支援這兩個入口。
- Android 1.1.407 個人候選版：文字、貼圖先入本機聊天室佇列，尚未提交前或失敗後可以取消，失敗可原列重傳。網路請求進行時會等回覆，避免把主機已接受的訊息當作取消；若回覆遺失，重傳用同一個 32 碼訊息 ID，由新版主機按聊天室與發件人去重。
- 文字、貼圖與照片的「⋮」選單提供「刪除」，只從這台裝置的聊天室移除。自己已送出的文字、貼圖和收到送達回覆的照片可「收回」，原訊息列顯示「已收回」。已匯出至相簿的檔案照常保留。收回照片時停止尚在等待的傳送。 Android 1.1.408 將照片選單放在縮圖下方右側，圖示 20 dp、觸控區 48 × 48 dp。縮圖使用訊息卡內容寬度，保持照片比例；短按預覽，長按開同一選單。 聊天訊息、群組標題及錄音詳情的三點按鈕共用 48 dp 觸控元件，群組頁首和通話鈕間留 10 dp。
- 主機契約：原 POST /v1/talk/groups/<gid>/msg 可加 client，回原有 seq；POST /v1/talk/groups/<gid>/recall 接受 seq 或 photo。文字／貼圖只允許原作者，主機清除原文或貼圖代號並追加排序事件 kind=recall、who=msg:<seq>。照片只記錄發件人與 who=photo:<id>，由接收端依發件人與 ID 套用。talkcore 清除原文及快取翻譯。Android 記住已同步的照片收回標記，排除於預覽和多選。收回同步走現有長輪詢與重開同步，主機受既有聊天保留上限（最長 7 天及每組訊息量）約束。
- Mac 接手：先更新測試用大D的主機，再重建 TalkCore.xcframework。iOS 仍須接入原列選單、持久送件佇列及照片收回；iOS 16 維持。

- Android 1.1.403 起照片與位置混入同一個訊息時間軸，點照片先選圖並確認送出。失敗的照片或當下位置在原訊息按重傳，沿用本機識別和原排序。當下位置以直連封包傳送，收件寫入後回覆；連續位置用同一分享識別就地更新一列，可從該列停止，結束後保留最後位置。照片通知點開會定位到聊天室中的照片。

- Android 1.1.402：文字與貼圖沿用既有聊天同步及未讀推播。照片另以僅含 ID 的 FCM 喚醒接收端，手機在 WorkManager 的短時任務嘗試 WebRTC。發送方和接收方的前後景任務在同一聊天室共用單一信令輪詢。收件手機寫入後回覆收據，才會跳未讀照片通知，點通知開照片清單。
- 照片每個收件者以 ACK 判定「已送出」。30 秒內顯示傳送進度，未收到 ACK 顯示「無法送出」，原照片留在發送端供重試。無網路或無法建立直連時不把照片改傳主機，FCM 實機背景喚醒仍待部署後驗證。

- 第二、三輪合做 Android 1.1.401。聊天室「照片」的 JPEG 重新編碼移除 EXIF，經 WebRTC 直連分塊，每個收件者寫入後回 ACK。待傳照片留在發送裝置，雙方開啟該聊天室時重試。照片與收件狀態只存在裝置。
- 「即時位置」每人各自選擇、預設 15 分鐘；主機只核發 25 秒可續期的分享名額，最多四人。裝置約每 10 秒檢查移動，靜止約 30 秒傳一次，位置與更新時間走資料通道。逾 45 秒沒更新顯示過時，離開畫面、切背景或到期停止。新版 Android 將舊的單次位置發送入口換成這個直連入口；既有訊息仍可閱讀。
- 視訊支援兩或三人成員的前景聊天室。各人自己按加入後才開鏡頭與麥克風，WebRTC 只對同樣已加入的成員送影音，不錄影、不經主機。尚未做跨室或背景響鈴，無 TURN/SFU 中繼。加入視訊不影響既有遠距語音通話功能。
- 新版主機的 `/v1/talk/groups/<gid>/direct` 信令短期放記憶體，只允許現有成員；`location-slot` 只記名額，不接收座標。共用 `DirectChatPacket` 定義手機間封包。現階段只建置 Android，本人真機與 iOS 待後續驗證。

- Android 聊天通知使用獨立 FCM 資料訊息。主機只送給支援的其他成員，推播只帶聊天室、收件身分與流水號，通知不顯示內容。Android 依既有已讀值及流水號去重，背景暫停聊天室標讀；點通知打開該聊天室並沿既有讀取流程清除通知。iOS 需另接一般 APNs，VoIP token 保留給通話。
- Android「對話 → 設定」用系統選音器分別試聽、設定及恢復預設。來電與訊息分開使用通知頻道，系統決定播放、勿擾及權限。主機部署與 Fold5 實際 FCM／鎖屏待驗。

- 未讀訊息通知沿用共用聊天未讀狀態。私訊與群組都要驗證前景、背景、鎖屏、去重、開啟對應聊天室與清除已讀；來電通知維持自己的流程。
- 設定提供來電鈴聲與訊息通知音兩個獨立選項。可試聽、回預設並保留選擇，平台原生鈴聲與通知限制由 Android 與 iOS 各自實作及驗證。

## 個人裝置更版第一輪（Android）

- Windows 在獨立 worktree 的 `codex/android-owner-round1` 以 `c7245e0`／`5b44be3` 為基準。Android UI 與共用斷句由 Windows 先做，iOS 名稱鍵盤、返回及框架重建交 Mac，其他 Claude 工作樹維持各自範圍。
- 好友頁自己的名稱旁新增編輯入口，用既有 `talk_name` 與上線同步。首頁圓鈕改為 94% 不透明加描邊，第一次顯示時短暫呼吸，系統停用動畫時短暫顯示靜態描邊。
- 接續 `3cf1d60`／`f74b002`：Android 13+ 請求低延遲原生標點，既有語音引擎仍可回傳單筆。共用 `CaptionChunker` 優先切出第一個完整句子，保護小數與常見縮寫。文字及有聲時間都穩定 1.1 秒才以停頓提交。若定稿只補句尾標點，更新原字幕行並避免重複送譯或朗讀。固定音檔、引擎回改字詞、跨裝置與首段延遲仍待真實辨識服務比對。
- 主機目前以短效配對碼或配對密碼交換可撤銷的個別裝置憑證，Android 以 Keystore 保護存取碼。要免手動輸入可沿用短效配對連結；要在首次啟動零操作，仍需指定隔離主機和專屬裝置的核發交付方式。禁止在候選包內放正式憑證。
- Drive 既有 Google 授權流程使用 `drive.file`。Fold5 側載包與 Play 包分別使用既有側載及 Play 套件／簽章；是否已在 Google Cloud 登記與測試帳號授權，須以該 Console 和實際帳號核對。

## iOS 對應 Fold5 圓弧與遠距好友介面（2026-12-04）

- 手機導覽維持 iOS 16.0。圓弧與三個 Hub、遠距對話共用既有頁面與選擇值。功能與子分頁可逐層回上一層、保留畫面，房子可回主頁；換角落由設定或橫拖主鈕。使用 SF Symbols、UIKit 觸覺回饋和 Reduce Motion。
- 首頁右上用 WatchConnectivity 既有狀態和 AVAudioSession 路由顯示手錶、耳機、麥克風。iOS 耳機圖示反映目前音訊路由。
- 遠距「我的」從對話圓弧齒輪進入；好友操作在同一列。群組預設收合，搜尋群組可獨立切換。現有使用者先前保存的群組展開偏好保留。
- 好友 QR 用 Core Image 高錯誤修正及既有 Logo 資產，沿用 AVFoundation QRScanner。掃到合規 ID 只填欄位，仍需確認邀請。UIKit 分享使用 PNG，另附 ID。模擬器相機顯示不可用。
- 共用的遠距對話邏輯沿用 talkcore。未修改 Android 功能程式或正式環境。

## Android 遠距對話好友清單

- 好友清單頂部一列放小頭像、名稱、搜尋及加好友。搜尋欄在同列展開，關閉清空查詢。群組預設收合、整列標題可切換，搜尋時顯示符合的群組並可另行收合。

## Android 首頁頂部排版

- 三種裝置圖標固定位置，以綠點表示連線、灰色斜線表示未連線，錄音中的麥克風另加主題色底。輔助使用會讀出裝置及狀態，點圖標可查看詳情。

- 快錄和總覽共用日期與右上裝置狀態。音訊裝置連線由 Android 回呼更新，麥克風用實際手機錄音路由判斷使用中；切換收音來源會短暫提示。耳機圖標表示 Android 偵測到可用裝置。裝置名稱和手錶電量只在點開時顯示。

- 快錄及總覽讓問候內文使用整行。英文長句與較大系統字級可換行，快錄設定鈕與日期排在同一行。今日回顧的統計說明可換行，並對齊同排卡片高度。

## Android 掃 QR 碼加好友

- QR 碼中央使用大D既有的圓形標誌，縮圖、放大和分享共用同一張圖。使用高等級錯誤修正，中央徽章含底色只佔五個模組寬，保留定位角與白色留邊。

- 頁首及對話設定的「我的 ID」顯示 QR 碼縮圖。點 ID 或縮圖開啟共用放大畫面，可用系統分享 QR 的 PNG 與 ID 文字。

- 遠距對話 → 好友 → 加好友。用 Google Play 服務掃 QR 碼，讀到 8 碼英數好友 ID（可在中間帶連字號）就填入原欄位。仍要點「加好友」才送出，對方接受後才成為好友。只有已取得 ID 才可顯示「我的 QR 碼」。QR 內容是原本的公開好友 ID，邀請通話連結則走既有的通話邀請入口。

## Android 圓弧主鈕

- 子分頁點逆時針箭頭回到功能層選單時，保留目前分頁內容。再點一次回到首頁選單，弧內房子可直接回首頁。

- 遠距對話的個人資料、語言與播放設定從對話圓弧的齒輪進入，沿用原設定內容。好友頁的個人資料摘要保留顯示，頁首保留可分享的 ID。

- 圓弧展開與收合均顯示所在位置圖標。主頁或功能層用該頁圖標，子分頁層用子分頁圖標。點主鈕切換展開與收合，回首頁仍由弧內房子圖標操作。

## Android 麥克風與辨識中控（2026-12-03）

- 硬體收音用 `MicrophoneControl` 獨占租約。手機錄音與飲食共用 PhoneRecordingService；遠距對話的原聲由 TalkAudio 持有；獨立翻譯（含大D的主機台語）持有自己的租約。同時錄音翻譯、遠距對話字幕只收指定來源提供的 PCM。離線音檔轉錄及語言能力查詢使用各自的音檔或查詢介面。
- `RecognitionRounds` 由主執行緒管理輪次與重開資格；每輪只結束一次，停止取消舊工作，延遲回呼依輪次忽略。音訊位元組綁當輪輸出管線。連續錯誤三次依既有線上辨識偏好換引擎。即時對話只處理最終降級，重建由 LiveCaptions 單獨負責。
- 偵測到的聲音結束 4 秒或一輪持續 8 秒無文字進度會在背景嘗試重連，未就緒 8 秒也重連。重試狀態與錯誤碼留在診斷紀錄。字幕停止時才顯示可採取的下一步，錄音仍在進行時明確告知。門檻以原音能量（外部 PCM）或系統回呼判定，仍須以實機驗證。重連保留已顯示字幕及手機錄音。
- 單元測試涵蓋重複結束、舊回呼／重啟、一般安靜、短句後無結果、持續有聲無字幕及租約互斥。Fold5 密集發話、鎖屏、藍牙切換、錄音與通話互切尚待驗證。
- PCM 補餵實驗：外部收音按連續位元組位置放進每次字幕工作階段的記憶體緩衝（16 kHz 單聲道 PCM 最多 12 秒）。關閉辨識 pipe 時仍可收原音。未定稿輪次故障後從舊起點重餵可用資料，已定稿則從未寫入 pipe 的位置接著送。超過容量從最舊仍可用的位置接續，缺口留在診斷紀錄。pipe 寫入位置是本機進度，系統辨識器沒有提供聲音與輸出文字的精確對應。因此已定稿輪內送進 pipe 但尚未轉成文字的尾段仍可能遺漏。重播不影響遠端原音播放，以 Fold5 實際辨識與通話驗證為準。
- 譯文朗讀：Speaker 在加入 TTS 佇列前發佈新的播放世代。純翻譯的辨識器在播放時關閉，舊世代的暫時／定稿／重開回呼都不採用。播完 300 ms 後恢復。手機原音檔持續錄，手機字幕及獨立台語辨識避開朗讀時段。此版本手機喇叭朗讀時講的話可能要等朗讀結束再說，尚未導入全雙工回音消除。

更新：2026-11-17

## 一句话

**預設（使用者手機 Galaxy Z Fold5）：** 手錶按「錄音」→ 停止後錄音自動傳到手機 → 轉成 m4a 存進三星「錄音機」（`Recordings/Voice Recorder/`）→ 通知「點此開啟錄音機」→ 使用者在錄音機按「轉錄」「摘要」，由 Galaxy AI 處理。

**自動報告（有填免費 Gemini API Key 時，優先）：** 存進錄音機之後，再把錄音（16kHz/32kbps m4a）上傳 Gemini Files API → Gemini 直接聽錄音，一次產出報告 + 分說話者逐字稿 → 推摘要回手錶 + 手機通知「會議報告完成」。上傳的檔案用完立刻刪除。模型 `gemini-3.8-flash`，額度用完（429）自動改用 `gemini-3.5-flash-lite`。不需要手機的語音辨識，也不限 Android 13。

**選用（只填 Claude API Key 時）：** 系統語音辨識 → Claude 整理報告 → 摘要推回手錶。

### 為什麼不直接呼叫 Galaxy AI（2026-11-17 調查）
- 三星沒有開放 Galaxy AI 給第三方 App 呼叫的公開 API。
- Google ML Kit GenAI（Gemini Nano，免 Key、離線）只支援 S25 / S26 / Z Fold7 / Flip7 之後的機型，**Z Fold5 不在名單**。
- 所以在 Fold5 上用 Galaxy AI 的唯一方法是交給三星自己的「錄音機」App（Transcript Assist，支援繁中、分說話者、摘要需登入三星帳號）。每場會議要在錄音機手動按兩下。
- 若之後換到支援機型，可改用 ML Kit GenAI Prompt API（`com.google.mlkit:genai-prompt`）做全自動離線報告。

## 目前狀態

| 項目 | 狀態 |
|---|---|
| `gradlew :app:assembleDebug :wear:assembleDebug` | ✅ 編譯通過（2026-11-17） |
| 模擬器：轉 m4a 存進 `Recordings/Voice Recorder/` + 通知 | ✅ 12 秒測試檔 → 101KB m4a，系統讀得到長度 12.2 秒 |
| **Fold5 真機：匯入 → m4a 存進錄音機 → 錄音機列出 → Galaxy AI 轉錄** | ✅ 2026-11-17 實測，繁中轉錄正確、自動標「語者 1」（摘要需三星帳號，未測） |
| 單元測試 `gradlew :app:testDebugUnitTest` | ✅ 8/8（WAV 檔頭、分段數、報告解析、空 Key 檢查、三星錄音標記 ×2） |
| 模擬器：手機 App 匯入音檔 → 重採樣 → 系統語音辨識（線上） | ✅ 12 秒中文測試音檔辨識成功，走到報告步驟（缺 API Key 停下，符合預期） |
| 模擬器：手錶錄音 → 存檔 → 找不到手機時保留並可重送 | ✅ |
| 手錶 → 手機實際傳輸（Data Layer） | ❌ 模擬器未配對（需 Wear OS App + Google 帳號），要真機驗證 |
| **真機：手錶錄音 → Data Layer 傳到手機 → 存進錄音機 → 手錶顯示結果** | ✅ 2026-11-18，Galaxy Watch Ultra（SM-L705F, API 36）+ Fold5，29 秒錄音全自動跑通 |
| 轉檔速度 | ✅ 29 秒錄音 1.1 秒（修正前 13.7 秒），一小時約 2 分多 |
| Gemini 報告：上傳端點、錯誤處理 | ✅ Fold5 用假 Key 實測，Google 回「API key not valid」，App 顯示「Gemini API Key 無效，請到設定重新貼上」 |
| Gemini 報告：用真的 Key 產生報告 | ✅ 2026-11-18 13:38 Fold5 實測：上傳 6 秒 + gemini-3.8-flash 串流 8.5 秒，全程約 17 秒產生完整報告（標題、摘要、重點、逐字稿）。503 時會自動換 `gemini-3.5-flash-lite` |
| 手錶錄音 → 手機 Gemini 報告 → 手錶摘要卡（完整流程） | ✅ 2026-11-18 13:44 真機實測：30 秒錄音，手機收到後約 21 秒出報告，手錶摘要卡已由使用者確認 |
| 分說話者記錄 | ✅ 2026-11-18：Prompt 加強說話者辨識規則 + 報告新增「與會者」表格；逐字稿頁有說話者面板（發言占比、點名字改名，名字存 meta.json `speakerNames`，報告／分享／手錶摘要都會換成名字）。Fold5 實測：單人錄音正確判為 1 人；2 分 36 秒的雙人談話節目正確分出 A（主持）／B（來賓），換人時間點正確，上傳＋分析約 23 秒 |
| 商業化 UI（手機 + 手錶） | ✅ 2026-11-18 模擬器截圖驗證：首頁、詳情（報告 / 逐字稿）、設定、啟動畫面、App 圖示、手錶待機 / 錄音中 / 失敗 / 摘要卡 |
| Claude API 實際呼叫 | ❌ 尚未用真的 API Key 跑過 |
| Release（R8 混淆）版本 | ❌ 沒測，Jackson/anthropic-java 可能需要 keep 規則 |
| 長會議（4～6 小時）：手錶分段 AAC 邊錄邊傳 + Gemini 分段分析 | ✅ 2026-11-18 真機實測（用 20 秒分段 / 60 秒分析段加速測試）：4 分 29 秒錄成 14 段，中途手機收不到時分段留在手錶、修好後自動補傳且順序正確；錄音中已先分析 4/5 段，停止後約 1 分鐘出完整報告；分段直接接成 m4a 存進錄音機（1.6MB，長度正確）。⚠️ 真實 5 分鐘分段 / 30 分鐘分析段、以及數小時的耐久（電量、熄屏）尚未實測 |
| 手機錄音（`PhoneRecordingService`） | ✅ 2026-11-18 Fold5：3 分 07 秒手機錄音，停止後約 1 分鐘出報告 |
| 手錶遙控手機錄音（手機鎖屏） | ✅ 2026-11-18 Fold5 鎖屏 + 未開「顯示在其他應用程式上層」：手錶按「用手機錄音」→ 全螢幕通知直接開啟透明畫面 → 前台啟動麥克風服務（不用解鎖、不用點）→ 手錶顯示「手機錄音中」→ 手錶按停止，34 秒錄音有正常音量（RMS 3123，無削波） |
| 自動整理通話錄音（`CallRecordingWatcher`） | ✅ 2026-11-18 模擬器：模擬電話 App 在 Recordings/Call 新增錄音 → 約 8 秒內自動匯入成「通話」會議；App 在背景連續兩通都各匯入一次；App 被強制停止期間的錄音，下次開 App 會補匯入。Fold5 尚未開啟此功能（需使用者在設定開啟並允許讀取音訊）|
| 單元測試 | ✅ 14/14 |

## 架構

```
手錶 wear/                         手機 app/
─────────────────                  ─────────────────────────────────
MainActivity  按鈕 錄音/停止
RecordingService 前台服務
  AudioRecord 16kHz mono PCM → WAV
  └─ PhoneLink ── ChannelClient ──→ AudioReceiverService  存成 meetings/<id>/audio.wav
                  /wristai/audio/<id>   └─ ProcessMeetingWorker (WorkManager)
                                             0. VoiceRecorderExporter  WAV→m4a 存進三星錄音機 + ReadyNotification
                                                （沒填 Claude Key 就到此為止，狀態 EXPORTED）
                                             1. SpeechTranscriber  每 120 秒一段辨識 → transcript.txt
                                             2. ReportGenerator    Claude → report.md
PhoneMessageListenerService ←─ MessageClient ─┘ 3. WatchNotifier    進度 / 摘要
  /wristai/status   進度文字
  /wristai/summary  標題+摘要 JSON → 手錶震動並顯示
```

`shared/`：協議常數（`WristAiProtocol`）、音訊格式（`AudioSpec`）、WAV 讀寫（`WavFile`）、AAC 邊錄邊壓 / 解碼 / 不重編碼串接（`AacCodec`）、手錶摘要模型（`MeetingSummary`）。

### 長會議（4～6 小時）設計（2026-11-18）

```
手錶 RecordingService                         手機
AudioRecord → AacWriter（48kbps，約 22MB/小時）
每 5 分鐘一段 pending/<id>__<seq>__<樣本數>__more|end.m4a
  └─ PhoneLink.sendPending ── /wristai/seg/<id>/<seq>/<樣本數>/<more|end> ──→ AudioReceiverService
       手機存好後回傳 1 byte 確認，手錶收到才刪檔                             └─ SegmentAssembler
       失敗：留在手錶，20 秒後重試；手機重新連上也會自動補傳                       解碼、依序接進 audio.wav（重複/亂序都安全）
                                                                                 狀態 RECORDING → 最後一段到齊改 RECEIVED
                                                                          ProcessMeetingWorker
                                                                            錄音中：LongMeeting 先分析已滿 30 分鐘的段
                                                                            錄完：分段直接接成 m4a 存錄音機（不重編碼）
                                                                                  → 剩下的段 → Gemini 合成報告
```

- **手錶空間**：開始錄音前至少要 100MB，錄音中剩不到 30MB 會自動停止並傳送（已錄的都保留）。正常情況手錶上只有正在錄的那一段；手機整場不在身邊時 6 小時約 130MB。
- **為什麼要分段給 Gemini**：6 小時的逐字稿約 7 萬字，超過 Gemini 一次能輸出的長度。每 30 分鐘一段（`LongMeeting`，結果存 `gemini/chunk_<k>.txt`，可斷點續做），前段認出的說話者名單（代號、名字、聲音特徵）帶給下一段讓代號一致，最後用純文字把各段筆記合成報告。超過 1 小時的會議逐字稿時間用 h:mm:ss。
- **WorkManager 10 分鐘上限**：每開始新的一段前檢查，這次任務跑超過 5 分鐘就排接續任務。免費額度每分鐘次數用完（429）會等 40 秒再試 3 次。
- **AAC 每段開頭的補零**：路徑裡帶了每段的 PCM 樣本數，手機解碼後把多出來的開頭靜音切掉，接起來不會累積時間誤差。
- **測試用設定（沒有 UI）**：手錶 `shared_prefs/wristai_watch.xml` 的 `segment_seconds`、手機 `shared_prefs/wristai_settings.xml` 的 `gemini_chunk_sec`，可改短加速測試。**測完要刪掉**。

## 關鍵決定與原因

- **手機和手錶的 applicationId 都是 `com.example.wristai`。** Wear Data Layer 只在「同 applicationId、同簽名」的 App 之間傳資料。兩個 APK 必須用同一個簽名金鑰（debug 版預設就是同一把）。
- **錄音檔用 ChannelClient 傳**，不用 MessageClient（MessageClient 上限約 100KB，錄音 1 分鐘就約 1.9MB）。
- **語音辨識用手機系統的 `SpeechRecognizer` 讀檔案**（`EXTRA_AUDIO_SOURCE`），不用 API Key，但**需要 Android 13+**。先試離線辨識，失敗再用線上辨識。要換成 Whisper / 雲端 STT，只需換掉 `SpeechTranscriber.transcribeChunk()`。
- **Claude API 不接受音訊輸入**，所以必須先轉文字再給 Claude。
- **WorkManager 單次任務上限 10 分鐘**，所以辨識每跑約 7 分鐘就存進度並排接續任務。長會議可以做完，App 被殺也能從斷點繼續。
- **Claude 模型 `claude-opus-5-5`**，用官方 Java SDK（`com.anthropic:anthropic-java`），用串流（長逐字稿不會逾時）、自動重試 4 次，並開啟 server-side fallback（被安全分類器拒絕時自動改用備用模型）。
- **API Key 由使用者在手機 App 的設定欄輸入**，存在本機 SharedPreferences，不寫在程式碼裡。
- **手機 App 需要麥克風權限**：雖然只是辨識檔案，系統語音辨識服務仍要求呼叫方有 RECORD_AUDIO，否則回 `ERROR_INSUFFICIENT_PERMISSIONS`（模擬器實測發現並已修正）。
- **三星錄音機只列出帶「錄音標記」的檔案**（Fold5 實機查出）：錄音機只認 m4a 的 `moov/udta/smta` 裡有 `saut` box 的檔案（它自己錄的、Galaxy Watch 同步來的都有）。沒有這個標記，就算放在 `Recordings/Voice Recorder/` 也不會出現；檔名、擁有者 App、取樣率都不是原因（對照實驗排除）。`SamsungRecordingTag` 在轉檔後補上這個標記，只改檔尾的 moov，不動音訊資料。三星錄音機改版後若又不列出，先比對新版錄音檔的 udta。
- **匯出格式 48kHz / 128kbps AAC**：跟錄音機自己錄的一致，Galaxy AI 轉錄是用這個格式驗證的。
- **免費 API 選 Gemini**（使用者要求免費）：Google AI Studio 免費方案、不用信用卡，而且能直接收音訊（Claude API 不收音訊）。代價：免費方案的內容會被 Google 用於改進產品（App 設定畫面有寫明），每日次數有限。用 REST `generateContent` + Files API，只靠 Android 內建 HttpURLConnection/org.json，不加依賴。Google 新推 Interactions API，但官方說 generateContent 仍完整支援。
- **轉檔迴圈不能每輪等待輸出**：送資料時用 timeout 0 把輸出全部取走，只有送完後才等。原本每輪等 10ms，一小時會議會超過 WorkManager 10 分鐘上限。
- **手錶連電腦**：Galaxy Watch 只能 Wi‑Fi 無線偵錯。配對埠以 `adb mdns services` 裡 `_adb-tls-pairing` 顯示的為準（使用者看到的可能是連線埠），配對後再 `adb connect <IP>:<連線埠>`。
- **電腦連不到手機 / 手錶的 Wi‑Fi（2026-11-18）**：有些 Wi‑Fi（公司、訪客網路）會阻擋裝置互連，ping 回「目的地主機無法連線」、`adb mdns services` 也是空的。解法：開 Fold5 行動熱點，電腦和手錶都連上去；手錶 IP 用 `adb -s <手機> shell ip neigh` 查（swlan0 介面），無線偵錯的埠號改變時可以掃 30000–49999 找開著的埠。手錶螢幕一關，無線偵錯常會自己斷：請使用者停在「無線偵錯」畫面再連。手錶 Wear OS 5 不支援藍牙除錯。
- **Fold5 是雙螢幕**：`adb exec-out screencap` 要加 `-d <display id>`（`dumpsys SurfaceFlinger --display-id` 查）。
- **手機重新連上時手錶自動補傳**：`PhoneMessageListenerService.onCapabilityChanged`，不用手動按重送。
- **模擬器的離線辨識不支援 zh-TW**，會自動退回線上辨識；線上辨識輸出可能是簡體、有同音錯字，Claude 會依上下文修正並一律用繁體輸出。

## UI 設計（2026-11-18 商業化改版）

品牌風格：深空藍底 + 青→藍→紫漸層（`Brand` 物件，手機 `app/.../ui/theme/Color.kt`、手錶 `wear/.../ui/theme/Brand.kt` 數值一致），固定深色主題，不跟系統動態取色。

**手機（3 層）**
- 首頁 `ui/HomeScreen.kt`：品牌頂欄 + 設定鈕 → 「系統狀態」卡（AI 報告引擎、手錶連線，未設定時有「啟用免費 AI 自動報告」主按鈕）→ 統計（會議數 / 總時長 / 報告數）→ 會議列表（狀態標籤，處理中會有掃描進度條）。
- 會議詳情 `ui/DetailScreen.kt`：標題 + 時間 + 狀態 → 狀態卡（分析中 / 失敗可重試 / 已存錄音機引導）→ 主要操作（產生 / 重新產生報告、開啟錄音機）→ 「報告 / 逐字稿」分段切換。報告用 `ui/ReportViews.kt` 排版（章節色條、條列、待辦表格改成卡片），逐字稿依說話者分色。分享、刪除（有確認對話框）在頂欄。
- 設定 `ui/SettingsScreen.kt`：AI 報告引擎（Gemini 免費、Claude 選用）、Galaxy AI 同步開關、隱私說明。
- 共用元件 `ui/Components.kt`：GlassCard、GradientButton、GhostButton、StatusChip、ScanningBar、BrandMark…

**2026-11-18 商業化方向**：目標個人專業人士、台灣 / 繁中優先、AI 以裝置端（Galaxy AI）為主，雲端 Gemini 為選用；收費方式之後再談，先把 UI 做好。據此新增：
- 第一次使用引導 `ui/OnboardingScreen.kt`：介紹 → 權限（麥克風、通知）→ 手錶連線 → 選擇「裝置端 Galaxy AI（推薦）」或「雲端自動報告」（選雲端會直接帶去設定填金鑰）。完成旗標 `Settings.onboarded`。
- 會議詳情加播放器 `ui/AudioPlayer.kt`（播放 / 暫停、拖拉、±15 秒、1 / 1.5 / 2 倍速），逐字稿點一句就跳到該時間播放，播放中的那句會反白；標題點一下可改名。
- 首頁：搜尋（標題 + 報告 / 逐字稿內容）、來源篩選（手錶 / 手機 / 通話 / 匯入，`Meeting.origin()`），列表標示來源。
- 設定：「裝置端 AI（推薦）」排第一，「雲端自動報告（選用）」第二；首頁 Galaxy AI 視為已就緒，不再顯示「啟用免費 AI」按鈕（非三星手機才會）。
- 模擬器截圖確認：引導第 1、4 頁、首頁搜尋與篩選、詳情播放器、逐字稿點擊播放與反白。

**2026-11-18 用詞改為多用途**：介面上的「會議」都改成「錄音」（例如最近的錄音、錄音詳情、預設標題「錄音 11/18 15:00」），品牌副標改為 AI VOICE INTELLIGENCE，手錶標題改「一鍵錄音」、摘要卡改「最新摘要」。AI 報告格式也改成通用：提示詞先判斷錄音類型（會議、課堂、訪談、通話、演講、個人備忘），章節改為 摘要 / 說話者 / 重點 / 結論・決定 / 待辦事項 / 待確認；`Speakers` 同時認新版「說話者」與舊版「與會者」章節。程式內部的類別名稱（Meeting、ProcessMeetingWorker…）沒改。

**2026-11-18 分頁**：使用者覺得首頁太雜，改成底部三個分頁（`ui/BottomNav.kt`，路由 `tab:records / tab:food / tab:settings`，從詳情返回回到原分頁）：
- 錄音（`HomeScreen`）：頂欄品牌 + 手錶連線小標籤（點了到設定）、手機錄音卡、搜尋、來源篩選、列表；不含飲食記錄。AI 沒設定時才顯示提醒卡。
- 飲食（`ui/FoodScreen.kt`）：「記錄這一餐」大按鈕、今日熱量圓環、依日期分組的歷史（每天合計）。`PhoneRecordCard(foodMode = true)`。
- 設定：最上面是系統狀態卡（AI 引擎、手錶），沒有返回鍵。
- Fold5 實測三個分頁截圖正常；使用者已從手錶實際記錄兩餐（蛋糕＋奶茶 450 大卡、西瓜＋啤酒 270 大卡）。

**2026-11-18 四個分頁 + 主題**：
- 底部分頁改為 主頁 / 錄音 / 飲食 / 設定（`Tab`，預設 `tab:home`）。主頁（`ui/DashboardScreen.kt`）只放總覽：問候 + 日期、手錶連線標籤、「開始錄音 / 記錄飲食」快捷鍵（錄音中變成計時卡）、今天統計、處理中、最新報告摘要。錄音分頁只放錄音按鈕、搜尋、篩選、列表。
- 設定「外觀」可選 深色 / 淺色 / 水墨 / 自動（跟隨系統）（`Settings.themeMode`，預設深色）。**水墨**（`InkPalette`）：宣紙底、墨黑字、朱紅／黛藍／赭石點綴、按鈕是墨色漸層，和 logo 同一套；標題設成 serif，但三星系統沒有中文襯線字型，實際會顯示一般字體（要真的宋體需內嵌字型，約 5–10MB）。`Brand` 的顏色改成依 `Brand.isDark`（Compose 狀態）回傳深 / 淺色盤，所以全部畫面自動跟著換；狀態列圖示也跟著換（`MainActivity.applySystemBars`）。漸層按鈕兩種主題共用。啟動畫面與手錶維持深色。Fold5 已截圖確認淺色主頁與設定。

**2026-11-18 品牌改名**：英文 **Dylan**、中文 **大D**。App 名稱用語系切換（`values/strings.xml` = Dylan；`values-zh-rTW / zh-rHK / zh` = 大D，手機與手錶都是），介面文字的「WristAI」都改成「大D」，手錶頂端改「DYLAN」，存進錄音機的檔名前綴改成 `Dylan_`（舊檔仍是 `WristAI_`）。程式套件名、類別名、資料夾名都沒改。Logo 定稿（2026-11-18）：**王羲之草書風格 dw（更奔放版）直書——d 在上、w 在下——宣紙底黑墨，左下一枚直立長方白文印（紅底白字，「大」在上、「D」在下）**（dw = Dylan Wang，印 = 大D）。全部由 `design/gen/logo_final.py` 產生（預覽 `design/logo_final.html` ＋手機／手錶的 `ic_launcher_background / foreground / monochrome.xml` 與 App 內 `ic_logo.xml`），要改就改腳本重跑，不要手改 XML。注意：印裡的「大」用等粗圓頭線條、頂端那筆必須從正中央垂直上來，用毛筆斜筆尖畫會變成像「犬」。過程中的選項在 `design/logo_*.html`。

**App 圖示 / 啟動畫面**：兩個 App 都用 adaptive icon（`res/drawable/ic_launcher_background.xml` 漸層 + `ic_launcher_foreground.xml` 五道聲波），`themes.xml` 改為深色底 + Android 12 splash，啟動不再閃白屏；手機狀態列用淺色圖示（`SystemBarStyle.dark`）。

**手錶主題（2026-11-18）**：手錶跟著手機的主題——手機選「水墨」→ 手錶水墨（宣紙底、墨黑錄音鍵、錄音中朱紅、松綠／朱紅膠囊鍵）；其他（深色／淺色／自動）→ 手錶深色（OLED 省電）。手機在換主題、App 啟動、手錶打開時（CMD_QUERY）用 `/wristai/theme` 訊息推 "ink"/"dark"（`WatchNotifier.broadcastTheme`），手錶 `Brand.apply()` 存在 `wristai_watch` 偏好。頂端改成 dw 印章小 logo ＋「大D」（`wear/res/drawable/ic_logo.xml`，由 `design/gen/logo_final.py` 一起產生）。真機已截圖確認兩種主題與來回切換。

**手錶**（`wear/.../MainActivity.kt`，單一畫面，內容都落在圓形錶面內）：品牌字 → 標題 / 錄音計時 → 中央圓形鍵（待機漸層麥克風、錄音中紅色停止 + 擴散光環、傳送中旋轉弧）→ 一行狀態說明 → 往下滑：重送按鈕、最新會議摘要卡。手錶文字一律要短，長訊息在圓形邊緣會被切掉。

## 手機錄音 / 手錶遙控 / 通話錄音（2026-11-18）

- **手機錄音** `PhoneRecordingService`（前台服務，microphone 類型）：PCM 寫進 `audio.wav`，同時每 5 分鐘寫一段 AAC 到 `segments/`，跟手錶長會議同一套流程（錄音中先分析、錄完分段直接接成 m4a 存錄音機）。用 `AudioSource.MIC`（有自動增益，手機放桌上收整個會議室）。首頁「手機錄音」卡（`ui/PhoneRecordCard.kt`）、通知列有「停止錄音」。
- **手錶遙控**：手錶按「用手機錄音」→ MessageClient `/wristai/phone_rec/cmd`（start / stop / query）→ 手機 `AudioReceiverService.onMessageReceived`；手機把狀態 `/wristai/phone_rec/state`（開始時間）推回手錶，手錶主按鈕變成「停止手機錄音」並顯示計時。
- **為什麼要透明跳板畫面** `RemoteRecordActivity`：Android 14 起 App 在背景不能開麥克風。使用者在設定開「顯示在其他應用程式上層」後，App 可從背景開 Activity，由它在前台啟動錄音再關掉（鎖屏也行，螢幕會亮一下）。沒開時用**全螢幕通知**（`setFullScreenIntent`，像鬧鐘 / 來電）：手機鎖屏或熄屏時系統直接開啟這個畫面，不用解鎖、不用點（Fold5 實測可用）；手機正在使用中時會變成浮動通知，點一下開始。⚠️ 用 adb 拉二進位檔要用 `adb exec-out`，`adb shell cat` 會把換行改掉、資料變成雜訊（量音量時踩過）。
- **通話錄音**：Android 10 起第三方 App 錄不到通話聲音；LINE / WhatsApp / Telegram / WeChat 等網路通話中，其他 App 的麥克風會被靜音，連三星電話也錄不了。能做的是：
  - 一般電話 → 三星「電話」→ 設定 →「錄製通話」自動錄音（存 `Recordings/Call/`），`CallRecordingWatcher` 用 WorkManager content URI 觸發監看媒體庫，新錄音自動匯入（id `call_…`、`source = "call"`），Gemini 提示詞會說明是兩人通話；通話錄音不會再另存一份到錄音機。開機由 `BootReceiver` 重新排程。
  - 網路通話 → 開擴音，用手錶錄（另一台裝置，不受限制）。設定頁有寫明。

## 飲食記錄（2026-11-18）

- 手錶「飲食記錄」按鈕 / 手機錄音卡「記錄飲食」→ 錄音 id 以 `food_` 開頭（`FoodLog.ID_PREFIX`），其餘傳輸流程照舊。
- `ProcessMeetingWorker.processFood`：不存錄音機，直接用 `FoodLog.PROMPT` 送 Gemini。模型第 3 行輸出機讀行 `NUTRITION: meal=…; kcal=…; protein=…; carbs=…; fat=…`，解析後存 `Meeting.nutrition`，報告裡移除這行。沒有 Gemini 金鑰時標為失敗並提示啟用雲端 AI（Galaxy AI 做不到結構化熱量）。
- 首頁「今日飲食」卡（`ui/FoodCard.kt`）：熱量 / 每日目標圓環、三大營養素、今天每一餐；有用過飲食記錄才顯示，點卡片篩選「飲食」。詳情頁上方顯示這餐的熱量與營養素。每日目標在設定「飲食記錄」（預設 2000 大卡）。
- ✅ 2026-11-18 Fold5 實測：用 Windows 內建 zh-TW 語音（Microsoft Hanhan）合成「中午吃了一碗紅燒牛肉麵，加了一份燙青菜，還有一杯半糖的珍珠奶茶，大杯的」→ 980 大卡、蛋白質 28g、碳水 140g、脂肪 34g，首頁「今日飲食」卡正確加總。同時首次在真機看到 gemini-3.8-flash 503 → 自動改用 gemini-3.5-flash-lite 成功。
- ⚠️ flash-lite 把使用者講的「大杯半糖」改成「中杯微糖」，已在提示詞加上「明確說出的份量、杯型、甜度一定照用」，新版提示詞尚未重跑驗證。

## 不用手錶也能用：匯入音檔

手機 App 首頁的「匯入音檔」可選任何音訊檔（m4a / mp3 / wav…），或從錄音機 App 用「分享 → WristAI」。
`AudioImporter` 會用 MediaCodec 解碼、混成單聲道、重採樣到 16kHz，之後走同一條辨識 + 報告流程。

## 一鍵安裝

```powershell
.\install.ps1            # 編譯並安裝到所有已連線設備（自動分辨手機 / 手錶）
.\install.ps1 -NoBuild   # 直接安裝
.\install.ps1 -Logs      # 安裝後持續顯示兩邊的 log
```

## 怎麼測

1. 手機（Android 13+）安裝 `app/build/outputs/apk/debug/app-debug.apk`，手錶安裝 `wear/build/outputs/apk/debug/wear-debug.apk`。
2. 手機 App 輸入 Claude API Key、辨識語言（預設 `zh-TW`）並按儲存。
3. 手錶 App 按「錄音」，允許麥克風權限，說話一段時間後按「停止」。
4. 手錶應顯示「已傳送」→ 進度訊息 → 最後收到摘要並震動；手機 App 清單會出現該錄音，點進去看「報告」和「逐字稿」。
5. 看 log：`adb logcat -s RecordingService PhoneLink AudioReceiver ProcessMeetingWorker SpeechTranscriber`

## 已知風險 / 待辦

- [ ] 真機跑一次完整流程（最優先）。
- [ ] 各廠牌手機的語音辨識服務對 `EXTRA_AUDIO_SOURCE` + 分段模式的支援程度不一；若辨識結果是空的或報錯，考慮換 Whisper 等雲端 STT。
- [ ] 離線辨識需要先在系統設定下載對應語言包，否則會退回線上辨識。
- [ ] 長會議用真實參數（5 分鐘分段 / 30 分鐘分析段）實測 1 小時以上，觀察手錶電量與熄屏下錄音是否穩定。
- [ ] 舊版手錶 App 傳來的整段 WAV 仍可接收（向下相容），但手錶端已全面改為分段。
- [ ] Release 版加 R8 keep 規則並測試。
- [x] 手錶 UI 已改用 Wear Compose Material3 1.6.2（2026-11-18）：AppScaffold＋彎曲時間（TimeText，顏色跟主題）、ScreenScaffold＋TransformingLazyColumn（表圈可捲動、邊緣縮放），中央大圓錄音鈕 RecordCircle、下方 飲食記錄／用手機錄音／重送 按鈕、最新摘要 TitleCard。錄音中改成不捲動的全螢幕錄音畫面（RecordingScreen：錄音中紅點、大計時、停止鈕、同步提示），避免內容被捲到時間底下。已在 Galaxy Watch Ultra 實機驗證（水墨）。

## 之前的問題（給接手的人）

Locmodel 先前產生的 `shared` 程式碼無法編譯（用了不存在的 API `Wearable.getClient()`、不存在的套件 `wear-phone-connect`、錯誤的 `play-services-wear:19.0.0`），app / wear 也沒有接上 shared；它還聲稱建立了 `交接` 資料夾，但實際上並不存在。這些已全部重寫，舊檔備份在 session 暫存區，不需要保留。

- **匯入時間與錄音時間分開記（2026-11-18）**：Meeting 新增 `importedAt`（null = 不是匯入的）；`createdAt` 一律是「錄音時間」。匯入時 `AudioImporter.recordedAtOf` 依序從 檔名日期（`timeFromName`，支援 20241118_195656、241118_195656、2025-01-02 14.30）→ MediaStore DATE_TAKEN → 音檔 metadata 建立日期 → 檔案修改時間減長度 → 呼叫端 fallbackEnd 減長度 推回錄音時間，都沒有才用匯入時間。id 改用匯入時間（不會撞名）。詳情頁顯示「錄音 …」與「匯入 …」兩行；匯入 Toast 會說出推回的錄音時間。通話錄音也走同一套（fallbackEnd = DATE_ADDED）。舊的匯入紀錄沒有原檔資訊，維持原樣。單元測試 `ImportTimeTest`。

- **手錶改成左右滑三頁（2026-11-18）**：HorizontalPagerScaffold＋HorizontalPager＋AnimatedPage，底部頁點指示。① 錄音（主頁，不捲動：logo、狀態、中央大圓鈕）② 飲食（綠色碗鈕＋外圈今天熱量/目標進度環，超標變橘）③ 最近（可捲動：用手機錄音、重送、最近 5 筆摘要 TitleCard）。錄音中仍是不能滑走的全螢幕 RecordingScreen；停止後回到原本那頁。新協定 `PATH_FOOD_TODAY`（手機→手錶，"已吃/目標/餐數"）：手機在手錶查詢（CMD_QUERY）和每次飲食記錄完成時推送（`WatchNotifier.broadcastFoodToday`）；手錶存在 prefs `food_today`（附當天 0 點，跨日自動歸零）。手錶摘要改存最近 5 筆（prefs `summaries`）。已在 Wear OS 模擬器驗證兩種主題、三頁、飲食錄音開始/停止；2026-11-19 在 Watch Ultra 實機驗證：三頁顯示正常、手錶開啟時收到手機推來的熱量（跨午夜正確歸零 0/2000/0）；非零熱量的同步路徑尚待下次飲食記錄時確認。
- **手錶改為兩頁（2026-11-19，取代上面的三頁）**：① 錄音頁＝所有錄音都在這頁：中央大圓鈕＝手錶錄音（自繪 WatchGlyph：錶面＋錶帶＋錄音點）、左小鈕＝飲食記錄（外圈今天熱量進度環，下方顯示「N 大卡」）、右小鈕＝用手機錄音（自繪 PhoneGlyph：手機＋錄音點）；② 摘要頁＝重送（有待傳時）＋最近 5 筆摘要（TitleCard，日期在 subtitle）。元件：`RecordPage`、`SideAction`、`SummaryPage`。已在 Watch Ultra 實機驗證兩頁與手錶錄音開始/停止。
- **手錶看摘要明細（2026-11-19）**：摘要頁點卡片 → `DetailScreen`，手錶送 `PATH_DETAIL_REQ`（payload = 錄音 id），手機 `WatchNotifier.sendDetail` 回 `PATH_DETAIL`（JSON：id/title/status/markdown/durationSec/createdAt，報告套用說話者名字，>80 KB 截斷）。手錶把 Markdown 轉成小塊（`reportBlocks`：段落標題、項目符號、表格每列一張小卡；只有「無」的段落略過），整理好的明細存 `files/details/<id>.json`，沒連手機也能看；向右滑回摘要頁（BackHandler）。手機 manifest 加 `/wristai/detail` message filter。
- **錄音時間戳記與報告時間分開（2026-11-19）**：`MeetingSummary` 加 `recordedAt`、`durationSec`（`sendSummary` 從 Meeting 補上）。手錶摘要卡顯示「錄音 M/d HH:mm · 長度」；明細頁兩行「錄音 M/d HH:mm:ss · 長度」「報告 M/d HH:mm」。舊摘要沒有錄音時間先顯示「整理於」，打開明細後自動補上。
- **手錶摘要清單精簡（2026-11-19）**：清單每筆只顯示標題＋錄音時間戳記（Wear `Button`，飲食記錄有碗圖示），摘要文字與完整報告點進去（`DetailScreen`）才顯示。
- **錄音鍵一律用紅點（2026-11-19）**：手機 `RecordDot`（白框紅點，Components.kt）用在「開始手機錄音」「記錄這一餐」按鈕（`GradientButton(recordDot = true)`）與主頁「開始錄音 / 記錄飲食」磚，不再用播放三角形；手錶的手錶 / 手機圖示中間的點改紅色。
- **手錶摘要頁改用手機的錄音清單（2026-11-19，取代「最近 5 筆摘要」）**：滑到摘要頁就送 `PATH_LIST_REQ`（/wristai/detail/list_req），手機 `WatchNotifier.sendList` 回 `PATH_LIST`：最近 40 筆 [{id,title,recordedAt,durationSec,kind,status}]（kind = watch/phone/food/call/import；status = DONE/整理中/錄音中/失敗/已存錄音機）。手錶存 prefs `recordings`，依「今天 / 昨天 / M/d 週X」分組，每列＝來源圖示＋標題（2 行）＋「HH:mm · 長度」（未完成加狀態），點了才開 `DetailScreen`。手機每送出一筆摘要也會順便推清單。
- **錄音起訖時間＋左右滑返回（2026-11-19）**：手機 `recordingRange(m)`（HomeScreen.kt）＝「yyyy/MM/dd HH:mm:ss – HH:mm:ss（長度）」，結束＝開始＋長度（最後錄到的時間），跨日會寫結束日期；詳情頁標題下顯示「錄音 起 – 訖（長度）」，分享的報告用 `withRecordingTime` 在標題下加「錄音時間：…」（匯入的再加匯入時間）。手錶明細頁顯示「錄音 M/d HH:mm:ss – HH:mm:ss」與「長度 · 報告時間」；明細頁往左或往右滑（橫向 >56dp）都回到清單（`detectHorizontalDragGestures`，系統返回手勢也照舊）。
- **手錶用詞與時間格式（2026-11-19）**：摘要頁標題改為「報告書」；手錶所有時間戳記一律帶兩位數年份（`stamp()` = yy/M/d HH:mm，分組標題「今天 26/11/19」「昨天 26/11/18」「26/11/17 週一」）。
- **報告書可搜尋 / 依月份 / 分類 / 分頁（2026-11-19）**：`PATH_LIST_REQ` payload 改成查詢 JSON {q, kind(all/rec/food), month("2026-11"), offset, limit(≤60), key}，手機 `sendList` 回 {key, total, offset, months:[{ym,count}], items}。關鍵字以空白分隔、每個都要出現，比對標題＋報告＋逐字稿＋說話者名字（在手機端做）。手錶：標題列「🔍 報告書 📅」（`HeaderIconButton`），🔍 開 Wear 標準輸入（`androidx.wear:wear-input` RemoteInputIntentHelper：語音 / 注音鍵盤 / 手寫），📅 切換月份清單（每月幾筆），類別膠囊 全部 / 錄音 / 飲食，篩選中顯示「「關鍵字」· 26年11月　共 N 筆 · 點此清除」，一次載入 30 筆、底部「顯示更多（還有 N 筆）」。各查詢結果依 key 存在 `WatchState.lists`，預設清單存 prefs。返回手勢先關月份模式 / 清除篩選。實機驗證：月份、飲食篩選、搜尋「x」找到 3 筆（含報告內容）、返回手勢；「顯示更多」因目前只有 14 筆尚未實測。
- **錄音 GPS 戳記（2026-11-19）**：shared `GeoFix`（lat/lon/accuracy/at/place，`current()` 同時問融合 / GPS / 網路定位、HIGH_ACCURACY、最多 30 秒，拿不到就用 10 分鐘內的最後位置）。手錶：開始錄音時用手錶 GPS 定位，存 `pending/<id>.geo`，送 `PATH_GEO`（/wristai/geo）給手機，送不出去會在 sendPending 補傳。手機錄音：PhoneRecordingService 開始時定位。兩邊錄音服務在有定位權限時加 `FOREGROUND_SERVICE_TYPE_LOCATION`（manifest microphone|location＋FOREGROUND_SERVICE_LOCATION），螢幕關了也能完成定位。手機存在會議資料夾 `geo.json`（`MeetingStore.saveGeo` 會用 Geocoder 反查地名）。顯示：手機詳情頁「地點 …（±N m）›」點了開地圖；分享報告加「錄音地點：… 地圖連結」；手錶明細頁「📍 地名」；報告書搜尋也比對地名；AI 提示的錄音時間後面加「錄音地點：…」。權限：手錶在錄音時一併請求；手機在第一次按開始錄音時請求一次（`rememberRecordStarter`，拒絕也能錄）。Wear 模擬器實測 4 秒拿到 GPS 並存檔；實機尚待使用者授權後驗證。
- **GPS 以聯動手機為主要來源（2026-11-19）**：手錶開始錄音 → 送 `PATH_GEO_REQ`（/wristai/geo/req，payload = 錄音 id）→ 手機 `GeoFix.current`（20 秒）存 `geo.json`（source = "phone"）並回 `PATH_GEO_ACK`（"id|1/0"）。手錶等回報最多 30 秒；手機連不上 / 回 0 / 沒回，才用手錶 GPS（source = "watch"）。`MeetingStore.saveGeo`：已有手機定位就不讓手錶的蓋掉。手機錄音一樣用手機定位。手錶錄音時手機 App 多半在背景，要「一律允許」（ACCESS_BACKGROUND_LOCATION）才拿得到 → 設定頁新增「錄音地點」區塊：顯示目前狀態（已開啟 / 只在使用時 / 未開啟），按鈕「允許定位」→「改成「一律允許」」（系統權限頁由使用者選）。注意：上架 Google Play 時背景定位需要在 Play Console 說明用途。實機待使用者授權後驗證。
- **GPS 實機驗證（2026-11-19）**：手機開「一律允許」後，手錶錄音（20261119_011900）由手機定位：source = phone、±13 m、開始錄音後約 1 秒取得；手機詳情頁與手錶明細頁都顯示地點。地名組法改為 `MeetingStore.placeName`：去重（忽略大小寫與空白）、中文直接相連、外文用「, 」分隔（單元測試 `PlaceNameTest`）。
- **說話者名字與摘要「無」（2026-11-19）**：①名字規則放寬：自我介紹、別人稱呼、職稱/稱謂（王經理、李老師、媽）、新聞署名都可當名字；判斷得出錄音者就寫「本人」；完全沒線索才寫「未知」（單段與長錄音分段提示都改）。手機報告的說話者卡片：「未知」等空白欄位不顯示，卡片可點來命名（「＋ 命名」/「改名」，沿用逐字稿的改名對話框，`ReportView(names, onRenameSpeaker)`）。②摘要常被寫「無」：原因是 SUMMARY 行已先寫過，模型以為「## 摘要」是空章節。提示改為「3～5 句、不可寫無」；`fillEmptySummary` 在解析時若摘要仍是「無」就用 SUMMARY 行補上（單元測試 `SummaryFillTest`）。舊報告沒存原始輸出，無法自動補，摘要是「無」時改顯示「這份報告沒有摘要，按上方「重新產生」可以補上」。重新產生驗證尚未做（手機鎖屏）。
- **報告基本資料、AI 欄位（2026-11-19）**：報告分頁最上面「基本資料」卡（`ReportFacts`）：時間（起 – 訖、長度）、地點（點了開地圖）、來源、AI、匯入時間；資料來自錄音本身，舊報告也有。不顯示 GPS 來源（使用者要求）。`Meeting.aiModel` 在四條產生路徑（單段 / 長錄音 / Claude / 飲食）完成時記錄（Gemini 的 `lastModel`），`aiModelLabel` 轉成「Google Gemini 3.8 Flash」等；舊報告顯示「未記錄（舊報告）」；分享報告加「報告整理：…」。實機驗證：手機錄音 20261119_013229 記到 gemini-3.5-flash-lite（3.8 忙碌時退回）、摘要完整、地點 Phnom Penh, Khan Sen Sok。
- **搜尋優化（2026-11-19）**：新 `SearchIndex`（手機錄音頁與手錶報告書共用）：可搜標題、日期（2026/11/19、11/19、11月19日）、來源、地點、說話者名字（套用改名）、報告、逐字稿；有快取（檔案沒變不重讀）；空白分隔多關鍵字、全部要出現、順序不拘、不分大小寫。手機錄音頁：打字停 250ms 才搜、「找到 N 筆」、依月份分組（「2026年11月 · N 筆」）、每筆顯示在哪找到＋前後文並標亮關鍵字（`SearchIndex.snippet`）。單元測試 `SearchIndexTest`。
- **多家 AI 引擎（2026-11-19）**：設定頁「AI 引擎」三種模式（`ai/AiConfig.kt`）：Gemini 一站式／組合式（語音辨識＋報告模型，可混搭）／只用 Galaxy AI。語音辨識（`ai/Stt.kt`）：①阿里百煉 Fun-ASR（getPolicy → 上傳 OSS 臨時空間 oss:// → 非同步任務 diarization_enabled → 查詢 → 下載結果 JSON；區域 intl 新加坡 / cn 北京，金鑰不通用；模型預設 fun-asr，可改）②科大訊飛錄音文件轉寫（raasr.xfyun.cn/v2/api upload＋getResult，signa = Base64(HmacSHA1(secret, MD5(appId+ts)))，roleType=1）③OpenAI（gpt-4o-transcribe-diarize、diarized_json、chunking_strategy=auto，25MB 上限 → 每段 85 分）。報告模型（`ai/Llm.kt`）：OpenAI 相容 chat/completions 一套搞定 通義千問（dashscope(-intl)/compatible-mode/v1，qwen-plus）、訊飛星火（spark-api-open.xf-yun.com/v1，Bearer APIPassword，4.0Ultra）、Meta Llama（api.llama.com/compat/v1，端點可改）、OpenAI GPT（gpt-5-mini）；Claude 走官方 Java SDK（`ReportGenerator.chat`）。模型名稱都可在設定改。流程（`ai/Pipeline.kt`）：依服務上限切段（Fun-ASR 110 分、OpenAI 85 分、訊飛 4.5 小時）→ 進度與排隊中的任務編號存 `stt_state.json`（WorkManager 10 分鐘上限，下次接著做；重新產生時同家同模型沿用逐字稿）→ 逐字稿「[mm:ss] 說話者A：…」（每段代號重編並提示 AI 合併）→ 報告（`GeminiReportGenerator.TEXT_REPORT_PROMPT`，跟 Gemini 同章節；超過模型字數上限就先分段筆記再合併）。飲食記錄也支援（`FoodLog.TEXT_PROMPT`）。Meeting.aiModel 存「語音辨識模型|報告模型」，報告 AI 欄位顯示兩段。單元測試 `AiProvidersTest`（依官方文件範例格式解析）；測試加 `org.json:json`。尚未用真實金鑰實測任何新服務商（需使用者自行申請金鑰）；訊飛 getResult 文件寫 GET/POST 不一致，程式先 POST、405 再 GET。
- **手機 UI 檢查修正（2026-11-21，封面螢幕 904×2316）**：AI 引擎選項改 FlowRow 換行（原本橫捲，第三個選項看不到）；模型欄標籤改「模型（留空用預設）」＋灰色預設值提示；Gemini / Claude 金鑰打了就存；報告表格只有「無」時顯示一行淡色「無」不再是空卡片；今天錄音時長不到 1 分鐘顯示秒（21s）；熱量格改「0/2000」＋「大卡」、StatTile 標籤一行、長數字縮小字；清單日期今年省略年份（`shortWhen`）；飲食清單營養素不在數字中間斷行。手錶也檢查過：錄音頁、報告書（清單、日期分組、搜尋輸入）、明細頁都正常；報告書類別膠囊縮小，「飲食」不再被圓形螢幕切掉。
- **AI 處理步驟視覺化＋中斷（2026-11-21）**：Meeting 加 `steps`、`step`、`stepDetail`、`stepStartedAt`、`processStartedAt`、`processEndedAt`。Worker 開始時 `plan()` 依模式排出步驟：Gemini 短錄音「接收錄音→(存入錄音機)→上傳音檔→AI 聆聽整理」、Gemini 長錄音「…→分段分析→整合報告」、組合式「…→語音辨識→報告整理」、飲食「接收錄音→上傳音檔/語音辨識→估算熱量」；各步 `stepTo()`、完成 `finishSteps()`。Gemini `generate(onListening=)` 在上傳完成後回呼。詳情頁 `ProcessSteps`（ui/ProcessSteps.kt）：完成打勾、進行中閃爍＋這步秒數＋說明、失敗打叉、中斷黃色停止方塊；標題列總經過時間；清單狀態膠囊顯示目前步驟名；基本資料加「耗時」。「中斷處理」按鈕：`ProcessMeetingWorker.cancel()` 取消 unique work、標 FAILED＋error = `CANCELED`（「已手動中斷處理」），顯示「已中斷」、按「重試」接著做；worker 的 catch 遇到 isStopped 不覆寫狀態。實機驗證：步驟即時更新、中斷後維持已中斷、失敗卡顯示「「AI 聆聽整理」這一步失敗」。完成狀態與耗時列因當時 Gemini 連線逾時未驗證。

## iOS 版（iPhone + Apple Watch，2026-11-22，Mac mini）

計畫與 Android 對照見 `交接/IOS_PORT.md`。程式在 `ios/`（Xcode 27.2，iOS 17+ / watchOS 10+）：`Dylan`（iPhone）、`DylanWatch`（手錶）、`Shared`（協議、配色、logo）。用 Xcode 開 `ios/Dylan.xcodeproj`：跑 iPhone 選 scheme **Dylan**，跑手錶選 **DylanWatch**（選錯 scheme，另一種裝置會顯示「平台不符」）。

| 項目 | 狀態 |
|---|---|
| 里程碑 1：手錶錄音（16kHz AAC，每 5 分鐘一段）→ 手機收齊接成 audio.m4a | ✅ 模擬器 |
| 手錶等手機「存好」的確認才刪檔（`/wristai/seg/ack`）；沒確認會重送 | ✅ 模擬器 |
| 手錶被打斷 / 收音停住自動恢復、熄屏續錄 | 🟡 已寫，要真機驗證 |
| UI 照 Android：手機四分頁、主頁、錄音清單、詳情（播放器、報告 / 逐字稿）、設定；手錶三鍵正三角＋報告書頁 | ✅ 模擬器 |
| 外觀：深色 / 淺色 / 水墨 / 自動；手錶跟手機的水墨（applicationContext `/wristai/theme`） | ✅ 模擬器 |
| AI 引擎依用途選（`AiCapability`，2026-11-22 使用者決定）：錄音報告 Gemini（分說話者）；Apple 不分說話者 → 當輔助、即時預覽、隱私模式、飲食 | 偵測 ✅（設定頁分「錄音報告 / 輔助 / 飲食」顯示） |
| Apple 引擎（`AppleAI`）：SpeechTranscriber 逐字稿；私有雲 / 裝置端模型整理（長的分段）；飲食用 `@Generable` 結構化營養 | 語音 ✅ Mac 實測（53 秒 1.3 秒）；整理與飲食 ❌ 這台 Mac 與模擬器都沒有 Apple 模型，要真機 |
| 飲食記錄：手錶「飲食」鍵（id `food_`）→ Apple 優先、Gemini 備援（照抄 Android FoodLog.PROMPT）→ 飲食分頁、主頁熱量格、詳情營養卡 | ✅ 模擬器（Gemini：牛肉麵＋燙青菜＋大杯半糖珍奶 → 1150 大卡；手錶飲食鍵整條流程） |
| 即時預覽（Gemini 跑的同時先出 Apple 逐字稿）、Apple 輔助（沒金鑰 / Gemini 失敗改用 Apple） | 🟡 已寫；模擬器沒有語音模型不會觸發，要真機 |
| 隱私模式（設定頁「只在手機上處理」，一律 Apple、不上傳） | ✅ 模擬器（沒有 Apple 語音時清楚報錯，不會上傳） |
| **自架引擎（使用者自己的 Mac）**：`local-ai/`（FunASR 分說話者＋Qwen3-8B on MLX），App `LocalAI.swift`；有設定時錄音報告優先用 Mac，連不到改 Gemini → Apple | ✅ 模擬器：53 秒對話約 45 秒、說話者正確；手錶 → 手機 → Mac → 手錶「報告完成」；Mac 關掉時 1 秒內改用 Gemini |
| **自架模型可切換**：設定頁「語音辨識」FunASR / Breeze-ASR-26（台語）、「報告模型」Qwen3-8B / SARC 台語 12B（GGUF），也可在 Mac 的 config.json 自己加；`/v1/models`、`/v1/config` | ✅ 各組合在模擬器＋curl 都跑過；換模型時 App 顯示載入中，記錄上標示用了哪組模型。台語實錄準確度未測 |
| 里程碑 2：Gemini 報告（提示詞照抄 Android，3.8-flash → 3.5-flash-lite 備援），金鑰存 Keychain | ✅ 模擬器（53 秒兩人對話 → 7 秒出報告，說話者名字正確） |
| 背景處理：上傳與 generateContent 交給系統背景傳輸（`GeminiJobs`），鎖屏 / App 在背景 / 被系統關掉都會完成 | ✅ 模擬器（鎖屏、殺 App 都測過） |
| 完整流程：手錶錄音 → 手機（鎖屏、App 沒開）→ 背景 Gemini → 手錶「✓ 報告完成」 | ✅ 模擬器 25 秒 |
| 真機（2026-11-23）| ✅ iPad Pro 11 吋第 2 代（iPadOS 27.2）：安裝、手機錄音 → 固定 IP → 大D的主機出報告；iPhone 15 Pro Max（iOS 26.7）：安裝、手機錄音 → Gemini 報告。手錶真機未測 |
| 手機 / iPad 錄音、匯入音檔 / 影片 / 文字、從別的 App 分享進來、錄通話（畫面廣播只留聲音）、商用 / 科技介面模式、iPad 全螢幕兩欄版面、來源顯示裝置名字＋型號 | ✅（通話錄音尚未實際通話測試）。**給 Android 的完整總結：`交接/IOS_TO_ANDROID.md`** |

注意事項：
- **模擬器的手錶傳檔是壞的**（Xcode 27.2）：`transferFile`、`transferUserInfo` 會被轉成沒附件的訊息、手機的 wcd 直接丟掉，只有 `sendMessage` 會到。所以模擬器上（`#if targetEnvironment(simulator)`）分段改成切 32KB 用 sendMessage 傳、手機拼回原檔；真機仍用 transferFile。
- **這版 Xcode 沒有獨立的 Simulator App**，Claude 的模擬器面板也只顯示 iPhone；手錶畫面用 `xcrun simctl io <watch> screenshot` 看，或在 Xcode 用 DylanWatch scheme 執行。
- **模擬器沒有語音辨識模型**（`SpeechTranscriber.supportedLocales` 是空的），設定頁顯示「繁中語音辨識：不支援」是正常的；Mac 上實測 zh-TW 支援。
- 測試用開關（只在 Debug）：手錶 `-autoRecordSeconds N` 自動錄 N 秒；手機 `-processId <錄音id>` 啟動就分析；手錶分段長度可用 UserDefaults `segment_seconds` 改短（測完刪掉）。
- 強制關閉 App（在 App 切換器滑掉）時 iOS 會取消背景傳輸，下次開 App 會自動重新分析。
- 測試用開關（只在 Debug）另有：手錶 `-autoRecordFood YES` 讓自動錄音變成飲食記錄；手機 `-localToken <存取碼>` 直接存自架 Mac 的存取碼（模擬器剪貼簿不能用）。
- **大D的主機（自架 Mac）**：安裝 `bash local-ai/setup.sh`，說明見 `local-ai/README.md`；**連線與維護見 `交接/HOST_CONNECT.md`**。服務登入時自動啟動（LaunchAgent `com.dylan.localai`），存取碼在 `~/dylan-local/config.json`（不進 repo）。背景傳輸遇到連不到的主機不會失敗、只會一直等，所以送出前先做 5 秒的 health 檢查；Mac 用自己的背景 session，總時限 1 小時。
- 還沒做：手錶報告書清單 / 明細、手錶今日熱量環（`/wristai/food_today`）、長錄音分段分析（目前太長只會提示逐字稿被截斷）、GPS、搜尋、組合式引擎、處理步驟視覺化、說話者改名。

## Android 跟上 iOS（2026-11-23，依 `交接/IOS_TO_ANDROID.md` 的高優先項目）

- **大D的主機**（`ai/LocalHost.kt`）：跟 iOS `LocalAI.swift` 同一組 API（`/v1/health`、`/v1/models`、`/v1/config`、`/v1/process`）。位址存設定檔，存取碼用 Android Keystore（AES-GCM）加密後才存；`usesCleartextTraffic=true`（主機只有 http）。路由（`ProcessMeetingWorker.tryLocalHost`）：有設定就優先（錄音、飲食都是），先做 5 秒 health；回應格式跟 Gemini 一樣，直接用 `GeminiReportGenerator.parse`。失敗時：有別的引擎（組合式 / Gemini / 錄音機）就把原因寫進 `Meeting.engineNote`（「…。這次改用 X。」）再交給原本的路由；沒有就標失敗。處理中升成前台工作（長錄音可能超過 10 分鐘）。步驟「上傳到大D的主機 → 大D的主機整理」。`aiModelLabel` 認 `local-` 開頭：「大D的主機：FunASR ＋ Qwen3-8B」。`AiConfig.canReport` 有主機就算可以產生報告（被改用錄音機的記錄可以按「產生 AI 報告」再給主機）。
- **設定頁**：最上面「介面模式」商用 / 科技（`ui/UiMode.kt`，存 `ui_mode`）；「大D的主機」卡（`ui/LocalHostSettings.kt`）：位址、存取碼（畫面只顯示「已設定」）、測試連線、清除；科技模式多主機模型選單（選了打 `/v1/config`，每 3 秒查 `/v1/models` 直到載入完）。系統狀態：有主機就是綠燈；手錶那行商用模式只在有連線時顯示。
- **錄音清單改版**（`ui/RecordRow.kt`）：來源圖示（手錶 / 手機 / 通話 / 匯入）、標題＋右上 HH:mm、一行摘要（報告「摘要」段，`summaryOf`）；沒報告時「來源 · 長度」；狀態膠囊只在處理中 / 失敗；依「今天 / 昨天 / 11月20日 週五」分組（不是今年加年份）；長按 → 打開 / 刪除（確認「刪除後無法復原」）；長度「16 秒 / 2 分 / 1 小時 5 分」（`humanDuration`）。科技模式：摘要兩行＋細節行（來源 · 長度 · AI · 耗時）。
- **主頁**：科技模式多一行「AI：目前的引擎」；手錶膠囊商用模式只在有連線時顯示。
- **基本資料**：AI 兩種模式都顯示；耗時、編號、引擎切換原因只在科技模式。還沒有報告時，`engineNote` 兩種模式都顯示在詳情頁。
- 測試：`ListFormatTest`（摘要、長度、日期分組）、`AiLabelTest` 加主機名稱與位址整理。模擬器用假主機（照 API 回固定報告，`adb reverse tcp:8765`）實測：設定 → 測試連線 → 換模型 → 手機錄音 → 主機出報告；主機關掉 → 改用錄音機並寫原因 → 主機開回來按「產生 AI 報告」成功；商用 / 科技切換；長按刪除。**還沒有接真正的大D的主機（Mac mini）測**，需要使用者在手機設定填位址與存取碼。
- IOS_TO_ANDROID.md 的中優先項目（匯入文字檔、分享進來、錄線上通話、裝置名字＋型號、Fold5 展開兩欄、主機模型以外的 meta 欄位）還沒做。

## Android：大D的主機配對（2026-11-23，跟 iOS 的 QR / 密碼配對一樣）

- `ai/LocalHost.kt`：`pair(url, password | code)` 打 `POST /v1/pair`（不帶存取碼，送裝置名「名字（型號）」，`deviceLabel` / `modelName`）→ 存位址、這台自己的存取碼（Keystore 加密）、裝置 id；`parseLink` / `pairLink` 解析 `dylan://pair?url=&lan=&code=`，先試 url，**連不到**（`Unreachable`）才試 lan，主機回錯誤就直接顯示；`devices()`、`revoke(id)`、`setPassword()`、`unpair()`（通知主機作廢這台，連不到也清本機）。手動貼主存取碼時沒有裝置 id。
- 設定頁「大D的主機」卡（`ui/LocalHostSettings.kt`）：還沒連 →「掃描主機上的 QR 碼」（Google Play 服務的掃碼畫面 `play-services-code-scanner`，不用相機權限）或填位址＋配對密碼；科技模式另有「進階：直接貼主存取碼」。已連上 →「已連上大D的主機」、測試連線、取消配對、配對密碼設定 / 更換；科技模式多模型選單與「已配對的裝置」（配對 / 最後使用時間、QR / 密碼，可個別取消，「這台」等於取消配對）。
- `dylan://pair` 連結：MainActivity intent-filter（VIEW、BROWSABLE、scheme dylan、host pair）→ `PendingPair.link` → 切到設定頁自動配對。
- 測試：`PairLinkTest`（連結解析、重複位址、非配對連結、型號）。模擬器用 repo 的**真正** `local-ai/pairing.py` 做假主機實測：QR 連結（對外位址連不到 → 自動改區網位址）配對成功；密碼錯顯示「密碼不對」、對了配對成功；裝置清單、取消別台、取消這台（主機端作廢）；App 內更換密碼後新密碼可配對；用配對拿到的存取碼送錄音、主機出報告。**未測**：真的用相機掃 QR（模擬器沒辦法）、接真正的 Mac mini 主機。

## Android：辨識語言＋錄音音量條（2026-11-24，IOS_TO_ANDROID 第 12、13 項 / 3b、3c 節）

- **辨識語言**（`SpeechLang.kt`）：國語 `zh`（預設，舊資料＝國語）/ 台語・國台語 `nan`，設定 `speech_lang`，Compose 狀態（主頁、錄音頁的選擇器同步）。`Meeting.lang` 在建立錄音時存當下的選擇（手機錄音、手錶錄音、長錄音分段、匯入）。大D的主機送 `X-Lang`（文字輸入不帶）；Gemini 在 `nan` 時提示詞加台語說明（跟 iOS 一字不差，`GeminiReportGenerator(note=)`，短錄音與長錄音分段都加）。
- 畫面（`ui/LangAndLevel.kt` 的 `LangPicker`）：主頁錄音鍵上方、「錄音」分頁手機錄音卡、錄音詳情頁（標題區下方）。詳情頁已有報告時換語言 → 確認「改用「X」重新產生？」（台語提醒較慢）→ 更新 lang 並重新產生；還沒有報告就只改 lang。錄音中的卡片顯示「手機錄音中 · 台語／國語」。
- **音量條**（`AudioLevel.kt`＋`LevelMeter`）：`PhoneRecordingService` 的 AudioRecord 迴圈每段 PCM `AudioLevel.feed`，湊滿約 85 ms 算一次 RMS → 一根柱，留 56 根；高度 `((dB+52)/44)` 夾 0…1 再平方；畫的時候除以最近最大值（至少 0.3）×0.92；左右對稱、越新越亮、太大聲最新 6 根琥珀色。狀態：收音正常 / 聲音太大（峰值 >0.97 後 1.2 秒）/ 幾乎沒有聲音（4 秒都 < -45 dB）；科技模式顯示 dB。Android 沒有 iOS 的「收音中斷」狀態（錄音被打斷時目前會直接停止）。手錶錄音不顯示。
- 順手修：手機錄音中的狀態原本寫「手錶錄音中」「手錶正在錄音」，改成依來源顯示「手機」。
- 測試：`LangLevelTest`（語言代碼、台語提示、dB 刻度、每 85 ms 一根、太大聲）。模擬器＋假主機：主頁選台語 → 錄音卡顯示「台語」與音量條（模擬器麥克風沒聲音，顯示「幾乎沒有聲音」-60 dB）→ 主機收到 `X-Lang: nan`；詳情頁改國語 → 確認 → 重新產生，主機收到 `X-Lang: zh`、meta 存 `zh`。**未測**：真機有聲音時柱子的動態、真正主機的 Breeze-ASR-26。

## Android：設定 →「關於與授權」（2026-11-24）

- `ui/AboutScreen.kt`（設定頁最下面「關於與授權」按鈕）：AI 內容免責、開放原始碼套件（依授權分組、可展開看清單）、Apache 2.0 / MIT 全文、各套件 NOTICE、Google 服務（Play 服務、ML Kit 條款連結）、雲端 AI 服務（Gemini / Anthropic / OpenAI 條款連結；百煉、訊飛、Meta 只列名稱）、大D的主機的模型（連到原始頁面）、商標說明。
- 授權資料在 `app/src/main/assets/licenses/`，由 `python tools/gen_licenses.py` 從 Gradle 實際打包的套件產生（讀 POM 授權、從 jar / aar 取 NOTICE 與 Apache 全文；兩個 MIT 套件沒附全文，腳本照 POM 的著作權人寫標準 MIT 條文）。**加 / 升級套件後要重跑**。目前 161 個套件：Apache 2.0 150、Android SDK License 5（Play 服務）、ML Kit 條款 4、MIT 2（slf4j、standardwebhooks）。build.gradle 的 packaging 會排除 META-INF/LICENSE*、NOTICE*，所以要靠這頁附上。
- 更正：Anthropic Java SDK 是 Apache 2.0（不是 MIT）。
- **還沒確認授權**：FunASR 模型、Breeze-ASR-26（含 doggy8088 的 MLX 轉換）、SARC 台語 12B——頁面寫「依模型頁的授權」並連到原始頁面；商用前要逐一確認（特別是 SARC 是否有底層模型的使用條款與商用限制）。iOS 還沒有這一頁。

## Android：客語＋腔調（2026-11-24，IOS_TO_ANDROID 3b「客語」）

- `SpeechLang` 加 `HAK`（客語）；`HakkaDialect`：四縣 `sixian`（預設）、海陸、大埔、饒平、詔安、南四縣，設定 `hakka_dialect`。`Meeting.dialect` 在建立錄音時存（只有客語才存）。主機送 `X-Lang: hak` ＋ `X-Dialect`；Gemini 提示詞加客語說明（跟 iOS 一字不差，含腔調名）；主機模型名稱認 `hakka` →「客語 Whisper」。
- 畫面：`LangChooser`（主頁、「錄音」分頁）＝三選一＋下面一行說明，選客語時右邊「四縣腔 ▾」選單；錄音卡「手機錄音中 · 客語・海陸」；詳情頁選客語時多一行「辨識語言：客語・X腔」＋腔調選單，已有報告時換語言或腔調都要確認再重新產生（客語提醒比較慢、主機沒裝模型會改用 Gemini）。
- 測試：`LangLevelTest.hakka`。模擬器＋假主機（照目前真主機的行為：客語回「客語模型還沒裝好」）：選客語・海陸 → 錄音 → 主機收到 `hak` / `hailu` → 主機失敗 → 改用其他引擎並寫進 engineNote；meta 存 `lang=hak`、`dialect=hailu`。主機的客語模型授權是 CC BY-NC 4.0（只能非商業使用），還在等 Hugging Face 申請。

## Android：客語改用 Taiwan Tongues（2026-11-24，跟主機同步）

- 大D的主機的客語模型改成數位部 `adi-gov-tw/Taiwan-Tongues-ASR-CE`（Whisper large-v2，本機轉 MLX 8bit、不散布；TRAIL v0.1 授權，可商用但有使用限制，例如要標示 AI 產生內容）。主機的評估與決定見 `HOST_CONNECT.md`、`IOS_TO_ANDROID.md` 3b。台語仍用 Breeze-ASR-26、國語仍用 FunASR，沒有「自動」語言。
- Android 只改顯示：`aiModelLabel` 認 `taiwan-tongues` →「大D的主機：Taiwan Tongues ＋ Qwen3-8B」；客語提示文字改「數位部 Taiwan Tongues 模型」；「關於與授權」的主機模型清單加這個模型（授權 TRAIL v0.1）。X-Dialect 照送（Taiwan Tongues 沒有腔調提示，主機只把腔調放進報告提示詞）。

## 手錶（Wear OS）：辨識語言、音量條、AI 欄位（2026-11-24）

- **辨識語言跟手機同一個設定**：手錶錄音頁中間多一顆「國語 ▾」小膠囊 → 全螢幕清單選 國語 / 台語 / 客語（選客語後下面再選腔調）。手錶改 → `PATH_LANG_SET`（`/wristai/phone_rec/lang`，沿用手機的 message filter）→ 手機 `SpeechLang.set`；手機改或手錶開 App（`CMD_QUERY`）→ 手機推 `PATH_LANG`（`/wristai/lang`）。payload `zh` / `nan` / `hak|hailu`（`shared/SpeechLangs`）。手機不在時手錶記 `speech_lang_dirty`，下次傳錄音前（`PhoneLink.sendPending` 一開始）先補傳，所以手機建立這筆錄音時已經是新語言；手錶有沒傳出的修改時，手機推來的舊值不蓋掉、改把手錶的送過去。手錶錄音照舊在手機建立 Meeting 時存 `lang` / `dialect`。
- **音量條**：`AudioLevel` 從 app 搬到 `shared`（手機、手錶共用同一套刻度）。手錶 `RecordingService` 每段 PCM `feed`；錄音畫面在計時與停止鈕之間畫最近 24 根，下面一行在太大聲 / 幾乎沒聲音時改成提示。手錶遙控手機錄音時不顯示（音量在手機上看）。錄音畫面標題「錄音中 · 客語・海陸」。
- **報告書 / 明細**：手機的清單每筆多 `lang`（國語不帶），手錶清單第二行顯示「· 台語」；明細 JSON 多 `lang`、`ai`（`aiModelLabel`，整理好才有）、`note`（engineNote），手錶明細顯示「語言 …」「AI：大D的主機：…」，改用備援引擎時用琥珀色顯示原因。明細手機回了就不再顯示「正在取得」（原本固定等 8 秒）。
- 測試：`LangLevelTest.watchLangPayload`。Wear OS 模擬器（沒配對手機）：選台語、客語・海陸 → 存檔且標記未同步、重開 App 還在；錄音畫面音量條＋「幾乎沒聲音」；假資料的清單與明細顯示語言與 AI。**未測**：真手錶與手機之間的同步（模擬器沒配對）、真手錶有聲音時的柱子。iOS / watchOS 還沒有這些。

## Android：逐字稿語言標籤（2026-11-24，IOS_TO_ANDROID 3b「逐字稿語言標籤」）

- 逐字稿每一段說話者名字前一個小膠囊：國（灰 `TextMuted`）、台（綠 `Success`）、客（琥珀 `Warning`），淡色底＋細框。無障礙朗讀「國語」「台語」「客語海陸腔」（客語帶腔調）。依 `Meeting.lang`（舊資料＝國）。`SpeechLang.tag` / `tagLabel(dialect)`、`ui/ReportViews.kt` 的 `TranscriptView(langTag, dialect)`、`langTagColor`。
- 匯入的文字記錄（錄音資料夾有 `input.txt`）不標；Android 目前還沒有文字匯入，先照 iOS 的規則留著判斷。
- 標的是使用者選的辨識語言，不是逐句判斷（Breeze、Taiwan Tongues 都沒有台語／客語語言標記）。
- 測試：`LangLevelTest.transcriptTag`；模擬器看過國（灰）、客・海陸（琥珀、朗讀「客語海陸腔」）。

## 大D的主機：多人共用的工作佇列＋管理者（2026-11-24）

- **主機**（`local-ai/jobs.py`、`server.py`、`pairing.py`，說明見 `local-ai/README.md`「多人共用」）：`POST /v1/jobs` 送出就回工作編號，`GET /v1/jobs/<id>` 查排隊 / 結果，`DELETE` 刪。每台裝置輪流（不是先送先做）、每台最多 20 筆、工作存硬碟（重開接著做）、結果 24 小時沒拿就刪、預估等待時間會自己學。舊的 `/v1/process` 照樣能用（也走佇列），iOS 不改也不會壞。
- **管理者**：只有管理者能換模型、改配對密碼、管別台；一般裝置只看得到自己。原本配對的裝置都自動是管理者。
- **Android**（`LocalHost.submit/job/deleteJob`、`ProcessMeetingWorker.hostJob`）：新主機走佇列，舊主機（health 沒有 `jobs`）照舊 `/v1/process`。工作編號存在錄音資料夾 `host_job.txt`，Worker 被停掉再跑時接著查、不重傳；主機找不到這筆就重送一次；連不到超過 15 分鐘才改用別的引擎。處理步驟顯示「排隊中：前面還有 N 筆，約 X 分鐘」，手錶只在筆數變了才通知。做完再多兩步「主機刪除錄音」（主機回 `purged` 確認錄音與轉檔都刪了）、「傳回報告」（拿到後刪掉主機上的報告，顯示「主機上的報告也已刪除」）；舊主機也顯示這兩步。結果存在 `Meeting.hostCleanup`，報告「基本資料」多一行「隱私：大D的主機上的錄音與報告都已刪除」（沒確認到的會寫「24 小時內自動刪除」），兩種介面模式都顯示。「中斷處理」會通知主機丟掉這筆。設定頁：一般使用者看不到模型選單、配對密碼、別台裝置，多一行說明；管理者在裝置清單可「設管理者 / 改一般」。
- **驗證**：`jobs_test.py` 10/10；用 `fake_host.py`（真正的 server.py、假模型）跑 HTTP 測試全過（輪流順序、權限、舊端點）；Android 模擬器以一般使用者配對 → 兩台假裝置塞滿佇列 → 手機錄音顯示「排隊中：前面還有 1 筆，約 2 分鐘」→ 輪到後出報告；中斷處理後主機上那筆確實刪掉。**未做**：部署到真正的 Mac mini（要把 `jobs.py` 一起複製過去）、iOS 改用佇列與管理者介面。

## Android：Google 雲端硬碟備份與取回（2026-11-24）

設定頁「Google 雲端硬碟備份」：連結帳號（`drive.file`，只碰 App 自己建的檔案）→ 每筆錄音一個 zip 放在雲端硬碟「大D 錄音備份」資料夾（報告、逐字稿、meta、可選錄音 m4a）；自動備份（報告完成時，可只用 Wi-Fi）、立即備份（增量）、從雲端取回（只補手機沒有的，錄音解回 wav）。**要先在 Google Cloud 登記 OAuth 用戶端才能用**，步驟、指紋、限制、未驗證項目見 `交接/DRIVE_BACKUP.md`。

## 錄音編號加裝置代碼（2026-11-25）

新錄音編號 = `[food_|imp_|call_]yyyyMMdd_HHmmss_<裝置代碼>`，例 `20261125_001317_gt24`。裝置代碼是每台裝置（手機、手錶各一）第一次用時隨機產生的 4 碼（shared `RecordingIds`，存在 prefs `dylan_ids`）。目的：多台裝置共用 Google 雲端硬碟備份時不會撞號互相覆蓋。舊編號照用；`RecordingIds.timeOf` 新舊都認得（SegmentAssembler 用它推錄音時間）。手錶分段檔名用 `__` 分隔，不受影響。單元測試 `RecordingIdsTest`。iOS 之後也要用同一格式。


## iOS 跟上：佇列、管理者、裝置代碼、飲食語言、「檔案」分頁（2026-11-25，Mac mini）

- **大D的主機已部署**新版（`server.py`、`pairing.py`、`jobs.py`），`jobs_test.py` 10/10；真主機用 `/v1/jobs` 跑一筆真錄音：排隊 → 完成（`purged=true`）→ DELETE。原本配對的兩台都自動是管理者。
- **主機小改**：`GET /v1/jobs/<id>?wait=秒`（最多 1500）會等到做完或逾時才回。iPhone 在背景只能用系統的背景下載任務，沒辦法每幾秒查一次，所以用長等待拿結果；不帶 `wait` 跟以前一樣馬上回（Android 不受影響）。
- **錄音編號**：`RecordingID.make(prefix:)` = `[food_|imp_|call_]yyyyMMdd_HHmmss_<4碼>`，代碼存在各自的 UserDefaults（iPhone、Apple Watch 各一組）。匯入改加 `imp_`；通話錄音（廣播擴充寫的資料夾名還是時間）收進來時改成 `call_…_<代碼>`。`RecordingID.date(of:)` 新舊格式都認得。
- **佇列**（`LocalAI`、`GeminiJobs`）：health 有 `jobs` → 背景上傳到 `/v1/jobs`，工作編號存 `host_job.txt`，用背景下載任務查 `?wait=20`（App 在前景）/ `?wait=1500`（背景）；App 被停掉 / 強制關閉後重開，有 `host_job.txt` 就接著查、不重傳；主機回 404 重送一次；連不到超過 15 分鐘改用 Gemini / Apple；做完 DELETE。分析中的說明顯示「排隊中：前面還有 N 筆，約 X 分鐘」。報告「基本資料」多「隱私」行（`Meeting.hostCleanup`，文字跟 Android `cleanupText` 一樣；舊主機也寫「都已刪除」）。刪除還在排隊的錄音會通知主機丟掉。
- **管理者**：health / devices 回 `admin=false` 時，設定頁不顯示配對密碼、模型選單、裝置清單，多一行說明；管理者在裝置清單（科技模式）可「設管理者／改一般」。
- **飲食語言**：飲食頁「記錄這一餐」上方 國語／台語・國台語／客語＋腔調（跟主頁同一個設定）；飲食詳情頁本來就能換語言重新產生；Gemini 飲食也帶台語／客語說明（同一個 prompt）。台語、客語的飲食不走 Apple 裝置上的模型（聽不懂）。
- **「檔案」分頁**（`FilesView.swift`）：摘要、雲端備份卡（目前寫「準備中」）、全部／錄音／飲食篩選、每筆大小；點一筆：打開、分享錄音檔（m4a）、只刪錄音檔（保留報告）、刪除整筆，刪除前都確認。底部五個分頁平分寬度。
- **驗證**：模擬器配真主機：匯入一段錄音 → `imp_20261125_003533_9pgp` → 主機佇列 → 完成 → 主機上那筆已刪、報告有「隱私」行；「檔案」分頁、只刪錄音檔、飲食頁語言選擇看過。**未做**：Google 雲端硬碟備份（要先在 Google Cloud 建 iOS OAuth 用戶端）；真機上背景長等待；Apple Watch 錄音的新編號只編譯過、沒實測。

## iOS 介面重新設計：主題 A 清晰／C 暖和日常、新分頁（2026-11-25）

設計稿（三個方向的比較，使用者選 A、C）：Claude 的設計畫布「大D 介面重新設計」。**Android 也要跟上**，數值照下面：

- **主題**（設定 → 外觀主題，兩個選項；舊的深色 / 淺色 / 水墨 / 自動先拿掉，舊設定值一律變「清晰」；手錶維持深色）：
  - **清晰**（預設）：底 `#F5F6F8`、卡片白、框線 `#E3E6EB`、字 `#101828` / 次要 `#5D6675`、重點藍 `#1F5BD8`（單色，不用漸層）、錄音紅 `#D0312D`、成功 `#1E7A4C`、警告 `#A35A00`；卡片圓角 16。
  - **暖和日常**：底 `#FBF8F4`、卡片白、框線 `#EDE6DD`、字 `#2B2622` / 次要 `#6E655D`、重點＝錄音 珊瑚紅 `#C4492C`、飲食 / 成功 鼠尾草綠 `#3E7A58`；卡片圓角 22。
  - 新主題的小標題不再用大寫等寬字；語言選擇改成灰軌道＋白色滑塊（iOS 分段控制的樣子）。
- **底部分頁**：今天｜資料庫｜（中間錄音鍵）｜飲食｜設定。中間鍵任何分頁一按就錄、錄音中變停止鍵、長按可選「記錄飲食」。「檔案」分頁移到資料庫右上角的「管理」（同樣的功能，用 sheet 打開）。
- **今天**：日期＋「今天」大標；一張「開始錄音」卡（紅色錄音鍵、辨識語言、飲食／通話／匯入三個小按鈕）；處理中（顯示排隊位置）；今天的記錄清單（時間、國／台／客 或「餐」標籤、標題、摘要；右上今日熱量）。錄音中卡片改成一般卡片底：計時、語言、音量條（重點色）、紅色停止鍵。
- 未做：錄音中的全螢幕畫面（設計稿 A 的第 2 張）、報告頁改成分頁（重點／逐字稿／待辦／資訊）、資料庫把飲食也合進來。模擬器麥克風這次打不開，錄音中卡片沒實際看到。

**Android 已跟上（2026-11-25）**：`ui/theme/Color.kt` 的 `ClearPalette` / `WarmPalette`（同上色碼），`ThemeMode` 只剩 清晰 / 暖和日常（舊值當清晰），`Brand.CardRadius` 16 / 22；手錶一律推 dark。底部分頁 `BottomNav.kt`：今天｜資料庫｜中間錄音鍵（長按「記錄飲食」）｜飲食｜設定；「檔案」分頁改成資料庫右上「管理」（route `files`）。「今天」= `DashboardScreen.kt`（開始錄音卡、處理中含排隊、今天的記錄＋今日熱量）。語言選擇改成灰軌道白滑塊（`Segmented`）；錄音中卡片改一般卡片＋紅色停止鍵。啟動畫面改淺色。未做的項目同 iOS。

**排布與配色分開（2026-11-25，使用者要求，Android 已做，iOS 要跟上）**：設定裡兩個獨立選項，任意組合。
- **排布**（`layout_mode`：`quick` 預設 / `overview`；名字照用途取，**不要叫新版 / 舊版**，之後還會加其他排布）：**快錄**＝今天｜資料庫｜中間錄音鍵｜飲食｜設定（檔案在資料庫「管理」）；**總覽**＝主頁｜錄音｜飲食｜檔案｜設定（主頁是問候、快捷方塊、今日統計、最新報告，錄音頁有手機錄音卡，選中分頁是漸層膠囊）。1.1.87 存的 `new` / `classic` 讀成快錄 / 總覽。Android：`LayoutMode`、`OverviewDashboard.kt`、`BottomNav.kt` 的 `OverviewBottomNav`。
- **配色**（`theme_mode`：`clear` 預設 / `warm` / `dark` / `ink`，兩行兩格選）：深色、水墨用原本的調色盤（深色有漸層，水墨標題用襯線字）；手錶：水墨→水墨，其他→深色。舊值 light / system 當清晰。卡片圓角：清晰 16、暖和 22、深色 / 水墨 20。
- **iOS 已跟上（2026-11-25）**：`LayoutMode`（`layout_mode`：`quick` / `overview`，`RootView.swift`；1.1.87 的 `new` / `classic` 啟動時換成新值）、`OverviewDashboard.swift`（原本的主頁原樣搬回）、`OverviewBottomNav`；設定頁「排布」（快錄／總覽）＋「配色」（兩行兩格）。總覽時資料庫標題是「錄音」、沒有「管理」（有「檔案」分頁）。手錶：水墨→水墨，其他→深色。模擬器看過 快錄＋暖和日常、總覽＋深色。

**設定「介面」整合（2026-11-25，使用者要求）**：原本分開的「介面模式」「排布」「配色」三個區塊合成一個「介面」卡，裡面三列：排布（快錄 / 總覽）、資訊量（商用 / 科技，原介面模式，存值不變 ui_mode）、配色（四格）；三個選擇各自獨立。放在系統狀態卡後面。iOS 照做。
- **iOS 已跟上**：設定頁一張「介面」卡（系統狀態卡後面），三列 排布／資訊量／配色；存值不變。

## 飲食同步到健康（1.1.90）

- 設定 →「健康同步」：一個開關「飲食同步到健康」，預設關。打開時跳系統授權（只要求「寫入營養」，不讀任何健康資料）。
- **Android**：寫 Health Connect（`HealthSync.kt`，`androidx.health.connect:connect-client:1.1.0`）。每筆飲食一筆 `NutritionRecord`：時間＝錄音時間、餐別（早/午/晚/點心）、名稱、熱量、蛋白質、碳水、脂肪；`clientRecordId` ＝ 記錄 id（重複同步是更新不是重複），刪除記錄也從健康刪除。觸發點在 `MeetingStore.update`（飲食變成 DONE 或營養改了）與 `MeetingStore.delete`。打開開關時與「同步過去的記錄」會補寫所有已完成的飲食。
- **Google** ＝ Health Connect 本身；**Samsung Health** 沒開放一般 App 直接寫入，靠 Samsung Health → 設定 → Health Connect 同步（卡片上有「開啟」按鈕帶過去）。
- **Apple 健康**：只在 iOS，用 HealthKit 寫 `dietaryEnergyConsumed`、`dietaryProtein`、`dietaryCarbohydrates`、`dietaryFatTotal`（同一個 HKCorrelation food，metadata 放記錄 id 以便更新 / 刪除）。設定卡片一樣叫「健康同步」，列出 Apple 健康；Android 卡片上 Apple 那列只寫「只在 iPhone 版」。
- 隱私說明頁：`HealthPrivacyActivity`（Health Connect 授權畫面的「privacy policy」連結會開它）。

- **iOS 已跟上**：`HealthSync.swift`（HealthKit，只要求寫入 4 種營養、`read: []`）。每筆一個 `HKCorrelation(.food)`，correlation 與四個樣本都帶 `HKMetadataKeySyncIdentifier`＝記錄 id、`HKMetadataKeySyncVersion`＝現在毫秒，`HKMetadataKeyFoodType`＝標題「：」後面；kcal＝0 不寫（之前寫過就刪）。觸發：`MeetingStore.save`（飲食變 DONE 或營養/標題/時間改了）、`MeetingStore.delete`。設定「健康同步」卡在「介面」卡後面（iOS 沒有飲食記錄區塊），列 Apple 健康 / Google 健康 / Samsung Health（後兩個寫「只在 Android 版（Health Connect）」），「同步過去的記錄」、「上次同步 M/d HH:mm · N 筆」。entitlement `com.apple.developer.healthkit`，`NSHealthUpdateUsageDescription` / `NSHealthShareUsageDescription`（繁中）。模擬器驗過：授權畫面只有寫入、補寫、重複同步是更新不是重複、刪除記錄健康也刪。真機簽章需要 App ID 有 HealthKit（Xcode 自動簽章會加；使用者自己按）。

## 飲食熱量改用食藥署資料（1.1.92）

- App 內建 `app/src/main/assets/nutrition/tfnd.json`（278 KB，2,122 種食物，每 100 克的熱量、蛋白質、脂肪、碳水、纖維、糖、鈉）。來源：衛福部食藥署「食品營養成分資料集」（政府資料開放授權條款－第1版，可商用、要標示來源；「關於與授權」→「內建資料」有寫）。更新：下載 ZIP 後跑 `python -I tools/gen_tfnd.py <zip>`（同一食物不同取樣月份會合併取平均）。
- 提示詞（`FoodLog.PROMPT` / `TEXT_PROMPT`）附上資料庫名稱清單（約 1.3 萬字），AI 把一餐拆成食材，每樣一行 `ITEM: 食物=…; 份量=…; 克=…; 對照=<清單完全相同的名稱或 無>; kcal=…; protein=…; carbs=…; fat=…`，油、糖、醬料另列一行。
- `FoodLog.finish`：對照名稱完全相同、而且跟 AI 自己估的熱量差在 0.4～2.5 倍內，才用資料庫數字（克數 × 每 100 克）；否則用 AI 的。App 自己產生「## 飲食內容」表格（多一欄「來源」：食藥署：名稱 / AI 估算）與「## 合計」，摘要改成「午餐約 X 大卡，蛋白質 Yg」。沒有 ITEM 行（舊格式、大D的主機目前的提示詞）就照舊。
- 大D的主機的飲食提示詞還沒改（Qwen3-8B 多 1.3 萬字清單會慢），之後再評估。
- iOS 要照做：同一份 tfnd.json、同樣的提示詞與 ITEM 格式、同樣的 0.4～2.5 倍檢查與表格。測試：`FoodDbTest`。

- **iOS 已跟上**：`ios/Dylan/Nutrition/tfnd.json`（同一份，複製過來；更新時兩邊一起換）、`FoodDB.swift`（`FoodDB.find` / `promptList`，`FoodLog.parseItems` / `finish`，同樣的完全相同名稱＋0.4～2.5 倍檢查、表格「來源」欄、合計、摘要）、`GeminiClient.foodPrompt`（有資料就用 `foodDBPrompt`，照抄 Android dbPrompt；舊版留 `legacyFoodPrompt`）、`MeetingStore.geminiReplied` 走 `FoodLog.finish`（大D的主機沒 ITEM 行 → 照舊）。Apple 裝置端模型（飲食用 `AppleAI.food`）沒有帶清單（1.3 萬字超過它的上下文），照舊 AI 估。設定最下面「內建資料」卡（iOS 沒有關於頁）。FoodDbTest 的案例用 Swift 跑過全過；真的 Gemini 飲食錄音還沒在 iOS 跑過。

## 拍照記錄飲食（1.1.93）

- 入口：快錄的中間錄音鍵長按 → 選單「說：記錄飲食」「拍：拍照記錄」「拍＋說：拍照再補一句」；飲食分頁「記錄這一餐」下面多一顆「拍照記錄（最多 3 張）」（兩種排布都有）。拍照畫面可以切換「只拍照 / 拍照＋口述」，相機或相簿，一餐最多 3 張。
- 照片：系統相機（FileProvider，不需要相機權限）或系統照片選擇器（不需要權限）。一律轉正、縮成長邊 768 px、JPEG 品質 80（約 60–120 KB），重新編碼順便去掉 EXIF（GPS）。存成記錄資料夾的 `photo_1.jpg`…（`FoodPhotos.kt`），Drive 備份自動包含。
- 只拍照：建一筆 `food_` 記錄，`source = "photo"`、長度 0，詳情頁顯示「拍照 時間」、不顯示辨識語言。拍＋說：照片先放 `FoodPhotos.pendingForVoice`，手機錄音開始時接進那筆飲食記錄。
- 處理：有照片一律走 Gemini（`gemini-3.8-flash` / `3.5-flash-lite`，免費額度就夠；768 以內一張約 258 token），照片用 `inline_data` 夾在請求裡，有錄音照舊上傳。大D的主機與組合式還看不懂圖片，有照片時不走。沒有 Gemini 金鑰 → 失敗訊息「照片辨識飲食需要 Gemini（免費）」。
- 提示詞多兩條：依照片估份量、照片與口述不同以口述為準；看到包裝「營養標示」就照標示算，「對照」填「營養標示」→ 表格來源欄寫「營養標示」，合計寫幾樣依營養標示。其他照樣對照食藥署資料。
- 詳情頁上方顯示照片（點一下全螢幕）。iOS 要照做（PHPicker / 相機需要 NSCameraUsageDescription）。

- **iOS 已跟上**：`FoodPhotos.swift`（縮圖：`UIGraphicsImageRenderer` 轉正、長邊 768、`jpegData(0.8)` 重新編碼不帶 GPS；`FoodPhotoSheet` 只拍照／拍照＋口述、相機＋`PhotosPicker`、最多 3 張；`FoodPhotoStrip` 詳情頁最上面、點一下全螢幕）。入口：快錄中間錄音鍵長按「說：記錄飲食」「拍：拍照記錄」「拍＋說：拍照再補一句」，飲食分頁「拍照記錄（最多 3 張）」。只拍照 source = photo、長度 0、沒有 lang，詳情「拍照 時間」、沒有辨識語言；拍＋說照片放 `FoodPhotos.pendingForVoice`，`PhoneRecorder.begin` 接進記錄（錄不了音就改成只拍照的記錄）。有照片一律 Gemini（只有照片時跳過上傳直接 generate，`generateBody` 夾 inline_data；免費 flash 模型），隱私模式或沒金鑰就失敗並寫原因。提示詞兩條、對照=營養標示 → 來源「營養標示」、合計寫幾樣依營養標示。NSCameraUsageDescription 繁中。模擬器驗過：相簿選 2 張 → 768 px、沒有 GPS；沒金鑰的失敗訊息；詳情照片與全螢幕。真的 Gemini 照片辨識、相機（模擬器沒有）、拍＋說（模擬器麥克風不能錄）還沒驗。
- **iOS 拍攝地點／錄音地點（跟 Android 4e3146d）**：iOS 之前完全沒有地點，這次一起補：`ios/Dylan/Geo.swift`（`GeoFix` 存記錄資料夾 `geo.json`，欄位跟 Android 一樣 lat/lon/accuracy/at/place/source；`GeoStore.save` 用 CLGeocoder 繁中反查，`placeName` 照 Android 去重與中外文接法；`GeoLocator` 用 CLLocationManager 要一次新定位、最多 20 秒，拿不到用 10 分鐘內的最後位置）。權限 NSLocationWhenInUseUsageDescription（繁中），第一次按錄音或打開拍照時問一次（`asked_location`），拒絕照樣錄 / 拍、只是沒有地點。手機錄音（含拍＋說）開始時定位；只拍照：打開拍照畫面就開始定位，送出後最多再等 5 秒存進記錄再交給 AI（取消或選拍＋說就停掉）。AI 提示詞時間後面加「，錄音地點：…」（只拍照是「，拍攝地點：…」）。顯示：詳情頁標題下「地點 …（±N m）›」、報告「基本資料」加「地點」，點了開 Apple 地圖。手錶錄音在 iOS 還沒有地點（Android 由手機代為定位）。模擬器驗過：地名組法 4 例、放一個 geo.json 後詳情與基本資料都顯示地點；真的定位（要使用者允許定位）還沒驗。

## 不到 1 秒的錄音不送辨識（1.1.94）

- 手機錄音（會議、飲食口述）一按就停、不到 1 秒（`PhoneRecordingService.MIN_RECORDING_SEC`）：整筆刪掉、不送辨識，錄音卡顯示「錄音不到 1 秒，沒有送出辨識」，手錶遙控的會收到「錄音不到 1 秒，已取消」。「拍＋說」有照片時口述太短 → 當成只有照片照樣處理。
- 手錶錄音也一樣：`ProcessMeetingWorker` 開頭在分段全部到齊後檢查 audio.wav 長度，不到 1 秒就刪掉。匯入的檔案、通話錄音不受影響。iOS 要照做。

- **iOS 已跟上**：`MeetingStore.assemble` 分段接好後檢查（`minRecordingSec` = 1.0，只看 source phone / watch）：飲食有照片 → 刪錄音、長度 0，當成只有照片處理；否則整筆刪掉，手機錄的 `PhoneRecorder.tooShort()` 顯示「錄音不到 1 秒，沒有送出辨識」（跟「沒有錄到聲音」同一個提示），手錶錄的回報「錄音不到 1 秒，已取消」。模擬器用兩筆 0.5 秒的假分段驗過（手錶那筆刪掉、飲食＋照片那筆變只有照片）。

## 水墨背景畫（1.1.95）

- 水墨配色多一個「背景畫」選擇（設定 → 介面 → 配色選水墨才出現）：孤舟（預設）/ 荷塘 / 魚蝦 / 無，存在 `ink_bg`（boat / lotus / shrimp / none）。
- 畫是原創、程式產生的（`tools/ink_bg.py`，`設計/水墨背景` 有 SVG 原圖與比較圖；一共畫了 5 張，使用者選了孤舟寒江、荷塘清趣、魚蝦戲水）。App 用 1080×2400 WebP（`res/drawable-nodpi/ink_bg_*.webp`，各約 20 KB），鋪滿整個螢幕（含狀態列後面），ContentScale.Crop，捲動時背景不動。
- 有背景畫時：卡片底色 86% 不透明、分頁列 90%，畫隱約透出來，字照樣清楚。畫都放在邊角與下方，日期、標題、卡片位置留白。
- iOS 要照做：同樣三張 WebP（iOS 14+ 支援）、同樣的選擇與透明度。

- **iOS 已跟上**：`ios/Dylan/InkBG/ink_bg_{boat,lotus,shrimp}.webp`（同三張，複製過來）；`InkBg`（`ink_bg`，預設 boat）與 `AppBackdrop`（`ThemeStore.swift`：宣紙底＋畫 aspect-fill 鋪滿含狀態列、捲動不動）；`Brand.painting` / `Brand.cardFill`（卡片 86%）、兩種分頁列 90%。設定「配色」下面水墨才出現「背景畫」分段＋說明。換畫不會整頁重畫（只有切到 / 切離「無」才重畫，因為卡片透明度要變）。模擬器看過三張畫、快錄與總覽。

## 深色改成浮世繪（1.1.96）

- 配色「深色」（dark）拿掉，改成「浮世繪」（`ukiyoe`）。舊的 `theme_mode = dark` 讀成浮世繪。手錶照樣是深色（OLED 省電；只有水墨會推到手錶）。
- 浮世繪是淺色版畫風：和紙底 #F0E4C8、卡片 #F8F2E4、墨字 #2A2522、重點普魯士藍 #1E3A6E、錄音朱紅 #C8402B、成功松綠 #2F5E4C；卡片圓角 12；標題用襯線字（跟水墨一樣）。`UkiyoePalette`、`Brand.isUkiyoe`。
- 背景畫（設定 → 介面 → 配色選浮世繪才出現「背景畫」）：藝伎武士（預設）/ 靈鶴 / 大阪城 / 無，存在 `ukiyoe_bg`（geisha / crane / castle / none）。圖在 `res/drawable-nodpi/ukiyoe_bg_*.webp`（1080×2400，各約 40–50 KB），原創、`tools/ukiyoe_bg.py` 產生（`設計/浮世繪背景` 有 6 張 SVG 與比較圖；使用者選了後三張）。
- 畫的最上面一道普魯士藍漸層（版畫天空），只在狀態列後面 → 有背景畫時狀態列改淺色圖示（導航列維持深色圖示）。`AppTheme.art` 是目前要鋪的畫（水墨或浮世繪），卡片 86%、分頁列 90%。
- iOS 要照做。

- **iOS 已跟上**：`ThemeMode.ukiyoe`（取代 dark；存的 dark 讀成 ukiyoe；`Palette.dark` 只剩手錶用）、`Palette.ukiyoe`（照上面的色碼，平塗、圓角 12、`Brand.serifTitles` 襯線標題、`isNew` 樣式）、`UkiyoeBg`（`ukiyoe_bg`，預設 geisha）、`ios/Dylan/InkBG/ukiyoe_bg_*.webp`；`ThemeStore.art` 是要鋪的畫（水墨或浮世繪）。狀態列：SwiftUI 沒有 API，`StatusBar`（ThemeStore.swift）把根 UIHostingController 的 preferredStatusBarStyle 換成依 `statusOnDark` 回答（有浮世繪畫 → 淺色圖示，其他 → 深色圖示）。模擬器看過：舊的深色開起來是浮世繪＋藝伎武士、狀態列白字；選「無」變回深色字。

## 飲食內容改成清單（1.1.97）

- 報告裡有「熱量」欄的表格（飲食內容）不再一欄一欄排（7 欄擠在一行，「來源」被擠成一字一行），改成一張卡、一樣食物一段：「食物名 …… 366 大卡」／「一碗 · 約 200g · 蛋白質 6g · 碳水 82g · 脂肪 1g」／來源小標籤（食藥署：名稱＝綠、營養標示＝藍、AI 估算＝灰）。欄位用表頭名字找，舊格式（沒有來源欄）也適用。`ReportViews.kt` 的 `FoodTable`。
- 其他表格的欄位改成自動換行（FlowRow），不會擠成直排。iOS 要照做。

- **iOS 已跟上**：`ReportViews.swift` 的 `FoodList`（`ReportView.grouped` 把有「熱量」欄的連續列合成一張卡；欄位用表頭名字找；來源標籤 食藥署＝success、營養標示＝blue、AI 估算＝faint，各 10% 底色）。其他表格 iOS 本來就是一列一張小卡、一欄一行（不會擠），沒改。模擬器看過三種來源。

## 首頁問候（1.1.98）

- 快錄的「今天」頁大標不再寫「今天」，改成有溫度的問候（`ui/Greeting.kt` 的 `greetingFor`）：大標依時段（早安 / 週末早安 / 午安 / 下午好 / 傍晚好 / 晚上好 / 夜深了），下面一句小字依時段、星期與今天記了什麼（中午沒記午餐會問「午餐吃了嗎？」、晚上說今天記了幾筆、吃超過目標會提醒明天清淡一點、星期五打氣、週末放鬆）。同一天同一時段固定同一句，每分鐘檢查時段。總覽排布的主頁也用同一套（取代原本只有早安 / 午安 / 晚安）。底部分頁名字照樣叫「今天」。測試：`GreetingTest`。iOS 要照做。

- **iOS 已跟上**：`ios/Dylan/Greeting.swift`（`Greeting.at` 照抄 greetingFor 的時段、星期與句子，依一年中的第幾天挑；`Greeting.now` 照 Android 呼叫處算今天的記錄數、午／晚餐、熱量）。快錄的「今天」：日期、問候大標（水墨／浮世繪用襯線字）、一句小字；總覽主頁：大標、小字、日期（淡色）。都用 `TimelineView(.everyMinute)` 每分鐘更新。GreetingTest 的案例用 Swift 跑過全過；模擬器看過兩種排布。

## 暖和改成台灣（1.1.99）

- 配色「暖和」（warm）拿掉，改成「台灣」（`taiwan`），以科技為主題的夜藍深色——現在唯一的深色配色。舊的 `theme_mode = warm` 讀成台灣。手錶照樣深色。
- 配色 `TaiwanPalette`：底 #08121D、卡片 #12212F、surfaceHigh #1A2D3E、surfaceHigher #223A4F、框線 #24435A、重點晶片青 #2CC8D8、藍 #4F9BE0、梅花紅 #E0475B（錄音、violet）、成功 #3DD6A0、警告金 #E9B949、錯誤 #FF6B6B、字 #E6F1F5 / #8FA8B6 / #5E7685；主要按鈕底 #178C9C（白字）。卡片圓角 16、單色重點。`Brand.isDark`＝台灣。
- 深色：狀態列、導航列都用淺色圖示（`WristAI_ProjectTheme(onBarsChanged = (statusDark, navDark))`；浮世繪有背景畫時只有狀態列淺色）。
- 背景畫（配色選台灣才出現「背景畫」）：島嶼電路（預設）/ 晶圓 / 夜城 / 無，存在 `taiwan_bg`（island / wafer / city / none）。圖在 `res/drawable-nodpi/taiwan_bg_*.webp`（各約 26–34 KB），原創、`tools/taiwan_bg.py` 產生，不用任何公司名稱或商標；島嶼電路是照實際海岸經緯度畫的點陣台灣、北回歸線、台北—新竹—台中—台南—高雄的連線。
- iOS 要照做。
- **iOS 已跟上**：`ThemeMode.taiwan`（取代 warm；存的 warm 讀成 taiwan）、`Palette.taiwan`（照上面色碼，isDark、accent 單色 #178C9C 給按鈕、cyan #2CC8D8 當重點字色、圓角 16、isNew 樣式）、`TaiwanBg`（`taiwan_bg`，預設 island）、`ios/Dylan/InkBG/taiwan_bg_*.webp`。深色 → `preferredColorScheme(.dark)`（home indicator 淺色），`statusOnDark` 對任何深色配色都成立（狀態列淺色圖示）。模擬器看過三張畫、狀態列白字，換回浮世繪後狀態列照舊。

## 國語夾英文、更多辨識語言（2026-11-26）

- **國語夾英文**：Gemini 共用規則（`GeminiReportGenerator.TYPE_RULES`）加一句：夾在中文裡的英文（術語、縮寫、人名、品牌、產品名）逐字稿和報告都照原文寫英文，不翻譯、不寫成同音字。國語提示文字改「夾雜英文也選這個」。
- **其他語言**（`SpeechLang`）：英語 `en`、日語 `ja`、韓語 `ko`、粵語 `yue`、越南語 `vi`、泰語 `th`、印尼語 `id`；每個有一字標籤（英日韓粵越泰印）、手機內建辨識的 `locale`（en-US…）。`other` = 這七個。
  - 選單：國語 / 台語 / 客語 / 其他 ▾（分段控制第 4 格，點了開選單，選了顯示語言名；`Segmented(reclickable=)`）。主頁、飲食、詳情頁共用 `LangPicker`。
  - Gemini：`geminiNote` 要求逐字稿照原文（粵語寫粵語字），標題、摘要、報告用繁體中文。
  - 大D的主機：health 多 `langs`（陣列）才送；舊主機沒有這欄 = 只有 zh/nan/hak，其他語言會寫「大D的主機還不能辨識英語。這次改用 Gemini。」
  - 舊的手機內建辨識（Claude 路線）用該語言的 locale。三星錄音機（Galaxy AI）的語言在錄音機自己設。
  - 手錶：`SpeechLangs.LANGS` 加同一組代號，手錶語言頁自動列出。
- **待做**：主機端（Mac mini）英語等語言的辨識（例如 Whisper / SenseVoice）與國語夾英文的改善、Qwen 報告提示詞同樣規則；iOS 跟上。
- **iOS 已跟上**：`SpeechLang`（UIMode.swift）加 en/ja/ko/yue/vi/th/id，`label` / `short` / `tag` / `hint` / `locale` / `spoken` / `other` 照 Android；`geminiNote` 一字不差（`GeminiClient.prompt` 改用它）；`typeRules` 加國語夾英文那兩行。`LangPicker`：國語 | 台語 | 客語 | 其他 ▾（第 4 格是 SwiftUI `Menu`，選了顯示語言名、打勾），主頁兩種排布、詳情頁共用。大D的主機：`Health.langs`（沒有這欄 = zh/nan/hak），不支援就不送，engineNote 寫「大D的主機還不能辨識英語。這次改用 Gemini。」。Apple 備援：其他語言用該語言的 locale 辨識（`AppleAI.transcribe(locale:)`）。逐字稿語言標籤顏色：其他語言用重點色。Apple Watch：iOS 手錶沒有語言清單，手錶錄音用 iPhone 上選的語言，新語言自動適用。模擬器看過選單、選粵語後那格與說明。
- **主機（local-ai/server.py）已做一部分**：health 加 `"langs"`（目前 zh/nan/hak，跟以前一樣；要加別的語言時把代號放進 `LANG_ASR`）；Qwen 報告共用規則加國語夾英文那兩行（多一句：辨識把英文聽成同音中文字時依上下文改回英文）。還沒做：多語言語音辨識（Whisper / SenseVoice 要先下載模型、實測），以及 FunASR paraformer-zh 夾英文的實測。主機上執行中的那份要重新部署、重啟才生效。

## 報告語言、介面語言設定（2026-11-26）

- **報告語言**（`ReportLang.kt`，設定 `report_lang`：auto / zh / en / ko；auto = 跟介面語言：中文 → 繁中、韓文 → 한국어、其他 → English）。`ProcessMeetingWorker.doWork` 開頭設 `ReportLang.active`。
  - 提示詞只有中文一份：`ReportLang.localize` 換章節標題（## Summary / ## 요약…）、表頭、說話者代號（Speaker A / 화자 A）、「未知」「無」等固定字，最後加一條「報告語言」規則（覆蓋前面的繁中要求；逐字稿照原文；NUTRITION/ITEM 行維持中文欄位與餐別）。Gemini（`generateContent` 的 systemInstruction）、組合式（`Pipeline`）、Claude（`ReportGenerator`）都套用。
  - 解析三種語言都認得：`Speakers.namesFromReport`、`ReportViews`（說話者表格、摘要「無」、飲食表格欄位）、`LongMeeting` 名單。
  - 飲食報告 App 自己產生的「飲食內容 / 合計 / 來源 / 摘要」跟著報告語言（`FoodWords`）；NUTRITION 的餐別一律中文（健康同步、問候語靠它）。
  - 大D的主機：送 `X-Report-Lang`（主機還沒實作，照舊中文）。
  - 測試：`ReportLangTest`。
- **iOS 已跟上（報告語言）**：`ios/Dylan/ReportLang.swift`（`ReportLang` 照 Android：`localize` 換章節標題、表頭、說話者代號、固定字，規則文字一字不差；`isSpeakerHeading` / `isSummaryHeading` / `isNone` / `isSpeakerColumn` / `isNameColumn` / `isSpeakerCode` / `isUnknownName`；`FoodWords` 三種語言）。Gemini 的 systemInstruction 套 `ReportLang.current.localize`；`FoodLog.finish` 用 `FoodWords`；`Speakers.names`、`fillEmptySummary`、`summarySection`、報告表格（飲食欄位別名、「None / 없음」當空白）、逐字稿說話者（Speaker A / 화자 A）三種都認得；大D的主機送 `X-Report-Lang`。Apple 裝置端整理的報告還是中文標題（Apple 模型那條沒改）。
- **主機（local-ai/server.py）已做**：讀 `X-Report-Lang`（zh/en/ko，沒有 = 繁中），`localize()` 套在 Qwen 的報告、長錄音筆記、飲食提示詞；逐字稿的說話者代號跟著換成 Speaker A / 화자 A。主機上執行中的那份要重新部署、重啟才生效。
- **介面語言**（`AppLocale.kt`）：跟系統 / 繁體中文 / English / 한국어。13+ 用系統的個別 App 語言（`LocaleManager`，`res/xml/locales_config.xml`），12 以下存設定、`MainActivity.attachBaseContext` 套用。設定頁「介面」卡最上面兩個選擇。字串抽到 `strings.xml` 的工作接著做。

## 介面多語言：繁中 / English / 한국어（2026-11-26）

- **做法**：程式照舊寫中文，顯示前查表。`shared/.../I18n.kt`：`"中文".tr`、`"今天記了 {0} 筆".trf(n)`（{0}{1} 可換順序）；查不到 → 原文。對照表 `shared/src/main/assets/i18n/strings.json`（{"中文": {"en", "ko"}}，約 920 句），**iOS 直接用同一份**。
- `I18n.lang` 在 `WristAiApp` / `WearApp` 啟動時依介面語言設好；介面語言換了 → `WristAiApp.restartIfLanguageChanged` 重啟 App（列舉、一開始就算好的字才會換；錄音中不重啟）。日期：`I18n.locale`、`I18n.weekdayShort`。
- 手錶跟手機的介面語言：`PATH_UI_LANG`（跟主題一起推），手錶存成 override，畫面開著就重開。
- **不翻的**：提示詞、存檔用的識別字（步驟名稱、餐別、`hostCleanup` 存中文原文、顯示時 `.tr`）、比對用的字（`== "…"`、`in setOf`、表格欄位名）。
- 工具：`tools/i18n_wrap.py`（把顯示用中文包成 `.tr`/`.trf`，有排除規則）、`tools/i18n_keys.py --missing`（列出沒翻的句子）。新增文字：寫中文加 `.tr`，跑 `--missing`，把英文、韓文補進 strings.json。`I18nTest` 會檢查每句都有翻、參數一致。
- 名稱：大D → Dylan；大D的主機 → Dylan Host / Dylan 호스트。
- 模擬器英文、韓文、繁中逐頁看過（今天、資料庫、飲食、設定、詳情）；App 內切語言會重啟並生效。手錶畫面沒在模擬器看（只有編譯）。
- **iOS 已跟上（介面語言）**：`ios/Dylan/I18n.swift`（`"中文".tr`、`"…{0}…".trf(x)`，查 `ios/Dylan/i18n/strings.json`——共用表的複本，改了共用表要跑 `python3 tools/i18n_ios.py --sync`）。語言設定 `ui_lang`（auto / zh / en / ko；auto 跟系統：中文 → 繁中、韓文 → 한국어、其他 → English），啟動時決定；iOS 不能自己重啟，換了會提示「從 App 切換器把大D 往上滑關掉，再重新開啟」。日期：`Fmt.locale` 啟動時設成 `I18n.locale`。設定「介面」卡最上面「介面語言」「報告語言」兩個分段選擇。
  - 工具 `tools/i18n_ios.py`：`--wrap 檔案…`（把顯示用中文包成 .tr / .trf，`\(x)` 換成 {0}；不包比對、鍵、步驟名稱、原始字串、提示詞）、`--missing`、`--sync`。iOS 獨有的 242 句已補進共用表（英文、韓文）。
  - 不翻的：提示詞（Gemini、Apple、geminiNote）、存檔的步驟名稱（aiStep；顯示時 `.tr`，排隊文字 `LocalAI.isQueueText` 中文與目前語言都認得）、比對用的字。
  - 還沒做：Apple Watch（iOS 手錶 App 還是中文；Android 手錶跟手機介面語言）、系統權限說明文字（相機、定位、健康、麥克風仍是中文，要加 InfoPlist.strings）。模擬器看過英文的主頁、錄音清單、詳情、設定，以及切回繁中；韓文沒逐頁看。

## 即時翻譯（2026-11-26，獨立一頁）

- **頁面** `ui/LiveTranslateScreen.kt`（route `translate`）：說的語言（同錄音的辨識語言）、翻譯成（繁中 / English / 한국어 / 日本語，預設介面語言，跟來源一樣就中↔英）、開始錄音並翻譯 / 開始翻譯（目前的錄音）/ 停止翻譯 / 停止錄音、字幕清單（原文小字、譯文大字，新的在下面自動捲）。入口：主頁錄音卡的「文A 翻譯」、手機錄音中卡片的「即時翻譯」（`TranslatePage.open()`）。
- **引擎** `LiveCaptions.kt`：`PhoneRecordingService` 錄音迴圈 `LiveCaptions.feed` → 佇列 → pipe → 手機內建辨識（`EXTRA_AUDIO_SOURCE` + 分段 + 暫時結果，Android 13+），一段結束 / 出錯自動接下一段，錄音不受影響。一句辨識完 → ML Kit 裝置端翻譯（`com.google.mlkit:translate`，每種語言第一次下載約 30 MB）；翻成中文是簡體 → ICU `Hans-Hant` 轉繁體。錄音停止時字幕一起停。
- 離線語音沒有那個語言：`triggerModelDownload`（系統詢問下載，同一語言這次開 App 只問一次），這次改用線上辨識，畫面寫「聲音會傳到 Google 辨識」。台語、客語、粵語不支援（手機辨識不了）。
- **手錶**：每句譯文 `PATH_CAPTION` 推給手錶，手機錄音中畫面顯示最新一句（最多 3 行）。
- 測試：debug 版可用 `adb shell am start -n com.example.wristai/.MainActivity --es debug_caption_wav <app 內的 wav> --es debug_caption_lang en --es debug_caption_target zh` 餵一個 16 kHz 單聲道 WAV（模擬器沒辦法說話）。模擬器實測：Windows TTS 英文 → 線上辨識 → 繁中譯文正確。手錶顯示沒在模擬器看過。

- **2026-11-26 修正**：三星手機預設的辨識服務可能不接受直接送錄音（Fold5 中→英沒有字幕）。`LiveCaptions.engines`：離線 → Google 線上服務（明確指定元件）→ 其他服務；同一個服務連續出錯 3 次而且一句都沒聽到就換下一個，全部不行才顯示錯誤代碼。翻譯成多了越南語（Tiếng Việt）。
- **大D的主機語言**：不再依 health 的 `langs` 擋掉英語等語言，一律送給主機（`X-Lang`），主機辨識不了會回錯誤、再改用別的引擎。

## iOS：從相簿選影片匯入（2026-11-26，只有 iOS）

- 「匯入」按鈕改成先選來源：「從檔案選（錄音、影片、文字）」或「從相簿選影片」（`ImportSources`，AudioImport.swift；主頁快錄的匯入方塊、錄音頁的「匯入」）。相簿用系統的 `photosPicker`（私密取用，不用照片權限），一次最多 5 段；`VideoFile`（Transferable）把影片複製到暫存（檔名不變，標題就是影片檔名），照一般檔案匯入：`CallInbox.mix` 只取音軌，影像不存，暫存用完就刪。
- 原本「檔案」選檔、從別的 App 分享 / 打開方式送來的影片本來就能匯入（`public.movie`）。
- 選單掛在頁面層的 background（同一個 view 上同時掛 fileImporter / confirmationDialog 會互相吃掉）。
- 模擬器驗過：相簿放一段 7 秒、有國語語音的影片 → 匯入成一筆只有 AAC 聲音的記錄 → 大D的主機產生報告（標題、摘要正確）。Android 沒有這個入口（Android 可以從相簿分享給 App）。

## iOS：即時翻譯、語言都送主機（跟 Android decfa47、9b5d011）

- **即時翻譯頁**（`ios/Dylan/LiveTranslateView.swift`，全螢幕；`TranslatePage.shared.open()`）：說的語言（同錄音的辨識語言）、翻譯成（繁中 / English / 한국어 / 日本語 / Tiếng Việt；預設介面語言，跟來源一樣就中↔英）、開始錄音並翻譯 / 開始翻譯（目前的錄音）/ 停止翻譯 / 停止錄音、字幕清單（原文小字、譯文大字，自動捲到最新）。入口：快錄主頁錄音卡「文A 翻譯」、總覽主頁「文A 即時翻譯」、兩種錄音中卡片的「即時翻譯」。
- **引擎**（`ios/Dylan/LiveCaptions.swift`）：PhoneRecorder 的音訊 tap → `LiveCaptions.feed` → `SFSpeechAudioBufferRecognitionRequest`（先手機上辨識；手機上起不來就改 Apple 線上辨識並寫說明），句尾標點或停頓 1.5 秒算一句，一段結束自動接下一段。翻譯用 Apple「翻譯」框架：`LiveTranslateHost` 掛在 App 最外層，iOS 18 以上 `.translationTask` 拿 session 一句句翻（第一次用某語言系統會問要不要下載）；iOS 17 以下只顯示原文。錄音停止字幕一起停。連續 3 次出錯又沒聽到東西就停字幕並顯示「手機的語音辨識沒辦法邊錄邊辨識（錯誤 N）…」（沒人說話 1110、取消 216/301 不算）。台語、客語、粵語不支援。權限：`NSSpeechRecognitionUsageDescription`（繁中，第一次開始翻譯時問）。
- **手錶**：每句譯文 `pathCaption`（/wristai/caption）推給手錶，手錶錄音頁的狀態文字顯示「文A 最新一句」。
- **語言都送大D的主機**：iOS 拿掉 `Health.langs` 的擋（主機辨識不了會回錯誤，照常改用別的引擎）；詳情頁選其他語言時多一行「逐字稿照X原文寫，報告用報告語言；大D的主機辨識不了時會改用其他引擎。」
- **主機（server.py）**：en/ja/ko/vi/th/id/yue 交給 Breeze（Whisper）並指定 Whisper 語言（粵語用 zh），不再用國語的 FunASR；這些語言的逐字稿不做簡轉繁（粵語照轉）；health 的 langs 列出全部。英文等的準確度沒實測；主機上執行中的要重新部署才生效。
- 測試：debug 版放 `Documents/debug_caption.json`（{"file","lang","target"}）會把那個音檔照實際速度餵進字幕。模擬器的語音辨識起不來（kLSRErrorDomain 300，手機上辨識與線上都一樣），所以字幕與翻譯只在模擬器驗過頁面、失敗時的說明與改線上；真的字幕要在 iPhone 上試。

## 膳食纖維（2026-11-27）

- `Nutrition.fiber`（JSON `fiber`，舊記錄 0）、`Item.fiber`、`FoodDb.Entry.fiber`（tfnd.json 的 `fib`）。提示詞 NUTRITION / ITEM 行多 `fiber=<整數>`，規則「fiber 是膳食纖維（克），算在碳水裡面，不能超過碳水」。
- `fit` 縮小碳水時纖維同比例縮、不超過碳水；表格多「纖維(g)」欄（三語），合計行「碳水 Xg（纖維 Xg）」。AI 自己寫的表格有纖維欄也會讀。
- 顯示：詳情頁頂端第 4 格「纖維」（舊記錄顯示 —）、今日飲食多一行、飲食清單每筆（0 不顯示）。Health Connect 寫入 `dietaryFiber`。
- 營養素不能超過重量：`FoodLog.fit`（蛋白質＋碳水＋脂肪 ≤ 克數，超過依比例縮、熱量照 4/4/9 重算），ITEM 與 AI 自己寫的表格（`fixTable`，克數從份量欄）都套用；舊記錄啟動時修一次（`nutrition_repair_v2`）。

## iOS：飲食營養修正（跟 Android bc57634、d183692）

- `GeminiClient.parseNutrition` 照 Android 放寬：全形＝／：、逗號分隔、中文欄位（餐別／熱量／蛋白質／碳水／脂肪）、粗體 **NUTRITION：**；`stripNutrition` 一樣認得這些寫法。
- `FoodLog`（FoodDB.swift）：`fit`（蛋白質＋碳水＋脂肪超過重量就依比例縮小、熱量照 4／4／9 重算）套在 AI 與營養標示的 ITEM 行；沒有 ITEM 行（大D的主機、舊格式）時 `fixTable` 修 AI 寫的表格（份量欄的克數、拿掉 AI 合計列、換掉合計那一行、摘要重寫），沒改就 `fillFromTable` 用表格加總補 NUTRITION 缺的數字。兩個飲食提示詞加「每樣食物的蛋白質＋碳水＋脂肪（克）加起來不能超過它的重量…」。
- 開 App 時修舊記錄一次（`MeetingStore.repairNutrition`，`nutrition_repair_v2`；存檔時健康同步跟著更新）。
- 主機 server.py 的 FOOD_SYSTEM 加同一條規則（要重新部署才生效）。
- 驗證：照 NutritionParseTest 的 11 個情況用 swiftc 跑過全部通過；模擬器開一次 App，修正跑過、旗標設好，三筆飲食記錄不需要改。

## iOS：膳食纖維（跟 Android c725a7b）

- `AppleAI.Nutrition.fiber`（舊記錄沒有 → 0；自訂解碼，缺欄位不會整筆讀不到）、`FoodDB.Entry.fiber`（tfnd.json 的 fib）、`FoodLog.Item.fiber`；`fit` 之後纖維用 `fiberWithin` 跟碳水同比例縮、不超過碳水；`fixTable` / `fillFromTable` 讀寫纖維欄。
- 提示詞：NUTRITION、ITEM 行加 `; fiber=<整數>`，資料庫版加「fiber 是膳食纖維（克），算在碳水裡面，不能超過碳水。」；舊版表格加纖維(g)、合計「碳水 Xg（纖維 Xg）」。`parseNutrition` 認 fiber / 纖維 / 膳食纖維。App 產生的表格多一欄（纖維(g) / Fiber (g) / 식이섬유(g)），合計三種語言照 Android。
- 畫面：詳情頁第 4 格「纖維」（0 顯示 —）、飲食頁今日多「纖維」、清單與飲食清單卡 > 0 才顯示「纖維 Xg」。順便修：飲食清單卡找欄位的鍵被翻譯（`cell(r, "份量".tr)`），英文 / 韓文介面會找不到中文報告的欄位。
- Apple 健康：另外要 dietaryFiber 權限；之前只給四種的人照常同步（只是沒寫纖維），有權限才寫。刪除也一起刪纖維。
- 主機 FOOD_SYSTEM：NUTRITION 行、表格欄、合計行加纖維，加同一條規則（要重新部署）。
- 驗證：swiftc 跑 16 個情況（含 Android 新增的纖維測試、舊記錄沒有 fiber 的解碼）全過；模擬器看過飲食頁纖維列、舊記錄詳情第 4 格「—」。

## 三大主軸各自的頁面（Android；iOS 還沒跟，等使用者說了才通知 Mac）

三大主軸：錄音報告、飲食記錄、即時翻譯，一樣重要，各有一個分頁。
- 分頁列：快錄是「今天｜錄音｜（錄音鍵）｜飲食｜翻譯」，設定在「今天」右上的齒輪；總覽是「主頁｜錄音｜飲食｜翻譯｜設定」。原本的「檔案」分頁和「資料庫 → 管理」併進「錄音 → 管理」。舊的路由（tab:files、files、translate）會自動轉過去。
- 每個主軸頁上面一排小分頁（`ui/Hub.kt` 的 `HubScaffold`；選到哪個記在 `Hubs`）：
  - 錄音：錄音（清單，右上「匯入」）｜分析｜管理（檔案管理）｜設定。
  - 飲食：今天｜記錄｜分析｜設定。
  - 翻譯：翻譯（即時字幕）｜記錄｜分析｜設定。
- 分析：
  - 錄音：近 7／30 天的段數、總長、平均，每天分鐘長條圖。待辦總覽（`ActionItems` 讀報告的「待辦事項」表格或條列，三種語言；打勾記在本機）。來源、常出現的人、失敗要重試的；科技模式多顯示 AI 模型。
  - 飲食：平均大卡、未超標天數、有記錄的天，每天熱量長條（虛線＝目標）。蛋白質、纖維對目標；熱量來源比例（4/4/9）；餐別。
  - 翻譯：次數、時間、句數，每天分鐘，語言組合、翻譯完成率。
- 設定拆開（`ui/SettingsCards.kt`，都是改了就存；共用設定頁拿掉「儲存設定」按鈕）：
  - 錄音：錄音語言、報告語言、目前 AI（連到全部設定）、通話、Galaxy AI、地點、手錶遙控。
  - 飲食：每日目標（熱量、新的蛋白質 60g、纖維 25g）、健康同步、拍照地點。
  - 翻譯：預設翻成（存起來）、字幕大小、手錶字幕開關、自動存記錄開關、離線翻譯模型（ML Kit 下載／刪除，英文內建）。
  - 共用設定頁多一張「功能設定」卡，連到三個主軸的設定。
- 翻譯記錄（新）：`TranslationStore`，每次開始到停止存成 files/translations/<id>.json（原文、譯文、語言、時間、同時錄的那段錄音）。停止時存一次，3 秒後補存晚到的翻譯。可以查看、分享文字、刪除、打開那段錄音的報告。
- 飲食記錄可以匯出 CSV（含 BOM，Excel 打得開），用系統分享。
- 測試：`ActionItemsTest`；模擬器看過三個主軸的各小分頁，用 zh.wav 跑國語翻英文，翻譯記錄有存到也能打開。
- 還沒做：手錶上開始翻譯的入口（現在手錶只顯示最新一句字幕）；iOS 同樣的頁面。

## 即時翻譯：手機支援的語言都能用（Android；iOS 還沒跟）

- 語言不再寫死：`TranslateLangs` 直接問手機。
  - 翻成：ML Kit 全部（`TranslateLanguage.getAllLanguages()`，59 種）。
  - 說的：Android 13+ 用 `checkRecognitionSupport` 問離線辨識器和 Google 辨識服務，分成離線已裝／可下載離線／線上，而且要 ML Kit 翻得了。模擬器問到 53 種。問不到時用 `DEFAULT_TAGS`。
  - 說的語言存辨識代碼（zh-TW、cmn-Hant-TW、en-GB…，可以選地區口音）；翻成存 ML Kit 代碼。粵語、cmn 都當中文翻，iw→he、in→id、fil→tl、nb→no。
  - 預設口音：最近用過 → 手機地區 → 台灣（中文）→ 常見的（en-US…）。
- 翻譯的「說的語言」跟錄音語言分開（`translate_source`；第一次沿用錄音語言）。
- 兩種聽法（`LiveCaptions.start(..., fromRecording)`）：
  - 只翻譯：辨識器自己開麥克風，一句結束接下一句。不用 Android 13，比較省電。安靜時的 no match／斷線就繼續聽。
  - 錄音中／勾「同時錄音」：照舊把錄音的聲音送進辨識器，錄完照常產生報告。
- 翻譯頁：
  - 上面「說的 ⇄ 翻成」兩個按鈕，標離線／線上。點下去是選語言的底部面板：搜尋、最近使用、全部、地區口音，翻成的語言標「已下載」。
  - ⇄ 對調方向，翻譯中也可以，字幕保留，記錄各自分開存。
  - 工具列：A−／A+（四段字大小）、原文開關、朗讀開關、放大、清除。
  - 每句可以按 🔊 念、長按複製。
  - 放大：全螢幕只顯示最新一句，可以翻轉 180° 給對面的人看，也可以對調、朗讀。
  - 翻譯中螢幕保持亮著。
- 朗讀：`Speaker`（手機 TextToSpeech）。正在念的時候聽到的聲音不當成新的一句。
- 翻譯 → 設定，分成：
  - 語言：說的、翻成。
  - 語音辨識：目前口音的狀態、「下載離線語音」（系統視窗，使用者自己按）、離線／可下載／線上各幾種、允許線上辨識開關。
  - 顯示：字大小、原文、螢幕亮著、手錶字幕。
  - 朗讀：自動朗讀、速度、這個語言能不能念、試聽。
  - 錄音與記錄：同時錄音、自動存記錄。
  - 離線翻譯模型：目前用到的和已下載的，下載／刪除／下載其他語言，只用 Wi-Fi 下載。
- 不再自動跳系統的「下載離線語音」視窗（之前每個語言會跳一次），改成設定裡的按鈕。
- 測試：`TranslateLangsTest`。模擬器跑過：選語言面板（53 種、中文 5 種口音）、cmn-Hant-TW → 英文、放大＋對調、只翻譯（麥克風）模式可以開始和停止。
- 不要提示聲（`QuietMode`）：手機辨識每次開始聽會「叮」一聲（只翻譯模式一句一次）。翻譯中把媒體、系統、通知聲音暫時靜音，停止就恢復；只恢復自己靜音的。App 被關掉沒恢復的話，下次開 App 會恢復。朗讀在靜音時改走鬧鐘聲道，還聽得到。設定「顯示 → 不要提示聲」預設開。模擬器量過：翻譯中 MUSIC／NOTIFICATION 靜音，停止後恢復。
- 邊說邊翻（`Chunker`＋停頓計時）：辨識器常要等人停很久才給一句。還在說的那行先用暫時譯文（斜體）顯示；主要靠停頓切句：文字約 0.7 秒沒變（換氣、講完一個意思）就把這段定下來翻。出現句號、問號也切；一直沒停頓又太長（中日韓約 40 字、其他約 20 個字）才在逗號或空白處硬切。切出去的一句照常翻譯、推手錶、朗讀。麥克風模式停頓 1 秒算一句。模擬器用有自然停頓（0.8 秒）的中英文語音測過：每個停頓切成一句，沒有漏字或重複。
- 下載離線語音後：Android 14+ 用 ModelDownloadListener 顯示進度，下載好立刻重查清單；Android 13 每 5 秒查一次最多 3 分鐘；翻譯頁與設定頁回到前景也會重查。重查到已裝好的語言，`LiveCaptions` 不再記著「沒有離線」（之前要關掉 App 才會改用離線）。模擬器驗過：按下載出現系統視窗、取消後按鈕恢復；實際下載完成變「離線」未驗（沒按下載）。

## 主機：台語（Whisper 系）說話者改用 cam++ 聲紋直接分群

- 問題：Breeze／客語／其他語言的逐字稿常只有「1 位說話者」。原本每個字的說話者借國語 FunASR（paraformer-zh＋cam++，`punc_segment`）的句子：國語模型聽不懂台語、日文等，標點亂斷、幾個人的話落在同一句，甚至整段回空清單 → 全部變說話者A。
- 改法（`local-ai/server.py` 的 `word_speakers`）：在 Whisper 有字的地方（字間停頓 ≤0.5 秒算同一段）每 1.5 秒、每 0.75 秒移一次取 cam++ 聲紋；≥20 個窗用 FunASR 自己的分群（`FUNASR.cb_model`），少於 20 個（約 15 秒以下）改用 sklearn 平均連結、餘弦距離 0.45（FunASR 的分群少於 20 個窗會全部算同一人）；只出現一兩下的小群併到最像的人；每個字照它蓋到的窗加權投票。Whisper 路徑不再跑整段 FunASR 國語辨識（比較快）。國語（FunASR）路徑不變；`funasr_segments` 回空清單時不再當掉。
- 實測（主機上的模型，Breeze 8bit）：日文 3 種聲音 42 秒：舊 1 人（字的時間正確率 36%）→ 新 3 人、100%；日文 2 人 33 秒：舊 53% → 新 94%；15 秒 2 人：舊 61% → 新 95%；國語對話 53 秒走 Breeze：跟 FunASR 自己的分法 97% 一致（差在一個換人的邊界，新的較合理）。距離門檻 0.4～0.5 結果一樣。測試音檔是 macOS 語音合成，**還沒用真人台語多人錄音驗過**。
- 主機上執行中的是舊版，要重新部署才生效。

## 領域專家模式（報告）
- 清單與規則：`shared/src/main/assets/report_domains.json`（App、大D的主機共用；iOS 之後也讀這份）。設定 `report_domain`：auto（預設，AI 自動判斷，一般對話不加）/ off / legal、medical、finance、business、tech、academic、realestate、insurance、hr、construction。
- App：`ReportDomain.prepare` 在 ProcessMeetingWorker 開始時設好規則；`ReportLang.localize` 先 `ReportDomain.applyTo`（只加在有「## 待辦事項」的報告提示詞，飲食、分段筆記不加），再換報告語言（「## 專業重點」→ Expert notes / 전문가 관점）。所以 Gemini、組合式、Claude 都吃得到。
- 報告多一節「## 專業重點」：第一行「領域：○○」＋該領域要注意的事項；法律、醫療、財務加「不構成專業意見」一行。
- 大D的主機：讀 `X-Domain` 標頭（沒有 = auto），`with_domain(REPORT_SYSTEM, domain)`；`report_domains.json` 由 setup.sh 複製到服務目錄（找不到時讀 repo 路徑）。**主機要重新部署才生效**；舊主機會忽略標頭。
- 設定在「錄音 → 設定 → 領域專家模式」。iOS 還沒做（等使用者說再通知 Mac）。
- 翻譯記錄做報告：翻譯 → 記錄 → 點一筆 →「產生報告」（沒連到錄音的才有）。`TranslationReport.create` 建一筆 `tr_` 報告（source = translation，沒有音檔），transcript.txt 放說明＋原文/→譯文；`ProcessMeetingWorker.processText`：大D的主機（X-Input: text）→ 組合式報告模型 → Gemini（`completeText`）→ Claude，都沒有就失敗。報告語言、領域專家模式照樣套用。詳情頁不顯示辨識語言，列表標「譯」，來源「翻譯」。
- `ReportLang.localize` / `ReportDomain.applyTo` 可以重複呼叫（已換過、已加過就不再加）。
- 模擬器用 fake_host（--dir 沿用已配對的資料夾）驗過：文字送到主機、X-Domain=auto 收到、領域規則有載入、報告回來顯示。fake_host 的 fake_process 補上新參數（之前就少 lang），文字輸入會回報收到的開頭與領域規則。

## 錄音麥克風（車上試用版）
- 錄音 → 設定 → 麥克風：手機（預設）／車上・藍牙（`MicRoute`）。選車上而且連著藍牙通話麥克風（TYPE_BLUETOOTH_SCO）：錄音來源改 VOICE_COMMUNICATION、`setCommunicationDevice`（API 31+；舊的 startBluetoothSco）、`setPreferredDevice`；錄完 / 服務結束 `clearCommunicationDevice`。沒連著就用手機，記成 `phone:fallback`。
- 每筆錄音存 `Meeting.mic`（phone / phone:fallback / car:裝置名:取樣率），報告「基本資料」顯示「麥克風」，8 kHz 標「電話音質」。手錶、匯入、翻譯報告沒有這欄。
- 模擬器驗過：沒藍牙時選車上 → phone:fallback。真車（藍牙 / 有線 Android Auto）還沒測；有線 Android Auto 的車上麥克風不是 SCO，這版不會用到它。
- 還沒做：偵測 8 kHz 時主機改用電話音質模型。

## 車用（設定 → 車用）
- `CarMode`：報告做好時朗讀（關／連著藍牙時（預設）／一律）、連待辦一起唸、朗讀速度；`readLatest`（最新報告標題＋摘要）、`readTodos`（今天沒打勾的待辦）。從 `ReadyNotification.showReport` 觸發。`Speaker.speak` 多了 rate 參數。
- App 捷徑（res/xml/shortcuts.xml → `CarShortcuts`）：開始錄音、停止錄音、記錄飲食、唸最新報告、唸今天待辦。長按圖示、三星「模式與日常」（連上車子藍牙 → 開始錄音）都能用。模擬器驗過：5 個捷徑都註冊、開始→停止錄音、朗讀有啟動 TTS。
- 研究結論（2026/11）：
  - Android Auto 沒有「錄音／語音助理」類別（只有媒體、通訊、導航、POI、IoT、天氣，停車時遊戲等）；做成媒體類＋錄音按鈕技術上可行，但上架審查可能不過。側載：Android Auto 開發者模式 → 未知來源，只適用媒體 / 訊息通知類，Car App Library 的 App 在真車要走 Play 內部測試。`CarAudioRecord`（Car API 5）可錄車上麥克風但只適合短語音。
  - CarPlay：iOS 26.4 起有「voice-based conversational apps」類別（entitlement com.apple.developer.carplay-voice-based-conversation，Apple 逐案核准）。
  - 語音助理：側載 App 的 App Actions 不會被 Google 註冊（要上傳 Play Console）；「Hey Google，開啟大D」可以。

## 桌面小工具（HomeWidget）
- 4×2，RemoteViews（沒加新套件）：日期＋最新報告標題（錄音中改紅色計時 Chronometer）、右邊錄音／停止鍵；今天幾段錄音、大卡 / 目標、幾項待辦；下排記錄飲食、翻譯、唸待辦。點標題開最新報告。
- 按鈕都開 MainActivity 走 `CarShortcuts`（TOGGLE、FOOD、TRANSLATE、READ_TODOS、OPEN_LATEST）：麥克風前台服務要 App 在前景才能開。
- 更新：`PhoneRecordingService.broadcastState`（錄音開始 / 停止）、`MeetingStore.update` 狀態或營養變了、`ActionItems.setDone`；系統每 30 分鐘。
- 模擬器驗過：加到桌面、數字正確、按錄音 → 計時 → 再按停止。
- 懸浮翻譯（`FloatingCaptionService`）：小工具「懸浮翻譯」→ 浮在其他 App 上的字幕框（可拖曳；⇄ 對調、⏸/▶、✕ 關閉），顯示最新一句譯文（邊說邊翻的暫時譯文較淡）＋原文。麥克風前景服務，App 退到背景也繼續聽；用 `LiveCaptions`（同一套設定、記錄、不要提示聲）。沒有「顯示在其他應用程式上層」權限時帶使用者去設定（使用者自己允許）。小工具按鈕會變「關閉懸浮」。模擬器驗過：開啟、字幕即時更新、✕ 關閉。

## 車機畫面（Android Auto，媒體類）
- `CarMediaService`（MediaBrowserServiceCompat＋MediaSessionCompat，androidx.media 1.7.0）：分頁「今天」（開始／停止錄音、唸今天待辦、唸最新報告、記錄飲食）、「報告」（最近 15 份，點了唸標題＋摘要＋待辦）；播放器上有「錄音／停止」自訂動作；「Hey Google，播放大D」→ onPlayFromSearch 唸待辦＋最新報告。朗讀走 `Speaker`（`onIdle` 回呼更新播放狀態）。
- 只讓 Android Auto（gearhead 等）、系統、自己瀏覽（報告是私人資料）。res/xml/automotive_app_desc.xml `<uses name="media"/>`。
- 錄音：App 在背景時 Android 不准開麥克風前景服務（模擬器實測被擋）→ 改走 `RemoteRecordActivity.requestFromWatch(…, null, food)`：有「顯示在其他應用程式上層」就把錄音畫面叫到前面一下再開始（模擬器實測成功）；沒有就跳全螢幕通知。
- 側載要在 Android Auto 開發人員模式 → 不明來源；設定 → 車用 有步驟與「去允許」懸浮權限按鈕。
- 測試：debug 版 intent `--es debug_car_play <mediaId|delay:mediaId>` 模擬 Android Auto 瀏覽與播放，結果在 logcat「CarTest」。真車／DHU 尚未測。

## 飲食：依所在國家選營養資料庫
- `FoodRegion`：這一餐的國家 = 設定指定（飲食 → 設定 → 營養資料庫：自動／台灣／美國／日本／韓國）→ 這一餐 GPS（`GeoFix.country`，Geocoder 反查；沒網路用座標框粗判 TW/KR/JP/US）→ 電信網路 → SIM → 手機地區。`portionRule` 依國家改提示詞的份量規則（不再寫死台灣）。
- `FoodDb`：每國一份（assets/nutrition/tfnd.json TW、us.json US、jp.json JP；kr.json 還沒有），`use(country)` 設 `active`；`label` 給提示詞與報告。`FoodDbNames` 依資料庫與報告語言寫表格來源與合計那行。沒有內建資料的國家 → AI 估算＋當地份量。
- 資料：
  - US：`tools/gen_usda.py <SR Legacy 資料夾>`（FDC SR Legacy 2018-04，CC0）。名稱取前兩段＋raw/cooked/dried，2,892 項、名稱約 7.4 萬字。Foundation 2026-10 版的 zip 沒有 food.csv，先沒用。
  - JP：`tools/gen_mext.py <本表 xlsx>`（八訂増補2023、2026-03-27 修正版；公共データ利用規約 1.0，要寫「…を加工して作成」）。2,481 項、約 3.8 萬字。
  - KR：`tools/gen_mfds.py <CSV>`（公共資料入口網站「전국통합식품영양성분정보(음식)표준데이터」15100070，2026-10-06；網站只讓瀏覽器下載，由使用者下載）。去掉連鎖品牌商品（1.5 萬筆）與農村振興廳來源（公共누리 2 型不可商用），留 2,057 道一般菜色、約 1.7 萬字。**商用前要向食藥處書面確認授權**。
- 大D的主機：`X-Food-Country` → `food_system(country)` 依國家換份量規則（要重新部署）。關於頁加 USDA、文部科學省出處。

## iOS：領域專家模式、飲食依國家的份量（跟 Android）
- `ios/Dylan/ReportDomain.swift`：讀 `ios/Dylan/report_domains.json`（`tools/i18n_ios.py --sync` 從 shared 複製），`rules` 跟 Android／主機一字不差（swiftc 對過 auto、legal、tech、off、不認得的 id）。`ReportLang.localize` 先 `ReportDomain.applyTo`（只加在有「## 待辦事項」的提示詞），已經換過報告語言的不再換；「專業重點」等三語對照加進 headings／phrases。送大D的主機帶 `X-Domain`。
- 設定（目前在「介面」卡，報告語言下面）：領域專家模式 選單（自動判斷／關閉／各領域）。
- `ios/Dylan/FoodRegion.swift`：設定 → 這一餐的 geo.json `country`（GeoFix 新增，反查的 isoCountryCode）→ 座標框 → 手機地區。`GeminiClient.foodPrompt(country:)`：台灣用食藥署版，其他國家用 AI 估算版＋當地份量規則；送主機帶 `X-Food-Country`。設定「飲食 → 用餐的國家」。
- iOS 還沒有美、日、韓的內建資料庫（Android 的 us/jp/kr.json）；AppleAI（裝置端）提示詞還是台灣份量。

## iOS：三大主軸各自的頁面（跟 Android）
- 分頁列：快錄「今天｜錄音｜（錄音鍵）｜飲食｜翻譯」，設定在「今天」右上齒輪；總覽「主頁｜錄音｜飲食｜翻譯｜設定」。「檔案」分頁併進「錄音 → 管理」。舊的「即時翻譯」入口（`TranslatePage.open()`）改成跳到「翻譯」分頁。
- `ios/Dylan/Hub.swift`：`HubScaffold`（上面一排小分頁，選到的記在 `hub_<主軸>`）。
  - 錄音：錄音（清單＋匯入）｜分析（近 7／30 天段數、總長、平均、每天分鐘長條；待辦總覽可打勾、點開報告；來源、常出現的人、科技模式顯示 AI 模型；失敗的）｜管理（FilesView）｜設定（錄音語言、報告語言、領域專家模式）。
  - 飲食：今天（FoodView）｜記錄（依日期、CSV 匯出含 BOM）｜分析（平均大卡、未超標天數、每天熱量長條＋目標虛線、蛋白質／纖維對目標、熱量來源 4/4/9、餐別；0 大卡的「非飲食內容」不算）｜設定（每日目標 熱量／蛋白質 60／纖維 25、用餐的國家、健康同步）。
  - 翻譯：翻譯（即時翻譯頁，嵌在分頁裡）｜記錄｜分析（次數、時間、句數、每天分鐘、語言組合、翻譯完成率）｜設定（預設翻成、字幕大小、手錶字幕、自動存記錄）。
- `ActionItems.swift`：照 Android 解析「待辦事項 / Action items / 할 일」表格或條列；打勾存 UserDefaults `action_items_done`。
- `TranslationStore.swift`：每次開始到停止存 Documents/translations/<id>.json（原文、譯文、語言、時間、同時錄的錄音）；停止時存，3 秒後補存晚到的翻譯。記錄頁可看、分享文字、刪除、打開那段錄音的報告。
- 模擬器看過：錄音分析（待辦 14 項從報告讀出）、飲食分析、翻譯分頁。翻譯記錄實際存檔沒驗（模擬器沒有語音辨識）。
- 還沒做：翻譯記錄做報告（文字送主機）、即時翻譯的全部語言／只翻譯（麥克風）模式／朗讀／邊說邊翻／不要提示聲、美日韓營養資料庫、車用、小工具。

## iOS：即時翻譯升級、翻譯記錄做報告、美日韓營養資料庫（跟 Android）
- 語言（`TranslateLangs.swift`）：說的 = `SFSpeechRecognizer.supportedLocales()`（存辨識代碼 zh-TW、en-GB…，標手機上／線上，`translate_source` 跟錄音語言分開，最近用過 `translate_recent`）；翻成 = iOS 18 `LanguageAvailability().supportedLanguages`（zh-Hant／zh-Hans／語言碼），問不到用常見 10 種。粵語、cmn 當中文翻。
- `LiveCaptions`：source/target 改成字串；沒在錄音時自己開麥克風（只翻譯模式，AVAudioEngine，playAndRecord＋藍牙）；錄音中照舊吃錄音的聲音、錄音停了字幕才停（只翻譯模式不受影響）。邊說邊翻：還在說的那行每 0.8 秒送暫時翻譯（斜體）；停頓 0.7 秒（只翻譯 1 秒）切句，句號問號也切；太長（中日韓 40 字、其他 20 個字）在逗號或空白硬切。對調方向 `swap()`、`clear()`。翻譯中螢幕保持亮著。不允許線上辨識時，沒有手機上辨識的語言直接說明。
- 朗讀（`Speaker.swift`，AVSpeechSynthesizer）：自動朗讀譯文、每句 🔊、速度；念的時候 `Speaker.busy`，音訊 tap 不送辨識（不把自己的聲音當新的一句）。
- 不要提示聲：iOS 的語音辨識不會「叮」，不用做。
- 翻譯頁：說的 ⇄ 翻成（可搜尋的語言面板、最近使用）、同時錄音開關、工具列（A−／A+、原文、朗讀、放大、清除）、長按複製、放大頁（最新一句、可翻轉 180°、對調、朗讀）。翻譯設定：預設翻成（Apple 翻譯支援的全部）、字幕大小、原文、手錶字幕、自動存記錄、允許線上辨識、自動朗讀、速度、試聽。
- 翻譯記錄做報告：`TranslationReport.create` 建 tr_ 報告（source = translation，「翻譯」），input.txt 放說明＋原文/→譯文，走文字路徑（大D的主機 X-Input: text 等）；記錄頁「產生報告」／「打開報告」。
- 營養資料庫依這一餐的國家：`FoodDB.use(country)`（TW tfnd、US us、JP jp、KR kr，跟 Android 同一份檔），提示詞的清單名稱與報告「來源」／合計那行的名稱跟著換（`FoodWords.dbTag/dbFull`）；Gemini 送出前與結果回來重算前都用這一餐的國家。設定 → 內建資料加 USDA、文部科学省（を加工して作成）、식약처出處。
- 模擬器沒有語音辨識：麥克風模式、邊說邊翻、朗讀沒在真機驗過；美日韓資料庫沒用真的一餐驗過。

## iOS：車用、Siri 捷徑、小工具、即時動態（跟 Android 的車用、HomeWidget、懸浮翻譯）
- `CarMode.swift`：設定 → 車用。報告做好時朗讀（關／連著藍牙或 CarPlay 時（預設）／一律，`MeetingStore.finish` 呼叫）、連待辦一起唸、速度；唸最新報告、唸今天待辦（`Speaker`）。錄音麥克風：手機／車上・藍牙（playAndRecord＋allowBluetooth，`setPreferredInput` 藍牙 HFP；沒連就手機，記 phone:fallback），存每筆錄音資料夾的 mic.txt，報告基本資料顯示「麥克風」，8 kHz 標電話音質。
- Siri／捷徑（App Intents，不用 entitlement）：開始錄音、停止錄音、記錄飲食（openAppWhenRun，麥克風要前景）、唸最新報告、唸今天待辦；`DylanShortcuts` 有中英文說法。捷徑 App 可以設「連上車子藍牙 → 開始錄音」。CarPlay 語音對話類要 Apple 核准，沒做。
- 小工具（新 target `DylanWidget`，ios/DylanWidget/，bundle `<id>.widget`，App Group 同 App）：中／小尺寸，日期＋最新報告標題（錄音中紅色計時）、錄音／停止鍵；今天幾段、大卡／目標、幾項待辦；記錄飲食、翻譯、唸待辦。按鈕是 `dylan://action/…` 連結（打開 App 做，`WidgetBridge.handle`）。資料：App 寫 App Group UserDefaults 的 `widget_snapshot`（`WidgetShared.swift`，App 與小工具各一份、內容要一樣），錄音開始／停止、存記錄、打勾待辦、回到前景時更新。
- 即時動態（Live Activity，Phone-Info.plist `NSSupportsLiveActivities`）：錄音中計時（鎖定畫面、動態島，停止鍵）；即時翻譯中顯示最新一句譯文＋原文（iOS 沒有懸浮視窗，這是最接近的）。
- 模擬器驗過：小工具加到主畫面、數字正確（14 項待辦、最新報告）、按錄音鍵打開 App 開始錄音。真機的即時動態、藍牙麥克風、Siri 說法還沒驗。
- iOS 不做：Android Auto 媒體服務、懸浮視窗、三星日常。

## 遠距對話（兩地即時翻譯）
- 主機 `local-ai/talk.py`（`talk_test.py` 6 項）：大D的主機只轉送文字、不翻譯、不存檔（只在記憶體）。配對過的裝置開房 `POST /v1/talk` → 房號＋邀請碼＋邀請連結 `dylan://talk?url=&lan=&room=&code=`；對方 `POST /v1/talk/join` 不用配對，拿到只限這間房的 token（`X-Talk-Token`）；`POST /v1/talk/<room>/msg`、`GET /v1/talk/<room>?after=&wait=25` 長輪詢、`DELETE` 離開（開房的人離開 = 結束）。限制：每房 6 人、30 間、一句 1000 字、每人每秒 8 則、留 300 則、3 小時沒說話關房、邀請碼錯 10 次作廢。setup.sh 會複製 talk.py。**主機要重新部署**。
- Android `RemoteTalk` ＋ `ui/TalkScreen`（翻譯分頁右上「遠距對話」；dylan://talk 連結直接開）：自己說的話用 `LiveCaptions`（麥克風模式、停頓切句）每句送原文＋語言；對方的話用 ML Kit 翻成自己的語言（第一次自動下載模型），可朗讀、推手錶。邀請用分享選單傳（LINE 等）。
- 模擬器＋fake_host（8767）驗過：連結開啟 → 加入 → 收到中文翻成英文；模擬器說英文 6 句（照停頓）→ 對方收到定稿與語言。
- 注意：外面連主機是 http（固定 IP:48765），文字沒加密；對方要裝大D。iOS 還沒做。

## iOS：遠距對話（跟 Android d89d133、5b917c2）
- `ios/Dylan/RemoteTalk.swift`：`RemoteTalk`（開房 POST /v1/talk 要配對過；加入 POST /v1/talk/join 先試 lan 再試 url；長輪詢 GET wait=25 記 seq；離開 DELETE）、`TalkTranslateHost`（對方的句子用 Apple 翻譯翻成自己的語言，依來源語言換 session；iOS 17 以下只顯示原文；翻不了 → 先顯示原文並說明）、`TalkView`（推一頁；名字、開新對話、貼上邀請連結加入；房間裡：邀請連結分享／複製、成員、對方大字譯文＋小字原文、自己的話＋對方大概看到的、加入／離開系統行、朗讀開關、開始／暫停說話、錯誤用醒目的色塊；舊主機 404 not found → 請重新部署）。
- 自己說的話：`LiveCaptions` 只翻譯模式（翻成對方的語言），每句送原文＋辨識代碼，暫時句最多每 0.6 秒一次（line = m<行號>）。
- 入口：「翻譯」分頁右上「遠距對話」（對話中顯示「遠距對話中」）；dylan://talk 連結直接打開這頁並填好邀請。
- 同時修：翻譯分頁嵌的即時翻譯頁多畫了一層背景（ignoresSafeArea），蓋住分頁上面的按鈕和小分頁 → 嵌在分頁時不畫。翻譯佇列空的時候不再重設（之前會無限重畫卡住）。台語／客語錄音的人，翻譯「說的」預設改成台灣國語（之前會變成 zh-Hant-CN）。
- 模擬器用 fake_host（--port 48766）驗過：連結打開、加入、成員與系統行、收到英文句子、翻譯走到 Apple 翻譯（模擬器不支援翻譯，要真機）；對舊主機開房顯示「請重新部署」。真機的翻譯與兩支手機對講還沒驗。
- 遠距對話 v2：原聲＋翻譯（逐句）、通話對象、上線綠點、撥打 / 來電 / 未接、對話記錄回播。
  - 主機 talk.py：聯絡人身分（talk_contacts.json，只存名字、語言、token 雜湊、對象）、`/v1/talk/presence`（90 秒內＝上線，回來電）、`/v1/talk/call`（只能打給同房待過的人）、`/v1/talk/dismiss`、`/v1/talk/<room>/audio`（原聲片段，記憶體，每段 400 KB、每房 30 MB）。talk_test.py 9 項。**要重新部署主機**。
  - Android：`TalkAudio`（自己收音 VOICE_COMMUNICATION → 餵辨識＋剪每句原聲 m4a；播放原聲→唸翻譯，播放時送靜音給辨識）、`TalkStore`（對象、每台主機的身分、files/talks 記錄）、`RemoteTalk`（身分、撥打、上線回報每 20 秒）、`TalkScreen`（來電、未接、對象綠點、新對話、以前的對話回播）。
  - 模擬器驗過：加入 → 收到中文帶原聲 → 下載並播放 → 存進記錄。**還沒驗**：撥打 / 來電畫面、回播畫面、自己的原聲剪輯（模擬器麥克風沒聲音）、兩支真手機。iOS 還沒做。

## 留存功能（第一批，依產品規劃書）
- 今天：時間軸把即時翻譯（沒連錄音的）、遠距對話也排進「今天的記錄」；晚上 9 點到清晨 4 點顯示「今日回顧」卡（幾場錄音、熱量／蛋白質達標率、還沒做的待辦）。`ui/TodayExtras.kt`。
- 飲食：`FoodRepeat` 常吃的（30 天內同一道 ≥2 次）一鍵再記一次（照抄、換現在的餐別，不問 AI）；`FoodGoals` 健康目標（均衡／減脂控卡／增肌高蛋白／控糖穩血糖）套用每日目標預設，控糖加每日碳水上限 180 g，營養小提醒照目標講重點（App 提示詞＋主機 X-Food-Goal）。
- 錄音：`Vocab` 個人詞庫（錄音 → 設定）＋常替說話者取的名字，加進報告提示詞（Gemini、組合式、主機 X-Vocab base64）；說話者改名對話框有「常用的名字」一鍵選。
- 測試：RetentionFeaturesTest。主機改動要重新部署。

## 第二批：翻譯情境、報告匯出、就醫週報、AI 模式（依產品規劃書）
- 翻譯情境（`TranslateScene`，即時翻譯頁的情境列）：一般／照護居家（大字、慢速 0.8 朗讀）／商務（原文對照、不朗讀）／旅遊（朗讀）。選了就套字幕設定。常用片語＋自訂片語（長按刪除），點一下用 ML Kit 翻成對方的語言（「說的／翻成」裡不是畫面語言的那邊）、放大、念出來、可翻轉 180°。旅遊多「拍菜單／選照片」：照片 → Gemini（`GeminiReportGenerator.completeImages`，不加報告語言規則）翻成畫面語言。
- 手錶上下分割雙語：手機送字幕時帶原文（`原文\u001F譯文`），手錶沒在錄音時顯示分割畫面（上半原文倒過來給對面看），點一下關掉。
- 報告匯出（`ReportExport`）：詳情頁分享 → 文字／PDF（PdfDocument，A4）／Word（自己組的 docx zip）／Markdown。都在手機產生。
- 課堂講座模板：`report_domains.json` 新增 lecture（含選填 `extra` 欄位：心智圖大綱、名詞解釋、複習題）。App、主機的 domain_rules 都會加 extra；三個新章節標題有英韓對照。
- 就醫週報（`FoodReport`）：飲食 → 分析 → 「就醫週報」，近 7／30 天 → PDF／Word（摘要、平均對目標、每天一列含熱量長條、熱量來源、常吃的、控糖碳水超標天數）。
- AI 模式三選一（設定 → AI 引擎）：雲端（Gemini；進階可換組合式）／離線（Galaxy AI）／私有主機（大D的主機設定移到這裡面）。選雲端或離線時 `LocalHost.paused`，報告不交給主機（`LocalHost.active`），遠距對話照常用主機。
- 測試：ExportFeaturesTest。主機要重新部署（lecture extra、新章節標題）。

## 第三批：摘要跳原音、翻譯更正、手錶電量
- 摘要跳原音（`ui/ReportSeek`）：報告每個條列在手機上跟逐字稿比對（中日韓兩字一組、其他用單字，連續 1～3 段一起比），夠像就在後面顯示「▶ mm:ss」，點了播放器跳過去。不改提示詞，各家 AI 和舊報告都適用；逐字稿沒有時間就不顯示。
- 翻譯更正（`TranslateFixes`）：翻譯記錄長按一句 → 改譯文，也可以存「翻錯的詞 → 正確的詞」（依翻成的語言）。之後的即時翻譯、遠距對話、情境片語都會自動換掉。翻譯 → 設定 有清單可以刪。
- 手錶電量：手錶 App 打開時送 `/wristai/battery`（"百分比,充電中"），手機「今天」的手錶標籤顯示（6 小時內的才顯示，低於 20% 變色）。手機 manifest 有加這個路徑。
- 測試：SeekAndFixesTest。

## 第四批：對話自動換邊、從連結匯入、存到 Notion、翻譯錯誤回報
- 對話模式（即時翻譯工具列「⇄ 自動換邊」，`Settings.conversationMode`）：一句說完、譯文念完、安靜 1.6 秒（`LiveCaptions.TURN_MS`）就自動對調方向；還在說（有新的部分結果）就不換。沒有用語言偵測（各家辨識器支援不一），靠輪流說。
- 從連結匯入（`LinkImport`、`ui/ImportChooser`）：「匯入」改成選單——選檔案（音檔、影片）或貼連結（剪貼簿有連結會先填好）。直接的媒體檔連結手機自己下載（最多 300 MB）；其他網頁（YouTube 等）請大D的主機抓：`POST /v1/fetch_url`（`local-ai/fetchurl.py`，用 yt-dlp 只抓音訊、不轉檔，回傳檔案＋X-Title）。也可以從別的 App 分享連結（text/plain）或影片給大D。
- 存到 Notion（`NotionExport`）：錄音 → 設定 填 Notion 內部整合金鑰＋頁面連結；分享報告 →「存到 Notion」，存成子頁面（標題、條列、表格、段落；超過 90 個區塊分批加）。
- 翻譯錯誤回報：更正翻譯時「也回報給大D的主機」→ `POST /v1/feedback`，主機存到 `~/dylan-local/feedback.jsonl`（只留原文、譯文、更正、語言、版本、裝置 id）。
- 主機：requirements 加 yt-dlp（不固定版本；抓不到時 `~/dylan-local/venv/bin/pip install -U yt-dlp`），setup.sh 複製 fetchurl.py。測試：`python local-ai/fetchurl_test.py`。
- 測試：LinkAndNotionTest（SeekAndFixesTest.kt 裡）。

## iOS：遠距對話 v2、第一～四批（跟 Android ac7e1ec～e849caa）
- 遠距對話 v2：`TalkStore`（通話對象、每台主機的身分：id 在 UserDefaults、token 在鑰匙圈；記錄存 Documents/talks/<id>/talk.json＋原聲）、`TalkAudio`（`TalkClip` 從即時翻譯的音訊 tap 存最近 30 秒，一句說完剪成 AAC m4a；`TalkPlayer` 先播原聲再唸翻譯，播的時候辨識不聽）、`RemoteTalk`（開房／加入／接聽都帶 contact、撥打、拒接、上線回報：App 在前景每 20 秒）、`TalkView`（來電卡、未接、通話對象綠點、撥打、以前的對話＋回播）。App 其他畫面上方有來電橫幅（`IncomingCallBanner`）。
- 第一批：「今天」時間軸排進即時翻譯（沒連錄音的）與遠距對話、晚上 9 點到清晨 4 點「今日回顧」（快錄、總覽兩種排布都有）；飲食「常吃的」一鍵再記（`FoodRepeat`）；健康目標四選一＋碳水上限（`FoodGoals`，提示詞營養小提醒照目標、主機 X-Food-Goal）；個人詞庫（錄音 → 設定，`Vocab`，報告提示詞＋主機 X-Vocab）。iOS 沒有說話者改名對話框，所以「常用的名字」只用在詞庫。
- 第二批：翻譯情境列＋片語（`TranslateScenes.swift`，片語用 Apple 翻譯、iOS 18 以上）；旅遊「拍菜單／選照片」→ Gemini；手錶上下分割雙語（`原文\u{1F}譯文`，手錶沒在錄音時顯示，點一下關）；報告分享選單：文字／PDF（HTML → 系統列印引擎，A4）／Word（自己組的 zip）／Markdown／存到 Notion；課堂講座 extra 與三個新章節標題；就醫週報（飲食 → 分析，PDF／Word）；AI 模式三選一（設定，雲端／離線／私有主機：`LocalAI.paused`、`LocalAI.active`，遠距對話照常用主機）。
- 第三批：報告條列「▶ mm:ss」跳原音（`ReportSeek`，跟 Android 同規則）；翻譯記錄長按 → 更正譯文、存「翻錯的 → 正確的」（`TranslateFixes`，即時翻譯、遠距對話、片語都套用；翻譯 → 設定有清單）；手錶電量（手錶打開時 transferUserInfo `/wristai/battery`，手錶標籤顯示，6 小時內）。
- 第四批：即時翻譯工具列「自動換邊」（譯文念完＋安靜 1.6 秒對調）；匯入選單「貼上連結」（直接媒體手機下載，其他請主機 /v1/fetch_url）；翻譯更正可勾「也回報給大D的主機」（/v1/feedback）；Notion 金鑰存鑰匙圈。iOS 還沒有分享延伸功能，別的 App 分享「連結」給大D這條沒做（檔案照舊可以用「打開方式」）。
- 模擬器用 fake_host 驗過：邀請連結加入（帶聯絡人身分）、收到對方原聲＋同語言句子 → 下載原聲、存記錄；對方掛斷後撥打 → 20 秒內出現來電卡與綠點 → 接聽進房；情境列、AI 模式、匯出 PDF（中文、表格正常）。**還沒驗**：真機的 Apple 翻譯、自己的原聲剪輯（模擬器麥克風沒聲音）、兩支真手機、拍菜單、Notion、連結匯入、手錶分割字幕與電量。

## 遠距對話：使用者 ID 與加好友
- 每個人有一個 8 碼使用者 ID（像 K7MX-29QP，不用 0 O 1 I L）：遠距對話頁最上面「我的 ID」（取得、分享）。`talk.py` 的 contact 多 `uid`、`req_in`、`req_out`。
- 輸入對方 ID → `POST /v1/talk/friend`：對方收到好友邀請（上線回報的 `requests`），接受（`/v1/talk/friend/answer`）後雙方互為 peers ＝ 可以互打；對方也加過我 → 直接成為好友。還沒接受時我這邊顯示「等待對方接受」、不能撥打。
- 刪除好友 `/v1/talk/unfriend`：雙方都拿掉（要再加好友）。
- 註冊 `POST /v1/talk/register`：已有通話身分（X-Contact-Token）或配對過的裝置（Authorization）才能拿 ID；沒配對的人先用邀請連結加入一次對話就有身分。用主存取碼的都算同一台（dev "main"）。
- 限制：加好友每人 2 秒一次、每人最多 50 個沒處理的邀請；ID 有 31^8 種，猜不到。
- App：`TalkFriends`（註冊、加好友、接受 / 拒絕、刪除、上線回報的結果）；ID 欄位用英文全大寫鍵盤（注音鍵盤打不出來）。
- 測試：talk_test.py（12 個）；模擬器＋假主機走過：取得 ID → 對方用 ID 加我 → 接受 → 上線綠點、ID 顯示 → 撥打（對方收到來電）→ 刪除 → 用 ID 加回去（等待對方接受）。

## 遠距對話：獨立一頁
- 不再放在「翻譯」分頁裡：路由 `talk`（MainActivity），入口：主頁右上 📞（有來電、未接、好友邀請時紅色數字，`TalkEntryButton`）、翻譯頁「遠距對話」、邀請連結 dylan://talk、時間軸。全部只要設 `TalkPage.open = true`。
- 版面（`ui/TalkScreen.kt`）：頁首（標題＋我的 ID，點了分享）→ 分頁「好友｜最近｜我的」。
  - 好友：邀請連結卡、好友邀請（接受 / 拒絕）、上線中、其他好友（頭像依名字配色、綠點、ID、圓形撥打鈕；點一列可撥打或移除）、底部固定「＋ 加好友」；沒有 ID 的人走「用邀請連結」對話框（開新對話 / 貼連結）。
  - 最近：未接來電（回撥）、以前的對話依日期分組（時間、句數、分鐘、對方最後一句）→ 回播。
  - 我的：大字 ID（分享、複製、取得）、名字、說的語言、通話時「先播原聲」「唸出翻譯」開關。
- 來電：整頁來電畫面（頭像呼吸動畫、語言 ⇄、紅色拒接、綠色接聽）。App 開著（有通話身分）就回報上線，朋友打來不管在哪一頁都直接跳到來電畫面。
- 通話中：上方返回＋對方頭像、計時（對方加入才開始）與語言 ⇄；中間對話泡泡；下方三顆圓鈕：原聲（外框開關）、說話（大）、掛斷（紅）。電話圖示用 Material Call（掛斷＝轉 135°），不用 emoji（深色底看不清楚）。

## iOS：遠距對話使用者 ID、加好友、獨立一頁（跟 Android aaf8d21、2760085）
- `TalkFriends.swift`：註冊拿 ID（有身分用 X-Contact-Token，沒有就用配對的存取碼）、加好友、接受／拒絕、刪除；上線回報帶回 uid、requests、pending。`TalkStore.Contact` 多 `uid`。用哪台主機：配對過的那台，沒配對就用有身分的第一台。
- 遠距對話頁（`RemoteTalk.swift` 的 `TalkView`）：沒通話 → `TalkHome`（頁首＋我的 ID 點了分享、好友｜最近｜我的、底部固定「＋ 加好友」、「用邀請連結」對話框）；通話中 → `InCallView`（返回、頭像、計時從對方加入算、語言 ⇄、泡泡、原聲／說話／掛斷三顆圓鈕，用 SF Symbols 電話圖示）。加好友的 ID 欄位用英文鍵盤、自動大寫並排成 XXXX-XXXX。
- 來電：`IncomingCallView` 整頁蓋在 App 最上層（任何畫面），頭像呼吸動畫、語言、紅色拒接、綠色接聽。主頁右上 `TalkEntryButton`（快錄、總覽兩種排布都有）紅色數字＝來電＋未接＋好友邀請。翻譯分頁右上的「遠距對話」照留。
- 模擬器＋假主機走過：邀請連結加入 → 通話畫面計時 → 取得 ID → 對方用 ID 加我 → 主頁紅點 → 接受（主機雙方 peers）→ 對方撥打 → 整頁來電 → 接聽進房 → 掛斷。**還沒驗**：兩支真手機、自己用 ID 加別人（等待對方接受）、刪除好友。
- 更新：遠距對話改成底部分頁「對話」（`Tab.TALK`，跟翻譯一樣是獨立的功能），圖示是兩個對話泡泡（`TalkGlyph`，跟「通話」錄音的電話圖示分開），有來電、未接、好友邀請時加紅點。「今天」的功能列多一顆「對話」（跟翻譯並排）；翻譯頁不再有遠距對話按鈕，主頁右上的電話鈕拿掉。當分頁時頁首沒有返回鍵。
- iOS 跟上（Android 1.1.162）：底部分頁多「對話」（`Tab.talk`，快錄：今天｜錄音｜錄音鍵｜飲食｜翻譯｜對話；總覽也有），圖示兩個泡泡（`TalkGlyph`），有來電、未接、好友邀請時紅點；分頁裡的遠距對話頁沒有返回鍵、不畫自己的背景。今天的錄音卡在「翻譯」旁加「對話」，總覽在「即時翻譯」旁加「對話」。拿掉翻譯頁的「遠距對話」鈕與主頁右上的電話鈕。邀請連結、時間軸、來電接聽都切到「對話」分頁（`TalkPage.shared.presented`）。
- 修正：通話中按返回（系統返回鍵或左上箭頭）不再跳到「今天」，而是留在「對話」的好友清單、通話繼續，上面一條綠色「通話中：○○　回到通話 →」；不在通話時按返回才回「今天」。切到別的分頁時「對話」圖示是綠點（通話中）。每一通新的來電都會自動跳到來電畫面（之前那通還在響也一樣）。
- 換自己的語言：通話畫面右上「我說 ○○ ▾」點了選語言（`RemoteTalk.setMyLanguage`：存成「翻譯 → 說的」，麥克風開著就用新語言重新聽；之後對方的話也翻成新語言）；「對話 → 我的」的「我說的語言」也可以點了改。每句話本來就帶語言代碼，所以通話中換語言對方照樣翻得對。
- 鈴聲（`TalkRing`）：撥出去等接聽 → 回鈴音（ToneGenerator TONE_SUP_RINGTONE，媒體聲道）；有人打來 → 手機的來電鈴聲（循環）＋震動，照系統的鈴聲模式（靜音不響不震、震動只震）；接聽、拒接、掛斷、離開畫面就停。manifest 加 VIBRATE。
- 頭貼：「對話 → 我的」點頭像 → 選照片（系統相片挑選器，不用相簿權限）或移除。App 裁正中間正方形、縮成 256×256 JPEG（`TalkAvatars.square`），存 files/talk_av/me.jpg，傳到每台有身分的主機 `POST /v1/talk/avatar`（body JPEG，最多 64 KB，空的 = 刪掉）；主機存 talk_avatars/<id>.jpg，contact 記 `av`（版本＝時間）。`GET /v1/talk/avatar/<id>`（X-Contact-Token）只有自己、好友、互相有邀請的人拿得到。上線回報（peers、requests、calls）都帶 av，App 版本變了才抓（`TalkAvatars.sync`），主機上沒有自己的就補傳（`pushIfMissing`）。好友清單、邀請、未接、以前的對話、來電、通話中都顯示照片，沒有就用名字第一個字。talk_test.py 13 個。
- iOS 跟上（Android 1.1.164～1.1.166）：通話中左上返回或從左邊滑 → 縮小（`RemoteTalk.minimized`），回到好友清單、通話繼續，上方綠條「通話中：名字　回到通話 →」；沒通話時好友清單的返回回「今天」。通話中在別的分頁，「對話」圖示綠點。新的來電（新房間）重新響。通話中右上「我說 語言 ▾」、我的「我說的語言／更改 ▾」→ `changeLanguage`（存成翻譯的「說的」，麥克風開著就用新語言重聽）。`TalkRing`：撥出等接聽回鈴音（440＋480 Hz），來電鈴聲＋震動（ambient 類別，靜音開關就不響；iOS 不讓 App 用系統鈴聲，所以是合成的）。`TalkAvatars`：我的點頭像直接開相簿（選單裡再開相簿在 iOS 會被吃掉）、裁正方形 256 JPEG 0.85、傳到每台主機（全部失敗才報錯）、版本變了才抓好友的；好友、邀請、未接、最近（依名字）、來電、通話中都顯示。
- 模擬器＋假主機驗過：返回縮小、綠條、分頁綠點、換語言鈕、上傳頭貼、好友換頭貼後自動抓下來顯示、移除頭貼（每台主機都刪）。**還沒驗**：真機的鈴聲與震動、通話中換語言後重新辨識、從左邊滑。

## 遠距對話：點對點直連（WebRTC 資料通道）
- 主機只做「介紹」：STUN（`local-ai/stun.py`，UDP 3478，只回 XOR-MAPPED-ADDRESS，不轉送資料、不是 TURN）＋信令 `POST /v1/talk/<room>/sig {to, data}`（只有收件人的長輪詢收得到）。開房 / 加入 / 撥打帶 `p2p=true`，成員清單有 `p2p`，回應帶 `stun_port`。
- App（`TalkP2P`，io.github.webrtc-sdk:android:150.7871.04）：開房 / 撥打的人（owner）看到對方 p2p=true 就發 offer；對方收到 offer 才建 PeerConnection 回 answer；ICE 候選逐個送（trickle）。STUN 位址 = 主機位址的 host ＋ stun_port。
- 打通後（通話頁上方顯示「直連」）：文字和原聲片段走資料通道（JSON 文字框；原聲每塊 12 KB base64，`clip` 在那句 `line` 之前送完），主機看不到。打不通或斷了（顯示「經主機」）就照舊走 /msg、/audio。同一句兩條路都收到不會重複（`receiveLine` 看定稿就跳過）。
- 對方是舊版（p2p=false）就不發起直連。
- 通話結束一律走 `RemoteTalk.endCall()`（自己掛、對方掛 ended=true、長輪詢回 404/401＝房間不在了）：停麥克風、關直連、清掉「重新連線中」等錯誤。泡泡：翻譯跟原文一樣（兩邊同語言）只顯示一次。
- 直連只給兩個人的通話用（`directLink()`：通道開著而且房間剛好 2 人）。第三個人加入就關掉直連、全部經主機；他離開後開房的人會再發起直連。（之前三人時直連的兩人互傳就不經主機，第三個人收不到。）
- 路由器：外面的手機要問得到 STUN，家裡路由器要把 UDP 3478 轉到 Mac（跟 TCP 8765 一樣的位址）。沒轉的話同一個網路還是能直連，外面的大多會退回經主機。
- 測試：stun_test.py（4）、talk_test.py（14）；`local-ai/p2p_test_peer.py`（電腦上用 aiortc 扮另一支手機）＋模擬器：雙向直連文字、手機送 470 KB 原聲分 41 塊都收到。測試版 intent：`--es debug_talk_say 文字 [--es debug_talk_clip 檔案]`。

## 遠距對話：個人資料、好友名片、暱稱
- 個人資料（`TalkProfile`）：「對話 → 我的」的「個人資料」卡：簡介（120 字）、所在地、工作（公司／職稱）、也會說的語言（最多 8 個，用翻譯語言清單選）；時區自動（TimeZone.getDefault）。存在手機，`POST /v1/talk/profile` 傳到每台主機（contact["profile"]、pv 版本）；`GET /v1/talk/profile/<id>` 跟頭貼一樣只有自己、好友、互相有邀請的人拿得到。主機上還沒有就在上線回報時補傳（至少時區）。
- 好友名片（`ui/TalkProfileUi.kt` FriendProfileSheet）：點好友那一列或頭貼、通話中點對方頭貼 → 底部名片：大頭貼、暱稱 / 原名、ID、上線、當地時間（比你快 / 慢幾小時）、說的語言、也會說、所在地、工作、簡介；可以取暱稱（點了直接跳鍵盤）、撥打、移除好友（會再確認）。通話中打開的名片沒有撥打 / 移除。
- 暱稱只存在這支手機（talk_store 的 alias:<主機雜湊>_<id>），好友清單、未接、以前的對話、來電、通話中都顯示暱稱；名片上看得到原名。
- 測試：talk_test.py 15 個、TalkProfileTest（當地時間差、JSON）；模擬器：Ana 的資料顯示在名片、取暱稱 ProfeAna、我的所在地傳到主機 Ana 看得到。
- iOS 跟上（Android 1.1.168～1.1.169）：
  - 點對點直連：WebRTC 用 SPM `stasel/WebRTC` 157.0.0（exactVersion）。`TalkP2P.swift` 同樣的信令格式與資料通道訊息；開房／加入／撥打帶 p2p:true；owner 看到對方 p2p 就發 offer；通話標題列顯示「直連」／「經主機」；直連時部分句、定稿（含原聲分塊）直接送，不行就照舊 /msg、/audio；`receiveLine` 同一句已定稿就跳過。注意：Xcode 下載 binary artifact 曾卡住，可以把 zip 放到 ~/Library/Caches/org.swift.swiftpm/artifacts/（檔名照 URL 換底線）再建置。
  - 個人資料、好友名片、暱稱：`TalkProfile.swift`（我的 →「個人資料」卡、上線回報時每台主機補傳一次時區、`FriendCardSheet` 從好友列和通話中點頭像打開、暱稱只存手機並顯示在好友、未接、最近、來電、通話中）。通話中的換語言與名片合成一個 sheet（同一個 view 掛兩個 sheet 打不開）。
  - 模擬器＋假主機＋ p2p_test_peer.py（aiortc）驗過：來電 → 接聽 → DATA CHANNEL OPEN、標題「直連」、收到直連的一句；名片、暱稱（標題列與原名）；時區自動補傳。**還沒驗**：手機送出直連（模擬器沒麥克風）、原聲分塊直連、兩支真手機、外網直連（要路由器轉 UDP 3478）。

## 翻譯：已下載可用的語言
- 翻譯 → 設定 最上面「已下載可用的語言」（`DownloadedLangsCard`）：手機上有翻譯模型的語言（英文內建）＋有離線語音辨識的語言，每個標「離線翻譯」（我的語言和它的模型都在）、「離線辨識」（手機裝好離線語音）；我說的語言標「翻譯模型」。我的語言模型沒下載會提醒。對應 iOS 的選項 A。
## 遠距對話：群組（打字、貼圖、位置、群組通話；不傳照片）
- 主機（talk.py、server.py；talk_test.py 19 項）：好友組成群組，最多 6 人、每人最多 50 個群組。文字、貼圖、位置放在主機 7 天（每群最多 2000 則），存在 ~/dylan-local/talk_groups.json（600 權限）；沒開 App 的人上線再拿。**主機會暫存群組內容**（使用者同意）。
  - `GET /v1/talk/groups`（X-Contact-Token）→ {groups:[{id,name,owner,seq,members:[{id,name,lang,uid,av}]}]}
  - `GET /v1/talk/groups/<gid>?after=N&wait=25` 長輪詢 → {…群組, msgs:[{seq,from,name,lang,kind,at,…}]}
  - `POST /v1/talk/groups` {name, members:[好友 id]}；`POST /v1/talk/groups/<gid>/msg` {kind:"text",text} / {kind:"sticker",sticker:"e:👍"} / {kind:"location",lat,lon,acc,place}；`/add` {members}、`/leave`、`/rename` {name}、`/call` {name,lang}
  - msg kind 另有系統事件：created、add（who, who_name）、leave、rename（text）、call（room, code）。每人每秒最多 5 則；不收照片（kind 只認 text/sticker/location）。
  - 群組通話：`/call` 開一間房（不用直連），其他成員的上線回報 calls 裡多 `group`、`gname`；聊天室留一則 call（3 小時內可以「加入通話」= 一般 /v1/talk/join）。
  - 上線回報多 `groups`：{gid:{seq,name}}，App 用來算未讀、發現新群組。
- 修：3 人以上時直連只送給一個人 → 直連只在房間剛好 2 人時用，第 3 人加入就關掉（iOS、Android 1.1.171 都修了）。
- iOS（`TalkGroups.swift`）：對話頁分頁「好友｜群組｜最近｜我的」，群組有未讀紅點（「對話」分頁圖示也算）；建立群組／加人選好友（同一台主機）；聊天室：打字（別人的字在手機上用 Apple 翻譯翻成自己的語言，下面小字原文）、內建 24 個 emoji 貼圖（只傳代號）、傳位置（先確認、只傳一次，地圖卡點了開 Apple 地圖）、群組通話（右上電話鈕；整頁來電顯示「群組：名稱」）、改名、退出。聊天記錄手機留最後 2000 則。
- Android（`TalkGroups.kt`、`ui/TalkGroupsUi.kt`）：對話頁分頁「好友｜群組｜最近｜我的」，群組有未讀時顯示「●」、群組列有紅色未讀數，「對話」分頁圖示的紅點也算群組未讀；建立群組／加人（選同一台主機的好友，建立最多 5 位、加人補到 6 人）；聊天室：別人的字用 ML Kit 翻成我的語言（下面小字原文、套用翻譯更正）、24 個 emoji 貼圖（e:代號）、傳位置（先要權限、再確認、只傳一次，地圖卡點了開地圖 App）、群組通話（右上綠色電話鈕 → 主機開房讓其他人都響；聊天室的「通話」卡 3 小時內可以「加入通話」）、⋯ 選單（改名、加人、退出）；整頁來電顯示「群組：名稱」。打開的群組長輪詢，其他群組靠上線回報的 groups 算未讀；聊天記錄存 files/talk_groups，留最後 2000 則。
- 模擬器＋假主機驗過：別人建群組 → 未讀數 → 文字、貼圖顯示；手機送貼圖、位置（主機收到含地名）；群組通話響鈴、接聽、經主機。**還沒驗**：真機翻譯、3 人以上真的一起通話、兩支真手機。

## 遠距對話：群組邀請要接受、一對一聊天、通話中打字與貼圖、群組翻譯修正
- 主機（talk.py、server.py；talk_test.py 21 項）：
  - 建群組、加人改成「邀請」：被邀請的人在 `invited`，**接受才變成成員**（看得到訊息、群組通話會響）。`POST /v1/talk/groups/<gid>/accept`、`/decline`；上線回報多 `group_invites:[{id,name,from,from_name,av,members:[名字]}]`。群組 JSON 多 `invited`、`dm`。msg kind 多 `invite`（who, who_name）、`join`、`decline`（舊的 `add` 不再產生）。人數上限算成員＋邀請中。
  - 一對一聊天：`POST /v1/talk/groups/dm {to: 好友 id}` → 同一對好友固定一間（`dm: true`，不用邀請、不能加人、不能改名，不算在 50 個群組上限）。訊息格式跟群組一樣（text / sticker / location）。上線回報 groups 裡也有，`dm: true`。
- iOS：
  - 群組分頁：上面是邀請卡「○○ 邀請你加入「名稱」」＋成員＋「加入／拒絕」（加入後直接打開聊天室）；清單不列一對一聊天；成員列多「邀請中：…」。
  - 好友列多藍色「聊天」鈕（有未讀紅點）、好友名片多「聊天」：打開一對一聊天室（標題是對方名字，右上直接撥打）。
  - 通話中（一對一或群組）多打字列＋貼圖：打的字、貼圖當成一句送（一般 /msg，對方照常翻譯；Android 不用改也收得到），只有 emoji 的句子放大顯示。
  - 群組翻譯修正：先用 NaturalLanguage 偵測打的字是什麼語言（設中文、打英文也會翻），以前沒翻好的打開聊天室時重新排隊翻譯。
  - 修：邀請連結在頁面剛出現時打不開（延後開）、看過的邀請連結回頁面又跳出來；「對話」分頁鍵盤會把打字列推上來。
- 模擬器＋假主機驗過：邀請連結加入通話、通話中送貼圖（對方收到）、一對一聊天雙向（貼圖、英文字）、群組邀請卡→加入→聊天室。**還沒驗**：真機翻譯（模擬器沒有）、通話中打字（模擬器注音鍵盤）、Android 端的邀請／一對一（Android 要照做）。
- Android（1.1.198；`TalkGroups.kt`、`ui/TalkGroupsUi.kt`、`ui/TalkScreen.kt`、`RemoteTalk.kt`）照做：
  - 群組分頁上面是邀請卡（「○○ 邀請你加入「名稱」」、成員、加入／拒絕；邀請人有暱稱就用暱稱），加入後直接打開聊天室；「群組 ●」也算邀請。清單不列一對一。聊天室副標題多「邀請中：…」；加人、上限算成員＋邀請中。系統訊息 invite／join／decline，自己寫「我」。
  - 好友列多藍色聊天鈕（信封圖示，有未讀紅點），好友名片多「聊天」；一對一聊天室標題是對方（暱稱）＋頭貼，右上直接撥打，沒有 ⋯ 選單。聊天室（群組或一對一）現在由 `TalkGroups.chat` 決定，整頁顯示。
  - 通話中：貼圖鈕＋打字列（`RemoteTalk.sendTyped`：一般定稿句子，直連就走直連），只有 emoji 的句子放大顯示（`RemoteTalk.isSticker`）。
  - 群組翻譯：ML Kit language-id（`com.google.mlkit:language-id:17.0.6`，內建模型）偵測打的字，偵測不出來才用對方設定的語言；打開聊天室時，最後 200 則裡沒翻好的重新翻。
  - 模擬器＋假主機驗過：邀請卡 → 加入 → 聊天室（英文翻成中文、貼圖）；一對一：建立、對方西班牙文（設定是英文）偵測後翻成中文、我送出；通話中送貼圖和打字（主機收到）。**還沒驗**：兩支真手機、通話中對方收到打字句的翻譯（舊路徑，應該不變）。
## macOS：大D的主機管理 App（2026-11-29，Codex）
- `macos/` 是 macOS 14 以上的 SwiftUI App。從 worktree 根目錄執行 `bash macos/build-app.sh`，開啟 `macos/build/Dylan Host Admin.app`。
- 第一版為本機唯讀管理介面，使用 `GET /v1/health`、`/v1/models`、`/v1/jobs`、`/v1/devices`。顯示主機與模型狀態、排隊筆數、預估等待、工作狀態及配對裝置權限。App 只連回送位址，可選埠，存取碼只在記憶體保留，手動重新整理。
- 驗證：App 編譯、打包、簽署檢查與啟動；Swift 用戶端對 `fake_host.py` 讀取四個端點，驗過模型、處理中的測試工作、已配對裝置及錯誤存取碼。正式主機及 App 逐頁畫面未驗。
- 圖形化介面改版：macOS 原生側欄分主機概況、工作佇列、配對裝置與模型。概況顯示摘要卡及 Swift Charts 長條圖，圖表只統計登入身分有權讀取的工作。工作表可依狀態篩選，連線在獨立視窗設定，工具列支援 ⌘R 重新整理。新版編譯、簽署檢查及啟動通過；新版連線後畫面待驗。
- 主機概況新增「Mac 系統資源」：開機時間及已運作時間取自 macOS 本機開機時間，儲存空間以家目錄磁碟為準，記憶體顯示全機實體 RAM 使用量估計（含壓縮與有線記憶體，排除可清除及檔案快取）。概況開啟時每 5 秒更新，未連線也可查看；已驗證實機讀值、SwiftUI 面板渲染、App 建置簽署及啟動。
- macOS 圖形模組：系統資源分成三張卡，運作時間以天、時、分呈現，儲存與記憶體以圓環及容量數字呈現。服務指標和模型頁沿用同一套卡片，工作及裝置明細保留原生表格。系統資源卡已渲染檢查，App 已重新打包、簽署並啟動。
- macOS 單頁總覽：側欄頁籤合併為垂直捲動總覽，模型、工作與配對裝置均使用卡片，工作篩選與工具列重新整理保留。已以模擬資料在 760 pt 寬度渲染全頁檢查。
- `/v1/health` 新增 `service_started_at`、`models_ready_at`（Unix 秒）。前者為後台程序開始初始化，後者為當前模型組最近就緒時間，載入或不可用回 null。macOS 單頁用獨立卡顯示時間與經過時間，舊主機無欄位時照常顯示其他資訊。已驗隔離假主機端點、Swift 解碼（含舊版回應）及畫面。jobs_test 10/10、talk_test 19/19。正式主機尚未部署。
- macOS 緊湊總覽：移除主視窗 ScrollView，內容卡依內容高度配置。工作和裝置每頁兩筆，既有工作篩選保留，任一頁可用前後按鈕，模型選項在卡片內按鈕展開。已使用多筆資料測最小視窗 930 × 550 pt 的渲染，以及未連線畫面。
- macOS 後台復原：`LocalService` 讀取本機使用者域 `com.dylan.localai` 狀態。停止時以不帶 `-k` 的 kickstart 啟動，未載入且存在該 LaunchAgent 設定時 bootstrap；執行中需確認且僅在工作檔與最近 API 狀態都未顯示忙碌時 kickstart -k。無法讀佇列或疑似上傳時阻擋中斷。錯誤紀錄讀取最後 128 KiB／250 行，只顯示分類和時間並可篩錯誤。測試以注入的 launchctl 驗證 5 項情況；真主機僅唯讀查狀態，未實際重啟。

## 遠距對話：群組成員名單、建立者移出成員／收回邀請（2026-11-29，Claude Android）
- 使用者回報「無法顯示與管理群組成員」。
- 主機（talk.py、server.py；talk_test 22 項）：`POST /v1/talk/groups/<gid>/remove {member}`：只有建立者（owner）可以；對象是成員就移出，是邀請中就收回邀請；不能移除自己（要用 /leave）；一對一不行。回傳群組（同 /add）。群組留一則 msg kind `remove`（who, who_name）。被移出的人：群組從上線回報 groups 與 /v1/talk/groups 消失，讀取回 404。**要在 Mac 上重新部署大D的主機才有。**
- Android（`ui/TalkGroupsUi.kt` 的 `MembersDialog`、`TalkGroups.remove`）：聊天室點標題（或 ⋯ →「成員」）打開成員名單：頭貼、名字（好友有暱稱用暱稱，自己寫「我」）、語言、ID、「建立者」標籤；下面「邀請中」（等待對方接受）。建立者每列有「移出」／「收回邀請」（先確認）；別人看到「只有建立群組的人可以移出成員。」；還有空位就有「加人」。系統訊息「{0} 把 {1} 移出群組」；被邀請／被移出的人名字一律先用好友暱稱。
- 另修：分享我的 ID 的文字改成「在大D →「對話」→「加好友」輸入」（舊的寫「翻譯 → 遠距對話」；舊 key 留著給 iOS）。
- iOS 要照做：成員名單（點聊天室標題）、建立者移出／收回邀請、remove 系統訊息、分享 ID 的新文字（新 key 已有 en、ko）。
- 模擬器＋假主機驗過：非建立者看名單（只有說明、沒有移出鈕）；建立者建群組 → 收回 Bob 的邀請 → 移出 Ana（Ana 讀取變 404）；對方（建立者 Ana）把我移出 → 我的群組清單少了那個群組。
- **iOS 已照做（2026-11-29，Claude iOS）**：`TalkGroups.swift` 的 `GroupMembersSheet`、`TalkGroups.remove(_:member:)`；聊天室點副標題（成員那行）或 ⋯ →「成員」打開；建立者有「移出」／「收回邀請」（先確認）；系統訊息 remove；上線回報裡沒有的群組就從手機拿掉（打開中的聊天室與表單會自己關掉，不會剩空白頁）；分享 ID 用新文字。模擬器＋假主機驗過：非建立者看名單（建立者標籤、只有說明＋加人）、被建立者移出 → 表單與聊天室關掉、群組清單少了那個群組。主機已部署（bak21）。
- macOS 自動連線與刷新：本機 launchd 服務執行時從 `~/dylan-local/config.json` 讀取連接埠和存取碼。App 不另存或顯示自動讀取的存取碼，只連本機回送位址。手動連線可供本機測試主機使用。前景立即抓取一輪，間隔 8 秒再抓取服務、模型、工作與裝置，離開前景時取消輪詢，保留 ⌘R。Swift 測試 8 項通過，正式主機已觀察到 App 完成兩輪本機認證與刷新。
- macOS 管理操作：管理者可在模型卡切換語音／語言模型、由配對裝置列設定或取消管理者及停用裝置，以及從工作列取消／刪除工作。操作均需確認。App 使用既有 `/v1/config`、`/v1/devices/admin`、`/v1/devices/revoke` 與 `DELETE /v1/jobs/<id>`，成功後刷新，模型載入狀態由既有輪詢更新。
- 遠距對話統計：`/v1/health` 宣告 `talk_stats` 能力，`GET /v1/talk/stats` 僅限管理者，回傳 90 秒內活躍、去重好友關係、群組與保留期訊息、群組檔案大小及 STUN 狀態。統計群組及訊息排除一對一，訊息計數包含文字／貼圖／位置。舊主機仍可顯示其餘資料。
- macOS 自用安裝包：`bash macos/package-app.sh` 產生 DMG，內含附大D圖示的 App 與 Applications 捷徑。驗證：Swift 測試 8 項、jobs 10 項、talk 22 項、管理 HTTP 2 項、Swift 用戶端對假主機測試、最小視窗排版、DMG 掛載與簽署。正式主機尚未部署統計端點。
- 遠距對話連線管理：管理者的唯讀 `GET /v1/talk/activity` 回通話參與者、最近 40 秒內有輪詢的文字聊天室，以及 90 秒內活躍的上線者與時間。文字聊天室狀態來自既有手機 API 的輪詢，沒有收集鍵盤輸入或訊息內容。管理者確認後可用 `POST /v1/talk/activity/end {room}` 結束通話，手機收到既有 `ended=true`，群組成員和已存訊息保留。macOS 頁面維持免捲動，連線明細使用彈出視窗。已驗證 talk 24 項、管理 HTTP 3 項、Swift 測試 8 項及假主機的 Swift 用戶端與版面。

## 翻譯與通話負載工具（2026-11-29，Codex Windows）

- 記憶體／量更新：`memory_probe.py` 用標準函式庫與平台原生命令唯讀採樣，Windows可用實體記憶體＋Working Set、Linux MemAvailable／VmRSS、macOS沿用SystemResources近似占用＋可得Physical Footprint／壓縮／Swap／壓力。RSS、Footprint、全機用量不相加。`--server-pid`僅能搭配回送網址，PID不進可攜profile。採樣獨立於health輪詢，分baseline/load/recovery；容量額外判全機餘裕（預設10%）、Swap每級增長（預設256MiB）、critical與採樣完整性。warning如實保留，未知欄位null。20項HTTP＋6項probe測試通過，修正極短測試窗口造成的排程不穩定。
- 最高通過級別附成功次／分鐘與固定等長樣本輸入字元／分鐘，混合長度不外推，分列最高觀測吞吐量與達服務門檻的吞吐量。Mac讀回前次7人41.7句／分鐘，16字樣本約667字元／分鐘（11.1字元／秒）；6人40.5句／分鐘，8人39.7句／分鐘且不達延遲／錯誤門檻。
- 本輪正式記憶體僅空載30秒與停止後30秒：全機占用峰值12.44／12.50GiB、最低餘裕3.56／3.50GiB、壓縮峰值6.71／6.64GiB、Swap約9.32／9.31GiB、每段30筆皆warning（level2）。另以footprint與vmmap確認服務Physical Footprint8.79GiB、生命期峰值8.91GiB，RSS19.41MiB不代表完整負擔。模型／GPU各別歸因未知。
- 本次在已知warning且約9GiB Swap背景下再做1～8人正式壓測，被自動審核以可能造成服務退化、未獲使用者針對該已知風險明確批准而拒絕；沒有以其他路徑重試加壓，只完成唯讀診斷。含記憶體的持續翻譯容量仍待當下使用者批准後實測，不能沿用舊7人作新結論。

- 正式主機情境結果（Mac Codex 執行，Windows 讀回，2026-11-29）：Mac mini Apple M4、10 核 CPU、16 GB 統一記憶體，`mlx:mlx-community/Qwen3-8B-4bit`，本機 loopback HTTP，開始前確認就緒與無工作。單人固定樣本各 3 次／逾時 60 秒：16 字中翻英首段 P95 1.21 秒、完成 2.15 秒；186 字中翻英 1.66／14.50 秒；16 字中翻韓 0.62／1.75 秒，均 3 成功、0 失敗。
- 正式短句中翻英容量短測：每級新增請求 20 秒，使用者完成後停 1 秒，最少成功樣本改為 3。完成 P95（秒）依並行 1／2／4／6／7／8 人為 1.54／2.75／5.57／8.66／9.04／10.97。7 人 20 成功、0 失敗；8 人 20 成功、1 失敗（4.76%），完成 P95 與失敗率都超出 10 秒／1% 門檻，故本輪界線為 7 通過、8 失敗。這不是長時容量保證，長句與韓文只有單人，未測 STT、翻譯品質、手機本機模型或跨網路。
- Windows 隔離 HTTP 使用真實 Rooms 的單輪通話觀測：2 人 12 筆送達 P95 18.1 ms；20 人／10 通一對一 120 筆 P95 509.2 ms；60 人／10 通六人群組 600 筆 P95 1028.0 ms；60 人群組附 69632 bytes 合成原聲，600 筆 P95 511.8 ms、600 次原聲下載比對通過。所有訊息皆送達，但三種多人情境超過 500 ms 目標；各只跑數秒，不能認證正式容量或推論附音訊更快。

- 正式 Mac 主機初測發現新版串流使用 `choices[].delta` 字串，測試工具原先只認 `delta.content` 物件。已同時支援兩種格式並新增回歸，原始解析失敗不能當硬體容量結果。連同通話持續在線與保留期修正，共 17 項測試通過。

- 情境驗證修正：主機 MAX_ROOMS=30 包含結束後暫留 60 秒的房間。通話 capacity 改為整階段保持同一批房間連線，持續傳訊，級間預設 cooldown 65 秒；一般模式保留原本固定句數與反覆開房行為。新測試覆蓋每級只建立目標房間數，以及 30 次快速關房後受限／虛擬時鐘 61 秒後恢復。Windows 的 2／20／60 人短輪報告只代表隔離 HTTP 與真實 Rooms 邏輯，不能當正式主機容量。

- 容量模式更新：`--capacity` 自動倍增至首次超標，再二分到相鄰人數／通話數。依成功主要操作 P95、完整操作失敗率、health 與模型就緒狀態、最少樣本、實測峰值並行判定 passed／failed／inconclusive。報告顯示最高通過與最低失敗總人數；到設定上限全過只回報已測下界。預設翻譯 P95 10 秒、通話送達 P95 0.5 秒、health P95 2 秒、失敗比例 1%、20 筆成功延遲樣本，每級 60 秒。樣本不足須延長測試，峰值不能推論全程維持。
- `load_profiles/translation.json`、`call.json` 可跨 Windows／Mac／Linux 沿用，`--profile`／`--save-profile` 支援 CLI 覆寫；設定不含憑證／網址／樣本路徑。複製單支程式、profiles 與樣本即可重測，`--label` 識別主機。15 項隔離 HTTP 測試通過，已知並行上限為 2 的主機被工具測出 2 人通過、3 人失敗。正式模型與硬體極限未驗，測試端執行緒／頻寬也可能構成瓶頸。

- `local-ai/load_test.py`，Python 3.9+ 標準函式庫，Windows／Mac CLI。`translation` 透過既有 chat completions SSE 測主機 LLM 翻譯，記錄第一段非空文字與完整回應延遲；`call` 測房間建立、2～6 人加入、輪流發訊與其他成員並行長輪詢，可選原聲上下載逐位元組比對，finally 離開自己的測試房間。
- 支援並行級別、每位次數、階段持續時間、句間停頓、暖機、請求逾時與失敗比例停止升壓。固定並行閉迴路，每兩秒測 health，輸出離線 HTML（含 P95 圖）、JSON、CSV。失敗與中止結束碼 1。報告省略憑證、URL、房號、文字與音檔內容，保存模型 ID、樣本字數與 SHA256 供比對。
- 首版範圍：尚未測手機端辨識／翻譯、翻譯品質、好友來電通知、群組邀請、P2P SDP/ICE 或音訊延遲／抖動／遺失，無 CPU/GPU 採樣或混合模式。測試開房會依既有 API 建立聯絡人，建議用隔離主機。
- 使用說明 `local-ai/LOAD_TEST.md`。驗證使用真實 `talk.Rooms` 加隔離 localhost HTTP，覆蓋並行串流、群組投遞、原聲完整性、503 脫敏、串流中斷、時限、暖機失敗、使用者中止與百分位計算。正式主機負載與 Mac 執行尚未驗證；未修改或部署主機 API。
## 車機（Android Auto）上的遠距對話通話（2026-11-29，Claude Android）
- 使用者問「車機上能用通話功能嗎」→ 做了。只有 Android（iOS 的 CarPlay 不在這次範圍）。
- `CarMediaService` 多一個分頁「對話」（今天｜對話｜報告）：
  - 通話中：「掛斷」、「開／關麥克風」。
  - 來電：「接聽：○○」（群組通話副標題是「群組：名稱」）。
  - 未接來電（一對一、對方是好友）：「未接：○○」，點了回撥。
  - 好友（上線中在前，最多 20 位；還沒接受的不列）：點了撥打。
- 播放器：來電時響鈴（`TalkRing`）＋標題「來電：○○」，按播放＝接聽、按暫停＝拒接（dismiss）。通話中標題「通話中：○○」，自訂按鈕「掛斷」「開／關麥克風」，按暫停＝掛斷。掛斷後標題回到「大D」。
- 車機服務一開就 `RemoteTalk.startPresence`（App 沒開也收得到來電）。
- Android 不讓 App 在背景開麥克風 → `TalkCarActivity`（透明跳板，跟 `RemoteRecordActivity` 同一招；鎖屏也能開）：撥打／接聽 → 等接上 → 開 `TalkCallService` → 自動開麥克風（開車不用按）→ 關掉。需要「顯示在其他應用程式上層」，沒有就發全螢幕通知，在手機點一下。
- 新的 `TalkCallService`：遠距對話通話中的麥克風前景服務（通知「遠距對話通話中」＋「掛斷」）。通話畫面出現時也會開，所以在手機上通話時退到背景、關螢幕，麥克風也不會被系統靜音。通話結束自己關。
- 測試用（debug 版）：`am start -n com.example.wristai/.MainActivity --es debug_car_play <id>`，id 可以是 `play`、`pause`、`action:talk_mic`、`action:talk_hangup`、`talk_call:<聯絡人 id>@<主機>`，前面加 `delay:` 會等 5 秒（先按 Home 測背景）；logcat「CarTest」印出各分頁內容。
- 模擬器＋假主機驗過（App 在背景）：對話分頁清單；Ana 來電 → 播放器「來電：Ana」→ 播放接聽 → 通話中、麥克風自動開（AudioRecord active、silenced:false）→ 關／開麥克風 → 暫停掛斷（主機收到 DELETE、前景服務關、麥克風釋放）；從車機撥給 Ana → 接上、麥克風開 → 掛斷鈕。**還沒驗**：真的車機（Android Auto 要開發者模式「未知來源」）、車上喇叭／麥克風的回音、手機鎖著時的跳板。
- 另修（iOS 回報「翻譯晚一則才出現」時順便查的）：Android 群組聊天好幾則同時翻好時，`_msgs` 讀改寫會互相蓋掉，有一則一直沒譯文 → 改成 `MutableStateFlow.update` 原子更新（輪詢合併時也保留已經翻好的譯文）。驗過：三則同時到，三則都有譯文。
## 翻譯 → 設定：語言下載顯示（2026-11-29，Claude iOS，照 Android `TranslateHub.kt`）
- `TranslateLangs.swift`：`AppleTranslateModels`（Apple 翻譯跟「我說的語言」互翻的狀態：installed／downloadable／busy；`download()` → `PrepareTranslationHost` 用 translationTask 呼叫 `prepareTranslation()`，同一組語言重下載用 `config.invalidate()`）、`DownloadedLangsCard`（= Android DownloadedLangsCard）、`OfflineModelsCard`（= Android OfflineModelsCard，少了刪除與只用 Wi-Fi：iOS 由系統管理）、`LangBadge`。
- `Hub.swift` 的 `TranslateSettingsView`：最上面「已下載可用的語言」，朗讀下面「離線翻譯模型」。

## 遠距對話：訊息帶語言簡碼（2026-11-29，Claude Android）
- 使用者要求：傳的訊息加上語言種類的簡碼，讓對方知道，方便多方翻譯。
- 主機（talk.py；talk_test 26 項）：群組／一對一的文字訊息收 `lang`（像 en、zh-TW、nan-TW，`LANG_RE`；不合格式或沒給就用對方設定的說話語言，跟以前一樣）。通話的句子本來就有 lang。**要在 Mac 上重新部署才會存傳送端給的 lang**（舊主機會忽略，不會壞）。
- 傳送端決定語言（`TalkGroups.sendLang`）：ML Kit language-id 偵測打的字；跟我設定的說話語言一樣就送完整設定（zh-TW），不一樣送偵測到的（en、es…）。偵測不出來（太短）：看文字（韓文 ko、假名 ja、漢字 zh）；只有拉丁字母、而我說的是中日韓等非拉丁文字 → en；其他 → 我的設定。`ar-Latn` 這種羅馬拼音猜測不算（Hello Ana 曾被猜成 ar-Latn）。通話中打字（`RemoteTalk.sendTyped`）也用同一套；貼圖用設定的語言。
- **2026-11-29 使用者改：簡碼不用顯示出來** → 畫面上的標籤拿掉了（訊息裡照樣帶 lang，接收端翻譯照樣用）；下面「顯示」這段只是當時的做法，現在不顯示。iOS 也不用做標籤，只要送出時帶 lang。
- （已拿掉）顯示：簡碼 `TranslateLangs.code`（zh-TW → ZH、en-US → EN、nan-TW → NAN），小框標籤 `LangTag`。
  - 群組／一對一聊天：時間旁邊「EN → ZH」（翻過）或「EN」（沒翻、自己的）。原文語言用接收端偵測到的（Msg.src，存在手機），沒有才用訊息的 lang。打開聊天室時，還沒標語言的舊訊息會偵測一次（自己的只標、不翻）。
  - 通話泡泡：下面一樣有「ES → ZH」／「ZH」。
- 翻譯：接收端還是先偵測、偵測不出來才用訊息的 lang。
- iOS 要照做（同樣的送出 lang、標籤；NaturalLanguage 偵測太短時的規則照上面）。
- **iOS 已做（2026-11-29）**：`TalkGroups.sendLang(_:mine:)`（NLLanguageRecognizer；太短看文字：韓 ko、假名 ja、漢字 zh；拉丁字母＋我說非拉丁文字 → en），`TalkGroups.send` 的 text、`RemoteTalk.sendTyped` 都帶；不顯示標籤。
- 模擬器＋假主機驗過：Ana 送 en（EN → ZH）、es（ES → ZH）、沒帶 lang 的法文（偵測 FR → ZH）；我打 Good night everyone → 主機存 en、標 EN；Ok thanks（太短偵測不出來）→ en、EN。**還沒驗**：通話泡泡的標籤畫面、真機。

## 遠距對話：雙方可以同時說話（2026-11-29，Claude Android）
- 使用者回報：通話時（直連）無法接受同時語音傳入。原因（主機轉送也一樣，直連只是句子、原聲來得更快更密）：
  1. 播對方的原聲＋翻譯時，`TalkAudio.Mic` 送**靜音**給辨識（防止把喇叭的聲音當成自己說的）→ 播放期間我說的話全部丟掉。
  2. 每句先播原聲、再唸翻譯，一句 5～10 秒；對方一直說就一直在播 → 我一直說不進去。
  3. 翻譯朗讀走媒體聲道（`USAGE_MEDIA`），手機的回音消除管不到。
- 改法（Android）：
  - `TalkAudio.Route`：通話開始切 `MODE_IN_COMMUNICATION`，沒戴耳機用喇叭、有耳機（有線／USB／藍牙／車上）走耳機；通話結束改回一般。Android 會在通話模式的 App 幾秒沒錄音也沒播放時自己改回一般 → 開麥克風、每次播放前再確認一次（`Route.apply`）。需要 `MODIFY_AUDIO_SETTINGS`（一般權限，已加進 manifest；沒有的話 setMode 會被系統拒絕）。
  - `Mic`：明確打開 `AcousticEchoCanceler`、`NoiseSuppressor`。**有回音消除或戴耳機就不再送靜音**；兩個都沒有（例如模擬器）才退回舊做法。
  - `Player`：原聲、翻譯朗讀都走 `USAGE_VOICE_COMMUNICATION`（`Speaker.speak` 多 `usage` 參數）；我在說話（麥克風 RMS > 1800，0.7 秒內）時原聲降到 30% 音量；排著的超過 2 句就只唸翻譯、不播原聲。
  - 漏網的回音：`TalkEcho`（新檔，純 Kotlin，`TalkEchoTest` 3 項）：記住最近 20 秒播出來的對方原文、翻譯；我辨識出來的句子跟其中一句的字兩兩組合（bigram）重疊 ≥ 60%（用短的那句當分母，聽到一部分也算）就當回音，不送、不顯示。少於 4 個字不判斷（「好」「OK」不會被吃掉）。
- iOS 要照做：通話時 AVAudioSession `.playAndRecord` + `.voiceChat` 模式（內建回音消除）、`.defaultToSpeaker`，播放時不要停辨識；同樣的回音文字比對規則。
- **iOS 已做（2026-11-29）**：`LiveCaptions.talkCall`（RemoteTalk 開麥克風時設）→ `.voiceChat`＋`inputNode.setVoiceProcessingEnabled(true)`（iOS 17 起不壓低我們自己的播放）；有回音消除或耳機 → `talkDuplex`：播放中照樣送辨識、原聲片段不再剪成靜音；`TalkPlayer`：我在說話（RMS > 0.05，0.7 秒內）原聲 30%、通話中排 ≥ 2 句就只唸翻譯；`TalkEcho.swift` 同 Android。模擬器沒有回音消除 → 照舊。真機還沒驗。
- 模擬器驗過：撥出 → 開麥克風 → 音訊模式 `MODE_IN_COMMUNICATION`、走喇叭、收音 VOICE_COMMUNICATION 沒被靜音；過 10 秒還是通話模式；掛斷 → 回 `MODE_NORMAL`、麥克風放掉。模擬器沒有回音消除（`echoCancel=false`），所以模擬器上還是舊的播放時送靜音。**還沒驗（一定要真機）**：兩支真手機同時說話、喇叭模式的回音大小、回音比對有沒有誤吃真話、藍牙耳機／車上。

## 翻譯「說的語言」：「線上」標籤改成「未下載」（2026-11-29，Claude Android）
- 使用者要求：語言清單的「線上」改為「未下載」，免得以為已經可以用。Android：`ui/TranslateLangPicker.kt` 的 `RecogBadge`（ONLINE → 「未下載」，灰色）；其他兩種不變（「離線」綠、「可下載離線」青）。新字串「未下載」（en、ko）。
- iOS 要照做：`LiveTranslateView.swift` 語言列的「線上」（手機上／線上）改成「未下載」。
- 模擬器上每種語言都能下載離線，看不到這個標籤；Fold5 上才有只有線上辨識的語言。
- （同一天再改）使用者要求「離線」二字改為「本地」（英文 Local、韓文 로컬）：Android 所有「在手機上處理」意思的「離線」都改了（語言標籤「本地」、「可下載到本地」、本地翻譯模型、本地辨識、本地語音、AI 引擎「本地（Galaxy AI）」、辨識錯誤訊息等）；設定裡的統計改成「本地已裝 {0} 種、可下載 {1} 種、未下載 {2} 種」。**好友狀態的「離線」（不在線上）沒改**。新字串都有 en、ko；舊字串留著給 iOS。iOS 要照做。

- macOS 管理 App 使用 `macos/Assets/AppIcon.png` 專用深藍綠與薄荷綠圖示，建置時產生 ICNS。已驗證 App 簽署及 DMG。
- macOS 總覽分兩區且維持單視窗免捲動。系統狀態含 Mac 資源、launchd、模型啟動時間及設定。使用狀態含遠距對話與上線者、翻譯可觀測性、主機報告及飲食工作分布（沿用工作 API）、佇列與配對裝置。手機翻譯目前未回報主機用量，卡片顯示無資料。已驗證 930 × 660 pt 版面及 Swift 測試。此次改版只改桌面 App。
- macOS 工具列「外觀」提供跟隨系統、淺色、深色。透過 AppStorage 記住偏好，使用 SwiftUI 色彩配置套用至視窗。已驗證三個選項映射、淺色與深色渲染及 DMG。
- 主機 AI 計量：本機報告、飲食分析與 AI API 共用模型計量。SQLite 儲存模型回報、估算或未知計數，並將工作提交當下的使用者歸屬存入佇列。共用碼列在 shared，配對裝置可由管理者分配給同一個使用者。改派不改歷史。macOS 可依日期、功能與使用者查詢，並下鑽逐次模型呼叫。未涵蓋手機端翻譯與直連雲端。已驗 HTTP 權限與兩台裝置合計、改派歸屬、報告分段、串流估算、Swift 端串接與版面，DMG 已重包。正式部署須一起更新 usage.py 與 server.py。
- 使用者總覽：管理者專用 `/v1/usage/users` 根據已驗證的配對裝置關聯整合姓名、最新活動、通話與文字聊天室數、配對裝置及指定時間的用量。跨裝置同一房間去重，未連結的訪客與共用碼分開。macOS 把使用者卡放在使用狀態主位置，顯示上線／離線／未連結和今日 token，點開可看個人與用量明細。已驗管理 HTTP 4 項、talk 25 項、Swift 8 項、用戶端解碼及最小視窗渲染。正式主機要同步更新 server.py、talk.py、usage.py。
- 正式主機已部署 codex/mac@7e1ea02（bak22）。首次 bootstrap 失敗後已重新載入並驗證模型、STUN、AI 用量、使用者總覽、裝置歸屬與遠距對話端點。新版管理 App 已實際讀取正式使用者總覽。
- macOS 三區總覽將後台執行、模型就緒及 STUN 放最上方的主要區。次要區顯示資源、模型設定、遠距活動和報告工作。使用者區包含上線、個人用量及配對裝置。正式主機資料與未連線版面均已渲染驗證。
- macOS 主要區使用大燈號表示後台、模型與 STUN。綠色正常，紅色停止或故障，黃色載入或待確認。各燈附符號與文字。已驗證正式資料在 930 × 780 pt 視窗的兩種外觀。
- macOS 下方左右欄以內容寬度配置，左為次要、右為使用者。右欄保留名單及裝置所需的空間，其餘給左欄。已驗證不同寬度與免捲動排版。
- macOS 資源卡移至主要燈號下方。使用者與配對裝置各自使用連續清單，筆數多時在卡片內捲動。已驗證各 0、2、50 筆時，930 × 800 pt 最小視窗可呈現完整總覽。
- macOS 主要區共用同一個三欄配置，上方為服務、下方為資源，兩排欄寬與間距一致。每排基於最高卡片對齊邊界。已驗證兩種視窗寬度及免捲動。
- macOS 將重啟及錯誤紀錄收進燈號同列，時間資訊以單列呈現。使用者欄加寬，姓名與 token 用 16 pt、狀態保留文字和燈點，預設連續顯示三筆。已用測試名單驗證兩種外觀於 930 × 760 pt 可免捲動。
- macOS 主要區的模型卡顯示現用 ASR／LLM。STUN 顯示直連用途、預設 UDP 3478 及主機運作狀態；本機啟動與外網可達性分開標示。Mac 資源卡標示開機至今。此變更只改 UI。
- macOS 保留上方整寬主要區。下方左為次要（模型設定、遠距對話、報告直向排列），中為使用者，右為配對裝置。兩份名單維持連續捲動，在三種寬度和 50 筆測試資料下免整頁捲動。
- macOS 遠距對話在主要區第三整排，依即時、統計、操作分配寬度。活動 API 無資料時，通話與文字聊天數顯示破折號。已驗證版面和 DMG。
- macOS 總覽採共用字級，覆蓋主要服務、資源、遠距、使用者、裝置、報告與明細。已用版面渲染比較字級前後及連線狀態，並驗證 DMG。

## macOS 管理 App 的軟體版本

總覽次要欄顯示 iOS、iPadOS、Android、watchOS、Wear OS，以及本機 macOS 管理 App 的版本。行動端數字以各平台最近確認的發行或安裝紀錄為準；未有紀錄時顯示「未回報」。各平台確認新版本後更新 `macos/software-versions.json`，管理 App 重新打包後即顯示新紀錄。macOS 本機版本由打包腳本依共用版本前綴及 Git commit 數寫入 Info.plist。

## 對話頁改成通訊軟體的架構（2026-11-29，Claude Android）
- 使用者要求：對話的 UI、架構採 LINE-like（只學架構，不用 LINE 的商標、顏色）。
- 分頁：「好友｜聊天｜通話」（原本 好友｜群組｜最近｜我的）。右上齒輪＝「我的」（名字、頭貼、個人資料、語言、播放設定），整頁、有返回。
  - 好友（主頁）：最上面是自己（頭貼、名字、簡介或 ID，點了到「我的」）；搜尋（名字、暱稱、ID、群組名；好友＋群組超過 3 個才出現）；好友邀請；「群組 · n」（可收合，點了開聊天室）；「好友 · n」（可收合，上線中在前）；下面「＋ 加好友」。
  - 聊天（`ChatsTab`，取代 GroupsTab）：一對一＋群組都在這裡，照最後一則的時間排；每列：頭貼（群組是色塊字首）、名字（群組後面「(人數)」）、最後一則（翻好的；群組前面加「名字：」；[貼圖]、[位置]、[群組通話]、系統訊息）、時間（今天 HH:mm／昨天／M/d／yyyy/M/d）、紅色未讀數。上面群組邀請卡，下面「＋ 建立群組」。分頁標題「聊天 · 未讀總數」。
  - 通話（原「最近」）：未接來電、通話記錄（回播）。
- 清單要有最後一則：`TalkGroups.loadAllLocal`（手機存的記錄全讀）、`TalkGroups.sync`（主機有新的、沒打開的聊天室用 `?after=N&wait=0` 拉下來，不算已讀；別人的字照樣翻）；聊天清單出現時、上線回報的序號變了時呼叫。
- 聊天室訊息：別人的在左（頭貼 36dp＋名字（群組才有）＋泡泡，時間在泡泡右下）；自己的在右（時間在泡泡左下）；同一人 3 分鐘內連續的只在第一則顯示頭貼、名字；換日顯示日期分隔（今天／昨天／11/28（週五））。系統訊息文字抽成 `systemText`。
- 修：清單已經先把新訊息拉下來時，打開聊天室不會算已讀 → 打開時、長輪詢每次回來都標已讀到最新。
- iOS 要照做（同樣三個分頁、齒輪「我的」、聊天清單排序與預覽、訊息左右排版、日期分隔）。
- **iOS 已做（2026-11-29）**：`RemoteTalk.swift` 的 `TalkHome`（分頁、齒輪 → `TalkMeTab` 整頁、好友頁自己／搜尋／可收合群組與好友）、`TalkGroups.swift` 的 `ChatsTab`、`GroupBadge`、`TalkGroups.sync/lastMsg/preview/systemText/listTime/memberName`，`GroupChatView.row`（左右排版、連續訊息、`dayDivider`）；打開與每次長輪詢都 markRead。
- 模擬器＋假主機驗過：好友頁（自己、搜尋、群組 2、好友 3）、聊天清單（Ana 一對一 1 則未讀、群組 1 則未讀、預覽是翻好的中文、時間）、群組聊天室排版、通話分頁、齒輪到「我的」、打開後未讀數減少。

## 共用程式 talkcore（Kotlin Multiplatform；2026-11-29，Claude Android）
- 使用者選方案 2：Android、iOS 的邏輯不要重複寫。新增 Gradle 模組 `talkcore`（`org.jetbrains.kotlin.multiplatform` 2.2.10 ＋ AGP 的 `com.android.kotlin.multiplatform.library`；目標：android、jvm（只跑測試）、iosArm64、iosSimulatorArm64、iosX64 → XCFramework「TalkCore」，static）。依賴 kotlinx-serialization-json 1.9.0（api）、kotlinx-datetime 0.7.1。
- 搬進去的（Android 已改用，舊的 Android 版本刪了）：
  - `TalkModels.kt`：`TalkMember`、`TalkGroup`（`key` = base|id）、`TalkMsg`（`system`）、`TalkInvite`；`TalkProtocol`：group／groups／msg／msgs／invites／groupSeqs（解析主機回應）、saveMsgs／loadMsgs（手機上的聊天記錄，格式跟 Android 1.1.264 以前存的一樣，舊檔案讀得到）、merge（併新訊息、留住譯文與偵測語言）。
  - `LangRules.kt`：cleanDetected（und、xx-Latn 不算）、scriptGuess、latinOnly、sendLang。平台只負責呼叫自己的偵測器（Android ML Kit、iOS NaturalLanguage），結果交給 sendLang。
  - `TalkEcho.kt`：remember(text, now)、isEcho(text, now)、clear（20 秒、0.6、最少 4 字）。
  - `ChatFormat.kt`：`ChatFormat(text: TalkText, nickname: (base, id) -> String?)`：memberName、title（一對一＝對方）、sender、whoName、systemText、preview、clock、listTime(at, now)、newDay、dayLabel(at, now, weekday)；companion：unread、sorted、firstInRun。介面文字用 `TalkText { key, args -> … }`（key 是中文，各平台查自己的翻譯表）。
- 測試：`talkcore/src/commonTest`（11 項：回音、語言規則、解析與存檔（含 Android 舊存檔）、預覽、系統訊息、時間）。`tools/i18n_keys.py` 和 Android 的 I18nTest 也掃 talkcore 的 `text.t("…")`。
- Android：`app` 依賴 `project(":talkcore")`；`TalkGroups.kt` 用 import 別名（Group = TalkGroup…），解析、存檔、合併、語言規則都改呼叫 talkcore；UI 用 `chatFormat`（TalkGroupsUi.kt）。HTTP、ML Kit、翻譯、畫面還在 Android。模擬器驗過：聊天清單（預覽、系統訊息、未讀、排序）、聊天室、日期分隔都跟之前一樣。
- **iOS 要做（Mac 上）**：1) `./gradlew :talkcore:assembleTalkCoreXCFramework`（Mac 要有 JDK 17+；第一次會下載 Kotlin/Native）；2) 把 `talkcore/build/XCFrameworks/release/TalkCore.xcframework` 加進 Xcode（Dylan target，Embed: Do Not Embed，因為是 static）；最好加一個 Run Script build phase 先跑 Gradle 再編譯，免得框架過期；3) 刪掉 Swift 的重複實作，改用 TalkCore：TalkEcho.swift、TalkGroups.sendLang 的規則、群組／訊息的 JSON 解析與存檔、聊天清單的預覽／系統訊息／時間／日期分隔／未讀／排序。Swift 端類別名稱是 `TalkCoreTalkGroup` 之類（或用 `TalkCore.` 前綴）；`TalkText` 是 Kotlin fun interface，Swift 要實作 `t(key:args:)`（KotlinArray<NSString>）。
- **iOS 已改用（2026-11-29，Claude iOS）**：
  - 建置：Mac 要 JDK 17+（已裝 Homebrew `openjdk@21`）。`ios/Dylan.xcodeproj` 的 Dylan target 連 `../talkcore/build/XCFrameworks/release/TalkCore.xcframework`（static、不 embed），第一個 build phase「Build TalkCore」：talkcore/src、build.gradle.kts、libs.versions.toml 比框架新才跑 `gradlew :talkcore:assembleTalkCoreReleaseXCFramework`（約 40 秒），不然直接過。框架在 build/（不進 git），新 clone 第一次建置會自己產生。gradlew 在 git 裡設成可執行了。
  - Swift：`TalkGroups.Group/Msg/Member/Invite` = TalkCore 的 `TalkGroup/TalkMsg/TalkMember/TalkInvite`（typealias；`Identifiable` 擴充在 TalkGroups.swift 最後）；解析、存檔、合併用 `TalkProtocol.shared`；`TalkGroups.fmt` = `ChatFormat(text: AppTalkText(), nickname:)`（AppTalkText 查 App 的翻譯表）；`LangRules.shared`、`TalkEcho.shared`。Kotlin 的 Int → Int32、Long → Int64（at 是毫秒，`m.date` 換成 Date）、`Double?` → `KotlinDouble?`；`newDay` 在 Swift 叫 `doNewDay`。
  - 舊資料搬家：清單改存 UserDefaults `talk_groups_v2`（TalkCore 格式），聊天室的鍵從 `id@base` 改成 TalkCore 的 `base|id`，聊天記錄檔、已讀序號跟著搬（只做一次）。
- 下一步（之後）：把 HTTP（Ktor）和狀態（群組清單、訊息、未讀的 Flow）也搬進 talkcore，兩邊就只剩畫面。

## talkcore 第二步：聊天的狀態與網路也共用（ChatStore；2026-11-29，Claude Android）
- 使用者說「繼續」（程式碼不要重複寫）。`talkcore/ChatStore.kt`：群組與一對一聊天的全部邏輯（Android、iOS 共用）：
  - `ChatState`（groups、msgs、latest、read、invites；unread／totalUnread／lastMsg／dmWith／group）＝ `ChatStore.state`（StateFlow）。Swift 用 `watch { state in … }`（背景執行緒，畫面自己切主執行緒；回傳 Job，cancel 停止）。
  - load（已讀記號）、refresh（清單）、onPresence(base, 回應 JSON 字串)（邀請、最新序號、新聊天室就 refresh）、open(g)／close()（長輪詢 wait=25、打開＝已讀、舊訊息補翻譯／補語言）、sync()（沒打開的 wait=0 拉下來、不算已讀）、loadAllLocal()。
  - sendText（帶 LangRules.sendLang 的 lang）、sendSticker(emoji)、sendLocation、create、answer（回傳加入的群組）、openDm(base, friendId)、add、remove、rename、leave（刪手機記錄）、startCall（回傳 JSON 字串）。錯誤是 `ChatError`（訊息已是介面文字：沒有通話身分／主機還沒有群組功能／主機的 error／連線失敗（code））。
  - 別人的字：平台 detect → 沒有就 scriptGuess → 再沒有用訊息的 lang；先記 src，跟我的語言不同就平台 translate；我的字只記 src。
- 平台介面 `ChatPlatform`（用回呼，Swift 好實作）：bases、token、myId、myName、mySpeak、codeOf(lang)、http(method, url, body JSON 字串?, token, readMs, done(code, 回應字串)；連不上 done(-1, 說明))、readMsgs／writeMsgs／deleteMsgs(key)、readMarks／saveReadMark、detect(text, done)（結果先過 LangRules.cleanDetected）、translate(text, src, done)、log。
- 測試：`ChatStoreTest`（假平台＋假主機：清單、上線回報未讀、同步翻譯不算已讀、打開算已讀、存檔、送出帶語言、邀請接受、退出刪檔、主機錯誤訊息）。talkcore 共 15 項。
- Android：`TalkGroups.kt` 變成薄薄一層：`AndroidChat`（ChatPlatform：TalkStore 身分、RemoteTalk.http、files/talk_groups、talk_groups 偏好的 read:、ML Kit 偵測與翻譯＋TranslateFixes＋繁體）＋ 畫面用的 StateFlow（groups、msgs、latest、read、invites）＋ `chat`（正在看哪個聊天室，畫面的事）。原本的函式名稱都保留，畫面不用改。
- 模擬器＋假主機驗過：邀請卡 → 加入 → 聊天室、送出（主機收到 lang=en）、聊天清單（同步、翻好的預覽、未讀數）。（模擬器重開後要 `adb reverse tcp:8766 tcp:8766`，App 的主機位址是 127.0.0.1:8766。）
- **iOS 要做**：實作 `ChatPlatform`（URLSession、檔案、UserDefaults 已讀、NaturalLanguage＋Apple 翻譯），把 TalkGroups.swift 的狀態與網路換成 `ChatStore`（用 watch 更新 @Published），刪掉 Swift 的重複。
- **iOS 已改用（2026-11-29，Claude iOS）**：`TalkGroups`（@MainActor）持有 `ChatStore(p: IOSChat(), text: AppTalkText())`，`store.watch` 回呼切主執行緒更新 @Published（groups、msgs、invites、serverSeq）；原本的函式名稱保留（refresh、sync、onPresence(base:presence:)、open、close、sendText、sendSticker、sendLocation、create、answer、openDM、add、remove、rename、leave、call），畫面幾乎沒改。`IOSChat`：`http` 用 URLSession（X-Contact-Token、逾時 readMs+5 秒）、記錄檔 Documents/talk_groups/<hash(key)>.json、已讀 UserDefaults `talk_group_read:<key>`、清單 `talk_groups_v2`、detect＝NaturalLanguage→`LangRules.cleanDetected`、translate＝排進 `TalkGroups.toTranslate`，`GroupTranslateHost`（App 最外層只掛一個）用 `.translationTask` 翻好叫 done（模擬器直接 done(nil)）。talkcore 為 Swift 加：`@Throws`、`readGroups/writeGroups`（Android 不實作也行，預設不存）、refresh 時連不上的主機保留它的聊天室。
- Android 也實作了 `readGroups`／`writeGroups`（files/talk_groups/groups.json）：聊天室清單存在手機，沒網路也看得到。模擬器驗過：主機關掉、App 重開，聊天清單還在。

## 遠距對話：這一版改成「按住說話」＋音量條（2026-11-29，Claude Android）
- 使用者：對話功能常常呆住不反應 → 這一版先改成按住按鈕才說話、放開就停；一直開著的即時對話之後另外開版本。要有音量條看清楚收音。
- Android 通話畫面：中間的麥克風鈕改成 `PushToTalk`（按住：綠色「放開送出」；沒按：「按住說話」）。
  - 按下 `RemoteTalk.pttDown`：每次都開新的一段辨識（toggleMic → TalkAudio.Mic.start ＋ LiveCaptions.start(save = false)）。
  - 放開 `RemoteTalk.pttUp`：再聽 0.6 秒（最後一個字）→ LiveCaptions.stop()（還在說的那句變定稿 → 照原本流程剪原聲、送出、存進通話記錄）→ 0.5 秒後關麥克風。
  - LiveCaptions.start 多 `save` 參數：遠距對話不存成翻譯記錄（以前每開一次麥克風就多一筆翻譯記錄）。
  - 音量條：`TalkAudio.Mic.level`（0～1，-60 dBFS → 0、0 dBFS → 1，約每 50 毫秒）；按鈕上面一條，青（小聲）／綠（正常）／橘（太大聲）。
  - 狀態字：「正在聽…放開就送出」／「按住下面的按鈕說話」。
- 車機（Android Auto）還是點一下開、再點一下關（開車不能按住），沒改。
- iOS 要照做（按住說話、放開送出、音量條、不存翻譯記錄）。
- 模擬器驗過：按住時麥克風開（VOICE_COMMUNICATION、沒被靜音）、字變「放開送出」；放開後麥克風關掉、回到「按住說話」。**模擬器麥克風沒聲音，音量條會動、說的話有送出要在 Fold5 上驗。**
- **iOS 已做（2026-11-29）**：`RemoteTalk.pttDown/pttUp`（放開 0.6 秒後停；期間又按下就不停）、`otherTalking`（對方那句未定稿或 TalkPlayer 在播）、`PushToTalkKey`（DragGesture minimumDistance 0，按下震動）、`MicLevelBar`（TimelineView 每 0.05 秒讀 `LiveCaptions.micLevel`）；`LiveCaptions.saveSession` 在 `talkCall` 時不存翻譯記錄。模擬器：不開 voice processing、不用 .voiceChat（會卡死音訊服務讓 App 被終止）；麥克風 0 Hz／0 聲道先擋（不然 installTap 丟 NSException 閃退）。
- （同一天）使用者：這是對講機模式，命名改成對講用語。通話畫面：發話鍵「按住發話」／按著「放開結束」；狀態「按住按鈕發話」／「發話中…放開結束」／「對方發話中…」（對方那句還沒說完或正在播）；撥出「呼叫中…」；提示「對方接聽後就可以開始對講。」「對講模式：按住下面的按鈕發話，放開換對方；對方的話會翻成你的語言。」英文 Push to talk／Transmitting…，韓文 무전。iOS 照做。「對方發話中…」模擬器沒驗（要對方真的在講）。

## 對講機：一次按住發話＝一則訊息（2026-11-30，Claude Android）
- 使用者：對講機模式應該一次按鈕流程只送出一次。以前：辨識器在一次按住裡會分好幾段（停頓 0.7 秒、長句照標點切、辨識器自己分段），每段各自送出、各有原聲、對方各翻各唸、記錄各一行。
- 共用規則 talkcore `PttText`：join(段落)（中日韓字之間不加空格、其他加一格；空段不算）、joinTranslations（每段都翻好才接，不然 null）。測試 PttTextTest（talkcore 共 17 項）。
- Android `RemoteTalk`：`Press`（id、afterLine、startSample、lang）。按住中：這次之後辨識出的所有段落接成一句，畫面一個泡泡，對方那邊每 0.6 秒更新同一則（line = m<id>，所以對方也是一個泡泡、「對方發話中…」照樣有）；一般的逐句送出會跳過這些段落。放開：0.6 秒後停辨識 → 整句定稿送出一次（原聲從按下前 0.2 秒剪到放開，翻譯、朗讀、記錄各一次）→ 關麥克風。放開後 0.6 秒內又按下 → 接著同一則。送出中又按 → 新的一則（麥克風不關）。車機的點一下開關（一直開著的模式）不變，還是逐句。
- 測試用（debug）：`am start ... --es debug_feed_wav <路徑>` 把 WAV 餵進正在進行的辨識（餵的時候麥克風不餵）。
- 模擬器＋假主機驗過：Ana 接聽，按住 18 秒餵有停頓的中文 pause_zh.wav → 主機只有一則定稿（整段文字＋原聲）。
- iOS 要照做（同樣用 PttText.join）。

## 撥號、鈴聲、接通、掛斷的時間邏輯修正（2026-11-30，Claude Android＋主機）
- 使用者要「列出時間設定邏輯並檢討」，然後「Fix all」。原本的問題：鈴聲靠每 20 秒的上線回報（最多晚 20 秒才響、取消了還響 20 秒）；撥的人沒有逾時（回鈴音一直響）；拒接只刪自己的來電、撥的人不知道；一對一接聽的人先掛，撥的人自己留在通話裡；響 120 秒太久；撥的人沒有未接通的記錄；重撥要等 10 秒。
- 主機（talk.py、server.py；talk_test 28 項）：
  - `RING_SECONDS` 60、`CALL_GAP` 3、`PRESENCE_WAIT` 20。
  - presence 多 `wait`、`live`（App 知道正在響的房間）：沒變就等最多 20 秒，有新來電、來電取消、響到 60 秒就馬上回。舊 App（沒帶）照舊馬上回。
  - 房間結束有 `reason`（長輪詢回應多 `reason`）：declined（拒接）、hangup（對方掛斷）、cancel（撥的人在接通前取消）。
  - `/v1/talk/call` 開的房間是一對一（`one`、`ring_to`）：剩一個人就整通結束（hangup）。
  - `/v1/talk/dismiss` 多 `decline`：響著的時候拒接 → 一對一的通話結束（declined）。群組通話的拒接照舊只是不響。
- Android：
  - 上線回報：第一台主機帶 wait=20、live（readMs 30 秒）；來電有變就馬上再問，沒變照舊 20 秒一輪（主機有等的話等於一直在等）。
  - 撥出：60 秒沒人接 → leave("no_answer")，顯示「對方未接聽」。通話結束時顯示原因（State.note）：對方拒接／對方已掛斷／對方未接聽。
  - 拒接（來電畫面、車機）帶 decline=true。
  - 撥出沒接通（拒接、未接聽）：通話記錄（TalkStore.Talk 多 `outcome`）留一筆，「通話」分頁紅字「未接通／對方拒接」，點了回撥。
- 模擬器＋假主機驗過：拒接 → 撥的人看到「對方拒接」；Ana 接了又掛 → 「對方已掛斷」（不會留在通話裡）；不接 → 63 秒結束「對方未接聽」、Ana 那邊也不再響；通話分頁兩筆未接通；Ana 來電約 4 秒就響（含測試工具的延遲，以前最多 20 秒）。
- **主機要在 Mac 上重新部署才有這些**（舊主機：App 照舊 20 秒一輪、沒有 reason，撥的人還是有 60 秒逾時）。**iOS 要照做**：presence 帶 wait、live；撥出 60 秒逾時；顯示 reason；拒接帶 decline；未接通的記錄。
- **iOS 已做（2026-11-30，Claude iOS）**：一次按住一則（`RemoteTalk.Press`／`pttDown`／`pttUp`／`finishPress`／`pressUpdate`，`finishMine` 回傳 Task 讓剪原聲完才關 TalkClip）；presence `wait`／`live`（第一台主機、逾時 30 秒）、`ringTimeout` 60 秒 → `leave(reason: "no_answer")`、長輪詢 `ended`＋`reason` → `note`；`dismiss(_:decline:)`；`TalkStore.Talk.outcome` 與「通話」分頁 `failedRow`。

## 通話：音訊焦點＋通話模式整通保持（2026-11-30，Claude Android；Hermes 稽核報告的回應）
- 使用者請我讀 Hermes 的稽核報告（D:\AI_RUN\voiceAI\docs\audit_report.md）並回應。結論：採用兩個小修正；「用 WebRTC 重做回音消除、兩階段 VAD、時間緩衝」不採用（語音不是 WebRTC 音訊串流、對講機模式已大幅減少回音、TalkEcho 只是事後安全網）；「背景服務競爭條件」沒有證據；Telecom（自行管理的 ConnectionService）之後跟一直開著的即時對話版本一起做。
- `TalkAudio.Route`：
  - begin：要音訊焦點（AUDIOFOCUS_GAIN_TRANSIENT、USAGE_VOICE_COMMUNICATION）→ 別的 App 的音樂暫停。焦點被拿走（例如一般電話打進來）→ `focusLost`，停掉正在播的、排著的等還回來再播。
  - begin：一個無聲音軌（0.5 秒、MODE_STATIC 循環、通話聲道）整通電話都在播 → Android 不會在按鍵之間（沒錄音、沒播放）把通話模式改回一般，安靜後第一個聲音不用重新切模式（不會延遲或「啵」一聲）。
  - end：停無聲音軌、還焦點、回一般模式。
- 模擬器驗過：通話中 18 秒沒人說話還是 MODE_IN_COMMUNICATION，焦點在大D（GAIN_TRANSIENT、USAGE_VOICE_COMMUNICATION）；掛斷後 MODE_NORMAL、焦點還回、沒有音軌在播。**一般電話打進來時暫停要真機驗。**
- iOS：AVAudioSession 本來就是整通 active，不用改（打斷用 AVAudioSession.interruptionNotification，要的話另外做）。

## 遠距對話改走系統的通話架構（Telecom；2026-11-30，Claude Android）
- 使用者同意的順序：先改 Telecom（對講模式維持），之後再加「對講｜即時」切換。
- `TalkTelecom.kt`：自行管理的通話帳號（`CAPABILITY_SELF_MANAGED`，不會出現在撥號 App）＋ `TalkConnectionService` ＋ `TalkConnection` ＋ `TalkCallReceiver`（通知的拒接）。
  - 撥出：主機開好房（enter，calling != null）→ `placeCall`（dylan:<room>）→ DIALING；對方加入（handle 看到 2 人以上）→ ACTIVE。
  - 來電：上線回報看到新的來電、自己不在通話中 → `addNewIncomingCall` → RINGING；系統叫 `onShowIncomingCallUi` 時 App 不在前面 → 全螢幕 CallStyle 通知（接聽／拒接）。來電不響了（取消、響到時間）→ MISSED。
  - 接聽（通知、藍牙、系統）→ `MainActivity` ACTION_ANSWER → `RemoteTalk.answer`；拒接 → `RemoteTalk.dismiss(decline = true)`；從系統掛斷 → `RemoteTalk.leave()`。通話結束（endCall 的 reason）→ setDisconnected（declined → REJECTED、hangup → REMOTE、no_answer → MISSED、cancel → CANCELED、其他 LOCAL）。
  - 保留：一般電話打進來接了 → 系統叫 onHold → `RemoteTalk.setHeld(true)`（停收音、先不播），通話畫面「通話保留中（一般電話）・點這裡繼續」；按那條或按發話鍵 → `resume()` → setActive。系統不會自己恢復。
  - `TalkCallService` 前景服務類型改成 microphone｜phoneCall；manifest 加 `MANAGE_OWN_CALLS`、`FOREGROUND_SERVICE_PHONE_CALL`（一般權限）、ConnectionService（BIND_TELECOM_CONNECTION_SERVICE）、receiver。
- 模擬器驗過：撥出 DIALING → Ana 接 ACTIVE → Ana 掛 REMOTE、沒留下通話；App 在背景時來電 → 系統 RINGING ＋ CallStyle 通知 → 通知接聽 → App 打開通話、ACTIVE、通知消失；通知拒接 → 撥的人 reason=declined、不再響；`adb emu gsm call` 一般電話打進來並接聽 → 大D這通 ON_HOLD、畫面顯示保留條 → 一般電話掛掉、點「繼續」→ ACTIVE。
- **還沒驗（要真機）**：藍牙耳機／車上方向盤的接聽、掛斷鍵；鎖定畫面的全螢幕來電；App 完全關掉時（沒有推播，還是收不到）。
- 備註：Android 16 起標示自行管理的 ConnectionService 會改用 Jetpack `androidx.core:core-telecom`（CallsManager）；現在還能用，之後要搬。
- iOS 對應：CallKit（免費）；App 開著時讓通話出現在系統通話介面、保留／繼續；App 關著要 PushKit（要付費開發者計畫）先不做。
- **iOS 已做（2026-11-30，Claude iOS）**：`TalkCallKit`（CXProvider，includesCallsInRecents false、不支援視訊、一通）：`outgoing(room:name:)`（call 後）、`connected`（handle 看到 2 人；在 App 裡接的來電也補報成撥出並接通，系統才會保留／藍牙掛斷）、`syncIncoming`（presence 後；App 不在前面才 reportNewIncomingCall，避免跟 App 的來電畫面、鈴聲重複）、`ended(room:reason:)`（RemoteTalk.noteEnd 呼叫；自己掛的走 CXEndCallAction）、`resume`；delegate 的 answer → `RemoteTalk.answer`、end（響著）→ `dismiss(decline: true)`、end（通話中）→ `leave()`、held → `RemoteTalk.setHeld`、muted → 放開發話。音訊工作階段仍由 App 自己設（沒等 didActivate）；真機若有衝突再改。

## 即時翻譯：台語（經大D的主機）（2026-11-30，Claude Android＋主機）
- 使用者：翻譯的選項裡無法選台語 → 加，也要說明限制、顯示可用狀態。原因：即時翻譯只列手機語音辨識＋ML Kit 都支援的語言，兩個都沒有台語。
- 主機（server.py）：`POST /v1/asr`（配對過的裝置；body＝一句 WAV 16 kHz 單聲道、最多 30 秒；X-Lang: nan）→ {text, ms}。Breeze-ASR-26，**不排隊、不拿 GPU 鎖**（長錄音做很久時一句話不用等它），自己一把 QUICK_LOCK 一句一句來；簡轉台灣繁體。模型在換／沒準備好 → 503。`GET /v1/asr` → {langs:["nan"], ready}。`QUICK_LANGS` 之後可加客語。fake_host 有假辨識（依音檔大小回固定句子）。測試 admin_http_test 的 test_quick_taiwanese_recognition（admin_http 5 項、talk 28、jobs 通過）。**要在 Mac 重新部署才能用。**
- Android：
  - `HostTaigi.kt`：狀態（檢查中／可用／沒有配對大D的主機／連不到大D的主機／主機的台語模型還沒準備好）、`refresh`、`recognize`（POST /v1/asr）、`Segmenter`（依背景噪音自動調門檻；說話後安靜 0.7 秒＝一句；最長 15 秒；太短 < 0.4 秒不算；保留開口前 0.3 秒）、`Mic`（自己開麥克風，VOICE_RECOGNITION）。
  - `LiveCaptions`：說的語言是 nan-TW → 不用手機辨識器，自己收音切句（同時錄音時用錄音的聲音），每句先顯示「…」，主機回來換成文字再照中文翻成目標語言（翻成中文就直接顯示）。狀態列「台語經大D的主機辨識：每句說完約 2～5 秒才出現」，失敗顯示原因。
  - `TranslateLangs`：nan → 翻譯當中文；名稱「台語（經大D的主機）」、短名「台語」。
  - 選語言：`TranslateLangSheet(hostLangs = true)`（即時翻譯頁、翻譯設定）最上面一列「台語（經大D的主機）」＋可用狀態標籤（每次打開重新問主機）＋限制說明（每句約 2～5 秒；要連得到主機；只能說台語、不能翻成台語；遠距對話暫時不能用）。頁尾說明也改成「台語由大D的主機辨識」。
  - 遠距對話（對講機）：我說的語言是台語時先當國語（放開後要等主機，之後再做）。
- 模擬器＋假主機驗過：選語言列顯示「可用」；選了台語、餵 pause_zh.wav → 主機收到兩句、顯示並翻成英文；主機關掉 → 「連不到大D的主機」。**真的台語辨識要等 Mac 重新部署後在 Fold5 驗。**
- iOS 要照做（同一個 /v1/asr；限制說明、可用狀態一樣）。
- **iOS 已做（2026-11-30，Claude iOS）**：`HostTaigi.swift`（ObservableObject：status／refresh(force:)／recognize([Int16])／Segmenter（AVAudioConverter 轉 16 kHz Int16））；`LiveCaptions.hostSegmenter`（feed 時交給切句器）、`startHost`、`hostSentence`；`LangSheet(hostLangs: true)` 只有即時翻譯頁用；`RemoteTalk.mySource` 台語時回 zh-TW。debug：Documents/debug_caption.json 可用 {"file":"x.wav","source":"nan-TW","targetId":"en"}；模擬器（Mac mini 沒麥克風）台語模式麥克風打不開也照跑，好讓音檔餵進去。

## 遠距對話：「對講｜即時（測試版）」切換（2026-11-30，Claude Android）
- 使用者同意 Hermes 的建議做「即時對話模式」（先 Telecom、再這個）。
- 通話畫面音量條上面一個切換：對講（預設，按住發話）｜即時（測試版）。存在 wristai_settings `talk_input`（ptt／live）。換模式會先停掉正在收的。
- 即時：中間鈕「開始即時」點一下開始（一直聽，停頓就送出一句；原本的逐句流程＝車機用的那套），再點「停止」。狀態字：「即時對話中：直接說，停頓就送出」／「點下面的按鈕開始即時對話」／「對方發話中…」。
- 看門狗（以前會卡住）：每 3 秒看一次——辨識停了（不是保留中）、出錯、或我一直在說（10 秒內有音量）但 12 秒沒有新字 → 重開一次辨識（logcat「TalkLive」）；2 分鐘內重開 3 次 → 停掉、切回對講、顯示「即時對話不太穩定，已切回對講模式（按住發話）」。
- 模擬器＋假主機驗過：切到即時 → 開始 → 餵有停頓的 pause_zh.wav → 主機收到兩句（m1、m2，各有原聲）；停止後 8 秒麥克風關著、看門狗沒有重開；切回對講正常。**看門狗重開／切回對講要真機驗（模擬器做不出卡住）。**
- iOS 要照做。
- **iOS 已做（2026-11-30，Claude iOS）**：`RemoteTalk.liveMode`（talk_input）／`liveOn`／`setLiveMode`／`toggleLive`／`stopLive`／`liveNote`（切回對講的說明，狀態列最優先；這版的 talk.error 會被通話輪詢清掉所以另開欄位）；看門狗用 `LiveCaptions.lastVoice`（RMS > 0.02）與 sendMine 看到的最後一句變化時間。保留恢復時即時開著會重開麥克風。

## 來電推播：App 關掉也會響（2026-11-30，Claude Windows；Android＋主機＋iOS 程式）
使用者加入付費 Apple Developer Program 後做的。原本 App 開著（或還在背景跑）才收得到來電。
- **主機**（`local-ai/push.py`、`talk.py`、`server.py`）：
  - `POST /v1/talk/push`（X-Contact-Token；`{platform: apns|fcm, token, env: sandbox|prod}`；token 空＝取消）。每人最多 4 支；同一個 token 只屬於一個人；存在 talk_contacts.json。回 `enabled: {apns, fcm}` 看主機有沒有設定。
  - 有人打來（一對一、群組通話）→ `_ring_push`：對方的 App 不在前面才推。presence 帶 `fg: true`＝App 在前面長輪詢，這段時間（deadline＋5 秒、每次回後＋8 秒）不推；App 到背景送一次 `fg: false`。
  - 推播內容：`{t: ring, me, room, code, from, name, lang, at, gname}`（沒有通話內容）。APNs 回 410／BadDeviceToken、FCM 回 UNREGISTERED → 刪 token。
  - 不加 Python 套件：JWT 用 openssl 簽（ES256／RS256），APNs 用系統 curl `--http2`（設定檔放暫存、權限 600、用完就刪，JWT 不會出現在指令列），FCM 用 urllib。
  - 設定在 `~/dylan-local/push/`（setup.sh 建、chmod 700）：`apns.json`＝`{key_file, key_id, team_id, topic: "tw.dylan.wristai.voip"}`＋.p8 金鑰；`fcm.json`＝Firebase 服務帳號金鑰。**沒有設定＝不送**，其他照舊。
  - 測試：`talk_test.py` 29 項（新增推播登記／前景不推／群組也推／失效刪除／重開還在）、`push_test.py` 5 項（假金鑰驗 JWT 簽章、APNs／FCM 請求格式、失效判斷；不連 Apple／Google）。
- **Android**（`TalkPush.kt`、`TalkPushService`）：
  - FCM（`firebase-messaging`，沒用 google-services 外掛）：Firebase 設定放 repo 根目錄 `firebase.properties`（不進 git）：`fcm.appId`、`fcm.apiKey`、`fcm.projectId`、`fcm.senderId` → BuildConfig。沒有這個檔 → 不登記，跟以前一樣。
  - 收到 → `TalkPush.onRing`：用 `me` 找是哪台主機的身分 → 開始上線回報 → `TalkTelecom.incoming`（系統來電：Answer／Decline，鎖定畫面、藍牙）。對方取消／響到時間 → 上線回報 → `ringStopped`。
  - presence 帶 `fg = MainActivity.isVisible`；`onStop` → `RemoteTalk.reportBackground`。
  - debug 版測試用：`adb shell am broadcast -n com.example.wristai/.DebugPushReceiver -e me <我的id> -e room <房> -e code <碼> -e from <對方id> -e name Ana`（`app/src/debug/`，正式版沒有）。
  - **模擬器驗過**：App 到背景、`am kill` 掉 → Ana 打來＋模擬推播 → App 被叫醒、系統來電響（「Ana・遠距對話來電」Answer／Decline）；Ana 取消 → 響鈴結束。真的 FCM 要使用者建 Firebase 專案後才能驗。
- **iOS**（`TalkPushKit.swift`、`TalkCallKit.reportPushed`；**還沒在 Mac 建置過**）：
  - AppDelegate `didFinishLaunching` → `PKPushRegistry`（VoIP）；token（hex）→ 每台主機 `/v1/talk/push`（DEBUG＝sandbox、其他＝prod）。
  - 收到推播 → **同步**報給 CallKit（iOS 規定每則 VoIP 推播都要報一通）：同一通已在響 → 同 UUID；我在通話中／認不得 → 報了馬上結束。然後開始上線回報（取消、響到時間 → `syncIncoming` 結束那通）。
  - presence 帶 `fg`（applicationState == .active）；到背景 → `reportBackground()`（背景任務送 fg:false）。
  - `Config/Dylan.entitlements` 加 `aps-environment: development`（上架、TestFlight 時 Xcode 自動換 production）；`Phone-Info.plist` UIBackgroundModes 加 `voip`。
  - **Xcode 的簽章團隊要換成付費團隊**（專案現在是 PBG6YY45S2；個人免費團隊不能有 Push Notifications）。使用者在 Xcode 自己換。
  - **（2026-11-30 Claude Mac）不用換**：Membership 頁的 Team ID 就是 PBG6YY45S2（同一個團隊從免費升級），Xcode 重新整理後 isFreeProvisioningTeam = 0，描述檔重拿到 2027-11-30，內含 aps-environment: development。iOS 模擬器、實機都建置成功；主機已部署（bak26，push.py 在）。真的推播要等 APNs 金鑰（使用者做第 1 步）。
- **使用者要做的（帳號、金鑰都是使用者的，Claude 不碰）**：
  1. Apple Developer → Certificates, IDs & Profiles → Keys → 新增，勾 Apple Push Notifications service (APNs) → 下載 `AuthKey_XXXXXXXXXX.p8`（只能下載一次），記下 Key ID；Membership 頁看 Team ID。放到 Mac `~/dylan-local/push/`，寫 `apns.json`。
  2. Xcode：Dylan target → Signing & Capabilities → Team 選付費團隊（Push Notifications 會照 entitlements 自動加）。
  3. Firebase 主控台（免費 Spark 方案）建專案 → 加 Android App（套件名稱 `com.example.wristai`）→ 從 google-services.json 抄 appId（mobilesdk_app_id）、apiKey（current_key）、projectId、senderId（project_number）到 Windows repo 根目錄的 `firebase.properties`；專案設定 → 服務帳號 → 產生新的私密金鑰 → 存到 Mac `~/dylan-local/push/fcm.json`。
- 還沒做：Android 推播被叫醒時 Android 14+ 的全螢幕來電權限（USE_FULL_SCREEN_INTENT）檢查；手錶。

### 來電推播：設定完成、可以用了（2026-11-30）
**現況：iOS、Android 的來電推播都已啟用。** 主機 `push.py` 狀態 apns ✓、fcm ✓。
- iOS：iPad 真機驗過（App 在前面、App 關掉都會響）。
- Android：Fold5 1.1.325 打開後 token 已登記到主機（兩個位址都 200）；**真的有人打來、App 關掉時響不響還要驗**（從 iPad 打給 Fold5）。

**怎麼設定的（之後換主機、換手機、重建時照這個做）**：
- **iOS（APNs）**：
  - Apple Developer → Keys → 新金鑰，只勾 Apple Push Notifications service；Environment＝Sandbox & Production；Team Scoped。Key ID `U989NDBS28`，Team `PBG6YY45S2`（付費團隊就是原本的免費團隊升級，Xcode 不用換團隊）。
  - `.p8` 放 Mac `~/dylan-local/push/`；`apns.json`＝`{key_file, key_id, team_id, topic: "tw.dylan.wristai.voip"}`（權限 600）。
  - Xcode 直接裝的 App 走 sandbox，TestFlight／App Store 走 prod（App 登記 token 時會帶 env，主機照它選 Apple 的伺服器）。
- **Android（FCM）**：
  - Firebase 專案 **dylan-talk**（使用者帳號，組織 mos886-org，免費 Spark 方案；Gemini、Google Analytics 都關）→ Android App `com.example.wristai`（暱稱 Dylan Android）。
  - App 端：Windows repo 根目錄 `firebase.properties`（**不進 git**）：`fcm.appId`（Firebase 專案設定的應用程式 ID）、`fcm.projectId=dylan-talk`、`fcm.senderId`（專案編號）、`fcm.apiKey`（Google Cloud 主控台 → API 和服務 → 憑證 →「Android key (auto created by Firebase)」→ 顯示金鑰）。沒有這個檔建出來的 App 不會登記推播。**在別台電腦建 Android 要先放這個檔**（找 Windows 那份，或照上面從主控台抄）。
  - 主機端：`~/dylan-local/push/fcm.json`＝服務帳號 firebase-adminsdk 的金鑰（權限 600）。組織政策預設禁止服務帳戶建金鑰（`iam.disableServiceAccountKeyCreation`、`iam.managed.…`），這次是 Mac 用 gcloud（使用者登入）建的。
- **金鑰都不在 repo、不貼對話**：`.p8`、`fcm.json` 只在 Mac 的 `~/dylan-local/push/`；`firebase.properties` 只在 Windows。
- **檢查**：主機 log 有 `push: apns/sandbox ring <room> → ok`、`push: fcm/prod ring … → ok`；回 `gone` 表示 token 失效、主機自動刪掉（App 下次打開會重新登記）。App 開在前面時主機不推（直接從上線回報響）。

## 聊天照片：直連不通改走加密中繼（2026-12-06，Claude Windows；分支 fix/direct-photo，Windows 基線）
**為什麼：** 實機記錄（direct_log）顯示同一個 Wi-Fi 下 ICE 0.5 秒就連上，但 iPad 和 Fold5 連的是**不同 Wi-Fi**，兩邊互相連不到、路由器也不支援繞回（hairpin），每次都 checking → failed。朋友之間本來多半在不同網路，所以只靠直連一定常失敗。使用者決定：照片連不上就加密後經主機轉送（A）；視訊用家裡 Mac 上的 TURN 中繼（B，Mac 負責）。

**加密格式 DP1**（參考實作與測試：`local-ai/dp1.py`、`dp1_test.py`；Android `PhotoSeal.kt`＋`PhotoSealTest.kt` 跟 Python 的核對資料**位元組完全一樣**）：
- 每個 App 安裝一把 **P-256 裝置金鑰**；公鑰（未壓縮 65 位元組，base64）`POST /v1/talk/key {pk}` 登記到每台主機（上線回報開始時）。私鑰不離開手機（Android：PKCS8 用 Keystore AES-GCM 包起來存 prefs）。
- 發件：一次性 P-256 金鑰 eph → shared = ECDH x 座標（32B）→ key = HKDF-SHA256(ikm=shared, salt=eph 公鑰(65)‖收件公鑰(65), info="dylan-photo-v1|"+照片 id, 32B) → AES-256-GCM（nonce 12B 隨機，aad=照片 id ASCII）。
- 密文＝`"DP1 "`(4) ‖ eph 公鑰(65) ‖ nonce(12) ‖ 密文‖tag(16)。
- 核對資料：recipient 私鑰 d、eph 私鑰、nonce、photo id、明文、預期密文都在 `dp1.py` 的 `VECTOR`（`python local-ai/dp1.py` 印出公鑰與密文 hex）。**iOS（CryptoKit P256.KeyAgreement＋SharedSecret.hkdfDerivedSymmetricKey(using: SHA256, salt:, sharedInfo:, outputByteCount: 32)＋AES.GCM）要能打開這段密文，並用同樣 eph／nonce 算出一模一樣的密文。**

**主機**（talk.py／server.py；talk_test 38、dp1_test 通過）：
- `POST /v1/talk/key {pk}`；`GET /v1/talk/groups/<gid>/keys` → `{keys: {成員: pk}}`（不含自己）。
- `POST /v1/talk/groups/<gid>/relay`：原始位元組（必須以 DP1 開頭，最大 1.6 MB），標頭 `X-To`、`X-Photo` → 存 `talk_relay/`（權限 600），推播收件人 `{t: photo_relay, me, gid, photo, from}`（跟 photo_wake 同一批 token）。每個寄件人最多 40 筆待取。
- 收件人：直連信令 `GET …/direct` 回 `relay_photos: [{from, photo, size}]`；`GET …/relay?from=&photo=` 取密文；`POST …/relay-ack {from, photo}` → 主機刪檔，寄件人下次 `GET …/direct` 收到 `relay_acks: [{to, photo}]`（只回一次）。沒人取 48 小時後刪。主機重開還在（檔名就是索引）。
- 主機從頭到尾**拿不到私鑰、解不開照片**。

**App（Android）**：
- 照片待傳時直連 `RELAY_AFTER_MS`＝10 秒還沒開 → 取收件人公鑰（快取 60 秒）→ 加密 → relay put；收件人沒公鑰（舊版）就不走中繼。
- 收件：`relay_photos` 裡的照片，若允許接收（自動接收，或手動模式按了下載）→ 取、解、檢查是 JPEG 且尺寸合理 → 存（跟直連同一個 `storeReceived`）→ relay-ack。寄件人收到 `relay_acks` 當作已送達（跟直連 ack 同一個 `markDelivered`）。
- FCM `photo_relay` 跟 `photo_wake` 一樣：顯示照片通知，自動接收時叫醒 `IncomingPhotoWorker` 去取。
- 診斷記錄新增：`relay put <id> <bytes> -> <code>`、`relay skipped <id>: peer has no device key`、`relay photo complete <id> <bytes>`、`relay open failed`、`relay get <id> -> <code>`。
- **模擬器＋假主機驗過兩個方向**（`scratchpad/relay_peer.py` 當另一支手機，有自己的裝置金鑰）：對方加密送來 → 模擬器約 1.5 秒取到、解開、存、ack；模擬器送出 → 10 秒連不上 → 加密上傳 → 對方解開是正確的 JPEG → 模擬器顯示「完整照片已送達：Ana」。
- 同一個分支還有：診斷記錄 direct_log（跟 iOS 同格式）、聊天直連不開麥克風（按視訊才開）、有照片在傳時背景先留 60 秒、信令 POST 失敗重送一次、acceptsOffer 舊連線 10 秒沒連上讓給新 offer（talkcore）、MAX_BUNDLE。

**iOS 要照做**（Mac）：裝置金鑰（Keychain 存私鑰）、登記 `/v1/talk/key`、DP1 加解密（先通過上面的核對資料）、10 秒 fallback、`relay_photos`／`relay_acks` 處理、APNs `photo_relay`。介面不用改（沿用照片列的狀態文字）。
**視訊／直連的中繼（TURN）**：大D的主機對外只有固定 IP、沒有網域和憑證，UDP 3478 已給 STUN。2026-12-07 使用者選「先用 IP 架一般中繼」：coturn 開 **UDP／TCP 3479**、`use-auth-secret`（主機環境變數 `DYLAN_CHAT_TURN_URL=turn:<IP>:3479`、`DYLAN_CHAT_TURN_SECRET`，不進 repo）。talkcore `DirectChatConnection.relayFromPoll` 與主機 `group_direct_poll` 現在接受 `turn:` 和 `turns:`（`?transport=udp|tcp` 可選）。內容仍是 DTLS-SRTP／DTLS 端對端加密，中繼看不到。之後有網域再換 `turns:` 5349，App 不用改。iOS 要重建 TalkCore 框架。
**還沒做：** 正式主機部署（要先問使用者）；coturn 安裝與路由器轉發（Mac 架、使用者開連接埠）；手機實機驗證。

## 視訊中繼 TURN（coturn，Mac mini；2026-12-07，Claude Mac；分支 claude/mac-turn）
**為什麼：** 朋友多半在不同網路，直連常連不上（見上一節）。使用者選「沒有網域的一般中繼」：主機對外只有固定 IP＋http、沒有網域和憑證，所以用 `turn:`（UDP／TCP），不用 `turns:`。影音本身是 WebRTC 端對端加密（DTLS-SRTP），中繼看不到內容。talkcore `relayFromPoll` 與主機 `group_direct_poll` 已在 fix/direct-photo@2e22a50 改成也接受 `turn:`。

**裝在哪：**
- coturn 4.19.2（Homebrew）。設定 `~/dylan-local/turn/turnserver.conf`、密鑰 `~/dylan-local/turn/secret`（都 600，不進 repo）。樣板與安裝腳本：`local-ai/turn/turnserver.conf.example`、`local-ai/turn/setup_turn.sh`（可重跑，密鑰沿用）。
- launchd `com.dylan.turn`（`~/Library/LaunchAgents/com.dylan.turn.plist`，開機自動、掛了自動重開）。log：`~/dylan-local/turn/turn.log`（simple-log）。
- 埠：TCP／UDP 3479（3478 已被主機自己的 STUN 用）、relay UDP 49160–49200。沒有 TLS 埠、沒有管理介面（4.19 預設不開 CLI）。
- 登入：`use-auth-secret`，帳號＝`<到期時間>:<聯絡人 id>`、密碼＝HMAC-SHA1(密鑰, 帳號) 的 base64，由主機發（talk.py，約 10～20 分鐘有效）。
- 限制：每個帳號 12 個 allocation、全部 60 個（原本 4／40 太緊：一次測試就會 486）、每條 3 Mbps、總共 40 MB/s；不轉 TCP（no-tcp-relay）。
- 不轉到內網：`denied-peer-ip` 擋 0/8、10/8、100.64/10、127/8、169.254/16、172.16/12、192.0.0/24、192.168/16、198.18/15、224/3、::1、fc00::/7、fe80::/10。
  - 已知：coturn 會讓「轉到 Mac 自己的區網位址」通過（內建行為，拿掉 allowed-peer-ip 也一樣），所以拿到中繼帳號的人可以送 UDP 到這台 Mac 自己的服務（主機 STUN、mDNS、RustDesk 等）。帳號只發給已登入的聯絡人，風險低；要完全擋需要 macOS pf 防火牆規則（系統設定，由使用者決定）。

**驗證過（2026-12-07，本機隔離）：** turnutils_uclient 用主機同樣的方式算帳號密碼：轉到公網位址 UDP／TCP 成功；兩個用戶都走中繼互傳 20/20、0 遺失；轉到路由器、Ubuntu、10.x 都被拒（403）；過期帳號、錯的密鑰被拒；另開隔離實例實際轉送資料 40/40。**還沒驗：** 從外面網路連進來（要先設路由器）、手機實測。

**使用者要做（路由器，我們不能動）：** 轉發到 Mac mini 的區網 IP：**UDP 3479、TCP 3479、UDP 49160–49200**。

**主機切換（要使用者當下同意才做）：** 在 `com.dylan.localai` 的 launchd 環境變數加 `DYLAN_CHAT_TURN_URL=turn:<對外固定 IP>:3479`、`DYLAN_CHAT_TURN_SECRET=<~/dylan-local/turn/secret 的內容>`，並部署含 relay 程式的主機（fix/direct-photo）。IP 和密鑰只放在本機 plist（權限 600），不進 repo、不印出來。

**2026-12-07 第一次跨網實測（Fold5 4G ↔ iPad Wi-Fi，主機 6994b52）後的修正**（Claude Windows）
- 中繼從沒用到：兩平台只在主機網址是 https 才帶 `?relay=1`，正式主機是 http → 沒拿到 TURN 帳密。改成 http 也要（聯絡人 token 本來就走同一條連線，帳密短效有配額）。
- 照片：通道開著但分段一直湊不齊、沒 ack → 原本只在「通道沒開」才走中繼。新增：對方已要（ready）但 25 秒沒 ack，就同時走加密中繼（直連照樣重試，先到的算；收件端用照片 id 去重）。Android `STUCK_RELAY_MS`、iOS `stuckRelay`。
- Android 診斷補：收到分段被丟的原因（不允許／聊天照片滿 100 張／格式）、最後一段到了還缺幾段、視訊 join／leave 收到、對方影像軌到了沒。
- 還在查：Fold5 看不到 iPad 影像（iPad 看得到雙方）；分段湊不齊的根因。要 Fold5 的 direct_log。
- **第二次實測（04:10，這次是側載版）**：照片 1（Fold5→iPad，直連不通）**10 秒後走加密中繼送達** ✅。照片 2（iPad→Fold5）Fold5 一直「photo decode failed」：iOS 傳的照片長邊最大 1200，Android 收件只接受 768（FoodPhotos.LONG_EDGE）→ 改成 talkcore `DirectChatPacket.MAX_RECEIVED_EDGE = 2048`。照片 3（Fold5→iPad，IPv6 直連開著）Fold5 送 14/14 分段多次，iPad 沒 ack → 待看 iPad log；新版 25 秒沒 ack 會改走中繼。
- **照片 3 的根因**（Mac 從 iPad log 找到）：Android 用 org.json 送／收直連封包，"/" 會變成 "\/"；滿的分段（12000 字 base64）跳脫後常超過 talkcore `decode` 的外層長度上限（MAX_BASE64+256）→ 靜靜丟掉，約六成的分段收不到，重送也是同樣的位元組 → 照片永遠湊不齊。Android 收件也會把收到的 JSONObject 再 toString 一次，所以 iOS→Android 也中。修正：talkcore `decode` 外層放寬到 2×MAX_BASE64+512（解析後 "d" 仍限 MAX_BASE64），加測試；Android 送出改用 `TalkP2P.sendPacketText(packet.encode())` 不經 org.json。iOS 程式不用改，要重建 TalkCore。
- 聊天照片顯示（使用者 2026-12-07）：對話裡放縮圖、點了看全圖。Android 本來就是（泡泡高度 72–190dp）；iOS 原本撐滿寬度、不限高度，iPad 上看起來像全圖 → `ChatDirectTimeline` 改成高度 72–190。
- **第三次實測後的介面修正**（使用者 2026-12-07，Android 先做，iOS 照做）：
  - 點聊天照片：改成**全螢幕黑底**、照片照比例放到最大，底部按鈕（完成／存到相簿；草稿是取消／送出）。原本是對話框，而且用 inSampleSize=4 解碼，很小。
  - 視訊畫面：改成**全螢幕**；對方的影像照比例佔滿（三人時上下各半），名字在左上；自己的小畫面在右上角 108×144、填滿裁切、疊在上面；「離開視訊」在下方。原本是對話框裡兩個固定高度的框。
  - **一對一視訊：對方離開，我也自動結束**（收到 video_leave 且聊天只有一位對方）。三人時照舊留著。
- **聊天位置改用地圖縮圖**（使用者 2026-12-07）：位置泡泡上方放 130dp 高的地圖縮圖（以位置為中心、紅點），點了開地圖 App（原本的「查看地圖」按鈕拿掉）；下面照舊顯示時間、分享狀態。Android 用 OpenStreetMap 公開圖塊（zoom 16，拼 2×2 後裁切，圖塊存 cacheDir/osm_tiles 30 天，帶 User-Agent，右下標「© OpenStreetMap」）；`ui/ChatMapThumbnail.kt`。**iOS 照做：用 MKMapSnapshotter**（Apple 免費），同樣大小、紅點、點了開 Apple 地圖。隱私：地圖服務只知道看了哪一帶的圖，看不到聊天內容。新字串「地圖」。
- 聊天照片／位置泡泡寬度（使用者 2026-12-07）：泡泡只佔自己那一邊、最寬 245（Android 原本就是 `widthIn(max = 245.dp)`）；iOS 原本照片、地圖會撐滿，iPad 上看不出是誰送的 → `ChatDirectTimeline` 內容限寬 229＋padding 8。
- **視訊邀請放進對話＋通知；視訊版面可切換**（使用者 2026-12-07，Android 先做）：
  - 主機：`POST …/msg` 新增 `kind: "video"`（沒有內容），跟一般訊息一樣推播，payload 多帶 `"k": "video"`；APNs 用 `loc-key: DYLAN_CHAT_VIDEO_INVITE`（**iOS 要在 Localizable 加這個 key**：「{名字}邀請你視訊」或「有人邀請你視訊」）。talk_test 有測。
  - talkcore：`TalkMsg.system` 不含 video；`ChatFormat.preview` → 「[視訊邀請]」；`ChatStore.sendVideoInvite(g)`。
  - Android：我**先開**視訊（不是加入別人的）→ 送一則 video；對話裡顯示卡片「{0} 邀請視訊」，對方 2 分鐘內有「加入視訊」按鈕（走跟視訊按鈕一樣的權限＋加入流程）；推播 k=video 時通知文字「有人邀請你視訊」。
  - 視訊畫面底部：「上下框／大小框」切換、「對調」、「離開視訊」。大小框＝一個佔滿（照比例）、另一個右上 108×144；上下框＝每人一格（填滿裁切）；對調＝自己變大的／自己換到最上面。等待對方時自己的畫面佔滿。
  - 舊版 App 收到 video 會顯示空白泡泡（只影響還沒更新的）。**要部署主機**（talk.py、push.py）。

## 邀請新朋友加入大D（2026-12-07，Claude Windows，分支 feature/invite-links）
使用者：新使用者不要每次都到 Mac 掃 QR；每個人都能邀請。
- **主機**：`POST /v1/talk/invite`（要 `X-Contact-Token`）→ `{"code","expires","url","link"}`，不快取。邀請碼 12 字（`token_urlsafe(9)`，跟一鍵配對連結同格式）、一次性、24 小時；config.json 只存雜湊（`invites`），每人最多 10 個有效碼（多了作廢最舊的）。`link` = `<public_url>/join#c=<碼>`。
- `GET /join`：公開、不用登入、沒有秘密的頁面。碼在 `#` 後面不會送到主機也不進記錄；頁面用 JS 組按鈕：Android「開啟大D」= `intent://pair?url=…&code=…#Intent;scheme=dylan-play;package=tw.dylan.wristai;S.browser_fallback_url=<Play 連結>;end`（沒裝會去商店），iPhone／iPad「開啟大D」= `dylan://pair?url=…&code=…`，另有下載按鈕。商店／TestFlight 公開連結放 config.json 的 `store_links`（`{"play": …, "ios": …}`），**不寫進 repo**。
- `/v1/pair` 收到不是 QR 碼的 code 會試邀請碼：裝置記 `invited_by`（邀請人的通話身分 id），回應 `via=invite`。這台裝置第一次 `/v1/talk/register` 建新身分時，主機直接讓兩人成為好友（不用再接受）。已有身分再註冊不會重加。
- **Android**：加好友視窗多一行說明＋「邀請新朋友加入大D」→ `TalkFriends.invite()` → 分享選單傳「一起來用大D：…
<link>」。Play 版收到 `dylan-play://pair` 走原本的一鍵配對（只收編入的 HTTPS 主機、已配對就不動）。
- **iOS 要照做**：加好友畫面同樣的按鈕與分享文字（strings.json 已有英韓）；`dylan://pair?url=&code=` 原本的配對流程就能用邀請碼，確認 TestFlight 新裝的 App 點了會配對、之後註冊通話身分。
- 測試：talk_test `test_invite_code_pairs_once_and_befriends_inviter`、admin_http_test `test_invite_link_pairs_new_device_and_befriends_inviter`（邀請→/join→配對一次→註冊→已是好友）。
- 還要：部署主機、在 config.json 填 `store_links`；Play 測試人員開放加入（Google 群組）、TestFlight 外部測試公開連結。

## 圓弧選單加文字、單一弧（2026-12-07，Claude Windows，分支 feature/arc-labels）
使用者轉述抱怨：「不知該按哪個」。原因：純圖示、兩圈交錯；主鈕在首頁是房子、弧上「今天」也是房子；「上一層」用的是旋轉箭頭圖示。
- 所有泡泡排在**同一條弧**（半徑 200dp，從正上方排到正側邊，等角度）。首頁層 6 顆：今天、錄音、飲食、翻譯、對話、設定；功能層：各子分頁，最後「上一層」「回首頁」（靠側邊、拇指最好按）。
- 每顆泡泡**外側（往畫面中間）有文字**膠囊（labelLarge），所在頁那顆用主色。點文字等於點泡泡；文字對無障礙隱藏（泡泡本身已有說明）。
- 主鈕：收著＝所在頁圖示＋小字「選單」；打開＝✕。
- 上一層改用 ← 箭頭（AutoMirrored ArrowBack）。
- 拖曳選取、換左右角、第一次提示圈都照舊。Fold5 外螢幕（約 344dp 寬）最遠的文字約距邊 330dp，放得下。
- **iOS 要照做**（RadialNavigation.swift）：同樣的單一弧、文字、✕、「選單」字、← 上一層。新字只有「選單」（strings.json 已有英韓）。

## 聊天加強：回覆、表情回應、已讀、語音訊息、搜尋、照片牆、AI 重點、置頂／靜音（2026-12-07，Claude Windows，分支 feature/chat-plus）
使用者：「你參考 line 與 kakao 的界面，我要比他們好用」→「我相信你，一次做三批吧」。
- **主機**（talk.py／server.py，要部署）：
  - text／sticker／voice 可帶 `re`（被回覆那則的 seq，不存在就忽略）。
  - 新 `kind: "voice"`：`text`＝聽寫的字、`lang`、`dur`（1～300 秒）。不傳聲音檔，對方看字＋翻譯，可按「唸出來」。
  - `POST /v1/talk/groups/<gid>/react {seq, emoji}`：emoji 只收 👍 ❤️ 😂 😮 😢 🙏，空字串＝取消；存在群組的 `reacts` `{"seq": {成員id: emoji}}`。
  - `POST …/read {seq}`：我看到第幾則，只會往前、最多到 g.seq；存在 `reads` `{成員id: seq}`。
  - react／read **不是訊息**：不加 seq、不算未讀、不推播；但會叫醒等待中的長輪詢（group_ver）。群組 JSON 多 `reads`、`reacts`。
  - 測試：`test_chat_replies_voice_reactions_and_reads`、`test_group_poll_wakes_on_reaction`。
- **talkcore**：`TalkGroup.reads／reacts`、`TalkMsg.re／dur`（存檔也有）；`ChatFormat.reactions／myReaction／readCount／search／transcript／REACTIONS`、`readLabel`（一對一「已讀」、群組「{0} 人已讀」）、`quote`（「原訊息已不在」）、`duration`（0:07）、voice 預覽「[語音] …」；`ChatStore.react()`、打開聊天室與每次長輪詢回來時 POST read（同一則不重送）、`sendQueued(..., re, dur)`；voice 跟 text 一樣翻譯。
- **Android 畫面**（`ui/ChatPlusUi.kt`、`ui/TalkGroupsUi.kt`）：
  - 長按訊息 → 選單：上排 6 個表情、回覆、複製、唸出來、收回（自己的）、刪除。
  - 泡泡下方表情膠囊（emoji＋人數，我按過的有框；點了切換）。
  - 回覆：輸入框上方「回覆 名字：內容」＋✕；送出的泡泡上方有引用框，點引用跳到原訊息。
  - 自己最後一則旁邊顯示「已讀」／「N 人已讀」（時間上方）。
  - 輸入列：＋（照片、位置）、輸入框、☺ 貼圖、右邊有字＝送出、沒字＝麥克風（語音訊息：系統語音辨識、即時顯示、說完按送出；台語／客語用國語辨識）。
  - 語音泡泡：🎤 語音 0:07 ▶ 唸出來＋文字＋翻譯。
  - 標題列 🔍 搜尋：搜原文與翻譯，↑↓ 跳、目前那則有黃框、顯示 1/3。
  - ⋮ 選單（一對一也有）：「照片與位置」（照片格子＋位置清單，點了看大圖／開地圖）、「AI 整理重點」（最後 150 則用大D的主機 `/v1/chat/completions`，沒連主機就用設定的 AI；用介面語言回）。
  - 聊天清單：長按 → 置頂／取消置頂、關閉通知／開啟通知；置頂排最上面有 📌、靜音有 🔕、未讀數變灰、不跳通知（照片邀請照跳）。存在手機（prefs `chat_list_prefs`），不上主機。
- 模擬器驗過（假主機＋Ana 帳號）：清單置頂／靜音、語音預覽翻譯、回覆引用、語音泡泡、長按選單、❤️ 送到主機、對方 👍 與「已讀」出現、搜尋跳轉、照片牆。AI 整理在 Windows 假主機沒有 mlx_lm 會顯示錯誤（真主機有）。
- **iOS 要照做**：同樣的主機 API、talkcore 已共用（重建框架）；畫面照上面清單做，字串都已在 strings.json（en、ko）。
- 舊版 App 收到 voice 會當文字顯示（有 text），收到 re 不顯示引用；不會壞。
- **聊天室版面整理（同一分支，使用者「依照你認為的優解做」）**：
  - **共用排版規則** `ChatFormat.layout(List<RowSpot>) → List<RowLayout(first, showTime)>`（talkcore，有測試）：一串的第一則（同一人 3 分鐘內）才有頭貼、群組名字、泡泡尖角；同一人同一分鐘連續的只在最後一則顯示時間，已讀跟著時間顯示；系統訊息自己一列、前後斷開。照片、位置也算一列（from＝sender，自己的用 me）。**iOS 的 ChatDirectTimeline 要改用這個**，不要自己判斷。
  - Android 拆檔：`ui/ChatMessageRow.kt` ＝ `ChatTokens`（泡泡最寬 260、照片 230、頭貼 36、圓角 18／尖角 4、串內間距 2、新串 8、照片圓角 14、聊天室底色不透明度 0.94）、`MessageRow`（左右對齊、頭貼名字、時間＋已讀貼泡泡底邊、下面放表情膠囊／傳送狀態）、`MessageContent`（依種類畫）、`SystemLine`、`bubbleShape`。原本的 `GroupMsgRow` 拿掉。
  - 畫面修正：聊天室底色蓋住首頁裝飾背景（台灣點陣、梅花）；**拿掉每則旁邊的 ⋮**，長按是唯一操作入口（文字、已收回的也能長按刪除；照片長按開刪除／收回）；時間緊貼泡泡；照片沒有外框，固定寬 230、照原比例（0.66～1.8 之外裁切）、圓角；「完整照片已送達」只在還有人沒收到時顯示；傳送中／失敗顯示在時間的位置，重傳／取消在泡泡下面。
  - iOS 照做：同樣的尺寸、時間位置、不放 ⋮、照片無框。

## 聊天加強 QA 補驗（2026-12-07，Codex Windows）
- 傳送暫時無法連線時，Android 顯示失敗及重傳／取消操作。App 程序存活期間以原 client ID 延遲 3、6、12、24 秒自動重試。等待時可以取消，不重試主機拒絕的請求。超過自動重試次數可手動重傳。iOS 建議沿用此退避和去重語意。
- TalkCore 只對已合併到本機的訊息送已讀。較早的請求失敗時只清自己的序號，避免清掉另一個較新的送達快取。
- Android 模擬器接既有假主機，暫時切斷並恢復通道，看到韓文失敗狀態、恢復後自動送達且只有一個泡泡。取消另一則失敗訊息後泡泡消失。三位成員的已讀、不同表情與回覆所引用的訊息被收回已由 Python 測試確認。
- 另待補三人畫面互動、手動重傳、各媒體收回／刪除完整矩陣，以及韓文語音錄製、照片與位置內容頁、AI 結果畫面。
# WristAI 交接文件

- Mac 整合照片分段回覆與 TURN 時，直連 GET 同時保留 photo_status 與依請求回傳的短效 relay，使用既有 no-store 支援。隔離測試均通過，正式主機未更新。

- Mac 將 65f2a54 的 TURN 路由套到現行 Mac 主機副本時，必須一併套入 139c09f 的 Handler._json no_store 支援。只套 TURN 路由會讓直連 GET 回 HTTP 400。隔離 HTTPS 回歸同時確認原呼叫、兩個成員可取不快取的短效憑證，以及非成員拒絕。
- 主機 `POST /v1/talk/groups/<gid>/photo-status` 回報縮圖和接收選擇；完整照片仍以收件端寫入後的 ACK 為準。iOS 僅通知擴充顯示縮圖時尚未回報，主 App 取得照片邀請後才回報縮圖。自動接收維持預設開啟。

- 照片分兩階段：共用 photo_offer（含最多 2,400 字元的低解析縮圖）、photo_ready（收件裝置允許完整圖）、photo_fetch（點通知後要求喚醒的已授權對端）、既有 photo/ACK。自動收完整照片預設開啟。兩種模式的照片邀請都發可見通知；開啟時背景授權、完整圖可到收件端，關閉時完整圖留在發件端，點通知只開縮圖；明確點下載才允許指定聊天室／發件人／照片。可稍後、拒絕，下載中可取消。發件端收到 ready 前不送完整圖；通知不代表已取得檔案。主機只暫留邀請識別資料最多 24 小時，不存縮圖或完整圖；縮圖由 APNs/FCM 與 WebRTC 傳遞。發件端需可執行或能被系統喚醒；舊端沒有 ready，須與新版一起測。本次不安裝、不上傳商店。

- 照片直連候選版：Fold5 記錄 ICE 曾 CHECKING、FAILED、CLOSED。iOS 已在獨立分支套用 Android c7c5052 共用 `DirectChatConnection` 規則。iOS SDK 背景執行預算仍由系統控制。Mac 需重建 TalkCore.xcframework 並使用獨立 DerivedData 建置。實機以同功能版 1.1.409 先同 Wi‑Fi 再測 Wi‑Fi／4G，兩端記錄 ICE 狀態與照片 ACK。

- iOS 1.1.408 對照 Android 75400e0：聊天照片保留比例並使用卡片內容寬度，短按預覽，長按與縮圖右下方三點共用操作。聊天訊息、群組頁首與錄音詳情共用 48×48 pt 三點按鈕，群組通話間隔 10 pt。錄音分享、匯出、存到 Notion（適用時）、刪除均在更多選單。沿用 407 的聊天重傳、取消、本機刪除、收回及匯出契約。

## iOS 1.1.407 個人候選

- 文字與貼圖持久保留原送件 ID，失敗在同列重傳，使用新版主機去重；已送出後可收回。待傳照片與當下位置可在原列取消，已出網的收據可繼續更新。照片及文字／貼圖可從本機訊息列刪除或由原發件人收回。已收回照片不顯示預覽，收回事件依發件人及照片 ID 套用。
- 收件照片支援單張與多選匯出至系統相簿。照片與訊息選單採 48 pt 觸控目標；Android 後續 1.1.408 的全頁選單細節未納入此版。
- 沿用 Windows 4b90d90 共用 ChatStore／TalkModels。主機已部署 Mac 合成候選 a1158f4，保留照片 APNs／FCM 喚醒。維持 iOS 16.0。符合作品版號與簽章，實機互通和完整 UI 操作仍待驗。

## iOS 1.1.403 候選

- 聊天時間軸合併既有文字及貼圖、照片、當下位置和連續位置。選照片先預覽並確認。30 秒內等收件回執；失敗重傳用同一 ID、時間和本地照片。當下位置同樣單筆入列並依 ACK 更新。連續位置以 session 更新原列，可從列內停止，位置列保留最後一次更新。
- iOS 背景照片由一般 APNs `background` 通知帶聊天室、照片 ID、發送及接收身分。系統給予背景執行機會時，只嘗試接收該已知聊天室的指定照片，寫入後傳 ACK 並加未讀，點通知定位照片。共用主機路由相容 Android FCM，VoIP 保留來電。iOS 主動關閉 App 或系統延後推播時，仍須回聊天室直連或由原列重試。
- 共用 DirectChatPacket 從 Windows 77b6e87 同步。最小 iOS 16.0，個人測試分支；主機改動留在候選分支，背景推播實機及畫面流程待驗。

## iOS 個人候選 1.1.401（2026-12-05）

- iOS 用獨立一般 APNs token 收聊天通知。VoIP token 只收來電。訊息 payload 帶聊天室、收件身分及流水號，通知不顯示聊天內容。前景比對既有已讀及流水號，點通知開聊天室，讀取時清除已送達通知。使用者可從對話設定啟用。
- iOS 的來電與訊息各可選預設或大D內附提示音，內附音可試聽，背景播放交由 CallKit／APNs。好友列可編輯名稱，提供取消、儲存與鍵盤完成。
- iOS 使用 TalkCore 的 DirectChatPacket。照片重編碼 JPEG、保存在裝置，收到 ACK 才解除收件人待傳。定位前景 15 分鐘，使用主機分享名額，座標走直連。小型視訊需各人自行加入才開啟相機與麥克風；離開聊天室或切背景會停止。WebRTC 預協商影音時使用手動音訊，避免開通資料通道前取用音訊裝置。
- iOS 最低 16.0。模擬器已啟動，並以兩個獨立 iOS Simulator 端點測到含影音協商的資料通道可傳封包。簽章實機編譯通過。已部署主機一般 APNs 相容層，部署備份 `~/dylan-local/backup-ios-chat-401-20261205-002852`，HTTP 健康檢查通過。iOS 實機 APNs／相機／音訊及 Fold5 互通待驗。
- 照片分兩階段：共用 photo_offer（含最多 2,400 字元的低解析縮圖）、photo_ready（收件裝置允許完整圖）、photo_fetch（點通知後要求喚醒的已授權對端）、既有 photo/ACK。自動收完整照片預設開啟。兩種模式的照片邀請都發可見通知；開啟時背景授權、完整圖可到收件端，關閉時完整圖留在發件端，點通知只開縮圖；明確點下載才允許指定聊天室／發件人／照片。可稍後、拒絕，下載中可取消。發件端收到 ready 前不送完整圖；通知不代表已取得檔案。主機只暫留邀請識別資料最多 24 小時，不存縮圖或完整圖；縮圖由 APNs/FCM 與 WebRTC 傳遞。發件端需可執行或能被系統喚醒；舊端沒有 ready，須與新版一起測。本次不安裝、不上傳商店。

- Android 照片與當下位置待傳時，原列提供「取消傳送」，失敗時並列「重傳」。取消標記先原子寫入本機，再停止照片分片／背景 WorkManager 或位置重試。已送進網路的資料仍可能收到確認，各收件人確認後照常更新。連續位置維持「停止分享」。既有記錄缺少取消欄位時視為未取消。iOS 需依相同規則接入；文字／貼圖目前直接提交主機，待加入有識別碼的本機送件佇列。

- 主機 `POST /v1/talk/groups/<gid>/photo-status` 記錄實際縮圖回覆及決定（requested、paused、declined）；拒絕是該邀請的終態。直連訊號 GET 對發件者透出各收件人的狀態。完整照片仍以收件端寫入後的資料通道 ACK 為準。iOS 僅通知擴充顯示時不宣告縮圖回覆，主 App 收到或開啟訊息後才能回報。自動接收預設 true，維持舊行為。

## Android 大D的主機首次連線

- Android 內測建置可用未入庫的 Gradle 參數 `dylanDefaultHost` 指定隔離主機的公開 HTTPS DNS origin，設定頁先填該位址；已配對裝置繼續使用保存的來源與裝置授權。建置只放位址。
- 管理者用原有主機認證呼叫 `POST /v1/devices/setup-code` 取得既有的十分鐘一次性配對碼，回應不快取。以 URL 編碼的 HTTPS origin 與配對碼組成 `dylan-play://pair?url=…&code=…`（側載包用 `dylan-local`），私下給本人。不公開連結或憑證，不記錄完整邀請。單點連結在 App 直接交換可撤銷的 Keystore 裝置授權，不要求手填、不跳設定。App 只接受編入的 origin、拒絕 HTTP 或重新導向；有既有配對時保留。舊 QR 流程可照常使用。
- Mac 待確認隔離 HTTPS DNS、部署主機端、使用該 origin 建 Play 候選版並驗證本人 Fold5 的首次開啟邀請。只從商店開 App 時無法知道該裝置是否獲授權，仍需這個一次性邀請。沒有在 App 放共用或正式存取碼。

## Fold5 與 iPad 照片連線診斷

- Fold5 側載 1.1.408 已收到 iPad 文字，實機照片雙向未見送達，Fold5 原列多次失敗。Fold5 WebRTC 日誌出現 ICE CHECKING、FAILED、CLOSED，沒有觀察到 CONNECTED。遇到這種狀態先驗兩端在同一個 Wi‑Fi 且都開啟同個聊天室，再測不同網路，區分協商與 STUN／NAT 可達性問題。既有主機只提供信令及 STUN。
- Android 將 ICE 等待與失敗重試分開。ICE 未完成會保留最多 32 秒，確認失敗可提前重試（至少 3 秒間隔），同時發 offer 使用現有身分順序解衝突。照片發送 45 秒、背景收件 55 秒。移除 15 秒固定重開。Mac 需將 iOS `ChatDirect.swift`／`TalkP2P.swift` 接到 talkcore `DirectChatConnection` 的相同規則，管理 ICE failed 與 disconnected 狀態，再用同版互測。此修正保留端到端直連，網路間無可用路徑時仍可能無法傳送。

- 1.1.409 雙實機重測仍失敗。iPad 與 Fold5 的 ICE 都停在 CHECKING／FAILED，主機照片喚醒和信令 API 回 200，Windows 可收到同一主機的 STUN binding reply。故障位於兩端資料路徑，尚無證據可區分 NAT、Wi‑Fi 隔離、或候選路徑過濾。
- 隔離內測加入可選 TURN/TLS 路徑。用支援 TURN REST auth 的獨立 coturn（建議可達的 TCP 443）配置 relay quota 與使用範圍。大D測試主機以私有程序環境設定 `DYLAN_CHAT_TURN_URL`（`turns:<DNS>:<port>?transport=tcp`）和 `DYLAN_CHAT_TURN_SECRET`。僅對既有聊天室成員及指定查詢回暫時憑證；客戶端只用 HTTPS 對話來源索取，保留既有 STUN。候選由 WebRTC 選擇，照片仍用原本的加密資料通道和 ACK，大D的主機只提供信令和暫時憑證。需由 Mac 配置隔離 HTTPS 入口與獨立中繼，重建 iOS framework，驗收時分別檢查同 Wi‑Fi 直連及阻斷直連的 TURN/TLS 傳送。現場 HTTP 來源與未配置環境不會啟用。

- Windows 隔離測試以 Pion TURN/TLS 和兩端 aiortc 強制 relay-only，驗證現行主機 HTTPS 回應的憑證可建立資料通道、傳送測試圖且收到 ACK。兩端連線 SDP 僅含 relay 候選。此測試驗證協定和主機憑證，下一個驗收點是實機可達的 TURN/TLS 與雙平台所裝同功能版。

## 個人裝置更版第二輪

- 使用者已確認照片照常背景接收並發未讀通知，下載是把已收到的單張或多張照片匯出到手機相簿。Android 1.1.404 支援這兩個入口。
- Android 1.1.407 個人候選版：文字、貼圖先入本機聊天室佇列，尚未提交前或失敗後可以取消，失敗可原列重傳。網路請求進行時會等回覆，避免把主機已接受的訊息當作取消；若回覆遺失，重傳用同一個 32 碼訊息 ID，由新版主機按聊天室與發件人去重。
- 文字、貼圖與照片的「⋮」選單提供「刪除」，只從這台裝置的聊天室移除。自己已送出的文字、貼圖和收到送達回覆的照片可「收回」，原訊息列顯示「已收回」。已匯出至相簿的檔案照常保留。收回照片時停止尚在等待的傳送。 Android 1.1.408 將照片選單放在縮圖下方右側，圖示 20 dp、觸控區 48 × 48 dp。縮圖使用訊息卡內容寬度，保持照片比例；短按預覽，長按開同一選單。 聊天訊息、群組標題及錄音詳情的三點按鈕共用 48 dp 觸控元件，群組頁首和通話鈕間留 10 dp。
- 主機契約：原 POST /v1/talk/groups/<gid>/msg 可加 client，回原有 seq；POST /v1/talk/groups/<gid>/recall 接受 seq 或 photo。文字／貼圖只允許原作者，主機清除原文或貼圖代號並追加排序事件 kind=recall、who=msg:<seq>。照片只記錄發件人與 who=photo:<id>，由接收端依發件人與 ID 套用。talkcore 清除原文及快取翻譯。Android 記住已同步的照片收回標記，排除於預覽和多選。收回同步走現有長輪詢與重開同步，主機受既有聊天保留上限（最長 7 天及每組訊息量）約束。
- Mac 接手：先更新測試用大D的主機，再重建 TalkCore.xcframework。iOS 仍須接入原列選單、持久送件佇列及照片收回；iOS 16 維持。

- Android 1.1.403 起照片與位置混入同一個訊息時間軸，點照片先選圖並確認送出。失敗的照片或當下位置在原訊息按重傳，沿用本機識別和原排序。當下位置以直連封包傳送，收件寫入後回覆；連續位置用同一分享識別就地更新一列，可從該列停止，結束後保留最後位置。照片通知點開會定位到聊天室中的照片。

- Android 1.1.402：文字與貼圖沿用既有聊天同步及未讀推播。照片另以僅含 ID 的 FCM 喚醒接收端，手機在 WorkManager 的短時任務嘗試 WebRTC。發送方和接收方的前後景任務在同一聊天室共用單一信令輪詢。收件手機寫入後回覆收據，才會跳未讀照片通知，點通知開照片清單。
- 照片每個收件者以 ACK 判定「已送出」。30 秒內顯示傳送進度，未收到 ACK 顯示「無法送出」，原照片留在發送端供重試。無網路或無法建立直連時不把照片改傳主機，FCM 實機背景喚醒仍待部署後驗證。

- 第二、三輪合做 Android 1.1.401。聊天室「照片」的 JPEG 重新編碼移除 EXIF，經 WebRTC 直連分塊，每個收件者寫入後回 ACK。待傳照片留在發送裝置，雙方開啟該聊天室時重試。照片與收件狀態只存在裝置。
- 「即時位置」每人各自選擇、預設 15 分鐘；主機只核發 25 秒可續期的分享名額，最多四人。裝置約每 10 秒檢查移動，靜止約 30 秒傳一次，位置與更新時間走資料通道。逾 45 秒沒更新顯示過時，離開畫面、切背景或到期停止。新版 Android 將舊的單次位置發送入口換成這個直連入口；既有訊息仍可閱讀。
- 視訊支援兩或三人成員的前景聊天室。各人自己按加入後才開鏡頭與麥克風，WebRTC 只對同樣已加入的成員送影音，不錄影、不經主機。尚未做跨室或背景響鈴，無 TURN/SFU 中繼。加入視訊不影響既有遠距語音通話功能。
- 新版主機的 `/v1/talk/groups/<gid>/direct` 信令短期放記憶體，只允許現有成員；`location-slot` 只記名額，不接收座標。共用 `DirectChatPacket` 定義手機間封包。現階段只建置 Android，本人真機與 iOS 待後續驗證。

- Android 聊天通知使用獨立 FCM 資料訊息。主機只送給支援的其他成員，推播只帶聊天室、收件身分與流水號，通知不顯示內容。Android 依既有已讀值及流水號去重，背景暫停聊天室標讀；點通知打開該聊天室並沿既有讀取流程清除通知。iOS 需另接一般 APNs，VoIP token 保留給通話。
- Android「對話 → 設定」用系統選音器分別試聽、設定及恢復預設。來電與訊息分開使用通知頻道，系統決定播放、勿擾及權限。主機部署與 Fold5 實際 FCM／鎖屏待驗。

- 未讀訊息通知沿用共用聊天未讀狀態。私訊與群組都要驗證前景、背景、鎖屏、去重、開啟對應聊天室與清除已讀；來電通知維持自己的流程。
- 設定提供來電鈴聲與訊息通知音兩個獨立選項。可試聽、回預設並保留選擇，平台原生鈴聲與通知限制由 Android 與 iOS 各自實作及驗證。

## 個人裝置更版第一輪（Android）

- Windows 在獨立 worktree 的 `codex/android-owner-round1` 以 `c7245e0`／`5b44be3` 為基準。Android UI 與共用斷句由 Windows 先做，iOS 名稱鍵盤、返回及框架重建交 Mac，其他 Claude 工作樹維持各自範圍。
- 好友頁自己的名稱旁新增編輯入口，用既有 `talk_name` 與上線同步。首頁圓鈕改為 94% 不透明加描邊，第一次顯示時短暫呼吸，系統停用動畫時短暫顯示靜態描邊。
- 接續 `3cf1d60`／`f74b002`：Android 13+ 請求低延遲原生標點，既有語音引擎仍可回傳單筆。共用 `CaptionChunker` 優先切出第一個完整句子，保護小數與常見縮寫。文字及有聲時間都穩定 1.1 秒才以停頓提交。若定稿只補句尾標點，更新原字幕行並避免重複送譯或朗讀。固定音檔、引擎回改字詞、跨裝置與首段延遲仍待真實辨識服務比對。
- 主機目前以短效配對碼或配對密碼交換可撤銷的個別裝置憑證，Android 以 Keystore 保護存取碼。要免手動輸入可沿用短效配對連結；要在首次啟動零操作，仍需指定隔離主機和專屬裝置的核發交付方式。禁止在候選包內放正式憑證。
- Drive 既有 Google 授權流程使用 `drive.file`。Fold5 側載包與 Play 包分別使用既有側載及 Play 套件／簽章；是否已在 Google Cloud 登記與測試帳號授權，須以該 Console 和實際帳號核對。

## iOS 對應 Fold5 圓弧與遠距好友介面（2026-12-04）

- 手機導覽維持 iOS 16.0。圓弧與三個 Hub、遠距對話共用既有頁面與選擇值。功能與子分頁可逐層回上一層、保留畫面，房子可回主頁；換角落由設定或橫拖主鈕。使用 SF Symbols、UIKit 觸覺回饋和 Reduce Motion。
- 首頁右上用 WatchConnectivity 既有狀態和 AVAudioSession 路由顯示手錶、耳機、麥克風。iOS 耳機圖示反映目前音訊路由。
- 遠距「我的」從對話圓弧齒輪進入；好友操作在同一列。群組預設收合，搜尋群組可獨立切換。現有使用者先前保存的群組展開偏好保留。
- 好友 QR 用 Core Image 高錯誤修正及既有 Logo 資產，沿用 AVFoundation QRScanner。掃到合規 ID 只填欄位，仍需確認邀請。UIKit 分享使用 PNG，另附 ID。模擬器相機顯示不可用。
- 共用的遠距對話邏輯沿用 talkcore。未修改 Android 功能程式或正式環境。

## Android 遠距對話好友清單

- 好友清單頂部一列放小頭像、名稱、搜尋及加好友。搜尋欄在同列展開，關閉清空查詢。群組預設收合、整列標題可切換，搜尋時顯示符合的群組並可另行收合。

## Android 首頁頂部排版

- 三種裝置圖標固定位置，以綠點表示連線、灰色斜線表示未連線，錄音中的麥克風另加主題色底。輔助使用會讀出裝置及狀態，點圖標可查看詳情。

- 快錄和總覽共用日期與右上裝置狀態。音訊裝置連線由 Android 回呼更新，麥克風用實際手機錄音路由判斷使用中；切換收音來源會短暫提示。耳機圖標表示 Android 偵測到可用裝置。裝置名稱和手錶電量只在點開時顯示。

- 快錄及總覽讓問候內文使用整行。英文長句與較大系統字級可換行，快錄設定鈕與日期排在同一行。今日回顧的統計說明可換行，並對齊同排卡片高度。

## Android 掃 QR 碼加好友

- QR 碼中央使用大D既有的圓形標誌，縮圖、放大和分享共用同一張圖。使用高等級錯誤修正，中央徽章含底色只佔五個模組寬，保留定位角與白色留邊。

- 頁首及對話設定的「我的 ID」顯示 QR 碼縮圖。點 ID 或縮圖開啟共用放大畫面，可用系統分享 QR 的 PNG 與 ID 文字。

- 遠距對話 → 好友 → 加好友。用 Google Play 服務掃 QR 碼，讀到 8 碼英數好友 ID（可在中間帶連字號）就填入原欄位。仍要點「加好友」才送出，對方接受後才成為好友。只有已取得 ID 才可顯示「我的 QR 碼」。QR 內容是原本的公開好友 ID，邀請通話連結則走既有的通話邀請入口。

## Android 圓弧主鈕

- 子分頁點逆時針箭頭回到功能層選單時，保留目前分頁內容。再點一次回到首頁選單，弧內房子可直接回首頁。

- 遠距對話的個人資料、語言與播放設定從對話圓弧的齒輪進入，沿用原設定內容。好友頁的個人資料摘要保留顯示，頁首保留可分享的 ID。

- 圓弧展開與收合均顯示所在位置圖標。主頁或功能層用該頁圖標，子分頁層用子分頁圖標。點主鈕切換展開與收合，回首頁仍由弧內房子圖標操作。

## Android 麥克風與辨識中控（2026-12-03）

- 硬體收音用 `MicrophoneControl` 獨占租約。手機錄音與飲食共用 PhoneRecordingService；遠距對話的原聲由 TalkAudio 持有；獨立翻譯（含大D的主機台語）持有自己的租約。同時錄音翻譯、遠距對話字幕只收指定來源提供的 PCM。離線音檔轉錄及語言能力查詢使用各自的音檔或查詢介面。
- `RecognitionRounds` 由主執行緒管理輪次與重開資格；每輪只結束一次，停止取消舊工作，延遲回呼依輪次忽略。音訊位元組綁當輪輸出管線。連續錯誤三次依既有線上辨識偏好換引擎。即時對話只處理最終降級，重建由 LiveCaptions 單獨負責。
- 偵測到的聲音結束 4 秒或一輪持續 8 秒無文字進度會在背景嘗試重連，未就緒 8 秒也重連。重試狀態與錯誤碼留在診斷紀錄。字幕停止時才顯示可採取的下一步，錄音仍在進行時明確告知。門檻以原音能量（外部 PCM）或系統回呼判定，仍須以實機驗證。重連保留已顯示字幕及手機錄音。
- 單元測試涵蓋重複結束、舊回呼／重啟、一般安靜、短句後無結果、持續有聲無字幕及租約互斥。Fold5 密集發話、鎖屏、藍牙切換、錄音與通話互切尚待驗證。
- PCM 補餵實驗：外部收音按連續位元組位置放進每次字幕工作階段的記憶體緩衝（16 kHz 單聲道 PCM 最多 12 秒）。關閉辨識 pipe 時仍可收原音。未定稿輪次故障後從舊起點重餵可用資料，已定稿則從未寫入 pipe 的位置接著送。超過容量從最舊仍可用的位置接續，缺口留在診斷紀錄。pipe 寫入位置是本機進度，系統辨識器沒有提供聲音與輸出文字的精確對應。因此已定稿輪內送進 pipe 但尚未轉成文字的尾段仍可能遺漏。重播不影響遠端原音播放，以 Fold5 實際辨識與通話驗證為準。
- 譯文朗讀：Speaker 在加入 TTS 佇列前發佈新的播放世代。純翻譯的辨識器在播放時關閉，舊世代的暫時／定稿／重開回呼都不採用。播完 300 ms 後恢復。手機原音檔持續錄，手機字幕及獨立台語辨識避開朗讀時段。此版本手機喇叭朗讀時講的話可能要等朗讀結束再說，尚未導入全雙工回音消除。

更新：2026-11-17

## 一句话

**預設（使用者手機 Galaxy Z Fold5）：** 手錶按「錄音」→ 停止後錄音自動傳到手機 → 轉成 m4a 存進三星「錄音機」（`Recordings/Voice Recorder/`）→ 通知「點此開啟錄音機」→ 使用者在錄音機按「轉錄」「摘要」，由 Galaxy AI 處理。

**自動報告（有填免費 Gemini API Key 時，優先）：** 存進錄音機之後，再把錄音（16kHz/32kbps m4a）上傳 Gemini Files API → Gemini 直接聽錄音，一次產出報告 + 分說話者逐字稿 → 推摘要回手錶 + 手機通知「會議報告完成」。上傳的檔案用完立刻刪除。模型 `gemini-3.8-flash`，額度用完（429）自動改用 `gemini-3.5-flash-lite`。不需要手機的語音辨識，也不限 Android 13。

**選用（只填 Claude API Key 時）：** 系統語音辨識 → Claude 整理報告 → 摘要推回手錶。

### 為什麼不直接呼叫 Galaxy AI（2026-11-17 調查）
- 三星沒有開放 Galaxy AI 給第三方 App 呼叫的公開 API。
- Google ML Kit GenAI（Gemini Nano，免 Key、離線）只支援 S25 / S26 / Z Fold7 / Flip7 之後的機型，**Z Fold5 不在名單**。
- 所以在 Fold5 上用 Galaxy AI 的唯一方法是交給三星自己的「錄音機」App（Transcript Assist，支援繁中、分說話者、摘要需登入三星帳號）。每場會議要在錄音機手動按兩下。
- 若之後換到支援機型，可改用 ML Kit GenAI Prompt API（`com.google.mlkit:genai-prompt`）做全自動離線報告。

## 目前狀態

| 項目 | 狀態 |
|---|---|
| `gradlew :app:assembleDebug :wear:assembleDebug` | ✅ 編譯通過（2026-11-17） |
| 模擬器：轉 m4a 存進 `Recordings/Voice Recorder/` + 通知 | ✅ 12 秒測試檔 → 101KB m4a，系統讀得到長度 12.2 秒 |
| **Fold5 真機：匯入 → m4a 存進錄音機 → 錄音機列出 → Galaxy AI 轉錄** | ✅ 2026-11-17 實測，繁中轉錄正確、自動標「語者 1」（摘要需三星帳號，未測） |
| 單元測試 `gradlew :app:testDebugUnitTest` | ✅ 8/8（WAV 檔頭、分段數、報告解析、空 Key 檢查、三星錄音標記 ×2） |
| 模擬器：手機 App 匯入音檔 → 重採樣 → 系統語音辨識（線上） | ✅ 12 秒中文測試音檔辨識成功，走到報告步驟（缺 API Key 停下，符合預期） |
| 模擬器：手錶錄音 → 存檔 → 找不到手機時保留並可重送 | ✅ |
| 手錶 → 手機實際傳輸（Data Layer） | ❌ 模擬器未配對（需 Wear OS App + Google 帳號），要真機驗證 |
| **真機：手錶錄音 → Data Layer 傳到手機 → 存進錄音機 → 手錶顯示結果** | ✅ 2026-11-18，Galaxy Watch Ultra（SM-L705F, API 36）+ Fold5，29 秒錄音全自動跑通 |
| 轉檔速度 | ✅ 29 秒錄音 1.1 秒（修正前 13.7 秒），一小時約 2 分多 |
| Gemini 報告：上傳端點、錯誤處理 | ✅ Fold5 用假 Key 實測，Google 回「API key not valid」，App 顯示「Gemini API Key 無效，請到設定重新貼上」 |
| Gemini 報告：用真的 Key 產生報告 | ✅ 2026-11-18 13:38 Fold5 實測：上傳 6 秒 + gemini-3.8-flash 串流 8.5 秒，全程約 17 秒產生完整報告（標題、摘要、重點、逐字稿）。503 時會自動換 `gemini-3.5-flash-lite` |
| 手錶錄音 → 手機 Gemini 報告 → 手錶摘要卡（完整流程） | ✅ 2026-11-18 13:44 真機實測：30 秒錄音，手機收到後約 21 秒出報告，手錶摘要卡已由使用者確認 |
| 分說話者記錄 | ✅ 2026-11-18：Prompt 加強說話者辨識規則 + 報告新增「與會者」表格；逐字稿頁有說話者面板（發言占比、點名字改名，名字存 meta.json `speakerNames`，報告／分享／手錶摘要都會換成名字）。Fold5 實測：單人錄音正確判為 1 人；2 分 36 秒的雙人談話節目正確分出 A（主持）／B（來賓），換人時間點正確，上傳＋分析約 23 秒 |
| 商業化 UI（手機 + 手錶） | ✅ 2026-11-18 模擬器截圖驗證：首頁、詳情（報告 / 逐字稿）、設定、啟動畫面、App 圖示、手錶待機 / 錄音中 / 失敗 / 摘要卡 |
| Claude API 實際呼叫 | ❌ 尚未用真的 API Key 跑過 |
| Release（R8 混淆）版本 | ❌ 沒測，Jackson/anthropic-java 可能需要 keep 規則 |
| 長會議（4～6 小時）：手錶分段 AAC 邊錄邊傳 + Gemini 分段分析 | ✅ 2026-11-18 真機實測（用 20 秒分段 / 60 秒分析段加速測試）：4 分 29 秒錄成 14 段，中途手機收不到時分段留在手錶、修好後自動補傳且順序正確；錄音中已先分析 4/5 段，停止後約 1 分鐘出完整報告；分段直接接成 m4a 存進錄音機（1.6MB，長度正確）。⚠️ 真實 5 分鐘分段 / 30 分鐘分析段、以及數小時的耐久（電量、熄屏）尚未實測 |
| 手機錄音（`PhoneRecordingService`） | ✅ 2026-11-18 Fold5：3 分 07 秒手機錄音，停止後約 1 分鐘出報告 |
| 手錶遙控手機錄音（手機鎖屏） | ✅ 2026-11-18 Fold5 鎖屏 + 未開「顯示在其他應用程式上層」：手錶按「用手機錄音」→ 全螢幕通知直接開啟透明畫面 → 前台啟動麥克風服務（不用解鎖、不用點）→ 手錶顯示「手機錄音中」→ 手錶按停止，34 秒錄音有正常音量（RMS 3123，無削波） |
| 自動整理通話錄音（`CallRecordingWatcher`） | ✅ 2026-11-18 模擬器：模擬電話 App 在 Recordings/Call 新增錄音 → 約 8 秒內自動匯入成「通話」會議；App 在背景連續兩通都各匯入一次；App 被強制停止期間的錄音，下次開 App 會補匯入。Fold5 尚未開啟此功能（需使用者在設定開啟並允許讀取音訊）|
| 單元測試 | ✅ 14/14 |

## 架構

```
手錶 wear/                         手機 app/
─────────────────                  ─────────────────────────────────
MainActivity  按鈕 錄音/停止
RecordingService 前台服務
  AudioRecord 16kHz mono PCM → WAV
  └─ PhoneLink ── ChannelClient ──→ AudioReceiverService  存成 meetings/<id>/audio.wav
                  /wristai/audio/<id>   └─ ProcessMeetingWorker (WorkManager)
                                             0. VoiceRecorderExporter  WAV→m4a 存進三星錄音機 + ReadyNotification
                                                （沒填 Claude Key 就到此為止，狀態 EXPORTED）
                                             1. SpeechTranscriber  每 120 秒一段辨識 → transcript.txt
                                             2. ReportGenerator    Claude → report.md
PhoneMessageListenerService ←─ MessageClient ─┘ 3. WatchNotifier    進度 / 摘要
  /wristai/status   進度文字
  /wristai/summary  標題+摘要 JSON → 手錶震動並顯示
```

`shared/`：協議常數（`WristAiProtocol`）、音訊格式（`AudioSpec`）、WAV 讀寫（`WavFile`）、AAC 邊錄邊壓 / 解碼 / 不重編碼串接（`AacCodec`）、手錶摘要模型（`MeetingSummary`）。

### 長會議（4～6 小時）設計（2026-11-18）

```
手錶 RecordingService                         手機
AudioRecord → AacWriter（48kbps，約 22MB/小時）
每 5 分鐘一段 pending/<id>__<seq>__<樣本數>__more|end.m4a
  └─ PhoneLink.sendPending ── /wristai/seg/<id>/<seq>/<樣本數>/<more|end> ──→ AudioReceiverService
       手機存好後回傳 1 byte 確認，手錶收到才刪檔                             └─ SegmentAssembler
       失敗：留在手錶，20 秒後重試；手機重新連上也會自動補傳                       解碼、依序接進 audio.wav（重複/亂序都安全）
                                                                                 狀態 RECORDING → 最後一段到齊改 RECEIVED
                                                                          ProcessMeetingWorker
                                                                            錄音中：LongMeeting 先分析已滿 30 分鐘的段
                                                                            錄完：分段直接接成 m4a 存錄音機（不重編碼）
                                                                                  → 剩下的段 → Gemini 合成報告
```

- **手錶空間**：開始錄音前至少要 100MB，錄音中剩不到 30MB 會自動停止並傳送（已錄的都保留）。正常情況手錶上只有正在錄的那一段；手機整場不在身邊時 6 小時約 130MB。
- **為什麼要分段給 Gemini**：6 小時的逐字稿約 7 萬字，超過 Gemini 一次能輸出的長度。每 30 分鐘一段（`LongMeeting`，結果存 `gemini/chunk_<k>.txt`，可斷點續做），前段認出的說話者名單（代號、名字、聲音特徵）帶給下一段讓代號一致，最後用純文字把各段筆記合成報告。超過 1 小時的會議逐字稿時間用 h:mm:ss。
- **WorkManager 10 分鐘上限**：每開始新的一段前檢查，這次任務跑超過 5 分鐘就排接續任務。免費額度每分鐘次數用完（429）會等 40 秒再試 3 次。
- **AAC 每段開頭的補零**：路徑裡帶了每段的 PCM 樣本數，手機解碼後把多出來的開頭靜音切掉，接起來不會累積時間誤差。
- **測試用設定（沒有 UI）**：手錶 `shared_prefs/wristai_watch.xml` 的 `segment_seconds`、手機 `shared_prefs/wristai_settings.xml` 的 `gemini_chunk_sec`，可改短加速測試。**測完要刪掉**。

## 關鍵決定與原因

- **手機和手錶的 applicationId 都是 `com.example.wristai`。** Wear Data Layer 只在「同 applicationId、同簽名」的 App 之間傳資料。兩個 APK 必須用同一個簽名金鑰（debug 版預設就是同一把）。
- **錄音檔用 ChannelClient 傳**，不用 MessageClient（MessageClient 上限約 100KB，錄音 1 分鐘就約 1.9MB）。
- **語音辨識用手機系統的 `SpeechRecognizer` 讀檔案**（`EXTRA_AUDIO_SOURCE`），不用 API Key，但**需要 Android 13+**。先試離線辨識，失敗再用線上辨識。要換成 Whisper / 雲端 STT，只需換掉 `SpeechTranscriber.transcribeChunk()`。
- **Claude API 不接受音訊輸入**，所以必須先轉文字再給 Claude。
- **WorkManager 單次任務上限 10 分鐘**，所以辨識每跑約 7 分鐘就存進度並排接續任務。長會議可以做完，App 被殺也能從斷點繼續。
- **Claude 模型 `claude-opus-5-5`**，用官方 Java SDK（`com.anthropic:anthropic-java`），用串流（長逐字稿不會逾時）、自動重試 4 次，並開啟 server-side fallback（被安全分類器拒絕時自動改用備用模型）。
- **API Key 由使用者在手機 App 的設定欄輸入**，存在本機 SharedPreferences，不寫在程式碼裡。
- **手機 App 需要麥克風權限**：雖然只是辨識檔案，系統語音辨識服務仍要求呼叫方有 RECORD_AUDIO，否則回 `ERROR_INSUFFICIENT_PERMISSIONS`（模擬器實測發現並已修正）。
- **三星錄音機只列出帶「錄音標記」的檔案**（Fold5 實機查出）：錄音機只認 m4a 的 `moov/udta/smta` 裡有 `saut` box 的檔案（它自己錄的、Galaxy Watch 同步來的都有）。沒有這個標記，就算放在 `Recordings/Voice Recorder/` 也不會出現；檔名、擁有者 App、取樣率都不是原因（對照實驗排除）。`SamsungRecordingTag` 在轉檔後補上這個標記，只改檔尾的 moov，不動音訊資料。三星錄音機改版後若又不列出，先比對新版錄音檔的 udta。
- **匯出格式 48kHz / 128kbps AAC**：跟錄音機自己錄的一致，Galaxy AI 轉錄是用這個格式驗證的。
- **免費 API 選 Gemini**（使用者要求免費）：Google AI Studio 免費方案、不用信用卡，而且能直接收音訊（Claude API 不收音訊）。代價：免費方案的內容會被 Google 用於改進產品（App 設定畫面有寫明），每日次數有限。用 REST `generateContent` + Files API，只靠 Android 內建 HttpURLConnection/org.json，不加依賴。Google 新推 Interactions API，但官方說 generateContent 仍完整支援。
- **轉檔迴圈不能每輪等待輸出**：送資料時用 timeout 0 把輸出全部取走，只有送完後才等。原本每輪等 10ms，一小時會議會超過 WorkManager 10 分鐘上限。
- **手錶連電腦**：Galaxy Watch 只能 Wi‑Fi 無線偵錯。配對埠以 `adb mdns services` 裡 `_adb-tls-pairing` 顯示的為準（使用者看到的可能是連線埠），配對後再 `adb connect <IP>:<連線埠>`。
- **電腦連不到手機 / 手錶的 Wi‑Fi（2026-11-18）**：有些 Wi‑Fi（公司、訪客網路）會阻擋裝置互連，ping 回「目的地主機無法連線」、`adb mdns services` 也是空的。解法：開 Fold5 行動熱點，電腦和手錶都連上去；手錶 IP 用 `adb -s <手機> shell ip neigh` 查（swlan0 介面），無線偵錯的埠號改變時可以掃 30000–49999 找開著的埠。手錶螢幕一關，無線偵錯常會自己斷：請使用者停在「無線偵錯」畫面再連。手錶 Wear OS 5 不支援藍牙除錯。
- **Fold5 是雙螢幕**：`adb exec-out screencap` 要加 `-d <display id>`（`dumpsys SurfaceFlinger --display-id` 查）。
- **手機重新連上時手錶自動補傳**：`PhoneMessageListenerService.onCapabilityChanged`，不用手動按重送。
- **模擬器的離線辨識不支援 zh-TW**，會自動退回線上辨識；線上辨識輸出可能是簡體、有同音錯字，Claude 會依上下文修正並一律用繁體輸出。

## UI 設計（2026-11-18 商業化改版）

品牌風格：深空藍底 + 青→藍→紫漸層（`Brand` 物件，手機 `app/.../ui/theme/Color.kt`、手錶 `wear/.../ui/theme/Brand.kt` 數值一致），固定深色主題，不跟系統動態取色。

**手機（3 層）**
- 首頁 `ui/HomeScreen.kt`：品牌頂欄 + 設定鈕 → 「系統狀態」卡（AI 報告引擎、手錶連線，未設定時有「啟用免費 AI 自動報告」主按鈕）→ 統計（會議數 / 總時長 / 報告數）→ 會議列表（狀態標籤，處理中會有掃描進度條）。
- 會議詳情 `ui/DetailScreen.kt`：標題 + 時間 + 狀態 → 狀態卡（分析中 / 失敗可重試 / 已存錄音機引導）→ 主要操作（產生 / 重新產生報告、開啟錄音機）→ 「報告 / 逐字稿」分段切換。報告用 `ui/ReportViews.kt` 排版（章節色條、條列、待辦表格改成卡片），逐字稿依說話者分色。分享、刪除（有確認對話框）在頂欄。
- 設定 `ui/SettingsScreen.kt`：AI 報告引擎（Gemini 免費、Claude 選用）、Galaxy AI 同步開關、隱私說明。
- 共用元件 `ui/Components.kt`：GlassCard、GradientButton、GhostButton、StatusChip、ScanningBar、BrandMark…

**2026-11-18 商業化方向**：目標個人專業人士、台灣 / 繁中優先、AI 以裝置端（Galaxy AI）為主，雲端 Gemini 為選用；收費方式之後再談，先把 UI 做好。據此新增：
- 第一次使用引導 `ui/OnboardingScreen.kt`：介紹 → 權限（麥克風、通知）→ 手錶連線 → 選擇「裝置端 Galaxy AI（推薦）」或「雲端自動報告」（選雲端會直接帶去設定填金鑰）。完成旗標 `Settings.onboarded`。
- 會議詳情加播放器 `ui/AudioPlayer.kt`（播放 / 暫停、拖拉、±15 秒、1 / 1.5 / 2 倍速），逐字稿點一句就跳到該時間播放，播放中的那句會反白；標題點一下可改名。
- 首頁：搜尋（標題 + 報告 / 逐字稿內容）、來源篩選（手錶 / 手機 / 通話 / 匯入，`Meeting.origin()`），列表標示來源。
- 設定：「裝置端 AI（推薦）」排第一，「雲端自動報告（選用）」第二；首頁 Galaxy AI 視為已就緒，不再顯示「啟用免費 AI」按鈕（非三星手機才會）。
- 模擬器截圖確認：引導第 1、4 頁、首頁搜尋與篩選、詳情播放器、逐字稿點擊播放與反白。

**2026-11-18 用詞改為多用途**：介面上的「會議」都改成「錄音」（例如最近的錄音、錄音詳情、預設標題「錄音 11/18 15:00」），品牌副標改為 AI VOICE INTELLIGENCE，手錶標題改「一鍵錄音」、摘要卡改「最新摘要」。AI 報告格式也改成通用：提示詞先判斷錄音類型（會議、課堂、訪談、通話、演講、個人備忘），章節改為 摘要 / 說話者 / 重點 / 結論・決定 / 待辦事項 / 待確認；`Speakers` 同時認新版「說話者」與舊版「與會者」章節。程式內部的類別名稱（Meeting、ProcessMeetingWorker…）沒改。

**2026-11-18 分頁**：使用者覺得首頁太雜，改成底部三個分頁（`ui/BottomNav.kt`，路由 `tab:records / tab:food / tab:settings`，從詳情返回回到原分頁）：
- 錄音（`HomeScreen`）：頂欄品牌 + 手錶連線小標籤（點了到設定）、手機錄音卡、搜尋、來源篩選、列表；不含飲食記錄。AI 沒設定時才顯示提醒卡。
- 飲食（`ui/FoodScreen.kt`）：「記錄這一餐」大按鈕、今日熱量圓環、依日期分組的歷史（每天合計）。`PhoneRecordCard(foodMode = true)`。
- 設定：最上面是系統狀態卡（AI 引擎、手錶），沒有返回鍵。
- Fold5 實測三個分頁截圖正常；使用者已從手錶實際記錄兩餐（蛋糕＋奶茶 450 大卡、西瓜＋啤酒 270 大卡）。

**2026-11-18 四個分頁 + 主題**：
- 底部分頁改為 主頁 / 錄音 / 飲食 / 設定（`Tab`，預設 `tab:home`）。主頁（`ui/DashboardScreen.kt`）只放總覽：問候 + 日期、手錶連線標籤、「開始錄音 / 記錄飲食」快捷鍵（錄音中變成計時卡）、今天統計、處理中、最新報告摘要。錄音分頁只放錄音按鈕、搜尋、篩選、列表。
- 設定「外觀」可選 深色 / 淺色 / 水墨 / 自動（跟隨系統）（`Settings.themeMode`，預設深色）。**水墨**（`InkPalette`）：宣紙底、墨黑字、朱紅／黛藍／赭石點綴、按鈕是墨色漸層，和 logo 同一套；標題設成 serif，但三星系統沒有中文襯線字型，實際會顯示一般字體（要真的宋體需內嵌字型，約 5–10MB）。`Brand` 的顏色改成依 `Brand.isDark`（Compose 狀態）回傳深 / 淺色盤，所以全部畫面自動跟著換；狀態列圖示也跟著換（`MainActivity.applySystemBars`）。漸層按鈕兩種主題共用。啟動畫面與手錶維持深色。Fold5 已截圖確認淺色主頁與設定。

**2026-11-18 品牌改名**：英文 **Dylan**、中文 **大D**。App 名稱用語系切換（`values/strings.xml` = Dylan；`values-zh-rTW / zh-rHK / zh` = 大D，手機與手錶都是），介面文字的「WristAI」都改成「大D」，手錶頂端改「DYLAN」，存進錄音機的檔名前綴改成 `Dylan_`（舊檔仍是 `WristAI_`）。程式套件名、類別名、資料夾名都沒改。Logo 定稿（2026-11-18）：**王羲之草書風格 dw（更奔放版）直書——d 在上、w 在下——宣紙底黑墨，左下一枚直立長方白文印（紅底白字，「大」在上、「D」在下）**（dw = Dylan Wang，印 = 大D）。全部由 `design/gen/logo_final.py` 產生（預覽 `design/logo_final.html` ＋手機／手錶的 `ic_launcher_background / foreground / monochrome.xml` 與 App 內 `ic_logo.xml`），要改就改腳本重跑，不要手改 XML。注意：印裡的「大」用等粗圓頭線條、頂端那筆必須從正中央垂直上來，用毛筆斜筆尖畫會變成像「犬」。過程中的選項在 `design/logo_*.html`。

**App 圖示 / 啟動畫面**：兩個 App 都用 adaptive icon（`res/drawable/ic_launcher_background.xml` 漸層 + `ic_launcher_foreground.xml` 五道聲波），`themes.xml` 改為深色底 + Android 12 splash，啟動不再閃白屏；手機狀態列用淺色圖示（`SystemBarStyle.dark`）。

**手錶主題（2026-11-18）**：手錶跟著手機的主題——手機選「水墨」→ 手錶水墨（宣紙底、墨黑錄音鍵、錄音中朱紅、松綠／朱紅膠囊鍵）；其他（深色／淺色／自動）→ 手錶深色（OLED 省電）。手機在換主題、App 啟動、手錶打開時（CMD_QUERY）用 `/wristai/theme` 訊息推 "ink"/"dark"（`WatchNotifier.broadcastTheme`），手錶 `Brand.apply()` 存在 `wristai_watch` 偏好。頂端改成 dw 印章小 logo ＋「大D」（`wear/res/drawable/ic_logo.xml`，由 `design/gen/logo_final.py` 一起產生）。真機已截圖確認兩種主題與來回切換。

**手錶**（`wear/.../MainActivity.kt`，單一畫面，內容都落在圓形錶面內）：品牌字 → 標題 / 錄音計時 → 中央圓形鍵（待機漸層麥克風、錄音中紅色停止 + 擴散光環、傳送中旋轉弧）→ 一行狀態說明 → 往下滑：重送按鈕、最新會議摘要卡。手錶文字一律要短，長訊息在圓形邊緣會被切掉。

## 手機錄音 / 手錶遙控 / 通話錄音（2026-11-18）

- **手機錄音** `PhoneRecordingService`（前台服務，microphone 類型）：PCM 寫進 `audio.wav`，同時每 5 分鐘寫一段 AAC 到 `segments/`，跟手錶長會議同一套流程（錄音中先分析、錄完分段直接接成 m4a 存錄音機）。用 `AudioSource.MIC`（有自動增益，手機放桌上收整個會議室）。首頁「手機錄音」卡（`ui/PhoneRecordCard.kt`）、通知列有「停止錄音」。
- **手錶遙控**：手錶按「用手機錄音」→ MessageClient `/wristai/phone_rec/cmd`（start / stop / query）→ 手機 `AudioReceiverService.onMessageReceived`；手機把狀態 `/wristai/phone_rec/state`（開始時間）推回手錶，手錶主按鈕變成「停止手機錄音」並顯示計時。
- **為什麼要透明跳板畫面** `RemoteRecordActivity`：Android 14 起 App 在背景不能開麥克風。使用者在設定開「顯示在其他應用程式上層」後，App 可從背景開 Activity，由它在前台啟動錄音再關掉（鎖屏也行，螢幕會亮一下）。沒開時用**全螢幕通知**（`setFullScreenIntent`，像鬧鐘 / 來電）：手機鎖屏或熄屏時系統直接開啟這個畫面，不用解鎖、不用點（Fold5 實測可用）；手機正在使用中時會變成浮動通知，點一下開始。⚠️ 用 adb 拉二進位檔要用 `adb exec-out`，`adb shell cat` 會把換行改掉、資料變成雜訊（量音量時踩過）。
- **通話錄音**：Android 10 起第三方 App 錄不到通話聲音；LINE / WhatsApp / Telegram / WeChat 等網路通話中，其他 App 的麥克風會被靜音，連三星電話也錄不了。能做的是：
  - 一般電話 → 三星「電話」→ 設定 →「錄製通話」自動錄音（存 `Recordings/Call/`），`CallRecordingWatcher` 用 WorkManager content URI 觸發監看媒體庫，新錄音自動匯入（id `call_…`、`source = "call"`），Gemini 提示詞會說明是兩人通話；通話錄音不會再另存一份到錄音機。開機由 `BootReceiver` 重新排程。
  - 網路通話 → 開擴音，用手錶錄（另一台裝置，不受限制）。設定頁有寫明。

## 飲食記錄（2026-11-18）

- 手錶「飲食記錄」按鈕 / 手機錄音卡「記錄飲食」→ 錄音 id 以 `food_` 開頭（`FoodLog.ID_PREFIX`），其餘傳輸流程照舊。
- `ProcessMeetingWorker.processFood`：不存錄音機，直接用 `FoodLog.PROMPT` 送 Gemini。模型第 3 行輸出機讀行 `NUTRITION: meal=…; kcal=…; protein=…; carbs=…; fat=…`，解析後存 `Meeting.nutrition`，報告裡移除這行。沒有 Gemini 金鑰時標為失敗並提示啟用雲端 AI（Galaxy AI 做不到結構化熱量）。
- 首頁「今日飲食」卡（`ui/FoodCard.kt`）：熱量 / 每日目標圓環、三大營養素、今天每一餐；有用過飲食記錄才顯示，點卡片篩選「飲食」。詳情頁上方顯示這餐的熱量與營養素。每日目標在設定「飲食記錄」（預設 2000 大卡）。
- ✅ 2026-11-18 Fold5 實測：用 Windows 內建 zh-TW 語音（Microsoft Hanhan）合成「中午吃了一碗紅燒牛肉麵，加了一份燙青菜，還有一杯半糖的珍珠奶茶，大杯的」→ 980 大卡、蛋白質 28g、碳水 140g、脂肪 34g，首頁「今日飲食」卡正確加總。同時首次在真機看到 gemini-3.8-flash 503 → 自動改用 gemini-3.5-flash-lite 成功。
- ⚠️ flash-lite 把使用者講的「大杯半糖」改成「中杯微糖」，已在提示詞加上「明確說出的份量、杯型、甜度一定照用」，新版提示詞尚未重跑驗證。

## 不用手錶也能用：匯入音檔

手機 App 首頁的「匯入音檔」可選任何音訊檔（m4a / mp3 / wav…），或從錄音機 App 用「分享 → WristAI」。
`AudioImporter` 會用 MediaCodec 解碼、混成單聲道、重採樣到 16kHz，之後走同一條辨識 + 報告流程。

## 一鍵安裝

```powershell
.\install.ps1            # 編譯並安裝到所有已連線設備（自動分辨手機 / 手錶）
.\install.ps1 -NoBuild   # 直接安裝
.\install.ps1 -Logs      # 安裝後持續顯示兩邊的 log
```

## 怎麼測

1. 手機（Android 13+）安裝 `app/build/outputs/apk/debug/app-debug.apk`，手錶安裝 `wear/build/outputs/apk/debug/wear-debug.apk`。
2. 手機 App 輸入 Claude API Key、辨識語言（預設 `zh-TW`）並按儲存。
3. 手錶 App 按「錄音」，允許麥克風權限，說話一段時間後按「停止」。
4. 手錶應顯示「已傳送」→ 進度訊息 → 最後收到摘要並震動；手機 App 清單會出現該錄音，點進去看「報告」和「逐字稿」。
5. 看 log：`adb logcat -s RecordingService PhoneLink AudioReceiver ProcessMeetingWorker SpeechTranscriber`

## 已知風險 / 待辦

- [ ] 真機跑一次完整流程（最優先）。
- [ ] 各廠牌手機的語音辨識服務對 `EXTRA_AUDIO_SOURCE` + 分段模式的支援程度不一；若辨識結果是空的或報錯，考慮換 Whisper 等雲端 STT。
- [ ] 離線辨識需要先在系統設定下載對應語言包，否則會退回線上辨識。
- [ ] 長會議用真實參數（5 分鐘分段 / 30 分鐘分析段）實測 1 小時以上，觀察手錶電量與熄屏下錄音是否穩定。
- [ ] 舊版手錶 App 傳來的整段 WAV 仍可接收（向下相容），但手錶端已全面改為分段。
- [ ] Release 版加 R8 keep 規則並測試。
- [x] 手錶 UI 已改用 Wear Compose Material3 1.6.2（2026-11-18）：AppScaffold＋彎曲時間（TimeText，顏色跟主題）、ScreenScaffold＋TransformingLazyColumn（表圈可捲動、邊緣縮放），中央大圓錄音鈕 RecordCircle、下方 飲食記錄／用手機錄音／重送 按鈕、最新摘要 TitleCard。錄音中改成不捲動的全螢幕錄音畫面（RecordingScreen：錄音中紅點、大計時、停止鈕、同步提示），避免內容被捲到時間底下。已在 Galaxy Watch Ultra 實機驗證（水墨）。

## 之前的問題（給接手的人）

Locmodel 先前產生的 `shared` 程式碼無法編譯（用了不存在的 API `Wearable.getClient()`、不存在的套件 `wear-phone-connect`、錯誤的 `play-services-wear:19.0.0`），app / wear 也沒有接上 shared；它還聲稱建立了 `交接` 資料夾，但實際上並不存在。這些已全部重寫，舊檔備份在 session 暫存區，不需要保留。

- **匯入時間與錄音時間分開記（2026-11-18）**：Meeting 新增 `importedAt`（null = 不是匯入的）；`createdAt` 一律是「錄音時間」。匯入時 `AudioImporter.recordedAtOf` 依序從 檔名日期（`timeFromName`，支援 20241118_195656、241118_195656、2025-01-02 14.30）→ MediaStore DATE_TAKEN → 音檔 metadata 建立日期 → 檔案修改時間減長度 → 呼叫端 fallbackEnd 減長度 推回錄音時間，都沒有才用匯入時間。id 改用匯入時間（不會撞名）。詳情頁顯示「錄音 …」與「匯入 …」兩行；匯入 Toast 會說出推回的錄音時間。通話錄音也走同一套（fallbackEnd = DATE_ADDED）。舊的匯入紀錄沒有原檔資訊，維持原樣。單元測試 `ImportTimeTest`。

- **手錶改成左右滑三頁（2026-11-18）**：HorizontalPagerScaffold＋HorizontalPager＋AnimatedPage，底部頁點指示。① 錄音（主頁，不捲動：logo、狀態、中央大圓鈕）② 飲食（綠色碗鈕＋外圈今天熱量/目標進度環，超標變橘）③ 最近（可捲動：用手機錄音、重送、最近 5 筆摘要 TitleCard）。錄音中仍是不能滑走的全螢幕 RecordingScreen；停止後回到原本那頁。新協定 `PATH_FOOD_TODAY`（手機→手錶，"已吃/目標/餐數"）：手機在手錶查詢（CMD_QUERY）和每次飲食記錄完成時推送（`WatchNotifier.broadcastFoodToday`）；手錶存在 prefs `food_today`（附當天 0 點，跨日自動歸零）。手錶摘要改存最近 5 筆（prefs `summaries`）。已在 Wear OS 模擬器驗證兩種主題、三頁、飲食錄音開始/停止；2026-11-19 在 Watch Ultra 實機驗證：三頁顯示正常、手錶開啟時收到手機推來的熱量（跨午夜正確歸零 0/2000/0）；非零熱量的同步路徑尚待下次飲食記錄時確認。
- **手錶改為兩頁（2026-11-19，取代上面的三頁）**：① 錄音頁＝所有錄音都在這頁：中央大圓鈕＝手錶錄音（自繪 WatchGlyph：錶面＋錶帶＋錄音點）、左小鈕＝飲食記錄（外圈今天熱量進度環，下方顯示「N 大卡」）、右小鈕＝用手機錄音（自繪 PhoneGlyph：手機＋錄音點）；② 摘要頁＝重送（有待傳時）＋最近 5 筆摘要（TitleCard，日期在 subtitle）。元件：`RecordPage`、`SideAction`、`SummaryPage`。已在 Watch Ultra 實機驗證兩頁與手錶錄音開始/停止。
- **手錶看摘要明細（2026-11-19）**：摘要頁點卡片 → `DetailScreen`，手錶送 `PATH_DETAIL_REQ`（payload = 錄音 id），手機 `WatchNotifier.sendDetail` 回 `PATH_DETAIL`（JSON：id/title/status/markdown/durationSec/createdAt，報告套用說話者名字，>80 KB 截斷）。手錶把 Markdown 轉成小塊（`reportBlocks`：段落標題、項目符號、表格每列一張小卡；只有「無」的段落略過），整理好的明細存 `files/details/<id>.json`，沒連手機也能看；向右滑回摘要頁（BackHandler）。手機 manifest 加 `/wristai/detail` message filter。
- **錄音時間戳記與報告時間分開（2026-11-19）**：`MeetingSummary` 加 `recordedAt`、`durationSec`（`sendSummary` 從 Meeting 補上）。手錶摘要卡顯示「錄音 M/d HH:mm · 長度」；明細頁兩行「錄音 M/d HH:mm:ss · 長度」「報告 M/d HH:mm」。舊摘要沒有錄音時間先顯示「整理於」，打開明細後自動補上。
- **手錶摘要清單精簡（2026-11-19）**：清單每筆只顯示標題＋錄音時間戳記（Wear `Button`，飲食記錄有碗圖示），摘要文字與完整報告點進去（`DetailScreen`）才顯示。
- **錄音鍵一律用紅點（2026-11-19）**：手機 `RecordDot`（白框紅點，Components.kt）用在「開始手機錄音」「記錄這一餐」按鈕（`GradientButton(recordDot = true)`）與主頁「開始錄音 / 記錄飲食」磚，不再用播放三角形；手錶的手錶 / 手機圖示中間的點改紅色。
- **手錶摘要頁改用手機的錄音清單（2026-11-19，取代「最近 5 筆摘要」）**：滑到摘要頁就送 `PATH_LIST_REQ`（/wristai/detail/list_req），手機 `WatchNotifier.sendList` 回 `PATH_LIST`：最近 40 筆 [{id,title,recordedAt,durationSec,kind,status}]（kind = watch/phone/food/call/import；status = DONE/整理中/錄音中/失敗/已存錄音機）。手錶存 prefs `recordings`，依「今天 / 昨天 / M/d 週X」分組，每列＝來源圖示＋標題（2 行）＋「HH:mm · 長度」（未完成加狀態），點了才開 `DetailScreen`。手機每送出一筆摘要也會順便推清單。
- **錄音起訖時間＋左右滑返回（2026-11-19）**：手機 `recordingRange(m)`（HomeScreen.kt）＝「yyyy/MM/dd HH:mm:ss – HH:mm:ss（長度）」，結束＝開始＋長度（最後錄到的時間），跨日會寫結束日期；詳情頁標題下顯示「錄音 起 – 訖（長度）」，分享的報告用 `withRecordingTime` 在標題下加「錄音時間：…」（匯入的再加匯入時間）。手錶明細頁顯示「錄音 M/d HH:mm:ss – HH:mm:ss」與「長度 · 報告時間」；明細頁往左或往右滑（橫向 >56dp）都回到清單（`detectHorizontalDragGestures`，系統返回手勢也照舊）。
- **手錶用詞與時間格式（2026-11-19）**：摘要頁標題改為「報告書」；手錶所有時間戳記一律帶兩位數年份（`stamp()` = yy/M/d HH:mm，分組標題「今天 26/11/19」「昨天 26/11/18」「26/11/17 週一」）。
- **報告書可搜尋 / 依月份 / 分類 / 分頁（2026-11-19）**：`PATH_LIST_REQ` payload 改成查詢 JSON {q, kind(all/rec/food), month("2026-11"), offset, limit(≤60), key}，手機 `sendList` 回 {key, total, offset, months:[{ym,count}], items}。關鍵字以空白分隔、每個都要出現，比對標題＋報告＋逐字稿＋說話者名字（在手機端做）。手錶：標題列「🔍 報告書 📅」（`HeaderIconButton`），🔍 開 Wear 標準輸入（`androidx.wear:wear-input` RemoteInputIntentHelper：語音 / 注音鍵盤 / 手寫），📅 切換月份清單（每月幾筆），類別膠囊 全部 / 錄音 / 飲食，篩選中顯示「「關鍵字」· 26年11月　共 N 筆 · 點此清除」，一次載入 30 筆、底部「顯示更多（還有 N 筆）」。各查詢結果依 key 存在 `WatchState.lists`，預設清單存 prefs。返回手勢先關月份模式 / 清除篩選。實機驗證：月份、飲食篩選、搜尋「x」找到 3 筆（含報告內容）、返回手勢；「顯示更多」因目前只有 14 筆尚未實測。
- **錄音 GPS 戳記（2026-11-19）**：shared `GeoFix`（lat/lon/accuracy/at/place，`current()` 同時問融合 / GPS / 網路定位、HIGH_ACCURACY、最多 30 秒，拿不到就用 10 分鐘內的最後位置）。手錶：開始錄音時用手錶 GPS 定位，存 `pending/<id>.geo`，送 `PATH_GEO`（/wristai/geo）給手機，送不出去會在 sendPending 補傳。手機錄音：PhoneRecordingService 開始時定位。兩邊錄音服務在有定位權限時加 `FOREGROUND_SERVICE_TYPE_LOCATION`（manifest microphone|location＋FOREGROUND_SERVICE_LOCATION），螢幕關了也能完成定位。手機存在會議資料夾 `geo.json`（`MeetingStore.saveGeo` 會用 Geocoder 反查地名）。顯示：手機詳情頁「地點 …（±N m）›」點了開地圖；分享報告加「錄音地點：… 地圖連結」；手錶明細頁「📍 地名」；報告書搜尋也比對地名；AI 提示的錄音時間後面加「錄音地點：…」。權限：手錶在錄音時一併請求；手機在第一次按開始錄音時請求一次（`rememberRecordStarter`，拒絕也能錄）。Wear 模擬器實測 4 秒拿到 GPS 並存檔；實機尚待使用者授權後驗證。
- **GPS 以聯動手機為主要來源（2026-11-19）**：手錶開始錄音 → 送 `PATH_GEO_REQ`（/wristai/geo/req，payload = 錄音 id）→ 手機 `GeoFix.current`（20 秒）存 `geo.json`（source = "phone"）並回 `PATH_GEO_ACK`（"id|1/0"）。手錶等回報最多 30 秒；手機連不上 / 回 0 / 沒回，才用手錶 GPS（source = "watch"）。`MeetingStore.saveGeo`：已有手機定位就不讓手錶的蓋掉。手機錄音一樣用手機定位。手錶錄音時手機 App 多半在背景，要「一律允許」（ACCESS_BACKGROUND_LOCATION）才拿得到 → 設定頁新增「錄音地點」區塊：顯示目前狀態（已開啟 / 只在使用時 / 未開啟），按鈕「允許定位」→「改成「一律允許」」（系統權限頁由使用者選）。注意：上架 Google Play 時背景定位需要在 Play Console 說明用途。實機待使用者授權後驗證。
- **GPS 實機驗證（2026-11-19）**：手機開「一律允許」後，手錶錄音（20261119_011900）由手機定位：source = phone、±13 m、開始錄音後約 1 秒取得；手機詳情頁與手錶明細頁都顯示地點。地名組法改為 `MeetingStore.placeName`：去重（忽略大小寫與空白）、中文直接相連、外文用「, 」分隔（單元測試 `PlaceNameTest`）。
- **說話者名字與摘要「無」（2026-11-19）**：①名字規則放寬：自我介紹、別人稱呼、職稱/稱謂（王經理、李老師、媽）、新聞署名都可當名字；判斷得出錄音者就寫「本人」；完全沒線索才寫「未知」（單段與長錄音分段提示都改）。手機報告的說話者卡片：「未知」等空白欄位不顯示，卡片可點來命名（「＋ 命名」/「改名」，沿用逐字稿的改名對話框，`ReportView(names, onRenameSpeaker)`）。②摘要常被寫「無」：原因是 SUMMARY 行已先寫過，模型以為「## 摘要」是空章節。提示改為「3～5 句、不可寫無」；`fillEmptySummary` 在解析時若摘要仍是「無」就用 SUMMARY 行補上（單元測試 `SummaryFillTest`）。舊報告沒存原始輸出，無法自動補，摘要是「無」時改顯示「這份報告沒有摘要，按上方「重新產生」可以補上」。重新產生驗證尚未做（手機鎖屏）。
- **報告基本資料、AI 欄位（2026-11-19）**：報告分頁最上面「基本資料」卡（`ReportFacts`）：時間（起 – 訖、長度）、地點（點了開地圖）、來源、AI、匯入時間；資料來自錄音本身，舊報告也有。不顯示 GPS 來源（使用者要求）。`Meeting.aiModel` 在四條產生路徑（單段 / 長錄音 / Claude / 飲食）完成時記錄（Gemini 的 `lastModel`），`aiModelLabel` 轉成「Google Gemini 3.8 Flash」等；舊報告顯示「未記錄（舊報告）」；分享報告加「報告整理：…」。實機驗證：手機錄音 20261119_013229 記到 gemini-3.5-flash-lite（3.8 忙碌時退回）、摘要完整、地點 Phnom Penh, Khan Sen Sok。
- **搜尋優化（2026-11-19）**：新 `SearchIndex`（手機錄音頁與手錶報告書共用）：可搜標題、日期（2026/11/19、11/19、11月19日）、來源、地點、說話者名字（套用改名）、報告、逐字稿；有快取（檔案沒變不重讀）；空白分隔多關鍵字、全部要出現、順序不拘、不分大小寫。手機錄音頁：打字停 250ms 才搜、「找到 N 筆」、依月份分組（「2026年11月 · N 筆」）、每筆顯示在哪找到＋前後文並標亮關鍵字（`SearchIndex.snippet`）。單元測試 `SearchIndexTest`。
- **多家 AI 引擎（2026-11-19）**：設定頁「AI 引擎」三種模式（`ai/AiConfig.kt`）：Gemini 一站式／組合式（語音辨識＋報告模型，可混搭）／只用 Galaxy AI。語音辨識（`ai/Stt.kt`）：①阿里百煉 Fun-ASR（getPolicy → 上傳 OSS 臨時空間 oss:// → 非同步任務 diarization_enabled → 查詢 → 下載結果 JSON；區域 intl 新加坡 / cn 北京，金鑰不通用；模型預設 fun-asr，可改）②科大訊飛錄音文件轉寫（raasr.xfyun.cn/v2/api upload＋getResult，signa = Base64(HmacSHA1(secret, MD5(appId+ts)))，roleType=1）③OpenAI（gpt-4o-transcribe-diarize、diarized_json、chunking_strategy=auto，25MB 上限 → 每段 85 分）。報告模型（`ai/Llm.kt`）：OpenAI 相容 chat/completions 一套搞定 通義千問（dashscope(-intl)/compatible-mode/v1，qwen-plus）、訊飛星火（spark-api-open.xf-yun.com/v1，Bearer APIPassword，4.0Ultra）、Meta Llama（api.llama.com/compat/v1，端點可改）、OpenAI GPT（gpt-5-mini）；Claude 走官方 Java SDK（`ReportGenerator.chat`）。模型名稱都可在設定改。流程（`ai/Pipeline.kt`）：依服務上限切段（Fun-ASR 110 分、OpenAI 85 分、訊飛 4.5 小時）→ 進度與排隊中的任務編號存 `stt_state.json`（WorkManager 10 分鐘上限，下次接著做；重新產生時同家同模型沿用逐字稿）→ 逐字稿「[mm:ss] 說話者A：…」（每段代號重編並提示 AI 合併）→ 報告（`GeminiReportGenerator.TEXT_REPORT_PROMPT`，跟 Gemini 同章節；超過模型字數上限就先分段筆記再合併）。飲食記錄也支援（`FoodLog.TEXT_PROMPT`）。Meeting.aiModel 存「語音辨識模型|報告模型」，報告 AI 欄位顯示兩段。單元測試 `AiProvidersTest`（依官方文件範例格式解析）；測試加 `org.json:json`。尚未用真實金鑰實測任何新服務商（需使用者自行申請金鑰）；訊飛 getResult 文件寫 GET/POST 不一致，程式先 POST、405 再 GET。
- **手機 UI 檢查修正（2026-11-21，封面螢幕 904×2316）**：AI 引擎選項改 FlowRow 換行（原本橫捲，第三個選項看不到）；模型欄標籤改「模型（留空用預設）」＋灰色預設值提示；Gemini / Claude 金鑰打了就存；報告表格只有「無」時顯示一行淡色「無」不再是空卡片；今天錄音時長不到 1 分鐘顯示秒（21s）；熱量格改「0/2000」＋「大卡」、StatTile 標籤一行、長數字縮小字；清單日期今年省略年份（`shortWhen`）；飲食清單營養素不在數字中間斷行。手錶也檢查過：錄音頁、報告書（清單、日期分組、搜尋輸入）、明細頁都正常；報告書類別膠囊縮小，「飲食」不再被圓形螢幕切掉。
- **AI 處理步驟視覺化＋中斷（2026-11-21）**：Meeting 加 `steps`、`step`、`stepDetail`、`stepStartedAt`、`processStartedAt`、`processEndedAt`。Worker 開始時 `plan()` 依模式排出步驟：Gemini 短錄音「接收錄音→(存入錄音機)→上傳音檔→AI 聆聽整理」、Gemini 長錄音「…→分段分析→整合報告」、組合式「…→語音辨識→報告整理」、飲食「接收錄音→上傳音檔/語音辨識→估算熱量」；各步 `stepTo()`、完成 `finishSteps()`。Gemini `generate(onListening=)` 在上傳完成後回呼。詳情頁 `ProcessSteps`（ui/ProcessSteps.kt）：完成打勾、進行中閃爍＋這步秒數＋說明、失敗打叉、中斷黃色停止方塊；標題列總經過時間；清單狀態膠囊顯示目前步驟名；基本資料加「耗時」。「中斷處理」按鈕：`ProcessMeetingWorker.cancel()` 取消 unique work、標 FAILED＋error = `CANCELED`（「已手動中斷處理」），顯示「已中斷」、按「重試」接著做；worker 的 catch 遇到 isStopped 不覆寫狀態。實機驗證：步驟即時更新、中斷後維持已中斷、失敗卡顯示「「AI 聆聽整理」這一步失敗」。完成狀態與耗時列因當時 Gemini 連線逾時未驗證。

## iOS 版（iPhone + Apple Watch，2026-11-22，Mac mini）

計畫與 Android 對照見 `交接/IOS_PORT.md`。程式在 `ios/`（Xcode 27.2，iOS 17+ / watchOS 10+）：`Dylan`（iPhone）、`DylanWatch`（手錶）、`Shared`（協議、配色、logo）。用 Xcode 開 `ios/Dylan.xcodeproj`：跑 iPhone 選 scheme **Dylan**，跑手錶選 **DylanWatch**（選錯 scheme，另一種裝置會顯示「平台不符」）。

| 項目 | 狀態 |
|---|---|
| 里程碑 1：手錶錄音（16kHz AAC，每 5 分鐘一段）→ 手機收齊接成 audio.m4a | ✅ 模擬器 |
| 手錶等手機「存好」的確認才刪檔（`/wristai/seg/ack`）；沒確認會重送 | ✅ 模擬器 |
| 手錶被打斷 / 收音停住自動恢復、熄屏續錄 | 🟡 已寫，要真機驗證 |
| UI 照 Android：手機四分頁、主頁、錄音清單、詳情（播放器、報告 / 逐字稿）、設定；手錶三鍵正三角＋報告書頁 | ✅ 模擬器 |
| 外觀：深色 / 淺色 / 水墨 / 自動；手錶跟手機的水墨（applicationContext `/wristai/theme`） | ✅ 模擬器 |
| AI 引擎依用途選（`AiCapability`，2026-11-22 使用者決定）：錄音報告 Gemini（分說話者）；Apple 不分說話者 → 當輔助、即時預覽、隱私模式、飲食 | 偵測 ✅（設定頁分「錄音報告 / 輔助 / 飲食」顯示） |
| Apple 引擎（`AppleAI`）：SpeechTranscriber 逐字稿；私有雲 / 裝置端模型整理（長的分段）；飲食用 `@Generable` 結構化營養 | 語音 ✅ Mac 實測（53 秒 1.3 秒）；整理與飲食 ❌ 這台 Mac 與模擬器都沒有 Apple 模型，要真機 |
| 飲食記錄：手錶「飲食」鍵（id `food_`）→ Apple 優先、Gemini 備援（照抄 Android FoodLog.PROMPT）→ 飲食分頁、主頁熱量格、詳情營養卡 | ✅ 模擬器（Gemini：牛肉麵＋燙青菜＋大杯半糖珍奶 → 1150 大卡；手錶飲食鍵整條流程） |
| 即時預覽（Gemini 跑的同時先出 Apple 逐字稿）、Apple 輔助（沒金鑰 / Gemini 失敗改用 Apple） | 🟡 已寫；模擬器沒有語音模型不會觸發，要真機 |
| 隱私模式（設定頁「只在手機上處理」，一律 Apple、不上傳） | ✅ 模擬器（沒有 Apple 語音時清楚報錯，不會上傳） |
| **自架引擎（使用者自己的 Mac）**：`local-ai/`（FunASR 分說話者＋Qwen3-8B on MLX），App `LocalAI.swift`；有設定時錄音報告優先用 Mac，連不到改 Gemini → Apple | ✅ 模擬器：53 秒對話約 45 秒、說話者正確；手錶 → 手機 → Mac → 手錶「報告完成」；Mac 關掉時 1 秒內改用 Gemini |
| **自架模型可切換**：設定頁「語音辨識」FunASR / Breeze-ASR-26（台語）、「報告模型」Qwen3-8B / SARC 台語 12B（GGUF），也可在 Mac 的 config.json 自己加；`/v1/models`、`/v1/config` | ✅ 各組合在模擬器＋curl 都跑過；換模型時 App 顯示載入中，記錄上標示用了哪組模型。台語實錄準確度未測 |
| 里程碑 2：Gemini 報告（提示詞照抄 Android，3.8-flash → 3.5-flash-lite 備援），金鑰存 Keychain | ✅ 模擬器（53 秒兩人對話 → 7 秒出報告，說話者名字正確） |
| 背景處理：上傳與 generateContent 交給系統背景傳輸（`GeminiJobs`），鎖屏 / App 在背景 / 被系統關掉都會完成 | ✅ 模擬器（鎖屏、殺 App 都測過） |
| 完整流程：手錶錄音 → 手機（鎖屏、App 沒開）→ 背景 Gemini → 手錶「✓ 報告完成」 | ✅ 模擬器 25 秒 |
| 真機（2026-11-23）| ✅ iPad Pro 11 吋第 2 代（iPadOS 27.2）：安裝、手機錄音 → 固定 IP → 大D的主機出報告；iPhone 15 Pro Max（iOS 26.7）：安裝、手機錄音 → Gemini 報告。手錶真機未測 |
| 手機 / iPad 錄音、匯入音檔 / 影片 / 文字、從別的 App 分享進來、錄通話（畫面廣播只留聲音）、商用 / 科技介面模式、iPad 全螢幕兩欄版面、來源顯示裝置名字＋型號 | ✅（通話錄音尚未實際通話測試）。**給 Android 的完整總結：`交接/IOS_TO_ANDROID.md`** |

注意事項：
- **模擬器的手錶傳檔是壞的**（Xcode 27.2）：`transferFile`、`transferUserInfo` 會被轉成沒附件的訊息、手機的 wcd 直接丟掉，只有 `sendMessage` 會到。所以模擬器上（`#if targetEnvironment(simulator)`）分段改成切 32KB 用 sendMessage 傳、手機拼回原檔；真機仍用 transferFile。
- **這版 Xcode 沒有獨立的 Simulator App**，Claude 的模擬器面板也只顯示 iPhone；手錶畫面用 `xcrun simctl io <watch> screenshot` 看，或在 Xcode 用 DylanWatch scheme 執行。
- **模擬器沒有語音辨識模型**（`SpeechTranscriber.supportedLocales` 是空的），設定頁顯示「繁中語音辨識：不支援」是正常的；Mac 上實測 zh-TW 支援。
- 測試用開關（只在 Debug）：手錶 `-autoRecordSeconds N` 自動錄 N 秒；手機 `-processId <錄音id>` 啟動就分析；手錶分段長度可用 UserDefaults `segment_seconds` 改短（測完刪掉）。
- 強制關閉 App（在 App 切換器滑掉）時 iOS 會取消背景傳輸，下次開 App 會自動重新分析。
- 測試用開關（只在 Debug）另有：手錶 `-autoRecordFood YES` 讓自動錄音變成飲食記錄；手機 `-localToken <存取碼>` 直接存自架 Mac 的存取碼（模擬器剪貼簿不能用）。
- **大D的主機（自架 Mac）**：安裝 `bash local-ai/setup.sh`，說明見 `local-ai/README.md`；**連線與維護見 `交接/HOST_CONNECT.md`**。服務登入時自動啟動（LaunchAgent `com.dylan.localai`），存取碼在 `~/dylan-local/config.json`（不進 repo）。背景傳輸遇到連不到的主機不會失敗、只會一直等，所以送出前先做 5 秒的 health 檢查；Mac 用自己的背景 session，總時限 1 小時。
- 還沒做：手錶報告書清單 / 明細、手錶今日熱量環（`/wristai/food_today`）、長錄音分段分析（目前太長只會提示逐字稿被截斷）、GPS、搜尋、組合式引擎、處理步驟視覺化、說話者改名。

## Android 跟上 iOS（2026-11-23，依 `交接/IOS_TO_ANDROID.md` 的高優先項目）

- **大D的主機**（`ai/LocalHost.kt`）：跟 iOS `LocalAI.swift` 同一組 API（`/v1/health`、`/v1/models`、`/v1/config`、`/v1/process`）。位址存設定檔，存取碼用 Android Keystore（AES-GCM）加密後才存；`usesCleartextTraffic=true`（主機只有 http）。路由（`ProcessMeetingWorker.tryLocalHost`）：有設定就優先（錄音、飲食都是），先做 5 秒 health；回應格式跟 Gemini 一樣，直接用 `GeminiReportGenerator.parse`。失敗時：有別的引擎（組合式 / Gemini / 錄音機）就把原因寫進 `Meeting.engineNote`（「…。這次改用 X。」）再交給原本的路由；沒有就標失敗。處理中升成前台工作（長錄音可能超過 10 分鐘）。步驟「上傳到大D的主機 → 大D的主機整理」。`aiModelLabel` 認 `local-` 開頭：「大D的主機：FunASR ＋ Qwen3-8B」。`AiConfig.canReport` 有主機就算可以產生報告（被改用錄音機的記錄可以按「產生 AI 報告」再給主機）。
- **設定頁**：最上面「介面模式」商用 / 科技（`ui/UiMode.kt`，存 `ui_mode`）；「大D的主機」卡（`ui/LocalHostSettings.kt`）：位址、存取碼（畫面只顯示「已設定」）、測試連線、清除；科技模式多主機模型選單（選了打 `/v1/config`，每 3 秒查 `/v1/models` 直到載入完）。系統狀態：有主機就是綠燈；手錶那行商用模式只在有連線時顯示。
- **錄音清單改版**（`ui/RecordRow.kt`）：來源圖示（手錶 / 手機 / 通話 / 匯入）、標題＋右上 HH:mm、一行摘要（報告「摘要」段，`summaryOf`）；沒報告時「來源 · 長度」；狀態膠囊只在處理中 / 失敗；依「今天 / 昨天 / 11月20日 週五」分組（不是今年加年份）；長按 → 打開 / 刪除（確認「刪除後無法復原」）；長度「16 秒 / 2 分 / 1 小時 5 分」（`humanDuration`）。科技模式：摘要兩行＋細節行（來源 · 長度 · AI · 耗時）。
- **主頁**：科技模式多一行「AI：目前的引擎」；手錶膠囊商用模式只在有連線時顯示。
- **基本資料**：AI 兩種模式都顯示；耗時、編號、引擎切換原因只在科技模式。還沒有報告時，`engineNote` 兩種模式都顯示在詳情頁。
- 測試：`ListFormatTest`（摘要、長度、日期分組）、`AiLabelTest` 加主機名稱與位址整理。模擬器用假主機（照 API 回固定報告，`adb reverse tcp:8765`）實測：設定 → 測試連線 → 換模型 → 手機錄音 → 主機出報告；主機關掉 → 改用錄音機並寫原因 → 主機開回來按「產生 AI 報告」成功；商用 / 科技切換；長按刪除。**還沒有接真正的大D的主機（Mac mini）測**，需要使用者在手機設定填位址與存取碼。
- IOS_TO_ANDROID.md 的中優先項目（匯入文字檔、分享進來、錄線上通話、裝置名字＋型號、Fold5 展開兩欄、主機模型以外的 meta 欄位）還沒做。

## Android：大D的主機配對（2026-11-23，跟 iOS 的 QR / 密碼配對一樣）

- `ai/LocalHost.kt`：`pair(url, password | code)` 打 `POST /v1/pair`（不帶存取碼，送裝置名「名字（型號）」，`deviceLabel` / `modelName`）→ 存位址、這台自己的存取碼（Keystore 加密）、裝置 id；`parseLink` / `pairLink` 解析 `dylan://pair?url=&lan=&code=`，先試 url，**連不到**（`Unreachable`）才試 lan，主機回錯誤就直接顯示；`devices()`、`revoke(id)`、`setPassword()`、`unpair()`（通知主機作廢這台，連不到也清本機）。手動貼主存取碼時沒有裝置 id。
- 設定頁「大D的主機」卡（`ui/LocalHostSettings.kt`）：還沒連 →「掃描主機上的 QR 碼」（Google Play 服務的掃碼畫面 `play-services-code-scanner`，不用相機權限）或填位址＋配對密碼；科技模式另有「進階：直接貼主存取碼」。已連上 →「已連上大D的主機」、測試連線、取消配對、配對密碼設定 / 更換；科技模式多模型選單與「已配對的裝置」（配對 / 最後使用時間、QR / 密碼，可個別取消，「這台」等於取消配對）。
- `dylan://pair` 連結：MainActivity intent-filter（VIEW、BROWSABLE、scheme dylan、host pair）→ `PendingPair.link` → 切到設定頁自動配對。
- 測試：`PairLinkTest`（連結解析、重複位址、非配對連結、型號）。模擬器用 repo 的**真正** `local-ai/pairing.py` 做假主機實測：QR 連結（對外位址連不到 → 自動改區網位址）配對成功；密碼錯顯示「密碼不對」、對了配對成功；裝置清單、取消別台、取消這台（主機端作廢）；App 內更換密碼後新密碼可配對；用配對拿到的存取碼送錄音、主機出報告。**未測**：真的用相機掃 QR（模擬器沒辦法）、接真正的 Mac mini 主機。

## Android：辨識語言＋錄音音量條（2026-11-24，IOS_TO_ANDROID 第 12、13 項 / 3b、3c 節）

- **辨識語言**（`SpeechLang.kt`）：國語 `zh`（預設，舊資料＝國語）/ 台語・國台語 `nan`，設定 `speech_lang`，Compose 狀態（主頁、錄音頁的選擇器同步）。`Meeting.lang` 在建立錄音時存當下的選擇（手機錄音、手錶錄音、長錄音分段、匯入）。大D的主機送 `X-Lang`（文字輸入不帶）；Gemini 在 `nan` 時提示詞加台語說明（跟 iOS 一字不差，`GeminiReportGenerator(note=)`，短錄音與長錄音分段都加）。
- 畫面（`ui/LangAndLevel.kt` 的 `LangPicker`）：主頁錄音鍵上方、「錄音」分頁手機錄音卡、錄音詳情頁（標題區下方）。詳情頁已有報告時換語言 → 確認「改用「X」重新產生？」（台語提醒較慢）→ 更新 lang 並重新產生；還沒有報告就只改 lang。錄音中的卡片顯示「手機錄音中 · 台語／國語」。
- **音量條**（`AudioLevel.kt`＋`LevelMeter`）：`PhoneRecordingService` 的 AudioRecord 迴圈每段 PCM `AudioLevel.feed`，湊滿約 85 ms 算一次 RMS → 一根柱，留 56 根；高度 `((dB+52)/44)` 夾 0…1 再平方；畫的時候除以最近最大值（至少 0.3）×0.92；左右對稱、越新越亮、太大聲最新 6 根琥珀色。狀態：收音正常 / 聲音太大（峰值 >0.97 後 1.2 秒）/ 幾乎沒有聲音（4 秒都 < -45 dB）；科技模式顯示 dB。Android 沒有 iOS 的「收音中斷」狀態（錄音被打斷時目前會直接停止）。手錶錄音不顯示。
- 順手修：手機錄音中的狀態原本寫「手錶錄音中」「手錶正在錄音」，改成依來源顯示「手機」。
- 測試：`LangLevelTest`（語言代碼、台語提示、dB 刻度、每 85 ms 一根、太大聲）。模擬器＋假主機：主頁選台語 → 錄音卡顯示「台語」與音量條（模擬器麥克風沒聲音，顯示「幾乎沒有聲音」-60 dB）→ 主機收到 `X-Lang: nan`；詳情頁改國語 → 確認 → 重新產生，主機收到 `X-Lang: zh`、meta 存 `zh`。**未測**：真機有聲音時柱子的動態、真正主機的 Breeze-ASR-26。

## Android：設定 →「關於與授權」（2026-11-24）

- `ui/AboutScreen.kt`（設定頁最下面「關於與授權」按鈕）：AI 內容免責、開放原始碼套件（依授權分組、可展開看清單）、Apache 2.0 / MIT 全文、各套件 NOTICE、Google 服務（Play 服務、ML Kit 條款連結）、雲端 AI 服務（Gemini / Anthropic / OpenAI 條款連結；百煉、訊飛、Meta 只列名稱）、大D的主機的模型（連到原始頁面）、商標說明。
- 授權資料在 `app/src/main/assets/licenses/`，由 `python tools/gen_licenses.py` 從 Gradle 實際打包的套件產生（讀 POM 授權、從 jar / aar 取 NOTICE 與 Apache 全文；兩個 MIT 套件沒附全文，腳本照 POM 的著作權人寫標準 MIT 條文）。**加 / 升級套件後要重跑**。目前 161 個套件：Apache 2.0 150、Android SDK License 5（Play 服務）、ML Kit 條款 4、MIT 2（slf4j、standardwebhooks）。build.gradle 的 packaging 會排除 META-INF/LICENSE*、NOTICE*，所以要靠這頁附上。
- 更正：Anthropic Java SDK 是 Apache 2.0（不是 MIT）。
- **還沒確認授權**：FunASR 模型、Breeze-ASR-26（含 doggy8088 的 MLX 轉換）、SARC 台語 12B——頁面寫「依模型頁的授權」並連到原始頁面；商用前要逐一確認（特別是 SARC 是否有底層模型的使用條款與商用限制）。iOS 還沒有這一頁。

## Android：客語＋腔調（2026-11-24，IOS_TO_ANDROID 3b「客語」）

- `SpeechLang` 加 `HAK`（客語）；`HakkaDialect`：四縣 `sixian`（預設）、海陸、大埔、饒平、詔安、南四縣，設定 `hakka_dialect`。`Meeting.dialect` 在建立錄音時存（只有客語才存）。主機送 `X-Lang: hak` ＋ `X-Dialect`；Gemini 提示詞加客語說明（跟 iOS 一字不差，含腔調名）；主機模型名稱認 `hakka` →「客語 Whisper」。
- 畫面：`LangChooser`（主頁、「錄音」分頁）＝三選一＋下面一行說明，選客語時右邊「四縣腔 ▾」選單；錄音卡「手機錄音中 · 客語・海陸」；詳情頁選客語時多一行「辨識語言：客語・X腔」＋腔調選單，已有報告時換語言或腔調都要確認再重新產生（客語提醒比較慢、主機沒裝模型會改用 Gemini）。
- 測試：`LangLevelTest.hakka`。模擬器＋假主機（照目前真主機的行為：客語回「客語模型還沒裝好」）：選客語・海陸 → 錄音 → 主機收到 `hak` / `hailu` → 主機失敗 → 改用其他引擎並寫進 engineNote；meta 存 `lang=hak`、`dialect=hailu`。主機的客語模型授權是 CC BY-NC 4.0（只能非商業使用），還在等 Hugging Face 申請。

## Android：客語改用 Taiwan Tongues（2026-11-24，跟主機同步）

- 大D的主機的客語模型改成數位部 `adi-gov-tw/Taiwan-Tongues-ASR-CE`（Whisper large-v2，本機轉 MLX 8bit、不散布；TRAIL v0.1 授權，可商用但有使用限制，例如要標示 AI 產生內容）。主機的評估與決定見 `HOST_CONNECT.md`、`IOS_TO_ANDROID.md` 3b。台語仍用 Breeze-ASR-26、國語仍用 FunASR，沒有「自動」語言。
- Android 只改顯示：`aiModelLabel` 認 `taiwan-tongues` →「大D的主機：Taiwan Tongues ＋ Qwen3-8B」；客語提示文字改「數位部 Taiwan Tongues 模型」；「關於與授權」的主機模型清單加這個模型（授權 TRAIL v0.1）。X-Dialect 照送（Taiwan Tongues 沒有腔調提示，主機只把腔調放進報告提示詞）。

## 手錶（Wear OS）：辨識語言、音量條、AI 欄位（2026-11-24）

- **辨識語言跟手機同一個設定**：手錶錄音頁中間多一顆「國語 ▾」小膠囊 → 全螢幕清單選 國語 / 台語 / 客語（選客語後下面再選腔調）。手錶改 → `PATH_LANG_SET`（`/wristai/phone_rec/lang`，沿用手機的 message filter）→ 手機 `SpeechLang.set`；手機改或手錶開 App（`CMD_QUERY`）→ 手機推 `PATH_LANG`（`/wristai/lang`）。payload `zh` / `nan` / `hak|hailu`（`shared/SpeechLangs`）。手機不在時手錶記 `speech_lang_dirty`，下次傳錄音前（`PhoneLink.sendPending` 一開始）先補傳，所以手機建立這筆錄音時已經是新語言；手錶有沒傳出的修改時，手機推來的舊值不蓋掉、改把手錶的送過去。手錶錄音照舊在手機建立 Meeting 時存 `lang` / `dialect`。
- **音量條**：`AudioLevel` 從 app 搬到 `shared`（手機、手錶共用同一套刻度）。手錶 `RecordingService` 每段 PCM `feed`；錄音畫面在計時與停止鈕之間畫最近 24 根，下面一行在太大聲 / 幾乎沒聲音時改成提示。手錶遙控手機錄音時不顯示（音量在手機上看）。錄音畫面標題「錄音中 · 客語・海陸」。
- **報告書 / 明細**：手機的清單每筆多 `lang`（國語不帶），手錶清單第二行顯示「· 台語」；明細 JSON 多 `lang`、`ai`（`aiModelLabel`，整理好才有）、`note`（engineNote），手錶明細顯示「語言 …」「AI：大D的主機：…」，改用備援引擎時用琥珀色顯示原因。明細手機回了就不再顯示「正在取得」（原本固定等 8 秒）。
- 測試：`LangLevelTest.watchLangPayload`。Wear OS 模擬器（沒配對手機）：選台語、客語・海陸 → 存檔且標記未同步、重開 App 還在；錄音畫面音量條＋「幾乎沒聲音」；假資料的清單與明細顯示語言與 AI。**未測**：真手錶與手機之間的同步（模擬器沒配對）、真手錶有聲音時的柱子。iOS / watchOS 還沒有這些。

## Android：逐字稿語言標籤（2026-11-24，IOS_TO_ANDROID 3b「逐字稿語言標籤」）

- 逐字稿每一段說話者名字前一個小膠囊：國（灰 `TextMuted`）、台（綠 `Success`）、客（琥珀 `Warning`），淡色底＋細框。無障礙朗讀「國語」「台語」「客語海陸腔」（客語帶腔調）。依 `Meeting.lang`（舊資料＝國）。`SpeechLang.tag` / `tagLabel(dialect)`、`ui/ReportViews.kt` 的 `TranscriptView(langTag, dialect)`、`langTagColor`。
- 匯入的文字記錄（錄音資料夾有 `input.txt`）不標；Android 目前還沒有文字匯入，先照 iOS 的規則留著判斷。
- 標的是使用者選的辨識語言，不是逐句判斷（Breeze、Taiwan Tongues 都沒有台語／客語語言標記）。
- 測試：`LangLevelTest.transcriptTag`；模擬器看過國（灰）、客・海陸（琥珀、朗讀「客語海陸腔」）。

## 大D的主機：多人共用的工作佇列＋管理者（2026-11-24）

- **主機**（`local-ai/jobs.py`、`server.py`、`pairing.py`，說明見 `local-ai/README.md`「多人共用」）：`POST /v1/jobs` 送出就回工作編號，`GET /v1/jobs/<id>` 查排隊 / 結果，`DELETE` 刪。每台裝置輪流（不是先送先做）、每台最多 20 筆、工作存硬碟（重開接著做）、結果 24 小時沒拿就刪、預估等待時間會自己學。舊的 `/v1/process` 照樣能用（也走佇列），iOS 不改也不會壞。
- **管理者**：只有管理者能換模型、改配對密碼、管別台；一般裝置只看得到自己。原本配對的裝置都自動是管理者。
- **Android**（`LocalHost.submit/job/deleteJob`、`ProcessMeetingWorker.hostJob`）：新主機走佇列，舊主機（health 沒有 `jobs`）照舊 `/v1/process`。工作編號存在錄音資料夾 `host_job.txt`，Worker 被停掉再跑時接著查、不重傳；主機找不到這筆就重送一次；連不到超過 15 分鐘才改用別的引擎。處理步驟顯示「排隊中：前面還有 N 筆，約 X 分鐘」，手錶只在筆數變了才通知。做完再多兩步「主機刪除錄音」（主機回 `purged` 確認錄音與轉檔都刪了）、「傳回報告」（拿到後刪掉主機上的報告，顯示「主機上的報告也已刪除」）；舊主機也顯示這兩步。結果存在 `Meeting.hostCleanup`，報告「基本資料」多一行「隱私：大D的主機上的錄音與報告都已刪除」（沒確認到的會寫「24 小時內自動刪除」），兩種介面模式都顯示。「中斷處理」會通知主機丟掉這筆。設定頁：一般使用者看不到模型選單、配對密碼、別台裝置，多一行說明；管理者在裝置清單可「設管理者 / 改一般」。
- **驗證**：`jobs_test.py` 10/10；用 `fake_host.py`（真正的 server.py、假模型）跑 HTTP 測試全過（輪流順序、權限、舊端點）；Android 模擬器以一般使用者配對 → 兩台假裝置塞滿佇列 → 手機錄音顯示「排隊中：前面還有 1 筆，約 2 分鐘」→ 輪到後出報告；中斷處理後主機上那筆確實刪掉。**未做**：部署到真正的 Mac mini（要把 `jobs.py` 一起複製過去）、iOS 改用佇列與管理者介面。

## Android：Google 雲端硬碟備份與取回（2026-11-24）

設定頁「Google 雲端硬碟備份」：連結帳號（`drive.file`，只碰 App 自己建的檔案）→ 每筆錄音一個 zip 放在雲端硬碟「大D 錄音備份」資料夾（報告、逐字稿、meta、可選錄音 m4a）；自動備份（報告完成時，可只用 Wi-Fi）、立即備份（增量）、從雲端取回（只補手機沒有的，錄音解回 wav）。**要先在 Google Cloud 登記 OAuth 用戶端才能用**，步驟、指紋、限制、未驗證項目見 `交接/DRIVE_BACKUP.md`。

## 錄音編號加裝置代碼（2026-11-25）

新錄音編號 = `[food_|imp_|call_]yyyyMMdd_HHmmss_<裝置代碼>`，例 `20261125_001317_gt24`。裝置代碼是每台裝置（手機、手錶各一）第一次用時隨機產生的 4 碼（shared `RecordingIds`，存在 prefs `dylan_ids`）。目的：多台裝置共用 Google 雲端硬碟備份時不會撞號互相覆蓋。舊編號照用；`RecordingIds.timeOf` 新舊都認得（SegmentAssembler 用它推錄音時間）。手錶分段檔名用 `__` 分隔，不受影響。單元測試 `RecordingIdsTest`。iOS 之後也要用同一格式。


## iOS 跟上：佇列、管理者、裝置代碼、飲食語言、「檔案」分頁（2026-11-25，Mac mini）

- **大D的主機已部署**新版（`server.py`、`pairing.py`、`jobs.py`），`jobs_test.py` 10/10；真主機用 `/v1/jobs` 跑一筆真錄音：排隊 → 完成（`purged=true`）→ DELETE。原本配對的兩台都自動是管理者。
- **主機小改**：`GET /v1/jobs/<id>?wait=秒`（最多 1500）會等到做完或逾時才回。iPhone 在背景只能用系統的背景下載任務，沒辦法每幾秒查一次，所以用長等待拿結果；不帶 `wait` 跟以前一樣馬上回（Android 不受影響）。
- **錄音編號**：`RecordingID.make(prefix:)` = `[food_|imp_|call_]yyyyMMdd_HHmmss_<4碼>`，代碼存在各自的 UserDefaults（iPhone、Apple Watch 各一組）。匯入改加 `imp_`；通話錄音（廣播擴充寫的資料夾名還是時間）收進來時改成 `call_…_<代碼>`。`RecordingID.date(of:)` 新舊格式都認得。
- **佇列**（`LocalAI`、`GeminiJobs`）：health 有 `jobs` → 背景上傳到 `/v1/jobs`，工作編號存 `host_job.txt`，用背景下載任務查 `?wait=20`（App 在前景）/ `?wait=1500`（背景）；App 被停掉 / 強制關閉後重開，有 `host_job.txt` 就接著查、不重傳；主機回 404 重送一次；連不到超過 15 分鐘改用 Gemini / Apple；做完 DELETE。分析中的說明顯示「排隊中：前面還有 N 筆，約 X 分鐘」。報告「基本資料」多「隱私」行（`Meeting.hostCleanup`，文字跟 Android `cleanupText` 一樣；舊主機也寫「都已刪除」）。刪除還在排隊的錄音會通知主機丟掉。
- **管理者**：health / devices 回 `admin=false` 時，設定頁不顯示配對密碼、模型選單、裝置清單，多一行說明；管理者在裝置清單（科技模式）可「設管理者／改一般」。
- **飲食語言**：飲食頁「記錄這一餐」上方 國語／台語・國台語／客語＋腔調（跟主頁同一個設定）；飲食詳情頁本來就能換語言重新產生；Gemini 飲食也帶台語／客語說明（同一個 prompt）。台語、客語的飲食不走 Apple 裝置上的模型（聽不懂）。
- **「檔案」分頁**（`FilesView.swift`）：摘要、雲端備份卡（目前寫「準備中」）、全部／錄音／飲食篩選、每筆大小；點一筆：打開、分享錄音檔（m4a）、只刪錄音檔（保留報告）、刪除整筆，刪除前都確認。底部五個分頁平分寬度。
- **驗證**：模擬器配真主機：匯入一段錄音 → `imp_20261125_003533_9pgp` → 主機佇列 → 完成 → 主機上那筆已刪、報告有「隱私」行；「檔案」分頁、只刪錄音檔、飲食頁語言選擇看過。**未做**：Google 雲端硬碟備份（要先在 Google Cloud 建 iOS OAuth 用戶端）；真機上背景長等待；Apple Watch 錄音的新編號只編譯過、沒實測。

## iOS 介面重新設計：主題 A 清晰／C 暖和日常、新分頁（2026-11-25）

設計稿（三個方向的比較，使用者選 A、C）：Claude 的設計畫布「大D 介面重新設計」。**Android 也要跟上**，數值照下面：

- **主題**（設定 → 外觀主題，兩個選項；舊的深色 / 淺色 / 水墨 / 自動先拿掉，舊設定值一律變「清晰」；手錶維持深色）：
  - **清晰**（預設）：底 `#F5F6F8`、卡片白、框線 `#E3E6EB`、字 `#101828` / 次要 `#5D6675`、重點藍 `#1F5BD8`（單色，不用漸層）、錄音紅 `#D0312D`、成功 `#1E7A4C`、警告 `#A35A00`；卡片圓角 16。
  - **暖和日常**：底 `#FBF8F4`、卡片白、框線 `#EDE6DD`、字 `#2B2622` / 次要 `#6E655D`、重點＝錄音 珊瑚紅 `#C4492C`、飲食 / 成功 鼠尾草綠 `#3E7A58`；卡片圓角 22。
  - 新主題的小標題不再用大寫等寬字；語言選擇改成灰軌道＋白色滑塊（iOS 分段控制的樣子）。
- **底部分頁**：今天｜資料庫｜（中間錄音鍵）｜飲食｜設定。中間鍵任何分頁一按就錄、錄音中變停止鍵、長按可選「記錄飲食」。「檔案」分頁移到資料庫右上角的「管理」（同樣的功能，用 sheet 打開）。
- **今天**：日期＋「今天」大標；一張「開始錄音」卡（紅色錄音鍵、辨識語言、飲食／通話／匯入三個小按鈕）；處理中（顯示排隊位置）；今天的記錄清單（時間、國／台／客 或「餐」標籤、標題、摘要；右上今日熱量）。錄音中卡片改成一般卡片底：計時、語言、音量條（重點色）、紅色停止鍵。
- 未做：錄音中的全螢幕畫面（設計稿 A 的第 2 張）、報告頁改成分頁（重點／逐字稿／待辦／資訊）、資料庫把飲食也合進來。模擬器麥克風這次打不開，錄音中卡片沒實際看到。

**Android 已跟上（2026-11-25）**：`ui/theme/Color.kt` 的 `ClearPalette` / `WarmPalette`（同上色碼），`ThemeMode` 只剩 清晰 / 暖和日常（舊值當清晰），`Brand.CardRadius` 16 / 22；手錶一律推 dark。底部分頁 `BottomNav.kt`：今天｜資料庫｜中間錄音鍵（長按「記錄飲食」）｜飲食｜設定；「檔案」分頁改成資料庫右上「管理」（route `files`）。「今天」= `DashboardScreen.kt`（開始錄音卡、處理中含排隊、今天的記錄＋今日熱量）。語言選擇改成灰軌道白滑塊（`Segmented`）；錄音中卡片改一般卡片＋紅色停止鍵。啟動畫面改淺色。未做的項目同 iOS。

**排布與配色分開（2026-11-25，使用者要求，Android 已做，iOS 要跟上）**：設定裡兩個獨立選項，任意組合。
- **排布**（`layout_mode`：`quick` 預設 / `overview`；名字照用途取，**不要叫新版 / 舊版**，之後還會加其他排布）：**快錄**＝今天｜資料庫｜中間錄音鍵｜飲食｜設定（檔案在資料庫「管理」）；**總覽**＝主頁｜錄音｜飲食｜檔案｜設定（主頁是問候、快捷方塊、今日統計、最新報告，錄音頁有手機錄音卡，選中分頁是漸層膠囊）。1.1.87 存的 `new` / `classic` 讀成快錄 / 總覽。Android：`LayoutMode`、`OverviewDashboard.kt`、`BottomNav.kt` 的 `OverviewBottomNav`。
- **配色**（`theme_mode`：`clear` 預設 / `warm` / `dark` / `ink`，兩行兩格選）：深色、水墨用原本的調色盤（深色有漸層，水墨標題用襯線字）；手錶：水墨→水墨，其他→深色。舊值 light / system 當清晰。卡片圓角：清晰 16、暖和 22、深色 / 水墨 20。
- **iOS 已跟上（2026-11-25）**：`LayoutMode`（`layout_mode`：`quick` / `overview`，`RootView.swift`；1.1.87 的 `new` / `classic` 啟動時換成新值）、`OverviewDashboard.swift`（原本的主頁原樣搬回）、`OverviewBottomNav`；設定頁「排布」（快錄／總覽）＋「配色」（兩行兩格）。總覽時資料庫標題是「錄音」、沒有「管理」（有「檔案」分頁）。手錶：水墨→水墨，其他→深色。模擬器看過 快錄＋暖和日常、總覽＋深色。

**設定「介面」整合（2026-11-25，使用者要求）**：原本分開的「介面模式」「排布」「配色」三個區塊合成一個「介面」卡，裡面三列：排布（快錄 / 總覽）、資訊量（商用 / 科技，原介面模式，存值不變 ui_mode）、配色（四格）；三個選擇各自獨立。放在系統狀態卡後面。iOS 照做。
- **iOS 已跟上**：設定頁一張「介面」卡（系統狀態卡後面），三列 排布／資訊量／配色；存值不變。

## 飲食同步到健康（1.1.90）

- 設定 →「健康同步」：一個開關「飲食同步到健康」，預設關。打開時跳系統授權（只要求「寫入營養」，不讀任何健康資料）。
- **Android**：寫 Health Connect（`HealthSync.kt`，`androidx.health.connect:connect-client:1.1.0`）。每筆飲食一筆 `NutritionRecord`：時間＝錄音時間、餐別（早/午/晚/點心）、名稱、熱量、蛋白質、碳水、脂肪；`clientRecordId` ＝ 記錄 id（重複同步是更新不是重複），刪除記錄也從健康刪除。觸發點在 `MeetingStore.update`（飲食變成 DONE 或營養改了）與 `MeetingStore.delete`。打開開關時與「同步過去的記錄」會補寫所有已完成的飲食。
- **Google** ＝ Health Connect 本身；**Samsung Health** 沒開放一般 App 直接寫入，靠 Samsung Health → 設定 → Health Connect 同步（卡片上有「開啟」按鈕帶過去）。
- **Apple 健康**：只在 iOS，用 HealthKit 寫 `dietaryEnergyConsumed`、`dietaryProtein`、`dietaryCarbohydrates`、`dietaryFatTotal`（同一個 HKCorrelation food，metadata 放記錄 id 以便更新 / 刪除）。設定卡片一樣叫「健康同步」，列出 Apple 健康；Android 卡片上 Apple 那列只寫「只在 iPhone 版」。
- 隱私說明頁：`HealthPrivacyActivity`（Health Connect 授權畫面的「privacy policy」連結會開它）。

- **iOS 已跟上**：`HealthSync.swift`（HealthKit，只要求寫入 4 種營養、`read: []`）。每筆一個 `HKCorrelation(.food)`，correlation 與四個樣本都帶 `HKMetadataKeySyncIdentifier`＝記錄 id、`HKMetadataKeySyncVersion`＝現在毫秒，`HKMetadataKeyFoodType`＝標題「：」後面；kcal＝0 不寫（之前寫過就刪）。觸發：`MeetingStore.save`（飲食變 DONE 或營養/標題/時間改了）、`MeetingStore.delete`。設定「健康同步」卡在「介面」卡後面（iOS 沒有飲食記錄區塊），列 Apple 健康 / Google 健康 / Samsung Health（後兩個寫「只在 Android 版（Health Connect）」），「同步過去的記錄」、「上次同步 M/d HH:mm · N 筆」。entitlement `com.apple.developer.healthkit`，`NSHealthUpdateUsageDescription` / `NSHealthShareUsageDescription`（繁中）。模擬器驗過：授權畫面只有寫入、補寫、重複同步是更新不是重複、刪除記錄健康也刪。真機簽章需要 App ID 有 HealthKit（Xcode 自動簽章會加；使用者自己按）。

## 飲食熱量改用食藥署資料（1.1.92）

- App 內建 `app/src/main/assets/nutrition/tfnd.json`（278 KB，2,122 種食物，每 100 克的熱量、蛋白質、脂肪、碳水、纖維、糖、鈉）。來源：衛福部食藥署「食品營養成分資料集」（政府資料開放授權條款－第1版，可商用、要標示來源；「關於與授權」→「內建資料」有寫）。更新：下載 ZIP 後跑 `python -I tools/gen_tfnd.py <zip>`（同一食物不同取樣月份會合併取平均）。
- 提示詞（`FoodLog.PROMPT` / `TEXT_PROMPT`）附上資料庫名稱清單（約 1.3 萬字），AI 把一餐拆成食材，每樣一行 `ITEM: 食物=…; 份量=…; 克=…; 對照=<清單完全相同的名稱或 無>; kcal=…; protein=…; carbs=…; fat=…`，油、糖、醬料另列一行。
- `FoodLog.finish`：對照名稱完全相同、而且跟 AI 自己估的熱量差在 0.4～2.5 倍內，才用資料庫數字（克數 × 每 100 克）；否則用 AI 的。App 自己產生「## 飲食內容」表格（多一欄「來源」：食藥署：名稱 / AI 估算）與「## 合計」，摘要改成「午餐約 X 大卡，蛋白質 Yg」。沒有 ITEM 行（舊格式、大D的主機目前的提示詞）就照舊。
- 大D的主機的飲食提示詞還沒改（Qwen3-8B 多 1.3 萬字清單會慢），之後再評估。
- iOS 要照做：同一份 tfnd.json、同樣的提示詞與 ITEM 格式、同樣的 0.4～2.5 倍檢查與表格。測試：`FoodDbTest`。

- **iOS 已跟上**：`ios/Dylan/Nutrition/tfnd.json`（同一份，複製過來；更新時兩邊一起換）、`FoodDB.swift`（`FoodDB.find` / `promptList`，`FoodLog.parseItems` / `finish`，同樣的完全相同名稱＋0.4～2.5 倍檢查、表格「來源」欄、合計、摘要）、`GeminiClient.foodPrompt`（有資料就用 `foodDBPrompt`，照抄 Android dbPrompt；舊版留 `legacyFoodPrompt`）、`MeetingStore.geminiReplied` 走 `FoodLog.finish`（大D的主機沒 ITEM 行 → 照舊）。Apple 裝置端模型（飲食用 `AppleAI.food`）沒有帶清單（1.3 萬字超過它的上下文），照舊 AI 估。設定最下面「內建資料」卡（iOS 沒有關於頁）。FoodDbTest 的案例用 Swift 跑過全過；真的 Gemini 飲食錄音還沒在 iOS 跑過。

## 拍照記錄飲食（1.1.93）

- 入口：快錄的中間錄音鍵長按 → 選單「說：記錄飲食」「拍：拍照記錄」「拍＋說：拍照再補一句」；飲食分頁「記錄這一餐」下面多一顆「拍照記錄（最多 3 張）」（兩種排布都有）。拍照畫面可以切換「只拍照 / 拍照＋口述」，相機或相簿，一餐最多 3 張。
- 照片：系統相機（FileProvider，不需要相機權限）或系統照片選擇器（不需要權限）。一律轉正、縮成長邊 768 px、JPEG 品質 80（約 60–120 KB），重新編碼順便去掉 EXIF（GPS）。存成記錄資料夾的 `photo_1.jpg`…（`FoodPhotos.kt`），Drive 備份自動包含。
- 只拍照：建一筆 `food_` 記錄，`source = "photo"`、長度 0，詳情頁顯示「拍照 時間」、不顯示辨識語言。拍＋說：照片先放 `FoodPhotos.pendingForVoice`，手機錄音開始時接進那筆飲食記錄。
- 處理：有照片一律走 Gemini（`gemini-3.8-flash` / `3.5-flash-lite`，免費額度就夠；768 以內一張約 258 token），照片用 `inline_data` 夾在請求裡，有錄音照舊上傳。大D的主機與組合式還看不懂圖片，有照片時不走。沒有 Gemini 金鑰 → 失敗訊息「照片辨識飲食需要 Gemini（免費）」。
- 提示詞多兩條：依照片估份量、照片與口述不同以口述為準；看到包裝「營養標示」就照標示算，「對照」填「營養標示」→ 表格來源欄寫「營養標示」，合計寫幾樣依營養標示。其他照樣對照食藥署資料。
- 詳情頁上方顯示照片（點一下全螢幕）。iOS 要照做（PHPicker / 相機需要 NSCameraUsageDescription）。

- **iOS 已跟上**：`FoodPhotos.swift`（縮圖：`UIGraphicsImageRenderer` 轉正、長邊 768、`jpegData(0.8)` 重新編碼不帶 GPS；`FoodPhotoSheet` 只拍照／拍照＋口述、相機＋`PhotosPicker`、最多 3 張；`FoodPhotoStrip` 詳情頁最上面、點一下全螢幕）。入口：快錄中間錄音鍵長按「說：記錄飲食」「拍：拍照記錄」「拍＋說：拍照再補一句」，飲食分頁「拍照記錄（最多 3 張）」。只拍照 source = photo、長度 0、沒有 lang，詳情「拍照 時間」、沒有辨識語言；拍＋說照片放 `FoodPhotos.pendingForVoice`，`PhoneRecorder.begin` 接進記錄（錄不了音就改成只拍照的記錄）。有照片一律 Gemini（只有照片時跳過上傳直接 generate，`generateBody` 夾 inline_data；免費 flash 模型），隱私模式或沒金鑰就失敗並寫原因。提示詞兩條、對照=營養標示 → 來源「營養標示」、合計寫幾樣依營養標示。NSCameraUsageDescription 繁中。模擬器驗過：相簿選 2 張 → 768 px、沒有 GPS；沒金鑰的失敗訊息；詳情照片與全螢幕。真的 Gemini 照片辨識、相機（模擬器沒有）、拍＋說（模擬器麥克風不能錄）還沒驗。
- **iOS 拍攝地點／錄音地點（跟 Android 4e3146d）**：iOS 之前完全沒有地點，這次一起補：`ios/Dylan/Geo.swift`（`GeoFix` 存記錄資料夾 `geo.json`，欄位跟 Android 一樣 lat/lon/accuracy/at/place/source；`GeoStore.save` 用 CLGeocoder 繁中反查，`placeName` 照 Android 去重與中外文接法；`GeoLocator` 用 CLLocationManager 要一次新定位、最多 20 秒，拿不到用 10 分鐘內的最後位置）。權限 NSLocationWhenInUseUsageDescription（繁中），第一次按錄音或打開拍照時問一次（`asked_location`），拒絕照樣錄 / 拍、只是沒有地點。手機錄音（含拍＋說）開始時定位；只拍照：打開拍照畫面就開始定位，送出後最多再等 5 秒存進記錄再交給 AI（取消或選拍＋說就停掉）。AI 提示詞時間後面加「，錄音地點：…」（只拍照是「，拍攝地點：…」）。顯示：詳情頁標題下「地點 …（±N m）›」、報告「基本資料」加「地點」，點了開 Apple 地圖。手錶錄音在 iOS 還沒有地點（Android 由手機代為定位）。模擬器驗過：地名組法 4 例、放一個 geo.json 後詳情與基本資料都顯示地點；真的定位（要使用者允許定位）還沒驗。

## 不到 1 秒的錄音不送辨識（1.1.94）

- 手機錄音（會議、飲食口述）一按就停、不到 1 秒（`PhoneRecordingService.MIN_RECORDING_SEC`）：整筆刪掉、不送辨識，錄音卡顯示「錄音不到 1 秒，沒有送出辨識」，手錶遙控的會收到「錄音不到 1 秒，已取消」。「拍＋說」有照片時口述太短 → 當成只有照片照樣處理。
- 手錶錄音也一樣：`ProcessMeetingWorker` 開頭在分段全部到齊後檢查 audio.wav 長度，不到 1 秒就刪掉。匯入的檔案、通話錄音不受影響。iOS 要照做。

- **iOS 已跟上**：`MeetingStore.assemble` 分段接好後檢查（`minRecordingSec` = 1.0，只看 source phone / watch）：飲食有照片 → 刪錄音、長度 0，當成只有照片處理；否則整筆刪掉，手機錄的 `PhoneRecorder.tooShort()` 顯示「錄音不到 1 秒，沒有送出辨識」（跟「沒有錄到聲音」同一個提示），手錶錄的回報「錄音不到 1 秒，已取消」。模擬器用兩筆 0.5 秒的假分段驗過（手錶那筆刪掉、飲食＋照片那筆變只有照片）。

## 水墨背景畫（1.1.95）

- 水墨配色多一個「背景畫」選擇（設定 → 介面 → 配色選水墨才出現）：孤舟（預設）/ 荷塘 / 魚蝦 / 無，存在 `ink_bg`（boat / lotus / shrimp / none）。
- 畫是原創、程式產生的（`tools/ink_bg.py`，`設計/水墨背景` 有 SVG 原圖與比較圖；一共畫了 5 張，使用者選了孤舟寒江、荷塘清趣、魚蝦戲水）。App 用 1080×2400 WebP（`res/drawable-nodpi/ink_bg_*.webp`，各約 20 KB），鋪滿整個螢幕（含狀態列後面），ContentScale.Crop，捲動時背景不動。
- 有背景畫時：卡片底色 86% 不透明、分頁列 90%，畫隱約透出來，字照樣清楚。畫都放在邊角與下方，日期、標題、卡片位置留白。
- iOS 要照做：同樣三張 WebP（iOS 14+ 支援）、同樣的選擇與透明度。

- **iOS 已跟上**：`ios/Dylan/InkBG/ink_bg_{boat,lotus,shrimp}.webp`（同三張，複製過來）；`InkBg`（`ink_bg`，預設 boat）與 `AppBackdrop`（`ThemeStore.swift`：宣紙底＋畫 aspect-fill 鋪滿含狀態列、捲動不動）；`Brand.painting` / `Brand.cardFill`（卡片 86%）、兩種分頁列 90%。設定「配色」下面水墨才出現「背景畫」分段＋說明。換畫不會整頁重畫（只有切到 / 切離「無」才重畫，因為卡片透明度要變）。模擬器看過三張畫、快錄與總覽。

## 深色改成浮世繪（1.1.96）

- 配色「深色」（dark）拿掉，改成「浮世繪」（`ukiyoe`）。舊的 `theme_mode = dark` 讀成浮世繪。手錶照樣是深色（OLED 省電；只有水墨會推到手錶）。
- 浮世繪是淺色版畫風：和紙底 #F0E4C8、卡片 #F8F2E4、墨字 #2A2522、重點普魯士藍 #1E3A6E、錄音朱紅 #C8402B、成功松綠 #2F5E4C；卡片圓角 12；標題用襯線字（跟水墨一樣）。`UkiyoePalette`、`Brand.isUkiyoe`。
- 背景畫（設定 → 介面 → 配色選浮世繪才出現「背景畫」）：藝伎武士（預設）/ 靈鶴 / 大阪城 / 無，存在 `ukiyoe_bg`（geisha / crane / castle / none）。圖在 `res/drawable-nodpi/ukiyoe_bg_*.webp`（1080×2400，各約 40–50 KB），原創、`tools/ukiyoe_bg.py` 產生（`設計/浮世繪背景` 有 6 張 SVG 與比較圖；使用者選了後三張）。
- 畫的最上面一道普魯士藍漸層（版畫天空），只在狀態列後面 → 有背景畫時狀態列改淺色圖示（導航列維持深色圖示）。`AppTheme.art` 是目前要鋪的畫（水墨或浮世繪），卡片 86%、分頁列 90%。
- iOS 要照做。

- **iOS 已跟上**：`ThemeMode.ukiyoe`（取代 dark；存的 dark 讀成 ukiyoe；`Palette.dark` 只剩手錶用）、`Palette.ukiyoe`（照上面的色碼，平塗、圓角 12、`Brand.serifTitles` 襯線標題、`isNew` 樣式）、`UkiyoeBg`（`ukiyoe_bg`，預設 geisha）、`ios/Dylan/InkBG/ukiyoe_bg_*.webp`；`ThemeStore.art` 是要鋪的畫（水墨或浮世繪）。狀態列：SwiftUI 沒有 API，`StatusBar`（ThemeStore.swift）把根 UIHostingController 的 preferredStatusBarStyle 換成依 `statusOnDark` 回答（有浮世繪畫 → 淺色圖示，其他 → 深色圖示）。模擬器看過：舊的深色開起來是浮世繪＋藝伎武士、狀態列白字；選「無」變回深色字。

## 飲食內容改成清單（1.1.97）

- 報告裡有「熱量」欄的表格（飲食內容）不再一欄一欄排（7 欄擠在一行，「來源」被擠成一字一行），改成一張卡、一樣食物一段：「食物名 …… 366 大卡」／「一碗 · 約 200g · 蛋白質 6g · 碳水 82g · 脂肪 1g」／來源小標籤（食藥署：名稱＝綠、營養標示＝藍、AI 估算＝灰）。欄位用表頭名字找，舊格式（沒有來源欄）也適用。`ReportViews.kt` 的 `FoodTable`。
- 其他表格的欄位改成自動換行（FlowRow），不會擠成直排。iOS 要照做。

- **iOS 已跟上**：`ReportViews.swift` 的 `FoodList`（`ReportView.grouped` 把有「熱量」欄的連續列合成一張卡；欄位用表頭名字找；來源標籤 食藥署＝success、營養標示＝blue、AI 估算＝faint，各 10% 底色）。其他表格 iOS 本來就是一列一張小卡、一欄一行（不會擠），沒改。模擬器看過三種來源。

## 首頁問候（1.1.98）

- 快錄的「今天」頁大標不再寫「今天」，改成有溫度的問候（`ui/Greeting.kt` 的 `greetingFor`）：大標依時段（早安 / 週末早安 / 午安 / 下午好 / 傍晚好 / 晚上好 / 夜深了），下面一句小字依時段、星期與今天記了什麼（中午沒記午餐會問「午餐吃了嗎？」、晚上說今天記了幾筆、吃超過目標會提醒明天清淡一點、星期五打氣、週末放鬆）。同一天同一時段固定同一句，每分鐘檢查時段。總覽排布的主頁也用同一套（取代原本只有早安 / 午安 / 晚安）。底部分頁名字照樣叫「今天」。測試：`GreetingTest`。iOS 要照做。

- **iOS 已跟上**：`ios/Dylan/Greeting.swift`（`Greeting.at` 照抄 greetingFor 的時段、星期與句子，依一年中的第幾天挑；`Greeting.now` 照 Android 呼叫處算今天的記錄數、午／晚餐、熱量）。快錄的「今天」：日期、問候大標（水墨／浮世繪用襯線字）、一句小字；總覽主頁：大標、小字、日期（淡色）。都用 `TimelineView(.everyMinute)` 每分鐘更新。GreetingTest 的案例用 Swift 跑過全過；模擬器看過兩種排布。

## 暖和改成台灣（1.1.99）

- 配色「暖和」（warm）拿掉，改成「台灣」（`taiwan`），以科技為主題的夜藍深色——現在唯一的深色配色。舊的 `theme_mode = warm` 讀成台灣。手錶照樣深色。
- 配色 `TaiwanPalette`：底 #08121D、卡片 #12212F、surfaceHigh #1A2D3E、surfaceHigher #223A4F、框線 #24435A、重點晶片青 #2CC8D8、藍 #4F9BE0、梅花紅 #E0475B（錄音、violet）、成功 #3DD6A0、警告金 #E9B949、錯誤 #FF6B6B、字 #E6F1F5 / #8FA8B6 / #5E7685；主要按鈕底 #178C9C（白字）。卡片圓角 16、單色重點。`Brand.isDark`＝台灣。
- 深色：狀態列、導航列都用淺色圖示（`WristAI_ProjectTheme(onBarsChanged = (statusDark, navDark))`；浮世繪有背景畫時只有狀態列淺色）。
- 背景畫（配色選台灣才出現「背景畫」）：島嶼電路（預設）/ 晶圓 / 夜城 / 無，存在 `taiwan_bg`（island / wafer / city / none）。圖在 `res/drawable-nodpi/taiwan_bg_*.webp`（各約 26–34 KB），原創、`tools/taiwan_bg.py` 產生，不用任何公司名稱或商標；島嶼電路是照實際海岸經緯度畫的點陣台灣、北回歸線、台北—新竹—台中—台南—高雄的連線。
- iOS 要照做。
- **iOS 已跟上**：`ThemeMode.taiwan`（取代 warm；存的 warm 讀成 taiwan）、`Palette.taiwan`（照上面色碼，isDark、accent 單色 #178C9C 給按鈕、cyan #2CC8D8 當重點字色、圓角 16、isNew 樣式）、`TaiwanBg`（`taiwan_bg`，預設 island）、`ios/Dylan/InkBG/taiwan_bg_*.webp`。深色 → `preferredColorScheme(.dark)`（home indicator 淺色），`statusOnDark` 對任何深色配色都成立（狀態列淺色圖示）。模擬器看過三張畫、狀態列白字，換回浮世繪後狀態列照舊。

## 國語夾英文、更多辨識語言（2026-11-26）

- **國語夾英文**：Gemini 共用規則（`GeminiReportGenerator.TYPE_RULES`）加一句：夾在中文裡的英文（術語、縮寫、人名、品牌、產品名）逐字稿和報告都照原文寫英文，不翻譯、不寫成同音字。國語提示文字改「夾雜英文也選這個」。
- **其他語言**（`SpeechLang`）：英語 `en`、日語 `ja`、韓語 `ko`、粵語 `yue`、越南語 `vi`、泰語 `th`、印尼語 `id`；每個有一字標籤（英日韓粵越泰印）、手機內建辨識的 `locale`（en-US…）。`other` = 這七個。
  - 選單：國語 / 台語 / 客語 / 其他 ▾（分段控制第 4 格，點了開選單，選了顯示語言名；`Segmented(reclickable=)`）。主頁、飲食、詳情頁共用 `LangPicker`。
  - Gemini：`geminiNote` 要求逐字稿照原文（粵語寫粵語字），標題、摘要、報告用繁體中文。
  - 大D的主機：health 多 `langs`（陣列）才送；舊主機沒有這欄 = 只有 zh/nan/hak，其他語言會寫「大D的主機還不能辨識英語。這次改用 Gemini。」
  - 舊的手機內建辨識（Claude 路線）用該語言的 locale。三星錄音機（Galaxy AI）的語言在錄音機自己設。
  - 手錶：`SpeechLangs.LANGS` 加同一組代號，手錶語言頁自動列出。
- **待做**：主機端（Mac mini）英語等語言的辨識（例如 Whisper / SenseVoice）與國語夾英文的改善、Qwen 報告提示詞同樣規則；iOS 跟上。
- **iOS 已跟上**：`SpeechLang`（UIMode.swift）加 en/ja/ko/yue/vi/th/id，`label` / `short` / `tag` / `hint` / `locale` / `spoken` / `other` 照 Android；`geminiNote` 一字不差（`GeminiClient.prompt` 改用它）；`typeRules` 加國語夾英文那兩行。`LangPicker`：國語 | 台語 | 客語 | 其他 ▾（第 4 格是 SwiftUI `Menu`，選了顯示語言名、打勾），主頁兩種排布、詳情頁共用。大D的主機：`Health.langs`（沒有這欄 = zh/nan/hak），不支援就不送，engineNote 寫「大D的主機還不能辨識英語。這次改用 Gemini。」。Apple 備援：其他語言用該語言的 locale 辨識（`AppleAI.transcribe(locale:)`）。逐字稿語言標籤顏色：其他語言用重點色。Apple Watch：iOS 手錶沒有語言清單，手錶錄音用 iPhone 上選的語言，新語言自動適用。模擬器看過選單、選粵語後那格與說明。
- **主機（local-ai/server.py）已做一部分**：health 加 `"langs"`（目前 zh/nan/hak，跟以前一樣；要加別的語言時把代號放進 `LANG_ASR`）；Qwen 報告共用規則加國語夾英文那兩行（多一句：辨識把英文聽成同音中文字時依上下文改回英文）。還沒做：多語言語音辨識（Whisper / SenseVoice 要先下載模型、實測），以及 FunASR paraformer-zh 夾英文的實測。主機上執行中的那份要重新部署、重啟才生效。

## 報告語言、介面語言設定（2026-11-26）

- **報告語言**（`ReportLang.kt`，設定 `report_lang`：auto / zh / en / ko；auto = 跟介面語言：中文 → 繁中、韓文 → 한국어、其他 → English）。`ProcessMeetingWorker.doWork` 開頭設 `ReportLang.active`。
  - 提示詞只有中文一份：`ReportLang.localize` 換章節標題（## Summary / ## 요약…）、表頭、說話者代號（Speaker A / 화자 A）、「未知」「無」等固定字，最後加一條「報告語言」規則（覆蓋前面的繁中要求；逐字稿照原文；NUTRITION/ITEM 行維持中文欄位與餐別）。Gemini（`generateContent` 的 systemInstruction）、組合式（`Pipeline`）、Claude（`ReportGenerator`）都套用。
  - 解析三種語言都認得：`Speakers.namesFromReport`、`ReportViews`（說話者表格、摘要「無」、飲食表格欄位）、`LongMeeting` 名單。
  - 飲食報告 App 自己產生的「飲食內容 / 合計 / 來源 / 摘要」跟著報告語言（`FoodWords`）；NUTRITION 的餐別一律中文（健康同步、問候語靠它）。
  - 大D的主機：送 `X-Report-Lang`（主機還沒實作，照舊中文）。
  - 測試：`ReportLangTest`。
- **iOS 已跟上（報告語言）**：`ios/Dylan/ReportLang.swift`（`ReportLang` 照 Android：`localize` 換章節標題、表頭、說話者代號、固定字，規則文字一字不差；`isSpeakerHeading` / `isSummaryHeading` / `isNone` / `isSpeakerColumn` / `isNameColumn` / `isSpeakerCode` / `isUnknownName`；`FoodWords` 三種語言）。Gemini 的 systemInstruction 套 `ReportLang.current.localize`；`FoodLog.finish` 用 `FoodWords`；`Speakers.names`、`fillEmptySummary`、`summarySection`、報告表格（飲食欄位別名、「None / 없음」當空白）、逐字稿說話者（Speaker A / 화자 A）三種都認得；大D的主機送 `X-Report-Lang`。Apple 裝置端整理的報告還是中文標題（Apple 模型那條沒改）。
- **主機（local-ai/server.py）已做**：讀 `X-Report-Lang`（zh/en/ko，沒有 = 繁中），`localize()` 套在 Qwen 的報告、長錄音筆記、飲食提示詞；逐字稿的說話者代號跟著換成 Speaker A / 화자 A。主機上執行中的那份要重新部署、重啟才生效。
- **介面語言**（`AppLocale.kt`）：跟系統 / 繁體中文 / English / 한국어。13+ 用系統的個別 App 語言（`LocaleManager`，`res/xml/locales_config.xml`），12 以下存設定、`MainActivity.attachBaseContext` 套用。設定頁「介面」卡最上面兩個選擇。字串抽到 `strings.xml` 的工作接著做。

## 介面多語言：繁中 / English / 한국어（2026-11-26）

- **做法**：程式照舊寫中文，顯示前查表。`shared/.../I18n.kt`：`"中文".tr`、`"今天記了 {0} 筆".trf(n)`（{0}{1} 可換順序）；查不到 → 原文。對照表 `shared/src/main/assets/i18n/strings.json`（{"中文": {"en", "ko"}}，約 920 句），**iOS 直接用同一份**。
- `I18n.lang` 在 `WristAiApp` / `WearApp` 啟動時依介面語言設好；介面語言換了 → `WristAiApp.restartIfLanguageChanged` 重啟 App（列舉、一開始就算好的字才會換；錄音中不重啟）。日期：`I18n.locale`、`I18n.weekdayShort`。
- 手錶跟手機的介面語言：`PATH_UI_LANG`（跟主題一起推），手錶存成 override，畫面開著就重開。
- **不翻的**：提示詞、存檔用的識別字（步驟名稱、餐別、`hostCleanup` 存中文原文、顯示時 `.tr`）、比對用的字（`== "…"`、`in setOf`、表格欄位名）。
- 工具：`tools/i18n_wrap.py`（把顯示用中文包成 `.tr`/`.trf`，有排除規則）、`tools/i18n_keys.py --missing`（列出沒翻的句子）。新增文字：寫中文加 `.tr`，跑 `--missing`，把英文、韓文補進 strings.json。`I18nTest` 會檢查每句都有翻、參數一致。
- 名稱：大D → Dylan；大D的主機 → Dylan Host / Dylan 호스트。
- 模擬器英文、韓文、繁中逐頁看過（今天、資料庫、飲食、設定、詳情）；App 內切語言會重啟並生效。手錶畫面沒在模擬器看（只有編譯）。
- **iOS 已跟上（介面語言）**：`ios/Dylan/I18n.swift`（`"中文".tr`、`"…{0}…".trf(x)`，查 `ios/Dylan/i18n/strings.json`——共用表的複本，改了共用表要跑 `python3 tools/i18n_ios.py --sync`）。語言設定 `ui_lang`（auto / zh / en / ko；auto 跟系統：中文 → 繁中、韓文 → 한국어、其他 → English），啟動時決定；iOS 不能自己重啟，換了會提示「從 App 切換器把大D 往上滑關掉，再重新開啟」。日期：`Fmt.locale` 啟動時設成 `I18n.locale`。設定「介面」卡最上面「介面語言」「報告語言」兩個分段選擇。
  - 工具 `tools/i18n_ios.py`：`--wrap 檔案…`（把顯示用中文包成 .tr / .trf，`\(x)` 換成 {0}；不包比對、鍵、步驟名稱、原始字串、提示詞）、`--missing`、`--sync`。iOS 獨有的 242 句已補進共用表（英文、韓文）。
  - 不翻的：提示詞（Gemini、Apple、geminiNote）、存檔的步驟名稱（aiStep；顯示時 `.tr`，排隊文字 `LocalAI.isQueueText` 中文與目前語言都認得）、比對用的字。
  - 還沒做：Apple Watch（iOS 手錶 App 還是中文；Android 手錶跟手機介面語言）、系統權限說明文字（相機、定位、健康、麥克風仍是中文，要加 InfoPlist.strings）。模擬器看過英文的主頁、錄音清單、詳情、設定，以及切回繁中；韓文沒逐頁看。

## 即時翻譯（2026-11-26，獨立一頁）

- **頁面** `ui/LiveTranslateScreen.kt`（route `translate`）：說的語言（同錄音的辨識語言）、翻譯成（繁中 / English / 한국어 / 日本語，預設介面語言，跟來源一樣就中↔英）、開始錄音並翻譯 / 開始翻譯（目前的錄音）/ 停止翻譯 / 停止錄音、字幕清單（原文小字、譯文大字，新的在下面自動捲）。入口：主頁錄音卡的「文A 翻譯」、手機錄音中卡片的「即時翻譯」（`TranslatePage.open()`）。
- **引擎** `LiveCaptions.kt`：`PhoneRecordingService` 錄音迴圈 `LiveCaptions.feed` → 佇列 → pipe → 手機內建辨識（`EXTRA_AUDIO_SOURCE` + 分段 + 暫時結果，Android 13+），一段結束 / 出錯自動接下一段，錄音不受影響。一句辨識完 → ML Kit 裝置端翻譯（`com.google.mlkit:translate`，每種語言第一次下載約 30 MB）；翻成中文是簡體 → ICU `Hans-Hant` 轉繁體。錄音停止時字幕一起停。
- 離線語音沒有那個語言：`triggerModelDownload`（系統詢問下載，同一語言這次開 App 只問一次），這次改用線上辨識，畫面寫「聲音會傳到 Google 辨識」。台語、客語、粵語不支援（手機辨識不了）。
- **手錶**：每句譯文 `PATH_CAPTION` 推給手錶，手機錄音中畫面顯示最新一句（最多 3 行）。
- 測試：debug 版可用 `adb shell am start -n com.example.wristai/.MainActivity --es debug_caption_wav <app 內的 wav> --es debug_caption_lang en --es debug_caption_target zh` 餵一個 16 kHz 單聲道 WAV（模擬器沒辦法說話）。模擬器實測：Windows TTS 英文 → 線上辨識 → 繁中譯文正確。手錶顯示沒在模擬器看過。

- **2026-11-26 修正**：三星手機預設的辨識服務可能不接受直接送錄音（Fold5 中→英沒有字幕）。`LiveCaptions.engines`：離線 → Google 線上服務（明確指定元件）→ 其他服務；同一個服務連續出錯 3 次而且一句都沒聽到就換下一個，全部不行才顯示錯誤代碼。翻譯成多了越南語（Tiếng Việt）。
- **大D的主機語言**：不再依 health 的 `langs` 擋掉英語等語言，一律送給主機（`X-Lang`），主機辨識不了會回錯誤、再改用別的引擎。

## iOS：從相簿選影片匯入（2026-11-26，只有 iOS）

- 「匯入」按鈕改成先選來源：「從檔案選（錄音、影片、文字）」或「從相簿選影片」（`ImportSources`，AudioImport.swift；主頁快錄的匯入方塊、錄音頁的「匯入」）。相簿用系統的 `photosPicker`（私密取用，不用照片權限），一次最多 5 段；`VideoFile`（Transferable）把影片複製到暫存（檔名不變，標題就是影片檔名），照一般檔案匯入：`CallInbox.mix` 只取音軌，影像不存，暫存用完就刪。
- 原本「檔案」選檔、從別的 App 分享 / 打開方式送來的影片本來就能匯入（`public.movie`）。
- 選單掛在頁面層的 background（同一個 view 上同時掛 fileImporter / confirmationDialog 會互相吃掉）。
- 模擬器驗過：相簿放一段 7 秒、有國語語音的影片 → 匯入成一筆只有 AAC 聲音的記錄 → 大D的主機產生報告（標題、摘要正確）。Android 沒有這個入口（Android 可以從相簿分享給 App）。

## iOS：即時翻譯、語言都送主機（跟 Android decfa47、9b5d011）

- **即時翻譯頁**（`ios/Dylan/LiveTranslateView.swift`，全螢幕；`TranslatePage.shared.open()`）：說的語言（同錄音的辨識語言）、翻譯成（繁中 / English / 한국어 / 日本語 / Tiếng Việt；預設介面語言，跟來源一樣就中↔英）、開始錄音並翻譯 / 開始翻譯（目前的錄音）/ 停止翻譯 / 停止錄音、字幕清單（原文小字、譯文大字，自動捲到最新）。入口：快錄主頁錄音卡「文A 翻譯」、總覽主頁「文A 即時翻譯」、兩種錄音中卡片的「即時翻譯」。
- **引擎**（`ios/Dylan/LiveCaptions.swift`）：PhoneRecorder 的音訊 tap → `LiveCaptions.feed` → `SFSpeechAudioBufferRecognitionRequest`（先手機上辨識；手機上起不來就改 Apple 線上辨識並寫說明），句尾標點或停頓 1.5 秒算一句，一段結束自動接下一段。翻譯用 Apple「翻譯」框架：`LiveTranslateHost` 掛在 App 最外層，iOS 18 以上 `.translationTask` 拿 session 一句句翻（第一次用某語言系統會問要不要下載）；iOS 17 以下只顯示原文。錄音停止字幕一起停。連續 3 次出錯又沒聽到東西就停字幕並顯示「手機的語音辨識沒辦法邊錄邊辨識（錯誤 N）…」（沒人說話 1110、取消 216/301 不算）。台語、客語、粵語不支援。權限：`NSSpeechRecognitionUsageDescription`（繁中，第一次開始翻譯時問）。
- **手錶**：每句譯文 `pathCaption`（/wristai/caption）推給手錶，手錶錄音頁的狀態文字顯示「文A 最新一句」。
- **語言都送大D的主機**：iOS 拿掉 `Health.langs` 的擋（主機辨識不了會回錯誤，照常改用別的引擎）；詳情頁選其他語言時多一行「逐字稿照X原文寫，報告用報告語言；大D的主機辨識不了時會改用其他引擎。」
- **主機（server.py）**：en/ja/ko/vi/th/id/yue 交給 Breeze（Whisper）並指定 Whisper 語言（粵語用 zh），不再用國語的 FunASR；這些語言的逐字稿不做簡轉繁（粵語照轉）；health 的 langs 列出全部。英文等的準確度沒實測；主機上執行中的要重新部署才生效。
- 測試：debug 版放 `Documents/debug_caption.json`（{"file","lang","target"}）會把那個音檔照實際速度餵進字幕。模擬器的語音辨識起不來（kLSRErrorDomain 300，手機上辨識與線上都一樣），所以字幕與翻譯只在模擬器驗過頁面、失敗時的說明與改線上；真的字幕要在 iPhone 上試。

## 膳食纖維（2026-11-27）

- `Nutrition.fiber`（JSON `fiber`，舊記錄 0）、`Item.fiber`、`FoodDb.Entry.fiber`（tfnd.json 的 `fib`）。提示詞 NUTRITION / ITEM 行多 `fiber=<整數>`，規則「fiber 是膳食纖維（克），算在碳水裡面，不能超過碳水」。
- `fit` 縮小碳水時纖維同比例縮、不超過碳水；表格多「纖維(g)」欄（三語），合計行「碳水 Xg（纖維 Xg）」。AI 自己寫的表格有纖維欄也會讀。
- 顯示：詳情頁頂端第 4 格「纖維」（舊記錄顯示 —）、今日飲食多一行、飲食清單每筆（0 不顯示）。Health Connect 寫入 `dietaryFiber`。
- 營養素不能超過重量：`FoodLog.fit`（蛋白質＋碳水＋脂肪 ≤ 克數，超過依比例縮、熱量照 4/4/9 重算），ITEM 與 AI 自己寫的表格（`fixTable`，克數從份量欄）都套用；舊記錄啟動時修一次（`nutrition_repair_v2`）。

## iOS：飲食營養修正（跟 Android bc57634、d183692）

- `GeminiClient.parseNutrition` 照 Android 放寬：全形＝／：、逗號分隔、中文欄位（餐別／熱量／蛋白質／碳水／脂肪）、粗體 **NUTRITION：**；`stripNutrition` 一樣認得這些寫法。
- `FoodLog`（FoodDB.swift）：`fit`（蛋白質＋碳水＋脂肪超過重量就依比例縮小、熱量照 4／4／9 重算）套在 AI 與營養標示的 ITEM 行；沒有 ITEM 行（大D的主機、舊格式）時 `fixTable` 修 AI 寫的表格（份量欄的克數、拿掉 AI 合計列、換掉合計那一行、摘要重寫），沒改就 `fillFromTable` 用表格加總補 NUTRITION 缺的數字。兩個飲食提示詞加「每樣食物的蛋白質＋碳水＋脂肪（克）加起來不能超過它的重量…」。
- 開 App 時修舊記錄一次（`MeetingStore.repairNutrition`，`nutrition_repair_v2`；存檔時健康同步跟著更新）。
- 主機 server.py 的 FOOD_SYSTEM 加同一條規則（要重新部署才生效）。
- 驗證：照 NutritionParseTest 的 11 個情況用 swiftc 跑過全部通過；模擬器開一次 App，修正跑過、旗標設好，三筆飲食記錄不需要改。

## iOS：膳食纖維（跟 Android c725a7b）

- `AppleAI.Nutrition.fiber`（舊記錄沒有 → 0；自訂解碼，缺欄位不會整筆讀不到）、`FoodDB.Entry.fiber`（tfnd.json 的 fib）、`FoodLog.Item.fiber`；`fit` 之後纖維用 `fiberWithin` 跟碳水同比例縮、不超過碳水；`fixTable` / `fillFromTable` 讀寫纖維欄。
- 提示詞：NUTRITION、ITEM 行加 `; fiber=<整數>`，資料庫版加「fiber 是膳食纖維（克），算在碳水裡面，不能超過碳水。」；舊版表格加纖維(g)、合計「碳水 Xg（纖維 Xg）」。`parseNutrition` 認 fiber / 纖維 / 膳食纖維。App 產生的表格多一欄（纖維(g) / Fiber (g) / 식이섬유(g)），合計三種語言照 Android。
- 畫面：詳情頁第 4 格「纖維」（0 顯示 —）、飲食頁今日多「纖維」、清單與飲食清單卡 > 0 才顯示「纖維 Xg」。順便修：飲食清單卡找欄位的鍵被翻譯（`cell(r, "份量".tr)`），英文 / 韓文介面會找不到中文報告的欄位。
- Apple 健康：另外要 dietaryFiber 權限；之前只給四種的人照常同步（只是沒寫纖維），有權限才寫。刪除也一起刪纖維。
- 主機 FOOD_SYSTEM：NUTRITION 行、表格欄、合計行加纖維，加同一條規則（要重新部署）。
- 驗證：swiftc 跑 16 個情況（含 Android 新增的纖維測試、舊記錄沒有 fiber 的解碼）全過；模擬器看過飲食頁纖維列、舊記錄詳情第 4 格「—」。

## 三大主軸各自的頁面（Android；iOS 還沒跟，等使用者說了才通知 Mac）

三大主軸：錄音報告、飲食記錄、即時翻譯，一樣重要，各有一個分頁。
- 分頁列：快錄是「今天｜錄音｜（錄音鍵）｜飲食｜翻譯」，設定在「今天」右上的齒輪；總覽是「主頁｜錄音｜飲食｜翻譯｜設定」。原本的「檔案」分頁和「資料庫 → 管理」併進「錄音 → 管理」。舊的路由（tab:files、files、translate）會自動轉過去。
- 每個主軸頁上面一排小分頁（`ui/Hub.kt` 的 `HubScaffold`；選到哪個記在 `Hubs`）：
  - 錄音：錄音（清單，右上「匯入」）｜分析｜管理（檔案管理）｜設定。
  - 飲食：今天｜記錄｜分析｜設定。
  - 翻譯：翻譯（即時字幕）｜記錄｜分析｜設定。
- 分析：
  - 錄音：近 7／30 天的段數、總長、平均，每天分鐘長條圖。待辦總覽（`ActionItems` 讀報告的「待辦事項」表格或條列，三種語言；打勾記在本機）。來源、常出現的人、失敗要重試的；科技模式多顯示 AI 模型。
  - 飲食：平均大卡、未超標天數、有記錄的天，每天熱量長條（虛線＝目標）。蛋白質、纖維對目標；熱量來源比例（4/4/9）；餐別。
  - 翻譯：次數、時間、句數，每天分鐘，語言組合、翻譯完成率。
- 設定拆開（`ui/SettingsCards.kt`，都是改了就存；共用設定頁拿掉「儲存設定」按鈕）：
  - 錄音：錄音語言、報告語言、目前 AI（連到全部設定）、通話、Galaxy AI、地點、手錶遙控。
  - 飲食：每日目標（熱量、新的蛋白質 60g、纖維 25g）、健康同步、拍照地點。
  - 翻譯：預設翻成（存起來）、字幕大小、手錶字幕開關、自動存記錄開關、離線翻譯模型（ML Kit 下載／刪除，英文內建）。
  - 共用設定頁多一張「功能設定」卡，連到三個主軸的設定。
- 翻譯記錄（新）：`TranslationStore`，每次開始到停止存成 files/translations/<id>.json（原文、譯文、語言、時間、同時錄的那段錄音）。停止時存一次，3 秒後補存晚到的翻譯。可以查看、分享文字、刪除、打開那段錄音的報告。
- 飲食記錄可以匯出 CSV（含 BOM，Excel 打得開），用系統分享。
- 測試：`ActionItemsTest`；模擬器看過三個主軸的各小分頁，用 zh.wav 跑國語翻英文，翻譯記錄有存到也能打開。
- 還沒做：手錶上開始翻譯的入口（現在手錶只顯示最新一句字幕）；iOS 同樣的頁面。

## 即時翻譯：手機支援的語言都能用（Android；iOS 還沒跟）

- 語言不再寫死：`TranslateLangs` 直接問手機。
  - 翻成：ML Kit 全部（`TranslateLanguage.getAllLanguages()`，59 種）。
  - 說的：Android 13+ 用 `checkRecognitionSupport` 問離線辨識器和 Google 辨識服務，分成離線已裝／可下載離線／線上，而且要 ML Kit 翻得了。模擬器問到 53 種。問不到時用 `DEFAULT_TAGS`。
  - 說的語言存辨識代碼（zh-TW、cmn-Hant-TW、en-GB…，可以選地區口音）；翻成存 ML Kit 代碼。粵語、cmn 都當中文翻，iw→he、in→id、fil→tl、nb→no。
  - 預設口音：最近用過 → 手機地區 → 台灣（中文）→ 常見的（en-US…）。
- 翻譯的「說的語言」跟錄音語言分開（`translate_source`；第一次沿用錄音語言）。
- 兩種聽法（`LiveCaptions.start(..., fromRecording)`）：
  - 只翻譯：辨識器自己開麥克風，一句結束接下一句。不用 Android 13，比較省電。安靜時的 no match／斷線就繼續聽。
  - 錄音中／勾「同時錄音」：照舊把錄音的聲音送進辨識器，錄完照常產生報告。
- 翻譯頁：
  - 上面「說的 ⇄ 翻成」兩個按鈕，標離線／線上。點下去是選語言的底部面板：搜尋、最近使用、全部、地區口音，翻成的語言標「已下載」。
  - ⇄ 對調方向，翻譯中也可以，字幕保留，記錄各自分開存。
  - 工具列：A−／A+（四段字大小）、原文開關、朗讀開關、放大、清除。
  - 每句可以按 🔊 念、長按複製。
  - 放大：全螢幕只顯示最新一句，可以翻轉 180° 給對面的人看，也可以對調、朗讀。
  - 翻譯中螢幕保持亮著。
- 朗讀：`Speaker`（手機 TextToSpeech）。正在念的時候聽到的聲音不當成新的一句。
- 翻譯 → 設定，分成：
  - 語言：說的、翻成。
  - 語音辨識：目前口音的狀態、「下載離線語音」（系統視窗，使用者自己按）、離線／可下載／線上各幾種、允許線上辨識開關。
  - 顯示：字大小、原文、螢幕亮著、手錶字幕。
  - 朗讀：自動朗讀、速度、這個語言能不能念、試聽。
  - 錄音與記錄：同時錄音、自動存記錄。
  - 離線翻譯模型：目前用到的和已下載的，下載／刪除／下載其他語言，只用 Wi-Fi 下載。
- 不再自動跳系統的「下載離線語音」視窗（之前每個語言會跳一次），改成設定裡的按鈕。
- 測試：`TranslateLangsTest`。模擬器跑過：選語言面板（53 種、中文 5 種口音）、cmn-Hant-TW → 英文、放大＋對調、只翻譯（麥克風）模式可以開始和停止。
- 不要提示聲（`QuietMode`）：手機辨識每次開始聽會「叮」一聲（只翻譯模式一句一次）。翻譯中把媒體、系統、通知聲音暫時靜音，停止就恢復；只恢復自己靜音的。App 被關掉沒恢復的話，下次開 App 會恢復。朗讀在靜音時改走鬧鐘聲道，還聽得到。設定「顯示 → 不要提示聲」預設開。模擬器量過：翻譯中 MUSIC／NOTIFICATION 靜音，停止後恢復。
- 邊說邊翻（`Chunker`＋停頓計時）：辨識器常要等人停很久才給一句。還在說的那行先用暫時譯文（斜體）顯示；主要靠停頓切句：文字約 0.7 秒沒變（換氣、講完一個意思）就把這段定下來翻。出現句號、問號也切；一直沒停頓又太長（中日韓約 40 字、其他約 20 個字）才在逗號或空白處硬切。切出去的一句照常翻譯、推手錶、朗讀。麥克風模式停頓 1 秒算一句。模擬器用有自然停頓（0.8 秒）的中英文語音測過：每個停頓切成一句，沒有漏字或重複。
- 下載離線語音後：Android 14+ 用 ModelDownloadListener 顯示進度，下載好立刻重查清單；Android 13 每 5 秒查一次最多 3 分鐘；翻譯頁與設定頁回到前景也會重查。重查到已裝好的語言，`LiveCaptions` 不再記著「沒有離線」（之前要關掉 App 才會改用離線）。模擬器驗過：按下載出現系統視窗、取消後按鈕恢復；實際下載完成變「離線」未驗（沒按下載）。

## 主機：台語（Whisper 系）說話者改用 cam++ 聲紋直接分群

- 問題：Breeze／客語／其他語言的逐字稿常只有「1 位說話者」。原本每個字的說話者借國語 FunASR（paraformer-zh＋cam++，`punc_segment`）的句子：國語模型聽不懂台語、日文等，標點亂斷、幾個人的話落在同一句，甚至整段回空清單 → 全部變說話者A。
- 改法（`local-ai/server.py` 的 `word_speakers`）：在 Whisper 有字的地方（字間停頓 ≤0.5 秒算同一段）每 1.5 秒、每 0.75 秒移一次取 cam++ 聲紋；≥20 個窗用 FunASR 自己的分群（`FUNASR.cb_model`），少於 20 個（約 15 秒以下）改用 sklearn 平均連結、餘弦距離 0.45（FunASR 的分群少於 20 個窗會全部算同一人）；只出現一兩下的小群併到最像的人；每個字照它蓋到的窗加權投票。Whisper 路徑不再跑整段 FunASR 國語辨識（比較快）。國語（FunASR）路徑不變；`funasr_segments` 回空清單時不再當掉。
- 實測（主機上的模型，Breeze 8bit）：日文 3 種聲音 42 秒：舊 1 人（字的時間正確率 36%）→ 新 3 人、100%；日文 2 人 33 秒：舊 53% → 新 94%；15 秒 2 人：舊 61% → 新 95%；國語對話 53 秒走 Breeze：跟 FunASR 自己的分法 97% 一致（差在一個換人的邊界，新的較合理）。距離門檻 0.4～0.5 結果一樣。測試音檔是 macOS 語音合成，**還沒用真人台語多人錄音驗過**。
- 主機上執行中的是舊版，要重新部署才生效。

## 領域專家模式（報告）
- 清單與規則：`shared/src/main/assets/report_domains.json`（App、大D的主機共用；iOS 之後也讀這份）。設定 `report_domain`：auto（預設，AI 自動判斷，一般對話不加）/ off / legal、medical、finance、business、tech、academic、realestate、insurance、hr、construction。
- App：`ReportDomain.prepare` 在 ProcessMeetingWorker 開始時設好規則；`ReportLang.localize` 先 `ReportDomain.applyTo`（只加在有「## 待辦事項」的報告提示詞，飲食、分段筆記不加），再換報告語言（「## 專業重點」→ Expert notes / 전문가 관점）。所以 Gemini、組合式、Claude 都吃得到。
- 報告多一節「## 專業重點」：第一行「領域：○○」＋該領域要注意的事項；法律、醫療、財務加「不構成專業意見」一行。
- 大D的主機：讀 `X-Domain` 標頭（沒有 = auto），`with_domain(REPORT_SYSTEM, domain)`；`report_domains.json` 由 setup.sh 複製到服務目錄（找不到時讀 repo 路徑）。**主機要重新部署才生效**；舊主機會忽略標頭。
- 設定在「錄音 → 設定 → 領域專家模式」。iOS 還沒做（等使用者說再通知 Mac）。
- 翻譯記錄做報告：翻譯 → 記錄 → 點一筆 →「產生報告」（沒連到錄音的才有）。`TranslationReport.create` 建一筆 `tr_` 報告（source = translation，沒有音檔），transcript.txt 放說明＋原文/→譯文；`ProcessMeetingWorker.processText`：大D的主機（X-Input: text）→ 組合式報告模型 → Gemini（`completeText`）→ Claude，都沒有就失敗。報告語言、領域專家模式照樣套用。詳情頁不顯示辨識語言，列表標「譯」，來源「翻譯」。
- `ReportLang.localize` / `ReportDomain.applyTo` 可以重複呼叫（已換過、已加過就不再加）。
- 模擬器用 fake_host（--dir 沿用已配對的資料夾）驗過：文字送到主機、X-Domain=auto 收到、領域規則有載入、報告回來顯示。fake_host 的 fake_process 補上新參數（之前就少 lang），文字輸入會回報收到的開頭與領域規則。

## 錄音麥克風（車上試用版）
- 錄音 → 設定 → 麥克風：手機（預設）／車上・藍牙（`MicRoute`）。選車上而且連著藍牙通話麥克風（TYPE_BLUETOOTH_SCO）：錄音來源改 VOICE_COMMUNICATION、`setCommunicationDevice`（API 31+；舊的 startBluetoothSco）、`setPreferredDevice`；錄完 / 服務結束 `clearCommunicationDevice`。沒連著就用手機，記成 `phone:fallback`。
- 每筆錄音存 `Meeting.mic`（phone / phone:fallback / car:裝置名:取樣率），報告「基本資料」顯示「麥克風」，8 kHz 標「電話音質」。手錶、匯入、翻譯報告沒有這欄。
- 模擬器驗過：沒藍牙時選車上 → phone:fallback。真車（藍牙 / 有線 Android Auto）還沒測；有線 Android Auto 的車上麥克風不是 SCO，這版不會用到它。
- 還沒做：偵測 8 kHz 時主機改用電話音質模型。

## 車用（設定 → 車用）
- `CarMode`：報告做好時朗讀（關／連著藍牙時（預設）／一律）、連待辦一起唸、朗讀速度；`readLatest`（最新報告標題＋摘要）、`readTodos`（今天沒打勾的待辦）。從 `ReadyNotification.showReport` 觸發。`Speaker.speak` 多了 rate 參數。
- App 捷徑（res/xml/shortcuts.xml → `CarShortcuts`）：開始錄音、停止錄音、記錄飲食、唸最新報告、唸今天待辦。長按圖示、三星「模式與日常」（連上車子藍牙 → 開始錄音）都能用。模擬器驗過：5 個捷徑都註冊、開始→停止錄音、朗讀有啟動 TTS。
- 研究結論（2026/11）：
  - Android Auto 沒有「錄音／語音助理」類別（只有媒體、通訊、導航、POI、IoT、天氣，停車時遊戲等）；做成媒體類＋錄音按鈕技術上可行，但上架審查可能不過。側載：Android Auto 開發者模式 → 未知來源，只適用媒體 / 訊息通知類，Car App Library 的 App 在真車要走 Play 內部測試。`CarAudioRecord`（Car API 5）可錄車上麥克風但只適合短語音。
  - CarPlay：iOS 26.4 起有「voice-based conversational apps」類別（entitlement com.apple.developer.carplay-voice-based-conversation，Apple 逐案核准）。
  - 語音助理：側載 App 的 App Actions 不會被 Google 註冊（要上傳 Play Console）；「Hey Google，開啟大D」可以。

## 桌面小工具（HomeWidget）
- 4×2，RemoteViews（沒加新套件）：日期＋最新報告標題（錄音中改紅色計時 Chronometer）、右邊錄音／停止鍵；今天幾段錄音、大卡 / 目標、幾項待辦；下排記錄飲食、翻譯、唸待辦。點標題開最新報告。
- 按鈕都開 MainActivity 走 `CarShortcuts`（TOGGLE、FOOD、TRANSLATE、READ_TODOS、OPEN_LATEST）：麥克風前台服務要 App 在前景才能開。
- 更新：`PhoneRecordingService.broadcastState`（錄音開始 / 停止）、`MeetingStore.update` 狀態或營養變了、`ActionItems.setDone`；系統每 30 分鐘。
- 模擬器驗過：加到桌面、數字正確、按錄音 → 計時 → 再按停止。
- 懸浮翻譯（`FloatingCaptionService`）：小工具「懸浮翻譯」→ 浮在其他 App 上的字幕框（可拖曳；⇄ 對調、⏸/▶、✕ 關閉），顯示最新一句譯文（邊說邊翻的暫時譯文較淡）＋原文。麥克風前景服務，App 退到背景也繼續聽；用 `LiveCaptions`（同一套設定、記錄、不要提示聲）。沒有「顯示在其他應用程式上層」權限時帶使用者去設定（使用者自己允許）。小工具按鈕會變「關閉懸浮」。模擬器驗過：開啟、字幕即時更新、✕ 關閉。

## 車機畫面（Android Auto，媒體類）
- `CarMediaService`（MediaBrowserServiceCompat＋MediaSessionCompat，androidx.media 1.7.0）：分頁「今天」（開始／停止錄音、唸今天待辦、唸最新報告、記錄飲食）、「報告」（最近 15 份，點了唸標題＋摘要＋待辦）；播放器上有「錄音／停止」自訂動作；「Hey Google，播放大D」→ onPlayFromSearch 唸待辦＋最新報告。朗讀走 `Speaker`（`onIdle` 回呼更新播放狀態）。
- 只讓 Android Auto（gearhead 等）、系統、自己瀏覽（報告是私人資料）。res/xml/automotive_app_desc.xml `<uses name="media"/>`。
- 錄音：App 在背景時 Android 不准開麥克風前景服務（模擬器實測被擋）→ 改走 `RemoteRecordActivity.requestFromWatch(…, null, food)`：有「顯示在其他應用程式上層」就把錄音畫面叫到前面一下再開始（模擬器實測成功）；沒有就跳全螢幕通知。
- 側載要在 Android Auto 開發人員模式 → 不明來源；設定 → 車用 有步驟與「去允許」懸浮權限按鈕。
- 測試：debug 版 intent `--es debug_car_play <mediaId|delay:mediaId>` 模擬 Android Auto 瀏覽與播放，結果在 logcat「CarTest」。真車／DHU 尚未測。

## 飲食：依所在國家選營養資料庫
- `FoodRegion`：這一餐的國家 = 設定指定（飲食 → 設定 → 營養資料庫：自動／台灣／美國／日本／韓國）→ 這一餐 GPS（`GeoFix.country`，Geocoder 反查；沒網路用座標框粗判 TW/KR/JP/US）→ 電信網路 → SIM → 手機地區。`portionRule` 依國家改提示詞的份量規則（不再寫死台灣）。
- `FoodDb`：每國一份（assets/nutrition/tfnd.json TW、us.json US、jp.json JP；kr.json 還沒有），`use(country)` 設 `active`；`label` 給提示詞與報告。`FoodDbNames` 依資料庫與報告語言寫表格來源與合計那行。沒有內建資料的國家 → AI 估算＋當地份量。
- 資料：
  - US：`tools/gen_usda.py <SR Legacy 資料夾>`（FDC SR Legacy 2018-04，CC0）。名稱取前兩段＋raw/cooked/dried，2,892 項、名稱約 7.4 萬字。Foundation 2026-10 版的 zip 沒有 food.csv，先沒用。
  - JP：`tools/gen_mext.py <本表 xlsx>`（八訂増補2023、2026-03-27 修正版；公共データ利用規約 1.0，要寫「…を加工して作成」）。2,481 項、約 3.8 萬字。
  - KR：`tools/gen_mfds.py <CSV>`（公共資料入口網站「전국통합식품영양성분정보(음식)표준데이터」15100070，2026-10-06；網站只讓瀏覽器下載，由使用者下載）。去掉連鎖品牌商品（1.5 萬筆）與農村振興廳來源（公共누리 2 型不可商用），留 2,057 道一般菜色、約 1.7 萬字。**商用前要向食藥處書面確認授權**。
- 大D的主機：`X-Food-Country` → `food_system(country)` 依國家換份量規則（要重新部署）。關於頁加 USDA、文部科學省出處。

## iOS：領域專家模式、飲食依國家的份量（跟 Android）
- `ios/Dylan/ReportDomain.swift`：讀 `ios/Dylan/report_domains.json`（`tools/i18n_ios.py --sync` 從 shared 複製），`rules` 跟 Android／主機一字不差（swiftc 對過 auto、legal、tech、off、不認得的 id）。`ReportLang.localize` 先 `ReportDomain.applyTo`（只加在有「## 待辦事項」的提示詞），已經換過報告語言的不再換；「專業重點」等三語對照加進 headings／phrases。送大D的主機帶 `X-Domain`。
- 設定（目前在「介面」卡，報告語言下面）：領域專家模式 選單（自動判斷／關閉／各領域）。
- `ios/Dylan/FoodRegion.swift`：設定 → 這一餐的 geo.json `country`（GeoFix 新增，反查的 isoCountryCode）→ 座標框 → 手機地區。`GeminiClient.foodPrompt(country:)`：台灣用食藥署版，其他國家用 AI 估算版＋當地份量規則；送主機帶 `X-Food-Country`。設定「飲食 → 用餐的國家」。
- iOS 還沒有美、日、韓的內建資料庫（Android 的 us/jp/kr.json）；AppleAI（裝置端）提示詞還是台灣份量。

## iOS：三大主軸各自的頁面（跟 Android）
- 分頁列：快錄「今天｜錄音｜（錄音鍵）｜飲食｜翻譯」，設定在「今天」右上齒輪；總覽「主頁｜錄音｜飲食｜翻譯｜設定」。「檔案」分頁併進「錄音 → 管理」。舊的「即時翻譯」入口（`TranslatePage.open()`）改成跳到「翻譯」分頁。
- `ios/Dylan/Hub.swift`：`HubScaffold`（上面一排小分頁，選到的記在 `hub_<主軸>`）。
  - 錄音：錄音（清單＋匯入）｜分析（近 7／30 天段數、總長、平均、每天分鐘長條；待辦總覽可打勾、點開報告；來源、常出現的人、科技模式顯示 AI 模型；失敗的）｜管理（FilesView）｜設定（錄音語言、報告語言、領域專家模式）。
  - 飲食：今天（FoodView）｜記錄（依日期、CSV 匯出含 BOM）｜分析（平均大卡、未超標天數、每天熱量長條＋目標虛線、蛋白質／纖維對目標、熱量來源 4/4/9、餐別；0 大卡的「非飲食內容」不算）｜設定（每日目標 熱量／蛋白質 60／纖維 25、用餐的國家、健康同步）。
  - 翻譯：翻譯（即時翻譯頁，嵌在分頁裡）｜記錄｜分析（次數、時間、句數、每天分鐘、語言組合、翻譯完成率）｜設定（預設翻成、字幕大小、手錶字幕、自動存記錄）。
- `ActionItems.swift`：照 Android 解析「待辦事項 / Action items / 할 일」表格或條列；打勾存 UserDefaults `action_items_done`。
- `TranslationStore.swift`：每次開始到停止存 Documents/translations/<id>.json（原文、譯文、語言、時間、同時錄的錄音）；停止時存，3 秒後補存晚到的翻譯。記錄頁可看、分享文字、刪除、打開那段錄音的報告。
- 模擬器看過：錄音分析（待辦 14 項從報告讀出）、飲食分析、翻譯分頁。翻譯記錄實際存檔沒驗（模擬器沒有語音辨識）。
- 還沒做：翻譯記錄做報告（文字送主機）、即時翻譯的全部語言／只翻譯（麥克風）模式／朗讀／邊說邊翻／不要提示聲、美日韓營養資料庫、車用、小工具。

## iOS：即時翻譯升級、翻譯記錄做報告、美日韓營養資料庫（跟 Android）
- 語言（`TranslateLangs.swift`）：說的 = `SFSpeechRecognizer.supportedLocales()`（存辨識代碼 zh-TW、en-GB…，標手機上／線上，`translate_source` 跟錄音語言分開，最近用過 `translate_recent`）；翻成 = iOS 18 `LanguageAvailability().supportedLanguages`（zh-Hant／zh-Hans／語言碼），問不到用常見 10 種。粵語、cmn 當中文翻。
- `LiveCaptions`：source/target 改成字串；沒在錄音時自己開麥克風（只翻譯模式，AVAudioEngine，playAndRecord＋藍牙）；錄音中照舊吃錄音的聲音、錄音停了字幕才停（只翻譯模式不受影響）。邊說邊翻：還在說的那行每 0.8 秒送暫時翻譯（斜體）；停頓 0.7 秒（只翻譯 1 秒）切句，句號問號也切；太長（中日韓 40 字、其他 20 個字）在逗號或空白硬切。對調方向 `swap()`、`clear()`。翻譯中螢幕保持亮著。不允許線上辨識時，沒有手機上辨識的語言直接說明。
- 朗讀（`Speaker.swift`，AVSpeechSynthesizer）：自動朗讀譯文、每句 🔊、速度；念的時候 `Speaker.busy`，音訊 tap 不送辨識（不把自己的聲音當新的一句）。
- 不要提示聲：iOS 的語音辨識不會「叮」，不用做。
- 翻譯頁：說的 ⇄ 翻成（可搜尋的語言面板、最近使用）、同時錄音開關、工具列（A−／A+、原文、朗讀、放大、清除）、長按複製、放大頁（最新一句、可翻轉 180°、對調、朗讀）。翻譯設定：預設翻成（Apple 翻譯支援的全部）、字幕大小、原文、手錶字幕、自動存記錄、允許線上辨識、自動朗讀、速度、試聽。
- 翻譯記錄做報告：`TranslationReport.create` 建 tr_ 報告（source = translation，「翻譯」），input.txt 放說明＋原文/→譯文，走文字路徑（大D的主機 X-Input: text 等）；記錄頁「產生報告」／「打開報告」。
- 營養資料庫依這一餐的國家：`FoodDB.use(country)`（TW tfnd、US us、JP jp、KR kr，跟 Android 同一份檔），提示詞的清單名稱與報告「來源」／合計那行的名稱跟著換（`FoodWords.dbTag/dbFull`）；Gemini 送出前與結果回來重算前都用這一餐的國家。設定 → 內建資料加 USDA、文部科学省（を加工して作成）、식약처出處。
- 模擬器沒有語音辨識：麥克風模式、邊說邊翻、朗讀沒在真機驗過；美日韓資料庫沒用真的一餐驗過。

## iOS：車用、Siri 捷徑、小工具、即時動態（跟 Android 的車用、HomeWidget、懸浮翻譯）
- `CarMode.swift`：設定 → 車用。報告做好時朗讀（關／連著藍牙或 CarPlay 時（預設）／一律，`MeetingStore.finish` 呼叫）、連待辦一起唸、速度；唸最新報告、唸今天待辦（`Speaker`）。錄音麥克風：手機／車上・藍牙（playAndRecord＋allowBluetooth，`setPreferredInput` 藍牙 HFP；沒連就手機，記 phone:fallback），存每筆錄音資料夾的 mic.txt，報告基本資料顯示「麥克風」，8 kHz 標電話音質。
- Siri／捷徑（App Intents，不用 entitlement）：開始錄音、停止錄音、記錄飲食（openAppWhenRun，麥克風要前景）、唸最新報告、唸今天待辦；`DylanShortcuts` 有中英文說法。捷徑 App 可以設「連上車子藍牙 → 開始錄音」。CarPlay 語音對話類要 Apple 核准，沒做。
- 小工具（新 target `DylanWidget`，ios/DylanWidget/，bundle `<id>.widget`，App Group 同 App）：中／小尺寸，日期＋最新報告標題（錄音中紅色計時）、錄音／停止鍵；今天幾段、大卡／目標、幾項待辦；記錄飲食、翻譯、唸待辦。按鈕是 `dylan://action/…` 連結（打開 App 做，`WidgetBridge.handle`）。資料：App 寫 App Group UserDefaults 的 `widget_snapshot`（`WidgetShared.swift`，App 與小工具各一份、內容要一樣），錄音開始／停止、存記錄、打勾待辦、回到前景時更新。
- 即時動態（Live Activity，Phone-Info.plist `NSSupportsLiveActivities`）：錄音中計時（鎖定畫面、動態島，停止鍵）；即時翻譯中顯示最新一句譯文＋原文（iOS 沒有懸浮視窗，這是最接近的）。
- 模擬器驗過：小工具加到主畫面、數字正確（14 項待辦、最新報告）、按錄音鍵打開 App 開始錄音。真機的即時動態、藍牙麥克風、Siri 說法還沒驗。
- iOS 不做：Android Auto 媒體服務、懸浮視窗、三星日常。

## 遠距對話（兩地即時翻譯）
- 主機 `local-ai/talk.py`（`talk_test.py` 6 項）：大D的主機只轉送文字、不翻譯、不存檔（只在記憶體）。配對過的裝置開房 `POST /v1/talk` → 房號＋邀請碼＋邀請連結 `dylan://talk?url=&lan=&room=&code=`；對方 `POST /v1/talk/join` 不用配對，拿到只限這間房的 token（`X-Talk-Token`）；`POST /v1/talk/<room>/msg`、`GET /v1/talk/<room>?after=&wait=25` 長輪詢、`DELETE` 離開（開房的人離開 = 結束）。限制：每房 6 人、30 間、一句 1000 字、每人每秒 8 則、留 300 則、3 小時沒說話關房、邀請碼錯 10 次作廢。setup.sh 會複製 talk.py。**主機要重新部署**。
- Android `RemoteTalk` ＋ `ui/TalkScreen`（翻譯分頁右上「遠距對話」；dylan://talk 連結直接開）：自己說的話用 `LiveCaptions`（麥克風模式、停頓切句）每句送原文＋語言；對方的話用 ML Kit 翻成自己的語言（第一次自動下載模型），可朗讀、推手錶。邀請用分享選單傳（LINE 等）。
- 模擬器＋fake_host（8767）驗過：連結開啟 → 加入 → 收到中文翻成英文；模擬器說英文 6 句（照停頓）→ 對方收到定稿與語言。
- 注意：外面連主機是 http（固定 IP:48765），文字沒加密；對方要裝大D。iOS 還沒做。

## iOS：遠距對話（跟 Android d89d133、5b917c2）
- `ios/Dylan/RemoteTalk.swift`：`RemoteTalk`（開房 POST /v1/talk 要配對過；加入 POST /v1/talk/join 先試 lan 再試 url；長輪詢 GET wait=25 記 seq；離開 DELETE）、`TalkTranslateHost`（對方的句子用 Apple 翻譯翻成自己的語言，依來源語言換 session；iOS 17 以下只顯示原文；翻不了 → 先顯示原文並說明）、`TalkView`（推一頁；名字、開新對話、貼上邀請連結加入；房間裡：邀請連結分享／複製、成員、對方大字譯文＋小字原文、自己的話＋對方大概看到的、加入／離開系統行、朗讀開關、開始／暫停說話、錯誤用醒目的色塊；舊主機 404 not found → 請重新部署）。
- 自己說的話：`LiveCaptions` 只翻譯模式（翻成對方的語言），每句送原文＋辨識代碼，暫時句最多每 0.6 秒一次（line = m<行號>）。
- 入口：「翻譯」分頁右上「遠距對話」（對話中顯示「遠距對話中」）；dylan://talk 連結直接打開這頁並填好邀請。
- 同時修：翻譯分頁嵌的即時翻譯頁多畫了一層背景（ignoresSafeArea），蓋住分頁上面的按鈕和小分頁 → 嵌在分頁時不畫。翻譯佇列空的時候不再重設（之前會無限重畫卡住）。台語／客語錄音的人，翻譯「說的」預設改成台灣國語（之前會變成 zh-Hant-CN）。
- 模擬器用 fake_host（--port 48766）驗過：連結打開、加入、成員與系統行、收到英文句子、翻譯走到 Apple 翻譯（模擬器不支援翻譯，要真機）；對舊主機開房顯示「請重新部署」。真機的翻譯與兩支手機對講還沒驗。
- 遠距對話 v2：原聲＋翻譯（逐句）、通話對象、上線綠點、撥打 / 來電 / 未接、對話記錄回播。
  - 主機 talk.py：聯絡人身分（talk_contacts.json，只存名字、語言、token 雜湊、對象）、`/v1/talk/presence`（90 秒內＝上線，回來電）、`/v1/talk/call`（只能打給同房待過的人）、`/v1/talk/dismiss`、`/v1/talk/<room>/audio`（原聲片段，記憶體，每段 400 KB、每房 30 MB）。talk_test.py 9 項。**要重新部署主機**。
  - Android：`TalkAudio`（自己收音 VOICE_COMMUNICATION → 餵辨識＋剪每句原聲 m4a；播放原聲→唸翻譯，播放時送靜音給辨識）、`TalkStore`（對象、每台主機的身分、files/talks 記錄）、`RemoteTalk`（身分、撥打、上線回報每 20 秒）、`TalkScreen`（來電、未接、對象綠點、新對話、以前的對話回播）。
  - 模擬器驗過：加入 → 收到中文帶原聲 → 下載並播放 → 存進記錄。**還沒驗**：撥打 / 來電畫面、回播畫面、自己的原聲剪輯（模擬器麥克風沒聲音）、兩支真手機。iOS 還沒做。

## 留存功能（第一批，依產品規劃書）
- 今天：時間軸把即時翻譯（沒連錄音的）、遠距對話也排進「今天的記錄」；晚上 9 點到清晨 4 點顯示「今日回顧」卡（幾場錄音、熱量／蛋白質達標率、還沒做的待辦）。`ui/TodayExtras.kt`。
- 飲食：`FoodRepeat` 常吃的（30 天內同一道 ≥2 次）一鍵再記一次（照抄、換現在的餐別，不問 AI）；`FoodGoals` 健康目標（均衡／減脂控卡／增肌高蛋白／控糖穩血糖）套用每日目標預設，控糖加每日碳水上限 180 g，營養小提醒照目標講重點（App 提示詞＋主機 X-Food-Goal）。
- 錄音：`Vocab` 個人詞庫（錄音 → 設定）＋常替說話者取的名字，加進報告提示詞（Gemini、組合式、主機 X-Vocab base64）；說話者改名對話框有「常用的名字」一鍵選。
- 測試：RetentionFeaturesTest。主機改動要重新部署。

## 第二批：翻譯情境、報告匯出、就醫週報、AI 模式（依產品規劃書）
- 翻譯情境（`TranslateScene`，即時翻譯頁的情境列）：一般／照護居家（大字、慢速 0.8 朗讀）／商務（原文對照、不朗讀）／旅遊（朗讀）。選了就套字幕設定。常用片語＋自訂片語（長按刪除），點一下用 ML Kit 翻成對方的語言（「說的／翻成」裡不是畫面語言的那邊）、放大、念出來、可翻轉 180°。旅遊多「拍菜單／選照片」：照片 → Gemini（`GeminiReportGenerator.completeImages`，不加報告語言規則）翻成畫面語言。
- 手錶上下分割雙語：手機送字幕時帶原文（`原文\u001F譯文`），手錶沒在錄音時顯示分割畫面（上半原文倒過來給對面看），點一下關掉。
- 報告匯出（`ReportExport`）：詳情頁分享 → 文字／PDF（PdfDocument，A4）／Word（自己組的 docx zip）／Markdown。都在手機產生。
- 課堂講座模板：`report_domains.json` 新增 lecture（含選填 `extra` 欄位：心智圖大綱、名詞解釋、複習題）。App、主機的 domain_rules 都會加 extra；三個新章節標題有英韓對照。
- 就醫週報（`FoodReport`）：飲食 → 分析 → 「就醫週報」，近 7／30 天 → PDF／Word（摘要、平均對目標、每天一列含熱量長條、熱量來源、常吃的、控糖碳水超標天數）。
- AI 模式三選一（設定 → AI 引擎）：雲端（Gemini；進階可換組合式）／離線（Galaxy AI）／私有主機（大D的主機設定移到這裡面）。選雲端或離線時 `LocalHost.paused`，報告不交給主機（`LocalHost.active`），遠距對話照常用主機。
- 測試：ExportFeaturesTest。主機要重新部署（lecture extra、新章節標題）。

## 第三批：摘要跳原音、翻譯更正、手錶電量
- 摘要跳原音（`ui/ReportSeek`）：報告每個條列在手機上跟逐字稿比對（中日韓兩字一組、其他用單字，連續 1～3 段一起比），夠像就在後面顯示「▶ mm:ss」，點了播放器跳過去。不改提示詞，各家 AI 和舊報告都適用；逐字稿沒有時間就不顯示。
- 翻譯更正（`TranslateFixes`）：翻譯記錄長按一句 → 改譯文，也可以存「翻錯的詞 → 正確的詞」（依翻成的語言）。之後的即時翻譯、遠距對話、情境片語都會自動換掉。翻譯 → 設定 有清單可以刪。
- 手錶電量：手錶 App 打開時送 `/wristai/battery`（"百分比,充電中"），手機「今天」的手錶標籤顯示（6 小時內的才顯示，低於 20% 變色）。手機 manifest 有加這個路徑。
- 測試：SeekAndFixesTest。

## 第四批：對話自動換邊、從連結匯入、存到 Notion、翻譯錯誤回報
- 對話模式（即時翻譯工具列「⇄ 自動換邊」，`Settings.conversationMode`）：一句說完、譯文念完、安靜 1.6 秒（`LiveCaptions.TURN_MS`）就自動對調方向；還在說（有新的部分結果）就不換。沒有用語言偵測（各家辨識器支援不一），靠輪流說。
- 從連結匯入（`LinkImport`、`ui/ImportChooser`）：「匯入」改成選單——選檔案（音檔、影片）或貼連結（剪貼簿有連結會先填好）。直接的媒體檔連結手機自己下載（最多 300 MB）；其他網頁（YouTube 等）請大D的主機抓：`POST /v1/fetch_url`（`local-ai/fetchurl.py`，用 yt-dlp 只抓音訊、不轉檔，回傳檔案＋X-Title）。也可以從別的 App 分享連結（text/plain）或影片給大D。
- 存到 Notion（`NotionExport`）：錄音 → 設定 填 Notion 內部整合金鑰＋頁面連結；分享報告 →「存到 Notion」，存成子頁面（標題、條列、表格、段落；超過 90 個區塊分批加）。
- 翻譯錯誤回報：更正翻譯時「也回報給大D的主機」→ `POST /v1/feedback`，主機存到 `~/dylan-local/feedback.jsonl`（只留原文、譯文、更正、語言、版本、裝置 id）。
- 主機：requirements 加 yt-dlp（不固定版本；抓不到時 `~/dylan-local/venv/bin/pip install -U yt-dlp`），setup.sh 複製 fetchurl.py。測試：`python local-ai/fetchurl_test.py`。
- 測試：LinkAndNotionTest（SeekAndFixesTest.kt 裡）。

## iOS：遠距對話 v2、第一～四批（跟 Android ac7e1ec～e849caa）
- 遠距對話 v2：`TalkStore`（通話對象、每台主機的身分：id 在 UserDefaults、token 在鑰匙圈；記錄存 Documents/talks/<id>/talk.json＋原聲）、`TalkAudio`（`TalkClip` 從即時翻譯的音訊 tap 存最近 30 秒，一句說完剪成 AAC m4a；`TalkPlayer` 先播原聲再唸翻譯，播的時候辨識不聽）、`RemoteTalk`（開房／加入／接聽都帶 contact、撥打、拒接、上線回報：App 在前景每 20 秒）、`TalkView`（來電卡、未接、通話對象綠點、撥打、以前的對話＋回播）。App 其他畫面上方有來電橫幅（`IncomingCallBanner`）。
- 第一批：「今天」時間軸排進即時翻譯（沒連錄音的）與遠距對話、晚上 9 點到清晨 4 點「今日回顧」（快錄、總覽兩種排布都有）；飲食「常吃的」一鍵再記（`FoodRepeat`）；健康目標四選一＋碳水上限（`FoodGoals`，提示詞營養小提醒照目標、主機 X-Food-Goal）；個人詞庫（錄音 → 設定，`Vocab`，報告提示詞＋主機 X-Vocab）。iOS 沒有說話者改名對話框，所以「常用的名字」只用在詞庫。
- 第二批：翻譯情境列＋片語（`TranslateScenes.swift`，片語用 Apple 翻譯、iOS 18 以上）；旅遊「拍菜單／選照片」→ Gemini；手錶上下分割雙語（`原文\u{1F}譯文`，手錶沒在錄音時顯示，點一下關）；報告分享選單：文字／PDF（HTML → 系統列印引擎，A4）／Word（自己組的 zip）／Markdown／存到 Notion；課堂講座 extra 與三個新章節標題；就醫週報（飲食 → 分析，PDF／Word）；AI 模式三選一（設定，雲端／離線／私有主機：`LocalAI.paused`、`LocalAI.active`，遠距對話照常用主機）。
- 第三批：報告條列「▶ mm:ss」跳原音（`ReportSeek`，跟 Android 同規則）；翻譯記錄長按 → 更正譯文、存「翻錯的 → 正確的」（`TranslateFixes`，即時翻譯、遠距對話、片語都套用；翻譯 → 設定有清單）；手錶電量（手錶打開時 transferUserInfo `/wristai/battery`，手錶標籤顯示，6 小時內）。
- 第四批：即時翻譯工具列「自動換邊」（譯文念完＋安靜 1.6 秒對調）；匯入選單「貼上連結」（直接媒體手機下載，其他請主機 /v1/fetch_url）；翻譯更正可勾「也回報給大D的主機」（/v1/feedback）；Notion 金鑰存鑰匙圈。iOS 還沒有分享延伸功能，別的 App 分享「連結」給大D這條沒做（檔案照舊可以用「打開方式」）。
- 模擬器用 fake_host 驗過：邀請連結加入（帶聯絡人身分）、收到對方原聲＋同語言句子 → 下載原聲、存記錄；對方掛斷後撥打 → 20 秒內出現來電卡與綠點 → 接聽進房；情境列、AI 模式、匯出 PDF（中文、表格正常）。**還沒驗**：真機的 Apple 翻譯、自己的原聲剪輯（模擬器麥克風沒聲音）、兩支真手機、拍菜單、Notion、連結匯入、手錶分割字幕與電量。

## 遠距對話：使用者 ID 與加好友
- 每個人有一個 8 碼使用者 ID（像 K7MX-29QP，不用 0 O 1 I L）：遠距對話頁最上面「我的 ID」（取得、分享）。`talk.py` 的 contact 多 `uid`、`req_in`、`req_out`。
- 輸入對方 ID → `POST /v1/talk/friend`：對方收到好友邀請（上線回報的 `requests`），接受（`/v1/talk/friend/answer`）後雙方互為 peers ＝ 可以互打；對方也加過我 → 直接成為好友。還沒接受時我這邊顯示「等待對方接受」、不能撥打。
- 刪除好友 `/v1/talk/unfriend`：雙方都拿掉（要再加好友）。
- 註冊 `POST /v1/talk/register`：已有通話身分（X-Contact-Token）或配對過的裝置（Authorization）才能拿 ID；沒配對的人先用邀請連結加入一次對話就有身分。用主存取碼的都算同一台（dev "main"）。
- 限制：加好友每人 2 秒一次、每人最多 50 個沒處理的邀請；ID 有 31^8 種，猜不到。
- App：`TalkFriends`（註冊、加好友、接受 / 拒絕、刪除、上線回報的結果）；ID 欄位用英文全大寫鍵盤（注音鍵盤打不出來）。
- 測試：talk_test.py（12 個）；模擬器＋假主機走過：取得 ID → 對方用 ID 加我 → 接受 → 上線綠點、ID 顯示 → 撥打（對方收到來電）→ 刪除 → 用 ID 加回去（等待對方接受）。

## 遠距對話：獨立一頁
- 不再放在「翻譯」分頁裡：路由 `talk`（MainActivity），入口：主頁右上 📞（有來電、未接、好友邀請時紅色數字，`TalkEntryButton`）、翻譯頁「遠距對話」、邀請連結 dylan://talk、時間軸。全部只要設 `TalkPage.open = true`。
- 版面（`ui/TalkScreen.kt`）：頁首（標題＋我的 ID，點了分享）→ 分頁「好友｜最近｜我的」。
  - 好友：邀請連結卡、好友邀請（接受 / 拒絕）、上線中、其他好友（頭像依名字配色、綠點、ID、圓形撥打鈕；點一列可撥打或移除）、底部固定「＋ 加好友」；沒有 ID 的人走「用邀請連結」對話框（開新對話 / 貼連結）。
  - 最近：未接來電（回撥）、以前的對話依日期分組（時間、句數、分鐘、對方最後一句）→ 回播。
  - 我的：大字 ID（分享、複製、取得）、名字、說的語言、通話時「先播原聲」「唸出翻譯」開關。
- 來電：整頁來電畫面（頭像呼吸動畫、語言 ⇄、紅色拒接、綠色接聽）。App 開著（有通話身分）就回報上線，朋友打來不管在哪一頁都直接跳到來電畫面。
- 通話中：上方返回＋對方頭像、計時（對方加入才開始）與語言 ⇄；中間對話泡泡；下方三顆圓鈕：原聲（外框開關）、說話（大）、掛斷（紅）。電話圖示用 Material Call（掛斷＝轉 135°），不用 emoji（深色底看不清楚）。

## iOS：遠距對話使用者 ID、加好友、獨立一頁（跟 Android aaf8d21、2760085）
- `TalkFriends.swift`：註冊拿 ID（有身分用 X-Contact-Token，沒有就用配對的存取碼）、加好友、接受／拒絕、刪除；上線回報帶回 uid、requests、pending。`TalkStore.Contact` 多 `uid`。用哪台主機：配對過的那台，沒配對就用有身分的第一台。
- 遠距對話頁（`RemoteTalk.swift` 的 `TalkView`）：沒通話 → `TalkHome`（頁首＋我的 ID 點了分享、好友｜最近｜我的、底部固定「＋ 加好友」、「用邀請連結」對話框）；通話中 → `InCallView`（返回、頭像、計時從對方加入算、語言 ⇄、泡泡、原聲／說話／掛斷三顆圓鈕，用 SF Symbols 電話圖示）。加好友的 ID 欄位用英文鍵盤、自動大寫並排成 XXXX-XXXX。
- 來電：`IncomingCallView` 整頁蓋在 App 最上層（任何畫面），頭像呼吸動畫、語言、紅色拒接、綠色接聽。主頁右上 `TalkEntryButton`（快錄、總覽兩種排布都有）紅色數字＝來電＋未接＋好友邀請。翻譯分頁右上的「遠距對話」照留。
- 模擬器＋假主機走過：邀請連結加入 → 通話畫面計時 → 取得 ID → 對方用 ID 加我 → 主頁紅點 → 接受（主機雙方 peers）→ 對方撥打 → 整頁來電 → 接聽進房 → 掛斷。**還沒驗**：兩支真手機、自己用 ID 加別人（等待對方接受）、刪除好友。
- 更新：遠距對話改成底部分頁「對話」（`Tab.TALK`，跟翻譯一樣是獨立的功能），圖示是兩個對話泡泡（`TalkGlyph`，跟「通話」錄音的電話圖示分開），有來電、未接、好友邀請時加紅點。「今天」的功能列多一顆「對話」（跟翻譯並排）；翻譯頁不再有遠距對話按鈕，主頁右上的電話鈕拿掉。當分頁時頁首沒有返回鍵。
- iOS 跟上（Android 1.1.162）：底部分頁多「對話」（`Tab.talk`，快錄：今天｜錄音｜錄音鍵｜飲食｜翻譯｜對話；總覽也有），圖示兩個泡泡（`TalkGlyph`），有來電、未接、好友邀請時紅點；分頁裡的遠距對話頁沒有返回鍵、不畫自己的背景。今天的錄音卡在「翻譯」旁加「對話」，總覽在「即時翻譯」旁加「對話」。拿掉翻譯頁的「遠距對話」鈕與主頁右上的電話鈕。邀請連結、時間軸、來電接聽都切到「對話」分頁（`TalkPage.shared.presented`）。
- 修正：通話中按返回（系統返回鍵或左上箭頭）不再跳到「今天」，而是留在「對話」的好友清單、通話繼續，上面一條綠色「通話中：○○　回到通話 →」；不在通話時按返回才回「今天」。切到別的分頁時「對話」圖示是綠點（通話中）。每一通新的來電都會自動跳到來電畫面（之前那通還在響也一樣）。
- 換自己的語言：通話畫面右上「我說 ○○ ▾」點了選語言（`RemoteTalk.setMyLanguage`：存成「翻譯 → 說的」，麥克風開著就用新語言重新聽；之後對方的話也翻成新語言）；「對話 → 我的」的「我說的語言」也可以點了改。每句話本來就帶語言代碼，所以通話中換語言對方照樣翻得對。
- 鈴聲（`TalkRing`）：撥出去等接聽 → 回鈴音（ToneGenerator TONE_SUP_RINGTONE，媒體聲道）；有人打來 → 手機的來電鈴聲（循環）＋震動，照系統的鈴聲模式（靜音不響不震、震動只震）；接聽、拒接、掛斷、離開畫面就停。manifest 加 VIBRATE。
- 頭貼：「對話 → 我的」點頭像 → 選照片（系統相片挑選器，不用相簿權限）或移除。App 裁正中間正方形、縮成 256×256 JPEG（`TalkAvatars.square`），存 files/talk_av/me.jpg，傳到每台有身分的主機 `POST /v1/talk/avatar`（body JPEG，最多 64 KB，空的 = 刪掉）；主機存 talk_avatars/<id>.jpg，contact 記 `av`（版本＝時間）。`GET /v1/talk/avatar/<id>`（X-Contact-Token）只有自己、好友、互相有邀請的人拿得到。上線回報（peers、requests、calls）都帶 av，App 版本變了才抓（`TalkAvatars.sync`），主機上沒有自己的就補傳（`pushIfMissing`）。好友清單、邀請、未接、以前的對話、來電、通話中都顯示照片，沒有就用名字第一個字。talk_test.py 13 個。
- iOS 跟上（Android 1.1.164～1.1.166）：通話中左上返回或從左邊滑 → 縮小（`RemoteTalk.minimized`），回到好友清單、通話繼續，上方綠條「通話中：名字　回到通話 →」；沒通話時好友清單的返回回「今天」。通話中在別的分頁，「對話」圖示綠點。新的來電（新房間）重新響。通話中右上「我說 語言 ▾」、我的「我說的語言／更改 ▾」→ `changeLanguage`（存成翻譯的「說的」，麥克風開著就用新語言重聽）。`TalkRing`：撥出等接聽回鈴音（440＋480 Hz），來電鈴聲＋震動（ambient 類別，靜音開關就不響；iOS 不讓 App 用系統鈴聲，所以是合成的）。`TalkAvatars`：我的點頭像直接開相簿（選單裡再開相簿在 iOS 會被吃掉）、裁正方形 256 JPEG 0.85、傳到每台主機（全部失敗才報錯）、版本變了才抓好友的；好友、邀請、未接、最近（依名字）、來電、通話中都顯示。
- 模擬器＋假主機驗過：返回縮小、綠條、分頁綠點、換語言鈕、上傳頭貼、好友換頭貼後自動抓下來顯示、移除頭貼（每台主機都刪）。**還沒驗**：真機的鈴聲與震動、通話中換語言後重新辨識、從左邊滑。

## 遠距對話：點對點直連（WebRTC 資料通道）
- 主機只做「介紹」：STUN（`local-ai/stun.py`，UDP 3478，只回 XOR-MAPPED-ADDRESS，不轉送資料、不是 TURN）＋信令 `POST /v1/talk/<room>/sig {to, data}`（只有收件人的長輪詢收得到）。開房 / 加入 / 撥打帶 `p2p=true`，成員清單有 `p2p`，回應帶 `stun_port`。
- App（`TalkP2P`，io.github.webrtc-sdk:android:150.7871.04）：開房 / 撥打的人（owner）看到對方 p2p=true 就發 offer；對方收到 offer 才建 PeerConnection 回 answer；ICE 候選逐個送（trickle）。STUN 位址 = 主機位址的 host ＋ stun_port。
- 打通後（通話頁上方顯示「直連」）：文字和原聲片段走資料通道（JSON 文字框；原聲每塊 12 KB base64，`clip` 在那句 `line` 之前送完），主機看不到。打不通或斷了（顯示「經主機」）就照舊走 /msg、/audio。同一句兩條路都收到不會重複（`receiveLine` 看定稿就跳過）。
- 對方是舊版（p2p=false）就不發起直連。
- 通話結束一律走 `RemoteTalk.endCall()`（自己掛、對方掛 ended=true、長輪詢回 404/401＝房間不在了）：停麥克風、關直連、清掉「重新連線中」等錯誤。泡泡：翻譯跟原文一樣（兩邊同語言）只顯示一次。
- 直連只給兩個人的通話用（`directLink()`：通道開著而且房間剛好 2 人）。第三個人加入就關掉直連、全部經主機；他離開後開房的人會再發起直連。（之前三人時直連的兩人互傳就不經主機，第三個人收不到。）
- 路由器：外面的手機要問得到 STUN，家裡路由器要把 UDP 3478 轉到 Mac（跟 TCP 8765 一樣的位址）。沒轉的話同一個網路還是能直連，外面的大多會退回經主機。
- 測試：stun_test.py（4）、talk_test.py（14）；`local-ai/p2p_test_peer.py`（電腦上用 aiortc 扮另一支手機）＋模擬器：雙向直連文字、手機送 470 KB 原聲分 41 塊都收到。測試版 intent：`--es debug_talk_say 文字 [--es debug_talk_clip 檔案]`。

## 遠距對話：個人資料、好友名片、暱稱
- 個人資料（`TalkProfile`）：「對話 → 我的」的「個人資料」卡：簡介（120 字）、所在地、工作（公司／職稱）、也會說的語言（最多 8 個，用翻譯語言清單選）；時區自動（TimeZone.getDefault）。存在手機，`POST /v1/talk/profile` 傳到每台主機（contact["profile"]、pv 版本）；`GET /v1/talk/profile/<id>` 跟頭貼一樣只有自己、好友、互相有邀請的人拿得到。主機上還沒有就在上線回報時補傳（至少時區）。
- 好友名片（`ui/TalkProfileUi.kt` FriendProfileSheet）：點好友那一列或頭貼、通話中點對方頭貼 → 底部名片：大頭貼、暱稱 / 原名、ID、上線、當地時間（比你快 / 慢幾小時）、說的語言、也會說、所在地、工作、簡介；可以取暱稱（點了直接跳鍵盤）、撥打、移除好友（會再確認）。通話中打開的名片沒有撥打 / 移除。
- 暱稱只存在這支手機（talk_store 的 alias:<主機雜湊>_<id>），好友清單、未接、以前的對話、來電、通話中都顯示暱稱；名片上看得到原名。
- 測試：talk_test.py 15 個、TalkProfileTest（當地時間差、JSON）；模擬器：Ana 的資料顯示在名片、取暱稱 ProfeAna、我的所在地傳到主機 Ana 看得到。
- iOS 跟上（Android 1.1.168～1.1.169）：
  - 點對點直連：WebRTC 用 SPM `stasel/WebRTC` 157.0.0（exactVersion）。`TalkP2P.swift` 同樣的信令格式與資料通道訊息；開房／加入／撥打帶 p2p:true；owner 看到對方 p2p 就發 offer；通話標題列顯示「直連」／「經主機」；直連時部分句、定稿（含原聲分塊）直接送，不行就照舊 /msg、/audio；`receiveLine` 同一句已定稿就跳過。注意：Xcode 下載 binary artifact 曾卡住，可以把 zip 放到 ~/Library/Caches/org.swift.swiftpm/artifacts/（檔名照 URL 換底線）再建置。
  - 個人資料、好友名片、暱稱：`TalkProfile.swift`（我的 →「個人資料」卡、上線回報時每台主機補傳一次時區、`FriendCardSheet` 從好友列和通話中點頭像打開、暱稱只存手機並顯示在好友、未接、最近、來電、通話中）。通話中的換語言與名片合成一個 sheet（同一個 view 掛兩個 sheet 打不開）。
  - 模擬器＋假主機＋ p2p_test_peer.py（aiortc）驗過：來電 → 接聽 → DATA CHANNEL OPEN、標題「直連」、收到直連的一句；名片、暱稱（標題列與原名）；時區自動補傳。**還沒驗**：手機送出直連（模擬器沒麥克風）、原聲分塊直連、兩支真手機、外網直連（要路由器轉 UDP 3478）。

## 翻譯：已下載可用的語言
- 翻譯 → 設定 最上面「已下載可用的語言」（`DownloadedLangsCard`）：手機上有翻譯模型的語言（英文內建）＋有離線語音辨識的語言，每個標「離線翻譯」（我的語言和它的模型都在）、「離線辨識」（手機裝好離線語音）；我說的語言標「翻譯模型」。我的語言模型沒下載會提醒。對應 iOS 的選項 A。
## 遠距對話：群組（打字、貼圖、位置、群組通話；不傳照片）
- 主機（talk.py、server.py；talk_test.py 19 項）：好友組成群組，最多 6 人、每人最多 50 個群組。文字、貼圖、位置放在主機 7 天（每群最多 2000 則），存在 ~/dylan-local/talk_groups.json（600 權限）；沒開 App 的人上線再拿。**主機會暫存群組內容**（使用者同意）。
  - `GET /v1/talk/groups`（X-Contact-Token）→ {groups:[{id,name,owner,seq,members:[{id,name,lang,uid,av}]}]}
  - `GET /v1/talk/groups/<gid>?after=N&wait=25` 長輪詢 → {…群組, msgs:[{seq,from,name,lang,kind,at,…}]}
  - `POST /v1/talk/groups` {name, members:[好友 id]}；`POST /v1/talk/groups/<gid>/msg` {kind:"text",text} / {kind:"sticker",sticker:"e:👍"} / {kind:"location",lat,lon,acc,place}；`/add` {members}、`/leave`、`/rename` {name}、`/call` {name,lang}
  - msg kind 另有系統事件：created、add（who, who_name）、leave、rename（text）、call（room, code）。每人每秒最多 5 則；不收照片（kind 只認 text/sticker/location）。
  - 群組通話：`/call` 開一間房（不用直連），其他成員的上線回報 calls 裡多 `group`、`gname`；聊天室留一則 call（3 小時內可以「加入通話」= 一般 /v1/talk/join）。
  - 上線回報多 `groups`：{gid:{seq,name}}，App 用來算未讀、發現新群組。
- 修：3 人以上時直連只送給一個人 → 直連只在房間剛好 2 人時用，第 3 人加入就關掉（iOS、Android 1.1.171 都修了）。
- iOS（`TalkGroups.swift`）：對話頁分頁「好友｜群組｜最近｜我的」，群組有未讀紅點（「對話」分頁圖示也算）；建立群組／加人選好友（同一台主機）；聊天室：打字（別人的字在手機上用 Apple 翻譯翻成自己的語言，下面小字原文）、內建 24 個 emoji 貼圖（只傳代號）、傳位置（先確認、只傳一次，地圖卡點了開 Apple 地圖）、群組通話（右上電話鈕；整頁來電顯示「群組：名稱」）、改名、退出。聊天記錄手機留最後 2000 則。
- Android（`TalkGroups.kt`、`ui/TalkGroupsUi.kt`）：對話頁分頁「好友｜群組｜最近｜我的」，群組有未讀時顯示「●」、群組列有紅色未讀數，「對話」分頁圖示的紅點也算群組未讀；建立群組／加人（選同一台主機的好友，建立最多 5 位、加人補到 6 人）；聊天室：別人的字用 ML Kit 翻成我的語言（下面小字原文、套用翻譯更正）、24 個 emoji 貼圖（e:代號）、傳位置（先要權限、再確認、只傳一次，地圖卡點了開地圖 App）、群組通話（右上綠色電話鈕 → 主機開房讓其他人都響；聊天室的「通話」卡 3 小時內可以「加入通話」）、⋯ 選單（改名、加人、退出）；整頁來電顯示「群組：名稱」。打開的群組長輪詢，其他群組靠上線回報的 groups 算未讀；聊天記錄存 files/talk_groups，留最後 2000 則。
- 模擬器＋假主機驗過：別人建群組 → 未讀數 → 文字、貼圖顯示；手機送貼圖、位置（主機收到含地名）；群組通話響鈴、接聽、經主機。**還沒驗**：真機翻譯、3 人以上真的一起通話、兩支真手機。

## 遠距對話：群組邀請要接受、一對一聊天、通話中打字與貼圖、群組翻譯修正
- 主機（talk.py、server.py；talk_test.py 21 項）：
  - 建群組、加人改成「邀請」：被邀請的人在 `invited`，**接受才變成成員**（看得到訊息、群組通話會響）。`POST /v1/talk/groups/<gid>/accept`、`/decline`；上線回報多 `group_invites:[{id,name,from,from_name,av,members:[名字]}]`。群組 JSON 多 `invited`、`dm`。msg kind 多 `invite`（who, who_name）、`join`、`decline`（舊的 `add` 不再產生）。人數上限算成員＋邀請中。
  - 一對一聊天：`POST /v1/talk/groups/dm {to: 好友 id}` → 同一對好友固定一間（`dm: true`，不用邀請、不能加人、不能改名，不算在 50 個群組上限）。訊息格式跟群組一樣（text / sticker / location）。上線回報 groups 裡也有，`dm: true`。
- iOS：
  - 群組分頁：上面是邀請卡「○○ 邀請你加入「名稱」」＋成員＋「加入／拒絕」（加入後直接打開聊天室）；清單不列一對一聊天；成員列多「邀請中：…」。
  - 好友列多藍色「聊天」鈕（有未讀紅點）、好友名片多「聊天」：打開一對一聊天室（標題是對方名字，右上直接撥打）。
  - 通話中（一對一或群組）多打字列＋貼圖：打的字、貼圖當成一句送（一般 /msg，對方照常翻譯；Android 不用改也收得到），只有 emoji 的句子放大顯示。
  - 群組翻譯修正：先用 NaturalLanguage 偵測打的字是什麼語言（設中文、打英文也會翻），以前沒翻好的打開聊天室時重新排隊翻譯。
  - 修：邀請連結在頁面剛出現時打不開（延後開）、看過的邀請連結回頁面又跳出來；「對話」分頁鍵盤會把打字列推上來。
- 模擬器＋假主機驗過：邀請連結加入通話、通話中送貼圖（對方收到）、一對一聊天雙向（貼圖、英文字）、群組邀請卡→加入→聊天室。**還沒驗**：真機翻譯（模擬器沒有）、通話中打字（模擬器注音鍵盤）、Android 端的邀請／一對一（Android 要照做）。
- Android（1.1.198；`TalkGroups.kt`、`ui/TalkGroupsUi.kt`、`ui/TalkScreen.kt`、`RemoteTalk.kt`）照做：
  - 群組分頁上面是邀請卡（「○○ 邀請你加入「名稱」」、成員、加入／拒絕；邀請人有暱稱就用暱稱），加入後直接打開聊天室；「群組 ●」也算邀請。清單不列一對一。聊天室副標題多「邀請中：…」；加人、上限算成員＋邀請中。系統訊息 invite／join／decline，自己寫「我」。
  - 好友列多藍色聊天鈕（信封圖示，有未讀紅點），好友名片多「聊天」；一對一聊天室標題是對方（暱稱）＋頭貼，右上直接撥打，沒有 ⋯ 選單。聊天室（群組或一對一）現在由 `TalkGroups.chat` 決定，整頁顯示。
  - 通話中：貼圖鈕＋打字列（`RemoteTalk.sendTyped`：一般定稿句子，直連就走直連），只有 emoji 的句子放大顯示（`RemoteTalk.isSticker`）。
  - 群組翻譯：ML Kit language-id（`com.google.mlkit:language-id:17.0.6`，內建模型）偵測打的字，偵測不出來才用對方設定的語言；打開聊天室時，最後 200 則裡沒翻好的重新翻。
  - 模擬器＋假主機驗過：邀請卡 → 加入 → 聊天室（英文翻成中文、貼圖）；一對一：建立、對方西班牙文（設定是英文）偵測後翻成中文、我送出；通話中送貼圖和打字（主機收到）。**還沒驗**：兩支真手機、通話中對方收到打字句的翻譯（舊路徑，應該不變）。
## macOS：大D的主機管理 App（2026-11-29，Codex）
- `macos/` 是 macOS 14 以上的 SwiftUI App。從 worktree 根目錄執行 `bash macos/build-app.sh`，開啟 `macos/build/Dylan Host Admin.app`。
- 第一版為本機唯讀管理介面，使用 `GET /v1/health`、`/v1/models`、`/v1/jobs`、`/v1/devices`。顯示主機與模型狀態、排隊筆數、預估等待、工作狀態及配對裝置權限。App 只連回送位址，可選埠，存取碼只在記憶體保留，手動重新整理。
- 驗證：App 編譯、打包、簽署檢查與啟動；Swift 用戶端對 `fake_host.py` 讀取四個端點，驗過模型、處理中的測試工作、已配對裝置及錯誤存取碼。正式主機及 App 逐頁畫面未驗。
- 圖形化介面改版：macOS 原生側欄分主機概況、工作佇列、配對裝置與模型。概況顯示摘要卡及 Swift Charts 長條圖，圖表只統計登入身分有權讀取的工作。工作表可依狀態篩選，連線在獨立視窗設定，工具列支援 ⌘R 重新整理。新版編譯、簽署檢查及啟動通過；新版連線後畫面待驗。
- 主機概況新增「Mac 系統資源」：開機時間及已運作時間取自 macOS 本機開機時間，儲存空間以家目錄磁碟為準，記憶體顯示全機實體 RAM 使用量估計（含壓縮與有線記憶體，排除可清除及檔案快取）。概況開啟時每 5 秒更新，未連線也可查看；已驗證實機讀值、SwiftUI 面板渲染、App 建置簽署及啟動。
- macOS 圖形模組：系統資源分成三張卡，運作時間以天、時、分呈現，儲存與記憶體以圓環及容量數字呈現。服務指標和模型頁沿用同一套卡片，工作及裝置明細保留原生表格。系統資源卡已渲染檢查，App 已重新打包、簽署並啟動。
- macOS 單頁總覽：側欄頁籤合併為垂直捲動總覽，模型、工作與配對裝置均使用卡片，工作篩選與工具列重新整理保留。已以模擬資料在 760 pt 寬度渲染全頁檢查。
- `/v1/health` 新增 `service_started_at`、`models_ready_at`（Unix 秒）。前者為後台程序開始初始化，後者為當前模型組最近就緒時間，載入或不可用回 null。macOS 單頁用獨立卡顯示時間與經過時間，舊主機無欄位時照常顯示其他資訊。已驗隔離假主機端點、Swift 解碼（含舊版回應）及畫面。jobs_test 10/10、talk_test 19/19。正式主機尚未部署。
- macOS 緊湊總覽：移除主視窗 ScrollView，內容卡依內容高度配置。工作和裝置每頁兩筆，既有工作篩選保留，任一頁可用前後按鈕，模型選項在卡片內按鈕展開。已使用多筆資料測最小視窗 930 × 550 pt 的渲染，以及未連線畫面。
- macOS 後台復原：`LocalService` 讀取本機使用者域 `com.dylan.localai` 狀態。停止時以不帶 `-k` 的 kickstart 啟動，未載入且存在該 LaunchAgent 設定時 bootstrap；執行中需確認且僅在工作檔與最近 API 狀態都未顯示忙碌時 kickstart -k。無法讀佇列或疑似上傳時阻擋中斷。錯誤紀錄讀取最後 128 KiB／250 行，只顯示分類和時間並可篩錯誤。測試以注入的 launchctl 驗證 5 項情況；真主機僅唯讀查狀態，未實際重啟。

## 遠距對話：群組成員名單、建立者移出成員／收回邀請（2026-11-29，Claude Android）
- 使用者回報「無法顯示與管理群組成員」。
- 主機（talk.py、server.py；talk_test 22 項）：`POST /v1/talk/groups/<gid>/remove {member}`：只有建立者（owner）可以；對象是成員就移出，是邀請中就收回邀請；不能移除自己（要用 /leave）；一對一不行。回傳群組（同 /add）。群組留一則 msg kind `remove`（who, who_name）。被移出的人：群組從上線回報 groups 與 /v1/talk/groups 消失，讀取回 404。**要在 Mac 上重新部署大D的主機才有。**
- Android（`ui/TalkGroupsUi.kt` 的 `MembersDialog`、`TalkGroups.remove`）：聊天室點標題（或 ⋯ →「成員」）打開成員名單：頭貼、名字（好友有暱稱用暱稱，自己寫「我」）、語言、ID、「建立者」標籤；下面「邀請中」（等待對方接受）。建立者每列有「移出」／「收回邀請」（先確認）；別人看到「只有建立群組的人可以移出成員。」；還有空位就有「加人」。系統訊息「{0} 把 {1} 移出群組」；被邀請／被移出的人名字一律先用好友暱稱。
- 另修：分享我的 ID 的文字改成「在大D →「對話」→「加好友」輸入」（舊的寫「翻譯 → 遠距對話」；舊 key 留著給 iOS）。
- iOS 要照做：成員名單（點聊天室標題）、建立者移出／收回邀請、remove 系統訊息、分享 ID 的新文字（新 key 已有 en、ko）。
- 模擬器＋假主機驗過：非建立者看名單（只有說明、沒有移出鈕）；建立者建群組 → 收回 Bob 的邀請 → 移出 Ana（Ana 讀取變 404）；對方（建立者 Ana）把我移出 → 我的群組清單少了那個群組。
- **iOS 已照做（2026-11-29，Claude iOS）**：`TalkGroups.swift` 的 `GroupMembersSheet`、`TalkGroups.remove(_:member:)`；聊天室點副標題（成員那行）或 ⋯ →「成員」打開；建立者有「移出」／「收回邀請」（先確認）；系統訊息 remove；上線回報裡沒有的群組就從手機拿掉（打開中的聊天室與表單會自己關掉，不會剩空白頁）；分享 ID 用新文字。模擬器＋假主機驗過：非建立者看名單（建立者標籤、只有說明＋加人）、被建立者移出 → 表單與聊天室關掉、群組清單少了那個群組。主機已部署（bak21）。
- macOS 自動連線與刷新：本機 launchd 服務執行時從 `~/dylan-local/config.json` 讀取連接埠和存取碼。App 不另存或顯示自動讀取的存取碼，只連本機回送位址。手動連線可供本機測試主機使用。前景立即抓取一輪，間隔 8 秒再抓取服務、模型、工作與裝置，離開前景時取消輪詢，保留 ⌘R。Swift 測試 8 項通過，正式主機已觀察到 App 完成兩輪本機認證與刷新。
- macOS 管理操作：管理者可在模型卡切換語音／語言模型、由配對裝置列設定或取消管理者及停用裝置，以及從工作列取消／刪除工作。操作均需確認。App 使用既有 `/v1/config`、`/v1/devices/admin`、`/v1/devices/revoke` 與 `DELETE /v1/jobs/<id>`，成功後刷新，模型載入狀態由既有輪詢更新。
- 遠距對話統計：`/v1/health` 宣告 `talk_stats` 能力，`GET /v1/talk/stats` 僅限管理者，回傳 90 秒內活躍、去重好友關係、群組與保留期訊息、群組檔案大小及 STUN 狀態。統計群組及訊息排除一對一，訊息計數包含文字／貼圖／位置。舊主機仍可顯示其餘資料。
- macOS 自用安裝包：`bash macos/package-app.sh` 產生 DMG，內含附大D圖示的 App 與 Applications 捷徑。驗證：Swift 測試 8 項、jobs 10 項、talk 22 項、管理 HTTP 2 項、Swift 用戶端對假主機測試、最小視窗排版、DMG 掛載與簽署。正式主機尚未部署統計端點。
- 遠距對話連線管理：管理者的唯讀 `GET /v1/talk/activity` 回通話參與者、最近 40 秒內有輪詢的文字聊天室，以及 90 秒內活躍的上線者與時間。文字聊天室狀態來自既有手機 API 的輪詢，沒有收集鍵盤輸入或訊息內容。管理者確認後可用 `POST /v1/talk/activity/end {room}` 結束通話，手機收到既有 `ended=true`，群組成員和已存訊息保留。macOS 頁面維持免捲動，連線明細使用彈出視窗。已驗證 talk 24 項、管理 HTTP 3 項、Swift 測試 8 項及假主機的 Swift 用戶端與版面。

## 翻譯與通話負載工具（2026-11-29，Codex Windows）

- 記憶體／量更新：`memory_probe.py` 用標準函式庫與平台原生命令唯讀採樣，Windows可用實體記憶體＋Working Set、Linux MemAvailable／VmRSS、macOS沿用SystemResources近似占用＋可得Physical Footprint／壓縮／Swap／壓力。RSS、Footprint、全機用量不相加。`--server-pid`僅能搭配回送網址，PID不進可攜profile。採樣獨立於health輪詢，分baseline/load/recovery；容量額外判全機餘裕（預設10%）、Swap每級增長（預設256MiB）、critical與採樣完整性。warning如實保留，未知欄位null。20項HTTP＋6項probe測試通過，修正極短測試窗口造成的排程不穩定。
- 最高通過級別附成功次／分鐘與固定等長樣本輸入字元／分鐘，混合長度不外推，分列最高觀測吞吐量與達服務門檻的吞吐量。Mac讀回前次7人41.7句／分鐘，16字樣本約667字元／分鐘（11.1字元／秒）；6人40.5句／分鐘，8人39.7句／分鐘且不達延遲／錯誤門檻。
- 本輪正式記憶體僅空載30秒與停止後30秒：全機占用峰值12.44／12.50GiB、最低餘裕3.56／3.50GiB、壓縮峰值6.71／6.64GiB、Swap約9.32／9.31GiB、每段30筆皆warning（level2）。另以footprint與vmmap確認服務Physical Footprint8.79GiB、生命期峰值8.91GiB，RSS19.41MiB不代表完整負擔。模型／GPU各別歸因未知。
- 本次在已知warning且約9GiB Swap背景下再做1～8人正式壓測，被自動審核以可能造成服務退化、未獲使用者針對該已知風險明確批准而拒絕；沒有以其他路徑重試加壓，只完成唯讀診斷。含記憶體的持續翻譯容量仍待當下使用者批准後實測，不能沿用舊7人作新結論。

- 正式主機情境結果（Mac Codex 執行，Windows 讀回，2026-11-29）：Mac mini Apple M4、10 核 CPU、16 GB 統一記憶體，`mlx:mlx-community/Qwen3-8B-4bit`，本機 loopback HTTP，開始前確認就緒與無工作。單人固定樣本各 3 次／逾時 60 秒：16 字中翻英首段 P95 1.21 秒、完成 2.15 秒；186 字中翻英 1.66／14.50 秒；16 字中翻韓 0.62／1.75 秒，均 3 成功、0 失敗。
- 正式短句中翻英容量短測：每級新增請求 20 秒，使用者完成後停 1 秒，最少成功樣本改為 3。完成 P95（秒）依並行 1／2／4／6／7／8 人為 1.54／2.75／5.57／8.66／9.04／10.97。7 人 20 成功、0 失敗；8 人 20 成功、1 失敗（4.76%），完成 P95 與失敗率都超出 10 秒／1% 門檻，故本輪界線為 7 通過、8 失敗。這不是長時容量保證，長句與韓文只有單人，未測 STT、翻譯品質、手機本機模型或跨網路。
- Windows 隔離 HTTP 使用真實 Rooms 的單輪通話觀測：2 人 12 筆送達 P95 18.1 ms；20 人／10 通一對一 120 筆 P95 509.2 ms；60 人／10 通六人群組 600 筆 P95 1028.0 ms；60 人群組附 69632 bytes 合成原聲，600 筆 P95 511.8 ms、600 次原聲下載比對通過。所有訊息皆送達，但三種多人情境超過 500 ms 目標；各只跑數秒，不能認證正式容量或推論附音訊更快。

- 正式 Mac 主機初測發現新版串流使用 `choices[].delta` 字串，測試工具原先只認 `delta.content` 物件。已同時支援兩種格式並新增回歸，原始解析失敗不能當硬體容量結果。連同通話持續在線與保留期修正，共 17 項測試通過。

- 情境驗證修正：主機 MAX_ROOMS=30 包含結束後暫留 60 秒的房間。通話 capacity 改為整階段保持同一批房間連線，持續傳訊，級間預設 cooldown 65 秒；一般模式保留原本固定句數與反覆開房行為。新測試覆蓋每級只建立目標房間數，以及 30 次快速關房後受限／虛擬時鐘 61 秒後恢復。Windows 的 2／20／60 人短輪報告只代表隔離 HTTP 與真實 Rooms 邏輯，不能當正式主機容量。

- 容量模式更新：`--capacity` 自動倍增至首次超標，再二分到相鄰人數／通話數。依成功主要操作 P95、完整操作失敗率、health 與模型就緒狀態、最少樣本、實測峰值並行判定 passed／failed／inconclusive。報告顯示最高通過與最低失敗總人數；到設定上限全過只回報已測下界。預設翻譯 P95 10 秒、通話送達 P95 0.5 秒、health P95 2 秒、失敗比例 1%、20 筆成功延遲樣本，每級 60 秒。樣本不足須延長測試，峰值不能推論全程維持。
- `load_profiles/translation.json`、`call.json` 可跨 Windows／Mac／Linux 沿用，`--profile`／`--save-profile` 支援 CLI 覆寫；設定不含憑證／網址／樣本路徑。複製單支程式、profiles 與樣本即可重測，`--label` 識別主機。15 項隔離 HTTP 測試通過，已知並行上限為 2 的主機被工具測出 2 人通過、3 人失敗。正式模型與硬體極限未驗，測試端執行緒／頻寬也可能構成瓶頸。

- `local-ai/load_test.py`，Python 3.9+ 標準函式庫，Windows／Mac CLI。`translation` 透過既有 chat completions SSE 測主機 LLM 翻譯，記錄第一段非空文字與完整回應延遲；`call` 測房間建立、2～6 人加入、輪流發訊與其他成員並行長輪詢，可選原聲上下載逐位元組比對，finally 離開自己的測試房間。
- 支援並行級別、每位次數、階段持續時間、句間停頓、暖機、請求逾時與失敗比例停止升壓。固定並行閉迴路，每兩秒測 health，輸出離線 HTML（含 P95 圖）、JSON、CSV。失敗與中止結束碼 1。報告省略憑證、URL、房號、文字與音檔內容，保存模型 ID、樣本字數與 SHA256 供比對。
- 首版範圍：尚未測手機端辨識／翻譯、翻譯品質、好友來電通知、群組邀請、P2P SDP/ICE 或音訊延遲／抖動／遺失，無 CPU/GPU 採樣或混合模式。測試開房會依既有 API 建立聯絡人，建議用隔離主機。
- 使用說明 `local-ai/LOAD_TEST.md`。驗證使用真實 `talk.Rooms` 加隔離 localhost HTTP，覆蓋並行串流、群組投遞、原聲完整性、503 脫敏、串流中斷、時限、暖機失敗、使用者中止與百分位計算。正式主機負載與 Mac 執行尚未驗證；未修改或部署主機 API。
## 車機（Android Auto）上的遠距對話通話（2026-11-29，Claude Android）
- 使用者問「車機上能用通話功能嗎」→ 做了。只有 Android（iOS 的 CarPlay 不在這次範圍）。
- `CarMediaService` 多一個分頁「對話」（今天｜對話｜報告）：
  - 通話中：「掛斷」、「開／關麥克風」。
  - 來電：「接聽：○○」（群組通話副標題是「群組：名稱」）。
  - 未接來電（一對一、對方是好友）：「未接：○○」，點了回撥。
  - 好友（上線中在前，最多 20 位；還沒接受的不列）：點了撥打。
- 播放器：來電時響鈴（`TalkRing`）＋標題「來電：○○」，按播放＝接聽、按暫停＝拒接（dismiss）。通話中標題「通話中：○○」，自訂按鈕「掛斷」「開／關麥克風」，按暫停＝掛斷。掛斷後標題回到「大D」。
- 車機服務一開就 `RemoteTalk.startPresence`（App 沒開也收得到來電）。
- Android 不讓 App 在背景開麥克風 → `TalkCarActivity`（透明跳板，跟 `RemoteRecordActivity` 同一招；鎖屏也能開）：撥打／接聽 → 等接上 → 開 `TalkCallService` → 自動開麥克風（開車不用按）→ 關掉。需要「顯示在其他應用程式上層」，沒有就發全螢幕通知，在手機點一下。
- 新的 `TalkCallService`：遠距對話通話中的麥克風前景服務（通知「遠距對話通話中」＋「掛斷」）。通話畫面出現時也會開，所以在手機上通話時退到背景、關螢幕，麥克風也不會被系統靜音。通話結束自己關。
- 測試用（debug 版）：`am start -n com.example.wristai/.MainActivity --es debug_car_play <id>`，id 可以是 `play`、`pause`、`action:talk_mic`、`action:talk_hangup`、`talk_call:<聯絡人 id>@<主機>`，前面加 `delay:` 會等 5 秒（先按 Home 測背景）；logcat「CarTest」印出各分頁內容。
- 模擬器＋假主機驗過（App 在背景）：對話分頁清單；Ana 來電 → 播放器「來電：Ana」→ 播放接聽 → 通話中、麥克風自動開（AudioRecord active、silenced:false）→ 關／開麥克風 → 暫停掛斷（主機收到 DELETE、前景服務關、麥克風釋放）；從車機撥給 Ana → 接上、麥克風開 → 掛斷鈕。**還沒驗**：真的車機（Android Auto 要開發者模式「未知來源」）、車上喇叭／麥克風的回音、手機鎖著時的跳板。
- 另修（iOS 回報「翻譯晚一則才出現」時順便查的）：Android 群組聊天好幾則同時翻好時，`_msgs` 讀改寫會互相蓋掉，有一則一直沒譯文 → 改成 `MutableStateFlow.update` 原子更新（輪詢合併時也保留已經翻好的譯文）。驗過：三則同時到，三則都有譯文。
## 翻譯 → 設定：語言下載顯示（2026-11-29，Claude iOS，照 Android `TranslateHub.kt`）
- `TranslateLangs.swift`：`AppleTranslateModels`（Apple 翻譯跟「我說的語言」互翻的狀態：installed／downloadable／busy；`download()` → `PrepareTranslationHost` 用 translationTask 呼叫 `prepareTranslation()`，同一組語言重下載用 `config.invalidate()`）、`DownloadedLangsCard`（= Android DownloadedLangsCard）、`OfflineModelsCard`（= Android OfflineModelsCard，少了刪除與只用 Wi-Fi：iOS 由系統管理）、`LangBadge`。
- `Hub.swift` 的 `TranslateSettingsView`：最上面「已下載可用的語言」，朗讀下面「離線翻譯模型」。

## 遠距對話：訊息帶語言簡碼（2026-11-29，Claude Android）
- 使用者要求：傳的訊息加上語言種類的簡碼，讓對方知道，方便多方翻譯。
- 主機（talk.py；talk_test 26 項）：群組／一對一的文字訊息收 `lang`（像 en、zh-TW、nan-TW，`LANG_RE`；不合格式或沒給就用對方設定的說話語言，跟以前一樣）。通話的句子本來就有 lang。**要在 Mac 上重新部署才會存傳送端給的 lang**（舊主機會忽略，不會壞）。
- 傳送端決定語言（`TalkGroups.sendLang`）：ML Kit language-id 偵測打的字；跟我設定的說話語言一樣就送完整設定（zh-TW），不一樣送偵測到的（en、es…）。偵測不出來（太短）：看文字（韓文 ko、假名 ja、漢字 zh）；只有拉丁字母、而我說的是中日韓等非拉丁文字 → en；其他 → 我的設定。`ar-Latn` 這種羅馬拼音猜測不算（Hello Ana 曾被猜成 ar-Latn）。通話中打字（`RemoteTalk.sendTyped`）也用同一套；貼圖用設定的語言。
- **2026-11-29 使用者改：簡碼不用顯示出來** → 畫面上的標籤拿掉了（訊息裡照樣帶 lang，接收端翻譯照樣用）；下面「顯示」這段只是當時的做法，現在不顯示。iOS 也不用做標籤，只要送出時帶 lang。
- （已拿掉）顯示：簡碼 `TranslateLangs.code`（zh-TW → ZH、en-US → EN、nan-TW → NAN），小框標籤 `LangTag`。
  - 群組／一對一聊天：時間旁邊「EN → ZH」（翻過）或「EN」（沒翻、自己的）。原文語言用接收端偵測到的（Msg.src，存在手機），沒有才用訊息的 lang。打開聊天室時，還沒標語言的舊訊息會偵測一次（自己的只標、不翻）。
  - 通話泡泡：下面一樣有「ES → ZH」／「ZH」。
- 翻譯：接收端還是先偵測、偵測不出來才用訊息的 lang。
- iOS 要照做（同樣的送出 lang、標籤；NaturalLanguage 偵測太短時的規則照上面）。
- **iOS 已做（2026-11-29）**：`TalkGroups.sendLang(_:mine:)`（NLLanguageRecognizer；太短看文字：韓 ko、假名 ja、漢字 zh；拉丁字母＋我說非拉丁文字 → en），`TalkGroups.send` 的 text、`RemoteTalk.sendTyped` 都帶；不顯示標籤。
- 模擬器＋假主機驗過：Ana 送 en（EN → ZH）、es（ES → ZH）、沒帶 lang 的法文（偵測 FR → ZH）；我打 Good night everyone → 主機存 en、標 EN；Ok thanks（太短偵測不出來）→ en、EN。**還沒驗**：通話泡泡的標籤畫面、真機。

## 遠距對話：雙方可以同時說話（2026-11-29，Claude Android）
- 使用者回報：通話時（直連）無法接受同時語音傳入。原因（主機轉送也一樣，直連只是句子、原聲來得更快更密）：
  1. 播對方的原聲＋翻譯時，`TalkAudio.Mic` 送**靜音**給辨識（防止把喇叭的聲音當成自己說的）→ 播放期間我說的話全部丟掉。
  2. 每句先播原聲、再唸翻譯，一句 5～10 秒；對方一直說就一直在播 → 我一直說不進去。
  3. 翻譯朗讀走媒體聲道（`USAGE_MEDIA`），手機的回音消除管不到。
- 改法（Android）：
  - `TalkAudio.Route`：通話開始切 `MODE_IN_COMMUNICATION`，沒戴耳機用喇叭、有耳機（有線／USB／藍牙／車上）走耳機；通話結束改回一般。Android 會在通話模式的 App 幾秒沒錄音也沒播放時自己改回一般 → 開麥克風、每次播放前再確認一次（`Route.apply`）。需要 `MODIFY_AUDIO_SETTINGS`（一般權限，已加進 manifest；沒有的話 setMode 會被系統拒絕）。
  - `Mic`：明確打開 `AcousticEchoCanceler`、`NoiseSuppressor`。**有回音消除或戴耳機就不再送靜音**；兩個都沒有（例如模擬器）才退回舊做法。
  - `Player`：原聲、翻譯朗讀都走 `USAGE_VOICE_COMMUNICATION`（`Speaker.speak` 多 `usage` 參數）；我在說話（麥克風 RMS > 1800，0.7 秒內）時原聲降到 30% 音量；排著的超過 2 句就只唸翻譯、不播原聲。
  - 漏網的回音：`TalkEcho`（新檔，純 Kotlin，`TalkEchoTest` 3 項）：記住最近 20 秒播出來的對方原文、翻譯；我辨識出來的句子跟其中一句的字兩兩組合（bigram）重疊 ≥ 60%（用短的那句當分母，聽到一部分也算）就當回音，不送、不顯示。少於 4 個字不判斷（「好」「OK」不會被吃掉）。
- iOS 要照做：通話時 AVAudioSession `.playAndRecord` + `.voiceChat` 模式（內建回音消除）、`.defaultToSpeaker`，播放時不要停辨識；同樣的回音文字比對規則。
- **iOS 已做（2026-11-29）**：`LiveCaptions.talkCall`（RemoteTalk 開麥克風時設）→ `.voiceChat`＋`inputNode.setVoiceProcessingEnabled(true)`（iOS 17 起不壓低我們自己的播放）；有回音消除或耳機 → `talkDuplex`：播放中照樣送辨識、原聲片段不再剪成靜音；`TalkPlayer`：我在說話（RMS > 0.05，0.7 秒內）原聲 30%、通話中排 ≥ 2 句就只唸翻譯；`TalkEcho.swift` 同 Android。模擬器沒有回音消除 → 照舊。真機還沒驗。
- 模擬器驗過：撥出 → 開麥克風 → 音訊模式 `MODE_IN_COMMUNICATION`、走喇叭、收音 VOICE_COMMUNICATION 沒被靜音；過 10 秒還是通話模式；掛斷 → 回 `MODE_NORMAL`、麥克風放掉。模擬器沒有回音消除（`echoCancel=false`），所以模擬器上還是舊的播放時送靜音。**還沒驗（一定要真機）**：兩支真手機同時說話、喇叭模式的回音大小、回音比對有沒有誤吃真話、藍牙耳機／車上。

## 翻譯「說的語言」：「線上」標籤改成「未下載」（2026-11-29，Claude Android）
- 使用者要求：語言清單的「線上」改為「未下載」，免得以為已經可以用。Android：`ui/TranslateLangPicker.kt` 的 `RecogBadge`（ONLINE → 「未下載」，灰色）；其他兩種不變（「離線」綠、「可下載離線」青）。新字串「未下載」（en、ko）。
- iOS 要照做：`LiveTranslateView.swift` 語言列的「線上」（手機上／線上）改成「未下載」。
- 模擬器上每種語言都能下載離線，看不到這個標籤；Fold5 上才有只有線上辨識的語言。
- （同一天再改）使用者要求「離線」二字改為「本地」（英文 Local、韓文 로컬）：Android 所有「在手機上處理」意思的「離線」都改了（語言標籤「本地」、「可下載到本地」、本地翻譯模型、本地辨識、本地語音、AI 引擎「本地（Galaxy AI）」、辨識錯誤訊息等）；設定裡的統計改成「本地已裝 {0} 種、可下載 {1} 種、未下載 {2} 種」。**好友狀態的「離線」（不在線上）沒改**。新字串都有 en、ko；舊字串留著給 iOS。iOS 要照做。

- macOS 管理 App 使用 `macos/Assets/AppIcon.png` 專用深藍綠與薄荷綠圖示，建置時產生 ICNS。已驗證 App 簽署及 DMG。
- macOS 總覽分兩區且維持單視窗免捲動。系統狀態含 Mac 資源、launchd、模型啟動時間及設定。使用狀態含遠距對話與上線者、翻譯可觀測性、主機報告及飲食工作分布（沿用工作 API）、佇列與配對裝置。手機翻譯目前未回報主機用量，卡片顯示無資料。已驗證 930 × 660 pt 版面及 Swift 測試。此次改版只改桌面 App。
- macOS 工具列「外觀」提供跟隨系統、淺色、深色。透過 AppStorage 記住偏好，使用 SwiftUI 色彩配置套用至視窗。已驗證三個選項映射、淺色與深色渲染及 DMG。
- 主機 AI 計量：本機報告、飲食分析與 AI API 共用模型計量。SQLite 儲存模型回報、估算或未知計數，並將工作提交當下的使用者歸屬存入佇列。共用碼列在 shared，配對裝置可由管理者分配給同一個使用者。改派不改歷史。macOS 可依日期、功能與使用者查詢，並下鑽逐次模型呼叫。未涵蓋手機端翻譯與直連雲端。已驗 HTTP 權限與兩台裝置合計、改派歸屬、報告分段、串流估算、Swift 端串接與版面，DMG 已重包。正式部署須一起更新 usage.py 與 server.py。
- 使用者總覽：管理者專用 `/v1/usage/users` 根據已驗證的配對裝置關聯整合姓名、最新活動、通話與文字聊天室數、配對裝置及指定時間的用量。跨裝置同一房間去重，未連結的訪客與共用碼分開。macOS 把使用者卡放在使用狀態主位置，顯示上線／離線／未連結和今日 token，點開可看個人與用量明細。已驗管理 HTTP 4 項、talk 25 項、Swift 8 項、用戶端解碼及最小視窗渲染。正式主機要同步更新 server.py、talk.py、usage.py。
- 正式主機已部署 codex/mac@7e1ea02（bak22）。首次 bootstrap 失敗後已重新載入並驗證模型、STUN、AI 用量、使用者總覽、裝置歸屬與遠距對話端點。新版管理 App 已實際讀取正式使用者總覽。
- macOS 三區總覽將後台執行、模型就緒及 STUN 放最上方的主要區。次要區顯示資源、模型設定、遠距活動和報告工作。使用者區包含上線、個人用量及配對裝置。正式主機資料與未連線版面均已渲染驗證。
- macOS 主要區使用大燈號表示後台、模型與 STUN。綠色正常，紅色停止或故障，黃色載入或待確認。各燈附符號與文字。已驗證正式資料在 930 × 780 pt 視窗的兩種外觀。
- macOS 下方左右欄以內容寬度配置，左為次要、右為使用者。右欄保留名單及裝置所需的空間，其餘給左欄。已驗證不同寬度與免捲動排版。
- macOS 資源卡移至主要燈號下方。使用者與配對裝置各自使用連續清單，筆數多時在卡片內捲動。已驗證各 0、2、50 筆時，930 × 800 pt 最小視窗可呈現完整總覽。
- macOS 主要區共用同一個三欄配置，上方為服務、下方為資源，兩排欄寬與間距一致。每排基於最高卡片對齊邊界。已驗證兩種視窗寬度及免捲動。
- macOS 將重啟及錯誤紀錄收進燈號同列，時間資訊以單列呈現。使用者欄加寬，姓名與 token 用 16 pt、狀態保留文字和燈點，預設連續顯示三筆。已用測試名單驗證兩種外觀於 930 × 760 pt 可免捲動。
- macOS 主要區的模型卡顯示現用 ASR／LLM。STUN 顯示直連用途、預設 UDP 3478 及主機運作狀態；本機啟動與外網可達性分開標示。Mac 資源卡標示開機至今。此變更只改 UI。
- macOS 保留上方整寬主要區。下方左為次要（模型設定、遠距對話、報告直向排列），中為使用者，右為配對裝置。兩份名單維持連續捲動，在三種寬度和 50 筆測試資料下免整頁捲動。
- macOS 遠距對話在主要區第三整排，依即時、統計、操作分配寬度。活動 API 無資料時，通話與文字聊天數顯示破折號。已驗證版面和 DMG。
- macOS 總覽採共用字級，覆蓋主要服務、資源、遠距、使用者、裝置、報告與明細。已用版面渲染比較字級前後及連線狀態，並驗證 DMG。

## macOS 管理 App 的軟體版本

總覽次要欄顯示 iOS、iPadOS、Android、watchOS、Wear OS，以及本機 macOS 管理 App 的版本。行動端數字以各平台最近確認的發行或安裝紀錄為準；未有紀錄時顯示「未回報」。各平台確認新版本後更新 `macos/software-versions.json`，管理 App 重新打包後即顯示新紀錄。macOS 本機版本由打包腳本依共用版本前綴及 Git commit 數寫入 Info.plist。

## 對話頁改成通訊軟體的架構（2026-11-29，Claude Android）
- 使用者要求：對話的 UI、架構採 LINE-like（只學架構，不用 LINE 的商標、顏色）。
- 分頁：「好友｜聊天｜通話」（原本 好友｜群組｜最近｜我的）。右上齒輪＝「我的」（名字、頭貼、個人資料、語言、播放設定），整頁、有返回。
  - 好友（主頁）：最上面是自己（頭貼、名字、簡介或 ID，點了到「我的」）；搜尋（名字、暱稱、ID、群組名；好友＋群組超過 3 個才出現）；好友邀請；「群組 · n」（可收合，點了開聊天室）；「好友 · n」（可收合，上線中在前）；下面「＋ 加好友」。
  - 聊天（`ChatsTab`，取代 GroupsTab）：一對一＋群組都在這裡，照最後一則的時間排；每列：頭貼（群組是色塊字首）、名字（群組後面「(人數)」）、最後一則（翻好的；群組前面加「名字：」；[貼圖]、[位置]、[群組通話]、系統訊息）、時間（今天 HH:mm／昨天／M/d／yyyy/M/d）、紅色未讀數。上面群組邀請卡，下面「＋ 建立群組」。分頁標題「聊天 · 未讀總數」。
  - 通話（原「最近」）：未接來電、通話記錄（回播）。
- 清單要有最後一則：`TalkGroups.loadAllLocal`（手機存的記錄全讀）、`TalkGroups.sync`（主機有新的、沒打開的聊天室用 `?after=N&wait=0` 拉下來，不算已讀；別人的字照樣翻）；聊天清單出現時、上線回報的序號變了時呼叫。
- 聊天室訊息：別人的在左（頭貼 36dp＋名字（群組才有）＋泡泡，時間在泡泡右下）；自己的在右（時間在泡泡左下）；同一人 3 分鐘內連續的只在第一則顯示頭貼、名字；換日顯示日期分隔（今天／昨天／11/28（週五））。系統訊息文字抽成 `systemText`。
- 修：清單已經先把新訊息拉下來時，打開聊天室不會算已讀 → 打開時、長輪詢每次回來都標已讀到最新。
- iOS 要照做（同樣三個分頁、齒輪「我的」、聊天清單排序與預覽、訊息左右排版、日期分隔）。
- **iOS 已做（2026-11-29）**：`RemoteTalk.swift` 的 `TalkHome`（分頁、齒輪 → `TalkMeTab` 整頁、好友頁自己／搜尋／可收合群組與好友）、`TalkGroups.swift` 的 `ChatsTab`、`GroupBadge`、`TalkGroups.sync/lastMsg/preview/systemText/listTime/memberName`，`GroupChatView.row`（左右排版、連續訊息、`dayDivider`）；打開與每次長輪詢都 markRead。
- 模擬器＋假主機驗過：好友頁（自己、搜尋、群組 2、好友 3）、聊天清單（Ana 一對一 1 則未讀、群組 1 則未讀、預覽是翻好的中文、時間）、群組聊天室排版、通話分頁、齒輪到「我的」、打開後未讀數減少。

## 共用程式 talkcore（Kotlin Multiplatform；2026-11-29，Claude Android）
- 使用者選方案 2：Android、iOS 的邏輯不要重複寫。新增 Gradle 模組 `talkcore`（`org.jetbrains.kotlin.multiplatform` 2.2.10 ＋ AGP 的 `com.android.kotlin.multiplatform.library`；目標：android、jvm（只跑測試）、iosArm64、iosSimulatorArm64、iosX64 → XCFramework「TalkCore」，static）。依賴 kotlinx-serialization-json 1.9.0（api）、kotlinx-datetime 0.7.1。
- 搬進去的（Android 已改用，舊的 Android 版本刪了）：
  - `TalkModels.kt`：`TalkMember`、`TalkGroup`（`key` = base|id）、`TalkMsg`（`system`）、`TalkInvite`；`TalkProtocol`：group／groups／msg／msgs／invites／groupSeqs（解析主機回應）、saveMsgs／loadMsgs（手機上的聊天記錄，格式跟 Android 1.1.264 以前存的一樣，舊檔案讀得到）、merge（併新訊息、留住譯文與偵測語言）。
  - `LangRules.kt`：cleanDetected（und、xx-Latn 不算）、scriptGuess、latinOnly、sendLang。平台只負責呼叫自己的偵測器（Android ML Kit、iOS NaturalLanguage），結果交給 sendLang。
  - `TalkEcho.kt`：remember(text, now)、isEcho(text, now)、clear（20 秒、0.6、最少 4 字）。
  - `ChatFormat.kt`：`ChatFormat(text: TalkText, nickname: (base, id) -> String?)`：memberName、title（一對一＝對方）、sender、whoName、systemText、preview、clock、listTime(at, now)、newDay、dayLabel(at, now, weekday)；companion：unread、sorted、firstInRun。介面文字用 `TalkText { key, args -> … }`（key 是中文，各平台查自己的翻譯表）。
- 測試：`talkcore/src/commonTest`（11 項：回音、語言規則、解析與存檔（含 Android 舊存檔）、預覽、系統訊息、時間）。`tools/i18n_keys.py` 和 Android 的 I18nTest 也掃 talkcore 的 `text.t("…")`。
- Android：`app` 依賴 `project(":talkcore")`；`TalkGroups.kt` 用 import 別名（Group = TalkGroup…），解析、存檔、合併、語言規則都改呼叫 talkcore；UI 用 `chatFormat`（TalkGroupsUi.kt）。HTTP、ML Kit、翻譯、畫面還在 Android。模擬器驗過：聊天清單（預覽、系統訊息、未讀、排序）、聊天室、日期分隔都跟之前一樣。
- **iOS 要做（Mac 上）**：1) `./gradlew :talkcore:assembleTalkCoreXCFramework`（Mac 要有 JDK 17+；第一次會下載 Kotlin/Native）；2) 把 `talkcore/build/XCFrameworks/release/TalkCore.xcframework` 加進 Xcode（Dylan target，Embed: Do Not Embed，因為是 static）；最好加一個 Run Script build phase 先跑 Gradle 再編譯，免得框架過期；3) 刪掉 Swift 的重複實作，改用 TalkCore：TalkEcho.swift、TalkGroups.sendLang 的規則、群組／訊息的 JSON 解析與存檔、聊天清單的預覽／系統訊息／時間／日期分隔／未讀／排序。Swift 端類別名稱是 `TalkCoreTalkGroup` 之類（或用 `TalkCore.` 前綴）；`TalkText` 是 Kotlin fun interface，Swift 要實作 `t(key:args:)`（KotlinArray<NSString>）。
- **iOS 已改用（2026-11-29，Claude iOS）**：
  - 建置：Mac 要 JDK 17+（已裝 Homebrew `openjdk@21`）。`ios/Dylan.xcodeproj` 的 Dylan target 連 `../talkcore/build/XCFrameworks/release/TalkCore.xcframework`（static、不 embed），第一個 build phase「Build TalkCore」：talkcore/src、build.gradle.kts、libs.versions.toml 比框架新才跑 `gradlew :talkcore:assembleTalkCoreReleaseXCFramework`（約 40 秒），不然直接過。框架在 build/（不進 git），新 clone 第一次建置會自己產生。gradlew 在 git 裡設成可執行了。
  - Swift：`TalkGroups.Group/Msg/Member/Invite` = TalkCore 的 `TalkGroup/TalkMsg/TalkMember/TalkInvite`（typealias；`Identifiable` 擴充在 TalkGroups.swift 最後）；解析、存檔、合併用 `TalkProtocol.shared`；`TalkGroups.fmt` = `ChatFormat(text: AppTalkText(), nickname:)`（AppTalkText 查 App 的翻譯表）；`LangRules.shared`、`TalkEcho.shared`。Kotlin 的 Int → Int32、Long → Int64（at 是毫秒，`m.date` 換成 Date）、`Double?` → `KotlinDouble?`；`newDay` 在 Swift 叫 `doNewDay`。
  - 舊資料搬家：清單改存 UserDefaults `talk_groups_v2`（TalkCore 格式），聊天室的鍵從 `id@base` 改成 TalkCore 的 `base|id`，聊天記錄檔、已讀序號跟著搬（只做一次）。
- 下一步（之後）：把 HTTP（Ktor）和狀態（群組清單、訊息、未讀的 Flow）也搬進 talkcore，兩邊就只剩畫面。

## talkcore 第二步：聊天的狀態與網路也共用（ChatStore；2026-11-29，Claude Android）
- 使用者說「繼續」（程式碼不要重複寫）。`talkcore/ChatStore.kt`：群組與一對一聊天的全部邏輯（Android、iOS 共用）：
  - `ChatState`（groups、msgs、latest、read、invites；unread／totalUnread／lastMsg／dmWith／group）＝ `ChatStore.state`（StateFlow）。Swift 用 `watch { state in … }`（背景執行緒，畫面自己切主執行緒；回傳 Job，cancel 停止）。
  - load（已讀記號）、refresh（清單）、onPresence(base, 回應 JSON 字串)（邀請、最新序號、新聊天室就 refresh）、open(g)／close()（長輪詢 wait=25、打開＝已讀、舊訊息補翻譯／補語言）、sync()（沒打開的 wait=0 拉下來、不算已讀）、loadAllLocal()。
  - sendText（帶 LangRules.sendLang 的 lang）、sendSticker(emoji)、sendLocation、create、answer（回傳加入的群組）、openDm(base, friendId)、add、remove、rename、leave（刪手機記錄）、startCall（回傳 JSON 字串）。錯誤是 `ChatError`（訊息已是介面文字：沒有通話身分／主機還沒有群組功能／主機的 error／連線失敗（code））。
  - 別人的字：平台 detect → 沒有就 scriptGuess → 再沒有用訊息的 lang；先記 src，跟我的語言不同就平台 translate；我的字只記 src。
- 平台介面 `ChatPlatform`（用回呼，Swift 好實作）：bases、token、myId、myName、mySpeak、codeOf(lang)、http(method, url, body JSON 字串?, token, readMs, done(code, 回應字串)；連不上 done(-1, 說明))、readMsgs／writeMsgs／deleteMsgs(key)、readMarks／saveReadMark、detect(text, done)（結果先過 LangRules.cleanDetected）、translate(text, src, done)、log。
- 測試：`ChatStoreTest`（假平台＋假主機：清單、上線回報未讀、同步翻譯不算已讀、打開算已讀、存檔、送出帶語言、邀請接受、退出刪檔、主機錯誤訊息）。talkcore 共 15 項。
- Android：`TalkGroups.kt` 變成薄薄一層：`AndroidChat`（ChatPlatform：TalkStore 身分、RemoteTalk.http、files/talk_groups、talk_groups 偏好的 read:、ML Kit 偵測與翻譯＋TranslateFixes＋繁體）＋ 畫面用的 StateFlow（groups、msgs、latest、read、invites）＋ `chat`（正在看哪個聊天室，畫面的事）。原本的函式名稱都保留，畫面不用改。
- 模擬器＋假主機驗過：邀請卡 → 加入 → 聊天室、送出（主機收到 lang=en）、聊天清單（同步、翻好的預覽、未讀數）。（模擬器重開後要 `adb reverse tcp:8766 tcp:8766`，App 的主機位址是 127.0.0.1:8766。）
- **iOS 要做**：實作 `ChatPlatform`（URLSession、檔案、UserDefaults 已讀、NaturalLanguage＋Apple 翻譯），把 TalkGroups.swift 的狀態與網路換成 `ChatStore`（用 watch 更新 @Published），刪掉 Swift 的重複。
- **iOS 已改用（2026-11-29，Claude iOS）**：`TalkGroups`（@MainActor）持有 `ChatStore(p: IOSChat(), text: AppTalkText())`，`store.watch` 回呼切主執行緒更新 @Published（groups、msgs、invites、serverSeq）；原本的函式名稱保留（refresh、sync、onPresence(base:presence:)、open、close、sendText、sendSticker、sendLocation、create、answer、openDM、add、remove、rename、leave、call），畫面幾乎沒改。`IOSChat`：`http` 用 URLSession（X-Contact-Token、逾時 readMs+5 秒）、記錄檔 Documents/talk_groups/<hash(key)>.json、已讀 UserDefaults `talk_group_read:<key>`、清單 `talk_groups_v2`、detect＝NaturalLanguage→`LangRules.cleanDetected`、translate＝排進 `TalkGroups.toTranslate`，`GroupTranslateHost`（App 最外層只掛一個）用 `.translationTask` 翻好叫 done（模擬器直接 done(nil)）。talkcore 為 Swift 加：`@Throws`、`readGroups/writeGroups`（Android 不實作也行，預設不存）、refresh 時連不上的主機保留它的聊天室。
- Android 也實作了 `readGroups`／`writeGroups`（files/talk_groups/groups.json）：聊天室清單存在手機，沒網路也看得到。模擬器驗過：主機關掉、App 重開，聊天清單還在。

## 遠距對話：這一版改成「按住說話」＋音量條（2026-11-29，Claude Android）
- 使用者：對話功能常常呆住不反應 → 這一版先改成按住按鈕才說話、放開就停；一直開著的即時對話之後另外開版本。要有音量條看清楚收音。
- Android 通話畫面：中間的麥克風鈕改成 `PushToTalk`（按住：綠色「放開送出」；沒按：「按住說話」）。
  - 按下 `RemoteTalk.pttDown`：每次都開新的一段辨識（toggleMic → TalkAudio.Mic.start ＋ LiveCaptions.start(save = false)）。
  - 放開 `RemoteTalk.pttUp`：再聽 0.6 秒（最後一個字）→ LiveCaptions.stop()（還在說的那句變定稿 → 照原本流程剪原聲、送出、存進通話記錄）→ 0.5 秒後關麥克風。
  - LiveCaptions.start 多 `save` 參數：遠距對話不存成翻譯記錄（以前每開一次麥克風就多一筆翻譯記錄）。
  - 音量條：`TalkAudio.Mic.level`（0～1，-60 dBFS → 0、0 dBFS → 1，約每 50 毫秒）；按鈕上面一條，青（小聲）／綠（正常）／橘（太大聲）。
  - 狀態字：「正在聽…放開就送出」／「按住下面的按鈕說話」。
- 車機（Android Auto）還是點一下開、再點一下關（開車不能按住），沒改。
- iOS 要照做（按住說話、放開送出、音量條、不存翻譯記錄）。
- 模擬器驗過：按住時麥克風開（VOICE_COMMUNICATION、沒被靜音）、字變「放開送出」；放開後麥克風關掉、回到「按住說話」。**模擬器麥克風沒聲音，音量條會動、說的話有送出要在 Fold5 上驗。**
- **iOS 已做（2026-11-29）**：`RemoteTalk.pttDown/pttUp`（放開 0.6 秒後停；期間又按下就不停）、`otherTalking`（對方那句未定稿或 TalkPlayer 在播）、`PushToTalkKey`（DragGesture minimumDistance 0，按下震動）、`MicLevelBar`（TimelineView 每 0.05 秒讀 `LiveCaptions.micLevel`）；`LiveCaptions.saveSession` 在 `talkCall` 時不存翻譯記錄。模擬器：不開 voice processing、不用 .voiceChat（會卡死音訊服務讓 App 被終止）；麥克風 0 Hz／0 聲道先擋（不然 installTap 丟 NSException 閃退）。
- （同一天）使用者：這是對講機模式，命名改成對講用語。通話畫面：發話鍵「按住發話」／按著「放開結束」；狀態「按住按鈕發話」／「發話中…放開結束」／「對方發話中…」（對方那句還沒說完或正在播）；撥出「呼叫中…」；提示「對方接聽後就可以開始對講。」「對講模式：按住下面的按鈕發話，放開換對方；對方的話會翻成你的語言。」英文 Push to talk／Transmitting…，韓文 무전。iOS 照做。「對方發話中…」模擬器沒驗（要對方真的在講）。

## 對講機：一次按住發話＝一則訊息（2026-11-30，Claude Android）
- 使用者：對講機模式應該一次按鈕流程只送出一次。以前：辨識器在一次按住裡會分好幾段（停頓 0.7 秒、長句照標點切、辨識器自己分段），每段各自送出、各有原聲、對方各翻各唸、記錄各一行。
- 共用規則 talkcore `PttText`：join(段落)（中日韓字之間不加空格、其他加一格；空段不算）、joinTranslations（每段都翻好才接，不然 null）。測試 PttTextTest（talkcore 共 17 項）。
- Android `RemoteTalk`：`Press`（id、afterLine、startSample、lang）。按住中：這次之後辨識出的所有段落接成一句，畫面一個泡泡，對方那邊每 0.6 秒更新同一則（line = m<id>，所以對方也是一個泡泡、「對方發話中…」照樣有）；一般的逐句送出會跳過這些段落。放開：0.6 秒後停辨識 → 整句定稿送出一次（原聲從按下前 0.2 秒剪到放開，翻譯、朗讀、記錄各一次）→ 關麥克風。放開後 0.6 秒內又按下 → 接著同一則。送出中又按 → 新的一則（麥克風不關）。車機的點一下開關（一直開著的模式）不變，還是逐句。
- 測試用（debug）：`am start ... --es debug_feed_wav <路徑>` 把 WAV 餵進正在進行的辨識（餵的時候麥克風不餵）。
- 模擬器＋假主機驗過：Ana 接聽，按住 18 秒餵有停頓的中文 pause_zh.wav → 主機只有一則定稿（整段文字＋原聲）。
- iOS 要照做（同樣用 PttText.join）。

## 撥號、鈴聲、接通、掛斷的時間邏輯修正（2026-11-30，Claude Android＋主機）
- 使用者要「列出時間設定邏輯並檢討」，然後「Fix all」。原本的問題：鈴聲靠每 20 秒的上線回報（最多晚 20 秒才響、取消了還響 20 秒）；撥的人沒有逾時（回鈴音一直響）；拒接只刪自己的來電、撥的人不知道；一對一接聽的人先掛，撥的人自己留在通話裡；響 120 秒太久；撥的人沒有未接通的記錄；重撥要等 10 秒。
- 主機（talk.py、server.py；talk_test 28 項）：
  - `RING_SECONDS` 60、`CALL_GAP` 3、`PRESENCE_WAIT` 20。
  - presence 多 `wait`、`live`（App 知道正在響的房間）：沒變就等最多 20 秒，有新來電、來電取消、響到 60 秒就馬上回。舊 App（沒帶）照舊馬上回。
  - 房間結束有 `reason`（長輪詢回應多 `reason`）：declined（拒接）、hangup（對方掛斷）、cancel（撥的人在接通前取消）。
  - `/v1/talk/call` 開的房間是一對一（`one`、`ring_to`）：剩一個人就整通結束（hangup）。
  - `/v1/talk/dismiss` 多 `decline`：響著的時候拒接 → 一對一的通話結束（declined）。群組通話的拒接照舊只是不響。
- Android：
  - 上線回報：第一台主機帶 wait=20、live（readMs 30 秒）；來電有變就馬上再問，沒變照舊 20 秒一輪（主機有等的話等於一直在等）。
  - 撥出：60 秒沒人接 → leave("no_answer")，顯示「對方未接聽」。通話結束時顯示原因（State.note）：對方拒接／對方已掛斷／對方未接聽。
  - 拒接（來電畫面、車機）帶 decline=true。
  - 撥出沒接通（拒接、未接聽）：通話記錄（TalkStore.Talk 多 `outcome`）留一筆，「通話」分頁紅字「未接通／對方拒接」，點了回撥。
- 模擬器＋假主機驗過：拒接 → 撥的人看到「對方拒接」；Ana 接了又掛 → 「對方已掛斷」（不會留在通話裡）；不接 → 63 秒結束「對方未接聽」、Ana 那邊也不再響；通話分頁兩筆未接通；Ana 來電約 4 秒就響（含測試工具的延遲，以前最多 20 秒）。
- **主機要在 Mac 上重新部署才有這些**（舊主機：App 照舊 20 秒一輪、沒有 reason，撥的人還是有 60 秒逾時）。**iOS 要照做**：presence 帶 wait、live；撥出 60 秒逾時；顯示 reason；拒接帶 decline；未接通的記錄。
- **iOS 已做（2026-11-30，Claude iOS）**：一次按住一則（`RemoteTalk.Press`／`pttDown`／`pttUp`／`finishPress`／`pressUpdate`，`finishMine` 回傳 Task 讓剪原聲完才關 TalkClip）；presence `wait`／`live`（第一台主機、逾時 30 秒）、`ringTimeout` 60 秒 → `leave(reason: "no_answer")`、長輪詢 `ended`＋`reason` → `note`；`dismiss(_:decline:)`；`TalkStore.Talk.outcome` 與「通話」分頁 `failedRow`。

## 通話：音訊焦點＋通話模式整通保持（2026-11-30，Claude Android；Hermes 稽核報告的回應）
- 使用者請我讀 Hermes 的稽核報告（D:\AI_RUN\voiceAI\docs\audit_report.md）並回應。結論：採用兩個小修正；「用 WebRTC 重做回音消除、兩階段 VAD、時間緩衝」不採用（語音不是 WebRTC 音訊串流、對講機模式已大幅減少回音、TalkEcho 只是事後安全網）；「背景服務競爭條件」沒有證據；Telecom（自行管理的 ConnectionService）之後跟一直開著的即時對話版本一起做。
- `TalkAudio.Route`：
  - begin：要音訊焦點（AUDIOFOCUS_GAIN_TRANSIENT、USAGE_VOICE_COMMUNICATION）→ 別的 App 的音樂暫停。焦點被拿走（例如一般電話打進來）→ `focusLost`，停掉正在播的、排著的等還回來再播。
  - begin：一個無聲音軌（0.5 秒、MODE_STATIC 循環、通話聲道）整通電話都在播 → Android 不會在按鍵之間（沒錄音、沒播放）把通話模式改回一般，安靜後第一個聲音不用重新切模式（不會延遲或「啵」一聲）。
  - end：停無聲音軌、還焦點、回一般模式。
- 模擬器驗過：通話中 18 秒沒人說話還是 MODE_IN_COMMUNICATION，焦點在大D（GAIN_TRANSIENT、USAGE_VOICE_COMMUNICATION）；掛斷後 MODE_NORMAL、焦點還回、沒有音軌在播。**一般電話打進來時暫停要真機驗。**
- iOS：AVAudioSession 本來就是整通 active，不用改（打斷用 AVAudioSession.interruptionNotification，要的話另外做）。

## 遠距對話改走系統的通話架構（Telecom；2026-11-30，Claude Android）
- 使用者同意的順序：先改 Telecom（對講模式維持），之後再加「對講｜即時」切換。
- `TalkTelecom.kt`：自行管理的通話帳號（`CAPABILITY_SELF_MANAGED`，不會出現在撥號 App）＋ `TalkConnectionService` ＋ `TalkConnection` ＋ `TalkCallReceiver`（通知的拒接）。
  - 撥出：主機開好房（enter，calling != null）→ `placeCall`（dylan:<room>）→ DIALING；對方加入（handle 看到 2 人以上）→ ACTIVE。
  - 來電：上線回報看到新的來電、自己不在通話中 → `addNewIncomingCall` → RINGING；系統叫 `onShowIncomingCallUi` 時 App 不在前面 → 全螢幕 CallStyle 通知（接聽／拒接）。來電不響了（取消、響到時間）→ MISSED。
  - 接聽（通知、藍牙、系統）→ `MainActivity` ACTION_ANSWER → `RemoteTalk.answer`；拒接 → `RemoteTalk.dismiss(decline = true)`；從系統掛斷 → `RemoteTalk.leave()`。通話結束（endCall 的 reason）→ setDisconnected（declined → REJECTED、hangup → REMOTE、no_answer → MISSED、cancel → CANCELED、其他 LOCAL）。
  - 保留：一般電話打進來接了 → 系統叫 onHold → `RemoteTalk.setHeld(true)`（停收音、先不播），通話畫面「通話保留中（一般電話）・點這裡繼續」；按那條或按發話鍵 → `resume()` → setActive。系統不會自己恢復。
  - `TalkCallService` 前景服務類型改成 microphone｜phoneCall；manifest 加 `MANAGE_OWN_CALLS`、`FOREGROUND_SERVICE_PHONE_CALL`（一般權限）、ConnectionService（BIND_TELECOM_CONNECTION_SERVICE）、receiver。
- 模擬器驗過：撥出 DIALING → Ana 接 ACTIVE → Ana 掛 REMOTE、沒留下通話；App 在背景時來電 → 系統 RINGING ＋ CallStyle 通知 → 通知接聽 → App 打開通話、ACTIVE、通知消失；通知拒接 → 撥的人 reason=declined、不再響；`adb emu gsm call` 一般電話打進來並接聽 → 大D這通 ON_HOLD、畫面顯示保留條 → 一般電話掛掉、點「繼續」→ ACTIVE。
- **還沒驗（要真機）**：藍牙耳機／車上方向盤的接聽、掛斷鍵；鎖定畫面的全螢幕來電；App 完全關掉時（沒有推播，還是收不到）。
- 備註：Android 16 起標示自行管理的 ConnectionService 會改用 Jetpack `androidx.core:core-telecom`（CallsManager）；現在還能用，之後要搬。
- iOS 對應：CallKit（免費）；App 開著時讓通話出現在系統通話介面、保留／繼續；App 關著要 PushKit（要付費開發者計畫）先不做。
- **iOS 已做（2026-11-30，Claude iOS）**：`TalkCallKit`（CXProvider，includesCallsInRecents false、不支援視訊、一通）：`outgoing(room:name:)`（call 後）、`connected`（handle 看到 2 人；在 App 裡接的來電也補報成撥出並接通，系統才會保留／藍牙掛斷）、`syncIncoming`（presence 後；App 不在前面才 reportNewIncomingCall，避免跟 App 的來電畫面、鈴聲重複）、`ended(room:reason:)`（RemoteTalk.noteEnd 呼叫；自己掛的走 CXEndCallAction）、`resume`；delegate 的 answer → `RemoteTalk.answer`、end（響著）→ `dismiss(decline: true)`、end（通話中）→ `leave()`、held → `RemoteTalk.setHeld`、muted → 放開發話。音訊工作階段仍由 App 自己設（沒等 didActivate）；真機若有衝突再改。

## 即時翻譯：台語（經大D的主機）（2026-11-30，Claude Android＋主機）
- 使用者：翻譯的選項裡無法選台語 → 加，也要說明限制、顯示可用狀態。原因：即時翻譯只列手機語音辨識＋ML Kit 都支援的語言，兩個都沒有台語。
- 主機（server.py）：`POST /v1/asr`（配對過的裝置；body＝一句 WAV 16 kHz 單聲道、最多 30 秒；X-Lang: nan）→ {text, ms}。Breeze-ASR-26，**不排隊、不拿 GPU 鎖**（長錄音做很久時一句話不用等它），自己一把 QUICK_LOCK 一句一句來；簡轉台灣繁體。模型在換／沒準備好 → 503。`GET /v1/asr` → {langs:["nan"], ready}。`QUICK_LANGS` 之後可加客語。fake_host 有假辨識（依音檔大小回固定句子）。測試 admin_http_test 的 test_quick_taiwanese_recognition（admin_http 5 項、talk 28、jobs 通過）。**要在 Mac 重新部署才能用。**
- Android：
  - `HostTaigi.kt`：狀態（檢查中／可用／沒有配對大D的主機／連不到大D的主機／主機的台語模型還沒準備好）、`refresh`、`recognize`（POST /v1/asr）、`Segmenter`（依背景噪音自動調門檻；說話後安靜 0.7 秒＝一句；最長 15 秒；太短 < 0.4 秒不算；保留開口前 0.3 秒）、`Mic`（自己開麥克風，VOICE_RECOGNITION）。
  - `LiveCaptions`：說的語言是 nan-TW → 不用手機辨識器，自己收音切句（同時錄音時用錄音的聲音），每句先顯示「…」，主機回來換成文字再照中文翻成目標語言（翻成中文就直接顯示）。狀態列「台語經大D的主機辨識：每句說完約 2～5 秒才出現」，失敗顯示原因。
  - `TranslateLangs`：nan → 翻譯當中文；名稱「台語（經大D的主機）」、短名「台語」。
  - 選語言：`TranslateLangSheet(hostLangs = true)`（即時翻譯頁、翻譯設定）最上面一列「台語（經大D的主機）」＋可用狀態標籤（每次打開重新問主機）＋限制說明（每句約 2～5 秒；要連得到主機；只能說台語、不能翻成台語；遠距對話暫時不能用）。頁尾說明也改成「台語由大D的主機辨識」。
  - 遠距對話（對講機）：我說的語言是台語時先當國語（放開後要等主機，之後再做）。
- 模擬器＋假主機驗過：選語言列顯示「可用」；選了台語、餵 pause_zh.wav → 主機收到兩句、顯示並翻成英文；主機關掉 → 「連不到大D的主機」。**真的台語辨識要等 Mac 重新部署後在 Fold5 驗。**
- iOS 要照做（同一個 /v1/asr；限制說明、可用狀態一樣）。
- **iOS 已做（2026-11-30，Claude iOS）**：`HostTaigi.swift`（ObservableObject：status／refresh(force:)／recognize([Int16])／Segmenter（AVAudioConverter 轉 16 kHz Int16））；`LiveCaptions.hostSegmenter`（feed 時交給切句器）、`startHost`、`hostSentence`；`LangSheet(hostLangs: true)` 只有即時翻譯頁用；`RemoteTalk.mySource` 台語時回 zh-TW。debug：Documents/debug_caption.json 可用 {"file":"x.wav","source":"nan-TW","targetId":"en"}；模擬器（Mac mini 沒麥克風）台語模式麥克風打不開也照跑，好讓音檔餵進去。

## 遠距對話：「對講｜即時（測試版）」切換（2026-11-30，Claude Android）
- 使用者同意 Hermes 的建議做「即時對話模式」（先 Telecom、再這個）。
- 通話畫面音量條上面一個切換：對講（預設，按住發話）｜即時（測試版）。存在 wristai_settings `talk_input`（ptt／live）。換模式會先停掉正在收的。
- 即時：中間鈕「開始即時」點一下開始（一直聽，停頓就送出一句；原本的逐句流程＝車機用的那套），再點「停止」。狀態字：「即時對話中：直接說，停頓就送出」／「點下面的按鈕開始即時對話」／「對方發話中…」。
- 看門狗（以前會卡住）：每 3 秒看一次——辨識停了（不是保留中）、出錯、或我一直在說（10 秒內有音量）但 12 秒沒有新字 → 重開一次辨識（logcat「TalkLive」）；2 分鐘內重開 3 次 → 停掉、切回對講、顯示「即時對話不太穩定，已切回對講模式（按住發話）」。
- 模擬器＋假主機驗過：切到即時 → 開始 → 餵有停頓的 pause_zh.wav → 主機收到兩句（m1、m2，各有原聲）；停止後 8 秒麥克風關著、看門狗沒有重開；切回對講正常。**看門狗重開／切回對講要真機驗（模擬器做不出卡住）。**
- iOS 要照做。
- **iOS 已做（2026-11-30，Claude iOS）**：`RemoteTalk.liveMode`（talk_input）／`liveOn`／`setLiveMode`／`toggleLive`／`stopLive`／`liveNote`（切回對講的說明，狀態列最優先；這版的 talk.error 會被通話輪詢清掉所以另開欄位）；看門狗用 `LiveCaptions.lastVoice`（RMS > 0.02）與 sendMine 看到的最後一句變化時間。保留恢復時即時開著會重開麥克風。

## 來電推播：App 關掉也會響（2026-11-30，Claude Windows；Android＋主機＋iOS 程式）
使用者加入付費 Apple Developer Program 後做的。原本 App 開著（或還在背景跑）才收得到來電。
- **主機**（`local-ai/push.py`、`talk.py`、`server.py`）：
  - `POST /v1/talk/push`（X-Contact-Token；`{platform: apns|fcm, token, env: sandbox|prod}`；token 空＝取消）。每人最多 4 支；同一個 token 只屬於一個人；存在 talk_contacts.json。回 `enabled: {apns, fcm}` 看主機有沒有設定。
  - 有人打來（一對一、群組通話）→ `_ring_push`：對方的 App 不在前面才推。presence 帶 `fg: true`＝App 在前面長輪詢，這段時間（deadline＋5 秒、每次回後＋8 秒）不推；App 到背景送一次 `fg: false`。
  - 推播內容：`{t: ring, me, room, code, from, name, lang, at, gname}`（沒有通話內容）。APNs 回 410／BadDeviceToken、FCM 回 UNREGISTERED → 刪 token。
  - 不加 Python 套件：JWT 用 openssl 簽（ES256／RS256），APNs 用系統 curl `--http2`（設定檔放暫存、權限 600、用完就刪，JWT 不會出現在指令列），FCM 用 urllib。
  - 設定在 `~/dylan-local/push/`（setup.sh 建、chmod 700）：`apns.json`＝`{key_file, key_id, team_id, topic: "tw.dylan.wristai.voip"}`＋.p8 金鑰；`fcm.json`＝Firebase 服務帳號金鑰。**沒有設定＝不送**，其他照舊。
  - 測試：`talk_test.py` 29 項（新增推播登記／前景不推／群組也推／失效刪除／重開還在）、`push_test.py` 5 項（假金鑰驗 JWT 簽章、APNs／FCM 請求格式、失效判斷；不連 Apple／Google）。
- **Android**（`TalkPush.kt`、`TalkPushService`）：
  - FCM（`firebase-messaging`，沒用 google-services 外掛）：Firebase 設定放 repo 根目錄 `firebase.properties`（不進 git）：`fcm.appId`、`fcm.apiKey`、`fcm.projectId`、`fcm.senderId` → BuildConfig。沒有這個檔 → 不登記，跟以前一樣。
  - 收到 → `TalkPush.onRing`：用 `me` 找是哪台主機的身分 → 開始上線回報 → `TalkTelecom.incoming`（系統來電：Answer／Decline，鎖定畫面、藍牙）。對方取消／響到時間 → 上線回報 → `ringStopped`。
  - presence 帶 `fg = MainActivity.isVisible`；`onStop` → `RemoteTalk.reportBackground`。
  - debug 版測試用：`adb shell am broadcast -n com.example.wristai/.DebugPushReceiver -e me <我的id> -e room <房> -e code <碼> -e from <對方id> -e name Ana`（`app/src/debug/`，正式版沒有）。
  - **模擬器驗過**：App 到背景、`am kill` 掉 → Ana 打來＋模擬推播 → App 被叫醒、系統來電響（「Ana・遠距對話來電」Answer／Decline）；Ana 取消 → 響鈴結束。真的 FCM 要使用者建 Firebase 專案後才能驗。
- **iOS**（`TalkPushKit.swift`、`TalkCallKit.reportPushed`；**還沒在 Mac 建置過**）：
  - AppDelegate `didFinishLaunching` → `PKPushRegistry`（VoIP）；token（hex）→ 每台主機 `/v1/talk/push`（DEBUG＝sandbox、其他＝prod）。
  - 收到推播 → **同步**報給 CallKit（iOS 規定每則 VoIP 推播都要報一通）：同一通已在響 → 同 UUID；我在通話中／認不得 → 報了馬上結束。然後開始上線回報（取消、響到時間 → `syncIncoming` 結束那通）。
  - presence 帶 `fg`（applicationState == .active）；到背景 → `reportBackground()`（背景任務送 fg:false）。
  - `Config/Dylan.entitlements` 加 `aps-environment: development`（上架、TestFlight 時 Xcode 自動換 production）；`Phone-Info.plist` UIBackgroundModes 加 `voip`。
  - **Xcode 的簽章團隊要換成付費團隊**（專案現在是 PBG6YY45S2；個人免費團隊不能有 Push Notifications）。使用者在 Xcode 自己換。
  - **（2026-11-30 Claude Mac）不用換**：Membership 頁的 Team ID 就是 PBG6YY45S2（同一個團隊從免費升級），Xcode 重新整理後 isFreeProvisioningTeam = 0，描述檔重拿到 2027-11-30，內含 aps-environment: development。iOS 模擬器、實機都建置成功；主機已部署（bak26，push.py 在）。真的推播要等 APNs 金鑰（使用者做第 1 步）。
- **使用者要做的（帳號、金鑰都是使用者的，Claude 不碰）**：
  1. Apple Developer → Certificates, IDs & Profiles → Keys → 新增，勾 Apple Push Notifications service (APNs) → 下載 `AuthKey_XXXXXXXXXX.p8`（只能下載一次），記下 Key ID；Membership 頁看 Team ID。放到 Mac `~/dylan-local/push/`，寫 `apns.json`。
  2. Xcode：Dylan target → Signing & Capabilities → Team 選付費團隊（Push Notifications 會照 entitlements 自動加）。
  3. Firebase 主控台（免費 Spark 方案）建專案 → 加 Android App（套件名稱 `com.example.wristai`）→ 從 google-services.json 抄 appId（mobilesdk_app_id）、apiKey（current_key）、projectId、senderId（project_number）到 Windows repo 根目錄的 `firebase.properties`；專案設定 → 服務帳號 → 產生新的私密金鑰 → 存到 Mac `~/dylan-local/push/fcm.json`。
- 還沒做：Android 推播被叫醒時 Android 14+ 的全螢幕來電權限（USE_FULL_SCREEN_INTENT）檢查；手錶。

### 來電推播：設定完成、可以用了（2026-11-30）
**現況：iOS、Android 的來電推播都已啟用。** 主機 `push.py` 狀態 apns ✓、fcm ✓。
- iOS：iPad 真機驗過（App 在前面、App 關掉都會響）。
- Android：Fold5 1.1.325 打開後 token 已登記到主機（兩個位址都 200）；**真的有人打來、App 關掉時響不響還要驗**（從 iPad 打給 Fold5）。

**怎麼設定的（之後換主機、換手機、重建時照這個做）**：
- **iOS（APNs）**：
  - Apple Developer → Keys → 新金鑰，只勾 Apple Push Notifications service；Environment＝Sandbox & Production；Team Scoped。Key ID `U989NDBS28`，Team `PBG6YY45S2`（付費團隊就是原本的免費團隊升級，Xcode 不用換團隊）。
  - `.p8` 放 Mac `~/dylan-local/push/`；`apns.json`＝`{key_file, key_id, team_id, topic: "tw.dylan.wristai.voip"}`（權限 600）。
  - Xcode 直接裝的 App 走 sandbox，TestFlight／App Store 走 prod（App 登記 token 時會帶 env，主機照它選 Apple 的伺服器）。
- **Android（FCM）**：
  - Firebase 專案 **dylan-talk**（使用者帳號，組織 mos886-org，免費 Spark 方案；Gemini、Google Analytics 都關）→ Android App `com.example.wristai`（暱稱 Dylan Android）。
  - App 端：Windows repo 根目錄 `firebase.properties`（**不進 git**）：`fcm.appId`（Firebase 專案設定的應用程式 ID）、`fcm.projectId=dylan-talk`、`fcm.senderId`（專案編號）、`fcm.apiKey`（Google Cloud 主控台 → API 和服務 → 憑證 →「Android key (auto created by Firebase)」→ 顯示金鑰）。沒有這個檔建出來的 App 不會登記推播。**在別台電腦建 Android 要先放這個檔**（找 Windows 那份，或照上面從主控台抄）。
  - 主機端：`~/dylan-local/push/fcm.json`＝服務帳號 firebase-adminsdk 的金鑰（權限 600）。組織政策預設禁止服務帳戶建金鑰（`iam.disableServiceAccountKeyCreation`、`iam.managed.…`），這次是 Mac 用 gcloud（使用者登入）建的。
- **金鑰都不在 repo、不貼對話**：`.p8`、`fcm.json` 只在 Mac 的 `~/dylan-local/push/`；`firebase.properties` 只在 Windows。
- **檢查**：主機 log 有 `push: apns/sandbox ring <room> → ok`、`push: fcm/prod ring … → ok`；回 `gone` 表示 token 失效、主機自動刪掉（App 下次打開會重新登記）。App 開在前面時主機不推（直接從上線回報響）。

## 聊天照片：直連不通改走加密中繼（2026-12-06，Claude Windows；分支 fix/direct-photo，Windows 基線）
**為什麼：** 實機記錄（direct_log）顯示同一個 Wi-Fi 下 ICE 0.5 秒就連上，但 iPad 和 Fold5 連的是**不同 Wi-Fi**，兩邊互相連不到、路由器也不支援繞回（hairpin），每次都 checking → failed。朋友之間本來多半在不同網路，所以只靠直連一定常失敗。使用者決定：照片連不上就加密後經主機轉送（A）；視訊用家裡 Mac 上的 TURN 中繼（B，Mac 負責）。

**加密格式 DP1**（參考實作與測試：`local-ai/dp1.py`、`dp1_test.py`；Android `PhotoSeal.kt`＋`PhotoSealTest.kt` 跟 Python 的核對資料**位元組完全一樣**）：
- 每個 App 安裝一把 **P-256 裝置金鑰**；公鑰（未壓縮 65 位元組，base64）`POST /v1/talk/key {pk}` 登記到每台主機（上線回報開始時）。私鑰不離開手機（Android：PKCS8 用 Keystore AES-GCM 包起來存 prefs）。
- 發件：一次性 P-256 金鑰 eph → shared = ECDH x 座標（32B）→ key = HKDF-SHA256(ikm=shared, salt=eph 公鑰(65)‖收件公鑰(65), info="dylan-photo-v1|"+照片 id, 32B) → AES-256-GCM（nonce 12B 隨機，aad=照片 id ASCII）。
- 密文＝`"DP1 "`(4) ‖ eph 公鑰(65) ‖ nonce(12) ‖ 密文‖tag(16)。
- 核對資料：recipient 私鑰 d、eph 私鑰、nonce、photo id、明文、預期密文都在 `dp1.py` 的 `VECTOR`（`python local-ai/dp1.py` 印出公鑰與密文 hex）。**iOS（CryptoKit P256.KeyAgreement＋SharedSecret.hkdfDerivedSymmetricKey(using: SHA256, salt:, sharedInfo:, outputByteCount: 32)＋AES.GCM）要能打開這段密文，並用同樣 eph／nonce 算出一模一樣的密文。**

**主機**（talk.py／server.py；talk_test 38、dp1_test 通過）：
- `POST /v1/talk/key {pk}`；`GET /v1/talk/groups/<gid>/keys` → `{keys: {成員: pk}}`（不含自己）。
- `POST /v1/talk/groups/<gid>/relay`：原始位元組（必須以 DP1 開頭，最大 1.6 MB），標頭 `X-To`、`X-Photo` → 存 `talk_relay/`（權限 600），推播收件人 `{t: photo_relay, me, gid, photo, from}`（跟 photo_wake 同一批 token）。每個寄件人最多 40 筆待取。
- 收件人：直連信令 `GET …/direct` 回 `relay_photos: [{from, photo, size}]`；`GET …/relay?from=&photo=` 取密文；`POST …/relay-ack {from, photo}` → 主機刪檔，寄件人下次 `GET …/direct` 收到 `relay_acks: [{to, photo}]`（只回一次）。沒人取 48 小時後刪。主機重開還在（檔名就是索引）。
- 主機從頭到尾**拿不到私鑰、解不開照片**。

**App（Android）**：
- 照片待傳時直連 `RELAY_AFTER_MS`＝10 秒還沒開 → 取收件人公鑰（快取 60 秒）→ 加密 → relay put；收件人沒公鑰（舊版）就不走中繼。
- 收件：`relay_photos` 裡的照片，若允許接收（自動接收，或手動模式按了下載）→ 取、解、檢查是 JPEG 且尺寸合理 → 存（跟直連同一個 `storeReceived`）→ relay-ack。寄件人收到 `relay_acks` 當作已送達（跟直連 ack 同一個 `markDelivered`）。
- FCM `photo_relay` 跟 `photo_wake` 一樣：顯示照片通知，自動接收時叫醒 `IncomingPhotoWorker` 去取。
- 診斷記錄新增：`relay put <id> <bytes> -> <code>`、`relay skipped <id>: peer has no device key`、`relay photo complete <id> <bytes>`、`relay open failed`、`relay get <id> -> <code>`。
- **模擬器＋假主機驗過兩個方向**（`scratchpad/relay_peer.py` 當另一支手機，有自己的裝置金鑰）：對方加密送來 → 模擬器約 1.5 秒取到、解開、存、ack；模擬器送出 → 10 秒連不上 → 加密上傳 → 對方解開是正確的 JPEG → 模擬器顯示「完整照片已送達：Ana」。
- 同一個分支還有：診斷記錄 direct_log（跟 iOS 同格式）、聊天直連不開麥克風（按視訊才開）、有照片在傳時背景先留 60 秒、信令 POST 失敗重送一次、acceptsOffer 舊連線 10 秒沒連上讓給新 offer（talkcore）、MAX_BUNDLE。

**iOS 要照做**（Mac）：裝置金鑰（Keychain 存私鑰）、登記 `/v1/talk/key`、DP1 加解密（先通過上面的核對資料）、10 秒 fallback、`relay_photos`／`relay_acks` 處理、APNs `photo_relay`。介面不用改（沿用照片列的狀態文字）。
**視訊／直連的中繼（TURN）**：大D的主機對外只有固定 IP、沒有網域和憑證，UDP 3478 已給 STUN。2026-12-07 使用者選「先用 IP 架一般中繼」：coturn 開 **UDP／TCP 3479**、`use-auth-secret`（主機環境變數 `DYLAN_CHAT_TURN_URL=turn:<IP>:3479`、`DYLAN_CHAT_TURN_SECRET`，不進 repo）。talkcore `DirectChatConnection.relayFromPoll` 與主機 `group_direct_poll` 現在接受 `turn:` 和 `turns:`（`?transport=udp|tcp` 可選）。內容仍是 DTLS-SRTP／DTLS 端對端加密，中繼看不到。之後有網域再換 `turns:` 5349，App 不用改。iOS 要重建 TalkCore 框架。
**還沒做：** 正式主機部署（要先問使用者）；coturn 安裝與路由器轉發（Mac 架、使用者開連接埠）；手機實機驗證。

## 視訊中繼 TURN（coturn，Mac mini；2026-12-07，Claude Mac；分支 claude/mac-turn）
**為什麼：** 朋友多半在不同網路，直連常連不上（見上一節）。使用者選「沒有網域的一般中繼」：主機對外只有固定 IP＋http、沒有網域和憑證，所以用 `turn:`（UDP／TCP），不用 `turns:`。影音本身是 WebRTC 端對端加密（DTLS-SRTP），中繼看不到內容。talkcore `relayFromPoll` 與主機 `group_direct_poll` 已在 fix/direct-photo@2e22a50 改成也接受 `turn:`。

**裝在哪：**
- coturn 4.19.2（Homebrew）。設定 `~/dylan-local/turn/turnserver.conf`、密鑰 `~/dylan-local/turn/secret`（都 600，不進 repo）。樣板與安裝腳本：`local-ai/turn/turnserver.conf.example`、`local-ai/turn/setup_turn.sh`（可重跑，密鑰沿用）。
- launchd `com.dylan.turn`（`~/Library/LaunchAgents/com.dylan.turn.plist`，開機自動、掛了自動重開）。log：`~/dylan-local/turn/turn.log`（simple-log）。
- 埠：TCP／UDP 3479（3478 已被主機自己的 STUN 用）、relay UDP 49160–49200。沒有 TLS 埠、沒有管理介面（4.19 預設不開 CLI）。
- 登入：`use-auth-secret`，帳號＝`<到期時間>:<聯絡人 id>`、密碼＝HMAC-SHA1(密鑰, 帳號) 的 base64，由主機發（talk.py，約 10～20 分鐘有效）。
- 限制：每個帳號 12 個 allocation、全部 60 個（原本 4／40 太緊：一次測試就會 486）、每條 3 Mbps、總共 40 MB/s；不轉 TCP（no-tcp-relay）。
- 不轉到內網：`denied-peer-ip` 擋 0/8、10/8、100.64/10、127/8、169.254/16、172.16/12、192.0.0/24、192.168/16、198.18/15、224/3、::1、fc00::/7、fe80::/10。
  - 已知：coturn 會讓「轉到 Mac 自己的區網位址」通過（內建行為，拿掉 allowed-peer-ip 也一樣），所以拿到中繼帳號的人可以送 UDP 到這台 Mac 自己的服務（主機 STUN、mDNS、RustDesk 等）。帳號只發給已登入的聯絡人，風險低；要完全擋需要 macOS pf 防火牆規則（系統設定，由使用者決定）。

**驗證過（2026-12-07，本機隔離）：** turnutils_uclient 用主機同樣的方式算帳號密碼：轉到公網位址 UDP／TCP 成功；兩個用戶都走中繼互傳 20/20、0 遺失；轉到路由器、Ubuntu、10.x 都被拒（403）；過期帳號、錯的密鑰被拒；另開隔離實例實際轉送資料 40/40。**還沒驗：** 從外面網路連進來（要先設路由器）、手機實測。

**使用者要做（路由器，我們不能動）：** 轉發到 Mac mini 的區網 IP：**UDP 3479、TCP 3479、UDP 49160–49200**。

**主機切換（要使用者當下同意才做）：** 在 `com.dylan.localai` 的 launchd 環境變數加 `DYLAN_CHAT_TURN_URL=turn:<對外固定 IP>:3479`、`DYLAN_CHAT_TURN_SECRET=<~/dylan-local/turn/secret 的內容>`，並部署含 relay 程式的主機（fix/direct-photo）。IP 和密鑰只放在本機 plist（權限 600），不進 repo、不印出來。

**2026-12-07 第一次跨網實測（Fold5 4G ↔ iPad Wi-Fi，主機 6994b52）後的修正**（Claude Windows）
- 中繼從沒用到：兩平台只在主機網址是 https 才帶 `?relay=1`，正式主機是 http → 沒拿到 TURN 帳密。改成 http 也要（聯絡人 token 本來就走同一條連線，帳密短效有配額）。
- 照片：通道開著但分段一直湊不齊、沒 ack → 原本只在「通道沒開」才走中繼。新增：對方已要（ready）但 25 秒沒 ack，就同時走加密中繼（直連照樣重試，先到的算；收件端用照片 id 去重）。Android `STUCK_RELAY_MS`、iOS `stuckRelay`。
- Android 診斷補：收到分段被丟的原因（不允許／聊天照片滿 100 張／格式）、最後一段到了還缺幾段、視訊 join／leave 收到、對方影像軌到了沒。
- 還在查：Fold5 看不到 iPad 影像（iPad 看得到雙方）；分段湊不齊的根因。要 Fold5 的 direct_log。
- **第二次實測（04:10，這次是側載版）**：照片 1（Fold5→iPad，直連不通）**10 秒後走加密中繼送達** ✅。照片 2（iPad→Fold5）Fold5 一直「photo decode failed」：iOS 傳的照片長邊最大 1200，Android 收件只接受 768（FoodPhotos.LONG_EDGE）→ 改成 talkcore `DirectChatPacket.MAX_RECEIVED_EDGE = 2048`。照片 3（Fold5→iPad，IPv6 直連開著）Fold5 送 14/14 分段多次，iPad 沒 ack → 待看 iPad log；新版 25 秒沒 ack 會改走中繼。
- **照片 3 的根因**（Mac 從 iPad log 找到）：Android 用 org.json 送／收直連封包，"/" 會變成 "\/"；滿的分段（12000 字 base64）跳脫後常超過 talkcore `decode` 的外層長度上限（MAX_BASE64+256）→ 靜靜丟掉，約六成的分段收不到，重送也是同樣的位元組 → 照片永遠湊不齊。Android 收件也會把收到的 JSONObject 再 toString 一次，所以 iOS→Android 也中。修正：talkcore `decode` 外層放寬到 2×MAX_BASE64+512（解析後 "d" 仍限 MAX_BASE64），加測試；Android 送出改用 `TalkP2P.sendPacketText(packet.encode())` 不經 org.json。iOS 程式不用改，要重建 TalkCore。
- 聊天照片顯示（使用者 2026-12-07）：對話裡放縮圖、點了看全圖。Android 本來就是（泡泡高度 72–190dp）；iOS 原本撐滿寬度、不限高度，iPad 上看起來像全圖 → `ChatDirectTimeline` 改成高度 72–190。
- **第三次實測後的介面修正**（使用者 2026-12-07，Android 先做，iOS 照做）：
  - 點聊天照片：改成**全螢幕黑底**、照片照比例放到最大，底部按鈕（完成／存到相簿；草稿是取消／送出）。原本是對話框，而且用 inSampleSize=4 解碼，很小。
  - 視訊畫面：改成**全螢幕**；對方的影像照比例佔滿（三人時上下各半），名字在左上；自己的小畫面在右上角 108×144、填滿裁切、疊在上面；「離開視訊」在下方。原本是對話框裡兩個固定高度的框。
  - **一對一視訊：對方離開，我也自動結束**（收到 video_leave 且聊天只有一位對方）。三人時照舊留著。
- **聊天位置改用地圖縮圖**（使用者 2026-12-07）：位置泡泡上方放 130dp 高的地圖縮圖（以位置為中心、紅點），點了開地圖 App（原本的「查看地圖」按鈕拿掉）；下面照舊顯示時間、分享狀態。Android 用 OpenStreetMap 公開圖塊（zoom 16，拼 2×2 後裁切，圖塊存 cacheDir/osm_tiles 30 天，帶 User-Agent，右下標「© OpenStreetMap」）；`ui/ChatMapThumbnail.kt`。**iOS 照做：用 MKMapSnapshotter**（Apple 免費），同樣大小、紅點、點了開 Apple 地圖。隱私：地圖服務只知道看了哪一帶的圖，看不到聊天內容。新字串「地圖」。
- 聊天照片／位置泡泡寬度（使用者 2026-12-07）：泡泡只佔自己那一邊、最寬 245（Android 原本就是 `widthIn(max = 245.dp)`）；iOS 原本照片、地圖會撐滿，iPad 上看不出是誰送的 → `ChatDirectTimeline` 內容限寬 229＋padding 8。
- **視訊邀請放進對話＋通知；視訊版面可切換**（使用者 2026-12-07，Android 先做）：
  - 主機：`POST …/msg` 新增 `kind: "video"`（沒有內容），跟一般訊息一樣推播，payload 多帶 `"k": "video"`；APNs 用 `loc-key: DYLAN_CHAT_VIDEO_INVITE`（**iOS 要在 Localizable 加這個 key**：「{名字}邀請你視訊」或「有人邀請你視訊」）。talk_test 有測。
  - talkcore：`TalkMsg.system` 不含 video；`ChatFormat.preview` → 「[視訊邀請]」；`ChatStore.sendVideoInvite(g)`。
  - Android：我**先開**視訊（不是加入別人的）→ 送一則 video；對話裡顯示卡片「{0} 邀請視訊」，對方 2 分鐘內有「加入視訊」按鈕（走跟視訊按鈕一樣的權限＋加入流程）；推播 k=video 時通知文字「有人邀請你視訊」。
  - 視訊畫面底部：「上下框／大小框」切換、「對調」、「離開視訊」。大小框＝一個佔滿（照比例）、另一個右上 108×144；上下框＝每人一格（填滿裁切）；對調＝自己變大的／自己換到最上面。等待對方時自己的畫面佔滿。
  - 舊版 App 收到 video 會顯示空白泡泡（只影響還沒更新的）。**要部署主機**（talk.py、push.py）。

## 邀請新朋友加入大D（2026-12-07，Claude Windows，分支 feature/invite-links）
使用者：新使用者不要每次都到 Mac 掃 QR；每個人都能邀請。
- **主機**：`POST /v1/talk/invite`（要 `X-Contact-Token`）→ `{"code","expires","url","link"}`，不快取。邀請碼 12 字（`token_urlsafe(9)`，跟一鍵配對連結同格式）、一次性、24 小時；config.json 只存雜湊（`invites`），每人最多 10 個有效碼（多了作廢最舊的）。`link` = `<public_url>/join#c=<碼>`。
- `GET /join`：公開、不用登入、沒有秘密的頁面。碼在 `#` 後面不會送到主機也不進記錄；頁面用 JS 組按鈕：Android「開啟大D」= `intent://pair?url=…&code=…#Intent;scheme=dylan-play;package=tw.dylan.wristai;S.browser_fallback_url=<Play 連結>;end`（沒裝會去商店），iPhone／iPad「開啟大D」= `dylan://pair?url=…&code=…`，另有下載按鈕。商店／TestFlight 公開連結放 config.json 的 `store_links`（`{"play": …, "ios": …}`），**不寫進 repo**。
- `/v1/pair` 收到不是 QR 碼的 code 會試邀請碼：裝置記 `invited_by`（邀請人的通話身分 id），回應 `via=invite`。這台裝置第一次 `/v1/talk/register` 建新身分時，主機直接讓兩人成為好友（不用再接受）。已有身分再註冊不會重加。
- **Android**：加好友視窗多一行說明＋「邀請新朋友加入大D」→ `TalkFriends.invite()` → 分享選單傳「一起來用大D：…
<link>」。Play 版收到 `dylan-play://pair` 走原本的一鍵配對（只收編入的 HTTPS 主機、已配對就不動）。
- **iOS 要照做**：加好友畫面同樣的按鈕與分享文字（strings.json 已有英韓）；`dylan://pair?url=&code=` 原本的配對流程就能用邀請碼，確認 TestFlight 新裝的 App 點了會配對、之後註冊通話身分。
- 測試：talk_test `test_invite_code_pairs_once_and_befriends_inviter`、admin_http_test `test_invite_link_pairs_new_device_and_befriends_inviter`（邀請→/join→配對一次→註冊→已是好友）。
- 還要：部署主機、在 config.json 填 `store_links`；Play 測試人員開放加入（Google 群組）、TestFlight 外部測試公開連結。

## 圓弧選單加文字、單一弧（2026-12-07，Claude Windows，分支 feature/arc-labels）
使用者轉述抱怨：「不知該按哪個」。原因：純圖示、兩圈交錯；主鈕在首頁是房子、弧上「今天」也是房子；「上一層」用的是旋轉箭頭圖示。
- 所有泡泡排在**同一條弧**（半徑 200dp，從正上方排到正側邊，等角度）。首頁層 6 顆：今天、錄音、飲食、翻譯、對話、設定；功能層：各子分頁，最後「上一層」「回首頁」（靠側邊、拇指最好按）。
- 每顆泡泡**外側（往畫面中間）有文字**膠囊（labelLarge），所在頁那顆用主色。點文字等於點泡泡；文字對無障礙隱藏（泡泡本身已有說明）。
- 主鈕：收著＝所在頁圖示＋小字「選單」；打開＝✕。
- 上一層改用 ← 箭頭（AutoMirrored ArrowBack）。
- 拖曳選取、換左右角、第一次提示圈都照舊。Fold5 外螢幕（約 344dp 寬）最遠的文字約距邊 330dp，放得下。
- **iOS 要照做**（RadialNavigation.swift）：同樣的單一弧、文字、✕、「選單」字、← 上一層。新字只有「選單」（strings.json 已有英韓）。

## 台語聊天文字翻譯（2026-12-07，Codex Windows）

- 共用 ChatStore：已知完整短句送出時帶 nan-TW，收到已知句型時也可辨識舊版標為華語的訊息。原文照舊儲存與顯示；接收方使用華語時直接顯示短句譯意，其他語言沿用平台翻譯引擎，以華語為中介。
- 首批只支援詞表列出的完整句型（含借字、漢字／臺羅混寫）。未命中的訊息沿用原流程；若已標台語，則顯示原文。不改台語語音收音、辨識或翻譯目標清單。
- 驗證：TalkCore JVM 測試覆蓋台語辨識、華語直出、其他語言中介、原文保留、華語反例和連結。Android Debug 建置與單元測試通過。iOS 需由 Mac 重建 TalkCore 並跑聊天室驗證；詞表待母語者複核。
