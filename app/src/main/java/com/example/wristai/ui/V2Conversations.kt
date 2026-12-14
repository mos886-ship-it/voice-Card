package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val demoNames=mapOf(0 to "我們這一家",1 to "週六登山團",2 to "週三羽球夜",3 to "老朋友聚餐",
    10 to "秀蘭阿姨",11 to "建宏",12 to "媽媽",13 to "弟弟",14 to "阿嬤",15 to "阿哲",16 to "小芬",17 to "阿凱",18 to "美玲")
private val demoLines=mapOf(0 to "媽媽：禮拜日來食飯，毋通袂記得喔！",12 to "藥袋照片我傳給你了",1 to "阿哲：集合改 7:30，記得確認",15 to "裝備清單我整理好了",3 to "投票中：週五 18:00 截止")
private val demoTimes=mapOf(0 to "09:32",12 to "09:05",1 to "昨天",15 to "昨天",3 to "週二")
private fun V2Workspace.inbox(actor:Int):List<V2Conversation>{
    val samples=if(groups.none{actor in it.members} && chatFriends(actor).isEmpty())
        demoLines.keys.associate{previewRoom(actor,it) to when(it){0->2;12->1;else->0}} else emptyMap()
    return conversations(actor,samples)
}
internal fun V2Workspace.unreadChats(actor:Int)=inbox(actor).sumOf{it.unread}
internal fun V2Workspace.chatTitle(actor:Int,id:Int):String=when{
    id>0 -> group(actor,id).name
    id<=-10000 -> demoNames[-id%100].orEmpty().tr
    else -> people[chatFriends(actor).single{directRoom(actor,it)==id}]
}
private fun previewIndex(room:Int)=if(room<=-10000)-room%100 else -1

@Composable internal fun PreviewHistory(room:Int){
    val index=previewIndex(room)
    val rows=when(index){
        0->listOf("媽媽" to "禮拜日來食飯，毋通袂記得喔！","弟弟" to "我帶水果，六點半到。")
        else->listOfNotNull(demoLines[index]?.let{demoNames.getValue(index) to it})
    }
    rows.forEachIndexed{i,(name,line)->
        H(14f)
        Row(horizontalArrangement=Arrangement.spacedBy(9.dp)){
            Box(Modifier.size(36.dp).background(if(i==0)Paper.blue else Paper.green,CircleShape),contentAlignment=Alignment.Center){
                Label(name.tr.take(1),15f,Paper.card,900)
            }
            val shape=(Paper.round(16.dp) as? androidx.compose.foundation.shape.CornerBasedShape)?.copy(topStart=androidx.compose.foundation.shape.CornerSize(4.dp)) ?: Paper.round(16.dp)
            Column(Modifier.widthIn(max=277.dp).shadow(2.dp,shape).background(Paper.card,shape).border(1.dp,Paper.line,shape).padding(horizontal=14.dp,vertical=11.dp)){
                Label(name,13f,Paper.navy,900,21f)
                Label(line,14.88f,weight=400,line=24.5f)
                if(index==0 && i==0){
                    H(6f);Hairline();H(5f)
                    Label("台語 → 國語：星期天來吃飯，不要忘記喔！",12.8f,Paper.muted,400,21f)
                }
            }
        }
    }
}

