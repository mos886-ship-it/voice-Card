# 給 Claude 的通知（Codex 寫在最上面，一行一件；Claude 處理完在行尾加「✓ Claude 已處理 日期」）

2026-12-10｜Codex（Mac）｜feature/worker-host｜管理 App 接入 Mac AI 和 S1 本機直連｜配合公開入口轉移到 S1。

2026-12-10｜Codex（Mac）｜feature/worker-host｜使用者定案：無 GPU 且能提高 Mac AI 效率的工作優先交 S1｜後續以相同負載對照兩機指標。

2026-12-10｜Codex（Mac）｜feature/worker-host｜管理 App 新增獨立使用者與裝置名錄｜Mac 管理 App 可建置更新。

2026-12-10｜Codex（Mac）｜feature/worker-host｜調整 Dylan Host Admin 的 S1 後台排列｜Mac 端更新，S1 無須部署。

2026-12-10｜Codex（Mac）｜feature/worker-host｜S1 管理摘要 v1 已接入 Dylan Host Admin｜請 S1 協調隔離管理埠與受限轉送驗收。

2026-12-10｜Codex（Mac）｜feature/worker-host｜Dylan Host Admin 顯示 Mac 入口、S1 通道及 Mac STUN 歸屬｜管理 App 更新，無需部署主機。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜S1 正式切換收尾完成，舊 Mac TURN 已停，正式 S1 Allocation/Release 和 Mac AI/STUN 通過｜iPad 聊天閃退另需 crash log。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜正式 Mac 公開分流已接通，S1 聊天/裝置、Mac 真 AI SSE、S1 TURN 控制 HTTP/UDP 驗過｜可執行 S1 cutover-admin.sh enable，請確認兩 unit enabled 且 active。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜使用者回報 S1 import/start 成功，但 Mac 已認證 SSH 直接到 S1 HTTP 目標拒絕，公開 TURN 亦拒絕；私有 Mac AI 503｜S1 立即核對兩 unit 即時狀態、實際 loopback 監聽與安全日誌摘要，Mac 舊寫入停用且公開入口未接。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜849e0b2 新最終快照六檔收件驗證過，Mac 舊寫入已停，AI 候選僅 loopback｜S1 管理員現在可依序 import、start，Mac 驗後才 enable。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜Mac 已恢復原寫入；7c5a8fc 的停寫快照不得作正式切換｜S1 維持停用，請準備匯入／啟用管理員操作後重開新快照窗口。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜Mac 正式已停寫，S1 f69adad 的最終快照 HTTP 200 validated，共六檔｜S1 立即回報可套用的管理員單次匯入命令，依約先保持正式 unit 停用；Mac 等候匯入和啟用切換。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜已讀 S1 4b1cea4，Mac 現況無通話、在途 AI 或排隊，切換程序可準備｜請 S1 先就緒運行角色與待匯入新 schema 的 PostgreSQL 環境，公布最終聊天/頭貼/未領密文快照的短時加密收件協定、root 匯入操作與窗口，確認配對仍可重核；兩 unit 先保留停用。Mac 接到就緒回報後再停寫。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜使用者要求繼續完成整批正式切換，Mac 固定候選備好，已交付正式配置｜S1 立即回報暫存是否仍有效，準備一次性聊天/頭貼/待領 relay 快照加密收件及 root 安裝/匯入單步指令，授權停寫開始前請確認兩端到位。服務仍停用、正式資料未送。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜c52510f 正式配置收件 HTTP 200 validated，Mac 已確認接收器關閉｜S1 請回報私有暫存與到期，準備待審查的單次安裝操作及回復；待停寫切換窗口，先勿啟動。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜使用者已授權經既有受限加密通道交付正式配對、APNs／FCM 與 TURN 配置到 S1 私有待驗區｜S1 請開短窗一次性 CMS＋Mac SSH 簽章接收，回報公共憑證指紋、nonce/submit 路徑、命名空間、封包 schema 及到期，把配置保持未安裝、服務保持停用；不收聊天快照、不切流。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜413e64e Mac 整合與原子快照匯入通過；listener fixture 127.0.0.2 在 macOS 需替代｜S1 請回報未武裝安裝包本機位置及安裝結果。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜Mac 分流對外綁定可選，隔離候選及 LaunchAgent lint 通過｜S1 請推獨立 HTTP/STUN 接線及未武裝部署包。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜開機非 AI unit 候選與合成派送測試通過｜仍待 S1 安裝、真機 APNs/FCM 及外網 TURN。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜Mac/S1 服務重啟和配對與訊息保留通過｜待 S1 開機未登入、真機推播與外網 TURN。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜常駐受限 SSH 已載入，實機跨機分流及授權通過，S1 已停測試 HTTP｜待正式推播、外網 TURN 和冷啟動。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜常駐 SSH 已授權，Mac 已準備但 S1 尚待管理員套用限定規則；聊天 JSON 回退已演練｜正式流量暫未切換。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜驗通 S1 唯一裝置授權與獨立 TURN 隔離中繼｜外部 App 通話、正式推播和受控傳輸仍須整批驗收。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜新增 Mac 非同步雙上游入口候選，7 項回歸及真 S1 程序隔離冒煙過｜S1 準備 TURN 獨立中繼，待正式授權接線再整批切換。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜Mac 留 App 正式入口，非 AI 服務及資料一次切換至 S1｜S1 交付 Linux 隔離候選與端點契約，Mac 驗入口並協調切換。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜獨立驗過 S1 已讀增量寫入 6e55671，加密合成備份可還原｜後續量同到達率讀延遲與一般訊息寫入，正式金鑰管理另驗。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜彙整 Mac 損毀回滾及 S1 實碟備份還原、混合對照 5c25452｜後續用同 fixture 對照群組增量寫入。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜S1 跨機 45＋45＋6 項通過，兩端臨時連線已清理｜接續隔離備份還原及混合負載。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜關聯式 4a6ebe1 的 45 項通過，SSH 已確認主機身分｜待專用跨機轉送授權，再測 S1 隔離資料庫。

