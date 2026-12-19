package com.example.wristai.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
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
    // 06 活動樣本：聚會餐敘預設帶入的模組（照 V2Templates：出席確認／訂位／點餐投票／忌口彙整／費用分帳／美食打卡；集合點與 GPS、爬梯子・骰子可再加）
    val dinnerAllModules = listOf("出席確認", "訂位", "點餐投票", "忌口彙整", "費用分帳", "美食打卡", "集合點與 GPS", "爬梯子・骰子")
    var dinnerPicked by rememberSaveable { mutableStateOf(listOf(0, 1, 2, 3, 4, 5)) }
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
                val favList = MyFavorites.load(context, AccountStore.contact(context).orEmpty())
                eventSamples.sortedWith(compareBy({ val i = favList.indexOf(MyFavorites.sampleKey(it.first)); if (i < 0) 99 else i }, { eventSamples.indexOf(it) })).forEach { (k, p) ->
                    val star = if (MyFavorites.sampleKey(k) in favList) "★ " else ""
                    PaperPill(star + p.first + " " + p.second.tr, on = sample == k, small = true) { sample = k }
                }
            }
        }
        if (sample == "dinner") Panel {
            Label("🍲 " + "聚會餐敘樣本帶入這些模組".tr, 16f, Paper.navy, 900, 22f)
            Note("出席確認、訂位、點餐投票、忌口彙整、費用分帳、美食打卡會先勾好；發布前可增減（集合點與 GPS、爬梯子・骰子要自己加）。平安回報、飲食週報是群組常駐卡，不在這場活動裡。".tr)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                dinnerAllModules.forEachIndexed { idx, name ->
                    val on = idx in dinnerPicked
                    PaperPill((if (on) "✓ " else "") + name.tr, on = on, small = true) {
                        dinnerPicked = if (on) dinnerPicked - idx else dinnerPicked + idx
                    }
                }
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
            PaperPill("先存草稿".tr, small = true) { if (!busy) submit(context, scope, gid, sample, title, dateText, place, capacity, fee, weekly, dinnerPicked.map { dinnerAllModules[it] }, publish = false,
                onOk = { eid -> onDone(eid) }, onErr = { error = it }, setBusy = { busy = it }) }
            Spacer(Modifier.weight(1f))
            Act(if (busy) "送出中…".tr else "發布活動".tr, true) {
                if (!busy) submit(context, scope, gid, sample, title, dateText, place, capacity, fee, weekly, dinnerPicked.map { dinnerAllModules[it] }, publish = true,
                    onOk = { eid -> onDone(eid) }, onErr = { error = it }, setBusy = { busy = it })
            }
        }
        Note("發布後只進每位受邀者的建議欄＋群組佈告欄一張活動卡，不推播全群。".tr)
    }
}

