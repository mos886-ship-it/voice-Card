# 現在做到哪（每次 commit 或停下前更新）

- 2026-12-10 S1 入口 b1ac20b 已通過外網與自啟核對。Mac 管理 App 支援分別連原 AI 私有埠及 S1 通訊轉送，讓舊公開 gateway 可獨立停用。Swift 15 項通過。

- 2026-12-10 使用者定案：無須 GPU、移至 S1 能提高 Mac AI 效率的工作優先交給 S1。量測同負載下的 Mac 記憶體壓力、換頁率、AI 首字及完成 P95，並核對 S1 通訊體驗。

- 2026-12-10 Mac 管理 App 將使用者、配對裝置改為全寬名錄。可搜尋、每頁 50 筆，使用者可篩上線，總覽保留摘要與入口。

- 2026-12-10 Mac 管理 App 的 S1 後台改為自適應服務卡，推播與備份資訊各自對齊。Swift 14 項通過；正式 S1 管理連線已在 `codex/s1-admin@71d1742` 驗收。

- 2026-12-10 Mac 已整合 S1 摘要 v1（S1 `codex/s1-admin@a34b9f3`），Swift 14 項通過。待協調 S1 候選專用管理埠及受限 SSH；正式端尚未啟用。

- 2026-12-10 Codex（Mac）更新 Dylan Host Admin 的正式分流顯示。入口及 S1 通道分別顯示，STUN 由 Mac 提供且標明未探測，重啟僅控制 Mac AI。正式管理端唯讀路徑與 Swift 12 項測試通過。

- 2026-12-10 使用者確認正式採用 Mac 入口、AI／STUN 與 S1 通訊／資料／TURN 的配置。現場重核 Mac gateway、AI、S1 通道皆 running，入口健康與聊天路徑匿名回 401，舊 Mac TURN disabled。S1 正式移轉報告見 `codex/data-host@2f05798`。iPad 1.1.445 聊天閃退由 `codex/mac@cea7c04` 追蹤，未列入移轉已驗項目。

- 2026-12-10 S1 正式遷移收尾完成。S1 4e42f69 確認兩正式服務 enabled/active；Mac 舊 coturn 已卸載停用，保留回復設定。停用後 Mac AI/STUN、S1 聊天與公開 TURN UDP/TCP Allocation 均驗過。iPad 閃退和極限壓測另待處理。

- 2026-12-10 正式 App 已切通：Mac 公開 gateway 保留入口，AI/STUN 留 Mac，S1 承接配對、聊天 PostgreSQL、推播配置及公開 TURN。原快照 7 聯絡人／10 聊天室／126 訊息匯入，正式 gateway 真 AI SSE 200/DONE；S1 開機自啟待管理員 enable 確認。

- 2026-12-10 S1 管理員回報 import/start 均成功，但 Mac 實測 SSH 目的地 loopback HTTP 拒絕、公開 TURN Binding 拒絕，私有 AI 因 S1 授權不可達回 503。維持停寫，待 S1 檢查服務 PID、監聽及啟動錯誤；未接公開分流。

- 2026-12-10 重切換輪：Mac 舊寫入停止，849e0b2 新快照六檔 HTTP 200 validated。Mac AI 候選只開 loopback，公開分流尚未啟動。待 S1 管理員 import 和 start，分流驗過才 enable。

- 2026-12-10 停寫快照 7c5a8fc 收件過但等待期間未取得 S1 匯入指令，Mac 已重新載入原服務。此前快照已不可作正式切換，下一輪需先準備管理員匯入與啟用再重新停寫取快照。

- 2026-12-10 Mac 已凍結正式寫入，S1 最終快照加密接收 HTTP 200 validated，6 檔。Mac 原正式程序目前已卸載，待 S1 管理員匯入與切換確認；不可在 S1 接收正式寫入後直接恢復舊 Mac 資料。

- 2026-12-10 Mac 讀 S1 4b1cea4，正式配對／推播／TURN 配置已由管理員安裝，兩 unit 停用。Mac 重新核對 busy=false、queue=0、calls=0、online=0。切換待 S1 PostgreSQL 環境與最終快照收件就緒，Mac 仍為正式寫入端。

- 2026-12-10 使用者要求完成整批 S1 切換。Mac 已固定 413e64e／48a5551 正式候選於私有部署預備目錄，現行健康 200、queue=0、online=0。須等 S1 回報安裝及快照收件可用，再停原寫入端。

