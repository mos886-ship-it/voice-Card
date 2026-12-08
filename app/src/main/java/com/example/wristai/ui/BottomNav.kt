package com.example.wristai.ui

import com.example.voiceai.shared.tr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.wristai.ui.theme.AppTheme
import com.example.wristai.ui.theme.Brand
import com.example.wristai.ui.theme.LayoutMode

enum class Tab(val route: String, private val quickLabel: String, private val overviewLabel: String) {
    HOME("tab:home", "今天".tr, "主頁".tr),
    RECORDS("tab:records", "錄音".tr, "錄音".tr),
    FOOD("tab:food", "飲食".tr, "飲食".tr),
    TRANSLATE("tab:translate", "翻譯".tr, "翻譯".tr),
    TALK("tab:talk", "通話".tr, "通話".tr),   // 使用者 2026-12-08：選單「對話」改「通話」
    SETTINGS("tab:settings", "設定".tr, "設定".tr);

    val label get() = when (AppTheme.layout) {
        LayoutMode.QUICK -> quickLabel
        LayoutMode.OVERVIEW -> overviewLabel
    }
}

@Composable
internal fun TalkGlyph(color: Color, size: androidx.compose.ui.unit.Dp = 20.dp, badge: Boolean = true) {
    Box {
        Canvas(Modifier.size(size)) {
            val w = this.size.width; val h = this.size.height; val s = 1.7.dp.toPx()
            // 左上的泡泡（實線）＋尾巴
            drawRoundRect(color, Offset(w * 0.04f, h * 0.10f), Size(w * 0.60f, h * 0.44f), CornerRadius(w * 0.14f), style = Stroke(s))
            drawLine(color, Offset(w * 0.18f, h * 0.54f), Offset(w * 0.12f, h * 0.70f), s, StrokeCap.Round)
            drawLine(color, Offset(w * 0.12f, h * 0.70f), Offset(w * 0.32f, h * 0.54f), s, StrokeCap.Round)
            // 右下的泡泡（實心）＋尾巴
            drawRoundRect(color, Offset(w * 0.40f, h * 0.40f), Size(w * 0.56f, h * 0.40f), CornerRadius(w * 0.13f))
            drawLine(color, Offset(w * 0.80f, h * 0.78f), Offset(w * 0.88f, h * 0.94f), s, StrokeCap.Round)
        }
        if (badge) TalkStatusDot(Modifier.align(Alignment.TopEnd))
    }
}

@Composable
internal fun TalkStatusDot(modifier: Modifier = Modifier) {
    val inCall by com.example.wristai.RemoteTalk.state.collectAsState()
    val calls by com.example.wristai.RemoteTalk.calls.collectAsState()
    val requests by com.example.wristai.TalkFriends.requests.collectAsState()
    val groups by com.example.wristai.TalkGroups.latest.collectAsState()
    val read by com.example.wristai.TalkGroups.read.collectAsState()
    val unread = remember(groups, read) { com.example.wristai.TalkGroups.totalUnread() }
    val color = when {
        inCall.connected -> Brand.Success
        calls.isNotEmpty() || requests.isNotEmpty() || unread > 0 -> Brand.Error
        else -> return
    }
    Box(modifier.size(8.dp).clip(CircleShape).background(color))
}

/** 翻译：「文A」两个字（中文→外文）。 */
@Composable
internal fun TranslateGlyph(color: Color) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("文", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
        Text("A", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
internal fun MicGlyph(color: Color, size: androidx.compose.ui.unit.Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = w * 0.09f
        drawRoundRect(color, Offset(w * 0.34f, h * 0.06f), Size(w * 0.32f, h * 0.52f), CornerRadius(w * 0.16f))
        drawArc(color, 0f, 180f, false, Offset(w * 0.2f, h * 0.24f), Size(w * 0.6f, h * 0.5f), style = Stroke(s, cap = StrokeCap.Round))
        drawLine(color, Offset(w * 0.5f, h * 0.74f), Offset(w * 0.5f, h * 0.92f), s, StrokeCap.Round)
    }
}

/** 饮食图示：一个碗 + 两缕热气。 */
@Composable
internal fun BowlGlyph(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val s = 2.dp.toPx()
        // 碗
        drawArc(color, 0f, 180f, true, Offset(w * 0.08f, h * 0.30f), Size(w * 0.84f, h * 0.62f))
        drawLine(color, Offset(w * 0.02f, h * 0.61f), Offset(w * 0.98f, h * 0.61f), s, StrokeCap.Round)
        // 热气
        for (x in listOf(0.38f, 0.62f)) {
            drawArc(color, 200f, 140f, false, Offset(w * (x - 0.08f), h * 0.02f), Size(w * 0.16f, h * 0.26f), style = Stroke(s * 0.8f, cap = StrokeCap.Round))
        }
    }
}
