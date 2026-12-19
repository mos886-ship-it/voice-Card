package com.example.wristai.ui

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * A24 活動深度專頁（真活動資料）：路由 accgroup|accteam/<gid>/event/<eid>/deep/<module>。
 * 這輪先接羽球記分板（badminton）；其餘 module 先轉到設計稿深度頁（ActivityScreens.deepLink），下一輪改吃真資料。
 */
@Composable internal fun LiveEventDeep(gid: String, eid: String, module: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
    if (module == "dinner") { LiveDeepDinner(gid, eid, onBack); return }
    if (module == "hiking") { LiveDeepHiking(gid, eid, onBack); return }
    if (module != "badminton") {
        val demo = when (module) { "hiking" -> "hiking"; "cycling" -> "ride"; "golf" -> "golf"; "dinner" -> "dinner"; "care" -> "care"; else -> "all" }
        LaunchedEffect(Unit) { onOpen(demo) }
        return
    }
    LiveDeepBadminton(gid, eid, onBack)
}

@Composable private fun LiveDeepBadminton(gid: String, eid: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = AccountStore.contact(context).orEmpty()
    val group = AccountGroupsStore.find(gid)
    var ev by remember(eid) { mutableStateOf<JSONObject?>(null) }
    var b by remember(eid) { mutableStateOf<JSONObject?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var targetText by rememberSaveable { mutableStateOf("") }
    var courtText by rememberSaveable { mutableStateOf("") }
    var feeText by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(gid, eid, tick) {
        withContext(Dispatchers.IO) {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                if (ev == null) ev = fetchEvent(context, gid, eid)
                b = AccountClient.groupEventDeep(secret, gid, eid).optJSONObject("deep")?.optJSONObject("badminton")
            }.onFailure { err = "讀不到記分板，請稍後再試。".tr }
        }
    }
    LaunchedEffect(gid, eid) { while (true) { delay(5_000); tick++ } }
    val host = ev?.optString("host").orEmpty()
    val manager = host == account || (group?.owner == account)
    fun act(action: String, body: JSONObject = JSONObject()) {
        if (busy) return
        busy = true
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                    val r = AccountClient.groupEventDeepAction(secret, gid, eid, "badminton", action, body)
                    val dd = r.optJSONObject("deep")
                    (dd?.optJSONObject("badminton") ?: dd)?.let { b = it }
                }.onFailure { err = "操作失敗，請稍後再試。".tr }
            }
            busy = false
            tick++
        }
    }
    val block = b
    val roster = block?.optJSONArray("roster") ?: JSONArray()
    fun name(contact: String): String {
        (0 until roster.length()).forEach { i ->
            val r = roster.optJSONObject(i) ?: return@forEach
            if (r.optString("contact") == contact) return r.optString("name").ifBlank { contact }
        }
        return contact
    }
    val matches = block?.optJSONArray("matches") ?: JSONArray()
    val all = (0 until matches.length()).mapNotNull { matches.optJSONObject(it) }
    val active = all.lastOrNull { !it.optBoolean("done") }
    val shown = active ?: all.lastOrNull()
    val gameIdx = shown?.optJSONArray("ends")?.length() ?: 0
    val scA = shown?.optJSONObject("score")?.optJSONArray("a")
    val scB = shown?.optJSONObject("score")?.optJSONArray("b")
    val rawA = scA?.optInt(gameIdx, 0) ?: 0
    val rawB = scB?.optInt(gameIdx, 0) ?: 0
    val target = block?.optInt("target") ?: 21
    val bestOf = block?.optInt("best_of") ?: 3
    val sidesObj = shown?.optJSONObject("sides")
    val arrA = sidesObj?.optJSONArray("a") ?: JSONArray()
    val arrB = sidesObj?.optJSONArray("b") ?: JSONArray()
    // 我方＝自己所在的一邊（自己不在場上就預設 a 邊）
    val mineIsB = (0 until arrB.length()).any { arrB.optString(it) == account }
    val myArr = if (mineIsB) arrB else arrA
    val theirArr = if (mineIsB) arrA else arrB
    val sideA = (0 until myArr.length()).map { name(myArr.optString(it)) }
    val sideB = (0 until theirArr.length()).map { name(theirArr.optString(it)) }
    val mySideKey = if (mineIsB) "b" else "a"
    val theirSideKey = if (mineIsB) "a" else "b"
    val us = if (mineIsB) rawB else rawA
    val them = if (mineIsB) rawA else rawB
    val fee = block?.optDouble("venue_fee", 0.0) ?: 0.0
    val endsA = shown?.optJSONObject("score")?.optJSONArray("a")
    val endsB = shown?.optJSONObject("score")?.optJSONArray("b")
    val ends = shown?.optJSONArray("ends")
    val live = if (active == null) (if (block?.optBoolean("needs_rotation") == true) "等待下一輪".tr else if (all.isEmpty()) "尚未開賽".tr else "比賽結束".tr) else "第 %d 局".tr.format(gameIdx + 1)
    Column(Modifier.fillMaxSize().background(tintNight(Color(0xFF100E06))).verticalScroll(rememberScrollState())
        .background(Brush.verticalGradient(listOf(tintNight(Color(0xFF161408)), tintNight(Color(0xFF100E06)))))
        .padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 22.dp)) {
        NightHead("🏸 羽球記分板", live, active != null) { onBack() }
        H(8f)
        // Dylan 2026-12-20：深度卡第二列（各種卡星星列）不要顯示了
        H(13f)
        NightCard(if (active != null) 653 else 220) {
            val court = block?.optString("court").orEmpty().ifBlank { "-" }
            Ink((if (block?.optBoolean("doubles") == true) ("🏸 " + "%s · 雙打".tr.format(court)) else ("🏸 " + "%s · 單打".tr.format(court))), 16f, line = 27f)
            H(8f)
            Ink("%d 分制 · %d 局 %d 勝".tr.format(target, bestOf, (bestOf + 1) / 2), 12.8f, steel, 800, 19f, Modifier.align(Alignment.End))
            H(13f)
            if (shown == null) {
                Ink(if (manager) "還沒有比賽。按下面「下一輪輪替」排出第一場。" else "還沒有比賽，等主辦人排第一場。".tr, 14.4f, ice, 600, 22f)
            } else {
                Row(Modifier.fillMaxWidth().heightIn(min = 120.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Ink(sideA.joinToString(" ＋ ").ifBlank { "我方".tr }, 15f, line = 21f, center = true)
                        Ink("我方".tr, 13f, slate, line = 21f)
                        if (active != null && shown.optString("serving") in sideA) Ink("🏸 " + name(shown.optString("serving")).take(1) + "發球", 13f, amber, 900, 21f, center = true)
                    }
                    W(8f)
                    Ink(us.toString(), 73f, weight = 900, line = 92f, mod = Modifier.width(86.dp).offset(y = 3.dp), center = true)
                    Ink(":", 41f, tintNight(Color(0xFF556D95)), 900, 65f, Modifier.width(21.dp).offset(y = 13.dp), true)
                    Ink(them.toString(), 73f, weight = 900, line = 92f, mod = Modifier.width(86.dp).offset(y = 3.dp), center = true)
                    W(8f)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Ink(sideB.joinToString(" ＋ ").ifBlank { "對方".tr }, 15f, line = 21f, center = true)
                        Ink("對方".tr, 13f, slate, line = 21f)
                        if (active != null && shown.optString("serving") in sideB) Ink("🏸 " + name(shown.optString("serving")).take(1) + "發球", 13f, amber, 900, 21f, center = true)
                    }
                }
                H(9.5f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(bestOf.coerceIn(1, 3)) { i ->
                        val done = ends != null && i < ends.length()
                        val isCur = active != null && i == gameIdx
                        val gA = endsA?.optInt(i, 0) ?: 0
                        val gB = endsB?.optInt(i, 0) ?: 0
                        val ga = if (mineIsB) gB else gA
                        val gb = if (mineIsB) gA else gB
                        val shape = Paper.round(13.dp)
                        Column(Modifier.weight(1f).heightIn(min = 63.dp).background(courtDark, shape).border(1.14.dp, if (isCur) amber else track, shape),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Ink(gameName(i + 1) + (if (isCur) " · 進行中".tr else ""), 11.52f, steel)
                            val s = when { isCur -> "$us : $them"; done -> "$ga : $gb"; else -> "— : —" }
                            val col = when { isCur -> snow; !done -> snow; ga > gb -> mint; else -> coral }
                            Ink(s, 21f, col, 900, 26f)
                        }
                    }
                }
                H(12f)
                if (active != null) {
                    val mid = active.optString("id")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("＋1 我方得分", "＋1 對方得分").forEachIndexed { i, label ->
                            val shape = Paper.round(16.dp)
                            Column(Modifier.weight(1f).heightIn(min = 65.dp).then(if (i == 0) Modifier.background(ballGold, shape)
                                else Modifier.background(tintNight(Color(0xFF16233C)), shape).border(1.dp, track, shape))
                                .touch(label) { err = null; act("score", JSONObject().put("match_id", mid).put("side", if (i == 0) mySideKey else theirSideKey).put("points", 1)) },
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Ink(label, 16.32f, if (i == 0) tintNight(Color(0xFF261A02)) else snow, 900)
                                Ink(if (i == 0) sideA.joinToString(" ＋ ") else sideB.joinToString(" ＋ "), 11.52f, if (i == 0) tintNight(Color(0xFF493311)) else ice)
                            }
                        }
                    }
                    H(12f)
                    Ink(("第 %d 局 %d : %d".tr.format(gameIdx + 1, us, them)) + " · " + ("按上面按鈕記分，全組同步。".tr), 14.4f, tintNight(Color(0xFF9FD8B4)), 800, 23f, Modifier.padding(horizontal = 2.dp))
                } else {
                    Ink("這場比賽已結束；主辦人可按「下一輪輪替」排下一場。".tr, 14.4f, tintNight(Color(0xFF9FD8B4)), 800, 23f, Modifier.padding(horizontal = 2.dp))
                }
            }
            err?.let { H(8f); Ink(it, 13f, coral, 700, 20f) }
        }
        H(13f)
        // 全組排行（roster）
        NightCard(120) {
            NightTitle("🏆 全組排行".tr, "今晚勝場 · 個人得分".tr)
            H(8f)
            if (roster.length() == 0) Ink("還沒有成員資料。".tr, 13f, slate)
            else (0 until roster.length()).sortedByDescending { roster.optJSONObject(it)?.optInt("wins") ?: 0 }
                .sortedByDescending { roster.optJSONObject(it)?.optInt("points") ?: 0 }.forEach { i ->
                val r = roster.optJSONObject(i) ?: return@forEach
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Ink(r.optString("name").ifBlank { r.optString("contact") }, 13.5f, if (r.optString("contact") == account) amber else snow, 700, 20f, Modifier.weight(1f))
                    if (r.optBoolean("resting")) { Ink("休息".tr, 11.5f, slate, 700, 18f); W(8f) }
                    Ink("%d 勝".tr.format(r.optInt("wins")), 13f, ice, 700, 20f); W(10f)
                    Ink("%d 分".tr.format(r.optInt("points")), 13f, ice, 700, 20f); W(10f)
                    Ink("%d 場".tr.format(r.optInt("played")), 12.5f, slate, 600, 20f)
                }
            }
            H(10f)
            val head = roster.length().coerceAtLeast(1)
            Ink(if (fee > 0) ("🧾 " + "場地費 NT$%s ÷ %d 人，每人 NT$%d".tr.format(fee.toLong().toString(), roster.length(), (fee / head).toInt())) else ("🧾 " + "尚未設定場地費".tr), 13f, ice, 700, 21f)
        }
        if (manager) {
            H(13f)
            NightCard(160) {
                NightTitle("🎛 " + "場地與賽制".tr, "主辦人".tr)
                H(8f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).background(tintNight(Color(0xFF16233C)), Paper.round(12.dp)).border(1.dp, track, Paper.round(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
                        androidx.compose.material3.OutlinedTextField(
                            value = courtText.ifEmpty { block?.optString("court").orEmpty() }, onValueChange = { courtText = it.take(20) },
                            label = { androidx.compose.material3.Text("場地（例 3 號場）".tr) }, singleLine = true)
                    }
                    Box(Modifier.weight(1f).background(tintNight(Color(0xFF16233C)), Paper.round(12.dp)).border(1.dp, track, Paper.round(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
                        androidx.compose.material3.OutlinedTextField(
                            value = targetText.ifEmpty { target.toString() }, onValueChange = { targetText = it.filter { c -> c.isDigit() }.take(2) },
                            label = { androidx.compose.material3.Text("分制".tr) }, singleLine = true)
                    }
                }
                H(8f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).background(tintNight(Color(0xFF16233C)), Paper.round(12.dp)).border(1.dp, track, Paper.round(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
                        androidx.compose.material3.OutlinedTextField(
                            value = feeText.ifEmpty { if (fee > 0) fee.toLong().toString() else "" }, onValueChange = { feeText = it.filter { c -> c.isDigit() }.take(6) },
                            label = { androidx.compose.material3.Text("場地費（總額）".tr) }, singleLine = true)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.fillMaxWidth().heightIn(min = 42.dp).background(ballGold, Paper.round(12.dp)).touch("羽球儲存設定") {
                            val body = JSONObject()
                            targetText.toIntOrNull()?.let { body.put("target", it) }
                            if (courtText.isNotBlank()) body.put("court", courtText)
                            act("setup", body)
                        }, contentAlignment = Alignment.Center) { Ink("儲存賽制".tr, 13.5f, tintNight(Color(0xFF261A02)), 900) }
                        Box(Modifier.fillMaxWidth().heightIn(min = 42.dp).background(tintNight(Color(0xFF16233C)), Paper.round(12.dp)).border(1.dp, track, Paper.round(12.dp)).touch("羽球儲存場地費") {
                            feeText.toIntOrNull()?.let { act("venue_fee", JSONObject().put("amount", it)) }
                        }, contentAlignment = Alignment.Center) { Ink("儲存場地費".tr, 13.5f, ice, 900) }
                    }
                }
            }
            H(13f)
            NightCard(110) {
                NightTitle("🔄 下一輪輪替".tr, "依出賽最少排序".tr)
                H(8f)
                val ordered = (0 until roster.length()).mapNotNull { roster.optJSONObject(it) }
                    .sortedWith(compareBy<JSONObject> { it.optInt("played") }.thenByDescending { it.optInt("points") })
                if (ordered.size < 2) Ink("成員不足，無法排下一輪。".tr, 13f, slate)
                else {
                    val pick = ordered.take(4)
                    val a = pick.take((pick.size / 2).coerceAtLeast(1))
                    val bb = pick.drop(a.size)
                    Ink((a.joinToString(" ＋ ") { it.optString("name").ifBlank { it.optString("contact") } }) + "  vs  " + bb.joinToString(" ＋ ") { it.optString("name").ifBlank { it.optString("contact") } }, 14.5f, snow, 800, 22f)
                    H(6f)
                    Ink("休息：".tr + ordered.drop(pick.size).joinToString("、") { it.optString("name").ifBlank { it.optString("contact") } }.ifBlank { "-" }, 12.5f, slate, 600, 20f)
                    H(8f)
                    Box(Modifier.fillMaxWidth().heightIn(min = 46.dp).background(ballGold, Paper.round(14.dp)).touch("羽球下一輪輪替") {
                        val body = JSONObject()
                            .put("sides", JSONObject().put("a", JSONArray(a.map { it.optString("contact") })).put("b", JSONArray(bb.map { it.optString("contact") })))
                            .put("resting", JSONArray(ordered.drop(pick.size).map { it.optString("contact") }))
                        act("next", body)
                    }, contentAlignment = Alignment.Center) { Ink(("🔄 " + "排下一場".tr), 15f, tintNight(Color(0xFF261A02)), 900) }
                }
            }
        }
    }
}