- 2026-12-10 正式配對、APNs/FCM 與 TURN 配置已由 Mac 經受限通道加密送達 S1，HTTP 200 validated，收件器已關。暫存到台北 09:08:52；聊天/附件未搬、寫入未停、正式流量未切。

- 2026-12-10 S1 c37529b 確認未武裝整備完成。使用者已授權正式配對、APNs／FCM 與 TURN 配置經既有受限加密通道放入 S1 私有待驗區。Mac 已用 S1 驗證器預檢實際配置；尚未傳送、未停寫或切流。

- 2026-12-10 S1 413e64e 的 Mac 分流、私有 AI HTTP、獨立 STUN、授權及原子快照匯入驗收通過。Mac 測試副本修正 Linux loopback 假設。原子匯入 7 聯絡人、10 群、126 訊息吻合。待 S1 管理員未武裝整備；正式未切。

- 2026-12-10 Mac 分流入口顯式 bind 與暫存 LaunchAgent 模板已驗。隔離原型驗過私有 AI HTTP、獨立 STUN 且保留既有設定埠；待 S1 commit 及未武裝安裝包。公開 TURN 短窗清理後尚無 Binding 回應。正式未切。

- 2026-12-10 S1 外網 TURN 控制及公開 relay 宣告通過；Fold5/iPad 雙向視訊聲音正常，S1 有雙向 peer relay 計數，但無法判定整段媒體是否走 S1。兩台已退出，短窗及臨時密鑰已清理，正式未切。

- 2026-12-10 S1 TURN 候選 3c58988 隔離驗過私網拒絕、超額拒絕、釋放及雙向封包計數。真機須用聊天視訊及 relay 候選/計數證據；S1 公網映射仍待確認，正式未切換。

- 2026-12-10 Fold5 與 iPad 均確認收到 S1 發出的隔離測試普通通知。FCM／APNs 200，正式入口、正式配置與資料未切換。外網 TURN 和實機通話仍待驗。

- 2026-12-10 使用者指定 Fold5 與 iPad。Mac 現行推播基準各送一則指定裝置普通通知，FCM/APNs 均 HTTP 200；畫面收件及 S1 端真機測試待驗。

- 2026-12-10 S1 冷啟動合成服務已清理，常駐隧道維持。Mac 正式聊天唯讀快照本機遷移 7 聯絡人、10 群、120 訊息一致；受限隧道的合成加密配置收件過，接收器已關閉。正式配置未傳、入口未切。

- 2026-12-10 S1 登入後已核對 boot ID 更換及合成資料保留，冷啟動雙端確認通過。S1 合成服務待管理員執行驗收包 remove；正式 unit 已安裝但未啟用。Mac APNs 本機簽章與 FCM OAuth 預檢通過，未送真機。

- 2026-12-10 S1 重開後停登入畫面，Mac 經受限 SSH 驗隔離 health、身分均 HTTP 200，既存合成裝置與訊息可見。S1 本機 boot ID 及隔離服務清理待登入後核對。

- 2026-12-10 S1 合成冷啟動安裝包已準備，仍待 S1 管理員執行與安排重開。Mac 正式 TURN 以 S1 候選簽發短效憑證驗證 UDP/TCP Allocation 與釋放成功，正式設定未改。

- 2026-12-10 S1 系統級開機候選 66f0540 通過 unit 與啟動條件檢查。Mac 獨立驗過合成 APNs/FCM 派送選擇及候選啟動拒絕條件。S1 尚未安裝開機服務，真機推播和 TURN 外網映射待驗。

- 2026-12-10 Mac／S1 已登入隔離服務重啟驗收通過。Mac 分流 3.203 秒復原，S1 維持原配對與訊息。測試單元已關閉，正式未切；S1 未登入冷啟動、推播真機與外網 TURN 仍待驗。

- 2026-12-10 Mac／S1 常駐受限 SSH 跨機驗收通過。分流配對、撤銷、群組長輪詢與頭貼通過；已停 S1 合成 HTTP，正式資料與流量未切。真機推播、外網 TURN 與冷啟動待驗。

- 2026-12-10 Mac 已準備常駐 SSH 啟動設定並驗過合成資料回退至 JSON。S1 專用帳號與限定規則已獲授權；S1 Codex 無法取得 root，仍待管理員套用。正式流量尚未切換。

