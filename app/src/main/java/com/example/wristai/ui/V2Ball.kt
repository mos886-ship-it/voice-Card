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
import com.example.voiceai.talkcore.BallSimulation
import kotlinx.coroutines.delay
import kotlin.math.*

internal val ballColors get()=listOf(0xFF2E7D5B,0xFF17779E,0xFFB8860B,0xFF525D6E,0xFFC62F3B,0xFFC62F3B,
    0xFF5B4A8A,0xFF2A9BC4,0xFFE8A33D,0xFF7A5A06,0xFF33465F).map{tintNight(Color(it))}
internal val courtDark get()=tintNight(Color(0xFF0C1628))
internal val ballGold get()=Brush.verticalGradient(listOf(amber,tintNight(Color(0xFFE8A33D))))
internal fun ballName(id:Int)=BallSimulation.names[id].tr
internal fun gameName(n:Int)="第 %d 局".tr.format(n)

private fun BallSimulation.report():String {
    val lead=max(us,them)
    return when {
        ended -> (if(ourWins==2)if(theirWins==0)"🏆 我方直落二獲勝！".tr else "🏆 我方直落三獲勝！".tr else "對方拿下這場，".tr)+
            "局數 %d : %d，戰績已貼上佈告欄；切「群組」看排行與下一輪輪替。".tr.format(ourWins,theirWins)
        scorer==null -> "第 2 局 17:15，我方領先 2 分；再拿 4 分就直落二結束。點上面的按鈕記分，站位跟著輪轉。".tr
        lead==0 -> "第 %d 局結束 %d : %d，局數 %d : %d；換邊進行第 %d 局，%s先發球。".tr.format(
            games.size,games.last().first,games.last().second,ourWins,theirWins,game,ballName(server))
        interval -> "11 分技術暫停——喝水擦汗 60 秒，大D 計時；目前 %d : %d，%s發球。".tr.format(us,them,ballName(server))
        else -> "第 %d 局 %d : %d，%s得分；%s發球".tr.format(game,us,them,ballName(requireNotNull(scorer)),ballName(server))+
            if(lead>=20 && abs(us-them)==1)"，局點！".tr else "。"
    }
}

