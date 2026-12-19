package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.RideSimulation
import com.example.wristai.R
import java.util.Locale
import kotlin.math.*
import kotlinx.coroutines.delay

internal val night get()=tintNight(Color(0xFF121E33))
internal val slate get()=tintNight(Color(0xFF93A6C4))
internal val steel get()=tintNight(Color(0xFF7E93B8))
internal val ice get()=tintNight(Color(0xFFC9D8F2))
internal val cyan get()=tintNight(Color(0xFF3EC6E8))
internal val mint get()=tintNight(Color(0xFF3ED598))
internal val amber get()=tintNight(Color(0xFFF2C94C))
internal val coral get()=tintNight(Color(0xFFFF6B6B))
internal val track get()=tintNight(Color(0xFF22334F))
internal val snow get()=tintNight(Color.White)
internal val orange get()=tintNight(Color(0xFFFF963C))
internal fun Double.f(n:Int=1)=String.format(Locale.US,"%."+n+"f",this)
@Composable internal fun H(n:Float=11f)=Spacer(Modifier.height(n.dp))
@Composable internal fun W(n:Float)=Spacer(Modifier.width(n.dp))
@Composable internal fun Ink(text:String,size:Float=14f,color:Color=snow,weight:Int=800,line:Float=size*1.4f,
    mod:Modifier=Modifier,center:Boolean=false) {
    Label(text,size,color,weight,line,mod,align=if(center)TextAlign.Center else TextAlign.Start)
}
@Composable internal fun NightCard(height:Int,mod:Modifier=Modifier,pad:Int=16,top:Int=16,content:@Composable ColumnScope.()->Unit) {
    val shape=RoundedCornerShape(if(pad==14)16.dp else 18.dp)
    Column(mod.fillMaxWidth().heightIn(min=height.dp).background(night,shape).border(1.14.dp,tintNight(Color(0xFF24365A)),shape)
        .padding(horizontal=pad.dp).padding(top=top.dp),content=content)
}
@Composable internal fun NightTitle(title:String,sub:String) {
    Row(Modifier.fillMaxWidth().heightIn(min=27.dp),verticalAlignment=Alignment.CenterVertically) {
        Ink(title,16f,mod=Modifier.weight(1f));Ink(sub,12f,slate,700)
    }
}
@Composable internal fun ModeBar(group:Boolean,switch:(Boolean)->Unit) {
    Row(Modifier.background(Paper.inset,Paper.pill).border(1.14.dp,Paper.darkLine,Paper.pill).padding(4.dp),
        horizontalArrangement=Arrangement.spacedBy(2.dp)) {
        listOf("單人","群組").forEachIndexed {i,label->
            val active=(i==1)==group
            Row(Modifier.width(71.5.dp).heightIn(min=36.dp).then(if(active) Modifier.shadow(4.dp,Paper.pill).background(Paper.sel,Paper.pill) else Modifier)
                .touch(label){switch(i==1)},horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.alpha(if(active)1f else .7f)){Bird(if(i==0)R.raw.v2_mine else R.raw.v2_everyone,19f)}
                W(5f);Ink(label,13.76f,if(active)Paper.onSel else Paper.second,900)
            }
        }
    }
}
@Composable internal fun NightHead(title:String,live:String,red:Boolean=live=="LIVE",compact:Boolean=false,back:()->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.heightIn(min=40.dp).background(tintNight(Color(0xFF16233C)),CircleShape).border(1.14.dp,tintNight(Color(0xFF2A3C5E)),CircleShape)
            .touch("‹ 活動詳情",back).padding(horizontal=if(compact)11.dp else 14.dp),contentAlignment=Alignment.Center) {
            Ink("‹ 活動詳情",if(compact)13.44f else 14.08f,ice,900)
        }
        W(if(compact)7f else 9f)
        Label(title,if(compact)17.92f else 20.8f,snow,700,modifier=Modifier.weight(1f),spacing=.04f,serif=true)
        val color=if(red)coral else amber
        Row(Modifier.background(color.copy(.16f),CircleShape).border(1.14.dp,color.copy(.55f),CircleShape)
            .padding(horizontal=if(compact)9.dp else 12.dp,vertical=if(compact)4.dp else 5.dp),verticalAlignment=Alignment.CenterVertically) {
            Spacer(Modifier.size(8.dp).background(color,CircleShape));W(6f)
            Label(live,if(compact)11.84f else 12.48f,if(red)tintNight(Color(0xFFFF9B9B)) else amber,900,20.6f,spacing=.08f)
        }
    }
}
@Composable internal fun RideAvatar(id:Int,size:Int) {
    val icons=listOf(R.raw.v2_wheel,R.raw.v2_bolt,R.raw.v2_magpie,R.raw.v2_flame,R.raw.v2_star,R.raw.v2_cat)
    Box(Modifier.size(size.dp).background(riderColors[id],CircleShape),contentAlignment=Alignment.Center){Bird(icons[id],size*.74f)}
}
internal val riderColors get()=listOf(Paper.blue,Paper.green,Paper.gold,Paper.red,tintNight(Color(0xFF6B5CA5)),tintNight(Color(0xFFE07B24)))
@Composable internal fun Meter(fraction:Float,color:Color) {
    Box(Modifier.fillMaxWidth().height(9.dp).background(track,CircleShape)){
        Spacer(Modifier.fillMaxWidth(fraction.coerceIn(0f,1f)).fillMaxHeight().background(color,CircleShape))
    }
}
@Composable private fun RideRoute(d:RideSimulation) {
    val km=d.me.distance
    val supply=km<21
    val left=(if(supply)21.0 else 42.0)-km
    val mins=max(1,(left*60/max(1.0,d.me.speed)).roundToInt())
    NightCard(129,pad=15,top=13) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Ink("河濱騎乘團 · 河濱 42K",15.68f,line=26f)
            W(8f);Ink("穩定組 · 6 人騎乘中",12.8f,slate,700)
        }
        H(8f)
        Ink((if(supply)"距補給點 ".tr else "距終點 ".tr)+left.f()+" km · "+"約 ".tr+mins+" 分".tr,13.76f,cyan,900,23f,Modifier.align(Alignment.End))
        H(14f)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=2.dp).height(10.dp).background(track,CircleShape)) {
            val fraction=(km/42).toFloat()
            Spacer(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Brush.horizontalGradient(listOf(tintNight(Color(0xFF2A9BC4)),cyan)),CircleShape))
            Spacer(Modifier.align(Alignment.Center).size(3.dp,10.dp).graphicsLayer {scaleY=2f}.background(amber))
            Box(Modifier.offset(maxWidth*fraction-15.5.dp,2.dp).requiredSize(31.dp).background(amber,CircleShape)
                .padding(2.dp).background(tintNight(Color(0xFF0A1120)),CircleShape).padding(2.5.dp)){RideAvatar(2,22)}
        }
        H(6f)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Ink("大稻埕 0K",11.52f,steel);Ink("🥤 補給 21K",11.52f,amber);Ink("淡水 42K",11.52f,steel)
        }
    }
}
@Composable internal fun RideBody(group:Boolean,still:Boolean,open:(String)->Unit) {
    var seconds by rememberSaveable {mutableIntStateOf(0)}
    var paused by rememberSaveable {mutableStateOf(false)}
    var ended by rememberSaveable {mutableStateOf(false)}
    var arm by rememberSaveable {mutableStateOf(false)}
    val d=remember(seconds){RideSimulation(seconds)}
    LaunchedEffect(paused,ended,still) {
        while(!still && !paused && !ended){delay(1000);seconds++;if(RideSimulation(seconds).me.distance>=42)ended=true}
    }
    val scroll=key(group){rememberScrollState()}
    Column(Modifier.fillMaxSize().background(tintNight(Color(0xFF0A1120))).testTag(if(group)"ridegroupBody" else "rideBody").verticalScroll(scroll)
        .background(Brush.verticalGradient(listOf(tintNight(Color(0xFF0D1628)),tintNight(Color(0xFF0A1120)),tintNight(Color(0xFF0C1526)))))
        .background(Brush.verticalGradient(listOf(tintNight(Color(0x991B2E52)),Color.Transparent),endY=with(androidx.compose.ui.platform.LocalDensity.current){550.dp.toPx()}))
        .padding(horizontal=16.dp).padding(top=16.dp,bottom=22.dp)) {
        NightHead("🚴 騎乘儀表",when{ended->"已結束";paused->"暫停";else->"LIVE"}){open("back")}
        // Dylan 2026-12-20：深度卡第二列（各種卡星星列）不要顯示了
        H(13f);RideRoute(d);H(13f)
        val holder=rememberSaveableStateHolder()
        holder.SaveableStateProvider(group) {
            if(group) RideTeam(d) else {
                RideSolo(d)
                var status by rememberSaveable {mutableStateOf("騎乘中——數字每秒更新。手錶同步顯示速度與心率，落隊超過 500 公尺大D 私下提醒壓隊。")}
                NightActions(listOf(if(paused)"▶ 繼續" else "⏸ 暫停","🎙 語音回報","⏹ 結束"),
                    listOf("停下來休息再繼續","說給全組聽","產生騎後摘要"),status) {i->
                    if(!ended) {
                        if(i!=2)arm=false
                        when(i) {
                            0->{paused=!paused;status=if(paused)"已暫停——里程與時間先停住，GPS 還在記錄休息點；全組看得到你停下來休息，不會誤判落隊。" else "繼續騎乘——數字接著跳，休息時間不計入移動均速。"}
                            1->status="🎙 大D 聽到了：「我狀態很好，補給點見。」已用語音播給全組耳機，不用低頭打字。"
                            2->if(arm){ended=true;status="🏁 騎乘結束！本趟 ".tr+d.me.distance.f(2)+" km · "+d.time}
                                else {arm=true;status="確定結束這趟騎乘？再按一次「結束」，大D 就產生騎後摘要。"}
                        }
                    }
                }
            }
        }
        H(13f)
        val shape=Paper.round(16.dp)
        Column(Modifier.fillMaxWidth().heightIn(min=88.dp).background(tintNight(Color(0xFF0D1628)),shape)
            .border(1.dp,track,shape).padding(horizontal=13.dp,vertical=10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Ink("📡 感測器",13f,slate,line=22f)
                repeat(4){W(6f);Spacer(Modifier.size(9.dp).background(if(it==3)track else mint,CircleShape))}
                W(5f);Ink("3/4 已連",13f)
            }
            H(7f)
            Row(Modifier.align(Alignment.End),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                listOf("📡 感測器設定 ›","🧭 數據來源 ›").forEach {text->
                    Box(Modifier.heightIn(min=38.dp).background(tintNight(Color(0xFF16233C)),CircleShape).border(1.dp,track,CircleShape).touch(text){open("me")}.padding(horizontal=12.dp),
                        contentAlignment=Alignment.Center){Ink(text,13.33f,ice)}
                }
            }
        }
    }
}
@Composable internal fun NightActions(labels:List<String>,subs:List<String>,status:String,group:Boolean=false,warning:Boolean=!group,action:(Int)->Unit) {
    H(13f)
    Row(Modifier.height(IntrinsicSize.Max),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        labels.forEachIndexed {i,text->
            val shape=Paper.round(14.dp)
            Column(Modifier.weight(if(i==0)1.25f else 1f).fillMaxHeight().heightIn(min=if(group)86.dp else 64.dp)
                .background(if(i==0)Brush.verticalGradient(listOf(amber,tintNight(Color(0xFFE5AB37)))) else Brush.verticalGradient(listOf(night,night)),shape)
                .border(1.dp,when{ i==0->amber;i==2 && warning->coral.copy(.55f);else->track},shape)
                .touch(text){action(i)}.padding(horizontal=6.dp,vertical=10.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                Ink(text,16.32f,if(i==0)Paper.navy else if(i==2 && warning)tintNight(Color(0xFFFF9B9B)) else snow,900,22f,center=true)
                Ink(subs[i],11.52f,if(i==0)Paper.navy else slate,700,17f,center=true)
            }
        }
    }
    H(12f);Ink(status,14.4f,tintNight(Color(0xFF9FD8B4)),800,23f,Modifier.padding(horizontal=2.dp))
}
