package com.example.wristai.ui
import androidx.compose.animation.AnimatedContent

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.wristai.R
import com.example.voiceai.shared.trf
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.TodayCard
import com.example.voiceai.talkcore.V2Workspace
import com.example.voiceai.talkcore.todayCards

/** 安靜清單的一列：小標＋一句話＋淡淡的說明，沒有紅徽章。 */
@Composable internal fun QuietRow(kicker:String,title:String,summary:String,tag:String,board:Boolean=false,click:(()->Unit)?) {
    Row(Modifier.fillMaxWidth().then(if(click!=null) Modifier.touch(tag,click) else Modifier.testTag(tag))
        .padding(horizontal=4.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                if(board) {Bird(R.raw.v2_bulletin_board,17f);Spacer(Modifier.width(3.dp))}
                Label(kicker,12.48f,Paper.muted,900,18f,spacing=.04f)
                Spacer(Modifier.width(8.dp))
                Label(title,15.04f,Paper.navy,700,21f)
            }
            Label(summary,13.12f,Paper.muted,400,19f)
        }
        if(click!=null) Label("›",20f,Paper.muted,400,22f,literal=true)
    }
}

/**
 * 今天頁：一眼一件事（使用者 2026-12-14 稿）。頭像＋問候一句話＋今天最重要的一件事（柔和淺藍大卡，跟背景只差半階，
 * 帶一顆「看回診準備」），建議／佈告／飲食／投票收成一張安靜清單「有空再看就好」。不擠、不重複、內容裡沒有紅徽章
 * （Logo 行與底欄的件數照稿保留）。
 * cards＝各活動模組給的卡片（talkcore todayCards）：急件放大卡，其餘進清單（取代投票範例列）；
 * 沒有任何活動卡片時維持設計稿樣本。
 */
