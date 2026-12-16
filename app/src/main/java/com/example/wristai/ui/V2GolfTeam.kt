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
import com.example.voiceai.talkcore.GolfSimulation
import kotlinx.coroutines.delay
import kotlin.math.*
import com.example.voiceai.talkcore.GolfSimulation.Companion.format

private val flights get()=listOf(cyan,amber,mint,tintNight(Color(0xFFFF9B9B)))
private val shades get()=listOf(1,7,3,6,0,2,1,4,4,6,8,9,3,7,1,4).map{ballColors[it]}
private fun groupName(i:Int)="ABCD"[i]+" 組".tr
private fun tee(i:Int)=GolfSimulation.tees[i]+" 開球".tr

@Composable private fun Flights(d:GolfSimulation,elapsed:Int,choose:(Int)->Unit){
    NightCard(645,pad=15,top=13){
        Ink("同學高爾夫球隊 · 月例賽",15.68f,line=26f)
        H(8f)
        Row{
            Ink("青山球場 18 洞 · Par 72",12.8f,slate,700,23f,Modifier.weight(1f))
            Ink("已打 %d:%02d:%02d".tr.format(elapsed/3600,elapsed/60%60,elapsed%60),13.76f,cyan,900,23f)
        }
        H(7.5f)
        GolfNote("大群組 16 人分 4 小組，每組 4 人、每 8 分鐘一組開球；團體賽每組取最佳 3 人成績。點任一小組看它的成員與進度。")
        repeat(2){r->
            H(if(r==0)9f else 10f)
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                repeat(2){c->
                    val i=r*2+c
                    val active=d.selected==i
                    val shape=Paper.round(15.dp)
                    val n=format(d.teamScore(i))
                    Column(Modifier.weight(1f).heightIn(min=if(r==0)179.dp else 158.dp)
                        .background(if(active)deepGrass else grass,shape).border(if(active)2.dp else 1.dp,if(active)flights[i] else turf,shape)
                        .touch("golfFlight$i"){choose(i)}.padding(horizontal=13.dp),verticalArrangement=Arrangement.Center){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Spacer(Modifier.size(11.dp).background(flights[i],CircleShape));W(6f)
                            Ink(groupName(i)+if(i==1)" · 你這組".tr else "",16f,weight=900,line=24f,mod=Modifier.weight(1f))
                            if(i!=1)Ink(tee(i),11.52f,leaf)
                        }
                        if(i==1)Ink(tee(i),11.52f,leaf,line=22f,mod=Modifier.align(Alignment.End))
                        H(5f)
                        Row{
                            Ink(n,24f,weight=900,line=31f)
                            W(6f)
                            Ink("團體（最佳 3 人）",11.2f,leaf,800,19f,Modifier.padding(top=9.dp))
                        }
                        H(7f)
                        Box(Modifier.fillMaxWidth().height(7.dp).background(deepGrass,CircleShape)){
                            Spacer(Modifier.fillMaxWidth(d.thru(i)/18f).fillMaxHeight().background(flights[i],CircleShape))
                        }
                        H(6f)
                        Ink("打到第 %d 洞 · 已完成 %d 洞 · 組長 %s".tr.format(d.current(i),d.thru(i),d.players[i*4].name),11.52f,leaf,800,17.6f)
                    }
                }
            }
        }
        H(10f)
        val team=d.selected
        @Composable fun Chip(n:Int){
            val id=team*4+n
            val color=when {n<0->flights[team];id==5->amber;else->turf}
            Row(Modifier.heightIn(min=37.dp).background(grass,CircleShape).border(1.dp,color,CircleShape).padding(horizontal=13.dp),
                verticalAlignment=Alignment.CenterVertically){
                if(n<0)Ink(groupName(team)+"成員".tr,13.5f,tintNight(Color(0xFFDCEFE2)))
                else{
                    val p=d.players[id]
                    Spacer(Modifier.size(9.dp).background(shades[id],CircleShape));W(6f)
                    Ink(p.name,13.5f,if(id==5)amber else tintNight(Color(0xFFDCEFE2)))
                    W(6f);Ink("%s · 差點 %d".tr.format(format(p.toPar),p.handicap),11.2f,leaf)
                }
            }
        }
        Row{Chip(-1);W(7f);Chip(0)}
        H(7f);Row{Chip(1);W(7f);Chip(2)}
        H(7f);Chip(3)
    }
}

