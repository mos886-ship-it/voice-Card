package com.example.wristai.ui

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.FoodWeek
import com.example.wristai.FoodGoals
import com.example.wristai.FoodLog
import com.example.wristai.FoodReport
import com.example.wristai.MeetingStatus
import com.example.wristai.MeetingStore
import com.example.wristai.R
import com.example.wristai.Settings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 分析（補齊 8 頁 data-screen="foodanalysis"）：本週／本月每日熱量長條（虛線＝每日目標）、營養素平均跟目標比、
 * 「大D 的觀察」（照資料組的句子，talkcore [FoodWeek]）、就醫週報匯出（沿用舊頁的 FoodReport＋匯出視窗）。
 * 沒有的資料（鈉、脂肪目標）顯示「--」；晚餐提醒留在當日建議欄。
 */
@Composable internal fun FoodAnalysisPage(back: () -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    val meetings by MeetingStore.meetings.collectAsState()
    var month by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable(month) { mutableIntStateOf(-1) }
    var hideAi by rememberSaveable { mutableStateOf(false) }
    var aiNote by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val first = if (month) today.withDayOfMonth(1) else today.minusDays((today.dayOfWeek.value - 1).toLong())
    val count = if (month) today.lengthOfMonth() else 7
    var goalKcal by remember { mutableIntStateOf(Settings.dailyKcalGoal(context)) }
    val goals = FoodWeek.Goals(goalKcal, Settings.proteinGoal(context), FoodGoals.carbCap(context))
    val food = meetings.filter { FoodLog.isFood(it.id) && it.status == MeetingStatus.DONE && it.nutrition != null }
    val r = remember(food, month, goals) {
        FoodWeek.compute(food.mapNotNull { m ->
            val d = (Instant.ofEpochMilli(m.createdAt).atZone(zone).toLocalDate().toEpochDay() - first.toEpochDay()).toInt()
            m.nutrition?.takeIf { d in 0 until count }?.let { if (m.source == "say") FoodWeek.Meal(d, it.kcal, -1, -1, -1)
                else FoodWeek.Meal(d, it.kcal, it.protein, it.carbs, it.fat) }
        }, count, (today.toEpochDay() - first.toEpochDay()).toInt(), goals)
    }
    if (report) {
        val g = FoodReport.Goals(goals.kcal, goals.protein, Settings.fiberGoal(context), goals.carbCap, FoodGoals.label(FoodGoals.mode(context)))
        ExportDialog(FoodReport.title(7), markdown = { FoodReport.markdown(meetings.filter { FoodLog.isFood(it.id) }, 7, g) }, onDismiss = { report = false }, footer = "大D")
    }
    Column(Modifier.fillMaxSize().testTag("foodanalysisBody").verticalScroll(rememberScrollState())
        .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp)) {
        DailyTitle("‹ " + "飲食".tr, R.raw.v2_food, "分析".tr, "營養・趨勢".tr, Daily.goldSoft, tint(Color(0xFF7A5A06)), back)
        Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DPill("本週".tr, !month, "fa:week", minWidth = 60f) { month = false }
            DPill("本月".tr, month, "fa:month", minWidth = 60f) { month = true }
        }
        Spacer(Modifier.height(12.dp))
        DCard(frame = tint(Color(0xFFE4D3A3)), tag = "fa:overview") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(if (month) "本月總覽".tr else "本週總覽".tr, 16f, Daily.navy, 700, 26.4f)
                Spacer(Modifier.weight(1f))
                Box(Modifier.background(Daily.doneBg, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) { Label("記錄 {0} 天".trf(r.logged), 12f, Daily.green, 900, 19.8f) }
            }
            Label(if (r.withinGoal == null) "--" else "約 {0}".trf(FoodWeek.fmt(r.avgKcal)), 30.4f, Daily.navy, 900, 33.44f, modifier = Modifier.padding(top = 8.dp).testTag("fa:avg"))
            DP("大卡／天（估算）".tr + " · " + when (r.withinGoal) {
                null -> "目標 {0}".trf(FoodWeek.fmt(goals.kcal))
                true -> "目標 {0}，平均在目標內".trf(FoodWeek.fmt(goals.kcal))
                false -> "目標 {0}，平均超過目標".trf(FoodWeek.fmt(goals.kcal))
            })
            Chart(r, goals.kcal, month, first, picked) { picked = it }
            DP(picked.takeIf { it >= 0 }?.let { i -> r.days[i].let { d ->
                val date = first.plusDays(i.toLong())
                if (d.meals == 0) "{0}：沒有記錄。".trf(dayName(date)) else "{0}：{1} 餐、約 {2} 大卡。".trf(dayName(date), d.meals, FoodWeek.fmt(d.kcal))
            } } ?: "點任一根長條，看那一天的餐次；虛線是每日目標。".tr, Modifier.padding(top = 8.dp).testTag("fa:pickNote"))
        }
        Spacer(Modifier.height(12.dp))
        DCard(tag = "fa:calendar") {
            DH4("熱量色點月曆".tr)
            DP("綠＝目標內、金＝超過、藍＝今天。".tr)
            val monthFirst = today.withDayOfMonth(1)
            val kcalsByDate = remember(food) {
                food.groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }
                    .mapValues { (_, list) -> list.sumOf { it.nutrition?.kcal ?: 0 } }
            }
            MonthDots(monthFirst, today.lengthOfMonth(), kcalsByDate, goalKcal, today)
        }
        Spacer(Modifier.height(12.dp))
        DCard(tag = "fa:goal") {
            DH4("每日熱量目標".tr)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DPill("− 100", tag = "fa:goalMinus", minWidth = 70f) {
                    goalKcal = (goalKcal - 100).coerceAtLeast(800)
                    Settings.setDailyKcalGoal(context, goalKcal)
                }
                Label("目標 {0} 大卡".trf(FoodWeek.fmt(goalKcal)), 16f, Daily.navy, 900, 24f, literal = true,
                    modifier = Modifier.testTag("fa:goalKcal"))
                DPill("＋ 100", tag = "fa:goalPlus", minWidth = 70f) {
                    goalKcal = (goalKcal + 100).coerceAtMost(6000)
                    Settings.setDailyKcalGoal(context, goalKcal)
                }
            }
            DP("跨日目標：每一天都用同一個每日目標；長條圖的虛線與色點月曆會跟著改。".tr)
        }
        Spacer(Modifier.height(12.dp))
        DCard(tag = "fa:nutrients") {
            DH4("營養素平均（每天）".tr)
            DP("跟你的目標比：蛋白質 {0} g、碳水 {1}、脂肪 --、鈉 --。".trf(goals.protein, if (goals.carbCap > 0) "{0} g 以下".trf(goals.carbCap) else "--"))
            Column(Modifier.padding(top = 4.dp)) {
                r.nutrients.forEachIndexed { i, n -> MacroRow(n, i); DRule(i < r.nutrients.lastIndex) }
            }
        }
        if (!hideAi) {
            Spacer(Modifier.height(14.dp))
            val shape = Paper.round(18.dp)
            Column(Modifier.fillMaxWidth().testTag("fa:ai").background(Daily.azureSoft, shape).border(Daily.hair, tint(Color(0xFFD7E3E7)), shape).padding(15.67.dp)) {
                Label("大D 的觀察".tr, 15.68f, Daily.navy, 700, 25.87f, modifier = Modifier.padding(bottom = 5.dp))
                Label(r.observation.joinToString("") { it.key.trf(*it.args.toTypedArray()) }, 14.4f, Daily.navy2, 400, 23.76f, modifier = Modifier.testTag("fa:obs"))
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    AiButton("好，晚餐提醒我".tr, Daily.card, tint(Color(0xFFDEC98F)), tint(Color(0xFF6B4E08)), "fa:remind", Modifier.weight(1f)) {
                        context.getSharedPreferences("v2-daily", 0).edit().putString("dinner", today.toString()).apply()
                        aiNote = "已加入今天的建議欄，記錄晚餐後會自動收起。".tr
                    }
                    AiButton("不用".tr, Color.Transparent, Daily.azureLine, Daily.navy2, "fa:dismiss", Modifier.weight(1f)) { hideAi = true }
                }
                DStatus(aiNote, "fa:aiNote")
            }
        }
        Spacer(Modifier.height(12.dp))
        DCard(tag = "fa:report") {
            DH4("就醫週報".tr)
            DP("把熱量、營養、用餐時間整理成一頁，給醫師看；產生後在「記錄」時間軸留一列，送 LINE 給家人要你確認。".tr)
            DCta("匯出就醫週報".tr, "fa:export", Daily.goldSoft, tint(Color(0xFFDEC98F)), tint(Color(0xFF6B4E08))) { report = true }
            DCta("分享摘要給家人".tr, "fa:share", Daily.card, Daily.line2) {
                val avgText = if (r.withinGoal == null) "--" else FoodWeek.fmt(r.avgKcal)
                val summary = (if (month) "本月總覽" else "本週總覽").tr + "｜" +
                    "目標 {0} 大卡".trf(FoodWeek.fmt(goals.kcal)) + "｜" + "大卡／天（估算）".tr + " " + avgText
                val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, summary)
                context.startActivity(Intent.createChooser(intent, "分享".tr))
            }
        }
        DCta("回飲食記錄看逐餐明細 ›".tr, "fa:log", Daily.card, Daily.line2) { open("foodlog") }
        Label("分析依你的飲食記錄估算，僅供日常參考，不取代醫師與營養師建議；資料預設私人，不公開給任何群組。".tr,
            14.08f, Daily.muted, 400, 23.23f, modifier = Modifier.padding(top = 12.dp))
    }
}

