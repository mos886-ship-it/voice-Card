package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.RideSimulation
import kotlin.math.*

@Composable internal fun RideTeam(d:RideSimulation) {
    val riders=d.riders.sortedByDescending {it.distance}
    val names=listOf("建宏","阿凱","你 · Dylan","小雯","志明","美玲")
    var share by rememberSaveable {mutableStateOf(true)}
    var status by rememberSaveable {mutableStateOf("全組 6 人 GPS 共享中——誰落隊、誰快到補給點，一眼看完。")}
    val zones=listOf(cyan,mint,amber,orange,coral)
    fun gap(id:Int)=((d.lead-d.riders[id].distance)*1000).roundToInt()
    fun zone(hr:Int)=when {hr<110->0;hr<130->1;hr<155->2;hr<170->3;else->4}
    val shared=riders.filter {share || it.id!=2}
    val label=riders.map {if(gap(it.id)==0)"領騎".tr else "落後".tr+gap(it.id)+"m"}
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        listOf("全組均速","隊伍長度","全組里程").forEachIndexed {i,title->
            NightCard(129,Modifier.weight(1f),13,13) {
                Ink(title,13.6f,slate,900,22f)
                H(3f)
                Row(verticalAlignment=Alignment.Bottom) {
                    Ink(listOf(d.average.f(),d.gap.f(2),d.total.f())[i],23f,line=28f)
                    W(3f);Ink(if(i==0)"km/h" else "km",11.8f,steel)
                }
                H(6f);Meter(listOf(d.average/40,d.gap/1.5,d.total/252)[i].toFloat(),listOf(cyan,amber,mint)[i])
                H(4f)
                Ink(listOf("目標 25 · 快 ".tr+(d.average-25).f(),"6 人全在線上","6 人合計 · 完成 ".tr+(100*d.total/252).roundToInt()+"%")[i],11.8f,steel,line=17f)
            }
        }
    }
    H(10f)
    NightCard(204) {
        NightTitle("🧭 隊伍位置","領騎在最右 · 即時 GPS")
        H(8f)
        BoxWithConstraints(Modifier.fillMaxWidth().height(118.dp)) {
            Spacer(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal=6.dp).height(6.dp)
                .background(Brush.horizontalGradient(listOf(tintNight(Color(0xFF493615)),track,Paper.green)),CircleShape))
            val width=maxWidth
            riders.forEachIndexed {pos,r->
                val self=r.id==2
                val x=width*(.93f-gap(r.id)/1000f*.86f).coerceIn(.07f,.93f)
                Box(Modifier.offset(x-33.dp).width(66.dp).fillMaxHeight()) {
                    Column(Modifier.align(if(pos%2==0)Alignment.TopCenter else Alignment.BottomCenter).padding(vertical=7.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        Ink(names[r.id],11.2f,if(self)amber else ice,line=14f)
                        Ink(label[pos],10.4f,steel,line=13f)
                    }
                    Box(Modifier.align(Alignment.Center).then(if(self)Modifier.border(2.dp,amber,CircleShape) else Modifier).padding(4.dp).shadow(5.dp,CircleShape)) {
                        RideAvatar(r.id,33)
                    }
                }
            }
        }
        H(2f)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Ink("← 落後領騎 1 km",11.52f,steel);Ink("行進方向 →",11.52f,steel)
        }
    }
    H()
    NightCard(637) {
        NightTitle("🏆 即時排行","速度長條 · 心率");H(3f)
        riders.forEachIndexed {i,r->
            val id=r.id
            val role=if(i==0)"領騎" else if(i==5)"壓隊" else ""
            Column(Modifier.fillMaxWidth().heightIn(min=if(i==0)103.dp else 93.8.dp).padding(top=11.dp)) {
                Row(Modifier.heightIn(min=if(role.isEmpty())45.dp else 55.dp),verticalAlignment=Alignment.CenterVertically) {
                    Ink((i+1).toString(),20f,if(id==2)amber else steel,900,mod=Modifier.width(20.dp),center=true)
                    W(9f);RideAvatar(id,38);W(9f)
                    Column(Modifier.weight(1f)) {
                        Ink(names[id],15.68f,line=20f)
                        if(role.isNotEmpty())Ink(" · "+role.tr,11f,amber,line=15f)
                        Ink(r.distance.f(2)+" km · "+if(i==0)"在最前面".tr else label[i],11.52f,steel,line=18f)
                    }
                    if(id!=2 || share) Column(Modifier.testTag("rideHeart$id"),horizontalAlignment=Alignment.End) {
                        Ink(r.hr.toString(),21f,zones[zone(r.hr)],900,24f)
                        Ink("bpm · Z"+(zone(r.hr)+1),11.52f,steel)
                    }
                }
                H(6f)
                Row(Modifier.fillMaxWidth().padding(start=29.dp),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)){Meter((r.speed/40).toFloat(),riderColors[id])}
                    W(20f);Ink(r.speed.f(),20.5f,cyan,900,20f);W(4f);Ink("km/h",12.2f,steel)
                }
                if(i!=5){H(8.8f);Spacer(Modifier.fillMaxWidth().height(1.dp).background(track))}
            }
        }
    }
    H()
    NightCard(309) {
        NightTitle("📏 落隊距離","距領騎多遠");H(9f)
        Box(Modifier.fillMaxWidth()) {
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                riders.forEach {r->
                    val meters=gap(r.id)
                    val delay=(meters*3.6/max(1.0,r.speed)).roundToInt()
                    Row(Modifier.fillMaxWidth().heightIn(min=23.3.dp),verticalAlignment=Alignment.CenterVertically) {
                        RideAvatar(r.id,21);W(6f)
                        Ink(if(r.id==2)"你" else names[r.id],13.6f,if(r.id==2)amber else ice,900,mod=Modifier.width(47.dp))
                        Box(Modifier.weight(1f).height(16.dp).background(tintNight(Color(0xFF0D1628)),Paper.round(5.dp)).border(.7.dp,track,Paper.round(5.dp))) {
                            Spacer(Modifier.fillMaxWidth((meters/1000f).coerceIn(.012f,1f)).fillMaxHeight()
                                .background(if(meters>500)coral else if(meters>250)amber else mint,Paper.round(5.dp)))
                        }
                        Label(if(meters==0)"領騎" else "${meters} m · +"+delay/60+":"+(delay%60).toString().padStart(2,'0'),13.9f,snow,800,20f,Modifier.width(107.dp),spacing=(-.01f),align=androidx.compose.ui.text.style.TextAlign.End)
                    }
                }
            }
            Spacer(Modifier.align(Alignment.Center).offset(x=(-16).dp).height(189.dp).zIndex(1f).width(2.dp).drawBehind {
                drawLine(coral,androidx.compose.ui.geometry.Offset.Zero,androidx.compose.ui.geometry.Offset(0f,size.height),2.dp.toPx(),
                    pathEffect=PathEffect.dashPathEffect(floatArrayOf(8f,7f)))
            })
            Ink("500m 私下提醒線",11f,tintNight(Color(0xFFFF9B9B)),900,mod=Modifier.align(Alignment.TopCenter).offset(33.dp,(-5).dp))
        }
        H(11f)
        Ink("志明、美玲已超過 500 公尺，大D 已私下提醒壓隊美玲與領騎建宏放慢等候——不在群組公開點名。",12.8f,steel,500,21f,Modifier.padding(end=12.dp))
    }
    H()
    NightCard(257) {
        NightTitle("❤️ 全組心率區間",shared.size.toString()+" 人分布".tr);H(12f)
        Row(Modifier.fillMaxWidth().height(26.dp).clip(Paper.round(10.dp)),horizontalArrangement=Arrangement.spacedBy(1.dp)) {
            zones.forEachIndexed {i,c->
                val count=shared.count {zone(it.hr)==i}
                if(count>0) Box(Modifier.weight(if(count==1)1.4f else count.toFloat()).fillMaxHeight().background(c),contentAlignment=Alignment.Center) {
                    Ink(count.toString()+" 人".tr,12f,Paper.navy,900)
                }
            }
        }
        H(9f)
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(13.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            listOf("Z1 恢復","Z2 耐力","Z3 有氧","Z4 乳酸","Z5 極限").forEachIndexed {i,t->
                Row(Modifier.heightIn(min=21.dp),verticalAlignment=Alignment.CenterVertically) {
                    Spacer(Modifier.size(10.dp).background(zones[i],Paper.round(3.dp)));W(5f);Ink(t,12f,slate)
                }
            }
        }
        H(13f)
        val shape=Paper.round(14.dp)
        Row(Modifier.fillMaxWidth().heightIn(min=85.dp).background(tintNight(Color(0xFF0D1628)),shape).border(1.dp,track,shape)
            .touch("分享我的心率給全組"){share=!share;status=if(share)"✓ 你的心率已分享給全組，排行與區間分布即時更新。"
                else "✓ 已關閉心率分享：全組只看得到你的速度與里程，心率只有你自己看得到。"}.padding(horizontal=15.dp,vertical=11.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Ink("分享我的心率給全組",14.4f)
                Ink("關掉後排行只顯示你的速度與里程，心率只有你自己看得到",12.48f,steel,500,19f)
            }
            W(13f)
            Box(Modifier.size(50.dp,30.dp).background(if(share)Paper.green else track,CircleShape).padding(3.dp)) {
                Spacer(Modifier.align(if(share)Alignment.CenterEnd else Alignment.CenterStart).size(24.dp).background(snow,CircleShape))
            }
        }
    }
    H()
    ShareNavCard(RideSimulation.finish,com.example.voiceai.talkcore.LocationShare.rows(d.shareMembers(names.map{it.tr}),RideSimulation.finish),RideSimulation.LENGTH_KM)
    PublishTrackShare("ride","群組騎乘",RideSimulation.finish,d.shareMembers(names),RideSimulation.LENGTH_KM)
    NightActions(listOf("🔔 私下提醒壓隊","📣 語音廣播","🥤 補給點集合"),listOf("不公開點名","全組耳機聽到","21K 等齊再出發"),status,true) {
        status=listOf("✓ 已私下提醒壓隊美玲與領騎建宏放慢等候（志明、美玲 超過 500 公尺）；其他人完全不收到，群組裡不點名。",
            "📣 已語音廣播全組：「前方 2 公里到補給點，到了等齊再出發。」大家耳機直接聽到，不用看手機。",
            "🥤 已設定 21K 補給點集合：先到的人大D 會提醒在補給點等，全員到齊才一起出發；還沒到的人手錶輕震顯示剩餘距離。")[it]
    }
}
