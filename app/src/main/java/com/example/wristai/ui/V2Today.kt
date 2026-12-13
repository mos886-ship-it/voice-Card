package com.example.wristai.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.wristai.R
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.TodayCard
import com.example.voiceai.talkcore.V2Workspace
import com.example.voiceai.talkcore.todayCards

@Composable private fun Tile(label:String,title:String,summary:String,color:Color,frame:Color,
                             modifier:Modifier=Modifier,wide:Boolean=false,board:Boolean=false) {
    val shape=Paper.round(14.dp)
    val edge=if(wide) 2.dp else 1.14.dp
    Column(modifier.shadow(2.dp,shape,ambientColor=Paper.navy.copy(.25f),spotColor=Paper.navy.copy(.25f))
        .background(if(wide) Paper.cream else Paper.card,shape).border(edge,frame,shape)
        .padding(horizontal=13.dp+edge,vertical=10.35.dp+edge)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            if(board) {Bird(R.raw.v2_bulletin_board,20f);Spacer(Modifier.width(3.dp))}
            Label(label,11.84f,color,900,19.54f,spacing=.06f)
        }
        Spacer(Modifier.height(1.dp))
        Label(title,15.68f,line=21.95f,spacing=.01f)
        Label(summary,13.12f,Paper.muted,400,19.02f)
    }
}

/**
 * 今天頁。cards＝各活動模組給的卡片（talkcore todayCards）；有卡片時「今日最重要」、「群組找你」改顯示真活動，
 * 沒有任何活動卡片時維持設計稿樣本（視覺驗收比對的畫面）。
 */
