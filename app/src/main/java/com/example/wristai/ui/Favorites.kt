package com.example.wristai.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.wristai.AccountStore
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 深度頁「我的常用」（Dylan 2026-12-19 09:27–09:28 定案）：
 * 七個深度頁上方星星列、我的 › 我的常用活動、今天首頁大卡、發起活動常用樣本排最前面並標 ★。
 * 最多 4 個，預設騎乘、登山、羽球；先存本機（每帳號一份），跨裝置同步等 A25 /v1/accounts/prefs。
 */
internal object MyFavorites {
    const val MAX = 4
    val keys = listOf("ride", "hiking", "ball", "golf", "dinner", "care", "family")
    val defaults = listOf("ride", "hiking", "ball")
    val emoji = mapOf("ride" to "🚴", "hiking" to "🥾", "ball" to "🏸", "golf" to "⛳", "dinner" to "🍲", "care" to "🏥", "family" to "🏠")
    val nameKey = mapOf("ride" to "騎乘儀表", "hiking" to "登山儀表", "ball" to "羽球記分板", "golf" to "高爾夫記分卡",
        "dinner" to "聚餐深度頁", "care" to "回診照顧頁", "family" to "家庭平安頁")
    fun name(k: String): String = (emoji[k] ?: "") + " " + (nameKey[k] ?: k).tr
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("v2-favorites", 0)
    private fun key(account: String) = account.ifBlank { "local" }
    fun load(ctx: Context, account: String): List<String> {
        val s = prefs(ctx).getString(key(account), null) ?: return defaults
        return s.split(",").filter { it in keys }.distinct().take(MAX)
    }
    fun save(ctx: Context, account: String, list: List<String>) {
        prefs(ctx).edit().putString(key(account), list.filter { it in keys }.distinct().take(MAX).joinToString(",")).apply()
    }
    /** 常用代號 → 活動模組代號（byModule 的 key 跟常用 key 不一樣：hiking→hike、ball→badminton）。 */
    val moduleOf = mapOf("ride" to "ride", "hiking" to "hike", "ball" to "badminton", "golf" to "golf", "dinner" to "dinner", "care" to "care")
    /** 常用代號 → 外殼路由（family 走示範家庭平安頁）；找不到才退回 today。 */
    fun route(k: String): String = if (k == "family") ActivityScreens.safetyRoute(ActivityScreens.sampleGroup(0))
        else ActivityScreens.byModule[moduleOf[k] ?: k]?.route ?: "today"
    /** 發起活動樣本代號 → 常用代號。 */
    fun sampleKey(sample: String): String = when (sample) {
        "dinner" -> "dinner"; "hiking" -> "hiking"; "cycling" -> "ride"; "badminton" -> "ball"; "golf" -> "golf"; "care" -> "care"; else -> ""
    }
}

@Composable internal fun rememberFavs(): Pair<List<String>, (List<String>) -> Unit> {
    val context = LocalContext.current
    val account = AccountStore.contact(context).orEmpty()
    var favs by remember(account) { mutableStateOf(MyFavorites.load(context, account)) }
    val scope = rememberCoroutineScope()
    // A25：登入帳號時先從 S1 取「我的常用活動」（有設定過才覆蓋本機）；切換時非同步寫回 S1
    LaunchedEffect(account) {
        if (account.isBlank()) return@LaunchedEffect
        runCatching {
            val secret = AccountStore.deviceSecret(context) ?: return@runCatching
            val prefs = withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.wristai.AccountClient.prefsGet(secret) }.optJSONObject("prefs") ?: return@runCatching
            if (prefs.optBoolean("has_favorites")) {
                val arr = prefs.optJSONArray("favorites") ?: return@runCatching
                val remote = (0 until arr.length()).map { arr.optString(it) }.filter { it in MyFavorites.keys }.distinct().take(MyFavorites.MAX)
                favs = remote
                MyFavorites.save(context, account, remote)
            }
        }
    }
    return favs to { newList ->
        favs = newList
        MyFavorites.save(context, account, newList)
        if (account.isNotBlank()) scope.launch {
            runCatching {
                val secret = AccountStore.deviceSecret(context) ?: return@launch
                withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.wristai.AccountClient.prefsPutFavorites(secret, newList) }
            }
        }
    }
}

