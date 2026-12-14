package com.example.wristai.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.LocationShare
import com.example.voiceai.talkcore.SharePlace
import com.example.voiceai.talkcore.ShareRow
import com.example.voiceai.talkcore.ShareRank
import com.example.wristai.car.etaText
import com.example.wristai.car.statusItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * 登山、騎乘的位置共享卡（共用位置共享模組 [LocationShare]，跟車機 GPS、對話即時位置同一份算法）：
 * 你距目的地多遠、約幾分到、誰最快到；地圖不自己畫，按鈕交給導航 App 帶路。
 */
@Composable internal fun ShareNavCard(target: SharePlace, rows: List<ShareRow>, totalKm: Double? = null) {
    val context = LocalContext.current
    val me = rows.firstOrNull { it.member.me }
    val first = LocationShare.whoIsClose(rows.filter { !it.member.me }).firstOrNull()
    NightCard(150, Modifier.testTag("share-nav-card")) {
        NightTitle("📍 位置共享", "交給導航 App 帶路")
        H(8f)
        me?.let { Ink("你：距{0} {1} 公里".trf(target.name.tr, it.kmText) + " · " + it.etaText(), 13.6f, ice, 800, 20f) }
        first?.let { Ink("最快到：{0} · 約 {1} 分".trf(it.first, it.second ?: 0), 12.5f, steel, 500, 19f) }
        rows.filter { it.resting && !it.member.me }.takeIf { it.isNotEmpty() }?.let { rest ->       // 休息中的人：時間是出發後還要幾分
            Ink("休息中：{0}".trf(rest.joinToString("、") { "{0}（出發後約 {1} 分）".trf(it.member.name, it.eta ?: 0) }), 12.5f, amber, 600, 19f)
        }
        H(12f)
        ShareRankChart(target, LocationShare.ranking(rows, totalKm))
        H(10f)
        Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).background(mint, Paper.round(12.dp)).testTag("share-nav")
            .clickable {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LocationShare.navUri(target.lat, target.lng, target.name.tr)))) }
                    .onFailure { android.widget.Toast.makeText(context, "沒有可用的導航 App".tr, android.widget.Toast.LENGTH_SHORT).show() }
            }, contentAlignment = Alignment.Center) {
            Ink("🧭 導航到{0}".trf(target.name.tr), 14.4f, Paper.navy, 900)
        }
    }
}

/** 群組登山／騎乘進行中：把隊友位置發布給車機（[com.example.wristai.car.TrackShare]），離開活動頁就清掉。 */
@Composable internal fun PublishTrackShare(kind: String, group: String, target: SharePlace, members: List<com.example.voiceai.talkcore.ShareMember>,
                                            totalKm: Double? = null) {
    androidx.compose.runtime.SideEffect { com.example.wristai.car.TrackShare.publish(kind, group, target, members, totalKm) }
    androidx.compose.runtime.DisposableEffect(kind) { onDispose { com.example.wristai.car.TrackShare.clear(kind) } }
}

/**
 * 全員排位圖：上面一條從起點到目的地的線，每個人一個圓點（擠在一起就往上疊）；下面照抵達先後列名次、距離、約幾分。
 * 點圓點或名字：跳出那個人的狀態（名次、狀態、距離、預計、平均與目前速度）。
 */
