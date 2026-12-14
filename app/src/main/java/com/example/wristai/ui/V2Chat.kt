package com.example.wristai.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.*
import com.example.wristai.StickerDrafts
import java.io.File
import com.example.wristai.Settings
import com.example.wristai.TranslateLangs
import com.example.wristai.TranslateFixes
import com.example.wristai.TraditionalChinese
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.UUID

@Composable private fun StickerImage(file:File?,label:String) {
    val image=remember(file) { file?.let {
        BitmapFactory.decodeFile(File(it.parentFile,it.nameWithoutExtension+"-thumb.png").path)?.asImageBitmap()
    } }
    if(image!=null) Image(image,label,Modifier.size(96.dp)) else Note("[$label]")
}

/** 貼圖格：紙卡底、圖在上、名稱在下；testTag「貼圖:名稱」。 */
@Composable private fun RowScope.StickerCell(file:File,label:String,send:()->Unit) {
    val shape=Paper.round(14.dp)
    val image=remember(file) {
        BitmapFactory.decodeFile(File(file.parentFile,file.nameWithoutExtension+"-thumb.png").path)?.asImageBitmap()
    }
    Column(Modifier.weight(1f).testTag("貼圖:$label").clip(shape).background(Paper.cream,shape).border(1.dp,Paper.line,shape)
        .clickable(role=Role.Button,onClickLabel=label,onClick=send).padding(6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f),contentAlignment=Alignment.Center) {
            if(image!=null) Image(image,label,Modifier.fillMaxSize()) else Label("?",20f,Paper.muted,900)
        }
        Label(label,11.5f,Paper.second,700,maxLines=1)
    }
}

@Composable internal fun V2Chat(state:V2Workspace,actor:Int,room:Int,title:String,save:V2Save,launch:(()->Unit)?=null) {
    val context=LocalContext.current
    val packs=remember {StickerDrafts.list(context)}
    val history=remember(state.messages,state.groups,state.friends,actor,room){state.chat(actor,room)}
    val scope=rememberCoroutineScope()
    val commit by rememberUpdatedState(save)
    val language=Settings.translateSource(context)
    val slots=remember{Semaphore(2)}
    val session=remember(actor,room,language){
        V2ChatSession(actor,room,language,{commit(it)},System::currentTimeMillis){body,source,done->
            // Use installed translation models only. No download or network fallback.
            scope.launch(Dispatchers.IO){
                val translated=slots.withPermit { runCatching{
                    val target=TranslateLangs.mlkitOf(language) ?: return@runCatching null
                    val translator=Translation.getClient(TranslatorOptions.Builder()
                        .setSourceLanguage(source).setTargetLanguage(target).build())
                    try{
                        val result=translator.translate(body).await()
                        TranslateFixes.apply(context,if(target=="zh")TraditionalChinese.convert(result) else result,target)
                    }finally{translator.close()}
                }.getOrNull() }
                done(translated)
            }
        }
    }
    DisposableEffect(session){onDispose{session.close()}}
    LaunchedEffect(session,history){session.receive(state)}
    val chat by session.state.collectAsState()
    val rows=remember(chat){chat.msgs[session.key].orEmpty().associateBy{it.seq}}
    var busy by remember(session){mutableStateOf(false)}
    var failed by remember(session){mutableStateOf(false)}
    fun submit(operation:suspend ()->Unit){
        if(busy)return
        busy=true
        scope.launch{
            try{ operation();failed=false }
            catch(_:ChatError){failed=true}
            finally{busy=false}
        }
    }
    LaunchedEffect(actor,room,history.lastOrNull()?.id) {
        if(state.chatReads[actor]?.get(room)!=(history.lastOrNull()?.id ?: 0))save{readChat(actor,room)}
    }

    var text by rememberSaveable {mutableStateOf("")}
    var reply by rememberSaveable {mutableStateOf<Int?>(null)}
    var stickers by rememberSaveable {mutableStateOf(false)}
    var legacy by rememberSaveable {mutableStateOf(false)}
    var client by rememberSaveable{mutableStateOf<String?>(null)}
    LaunchedEffect(history,reply){
        if(reply!=null && history.none{it.id==reply && !it.recalled}){reply=null;client=null}
    }
    Head(title)
    if(failed)Note("未儲存".tr)
    if(room<=-10000)PreviewHistory(room)
    if(launch!=null) Act("發起活動",click=launch)
    Panel {
        reply?.let { id ->
            Note("↳ "+history.firstOrNull {it.id==id}?.text.orEmpty())
            Act("取消回覆") {reply=null;client=null}
        }
        Input("訊息",text) {if(it!=text)client=null;text=it}
        if(text.isNotBlank()) Act("傳送",true) {
            val draft=text
            val parent=reply
            submit{
                val request=client ?: UUID.randomUUID().toString().also{client=it}
                session.sendMessage(request,draft,reply=parent)
                client=null
                if(text==draft)text=""
                if(reply==parent)reply=null
            }
        }
        Toggle("顯示貼圖",stickers) {stickers=!stickers}
        if(stickers) {
            val active=packs.filter {it.id in state.enabled[actor].orEmpty()}
            if(active.isEmpty()) Note("請到使用者頁啟用貼圖".tr)
            active.forEach { pack ->
                Label(pack.title,14.4f,Paper.second,900)
                pack.images.indices.chunked(4).forEach { row ->                                   // 4 欄格狀，點一下就送出
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        row.forEach { i ->
                            val file=pack.images[i]; val label=pack.labels[i]
                            StickerCell(file,label) {
                                val parent=reply
                                submit{
                                    session.sendMessage(UUID.randomUUID().toString(),"",V2Sticker(pack.id,file.name,label),parent)
                                    reply=null;stickers=false
                                }
                            }
                        }
                        repeat(4-row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        Toggle("舊版文字預覽",legacy) {legacy=!legacy}
    }
    history.asReversed().forEach { msg ->
        Panel {
            Head(people.getOrNull(msg.author) ?: msg.author.toString())
            if(msg.recalled) Note("已收回".tr) else {
                msg.reply?.let { id ->
                    val parent=history.firstOrNull {it.id==id}
                    Note("↳ "+if(parent==null || parent.recalled) "已收回".tr else parent.text)
                }
                val sticker=msg.sticker
                if(sticker==null || legacy) Label(msg.text,14.4f,Paper.muted,500,22f,literal=true)
                else StickerImage(packs.find {it.id==sticker.draft}?.images?.find {it.name==sticker.file},sticker.label)
                rows[msg.id]?.translated?.let { translated ->
                    Hairline()
                    Label(translated,13f,Paper.second,400,21f,Modifier.testTag("translation"+msg.id),literal=true)
                }
                Act("回覆") {reply=msg.id;client=null}
                if(msg.author==actor) Act("收回") {
                    submit{
                        session.recallMessage(msg.id)
                        if(reply==msg.id)reply=null
                    }
                }
            }
        }
    }
}
