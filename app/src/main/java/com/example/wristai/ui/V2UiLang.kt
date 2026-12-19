package com.example.wristai.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.wristai.AppLocale
import com.example.wristai.R

/**
 * 介面語言（2026-12-20 Dylan：介面語言 UI 還沒做 → 真頁；同日「加日語與越語」）：跟系統／繁體中文（台灣）／English／한국어／日本語／Tiếng Việt。
 * 用 AppLocale.OPTIONS 與 AppLocale.set（Android 13+ 交給系統 per-app language，舊版存 prefs 重建畫面）。
 * 只影響畫面文字；翻譯語言（翻譯設定）與 AI 報告語言（ReportLang）分開設定、不受影響。
 */
@Composable internal fun V2UiLangPage(back: () -> Unit) {
    val ctx = LocalContext.current
    var cur by remember { mutableStateOf(AppLocale.setting(ctx)) }
    Column(Modifier.fillMaxWidth().testTag("uilangPage"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DailyTitle("‹ " + "返回".tr, R.raw.v2_translate, "介面語言".tr, "App 畫面顯示的語言".tr, onBack = back)
        DP("選了馬上換整個 App 的畫面文字；翻譯語言與 AI 報告語言是分開設定的（翻譯在「翻譯設定」、報告在「我的 › 報告語言」）。".tr)
        DCard(tag = "uilang:list") {
            AppLocale.OPTIONS.forEachIndexed { i, (tag, label) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag("uilang:$tag").clickable(role = Role.Button) {
                    activityOf(ctx)?.let { AppLocale.set(it, tag); cur = tag }
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Label(label ?: "跟系統".tr, 15.2f, Daily.navy, 900, 22f, literal = true)
                        if (tag == AppLocale.SYSTEM) Label("跟著手機的語言設定".tr, 12.4f, Daily.muted, 500, 18f)
                    }
                    if (tag == cur) Label("✓", 16f, Daily.green, 900, 22f, literal = true)
                }
                if (i < AppLocale.OPTIONS.lastIndex) DRule(true)
            }
        }
        Label("改介面語言只影響畫面文字，不會改你的翻譯語言與 AI 報告語言。".tr, 13.2f, Daily.muted, 500, 20f)
        Spacer(Modifier.height(4.dp))
    }
}

private fun activityOf(c: Context): Activity? {
    var x: Context? = c
    while (x is ContextWrapper) {
        if (x is Activity) return x
        x = x.baseContext
    }
    return x as? Activity
}
