# 現在做到哪（每次 commit 或停下前更新）

## Windows Codex 負載測試工具（2026-11-29）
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

## 最近完成
- iOS（Claude，Mac，2026-11-29）：群組成員名單（點聊天室副標題或 ⋯ →「成員」）、建立者移出／收回邀請、remove 系統訊息、被移出時群組、聊天室和表單自動關掉、分享 ID 新文字。模擬器＋假主機驗過非建立者名單、被移出流程；**建立者按「移出／收回邀請」的畫面還沒在模擬器實際點過**（API 與 Android 一樣，主機測試通過）。主機已部署 bak21（含 remove、Codex 的 stats／activity）。還沒裝到手機。
- Android＋主機（Claude Android session）：群組成員名單、建立者移出成員／收回邀請（`/v1/talk/groups/<gid>/remove`，talk_test 22 項）。**主機要在 Mac 上重新部署才有 remove；iOS 要照 HANDOFF 最後一節做。** Android 模擬器驗過、已推；1.1.207 已裝 Fold5（使用者同意），已傳訊息請 iOS session 部署主機、做 iOS 成員名單。
- macOS 第一階段完成：launchd 狀態、啟動／重新啟動保護、錯誤紀錄。Swift 隔離測試 5 項通過，App 已建置、簽署並啟動。正式服務僅唯讀查狀態，未實際重啟。下一項是免重複輸入存取碼。
- macOS「遠距對話」加入通話中、文字聊天室、上線者明細，管理者可確認後結束通話。已驗證權限、活動過期、群組訊息保留、Swift 用戶端及 930 × 580 pt 版面。已重包 DMG。正式主機尚待部署這兩個新端點。
- macOS 第 4～6 項已完成：模型切換、裝置權限／停用、工作刪除確認、管理者遠距對話統計、大D品牌圖示與 DMG。隔離假主機、Swift 端對端與 930 × 580 pt 版面驗證通過，DMG 已掛載檢查。正式主機未做管理變更或部署，統計需部署新版後台。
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
- App 不在前景時的來電（做不到：需要付費開發者計畫）。

## 注意
- 真主機上有一筆測試留下的通話身分「iPhone 17e」（ID D5HP-MTM3），使用者還沒決定要不要清。
