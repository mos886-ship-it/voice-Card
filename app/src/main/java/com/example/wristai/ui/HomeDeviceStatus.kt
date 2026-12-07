package com.example.wristai.ui

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import com.example.voiceai.shared.I18n
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.PhoneRecorder
import com.example.wristai.WatchBattery
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat

@Composable
internal fun HomeStatusLayout(showSettings: Boolean, onSettings: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 15.dp, top = 8.dp)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                SimpleDateFormat("M 月 d 日 EEEE".tr, I18n.locale).format(rememberNowMinute().time),
                style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted,
                modifier = Modifier.weight(1f),
            )
            if (showSettings) IconCircle(Icons.Outlined.Settings, "設定".tr, onSettings)
            HomeDeviceStatus()
        }
        Box(Modifier.weight(1f)) { content() }
    }
}

private enum class DeviceKind { MIC, HEADPHONES, WATCH }

@Composable
private fun HomeDeviceStatus() {
    val context = LocalContext.current
    val watch = rememberWatchName()
    val battery by produceState<WatchBattery.Level?>(null, watch) {
        if (watch == null) { value = null; return@produceState }
        while (true) {
            value = WatchBattery.recent(context)
            delay(10_000)
        }
    }
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    var devices by remember(audioManager) { mutableStateOf(emptyList<AudioDeviceInfo>()) }
    DisposableEffect(audioManager) {
        fun refresh() {
            devices = audioManager?.getDevices(AudioManager.GET_DEVICES_ALL)?.toList().orEmpty()
        }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
        }
        audioManager?.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        refresh()
        onDispose { audioManager?.unregisterAudioDeviceCallback(callback) }
    }

    val input by PhoneRecorder.inputDevice.collectAsState()
    val recording by PhoneRecorder.active.collectAsState()
    val mics = devices.filter { it.isSource && it.type in externalMicTypes }
    val headphones = devices.filter { it.isSink && it.type in headphoneTypes }
        .distinctBy { it.productName.toString() }
    var previousInput by remember(recording?.meetingId) { mutableStateOf<AudioDeviceInfo?>(null) }
    var switchNotice by remember(recording?.meetingId) { mutableStateOf<String?>(null) }
    LaunchedEffect(input?.id, recording?.meetingId) {
        val current = input ?: return@LaunchedEffect
        val previous = previousInput
        previousInput = current
        if (previous != null && current.id != previous.id) {
            switchNotice = "收音已切換至 {0}".trf(micName(current))
        }
    }
    LaunchedEffect(switchNotice) {
        if (switchNotice != null) {
            delay(3_000)
            switchNotice = null
        }
    }

    var selected by remember { mutableStateOf<DeviceKind?>(null) }
    // 麥克風、耳機：點了開聲音裝置面板（選要用哪個）
    var panel by remember { mutableStateOf(false) }
    if (panel) AudioRoutePanel { panel = false }
    val details = when (selected) {
        DeviceKind.MIC -> buildList {
            input?.let { add("${micName(it)} · ${"使用中".tr}") }
            addAll(mics.filter { it.id != input?.id }.map { micName(it) })
        }
        DeviceKind.HEADPHONES -> headphones.map { it.productName.toString().ifBlank { "耳機".tr } }
        DeviceKind.WATCH -> watch?.let { name ->
            listOfNotNull(name, battery?.let { "${if (it.charging) "⚡ " else ""}${it.percent}%" })
        }.orEmpty()
        null -> emptyList()
    }
    Box {
        Row {
            DeviceButton("麥克風".tr, mics.isNotEmpty() || input != null, { panel = true }, active = input != null) {
                MicGlyph(it, 20.dp)
            }
            DeviceButton("耳機".tr, headphones.isNotEmpty(), { panel = true }) {
                HeadphonesGlyph(it)
            }
            DeviceButton("手錶".tr, watch != null, { selected = DeviceKind.WATCH },
                lowBattery = (battery?.percent ?: 100) < 20 && battery?.charging != true) {
                WatchGlyph(it)
            }
        }
        DropdownMenu(expanded = selected != null, onDismissRequest = { selected = null }) {
            Column(Modifier.widthIn(max = 240.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                details.ifEmpty { listOf("未連線".tr) }.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
        switchNotice?.let { notice ->
            val offset = with(LocalDensity.current) { 46.dp.roundToPx() }
            Popup(alignment = Alignment.TopEnd, offset = IntOffset(0, offset)) {
                Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 4.dp, shadowElevation = 4.dp) {
                    Text(notice, Modifier.widthIn(max = 240.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun DeviceButton(
    label: String,
    connected: Boolean,
    onClick: () -> Unit,
    active: Boolean = false,
    lowBattery: Boolean = false,
    icon: @Composable (Color) -> Unit,
) {
    val tint = when {
        lowBattery -> Brand.Warning
        active -> Brand.Cyan
        connected -> Brand.Text
        else -> Brand.TextMuted
    }
    val status = when {
        active -> "使用中".tr
        connected -> "已連線".tr
        else -> "未連線".tr
    }
    val surface = Brand.Surface
    val connectedDot = Brand.Success
    IconButton(
        onClick, Modifier.size(44.dp).semantics {
            contentDescription = label
            stateDescription = status
        },
        colors = IconButtonDefaults.iconButtonColors(containerColor = if (active) tint.copy(alpha = .15f) else Color.Transparent),
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            icon(tint)
            Canvas(Modifier.matchParentSize()) {
                if (connected) {
                    val point = Offset(size.width - 3.dp.toPx(), 3.dp.toPx())
                    drawCircle(surface, 4.dp.toPx(), point)
                    drawCircle(connectedDot, 2.7.dp.toPx(), point)
                } else {
                    val from = Offset(4.dp.toPx(), 4.dp.toPx())
                    val to = Offset(size.width - 4.dp.toPx(), size.height - 4.dp.toPx())
                    drawLine(surface, from, to, 3.6.dp.toPx(), StrokeCap.Round)
                    drawLine(tint, from, to, 1.4.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
private fun HeadphonesGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val unit = size.width / 20
        drawArc(tint, 180f, 180f, false, Offset(3 * unit, 3 * unit), Size(14 * unit, 14 * unit),
            style = Stroke(2 * unit, cap = StrokeCap.Round))
        drawRoundRect(tint, Offset(2 * unit, 10 * unit), Size(5 * unit, 7 * unit), CornerRadius(2 * unit))
        drawRoundRect(tint, Offset(13 * unit, 10 * unit), Size(5 * unit, 7 * unit), CornerRadius(2 * unit))
    }
}

@Composable
private fun WatchGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val unit = size.width / 20
        drawRoundRect(tint, Offset(7 * unit, unit), Size(6 * unit, 18 * unit), CornerRadius(2 * unit))
        drawRoundRect(Brand.Surface, Offset(4 * unit, 4 * unit), Size(12 * unit, 12 * unit), CornerRadius(3 * unit))
        drawRoundRect(tint, Offset(4 * unit, 4 * unit), Size(12 * unit, 12 * unit), CornerRadius(3 * unit),
            style = Stroke(1.7f * unit))
        drawLine(tint, Offset(10 * unit, 7 * unit), Offset(10 * unit, 10 * unit), 1.4f * unit, StrokeCap.Round)
        drawLine(tint, Offset(10 * unit, 10 * unit), Offset(12 * unit, 10 * unit), 1.4f * unit, StrokeCap.Round)
    }
}

private fun micName(device: AudioDeviceInfo): String =
    if (device.type == AudioDeviceInfo.TYPE_BUILTIN_MIC) "手機麥克風".tr
    else device.productName.toString().ifBlank { "麥克風".tr }

private val externalMicTypes = setOf(
    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY,
    AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
)

private val headphoneTypes = setOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
)