private fun dayName(d: LocalDate) = listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")[d.dayOfWeek.value - 1].tr + " " + "{0}月{1}日".trf(d.monthValue, d.dayOfMonth)

/** 熱量色點月曆：一個月一格一天，點＝那天的熱量狀態（綠目標內、金超過、藍今天）。 */
@Composable private fun MonthDots(first: LocalDate, days: Int, kcals: Map<LocalDate, Int>, goal: Int, today: LocalDate) {
    val cells = buildList<LocalDate?> {
        repeat(first.dayOfWeek.value - 1) { add(null) }
        for (d in 1..days) add(first.withDayOfMonth(d))
    }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach { w ->
                Label(w, 11.2f, Daily.muted, 800, 16f, align = TextAlign.Center, literal = true, modifier = Modifier.weight(1f))
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                week.forEach { d ->
                    Column(Modifier.weight(1f).testTag("fa:cal:${d?.dayOfMonth ?: 0}"), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (d != null) {
                            val k = kcals[d]
                            val c = when {
                                d == today -> tint(Color(0xFF7FAEC2))
                                k == null -> Color.Transparent
                                k <= goal -> tint(Color(0xFF8FB8A2))
                                else -> tint(Color(0xFFC9A44E))
                            }
                            Label(d.dayOfMonth.toString(), 11.2f, Daily.muted, 700, 16f, literal = true)
                            Box(Modifier.size(8.dp).background(c, CircleShape))
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** 原稿 .trend-chart：上方留 20，長條區 118 高，目標虛線（淡紅），長條上圓角 7 下 3；綠＝沒超過、金＝超過、藍＝今天。 */
@Composable private fun Chart(r: FoodWeek.Result, goal: Int, month: Boolean, first: LocalDate, picked: Int, pick: (Int) -> Unit) {
    val goalInk = tint(Color(0xFFA94A52)); val goalLine = tint(Color(0xFFD89AA0))
    Box(Modifier.padding(top = 12.dp).fillMaxWidth().padding(top = 20.dp).height(118.dp).testTag("fa:chart")) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(if (month) 2.dp else 5.dp), verticalAlignment = Alignment.Bottom) {
            r.days.forEach { d ->
                val color = when (d.bar) {
                    FoodWeek.Bar.OVER -> tint(Color(0xFFC9A44E)); FoodWeek.Bar.TODAY -> tint(Color(0xFF7FAEC2))
                    FoodWeek.Bar.OK -> tint(Color(0xFF8FB8A2)); FoodWeek.Bar.NONE -> Color.Transparent
                }
                Box(Modifier.weight(1f).fillMaxHeight().testTag("fa:bar:${d.index}").clip(RoundedCornerShape(4.dp))
                    .then(if (picked == d.index) Modifier.background(Daily.goldSoft) else Modifier)
                    .clickable(role = Role.Button) { pick(d.index) }.padding(horizontal = if (month) 0.dp else 3.dp), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(d.height.coerceAtLeast(if (d.meals > 0) .04f else 0f))
                        .background(color, RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp, bottomStart = 3.dp, bottomEnd = 3.dp)))
                }
            }
        }
        Canvas(Modifier.fillMaxWidth().height(1.dp).offset(y = (118 * (1 - r.goalLine)).dp)) {
            drawLine(goalLine, Offset(0f, 0f), Offset(size.width, 0f), Daily.hair.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
        }
        Box(Modifier.align(Alignment.TopEnd).offset(y = (118 * (1 - r.goalLine) - 18).dp).background(Daily.card).padding(horizontal = 4.dp)) {
            Label("目標 {0}".trf(FoodWeek.fmt(goal)), 11.2f, goalInk, 900, 18.48f)
        }
    }
    Row(Modifier.padding(top = 6.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (month) 2.dp else 5.dp)) {
        r.days.forEach { d ->
            val date = first.plusDays(d.index.toLong())
            val label = if (month) (if (date.dayOfMonth == 1 || date.dayOfMonth % 5 == 0) "${date.dayOfMonth}" else "") else listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")[date.dayOfWeek.value - 1].tr
            Label(label, 11.2f, Daily.muted, 800, 18.48f, align = TextAlign.Center, literal = true, modifier = Modifier.weight(1f))
        }
    }
}

/** 原稿 .macro-row：名稱、「平均 74 / 75 g」、狀態標籤、進度條（9 高、淡底、淺藍）。 */
@Composable private fun MacroRow(n: FoodWeek.Nutrient, i: Int) {
    val name = n.key.tr
    val avg = n.avg; val goal = n.goal
    val value = when {
        avg == null -> "平均 -- {0}".trf(n.unit)
        goal == null -> "平均 {0} {1} · 目標 --".trf(FoodWeek.fmt(avg), n.unit)
        else -> "平均 {0} / {1} {2}".trf(FoodWeek.fmt(avg), FoodWeek.fmt(goal), n.unit)
    }
    val (tag, bg, ink) = when (n.level) {
        FoodWeek.Level.NEAR -> Triple("接近目標".tr, Daily.doneBg, Daily.green)
        FoodWeek.Level.LOW -> Triple("還可補一點".tr, Daily.goldSoft, tint(Color(0xFF7A5A06)))
        FoodWeek.Level.OVER -> Triple("超過目標".tr, tint(Color(0xFFF7ECEA)), tint(Color(0xFFC62F3B)))
        FoodWeek.Level.UNKNOWN -> Triple(if (n.avg == null) "待補".tr else "沒有目標".tr, Daily.line, Daily.muted)
    }
    Column(Modifier.fillMaxWidth().testTag("fa:macro:$i").padding(horizontal = 2.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Label(name, 16f, Daily.navy, 700, 26.4f)
            Label(value, 14.08f, Daily.muted, 400, 23.23f, modifier = Modifier.weight(1f))
            Box(Modifier.background(bg, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) { Label(tag, 12f, ink, 900, 19.8f) }
        }
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(9.dp).background(tint(Color(0xFFF1E7D0)), CircleShape)) {
            Box(Modifier.fillMaxWidth(n.fill).fillMaxHeight().background(tint(Color(0xFF7FAEC2)), CircleShape))
        }
    }
}

@Composable private fun AiButton(label: String, bg: Color, line: Color, ink: Color, tag: String, modifier: Modifier, pending: Boolean = false, click: () -> Unit) {
    Box(modifier.heightIn(min = 44.dp).testTag(tag).alpha(if (pending) .45f else 1f).clip(CircleShape).background(bg, CircleShape)
        .border(Daily.hair, line, CircleShape).clickable(role = Role.Button, onClick = click).padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center) { Label(label, 13.33f, ink, 900, 18f) }
}