@Composable internal fun BallBody(group:Boolean,switch:(Boolean)->Unit,still:Boolean,open:(String)->Unit) {
    var d by remember {mutableStateOf(BallSimulation())}
    var clock by remember {mutableIntStateOf(1450)}
    var done by remember {mutableStateOf(false)}
    var closed by remember {mutableStateOf(false)}
    var solo by remember {mutableStateOf("")}
    var team by remember {mutableStateOf("3、4 號場同時進行；休息中的 3 人下一輪上場，搭檔自動重配、不重複。")}
    LaunchedEffect(still,d.ended){while(!still && !d.ended){delay(1000);clock++}}
    val scroll=key(group){rememberScrollState()}
    Column(Modifier.fillMaxSize().background(tintNight(Color(0xFF100E06))).testTag(if(group)"ballgroupBody" else "ballBody")
        .verticalScroll(scroll).background(Brush.verticalGradient(listOf(tintNight(Color(0xFF161408)),tintNight(Color(0xFF100E06)))))
        .padding(horizontal=16.dp).padding(top=16.dp,bottom=22.dp)) {
        NightHead("🏸 羽球記分板",if(d.ended)"比賽結束" else gameName(d.game),true){open("back")}
        H(8f)
        // Dylan 2026-12-20：深度卡第二列（各種卡星星列）不要顯示了
        H(13f)
        NightCard(653) {
            Ink("🏸 3 號場 · 雙打",16f,line=27f)
            H(8f)
            Ink("21 分制 · 3 局 2 勝 · 計時 ".tr+(clock/60)+":"+(clock%60).toString().padStart(2,'0'),12.8f,steel,800,19f,Modifier.align(Alignment.End))
            H(13f)
            Score(d)
            H(13f)
            Court(d)
            H(10f)
            Ink(if(d.ended)"比賽結束，戰績已貼上週三羽球團佈告欄；下一輪搭檔大D 已排好，在「群組」看輪替。"
                else "🏸 %s在%s發球，%s在斜對角接發；發球方得分換邊站位、失分換對方發球。".tr.format(
                    ballName(d.server),if(d.even)"右區".tr else "左區".tr,ballName(d.receiver)),13.12f,steel,400,21f,Modifier.padding(horizontal=2.dp))
            H(12f)
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                listOf("＋1 我方得分","＋1 對方得分").forEachIndexed {i,label->
                    val shape=Paper.round(16.dp)
                    Column(Modifier.weight(1f).heightIn(min=65.dp).then(if(i==0)Modifier.background(ballGold,shape)
                        else Modifier.background(tintNight(Color(0xFF16233C)),shape).border(1.dp,track,shape)).touch(label){
                            closed=d.ended
                            d=d.score(i==0)
                            if(d.ended && !closed)solo=if(d.ourWins==2)"🏆 贏了！今晚 %d 勝，個人得分 %d 分；下一輪搭檔大D 已排好。".tr.format(d.wins(2),d.points[2])
                                else "這場輸了，今晚 %d 勝 %d 敗；休息一輪，下一輪換搭檔再打。".tr.format(d.wins(2),d.losses(2))
                        },horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                        Ink(label,16.32f,if(i==0)tintNight(Color(0xFF261A02)) else snow,900)
                        Ink(if(i==0)"你 ＋ 小芬" else "阿凱 ＋ 美玲",11.52f,if(i==0)tintNight(Color(0xFF493311)) else ice)
                    }
                }
            }
            H(12f)
            Ink(if(closed)"這場已經結束——按「結束今晚」看戰績摘要，或在群組按下一輪輪替換搭檔再打。" else d.report(),
                14.4f,tintNight(Color(0xFF9FD8B4)),800,23f,Modifier.padding(horizontal=2.dp))
        }
        H(13f)
        if(group) {
            BallTeam(d)
            NightActions(listOf("🔄 下一輪輪替","📣 語音廣播","🧾 場地費用"),listOf("休息的人上場","全組都聽到","今晚分攤"),team,warning=false){
                team=when(it){
                    0->{
                        d=d.rotate()
                        val p=d.pool.map(::ballName)
                        "🔄 下一輪輪替完成：4 號場 %s＋%s vs %s＋%s；%s休息。3 號場比賽進行中不輪替，局結束才換搭檔。".tr.format(
                            p[0],p[1],p[2],p[3],p.drop(4).joinToString("、"))
                    }
                    1->"📣 已語音廣播全組：「21:00 場地到時，最後一局打完集合拍照。」休息的人也聽得到。"
                    else->"🧾 今晚場地＋球共 NT$1,980 ÷ 11 人，每人 NT$180；大D 只私下提醒還沒繳的人，不在群組催款點名。"
                }
            }
        } else {
            BallSolo(d,if(clock==1450)156 else 152+(sin(clock/7.0)*5).roundToInt())
            NightActions(listOf("🎙 語音回報","🔄 看輪替排行",if(done)"↺ 重新示範" else "⏹ 結束今晚"),
                listOf("說給全組聽","切到群組數據",if(done)"回到比賽中" else "產生戰績摘要"),
                solo.ifEmpty{"今晚 2 勝 1 敗，個人得分全組第 3；下一輪搭檔大D 會避開剛配過的人。"},true,true){
                when(it){
                    0->solo="🎙 大D 聽到了：「我下一輪想跟小雯配。」已記下，輪替排搭檔時會優先考慮。"
                    1->switch(true)
                    else->{
                        if(done){d=BallSimulation();clock=1450;closed=false;solo=""}
                        else solo="🏸 今晚結束：你 %d 勝 %d 敗、個人得分 %d 分、消耗 %d kcal。戰績貼上週三羽球團佈告欄，熱量同步到飲食，場地費每人 NT$180 大D 私下提醒。".tr.format(d.wins(2),d.losses(2),d.points[2],d.kcal)
                        done=!done
                    }
                }
            }
        }
    }
}

