# 大D 新商店項目

2026-12-11 使用者確認兩平台的新商店識別碼為 `app.bluemagpie.chat`。商店網站使用 `https://bluemagpie.app`，新安裝的 App 預填 `https://chat.bluemagpie.app`。舊 `tw.dylan.wristai` 在原 Play 與 TestFlight 內測軌持續供現有測試者使用到測試結束。新 App 另行安裝，使用者可並存雙版本並重新配對。舊 App 的本機資料、私有金鑰與通知權限由各平台隔離。

## 商店帳戶與建置

- Play Console 建立新項目，暫名「大D」，正式顯示名稱待定，應用程式類型、免費，套件 `app.bluemagpie.chat`。由帳戶持有人確認開發者政策與出口法規聲明。在新 App 的商店設定填 `https://bluemagpie.app` 與使用者核准公開的客服信箱。以同一 Firebase 專案另註冊 Android 套件，保留舊註冊，將新 App 的值存到 Mac 簽章目錄的 `firebase.play.app.bluemagpie.chat.properties`。先確認新套件的 Play 簽署與 API 服務帳戶權限。
- Apple Developer 新增 `app.bluemagpie.chat`，並依 Xcode 專案簽出 Watch、Widget、廣播和通知擴充。註冊 `group.app.bluemagpie.chat` 及各 target 需要的權限，確認既有 APNs 金鑰可發新 Bundle ID 的一般與 VoIP topic。App Store Connect 新 App 的行銷網址用 `https://bluemagpie.app`。新 TestFlight 群組和邀請連結用新項目，舊項目原群組照常運作。
- 候選從新標籤在 Mac 用 `tools/store/release.sh <tag> --no-upload` 建置，Android 與 Wear 應為相同 application ID，iOS 封存檢查 Bundle ID 與 App 主機。新的 App Store Connect 記錄按 Bundle ID 查找。舊標籤仍按舊識別碼找商店與簽章設定。
- 首次上傳前先核對 HTTPS 主機、雙平台實機、簽章與套件識別碼，確認兩個新項目的內測組建可用。舊組建是否到期由各商店規則決定，原內測軌及群組保留。

## 通訊主機並行

保留既有 `store_links` 與舊 `/join#c=…`，原測試者仍會開舊 App。新 App 使用 `/join?edition=chat#c=…`，對應配置 `store_links_chat` 的 `play_optin`、`ios`，可選填 `play` 與 `play_group`。兩個新的測試加入連結必須可用，再設定這組值。它不影響舊邀請。App 內的新 Android／iOS 入口分別為 `dylan-play-chat`／`dylan-chat`。

主機按 iOS token 註冊的 App 識別碼選 APNs topic。既有 token 維持原 topic，Firebase 同一專案下可支援兩個 Android 套件。正式主機須將並行支援整合至現行 S1 資料與管理發行分支並驗證，避免用 App 開發基線取代正式 S1 程式。驗收需同時覆蓋舊版與新版的邀請、FCM、APNs 一般通知、VoIP 來電及跨版本聊天。
