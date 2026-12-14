package com.example.wristai.car

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.ShareRank
import com.example.voiceai.talkcore.SharePlace
import java.util.Locale

/** 一個人的狀態，手機對話框與車機狀態頁共用：每項「標籤 → 內容」。 */
internal fun ShareRank.statusItems(target: SharePlace?, total: Int): List<Pair<String, String>> {
    val r = row; val m = r.member
    val state = when {
        r.eta == null -> if (m.me && !m.sharing) "已停止共享".tr else "沒在共享".tr
        r.resting -> "休息中 · 已停 {0} 分".trf(m.stoppedSec / 60)
        r.near -> "快到了".tr
        else -> m.how.takeIf { it.isNotBlank() }?.tr ?: "移動中".tr
    }
    return listOfNotNull(
        "名次".tr to "第 {0} 名 · 共 {1} 人".trf(place, total),
        "狀態".tr to state,
        r.eta?.let { (target?.let { "距{0}".trf(it.name.tr) } ?: "距你".tr) to "{0} 公里".trf(r.kmText) },
        r.eta?.let { "預計".tr to r.etaText() },
        m.avgKmh?.takeIf { it > 0.0 }?.let { "平均速度".tr to "{0} 公里／時".trf(kmh(it)) },
        m.speedKmh?.let { "目前速度".tr to "{0} 公里／時".trf(kmh(it)) },
    )
}

/** 唸出來的一句：「志明，第 6 名，休息中 · 已停 2 分，距漁人碼頭 23.6 公里，休息中 · 出發後約 64 分到」。 */
internal fun ShareRank.statusSpeech(target: SharePlace?, total: Int): String =
    (listOf(if (row.member.me) "你".tr else row.member.name.tr) + statusItems(target, total)
        .map { (k, v) -> if (k == "名次".tr) "第 {0} 名".trf(place) else if (k == "狀態".tr || k == "預計".tr) v else "$k $v" })
        .joinToString("，") + "。"

internal fun kmh(v: Double) = String.format(Locale.US, if (v >= 10) "%.0f" else "%.1f", v)

/**
 * 車機狀態頁的排位圖（系統範本不能自己畫，做成一張圖；車機會把圖裁成正方形，所以畫成正方形）：一人一行，名次＋名字，橫條從隊伍最後面到最前面（大家常擠在全程一小段），
 * 圓點是他現在在哪；被點的那位黃色，休息中琥珀色，沒在共享灰色。
 */
internal fun rankBitmap(ranks: List<ShareRank>, pick: String?, w: Int = 440, h: Int = 440): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val shown = ranks.take(8)
    val rowH = h.toFloat() / (shown.size.coerceAtLeast(1) + 1)
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = rowH * 0.42f; color = 0xFFE8EEF8.toInt(); typeface = Typeface.DEFAULT_BOLD }
    val dim = Paint(text).apply { color = 0xFF93A6C4.toInt(); typeface = Typeface.DEFAULT; textSize = rowH * 0.34f }
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = rowH * 0.12f; strokeCap = Paint.Cap.ROUND; color = 0xFF33476A.toInt() }
    val left = w * 0.36f; val right = w - rowH * 0.6f
    val on = shown.filter { it.row.eta != null }
    if (on.size > 1) {                                                                               // 放大成隊伍最後面到最前面
        c.drawText("最後".tr, left, rowH * 0.6f, dim)
        val tip = "最前 {0} 公里 → 🚩".trf(com.example.voiceai.talkcore.LocationShare.kmText(on.minOf { it.row.km }))
        c.drawText(tip, right - dim.measureText(tip), rowH * 0.6f, dim)
    }
    shown.forEachIndexed { i, k ->
        val y = rowH * (i + 1.5f)
        val name = if (k.row.member.me) "你".tr else k.row.member.name.tr
        val hot = k.row.member.id == pick
        c.drawText("${k.place}  $name", rowH * 0.2f, y + text.textSize * 0.35f, if (hot) Paint(text).apply { color = 0xFFFFD54F.toInt() } else text)
        c.drawLine(left, y, right, y, line)
        if (k.row.eta == null) return@forEachIndexed
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when { hot -> 0xFFFFD54F.toInt(); k.row.resting -> 0xFFF2994A.toInt(); k.row.member.me -> 0xFFFFF59D.toInt(); else -> 0xFF64B5F6.toInt() }
        }
        val x = left + (right - left) * k.lead.toFloat()
        c.drawLine(left, y, x, y, Paint(line).apply { color = dot.color; alpha = 140 })
        c.drawCircle(x, y, rowH * (if (hot) 0.3f else 0.22f), dot)
    }
    return bmp
}
