# 聲線內測 0.2.0（2）暫停交接

2026-12-11，使用者指示「先告一段落，交接」。本輪停止新增開發與測試。
**三台裝置內測版尚未完成交付，不可當成可發布版本。**

## 接手位置

- Windows MSI：`D:\AI_RUN\voiceAI\.worktrees\own-voice-offline`，分支 `codex/own-voice-offline`。
  相同 checkpoint 也推 `codex/claude-integration`。開始前先 git status、讀 NOW，確認無他人寫入。
- Mac：`origin/codex/own-voice-ios@fde8058`，先前內測殼 `77e51d2`，ONNX 匯出 `26901f4`。
  原工作樹 `/private/tmp/dylan-own-voice-handoff`，Mac 已保存推送並停止。
- Windows 尚未合併 Mac 分支。Mac 的 `OPENVOICE_MOBILE.md`、`ios/VoiceBeta/`、匯出工具在該分支。
  之後選擇合併時保留兩邊 NOW／NOTICE，不要覆蓋未存改動。
- 正式大D的版號仍為 1.1.445；這是獨立測試工具，不上傳 Play／TestFlight、不打正式發版標籤。

## 三台裝置狀態

| 裝置 | 已有什麼 | 尚未做 |
| --- | --- | --- |
| Fold5 | 第一輪隔離 Qwen 原型在真機三語離線成功；0.2.0 APK 已在 MSI 建好 | 沒有安裝 0.2.0，沒有本人錄音／聲線新 UI 真機驗收 |
| iPad | iOS 16 arm64 未簽章 0.2.0 殼在 Mac 編譯成功 | 本機本人聲線未接，未執行驗證、未簽章、未裝機 |
| iPhone 13 Pro | 同一份 iPhone／iPad 通用內測殼來源 | 同上，沒有此機型的實測結果 |

**實機安裝或產生／傳 IPA，必須由執行者在當下聊天取得打字同意。** 前次 Fold5 的「同意」
只用於當時第一輪裝機；不能拿來安裝 0.2.0，也不能轉交給 Mac。

## Windows 成品與已驗證項目

封存於 MSI 忽略目錄：

`build/own-voice/handoff-0.2.0-20261211/android/`

- `VoiceBeta-0.2.0-2.apk`：10,696,702 bytes。
- SHA-256：`ac159a6a05a5ac52828bd6fabcd83a58de18d31df9ce64b1ec1bbb238789069f`。
- 同目錄有 `apk-sha256.json`、`beta.properties`、`models.json`、`build.log`。
- 模型與參考測資仍在 `build/own-voice/models/`、`synthetic.wav`、`synthetic.bin`。
  封存不是完整離線安裝包，尚未把兩模型和測資複製進候選資料夾。
- `:voice-engine:assembleDebug` 通過。模擬器讀回 versionName=0.2.0、versionCode=2。
- 真實內測畫面按「產生音檔」，飛航＋Wi-Fi 關成功走 UI→自有 Android TTS→本機 WAV；
  畫面顯示 Audio is ready to play，log 為中文整句、streaming=false，生成耗時約39.8秒。
  這是一次功能驗證，不是新的正式效能數據。
- UI 紀錄 `build/own-voice/beta-ui.xml`、`beta-ui-result.xml`；沒有錄真人測資。
- 已停止模擬器原型、飛航恢復0、Wi-Fi恢復1。沒有動 Fold5 的新版安裝或預設 TTS。

目前程式已寫入，但**尚未完成執行驗證**：

- 中英韓切換、自訂文字、最近結果試聽／停止／另存檔案的完整操作矩陣。
- 麥克風授權、3–15秒 PCM 錄音、本人授權確認、抽取與原子啟用 `own.bin`。
- `dylan.own.zh/en/ko` 音色列舉與本人聲線的三語路由。
- 重新製作聲線、歷史版本保留，以及刪參考錄音／本人聲線／系統音色的確認流程。
- `VoiceNativeRuntime` 新共用模型鎖、UI取消／Activity生命週期及連續使用後記憶體。
- 英韓字串完整性掃描；畫面仍可見「已就緒」等未翻譯狀態字。

不可因為編譯通過就說上述功能已驗收，也不要把這份 WIP APK交作正式版。

## Android 檔案重點

- `voice-engine/beta.properties`：獨立工具共同候選版號0.2.0／2。
- `BetaActivity.kt`：可操作內測畫面，整句為預設、無串流 UI；可切既有系統離線音色。
- `VoiceRecording.kt`：24kHz單聲道16-bit WAV，最短3秒、最長15秒；僅點按才申請麥克風。
- `VoiceNativeRuntime.kt`：同程序模型共用，錄音聲線抽取與TTS以同一鎖序列化，仍待壓力／生命週期驗證。
- `OfflineVoiceService.kt`：區分 synthetic／own 音色；一般呼叫維持整句。
- `VoiceDataActivity.kt`：任一已裝聲線可回報語音資料就緒。
- 最新 APK只有 RECORD_AUDIO 權限，manifest 沒有 INTERNET；沒有 S1 上傳或 Mac 線上合成。
- 最近已完整驗過的效能研究來源仍是 `331b715`；Fold5第一輪結果在 `b33c3d7`。

## Mac 交接現況

- 未簽章 `VoiceBeta.app` 在 `/tmp/dylan-ios-voice-beta/VoiceBeta.app`，以
  `bash ios/VoiceBeta/build-unsigned.sh <output>` 可重建。只有系統語音試聽、CAF產生與分享、停止程式。
  沒有模擬器或實機執行驗證。`/tmp` 可能消失，來源已推Git，不以暫存成品為唯一備份。
- Qwen 同源 C++ 已編成 iOS16 CPU arm64 CLI，尚未在手機執行；build/link不等於本人聲線可用。
- `NativeVoice.swift` 為**未納入建置、未編譯**草稿。先修正 `qwen3_tts_load_models_with_name`
  成功值判斷（C API 的1為成功），再接 bridging header／靜態庫、模型和聲線匯入、錄音授權、停止等。
- iOS腳本目前把版號寫死；接手改為讀 `voice-engine/beta.properties`，畫面和字串再與Windows基線對齊。
- OpenVoice V2 已匯出 converter/ref_encoder ONNX，合計131,313,299 bytes，在Mac ORT與PyTorch
  比過兩種長度；**沒有 Android／iOS本機runtime測試**，權重與特徵仍留Mac Git之外。
- Qwen 個人聲線是1024個float32＝4096 bytes；OpenVoice是256個float32＝1024 bytes。
  二者不相容，不可改檔名互用；Mac不到0.5秒數據只計已備底音後的轉換，不是手機端到端速度。

## 恢復工作的順序

1. 確認兩台協作者都已停、git status乾淨，讀 NOW與本檔；固定來源commit，勿重開舊並行session覆寫。
2. Windows先補完0.2.0操作驗證，使用既有合成參考，不錄未授權真人測資；修正問題後更新候選build號與雜湊。
3. Mac接上本機推論；先跑模擬器/可執行環境，再核對iOS16與iPad/13Pro最低相容，不能只交系統語音殼。
4. 確認兩邊同功能版，再準備完整側載包、模型清單、占用及回退說明。各端當下取得裝機同意後才裝三機。
5. 逐機驗三語新句、本人錄音、音色切換、停止、刪除、飛航、RAM與設定還原。只有全項完成才考慮商店內測。

目前沒有任何 Play／TestFlight 上傳、IPA生成、S1部署或線上合成；好友分享與Mac手動轉檔整合仍待做。
