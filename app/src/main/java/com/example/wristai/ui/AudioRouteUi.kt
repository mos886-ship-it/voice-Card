package com.example.wristai.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.AudioDev
import com.example.voiceai.talkcore.AudioRoute
import com.example.voiceai.talkcore.AudioScene
import com.example.wristai.AudioRoutes
import com.example.wristai.ui.theme.Brand

/**
 * 「聲音裝置」按鈕：一行字寫現在用的收音和聲音（🎤 收音麥克風 · 🔊 AirPods），點開是選裝置的面板。
 * 錄音、即時翻譯、通話、設定都放同一顆；剛連上藍牙麥克風會在按鈕下面問「要改用…嗎？」。
 */
@Composable
fun AudioRouteButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val st by AudioRoutes.state.collectAsState()
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { AudioRoutes.init(context); AudioRoutes.refresh(context) }
    LaunchedEffect(st.notice) {
        st.notice?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show(); AudioRoutes.clearNotice() }
    }
    Column(modifier) {
        val shape = RoundedCornerShape(50)
        Row(Modifier.clip(shape).background(Brand.SurfaceHigh).border(1.dp, Brand.Outline, shape)
            .clickable { AudioRoutes.refresh(context); open = true }.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(AudioRoute.summary(st.choice, AudioRoutes.text), style = MaterialTheme.typography.labelLarge,
                color = Brand.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("  ▾", style = MaterialTheme.typography.labelLarge, color = Brand.TextMuted)
        }
        st.ask?.let { dev ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("要改用{0}收音嗎？".trf(AudioRoute.label(dev, true, AudioRoutes.text)),
                    style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted, modifier = Modifier.weight(1f, fill = false))
                TextButton({ AudioRoutes.select(context, true, dev) }) { Text("改用".tr, color = Brand.Cyan) }
                TextButton({ AudioRoutes.dismissAsk() }) { Text("不用".tr, color = Brand.TextMuted) }
            }
        }
    }
    if (open) AudioRoutePanel { open = false }
}

/** 選裝置的面板：兩排，收音、聲音；只列現在連著的，點一下就切（用到一半也可以）。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AudioRoutePanel(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val st by AudioRoutes.state.collectAsState()
    val pick = remember(st) { AudioRoutes.pick(context) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Brand.Surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("聲音裝置".tr, style = MaterialTheme.typography.titleLarge, color = Brand.Text)
            Text(when (st.scene) {
                AudioScene.RECORD -> "錄音中：點一下就換，錄音不會中斷".tr
                AudioScene.TRANSLATE -> "翻譯中：點一下就換".tr
                AudioScene.CALL -> "通話中：藍牙耳機會同時當麥克風和聲音；藍牙喇叭只能播放，通話不能用".tr
                AudioScene.READ -> "錄音、翻譯、通話都用這組；沒連著時自動改用手機".tr
            }, style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
            Spacer(Modifier.height(16.dp))
            Section("收音".tr, st.inputs, st.choice.input, pick.input, true)
            Spacer(Modifier.height(14.dp))
            Section("聲音".tr, st.outputs, st.choice.output, pick.output, false)
            if (st.choice.watch) {
                Spacer(Modifier.height(12.dp))
                Text("手錶自己錄，錄完傳回手機。按錄音時手錶會跳通知，點一下才開始。即時翻譯、通話照樣用手機或耳機。".tr,
                    style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
            }
            if (st.choice.btCall) {
                Spacer(Modifier.height(12.dp))
                Text("藍牙耳機的麥克風是電話音質（較不清楚），聲音也會從同一副耳機出來；音樂會暫停。".tr,
                    style = MaterialTheme.typography.bodySmall, color = Brand.Warning)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Section(title: String, devs: List<AudioDev>, used: AudioDev?, picked: String?, isInput: Boolean) {
    val auto = picked == null
    val context = LocalContext.current
    Text((if (isInput) "🎤 " else "🔊 ") + title, style = MaterialTheme.typography.titleSmall, color = Brand.Text)
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ToggleChip("自動".tr, auto) { if (!auto) AudioRoutes.select(context, isInput, null) }
        // 點過、但現在沒連著的：留一顆實心的「（沒連著）」，知道自己選過什麼；連上就會自動用它
        if (picked != null && devs.none { AudioRoute.matches(picked, it) }) {
            val kind = runCatching { com.example.voiceai.talkcore.AudioKind.valueOf(picked.substringBefore(':').uppercase()) }.getOrNull()
            if (kind != null) {
                val ghost = AudioDev(kind, picked.substringAfter(':').removePrefix("*"))
                ToggleChip(AudioRoute.label(ghost, isInput, AudioRoutes.text) + "（" + "沒連著".tr + "）", true) {}
            }
        }
        for (d in devs) {
            // 實心 = 使用者點的；✓ = 自動挑的（或點的那個沒連著、暫時改用的）
            val on = picked != null && AudioRoute.matches(picked, d) && used?.key == d.key
            ToggleChip(AudioRoute.label(d, isInput, AudioRoutes.text) + if (!on && used?.key == d.key) " ✓" else "", on) {
                AudioRoutes.select(context, isInput, d)
            }
        }
    }
}
