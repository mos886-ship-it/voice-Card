# OpenVoice V2 手機原型交接

以官方 myshell-ai/OpenVoice 程式 `74a1d147b17a8c3092dd5430504bd83ef6c7eb23` 為基準。原始權重由 [官方模型庫](https://huggingface.co/myshell-ai/OpenVoiceV2/tree/main/converter) 取 `converter/config.json` 與 `converter/checkpoint.pth`，下載後檢查 SHA-256。

| 檔案 | Bytes | SHA-256 |
|---|---:|---|
| config.json | 838 | 9dfff60350b8c63f2c664efd92a61b2516efb22671466960f0e5dfebd881fa47 |
| checkpoint.pth | 131320490 | 9652c27e92b6b2a91632590ac9962ef7ae2b712e5c5b7f4c34ec55ee2b37ab9e |

安裝 Python、PyTorch 2.8、NumPy、ONNX 1.19.1 與 ONNX Runtime 1.19.2，將官方 OpenVoice checkout 加到 PYTHONPATH，執行：

```sh
python tools/own_voice_openvoice_export.py config.json checkpoint.pth out
```

輸入以 22,050 Hz 單聲道 Float32 PCM 重採樣。STFT 使用 1024 點 periodic Hann、hop 256，先反射填充左、右各 384 samples，center=false、未正規化、單邊頻譜。輸出為 sqrt(real² + imag² + 1e-6)。輸入頻譜為 Float32 [1,513,frames]。ref_encoder 輸出 Float32 [1,256,1]。converter 接收頻譜、來源聲線與目標聲線（同一 shape），回傳 Float32 PCM [1,1,samples]；研究匯出固定 tau=0 便於數值比對，Mac 初測 tau=0.3。

共用聲線格式先用 256 個 little-endian Float32（原始 1,024 bytes），語音包需另帶版本、模型相容 ID 與雜湊。Mac 三語輸入採 Fold5 相同三句，分別用 Fred、Tingting、Yuna，目標用 Mac Kathy 合成「Hello. This is a voice preview for Dylan.」，輸出 16 kHz WAV 再轉到 22,050 Hz。皆為合成測資。Windows 可先重製等效合成聲線，跨機逐位元對照須使用同一份合成特徵，不把原始錄音、聲線、ONNX 或權重放進 Git。

Mac CPU 四執行緒、已備底音及特徵，英 0.382～0.435 秒、中 0.431～0.476 秒、韓 0.386～0.399 秒，程序峰值約 1.11 GiB。這是 PyTorch 轉換段，未包含系統 TTS 或裝置 App 啟動。iOS 同版 Qwen C++ 已連結 iOS arm64 16.0；OpenVoice iOS runtime、SwiftUI 殼、擴充、簽章與實機均待驗。

內測版 voice beta 0.2.0 build 2。共用流程為中英韓與可編輯文字、選合成測試聲線／本人聲線／已安裝離線系統音色、產生音檔、試聽、停止、本機最近結果與容量狀態。缺模型或聲線應明確顯示。整句為預設。Mac 僅可手動離線轉檔和製作分享包。S1 僅存放、授權及下載。勿產生 IPA、安裝實機或上架；實機安裝依當下對話授權。

## ONNX 實測

Mac ONNX Runtime CPU 與 PyTorch 對照，256、320 frames 的 ref encoder 與 converter 均通過；PCM 對應為 65,536、81,920 samples。動態長度、固定 batch 1。尚未在 Android/iOS runtime 執行。

| 匯出檔 | Bytes | SHA-256 |
|---|---:|---|
| converter.onnx | 128054876 | 880bca9272e5a89d309df4f92594159361ee952fffd32b08cf6032dcd1825379 |
| ref_encoder.onnx | 3258423 | 67394c9a957aab45dea9e645233b32865948dd58e9fcb9ffecd7a4ddb3e6bb7e |

未量化合計 131,313,299 bytes。不需 ONNX external data。不同 PyTorch／ONNX 工具版本的匯出位元組可不同；應各自驗證數值後產生發佈雜湊。合成 Kathy 特徵本機檔 SHA-256 為 af71eb459e0c14e7d0aa7a16c5f790ed919d191e2a470d91a3e1eeb627098527，尚未跨機傳送。

## iOS 內測殼

`bash ios/VoiceBeta/build-unsigned.sh /tmp/dylan-ios-voice-beta` 產生未簽章的獨立 App。已核對 arm64、iOS 16.0、版本 0.2.0（2）。目前可選中英韓、編輯或帶入固定測句，透過系統朗讀試聽、嘗試寫出本機 CAF、播放／分享最近結果及停止。本人聲線和合成測試聲線會顯示引擎未安裝。手機 OpenVoice runtime、模型匯入、系統音色擴充、本人錄音及 S1 均待接入。未在模擬器或實機跑此殼，未簽章、未做 IPA。

## 暫停交接

- 最近已建置的成品為未簽章的 `/tmp/dylan-ios-voice-beta/VoiceBeta.app`，可由前述腳本重建。編譯含系統音色 UI、CAF 匯出、播放／分享及停止。未在模擬器或裝置執行。
- Fold5 同源的 Qwen C++ `4562731`、GGML `eced84c8` 和二進位聲線修正，已在隔離目錄連結成 iOS arm64 CLI `/tmp/dylan-voice-ios-native/qwen3-tts-cli`（2,149,744 bytes），iOS 16.0，CPU 路徑、停用 Metal、CoreML、OpenMP、Accelerate 與 BLAS。CLI 未在手機執行。
- `ios/VoiceBeta/NativeVoice.swift` 是停止前保存的 WIP，尚未納入 App 建置或 UI。接手先修正 `qwen3_tts_load_models_with_name` 的判斷，C API 的 1 代表成功。再接 bridging header、靜態庫、模型與聲線匯入／驗證、工作狀態與停止機制，驗證輸出。現有程式只讀本機既有聲線，尚未接錄音、授權確認與聲線抽取。系統音色擴充、OpenVoice 手機推論與 S1 也未完成。
- 未簽章、未生成 IPA、未安裝 iPad 或 iPhone 13 Pro、未發布。編譯出 CLI 或測試殼均不能視為實機本人聲線通過。
