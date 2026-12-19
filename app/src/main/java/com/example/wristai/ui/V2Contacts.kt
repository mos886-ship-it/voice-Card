package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import com.example.voiceai.talkcore.V2Workspace
import com.example.voiceai.shared.tr
import com.example.wristai.R

@Composable internal fun EveryoneTabs(active:Int,invitations:Int,open:(String)->Unit,unread:Int) {
    // 2026-12-18 23:37 定案：聊天改兩個分頁「對話（前）｜好友」，原群組分頁移除（群組併進好友）
    Row(Modifier.fillMaxWidth().background(Paper.inset,CircleShape).border(1.14.dp,Paper.darkLine,CircleShape)
        .padding(6.dp),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        listOf("對話","好友").forEachIndexed { i,label ->
            Row(Modifier.weight(1f).heightIn(min=46.dp).then(if(i==active)
                Modifier.shadow(4.dp,CircleShape).background(Paper.navy,CircleShape) else Modifier)
                .touch(label){open(listOf("chats","friends")[i])},
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp,Alignment.CenterHorizontally)) {
                Bird(listOf(R.raw.v2_chat,R.raw.v2_friends)[i],24f)
                Label(label,15.52f,if(i==active) Paper.card else Paper.second,900)
                if(i==0 && unread>0) CountDot(unread,20)
                if(i==1 && invitations>0) CountDot(invitations,20)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
}

@Composable internal fun ContactSearch(label:String,query:String,change:(String)->Unit) {
    var focused by remember {mutableStateOf(false)}
    BasicTextField(query,change,Modifier.fillMaxWidth().testTag("contactSearch").onFocusChanged{focused=it.isFocused}
        .background(Paper.card,CircleShape).then(if(focused)Modifier.border(3.dp,tint(Color(0xFFF1E2BC)),CircleShape) else Modifier)
        .border(1.14.dp,if(focused)Paper.gold else Paper.darkLine,CircleShape)
        .heightIn(min=44.dp).padding(horizontal=19.dp,vertical=10.dp),
        singleLine=true,textStyle=TextStyle(color=tint(Color(0xFF1D2739)),fontSize=15.2.sp,lineHeight=25.08.sp),
        decorationBox={field -> Box(contentAlignment=Alignment.CenterStart) {
            if(query.isEmpty()) Label(label,15.2f,tint(Color(0xFF757575)),400,25.08f)
            field()
        }})
}

/** 大按鈕一對。[soft]＝日常低反差（預覽 .app-screen.daily .big-action：左 #EAF1F3／邊 #B9CED7、右 #F7ECD2／邊 #DEC98F、副字 muted）。 */
@Composable internal fun ContactActions(first:String,firstSmall:String,second:String,secondSmall:String,equalHeight:Boolean=false,soft:Boolean=false,click:(Int)->Unit) {
    Spacer(Modifier.height(if(soft) 8.dp else 12.dp))
    val bg = if(soft) listOf(androidx.compose.ui.graphics.Color(0xFFEAF1F3),androidx.compose.ui.graphics.Color(0xFFF7ECD2)) else listOf(Paper.navy,Paper.gold)
    val edge = if(soft) listOf(androidx.compose.ui.graphics.Color(0xFFB9CED7),androidx.compose.ui.graphics.Color(0xFFDEC98F)) else listOf(Paper.navy,Paper.gold)
    val ink = if(soft) listOf(Paper.navy,androidx.compose.ui.graphics.Color(0xFF6B4E08)) else listOf(Paper.card,Paper.card)
    Row(if(equalHeight)Modifier.height(IntrinsicSize.Min) else Modifier,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        listOf(first,second).forEachIndexed {i,text->
            Column(Modifier.weight(1f).heightIn(min=if(soft) 52.dp else 56.dp).then(if(equalHeight)Modifier.fillMaxHeight() else Modifier)
                .background(bg[i],Paper.round(16.dp)).border(1.dp,edge[i],Paper.round(16.dp))
                .touch(text.dropWhile {it!=' '}.trim().ifBlank {text}) {click(i)}.padding(horizontal=if(soft) 10.dp else 12.dp,vertical=if(soft) 8.dp else 12.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                Label(text,if(soft) 15f else 16f,ink[i],900,if(soft) 21f else 23f,maxLines=1)
                Spacer(Modifier.height(1.dp))
                Label(if(i==0)firstSmall else secondSmall,if(soft) 11f else 12.48f,if(soft) Paper.muted else Paper.card.copy(.85f),500,if(soft) 15.5f else 18f,align=androidx.compose.ui.text.style.TextAlign.Center,maxLines=1)
            }
        }
    }
}

@Composable internal fun ContactsCard(pending:Boolean=false,content:@Composable ColumnScope.()->Unit) {
    val shape=Paper.round(18.dp)
    Column(Modifier.fillMaxWidth().shadow(2.dp,shape).background(if(pending)tint(Color(0xFFFFFBF0)) else Paper.card,shape)
        .border(1.14.dp,if(pending)Paper.goldFrame else Paper.line,shape)
        .padding(horizontal=if(pending)16.dp else 15.dp,vertical=if(pending)9.dp else 3.dp),content=content)
}

@Composable internal fun ContactTitle(title:String,count:String) {
    Row(Modifier.padding(top=14.dp,bottom=6.dp,start=2.dp,end=2.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Label(title,weight=900)
        Label(count,13.44f,Paper.muted,700)
    }
}

@Composable internal fun ContactAvatar(symbol:String,color:Color,badge:Int=0) {
    Box(Modifier.size(44.dp).background(color,Paper.round(14.dp)),contentAlignment=Alignment.Center) {
        Label(symbol,16.8f,Paper.card,900)
        if(badge>0) Box(Modifier.align(Alignment.TopEnd).offset(7.dp,(-7).dp)
            .shadow(2.dp,CircleShape).border(2.dp,Paper.card,CircleShape)) {CountDot(badge,24)}
    }
}

@Composable internal fun ContactLine(title:String,sub:String,wrap:Boolean=false) {
    Label(title,16.32f,line=22.85f,maxLines=1)
    Spacer(Modifier.height(2.dp))
    Label(sub,13.6f,Paper.muted,400,19.72f,maxLines=if(wrap)Int.MAX_VALUE else 1)
}

@Composable internal fun ContactButtons(first:String,second:String,action:(Int)->Unit) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.End)) {
        listOf(first,second).forEachIndexed {i,label->
            Box(Modifier.heightIn(min=42.dp).background(if(i==0)Paper.gold else Paper.card,CircleShape)
                .border(1.14.dp,if(i==0)Paper.gold else Paper.darkLine,CircleShape)
                .touch(label){action(i)}.padding(horizontal=16.dp,vertical=10.dp),contentAlignment=Alignment.Center) {
                Label(label,14.08f,if(i==0)Paper.card else Paper.second,900,20f)
            }
        }
    }
}

@Composable internal fun ContactIcons(first:String,second:String,action:(Int)->Unit) {
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
        listOf(first,second).forEachIndexed {i,text ->
            Box(Modifier.size(40.dp).background(Paper.ground,CircleShape).border(1.14.dp,Paper.darkLine,CircleShape)
                .touch(text) {action(i)},contentAlignment=Alignment.Center) {Label(text,15.2f,weight=400)}
        }
    }
}
@Composable internal fun Hairline() { Spacer(Modifier.fillMaxWidth().height(.76.dp).background(Paper.line)) }

