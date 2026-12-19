package com.example.wristai.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.GeoFix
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
import java.util.Calendar
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** 登山儀表（預覽 data-screen="hiking"）的單人／群組切換（Logo 行右邊與頁內共用；預設單人）。 */
internal object DeepHikeUi {
    var group by mutableStateOf(false)
}

/**
 * 畫面「登山儀表」真資料版（S1 A24 deep.hiking）：
 * S1 目前有的欄位：sessions[{contact,name,started_at,at,active,lat,lon,pace}]、finish[{contact,name,at,summary{lat,lon,started_at,last_at}}]；
 * 動作：POST .../deep/hiking/report {lat,lon,pace}、finish {}。
 * S1 還沒有的：海拔、累計爬升、攻頂距離、心率、步數熱量、分段步速、休息、語音廣播、私下提醒 → 不做假的（標「尚未回傳／還沒有資料」），已列 A32 後端需求。
 * 距離：用事件集合點（place lat/lon）和自己/領先者的 GPS 算直線距離（haversine），畫面寫「直線」不假裝沿步道。
 */
@Composable internal fun LiveDeepHiking(gid: String, eid: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = AccountStore.contact(context).orEmpty()
    var ev by remember(eid) { mutableStateOf<JSONObject?>(null) }
    var h by remember(eid) { mutableStateOf<JSONObject?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val showGroup = DeepHikeUi.group
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) { /* 使用者同意後再按一次 */ } else err = "沒有定位權限；可以到系統設定打開，或請主辦人代報。".tr
    }

    LaunchedEffect(gid, eid, tick) {
        withContext(Dispatchers.IO) {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                if (ev == null) ev = fetchEvent(context, gid, eid)
                h = AccountClient.groupEventDeep(secret, gid, eid).optJSONObject("deep")?.optJSONObject("hiking")
            }.onFailure { err = "讀不到登山資料，請稍後再試。".tr }
        }
    }
    LaunchedEffect(gid, eid) { while (true) { delay(5_000); tick++ } }

    val meSession = { s: JSONArray ->
        var r: JSONObject? = null
        for (i in 0 until s.length()) s.optJSONObject(i)?.let { if (it.optString("contact") == account) r = it }
        r
    }
    fun report(start: Boolean = false) {
        if (busy) return
        if (!GeoFix.hasPermission(context)) {
            locPerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            return
        }
        busy = true; err = null
        scope.launch {
            try {
                val fix = withContext(Dispatchers.IO) { runCatching { GeoFix.current(context, 8000) }.getOrNull() }
                if (fix == null) { err = "拿不到目前位置，請到空曠處再試。".tr; return@launch }
                withContext(Dispatchers.IO) {
                    val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                    val body = JSONObject().put("lat", fix.lat).put("lon", fix.lon)
                    (h?.optJSONArray("sessions")?.let { s -> meSession(s) }?.optDouble("pace")?.takeIf { it > 0.0 })?.let { body.put("pace", it) }
                    val r = AccountClient.groupEventDeepAction(secret, gid, eid, "hiking", "report", body)
                    val dd = r.optJSONObject("deep")
                    (dd?.optJSONObject("hiking") ?: dd)?.let { h = it }
                }
            } catch (e: Exception) { err = "回報失敗，請稍後再試。".tr } finally { busy = false; tick++ }
        }
    }
    fun finish() {
        if (busy) return
        busy = true; err = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val secret = AccountStore.deviceSecret(context) ?: error("no secret")
                    val r = AccountClient.groupEventDeepAction(secret, gid, eid, "hiking", "finish", JSONObject())
                    val dd = r.optJSONObject("deep")
                    (dd?.optJSONObject("hiking") ?: dd)?.let { h = it }
                }
            } catch (e: Exception) { err = "結束回報失敗，請稍後再試。".tr } finally { busy = false; tick++ }
        }
    }

    val block = h
    val sessions = block?.optJSONArray("sessions") ?: JSONArray()
    val finishes = block?.optJSONArray("finish") ?: JSONArray()
    val activeSessions = (0 until sessions.length()).mapNotNull { sessions.optJSONObject(it) }.filter { it.optBoolean("active", true) }
    val myS = meSession(sessions)
    val myActive = myS?.optBoolean("active", true) == true
    val myFin = (0 until finishes.length()).mapNotNull { finishes.optJSONObject(it) }.firstOrNull { it.optString("contact") == account }
    val place = ev?.optJSONObject("place")
    val homeLat = place?.optDouble("lat", 0.0)?.takeIf { it != 0.0 }
    val homeLon = place?.optDouble("lon", 0.0)?.takeIf { it != 0.0 }
    fun distM(lat: Double, lon: Double): Double? {
        if (homeLat == null || homeLon == null) return null
        return haversineM(lat, lon, homeLat, homeLon)
    }
    // 領先者＝步速最快（pace 最小）；沒有 pace 就比距集合點直線距離最近
    val ranked = activeSessions.sortedWith(compareBy<JSONObject> { if (it.optDouble("pace", 0.0) > 0.0) it.optDouble("pace") else 1e9 }
        .thenBy { s -> distM(s.optDouble("lat", 0.0), s.optDouble("lon", 0.0)) ?: 1e9 })
    val leader = ranked.firstOrNull()
    val nActive = activeSessions.size
    val nFin = finishes.length()

    Column(Modifier.fillMaxSize().testTag("deepHiking").background(tintNight(Color(0xFF100E06))).verticalScroll(rememberScrollState())
        .background(Brush.verticalGradient(listOf(tintNight(Color(0xFF0E1A12)), tintNight(Color(0xFF100E06)))))
        .padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 22.dp)) {
        NightHead("🥾 " + "登山儀表".tr, if (nActive > 0) "LIVE" else if (nFin > 0) "已結束".tr else "未開始".tr, nActive > 0) { onBack() }
        H(8f)
        // Dylan 2026-12-20：深度卡第二列（各種卡星星列）不要顯示了
        H(13f)

        // 活動列（事件 + 集合點）
        NightCard(120) {
            val title = ev?.optString("title").orEmpty().ifBlank { "登山".tr }
            val placeName = place?.optString("name").orEmpty()
            Ink("🥾 " + title + (if (placeName.isNotBlank()) " · " + placeName else ""), 15.68f, line = 24f)
            H(6f)
            Ink(
                (if (nActive > 0) "{0} 人回報中".trf(nActive) else "還沒有人開始回報".tr) +
                    (if (nFin > 0) " · " + "{0} 人已結束".trf(nFin) else "") +
                    (homeLat?.let { at -> " · " + "集合點 {0}, {1}".trf(at, homeLon ?: 0.0) }.orEmpty()),
                12.8f, ice, 700, 21f)
            H(8f)
            Ink("S1 目前會收：位置（緯度／經度）和步速；海拔、距離、心率、步數、熱量等手錶資料還没回傳，沒有的數字不顯示假值。".tr, 12.6f, slate, 500, 20f)
            err?.let { H(8f); Ink(it, 13f, coral, 700, 20f) }
        }
        H(13f)

        if (!showGroup) {
            // ---------- 單人：我的回報 ----------
            NightCard(150) {
                NightTitle("🥾 " + "我的回報".tr, when {
                    myActive -> "回報中".tr
                    myFin != null -> "已結束・平安".tr
                    else -> "還沒開始".tr
                })
                H(8f)
                if (myActive && myS != null) {
                    Ink("開始".tr + " " + fmtTime(myS.optLong("started_at")) + " · " + "最後回報".tr + " " + fmtTime(myS.optLong("at")), 13.2f, ice, 700, 21f)
                    H(4f)
                    Ink("位置 {0}, {1}".trf(myS.optDouble("lat", 0.0), myS.optDouble("lon", 0.0)) +
                        (distM(myS.optDouble("lat", 0.0), myS.optDouble("lon", 0.0))?.let { " · " + "距集合點直線 {0}".trf(fmtMeters(it)) } ?: ""),
                        13.2f, snow, 800, 21f)
                    myS.optDouble("pace", 0.0).takeIf { it > 0.0 }?.let { H(4f); Ink("步速".tr + " " + fmtPace(it), 13.2f, amber, 800, 21f) }
                    H(10f)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f)) { HkButton(if (busy) "回報中…".tr else "📍 " + "更新我的位置".tr, gold = true) { report() } }
                        Box(Modifier.weight(1f)) { HkButton(if (busy) "處理中…".tr else "🏁 " + "結束回報平安".tr, gold = false) { finish() } }
                    }
                } else if (myFin != null) {
                    Ink("已結束回報平安".tr + " " + fmtTime(myFin.optLong("at")), 13.2f, mint, 800, 21f)
                    val sm = myFin.optJSONObject("summary")
                    sm?.let {
                        H(4f)
                        Ink("最後位置 {0}, {1} · 開始".trf(it.optDouble("lat", 0.0), it.optDouble("lon", 0.0)) + " " + fmtTime(it.optLong("started_at")), 12.8f, ice, 600, 20f)
                    }
                    H(10f)
                    HkButton(if (busy) "處理中…".tr else "📍 " + "重新開始回報".tr, gold = true) { report() }
                } else {
                    Ink("開始登山時按下面，會把目前位置傳給全組；下山再按一次「結束回報平安」。".tr, 13.4f, ice, 600, 21f)
                    H(10f)
                    HkButton(if (busy) "定位中…".tr else "📍 " + "開始回報（記下位置）".tr, gold = true) { report() }
                }
            }
            H(13f)
            NightCard(140) {
                NightTitle("🧭 " + "我的位置".tr, if (homeLat != null) "距集合點直線距離" else "集合點未設定座標")
                H(8f)
                if (myS != null) {
                    val d = distM(myS.optDouble("lat", 0.0), myS.optDouble("lon", 0.0))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Ink(d?.let { fmtMeters(it) } ?: "--", 32f, snow, 900, 42f)
                        W(6f); Ink("直線距集合點".tr, 13f, slate, 700, 28f)
                    }
                    H(4f)
                    Ink("直線距離不是沿步道距離；S1 還沒有步道距離與海拔資料。".tr, 12.4f, slate, 500, 19f)
                } else Ink("還沒有回報位置。".tr, 13.2f, slate)
            }
            H(13f)
            NightCard(120) {
                NightTitle("🏔 " + "攻頂進度・海拔剖面".tr, "苗圃步道".tr)
                H(8f)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HkStat(Modifier.weight(1f), "目前海拔".tr, "--", "m", "手錶尚未回傳".tr)
                    HkStat(Modifier.weight(1f), "距主峰還差".tr, "--", "m " + "爬升".tr, "手錶尚未回傳".tr)
                    HkStat(Modifier.weight(1f), "攻頂進度".tr, "--", "%", "手錶尚未回傳".tr)
                }
                H(8f)
                Ink("海拔剖面（登山口→休息點→主峰）需要 S1 收海拔與距離後才會畫；先不畫假的曲線。".tr, 12.4f, slate, 500, 19f)
            }
            H(13f)
            NightCard(110) {
                NightTitle("❤️ " + "心率・步數・熱量".tr, "手錶資料")
                H(6f)
                Ink("心率區間（Z1–Z5）、步數、消耗熱量、分段步速：S1 還沒有這些欄位（A32 後端需求已列），目前不顯示假數字。".tr, 12.8f, ice, 600, 20f)
            }
            H(13f)
            NightCard(110) {
                NightTitle("🎙 " + "語音回報・私下提醒壓隊".tr, "不公開點名".tr)
                H(6f)
                Ink("語音廣播全組、落隊 300 公尺私下提醒壓隊需要 S1 新端點（A32）；現在可用群組對話的語音訊息。".tr, 12.8f, ice, 600, 20f)
            }
        } else {
            // ---------- 群組：全組 ----------
            NightCard(120) {
                NightTitle("🥾 " + "全組在線".tr, "{0} 人回報中".trf(nActive) + if (nFin > 0) " · " + "{0} 人已結束".trf(nFin) else "")
                H(8f)
                if (activeSessions.isEmpty() && finishes.length() == 0) Ink("還沒有人開始回報。".tr, 13.2f, slate)
                ranked.forEachIndexed { idx, s ->
                    val cid = s.optString("contact")
                    val lat = s.optDouble("lat", 0.0); val lon = s.optDouble("lon", 0.0)
                    val d = distM(lat, lon)
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Ink(if (idx == 0) "🥇" else "{0}.".trf(idx + 1), 12.5f, slate, 700, 20f)
                        Ink((if (cid == account) "你".tr else s.optString("name").ifBlank { cid }), 13.8f, if (cid == account) amber else snow, 800, 21f, Modifier.weight(1f))
                        if (s.optDouble("pace", 0.0) > 0.0) { Ink(fmtPace(s.optDouble("pace")), 13f, ice, 700, 20f); W(8f) }
                        if (d != null) { Ink(fmtMeters(d), 13f, mint, 700, 20f); W(8f) }
                        Ink(fmtClock(s.optLong("at")), 11.5f, slate, 600, 20f)
                    }
                }
                if (finishes.length() > 0) {
                    H(8f)
                    Ink("🏁 " + "已結束回報平安".tr, 13f, mint, 800, 20f)
                    (0 until finishes.length()).forEach { i ->
                        val f = finishes.optJSONObject(i) ?: return@forEach
                        val cid = f.optString("contact")
                        H(3f)
                        Ink("✓ " + (if (cid == account) "你".tr else f.optString("name").ifBlank { cid }) + " · " + fmtTime(f.optLong("at")), 13f, ice, 700, 20f)
                    }
                }
                H(6f)
                Ink("直線距離＝各自 GPS 到集合點的直線距離；不是沿步道距離。".tr, 12.2f, slate, 500, 19f)
            }
            H(13f)
            NightCard(120) {
                NightTitle("🏆 " + "即時排行".tr, "步速・距集合點")
                H(8f)
                if (ranked.isEmpty()) Ink("還沒有人回報，無法排行。".tr, 13.2f, slate)
                ranked.forEachIndexed { idx, s ->
                    val cid = s.optString("contact")
                    val pace = s.optDouble("pace", 0.0)
                    val d = distM(s.optDouble("lat", 0.0), s.optDouble("lon", 0.0))
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Ink("第 {0} 名".trf(idx + 1), 12.5f, tintNight(Color(0xFF3ED598)), 800, 20f, Modifier.width(64.dp))
                        Ink((if (cid == account) "你".tr else s.optString("name").ifBlank { cid }), 13.8f, snow, 800, 21f, Modifier.weight(1f))
                        Ink(if (pace > 0.0) fmtPace(pace) + " /km" else "--", 13f, amber, 800, 20f); W(10f)
                        Ink(d?.let { fmtMeters(it) } ?: "--", 13f, mint, 700, 20f)
                    }
                }
                H(6f)
                Ink("依步速排序（沒有步速的排後面）；實際步道排行需要沿步道距離（A32）。".tr, 12.2f, slate, 500, 19f)
            }
            H(13f)
            NightCard(120) {
                NightTitle("📏 " + "落隊距離".tr, "距領先者直線多遠 · 300m 提醒線".tr)
                H(8f)
                if (leader == null || ranked.size < 2) Ink("少於 2 人回報，還算不出落隊距離。".tr, 13.2f, slate)
                else {
                    val llat = leader.optDouble("lat", 0.0); val llon = leader.optDouble("lon", 0.0)
                    val lnm = if (leader.optString("contact") == account) "你".tr else leader.optString("name").ifBlank { leader.optString("contact") }
                    Ink("領先：".tr + lnm, 12.8f, mint, 800, 20f)
                    H(4f)
                    ranked.drop(1).forEach { s ->
                        val cid = s.optString("contact")
                        val m = haversineM(s.optDouble("lat", 0.0), s.optDouble("lon", 0.0), llat, llon)
                        val over = m > 300.0
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Ink((if (cid == account) "你".tr else s.optString("name").ifBlank { cid }), 13.4f, if (over) coral else snow, 800, 20f, Modifier.weight(1f))
                            Ink(fmtMeters(m) + (if (over) " · " + "超過 300m（建議私下提醒壓隊）".tr else ""), 12.4f, if (over) coral else ice, 700, 20f)
                        }
                    }
                }
                H(6f)
                Ink("超過 300 公尺大D 會私下提醒壓隊，不在群組公開點名；私下提醒與 GPS 背景共享等 S1 端點（A32）接上後才會自動送。".tr, 12.2f, slate, 500, 19f)
            }
            H(13f)
            NightCard(120) {
                NightTitle("❤️ " + "全組心率區間".tr, "{0} 人分布".trf(nActive))
                H(6f)
                Ink("心率區間（Z1 恢復／Z2 耐力／Z3 有氧／Z4 乳酸／Z5 極限）需要手錶心率上傳到 S1（A32）；目前 S1 只收位置與步速。".tr, 12.8f, ice, 600, 20f)
            }
            H(13f)
            NightCard(120) {
                NightTitle("📣 " + "語音廣播・🛖 休息點集合".tr, "全組耳機聽到".tr)
                H(6f)
                Ink("定點語音廣播與休息點集合（等齊再攻頂）需要 S1 新端點（A32）；現在要集合可先在群組對話發訊息。".tr, 12.8f, ice, 600, 20f)
            }
        }
        H(14f)
    }
}

