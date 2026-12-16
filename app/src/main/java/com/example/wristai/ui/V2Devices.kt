package com.example.wristai.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.voiceai.talkcore.V2Watch
import com.example.voiceai.shared.WristAiProtocol
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.V2Workspace
import com.example.wristai.BuildConfig
import com.example.wristai.R
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** 手錶狀態：有沒有配對的手錶、手錶上有沒有裝大D（有宣告 wristai_watch 能力）。 */
internal data class WatchStatus(val paired: Boolean = false, val installed: Boolean = false, val node: String? = null, val name: String = "")

/** 測試可以換掉（模擬器沒有配對的手錶）。 */
internal var watchStatusSource: suspend (Context) -> WatchStatus = { context ->
    withContext(Dispatchers.IO) {
        runCatching {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            val app = Wearable.getCapabilityClient(context)
                .getCapability(WristAiProtocol.CAPABILITY_WATCH, CapabilityClient.FILTER_REACHABLE).await().nodes
            val n = app.firstOrNull() ?: nodes.firstOrNull()
            WatchStatus(nodes.isNotEmpty(), app.isNotEmpty(), n?.id, n?.displayName.orEmpty())
        }.getOrDefault(WatchStatus())
    }
}

@Composable private fun rememberWatchStatus(): WatchStatus {
    val context = LocalContext.current
    var status by remember { mutableStateOf(WatchStatus()) }
    LaunchedEffect(Unit) { while (true) { status = watchStatusSource(context); delay(5_000) } }
    return status
}

/**
 * 在手錶上開 Play 商店的大D頁（Wear OS 遠端安裝）；手錶 App 跟手機版同一個套件名稱。
 * 只有商店版：測試版的手錶 App 不在商店，開了只會在手錶上跳「找不到項目／無法聯繫」（2026-12-14 Galaxy Watch 實際遇到）→ 回 false。
 */
internal var watchStoreAvailable: () -> Boolean = { BuildConfig.STORE_BUILD }

private fun installOnWatch(context: Context, node: String?): Boolean {
    if (!watchStoreAvailable()) return false
    val intent = Intent(Intent.ACTION_VIEW).addCategory(Intent.CATEGORY_BROWSABLE).setData(Uri.parse("market://details?id=${BuildConfig.APPLICATION_ID}"))
    runCatching { androidx.wear.remote.interactions.RemoteActivityHelper(context).startRemoteActivity(intent, node) }
    return true
}

/* ---------- 手錶版大D／車機版大D 手機頁（藍鵲大D 手錶與車機編程包 index.html 的 data-screen="watch"／"car"） ---------- */

/** 手錶安裝提醒的記錄（原稿第 2 步：稍後＝7 天後再提醒一次、最多 2 次；不要再提醒就停；首次開啟只問一次）。 */
internal object WatchRemind {
    const val PREFS = "v2-watch"
    const val WEEK = 7L * 24 * 3600 * 1000
    fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    /** 建議欄要不要出「你的手錶還沒裝大D」卡。 */
    fun showCard(c: Context, now: Long): Boolean {
        val p = prefs(c)
        return !p.getBoolean("never", false) && !p.getBoolean("greeted", false) && now >= p.getLong("next", 0L)
    }
    /** 稍後提醒：7 天後再一次；已經延過 2 次就不再出現。 */
    fun later(c: Context, now: Long) {
        val p = prefs(c); val n = p.getInt("later", 0) + 1
        p.edit().putInt("later", n).putLong("next", now + WEEK).apply { if (n > 2) putBoolean("never", true) }.apply()
    }
    fun never(c: Context) = prefs(c).edit().putBoolean("never", true).apply()
}
internal object CarSwitches {
    val keys = listOf("speak", "board", "map", "chat", "confirm")
    fun on(c: Context, k: String) = c.getSharedPreferences("v2-car", 0).getBoolean(k, true)
    fun set(c: Context, k: String, v: Boolean) = c.getSharedPreferences("v2-car", 0).edit().putBoolean(k, v).apply()
    fun enabled(c: Context) = c.getSharedPreferences("v2-car", 0).getBoolean("enabled", false)
    fun enable(c: Context, v: Boolean) = c.getSharedPreferences("v2-car", 0).edit().putBoolean("enabled", v).apply()
}

/** 裝好了：手錶輕震一下打招呼（原稿第 4 步），只打一次。 */
private suspend fun greetWatch(context: Context, node: String?) {
    val p = WatchRemind.prefs(context)
    if (node == null || p.getBoolean("greeted", false)) return
    p.edit().putBoolean("greeted", true).apply()
    runCatching { Wearable.getMessageClient(context).sendMessage(node, V2Watch.PATH_HELLO, ByteArray(0)).await() }
}