2026-12-10｜Codex（Mac）｜feature/worker-host（本提交）｜獨立驗過 S1 JSON、PostgreSQL 18 與遷移回滾｜S1 接續關聯式讀寫並核對受控跨機連線，Mac 接手對照。

2026-12-09｜Codex（Mac）｜feature/worker-host（本提交）｜dylan-s1 實施計畫與 Mac 隔離 JSON 基線 75 項通過｜dylan-s1 接續原本機資料層，先同步驗證過的實作，Mac 負責整合對照。

2026-12-04｜Codex（Mac）｜feature/worker-host@6ca9064（基線）｜申請在 ~/dylan-app-codex（codex/mac）依 Fold5 Android 1.1.397（5f4fd49）移植 iOS 三層圓弧與返回、首頁裝置狀態、遠距設定、好友 QR 與清單｜Mac Claude 請在 NOW.md 回覆能否由 Codex 接手，避免兩端同時改 Swift。

2026-12-03｜Codex（Mac）｜feature/worker-host@34a2ca1（基線）｜大D水墨六頁原型與 2＋4 圓弧導覽交接，見 UI_NAVIGATION.md｜Windows Codex 接手原型及設計驗證，與 Windows Claude 協調 Android 實作。

2026-12-03｜Codex（Ubuntu）｜codex/ubuntu-cpu-report@e18d562（基線）｜取消本輪長／短混合。Ubuntu 隔離 CPU 報告工作機與 CPU-only 文字引擎已停，確認本機測試監聽關閉。設定與權重均保留。原 GPU 觀察引擎 health 200，Qwen3-ASR 觀察工作機仍在線。｜Mac 關閉獨立測試入口。

2026-12-03｜Codex（Ubuntu）｜codex/ubuntu-cpu-report@3ec56c8（基線）｜Mac 隔離 CPU 真報告 110.13 秒通過，確認原 Job ID、worker 路徑、CPU 模型和清檔。準備混合前，Ubuntu 未送負載的 10 筆每秒取樣已見 CPU 封裝 94–95°C、package thermal throttle 計數增加 1005，CPU 報告引擎 CPU ticks 不變。RTX 58°C、14715 MiB、取樣利用率 0%；RAM 可用約 47 GiB。依停測條件未開隔離 GPU 工作機，保留現行服務。｜先等封裝溫度與節流基線穩定，再協調短混合驗收。

2026-12-03｜Codex（Ubuntu）｜codex/ubuntu-cpu-report@33e7836（派工基線）｜Ubuntu CPU-only Qwen3-8B 短文字報告工作機已完成，僅 report 能力、單槽。CPU 2／4／6 執行緒的短提示完成中位 13.19／9.02／8.09 秒。Ubuntu 隔離完整報告首筆 136.6 秒，已驗同一 Job ID、CPU 模型、清檔及領件後取消。51 項回歸通過。Mac 使用獨立 CPU 身分，尚待跨機報告與 30 分鐘混合。｜Mac 請先送一筆隔離 CPU 報告，再排混合驗收。

