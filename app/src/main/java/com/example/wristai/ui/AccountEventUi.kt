package com.example.wristai.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

/** A20／A21（S1 2026-12-19）：群組活動（好友群首頁／活動團首頁／發起活動／活動詳情）共用。 */

private val eventSamples = listOf(
    "dinner" to ("🍲" to "聚會餐敘"),
    "hiking" to ("🥾" to "登山健行"),
    "cycling" to ("🚴" to "騎乘"),
    "badminton" to ("🏸" to "羽球運動"),
    "golf" to ("⛳" to "高爾夫球"),
    "care" to ("🏥" to "回診照顧"),
    "custom" to ("✏️" to "自訂活動"),
)
internal fun eventSampleLabel(key: String): String = eventSamples.firstOrNull { it.first == key }?.second?.let { it.first + " " + it.second.tr } ?: key
internal fun eventSampleEmoji(key: String): String = eventSamples.firstOrNull { it.first == key }?.second?.first ?: "✏️"

internal fun fmtAt(at: Long?): String {
    if (at == null || at <= 0) return ""
    val c = Calendar.getInstance().apply { timeInMillis = at }
    val wd = listOf("週日", "週一", "週二", "週三", "週四", "週五", "週六")[c.get(Calendar.DAY_OF_WEEK) - 1]
    return "%d/%d（%s）%02d:%02d".format(c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH), wd, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
}

internal fun evPlaceName(ev: JSONObject): String = ev.optJSONObject("place")?.optString("name").orEmpty()

/** 抓一群組的活動清單（Draft 也回，畫面自己過濾）。 */
internal suspend fun fetchEvents(context: Context, gid: String): JSONArray {
    val secret = AccountStore.deviceSecret(context) ?: return JSONArray()
    return withContext(Dispatchers.IO) { runCatching { AccountClient.groupEvents(secret, gid) }.getOrNull() } ?: JSONArray()
}

internal suspend fun fetchEvent(context: Context, gid: String, eid: String): JSONObject? {
    val secret = AccountStore.deviceSecret(context) ?: return null
    return withContext(Dispatchers.IO) { runCatching { AccountClient.groupEvent(secret, gid, eid) }.getOrNull() }
        ?.optJSONObject("event")
}

/** 活動卡（好友群首頁／活動團首頁／清單共用）：標題、時間／地點、出席統計、我參加／請假、查看活動詳情 ›。 */
@Composable internal fun EventCard(gid: String, ev: JSONObject, onRsvp: (String) -> Unit, onOpen: () -> Unit, onDuplicate: (() -> Unit)? = null) {
    // A22：卡片摘要走 talkcore 的 GroupEvent（兩平台共用；狀態／封存／地點／統計同一份判斷）
    val e = com.example.voiceai.talkcore.TalkProtocol.eventSummary(com.example.voiceai.talkcore.TalkProtocol.obj(ev.toString()))
    val status = e.status
    val going = e.going; val declined = e.declined; val notReplied = e.notReplied
    val at = e.at.takeIf { it > 0 }
    val place = e.placeName
    val mine = ev.optString("my_rsvp", "")   // S1 沒有 my_rsvp 欄位時空字串（不假造）
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(eventSampleEmoji(e.sample) + " " + e.title.ifBlank { "活動".tr }, 17f, Paper.navy, 900, 24f, literal = true, modifier = Modifier.weight(1f), maxLines = 1)
            Box(Modifier.clip(Paper.pill).background(Paper.sel.copy(alpha = .5f)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                Label(if (status == "done") "已完成".tr else if (status == "cancelled") "已取消".tr else if (e.archived) "已封存".tr else if (status == "draft") "草稿".tr else if (e.poll) "時間投票中".tr else "報名中".tr, 11.5f, Paper.navy, 800, 16f)
            }
        }
        note(ev, at, place, going, declined, notReplied)
        if (e.open) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperPill((if (mine == "yes") "✓ " else "") + "我參加".tr, on = mine == "yes", small = true) { onRsvp("yes") }
            PaperPill((if (mine == "no") "✓ " else "") + "請假".tr, on = mine == "no", small = true) { onRsvp("no") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onDuplicate != null) PaperPill("🔁 " + "再發起一次".tr, small = true) { onDuplicate() }
            Spacer(Modifier.weight(1f))
            Label("查看活動詳情 ›".tr, 14f, Paper.blue, 800, 20f, modifier = Modifier.touch("eventOpen:" + ev.optString("id")) { onOpen() })
        }
    }
}

