package com.example.wristai

import com.example.voiceai.talkcore.ActivityModules
import com.example.wristai.ui.ActivityScreens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** C3：外殼經畫面登記表找活動畫面；路由與改版前完全相同。 */
class V2ActivityScreensTest {
    @Test fun everyModuleHasAScreen() {
        assertEquals(emptyList<String>(),ActivityModules.missingScreens(ActivityScreens.registered))
        assertEquals(ActivityModules.ids.filter { ActivityModules.activity(it)!=null }.toSet(),ActivityScreens.byModule.keys)
    }

    @Test fun routesUnchanged() {
        assertEquals(setOf("hiking","ride","ball","golf","dinner","care"),ActivityScreens.routes)
        for ((page,team) in listOf("hiking" to false,"hikinggroup" to true,"ride" to false,"ridegroup" to true,
                "ball" to false,"ballgroup" to true,"golf" to false,"golfgroup" to true,"dinner" to false,"dinnergroup" to true,"care" to false,"caregroup" to true))
            assertEquals(page,team,ActivityScreens.forRoute(page)!!.second)
        for (page in listOf("today","activity","all","group","event","detail","draw")) assertNull(page,ActivityScreens.forRoute(page))
        val all = ActivityScreens.byModule.values.flatMap { listOfNotNull(it.route,it.teamRoute) }
        assertEquals(all.size,all.toSet().size)
        assertTrue(ActivityScreens.byModule.values.all { (it.route==null)==(it.dashboard==null) })
    }

    @Test fun previewLinksUseModuleCodesInsteadOfTemplateOrder() {
        val samples=org.json.JSONArray(java.io.File("src/main/res/raw/v2_activities.json").readText())
        val codes=(0 until samples.length()).map {samples.getJSONObject(it).getString("module")}
        assertEquals(ActivityScreens.byModule.keys,codes.toSet())
        assertEquals(listOf("all","hiking","ride","ball","golf","dinner","care"),codes.map(ActivityScreens::deepLink))
        assertEquals("all",ActivityScreens.deepLink("missing"))
    }

    /** 架構檢查（V2_MODULE_ARCHITECTURE 第 8 節）：外殼與今天頁不得出現活動代號或儀表路由字串，要經登記表。 */
    @Test fun shellHasNoActivityStrings() {
        val names = ActivityScreens.byModule.flatMap { (id,s) -> listOfNotNull(id,s.route,s.teamRoute) }
        for (f in listOf("V2Shell.kt","V2Today.kt")) {
            val src = java.io.File("src/main/java/com/example/wristai/ui/$f").readText()
            val hits = names.filter { "\"$it\"" in src }
            assertEquals(f,emptyList<String>(),hits)
            assertTrue(f,"V2Kind." !in src)
        }
    }

    /** 第 2d 節 A1：活動名稱取自 talkcore 登記表，第 6 張是「自訂活動」（家庭平安是群組常駐頁）。 */
    @Test fun labelsComeFromRegistry() {
        for (a in ActivityModules.activities) assertEquals(a.label,ActivityScreens.label(a.module.id))
        assertEquals("自訂活動",ActivityScreens.label("custom"))
        assertEquals(ActivityModules.activities.size,ActivityModules.activities.map { it.label }.toSet().size)
    }

    /** 第 2d 節 A2：群組常駐頁路由帶真群組 ID，外殼依登記表解析；非成員打不開別的群組。 */
    @Test fun groupPagesRouteWithRealGroupIds() {
        assertEquals("groups/7/safety",ActivityScreens.groupRoute("safety",7))
        assertEquals("groups/7/safety",ActivityScreens.safetyRoute(7))
        assertEquals("safety" to 7,ActivityScreens.parseGroupRoute("groups/7/safety"))
        assertEquals("safety" to -1,ActivityScreens.parseGroupRoute("groups/-1/safety"))
        assertEquals("safety" to null,ActivityScreens.parseGroupRoute("groups/:id/safety"))
        assertEquals(null,ActivityScreens.parseGroupRoute("groups/x/safety"))
        assertEquals(null,ActivityScreens.parseGroupRoute("draw"))
        val ws = com.example.voiceai.talkcore.V2Workspace(groups = listOf(
            com.example.voiceai.talkcore.V2Group(3,"A",owner = 1,members = setOf(1,2),expires = 0),
            com.example.voiceai.talkcore.V2Group(4,"B",owner = 5,members = setOf(5),expires = 0)))
        assertTrue(ActivityScreens.canOpenGroup(ws,1,3))
        assertFalse(ActivityScreens.canOpenGroup(ws,1,4))
        assertTrue(ActivityScreens.canOpenGroup(ws,1,-1))                                      // 自己的示範家庭
        assertFalse(ActivityScreens.canOpenGroup(ws,1,-2))                                     // 別人的示範家庭
        assertEquals(3,ActivityScreens.defaultGroup(ws,1,null))
        assertEquals(3,ActivityScreens.defaultGroup(ws,1,4))                                   // 目前群組不是自己的就不用
        assertEquals(-5,ActivityScreens.defaultGroup(com.example.voiceai.talkcore.V2Workspace(),5,null))   // 沒有真群組才用示範家庭
        assertEquals(ActivityScreens.groupRoutes.keys,ActivityScreens.groupPages.keys)
        assertEquals(ActivityModules.groupFeatures.map { it.id }.toSet(),ActivityScreens.groupPages.keys)
    }

    /** W7：群組頁抽籤路由 groups/<ID>/draw；示範家庭群只開家庭平安，不開抽籤；登山、回診清單最後是抽籤、預設不開。 */
    @Test fun groupDrawRouteAndTemplates() {
        assertEquals("groups/7/draw",ActivityScreens.groupRoute("draw",7))
        assertEquals("draw" to 7,ActivityScreens.parseGroupRoute("groups/7/draw"))
        assertEquals(null,ActivityScreens.parseGroupRoute("draw"))                              // 活動上的抽籤不是群組頁
        val ws = com.example.voiceai.talkcore.V2Workspace()
        assertTrue(ActivityScreens.canOpenGroup(ws,1,-1,"safety"))
        assertFalse(ActivityScreens.canOpenGroup(ws,1,-1,"draw"))
        for (i in com.example.wristai.ui.activitySamples.indices) {
            val sample = com.example.wristai.ui.activitySamples[i]
            val info = ActivityModules.forSample(i)
            assertEquals(info.options.size,sample.modules.size)                                // 勾選項一一對應
            assertEquals("爬梯子・骰子",sample.modules.last())
            assertEquals(info.module.id=="badminton",sample.modules.lastIndex in sample.defaults)  // 只有羽球預設開
        }
    }
}
