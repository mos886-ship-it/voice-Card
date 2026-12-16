package com.example.wristai.ui

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.*
import java.time.LocalDate
import java.time.LocalTime

internal typealias V2Save = (V2Workspace.()->V2Workspace)->Boolean

@Composable internal fun V2Create(targets:List<Int>,initialAnyone:Boolean,create:(String,Set<Int>,Boolean,Boolean)->Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var invited by rememberSaveable { mutableStateOf(listOf<Int>()) }
    var anyone by rememberSaveable { mutableStateOf(initialAnyone) }
    var ai by rememberSaveable { mutableStateOf(false) }
    Head("建立群組".tr+"   "+(step+1)+" / 3")
    Panel {
        when(step) {
            0 -> Input("群組名稱",name) {name=it.take(80)}
            1 -> targets.forEach { who -> Toggle(people[who],who in invited) {
                invited=if(who in invited) invited-who else invited+who
            } }
            else -> {
                Head(name)
                Note(invited.joinToString { people[it] })
                Toggle("所有成員可發起活動",anyone) {anyone=!anyone}
                Toggle("允許佈告草稿",ai) {ai=!ai}
                Note("活動只對指定成員開放".tr)
            }
        }
        if(step<2 && name.isNotBlank()) Act("下一步",true) {step++}
        if(step==2) Act("完成建群",true) {create(name,invited.toSet(),anyone,ai)}
        if(step>0) Act("上一步") {step--}
    }
}

@Composable internal fun V2Launch(groups:List<V2Group>,gid:Int,actor:Int,today:Long,draft:com.example.voiceai.talkcore.V2LaunchDraft?,
                                  submit:(V2Workspace.()->V2Workspace)->Unit) {
    var selected by rememberSaveable {mutableIntStateOf(groups.indexOfFirst {it.id==gid}.coerceAtLeast(0))}
    val g=groups.getOrElse(selected) { groups.first() }
    val choices=ActivityScreens.launchChoices
    var kind by rememberSaveable {mutableIntStateOf(choices.indexOf(draft?.module ?: "dinner"))}
    var title by rememberSaveable {mutableStateOf("")}
    var place by rememberSaveable {mutableStateOf("")}
    var day by rememberSaveable {mutableLongStateOf(today)}
    var min by rememberSaveable {mutableStateOf("1")}
    var cap by rememberSaveable {mutableStateOf("6")}
    var week by rememberSaveable {mutableIntStateOf(0)}
    var radius by rememberSaveable {mutableIntStateOf(1)}
    var invited by rememberSaveable(g.id) {mutableStateOf(if(draft?.scope==1)listOf(actor) else g.members.toList())}
    Head("發起活動".tr)
    Panel {
        Choices(groups.map {it.name},selected) {selected=it}
        Choices(choices.map(ActivityScreens::label),kind) {kind=it}
        Input("活動名稱",title) {title=it.take(100)}
        Days(day) {day=it}
        Input("集合點",place) {place=it.take(160)}
        Note("到達半徑".tr)
        Choices(listOf("50 m","100 m","200 m"),radius) {radius=it}
    }
    Panel {
        Note("活動只對指定成員開放".tr)
        g.members.filter { it!=actor }.forEach { who ->
            Toggle(people[who],who in invited) {invited=if(who in invited) invited-who else invited+who}
        }
        Input("最少成團人數",min) {min=it.filter(Char::isDigit).take(2)}
        Input("人數上限",cap) {cap=it.filter(Char::isDigit).take(2)}
        Choices(listOf("單次","每週，共四次"),week) {week=it}
        Act("建立活動",true) {
            submit { launch(actor,g.id,choices[kind],title.ifBlank {ActivityScreens.label(choices[kind]).tr},day,place,
                min.toInt(),cap.toInt(),invited.toSet(),if(week==0) 1 else 4,listOf(50,100,200)[radius]) }
        }
    }
}

