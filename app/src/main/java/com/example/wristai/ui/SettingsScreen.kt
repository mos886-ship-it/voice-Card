package com.example.wristai.ui

import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.testTag
import com.example.wristai.BuildConfig

import androidx.compose.ui.draw.clip

import androidx.compose.foundation.clickable

import androidx.compose.foundation.background

import androidx.compose.foundation.border

import androidx.compose.material.icons.filled.Warning

import androidx.activity.result.contract.ActivityResultContracts

import androidx.activity.compose.rememberLauncherForActivityResult

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.wristai.CallRecordingWatcher
import com.example.wristai.RemoteRecordActivity
import com.example.wristai.Settings
import com.example.wristai.VoiceRecorderExporter
import com.example.wristai.ui.theme.Brand
import com.example.wristai.ui.theme.AppTheme
import com.example.wristai.ui.theme.ThemeMode

@Composable
/** [onBack] = null 时是底部分页（没有返回键）。 */
fun SettingsScreen(
    navigationLeft: Boolean,
    onNavigationSide: (Boolean) -> Unit,
    onBack: (() -> Unit)? = null,
    onOpenPillar: (Tab) -> Unit = {},
) {
    if (BuildConfig.APPLICATION_ID.endsWith(".simulation")) {
        V2SettingsScreen(onBack ?: {}, onOpenPillar)
    } else LegacySettingsScreen(navigationLeft, onNavigationSide, onBack, onOpenPillar)
}

