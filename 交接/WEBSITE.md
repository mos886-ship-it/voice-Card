# voiceAI 推廣網站 VPS 交接

2026-12-08 已上線。首頁目前顯示「voiceAI｜網站建置中」。正式推廣內容待提供。目前由 Nginx 直接提供靜態頁面。

| 項目 | 現況 |
|---|---|
| 正式網址 | [https://bluemagpie.app/](https://bluemagpie.app/) |
| DNS | Namecheap，根網域 A Record 的 Host 為 `@`，IPv4 為 VPS 的 IP（不寫進 repo；`Resolve-DnsName diasilx.de` 可查） |
| VPS | 共用 Hetzner `diasilx-vps` |
| 本機來源 | `D:\AI_RUN\voiceAI\bluemagpie.app\index.html` |
| VPS 網站目錄 | `/var/www/bluemagpie.app/html` |
| Nginx | `/etc/nginx/sites-available/bluemagpie.app`，由 `sites-enabled` 連結啟用 |
| HTTPS | Let's Encrypt，Certbot 管理。憑證到期日 2027-03-08，`snap.certbot.renew.timer` 已啟用 |

已驗證外部 IPv4 HTTPS 回傳 200、HTTP 回傳 301 並轉向 HTTPS、本機與 VPS 的首頁 SHA-256 相同。

## 更新首頁

1. 在 voiceAI 專案更新 `bluemagpie.app/index.html`，本機開啟確認版面。
2. 從專案根目錄上傳。沿用既有部署帳號和 SSH 金鑰。

```powershell
scp -o BatchMode=yes -o StrictHostKeyChecking=yes -i ~/.ssh/hetzner_diasilx ./bluemagpie.app/index.html root@diasilx.de:/root/bluemagpie-index.new.html
ssh -o BatchMode=yes -o StrictHostKeyChecking=yes -i ~/.ssh/hetzner_diasilx root@diasilx.de
```

3. 在 VPS 備份現行首頁，然後用同一目錄內的重新命名替換。靜態檔更新即時生效。

```bash
cd /var/www/bluemagpie.app/html &&
backup=$(mktemp /root/bluemagpie-index.XXXXXXXX.bak) &&
cp -p index.html "$backup" &&
install -m 0644 /root/bluemagpie-index.new.html .index.new &&
mv -f .index.new index.html &&
printf 'Backup: %s\n' "$backup"
```

4. 從工作站驗證 HTTP 轉址、HTTPS 與頁面內容。

```powershell
Resolve-DnsName bluemagpie.app -Type A
curl.exe -4 -fsSI http://bluemagpie.app/
curl.exe -4 -fsS https://bluemagpie.app/
```

## 復原與維護

- 頁面需要回復時，用發布時印出的備份檔替換步驟 3 的來源檔，或重新發布上一版原始檔。
- 調整站台設定後，先執行 `sudo nginx -t`，成功後執行 `sudo systemctl reload nginx`。
- 用 `sudo /snap/bin/certbot certificates` 檢查憑證，用 `systemctl list-timers snap.certbot.renew.timer` 檢查續期。
- 若工作站解析結果與 Namecheap 不一致，可加上 `--resolve bluemagpie.app:443:diasilx.de` 驗證來源站及憑證。