@Composable internal fun GroupsBody(state:V2Workspace,actor:Int,save:V2Save,open:(String)->Unit) {
    var query by rememberSaveable {mutableStateOf("")}
    val hiking=actor in state.hikingConfirmed
    val voted=state.resolved(actor,1)
    val count=listOf(hiking,voted).count {!it}
    val names=listOf("我們這一家","週六登山團","週三羽球夜","老朋友聚餐")
    val lines=listOf("7 人 · 週日晚餐 6/7 已確認","12 人 · 陽明山集合待確認","10 人 · 週三 20:00 已確認",
        if(voted)"8 人 · 投票還差 2 人 · 週五截止" else "8 人 · 投票還差 3 人 · 週五截止")
    val colors=listOf(Paper.blue,Paper.green,Paper.gold,Paper.red)
    val avatars=listOf("家","山","球","友")
    Column(Modifier.fillMaxSize().testTag("groupsBody").verticalScroll(rememberScrollState())
        .padding(horizontal=18.dp).padding(top=10.dp,bottom=18.dp)) {
        EveryoneTabs(1,state.pendingFriends(actor),open,state.unreadChats(actor))
        ContactSearch("🔍 搜尋群組",query) {query=it}
        ContactActions("＋ 建立群組","不選類型，三步完成","⛓ 加入群組","LINE／QR／邀請碼") {
            open(if(it==0)"create" else "join")
        }
        Spacer(Modifier.height(12.dp))
        ContactsCard(true) {
            Row(Modifier.padding(top=8.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically) {
                Label("待你處理",line=26.4f)
                if(count>0) {Spacer(Modifier.width(4.dp));CountDot(count,24,false)}
            }
            for(i in listOf(1,3)) {
                if(i==3) Hairline()
                Column(Modifier.fillMaxWidth().padding(horizontal=2.dp,vertical=13.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        ContactAvatar(avatars[i],colors[i])
                        Column(Modifier.weight(1f)) { ContactLine(names[i],if(i==1)"集合改 7:30 · 你還沒確認出席" else "三家餐廳投票中 · 週五 18:00 截止",true) }
                    }
                    when {
                        i==1 && hiking -> Label("✓ 已確認出席",13.6f,Paper.green,900,modifier=Modifier.align(Alignment.End))
                        i==3 && voted -> Label("✓ 已投票",13.6f,Paper.green,900,modifier=Modifier.align(Alignment.End))
                        i==1 -> ContactButtons("確認出席","看對話") {
                            if(it==0) save {copy(hikingConfirmed=hikingConfirmed+actor)} else open("chat/"+com.example.voiceai.talkcore.previewRoom(actor,1))
                        }
                        else -> ContactButtons("去投票","看佈告") {open(if(it==0)"vote" else "board")}
                    }
                }
            }
        }
        state.groups.filter {actor in it.members && it.name.contains(query.trim(),true)}.forEach {g->
            Spacer(Modifier.height(12.dp))
            ContactsCard {
                Row(Modifier.fillMaxWidth().touch("群組首頁"){open("group/"+g.id)}.padding(12.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    ContactAvatar(g.name.take(1),Paper.blue)
                    ContactLine(g.name,g.members.joinToString {people[it]})
                }
            }
        }
        listOf(listOf(0),listOf(1,2),listOf(3)).forEachIndexed { section,indices ->
            val visible=indices.filter { (names[it].tr+lines[it].tr).contains(query.trim(),true) }
            if(visible.isNotEmpty()) {
                ContactTitle(listOf("家庭","興趣活動","好友群")[section],
                    listOf("1 個 · 平安與聚餐優先","2 個 · 出席與集合在這確認","1 個 · 聚餐投票與美食打卡")[section])
                ContactsCard {
                    visible.forEachIndexed { pos,i ->
                        if(pos>0) Hairline()
                        Row(Modifier.fillMaxWidth().then(if(i==0) Modifier.touch("我們這一家"){open("grouphome")} else Modifier).padding(horizontal=2.dp,vertical=13.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            ContactAvatar(avatars[i],colors[i],listOf(1,if(hiking)1 else 2,0,if(voted)0 else 1)[i])
                            Column(Modifier.weight(1f).padding(end=6.dp)) {ContactLine(names[i],lines[i])}
                            ContactIcons("💬","📌") { open(if(it==0)"chat/"+com.example.voiceai.talkcore.previewRoom(actor,i) else "board") }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Label("每個群組，只看得到自己的事",line=26.4f)
            Spacer(Modifier.height(6.dp))
            Label("佈告、活動、投票只給該群組成員看；你的飲食、健康、記錄不會因為加入群組就被看到，想分享時逐項選要給哪個群組。看的是下一個活動與待處理，不只是未讀訊息。",
                14.4f,Paper.muted,400,23.76f)
        }
        Spacer(Modifier.height(14.dp))
        val shape=Paper.round(16.dp)
        Box(Modifier.fillMaxWidth().heightIn(min=56.dp).background(Paper.card,shape).border(1.14.dp,Paper.darkLine,shape)
            .touch("inviteFriends"){open("friends")},contentAlignment=Alignment.Center) {
            Label("邀請好友加入群組 ›",16.32f,Paper.second,900)
        }
    }
}
