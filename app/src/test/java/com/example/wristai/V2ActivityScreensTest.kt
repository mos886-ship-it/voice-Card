package com.example.wristai

import com.example.voiceai.talkcore.ActivityModules
import com.example.wristai.ui.ActivityScreens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** C3：外殼經畫面登記表找活動畫面；路由與改版前完全相同。 */
class V2ActivityScreensTest {
    @Test fun everyModuleHasAScreen() {
        // safety（群組常駐家庭平安頁）由 Codex 的 C1 第 15 頁做；做好後在 ActivityScreens.features 登記，這裡改成空清單。
        assertEquals(listOf("safety"),ActivityModules.missingScreens(ActivityScreens.registered))
        assertEquals(ActivityModules.ids.filter { ActivityModules.activity(it)!=null }.toSet(),ActivityScreens.byModule.keys)
    }

    @Test fun routesUnchanged() {
        assertEquals(setOf("hiking","ride","ball","golf"),ActivityScreens.routes)
        for ((page,team) in listOf("hiking" to false,"hikinggroup" to true,"ride" to false,"ridegroup" to true,
                "ball" to false,"ballgroup" to true,"golf" to false,"golfgroup" to true))
            assertEquals(page,team,ActivityScreens.forRoute(page)!!.second)
        for (page in listOf("today","activity","all","group","event","detail","draw")) assertNull(page,ActivityScreens.forRoute(page))
        val all = ActivityScreens.byModule.values.flatMap { listOfNotNull(it.route,it.teamRoute) }
        assertEquals(all.size,all.toSet().size)
        assertTrue(ActivityScreens.byModule.values.all { (it.route==null)==(it.dashboard==null) })
    }

    @Test fun previewDeepLinksUnchanged() {
        // 改版前：when(index){1->"hiking";2->"ride";3->"ball";4->"golf";else->"all"}
        assertEquals(listOf("all","hiking","ride","ball","golf","all","all","all"),(0..7).map { ActivityScreens.deepLink(it) })
    }
}
