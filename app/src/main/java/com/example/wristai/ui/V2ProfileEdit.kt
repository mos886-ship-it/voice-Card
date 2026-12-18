package com.example.wristai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.AccountServiceError
import com.example.voiceai.talkcore.accountErrorText
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 我的 → 個人資料（S1 A2，2026-12-19）：改自己的顯示名稱／狀態消息／所在地／工作／也會說的語言。
 * 存到 S1 `POST /v1/accounts/profile`（只送有改的欄位）；好友的個人檔案頁／好友清單名字會跟著變。
 */
@Composable
internal fun V2ProfileEdit(back: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = AccountStore.contact(context)
    var loaded by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var place by remember { mutableStateOf("") }
    var work by remember { mutableStateOf("") }
    var langs by remember { mutableStateOf(listOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }

    LaunchedEffect(account) {
        if (account != null) {
            val p = withContext(Dispatchers.IO) {
                runCatching {
                    val s = AccountStore.deviceSecret(context) ?: error("no secret")
                    AccountClient.profile(s)
                }.getOrNull()
            }
            if (p != null) {
                name = p.name; bio = p.bio; place = p.place; work = p.work; langs = p.langs
                saved = true
            }
        }
        loaded = true
    }

    fun save() {
        if (busy || account == null) return
        busy = true
        message = null
        scope.launch {
            try {
                val body = JSONObject().put("name", name.trim()).put("bio", bio.trim())
                    .put("place", place.trim()).put("work", work.trim())
                    .put("langs", org.json.JSONArray(langs))
                withContext(Dispatchers.IO) {
                    val s = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                    AccountClient.updateProfile(s, body)
                }
                message = "已儲存".tr
                saved = true
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                message = accountErrorText((e as? AccountServiceError)?.code ?: 503, null).tr
            } finally {
                busy = false
            }
        }
    }

    val options = listOf("zh-TW", "nan", "hak", "yue", "en", "ko")
    val shape = Paper.round(18.dp)
    // 注意：我的頁外層已是可捲動的 Column，這裡不可再 verticalScroll（Compose 會丟 IllegalStateException 崩潰）
    Column(Modifier.fillMaxWidth()
        .padding(horizontal = 18.dp).padding(top = 10.dp, bottom = 24.dp).testTag("profileEdit")) {
        Head("個人資料".tr)
        Panel {
            if (account == null) {
                Note("先登入帳號，才能設定個人資料。".tr)
            } else if (!loaded) {
                Note("載入中…".tr)
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Label("帳號 ID".tr, 14.4f, Paper.navy, 800, 21f, modifier = Modifier.weight(1f))
                    Label(account, 13.5f, Paper.muted, 500, 20f, literal = true)
                }
                Input("顯示名稱".tr, name) { if (it.length <= 40) name = it }
                Input("狀態消息".tr, bio) { if (it.length <= 120) bio = it }
                Input("所在地".tr, place) { if (it.length <= 60) place = it }
                Input("工作".tr, work) { if (it.length <= 80) work = it }
                Note("也會說的語言".tr + " · " + "可多選".tr)
                options.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { code ->
                            val on = code in langs
                            Box(Modifier.weight(1f).height(42.dp).clip(shape)
                                .background(if (on) Paper.navy else Paper.card, shape)
                                .border(1.dp, if (on) Paper.navy else Paper.line, shape)
                                .touch("profLang:$code") {
                                    langs = if (on) langs - code else if (langs.size < 8) langs + code else langs
                                }, contentAlignment = Alignment.Center) {
                                Label(roomLangName(code), 14f, if (on) Paper.card else Paper.navy, 800, 20f,
                                    align = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Act(if (busy) "儲存中…".tr else "儲存".tr, true) { save() }
                message?.let { Note(it) }
                Note("好友看到的名字、狀態消息、所在地、工作、語言都從這裡更新；對方的手機會在下次打開時看到。".tr)
            }
        }
    }
}
