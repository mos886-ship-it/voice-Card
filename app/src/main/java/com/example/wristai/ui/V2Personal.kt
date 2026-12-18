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
import com.example.wristai.ai.LocalHost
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
            Note("台語、客語、廣東話連網時回大D 主機翻譯；不在手機上列離線包、也不顯示大小。")
            Act("翻譯設定") {go("translatesettings")}
        }
        "assistants" -> {
            // 原稿 aiassist（2026-12-18 文案）：五位助理各自開關與五組設定；本機 v2-assistants
            val prefs = ctx.getSharedPreferences("v2-assistants", 0)
            val anames = listOf("個人大D", "群組秘書", "佈告編輯", "飲食助理", "翻譯助理")
            val adesc = listOf("只看你的記錄：行程、待辦、每日摘要、生活建議",
                "每個群組一位：整理活動、出席、投票，私下提醒未回覆者",
                "幫大家貼公告：整理貼文、置頂重要、投票結果與週報上佈告欄",
                "拍照／語音記餐、熱量營養、目標提醒、就醫週報",
                "即時翻譯聊天與通話，依常用語言對與已下載語言包工作")
            val ascope = listOf(listOf("僅我的記錄", "我的記錄＋家人授權"), listOf("僅該群組", "我加入的群組"),
                listOf("僅該群組佈告", "我加入的群組"), listOf("僅我的飲食", "飲食＋健康記錄"), listOf("僅本次對話", "對話＋常用詞彙"))
            var version by remember { mutableIntStateOf(0) }
            val v = version
            anames.forEachIndexed { i, name ->
                val on = prefs.getBoolean("on:$i", false)
                val level = prefs.getInt("level:$i", 1).coerceIn(0, 2)
                val remind = prefs.getInt("remind:$i", 0).coerceIn(0, 2)
                val confirm = prefs.getInt("confirm:$i", 0).coerceIn(0, 1)
                val voice = prefs.getInt("voice:$i", 0).coerceIn(0, 2)
                val scope = prefs.getInt("scope:$i", 0).coerceIn(0, 1)
                Panel {
                    Toggle(name, on) { prefs.edit().putBoolean("on:$i", !on).apply(); version++ }
                    Note(adesc[i])
                    if (on) {
                        Note("主動程度")
                        Choices(listOf("安靜", "適中", "主動"), level) { prefs.edit().putInt("level:$i", it).apply(); version++ }
                        Note("提醒方式")
                        Choices(listOf("只進建議欄", "重要即時", "每日摘要"), remind) { prefs.edit().putInt("remind:$i", it).apply(); version++ }
                        Note("確認規則")
                        Choices(listOf("每次都問我", "重要才問我"), confirm) { prefs.edit().putInt("confirm:$i", it).apply(); version++ }
                        Note("聲音／語氣")
                        Choices(listOf("溫暖親切", "簡潔俐落", "活潑俏皮"), voice) { prefs.edit().putInt("voice:$i", it).apply(); version++ }
                        Note("資料範圍")
                        Choices(ascope[i], scope) { prefs.edit().putInt("scope:$i", it).apply(); version++ }
                    }
                }
            }
            Panel {
                Note("不管怎麼調，這三件事永遠先問你")
                Note("對外發送：送 LINE、傳給群外的人——對外送出前一定讓你看過。")
                Note("提醒全群：@所有人、投票結果通知——全群通知要管理者確認。")
                Note("公開健康：熱量、血壓、就醫週報——飲食助理的資料預設私人，公開到哪個群組逐項授權。")
            }
            Panel {
                val quiet = prefs.getBoolean("quietNight", true)
                Toggle("夜間靜音 22:00–08:00", quiet) { prefs.edit().putBoolean("quietNight", !quiet).apply(); version++ }
                Note("非緊急建議延到早上合併摘要，五位助理一起遵守")
            }
            Panel {
                // 2026-12-18 文案：AI 模型順序
                Note("AI 模型順序")
                Note("大D 內建 → Gemini → Groq → OpenRouter／Qwen；前一個失敗自動切下一個，不跳通知。")
                Note("1 · 大D 內建（你的主機）：" + (if (LocalHost.active(ctx)) "已連線" else "未連線"))
                Note("2 · Gemini：" + (if (Settings.geminiKey(ctx).isNotBlank()) "已設定金鑰" else "尚未設定金鑰"))
                Note("3 · Groq：尚未接上")
                Note("4 · OpenRouter／Qwen：尚未接上")
                Note("⚠️ 免費層警告：免費模型有次數與速率上限，會比較慢或中途失敗；失敗時自動切下一個。")
                val consent = prefs.getBoolean("ownApiConsent", false)
                Toggle("我同意使用自備 API 金鑰", consent) { prefs.edit().putBoolean("ownApiConsent", !consent).apply(); version++ }
                Note("只有國語／台語選項回大D 內建；每筆記錄都會標出它用了哪個模型。")
            }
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
            Act("使用舊版首頁") { V2Home.set(ctx,false); V2Home.state=false }                 // 規則4：既有入口不自行刪除，等 Dylan 決定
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
