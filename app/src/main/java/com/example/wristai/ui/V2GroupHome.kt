package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.*

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun GroupPills(items:List<String>,active:Int,action:(Int)->Unit) {
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed {i,title->PaperPill(title,i==active){action(i)}}
    }
}

@Composable internal fun GroupLink(title:String,sub:String,launch:Boolean,action:()->Unit) {
    val shape=Paper.round(16.dp)
    Column(Modifier.fillMaxWidth().background(if(launch)Paper.action else Paper.card,shape)
        .then(if(launch)Modifier else Modifier.border(1.14.dp,Paper.darkLine,shape))
        .touch(if(title=="＋ 發起活動")"發起活動" else title,action).padding(if(launch)16.dp else 14.dp),
        horizontalAlignment=Alignment.CenterHorizontally) {
        Label(title,16.32f,if(launch)Paper.onAction else Paper.navy,900,23f)
        Label(sub,13.12f,if(launch)Paper.onAction.copy(.92f) else Paper.muted,if(launch)700 else 500,19.2f,modifier=Modifier.padding(horizontal=if(launch)5.dp else 0.dp),align=TextAlign.Center)
    }
}

@Composable private fun GroupHistory(title:String,sub:String,status:String,again:(()->Unit)?=null,last:Boolean=false) {
    Column(Modifier.fillMaxWidth().padding(horizontal=2.dp,vertical=11.75.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f).padding(end=if(again==null)12.dp else 0.dp)) {
                Label(title,line=21.6f)
                Label(sub,13.6f,Paper.muted,400,19.04f)
            }
            if(status=="1") CountDot(1,24) else {
                val bg=when(status) {
                    "進行中系列","完成" -> tint(Color(0xFFE2F0E8))
                    "報名中" -> tint(Color(0xFFF1E2BC))
                    else -> Color.Transparent
                }
                Box(Modifier.background(bg,CircleShape).padding(horizontal=9.dp,vertical=2.dp)) {
                    Label(status,13.6f,when(status) { "完成","進行中系列" -> Paper.green; "報名中" -> tint(Color(0xFF7A5A06)); else -> Paper.muted },900,19.04f)
                }
            }
        }
        if(again!=null) {
            Spacer(Modifier.height(7.dp))
            Box(Modifier.align(Alignment.End).heightIn(min=42.dp).background(Paper.cream,CircleShape)
                .border(1.14.dp,Paper.gold,CircleShape).touch("再發起一次",again).padding(horizontal=16.dp),
                contentAlignment=Alignment.Center) { Label("🔁 再發起一次",14.4f,tint(Color(0xFF7A5A06)),900,20f) }
        }
    }
    if(!last) Hairline()
}

