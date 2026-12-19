package com.example.wristai.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.GeoFix
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.FoodDb
import com.example.wristai.FoodGoals
import com.example.wristai.FoodLog
import com.example.wristai.FoodRegion
import com.example.wristai.HealthSync
import com.example.wristai.Meeting
import com.example.wristai.MeetingStatus
import com.example.wristai.MeetingStore
import com.example.wristai.R
import com.example.wristai.Settings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 飲食設定（把舊版 FoodHub「設定」分頁移植到新版日常紙本風）：
 * 1. 健康目標 4 模式（均衡／減脂控卡／增肌高蛋白／控糖穩血糖）→ FoodGoals.setMode 套用預設並存 `wristai_settings`。
 * 2. 每日目標數字：熱量 800–6000、蛋白質 10–400、纖維 5–100（Settings）；控糖碳水上限 180 g（FoodGoals.carbCap，唯讀顯示）。
 * 3. 營養資料庫地區（FoodRegion：自動／台灣／美國／日本／韓國＋FoodDb.has）。
 * 4. 飲食同步到健康（Health Connect 寫入權限、狀態、Samsung Health 說明、同步過去的記錄、上次同步）。
 * 5. 拍照地點（GeoFix 前景／背景定位權限）。
 * 6. 其他設定在「我的」›（AI 模型、介面…）。
 * 這頁掛在 V2Shell 可捲動 Column 裡，自己不再 verticalScroll。
 */
