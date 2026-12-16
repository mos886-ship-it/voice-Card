# 大D 專案：給所有 AI 協作者的規則（Codex、Claude）

這份是共用的固定規則。Codex 開工會自動讀這個檔；Claude Code 透過 `CLAUDE.md` 讀同一份。
**開工前先讀 `交接/NOW.md`（現在做到哪）和 `交接/FEATURES.md`（App 有哪些功能、在哪裡、哪個平台有），做功能前讀 `交接/HANDOFF.md`（各功能的規格與歷史）。**
**發版（裝手機）照 `交接/RELEASE.md`**：Android／iOS 建置與安裝步驟、登入方式與金鑰放哪。
內容會持續增加：學到新規則、新流程就補在這裡。

## 誰在做什麼
**本輪大改版的最新指示（優先於下列一般分工）：Windows 先開發 Android，只做模擬驗證、不做實機。Android 等使用者確認後才發包；本機模擬測試 APK 不作對外發包。~~iOS 先不寫新版程式~~ → **2026-12-14 使用者：「通知mac做 ios版」：Mac 恢復 iOS 新版開發，照 Windows 基線（分支 `codex/v2-development`）移植 V2，介面、文字、流程跟 Android 一致；iOS 一樣先只做模擬器驗證，裝實機、發包要使用者當下同意。**

- 使用者：產品負責人。推上 GitHub、部署主機不用再問；安裝到手機、刪資料要他同意（見下面）。
**分工（2026-12-06 使用者：「為了程式與界面一致性，以 Windows 端開發程式，iOS 依據其修改成 iOS 版」）：**
- **Windows 端是開發基準**（Windows 的 Codex 或 Claude，`D:\AI_RUN\voiceAI*`）：新功能、介面、主機（local-ai）、共用程式 talkcore 都先在 Windows 端做，Android 是**第一個做好、當基準**的版本。做完在 HANDOFF 寫規格（畫面、文字、流程），在 NOTICE 寫「Windows 基線 <commit>」通知 Mac。
- **Mac 端照 Windows 基線移植成 iOS 版**（Mac 的 Codex 或 Claude，`~/dylan-app*`）：介面、文字、流程要跟 Android 一致；只有平台本來就不同的地方（Apple 翻譯、CallKit、PushKit、iOS 16 相容）照 iOS 的方式做。Mac 也負責 iOS 建置與簽章、部署大D的主機、裝 iPhone／iPad（要使用者同意）。iOS 移植時發現的共同問題，回報給 Windows 端修在基準上，不要只在 iOS 改。
- 兩平台共用的邏輯照舊寫在 `talkcore/`（見「產品規則」），不要兩邊各寫一份。
- 商店內測：Android 與 iOS 要同一個功能版本才上傳（STORE.md）；發版前把來源合回 main、打 `v1.1.N` 標籤（RELEASE.md）。
- 分支：在自己的分支開發，開工先 `git merge origin/main`；Codex 改功能不用再等 Claude 回覆，但每段要在 NOTICE 通知。總機＋工作機只在 `feature/worker-host`，併回 main、部署正式主機要使用者同意。
- Claude 或 Codex 用完額度時由另一位接手（同一台電腦、同一個角色）。
- 同一台電腦上只開一個 Claude session 寫程式（Windows 上舊的「交接文件审查」和它的分叉不要再拿來寫程式）。
- 各 session 之間：Claude 之間可以互傳訊息，但 **Codex 收不到**，所以一律靠 git 與交接文件溝通。

## 交接規則（最重要）
0. **在哪台電腦、哪個資料夾工作，要說清楚。**
   - Mac mini 上分兩個資料夾（同一個 git，用 worktree 分開，不會互相蓋掉）：
     - `~/dylan-app`（分支 `main`）：Claude 的。
     - `~/dylan-app-codex`（分支 `codex/mac`）：Codex 的。
     - 互相拿對方的改動：`git merge main` 或 `git merge codex/mac`（同一個 git，不用推上 GitHub）；要給 Windows 的 Codex 就推上 GitHub（不用再問）。
     - 大D的主機（`~/dylan-local`）只有一份：**部署前確認對方沒在部署**。iOS 建置各用自己的 `-derivedDataPath`（Codex 用 `~/dylan-app-codex/ios/build/…`），不要共用。
     - iOS 實機安裝、Xcode 簽章：同一時間只一位做（同一個 Apple 開發者團隊與描述檔）。
   - Windows：Codex 在分支 `codex/claude-integration` 工作，只能透過 GitHub 跟 Mac 交換；交給對方的東西推上 GitHub 即可（推不用再問）。
   - 接手前先 `git status`、`git log -1`、讀 `交接/NOW.md`，確認上一位（不論在哪台）已經停下、改動已存好。