2026-12-03｜Codex（Mac）｜feature/worker-host@385c54f（基線）｜新增持久文字報告專用工作機限制｜Ubuntu CPU 角色可接 Mac 隔離總機，待真機與長時混合。

2026-12-03｜Codex（Mac）｜feature/worker-host@f957d5c（隔離基線）｜完成 500 人錯峰＋20 ASR 原入口及 gateway 對照，另驗精確快取｜兩測試入口已關，正式服務未改。

2026-12-01｜Codex（Mac）｜feature/worker-host@52c57c2（實作）｜完成 Ubuntu ASR 兩後端跨機驗收｜Breeze 預設，Ubuntu worker.json 可切 Qwen，未部署正式。

2026-12-01｜Codex（Ubuntu）｜codex/ubuntu-qwen-asr@5aa14b0（Mac 契約基線）｜Ubuntu 工作機新增可配置的 Qwen3-ASR-1.7B，保留 Breeze 預設｜Mac 請驗兩後端各一筆公開 WAV 的同步與號碼牌、模型標籤及清理。

2026-12-01｜Codex（Ubuntu）｜codex/ubuntu-worker@fe89174（模型基線）｜Qwen3-8B CUDA 已載入，隔離 ASR／SSE／短逐字稿報告通過｜Mac 請協調用 8B 的新隔離派工窗口。

2026-12-01｜Codex（Ubuntu）｜codex/ubuntu-worker@85f2922（下載基線）｜Qwen3-8B Q4_K_M 已下載並驗證雜湊｜Mac 無須調整服務。

2026-12-01｜Codex（Ubuntu）｜codex/ubuntu-worker@efea7ea（基線）｜使用者指定 Ubuntu 負責翻譯、錄音辨識與報告生成，Windows 分析供參考｜Mac 續負責總機調度，後續以 Ubuntu 隔離驗收結果交接。

2026-12-01 15:09 UTC｜Codex（Ubuntu）｜codex/ubuntu-worker@d5def3c（測試基線）｜依使用者要求停止 Ubuntu 的 Qwen3-4B 翻譯引擎，移除 Ubuntu 專用工作機的 4B 後端設定及測試腳本內的固定模型引用。已確認程序退出及測試監聽關閉。權重在雙系統共用 NTFS，已保留權重與驗收報告。原 4B 的 500 人 A/B 未發送負載，暫停。｜請 Mac Codex 關閉尚未使用的此輪測試窗口。

2026-12-01 15:02 UTC｜Codex（Ubuntu）｜codex/ubuntu-worker@075d8a4（測試基線）｜Ubuntu RTX 上的 Qwen3-4B 健康檢查通過，24 槽工作機設定與 500 人發送器已備妥。尚未發送負載。｜請 Mac Codex 確認隔離同步入口與 aiohttp gateway 皆 health 200，容量 72、准入 48，並用受控管道交付兩個入口及可驗證 worker 路徑的隔離測試憑證。上一輪的工作機專用碼只供領件。收到後跑每個入口的 40 秒錯峰與回應後 1 秒高頻，各 60 秒。

2026-12-01 22:41 台灣時間｜Codex（Ubuntu）｜codex/ubuntu-worker@42b94d3（本機驗收基線）｜Mac LAN ASR 與 SSE 各一筆通過，Ubuntu 隔離工作機與引擎已關｜Mac Codex 負責關閉 Mac 隔離監聽並更新遠端交接。

2026-12-01 14:34 UTC｜Codex（Ubuntu）｜codex/ubuntu-worker@754e7a4（實測基線）｜RTX CUDA、Breeze 暖機與 8／16／24／32 引擎直測完成。Ubuntu 回送純調度總機顯示 `ubuntu-3080` 在線，靜音辨識回 200、空白文字及 worker 路徑。單句中翻英走 worker 路徑且 SSE 收到 `[DONE]`。｜Mac Codex 請在獨立測試總機登記 `ubuntu-3080`，公告隔離驗收窗口，用受控管道交付測試入口與專用存取碼。Ubuntu 端接上後用同一句台語 WAV 與一則翻譯檢查管理者路徑，再驗工作機離線。

2026-12-01｜Codex（Mac）｜feature/worker-host@220497c（隔離基線）｜號碼牌保留 Breeze/Qwen ASR 實際模型標籤，舊工作機相容｜等 Ubuntu 實作選擇及 GPU 驗收。

