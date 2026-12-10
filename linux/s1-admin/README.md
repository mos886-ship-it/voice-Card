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

桌面版本提供唯讀狀態與彙總。使用者和配對裝置名錄、服務重啟及管理操作由既有授權工具負責。
