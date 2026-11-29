# 大D 翻譯與通話負載測試

Python 3.9 以上，Windows 與 Mac 均可執行，不需安裝套件。從專案根目錄執行。

## 自動尋找同時使用上限

```bash
python local-ai/load_test.py translation --profile local-ai/load_profiles/translation.json --label Mini-M4
python local-ai/load_test.py call --profile local-ai/load_profiles/call.json --label Mini-M4
```

兩份預設設定都會每級持續 60 秒。翻譯由 1 人開始倍增，最高測 64 人；通話由 2 人（一通）開始倍增，最高測 128 人（64 通）。第一次超標後自動在通過／失敗級別間二分搜尋，直到只差 1 人，通話則只差一通。`--max-users` 可提高測試上限，`--start-users`、`--step-users` 可改起始與增量，通話須為 `members` 的整數倍；最大人數取可組成完整通話的部分。

通話容量模式讓每間房持續在線到階段截止，輪流持續傳訊，避免反覆開關房間變成另一種負載。主機會保留已結束的房間超過 60 秒才清掉，且房間上限包含暫留房間，因此通話各級預設間隔 `--cooldown 65` 秒。若使用全新隔離主機或已確認沒有暫留房間，可自行縮短；快速建立／結束的壓力請用一般模式，與持續在線容量分開解讀。一般模式仍依 `messages` 控制每通句數。

預設可接受門檻為翻譯完成 P95 ≤ 10 秒、通話訊息送達 P95 ≤ 0.5 秒、health P95 ≤ 2 秒、完整操作失敗比例 ≤ 1%。門檻都是可修改的測試假設，透過 `--p95-limit`、`--health-p95-limit`、`--max-failure-rate` 調整。

至少取得 20 筆成功主要延遲樣本、每個 worker 至少完成一次工作、實際峰值並行達目標，才會判定通過。翻譯看完整回應，通話看每位接收者的送達時間。樣本不足或未達並行數會停止並標示證據不足，應增加 `--duration`。健康端點不就緒、失敗或太慢也判超標。duration 是停止新增的時間，已受理請求仍會等待完成，實際每級可超過 60 秒。

報告顯示最高通過人數、最低失敗人數、每級實際峰值並行、失敗原因與吞吐量。所有設定級別通過時，只宣告「至少支援到本次最高人數，尚未找到極限」。這是本次模型、樣本、網路與延遲門檻下的測量，非不限情境的硬體極限。

## 換電腦重測

只需複製 `load_test.py`、`load_profiles/`、測試樣本和這份說明到任何有 Python 3.9+ 的 Windows、macOS 或 Linux 電腦；不依賴 Android SDK、Xcode、專案其他程式或雲端服務。可從另一台電腦對部署後主機發送流量，避免測試程式與服務競爭資源。

獨立資料夾中執行 `python load_test.py translation --profile load_profiles/translation.json --label PC-A`，Mac／Linux 可將 `python` 換成 `python3`；通話改為 `call --profile load_profiles/call.json`。

更換 `DYLAN_TEST_URL`、`DYLAN_TEST_TOKEN` 和 `--label`，沿用同一份 profile 及相同樣本重跑。若已調好參數，可加 `--save-profile my-translation.json` 儲存，再用 `--profile my-translation.json` 載入，CLI 明確提供的選項優先。設定檔省略網址、憑證、主機別名及樣本路徑，樣本需自行複製並指定 `--samples`／`--audio`。翻譯與通話各自保留一份設定。

比較時核對報告中的模型 ID、設定、樣本 SHA256／字數及主機別名。只有相同工作負載與門檻的容量適合比較。大量使用者也可能耗盡測試端的 CPU、執行緒、連線或網路頻寬，這種結果需要從更強的獨立測試端重跑確認。

## 設定主機

將 `DYLAN_TEST_URL` 設為測試主機根網址，`DYLAN_TEST_TOKEN` 設為主機存取碼或專用測試裝置的配對 token。以環境變數或互動輸入提供，避免將憑證放進命令列歷史、Git 或截圖。工具不讀取正式主機的設定檔。

PowerShell 可互動輸入：

```powershell
$env:DYLAN_TEST_URL = Read-Host '測試主機網址'
$secret = Read-Host '測試存取碼' -AsSecureString
$env:DYLAN_TEST_TOKEN = [System.Net.NetworkCredential]::new('', $secret).Password
python local-ai/load_test.py translation --levels 1,2,5 --requests 5
```

Mac Terminal：

```bash
read -r 'DYLAN_TEST_URL?測試主機網址: '
read -rs 'DYLAN_TEST_TOKEN?測試存取碼: '
export DYLAN_TEST_URL DYLAN_TEST_TOKEN
python3 local-ai/load_test.py translation --levels 1,2,5 --requests 5
```

