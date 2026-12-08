package com.example.wristai.ui

import android.animation.ValueAnimator

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.wristai.RemoteTalk
import com.example.wristai.TalkFriends
import com.example.wristai.TalkGroups
import kotlinx.coroutines.delay
import kotlin.math.abs

private enum class ArcAction(val title: String) { UP("上一層"), HOME("回首頁") }

private data class ArcItem(
    val tab: Tab,
    val x: Int,
    val y: Int,
    val inner: Boolean = false,
    val section: Int? = null,
    val action: ArcAction? = null,
)

/**
 * 2026-12-07 使用者回報「不知道該按哪個」：原本兩圈純圖示 → 全部排在同一條弧上，每顆旁邊有文字。
 * 弧從正上方（第一顆）排到正側邊（最後一顆），半徑 [ARC_RADIUS]；文字在泡泡外側（往畫面中間）。
 */
private const val ARC_RADIUS = 200f
private const val LABEL_GAP = 48f

private fun arcPositions(n: Int): List<Pair<Int, Int>> = List(n) { i ->
    val a = Math.toRadians(90.0 - 90.0 * i / (n - 1).coerceAtLeast(1))
    (ARC_RADIUS * kotlin.math.cos(a)).toInt() to (-ARC_RADIUS * kotlin.math.sin(a)).toInt()
}

private val arcItems = listOf(Tab.HOME, Tab.RECORDS, Tab.FOOD, Tab.TRANSLATE, Tab.TALK, Tab.SETTINGS)
    .zip(arcPositions(6)) { tab, (x, y) -> ArcItem(tab, x, y) }

internal enum class NavigationLevel { HOME, FEATURE, SECTION }

