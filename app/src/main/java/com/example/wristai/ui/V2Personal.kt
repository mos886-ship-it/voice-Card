package com.example.wristai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
    Act("拍照美食",true) { go("photo") }        // 2026-12-18：飲食頁最上面的大按鈕——拍照辨識熱量 → 存回飲食並打卡 → 可回飲食頁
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
        Act("飲食記錄") {go("foodlog")}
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
    val pages=listOf("profile","theme","stickers","symbol","watch","car","languages","assistants","models","aistate","sensors","plan",
        "notifications","privacy","accountdata","elder","uilang","support","tips")
    val names=listOf("個人資料","外觀主題","我的貼圖","我的騎乘符號","手錶版大D","車機版大D","翻譯語言包","AI 助理設定","模型選擇","AI 狀態",
        "騎乘感測器","家庭方案","通知","隱私與分享範圍","備份／匯出／刪除帳號","長輩大字模式","介面語言","客服真人協助","重新顯示新手說明")
    if(page!="me" && page!="watch" && page!="car" && page!="stickers") Head(names.getOrNull(pages.indexOf(page))?.tr ?: "我的".tr)   // 2026-12-20 Dylan：我的主頁第一行「我的」拿掉   // 手錶、車機、我的貼圖頁自帶標題列
    when(page) {
        "profile" -> V2ProfileEdit { go("me") }
        "stickers" -> V2StickerStudio { go("me") }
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
            // 重出：其他語言可下載離線包（實際大小）；台語／客語／廣東話只列連網翻譯、不列離線包與大小
            val src=Settings.translateSource(ctx)
            Note("台語／客語／廣東話：連網翻譯（回大D），不列離線包、不列大小。")
            DownloadedLangsCard(src)
            OfflineModelsCard(src,Settings.translateTarget(ctx).ifBlank {"en"})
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
            Note("五位助理背後是同一引擎不同設定；關掉一位不是省一份費用。")
            Note("健康數值（血壓等）只在手機解析，不外送免費層。")
        }
        "models" -> {
            val prefs = ctx.getSharedPreferences("v2-assistants", 0)
            Note("順序固定：大D 內建（預設）→ Gemini（推薦，文字／照片／語音較全能）→ Groq（不訓練）→ OpenRouter／Qwen（進階）。")
            Note("1 · 大D 內建（預設）：" + (if (LocalHost.active(ctx)) "已連線" else "未連線"))
            Note("2 · Gemini（推薦）：" + (if (Settings.geminiKey(ctx).isNotBlank()) "已設定金鑰" else "尚未設定金鑰"))
            Note("3 · Groq（不訓練）：尚未接上")
            Note("4 · OpenRouter／Qwen（進階）：尚未接上")
            Note("⚠️ 免費層資料警告（Gemini 與其他家同等醒目）：免費額度內容可能被用於改進產品。")
            Toggle("我同意使用自備 API 金鑰（一次同意整條備援鏈）", prefs.getBoolean("ownApiConsent", false)) {
                prefs.edit().putBoolean("ownApiConsent", !prefs.getBoolean("ownApiConsent", false)).apply()
            }
            Note("自備 API：費用自付、資料送該廠商、免費額度可能被訓練；本人同意才啟用。")
            Note("手機自帶優先、免費次之、大D 最後；額度用完或失敗自動切下一順位，不跳通知。")
            Note("只有選台語／客語／國台混說才回大D，純國語不回。")
            Note("個人 key 不處理群組整段內容（其他成員沒同意）；群組秘書每人手機萃取自己訊息欄位同步，全群同意預設關。")
            Note("每筆辨識記錄所用模型，可查。")
        }
        "aistate" -> {
            Note("檢查程序產出的能力表一覽；問題只在這裡看，平常使用不跳錯誤彈窗。")
            Note("· 手機端側：本機處理")
            Note("· 大D 內建（你的主機）：" + (if (LocalHost.active(ctx)) "已連線" else "未連線"))
            Note("· Gemini 免費 key：" + (if (Settings.geminiKey(ctx).isNotBlank()) "已設定金鑰" else "尚未設定金鑰"))
            Note("· Groq：未設定")
            Note("· OpenRouter／Qwen：未設定")
            Note("· 大D 國台客語引擎：" + (if (LocalHost.active(ctx)) "可用" else "主機未連線"))
            Note("· 翻譯語種可用層：離線包看「翻譯語言包」；台／客／廣東話連網回大D")
            Note("全鏈失敗顯示「整理中」，進保底佇列。")
        }
        "sensors" -> {
            Note("只寫 Bluetooth 配對：踏頻／心率／功率／速度標準藍牙協定，配對一次記住、自動連。")
            Note("提示：多數感測器同時只能連少數接收端，已連碼錶時手機可能連不上。")
            Note("手錶心率：需開運動模式才有即時心率，不當心率帶承諾。")
            Note("數據來源分機型：速度／里程＝手機 GPS＋輪速校正；累計爬升＝GPS＋氣壓計校正（無氣壓計顯示 GPS 高度估算）；坡度＝計算值；功率沒功率計＝估算並標「估算」；沒連顯示「--」。")
            Note("支援品牌寫常見範例，未實測不寫「已驗證」。")
            Note("騎完摘要貼佈告欄前先確認，不全自動對外發送。")
        }
        "plan" -> Note("家庭方案：價格未定案前不顯示金額；家人數以實際成員為準。")
        "notifications" -> {
            Note("重要即時 · 一般摘要。需使用者授權；拒絕時引導去系統設定（App 不能自己開）。")
            Act("打開系統通知設定") {
                runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
        "privacy" -> Note("隱私與分享範圍：逐項授權、隨時可關；與同意紀錄、群組全群同意預設關一致。")
        "accountdata" -> {
            Note("備份／匯出／刪除帳號。")
            Act("備份與還原") { legacy("files", 2) }
            Note("刪除帳號：設定 → 帳號與裝置。")
        }
        "elder" -> Note("長輩大字模式：優先跟隨系統字體設定，再加 App 內放大選項。")
        "uilang" -> {
            Note("介面語言：繁體中文（台灣）、English、한국어、日本語、Tiếng Việt。")
            Act("打開語言設定") { legacy(Tab.SETTINGS.route, 0) }
        }
        "support" -> Note("客服真人協助：服務時間定案後填（不先編）。")
        "tips" -> {
            var done by remember { mutableStateOf(false) }
            Panel {
                Note("重新顯示新手說明：把「飲食」與「記錄」的新手提示卡重設，下次進頁會再顯示前 3 次（錄音頁的提示開關也一起重設）。".tr)
                Act(if (done) "✓ 已重新開啟".tr else "重新顯示新手說明".tr, true) {
                    ctx.getSharedPreferences("v2-food", 0).edit().putInt("tip", 0).apply()
                    ctx.getSharedPreferences("v2-records", 0).edit().putInt("tip", 0).apply()
                    ctx.getSharedPreferences("v2-record", 0).edit().putBoolean("hint", true).apply()
                    done = true
                }
                if (done) Note("下次進飲食頁會再看到新手提示卡（第 1／3 次）。".tr)
            }
        }
        "watch" -> V2WatchPage()
        "car" -> V2CarPage(go)
        else -> {
            // 2026-12-18 重出：我的頁（分組；每列左圖示＋標題＋右側狀態值＋›＋小字，狀態讀真實裝置）
            val watch = rememberWatchStatus()
            val name = if (live) ctx.getSharedPreferences("wristai_settings",0).getString("talk_name",null) ?: "我的".tr else people[actor]
            val have by TranslateModels.downloaded.collectAsState()
            val packs = have?.size ?: 0
            Panel {
                Head(name)
                Note("家人與生活的 AI 助手")
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Label("家庭方案", 14.4f, Paper.navy, 800, modifier = Modifier.weight(1f))
                    PaperPill("管理", small = true) { go("plan") }
                }
                // 個人資料（S1 A2）：改自己的名字／狀態消息／所在地／工作／語言——好友看得到
                MyRow("🙂", "個人資料", null, "名字、狀態消息、所在地、工作、也會說的語言") { go("profile") }
            }
            FavManageCard()
            if (!live) Panel {
                Act("切換模擬身分") {go("account")}
                Act("使用者",true,user)
            }
            GroupLabel("我的裝置")
            Panel {
                MyRow("⌚", "手錶版大D", if (watch.paired) "已連接" else "未連接", "重要提醒、平安回報、語音記錄") { go("watch") }
                MyRow("🚗", "車機版大D", null, "連上車機後自動出現・行駛中用語音，不看長文") { go("car") }
                MyRow("🚴", "騎乘感測器", null, "Bluetooth 配對踏頻／心率／功率") { go("sensors") }
            }
            GroupLabel("翻譯")
            Panel {
                MyRow("🌐", "翻譯語言包", "已下載 $packs 包", "台語客語廣東話連網翻譯；其他語言可下載離線包") { go("languages") }
                MyRow("🗣", "翻譯設定", null, "我的語言、朗讀、字幕、通話翻譯") { go("translatesettings") }
            }
            GroupLabel("AI 助理")
            Panel {
                MyRow("🤖", "模型選擇", "大D 內建（預設）", "大D 內建 → Gemini → Groq → OpenRouter／Qwen") { go("models") }
                MyRow("✨", "AI 助理設定", null, "主動程度、提醒方式、確認規則") { go("assistants") }
                MyRow("●", "AI 狀態", null, "各引擎可用情形一覽") { go("aistate") }
            }
            GroupLabel("外觀與個人")
            Panel {
                MyRow("🧸", "我的貼圖", null, "自己做貼圖、匯入與管理") { go("stickers") }
                MyRow("🎨", "外觀主題", null, "藍鵲紙本・可匯入主題套件") { go("theme") }
                MyRow("🏁", "騎乘代表符號", null, "位置條與排行上顯示的圖案") { go("symbol") }
                MyRow("👨‍👩‍👧", "家人與好友", null, "管理聯絡人與邀請") { legacy(Tab.TALK.route, 0) }
            }
            GroupLabel("一般設定")
            Panel {
                MyRow("🔔", "通知", "重要即時 · 一般摘要") { go("notifications") }
                MyRow("🎵", "鈴聲與提醒音", com.example.wristai.Sounds.callName(), "來電、訊息、提醒各有聲音；家人與群組可專屬，聽聲就知道誰找你") { go("ringtone") }
                MyRow("🚫", "解除・封鎖・退群刪群", null, "解除好友與封鎖名單、退出好友群／活動團、群主解散全群，都先確認再動手") { go("manage") }
                MyRow("🔒", "隱私與分享範圍", null, "逐項授權，隨時可關") { go("privacy") }
                MyRow("💾", "備份／匯出／刪除帳號") { go("accountdata") }
                MyRow("🔠", "長輩大字模式") { go("elder") }
                MyRow("🌏", "介面語言") { go("uilang") }
                MyRow("💬", "客服真人協助") { go("support") }
                MyRow("📖", "重新顯示新手說明") { go("tips") }
            }
        }
    }
}

/** 分組標題：卡片外上方小字（重出規格：不做大色塊）。 */
@Composable private fun GroupLabel(label: String) {
    Label(label, 13.6f, Paper.second, 900, modifier = Modifier.padding(top = 4.dp))
}

/** 我的頁一列：左圖示、標題、右側狀態值＋「›」、標題下小字敘述。 */
@Composable private fun MyRow(icon: String, title: String, value: String? = null, sub: String? = null, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().testTag("my:$title").clip(Paper.round(12.dp)).clickable(onClick = click).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Label(icon, 17f, Paper.navy, 700, 24f, literal = true)
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 6.dp)) {
            Label(title, 15.2f, Paper.navy, 800, 22f)
            if (!sub.isNullOrBlank()) Label(sub, 12.8f, Paper.muted, 500, 18f)
        }
        if (!value.isNullOrBlank()) Label(value, 12.8f, Paper.muted, 700, 18f)
        Label("›", 16f, Paper.muted, 400, 20f, literal = true)
    }
}
