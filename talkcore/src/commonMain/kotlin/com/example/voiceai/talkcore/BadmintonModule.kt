package com.example.voiceai.talkcore

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 羽球模組（代號 badminton）。資料從 V2Detail 的比分欄位拆出；規則照 V2Detail.point（21 分、領先 2 分、30 分封頂、三局兩勝），不改玩法。
 * 畫面上的雙打樣本（BallSimulation）是展示用的固定資料，不屬於模組資料。
 */
@Serializable
data class BadmintonDetail(
    val left: Int = 0, val right: Int = 0, val games: List<String> = emptyList(),
    val leftWins: Int = 0, val rightWins: Int = 0, val serveLeft: Boolean = true,
    val doubles: Boolean = false
) {
    val over get() = maxOf(leftWins,rightWins) >= 2
    /** 還沒開打（可以切換單打／雙打）。 */
    val fresh get() = games.isEmpty() && left+right == 0
}

@Serializable
sealed class BadmintonAction : ModuleAction {
    /** 得分：a＝true 是 A 方。 */
    @Serializable data class Point(val a: Boolean) : BadmintonAction()
    /** 單打／雙打，只能在開打前改。 */
    @Serializable data class Doubles(val on: Boolean) : BadmintonAction()
}

/** 卡片鍵：badminton.card.score(A 分, B 分, A 局, B 局, 發球方 A/B)；badminton.card.final(A 局, B 局)；badminton.record(各局比分以逗號串)。 */
object BadmintonModule : ActivityModule<BadmintonDetail>, LegacyBridge<BadmintonDetail> {
    override val id = "badminton"
    override val detailVersion = 1
    override val needs = emptySet<Capability>()
    override val maxParticipants = 100
    override fun empty() = BadmintonDetail()
    override fun encode(d: BadmintonDetail) = Json.encodeToString(BadmintonDetail.serializer(),d)
    override fun decode(raw: String, version: Int): BadmintonDetail {
        require(version in 1..detailVersion)
        return Json.decodeFromString(BadmintonDetail.serializer(),raw)
    }

    override fun apply(d: BadmintonDetail, action: ModuleAction, ctx: ActionContext): BadmintonDetail {
        require(action is BadmintonAction) { "not a badminton action" }
        ctx.requireEditor()
        return when (action) {
            is BadmintonAction.Point -> point(d,action.a)
            is BadmintonAction.Doubles -> { require(d.fresh); d.copy(doubles = action.on) }
        }
    }

    private fun point(d: BadmintonDetail, a: Boolean): BadmintonDetail {
        require(!d.over)
        val x = d.left + if (a) 1 else 0
        val y = d.right + if (a) 0 else 1
        val end = maxOf(x,y) == 30 || (maxOf(x,y) >= 21 && kotlin.math.abs(x-y) >= 2)
        if (!end) return d.copy(left = x,right = y,serveLeft = a)
        return d.copy(left = 0,right = 0,serveLeft = a,games = d.games+"$x – $y",
            leftWins = d.leftWins + if (a) 1 else 0,rightWins = d.rightWins + if (a) 0 else 1)
    }

    override fun cards(e: EventView, d: BadmintonDetail, viewer: Int): List<ModuleCard> {
        if (viewer !in e.audience || d.fresh) return emptyList()
        return listOf(if (d.over) ModuleCard(id,"badminton.card.final",listOf("${d.leftWins}","${d.rightWins}"))
            else ModuleCard(id,"badminton.card.score",listOf("${d.left}","${d.right}","${d.leftWins}","${d.rightWins}",
                if (d.serveLeft) "A" else "B")))
    }

    override fun summary(e: EventView, d: BadmintonDetail) =
        RecordSummary(id,"badminton.record",listOf(d.games.joinToString(",")),e.going.toSet())

    override fun fromLegacy(v: V2Detail) =
        BadmintonDetail(v.left,v.right,v.games,v.leftWins,v.rightWins,v.serveLeft,v.doubles)
    override fun toLegacy(d: BadmintonDetail, base: V2Detail) =
        base.copy(left = d.left,right = d.right,games = d.games,leftWins = d.leftWins,rightWins = d.rightWins,
            serveLeft = d.serveLeft,doubles = d.doubles)
}
