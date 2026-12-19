package com.example.wristai.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.HostTaigi
import com.example.wristai.LiveCaptions
import com.example.wristai.R
import com.example.wristai.Settings
import com.example.wristai.Speaker
import com.example.wristai.TranslateLangs
import com.example.wristai.TranslateScene
import kotlinx.coroutines.launch

/**
 * 翻譯（補齊 8 頁 data-screen="translate"，扇形選單「翻譯」）：面對面輪流說。
 * 「我說的」「對方說的」兩個語言（點了用舊的語言清單換、⇄ 對調、三個常用組合），「🎙 對方說」「🎙 我說」
 * 用同一個即時翻譯引擎（LiveCaptions：手機辨識＋裝置端翻譯；台語由大D的主機辨識），對話泡泡分左右。
 * 打字翻譯用裝置端翻譯（TranslateScene.translate）。自動朗讀＝舊的「朗讀」設定。
 * 台語、客語使用者確認後走已配對的大D的主機。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun TranslatePage(back: () -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("v2-translate", android.content.Context.MODE_PRIVATE) }
    val s by LiveCaptions.state.collectAsState()
    var callAuto by remember { mutableStateOf(prefs.getBoolean("callAuto", true)) }
    val myLangs = remember { mutableStateListOf<String>().apply { addAll(myLangsOf(prefs)) } }   // 2026-12-20 Dylan：我說的語言可多種
    var me by rememberSaveable { mutableStateOf(myLangs.first()) }
    var them by rememberSaveable { mutableStateOf(prefs.getString("them", null) ?: HostTaigi.TAG_NAN) }
    var role by rememberSaveable { mutableStateOf<String?>(null) }        // 這次是誰在說："me"／"them"
    val history = remember { mutableStateListOf<Bubble>() }
    var picking by remember { mutableStateOf<Boolean?>(null) }           // true＝我說的、false＝對方說的
    var note by remember { mutableStateOf<String?>(null) }
    var typed by rememberSaveable { mutableStateOf("") }
    var speak by remember { mutableStateOf(Settings.autoSpeak(context)) }
    fun save() { prefs.edit().putString("me", me).putString("meList", myLangs.joinToString(",")).putString("them", them).apply() }
    fun snapshot() {
        val who = role ?: return
        s.lines.filter { !it.partial && it.original.isNotBlank() }.forEach { l ->
            if (history.none { it.id == l.id && it.who == who }) history += Bubble(l.id, who, l.original, l.translated)
        }
    }
    val view = LocalView.current
    DisposableEffect(s.running) { view.keepScreenOn = s.running; onDispose { view.keepScreenOn = false } }
    DisposableEffect(Unit) { onDispose { if (role != null && LiveCaptions.state.value.running) { LiveCaptions.stop(); Speaker.stop() } } }

    var pendingMic by remember { mutableStateOf<String?>(null) }
    var request by remember { mutableStateOf<String?>(null) }
    val viaHost = HostTaigi.isHostLang(me) || HostTaigi.isHostLang(them)
    fun start(who: String) {
        snapshot()
        val src = if (who == "me") me else them
        val dst = TranslateLangs.mlkitOf(if (who == "me") them else me) ?: "zh"
        val output = if (who == "me") them else me
        role = who; note = null
        LiveCaptions.start(context, src, dst, fromRecording = false,
            detectLanguage = who == "them" && prefs.getBoolean("detect", false),
            dialectTarget = output.takeIf { viaHost })
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val who = pendingMic; pendingMic = null
        if (ok && who != null) start(who) else if (!ok) note = "請允許麥克風權限".tr
    }
    fun mic(who: String, confirmed: Boolean = false) {
        if (s.running && role == who) { LiveCaptions.stop(); Speaker.stop(); snapshot(); role = null; return }
        if (viaHost && !confirmed) { request = who; return }
        if (viaHost && !com.example.wristai.ai.LocalHost.active(context)) {
            note = "連不到大D的主機".tr
            return
        }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start(who)
        else { pendingMic = who; micPerm.launch(Manifest.permission.RECORD_AUDIO) }
    }
    fun changed() { request = null; note = null; save(); if (s.running) { LiveCaptions.stop(); Speaker.stop(); snapshot(); role = null } }

    Column(Modifier.fillMaxSize().testTag("translateBody").verticalScroll(rememberScrollState())
        .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp)) {
        DailyTitle("‹ " + "返回".tr, R.raw.v2_translate, "即時翻譯".tr, "面對面・通話".tr, Daily.doneBg, Daily.green, back)
        DCard(frame = tint(Color(0xFFC6DCD0)), tag = "tr:langs") {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                LangBox(langName(me), if (myLangs.size > 1) "我說的 · {0} 種".trf(myLangs.size) else "我說的".tr, "tr:me", Modifier.weight(1f)) { picking = true }
                Box(Modifier.size(44.dp).testTag("tr:swap").clip(CircleShape).background(Daily.doneBg, CircleShape)
                    .border(Daily.hair, tint(Color(0xFFC6DCD0)), CircleShape).clickable(role = Role.Button) {
                        val m = me; me = them; them = m; myLangs.clear(); myLangs.add(me); changed()
                    }, contentAlignment = Alignment.Center) { Label("⇄", 17.6f, Daily.doneInk, 900, 22f) }
                LangBox(langName(them), "對方說的".tr, "tr:them", Modifier.weight(1f)) { picking = false }
            }
            if (myLangs.size > 1) {
                // 我說的多種語言：點哪個就用哪個說（主語言＝第一個）
                Label("我說的語言（點哪個就用哪個說）".tr, 12.8f, Daily.muted, 600, 19f, modifier = Modifier.padding(top = 10.dp).testTag("tr:myLangs"))
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    myLangs.forEach { t -> DPill(langName(t), me == t, "tr:my:$t", minWidth = 60f) { me = t; changed() } }
                }
            }
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(HostTaigi.TAG_NAN to "台語", "hak" to "客語", "en-US" to "英語").forEach { (tag, name) ->
                    val on = me == "zh-TW" && TranslateLangs.mlkitOf(them) == TranslateLangs.mlkitOf(tag) && (!HostTaigi.isHostLang(tag) || tag == them)
                    DPill("★ " + "國語".tr + " ↔ " + name.tr, on, "tr:pair:$name") {
                        me = "zh-TW"; them = tag; changed()
                    }
                }
            }
            Label(packLine(me, them), 14.72f, Daily.green, 900, 23.55f, modifier = Modifier.padding(top = 12.dp).testTag("tr:pack"))
            DExportRow(listOf(Triple("⚙ " + "翻譯設定".tr, "朗讀、字幕、通話翻譯".tr, false), Triple("🌐 " + "語言包".tr, "下載離線包、常用置頂".tr, false)),
                listOf("tr:settings", "tr:packs")) { open("translatesettings") }
        }
        // ---------- 對話：之前說的＋現在這句 ----------
        val live = role?.let { who -> s.lines.filter { it.original.isNotBlank() }.map { Bubble(it.id, who, it.original, it.translated, it.partial) } }.orEmpty()
        val all = history.filter { h -> live.none { it.id == h.id && it.who == h.who } } + live
        Column(Modifier.testTag("tr:bubbles")) {
            if (all.isEmpty()) DP("按下面「對方說」或「我說」開始，各說各的母語，譯文會出現在這裡。".tr, Modifier.padding(top = 12.dp, start = 4.dp).testTag("tr:empty"))
            all.forEach { b -> BubbleView(b, if (b.who == "me") langName(me) else langName(them), if (b.who == "me") langName(them) else langName(me)) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MicBox(if (s.running && role == "them") "■ " + "停止".tr else "🎙 " + "對方說".tr, "把手機遞過去，或開擴音".tr, "tr:micThem",
                Daily.doneBg, tint(Color(0xFFC6DCD0)), Daily.doneInk, Modifier.weight(1f)) { mic("them") }
            MicBox(if (s.running && role == "me") "■ " + "停止".tr else "🎙 " + "我說".tr, "說完自動譯給對方聽".tr, "tr:micMe",
                Daily.azureSoft, Daily.azureLine, Daily.navy, Modifier.weight(1f)) { mic("me") }
        }
        request?.let { who ->
            DP("確認後，這次翻譯的語音或文字會送到大D的主機。".tr, Modifier.testTag("tr:disclosure"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DPill("取消".tr, tag = "tr:cancelHost") { request = null }
                DPill("確認".tr, tag = "tr:confirmHost") { request = null; mic(who, true) }
            }
        }
        Label(note ?: s.error ?: s.status ?: if (s.running) "聽你說…說完會自動翻譯。".tr else "各說各的母語就好，譯文同時顯示、朗讀。".tr,
            14.72f, if (note != null || s.error != null) Daily.dangerInk else Daily.green, 900, 23.55f,
            modifier = Modifier.padding(top = 12.dp).testTag("tr:status"))
        Spacer(Modifier.height(14.dp))
        DCard(tag = "tr:typeCard") {
            DH4("打字也可以".tr)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                var busy by remember { mutableStateOf(false) }
                var confirmText by remember(me, them, typed) { mutableStateOf(false) }
                fun go() {
                    val text = typed.trim(); if (text.isEmpty() || busy) return
                    val from = TranslateLangs.mlkitOf(me) ?: "zh"; val to = TranslateLangs.mlkitOf(them) ?: "en"
                    if (viaHost && !confirmText) { confirmText = true; return }
                    confirmText = false
                    val source = me
                    val destination = them
                    busy = true
                    scope.launch {
                        val out = if (viaHost) com.example.wristai.ai.LocalHost.translateDialect(context, text, source, destination)
                            else TranslateScene.translate(context, text, from, to)
                        busy = false
                        if (source != me || destination != them) return@launch
                        if (out == null) note = if (viaHost) "暫無譯文".tr else "翻譯失敗：第一次要先下載語言包。".tr
                        else {
                            history += Bubble(System.nanoTime(), "me", text, out); typed = ""; note = null
                            if (speak && !HostTaigi.isHostLang(destination)) Speaker.speak(context, out, to)
                        }
                    }
                }
                if (confirmText) {
                    Column(Modifier.weight(1f)) {
                        DP("確認後，這次翻譯的語音或文字會送到大D的主機。".tr)
                        DP(typed)
                        DPill("取消".tr, tag = "tr:cancelText") { confirmText = false }
                    }
                } else Box(Modifier.weight(1f).heightIn(min = 50.dp).clip(CircleShape).background(Daily.card, CircleShape)
                    .border(Daily.hair, Daily.line2, CircleShape).padding(horizontal = 18.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (typed.isEmpty()) Label("輸入要翻譯的話…".tr, 15.2f, Daily.muted, 400, 25f)
                    BasicTextField(typed, { typed = it }, Modifier.fillMaxWidth().testTag("tr:input"), singleLine = true,
                        textStyle = TextStyle(fontSize = 15.2.sp, color = Daily.navy),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { go() }))
                }
                Box(Modifier.heightIn(min = 52.dp).testTag("tr:go").alpha(if (busy) .45f else 1f).clip(CircleShape).background(Daily.doneBg, CircleShape)
                    .border(Daily.hair, Daily.doneLine, CircleShape).clickable(role = Role.Button) { go() }.padding(horizontal = 16.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center) { Label(if (confirmText) "確認".tr else "翻譯".tr, 14.08f, Daily.doneInk, 900, 20f) }
            }
            Spacer(Modifier.height(8.dp))
            DSwitchRow("自動朗讀譯文".tr, "對方不用看螢幕也聽得到".tr, speak, "tr:speak") {
                speak = !speak; Settings.setAutoSpeak(context, speak); if (!speak) Speaker.stop()
            }
            DRule(true)
            DSwitchRow("通話時自動開啟翻譯".tr, "聊天、通話、視訊都顯示你的語言".tr, callAuto, "tr:call") {
                callAuto = !callAuto
                prefs.edit().putBoolean("callAuto", callAuto).apply()
            }
        }
        Label("跨語言不只國台客：越南、印尼、泰語等語言包下載後，移工朋友與家人各說母語也能聊。".tr,
            14.08f, Daily.muted, 400, 23.23f, modifier = Modifier.padding(top = 12.dp))
        Label(if (HostTaigi.isHostLang(me) || HostTaigi.isHostLang(them)) "台語和客語由大D的主機處理，譯文僅供參考。".tr else "手機內建辨識＋裝置端翻譯，僅供參考。".tr,
            12.8f, Daily.muted, 400, 20f, modifier = Modifier.padding(top = 4.dp))
    }
    picking?.let { mine ->
        TranslateLangSheet(source = true, current = if (mine) me else them, onDismiss = { picking = null }, hostLangs = true) { code ->
            picking = null
            if (mine) { me = code; myLangs.clear(); myLangs.add(code) } else them = code
            Settings.addRecentTranslateLang(context, code)
            changed()
        }
    }
}

private data class Bubble(val id: Long, val who: String, val original: String, val translated: String?, val partial: Boolean = false)

/** 我說的語言（可多種）：prefs `meList`（逗號）為主；舊的單一 `me` 當第一種。 */
internal fun myLangsOf(p: android.content.SharedPreferences): List<String> {
    val l = p.getString("meList", null)?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
    return if (l.isNotEmpty()) l else listOf(p.getString("me", null)?.takeIf { it.isNotBlank() } ?: "zh-TW")
}