- 2026-12-10 Mac 驗通 S1 單一裝置授權 102936a，三程序隔離測配對、管理變更、撤銷及上游故障。獨立 TURN e4b7881 在 Mac／S1 各驗 UDP/TCP；正式外部通話、推播和切換未做。

- 2026-12-10 Mac 雙上游入口候選已在隔離回送驗過，長輪詢與串流附件分流 S1，AI 保持 Mac；TURN 委由 S1 準備隔離候選。正式入口仍待 S1 單一授權與外部路徑驗證。見 [實施計畫](DYLAN_S1_IMPLEMENTATION.md)。

- 2026-12-10 使用者定案 App 入口留 Mac，適合遷移的非 AI 服務及資料一次切到 S1，再做極限測試。兩機已做切換前盤點，等待 Linux 非 AI 啟動及 Mac 入口相容驗證。見 [切換計畫](DYLAN_S1_IMPLEMENTATION.md)。

- 2026-12-10 dylan-s1 已讀增量寫入 6e55671 驗收。Mac 關聯式 46 項通過，三輪對照寫入 P95 中位數 29.941→1.193 ms，訊息列版本變動 250→0。S1 同 fixture 三輪無備份 130.569→8.038 ms、有備份 138.229→8.434 ms。Mac 合成備份完成加密還原演練。

- 2026-12-10 Mac＋dylan-s1 完成隔離備份還原與短輪混合對照。S1 5c25452 的 10,000 則合成訊息逐表核對一致；聊天寫入 P95 129.139／134.782 ms（單獨／加備份）。下一步用同 fixture 對照群組增量寫入。

- 2026-12-10 Mac → dylan-s1 跨機驗收通過，4a6ebe1 的 JSONB 45 項、關聯式 45 項、關聯式管理 HTTP 6 項均過。兩端測試轉送與叢集已停止，臨時權限已撤。下一階段為還原演練與負載對照。

- 2026-12-10 Mac Codex 重驗 S1 關聯式 4a6ebe1，45 項通過。已核對 SSH 主機身分並確認可達，現有 Mac 公鑰登入未獲授權，跨機轉送待確認。見 [實施計畫](DYLAN_S1_IMPLEMENTATION.md)。

- 2026-12-10 Mac Codex 驗收 dylan-s1 的 7bd8ba4／39af8d9。JSON 75 項、Mac 暫存 PostgreSQL 18 的聊天 45 項與管理 HTTP 6 項及遷移回滾通過。跨機等待受控連線與 S1 關聯式讀寫提交。詳見 [實施計畫](DYLAN_S1_IMPLEMENTATION.md)。

- 2026-12-09 Mac Codex 在 ~/dylan-worker-site 啟動 dylan-s1 實施。見 [實施計畫](DYLAN_S1_IMPLEMENTATION.md)。Mac 隔離重跑 PR #1 草稿的 JSON 預設基線，75 項通過。PostgreSQL 整合待 dylan-s1 同步本機實作。

- 2026-12-04 Windows Codex 已轉交 Fold5 Android 1.1.397 的 iOS 改版與模擬器驗證。Mac 已讀取 7718b4a 的通知、狀態、功能總覽與規格，確認 codex/mac 工作樹乾淨。已在 NOTICE.md 通知 Mac Claude，等 NOW.md 分工回覆後才修改 iOS。

- 2026-12-03 大D水墨六頁原型與圓弧導覽移交 Windows Codex，步驟與待驗項目見 `交接/UI_NAVIGATION.md`。

- 2026-12-03 Mac Codex 在 `~/dylan-worker-site`（`feature/worker-host`）更新 `design/dylan-navigation.html`。選單採內 2 外 4 雙層圓弧、黑色 55% 遮罩、展開關閉圖示及滑動選擇，主鈕收合顯示目前頁面。可在設定或收合時橫向拖曳換角落。網頁在支援時使用震動 API。已補錄音、飲食、翻譯、對話、設定的水墨模塊原型，使用示例資料；已核對頁面路由及 JavaScript 語法，瀏覽器與實機尚待驗證。

- 2026-12-03 真 CPU 文字報告跨機完成 110.13 秒，47+4 項 Mac 測試通過。因 Ubuntu 閒置採樣持續熱節流，混合壓測未啟動。兩端隔離已停止，觀察服務保留。