/**
 * 我的 → 個人卡正下方「我的裝置」：左手錶版、右車機版兩張卡。
 * 狀態字照原稿：手錶「已配對 · 尚未安裝」／「✓ 已安裝」，車機「尚未啟用」／「✓ 已啟用」。
 */
@Composable internal fun MyDevices(go: (String) -> Unit) {
    val watch = rememberWatchStatus()
    val context = LocalContext.current
    val car = remember { CarSwitches.enabled(context) }
    Label("我的裝置", 14.4f, Paper.second, 900)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DeviceCard(R.raw.v2_watch, "手錶版大D", if (watch.installed) "✓ 已安裝" else if (watch.paired) "已配對 · 尚未安裝" else "尚未安裝",
            ready = watch.installed, tag = "device:watch") { go("watch") }
        DeviceCard(R.raw.v2_car, "車機版大D", if (car) "✓ 已啟用" else "尚未啟用", ready = car, tag = "device:car") { go("car") }
    }
}

@Composable private fun RowScope.DeviceCard(icon: Int, title: String, status: String, ready: Boolean, tag: String, open: () -> Unit) {
    val shape = Paper.round(18.dp)
    Column(Modifier.weight(1f).testTag(tag).clip(shape).background(Paper.card, shape)
        .border(if (ready) 1.14.dp else 2.dp, if (ready) Paper.line else Paper.goldFrame, shape)
        .clickable(role = Role.Button, onClick = open).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Bird(icon, 40f)
        Label(title, 15.2f, Paper.navy, 900)
        Label(status, 12.5f, if (ready) Paper.green else Paper.gold, 700, 18f, modifier = Modifier.testTag("$tag:status"))
    }
}

/* 原稿手機頁的元件（.app-title／.card／.tag／.remind-steps／.watch-feats／.cta-full／.suggest-actions／.kv／.switch） */
@Composable private fun PageTitle(icon: Int, title: String, tag: String, tagBg: Color, tagFg: Color, testTag: String) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Bird(icon, 46f)
        Label(title, 21.6f, Paper.navy, 900, 28f, serif = true, modifier = Modifier.weight(1f))
        Box(Modifier.testTag(testTag).semantics(mergeDescendants = true) {}.background(tagBg, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) {
            Label(tag, 12f, tagFg, 900, 19f)
        }
    }
}
@Composable private fun Card(frame: Color? = null, top: Float = 15f, bottom: Float = 15f, content: @Composable ColumnScope.() -> Unit) {
    val shape = Paper.round(18.dp)
    Column(Modifier.fillMaxWidth().shadow(2.dp, shape).background(Paper.card, shape).border(1.5.dp, frame ?: Paper.line, shape)
        .padding(start = 15.dp, end = 15.dp, top = top.dp, bottom = bottom.dp), content = content)
}
@Composable private fun H4(text: String) = Label(text, 16f, Paper.navy, 700, 26.4f, modifier = Modifier.padding(bottom = 6.dp))
@Composable private fun P(text: String, top: Float = 0f, strong: List<String> = emptyList()) =
    Label(text, 14.4f, Paper.muted, 400, 23.8f, modifier = Modifier.padding(top = top.dp), strong = strong)