@Composable internal fun V2EventPage(page:String,state:V2Workspace,actor:Int,e:V2Event,now:Long,today:Long,
                                    save:V2Save,go:(String)->Unit,root:(String)->Unit) {
    val id=e.id
    val host=actor==e.host
    val closed=e.phase==V2Phase.DONE || e.phase==V2Phase.CANCELLED
    var text by rememberSaveable(id) {mutableStateOf("")}
    var date by rememberSaveable(id,e.day) {mutableLongStateOf(e.day)}
    var confirm by rememberSaveable(id) {mutableStateOf(false)}
    Head(e.title)
    Note(state.group(actor,e.group).name+" · "+people[e.host]+" · "+phases[e.phase.ordinal].tr)
    if(page=="detail") {
        V2Deep(state,actor,e,now,save)
        return
    }
    if(page=="draw") {
        V2DrawPage(state,actor,e,now,save)
        Act("查看活動") { root("event") }
        return
    }
    if(page=="vote") {
        Panel {
            Head("群組投票".tr)
            Note(LocalDate.ofEpochDay(e.day).toString()+" · "+e.place)
            val labels=listOf("贊成","反對","棄權")
            V2Vote.entries.forEach { v ->
                Note(labels[v.ordinal].tr+"  "+e.votes.values.count {it==v})
            }
            if(e.phase==V2Phase.OPEN) {
                Choices(labels,e.votes[actor]?.ordinal ?: -1) { save {vote(actor,id,V2Vote.entries[it])} }
                if(host) {
                    val quiet=LocalTime.now().hour !in 8..21
                    val cooldown=14400000L
                    if(quiet) Note("安靜時段".tr)
                    else if(e.audience.any {it!=actor && e.canRemind(it,now,cooldown)})
                        Act("提醒未投票者") {save {remind(actor,id,now,quiet,cooldown)}}
                    if(e.approved && e.going.size>=e.minimum) Act("確認成團",true) {
                        if(save {advance(actor,id)}) root("event")
                    } else Note("需達最低報名與贊成人數，且贊成多於反對".tr)
                }
            }
        }
        Act("查看活動") { root("event") }
        return
    }
    Panel {
        Note(LocalDate.ofEpochDay(e.day).toString()+" · "+e.place+" · "+e.radius+" m")
        Head("已報名".tr+"  "+e.going.size+" / "+e.limit)
        Note(e.going.joinToString { people[it] }.ifBlank {"—"})
        if(e.waiting.isNotEmpty()) Note("候補".tr+" · "+e.waiting.joinToString {people[it]})
        if(e.active) Act(if(actor in e.queue) "取消報名" else "報名",true) {save {attend(actor,id,actor !in e.queue)}}
        if(e.phase==V2Phase.OPEN && actor in e.reminders && actor !in e.votes) Note("請投票".tr)
        Act("群組投票") {go("vote")}
        Act(ActivityScreens.label(e.module)) {go("detail")}
        if(host && e.phase==V2Phase.CONFIRMED && e.going.size>=e.minimum) Act("開始活動",true) {save {advance(actor,id)}}
        if(host && e.phase==V2Phase.RUNNING) Act("結束活動",true) {save {advance(actor,id)}}
    }
    if(e.drawEnabled) V2DrawCard(e,actor) {go("draw")}
    Panel {
        Head("佈告".tr)
        e.board.forEach {Note(it)}
        e.checklist.forEachIndexed { i,item ->
            if(closed) Note((if(i in e.checked) "✓ " else "○ ")+item)
            else Toggle(item,i in e.checked) {save {check(actor,id,i)}}
        }
        if(host && !closed) {
            Input("佈告或清單內容",text) {text=it}
            if(text.isNotBlank()) {
                Act("發布佈告",true) {if(save {add(actor,id,text,false)}) text=""}
                Act("加入清單") {if(save {add(actor,id,text,true)}) text=""}
                if(state.group(actor,e.group).assistants && e.active && "board" in state.permissions[actor].orEmpty())
                    Act("送到建議待確認") {if(save {propose(actor,id,text,now)}) root("suggestions")}
            }
        }
        Act("查看佈告") {root("board")}
    }
    if(host) Panel {
        Days(date) {date=it}
        if(e.active && date!=e.day) {
            Act("改期並重新報名") {save {reschedule(actor,id,date,false)}}
            if(state.events.any {it.series==e.series && it.id!=id && it.active})
                Act("整系列改期") {save {reschedule(actor,id,date,true)}}
        }
        Act("再發起") {if(save {repeat(actor,id,maxOf(date,today))}) root("all")}
        if(!closed) {
            if(confirm) Act("確認取消活動") {save {cancel(actor,id,now)}}
            else Act("取消活動") {confirm=true}
        }
        if(e.cancelledAt?.let {now-it in 0L until 86400000L}==true)
            Act("復原活動") {save {restore(actor,id,System.currentTimeMillis())}}
        if(!closed) {                                                                     // 轉移主辦（只有主辦，W8）
            val heirs=(e.audience intersect state.group(actor,e.group).members).filter { it!=actor }.sorted()
            if(heirs.isNotEmpty()) {
                Note("轉移主辦".tr)
                heirs.forEach { p -> Act("轉移主辦給 {0}".trf(people.getOrElse(p) {"#$p"})) {save {transferHost(actor,id,p)}} }
            }
        }
    }
    val undo=e.cancelledAt?.let {now-it in 0L until 86400000L}==true
    if(!host && (!closed || undo) && state.group(actor,e.group).manages(actor)) Panel {  // 群主、管理者也能取消、復原活動（W8）
        if(!closed) {
            if(confirm) Act("確認取消活動") {save {cancel(actor,id,now)}}
            else Act("取消活動") {confirm=true}
        }
        if(undo) Act("復原活動") {save {restore(actor,id,System.currentTimeMillis())}}
    }
}

