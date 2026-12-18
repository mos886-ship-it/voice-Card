# 補齊 8 頁核對紀錄

Windows f94b，Android Compose，初次核對 main2 63d07723，2026-12-18 更新至 main2 140a8993。原稿取自交接包 index.html，SHA-256 為 0daa312311ad9dd627f5386a45bfd9c0753a5d8891af2922abdda65015c5b4e4。V2Visual8Test 在同一台隔離模擬器以 376 × 640 dp 依序渲染，左邊是原稿，右邊是 App。數字後綴代表向下捲動的 dp，end 是頁底。這是畫面比對，不能證明操作都能完成。

| 畫面與首次提交 | 本輪核對結果與差異 |
| --- | --- |
| [錄音明細](recdetail.png) ca66c4cc | 標記鍵已移回倍速鍵下一排。合成逐字稿有三位發言人，原稿四位。時間點寫入錄音目錄，點說話者名稱可改名。分享只預覽摘要。 |
| [錄音報告](record.png) 9e8f7689 | 標記鍵已恢復原稿色，調整波形間距。標記、暫停、繼續及結束都接錄音服務。字形和換行仍有細差。 |
| [飲食記錄](foodlog.png) 45af7d03 | 日期隨測試當日更新。缺鈉資料不標高鈉。份量以初次分析數值為基準換算，原始報告保留。 |
| [分析](foodanalysis.png) 03a14e1a | 使用既有 FoodWeek。測資有三天、目標 2000，原稿七天、目標 1800。晚餐提示顯示於當天建議欄，記餐或取消後收起。 |
| [拍照打卡](photo.png) 6f0ffd05 | 無照片時顯示空景，未填原稿示例牛肉麵。已接本機群組照片、藥袋文字、記分卡和活動照片確認。系統相機可忽略鏡頭偏好。貼佈告預設關閉，熱量另開。 |
| [即時翻譯](translate.png) 0412cd1f | 空對話不顯示示例譯文。台語辨識仍需大D的主機，無法照稿宣稱離線可用。客語及翻成台語已接主機翻譯請求，實際模型與譯文未驗。 |
| [翻譯設定](translatesettings.png) d0f65107 | 常用詞彙可新增更正。自動偵測、通話翻譯及視訊分屏改為可操作。開關讀裝置設定，與原稿示例值有別。 |
| [說話記錄](say.png) 5b871eea | 回復示例提示。依辨識器能力自動切換或手選國台客。分類可編輯並確認寫入本機，主機客語仍需手選。測資為會議內容，有別於原稿的用餐例句。 |

## 驗收界線

尚有字型、間距、動態資料、空狀態、開關預設和提示文案差異。線上服務未接入本輪群組分享。合成測試未涵蓋真實語音品質、相機、主機、裝置同步、匯出檔內容與 iOS。分支未發版。

## 各段並排圖

- 錄音明細　[頁首](recdetail.png) · [400](recdetail-400.png) · [800](recdetail-800.png) · [1200](recdetail-1200.png) · [頁底](recdetail-end.png)
- 錄音報告　[頁首](record.png) · [400](record-400.png) · [頁底](record-end.png)
- 飲食記錄　[頁首](foodlog.png) · [450](foodlog-450.png) · [900](foodlog-900.png) · [頁底](foodlog-end.png)
- 分析　[頁首](foodanalysis.png) · [450](foodanalysis-450.png) · [900](foodanalysis-900.png) · [頁底](foodanalysis-end.png)
- 拍照打卡　[頁首](photo.png) · [450](photo-450.png) · [800](photo-800.png) · [頁底](photo-end.png)
- 即時翻譯　[頁首](translate.png) · [400](translate-400.png) · [750](translate-750.png) · [頁底](translate-end.png)
- 翻譯設定　[頁首](translatesettings.png) · [500](translatesettings-500.png) · [1000](translatesettings-1000.png) · [1400](translatesettings-1400.png) · [頁底](translatesettings-end.png)
- 說話記錄　[頁首](say.png) · [450](say-450.png) · [800](say-800.png) · [頁底](say-end.png)
