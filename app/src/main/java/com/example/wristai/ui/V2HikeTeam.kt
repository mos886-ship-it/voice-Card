package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.HikeSimulation
import kotlin.math.roundToInt

internal val hikeNames=listOf("阿哲","小芬","建宏","你","美玲","小雯","阿凱","志明")
private val hikeColors get()=listOf(Paper.blue,Paper.green,tintNight(Color(0xFF7A5A06)),Paper.gold,Paper.red,tintNight(Color(0xFF2A9BC4)),tintNight(Color(0xFF5B4A8A)),Paper.muted)
@Composable private fun HikerAvatar(id:Int,n:Int) {
    Box(Modifier.size(n.dp).background(hikeColors[id],CircleShape),contentAlignment=Alignment.Center){
        Ink(hikeNames[id].takeLast(1),if(n==38)16f else 14f,weight=900)
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun HikeTeam(d:HikeSimulation) {
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        listOf("全組步速","隊伍長度","攻頂進度").forEachIndexed {i,title->
            NightCard(129,Modifier.weight(1f),13,13) {
                Ink(title,13.6f,slate,900,22f)
                H(3f)
                Row(verticalAlignment=Alignment.Bottom) {
                    Ink(listOf("15:10",d.gap(d.team.last()).roundToInt().toString(),d.team.count {it.left==0}.toString())[i],22f,line=28f)
                    W(3f);Ink(listOf("/km","m","/8 人")[i],11.8f,steel)
                }
                H(6f);Meter(listOf(.56f,(d.gap(d.team.last())/800).toFloat(),d.team.count {it.left==0}/8f)[i],listOf(mint,amber,mint)[i])
                H(4f)
                Ink(listOf("領隊配速 15 分/km","8 人全在線上","最快距主峰 ".tr+(d.team.first().left/1000.0).f(2)+" km")[i],11.8f,steel,line=17f)
            }
        }
    }
    H(10f)
    NightCard(204) {
        NightTitle("🧭 隊伍位置","沿步道 · 領隊在最右")
        H(8f)
        BoxWithConstraints(Modifier.fillMaxWidth().height(118.dp)) {
            Spacer(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal=6.dp).height(6.dp)
                .background(Brush.horizontalGradient(listOf(tintNight(Color(0xFF493615)),track,Paper.green)),CircleShape))
            val width=maxWidth
            d.team.forEach {r->
                val x=width*(.96f-(d.gap(r)/800).toFloat()*.92f).coerceIn(.04f,.96f)
                Box(Modifier.offset(x-38.dp).width(76.dp).fillMaxHeight().zIndex(if(r.id==3)10f else r.id.toFloat())) {
                    Column(Modifier.align(if(r.id%2==0)Alignment.TopCenter else Alignment.BottomCenter).padding(vertical=7.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        Ink(hikeNames[r.id],11.2f,if(r.id==3)amber else ice,line=14f)
                        Ink(if(r.left==0)"已攻頂" else "距主峰 ".tr+r.left+"m",10.4f,steel,line=13f)
                    }
                    Box(Modifier.align(Alignment.Center).then(if(r.id==3)Modifier.border(2.dp,amber,CircleShape) else Modifier).padding(4.dp).shadow(5.dp,CircleShape)) {
                        HikerAvatar(r.id,33)
                    }
                }
            }
        }
        H(2f)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Ink("← 落後領隊 800m",11.52f,steel);Ink("攻頂方向 →",11.52f,steel)
        }
    }
    H()
    NightCard(825) {
        NightTitle("🏆 即時排行","距主峰距離 · 海拔 · 心率");H(2f)
        d.team.forEachIndexed {i,r->
            Column(Modifier.fillMaxWidth().heightIn(min=if(i==0)103.5.dp else 93.65.dp).padding(top=11.dp)) {
                Row(Modifier.heightIn(min=if(i==0 || i==7)55.dp else 45.dp),verticalAlignment=Alignment.CenterVertically) {
                    Ink((i+1).toString(),20f,if(i==3)amber else steel,900,mod=Modifier.width(20.dp),center=true)
                    W(9f);HikerAvatar(i,38);W(9f)
                    Column(Modifier.weight(1f)) {
                        Ink(hikeNames[i],15.68f,line=20f)
                        if(i==0 || i==7)Ink(if(i==0)" · 領隊" else " · 壓隊",11f,amber,line=15f)
                        Ink("海拔 ".tr+r.altitude+"m · "+"已走 ".tr+r.distance.f(2)+" km",11.52f,steel,line=18f)
                    }
                    Column(horizontalAlignment=Alignment.End) {
                        Ink(r.heart.toString(),21f,snow,900,24f)
                        Ink("bpm 心率",11.52f,steel)
                    }
                }
                H(6f)
                Row(Modifier.fillMaxWidth().padding(start=29.dp),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)){Meter((r.distance/2.4).toFloat(),hikeColors[i])}
                    W(9f);Ink(if(r.left==0)"🚩 已攻頂" else r.left.toString(),20f,cyan,900,20f)
                    if(r.left>0){W(4f);Ink("m 到主峰",11.52f,steel)}
                }
                if(i!=7){H(8f);Spacer(Modifier.fillMaxWidth().height(1.dp).background(track))}
            }
        }
    }
    H()
    NightCard(397) {
        NightTitle("📏 落隊距離","距領隊多遠");H(9f)
        Box(Modifier.fillMaxWidth()) {
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                d.team.forEach {r->
                    val meters=d.gap(r).roundToInt()
                    Row(Modifier.fillMaxWidth().heightIn(min=23.3.dp),verticalAlignment=Alignment.CenterVertically) {
                        Ink(hikeNames[r.id],13.6f,if(r.id==3)amber else ice,900,mod=Modifier.width(74.dp))
                        Box(Modifier.weight(1f).height(16.dp).background(tintNight(Color(0xFF0D1628)),Paper.round(5.dp)).border(.7.dp,track,Paper.round(5.dp))) {
                            Spacer(Modifier.fillMaxWidth((meters/600f).coerceIn(0f,1f)).fillMaxHeight()
                                .background(if(meters>300)coral else if(meters>180)amber else mint,Paper.round(5.dp)))
                        }
                        Label(if(meters==0)"領隊" else "落後 ".tr+meters+" m",13.9f,snow,800,20f,Modifier.width(107.dp),align=TextAlign.End)
                    }
                }
            }
            Spacer(Modifier.align(Alignment.Center).offset(x=(-25).dp).height(256.dp).width(2.dp).zIndex(1f).drawBehind {
                drawLine(coral,Offset.Zero,Offset(0f,size.height),2.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(8f,7f)))
            })
            Ink("300m 私下提醒線",11f,tintNight(Color(0xFFFF9B9B)),mod=Modifier.align(Alignment.TopCenter).offset(24.dp,(-5).dp))
        }
        H(11f)
        Ink(if(d.behind.isEmpty())"全員都在 300 公尺內，隊形很整齊，不需要提醒任何人。"
            else d.behind.joinToString("、"){hikeNames[it.id]}+" 已超過 300 公尺，大D 已私下提醒壓隊與領隊阿哲在休息點等候——不在群組公開點名。".tr,12.8f,steel,500,21f)
    }
    H()
    NightCard(158) {
        NightTitle("❤️ 全組心率區間","8 人分布");H(12f)
        val zones=listOf(cyan,mint,amber,orange,coral)
        Row(Modifier.fillMaxWidth().height(26.dp).clip(Paper.round(10.dp)),horizontalArrangement=Arrangement.spacedBy(1.dp)) {
            zones.forEachIndexed {i,c->
                val count=d.team.count {HikeSimulation.zone(it.heart)==i}
                if(count>0) Box(Modifier.weight(count+.3f).fillMaxHeight().background(c),contentAlignment=Alignment.Center) {
                    Ink(count.toString()+" 人".tr,12f,Paper.navy,900)
                }
            }
        }
        H(9f)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(13.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            listOf("Z1 恢復","Z2 耐力","Z3 有氧","Z4 乳酸","Z5 極限").forEachIndexed {i,t->
                Row(Modifier.heightIn(min=21.dp),verticalAlignment=Alignment.CenterVertically) {
                    Spacer(Modifier.size(10.dp).background(zones[i],Paper.round(3.dp)));W(5f);Ink(t,12f,slate)
                }
            }
        }
    }
}
