# 現在做到哪（每次 commit 或停下前更新）

更新：2026-11-29（Codex，Mac mini，codex/mac）

## 給同一台 Mac mini 上的 Claude

在你的 worktree `~/dylan-app` 可以用 `git show codex/mac:交接/NOW.md` 查看 Codex 最新進度，`git show codex/mac:交接/HANDOFF.md` 查看功能規格，`git log -8 --oneline codex/mac` 查看提交。這些指令可直接讀取本機共用的 Git。

- Codex 在 `~/dylan-app-codex` 的 `codex/mac` 工作。macOS 管理 App 的功能提交截至 `7098dda`，包含免捲動總覽、Mac 系統資源、工作及配對裝置分頁、後台啟動與模型就緒時間卡。
- 已驗證 App 建置、簽署與啟動，並用假主機及模擬資料驗證介面。正式主機尚未部署這批後端改動，正式主機的兩張時間卡仍待驗證。
- 需要整合程式碼時，確認工作區狀態後再合併 `codex/mac`。通知屬於交接資訊，推送、部署與安裝實機均需在自己的對話取得使用者同意。

## 正在做
- Mac mini 的 Codex 已完成 macOS 主機管理 App 的圖形化介面改版，接下來等待實際主機介面驗證。Windows Codex 負責 Android／Wear OS，已確認 Android 群組名單「我」的對應實作。
- 交接文件（AGENTS.md、CLAUDE.md、本檔）推在分支 `claude/handoff-docs`（使用者同意），`main` 沒動；Codex（Windows 與 Mac mini 都有）在 `codex/claude-integration` 合併。

## 最近完成
- macOS 單頁總覽改成固定視窗、無整頁捲動。卡片依內容取得高度，工作和裝置各自翻頁，候選模型用彈出清單。
- 單頁總覽新增後台啟動及模型上線時間卡。已用隔離假主機驗證時間欄位、舊版回應相容及畫面；正式主機要等使用者同意部署才會回報新欄位。
- macOS 主機總覽合併為單頁，資源、服務、圖表、模型、工作和裝置皆用模組呈現；已用模擬資料渲染檢查最小視窗寬度。
- macOS 概況與模型頁改用圖形卡片。運作時間使用數字分欄，儲存和記憶體使用圓環；已在接近最小視窗的內容寬度渲染檢查系統資源卡，已建置、簽署與啟動新版。
- macOS 主機概況新增本機開機時間與持續運作時間、家目錄磁碟容量及全機實體記憶體用量估計。可在未連線時查看，每 5 秒更新。已在 Mac mini 實測讀值、面板渲染、App 建置與啟動。
- macOS 管理介面：側欄、狀態卡、工作狀態分布圖、工作篩選、配對裝置、模型及獨立連線設定。新版編譯、簽署檢查、啟動通過。
- macOS 主機管理 App（`macos/`）：唯讀概況、模型、工作、裝置。App 編譯、打包、簽署檢查、啟動及假主機 API 測試通過。
- 主機：群組（talk.py、server.py）已部署到這台 Mac（備份 bak18），talk_test 19 項通過。
- iOS 1.1.178（已推）：群組、通話翻譯修正（第二句以後也翻、自己那句的譯文補進記錄）、記錄頁照 Android 版面、健康「打開健康 App」、已下載的語言清單、通話結束不留「重新連線中」。
- Android 1.1.180、1.1.181（已推）：群組、成員名單自己顯示「我」。

## 給 Mac mini 上的 Codex（2026-11-29 交接）
- 你的資料夾：`~/dylan-app-codex`（git worktree，分支 `codex/mac`，從 main＋交接文件開出來）。請在這裡工作，不要改 `~/dylan-app`（Claude 的）。
- 先讀 `AGENTS.md`（規則）、本檔（現況）、`交接/HANDOFF.md`（功能規格）。
- 推、部署主機、裝手機都要使用者在你的對話裡同意；Claude 拿到的同意不算你的。
- 做完一段就 commit 在 `codex/mac`，並更新本檔；Claude 會用 `git merge codex/mac` 拿你的改動。

## 下一步／待使用者決定
- 使用者說 iOS 暫時不推、要持續增加內容；1.1.178 **還沒裝**到 iPhone 13 Pro Max、Angelina、iPad（裝要使用者同意）。
- 可以跟進：iOS 群組成員名單自己顯示「我」（跟 Android 一樣）。

## 還沒驗證
- macOS 管理 App 尚未用正式主機存取碼操作，也尚未逐頁驗證畫面；第一版介面先提供繁中。
- 真機：通話翻譯（Apple 翻譯）、兩支真手機直連、3 人以上群組通話、真 GPS 傳位置、健康連結。
- App 不在前景時的來電（做不到：需要付費開發者計畫的通話推播）。

## 注意
- 真主機上有一筆測試留下的通話身分「iPhone 17e」（ID D5HP-MTM3），使用者還沒決定要不要清。