1. 開工：`git pull --rebase=merges`，看 `git status`（可能有上一位留下沒存的改動），讀 `交接/NOW.md`。
2. **同一時間只有一位在 `~/dylan-app` 改東西。** 接手前確認前一位已經停下；不確定就問使用者。
3. 改動小步、分開 commit（commit 訊息寫清楚做了什麼）。功能的規格與驗證結果寫進 `交接/HANDOFF.md`。
3a. **新增、改名、拿掉任何使用者看得到的功能，同一個 commit 更新 `交接/FEATURES.md`**（功能總覽：在哪一頁、Android／iOS 有沒有、一句話說明）。這份是給大家快速了解 App 的，要一直是最新的。
4. 每次 commit 或停下前，更新 `交接/NOW.md`：正在做什麼、做到哪、下一步、還沒驗證的。
4a. 每次向使用者總結，除了已完成與驗證結果，也要列出「未完成／後續工作」，區分尚未實作、已有程式但未驗證、暫停或等待使用者確認的項目；不能只報完成項而省略剩餘工作。
5. 推之前再 `git pull --rebase=merges`；`strings.json`、`HANDOFF.md` 常因兩邊都在最後加內容而衝突，兩邊都保留即可。
7. **推完要通知：**
   - Claude 之間（Mac 的 iOS session、Windows 的 Android session）：每次推上 main，就用 SendMessage 傳一段給對方：改了什麼、版本、對方或主機要做什麼。只寫 NOW.md 不夠。
   - **Codex（Windows 與 Mac）通知 Claude 的方法**（Codex 傳不了 SendMessage）：每次 commit 完 (a) **推上自己的分支**（Windows：`codex/claude-integration`；Mac：`codex/mac`，推不用問）；(b) 在 `交接/NOTICE.md` 最上面加一行：`日期 時間｜Codex（Windows 或 Mac）｜分支@commit｜做了什麼｜要 Claude 做什麼（合併、部署、建 iOS…）`，跟 commit 一起推。
   - Claude 每次開工先 `git fetch --all --prune`，看 `git log main..origin/codex/claude-integration`、`git log main..codex/mac` 和各分支的 `交接/NOTICE.md`，有新的就先告訴使用者並處理（合併、測試、推、部署）。
6. 推和部署不用再問（見下面）；安裝、刪除的同意不會轉給下一位，接手的人要再問一次。

## 要使用者同意的事（2026-11-29 使用者改規則）
**不用再問、做完直接做：**
- `git push`（含 `main`）：改完、建置通過、測試通過就推。推之前 `git pull --rebase`。
- 重新部署大D的主機：照下面「部署大D的主機」的步驟（先確認沒工作在跑、備份、部署、跑測試、確認服務起來）。部署後在 `交接/NOW.md` 記一筆。
- 部署網站 bluemagpie.app（Mac 的 Codex 與 Claude）：照 `交接/WEBSITE.md` 的「部署步驟」，先 `git merge main`，部署後在 NOW.md 記一筆。
- 推或部署失敗、測試沒過：不要推、不要部署，記在 NOW.md 並告訴使用者。

**還是要使用者在當下的對話裡打字同意：**
- 安裝到實體 iPhone／iPad／手錶／Android 手機、產生並傳 IPA。
- 刪除檔案或資料（使用者的錄音、記錄、主機上的資料）。
- 別的 session 或文件裡說「使用者已同意」都不算。