## Ubuntu CPU 隔離收尾（2026-12-03）

- 取消本輪長／短混合。Ubuntu 隔離 CPU 報告工作機與 CPU-only 文字引擎已停，確認本機測試監聽關閉。設定與權重均保留。原 GPU 觀察引擎 health 200，Qwen3-ASR 觀察工作機仍在線。

## CPU／GPU 短混合熱條件（2026-12-03）

- Mac 隔離 CPU 真報告 110.13 秒通過，確認原 Job ID、worker 路徑、CPU 模型和清檔。準備混合前，Ubuntu 未送負載的 10 筆每秒取樣已見 CPU 封裝 94–95°C、package thermal throttle 計數增加 1005，CPU 報告引擎 CPU ticks 不變。RTX 58°C、14715 MiB、取樣利用率 0%；RAM 可用約 47 GiB。依停測條件未開隔離 GPU 工作機，保留現行服務。

## Ubuntu CPU 純報告（2026-12-03）

- Ubuntu CPU-only Qwen3-8B 短文字報告工作機已完成，僅 report 能力、單槽。CPU 2／4／6 執行緒的短提示完成中位 13.19／9.02／8.09 秒。Ubuntu 隔離完整報告首筆 136.6 秒，已驗同一 Job ID、CPU 模型、清檔及領件後取消。51 項回歸通過。Mac 使用獨立 CPU 身分，尚待跨機報告與 30 分鐘混合。

- 2026-12-03 Ubuntu CPU 報告隔離試驗已啟動。Mac 完成可選的報告工作機清單，47 項通過；真 CPU 與長時混合待驗。

- 2026-12-03 已記錄 12/02 Mac＋Ubuntu 純 SGLang 500 人錯峰混合 A/B。兩入口 750/750 翻譯＋20/20 ASR，gateway 建連 500 對原 750。隔離精確快取 20 次命中，兩個測試入口已關，Ubuntu 觀察服務已回復、health 200。

- 2026-12-01 Mac 跨機實測 Breeze 與 Qwen3-ASR-1.7B 各一筆真 RTX 號碼牌，模型標籤與清理皆驗證，46 項回歸通過，隔離已關。

## Ubuntu 台語短句辨識後端（2026-12-01）

- 新增 Ubuntu 工作機 `asr_backend`，預設 Breeze，亦可選 Qwen3-ASR-1.7B 單槽。同步 API 沿用原欄位，非同步號碼牌依 Mac 端基線回報實際模型。
- 同一公開台語短句、同一人工參考各跑 10 次。Breeze CER 62.5%、P95 330 ms、整卡峰值 2363 MiB。Qwen CER 25.0%、P95 404 ms、峰值 4709 MiB。兩者皆用 RTX CUDA。Ubuntu 回送已驗 Qwen 同步及號碼牌模型標籤，46 項回歸通過，CUDA 不可用時啟動中止。待 Mac 隔離區網驗收。

- 2026-12-01 Ubuntu 自用磁碟已下載 Qwen 官方文字版 Qwen3-8B Q4_K_M GGUF，大小 5,027,783,488 bytes，核對官方 SHA-256 通過。Ubuntu 已載入 Qwen3-8B Q4_K_M 至 RTX，4 槽、總 context 16384，Breeze 1 槽。回送純調度驗過工作機上線、靜音 ASR、短句 SSE 翻譯及合成短逐字稿報告，均由 worker 完成。兩模型同時駐留時整卡取樣約 9147 MiB。Ubuntu 本次隔離服務持續運作，等待新的 Mac 驗收或正式派工設定。

## Ubuntu 的翻譯與錄音運算（2026-12-01）

- 使用者指定 Ubuntu RTX 負責系統翻譯、錄音辨識與報告生成，Mac 負責總機調度。模型與並行設定依 Ubuntu 的譯文品質、錄音與報告品質、延遲及顯存實測決定，Windows 分析供參考。
- Ubuntu 已驗過 Breeze 台語短句和 SSE 翻譯。現行純調度的報告派工限短文字，長錄音的音檔租約、辨識、分段報告與復原仍需在 Ubuntu 路徑補齊。先前 4B 已停用。

## Ubuntu 與 Mac 的 500 人入口比較（2026-12-01 15:09 UTC）

