package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.wristai.R
import org.json.*

private fun JSONObject.str(key:String)=getString(key)
private fun JSONArray.rows()=(0 until length()).map {getJSONArray(it)}
private fun JSONObject.names(key:String)=getJSONArray(key).let {arr->List(arr.length()){arr.getString(it)}}
@Composable private fun Gap(n:Float=12f)=Spacer(Modifier.height(n.dp))
@Composable private fun SmallTag(text:String,color:Color=Paper.blue) {
    val bg=when(color) {
        Paper.green->tint(Color(0xFFE2F0E8))
        Paper.red->tint(Color(0xFFFFE6E6))
        Paper.gold->tint(Color(0xFFF1E2BC))
        Paper.navy->Paper.navy
        else->tint(Color(0xFFE1F0F5))
    }
    Box(Modifier.background(bg,CircleShape).padding(horizontal=9.dp,vertical=2.dp)) {
        Label(text,12f,when(color){Paper.gold->tint(Color(0xFF7A5A06));Paper.navy->Paper.card;else->color},900,19.8f)
    }
}
@Composable private fun ActivityHeader(text:String,tag:String,color:Color=Paper.blue) {
    Row(verticalAlignment=Alignment.CenterVertically) {
        Label(text,line=26.4f,modifier=Modifier.weight(1f))
        SmallTag(tag,color)
    }
}
@Composable private fun Actions(labels:List<String>,dark:Boolean=false,neutral:Boolean=false,click:(Int)->Unit) {
    Gap()
    Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        labels.forEachIndexed {i,text->
            val shape=Paper.round(12.dp)
            val gold=i==0 && !neutral
            val red=neutral && i==2
            val bg=if(gold)Paper.gold else if(dark) Paper.navy else Paper.ground
            val line=when {gold->Paper.gold;red->Paper.red;dark->tint(Color(0xFF3A4A68));else->Paper.darkLine}
            Box(Modifier.weight(1f).heightIn(min=if(dark)44.dp else 46.dp)
                .background(bg,shape).border(1.14.dp,line,shape).touch(text){click(i)}.padding(11.dp),
                contentAlignment=Alignment.Center) {
                Label(text,13.33f,when {gold->Paper.card;red->Paper.red;dark->tint(Color(0xFFC9D2E4));else->Paper.second},
                    900,20f,align=androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ActivityBody(back:()->Unit,open:(String)->Unit) {
    val ctx=LocalContext.current
    val data=remember {JSONArray(ctx.resources.openRawResource(R.raw.v2_activities).bufferedReader().use {it.readText()})}
    var index by rememberSaveable {mutableIntStateOf(0)}
    val holder=rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize().testTag("activityBody").verticalScroll(rememberScrollState())
        .padding(horizontal=18.dp).padding(top=10.dp,bottom=18.dp)) {
        val a=data.getJSONObject(index)
        Row(Modifier.padding(top=6.dp,bottom=14.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
            BackPill("‹ 群組首頁",back)
            Label("活動詳情",21.6f,line=35.64f,serif=true,modifier=Modifier.weight(1f))
            SmallTag(a.str("group"),Paper.gold)
        }
        Label("切換活動樣本範例——注意每場的發起群組都不同：樣本跟著活動走，任何群都能發起。",14.08f,Paper.muted,400,23.23f,strong=listOf("活動樣本"))
        Gap(8f)
        val shape=Paper.round(22.dp)
        FlowRow(Modifier.fillMaxWidth().background(Paper.inset,shape).border(1.14.dp,Paper.darkLine,shape).padding(6.dp),
            maxItemsInEachRow=4,horizontalArrangement=Arrangement.spacedBy(5.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            listOf("🍲 聚會","🥾 登山","🚴 騎乘","🏸 羽球","⛳ 高爾夫","🍲 聚餐","🏥 回診").forEachIndexed {i,text->
                Box(Modifier.width(77.8.dp).heightIn(min=44.dp).then(if(index==i) Modifier.shadow(6.dp,CircleShape) else Modifier).background(if(index==i)Paper.navy else Color.Transparent,CircleShape)
                    .touch(text){index=i}.padding(horizontal=1.dp),contentAlignment=Alignment.Center) {
                    Label(text,14.72f,if(index==i)Paper.card else Paper.second,900,20f)
                }
            }
        }
        holder.SaveableStateProvider(index) { ActivityCards(a,index,open) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ActivityCards(a:JSONObject,index:Int,open:(String)->Unit) {
    val roster=listOf("going","leave","unreplied","wait").map {a.names(it)}
    var rsvp by rememberSaveable {mutableIntStateOf(roster.indexOfFirst {"你" in it})}
    val names=roster.mapIndexed {i,list->if(i==rsvp)listOf("你")+(list-"你") else list-"你"}
    val checks=a.getJSONArray("check").rows()
    var done by rememberSaveable {mutableStateOf(checks.indices.filter {checks[it].getBoolean(2)})}
    var paid by rememberSaveable {mutableStateOf(a.getBoolean("minePaid"))}
    var reminder by rememberSaveable {mutableStateOf(false)}
    val mine=checks.indices.filter {it !in done && checks[it].getString(1).startsWith("你")}
    val other=checks.size-done.size-mine.size
    val price=a.getInt("costPer")
    val summary=listOfNotNull(
        if(names[2].isEmpty())"全員都回覆了".tr else "還沒回覆：".tr+names[2].joinToString("、")+"（我只會私下提醒，不公開點名）".tr,
        if(mine.isEmpty())"你要帶的都勾好了".tr else "你要帶的還沒勾：".tr+mine.joinToString("、"){checks[it].getString(0)},
        if(other>0)"清單還有 ".tr+other+" 項等負責人確認".tr else null,
        if(paid)"你的費用繳好了".tr else "費用你還沒繳（NT$".tr+price+"）"
    ).joinToString("；")+"。"
    Gap()
    val frame=listOf(Paper.blueFrame,Paper.greenFrame,Paper.goldFrame,Paper.redFrame,Paper.greenFrame,Paper.redFrame,Paper.blueFrame)[index]
    SheetCard(frame,modifier=Modifier.border(1.9.dp,frame,Paper.round(18.dp))) {
        Gap(4f)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(3.5.dp)) {
            SmallTag(a.str("tplTag"));SmallTag(a.str("recur"),Paper.gold);SmallTag("報名中",Paper.green)
        }
        Gap(9f)
        Label(a.str("title"),21.12f,line=28.51f,serif=true)
        Gap(4f)
        Label("🕐 "+a.str("time")+"\n📍 "+a.str("meet")+" · "+a.str("meetNote")+"\n"+a.str("host")+" · "+a.str("desc"),
            15.04f,Paper.second,400,24.5f,strong=listOf(a.str("time"),a.str("meet")))
        Gap()
        Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            listOf("✓ 我參加","請假","候補").forEachIndexed {i,text->
                val id=listOf(0,1,3)[i]
                val shape=Paper.round(12.dp)
                Box(Modifier.weight(1f).height(50.dp).background(if(id==rsvp)Paper.navy else Paper.ground,shape)
                    .border(1.dp,if(id==rsvp)Paper.navy else Paper.darkLine,shape).touch(text){rsvp=id},contentAlignment=Alignment.Center) {
                    Label(text,14f,if(id==rsvp)Paper.card else Paper.second,900)
                }
            }
        }
        ChoiceStatus(when(rsvp) {
            0->"✓ 你已回覆參加，出發前大D 會提醒你集合時間與要帶的東西。"
            1->"你已請假；候補會依序遞補，大D 私下通知遞補者。"
            3->"你在候補名單，有人請假大D 會私下問你要不要遞補。"
            else->"你還沒回覆，按上面任一顆就好。"
        })
    }
    Gap(14f)
    Column(Modifier.fillMaxWidth().background(Paper.navy,Paper.round(18.dp)).padding(15.dp)) {
        Label("🤖 大D 秘書摘要",15.68f,Paper.card,700,25.87f)
        Gap(5f)
        Label(summary,14.4f,tint(Color(0xFFC9D2E4)),400,23.76f)
        val remind=if(names[2].isEmpty())"全員已回覆，不用提醒".tr else "私下提醒未回的 ".tr+names[2].size+" 人".tr
        Actions(listOf(remind,"去群組對話"),dark=true){if(it==0)reminder=true else open("chats")}
        if(reminder) Label(remind,13f,Paper.card)
    }
    Gap()
    GroupLink(a.names("deep")[0],a.names("deep")[1],true){open(ActivityScreens.groupRoutes[a.optString("groupFeature")] ?: ActivityScreens.deepLink(a.getString("module")))}
    Gap()
    ActivityMap(a)
    Gap()
    SheetCard {
        ActivityHeader("👥 出席名單",a.str("cap"))
        Gap()
        val keys=listOf("參加","請假","未回","候補")
        val colors=listOf(Paper.green,Paper.red,Paper.gold,Paper.blue)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            names.forEachIndexed {i,group->
                val shape=Paper.round(12.dp)
                Column(Modifier.weight(1f).height(72.dp).background(colors[i].copy(.12f),shape).border(1.dp,colors[i],shape),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                    Label(group.size.toString(),20.8f,weight=900)
                    Label(keys[i],13f,Paper.muted)
                }
            }
        }
        names.forEachIndexed {i,list->
            Gap(8f)
            Row {
                Label(keys[i],13.76f,line=26f,modifier=Modifier.width(52.dp))
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    list.ifEmpty {listOf("目前沒有")}.forEach {n->
                        Box(Modifier.background(if(n=="你")Paper.navy else Paper.ground,CircleShape)
                            .border(.8.dp,Paper.line,CircleShape).padding(horizontal=12.dp,vertical=5.dp)) {
                            Label(n,13.6f,when(n){"你"->Paper.card;"目前沒有"->Paper.muted;else->Paper.second},900,18.8f)
                        }
                    }
                }
            }
        }
        BodyNote("有人請假，候補依序遞補、大D 私下通知遞補者；未回名單只有主辦人／管理者看得到，群組裡只顯示人數，不公開點名。",12f)
    }
    Gap()
    SheetCard {
        ActivityHeader(a.str("checkTitle"),"已確認 ".tr+done.size+"／"+checks.size,Paper.gold)
        Gap(8f)
        Box(Modifier.fillMaxWidth().height(9.dp).background(Paper.inset,CircleShape)) {
            Spacer(Modifier.fillMaxWidth(done.size.toFloat()/checks.size).height(9.dp).background(tint(Color(0xFF2A9BC4)),CircleShape))
        }
        Gap(6f)
        checks.forEachIndexed {i,c->
            if(i>0) Hairline()
            val on=i in done
            val shape=Paper.round(8.dp)
            Row(Modifier.fillMaxWidth().heightIn(min=62.6.dp).touch(c.getString(0)){done=if(on)done-i else done+i},
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(26.dp).background(if(on)Paper.green else Paper.card,shape)
                    .border(1.4.dp,if(on)Paper.green else Paper.darkLine,shape)) { if(on) Label("✓",13.6f,Paper.muted) }
                Column(Modifier.weight(1f)) {
                    Box {
                        Label(c.getString(0),16f,if(on)Paper.muted else Paper.navy)
                        if(on) Spacer(Modifier.matchParentSize().drawLineThrough())
                    }
                    Label(if(on)"已確認" else "點一下勾選確認",13.6f,Paper.muted,400)
                }
                SmallTag(c.getString(1),if(c.getString(1).startsWith("你"))Paper.gold else Paper.blue)
            }
        }
        BodyNote(a.str("checkNote"),9f)
    }
    Gap()
    SheetCard {
        Label("🌤 天氣",line=26.4f)
        Gap(6f)
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Label(a.str("weatherIc"),36.8f,line=37f)
            Column {
                Label(a.str("weatherMain"),17.6f,line=26f)
                Label(a.str("weatherSub"),13.6f,Paper.muted,400,21f)
            }
        }
        BodyNote(a.str("weatherTip"),10f)
    }
    Gap()
    var vote by rememberSaveable {mutableIntStateOf(-1)}
    var details by rememberSaveable {mutableStateOf(false)}
    val opts=a.getJSONArray("vote").rows()
    SheetCard {
        ActivityHeader(a.str("voteTitle"),a.str("voteTag"),Paper.red)
        val total=opts.sumOf {it.getInt(1)}+if(vote>=0)1 else 0
        opts.forEachIndexed {i,opt->
            val count=opt.getInt(1)+if(vote==i)1 else 0
            val shape=Paper.round(12.dp)
            Gap(10f)
            Box(Modifier.fillMaxWidth().height(50.dp).clip(shape).border(1.dp,Paper.darkLine,shape).touch(opt.getString(0)){vote=i}) {
                Spacer(Modifier.fillMaxWidth(count.toFloat()/total.coerceAtLeast(1)).fillMaxHeight().background(tint(Color(0xFFE1F0F5))))
                Row(Modifier.fillMaxSize().padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically) {
                    Label(opt.getString(0),14.4f,modifier=Modifier.weight(1f))
                    Label(count.toString()+" 票".tr,14.4f,Paper.blue,900)
                }
            }
        }
        ChoiceStatus(if(vote<0)"點選項就投好；提醒只私下找未投者，結果貼佈告欄。" else "✓ 你投了「".tr+opts[vote].getString(0)+"」，截止前可以改投。".tr)
        Gap(14f);Hairline();Gap(6f)
        val paidCount=a.getInt("paid")+paid.compareTo(a.getBoolean("minePaid"))
        listOf(a.str("costLabel") to a.str("costMain"),"已繳進度" to (paidCount.toString()+"／"+a.getInt("payers")+" 人已繳".tr+if(paid)"（含你）".tr else "（你還沒繳）".tr)).forEachIndexed {i,pair->
            if(i==1)Hairline()
            Row(Modifier.fillMaxWidth().padding(horizontal=2.dp,vertical=9.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                Label(pair.first,14.88f,line=24.55f)
                Label(pair.second,14.88f,Paper.muted,400,24.55f)
            }
        }
        Actions(listOf(if(paid)"✓ 你已繳 NT$".tr+price+"（點了取消）".tr else "我已繳 NT$".tr+price,"看分攤明細")){
            if(it==0)paid=!paid else details=!details
        }
        if(details) ChoiceStatus(a.str("costDetail")) else Gap()
    }
    Gap()
    SheetCard {
        var photoCount by rememberSaveable {mutableIntStateOf(0)}
        ActivityHeader("📸 照片打卡",a.str("photoTag")+if(photoCount>0)" +$photoCount" else "")
        Gap(10f)
        Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            a.getJSONArray("photos").rows().forEach {photo->
                val colors=Regex("#[A-Fa-f0-9]{6}").findAll(photo.getString(1)).map {Color(android.graphics.Color.parseColor(it.value))}.toList()
                Box(Modifier.weight(1f).height(82.dp).background(Brush.linearGradient(colors),Paper.round(14.dp))
                    .padding(7.dp),contentAlignment=Alignment.BottomCenter) {
                    Label(photo.getString(0),12f,Paper.card,900)
                }
            }
        }
        Actions(listOf("📷 拍照打卡","看佈告欄")){if(it==0)photoCount++ else open("board")}
        ChoiceStatus("打卡照片先貼這場活動，活動結束整組貼上群組佈告欄、進記錄時間軸。")
    }
    Gap()
    SheetCard {
        ActivityHeader("主辦人操作","只有主辦人／管理者看得到",Paper.navy)
        BodyNote("活動不是一次性的：固定週期自動產生下一場，不定期按「再約一次」複製；改期與取消都要先確認、才一次通知全群。這場完成之後，這一頁會留在群組歷史與記錄裡，隔幾週、幾個月想再辦，回來按下方「已完成活動再發起一次」就好，不必當下決定。",9f,listOf("這場完成之後，這一頁會留在群組歷史與記錄裡"))
        var host by rememberSaveable {mutableIntStateOf(-1)}
        Actions(listOf("🔁 再約一次","🗓 改期","✕ 取消這一次"),neutral=true){host=it}
        Gap()
        GroupLink("🔁 已完成活動再發起一次","事後從歷史活動複製：換新日期、重新邀請，舊紀錄保留",false){open("launch")}
        Gap()
        if(host>=0) {
            a.names(listOf("againOpts","reschedOpts","cancelReasons")[host]).forEach {value->BodyNote(value)}
            Actions(listOf("確認","先不要")){if(it==0 && host==0)open("launch");host=-1}
        }
    }
}
private fun Modifier.drawLineThrough()=drawBehind {
    drawLine(Paper.muted,Offset(0f,size.height/2),Offset(size.width,size.height/2),1.dp.toPx())
}

@Composable private fun ActivityMap(a:JSONObject) {
    var share by rememberSaveable {mutableStateOf(false)}
    var nav by rememberSaveable {mutableStateOf(false)}
    val other=a.names("gpsOther")
    SheetCard {
        ActivityHeader("📍 集合點與 GPS 共享",if(share)"共享中" else "未開啟",Paper.gold)
        Gap(10f)
        Box(Modifier.fillMaxWidth().height(270.dp).border(1.dp,tint(Color(0xFF3A4A68)),Paper.round(18.dp)).clip(Paper.round(18.dp)).background(tint(Color(0xFF17243D)))) {
            val context=LocalContext.current
            val custom=V2Look.t.iconFiles["meet_map"]?.takeIf { it.name.endsWith(".svg") }          // 主題套件可換集合點地圖（只收 svg）
            val svg=remember(custom) {(custom?.inputStream() ?: context.resources.openRawResource(R.raw.v2_meet_map)).use {
                com.caverock.androidsvg.SVG.getFromInputStream(it)
            }}
            Canvas(Modifier.fillMaxSize()) {
                svg.renderToCanvas(drawContext.canvas.nativeCanvas, android.graphics.RectF(0f,0f,size.width,size.height))
            }
            listOf(Triple(other[0],other[1],other[2]),Triple("旗","集合點",a.str("meet").substringBefore("（")),
                Triple("","你 · Dylan",if(share)a.str("gpsEta") else "開啟共享後顯示")).forEachIndexed {i,p->
                Column(Modifier.offset(listOf(15,165,23)[i].dp,listOf(36,68,158)[i].dp)
                    .graphicsLayer {alpha=if(i==2 && !share).45f else 1f},horizontalAlignment=Alignment.CenterHorizontally) {
                    val pin=if(i==1)Paper.round(12.dp) else RoundedCornerShape(50,50,14,50)
                    Box(Modifier.size(if(i==2)42.dp else 36.dp).graphicsLayer {rotationZ=if(i==1)0f else 45f}
                        .background(listOf(Paper.red,Paper.green,Color.Transparent)[i],pin)
                        .border(2.5.dp,Paper.card,pin),contentAlignment=Alignment.Center) {
                        if(i==2) Box(Modifier.size(36.dp).drawWithContent {
                            val paint=Paint().apply {
                                colorFilter=ColorFilter.colorMatrix(ColorMatrix().apply {setToSaturation(if(share)1f else .15f)})
                            }
                            drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero,size),paint)
                            drawContent()
                            drawContext.canvas.restore()
                        }.background(Paper.gold,CircleShape),contentAlignment=Alignment.Center) {Bird(R.raw.v2_magpie,27f)}
                        else Label(p.first,14.4f,Paper.card,900,modifier=Modifier.graphicsLayer {rotationZ=if(i==1)0f else -45f})
                    }
                    Gap(4f)
                    Column(Modifier.background(tint(Color(0xCC141C2D)),Paper.round(8.dp)).padding(horizontal=8.dp,vertical=2.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        Label(p.second,12f,Paper.card,900,16f);Label(p.third,11.7f,Paper.cream,900,16f)
                    }
                }
            }
            Box(Modifier.padding(12.dp).background(tint(Color(0xCC090F1A)),CircleShape).padding(horizontal=12.dp,vertical=8.dp)) {
                Label(if(share)"共享中" else "○ 尚未共享你的位置",13.44f,tint(Color(0xFFF0B4B8)))
            }
        }
        BodyNote("集合點：".tr+a.str("meet")+" · "+a.str("meetNote")+"\n"+a.str("gpsNote"),10f,listOf("集合點："))
        Actions(listOf(if(share)"停止共享" else "▶ 開始 GPS 共享","🧭 導航到集合點")){if(it==0)share=!share else nav=!nav}
        ChoiceStatus(if(nav)a.str("meet") else "共享只給這場活動的參加者，時限到自動停；上車自動切車機大螢幕地圖。")
    }
}
