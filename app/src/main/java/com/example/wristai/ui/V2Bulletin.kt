package com.example.wristai.ui
import androidx.compose.ui.draw.clip

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.TalkGroup
import com.example.voiceai.talkcore.TalkMsg
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import com.example.wristai.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * EMA（預覽 data-screen="bulletin"；取代舊 LivePhotoBoard 在大D帳號模式的空白頁）。
 * 真資料來源（S1 目前沒有EMA端點 A34，先彙整群組裡真的有的東西）：
 *  1. 群組活動（GET /v1/talk/groups/<gid>/events）→ 卡片（種類 emoji、標題、時間、地點、主辦）。
 *  2. 群組對話裡的「美食分享打卡」文字卡（飲食頁分享打卡貼進群組的「🍜 … — 大D 飲食紀錄」，含前一張照片）→ 🍜 美食打卡卡片。
 * 群組篩選（全部群組／各群組／👥 好友群／活動團 ›）；貼文卡有「進群組 ›」與「🔒 只有{群}成員看得到」。
 * 置頂公告區：S1 還沒有，空的時候如實寫「目前沒有置頂公告」。
 */
@Composable internal fun BulletinPage(open: (String) -> Unit) {
    val context = LocalContext.current
    val account = AccountStore.contact(context).orEmpty()
    var tick by remember { mutableIntStateOf(0) }
    var groups by remember { mutableStateOf(listOf<TalkGroup>()) }
    var loading by remember { mutableStateOf(true) }
    var filter by remember { mutableStateOf("") }      // "" ＝全部群組
    var posts by remember { mutableStateOf(listOf<BulPost>()) }
    val today = LocalDate.now()

    LaunchedEffect(tick) {
        if (account.isBlank()) { loading = false; return@LaunchedEffect }
        val sec = AccountStore.deviceSecret(context)
        runCatching { AccountGroupsStore.refresh(context) }
        val gs = AccountGroupsStore.active(account)
        val out = mutableListOf<BulPost>()
        if (sec != null) {
            for (g in gs) {
                // 1) 群組活動
                val evs = withContext(Dispatchers.IO) { runCatching { AccountClient.groupEvents(sec, g.id) }.getOrNull() } ?: JSONArray()
                for (i in 0 until evs.length()) {
                    val e = evs.optJSONObject(i) ?: continue
                    if (e.optString("status") == "cancelled") continue
                    val at = e.optLong("at").takeIf { it > 0 } ?: 0L
                    val pl = e.optJSONObject("place")?.optString("name").orEmpty()
                    val host = e.optString("host")
                    val hostName = g.members.firstOrNull { it.id == host }?.name?.ifBlank { null } ?: if (host == account) "你".tr else host
                    val body = buildList {
                        add(eventSampleLabel(e.optString("sample")))
                        if (at > 0) add(fmtAt(at))
                        if (pl.isNotBlank()) add(pl)
                        add("主辦：{0}".trf(hostName.ifBlank { "群組成員".tr }))
                    }.joinToString(" · ")
                    out += BulPost(at.takeIf { it > 0 } ?: System.currentTimeMillis(), g.id, g.name.ifBlank { "群組".tr }, g.isTeam,
                        hostName.ifBlank { "群組成員".tr }, "event", eventSampleEmoji(e.optString("sample")),
                        e.optString("title").ifBlank { "活動".tr }, body, null, pl.takeIf { it.isNotBlank() })
                }
                // 2) 群組對話裡的美食分享打卡（我們自己的分享文字卡 + 前一張照片）
                val msgs: List<TalkMsg> = withContext(Dispatchers.IO) { runCatching { AccountClient.talkGroupPoll(sec, g.id, 0, 0).second }.getOrNull() }.orEmpty()
                val bySeq = msgs.associateBy { it.seq }
                msgs.filter { it.kind == "text" && (it.text ?: "").contains("大D 飲食紀錄".tr) }.forEach { m ->
                    val lines = (m.text ?: "").lines().map { it.trim() }.filter { it.isNotBlank() }
                    if (lines.isEmpty()) return@forEach
                    val title = lines[0].removePrefix("🍜").trim().ifBlank { "美食打卡".tr }
                    val body = lines.drop(1).filter { !it.startsWith("—") }.joinToString("\n")
                    val prev = bySeq[m.seq - 1]
                    val photo = prev?.takeIf { it.kind == "photo" && it.from == m.from && (m.at - it.at) in 0..60_000 }?.mediaId
                    out += BulPost(m.at, g.id, g.name.ifBlank { "群組".tr }, g.isTeam,
                        g.members.firstOrNull { it.id == m.from }?.name?.ifBlank { null } ?: (if (m.from == account) "你".tr else m.from),
                        "food", "🍜", title, body, photo, null)
                }
            }
        }
        posts = out
        groups = gs
        loading = false
    }
    LaunchedEffect(Unit) { while (true) { delay(20_000); tick++ } }

    val shown = posts.filter { filter.isBlank() || it.gid == filter }.sortedByDescending { it.at }.take(40)

    // 自己可捲（V2Today 直接放進 Box，沒有外層捲動；2026-12-20 Dylan：EMA下方無法上下滑）
    Column(Modifier.fillMaxWidth().testTag("bulletinPage").verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DailyTitle("‹ " + "返回".tr, R.raw.v2_bulletin_board, "EMA".tr, "群組成員可見".tr, onBack = { open("back") }, iconSlot = { EmaIcon(42.dp) })
        DP("大家分享都貼在這裡。不是公開牆——每個群組有自己的EMA，只有成員看得到；這一頁彙整你加入的群組。".tr)
        // 群組篩選
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DTog("全部群組".tr, on = filter.isBlank(), tag = "bul:group:all", minWidth = 0f) { filter = "" }
            groups.forEach { g -> DTog(g.name.ifBlank { "群組".tr }, on = filter == g.id, tag = "bul:group:${g.id}", minWidth = 0f) { filter = g.id } }
            DTog("👥 " + "好友群／活動團 ›".tr, tag = "bul:groups", minWidth = 0f) { open("friends") }
        }
        // 📌 置頂公告區
        val pinnedPost = shown.firstOrNull { it.kind == "event" }
        DCard(tag = "bul:pinned") {
            DH4("📌 " + "置頂公告區".tr)
            if (pinnedPost == null) DP("目前沒有置頂公告（S1 還沒有EMA置頂 API；群組活動會出現在下面貼文）。".tr)
            else PinnedCard(pinnedPost, open)
        }
        val feed = shown.filter { it != pinnedPost }
        // 大家的貼文
        Label("大家的貼文".tr, 15f, Daily.navy, 900, 21f, modifier = Modifier.padding(top = 2.dp))
        if (loading) DCard(tag = "bul:loading") { DP("讀取中…".tr) }
        if (!loading && feed.isEmpty()) DCard(tag = "bul:empty") {
            DH4("還沒有貼文".tr)
            DP("群組裡的活動，或飲食頁分享打卡貼到群組對話的美食，會出現在這裡。".tr)
            DActionButton("🍱 " + "去飲食頁分享打卡".tr, "bul:goFood", tone = 0, Modifier.padding(top = 8.dp)) { open("food") }
        }
        feed.forEach { p -> PostCard(p, open) }
        DCard(tag = "bul:compose") {
            DH4("＋ " + "貼上EMA".tr)
            DP("貼之前先選群組與公開範圍；想讓群外朋友看，再送 LINE。".tr)
            DP("S1 還沒有群組EMA端點（A34）：現在在飲食頁分享打卡會貼進群組對話，EMA已把它們整理在這裡。".tr)
            DActionButton("🍱 " + "去飲食頁分享打卡".tr, "bul:composeFood", tone = 0, Modifier.padding(top = 8.dp)) { open("food") }
        }
        Spacer(Modifier.height(4.dp))
    }
}