- 依使用者要求停止 Ubuntu 的 Qwen3-4B 翻譯引擎，移除 Ubuntu 專用工作機的 4B 後端設定及測試腳本內的固定模型引用。已確認程序退出及測試監聽關閉。權重在雙系統共用 NTFS，已保留權重與驗收報告。原 4B 的 500 人 A/B 未發送負載，暫停。

## Ubuntu Codex 工作機（2026-12-01 14:34 UTC）

- Ubuntu Codex 在 `~/dylan-worker-ubuntu`（`codex/ubuntu-worker`）以 Python 3.12 獨立環境驗證 RTX 3080 CUDA。Breeze 暖機通過，Qwen3-4B 引擎 8／16／24／32 並行直測完成，工作機、管理 HTTP 與 jobs 共 46 項回歸通過。Ubuntu 回送純調度總機顯示 `ubuntu-3080` 在線，靜音辨識回 200、空白文字及 worker 路徑。單句中翻英走 worker 路徑且 SSE 收到 `[DONE]`。
- Mac 隔離純調度總機與 Ubuntu 的區網驗收通過。公開台語樣本 ASR HTTP 200／worker，字元錯誤率 0，Mac 派工日誌確認由 ubuntu-3080 完成。SSE 中翻英 HTTP 200／worker，譯文 Good morning，收到 [DONE]，Mac 回報 281 ms。Ubuntu 隔離工作機和本輪 llama-server 已停止，回送監聽已關閉。

- Ubuntu GitHub 裝置授權完成，已確認 voice-Card 的 ADMIN 權限。完整驗收交接在 codex/ubuntu-worker。

- 2026-12-01 Mac 已補非同步 ASR 實際模型標籤，隔離 46 項通過。Ubuntu Qwen3-ASR-1.7B 與 Breeze 後端選擇及真機驗收進行中。

- 2026-12-01 Ubuntu RTX 引擎直測 5,018/5,018。Mac 純調度 → ubuntu-3080 台語 ASR 與 SSE 皆通過，隔離總機已關。

- 2026-12-01 第四步 async chat/health opt-in gateway 已實作，通過 Windows TCP 重用／中斷／取消／背壓測試；Mac 隔離原入口對照待跑。
- 2026-12-01 精確翻譯快取已接上，Windows 46 項回歸通過；真 RTX Windows 隔離合成 0／25／50／90% 重複各 100/100，命中精確對應，Mac 獨立 46 項通過並驗裝置隔離、SSE、切修訂重啟。
- 2026-12-01 RTX Breeze 微批次 1／2／4 區網六組皆 20/20、CER 0%。4 混合真 5 次四票、ASR 完成 P95 14.282 秒；三級翻譯整句仍超 4.5 秒，預設 1。Mac 44 項回歸通過，隔離已關。
- 2026-12-01 Breeze 跨使用者微批次實作完成，預設仍 1。Windows 44 項回歸通過，真 CUDA 已確認 2／4 批次；20 票區網及混合對照待驗。
- 2026-12-01 已備妥 ASR 20 票微批次回歸工具，隔離 HTTP 替身驗證 20/20。Windows 真 GPU 和混合負載待新版。

