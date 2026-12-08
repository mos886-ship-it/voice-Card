package com.example.wristai

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf

/**
 * 錄音報告記的麥克風（[Meeting.mic]）：開始時用的那支，用到一半換過就接在後面（「;秒數=代碼」）。
 * 要用哪支麥克風由 [AudioRoutes] 決定（設定「車上／藍牙」已併進聲音裝置面板）。
 */
object MicRoute {
    const val PHONE = "phone"
    const val CAR = "car"

    /** 現在連著的藍牙通話麥克風（車上 / 耳機）；沒有 → null。 */
    fun btInput(c: Context): AudioDeviceInfo? =
        c.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_INPUTS)
            ?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }

    private fun one(code: String): String {
        val p = code.split(":")
        return when (p[0]) {
            PHONE -> if (p.getOrNull(1) == "fallback") "手機（選的麥克風沒有連著）".tr else "手機".tr
            "usb" -> "USB：{0}".trf(p.getOrNull(1).orEmpty().ifBlank { "USB 麥克風".tr })
            "wired" -> p.getOrNull(1).orEmpty().ifBlank { "有線麥克風".tr }
            CAR -> {
                val name = p.getOrNull(1).orEmpty().ifBlank { "藍牙".tr }
                val rate = p.getOrNull(2)?.toIntOrNull() ?: 0
                "車上／藍牙：{0}".trf(name) + when {
                    rate in 1..8000 -> "（8 kHz 電話音質）".tr
                    rate > 8000 -> "（{0} kHz）".trf(rate / 1000)
                    else -> ""
                }
            }
            else -> code
        }
    }

    /** [Meeting.mic] → 給人看的文字（報告「基本資料」）。 */
    fun label(mic: String?): String? {
        if (mic == null) return null
        val parts = mic.split(";")
        val first = one(parts[0])
        val more = parts.drop(1).mapNotNull { seg ->
            val (sec, code) = seg.split("=", limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
            val t = sec.toIntOrNull() ?: return@mapNotNull null
            "{0} 換成 {1}".trf("%d:%02d".format(t / 60, t % 60), one(code))
        }
        return (listOf(first) + more).joinToString("；")
    }
}
