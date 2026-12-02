package com.example.wristai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import kotlin.math.abs

private data class ArcItem(val tab: Tab, val x: Int, val y: Int, val inner: Boolean = false)

private val arcItems = listOf(
    ArcItem(Tab.HOME, 0, -120),
    ArcItem(Tab.RECORDS, 25, -61, inner = true),
    ArcItem(Tab.FOOD, 60, -104),
    ArcItem(Tab.TRANSLATE, 104, -60),
    ArcItem(Tab.TALK, 61, -25, inner = true),
    ArcItem(Tab.SETTINGS, 120, 0),
)

@Composable
internal fun BoxScope.RadialNavigation(
    current: Tab,
    left: Boolean,
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    onSide: (Boolean) -> Unit,
    onSelect: (Tab) -> Unit,
) {
    val anchor = if (left) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight
    val inward = if (left) 1 else -1
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    var hovered by remember { mutableStateOf<Tab?>(null) }
    val latestOpen by rememberUpdatedState(open)
    val setOpen by rememberUpdatedState(onOpen)
    val changeSide by rememberUpdatedState(onSide)
    val select by rememberUpdatedState<(Tab) -> Unit> { tab ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onOpen(false)
        onSelect(tab)
    }
    if (open) {
        BackHandler { onOpen(false) }
        Box(
            Modifier.matchParentSize().background(Color.Black.copy(alpha = .55f))
                .clickable(role = Role.Button) { onOpen(false) }
                .semantics { contentDescription = "關閉選單".tr },
        )
    }

    for (item in arcItems) {
        val delay = if (item.inner) 0 else 25 + arcItems.indexOf(item) * 15
        val progress by animateFloatAsState(
            if (open) 1f else 0f,
            tween(if (open) 210 else 150, delayMillis = if (open) delay else 0),
            label = "arcPosition",
        )
        val scale by animateFloatAsState(if (hovered == item.tab) 1.18f else 1f, label = "arcSelection")
        val surface = if (item.inner) colors.primary else colors.surface
        val ink = if (item.inner) colors.onPrimary else colors.onSurface
        val highlight = if (item.inner) colors.onPrimary else colors.primary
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
                        if (hovered == item.tab) 3.dp else 1.dp,
                        if (hovered == item.tab) highlight else colors.outline.copy(alpha = .6f),
                        CircleShape,
                    )
                    .clickable(enabled = open, role = Role.Button) { select(item.tab) }
                    .semantics { contentDescription = item.tab.label; selected = current == item.tab },
                contentAlignment = Alignment.Center,
            ) {
                NavigationGlyph(item.tab, ink)
                if (current == item.tab) {
                    Box(Modifier.align(Alignment.TopStart).padding(6.dp).size(8.dp)
                        .background(highlight, CircleShape))
                }
            }
        }
    }

    Box(
        Modifier.align(anchor).padding(15.dp).size(60.dp)
            .shadow(7.dp, CircleShape).clip(CircleShape)
            .background((if (open) colors.surfaceVariant else colors.primary).copy(alpha = .82f))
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
                            val target = arcItems.minBy { item ->
                                (point - Offset((inward * item.x).dp.toPx(), item.y.dp.toPx())).getDistance()
                            }.takeIf { item ->
                                (point - Offset((inward * item.x).dp.toPx(), item.y.dp.toPx())).getDistance() <= 25.dp.toPx()
                            }?.tab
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
            },
        contentAlignment = Alignment.Center,
    ) {
        if (open) Icon(Icons.Filled.Close, null, tint = colors.onSurface)
        else {
            NavigationGlyph(current, colors.onPrimary)
            if (current != Tab.TALK) TalkStatusDot(Modifier.align(Alignment.TopEnd).padding(9.dp))
        }
    }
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