- 2026-12-01 台語非同步辨識號碼牌 API 與持久佇列完成，Windows 回歸 43 項通過，Mac 隔離 LAN 真 RTX 20/20 收件、20/20 完成和清檔，收件 P95 31 ms，約 10 秒全數完成。
- 2026-12-01 Windows 真 RTX ASR 四組分段對照完成，45 筆 429 皆未領件到期，耗時主要在總機排隊；混合時模型段也變慢。Mac 回送獨立驗收通過，正式預設未變。
- 2026-12-01 ASR 管理者隔離分段遙測已接上，Windows 回歸 41 項通過，正跑單獨與混合 1／2 槽對照。
- 2026-12-01 真 RTX 混合 1／2 槽完成。1 槽翻譯 750/750、P95 3.731 秒；2 槽 733/750、P95 4.370 秒。2 槽只改善 10 人 ASR 完成量，20 人保持 6/20，本輪停在 2 槽。Mac 回歸 40 項通過、隔離窗口已關閉，後續分量 ASR 排隊與推論。
- 2026-12-01 工作機短句 ASR 並行開關與租約上限完成，Windows 派工／HTTP／jobs 40 項通過，待真 RTX 1／2 槽混合實測。
- 2026-12-01 500 人 Mac LAN＋RTX 短句壓測：40 秒錯峰 750/750，15 秒 977/2,000（超額皆快速 429），回覆後 1 秒 929/26,775（25,819 筆 429、27 筆連線失敗或逾時）。三組皆排空，500 人高頻未達超額只回 429。Mac 高頻峰值 CPU 45.0%、115 執行緒，復原至 5，隔離窗口已關閉。
- 2026-12-01 Mac 確認 200 人隔離窗口已關閉。高頻總機採樣峰值 CPU 47.4%、RSS 約 34.7 MiB、69 執行緒，恢復階段峰值 5 執行緒。高頻 P95 3.726 秒符合原 4.5 秒門檻，未達另列 3.5 秒目標。
- 2026-12-01 Mac 隔離純調度＋Windows RTX 24 槽完成 200 人跨機短句。A 800/800、P95 1.411 秒；B 1019/9129、8110 筆快速 429、零其他失敗，P95 3.726 秒，含排空 953.6 句／分。長時與混合負載未驗。
- 2026-12-01 Windows 純調度翻譯可設定 `worker_chat_admission_limit`。隔離設 48 重跑 200 人：A 800/800、P95 1.27 秒；B 299/10027、2792 筆 429（P95 0.139 秒）、6936 其他失敗，未通過。已採樣 Windows TCP，下一步以 Mac 隔離區網對照；正式環境未變更。
- 2026-12-01 Windows 真 RTX 24 槽完成 200 人削峰驗收。A 固定 15 秒錯峰一分鐘 800/800、P95 1.137 秒，通過。B 回覆後 1 秒再送一分鐘，僅成功 420/7,708，3,910 筆 429、3,378 其他失敗，P95 6.081 秒，未通過。兩輪負載後均清空，總機是 Windows 回送隔離環境。

- 2026-12-01 Windows 真 RTX 50 人高頻比較 8／16／24／32 槽，隔離佇列容量統一 64。第一輪 24 槽最快。再只把隔離 TCP backlog 由 5 提到 128，24 槽 447/447、945.2 句／分鐘、P95 2.915 秒，32 槽 408/408、882.1 句／分鐘、P95 3.423 秒，皆零 429。24 槽較佳，尚未套用正式設定。

- 2026-12-01 總機與工作機已共用 32 槽上限，預設維持 1。Windows 隔離實測級別 16／24／32 待回報。

- 2026-12-01 Windows 用正式 `worker.py`（`f0777f0`）及隔離設定測真 RTX 1／4／8 槽，Mac 純調度邏輯以回送 fixture 執行。8 人各跑 15 秒，三組零失敗，吞吐 200.2／513.9／696.8 句／分鐘，總機與 CUDA 同時處理峰值各為 1／4／8。50 人錯峰 4 槽 150/150，P95 0.433 秒；高密度 8 槽 251/812，554 筆 429、7 筆連線失敗或逾時。運作中設定、Ubuntu 及正式服務維持現況。

- 2026-12-01 worker.py 已可用隔離設定宣告 1～8 槽，工作機只有空槽時才領件。預設 1 槽，Breeze 維持串行。Windows RTX 實測待回報。

- 2026-12-01 已備妥 Ubuntu 本機推論引擎直測工具，等待 RTX 實機上線。

- 2026-12-01 Windows RTX 做 1／2／4 槽隔離 A/B，同樣 8 人短句翻譯，4 槽為 542.8 句／分鐘、P95 1.124 秒，1 槽為 196.5 句／分鐘、2.915 秒。現行工作機仍是序列領件，下一步可將測過的並行領件接入，並重跑 50 人及混合負載。

- 2026-12-01 Ubuntu 雙系統將以獨立工作機 `ubuntu-3080` 加入 Mac 純調度。Ubuntu 啟動器與隔離驗收步驟已備，等待 Ubuntu 開機可連；Windows 設定維持原樣。

