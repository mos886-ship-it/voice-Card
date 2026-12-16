package com.example.voiceai.talkcore

import kotlin.math.*

enum class LocationDuration(val durationMs: Long?, val label: String) {
    FIFTEEN_MINUTES(15 * 60_000L, "15 分鐘"), SIXTY_MINUTES(60 * 60_000L, "60 分鐘"),
    EIGHT_HOURS(8 * 60 * 60_000L, "8 小時"), CONTINUOUS(null, "持續分享");
    fun deadline(start: Long): Long = durationMs?.let { if (start > Long.MAX_VALUE - it) Long.MAX_VALUE else start + it } ?: Long.MAX_VALUE
    fun packetLease(remaining: Long): Long = remaining.coerceIn(1L, DirectChatPacket.SHARE_MS)
}

data class LiveMapPoint(val id: String, val name: String, val latitude: Double, val longitude: Double, val updatedAt: Long, val until: Long) {
    fun stale(now: Long) = now - updatedAt > DirectChatPacket.STALE_MS || updatedAt > now + 30_000L
}
data class MapPosition(val point: LiveMapPoint, val x: Double, val y: Double)
data class LiveMapViewport(val zoom: Int, val centerX: Double, val centerY: Double, val points: List<MapPosition>)

data class MapCamera(val zoom: Int,val x: Double,val y: Double) {
    fun move(dx: Double,dy: Double,levels: Int): MapCamera {
        val world = 256.0 * (1 shl zoom)
        return MapCamera((zoom+levels).coerceIn(0,17),x-dx/world,(y-dy/world).coerceIn(0.0,1.0))
    }
    fun applyTo(auto: LiveMapViewport) = LiveMapViewport(zoom,x,y,auto.points.map {
        it.copy(x=it.x+round(x-it.x))
    })
}

object LiveLocationMap {
    fun x(lon: Double) = (lon + 180.0) / 360.0
    fun y(lat: Double): Double {
        val rad = lat.coerceIn(-85.05112878,85.05112878) * PI / 180
        return (1 - ln(tan(rad) + 1/cos(rad)) / PI) / 2
    }
    fun active(points: List<LiveMapPoint>, now: Long): List<LiveMapPoint> = points
        .filter { it.id.isNotBlank() && LocationDraft(it.latitude,it.longitude).valid }
        .groupBy { it.id }.map { (_, rows) -> rows.maxBy { it.updatedAt } }
        .filter { it.until > now }.sortedBy { it.id }

    fun viewport(points: List<LiveMapPoint>, width: Int, height: Int): LiveMapViewport? {
        if (points.isEmpty() || width < 160 || height < 160) return null
        val xs = points.map { x(it.longitude) }.sorted()
        val gap = xs.indices.maxBy { i -> (if (i == xs.lastIndex) xs[0] + 1 else xs[i+1]) - xs[i] }
        val start = xs[(gap+1) % xs.size]
        val projected = points.map { p -> MapPosition(p, x(p.longitude).let { if(it < start) it+1 else it }, y(p.latitude)) }
        val left = projected.minOf { it.x }; val right = projected.maxOf { it.x }
        val top = projected.minOf { it.y }; val bottom = projected.maxOf { it.y }
        val zx = log2((width - 100).toDouble() / (256 * (right-left).coerceAtLeast(1e-8)))
        val zy = log2((height - 100).toDouble() / (256 * (bottom-top).coerceAtLeast(1e-8)))
        return LiveMapViewport(floor(minOf(zx,zy)).toInt().coerceIn(0,17), (left+right)/2, (top+bottom)/2, projected)
    }
}
