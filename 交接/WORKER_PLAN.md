# 計畫書：大D的主機「總機＋工作機」（Windows 當第一台工作機）

正式單機與主從的切換、驗收與回切，見 [WORKER_SWITCHOVER.md](WORKER_SWITCHOVER.md)。

> 狀態：**階段 1 已實作，跨機驗收待完成**（2026-11-30，使用者選 A 方案）。
> Claude 的額度快用完，**由 Codex（或 Hermes）照這份接手**。每完成一個階段：commit、更新本檔的「進度」與 `交接/NOW.md`、在 `交接/NOTICE.md` 最上面寫一行通知 Claude。
> 規則照 AGENTS.md（金鑰不進 repo、推和部署不用問、裝手機要使用者當下同意）。
>
> **分支（使用者 2026-11-30：「要開不同分支版本，不在這個版本上推進」）**：這項工作**只在分支 `feature/worker-host` 做**，不要 commit 到 `main`。
> - 開工：`git fetch origin && git checkout -b feature/worker-host origin/feature/worker-host`（Windows Codex 另開一個 worktree，不要在 `codex/claude-integration` 上做）。
> - 定期 `git merge origin/main` 把 main 的修正拉進來（不要反過來）。
> - **合併回 main 要使用者同意**（每個階段驗收過、使用者說可以才併）。在那之前：**正式的大D的主機（Mac `~/dylan-local`）不部署這個分支**；測試用 fake_host 或另一個資料夾／連接埠的測試主機。
> - App 不用改；如果真的要改 App，也只在這個分支，不發版到手機。

## App 開發前的網路架構決策（2026-12-01）

### 純調度模式

使用者指定 Mac 只調度，第一台運算工作機是 Windows RTX 3080，之後可逐台加入其他平台的工作機。以隔離總機設定 `"coordinator_only": true` 啟用。Mac 啟動不載 FunASR、Breeze 或 LLM，手機仍使用現有入口。原先有 Mac 本機回退的混合模式保留為既有設定的行為。

- 工作機使用獨立身分與存取碼，送能力及 `caps.slots`（預設 1、最多 32）。工作機宣告的槽數限制互動派工，每台可獨立上／下線。純調度隔離測試採獨立設定，`worker_queue_capacity` 需能容納本次子機槽數及預留隊列。16／24／32 為量測級別。
- `worker_queue_capacity` 預設 8，可在 1–128 之間設定。超過進行中與等待工作總上限或未領取超時回 429，無相容工作機回 503，已領取而未完成的逾時回 504，工作機明確失敗且無法重派回 502。首字前可換另一台有空槽的相容工作機，同 ID 換新租約；首字後中斷直接關閉 SSE。
- 可派台語短句、翻譯與最多 4,000 bytes 的文字報告。現行音訊報告仍依賴 Mac ASR，因此純調度拒絕新的音訊／長文字工作；既有未完的這類工作保留輸入，待重新啟用原本處理路徑。純調度禁止本機模型切換。
- 驗收用管理者的回應路徑標記，成功翻譯一律為 `worker`。高密度模式以 429／503／504 分開計數，避免混合模式的假總機回覆掩蓋負載。

| 元件 | 固定責任 |
|---|---|
| Mac 總機 | 手機唯一入口。保留配對、通話、中繼、推播、工作狀態及使用者資料。決定派工、背壓、重派和本機回退。 |
| Windows 工作機 | 從區網主動連總機，宣告可用模型，領取單筆工作並回結果。工作機可關機或替換，手機一律使用既有的 Mac 入口。 |
| iOS／Android | 透過既有 ASR、翻譯與報告 API 使用服務。第一階段沿用現有介面。手機程式只有在既有 API 無法表達使用者必要的行為時才安排改動。 |

### 先決定接線方式

區網驗收固定使用 Mac 的隔離目錄、測試埠，Windows 以本機設定連入。測試總機位址和獨立測試存取碼只在電腦本機設定。下一次優先用已授權的受控本機交付，先做直接連線，再用同一句跑派工和停機回退。現階段的 App 與工作機都不用自動發現主機。跨網路或雲端工作機另外安排 HTTPS 及憑證生命週期。

### 工作與故障如何交接

