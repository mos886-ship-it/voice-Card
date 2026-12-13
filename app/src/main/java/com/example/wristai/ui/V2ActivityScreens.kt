package com.example.wristai.ui

import androidx.compose.runtime.Composable
import com.example.voiceai.talkcore.ActivityModules

/**
 * Android 活動畫面登記表：talkcore 模組代號 → 這個活動在 Android 上的畫面。
 * 外殼、今天頁、活動預覽都經這裡找畫面，不再自己比對 "golf"、"ball" 等字串。
 * 新增活動：talkcore 登記表加一行，這裡也加一行（`V2ActivityScreensTest` 用 `ActivityModules.missingScreens` 檢查有沒有漏）。
 */
internal class ActivityScreen(
    /** 活動名稱（繁中原文，畫面再 .tr）。 */
    val label: String,
    /** 深度儀表頁的路由（單人）；沒有儀表頁的活動為 null，活動預覽連到「全部活動」。 */
    val route: String? = null,
    /** 同一儀表的群組版路由（視覺驗收與今天頁用）。 */
    val teamRoute: String? = null,
    /** 儀表頁內容：team＝群組版、switch＝切換單人／群組（不支援切換的活動忽略）。 */
    val dashboard: (@Composable (team: Boolean, switch: (Boolean) -> Unit, still: Boolean, open: (String) -> Unit) -> Unit)? = null,
)

internal object ActivityScreens {
    val byModule: Map<String, ActivityScreen> = mapOf(
        "dinner" to ActivityScreen("聚餐","dinner","dinnergroup") { team, _, _, open -> DinnerBody(team,open) },
        "hike" to ActivityScreen("登山","hiking", "hikinggroup") { team, _, still, open -> HikeBody(team, still, open) },
        "ride" to ActivityScreen("騎乘","ride", "ridegroup") { team, _, still, open -> RideBody(team, still, open) },
        "badminton" to ActivityScreen("羽球","ball", "ballgroup") { team, switch, still, open -> BallBody(team, switch, still, open) },
        "golf" to ActivityScreen("高爾夫","golf", "golfgroup") { team, switch, still, open -> GolfBody(team, switch, still, open) },
        "custom" to ActivityScreen("家庭平安"),
        "care" to ActivityScreen("回診照顧","care","caregroup") { team, _, _, open -> CareBody(team,open) },
    )

    /** 服務卡與群組常駐模組的畫面：代號 → 外殼路由。draw 在活動下，safety 在群組下。 */
    val features: Map<String, String> = mapOf("draw" to "draw","safety" to "groups/:id/safety")
    fun familyRoute(actor:Int)=features.getValue("safety").replace(":id",(-actor).toString())

    /** 有畫面的全部代號（給 `ActivityModules.missingScreens`）。 */
    val registered: Set<String> get() = byModule.keys + features.keys

    /** 舊發起表單（V2Launch）的活動選項順序；跟改版前畫面一樣。 */
    val launchChoices: List<String> = listOf("ride","hike","badminton","golf","custom","dinner","care")

    /** 活動名稱（繁中原文）。 */
    fun label(module: String): String = byModule.getValue(module).label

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
}
