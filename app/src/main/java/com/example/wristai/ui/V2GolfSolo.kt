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

@Composable internal fun GolfSolo(d:GolfSimulation) {
    val colors=listOf(mint,amber,cyan,orange)
    val values=listOf(d.gross.toString(),format(d.net),d.hitRate.toString(),d.puttsTotal.toString())
    val bars=listOf(d.scores.size/18f,.62f,d.hitRate/100f,d.puttsTotal/36f)
    val info=listOf("%s · 已打 %d 洞 · 差點 18".tr.format(format(d.relative),d.scores.size),
        "全體 16 人暫居 第 %d · Stableford %d 分".tr.format(d.ranking.indexOf(5)+1,d.stable),
        "%d 個 Par 4／5 開球中 %d 次上球道".tr.format(d.chances,d.hits),
        "平均 %s 推／洞 · GIR %d／%d".tr.format((d.puttsTotal.toDouble()/d.scores.size).f(2),d.greens,d.scores.size))
    repeat(2){r->
        H(if(r==0)10.5f else 9.5f)
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
            repeat(2){c->
                val i=r*2+c
                NightCard(146,Modifier.weight(1f),14,15){
                    Ink(listOf("⛳ 我的總桿","🏆 淨桿成績","🎯 上球道率","🕳 推桿")[i],14f,slate,900,21f)
                    H(4f)
                    Row(verticalAlignment=Alignment.Bottom){
                        Ink(values[i],33f,weight=900,line=43f)
                        W(3f);Ink(listOf("桿","淨桿","%","推")[i],16f,steel,line=32f)
                    }
                    H(4f);Meter(bars[i],colors[i])
                    H(4f);Ink(info[i],12.32f,steel,700,17.6f)
                }
            }
        }
    }
    H()
    NightCard(282){
        NightTitle("📋 我的記分卡","藍底標準桿 · 綠框博蒂 · 黃字柏忌")
        repeat(2){r->
            H(11.5f)
            val scores=d.scores.drop(r*9).take(9)
            Row{
                Ink(if(r==0)"前九洞 OUT" else "後九洞 IN",12f,leaf,900,20f,Modifier.weight(1f))
                Ink(if(scores.isEmpty())"尚未開始" else "%d 桿 · %d 洞".tr.format(scores.sum(),scores.size),12f,line=20f)
            }
            H(8f)
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                repeat(9){c->
                    val i=r*9+c
                    val par=GolfSimulation.pars[i]
                    val n=scores.getOrNull(c)
                    val active=i==d.scores.size
                    val color=when{
                        active->amber
                        n==null->turf
                        n<par->mint
                        n==par->snow
                        n==par+1->amber
                        else->tintNight(Color(0xFFFF9B9B))
                    }
                    val shape=Paper.round(8.dp)
                    Column(Modifier.weight(1f).heightIn(min=56.dp).background(grass,shape)
                        .border(if(active)2.dp else 1.dp,if(active || color==mint)color else turf,shape),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                        Ink("%d 洞".tr.format(i+1),9.4f,leaf,900,13f)
                        Ink("Par "+par,9f,leaf.copy(.66f),800,12f)
                        Ink(n?.toString()?:if(active)"▶" else "—",16f,color,900,20f)
                    }
                }
            }
        }
        H()
        Row(verticalAlignment=Alignment.CenterVertically){
            listOf("博蒂以下","標準桿","柏忌","雙柏忌以上").forEachIndexed{i,label->
                if(i>0)W(13f)
                Spacer(Modifier.size(10.dp).background(listOf(mint,snow,amber,tintNight(Color(0xFFFF9B9B)))[i],Paper.round(3.dp)))
                W(5f);Ink(label,11.52f,leaf,line=20f)
            }
        }
    }
    H()
    NightCard(228){
        NightTitle("📈 近五場總桿","月例賽 · 18 洞")
        Row(Modifier.height(117.dp),horizontalArrangement=Arrangement.spacedBy(9.dp),verticalAlignment=Alignment.Bottom){
            listOf(94,92,95,90,91).forEachIndexed{i,n->
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                    Ink(n.toString(),16f,weight=900)
                    Spacer(Modifier.fillMaxWidth().height(((104-n)*5).dp).background(
                        Brush.verticalGradient(listOf(mint,tintNight(Color(0xFF2E7D5B)))),RoundedCornerShape(9.dp,9.dp,3.dp,3.dp)))
                    H(6f);Ink("%d月".tr.format(7+i),12f,steel)
                }
            }
        }
        H(12f)
        GolfNote("差點依近五場自動調整；這場打完，大D 把記分卡貼上球隊佈告欄並更新差點。")
    }
}

@Composable internal fun GolfNote(text:String) {
    Ink(text,12.62f,steel,400,21f,Modifier.padding(horizontal=2.dp))
}
