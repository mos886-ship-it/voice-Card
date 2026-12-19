package com.example.wristai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.MealPortion
import com.example.voiceai.shared.trf
import com.example.wristai.FoodLog
import com.example.wristai.FoodPhotos
import com.example.wristai.Meeting
import com.example.wristai.MeetingStatus
import com.example.wristai.MeetingStore
import com.example.wristai.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 飲食記錄（補齊 8 頁 data-screen="foodlog"）：逐餐明細，依日期分組（今日、昨日、日期），每天加總大卡。
 * 資料是真的飲食記錄（FoodLog）：餐別、AI 估算熱量與蛋白質、時間、拍照或語音記錄。今天還沒記的早／午／晚餐顯示「還沒記」。
 * 點一餐展開份量、分享與刪除，保留原始分析明細入口。
 */
@Composable internal fun FoodLogPage(
    back: () -> Unit,
    targets: List<Pair<Int, String>> = emptyList(),
    post: (Int, String) -> Boolean = { _, _ -> false },
    open: (String) -> Unit) {
    val context = LocalContext.current
    val meetings by MeetingStore.meetings.collectAsState()
    var expanded by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableIntStateOf(0) }       // 0 全部、1 早餐、2 午餐、3 晚餐
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val meals = meetings.filter { FoodLog.isFood(it.id) && it.status != MeetingStatus.RECORDING }
    val byDay = meals.groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }
    val days = (byDay.keys + today).distinct().sortedDescending().take(14)
    val photos = remember(meals.map { it.id }) { meals.associate { it.id to FoodPhotos.files(context, it.id).isNotEmpty() } }
    Column(Modifier.fillMaxSize().testTag("foodlogBody").verticalScroll(rememberScrollState())
        .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp)) {
        DailyTitle("‹ " + "飲食".tr, R.raw.v2_food, "飲食記錄".tr, "逐餐明細".tr, Daily.goldSoft, tint(Color(0xFF7A5A06)), back)
        DSearch(query, "搜尋餐次：牛肉麵、便當、沙拉…".tr, "fl:search") { query = it }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("全部", "早餐", "午餐", "晚餐").forEachIndexed { i, l -> DPill(l.tr, filter == i, "fl:filter:$i", minWidth = 60f) { filter = i } }
        }
        days.forEach { d ->
            val list = byDay[d].orEmpty().sortedBy { it.createdAt }
                .filter { m -> filter == 0 || slot(m) == filter }
                .filter { m -> query.isBlank() || rowTitle(m).contains(query.trim(), true) }
            val missing = if (d == today && query.isBlank()) (1..3).filter { s -> (filter == 0 || filter == s) && byDay[d].orEmpty().none { slot(it) == s } } else emptyList()
            if (list.isEmpty() && missing.isEmpty()) return@forEach
            val kcal = byDay[d].orEmpty().sumOf { it.nutrition?.kcal ?: 0 }
            val head = listOfNotNull(when (d) { today -> "今日".tr; today.minusDays(1) -> "昨日".tr; else -> null },
                "{0}月{1}日".trf(d.monthValue, d.dayOfMonth), if (kcal > 0) "約 {0} 大卡".trf("%,d".format(kcal)) else null).joinToString(" · ")
            Row(Modifier.padding(top = 18.dp, start = 2.dp, end = 2.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)) {      // 原稿 .timeline-day：日期＋右邊虛線
                Label(head, 14.72f, Daily.navy, 900, 24.29f, modifier = Modifier.testTag("fl:day:$d"))
                val dash = Daily.line2
                androidx.compose.foundation.Canvas(Modifier.weight(1f).height(1.dp)) {
                    drawLine(dash, androidx.compose.ui.geometry.Offset(0f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width, size.height / 2),
                        Daily.hair.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
                }
            }
            DCard(top = 2f, bottom = 2f) {
                val rows = list.map { it as Meeting? } + missing.map { null }
                list.forEachIndexed { i, m ->
                    val s = slot(m)
                    MealRow(emoji(m), s, rowTitle(m), mealLine(m), if (photos[m.id] == true) "拍照記錄".tr else "語音記錄".tr, "fl:row:${m.id}") {
                        expanded = if (expanded == m.id) null else m.id
                    }
                    if (expanded == m.id) key(m.id) {
                        MealEditor(m, targets, post) { open("detail:" + m.id) }
                    }
                    DRule(i < rows.lastIndex)
                }
                missing.forEachIndexed { i, s ->
                    MealRow("🍽", 0, "{0} · 還沒記".trf(listOf("早餐", "午餐", "晚餐")[s - 1].tr), "拍一張或說一聲，大D 幫你算".tr, "待記錄".tr, "fl:missing:$s", red = true) { open("photo") }
                    DRule(list.size + i < rows.lastIndex)
                }
            }
        }
        Row(Modifier.padding(top = 12.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DBigAction("📷 " + "拍照補記".tr, "漏記的餐拍一張補回來".tr, Daily.goldSoft, tint(Color(0xFFDEC98F)), tint(Color(0xFF6B4E08)), "fl:photo", Modifier.weight(1f)) { open("photo") }
            DBigAction("🎙 " + "語音補記".tr, "說那天吃了什麼就好".tr, Daily.azureSoft, Daily.azureLine, Daily.navy, "fl:say", Modifier.weight(1f)) { open("say") }
        }
        DCta("看營養分析 ›".tr, "fl:analysis", Daily.card, Daily.line2) { open("foodanalysis") }
        Label("點任一餐看明細、改份量或刪除；改了之後，飲食總覽、趨勢與「記錄」時間軸的摘要一列會一起更新。熱量為 AI 估算，預設不公開。".tr,
            14.08f, Daily.muted, 400, 23.23f, modifier = Modifier.padding(top = 12.dp))
    }
}

