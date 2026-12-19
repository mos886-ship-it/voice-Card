package com.example.wristai

import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.wristai.ui.DetailScreen
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.example.wristai.ui.DashboardScreen
import com.example.wristai.ui.RadialNavigation
import com.example.wristai.ui.Hubs
import com.example.wristai.ui.NavigationLevel
import com.example.wristai.ui.Tab
import com.example.wristai.ui.OnboardingScreen
import com.example.wristai.ui.SettingsScreen
import com.example.wristai.ui.theme.Brand
import com.example.wristai.ui.theme.WristAI_ProjectTheme
import com.example.wristai.ui.theme.AppTheme
import com.example.wristai.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    companion object {
        /** 画面在前台（手表遥控录音时，前台可以直接开麦克风）。 */
        private val _visible = kotlinx.coroutines.flow.MutableStateFlow(false)
        internal val visible: kotlinx.coroutines.flow.StateFlow<Boolean> = _visible
        val isVisible get() = _visible.value
        /** 現在是子母畫面（視訊中回主畫面）：最上層只畫影像。 */
        private val _pip = kotlinx.coroutines.flow.MutableStateFlow(false)
        internal val pip: kotlinx.coroutines.flow.StateFlow<Boolean> = _pip
    }

    /**
     * 視訊中回主畫面／切到別的 App → 子母畫面，不掛斷（使用者 2026-12-08）。Android 12 起交給系統自動進，
     * 更舊的在 [onUserLeaveHint] 自己進。
     */
    private fun pipParams(auto: Boolean): android.app.PictureInPictureParams =
        android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(3, 4))
            .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setAutoEnterEnabled(auto) }.build()

    private fun acctVideoOn() = AccountCall.active.value != null && AccountCall.video.value

    private fun videoOn() = ChatDirectVideo.active.value?.local?.value != null || acctVideoOn()

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && videoOn()) runCatching { enterPictureInPictureMode(pipParams(false)) }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        _pip.value = isInPictureInPictureMode
        DirectDiag.log("video pip ${if (isInPictureInPictureMode) "on" else "off"}")
    }

    /** Android 12 以下的个别 App 语言（13+ 系统处理）。 */
    override fun attachBaseContext(newBase: Context) { super.attachBaseContext(AppLocale.wrap(newBase)) }

    override fun onStart() { super.onStart(); _visible.value = true; TalkGroups.foreground(this) }
    override fun onStop() {
        // 子母畫面被關掉（拖到垃圾桶）：當成離開視訊，不要在背景一直開著鏡頭
        if (isInPictureInPictureMode && ChatDirectVideo.active.value?.local?.value != null) { DirectDiag.log("video pip closed"); ChatDirectVideo.active.value?.leave() }
        // 帳號視訊的子母畫面被關掉（拖到垃圾桶）：當成掛斷，不要背景一直開鏡頭
        if (isInPictureInPictureMode && acctVideoOn()) { AccountCall.hangUp() }
        _visible.value = false; TalkGroups.background(); com.example.wristai.RemoteTalk.reportBackground(this); super.onStop() }

    /** Android 17 的「區域網路」權限（[com.example.wristai.ai.LocalNetworkAccess]）。 */
    private var lanDone: ((Boolean) -> Unit)? = null
    private val lanPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {
        lanDone?.invoke(it); lanDone = null
    }

    override fun onDestroy() {
        if (com.example.wristai.ai.LocalNetworkAccess.asker != null) com.example.wristai.ai.LocalNetworkAccess.asker = null
        lanDone?.invoke(false); lanDone = null
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.wristai.ai.LocalNetworkAccess.asker = { done ->
            lanDone?.invoke(false)
            lanDone = done
            lanPermission.launch(com.example.wristai.ai.LocalNetworkAccess.PERMISSION)
        }
        if (WristAiApp.restartIfLanguageChanged(this)) return
        // 浅色主题 → 状态列 / 导航列用深色图示
        AppTheme.mode = ThemeMode.from(Settings.themeMode(this))
        AppTheme.layout = com.example.wristai.ui.theme.LayoutMode.from(Settings.layoutMode(this))
        AppTheme.inkBg = com.example.wristai.ui.theme.InkBackground.from(Settings.inkBackground(this))
        AppTheme.ukiyoeBg = com.example.wristai.ui.theme.UkiyoeBackground.from(Settings.ukiyoeBackground(this))
        AppTheme.taiwanBg = com.example.wristai.ui.theme.TaiwanBackground.from(Settings.taiwanBackground(this))
        com.example.wristai.ui.UiMode.load(this)
        SpeechLang.load(this)
        applySystemBars(statusOnDark = false)
        MeetingStore.reload(this)
        CallRecordingWatcher.schedule(this)
        WatchNotifier.broadcastTheme(this)
        handleShare(intent)
        // 已經配對區網的大D的主機（升級到 Android 17 的人）：開 App 時問一次，不然通話、整理都連不到
        lifecycleScope.launch(Dispatchers.IO) {
            val url = com.example.wristai.ai.LocalHost.url(this@MainActivity)
            if (com.example.wristai.ai.LocalHost.configured(this@MainActivity)) com.example.wristai.ai.LocalNetworkAccess.request(this@MainActivity, url)
        }
        lifecycleScope.launch {
            ChatDirectVideo.active.collect { v -> runCatching { setPictureInPictureParams(pipParams(auto = v != null || acctVideoOn())) } }
        }
        // 帳號模式視訊通話：Android 12+ 回主畫面／切 App 自動子母畫面，不掛斷
        lifecycleScope.launch {
            kotlinx.coroutines.flow.combine(AccountCall.active, AccountCall.video) { a, v -> a != null && v }
                .collect { on -> runCatching { setPictureInPictureParams(pipParams(auto = on || ChatDirectVideo.active.value != null)) } }
        }
        setContent {
            WristAI_ProjectTheme(AppTheme.mode, onBarsChanged = ::applySystemBars) {
                Box(Modifier.fillMaxSize().background(Brand.Backdrop)) {
                    // 水墨配色的背景画：铺满整个萤幕（含状态列后面），画面内容照常在上面
                    AppTheme.art?.let { res ->
                        androidx.compose.foundation.Image(
                            androidx.compose.ui.res.painterResource(res), null, Modifier.fillMaxSize(),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        )
                    }
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) { App() }
                    // 視訊畫面在最上層：換頁、離開聊天室都還在（全螢幕、小視窗或子母畫面）
                    com.example.wristai.ui.DirectVideoOverlay()
                    // 帳號模式通話的最上層覆蓋（視訊最小浮動視窗、子母畫面）
                    com.example.wristai.ui.AccountCallOverlay()
                }
            }
        }
    }

    /**
     * 状态列 / 导航列图示：后面是深色就用浅色图示。[statusOnDark] = 状态列后面是深色（台灣，或浮世繪背景画最上面的靛蓝），
     * [navOnDark] = 导航列后面是深色（台灣）。
     */
    private var bars: Pair<Boolean, Boolean>? = null
    private fun applySystemBars(statusOnDark: Boolean, navOnDark: Boolean = false) {
        if (bars == statusOnDark to navOnDark) return
        bars = statusOnDark to navOnDark
        val light = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        val dark = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = if (statusOnDark) dark else light, navigationBarStyle = if (navOnDark) dark else light)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** 从录音机等 App「分享」音频到 WristAI。 */
    private fun handleShare(intent: Intent?) {
        if (intent?.action == LiveLocationService.ACTION_OPEN) {
            com.example.wristai.ui.TalkPage.open = true
            Hubs.select(Tab.TALK,1)
            TalkMessageNotice.pendingChat.value = ChatMediaSessions.sharingGroups().firstOrNull()?.key
            setIntent(Intent(this, MainActivity::class.java))
            return
        }
        if (intent?.action == TalkMessageNotice.ACTION_OPEN) {
            val route = intent.data?.takeIf { it.isHierarchical && it.scheme == "dylan-notice" && it.host == "chat" }
            val key = route?.getQueryParameter("key")
            TalkMessageNotice.pendingPhotos.value = key?.takeIf { route.getQueryParameter("open") == "photos" }
            TalkMessageNotice.pendingGroupInvite.value = key?.takeIf { route.getQueryParameter("open") == "invite" }
            TalkMessageNotice.focusGroupInvite.value = TalkMessageNotice.pendingGroupInvite.value
            if (key != null) {
                // 視訊邀請的來電通知：按了（接聽或點通知）就收起來；接聽 → 進聊天室後自動加入視訊
                VideoInviteRing.cancel(this, key)
                if (route.getQueryParameter("open") == "video") VideoInviteRing.pending.value = key
            }
            val sender = route?.getQueryParameter("sender")
            val photo = route?.getQueryParameter("photo")
            if (key != null && !sender.isNullOrBlank() && photo != null &&
                com.example.voiceai.talkcore.DirectChatPacket.validPhotoId(photo)
            ) {
                val nonce = route?.getQueryParameter("approval")
                if (nonce != null) {
                    val choice = TalkMessageNotice.PhotoChoice(key, sender, photo, nonce)
                    val canOpen = TalkMessageNotice.openChoice(this, choice)
                    if (canOpen && TalkMessageNotice.autoReceive(this)) {
                        if (TalkMessageNotice.photoAllowed(this, key, sender, photo)) {
                            IncomingPhotoWorker.requestPhoto(this, key, sender, photo)
                        }
                        TalkMessageNotice.pendingPhotoChoice.value = null
                    }
                }
            }
            TalkMessageNotice.pendingChat.value = key
            setIntent(Intent(this, MainActivity::class.java))
            return
        }
        // 帳號模式來電通知的「接聽」：直接接起來（V2Shell 會顯示通話頁）
        if (intent?.action == AccountCallNotice.ACTION_ANSWER) {
            AccountCall.answer(this)
            setIntent(Intent(this, MainActivity::class.java))
            return
        }
        // 來電通知的「接聽」（系統的通話架構）：接起來、打開對話頁
        if (intent?.action == TalkTelecom.ACTION_ANSWER) {
            val v2 = intent.getStringExtra(TalkTelecom.EXTRA_ROOM)?.let { TalkTelecom.answer(this, it) } == true
            if (!v2) com.example.wristai.ui.TalkPage.open = true
            setIntent(Intent(this, MainActivity::class.java))
            return
        }
        // 测试版才有：adb 送一个 WAV 进即时翻译（模拟器没办法真的说话）
        // 测试版才有：把 WAV 餵進正在進行的辨識（對講機按住發話時用，模擬器的麥克風沒聲音）
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) intent?.getStringExtra("debug_feed_wav")?.let { path ->
            LiveCaptions.debugFeedWav(java.io.File(path))
            return
        }
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) intent?.getStringExtra("debug_caption_wav")?.let { path ->
            val src = intent.getStringExtra("debug_caption_lang") ?: "en-US"
            val dst = intent.getStringExtra("debug_caption_target") ?: "zh"
            com.example.wristai.ui.TranslatePage.open()
            LiveCaptions.start(this, src, dst, fromRecording = true)
            LiveCaptions.debugFeedWav(java.io.File(path))
            return
        }
        // 测试版才有：遠距對話送一句（模擬器沒辦法真的說話）；有 debug_talk_clip 就連同那個檔案當原聲片段
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) intent?.getStringExtra("debug_talk_say")?.let { text ->
            RemoteTalk.debugSay(this, text, intent.getStringExtra("debug_talk_clip")?.let { java.io.File(it) })
            return
        }
        // 测试版才有：模拟 Android Auto 浏览车机画面、播放一项（模拟器没有 Android Auto），结果写进 logcat「CarTest」
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) intent?.getStringExtra("debug_car_play")?.let { play ->
            var browser: android.support.v4.media.MediaBrowserCompat? = null
            browser = android.support.v4.media.MediaBrowserCompat(this, android.content.ComponentName(this, CarMediaService::class.java),
                object : android.support.v4.media.MediaBrowserCompat.ConnectionCallback() {
                    override fun onConnected() {
                        val b = browser ?: return
                        for (parent in listOf(b.root, "today", "talk", "reports")) b.subscribe(parent, object : android.support.v4.media.MediaBrowserCompat.SubscriptionCallback() {
                            override fun onChildrenLoaded(p: String, items: MutableList<android.support.v4.media.MediaBrowserCompat.MediaItem>) {
                                android.util.Log.i("CarTest", "$p -> " + items.joinToString(" | ") { "${it.mediaId}: ${it.description.title} / ${it.description.subtitle}" })
                            }
                        })
                        val ctl = android.support.v4.media.session.MediaControllerCompat(this@MainActivity, b.sessionToken)
                        // 「delay:xxx」：5 秒后才播（先按 Home，测 App 在背景时车机按钮能不能用）
                        val delay = if (play.startsWith("delay:")) 5000L else 0L
                        val id = play.removePrefix("delay:")
                        // 「play」「pause」＝播放器的播放／暫停；「action:xxx」＝自訂按鈕（掛斷、麥克風、錄音）
                        if (id.isNotBlank()) android.os.Handler(mainLooper).postDelayed({
                            val t = ctl.transportControls
                            when {
                                id == "play" -> t.play()
                                id == "pause" -> t.pause()
                                id.startsWith("action:") -> t.sendCustomAction(id.removePrefix("action:"), null)
                                else -> t.playFromMediaId(id, null)
                            }
                        }, delay)
                        android.os.Handler(mainLooper).postDelayed({
                            android.util.Log.i("CarTest", "state=${ctl.playbackState?.state} title=${ctl.metadata?.description?.title} err=${ctl.playbackState?.errorMessage}")
                        }, 2500 + delay)
                    }
                }, null)
            browser.connect()
            return
        }
        // 捷径（长按图示、三星「模式與日常」、语音助理）：开始 / 停止录音、记录饮食、念最新报告、念今天待办（车用）
        if (intent?.action?.startsWith(CarShortcuts.PREFIX) == true) {
            CarShortcuts.handle(this, intent.action!!)
            setIntent(Intent(this, MainActivity::class.java))
            return
        }
        // 遠距對話的邀请 dylan://talk?…（对方用 LINE 等传来的连结）→ 翻译分页的遠距對話页，问要不要加入
        if (intent?.action == Intent.ACTION_VIEW && intent.data?.scheme == "dylan" && intent.data?.host == "talk") {
            RemoteTalk.pendingInvite.value = intent.data.toString()
            com.example.wristai.ui.TalkPage.open = true
            setIntent(Intent(this, MainActivity::class.java))
            return
        }
        if (intent?.action == Intent.ACTION_VIEW && intent.data?.scheme == BuildConfig.HOST_SETUP_SCHEME) {
            com.example.wristai.ui.PendingPair.setupLink = intent.data.toString()
            setIntent(Intent(this, MainActivity::class.java))
            return
        }
        // 大D的主機配对连结 dylan://pair?…（相机扫 QR、配对页的连结）→ 设定页处理
        if (intent?.action == Intent.ACTION_VIEW && intent.data?.scheme == "dylan") {
            com.example.wristai.ui.PendingPair.link = intent.data.toString()
            setIntent(Intent(this, MainActivity::class.java))
            return
        }
        if (intent?.action != Intent.ACTION_SEND) return
        @Suppress("DEPRECATION")
        val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        when {
            uri != null -> importAudio(this, uri)
            // 分享來的連結（YouTube 等）：從連結匯入
            text != null && LinkImport.normalize(text) != null -> com.example.wristai.ui.importLink(this, text)
            text != null -> Toast.makeText(this, "分享的文字裡沒有連結".tr, Toast.LENGTH_SHORT).show()
            else -> return
        }
        setIntent(Intent(this, MainActivity::class.java))
    }

    override fun onResume() {
        super.onResume()
        MeetingStore.reload(this)
    }
}