/** 深度頁上方星星列／我的常用管理：點一下即生效（不存檔）；最多 4 個。 */
@Composable internal fun FavStarRow(current: String? = null, dark: Boolean = true) {
    val (favs, setFavs) = rememberFavs()
    var msg by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            MyFavorites.keys.forEach { k ->
                val on = k in favs
                val self = k == current
                val bg = when {
                    on -> if (dark) tintNight(androidx.compose.ui.graphics.Color(0xFF3A3418)) else Paper.sel
                    else -> if (dark) tintNight(androidx.compose.ui.graphics.Color(0xFF16233C)) else Paper.card
                }
                val fg = when {
                    on -> if (dark) tintNight(androidx.compose.ui.graphics.Color(0xFFF2C94C)) else Paper.onSel
                    else -> if (dark) tintNight(androidx.compose.ui.graphics.Color(0xFF93A6C4)) else Paper.second
                }
                Row(Modifier.heightIn(min = 34.dp).background(bg, CircleShape)
                    .border(1.dp, if (on) (if (dark) tintNight(androidx.compose.ui.graphics.Color(0xFF8A7430)) else Paper.gold) else (if (dark) tintNight(androidx.compose.ui.graphics.Color(0xFF2A3C5E)) else Paper.line), CircleShape)
                    .touch("favToggle:$k") {
                        msg = null
                        if (on) setFavs(favs - k)
                        else if (favs.size >= MyFavorites.MAX) msg = "最多 4 個常用活動，先取消一個再選。".tr
                        else setFavs(favs + k)
                    }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label((if (on) "★ " else "☆ ") + MyFavorites.name(k), 12.5f, fg, if (on) 900 else 700, 18f,
                        literal = true, maxLines = 1)
                }
            }
        }
        if (selfNoteNeeded(current, favs, dark)) { /* 目前深度頁本身的金色提示由上方星星呈現 */ }
        msg?.let { Label(it, 12f, if (dark) tintNight(androidx.compose.ui.graphics.Color(0xFFFF9F9F)) else Paper.red, 700, 18f, literal = false) }
    }
}

private fun selfNoteNeeded(current: String?, favs: List<String>, dark: Boolean) = false

/** 我的 › 我的常用活動（集中管理，三處同步）。 */
@Composable internal fun FavManageCard() {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("★ " + "我的常用活動".tr, 16f, Paper.navy, 900, 22f)
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(Paper.pill).background(Paper.sel.copy(alpha = .55f)).padding(horizontal = 9.dp, vertical = 3.dp)) {
                Label("最多 4 個".tr, 12f, Paper.navy, 800, 17f)
            }
        }
        Note("點星星就設定好、不用儲存：選好的會在 今天首頁以大卡展示，發起活動時樣本也排最前面；展示順序就是點選順序。在任一深度頁上方按星星，也能直接設定。".tr)
        FavStarRow(dark = false)
        Note("全部取消時今天首頁會顯示設定入口。".tr)
    }
}

/** 今天首頁的「我的常用活動」大卡列。 */
@Composable internal fun FavTodaySection(open: (String) -> Unit) {
    val (favs, _) = rememberFavs()
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
            Label("★ " + "我的常用活動".tr, 14.08f, Paper.muted, 700, 20f)
            Spacer(Modifier.weight(1f))
            Box(Modifier.heightIn(min = 34.dp).touch("editFavs") { open("me") }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                Label("編輯常用".tr, 13.5f, Paper.blue, 800, 19f)
            }
        }
        Spacer(Modifier.height(6.dp))
        if (favs.isEmpty()) {
            Row(Modifier.fillMaxWidth().clip(Paper.round(18.dp)).background(Paper.card, Paper.round(18.dp))
                .border(1.dp, Paper.line, Paper.round(18.dp)).touch("favEmptySet") { open("me") }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Label("⭐ " + "還沒有常用活動，點這裡去設定".tr, 14.5f, Paper.navy, 700, 22f, modifier = Modifier.weight(1f))
                Label("›", 20f, Paper.muted, 400, 22f, literal = true)
            }
        } else {
            favs.forEach { k ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(Paper.round(18.dp)).background(Paper.card, Paper.round(18.dp))
                    .border(1.dp, Paper.line, Paper.round(18.dp)).touch("favCard:$k") { open(MyFavorites.route(k)) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Label(MyFavorites.name(k), 16f, Paper.navy, 800, 22f, modifier = Modifier.weight(1f), literal = true)
                    Label("›", 20f, Paper.muted, 400, 22f, literal = true)
                }
            }
        }
    }
}

/** 建群／加群左上「‹ 好友」返回鈕（2026-12-19 09:20 定案）。 */
@Composable internal fun BackFriend(onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 38.dp).clip(Paper.pill).background(Paper.card, Paper.pill)
        .border(1.dp, Paper.line, Paper.pill).touch("backFriends", onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center) {
        Label("‹ " + "好友".tr, 14f, Paper.navy, 800, 20f)
    }
}
