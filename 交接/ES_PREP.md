# 大D 西班牙語準備資料

2026-12-08｜Windows Codex｜供母語複核、介面本地化與聊天翻譯接手

以 d836fa6 為基線。Android 翻譯原始碼列有 es-ES、es-MX，iOS 偏好清單列有 es-ES。候選語言的實際辨識、翻譯和朗讀仍需逐平台驗證。共用介面字串目前 2,452 條，現有欄位是英文和韓文，本表是西班牙語介面的首批草案。

## 介面文案與複核清單

先採跨地區容易理解的西班牙語，按鈕採不定詞，內文需要稱呼時用 tú。保留 Dylan、Dylan Host 與動態欄位，例如 {0}。區域寫法先記錄，待母語使用者看過實際畫面再決定是否需要個別文案。

| 台灣繁中 | 西班牙語草案 | 畫面 |
|---|---|---|
| 今天／首頁／選單 | Hoy／Inicio／Menú | 首頁、圓弧 |
| 早安／午安／晚安 | Buenos días／Buenas tardes／Buenas noches | 首頁 |
| 今日記錄 | Registros de hoy | 首頁 |
| 上一層／回首頁 | Volver／Ir a inicio | 圓弧 |
| 錄音／錄音報告／逐字稿 | Grabar／Informe de grabación／Transcripción | 錄音 |
| 飲食記錄 | Registro de comidas | 首頁、飲食 |
| 對話／遠距對話 | Conversación／Conversación a distancia | 圓弧、對話 |
| 按住發話／放開送出 | Mantén pulsado para hablar／Suelta para enviar | 對講 |
| 即時翻譯／語音辨識 | Traducción en tiempo real／Reconocimiento de voz | 翻譯 |
| 原文／譯文／原聲 | Texto original／Traducción／Audio original | 翻譯 |
| 好友／加好友／邀請好友 | Amigos／Añadir amigos／Invitar a amigos | 好友 |
| 群組／建立群組／離開群組 | Grupo／Crear grupo／Salir del grupo | 聊天 |
| 掃描 QR 碼／我的 QR 碼 | Escanear código QR／Mi código QR | 好友 |
| 搜尋聊天記錄／輸入訊息 | Buscar en el chat／Escribe un mensaje | 聊天 |
| 送出／傳送中／已送出 | Enviar／Enviando／Enviado | 聊天 |
| 已送達／已讀／未讀 | Entregado／Leído／Sin leer | 聊天回執 |
| {0} 人已讀 | Leído por {0} | 群組回執 |
| 傳送失敗／重傳／取消傳送 | No se pudo enviar／Volver a enviar／Cancelar envío | 聊天 |
| 收回／已收回／刪除 | Retirar mensaje／Mensaje retirado／Eliminar | 聊天 |
| 回覆／複製／貼圖 | Responder／Copiar／Sticker | 聊天 |
| 語音訊息／唸出來 | Mensaje de voz／Leer en voz alta | 聊天 |
| 照片預覽／完整照片 | Vista previa／Foto completa | 照片 |
| 已收到預覽／已收到完整照片 | Vista previa recibida／Foto completa recibida | 照片回執 |
| 自動接收照片／下載完整照片 | Recibir fotos automáticamente／Descargar foto completa | 照片 |
| 拒絕接收／取消下載／存到相簿 | Rechazar／Cancelar descarga／Guardar en la galería | 照片 |
| 分享目前位置／分享即時位置 | Compartir ubicación actual／Compartir ubicación en tiempo real | 位置 |
| 語音通話／視訊通話 | Llamada de voz／Videollamada | 通話 |
| 接聽／拒接／掛斷 | Contestar／Rechazar／Colgar | 通話 |
| 切換鏡頭／靜音麥克風 | Cambiar de cámara／Silenciar micrófono | 視訊 |
| 字幕／請再說一次／請說慢一點 | Subtítulos／Repite, por favor／Habla más despacio, por favor | 視訊提案 |
| 設定／介面語言／西班牙語 | Ajustes／Idioma de la aplicación／Español | 設定 |
| 大D的主機／配對／已連線 | Dylan Host／Vincular／Conectado | 連線設定 |
| 儲存／取消／重試 | Guardar／Cancelar／Reintentar | 通用 |

母語複核先找西班牙、墨西哥各一位。優先核對 Añadir／Agregar、Ajustes／Configuración、móvil／celular、Retirar mensaje／Eliminar para todos，以及「遠距對話」是否明確。若拉美是主要使用場景，再加入其他國家的複核，尤其是 voseo 和地區口語。詞彙差異可保留在聊天譯意中。

## 聊天簡寫和翻譯測例

以下為候選解讀。像 xq 可代表 porque 或 por qué，整句語境會影響譯意。[RAE 即時通訊寫法說明](https://www.rae.es/sites/default/files/2023-05/Discurso%20de%20ingreso%20de%20Asuncion%20Gomez-Perez.pdf#page=84)

| 聊天原文（自寫） | 西班牙語判讀 | 自然繁中 |
|---|---|---|
| Avísame q ya llegaste. | Avísame que ya llegaste. | 你到了就跟我說。 |
| No pude entrar xq no tenía señal. | No pude entrar porque no tenía señal. | 我沒訊號，所以進不去。 |
| Xq no me llegó la foto? | ¿Por qué no me llegó la foto? | 為什麼我沒收到照片？ |
| T mando la foto x la tarde. | Te mando la foto por la tarde. | 我下午把照片傳給你。 |
| Nos vemos a las 6, xfa avísame. | Nos vemos a las 6, por favor, avísame. | 六點見，麻煩通知我一聲。 |
| Gracias, tkm ❤️ | Gracias, te quiero mucho ❤️ | 謝謝，好愛你 ❤️ |
| Jajaja, ya vi el video. | Jajaja, ya vi el video. | 哈哈哈，我看過那段影片了。 |
| che, ¿vos podés llamar? | 保留 vos、podés 與口語語氣 | 欸，你可以打過來嗎？ |
| ¡Órale! No me lo esperaba. | 此處是驚訝，其他語境也能表示同意或催促。 | 哇！我沒想到。 |

保留笑聲、表情、tú／vos 等語氣。地區詞要看上下文，例如 órale 有同意、催促或驚訝等用法。[ASALE 地區詞辭典](https://www.asale.org/damer/%C2%A1%C3%B3rale%21)

## 接手與驗收

1. 共用 TalkCore 的翻譯前處理，先從 xfa、tkm 等有明確語境的完整詞做候選。q、k、x、xq、pq、t 按句型分辨，模糊時保留。聊天的顯示、儲存、引用和搜尋仍用原文。
2. 增加反例與跨區測試。保護 Q3、型號 XQ-17、2 x 4、網址、@帳號、標籤；確認 ¿、¡、ñ、重音、大小寫、表情和數字。短訊「dale」「vale」「ahorita」由上下文決定語意，輸入語言不明時走原翻譯流程。
3. 介面若進入實作，先驗完整鍵數、佔位符與換行，再驗 Fold5 外螢幕和 iPad 的圓弧選單、照片回執與視訊控制。兩端同一候選版本交叉測；西語文字輸入、輸出、語音辨識和朗讀逐項記錄。