@Composable internal fun ChatsBody(state:V2Workspace,actor:Int,save:V2Save,open:(String)->Unit){
    var query by rememberSaveable(actor){mutableStateOf("")}
    val rooms=remember(state,actor){state.inbox(actor)}
    val unread=rooms.sumOf{it.unread}
    fun preview(c:V2Conversation):String {
        val msg=c.last ?: return demoLines[previewIndex(c.room)].orEmpty().tr
        if(msg.recalled)return "已收回".tr
        return (if(c.room>0)people[msg.author]+"：" else "")+msg.text
    }
    val filtered=rooms.filter{(state.chatTitle(actor,it.room)+" "+preview(it)).contains(query.trim(),true)}
    Column(Modifier.fillMaxSize().testTag("chatBody").verticalScroll(rememberScrollState())
        .padding(horizontal=18.dp).padding(top=10.dp,bottom=18.dp)){
        EveryoneTabs(2,state.pendingFriends(actor),open,unread)
        ContactSearch("🔍 搜尋對話",query){query=it}
        ContactActions("＋ 新對話","選好友或群組開始聊","📞 通話翻譯","選好友直接打，國台客互譯",true){open("friends")}
        if(actor !in state.chatSuggestions && rooms.any{it.room==previewRoom(actor,0)}){
            H(12f)
            ContactsCard(true){
                H(8f)
                Row(verticalAlignment=Alignment.CenterVertically){
                    Label("大D 待你確認",16f,line=27f);W(5f);CountDot(1,24,false)
                }
                H(6f)
                Column(Modifier.padding(horizontal=2.dp,vertical=13.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        Box(Modifier.size(44.dp).background(Paper.navy,Paper.round(14.dp)),contentAlignment=Alignment.Center){Label("D",17f,Paper.gold,900)}
                        Column(Modifier.weight(1f)){ContactLine("從「我們這一家」擷取到活動","週日晚餐 18:30 阿嬤家 · 加入群組活動嗎？重要訊息送出前先經管理者確認",true)}
                    }
                    ContactButtons("加入活動","忽略"){i->
                        if(save{copy(chatSuggestions=chatSuggestions+(actor to (i==0)))} && i==0)open("activity")
                    }
                }
            }
        }
        H(26f)
        Column(Modifier.padding(start=2.dp)){
            Label("最近對話",16f,line=23f)
            Label("未讀 {0} 則 · 一對一與群組合併，照最近訊息排".trf(unread.toString()),13.44f,Paper.muted,700,20f)
        }
        H(9f)
        if(filtered.isNotEmpty())ContactsCard{
            filtered.forEachIndexed{pos,c->
                val name=state.chatTitle(actor,c.room)
                val idx=previewIndex(c.room)
                val group=c.room>0 || idx in 0..3
                val color=when(idx){1,15->Paper.green;3->Paper.red;else->Paper.blue}
                val time=c.last?.let{if(it.sentAt==0L)"" else Instant.ofEpochMilli(it.sentAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))}
                    ?: demoTimes[idx].orEmpty().tr
                if(pos>0)Hairline()
                Row(Modifier.fillMaxWidth().heightIn(min=if(c.unread>0)102.5.dp else 71.dp)
                    .then(if(pos==0)Modifier.background(Paper.cream,Paper.round(12.dp)) else Modifier)
                    .touch(name){open("chat/"+c.room)}.padding(horizontal=2.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    ContactAvatar(when(idx){0->"家";1->"山";3->"友";15->"哲";else->name.take(1)},color)
                    Column(Modifier.weight(1f)){
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
                            Label(name,13.6f,Paper.muted,800,19f,Modifier.weight(1f,false),maxLines=1)
                            val tag=if(group)color else tint(Color(0xFF7A5A06))
                            Label(if(group)"群組" else "一對一",13.6f,tag,800,19f,Modifier.background(if(group)tag.copy(.12f) else tint(Color(0xFFF1E2BC)),CircleShape).padding(horizontal=9.dp,vertical=2.dp))
                        }
                        H(2f);Label(preview(c),13.6f,Paper.muted,400,20f,maxLines=1,literal=true)
                    }
                    Column(horizontalAlignment=Alignment.End){
                        Label(time,13.6f,Paper.muted,400,20f)
                        if(c.unread>0){
                            H(31f)
                            Box(Modifier.widthIn(min=34.dp).height(24.dp).background(Paper.red,CircleShape),contentAlignment=Alignment.Center){
                                Label(c.unread.toString(),13.6f,Paper.muted,900)
                            }
                        }
                    }
                }
            }
        }
        filtered.firstOrNull()?.let{c->
            val name=state.chatTitle(actor,c.room)
            H(16f)
            Row(Modifier.fillMaxWidth().heightIn(min=40.dp),verticalAlignment=Alignment.CenterVertically){
                Label("正在看：".tr+name,17f,modifier=Modifier.weight(1f),maxLines=1)
                Box(Modifier.size(40.dp).background(Paper.card,CircleShape).border(1.dp,Paper.line,CircleShape).touch("📹"){open("call")},contentAlignment=Alignment.Center){Label("📹")}
            }
            if(c.room<=-10000)PreviewHistory(c.room)
            if(c.last!=null){H();Label(preview(c),maxLines=3,literal=true)}
            H(14f)
            Row(Modifier.fillMaxWidth().heightIn(min=72.dp).background(Paper.card,Paper.round(18.dp))
                .border(1.dp,Paper.line,Paper.round(18.dp)).touch("訊息"){open("chat/"+c.room)}.padding(horizontal=15.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
                Label("說話或打字，大D 即時翻譯…",16f,Paper.muted,400,23f,Modifier.weight(1f))
                listOf("🎙","📷").forEach{Box(Modifier.size(40.dp).background(Paper.card,CircleShape).border(1.dp,Paper.line,CircleShape),contentAlignment=Alignment.Center){Label(it)}}
            }
        }
    }
}
