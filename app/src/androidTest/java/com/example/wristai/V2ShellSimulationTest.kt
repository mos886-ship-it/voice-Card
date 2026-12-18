package com.example.wristai

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.shared.I18n
import com.example.voiceai.talkcore.*
import com.example.voiceai.talkcore.familySampleReportTime
import com.example.wristai.ui.V2Shell
import com.example.wristai.ui.ActivityScreens
import org.junit.*
import java.time.LocalDate

class V2ShellSimulationTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val storage="v2-test-"+java.util.UUID.randomUUID()
    private val prefs get()=ctx.getSharedPreferences(storage,0)
    private val today=LocalDate.now().toEpochDay()
    private fun state()=V2Workspace.decode(prefs.getString("workspace",null)!!)
    private lateinit var hostView:android.view.View
    private fun checkBars(visible:Boolean){
        compose.waitUntil(4000){
            compose.runOnIdle{
                val bars=androidx.core.view.ViewCompat.getRootWindowInsets(hostView)
                bars?.isVisible(androidx.core.view.WindowInsetsCompat.Type.statusBars())==visible &&
                    bars.isVisible(androidx.core.view.WindowInsetsCompat.Type.navigationBars())==visible
            }
        }
    }
    private fun start(initial:V2Workspace=V2Workspace(),small:Boolean=false,audio:V2SyntheticAudio?=null) {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        prefs.edit().putString("workspace",initial.encode()).commit()
        V2RealCall.simulatedOnly=true                                                    // 這些是模擬通話的測試（真的通話見 V2RealCallTest）
        compose.setContent {
            hostView=androidx.compose.ui.platform.LocalView.current
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides if(small) Density(density.density,1.35f) else density) {
                Box(Modifier.safeDrawingPadding().then(if(small) Modifier.width(320.dp) else Modifier.fillMaxSize())) {
                    V2Shell(storage,audio) {_,_->error("Unexpected legacy route")}
                }
            }
        }
    }
    private fun tap(tag:String) {
        val n=compose.onNodeWithTag(tag)
        if(!tag.startsWith("nav") && tag !in listOf("今天","建議","佈告","訊息","傳送","顯示貼圖","取消回覆")) n.performScrollTo()
        n.performClick()
        compose.waitForIdle()
    }
    private fun input(tag:String,text:String) {
        val field=compose.onNodeWithTag(tag)
        if(tag!="訊息")field.performScrollTo()
        field.performTextReplacement(text)
    }
    private val club get()=V2Workspace().create(1,"Club",setOf(2),System.currentTimeMillis(),true,true)
    @Test fun friendsHandleInvitationsIndependently() {
        start()
        tap("nav1");tap("好友")
        compose.onAllNodesWithTag("接受")[0].performScrollTo().performClick()
        compose.waitForIdle()
        Assert.assertEquals(1,state().pendingFriends(1))
        tap("婉拒")
        Assert.assertEquals(0,state().pendingFriends(1))
        Assert.assertEquals(2,state().pendingFriends(2))
        tap("群組");tap("好友")
        compose.onNodeWithText("✓ 已成為好友").assertExists()
        compose.onNodeWithText("已婉拒").assertExists()
        input("contactSearch","美玲")
        compose.onNode(hasText("美玲") and hasSetTextAction().not()).assertExists()
        compose.onNodeWithText("弟弟").assertDoesNotExist()
    }
    /** 今天頁吃模組卡片（talkcore todayCards），急件卡發一次系統通知；點卡片進活動頁。 */
    @Test fun todayShowsModuleCardsAndNotifiesOnce() {
        val nm=ctx.getSystemService(android.app.NotificationManager::class.java)
        if(android.os.Build.VERSION.SDK_INT>=33) InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(ctx.packageName,android.Manifest.permission.POST_NOTIFICATIONS)
        nm.cancelAll()
        val s=V2Workspace(groups=listOf(V2Group(1,"Family",owner=2,members=setOf(1,2),expires=0)),
            events=listOf(V2Event(1,1,host=2,module="dinner",title="Supper",day=today,place="P",minimum=1,limit=8,
                audience=setOf(1,2),queue=listOf(2)))).act(2,1,false,DinnerAction.Menu(listOf("A","B")),System.currentTimeMillis())
        start(s)
        val vote="點餐投票還差你，可選 2 道"                                     // 只有兩道菜，最多選兩道
        compose.waitUntil(5000) { compose.onAllNodesWithText(vote).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("陪媽媽回診").assertCountEquals(0)                 // 有真活動就不顯示設計稿樣本
        compose.onAllNodesWithText(vote).assertCountEquals(1)                                    // 大卡那張不在清單再列一次
        fun posted()=nm.activeNotifications.filter { it.tag=="1:dinner:dinner.card.vote_me" }
        compose.waitUntil(5000) { posted().isNotEmpty() }
        Assert.assertEquals("Supper",posted().single().notification.extras.getString("android.title"))
        Assert.assertEquals(vote,posted().single().notification.extras.getCharSequence("android.text").toString())
        Assert.assertEquals(setOf("1:dinner:dinner.card.vote_me"),prefs.getStringSet("alerts-1",null))
        nm.cancelAll()
        tap("todayTop")
        compose.onNodeWithText("Supper").assertExists()                                          // 進到活動頁
        compose.onAllNodesWithText(vote).assertCountEquals(0)
        Assert.assertTrue(nm.activeNotifications.none { it.tag=="1:dinner:dinner.card.vote_me" }) // 同一張卡不重發
    }
    /** 今天頁一眼一件事：問候一句＋今天最重要大卡，建議／佈告／飲食／投票收成安靜清單；不重複、沒有紅徽章。 */
    @Test fun todayIsOneThingAndQuietList() {
        start()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("todayGreeting").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("todayTop").assertTextContains("陪媽媽回診",substring=true)
        compose.onAllNodesWithText("陪媽媽回診").assertCountEquals(1)                    // 不重複
        compose.onNodeWithTag("todayQuiet").assertTextEquals("有空再看就好")
        for(t in listOf("todaySuggest","todayBoard","todayFood","todayVote")) compose.onNodeWithTag(t).performScrollTo().assertExists()
        compose.onAllNodes(hasTestTag("countDot") and hasAnyAncestor(hasTestTag("todayBody"))).assertCountEquals(0)   // 內容裡沒有紅徽章（Logo 行、底欄照稿保留）
        compose.onNodeWithTag("todayOpen").assertTextEquals("看回診準備")
        for(t in listOf("todayGroups","familyCall","🎙 說一聲","📷 拍一張")) compose.onAllNodesWithTag(t).assertCountEquals(0)
        compose.onNodeWithTag("todayGreeting").performScrollTo()
        fun shot(name:String) { compose.waitForIdle()
            val b=compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(ctx.filesDir,name).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) } }
        shot("today-quiet.png")
        tap("todayOpen")
        compose.waitUntil(5000) { compose.onAllNodesWithTag("todayBody").fetchSemanticsNodes().isEmpty() }   // 看回診準備 → 回診頁
    }
    /** 家庭平安（群組常駐模組）卡片接真群組：今天頁顯示「某某還沒回報平安」，點了進該群組的平安頁；不是成員打不開。 */
    @Test fun todayShowsFamilySafetyCard() {
        val now=System.currentTimeMillis()
        val s=V2Workspace(groups=listOf(V2Group(1,"Family",owner=2,members=setOf(1,2),expires=0),V2Group(2,"Other",owner=3,members=setOf(3),expires=0)))
            .updateSafety(1,1,SafetyAction.Invite(setOf(2)),now)                                      // 你邀請 Mina
            .updateSafety(1,2,SafetyAction.Accept(1),now)                                             // Mina 接受：你的平安分享給她、她的平安分享給你
        start(s)
        compose.waitUntil(5000) { compose.onAllNodesWithText("Mina 還沒回報平安").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("陪媽媽回診").assertCountEquals(1)                    // 平安卡不是急件，「今日最重要」維持範例
        tap("todayGroup1")
        compose.waitUntil(5000) { compose.onAllNodesWithTag("familyGroupBody").fetchSemanticsNodes().isNotEmpty() }   // 真群組的平安頁
        compose.onNodeWithTag("safetyStatus2").assertTextEquals("Mina 還沒回報平安")
        compose.onAllNodesWithTag("familyMember3").assertCountEquals(0)                          // 不是示範家庭
        Assert.assertFalse(com.example.wristai.ui.ActivityScreens.canOpenGroup(state(),1,2))      // 不是成員的群組
        Assert.assertTrue(com.example.wristai.ui.ActivityScreens.canOpenGroup(state(),1,1))
    }
    private fun switchTo(name:String) { tap("nav4");tap("切換模擬身分");tap(name) }
    private fun openSafety(index:Int=0) {
        tap("nav1")
        compose.onAllNodesWithTag("群組首頁")[index].performScrollTo().performClick(); compose.waitForIdle()
        tap("平安回報")
        compose.waitUntil(5000) { compose.onAllNodesWithTag("familyGroupBody").fetchSemanticsNodes().isNotEmpty() }
    }
    /** 第 2e 節第 4 步（第 4c 節）：A 邀請 B → B 只勾平安 → A 看得到平安、看不到健康 → B 撤回 → A 看不到；重開還在。 */
    @Test fun familyInviteConsentAndRevoke() {
        start(V2Workspace(groups=listOf(V2Group(1,"Family",owner=1,members=setOf(1,2,3),expires=0))))
        openSafety()
        compose.onNodeWithTag("safetyStatus2").assertTextEquals("未分享")
        tap("safetyInvite2")
        compose.onNodeWithTag("safetyPending2").assertExists()
        compose.onNodeWithTag("safetyStatus2").assertTextEquals("未分享")                          // 邀請不等於分享
        Assert.assertEquals(setOf(2),state().safety(1,1).invites[1])
        switchTo("Mina")
        openSafety()
        compose.onNodeWithText("Kai 邀請你當家人").assertExists()
        compose.onNodeWithTag("safetyStatus1").assertTextEquals("未分享")                          // 還沒接受：也看不到邀請人
        compose.onNodeWithTag("safetyKind1_SAFETY").assertTextContains("✓",substring=true)       // 平安預設勾
        compose.onNodeWithTag("safetyKind1_HEALTH_VITALS").assertTextEquals("血壓")               // 健康預設不勾
        tap("safetyAccept1")
        Assert.assertEquals(setOf(ShareKind.SAFETY),state().safety(1,2).shared(2,1))
        tap("safetyReport")
        compose.onNodeWithTag("safetyStatus1").assertTextEquals("Kai 還沒回報平安")             // 接受後邀請人的平安才分享給受邀者
        switchTo("Kai")
        openSafety()
        compose.onNodeWithTag("safetyStatus2").assertTextContains("Mina 已回報平安",substring=true)
        compose.onAllNodesWithTag("safetyShared2").assertCountEquals(0)                           // 沒勾的健康、位置看不到
        compose.onNodeWithTag("safetyStatus3").assertTextEquals("未分享")
        switchTo("Mina")
        openSafety()
        tap("safetyRevoke1")
        switchTo("Kai")
        openSafety()
        compose.onNodeWithTag("safetyStatus2").assertTextEquals("未分享")                         // 撤回後立刻看不到，含過去回報
        Assert.assertTrue(SafetyModule.watching(GroupView.of(state().groups.single()),state().safety(1,1),1).isEmpty())
    }
    /** 第 2e 節第 5 步：兩個群組的「平安回報」各開到自己的平安頁；不是成員打不開別的群組。 */
    @Test fun groupHomeOpensOwnSafetyPage() {
        start(V2Workspace(groups=listOf(V2Group(1,"Family",owner=1,members=setOf(1,2),expires=0),
            V2Group(5,"Work",owner=1,members=setOf(1,3),expires=0),V2Group(6,"Other",owner=4,members=setOf(4),expires=0))))
        openSafety(0)
        compose.onNodeWithText("Family").assertExists()
        compose.onAllNodesWithTag("safetyMember2").assertCountEquals(1)
        compose.onAllNodesWithTag("safetyMember3").assertCountEquals(0)
        openSafety(1)
        compose.onNodeWithText("Work").assertExists()
        compose.onAllNodesWithTag("safetyMember3").assertCountEquals(1)
        compose.onAllNodesWithTag("safetyMember2").assertCountEquals(0)
        Assert.assertFalse(ActivityScreens.canOpenGroup(state(),1,6))
    }
    /** W8：群主指派 Mina 管理者 → Mina 開「只有管理者能邀請」、移出 Jo → Lea 看不到移出與邀請 → 群主轉移給 Mina。 */
    @Test fun rolesManagePage() {
        start(V2Workspace(groups=listOf(V2Group(1,"Club",owner=1,members=setOf(1,2,3,4),expires=0,anyoneHosts=false))))
        fun manage() { tap("nav1"); tap("群組首頁"); tap("成員")
            tap(if(compose.onAllNodesWithTag("管理成員").fetchSemanticsNodes().isNotEmpty()) "管理成員" else "成員與角色") }
        manage()
        compose.onAllNodesWithTag("設為管理者")[0].performScrollTo().performClick(); compose.waitForIdle()   // Mina（第一個非群主）
        Assert.assertEquals(setOf(2),state().groups.single().admins)
        switchTo("Mina"); manage()
        compose.onNodeWithText("只有管理者能邀請").performScrollTo().performClick(); compose.waitForIdle()
        Assert.assertTrue(state().groups.single().adminsInvite)
        compose.onAllNodesWithTag("移出群組").assertCountEquals(2)                                // Jo、Lea；不能移出群主
        compose.onAllNodesWithTag("移出群組")[0].performScrollTo().performClick(); compose.waitForIdle()
        Assert.assertEquals(setOf(1,2,4),state().groups.single().members)
        switchTo("Lea"); manage()
        compose.onAllNodesWithTag("移出群組").assertCountEquals(0)
        compose.onAllNodesWithTag("邀請").assertCountEquals(0)                                     // 只有管理者能邀請
        compose.onAllNodesWithTag("設為管理者").assertCountEquals(0)
        switchTo("Kai"); manage()
        compose.onAllNodesWithTag("轉移群主")[0].performScrollTo().performClick(); compose.waitForIdle()
        Assert.assertEquals(2,state().groups.single().owner)
        Assert.assertEquals(state(),V2Workspace.decode(state().encode()))
    }
    /** W8 佈告欄：成員發文、刪自己的；群主置頂、刪別人的；成員看不到置頂與刪別人的按鈕。 */
    @Test fun groupBoardPostPinDelete() {
        start(V2Workspace(groups=listOf(V2Group(1,"Club",owner=1,members=setOf(1,2,3),expires=0))))
        fun board() { tap("nav1"); tap("群組首頁"); tap("📌 佈告欄") }
        switchTo("Mina"); board()
        input("佈告內容","週六改 8 點集合"); tap("發布佈告")
        Assert.assertEquals("週六改 8 點集合",state().posts(1,2).single().text)
        compose.onAllNodesWithTag("置頂").assertCountEquals(0)
        compose.onAllNodesWithTag("刪除").assertCountEquals(1)                                      // 自己的可刪
        switchTo("Jo"); board()
        compose.onAllNodesWithTag("刪除").assertCountEquals(0)                                      // 別人的不能刪
        switchTo("Kai"); board()
        tap("置頂")
        Assert.assertTrue(state().posts(1,1).single().pinned)
        tap("刪除")
        Assert.assertTrue(state().posts(1,1).isEmpty())
    }
    /** 主題：內建切換（選擇鈕、功能鈕跟著變）、貼上 JSON 匯入、錯的檔不收、重開還在、移除；最後還原藍鵲紙本。 */
    @Test fun themeSwitchImportAndRemove() {
        val ctx=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        ctx.getSharedPreferences("v2-look",0).edit().clear().commit()
        try {
            start()
            tap("nav4"); tap("外觀主題")
            tap("theme_taiwan")
            Assert.assertEquals("taiwan",com.example.wristai.ui.V2Look.key)
            Assert.assertTrue(com.example.wristai.ui.V2Look.t.dark)
            input("貼上主題 JSON","""{"id":"bad id","name":"X"}""")
            tap("匯入貼上的主題")
            Assert.assertTrue(com.example.wristai.ui.V2Look.custom.isEmpty())
            compose.onNodeWithText("主題代號只能用小寫英文、數字、- 或 _",substring=true).assertExists()
            input("貼上主題 JSON","""{"format":1,"id":"sakura","name":"櫻花","base":"ink","colors":{"sel":"#C2185B","action":"#C2185B"},"pillRadius":-1,"art":"none"}""")
            tap("匯入貼上的主題")
            Assert.assertEquals("sakura",com.example.wristai.ui.V2Look.key)
            val t=com.example.wristai.ui.V2Look.t
            Assert.assertEquals(androidx.compose.ui.graphics.Color(0xFFC2185B),t.sel)
            Assert.assertTrue(t.serif)                                                                // 照底稿水墨
            Assert.assertNull(t.art)
            com.example.wristai.ui.V2Look.key="paper"; com.example.wristai.ui.V2Look.custom=emptyList()
            com.example.wristai.ui.V2Look.load(ctx)                                                   // 重開還在
            Assert.assertEquals("sakura",com.example.wristai.ui.V2Look.key)
            Assert.assertEquals(1,com.example.wristai.ui.V2Look.custom.size)
            tap("移除「櫻花」")
            Assert.assertEquals("paper",com.example.wristai.ui.V2Look.key)
            Assert.assertTrue(com.example.wristai.ui.V2Look.custom.isEmpty())
        } finally {
            ctx.getSharedPreferences("v2-look",0).edit().clear().commit()
            com.example.wristai.ui.V2Look.key="paper"; com.example.wristai.ui.V2Look.custom=emptyList()
        }
    }
    @Test fun joinCodeOnlyFiltersPendingInvitations() {
        start(club)
        tap("nav4");tap("切換模擬身分");tap("Mina")
        tap("nav1");tap("加入群組");tap("輸入邀請碼")
        input("inviteCode","999")
        compose.onNodeWithTag("確認加入").assertDoesNotExist()
        input("inviteCode",club.groups.single().id.toString())
        compose.waitUntil(5000) { compose.onAllNodesWithTag("拒絕").fetchSemanticsNodes().isNotEmpty() }   // 整批跑時重組較慢
        tap("拒絕")
        compose.waitUntil(5000) { state().groups.single().invited.isEmpty() }
        Assert.assertEquals(setOf(1),state().groups.single().members)
    }
    @Test fun launchDraftBelongsToGroupAndActor() {
        start(club)
        tap("nav1");tap("群組首頁");tap("發起活動")
        tap("🥾 登山健行");tap("裝備清單");tap("指定成員");tap("先存草稿")
        val draft=state().launchDrafts.getValue("1/"+club.groups.single().id)
        Assert.assertEquals("hike",draft.module)
        Assert.assertFalse(2 in draft.modules)
        Assert.assertEquals(1,draft.scope)
        Assert.assertTrue(state().events.isEmpty())
    }
    @Test fun familyReportIsScopedAndSurvivesReopening(){
        start()
        tap("nav1");tap("我們這一家");tap("平安回報")
        compose.onNodeWithTag("familySwitch5").performClick()
        tap("🕊 我平安回報")
        compose.onNodeWithText("✓ 全家平安").assertExists()
        Assert.assertNotNull(state().familySampleReportTime(1))
        Assert.assertNull(state().familySampleReportTime(2))
        tap("‹ 活動詳情")
        tap("查看活動詳情 ›");tap("🏠 開啟家人平安頁")
        compose.onNodeWithText("✓ 全家平安").assertExists()
    }

    @Test fun careQueueChecklistAndPrivacy() {
        start()
        tap("nav1");tap("我們這一家");tap("查看活動詳情 ›")
        tap("🏥 回診");tap("🏥 開啟回診照顧頁")
        repeat(2){tap("🔄 更新叫號")}
        compose.onNodeWithText("快輪到了").assertExists()
        tap("血壓紀錄本");tap("回診單")
        compose.onNodeWithText("已勾 4／4 · 都帶齊了").assertExists()
        tap("＋ 加一個問題");tap("🎙 語音記錄醫囑")
        compose.onNodeWithTag("群組").performClick()
        tap("🔄 更新叫號")
        compose.onNodeWithText("準備領藥").assertExists()
        tap("📋 醫囑同步家庭群")
        compose.onNodeWithText("健康資料不自動公開",substring=true).assertExists()
        compose.onNodeWithTag("單人").performClick()
        compose.onNodeWithText("最近睡眠比較淺，跟藥有關嗎？").assertExists()
    }

    @Test fun dinnerVotesDietPaymentAndCheckIn() {
        start()
        tap("nav1");tap("我們這一家");tap("查看活動詳情 ›")
        tap("🍲 聚餐");tap("🍲 開啟聚餐深度頁")
        tap("清蒸鱸魚");tap("蒜泥白肉")
        compose.onNodeWithText("每人最多投 2 道",substring=true).assertExists()
        tap("少鹽");tap("我已付給小芬");tap("記入我的飲食");tap("📸 拍照打卡")
        compose.onNodeWithText("共 3 張",substring=true).assertExists()
        compose.onNodeWithTag("群組").performClick()
        compose.onNodeWithText("已付 6／8 人",substring=true).assertExists()
        compose.onNodeWithText("不吃辣、少鹽").assertExists()
        compose.onNodeWithTag("單人").performClick()
        compose.onNodeWithTag("✓ 已記入飲食").assertExists()
    }

    @Test fun golfRecordsAndSwitchesFlights() {
        start()
        tap("nav1");tap("我們這一家");tap("查看活動詳情 ›")
        tap("⛳ 高爾夫");tap("⛳ 開啟高爾夫記分卡")
        tap("這一洞桿數＋");tap("推桿數−");tap("開球上球道");tap("標準桿上果嶺")
        tap("✓ 記錄這一洞")
        compose.onNodeWithText("第 8 洞 5 桿（柏忌）",substring=true).assertExists()
        tap("👥 看小組排行")
        tap("golfFlight3")
        compose.onNodeWithText("D 組成員").assertExists()
        compose.onNodeWithTag("單人").performClick()
        compose.onNodeWithText("Par 4 · 430 碼 · 差點指數 13").assertExists()
    }

    @Test fun doublesServiceRotationAndReset() {
        start()
        tap("nav1");tap("我們這一家");tap("查看活動詳情 ›")
        tap("🏸 羽球");tap("🏸 開啟羽球記分板")
        tap("＋1 我方得分")
        compose.onNodeWithText("18 : 15").assertExists()
        compose.onNodeWithTag("群組").performClick()
        compose.onNodeWithText("第 2 局 18 : 15 · 小芬發球").assertExists()
        tap("🔄 下一輪輪替")
        compose.onNodeWithText("下一輪：建宏、志明上場").assertExists()
        compose.onNodeWithTag("單人").performClick()
        repeat(3){tap("＋1 我方得分")}
        compose.onNodeWithText("比賽結束").assertExists()
        tap("⏹ 結束今晚");tap("↺ 重新示範")
        compose.onNodeWithText("17 : 15").assertExists()
    }

    @Test fun hikeRestAndSummitGuard() {
        start()
        tap("nav1");tap("我們這一家");tap("查看活動詳情 ›")
        tap("🥾 登山");tap("🥾 開啟登山儀表");tap("⏸ 休息一下")
        tap("🚩 攻頂打卡")
        compose.onNodeWithText("還沒到主峰",substring=true).assertExists()
        compose.onNodeWithTag("群組").performClick()
        compose.onNodeWithText("8 人分布").assertExists()
        compose.onNodeWithText("300m 私下提醒線").assertExists()
        compose.onNodeWithTag("單人").performClick()
        tap("▶ 繼續走")
        compose.onNodeWithTag("⏸ 休息一下").assertExists()
    }
    @Test fun rideSwitchAndHideHeart() {
        start()
        tap("nav1");tap("我們這一家");tap("查看活動詳情 ›")
        tap("🚴 騎乘");tap("🚴 開啟騎乘儀表")
        tap("⏸ 暫停")
        compose.onNodeWithTag("群組").performClick()
        compose.onNodeWithTag("rideHeart2").assertExists()
        tap("分享我的心率給全組")
        compose.onNodeWithTag("rideHeart2").assertDoesNotExist()
        compose.onNodeWithText("5 人分布").assertExists()
        compose.onNodeWithTag("單人").performClick()
        compose.onNodeWithTag("▶ 繼續").assertExists()
        compose.onNodeWithTag("群組").performClick()
        compose.onNodeWithTag("rideHeart2").assertDoesNotExist()
        compose.onNodeWithTag("單人").performClick()
        tap("⏹ 結束");tap("⏹ 結束")
        compose.onNodeWithText("已結束").assertExists()
        tap("‹ 活動詳情")
        compose.onNodeWithTag("🚴 開啟騎乘儀表").assertExists()
    }
    @Test fun activitySamplesKeepIndependentChoices() {
        start()
        tap("nav1");tap("我們這一家");tap("查看活動詳情 ›")
        tap("請假");tap("水果一盒");tap("火鍋")
        tap("🥾 登山")
        compose.onNodeWithTag("水果一盒").assertDoesNotExist()
        for(tag in listOf("🚴 騎乘","🏸 羽球","⛳ 高爾夫","🍲 聚餐","🏥 回診","🍲 聚會")) tap(tag)
        compose.onNodeWithText("你已請假；候補會依序遞補，大D 私下通知遞補者。").assertExists()
        compose.onNodeWithText("✓ 你投了「火鍋」，截止前可以改投。").assertExists()
        Assert.assertTrue(state().events.isEmpty())
    }
    @Test fun groupHomeSeparatesSampleAndLocalMembers() {
        start(club)
        tap("nav1");tap("群組首頁")
        compose.onNodeWithText("Club").assertExists()
        compose.onNodeWithText("週日晚餐 · 阿嬤家").assertDoesNotExist()
        tap("成員")
        compose.onNodeWithTag("管理成員").assertExists()
        tap("管理");tap("對話")
        compose.onNodeWithTag("訊息").assertExists()
    }
    @Test fun groupsSearchAndConfirm() {
        start()
        tap("nav1")
        input("contactSearch","羽球")
        compose.onNodeWithText("週三羽球夜").assertExists()
        compose.onNodeWithText("我們這一家").assertDoesNotExist()
        input("contactSearch","")
        tap("確認出席")
        Assert.assertEquals(setOf(1),state().hikingConfirmed)
        tap("今天")
        tap("nav1")
        compose.onNodeWithText("✓ 已確認出席").assertExists()
    }
    @Test fun suggestionsPersistAndSnooze() {
        start()
        tap("建議")
        tap("要你確認")
        compose.onNodeWithTag("suggestCard0").assertDoesNotExist()
        tap("suggest-1-3")
        Assert.assertEquals(7,state().remaining(1))
        tap("suggest-1-2")
        Assert.assertEquals(6,state().remaining(1))
        tap("全部")
        tap("suggest-0-2")
        Assert.assertEquals(5,state().remaining(1))
        tap("今天");tap("建議")
        compose.onNodeWithTag("suggest-0-2").assertDoesNotExist()
    }
    @Test fun boardFilterAndLike() {
        start()
        tap("佈告")
        tap("登山團")
        compose.onNodeWithTag("post0").assertDoesNotExist()
        tap("post-2-0")
        Assert.assertEquals(setOf(2),state().likes[1])
        tap("post-2-0")
        Assert.assertTrue(state().likes[1].orEmpty().isEmpty())
        tap("全部群組")
        compose.onNodeWithTag("post0").assertExists()
    }
    @Test fun todayActions() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        val routes=mutableListOf<String>()
        compose.setContent {com.example.wristai.ui.V2Today { routes.add(it) }}
        for(label in listOf("說話記錄","拍照打卡","錄音報告","即時翻譯")) {
            tap("nav2")
            compose.onNodeWithTag(label).performClick()
            compose.waitForIdle()
        }
        Assert.assertEquals(listOf("say","photo","record","translate"),routes)
    }
    private fun selectMessage(id:Int){
        compose.onNodeWithTag("thread").performScrollToKey(id)
        compose.onNodeWithTag("bubble$id").performClick()
        compose.waitForIdle()
    }

    @Test fun roomBubblesAndFixedInput(){
        val base=V2Workspace().friend(1,2,false).friend(2,1,true)
        val room=base.directRoom(1,2)
        val saved=base.send(2,room,"你甘有閒？").send(1,room,"有，下午三點見！",reply=1)
            .send(2,room,"好，我會帶水果。")
        start(saved)
        tap("nav1");tap("對話");tap("Mina")
        compose.waitUntil(6000){compose.onAllNodesWithTag("translation1",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        val other=compose.onNodeWithTag("bubble1").fetchSemanticsNode().boundsInRoot
        val me=compose.onNodeWithTag("bubble2").fetchSemanticsNode().boundsInRoot
        Assert.assertTrue(other.left<me.left && me.right>other.right && me.top>other.top)
        val y=compose.onNodeWithTag("訊息").fetchSemanticsNode().boundsInRoot.top
        java.io.File(ctx.filesDir,"conversation-active.png").outputStream().use{
            compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
        }
        val remote=V2Store({prefs.getString("workspace",null)},{prefs.edit().putString("workspace",it).commit()})
        val before=remote.load()
        remote.save(before,(1..32).fold(before){s,i->s.send(2,room,"Mina $i")})
        compose.waitUntil(6000){compose.onAllNodesWithText("Mina 32").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithTag("thread").performScrollToKey(1)
        compose.onNodeWithTag("bubble1").assertIsDisplayed()
        val latest=remote.load()
        remote.save(latest,latest.send(2,room,"Mina 33"))
        compose.waitForIdle()
        Assert.assertEquals(1,remote.load().conversations(1).single().unread)
        compose.onNodeWithTag("bubble1").assertIsDisplayed()
        Assert.assertEquals(y,compose.onNodeWithTag("訊息").fetchSemanticsNode().boundsInRoot.top,1f)
        compose.waitUntil(6000){compose.onAllNodesWithText("↓ 1",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        java.io.File(ctx.filesDir,"conversation-unread.png").outputStream().use{
            compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
        }
        compose.onNodeWithTag("latest").performClick()
        compose.onNodeWithText("Mina 33").assertIsDisplayed()
        compose.waitUntil(6000){remote.load().conversations(1).single().unread==0}
        compose.onNodeWithTag("thread").performScrollToKey(1)
        input("訊息","newest");tap("傳送")
        compose.waitUntil(6000){compose.onAllNodesWithText("newest").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("newest").assertIsDisplayed()
        compose.waitUntil(6000){remote.load().conversations(1).single().unread==0}
    }

    private fun callTap(tag:String){
        compose.onNodeWithTag(tag,useUnmergedTree=true).performClick()
        compose.waitForIdle()
    }

    @Test fun groupVideoControls(){
        start(V2Workspace(groups=listOf(V2Group(1,"Family",owner=1,members=setOf(1,2,3),expires=0))))
        tap("nav1");tap("對話");tap("Family")
        input("訊息","draft")
        callTap("視訊通話")
        listOf(1,2,3).forEach{compose.onNodeWithTag("tile$it").assertIsDisplayed()}
        compose.onNodeWithTag("tile4").assertDoesNotExist()
        callTap("mute");callTap("camera")
        compose.onNodeWithText("鏡頭已關閉").assertIsDisplayed()
        checkBars(false)
        compose.onNodeWithTag("nav1").assertDoesNotExist()
        val height=compose.onNodeWithTag("tile2").fetchSemanticsNode().boundsInRoot.height
        callTap("tile2")
        Assert.assertTrue(compose.onNodeWithTag("tile2").fetchSemanticsNode().boundsInRoot.height>height)
        compose.onNodeWithTag("tile1").assertDoesNotExist()
        callTap("tile2")
        compose.onNodeWithTag("tile1").assertIsDisplayed()
        callTap("切換語音")
        compose.onNodeWithTag("participant3").assertIsDisplayed()
        compose.onNodeWithText("已靜音").assertIsDisplayed()
        callTap("切換視訊")
        compose.onNodeWithText("鏡頭已關閉").assertIsDisplayed()
        callTap("hangup")
        compose.onNodeWithText("draft").assertIsDisplayed()
    }

    @Test fun isolatedLegacyRecognitionRounds(){
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        val before=LiveCaptions.state.value
        val engine=CaptionEngine(true)
        try{
            val first=compose.runOnIdle{
                Assert.assertTrue(engine.startSimulation(ctx,"zh-TW","en"))
                checkNotNull(engine.simulatedListener)
            }
            compose.runOnIdle{
                first.onPartialResults(recognitionText("下午見"))
                Assert.assertTrue(engine.state.value.lines.single().partial)
            }
            compose.waitUntil(4000){engine.state.value.lines.singleOrNull()?.partial==false}
            compose.runOnIdle{
                first.onResults(recognitionText("下午見"))
                Assert.assertEquals(1,engine.state.value.lines.size)
            }
            compose.waitUntil(3000){compose.runOnIdle{engine.simulatedListener!=null && first!==engine.simulatedListener}}
            val retry=compose.runOnIdle{
                first.onResults(recognitionText("過期結果"))
                Assert.assertEquals("下午見",engine.state.value.lines.single().original)
                checkNotNull(engine.simulatedListener).also{it.onError(android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY)}
            }
            compose.waitUntil(3000){compose.runOnIdle{engine.simulatedListener!=null && retry!==engine.simulatedListener}}
            compose.runOnIdle{
                val next=checkNotNull(engine.simulatedListener)
                next.onPartialResults(recognitionText("明天"))
                next.onResults(recognitionText("明天見"))
                Assert.assertEquals(listOf("下午見","明天見"),engine.state.value.lines.map{it.original})
                engine.stopInput(LiveCaptions.Input.REMOTE_TALK)
                next.onResults(recognitionText("已掛斷"))
                Assert.assertFalse(engine.state.value.running)
                Assert.assertEquals(2,engine.state.value.lines.size)
                Assert.assertEquals(before,LiveCaptions.state.value)
            }
        }finally{compose.runOnIdle{engine.disposeSimulation()}}
    }

    @Test fun isolatedPcmDoesNotRequestMic(){
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        Assume.assumeTrue(ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
        compose.runOnIdle{
            val engine=CaptionEngine(true)
            try{
                Assert.assertFalse(engine.startSimulation(ctx,"en-US","zh",pcm=true))
                Assert.assertNull(engine.simulatedListener)
                Assert.assertFalse(engine.state.value.running)
            }finally{engine.disposeSimulation()}
        }
        val base=V2Workspace().friend(1,2,false).friend(2,1,true)
        val peer=V2SyntheticAudio(base.directRoom(1,2),2,"en-US",kotlinx.coroutines.flow.flowOf(ByteArray(3200)))
        start(base,audio=peer)
        tap("nav1");tap("好友");tap("direct2");callTap("視訊通話")
        compose.onNodeWithText("離線語音辨識無法使用").assertIsDisplayed()
        compose.onNodeWithTag("captions").assertDoesNotExist()
        callTap("hangup")
    }

    @Test fun splitCallPreference() {
        val settings = ctx.getSharedPreferences("v2-translate", 0)
        settings.edit().putBoolean("callSplit", true).putBoolean("callBoth", true).putBoolean("callAuto", true).commit()
        try {
            start(V2Workspace(groups=listOf(V2Group(1,"Family",owner=1,members=setOf(1,2),expires=0))))
            tap("nav1");tap("對話");tap("Family");callTap("視訊通話")
            compose.waitUntil(10000) { compose.onAllNodesWithTag("captionSplit").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("original").assertIsDisplayed()
            compose.onNodeWithTag("translated").assertIsDisplayed()
            callTap("切換語音")
            compose.onNodeWithTag("captionSplit").assertDoesNotExist()
        } finally {
            settings.edit().remove("callSplit").remove("callBoth").remove("callAuto").commit()
        }
    }

    @Test fun bilingualCallCaptions(){
        start(V2Workspace(groups=listOf(V2Group(1,"Family",owner=1,members=setOf(1,2,3),expires=0))))
        tap("nav1");tap("對話");tap("Family");callTap("視訊通話")
        compose.waitUntil(4000){compose.onAllNodesWithText("你有空嗎？").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithTag("captionSpeaker").assertTextEquals("Mina")
        compose.onNodeWithTag("original").assertTextEquals("你甘有閒？")
        compose.onNodeWithTag("translated").assertTextEquals("你有空嗎？")
        val height=compose.onNodeWithTag("original").fetchSemanticsNode().boundsInRoot.height
        callTap("captionSize")
        Assert.assertTrue(compose.onNodeWithTag("original").fetchSemanticsNode().boundsInRoot.height>height)
        callTap("captionMode")
        compose.onNodeWithTag("translated").assertDoesNotExist()
        callTap("captionMode");callTap("切換語音")
        compose.onNodeWithTag("original").assertDoesNotExist()
        compose.onNodeWithTag("translated").assertIsDisplayed()
        callTap("captionOff")
        compose.onNodeWithTag("captions").assertDoesNotExist()
        callTap("縮小");callTap("resumeCall");callTap("開啟字幕")
        compose.onNodeWithTag("original").assertDoesNotExist()
        callTap("captionMode")
        compose.waitUntil(8000){compose.onAllNodesWithText("下午三點見。").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithTag("captionSpeaker").assertTextEquals("Jo")
        compose.onNodeWithTag("original").assertTextEquals("下午三點見。")
        callTap("hangup")
    }

    @Test fun sixPersonPreviewCall(){
        start()
        tap("nav1");tap("對話");tap("📹")
        listOf(1,-12,-13,-14,-16,-10).forEach{compose.onNodeWithTag("tile$it").assertIsDisplayed()}
        callTap("切換語音")
        compose.onNodeWithTag("participant-10").assertIsDisplayed()
        callTap("hangup")
    }

    @Test fun friendVoiceCall(){
        start(V2Workspace().friend(1,2,false).friend(2,1,true))
        tap("nav1");tap("好友")
        compose.onNode(hasTestTag("📞") and hasAnyAncestor(hasTestTag("direct2")),useUnmergedTree=true).performClick()
        checkBars(false)
        compose.onNodeWithTag("nav1").assertDoesNotExist()
        compose.onNodeWithTag("participant2").assertIsDisplayed()
        compose.onNodeWithTag("participant3").assertDoesNotExist()
        callTap("mute");callTap("speaker");callTap("縮小")
        compose.onNodeWithTag("direct2").assertExists()
        checkBars(true)
        callTap("resumeCall")
        checkBars(false)
        compose.onNodeWithText("已靜音").assertIsDisplayed()
        compose.onNodeWithText("關閉擴音").assertIsDisplayed()
        callTap("切換視訊")
        compose.onNodeWithTag("tile2").assertIsDisplayed()
        compose.onNodeWithTag("tile1").assertIsDisplayed()
        callTap("hangup")
        checkBars(true)
        compose.onNodeWithTag("resumeCall").assertDoesNotExist()
        compose.onNodeWithTag("direct2").assertExists()
    }

    @Test fun roomDraftAndQuoteNavigation(){
        val base=V2Workspace().friend(1,2,false).friend(2,1,true).friend(1,3,false).friend(3,1,true)
        val room=base.directRoom(1,2)
        val history=(1..30).fold(base){s,i->s.send(2,room,"line $i")}
        start(history.send(1,room,"response",reply=1))
        tap("nav1");tap("好友");tap("direct2")
        compose.onNodeWithTag("quote31",useUnmergedTree=true).performClick()
        compose.onNodeWithTag("bubble1").assertIsDisplayed()
        input("訊息","draft Mina")
        fun leave(){compose.onNodeWithTag("返回").performClick();compose.waitForIdle()}
        leave();tap("direct3")
        compose.onNodeWithText("draft Mina").assertDoesNotExist()
        input("訊息","another draft")
        leave();tap("direct2")
        compose.onNodeWithText("draft Mina").assertIsDisplayed()
        tap("傳送");leave();tap("direct2")
        compose.onNodeWithTag("訊息").assert(
            SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.EditableText,androidx.compose.ui.text.AnnotatedString("")))
        Assert.assertEquals(1,state().messages.count{it.text=="draft Mina"})
    }

    /** 草稿關掉 App 再開也還在：輸入後用新的 SavedChatDrafts 從設定檔讀回（＝重開）；先放進設定檔的草稿，打開對話時帶出來；送出後設定檔清掉。 */
    @Test fun roomDraftSurvivesRestart(){
        val base=V2Workspace().friend(1,2,false).friend(2,1,true).friend(1,3,false).friend(3,1,true)
        val r2=base.directRoom(1,2); val r3=base.directRoom(1,3)
        prefs.edit().putString(com.example.wristai.ui.SavedChatDrafts.name(1 to r3),"saved before restart").commit()
        start(base)
        tap("nav1");tap("好友");tap("direct2")
        input("訊息","typed then closed")
        compose.waitForIdle()
        val reopened=com.example.wristai.ui.SavedChatDrafts(ctx.getSharedPreferences(storage,0))
        Assert.assertEquals("typed then closed",reopened[1 to r2])
        Assert.assertEquals("saved before restart",reopened[1 to r3])
        compose.onNodeWithTag("返回").performClick();compose.waitForIdle()
        tap("direct3")
        compose.onNodeWithText("saved before restart").assertIsDisplayed()
        tap("傳送")
        compose.waitForIdle()
        Assert.assertNull(prefs.getString(com.example.wristai.ui.SavedChatDrafts.name(1 to r3),null))
    }

    @Test fun chatPhotoReopensAndRecalls(){
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        val image=java.io.File(ctx.cacheDir,"v2-photo-test.png")
        val bitmap=android.graphics.Bitmap.createBitmap(96,64,android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.BLUE)
        image.outputStream().use{bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
        bitmap.recycle()
        val registry=object:androidx.activity.result.ActivityResultRegistryOwner {
            override val activityResultRegistry=object:androidx.activity.result.ActivityResultRegistry(){
                override fun <I,O> onLaunch(requestCode:Int,contract:androidx.activity.result.contract.ActivityResultContract<I,O>,
                    input:I,options:androidx.core.app.ActivityOptionsCompat?){
                    Assert.assertEquals("image/*",input)
                    // The real picker returns after the initiating frame has finished.
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        dispatchResult(requestCode,android.app.Activity.RESULT_OK,android.content.Intent().setData(android.net.Uri.fromFile(image)))
                    }
                }
            }
        }
        val ws=V2Workspace().friend(1,2,false).friend(2,1,true)
        prefs.edit().putString("workspace",ws.encode()).commit()
        compose.setContent{
            CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides registry){
                Box(Modifier.safeDrawingPadding()){V2Shell(storage){_,_->error("Unexpected legacy route")}}
            }
        }
        tap("nav1");tap("對話");tap("Mina")
        compose.onNodeWithTag("傳照片").performClick()
        compose.waitForIdle()
        compose.waitUntil(6000){compose.onAllNodesWithTag("傳送").fetchSemanticsNodes().isNotEmpty()}
        Assert.assertTrue(state().messages.isEmpty())
        tap("傳送")
        val id=state().messages.single().id
        Assert.assertNotNull(state().messages.single().imageId)
        switchTo("Mina");tap("nav1");tap("對話");tap("Kai")
        compose.waitUntil(5000){compose.onAllNodesWithContentDescription("照片").fetchSemanticsNodes().isNotEmpty()}
        switchTo("Kai");tap("nav1");tap("對話");tap("Mina")
        compose.onNodeWithTag("photo$id").performClick()
        compose.waitUntil(5000){compose.onAllNodesWithContentDescription("照片").fetchSemanticsNodes().size>=2}
        compose.onNodeWithTag("closePhoto").performClick()
        tap("收回")
        Assert.assertNull(state().messages.single().imageId)
        compose.onNodeWithTag("photo$id").assertDoesNotExist()
    }

    @Test fun openDirectRoomReceivesAndReadsNewMessages(){
        start(V2Workspace().friend(1,2,false).friend(2,1,true))
        tap("nav1");tap("對話");tap("Mina")
        val remote=V2Store({prefs.getString("workspace",null)},{prefs.edit().putString("workspace",it).commit()})
        val base=remote.load()
        val room=base.directRoom(2,1)
        remote.save(base,base.send(2,room,"Incoming"))
        compose.waitUntil(6000){compose.onAllNodesWithText("Incoming").fetchSemanticsNodes().isNotEmpty()}
        compose.waitUntil(6000){remote.load().conversations(1).single().unread==0}
        selectMessage(state().messages.last().id);tap("回覆")
        val received=remote.load()
        remote.save(received,received.recall(2,room,received.messages.single().id))
        compose.waitUntil(6000){compose.onAllNodesWithTag("取消回覆").fetchSemanticsNodes().isEmpty()}
        compose.onNodeWithText("Incoming").assertDoesNotExist()
        input("訊息","ok");tap("傳送")
        Assert.assertNull(remote.load().messages.last().reply)
    }

    @Test fun chatEngineReopensAndTranslatesTaigi(){
        start(V2Workspace().friend(1,2,false).friend(2,1,true))
        tap("nav1");tap("好友");tap("direct2")
        input("訊息","你甘有閒？");tap("傳送")
        val sent=state().messages.single()
        Assert.assertEquals("nan-TW",sent.language)
        Assert.assertFalse(sent.client.isNullOrEmpty())
        switchTo("Mina");tap("nav1");tap("對話");tap("Kai")
        fun verify(){
            compose.waitUntil(5000){compose.onAllNodesWithTag("translation"+sent.id,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithTag("translation"+sent.id,useUnmergedTree=true).assertTextEquals("你有空嗎？")
            compose.onNodeWithText("你甘有閒？").assertExists()
        }
        verify()
        tap("nav1");tap("Kai")
        verify()
        switchTo("Kai");tap("nav1");tap("對話");tap("Mina");selectMessage(state().messages.first().id);tap("收回")
        switchTo("Mina");tap("nav1");tap("對話");tap("Kai")
        compose.onNodeWithText("你有空嗎？").assertDoesNotExist()
        compose.onNodeWithText("你甘有閒？").assertDoesNotExist()
        compose.onNodeWithText("已收回").assertExists()
    }

    @Test fun directChatAcrossActorsAndSearch(){
        start(V2Workspace().friend(1,2,false).friend(2,1,true))
        tap("nav1");tap("好友");tap("direct2")
        input("訊息","Hello Mina");tap("傳送")
        val id=state().directRoom(1,2)
        Assert.assertEquals(1,state().conversations(2).single().unread)
        switchTo("Mina");tap("nav1");tap("對話")
        input("contactSearch","Hello");tap("Kai")
        compose.onNodeWithText("Hello Mina").assertExists()
        selectMessage(state().messages.single().id)
        compose.onNodeWithTag("收回").assertDoesNotExist()
        selectMessage(state().messages.single().id)
        Assert.assertEquals(0,state().conversations(2).single().unread)
        selectMessage(state().messages.last().id);tap("回覆");input("訊息","Hello Kai");tap("傳送")
        Assert.assertEquals(state().chat(1,id).first().id,state().chat(1,id).last().reply)
        switchTo("Kai");tap("nav1");tap("對話");tap("Mina")
        compose.onNodeWithText("Hello Kai").assertExists()
        selectMessage(state().messages.first().id);tap("收回")
        Assert.assertTrue(state().chat(2,id).first().recalled)
        Assert.assertTrue(state().groups.isEmpty())
        switchTo("Jo");tap("nav1");tap("對話")
        compose.onNodeWithText("Hello Kai").assertDoesNotExist()
        Assert.assertFalse(state().canChat(3,id))
    }

    @Test fun chatReplyAndRecall() {
        start(club)
        tap("nav1");tap("對話");tap("Club")
        input("訊息","First");tap("傳送");selectMessage(state().messages.last().id);tap("回覆")
        input("訊息","Second");tap("傳送")
        Assert.assertEquals(state().messages.first().id,state().messages.last().reply)
        selectMessage(state().messages.first().id);tap("收回")
        compose.waitForIdle()
        Assert.assertTrue(state().messages.first().recalled)
    }
    /** 貼圖格：5 張（兩列）→ 啟用 → 群組對話開貼圖 → 從格子送出 → 用另一張回覆 → 收回，畫面與資料都對；最後刪掉測試貼圖包。 */
    @Test fun chatStickerGridSendReplyRecall() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        val dir=java.io.File(ctx.cacheDir,"v2-sticker-grid").apply {mkdirs()}
        val colors=listOf(android.graphics.Color.RED,android.graphics.Color.GREEN,android.graphics.Color.BLUE,android.graphics.Color.YELLOW,android.graphics.Color.MAGENTA)
        val uris=colors.mapIndexed { i,c ->
            val f=java.io.File(dir,"s$i.png")
            val b=android.graphics.Bitmap.createBitmap(64,64,android.graphics.Bitmap.Config.ARGB_8888).apply {eraseColor(c)}
            f.outputStream().use {b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
            android.net.Uri.fromFile(f)
        }
        val labels=listOf("收到","謝謝","讚","好喔","晚安")
        var draft=StickerDrafts.importImages(ctx,uris,"測試貼圖")
        draft=StickerDrafts.edit(ctx,draft.id,"測試貼圖",draft.images.mapIndexed { i,f -> f.name to labels[i] })
        try {
            start(club.activate(1,draft.id))
            tap("nav1");tap("對話");tap("Club")
            Assert.assertTrue(compose.onAllNodesWithTag("貼圖:收到").fetchSemanticsNodes().isEmpty())     // 沒打開就沒有格子
            tap("顯示貼圖")
            labels.forEach { compose.onNodeWithTag("貼圖:$it").assertExists() }
            val top={l:String -> compose.onNodeWithTag("貼圖:$l").fetchSemanticsNode().boundsInRoot.top}
            Assert.assertEquals(top("收到"),top("好喔"),0.5f)                                           // 前 4 張同一列
            Assert.assertTrue(top("晚安")>top("收到"))                                                  // 第 5 張換到下一列
            compose.onNodeWithTag("貼圖:晚安").performScrollTo(); compose.waitForIdle()
            val shot=compose.onRoot().captureToImage().asAndroidBitmap()                                // 樣張 files/sticker-grid.png
            java.io.File(ctx.filesDir,"sticker-grid.png").outputStream().use {shot.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
            tap("貼圖:謝謝")
            val sent=state().messages.last()
            Assert.assertEquals(V2Sticker(draft.id,draft.images[1].name,"謝謝"),sent.sticker)
            Assert.assertTrue(compose.onAllNodesWithTag("貼圖:收到").fetchSemanticsNodes().isEmpty())     // 送出後收起
            compose.onNodeWithContentDescription("謝謝").assertExists()                                  // 對話裡看到貼圖
            selectMessage(state().messages.last().id);tap("回覆");tap("顯示貼圖");tap("貼圖:晚安")
            Assert.assertEquals(sent.id,state().messages.last().reply)
            Assert.assertEquals("晚安",state().messages.last().sticker?.label)
            selectMessage(state().messages.first().id);tap("收回")                        // 收回第一張
            compose.waitForIdle()
            val recalled=state().messages.first {it.id==sent.id}
            Assert.assertTrue(recalled.recalled); Assert.assertNull(recalled.sticker)
            compose.onNodeWithContentDescription("謝謝").assertDoesNotExist()
            compose.onAllNodesWithText("已收回",substring=true).onFirst().assertExists()
        } finally { StickerDrafts.remove(ctx,draft.id); dir.deleteRecursively() }
    }
    @Test fun mapPanZoomReset() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        val time=System.currentTimeMillis()
        val points=listOf(LiveMapPoint("1","Kai",25.0,121.0,time,time+60000))
        compose.setContent {
            com.example.wristai.ui.GroupLiveMap(points,false,{})
        }
        compose.waitUntil(8000) { compose.onAllNodesWithTag("mapCanvas").fetchSemanticsNodes().isNotEmpty() }
        tap("zoomOut")
        compose.onNodeWithTag("fitMap").assertTextContains("16",substring=true)
        compose.onNodeWithTag("mapCanvas").performTouchInput { swipeLeft() }
        tap("fitMap")
        compose.onNodeWithTag("fitMap").assertTextContains("17",substring=true)
    }
    @Test fun joinDinnerVoteBoardRecord() {
        start()
        tap("nav1");tap("建立群組");tap("登山健行");tap("建立完成，看群組首頁");input("群組名稱","Club");tap("下一步")
        compose.onNodeWithText("Mina").performClick()
        tap("下一步");tap("完成建群")
        Assert.assertEquals(setOf(0,1),state().groups.single().pinnedTemplates)
        Assert.assertEquals(setOf(2),state().groups.single().invited)
        tap("nav4");tap("切換模擬身分");tap("Mina")
        tap("nav1");tap("加入群組");tap("確認加入");tap("發起活動");tap("發布活動")
        input("活動名稱","Lunch");input("集合點","Park");tap("建立活動")
        tap("報名");tap("群組投票");tap("贊成");tap("確認成團")
        input("佈告或清單內容","Noon");tap("發布佈告");tap("查看佈告")
        compose.onNodeWithText("Noon").assertExists()
        tap("nav3");input("搜尋活動、群組、人物或日期","Lunch");tap("查看活動")
        tap("開始活動");tap("結束活動")
        Assert.assertEquals(V2Phase.DONE,state().events.single().phase)
    }
    @Test fun allDepthPages() {
        var s=club
        val modules=ActivityScreens.launchChoices                                       // 騎乘、登山、羽球、高爾夫、家庭平安、聚餐、回診
        modules.forEach { s=s.launch(1,1,it,it,today,"",1,4,setOf(1)) }
        start(s)
        modules.map(ActivityScreens::label).forEachIndexed { i,label ->
            tap("nav3");input("搜尋活動、群組、人物或日期",modules[i])
            compose.waitForIdle()
            tap("查看活動");tap(label)
            when(i) {
                0,1->tap("新增模擬定位")
                2->tap("A +1")
                3->{input("桿數","4");tap("儲存")}
                4->tap("回報平安")
                5->{input("總費用","100");tap("更新分帳")}
                6->{input("備註","Test");tap("分享給受邀者")}
            }
            Assert.assertNotNull(state().events[i].data)                                // 存進模組資料（schema 2）
        }
    }
    @Test fun personalAndFoodAtLargeFont() {
        start(small=true)
        tap("nav2");tap("飲食／拍照美食");input("餐點名稱","Lunch");input("熱量","540");tap("補記餐點")
        tap("週");tap("月")
        Assert.assertEquals(540,state().meals.single().kcal)
        tap("nav4");tap("我的騎乘符號");tap("★")
        Assert.assertEquals("★",state().symbols[1])
        tap("nav4");tap("AI 助理設定")
        compose.onNodeWithText(I18n.tr("允許佈告草稿")).performScrollTo().performClick()
        compose.waitForIdle()
        Assert.assertTrue("board" in state().permissions[1].orEmpty())
    }
}
