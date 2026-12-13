package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr

@Composable internal fun PaperTag(text:String,blue:Boolean=false,modifier:Modifier=Modifier) {
    Box(modifier.background(if(blue)Color(0xFFE1F0F5) else Color(0xFFF1E2BC),CircleShape)
        .padding(horizontal=9.dp,vertical=2.dp)) {
        Label(text,12f,if(blue)Paper.blue else Color(0xFF7A5A06),900,19.8f)
    }
}

@Composable internal fun PaperTitle(title:String,tag:String) {
    Row(Modifier.padding(top=6.dp,bottom=14.dp),verticalAlignment=Alignment.CenterVertically) {
        Label(title,21.6f,line=35.64f,serif=true,modifier=Modifier.weight(1f))
        PaperTag(tag)
    }
}

@Composable internal fun PaperAction(text:String,click:()->Unit) {
    Spacer(Modifier.height(14.dp))
    Box(Modifier.fillMaxWidth().heightIn(min=56.dp).background(Paper.gold,RoundedCornerShape(16.dp))
        .touch(text,click).padding(16.dp),contentAlignment=Alignment.Center) {
        Label(text,16.32f,Color.White,900,23f)
    }
}

@Composable internal fun BodyNote(text:String,top:Float=6f,strong:List<String> = emptyList()) {
    Spacer(Modifier.height(top.dp))
    Label(text,14.4f,Paper.muted,400,23.76f,strong=strong)
}

@Composable internal fun ChoiceStatus(text:String) {
    Spacer(Modifier.height(12.dp))
    Label(text,14.72f,Paper.green,900,24.288f,modifier=Modifier.padding(end=5.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun CreateBody(anyone:Boolean,permission:(Boolean)->Unit,pins:List<Int>,pin:(Int)->Unit,finish:()->Unit) {
    val labels=listOf("聚會餐敘","登山健行","騎乘","羽球運動","回診照顧","自訂活動")
    Column(Modifier.fillMaxSize().testTag("createBody").verticalScroll(rememberScrollState())
        .padding(horizontal=18.dp).padding(top=10.dp,bottom=18.dp)) {
        PaperTitle("建立群組","不選類型")
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            repeat(3) {Spacer(Modifier.weight(1f).height(5.dp).background(if(it==0)Paper.gold else Paper.line,CircleShape))}
        }
        Spacer(Modifier.height(14.dp))
        Label("群組只管人：成員、對話、佈告欄。建群不選家庭／登山／打球——要做什麼事，之後在群組裡發起活動時再選活動樣本，同一個群聚餐、登山、打球都能辦，不被類型綁住。",
            14.72f,Paper.muted,400,24.288f,strong=listOf("人","發起活動時再選活動樣本"))
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Label("三步就好",line=26.4f)
            BodyNote("① 取名字（例：我們這一家、週末出遊群）　② 邀請成員（LINE／QR）　③ 確認誰能發起活動")
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                PaperPill("全員可發起（預設）",anyone){permission(true)}
                PaperPill("需管理者核准",!anyone){permission(false)}
            }
            ChoiceStatus(if(anyone)"全員都能發起活動，發起者就是主辦人；發布只進建議欄、不推播全群，不怕洗版。"
                else "成員發起先進管理者建議欄，管理者按確認才發布；適合人多的群組。")
        }
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(20.dp)) {
                Label("📌 釘選常用活動樣本（可跳過）",line=26.4f,modifier=Modifier.weight(1f))
                PaperTag("只是快捷，不是限制",true,Modifier.width(104.dp))
            }
            BodyNote("常辦的活動先釘在群組首頁，發起時一按就好；沒釘的樣本一樣隨時能選，之後用過的會自動排前面。",8f)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                labels.forEachIndexed {i,title ->
                    val on=i in pins
                    val icon=listOf("🍲","🥾","🚴","🏸","🏥","✏️")[i]
                    Box(Modifier.heightIn(min=42.dp).background(if(on) Paper.green else Color.White,CircleShape)
                        .border(1.14.dp,if(on)Paper.green else Paper.darkLine,CircleShape)
                        .touch(title){pin(i)}.padding(horizontal=16.45.dp,vertical=9.dp),contentAlignment=Alignment.Center) {
                        Label((if(on)"✓ " else "")+icon+" "+title.tr,14.4f,if(on)Color.White else Paper.second,800,20f)
                    }
                }
            }
            val translated=labels.map {it.tr}
            ChoiceStatus(when {
                pins.isEmpty() -> "沒有釘選也沒關係 · 發起活動時全部樣本都在，用過的會自動排前面"
                else -> "已釘選：".tr+pins.sorted().joinToString("、".tr){translated[it]}+" · 之後在群組設定隨時增減，沒釘的樣本一樣能選".tr
            })
        }
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Label("建好後，群組首頁固定這四件事",line=26.4f)
            BodyNote("管理（活動與待確認）｜對話｜📌 佈告欄｜成員。天天要用的平安回報、飲食週報是常駐卡，自己開關——家人群開平安回報，登山團也可以開，不綁群組類型。",strong=listOf("常駐卡"))
        }
        PaperAction("建立完成，看群組首頁",finish)
    }
}
