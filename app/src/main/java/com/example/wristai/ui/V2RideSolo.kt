package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.RideSimulation
import kotlin.math.*

@Composable private fun SpeedDial(d:RideSimulation) {
    NightCard(399,pad=11,top=11) {
        Box(Modifier.fillMaxWidth().height(265.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val u=size.width/320
                val center=Offset(160*u,168*u)
                fun point(speed:Double,r:Float):Offset {
                    val a=PI*(1-speed/50)
                    return center+Offset(cos(a).toFloat(),-sin(a).toFloat())*(r*u)
                }
                val arcSize=Size(260*u,260*u)
                val start=Offset(30*u,38*u)
                val stroke=Stroke(17*u,cap=StrokeCap.Round)
                drawArc(track,180f,180f,false,start,arcSize,style=stroke)
                drawArc(Brush.horizontalGradient(0f to mint,.55f to cyan,.82f to amber,1f to coral,startX=30*u,endX=290*u),
                    180f,(d.me.speed*3.6).toFloat(),false,start,arcSize,style=stroke)
                val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color=slate.toArgb();textAlign=android.graphics.Paint.Align.CENTER;textSize=15*u;isFakeBoldText=true
                }
                for(i in 0..50 step 5) {
                    val v=i.toDouble()
                    val major=i%10==0
                    drawLine(if(i>=40)tintNight(Color(0xFFFF9B9B)) else tintNight(Color(0xFF5B7199)),point(v,if(major)100f else 106f),point(v,115f),
                        (if(major)3.5f else 2f)*u,StrokeCap.Round)
                    if(major)point(v,84f).let {drawContext.canvas.nativeCanvas.drawText(i.toString(),it.x,it.y+5*u,paint)}
                }
                drawCircle(snow,7.5f*u,point(24.6,130f));drawCircle(tintNight(Color(0xFF0A1120)),4.5f*u,point(24.6,130f))
                rotate((d.me.speed*3.6-90).toFloat(),center) {
                    drawPath(Path().apply {moveTo(160*u,50*u);lineTo(156.8f*u,168*u);lineTo(163.2f*u,168*u);close()},snow)
                }
                drawCircle(tintNight(Color(0xFF0A1120)),13*u,center);drawCircle(amber,9*u,center)
            }
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom=6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Ink(d.me.speed.f(),59.2f,snow,800,62f,Modifier.offset(y=12.dp))
                Label("KM/H 目前速度",12.8f,cyan,900,15f,modifier=Modifier.offset(y=1.5.dp),spacing=.20f)
            }
        }
        H(2f)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("平均速度","最高速度","配速組目標").forEachIndexed {i,label->
                val shape=Paper.round(13.dp)
                Column(Modifier.weight(1f).heightIn(min=63.dp).background(tintNight(Color(0xFF0D1628)),shape).border(1.dp,track,shape),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                    Ink(label,12f,slate)
                    Row(verticalAlignment=Alignment.Bottom) {
                        Ink(listOf("24.6","38.2","25")[i],23f,line=26f);W(3f);Ink("km/h",11f,steel)
                    }
                }
            }
        }
        H(9f)
        Ink("速度／里程來源：手機 GPS · 連上速度感測器，隧道與樹蔭下更準",12.48f,steel,700,19.34f,Modifier.padding(horizontal=2.dp))
    }
}

