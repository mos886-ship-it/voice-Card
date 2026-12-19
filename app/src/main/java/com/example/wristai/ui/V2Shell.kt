package com.example.wristai.ui

import androidx.compose.foundation.border

import androidx.compose.ui.draw.clip

import androidx.compose.ui.draw.shadow

import androidx.compose.ui.text.style.TextAlign

import androidx.compose.ui.semantics.Role

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.*
import com.example.wristai.*
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map

internal val phases = listOf("投票中","已成團","進行中","已完成","已取消")
internal val people = listOf("","Kai","Mina","Jo","Lea")
internal val ink: Color get() = V2Look.t.shellInk
internal val ocean: Color get() = V2Look.t.shellAccent
private val mist: Color get() = V2Look.t.shellSoft

/* 一般清單頁的元件：跟設計稿同一套造型（紙卡、主要功能鈕、膠囊選項），全部跟主題走。 */
@Composable internal fun Head(label: String) {
    Label(label,19.2f,Paper.navy,900,serif=true)
}
@Composable internal fun Note(label: String) {
    Label(label,14.4f,Paper.muted,500,22f)
}
@Composable internal fun Panel(content: @Composable ColumnScope.()->Unit) {
    val shape=Paper.round(18.dp)
    Column(Modifier.fillMaxWidth().shadow(2.dp,shape).background(Paper.card,shape).border(1.14.dp,Paper.line,shape)
        .padding(horizontal=16.dp,vertical=15.6.dp),verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
}
/** 功能按鈕：主要（primary）＝主題的功能鈕色；其他＝紙卡底加外框。 */
@Composable internal fun Act(label: String, primary: Boolean=false, click: ()->Unit) {
    val shape=Paper.round(16.dp)
    Box(Modifier.fillMaxWidth().heightIn(min=if(primary) 54.dp else 48.dp).testTag(label)
        .then(if(primary) Modifier.shadow(3.dp,shape) else Modifier).clip(shape)
        .background(if(primary) Paper.action else Paper.card,shape)
        .then(if(primary) Modifier else Modifier.border(1.14.dp,Paper.darkLine,shape))
        .clickable(role=Role.Button,onClick=click).padding(horizontal=16.dp,vertical=12.dp),contentAlignment=Alignment.Center) {
        Label(label,if(primary) 16.32f else 15.2f,if(primary) Paper.onAction else Paper.navy,900,22f,align=TextAlign.Center)
    }
}
@Composable internal fun Choices(items: List<String>,selected: Int,select:(Int)->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i,item -> PaperPill(item,i==selected,small=true) {select(i)} }
    }
}
@Composable internal fun Input(label: String,value: String,set:(String)->Unit) {
    OutlinedTextField(value,{set(it.take(300))},Modifier.fillMaxWidth().testTag(label),
        label={Text(label.tr)},singleLine=true,shape=Paper.round(14.dp),
        colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Paper.sel,unfocusedBorderColor=Paper.darkLine,
            focusedLabelColor=Paper.sel,unfocusedLabelColor=Paper.muted,cursorColor=Paper.sel,
            focusedTextColor=Paper.navy,unfocusedTextColor=Paper.navy,focusedContainerColor=Paper.card,unfocusedContainerColor=Paper.card))
}
/** 勾選：主題的多選勾選鈕（藍鵲紙本是設計稿綠）。 */
@Composable internal fun Toggle(label: String,value: Boolean,click:()->Unit) {
    Row(Modifier.fillMaxWidth().testTag(label).clip(Paper.round(12.dp)).clickable(role=Role.Checkbox,onClick=click).padding(vertical=6.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Label(label,15.2f,Paper.navy,700,modifier=Modifier.weight(1f))
        Box(Modifier.size(26.dp).background(if(value) Paper.check else Paper.card,Paper.round(7.dp))
            .border(1.5.dp,if(value) Paper.check else Paper.darkLine,Paper.round(7.dp)),contentAlignment=Alignment.Center) {
            if(value) Label("✓",15f,Paper.onCheck,900)
        }
    }
}
@Composable internal fun Days(day: Long,set:(Long)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
        IconButton({set(day-1)}) { Icon(Icons.Default.KeyboardArrowLeft,"前一天".tr) }
        Text(LocalDate.ofEpochDay(day).toString(),fontWeight=FontWeight.Bold,color=ink)
        IconButton({set(day+1)}) { Icon(Icons.Default.KeyboardArrowRight,"後一天".tr) }
    }
}

@Composable
internal fun V2Shell(storage: String = "v2-simulation-1", audio:com.example.wristai.V2SyntheticAudio?=null, startPage:String="today",
                     live:Boolean=false, legacy:(String,Int)->Unit) {
    // live＝正式版（V2 內測 200）：外框只放真資料，模擬工作區（合成身分、活動、聊天）不出現
    check(live || BuildConfig.APPLICATION_ID.endsWith(".simulation"))
    CompositionLocalProvider(LocalV2Live provides live) { V2ShellBody(storage,audio,startPage,live,legacy) }
}

