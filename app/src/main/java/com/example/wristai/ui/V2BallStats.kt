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
import com.example.voiceai.talkcore.BallSimulation
import kotlinx.coroutines.delay
import kotlin.math.*

@Composable internal fun BallSolo(d:BallSimulation,hr:Int) {
    @Composable fun Value(n:Int,suffix:String,size:Float=32f) {
        Row(if(suffix=="kcal")Modifier.requiredWidth(95.dp).offset(x=9.dp) else Modifier,verticalAlignment=Alignment.Bottom){
            Ink(n.toString(),size,weight=900,line=43f)
            W(3f);Ink(suffix,16f,steel,line=32f)
        }
    }
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
        repeat(2){i->
            NightCard(147,Modifier.weight(1f),14,15){
                Ink(if(i==0)"🏸 我的得分" else "🏆 今晚勝場",14f,slate,900,21f)
                H(4f)
                if(i==0)Value(d.points[2],"分") else Value(d.wins(2),"勝")
                H(4f)
                Meter(if(i==0)d.points[2]/25f else d.wins(2)/4f,if(i==0)amber else mint)
                H(4f)
                Ink(if(i==0)"今晚共打 3 局 · 殺球得分 5" else "2 勝 1 敗 · 連勝 1 場",12.32f,steel,700,17.6f)
            }
        }
    }
    H(10f)
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
        repeat(2){i->
            NightCard(151,Modifier.weight(1f),14,15){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Ink(if(i==0)"❤️ 心率" else "🔥 消耗熱量",14f,slate,900,22f,Modifier.weight(1f))
                    val color=if(i==0)orange else amber
                    Ink(if(i==0)"Z4 乳酸" else "估算",11.52f,color,900,20f,Modifier.background(color.copy(.2f),CircleShape).padding(horizontal=8.dp))
                }
                H(3f)
                if(i==0){
                    Value(hr,"bpm")
                    Box{
                        Row(Modifier.padding(top=4.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)){
                            listOf(cyan,mint,amber,orange,coral).forEach{Spacer(Modifier.weight(1f).height(9.dp).background(it.copy(.32f),CircleShape))}
                        }
                        Ink("▼",12f,line=14f,mod=Modifier.offset(96.dp,(-4).dp))
                    }
                    H(4f);Ink("最高 171 · 手錶心率 · 局間休息降到 118",12.32f,steel,700,17.6f)
                }else{
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Canvas(Modifier.size(52.dp)){
                            val stroke=Stroke(7.dp.toPx(),cap=StrokeCap.Round)
                            drawCircle(track,21.dp.toPx(),style=stroke)
                            drawArc(orange,-90f,234f,false,Offset(5.dp.toPx(),5.dp.toPx()),Size(42.dp.toPx(),42.dp.toPx()),style=stroke)
                        }
                        W(10f)
                        Column{
                            Value(d.kcal,"kcal",30f)
                            Ink("目標 750 · 65%",12.32f,steel,700,17.6f)
                        }
                    }
                    H(2f);Ink("打完自動記進飲食與記錄",12.32f,steel,700)
                }
            }
        }
    }
    H()
    NightCard(175){
        NightTitle("📈 近六週勝場","每週三羽球團")
        Row(Modifier.height(117.dp),horizontalArrangement=Arrangement.spacedBy(9.dp),verticalAlignment=Alignment.Bottom){
            listOf(2,3,1,3,2,2).forEachIndexed{i,n->
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                    Ink(n.toString()+" "+"勝".tr,16f,weight=900)
                    Spacer(Modifier.fillMaxWidth().height((n*18+6).dp).background(ballGold,RoundedCornerShape(9.dp,9.dp,3.dp,3.dp)))
                    H(6f);Ink(listOf("11/12","11/19","11/26","12/03","12/10","今晚")[i],12f,steel)
                }
            }
        }
    }
}

