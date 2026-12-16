package com.example.voiceai.talkcore

import kotlin.math.*

/**
 * 位置共享共用模組（使用者 2026-12-14：「其他 GPS 共享是否也適用？做成共用模組」）。
 * 對話即時位置（[LiveMapPoint]）、車機 GPS 共享（[V2Car] 範例與真對話）都用這一份：
 * 誰在哪、距目的地多遠、粗估幾分到、誰快到了、清單順序、交給導航 App 的網址。
 * 地圖不自己畫：車機用系統地圖（Android Auto 地點範本／CarPlay），導航交給 Google 地圖等導航 App。
 * 預計抵達用直線距離 ÷ 交通方式平均時速粗估（免費，不用付費的路線服務）。
 * 登山、騎乘：沿路線（[ShareRoute]）走到哪就是哪個座標，剩餘距離照路線算（[ShareMember.leftKm]）。
 */
data class SharePlace(val name: String, val lat: Double, val lng: Double, val time: String? = null)

/** 一個正在（或曾經）共享位置的人。how＝交通方式（開車、搭公車中、騎車中、走路…，用來估時速）。 */
data class ShareMember(val id: String, val name: String, val mark: String, val lat: Double, val lng: Double,
                       val how: String = "", val me: Boolean = false, val sharing: Boolean = true,
                       val updatedAt: Long = 0L, val until: Long = Long.MAX_VALUE,
                       /** 沿路線到目的地還剩幾公里（登山步道、騎乘路線）；有就用它，不用直線距離。 */
                       val leftKm: Double? = null,
                       /** 當下速度（公里／時）：判斷停下／休息；還沒有平均速度時才拿來估抵達。 */
                       val speedKmh: Double? = null,
                       /** 這趟到現在的移動平均速度（不含休息）：估抵達用這個。 */
                       val avgKmh: Double? = null,
                       /** 已經停了幾秒（速度低於 [LocationShare.movingKmh]）。 */
                       val stoppedSec: Int = 0)

/**
 * 一條路線（登山步道、騎乘路線）：照走了幾成（0–1）換成座標。
 * 範例路線的點是示意用的大概位置，不是實測軌跡。
 */
class ShareRoute(val points: List<Pair<Double, Double>>) {
    private val legs = points.zipWithNext().map { (a, b) -> LocationShare.distanceKm(a.first, a.second, b.first, b.second) }
    /** 路線圖上的長度（公里）。 */
    val lengthKm = legs.sum()
    /** 走了 fraction（0–1）時的位置。 */
    fun at(fraction: Double): Pair<Double, Double> {
        var left = fraction.coerceIn(0.0, 1.0) * lengthKm
        legs.forEachIndexed { i, leg ->
            if (left <= leg || i == legs.lastIndex) {
                val t = if (leg == 0.0) 0.0 else (left / leg).coerceIn(0.0, 1.0)
                val (a, b) = points[i] to points[i + 1]
                return a.first + (b.first - a.first) * t to a.second + (b.second - a.second) * t
            }
            left -= leg
        }
        return points.last()
    }
    val end get() = points.last()
}

/** 清單的一列：距目的地（沒有目的地時是距你）幾公里、粗估幾分到（沒在共享＝null）。 */
/**
 * 排位圖的一格：名次（照預估抵達；休息中、沒在共享排後面）、progress＝走了全程的幾成（0～1，起點到目的地），
 * lead＝在隊伍裡的前後（0＝最後面那位、1＝最前面那位；大家擠在全程一小段時，放大來看誰前誰後）。
 */
data class ShareRank(val place: Int, val row: ShareRow, val progress: Double, val lead: Double = 0.5)

data class ShareRow(val member: ShareMember, val km: Double, val eta: Int?) {
    val kmText get() = LocationShare.kmText(km)
    /** 在休息：停下滿兩分鐘（等紅燈這種短暫停下不算）；eta 是「出發後」還要幾分。 */
    val resting get() = LocationShare.resting(member)
    /** 快到了：2 分鐘內或 300 公尺內；休息中只看距離。 */
    val near get() = eta != null && (km <= 0.3 || (!resting && eta <= 2))
}

