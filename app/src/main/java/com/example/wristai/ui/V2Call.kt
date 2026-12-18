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
import com.example.voiceai.shared.I18n
import com.example.voiceai.shared.trf
import com.example.wristai.CallText
import com.example.wristai.V2SyntheticAudio
import com.example.wristai.runCallCaptions
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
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

@Composable internal fun rememberCallText(state:V2Workspace,actor:Int,call:V2SimCall,
    audio:V2SyntheticAudio?=null):CallText?{
    val context=LocalContext.current.applicationContext
    val roster=state.callRoster(actor,call.room)
    val lang=I18n.lang
    return key(actor,call.room,call.started,call.captions,call.twoWay,call.muted && call.twoWay,roster,lang,audio){
        val line by produceState<CallText?>(null){
            // Keep recognition callbacks and turn changes on the same clock as elapsedRealtime.
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                runCallCaptions(context,call,roster,lang,audio){value=it}
            }
        }
        line
    }
}

@Composable internal fun V2CallPage(state:V2Workspace,actor:Int,call:V2SimCall,
    change:(V2SimCall)->Unit,end:()->Unit,caption:CallText?=rememberCallText(state,actor,call),open:(String)->Unit){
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
        Label((if(call.video)"視訊通話" else "語音通話").tr+" · "+realStatus(call)+"  ·  "+"%d 人".tr.format(roster.size)+"  ·  "+call.elapsed(now),
            14f,Paper.second,700,literal=true)
        H(12f)
        if(call.video)VideoGrid(roster,actor,call,realTracks(call,roster,actor),change)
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
        if(roster.size>1){
            H(8f)
            CallSubtitles(call,caption,roster,change)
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

@Composable private fun ColumnScope.VideoGrid(roster:List<Int>,actor:Int,call:V2SimCall,
    tracks:Map<Int,org.webrtc.VideoTrack>,change:(V2SimCall)->Unit){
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
                                val track=tracks[id]
                                if(off)Label("鏡頭已關閉",14f,Paper.second)
                                else if(track!=null)DirectVideoSurface(track,mirror=id==actor,overlay=false,fill=true,
                                    modifier=Modifier.fillMaxSize().testTag("video$id"))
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

@Composable private fun CallSubtitles(call:V2SimCall,cue:CallText?,roster:List<Int>,change:(V2SimCall)->Unit){
    if(!call.captions){
        Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd){
            PaperPill("開啟字幕",small=true){change(call.copy(captions=true))}
        }
        return
    }
    if(cue==null || cue.unavailable){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Label(if(cue==null)"等待語音" else "離線語音辨識無法使用",14f,modifier=Modifier.weight(1f))
            PaperPill("關閉字幕",small=true){change(call.copy(captions=false))}
        }
        return
    }
    val shape=Paper.round(16.dp)
    val fg=if(call.video)Paper.card else Paper.navy
    val bg=if(call.video)Paper.navy else Paper.card
    val size=if(call.largeText)21f else 16f
    Column(Modifier.fillMaxWidth().testTag("captions").background(bg,shape).border(1.dp,Paper.line,shape)
        .padding(horizontal=12.dp,vertical=6.dp)){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
            Box(Modifier.size(10.dp).background(callColor(roster.indexOf(cue.speaker)),CircleShape))
            Label(callName(cue.speaker),14f,fg,900,modifier=Modifier.weight(1f).testTag("captionSpeaker"),
                maxLines=1,literal=true)
            @Composable fun Control(tag:String,text:String,label:String,action:()->Unit){
                Box(Modifier.heightIn(min=36.dp).widthIn(min=40.dp).background(fg.copy(alpha=.1f),Paper.pill)
                    .testTag(tag).clickable(role=Role.Button,onClickLabel=label, onClick=action)
                    .padding(horizontal=9.dp),contentAlignment=Alignment.Center){
                    Label(text,14f,fg,800,literal=true)
                }
            }
            Control("captionMode",call.captionMode.label.tr,call.captionMode.next().label.tr){
                change(call.copy(captionMode=call.captionMode.next()))
            }
            Control("captionSize",if(call.largeText)"A−" else "A+",(if(call.largeText)"縮小字幕" else "放大字幕").tr){
                change(call.copy(largeText=!call.largeText))
            }
            Control("captionOff","字幕".tr+" ×","關閉字幕".tr){change(call.copy(captions=false))}
        }
        Column(Modifier.semantics{liveRegion=LiveRegionMode.Polite}){
            if (call.splitCaptions) {
                Row(Modifier.fillMaxWidth().testTag("captionSplit"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Label(cue.original, size, fg, 500, modifier = Modifier.weight(1f).testTag("original"), literal = true)
                    Label(cue.translated ?: if (cue.partial) "…" else "暫無譯文".tr, size, Paper.cream, 900,
                        modifier = Modifier.weight(1f).testTag("translated"), literal = true)
                }
            } else if(call.captionMode!=V2CaptionMode.TRANSLATED)
                Label(cue.original,size,fg,500,modifier=Modifier.testTag("original"),literal=true)
            if(!call.splitCaptions && call.captionMode!=V2CaptionMode.ORIGINAL)
                Label(cue.translated ?: if(cue.partial)"…" else "暫無譯文".tr,size,if(call.video)Paper.cream else Paper.blue,900,
                    modifier=Modifier.testTag("translated"),literal=true)
        }
    }
}

/** V2 的人在大D主機上的名字（Kai、Mina…；示範聯絡人用示範名字，主機上通常沒有）。 */
internal fun callPersonName(id:Int)=if(id<0)demoNames[-id].orEmpty() else people.getOrNull(id) ?: id.toString()

/**
 * 真的通話的字幕（兩邊同步）：語音時＝通話房裡別人最新的一句（原文＋主機那邊的翻譯）；
 * 視訊時＝視訊直連收到的別人最新一句（原文＋這支手機翻成我的字幕語言）。
 */
@Composable internal fun rememberRealCaption(state:V2Workspace,actor:Int,call:V2SimCall):CallText?{
    val context=LocalContext.current
    val talk by com.example.wristai.RemoteTalk.state.collectAsState()
    val live by com.example.wristai.V2RealCall.live.collectAsState()
    val video=live?.takeIf{it.room==call.room && it.video}?.let{com.example.wristai.ChatMediaSessions.peek(it.group.key)?.video}
    val none=remember{kotlinx.coroutines.flow.MutableStateFlow<List<VideoCaptionHistory.Line>>(emptyList())}
    val videoLines by (video?.captions?.lines ?: none).collectAsState()
    val target by (video?.captions?.language ?: remember{kotlinx.coroutines.flow.MutableStateFlow("zh")}).collectAsState()
    val roster=state.callRoster(actor,call.room)
    fun who(name:String?)=roster.firstOrNull{it!=actor && callPersonName(it)==name} ?: roster.getOrElse(1){actor}
    if(video!=null){
        val line=videoLines.lastOrNull { it.speaker != null || (call.twoWay && !call.muted) }
        val mine = line != null && line.speaker == null
        val destination = if (mine) videoLines.lastOrNull { it.speaker != null }?.caption?.lang
            ?.let { com.example.wristai.TranslateLangs.mlkitOf(it) } else target
        val source=line?.let{com.example.wristai.TranslateLangs.mlkitOf(it.caption.lang)}
        val shown by produceState<String?>(null,line?.caption,destination,call.captions){
            value=null
            if(call.captions && line!=null && source!=null && destination!=null && source!=destination)
                value=com.example.wristai.TranslateScene.translate(context,line.caption.text,source,destination)
        }
        if(!call.captions || line==null)return null
        val name=live?.group?.members?.firstOrNull{it.id==line.speaker}?.name
        return CallText(if (mine) actor else who(name),line.caption.text,shown ?: line.caption.text.takeIf{source==destination},false)
    }
    if(!call.captions)return null
    val line=talk.lines.lastOrNull{(!it.mine || (call.twoWay && !call.muted)) && it.system==null && it.original.isNotBlank()} ?: return null
    return CallText(if (line.mine) actor else who(line.name),line.original,line.translated,!line.final)
}

/** 真的通話的狀態字：撥號中／連線中／通話中（直連）。模擬時是「模擬通話」。 */
@Composable private fun realStatus(call:V2SimCall):String{
    val live by com.example.wristai.V2RealCall.live.collectAsState()
    val talk by com.example.wristai.RemoteTalk.state.collectAsState()
    if(live?.room!=call.room)return "模擬通話".tr
    return when{
        talk.calling!=null -> "撥號中…".tr
        talk.connected && talk.members.size>1 -> if(talk.direct)"通話中".tr+" · "+"直連".tr else "通話中".tr
        talk.connected -> "撥號中…".tr
        else -> "連線中…".tr
    }
}

/** 真的視訊：每個人的畫面（自己＝本機鏡頭；別人＝對方的直連畫面，用名字對回 V2 的人）。 */
@Composable private fun realTracks(call:V2SimCall,roster:List<Int>,actor:Int):Map<Int,org.webrtc.VideoTrack>{
    val live by com.example.wristai.V2RealCall.live.collectAsState()
    val l=live?.takeIf{it.room==call.room} ?: return emptyMap()
    var tick by remember{mutableIntStateOf(0)}
    LaunchedEffect(l){while(true){delay(500);tick++}}                     // 直連的聊天室可能晚一點才開
    val media=remember(l,tick/4){com.example.wristai.ChatMediaSessions.peek(l.group.key)}
    val none=remember{kotlinx.coroutines.flow.MutableStateFlow<org.webrtc.VideoTrack?>(null)}
    val noRemote=remember{kotlinx.coroutines.flow.MutableStateFlow<Map<String,org.webrtc.VideoTrack>>(emptyMap())}
    val local by (media?.video?.local ?: none).collectAsState()
    val remote by (media?.video?.remote ?: noRemote).collectAsState()
    val out=mutableMapOf<Int,org.webrtc.VideoTrack>()
    local?.let{out[actor]=it}
    remote.forEach{(peer,track)->
        val name=l.group.members.firstOrNull{it.id==peer}?.name
        roster.firstOrNull{it!=actor && callPersonName(it)==name}?.let{out[it]=track}
    }
    return out
}

/** 來電（V2 聊天室有人打來）：接聽／拒接。 */
@Composable internal fun IncomingCallBar(title:String,from:String,answer:()->Unit,decline:()->Unit){
    Row(Modifier.fillMaxWidth().testTag("incomingCall").background(Paper.navy).padding(horizontal=12.dp,vertical=10.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Column(Modifier.weight(1f)){
            Label("📞 "+title,16f,Paper.card,900,maxLines=1,literal=true)
            Label("{0} 來電".trf(from),14f,Paper.cream,700,maxLines=1,literal=true)
        }
        Box(Modifier.background(Paper.red,Paper.pill).touch("declineCall",decline).padding(horizontal=14.dp,vertical=8.dp)){
            Label("拒接",15f,Paper.card,900)
        }
        Box(Modifier.background(Paper.green,Paper.pill).touch("answerCall",answer).padding(horizontal=14.dp,vertical=8.dp)){
            Label("接聽",15f,Paper.card,900)
        }
    }
}
