package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.*
import kotlinx.coroutines.delay
import kotlin.math.*
import androidx.compose.ui.draw.shadow
import androidx.compose.runtime.saveable.rememberSaveable
import java.util.Locale

private val days=listOf("一","二","三","四","五","六","日")
private fun Int.number()=String.format(Locale.US,"%,d",this)

@Composable internal fun FamilyBar(member:Int,choose:(Int)->Unit){
    Row(Modifier.background(Paper.inset,Paper.pill).border(1.14.dp,Paper.darkLine,Paper.pill).padding(4.dp),
        horizontalArrangement=Arrangement.spacedBy(2.dp)){
        listOf(0,1,2,5).forEach{i->
            val active=member==i
            Box(Modifier.width(if(i==5)34.dp else 49.dp).heightIn(min=36.dp)
                .then(if(active)Modifier.shadow(4.dp,Paper.pill).background(Paper.sel,Paper.pill) else Modifier)
                .touch("familySwitch$i"){choose(i)},contentAlignment=Alignment.Center){
                Ink(FamilySimulation.members[i].name,14f,if(active)Paper.onSel else Paper.second,900)
            }
        }
    }
}

@Composable internal fun WarmCard(min:Int,content:@Composable ColumnScope.()->Unit){
    H(12f)
    val shape=Paper.round(18.dp)
    Column(Modifier.fillMaxWidth().heightIn(min=min.dp).shadow(6.dp,shape,ambientColor=Paper.navy.copy(.38f),spotColor=Paper.navy.copy(.27f))
        .background(snow,shape).border(1.14.dp,Paper.line,shape).padding(horizontal=16.dp).padding(top=16.dp),content=content)
}
@Composable internal fun WarmTitle(title:String,sub:String){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Ink(title,16.8f,Paper.navy,900,28f,Modifier.weight(1f))
        Ink(sub,12.48f,Paper.muted,800,21f)
    }
}

/** group＝null 是示範家庭退路（設計稿畫面）；有群組時顯示真群組的邀請、同意與分享（`FamilyGroupBody`）。 */
@Composable internal fun FamilyPage(state:V2Workspace,actor:Int,save:V2Save,page:String="family",group:Int?=null,open:(String)->Unit){
    if(group!=null){
        var fan by remember{mutableStateOf(false)}
        androidx.activity.compose.BackHandler(fan){fan=false}
        Column(Modifier.fillMaxSize().background(Paper.ground).themeArt()){
            Box(Modifier.weight(1f)){
                Column{
                    LogoRow(-1,state.remaining(actor),open=open)
                    FamilyGroupBody(state,actor,save,group,open)
                }
                if(fan)V2Fan({fan=false}){fan=false;open(it)}
            }
            PaperTabs(fan,0){if(it=="actions")fan=!fan else{fan=false;open(it)}}
        }
        return
    }
    var member by rememberSaveable(actor){mutableIntStateOf(if(page=="familyme")FamilySimulation.SELF else 0)}
    var fan by remember{mutableStateOf(false)}
    androidx.activity.compose.BackHandler(fan){fan=false}
    val time=remember(actor,state.groupModules){state.familySampleReportTime(actor)}
    val zone=java.time.ZoneId.systemDefault()
    val reported=time!=null && java.time.Instant.ofEpochMilli(time).atZone(zone).toLocalDate()==java.time.LocalDate.now(zone)
    Column(Modifier.fillMaxSize().background(Paper.ground).themeArt()){
        Box(Modifier.weight(1f)){
            Column{
                LogoRow(-1,state.remaining(actor),open=open,member=member,choose={member=it})
                FamilyBody(member,{member=it},page,reported,{save{reportFamilySampleChecked(actor,System.currentTimeMillis())}},open)
            }
            if(fan)V2Fan({fan=false}){fan=false;open(it)}
        }
        PaperTabs(fan,0){if(it=="actions")fan=!fan else{fan=false;open(it)}}
    }
}

