package com.example.wristai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.AccountServiceError
import com.example.voiceai.talkcore.TalkMsg
import com.example.voiceai.talkcore.accountErrorText
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import kotlinx.coroutines.*
import java.util.UUID

private fun accountFailure(e: Exception): String {
    if (e is CancellationException) throw e
    return accountErrorText((e as? AccountServiceError)?.code ?: 503, null)
}

@Composable
internal fun AccountContacts(account: String, query: String, showInvite: Boolean, open: (String) -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var friends by remember(account) { mutableStateOf(emptyList<String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var invite by remember { mutableStateOf(false) }
    LaunchedEffect(account, refresh) {
        try {
            val list = withContext(Dispatchers.IO) {
                AccountClient.friends(AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null))
            }
            check(list.contact == account)
            friends = list.friends
            error = null
        } catch (e: Exception) {
            friends = emptyList()
            error = accountFailure(e)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (showInvite) PaperPill("好友邀請".tr, small = true) { invite = !invite }
        PaperPill("重新整理".tr, small = true) { refresh++ }
    }
    if (invite && showInvite) AccountFriends { refresh++ }
    error?.let { DP(it.tr) }
    friends.filter { it.contains(query, true) }.forEach { friend ->
        DPill(friend, tag = "account:dm:$friend") { open(friend) }
    }
}

@Composable
internal fun AccountConversation(account: String, peer: String, back: () -> Unit) {
    BackHandler(onBack = back)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var messages by remember { mutableStateOf(emptyList<TalkMsg>()) }
    var draft by remember { mutableStateOf("") }
    var id by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var invalid by remember { mutableStateOf(false) }

    suspend fun exchange(text: String? = null, client: String? = null) {
        val after = messages.lastOrNull()?.seq ?: 0
        try {
            val received = withContext(Dispatchers.IO) {
                if (AccountStore.contact(context) != account) throw AccountServiceError(401, null)
                val secret = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                AccountClient.messages(secret, peer, after, text, client)
            }
            if (invalid) return
            if (received.isNotEmpty()) {
                messages = (messages + received).distinctBy { it.seq }.sortedBy { it.seq }.takeLast(300)
            }
            if (text != null) { draft = ""; id = null }
            if (id == null) error = null
        } catch (e: Exception) {
            if (e is AccountServiceError && e.code in listOf(401, 403)) {
                invalid = true
                messages = emptyList()
            }
            error = accountFailure(e)
        }
    }

    LaunchedEffect(account, peer) {
        while (isActive && !invalid) {
            if (!sending) exchange()
            delay(if (error == null) 3500 else 12000)
        }
    }
    LaunchedEffect(messages.lastOrNull()?.seq) {
        if (messages.isNotEmpty()) list.scrollToItem(messages.lastIndex)
    }
    Column(Modifier.fillMaxSize().imePadding().padding(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PaperPill("返回".tr, small = true, click = back)
            Label(peer, literal = true)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list) {
            items(messages, key = { it.seq }) { msg ->
                ChatBubble(msg.name, msg.from == account, Paper.navy) {
                    Label(msg.text.orEmpty(), literal = true)
                }
            }
        }
        error?.let { DP(it.tr) }
        if (!invalid) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                DSearch(draft, "輸入訊息".tr, "account:message") {
                    if (!sending && it != draft) { draft = it.take(2000); id = null }
                }
            }
            DPill("傳送".tr, tag = "account:send") {
                if (!sending && draft.isNotBlank()) {
                    sending = true
                    val client = id ?: UUID.randomUUID().toString().replace("-", "").also { id = it }
                    scope.launch {
                        try { exchange(draft.trim(), client) } finally { sending = false }
                    }
                }
            }
        }
    }
}