1. **台語短句**採有限佇列，保留現行 30 秒手機等待時間。單機租約到期後直接由 Mac 接手。有其他工作機時重派同一工作，舊租約的結果會被拒絕。隔離實測已覆蓋單機回退與雙機重派。
2. **AI 翻譯**保留既有 SSE 接口。首段輸出前可以安全回退，開始輸出後以同一個工作來源完成。串流中斷應結束該次回應，避免把另一個模型的答案接在已送出的文字後面。即時佇列優先於背景錄音報告。
3. **錄音報告**沿用持久工作佇列，由 Mac 保存最終狀態並決定哪一次完成有效。工作機只使用當前租約取得音檔。驗收包括中途停機、重派、重複回傳、取消與既有音檔清理。
4. **管理與回退**由 Mac 管理者查看工作機的在線、忙碌、近期錯誤與實際處理路徑。保留關閉工作機派工的方式，讓總機回到現行本機路徑。每項工作類型分開驗收、分開啟用。

### App 開工門檻

- Mac ↔ Windows 跨機台語派工及 Windows 停止後回退已用隔離假總機驗過。接著用 Mac 真模型與同一份音檔比較單機和雙機的辨識結果、P95 和成功句數／分鐘。
- 依序完成翻譯串流與錄音報告的服務端契約和隔離驗收。每階段以目前 Android、iOS 入口各驗一次相容性。
- 上述結果確定後再決定 App 的必要工作。若現行入口相容，手機端可直接沿用。若需新增雙平台共同規則，放入 `talkcore/`。合併 `main` 與正式部署仍依本分支的使用者驗收與同意流程。

Windows Codex 負責工作機、跨機測試與報告，Mac Codex 負責隔離總機、服務端契約和 Mac 真模型基準。兩邊分享每一階段的結果與阻礙。

### 服務端驗收契約

- **翻譯對手機**：總機等到第一段非空文字才送成功狀態與第一個 SSE role／model 框。此前遠端錯誤或超時可以切回 Mac。首次送出非空文字後固定同一次執行，發生錯誤便關閉該 SSE，不送 `[DONE]` 或另一個 HTTP 回應。成功維持既有 role、字串 delta、finish 和 `[DONE]`，非串流維持既有 JSON。發版前用 Android、iOS 各驗完整、首段前失敗及缺 `[DONE]` 三種回應。
- **翻譯對工作機**：以工作 ID、租約、從 0 起算的序號以及 `delta`、`done`、`error` 事件傳遞。相同租約與序號的同內容重送只確認一次。拒絕缺序、內容衝突或舊租約；每筆只接收一個終止事件。工作機重連可重送尚未確認的事件，前提是租約仍有效。手機中斷或超時就撤銷租約及丟棄後續結果。設定獨立的排隊、首段、整體時限，把可回退時間保留在手機逾時預算內；隔離測完後再固定正式數值。
- **GPU 排程**：在取得 GPU 資源之前按短句辨識、翻譯、錄音報告的順序選工作，同一優先層依到達順序。已在運算的報告可以做完；不以強制中斷取得即時性。即時工作超過佇列上限或排隊時限，依現行 API 回忙碌。分別驗證每種工作和三種混合負載，確認長報告期間的即時延遲。
- **持久報告**：派工關閉或無合格工作機時由 Mac 執行。有遠端失敗或租約逾時時，原子撤銷租約，先確認尚未取消，再用同一 job ID 重派給另一台合格工作機，重派預算用完即交 Mac。Mac 失敗才進最終錯誤。取消、成功與本機回退都由總機提交狀態，舊租約或重複回覆無法改狀態、清檔或追加計量。重啟使舊租約失效，保留既有 `GET`、`wait`、`purged` 語意。
- **報告復原順序**：先原子保存結果與待清理狀態，再清原音及派生音檔，最後保存實際 `purged` 狀態。服務重啟繼續未完成的清理或重排未提交的有效工作，保留必要輸入；已提交結果不重算，計量按 job ID 去重。驗收在結果寫入、清檔及標記完成三個邊界各模擬一次崩潰。