@Composable private fun Score(d:BallSimulation) {
    Row(Modifier.fillMaxWidth().heightIn(min=129.dp),verticalAlignment=Alignment.CenterVertically) {
        @Composable fun Side(ours:Boolean) {
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                Ink(if(ours)"你 ＋ 小芬" else "阿凱 ＋ 美玲",16f,line=21.5f,center=true)
                Ink(if(ours)"我方" else "對方",13f,slate,line=21.5f)
                if(d.servingLeft==ours && !d.ended) Ink("🏸 "+ballName(d.server)+"發球 · ".tr+
                    (if(d.even)"右區".tr else "左區".tr),13f,amber,900,21.5f,center=true)
            }
        }
        Side(true)
        W(8f)
        Ink(d.us.toString(),73f,weight=900,line=92f,mod=Modifier.width(86.dp).offset(y=3.dp),center=true)
        Ink(":",41f,tintNight(Color(0xFF556D95)),900,65f,Modifier.width(21.dp).offset(y=13.dp),true)
        Ink(d.them.toString(),73f,weight=900,line=92f,mod=Modifier.width(86.dp).offset(y=3.dp),center=true)
        W(8f)
        Side(false)
    }
    H(9.5f)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        repeat(3){i->
            val active=i==d.games.size && !d.ended
            val score=if(active)d.us to d.them else d.games.getOrNull(i)
            val shape=Paper.round(13.dp)
            Column(Modifier.weight(1f).heightIn(min=63.dp).background(courtDark,shape).border(1.14.dp,if(active)amber else track,shape),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                Ink(gameName(i+1)+(if(active)" · 進行中".tr else ""),11.52f,steel)
                Ink(score?.let{it.first.toString()+" : "+it.second}?:"— : —",21f,
                    if(active || score==null)snow else if(score.first>score.second)mint else coral,900,26f)
            }
        }
    }
}

@Composable private fun Court(d:BallSimulation) {
    val shape=Paper.round(8.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().height(150.dp).background(
        Brush.verticalGradient(listOf(tintNight(Color(0xFF1D593B)),tintNight(Color(0xFF16432D)))),shape).border(2.3.dp,snow.copy(.75f),shape)) {
        Canvas(Modifier.fillMaxSize()){
            for(x in listOf(.18f,.50f,.82f))drawLine(snow.copy(.68f),Offset(size.width*x,0f),Offset(size.width*x,size.height),if(x==.5f)3.dp.toPx() else 1.5.dp.toPx())
            drawLine(snow.copy(.68f),Offset(0f,size.height/2),Offset(size.width,size.height/2),1.5.dp.toPx())
        }
        (d.left+d.right).forEachIndexed {i,id->
            val server=id==d.server && !d.ended
            val y=if(i%2==0)33 else 99
            Box(Modifier.offset(x=maxWidth*(if(i<2).274f else .726f)-32.dp,y=y.dp-30.dp).width(64.dp).height(79.dp)) {
                if(server)Ink("🏸",13f,mod=Modifier.align(Alignment.TopCenter))
                Column(Modifier.align(Alignment.TopCenter).offset(y=if(server)13.dp else 5.dp),horizontalAlignment=Alignment.CenterHorizontally){
                    Box(Modifier.size(44.dp).then(if(server || id==2)Modifier.border(3.dp,amber,CircleShape) else Modifier)
                        .padding(3.dp).background(ballColors[id],CircleShape).border(2.dp,courtDark,CircleShape),contentAlignment=Alignment.Center){
                        Ink(ballName(id).takeLast(1),14f,weight=900)
                    }
                    Ink(ballName(id),11.52f)
                }
            }
        }
    }
}