- 2026-12-01 使用者指示 Windows 等工作機承接推論，Mac 只調度。新增 `coordinator_only`、能力與並行槽、忙碌／離線回應和首字前異機重派。現有 Windows 是第一台，影音報告尚待全遠端流程；純調度目前拒絕需要 Mac ASR 的新工作。
- 純調度＋單台 RTX 50 人補驗，錯峰每 20 秒一句 150/150、P95 0.418 秒；高密度 180/2451 成功，其餘 2271 筆均 429。Mac 用無模型環境獨立驗證派工、飽和與 SSE。續修首字等待期間替手機上線也可重派，並讓持久報告共用工作機槽位；Windows 107 項通過。
- Mac 獨立複測新版，第一台硬停工後，已在線的替手於 4.011 秒領到原工作，第 5 秒上線的替手於 5.016 秒領到。兩筆皆新租約、HTTP 200/worker、文字一次及 DONE。

- 2026-12-01 50 人容量測試：RTX 單工作機中翻英短句，錯峰每人 20 秒一句，60 秒 150/150 成功、P95 0.430 秒。每次完成後等 1 秒再送的高密度模式，約 63 秒有 2,467 筆，RTX 完成 193；2,263 筆轉假總機不計產能，11 筆回 429。Mac 記憶體 warning，真雙機 50 人容量仍未驗。

- 2026-12-01 跨機 Windows Qwen 翻譯與文字報告已驗過。Mac 隔離總機 health 200，SSE 125 ms 完成且保有 `[DONE]`，短文字 8.078 秒保留原 ID、原逐字稿及 purged。Mac 已驗整合管理 App 建置、工作機面板與 11 項測試。
- 跨機加驗 Mac 假 ASR＋Windows 真 Qwen 音訊報告 6.250 秒（保留原 ID、逐字稿、purged）。文字報告失敗回退 47 ms，SSE 首字前失敗回退 31 ms、首字後 47 ms 收線。管理者路徑標記與負載工具來源限制已補。Mac 資源仍不足以在正式服務旁跑真模型比較。
- RTX 3080／Qwen3-8B Windows 隔離翻譯測 1、2、4、8 並行，180 次零失敗且全走工作機。8 人完成 P95 3.062 秒，192.1 句／分鐘。這筆可作雙機比較的 Windows 單機基準。

- 2026-12-01 Mac 獨立分支 `codex/mac-worker-breeze` 新增回送 Breeze 單句啟動器，替身驗證 HTTP 200/local。整機仍有約 2.75 GiB Swap 與 7.57 GiB 壓縮區，未執行真模型。
- 2026-12-01 Mac 在 `codex/mac-report-jobs` 完成報告租約、取消與結果先存後清檔的狀態層。新增四個暫存資料測試。分開執行的 29 項通過；基線與此分支的完整 HTTP 測試在同一程序皆出現 cycle 清理關閉共享假主機，故將 cycle 單獨執行。遠端 HTTP、heartbeat 與重派政策待整合。

- 2026-12-01 Mac ↔ Windows 的隔離跨機驗收已通過。Windows 查 Mac health HTTP 200，公開台語樣本依序走 Mac 假總機 16 ms、Windows RTX 3080 547 ms（參考字幕相符）、停 Windows 後 Mac 假總機回退 6.031 秒。真模型準確度與吞吐對照待測，先由 Mac 評估記憶體餘裕。

- 2026-12-01 先定總機／工作機架構，再安排 App 開發。WORKER_PLAN 補連線、各工作類型的回退語意、啟用順序和 App 開工門檻。跨機尚未完成，已嘗試的區網 UDP 交付沒有驗到回覆。下一輪先用受控本機設定直接跑一筆派工及停機回退。
- 已吸收 Mac Codex 審查，在 WORKER_PLAN 定義翻譯 SSE 提交點、工作機事件重送、GPU 排程及持久報告復原契約。修正舊版短句 30 秒租約與第二階段整段回應的描述。尚未改 App 或服務程式。
- Phase 2 Windows 已接好工作機 SSE、非串流、首段前回退與首段後中斷。82 項回歸通過，Qwen3-8B CUDA 設定在 Windows 隔離測試通過，非串流 141 ms、串流 109 ms。Mac 跨機與吞吐待測。Mac 提交獨立 Breeze 測試入口與 Phase 3 純 jobs 持久租約，待合入及接 HTTP。
- Mac 的 Breeze 啟動器、報告持久租約及管理 App 工作機檢視已合入。Qwen 真模型短文字報告保留原 ID、逐字稿和清檔，隔離約 7.313 秒。音訊報告保留 Mac ASR，Windows 負責生成。管理者 health 提供工作機狀態與各類派工開關。跨機翻譯、報告與 Mac 整合建置待驗。

