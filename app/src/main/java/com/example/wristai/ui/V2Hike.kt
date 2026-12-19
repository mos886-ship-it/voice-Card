package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.HikeSimulation
import kotlinx.coroutines.delay
import kotlin.math.*

@Composable internal fun HikeBody(group:Boolean,still:Boolean,open:(String)->Unit) {
    var seconds by rememberSaveable {mutableIntStateOf(0)}
    var paused by rememberSaveable {mutableStateOf(false)}
    var solo by rememberSaveable {mutableStateOf("登山中——海拔與距離即時更新。落隊超過 300 公尺，大D 私下提醒壓隊，不在群組點名。")}
    var team by rememberSaveable {mutableStateOf("全組 8 人 GPS 共享中——誰快攻頂、誰落隊，一眼看完；下山全員按「平安」活動才結束。")}
    val d=remember(seconds){HikeSimulation(seconds)}
    val summit=d.me.left==0
    LaunchedEffect(paused,still) {while(!paused && !still && seconds<2400){delay(1000);seconds++}}
    val scroll=key(group){rememberScrollState()}
    Column(Modifier.fillMaxSize().background(tintNight(Color(0xFF081210))).testTag(if(group)"hikinggroupBody" else "hikingBody")
        .verticalScroll(scroll).background(Brush.verticalGradient(listOf(tintNight(Color(0xFF132E25)),tintNight(Color(0xFF081210)),tintNight(Color(0xFF0C1A16)))))
        .padding(horizontal=16.dp).padding(top=16.dp,bottom=22.dp)) {
        NightHead("🥾 登山儀表",when {paused->"休息中";summit->"已攻頂";else->"LIVE"}){open("back")}
        // Dylan 2026-12-20：深度卡第二列（各種卡星星列）不要顯示了
        H(13f)
        NightCard(129,pad=15,top=13) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Ink("週六登山團 · 七星山主峰",15.68f,line=26f)
                W(8f);Ink("8 人登山中",12.8f,slate,700)
            }
            H(8f)
            Ink(if(summit)"已攻頂 🚩" else "距主峰 ".tr+(d.me.left/1000.0).f(2)+" km",13.76f,cyan,900,23f,Modifier.align(Alignment.End))
            H(14f)
            Box(Modifier.fillMaxWidth().padding(horizontal=2.dp).height(10.dp).background(track,CircleShape)) {
                Spacer(Modifier.fillMaxWidth(d.percent/100f).fillMaxHeight().background(Brush.horizontalGradient(listOf(Paper.green,mint)),CircleShape))
                Spacer(Modifier.align(Alignment.Center).size(3.dp,10.dp).graphicsLayer {scaleY=2f}.background(amber))
            }
            H(6f)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Ink("苗圃登山口 0K",11.52f,steel);Ink("🛖 休息點 1.2K",11.52f,amber);Ink("主峰 1,120m · 2.4K",11.52f,steel)
            }
        }
        H(13f)
        if(group) {
            HikeTeam(d)
            H()
            ShareNavCard(HikeSimulation.summit,com.example.voiceai.talkcore.LocationShare.rows(d.shareMembers(hikeNames.map{it.tr}),HikeSimulation.summit),HikeSimulation.LENGTH_KM)
            PublishTrackShare("hike","群組登山",HikeSimulation.summit,d.shareMembers(hikeNames),HikeSimulation.LENGTH_KM)
            NightActions(listOf("🔔 私下提醒壓隊","📣 語音廣播","🛖 休息點集合"),listOf("不公開點名","全組耳機聽到","等齊再攻頂"),team,true){i->
                team=when(i) {
                    0->if(d.behind.isEmpty())"✓ 全員都在 300 公尺內，不需要提醒任何人。" else
                        "✓ 已私下提醒壓隊志明與領隊阿哲放慢等候（".tr+d.behind.joinToString("、"){hikeNames[it.id]}+" 超過 300 公尺）；其他人完全不收到，群組裡不點名。".tr
                    1->"📣 已語音廣播全組：「主峰風大，攻頂後先穿外套，集合拍照再下山。」大家耳機直接聽到。"
                    else->"🛖 已設定休息點集合：先到的人大D 提醒在休息點等，全員到齊才一起攻頂；還沒到的人手錶輕震顯示剩餘距離。"
                }
            }
        } else {
            Summit(d)
            H(10f)
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                repeat(3){i->Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    HikeTile(i*2,d,Modifier.weight(1f));HikeTile(i*2+1,d,Modifier.weight(1f))
                }}
            }
            H()
            NightCard(175) {
                NightTitle("🏁 分段步速","每 0.4 公里一段 · 分/km")
                H(10f)
                Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                    listOf(17.5,16.2,15.4,14.6,14.1,0.0).forEachIndexed {i,v->
                        Column(Modifier.weight(1f).height(108.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Bottom) {
                            Ink(if(v==0.0)"—" else v.f(),17f);H(3f)
                            Spacer(Modifier.fillMaxWidth().height((if(v==0.0)5 else ((20-v)*3.1).roundToInt()+8).dp)
                                .background(Brush.verticalGradient(listOf(mint,Paper.green)),RoundedCornerShape(topStart=8.dp,topEnd=8.dp)))
                            H(9f);Ink((i*.4).f()+"–"+((i+1)*.4).f()+"K",11f,slate,700,14f,center=true)
                        }
                    }
                }
            }
            NightActions(listOf(if(paused)"▶ 繼續走" else "⏸ 休息一下","🎙 語音回報","🚩 攻頂打卡"),
                listOf(if(paused)"數據接著累計" else "全組看得到你休息","說給全組聽","到主峰再按"),solo,warning=false) {i->
                solo=when(i) {
                    0->{paused=!paused;if(paused)"休息中——全組看得到你停下來補水，不會誤判落隊；心率降下來大D 再提醒出發。"
                        else "繼續登山——海拔與距離接著更新，休息時間不計入移動步速。"}
                    1->"🎙 大D 聽到了：「我狀態很好，主峰見。」已用語音播給全組，不用低頭打字。"
                    else->if(d.canCheckIn)"🚩 攻頂打卡完成！照片與軌跡已貼上登山團佈告欄，家人也看得到你平安攻頂。"
                        else "還沒到主峰——距主峰還有 ".tr+d.me.left+" 公尺、爬升 ".tr+(1120-d.me.altitude)+" 公尺，到了大D 會自動跳出攻頂打卡。".tr
                }
            }
        }
    }
}
@Composable private fun Summit(d:HikeSimulation) {
    NightCard(353) {
        NightTitle("🏔 攻頂進度","海拔剖面 · 苗圃步道")
        H(9f)
        Row(Modifier.fillMaxWidth().offset(y=2.dp).height(67.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.Bottom) {
            listOf("目前海拔","距主峰還差","攻頂進度").forEachIndexed {i,title->
                Column(Modifier.offset(x=if(i==1)(-9).dp else 0.dp),horizontalAlignment=if(i==2)Alignment.End else Alignment.Start) {
                    Ink(title,12.8f,slate,900,19f)
                    Row(verticalAlignment=Alignment.Bottom) {
                        Ink(listOf(d.me.altitude.toString(),(1120-d.me.altitude).toString(),"${d.percent}%")[i],
                            listOf(43f,28f,32f)[i],listOf(snow,amber,mint)[i],900,if(i==0)47f else 34f)
                        if(i<2) {W(4f);Ink(if(i==0)"m" else "m 爬升",15f,steel,900,24f)}
                    }
                }
            }
        }
        H(8f)
        Box(Modifier.fillMaxWidth().height(115.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                fun point(km:Double)=Offset((size.width*km/2.4).toFloat(),(size.height*(108-(HikeSimulation.elevation(km)-520)*98/640)/118).toFloat())
                val path=Path()
                HikeSimulation.profile.indices.forEach {i->
                    val p=point(i*.4)
                    if(i==0)path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
                }
                drawPath(path,mint,style=Stroke(2.8.dp.toPx()))
                path.lineTo(size.width,size.height);path.lineTo(0f,size.height);path.close()
                drawPath(path,mint.copy(.2f))
                drawCircle(tintNight(Color(0xFF0A1120)),6.dp.toPx(),point(d.me.distance))
                drawCircle(amber,4.dp.toPx(),point(d.me.distance))
            }
            Ink("🚩",14f,mod=Modifier.align(Alignment.TopEnd).offset(x=(-5).dp))
        }
        H(5f)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            listOf("登山口 560m","休息點 820m","主峰 1,120m").forEach {Ink(it,11.52f,steel,line=19f)}
        }
        H(10f);Meter(d.percent/100f,mint);H(10f)
        Ink(if(d.me.left==0)"🚩 已攻頂七星山主峰 1,120m！攻頂照已貼上登山團佈告欄，下山前先穿外套、補水再出發。"
            else "照你這趟的平均速度，約 ".tr+d.minutes+" 分鐘攻頂；主峰風大，大D 已提醒大家攻頂後穿外套再拍照。".tr,12.8f,steel,500,21f)
    }
}