@Composable private fun FamilyBody(member:Int,choose:(Int)->Unit,page:String,reported:Boolean,report:()->Boolean,open:(String)->Unit){
    val d=FamilySimulation(member,reported)
    val m=d.current
    var message by remember(member,reported){mutableStateOf(m.message)}
    Column(Modifier.fillMaxSize().testTag(page+"Body").verticalScroll(rememberScrollState())
        .background(Brush.verticalGradient(listOf(tint(Color(0xFFFBF0D4)),Paper.ground,tint(Color(0xFFF3E8CC)))))
        .padding(horizontal=16.dp).padding(top=16.dp,bottom=22.dp)){
        Row(Modifier.wrapContentWidth(Alignment.Start,unbounded=true),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.heightIn(min=40.dp).background(snow,CircleShape).border(1.dp,Paper.darkLine,CircleShape)
                .touch("‹ 活動詳情"){open("back")}.padding(horizontal=14.dp),contentAlignment=Alignment.Center){
                Ink("‹ 活動詳情",14.08f,Paper.second,900)
            }
            W(9f);Label("🏠 家庭平安頁",20.8f,Paper.navy,700,spacing=.04f,serif=true);W(9f)
            Ink(if(reported)"✓ 全家平安" else "平安 5/6 · 差你",13.44f,Paper.green,900,23f,
                Modifier.background(tint(Color(0xFFE4F2E8)),CircleShape).border(1.dp,Paper.greenFrame,CircleShape).padding(horizontal=13.dp,vertical=5.5.dp))
        }
        // Dylan 2026-12-20：深度卡第二列（各種卡星星列）不要顯示了
        Members(d,m,choose)
        FoodReport(m)
        Dates(m)
        WarmCard(if(member==FamilySimulation.SELF)298 else 220){
            WarmTitle("📞 語音翻譯通話",m.call)
            H(12f)
            @Composable fun Action(label:String,sub:String,color:Color,min:Int,mod:Modifier,click:()->Unit){
                Column(mod.heightIn(min=min.dp).background(color,Paper.round(17.dp)).touch(label,click).padding(horizontal=6.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                    Ink(label,17f,weight=900,line=23f,center=true)
                    Ink(sub,12.48f,snow.copy(.9f),700,17f,Modifier.padding(horizontal=2.dp),center=true)
                }
            }
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Action("🎙 語音通話",m.voice,Paper.navy,87,Modifier.weight(1f)){
                    message="📞 正在打給%s（示意）——%s已開啟，講完大D 整理重點貼上家庭群佈告欄。".tr.format(m.name.tr,m.call.tr)
                }
                Action("🎥 視訊通話","看得到人 · 字幕即時翻譯",Paper.gold,87,Modifier.weight(1f)){
                    message="🎥 正在視訊%s（示意）——看得到人，字幕即時翻譯；長輩不用學操作，接起來就好。".tr.format(m.name.tr)
                }
            }
            if(member==FamilySimulation.SELF){
                H(10f)
                Action("🕊 我平安回報","按一下，家庭群佈告欄就知道你好好的",Paper.green,70,Modifier.fillMaxWidth()){
                    if(report())message=d.report().current.message
                }
            }
            H()
            Ink(message,15f,Paper.green,800,24.5f,Modifier.padding(horizontal=2.dp))
            H(15f)
        }
    }
}

@Composable private fun Members(d:FamilySimulation,m:FamilyMember,choose:(Int)->Unit){
    WarmCard(367){
        WarmTitle("🕊 家人平安狀態","點家人看詳情 · Logo 行也可切")
        H(12f)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            FamilySimulation.members.forEachIndexed{i,p->
                val active=d.selected==i
                val pending=i==FamilySimulation.SELF && !d.reported
                val shape=Paper.round(14.dp)
                Column(Modifier.weight(if(active)1.05f else 1f).heightIn(min=103.dp)
                    .background(if(active)Paper.cream else Paper.ground,shape).border(if(active)2.dp else 1.dp,if(active)Paper.gold else Paper.line,shape)
                    .touch("familyMember$i"){choose(i)},horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                    Box(Modifier.size(42.dp).background(Color(p.color),CircleShape),contentAlignment=Alignment.Center){
                        Ink(p.name.tr.takeLast(1),16f,weight=900)
                        Spacer(Modifier.align(Alignment.BottomEnd).size(17.dp).background(if(pending)Paper.gold else Paper.green,CircleShape)
                            .border(1.5.dp,Paper.ground,CircleShape))
                    }
                    H(4f);Ink(p.name,14f,Paper.navy,900,20f)
                    Ink(if(pending)"待回報" else "✓ 平安",11.52f,Paper.muted,800,16f)
                }
            }
        }
        H(16f)
        Row(verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.size(74.dp).shadow(10.dp,CircleShape).background(Color(m.color),CircleShape),contentAlignment=Alignment.Center){
                Ink(m.name.tr.takeLast(1),30f,weight=900)
            }
            W(14f)
            Column{
                Ink(m.name,19f,Paper.navy,900,26f)
                Ink((if(d.pending)"○ " else "✓ ")+m.safe.tr,16f,Paper.green,900,24f)
                Ink(m.how,13.12f,Paper.muted,400,20f)
            }
        }
        H(13f)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Ink("本週平安",13f,Paper.muted,900,22f)
            days.forEachIndexed{i,day->
                W(7f)
                val color=if(m.week[i]==0)tint(Color(0xFFC9C2AE)) else if(i==6)Paper.gold else Paper.green
                Box(Modifier.size(26.dp).background(color,CircleShape),contentAlignment=Alignment.Center){
                    if(i==6)Spacer(Modifier.requiredSize(34.dp).border(2.dp,Paper.gold,CircleShape))
                    Ink(day,11.52f,weight=900)
                }
            }
        }
        H(7f);Ink("%d/7 天".tr.format(m.week.sum()),13f,Paper.muted,900,22f)
        H(12f)
        Row(verticalAlignment=Alignment.CenterVertically){
            Ink("⌚ 手錶電量",13.76f,Paper.muted,900,23f,Modifier.widthIn(min=75.dp))
            W(10f);FamilyMeter(m.battery,if(m.battery<60)Paper.gold else Paper.green,Modifier.weight(1f).height(10.dp))
            W(10f);Ink(m.battery.toString()+"%",13.76f,Paper.muted,900,23f)
        }
    }
}