@Composable private fun Ranks(d:GolfSimulation,team:Boolean){
    val ids=if(team)d.teams else d.ranking
    NightCard(if(team)492 else 1714){
        if(team)NightTitle("👥 小組團體賽","每組取最佳 3 人 · 相對標準桿")
        else NightTitle("🏆 個人淨桿總排行","大群組 16 人 · 含差點")
        H(5f)
        ids.forEachIndexed {i,id->
            val g=if(team)id else id/4
            val me=if(team)id==1 else id==5
            val p=d.players[id]
            val score=if(team)d.teamScore(id) else p.net
            val tall=me || !team
            Column(Modifier.heightIn(min=((if(tall)103.8 else 94.0)-if(i==ids.lastIndex)9 else 0).dp)){
                if(i!=0)Spacer(Modifier.fillMaxWidth().height(1.dp).background(track))
                H(if(team)8f else 10f)
                Row(verticalAlignment=Alignment.CenterVertically){
                    Ink((i+1).toString(),20f,if(me)amber else steel,900,mod=Modifier.width(26.dp).offset(x=(-3).dp),center=true)
                    W(3f)
                    Box(Modifier.size(38.dp).background(if(team)flights[g] else shades[id],CircleShape),contentAlignment=Alignment.Center){
                        Ink(if(team)"ABCD"[g].toString() else p.name.takeLast(1),16f,if(team)courtDark else snow)
                    }
                    W(9f)
                    Column(Modifier.weight(1f)){
                        Ink(if(team)groupName(g) else p.name,16f,line=21f)
                        if(tall)Ink(if(team)"· 你這組" else "· "+groupName(g),11.52f,amber,line=16f)
                        Ink(if(team)d.players.subList(g*4,g*4+4).joinToString("、"){it.name.tr}
                            else "總桿 %s · 差點 %d · 已打 %d 洞".tr.format(format(p.toPar),p.handicap,d.thru(g)),11.52f,steel,700,17f)
                    }
                    Column(horizontalAlignment=Alignment.End){
                        Ink(format(score),21f,weight=900)
                        Ink(if(team)"團體成績" else "淨桿",11.52f,steel)
                    }
                }
                H(6f)
                Row(Modifier.padding(start=29.dp),verticalAlignment=Alignment.CenterVertically){
                    val ratio=if(team)1f-(score-d.teamScore(ids.first()))*.06f else 1f-(score+5)*.09f
                    Box(Modifier.weight(1f)){Meter(max(.06f,ratio),flights[g])}
                    W(9f);Ink(if(team)holeName(d.current(g)) else groupName(g),19f,cyan,900)
                    W(4f);Ink(if(team)"進行中" else tee(g),11.52f,steel)
                }
            }
        }
        if(team){
            H(8f)
            Ink("各組開球時間不同、已打洞數不同，用相對標準桿比較才公平；第 4 人的成績不計團體，但個人淨桿照算。",12.85f,steel,400,21f,Modifier.padding(horizontal=2.dp))
        }
    }
}

@Composable private fun Award(icon:String,title:String,detail:String,amount:String,sub:String,height:Int=65){
    Row(Modifier.heightIn(min=height.dp),verticalAlignment=Alignment.CenterVertically){
        Ink(icon,21f,mod=Modifier.width(37.dp))
        Column(Modifier.weight(1f)){
            Ink(title,15.36f,line=22f)
            Ink(detail,12.32f,leaf,700,18f)
        }
        W(7f)
        Column(horizontalAlignment=Alignment.End){
            Ink(amount,17.6f,amber,900)
            Ink(sub,12.32f,leaf)
        }
    }
    if(height!=73)Spacer(Modifier.fillMaxWidth().height(1.dp).background(track))
}

@Composable internal fun GolfTeam(d:GolfSimulation,elapsed:Int,choose:(Int)->Unit){
    Flights(d,elapsed,choose)
    H();Ranks(d,true)
    H();Ranks(d,false)
    H()
    NightCard(243){
        NightTitle("⏱ 各組節奏","目標每洞 13 分鐘")
        GolfSimulation.pace.forEachIndexed{i,n->
            H(10f)
            Row(verticalAlignment=Alignment.CenterVertically){
                Ink(groupName(i),13.12f,if(i==1)amber else ice,line=23f,mod=Modifier.width(74.dp))
                Box(Modifier.weight(1f).height(17.dp).background(courtDark,Paper.round(6.dp))){
                    Spacer(Modifier.fillMaxHeight().fillMaxWidth(n/16f).background(if(n>=12)coral else if(n>=8)amber else mint,Paper.round(6.dp)))
                }
                W(10f);Ink("第 %d 洞 · 慢 %d 分".tr.format(d.current(i),n),13.12f,weight=900,mod=Modifier.width(116.dp),center=true)
            }
        }
        H(12f)
        GolfNote("D 組落後節奏 14 分鐘，大D 已私下提醒 D 組組長加快——不在大群組公開點名。")
    }
    H()
    NightCard(260){
        NightTitle("🎁 特別獎","賽後餐敘頒獎")
        Award("🎯","最近洞獎 · 第 6 洞 Par 3","目前領先：小芬（B 組）","1.8 m","距洞口")
        Award("🚀","最遠開球獎 · 第 9 洞","A 組已開球，B、C、D 組待挑戰","268 碼","建宏（A 組）")
        Award("💰","一桿進洞獎金池","每人 NT$1,000 · 沒人進洞滾入下個月","NT$16,000","累積中",73)
    }
    H()
    NightCard(237){
        NightTitle("🧾 費用分攤","果嶺費＋球車＋餐敘")
        Award("💳","每人 NT$3,200","已繳 11／16 人 · 建宏先墊","NT$51,200","全體總額")
        Award("🏆","一桿進洞獎金池另計","每人 NT$1,000 · 沒人進洞滾入下個月","NT$16,000","累積中",82)
        H(12f)
        Ink("未繳的 5 人大D 只私下提醒，不在球隊群組公開點名。",12.32f,steel,400,21f,Modifier.padding(horizontal=2.dp))
    }
}