## 0. 目標與為什麼
- **現況**：大D的主機只有一台 Mac mini（M4、16 GB），辨識、寫報告、AI 翻譯、遠距對話中繼都在它上面。Codex 實測：AI 翻譯同時 7 人 P95 9 秒，8 人開始失敗；記憶體 warning、swap 約 9 GB（HANDOFF「負載測試」）。台語一句辨識 `/v1/asr` 一次只做一句（`QUICK_LOCK`），約 1.3 秒一句。
- **目標**：Mac 當**總機**（一直開著：配對、遠距對話、推播、STUN、工作排隊），**工作機**只做重的運算（台語辨識、錄音報告、AI 翻譯、台語 12B）。Windows 筆電（i7-11800H、64 GB、RTX 3080 Laptop 16 GB）是第一台工作機；之後可以再加（別台電腦、租的雲端顯卡）。
- **為什麼不是兩台獨立主機（B）**：遠距對話的身分、好友、群組存在各自的主機，分開會讓好友不能互打；也不能互相分擔。
- **上線考量**：工作機**主動向總機領工作**（pull），所以工作機不用開防火牆、放哪裡都行；總機以後要搬雲端時，工作機不用改。

## 1. 架構

```
手機 App ──HTTP──> 總機（Mac，server.py）
                     ├─ 配對、遠距對話、推播、STUN（不變）
                     ├─ 工作佇列 jobs.py（錄音報告）
                     ├─ 即時佇列（台語一句、AI 翻譯）  ← 新
                     └─ /v1/worker/*（工作機來領工作、交結果） ← 新
工作機（Windows，worker.py）──主動連線──> 總機
                     └─ 本機模型：Breeze（faster-whisper，CUDA）、FunASR、llama.cpp（GGUF，CUDA）
```

- **App 完全不用改**，還是只連 Mac、只配對 Mac。
- 工作機不在線（關機、睡著、斷網）→ 總機照現在一樣自己做。
- 工作機在線 → 依優先順序把工作給工作機；總機自己也可以同時做（兩台一起消化）。

### 優先順序（高 → 低）
1. **台語一句辨識**（`/v1/asr`，有人在等字幕）
2. **AI 翻譯**（`/v1/chat/completions`，有人在等）
3. **錄音報告**（`jobs.py`，晚幾分鐘可以）

### 滿了怎麼辦（背壓）
- 即時佇列每種有上限（建議：台語一句 等候 > 6 秒就回 503 `{"error": "大D的主機忙，請稍後再說一次"}`；AI 翻譯同時 > N 就 429）。數字用 Codex 的 `load_test.py` 量完再定。
- App 已經會顯示主機回的 error 文字（不用改 App）。

## 2. 協定（總機 ↔ 工作機）

全部走 HTTP（跟現有 server.py 同一個連接埠），用 **工作機專用存取碼**（`X-Worker-Token`），跟主存取碼、App 的裝置 token 分開。

| 端點 | 誰叫 | 說明 |
|---|---|---|
| `POST /v1/worker/hello` | 工作機 | `{name, caps: {asr: ["breeze","funasr"], llm: ["gguf:…"], quick: true}, gpu, ram_gb, version}` → `{ok, poll_wait}`。總機記住這台在線（最後一次看到的時間）。 |
| `POST /v1/worker/next` | 工作機（長輪詢，最多等 20 秒） | `{caps}` → 有工作就回 `{id, type, params, input_url, lease}`；沒有回 204。現行 quick 租約 8 秒；chat 與 job 依上方服務端契約另定時限。 |
| `GET /v1/worker/input/<id>` | 工作機 | 下載音檔（WAV／原始上傳）。 |
| `POST /v1/worker/result/<id>` | 工作機 | quick 使用 `{text, model}` 或 `{error}`；翻譯的 `delta`、`done`、`error` 依上方事件契約。 |
| `POST /v1/worker/heartbeat/<id>` | 工作機 | 長工作每 15 秒延長租約。 |

- **短句租約到期**：有其他在線工作機才重派，否則交總機。同一筆最多重派 2 次。
- **隱私**：工作機做完就刪本機的暫存音檔（跟總機現在一樣）；`/v1/worker/input` 只在租約期間可以下載。總機與工作機之間在家裡區網傳；工作機放外網時要 HTTPS（之後）。
- **不給工作機**：配對資料、聯絡人、群組訊息、推播金鑰。工作機只看得到「這一筆要處理的音檔／文字」。

## 3. 要改的檔案

