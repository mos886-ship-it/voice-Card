package com.example.wristai

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.talkcore.*
import com.example.wristai.ui.V2Shell
import org.junit.*
import java.time.LocalDate

/** C4：活動深度頁經 talkcore 模組寫入，一般受邀者能做的（回報平安、分享偏好）照舊，不能做的照舊擋下。 */
class V2DeepSimulationTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val storage = "v2-deep-"+java.util.UUID.randomUUID()
    private val prefs get() = ctx.getSharedPreferences(storage,0)
    private val today = LocalDate.now().toEpochDay()
    private fun state() = V2Workspace.decode(prefs.getString("workspace",null)!!)
    private fun tap(tag: String) { compose.onNodeWithTag(tag).let { if (!tag.startsWith("nav")) it.performScrollTo(); it.performClick() }; compose.waitForIdle() }
    private fun input(tag: String,text: String) = compose.onNodeWithTag(tag).performScrollTo().performTextReplacement(text)

    @Test fun inviteeReportsAndSharesButCannotEditGroupData() {
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        var s = V2Workspace(next = 2,groups = listOf(V2Group(1,"Club",owner = 1,members = setOf(1,2,3),expires = Long.MAX_VALUE)))
        for ((kind,title) in listOf("custom" to "Home","dinner" to "Supper","golf" to "Links"))
            s = s.launch(1,1,kind,title,today,"Park",1,6,setOf(1,2,3))
        prefs.edit().putString("workspace",s.encode()).putInt("actor",2).commit()
        compose.setContent { Box(Modifier.safeDrawingPadding().fillMaxSize()) { V2Shell(storage) {_,_->error("legacy")} } }
        fun open(title: String,label: String) { tap("nav1");input("搜尋活動、群組、人物或日期",title);tap("查看活動");tap(label) }
        open("Home","家庭平安")
        tap("回報平安")
        fun id(title: String) = state().events.single { it.title==title }.id
        Assert.assertTrue(state().data(2,id("Home"),false,CustomModule).reports.containsKey(2))
        compose.onNodeWithText("一小時內已回報").assertExists()
        open("Supper","聚餐")
        input("菜單偏好","No nuts");tap("分享給受邀者")
        Assert.assertEquals(mapOf(2 to "No nuts"),state().data(2,id("Supper"),false,DinnerModule).diet)
        compose.onNodeWithText("Mina · No nuts").assertExists()
        compose.onNodeWithTag("更新分帳").assertDoesNotExist()                               // 分帳只有主辦
        open("Links","高爾夫")
        compose.onNodeWithText("群組資料由發起人管理").assertExists()
        compose.onNodeWithTag("桿數").assertDoesNotExist()
        tap("個人");input("桿數","5")
        compose.waitUntil(3000) { compose.onAllNodesWithTag("儲存").fetchSemanticsNodes().isNotEmpty() }   // 輸入後按鈕才出現；偶發時序問題
        tap("儲存")                                                                                // 個人記分照舊可以
        compose.waitUntil(3000) { state().data(2,id("Links"),true,GolfModule).holes[0] != null }
        Assert.assertEquals(5,state().data(2,id("Links"),true,GolfModule).holes[0]!![0])
    }
}
