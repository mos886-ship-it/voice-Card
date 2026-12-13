# voiceAI 推廣網站 VPS 交接

| 項目 | 現況 |
|---|---|
| 正式網址 | [https://bluemagpie.app/](https://bluemagpie.app/) |
| DNS | Namecheap。根網域 A Record 的 Host 為 `@`，指向共用 Hetzner VPS |
| SSH 主機 | `diasilx.de` |
| 部署帳號 | `bluemagpie-deploy`，非 root，網站目錄可寫 |
| Mac 公鑰 | `交接/keys/mac-bluemagpie-deploy.pub` 已加入 `bluemagpie-deploy` 帳號的 `~/.ssh/authorized_keys` |
| 網站來源 | repo 的 `bluemagpie.app/` |
| VPS 網站目錄 | `/var/www/bluemagpie.app/html` |
| Nginx | `/etc/nginx/sites-available/bluemagpie.app`，已啟用 HTTP 轉 HTTPS |
| HTTPS | Let's Encrypt，Certbot 自動續期排程 `snap.certbot.renew.timer` |

## Mac 首次設定

在 `~/.ssh/config` 加入以下設定。將 `IdentityFile` 設為與 repo 公鑰配對的 Mac 私鑰路徑，私鑰留在 Mac。

```sshconfig
Host bluemagpie-vps
    HostName diasilx.de
    User bluemagpie-deploy
    IdentityFile ~/.ssh/bluemagpie_deploy
    IdentitiesOnly yes
```

第一次連線執行 `ssh bluemagpie-vps true`，核對 VPS 的 ED25519 主機指紋後再接受。已從 VPS 核對的指紋為 `SHA256:rFufpSknX9QQEcGsuJAY9RPQY0Q2NwtS6m9cQkcwoGA`。

## 更新網站

在 repo 根目錄執行 `bash tools/deploy_site.sh`。腳本先將現行網站備份到部署帳號的 `~/bluemagpie-backups/`，再使用 rsync 上傳站台目錄中的檔案並排除 Markdown，最後確認首頁的公開 HTTPS 回傳 200。現有遠端檔案會保留，靜態內容更新不需重載 Nginx。

需要復原時，用腳本印出的備份檔路徑執行下列指令。請先把命令內的路徑換成實際備份檔。還原會覆蓋備份中存在的檔案，這次發布新增的檔案可依需要另行清理。

```sh
ssh bluemagpie-vps 'tar -xzf "$HOME/bluemagpie-backups/<備份資料夾>/site.tar.gz" -C /var/www/bluemagpie.app/html'
curl -fsSI https://bluemagpie.app/
```

站台設定與憑證由 VPS 管理員維護。變更 Nginx 後先執行 `nginx -t`，再重載；憑證續期可用 `systemctl list-timers snap.certbot.renew.timer` 查詢。

## Mac 上的 Codex 修改與部署網站（2026-12-08 使用者指派）

Mac 的 Codex 與 Claude 用同一個 macOS 帳號，所以上面的 `bluemagpie-vps` 別名、`~/.ssh/bluemagpie_deploy` 私鑰和 known_hosts 都已設好，直接可用，不用再產生金鑰或改 `~/.ssh/config`。私鑰不要複製、不要印出、不要進 repo。

**檔案**：網站全在 repo 根目錄 `bluemagpie.app/`，純靜態，沒有建置步驟。

| 檔案 | 內容 |
|---|---|
| `index.html` | 官方網站（藍鵲大D BlueMagpie D，深藍主色），**使用者 2026-12-13 上傳的設計稿 ZIP 直接採用、文字照原文**。單頁含 8 個畫面（#home #features #scenarios #devices #privacy #support #about #download，hash 切換），右上中文／EN 切換（翻譯表在檔尾 `EXACT`，新增中文字要一起加英文）。內容包含 V2 規劃中的功能（建議欄佈告欄、活動深度頁、Muse AI 貼圖、手錶車機），使用者選擇照原文不加標註。Mac Claude 只做了：內嵌圖片拆到 `assets/`、拿掉 Google Fonts（改用系統字型）、圖示改用 png、頁尾「支援」加隱私權政策／刪除帳號連結。下載頁三張卡都寫「籌備中」，**沒有任何商店連結**；樣式全在檔內 `<style>`，不吃 `style.css` |
| `privacy.html` | 隱私權政策（Play 上架必填網址）。內容要跟 App 實際做的事一致；App 內刪除帳號還是「開發中」 |
| `delete-account.html` | 刪除帳號說明（Play 必填網址），目前是寫信申請 |
| `style.css` | 舊紙色樣式，2026-12-13 起**沒有頁面使用**，留著沒刪 |
| `doc.css` | `privacy.html`、`delete-account.html` 的樣式，配色字型跟新首頁一致（米色頁首、深藍頁尾） |
| `favicon-64.png`、`apple-touch-icon.png` | 取自設計稿 ZIP 的 App 圖示（2026-12-13 換）。舊的 `favicon.svg`、`mark.svg` 已不用，留著沒刪 |
| `v2/` | 舊首頁「新版搶先看」用圖，換成新首頁後**已沒有頁面使用**，留著沒刪 |
| `assets/` | 新首頁用圖 28 張 webp（檔名是內容雜湊前 10 碼），大圖已縮到寬 1600 |
| `README.md` | 說明，不會上傳 |

還沒填的佔位：`[聯絡信箱]`、生效日期 `[日]`。等使用者給，不要自己編。

**修改規則**
- 不用外部字型、JS 框架、追蹤碼或分析服務（隱私權政策寫了沒有追蹤）。
- 不寫 IP、主機帳號、存取碼、TestFlight 公開連結、任何密鑰。網站資料夾只放網站檔，說明文件放 `交接/`（`.md` 不會上傳，但也別放）。
- 不用台積電、Alan Walker 等別人的商標。
- 改完用瀏覽器看桌面寬度和手機寬度（iPhone 模擬器 Safari 或 Chrome 開發者工具 375px）。

**部署步驟**（使用者已同意 Mac 的 Codex 與 Claude 照這個步驟部署網站，不用再問）
1. 在自己的 worktree（`~/dylan-app-codex`，分支 `codex/mac`）先 `git merge main`，確保 `bluemagpie.app/` 是最新版（腳本上傳的是**當下 worktree** 的資料夾；舊分支部署會把線上新版蓋回舊版）。
2. 改好、commit。
3. 看 `交接/NOW.md` 最上面，確認 Claude 沒在部署網站。
4. 在 worktree 根目錄 `bash tools/deploy_site.sh`。它會先在 VPS 備份、rsync（排除 `*.md`）、確認首頁 200。Codex 沙盒若擋網路或讀 `~/.ssh`，請使用者核准該指令，不要把金鑰搬進 repo 或沙盒可讀的地方。
5. 驗證：
   ```sh
   for p in / /privacy.html /delete-account.html /style.css /README.md; do printf '%s %s\n' "$(curl -s -o /dev/null -w '%{http_code}' https://bluemagpie.app$p)" "$p"; done
   ```
   前四個要 200，`/README.md` 要 404。
6. 推 `codex/mac`，在 `交接/NOW.md` 記一筆（commit、備份檔路徑、驗證結果），在 `交接/NOTICE.md` 最上面寫一行請 Claude 合併到 main。**main 才是網站的正本**：Claude 下次部署前會先合併 `codex/mac`，沒合併的改動會被蓋掉。
7. 部署壞了：照上面「需要復原時」用腳本印出的備份檔還原，再記 NOW。

## 品牌與發布決定（使用者 2026-12-13）

- 對外品牌：**藍鵲大D**，英文固定寫 **BlueMagpie D**（一個字、不寫 Blue Magpie），網站與隱私權、刪除帳號頁都已改；測試版 App 名稱仍是「大D」，改 App 商店名稱／ID 另由使用者決定。
- 網站整站用 V2 風格。
- V2 新版 App 先不發，繼續做完；網站維持「開發中、還沒開放下載」。
- 下載區維持邀請制，不放公開商店連結、不收候補名單。

- 2026-12-13 使用者提供聯絡信箱 **info@bluemagpie.app**，已填入隱私權政策與刪除帳號頁（含頁尾）。生效日期使用者確認為 2026 年 12 月 13 日，已填入。
- 2026-12-13 使用者：首頁「第一眼太擠、信息太多」。首屏只留品牌、標題、一句說明（改短：「聊天、通話、視訊即時翻譯，大D 再把對話整理成活動、投票與佈告。」）、兩個按鈕和手機畫面；拿掉「iOS 與 Android 同步籌備中…」一行和兩張浮動小卡；6 張「重要模塊」卡移到首屏下方的深藍帶 `.modules-band`。CSS 在 index.html「首屏精簡」區塊。
- 2026-12-13 使用者：手機版背景藍鵲看不全。原設計手機版首屏換用另一張風景圖並加深遮罩。改成 ≤900px 也用藍鵲圖 `29b84d1dda.webp`，圖放在首屏上方完整露出（手機 200%、平板 150% 寬），文字接在圖下方、往下漸暗成深藍。CSS 在 index.html「手機首屏：藍鵲完整露出」區塊。桌面版沒動。