### 總機（Mac，`local-ai/`）
- 新 `workers.py`：工作機名單（在線判斷、能力）、即時佇列（quick_asr、chat）、租約、重試。純 Python，**不碰模型**，好測。
- `jobs.py`：`run_next` 拆成「領一筆」與「交結果」兩半，讓工作機也能領錄音報告（保留現在的本機 worker 執行緒）。注意：錄音做完刪檔、`purged`、`stats.json` 的速度估計都要照舊。
- `server.py`：
  - 新路由 `/v1/worker/*`（驗 `X-Worker-Token`；用 `python server.py --add-worker <名字>` 隱藏輸入並登記，總機只將雜湊存到 `config.json` 的 `worker_tokens`）。
  - `/v1/asr`：先丟即時佇列；有在線工作機就等它的結果（最多 X 秒），沒有就本機做（現在的 `QUICK_LOCK` 路徑）。
  - `/v1/chat/completions`：第二階段接工作機事件，保留既有 SSE 與非串流回應。
  - `/v1/health` 加 `workers: [{name, online, busy, caps}]`（管理者才看得到細節；macOS 管理 App 可以顯示）。
- 測試：新 `workers_test.py`（假時鐘：領工作、租約到期放回、重試上限、優先順序、背壓、token 錯誤 401、工作機只拿得到自己租的 input）；`admin_http_test.py` 加端點測試。

### 工作機（Windows，新）
- 新 `local-ai/worker.py`：hello → 迴圈 next → 下載 input → 本機跑 → result。斷線自動重連、退避。
- 新 `local-ai/backends_cuda.py`（或在 server.py 的模型層加 CUDA 分支）：
  - 台語辨識 Breeze-ASR-26：**faster-whisper**（CTranslate2，CUDA）。Hugging Face 已有 `WizardForest/faster-whisper-Breeze-ASR-26-int8`（Apache 2.0 的原模型轉檔；用前確認模型卡）。或自己用 `ct2-transformers-converter` 轉 `MediaTek-Research/Breeze-ASR-26`。
  - 國語 FunASR：原本就跨平台（torch CUDA 版）。
  - 寫報告／翻譯：**llama.cpp**（`llama_cpp_python` CUDA 版），GGUF 模型：Qwen3-8B Q4_K_M（跟 Mac 同一個模型，報告才一致）、SARC-Taigi-LLM-12b Q4_K_M（Gemma 條款）。
  - 共用的處理流程（`process()`：辨識 → 分說話者 → 寫報告）要能在工作機跑：建議把 server.py 裡「模型無關」的流程抽到 `pipeline.py`，總機和工作機共用；模型呼叫走介面（mlx 或 cuda）。**這是最大的工**，先做 quick_asr，再做 chat，最後才是錄音報告。
- 新 `local-ai/setup_windows.ps1`：
  - Python **3.12**（這台預設是 3.15，torch 還不支援）：用 `py -3.12` 或 `uv python install 3.12`，venv 放 `%USERPROFILE%\dylan-worker\venv`。
  - 裝 CUDA 版 torch、faster-whisper、llama-cpp-python（CUDA wheel）、funasr。
  - 設定檔 `%USERPROFILE%\dylan-worker\worker.json`：`{"host": "http://<Mac 區網位址>:8765", "token": "<工作機存取碼>", "name": "windows-3080"}`（**不進 repo**）。
  - 開機（登入）自動啟動：工作排程器（`Register-ScheduledTask`，使用者登入時、失敗重啟）。
  - 電源：提醒使用者插電、「接上電源時不睡眠」（系統設定是使用者的，不要替他改）。
- 工作機**不需要開防火牆**（只往外連總機）。

## 4. 分階段（每階段可以單獨上線、單獨回退）

