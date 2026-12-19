@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.example.wristai.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import com.example.wristai.FoodPhotos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** 聚餐深度頁的單人／群組切換（Logo 行右邊與頁內共用；預設單人）。 */
internal object DeepDinnerUi {
    var group by mutableStateOf(false)
}

/**
 * 畫面 19「聚餐深度頁」（預覽 data-screen="dinner"；聚會餐敘樣本）真資料版（S1 A24 deep.dinner）：
 * 暖色餐館風。單人（預設）＝我的點餐投票、我的忌口、我的分帳、這餐熱量估算、我的美食打卡；
 * 群組＝點餐投票結果、全員忌口彙整、分帳總表、美食打卡牆＋（主辦人）訂位／分帳／投票設定。
 * Logo 行右邊「單人／群組」切換（V2Today 依 DeepDinnerUi.group 帶 ModeBar）。
 * S1 沒有：訂金、到店狀態、菜單熱量、私下提醒未投票／未繳費 → 不做假的（標示還沒有資料）。
 */
@Composable internal fun LiveDeepDinner(gid: String, eid: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = AccountStore.contact(context).orEmpty()
    val group = AccountGroupsStore.find(gid)
    val showGroup = DeepDinnerUi.group
    var ev by remember(eid) { mutableStateOf<JSONObject?>(null) }
    var d by remember(eid) { mutableStateOf<JSONObject?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var placeText by rememberSaveable { mutableStateOf("") }
    var timeText by rememberSaveable { mutableStateOf("") }
    var partyText by rememberSaveable { mutableStateOf("") }
    var holdText by rememberSaveable { mutableStateOf("") }
    var noteText by rememberSaveable { mutableStateOf("") }
    var payText by rememberSaveable { mutableStateOf("") }
    var billText by rememberSaveable { mutableStateOf("") }
    var pollQ by rememberSaveable { mutableStateOf("") }
    var pollOpts by rememberSaveable { mutableStateOf("") }
    var caption by rememberSaveable { mutableStateOf("") }
    var photoBusy by remember { mutableStateOf(false) }
    var localTags by remember { mutableStateOf<List<String>?>(null) }
    var captureFile by remember { mutableStateOf<java.io.File?>(null) }
    var showPhotoChoice by remember { mutableStateOf(false) }

    LaunchedEffect(gid, eid, tick) {
        withContext(Dispatchers.IO) {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                if (ev == null) ev = fetchEvent(context, gid, eid)
                d = AccountClient.groupEventDeep(secret, gid, eid).optJSONObject("deep")?.optJSONObject("dinner")
            }.onFailure { err = "讀不到聚餐資料，請稍後再試。".tr }
        }
    }
    LaunchedEffect(gid, eid) { while (true) { delay(5_000); tick++ } }

    val host = ev?.optString("host").orEmpty()
    val manager = host == account || group?.owner == account
    fun act(action: String, body: JSONObject = JSONObject()) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                    val r = AccountClient.groupEventDeepAction(secret, gid, eid, "dinner", action, body)
                    val dd = r.optJSONObject("deep")
                    (dd?.optJSONObject("dinner") ?: dd)?.let { d = it }
                }
                err = null
            } catch (e: Exception) { err = "操作失敗，請稍後再試。".tr } finally { busy = false; tick++ }
        }
    }
    fun nameOf(contact: String): String {
        if (contact == account) return "你".tr
        group?.members?.firstOrNull { it.id == contact }?.name?.takeIf { it.isNotBlank() }?.let { return it }
        ev?.optJSONObject("attendees")?.let { att ->
            for (k in listOf("going", "declined", "not_replied")) {
                val arr = att.optJSONArray(k) ?: continue
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optString("contact") == contact) return o.optString("name").ifBlank { contact }
                }
            }
        }
        return contact
    }

    val block = d
    val res = block?.optJSONObject("reservation")
    val heldUntil = res?.optLong("held_until")?.takeIf { it > 0 }
    val resAt = res?.optLong("at")?.takeIf { it > 0 }
    val bill = block?.optJSONObject("bill")
    val total = bill?.optDouble("total", 0.0) ?: 0.0
    val billItems = bill?.optJSONArray("items") ?: JSONArray()
    val payers = bill?.optJSONArray("payers") ?: JSONArray()
    val paidTotal = (0 until payers.length()).sumOf { payers.optJSONObject(it)?.optDouble("amount", 0.0) ?: 0.0 }
    val going = ev?.optInt("going", 0) ?: 0
    val heads = maxOf(going, 1)
    val dietary = block?.optJSONArray("dietary") ?: JSONArray()
    val checkins = block?.optJSONArray("checkins") ?: JSONArray()
    val polls = block?.optJSONArray("polls") ?: JSONArray()
    val myPay = (0 until payers.length()).firstOrNull { payers.optJSONObject(it)?.optString("contact") == account }
        ?.let { payers.optJSONObject(it)?.optDouble("amount", 0.0) ?: 0.0 }
    val curTags = localTags ?: (0 until dietary.length()).firstOrNull { dietary.optJSONObject(it)?.optString("contact") == account }
        ?.let { i -> dietary.optJSONObject(i)?.optJSONArray("tags")?.let { t -> (0 until t.length()).map { t.optString(it) } } } ?: emptyList()
    // 忌口彙整計數
    val tagCount = linkedMapOf<String, Int>()
    (0 until dietary.length()).forEach { i ->
        val e = dietary.optJSONObject(i) ?: return@forEach
        val tags = e.optJSONArray("tags")?.let { t -> (0 until t.length()).map { t.optString(it) } } ?: emptyList()
        tags.forEach { tagCount[it] = (tagCount[it] ?: 0) + 1 }
    }
    val dietSummary = if (tagCount.isEmpty()) "" else tagCount.entries.joinToString("、") { "{0} 人{1}".trf(it.value, it.key) }

    LaunchedEffect(block?.toString()?.hashCode()) {
        localTags = null
        (0 until dietary.length()).firstOrNull { dietary.optJSONObject(it)?.optString("contact") == account }?.let { i ->
            noteText = dietary.optJSONObject(i)?.optString("note").orEmpty()
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) uploadCheckin(context, scope, gid, eid, uri, caption) { ok, msg ->
            if (ok) { caption = ""; err = null; tick++ } else err = msg
        }
    }
    // 拍照打卡＝也可以「現在拍一張」（系統相機，FileProvider cache/camera），不是只有相簿挑照片
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = captureFile; captureFile = null
        if (ok && f != null && f.length() > 0) {
            photoBusy = true
            uploadCheckin(context, scope, gid, eid, Uri.fromFile(f), caption) { ok2, msg ->
                photoBusy = false
                if (ok2) { caption = ""; err = null; tick++ } else err = msg
                runCatching { f.delete() }
            }
        } else runCatching { f?.delete() }
    }
    val openCamera = rememberCameraAccess {
        val (f, uri) = FoodPhotos.newCaptureUri(context)
        captureFile = f
        runCatching { camera.launch(uri) }
    }

    Column(Modifier.fillMaxSize().testTag("deepDinner").verticalScroll(rememberScrollState())
        .background(Brush.verticalGradient(listOf(tintNight(Color(0xFF3A1D0F)), tintNight(Color(0xFF170D07)), tintNight(Color(0xFF1E110A)))))
        .padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.heightIn(min = 40.dp).background(tintNight(Color(0xFF16233C)), CircleShape)
                .border(1.dp, tintNight(Color(0xFF2A3C5E)), CircleShape).touch("dinnerDeepBack") { onBack() }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center) { Ink("‹ " + "活動詳情".tr, 14.08f, ice, 900) }
            W(9f)
            Label("🍲 " + "聚餐深度頁".tr, 20.8f, snow, 700, modifier = Modifier.weight(1f), spacing = .04f, serif = true)
            val tagText = when {
                res != null && resAt != null && res.optString("place").isNotBlank() -> "訂位已確認".tr
                res != null && res.optString("place").isNotBlank() -> "已設定訂位".tr
                else -> "還沒訂位".tr
            }
            Ink(tagText, 12.48f, tintNight(Color(0xFF86E7C0)), 900, 21f,
                Modifier.background(mint.copy(.14f), CircleShape).border(1.dp, mint.copy(.55f), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp))
        }
        H(8f)
        // Dylan 2026-12-20：深度卡第二列（各種卡星星列）不要顯示了
        H(13f)

        // 訂位卡（單人／群組共用）
        DinnerCard(160, pad = 15) {
            val ps = res?.optInt("party_size", 0) ?: 0
            Ink((ev?.optString("title").orEmpty().ifBlank { "聚餐".tr }) + (if (ps > 0) " · {0} 人".trf(ps) else ""), 15.68f, line = 24f)
            H(6f)
            Ink(listOfNotNull(resAt?.let { fmtAt(it) }, res?.optString("place")?.takeIf { it.isNotBlank() }).joinToString(" · ").ifBlank { "時間、地點待定".tr }, 12.8f, tan, 700, 22f)
            if (heldUntil != null) {
                val hc = Calendar.getInstance().apply { timeInMillis = heldUntil }
                H(6f)
                Ink("保留至 {0}".trf("%02d:%02d".format(hc.get(Calendar.HOUR_OF_DAY), hc.get(Calendar.MINUTE))), 13.76f, amber, 900, 23f, Modifier.align(Alignment.End))
            }
            H(8f)
            if (dietSummary.isNotBlank())
                Label("忌口已先傳餐廳：{0}，上菜前店家會再確認。".trf(dietSummary), 13.12f, tan, 400, 21f,
                    Modifier.padding(horizontal = 2.dp), strong = listOf(dietSummary), strongColor = snow)
            else DinnerNote("還沒有人填忌口。".tr)
            if (res?.optString("by").orEmpty().isNotBlank()) { H(4f); DinnerNote("由 {0} 更新".trf(nameOf(res?.optString("by").orEmpty()))) }
        }
        H(13f)

        if (!showGroup) {
            // ---------------- 單人：我的 ----------------
            DinnerCard(150) {
                val voted = (0 until polls.length()).count { i -> (polls.optJSONObject(i)?.opt("my_vote") as? String).orEmpty().isNotBlank() }
                DinnerTitle("🗳 " + "我的點餐投票".tr, if (polls.length() > 0) "{0} 題 · 已投 {1}".trf(polls.length(), voted) else "")
                if (polls.length() == 0) { H(8f); DinnerNote("還沒有點餐投票。主辦人可在群組頁建立，大家投想吃的菜。".tr) }
                (0 until polls.length()).forEach { i ->
                    val p = polls.optJSONObject(i) ?: return@forEach
                    val pid = p.optString("id")
                    val closed = p.optBoolean("closed")
                    val myVote = (p.opt("my_vote") as? String).orEmpty()
                    H(10f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Ink(p.optString("question").ifBlank { "點餐投票".tr }, 14.72f, snow, 900, 22f, Modifier.weight(1f))
                        if (closed) Ink("已截止".tr, 11.5f, biscuit, 800, 18f)
                    }
                    val opts = p.optJSONArray("options") ?: JSONArray()
                    val totalVotes = (0 until opts.length()).sumOf { opts.optJSONObject(it)?.optInt("votes", 0) ?: 0 }.coerceAtLeast(1)
                    (0 until opts.length()).forEach { j ->
                        val op = opts.optJSONObject(j) ?: return@forEach
                        val oid = op.optString("id")
                        val mine = oid.isNotBlank() && oid == myVote
                        val votes = op.optInt("votes", 0)
                        val shape = Paper.round(14.dp)
                        Box(Modifier.fillMaxWidth().padding(top = 7.dp).heightIn(min = 60.dp).clip(shape).background(coffee)
                            .border(if (mine) 2.dp else 1.dp, if (mine) amber else toast, shape)
                            .then(if (!closed) Modifier.touch("dinnerPollVote:$pid:$oid") {
                                scope.launch {
                                    runCatching {
                                        val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                                        withContext(Dispatchers.IO) { AccountClient.groupEventPollVote(secret, gid, eid, pid, oid) }
                                    }.onFailure { err = "投票失敗，請稍後再試。".tr }
                                    tick++
                                }
                            } else Modifier), contentAlignment = Alignment.CenterStart) {
                            Box(Modifier.matchParentSize()) {
                                Spacer(Modifier.fillMaxHeight().fillMaxWidth(votes.toFloat() / totalVotes).background(tintNight(Color(0xFFE8A33D)).copy(.22f)))
                            }
                            Row(Modifier.padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                                Ink((if (mine) "✓ " else "") + op.optString("text"), 15f, tintNight(Color(0xFFF6E8D8)), 900, 22f, Modifier.weight(1f))
                                Ink("{0} 票".trf(votes), 16f, amber, 900, 22f)
                            }
                        }
                    }
                    H(6f)
                    DinnerNote(if (!closed) "點一道投它；截止前只私下提醒還沒投的人。".tr else "這個投票已截止。".tr, !closed && myVote.isNotBlank())
                }
            }
            H(13f)

            DinnerCard(150) {
                DinnerTitle("🚫 " + "我的忌口".tr, "點了就同步給主辦人與餐廳".tr)
                H(8f)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("不吃辣", "花生過敏", "不吃香菜", "吃素", "少鹽", "不吃海鮮").forEach { opt ->
                        val on = opt in curTags
                        val shape = CircleShape
                        Box(Modifier.heightIn(min = 44.dp).background(if (on) Paper.red else coffee, shape)
                            .border(1.dp, if (on) tintNight(Color(0xFFE86A73)) else chestnut, shape)
                            .touch("dinnerDiet:" + opt) {
                                val next = if (on) curTags - opt else curTags + opt
                                localTags = next
                                val mineNote = (0 until dietary.length()).firstOrNull { dietary.optJSONObject(it)?.optString("contact") == account }
                                    ?.let { i -> dietary.optJSONObject(i)?.optString("note").orEmpty() }.orEmpty().ifBlank { noteText }
                                val arr = JSONArray(); next.forEach { arr.put(it) }
                                act("dietary", JSONObject().put("tags", arr).put("note", mineNote))
                            }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                            Ink((if (on) "✓ " else "") + opt.tr, 14.5f, if (on) snow else tan, 900)
                        }
                    }
                }
                H(10f)
                Box(Modifier.fillMaxWidth()) { Input("其他忌口或餐廳備註（例：蒜泥另外放）".tr, noteText) { noteText = it.take(100) } }
                H(6f)
                DinnerButton("儲存我的忌口".tr) {
                    val arr = JSONArray(); curTags.forEach { arr.put(it) }
                    act("dietary", JSONObject().put("tags", arr).put("note", noteText.trim()))
                }
                H(8f)
                val mineTags = curTags
                DinnerNote(if (mineTags.isEmpty()) "你目前沒有標記忌口；有需要隨時點上面就好。".tr
                    else "你目前標記：{0}。忌口只給這場聚餐的主辦人與餐廳看，不公開到群組。".trf(mineTags.joinToString("、")))
            }
            H(13f)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DinnerCard(150, Modifier.weight(1f), 14) {
                    Ink("🧾 " + "我的分帳".tr, 14f, tan, 900, 23f)
                    H(4f)
                    if (total > 0) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Ink("NT$" + fmtMoney(total / heads), 25f, snow, 900, 34f)
                        }
                        H(4f)
                        Label("總額 {0} ÷ {1} 人 · {2}".trf(fmtMoney(total), heads, if (myPay != null) "你已付 {0}".trf(fmtMoney(myPay)) else "你還沒付".tr), 12.3f, tan, 700, 18f,
                            Modifier.padding(horizontal = 2.dp), strong = listOf(if (myPay != null) "你已付" else "你還沒付"), strongColor = sand)
                        H(6f)
                        if (myPay != null) DinnerButton("✓ " + "已付 {0}".trf(fmtMoney(myPay))) {}
                        else {
                            Box(Modifier.fillMaxWidth()) { Input("我付了多少（例 620）".tr, payText) { payText = it.filter { c -> c.isDigit() || c == '.' }.take(8) } }
                            H(4f)
                            DinnerButton("我已付".tr) {
                                val amt = payText.toDoubleOrNull()
                                if (amt == null || amt < 0) { err = "金額不對".tr; return@DinnerButton }
                                act("paid", JSONObject().put("amount", amt)); payText = ""
                            }
                        }
                    } else {
                        Ink("NT$ --", 25f, snow, 900, 34f)
                        H(4f)
                        Label("還沒設定費用；主辦人可在群組頁輸入分帳項目。".tr, 12.3f, tan, 700, 18f)
                    }
                }
                DinnerCard(150, Modifier.weight(1f), 14) {
                    Ink("🔥 " + "這餐熱量估算".tr, 14f, tan, 900, 23f)
                    H(4f)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Ink("--", 25f, snow, 900, 34f)
                        W(3f); Ink("大卡".tr, 16f, steel, 800, 30f)
                    }
                    H(4f)
                    Label("這餐熱量估算還沒有資料（S1 還沒有菜單熱量）；之後接上再用 AI 估算，僅供參考。".tr, 12.3f, tan, 700, 18f)
                }
            }
            H(13f)

            DinnerCard(150) {
                val mine = (0 until checkins.length()).filter { i -> checkins.optJSONObject(i)?.optString("by") == account }
                DinnerTitle("📸 " + "我的美食打卡".tr, if (mine.isNotEmpty()) "{0} 張".trf(mine.size) else "")
                H(10f)
                if (mine.isEmpty()) DinnerNote("還沒有打卡照片。拍一張，貼在這場聚餐的打卡牆上。".tr)
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    mine.forEach { i ->
                        val ph = checkins.optJSONObject(i) ?: return@forEach
                        Column(Modifier.width(112.dp)) {
                            EventPhotoThumb(gid, ph.optString("media_id"))
                            ph.optString("caption").takeIf { it.isNotBlank() }?.let { c -> Ink(c, 12.5f, sand, 700, 18f, Modifier.padding(top = 3.dp)) }
                        }
                    }
                }
                H(8f)
                Box(Modifier.fillMaxWidth()) { Input("照片說明（選填）".tr, caption) { caption = it.take(80) } }
                H(6f)
                if (!showPhotoChoice) DinnerButton(if (photoBusy) "照片上傳中…".tr else "📸 " + "拍照打卡".tr) {
                    if (!photoBusy) showPhotoChoice = true
                } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { DinnerButton("📷 " + "現在拍一張".tr) { showPhotoChoice = false; if (!photoBusy) openCamera() } }
                    Box(Modifier.weight(1f)) { DinnerButton("🖼 " + "從相簿選".tr, gold = false) {
                        showPhotoChoice = false
                        if (!photoBusy) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    } }
                }
                H(8f)
                DinnerNote("打卡照片只貼這場活動的打卡牆；想讓群外朋友看，再從佈告欄分享。".tr)
            }
        } else {
            // ---------------- 群組：全組 ----------------
            DinnerCard(150) {
                val allOpts = mutableListOf<Pair<String, Int>>()   // 菜名 → 票數（跨題彙總，只作結果顯示）
                (0 until polls.length()).forEach { i ->
                    val opts = polls.optJSONObject(i)?.optJSONArray("options") ?: JSONArray()
                    (0 until opts.length()).forEach { j -> opts.optJSONObject(j)?.let { o -> allOpts += o.optString("text") to o.optInt("votes", 0) } }
                }
                DinnerTitle("🗳 " + "點餐投票結果".tr, if (polls.length() > 0) "共 {0} 票".trf(allOpts.sumOf { it.second }) else "")
                if (polls.length() == 0) { H(8f); DinnerNote("還沒有點餐投票。主辦人可以在下面建立。".tr) }
                (0 until polls.length()).forEach { i ->
                    val p = polls.optJSONObject(i) ?: return@forEach
                    val closed = p.optBoolean("closed")
                    val myVote = (p.opt("my_vote") as? String).orEmpty()
                    H(10f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Ink(p.optString("question").ifBlank { "點餐投票".tr }, 14.72f, snow, 900, 22f, Modifier.weight(1f))
                        if (closed) Ink("已截止".tr, 11.5f, biscuit, 800, 18f)
                    }
                    val opts = p.optJSONArray("options") ?: JSONArray()
                    val totalVotes = (0 until opts.length()).sumOf { opts.optJSONObject(it)?.optInt("votes", 0) ?: 0 }.coerceAtLeast(1)
                    val maxVotes = ((0 until opts.length()).maxOfOrNull { opts.optJSONObject(it)?.optInt("votes", 0) ?: 0 } ?: 0).coerceAtLeast(1)
                    (0 until opts.length()).sortedByDescending { opts.optJSONObject(it)?.optInt("votes", 0) ?: 0 }.forEachIndexed { rank, j ->
                        val op = opts.optJSONObject(j) ?: return@forEachIndexed
                        val votes = op.optInt("votes", 0)
                        val mine = op.optString("id").isNotBlank() && op.optString("id") == myVote
                        val shape = Paper.round(14.dp)
                        Box(Modifier.fillMaxWidth().padding(top = 7.dp).heightIn(min = 54.dp).clip(shape).background(coffee)
                            .border(if (mine) 2.dp else 1.dp, if (mine) amber else toast, shape)
                            .then(if (!closed) Modifier.touch("dinnerPollVote:" + p.optString("id") + ":" + op.optString("id")) {
                                scope.launch {
                                    runCatching {
                                        val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                                        withContext(Dispatchers.IO) { AccountClient.groupEventPollVote(secret, gid, eid, p.optString("id"), op.optString("id")) }
                                    }.onFailure { err = "投票失敗，請稍後再試。".tr }
                                    tick++
                                }
                            } else Modifier), contentAlignment = Alignment.CenterStart) {
                            Box(Modifier.matchParentSize()) {
                                Spacer(Modifier.fillMaxHeight().fillMaxWidth(votes.toFloat() / maxVotes).background(tintNight(Color(0xFFE8A33D)).copy(.22f)))
                            }
                            Row(Modifier.padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                                Ink((if (rank == 0 && votes > 0) "🏅 " else "") + (if (mine) "✓ " else "") + op.optString("text"), 15f, tintNight(Color(0xFFF6E8D8)), 900, 22f, Modifier.weight(1f))
                                Ink("{0} 票".trf(votes), 16f, amber, 900, 22f)
                            }
                        }
                    }
                    if (manager && !closed) {
                        H(6f)
                        Box(Modifier.heightIn(min = 40.dp).touch("dinnerPollClose:${p.optString("id")}") { scope.launch {
                            runCatching {
                                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                                withContext(Dispatchers.IO) { AccountClient.groupEventPollAction(secret, gid, eid, p.optString("id"), "close") }
                            }.onFailure { err = "操作失敗，請稍後再試。".tr }
                            tick++
                        } }.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) { Ink("截止投票".tr, 13.5f, ice, 800, 20f) }
                    }
                }
                H(6f)
                DinnerNote("前兩名進菜單；平手由主辦人決定。".tr)
            }
            H(13f)

            DinnerCard(150) {
                DinnerTitle("🚫 " + "全員忌口彙整".tr, if (dietary.length() > 0) "{0} 人已填".trf(dietary.length()) else "")
                H(8f)
                if (dietary.length() == 0) DinnerNote("還沒有人填忌口。".tr)
                (0 until dietary.length()).forEach { i ->
                    val e = dietary.optJSONObject(i) ?: return@forEach
                    val tags = e.optJSONArray("tags")?.let { t -> (0 until t.length()).map { t.optString(it) } } ?: emptyList()
                    val mine = e.optString("contact") == account
                    val text = listOf(tags.joinToString("、"), e.optString("note")).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "無忌口".tr }
                    H(4f)
                    Ink((if (mine) "你".tr else nameOf(e.optString("contact"))) + "：" + text, 13.8f, if (mine) amber else sand, 700, 21f)
                }
                if (tagCount.isNotEmpty()) { H(6f); DinnerNote("彙整：" + tagCount.entries.joinToString("、") { "{0} 人{1}".trf(it.value, it.key) }) }
                if (dietary.length() > 0) {
                    H(8f)
                    DinnerButton("📋 " + "複製忌口彙整給餐廳".tr, gold = false) {
                        val sb = StringBuilder()
                        sb.append("【{0}】忌口彙整 ".trf(ev?.optString("title").orEmpty().ifBlank { "聚餐".tr })).append("\n")
                        (0 until dietary.length()).forEach { i ->
                            val e = dietary.optJSONObject(i) ?: return@forEach
                            val tags = e.optJSONArray("tags")?.let { t -> (0 until t.length()).map { t.optString(it) } } ?: emptyList()
                            sb.append(if (e.optString("contact") == account) "你".tr else nameOf(e.optString("contact"))).append("：")
                                .append(listOf(tags.joinToString("、"), e.optString("note")).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "無忌口".tr }).append("\n")
                        }
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("dinner-dietary", sb.toString()))
                        err = "已複製忌口彙整，可貼給餐廳。".tr
                    }
                }
                H(6f)
                DinnerNote("忌口只給這場聚餐的主辦人與餐廳看，不公開到群組。".tr)
            }
            H(13f)

            DinnerCard(150) {
                DinnerTitle("🧾 " + "分帳總表".tr, if (total > 0) "總額 {0} · 每人 {1}".trf(fmtMoney(total), fmtMoney(total / heads)) else "")
                H(8f)
                if (total <= 0) DinnerNote("還沒設定費用。主辦人可在下面輸入各項費用（例：桌菜 4800）。".tr)
                if (billItems.length() > 0) (0 until billItems.length()).forEach { i ->
                    val it = billItems.optJSONObject(i) ?: return@forEach
                    H(3f)
                    Ink("・" + it.optString("label") + "　" + fmtMoney(it.optDouble("amount", 0.0)), 13.8f, sand, 700, 21f)
                }
                if (total > 0) {
                    H(6f)
                    DinnerNote("參加 {0} 人 · 已收 {1} · 未收 {2}".trf(going, fmtMoney(paidTotal), fmtMoney((total - paidTotal).coerceAtLeast(0.0))))
                    // 全員名單：已付 ✓／未付
                    val att = ev?.optJSONObject("attendees")?.optJSONArray("going")
                    val names = (0 until (att?.length() ?: 0)).mapNotNull { i -> att?.optJSONObject(i)?.let { o -> o.optString("contact") to o.optString("name").ifBlank { o.optString("contact") } } }
                    if (names.isNotEmpty()) {
                        H(8f)
                        names.forEach { (cid, nm) ->
                            val paid = payers.optJSONObject((0 until payers.length()).firstOrNull { payers.optJSONObject(it)?.optString("contact") == cid } ?: -1)
                            val amt = (0 until payers.length()).firstOrNull { payers.optJSONObject(it)?.optString("contact") == cid }?.let { payers.optJSONObject(it)?.optDouble("amount", 0.0) }
                            H(3f)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Ink((if (amt != null) "✓ " else "○ ") + (if (cid == account) "你".tr else nm), 13.8f, if (amt != null) tintNight(Color(0xFF9FD8B4)) else sand, 700, 21f, Modifier.weight(1f))
                                Ink(if (amt != null) "已付 {0}".trf(fmtMoney(amt)) else "未付".tr, 12.5f, if (amt != null) tintNight(Color(0xFF9FD8B4)) else tan, 700, 20f)
                            }
                        }
                    }
                    (0 until payers.length()).forEach { i ->
                        val p = payers.optJSONObject(i) ?: return@forEach
                        if (names.none { it.first == p.optString("contact") }) {
                            H(3f)
                            Ink("✓ " + nameOf(p.optString("contact")) + "　" + fmtMoney(p.optDouble("amount", 0.0)), 13.5f, tintNight(Color(0xFF9FD8B4)), 800, 21f)
                        }
                    }
                    if (myPay != null) { H(6f); DinnerNote("我已付 {0}".trf(fmtMoney(myPay)), true) }
                }
                if (total > 0 && myPay == null) {
                    H(8f)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { Input("我付了多少（例 620）".tr, payText) { payText = it.filter { c -> c.isDigit() || c == '.' }.take(8) } }
                        Box(Modifier.weight(1f)) { DinnerButton("我已付".tr) {
                            val amt = payText.toDoubleOrNull()
                            if (amt == null || amt < 0) { err = "金額不對".tr; return@DinnerButton }
                            act("paid", JSONObject().put("amount", amt)); payText = ""
                        } }
                    }
                }
                if (manager) {
                    H(10f)
                    DinnerTitle("編輯分帳項目".tr, "主辦人 · 每行「名稱 金額」".tr)
                    H(4f)
                    Box(Modifier.fillMaxWidth()) { Input("例：桌菜 4800／飲料 400（每行一項）".tr, billText) { billText = it.take(600) } }
                    H(6f)
                    DinnerButton(if (total > 0) "更新分帳總表".tr else "建立分帳總表".tr) {
                        val items2 = JSONArray()
                        var sum = 0.0
                        billText.split("\n").forEach { line ->
                            val t = line.trim(); if (t.isBlank()) return@forEach
                            val m = Regex("^(.+?)\\s+([0-9]+(?:\\.[0-9]+)?)$").find(t) ?: return@forEach
                            val label = m.groupValues[1].trim(); val amt = m.groupValues[2].toDoubleOrNull() ?: return@forEach
                            if (label.isNotEmpty() && amt >= 0) { items2.put(JSONObject().put("label", label.take(40)).put("amount", amt)); sum += amt }
                        }
                        if (items2.length() == 0) { err = "格式：每行「名稱 金額」，例如 桌菜 4800".tr; return@DinnerButton }
                        val totalRounded = if (sum % 1.0 == 0.0) sum.toLong() else sum
                        act("bill", JSONObject().put("items", items2).put("total", totalRounded).put("currency", "TWD"))
                        billText = ""
                    }
                    DinnerNote("已經有人付的紀錄會保留；更新只換項目與總額。".tr)
                }
            }
            H(13f)

            DinnerCard(150) {
                DinnerTitle("📸 " + "美食打卡牆".tr, if (checkins.length() > 0) "{0} 張".trf(checkins.length()) else "")
                H(10f)
                if (checkins.length() == 0) DinnerNote("還沒有打卡照片。拍一張，貼在這場聚餐的打卡牆上。".tr)
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    (0 until checkins.length()).forEach { i ->
                        val ph = checkins.optJSONObject(i) ?: return@forEach
                        Column(Modifier.width(112.dp)) {
                            EventPhotoThumb(gid, ph.optString("media_id"))
                            Row(Modifier.padding(top = 3.dp)) {
                                Ink(nameOf(ph.optString("by")), 11.5f, tan, 700, 16f, Modifier.weight(1f))
                            }
                            ph.optString("caption").takeIf { it.isNotBlank() }?.let { c -> Ink(c, 12.5f, sand, 700, 18f) }
                        }
                    }
                }
            }
            if (manager) {
                H(13f)
                DinnerCard(150) {
                    DinnerTitle("⚙ " + "主辦人設定".tr, "只有主辦人／群管理者看得到".tr)
                    H(8f)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { Input("餐廳／地點".tr, placeText.ifEmpty { res?.optString("place").orEmpty() }) { placeText = it.take(60) } }
                        Box(Modifier.weight(1f)) { Input("時間（例 12/27 18:30）".tr, timeText) { timeText = it.take(30) } }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { Input("人數".tr, partyText.ifEmpty { res?.optInt("party_size", 0)?.takeIf { it > 0 }?.toString().orEmpty() }) { partyText = it.filter { c -> c.isDigit() }.take(3) } }
                        Box(Modifier.weight(1f)) { Input("保留至（例 18:45）".tr, holdText) { holdText = it.take(6) } }
                    }
                    H(8f)
                    DinnerButton(if (busy) "送出中…".tr else "儲存訂位".tr) {
                        val at = parseDateTime(timeText) ?: resAt
                        val ps = partyText.toIntOrNull() ?: res?.optInt("party_size", 0)?.takeIf { it > 0 }
                        val pl = placeText.trim().ifEmpty { res?.optString("place").orEmpty() }.ifBlank { null }
                        val hu = parseClock(holdText) ?: heldUntil
                        if (at == null && pl == null && ps == null) { err = "請填餐廳、時間或人數".tr; return@DinnerButton }
                        val body = JSONObject()
                        at?.let { body.put("at", it) }; ps?.let { body.put("party_size", it) }
                        pl?.let { body.put("place", it) }; hu?.let { body.put("held_until", it) }
                        act("reservation", body)
                        timeText = ""; holdText = ""
                    }
                    H(10f)
                    DinnerTitle("＋ " + "建立點餐投票".tr, "")
                    H(4f)
                    Box(Modifier.fillMaxWidth()) { Input("題目（例：這次點什麼？）".tr, pollQ) { pollQ = it.take(80) } }
                    Box(Modifier.fillMaxWidth()) { Input("選項（每行一個，例：三杯雞）".tr, pollOpts) { pollOpts = it.take(400) } }
                    H(6f)
                    DinnerButton(if (busy) "送出中…".tr else "建立投票".tr) {
                        val q = pollQ.trim()
                        val parts = pollOpts.split("\n", "、", ",").map { it.trim() }.filter { it.isNotBlank() }
                        if (q.isBlank()) { err = "投票題目不能空白".tr; return@DinnerButton }
                        if (parts.size < 2) { err = "至少兩個選項".tr; return@DinnerButton }
                        val opts = JSONArray(); parts.forEach { t -> opts.put(t.take(40)) }
                        if (busy) return@DinnerButton
                        busy = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                                    AccountClient.groupEventPollCreate(secret, gid, eid, JSONObject().put("question", q.take(80)).put("kind", "general").put("options", opts))
                                }
                                pollQ = ""; pollOpts = ""; err = null
                            } catch (e: Exception) { err = "建立投票失敗，請稍後再試。".tr } finally { busy = false; tick++ }
                        }
                    }
                }
            }
        }
        err?.let { H(10f); Ink(it, 13.5f, tintNight(Color(0xFFF2A0A8)), 800, 21f, Modifier.padding(horizontal = 2.dp)) }
        H(14f)
    }
}