internal data class BulPost(val at: Long, val gid: String, val group: String, val team: Boolean, val by: String,
                              val kind: String, val icon: String, val title: String, val body: String, val photo: String?, val place: String?)

/** 貼文卡：頭像（名字第一個字）＋名字＋群組·相對時間、種類標籤、標題、內文、照片（有才畫）、
 *  底部「進群組 ›」＋鎖頭「只有{群}成員看得到」。 */
@Composable private fun PostCard(p: BulPost, open: (String) -> Unit) {
    DCard(tag = "bul:post:${p.kind}:${p.at}") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(Modifier.size(34.dp).background(tintOfBul(p.by), CircleShape), contentAlignment = Alignment.Center) {
                Label(p.by.trim().take(1).ifBlank { "友" }, 14f, Daily.card, 900, 18f, literal = true)
            }
            Column(Modifier.weight(1f)) {
                Label(p.by, 14.6f, Daily.navy, 900, 20f, maxLines = 1)
                Label(p.group + " · " + relTime(p.at), 12.2f, Daily.muted, 600, 17f, literal = true, maxLines = 1)
            }
            Label((if (p.kind == "food") "🍜 " else p.icon + " ") + if (p.kind == "food") "美食打卡".tr else "活動".tr, 11.8f, if (p.kind == "food") Daily.goldText else Daily.azure, 900, 17f)
        }
        Label(p.title, 17f, Daily.navy, 900, 24f, maxLines = 2, modifier = Modifier.padding(top = 8.dp))
        if (p.body.isNotBlank()) Label(p.body, 13.6f, Daily.navy2, 500, 21f, modifier = Modifier.padding(top = 4.dp))
        if (p.photo != null) Box(Modifier.padding(top = 8.dp)) { EventPhotoThumb(p.gid, p.photo) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("🔒 " + "只有{0}成員看得到".trf(p.group), 11.8f, Daily.muted, 600, 17f, modifier = Modifier.weight(1f))
            if (p.place != null) Label("地點有公開".tr, 11.8f, Daily.azure, 700, 17f)
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DTog((if (p.team) "進活動團 ›".tr else "進群組 ›".tr), tag = "bul:go:${p.gid}", minWidth = 0f) {
                open((if (p.team) "accteam/" else "accgroup/") + p.gid)
            }
            if (p.kind == "event") DTog("看活動詳情 ›".tr, tag = "bul:ev:${p.gid}", minWidth = 0f) {
                // 活動詳情：找這個群最新的活動（同樣由上面 list 來的）
                open((if (p.team) "accteam/" else "accgroup/") + p.gid)
            }
        }
    }
}

