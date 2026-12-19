package com.example.wristai.ui

import android.graphics.Bitmap
import androidx.annotation.RawRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.caverock.androidsvg.SVG
import com.example.voiceai.shared.tr
import com.example.wristai.AccountCall
import com.example.wristai.DylanMood
import com.example.wristai.R

/** Colors from design-tokens.json in the December V2 handoff；換主題時跟著變（V2Look）。 */
internal object Paper {
    val ground get()=V2Look.t.ground
    val inset get()=V2Look.t.inset
    val navy get()=V2Look.t.navy
    val second get()=V2Look.t.second
    val muted get()=V2Look.t.muted
    val gold get()=V2Look.t.gold
    val cream get()=V2Look.t.cream
    val blue get()=V2Look.t.blue
    val red get()=V2Look.t.red
    val green get()=V2Look.t.green
    val line get()=V2Look.t.line
    val darkLine get()=V2Look.t.darkLine
    val goldFrame get()=V2Look.t.goldFrame
    val blueFrame get()=V2Look.t.blueFrame
    val redFrame get()=V2Look.t.redFrame
    val greenFrame get()=V2Look.t.greenFrame
    val card get()=V2Look.t.card
    val sel get()=V2Look.t.sel
    val onSel get()=V2Look.t.onSel
    val check get()=V2Look.t.check ?: V2Look.t.sel
    val onCheck get()=V2Look.t.onCheck ?: V2Look.t.onSel
    val action get()=V2Look.t.action
    val onAction get()=V2Look.t.onAction
    val pill get()=V2Look.pill
    fun round(r:Dp)=V2Look.round(r)
}

