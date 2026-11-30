package com.example.wristai

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 只有 debug 版：用 adb 模擬一則來電推播（內容跟主機送的 FCM 資料一樣），走 [TalkPush.onRing]。 */
class DebugPushReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val data = mutableMapOf("t" to "ring")
        for (k in listOf("me", "room", "code", "from", "name", "lang", "at", "gname")) i.getStringExtra(k)?.let { data[k] = it }
        val r = goAsync()
        Thread { try { TalkPush.onRing(c, data) } finally { r.finish() } }.start()
    }
}