/** 1 早餐、2 午餐、3 晚餐、0 其他（點心、宵夜、飲料）。AI 沒判斷餐別就看時間。 */
@Composable private fun MealEditor(
    m: Meeting, targets: List<Pair<Int, String>>, post: (Int, String) -> Boolean, detail: () -> Unit
) {
    val context = LocalContext.current
    var action by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<Int?>(null) }
    var calories by remember { mutableStateOf(false) }
    val ready = m.status == MeetingStatus.DONE || m.status == MeetingStatus.EXPORTED
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DPill("原始分析".tr, tag = "fl:detail", click = detail)
        if (ready && m.nutrition != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(70 to "小份", 100 to "正常份量", 130 to "大份").forEach { (pct, label) ->
                DPill(label.tr, pct == m.portionPercent, "fl:portion:$pct") {
                    MeetingStore.update(context, m.id) { current ->
                        val base = current.originalNutrition ?: current.nutrition ?: return@update current
                        val from = if (current.originalNutrition == null) current.portionPercent else current.originalPercent
                        fun scale(v: Int) = MealPortion.scale(v, pct, from)
                        current.copy(originalNutrition = base, originalPercent = from, portionPercent = pct,
                            nutrition = base.copy(kcal = scale(base.kcal), protein = scale(base.protein),
                                carbs = scale(base.carbs), fat = scale(base.fat), fiber = scale(base.fiber)))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DPill("分享打卡".tr, tag = "fl:share") {
                target = null
                calories = false
                action = "share"
            }
            if (ready || m.status == MeetingStatus.FAILED) DPill("刪除這一餐".tr, tag = "fl:delete") { action = "delete" }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DPill("改到前一天".tr, tag = "fl:shiftPrev") { shiftDay(context, m, -1) }
            DPill("改到後一天".tr, tag = "fl:shiftNext") { shiftDay(context, m, 1) }
        }
        when (action) {
            "share" -> {
                if (targets.isEmpty()) DP("目前沒有可分享的群組。".tr, Modifier)
                targets.forEach { (id, name) ->
                    DPill(name, target == id, "fl:group:$id") { target = id }
                }
                target?.let { id ->
                    if (targets.any { it.first == id }) {
                        val kcal = m.nutrition?.kcal
                        if (kcal != null) DPill("公開熱量".tr, calories, "fl:kcal") { calories = !calories }
                        // Titles and notes are free text and may themselves contain calories.
                        val preview = "分享打卡".tr + " · " + MealPortion.publicLabel(m.selectedMeal ?: m.nutrition?.meal.orEmpty()).tr +
                            if (calories && kcal != null) " · " + "約 {0} 大卡".trf(kcal) else ""
                        DP(preview, Modifier.testTag("fl:preview"))
                        DPill("確認分享".tr, tag = "fl:confirm") {
                            if (post(id, preview)) action = "posted"
                        }
                    }
                }
            }
            "delete" -> DPill("確認刪除".tr, tag = "fl:confirmDelete") { MeetingStore.delete(context, m.id) }
            "posted" -> DP("已貼到佈告欄".tr, Modifier)
        }
        if (action == "share" || action == "delete") DPill("取消".tr, tag = "fl:cancel") { action = "" }
    }
}

internal fun slot(m: Meeting): Int = when (m.selectedMeal ?: m.nutrition?.meal?.trim()) {
    "早餐" -> 1; "午餐" -> 2; "晚餐" -> 3; "點心", "宵夜", "飲料" -> 0
    else -> Instant.ofEpochMilli(m.createdAt).atZone(ZoneId.systemDefault()).hour.let { h -> if (h < 4) 0 else if (h < 11) 1 else if (h < 16) 2 else 3 }
}

/** 把這一餐移到前一天／後一天（過去日期補記：補錯、漏記的日期改一改）。 */
private fun shiftDay(context: android.content.Context, m: Meeting, days: Int) {
    MeetingStore.update(context, m.id) { current -> current.copy(createdAt = current.createdAt + days * 86_400_000L) }
}

private fun mealName(m: Meeting): String = m.nutrition?.meal?.takeIf { it.isNotBlank() }?.tr ?: listOf("點心", "早餐", "午餐", "晚餐")[slot(m)].tr

/** 「午餐 · 雞腿便當」（標題本來就是餐別開頭就不重複）。 */
private fun rowTitle(m: Meeting): String {
    val meal = mealName(m)
    val name = m.title?.takeIf { it.isNotBlank() } ?: return meal
    return if (name.startsWith(meal)) name else "$meal · $name"
}

private fun mealLine(m: Meeting): String {
    val time = Instant.ofEpochMilli(m.createdAt).atZone(ZoneId.systemDefault()).let { "%02d:%02d".format(it.hour, it.minute) }
    val n = m.nutrition
    return when {
        m.status == MeetingStatus.FAILED -> "整理失敗".tr + " · " + time
        n == null || n.kcal <= 0 -> (if (m.status == MeetingStatus.DONE || m.status == MeetingStatus.EXPORTED) "熱量 --".tr else "整理中…".tr) + " · " + time
        else -> listOfNotNull("約 {0} 大卡".trf(n.kcal), if (n.protein > 0) "蛋白質 {0} g".trf(n.protein) else null, time).joinToString(" · ")
    }
}

private fun emoji(m: Meeting) = when (m.nutrition?.meal?.trim()) {
    "點心" -> "🍪"; "宵夜" -> "🍜"; "飲料" -> "🥤"
    else -> listOf("🍽", "🍳", "🍱", "🍲")[slot(m)]
}

/** 原稿：早餐藍、午餐金、晚餐綠（圓角方塊與右邊標籤同色系），沒記的紅標籤。 */
private val SLOT_COLORS get() = listOf(
    Triple(Daily.line2, Daily.navy, Daily.azureSoft to Daily.azure),
    Triple(tint(Color(0xFF7FAEC2)), tint(Color(0xFF14384A)), Daily.azureSoft to Daily.azure),
    Triple(tint(Color(0xFFD8B96A)), tint(Color(0xFF4A3605)), Daily.goldSoft to tint(Color(0xFF7A5A06))),
    Triple(tint(Color(0xFF8FB8A2)), tint(Color(0xFF173D2A)), Daily.doneBg to Daily.green))

@Composable private fun MealRow(emoji: String, slot: Int, title: String, sub: String, tag: String, testTag: String, red: Boolean = false, click: () -> Unit) {
    val (bg, ink, t) = SLOT_COLORS[slot]
    val (tagBg, tagInk) = if (red) tint(Color(0xFFF7ECEA)) to tint(Color(0xFFC62F3B)) else t
    Row(Modifier.fillMaxWidth().testTag(testTag).clip(Paper.round(10.dp)).clickable(role = Role.Button, onClick = click).padding(horizontal = 2.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).background(bg, Paper.round(14.dp)), contentAlignment = Alignment.Center) { Label(emoji, 16.8f, ink, 900, 27.72f, literal = true) }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Label(title, 16f, Daily.navy, 700, 21.6f, literal = true)
            Label(sub, 13.6f, Daily.muted, 400, 19.04f, literal = true)
        }
        Box(Modifier.background(tagBg, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) { Label(tag, 13.6f, tagInk, 900, 19.04f) }
    }
}

