package com.example.wristai.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.ChatStore
import com.example.voiceai.talkcore.TalkMsg
import com.example.wristai.ChatMessageOutbox
import com.example.wristai.TalkGroups
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 正式版（live）的 V2 聊天室：把真正的對話資料（TalkGroups／talkcore ChatStore）接進新版畫面。
 * 取代原本 chatreal → 舊聊天室的路徑（MAIN2_FEATURE_AUDIT 19／X1）。
 * 支援：文字、內建貼圖、回覆、收回、已讀字樣、翻譯（ChatStore 翻好的）、離線補送（ChatMessageOutbox）。
 * 模擬版仍用 V2Chat（V2Workspace／V2ChatSession）；這支不讀模擬資料。
 */
private sealed interface LiveChatRow {
    val at: Long
    val rowKey: String
    data class Real(val m: TalkMsg) : LiveChatRow {
        override val at: Long get() = m.at
        override val rowKey: String get() = "m" + m.seq
    }
    data class Queued(val e: ChatMessageOutbox.Entry) : LiveChatRow {
        override val at: Long get() = e.at
        override val rowKey: String get() = "q" + e.id
    }
}

@Composable
internal fun V2LiveChat(roomKey: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chats = chatState()
    val g = chats.groups.firstOrNull { TalkGroups.key(it) == roomKey }
    if (g == null) {
        BackHandler(onBack = onBack)
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            Label("還沒有聊天", 17f, Paper.navy, 900, 24f)
            Spacer(Modifier.height(10.dp))
            PaperPill("返回") { onBack() }
        }
        return
    }
    val me = remember(g.base) { TalkGroups.myId(context, g.base) }
    val list = chats.msgs[roomKey].orEmpty()
    val title = chatFormat.title(g, me)
    BackHandler(onBack = onBack)

    // 開著聊天室：長輪詢＋已讀（talkcore ChatStore.open）；關掉就停。
    DisposableEffect(roomKey) {
        TalkGroups.open(context, g)
        onDispose { TalkGroups.close() }
    }

    // 送出的訊息走 outbox：沒網路也先排隊、失敗可重傳（離線補送）。
    val outbox = remember(roomKey, me) { me?.let { ChatMessageOutbox.forChat(context, g, it) } }
    val outgoing = outbox?.entries?.collectAsState()?.value.orEmpty()
    val queued = outbox?.queued?.collectAsState()?.value.orEmpty()
    val sending = outbox?.sending?.collectAsState()?.value
    LaunchedEffect(outbox, list) { if (me != null) outbox?.reconcile(list, me) }

    var text by rememberSaveable(roomKey) { mutableStateOf("") }
    var replySeq by rememberSaveable(roomKey) { mutableStateOf<Int?>(null) }
    var selected by remember(roomKey) { mutableStateOf<Int?>(null) }
    var stickers by rememberSaveable(roomKey) { mutableStateOf(false) }
    var recallTarget by remember(roomKey) { mutableStateOf<TalkMsg?>(null) }
    var recalling by remember(roomKey) { mutableStateOf(false) }
    val listState = rememberLazyListState()

    fun toast(m: String) = Toast.makeText(context, m, Toast.LENGTH_LONG).show()
    fun send(kind: String, content: String) {
        if (outbox == null) { toast("傳送失敗".tr); return }
        val re = replySeq
        replySeq = null
        outbox.enqueue(kind, content, re)
    }
    fun sendText() {
        val draft = text.trim()
        if (draft.isEmpty()) return
        send("text", draft)
        text = ""
        selected = null
        scope.launch { listState.scrollToItem(0) }
    }

    val synced = list.filter { it.from == me }.mapNotNull { it.client }.toSet()
    val seqs = list.map { it.seq }.toSet()
    val pending = outgoing.filterNot { it.id in synced || it.seq in seqs }
    val bySeq = remember(list) { list.associateBy { it.seq } }
    val rows = remember(list, pending) {
        (list.filterNot { it.kind == "recall" || it.kind == "videoend" }.map { LiveChatRow.Real(it) } +
            pending.map { LiveChatRow.Queued(it) }).sortedBy { it.at }
    }

    Column(Modifier.fillMaxSize().background(Paper.ground).themeArt().imePadding()) {
        // 頁首：返回＋聊天室名稱
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(Modifier.size(40.dp).background(Paper.card, CircleShape).border(1.dp, Paper.line, CircleShape)
                .touch("liveChatBack", onBack), contentAlignment = Alignment.Center) {
                Label("‹", 20f, Paper.navy, 400, literal = true)
            }
            Label(title, 17f, Paper.navy, 900, 24f, modifier = Modifier.weight(1f), maxLines = 1, literal = true)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("liveThread").padding(horizontal = 18.dp),
            state = listState, reverseLayout = true, verticalArrangement = Arrangement.Top) {
            items(rows.asReversed(), key = { it.rowKey }) { row ->
                when (row) {
                    is LiveChatRow.Real -> {
                        val m = row.m
                        val sys = chatFormat.systemText(g, m, me)
                        if (sys != null) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                Label(sys, 12.5f, Paper.muted, 400, 19f, literal = true)
                            }
                        } else {
                            val mine = m.from == me
                            val who = chatFormat.sender(g, m, me)
                            ChatBubble(who, mine,
                                if (mine) Paper.navy else if (m.from.hashCode() % 2 == 0) Paper.green else Paper.blue,
                                Modifier.touch("bubble" + m.seq) { selected = if (selected == m.seq) null else m.seq }) {
                                if (m.kind == "recalled") {
                                    Label("已收回", 14f, Paper.muted, 400)
                                } else {
                                    m.re?.let { re ->
                                        Label("↳ " + chatFormat.quote(g, bySeq[re], me), 13f, Paper.muted, 500,
                                            maxLines = 2, literal = true)
                                        H(5f); Hairline(); H(5f)
                                    }
                                    when (m.kind) {
                                        "sticker" -> Label(m.sticker?.removePrefix("e:").orEmpty(), 32f, Paper.navy, 400, literal = true)
                                        "location" -> Label("[" + "位置".tr + "]" + (m.place?.let { " $it" } ?: ""),
                                            14.88f, weight = 400, line = 24.5f, literal = true)
                                        "call", "video" -> Label(chatFormat.preview(g, m, me),
                                            14.88f, weight = 400, line = 24.5f, literal = true)
                                        else -> Label(m.text.orEmpty(), 14.88f, weight = 400, line = 24.5f, literal = true)
                                    }
                                    m.translated?.takeIf { it.isNotBlank() && it != m.text }?.let { tr ->
                                        TranslationDivider()
                                        Label(tr, 12.8f, Paper.muted, 400, 21f, modifier = Modifier.testTag("translation" + m.seq), literal = true)
                                    }
                                    if (mine) chatFormat.readLabel(g, m, me)?.let {
                                        Label(it, 11.5f, Paper.muted, 400, 17f, literal = true)
                                    }
                                }
                            }
                            if (selected == m.seq && m.kind != "recalled" && m.content) {
                                H(6f)
                                Row(Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, if (mine) Alignment.End else Alignment.Start)) {
                                    PaperPill("回覆", small = true) { replySeq = m.seq; selected = null }
                                    if (mine) PaperPill("收回", small = true) { recallTarget = m }
                                }
                            }
                        }
                    }
                    is LiveChatRow.Queued -> {
                        val e = row.e
                        val busy = e.id in queued || e.id == sending
                        val failed = e.seq == null && !busy
                        ChatBubble("我", true, Paper.navy) {
                            val body = if (e.kind == "sticker") e.content.removePrefix("e:") else e.content
                            Label(body, 14.88f, weight = 400, line = 24.5f, literal = true)
                            Label(if (busy) "傳送中".tr else "傳送失敗".tr, 11.5f, Paper.muted, 400, 17f, literal = true)
                        }
                        if (e.seq == null && e.id != sending) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                                if (failed) PaperPill("重傳", small = true) { outbox?.retry(e.id) }
                                PaperPill("取消傳送", small = true) { outbox?.cancel(e.id) }
                            }
                        }
                    }
                }
            }
        }
        H(8f)

        // 回覆預覽
        replySeq?.let { seq ->
            Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Label("↳ " + chatFormat.quote(g, bySeq[seq], me), 14f, Paper.second, 500,
                    modifier = Modifier.weight(1f), maxLines = 1, literal = true)
                PaperPill("取消回覆", small = true) { replySeq = null }
            }
        }

        // 內建貼圖（talkcore ChatStore.STICKERS，跟舊聊天室同一套）
        if (stickers) Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            ChatStore.STICKERS.chunked(6).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { emoji ->
                        Box(Modifier.size(44.dp).clip(CircleShape).background(Paper.cream)
                            .border(1.dp, Paper.line, CircleShape)
                            .clickable { stickers = false; send("sticker", "e:$emoji") },
                            contentAlignment = Alignment.Center) {
                            Label(emoji, 22f, Paper.navy, 400, literal = true)
                        }
                    }
                }
            }
        }

        // 輸入列
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).heightIn(min = 72.dp)
            .shadow(2.dp, Paper.round(18.dp)).background(Paper.card, Paper.round(18.dp))
            .border(1.dp, Paper.line, Paper.round(18.dp)).padding(horizontal = 15.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            BasicTextField(text, { text = it.take(300); if (it.isNotEmpty()) stickers = false },
                Modifier.weight(1f).testTag("訊息"), maxLines = 3,
                textStyle = TextStyle(color = Paper.navy, fontSize = 16.sp, lineHeight = 23.sp),
                cursorBrush = SolidColor(Paper.navy),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { sendText() }),
                decorationBox = { field ->
                    if (text.isEmpty()) Label("說話或打字，大D 即時翻譯…", 16f, Paper.muted, 400, 23f)
                    field()
                })
            if (text.isNotBlank()) PaperPill("傳送", true, click = ::sendText)
            else PaperPill("顯示貼圖", stickers, true) { stickers = !stickers }
        }
        H(12f)
    }

    if (recallTarget != null) {
        val m = recallTarget!!
        AlertDialog(
            onDismissRequest = { if (!recalling) recallTarget = null },
            title = { Text("收回訊息".tr) },
            text = { Text("這則訊息會從雙方的聊天室收回。".tr) },
            dismissButton = { TextButton(onClick = { if (!recalling) recallTarget = null }) { Text("取消".tr) } },
            confirmButton = {
                TextButton(onClick = {
                    if (!recalling) {
                        recalling = true
                        scope.launch {
                            try {
                                TalkGroups.recall(context, g, seq = m.seq)
                                recallTarget = null
                            } catch (c: CancellationException) {
                                throw c
                            } catch (_: Exception) {
                                toast("無法收回訊息".tr)
                            } finally { recalling = false }
                        }
                    }
                }) { Text("收回".tr) }
            },
        )
    }
}
