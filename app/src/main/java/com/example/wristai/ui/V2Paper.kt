package com.example.wristai.ui

import android.graphics.Bitmap
import androidx.annotation.RawRes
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
import com.example.wristai.R

/** Colors from design-tokens.json in the December V2 handoff. */
internal object Paper {
    val ground=Color(0xFFF6EFDC)
    val inset=Color(0xFFEFE4C8)
    val navy=Color(0xFF141C2D)
    val second=Color(0xFF22304A)
    val muted=Color(0xFF525D6E)
    val gold=Color(0xFFB8860B)
    val cream=Color(0xFFFFF6DB)
    val blue=Color(0xFF17779E)
    val red=Color(0xFFC62F3B)
    val green=Color(0xFF2E7D5B)
    val line=Color(0xFFC4B48C)
    val darkLine=Color(0xFFA38F5F)
    val goldFrame=Color(0xFFC79A1E)
    val blueFrame=Color(0xFF4E94B5)
    val redFrame=Color(0xFFCE5B64)
    val greenFrame=Color(0xFF4E9A76)
}

@Composable internal fun Bird(@RawRes id:Int,size:Float,dim:Boolean=false) {
    val context=LocalContext.current
    val pixels=with(LocalDensity.current) {size.dp.roundToPx()}
    val bitmap=remember(id,pixels) {
        val svg=context.resources.openRawResource(id).use { SVG.getFromInputStream(it) }
        svg.documentWidth=pixels.toFloat()
        svg.documentHeight=pixels.toFloat()
        Bitmap.createBitmap(pixels,pixels,Bitmap.Config.ARGB_8888).also {
            svg.renderToCanvas(android.graphics.Canvas(it))
        }.asImageBitmap()
    }
    Image(bitmap,null,Modifier.size(size.dp),alpha=if(dim) .72f else 1f,
        colorFilter=if(dim) ColorFilter.colorMatrix(ColorMatrix().apply {setToSaturation(.7f)}) else null)
}

@Composable internal fun Label(text:String,size:Float=16f,color:Color=Paper.navy,weight:Int=700,
                               line:Float=size*1.4f,modifier:Modifier=Modifier,spacing:Float=0f,serif:Boolean=false,align:TextAlign=TextAlign.Start,maxLines:Int=Int.MAX_VALUE,strong:List<String> = emptyList(),strongColor:Color=Paper.navy) {
    val value=text.tr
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
        fontFamily=if(serif) FontFamily.Serif else FontFamily.SansSerif,letterSpacing=spacing.em,lineHeight=line.sp,
        lineHeightStyle=LineHeightStyle(LineHeightStyle.Alignment.Center,LineHeightStyle.Trim.None)))
}

@Composable internal fun CountDot(count:Int,size:Int=17,muted:Boolean=true) {
    Box(Modifier.size(size.dp).background(Paper.red,CircleShape),contentAlignment=Alignment.Center) {
        Label(count.toString(),if(size==17) 10.56f else if(size==20) 11.52f else 13.6f,
            if(size==24 && muted) Paper.muted else Color.White,900)
    }
}

internal fun Modifier.touch(tag:String,action:()->Unit) = testTag(tag).clickable(
    interactionSource=null,indication=null,onClick=action)

@Composable internal fun LogoRow(selected:Int,remaining:Int,mode:Boolean?=null,switch:(Boolean)->Unit={},open:(String)->Unit,member:Int?=null,choose:(Int)->Unit={}) {
    Row(Modifier.fillMaxWidth().padding(start=11.dp,end=11.dp,top=6.dp,bottom=8.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Image(painterResource(R.drawable.v2_c1),null,Modifier.size(25.dp).clip(RoundedCornerShape(8.dp)))
        Spacer(Modifier.width(6.dp))
        Label("藍鵲",13.76f,weight=900)
        Label("大D",13.76f,Paper.gold,900)
        Spacer(Modifier.weight(1f))
        if(member!=null) FamilyBar(member,choose) else if(mode!=null) ModeBar(mode,switch) else Row(Modifier.background(Paper.inset,CircleShape).border(1.5.dp,Paper.darkLine,CircleShape).padding(4.dp),
            horizontalArrangement=Arrangement.spacedBy(2.dp)) {
            listOf("今天","建議","佈告").forEachIndexed { i,label ->
                val active=selected==i
                Row(Modifier.heightIn(min=36.dp).then(if(active) Modifier.shadow(4.dp,CircleShape)
                    .background(Paper.navy,CircleShape) else Modifier)
                    .touch(label) {open(listOf("today","suggestions","board")[i])}
                    .padding(horizontal=7.1.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    if(i==2) Bird(R.raw.v2_bulletin_board,17f)
                    Label((when(i){0->"☀︎ ";1->"💡 ";else->""})+label.tr,13.12f,
                        if(active) Color.White else Paper.second,900,18f)
                    if(i==2 || (i==1 && remaining>0)) CountDot(if(i==1) remaining else 3)
                }
            }
        }
    }
    Spacer(Modifier.fillMaxWidth().height(.76.dp).background(Paper.line))
}