@Composable private fun note(ev: JSONObject, at: Long?, place: String, going: Int, declined: Int, notReplied: Int) {
    val rec = ev.optJSONObject("recurrence")
    val line = buildString {
        if (rec != null) append("🔁 ".tr).append("每週固定".tr).append(" · ")
        if (at != null) append(fmtAt(at)) else if (ev.optBoolean("poll")) append("時間待定 → 先投票".tr)
        if (place.isNotBlank()) append(" · ").append(place)
    }
    if (line.isNotBlank()) Label(line, 13.5f, Paper.muted, 500, 20f, literal = true)
    Label("參加 {0} · 請假 {1} · 未回 {2}".trf(going, declined, notReplied), 13.5f, Paper.navy, 600, 20f)
}

/** 第十個畫面：發起活動（最小：樣本、標題、時間／待定投票、邀請範圍、地點、名額、費用、可選每週固定；存草稿／發布）。 */
@Composable internal fun LiveEventCreate(gid: String, onDone: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sample by rememberSaveable { mutableStateOf("dinner") }
    var title by rememberSaveable { mutableStateOf("") }
    var dateText by rememberSaveable { mutableStateOf("") }      // 12/20 18:30（留空＝時間待定）
    var place by rememberSaveable { mutableStateOf("") }
    var capacity by rememberSaveable { mutableStateOf("") }
    var fee by rememberSaveable { mutableStateOf("") }
    var weekly by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val group = AccountGroupsStore.find(gid)
    Column(Modifier.fillMaxSize().testTag("eventCreate").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Head("發起活動".tr)
            Spacer(Modifier.weight(1f))
            Note(group?.name?.ifBlank { "" }.orEmpty())
        }
        Panel {
            Label("第一步：選活動樣本".tr, 16f, Paper.navy, 900, 22f)
            Note("樣本只是帶入預設模組與提醒節奏，發布前都能增減；任何群組都能發起任何活動。".tr)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                eventSamples.forEach { (k, p) -> PaperPill(p.first + " " + p.second.tr, on = sample == k, small = true) { sample = k } }
            }
        }
        Panel {
            Label("必填只有三件事".tr, 16f, Paper.navy, 900, 22f)
            Input("標題".tr, title) { title = it.take(60) }
            Input("時間（例 12/20 18:30；留空＝時間待定 → 先投票）".tr, dateText) { dateText = it.take(30) }
            Label("邀請誰".tr, 13.5f, Paper.muted, 600, 19f)
            PaperPill("全群".tr, on = true, small = true) {}
            Note("邀請全群：每人建議欄一張確認卡，不推播洗版。".tr)
            PaperPill("每週固定（同一時間，下週自動產生下一場）".tr, on = weekly, small = true) { weekly = !weekly }
        }
        Panel {
            Label("地點、名額、費用可以後補".tr, 16f, Paper.navy, 900, 22f)
            Input("地點（選填）".tr, place) { place = it.take(80) }
            Input("名額（選填，數字）".tr, capacity) { capacity = it.filter { c -> c.isDigit() }.take(4) }
            Input("費用（選填，每人，數字）".tr, fee) { fee = it.filter { c -> c.isDigit() || c == '.' }.take(8) }
        }
        error?.let { Note(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PaperPill("先存草稿".tr, small = true) { if (!busy) submit(context, scope, gid, sample, title, dateText, place, capacity, fee, weekly, publish = false,
                onOk = { eid -> onDone(eid) }, onErr = { error = it }, setBusy = { busy = it }) }
            Spacer(Modifier.weight(1f))
            Act(if (busy) "送出中…".tr else "發布活動".tr, true) {
                if (!busy) submit(context, scope, gid, sample, title, dateText, place, capacity, fee, weekly, publish = true,
                    onOk = { eid -> onDone(eid) }, onErr = { error = it }, setBusy = { busy = it })
            }
        }
        Note("發布後只進每位受邀者的建議欄＋群組佈告欄一張活動卡，不推播全群。".tr)
    }
}

