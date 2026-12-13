package com.example.wristai.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.ThemeSpec

/** 「我的 → 外觀主題」：內建主題、匯入的主題（檔案或貼上 JSON）、複製目前主題當範本。 */
@Composable internal fun V2ThemePage() {
    val context=LocalContext.current
    val clipboard=LocalClipboardManager.current
    var message by remember { mutableStateOf("") }
    var pasted by remember { mutableStateOf("") }
    fun load(text:String):Boolean = try { message="已匯入「{0}」".tr.replace("{0}",V2Look.import(context,text).name); true }
        catch(e:IllegalArgumentException) { message="無法匯入：".tr+(e.message ?: "").tr; false }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) runCatching {
            context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }.also { require(it.size<=32*1024) { "主題檔太大" } }.decodeToString()
        }.onSuccess { load(it) }.onFailure { message="無法匯入：".tr+(it.message ?: "").tr }
    }
    Panel {
        Head("內建主題".tr)
        V2Theme.entries.forEach { th -> ThemeRow(th.key,th.label.tr,th.note.tr,th.tokens) { V2Look.choose(context,th.key) } }
    }
    Panel {
        Head("匯入的主題".tr)
        if(V2Look.custom.isEmpty()) Note("還沒有匯入的主題".tr)
        V2Look.custom.forEach { spec:ThemeSpec ->
            ThemeRow(spec.id,spec.name,"以「{0}」為底".tr.replace("{0}",V2Theme.from(spec.base).label.tr),spec.tokens()) { V2Look.choose(context,spec.id) }
            Act("移除「{0}」".tr.replace("{0}",spec.name)) { V2Look.remove(context,spec.id) }
        }
        Act("從檔案匯入主題",true) { picker.launch(arrayOf("application/json","text/plain","*/*")) }
        Input("貼上主題 JSON",pasted) { pasted=it }
        if(pasted.isNotBlank()) Act("匯入貼上的主題") { if(load(pasted)) pasted="" }
        Act("複製目前主題當範本") { clipboard.setText(AnnotatedString(V2Look.export())); message="已複製，改代號、名稱與顏色後再匯入".tr }
        if(message.isNotEmpty()) Note(message)
    }
}

/** 一列主題：用那個主題自己的顏色、圓角、選擇鈕、功能鈕畫預覽。 */
@Composable private fun ThemeRow(key:String,name:String,note:String,k:V2Tokens,choose:()->Unit) {
    val on=V2Look.key==key
    val pill=k.pillRadius?.let { androidx.compose.foundation.shape.RoundedCornerShape(it) } ?: androidx.compose.foundation.shape.RoundedCornerShape(50)
    val card=androidx.compose.foundation.shape.RoundedCornerShape((16*k.radiusScale).let { v -> k.radiusMax?.let { minOf(v,it) } ?: v }.dp)
    Column(Modifier.fillMaxWidth().clip(card).background(k.ground).border(if(on) 3.dp else 1.dp,if(on) k.sel else k.darkLine,card)
        .touch("theme_$key",choose).padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Label((if(on) "✓ " else "")+name,16f,k.navy,900,serif=k.serif,modifier=Modifier.weight(1f))
            Box(Modifier.background(k.sel,pill).padding(horizontal=12.dp,vertical=4.dp)) { Label("選中",12f,k.onSel,800,serif=k.serif) }
            Spacer(Modifier.width(6.dp))
            Box(Modifier.background(k.card,pill).border(1.dp,k.darkLine,pill).padding(horizontal=12.dp,vertical=4.dp)) { Label("選項",12f,k.second,700,serif=k.serif) }
        }
        Label(note,12.5f,k.muted,500,serif=k.serif)
        Box(Modifier.fillMaxWidth().background(k.action,card).padding(8.dp),contentAlignment=Alignment.Center) {
            Label("功能按鈕",13f,k.onAction,900,serif=k.serif)
        }
    }
}