@Composable internal fun BallTeam(d:BallSimulation) {
    NightCard(1087){
        NightTitle("🏆 全組排行","今晚勝場 · 個人得分")
        H(5f)
        d.ranking.forEachIndexed{i,id->
            val wins=d.wins(id)
            val losses=d.losses(id)
            val color=ballColors[id]
            Column(Modifier.heightIn(min=if(i==10)85.dp else 94.dp)){
                if(i!=0)Spacer(Modifier.fillMaxWidth().height(1.dp).background(track))
                H(10.5f)
                Row(verticalAlignment=Alignment.CenterVertically){
                    Ink((i+1).toString(),20f,if(id==2)amber else steel,900,mod=Modifier.width(26.dp).offset(x=(-3).dp),center=true)
                    W(3f)
                    Box(Modifier.size(38.dp).background(color,CircleShape),contentAlignment=Alignment.Center){Ink(ballName(id).takeLast(1),16f)}
                    W(9f)
                    Column(Modifier.weight(1f)){
                        Ink(ballName(id),16f)
                        Ink("%d 勝 %d 敗 · 勝率 %d%%".tr.format(wins,losses,(100.0*wins/max(1,wins+losses)).roundToInt()),11.52f,steel,700)
                    }
                    Column(horizontalAlignment=Alignment.End){
                        Ink(d.points[id].toString(),21f,weight=900)
                        Ink("個人得分",11.52f,steel)
                    }
                }
                H(6f)
                Row(Modifier.padding(start=29.dp),verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.weight(1f)){Meter(d.points[id]/20f,color)}
                    W(57f);Ink(wins.toString(),19f,cyan,900);W(4f);Ink("勝場",11.52f,steel)
                }
            }
        }
    }
    H()
    NightCard(429){
        NightTitle("🔄 雙打搭檔輪替","11 人出席 · 2 面場地")
        H(12f)
        val p=d.pool.map(::ballName)
        repeat(2){i->
            if(i==1){H();Spacer(Modifier.fillMaxWidth().height(1.dp).background(track));H()}
            Row(verticalAlignment=Alignment.CenterVertically){
                val shape=RoundedCornerShape(12.dp)
                Column(Modifier.size(52.dp,62.dp).background(courtDark,shape).border(1.dp,track,shape),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                    Ink((3+i).toString(),19f,amber,900);Ink("號場",11.52f,steel)
                }
                W(10f)
                Column{
                    Ink(if(i==0)"你 ＋ 小芬　vs　阿凱 ＋ 美玲" else p[0]+" ＋ "+p[1]+"　vs　"+p[2]+" ＋ "+p[3],16f)
                    Ink(if(i==0)gameName(d.game)+" "+d.us+" : "+d.them+" · "+(if(d.ended)"已結束".tr else ballName(d.server)+"發球".tr)
                        else "第 1 局 19 : 16 · ".tr+p[0]+"發球".tr,13.12f,steel)
                }
            }
        }
        H(15f)
        Ink("出席輪替：8 人上場、3 人休息，休息的人下一輪優先上場；搭檔重配時大D 避開剛配過的組合，大家都配得到。",13.12f,steel,400,21f,Modifier.padding(horizontal=2.dp))
        @Composable fun Chip(label:String,rest:Boolean=true){
            Row(Modifier.heightIn(min=37.dp).background(courtDark,CircleShape).border(1.dp,track,CircleShape).padding(horizontal=13.dp),
                verticalAlignment=Alignment.CenterVertically){
                Spacer(Modifier.size(9.dp).background(if(rest)amber else mint,CircleShape));W(6f)
                Ink(label,14f,ice,900)
            }
        }
        H()
        Row{Chip(p[4]+" · 休息中".tr);W(8f);Chip(p[5]+" · 休息中".tr)}
        H(7f);Chip(p[6]+" · 休息中".tr)
        H(7f);Chip("下一輪：%s、%s上場".tr.format(p[4],p[5]),false)
    }
}