@Composable private fun V2Deep(state:V2Workspace,actor:Int,e:V2Event,now:Long,save:V2Save) {
    var solo by rememberSaveable(e.id) {mutableStateOf(false)}
    val module=e.info.module
    val family=module===CustomModule
    val members=e.audience.sorted()
    var who by rememberSaveable {mutableIntStateOf(members.indexOf(actor))}
    Head(ActivityScreens.label(e.module).tr)
    if(family) Choices(members.map {people[it]},who) {who=it}
    else Choices(listOf("群組","個人"),if(solo) 1 else 0) {solo=it==1}
    key(solo,who) {
        fun <D> data(m:ActivityModule<D>)=state.data(actor,e.id,solo,m)
        val canEdit=(solo || actor==e.host) && e.phase!=V2Phase.CANCELLED && e.phase!=V2Phase.DONE
        var text by rememberSaveable {mutableStateOf("")}
        /** C4：所有活動資料都經 talkcore 模組改（權限與規則在模組，畫面不再自己改 V2Detail）。 */
        fun act(action:ModuleAction,personal:Boolean=solo) = save {act(actor,e.id,personal,action,now)}
        if(!canEdit && !family) Note("群組資料由發起人管理".tr)
        Panel {
            when(module) {
                RideModule,HikeModule -> {
                    val d=data(module as TrackModule)
                    val sample=d.reading(now)
                    Note("合成定位".tr+" · "+e.place)
                    Head((sample?.metres ?: "--").toString()+" m   ·   "+(sample?.speed ?: "--")+" km/h")
                    if(module===HikeModule) {
                        Note("海拔".tr+" "+(sample?.altitude ?: "--")+" m  ·  "+"爬升".tr+" "+d.ascent+" m")
                        Note("步數".tr+" "+(sample?.steps ?: "--"))
                        Note("離線時無法保證送出求救訊息".tr)
                    }
                    Note(if(d.arrived(e.radius,now)) "已到達".tr else "尚未確認到達".tr)
                    if(canEdit) Act("新增模擬定位",true) {
                        val i=d.track.size+1
                        act(TrackAction.Add(V2Sample(System.currentTimeMillis(),100+i*3,(160-i*40).coerceAtLeast(0),
                            8,if(module===HikeModule) 4 else 18,i*40,i*55)))
                    }
                }
                BadmintonModule -> {
                    val d=data(BadmintonModule)
                    if(canEdit && d.games.isEmpty() && d.left+d.right==0)
                        Toggle("雙打",d.doubles) {act(BadmintonAction.Doubles(!d.doubles))}
                    Head("A   "+d.left+"  :  "+d.right+"   B")
                    Note("發球".tr+" · "+if(d.serveLeft) "A" else "B")
                    d.games.forEach { Note(it) }
                    if(canEdit && maxOf(d.leftWins,d.rightWins)<2) {
                        Act("A +1",true) {act(BadmintonAction.Point(true))}
                        Act("B +1") {act(BadmintonAction.Point(false))}
                    }
                }
                GolfModule -> {
                    var player by rememberSaveable {mutableIntStateOf(0)}
                    var hole by rememberSaveable {mutableIntStateOf(0)}
                    val count=if(solo) 1 else e.limit.coerceAtMost(16)
                    Choices(List(count) {"${'A'+it/4}${it%4+1}"},player) {player=it}
                    Choices(List(18) {(it+1).toString()},hole) {hole=it}
                    val scores=data(GolfModule).holes[player]
                    Head("總桿".tr+" "+(scores?.sum() ?: 0))
                    Note("本洞".tr+" "+(scores?.get(hole) ?: "—"))
                    if(canEdit) {
                        Input("桿數",text) {text=it.filter(Char::isDigit).take(2)}
                        if((text.toIntOrNull() ?: 0)>0) Act("儲存",true) {act(GolfAction.Stroke(player,hole,text.toInt()));text=""}
                    }
                }
                CustomModule -> {
                    val person=members[who]
                    Head(people[person])
                    Note(if(data(CustomModule).fresh(person,now)) "一小時內已回報".tr else "尚無近期回報".tr)
                    if(person==actor && (e.active || e.phase==V2Phase.RUNNING))
                        Act("回報平安",true) {act(CustomAction.Report,personal=false)}
                }
                DinnerModule -> {
                    val d=data(DinnerModule)
                    val count=if(solo) 1 else e.going.size
                    Head("分帳".tr+" · "+count)
                    if(count>0) Note(d.split(count).joinToString("  /  "))
                    if(canEdit) {
                        var cost by rememberSaveable {mutableStateOf(d.expense.toString())}
                        Input("總費用",cost) {cost=it.filter(Char::isDigit).take(8)}
                        if(cost.isNotBlank()) Act("更新分帳") {act(DinnerAction.Expense(cost.toInt()))}
                    }
                    d.diet.forEach { (person,item) -> Note(people[person]+" · "+item) }
                    if(e.active || e.phase==V2Phase.RUNNING) {
                        Input("菜單偏好",text) {text=it}
                        if(text.isNotBlank()) Act(if(solo) "儲存" else "分享給受邀者") {
                            act(DinnerAction.Diet(text))
                            text=""
                        }
                    }
                }
                CareModule -> {
                    val d=data(CareModule)
                    Note("人工輸入".tr)
                    Note("陪診".tr+" · "+d.companions.joinToString {people[it]})
                    if(canEdit) members.filter { !solo || it==actor }.forEach { person ->
                        Toggle(people[person],person in d.companions) {
                            act(CareAction.Escort(person,person !in d.companions))
                        }
                    }
                }
            }
        }
        when(module) {
            DinnerModule -> DinnerBody(!solo,{},state,e.id,actor,save,now)
            CareModule -> CareBody(!solo,{},state,e.id,actor,save,now)
            else -> Unit
        }
        if(module===DinnerModule || module===CareModule) Panel {
            Head(if(module===DinnerModule) "過敏與餐廳備註".tr else "藥單與醫囑來源".tr)
            (if(module===DinnerModule) data(DinnerModule).notes else data(CareModule).notes).forEach {Note(it)}
            if(canEdit) {
                var note by rememberSaveable {mutableStateOf("")}
                Input("備註",note) {note=it}
                if(note.isNotBlank()) Act(if(solo) "儲存" else "分享給受邀者") {
                    act(if(module===DinnerModule) DinnerAction.Note(note) else CareAction.Note(note));note=""
                }
            }
        }
    }
}