@Composable internal fun TodayBody(remaining:Int,confirm:Int,voted:Boolean,cards:List<TodayCard> = emptyList(),
                                   groupName:(Int)->String = {""},open:(String)->Unit) {
    val shown=cards.mapNotNull { c -> cardText(c.card)?.let { c to it } }
    val urgent=shown.filter { it.first.card.urgent }
    val events=shown.groupBy { it.first.event to it.first.group }.values.toList()
    /** 點卡片去哪：活動卡進活動頁；群組常駐模組卡（家庭平安）進該模組在群組下的頁面。 */
    fun target(c:TodayCard)=c.event?.let { "event/$it" }
        ?: ActivityScreens.groupRoutes[c.card.module]?.replace(":id",c.group.toString()) ?: "group/${c.group}"
    val shape=Paper.round(18.dp)
    val scroll=rememberScrollState()
    Column(Modifier.fillMaxSize().testTag("todayBody").verticalScroll(scroll)
        .padding(start=18.dp,end=18.dp,top=10.dp,bottom=18.dp)) {
        Row(Modifier.fillMaxWidth().shadow(3.dp,shape).background(Paper.card,shape)
            .border(1.15.dp,Paper.goldFrame,shape).padding(horizontal=13.dp,vertical=11.25.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Image(painterResource(R.drawable.v2_c1),null,Modifier.size(40.dp).clip(Paper.round(12.dp))
                .border(1.dp,Paper.line,Paper.round(12.dp)))
            Spacer(Modifier.width(10.dp))
            Column {
                Label("早安，今天重點在這裡",16.32f,line=26.93f)
                Label("今天只秀重點 · 建議與佈告在 Logo 行右邊",14.08f,Paper.muted,400,26.4f,spacing=.018f)
            }
        }
        Spacer(Modifier.height(9.7.dp))
        val top=urgent.firstOrNull()
        if(top!=null) Tile("今日最重要",top.first.title,top.second,Paper.gold,Paper.goldFrame,
            Modifier.fillMaxWidth().touch("todayTop") {open(target(top.first))},wide=true)
        else Tile("今日最重要","下午 3 點陪媽媽回診","提早 40 分鐘出門 · 藥袋照片在記錄裡 · 家庭群已同步",
            Paper.gold,Paper.goldFrame,Modifier.fillMaxWidth(),wide=true)
        Spacer(Modifier.height(9.dp))
        Row(Modifier.height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            Tile("💡 建議","$remaining 個等你確認",when {
                remaining==0 -> "都處理完了，今天很清爽"
                confirm==0 -> "生活與群組提醒，有空再看"
                else -> "$confirm 個要你確認，其餘是生活與群組提醒"
            },Paper.red,Paper.redFrame,
                Modifier.weight(1f).fillMaxHeight().touch("todaySuggest") {open("suggestions")})
            Tile("佈告","3 則新貼文","媽媽的牛肉麵、登山團活動照片",Paper.blue,Paper.blueFrame,
                Modifier.weight(1f).fillMaxHeight().touch("todayBoard") {open("board")},board=true)
        }
        Spacer(Modifier.height(9.dp))
        Row(Modifier.height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            Tile("🍱 飲食","已記 2 餐 · 約 1,200 大卡","目標 1,800，晚餐還沒記，拍一張就好",Paper.green,
                Paper.greenFrame,Modifier.weight(1f).fillMaxHeight().touch("todayFood") {open("food")})
            if(shown.isNotEmpty()) Tile("👥 群組找你",
                if(urgent.isNotEmpty()) "{0} 件活動要你處理".trf(urgent.size) else "{0} 則活動動態".trf(events.size),
                shown.first().second,Paper.blue,Paper.blueFrame,
                Modifier.weight(1f).fillMaxHeight().touch("todayGroups") {open(target(shown.first().first))})
            else Tile("👥 群組找你","2 件待確認 · 1 個投票",if(voted) "你已回覆，結果週五公布後貼佈告欄" else "老朋友聚餐投票週五截止，還差你一票",Paper.blue,
                Paper.blueFrame,Modifier.weight(1f).fillMaxHeight())
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            listOf("🎙 說一聲","📷 拍一張").forEachIndexed { i,label ->
                Column(Modifier.weight(1f).background(if(i==0) Paper.navy else Paper.gold,Paper.round(16.dp))
                    .touch(label) {open(if(i==0) "say" else "photo")}.padding(12.dp),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Label(label,16f,Paper.card,900,23f)
                    Spacer(Modifier.height(1.5.dp))
                    Label(if(i==0) "語音記飲食／待辦" else "拍照辨識熱量營養",12.48f,Paper.card.copy(.85f),500,18f)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().shadow(2.dp,shape).background(Paper.card,shape)
            .border(1.15.dp,Paper.line,shape).padding(16.dp)) {
            Label("群組找你",line=26.4f)
            Spacer(Modifier.height(6.dp))
            if(events.isNotEmpty()) events.take(5).forEachIndexed { i,rows ->
                val c=rows.first().first
                if(i>0) Spacer(Modifier.fillMaxWidth().height(.76.dp).background(Paper.line))
                Row(Modifier.fillMaxWidth().touch(c.event?.let { "todayEvent$it" } ?: "todayGroup${c.group}") {open(target(c))}
                    .padding(horizontal=2.dp,vertical=11.8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).background(listOf(Paper.blue,Paper.green,Paper.red)[i%3],Paper.round(14.dp)),
                        contentAlignment=Alignment.Center) {Label(groupName(c.group).take(1),16f,Paper.card,900)}
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Label(c.title,line=21.6f)
                        rows.take(2).forEach { Label(it.second,13.6f,Paper.muted,400,19.04f) }
                    }
                    if(rows.any { it.first.card.urgent }) CountDot(rows.count { it.first.card.urgent },24)
                }
            } else {
            val lines=listOf("週日晚餐 6 人已確認，還差你","集合時間改 7:30，待你確認",if(voted) "週五 18:00 截止 · 還差 2 人未投" else "週五 18:00 截止 · 還差 3 人未投")
            listOf("我們這一家","週六登山團","老朋友聚餐 · 投票中").forEachIndexed { i,title ->
                if(i>0) Spacer(Modifier.fillMaxWidth().height(.76.dp).background(Paper.line))
                Row(Modifier.fillMaxWidth().then(if(i==2) Modifier.touch("todayVote") {open("vote")} else Modifier)
                    .padding(horizontal=2.dp,vertical=11.8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).background(listOf(Paper.blue,Paper.green,Paper.red)[i],Paper.round(14.dp)),
                        contentAlignment=Alignment.Center) {Label(listOf("家","山","友")[i],16f,Paper.card,900)}
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Label(title,line=21.6f)
                        Label(lines[i],13.6f,Paper.muted,400,19.04f)
                    }
                    CountDot(1,24)
                }
            }
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().heightIn(min=56.dp).background(Paper.navy,Paper.round(16.dp))
            .touch("familyCall") {open("call")},contentAlignment=Alignment.Center) {
            Label("📞 一鍵打給家人（即時翻譯）",16.32f,Paper.card,900)
        }
    }
}

