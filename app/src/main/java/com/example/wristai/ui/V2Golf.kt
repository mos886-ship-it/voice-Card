package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.GolfSimulation
import kotlinx.coroutines.delay
import kotlin.math.*
import com.example.voiceai.talkcore.GolfSimulation.Companion.format

internal val grass get()=tintNight(Color(0xFF0D1F14))
internal val turf get()=tintNight(Color(0xFF24513A))
internal val leaf get()=tintNight(Color(0xFF8FB79E))
internal val deepGrass get()=tintNight(Color(0xFF14301F))
internal fun holeName(n:Int)="第 %d 洞".tr.format(n)

private fun GolfSimulation.lastHole():String {
    val n=scores.last()
    val diff=n-coursePars[scores.lastIndex]
    val label=when {diff<=-2->"老鷹！";diff==-1->"博蒂！";diff==0->"標準桿";diff==1->"柏忌";diff==2->"雙柏忌";else->format(diff)}
    return if(finished)"🏁 第 18 洞 %d 桿（%s），18 洞完成！總桿 %s、淨桿 %s，記分卡已送組長小芬互核，戰績貼上球隊佈告欄。".tr.format(n,label.tr,format(relative),format(net))
        else "✓ 第 %d 洞 %d 桿（%s）已記錄，小組與總排行即時更新；下一洞第 %d 洞 Par %d。".tr.format(scores.size,n,label.tr,hole,par)
}

@Composable internal fun GolfBody(group:Boolean,switch:(Boolean)->Unit,still:Boolean,open:(String)->Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var d by remember {
        val rows = com.example.voiceai.talkcore.CourseRow.parse(
            context.getSharedPreferences("v2-daily", 0).getString("course", "").orEmpty())
        mutableStateOf(rows.fold(GolfSimulation()) { game, row -> row.applyTo(game) })
    }
    var elapsed by remember {mutableIntStateOf(5904)}
    var dist by remember(d.hole){mutableIntStateOf(d.distance)}
    var status by remember {mutableStateOf("你在 B 組，前面 7 洞 +4；這一洞 Par 4，記完自動跳下一洞，不用翻紙卡。")}
    var solo by remember {mutableStateOf("淨桿暫居全體第 7，B 組團體賽第 2；後九洞守住柏忌以內就有機會上頒獎台。")}
    var team by remember {mutableStateOf("A 組領先團體賽，B 組差 4 桿；全體預計 11:30 前打完，12:00 會館餐敘頒獎。")}
    LaunchedEffect(still,d.hole,d.finished){
        while(!still){
            delay(1000);elapsed++
            if(!d.finished && elapsed%4==0)dist=(dist+kotlin.random.Random.nextInt(-3,4)).coerceIn(40,d.yards)
        }
    }
    val scroll=key(group){rememberScrollState()}
    Column(Modifier.fillMaxSize().background(tintNight(Color(0xFF07130C))).testTag(if(group)"golfgroupBody" else "golfBody")
        .verticalScroll(scroll).background(Brush.verticalGradient(listOf(tintNight(Color(0xFF0B1D12)),tintNight(Color(0xFF07130C)),tintNight(Color(0xFF0A1A10)))))
        .drawBehind {
            drawRect(Brush.radialGradient(listOf(tintNight(Color(0xFF1E4A2E)),Color.Transparent),
                center=Offset(size.width/2,-size.height*.1f),radius=size.height*.36f))
        }
        .padding(horizontal=16.dp).padding(top=16.dp,bottom=22.dp)){
        NightHead("⛳ 高爾夫記分卡",if(d.finished)"已完成" else holeName(d.hole),true,compact=true){open("back")}
        // Dylan 2026-12-20：深度卡第二列（各種卡星星列）不要顯示了
        H(13f)
        if(group){
            GolfTeam(d,elapsed){d=d.copy(selected=it)}
            NightActions(listOf("🔔 私下提醒慢組","📣 語音廣播","🧾 費用分攤"),listOf("只找組長","全體 16 人","果嶺費＋餐敘"),team,true){
                team=when(it){
                    0->"✓ 已私下提醒 D 組組長大維加快節奏（落後 14 分鐘），並建議第 7 洞讓後組先開球；其他 15 人完全不收到，大群組不點名。"
                    1->"📣 已語音廣播全體 16 人：「12:00 會館餐敘頒獎，打完先到會館淋浴更衣，記分卡交組長互核。」"
                    else->"🧾 每人 NT$3,200（果嶺費＋球車 NT$2,600＋餐敘 NT$600），11／16 人已繳；一桿進洞池 NT$16,000 另計，沒進洞滾入下個月。未繳的大D 私下提醒。"
                }
            }
        }else{
            HoleCard(d,dist,status,{d=it}){
                if(d.finished)status="✓ 戰績已貼上同學高爾夫球隊佈告欄；12:00 會館餐敘頒獎，差點今晚更新。"
                else{
                    d=d.record()
                    status=d.lastHole()
                    if(d.finished)solo="本場完成：淨桿 %s，等其他小組打完一起頒獎；大D 已把記分卡與照片整理進記錄。".tr.format(format(d.net))
                }
            }
            GolfSolo(d)
            NightActions(listOf("🎙 語音記桿","👥 看小組排行","⏹ 結束本場"),listOf("說「這洞 5 桿 2 推」","切到群組數據","產生戰績摘要"),solo,true,true){
                when(it){
                    0->solo=if(d.finished)"🎙 大D 聽到了：「今天打完了，餐敘見。」已播給 B 組同組球友。"
                        else "🎙 大D 聽到了：「第 %d 洞 %d 桿 %d 推。」已先填好，按「記錄這一洞」確認就好，不用脫手套打字。".tr.format(d.hole,d.strokes,d.putts)
                    1->switch(true)
                    else->solo=if(d.finished)"✓ 戰績摘要已產生：總桿 %s、淨桿 %s、推桿 %d，已貼上球隊佈告欄並同步進記錄。".tr.format(format(d.relative),format(d.net),d.puttsTotal)
                        else "還剩 %d 洞沒打完；中途結束會標記未完賽、團體賽改取同組其他 3 人，要結束先跟組長小芬說一聲。".tr.format(18-d.scores.size)
                }
            }
        }
    }
}