預設驗證 TLS 憑證，不跟隨 HTTP 轉址。區網可用 HTTP，跨網路使用 HTTPS。工具與主機分開執行可減少測試程式競爭主機資源。

## 翻譯

```bash
python local-ai/load_test.py translation --source zh-TW --target ko --levels 1,2,5 --requests 20 --samples sentences.txt
```

樣本檔為 UTF-8，每行一句。未提供時使用兩句內建中文。每位並行使用者輪流送句子，預設句間停一秒；短句與長句請使用不同樣本檔分開測。

透過現有 `/v1/chat/completions`、目前載入的 LLM 發出翻譯提示，使用 SSE 串流。`first_text` 從發送到第一段非空文字，`complete` 從發送到完整串流結束，兩者均包含網路與 GPU 等待。角色訊息與空內容不算第一段文字。輸出達長度上限、空回應、缺少結束事件皆算失敗。

支援 `choices[].delta.content` 物件格式，以及目前部分部署主機的 `choices[].delta` 直接為字串格式。初次連到新主機時，先做單人基準確認串流相容，再進行容量測試。

預設先暖機一次（`--warmup`），暖機不列入統計。此模式衡量主機 LLM 文字翻譯容量，並非手機端 Apple／Android 翻譯、語音辨識或翻譯正確率測試，也未拆分 GPU 排隊與推論時間。

## 通話

```bash
python local-ai/load_test.py call --levels 1,2,5 --requests 3 --members 2 --messages 20
python local-ai/load_test.py call --levels 1,2,5 --requests 3 --members 6 --messages 20 --audio sample.m4a
```

`levels` 是同時通話數，`members` 是每通人數（2～6）。每個 worker 重複建立 `requests` 通。測試建立獨立房間、加入、各人輪流說話，其他人並行長輪詢，依唯一訊息編號確認每位接收者收到內容。音檔選項上傳原聲並逐一下載比對（最多 400000 bytes）。

`create`、`join`、`send`、`delivery`、`audio_upload`、`audio_download`、`leave`、`session` 各自統計。delivery 是從送出這句前到接收者解析到該句的時間，包含網路與輪詢，並非單向網路延遲。session 包含整通所有操作及設定的句間停頓。

測試會在 finally 呼叫離開 API 結束自己建立的房間，不會對既有通話或使用者資料發出管理刪除指令。現有開房／加入可能建立持久化測試聯絡人，請使用隔離測試主機；工具不自動刪除聯絡人。正式主機的最大房間數和限速規則照常生效。

此模式測房間建立／加入及主機中繼能力。好友來電通知、接受群組邀請、WebRTC SDP/ICE 協商、P2P 音訊延遲／抖動／遺失／重連，以及手機背景來電推播均未測量。

## 持續負載與停止

```bash
python local-ai/load_test.py translation --levels 1,2,5 --requests 10000 --duration 900
```

每級達到 `duration` 秒或每位完成 `requests` 次時停止新增。這是固定並行、完成後才送下一次的負載，適合測穩態；沒有固定每秒到達率或突發排程。達時限後等待在途工作及離開房間，不將其丟棄。Ctrl+C 停止新增、等待在途請求結束並產出部分報告，等待時間受每個請求的 `timeout` 限制；通話清理可能再發送離開請求。

一般模式每級結束後若完整翻譯／通話失敗比例超過 `--max-failure-rate`（預設 0.01）即停止升壓。capacity 模式則依上面的門檻判定與細查。API 不自動重試，以免掩蓋錯誤。每兩秒額外量測 health，觀察主流程繁忙時的控制 API 延遲。

## 輸出與判讀

`build/load-tests/<時間-識別碼>/` 產生 `report.html`、`results.json`、`samples.csv`。HTML 可離線開啟，JSON 保存設定、階段吞吐量和每筆測量。報告不含主機網址、憑證、房號、翻譯內容或音檔內容。模型、機器規格、測試網路與樣本長度請另記，只有相同條件的結果適合比較。

百分位只統計成功操作，失敗另計，P99 需足夠樣本才有參考價值。每階段每分鐘成功數以實際總耗時計算，包含停頓與建立／離開。找出延遲與失敗率仍符合產品要求的最高並行級別，不將最高受理數直接視為容量。報告尚無 CPU/GPU 採樣、音訊品質評分或混合模式。

一般模式所有測量成功時結束碼 0，任一錯誤或使用者中止時為 1，參數錯誤為 2。capacity 模式若發現超標或證據不足，結束碼也是 1，已成功找到界線時仍會產出完整容量結論。基本檢查及暖機失敗也會保存報告。

本機隔離驗證：`python -m unittest discover -s local-ai -p load_test_test.py -v`。
