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
import com.example.voiceai.talkcore.*
import kotlinx.coroutines.delay
import kotlin.math.*
import androidx.compose.ui.draw.clip
import com.example.voiceai.talkcore.V2Workspace
import androidx.compose.runtime.saveable.rememberSaveable

private val sage get()=tint(Color(0xFFE2F1E9))
private val sky get()=tint(Color(0xFFE1F0F5))
private val wheat get()=tint(Color(0xFFF4E3B9))
private val ochre get()=tint(Color(0xFF7A5A06))

@Composable private fun CareButton(label:String,sub:String,color:Color,mod:Modifier=Modifier,action:()->Unit){
    val shape=Paper.round(15.dp)
    val ghost=color==snow
    val text=if(ghost)Paper.navy else snow
    Column(mod.fillMaxWidth().heightIn(min=if(ghost || label=="🎙 語音記錄醫囑")68.dp else 65.dp)
        .background(color,shape).then(if(ghost)Modifier.border(1.dp,Paper.darkLine,shape) else Modifier)
        .touch(label,action).padding(horizontal=6.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
        Ink(label,16.8f,text,900,22f,center=true)
        Ink(sub,12.32f,text.copy(.9f),800,17f,center=true)
    }
}
@Composable private fun CareStatus(text:String){
    H();Ink(text,15f,Paper.green,800,24.5f,Modifier.padding(horizontal=2.dp))
}
@Composable private fun CareTag(text:String,color:Color,bg:Color){
    Ink(text,13.12f,color,900,22f,Modifier.background(bg,CircleShape).padding(horizontal=11.dp,vertical=5.dp))
}
@Composable private fun CareLine()=Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.line.copy(.65f)))

@Composable internal fun CareBody(group:Boolean,open:(String)->Unit,state:V2Workspace?=null,
    eventId:Int?=null,actor:Int=0,save:V2Save={false},now:Long=0L){
    if(eventId!=null || state!=null){
        val event=state?.visible(actor)?.firstOrNull{it.id==eventId && it.module=="care" && actor in it.audience} ?: return
        key(event.id,actor,group){SavedCare(state,event,actor,!group,save,now)}
        return
    }
    var raw by rememberSaveable{mutableStateOf(CarePreview().state.encode())}
    val d=remember(raw){CarePreview(V2Workspace.decode(raw))}
    fun update(next:CarePreview){raw=next.state.encode()}
    val left=d.ahead
    val done=left==0
    val near=left<=3
    var reminded by rememberSaveable{mutableStateOf(false)}
    val scroll=key(group){rememberScrollState()}
    Column(Modifier.fillMaxSize().testTag(if(group)"caregroupBody" else "careBody").verticalScroll(scroll)
        .background(Brush.verticalGradient(listOf(tint(Color(0xFFE3F3F5)),tint(Color(0xFFEAF3F0)),tint(Color(0xFFE2EFE9)))))
        .padding(horizontal=16.dp).padding(top=16.dp,bottom=22.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.heightIn(min=40.dp).background(snow,CircleShape).border(1.dp,Paper.darkLine,CircleShape)
                .touch("‹ 活動詳情"){open("back")}.padding(horizontal=14.dp),contentAlignment=Alignment.Center){
                Ink("‹ 活動詳情",14.08f,Paper.second,900)
            }
            W(9f)
            Label("🏥 回診照顧頁",20.8f,Paper.navy,700,modifier=Modifier.weight(1f),spacing=.04f,serif=true)
            Ink(if(done)"輪到媽媽了" else if(near)"快輪到了" else "候診中",13.44f,
                if(done)Paper.green else if(near)ochre else Paper.blue,900,23f,
                Modifier.background(if(done)sage else if(near)wheat else sky,CircleShape)
                    .border(1.dp,if(done)Paper.greenFrame else if(near)Paper.goldFrame else Paper.blueFrame,CircleShape)
                    .padding(horizontal=13.dp,vertical=5.5.dp))
        }
        // Dylan 2026-12-20：深度卡第二列（各種卡星星列）不要顯示了
        WarmCard(393){
            WarmTitle("🪑 候診進度","媽媽 · 心臟內科 陳醫師")
            H(13f)
            Row(Modifier.heightIn(min=75.dp),verticalAlignment=Alignment.CenterVertically){
                @Composable fun Number(title:String,n:Int,color:Color){
                    Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                        Ink(title,13.12f,Paper.muted,900,22f)
                        Row(verticalAlignment=Alignment.Bottom){
                            Ink(n.toString(),49.6f,color,900,52f)
                            W(5f);Ink("號",16.8f,Paper.muted,900,28f,Modifier.offset(y=(-5).dp))
                        }
                    }
                }
                val q=requireNotNull(d.detail.queue)
                Number("目前叫號",q.current,Paper.navy)
                Ink("→",24f,Paper.darkLine,900,mod=Modifier.width(40.dp).offset(y=(-2).dp),center=true)
                Number("媽媽的號碼",q.number,Paper.blue)
            }
            H(8f)
            Box(Modifier.fillMaxWidth().height(12.dp).background(Paper.inset,CircleShape)){
                Spacer(Modifier.fillMaxHeight().fillMaxWidth((28-left)/28f).background(Brush.horizontalGradient(listOf(tint(Color(0xFF2A9BC4)),Paper.green)),CircleShape))
            }
            H(10f)
            val wait=if(done)"輪到媽媽了 · 請進 3 樓 12 診 · 健保卡與藥袋帶著" else
                "前面還有 %d 位 · 預估約 %d 分鐘 · 3 樓 12 診 · 14:42 已報到".tr.format(left,d.waitMinutes)
            Label(wait,16.3f,Paper.second,900,28f,Modifier.fillMaxWidth(),align=androidx.compose.ui.text.style.TextAlign.Center,
                strong=if(done)listOf("輪到媽媽了") else listOf(left.toString()+" 位",d.waitMinutes.toString()+" 分鐘"),strongColor=Paper.blue)
            H(28f)
            CareButton("🔄 更新叫號","大D 每 5 分鐘自動查，剩 3 位就提醒你們準備",Paper.blue){
                update(d.advance())
                if(left<=3)reminded=false
            }
            CareStatus(when{
                done->"🔔 輪到媽媽了——大D 已震動提醒你和媽媽，妹妹也收到準備領藥的通知。"
                near->"🔔 只剩 %d 位——大D 已提醒媽媽準備，健保卡與藥袋拿在手上。".tr.format(left)
                else->"不用一直盯號碼牌：快輪到時大D 會震動提醒你和媽媽，手錶也會輕震。"
            })
            H(15f)
        }
        H(2f)
        if(group)CareTeam(d,reminded){reminded=true} else CareSolo(d,::update)
    }
}

