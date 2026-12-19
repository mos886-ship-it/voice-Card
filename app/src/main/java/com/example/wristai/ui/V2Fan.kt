package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.wristai.R

/** Polar placement and ring dividers from the supplied .fan and .fan-item rules. */
@Composable internal fun V2Fan(close:()->Unit,open:(String)->Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Paper.navy.copy(.45f)).touch("closeFan",close),
        contentAlignment=Alignment.BottomCenter) {
        val w=minOf(360f,maxWidth.value*.97f)
        val scale=w/360f
        val gold=tint(Color(0xFFE8B33C))
        Box(Modifier.size(w.dp,(214*scale).dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val u=size.width/360f
                fun disc(r:Float,fill:Color,stroke:Color,thickness:Float) {
                    val origin=Offset((180-r)*u,(214-r)*u)
                    val dimensions=Size(2*r*u,2*r*u)
                    drawArc(fill,180f,180f,true,origin,dimensions)
                    drawArc(stroke,180f,180f,false,origin,dimensions,style=Stroke(thickness*u))
                }
                disc(178.5f,Paper.second,Paper.gold,3f)
                for((from,to) in listOf(109 to 64,251 to 296))
                    drawLine(gold.copy(.4f),Offset(from*u,130*u),Offset(to*u,76*u),1.6f*u)
                drawLine(gold.copy(.4f),Offset(180*u,104*u),Offset(180*u,34*u),1.6f*u)
                disc(109f,Paper.navy,gold.copy(.65f),2f)
                drawArc(gold,180f,180f,false,Offset(102*u,136*u),Size(156*u,156*u),
                    style=Stroke(2*u,cap=StrokeCap.Round,pathEffect=PathEffect.dashPathEffect(floatArrayOf(u,7*u))))
            }
            listOf("說話記錄","飲食／拍照美食","錄音報告","即時翻譯").forEachIndexed { i,title ->
                val x=listOf(.3125f,.426f,.574f,.6875f)[i]*w
                val y=(if(i==0 || i==3) .818f else .657f)*214*scale
                val dx=listOf(-.161f,-.064f,.064f,.161f)[i]*w
                val dy=(if(i==0 || i==3) -.093f else -.175f)*w
                val border=listOf(Paper.blueFrame,Paper.goldFrame,Paper.redFrame,Paper.greenFrame)[i]
                val icon=listOf(R.raw.v2_say,R.raw.v2_food_photo,R.raw.v2_recording_report,R.raw.v2_translate)[i]
                val click={open(listOf("say","food","record","translate")[i])}              // 「拍」改進飲食頁（飲食／拍照美食；飲食頁最上面一顆大按鈕開拍照辨識）
                Box(Modifier.offset((x-.075f*w).dp,(y-.075f*w).dp).size((w*.15f).dp)
                    .shadow(6.dp,CircleShape).background(Paper.card,CircleShape)
                    .border((w*.0085f).dp,border,CircleShape).touch(title,click),contentAlignment=Alignment.Center) {
                    Bird(icon,w*.118f,keep=true)                                                 // 扇形是操作鈕：不跟主題濾成灰（水墨主題也保色）
                }
                val labelW=(if(i==1) .36f else .21f)*w                                        // 「飲食／拍照美食」字長，標籤欄加寬
                Column(Modifier.offset((x+dx-labelW/2).dp,(y+dy-.05f*w).dp).width(labelW.dp)
                    .touch("fanText$i",click),horizontalAlignment=Alignment.CenterHorizontally) {
                    Label(title,.043f*w,Paper.card,700,.0559f*w)
                    Label(listOf("說給大D聽","拍美食","整理成重點","國台客互譯")[i],.033f*w,tint(Color(0xFFE8D9AE)),400,.0429f*w)
                }
            }
        }
    }
}
