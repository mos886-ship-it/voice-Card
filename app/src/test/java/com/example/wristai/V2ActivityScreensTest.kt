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
}