@Composable private fun CareSolo(d:CarePreview,update:(CarePreview)->Unit){
    var status by rememberSaveable{mutableStateOf("醫囑整理先給你確認，確認後才同步家庭群；健康資料不自動公開。")}
    WarmCard(496){
        WarmTitle("💊 用藥清單","藥袋照片辨識 · 待醫師確認")
        d.detail.meds.forEachIndexed{i,med->
            Row(Modifier.heightIn(min=64.5.dp),verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.size(42.dp).background(sky,Paper.round(13.dp)),contentAlignment=Alignment.Center){Ink(if(i==2)"🌙" else "💊",20f)}
                W(11f)
                Column(Modifier.weight(1f)){
                    Ink(med.name,16f,Paper.navy,700,23f)
                    Ink(med.dose,13.44f,Paper.muted,400,21f)
                }
                CareTag(med.note,Paper.green,sage)
            }
            CareLine()
        }
        H(10f)
        Label("用藥清單由藥袋照片 AI 辨識整理，僅供陪診參考；劑量調整以醫師醫囑為準，大D 不自行改藥。",13.44f,Paper.muted,400,22f,
            Modifier.padding(horizontal=2.dp),strong=listOf("僅供陪診參考"),strongColor=Paper.muted)
        H(15f)
        val n=d.event.checked.size
        WarmTitle("🎒 出門攜帶清單","已勾 %d／4".tr.format(n)+if(n==4)" · 都帶齊了".tr else "")
        H(12f)
        repeat(2){r->
            if(r>0)H(9f)
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                repeat(2){c->
                    val i=r*2+c
                    val on=i in d.event.checked
                    val label=d.event.checklist[i]
                    val shape=Paper.round(13.dp)
                    Row(Modifier.weight(1f).heightIn(min=if(r==0)65.dp else 54.dp).background(if(on)sage else Paper.ground,shape)
                        .border(1.dp,if(on)Paper.greenFrame else Paper.line,shape).touch(label){update(d.check(i))}
                        .padding(horizontal=13.dp),verticalAlignment=Alignment.CenterVertically){
                        Box(Modifier.size(26.dp).background(if(on)Paper.green else snow,Paper.round(7.dp))
                            .border(1.dp,if(on)Paper.green else Paper.darkLine,Paper.round(7.dp)),contentAlignment=Alignment.Center){
                            if(on)Ink("✓",16f,weight=900)
                        }
                        W(9f);Ink(label,15.3f,Paper.navy,900,20f)
                    }
                }
            }
        }
        H(16f)
    }
    WarmCard(446){
        WarmTitle("📋 醫囑整理","AI 整理 · 待醫師確認")
        fun indent()=Modifier.padding(horizontal=2.dp)
        @Composable fun Heading(text:String){H();Ink(text,13.44f,Paper.navy,900,22f,indent());H(7f)}
        @Composable fun Bullet(text:String,strong:String=""){
            Row(indent()){
                Ink("•",16f,Paper.second,line=27f,mod=Modifier.width(17.dp))
                Label(text,15.36f,Paper.second,400,27f,strong=listOfNotNull(strong.takeIf{it.isNotEmpty()}))
            }
        }
        Heading("上次醫囑（11/17）")
        Bullet("血壓目標 130／80 以下，早晚各量一次記錄","130／80 以下")
        Bullet("減鹽：湯少喝、醬料另外放","減鹽")
        Bullet("散步每天 30 分鐘，胸悶立刻休息並回報","30 分鐘")
        Heading("這次想問醫師")
        d.detail.notes.forEach{Bullet(it)}
        H(12f)
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
            CareButton("🎙 語音記錄醫囑","醫師講、大D 整理成條列",Paper.navy,Modifier.weight(1f)){
                update(d.voice())
                status="🎙 大D 在聽——醫師講完，醫囑會整理成條列先給你確認，確認後才同步家庭群。"
            }
            CareButton("＋ 加一個問題","說一句就記下來",snow,Modifier.weight(1f)){
                val next=d.ask()
                status=if(next==d)"想問醫師的問題都記好了；進診間大D 會逐條提醒你問，不怕忘記。"
                    else "✓ 已加入想問醫師的問題；進診間大D 會逐條提醒你。"
                update(next)
            }
        }
        CareStatus(status);H(16f)
    }
}