private fun uploadCheckin(context: Context, scope: kotlinx.coroutines.CoroutineScope, gid: String, eid: String, uri: Uri,
                          caption: String, done: (Boolean, String?) -> Unit) {
    scope.launch {
        try {
            withContext(Dispatchers.IO) {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                val (bytes, thumb) = eventPhotoBytes(context, uri)
                if (bytes.size > 10 * 1024 * 1024) error("照片太大（上限 10MB）")
                val mid = AccountClient.uploadGroupMediaBytes(secret, gid, "photo", "image/jpeg", "photo.jpg", bytes, thumb)
                val body = JSONObject().put("media_id", mid)
                if (caption.isNotBlank()) body.put("caption", caption.trim().take(80))
                AccountClient.groupEventDeepAction(secret, gid, eid, "dinner", "checkin", body)
            }
            done(true, null)
        } catch (e: Exception) { done(false, "照片打卡失敗，請稍後再試。".tr) }
    }
}

/** 解析「18:45」→ 今天的該時刻毫秒（保留時間用）；解析不到回 null。 */
private fun parseClock(text: String): Long? {
    val m = Regex("^(\\d{1,2})\\s*:?\\s*(\\d{2})$").find(text.trim()) ?: return null
    val h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toInt()
    if (h !in 0..23 || mi !in 0..59) return null
    return Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, mi); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

/** 金額：整數不加小數（與 AccountEventUi 一致）。 */
private fun fmtMoney(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else "%.1f".format(v)
