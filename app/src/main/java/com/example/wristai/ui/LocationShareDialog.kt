package com.example.wristai.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import com.example.voiceai.talkcore.LocationDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 位置分享（Dylan 2026-12-19「用時間來定義：內定0分鐘為一次性分享」）：
 * 先選時間——0 分鐘（一次性，預設）或 15 分鐘／60 分鐘／8 小時／持續分享——再按確認；
 * 一次性的用輸入座標（或目前位置）送一則「當下位置」，有時間的用 onLive 啟動連續分享。
 */
@Composable
internal fun LocationShareDialog(onDismiss: () -> Unit, onSend: (GeoFix) -> Boolean, onLive: (LocationDuration) -> Unit,
                                 onSendNow: ((GeoFix) -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var latitude by remember { mutableStateOf("") }
    var longitude by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var fix by remember { mutableStateOf<GeoFix?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var zero by remember { mutableStateOf(true) }   // 內定 0 分鐘＝一次性分享
    var duration by remember { mutableStateOf(LocationDuration.FIFTEEN_MINUTES) }
    val draft = LocationDraft.parse(latitude, longitude, label)
    val needPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.any { it }) {
            // 取得權限後重按確認：直接送目前位置（一次性）
            busy = true; error = null
            scope.launch {
                val found = withContext(Dispatchers.IO) { runCatching { GeoFix.current(context, 8000) }.getOrNull() }
                busy = false
                if (found == null) error = "無法取得位置，可輸入座標或取消。".tr
                else { if (onSendNow != null) onSendNow(found) else onSend(found); onDismiss() }
            }
        } else error = "未允許定位，仍可輸入座標或取消。".tr
    }
    fun locate() {
        busy = true; error = null
        scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { GeoFix.current(context, 8000) }.getOrNull() }
            if (found == null) error = "無法取得位置，可輸入座標或取消。".tr
            else { fix = found; latitude = found.lat.toString(); longitude = found.lon.toString(); label = found.place.orEmpty().take(120) }
            busy = false
        }
    }
    fun confirm() {
        if (busy) return
        if (!zero) {
            if (GeoFix.hasPermission(context)) { onLive(duration); onDismiss() }
            else error = "連續分享需要定位權限，請先使用當下位置。".tr
            return
        }
        // 一次性：有輸入座標用輸入的；否則用目前位置
        val d = draft
        if (d != null) {
            val selectedFix = fix?.copy(place = d.label.ifBlank { null })
                ?: GeoFix(d.latitude, d.longitude, 0f, System.currentTimeMillis(), d.label.ifBlank { null }, "manual")
            if (onSend(selectedFix)) onDismiss() else error = "無法傳送位置，請稍後重試。".tr
            return
        }
        if (!GeoFix.hasPermission(context)) {
            needPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            return
        }
        busy = true; error = null
        scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { GeoFix.current(context, 8000) }.getOrNull() }
            busy = false
            if (found == null) error = "無法取得位置，可輸入座標或取消。".tr
            else { if (onSendNow != null) onSendNow(found) else onSend(found); onDismiss() }
        }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("分享位置".tr) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("先預覽再傳送；輸入座標不需要定位權限。".tr)
            OutlinedTextField(latitude, { latitude = it.take(24); fix = null }, singleLine = true, label = { Text("緯度".tr) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(longitude, { longitude = it.take(24); fix = null }, singleLine = true, label = { Text("經度".tr) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(label, { label = it.take(120) }, singleLine = true, label = { Text("地點名稱（選填）".tr) }, modifier = Modifier.fillMaxWidth())
            if (draft != null) Text("📍 ${draft.label}\n${draft.latitude}, ${draft.longitude}")
            TextButton({ if (GeoFix.hasPermission(context)) locate() else needPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }, enabled = !busy) {
                Text((if (busy) "定位中…" else "使用當下位置").tr)
            }
            Text("分享時間".tr)
            Column {
                TextButton({ zero = true }) { Text((if (zero) "● " else "○ ") + "0 分鐘（一次性）".tr) }
                LocationDuration.entries.forEach { choice ->
                    TextButton({ zero = false; duration = choice }) { Text((if (!zero && duration == choice) "● " else "○ ") + choice.label.tr) }
                }
            }
            Text("切到背景仍會分享，通知列可停止；系統終止或權限失效時中止。".tr)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        } },
        // 沒有位置時（一次性、又沒輸入座標／還沒定位）確認鈕反白不能按（Dylan 2026-12-19）
        confirmButton = { TextButton(onClick = { confirm() }, enabled = !busy && (!zero || draft != null)) {
            Text((if (zero) "確認傳送位置" else "連續分享").tr)
        } },
        dismissButton = { TextButton(onDismiss) { Text("取消".tr) } })
}

@Composable
internal fun LocationDurationPicker(selected: LocationDuration, onSelected: (LocationDuration) -> Unit) {
    Column { LocationDuration.entries.forEach { choice ->
        TextButton({ onSelected(choice) }) { Text((if(selected == choice) "● " else "○ ") + choice.label.tr) }
    } }
}
