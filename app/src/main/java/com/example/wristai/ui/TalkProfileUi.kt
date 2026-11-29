package com.example.wristai.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.TalkProfile
import com.example.wristai.TalkStore
import com.example.wristai.TranslateLangs
import com.example.wristai.ui.theme.Brand
import kotlinx.coroutines.launch

private fun langLabel(code: String) = TranslateLangs.shortName(TranslateLangs.mlkitOf(code) ?: code, target = true)

/**
 * 好友的名片（點頭像或那一列打開）：頭貼、暱稱 / 原名、ID、上線、當地時間、語言、簡介、所在地、工作、也會說的語言；
 * 可以取暱稱（只存在這支手機）、撥打、移除好友。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendProfileSheet(
    k: TalkStore.Contact, online: Boolean, pending: Boolean,
    avatar: @Composable (Int) -> Unit,
    onCall: (() -> Unit)?, onRemove: (() -> Unit)?, onDismiss: () -> Unit,
    onChat: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val aliases by TalkProfile.aliases.collectAsState()
    var card by remember { mutableStateOf(TalkProfile.cached(context, k.base, k.id)) }
    LaunchedEffect(k.id) { TalkProfile.fetch(context, k.base, k.id)?.let { card = it } }
    val alias = aliases.let { TalkProfile.alias(k.base, k.id) }   // 讀 aliases：改了暱稱會重畫
    var editing by remember { mutableStateOf(false) }
    var nick by remember { mutableStateOf(alias.orEmpty()) }
    var confirmRemove by remember { mutableStateOf(false) }
    val realName = card?.name?.ifBlank { null } ?: k.name
    val prof = card?.profile ?: TalkProfile.Profile()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Brand.Surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            avatar(96)
            Spacer(Modifier.height(12.dp))
            Text(alias ?: realName, style = MaterialTheme.typography.headlineSmall, color = Brand.Text)
            if (alias != null) Text("原名：{0}".trf(realName), style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
            Spacer(Modifier.height(4.dp))
            Text(listOfNotNull(
                when { pending -> "等待對方接受".tr; online -> "上線中".tr; else -> "離線".tr },
                (card?.uid?.ifBlank { null } ?: k.uid)?.let { "ID $it" },
            ).joinToString(" · "), style = MaterialTheme.typography.labelMedium,
                color = when { pending -> Brand.Warning; online -> Brand.Success; else -> Brand.TextFaint })
            if (prof.bio.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text("「${prof.bio}」", style = MaterialTheme.typography.bodyLarge, color = Brand.Text)
            }
            Spacer(Modifier.height(16.dp))
            // ---------- 資料 ----------
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.SurfaceHigh).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TalkProfile.localTime(prof.tz)?.let { (hhmm, diff) ->
                    InfoRow("當地時間".tr, hhmm + when {
                        diff > 0 -> "（" + "比你快 {0} 小時".trf(diff) + "）"
                        diff < 0 -> "（" + "比你慢 {0} 小時".trf(-diff) + "）"
                        else -> "（" + "跟你同時區".tr + "）"
                    })
                }
                InfoRow("說的語言".tr, langLabel(card?.lang?.ifBlank { null } ?: k.lang))
                if (prof.langs.isNotEmpty()) InfoRow("也會說".tr, prof.langs.joinToString("、") { langLabel(it) })
                if (prof.place.isNotBlank()) InfoRow("所在地".tr, prof.place)
                if (prof.work.isNotBlank()) InfoRow("工作".tr, prof.work)
                if (prof.isEmpty && prof.tz.isBlank()) Text("對方還沒有填個人資料。".tr, style = MaterialTheme.typography.bodySmall, color = Brand.TextFaint)
            }
            Spacer(Modifier.height(12.dp))
            // ---------- 暱稱 ----------
            if (editing) {
                // 一按「取暱稱」就把游標放進去、跳出鍵盤
                val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                OutlinedTextField(nick, { nick = it.take(30) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                    label = { Text("暱稱（只有你看得到）".tr) }, placeholder = { Text(realName, color = Brand.TextFaint) },
                    shape = RoundedCornerShape(14.dp), colors = brandFieldColors())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("儲存".tr, {
                        TalkProfile.setAlias(context, k.base, k.id, nick); editing = false
                        Toast.makeText(context, if (nick.isBlank()) "已改回原名".tr else "暱稱已儲存".tr, Toast.LENGTH_SHORT).show()
                    }, Modifier.weight(1f), tint = Brand.Cyan)
                    GhostButton("取消".tr, { editing = false; nick = alias.orEmpty() }, Modifier.weight(1f))
                }
            } else Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, Brand.Outline, RoundedCornerShape(14.dp))
                .clickable { editing = true }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("暱稱".tr, style = MaterialTheme.typography.labelMedium, color = Brand.TextMuted)
                    Text(alias ?: "沒有（顯示原名）".tr, style = MaterialTheme.typography.bodyLarge, color = if (alias != null) Brand.Text else Brand.TextFaint)
                }
                Text(if (alias != null) "修改".tr else "取暱稱".tr, style = MaterialTheme.typography.labelLarge, color = Brand.Cyan)
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onCall != null && !pending) GradientButton("撥打".tr, { onDismiss(); onCall() }, Modifier.weight(1f))
                if (onChat != null && !pending) GhostButton("聊天".tr, { onDismiss(); onChat() }, Modifier.weight(1f), tint = Brand.Cyan)
                if (onRemove != null) GhostButton("移除好友".tr, { confirmRemove = true }, Modifier.weight(1f), tint = Brand.Warning)
            }
        }
    }
    if (confirmRemove) androidx.compose.material3.AlertDialog(onDismissRequest = { confirmRemove = false },
        title = { Text("移除 {0}？".trf(alias ?: realName)) },
        text = { Text("移除後雙方都不能再互相撥打（要再加好友）；以前的對話記錄會留著。".tr) },
        confirmButton = { androidx.compose.material3.TextButton({ confirmRemove = false; onDismiss(); onRemove?.invoke() }) { Text("移除好友".tr, color = Brand.Warning) } },
        dismissButton = { androidx.compose.material3.TextButton({ confirmRemove = false }) { Text("取消".tr) } })
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = Brand.TextMuted, modifier = Modifier.width(80.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = Brand.Text, modifier = Modifier.weight(1f))
    }
}

/** 「我的」的個人資料：簡介、所在地、工作、也會說的語言（時區自動）。 */
@Composable
fun MyProfileCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = remember { TalkProfile.mine(context) }
    var bio by remember { mutableStateOf(saved.bio) }
    var place by remember { mutableStateOf(saved.place) }
    var work by remember { mutableStateOf(saved.work) }
    var langs by remember { mutableStateOf(saved.langs) }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val changed = bio != saved.bio || place != saved.place || work != saved.work || langs != saved.langs
    GlassCard {
        Text("個人資料".tr, style = MaterialTheme.typography.titleSmall, color = Brand.Text)
        Text("好友點你的頭貼就看得到（陌生人看不到）；都可以不填。".tr, style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(bio, { bio = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("簡介".tr) },
            placeholder = { Text("例如：在台北做貿易，常跟日本客戶開會".tr, color = Brand.TextFaint) },
            shape = RoundedCornerShape(14.dp), colors = brandFieldColors())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(place, { place = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("所在地".tr) },
            placeholder = { Text("例如：台北".tr, color = Brand.TextFaint) }, shape = RoundedCornerShape(14.dp), colors = brandFieldColors())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(work, { work = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("工作（公司／職稱）".tr) },
            shape = RoundedCornerShape(14.dp), colors = brandFieldColors())
        Spacer(Modifier.height(10.dp))
        Text("也會說的語言".tr, style = MaterialTheme.typography.labelMedium, color = Brand.TextMuted)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (l in langs) Text(langLabel(l) + "  ✕", style = MaterialTheme.typography.labelLarge, color = Brand.Text,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.SurfaceHigh).clickable { langs = langs - l }
                    .padding(horizontal = 12.dp, vertical = 6.dp))
            if (langs.size < 8) Text("＋ " + "新增".tr, style = MaterialTheme.typography.labelLarge, color = Brand.Cyan,
                modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, Brand.Cyan.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .clickable { picking = true }.padding(horizontal = 12.dp, vertical = 6.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text("時區：{0}（自動，好友看得到你的當地時間）".trf(java.util.TimeZone.getDefault().id), style = MaterialTheme.typography.bodySmall,
            color = Brand.TextFaint)
        Spacer(Modifier.height(10.dp))
        GhostButton(if (busy) "…" else "儲存個人資料".tr, {
            if (!busy) {
                busy = true
                scope.launch {
                    val err = TalkProfile.setMine(context, TalkProfile.Profile(bio.trim(), place.trim(), work.trim(), langs))
                    busy = false
                    Toast.makeText(context, err ?: "個人資料已儲存".tr, Toast.LENGTH_SHORT).show()
                }
            }
        }, Modifier.fillMaxWidth(), tint = if (changed) Brand.Cyan else Brand.TextMuted)
    }
    if (picking) TranslateLangSheet(source = false, current = "", onDismiss = { picking = false }) { code ->
        picking = false; if (code !in langs) langs = langs + code
    }
}
