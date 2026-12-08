package com.example.wristai

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.voiceai.shared.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 聊天視訊的聲音從哪裡出來：擴音、聽筒、藍牙耳機、有線／USB 耳機（使用者 2026-12-08：視訊中可選擴音或不同輸出）。
 * 視訊用通話模式，沒指定時 Android 常常走聽筒；開始時有耳機就用耳機，不然用擴音。視訊中接上／拔掉耳機會重新列出。
 * Android 12+ 用 setCommunicationDevice；更舊的只有擴音／聽筒兩種。
 */
internal object VideoAudioRoute {
    data class Out(val key: String, val label: String, val type: Int)

    private val mutableOuts = MutableStateFlow<List<Out>>(emptyList())
    val outs: StateFlow<List<Out>> = mutableOuts
    private val mutableCurrent = MutableStateFlow<String?>(null)
    val current: StateFlow<String?> = mutableCurrent
    /** 使用者在這通視訊裡選過的（接上新耳機時不會被自動蓋掉，除非選的那個不見了）。 */
    private var chosen: String? = null
    private var callback: AudioDeviceCallback? = null
    private var app: Context? = null

    private val headsets = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET)

    private fun am(c: Context) = c.getSystemService(AudioManager::class.java)

    private fun label(d: AudioDeviceInfo): String? = when (d.type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "擴音".tr
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "聽筒".tr
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET ->
            d.productName?.toString()?.trim()?.ifBlank { null } ?: "藍牙耳機".tr
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "有線耳機".tr
        AudioDeviceInfo.TYPE_USB_HEADSET -> d.productName?.toString()?.trim()?.ifBlank { null } ?: "USB 耳機".tr
        else -> null
    }

    private fun key(d: AudioDeviceInfo) = "${d.type}:${d.productName}"

    private fun devices(c: Context): List<Pair<Out, AudioDeviceInfo?>> {
        val a = am(c) ?: return emptyList()
        if (Build.VERSION.SDK_INT >= 31) {
            return a.availableCommunicationDevices.mapNotNull { d -> label(d)?.let { Out(key(d), it, d.type) to d } }
                .distinctBy { it.first.key }
                .sortedBy { (o, _) -> if (o.type in headsets) 0 else if (o.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) 1 else 2 }
        }
        return listOf(Out("speaker", "擴音".tr, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) to null,
            Out("earpiece", "聽筒".tr, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) to null)
    }

    /** 視訊開始（已經切到通話模式之後叫）。 */
    fun start(c: Context) {
        val ctx = c.applicationContext
        app = ctx
        chosen = null
        if (callback == null) {
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = refresh(ctx, added.any { it.type in headsets })
                override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = refresh(ctx, false)
            }
            callback = cb
            am(ctx)?.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
        }
        refresh(ctx, false)
    }

    /** 重新列出；[headsetAdded]＝剛接上耳機：改用耳機（像打電話一樣）。 */
    private fun refresh(c: Context, headsetAdded: Boolean) {
        if (app == null) return
        val list = devices(c)
        mutableOuts.value = list.map { it.first }
        val keys = list.map { it.first.key }
        val want = when {
            headsetAdded -> list.firstOrNull { it.first.type in headsets }?.first?.key
            chosen != null && chosen in keys -> chosen
            else -> (list.firstOrNull { it.first.type in headsets } ?: list.firstOrNull { it.first.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER })?.first?.key
        }
        if (headsetAdded) chosen = null
        want?.let { apply(c, it) }
    }

    fun select(c: Context, key: String) {
        chosen = key
        apply(c, key)
    }

    private fun apply(c: Context, key: String) {
        val a = am(c) ?: return
        val pair = devices(c).firstOrNull { it.first.key == key } ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) pair.second?.let { a.setCommunicationDevice(it) }
            else @Suppress("DEPRECATION") run { a.isSpeakerphoneOn = pair.first.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            mutableCurrent.value = key
            DirectDiag.log("video audio -> ${pair.first.type}")
        }.onFailure { DirectDiag.log("video audio route failed: ${it.message}") }
    }

    /** 視訊結束（還原通話模式之前叫）。 */
    fun stop(c: Context) {
        val a = am(c)
        callback?.let { runCatching { a?.unregisterAudioDeviceCallback(it) } }
        callback = null
        app = null
        chosen = null
        mutableCurrent.value = null
        mutableOuts.value = emptyList()
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) a?.clearCommunicationDevice()
            else @Suppress("DEPRECATION") run { a?.isSpeakerphoneOn = false }
        }
    }
}