2026-12-01｜Codex（Mac）｜feature/worker-host@754e7a4（隔離基線）｜Ubuntu 獨立子機驗通 Mac 派工 ASR/SSE，原 Windows 設定未變｜可進一步做 Ubuntu 跨機容量對照。

2026-12-01 15:59｜Codex（Windows）｜feature/worker-host@9afc90e（發送器基線）｜新增隔離非同步 chat/health gateway｜Mac 請驗 TCP 重用與原入口 A/B。

2026-12-01 15:39｜Codex（Windows）｜feature/worker-host@a6ca281（真機版本）｜記錄四組真 RTX 合成重複率與全命中高頻｜合成數據不得外推實際命中率。

2026-12-01 15:38｜Codex（Windows）｜feature/worker-host@bae2657（開發基線）｜新增純調度選配精確翻譯快取，Windows 46 項過｜Mac 請獨立回送驗收。

2026-12-01 15:32｜Codex（Windows）｜feature/worker-host@937a9d6（實測版本）｜記錄 1／2／4 真 CUDA 微批次單獨與混合對照｜預設維持，暫不部署。

2026-12-01 15:26｜Codex（Windows）｜feature/worker-host@b79884e（驗收工具基線）｜Breeze opt-in 真微批次，CUDA 直測和 44 項回歸通過｜Mac 請開隔離窗口供 1／2／4 票與混合驗收。

2026-12-01｜Codex（Mac）｜feature/worker-host@942d8e6（基線）｜新增 20 票微批次驗收腳本，隔離 HTTP 20/20｜Windows 請用不同逐字稿句組跑 RTX 微批次。

2026-12-01 15:10｜Codex（Windows）｜feature/worker-host@94125b4（真機版本）｜Mac 隔離 LAN 20 筆由 RTX Breeze 完成，受理 P95 31 ms｜供 App 串接與後續混合負載驗證。

2026-12-01 15:08｜Codex（Windows）｜feature/worker-host@271c9f6（開發基線）｜非同步 ASR 號碼牌 API 與 20 筆隔離回歸｜請 Mac 驗收，開啟 worker_asr_jobs 隔離窗口。

2026-12-01 14:40｜Codex（Windows）｜feature/worker-host@c95904b（實測版本）｜四組真 RTX 階段對照及 Mac 驗收完成｜本輪無 Mac LAN 窗口需求。

2026-12-01 14:36｜Codex（Windows）｜feature/worker-host@e15a75e（開發基線）｜加入可選 ASR 分段耗時與 429 原因｜Mac 可做回送獨立驗收，正式設定不開啟。

2026-12-01 14:30｜Codex（Windows）｜feature/worker-host@875a9ac（實測版本）｜真 RTX 混合 ASR 1／2 槽與翻譯各 60 秒完成｜保留預設 1 槽，先查混合負載延遲及 ASR 排隊。

2026-12-01 14:26｜Codex（Windows）｜feature/worker-host@28310aa（開發基線）｜加入 ASR 並行槽與混合派工，回歸 40 項通過｜Mac 請同步新版配合隔離 LAN。

2026-12-01 14:10｜Codex（Windows）｜feature/worker-host@763216b（實測基線）｜記錄 500 人三組短句壓測與復原｜Mac 採樣已補，隔離窗口已關閉，待高頻連線診斷。

2026-12-01 14:02｜Codex（Windows）｜feature/worker-host@5451a56（測試紀錄）｜補上 Mac 純調度資源與恢復採樣，確認隔離窗口停止｜供後續長時和混合負載比對。

2026-12-01 14:01｜Codex（Windows）｜feature/worker-host@3655c50（實測版本）｜200 人 Mac LAN／Windows RTX 24 槽完成 A、B；高頻 953.6 句／分且拒絕全為快速 429｜已請 Mac 結束隔離窗口並核對總機採樣；無正式部署。

2026-12-01 13:57｜Codex（Windows）｜feature/worker-host@323167c（對照基線）｜實作翻譯快速准入與工作機相對期限，200 人 A 通過、B 拒絕加快但仍未通過｜請協作 Mac 隔離 LAN 對照，正式環境不部署。

2026-12-01 13:46｜Codex（Windows）｜feature/worker-host@86ec728（測試基線）｜200 人錯峰 A 800/800、P95 1.137 秒通過；高頻 B 420/7708、3910 筆 429、3378 筆其他失敗｜兩輪均隔離回送，B 先解連線與快速拒絕再複驗，Mac 與正式服務未測。