private fun submit(context: Context, scope: kotlinx.coroutines.CoroutineScope, gid: String, sample: String, title: String,
                   dateText: String, place: String, capacity: String, fee: String, weekly: Boolean, publish: Boolean,
                   onOk: (String) -> Unit, onErr: (String) -> Unit, setBusy: (Boolean) -> Unit) {
    if (title.isBlank()) { onErr("活動名稱不能空白".tr); return }
    setBusy(true)
    scope.launch {
        try {
            val secret = AccountStore.deviceSecret(context) ?: error("no secret")
            val body = JSONObject().put("title", title.trim()).put("sample", sample).put("invite_scope", "all")
                .put("publish", publish).put("modules", JSONArray())
            val at = parseDateTime(dateText)
            if (at != null) body.put("at", at) else body.put("poll", true)
            if (place.isNotBlank()) body.put("place", JSONObject().put("name", place.trim()).put("lat", 0.0).put("lon", 0.0))
            capacity.toIntOrNull()?.let { body.put("capacity", it) }
            fee.toDoubleOrNull()?.let { body.put("fee", it) }
            if (weekly && at != null) {
                val c = Calendar.getInstance().apply { timeInMillis = at }
                val wd = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7   // 週一=0..週日=6（S1 規則）
                body.put("recurrence", JSONObject().put("freq", "weekly").put("weekday", wd))
            }
            val r = withContext(Dispatchers.IO) { AccountClient.createGroupEvent(secret, gid, body) }
            val eid = r.optJSONObject("event")?.optString("id").orEmpty()
            onOk(eid)
        } catch (e: Exception) { onErr("發布失敗，請稍後再試。".tr) } finally { setBusy(false) }
    }
}