@Composable internal fun FoodSettingsPage(back: () -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val meetings by MeetingStore.meetings.collectAsState()
    // 健康目標＋每日目標
    var mode by remember { mutableStateOf(FoodGoals.mode(context)) }
    var kcal by remember { mutableIntStateOf(Settings.dailyKcalGoal(context)) }
    var protein by remember { mutableIntStateOf(Settings.proteinGoal(context)) }
    var fiber by remember { mutableIntStateOf(Settings.fiberGoal(context)) }
    var carbCap by remember { mutableIntStateOf(FoodGoals.carbCap(context)) }
    // 營養資料庫
    val region = FoodRegion
    var sel by remember { mutableStateOf(region.setting(context)) }
    val here = remember { region.current(context) }
    // 健康同步
    var syncOn by remember { mutableStateOf(Settings.healthSync(context)) }
    var syncStatus by remember { mutableStateOf(HealthSync.status(context)) }
    var granted by remember { mutableStateOf(false) }
    var lastSync by remember { mutableStateOf(Settings.healthSyncLast(context)) }
    var syncMsg by remember { mutableStateOf<String?>(null) }
    var syncBusy by remember { mutableStateOf(false) }
    val hasSamsung = remember { HealthSync.hasSamsungHealth(context) }
    val permLauncher = rememberLauncherForActivityResult(HealthSync.permissionContract()) { result ->
        val ok = result.containsAll(HealthSync.PERMISSIONS)
        granted = ok
        if (ok) { syncOn = true; Settings.setHealthSync(context, true); scope.launch {
            syncBusy = true
            val n = runCatching { HealthSync.syncAll(context) }
            syncBusy = false
            lastSync = Settings.healthSyncLast(context)
            syncMsg = n.fold({ if (it == 0) "沒有要同步的飲食記錄".tr else "已同步 {0} 筆飲食記錄".trf(it) }, { "同步失敗：{0}".trf(it.message ?: "未知錯誤".tr) })
        } } else syncMsg = "沒有取得寫入權限，同步沒有打開".tr
    }
    LaunchedEffect(Unit) {
        while (true) {
            syncStatus = HealthSync.status(context)
            granted = syncStatus == "available" && HealthSync.hasPermission(context)
            delay(1_500)
        }
    }
    fun syncAll() {
        syncBusy = true
        scope.launch {
            val n = runCatching { HealthSync.syncAll(context) }
            syncBusy = false
            lastSync = Settings.healthSyncLast(context)
            syncMsg = n.fold({ if (it == 0) "沒有要同步的飲食記錄".tr else "已同步 {0} 筆飲食記錄".trf(it) }, { "同步失敗：{0}".trf(it.message ?: "未知錯誤".tr) })
        }
    }
    // 拍照地點
    var geoFg by remember { mutableStateOf(GeoFix.hasPermission(context)) }
    var geoBg by remember { mutableStateOf(GeoFix.hasBackgroundPermission(context)) }
    val geoFgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { geoFg = GeoFix.hasPermission(context) }
    val geoBgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { geoBg = GeoFix.hasBackgroundPermission(context) }
    LaunchedEffect(Unit) {
        while (true) {
            geoFg = GeoFix.hasPermission(context)
            geoBg = GeoFix.hasBackgroundPermission(context)
            delay(1_000)
        }
    }

    Column(Modifier.fillMaxWidth().testTag("foodSettings"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DailyTitle("‹ " + "飲食".tr, R.raw.v2_food, "飲食設定".tr, "健康目標・營養資料庫".tr, onBack = back)

        // 1. 健康目標
        DCard(tag = "fs:goals", top = 15f, bottom = 15f) {
            DH4("健康目標".tr)
            DP("選了就換一組每日目標，AI 的營養小提醒也照目標講重點。".tr)
            val modes = FoodGoals.ALL
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                modes.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { m ->
                            DPill(FoodGoals.label(m), on = mode == m, tag = "fs:mode:$m", minWidth = 0f) {
                                FoodGoals.setMode(context, m)
                                mode = m; kcal = Settings.dailyKcalGoal(context); protein = Settings.proteinGoal(context)
                                fiber = Settings.fiberGoal(context); carbCap = FoodGoals.carbCap(context)
                            }
                        }
                    }
                }
            }
            DP(when (mode) {
                FoodGoals.LOSE -> "熱量目標較低，提醒份量、油脂與含糖飲料。".tr
                FoodGoals.MUSCLE -> "蛋白質目標較高，提醒下一餐補哪些蛋白質。".tr
                FoodGoals.SUGAR -> "每天碳水上限 180 g，特別標出精緻澱粉與含糖飲料（適合銀髮族與三高）。".tr
                else -> "一般的均衡飲食建議。".tr
            }, Modifier.padding(top = 8.dp))
        }

        // 2. 每日目標
        DCard(tag = "fs:daily", top = 15f, bottom = 15f) {
            DH4("每日目標".tr)
            DP("今天的進度、分析頁的達標天數都依這裡計算".tr)
            NumberStepper("熱量（大卡／天）".tr, kcal, 800, 6000, 100, "fs:kcal") {
                kcal = it; Settings.setDailyKcalGoal(context, it)
            }
            NumberStepper("蛋白質（g／天）".tr, protein, 10, 400, 5, "fs:protein") {
                protein = it; Settings.setProteinGoal(context, it)
            }
            NumberStepper("膳食纖維（g／天）".tr, fiber, 5, 100, 5, "fs:fiber") {
                fiber = it; Settings.setFiberGoal(context, it)
            }
            if (carbCap > 0) {
                val today = LocalDate.now()
                val zone = ZoneId.systemDefault()
                val todayCarbs = meetings.filter { FoodLog.isFood(it.id) && it.status == MeetingStatus.DONE && it.nutrition != null &&
                    Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() == today }.sumOf { it.nutrition?.carbs ?: 0 }
                Label("每日碳水上限".tr + " ${carbCap} g · " + "今天".tr + " ${todayCarbs} / ${carbCap} g", 13.2f,
                    if (todayCarbs > carbCap) Daily.dangerInk else Daily.navy2, 800, 19f, modifier = Modifier.padding(top = 6.dp), literal = true)
                Label("控糖目標（控糖穩血糖）每天碳水上限 180 g；換其他目標就取消上限。".tr, 12.2f, Daily.muted, 500, 17.6f)
            }
            Label("熱量為 AI 依口述估算，僅供參考，不能取代營養師或醫療建議。".tr, 12.2f, Daily.muted, 500, 17.6f, modifier = Modifier.padding(top = 8.dp))
        }

        // 3. 營養資料庫（地區）
        DCard(tag = "fs:region", top = 15f, bottom = 15f) {
            DH4("營養資料庫".tr)
            val opts = listOf(region.AUTO to "自動".tr) + region.SUPPORTED.map { it to region.name(it) }
            Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                opts.forEach { (code, label) ->
                    DPill(label, on = sel == code, tag = "fs:region:$code", minWidth = 0f) { sel = code; region.set(context, code) }
                }
            }
            val used = if (sel == region.AUTO) here else sel
            val has = remember(used, sel) { FoodDb.has(context, used) }
            DP((if (sel == region.AUTO) "依這一餐的所在地自動選（GPS，沒有就用電信網路的國家）。現在在：{0}。".trf(region.name(here)) else "") +
                (if (has) "用{0}的官方食品成分資料計算熱量與營養素，份量依當地習慣估算。".trf(region.name(used))
                 else "{0}還沒有內建資料庫：熱量由 AI 估算，份量依當地習慣。".trf(region.name(used))), Modifier.padding(top = 8.dp))
        }

        // 4. 飲食同步到健康（Health Connect）
        DCard(tag = "fs:health", top = 15f, bottom = 15f) {
            DH4("健康同步".tr)
            DSwitchRow("飲食同步到健康".tr, "每筆飲食記錄做完，自動寫入熱量與蛋白質、碳水、脂肪；刪除記錄也會一起刪除".tr,
                syncOn && granted, "fs:healthSwitch", pending = syncBusy) {
                syncMsg = null
                if (syncOn && granted) { syncOn = false; Settings.setHealthSync(context, false) }
                else if (granted) { syncOn = true; Settings.setHealthSync(context, true); syncAll() }
                else if (syncStatus == "available") permLauncher.launch(HealthSync.PERMISSIONS)
                else syncMsg = if (syncStatus == "update") "需要安裝或更新 Health Connect".tr else "這支手機不支援 Health Connect".tr
            }
            HealthTargetLine("Google · Health Connect", when {
                syncStatus == "none" -> "這支手機不支援".tr
                syncStatus == "update" -> "需要安裝或更新 Health Connect".tr
                granted -> "已授權寫入飲食".tr
                else -> "尚未授權".tr
            }, action = when (syncStatus) { "update" -> "安裝".tr; "available" -> "開啟".tr; else -> null }) { HealthSync.openHealthConnect(context) }
            val samsungOn = hasSamsung && syncOn && granted
            HealthTargetLine("Samsung Health", when {
                !hasSamsung -> "這支手機沒有安裝 Samsung Health".tr
                samsungOn -> "經 Health Connect 同步（Samsung Health → 設定 → Health Connect 開著就會收到）".tr
                else -> "經 Health Connect 同步：打開上面的開關，並在 Samsung Health → 設定 → Health Connect 開啟「飲食」".tr
            }, action = if (hasSamsung) "開啟".tr else null) { HealthSync.openSamsungHealth(context) }
            HealthTargetLine("Apple 健康".tr, "只在 iPhone 版（寫入「健康」App）".tr, action = null) {}
            if (syncOn && granted) {
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(if (lastSync.first > 0) "上次同步 ".tr + SimpleDateFormat("M/d HH:mm", Locale.TAIWAN).format(Date(lastSync.first)) + " · {0} 筆".trf(lastSync.second)
                        else "還沒同步過".tr, 12.6f, Daily.muted, 600, 18f, Modifier.weight(1f))
                    DPill(if (syncBusy) "同步中…".tr else "同步過去的記錄".tr, tag = "fs:healthSync", pending = syncBusy, minWidth = 0f) { syncMsg = null; syncAll() }
                }
            }
            syncMsg?.let { Label(it, 12.6f, Daily.navy2, 700, 18f, modifier = Modifier.padding(top = 4.dp)) }
            Label("只寫入飲食，不讀取任何健康資料。熱量為 AI 估算，僅供參考。".tr, 12.2f, Daily.muted, 500, 17.6f, modifier = Modifier.padding(top = 8.dp))
        }

        // 5. 拍照地點（錄音／拍照時記錄地點）
        DCard(tag = "fs:place", top = 15f, bottom = 15f) {
            DH4("用手機記錄地點".tr)
            DP(when {
                geoBg -> "已開啟：手錶或手機開始錄音時，用手機定位當 GPS 戳記".tr
                geoFg -> "只在使用 App 時：手機錄音會記錄；手錶錄音時手機多半在背景，會改用手錶 GPS".tr
                else -> "未開啟：手錶錄音改用手錶 GPS；手機錄音不記錄地點".tr
            })
            if (!geoBg) {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 42.dp).clip(Paper.round(13.dp)).background(Daily.card, Paper.round(13.dp))
                    .border(Daily.hair, Daily.line2, Paper.round(13.dp)).clickable(role = Role.Button) {
                        if (!geoFg) geoFgLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        else if (Build.VERSION.SDK_INT >= 29) geoBgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    }.testTag("fs:geoBtn"), contentAlignment = Alignment.Center) {
                    Label(if (!geoFg) "允許定位".tr else "改成「一律允許」".tr, 14.2f, Daily.navy, 900, 20f)
                }
                if (geoFg) Label("系統會開啟定位權限頁，請選「一律允許」。大D 只在開始錄音的那一刻定位一次，不會持續追蹤。".tr, 12.2f, Daily.muted, 500, 17.6f, modifier = Modifier.padding(top = 6.dp))
            }
        }

        // 6. 其他設定
        DCard(tag = "fs:more", top = 12f, bottom = 12f) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open("me") }.testTag("fs:moreBtn"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label("其他設定在「我的」".tr, 14.6f, Daily.navy, 900, 20f)
                    Label("AI 模型、助理設定、通知、隱私、介面語言…".tr, 12.2f, Daily.muted, 500, 17.6f)
                }
                Label("›", 16f, Daily.muted, 700, 20f, literal = true)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** 數字步進列：－／值／＋，寫入 Settings（熱量 100 一階、蛋白質與纖維 5 一階）。 */
