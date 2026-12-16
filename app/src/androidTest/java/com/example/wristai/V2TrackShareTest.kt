package com.example.wristai

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.talkcore.HikeSimulation
import com.example.voiceai.talkcore.LocationShare
import com.example.voiceai.talkcore.RideSimulation
import com.example.wristai.ui.ShareNavCard
import com.example.wristai.ui.hikeNames
import java.io.File
import org.junit.*

/** 登山、騎乘接上共用位置共享模組：卡片顯示你距目的地多遠、誰最快到、導航按鈕；樣張 files/share-hike.png、share-ride.png。 */
class V2TrackShareTest {
    @get:Rule val rule=createComposeRule()
    private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext

    private fun shot(name:String) {
        val b=rule.onNodeWithTag("box").captureToImage().asAndroidBitmap()
        File(ctx.filesDir,name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
    }

    @Test fun hikeCardUsesTrailDistance() {
        val d=HikeSimulation(60)
        val rows=LocationShare.rows(d.shareMembers(hikeNames),HikeSimulation.summit)
        rule.setContent { Box(Modifier.width(380.dp).background(androidx.compose.ui.graphics.Color(0xFF0A1322)).padding(12.dp).testTag("box")) {
            Column { ShareNavCard(HikeSimulation.summit,rows) } } }
        rule.onNodeWithText("你：距七星山主峰 "+rows[0].kmText+" 公里",substring=true).assertExists()
        rule.onNodeWithText("最快到：阿哲",substring=true).assertExists()
        rule.onNodeWithText("🧭 導航到七星山主峰").assertExists()
        shot("share-hike.png")
    }

    @Test fun rideCardUsesRouteDistance() {
        val d=RideSimulation(0)
        val names=listOf("建宏","阿凱","你 · Dylan","小雯","志明","美玲")
        val rows=LocationShare.rows(d.shareMembers(names),RideSimulation.finish)
        rule.setContent { Box(Modifier.width(380.dp).background(androidx.compose.ui.graphics.Color(0xFF0A1322)).padding(12.dp).testTag("box")) {
            Column { ShareNavCard(RideSimulation.finish,rows) } } }
        rule.onNodeWithText("最快到：建宏",substring=true).assertExists()
        rule.onNodeWithText("🧭 導航到漁人碼頭").assertExists()
        shot("share-ride.png")
    }

    /** 騎乘：志明停下休息（第 150 秒）——卡片列出休息中、出發後約幾分；最快到不會是休息中的人；車機清單也寫休息中。 */
    @Test fun rideRestingRiderShows() {
        val d=RideSimulation(150)
        val names=listOf("建宏","阿凱","你 · Dylan","小雯","志明","美玲")
        val rows=LocationShare.rows(d.shareMembers(names),RideSimulation.finish)
        rule.setContent { Box(Modifier.width(380.dp).background(androidx.compose.ui.graphics.Color(0xFF0A1322)).padding(12.dp).testTag("box")) {
            Column { ShareNavCard(RideSimulation.finish,rows) } } }
        rule.onNodeWithText("休息中：志明（出發後約",substring=true).assertExists()
        rule.onNodeWithText("最快到：志明",substring=true).assertDoesNotExist()
        val zm=rows.first { it.member.name=="志明" }
        Assert.assertTrue(zm.resting)
        Assert.assertTrue(com.example.wristai.car.CarShare("t",RideSimulation.finish,rows,true,true,arrival=true) { null }.who().contains("志明在休息，出發後約"))
        shot("share-ride-rest.png")
    }

    /** 全員排位圖：照抵達先後排名次，休息中的志明排最後；點志明跳出他的狀態（第 6 名、休息中、已停幾分、出發後約幾分）。樣張 share-rank.png、share-rank-status.png。 */
    @Test fun rideRankChartAndStatus() {
        val names=listOf("建宏","阿凱","你 · Dylan","小雯","志明","美玲")
        val rows=LocationShare.rows(RideSimulation(160).shareMembers(names),RideSimulation.finish)
        rule.setContent { Box(Modifier.width(380.dp).background(androidx.compose.ui.graphics.Color(0xFF0A1322)).padding(12.dp).testTag("box")) {
            Column { ShareNavCard(RideSimulation.finish,rows,RideSimulation.LENGTH_KM) } } }
        rule.onNodeWithText("🏁 排位").assertExists()
        rule.onNodeWithTag("rank-dot-ride4").assertExists()                                       // 志明在線上
        rule.onNodeWithTag("rank-row-ride4").assertExists()
        shot("share-rank.png")
        rule.onNodeWithTag("rank-row-ride4").performClick()
        rule.onNodeWithText("志明 · 第 6 名").assertExists()
        rule.onNodeWithText("休息中 · 已停",substring=true).assertExists()
        rule.onNodeWithText("休息中 · 出發後約",substring=true).assertExists()
        val b=rule.onNodeWithTag("rank-status").captureToImage().asAndroidBitmap()
        File(ctx.filesDir,"share-rank-status.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
        rule.onNodeWithTag("rank-close").performClick()
        rule.onNodeWithTag("rank-status").assertDoesNotExist()
    }

    /** 手動實看用（-e hold 秒數；加 -e ride 秒數改看群組騎乘）：群組登山頁開著（會發布給車機），這段時間在車機上開大D GPS 看。平常略過。 */
    @Test fun holdHikeOpenForCar() {
        val hold=InstrumentationRegistry.getArguments().getString("hold")?.toLongOrNull()
        Assume.assumeTrue(hold!=null)
        val ride=InstrumentationRegistry.getArguments().getString("ride")?.toIntOrNull()             // -e ride 秒數：群組騎乘停在那一秒
        rule.setContent { if(ride!=null) com.example.wristai.ui.RideTeam(RideSimulation(ride)) else com.example.wristai.ui.V2Today("hikinggroup",still=false) {} }
        rule.waitUntil(10_000) { com.example.wristai.car.TrackShare.active!=null }
        Thread.sleep(hold!!*1000)
    }
}
