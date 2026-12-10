# Dylan Host Admin · S1

S1 的本機 GTK 4 管理視窗。參考 macOS Dylan Host Admin 的狀態卡、模組總覽、重新整理與前景每 8 秒更新。使用 Ubuntu 的系統 Python 與 PyGObject，啟動不需 sudo 或管理頁存取碼。

```bash
/usr/bin/python3 linux/s1-admin/s1_admin_app.py
```

將程式封裝成單檔後，可在 S1 桌面使用：

```bash
bash linux/s1-admin/build.sh /path/to/Dylan-S1-Admin.pyz
/usr/bin/python3 /path/to/Dylan-S1-Admin.pyz
```

總覽使用本機 loopback 的免密碼管理摘要、systemd、`/proc` 及已掛載的磁碟。Mac AI 通道用 `GET /v1/health`，匿名 401 表示可達，模型狀態由 Mac 樣本提供。Redis、Kafka 和 TLS 續期卡片顯示各自 systemd 單元狀態。系統服務頁列運行和開機狀態。管理摘要失連時仍顯示本機探測。

「使用者」和「配對裝置」分頁支援搜尋及每頁 50 筆的唯讀名錄。使用者可看名稱、ID、狀態、配對裝置與最後上線；配對裝置可看名稱、ID、角色、配對方式和時間。名錄只在分頁開啟時讀取，不會寫入磁碟。

S1 管理員需在正式非 AI unit 設定 `DYLAN_S1_DIRECTORY_UID` 為核准的桌面 Linux UID，並設定 `RuntimeDirectory=dylan-s1-directory` 及 `RuntimeDirectoryMode=0711`。程式使用 Unix socket 的 `SO_PEERCRED` 核對 UID；網頁與 TCP 摘要維持原有資料範圍。空白設定會停用新 socket。正式啟用需重啟非 AI unit 一次。
