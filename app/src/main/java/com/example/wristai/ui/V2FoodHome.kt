package com.example.wristai.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import com.example.wristai.FoodLog
import com.example.wristai.Meeting
import com.example.wristai.MeetingStatus
import com.example.wristai.MeetingStore
import com.example.wristai.R
import com.example.wristai.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 飲食頁（預覽 data-screen="foodshare" 真資料版）：只管吃、以今日為重點但可回看任一天。
 * 資料＝手機上真的飲食記錄（FoodLog／MeetingStore）：AI 估算的熱量與蛋白質；目標存 Settings；提醒開關存 v2-food。
 * 新手指南卡只在前 3 次進頁時顯示（v2-food tip 計數），「我的 › 重新顯示新手說明」可重播。
 * 拍照美食→photo、語音記餐→say、飲食記錄→foodlog、分析→foodanalysis；分享打卡：真實文字卡（熱量營養／地點分開決定公不公開），
 * 「貼上群組」走 S1 groupPost 進群組對話（S1 還沒有佈告欄端點，A34），「一鍵送到 LINE」走 Android 分享選單。
 */
@Composable internal fun FoodHomePage(back: () -> Unit, open: (String) -> Unit, detail: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val meetings by MeetingStore.meetings.collectAsState()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val prefs = remember { context.getSharedPreferences("v2-food", 0) }
    var dayEpoch by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    val day = LocalDate.ofEpochDay(dayEpoch)
    var showCal by rememberSaveable { mutableStateOf(false) }
    var calMonth by remember(dayEpoch) { mutableStateOf(day.withDayOfMonth(1)) }
    var addOpen by rememberSaveable { mutableStateOf(false) }
    var tipShow by remember { mutableStateOf((prefs.getInt("tip", 0) ?: 0) < 3) }
    var trendMonth by rememberSaveable { mutableStateOf(false) }
    var goalKcal by remember { mutableIntStateOf(Settings.dailyKcalGoal(context)) }
    var proteinGoal by remember { mutableIntStateOf(Settings.proteinGoal(context)) }
    var goalMode by remember { mutableStateOf(com.example.wristai.FoodGoals.mode(context)) }
    var carbCap by remember { mutableIntStateOf(com.example.wristai.FoodGoals.carbCap(context)) }
    var saltWarn by remember { mutableStateOf(prefs.getBoolean("salt", true)) }
    var dinnerWarn by remember { mutableStateOf(prefs.getBoolean("dinner", true)) }
    var shareOpen by remember { mutableStateOf(false) }
    var shareKcal by remember { mutableStateOf(false) }
    var shareNote by remember { mutableStateOf<Boolean?>(null) }
    var shareBusy by remember { mutableStateOf(false) }
    val account = AccountStore.contact(context).orEmpty()
    val groups = remember(account) { AccountGroupsStore.active(account).filter { !it.dm } }

    val foods = meetings.filter { FoodLog.isFood(it.id) && it.status == MeetingStatus.DONE && it.nutrition != null }
    val byDay = foods.groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }
    val dayMeals = byDay[day].orEmpty().sortedBy { it.createdAt }
    val dayKcal = dayMeals.sumOf { it.nutrition?.kcal ?: 0 }
    val dayProtein = dayMeals.sumOf { it.nutrition?.protein ?: 0 }
    val dayCarbs = dayMeals.sumOf { it.nutrition?.carbs ?: 0 }
    val dayFat = dayMeals.sumOf { it.nutrition?.fat ?: 0 }
    val left = goalKcal - dayKcal

    fun saveTip() {
        val n = (prefs.getInt("tip", 0) ?: 0) + 1
        prefs.edit().putInt("tip", n).apply(); tipShow = false
    }
    fun pickDay(d: LocalDate) {
        dayEpoch = d.toEpochDay(); calMonth = d.withDayOfMonth(1); showCal = false; shareOpen = false; shareNote = null
    }

    // 這頁在外層 V2Shell 已可捲動的 Column 裡（不能再自己 verticalScroll，會 infinite height 崩潰）
    Column(Modifier.fillMaxWidth().testTag("foodHome"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DailyTitle("‹ " + "返回".tr, R.raw.v2_food, "飲食".tr, "今日重點 · 可回看".tr, onBack = back)
        if (!tipShow) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DPill("? " + "新手提示".tr, on = false, tag = "food:tipHelp", minWidth = 0f) { tipShow = true }
            }
        }
        // 大D 新手提示卡（前 3 次）
        if (tipShow) {
            DCard(frame = Daily.azureFrame, tag = "food:tip", inner = 15f) {
                Label("大D 新手提示 · 第 {0}／3 次".trf((prefs.getInt("tip", 0) ?: 0) + 1), 12.8f, Daily.azure, 900, 18.56f)
                Label("飲食＝只管吃，不只看今日。".tr, 17.28f, Daily.navy, 700, 28.51f, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
                DP("入口在中央大D扇形「飲食・拍照美食」，底部不再佔一格。預設看今日；點前後天、週曆條或月曆，就能回看任一天的餐次與營養，也能補記漏掉的餐。拍照美食大按鈕就在下面、語音也能記餐，營養目標、趨勢週報與分享打卡都在這裡；找舊記錄（錄音、通話、投票…）去「記錄」時間軸，那裡只留飲食摘要一列。".tr)
                Label("只在前 3 次進這頁時顯示；按「知道了」就不再出現，之後點標題旁的「?」可再看。".tr, 12.4f, Daily.muted, 500, 18f, modifier = Modifier.padding(top = 6.dp))
                Box(Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 42.dp).clip(Paper.round(13.dp))
                    .background(Daily.doneBg, Paper.round(13.dp)).border(Daily.hair, Daily.doneLine, Paper.round(13.dp))
                    .clickable(role = Role.Button, onClick = { saveTip() }).testTag("food:tipOk"), contentAlignment = Alignment.Center) {
                    Label("知道了".tr, 14.4f, Daily.doneInk, 900, 20f)
                }
            }
        }
        // 拍照美食／語音記餐 兩顆大按鈕
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigFoodButton("📷 " + "拍照美食".tr, "辨識熱量，存進飲食並打卡".tr, primary = true, tag = "food:photo", Modifier.weight(1f)) { open("photo") }
            BigFoodButton("🎙 " + "語音記餐".tr, "說「晚餐吃牛肉麵」就好".tr, primary = false, tag = "food:say", Modifier.weight(1f)) { open("say") }
        }
        // 日期導覽
        DCard(tag = "food:day", top = 12f, bottom = 12f) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DayArrow("‹", "food:prevDay") { pickDay(day.minusDays(1)) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Label(dayTitle(day, today), 15.2f, Daily.navy, 900, 22f, literal = true)
                    Label("預設今日，點週曆或月曆回看任一天".tr, 11.8f, Daily.muted, 500, 16.5f)
                }
                DayArrow("›", "food:nextDay") { if (day < today) pickDay(day.plusDays(1)) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DPill("回到今日".tr, on = day == today, tag = "food:today", pending = day == today, minWidth = 0f) { pickDay(today) }
                DPill("📅 " + (if (showCal) "收起月曆".tr else "月曆檢視".tr), on = showCal, tag = "food:calToggle", minWidth = 0f) {
                    showCal = !showCal; calMonth = day.withDayOfMonth(1)
                }
                DPill((if (addOpen) "收合".tr else "＋ " + "補記過去餐次".tr), on = addOpen, tag = "food:addToggle", minWidth = 0f) { addOpen = !addOpen }
            }
            if (addOpen) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("補記".tr + " " + dayTitle(day, today) + "：", 12.8f, Daily.muted, 700, 18f, literal = true)
                    DPill("📷 " + "拍照補記".tr, tag = "food:addPhoto", minWidth = 0f) { open("photo") }
                    DPill("🎙 " + "語音補記".tr, tag = "food:addSay", minWidth = 0f) { open("say") }
                }
            }
        }
        // 月曆檢視
        if (showCal) {
            DCard(tag = "food:cal", top = 12f, bottom = 12f) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DayArrow("‹", "food:calPrev") { calMonth = calMonth.minusMonths(1) }
                    Label("{0} 年 {1} 月".trf(calMonth.year, calMonth.monthValue), 15f, Daily.navy, 900, 21f, Modifier.weight(1f), align = TextAlign.Center)
                    DayArrow("›", "food:calNext") { if (calMonth < today.withDayOfMonth(1)) calMonth = calMonth.plusMonths(1) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    listOf("一", "二", "三", "四", "五", "六", "日").forEach { w -> Label(w.tr, 12f, Daily.muted, 700, 17f, Modifier.weight(1f), align = TextAlign.Center) }
                }
                val first = calMonth.withDayOfMonth(1)
                val lead = first.dayOfWeek.value - 1                       // 週一開頭
                val cells = lead + calMonth.lengthOfMonth()
                val rows = (cells + 6) / 7
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                        for (c in 0 until 7) {
                            val idx = r * 7 + c - lead + 1
                            if (idx < 1 || idx > calMonth.lengthOfMonth()) {
                                Box(Modifier.weight(1f).height(46.dp))
                            } else {
                                val d = calMonth.withDayOfMonth(idx)
                                val k = byDay[d].orEmpty().sumOf { it.nutrition?.kcal ?: 0 }
                                val level = dayLevel(d, k, today, goalKcal)
                                val selected = d == day
                                Column(Modifier.weight(1f).height(46.dp).clip(Paper.round(10.dp))
                                    .then(if (selected) Modifier.background(Daily.azureSoft, Paper.round(10.dp)).border(Daily.hair, Daily.azureLine, Paper.round(10.dp)) else Modifier)
                                    .clickable(role = Role.Button, onClick = { pickDay(d) }).testTag("food:calDay:$d"),
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Label("$idx", 13.2f, if (d == today) Daily.azure else Daily.navy, if (d == today) 900 else 700, 18f, literal = true)
                                    Spacer(Modifier.height(3.dp))
                                    Box(Modifier.size(7.dp).background(levelColor(level), CircleShape))
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("目標內" to 1, "略超" to 2, "超標" to 3, "今日進行中" to 4, "未記錄" to 0).forEach { (l, lv) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).background(levelColor(lv), CircleShape)); Spacer(Modifier.width(3.dp))
                            Label(l.tr, 11.6f, Daily.muted, 600, 16f)
                        }
                    }
                }
            }
        }
        // 當日總覽
        DCard(tag = "food:overview") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DH4(if (day == today) "今日總覽".tr else "{0} 總覽".trf(dayTitle(day, today)), Modifier.weight(1f))
                Label("已記 {0} 餐".trf(dayMeals.size), 12.8f, Daily.azure, 900, 18f)
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Label(if (dayMeals.isEmpty()) "--" else "%,d".format(dayKcal), 30f, Daily.navy, 900, 36f, literal = true)
                Label("大卡（估算）".tr + "／" + "目標".tr, 12.8f, Daily.muted, 600, 20f)
                Label("%,d".format(goalKcal), 15f, Daily.navy, 900, 20f, literal = true)
                Label("大卡", 12.8f, Daily.muted, 600, 20f)
            }
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (dayMeals.isEmpty()) Label("· " + "這天還沒有記錄".tr, 13.5f, Daily.muted, 700, 19.5f)
                else if (left >= 0) {
                    Label("· " + "還可吃".tr + " ", 13.5f, Daily.green, 800, 19.5f)
                    Label("%,d".format(left) + " " + "大卡".tr, 15f, Daily.green, 900, 20f, literal = true)
                } else {
                    Label("· " + "已超過".tr + " ", 13.5f, Daily.dangerInk, 800, 19.5f)
                    Label("%,d".format(-left) + " " + "大卡".tr, 15f, Daily.dangerInk, 900, 20f, literal = true)
                }
            }
            if (dayMeals.isNotEmpty()) {
                Label("蛋白質 {0} g／{1} g · 碳水 {2} g · 脂肪 {3} g".trf(dayProtein, proteinGoal, dayCarbs, dayFat), 13f, Daily.muted, 600, 19.5f, modifier = Modifier.padding(top = 4.dp))
            }
            if (carbCap > 0) {
                Label("控糖：今天碳水 {0} / {1} g（上限）".trf(dayCarbs, carbCap), 13f, if (dayCarbs > carbCap) Daily.dangerInk else Daily.navy2, 800, 19.5f, modifier = Modifier.padding(top = 4.dp))
            }
            Label("熱量與營養是 AI 估算，僅供日常參考；預設不公開，分享時你勾選才公開。".tr, 12.2f, Daily.muted, 500, 17.6f, modifier = Modifier.padding(top = 6.dp))
            // 這天的餐次列
            if (dayMeals.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                dayMeals.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(role = Role.Button) { detail(m.id) }.testTag("food:meal:${m.id}"),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(slotColor(slot(m)), CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Label(m.title ?: (m.nutrition?.meal ?: "餐點".tr), 14.4f, Daily.navy, 800, 20f, maxLines = 1)
                            Label(slotLabel(slot(m)) + " · " + hhmm(m.createdAt), 11.8f, Daily.muted, 500, 16.5f, literal = true)
                        }
                        Label("約 {0} 大卡".trf(m.nutrition?.kcal ?: 0), 13f, Daily.goldText, 900, 18f)
                        Spacer(Modifier.width(4.dp)); Label("›", 14f, Daily.muted, 700, 18f, literal = true)
                    }
                }
            }
        }
        // 入口：飲食記錄／分析
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            EntryCard("📋 " + "飲食記錄".tr, "逐餐明細、搜尋、改份量".tr, "food:openLog", Modifier.weight(1f)) { open("foodlog") }
            EntryCard("📊 " + "分析".tr, "營養平均、趨勢、大D 觀察".tr, "food:openAnalysis", Modifier.weight(1f)) { open("foodanalysis") }
        }
        // 營養目標設定（健康目標＝舊版 FoodGoals 四模式；數字與其他飲食設定在「飲食設定」頁）
        DCard(tag = "food:goal") {
            DH4("營養目標設定".tr)
            DP("選健康目標就套用一組每日目標；Daily 總覽、月曆色點與趨勢馬上跟著算。".tr)
            Label("每日熱量目標".tr, 13.2f, Daily.navy, 800, 19f, modifier = Modifier.padding(top = 8.dp))
            Label("{0} 大卡 · {1}".trf("%,d".format(goalKcal), com.example.wristai.FoodGoals.label(goalMode)), 18f, Daily.navy, 900, 24f)
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                com.example.wristai.FoodGoals.ALL.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { m ->
                            Box(Modifier.weight(1f)) {
                                DPill(com.example.wristai.FoodGoals.label(m), on = goalMode == m, tag = "food:mode:$m", minWidth = 0f) {
                                    com.example.wristai.FoodGoals.setMode(context, m)
                                    goalMode = m; goalKcal = Settings.dailyKcalGoal(context); proteinGoal = Settings.proteinGoal(context)
                                    carbCap = com.example.wristai.FoodGoals.carbCap(context)
                                }
                            }
                        }
                    }
                }
            }
            DP(when (goalMode) {
                com.example.wristai.FoodGoals.LOSE -> "熱量目標較低，提醒份量、油脂與含糖飲料。".tr
                com.example.wristai.FoodGoals.MUSCLE -> "蛋白質目標較高，提醒下一餐補哪些蛋白質。".tr
                com.example.wristai.FoodGoals.SUGAR -> "每天碳水上限 180 g，特別標出精緻澱粉與含糖飲料（適合銀髮族與三高）。".tr
                else -> "一般的均衡飲食建議。".tr
            }, Modifier.padding(top = 6.dp))
            Label("蛋白質 {0} g／天 · 纖維 {1} g／天（每日目標數字在飲食設定改）".trf(proteinGoal, Settings.fiberGoal(context)), 12.8f, Daily.muted, 600, 18.5f, modifier = Modifier.padding(top = 6.dp))
            DSwitchRow("減鹽提醒".tr, "鈉每天上限 2,400 mg 以下，超過大D 會提醒".tr, saltWarn, "food:salt") {
                saltWarn = !saltWarn; prefs.edit().putBoolean("salt", saltWarn).apply()
            }
            DSwitchRow("晚餐未記提醒".tr, "晚上還沒記晚餐時，拍一張或說一句就好".tr, dinnerWarn, "food:dinner") {
                dinnerWarn = !dinnerWarn; prefs.edit().putBoolean("dinner", dinnerWarn).apply()
            }
            Box(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 44.dp).clip(Paper.round(13.dp)).background(Daily.azureSoft, Paper.round(13.dp))
                .border(Daily.hair, Daily.azureFrame, Paper.round(13.dp)).clickable(role = Role.Button) { open("foodsettings") }.testTag("food:openSettings"),
                contentAlignment = Alignment.Center) {
                Label("⚙ " + "飲食設定（每日目標、營養資料庫、健康同步、拍照地點）›".tr, 14f, Daily.azure, 900, 20f)
            }
        }
        // 趨勢與就醫週報
        DCard(tag = "food:trend") {
            DH4("趨勢與就醫週報".tr)
            DP("看本週或本月平均，不只看今天一餐。點長條可跳到那一天；切到過去的週／月，趨勢跟著換。就醫週報整理熱量、營養與用餐時間，給醫師看一頁就懂。".tr)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DPill("本週趨勢".tr, on = !trendMonth, tag = "food:trendWeek", minWidth = 0f) { trendMonth = false }
                DPill("本月趨勢".tr, on = trendMonth, tag = "food:trendMonth", minWidth = 0f) { trendMonth = true }
            }
            val days = if (trendMonth) (1..today.lengthOfMonth()).map { today.withDayOfMonth(it) } else (0..6).map { today.minusDays(6L - it) }
            val vals = days.map { d -> byDay[d].orEmpty().sumOf { it.nutrition?.kcal ?: 0 } }
            val maxV = maxOf(goalKcal, vals.maxOrNull() ?: 0, 1)
            val chartH = 92.dp
            Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(chartH + 18.dp)) {
                Row(Modifier.fillMaxWidth().height(chartH), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(if (trendMonth) 2.dp else 8.dp)) {
                    days.forEachIndexed { i, d ->
                        val v = vals[i]
                        val h = (chartH * (v.toFloat() / maxV)).coerceAtLeast((if (v > 0) 3 else 1).dp)
                        Box(Modifier.weight(1f).height(h).background(if (v > goalKcal) Daily.dangerInk.copy(alpha = .65f) else Daily.azure.copy(alpha = if (v > 0) .75f else .18f), Paper.round(3.dp))
                            .clickable(role = Role.Button) { pickDay(d) }.testTag("food:bar:$i"))
                    }
                }
                // 目標虛線
                Canvas(Modifier.fillMaxWidth().height(chartH)) {
                    val y = (goalKcal.toFloat() / maxV) * size.height
                    drawLine(Daily.gold, Offset(0f, size.height - y), Offset(size.width, size.height - y), 1.2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                }
                Row(Modifier.fillMaxWidth().padding(top = chartH + 3.dp)) {
                    if (!trendMonth) days.forEach { d -> Label("${d.monthValue}/${d.dayOfMonth}", 10.8f, if (d == today) Daily.azure else Daily.muted, if (d == today) 900 else 500, 14f, Modifier.weight(1f), align = TextAlign.Center, literal = true) }
                    else listOf(days.first(), days[days.size / 2], days.last()).forEach { d -> Label("${d.monthValue}/${d.dayOfMonth}", 10.8f, Daily.muted, 500, 14f, Modifier.weight(1f), align = TextAlign.Center, literal = true) }
                }
            }
            val recorded = vals.count { it > 0 }
            val avg = if (recorded > 0) vals.filter { it > 0 }.average().toInt() else 0
            Label(if (recorded == 0) "這段期間還沒有飲食記錄。".tr
                else "記錄 {0} 天 · 約 {1} 大卡／天（估算）· 目標 {2}，{3}".trf(recorded, "%,d".format(avg), "%,d".format(goalKcal),
                    if (avg <= goalKcal) "平均在目標內".tr else "平均超過目標".tr), 12.8f, Daily.muted, 600, 18.5f, modifier = Modifier.padding(top = 6.dp))
            Box(Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 44.dp).clip(Paper.round(13.dp)).background(Daily.goldSoft, Paper.round(13.dp))
                .border(Daily.hair, tint(Color(0xFFE8D6A8)), Paper.round(13.dp)).clickable(role = Role.Button) { open("foodanalysis") }.testTag("food:report"),
                contentAlignment = Alignment.Center) {
                Label("📄 " + "匯出就醫週報（去分析頁）".tr, 14.4f, Daily.goldText, 900, 20f)
            }
        }
        // 分享打卡
        DCard(tag = "food:share") {
            DH4("分享打卡".tr)
            DP("分享的是好吃，不是健康報告。熱量與營養預設隱藏，你勾選才公開。".tr)
            val pick = dayMeals.maxByOrNull { it.createdAt }
            if (pick == null) {
                Label(if (day == today) "今天還沒有餐點可以分享；先拍一張或說一句記一餐。".tr else "這天還沒有餐點可以分享。".tr, 13f, Daily.muted, 600, 19f, modifier = Modifier.padding(top = 6.dp))
            } else {
                val title = pick.title ?: pick.nutrition?.meal ?: "餐點".tr
                Label("🍜 " + title, 16f, Daily.navy, 900, 23f, modifier = Modifier.padding(top = 8.dp), maxLines = 2)
                Label(slotLabel(slot(pick)) + " · " + dayTitle(day, today) + " " + hhmm(pick.createdAt), 12.2f, Daily.muted, 600, 17.5f, literal = true, modifier = Modifier.padding(top = 2.dp))
                ShareText(title, pick, day, openKcal = shareKcal)
                DSwitchRow("公開熱量營養".tr, if (shareKcal) "約 {0} 大卡 · 蛋白質 {1} g（AI 估算）".trf(pick.nutrition?.kcal ?: 0, pick.nutrition?.protein ?: 0) else "預設隱藏，只有好吃分享出去".tr,
                    shareKcal, "food:shareKcal") { shareKcal = !shareKcal }
                Label("公開地點：這筆記錄沒有存地點，先不顯示。".tr, 12.2f, Daily.muted, 500, 17.6f)
                if (shareOpen) {
                    Label("貼到哪個群組的對話".tr, 12.8f, Daily.navy, 800, 18f, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        groups.forEach { g -> DPill(g.name.ifBlank { "群組".tr }, tag = "food:shareGroup:${g.id}", minWidth = 0f) { postShare(context, scope, account, g.id, title, pick, day, shareKcal) { ok -> shareNote = ok; shareBusy = false } ; shareNote = null; shareBusy = true } }
                    }
                    if (groups.isEmpty()) Label("目前沒有可分享的群組。".tr, 12.6f, Daily.muted, 600, 18f)
                    Label("S1 目前沒有群組佈告欄端點（A34），先貼進群組對話；照片分享等群組媒體上線。".tr, 12f, Daily.muted, 500, 17.4f, modifier = Modifier.padding(top = 4.dp))
                } else {
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 44.dp).clip(Paper.round(13.dp)).background(Daily.azureSoft, Paper.round(13.dp))
                        .border(Daily.hair, Daily.azureFrame, Paper.round(13.dp)).clickable(role = Role.Button) { shareOpen = true }.testTag("food:shareOpen"),
                        contentAlignment = Alignment.Center) { Label("📌 " + "貼上家庭群".tr, 14.4f, Daily.azure, 900, 20f) }
                }
                Box(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 44.dp).clip(Paper.round(13.dp)).background(Daily.card, Paper.round(13.dp))
                    .border(Daily.hair, Daily.line2, Paper.round(13.dp)).clickable(role = Role.Button) {
                        val t = shareText(title, pick, day, shareKcal)
                        val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, t) }
                        runCatching { context.startActivity(Intent.createChooser(i, "分享到 LINE 或其他 App".tr)) }
                    }.testTag("food:shareLine"), contentAlignment = Alignment.Center) {
                    Label("💬 " + "一鍵送到 LINE".tr, 14.4f, Daily.navy, 900, 20f)
                }
                Label("朋友在 LINE 先預覽卡片，想記錄再加入大D。".tr, 12.2f, Daily.muted, 500, 17.6f, modifier = Modifier.padding(top = 6.dp))
                shareNote?.let { ok ->
                    Label(if (ok) "✓ 已貼上群組對話。".tr else "貼上失敗，請確認網路或群組狀態後再試。".tr, 13f, if (ok) Daily.green else Daily.dangerInk, 800, 19f, modifier = Modifier.padding(top = 4.dp))
                    if (ok) DPill("去群組對話看 ›".tr, tag = "food:goShareChat", minWidth = 0f) { open("chats") }
                }
            }
        }
    }
}