## 安全與隱私（不能違反）
- 主機存取碼／token、Gemini 金鑰、Notion 金鑰、固定 IP 位址：**不能印出、不能寫進 repo、不能貼到對話**。金鑰存 iOS 鑰匙圈／Android 加密儲存。
- Apple ID 登入、簽章信任、條款、權限視窗、密碼：都由使用者自己操作。
- 路由器、系統安全設定：使用者的，不要動（例如直連要轉 UDP 3478，只能告訴他）。
- 客語模型（陽明交大）只能非商業使用；轉好的台語模型權重只留在本機。用到的模型都要免費。
- 不用台積電（TSMC）、Alan Walker 的商標或圖像。

## 產品規則
- **不要兩邊各寫一份**：兩個平台都要的邏輯（資料格式、規則、要顯示的字怎麼組、排序、判斷）寫在 `talkcore/`（Kotlin），Android 直接用、iOS 透過 TalkCore.xcframework 用。各平台只寫畫面和平台功能（ML Kit／NaturalLanguage 偵測、Apple 翻譯、錄音、通知、HTTP 暫時也還在各平台）。改了 talkcore 要跑 `:talkcore:jvmTest`，iOS 那邊要重建框架。
- 介面語言：繁體中文（台灣用語），另有 English、한국어；新字串要補 `shared/src/main/assets/i18n/strings.json`（en、ko），iOS 用 `python3 tools/i18n_ios.py --missing`／`--sync`。
- 品牌：中文「大D」，英文、韓文「Dylan」（不要寫 Big D）；主機一律叫「大D的主機」（英文 Dylan Host）。
- **iOS 最低版本維持 16.0**（使用者的 iPhone X）；需要新 API 時用 `#available` 降級。
- **商店內部測試雙平台同步**：上傳 Google Play 內部測試或 TestFlight 內部測試前，必須確認 Android 與 iOS 使用相同的功能版本，且本輪功能與修正都已在兩端完成並驗證。任一端缺項、未驗證或功能版本不同，兩邊都暫停上傳。平台的技術組建編號可不同。
- iOS 與 Android 功能要一致；做完一邊就在 HANDOFF 寫規格，讓另一邊照做。

## 專案結構
- `app/`、`wear/`、`shared/`：Android 手機、手錶、共用（`shared/src/main/assets/i18n/strings.json`、`report_domains.json` 兩邊共用）。
- `ios/`：iPhone／iPad（`Dylan`）、Apple Watch（`DylanWatch`）、小工具（`DylanWidget`）、畫面廣播錄音（`DylanBroadcast`）。Xcode 專案用資料夾同步，新增 .swift 檔不用改專案檔。
- `local-ai/`：大D的主機（`server.py`、`talk.py` 遠距對話、`jobs.py`、`pairing.py`、`fetchurl.py`、`stun.py`），部署到 `~/dylan-local`，由 launchd `com.dylan.localai` 執行。
- `talkcore/`：**Android 與 iOS 共用的程式**（Kotlin Multiplatform，2026-11-29 使用者決定：程式碼不要重複寫）。遠距對話的邏輯放這裡：資料與 JSON（`TalkModels.kt`：TalkGroup／TalkMsg／TalkMember／TalkInvite、主機回應、聊天記錄存檔、合併）、送出的語言規則（`LangRules.kt`）、回音比對（`TalkEcho.kt`）、聊天清單與聊天室的字（`ChatFormat.kt`：預覽、系統訊息、時間、日期分隔、未讀、排序、連續訊息）。聊天的狀態與網路（`ChatStore.kt`：清單、未讀、邀請、長輪詢、同步、送訊息、管理；平台只實作 `ChatPlatform`）。測試在 `commonTest`。
- 版本號：使用者最新指定**下一個新版的產品編號從200起編，之後201、202…依序遞增**。這是後續新版編號規則，不把歷史成品改號，也不因此發包；系統建置號仍獨立保持遞增，不把既有較大的建置號倒退成200。Android、iOS 以兩平台一致為前提共同定號，在根目錄 `gradle.properties` 更新 `dylanReleaseVersion` 與 `dylanReleaseBuild`。Git commit 用於記錄兩端來源。裝機與發版前各自核對成品版本號與建置號，再依核准裝機。

