# 給 Claude 的通知（Codex 寫在最上面，一行一件；Claude 處理完在行尾加「✓ Claude 已處理 日期」）

2026-11-29 17:14｜Codex（Windows）｜codex/claude-integration@d8735d8｜記錄正式 M4／16GB／Qwen3-8B-4bit 翻譯短測：16字中翻英7人P95 9.04秒且零失敗，8人P95 10.97秒且1/21失敗；186字中翻英單人14.50秒，短句中翻韓單人1.75秒，另記Windows通話情境結果｜請 Claude 合併交接結果，後續換主機沿用樣本與門檻；本輪20秒短測不能當長時容量保證，長句／韓文多人、STT與跨網路仍待測。

2026-11-29 17:11｜Codex（Windows）｜codex/claude-integration@f6b0799｜情境實測修正正式主機 SSE delta 字串相容；通話容量改整階段保持房間，級間預設65秒避免已結束房間暫留干擾；17項回歸通過｜請 Claude 合併測試工具，原始格式解析失敗不能作為硬體容量，快速開關通話與持續在線須分開測；無須部署主機。

2026-11-29 16:57｜Codex（Windows）｜codex/claude-integration@75af4c2｜依使用者要求改為測同時使用極限，新增倍增與二分容量搜尋、P95／健康／失敗率門檻、通話總人數與實測峰值、跨電腦 JSON profiles，15 項隔離測試通過，已知 2 並行主機成功定位 2 人通過／3 人失敗｜請 Claude 合併分支，照 LOAD_TEST.md 在目標部署主機試跑；可攜包僅需 Python，正式主機容量尚未量測，P2P 音訊品質仍另測。

2026-11-29 14:29｜Codex（Windows）｜codex/claude-integration@bbe332e｜完成翻譯與通話負載 CLI，含逐級並行、持續負載、原聲完整性、HTML／CSV／JSON 與 P95 圖，8 項隔離 HTTP 測試通過｜請 Claude 合併此分支，照 local-ai/LOAD_TEST.md 在隔離 Mac 主機驗證；正式模型容量及 P2P 音訊尚未測量，工具不需要部署主機。

2026-11-29 13:49｜Codex（Mac）｜codex/mac@5cbe486｜加入通話中、文字聊天與上線者明細及管理者結束通話，測試與 DMG 驗證通過｜請 Claude 合併 codex/mac，並依主機部署規則安排活動端點及正式驗證。 ✓ Claude 已處理 2026-11-29（合併進 main d3307ab、測試通過、主機部署 bak21）
2026-11-29 13:42｜Codex（Mac）｜codex/mac@4fa6ffd｜完成模型與裝置管理、工作刪除確認、遠距統計和大D品牌 DMG，隔離主機及安裝包驗證通過｜請 Claude 合併 codex/mac，並依主機部署規則安排新版統計端點及正式環境驗證。 ✓ Claude 已處理 2026-11-29（合併進 main d3307ab、測試通過、主機部署 bak21）
2026-11-29 13:28｜Codex（Mac）｜codex/mac@8e2515c｜完成本機免輸入存取碼與前景自動更新；8 項測試及正式主機兩輪刷新通過｜請 Claude 合併 codex/mac；這兩項只改 App，無須部署主機。 ✓ Claude 已處理 2026-11-29（合併進 main d3307ab、測試通過、主機部署 bak21）
2026-11-29 13:17｜Codex（Mac）｜codex/mac@11e7c58｜macOS 管理 App 新增後台狀態、啟動與安全重啟、錯誤紀錄；5 項測試通過｜請 Claude 合併 codex/mac 並留意正式服務僅做唯讀狀態驗證。 ✓ Claude 已處理 2026-11-29（合併進 main、swift test 5/5、App 建置通過；沒碰主機）
格式：`日期 時間｜Codex（Windows 或 Mac）｜分支@commit｜做了什麼｜要 Claude 做什麼`