@Composable private fun FamilyMeter(n:Int,color:Color,mod:Modifier){
    Box(mod.background(Paper.inset,CircleShape)){
        Spacer(Modifier.fillMaxWidth(n/100f).fillMaxHeight().background(color,CircleShape))
    }
}

@Composable private fun FoodReport(m:FamilyMember){
    WarmCard(400){
        Ink("🍱 %s的飲食週報".tr.format(m.name.tr),16.8f,Paper.navy,900,28f,Modifier.offset(y=2.dp))
        H(5f)
        Ink("本週平均 %s 大卡 · 目標 %s".tr.format(m.average.number(),m.goal.number()),12.48f,Paper.muted,800,21f,Modifier.align(Alignment.End))
        H(18f)
        Row(Modifier.heightIn(min=118.dp),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.Bottom){
            m.food.forEachIndexed{i,n->
                val shape=RoundedCornerShape(7.dp,7.dp,3.dp,3.dp)
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                    Ink(n.number(),11.52f,Paper.muted,900,19f)
                    H(4f)
                    Spacer(Modifier.fillMaxWidth().height(m.bar(i).dp).background(if(n>m.goal)Paper.gold else Paper.green,shape)
                        .then(if(i==6)Modifier.border(2.dp,Paper.navy,shape) else Modifier))
                }
            }
        }
        H(6f)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            days.forEach{Ink(it,12f,Paper.muted,900,20f,Modifier.weight(1f),true)}
        }
        H(13f)
        repeat(2){r->
            if(r==1)H(11f)
            Row(horizontalArrangement=Arrangement.spacedBy(16.dp)){
                repeat(2){c->
                    val i=r*2+c
                    Column(Modifier.weight(1f)){
                        Row{
                            Ink(listOf("蛋白質","蔬菜水果","減鹽","水分")[i],14f,Paper.muted,400,23f)
                            W(3f);Ink(m.nutrition[i].toString()+"%",14f,Paper.navy,800,23f)
                        }
                        H(4.5f)
                        FamilyMeter(m.nutrition[i],tint(Color(0xFF2A9BC4)),Modifier.fillMaxWidth().height(9.dp))
                    }
                }
            }
        }
        H()
        Ink("週報只給家庭群成員看，不送 LINE、不公開；熱量是 AI 估算，僅供日常參考。",13.44f,Paper.muted,400,22f,Modifier.padding(horizontal=2.dp))
        H(15f)
    }
}

@Composable private fun Dates(m:FamilyMember){
    WarmCard(0){
        WarmTitle("🗓 回診與重要日期","大D 提早提醒")
        H(5f)
        m.dates.forEachIndexed{i,event->
            if(i!=0)Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.line.copy(.65f)))
            Row(Modifier.padding(top=10.5.dp,bottom=if(i==2)0.dp else 10.5.dp),verticalAlignment=Alignment.CenterVertically){
                val shape=Paper.round(12.dp)
                Column(Modifier.width(54.dp).heightIn(min=61.dp).background(Paper.ground,shape).border(1.dp,Paper.darkLine,shape),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                    Ink(event.month,10.24f,Paper.gold,900,17f,Modifier.wrapContentWidth(Alignment.Start,unbounded=true))
                    Ink(event.day,20f,Paper.navy,900,25f)
                }
                W(12f)
                Column(Modifier.weight(1f)){
                    Ink(event.title,16f,Paper.navy,900,23f)
                    Ink(event.detail,if(i==1)13.1f else 13.44f,Paper.muted,400,19.5f)
                }
                W(13f)
                Ink(event.remaining,13.12f,if(event.soon)Paper.red else tint(Color(0xFF7A5A06)),900,21f,
                    Modifier.background(if(event.soon)tint(Color(0xFFFAE4E1)) else tint(Color(0xFFF4E3B9)),CircleShape).padding(horizontal=11.5.dp,vertical=4.dp))
            }
        }
        H(16f)
    }
}