@Composable private fun PinnedCard(p: BulPost, open: (String) -> Unit) { PostCard(p, open) }

private fun tintOfBul(name: String) = listOf(Daily.azure, Daily.green, Daily.gold, Daily.navy2)[kotlin.math.abs(name.hashCode()) % 4]

/** 相對時間：剛剛／N 分鐘前／N 小時前／昨天／N 天前／M/d。 */
private fun relTime(ms: Long): String {
    if (ms <= 0) return "--"
    val diff = System.currentTimeMillis() - ms
    val m = diff / 60_000
    return when {
        m < 1 -> "剛剛".tr
        m < 60 -> "{0} 分鐘前".trf(m)
        m < 24 * 60 -> "{0} 小時前".trf(m / 60)
        m < 48 * 60 -> "昨天".tr
        m < 7 * 24 * 60 -> "{0} 天前".trf(m / (24 * 60))
        else -> Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).let { "${it.monthValue}/${it.dayOfMonth}" }
    }
}

/**
 * EMA 圖示（2026-12-20 Dylan：五角屋頂木牌繫紅吊繩，日本繪馬）。
 * 用 Canvas 畫：兩條紅吊繩從上方收向結、木牌五角形（屋頂形）木色填、深木色框、橫向木紋、示意筆畫。
 */
