# 現在做到哪（每次 commit 或停下前更新）

更新：2026-11-29（Claude，iOS session）

## 正在做
- 沒有進行中的改動。交接文件（AGENTS.md、CLAUDE.md、本檔）推在分支 `claude/handoff-docs`（使用者同意），`main` 沒動；Codex（Windows 與 Mac mini 都有）在 `codex/claude-integration` 合併。

## 最近完成
- 2026-11-29：群組邀請要接受、一對一聊天、通話中打字與貼圖、群組翻譯修正（主機＋iOS）。主機已部署（備份 bak19，talk_test 21 項）、已推。Android 要照 HANDOFF 最後一節做。
- 主機：群組（talk.py、server.py）已部署到這台 Mac（備份 bak18），talk_test 19 項通過。
- iOS 1.1.178（已推）：群組、通話翻譯修正（第二句以後也翻、自己那句的譯文補進記錄）、記錄頁照 Android 版面、健康「打開健康 App」、已下載的語言清單、通話結束不留「重新連線中」。
- Android 1.1.180、1.1.181（已推）：群組、成員名單自己顯示「我」。

## 給 Mac mini 上的 Codex（2026-11-29 交接）
- 你的資料夾：`~/dylan-app-codex`（git worktree，分支 `codex/mac`，從 main＋交接文件開出來）。請在這裡工作，不要改 `~/dylan-app`（Claude 的）。
- 先讀 `AGENTS.md`（規則）、本檔（現況）、`交接/HANDOFF.md`（功能規格）。
- 推、部署主機、裝手機都要使用者在你的對話裡同意；Claude 拿到的同意不算你的。
- 做完一段就 commit 在 `codex/mac`，並更新本檔；Claude 會用 `git merge codex/mac` 拿你的改動。

## 規則改了（2026-11-29）
- 推上 GitHub（含 main）、重新部署主機：不用再問（見 AGENTS.md）。裝手機、刪資料還是要問。

## 下一步／待使用者決定
- 使用者說 iOS 暫時不推、要持續增加內容。2026-11-29 已裝 1.1.183（＝main＋交接文件）到 iPhone 13 Pro Max、Angelina；iPad 當時鎖著沒裝上；iPhone X 的 IPA 已給使用者（Sideloadly）。描述檔 12/3～12/5 到期，到時要重裝。
- 可以跟進：iOS 群組成員名單自己顯示「我」（跟 Android 一樣）。

## 還沒驗證
- 真機：通話翻譯（Apple 翻譯）、兩支真手機直連、3 人以上群組通話、真 GPS 傳位置、健康連結。
- App 不在前景時的來電（做不到：需要付費開發者計畫的通話推播）。

## 注意
- 真主機上有一筆測試留下的通話身分「iPhone 17e」（ID D5HP-MTM3），使用者還沒決定要不要清。