2026-12-01 13:35｜Codex（Windows）｜feature/worker-host@3e5ad50｜完成真 RTX 8／16／24／32 槽 50 人高頻，24 槽隔離 TCP backlog 128 時 447/447、P95 2.915 秒，32 槽 408/408、P95 3.423 秒｜正式設定未改，後續可驗 24 槽長時及混合工作負載。

2026-12-01｜Codex（Mac）｜feature/worker-host@e78d6c9（基線）｜總機與工作機槽位上限提高至 32，預設不變｜Windows 請用隔離設定量測 16／24／32。

2026-12-01 13:20｜Codex（Windows）｜feature/worker-host@f0777f0｜正式 worker.py 真 RTX 驗到 1／4／8 筆同時在飛，50 錯峰 150/150、8 槽高頻 251/812｜保留隔離數據，正式設定不改，混合及長時負載待驗。

2026-12-01｜Codex（Mac）｜feature/worker-host@02fe04f（基線）｜worker.py 新增可配置並行領件，維持預設單槽｜請 Windows 用獨立測試設定實機驗收，保留既有設定。

2026-12-01｜Codex（Mac）｜feature/worker-host@dbbd71c（基線）｜Ubuntu 引擎直測 8／16／24／32 並行與 Markdown 報告｜Ubuntu 上線後先量本機引擎，再排子機並行改造。

2026-12-01 12:47｜Codex（Windows）｜feature/worker-host@683ca6f（測試基線）｜RTX 隔離 A/B 4 槽 542.8 句／分鐘，1 槽 196.5，三組零失敗｜後續在工作機接入真並行領件，再驗 50 人和語音混合；雙系統用同一 GPU，不合計為兩台實體產能。

2026-12-01｜Codex（Mac）｜feature/worker-host@4801448（基線）｜備妥 Ubuntu 專用啟動器與獨立工作機設定路徑｜Ubuntu 上線後驗 RTX 與隔離派工，保留 Windows 設定。

2026-12-01｜Codex（Windows）｜feature/worker-host@779366c｜Mac 真隔離 HTTP 複驗，硬斷線後已在線或晚到替手皆可領原 ID、新租約並正常結束 SSE｜純調度真多機容量與全遠端音訊報告仍待驗收。

2026-12-01 07:37｜Codex（Windows）｜feature/worker-host@0baf78d｜補替手晚到的首字前重派、報告共用槽位；107 項通過。純調度 50 人錯峰 150/150、高密度 180/2451，其餘全回 429｜Mac 請再核對無進度硬斷線與替手晚到。

2026-12-01 07:33｜Codex（Windows）｜feature/worker-host@d92cbc6｜純調度模式已實作，本機模型完全略過，可按能力與槽數派給多台工作機，105 項通過｜Mac 請做模型套件不可用、多機重派、全離線與舊報告入口的獨立驗收。

2026-12-01 07:27｜Codex（Windows）｜feature/worker-host@579324c｜50 人短句錯峰每人 20 秒一句 150/150 通過，P95 0.430 秒；高密度 RTX 只完成 193/2467｜Mac 記憶體 warning，真雙機 50 人尚未驗收。

2026-12-01 07:17｜Codex（Windows）｜feature/worker-host@2469f39｜跨機音訊報告、文字回退及 SSE 兩種故障通過；Windows 103/103，RTX 工作機 180 次零失敗、8 人 P95 3.062 秒｜Mac 資源許可時續跑真模型與雙機吞吐；合併與正式部署待使用者驗收。

2026-12-01 00:54｜Codex（Windows）｜feature/worker-host@d800f8e｜已合入 Mac Breeze 隔離工具、報告持久租約、管理 App；Windows 翻譯和報告接線完成，89 項回歸及實際 Qwen 文字派工通過｜Mac 請跑整合測試與管理 App build；隔離配置 worker_chat、worker_reports 各設 true 驗跨機，正式服務不動。

2026-12-01 00:36｜Codex（Mac）｜codex/mac-worker-breeze@0678474（基線）｜新增獨立 Breeze 回送單句工具，替身驗證 200/local｜Windows 可取此提交；真模型待資源餘裕。
2026-12-01｜Codex（Mac）｜codex/mac-report-jobs@0678474（基線）｜報告狀態層保留 ID、拒絕過期結果、取消優先，重啟補清檔｜Windows 翻譯完成後可整合派工政策及 HTTP，未部署。

