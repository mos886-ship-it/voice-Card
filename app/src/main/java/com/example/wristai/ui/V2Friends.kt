package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.*

@Composable internal fun FriendsBody(state:V2Workspace,actor:Int,save:V2Save,open:(String)->Unit) {
    var query by rememberSaveable(actor) {mutableStateOf("")}
    val count=state.pendingFriends(actor)
    val names=listOf("秀蘭阿姨","建宏","媽媽","弟弟","阿嬤","阿哲","小芬","阿凱","美玲")
    val avatars=listOf("蘭","宏","媽","弟","嬤","哲","芬","凱","玲")
    val colors=listOf(Paper.green,Paper.blue,Paper.blue,Paper.green,Paper.gold,Paper.green,Paper.red,Paper.navy,Paper.blue)
    val lines=listOf("在「週六登山團」認識你","從 LINE 邀請卡加入","已平安回報 · 家庭群","週日晚餐已確認","台語通話 · 即時翻譯",
        "共同群組 · 登山團","老朋友聚餐 · 未投票","羽球夜、老朋友聚餐","可邀請加入群組")
    Column(Modifier.fillMaxSize().testTag("friendsBody").verticalScroll(rememberScrollState())
        .padding(horizontal=18.dp).padding(top=10.dp,bottom=18.dp)) {
        EveryoneTabs(1,count,open,state.unreadChats(actor))
        ContactSearch("🔍 搜尋好友",query) {query=it}
        ContactActions("＋ 加好友","LINE／QR／邀請連結","▦ 我的 QR","讓朋友掃我加入") {
            open(if(it==0)"friendRequests" else "myQr")
        }
        Spacer(Modifier.height(12.dp))
        ContactsCard(true) {
            Row(Modifier.padding(top=8.dp,bottom=5.5.dp),verticalAlignment=Alignment.CenterVertically) {
                Label("好友邀請",line=26.4f)
                if(count>0) {Spacer(Modifier.width(4.dp));CountDot(count,24,false)}
            }
            for(i in 0..1) {
                if(i>0) Hairline()
                Column(Modifier.fillMaxWidth().padding(horizontal=2.dp,vertical=13.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        ContactAvatar(avatars[i],colors[i])
                        Column(Modifier.weight(1f)) {ContactLine(names[i],lines[i],true)}
                    }
                    when(state.sampleFriends[actor]?.get(i)) {
                        true -> Label("✓ 已成為好友",13.6f,Paper.green,900,modifier=Modifier.align(Alignment.End))
                        false -> Label("已婉拒",13.6f,Paper.muted,900,modifier=Modifier.align(Alignment.End))
                        null -> ContactButtons("接受","婉拒") { action -> save {answerSample(actor,i,action==0)} }
                    }
                }
            }
        }
        val friends=state.chatFriends(actor).filter{people[it].contains(query.trim(),true)}
        if(friends.isNotEmpty()){
            ContactTitle("好友","")
            ContactsCard {
                friends.forEach{peer->
                    Row(Modifier.fillMaxWidth().touch("direct$peer"){open("chat/"+state.directRoom(actor,peer))}.padding(vertical=12.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        ContactAvatar(people[peer].take(1),Paper.blue)
                        Label(people[peer],modifier=Modifier.weight(1f))
                        ContactIcons("💬","📞"){open(if(it==0)"chat/"+state.directRoom(actor,peer) else "voice/"+state.directRoom(actor,peer))}
                    }
                }
            }
        }
        listOf(2..4,5..8).forEachIndexed {section,range ->
            val rows=range.filter {(names[it].tr+lines[it].tr).contains(query.trim(),true)}
            if(rows.isNotEmpty()) {
                ContactTitle(if(section==0)"家人" else "好友",if(section==0)"3 人 · 平安回報優先" else "常用好友 · 點 💬 直接聊、📞 直接打")
                ContactsCard {
                    rows.forEachIndexed {pos,i->
                        if(pos>0) Hairline()
                        Row(Modifier.fillMaxWidth().padding(horizontal=2.dp,vertical=13.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            ContactAvatar(avatars[i],colors[i])
                            Column(Modifier.weight(1f)) {
                                Label(names[i],16.32f,line=22.85f,maxLines=1)
                                Spacer(Modifier.height(2.dp))
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    if(i==2) {
                                        Spacer(Modifier.size(9.dp).background(Paper.green,CircleShape))
                                        Spacer(Modifier.width(5.dp))
                                    }
                                    Label(lines[i],13.6f,Paper.muted,400,19.72f,maxLines=1)
                                }
                            }
                            ContactIcons("💬","📞"){open(if(it==0)"chat/"+previewRoom(actor,10+i) else "voice/"+previewRoom(actor,10+i))}
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Label("好友 ≠ 群組，資料不會自動分享",line=26.4f)
            Spacer(Modifier.height(6.dp))
            Label("加好友只是能一對一對話、通話、邀請進群組；你的飲食、健康、記錄不會因此被看到。邀好友進群組後，他也只看得到該群組的佈告欄與活動。封鎖、隱藏、刪除好友在好友頁長按或「我的」裡處理。",14.4f,Paper.muted,400,23.76f)
        }
        Spacer(Modifier.height(14.5.dp))
        val shape=Paper.round(16.dp)
        Box(Modifier.fillMaxWidth().heightIn(min=56.dp).background(Paper.card,shape).border(1.14.dp,Paper.darkLine,shape)
            .touch("inviteGroup"){open("groups")},contentAlignment=Alignment.Center) {
            Label("從好友邀請進群組 ›",16.32f,Paper.second,900)
        }
    }
}
