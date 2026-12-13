package com.example.wristai.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.*
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 爬梯子・骰子（V2_LADDER_DICE.md 第 5 節）。規則全在 talkcore 的 Draw.kt／DrawModule；這裡只有畫面。 */

private val laneColors = listOf(Paper.blue,Paper.red,Paper.green,Paper.gold,Paper.navy,Color(0xFF7A4FA0))
private fun who(p:Int)=people.getOrElse(p) {"#$p"}
private fun clock(t:Long)=Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
private fun typeName(r:DrawRound)=if(r.type==DrawType.LADDER) "爬梯子".tr else "骰子比大小".tr

/** 代選／代擲／排除的紀錄；沒有就是 null。 */
private fun drawNotes(r:DrawRound):String? {
    val proxy=r.proxy.filterValues {it}.keys
    val out=r.proxy.filterValues {!it}.keys
    val notes=listOfNotNull(
        proxy.takeIf {it.isNotEmpty()}?.let {(if(r.type==DrawType.LADDER) "大D 代選" else "代擲").tr+"："+it.joinToString("、") {p->who(p)}},
        out.takeIf {it.isNotEmpty()}?.let {"排除".tr+"："+it.joinToString("、") {p->who(p)}})
    return notes.takeIf {it.isNotEmpty()}?.joinToString("；")
}

/** 寫進活動佈告的揭曉結果（一則）。 */
internal fun drawBoardText(r:DrawRound):String {
    val head="第 {0} 次".trf(r.no)+" · "+typeName(r)+"："
    val notes=drawNotes(r)?.let {"（$it）"} ?: ""
    if(r.type==DrawType.LADDER)
        return "🪜 "+head+r.people.joinToString("、") { who(it)+" → "+(r.outcomeOf(it)?.ifBlank {"（空白）".tr} ?: "") }+notes
    val body=r.result.orEmpty().mapIndexed { i,p -> "${i+1}. "+who(p)+" "+r.rolls[p].orEmpty().joinToString("→") {it.sum().toString()} }.joinToString("、")
    return "🎲 "+head+(if(r.high) "比大".tr else "比小".tr)+" · "+body+notes
}

/** 活動頁上的抽籤卡：沒有進行中顯示可發起；進行中顯示進度與期限；揭曉後顯示結果摘要。 */
@Composable internal fun V2DrawCard(e:V2Event,actor:Int,open:()->Unit) {
    val d=e.draw
    val cur=d.current
    Panel {
        Head("爬梯子・骰子".tr)
        when {
            cur!=null -> {
                val total=cur.people.size
                val done=if(cur.type==DrawType.LADDER) cur.picks.size else total-cur.waitingFor().size
                Note(typeName(cur)+" · "+(if(cur.type==DrawType.LADDER) "已選 {0} / {1} 人" else "已擲 {0} / {1} 人").trf(done,total)+" · "+"期限 {0}".trf(clock(cur.deadline!!)))
                if(actor in cur.waitingFor()) Note("輪到你了".tr)
            }
            d.rounds.isNotEmpty() -> Note(drawBoardText(d.rounds.last()))
            else -> Note("用爬梯子或擲骰子，公平決定誰買單、分隊或順序。".tr)
        }
        Act("打開爬梯子・骰子") {open()}
    }
}

@Composable internal fun V2DrawPage(state:V2Workspace,actor:Int,e:V2Event,now:Long,save:V2Save) {
    val g=state.group(actor,e.group)
    val open=e.phase!=V2Phase.DONE && e.phase!=V2Phase.CANCELLED
    DrawScreen(e.draw,e.audience intersect g.members,e.going,actor,now,
        open && Draw.canStart(actor,e.host,g.owner,g.anyoneHosts,e.going,g.admins),open,"主辦或群組管理者可以發起抽籤。") {a->
        save {draw(actor,e.id,a,System.currentTimeMillis(),::drawBoardText)}
    }
}