/** 國語（zh-TW）、台語、其他用語言名稱。 */
private fun langName(tag: String): String = when {
    tag == "zh-TW" -> "國語".tr
    tag == "hak" -> "客語".tr
    else -> TranslateLangs.shortName(tag)
}

/** 原稿「國語、台語語言包已下載，沒網路也能譯。」：照真的狀態說。 */
@Composable private fun packLine(me: String, them: String): String {
    val support by TranslateLangs.support.collectAsState()
    val models by com.example.wristai.TranslateModels.downloaded.collectAsState()
    if (HostTaigi.isHostLang(me) || HostTaigi.isHostLang(them)) return "台語和客語由大D的主機處理，譯文僅供參考。".tr
    val ok = listOf(me, them).all { t -> support.status(t) == TranslateLangs.Status.OFFLINE && (TranslateLangs.mlkitOf(t)?.let { models?.contains(it) } ?: false) }
    return if (ok) "{0}、{1}語言包已下載，沒網路也能譯。".trf(langName(me), langName(them))
    else "{0}、{1}有的語言包還沒下載，第一次翻譯要連網下載。".trf(langName(me), langName(them))
}

@Composable private fun LangBox(name: String, sub: String, tag: String, modifier: Modifier, click: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.heightIn(min = 64.dp).testTag(tag).clip(shape).background(Daily.ground, shape).border(Daily.hair, Daily.line2, shape)
        .clickable(role = Role.Button, onClick = click).padding(horizontal = 8.dp, vertical = 11.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Label(name, 16f, Daily.navy, 900, 20f)
        Label(sub, 12.16f, Daily.muted, 500, 17f)
    }
}

