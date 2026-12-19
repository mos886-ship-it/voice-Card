package com.example.wristai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 騎乘感測器（2026-12-20 哈哈；照 preview_new_1319.html 的 mineSensors 區塊做成 V2 頁）：
 * 四台裝置：🔄 踏頻感測器、❤️ 心率帶／手錶心率、⚡ 功率計、🛞 速度感測器。
 * 每台顯示狀態文字（已連接／未連接與儀表會顯示什麼）＋「連接／中斷」按鈕（存 prefs `v2-sensors`；預設照 html：
 * 踏頻、心率、功率已連接，速度未配對）。附 Bluetooth 標準協定、常見品牌範例、數據來源說明。
 * 注意：Bluetooth 掃描配對還沒接（App 內沒有 BLE 實作），按鈕先示範連接／中斷的狀態，頁面下方寫明。
 */
@Composable internal fun V2SensorsPage(back: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("v2-sensors", 0) }
    var tick by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun on(key: String): Boolean {
        if (tick < 0) return false
        val def = key != "speed"   // html：踏頻／心率／功率預設已連接，速度未配對
        return prefs.getBoolean(key, def)
    }
    fun toggle(key: String) {
        if (pending.isNotBlank()) return
        pending = key
        scope.launch {
            delay(700)   // 「連接中…」示範
            prefs.edit().putBoolean(key, !on(key)).apply()
            pending = ""; tick++
        }
    }
    data class Dev(val key: String, val icon: String, val name: String, val onText: String, val offText: String, val btnOn: String, val btnOff: String)
    val devs = listOf(
        Dev("cadence", "🔄", "踏頻感測器".tr, "已連接 · Bluetooth · 踏頻即時傳入儀表".tr, "未連接 · 踏頻顯示 --".tr, "中斷".tr + "踏頻感測器".tr, "連接".tr + "踏頻感測器".tr),
        Dev("hr", "❤️", "心率帶／手錶心率".tr, "已連接 · 手錶心率 · Bluetooth".tr, "未連接 · 心率顯示 --".tr, "中斷".tr + "心率帶／手錶心率".tr, "連接".tr + "心率帶／手錶心率".tr),
        Dev("power", "⚡", "功率計".tr, "已連接 · Bluetooth · 功率為實測值".tr, "未連接 · 功率改依速度／坡度估算並標「估算」".tr, "中斷".tr + "功率計".tr, "連接".tr + "功率計".tr),
        Dev("speed", "🛞", "速度感測器".tr, "已連接 · Bluetooth · 速度以輪速為主、GPS 校正".tr, "未配對 · 速度／里程用手機 GPS".tr, "中斷".tr + "速度感測器".tr, "連接".tr + "速度感測器".tr),
    )

    Column(Modifier.fillMaxWidth().testTag("sensorsPage"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DailyTitle("‹ " + "返回".tr, R.raw.v2_wheel, "騎乘感測器".tr, "Bluetooth 配對".tr, onBack = back)
        DP("Bluetooth 配對踏頻／心率／功率／速度，儀表數據從這裡來。".tr)

        // 四台裝置
        DCard(tag = "sensors:list") {
            devs.forEachIndexed { i, d ->
                val connected = on(d.key)
                val busy = pending == d.key
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp).testTag("sensors:dev:${d.key}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(40.dp).clip(Paper.round(12.dp)).background(Daily.azureSoft, Paper.round(12.dp)), contentAlignment = Alignment.Center) {
                        Label(d.icon, 18f, Daily.navy, 700, 22f, literal = true)
                    }
                    Column(Modifier.weight(1f)) {
                        Label(d.name, 14.8f, Daily.navy, 900, 21f)
                        Label((if (connected) "● " else "○ ") + (if (busy) "連接中…".tr else if (connected) d.onText else d.offText), 12.4f,
                            if (connected) Daily.green else Daily.muted, 600, 18f, modifier = Modifier.testTag("sensors:status:${d.key}"))
                    }
                    DTog(if (busy) "…".tr else if (connected) "中斷".tr else "連接".tr, on = false, tag = "sensors:toggle:${d.key}", minWidth = 0f) { toggle(d.key) }
                }
                if (i < devs.lastIndex) DRule(true)
            }
        }

        DCard(tag = "sensors:note") {
            DP("Bluetooth 配對一次就記住，之後開騎乘儀表自動連接。多數感測器同時只能連少數接收端，已連碼錶時手機可能連不上；手錶心率要開運動模式才有即時心率，不當心率帶承諾。沒連感測器的欄位在儀表顯示「--」，不會用假數據充數；功率沒有功率計時改顯示估算值並標「估算」。".tr)
            DP("ⓘ " + "Bluetooth 掃描配對還沒接上：這裡的「連接／中斷」先示範狀態變化（照原稿預設：踏頻、心率、功率已連接，速度未配對）；接上 Bluetooth 後才會真的抓感測器資料。".tr, Modifier.padding(top = 6.dp))
        }

        // 常見品牌範例
        DCard(tag = "sensors:brands") {
            DH4("常見品牌範例".tr)
            DP("以標準 Bluetooth 協定為主：CSC（速度／踏頻）、HR（心率）、Cycling Power（功率）。".tr)
            BrandRow("踏頻／速度 · CSC", "Garmin 踏頻／速度感測器、Wahoo RPM、Bryton、Magene 邁金")
            BrandRow("心率 · HR", "Garmin 心率帶、Wahoo TICKR、Polar、Apple Watch／Wear OS 手錶（開運動模式，經手錶版大D 傳心率）")
            BrandRow("功率 · Cycling Power", "Garmin 功率踏板、Stages、Favero Assioma、Magene 邁金")
            DP("只要支援標準藍牙協定即可配對——上面是常見範例，未實測的不寫「已驗證」，也不是獨家合作；清單外的標準協定裝置一樣能連。".tr, Modifier.padding(top = 6.dp))
        }

        // 數據來源說明
        DCard(tag = "sensors:sources") {
            DH4("數據來源說明".tr)
            DP("儀表每個數字從哪來，讀不到就顯示「--」。".tr)
            SrcRow("速度／里程".tr, "手機 GPS＋輪速校正；連上速度感測器後以輪速為主、GPS 校正。".tr)
            SrcRow("累計爬升".tr, "GPS＋氣壓計校正；手機沒有氣壓計時，顯示 GPS 高度估算並標明。".tr)
            SrcRow("目前坡度".tr, "計算值：最近一段的高度變化 ÷ 前進距離，不是感測器直接量到的。".tr)
            SrcRow("踏頻".tr, "藍牙踏頻感測器或功率計（多數功率計含踏頻）；沒連感測器顯示「--」，手機自己量不到。".tr)
            SrcRow("心率".tr, "心率帶（Bluetooth），或手錶開運動模式的即時心率；沒連顯示「--」，全組排行也只顯示速度與里程。".tr)
            SrcRow("功率".tr, "功率計實測；沒有功率計時依速度、坡度、體重估算，欄位會標「估算」，不冒充實測。".tr)
            SrcRow("熱量".tr, "依功率（或心率）估算，標「估算」；騎完自動記進飲食與記錄。".tr)
            DP("感測器就在上方用 Bluetooth 配對，配對一次之後開儀表自動連接；儀表最下方一列會顯示幾台已連，點「感測器設定／數據來源」就跳回這裡。".tr, Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable private fun BrandRow(tag: String, text: String) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).testTag(tag)) {
        Box(Modifier.background(Daily.azureSoft, Paper.round(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
            Label(tag, 12f, Daily.azure, 900, 17f, literal = true)
        }
        Label(text, 13.2f, Daily.navy2, 500, 20f, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable private fun SrcRow(name: String, desc: String) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Label(name, 13.4f, Daily.navy, 900, 19.5f, modifier = Modifier.width(74.dp))
        Label(desc, 13f, Daily.navy2, 500, 19.6f, modifier = Modifier.weight(1f))
    }
}
