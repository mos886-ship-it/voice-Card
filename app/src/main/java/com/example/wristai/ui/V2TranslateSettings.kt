package com.example.wristai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.HostTaigi
import com.example.wristai.R
import com.example.wristai.Settings
import com.example.wristai.TranslateFixes
import com.example.wristai.TranslateLangs
import com.example.wristai.TranslationStore

/**
 * 翻譯設定（補齊 8 頁 data-screen="translatesettings"）：一次設好。語言＝新版翻譯頁的「我說的／對方說的」（prefs v2-translate）；
 * 線上辨識、朗讀、語速、字幕大小、原文、存翻譯記錄都是舊翻譯設定的同一個值；常用詞彙＝舊的「翻譯更正」。
 * 客語需大D的主機。對方語言偵測需要 Android 14 支援。
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable internal fun TranslateSettingsPage(back: () -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("v2-translate", android.content.Context.MODE_PRIVATE) }
    var callAuto by remember { mutableStateOf(prefs.getBoolean("callAuto", true)) }
    var callBoth by remember { mutableStateOf(prefs.getBoolean("callBoth", false)) }
    var callSplit by remember { mutableStateOf(prefs.getBoolean("callSplit", false)) }
    var detect by remember { mutableStateOf(prefs.getBoolean("detect", false)) }
    val meLangs = remember { mutableStateListOf<String>().apply { addAll(myLangsOf(prefs)) } }   // 2026-12-20 Dylan：我說的語言要能多種
    var me by remember { mutableStateOf(meLangs.first()) }
    var them by remember { mutableStateOf(prefs.getString("them", null) ?: HostTaigi.TAG_NAN) }
    var online by remember { mutableStateOf(Settings.allowOnlineRecognition(context)) }
    var speak by remember { mutableStateOf(Settings.autoSpeak(context)) }
    var rate by remember { mutableFloatStateOf(Settings.speakRate(context)) }
    var size by remember { mutableIntStateOf(Settings.captionSize(context).coerceIn(0, 3)) }
    var original by remember { mutableStateOf(Settings.showOriginal(context)) }
    var save by remember { mutableStateOf(Settings.saveTranslations(context)) }
    var adding by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf("") }
    var right by remember { mutableStateOf("") }
    var fixes by remember { mutableStateOf(TranslateFixes.all(context)) }
    val sessions by TranslationStore.sessions.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    fun store() { prefs.edit().putString("me", meLangs.first()).putString("meList", meLangs.joinToString(",")).putString("them", them).apply() }
    fun name(t: String) = when { t == "zh-TW" -> "國語".tr; t == "hak" -> "客語".tr; else -> TranslateLangs.shortName(t) }

    Column(Modifier.fillMaxSize().testTag("translatesettingsBody").verticalScroll(rememberScrollState())
        .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp)) {
        DailyTitle("‹ " + "語言包".tr, R.raw.v2_translate, "翻譯設定".tr, "一次設好".tr, Daily.doneBg, Daily.green, back)
        DCard(frame = tint(Color(0xFFC6DCD0)), tag = "ts:langs") {
            DH4("我的語言".tr)
            DP("大D 先聽懂你說的，再譯給對方；對方說的，譯回你的語言顯示與朗讀。".tr)
            Kv("我說的語言".tr, meLangs.joinToString("、") { name(it) } + " · " + "可多選".tr, "ts:meValue", top = 6f)
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // 2026-12-20 Dylan「加」「韓也放」：我說的語言多選 pill 加日語、越南語、韓語
                listOf("zh-TW" to "國語", HostTaigi.TAG_NAN to "台語", "hak" to "客語", "ja-JP" to "日語", "vi-VN" to "越南語", "ko-KR" to "韓語").forEach { (t, n) ->
                    DPill(n.tr, meLangs.contains(t), "ts:me:$n", minWidth = 60f) {
                        val next = if (meLangs.contains(t)) meLangs - t else meLangs + t
                        if (next.isEmpty()) { note = "至少留一種我說的語言。".tr; return@DPill }
                        meLangs.clear(); meLangs.addAll(next); me = meLangs.first()
                        store(); note = if (meLangs.any { HostTaigi.isHostLang(it) }) "台語和客語由大D的主機處理，譯文僅供參考。".tr else null
                    }
                }
            }
            Kv("預設對方語言".tr, name(them), "ts:themValue", top = 6f)
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(HostTaigi.TAG_NAN to "台語", "hak" to "客語", "en-US" to "英語", "ja-JP" to "日語", "vi-VN" to "越南語", "ko-KR" to "韓語").forEach { (t, n) ->
                    DPill(n.tr, them == t, "ts:them:$n", minWidth = 60f) {
                        them = t; store(); note = if (HostTaigi.isHostLang(t)) "台語和客語由大D的主機處理，譯文僅供參考。".tr else null
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            DSwitchRow("自動偵測對方語言".tr, "對方開口，大D 自己判斷是哪種語言".tr, detect, "ts:detect") {
                if (android.os.Build.VERSION.SDK_INT < 34 || HostTaigi.isHostLang(them)) {
                    note = "自動偵測需 Android 14 和支援切換語言的手機辨識器，台語仍由大D的主機辨識。".tr
                } else {
                    detect = !detect
                    prefs.edit().putBoolean("detect", detect).apply()
                }
            }
            DRule(true)
            DSwitchRow("沒下載語言包先連網譯".tr, "沒有離線語音就用線上辨識（聲音會傳出）".tr, online, "ts:online") {
                online = !online; Settings.setAllowOnlineRecognition(context, online)
            }
            DRule(true)
            DSwitchRow("離線優先".tr, "有下載的語言先用離線包，更快、不吃流量".tr, true, "ts:offline", pending = true) { note = "離線優先一直開著，不能關。".tr }
        }
        Spacer(Modifier.height(12.dp))
        DCard(tag = "ts:speech") {
            DH4("朗讀與字幕".tr)
            DSwitchRow("自動朗讀譯文".tr, "面對面翻譯時唸給對方聽".tr, speak, "ts:speak") { speak = !speak; Settings.setAutoSpeak(context, speak) }
            DRule(true)
            val rates = listOf(0.75f to "慢一點", 1.0f to "正常", 1.25f to "快一點")
            Kv("朗讀語速".tr, (rates.firstOrNull { it.first == rate }?.second ?: "正常").tr, "ts:rateValue")
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rates.forEach { (v, n) -> DPill(n.tr, rate == v, "ts:rate:$n", minWidth = 60f) { rate = v; Settings.setSpeakRate(context, v) } }
            }
            val sizes = listOf(1 to "標準", 2 to "大字", 3 to "特大")
            Kv("字幕大小".tr, if (size == 0) "小".tr else sizes.first { it.first == size }.second.tr, "ts:sizeValue", top = 6f)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                sizes.forEach { (v, n) -> DPill(n.tr, size == v, "ts:size:$n", minWidth = 60f) { size = v; Settings.setCaptionSize(context, v) } }
            }
            Spacer(Modifier.height(6.dp))
            DSwitchRow("同時顯示原文".tr, "譯文旁附對方原話，方便對照".tr, original, "ts:original") { original = !original; Settings.setShowOriginal(context, original) }
        }
        Spacer(Modifier.height(12.dp))
        DCard(tag = "ts:call") {
            DH4("通話與視訊翻譯".tr)
            DSwitchRow("接聽自動開啟翻譯".tr, "依聯絡人的語言自動切換，不用每次設定".tr, callAuto, "ts:callAuto") {
                callAuto = !callAuto
                prefs.edit().putBoolean("callAuto", callAuto).apply()
            }
            DRule(true)
            DSwitchRow("雙向翻譯".tr, "你說的譯給對方、對方說的譯給你".tr, callBoth, "ts:callBoth") {
                callBoth = !callBoth
                prefs.edit().putBoolean("callBoth", callBoth).apply()
            }
            DRule(true)
            DSwitchRow("視訊左右分屏字幕".tr, "兩邊各顯示自己的語言".tr, callSplit, "ts:callSplit") {
                callSplit = !callSplit
                prefs.edit().putBoolean("callSplit", callSplit).apply()
            }
        }
        Spacer(Modifier.height(12.dp))
        DCard(tag = "ts:words") {
            DH4("常用詞彙與記錄".tr)
            DP("內建聊天火星文詞庫：{0}（台灣華語例：ㄅ好意思 → 不好意思、3Q → 謝謝、88 → 掰掰；越南語例：mik → mình、đc → được、ko → không）；台語短句詞表在聊天室直接用。只展開後送翻譯，聊天原文照舊。".trf(com.example.voiceai.talkcore.ChatSlang.libraries.joinToString("、") { "{0} {1} 條".trf(it.first, it.second) }), Modifier.padding(top = 4.dp).testTag("ts:slang"))
            DP("家人名字、地名、藥名先教大D，翻譯才不會譯錯。".tr)
            Column(Modifier.padding(top = 4.dp)) {
                if (fixes.isEmpty()) DP("還沒有常用詞彙。".tr, Modifier.padding(vertical = 8.dp).testTag("ts:noWords"))
                fixes.forEachIndexed { i, f ->
                    Row(Modifier.fillMaxWidth().testTag("ts:word:$i").padding(horizontal = 2.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Label(f.right, 16f, Daily.navy, 700, 22.4f)
                            Label("「{0}」改成「{1}」".trf(f.wrong, f.right), 13.6f, Daily.muted, 400, 19.72f)
                        }
                        Box(Modifier.background(Daily.doneBg, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) { Label(TranslateLangs.shortName(f.lang, true), 13.6f, Daily.green, 900, 19.8f) }
                        Label("  ✕", 16f, Daily.dangerInk, 900, 22f, modifier = Modifier.testTag("ts:wordDel:$i").clickable(role = Role.Button) {
                            TranslateFixes.remove(context, f); fixes = TranslateFixes.all(context)
                        })
                    }
                    DRule(i < fixes.lastIndex)
                }
            }
            SmallWide("＋ " + "新增常用詞彙".tr, "ts:addWord", dim = false) { adding = !adding }
            if(adding){
                DSearch(wrong,"原文".tr,"ts:wrong"){wrong=it}
                DSearch(right,"更正".tr,"ts:right"){right=it}
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    DPill("取消".tr,tag="ts:cancel"){wrong="";right="";adding=false}
                    DPill("儲存".tr+" · "+name(me),tag="ts:commit"){
                        if(wrong.isNotBlank() && right.isNotBlank() && wrong.trim()!=right.trim()){
                            TranslateFixes.add(context,TranslateLangs.mlkitOf(me) ?: me,wrong,right)
                            fixes=TranslateFixes.all(context)
                            wrong="";right="";adding=false
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            DSwitchRow("保存翻譯記錄".tr, "進「記錄」時間軸，隨時回看；關掉就不留".tr, save, "ts:save") { save = !save; Settings.setSaveTranslations(context, save) }
            DRule(true)
            if (!confirmClear) SmallWide("清除全部翻譯記錄".tr + if (sessions.isNotEmpty()) "（{0}）".trf(sessions.size) else "", "ts:clear", dim = sessions.isEmpty()) {
                if (sessions.isEmpty()) note = "沒有翻譯記錄。".tr else confirmClear = true
            } else Column(Modifier.padding(top = 12.dp).testTag("ts:clearConfirm")) {
                Label("要刪掉 {0} 筆翻譯記錄嗎？刪了不能復原。".trf(sessions.size), 14.4f, Daily.dangerInk, 900, 22f)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { SmallWide("取消".tr, "ts:clearNo") { confirmClear = false } }
                    Box(Modifier.weight(1f)) { SmallWide("刪除".tr, "ts:clearYes", danger = true) {
                        sessions.toList().forEach { TranslationStore.delete(context, it.id) }
                        confirmClear = false; note = "已清除翻譯記錄。".tr
                    } }
                }
            }
            DStatus(note, "ts:note")
        }
        DCta("去管理語言包下載 ›".tr, "ts:packs", Daily.card, Daily.line2) { open("languages") }
        DCta("設定好，開始即時翻譯".tr, "ts:start") { open("translate") }
    }
}

/** 原稿 .kv：左灰字、右粗字、下細線。 */
@Composable private fun Kv(label: String, value: String, tag: String, top: Float = 0f) {
    Column(Modifier.padding(top = top.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 9.dp)) {
            Label(label, 14.88f, Daily.muted, 400, 24.55f, modifier = Modifier.weight(1f))
            Label(value, 14.88f, Daily.navy, 700, 24.55f, modifier = Modifier.testTag(tag))
        }
        DRule(true)
    }
}

/** 原稿 .assist-more：整列、圓角 12、細框。 */
@Composable private fun SmallWide(label: String, tag: String, dim: Boolean = false, danger: Boolean = false, click: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 44.dp).testTag(tag).alpha(if (dim) .45f else 1f)
        .clip(shape).background(Daily.card, shape).border(Daily.hair, if (danger) Daily.dangerLine else Daily.line2, shape)
        .clickable(role = Role.Button, onClick = click).padding(10.dp), contentAlignment = Alignment.Center) {
        Label(label, 13.33f, if (danger) Daily.dangerInk else Daily.navy2, 900, 18f)
    }
}