@Composable private fun MetricTile(i:Int,d:RideSimulation,mod:Modifier) {
    val percent=(100*d.me.distance/42).roundToInt()
    val title=listOf("🛣 里程","⏱ 騎乘時間","⛰ 累計爬升","❤️ 心率","🔄 踏頻","⚡ 功率","📐 目前坡度","🔥 消耗熱量")[i]
    val source=listOf("$percent%","","GPS＋氣壓計校正","Z3 有氧","藍牙踏頻感測器","功率計實測","高度變化÷距離","估算")[i]
    val value=listOf(d.me.distance.f(2),d.time,(186+d.seconds/9).toString(),d.me.hr.toString(),d.cadence.toString(),d.power.toString(),"+"+d.grade.f(),d.calories.toString())[i]
    val unit=listOf("km","","m","bpm","rpm","W","%","kcal")[i]
    val sub=listOf("全程 42 km · 還剩 ".tr+(42-d.me.distance).f(2)+" km · "+"來源：手機 GPS".tr,
        "移動中佔 92% · 06:30 出發 · 停等 3:48","全程爬升 380 m · 海拔 42 m · GPS 高度以手機氣壓計校正",
        "Z1  Z2  Z3  Z4  Z5 · 最高 168 · 來源：手錶心率","綠色是建議區 80–90 · 平均 82",
        "3 秒平均 · NP 181 W · FTP 220 · 功率計實測","緩上坡 · 前方 600 m 後轉平路","依功率與心率估算 · 騎完自動記進飲食與記錄")[i]
    NightCard(listOf(164,214,171,196)[i/2],mod,pad=14,top=13) {
        val wrap=i in listOf(2,4,6)
        @Composable fun Source() {
            val col=if(i==3 || i==7)amber else cyan
            Box(Modifier.background(col.copy(.16f),CircleShape).padding(horizontal=7.dp,vertical=1.dp)) {
                Ink(source,11f,col,900,17f)
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min=26.dp),verticalAlignment=Alignment.CenterVertically) {
            Ink(title,13.6f,slate,900,21f,Modifier.weight(1f))
            if(!wrap && source.isNotEmpty()) Source()
        }
        if(wrap){H(4f);Box(Modifier.align(Alignment.End)){Source()}}
        H(5f)
        Row(verticalAlignment=Alignment.CenterVertically) {
            if(i==7) {
                Canvas(Modifier.size(54.dp)) {
                    drawCircle(track,20.dp.toPx(),style=Stroke(7.dp.toPx()))
                    drawArc(orange,-90f,min(360f,d.calories*.45f),false,Offset(7.dp.toPx(),7.dp.toPx()),Size(40.dp.toPx(),40.dp.toPx()),style=Stroke(7.dp.toPx(),cap=StrokeCap.Round))
                }
                W(7f)
            }
            Column {
                Row(verticalAlignment=Alignment.Bottom) {
                    Ink(value,if(i==7)28f else if(i==1)30f else 32f,line=33f)
                    if(unit.isNotEmpty()){W(3f);Ink(unit,14.5f,steel,line=24f)}
                }
                if(i==7)Ink("目標 800 · ".tr+(d.calories/8.0).roundToInt()+"%",12f,steel,700,17.5f)
            }
        }
        H(if(i==1)6f else 7f)
        when(i) {
            0->Meter(percent/100f,cyan)
            1->Meter(.92f,mint)
            2,6->Canvas(Modifier.fillMaxWidth().height(34.dp)) {
                val w=size.width;val y=size.height
                val pts=if(i==2)listOf(.25f,.32f,.28f,.48f,.42f,.66f,.58f,.82f,.7f) else listOf(.24f,.58f)
                val path=Path()
                pts.forEachIndexed {n,v->if(n==0)path.moveTo(0f,y*(1-v)) else path.lineTo(w*n/pts.lastIndex,y*(1-v))}
                if(i==6)drawLine(track,Offset(0f,y*.6f),Offset(w,y*.6f),2.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(9f,7f)))
                drawPath(path,if(i==2)mint else orange,style=Stroke(if(i==2)2.5.dp.toPx() else 4.dp.toPx()))
                if(i==2){path.lineTo(w,y);path.lineTo(0f,y);path.close();drawPath(path,mint.copy(.24f))}
                val dot=Offset(w*(if(i==2).45f else .76f),y*(if(i==2).56f else .31f))
                drawCircle(night,6.dp.toPx(),dot);drawCircle(amber,4.dp.toPx(),dot)
            }
            3->Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                listOf(cyan,mint,amber,orange.copy(.3f),coral.copy(.3f)).forEachIndexed {j,color->
                    Box(Modifier.weight(1f).height(9.dp).background(color,CircleShape)){
                        if(j==2)Ink("▼",10f,mod=Modifier.align(Alignment.Center).offset(y=(-5).dp).requiredHeight(14.dp))
                    }
                }
            }
            4->Box(Modifier.fillMaxWidth().height(9.dp).background(track,CircleShape)){
                Spacer(Modifier.offset(x=79.dp).size(19.dp,9.dp).background(mint.copy(.55f)))
                Spacer(Modifier.offset(79.dp,0.dp).requiredSize(16.dp).background(snow,CircleShape).border(3.dp,night,CircleShape))
            }
            5->Row(Modifier.height(34.dp),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.Bottom) {
                repeat(14){j->Spacer(Modifier.weight(1f).height((14+4*cos(j*.33+d.seconds*.12)).dp)
                    .background(Brush.verticalGradient(listOf(amber,orange)),Paper.round(3.dp)))}
            }
        }
        H(3f);Ink(sub,12.48f,steel,700,17.63f,Modifier.padding(end=2.dp))
    }
}