/** Reuse the existing settings and storage, showing one V2 section at a time. */
@Composable
private fun LegacySettingsScreen(
    navigationLeft: Boolean,
    onNavigationSide: (Boolean) -> Unit,
    onBack: (() -> Unit)? = null,
    onOpenPillar: (Tab) -> Unit = {},
    section: String? = null,
) {
    val context = LocalContext.current
    var showUser by remember { mutableStateOf(false) }
    if (showUser) { UserScreen { showUser = false }; return }
    var gemini by remember { mutableStateOf(Settings.geminiKey(context)) }
    var claude by remember { mutableStateOf(Settings.apiKey(context)) }
    // 「关于与授权」页（设定里的子页面）
    var showAbout by remember { mutableStateOf(false) }
    if (showAbout) { AboutScreen { showAbout = false }; return }
    // 「車用」页（设定里的子页面）
    var showCar by remember { mutableStateOf(false) }
    if (showCar) { CarSettingsScreen { showCar = false }; return }

    Column(Modifier.fillMaxSize()) {
        if (section == null && onBack != null) TopBar("設定".tr, onBack)
        else if (section == null) Text("設定".tr, style = MaterialTheme.typography.headlineSmall, color = settingsText,
            modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 8.dp))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (section == null) {
                SystemStatusCard()
                GhostButton("使用者".tr, { showUser = true }, Modifier.fillMaxWidth())
            }

            // ---------- 三大主轴各自的设定（在各分页的「設定」） ----------
            if (section == null || section == "features") SettingsGroup("功能設定".tr, initiallyOpen = true, card = true) {
                PillarLink("錄音報告".tr, "錄音語言、報告語言、通話、地點、手錶遙控、Galaxy AI".tr) { onOpenPillar(Tab.RECORDS) }
                Divider(Modifier.padding(vertical = 10.dp))
                PillarLink("飲食記錄".tr, "每日目標、健康同步".tr) { onOpenPillar(Tab.FOOD) }
                Divider(Modifier.padding(vertical = 10.dp))
                PillarLink("即時翻譯".tr, "預設語言、字幕大小、手錶字幕、本地翻譯模型".tr) { onOpenPillar(Tab.TRANSLATE) }
                Divider(Modifier.padding(vertical = 10.dp))
                PillarLink("車用".tr, "車上麥克風、報告朗讀、捷徑與例行程序".tr) { showCar = true }
            }

            // ---------- 介面：一张卡放三个各自独立的选择——排布（版面）、資訊量（商用 / 科技）、配色 ----------
            if (section == null || section == "language") SettingsGroup("介面".tr, card = true) {
                // 语言：介面（个别 App 语言）与报告（AI 写报告用的语言）分开选
                Text("介面語言".tr, style = MaterialTheme.typography.titleSmall, color = settingsText)
                Spacer(Modifier.height(8.dp))
                val uiLang = remember { com.example.wristai.AppLocale.setting(context) }
                val uiOpts = com.example.wristai.AppLocale.OPTIONS
                Segmented(uiOpts.map { it.second ?: "跟系統".tr }, uiOpts.indexOfFirst { it.first == uiLang }.coerceAtLeast(0)) { i ->
                    (context as? android.app.Activity)?.let { com.example.wristai.AppLocale.set(it, uiOpts[i].first) }
                }
                InterfaceDivider()
                Text("報告語言".tr, style = MaterialTheme.typography.titleSmall, color = settingsText)
                Spacer(Modifier.height(8.dp))
                var reportLang by remember { mutableStateOf(com.example.wristai.ReportLang.setting(context)) }
                val rOpts = listOf(com.example.wristai.ReportLang.AUTO to "跟介面".tr) + com.example.wristai.ReportLang.entries.map { it.code to it.label }
                Segmented(rOpts.map { it.second }, rOpts.indexOfFirst { it.first == reportLang }.coerceAtLeast(0)) { i ->
                    reportLang = rOpts[i].first
                    com.example.wristai.ReportLang.set(context, reportLang)
                }
                Spacer(Modifier.height(6.dp))
                Text("AI 的標題、摘要與報告用這個語言寫；逐字稿照錄音原本的語言。現在：".tr +
                    com.example.wristai.ReportLang.current(context).label + "。已經做好的報告可以在詳情頁「重新產生」。".tr,
                    style = MaterialTheme.typography.bodySmall, color = settingsMuted)

                InterfaceDivider()
                if (section == null) {
                // 排布：快錄 / 總覽（分页与主页的样子；之后会再加）
                Text("排布".tr, style = MaterialTheme.typography.titleSmall, color = settingsText)
                Spacer(Modifier.height(8.dp))
                Segmented(com.example.wristai.ui.theme.LayoutMode.entries.map { it.label },
                    com.example.wristai.ui.theme.LayoutMode.entries.indexOf(AppTheme.layout)) { i ->
                    val l = com.example.wristai.ui.theme.LayoutMode.entries[i]
                    AppTheme.layout = l
                    Settings.setLayoutMode(context, l.key)
                }
                Spacer(Modifier.height(6.dp))
                Text(AppTheme.layout.note, style = MaterialTheme.typography.bodySmall, color = settingsMuted)

                InterfaceDivider()
                Text("圓形選單位置".tr, style = MaterialTheme.typography.titleSmall, color = settingsText)
                Spacer(Modifier.height(8.dp))
                Segmented(listOf("左下".tr, "右下".tr), if (navigationLeft) 0 else 1) { i ->
                    onNavigationSide(i == 0)
                }

                // 資訊量：商用（简洁）/ 科技（细节），哪个排布都适用
                InterfaceDivider()
                Text("資訊量".tr, style = MaterialTheme.typography.titleSmall, color = settingsText)
                Spacer(Modifier.height(8.dp))
                Segmented(listOf("商用".tr, "科技".tr), if (UiMode.tech) 1 else 0) { i -> UiMode.set(context, i == 1) }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (UiMode.tech) "顯示 AI 模型、耗時、編號、引擎切換原因與主機模型選單".tr
                    else "簡潔，只顯示結果與重點".tr,
                    style = MaterialTheme.typography.bodySmall, color = settingsMuted,
                )

                // 配色：清晰 / 暖和 / 深色 / 水墨
                InterfaceDivider()
                Text("配色".tr, style = MaterialTheme.typography.titleSmall, color = settingsText)
                Spacer(Modifier.height(8.dp))
                ThemePicker(AppTheme.mode) { m ->
                    AppTheme.mode = m
                    Settings.setThemeMode(context, m.key)
                    com.example.wristai.WatchNotifier.broadcastTheme(context)
                }
                Spacer(Modifier.height(6.dp))
                Text(AppTheme.mode.note, style = MaterialTheme.typography.bodySmall, color = settingsMuted)

                // 台灣才有：背景画（島嶼電路 / 晶圓 / 夜城 / 無）
                if (AppTheme.mode == com.example.wristai.ui.theme.ThemeMode.TAIWAN) {
                    InterfaceDivider()
                    Text("背景畫".tr, style = MaterialTheme.typography.titleSmall, color = settingsText)
                    Spacer(Modifier.height(8.dp))
                    val tbs = com.example.wristai.ui.theme.TaiwanBackground.entries
                    Segmented(tbs.map { it.label }, tbs.indexOf(AppTheme.taiwanBg)) { i ->
                        AppTheme.taiwanBg = tbs[i]
                        Settings.setTaiwanBackground(context, tbs[i].key)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(when (AppTheme.taiwanBg) {
                        com.example.wristai.ui.theme.TaiwanBackground.ISLAND -> "島嶼電路：點陣組成的台灣、北回歸線與五座城市的連線。".tr
                        com.example.wristai.ui.theme.TaiwanBackground.WAFER -> "晶圓：一片晶圓與往上延伸的電路，點綴梅花。".tr
                        com.example.wristai.ui.theme.TaiwanBackground.CITY -> "夜城：夜晚的城市天際線、遠山與河面倒影。".tr
                        com.example.wristai.ui.theme.TaiwanBackground.NONE -> "不放背景畫，只有夜藍底。".tr
                    }, style = MaterialTheme.typography.bodySmall, color = settingsMuted)
                }

                // 浮世繪才有：背景画（藝伎武士 / 靈鶴 / 大阪城 / 無）
                if (AppTheme.mode == com.example.wristai.ui.theme.ThemeMode.UKIYOE) {
                    InterfaceDivider()
                    Text("背景畫".tr, style = MaterialTheme.typography.titleSmall, color = settingsText)
                    Spacer(Modifier.height(8.dp))
                    val ubs = com.example.wristai.ui.theme.UkiyoeBackground.entries
                    Segmented(ubs.map { it.label }, ubs.indexOf(AppTheme.ukiyoeBg)) { i ->
                        AppTheme.ukiyoeBg = ubs[i]
                        Settings.setUkiyoeBackground(context, ubs[i].key)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(when (AppTheme.ukiyoeBg) {
                        com.example.wristai.ui.theme.UkiyoeBackground.GEISHA -> "藝伎武士：朱紅拱橋上，撐紙傘的藝伎與佩雙刀的武士。".tr
                        com.example.wristai.ui.theme.UkiyoeBackground.CRANE -> "靈鶴：三隻丹頂鶴、朱紅的日與松枝。".tr
                        com.example.wristai.ui.theme.UkiyoeBackground.CASTLE -> "大阪城：白牆、銅綠屋頂的天守，石垣、護城河與櫻花。".tr
                        com.example.wristai.ui.theme.UkiyoeBackground.NONE -> "不放背景畫，只有和紙底。".tr
                    }, style = MaterialTheme.typography.bodySmall, color = settingsMuted)
                }

                // 水墨才有：背景画（孤舟 / 荷塘 / 魚蝦 / 無）
                if (AppTheme.mode == com.example.wristai.ui.theme.ThemeMode.INK) {
                    InterfaceDivider()
                    Text("背景畫".tr, style = MaterialTheme.typography.titleSmall, color = settingsText)
                    Spacer(Modifier.height(8.dp))
                    val bgs = com.example.wristai.ui.theme.InkBackground.entries
                    Segmented(bgs.map { it.label }, bgs.indexOf(AppTheme.inkBg)) { i ->
                        AppTheme.inkBg = bgs[i]
                        Settings.setInkBackground(context, bgs[i].key)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(when (AppTheme.inkBg) {
                        com.example.wristai.ui.theme.InkBackground.BOAT -> "孤舟寒江：淡月、遠岸、一葉小舟與蘆葦。".tr
                        com.example.wristai.ui.theme.InkBackground.LOTUS -> "荷塘清趣：荷葉、淡荷花與三尾小魚。".tr
                        com.example.wristai.ui.theme.InkBackground.SHRIMP -> "魚蝦戲水：荷葉一角、水草，小蝦與小魚。".tr
                        com.example.wristai.ui.theme.InkBackground.NONE -> "不放背景畫，只有宣紙底。".tr
                    }, style = MaterialTheme.typography.bodySmall, color = settingsMuted)
                }
            }

            // ---------- Google 云端硬碟备份 / 取回（档案清单在「檔案」分页） ----------
            }
            if (section == null || section == "backup") SettingsGroup("Google 雲端硬碟備份".tr) { BackupSection() }


            // ---------- AI 引擎：雲端（Gemini / 組合式）/ 離線（Galaxy AI）/ 私有主機（大D的主機，設定在裡面） ----------
            if (section == null || section == "engine") SettingsGroup("AI 引擎".tr) {
                AiEngineSection(
                    // 打字後即儲存金鑰。
                    gemini = gemini, onGemini = { gemini = it; Settings.setGeminiKey(context, it) },
                    claude = claude, onClaude = { claude = it; Settings.setApiKey(context, it) },
                )
            }

            // ---------- 隐私 ----------
            if (section == null || section == "privacy") SettingsGroup("隱私與安全".tr, card = true) {
                Note(Icons.Filled.Lock, "金鑰只儲存在這支手機，只用來呼叫對應的 AI 服務。上傳給 Gemini 的錄音在產生報告後立即刪除；錄音與報告都保存在本機。".tr)
            }
            if (section == null) GhostButton("關於與授權（開放原始碼、模型、條款）".tr, { showAbout = true }, Modifier.fillMaxWidth())
            // 版本号读 App 本身（build.gradle 自动编号，例如 1.1.63），不要写死
            val version = remember {
                runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
            }
            Text("大D · Dylan {0}".trf(version), style = MaterialTheme.typography.labelSmall, color = settingsFaint,
                modifier = Modifier.padding(vertical = 8.dp))
        }
    }
}