@Composable private fun BigFoodButton(title: String, sub: String, primary: Boolean, tag: String, modifier: Modifier = Modifier, click: () -> Unit) {
    val shape = Paper.round(16.dp)
    val bg = if (primary) Daily.goldSoft else Daily.card
    val frame = if (primary) tint(Color(0xFFE8D6A8)) else Daily.line
    Column(modifier.testTag(tag).heightIn(min = 86.dp).clip(shape).background(bg, shape).border(Daily.hair, frame, shape)
        .clickable(role = Role.Button, onClick = click).padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Label(title, 15.6f, Daily.navy, 900, 21f)
        Label(sub, 11.8f, Daily.muted, 500, 16.5f, align = TextAlign.Center, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable private fun EntryCard(title: String, sub: String, tag: String, modifier: Modifier = Modifier, click: () -> Unit) {
    Column(modifier.testTag(tag).heightIn(min = 70.dp).clip(Paper.round(16.dp)).background(Daily.card, Paper.round(16.dp))
        .border(Daily.hair, Daily.line, Paper.round(16.dp)).clickable(role = Role.Button, onClick = click).padding(12.dp),
        verticalArrangement = Arrangement.Center) {
        Label(title, 15f, Daily.navy, 900, 21f)
        Label(sub, 12f, Daily.muted, 500, 17f, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable private fun DayArrow(s: String, tag: String, click: () -> Unit) {
    Box(Modifier.size(42.dp).clip(CircleShape).background(Daily.card, CircleShape).border(Daily.hair, Daily.line, CircleShape)
        .clickable(role = Role.Button, onClick = click).testTag(tag), contentAlignment = Alignment.Center) {
        Label(s, 18f, Daily.navy, 900, 22f, literal = true)
    }
}

@Composable private fun ShareText(title: String, m: Meeting, day: LocalDate, openKcal: Boolean) {
    val lines = mutableListOf("🍜 $title", slotLabel(slot(m)) + " · " + "${day.monthValue}/${day.dayOfMonth} " + hhmm(m.createdAt))
    if (openKcal) lines += "約 {0} 大卡 · 蛋白質 {1} g（AI 估算）".trf(m.nutrition?.kcal ?: 0, m.nutrition?.protein ?: 0)
    Box(Modifier.fillMaxWidth().padding(top = 8.dp).clip(Paper.round(11.dp)).background(Daily.azureSoft, Paper.round(11.dp)).padding(10.dp)) {
        Label(lines.joinToString("\n"), 13f, Daily.navy2, 600, 19.5f, literal = true)
    }
}

private fun shareText(title: String, m: Meeting, day: LocalDate, openKcal: Boolean): String {
    val sb = StringBuilder()
    sb.append("🍜 ").append(title).append("\n").append(slotLabel(slot(m))).append(" · ").append("${day.monthValue}/${day.dayOfMonth} ").append(hhmm(m.createdAt))
    if (openKcal) sb.append("\n").append("約 ${m.nutrition?.kcal ?: 0} 大卡 · 蛋白質 ${m.nutrition?.protein ?: 0} g（AI 估算）")
    sb.append("\n— 大D 飲食")
    return sb.toString()
}

private fun postShare(context: Context, scope: kotlinx.coroutines.CoroutineScope, account: String, gid: String, title: String,
                     m: Meeting, day: LocalDate, openKcal: Boolean, done: (Boolean) -> Unit) {
    val text = shareText(title, m, day, openKcal)
    scope.launch {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                AccountClient.groupPost(secret, gid, org.json.JSONObject().put("text", text))
            }.isSuccess
        }
        done(ok)
    }
}

private fun dayTitle(d: LocalDate, today: LocalDate): String {
    val wd = listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")[d.dayOfWeek.value - 1]
    val base = "${d.monthValue}月${d.dayOfMonth}日 $wd"
    return when (d) {
        today -> "今日 · $base"
        today.minusDays(1) -> "昨日 · $base"
        else -> "$base"
    }
}

private fun hhmm(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
private fun slotLabel(s: Int): String = when (s) {
    1 -> "早餐".tr; 2 -> "午餐".tr; 3 -> "晚餐".tr; else -> "這餐".tr
}
private fun slotColor(s: Int): Color = when (s) { 1 -> Daily.gold; 2 -> Daily.azure; 3 -> Daily.navy2; else -> Daily.muted }

/** 月曆色點等級：0 未記錄、1 目標內、2 略超（≤110%）、3 超標、4 今日進行中。 */
private fun dayLevel(d: LocalDate, kcal: Int, today: LocalDate, goal: Int): Int = when {
    d > today || kcal <= 0 -> if (d == today) 4 else 0
    d == today -> if (kcal > goal * 1.1) 3 else 4
    kcal <= goal -> 1
    kcal <= goal * 1.1 -> 2
    else -> 3
}
private fun levelColor(level: Int): Color = when (level) {
    1 -> Daily.green; 2 -> Daily.gold; 3 -> Daily.dangerInk; 4 -> Daily.azure; else -> Daily.line2
}

