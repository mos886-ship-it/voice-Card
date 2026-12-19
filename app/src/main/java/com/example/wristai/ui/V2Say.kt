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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.RecDetail
import com.example.wristai.FoodLog
import com.example.wristai.DylanMood
import com.example.wristai.MeetingStatus
import com.example.wristai.MeetingStore
import com.example.wristai.SpeechLang
import com.example.voiceai.talkcore.SpokenNote
import com.example.wristai.PhoneRecorder
import com.example.wristai.PhoneRecordingService
import com.example.wristai.R
import com.example.wristai.TranslationReport

/**
 * 說（補齊 8 頁 data-screen="say"，扇形選單「說」）：按大麥克風說一段（手機錄音，跟錄音頁同一個錄音機），再按一下結束，
 * 大D 整理成重點與待辦（同錄音報告），「大D 聽懂了」卡列出真的整理結果。
 * 自動偵測由目前選用的辨識引擎提供（原稿的「晚餐牛肉麵 860 大卡、血壓」是示意，不畫）。
 */
@Composable internal fun SayPage(back: () -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    val active by PhoneRecorder.active.collectAsState()
    val error by PhoneRecorder.error.collectAsState()
    val meetings by MeetingStore.meetings.collectAsState()
    var auto by rememberSaveable { mutableStateOf(false) }
    val starter = rememberRecordStarter(detectLanguage = auto)
    val prefs = remember { context.getSharedPreferences("v2-say", 0) }
    var lastId by remember { mutableStateOf(prefs.getString("last", "").orEmpty()) }
    LaunchedEffect(lastId) { prefs.edit().putString("last", lastId).apply() }
    var mine by remember { mutableStateOf<String?>(null) }       // 這頁開始的那段錄音
    var note by remember { mutableStateOf<String?>(null) }
    var startedHere by remember { mutableStateOf(false) }
    LaunchedEffect(active?.meetingId) {
        val id = active?.meetingId
        if (id == null && mine != null) { lastId = mine!!; mine = null }
        else if (id != null && mine == null && startedHere) { mine = id; startedHere = false }
    }
    val recording = active != null && !FoodLog.isFood(active!!.meetingId)
    fun mic() {
        if (recording) { active?.let { lastId = it.meetingId; mine = null }; PhoneRecordingService.stop(context); note = "✓ 收到了，大D 正在整理。".tr }
        else if (active != null) note = "現在在記飲食，先結束那段再說。".tr
        else { note = null; startedHere = true; starter(false) }
    }
    val last = meetings.firstOrNull { it.id == lastId }
    val done = last != null && (last.status == MeetingStatus.DONE || last.status == MeetingStatus.EXPORTED)
    // 大D 角色狀態（預覽 05）：錄音中＝聆聽歪頭；送出後整理中＝思考晃動；整理完成＝慶祝跳一下
    val organizing = !recording && last != null && !done && last.status != MeetingStatus.FAILED
    LaunchedEffect(recording) { DylanMood.listening(recording) }
    LaunchedEffect(organizing) { DylanMood.thinking(organizing) }
    var wasDone by remember { mutableStateOf(done) }
    LaunchedEffect(done) { if (done && !wasDone) DylanMood.celebrate(); wasDone = done }
    DisposableEffect(Unit) { onDispose { DylanMood.listening(false); DylanMood.thinking(false) } }
    val content = remember(last?.status,last?.id){
        if(!done || last==null)null else RecDetail.parse(MeetingStore.reportFile(context,last.id).takeIf{it.exists()}?.readText(),
            MeetingStore.transcriptFile(context,last.id).takeIf{it.exists()}?.readText())
    }
    val suggested=remember(content){SpokenNote.parse(content?.transcript?.joinToString("。"){it.text}.orEmpty())}
    var draft by remember(lastId, suggested, last?.spokenNotes) {
        val saved = last?.dailyNotes()?.takeIf { it.isNotEmpty() }
        mutableStateOf(saved ?: suggested)
    }
    val recent = meetings.filter { !FoodLog.isFood(it.id) && it.source != TranslationReport.SOURCE && it.source != "call" && it.status != MeetingStatus.RECORDING }
        .sortedByDescending { it.createdAt }.take(2)
    val code = if (auto) "" else SpeechLang.current.code

    Column(Modifier.fillMaxSize().testTag("sayBody").verticalScroll(rememberScrollState())
        .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp)) {
        DailyTitle("‹ " + "返回".tr, R.raw.v2_say, "說話記錄".tr, "國台客都聽得懂".tr, Daily.azureSoft, Daily.azure, back)
        DCard(frame = Daily.azureFrame, top = 20f, bottom = 16f, tag = "say:stage", inner = 16f) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Bird(R.raw.v2_say, 64f)
                Label("按一下，說給大D聽".tr, 17.28f, Daily.navy, 700, 28.51f, align = TextAlign.Center, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                DP("飲食、待辦、行程、血壓、想法——說一句就好，大D 自己歸類，不用先選功能。".tr, align = TextAlign.Center)
                Box(Modifier.padding(top = 14.dp, bottom = 4.dp).size(88.dp).testTag("say:mic").semantics { contentDescription = if (recording) "結束".tr else "開始說".tr }
                    .clip(CircleShape).background(if (recording) tint(Color(0xFFF7ECEA)) else Daily.azureSoft, CircleShape)
                    .border(Daily.hair, if (recording) Daily.dangerLine else Daily.azureLine, CircleShape).clickable(role = Role.Button) { mic() },
                    contentAlignment = Alignment.Center) { Label(if (recording) "⏹" else "🎙", 32f, Daily.navy, 400, 40f, literal = true) }
                LiveWave(recording, Daily.azureLine, "say:wave")
                DStatus(error?.takeIf { !recording } ?: note ?: if (recording) "🔴 聽你說…說完再點一下麥克風。".tr
                    else "點麥克風試試（示意）：例如「晚餐吃牛肉麵，提醒我週六帶媽媽回診」".tr, "say:status",
                    if (error != null && !recording) Daily.dangerInk else Daily.green, center = true)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("自動偵測" to auto, "國語" to code.startsWith("zh"), "台語" to code.startsWith("nan"), "客語" to code.startsWith("hak")).forEach { (n, on) ->
                        DPill(n.tr, on, "say:lang:$n", pending = recording, minWidth = 60f) {
                            if (recording) return@DPill
                            auto = n == "自動偵測"
                            if (!auto) {
                                val selected=when(n){"台語"->SpeechLang.NAN;"客語"->SpeechLang.HAK;else->SpeechLang.ZH}
                                SpeechLang.set(context,selected,notifyWatch=false)
                                note=selected.short
                            } else note = "自動偵測依辨識引擎而定，大D的主機支援國台語混用，客語請手動選擇。".tr
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        DCard(tag = "say:result") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("大D 聽懂了".tr, 16f, Daily.navy, 700, 26.4f)
                Spacer(Modifier.weight(1f))
                Box(Modifier.background(Daily.azureSoft, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) { Label("AI 整理".tr, 12f, Daily.azure, 900, 19.8f) }
            }
            when {
                last == null -> DP("說完後，大D 整理出的重點與待辦會列在這裡。".tr, Modifier.padding(top = 6.dp).testTag("say:resultNote"))
                last.status == MeetingStatus.FAILED -> DP("整理失敗：{0}".trf(last.error ?: "未知錯誤".tr), Modifier.padding(top = 6.dp).testTag("say:resultNote"))
                content == null -> DP("大D 正在整理這段話…".tr, Modifier.padding(top = 6.dp).testTag("say:resultNote"))
                else -> {
                    val said = content.transcript.joinToString("") { it.text }.take(80)
                    if (said.isNotBlank()) {
                        val shape = RoundedCornerShape(14.dp)
                        Box(Modifier.padding(top = 10.dp).fillMaxWidth().testTag("say:transcript").background(Daily.ground, shape).border(Daily.hair, Daily.line, shape)
                            .padding(horizontal = 14.dp, vertical = 12.dp)) { Label("「$said」", 15.68f, Daily.navy2, 400, 25.87f, literal = true) }
                    }
                    draft.forEachIndexed{index,item->
                        Row(Modifier.fillMaxWidth().padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.weight(1f)){DSearch(item.text,"原文".tr,"say:text:$index"){value->
                                draft=draft.toMutableList().apply{set(index,item.copy(text=value))}
                            }}
                            DPill(item.category.tr,true,"say:category:$index"){
                                val choices=SpokenNote.categories
                                draft=draft.toMutableList().apply{set(index,item.copy(category=choices[(choices.indexOf(item.category)+1)%choices.size]))}
                            }
                        }
                    }
                    if(draft.isNotEmpty())DPill("取消".tr,tag="say:cancel"){draft=emptyList()}
                    val rows = content.summary.take(2).map { Triple("💡", it, "重點") } + content.todos.take(3).map { Triple(if (it.decision) "✔" else "📌", it.text, if (it.decision) "決議" else "待辦") }
                    Column(Modifier.padding(top = 4.dp)) {
                        if (rows.isEmpty()) DP("這段沒有整理出重點或待辦。".tr, Modifier.padding(vertical = 8.dp))
                        rows.forEachIndexed { i, (e, t, k) ->
                            Row(Modifier.fillMaxWidth().testTag("say:item:$i").padding(horizontal = 2.dp, vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                Label(e, 13.6f, Daily.muted, 400, 20f, literal = true)
                                Label(t, 16f, Daily.navy, 700, 22.4f, literal = true, modifier = Modifier.weight(1f))
                                Box(Modifier.background(if (k == "待辦") Daily.doneBg else Daily.azureSoft, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) {
                                    Label(k.tr, 13.6f, if (k == "待辦") Daily.green else Daily.azure, 900, 19.8f)
                                }
                            }
                            DRule(i < rows.lastIndex)
                        }
                    }
                }
            }
            DExportRow(listOf(Triple("✓ " + "就這樣存".tr, "已自動存進記錄".tr, false), Triple("🎙 " + "重說一次".tr, "說錯沒關係".tr, false)),
                listOf("say:keep", "say:again"), dim = listOf(last == null, recording)) { i ->
                if(i==0){
                    if(last==null)note="還沒有說過。".tr
                    else{
                        val confirmed=draft.filter{it.text.isNotBlank()}
                        if(confirmed.isNotEmpty()){
                            confirmDailyNotes(context, last, confirmed)
                        }
                        open("recdetail/"+last.id)
                    }
                }
                else if (!recording) mic()
            }
            if (last != null) DP("重說一次會另存一段；舊的那段可以在明細裡刪掉。".tr, Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
        DCard(top = 6f, bottom = 6f, tag = "say:recent") {
            DH4("最近說過的".tr, Modifier.padding(top = 9.dp))
            if (recent.isEmpty()) DP("還沒有說過。".tr, Modifier.padding(bottom = 9.dp))
            recent.forEachIndexed { i, m ->
                RecordRow("💡", meetingTitle(m), recLine(context, m), "say:row:$i") { open("recdetail/" + m.id) }
                DRule(i < recent.lastIndex)
            }
        }
        Label("說過的都在「記錄」裡，能改、能刪；要傳給家人或群組，永遠先讓你確認，不會自己送出。".tr,
            14.08f, Daily.muted, 400, 23.23f, modifier = Modifier.padding(top = 12.dp))
    }
}