@Composable private fun CareTeam(d:CarePreview,reminded:Boolean,remind:()->Unit){
    var status by rememberSaveable{mutableStateOf("分工都排好了；回診結束大D 會把醫囑、下次日期與新藥袋整理成一張卡，先給你看。")}
    val notes=listOf("已在診間外陪媽媽候診","看完診到 1 樓藥局領藥，藥袋拍照回傳","16:30 到醫院門口，車機大D 會唸抵達時間","回診這段時間陪阿嬤，平安回報照常")
    WarmCard(463){
        WarmTitle("👨‍👩‍👧 陪診家人分工","每個人只收到自己的任務")
        repeat(4){i->
            Row(Modifier.heightIn(min=if(i==0)64.5.dp else 85.25.dp),verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.size(42.dp).background(listOf(Paper.gold,Paper.red,Paper.green,Paper.blue)[i],CircleShape),
                    contentAlignment=Alignment.Center){Ink(listOf("你","妹","爸","芬")[i],16f,weight=900)}
                W(11f)
                Column(Modifier.weight(1f)){
                    Ink(d.detail.duties.getValue(i+1),16f,Paper.navy,900,23f)
                    Ink(notes[i],13.44f,Paper.muted,400,21f)
                }
                W(10f)
                when(i){
                    0->CareTag("進行中",Paper.blue,sky)
                    1->if(d.ahead==0)CareTag(if(reminded)"已提醒" else "準備領藥",Paper.blue,sky)
                        else CareTag(if(reminded)"已提醒" else "待通知",ochre,wheat)
                    else->CareTag("已確認",Paper.green,sage)
                }
            }
            CareLine()
        }
        H(12f)
        CareButton("🔔 私下提醒妹妹準備領藥","只找妹妹，不吵整個家庭群",Paper.navy){
            remind()
            status="✓ 已私下提醒妹妹：看完診到 1 樓藥局領藥、藥袋拍照回傳；其他家人不收到這則。"
        }
        H(16f)
    }
    WarmCard(553){
        WarmTitle("⏰ 提醒節奏","大D 自動排好")
        H(6f)
        val steps=listOf(
            Triple("前一天","確認陪診與分工","誰陪、誰領藥、誰接送，未回只私下提醒"),
            Triple("出門前 40 分","攜帶清單＋提早出門","健保卡、藥袋、血壓紀錄本，勾完才出發"),
            Triple("候診中","叫號剩 3 位提醒準備","不用盯號碼牌，手錶輕震＋手機震動"),
            Triple("看診後","領藥、預約下次、同步醫囑","醫囑先給陪診者確認，再同步家庭群與下次回診日期"))
        steps.forEachIndexed{i,(time,title,detail)->
            if(i!=0)CareLine()
            Row(Modifier.heightIn(min=if(i==3)80.dp else 88.5.dp).padding(top=10.dp)){
                Ink(time,14f,Paper.blue,900,23f,Modifier.width(98.dp))
                Column{
                    Ink(title,16f,Paper.navy,900,23f)
                    Ink(detail,13.76f,Paper.muted,400,22f)
                }
            }
        }
        H(12f)
        CareButton("📋 醫囑同步家庭群","看診結束、你確認後才送出",Paper.blue){
            status="看診還沒結束——醫囑整理好會先給你確認，你按確認才同步家庭群，健康資料不自動公開。"
        }
        CareStatus(status);H(16f)
    }
}