@Composable internal fun EmaIcon(size: Dp = 22.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val cord = androidx.compose.ui.graphics.Color(0xFFC0392B)
        val knot = Offset(w * 0.5f, h * 0.12f)
        drawLine(cord, Offset(w * 0.16f, 0f), knot, strokeWidth = w * 0.07f, cap = StrokeCap.Round)
        drawLine(cord, Offset(w * 0.84f, 0f), knot, strokeWidth = w * 0.07f, cap = StrokeCap.Round)
        drawCircle(cord, radius = w * 0.075f, center = knot)
        val plaque = Path().apply {
            moveTo(w * 0.5f, h * 0.17f); lineTo(w * 0.95f, h * 0.40f); lineTo(w * 0.93f, h * 0.96f)
            lineTo(w * 0.07f, h * 0.96f); lineTo(w * 0.05f, h * 0.40f); close()
        }
        drawPath(plaque, androidx.compose.ui.graphics.Color(0xFFE2B678))
        drawPath(plaque, androidx.compose.ui.graphics.Color(0xFF9C6B32), style = Stroke(width = w * 0.05f))
        drawLine(androidx.compose.ui.graphics.Color(0x339C6B32), Offset(w * 0.20f, h * 0.64f), Offset(w * 0.80f, h * 0.64f), strokeWidth = h * 0.018f)
        val ink = androidx.compose.ui.graphics.Color(0xFF5B3A1A)
        drawLine(ink, Offset(w * 0.40f, h * 0.50f), Offset(w * 0.60f, h * 0.50f), strokeWidth = h * 0.05f, cap = StrokeCap.Round)
        drawLine(ink, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.50f, h * 0.84f), strokeWidth = h * 0.05f, cap = StrokeCap.Round)
        drawLine(ink, Offset(w * 0.39f, h * 0.80f), Offset(w * 0.61f, h * 0.80f), strokeWidth = h * 0.045f, cap = StrokeCap.Round)
    }
}

/**
 * 繪馬木牌外框的 EMA 入口（2026-12-20 Dylan：「ema 的外框用繪馬木牌」）：
 * 五角屋頂木牌底（木色、深木色框、木紋）＋上方紅吊繩，文字寫在木牌上。
 */
@Composable internal fun EmaPlaque(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 40.dp).clip(Paper.round(8.dp)).clickable(role = Role.Button, onClick = onClick).padding(top = 5.dp),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width; val h = size.height
            val cord = androidx.compose.ui.graphics.Color(0xFFC0392B)
            drawLine(cord, Offset(w * 0.30f, 0f), Offset(w * 0.40f, h * 0.24f), strokeWidth = w * 0.035f, cap = StrokeCap.Round)
            drawLine(cord, Offset(w * 0.70f, 0f), Offset(w * 0.60f, h * 0.24f), strokeWidth = w * 0.035f, cap = StrokeCap.Round)
            val plaque = Path().apply {
                moveTo(w * 0.50f, h * 0.08f); lineTo(w * 0.98f, h * 0.32f); lineTo(w * 0.96f, h * 0.98f)
                lineTo(w * 0.04f, h * 0.98f); lineTo(w * 0.02f, h * 0.32f); close()
            }
            drawPath(plaque, androidx.compose.ui.graphics.Color(0xFFE2B678))
            drawPath(plaque, androidx.compose.ui.graphics.Color(0xFF9C6B32), style = Stroke(width = w * 0.022f))
            drawLine(androidx.compose.ui.graphics.Color(0x339C6B32), Offset(w * 0.12f, h * 0.82f), Offset(w * 0.88f, h * 0.82f), strokeWidth = h * 0.02f)
        }
        Label(label, 13.8f, androidx.compose.ui.graphics.Color(0xFF4A2F12), 900, 18f, literal = true,
            modifier = Modifier.padding(horizontal = 17.dp, vertical = 8.dp).padding(top = 5.dp))
    }
}