/** 群組頁抽籤（V2_LADDER_DICE.md 第 2b 節）：群組任何成員都能發起，參加者預設是群組目前成員，揭曉寫進群組佈告。 */
@Composable internal fun GroupDrawPage(state:V2Workspace,actor:Int,save:V2Save,group:Int,open:(String)->Unit) {
    val g=state.groups.first { it.id==group && actor in it.members }
    val scroll=androidx.compose.foundation.rememberScrollState()
    var fan by remember {mutableStateOf(false)}
    androidx.activity.compose.BackHandler(fan) {fan=false}
    androidx.compose.material3.MaterialTheme(colorScheme=androidx.compose.material3.lightColorScheme(primary=ocean,onSurface=ink)) {
        Column(Modifier.fillMaxSize().background(Color(0xFFF2F6FA))) {
            Box(Modifier.weight(1f)) {
                Column(Modifier.fillMaxSize().testTag("groupDrawPage").verticalScroll(scroll).padding(16.dp),
                    verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Act("返回") {open("back")}
                    Note(g.name)
                    DrawScreen(state.groupDraw(group,actor),g.members,g.members.sorted(),actor,System.currentTimeMillis(),true,true,"") {a->
                        save {groupDraw(group,actor,a,System.currentTimeMillis(),::drawBoardText)}
                    }
                }
                if(fan) V2Fan({fan=false}) {fan=false;open(it)}
            }
            PaperTabs(fan,0) {if(it=="actions") fan=!fan else {fan=false;open(it)}}
        }
    }
}

/** 活動與群組共用的抽籤畫面。scope＝能參加的人；defaults＝參加者預設勾選。 */
@Composable private fun DrawScreen(d:DrawDetail,scope:Set<Int>,defaults:List<Int>,actor:Int,now:Long,canStart:Boolean,open:Boolean,
                                   cannot:String,act:(DrawAction)->Boolean) {
    Head("爬梯子・骰子".tr)
    Note("結果由開始時產生的隨機種子決定，揭曉前誰都看不到；揭曉後鎖定，重抽會留下紀錄。".tr)
    val cur=d.current
    when {
        cur==null && canStart -> key(d.rounds.size) { DrawSetup(defaults.filter {it in scope},scope,d.rounds.size+1,act) }
        cur==null && open && cannot.isNotEmpty() -> Note(cannot.tr)
        cur!=null && cur.type==DrawType.LADDER -> LadderLive(cur,actor,now,act)
        cur!=null -> DiceLive(cur,actor,now,act)
    }
    d.rounds.filter {it.revealed}.reversed().forEachIndexed { i,r -> key(r.no) { RoundResult(r,latest=i==0) } }
}

@Composable private fun DrawSetup(defaults:List<Int>,scope:Set<Int>,no:Int,act:(DrawAction)->Boolean) {
    var type by rememberSaveable {mutableIntStateOf(-1)}
    Panel {
        if(no>1) Note("再抽一次會成為第 {0} 次，之前的結果都會保留。".trf(no))
        if(type<0) {
            Act("爬梯子",true) {type=0}
            Act("骰子比大小") {type=1}
            return@Panel
        }
        val candidates=scope.sorted()
        var picked by rememberSaveable {mutableStateOf(defaults)}
        var minutes by rememberSaveable {mutableIntStateOf(1)}
        var outcomes by rememberSaveable {mutableStateOf(listOf("買單".tr))}
        var dice by rememberSaveable {mutableIntStateOf(0)}
        var high by rememberSaveable {mutableIntStateOf(0)}
        Head(if(type==0) "爬梯子".tr else "骰子比大小".tr)
        Note("參加的人".tr)
        candidates.forEach { p -> Toggle(who(p),p in picked) {picked=if(p in picked) picked-p else picked+p} }
        if(type==0) {
            Note("結果（數量跟人數一樣，空白＝沒事）".tr)
            val list=List(picked.size) {outcomes.getOrElse(it) {""}}
            list.forEachIndexed { i,v ->
                Input("結果".tr+" "+(i+1),v) {text->outcomes=List(maxOf(picked.size,outcomes.size)) {j->if(j==i) text.take(40) else outcomes.getOrElse(j) {""}}}
            }
        } else {
            Choices(listOf("1 顆","2 顆","3 顆"),dice) {dice=it}
            Choices(listOf("比大","比小"),high) {high=it}
        }
        Note("每人作答期限".tr)
        Choices(listOf("5 分鐘","10 分鐘","30 分鐘"),minutes) {minutes=it}
        val mins=listOf(5,10,30)[minutes]
        val max=if(type==0) Draw.LADDER_MAX else Draw.DICE_MAX
        if(picked.size<2 || picked.size>max) Note("至少 2 人，最多 {0} 人".trf(max))
        else Act(if(type==0) "開始爬梯子" else "開始擲骰子",true) {
            val seed=SecureRandom().nextLong()
            val ok=act(if(type==0) DrawAction.Ladder(picked,List(picked.size) {outcomes.getOrElse(it) {""}},seed,mins)
                       else DrawAction.Dice(picked,dice+1,high==0,seed,mins))
            if(ok) type=-1
        }
        Act("返回") {type=-1}
    }
}

