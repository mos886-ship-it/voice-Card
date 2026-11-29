# 大D 翻譯與通話負載測試

Python 3.9 以上，Windows 與 Mac 均可執行，不需安裝套件。從專案根目錄執行。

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

每級結束後若完整翻譯／通話失敗比例超過 `--max-failure-rate`（預設 0.2）即停止升壓。API 不自動重試，以免掩蓋錯誤。每兩秒額外量測 health，觀察主流程繁忙時的控制 API 延遲。

## 輸出與判讀

`build/load-tests/<時間-識別碼>/` 產生 `report.html`、`results.json`、`samples.csv`。HTML 可離線開啟，JSON 保存設定、階段吞吐量和每筆測量。報告不含主機網址、憑證、房號、翻譯內容或音檔內容。模型、機器規格、測試網路與樣本長度請另記，只有相同條件的結果適合比較。

百分位只統計成功操作，失敗另計，P99 需足夠樣本才有參考價值。每階段每分鐘成功數以實際總耗時計算，包含停頓與建立／離開。找出延遲與失敗率仍符合產品要求的最高並行級別，不將最高受理數直接視為容量。報告尚無 CPU/GPU 採樣、音訊品質評分、容量自動判定或混合模式。

所有測量成功時結束碼 0，任一錯誤或使用者中止時為 1，參數錯誤為 2。基本檢查及暖機失敗也會保存報告。

本機隔離驗證：`python -m unittest discover -s local-ai -p load_test_test.py -v`。