@Composable private fun NumberStepper(title: String, value: Int, min: Int, max: Int, step: Int, tag: String, save: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(title, 13.2f, Daily.navy, 800, 19f)
            Label(if (value >= max) "已到上限".tr else if (value <= min) "已到下限".tr else "{0}–{1}".trf(min, max), 11.6f, Daily.muted, 500, 16.4f, literal = true)
        }
        StepButton("－", "$tag:down") { if (value - step >= min) save(value - step) }
        Label("%,d".format(value), 16f, Daily.navy, 900, 22f, Modifier.widthIn(min = 64.dp), align = androidx.compose.ui.text.style.TextAlign.Center, literal = true)
        StepButton("＋", "$tag:up") { if (value + step <= max) save(value + step) }
    }
}

@Composable private fun StepButton(s: String, tag: String, click: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(Daily.card, CircleShape).border(Daily.hair, Daily.line2, CircleShape)
        .clickable(role = Role.Button, onClick = click).testTag(tag), contentAlignment = Alignment.Center) {
        Label(s, 17f, Daily.navy, 900, 20f, literal = true)
    }
}

@Composable private fun HealthTargetLine(name: String, state: String, action: String?, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(name, 13.4f, Daily.navy, 900, 19f)
            Label(state, 12f, Daily.muted, 500, 17.4f)
        }
        if (action != null) DPill(action, tag = "fs:target:$name", minWidth = 0f) { click() }
    }
}
