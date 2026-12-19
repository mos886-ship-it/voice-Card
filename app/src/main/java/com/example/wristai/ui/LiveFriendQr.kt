package com.example.wristai.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import org.json.JSONObject
import com.example.voiceai.talkcore.AccountServiceError
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 好友邀請連結（正式版網域；連結 7 天有效與舊連結立即失效等 A25 伺服器端點）。 */
private const val INVITE_BASE = "https://chat.bluemagpie.app/invite/"

private fun inviteLink(code: String): String = if (code.isBlank()) "" else INVITE_BASE + code

/** 從 QR 內容取出邀請碼：支援完整連結或純邀請碼。 */
internal fun inviteCodeFrom(raw: String): String {
    val s = raw.trim()
    val i = s.lastIndexOf("/invite/")
    return (if (i >= 0) s.substring(i + "/invite/".length) else s).trim().trimEnd('/').take(64)
}

private fun qrBitmap(text: String, size: Int = 720): Bitmap {
    val hints = mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val px = IntArray(size * size)
    for (y in 0 until size) for (x in 0 until size) px[y * size + x] = if (matrix[x, y]) 0xFF1F2A44.toInt() else 0xFFFFFFFF.toInt()
    bmp.setPixels(px, 0, size, 0, 0, size, size)
    return bmp
}

private fun shareToLineOrAny(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
    val line = Intent(send).setPackage("jp.naver.line.android")
    runCatching { context.startActivity(Intent.createChooser(line, "用 LINE 傳給朋友".tr)) }
        .onFailure { runCatching { context.startActivity(Intent.createChooser(send, "分享邀請連結".tr)) } }
}