@Composable
private fun SettingsGroup(title: String, initiallyOpen: Boolean = false, card: Boolean = false, content: @Composable () -> Unit) {
    if (BuildConfig.APPLICATION_ID.endsWith(".simulation")) {
        Panel {
            Head(title)
            content()
        }
        return
    }
    var expanded by rememberSaveable { mutableStateOf(initiallyOpen) }
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp)).background(Brand.Surface)
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = if (expanded) "已展開".tr else "已收合".tr }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = settingsText, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = settingsMuted,
                modifier = Modifier.rotate(if (expanded) 90f else 0f))
        }
        // 收起時保留掛載，備份授權或背景工作仍能完成。
        Column(Modifier.layout { measurable, constraints ->
            val panel = measurable.measure(constraints.copy(minHeight = 0))
            layout(panel.width, if (expanded) panel.height else 0) {
                if (expanded) panel.placeRelative(0, 0)
            }
        }.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (card) GlassCard { content() } else content()
        }
    }
}

/** V2 settings use the same paper cards and theme as My page, without legacy layout controls. */
@Composable
internal fun V2SettingsScreen(onBack: () -> Unit, onOpenPillar: (Tab) -> Unit = {}) {
    var page by rememberSaveable { mutableStateOf("home") }
    val labels = mapOf("home" to "設定", "theme" to "外觀主題", "language" to "介面語言",
        "features" to "功能設定", "backup" to "Google 雲端硬碟備份", "engine" to "AI 引擎",
        "privacy" to "隱私與安全", "user" to "使用者", "car" to "車用", "about" to "關於與授權（開放原始碼、模型、條款）")
    fun back() { if (page == "home") onBack() else page = "home" }
    BackHandler { back() }
    MaterialTheme(colorScheme = V2Look.scheme()) {
        Column(Modifier.fillMaxSize().background(Paper.ground).themeArt().testTag("v2-settings")) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.TextButton({ back() }, Modifier.testTag("v2-settings-back")) {
                    Text("返回".tr, color = Paper.navy)
                }
                Box(Modifier.weight(1f)) { Head(labels.getValue(page).tr) }
            }
            when (page) {
                "home" -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Panel {
                        Bird(com.example.wristai.R.raw.v2_mine, 48f)
                        Head("我的".tr)
                        Act("使用者") { page = "user" }
                    }
                    Panel {
                        Head("介面".tr)
                        Act("外觀主題") { page = "theme" }
                        Act("介面語言") { page = "language" }
                    }
                    Panel {
                        Head("功能設定".tr)
                        Act("錄音報告") { onOpenPillar(Tab.RECORDS) }
                        Act("飲食記錄") { onOpenPillar(Tab.FOOD) }
                        Act("即時翻譯") { onOpenPillar(Tab.TRANSLATE) }
                        Act("車用") { page = "car" }
                    }
                    Panel {
                        Act("Google 雲端硬碟備份") { page = "backup" }
                        Act("AI 引擎") { page = "engine" }
                        Act("隱私與安全") { page = "privacy" }
                        Act("關於與授權（開放原始碼、模型、條款）") { page = "about" }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                "theme" -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) { V2ThemePage() }
                "user" -> Box(Modifier.weight(1f)) { UserScreen { page = "home" } }
                "about" -> Box(Modifier.weight(1f)) { AboutScreen { page = "home" } }
                "car" -> Box(Modifier.weight(1f)) { CarSettingsScreen { page = "home" } }
                else -> Box(Modifier.weight(1f)) {
                    LegacySettingsScreen(false, {}, section = page, onOpenPillar = onOpenPillar)
                }
            }
        }
    }
}

