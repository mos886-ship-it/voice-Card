# 大D 主題套件規範（V2，格式 1）

> 怎麼做主題（步驟、顏色地圖、畫圖與打包建議、錯誤訊息）：看 `交接/V2主題製作指導/README.md`。

給想自己做主題的人：一個主題套件換掉大D V2 畫面的**顏色、圓角造型、選擇鈕、功能按鈕、字體、背景畫、圖示**。
規則寫在 talkcore（`ThemeFile.kt` 的 `ThemeFiles`、`ThemePackage`），Android 與之後的 iOS 用同一套檢查。

## 1. 套件長什麼樣

一個 zip 檔（建議檔名 `名稱.dylantheme.zip`）：

```
theme.json              必要：主題設定
background.webp         選用：背景圖（png、webp、jpg）
icons/contacts.svg      選用：要換的圖示（svg、png、webp），沒放的用內建藍鵲圖
icons/food.png
...
```

- 只收**最上層**或 **icons/** 底下的檔；檔名只能用英文字母、數字、`-`、`_`，1–40 字。有 `../`、絕對路徑、更深的資料夾，整個套件不收。
- 單檔最大 2 MB，全部（解壓後）最大 8 MB，最多 40 個檔。
- theme.json 有寫到的檔必須在套件裡；沒寫到的檔匯入時丟掉。
- 也可以只匯入一個 theme.json（沒有圖片的主題）。

## 2. theme.json

```json
{
  "format": 1,
  "id": "sakura",
  "name": "櫻花",
  "base": "paper",
  "colors": { "ground": "#FFF4F6", "sel": "#C2185B", "action": "#C2185B" },
  "dark": false,
  "serif": false,
  "radiusScale": 1.2,
  "radiusMax": null,
  "pillRadius": -1,
  "art": "none",
  "background": "background.webp",
  "iconTone": "warm",
  "icons": { "contacts": "icons/contacts.svg", "food": "icons/food.png" }
}
```

| 欄位 | 必要 | 說明 |
|---|---|---|
| `format` | 是 | 固定 `1` |
| `id` | 是 | 主題代號：小寫英文、數字、`-`、`_`，1–32 字。不能用內建代號。同代號再匯入會取代舊的 |
| `name` | 是 | 顯示名稱，1–30 字 |
| `base` | 否 | 底稿主題：`paper`（藍鵲紙本，預設）、`clear`（清晰）、`taiwan`（台灣）、`ukiyoe`（浮世繪）、`ink`（水墨）。**沒寫的欄位都照底稿** |
| `colors` | 否 | 要改的顏色，名稱見第 3 節；值是 `#RRGGBB` 或 `#AARRGGBB` |
| `dark` | 否 | 深色主題（外殼頁用深色元件、活動插畫亮暗對調） |
| `serif` | 否 | 全部文字用明體 |
| `radiusScale` | 否 | 圓角倍數 0–3（設計稿圓角 × 倍數） |
| `radiusMax` | 否 | 圓角上限 0–40 dp（方角木刻風用 2–4） |
| `pillRadius` | 否 | 選擇鈕圓角 0–40 dp；`-1`＝膠囊 |
| `art` | 否 | 內建背景畫：`none`、`taiwan_island`、`taiwan_wafer`、`taiwan_city`、`ukiyoe_geisha`、`ukiyoe_crane`、`ukiyoe_castle`、`ink_boat`、`ink_lotus`、`ink_shrimp` |
| `background` | 否 | 套件裡的背景圖檔名（優先於 `art`）。畫面上會淡淡鋪在頁底（淺色 30%、深色 45%），卡片蓋在上面；建議 1080×2400，重點放邊角與下方 |
| `iconTone` | 否 | 圖示濾色：`none`、`ink`（墨色）、`warm`（和紙暖色）、`bright`（深色底提亮）、`soft`（降飽和） |
| `icons` | 否 | 圖示名稱 → 套件裡的檔名（必須在 `icons/` 底下），名稱見第 4 節 |
| `scene` | 否 | 插畫顏色（活動儀表板插畫）：`darkL`、`lightL` 亮度範圍 0–1（暗＜亮）；`invert` 深色主題亮暗對調（夜景插畫不翻）；`satKeep` 保留飽和度 0–1；往色調 `tintHue`（0–360 度）、`tintSat`（0–1）拉 `tintMix`（0–1）。不寫＝照底稿主題。原色＝`{"darkL":0,"lightL":1,"satKeep":1,"tintMix":0}` |

不認得的欄位會略過（給之後的版本用）；格式不對時，畫面會顯示哪裡錯。

## 3. 顏色名稱

| 名稱 | 用在哪 | 藍鵲紙本 |
|---|---|---|
| `ground` | 頁底 | #F6EFDC |
| `inset` | 凹陷底（分段切換的軌道） | #EFE4C8 |
| `navy` | 主要文字 | #141C2D |
| `second` | 次要文字、沒選的選項字 | #22304A |
| `muted` | 說明字 | #525D6E |
| `gold` | 品牌金（Logo「大D」） | #B8860B |
| `cream` | 米白底（重點卡） | #FFF6DB |
| `blue` `red` `green` | 藍、紅（數字點）、綠 | #17779E #C62F3B #2E7D5B |
| `line` `darkLine` | 細線、外框線 | #C4B48C #A38F5F |
| `goldFrame` `blueFrame` `redFrame` `greenFrame` | 各色卡片外框 | #C79A1E #4E94B5 #CE5B64 #4E9A76 |
| `card` | 卡片底 | #FFFFFF |
| `sel` `onSel` | **選擇鈕**選中的底色、字色（今天／建議／佈告、單人／群組、膠囊選項、勾選框） | #141C2D #FFFFFF |
| `check` `onCheck` | 多選勾選鈕選中的底色、字色（沒寫＝跟 `sel`） | #2E7D5B #FFFFFF |
| `action` `onAction` | **功能按鈕**（主要動作鈕、發起活動）底色、字色 | #B8860B #FFFFFF |
| `shellInk` `shellAccent` `shellSoft` `shellBg` `shellNote` | 一般清單頁（設定、管理成員）的字、重點、次要按鈕底、頁底、說明字 | #123353 #006966 #E2F3F0 #F2F6FA #405A71 |
| `tagGold` `tagGoldText` `tagBlue` | 標籤底（金）、標籤字（金）、標籤底（藍） | #F1E2BC #7A5A06 #E1F0F5 |

活動儀表板插畫（騎乘、登山、高爾夫、球類、聚餐、回診）裡的顏色不能一個個指定，會依底稿主題自動換算色調。

## 4. 圖示名稱（23 個）

`bolt` `bulletin_board` `cat` `center` `chat` `contacts` `everyone` `flame` `food` `friends` `groups` `magpie` `meet_map` `mine` `photo` `recording_report` `records` `say` `star` `translate` `wheel` `watch` `car`

- 底部分頁：`contacts`（聯絡人）、`records`（記錄）、`center`（中間大D鈕）、`food`（飲食）、`mine`（我的）。
- 我的裝置：`watch`（手錶版大D）、`car`（車機版大D）。
- 大D鈕展開的動作：`say`、`photo`、`recording_report`、`translate` 等；佈告板：`bulletin_board`；單人／群組：`mine`、`everyone`。
- 建議正方形；svg 最清楚，png／webp 建議 192×192 以上、透明背景。
- 色調（`iconTone`）會套在所有圖示上，包括換掉的。
- `meet_map` 是集合點地圖底圖：只收 svg，橫式 `viewBox="0 0 640 360" preserveAspectRatio="none"`（拉伸填滿地圖框）；標記由 App 畫在固定位置。

## 5. 怎麼做一個主題

1. 大D → 我的 → 外觀主題，先選一個接近的內建主題，按「**匯出目前主題套件**」，得到一個含 theme.json 與全部 23 個圖示的 zip（範本）。
2. 解壓，改 theme.json 的 `id`、`name`、顏色；換掉想換的圖示（不換的可以刪掉，並把 `icons` 裡那一行拿掉）；要背景圖就放一張並寫 `background`。
3. 重新壓成 zip（theme.json 要在最上層，不要多包一層資料夾）。
4. 外觀主題 →「**匯入主題套件**」選這個 zip。成功就會換成它；不要了按「移除」，連檔案一起刪掉。

## 5a. 範例：櫻花

`交接/V2主題套件範例/sakura.dylantheme.zip`（2026-12-14 用 App 匯出的範本做成，已在模擬器用系統檔案選擇器實際匯入成功）：
櫻花粉色系、圓角 1.3 倍、21 個圖示（舊範本，沒有 watch、car）把藍鵲的藍換成櫻花粉、背景圖是一枝櫻花與落花（`make_sakura.py` 產生：`python make_sakura.py <解壓的範本資料夾> <輸出.zip>`）。
注意：活動儀表板插畫（騎乘、聚餐、登山…）的色調跟**底稿主題**走；櫻花以藍鵲紙本為底，所以插畫維持紙本原色，按鈕與重點色才換成粉色。

## 6. 版本與相容

- 格式版本 `format: 1`。之後加欄位不升版（舊 App 會略過不認得的欄位）；改變意義才升版，舊 App 會說「主題檔版本不支援」。
- 主題只改外觀，不碰任何資料、權限或網路。
- 匯入的主題存在 App 自己的資料夾（Android：`files/v2-themes/<代號>/`），設定存在 `v2-look`。
- iOS 版照同一份規範（目前暫停）。