/** 第十二個畫面：加好友（四種方式：掃描 QR／LINE 邀請卡／邀請連結／手機聯絡人）。A25：可撤銷 QR／連結 token、掃前預覽、聯絡人雜湊比對。 */
@Composable internal fun LiveAddFriend(open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var method by rememberSaveable { mutableStateOf("scan") }
    var linkUrl by remember { mutableStateOf("") }
    var linkExp by remember { mutableLongStateOf(0L) }
    var scanToken by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<JSONObject?>(null) }
    var scanErr by remember { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var matches by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var contactsChecked by remember { mutableStateOf(false) }
    fun serr(e: Exception): String = (e as? AccountServiceError)?.serverMessage?.takeIf { it.isNotBlank() } ?: "操作失敗，請稍後再試。".tr
    fun newLink() {
        if (busy) return
        busy = true; err = null; msg = null
        scope.launch {
            try {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                val r = withContext(Dispatchers.IO) { AccountClient.createFriendToken(secret, "link") }
                linkUrl = r.optString("url"); linkExp = r.optLong("expires_at")
            } catch (e: Exception) { err = serr(e) } finally { busy = false }
        }
    }
    fun accept(token: String) {
        if (busy || token.isBlank()) return
        busy = true; err = null; msg = null
        scope.launch {
            try {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                val r = withContext(Dispatchers.IO) { AccountClient.acceptFriendToken(secret, token) }
                val who = r.optString("contact")
                msg = "已加為好友".tr + (if (who.isNotBlank()) " · " + (preview?.optString("name")?.ifBlank { who } ?: who) else "")
                scanToken = ""; preview = null; scanErr = null
            } catch (e: Exception) { err = serr(e) } finally { busy = false }
        }
    }
    // 掃到 QR 後先向 S1 預覽邀請者是誰與狀態（A25）
    LaunchedEffect(scanToken) {
        preview = null; err = null
        if (scanToken.isBlank()) return@LaunchedEffect
        runCatching {
            val secret = AccountStore.deviceSecret(context)
            preview = withContext(Dispatchers.IO) { AccountClient.friendTokenPreview(secret, scanToken) }
        }.onFailure { scanErr = (it as? AccountServiceError)?.serverMessage?.takeIf { m -> m.isNotBlank() } ?: "找不到這個邀請，請確認邀請碼。".tr }
    }
    // 手機聯絡人：授權後讀電話號碼 → 正規化 E.164 → sha256 → POST contacts/match（不上傳原始電話）
    val askContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) { err = "沒有聯絡人權限，無法比對。".tr; return@rememberLauncherForActivityResult }
        scope.launch {
            busy = true; err = null; msg = null
            try {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                val hashes = withContext(Dispatchers.IO) {
                    val out = linkedSetOf<String>()
                    val md = java.security.MessageDigest.getInstance("SHA-256")
                    val proj = arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, proj, null, null, null)?.use { c ->
                        while (c.moveToNext() && out.size < 1000) {
                            val norm = toE164(c.getString(0))
                            if (norm != null) out.add(md.digest(norm.toByteArray()).joinToString("") { "%02x".format(it) })
                        }
                    }
                    out.toList()
                }
                val r = withContext(Dispatchers.IO) { AccountClient.contactsMatch(secret, hashes) }
                val arr = r.optJSONArray("matches")
                matches = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                    val o = arr?.optJSONObject(i) ?: return@mapNotNull null
                    o.optString("contact") to o.optString("name").ifBlank { o.optString("contact") }
                }
                contactsChecked = true
            } catch (e: Exception) { err = (e as? AccountServiceError)?.serverMessage?.takeIf { it.isNotBlank() } ?: "比對失敗，請稍後再試。".tr } finally { busy = false }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackFriend { open("friends") }
            Spacer(Modifier.width(8.dp))
            Head("加好友".tr)
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(Paper.pill).background(Paper.gold.copy(alpha = .18f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Label("30 秒完成".tr, 12.5f, Paper.gold, 800, 18f)
            }
        }
        Note("選一種方式就好。對方按「接受」才成為好友；加好友只是能一對一對話、通話、受邀進好友群或活動團，你的飲食、健康、記錄不會被看到。".tr)
        val methods = listOf(
            Triple("scan", "▦ 掃描 QR", "朋友在身邊，掃他的 QR"),
            Triple("line", "💬 LINE 邀請", "邀請卡送到 LINE，先預覽再加入"),
            Triple("link", "⛓ 邀請連結", "複製連結，貼到任何地方"),
            Triple("contacts", "👥 手機聯絡人", "找已在大D的聯絡人"),
        )
        for (row in methods.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (k, title, sub) ->
                    val on = method == k
                    Column(Modifier.weight(1f).clip(Paper.round(16.dp))
                        .background(if (on) Paper.sel else Paper.card, Paper.round(16.dp))
                        .border(1.5.dp, if (on) Paper.gold else Paper.line, Paper.round(16.dp))
                        .touch("addMethod:$k") { method = k; scanErr = null; msg = null; err = null }
                        .padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Label(title, 14.5f, if (on) Paper.onSel else Paper.navy, 900, 20f, literal = true)
                        Label(sub, 12f, if (on) Paper.onSel else Paper.muted, 500, 17f, literal = true)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        when (method) {
            "scan" -> Panel {
                Label("把朋友的 QR 放進框裡".tr, 16f, Paper.navy, 900, 22f)
                Note("掃到先看是誰，你確認才送出邀請，不會掃了就直接加。朋友的 QR 在他的「聊天 › 好友 › 我的 QR」。".tr)
                Act(if (scanning) "掃描中…".tr else "▦ " + "掃描 QR".tr, true) {
                    if (scanning) return@Act
                    val ctx = context.applicationContext
                    if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(ctx) != ConnectionResult.SUCCESS) {
                        scanErr = "請確認手機有 Google Play 服務".tr; return@Act
                    }
                    scanning = true; scanErr = null; scanToken = ""; preview = null; msg = null
                    val options = GmsBarcodeScannerOptions.Builder()
                        .setBarcodeFormats(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE).build()
                    GmsBarcodeScanning.getClient(ctx, options).startScan()
                        .addOnSuccessListener { b -> scanToken = inviteCodeFrom(b.rawValue.orEmpty()) }
                        .addOnFailureListener { scanErr = "沒掃到 QR，再試一次。".tr }
                        .addOnCompleteListener { scanning = false }
                }
                scanErr?.let { Note(it) }
                preview?.let { pv ->
                    val name = pv.optString("name").ifBlank { pv.optString("contact") }
                    val status = pv.optString("status")
                    Row(Modifier.fillMaxWidth().clip(Paper.round(14.dp)).background(Paper.card, Paper.round(14.dp))
                        .border(1.dp, Paper.line, Paper.round(14.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Paper.sel, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                            Label(name.take(1), 16f, Paper.onSel, 900, 22f, literal = true)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Label(name, 15f, Paper.navy, 800, 21f, literal = true)
                            Label(when (status) {
                                "ok" -> "已在大D · 按下面確認就送出好友邀請".tr
                                "paused" -> "對方已暫停讓人加好友".tr
                                "expired" -> "邀請已過期或已失效".tr
                                "used" -> "不能加自己為好友".tr
                                else -> "找不到這個邀請，請確認邀請碼。".tr
                            }, 12.5f, Paper.muted, 500, 18f)
                        }
                    }
                    if (status == "ok") Act(if (busy) "處理中…".tr else "送出好友邀請給{0}".trf(name), true) { accept(scanToken) }
                }
                Act("反過來：讓朋友掃我的 QR ›".tr) { open("myQrLive") }
            }
            "line" -> Panel {
                Box(Modifier.clip(Paper.pill).background(Paper.card, Paper.pill).border(1.dp, Paper.line, Paper.pill).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Label("LINE 是觸及通道".tr, 12.5f, Paper.navy, 700, 18f)
                }
                Label("邀請卡先預覽，再加入".tr, 16f, Paper.navy, 900, 22f)
                Note("邀請卡送到 LINE，對方點開先看是誰邀請、加好友能做什麼，按接受才成立；還沒裝大D的人，點開會先帶去下載。不跟 LINE 搶聊天。".tr)
                Box(Modifier.fillMaxWidth().clip(Paper.round(14.dp)).background(Paper.sel.copy(alpha = .45f), Paper.round(14.dp))
                    .border(1.dp, Paper.line, Paper.round(14.dp)).padding(12.dp)) {
                    Column {
                        Label("🦉 Dylan " + "邀請你加藍鵲大D好友".tr, 14.5f, Paper.navy, 800, 21f, literal = true)
                        Label("家人與生活的 AI 助手 · 一對一對話、通話即時翻譯".tr, 12.5f, Paper.muted, 500, 18f)
                    }
                }
                Act(if (busy) "處理中…".tr else "💬 " + "選 LINE 好友送出".tr, true) {
                    if (linkUrl.isBlank()) {
                        busy = true
                        scope.launch {
                            try {
                                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                                val r = withContext(Dispatchers.IO) { AccountClient.createFriendToken(secret, "link") }
                                linkUrl = r.optString("url"); linkExp = r.optLong("expires_at")
                                shareToLineOrAny(context, "Dylan " + "邀請你加藍鵲大D好友".tr + " → " + linkUrl)
                            } catch (e: Exception) { err = serr(e) } finally { busy = false }
                        }
                    } else shareToLineOrAny(context, "Dylan " + "邀請你加藍鵲大D好友".tr + " → " + linkUrl)
                }
            }
            "link" -> Panel {
                Label("我的邀請連結".tr, 16f, Paper.navy, 900, 22f)
                Note("貼給朋友，點開先預覽、按接受才成為好友。連結 7 天有效；重新產生後，舊連結立刻失效。".tr)
                Box(Modifier.fillMaxWidth().clip(Paper.round(14.dp)).background(Paper.card, Paper.round(14.dp))
                    .border(1.dp, Paper.line, Paper.round(14.dp)).padding(12.dp)) {
                    Column {
                        Label(if (linkUrl.isBlank()) "按「產生連結」取得你的邀請連結".tr else linkUrl, 14f, Paper.navy, 700, 21f, literal = true)
                        if (linkExp > 0) Label("7 天有效 · 至 ".tr + fmtAt(linkExp), 12.5f, Paper.muted, 500, 18f, literal = true)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperPill(if (linkUrl.isBlank()) "產生連結".tr else "複製連結".tr, small = true) {
                        if (linkUrl.isBlank()) newLink() else {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("invite", linkUrl))
                            msg = "已複製邀請連結".tr
                        }
                    }
                    PaperPill("重新產生".tr, small = true) {
                        if (busy) return@PaperPill
                        busy = true; msg = null; err = null
                        scope.launch {
                            try {
                                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                                val r = withContext(Dispatchers.IO) { AccountClient.createFriendToken(secret, "link") }
                                linkUrl = r.optString("url"); linkExp = r.optLong("expires_at")
                                msg = "已重新產生連結，舊連結立刻失效".tr
                            } catch (e: Exception) { err = serr(e) } finally { busy = false }
                        }
                    }
                }
            }
            else -> Panel {
                Label("從手機聯絡人找".tr, 16f, Paper.navy, 900, 22f)
                Note("只用來比對誰已經在大D，不會自動邀請任何人；要邀請誰，你一筆一筆自己按。".tr)
                Act(if (busy) "比對中…".tr else "👥 " + "授權讀取聯絡人".tr, true) {
                    if (busy) return@Act
                    if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                        askContacts.launch(android.Manifest.permission.READ_CONTACTS)
                    } else askContacts.launch(android.Manifest.permission.READ_CONTACTS)
                }
                if (contactsChecked) {
                    if (matches.isEmpty()) Note("目前沒有比對到已在大D的聯絡人（S1 尚未有電話綁定，之後有電話綁定才比得到）。".tr)
                    else matches.forEach { (contact, name) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label(name, 14.5f, Paper.navy, 700, 21f, literal = true, modifier = Modifier.weight(1f))
                            PaperPill("邀請".tr, small = true) {
                                msg = "從系統邀請（S1 目前沒有以聯絡人直接送邀請的端點；請用 QR 或邀請連結）。".tr
                            }
                        }
                    }
                }
            }
        }
        msg?.let { Note(it) }
        err?.let { Note(it) }
    }
}

