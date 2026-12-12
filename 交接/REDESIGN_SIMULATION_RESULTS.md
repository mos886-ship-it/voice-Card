# Android 大改版：本輪實作與模擬驗證

本文件為前批基線；後續多方GPS共同地圖與四種時長已追加，最新365項測試及界線見 [LIVE_LOCATION_MAP.md](LIVE_LOCATION_MAP.md)。該規格取代本文件歷史15分鐘／背景停止的描述。其餘帳號／貼圖與端到端未完成項不變。

Windows MSI，`D:\AI_RUN\voiceAI\.worktrees\sticker-plan`，分支 `codex/redesign-simulation`，同步推 `codex/claude-integration`。iOS不寫新版，Mac只整理建議書；沒有操作實機、對外發包、部署正式主機、上傳商店或刪使用者正式資料。聲線仍暫停。

## 已實作與結果

| 工作 | 已做 | 結果與界線 |
| --- | --- | --- |
| 照片時間／地點 | 縮圖前保留本機EXIF側錄；相簿缺資料明示，不填現在位置；8種旋轉／鏡射 | 合成EXIF、GPS、無效日期、attach與8種方向通過；不回填舊照片 |
| 使用者頁／貼圖草稿 | 設定→使用者→我的貼圖；多圖／AI ZIP、512PNG與128縮圖、淺深預覽、改名／標籤／排序與封面、匯出再匯入、確認刪包、三語AI指令 | 草稿持久化、格式與路徑拒絕、原子建立、編輯／匯出回讀、三語入口通過；沒有啟用／圖片貼圖聊天 |
| 匯入預算 | 來源10MiB／4096px、ZIP40MiB／展開80MiB、32張／64ZIP項目、逐張解碼 | ZIP越界／碰撞／未列檔案、超解壓單檔、過多項目及APNG拒絕通過 |
| 群組屬性 | 點群組標題或更多→群組屬性，區分本機置頂／靜音與共享名稱／成員 | 保留既有服務權限：成員可改名／邀請，只有建立者可移出／收回；共享角色邏輯測試通過。屬性畫面已建置，尚未獨立拍完整操作截圖 |
| 群組邀請通知 | 主機對尚未加入的受邀者發獨立 `group_invite`；Android驗身分與序號去重，點通知到聊天邀請並定位目標；前景顯示邀請提醒，不自動接受 | 假推播callback、通知生成／去重／錯帳號拒絕與主機目標測試通過；沒有真的送FCM/APNs或驗鎖屏／殺程序送達 |
| 位置分享 | 輸入座標／可選當下位置→預覽→確認；手動座標不需定位權限，取消可離開；接既有傳送佇列 | 非有限／越界／不完整座標拒絕，UI確認前不送、確認後選定座標通過；未做地圖點選UI或雙客戶端完整傳輸驗收。原15分鐘／背景停止規則沿用 |
| 帳號／多機契約 | 純記憶體 `AccountSandbox`，以合成已驗證session測裝置綁定、state、一次性兌換、撤銷、復原、明確接受好友與舊身分認領 | 6項通過；不帶私有主機設定；不是真實註冊、Passkey或資料遷移，沒有接到App／server.py |
| 貼圖發布／權限契約 | 純記憶體 `StickerSandbox`：完整後發布、重試、owner、不可換版圖、訊息範圍下載、停用／收回及撤銷裝置 | 4項通過；合成位元組只驗hash／授權，真圖片解碼由Android另驗。不是正式附件服務，未接App或聊天室 |
| 既有回歸 | 共用聊天／字幕切句／佇列與本機主機、jobs、STUN、管理HTTP、直連封包、gateway、推播簽章／請求替身 | 下列數字全部通過；不代表真翻譯準確度、硬體影音或網際網路傳輸已驗 |

## 最終測試

- `:talkcore:jvmTest`：69項通過。
- `:app:testDebugUnitTest`：153項通過，包含新字串en／ko完整性；沒有翻譯表重複key。
- `RedesignSimulationTest`6項＋`FoodMetadataSimulationTest`3項＋`StickerDraftSimulationTest`6項＋`GroupInviteSimulationTest`1項：明確指定 `emulator-5554`，16項通過，0跳過。
- `tools/redesign_simulation_checks.py`：121項通過，0跳過。包含聊天46、帳號契約6、貼圖契約4；其餘為既有回歸。最終使用專案build下隔離venv的aiohttp及電腦既有Git OpenSSL。未修改全域Python或PATH。
- 合計359項通過（含既有回歸，不是359個新功能）。Debug與androidTest APK建置通過，`git diff --check`通過。

早期廣掃曾將ASR／MLX命令列模型實驗當作unittest匯入，並遇到OpenSSL／aiohttp缺件；已用明確套件清單及隔離依賴完成真正的單元／契約回歸。模型實驗與真實主機負載CLI不屬本輪，不執行。API37模擬器冷啟動曾ANR，只有啟動失敗時重試，最終功能案例沒有略過。未宣稱整個API37已完整相容。

## 容量與證據

32張4096×4096純色合成JPEG逐張正規化：起始PSS279,138KiB、抽樣最高293,294KiB（286.4MiB，增量13.8MiB），產物80,624bytes。PSS含App原有占用，且起始前剛產生合成圖；採20ms抽樣，不是嚴格峰值。純色壓縮量不可當一般照片容量，不能外推真機或貼圖伺服器負載。

本機隔離APK：153,831,457bytes，SHA-256 `71628d18338733fbb37fe6e384ccbaf2fc0c6bafa7792cf72abf983d424b4083`，套件 `com.example.wristai.simulation`；只在模擬器使用，不對外發包。

忽略的本機證據：`build/redesign-final-build.log`、`build/redesign-all-instrumentation.log`、`build/redesign-safe-regression.log`、`build/redesign-contract-report.json`、`build/redesign-evidence/`（QR／三語使用者頁／貼圖／位置截圖、PDF逐頁轉圖及記憶體JSON）。前批PDF已逐頁目視確認，最新模擬案例再次產生並驗證。

重跑：先以 `-PdylanSimulationBuild=true` 建置；用明確指定的模擬器安裝及執行上述4個測試類別，不用會自動選所有裝置的connectedAndroidTest。本機回歸執行 `build/redesign-test-venv/Scripts/python.exe tools/redesign_simulation_checks.py`。若缺aiohttp或OpenSSL，runner明列跳過／未跑，不得照抄本輪完整通過數字。

## 尚未完成／後續

1. 正式帳號註冊／Passkey／復原入口、安全儲存、PostgreSQL遷移、普通使用者裝置管理及舊身分認領整合；新增邀請網址發行／接受／失效接續尚未接App。帳號頁目前是誠實的準備中說明，沒有可用登入功能。
2. 圖片貼圖真實上傳／原子發布／額度與資源管理、聊天室圖片參照／下載／回覆／收回、舊版替代及跨客戶端整合；草稿裁切／位置微調、分格圖、增刪單張UI尚未做。不得用sandbox冒充正式服務。
3. 系統相簿選取完整互動、LINE收件端、群組通知點擊與前景提醒完整操作、位置地圖選點及雙假客戶端傳輸、更多小尺寸／橫向介面與中斷恢復案例仍待補；現有單元／元件測試不是整條端到端驗收。
4. 真機、正式推播、硬體翻譯／語音／鏡頭／GPS／藍牙／影音／耗電，均依使用者要求排除。iOS新版及聲線暫停，Mac只做建議書；Android等使用者確認才發包，版本未升號，不上傳商店。

本文件供檢視目前基線及Mac建議書使用，不代表整份10批大改版待辦已全數完成。