@Composable internal fun GroupHomeBody(group:V2Group?,actor:Int,events:List<V2Event>,open:(String)->Unit) {
    var action by rememberSaveable(group?.id) { mutableIntStateOf(-1) }
    var attendance by rememberSaveable(group?.id) { mutableIntStateOf(0) }
    var summary by rememberSaveable(group?.id) { mutableStateOf(true) }
    var members by rememberSaveable(group?.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().testTag("grouphomeBody").verticalScroll(rememberScrollState())
        .padding(horizontal=18.dp).padding(top=10.dp,bottom=18.dp)) {
        PaperTitle(group?.name?:"我們這一家",if(group==null)"7 人 · 家人" else "成員".tr+" · "+group.members.size)
        GroupPills(listOf("管理","對話","📌 佈告欄","成員"),if(members)3 else 0) {
            when(it) {
                0 -> members=false
                1 -> open(if(group==null)"chats" else "room")
                2 -> open(if(group==null)"board" else "groupBoard")
                3 -> if(group==null) open("friends") else members=true
            }
        }
        if(members && group!=null) {
            Spacer(Modifier.height(12.dp))
            SheetCard {
                Label("管理員".tr+" · "+people[group.owner])
                BodyNote(group.members.joinToString {people[it]})
                PaperAction(if(group.manages(actor))"管理成員" else "成員與角色"){open("manage")}
            }
            return@Column
        }
        if(group==null || group.canHost(actor)) {
            GroupLink("＋ 發起活動","選活動樣本：聚會、登山、騎乘、羽球…同一個群都能辦",true){open("launch")}
            Spacer(Modifier.height(12.dp))
        }
        if(group!=null) {
            if(group.owner!=actor && !group.anyoneHosts && events.none {it.group==group.id}) {
                SheetCard {
                    Label("管理員".tr+" · "+people[group.owner])
                    BodyNote(group.members.joinToString {people[it]})
                }
            }
            events.filter {it.group==group.id}.forEach {event->
                SheetCard( modifier=Modifier.touch("查看活動"){open("event/"+event.id)}) {
                    Label(event.title)
                    BodyNote(event.place)
                }
                Spacer(Modifier.height(12.dp))
            }
            SheetCard(modifier=Modifier.touch("平安回報"){open(ActivityScreens.safetyRoute(group.id))}) {      // 自己群組的家庭平安頁
                Label("🏠 家庭平安頁")
                BodyNote("邀請家人、平安回報、分享設定")
            }
            Spacer(Modifier.height(12.dp))
            SheetCard(modifier=Modifier.touch("群組抽籤"){open(ActivityScreens.groupRoute("draw",group.id))}) {     // 群組頁抽籤（任何成員可發起）
                Label("🪜 爬梯子・骰子")
                BodyNote("誰買單、分隊、順序，群組任何人都能發起")
            }
            Spacer(Modifier.height(12.dp))
            return@Column
        }
        if(summary) {
            Spacer(Modifier.height(14.dp))
            Column(Modifier.fillMaxWidth().background(Paper.navy,Paper.round(18.dp)).padding(15.dp)) {
                Label("🤖 大D 整理好了",15.68f,Paper.card,700,25.87f)
                Spacer(Modifier.height(5.dp))
                Label("週日晚餐 6 人確認、1 人未回；媽媽回診改下午 3 點，已同步到大家的今天頁。",14.4f,tint(Color(0xFFC9D2E4)),400,23.76f,modifier=Modifier.padding(end=9.dp))
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                    listOf("提醒未回覆的人","先不用").forEachIndexed {i,label->
                        val shape=Paper.round(12.dp)
                        Box(Modifier.weight(1f).heightIn(min=44.dp).then(if(i==0)Modifier.background(Paper.gold,shape)
                            else Modifier.border(1.14.dp,tint(Color(0xFF3A4A68)),shape)).touch(label){summary=false},
                            contentAlignment=Alignment.Center) {Label(label,13.33f,if(i==0)Paper.card else tint(Color(0xFFC9D2E4)),900)}
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Spacer(Modifier.height(3.dp))
            PaperTag("下一個活動 · 點卡片看詳情",true)
            Spacer(Modifier.height(8.dp))
            Label("週日晚餐 · 阿嬤家",line=26.4f)
            BodyNote("週日 18:30 · 參加 6 · 請假 0 · 未回 1")
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(9.dp).background(Paper.inset,CircleShape)) {
                Spacer(Modifier.fillMaxWidth(.86f).fillMaxHeight().background(tint(Color(0xFF2A9BC4)),CircleShape))
            }
            Spacer(Modifier.height(10.dp))
            GroupPills(listOf("✓ 我參加","請假","📍 地點"),attendance){if(it<2)attendance=it else open("activity")}
            Spacer(Modifier.height(12.dp))
            GroupLink("查看活動詳情 ›","出席名單、攜帶清單、天氣、GPS、費用、照片都在活動專頁",false){open("activity")}
        }
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Spacer(Modifier.height(3.dp))
            PaperTag("🔁 每週日固定 · 不是一次性的")
            Spacer(Modifier.height(8.dp))
            Label("活動怎麼再約、改期、取消？",line=26.4f)
            BodyNote("週日晚餐是固定週期：這週結束，下週自動產生新一場，出席重新確認，不用重建。不定期活動（登山、騎乘）按「再約一次」複製上次設定、只改日期。取消分「取消這一次」和「結束整個系列」，只有主辦人／管理者能按。")
            Spacer(Modifier.height(10.dp))
            GroupPills(listOf("🔁 再約一次","改期","取消這一次"),action){action=it}
            ChoiceStatus(when(action) {
                0 -> "🔁 再約一次：複製週日晚餐的時間、地點（阿嬤家）與成員，只改日期；出席重置為未回，新活動卡進大家的建議欄。固定週期本來就會自動產生下一場，這顆是給臨時加開用的。"
                1 -> "🗓 改期：只改這一次（下週照常）。選新時間 → 確認卡 → 一次通知全群，舊時間劃線；已確認的 6 人變「待重新確認」，大D 私下提醒，不在群組點名。"
                2 -> "✕ 取消這一次：先選原因（例如阿嬤臨時有事）→ 二次確認 → 一次通知全群、提醒停止；下週日晚餐照常自動產生。取消整系列是另一顆按鈕，只有主辦人／管理者看得到。"
                else -> "點上面試試：每一種都會先跳確認卡，不會按錯就取消。"
            })
        }
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Label("這個群組發起過的活動",line=26.4f,modifier=Modifier.weight(1f))
                PaperTag("不綁類型",true)
            }
            GroupHistory("🍲 週日晚餐","聚會餐敘樣本 · 媽媽發起 · 每週日固定","進行中系列")
            GroupHistory("🥾 七星山登山","登山健行樣本 · 妹妹發起 · 上週六已完成，照片在佈告欄","已完成",{open("launch")})
            GroupHistory("🍲 上個月全家聚餐","聚會餐敘樣本 · 媽媽發起 · 上個月已完成","已完成",{open("launch")})
            GroupHistory("🏸 週三羽球","羽球運動樣本 · 小芬發起 · 候補 2 人","報名中")
            Column(Modifier.padding(end=6.dp)) { BodyNote("同一個家人群，三種活動三個人發起——樣本跟著活動走，不跟著群組走。已完成的活動事後隨時能再發起，不必活動當下就決定：點「再發起一次」，設定複製成新的一場，換新日期、重新邀請；舊活動的照片、出席與費用紀錄原地不動。",9f,listOf("已完成的活動事後隨時能再發起")) }
        }
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Label("待處理",line=26.4f)
            Spacer(Modifier.height(6.dp))
            GroupHistory("確認週報分享範圍","飲食週報要送到 LINE 給誰？","1")
            Box(Modifier.touch("平安回報"){open(ActivityScreens.safetyRoute(group?.id ?: ActivityScreens.sampleGroup(actor)))}){                 // 自己群組的平安頁；示範群組頁開示範家庭
                GroupHistory("平安回報","今天全員已回報","完成",last=true)
            }
        }
    }
}