@Composable internal fun TodayBody(remaining:Int,confirm:Int,voted:Boolean,cards:List<TodayCard> = emptyList(),
                                   groupName:(Int)->String = {""},name:String="",hour:Int=-1,open:(String)->Unit) {
    val shown=cards.mapNotNull { c -> cardText(c.card)?.let { c to it } }
    val top=shown.firstOrNull { it.first.card.urgent }
    /** 點卡片去哪：活動卡進活動頁；群組常駐模組卡（家庭平安）進該模組在群組下的頁面。 */
    fun target(c:TodayCard)=c.event?.let { "event/$it" }
        ?: ActivityScreens.groupRoutes[c.card.module]?.replace(":id",c.group.toString()) ?: "group/${c.group}"
    val rest=shown.filter { it!==top }.groupBy { it.first.event to it.first.group }.values.toList()   // 大卡那張不再列一次
    val h=if(hour>=0) hour else java.time.LocalTime.now().hour
    // 2026-12-19 飲食列改真資料：手機上今天的飲食記錄（FoodLog）合計與未記的餐
    val foodMeetings by com.example.wristai.MeetingStore.meetings.collectAsState()
    val todayZone=java.time.ZoneId.systemDefault(); val todayDate=java.time.LocalDate.now()
    val todayFood=foodMeetings.filter { com.example.wristai.FoodLog.isFood(it.id) && it.status==com.example.wristai.MeetingStatus.DONE && it.nutrition!=null &&
        java.time.Instant.ofEpochMilli(it.createdAt).atZone(todayZone).toLocalDate()==todayDate }
    val todayKcal=todayFood.sumOf { it.nutrition?.kcal ?: 0 }
    val todaySlots=todayFood.map { slot(it) }.toSet()
    val missingMeal=(1..3).firstOrNull { it !in todaySlots }
    Column(Modifier.fillMaxSize().testTag("todayBody").verticalScroll(rememberScrollState())
        .padding(start=20.dp,end=20.dp,top=22.dp,bottom=24.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {                                    // 使用者 2026-12-14 稿：頭像＋問候一句
            Image(painterResource(R.drawable.v2_c1),null,Modifier.size(56.dp).clip(Paper.round(16.dp))
                .border(1.dp,Paper.line,Paper.round(16.dp)))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Label((if(h<11) "早安，{0}" else if(h<18) "午安，{0}" else "晚安，{0}").trf(name.ifBlank { "Dylan" }),30f,Paper.navy,700,40f,
                    serif=true,modifier=Modifier.testTag("todayGreeting"))
                Label("今天只有一件事要留意，\n其他大D都幫你收好了。",17f,Paper.second,400,30f)   // 稿上在「留意，」換行
            }
        }
        Spacer(Modifier.height(18.dp))
        val shape=Paper.round(22.dp)
        val go={ if(top!=null) open(target(top.first)) else open(ActivityScreens.todaySample) }   // 範例：回診儀表頁
        Column(Modifier.fillMaxWidth().clip(shape).background(V2Look.t.tagBlue,shape)
            .border(1.dp,Paper.blueFrame.copy(alpha=.35f),shape).touch("todayTop",go)
            .padding(horizontal=24.dp,vertical=26.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Label("今天最重要",16.5f,Paper.blue,900,24f,spacing=.04f)
                if(top==null) Label("  ·  "+"下午 3:00".tr,16.5f,Paper.blue,900,24f,literal=true)
            }
            Spacer(Modifier.height(10.dp))
            Label(top?.first?.title ?: "陪媽媽回診",30f,Paper.navy,700,40f,serif=true)
            Spacer(Modifier.height(8.dp))
            Label(top?.second ?: "2:20 出門就好。藥袋照片已備好，家庭群也同步了，不用再確認。",16.5f,Paper.second,400,31f)
            Spacer(Modifier.height(18.dp))
            Box(Modifier.heightIn(min=56.dp).clip(Paper.pill).background(Paper.card,Paper.pill)
                .border(1.5.dp,Paper.blueFrame.copy(alpha=.45f),Paper.pill).touch("todayOpen",go)
                .padding(horizontal=28.dp),contentAlignment=Alignment.Center) {
                Label(if(top==null) "看回診準備" else "看詳情",18f,Paper.navy,900,24f)
            }
        }
        Spacer(Modifier.height(30.dp))
        Label("有空再看就好",14.08f,Paper.muted,700,20f,modifier=Modifier.padding(start=4.dp).testTag("todayQuiet"))
        Spacer(Modifier.height(4.dp))
        Column(Modifier.fillMaxWidth()) {
            var first=true
            @Composable fun line() { if(!first) Spacer(Modifier.fillMaxWidth().height(.76.dp).background(Paper.line)); first=false }
            line(); QuietRow("🔔 " + "別忘了".tr,if(remaining==0) "都處理完了" else "{0} 個等你確認".trf(remaining),when {
                remaining==0 -> "今天很清爽"
                confirm==0 -> "生活與群組提醒，有空再看"
                else -> "{0} 個要你確認，其餘是生活與群組提醒".trf(confirm)
            },"todaySuggest") {open("suggestions")}
            line(); QuietRow("EMA","3 則新貼文","媽媽的牛肉麵、登山團活動照片","todayBoard",board=true) {open("board")}
            line(); QuietRow("🍱 飲食", if(todayFood.isEmpty()) "今天還沒記" else "已記 {0} 餐 · 約 {1} 大卡".trf(todayFood.size,"%,d".format(todayKcal)),
                when { todayFood.isEmpty() -> "拍一張或說一句就好" ; missingMeal==1 -> "早餐還沒記，補一下就好" ; missingMeal==2 -> "午餐還沒記，拍一張就好" ; missingMeal==3 -> "晚餐還沒記，拍一張就好" ; else -> "三餐都記好了" },"todayFood") {open("food")}
            if(rest.isNotEmpty()) rest.take(4).forEach { rows ->
                val c=rows.first().first
                line(); QuietRow(if(c.event!=null) "🗳 活動" else "👥 "+groupName(c.group),c.title,rows.first().second,
                    c.event?.let { "todayEvent$it" } ?: "todayGroup${c.group}") {open(target(c))}
            } else if(shown.isEmpty()) {
                line(); QuietRow("🗳 投票","老朋友聚餐 · 投票中",if(voted) "你已回覆，結果週五公布後貼佈告欄" else "週五 18:00 截止，還差你一票","todayVote") {open("vote")}
            }
        }
    }
}