private data class Step(val whenText: String, val title: String, val text: String, val color: Color? = null)
@Composable private fun Steps(steps: List<Step>, width: Float = 86f) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        steps.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                Label(s.whenText, 13.76f, s.color ?: Paper.gold, 900, 20f, modifier = Modifier.width(width.dp).padding(top = 1.dp))
                Column(Modifier.weight(1f)) {
                    Label(s.title, 16f, Paper.navy, 700, 23.2f)
                    Label(s.text, 14.08f, Paper.muted, 400, 21.8f)
                }
            }
            if (i < steps.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(Paper.line))
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Feats(feats: List<Pair<String, String>>) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        feats.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                row.forEach { (b, t) ->
                    val shape = Paper.round(14.dp)
                    Column(Modifier.weight(1f).fillMaxHeight().background(Paper.ground, shape).border(1.5.dp, Paper.line, shape)
                        .padding(horizontal = 12.dp, vertical = 11.dp)) {
                        Label(b, 15.04f, Paper.navy, 700, 24.8f)
                        Label(t, 13.28f, Paper.muted, 400, 19.9f)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
@Composable private fun Cta(label: String, tag: String, enabled: Boolean = true, click: () -> Unit) {
    val shape = Paper.round(16.dp)
    Box(Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 56.dp).testTag(tag).clip(shape)
        .background(Paper.gold.copy(alpha = if (enabled) 1f else .7f), shape)
        .clickable(enabled = enabled, role = Role.Button, onClick = click).padding(16.dp), contentAlignment = Alignment.Center) {
        Label(label, 16.32f, Color.White, 900, 22f, align = TextAlign.Center)
    }
}
@Composable private fun SuggestActions(items: List<Triple<String, String, Boolean>>, click: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        items.forEach { (label, tag, primary) ->
            val shape = Paper.round(12.dp)
            Box(Modifier.weight(1f).heightIn(min = 46.dp).testTag(tag).clip(shape).background(if (primary) Paper.gold else Paper.ground, shape)
                .border(1.5.dp, if (primary) Paper.gold else Paper.darkLine, shape).clickable(role = Role.Button) { click(tag) }.padding(11.dp),
                contentAlignment = Alignment.Center) { Label(label, 16f, if (primary) Color.White else Paper.second, 900, 22f, align = TextAlign.Center) }
        }
    }
}
@Composable private fun Status(text: String?, tag: String) {
    text ?: return
    Label(text, 14.72f, Paper.green, 900, 23.6f, modifier = Modifier.padding(top = 12.dp).testTag(tag))
}
@Composable private fun Pill(label: String, on: Boolean, click: () -> Unit) {
    Box(Modifier.heightIn(min = 40.dp).clip(CircleShape).background(if (on) Paper.navy else Paper.card, CircleShape)
        .border(1.5.dp, if (on) Paper.navy else Paper.darkLine, CircleShape).clickable(role = Role.Button, onClick = click)
        .padding(horizontal = 11.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
        Label(label, 13.12f, if (on) Color.White else Paper.second, 700, 20f)
    }
}

/** 原稿 .watch-case 小手錶：還沒有大D／大D 來了…／早安，我是大D。 */
@Composable private fun MiniWatch(state: Int, progress: Float) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val strap = Brush.verticalGradient(listOf(Color(0xFF2A9BC4), Color(0xFF17779E)))
        Box(Modifier.size(54.dp, 28.dp).background(strap, RoundedCornerShape(16.dp, 16.dp, 4.dp, 4.dp)))
        Box(Modifier.offset(y = (-4).dp).size(132.dp, 162.dp)) {
            Box(Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = 52.dp).size(6.dp, 30.dp).background(Color(0xFFB8860B), RoundedCornerShape(3.dp)))
            Box(Modifier.fillMaxSize().shadow(12.dp, RoundedCornerShape(42.dp)).background(Color(0xFF141C2D), RoundedCornerShape(42.dp))
                .border(2.dp, Color(0xFF3A4A68), RoundedCornerShape(42.dp)).padding(9.dp)) {
                Column(Modifier.fillMaxSize().clip(RoundedCornerShape(34.dp))
                    .background(Brush.radialGradient(0f to Color(0xFF22304A), .7f to Color(0xFF141C2D), center = androidx.compose.ui.geometry.Offset(57f * 2.75f, 0f), radius = 300f))
                    .padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)) {
                    Label("09:41", 13.12f, Color(0xFFE8D9AE), 900, 20f, spacing = .08f, literal = true)
                    Bird(R.raw.v2_mine, 38f, dim = state == 0)
                    Label(listOf("還沒有大D", "大D 來了…", "早安，我是大D")[state], 13.76f, Color.White, 900, 19.3f, align = TextAlign.Center,
                        modifier = Modifier.testTag("watchFaceStatus"))
                    Label(listOf("安裝後，大D 住進手錶", "正在安裝到手錶", "抬手說一聲就好")[state], 11.52f, Color(0xFFC9D2E4), 400, 16.7f, align = TextAlign.Center)
                    if (state == 1) Box(Modifier.padding(top = 5.dp).fillMaxWidth(.86f).height(7.dp).clip(CircleShape).background(Color(0xFF3A4A68))) {
                        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Color(0xFFB8860B), CircleShape))
                    }
                    if (state == 2) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("🎙 說話記錄", "✓ 回覆").forEach {
                            Box(Modifier.background(Color.White.copy(alpha = .14f), CircleShape).border(1.dp, Color(0x8CE8B33C), CircleShape)
                                .padding(horizontal = 7.dp, vertical = 2.dp)) { Label(it, 10.88f, Color.White, 900, 15f) }
                        }
                    }
                }
            }
        }
        Box(Modifier.offset(y = (-8).dp).size(54.dp, 28.dp).background(strap, RoundedCornerShape(4.dp, 4.dp, 16.dp, 16.dp)))
    }
}