@Composable
internal fun BoxScope.RadialNavigation(
    current: Tab,
    level: NavigationLevel,
    left: Boolean,
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    onSide: (Boolean) -> Unit,
    onFeature: (Tab) -> Unit,
    onSection: (Int) -> Unit,
    onUp: () -> Unit,
    onHome: () -> Unit,
) {
    val anchor = if (left) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight
    val inward = if (left) 1 else -1
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val cueAlpha = remember { Animatable(0f) }
    LaunchedEffect(current, open) {
        cueAlpha.snapTo(0f)
        if (current != Tab.HOME || open) return@LaunchedEffect
        val prefs = context.getSharedPreferences("wristai_ui", 0)
        if (prefs.getBoolean("radial_cue_seen", false)) return@LaunchedEffect
        prefs.edit().putBoolean("radial_cue_seen", true).apply()
        cueAlpha.snapTo(1f)
        if (ValueAnimator.areAnimatorsEnabled()) {
            repeat(2) {
                cueAlpha.animateTo(.32f, tween(520))
                cueAlpha.animateTo(1f, tween(520))
            }
        } else {
            delay(1_600)
        }
        cueAlpha.snapTo(0f)
    }
    val sections = Hubs.sections(current)
    val selectedSection = Hubs.selection(current)
    val currentSection = sections.getOrNull(selectedSection)
        ?.takeIf { level == NavigationLevel.SECTION || selectedSection != 0 }
    val items = remember(current, level) {
        if (level == NavigationLevel.HOME) arcItems
        else {
            // 子分頁在前，最後是「上一層」「回首頁」（靠近側邊、拇指最好按）
            val positions = arcPositions(sections.size + 2)
            sections.indices.map { index ->
                val (x, y) = positions[index]
                ArcItem(current, x, y, section = index)
            } + listOf(
                ArcItem(current, positions[sections.size].first, positions[sections.size].second, inner = true, action = ArcAction.UP),
                ArcItem(current, positions[sections.size + 1].first, positions[sections.size + 1].second, inner = true, action = ArcAction.HOME),
            )
        }
    }
    var hovered by remember { mutableStateOf<ArcItem?>(null) }
    val latestOpen by rememberUpdatedState(open)
    val setOpen by rememberUpdatedState(onOpen)
    val changeSide by rememberUpdatedState(onSide)
    val latestItems by rememberUpdatedState(items)
    val select by rememberUpdatedState<(ArcItem) -> Unit> { item ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        when {
            item.action == ArcAction.UP -> onUp()
            item.action == ArcAction.HOME -> onHome()
            item.section != null -> onSection(item.section)
            else -> onFeature(item.tab)
        }
    }
    val talkBadges = if (open && level != NavigationLevel.HOME && current == Tab.TALK) TalkSectionBadges() else emptyList()
    if (open) {
        BackHandler { if (level == NavigationLevel.HOME) onOpen(false) else onUp() }
        Box(
            Modifier.matchParentSize().background(Color.Black.copy(alpha = .55f))
                .clickable(role = Role.Button) { onOpen(false) }
                .semantics { contentDescription = "關閉選單".tr },
        )
    }

    for ((index, item) in items.withIndex()) {
        val child = item.section?.let(sections::get)
        val badge = item.section?.let(talkBadges::getOrNull)?.takeIf { it > 0 }
        val isCurrent = item.action == null && (item.section?.let { it == selectedSection } ?: (current == item.tab))
        val delay = if (item.inner) 0 else 25 + index * 15
        val progress by animateFloatAsState(
            if (open) 1f else 0f,
            tween(if (open) 210 else 150, delayMillis = if (open) delay else 0),
            label = "arcPosition",
        )
        val accent = item.inner || child != null && isCurrent
        val scale by animateFloatAsState(if (hovered == item) 1.18f else 1f, label = "arcSelection")
        val surface = if (accent) colors.primary else colors.surface
        val ink = if (accent) colors.onPrimary else colors.onSurface
        val highlight = if (accent) colors.onPrimary else colors.primary
        AnimatedVisibility(
            visible = open,
            modifier = Modifier.align(anchor).padding(20.dp)
                .offset((inward * item.x * progress).dp, (item.y * progress).dp),
            enter = fadeIn(tween(150, delayMillis = delay)),
            exit = fadeOut(tween(150)),
        ) {
            Box(
                Modifier.size(50.dp).scale(scale * (.4f + .6f * progress))
                    .shadow(6.dp, CircleShape).clip(CircleShape).background(surface)
                    .border(
                        if (hovered == item) 3.dp else 1.dp,
                        if (hovered == item) highlight else colors.outline.copy(alpha = .6f),
                        CircleShape,
                    )
                    .clickable(enabled = open, role = Role.Button) { select(item) }
                    .semantics {
                        val label = item.action?.title?.tr ?: child?.label ?: item.tab.label
                        contentDescription = if (badge != null) "$label · $badge" else label
                        selected = isCurrent
                    },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    item.action == ArcAction.UP -> Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = ink)
                    item.action == ArcAction.HOME -> NavigationGlyph(Tab.HOME, ink)
                    child != null -> SectionGlyph(child, ink)
                    else -> NavigationGlyph(item.tab, ink)
                }
                if (badge != null) {
                    Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(7.dp).background(colors.error, CircleShape))
                } else if (isCurrent && child == null) {
                    Box(Modifier.align(Alignment.TopStart).padding(6.dp).size(8.dp)
                        .background(highlight, CircleShape))
                }
            }
        }
    }

    // 每顆泡泡的文字（外側、往畫面中間），點文字也可以
    for (item in items) {
        val child = item.section?.let(sections::get)
        val isCurrent = item.action == null && (item.section?.let { it == selectedSection } ?: (current == item.tab))
        val label = item.action?.title?.tr ?: child?.label ?: item.tab.label
        val r = kotlin.math.hypot(item.x.toFloat(), item.y.toFloat()).coerceAtLeast(1f)
        val k = (r + LABEL_GAP) / r
        val labelProgress by animateFloatAsState(if (open) 1f else 0f, tween(if (open) 240 else 120), label = "arcLabel")
        AnimatedVisibility(
            visible = open,
            modifier = Modifier.align(anchor).padding(20.dp)
                .offset((inward * (item.x * k - 11f) * labelProgress).dp, (item.y * k * labelProgress).dp)
                .size(72.dp, 50.dp).clearAndSetSemantics { },
            enter = fadeIn(tween(180, delayMillis = 60)),
            exit = fadeOut(tween(100)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(label, maxLines = 1, style = MaterialTheme.typography.labelLarge,
                    color = if (isCurrent) colors.onPrimary else colors.onSurface,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp))
                        .background((if (isCurrent) colors.primary else colors.surface).copy(alpha = .92f))
                        .clickable(enabled = open) { select(item) }
                        .padding(horizontal = 8.dp, vertical = 3.dp))
            }
        }
    }

    if (cueAlpha.value > 0f && !open && current == Tab.HOME) {
        Box(Modifier.align(anchor).padding(11.dp).size(68.dp)
            .border(2.dp, colors.onSurface.copy(alpha = .72f * cueAlpha.value), CircleShape))
    }
    Box(
        Modifier.align(anchor).padding(15.dp).size(60.dp)
            .shadow(7.dp, CircleShape).clip(CircleShape)
            .background((if (open) colors.surfaceVariant else colors.primary).copy(alpha = .94f))
            .border(1.dp, (if (open) colors.onSurface else colors.onPrimary).copy(alpha = .65f), CircleShape)
            .pointerInput(left, haptic) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    down.consume()
                    val start = down.position
                    var delta = Offset.Zero
                    var cancelled = false
                    // A quick horizontal swipe changes sides. Holding first opens slide selection.
                    val releasedEarly = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) {
                                cancelled = true
                                break
                            }
                            delta = change.position - start
                            change.consume()
                        } while (change.pressed)
                        true
                    }
                    if (cancelled) return@awaitEachGesture
                    if (releasedEarly == true) {
                        if (!latestOpen && delta.x * inward > 42.dp.toPx() && abs(delta.x) > abs(delta.y) * 1.5f) {
                            changeSide(!left)
                        } else if (delta.getDistance() <= viewConfiguration.touchSlop) {
                            setOpen(!latestOpen)
                        }
                        return@awaitEachGesture
                    }

                    setOpen(true)
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            val point = change.position - Offset(size.width / 2f, size.height / 2f)
                            val target = latestItems.minByOrNull { item ->
                                (point - Offset((inward * item.x).dp.toPx(), item.y.dp.toPx())).getDistance()
                            }?.takeIf { item ->
                                (point - Offset((inward * item.x).dp.toPx(), item.y.dp.toPx())).getDistance() <= 25.dp.toPx()
                            }
                            if (target != hovered && target != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            hovered = target
                            change.consume()
                            if (!change.pressed) {
                                if (target != null) select(target)
                                break
                            }
                        }
                    } finally {
                        hovered = null
                    }
                }
            }
            .clickable(role = Role.Button) { onOpen(!open) }
            .semantics {
                contentDescription = if (open) "關閉選單".tr else "${"開啟選單".tr} · ${current.label}"
                currentSection?.let { stateDescription = it.label }
            },
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (open) colors.onSurface else colors.onPrimary
        // 打開時是 ✕（收起）；收著時是所在頁的圖示＋「選單」兩個字，免得跟弧上的「今天」房子搞混
        if (open) Icon(Icons.Filled.Close, null, tint = tint, modifier = Modifier.size(26.dp))
        else androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                if (currentSection != null) SectionGlyph(currentSection, tint)
                else NavigationGlyph(current, tint)
            }
            Text("選單".tr, color = tint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        if (!open && current != Tab.TALK) {
            TalkStatusDot(Modifier.align(Alignment.TopEnd).padding(9.dp))
        }
    }
}