/** 解析「12/20 18:30」或「12/20」→ 毫秒（今年；解析不到回 null＝時間待定）。 */
internal fun parseDateTime(text: String): Long? {
    val m = Regex("(\\d{1,2})\\s*/\\s*(\\d{1,2})(?:\\s+(\\d{1,2})\\s*:\\s*(\\d{1,2}))?").find(text.trim()) ?: return null
    val month = m.groupValues[1].toInt(); val day = m.groupValues[2].toInt()
    val hour = m.groupValues[3].toIntOrNull() ?: 0; val min = m.groupValues[4].toIntOrNull() ?: 0
    if (month !in 1..12 || day !in 1..31) return null
    return Calendar.getInstance().apply {
        set(Calendar.MONTH, month - 1); set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, min); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

/** 第十一個畫面：活動詳情（S1 A21 欄位：出席、集合點、清單、費用、投票、照片、GPS；主辦人：再發起一次／改期／取消／封存）。 */
@Composable internal fun LiveEventDetail(gid: String, eid: String, onBack: () -> Unit, onChat: () -> Unit, onTeam: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = AccountStore.contact(context).orEmpty()
    val group = AccountGroupsStore.find(gid)
    var ev by remember(eid) { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var rescheduleText by rememberSaveable { mutableStateOf("") }
    var pollQ by rememberSaveable { mutableStateOf("") }
    var pollOpts by rememberSaveable { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(gid, eid, tick) {
        ev = fetchEvent(context, gid, eid)
        if (ev == null) error = "找不到這個活動。".tr
    }
    // 每 6 秒重抓活動詳情（別人投的票、截止、改期、封存都會即時反映）
    LaunchedEffect(gid, eid) { while (true) { delay(6_000); tick++ } }
    fun act(action: String, body: JSONObject = JSONObject()) {
        scope.launch {
            try {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                val r = withContext(Dispatchers.IO) { AccountClient.groupEventAction(secret, gid, eid, action, body) }
                r.optJSONObject("event")?.let { ev = it }
                error = null
            } catch (e: Exception) { error = "操作失敗，請稍後再試。".tr }
        }
    }
    // A23：投票（建立／投票／截止／刪除）後重抓活動詳情（polls 帶 votes／my_vote）
    fun reload() { tick++ }
    fun vote(pid: String, optionId: String) {
        scope.launch {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                withContext(Dispatchers.IO) { AccountClient.groupEventPollVote(secret, gid, eid, pid, optionId) }
            }.onFailure { error = "投票失敗，請稍後再試。".tr }
            reload()
        }
    }
    fun pollAdmin(pid: String, action: String) {
        scope.launch {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                withContext(Dispatchers.IO) { AccountClient.groupEventPollAction(secret, gid, eid, pid, action) }
            }.onFailure { error = "操作失敗，請稍後再試。".tr }
            reload()
        }
    }
    fun createPoll(kind: String) {
        val q = pollQ.trim()
        val parts = pollOpts.split("\n", "、", ",").map { it.trim() }.filter { it.isNotBlank() }
        if (q.isBlank()) { error = "投票題目不能空白".tr; return }
        if (parts.size < 2) { error = "至少兩個選項".tr; return }
        val opts = JSONArray()
        if (kind == "time") {
            val ms = parts.map { parseDateTime(it) }
            if (ms.any { it == null }) { error = "時間投票選項格式不對（例 12/27 18:30）".tr; return }
            parts.forEachIndexed { i, t -> opts.put(JSONObject().put("text", t.take(40)).put("at", ms[i]!!)) }
        } else parts.forEach { t -> opts.put(t.take(40)) }
        scope.launch {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                withContext(Dispatchers.IO) {
                    AccountClient.groupEventPollCreate(secret, gid, eid,
                        JSONObject().put("question", q.take(80)).put("kind", kind).put("options", opts))
                }
                pollQ = ""; pollOpts = ""
            }.onFailure { error = "建立投票失敗，請稍後再試。".tr }
            reload()
        }
    }
    Column(Modifier.fillMaxSize().testTag("eventDetail").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val e = ev
        if (e == null) { Note(error ?: "載入中…".tr); return@Column }
        val host = e.optString("host"); val manager = host == account || group?.owner == account
        val status = e.optString("status", "open")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("‹ ", 22f, Paper.navy, 400, 24f, modifier = Modifier.touch("eventBack") { onBack() })
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Label(eventSampleEmoji(e.optString("sample")) + " " + e.optString("title").ifBlank { "活動".tr }, 20f, Paper.navy, 900, 27f, literal = true, maxLines = 1)
                Label((group?.name.orEmpty() + " · " + eventSampleLabel(e.optString("sample"))), 13f, Paper.muted, 500, 19f, literal = true, maxLines = 1)
            }
        }
        Panel {
            val at = e.optLong("at").takeIf { it > 0 }
            val s = buildString {
                if (e.optJSONObject("recurrence") != null) append("🔁 ").append("每週固定".tr).append(" · ")
                if (at != null) append(fmtAt(at)) else if (e.optBoolean("poll")) append("時間待定 → 先投票".tr)
                evPlaceName(e).takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
            }
            if (s.isNotBlank()) Label(s, 14.5f, Paper.navy, 700, 21f, literal = true)
            Label("參加 {0} · 請假 {1} · 未回 {2}".trf(e.optInt("going"), e.optInt("declined"), e.optInt("not_replied")), 14f, Paper.navy, 600, 20f)
            if (status == "open") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperPill("✓ " + "我參加".tr, small = true) { act("rsvp", JSONObject().put("answer", "yes")) }
                PaperPill("請假".tr, small = true) { act("rsvp", JSONObject().put("answer", "no")) }
            }
            error?.let { Note(it) }
        }
        Choices(listOf("出席".tr, "集合點".tr, "清單".tr, "費用".tr, "投票".tr, "照片".tr), tab) { tab = it }
        when (tab) {
            0 -> Panel {
                val att = e.optJSONObject("attendees")
                fun names(k: String): List<String> = att?.optJSONArray(k)?.let { arr ->
                    (0 until arr.length()).map { i -> arr.optJSONObject(i)?.optString("name").orEmpty().ifBlank { arr.optJSONObject(i)?.optString("contact").orEmpty() } }
                } ?: emptyList()
                Label("👥 " + "出席名單".tr, 16f, Paper.navy, 900, 22f)
                Label("參加（{0}）：{1}".trf(names("going").size, names("going").joinToString("、")), 14f, Paper.navy, 600, 21f, literal = true)
                Label("請假（{0}）：{1}".trf(names("declined").size, names("declined").joinToString("、")), 14f, Paper.muted, 500, 21f, literal = true)
                val nr = names("not_replied")
                if (nr.isNotEmpty()) Label("未回（{0}）：{1}".trf(nr.size, nr.joinToString("、")), 14f, Paper.muted, 500, 21f, literal = true)
                else Label("未回：{0} 人".trf(att?.optInt("not_replied_count") ?: e.optInt("not_replied")), 14f, Paper.muted, 500, 21f, literal = true)
                Label("未回名單只有主辦人／管理者看得到。".tr, 12.5f, Paper.muted, 400, 18f)
            }
            1 -> Panel {
                Label("📍 " + "集合點".tr, 16f, Paper.navy, 900, 22f)
                val pl = e.optJSONObject("place")
                if (pl != null && pl.optString("name").isNotBlank()) {
                    Label(pl.optString("name") + (e.optLong("meeting_at").takeIf { it > 0 }?.let { " · " + fmtAt(it) } ?: ""), 14.5f, Paper.navy, 600, 21f, literal = true)
                    val lat = pl.optDouble("lat", 0.0); val lon = pl.optDouble("lon", 0.0)
                    if (lat != 0.0 || lon != 0.0) Act("🧭 " + "導航到集合點".tr) { openMap(context, lat, lon) }
                } else Note("尚未設定集合點。".tr)
                val gps = e.optJSONObject("gps_share")
                Note(if (gps?.optBoolean("active") == true) "這個活動正在共享位置。".tr else "尚未共享你的位置。".tr)
                Act("▶ " + "開始 GPS 共享".tr, true) { onChat() }
            }
            2 -> Panel {
                Label("🎒 " + "攜帶清單".tr, 16f, Paper.navy, 900, 22f)
                val arr = e.optJSONArray("packing")
                if (arr == null || arr.length() == 0) Note("沒有攜帶清單。".tr)
                else (0 until arr.length()).forEach { i ->
                    val it = arr.opt(i)
                    Label("・" + (if (it is JSONObject) it.optString("text").ifBlank { it.toString() } else it.toString()), 14.5f, Paper.navy, 500, 21f, literal = true)
                }
            }
            3 -> Panel {
                Label("💰 " + "費用".tr, 16f, Paper.navy, 900, 22f)
                if (!e.has("fee") || e.isNull("fee")) Note("尚未設定費用。".tr)
                else Label("每人 {0} · 已繳 {1}".trf(e.opt("fee").toString(), e.optInt("fee_paid")), 14.5f, Paper.navy, 600, 21f, literal = true)
                val arr = e.optJSONArray("expenses")
                if (arr != null && arr.length() > 0) (0 until arr.length()).forEach { i ->
                    val it = arr.optJSONObject(i) ?: return@forEach
                    Label("・" + it.optString("label") + " " + it.opt("amount"), 14f, Paper.navy, 500, 20f, literal = true)
                }
            }
            4 -> {
                Panel {
                    Label("🗳 " + "活動投票".tr, 16f, Paper.navy, 900, 22f)
                    val arr = e.optJSONArray("polls")
                    if (arr == null || arr.length() == 0) Note("目前沒有投票。".tr)
                    else (0 until arr.length()).forEach { i ->
                        val p = arr.optJSONObject(i) ?: return@forEach
                        val pid = p.optString("id")
                        val closed = p.optBoolean("closed")
                        val myVote = p.optString("my_vote").ifBlank { "" }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Label(p.optString("question"), 14.5f, Paper.navy, 700, 21f, literal = true, modifier = Modifier.weight(1f))
                            if (closed) Box(Modifier.clip(Paper.pill).background(Paper.sel.copy(alpha = .5f)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                                Label("已截止".tr, 11.5f, Paper.navy, 800, 16f)
                            }
                        }
                        p.optJSONArray("options")?.let { o -> (0 until o.length()).forEach { j ->
                            val op = o.optJSONObject(j) ?: return@forEach
                            val oid = op.optString("id")
                            val mine = oid.isNotBlank() && oid == myVote
                            val canVote = !closed && status == "open" && !(group?.archived ?: false)
                            Row(Modifier.fillMaxWidth().let { m -> if (canVote) m.touch("pollVote:" + pid + ":" + oid) { vote(pid, oid) } else m }
                                .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(18.dp).clip(CircleShape).border(1.5.dp, if (mine) Paper.gold else Paper.line, CircleShape)
                                    .background(if (mine) Paper.gold else Paper.card), contentAlignment = Alignment.Center) {
                                    if (mine) Label("✓", 11f, Paper.onCheck, 900, 14f, literal = true)
                                }
                                Spacer(Modifier.width(8.dp))
                                Label(op.optString("text") + "（" + op.optInt("votes") + "）", 14f, if (mine) Paper.navy else Paper.muted, if (mine) 800 else 500, 20f, literal = true)
                            }
                        } }
                        if (manager) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!closed) PaperPill("截止投票".tr, small = true) { pollAdmin(pid, "close") }
                            PaperPill("刪除投票".tr, small = true) { pollAdmin(pid, "delete") }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
                if (manager && status != "archived" && !(group?.archived ?: false)) Panel {
                    Label("建立投票".tr, 15.5f, Paper.navy, 900, 21f)
                    Input("投票題目".tr, pollQ) { pollQ = it.take(80) }
                    Input("選項（每行一個，或用、分隔）".tr, pollOpts) { pollOpts = it.take(400) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperPill("建立投票".tr, small = true) { createPoll("general") }
                        PaperPill("時間投票".tr, small = true) { createPoll("time") }
                    }
                    Note("時間投票的選項請填時間（例 12/27 18:30），大家投要哪個時間。".tr)
                }
            }
            else -> Panel {
                Label("📸 " + "照片打卡".tr, 16f, Paper.navy, 900, 22f)
                val arr = e.optJSONArray("photos")
                if (arr == null || arr.length() == 0) Note("還沒有照片。".tr)
                else Note("共 {0} 張".trf(arr.length()))
                Act("看佈告欄".tr) { onChat() }
            }
        }
        if (status == "archived" || status == "done" || status == "cancelled") {
            Panel {
                Label("已完成活動事後可再發起".tr, 16f, Paper.navy, 900, 22f)
                Note(if (group?.kind == "activity") "事後從歷史活動複製：開一個新的活動團、換新日期，原團紀錄保留。".tr
                    else "事後從歷史活動複製：換新日期、重新邀請，舊紀錄保留。".tr)
                Act("🔁 " + "再發起一次".tr, true) {
                    if (group?.kind == "activity") {
                        // A22：封存的活動團只能 duplicate {new_team:true}（S1 對一般 duplicate 回 409）
                        scope.launch {
                            runCatching {
                                val sec = AccountStore.deviceSecret(context) ?: error("no secret")
                                val r = withContext(Dispatchers.IO) { AccountClient.duplicateNewTeam(sec, gid, eid) }
                                val ng = r.optJSONObject("group")
                                AccountGroupsStore.refresh(context)
                                ng?.optString("id")?.takeIf { it.isNotBlank() }?.let { onTeam(it) }
                            }
                        }
                    } else act("duplicate")
                }
            }
        }
        if (manager) {
            Panel {
                Label("主辦人操作".tr, 16f, Paper.navy, 900, 22f)
                Note("只有主辦人／管理者看得到；改期與取消都要先確認、才一次通知全群。".tr)
                // 改期（S1 A20 reschedule：at＝新時間，或 poll=true 改時間待定先投票）
                if (status == "open" || status == "confirmed") {
                    Input("改期新時間（例 12/27 18:30）".tr, rescheduleText) { rescheduleText = it.take(30) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val ms = parseDateTime(rescheduleText)
                        PaperPill("改期".tr, small = true) {
                            if (ms == null) error = "時間格式不對（例 12/27 18:30）".tr
                            else { act("reschedule", JSONObject().put("at", ms)); rescheduleText = "" }
                        }
                        PaperPill("改為時間待定（先投票）".tr, small = true) { act("reschedule", JSONObject().put("poll", true)); rescheduleText = "" }
                        if (ms != null) Label(fmtAt(ms), 13f, Paper.muted, 500, 19f, literal = true)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperPill("🔁 " + "再約一次".tr, small = true) { act("duplicate") }
                    PaperPill("✕ " + "取消這一次".tr, small = true) { act("cancel", JSONObject().put("scope", "this").put("reason", "主辦人取消".tr)) }
                    if (e.optJSONObject("recurrence") != null) PaperPill("結束系列".tr, small = true) { act("cancel", JSONObject().put("scope", "series").put("reason", "主辦人結束系列".tr)) }
                    if (status != "archived") PaperPill("封存".tr, small = true) { act("archive") }
                }
            }
        }
        Act("💬 " + "去群組對話".tr) { onChat() }
    }
}