@Composable
private fun V2ShellBody(storage: String, audio:com.example.wristai.V2SyntheticAudio?, startPage:String, live:Boolean, legacy:(String,Int)->Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(storage,0) }
    // S1 A26：帳號模式通話（X-Account-Token）——來電／通話狀態長輪詢＋全螢幕通話頁
    val acctCall by AccountCall.active.collectAsState()
    val acctRing by AccountCall.incoming.collectAsState()
    val acctProblem by AccountCall.problem.collectAsState()
    val acctNote by AccountCall.note.collectAsState()
    val acctEnded by AccountCall.ended.collectAsState()
    val acctVideo by AccountCall.video.collectAsState()
    val acctBoard by AccountCall.board.collectAsState()
    val acctUser = AccountStore.contact(context)
    val acctMini by AccountCall.mini.collectAsState()
    LaunchedEffect(live, acctUser) { if (live) { com.example.wristai.Sounds.init(context); if (acctUser != null) AccountCall.watch(context) else AccountCall.stopWatch() } }
    LaunchedEffect(acctProblem) { acctProblem?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show(); AccountCall.problem.value = null } }
    LaunchedEffect(acctNote) { acctNote?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show(); AccountCall.note.value = null } }
    remember { V2Look.load(context) }                                                    // V2 主題（含匯入的）
    val store = remember { V2Store({prefs.getString("workspace",null)}, {prefs.edit().putString("workspace",it).commit()}) }
    val initial = remember { runCatching { store.load() } }
    if (initial.isFailure) {
        Note("資料版本無法讀取，已保留原檔".tr)
        Act("設定") { legacy(Tab.SETTINGS.route,0) }
        return
    }
    var state by remember { mutableStateOf(initial.getOrThrow()) }
    // A second simulation client can commit to the same isolated workspace while this room is open.
    DisposableEffect(prefs,store) {
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,key ->
            if(key=="workspace")runCatching{store.load()}.onSuccess{latest->
                if(latest.revision>state.revision)state=latest
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose{prefs.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    var actor by rememberSaveable { mutableIntStateOf(prefs.getInt("actor",1)) }
    var page by rememberSaveable { mutableStateOf(startPage) }
    var showQr by rememberSaveable {mutableStateOf(false)}
    if(showQr) androidx.compose.ui.window.Dialog(onDismissRequest={showQr=false}) {
        FriendQrThumbnail("simulation-friend-$actor",Modifier.size(232.dp).clickable {showQr=false})
    }
    var contacts by rememberSaveable { mutableStateOf(if(live) prefs.getString("liveContactsTab", null)
        ?.takeIf { it in listOf("groups","friends","chats") } ?: "chats" else "groups") }
    var stack by rememberSaveable { mutableStateOf(listOf<String>()) }
    var gid by rememberSaveable { mutableIntStateOf(0) }
    var recId by rememberSaveable { mutableStateOf("") }                                   // 錄音明細看哪一筆
    var liveChat by rememberSaveable { mutableStateOf<String?>(null) }                     // 正式版 V2 聊天室（chatreal/…）
    var eid by rememberSaveable { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while(true) { now=System.currentTimeMillis(); delay(5000) } }
    if(!live) LaunchedEffect(state,actor,now/60_000) {
        V2Notify.post(context,prefs,state,actor,now)
        V2WatchLink.push(context,storage,state,actor,now)                                    // 手錶版大D：摘要有變才推
    }      // 活動急件卡發系統通知（每張一次）
    val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
    var day by rememberSaveable { mutableLongStateOf(today) }
    var error by remember { mutableStateOf(false) }
    var user by rememberSaveable { mutableStateOf(false) }

    if (page=="carSettings") { CarSettingsScreen { page="car"; stack=stack.dropLast(1) }; return }
    val groups = state.groups.filter { actor in it.members }
    val group = groups.find { it.id == gid }
    val visible = state.visible(actor)
    val event = visible.find { it.id == eid }
    val pending = state.proposals.filter { p -> p.actor == actor && visible.any { it.id == p.event } }
    val targets = (1..people.lastIndex).filter { it != actor }
    fun go(to: String,root: Boolean=false) {
        stack = if(root) emptyList() else if (to == page) stack else stack+page
        page=to
        if(to in listOf("groups","friends","chats")) {
            contacts=to
            if (live) prefs.edit().putString("liveContactsTab", to).apply()
        }
    }
    fun back() { page=stack.lastOrNull() ?: "today"; stack=stack.dropLast(if(stack.isEmpty()) 0 else 1) }
    fun open(e: V2Event) { gid=e.group; eid=e.id; go("event") }
    fun save(block: V2Workspace.()->V2Workspace): Boolean = try {
        state=store.save(state,state.block())
        true
    } catch (_: Exception) {
        runCatching { store.load() }.onSuccess { state=it }
        error=true
        false
    }
    val boardTargets = if (live) emptyList() else groups.map { it.id to it.name }
    fun postDaily(id: Int, text: String) = !live && save { postToGroup(id, actor, text, System.currentTimeMillis()) }
    if(user) {
        UserScreen(activation={ draft ->
            Act(if(draft in state.enabled[actor].orEmpty()) "停用模擬貼圖" else "啟用模擬貼圖") {
                save {activate(actor,draft)}
            }
        }) { user=false }
        return
    }
    BackHandler(page!="today" || stack.isNotEmpty()) { back() }
    if (live && acctCall != null && !acctMini) {
        BackHandler { AccountCall.setMini(true) }
        CallFullscreen()
        if (acctBoard != null) AcctBoardPage() else AccountCallPage(onMinimize = { AccountCall.setMini(true) })
        return
    }
    if (live && acctCall == null && acctRing != null) { AccountIncomingPage(); return }
    if (live && acctCall == null && acctRing == null && acctEnded != null) { AccountCallEnded { go(it) }; return }
    if(error) AlertDialog(onDismissRequest={error=false}, title={Text("未儲存".tr)},
        text={Text("請檢查欄位、權限或最新狀態".tr)}, confirmButton={TextButton({error=false}) {Text("知道了".tr)}})
    if(page.startsWith("carscreen/")) { V2CarScreen(page.removePrefix("carscreen/"), people.getOrElse(actor){"Dylan"}) { go(it) }; return }   // 車機版三個畫面（照原稿）
    if(!live) WatchInstallAsk { go("watch") }                                                       // 第一次：要不要裝到手錶
    val nav = listOf("首頁","聊天","大D","記錄","我的")                                     // 2026-12-18 導航調整：飲食移到扇形、不在底欄
    val routes = listOf("today",contacts,"actions","records","me")
    val icons = listOf(Icons.Default.Home,Icons.Default.Person,Icons.Default.Add,Icons.Default.List,Icons.Default.Settings)
    val top = listOf("today","suggestions","board")
    val chatDrafts=remember(storage){SavedChatDrafts(prefs)}                     // 草稿存檔，重開 App 還在
    var call by remember(actor){mutableStateOf<V2SimCall?>(null)}
    var mini by remember(actor){mutableStateOf(false)}
    // 真的通話（這台手機跟大D的主機配對過）：V2 的通話頁接上 RemoteTalk／ChatDirectVideo（V2RealCall）
    val realLive by V2RealCall.live.collectAsState()
    val realEnd by V2RealCall.end.collectAsState()
    val incoming by RemoteTalk.calls.collectAsState()
    val invites by TalkGroups.invites.collectAsState()
    val realProblem by V2RealCall.problem.collectAsState()
    LaunchedEffect(realProblem){ realProblem?.let{ android.widget.Toast.makeText(context,it,android.widget.Toast.LENGTH_LONG).show(); V2RealCall.problem.value=null } }
    // 正式版不把合成身分的名字送上主機、不自動接受邀請；來電照舊版流程（MainActivity 響鈴就開聊天頁）
    if(!live) LaunchedEffect(actor){ V2RealCall.setName(context,people.getOrElse(actor){""}); V2RealCall.watch(context) }
    if(!live) LaunchedEffect(invites){ V2RealCall.acceptInvites(context) }
    LaunchedEffect(realEnd){ if(realEnd>0 && V2RealCall.live.value==null)call=null }
    // 從系統來電通知／藍牙接起來的：對回 V2 聊天室開通話頁；對不回（不是 V2 的對話）就開舊版通話頁
    val sysAnswered by V2RealCall.answered.collectAsState()
    fun newCall(room: Int, video: Boolean = false): V2SimCall {
        val settings = context.getSharedPreferences("v2-translate", 0)
        return V2SimCall(room, android.os.SystemClock.elapsedRealtime(), video = video, speaker = video,
            captions = settings.getBoolean("callAuto", true),
            twoWay = settings.getBoolean("callBoth", false),
            splitVideo = settings.getBoolean("callSplit", false))
    }
    LaunchedEffect(sysAnswered,actor){
        val c=sysAnswered ?: return@LaunchedEffect
        if(live) return@LaunchedEffect
        val room=V2RealCall.roomFor(c,state.chatFriends(actor),{people.getOrElse(it){""}},{state.directRoom(actor,it)})
            ?.takeIf{state.canChat(actor,it)}
        if(room!=null){ V2RealCall.bind(room); call=newCall(room); mini=false }
        else { V2RealCall.answered.value=null; com.example.wristai.ui.TalkPage.open=true; legacy(Tab.TALK.route,0) }
    }
    fun startCall(roomId:Int,video:Boolean=false){
        if(call==null && state.canChat(actor,roomId)){
            call=newCall(roomId,video)
            if(V2RealCall.ready(context))
                V2RealCall.start(context,roomId,state.callRoster(actor,roomId).filter{it!=actor}.map{callPersonName(it)},video)
        }
        mini=false
    }
    fun change(next:V2SimCall){
        val before=call
        call=next
        if(realLive==null || before==null)return
        if(next.muted!=before.muted)V2RealCall.setMuted(context,next.muted)
        if(next.video!=before.video)V2RealCall.setVideo(context,next.video)
        if(next.camera!=before.camera)V2RealCall.setCamera(next.camera)
        if(next.speaker!=before.speaker && !V2RealCall.setSpeaker(context,next.speaker)){
            call=next.copy(speaker=true)
            android.widget.Toast.makeText(context,"這支手機沒有聽筒或耳機可以換，維持擴音".tr,android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    fun endCall(){ V2RealCall.hangUp(); call=null }
    val active=call
    if(active!=null && !state.canChat(actor,active.room)){
        LaunchedEffect(active){endCall()}
        return
    }
    // 視訊接通後（對方開的）通話頁跟著換成視訊
    LaunchedEffect(realLive?.video){ val c=call; val l=realLive; if(c!=null && l!=null && l.room==c.room && l.video!=c.video)call=c.copy(video=l.video,pinned=null,speaker=l.video) }
    val real=realLive?.takeIf{active!=null && it.room==active.room}
    // 接通、語音視訊互切時，照通話頁的「擴音」設定（語音預設聽筒、視訊預設擴音）
    val talkConnected by remember{RemoteTalk.state.map{it.connected}}.collectAsState(false)
    LaunchedEffect(real!=null,talkConnected,realLive?.video){
        val c=call
        if(real!=null && talkConnected && c!=null){ delay(800); if(!V2RealCall.setSpeaker(context,c.speaker))call=call?.copy(speaker=true) }
    }
    val caption=if(active==null)null else if(real!=null)rememberRealCaption(state,actor,active) else rememberCallText(state,actor,active,audio)
    if(active!=null && !mini){
        BackHandler{mini=true}
        CallFullscreen()
        V2CallPage(state,actor,active,::change,::endCall,caption){mini=true}
        return
    }
    val ringing=if(active!=null || live)null else incoming.filter{it.live}.firstNotNullOfOrNull{c->
        V2RealCall.roomFor(c,state.chatFriends(actor),{people.getOrElse(it){""}},{state.directRoom(actor,it)})
            ?.takeIf{state.canChat(actor,it)}?.let{c to it}
    }
    Column(Modifier.fillMaxSize()){
    ringing?.let{(c,room)->
        IncomingCallBar(state.chatTitle(actor,room),c.name,
            answer={ call=newCall(room); mini=false; V2RealCall.answer(context,c,room) },
            decline={ V2RealCall.decline(context,c) })
    }
    // 最小化：語音通話在上方一條「返回通話」；視訊是小浮動視窗（AccountCallOverlay，畫在最上層）
    if(live && acctCall!=null && acctMini && !acctVideo){
        Row(Modifier.fillMaxWidth().background(Paper.navy).touch("resumeAccountCall"){AccountCall.setMini(false)}.padding(12.dp),
            horizontalArrangement=Arrangement.SpaceBetween){
            Label("📞 "+acctCall?.info?.title(AccountStore.contact(context)).orEmpty(),15f,Paper.card,modifier=Modifier.weight(1f),maxLines=1,literal=true)
            Label("返回通話".tr,15f,Paper.card)
        }
    }
    if(active!=null){
        Row(Modifier.fillMaxWidth().background(Paper.navy).touch("resumeCall"){mini=false}.padding(12.dp),
            horizontalArrangement=Arrangement.SpaceBetween){
            Label("📞 "+state.chatTitle(actor,active.room),15f,Paper.card,modifier=Modifier.weight(1f),maxLines=1,literal=true)
            Label("返回通話",15f,Paper.card)
        }
    }
    if(page=="room" || page.startsWith("chat/")){
        val room=if(page=="room")gid else page.substringAfter('/').toIntOrNull()
        if(room==null || !state.canChat(actor,room)){
            LaunchedEffect(page){go("chats",true)}
            return
        }
        key(actor,room){
            V2Chat(state,actor,room,state.chatTitle(actor,room),::save,
                if(groups.find{it.id==room}?.canHost(actor)==true) ({go("launch")}) else null,chatDrafts){target->
                when(target){
                    "say"->go("say")
                    "record"->go("record")
                    "photo"->go("photo")
                    "translate"->go("translate")
                    "back"->back()
                    "contacts"->go(contacts,true)
                    "call"->startCall(room,true)
                    else->go(target,true)
                }
            }
        }
        return
    }
    if (live && liveChat != null) {
        V2LiveChat(liveChat!!, onBack = { liveChat = null }, onCall = { liveChat = null; legacy(Tab.TALK.route, 2) }, onVideo = { liveChat = null; legacy(Tab.TALK.route, 2) }, onBoard = { liveChat = null; go("board") })
        return
    }
    val meetings by MeetingStore.meetings.collectAsState()
    var anyoneHosts by rememberSaveable { mutableStateOf(true) }
    var selectedPins by rememberSaveable { mutableStateOf(listOf(0)) }
    val launchGroup=group?.takeIf {it.canHost(actor)}
    val draftKey="$actor/${launchGroup?.id ?: 0}"
    if(ActivityScreens.parseGroupRoute(page)!=null || page in ActivityScreens.routes || page=="activity" || page=="launch" || page=="grouphome" || (page=="group" && group!=null) || page=="join" || page=="create" || page=="chats" || page=="friends" || page=="groups" || page=="today" || page in DAILY_PAGES || (page=="suggestions" && pending.isEmpty()) || (live && page in listOf("board","bulletin")) || (page=="board" && visible.none {it.board.isNotEmpty() || it.phase==V2Phase.CONFIRMED}) || page=="groupcreate" || page.startsWith("accgroup/") || page.startsWith("accteam/") || page.startsWith("accgroupchat/") || page=="joinGroup" || page=="addFriendLive" || page=="myQrLive" || page=="acctCallPicker" || page=="ringtone" || page=="calllog" || page=="manage" || page.startsWith("manage/") || page=="familysafe" || page.startsWith("familysafe/") || page.startsWith("acctdm/")) {
        V2Today(page,state,actor,::save,detail={
            if(page=="recdetail") RecDetailPage(recId, boardTargets, ::postDaily, ::back)
            else if(page=="foodlog") FoodLogPage(::back,
                targets = boardTargets, post = ::postDaily
            ) { r -> when {
                r.startsWith("detail:") -> legacy(r,0)                                         // 一餐的明細（改份量、刪除）沿用舊頁
                r=="photo" -> go("photo")
                r=="say" -> go("say")
                r=="foodanalysis" -> go("foodanalysis")
            } }
            else if(page=="say") SayPage(::back) { r -> if(r.startsWith("recdetail/")) {recId=r.substringAfter('/');go("recdetail")} }
            else if(page=="translate") TranslatePage(::back) { r -> if(r=="translatesettings") go("translatesettings") }
            else if(page=="translatesettings") TranslateSettingsPage(::back) { r -> go(r) }
            else if(page=="photo") {
                val destinations = if (live) liveBoardGroups() else emptyMap()
                PhotoPage(::back,
                    targets = if (live) destinations.map { it.key to it.value.name } else boardTargets,
                    post = { groupId, text, photos ->
                        if (live) destinations[groupId]?.let { publishBoard(context, it, text, photos) } ?: false
                        else save { postToGroup(groupId, actor, text, System.currentTimeMillis(), photos) }
                    }
                ) { r -> if(r=="foodlog") go("foodlog") else if(r=="food") go("food") }
            }
            else if(page=="foodanalysis") FoodAnalysisPage(::back) { r -> if(r=="foodlog") go("foodlog") }
            else if(page=="record") RecordPage(::back) { r -> if(r.startsWith("recdetail/")) {recId=r.substringAfter('/');go("recdetail")} else go(r) }
            else if(page=="launch") {
                InitiateBody(launchGroup,state.launchDrafts[draftKey],::back) {draft,publish->
                    val ok=save {copy(launchDrafts=launchDrafts+(draftKey to draft))}
                    if(ok && publish) go("launchDetails")
                    ok && !publish
                }
            } else if(page=="grouphome" || page=="group") {
                GroupHomeBody(if(page=="group")group else null,actor,visible) {target->
                    if(target.startsWith("event/")) open(visible.single { it.id==target.substringAfter('/').toInt() })
                    else { if(page=="grouphome" && target=="launch") gid=0;go(target) }
                }
            } else if(page=="join") JoinBody(state.activeInvites(actor,now),actor in state.hikingJoined) {id,accept->
                if(id==null) {
                    if(save {copy(hikingJoined=hikingJoined+actor)}) go("groups",true)
                } else if(save {respond(actor,id,System.currentTimeMillis(),accept)} && accept) {
                    gid=id;go("group",true)
                }
            } else CreateBody(anyoneHosts,{anyoneHosts=it},selectedPins,{ id ->
                selectedPins=if(id in selectedPins) selectedPins-id else selectedPins+id
            }) {go("createDetails")}
        },now=now) { route ->
            if(live && route.startsWith("chatreal/")) liveChat = route.substringAfter('/')
            else if(live && route.startsWith("recdetail/")) { recId=route.substringAfter('/'); go("recdetail") }
            else if(live && route=="legacyContacts") { TalkGroups.chat.value=null; legacy(Tab.TALK.route,0) }
            else if(live && route=="legacyInvites") { TalkGroups.chat.value=null; legacy(Tab.TALK.route,1) }
            else if(route.startsWith("video/"))route.substringAfter('/').toIntOrNull()?.let{startCall(it,true)}
            else if(route.startsWith("voice/"))route.substringAfter('/').toIntOrNull()?.let{startCall(it)}
            else if(route.startsWith("chat/")){
                val room=route.substringAfter('/').toIntOrNull()
                if(room!=null && state.canChat(actor,room)){
                    if(room>0)gid=room
                    go(route)
                }
            }
            else if(route.startsWith("acctdm/") || route.startsWith("accgroupchat/") || route.startsWith("accteam/") || route.startsWith("accgroup/") || route.startsWith("manage/") || route.startsWith("familysafe/")) go(route)
            else if(route.startsWith("group/")) { gid=route.substringAfter('/').toInt();go("group") }
            else if(route.startsWith("event/")) visible.find { it.id==route.substringAfter('/').toInt() }?.let { open(it) }
            else if(ActivityScreens.parseGroupRoute(route)!=null) {                                // 群組常駐頁（例如家庭平安），依登記表
                val (module,id)=ActivityScreens.parseGroupRoute(route)!!
                val target=id ?: ActivityScreens.defaultGroup(state,actor,group?.id)
                if(ActivityScreens.canOpenGroup(state,actor,target,module)) go(ActivityScreens.groupRoute(module,target))
            }
            else when(route) {
                "say" -> go("say")
                "record" -> go("record")
                "photo" -> go("photo")
                "translate" -> go("translate")
                "call" -> legacy(Tab.TALK.route,2)
                in ActivityScreens.routes -> go(route)
                "back" -> back()
                // 通話紀錄、帳號私訊／群組對話沿用目前分頁的返回堆疊（原本落到 else -> go(root=true)，返回會跳回「今天」）
                "calllog", "acctgroupchat", "manage", "familysafe" -> go(route)
                "contacts" -> go(contacts,true)
                "myQr" -> showQr=true
                "friendRequests","create","join","grouphome" -> go(route)
                "group" -> if(group==null) go("groups",true) else go("group")
                "vote" -> {
                    val item=visible.firstOrNull { it.phase==V2Phase.OPEN }
                    if(item==null) go(if(page=="groups") "suggestions" else "all") else {gid=item.group;eid=item.id;go("vote")}
                }
                else -> go(route,true)
            }
        }
        return
    }
    MaterialTheme(colorScheme=V2Look.scheme()) {
        var fan by remember { mutableStateOf(false) }        // 底部中央「大D」→ 開扇形選單（每頁都一樣；不再跳舊「大D」頁）
        BackHandler(fan) { fan = false }
        Column(Modifier.fillMaxSize().background(Paper.ground).themeArt()) {
            Row(Modifier.fillMaxWidth().padding(start=6.dp,end=11.dp,top=6.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically) {   // 跟設計稿 Logo 列同款
                if(page!="today") IconButton({back()}) { Icon(Icons.Default.ArrowBack,"返回".tr,tint=Paper.navy) }
                Row(Modifier.clip(Paper.round(10.dp)).clickable { go("today",true) }.padding(5.dp),verticalAlignment=Alignment.CenterVertically) {
                    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.example.wristai.R.drawable.v2_c1),null,
                        Modifier.size(25.dp).clip(Paper.round(8.dp)))
                    Spacer(Modifier.width(6.dp))
                    Label("藍鵲",13.76f,weight=900)
                    Label("大D",13.76f,Paper.gold,900)
                }
                Spacer(Modifier.weight(1f))
                if(!live) PaperPill("模擬".tr+" · "+people[actor],small=true) {go("account")}
            }
            Spacer(Modifier.fillMaxWidth().height(.76.dp).background(Paper.line))
            if(page=="suggestions" || page=="board") Box(Modifier.padding(horizontal=16.dp)) {
                Choices(listOf("建議","佈告"),if(page=="suggestions") 0 else 1) { go(if(it==0) "suggestions" else "board",true) }
            }
            Box(Modifier.weight(1f)) {
            key(page,actor,eid.takeIf { page=="event" }) {
                val scroll = rememberScrollState()
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
                    verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    @Composable fun Cards(items: List<V2Event>,posts: Boolean=false) {
                        if(items.isEmpty()) Note("目前沒有活動".tr)
                        items.forEach { e ->
                            Panel {
                                Note(ActivityScreens.label(e.module).tr+"  ·  "+LocalDate.ofEpochDay(e.day)+"  ·  "+phases[e.phase.ordinal].tr)
                                Head(e.title)
                                Note(state.group(actor,e.group).name+"  ·  "+e.place)
                                if(posts) e.board.forEach { Note(it) }
                                Act("查看活動") { open(e) }
                            }
                        }
                    }
                    when(page) {
                        "actions" -> {
                            Head("大D".tr)
                            if(!live) Act("發起活動",true) { go("launch") }
                            Act("錄音") {go("record")}
                            Act("翻譯") {go("translate")}
                            Act("通話") {legacy(Tab.TALK.route,2)}
                        }
                        "suggestions" -> {
                            Head("建議".tr+" · "+pending.size)
                            PersonalSuggestions(::go)
                            pending.forEach { p ->
                                Panel {
                                    Head(visible.single { it.id==p.event }.title)
                                    Note("手動草稿，確認後才會發布".tr)
                                    Note(p.text)
                                    if(now<p.expires && visible.any { it.id==p.event && it.version==p.version })
                                        Act("確認發布",true) { save { decide(actor,p,true,System.currentTimeMillis()) } }
                                    else Note("已失效".tr)
                                    Act("不用") { save { decide(actor,p,false,now) } }
                                }
                            }
                            Cards(visible.filter { it.phase==V2Phase.OPEN && actor !in it.votes })
                        }
                        "groupBoard" -> {
                            if(group!=null) state.posts(group.id,actor).forEach { p -> Panel {                // 群組佈告（抽籤揭曉等）
                                Note((if(p.author==0) "大D".tr else people.getOrElse(p.author) {"#${p.author}"})+(if(p.pinned) " · "+"置頂".tr else ""))
                                Text(p.text,color=ink,modifier=Modifier.testTag("groupPost${p.id}"))
                                LocalBoardPhotos(p.photos)
                                if(group.manages(actor)) Act(if(p.pinned) "取消置頂" else "置頂") {save {pinPost(group.id,actor,p.id,!p.pinned)}}
                                if(p.author==actor || group.manages(actor)) Act("刪除") {save {deletePost(group.id,actor,p.id)}}
                            } }
                            if(group!=null) {                                                                     // 佈告欄發文：群組任何成員
                                var text by rememberSaveable(group.id) { mutableStateOf("") }
                                Input("佈告內容",text) {text=it}
                                if(text.isNotBlank()) Act("發布佈告",true) {if(save {postToGroup(group.id,actor,text,System.currentTimeMillis())}) text=""}
                            }
                            Cards(visible.filter { it.group==gid && (it.board.isNotEmpty() || it.phase==V2Phase.CONFIRMED) }.sortedByDescending { it.id },true)
                        }
                        "board" -> Cards(visible.filter { it.board.isNotEmpty() || it.phase==V2Phase.CONFIRMED }.sortedByDescending { it.id },true)
                        "account" -> {
                            Head("切換模擬身分".tr)
                            Note("僅使用本機合成資料".tr)
                            people.drop(1).forEachIndexed { i,name -> Act(name,actor==i+1) {
                                actor=i+1; prefs.edit().putInt("actor",actor).apply()
                                gid=0; eid=0; contacts="groups"; day=today; go("today",true)
                            } }
                        }
                        "friendRequests" -> {
                            targets.forEach { who -> Panel {
                                Head(people[who])
                                when {
                                    state.linked(actor,who) -> Act("對話"){go("chat/"+state.directRoom(actor,who))}
                                    V2Workspace.pair(who,actor) in state.friendRequests -> Act("接受邀請") { save {friend(actor,who,true)} }
                                    V2Workspace.pair(actor,who) in state.friendRequests -> Note("已邀請".tr)
                                    else -> Act("邀請好友") { save {friend(actor,who,false)} }
                                }
                            } }
                            Act("好友") { legacy(Tab.TALK.route,0) }
                            Act("聊天室") {legacy(Tab.TALK.route,1)}
                        }
                        "createDetails" -> V2Create(targets,anyoneHosts) { name,invited,anyone,ai ->
                            val id=state.next
                            if(save { create(actor,name,invited,now,anyone,ai,selectedPins.toSet()) }) {anyoneHosts=true;selectedPins=listOf(0);gid=id; go("group",true)}
                        }
                        "manage" -> group?.let { g ->                                           // 成員與角色（V2_ROLES，W8）
                            Head(g.name)
                            if(g.manages(actor)) Panel {
                                Head("群組設定".tr)
                                Toggle("所有成員可發起活動",g.anyoneHosts) {save {configure(actor,gid,!g.anyoneHosts,g.adminsInvite,g.assistants)}}
                                Toggle("只有管理者能邀請",g.adminsInvite) {save {configure(actor,gid,g.anyoneHosts,!g.adminsInvite,g.assistants)}}
                            }
                            targets.plus(actor).sorted().forEach { who -> Panel {
                                val role=when { who==g.owner -> "群主"; who in g.admins -> "管理者"; who in g.members -> "成員"; else -> "" }
                                Head(people[who]+(if(role.isEmpty()) "" else " · "+role.tr))
                                when {
                                    who==actor -> if(who in g.members) Act("退出群組") {if(save {leave(actor,gid)}) go("groups",true)}
                                    who in g.members -> {
                                        if(actor==g.owner) {
                                            Act(if(who in g.admins) "撤銷管理者" else "設為管理者") {save {setAdmin(actor,gid,who,who !in g.admins)}}
                                            Act("轉移群主") {save {transferOwner(actor,gid,who)}}
                                        }
                                        if(who!=g.owner && (actor==g.owner || (actor in g.admins && who !in g.admins)))
                                            Act("移出群組") {save {remove(actor,gid,who)}}
                                    }
                                    !g.canInvite(actor) -> Note("只有管理者能邀請".tr)
                                    who in g.invited -> Act("撤回邀請") {save {invite(actor,gid,g.invited-who,now)}}
                                    else -> Act("邀請") {save {invite(actor,gid,g.invited+who,now)}}
                                }
                            } }
                        }
                        "all" -> { Head("群組活動".tr); Cards(visible.sortedBy {it.day}) }
                        "launchDetails" -> {
                            val allowed=groups.filter { it.canHost(actor) }
                            if(allowed.isEmpty()) {
                                Act("建立群組") {go("create")}
                                Act("加入群組") {go("join")}
                            } else V2Launch(allowed,gid,actor,today,state.launchDrafts[draftKey]) { action ->
                                val id=state.next
                                if(save(action)) {gid=state.events.first {it.id==id}.group;eid=id;go("event",true)}
                            }
                        }
                        "event","vote","detail","draw" -> event?.let { e ->
                            V2EventPage(page,state,actor,e,now,today,::save,{go(it)},{go(it,true)})
                        }
                        "records" -> {
                            var q by rememberSaveable { mutableStateOf("") }
                            var kind by rememberSaveable { mutableIntStateOf(0) }          // 0 全部、1 錄音、2 飲食
                            Head("記錄".tr)
                            Input(if(live) "搜尋錄音標題" else "搜尋活動、群組、人物或日期",q) {q=it}
                            Choices(listOf("全部","錄音","飲食"),kind) {kind=it}
                            Act("錄音") {go("record")}
                            // 跨類型時間軸：錄音＋飲食一起、依日期分組（新的在上）
                            val mine=meetings.filter { m ->
                                val food=com.example.wristai.FoodLog.isFood(m.id)
                                (kind==0 || (kind==2)==food) &&
                                    (q.isBlank() || m.title.orEmpty().contains(q.trim(),true) ||
                                        (m.nutrition?.meal.orEmpty().contains(q.trim(),true)))
                            }
                            val byDay=mine.groupBy { Instant.ofEpochMilli(it.createdAt).atZone(ZoneId.systemDefault()).toLocalDate() }
                                .toSortedMap(compareByDescending { it })
                            val todayDate=LocalDate.now()
                            if(mine.isEmpty()) Note("這段期間沒有記錄。".tr)
                            byDay.forEach { (d,list) ->
                                ContactTitle(when(d) { todayDate -> "今天".tr; todayDate.minusDays(1) -> "昨天".tr
                                    else -> "${d.monthValue}/${d.dayOfMonth}" }, list.size.toString())
                                list.sortedByDescending { it.createdAt }.forEach { m ->
                                    val food=com.example.wristai.FoodLog.isFood(m.id)
                                    Act((if(food) "🍱 " else "🎙 ")+(m.title ?: m.id)) {
                                        if(food) legacy("detail:"+m.id,0) else {recId=m.id;go("recdetail")}
                                    }
                                }
                            }
                            if(!live) Cards(visible.filter { e ->
                                listOf(e.title,e.place,state.group(actor,e.group).name,LocalDate.ofEpochDay(e.day).toString(),
                                    e.going.joinToString {people[it]}).any {it.contains(q,true)}
                            })
                            if(!live) state.meals.filter {it.owner==actor && it.title.contains(q,true)}.forEach { meal ->
                                Act(meal.title+" · "+LocalDate.ofEpochDay(meal.day)) {day=meal.day;go("food")}
                            }
                            // A22：已封存的活動團（好友頁不列，進記錄；出席／費用／照片都保留）
                            if (live) {
                                val acc0 = com.example.wristai.AccountStore.contact(context)
                                var teamTick by remember { mutableIntStateOf(0) }
                                LaunchedEffect(teamTick) { if (acc0 != null) AccountGroupsStore.refresh(context) }
                                val sealed = if (acc0 != null) AccountGroupsStore.archived(acc0).filter { g ->
                                    q.isBlank() || g.name.contains(q.trim(), true)
                                } else emptyList()
                                if (sealed.isNotEmpty()) {
                                    ContactTitle("已封存的活動團".tr, "{0} 個".trf(sealed.size))
                                    sealed.forEach { g ->
                                        Act("🎯 " + g.name.ifBlank { "活動團".tr } + " · " + "已封存".tr + " · " + "{0} 人".trf(g.members.size)) { go("accteam/" + g.id) }
                                    }
                                }
                            }
                            Act("本週飲食週報") {go("foodanalysis")}
                            Act("整批備份與還原") {legacy("files",2)}
                        }
                        "food" -> FoodHomePage(::back, {go(it)}) { id -> legacy("detail:"+id,0) }
                        "foodsettings" -> FoodSettingsPage(::back) { go(it) }
                        else -> V2Me(page,state,actor,::save,{go(it)},{user=true},legacy,storage)
                    }
                }
            }
            if (fan) V2Fan({ fan = false }) { fan = false; go(it) }
            }
            val mePages=setOf("me","profile","theme","stickers","symbol","watch","car","languages","assistants","models","aistate","sensors","plan",
                "notifications","privacy","accountdata","elder","uilang","support","tips")
            val activeTab=when {                                                              // 左1 首頁0／左2 聊天1／大D2／記錄3／我的4
                page in listOf("today","suggest","suggestions","board") -> 0
                page in listOf("chats","friends","groups") -> 1
                page=="records" -> 3
                page in mePages -> 4
                else -> -1
            }
            PaperTabs(fan, activeTab, center=page in FOOD_PAGES) { r ->                   // 跟設計稿同一條藍鵲分頁列（飲食相關頁亮中央大D金圈）
                if (r == "actions") fan = !fan
                else { fan = false; go(if (r == "contacts") contacts else r, true) }
            }
        }
    }
}
}