@Composable
private fun SectionGlyph(section: Hubs.Section, tint: Color) {
    when (section.title) {
        "錄音" -> MicGlyph(tint)
        "翻譯" -> TranslateGlyph(tint)
        "聊天" -> TalkGlyph(tint, badge = false)
        "分析" -> Waveform(Modifier.size(23.dp), tint, bars = 4)
        else -> Icon(section.icon, null, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun TalkSectionBadges(): List<Int> {
    val latest by TalkGroups.latest.collectAsState()
    val read by TalkGroups.read.collectAsState()
    val groups by TalkGroups.groups.collectAsState()
    val invites by TalkGroups.invites.collectAsState()
    val requests by TalkFriends.requests.collectAsState()
    val calls by RemoteTalk.calls.collectAsState()
    val unread = remember(latest, read, groups) { TalkGroups.totalUnread() }
    return listOf(requests.size, unread + invites.size, calls.count { !it.live })
}

@Composable
private fun NavigationGlyph(tab: Tab, tint: Color) {
    when (tab) {
        Tab.HOME -> Icon(Icons.Filled.Home, null, tint = tint, modifier = Modifier.size(24.dp))
        Tab.RECORDS -> MicGlyph(tint)
        Tab.FOOD -> BowlGlyph(tint)
        Tab.TRANSLATE -> TranslateGlyph(tint)
        Tab.TALK -> TalkGlyph(tint)
        Tab.SETTINGS -> Icon(Icons.Outlined.Settings, null, tint = tint, modifier = Modifier.size(24.dp))
    }
}