/** 第十三個畫面：我的 QR（A25 伺服器 token：10 分鐘有效、重新產生撤銷舊的、暫停讓人掃我）。 */
@Composable internal fun LiveMyQr(open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var expiresAt by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val name = remember { context.getSharedPreferences("wristai_settings", 0).getString("talk_name", null).orEmpty().ifBlank { "Dylan" } }
    fun rotate() {
        if (busy) return
        busy = true; err = null; msg = null
        scope.launch {
            try {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                val r = withContext(Dispatchers.IO) { AccountClient.createFriendToken(secret, "qr") }
                url = r.optString("url"); expiresAt = r.optLong("expires_at")
            } catch (e: Exception) { err = (e as? AccountServiceError)?.serverMessage?.takeIf { it.isNotBlank() } ?: "產生 QR 失敗，請稍後再試。".tr } finally { busy = false }
        }
    }
    LaunchedEffect(Unit) { rotate() }
    LaunchedEffect(url) {
        while (url.isNotBlank()) {
            delay(1_000)
            now = System.currentTimeMillis()
            if (expiresAt > 0 && now >= expiresAt && !busy) rotate()
        }
    }
    val left = ((expiresAt - now) / 1000).coerceAtLeast(0)
    val mmss = "%d:%02d".format(left / 60, left % 60)
    val bmp = remember(url) { if (url.isBlank()) null else qrBitmap(url) }
    fun setPaused(p: Boolean) {
        if (busy) return
        busy = true; err = null; msg = null
        scope.launch {
            try {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                val r = withContext(Dispatchers.IO) { AccountClient.pauseFriendTokens(secret, p) }
                paused = r.optBoolean("paused", p)
            } catch (e: Exception) { err = (e as? AccountServiceError)?.serverMessage?.takeIf { it.isNotBlank() } ?: "操作失敗，請稍後再試。".tr } finally { busy = false }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackFriend { open("friends") }
            Spacer(Modifier.width(8.dp))
            Head("我的 QR".tr)
        }
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("讓朋友掃我".tr, 14f, Paper.muted, 700, 20f)
                Spacer(Modifier.weight(1f))
                Label("‹ " + "聊天 › 好友".tr, 13f, Paper.muted, 500, 19f, literal = true)
            }
            Label(name, 22f, Paper.navy, 900, 28f, serif = true, literal = true)
            Label("用藍鵲大D加我好友".tr, 14f, Paper.second, 500, 21f)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (bmp != null) {
                    Box(Modifier.clip(RoundedCornerShape(18.dp)).background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(18.dp))
                        .border(1.dp, Paper.line, RoundedCornerShape(18.dp)).padding(12.dp)) {
                        Image(bmp.asImageBitmap(), contentDescription = "我的 QR".tr, modifier = Modifier.size(232.dp))
                        if (paused) Box(Modifier.matchParentSize().clip(RoundedCornerShape(18.dp)).background(Paper.navy.copy(alpha = .72f)), contentAlignment = Alignment.Center) {
                            Label("已暫停讓人掃我".tr, 15f, Paper.card, 900, 22f, literal = true)
                        }
                    }
                } else Box(Modifier.size(232.dp).clip(RoundedCornerShape(18.dp)).background(Paper.card, RoundedCornerShape(18.dp))
                    .border(1.dp, Paper.line, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                    Label(if (busy) "產生中…".tr else "尚未產生".tr, 14f, Paper.muted, 600, 20f)
                }
            }
            Spacer(Modifier.height(6.dp))
            Label(if (paused) "已暫停讓人掃我".tr + " · " + "打開下方開關就能再掃".tr
                else "此 QR 10 分鐘內有效 · 剩 {0}".trf(mmss), 14f, Paper.navy, 700, 20f)
            Note("朋友掃了先看到你的名字，按接受才成為好友；不會看到你的飲食、健康與記錄。".tr)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperPill(if (busy) "產生中…".tr else "重新產生 QR".tr, small = true) { rotate() }
                PaperPill("儲存 QR 圖片".tr, small = true) { bmp?.let { b ->
                    runCatching { saveQrToGallery(context, b, name) }.onSuccess { msg = "已儲存 QR 圖片到相簿".tr }.onFailure { err = "儲存失敗，請稍後再試。".tr }
                } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperPill("用 LINE 傳給朋友".tr, small = true) { if (url.isNotBlank()) shareToLineOrAny(context, name + " " + "用藍鵲大D加我好友".tr + " → " + url) }
                PaperPill(if (paused) "打開讓人掃我".tr else "暫停讓人掃我".tr, on = paused, small = true) { setPaused(!paused) }
            }
            Note("QR 被截圖轉傳也不怕：暫停後掃了不成立（伺服器已暫停這張 QR）；按「重新產生 QR」舊 QR 立刻失效。".tr)
        }
        msg?.let { Note(it) }
        err?.let { Note(it) }
        Act("我要掃朋友的 QR ›".tr) { open("addFriendLive") }
    }
}

/** 台灣手機 09XXXXXXXX → +8869XXXXXXXX；其他有國碼的 + 開頭照留；其餘 null。 */
private fun toE164(raw: String?): String? {
    val d = raw.orEmpty().filter { it.isDigit() || it == '+' }
    if (d.isEmpty()) return null
    if (d.startsWith("+")) return "+" + d.drop(1).filter { it.isDigit() }.takeIf { it.length in 8..15 }
    val digits = d.filter { it.isDigit() }
    if (digits.startsWith("09") && digits.length == 10) return "+886" + digits.drop(1)
    if (digits.startsWith("886") && digits.length in 11..12) return "+" + digits
    if (digits.startsWith("0") && digits.length in 9..10) return "+886" + digits.drop(1)
    return null
}

private fun saveQrToGallery(context: Context, bmp: Bitmap, name: String): Uri? {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "dylan_qr_${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Dylan")
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("no media uri")
    context.contentResolver.openOutputStream(uri)?.use { o -> bmp.compress(Bitmap.CompressFormat.PNG, 100, o) } ?: error("no stream")
    return uri
}
