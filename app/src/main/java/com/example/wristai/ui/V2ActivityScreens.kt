package com.example.wristai.ui

import androidx.compose.runtime.Composable
import com.example.voiceai.talkcore.ActivityModules
import com.example.voiceai.talkcore.V2Workspace

/**
 * Android 活動畫面登記表：talkcore 模組代號 → 這個活動在 Android 上的畫面。
 * 外殼、今天頁、活動預覽都經這裡找畫面，不再自己比對 "golf"、"ball" 等字串。
 * 新增活動：talkcore 登記表加一行，這裡也加一行（`V2ActivityScreensTest` 用 `ActivityModules.missingScreens` 檢查有沒有漏）。
 */
internal class ActivityScreen(
    /** 深度儀表頁的路由（單人）；沒有儀表頁的活動為 null，活動預覽連到「全部活動」。 */
    val route: String? = null,
    /** 同一儀表的群組版路由（視覺驗收與今天頁用）。 */
    val teamRoute: String? = null,
    /** 儀表頁內容：team＝群組版、switch＝切換單人／群組（不支援切換的活動忽略）。 */
    val dashboard: (@Composable (team: Boolean, switch: (Boolean) -> Unit, still: Boolean, open: (String) -> Unit) -> Unit)? = null,
)

internal object ActivityScreens {
    val byModule: Map<String, ActivityScreen> = mapOf(
        "dinner" to ActivityScreen("dinner","dinnergroup") { team, _, _, open -> DinnerBody(team,open) },
        "hike" to ActivityScreen("hiking", "hikinggroup") { team, _, still, open -> HikeBody(team, still, open) },
        "ride" to ActivityScreen("ride", "ridegroup") { team, _, still, open -> RideBody(team, still, open) },
        "badminton" to ActivityScreen("ball", "ballgroup") { team, switch, still, open -> BallBody(team, switch, still, open) },
        "golf" to ActivityScreen("golf", "golfgroup") { team, switch, still, open -> GolfBody(team, switch, still, open) },
        "custom" to ActivityScreen(),
        "care" to ActivityScreen("care","caregroup") { team, _, _, open -> CareBody(team,open) },
    )

    /** 活動上的服務卡：代號 → 外殼路由（在活動頁下）。 */
    val features: Map<String, String> = mapOf("draw" to "draw")

    /** 群組常駐模組：代號 → 外殼路由（:id＝群組 ID）。draw 跟活動服務卡同代號，在群組下是群組頁抽籤。 */
    val groupRoutes: Map<String, String> = mapOf("safety" to "groups/:id/safety","draw" to "groups/:id/draw")

    /**
     * 群組常駐頁：代號 → 畫面。外殼依路由 groups/<群組 ID>/<代號> 找這裡，不寫特例分支。
     * 家庭平安：示範家庭群（負的 ID）傳 null，走設計稿的示範畫面；真群組走邀請、同意、分享畫面。
     */
    val groupPages: Map<String, @Composable (state: V2Workspace, actor: Int, save: V2Save, group: Int, open: (String) -> Unit) -> Unit> =
        mapOf("safety" to { state, actor, save, group, open -> FamilyPage(state,actor,save,group = group.takeIf { it != sampleGroup(actor) },open = open) },
              "draw" to { state, actor, save, group, open -> GroupDrawPage(state,actor,save,group,open) })

    /** 群組常駐頁的路由。 */
    fun groupRoute(module: String, group: Int): String = groupRoutes.getValue(module).replace(":id",group.toString())

    /** 家庭平安頁的路由（第 2e 節第 5 步：群組頁「平安回報」傳自己的群組 ID）。 */
    fun safetyRoute(group: Int): String = groupRoute("safety",group)

    /** 路由 → (代號, 群組 ID)；不是群組常駐頁回 null。:id 還沒填（從選單進來）時群組 ID 為 null。 */
    fun parseGroupRoute(page: String): Pair<String,Int?>? {
        for ((module,template) in groupRoutes) {
            if (module !in groupPages) continue
            val head = template.substringBefore(":id"); val tail = template.substringAfter(":id")
            if (!page.startsWith(head) || !page.endsWith(tail) || page.length < head.length+tail.length) continue
            val id = page.substring(head.length,page.length-tail.length)
            return module to (if (id == ":id") null else id.toIntOrNull() ?: continue)
        }
        return null
    }

    /** 示範家庭群（沒有真群組時的退路）的群組 ID。 */
    fun sampleGroup(actor: Int) = -actor

    /** 這個人能不能開這個群組的常駐頁：真群組要是成員；示範群只能開自己的（只有家庭平安有示範退路）。 */
    fun canOpenGroup(state: V2Workspace, actor: Int, group: Int, module: String = "safety") =
        (group == sampleGroup(actor) && module == "safety") || state.groups.any { it.id == group && actor in it.members }

    /** 從選單進來（沒帶群組 ID）：目前群組 → 第一個自己所在的真群組 → 示範家庭群。 */
    fun defaultGroup(state: V2Workspace, actor: Int, current: Int?) =
        current?.takeIf { c -> state.groups.any { it.id == c && actor in it.members } }
            ?: state.groups.firstOrNull { actor in it.members }?.id ?: sampleGroup(actor)

    /** 有畫面的全部代號（給 `ActivityModules.missingScreens`）。 */
    val registered: Set<String> get() = byModule.keys + features.keys + groupRoutes.keys

    /** 舊發起表單（V2Launch）的活動選項順序；跟改版前畫面一樣。 */
    val launchChoices: List<String> = listOf("ride","hike","badminton","golf","custom","dinner","care")

    /** 活動名稱（繁中原文），取自 talkcore 登記表。 */
    fun label(module: String): String = requireNotNull(ActivityModules.activity(module)) { "unknown module $module" }.label

    /** 外殼直接切換的儀表頁路由（單人版）。 */
    val routes: Set<String> = byModule.values.mapNotNull { it.route }.toSet()

    /** 路由 → (畫面, 是否群組版)；不是儀表頁回 null。 */
    fun forRoute(page: String): Pair<ActivityScreen, Boolean>? =
        byModule.values.firstNotNullOfOrNull { s ->
            when (page) {
                s.route -> s to false
                s.teamRoute -> s to true
                else -> null
            }
        }?.takeIf { it.first.dashboard != null }

    /** 活動預覽第 i 個樣本的「深度頁」連結；沒有儀表頁的活動回 "all"。 */
    fun deepLink(module: String): String = byModule[module]?.route ?: "all"
    /** 今天頁沒有活動卡片時，大卡的設計稿樣本「陪媽媽回診」打開的頁面（回診儀表）。 */
    val todaySample: String get() = deepLink("care")
}