@Composable internal fun PaperTabs(fan:Boolean,active:Int,soft:Boolean=false,center:Boolean=false,open:(String)->Unit) {
    // 2026-12-18 導航調整：左1 首頁／左2 聊天／中央大D／右2 記錄／右1 我的；飲食移到扇形，不在底欄。
    val icons=listOf(R.raw.v2_home,R.raw.v2_contacts,R.raw.v2_center,R.raw.v2_records,R.raw.v2_mine)
    val routes=listOf("today","contacts","actions","records","me")
    Spacer(Modifier.fillMaxWidth().height(if(soft) Daily.hair else 1.dp).background(if(soft) Daily.line else Paper.line))   // soft＝補齊 8 頁的低反差
    Row(Modifier.fillMaxWidth().background(if(soft) Daily.card else Paper.card).padding(start=10.dp,end=10.dp,top=8.dp,bottom=10.dp)) {
        listOf("Home","聊天","大D","記錄","我的").forEachIndexed { i,label ->
            if(i==2) {
                Column(Modifier.width(72.dp).height(71.dp).touch("nav2") {open("actions")},
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Box(Modifier.offset(y=(-15).dp).size(62.dp),
                        contentAlignment=Alignment.Center) {
                            if(fan || center) Box(Modifier.requiredSize(68.dp).border(3.dp,Paper.gold,CircleShape))   // 扇形打開，或人在飲食相關頁（亮金圈表示所在位置）
                            Box(Modifier.size(62.dp).shadow(12.dp,CircleShape).background(Paper.sel,CircleShape)
                                .border(4.dp,Paper.card,CircleShape),contentAlignment=Alignment.Center) {
                                AnimatedDylan(56f)
                            }
                            if(fan) Box(Modifier.align(Alignment.TopEnd).offset(1.dp,(-1).dp).size(27.dp)
                                .background(Paper.red,CircleShape).border(2.dp,Paper.card,CircleShape),
                                contentAlignment=Alignment.Center) {Label("✕",11.52f,Paper.card,900)}
                        }
                    Label(label,12.48f,Paper.navy,900,20.59f,Modifier.offset(y=(-6).dp).requiredHeight(21.dp))
                }
            } else Box(Modifier.weight(1f).heightIn(min=71.dp).touch("nav$i") {open(routes[i])},
                contentAlignment=Alignment.TopCenter) {
                Column(Modifier.padding(top=5.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Box(Modifier.graphicsLayer { if(i==active){translationY=-3.dp.toPx();scaleX=1.16f;scaleY=1.16f} }) { Bird(icons[i],38f,i!=active) }
                    Spacer(Modifier.height(1.5.dp))
                    Label(label,15.2f,if(i==active) Paper.navy else Paper.second,900,22f)
                }
                if(i==1) { val n=if(LocalV2Live.current) liveUnread() else 5                       // 未讀徽章跟著「聊天」（正式版：真的未讀）
                    if(n>0) Box(Modifier.offset(x=16.dp)) {CountDot(n,20)} }
            }
        }
    }
}

@Composable internal fun V2Today(page:String="today",state:V2Workspace=V2Workspace(),actor:Int=1,
                                save:V2Save={false},detail:@Composable (() -> Unit)?=null,still:Boolean=false,
                                now:Long=0L,open:(String)->Unit) {
    ActivityScreens.parseGroupRoute(page)?.let { (module,id) ->                       // 群組常駐頁，依登記表
        val group=id ?: ActivityScreens.defaultGroup(state,actor,null)
        if(ActivityScreens.canOpenGroup(state,actor,group,module)) {
            ActivityScreens.groupPages.getValue(module)(state,actor,save,group,open)
            return
        }
    }
    val samples=androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val screen=ActivityScreens.forRoute(page)
    val dashboard=screen!=null
    var team by androidx.compose.runtime.saveable.rememberSaveable(page) {mutableStateOf(screen?.second==true)}
    var fan by remember {mutableStateOf(false)}
    androidx.activity.compose.BackHandler(fan) {fan=false}
    // 2026-12-20 Dylan：主頁四大頁（Home／聊天／記錄／我的）左右滑換頁
    val swipeTargets = listOf("today", "chats", "records", "me")
    val meRoutes = setOf("me","profile","theme","stickers","symbol","watch","car","languages","assistants","models","aistate","sensors","plan",
        "notifications","privacy","accountdata","elder","uilang","support","tips")
    val swipeIdx = when (page) { "today" -> 0; "chats" -> 1; "records" -> 2; in meRoutes -> 3; else -> -1 }
    val swipeMod = if (swipeIdx >= 0) Modifier.pointerInput(page) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = {
                val n = swipeTargets.size
                if (total <= -160f) open(swipeTargets[(swipeIdx + 1) % n])
                else if (total >= 160f) open(swipeTargets[(swipeIdx + n - 1) % n])
                total = 0f
            },
            onDragCancel = { total = 0f },
            onHorizontalDrag = { _, drag -> total += drag }
        )
    } else Modifier
    Column(Modifier.fillMaxSize().background(Paper.ground).themeArt()) {
        Box(Modifier.weight(1f)) {
            Column {
                // 畫面 19：深度頁時 Logo 行右邊換成單人／群組切換（聚餐深度頁真資料已接；只換內容不跳頁）
                val deepDinnerPage = LocalV2Live.current && Regex("^(accgroup|accteam)/[^/]+/event/[^/]+/deep/dinner$").matches(page)
                val deepHikePage = LocalV2Live.current && Regex("^(accgroup|accteam)/[^/]+/event/[^/]+/deep/hiking$").matches(page)
                // 2026-12-20 Dylan：正式版「今天／建議／EMA」頁去掉第一行 Logo 列；建議與 EMA 移到「今天最重要」旁
                if (!(LocalV2Live.current && page in listOf("today", "suggestions", "board", "chats", "chat", "friends", "groups")))
                    LogoRow(when(page){"suggest","suggestions"->0;"board","bulletin"->1;else->-1},state.remaining(actor),
                        if(dashboard) team else if(deepDinnerPage) DeepDinnerUi.group else if(deepHikePage) DeepHikeUi.group else null,
                        { v -> if(deepDinnerPage) DeepDinnerUi.group = v else if(deepHikePage) DeepHikeUi.group = v else team = v }, open, soft=page in DAILY_PAGES)
                AnimatedContent(targetState = page, modifier = Modifier.weight(1f).then(swipeMod),
                    transitionSpec = { pageTurnSpec(initialState, targetState) }, label = "pageTurnToday") { p ->
                    val page = p
                    val live=LocalV2Live.current
                    if(live && page=="groupcreate") LiveGroupCreate(open)
                    else if(live && page=="joinGroup") LiveJoinGroup(open)
                    else if(live && page=="addFriendLive") LiveAddFriend(open)
                    else if(live && page=="myQrLive") LiveMyQr(open)
                    else if(live && page.startsWith("accgroup/") && page.endsWith("/eventcreate")) {
                        val gid = page.removePrefix("accgroup/").removeSuffix("/eventcreate")
                        LiveEventCreate(gid) { eid -> open(if (eid.isBlank()) "accgroup/$gid" else "accgroup/$gid/event/$eid") }
                    }
                    else if(live && Regex("^(accgroup|accteam)/[^/]+/event/[^/]+/deep/[a-z]+$").matches(page)) {
                        val parts = page.split("/")
                        LiveEventDeep(parts[1], parts[3], parts[5], onBack = { open("back") }, onOpen = { open(it) })
                    }
                    else if(live && Regex("^(accgroup|accteam)/[^/]+/event/[^/]+$").matches(page)) {
                        val parts = page.split("/")
                        val gid = parts[1]; val eid = parts[3]
                        LiveEventDetail(gid, eid, onBack = { open("back") }, onChat = { open("accgroupchat/$gid") }, onTeam = { ng -> open("accteam/$ng") }, onOpen = { open(it) })
                    }
                    else if(live && page.startsWith("accgroup/")) LiveGroupHome(page.substringAfter('/'), open)
                    else if(live && page.startsWith("accteam/")) LiveTeamHome(page.substringAfter('/'), open)
                    else if(live && page.startsWith("accgroupchat/")) {
                        val acc = com.example.wristai.AccountStore.contact(androidx.compose.ui.platform.LocalContext.current)
                        if (acc != null) AccountConversation(acc, "", { open("back") }, gid = page.substringAfter('/'), openRoute = { open(it) })
                    }
                    else if(live && page.startsWith("acctdm/")) {
                        val acc = com.example.wristai.AccountStore.contact(androidx.compose.ui.platform.LocalContext.current)
                        val peer0 = page.removePrefix("acctdm/")
                        if (acc != null && peer0.isNotBlank()) AccountConversation(acc, peer0, { open("back") }, openRoute = { open(it) })
                    }
                    else if(live && page=="calllog") LiveCallLog(open, back = { open("back") })
                    else if(live && (page=="familysafe" || page.startsWith("familysafe/"))) {
                        val g = page.substringAfter("/", "")
                        LiveFamilySafety(if (g.isBlank()) null else g) { open("back") }
                    }
                    else if(live && (page=="manage" || page.startsWith("manage/"))) {
                        val t = when(page.substringAfter("/", "")) {"group" -> 1; "team" -> 2; else -> 0}
                        LiveManage(open, t)
                    }
                    else if(live && page=="today") LiveTodayBody(open)
                    else if(live && page in listOf("chats","chat","friends","groups")) LiveChatsBody(page, open)
                    else if(live && page=="acctCallPicker") LiveAccountCallPicker()
                    else if(page=="ringtone") LiveSoundSettings { open("me") }
                    else if(live && page in listOf("suggest","suggestions")) PersonalPage(open)
                    else if(live && page in listOf("board","bulletin")) BulletinPage(open)
                    else if(screen!=null) screen.first.dashboard!!(team,{team=it},still,open)
                    else if(page=="today") TodayBody(state.remaining(actor),state.confirmations(actor),state.resolved(actor,1),
                        state.todayCards(actor,now),{g -> state.groups.find { it.id==g }?.name ?: ""},people.getOrElse(actor){""},open=open)
                    else if(page=="activity") samples.SaveableStateProvider("activity"){ ActivityBody({open("back")},open) }
                    else if(page=="launch" || page=="initiate") {if(detail!=null) detail() else InitiateBody(null,null,{}){_,_->false}}
                    else if(page=="group" || page=="grouphome") {if(detail!=null) detail() else GroupHomeBody(null,actor,emptyList(),open)}
                    else if(page=="join") {if(detail!=null) detail() else JoinBody(emptyList(),false){_,_->}}
                    else if(page=="create") {if(detail!=null) detail() else CreateBody(true,{},listOf(0),{}){}}
                    else if(page=="chats" || page=="chat") ChatsBody(state,actor,save,open)
                    else if(page=="friends") FriendsBody(state,actor,save,open)
                    else if(page=="groups") GroupsBody(state,actor,save,open)
                    else if(page=="board" || page=="bulletin") BulletinBody(state,actor,save,open)
                    else if(page in DAILY_PAGES) {if(detail!=null) detail()}     // 補齊 8 頁（日常低反差），內容由 V2Shell 給
                    else SuggestionsBody(state,actor,save,open)
                }
            }
            if(fan) V2Fan({fan=false}) {fan=false;open(it)}
        }
        val activeTab=when {
            page in DAILY_PAGES -> DAILY_TAB.getValue(page)
            page in listOf("today","suggest","suggestions","board","bulletin") -> 0        // 左1 首頁（今天／建議／佈告）
            dashboard || page in listOf("groups","friends","chats","chat","create","join","grouphome","group","launch","initiate","activity","groupcreate") || page=="joinGroup" || page.startsWith("accgroup/") || page.startsWith("accteam/") || page.startsWith("accgroupchat/") -> 1   // 左2 聊天
            else -> -1
        }
        PaperTabs(fan,activeTab,soft=page in DAILY_PAGES,center=page in FOOD_PAGES) { if(it=="actions") fan=!fan else {fan=false;open(it)} }
    }
}

/** 補齊 8 頁的路由，與各頁在分頁列亮哪一格（3＝記錄、1＝聊天、4＝我的、-1＝不亮：飲食相關頁改亮中央大D金圈／扇形選單進來的）。 */
internal val DAILY_TAB=mapOf("recdetail" to 3,"record" to 3,"say" to 3,"translate" to 1,"translatesettings" to 4,
    "foodlog" to -1,"foodanalysis" to -1,"photo" to -1)
/** 飲食相關頁：底欄中央大D亮金圈表示所在位置。 */
internal val FOOD_PAGES get()=setOf("food","foodsettings","foodlog","foodanalysis","photo")
internal val DAILY_PAGES get()=DAILY_TAB.keys
