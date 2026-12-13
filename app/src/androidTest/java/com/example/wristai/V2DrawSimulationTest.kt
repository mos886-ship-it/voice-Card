package com.example.wristai

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.talkcore.*
import com.example.wristai.ui.V2Shell
import org.junit.*
import java.io.File
import java.time.LocalDate

/** C2 爬梯子・骰子：模擬流程與截圖（截圖存 files/draw-*.png，由 adb 取回放 交接/V2視覺驗收/）。 */
class V2DrawSimulationTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val storage = "v2-draw-"+java.util.UUID.randomUUID()
    private val prefs get() = ctx.getSharedPreferences(storage,0)
    private val today = LocalDate.now().toEpochDay()
    private fun state() = V2Workspace.decode(prefs.getString("workspace",null)!!)

    private fun club(kind: String,title: String): V2Workspace {
        var s = V2Workspace(next = 2,groups = listOf(V2Group(1,"Club",owner = 1,members = setOf(1,2,3,4),expires = Long.MAX_VALUE)))
        s = s.launch(1,1,kind,title,today,"Park",1,6,setOf(1,2,3,4))
        for (p in 1..4) s = s.attend(p,s.events.single().id,true)
        return s
    }
    private fun start(initial: V2Workspace) {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        prefs.edit().putString("workspace",initial.encode()).putInt("actor",1).commit()
        compose.setContent {
            Box(Modifier.safeDrawingPadding().fillMaxSize()) { V2Shell(storage) {_,_->error("Unexpected legacy route")} }
        }
    }
    private fun tap(tag: String) {
        val n = compose.onNodeWithTag(tag)
        if (!tag.startsWith("nav")) n.performScrollTo()
        n.performClick()
        compose.waitForIdle()
    }
    private fun input(tag: String,text: String) = compose.onNodeWithTag(tag).performScrollTo().performTextReplacement(text)
    private fun be(name: String) { tap("nav4");tap("切換模擬身分");tap(name) }
    private fun openDraw(title: String) {
        tap("nav1");input("搜尋活動、群組、人物或日期",title);tap("查看活動");tap("打開爬梯子・骰子")
    }
    private fun shot(name: String,anchor: String? = null) {
        anchor?.let { compose.onNodeWithTag(it).performScrollTo() }
        compose.waitForIdle()
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File(ctx.filesDir,"draw-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
    }

    private fun openGroupDraw() {
        tap("nav0"); tap("群組首頁"); tap("群組抽籤")
        compose.waitUntil(5000) { compose.onAllNodesWithTag("groupDrawPage").fetchSemanticsNodes().isNotEmpty() }
    }
    /** W7 群組頁抽籤：一般成員（非群主）發起、勾掉一人 → 各自選線 → 揭曉 → 群組佈告欄出現結果；重開還在。 */
    @Test fun groupPageLadderByMemberPostsGroupBoard() {
        start(V2Workspace(groups = listOf(V2Group(1,"Club",owner = 1,members = setOf(1,2,3,4),expires = Long.MAX_VALUE,anyoneHosts = false))))
        be("Mina"); openGroupDraw()
        tap("爬梯子")
        compose.onNodeWithText("Lea").performScrollTo().performClick(); compose.waitForIdle()    // 參加者預設全體成員，可勾掉
        input("結果 1","背公糧")
        tap("開始爬梯子")
        Assert.assertEquals(listOf(1,2,3),state().groupDraw(1,2).current!!.people)
        tap("第 1 條")
        be("Jo"); openGroupDraw(); tap("第 2 條")
        be("Kai"); openGroupDraw(); tap("第 3 條")
        compose.waitUntil(15000) { compose.onAllNodesWithTag("揭曉").fetchSemanticsNodes().isNotEmpty() }
        tap("揭曉")
        compose.waitUntil(5000) { state().groupPosts[1].orEmpty().isNotEmpty() }
        val r = state().groupDraw(1,1).rounds.single()
        Assert.assertTrue(r.revealed && r.verified())
        val post = state().posts(1,1).single()
        Assert.assertTrue(post.text.startsWith("🪜 第 1 次"))
        tap("nav0"); tap("群組首頁"); tap("📌 佈告欄")
        compose.onNodeWithTag("groupPost1").assertTextEquals(post.text)
        Assert.assertEquals(state(),V2Workspace.decode(state().encode()))
    }

    /** W7：登山、回診的發起頁清單最後有「爬梯子・骰子」、預設不勾；真活動頁也有抽籤卡。 */
    @Test fun hikeAndCareOfferDraw() {
        for (kind in listOf("hike","care")) {
            val s = club(kind,kind)
            Assert.assertTrue(s.events.single().drawEnabled)
            Assert.assertEquals("draw",ActivityModules.activity(kind)!!.options.last())
        }
        start(club("hike","Hike"))
        openDraw("Hike")
        compose.onNodeWithTag("爬梯子").assertExists()
    }

    /** 聚餐發起 → 爬梯子 4 人 → 各自選線 → 揭曉 → 佈告出現結果。 */
    @Test fun dinnerLadderFourPeopleRevealPostsBoard() {
        start(club("dinner","Dinner"))
        openDraw("Dinner")
        tap("爬梯子")
        input("結果 1","買單");input("結果 3","點菜")
        tap("開始爬梯子")
        val id = state().events.single().id
        Assert.assertEquals(listOf(1,2,3,4),state().events.single().draw.current!!.people)
        tap("第 1 條")
        shot("ladder-before","ladder")
        for ((name,lane) in listOf("Mina" to 4,"Jo" to 2)) { be(name); openDraw("Dinner"); tap("第 $lane 條") }
        be("Lea"); openDraw("Dinner"); tap("第 3 條")
        compose.waitUntil(15000) { compose.onAllNodesWithTag("揭曉").fetchSemanticsNodes().isNotEmpty() }   // 整批跑時重組較慢
        compose.mainClock.autoAdvance = false
        tap("揭曉")
        compose.mainClock.advanceTimeBy(1200)
        shot("ladder-during","略過動畫")
        compose.onNodeWithTag("略過動畫").performClick()      // 時鐘還停著：動畫中途略過
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("略過動畫").assertDoesNotExist()
        shot("ladder-after","ladder")
        val e = state().events.single { it.id == id }
        val r = e.draw.rounds.single()
        Assert.assertTrue(r.verified())
        Assert.assertEquals(listOf("買單","","點菜",""),r.outcomes)
        Assert.assertTrue(e.board.single().startsWith("🪜 第 1 次"))
        compose.onNodeWithText("Lea → "+(r.outcomeOf(4)!!.ifBlank {"（空白）"})).assertExists()
        tap("查看活動")
        Assert.assertEquals(2,compose.onAllNodesWithText(e.board.single()).fetchSemanticsNodes().size)   // 抽籤卡摘要＋佈告
    }

    /** 羽球骰子：預先排好會同點的種子，只有同點的人加擲；結果與驗算一致；再抽一次顯示第 2 次。 */
    @Test fun badmintonDiceTieRerollThenRedraw() {
        var s = club("badminton","Badminton")
        val id = s.events.single().id
        val seed = (0L until 2000L).first { seed ->
            val sums = (1..4).map { Draw.roll(seed,it,0,1).sum() }
            sums.count { it == sums.max() } == 2 && Draw.roll(seed,1,0,1).sum() == sums.max()
        }
        s = s.draw(1,id,DrawAction.Dice(listOf(1,2,3,4),1,true,seed),0) {""}
        start(s)
        openDraw("Badminton")
        tap("擲骰子")
        shot("dice-rolling","dice")
        for (name in listOf("Mina","Jo","Lea")) { be(name); openDraw("Badminton"); tap("擲骰子") }
        be("Kai"); openDraw("Badminton")
        var r = state().events.single().draw.current!!
        Assert.assertEquals(2,r.waitingFor().size)
        Assert.assertTrue(1 in r.waitingFor())
        compose.onNodeWithText("同點加擲中：",substring = true).assertExists()
        // 加擲直到分出名次（只有同點的人）
        while (state().events.single().draw.current != null) {
            r = state().events.single().draw.current!!
            for (p in r.waitingFor().sorted()) {
                be(listOf("","Kai","Mina","Jo","Lea")[p]); openDraw("Badminton"); tap("同點加擲")
            }
        }
        be("Kai"); openDraw("Badminton")
        val done = state().events.single().draw.rounds.single()
        Assert.assertTrue(done.verified())
        Assert.assertEquals(setOf(1,2,3,4),done.result!!.toSet())
        Assert.assertTrue(state().events.single().board.single().startsWith("🎲 第 1 次"))
        shot("dice-result","dice")
        tap("骰子比大小");tap("開始擲骰子")
        compose.onNodeWithText("第 2 次 · 骰子比大小",substring = true).assertExists()
        Assert.assertEquals(listOf(1,2),state().events.single().draw.rounds.map { it.no })
    }

    /** 高爾夫特別獎同分決勝：主辦只勾同分的 Jo、Lea 擲骰；其他人看得到但不用擲。 */
    @Test fun golfTiebreakOnlyTiedPlayers() {
        start(club("golf","Golf"))
        openDraw("Golf")
        tap("骰子比大小")
        compose.onNodeWithText("Kai").performScrollTo().performClick()
        compose.onNodeWithText("Mina").performScrollTo().performClick()
        compose.waitForIdle()
        tap("開始擲骰子")
        Assert.assertEquals(listOf(3,4),state().events.single().draw.current!!.people)
        compose.onNodeWithTag("擲骰子").assertDoesNotExist()                       // Kai 不在這次名單
        while (state().events.single().draw.current != null) {
            for (p in state().events.single().draw.current!!.waitingFor().sorted()) {
                be(listOf("","Kai","Mina","Jo","Lea")[p]); openDraw("Golf")
                tap(if (state().events.single().draw.current!!.rolls[p].isNullOrEmpty()) "擲骰子" else "同點加擲")
            }
        }
        val r = state().events.single().draw.rounds.single()
        Assert.assertTrue(r.verified())
        Assert.assertEquals(setOf(3,4),r.result!!.toSet())
    }

    /** 一般成員（群組沒開放任何人發起）看得到但不能發起；管理者可以發起（W8）；登山也有抽籤卡（W7）。 */
    @Test fun onlyHostOrAdminStartsAndHikeHasDraw() {
        var s = club("golf","Golf")
        s = s.copy(groups = s.groups.map { it.copy(anyoneHosts = false,admins = setOf(4)) })
        s = s.launch(1,1,"hike","Hike",today,"Hill",1,6,setOf(1,2))
        start(s)
        be("Jo"); openDraw("Golf")
        compose.onNodeWithText("主辦或群組管理者可以發起抽籤。").assertExists()
        compose.onNodeWithTag("爬梯子").assertDoesNotExist()
        be("Lea"); openDraw("Golf")
        compose.onNodeWithTag("爬梯子").assertExists()                                           // 管理者可以發起
        be("Kai"); tap("nav1");input("搜尋活動、群組、人物或日期","Hike");tap("查看活動")
        compose.onNodeWithTag("打開爬梯子・骰子").assertExists()
    }
}
