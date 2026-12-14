package com.example.wristai.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalFocusManager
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
import kotlinx.coroutines.flow.first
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

@Composable internal fun V2Chat(state:V2Workspace,actor:Int,room:Int,title:String,save:V2Save,launch:(()->Unit)?=null,drafts:MutableMap<Pair<Int,Int>,String>?=null,open:(String)->Unit) {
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

    val draftKey=actor to room
    var text by rememberSaveable(actor,room){mutableStateOf(drafts?.get(draftKey).orEmpty())}
    SideEffect {
        if(text.isEmpty())drafts?.remove(draftKey) else drafts?.put(draftKey,text)
    }
    var reply by rememberSaveable {mutableStateOf<Int?>(null)}
    var stickers by rememberSaveable {mutableStateOf(false)}
    var legacy by rememberSaveable {mutableStateOf(false)}
    var client by rememberSaveable{mutableStateOf<String?>(null)}
    LaunchedEffect(history,reply){
        if(reply!=null && history.none{it.id==reply && !it.recalled}){reply=null;client=null}
    }
    var selected by remember{mutableStateOf<Int?>(null)}
    LaunchedEffect(history){
        if(history.none{it.id==selected && !it.recalled})selected=null
    }
    var expanded by remember{mutableStateOf<String?>(null)}
    var pendingPhoto by rememberSaveable{mutableStateOf<String?>(null)}
    var mediaError by remember{mutableStateOf<String?>(null)}
    var fan by remember{mutableStateOf(false)}
    val list=rememberLazyListState()
    val focus=LocalFocusManager.current
    val photoPicker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->
        if(uri!=null)scope.launch{
            pendingPhoto=importChatPhoto(context,uri)
            mediaError=if(pendingPhoto==null)"沒有可用的相片" else null
        }
    }
    val (listening,dictate)=rememberRoomDictation(language,{
        text=(text+it).take(300);client=null;mediaError=null
    },{mediaError=it})
    fun sendText(){
        val draft=text
        val parent=reply
        if(draft.isBlank())return
        submit{
            val request=client ?: UUID.randomUUID().toString().also{client=it}
            session.sendMessage(request,draft,reply=parent)
            client=null
            if(text==draft)text=""
            if(reply==parent)reply=null
            if(history.isNotEmpty())list.scrollToItem(0)
        }
    }
    BackHandler(fan || stickers || selected!=null || pendingPhoto!=null || reply!=null){
        when{
            fan->fan=false
            stickers->stickers=false
            pendingPhoto!=null->pendingPhoto=null
            selected!=null->selected=null
            else->{reply=null;client=null}
        }
    }
    val byId=remember(history){history.associateBy{it.id}}
    val away by remember(list){derivedStateOf{list.firstVisibleItemIndex>0}}
    val unread=remember(state,actor,room,away){
        if(away)state.conversations(actor).firstOrNull{it.room==room}?.unread ?: 0 else 0
    }
    var highlighted by remember{mutableStateOf<Int?>(null)}
    LaunchedEffect(highlighted){
        if(highlighted!=null){kotlinx.coroutines.delay(1500);highlighted=null}
    }
    val newest=history.lastOrNull()
    // Decide before LazyColumn anchors the former first visible message by its key.
    val follow=remember(newest?.id){list.firstVisibleItemIndex==0 && list.firstVisibleItemScrollOffset==0}
    LaunchedEffect(newest?.id){
        if(newest!=null && (newest.author==actor || follow))list.scrollToItem(0)
    }
    LaunchedEffect(actor,room,newest?.id){
        if(state.chatReads[actor]?.get(room)!=(newest?.id ?: 0)){
            if(newest!=null)snapshotFlow{
                list.layoutInfo.visibleItemsInfo.any{it.key==newest.id}
            }.first{it}
            commit{
                if(chat(actor,room).lastOrNull()?.id==newest?.id)readChat(actor,room) else this
            }
        }
    }
    val fullPhoto=expanded?.let{key->history.firstOrNull{it.imageId==key && !it.recalled}?.imageId}
    if(fullPhoto!=null)androidx.compose.ui.window.Dialog(onDismissRequest={expanded=null}){
        Box(Modifier.touch("closePhoto"){expanded=null}){RoomPhoto(fullPhoto,true)}
    }
    Column(Modifier.fillMaxSize().background(Paper.ground).themeArt().imePadding()){
        Box(Modifier.weight(1f)){
            Column {
                LogoRow(-1,state.remaining(actor),open=open)
                Column(Modifier.weight(1f).padding(horizontal=18.dp)){
                    H(10f)
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
                        RoomIcon("‹","返回"){open("back")}
                        Label("正在看：".tr+title,17f,modifier=Modifier.weight(1f),maxLines=1,literal=true)
                        RoomIcon("📹","視訊通話"){open("call")}
                    }
                    LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("thread"),state=list,
                        reverseLayout=true,verticalArrangement=Arrangement.Top){
                        items(history.asReversed(),key={it.id}){msg->
                            Column {
                                val mine=msg.author==actor
                                ChatBubble(people.getOrNull(msg.author) ?: msg.author.toString(),mine,
                                    if(mine)Paper.navy else if(msg.author%2==0)Paper.green else Paper.blue,
                                    Modifier.then(if(highlighted==msg.id)Modifier.border(2.dp,Paper.blue,Paper.round(16.dp)) else Modifier).touch("bubble"+msg.id){selected=if(selected==msg.id)null else msg.id}){
                                    if(msg.recalled)Label("已收回",14f,Paper.muted,400) else {
                                        msg.reply?.let{id->
                                            val parent=byId[id]
                                            Label("↳ "+if(parent==null || parent.recalled)"已收回".tr else parent.text,
                                                13f,Paper.muted,500,maxLines=2,literal=true,
                                                modifier=if(parent==null || parent.recalled)Modifier else Modifier.touch("quote"+msg.id){
                                                    selected=null
                                                    scope.launch{
                                                        val index=history.asReversed().indexOfFirst{it.id==id}
                                                        if(index>=0){list.scrollToItem(index);highlighted=id}
                                                    }
                                                })
                                            H(5f);Hairline();H(5f)
                                        }
                                        val sticker=msg.sticker
                                        val photo=msg.imageId
                                        when{
                                            photo!=null -> Box(Modifier.touch("photo"+msg.id){selected=msg.id;expanded=photo}){RoomPhoto(photo)}
                                            sticker!=null && !legacy -> StickerImage(packs.find{it.id==sticker.draft}
                                                ?.images?.find{it.name==sticker.file},sticker.label)
                                            else -> Label(msg.text,14.88f,weight=400,line=24.5f,literal=true)
                                        }
                                        rows[msg.id]?.translated?.let{tr->
                                            TranslationDivider()
                                            Label(tr,12.8f,Paper.muted,400,21f,Modifier.testTag("translation"+msg.id),literal=true)
                                        }
                                    }
                                }
                                if(selected==msg.id && !msg.recalled){
                                    H(6f)
                                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp,if(mine)Alignment.End else Alignment.Start)){
                                        PaperPill("回覆",small=true){reply=msg.id;selected=null;client=null}
                                        if(mine)PaperPill("收回",small=true){
                                            submit{session.recallMessage(msg.id);selected=null}
                                        }
                                    }
                                }
                            }
                        }
                        if(room<=-10000)item{Column{PreviewHistory(room)}}
                    }
                    H(8f)
                    if(failed)Note("未儲存".tr)
                    mediaError?.let{Note(it.tr)}
                    reply?.let{id->
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Label("↳ "+byId[id]?.text.orEmpty(),14f,Paper.second,500,modifier=Modifier.weight(1f),maxLines=1,literal=true)
                            PaperPill("取消回覆",small=true){reply=null;client=null}
                        }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        PaperPill("顯示貼圖",stickers,true){focus.clearFocus();stickers=!stickers}
                        if(launch!=null)PaperPill("發起活動",small=true,click=launch)
                        if(away){
                            Spacer(Modifier.weight(1f))
                            Box(Modifier.height(40.dp).widthIn(min=40.dp).background(Paper.card,CircleShape)
                                .border(1.dp,Paper.line,CircleShape).testTag("latest")
                                .clickable(role=Role.Button,onClickLabel="回到最新訊息".tr){
                                    selected=null
                                    scope.launch{list.scrollToItem(0)}
                                }.padding(horizontal=10.dp),contentAlignment=Alignment.Center){
                                Label(if(unread>0)"↓ "+unread.coerceAtMost(99)+(if(unread>99)"+" else "") else "↓",
                                    15f,if(unread>0)Paper.blue else Paper.navy,900,literal=true)
                            }
                        }
                    }
                    if(stickers)Column(Modifier.heightIn(max=190.dp).verticalScroll(rememberScrollState())){
                        Toggle("舊版文字預覽",legacy){legacy=!legacy}
                        val active=packs.filter{it.id in state.enabled[actor].orEmpty()}
                        if(active.isEmpty())Note("請到使用者頁啟用貼圖".tr)
                        active.forEach{pack->
                            Label(pack.title,14.4f,Paper.second,900)
                            pack.images.indices.chunked(4).forEach{row->
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    row.forEach{i->
                                        val file=pack.images[i];val label=pack.labels[i]
                                        StickerCell(file,label){
                                            val parent=reply
                                            submit{
                                                session.sendMessage(UUID.randomUUID().toString(),"",V2Sticker(pack.id,file.name,label),parent)
                                                reply=null;client=null;stickers=false
                                            }
                                        }
                                    }
                                    repeat(4-row.size){Spacer(Modifier.weight(1f))}
                                }
                            }
                        }
                    }
                    H(8f)
                    val pending=pendingPhoto
                    if(pending!=null){
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
                            Box(Modifier.size(72.dp)){RoomPhoto(pending)}
                            PaperPill("取消"){pendingPhoto=null}
                            PaperPill("傳送",true){
                                if(session.attachPhoto(pending,reply)){pendingPhoto=null;reply=null;client=null;failed=false}
                                else failed=true
                            }
                        }
                    }else Row(Modifier.fillMaxWidth().heightIn(min=72.dp).shadow(2.dp,Paper.round(18.dp))
                        .background(Paper.card,Paper.round(18.dp)).border(1.dp,Paper.line,Paper.round(18.dp))
                        .padding(horizontal=15.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(9.dp)){
                        BasicTextField(text,{if(it!=text)client=null;text=it.take(300);stickers=false},
                            Modifier.weight(1f).testTag("訊息"),maxLines=3,
                            textStyle=TextStyle(color=Paper.navy,fontSize=16.sp,lineHeight=23.sp),
                            cursorBrush=SolidColor(Paper.navy),
                            keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),
                            keyboardActions=KeyboardActions(onSend={sendText()}),
                            decorationBox={field->
                                if(text.isEmpty())Label("說話或打字，大D 即時翻譯…",16f,Paper.muted,400,23f)
                                field()
                            })
                        if(text.isNotBlank())PaperPill("傳送",true,click=::sendText)
                        else{
                            RoomIcon(if(listening)"■" else "🎙","語音輸入"){mediaError=null;dictate()}
                            RoomIcon("📷","傳照片"){stickers=false;photoPicker.launch("image/*")}
                        }
                    }
                    H(18f)
                }
            }
            if(fan)V2Fan({fan=false}){fan=false;open(it)}
        }
        PaperTabs(fan,0){if(it=="actions")fan=!fan else{fan=false;open(it)}}
    }
}