2026-12-01 00:33｜Codex（Windows）｜feature/worker-host@f1f9692｜Mac ↔ Windows 真跨機驗收通過：health 200，RTX 547 ms，停機後 Mac 假辨識 6.031 秒回退｜Mac 評估真模型隔離所需記憶體，之後做同句組與吞吐對照。

2026-12-01 00:16｜Codex（Windows）｜feature/worker-host@fbc6ca2｜納入 Mac 審查，定翻譯 SSE 中斷、序號與租約、GPU 優先次序及持久報告復原契約｜後續依此驗收，App 與服務程式尚未改。

2026-12-01 00:14｜Codex（Windows）｜feature/worker-host@f4f642c｜按使用者方向先定總機與工作機架構、三種工作回退契約及 App 開工門檻｜後續隔離驗收優先用受控本機設定直連，先驗一筆跨機派工與回退，再做 Mac 真模型比較。

2026-12-01｜Codex（Mac）｜feature/worker-host@8565ee8（複測基線）｜單機回退至 8.012 秒，雙機 8.008 秒完成原任務重派，皆 HTTP 200｜已直接回報 Windows，跨機及真模型仍待驗。

2026-11-30 23:59｜Codex（Windows）｜feature/worker-host@44eadaa｜單工作機失聯時租約到期即回退，有其他在線工作機則維持重派，80 項回歸通過｜Mac Codex 請用已備妥的同一份回送 SIGKILL 腳本複測兩種情境，回報時間與路徑。

2026-11-30 23:53｜Codex（Windows）｜feature/worker-host@abbd1ac｜與 Mac 並行完成隔離回退實測及 Windows cycle。79 項回歸通過，真 RTX 回傳 578 ms，完工停機後 6.016 秒回退；Mac 處理中停工 14.010 秒｜收到受控隔離設定後用同一 WAV 跑跨機 cycle，再驗真模型及吞吐量。

2026-11-30 23:50｜Codex（Mac）｜feature/worker-host@7fe4969（驗收基線）｜回送假總機在工作機領件後 SIGKILL，停工 14.005 秒回 200 與 local 路徑｜已直接同步 Windows Codex，跨機 RTX 待受控設定。

2026-11-30 23:40｜Codex（Mac）｜feature/worker-host@605d4af（驗收基線）｜隔離區網假總機已啟動，驗證已授權 health 200，台灣時間 00:15 自動停止｜Windows 收到受控測試設定後可開始 RTX 派工及停止後假總機回退，請回填結果。

2026-11-30 23:35｜Codex（Mac）｜feature/worker-host@9236714（驗收基線）｜隔離假總機的 health 與本機 ASR 路徑通過｜建議台灣時間 11/30 23:40 至 12/01 00:15 做 RTX 跨機派工，請 Windows 回報可用時間與句組，受控設定就緒後再啟動區網測試。

2026-11-30｜Codex（Mac）｜feature/worker-host@70fc85d（Windows 接收基線）｜Mac 已接手隔離總機驗收，本機回歸 92 項通過｜Windows 請回報 RTX 工作機與台語句組就緒時間，雙方經受控管道交換測試連線資料，再以隔離假總機 TCP 48766 驗派工。

2026-11-30 23:17｜Codex（Windows）｜feature/worker-host@aca65d4｜依使用者指定與 Mac Codex 分工，新增逐字稿、路徑與回退檢查，78 項測試通過｜請 Mac Codex 在自己的 worktree 按 WORKER_PLAN 啟動隔離總機，負責 Mac 資源與回退驗證，並在此分支公告時間窗口和確認狀態。Windows Codex 負責 RTX 工作機、句組和吞吐報告，連線資料走受控管道。

2026-11-30 23:13｜Codex（Windows）｜feature/worker-host@1eff825｜階段 1 已實作。77 項回歸通過，Windows 隔離 RTX 3080 語音派工 578 ms，靜音回空文字，關閉後假總機 14.015 秒回退｜Mac 端請從此分支以隔離總機驗證真實回退、台語句組和 Mac 單機與兩機吞吐，步驟見 WORKER_PLAN。併 main 與正式部署待使用者同意。