/** 原稿 .friend-search：整列圓角搜尋框（卡片底、細框）。 */
@Composable internal fun DSearch(value: String, hint: String, tag: String, change: (String) -> Unit) {
    BasicTextField(value, change, Modifier.padding(top = 2.dp).fillMaxWidth().testTag(tag), singleLine = true,
        textStyle = TextStyle(fontSize = 15.2.sp, color = Daily.navy), decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().heightIn(min = 50.dp).background(Daily.card, CircleShape).border(Daily.hair, Daily.line2, CircleShape)
                .padding(horizontal = 18.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Label(hint, 15.2f, Daily.muted, 400, 25.08f)
                inner()
            }
        })
}

/** 原稿 .big-action（日常）：兩格大按鈕，淺金／淺藍底細框，粗字＋小字。 */
@Composable internal fun DBigAction(title: String, small: String, bg: Color, line: Color, ink: Color, tag: String, modifier: Modifier, click: () -> Unit) {
    val shape = Paper.round(16.dp)
    Column(modifier.fillMaxHeight().testTag(tag).clip(shape).background(bg, shape).border(Daily.hair, line, shape).clickable(role = Role.Button, onClick = click).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Label(title, 16f, ink, 900, 24f)
        Label(small, 12.48f, Daily.muted, 500, 18f)
    }
}