| 階段 | 內容 | 驗收 |
|---|---|---|
| **1. 協定＋台語一句** | `workers.py`、`/v1/worker/*`、`worker.py`（只做 quick_asr，Breeze faster-whisper CUDA）、`setup_windows.ps1` | `workers_test.py` 全過；fake_host（Windows 跑總機）＋ worker 同機測；正式：Mac 總機＋Windows 工作機，`/v1/asr` 由 Windows 回（log 有 `worker windows-3080`），關掉 Windows 後自動退回 Mac；`load_test.py` 台語一句的每分鐘句數比只有 Mac 時高 |
| **2. AI 翻譯** | chat 給工作機，維持 SSE 與非串流契約 | 既有雙平台可播放完整串流、辨別中斷，翻譯負載同時人數上限高於單機對照，失敗率 < 1% |
| **3. 錄音報告** | `pipeline.py` 抽出共用流程；jobs 可被工作機領 | 同一段錄音在 Mac、Windows 做出的報告格式一樣（model 標籤寫哪台）；長錄音中途關 Windows → 放回佇列由 Mac 做完 |
| **4. 管理與上線** | `/v1/health` 的 workers 狀態；macOS 管理 App 顯示工作機；FEATURES「隱私」章節補「錄音可能交給你家的另一台電腦處理」；RELEASE.md 補工作機安裝 | 使用者看得到哪台在做什麼 |
| 之後 | 總機搬雲端、工作機外網要 HTTPS、中繼改非同步（上千人同時在線時） | — |

## 5. 風險與注意
- **報告要一致**：Mac 用 MLX 的 Qwen3-8B-4bit、Windows 用 GGUF 的 Qwen3-8B Q4，結果會有些差異。報告的 `model` 標籤寫清楚哪台、哪個格式。
- **台語辨識結果要一致**：faster-whisper 版 Breeze 跟 MLX 8bit 版要用同一組音檔比對（可以順便做「台語辨識準確度測試句組」，見 NOW.md）。
- **筆電睡眠**：租約機制處理；不要為了它改使用者的系統設定。
- **記憶體**：Windows 64 GB 夠同時放 Breeze＋FunASR＋Qwen3-8B＋SARC 12B；顯示記憶體 16 GB：Breeze int8（約 2 GB）＋ Qwen3-8B Q4（約 5 GB）＋ SARC 12B Q4（約 8 GB）會滿，SARC 要用時再載入。
- **授權**：Breeze-ASR-26 Apache 2.0；Qwen3 Apache 2.0；SARC 12B Gemma 條款；**不要**用 CC BY-NC 的模型當預設（Taigi-Llama-2-Translator 只能當選配）。
- **安全**：工作機 token 只給工作機；錯 token 一律 401，失敗太多次鎖 IP（照 pairing.py 的做法）。

## 6. 開工前要做的
1. `git pull --rebase=merges`（Codex Windows：你的 pull 之前被 `.git/FETCH_HEAD` 權限擋住，先請使用者解）。
2. 讀 `local-ai/server.py`（`ASR_OPTIONS`、`LLM_OPTIONS`、`load_llm`、`transcribe`、`_asr_quick`、`run_job`、`process`、`_chat`）、`jobs.py`、`talk_test.py` 的測試寫法。
3. 讀 HANDOFF「負載測試」「台語（經大D的主機）」「來電推播」、`交接/RELEASE.md`（主機部署步驟）。
4. 部署 Mac 主機照 AGENTS.md「部署大D的主機」（Mac 的 Claude 或 Codex Mac 做；部署前確認沒有工作在跑）。

## 進度

| 階段 | 已驗收 | 尚待驗收 |
|---|---|---|
| 台語短句 | Mac 隔離總機 → Windows RTX → 停機回退。單失聯與雙工作機重派已驗。 | Mac 真 Breeze 句組、單機／雙機吞吐與準確度。 |
| AI 翻譯 | 真 Windows Qwen 跨機 SSE。首字前／後故障語意已驗。 | Mac 真模型下的單機／雙機與混合負載。 |
| 錄音報告 | 短文字、Mac 假 ASR＋真 Windows Qwen 音訊報告，保留原 ID、原逐字稿、清檔及文字故障回退。 | Mac 真 ASR 的長錄音與分段報告，停機復原與真錄音容量。 |
| 管理與上線 | 管理者狀態 API、macOS 工作機介面 build、測試和渲染。 | 完成真模型驗收後再決定啟用與正式部署。 |

### 階段 1 試跑

1. 先在密碼管理器產生至少 32 個 URL-safe 字元的獨立隨機存取碼，於互動終端隱藏輸入。總機保存雜湊，Windows 工作機設定保存在使用者資料夾。
   - 假主機可執行 `python local-ai/fake_host.py --dir <隔離資料夾> --port <測試埠> --add-worker windows-3080`。登記後，以同一資料夾、同一埠及 `--bind 127.0.0.1` 啟動假主機。
   - Mac 隔離測試總機在服務停止時，對隔離目錄中的程式執行 `python server.py --add-worker windows-3080`，再啟動隔離服務。重新登記同名工作機會更換其存取碼。