/** 页面：首页 / 设置 / 会议详情（"detail:<id>"）。 */
@Composable
private fun App() {
    val context = androidx.compose.ui.platform.LocalContext.current
    // 路由：底部三个分页（tab:records / tab:food / tab:settings）、详情（detail:<id>）、第一次使用引导
    var route by rememberSaveable { mutableStateOf(if (BuildConfig.APPLICATION_ID.endsWith(".simulation") || Settings.onboarded(context)) Tab.HOME.route else "onboarding") }
    // 从详情返回时回到原本的分页
    var lastTab by rememberSaveable { mutableStateOf(Tab.HOME.route) }
    var navigationOpen by rememberSaveable { mutableStateOf(false) }
    var inSection by rememberSaveable { mutableStateOf(false) }
    var navigationLeft by remember { mutableStateOf(Settings.navigationLeft(context)) }
    fun setNavigationLeft(left: Boolean) {
        navigationLeft = left
        Settings.setNavigationLeft(context, left)
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) {
        if (!Settings.onboarded(context)) return@LaunchedEffect  // 引导页会自己要权限
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO) // 系統語音辨識需要
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permLauncher.launch(perms.toTypedArray())
    }
    fun go(r: String, showMenu: Boolean = false, section: Boolean = false) {
        if (r.startsWith("tab:")) lastTab = r
        route = r
        navigationOpen = showMenu
        inSection = section
    }
    val setupLink = com.example.wristai.ui.PendingPair.setupLink
    LaunchedEffect(setupLink) {
        val link = setupLink ?: return@LaunchedEffect
        val host = com.example.wristai.ai.LocalHost
        if (!host.configured(context)) {
            val setup = host.parseSetupLink(link, BuildConfig.HOST_SETUP_SCHEME, BuildConfig.DEFAULT_DYLAN_HOST)
            val connected = setup != null && withContext(Dispatchers.IO) {
                runCatching {
                    host.pair(context, setup.urls.single(), code = setup.code, followRedirects = false)
                }.isSuccess
            }
            Toast.makeText(context, (if (connected) "已連上大D的主機" else "連線失敗").tr, Toast.LENGTH_LONG).show()
        }
        com.example.wristai.ui.PendingPair.setupLink = null
    }

    // 收到配对连结 → 到设定页（「大D的主機」卡会接着配对）
    LaunchedEffect(com.example.wristai.ui.PendingPair.link) {
        if (com.example.wristai.ui.PendingPair.link != null) go(Tab.SETTINGS.route)
    }
    // 即时翻译（主页「翻譯」、录音中「即時翻譯」）→「翻譯」分页的第一个小分页
    LaunchedEffect(com.example.wristai.ui.TranslatePage.requested) {
        if (com.example.wristai.ui.TranslatePage.requested) {
            com.example.wristai.ui.TranslatePage.requested = false
            com.example.wristai.ui.Hubs.translate = 0
            go(Tab.TRANSLATE.route)
        }
    }
    // 遠距對話：獨立一頁（主頁的電話圖示、翻譯頁、邀請連結）
    LaunchedEffect(com.example.wristai.ui.TalkPage.open) {
        if (com.example.wristai.ui.TalkPage.open) { com.example.wristai.ui.TalkPage.open = false; go(Tab.TALK.route) }
    }
    val pendingChat = TalkMessageNotice.pendingChat.value
    val groupInvites by TalkGroups.invites.collectAsState()
    val shownInvites = remember { mutableSetOf<String>() }
    var invitePrompt by remember { mutableStateOf<com.example.voiceai.talkcore.TalkInvite?>(null) }
    LaunchedEffect(groupInvites) {
        val keys = groupInvites.map { "${it.base}|${it.id}" }.toSet()
        shownInvites.retainAll(keys)
        if (invitePrompt?.let { "${it.base}|${it.id}" !in keys } == true) invitePrompt = null
        groupInvites.firstOrNull { "${it.base}|${it.id}" !in shownInvites }?.let {
            shownInvites += "${it.base}|${it.id}"
            invitePrompt = it
        }
    }
    invitePrompt?.let { invitation -> androidx.compose.material3.AlertDialog(
        onDismissRequest = { invitePrompt = null }, title = { androidx.compose.material3.Text("你有新的群組邀請".tr) },
        text = { androidx.compose.material3.Text(invitation.name) },
        confirmButton = { androidx.compose.material3.TextButton({
            invitePrompt = null; TalkGroups.chat.value = null; Hubs.select(Tab.TALK, 1); go(Tab.TALK.route, section = true)
        }) { androidx.compose.material3.Text("查看邀請".tr) } },
        dismissButton = { androidx.compose.material3.TextButton({ invitePrompt = null }) { androidx.compose.material3.Text("稍後".tr) } }) }
    LaunchedEffect(pendingChat) {
        val key = pendingChat ?: return@LaunchedEffect
        Hubs.select(Tab.TALK, 1)
        go(Tab.TALK.route, section = true)
        TalkGroups.load(context)
        if (TalkMessageNotice.pendingGroupInvite.value == key) TalkGroups.chat.value = null
        if (TalkGroups.state.value.groups.none { it.key == key }) TalkGroups.refresh(context)
        if (TalkMessageNotice.pendingGroupInvite.value != key && TalkGroups.state.value.groups.any { it.key == key }) TalkGroups.chat.value = key
        TalkMessageNotice.pendingGroupInvite.value = null
        TalkMessageNotice.pendingChat.value = null
    }
    // App 開著就回報上線（有遠距對話身分才做），朋友打來就直接開來電畫面
    LaunchedEffect(Unit) { if (com.example.wristai.TalkStore.bases(context).isNotEmpty()) com.example.wristai.RemoteTalk.startPresence(context) }
    val talkCalls by com.example.wristai.RemoteTalk.calls.collectAsState()
    // 每一通新的來電都跳一次（之前那通還在響也一樣）
    val ringing = talkCalls.filter { it.live }.map { it.room }.toSet()
    val rung = remember { mutableSetOf<String>() }
    LaunchedEffect(ringing) {
        val fresh = ringing - rung
        rung += ringing
        if (fresh.isNotEmpty() && route != Tab.TALK.route && route != "onboarding") go(Tab.TALK.route)
    }
    // 小工具点最新报告 → 打开那份报告
    LaunchedEffect(PendingOpen.meetingId) {
        PendingOpen.meetingId?.let { id -> PendingOpen.meetingId = null; route = "detail:$id" }
    }
    val overview = com.example.wristai.ui.theme.AppTheme.layout == com.example.wristai.ui.theme.LayoutMode.OVERVIEW
    // 旧版本存下来的路由（档案分页、单独的翻译页、档案管理）→ 现在都在主轴分页里
    if (route == "tab:files" || route == "files") { Hubs.records = 2; go(Tab.RECORDS.route, section = true) }
    if (route == "translate") route = Tab.TRANSLATE.route
    if (route == "talk") route = Tab.TALK.route
    val simulation = BuildConfig.APPLICATION_ID.endsWith(".simulation")
    val savedShell = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    // 正式版（V2 內測 200 起）：首頁也開新版，但外框只放真資料（live）；我的 →「使用舊版首頁」可改回
    val v2ctx = androidx.compose.ui.platform.LocalContext.current
    val v2Home = simulation || (com.example.wristai.ui.V2Home.state ?: com.example.wristai.ui.V2Home.on(v2ctx))
    if (v2Home && route == Tab.HOME.route) {
        savedShell.SaveableStateProvider("v2") {
            com.example.wristai.ui.V2Shell(storage = if (simulation) "v2-simulation-1" else "v2-live", live = !simulation) { target, section ->
                Tab.entries.find { it.route == target }?.let { Hubs.select(it, section) }
                go(target, section = true)
            }
        }
        return
    }
    val tab = Tab.entries.firstOrNull { it.route == route }
    fun goUp(current: Tab, keepMenuOpen: Boolean) {
        when {
            simulation || v2Home -> go(Tab.HOME.route)                 // 新版：舊頁返回都回新版首頁
            current == Tab.HOME -> navigationOpen = false
            inSection -> {
                inSection = false
                navigationOpen = keepMenuOpen
            }
            else -> go(Tab.HOME.route, showMenu = keepMenuOpen)
        }
    }
    // 詳情回到原分頁，子分頁回到功能，功能回到首頁。
    if (route.startsWith("detail:")) BackHandler { route = if (simulation) Tab.HOME.route else lastTab }
    else if (tab != null && tab != Tab.HOME) BackHandler { goUp(tab, keepMenuOpen = false) }
    /** 各主轴的「設定」小分页（从共用设定页的连结过去）。 */
    fun openPillarSettings(t: Tab) {
        when (t) {
            Tab.RECORDS -> com.example.wristai.ui.Hubs.records = com.example.wristai.ui.Hubs.SETTINGS
            Tab.FOOD -> com.example.wristai.ui.Hubs.food = com.example.wristai.ui.Hubs.SETTINGS
            Tab.TRANSLATE -> com.example.wristai.ui.Hubs.translate = com.example.wristai.ui.Hubs.SETTINGS
            else -> {}
        }
        go(t.route, section = true)
    }

    val showNavigation: @Composable BoxScope.(Tab) -> Unit = { current ->
        val level = when {
            current == Tab.HOME -> NavigationLevel.HOME
            inSection -> NavigationLevel.SECTION
            else -> NavigationLevel.FEATURE
        }
        RadialNavigation(
            current = current,
            level = level,
            left = navigationLeft,
            open = navigationOpen,
            onOpen = { navigationOpen = it },
            onSide = ::setNavigationLeft,
            onFeature = { next ->
                Hubs.select(next, 0)
                go(next.route, showMenu = Hubs.sections(next).isNotEmpty())
            },
            onSection = { index ->
                Hubs.select(current, index)
                inSection = true
                navigationOpen = false
            },
            onUp = { goUp(current, keepMenuOpen = true) },
            onHome = { go(Tab.HOME.route) },
        )
    }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(route, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "route",
            modifier = Modifier.fillMaxSize()
                .then(if (navigationOpen && tab != Tab.TALK) Modifier.clearAndSetSemantics { } else Modifier)) { r ->
            when {
                r == "onboarding" -> OnboardingScreen { cloud ->
                    Settings.setOnboarded(context)
                    go(if (cloud) Tab.SETTINGS.route else Tab.HOME.route)
                }
                r == Tab.SETTINGS.route -> SettingsScreen(
                    navigationLeft = navigationLeft,
                    onNavigationSide = ::setNavigationLeft,
                    onOpenPillar = ::openPillarSettings,
                )
                r == Tab.TRANSLATE.route -> com.example.wristai.ui.TranslateHub(
                    onOpen = { route = "detail:${it}" },
                    onOpenSettings = { go(Tab.SETTINGS.route) },
                )
                r == Tab.HOME.route -> {
                    val open: (String) -> Unit = { route = "detail:$it" }
                    val openRecords: () -> Unit = { Hubs.records = 0; go(Tab.RECORDS.route) }
                    val openFood: () -> Unit = { go(Tab.FOOD.route) }
                    val openSettings: () -> Unit = { go(Tab.SETTINGS.route) }
                    com.example.wristai.ui.HomeStatusLayout(!overview, openSettings) {
                        if (overview) com.example.wristai.ui.OverviewDashboardScreen(open, openRecords, openFood, openSettings)
                        else DashboardScreen(open, openRecords, openFood, openSettings)
                    }
                }
                r == Tab.FOOD.route -> com.example.wristai.ui.FoodHub(
                    onOpen = { route = "detail:${it}" },
                    onOpenSettings = { go(Tab.SETTINGS.route) },
                )
                r == Tab.TALK.route -> com.example.wristai.ui.TalkScreen(
                    onBack = { goUp(Tab.TALK, keepMenuOpen = false) },
                    asTab = true,
                    navigationOpen = navigationOpen && route == r,
                    onHideNavigation = { navigationOpen = false },
                ) {
                    if (route == r) showNavigation(Tab.TALK)
                }
                r.startsWith("detail:") -> DetailScreen(
                    id = r.removePrefix("detail:"),
                    onBack = { route = lastTab },
                    onOpenSettings = { go(Tab.SETTINGS.route) },
                )
                else -> com.example.wristai.ui.RecordsHub(
                    onOpen = { route = "detail:${it}" },
                    onOpenSettings = { go(Tab.SETTINGS.route) },
                    onImport = { ctx, uri -> importAudio(ctx, uri) },
                    overview = overview,
                )
            }
        }
        if (tab != null && tab != Tab.TALK) {
            showNavigation(tab)
        }
    }
}

fun importAudio(context: Context, uri: Uri) {
    val app = context.applicationContext
    Toast.makeText(app, "匯入中…".tr, Toast.LENGTH_SHORT).show()
    CoroutineScope(Dispatchers.IO).launch {
        val msg = runCatching { AudioImporter.import(app, uri) }
            .fold({ id ->
                val m = MeetingStore.meetings.value.firstOrNull { it.id == id }
                if (m != null && m.importedAt != null && m.importedAt - m.createdAt > 120_000)
                    "已匯入（錄音時間 ${java.text.SimpleDateFormat("M/d HH:mm", java.util.Locale.TAIWAN).format(java.util.Date(m.createdAt))}），開始處理"
                else "已匯入，開始處理".tr
            }, {
                android.util.Log.e("AudioImporter", "Import failed: ${uri}", it)
                "匯入失敗：{0}".trf(it.message)
            })
        withContext(Dispatchers.Main) { Toast.makeText(app, msg, Toast.LENGTH_LONG).show() }
    }
}
