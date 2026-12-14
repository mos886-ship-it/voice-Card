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
import com.example.wristai.car.etaText

/**
 * 登山、騎乘的位置共享卡（共用位置共享模組 [LocationShare]，跟車機 GPS、對話即時位置同一份算法）：
 * 你距目的地多遠、約幾分到、誰最快到；地圖不自己畫，按鈕交給導航 App 帶路。
 */
@Composable internal fun ShareNavCard(target: SharePlace, rows: List<ShareRow>) {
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
@Composable internal fun PublishTrackShare(kind: String, group: String, target: SharePlace, members: List<com.example.voiceai.talkcore.ShareMember>) {
    androidx.compose.runtime.SideEffect { com.example.wristai.car.TrackShare.publish(kind, group, target, members) }
    androidx.compose.runtime.DisposableEffect(kind) { onDispose { com.example.wristai.car.TrackShare.clear(kind) } }
}