2. Windows 以 Python 3.12 執行 `local-ai/setup_windows.ps1 -Configure`，輸入隔離總機位置和同一組工作機存取碼。腳本建立虛擬環境，安裝辨識和 NVIDIA 套件，執行 CUDA 推論暖機。已有 DLL 可用 `-CudaBin` 指定資料夾。可用虛擬環境的 Python 執行安裝目錄內的 `worker.py`，或加 `-RegisterAtLogon` 啟用登入後的排程。自訂 DLL 路徑也要傳給手動啟動的工作機。
3. 用一段 16 kHz 單聲道 16-bit PCM 台語 WAV 發送既有 `/v1/asr`，確認總機記錄 `quick_asr worker windows-3080: done`。測工作機關閉後的逾時重派與 Mac 回退。使用 `local-ai/LOAD_TEST.md` 的 asr 模式比較 Mac 單機與兩台一起運作的每分鐘成功句數，再以具人工逐字稿的台語句組比較準確度。

本階段使用 6 秒未領取上限、8 秒租約、22 秒遠端請求預算及最多 8 筆遠端請求。Android 和 iOS 都在 30 秒後放棄等待，因此先採較短租約，留時間給總機回退。工作機忙時，總機可同時處理另一筆。8 秒租約與佇列上限待跨機測量後調整。長工作 heartbeat、AI 翻譯、錄音報告及管理介面留在後續階段。

租約到期的工作機會暫時離開在線清單。只有另一台在線工作機時才延用重派等待，否則立即進總機本機回退。工作機重新輪詢即可再領新工作。

Windows 同機已完成假總機與 RTX 3080 的語音派工、靜音過濾和停止後回退驗證。Mac 隔離總機的同樣流程、台語逐字稿比較及吞吐對照尚待執行。結果見 HANDOFF。

### Mac Codex 與 Windows Codex 分工

- **Mac Codex** 在自己的 Mac worktree 查閱此分支，先判斷有無足夠資源啟動隔離模型。正式主機近期出現過記憶體 warning 與 Swap，資源不足時先使用假總機驗網路，並把真模型驗收標為待做。開放隔離總機供 Windows 工作機連線後，負責記錄 Mac 記憶體、真模型單機基準與 Windows 停止時的實際回退。
- **Windows Codex** 維護工作機及驗收工具，負責準備有逐字稿的同一批台語 WAV，在驗收窗口啟停 RTX 工作機並跑兩種路徑的報告。兩邊將時間窗口、使用的分支版本和摘要寫在 NOTICE；測試網址、存取碼、音檔及含逐字稿的完整報告留在本機或使用者指定的受控位置。

在 Mac 的分支根目錄以同一個終端執行以下命令。隔離總機使用新的目錄和測試埠，不會經過 launchd。只有需要跨機時才將 `DYLAN_HTTP_BIND` 的回送值改成測試用的 Mac 區網介面位址。

```bash
trial_dir="$(mktemp -d)"
chmod 700 "$trial_dir"
cp local-ai/{server,workers,pairing,jobs,usage,talk,fetchurl,stun,push,convert_whisper}.py "$trial_dir/"
cp shared/src/main/assets/report_domains.json "$trial_dir/"
python="$HOME/dylan-local/venv/bin/python"
"$python" "$trial_dir/server.py" --add-worker windows-3080
DYLAN_HTTP_BIND=127.0.0.1 DYLAN_HTTP_PORT=48766 DYLAN_STUN_PORT=0 "$python" "$trial_dir/server.py"
```

用 `worker_asr_check.py` 比對同一組樣本。句組 `cases.json` 格式如 `[{"id":"sentence-01","wav":"sentence-01.wav","text":"人工核對後的字幕"}]`，音檔放同一資料夾，採 16 kHz 單聲道 16-bit PCM。測試工具從 `DYLAN_TEST_URL` 取隔離總機網址，管理者存取碼可隱藏輸入。

