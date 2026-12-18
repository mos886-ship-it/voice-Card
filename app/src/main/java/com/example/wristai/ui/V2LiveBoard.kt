package com.example.wristai.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.BoardEntry
import com.example.voiceai.talkcore.BoardTransfer
import com.example.voiceai.talkcore.TalkGroup
import com.example.wristai.*
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable internal fun liveBoardGroups(): Map<Int, TalkGroup> {
    val context = LocalContext.current
    val ids = remember { mutableMapOf<Triple<String, String?, List<String>>, Int>() }
    return chatState().groups.filter { group ->
        !group.dm && group.members.size > 1 &&
            group.members.any { it.id == TalkGroups.myId(context, group.base) }
    }.associateBy { group ->
        ids.getOrPut(Triple(group.key, TalkGroups.myId(context, group.base), group.members.map { it.id }.sorted())) { ids.size + 1 }
    }
}

internal class BoardClient(val context: Context, val group: TalkGroup) {
    val me = requireNotNull(TalkStore.identity(context, group.base))
    val endpoint = "${group.base}/v1/talk/groups/${group.id}"
    val relay = PhotoRelay("$endpoint/board-photo", me.token)

    fun request(path: String, body: JSONObject? = null): JSONObject {
        val (code, result) = RemoteTalk.http(if (body == null) "GET" else "POST",
            "$endpoint/$path", body, contactToken = me.token)
        check(code in 200..299)
        return result
    }

    suspend fun download(post: BoardEntry): List<File> {
        val namespace = listOf(group.key, me.id, post.sender).joinToString("|")
        val hash = MessageDigest.getInstance("SHA-256").digest(namespace.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val dir = File(context.cacheDir, "board/$hash").apply { mkdirs() }
        return post.photos.map { key ->
            if (post.sender == me.id) return@map File(boardDirectory(context), key).also { check(it.isFile) }
            val target = File(dir, key)
            if (!target.isFile) {
                val bytes = PhotoSeal.open(context, key, requireNotNull(relay.relayGet(post.sender, key)))
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                check(bounds.outMimeType == "image/jpeg" && bounds.outWidth in 1..2048 && bounds.outHeight in 1..2048)
                val tmp = File.createTempFile("img", ".part", dir)
                try {
                    tmp.writeBytes(bytes)
                    check(tmp.renameTo(target))
                } finally { tmp.delete() }
            }
            target
        }
    }
}

internal suspend fun publishBoard(context: Context, group: TalkGroup, text: String, photos: List<String>) =
    withContext(Dispatchers.IO) {
        runCatching {
            val client = BoardClient(context, group)
            val ids = group.members.map { it.id }
            require(!group.dm && client.me.id in ids)
            val draft = JSONObject(BoardTransfer.draft(ids, text, photos))
            val keys = client.request("keys").getJSONObject("keys")
            val peers = (ids - client.me.id).associateWith { keys.getString(it) }
            for (id in photos) {
                val image = File(boardDirectory(context), id).readBytes()
                for ((peer, pk) in peers) {
                    ensureActive()
                    val sealed = PhotoSeal.seal(pk, id, image)
                    check(client.relay.relayPut(peer, id, sealed) in 200..299)
                }
            }
            ensureActive()
            client.request("board", draft).getBoolean("ok")
        }.getOrDefault(false)
    }

@Composable internal fun LivePhotoBoard() {
    val groups = liveBoardGroups()
    var choice by remember { mutableStateOf<Int?>(null) }
    val active = choice?.takeIf { it in groups } ?: groups.keys.firstOrNull()
    if (groups.isEmpty()) DP("目前沒有可分享的群組。".tr)
    groups.forEach { (id, group) ->
        DPill(group.name, active == id, "board:group:$id") { choice = id }
    }
    groups[active]?.let { group -> key(active) { BoardFeed(group) } }
}

@Composable private fun BoardFeed(group: TalkGroup) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var posts by remember { mutableStateOf<List<BoardEntry>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(refresh) {
        failed = false
        posts = withContext(Dispatchers.IO) {
            runCatching { BoardTransfer.read(BoardClient(context, group).request("board").toString()) }.getOrNull()
        }
        failed = posts == null
    }
    DP("照片佈告保留 48 小時".tr)
    DPill("重新整理".tr, tag = "board:refresh") { refresh++ }
    if (failed) DP("無法讀取佈告".tr)
    if (posts?.isEmpty() == true) DP("目前沒有照片佈告".tr)
    posts.orEmpty().forEach { post ->
        key(post.sender, post.photos.first()) {
            DCard {
                DH4(group.members.find { it.id == post.sender }?.name ?: "群組成員".tr)
                DP(post.text)
                val scope = rememberCoroutineScope()
                var files by remember { mutableStateOf<List<File>?>(null) }
                var loading by remember { mutableStateOf(false) }
                var error by remember { mutableStateOf(false) }
                if (files != null) BoardPhotoPreview(files.orEmpty())
                else DPill(when {
                    loading -> "下載中".tr
                    error -> "重試下載".tr
                    else -> "查看照片".tr
                }) {
                    if (!loading) {
                        loading = true
                        scope.launch {
                            files = withContext(Dispatchers.IO) {
                                runCatching { BoardClient(context, group).download(post) }.getOrNull()
                            }
                            error = files == null
                            loading = false
                        }
                    }
                }
            }
        }
    }
}