/** 第七個畫面：加入好友群／活動團（S1 A18：輸入邀請碼＝群組 id → 預覽 → 確認加入）。 */
@Composable internal fun LiveJoinGroup(open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by rememberSaveable { mutableStateOf("") }
    var preview by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().testTag("joinGroup").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Head("加入好友群／活動團".tr)
        Panel {
            Note("先看清是好友群還是活動團、預覽資料範圍再加入；邀請連結或 QR 進來的邀請碼也可以貼在這裡。".tr)
            Input("輸入邀請碼".tr, code) { code = it.trim().take(40) }
            error?.let { Note(it) }
            Act(if (busy) "載入中…".tr else "預覽邀請".tr, true) {
                if (busy || code.isBlank()) return@Act
                busy = true; error = null; preview = null
                scope.launch {
                    try {
                        val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                        preview = withContext(Dispatchers.IO) { AccountClient.joinPreview(secret, code) }
                    } catch (e: Exception) { error = "找不到這個邀請，請確認邀請碼。".tr } finally { busy = false }
                }
            }
        }
        val p = preview
        if (p != null) {
            val kind = p.optString("kind").ifBlank { "friend" }
            val isTeam = kind == "activity"
            Panel {
                Label((if (isTeam) "🎯 " + "活動團".tr else "👥 " + "好友群".tr) + " · " + "加入前先預覽".tr, 13.5f, Paper.gold, 800, 19f)
                Label(p.optString("name").ifBlank { "群組".tr } + " " + "邀請你".tr, 18f, Paper.navy, 900, 25f, literal = true)
                Label("{0} 位成員 · {1} 邀請".trf(p.optInt("members_count"), p.optString("from_name").ifBlank { p.optString("from") }), 13.5f, Paper.muted, 500, 20f, literal = true)
                Note(if (isTeam) "這是活動團：加入後團員看得到你的出席與平安回報，看不到你的健康資料，也不會自動變成你的好友；活動結束整團封存進記錄。".tr
                    else "這是好友群：加入後看得到群組對話、佈告欄與活動；不會分享你的飲食與健康記錄。".tr)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperPill("出席狀態".tr, small = true) {}
                    PaperPill("平安回報".tr, small = true) {}
                    PaperPill("健康資料（不分享）".tr, small = true) {}
                }
                Act(if (busy) "加入中…".tr else (if (isTeam) "確認加入，看活動團首頁".tr else "確認加入，看好友群首頁".tr), true) {
                    if (busy) return@Act
                    busy = true; error = null
                    scope.launch {
                        try {
                            val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                            val g = withContext(Dispatchers.IO) { AccountClient.joinGroup(secret, p.optString("id").ifBlank { code }) }
                            AccountGroupsStore.refresh(context)
                            open((if (isTeam) "accteam/" else "accgroup/") + g.id)
                        } catch (e: Exception) { error = "加入失敗，請稍後再試。".tr } finally { busy = false }
                    }
                }
            }
        }
    }
}