@Composable private fun MicBox(label: String, sub: String, tag: String, bg: Color, line: Color, ink: Color, modifier: Modifier, dim: Boolean = false, click: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.heightIn(min = 73.dp).testTag(tag).alpha(if (dim) .45f else 1f).clip(shape).background(bg, shape).border(Daily.hair, line, shape)
        .clickable(role = Role.Button, onClick = click).padding(horizontal = 8.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Label(label, 16f, ink, 900, 22f)
        Label(sub, 12.48f, Daily.muted, 500, 18f)
    }
}

/** 原稿 .tr-bubble：對方靠左（卡片底），我靠右（淺藍底）；名字、原文、譯文（綠）。 */
@Composable private fun BubbleView(b: Bubble, lang: String, to: String) {
    val mine = b.who == "me"
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, start = if (mine) 34.dp else 0.dp, end = if (mine) 0.dp else 34.dp)
        .testTag("tr:bubble:${b.who}").background(if (mine) Daily.azureSoft else Daily.card, shape)
        .border(Daily.hair, if (mine) tint(Color(0xFFD7E3E7)) else Daily.line, shape).padding(horizontal = 13.dp, vertical = 11.dp)) {
        Label((if (mine) "你".tr else "對方".tr) + " · " + lang, 12.48f, Daily.muted, 900, 20.59f, modifier = Modifier.padding(bottom = 2.dp))
        Label(b.original, 16.32f, Daily.navy, 400, 25.3f)
        Label(to + "：" + (b.translated ?: "…"), 16f, Daily.doneInk, 700, 24.8f, modifier = Modifier.padding(top = 3.dp).alpha(if (b.partial) .6f else 1f))
    }
}