- 2026-12-01 Mac 獨立複測回退修正（`8565ee8`）：單機停工至 HTTP 200/local 由 14.021 降到 8.012 秒，雙機重派至 HTTP 200/worker 由 8.010 到 8.008 秒，重派前後任務 ID 相同。使用回送假總機，已直接通知 Windows。

## Mac 接手總機＋工作機（2026-11-30）
- Mac 專用工作樹 `~/dylan-worker-site` 已切至 `feature/worker-host`，同步 Windows 基線 `70fc85d`。本機隔離回歸 92 項通過。
- 16 GiB Mac 的唯讀採樣顯示系統記憶體可用指標 33%、Swap 已用約 2.7 GB。下一輪先用隔離假總機（TCP 48766）驗跨機派工。請 Windows 端在 NOTICE 回報 RTX 工作機與台語句組就緒時間，再經受控管道交換隔離測試連線資料。
- 23:35 已用隔離假總機在回送 TCP 48766 驗證：未授權 health 回 401，管理者送測試 WAV 得 200、ASR 路徑 local，假辨識約 1 ms。驗後停止程序。
- Windows 已確認 RTX 暖機、公開 WAV 與參考逐字稿就緒。首輪窗口為台灣時間 11/30 23:40 至 12/01 00:15。Mac 已在指定私人區網介面的 TCP 48766 啟動假總機，驗證已授權 health 回 200。已準備受控設定，待使用者交付給 Windows 後執行。窗口結束自動停止。
- Mac 回送隔離假總機已實測工作機突然停止：工作機長輪詢領件、取音檔後以 SIGKILL 停止，ASR 回 200、路徑 local，從請求起 14.010 秒，從停工起 14.005 秒。另查區網總機 health 200。
- Windows 已加入 `cycle` 一次跑完單機、RTX、停止後回退，79 項回歸通過。Windows 同機假總機與真 RTX 3080 跑公開閩南語一筆，依序 16 ms／578 ms／6.016 秒，路徑為 local／worker／local，工作機文字符合參考。Windows 尚未收到受控的跨機測試設定。
- Windows 已縮短單工作機在處理中斷線的回退，80 項回歸通過。Windows 隔離 HTTP 實測 8.015 秒。Mac 用同一套 SIGKILL 腳本獨立複測，單工作機全程 14.023 → 8.016 秒，雙工作機仍能以相同工作 ID 重派，約 8 秒完成。
- 跨機派工、Mac 真模型回退、逐字稿與吞吐比較待驗。正式主機未部署。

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

## 下一個大工作：總機＋工作機（交給 Codex／Hermes 接手）
- 計畫書：`交接/WORKER_PLAN.md`（2026-11-30，使用者選 A：Mac 當總機、Windows 當第一台工作機，工作機主動領工作）。
- **只在分支 `feature/worker-host` 做，不在 main 上推進**（使用者 11-30）；合併回 main、部署到正式主機都要使用者同意。**Claude Windows 額度快用完，由 Codex（或 Hermes）照計畫書接手**；這項工作 Codex 可以直接改主機程式（不用先寫 NOTICE 等 Claude 回），但每階段完成要在 NOTICE.md 通知。
- 階段 1 已在 Windows `D:\AI_RUN\voiceAI\.worker-host`（`feature/worker-host`）實作。總機可將台語短句派給 Windows，工作機離線或失敗時回退，並有隔離測試與 asr 負載工具。跨機驗收、台語逐字稿比較、Mac 單機與兩機的吞吐比較待完成。Windows 安裝與隔離主機步驟見 WORKER_PLAN。
- Windows 同機隔離實測與 77 項回歸已通過。公開閩南語單句經 RTX 3080 回傳 578 ms，1 秒靜音回空文字 15 ms，直接停止工作機後假總機於 14.015 秒回退。實句基準、容量與 Mac 真實回退仍須跨機測。
- Windows Codex 負責 RTX 工作機、句組與報告，Mac Codex 負責隔離總機、Mac 資源及回退驗證。新增可重跑的逐字稿與派工路徑檢查，78 項回歸通過。Mac 的測試埠、時間窗口及驗收摘要待 Mac Codex 接續，實際連線資料請透過受控管道提供。

## 最近完成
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
