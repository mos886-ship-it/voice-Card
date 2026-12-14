package com.example.wristai.ui

import android.os.SystemClock
import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.*
import kotlinx.coroutines.delay

@Composable internal fun CallFullscreen(){
    val view=LocalView.current
    DisposableEffect(view){
        val activity=generateSequence(view.context){(it as? ContextWrapper)?.baseContext}
            .filterIsInstance<Activity>().firstOrNull()
        if(activity==null)return@DisposableEffect onDispose{}
        val controller=WindowCompat.getInsetsController(activity.window,view)
        val insets=ViewCompat.getRootWindowInsets(view)
        val status=WindowInsetsCompat.Type.statusBars()
        val nav=WindowInsetsCompat.Type.navigationBars()
        val restore=(if(insets?.isVisible(status)!=false)status else 0) or
            (if(insets?.isVisible(nav)!=false)nav else 0)
        val behavior=controller.systemBarsBehavior
        controller.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(status or nav)
        onDispose{
            controller.systemBarsBehavior=behavior
            if(restore!=0)controller.show(restore)
        }
    }
}

@Composable internal fun V2CallPage(state:V2Workspace,actor:Int,call:V2SimCall,
    change:(V2SimCall)->Unit,end:()->Unit,open:(String)->Unit){
    val roster=state.callRoster(actor,call.room)
    val title=state.chatTitle(actor,call.room)
    var now by remember{mutableLongStateOf(SystemClock.elapsedRealtime())}
    LaunchedEffect(call.started){while(true){now=SystemClock.elapsedRealtime();delay(1000)}}
    Column(Modifier.fillMaxSize().testTag("fullscreenCall").background(Paper.ground).themeArt()
        .padding(horizontal=18.dp)){
        H(12f)
        Row(verticalAlignment=Alignment.CenterVertically){
            Label(title,18f,weight=900,modifier=Modifier.weight(1f),maxLines=1,literal=true)
            PaperPill(if(call.video)"切換語音" else "切換視訊",small=true){change(call.switchMode())}
            Spacer(Modifier.width(6.dp))
            PaperPill("縮小",small=true){open("mini")}
        }
        H(5f)
        Label((if(call.video)"視訊通話" else "語音通話").tr+" · "+"模擬通話".tr+"  ·  "+"%d 人".tr.format(roster.size)+"  ·  "+call.elapsed(now),
            14f,Paper.second,700,literal=true)
        H(12f)
        if(call.video)VideoGrid(roster,actor,call,change)
        else Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
            if(roster.size==2){
                Box(Modifier.size(106.dp).background(callColor(1),CircleShape),contentAlignment=Alignment.Center){
                    Label(callName(roster.last()).take(1),42f,Paper.card,900,literal=true)
                }
                H(20f)
            }
            ContactsCard{
                roster.forEachIndexed{i,id->
                    if(i>0)Hairline()
                    Row(Modifier.fillMaxWidth().testTag("participant$id").padding(vertical=6.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        val name=callName(id)
                        Box(Modifier.size(38.dp).background(callColor(i),CircleShape),contentAlignment=Alignment.Center){
                            Label(name.take(1),17f,Paper.card,900,literal=true)
                        }
                        Label(name,16f,modifier=Modifier.weight(1f),literal=true)
                        val muted=id==actor && call.muted
                        Label(if(muted)"已靜音" else if(roster.size==1)"沒有其他成員" else "通話中",
                            14f,if(muted)Paper.red else Paper.green)
                    }
                }
            }
        }
        H(10f)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)){
            CallKey("mute",if(call.muted)"解除靜音" else "靜音",call.muted){change(call.copy(muted=!call.muted))}
            CallKey("speaker",if(call.speaker)"關閉擴音" else "擴音",call.speaker){change(call.copy(speaker=!call.speaker))}
            if(call.video)CallKey("camera",if(call.camera)"關閉鏡頭" else "開啟鏡頭",!call.camera){
                change(call.copy(camera=!call.camera))
            }
            CallKey("hangup","掛斷",true,end)
        }
        H(14f)
    }
}

@Composable private fun callName(id:Int)=if(id<0)demoNames.getValue(-id).tr else people.getOrNull(id) ?: id.toString()
@Composable private fun callColor(i:Int)=listOf(Paper.navy,Paper.blue,Paper.green,Paper.red)[i%4]

@Composable private fun RowScope.CallKey(tag:String,label:String,on:Boolean,action:()->Unit){
    val shape=Paper.round(18.dp)
    val fill=if(tag=="hangup")Paper.red else if(on)Paper.navy else Paper.card
    Box(Modifier.weight(1f).heightIn(min=52.dp).background(fill,shape).border(1.dp,if(on)fill else Paper.line,shape)
        .touch(tag,action).padding(vertical=8.dp),contentAlignment=Alignment.Center){
        Label(label,14f,if(on)Paper.card else Paper.navy,900,align=androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable private fun ColumnScope.VideoGrid(roster:List<Int>,actor:Int,call:V2SimCall,change:(V2SimCall)->Unit){
    val pin=call.pinned?.takeIf{it in roster}
    val ids=if(pin!=null)listOf(pin) else if(roster.size==2)roster.reversed() else roster
    val columns=if(ids.size<=2)1 else 2
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)){
        val rows=ids.chunked(columns)
        val height=((maxHeight-8.dp*(rows.size-1))/rows.size).coerceAtLeast(92.dp)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            rows.forEach{row->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    row.forEach{id->
                        val name=callName(id)
                        val color=callColor(roster.indexOf(id))
                        val off=id==actor && !call.camera
                        val shape=Paper.round(18.dp)
                        Box(Modifier.weight(1f).height(height).clip(shape).background(Paper.card)
                            .border(1.dp,if(pin==null)Paper.line else Paper.goldFrame,shape)
                            .touch("tile$id"){change(call.focusOn(id))}){
                            Box(Modifier.fillMaxSize().padding(bottom=30.dp).background(color.copy(alpha=.10f)),
                                contentAlignment=Alignment.Center){
                                if(off)Label("鏡頭已關閉",14f,Paper.second)
                                else Canvas(Modifier.fillMaxSize()){
                                    // Synthetic participant tile. No capture devices or network.
                                    val unit=minOf(size.width/1.25f,size.height)
                                    drawCircle(color,unit*.21f,Offset(center.x,size.height-unit*.62f))
                                    drawOval(color,Offset(center.x-unit*.43f,size.height-unit*.33f),Size(unit*.86f,unit*.66f))
                                }
                            }
                            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Paper.card)
                                .height(30.dp).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically){
                                Label(name,14f,modifier=Modifier.weight(1f),maxLines=1,literal=true)
                                if(id==actor && call.muted)Label("已靜音",12f,Paper.red)
                                if(pin!=null)Label("顯示全部",13f,Paper.blue)
                            }
                        }
                    }
                }
            }
        }
    }
}
