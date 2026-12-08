package com.example.wristai.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import com.example.voiceai.shared.tr
import com.example.wristai.TalkNotificationSounds
import com.example.wristai.TalkSound
import com.example.wristai.ui.theme.Brand

@Composable
internal fun TalkSoundPicker(sound: TalkSound, label: String) {
    val context = LocalContext.current
    val defaultUri = RingtoneManager.getDefaultUri(sound.type)
    var current by remember { mutableStateOf(TalkNotificationSounds.choice(context, sound)) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data ?: return@rememberLauncherForActivityResult
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = IntentCompat.getParcelableExtra(data, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
                ?: return@rememberLauncherForActivityResult
            TalkNotificationSounds.save(context, sound, uri)
            current = uri
        }
    }
    val wang = remember { TalkNotificationSounds.wang(context) }
    var menu by remember { mutableStateOf(false) }
    val selected = remember(current) {
        if (current == defaultUri) "系統預設".tr
        else if (current == wang) "大D（汪）".tr
        else runCatching { RingtoneManager.getRingtone(context, current)?.getTitle(context) }.getOrNull().orEmpty()
    }
    val openPicker: () -> Unit = {
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, sound.type)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, label)
        runCatching { picker.launch(intent) }.onFailure {
            Toast.makeText(context, "失敗".tr, Toast.LENGTH_SHORT).show()
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) {
            if (sound == TalkSound.CHAT) { menu = true; return@clickable }
            openPicker()
        }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Brand.Text)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Text(selected, style = MaterialTheme.typography.bodySmall, color = Brand.TextMuted, textAlign = TextAlign.End)
            // 訊息通知音：大D（汪）或系統的聲音（跟 iOS「預設／大D」一樣）
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("大D（汪）".tr) }, onClick = {
                    menu = false
                    TalkNotificationSounds.save(context, sound, wang); current = wang
                    runCatching { RingtoneManager.getRingtone(context, wang)?.play() }
                })
                DropdownMenuItem(text = { Text("系統音效…".tr) }, onClick = { menu = false; openPicker() })
            }
        }
    }
}