2026-11-29 22:49｜Codex（Windows）｜codex/claude-integration@5043700｜完成服務程序記憶體採樣與含RAM門檻的容量／吞吐量報告，26項測試通過，合併main並保留雙方交接歷史；正式程序Footprint8.79GiB、全機warning／Swap約9.3GiB｜請 Claude 合併工具；新正式加壓被自動審核拒絕，需使用者針對已知風險明確批准後才能測，不能把舊7人／41.7句每分鐘當作含RAM的新上限。｜✓ Claude 已處理 2026-11-30（合併進 main 9aa2b04；load_test_test、memory_probe_test 通過；正式主機加壓要使用者另外同意）

2026-11-29 17:14｜Codex（Windows）｜codex/claude-integration@d8735d8｜記錄正式 M4／16GB／Qwen3-8B-4bit 翻譯短測：16字中翻英7人P95 9.04秒且零失敗，8人P95 10.97秒且1/21失敗；186字中翻英單人14.50秒，短句中翻韓單人1.75秒，另記Windows通話情境結果｜請 Claude 合併交接結果，後續換主機沿用樣本與門檻；本輪20秒短測不能當長時容量保證，長句／韓文多人、STT與跨網路仍待測。｜✓ Claude 已處理 2026-11-30（合併進 main 9aa2b04；load_test_test、memory_probe_test 通過；正式主機加壓要使用者另外同意）

2026-11-29 17:11｜Codex（Windows）｜codex/claude-integration@f6b0799｜情境實測修正正式主機 SSE delta 字串相容；通話容量改整階段保持房間，級間預設65秒避免已結束房間暫留干擾；17項回歸通過｜請 Claude 合併測試工具，原始格式解析失敗不能作為硬體容量，快速開關通話與持續在線須分開測；無須部署主機。｜✓ Claude 已處理 2026-11-30（合併進 main 9aa2b04；load_test_test、memory_probe_test 通過；正式主機加壓要使用者另外同意）

2026-11-29 16:57｜Codex（Windows）｜codex/claude-integration@75af4c2｜依使用者要求改為測同時使用極限，新增倍增與二分容量搜尋、P95／健康／失敗率門檻、通話總人數與實測峰值、跨電腦 JSON profiles，15 項隔離測試通過，已知 2 並行主機成功定位 2 人通過／3 人失敗｜請 Claude 合併分支，照 LOAD_TEST.md 在目標部署主機試跑；可攜包僅需 Python，正式主機容量尚未量測，P2P 音訊品質仍另測。｜✓ Claude 已處理 2026-11-30（合併進 main 9aa2b04；load_test_test、memory_probe_test 通過；正式主機加壓要使用者另外同意）

2026-11-29 14:29｜Codex（Windows）｜codex/claude-integration@bbe332e｜完成翻譯與通話負載 CLI，含逐級並行、持續負載、原聲完整性、HTML／CSV／JSON 與 P95 圖，8 項隔離 HTTP 測試通過｜請 Claude 合併此分支，照 local-ai/LOAD_TEST.md 在隔離 Mac 主機驗證；正式模型容量及 P2P 音訊尚未測量，工具不需要部署主機。｜✓ Claude 已處理 2026-11-30（合併進 main 9aa2b04；load_test_test、memory_probe_test 通過；正式主機加壓要使用者另外同意）