/** 原稿 .wface 小錶面（手錶版畫面長這樣：四張可以實際點）。 */
@Composable private fun RowScope.MiniFace(kicker: String, title: String, sub: String, buttons: List<Pair<String, String>>, tag: String,
                                          done: String?, press: (String) -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Column(Modifier.weight(1f).fillMaxHeight().testTag(tag).clip(shape)
        .background(Brush.radialGradient(0f to Color(0xFF22304A), .75f to Color(0xFF141C2D), center = androidx.compose.ui.geometry.Offset(220f, 0f), radius = 520f))
        .border(2.dp, Color(0xFF3A4A68), shape).padding(horizontal = 12.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Label(kicker, 11.52f, Color(0xFFE8D9AE), 900, 19f, spacing = .08f, align = TextAlign.Center)
        Label(title, 15.36f, Color.White, 700, 21.5f, align = TextAlign.Center)
        Label(sub, 12.48f, Color(0xFFC9D2E4), 400, 18.1f, align = TextAlign.Center)
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {                                   // 原稿 flex-wrap：放不下就換行
            buttons.forEachIndexed { i, (label, result) ->
                val enabled = done == null
                Box(Modifier.heightIn(min = 38.dp).clip(CircleShape).background(if (i == 0) Paper.gold.copy(alpha = if (enabled) 1f else .55f)
                    else Color.White.copy(alpha = if (enabled) .12f else .07f), CircleShape)
                    .border(1.5.dp, if (i == 0) Paper.gold else Color(0xB3E8B33C), CircleShape)
                    .clickable(enabled = enabled, role = Role.Button) { press(result) }.padding(horizontal = 13.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center) { Label(label, 13.6f, Color.White.copy(alpha = if (enabled) 1f else .55f), 900, 19f) }
            }
        }
        Label(done ?: "", 13.12f, Color(0xFF9FD8B4), 900, 19.7f, align = TextAlign.Center)
    }
}

/**
 * 手錶版大D 頁（原稿 data-screen="watch"）：安裝卡（小手錶＋偵測狀態＋安裝到手錶／稍後提醒／不要再提醒）、通知安裝四步走、
 * 手錶上能做什麼、原理、首次開啟大D 先問一次、手錶版畫面長這樣（四張小錶面）、通知分級。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun V2WatchPage() {
    val context = LocalContext.current
    val watch = rememberWatchStatus()
    var platform by remember { mutableStateOf("wear") }                                     // 原稿：兩平台切換第 3 步說明
    var installing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf<String?>(null) }
    var firstStatus by remember { mutableStateOf<String?>(null) }
    val faces = remember { mutableStateMapOf<String, String>() }
    var voice by remember { mutableStateOf<String?>(null) }
    val installed = watch.installed
    LaunchedEffect(installing) { while (installing && progress < .9f) { delay(110); progress = (progress + .07f).coerceAtMost(.9f) } }
    LaunchedEffect(installed) {
        if (installed && installing) {
            installing = false; progress = 1f
            status = "✓ 安裝完成：手錶輕震一下打招呼，建議欄的安裝卡自動消失，「我的」改顯示已安裝。".tr
        }
        if (installed) greetWatch(context, watch.node)
    }
    val stateTag = if (installed) "已安裝" else if (installing) "安裝中" else "尚未安裝"
    PageTitle(R.raw.v2_watch, "手錶版大D", stateTag, V2Look.t.tagBlue, Paper.blue, "watchStateTag")
    Card(Paper.blueFrame) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.Center) {
            Box(Modifier.align(Alignment.CenterVertically)) { MiniWatch(if (installed) 2 else if (installing) 1 else 0, progress) }
            Column(Modifier.weight(1f).widthIn(min = 148.dp).align(Alignment.CenterVertically)) {
                Label(when {
                    installed -> "裝好了，手錶輕震打招呼"
                    watch.paired || installing -> "偵測到你的手錶"
                    else -> "還沒偵測到手錶"
                }, 16f, Paper.navy, 700, 26.4f, modifier = Modifier.padding(bottom = 4.dp).testTag("watchSideTitle"))
                P(when {
                    installed -> "大D 已住進手錶：重要提醒輕震手腕，抬手就能說話記錄、一鍵回覆家人。建議欄那張安裝卡自動消失，不會再提醒。"
                    watch.paired || installing -> "手錶已跟手機配對，但還沒安裝大D。通知不會跳在手錶上，也不會推播吵你——它只進「建議」欄一張卡，你有空再處理。"
                    else -> "已配對、但手錶版未安裝，才需要通知；沒配對手錶的人，完全不會收到。"
                })
                FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("iPhone＋Apple Watch", platform == "apple") { platform = "apple" }
                    Pill("Android＋Wear OS", platform == "wear") { platform = "wear" }
                }
            }
        }
        Cta(when { installed -> "✓ 已安裝到手錶"; installing -> "已帶你去系統商店確認…"; else -> "安裝到手錶" }, "watchInstall",
            enabled = !installing && !installed && watch.paired) {
            if (installOnWatch(context, watch.node)) { installing = true; progress = 0f; status = null }
            else status = "這是測試版：手錶版大D不在 Play 商店，要從電腦安裝到手錶；手錶上已經裝的測試版，這支測試版手機也偵測不到。".tr
        }
        if (!installed) SuggestActions(listOf(Triple("稍後提醒", "watchLater", false), Triple("不要再提醒", "watchNever", false))) {
            if (it == "watchLater") { WatchRemind.later(context, System.currentTimeMillis())
                status = "✓ 好，7 天後在建議欄再提醒你一次（最多 2 次）；不推播、手錶也不會跳窗。想裝時到「我的 › 我的裝置 › 手錶版大D」就好。".tr }
            else { WatchRemind.never(context)
                status = "✓ 知道了，不再提醒手錶安裝；入口留在「我的 › 我的裝置 › 手錶版大D」，想裝隨時自己來。".tr }
        }
        Status(status, "watchStatus")
    }
    Card {
        H4("通知安裝，四步走")
        Steps(listOf(
            Step("第 1 步\n偵測", "手機先確認手錶在不在", "已配對、但手錶版未安裝，才需要通知；沒配對手錶的人，完全不會收到。"),
            Step("第 2 步\n通知", "只進建議欄，不推播、不在手錶跳窗", "建議欄出現一張「你的手錶還沒裝大D」卡片。按稍後，7 天後再提醒一次，最多 2 次；按不要再提醒就停，入口留在「我的」。"),
            if (platform == "apple") Step("第 3 步\n安裝", "點「安裝到手錶」，大D 帶你去 Watch App", "iPhone 會開啟 Watch App 到「我的手錶 › 可用 App」，找到藍鵲大D 按「安裝」；若已開啟自動安裝，大D 會自己裝好、只通知你一聲。安裝一定要你親自確認，App 不能自己把程式塞進手錶。")
            else Step("第 3 步\n安裝", "點「安裝到手錶」，大D 帶你去 Play 商店", "Android 會開啟 Play 商店的藍鵲大D 頁面，在裝置選單改選你的手錶再按「安裝」，或直接在手錶的 Play 商店搜尋藍鵲大D。安裝一定要你親自確認，App 不能自己把程式塞進手錶。"),
            Step("第 4 步\n打招呼", "裝好，手錶輕震一下", "大D 在錶面跟你打招呼，手機建議欄那張卡自動消失，「我的」改顯示已安裝。之後重要提醒才震手腕，一般訊息不震。")))
    }
    Card {
        H4("手錶上能做什麼")
        Feats(listOf("🎙 抬手說話記錄" to "說一句就記飲食／待辦，同步回手機", "⌚ 重要提醒輕震" to "回診、出門、投票截止；一般訊息不震",
            "✓ 一鍵回覆" to "家人邀約、投票，錶面按一下就好", "📞 家人來電" to "看到是誰，點一下用手機接聽翻譯"))
        P("長輩的手錶裝不裝，家人可以在家庭群傳一張安裝引導卡給他，點開就是一步一步的大字說明，不用遠端操作他的手機。", 12f)
    }
    Card {
        H4("原理：手錶版包在手機版裡")
        P("手錶版不是另一個 App：watchOS 版包在 iPhone 版裡、Wear OS 版包在 Android 版裡，同一個商店頁面一起上架、一起更新，使用者不用另外搜尋下載。手機點「安裝到手錶」，跳的是系統安裝畫面——iPhone 去 Watch App「可用 App」按安裝，Android 在 Play 商店改選手錶、由系統遠端推送安裝到手錶；使用者親自確認後，系統把手錶版送進手錶。大D 只負責偵測（手錶已配對？手錶版已安裝？）和引導，不能繞過系統自己安裝，也不能在手錶上跳安裝窗。",
            strong = listOf("watchOS 版包在 iPhone 版裡、Wear OS 版包在 Android 版裡"))
    }
    Card {
        H4("首次開啟，大D 先問一次")
        P("第一次開啟 App、又偵測到已配對手錶還沒裝大D 時，大D 直接問，不用使用者自己找設定：")
        FirstOpenBox(firstStatus, { firstStatus = "✓ 好，跳到上方「安裝到手錶」——手機點一下，系統把手錶版送進手錶。".tr },
            { firstStatus = "✓ 好，先不用。建議欄會留一張卡，7 天後再提醒一次（最多 2 次）；入口一直在「我的 › 我的裝置 › 手錶版大D」。".tr })
        P("只問這一次。按「先不用」就退回建議欄那張卡，7 天後再提醒一次、最多 2 次；沒配對手錶的人完全不會被問。之後想裝，入口一直在「我的 › 我的裝置 › 手錶版大D」。", 12f)
    }
    Card {
        H4("手錶版畫面長這樣")
        P("錶面小元件只秀待處理件數，點進去是建議卡列表；通知都帶按鈕，在錶上按一下就處理完，不用掏手機。下面四張都可以實際點：")
        Row(Modifier.fillMaxWidth().padding(top = 12.dp).background(Paper.navy, CircleShape).padding(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Bird(R.raw.v2_mine, 34f)
            Column(Modifier.weight(1f)) { Label("大D 待處理", 15.2f, Color.White, 700, 22f); Label("錶面小元件 · 點進建議卡", 13.12f, Color(0xFFC9D2E4), 400, 19f) }
            Box(Modifier.heightIn(min = 26.dp).widthIn(min = 26.dp).background(Paper.red, CircleShape).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                Label("${3 - faces.size}", 13.6f, Color.White, 900, 18f, literal = true, modifier = Modifier.testTag("complicationCount"))
            }
        }
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniFace("💡 建議卡", "週日晚餐還差你一個", "家庭群 6 人已確認",
                    listOf("我參加" to "✓ 已確認參加，家庭群收到回覆", "請假" to "✓ 已請假，家庭群收到回覆"), "wface:1", faces["1"]) { faces["1"] = it.tr }
                MiniFace("🗳 投票通知", "老朋友聚餐吃哪家？", "週五 18:00 截止 · 還差你一票",
                    listOf("老地方熱炒" to "✓ 已投「老地方熱炒」，結果公布再通知", "阿婆麵店" to "✓ 已投「阿婆麵店」，結果公布再通知"), "wface:2", faces["2"]) { faces["2"] = it.tr }
            }
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniFace("🎙 語音記錄", "按住說話", "飲食／待辦，說一句就記", listOf("🎙 按住說" to "✓「午餐吃了牛肉麵」已記到飲食，同步回手機"),
                    "wface:3", voice) { voice = it.tr }
                MiniFace("❤️ 平安回報", "今天平安嗎？", "每天早上大D 問一次", listOf("我平安" to "✓ 已回報平安，家庭群 09:41 收到"), "wface:4", faces["4"]) { faces["4"] = it.tr }
            }
        }
        P("處理完一件，小元件的待處理件數就少一件；手機建議欄同步更新，兩邊不會重複提醒同一件事。", 12f)
    }
    Card {
        H4("通知分級：震不震，先分清楚")
        Steps(listOf(
            Step("緊急\n連震", "家人平安異常、家人來電、求助", "連續震動＋錶面全屏顯示，按一下接聽或回報；夜間也照震。", Paper.red),
            Step("重要\n輕震一次", "回診出門、投票截止前、集合時間改了", "輕震一下，通知帶按鈕（確認出席／投票），錶上處理完就結束。", Paper.gold),
            Step("一般\n不震", "建議卡、佈告新貼文、飲食週報", "不震手腕，只進建議欄和小元件待處理件數，有空抬手再看。", Paper.blue),
            Step("夜間\n22:00–08:00", "非緊急全部靜音", "延到早上合併成一則摘要；分級可在「我的 › 通知」逐級調整。", Paper.muted)), width = 96f)
    }
}

/** 原稿 .first-open：大D 圖示＋一句問話＋「裝到手錶／先不用」。手錶頁的說明卡與第一次開啟的詢問共用。 */
@Composable private fun FirstOpenBox(status: String?, yes: () -> Unit, no: () -> Unit) {
    val shape = Paper.round(16.dp)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).background(Paper.ground, shape).border(1.5.dp, Paper.goldFrame, shape).padding(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Bird(R.raw.v2_mine, 46f)
            Column(Modifier.weight(1f)) {
                Label("我看到你有手錶，要把大D 也裝到手錶嗎？", 16f, Paper.navy, 700, 23.2f)
                Label("重要提醒輕震手腕，抬手就能說話記錄、回覆家人，不用掏手機。", 14.4f, Paper.muted, 400, 23.8f, modifier = Modifier.padding(top = 2.dp))
            }
        }
        SuggestActions(listOf(Triple("裝到手錶", "askInstall", true), Triple("先不用", "askLater", false))) { if (it == "askInstall") yes() else no() }
        Status(status, "firstOpenStatus")
    }
}