object LocationShare {
    /** 兩點直線距離（公里，球面）。 */
    fun distanceKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val rad = PI / 180
        val dLat = (lat2 - lat1) * rad; val dLng = (lng2 - lng1) * rad
        val a = sin(dLat / 2).pow(2) + cos(lat1 * rad) * cos(lat2 * rad) * sin(dLng / 2).pow(2)
        return 2 * 6371.0 * asin(sqrt(a))
    }

    /** 粗估平均時速（公里）：山路市區混合，騎車 18、公車 19、開車 21、走路 4；不知道就當開車。 */
    fun speedKmh(how: String) = when {
        "騎" in how -> 18.0; "公車" in how || "捷運" in how -> 19.0; "走" in how || "步行" in how -> 4.0; else -> 21.0
    }

    /** 粗估幾分到（至少 1 分）。 */
    fun etaMinutes(km: Double, how: String) = etaAt(km, speedKmh(how))
    fun etaAt(km: Double, kmh: Double) = max(1, (km / kmh * 60).roundToInt())

    /** 低於這個速度算停下（公里／時）：走路、登山上坡本來就慢，門檻低；騎車、開車 3。 */
    fun movingKmh(how: String) = if ("走" in how || "步行" in how) 0.5 else 3.0
    /** 停滿這麼久（秒）才算休息；更短的是等紅燈、讓車（使用者 2026-12-14 改成 2 分鐘）。 */
    const val REST_SEC = 120

    fun resting(m: ShareMember) = m.speedKmh != null && m.speedKmh < movingKmh(m.how) && m.stoppedSec >= REST_SEC

    /**
     * 估抵達用的速度（使用者 2026-12-14：騎乘「用平均車速」、「登山也改用平均速度」）：一律用這個人這趟的移動平均速度（不含休息），
     * 上下坡、等紅燈、休息都不會讓時間跳來跳去；休息中時間是「出發後還要幾分」。
     * 還沒有平均（剛出發）用當下速度；都沒有照交通方式的平均時速。
     */
    fun paceKmh(m: ShareMember): Double =
        m.avgKmh?.takeIf { it > 0.0 } ?: m.speedKmh?.takeIf { it >= movingKmh(m.how) } ?: speedKmh(m.how)

    /** 一位小數的公里數字（4.2、0.3）。 */
    fun kmText(km: Double) = ((km * 10).roundToInt() / 10.0).toString()

    /**
     * 清單：你在最前面，其他人照預計抵達（再照距離）排；沒在共享的人放最後、沒有預計抵達。
     * target＝集合點；null 時以你為中心（對話即時位置沒有集合點），算的是距你多遠。
     */
    fun rows(members: List<ShareMember>, target: SharePlace?): List<ShareRow> {
        val me = members.firstOrNull { it.me && it.sharing }
        return members.map { m ->
            val km = when {
                target != null -> m.leftKm ?: distanceKm(m.lat, m.lng, target.lat, target.lng)
                me != null && !m.me -> distanceKm(m.lat, m.lng, me.lat, me.lng)
                else -> 0.0
            }
            ShareRow(m, km, if (m.sharing && (target != null || !m.me)) etaAt(km, paceKmh(m)) else null)
        }.sortedWith(compareBy<ShareRow>({ !it.member.me }, { it.eta == null }, { it.eta ?: Int.MAX_VALUE }, { it.km }))
    }

    /** 唸誰快到了：照抵達先後。 */
    fun whoIsClose(rows: List<ShareRow>, you: String = "你"): List<Pair<String, Int?>> =
        byArrival(rows).map { (if (it.member.me) you else it.member.name) to it.eta }
    /** 照抵達先後排（休息中的人時間不準，排在還在移動的人後面）。 */
    fun byArrival(rows: List<ShareRow>) = rows.sortedWith(compareBy({ it.eta == null }, { it.resting }, { it.eta ?: Int.MAX_VALUE }))

    /**
     * 全員排位：名次照 [byArrival]；progress＝(全程−剩下)／全程。totalKm＝路線全長（登山步道、騎乘路線），
     * 不知道就拿最遠那位多一成當全程（大家都畫得進去）。
     */
    fun ranking(rows: List<ShareRow>, totalKm: Double? = null): List<ShareRank> {
        val total = totalKm?.takeIf { it > 0.0 } ?: ((rows.filter { it.eta != null }.maxOfOrNull { it.km } ?: 0.0) * 1.1).takeIf { it > 0.0 } ?: 1.0
        val on = rows.filter { it.eta != null }
        val front = on.minOfOrNull { it.km } ?: 0.0; val back = on.maxOfOrNull { it.km } ?: 0.0
        val span = back - front
        return byArrival(rows).mapIndexed { i, r ->
            ShareRank(i + 1, r, (1.0 - r.km / total).coerceIn(0.0, 1.0), if (span < 0.05) 0.5 else ((back - r.km) / span).coerceIn(0.0, 1.0))
        }
    }

    /** 交給車上／手機的導航 App（Google 地圖、Waze…）帶路：geo 網址。 */
    fun navUri(lat: Double, lng: Double, label: String) = "geo:0,0?q=$lat,$lng($label)"
    fun navUri(p: SharePlace) = navUri(p.lat, p.lng, p.name)

    /**
     * 對話即時位置 → 共享成員：只取有效、還在共享期限內、沒過時的最新一筆；meId＝自己的代號（對話裡自己是 "self"）。
     * 標記字＝名字第一個字。
     */
    fun fromLive(points: List<LiveMapPoint>, now: Long, meId: String = "self"): List<ShareMember> =
        LiveLocationMap.active(points, now).filter { !it.stale(now) }.map { p ->
            ShareMember(p.id, p.name, p.name.take(1), p.latitude, p.longitude, me = p.id == meId, updatedAt = p.updatedAt, until = p.until)
        }
}
