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

    /** 手動實看用（-e hold 秒數）：群組登山頁開著（會發布給車機），這段時間在車機上開大D GPS 看。平常略過。 */
    @Test fun holdHikeOpenForCar() {
        val hold=InstrumentationRegistry.getArguments().getString("hold")?.toLongOrNull()
        Assume.assumeTrue(hold!=null)
        rule.setContent { com.example.wristai.ui.V2Today("hikinggroup",still=false) {} }
        rule.waitUntil(10_000) { com.example.wristai.car.TrackShare.active!=null }
        Thread.sleep(hold!!*1000)
    }
}
