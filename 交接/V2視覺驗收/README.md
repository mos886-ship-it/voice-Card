# V2 Android 模擬版逐頁對照

2026-12-13，Windows MSI，隔離工作樹 f94b/voiceAI。以使用者提供的新版「藍鵲大D-Codex交接包.zip」內 預覽頁/index.html 為唯一視覺基準，SHA-256 見 V2VisualTest。App 使用原生 Compose。HTML 只在 androidTest 的隔離 WebView 讀取，外部字型與網路被攔截。截圖對照只取手機內容，不重繪網站外框與作業系統狀態列。比較時停用原稿動畫，把系統安全邊距留給手機處理。左原稿、右原生，同一台 API 37 手機模擬器，376 × 640 dp，繁中。

## 01 今天

[首屏](today.png) · [內容底部](today-end.png) · [中央扇形](today-fan.png)

- 版面與間距。修正問候卡與回診卡少折一行、摘要卡上移、底欄安全邊距差異、扇形下緣和關閉鈕裁切。最終逐張核對標題、卡片、底欄、按鈕與行數。原生文字光柵化、筆畫、陰影和邊框取整仍有細微差異，不主張像素完全相等。
- 顏色。paper #F6EFDC，navy #141C2D，frameGold #C79A1E，frameRed #CE5B64，frameAzure #4E94B5，frameGreen #4E9A76，line #C4B48C。卡片圓角 18，摘要 14。
- 圖示。原始 C1 PNG、dad-contacts、records、center、food、mine、bulletin-board、say、photo、recording-report、translate SVG。保留原稿本身的文字符號。
- 文案。繁中使用原稿的回診、餐次、群組與徽章範例。這些是本機展示用情境，尚未全面連動帳號資料。四個扇形動作有路由測試，尚未逐一驗收到舊功能完成。
- 其他尺寸、英韓排版、動態字級與實際資料狀態另驗。先前功能試作的其他分頁未經本流程不能視為已驗收。

## 重跑

以 -PdylanSimulationBuild=true 建置 app:assembleDebug 和 app:assembleDebugAndroidTest，僅在指定 Android 模擬器安裝兩個測試成品。用 PowerShell 7 執行下列命令，核對預覽壓縮檔與 HTML 雜湊後才會擷取畫面。輸出同寬圖，需目視核對，測試完成本身不代表視覺一致。

```powershell
./tools/v2_compare.ps1 -Serial emulator-5554 -Archive "$env:USERPROFILE\Downloads\藍鵲大D-Codex交接包.zip" -Screen today
```