@Composable internal fun ShareRankChart(target: SharePlace, ranks: List<ShareRank>) {
    var picked by remember { mutableStateOf<ShareRank?>(null) }
    val total = ranks.size
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Ink("🏁 排位", 13.6f, snow, 900, mod = Modifier.weight(1f)); Ink("點人看狀態", 11.5f, slate, 600)
    }
    H(6f)
    val on = ranks.filter { it.row.eta != null }
    // 全程：起點到目的地一條線，隊伍目前佔的那一段亮起來
    if (on.isNotEmpty()) {
        val lo = on.minOf { it.progress }.toFloat(); val hi = on.maxOf { it.progress }.toFloat()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Ink("起點".tr, 11f, steel, 600); W(6f)
            BoxWithConstraints(Modifier.weight(1f).height(10.dp).testTag("rank-route")) {
                Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(4.dp).background(track, CircleShape))
                Box(Modifier.align(Alignment.CenterStart).width((maxWidth.value * hi).dp).height(4.dp).background(mint.copy(alpha = .45f), CircleShape))
                Box(Modifier.align(Alignment.CenterStart).offset(x = (maxWidth.value * lo).dp)
                    .width((maxWidth.value * (hi - lo)).coerceAtLeast(10f).dp).height(10.dp).background(amber, CircleShape))
            }
            W(6f); Ink("🚩 " + target.name.tr, 11f, steel, 600)
        }
        H(10f)
    }
    // 隊伍：放大成最後面到最前面，圓點照前後排；跟同一層上一個太近就往上一層（最多三層）
    val dot = 26f; val gap = 28f
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("rank-track")) {
        val width = maxWidth.value - dot
        val lanes = IntArray(ranks.size); val lastX = FloatArray(3) { -999f }
        on.sortedBy { it.lead }.forEach { k ->
            val x = (width * k.lead).toFloat()
            val lane = (0 until 3).firstOrNull { x - lastX[it] >= gap } ?: (0 until 3).minByOrNull { lastX[it] }!!
            lastX[lane] = x; lanes[ranks.indexOf(k)] = lane
        }
        val laneCount = (ranks.indices.filter { ranks[it].row.eta != null }.maxOfOrNull { lanes[it] } ?: 0) + 1
        Column {
            Box(Modifier.fillMaxWidth().height((laneCount * 30 + 4).dp)) {
                Box(Modifier.align(Alignment.BottomStart).padding(horizontal = (dot / 2).dp, vertical = (dot / 2 - 1.5f).dp)
                    .fillMaxWidth().height(3.dp).background(track, CircleShape))
                ranks.forEachIndexed { i, k ->
                    if (k.row.eta == null) return@forEachIndexed
                    Box(Modifier.align(Alignment.BottomStart)
                        .offset(x = (width * k.lead).toFloat().dp, y = (-(lanes[i] * 30)).dp)
                        .size(dot.dp).background(rankColor(k), CircleShape).clickable { picked = k }.testTag("rank-dot-" + k.row.member.id),
                        contentAlignment = Alignment.Center) {
                        Ink(if (k.row.member.me) "你".tr else dotMark(k.row.member.name.tr), 11.5f, Paper.navy, 900)
                    }
                }
            }
            H(3f)
            if (on.size > 1) Row(Modifier.fillMaxWidth()) {
                Ink("最後 {0} 公里".trf(LocationShare.kmText(on.maxOf { it.row.km })), 11f, steel, 600, mod = Modifier.weight(1f))
                Ink("最前 {0} 公里 → 🚩".trf(LocationShare.kmText(on.minOf { it.row.km })), 11f, steel, 600)
            }
        }
    }
    H(8f)
    ranks.forEach { k ->
        val r = k.row
        val name = if (r.member.me) "你".tr else r.member.name.tr
        val right = when {
            r.eta == null -> "沒在共享".tr
            r.resting -> "{0} 公里".trf(r.kmText) + " · " + "休息中".tr
            else -> "{0} 公里".trf(r.kmText) + " · " + "約 {0} 分到".trf(r.eta ?: 0)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 34.dp).clickable { picked = k }.testTag("rank-row-" + r.member.id),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp).background(rankColor(k), CircleShape), contentAlignment = Alignment.Center) {
                Ink("${k.place}", 11.5f, Paper.navy, 900)
            }
            W(9f)
            Ink(name, 13.4f, if (r.member.me) amber else snow, 800, mod = Modifier.weight(1f))
            Ink(right, 12.4f, if (r.resting) amber else ice, 600)
            W(4f); Ink("›", 14f, slate, 700)
        }
    }
    picked?.let { k ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { picked = null }) {
            Column(Modifier.fillMaxWidth().background(night, RoundedCornerShape(18.dp)).padding(18.dp).testTag("rank-status")) {
                Ink((if (k.row.member.me) "你".tr else k.row.member.name.tr) + " · " + "第 {0} 名".trf(k.place), 17f, snow, 900)
                H(10f)
                k.statusItems(target, total).forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Ink(label, 13f, steel, 600, mod = Modifier.width(96.dp)); Ink(value, 13.6f, if (k.row.resting) amber else ice, 700)
                    }
                }
                H(12f)
                Box(Modifier.fillMaxWidth().heightIn(min = 42.dp).background(mint, Paper.round(12.dp)).clickable { picked = null }.testTag("rank-close"),
                    contentAlignment = Alignment.Center) { Ink("知道了", 14f, Paper.navy, 900) }
            }
        }
    }
}

/** 圓點上的字：中文名字用最後一個字（建宏→宏），英文、韓文拼音用第一個字母。 */
private fun dotMark(name: String): String = if (name.any { it.code in 0x2E80..0x9FFF }) name.takeLast(1) else name.take(1).uppercase()

/** 你黃色、休息中橘色、快到了綠色、其他藍色。 */
private fun rankColor(k: ShareRank): Color = when {
    k.row.member.me -> Color(0xFFFFD54F); k.row.resting -> Color(0xFFF2994A); k.row.near -> Color(0xFF3ED598); else -> Color(0xFF7EB6F2)
}