/** 第一次開啟（有配對的手錶、還沒裝大D）大D 先問一次；只問這一次，「先不用」退回建議欄那張卡。 */
@Composable internal fun WatchInstallAsk(go: (String) -> Unit = {}) {
    val context = LocalContext.current
    val prefs = remember { WatchRemind.prefs(context) }
    var asked by remember { mutableStateOf(prefs.getBoolean("asked", false)) }
    if (asked) return
    val watch = rememberWatchStatus()
    if (!watch.paired || watch.installed) return
    fun done() { prefs.edit().putBoolean("asked", true).apply(); asked = true }
    androidx.compose.ui.window.Dialog(onDismissRequest = { done() }) {
        Box(Modifier.testTag("firstOpen").background(Paper.card, Paper.round(18.dp)).padding(horizontal = 6.dp, vertical = 4.dp)) {
            FirstOpenBox(null, { done(); go("watch") }, { done() })
        }
    }
}

/** 建議欄「你的手錶還沒裝大D」卡（原稿第 2 步）：已配對、手錶版沒裝才出；稍後＝7 天後再一次、最多 2 次。 */
@Composable internal fun WatchSuggestCard(go: (String) -> Unit) {
    val context = LocalContext.current
    val watch = rememberWatchStatus()
    var tick by remember { mutableIntStateOf(0) }
    val show = remember(tick, watch) { watch.paired && !watch.installed && WatchRemind.showCard(context, System.currentTimeMillis()) }
    if (!show) return
    Card(Paper.blueFrame) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Bird(R.raw.v2_watch, 40f)
            Column(Modifier.weight(1f)) {
                Label("你的手錶還沒裝大D", 16f, Paper.navy, 700, 23.2f, modifier = Modifier.testTag("suggestWatch"))
                Label("手錶已跟手機配對，但還沒安裝大D。通知不會跳在手錶上，也不會推播吵你——它只進「建議」欄一張卡，你有空再處理。", 14.4f, Paper.muted, 400, 21f)
            }
        }
        SuggestActions(listOf(Triple("安裝到手錶", "suggestWatch:install", true), Triple("稍後提醒", "suggestWatch:later", false),
            Triple("不要再提醒", "suggestWatch:never", false))) {
            when (it) {
                "suggestWatch:install" -> go("watch")
                "suggestWatch:later" -> WatchRemind.later(context, System.currentTimeMillis())
                else -> WatchRemind.never(context)
            }
            tick++
        }
    }
}