已驗過的公開煙霧測試樣本是 Koika 的閩南語錄音。用 `ffmpeg -i sample.ogg -ac 1 -ar 16000 -c:a pcm_s16le sentence-01.wav` 轉成 App 的 WAV 格式。這筆可用「老師說，學生靜靜聽」核對字幕。正式句組應另包含不同講者、音長和台語夾國語的錄音，並在 Windows 與 Mac 兩條路徑使用同一份逐字稿基準。[原始錄音](https://commons.wikimedia.org/wiki/File:Taiwanese_Kana_Example.ogg)

```bash
python local-ai/worker_asr_check.py cases.json local mac-only.json --isolated
python local-ai/worker_asr_check.py cases.json worker windows-worker.json --isolated
python local-ai/worker_asr_check.py cases.json local mac-fallback.json --isolated
```

依序在 Windows 未啟動、已啟動、直接停止後執行，每次使用同一組樣本。報告的路徑以管理者限定的回應標頭為準，並顯示耗時及去除標點和空白後的字元錯誤率。吞吐量請另用 LOAD_TEST.md 的 asr 模式比較同一 WAV、同樣並行數，並在測試總機日誌確認有 Windows 承接。完成隔離測試後在該終端停止隔離程序。

Windows 也可用工作機的 Python 虛擬環境一次跑完。先確認隔離總機只有這台測試工作機可領件，並將本機工作機設定的 `host` 與 `DYLAN_TEST_URL` 指向同一個隔離總機。

```bash
python local-ai/worker_asr_check.py cases.json cycle acceptance.json --isolated --worker-config <本機工作機設定路徑>
```

這個模式先跑總機單機句組，啟動並等候這次的工作機，完成工作機句組後停止該子程序，立即重送第一筆，並把三段寫進同一份報告。若有一步失敗，報告會記錄停在哪一步，已啟動的工作機仍會結束。自訂 CUDA DLL 目錄可重複提供 `--cuda-bin`。

### 階段 2 翻譯隔離試跑

在隔離總機的 `config.json` 設 `"worker_chat": true`。Windows 的 `worker.json` 可加入 `"chat_backend":{"url":"http://127.0.0.1:48901","model":"qwen3-8b"}`；沒有這項設定時只宣告台語短句。測試用 llama-server 在 Windows 回送介面啟動，用 Qwen3-8B GGUF 並設定相同 model alias，確認 CUDA 圖層已載入。測試先以 `load_test.py translation` 或隔離 HTTP 測試確認原有 SSE 與 JSON，再進行相同樣本的兩機對照。

隔離版遠端翻譯的排隊、首段、整筆上限分別為 4、8、90 秒，有文字活動時租約延展最多 20 秒。切回總機時，已有翻譯優先於等待的錄音報告，總機近期已在跑的工作可以做完。翻譯排隊上限 8 筆、最多 6 秒。手機斷線在寫入 SSE 失敗時撤銷租約，尚未輸出時由首段時限收斂。Mac 短句仍維持既有獨立辨識路徑；混合負載的記憶體和優先順序須在正式啟用前驗收。

### 階段 3 文字報告與派工狀態隔離試跑

Windows 使用同一個本機模型後端。隔離總機設 `"worker_reports": true`，以既有 `/v1/jobs` 的 `X-Input: text` 送一段最多 4,000 bytes 的測試文字。等原 ID 返回 `done`、`purged=true`，核對原逐字稿和 `local-text|<模型>`。再讓同一工作機回失敗，從同 ID 確認總機接手。管理者可在 `/v1/health` 看 `workers` 及 `worker_dispatch`，一般裝置無這些欄位。隔離設定的 `worker_asr`、`worker_chat`、`worker_reports` 可各自關閉後重啟隔離總機，驗證回到本機。

音訊報告採 `"worker_audio_reports": true`。Mac 保留音檔、辨識與說話者標記，Windows 負責逐字稿的報告生成。長錄音的分段筆記和整合可各自派工，失敗的步驟由 Mac 生成。這樣能沿用現行語音模型與既有輸出格式，也減少跨機搬移音檔。跨機音訊驗收需使用真錄音與原格式，並驗證 Windows 離線後原音檔仍能由 Mac 完成及清理。

### Mac 單句 Breeze 隔離基準（2026-12-01）

`local-ai/breeze_isolated_check.py` 用暫存目錄和隨機回送埠，執行原有 `/v1/asr` 的本機路徑一次。啟動器跳過 LLM 與 FunASR 載入，Breeze 在第一次請求才載入。只從既有模型快取讀取，執行完即關閉隔離服務。報告包含逐字稿、HTTP 結果、ASR 與端到端毫秒數及程序峰值 RSS。首筆時間包含冷載入。macOS RSS 無法單獨代表整體模型記憶體，應同時記錄整機壓力與 Swap。

```bash
"$HOME/dylan-local/venv/bin/python" local-ai/breeze_isolated_check.py <台語樣本.wav>
```

使用與 Windows 驗收相同的 16 kHz 單聲道 16-bit PCM 台語 WAV。執行前先查整機資源，確認正式服務可同時容納另一份 Breeze。現在的 Mac 16 GiB，系統可用指標 35%、Swap 約 2.75 GiB、壓縮區約 7.57 GiB。這輪只用替身驗證原 HTTP handler 回 200/local 及保留逐字稿。真模型單句、回退與吞吐尚待可用資源的時段。

### 雙系統的 Ubuntu 工作子機（2026-12-01）

Ubuntu 是獨立工作子機 `ubuntu-3080`。在隔離 Mac 總機另登記同名身分並核發獨立工作機存取碼。雙系統共用實體 RTX，同一時間只會有一個系統在線，因此容量報告只計當時實際上線的系統。

Ubuntu 從自己的 checkout 執行 `bash local-ai/start_ubuntu_worker.sh`。啟動器使用 Ubuntu 使用者的 `${XDG_DATA_HOME:-~/.local/share}/dylan-worker-ubuntu/venv` 和 `${XDG_CONFIG_HOME:-~/.config}/dylan-worker-ubuntu/worker.json`。先在 Ubuntu 確認 `nvidia-smi` 正常，建立並驗證該虛擬環境的 Breeze CUDA 相依套件，再依序執行：

```bash
bash local-ai/start_ubuntu_worker.sh configure
bash local-ai/start_ubuntu_worker.sh check
bash local-ai/start_ubuntu_worker.sh run
```

若要啟用翻譯，在 Ubuntu 啟動自己的本機 CUDA llama-server，並於 Ubuntu 專用設定加入 `chat_backend.url` 與 `chat_backend.model`。Ubuntu 的首次驗收使用新身分，在隔離總機驗證一句台語和一句 SSE 翻譯，核對管理者路徑及工作機名稱，再做獨立負載測試。Windows 組態與既有工作機登記均維持原樣。

#### Ubuntu 推論引擎直測

在 Ubuntu 啟動一個監聽回送位址的 OpenAI 相容串流引擎。每次只跑一個引擎，使用相同模型版本、句組、輸出上限。記錄量化格式差異。執行：

```bash
python3 local-ai/ubuntu_engine_bench.py --url http://127.0.0.1:8000 \
  --model translator --samples samples.txt --duration 60 > ubuntu-engine.md
```

句組 UTF-8，每行一句。需要 API 存取碼時從本機環境變數 `DYLAN_ENGINE_TOKEN` 取用。工具暖機一筆後依序直打 8／16／24／32 並行，每級按成功筆計算首字與整句 P95，成功句／分以發送加收尾時間計算。每 250 毫秒採樣整張指定 GPU 的顯存，報告是觀測峰值，漏採樣的級別顯示空值。基準用純譯文及完整 SSE 結尾；各引擎先驗相同提示下的譯文品質。Mac 排隊、派工與取消由後續跨機測試量測。

### Breeze 跨請求微批次驗收

Windows 測試工作機以獨立設定跑 `asr_batch_size` 1／2／4，總槽維持 24。Mac 純調度開啟 `worker_asr_jobs`，保留同步 ASR。每級先跑 20 張同時送件的短句，再加 500 人每 40 秒固定錯峰翻譯。用相同句組比較收件 P95、觀測完成 P95、排空、逐字稿字元錯誤率、翻譯延遲與整卡顯存。使用至少兩段不同逐字稿，以便發現批次內結果對錯票。

沿用隔離環境變數 `DYLAN_TEST_URL` 和 `DYLAN_TEST_TOKEN`，執行 `python3 local-ai/asr_ticket_bench.py --cases cases.json`。工具每 100 毫秒開始一輪查詢，完成時間含觀測延遲，不回傳原音或逐字稿。實際批次大小與組批等待另由工作機量測。
