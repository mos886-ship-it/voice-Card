package com.example.wristai.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.example.voiceai.shared.GeoFix
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.LocationDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun LocationShareDialog(onDismiss: () -> Unit, onSend: (GeoFix) -> Boolean, onLive: (com.example.voiceai.talkcore.LocationDuration) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var latitude by remember { mutableStateOf("") }
    var longitude by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var fix by remember { mutableStateOf<GeoFix?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var duration by remember { mutableStateOf(com.example.voiceai.talkcore.LocationDuration.FIFTEEN_MINUTES) }
    val draft = LocationDraft.parse(latitude, longitude, label)
    fun locate() {
        busy = true; error = null
        scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { GeoFix.current(context, 8000) }.getOrNull() }
            if (found == null) error = "無法取得位置，可輸入座標或取消。".tr
            else { fix = found; latitude = found.lat.toString(); longitude = found.lon.toString(); label = found.place.orEmpty().take(120) }
            busy = false
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.any { it }) locate() else error = "未允許定位，仍可輸入座標或取消。".tr
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("分享位置".tr) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("先預覽再傳送；輸入座標不需要定位權限。".tr)
            OutlinedTextField(latitude, { latitude = it.take(24); fix = null }, singleLine = true, label = { Text("緯度".tr) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(longitude, { longitude = it.take(24); fix = null }, singleLine = true, label = { Text("經度".tr) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(label, { label = it.take(120) }, singleLine = true, label = { Text("地點名稱（選填）".tr) }, modifier = Modifier.fillMaxWidth())
            if (draft != null) Text("📍 ${draft.label}\n${draft.latitude}, ${draft.longitude}")
            TextButton({ if (GeoFix.hasPermission(context)) locate() else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }, enabled = !busy) {
                Text((if (busy) "定位中…" else "使用當下位置").tr)
            }
            Text("連續分享時間".tr)
            LocationDurationPicker(duration) { duration = it }
            Text("切到背景仍會分享，通知列可停止；系統終止或權限失效時中止。".tr)
            TextButton({
                if (GeoFix.hasPermission(context)) { onLive(duration); onDismiss() }
                else error = "連續分享需要定位權限，請先使用當下位置。".tr
            }, enabled = !busy) { Text("連續分享".tr) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        } },
        confirmButton = { TextButton({
            draft?.let { selected ->
                val selectedFix = fix?.copy(place = selected.label.ifBlank { null })
                    ?: GeoFix(selected.latitude, selected.longitude, 0f, System.currentTimeMillis(), selected.label.ifBlank { null }, "manual")
                if (onSend(selectedFix)) onDismiss() else error = "無法傳送位置，請稍後重試。".tr
            }
        }, enabled = draft != null && !busy) { Text("確認傳送位置".tr) } },
        dismissButton = { TextButton(onDismiss) { Text("取消".tr) } })
}

@Composable
internal fun LocationDurationPicker(selected: com.example.voiceai.talkcore.LocationDuration, onSelected: (com.example.voiceai.talkcore.LocationDuration) -> Unit) {
    Column { com.example.voiceai.talkcore.LocationDuration.entries.forEach { choice ->
        TextButton({ onSelected(choice) }) { Text((if(selected == choice) "● " else "○ ") + choice.label.tr) }
    } }
}
