package com.example.wristai.ui

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.*
import com.example.wristai.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable internal fun V2Food(state:V2Workspace,actor:Int,day:Long,select:(Long)->Unit,meetings:List<Meeting>,
                               save:V2Save,legacy:(String,Int)->Unit,go:(String)->Unit={}) {
    var name by rememberSaveable(day) {mutableStateOf("")}
    var kcal by rememberSaveable(day) {mutableStateOf("")}
    var range by rememberSaveable {mutableIntStateOf(0)}
    val date=LocalDate.ofEpochDay(day)
    val first=when(range) {1 -> date.minusDays(date.dayOfWeek.value-1L);2 -> date.withDayOfMonth(1);else ->date}
    val count=when(range) {1->7;2->date.lengthOfMonth();else->1}
    val days=first.toEpochDay() until first.toEpochDay()+count
    val live=LocalV2Live.current
    val entries=if(live) emptyList() else state.meals.filter {it.owner==actor && it.day in days}   // 正式版：只算手機上真的飲食記錄
    val records=meetings.filter { FoodLog.isFood(it.id) &&
        Instant.ofEpochMilli(it.createdAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() in days }
    Head("飲食".tr)
    Panel {
        Days(day,select)
        Choices(listOf("日","週","月"),range) {range=it}
        Head((entries.sumOf {it.kcal}+records.sumOf {it.nutrition?.kcal ?: 0}).toString()+" kcal")
        if(count>1) Choices(days.map {LocalDate.ofEpochDay(it).dayOfMonth.toString()},(day-days.first).toInt()) {
            select(days.first+it);range=0
        }
        entries.sortedBy {it.day}.forEach {Note(LocalDate.ofEpochDay(it.day).toString()+" · "+it.title+"  "+it.kcal+" kcal")}
        records.forEach {m -> Act((m.title ?: m.id)+" · "+(m.nutrition?.kcal ?: "—")+" kcal") {legacy("detail:"+m.id,0)} }
    }
    if(live) Panel {
        Act("飲食記錄",true) {go("foodlog")}
        Act("拍照記一餐") {go("photo")}
        Act("分析") {go("foodanalysis")}
    } else Panel {
        Input("餐點名稱",name) {name=it}
        Input("熱量",kcal) {kcal=it.filter(Char::isDigit).take(5)}
        if(name.isNotBlank() && kcal.isNotBlank()) Act("補記餐點",true) {
            if(save {copy(meals=meals+V2Meal(actor,day,name,kcal.toInt()))}) {name="";kcal=""}
        }
        Act("飲食記錄") {go("foodlog")}
        Act("分析") {go("foodanalysis")}
    }
}

@Composable internal fun V2Me(page:String,state:V2Workspace,actor:Int,save:V2Save,
                              go:(String)->Unit,user:()->Unit,legacy:(String,Int)->Unit,storage:String="v2-simulation-1") {
    val ctx=LocalContext.current
    val live=LocalV2Live.current
    val pages=listOf("theme","symbol","watch","car","languages","assistants")
    val names=listOf("外觀主題","我的騎乘符號","手錶版大D","車機版大D","翻譯語言包","AI 助理設定")
    if(page!="watch" && page!="car") Head(names.getOrNull(pages.indexOf(page))?.tr ?: "我的".tr)   // 手錶、車機頁自帶原稿標題列
    when(page) {
        "theme" -> V2ThemePage()
        "symbol" -> Panel {
            val symbols=listOf("◆","●","▲","★","✦","⬟")
            Head((state.symbols[actor] ?: "◆")+"   "+people[actor])
            Choices(symbols,symbols.indexOf(state.symbols[actor] ?: "◆")) { save {copy(symbols=this.symbols+(actor to symbols[it]))} }
        }
        "languages" -> {
            val src=Settings.translateSource(ctx)
            DownloadedLangsCard(src)
            OfflineModelsCard(src,Settings.translateTarget(ctx).ifBlank {"en"})
            Act("翻譯設定") {go("translatesettings")}
        }
        "assistants" -> Panel {
            Note("僅使用本機合成資料".tr)
            val allowed=state.permissions[actor].orEmpty()
            Toggle("允許佈告草稿","board" in allowed) {
                val next=if("board" in allowed) allowed-"board" else allowed+"board"
                save {copy(permissions=permissions+(actor to next),
                    proposals=proposals.filterNot {it.actor==actor && "board" !in next})}
            }
            Note("手動草稿，確認後才會發布".tr)
        }
        "watch" -> V2WatchPage()
        "car" -> V2CarPage(go)
        else -> if(live) {                                                                   // 正式版：沒有合成身分
            Panel {
                Head(ctx.getSharedPreferences("wristai_settings",0).getString("talk_name",null) ?: "我的".tr)
                Note("V2 內測版：騎乘符號、AI 助理（群組草稿）待補".tr)
            }
            MyDevices(go)
            Panel { listOf(0,4).forEach { i -> Act(names[i]) {go(pages[i])} } }
            Act("設定") {legacy(Tab.SETTINGS.route,0)}
            Act("使用舊版首頁") { V2Home.set(ctx,false); V2Home.state=false }
        } else {
            Panel {
                Head(people[actor])
                Act("切換模擬身分") {go("account")}
                Act("使用者",true,user)
            }
            MyDevices(go)                                                                      // 個人卡正下方：手錶、車機
            Panel { pages.forEachIndexed { i,p -> if(p !in listOf("watch","car")) Act(names[i]) {go(p)} } }   // 手錶、車機在「我的裝置」卡
            Act("設定") {legacy(Tab.SETTINGS.route,0)}
        }
    }
}