@Composable internal fun TranslationDivider(){
    H(6f)
    val rule=Paper.line
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(1.dp)){
        drawLine(rule,androidx.compose.ui.geometry.Offset.Zero,
            androidx.compose.ui.geometry.Offset(size.width,0f),1.dp.toPx(),
            pathEffect=androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                floatArrayOf(3.dp.toPx(),2.dp.toPx())))
    }
    H(5f)
}

@Composable private fun RoomIcon(icon:String,tag:String,click:()->Unit){
    Box(Modifier.size(40.dp).background(Paper.card,CircleShape).border(1.dp,Paper.line,CircleShape)
        .touch(tag,click),contentAlignment=Alignment.Center){Label(icon)}
}

@Composable internal fun ChatBubble(name:String,mine:Boolean,color:androidx.compose.ui.graphics.Color,
    mod:Modifier=Modifier,content:@Composable ColumnScope.()->Unit){
    H(14f)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp,if(mine)Alignment.End else Alignment.Start)){
        @Composable fun Avatar(){
            Box(Modifier.size(36.dp).background(color,CircleShape),contentAlignment=Alignment.Center){
                Label(name.take(1),15f,Paper.card,900,literal=true)
            }
        }
        if(!mine)Avatar()
        val corner=Paper.round(16.dp) as? CornerBasedShape
        val shape=(if(mine)corner?.copy(topEnd=CornerSize(4.dp)) else corner?.copy(topStart=CornerSize(4.dp))) ?: Paper.round(16.dp)
        Column(Modifier.weight(1f,false).widthIn(max=277.dp).shadow(2.dp,shape)
            .background(if(mine)Paper.cream else Paper.card,shape).border(1.dp,Paper.line,shape)
            .then(mod).padding(horizontal=14.dp,vertical=11.dp)){
            Label(name,13f,Paper.navy,900,21f,literal=true)
            content()
        }
        if(mine)Avatar()
    }
}