@Composable private fun HkButton(label: String, gold: Boolean, click: () -> Unit) {
    val shape = Paper.round(16.dp)
    Box(Modifier.fillMaxWidth().heightIn(min = 54.dp).then(if (gold) Modifier.background(tintNight(Color(0xFF3ED598)), shape)
        else Modifier.background(tintNight(Color(0xFF16233C)), shape).border(1.dp, track, shape))
        .touch(label) { click() }.padding(horizontal = 10.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Ink(label, 14.2f, if (gold) tintNight(Color(0xFF081210)) else snow, 900, 20f, center = true)
    }
}

@Composable private fun HkStat(mod: Modifier, lab: String, value: String, unit: String, sub: String) {
    Column(mod, horizontalAlignment = Alignment.CenterHorizontally) {
        Ink(lab, 11.5f, slate, 700, 18f)
        Row(verticalAlignment = Alignment.Bottom) {
            Ink(value, 24f, snow, 900, 30f)
            W(2f); Ink(unit, 11.5f, slate, 700, 22f)
        }
        Ink(sub, 10.8f, slate, 500, 16f)
    }
}

private fun fmtPace(p: Double): String {
    if (p <= 0.0) return "--"
    val m = p.toInt(); val s = ((p - m) * 60).toInt().coerceIn(0, 59)
    return "%d:%02d".format(m, s)
}
private fun fmtMeters(m: Double): String = if (m >= 1000.0) "%.2f km".format(m / 1000.0) else "%d m".format(m.toInt())
private fun fmtTime(ms: Long): String {
    if (ms <= 0) return "--:--"
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    return "%02d:%02d".format(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
}
private fun fmtClock(ms: Long): String = fmtTime(ms)
private fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371000.0
    val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
    val dp = Math.toRadians(lat2 - lat1); val dl = Math.toRadians(lon2 - lon1)
    val a = sin(dp / 2).pow(2) + cos(p1) * cos(p2) * sin(dl / 2).pow(2)
    return 2 * r * asin(sqrt(a))
}
