package com.example.voiceai.talkcore

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 假的平台：記憶體裡的主機回應、檔案、已讀；偵測：有中文字 → zh，其他 → en；翻譯 → 「譯:原文」。 */
private class FakePlatform : ChatPlatform {
    val routes = mutableMapOf<String, Pair<Int, String>>()
    val posted = mutableListOf<Pair<String, String?>>()
    val files = mutableMapOf<String, String>()
    val marks = mutableMapOf<String, Int>()
    override fun bases() = listOf("http://h")
    override fun token(base: String) = "tok"
    override fun myId(base: String) = "me"
    override fun myName() = "Me"
    var spokenLanguage = "zh-TW"
    override fun mySpeak() = spokenLanguage
    override fun codeOf(lang: String) = lang.substringBefore('-')
    override fun http(method: String, url: String, body: String?, token: String, readMs: Int, done: (Int, String) -> Unit) {
        val path = url.removePrefix("http://h")
        if (method == "POST") posted += path to body
        val r = routes.entries.firstOrNull { path.startsWith(it.key) }?.value ?: (404 to """{"error":"not found"}""")
        done(r.first, r.second)
    }
    override fun readMsgs(key: String) = files[key]
    override fun writeMsgs(key: String, text: String) { files[key] = text }
    override fun deleteMsgs(key: String) { files.remove(key) }
    override fun readMarks() = marks.toMap()
    override fun saveReadMark(key: String, seq: Int) { marks[key] = seq }
    override fun detect(text: String, done: (String?) -> Unit) = done(if (text.any { it.code in 0x4E00..0x9FFF }) "zh" else "en")
    override fun translate(text: String, src: String, done: (String?) -> Unit) = done("譯:$text")
    var groupsFile: String? = null
    override fun readGroups() = groupsFile
    override fun writeGroups(text: String) { groupsFile = text }
}

private val text = TalkText { key, args -> args.foldIndexed(key) { i, s, a -> s.replace("{$i}", a) } }

private const val GROUP = """{"id":"g1","name":"Trip","owner":"a","seq":2,"dm":false,
  "members":[{"id":"a","name":"Ana","lang":"en-US","uid":"","av":0},{"id":"me","name":"Me","lang":"zh-TW","uid":"","av":0}],"invited":[]"""

class ChatStoreTest {
    private suspend fun <T> waitFor(store: ChatStore, cond: (ChatState) -> Boolean, get: (ChatState) -> T): T =
        withContext(Dispatchers.Default) { withTimeout(3_000) { get(store.state.first(cond)) } }

    @Test fun listUnreadSyncTranslateAndRead() = runTest {
        val p = FakePlatform()
        p.routes["/v1/talk/groups/g1"] = 200 to "$GROUP,\"msgs\":[" +
            """{"seq":1,"from":"a","name":"Ana","lang":"en-US","kind":"text","at":1795927518,"text":"Hello"},""" +
            """{"seq":2,"from":"me","name":"Me","lang":"zh-TW","kind":"text","at":1795927519,"text":"你好"}]}"""
        p.routes["/v1/talk/groups"] = 200 to """{"groups":[$GROUP}]}"""
        val s = ChatStore(p, text)
        s.load()
        s.refresh()
        assertEquals(listOf("Trip"), s.state.value.groups.map { it.name })
        s.onPresence("http://h", """{"groups":{"g1":{"seq":2}}}""")
        assertEquals(2, s.state.value.totalUnread())
        s.sync()
        // 別人的翻好、我的只記語言
        val tr = waitFor(s, { st -> st.msgs["http://h|g1"]?.firstOrNull()?.translated != null }) { it.msgs["http://h|g1"]!! }
        assertEquals("譯:Hello", tr[0].translated)
        assertEquals("en", tr[0].src)
        assertEquals(2, s.state.value.unread(s.state.value.groups[0]))        // 同步不算已讀
        assertTrue(p.files["http://h|g1"]!!.contains("Hello"))               // 有存檔
        s.open(s.state.value.groups[0])
        assertEquals(0, s.state.value.unread(s.state.value.groups[0]))        // 打開＝看過
        assertEquals(2, p.marks["http://h|g1"])
        s.close()
        val mine = waitFor(s, { st -> st.msgs["http://h|g1"]?.getOrNull(1)?.src != null }) { it.msgs["http://h|g1"]!![1] }
        assertNull(mine.translated)
        assertEquals("zh", mine.src)
    }