@Composable internal fun RideSolo(d:RideSimulation) {
    SpeedDial(d);H()
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        repeat(4){i->Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            MetricTile(i*2,d,Modifier.weight(1f));MetricTile(i*2+1,d,Modifier.weight(1f))
        }}
    }
    H()
    NightCard(256) {
        var kind by rememberSaveable { mutableIntStateOf(0) }
        NightTitle("📈 趨勢圖","最近 60 秒 · 即時")
        H(10f)
        val color=listOf(cyan,coral,amber)[kind]
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("速度","心率","功率").forEachIndexed {i,text->
                Box(Modifier.weight(1f).heightIn(min=42.dp).background(if(i==kind)color else tintNight(Color(0xFF0D1628)),CircleShape)
                    .border(1.dp,if(i==kind)color else track,CircleShape).touch(text){kind=i},contentAlignment=Alignment.Center) {
                    Ink(text,14.4f,if(i==kind)Paper.navy else slate)
                }
            }
        }
        H(10f)
        val points=d.trend(kind)
        val min=listOf(16,110,60)[kind]
        val max=listOf(36,175,300)[kind]
        Box(Modifier.fillMaxWidth().height(117.dp)) {
            Ink(max.toString(),11.5f,steel)
            Ink(min.toString(),11.5f,steel,mod=Modifier.align(Alignment.BottomStart))
            Canvas(Modifier.fillMaxSize().padding(start=25.dp,top=8.dp,bottom=15.dp,end=6.dp)) {
                val w=size.width;val y=size.height
                repeat(4){n->drawLine(track,Offset(0f,n*y/3),Offset(w,n*y/3),1.dp.toPx())}
                val path=Path()
                var end=Offset.Zero
                points.forEachIndexed {i,v->
                    end=Offset(w*i/points.lastIndex,(y*(max-v)/(max-min)).toFloat())
                    if(i==0)path.moveTo(end.x,end.y) else path.lineTo(end.x,end.y)
                }
                drawPath(path,color,style=Stroke(2.5.dp.toPx()))
                path.lineTo(w,y);path.lineTo(0f,y);path.close();drawPath(path,color.copy(.18f))
                drawCircle(night,6.dp.toPx(),end);drawCircle(snow,3.5.dp.toPx(),end)
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Ink("60 秒前",11.52f,steel);Ink("現在 ".tr+points.last().f(if(kind==0)1 else 0)+listOf(" km/h"," bpm"," W")[kind],11.52f,steel)
        }
    }
    H(10f)
    NightCard(175) {
        NightTitle("🏁 分段均速","每 5 公里一段");H(11f)
        Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            listOf(23.8,25.6,26.4,26.3).forEachIndexed {i,v->
                val color=if(i==3)amber else cyan
                Column(Modifier.weight(1f).height(104.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Bottom) {
                    Ink(v.f(),17f);H(3f)
                    Spacer(Modifier.width(52.dp).height((v*1.94).dp).background(Brush.verticalGradient(listOf(color,if(i==3)tintNight(Color(0xFFE5AB37)) else Paper.blue)),RoundedCornerShape(topStart=9.dp,topEnd=9.dp)))
                    H(5f);Ink(listOf("0–5K","5–10K","10–15K","15K–現在")[i],11f,slate)
                }
            }
        }
    }
}