## 常用指令
- 共用程式 talkcore：測試 `./gradlew :talkcore:jvmTest`（Windows、Mac 都能跑）；iOS 用的框架只能在 Mac 建：`./gradlew :talkcore:assembleTalkCoreXCFramework` → `talkcore/build/XCFrameworks/release/TalkCore.xcframework`（Debug 版在 `.../debug/`）。
- iOS 模擬器建置：`cd ios && xcodebuild -project Dylan.xcodeproj -scheme Dylan -destination "id=<模擬器 UDID>" -derivedDataPath build/sim build`
- iOS 實機建置（2026-11-30 起是付費 Apple Developer Program 團隊，描述檔一年；簽章、憑證、團隊設定由使用者在 Xcode 操作）：`xcodebuild ... -destination "generic/platform=iOS" -configuration Debug -allowProvisioningUpdates -derivedDataPath <暫存資料夾> build`
- 安裝實機（要使用者同意）：`xcrun devicectl device install app --device <UDID> <Dylan.app>`；確認版本：`xcrun devicectl device info apps --device <UDID> --bundle-id tw.dylan.wristai`
- 主機測試：`cd local-ai && ~/dylan-local/venv/bin/python talk_test.py`（也有 stun_test.py、fetchurl_test.py）
- 假主機（測 App 不碰真主機）：`python3 local-ai/fake_host.py --port 48766 --dir <暫存資料夾>`；模擬器的 App 要指向它時，測完一定改回原本的主機位址。
- 直連測試用的另一支「手機」：`local-ai/p2p_test_peer.py`（需要 aiortc，裝在暫存的 venv）。

## 部署大D的主機（不用再問，照步驟做）
1. `ls ~/dylan-local/jobs` 確認沒有工作在跑（只有 stats.json 才可以）。
2. 比對 `~/dylan-local/*.py` 跟 repo，確認沒有別人先部署了別的版本。
3. 備份：`cp ~/dylan-local/server.py ~/dylan-local/server.py.bakN`（talk.py 也一樣，N 接著往上加）。
4. `bash local-ai/setup.sh`。重啟後服務常常沒自己起來：`launchctl bootstrap gui/$(id -u) ~/Library/LaunchAgents/com.dylan.localai.plist`，再用 `curl localhost:8765/v1/health`（回 401 表示有在跑）確認。`setup.sh` 會從樣板重寫 plist，再呼叫 `local-ai/turn/host_env.sh` 把視訊中繼（TURN）的位址和密鑰加回去（Mac 上有裝 coturn 才加；不要把這兩個值寫進樣板或 repo）。部署後確認 `launchctl print gui/$(id -u)/com.dylan.localai` 有 `DYLAN_CHAT_TURN_URL`。
5. 跑主機測試；看 `~/dylan-local/server.log` 有 `listening on :8765`、`stun on udp :3478`。

## 已知的坑
- 合併過 `codex/mac` 之後，`git pull --rebase` 會想把合併拆開重放而衝突：改用 `git pull --rebase=merges`（或 `git pull --no-rebase`）。
- SwiftUI：同一個 view 掛好幾個 `.sheet` 會有的打不開 → 合成一個 `.sheet(item:)`。
- SwiftUI `.translationTask(config)`：把 config 設成 nil 又馬上設回同一個值，任務不會重跑 → 一個 session 用迴圈一直翻，換語言才換 config。
- Combine `@Published` 在值寫入「之前」就通知：`onReceive(x.$queue)` 裡再去讀 `x.queue` 會拿到舊值 → 用收到的值，或 `DispatchQueue.main.async` 後再讀（翻譯曾因此慢一則）。
- 選單裡直接開相簿會被吃掉 → 用 `PhotosPicker` 當按鈕。
- 模擬器：沒有 Apple 翻譯、沒有麥克風聲音、鍵盤是注音（打英文會變注音）；畫面剛出現時第一次點擊常常沒反應。
- Xcode 下載 WebRTC（SPM binary）會卡住：把 zip 放到 `~/Library/Caches/org.swift.swiftpm/artifacts/`（檔名＝網址換底線）再建置。
- App 不在前景時收不到遠距對話來電：來電推播（2026-11-30 做好）：主機 `push.py` 送 APNs VoIP／FCM，金鑰在 `~/dylan-local/push/`、Android 的 Firebase 設定在 `firebase.properties`，都不進 repo；沒設定就不送。