@Composable internal fun PaperTabs(fan:Boolean,active:Int,open:(String)->Unit) {
    val icons=listOf(R.raw.v2_contacts,R.raw.v2_records,R.raw.v2_center,R.raw.v2_food,R.raw.v2_mine)
    val routes=listOf("contacts","records","actions","food","me")
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.line))
    Row(Modifier.fillMaxWidth().background(Paper.card).padding(start=10.dp,end=10.dp,top=8.dp,bottom=10.dp)) {
        listOf("聯絡人","記錄","大D","飲食","我的").forEachIndexed { i,label ->
            if(i==2) {
                Column(Modifier.width(72.dp).height(71.dp).touch("nav2") {open("actions")},
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Box(Modifier.offset(y=(-15).dp).size(62.dp),
                        contentAlignment=Alignment.Center) {
                            if(fan) Box(Modifier.requiredSize(68.dp).border(3.dp,Paper.gold,CircleShape))
                            Box(Modifier.size(62.dp).shadow(12.dp,CircleShape).background(Paper.sel,CircleShape)
                                .border(4.dp,Paper.card,CircleShape),contentAlignment=Alignment.Center) {
                                Bird(icons[i],56f)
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
                if(i==0) Box(Modifier.offset(x=16.dp)) {CountDot(5,20)}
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
    Column(Modifier.fillMaxSize().background(Paper.ground).themeArt()) {
        Box(Modifier.weight(1f)) {
            Column {
                LogoRow(when(page){"today"->0;"board","bulletin"->2;"suggest","suggestions"->1;else->-1},state.remaining(actor),if(dashboard)team else null,{team=it},open)
                Box(Modifier.weight(1f)) {
                    if(screen!=null) screen.first.dashboard!!(team,{team=it},still,open)
                    else if(page=="today") TodayBody(state.remaining(actor),state.confirmations(actor),state.resolved(actor,1),
                        state.todayCards(actor,now),{g -> state.groups.find { it.id==g }?.name ?: ""},open)
                    else if(page=="activity") samples.SaveableStateProvider("activity"){ ActivityBody({open("back")},open) }
                    else if(page=="launch" || page=="initiate") {if(detail!=null) detail() else InitiateBody(null,null,{}){_,_->false}}
                    else if(page=="group" || page=="grouphome") {if(detail!=null) detail() else GroupHomeBody(null,actor,emptyList(),open)}
                    else if(page=="join") {if(detail!=null) detail() else JoinBody(emptyList(),false){_,_->}}
                    else if(page=="create") {if(detail!=null) detail() else CreateBody(true,{},listOf(0),{}){}}
                    else if(page=="chats" || page=="chat") ChatsBody(state,actor,save,open)
                    else if(page=="friends") FriendsBody(state,actor,save,open)
                    else if(page=="groups") GroupsBody(state,actor,save,open)
                    else if(page=="board" || page=="bulletin") BulletinBody(state,actor,save,open)
                    else SuggestionsBody(state,actor,save,open)
                }
            }
            if(fan) V2Fan({fan=false}) {fan=false;open(it)}
        }
        PaperTabs(fan,if(dashboard || page in listOf("groups","friends","chats","chat","create","join","grouphome","group","launch","initiate","activity")) 0 else -1) { if(it=="actions") fan=!fan else {fan=false;open(it)} }
    }
}