@Composable private fun SavedCare(state:V2Workspace,e:V2Event,actor:Int,solo:Boolean,save:V2Save,now:Long){
    val d=state.data(actor,e.id,solo,CareModule)
    val active=e.phase!=V2Phase.CANCELLED && e.phase!=V2Phase.DONE
    val editor=active && (solo || actor==e.host)
    val helper=active && (editor || actor in d.companions)
    val members=if(solo)setOf(actor) else e.audience.intersect(state.groups.single{it.id==e.group}.members)
    fun send(action:CareAction)=save{act(actor,e.id,solo,action,now)}
    @Composable fun entry(tag:String,label:String,max:Int,submit:(String)->Boolean){
        var value by rememberSaveable{mutableStateOf("")}
        androidx.compose.foundation.text.BasicTextField(value,{value=it.take(max)},
            Modifier.fillMaxWidth().testTag(tag).padding(vertical=12.dp),
            textStyle=androidx.compose.ui.text.TextStyle(color=Paper.navy),
            decorationBox={inner->if(value.isEmpty())Ink(label,14f,Paper.muted);inner()})
        if(value.isNotBlank())CareButton("儲存",label,Paper.blue,Modifier.testTag(tag+"Save")){
            if(submit(value.trim()))value=""
        }
    }
    WarmCard(0){
        WarmTitle("🪑 候診進度",e.place)
        d.queue?.let{q->CareStatus(q.current.toString()+" → "+q.number)}
        if(helper){
            var number by rememberSaveable{mutableStateOf(d.queue?.number?.toString().orEmpty())}
            var current by rememberSaveable{mutableStateOf(d.queue?.current?.toString().orEmpty())}
            listOf("你的號碼","目前叫號").forEachIndexed{i,label->
                Ink(label,14f,Paper.navy)
                androidx.compose.foundation.text.BasicTextField(if(i==0)number else current,{
                    val v=it.filter(Char::isDigit).take(4)
                    if(i==0)number=v else current=v
                },Modifier.fillMaxWidth().testTag("queue$i").padding(vertical=10.dp))
            }
            if((number.toIntOrNull() ?: 0)>0 && current.toIntOrNull()!=null)
                CareButton("🔄 更新叫號","人工輸入",Paper.blue){send(CareAction.Queue(number.toInt(),current.toInt()))}
        }
        H()
    }
    WarmCard(0){
        WarmTitle("💊 用藥清單","人工輸入")
        d.meds.forEachIndexed{i,m->
            Ink(listOf(m.name,m.dose,m.note).joinToString(" "),14f,Paper.navy)
            if(helper)CareButton("移除",m.name,snow){send(CareAction.RemoveMed(i))}
        }
        if(helper && d.meds.size<50)entry("med","💊 用藥清單",60){send(CareAction.AddMed(it))}
        H()
    }
    WarmCard(0){
        WarmTitle("📋 醫囑整理","")
        // Only companions receive the unfiltered list with original confirmation indices.
        d.ordersFor(actor,e.host).forEachIndexed{i,order->
            Ink(order.text,14f,Paper.navy)
            if(order.confirmed)CareStatus("✓")
            else if(active && actor in d.companions)
                CareButton("📋 醫囑同步家庭群","看診結束、你確認後才送出",Paper.blue,Modifier.testTag("confirm$i")){
                    send(CareAction.ConfirmOrder(i))
                }
        }
        if(helper && d.orders.size<100)entry("order","人工輸入",500){send(CareAction.AddOrder(it,OrderSource.MANUAL))}
        H()
    }
    WarmCard(0){
        WarmTitle("👨‍👩‍👧 陪診家人分工","")
        members.sorted().forEach{person->
            val name=people.getOrNull(person) ?: person.toString()
            Ink(name+" · "+d.duties[person].orEmpty(),14f,Paper.navy)
            if(editor)key(person){entry("duty$person",name,40){send(CareAction.Duty(person,it))}}
        }
        H()
    }
}