@Composable private fun LadderLive(r:DrawRound,actor:Int,now:Long,act:(DrawAction)->Boolean) {
    Panel {
        Head("第 {0} 次".trf(r.no)+" · "+"爬梯子".tr)
        Note("已選 {0} / {1} 人".trf(r.picks.size,r.people.size)+" · "+"期限 {0}".trf(clock(r.deadline!!)))
        LadderView(r,1f,revealed=false)
        if(actor in r.people && actor !in r.picks) {
            Note("選一條起點（選了不能改）".tr)
            val free=r.people.indices.filter {it !in r.picks.values}
            Choices(free.map {"第 {0} 條".trf(it+1)},-1) {i->act(DrawAction.Pick(free[i]))}
        }
        val left=r.waitingFor()
        if(left.isNotEmpty()) Note("還沒選：".tr+left.joinToString("、") {who(it)})
        if(left.isEmpty() && (actor in r.people || actor==r.starter)) Act("揭曉",true) {act(DrawAction.Reveal)}
        else if(actor==r.starter && now>=r.deadline!!) Act("期限到，大D 代選並揭曉",true) {act(DrawAction.Reveal)}
    }
}

@Composable private fun DiceLive(r:DrawRound,actor:Int,now:Long,act:(DrawAction)->Boolean) {
    val waiting=r.waitingFor()
    Panel {
        Head("第 {0} 次".trf(r.no)+" · "+"骰子比大小".tr)
        Note((if(r.high) "比大".tr else "比小".tr)+" · "+"{0} 顆".trf(r.dice)+" · "+"期限 {0}".trf(clock(r.deadline!!)))
        r.rolls[actor]?.lastOrNull()?.let { DiceFaces(it) }
        if(actor in waiting) Act(if(r.rolls[actor].isNullOrEmpty()) "擲骰子" else "同點加擲",true) {act(DrawAction.Roll)}
        Standing(r,waiting)
        if(actor==r.starter && now>=r.deadline!!) waiting.sorted().forEach { p ->
            Act("代擲".tr+" "+who(p)) {act(DrawAction.Settle(p,true))}
            Act("排除".tr+" "+who(p)) {act(DrawAction.Settle(p,false))}
        }
    }
}

@Composable private fun Standing(r:DrawRound,waiting:Set<Int>) {
    var rank=1
    r.standing().forEach { tier ->
        val rolls={p:Int->r.rolls[p].orEmpty().joinToString(" → ") {it.sum().toString()}}
        when {
            tier.all {it in waiting && r.rolls[it].isNullOrEmpty()} -> Note("還沒擲：".tr+tier.joinToString("、") {who(it)})
            tier.size>1 -> Note("同點加擲中：".tr+tier.joinToString("、") {who(it)+" "+rolls(it)})
            else -> Note("$rank. "+who(tier[0])+"  "+rolls(tier[0]))
        }
        rank+=tier.size
    }
}

@Composable private fun RoundResult(r:DrawRound,latest:Boolean) {
    Panel {
        Head("第 {0} 次".trf(r.no)+" · "+typeName(r)+" · "+"已揭曉".tr)
        if(r.type==DrawType.LADDER) {
            val progress=remember {Animatable(if(latest) 0f else 1f)}
            val scope=rememberCoroutineScope()
            LaunchedEffect(Unit) { progress.animateTo(1f,tween(2400,easing=LinearEasing)) }
            if(progress.value<1f) Act("略過動畫") {scope.launch {progress.snapTo(1f)}}
            LadderView(r,progress.value,revealed=true)
            if(progress.value>=1f) r.people.forEach { p -> Note(who(p)+" → "+(r.outcomeOf(p)?.ifBlank {"（空白）".tr} ?: "")) }
        } else {
            r.result.orEmpty().firstOrNull()?.let { win -> r.rolls[win]?.lastOrNull()?.let { DiceFaces(it) } }
            r.result.orEmpty().forEachIndexed { i,p -> Note("${i+1}. "+who(p)+"  "+r.rolls[p].orEmpty().joinToString(" → ") {it.sum().toString()}) }
        }
        drawNotes(r)?.let {Note(it)}
    }
}

