package com.example.wristai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
        "symbol" -> {
            // 原稿：十圖八色、本人預覽、同隊辨識、跨端保存（先存本機；帳號同步待伺服器）
            val prefs = ctx.getSharedPreferences("v2-symbols", 0)
            val glyphs = listOf("◆", "●", "▲", "★", "✦", "⬟", "⬢", "♦", "✚", "♥")
            val colors = listOf(tint(Color(0xFF1F3A5F)), tint(Color(0xFFC9A44E)), tint(Color(0xFF8FB8A2)),
                tint(Color(0xFFC62F3B)), tint(Color(0xFF7FAEC2)), tint(Color(0xFF7A5A06)),
                tint(Color(0xFF6B4E08)), tint(Color(0xFF5A5A5A)))
            var version by remember { mutableIntStateOf(0) }
            var glyph by remember(version) { mutableStateOf(prefs.getString("glyph", glyphs[0]) ?: glyphs[0]) }
            var cidx by remember(version) { mutableIntStateOf(prefs.getInt("color", 0).coerceIn(0, colors.lastIndex)) }
            val v0 = version
            Panel {
                Head("我的騎乘符號".tr)
                Note("十圖八色，自己挑；同隊的人就是靠這組符號認出你。".tr)
                Box(Modifier.size(72.dp).background(colors[cidx], CircleShape), contentAlignment = Alignment.Center) {
                    Label(glyph, 30f, Paper.card, 900, literal = true)
                }
                Note("本人預覽".tr)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    glyphs.forEach { g ->
                        Box(Modifier.size(40.dp).background(if (g == glyph) Paper.sel else Paper.card, Paper.round(10.dp))
                            .border(1.14.dp, Paper.darkLine, Paper.round(10.dp))
                            .touch("sym:$g") { prefs.edit().putString("glyph", g).apply(); version++ },
                            contentAlignment = Alignment.Center) { Label(g, 18f, if (g == glyph) Paper.onSel else Paper.navy, 900, literal = true) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    colors.forEachIndexed { i, c ->
                        Box(Modifier.size(30.dp).background(c, CircleShape)
                            .border(if (i == cidx) 2.dp else 1.dp, if (i == cidx) Paper.navy else Paper.darkLine, CircleShape)
                            .touch("symc:$i") { prefs.edit().putInt("color", i).apply(); version++ })
                    }
                }
                Note("同隊辨識：隊伍頁看到的是這組符號＋顏色；跨端保存先存本機（帳號同步待伺服器）".tr)
            }
        }
        "languages" -> {
            val src=Settings.translateSource(ctx)
            DownloadedLangsCard(src)
            OfflineModelsCard(src,Settings.translateTarget(ctx).ifBlank {"en"})
            Act("翻譯設定") {go("translatesettings")}
        }
        "assistants" -> {
            // 五助理（27）：各自開關、主動程度、授權與撤回；存在本機（v2-assistants）
            val prefs = ctx.getSharedPreferences("v2-assistants", 0)
            val anames = listOf("個人大D", "群組秘書", "佈告編輯", "飲食助理", "翻譯助理")
            val adesc = listOf("語音轉待辦、行程、健康記錄、每日摘要", "出席統計、未回覆整理、活動提醒",
                "照片與文字整理、公告草稿", "營養趨勢、晚餐建議、就醫週報", "辨語、常用詞彙、通話字幕與翻譯")
            var version by remember { mutableIntStateOf(0) }
            val v = version
            anames.forEachIndexed { i, name ->
                val on = prefs.getBoolean("on:$i", false)
                val level = prefs.getInt("level:$i", 1).coerceIn(0, 2)
                val scope = prefs.getBoolean("scope:$i", false)
                Panel {
                    Toggle(name, on) {
                        prefs.edit().putBoolean("on:$i", !on).apply()
                        if (on) prefs.edit().putBoolean("scope:$i", false).apply()
                        version++
                    }
                    Note(adesc[i].tr)
                    if (on) {
                        Note("主動程度".tr)
                        Choices(listOf("保守", "平衡", "主動"), level) { prefs.edit().putInt("level:$i", it).apply(); version++ }
                        Toggle("授權讀取我的相關記錄", scope) { prefs.edit().putBoolean("scope:$i", !scope).apply(); version++ }
                        if (scope) Act("撤回授權") { prefs.edit().putBoolean("scope:$i", false).apply(); version++ }
                    }
                }
            }
            Note("每個助理獨立開關；健康、藥袋、家庭位置與照片逐次確認。".tr)
        }
        "watch" -> V2WatchPage()
        "car" -> V2CarPage(go)
        else -> if(live) {                                                                   // 正式版：沒有合成身分
            Panel {
                Head(ctx.getSharedPreferences("wristai_settings",0).getString("talk_name",null) ?: "我的".tr)
            }
            MyDevices(go)
            Panel { listOf(0,1,4,5).forEach { i -> Act(names[i]) {go(pages[i])} } }          // 外觀主題、騎乘符號、翻譯語言包、AI 助理設定
            Act("設定") {legacy(Tab.SETTINGS.route,0)}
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
