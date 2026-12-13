package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.V2Group

@Composable private fun JoinButton(text:String,outline:Boolean=false,action:()->Unit) {
    Spacer(Modifier.height(14.dp))
    val shape=RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxWidth().heightIn(min=if(outline)58.dp else 56.dp).background(if(outline) Color.White else Paper.navy,shape)
        .then(if(outline)Modifier.border(1.14.dp,Paper.darkLine,shape) else Modifier)
        .touch(text,action).padding(16.dp),contentAlignment=Alignment.Center) {
        Label(text,16.32f,if(outline)Paper.navy else Color.White,900,23f)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun JoinBody(invites:List<V2Group>,joined:Boolean,answer:(Int?,Boolean)->Unit) {
    var entering by rememberSaveable {mutableStateOf(false)}
    var code by rememberSaveable {mutableStateOf("")}
    Column(Modifier.fillMaxSize().testTag("joinBody").verticalScroll(rememberScrollState())
        .padding(horizontal=18.dp).padding(top=10.dp,bottom=18.dp)) {
        Row(Modifier.padding(top=6.dp,bottom=14.dp)) { Label("加入群組",21.6f,line=35.64f,serif=true) }
        SheetCard {
            Column(Modifier.fillMaxWidth().padding(vertical=11.5.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.height(41.6.dp),contentAlignment=Alignment.Center) { Label("▦",41.6f,Paper.second,400,41.6f,modifier=Modifier.wrapContentHeight(unbounded=true).offset(y=1.dp)) }
                Spacer(Modifier.height(10.dp))
                Label("掃描 QR Code",line=26.4f)
                BodyNote("或從 LINE 邀請卡、邀請連結進來")
            }
        }
        if(entering) {
            Spacer(Modifier.height(12.dp))
            SheetCard {
                Label("輸入邀請碼")
                BasicTextField(code,{code=it.take(16)},Modifier.fillMaxWidth().testTag("inviteCode").padding(vertical=12.dp)
                    .border(1.dp,Paper.line,RoundedCornerShape(12.dp)).padding(12.dp),
                    singleLine=true,textStyle=TextStyle(color=Paper.navy,fontSize=16.sp))
                if(invites.none {it.id.toString()==code.trim()}) Label("沒有待接受的邀請",14.4f,Paper.muted)
            }
        }
        if(!entering && invites.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            SheetCard {
                Spacer(Modifier.height(3.dp))
                PaperTag("加入前先預覽",true)
                Spacer(Modifier.height(8.dp))
                Label("週六登山團邀請你",line=26.4f)
                Column(Modifier.padding(end=5.dp)) { BodyNote("12 位成員 · 每週六健行。加入後群組看得到你的出席與平安回報，看不到你的健康資料。") }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    listOf("出席狀態","平安回報","健康資料（不分享）").forEachIndexed {i,text->
                        val bg=if(i<2)Paper.navy else Color.White
                        Box(Modifier.background(bg,CircleShape).border(1.14.dp,if(i<2)bg else Paper.darkLine,CircleShape)
                            .padding(horizontal=16.45.dp,vertical=9.2.dp)) {
                            Label(text,14.4f,if(i<2)Color.White else Paper.second,700,23.76f)
                        }
                    }
                }
            }
            JoinButton(if(joined)"已加入" else "確認加入"){answer(null,true)}
        }
        invites.filter {!entering || it.id.toString()==code.trim()}.forEach {g->
            Spacer(Modifier.height(12.dp))
            SheetCard {
                PaperTag("加入前先預覽",true)
                Spacer(Modifier.height(8.dp))
                Label(g.name,line=26.4f)
                BodyNote("邀請者".tr+" · "+people[g.owner])
                BodyNote("成員".tr+" · "+g.members.size)
            }
            JoinButton("確認加入"){answer(g.id,true)}
            JoinButton("拒絕",true){answer(g.id,false)}
        }
        JoinButton("輸入邀請碼",true){entering=!entering}
    }
}