@Composable private fun HikeTile(i:Int,d:HikeSimulation,mod:Modifier) {
    val steps=8432+d.seconds*2
    val title=listOf("🥾 距離","⛰ 累計爬升","👣 步速","❤️ 心率","⏱ 登山時間","🔥 步數／熱量")[i]
    val value=listOf(d.me.distance.f(2),(d.me.altitude-560).toString(),HikeSimulation.clock(d.pace).drop(2),
        d.me.heart.toString(),HikeSimulation.clock(HikeSimulation.START_SEC+d.seconds),java.lang.String.format(java.util.Locale.US,"%,d",steps))[i]
    val unit=listOf("km","m","/km","bpm","","步")[i]
    val note=listOf("攻頂全程 2.4 km · 還剩 ".tr+(d.me.left/1000.0).f(2)+" km",
        "全程爬升 560 m · 還剩 ".tr+(1120-d.me.altitude)+" m","綠色是建議區 12–16 分/km · 平均 15:05",
        "Z1  Z2  Z3  Z4  Z5 · 最高 152 · 手錶心率","移動中佔 88% · 07:45 出發 · 休息 10 分",
        "目標 12,000 步 · 已消耗 ".tr+(512+d.seconds*.14).roundToInt()+" kcal "+"（估算）".tr)[i]
    NightCard(147,mod,14,13) {
        Row(Modifier.heightIn(min=26.dp),verticalAlignment=Alignment.CenterVertically) {
            Ink(title,13.6f,slate,900,21f,Modifier.weight(1f))
            if(i==0 || i==3) {
                val col=if(i==0)mint else amber
                Box(Modifier.background(col.copy(.16f),CircleShape).padding(horizontal=7.dp,vertical=1.dp)) {
                    Ink(if(i==0)"${d.percent}%" else "Z3 有氧",11f,col,900,17f)
                }
            }
        }
        H(5f)
        Row(verticalAlignment=Alignment.Bottom) {
            Ink(value,32.6f,line=33f);W(3f);Ink(unit,14f,steel,line=24f)
        }
        H(8f)
        when(i) {
            0->Meter(d.percent/100f,cyan)
            1->Meter((d.me.altitude-560)/560f,mint)
            2->Box(Modifier.fillMaxWidth().height(9.dp).background(track,CircleShape)) {
                Spacer(Modifier.offset(x=23.dp).size(47.dp,9.dp).background(mint.copy(.45f)))
                Spacer(Modifier.offset(x=((d.pace-600)*139/720-8).dp).requiredSize(16.dp).background(snow,CircleShape).border(3.dp,night,CircleShape))
            }
            3->Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                listOf(cyan,mint,amber,orange.copy(.3f),coral.copy(.3f)).forEachIndexed {j,color->
                    Box(Modifier.weight(1f).height(9.dp).background(color,CircleShape)){
                        if(j==2)Ink("▼",10f,mod=Modifier.align(Alignment.Center).offset(y=(-5).dp).requiredHeight(14.dp))
                    }
                }
            }
            4->Meter(.88f,mint)
            5->Meter(steps/12000f,orange)
        }
        H(3f);Ink(note,12.48f,steel,700,17.63f)
    }
}