@Composable private fun HoleCard(d:GolfSimulation,dist:Int,status:String,update:(GolfSimulation)->Unit,record:()->Unit){
    // Paint the card edge behind the wide controls so it never crosses the plus button.
    Column(Modifier.fillMaxWidth().heightIn(min=440.dp)
        .background(tintNight(Color(0xFF24365A)),Paper.round(18.dp)).padding(1.14.dp)
        .background(night,Paper.round(17.dp)).padding(horizontal=14.86.dp).padding(top=14.86.dp)){
        Row(Modifier.heightIn(min=36.dp),verticalAlignment=Alignment.Bottom){
            Ink(if(d.finished)"18 洞完成" else holeName(d.hole),32f,weight=900,line=36f,mod=Modifier.offset(y=(-6).dp))
            W(10f)
            Ink(if(d.finished)"記分卡已送出 · 組長互核中" else "Par %d · %d 碼 · 差點指數 %d".tr.format(d.par,d.yards,d.index),13.6f,leaf,900,23f,Modifier.offset(y=(-10).dp))
        }
        Ink(if(d.finished)"—" else "%d 碼".tr.format(dist),24f,mint,900,30f,Modifier.align(Alignment.End).offset(y=(-8).dp))
        Ink("距果嶺中心 · GPS",11.52f,leaf,900,23f,Modifier.align(Alignment.End).offset(y=(-8).dp))
        H(3f)
        BoxWithConstraints(Modifier.fillMaxWidth()){
            // The supplied stepper grid uses 170dp columns at the 376dp viewport.
            val width=minOf(350.dp,maxWidth+38.dp)
            Row(Modifier.wrapContentWidth(Alignment.Start,unbounded=true).width(width),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                listOf("這一洞桿數","推桿數").forEachIndexed{i,title->
                    val shape=Paper.round(15.dp)
                    Column(Modifier.weight(1f).heightIn(min=97.dp).background(grass,shape).border(1.14.dp,turf,shape).padding(horizontal=9.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                        Ink(title,13f,leaf,900,22f)
                        H(4f)
                        Row(Modifier.offset(y=2.dp),verticalAlignment=Alignment.CenterVertically){
                            @Composable fun Step(sign:String,n:Int){
                                Box(Modifier.size(44.dp).background(deepGrass,CircleShape).border(1.dp,tintNight(Color(0xFF2E6B4A)),CircleShape)
                                    .touch(title+sign){update(d.change(i==0,n))},contentAlignment=Alignment.Center){Ink(sign,21.6f,weight=900)}
                            }
                            Step("−",-1)
                            Ink((if(i==0)d.strokes else d.putts).toString(),36f,weight=900,line=46f,mod=Modifier.weight(1f),center=true)
                            Step("＋",1)
                        }
                    }
                }
            }
        }
        H(10f)
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
            listOf("開球上球道","標準桿上果嶺").forEachIndexed{i,label->
                val on=if(i==0)d.fairway else d.gir
                val shape=Paper.round(13.dp)
                Column(Modifier.weight(1f).heightIn(min=59.dp).background(if(on)tintNight(Color(0xFF1E5B3A)) else grass,shape)
                    .border(1.dp,if(on)mint else tintNight(Color(0xFF2E6B4A)),shape).touch(label){
                        if(!d.finished)update(if(i==0)d.copy(fairway=!on) else d.copy(gir=!on))
                    },verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
                    Ink(label,15f,if(on)snow else leaf,900)
                    Ink(if(i==0)"Fairway Hit" else "GIR",11.52f,if(on)snow else leaf.copy(.85f))
                }
            }
        }
        H(11.5f)
        val label=if(d.finished)"✓ 本場已記錄完成" else "✓ 記錄這一洞"
        Column(Modifier.fillMaxWidth().heightIn(min=68.dp).background(Brush.verticalGradient(listOf(mint,tintNight(Color(0xFF2E9E6B)))),Paper.round(16.dp))
            .touch(label,record),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
            Ink(label,17f,tintNight(Color(0xFF06281A)),900)
            Ink(if(d.finished)"戰績貼上球隊佈告欄，餐敘頒獎" else "同組組長互核，成績即時進小組與總排行",11.52f,tintNight(Color(0xFF06281A)))
        }
        H(12f);Ink(status,14.4f,tintNight(Color(0xFF9FD8B4)),800,23f,Modifier.padding(horizontal=2.dp))
    }
}