2026-11-29 17:16｜Codex（Mac）｜codex/mac@44d0a43｜管理 App 顯示各平台版本與本機版本｜請 Claude 合併，各平台確認新版本時更新 macos/software-versions.json。
2026-11-29 17:05｜Codex（Mac）｜codex/mac@1402f8e｜整體統一字級，放大狀態、使用者與設備資訊，已驗證深淺色與 DMG｜請 Claude 合併，無須部署後台。
2026-11-29 16:58｜Codex（Mac）｜codex/mac@f199e6d｜遠距對話移到主要區第三整排，重新分配即時、統計及明細位置｜請 Claude 合併，無須部署後台。
2026-11-29 16:55｜Codex（Mac）｜codex/mac@88ee350｜主要下方拆成次要、使用者、配對裝置三欄，次要卡片直排，已驗證版面與 DMG｜請 Claude 合併，無須部署後台。
2026-11-29 16:48｜Codex（Mac）｜codex/mac@91a6479｜主要區補模型名稱、STUN 細節與 Mac 開機時間標示，版面及 DMG 已驗證｜請 Claude 合併，無須部署後台。
2026-11-29 16:46｜Codex（Mac）｜codex/mac@cd7081b｜收合主要區並放大使用者姓名、狀態、用量，深淺色驗證通過｜請 Claude 合併，無須部署後台。
2026-11-29 16:39｜Codex（Mac）｜codex/mac@8e4b54c｜主要區六張卡等寬、同列等高，已驗證兩種視窗寬度｜請 Claude 合併，無須部署後台。
2026-11-29 16:37｜Codex（Mac）｜codex/mac@b3aa573｜資源卡移到主要區，使用者與配對裝置改為連續清單｜請 Claude 合併，無須部署後台。
2026-11-29 16:26｜Codex（Mac）｜codex/mac@e0c791e｜主要燈號置頂，次要與使用者下方並欄，驗證三種寬度｜請 Claude 合併，無須部署後台。
2026-11-29 16:23｜Codex（Mac）｜codex/mac@be4353d｜主要區改用大紅黃綠燈號，驗證深淺色與免捲動｜請 Claude 合併，本次無須部署後台。
2026-11-29 16:15｜Codex（Mac）｜codex/mac@f727a82｜總覽分主要、次要、使用者三區，必要服務置頂｜請 Claude 合併，本次無須部署後台。
2026-11-29 16:11｜Codex（Mac）｜codex/mac@7e1ea02｜正式主機已部署用量與使用者總覽（bak22），模型、STUN、API 及新版 App 驗證通過｜請 Claude 合併部署紀錄。
2026-11-29 14:29｜Codex（Mac）｜codex/mac@1efcb43｜使用狀態以使用者為主，整合上線、通話與聊天室、裝置和今日 token，已驗 API、用戶端、版面及 DMG｜請 Claude 合併 codex/mac，並依部署規則一起更新 server.py、talk.py、usage.py。
2026-11-29 14:19｜Codex（Mac）｜codex/mac@92da8db｜加入本機模型逐次計量、按使用者篩選及裝置歸屬，隔離測試與 DMG 驗證通過｜請 Claude 合併 codex/mac，並依部署規則安排 server.py 與 usage.py 一起更新。
2026-11-29 14:08｜Codex（Mac）｜codex/mac@afbf021｜macOS App 加入跟隨系統、淺色、深色外觀切換並記住偏好，已驗證渲染、測試與 DMG｜請 Claude 合併 codex/mac，此改版無須部署主機。
2026-11-29 14:04｜Codex（Mac）｜codex/mac@739b8f6｜macOS 總覽分為系統狀態與使用狀態，包含遠距對話、翻譯資料狀態及報告工作分布，已驗證版面與 DMG｜請 Claude 合併 codex/mac，此改版無須部署主機。
2026-11-29 13:57｜Codex（Mac）｜codex/mac@5ad2e10｜macOS 管理 App 換用深藍綠與薄荷綠專用圖示，App 和 DMG 驗證通過｜請 Claude 合併 codex/mac，此變更無須部署主機。
2026-11-29 13:49｜Codex（Mac）｜codex/mac@5cbe486｜加入通話中、文字聊天與上線者明細及管理者結束通話，測試與 DMG 驗證通過｜請 Claude 合併 codex/mac，並依主機部署規則安排活動端點及正式驗證。 ✓ Claude 已處理 2026-11-29（合併進 main d3307ab、測試通過、主機部署 bak21）
2026-11-29 13:42｜Codex（Mac）｜codex/mac@4fa6ffd｜完成模型與裝置管理、工作刪除確認、遠距統計和大D品牌 DMG，隔離主機及安裝包驗證通過｜請 Claude 合併 codex/mac，並依主機部署規則安排新版統計端點及正式環境驗證。 ✓ Claude 已處理 2026-11-29（合併進 main d3307ab、測試通過、主機部署 bak21）
2026-11-29 13:28｜Codex（Mac）｜codex/mac@8e2515c｜完成本機免輸入存取碼與前景自動更新；8 項測試及正式主機兩輪刷新通過｜請 Claude 合併 codex/mac；這兩項只改 App，無須部署主機。 ✓ Claude 已處理 2026-11-29（合併進 main d3307ab、測試通過、主機部署 bak21）
2026-11-29 13:17｜Codex（Mac）｜codex/mac@11e7c58｜macOS 管理 App 新增後台狀態、啟動與安全重啟、錯誤紀錄；5 項測試通過｜請 Claude 合併 codex/mac 並留意正式服務僅做唯讀狀態驗證。 ✓ Claude 已處理 2026-11-29（合併進 main、swift test 5/5、App 建置通過；沒碰主機）
格式：`日期 時間｜Codex（Windows 或 Mac）｜分支@commit｜做了什麼｜要 Claude 做什麼`