/** 上方人名、下方結果。揭曉前不畫橫槓、結果遮住（否則看得出誰會走到哪）；揭曉後畫橫槓並依 progress 逐條走線。 */
@Composable private fun LadderView(r:DrawRound,progress:Float,revealed:Boolean) {
    val n=r.people.size
    val byLane=r.picks.entries.associate {(p,lane)->lane to p}
    val rungs=remember(r.seed,n) {Draw.ladder(r.seed,n)}
    Column(Modifier.fillMaxWidth().testTag("ladder").background(Paper.ground,RoundedCornerShape(16.dp))
        .border(1.dp,Paper.darkLine,RoundedCornerShape(16.dp)).padding(10.dp)) {
        Row(Modifier.fillMaxWidth()) {
            (0 until n).forEach { lane ->
                Label(byLane[lane]?.let {who(it)} ?: "？",13f,byLane[lane]?.let {laneColors[r.people.indexOf(it)%laneColors.size]} ?: Paper.muted,
                    900,align=TextAlign.Center,maxLines=1,modifier=Modifier.weight(1f))
            }
        }
        Canvas(Modifier.fillMaxWidth().height(220.dp).padding(vertical=6.dp)) {
            val w=size.width/n
            val x={lane:Int->w*lane+w/2}
            val rowY={i:Int->size.height*(i+1)/(rungs.size+1)}
            (0 until n).forEach { drawLine(Paper.darkLine,Offset(x(it),0f),Offset(x(it),size.height),3.dp.toPx(),StrokeCap.Round) }
            if(!revealed) return@Canvas
            rungs.forEachIndexed { i,row -> row.forEachIndexed { gap,on ->
                if(on) drawLine(Paper.darkLine,Offset(x(gap),rowY(i)),Offset(x(gap+1),rowY(i)),3.dp.toPx(),StrokeCap.Round)
            } }
            r.people.forEachIndexed { pi,p ->
                val start=r.picks[p] ?: return@forEachIndexed
                val lanes=Draw.path(rungs,start)
                val pts=mutableListOf(Offset(x(start),0f))
                rungs.indices.forEach { i ->
                    pts+=Offset(x(lanes[i]),rowY(i))
                    pts+=Offset(x(lanes[i+1]),rowY(i))
                }
                pts+=Offset(x(lanes.last()),size.height)
                val segs=pts.zipWithNext()
                var budget=segs.sumOf {(a,b)->(b-a).getDistance().toDouble()}.toFloat()*progress
                for((a,b) in segs) {
                    if(budget<=0f) break
                    val len=(b-a).getDistance()
                    val end=if(len<=budget) b else a+(b-a)*(budget/len)
                    drawLine(laneColors[pi%laneColors.size],a,end,4.dp.toPx(),StrokeCap.Round)
                    budget-=len
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            (0 until n).forEach { lane ->
                val text=if(revealed && progress>=1f) r.outcomes[lane].ifBlank {"（空白）".tr} else "？"
                Label(text,13f,Paper.second,700,align=TextAlign.Center,maxLines=2,modifier=Modifier.weight(1f))
            }
        }
    }
}

/** 大顆骰子。 */
@Composable private fun DiceFaces(faces:List<Int>) {
    Row(Modifier.fillMaxWidth().testTag("dice"),horizontalArrangement=Arrangement.spacedBy(12.dp,Alignment.CenterHorizontally)) {
        faces.forEach { f ->
            Canvas(Modifier.size(72.dp).background(Color.White,RoundedCornerShape(14.dp)).border(2.dp,Paper.navy,RoundedCornerShape(14.dp))) {
                val c=size.width
                val at={a:Float,b:Float->Offset(c*a,c*b)}
                val pips=when(f) {
                    1->listOf(at(.5f,.5f))
                    2->listOf(at(.27f,.27f),at(.73f,.73f))
                    3->listOf(at(.27f,.27f),at(.5f,.5f),at(.73f,.73f))
                    4->listOf(at(.27f,.27f),at(.73f,.27f),at(.27f,.73f),at(.73f,.73f))
                    5->listOf(at(.27f,.27f),at(.73f,.27f),at(.5f,.5f),at(.27f,.73f),at(.73f,.73f))
                    else->listOf(at(.27f,.25f),at(.73f,.25f),at(.27f,.5f),at(.73f,.5f),at(.27f,.75f),at(.73f,.75f))
                }
                pips.forEach { drawCircle(if(f==1) Paper.red else Paper.navy,c*.09f,it) }
            }
        }
    }
}