@Composable internal fun Bird(@RawRes id:Int,size:Float,dim:Boolean=false,keep:Boolean=false) {
    val context=LocalContext.current
    val pixels=with(LocalDensity.current) {size.dp.roundToPx()}
    val key=remember(id) { context.resources.getResourceEntryName(id).removePrefix("v2_") }
    val file=V2Look.t.iconFiles[key]                                                     // 主題套件換的圖示
    val bitmap=remember(id,pixels,file?.path) {
        val out=Bitmap.createBitmap(pixels,pixels,Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(out)
        if(file!=null && file.extension.lowercase()!="svg") android.graphics.BitmapFactory.decodeFile(file.path)?.let { b ->
            canvas.drawBitmap(b,null,android.graphics.Rect(0,0,pixels,pixels),android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        } else {
            val svg=(if(file!=null) file.inputStream() else context.resources.openRawResource(id)).use { SVG.getFromInputStream(it) }
            svg.documentWidth=pixels.toFloat()
            svg.documentHeight=pixels.toFloat()
            svg.renderToCanvas(canvas)
        }
        out.asImageBitmap()
    }
    val tone=iconToneMatrix(V2Look.t.iconTone)
    val matrix=if(keep) null else if(dim) ColorMatrix().apply {setToSaturation(.7f)}.also { m -> tone?.let { m.timesAssign(it) } } else tone
    Image(bitmap,null,Modifier.size(size.dp),alpha=if(dim) .72f else 1f,colorFilter=matrix?.let { ColorFilter.colorMatrix(it) })
}

/**
 * 會動的大D（預覽「05 · 讓 App 活著」）：用既有的中央大D 藍鵲資產（v2_center）加動作，不重畫、不叫使用者按。
 * 待機＝輕輕呼吸；聆聽＝歪頭；思考／提醒＝左右晃（提醒更快）；慶祝＝跳一下；休息（22:00–05:59）＝變暗睡著。
 * 來電時自動揮翅提醒。
 */
@Composable internal fun AnimatedDylan(size: Float = 56f) {
    val base by DylanMood.mood.collectAsState()
    val incoming by AccountCall.incoming.collectAsState()
    val mood = if (incoming != null) DylanMood.State.REMINDING else base
    LaunchedEffect(mood) { if (mood == DylanMood.State.CELEBRATE) { kotlinx.coroutines.delay(2600); DylanMood.celebrateDone() } }
    LaunchedEffect(Unit) { while (true) { DylanMood.refresh(); kotlinx.coroutines.delay(60_000) } }
    val t = rememberInfiniteTransition(label = "dylan")
    val rot by t.animateFloat(
        initialValue = if (mood == DylanMood.State.LISTENING || mood == DylanMood.State.REST) -8f else -5f,
        targetValue = if (mood == DylanMood.State.LISTENING || mood == DylanMood.State.REST) 8f else 5f,
        animationSpec = infiniteRepeatable(
            tween(
                when (mood) {
                    DylanMood.State.LISTENING -> 1400
                    DylanMood.State.THINKING -> 560
                    DylanMood.State.REMINDING -> 340
                    DylanMood.State.REST -> 2400
                    else -> 2600
                }, easing = if (mood == DylanMood.State.THINKING || mood == DylanMood.State.REMINDING) LinearEasing else FastOutSlowInEasing
            ), RepeatMode.Reverse
        ), label = "rot"
    )
    // 待機／思考／慶祝時才呼吸縮放；待機不發光催眠（照預覽：不靠光暈催人按）
    val scale by t.animateFloat(
        initialValue = 1f,
        targetValue = when (mood) {
            DylanMood.State.IDLE -> 1.035f
            DylanMood.State.CELEBRATE -> 1.06f
            DylanMood.State.REMINDING -> 1.05f
            DylanMood.State.REST -> 1.0f
            else -> 1f
        },
        animationSpec = infiniteRepeatable(
            tween(if (mood == DylanMood.State.CELEBRATE) 300 else if (mood == DylanMood.State.REMINDING) 340 else 1600, easing = FastOutSlowInEasing), RepeatMode.Reverse
        ), label = "scale"
    )
    val hop by t.animateFloat(initialValue = 0f, targetValue = if (mood == DylanMood.State.CELEBRATE) -10f else 0f,
        animationSpec = infiniteRepeatable(tween(300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "hop")
    val idleRot = if (mood == DylanMood.State.IDLE) 0f else 1f
    val context = LocalContext.current
    val pixels = with(LocalDensity.current) { size.dp.roundToPx() }
    val key = remember { "center" }
    val file = V2Look.t.iconFiles[key]
    val bitmap = remember(pixels, file?.path) {
        val out = Bitmap.createBitmap(pixels, pixels, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        if (file != null && file.extension.lowercase() != "svg") android.graphics.BitmapFactory.decodeFile(file.path)?.let { b ->
            canvas.drawBitmap(b, null, android.graphics.Rect(0, 0, pixels, pixels), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        } else {
            val svg = (if (file != null) file.inputStream() else context.resources.openRawResource(R.raw.v2_center)).use { SVG.getFromInputStream(it) }
            svg.documentWidth = pixels.toFloat(); svg.documentHeight = pixels.toFloat(); svg.renderToCanvas(canvas)
        }
        out.asImageBitmap()
    }
    Image(bitmap, null, Modifier.size(size.dp).graphicsLayer {
        rotationZ = rot * idleRot
        scaleX = scale; scaleY = scale
        translationY = hop.dp.toPx()
        alpha = if (mood == DylanMood.State.REST) 0.62f else 1f
    })
}

/** 透明底 SVG 圖示上色（用 alpha 遮罩上色票）：白底按鈕用深藍、深色按鈕用紙白，換背景也保對比。 */
@Composable internal fun TintIcon(@RawRes id:Int,size:Float,tint:androidx.compose.ui.graphics.Color) {
    val context=LocalContext.current
    val pixels=with(LocalDensity.current) {size.dp.roundToPx()}
    val bitmap=remember(id,pixels) {
        val out=Bitmap.createBitmap(pixels,pixels,Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(out)
        val svg=context.resources.openRawResource(id).use { SVG.getFromInputStream(it) }
        svg.documentWidth=pixels.toFloat(); svg.documentHeight=pixels.toFloat()
        svg.renderToCanvas(canvas)
        out.asImageBitmap()
    }
    Image(bitmap,null,Modifier.size(size.dp),
        colorFilter=androidx.compose.ui.graphics.ColorFilter.tint(tint,androidx.compose.ui.graphics.BlendMode.SrcIn))
}

@Composable internal fun Label(text:String,size:Float=16f,color:Color=Paper.navy,weight:Int=700,
                               line:Float=size*1.4f,modifier:Modifier=Modifier,spacing:Float=0f,serif:Boolean=false,align:TextAlign=TextAlign.Start,maxLines:Int=Int.MAX_VALUE,strong:List<String> = emptyList(),strongColor:Color=Paper.navy,literal:Boolean=false) {
    val value=if(literal)text else text.tr
    val zh=com.example.voiceai.shared.I18n.lang=="zh"
    val display=buildAnnotatedString {
        value.forEach { c ->
            if(c=='—' && zh) withStyle(SpanStyle(textGeometricTransform=androidx.compose.ui.text.style.TextGeometricTransform(scaleX=1.43f))) { append(c) }
            else if(c=='·' && zh) withStyle(SpanStyle(letterSpacing=.70.em)) { append(c) }
            else append(c)
        }
        if(zh) for(word in strong) {
            val start=value.indexOf(word)
            if(start>=0) addStyle(SpanStyle(fontWeight=FontWeight.Bold,color=strongColor),start,start+word.length)
        }
    }
    BasicText(display,modifier,maxLines=maxLines,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,style=TextStyle(textAlign=align,color=color,fontSize=size.sp,fontWeight=FontWeight(weight),
        localeList=if(zh) LocaleList("zh-Hant-TW") else LocaleList.current,
        fontFamily=if(serif || V2Look.t.serif) FontFamily.Serif else FontFamily.SansSerif,letterSpacing=spacing.em,lineHeight=line.sp,
        lineHeightStyle=LineHeightStyle(LineHeightStyle.Alignment.Center,LineHeightStyle.Trim.None)))
}

@Composable internal fun CountDot(count:Int,size:Int=17,muted:Boolean=true) {
    Box(Modifier.size(size.dp).testTag("countDot").background(Paper.red,CircleShape),contentAlignment=Alignment.Center) {
        Label(count.toString(),if(size==17) 10.56f else if(size==20) 11.52f else 13.6f,
            if(size==24 && muted) Paper.muted else Paper.card,900)
    }
}

internal fun Modifier.touch(tag:String,action:()->Unit) = testTag(tag).clickable(
    interactionSource=null,indication=null,onClick=action)

/** 點一下＋長按（長按照片跳出表情回應與功能選單，照 LINE；Dylan 2026-12-19）。 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun Modifier.hold(tag:String,onClick:()->Unit,onLongClick:()->Unit) = testTag(tag).combinedClickable(
    interactionSource=null,indication=null,onClick=onClick,onLongClick=onLongClick)

@Composable internal fun LogoRow(selected:Int,remaining:Int,mode:Boolean?=null,switch:(Boolean)->Unit={},open:(String)->Unit,member:Int?=null,choose:(Int)->Unit={},soft:Boolean=false) {
    Row(Modifier.fillMaxWidth().padding(start=11.dp,end=11.dp,top=6.dp,bottom=if(soft) 9.dp else 8.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Image(painterResource(R.drawable.v2_c1),null,Modifier.size(25.dp).clip(Paper.round(8.dp)))
        Spacer(Modifier.width(6.dp))
        Label("藍鵲",13.76f,weight=900)
        Label("大D",13.76f,Paper.gold,900)
        Spacer(Modifier.weight(1f))
        if(member!=null) FamilyBar(member,choose) else if(mode!=null) ModeBar(mode,switch) else Row(Modifier.background(if(soft) tint(Color(0xFFF6EEDB)) else Paper.inset,Paper.pill)   // soft＝補齊 8 頁：淺底細框
            .border(if(soft) Daily.hair else 1.5.dp,if(soft) Daily.line else Paper.darkLine,CircleShape).padding(if(soft) 3.dp else 4.dp),
            horizontalArrangement=Arrangement.spacedBy(2.dp)) {
            listOf("建議","佈告").forEachIndexed { i,label ->          // 2026-12-18 23:30 定案：Logo 行只留建議／佈告（今天欄位移除，有首頁分頁就夠）
                val active=selected==i
                Row(Modifier.heightIn(min=36.dp).then(if(active) Modifier.shadow(4.dp,Paper.pill)
                    .background(Paper.sel,Paper.pill) else Modifier)
                    .touch(label) {open(listOf("suggestions","board")[i])}
                    .padding(horizontal=7.1.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    if(i==1) Bird(R.raw.v2_bulletin_board,17f)
                    Label((if(i==0) "💡 " else "")+label.tr,13.12f,
                        if(active) Paper.onSel else Paper.second,900,18f)
                    if(!LocalV2Live.current && (i==1 || (i==0 && remaining>0))) CountDot(if(i==0) remaining else 3)   // 正式版：群組活動待補，不畫假件數
                }
            }
        }
    }
    Spacer(Modifier.fillMaxWidth().height(.76.dp).background(if(soft) Daily.line else Paper.line))
}