private fun submit(context: Context, scope: kotlinx.coroutines.CoroutineScope, gid: String, sample: String, title: String,
                   dateText: String, place: String, capacity: String, fee: String, weekly: Boolean, modules: List<String>, publish: Boolean,
                   onOk: (String) -> Unit, onErr: (String) -> Unit, setBusy: (Boolean) -> Unit) {
    if (title.isBlank()) { onErr("活動名稱不能空白".tr); return }
    setBusy(true)
    scope.launch {
        try {
            val secret = AccountStore.deviceSecret(context) ?: error("no secret")
            val body = JSONObject().put("title", title.trim()).put("sample", sample).put("invite_scope", "all")
                .put("publish", publish).put("modules", JSONArray(if (sample == "dinner") modules else emptyList()))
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
@Composable internal fun LiveEventDetail(gid: String, eid: String, onBack: () -> Unit, onChat: () -> Unit, onTeam: (String) -> Unit = {}, onOpen: (String) -> Unit = {}) {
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
    var feeAmt by rememberSaveable { mutableStateOf("") }
    var photoBusy by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    // 活動深度專頁（依活動樣本）：真的活動詳情 → 該樣本的深度頁（設計稿七頁；A24 接真資料）
    val module = when (ev?.optString("sample")) {
        "dinner" -> "dinner"; "hiking" -> "hike"; "cycling" -> "ride"
        "badminton" -> "badminton"; "golf" -> "golf"; "care" -> "care"; else -> ""
    }
    val deepLabel = when (module) {
        "dinner" -> "開啟聚餐深度頁"; "hike" -> "開啟登山儀表"; "ride" -> "開啟騎乘儀表"
        "badminton" -> "開啟羽球記分板"; "golf" -> "開啟高爾夫記分卡"; "care" -> "開啟回診照顧頁"; else -> ""
    }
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
    // A23.5：費用繳費／GPS 共享／照片打卡（回應帶 event，直接更新畫面）
    fun applyEvent(r: JSONObject) { r.optJSONObject("event")?.let { ev = it } ?: reload() }
    fun feePay() {
        val raw = feeAmt.trim()
        val amt = raw.toDoubleOrNull()
        if (raw.isNotEmpty() && (amt == null || amt < 0)) { error = "金額不對".tr; return }
        scope.launch {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                val body = JSONObject().let { if (amt != null) it.put("amount", amt) else it }
                val r = withContext(Dispatchers.IO) { AccountClient.groupEventFeePay(secret, gid, eid, body) }
                applyEvent(r); feeAmt = ""
            }.onFailure { error = "繳費失敗，請稍後再試。".tr }
        }
    }
    fun setGps(active: Boolean) {
        scope.launch {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                val body = if (active) JSONObject().put("active", true).put("until", System.currentTimeMillis() + 2 * 3600_000L)
                           else JSONObject().put("active", false)
                val r = withContext(Dispatchers.IO) { AccountClient.groupEventGpsShare(secret, gid, eid, body) }
                applyEvent(r)
            }.onFailure { error = "GPS 共享失敗，請稍後再試。".tr }
        }
    }
    fun checkinPhoto(uri: Uri) {
        if (photoBusy) return
        photoBusy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                    val (bytes, thumb) = eventPhotoBytes(context, uri)
                    if (bytes.size > 10 * 1024 * 1024) error("照片太大（上限 10MB）".tr)
                    val mid = AccountClient.uploadGroupMediaBytes(secret, gid, "photo", "image/jpeg", "photo.jpg", bytes, thumb)
                    AccountClient.groupEventPhotoAdd(secret, gid, eid, JSONObject().put("media_id", mid))
                }
                error = null
                reload()
            } catch (e: Exception) { error = "照片打卡失敗，請稍後再試。".tr } finally { photoBusy = false }
        }
    }
    val pickCheckin = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) checkinPhoto(uri)
    }
    // 照片打卡也可以「現在拍一張」（系統相機），不是只有相簿
    var captureCheckin by remember { mutableStateOf<java.io.File?>(null) }
    var showCheckinChoice by remember { mutableStateOf(false) }
    val cameraCheckin = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = captureCheckin; captureCheckin = null
        if (ok && f != null && f.length() > 0) checkinPhoto(Uri.fromFile(f))
        else runCatching { f?.delete() }
    }
    val openCheckinCamera = rememberCameraAccess {
        val (f, uri) = com.example.wristai.FoodPhotos.newCaptureUri(context)
        captureCheckin = f
        runCatching { cameraCheckin.launch(uri) }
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
        if (deepLabel.isNotBlank()) Panel {
            val m2 = when (module) { "hike" -> "hiking"; "ride" -> "cycling"; else -> module }
            Act("🎛 " + deepLabel.tr, true) { onOpen("accteam/" + gid + "/event/" + eid + "/deep/" + m2) }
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
                val gpsOn = gps?.optBoolean("active") == true
                val gpsUntil = gps?.optLong("until")?.takeIf { it > System.currentTimeMillis() }
                Note(if (gpsOn) "這個活動正在共享位置。".tr + (gpsUntil?.let { "（至 {0}）".trf(fmtAt(it)) } ?: "") else "尚未共享你的位置。".tr)
                if (status == "open" && !(group?.archived ?: false)) {
                    Act(if (gpsOn) "⏹ " + "停止 GPS 共享".tr else "▶ " + "開始 GPS 共享（2 小時）".tr, true) { setGps(!gpsOn) }
                }
                Note("座標仍從群組對話的位置分享送出；這裡只標記這場活動正在共享。".tr)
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
                else Label("每人 {0} · 已繳 {1}".trf(e.opt("fee").toString(), e.optInt("fee_paid", 0)), 14.5f, Paper.navy, 600, 21f, literal = true)
                val myPaid = e.optDouble("my_fee_paid", 0.0)
                if (myPaid > 0) Label("我已繳 {0}".trf(fmtMoney(myPaid)), 14f, Paper.navy, 700, 20f, literal = true)
                e.optJSONArray("fee_payers")?.let { payers -> (0 until payers.length()).forEach { i ->
                    val p = payers.optJSONObject(i) ?: return@forEach
                    Label("・" + p.optString("name").ifBlank { p.optString("contact") } + " " + fmtMoney(p.optDouble("amount", 0.0)), 13.5f, Paper.muted, 500, 20f, literal = true)
                } }
                val arr = e.optJSONArray("expenses")
                if (arr != null && arr.length() > 0) (0 until arr.length()).forEach { i ->
                    val it = arr.optJSONObject(i) ?: return@forEach
                    Label("・" + it.optString("label") + " " + it.opt("amount"), 14f, Paper.navy, 500, 20f, literal = true)
                }
                if (status == "open" && !(group?.archived ?: false)) {
                    Input("繳費金額（留空＝活動費用）".tr, feeAmt) { feeAmt = it.filter { c -> c.isDigit() || c == '.' }.take(8) }
                    PaperPill("我繳費".tr, small = true) { feePay() }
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
            else -> {
                Panel {
                    Label("📸 " + "照片打卡".tr, 16f, Paper.navy, 900, 22f)
                    val arr = e.optJSONArray("photos")
                    if (arr == null || arr.length() == 0) Note("還沒有照片。".tr)
                    else {
                        Note("共 {0} 張".trf(arr.length()))
                        (0 until arr.length()).forEach { i ->
                            val ph = arr.optJSONObject(i) ?: return@forEach
                            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                EventPhotoThumb(gid, ph.optString("media_id"))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    val who = ph.optString("by_name").ifBlank { group?.members?.firstOrNull { it.id == ph.optString("by") }?.name?.blankToNull() ?: ph.optString("by") }
                                    Label(who, 13.5f, Paper.navy, 700, 20f, literal = true, maxLines = 1)
                                    val cap = ph.optString("caption")
                                    if (cap.isNotBlank()) Label(cap, 13f, Paper.muted, 500, 19f, literal = true, maxLines = 2)
                                }
                            }
                        }
                    }
                    if (status == "open" && !(group?.archived ?: false)) {
                        if (!showCheckinChoice) Act(if (photoBusy) "照片上傳中…".tr else "📷 " + "照片打卡".tr, true) {
                            if (!photoBusy) showCheckinChoice = true
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PaperPill("📷 " + "現在拍一張".tr, small = true) { showCheckinChoice = false; if (!photoBusy) openCheckinCamera() }
                                PaperPill("🖼 " + "從相簿選".tr, small = true) { showCheckinChoice = false; if (!photoBusy) pickCheckin.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            }
                        }
                    }
                    Act("看佈告欄".tr) { onChat() }
                }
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackFriend { open("friends") }
            Spacer(Modifier.width(8.dp))
            Head("加入好友群／活動團".tr)
        }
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

/** A23.5：費用金額顯示（整數不加小數點）。 */
private fun String.blankToNull(): String? = takeIf { it.isNotBlank() }

private fun fmtMoney(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else "%.1f".format(v)

/** 活動照片打卡：從相簿讀圖 → 轉正（EXIF）、最長邊 1600、JPEG 85；縮圖 320。 */
internal fun eventPhotoBytes(context: Context, uri: Uri): Pair<ByteArray, ByteArray> {
    val cr = context.contentResolver
    val raw = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: error("讀不到照片")
    val orient = runCatching {
        cr.openInputStream(uri)?.use { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL) }
    }.getOrNull() ?: android.media.ExifInterface.ORIENTATION_NORMAL
    val m = android.graphics.Matrix()
    when (orient) {
        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
        android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
    }
    val rotated = if (orient == android.media.ExifInterface.ORIENTATION_NORMAL) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
    fun enc(b: Bitmap, max: Int, q: Int): ByteArray {
        val s = minOf(max.toFloat() / b.width, max.toFloat() / b.height, 1f)
        val out = if (s < 1f) Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1), (b.height * s).toInt().coerceAtLeast(1), true) else b
        val bos = java.io.ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.JPEG, q, bos)
        if (out !== b && out !== rotated && out !== raw) out.recycle()
        return bos.toByteArray()
    }
    val bytes = enc(rotated, 1600, 85)
    val thumb = enc(rotated, 320, 82)
    if (rotated !== raw) rotated.recycle()
    raw.recycle()
    return bytes to thumb
}

/** 活動打卡照片縮圖（A19 群組媒體讀取）。 */
@Composable internal fun EventPhotoThumb(gid: String, mediaId: String) {
    val context = LocalContext.current
    var bmp by remember(mediaId) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(gid, mediaId) {
        if (mediaId.isBlank()) return@LaunchedEffect
        val cached = DmMediaCache.get(context, "dm_g" + gid + "_" + mediaId + "_thumb")
        if (cached != null) { bmp = cached; return@LaunchedEffect }
        withContext(Dispatchers.IO) {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: return@runCatching null
                val bytes = AccountClient.groupMediaBytes(secret, gid, mediaId, thumb = true)
                DmMediaCache.put(context, "dm_g" + gid + "_" + mediaId + "_thumb", bytes)
            }.getOrNull()
        }?.let { bmp = it }
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), contentDescription = null, modifier = Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)))
    else Box(Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)).background(Paper.inset).border(1.dp, Paper.line, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
        Label("📷", 22f, Paper.navy, 700, 26f, literal = true)
    }
}
