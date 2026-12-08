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