/**
 * 車機版大D 頁（原稿 data-screen="car"）：啟用卡（三步＋啟用車機版大D）、車上能做什麼、五個開關。
 * 原稿的「看車機 GPS 共享畫面」「看車機對話畫面」打開照原稿重畫的車機畫面（V2CarScreens.kt）。
 */
@Composable internal fun V2CarPage(go: (String) -> Unit = {}) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(CarSwitches.enabled(context)) }
    var status by remember { mutableStateOf<String?>(null) }
    PageTitle(R.raw.v2_car, "車機版大D", if (on) "已啟用" else "尚未啟用", V2Look.t.tagGold, V2Look.t.tagGoldText, "carStateTag")
    Card(Paper.goldFrame) {
        H4("上車就出現，不用另外裝")
        P("車機版（CarPlay／Android Auto）跟手錶版一樣包在手機版裡：手機連上車機，大D 圖示就出現在車機桌面。第一次連上，手機會跳一張確認卡，你按啟用就好，之後上車自動在。")
        Steps(listOf(
            Step("第 1 步\n連上車機", "手機連 CarPlay／Android Auto", "大D 偵測到車機，建議欄出現一張「要在車上用大D 嗎」卡片，不在開車時跳窗打擾。"),
            Step("第 2 步\n手機確認", "停好車，在手機按啟用", "或直接在這裡先啟用：我的 › 我的裝置 › 車機版大D，位置就在個人卡正下方。"),
            Step("第 3 步\n開車用說的", "大按鈕＋語音，不看手機", "說話記錄、唸建議、確認出席、平安回報、翻譯通話、GPS 共享地圖、對話訊息，只做這七件事。")))
        Cta(if (on) "✓ 車機版大D 已啟用" else "啟用車機版大D", "carEnable") {
            on = !on; CarSwitches.enable(context, on)
            status = (if (on) "✓ 啟用完成：下次連上車機，大D 圖示會出現在車機桌面；「我的 › 我的裝置」車機卡同步改已啟用。"
                      else "已回到尚未啟用；連上車機時建議欄會出現一張卡，入口一直在「我的 › 我的裝置 › 車機版大D」。").tr
        }
        Status(status, "carEnableStatus")
    }
    Card {
        H4("車上能做什麼")
        Feats(listOf("🎙 說話記錄" to "「提醒我週六帶媽媽回診」說完進記錄、同步家庭群", "🔊 唸建議給我聽" to "等你確認的事一條一條唸，你回「好」就處理",
            "❤️ 平安回報" to "出發／到了按一下，家人同時知道", "📞 翻譯通話" to "國語／台語／客語即時翻譯，專心開車",
            "📍 GPS 共享地圖" to "對話開共享，車機看大家位置、集合點與抵達時間", "🧭 導航到集合點" to "一按開始，大D 只唸轉彎、不唸訊息",
            "💬 對話訊息" to "大字秀誰說的、重點一句，大D 唸訊息；語音回覆確認才送出，或快速回覆「好／快到了／開車中晚點回」",
            "📞 通話／視訊接聽" to "說「接聽」或按大按鈕；行駛中視訊只通話不顯示畫面，停車才開鏡頭"))
        P("與手機對話連動：你在對話（家庭群、登山群或一對一）開啟位置共享、選好對象與時限，上車後車機自動切到大螢幕地圖；車機按「停止共享」，手機對話同步結束。開車時不能改共享對象、不能打字，語音回報「我快到了」會送回群組對話。",
            11f, strong = listOf("與手機對話連動："))
        P("對話在車機上怎麼顯示：最近訊息大字只秀重點一句，行駛中不顯示長文、不打字；停車後才展開完整對話。CarPlay／Android Auto 訊息類 App 必須用系統範本與語音（唸訊息、聽寫回覆、清單受限），所以車機對話是「最近 3 則重點＋語音」，不是完整聊天室。",
            11f, strong = listOf("對話在車機上怎麼顯示："))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {      // 原稿兩個 inline 連結
            listOf("看車機 GPS 共享畫面 ↓" to "carscreen/gps", "看車機對話畫面 ↓" to "carscreen/chat").forEach { (text, to) ->
                Box(Modifier.padding(top = 12.dp).heightIn(min = 46.dp).clip(CircleShape).border(2.dp, Paper.navy, CircleShape)
                    .clickable(role = Role.Button) { go(to) }.testTag(to).padding(horizontal = 18.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center) { Label(text, 14.08f, Paper.navy, 900, 20f) }
            }
        }
    }
    Card(top = 6f, bottom = 6f) {
        listOf("speak" to ("只唸重要的" to "平安、集合、回診才開口"), "board" to ("一般佈告等停車再看" to "行進中不顯示長文字、不跳一般通知"),
            "map" to ("對話 GPS 共享切車機地圖" to "對話開啟位置共享，上車自動顯示大螢幕地圖"),
            "chat" to ("車機對話只秀重點" to "大字重點一句＋唸訊息，行駛中不顯示長文、不打字，停車才展開完整對話"),
            "confirm" to ("語音回覆先確認再送出" to "說完大D 唸回給你聽，你說「送出」才送進對話")).forEachIndexed { i, (key, text) ->
            var v by remember { mutableStateOf(CarSwitches.on(context, key)) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) { Label(text.first, 14.88f, Paper.navy, 700, 24.5f); Label(text.second, 12.8f, Paper.muted, 500, 18.6f) }
                Box(Modifier.size(50.dp, 30.dp).testTag("car:$key").clip(CircleShape).background(if (v) Paper.green else Paper.darkLine, CircleShape)
                    .clickable(role = Role.Switch) { v = !v; CarSwitches.set(context, key, v) }.padding(3.dp),
                    contentAlignment = if (v) Alignment.CenterEnd else Alignment.CenterStart) { Box(Modifier.size(24.dp).background(Color.White, CircleShape)) }
            }
            if (i < 4) Box(Modifier.fillMaxWidth().height(1.dp).background(Paper.line))
        }
    }
}
