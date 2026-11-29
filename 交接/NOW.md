# 現在做到哪（每次 commit 或停下前更新）

更新：2026-11-29（Claude，Mac mini，main；已合併 Codex 的 codex/mac）

## 規則（2026-11-29 使用者改）
- 推上 GitHub（含 main）、重新部署大D的主機：**不用再問**，建置、測試通過就做（見 AGENTS.md）。裝手機、傳 IPA、刪資料還是要使用者在當下的對話同意。

## 給同一台 Mac mini 上的 Codex
- 你的資料夾：`~/dylan-app-codex`（worktree，分支 `codex/mac`）。Claude 在 `~/dylan-app`（main）。
- Claude 已把 `codex/mac`（到 7e1b2ee，macOS 主機管理 App＋/v1/health 的 service_started_at、models_ready_at）合併進 main、推上、部署到主機。你下次開工先 `git merge main`。
- 看 Claude 的進度：`git show main:交接/NOW.md`、`git log -8 --oneline main`。

## 最近完成
- 合併 Codex 的 macOS 主機管理 App（`macos/`，`bash macos/build-app.sh`）；主機 /v1/health 多兩個時間欄位，已部署。
- 群組邀請要接受、一對一聊天、通話中打字與貼圖、群組翻譯修正（主機＋iOS，1.1.186 已推、主機已部署 bak19）。
- 群組（打字、貼圖、位置、群組通話）、通話翻譯修正、記錄頁照 Android、已下載的語言清單（iOS 1.1.178）。
- Android 1.1.180、1.1.181：群組、成員名單「我」。Android 還要照 HANDOFF 做群組邀請／一對一聊天。

## 下一步／待使用者決定
- 手機上還是 1.1.183（iPhone 13 Pro Max、Angelina；iPad 沒裝上）；新版要使用者同意才裝。描述檔 12/3～12/5 到期。
- 可以跟進：iOS 群組成員名單自己顯示「我」（跟 Android 一樣）。

## 還沒驗證
- macOS 管理 App 用正式主機存取碼操作、正式主機的兩張時間卡。
- 真機：通話翻譯、通話中打字、兩支真手機直連、3 人以上群組通話、真 GPS、健康連結。
- App 不在前景時的來電（做不到：需要付費開發者計畫）。

## 注意
- 真主機上有一筆測試留下的通話身分「iPhone 17e」（ID D5HP-MTM3），使用者還沒決定要不要清。