@Composable
private fun PillarLink(title: String, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = settingsText)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = settingsMuted)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = settingsFaint)
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconCircle(Icons.AutoMirrored.Filled.ArrowBack, "返回".tr, onBack)
        Spacer(Modifier.width(14.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = settingsText, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
private fun KeyField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
        shape = RoundedCornerShape(14.dp), colors = fieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Brand.Cyan, unfocusedBorderColor = Brand.Outline,
    focusedLabelColor = Brand.Cyan, unfocusedLabelColor = settingsMuted,
    focusedContainerColor = Brand.SurfaceHigh, unfocusedContainerColor = Brand.SurfaceHigh,
    cursorColor = Brand.Cyan,
)

@Composable
private fun Note(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: Color = settingsMuted) {
    Row {
        Icon(icon, null, tint = color, modifier = Modifier.size(16.dp).padding(top = 2.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

/** 「介面」卡里三个选择之间的分隔线。 */
@Composable
private fun InterfaceDivider() {
    Spacer(Modifier.height(16.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.Outline))
    Spacer(Modifier.height(16.dp))
}

/** 配色四选一（两行两格）：每格一个小色块（底色＋重点色圆点）＋名字，选中的有重点色框。 */
@Composable
private fun ThemePicker(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (row in ThemeMode.entries.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (m in row) {
            val on = m == selected
            val shape = RoundedCornerShape(12.dp)
            val p = m.palette
            Row(
                Modifier.weight(1f).height(52.dp).clip(shape).background(Brand.Surface)
                    .border(if (on) 2.dp else 1.dp, if (on) Brand.Cyan else Brand.Outline, shape)
                    .clickable { onSelect(m) }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(p.bg).border(1.dp, p.outline, RoundedCornerShape(7.dp)),
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(p.cyan))
                }
                Spacer(Modifier.width(10.dp))
                Text(m.label, style = MaterialTheme.typography.labelLarge, color = if (on) settingsText else settingsMuted)
            }
        }
    } }
}


private val settingsText: androidx.compose.ui.graphics.Color
    get() = if (BuildConfig.APPLICATION_ID.endsWith(".simulation")) Paper.navy else Brand.Text
private val settingsMuted: androidx.compose.ui.graphics.Color
    get() = if (BuildConfig.APPLICATION_ID.endsWith(".simulation")) Paper.muted else Brand.TextMuted
private val settingsFaint: androidx.compose.ui.graphics.Color
    get() = if (BuildConfig.APPLICATION_ID.endsWith(".simulation")) Paper.muted else Brand.TextFaint