    @Test fun taigiChatUsesMandarinPivotAndPreservesOriginal() = runTest {
        val raw = "你甘有閒？"
        for ((language, expected) in listOf("zh-TW" to "你有空嗎？", "en" to "譯:你有空嗎？")) {
            val p = FakePlatform().apply { spokenLanguage = language }
            val message = """{"seq":1,"from":"a","kind":"text","lang":"zh-TW","text":"$raw"}"""
            p.routes["/v1/talk/groups/g1"] = 200 to """$GROUP,"msgs":[$message]}"""
            p.routes["/v1/talk/groups"] = 200 to """{"groups":[$GROUP}]}"""
            val store = ChatStore(p, text)
            store.load()
            store.refresh()
            store.sync()
            val translated = waitFor(store, { it.msgs["http://h|g1"]?.firstOrNull()?.translated != null }) {
                it.msgs.getValue("http://h|g1").first()
            }
            assertEquals(raw, translated.text)
            assertEquals("nan", translated.src)
            assertEquals(expected, translated.translated)
            assertEquals("nan-TW", store.sendLang(raw))
            assertEquals("en", store.sendLang("Please send a picture"))
        }
    }

    @Test fun taigiPhraseMatchingKeepsAmbiguousTextUntouched() {
        assertEquals("這樣可以嗎？\n怎麼走？", TaigiChat.mandarinPivot("an2-ne1 敢會使？\n按怎行？"))
        assertEquals("你有空嗎？", TaigiChat.mandarinPivot("你有閒無？"))
        assertNull(TaigiChat.mandarinPivot("甘小姐買了甘蔗。"))
        assertNull(TaigiChat.mandarinPivot("你甘有閒？https://example.com/按怎行"))
        assertNull(TaigiChat.mandarinPivot("@按怎行"))
    }

    @Test fun sendCarriesLanguageAndManage() = runTest {
        val p = FakePlatform()
        p.routes["/v1/talk/groups/g1/msg"] = 200 to """{"seq":3}"""
        p.routes["/v1/talk/groups/g2/accept"] = 200 to GROUP.replace("g1", "g2").replace("Trip", "Club") + "}"
        p.routes["/v1/talk/groups/g1/leave"] = 200 to """{"ok":true}"""
        val s = ChatStore(p, text)
        val g = TalkProtocol.group("http://h", "$GROUP}")
        s.sendText(g, "See you tomorrow")
        assertTrue(p.posted.last().second!!.contains("\"lang\":\"en\""))
        s.sendText(g, "明天見")
        assertTrue(p.posted.last().second!!.contains("\"lang\":\"zh-TW\""))
        s.onPresence("http://h", """{"group_invites":[{"id":"g2","name":"Club","from":"a","from_name":"Ana","av":0,"members":["Ana"]}]}""")
        val joined = s.answer(s.state.value.invites.single(), true)
        assertEquals("Club", joined?.name)
        assertTrue(s.state.value.invites.isEmpty())
        p.files[g.key] = "[]"
        s.leave(g)
        assertNull(p.files[g.key])
    }

    @Test fun savedListAndUnreachableHost() = runTest {
        val p = FakePlatform()
        p.routes["/v1/talk/groups"] = 200 to """{"groups":[$GROUP}]}"""
        ChatStore(p, text).refresh()
        // 下次開 App：沒網路也先看得到存著的清單
        val p2 = FakePlatform().also { it.groupsFile = p.groupsFile }
        val s2 = ChatStore(p2, text)
        s2.load()
        assertEquals(listOf("Trip"), s2.state.value.groups.map { it.name })
        // 主機一時連不上：清單不要整個不見
        p2.routes["/v1/talk/groups"] = 500 to """{"error":"boom"}"""
        s2.refresh()
        assertEquals(listOf("Trip"), s2.state.value.groups.map { it.name })
    }

    @Test fun hostErrors() = runTest {
        val s = ChatStore(FakePlatform(), text)
        val e = assertFailsWith<ChatError> { s.openDm("http://h", "a") }
        assertTrue(e.message!!.contains("重新部署"))
    }
}
