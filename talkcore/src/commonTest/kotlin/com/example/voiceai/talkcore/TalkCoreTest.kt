package com.example.voiceai.talkcore

import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TalkEchoTest {
    @Test fun sameRoomLineThatStartedFirstIsNotEcho() {
        val now = 1_000_000L
        TalkEcho.remember("我們明天下午在車站見面", now - 500)              // 對方那句 0.5 秒前才到
        assertFalse(TalkEcho.isEcho("我們明天下午在車站見面", now, since = now - 2_000))   // 我這句 2 秒前就開始出字：同房，不是回音
        assertTrue(TalkEcho.isEcho("我們明天下午在車站見面", now, since = now - 200))      // 播出來之後才聽到：回音
        assertTrue(TalkEcho.isEcho("我們明天下午在車站見面", now))                         // 舊的呼叫方式不變
    }

    @AfterTest fun reset() = TalkEcho.clear()

    @Test fun relayPollRequiresSecureUrlAndCredentials() {
        val response = """{"relay":{"url":"turns:relay.example.com:443?transport=tcp","username":"1500:fixture","password":"fixture"}}"""
        assertEquals("turns:relay.example.com:443?transport=tcp", DirectChatConnection.relayFromPoll(response)?.url)
        assertEquals("turn:203.0.113.7:3479", DirectChatConnection.relayFromPoll(response.replace("turns:relay.example.com:443?transport=tcp", "turn:203.0.113.7:3479"))?.url)
        assertEquals("turn:relay.example.com:3479?transport=udp", DirectChatConnection.relayFromPoll(response.replace("turns:relay.example.com:443?transport=tcp", "turn:relay.example.com:3479?transport=udp"))?.url)
        assertEquals(null, DirectChatConnection.relayFromPoll(response.replace("turns:", "stun:")))
        assertEquals(null, DirectChatConnection.relayFromPoll(response.replace("tcp", "tcp&x=1")))
        assertEquals(null, DirectChatConnection.relayFromPoll(response.replace("\"fixture\"", "\"\"")))
        assertEquals(null, DirectChatConnection.relayFromPoll("""{"signals":[]}"""))
    }

    @Test fun photoKeepsNegotiatingAndResolvesSimultaneousOffers() {
        val link = DirectChatConnection
        assertEquals(false, link.canReplace(false, false, 15_000))
        assertEquals(true, link.canReplace(false, false, 32_000))
        assertEquals(true, link.canReplace(false, true, 3_000))
        assertEquals(false, link.canReplace(true, false, 60_000))
        assertEquals(false, link.acceptsOffer("a", "b", true, false, false, 1_000))
        assertEquals(true, link.acceptsOffer("b", "a", true, false, false, 1_000))
        assertEquals(true, link.acceptsOffer("a", "b", false, false, true, 1_000))
        assertEquals(false, link.acceptsOffer("a", "b", false, false, false, 1_000))
        assertEquals(true, link.acceptsOffer("a", "b", true, false, false, 11_000))   // 舊的試了 10 秒還沒連上：讓給新 offer
        assertEquals(false, link.acceptsOffer("a", "b", true, true, false, 60_000))   // 已經連上的不換
    }

    @Test fun translationHeardBackIsEcho() {
        val now = 1_000_000L
        TalkEcho.remember("我們明天下午在車站見面", now - 3_000)
        assertTrue(TalkEcho.isEcho("明天下午在車站見面", now))          // 辨識到一部分
        assertTrue(TalkEcho.isEcho("我們明天下午在車站見麵", now))       // 一個字聽錯
    }

    @Test fun realReplyIsNotEcho() {
        val now = 1_000_000L
        TalkEcho.remember("我們明天下午在車站見面", now - 3_000)
        assertFalse(TalkEcho.isEcho("好啊那我三點到", now))
        assertFalse(TalkEcho.isEcho("好", now))                          // 太短不判斷
    }

    @Test fun englishAndOldLines() {
        val now = 1_000_000L
        TalkEcho.remember("See you at the station tomorrow", now - 2_000)
        assertTrue(TalkEcho.isEcho("see you at the station", now))
        assertFalse(TalkEcho.isEcho("I will bring the tickets", now))
        TalkEcho.clear()
        TalkEcho.remember("See you at the station tomorrow", now - 25_000)
        assertFalse(TalkEcho.isEcho("see you at the station", now))     // 超過 20 秒就不算
    }
}

class LangRulesTest {
    @Test fun detectedTags() {
        assertEquals("en", LangRules.cleanDetected("en"))
        assertEquals("zh", LangRules.cleanDetected("zh-Hant"))
        assertNull(LangRules.cleanDetected("und"))
        assertNull(LangRules.cleanDetected("ar-Latn"))                    // Hello Ana 曾被猜成這個
    }

    @Test fun sendLang() {
        assertEquals("zh-TW", LangRules.sendLang("我們去吃飯", "zh", "zh-TW", "zh"))   // 跟設定一樣 → 完整設定
        assertEquals("en", LangRules.sendLang("Good night everyone", "en", "zh-TW", "zh"))
        assertEquals("en", LangRules.sendLang("Ok thanks", null, "zh-TW", "zh"))     // 太短、拉丁字母、我說中文 → en
        assertEquals("es-ES", LangRules.sendLang("Ok gracias", null, "es-ES", "es"))  // 我說拉丁字母的語言 → 我的設定
        assertEquals("ko", LangRules.sendLang("안녕", null, "zh-TW", "zh"))
        assertEquals("ja", LangRules.sendLang("ありがとう", null, "zh-TW", "zh"))
        assertEquals("zh", LangRules.sendLang("你好", null, "en-US", "en"))
    }
}

class TalkProtocolTest {
    private val groupJson = """{"id":"g1","name":"Trip","owner":"a","seq":7,"dm":false,
        "members":[{"id":"a","name":"Ana","lang":"es-ES","uid":"Y75C-A2BT","av":12},{"id":"me","name":"Me","lang":"zh-TW","uid":"","av":0}],
        "invited":[{"id":"b","name":"Bob","lang":"ko-KR","uid":"","av":0}],
        "msgs":[{"seq":6,"from":"a","name":"Ana","lang":"es","kind":"text","at":1795927518.5,"text":"Hola"},
                {"seq":7,"from":"a","name":"Ana","lang":"es-ES","kind":"location","at":1795927519,"lat":25.0339,"lon":121.5645,"acc":20,"place":"Taipei 101"}]}"""

    @Test fun parseGroupAndMsgs() {
        val g = TalkProtocol.group("http://h", groupJson)
        assertEquals("http://h|g1", g.key)
        assertEquals(listOf("Ana", "Me"), g.members.map { it.name })
        assertEquals("Bob", g.invited.single().name)
        val m = TalkProtocol.msgs(groupJson)
        assertEquals(1795927518500L, m[0].at)
        assertEquals("Hola", m[0].text)
        assertEquals(20, m[1].acc)
        assertEquals("Taipei 101", m[1].place)
    }

    @Test fun localSaveRoundTripAndOldAndroidFiles() {
        val list = TalkProtocol.msgs(groupJson).mapIndexed { i, m -> if (i == 0) m.copy(translated = "你好", src = "es") else m }
        assertEquals(list, TalkProtocol.loadMsgs(TalkProtocol.saveMsgs(list)))
        // Android 1.1.264 以前存的格式（org.json：null 欄位不寫、tr／src 可能有）
        val old = """[{"seq":3,"from":"a","name":"Ana","lang":"en-US","kind":"text","at":1795900000,"text":"Hi","tr":"嗨"}]"""
        assertEquals("嗨", TalkProtocol.loadMsgs(old).single().translated)
        assertEquals(emptyList(), TalkProtocol.loadMsgs("broken"))
    }

    @Test fun oldIosFilesAndGroupList() {
        // iOS 1.1.265 以前存的聊天記錄（Swift Codable：譯文叫 translated、at 是秒）
        val ios = """[{"seq":4,"from":"a","name":"Ana","lang":"es","kind":"text","at":1795900000.25,"text":"Hola","translated":"你好"}]"""
        val m = TalkProtocol.loadMsgs(ios).single()
        assertEquals("你好", m.translated)
        assertEquals(1795900000250L, m.at)
        assertEquals("嗨", TalkProtocol.withTranslation(m, "嗨", "es").translated)
        // 聊天室清單：存了再讀一樣；iOS 舊格式（沒有 av、uid 可能沒有）也讀得到
        val g = TalkProtocol.group("http://h", groupJson)
        assertEquals(listOf(g), TalkProtocol.loadGroups(TalkProtocol.saveGroups(listOf(g))))
        val oldIos = """[{"id":"g1","base":"http://h","name":"Trip","owner":"a","seq":7,"members":[{"id":"a","name":"Ana","lang":"es-ES"}],"dm":true}]"""
        val og = TalkProtocol.loadGroups(oldIos).single()
        assertEquals("http://h|g1", og.key)
        assertTrue(og.dm)
        assertEquals(emptyList(), og.invited)
    }

    @Test fun recallRemovesCachedTextAndCannotTargetAnotherAuthor() {
        val old = TalkMsg(1, "author", "A", "en", "text", 10, text = "sent", translated = "translated")
        val event = TalkMsg(2, "author", "A", "en", "recall", 11, who = "msg:1")
        assertEquals(old, TalkProtocol.merge(listOf(old), listOf(event.copy(from = "other"))).first())
        val recalled = TalkProtocol.merge(listOf(old), listOf(event))
        assertEquals("recalled", recalled.first().kind)
        assertEquals(null, recalled.first().text)
        assertEquals(null, recalled.first().translated)
        assertEquals(recalled, TalkProtocol.merge(recalled, listOf(old)))
    }

    @Test fun videoEndMarksTheInvite() {
        val invite = TalkMsg(4, "a", "Ana", "es", "video", 10)
        val end = TalkMsg(5, "b", "Bo", "ko", "videoend", 20, re = 4, state = "ended")
        val merged = TalkProtocol.merge(listOf(invite), listOf(end))
        assertEquals("ended", merged.first { it.seq == 4 }.state)
        // 存檔再讀回來還在；主機後來給的舊版本（沒 state）不會蓋掉
        val saved = TalkProtocol.loadMsgs(TalkProtocol.saveMsgs(merged))
        assertEquals("ended", saved.first { it.seq == 4 }.state)
        assertEquals("ended", TalkProtocol.merge(saved, listOf(invite)).first { it.seq == 4 }.state)
        // 主機直接寫在邀請上的 state 也讀得到；不認得的值不收
        assertEquals("cancelled", TalkProtocol.msg(TalkProtocol.obj("""{"seq":4,"from":"a","kind":"video","at":1,"state":"cancelled"}""")).state)
        assertNull(TalkProtocol.msg(TalkProtocol.obj("""{"seq":4,"from":"a","kind":"video","at":1,"state":"x"}""")).state)
    }

    @Test fun mergeKeepsTranslations() {
        val a = TalkMsg(1, "x", "X", "en", "text", 1, text = "Hi", translated = "嗨", src = "en")
        val merged = TalkProtocol.merge(listOf(a), listOf(a.copy(translated = null, src = null), a.copy(seq = 2)))
        assertEquals(listOf(1, 2), merged.map { it.seq })
        assertEquals("嗨", merged[0].translated)
    }

    @Test fun presence() {
        val p = TalkProtocol.obj("""{"groups":{"g1":{"seq":9,"name":"Trip"}},"group_invites":[{"id":"g2","name":"Club","from":"a","from_name":"Ana","av":0,"members":["Ana"]}]}""")
        assertEquals(mapOf("g1" to 9), TalkProtocol.groupSeqs(p))
        assertEquals("Club", TalkProtocol.invites("http://h", p)!!.single().name)
        assertNull(TalkProtocol.invites("http://h", TalkProtocol.obj("{}")))
    }
}

class ChatFormatTest {
    private val text = TalkText { key, args -> args.foldIndexed(key) { i, s, a -> s.replace("{$i}", a) } }
    private val fmt = ChatFormat(text, nickname = { _, id -> if (id == "a") "ProfeAna" else null }, zone = { TimeZone.of("Asia/Taipei") })
    private val g = TalkGroup("h", "g", "Trip", "a", 5, listOf(TalkMember("a", "Ana", "es", "", 0), TalkMember("me", "Me", "zh", "", 0)))
    private val dm = g.copy(id = "d", name = "", dm = true)

    @Test fun previewsAndSystem() {
        val t = TalkMsg(1, "a", "Ana", "es", "text", 0, text = "Hola", translated = "你好")
        assertEquals("ProfeAna：你好", fmt.preview(g, t, "me"))
        assertEquals("你好", fmt.preview(dm, t, "me"))
        assertEquals("ProfeAna", fmt.title(dm, "me"))
        assertEquals("[貼圖]", fmt.preview(g, t.copy(kind = "sticker", from = "me"), "me"))
        assertEquals("ProfeAna：[視訊邀請]", fmt.preview(g, t.copy(kind = "video", text = null), "me"))
        assertEquals("ProfeAna：[視訊邀請] 已取消", fmt.preview(g, t.copy(kind = "video", text = null, state = "cancelled"), "me"))
        assertEquals("已結束", fmt.videoStatus(t.copy(kind = "video", state = "ended")))
        assertNull(fmt.videoStatus(t.copy(kind = "video")))
        assertEquals("我 邀請了 Bob", fmt.systemText(g, TalkMsg(2, "me", "Me", "zh", "invite", 0, who = "b", whoName = "Bob"), "me"))
        assertEquals("ProfeAna 把 我 移出群組", fmt.systemText(g, TalkMsg(3, "a", "Ana", "es", "remove", 0, who = "me"), "me"))
        assertNull(fmt.systemText(g, t, "me"))
    }

    @Test fun times() {
        val now = 1_795_927_518_000L                     // 2026-11-29 台北 晚上
        assertEquals(fmt.clock(now), fmt.listTime(now, now))
        assertEquals("昨天", fmt.listTime(now - 86_400_000L, now))
        assertEquals("11/20", fmt.listTime(now - 9 * 86_400_000L, now))
        assertTrue(fmt.dayLabel(now - 9 * 86_400_000L, now) { listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")[it] }.startsWith("11/20（"))
        val a = TalkMsg(1, "a", "Ana", "es", "text", now)
        assertTrue(ChatFormat.firstInRun(null, a))
        assertFalse(ChatFormat.firstInRun(a, a.copy(seq = 2, at = now + 60_000)))
        assertTrue(ChatFormat.firstInRun(a, a.copy(seq = 2, at = now + 200_000)))
        assertTrue(fmt.newDay(a.copy(at = now - 86_400_000L), a))
        assertEquals(3, ChatFormat.unread(g, 8, 5))
    }
}

class ChatPlusTest {
    private val text = TalkText { key, args -> args.foldIndexed(key) { i, s, a -> s.replace("{$i}", a) } }
    private val fmt = ChatFormat(text, nickname = { _, _ -> null }, zone = { TimeZone.of("Asia/Taipei") })
    private val members = listOf(TalkMember("a", "Ana", "es", "", 0), TalkMember("b", "Bo", "ko", "", 0), TalkMember("me", "Me", "zh", "", 0))

    @Test fun rowLayoutGroupsRunsAndShowsTimeOncePerMinute() {
        val t0 = 1_800_000_000_000L - 1_800_000_000_000L % 60_000
        val rows = listOf(
            ChatFormat.RowSpot("a", t0), ChatFormat.RowSpot("a", t0 + 10_000),      // 同一分鐘：只有第二則有時間
            ChatFormat.RowSpot("a", t0 + 70_000),                                   // 下一分鐘、同一串
            ChatFormat.RowSpot("sys", t0 + 80_000, system = true),                  // 系統訊息斷開
            ChatFormat.RowSpot("a", t0 + 90_000), ChatFormat.RowSpot("me", t0 + 95_000),
            ChatFormat.RowSpot("me", t0 + 400_000),                                 // 隔超過 3 分鐘：新的一串
        )
        val l = ChatFormat.layout(rows)
        assertEquals(listOf(true, false, false, true, true, true, true), l.map { it.first })
        assertEquals(listOf(false, true, true, false, true, true, true), l.map { it.showTime })
        assertEquals(emptyList(), ChatFormat.layout(emptyList()))
    }

    @Test fun readsReactsRepliesAndVoiceRoundTrip() {
        val json = """{"id":"g","name":"T","owner":"a","seq":9,"members":[],"reads":{"a":9,"b":3},
            "reacts":{"4":{"a":"👍","b":"👍","me":"❤️"},"x":{"a":"👍"},"5":{}},
            "msgs":[{"seq":9,"from":"b","name":"Bo","lang":"ko","kind":"voice","at":1,"text":"안녕","dur":7,"re":4}]}"""
        val g = TalkProtocol.group("h", json)
        assertEquals(mapOf("a" to 9, "b" to 3), g.reads)
        assertEquals(mapOf(4 to mapOf("a" to "👍", "b" to "👍", "me" to "❤️")), g.reacts)
        assertEquals(listOf(g), TalkProtocol.loadGroups(TalkProtocol.saveGroups(listOf(g))))
        val m = TalkProtocol.msgs(json).single()
        assertEquals(4, m.re); assertEquals(7, m.dur); assertFalse(m.system); assertTrue(m.content)
        assertEquals(listOf(m), TalkProtocol.loadMsgs(TalkProtocol.saveMsgs(listOf(m))))
        assertEquals(listOf("👍" to 2, "❤️" to 1), ChatFormat.reactions(g, 4))
        assertEquals("❤️", ChatFormat.myReaction(g, 4, "me"))
        assertEquals("0:07", fmt.duration(7))
    }

    @Test fun readLabels() {
        val g = TalkGroup("h", "g", "T", "a", 9, members, reads = mapOf("a" to 9, "b" to 3))
        val mine = TalkMsg(5, "me", "Me", "zh", "text", 0, text = "hi")
        assertEquals("1 人已讀", fmt.readLabel(g, mine, "me"))
        assertEquals("2 人已讀", fmt.readLabel(g, mine.copy(seq = 2), "me"))
        assertNull(fmt.readLabel(g, mine.copy(seq = 10), "me"))
        assertNull(fmt.readLabel(g, mine.copy(from = "a"), "me"))
        val dm = g.copy(dm = true, members = members.drop(1))
        assertEquals("已讀", fmt.readLabel(dm, mine.copy(seq = 3), "me"))
    }

    @Test fun quoteSearchTranscriptAndPinnedSort() {
        val g = TalkGroup("h", "g", "T", "a", 9, members)
        val t = TalkMsg(1, "a", "Ana", "es", "text", 0, text = "Hola\namigo", translated = "嗨 朋友")
        assertEquals("Ana：嗨 朋友", fmt.quote(g, t, "me"))
        assertEquals("我：👍", fmt.quote(g, t.copy(from = "me", kind = "sticker", sticker = "e:👍"), "me"))
        assertEquals("原訊息已不在", fmt.quote(g, null, "me"))
        val v = TalkMsg(2, "b", "Bo", "ko", "voice", 0, text = "안녕", translated = "你好", dur = 3)
        assertEquals("Bo：[語音] 你好", fmt.preview(g, v, "me"))
        val sys = TalkMsg(3, "a", "Ana", "es", "join", 0)
        assertEquals(listOf(1), ChatFormat.search(listOf(t, v, sys), "AMIGO"))
        assertEquals(listOf(2), ChatFormat.search(listOf(t, v, sys), "你好"))
        assertEquals(emptyList(), ChatFormat.search(listOf(t), "  "))
        assertEquals("Ana：嗨 朋友\nBo：你好", ChatFormat.transcript(listOf(t, v, sys), { it.name }))
        val gx = g.copy(id = "x")
        val gy = g.copy(id = "y")
        val gz = g.copy(id = "z")
        val last: Map<String, Long> = mapOf(gx.key to 3L, gy.key to 2L, gz.key to 1L)
        assertEquals(listOf("z", "x", "y"), ChatFormat.sorted(listOf(gx, gy, gz), setOf(gz.key)) { last[it.key] }.map { it.id })
    }

    @Test fun recallAlsoHidesVoice() {
        val v = TalkMsg(1, "b", "Bo", "ko", "voice", 0, text = "안녕", dur = 2)
        val r = TalkProtocol.merge(listOf(v), listOf(TalkMsg(2, "b", "Bo", "ko", "recall", 1, who = "msg:1")))
        assertEquals("recalled", r.first().kind)
        assertNull(r.first().text)
    }
}

class PttTextTest {
    @Test fun joinsPiecesOfOnePress() {
        assertEquals("我們明天見，記得帶傘", PttText.join(listOf("我們明天見，", "記得帶傘")))
        assertEquals("See you tomorrow and bring an umbrella", PttText.join(listOf("See you tomorrow", " and bring an umbrella ")))
        assertEquals("明天 Taipei 101 見", PttText.join(listOf("明天", "Taipei 101", "見")))
        assertEquals("", PttText.join(listOf(" ", "")))
        assertEquals("明天見 OK", PttText.joinTranslations(listOf("明天見", "OK")))
        assertEquals(null, PttText.joinTranslations(listOf("明天見", null)))
    }
}

class GroupKindArchiveTest {
    @Test fun familyGroupNormalizedToFriend() {
        val g = TalkProtocol.group("b", """{"id":"g","name":"我們這一家","owner":"o","seq":1,"kind":"family","members":[]}""")
        assertEquals("friend", g.kind)
        assertTrue(g.isFriendGroup)
        assertFalse(g.isTeam)
        assertFalse(g.archived)
    }

    @Test fun archivedTeamAndEventSummary() {
        val g = TalkProtocol.group("b", """{"id":"t","name":"週六登山團","owner":"o","seq":2,"kind":"activity","archived":true,"archived_at":1766000000000,"members":[]}""")
        assertTrue(g.isTeam)
        assertTrue(g.archived)
        assertEquals(1766000000000L, g.archivedAt)
        val evs = TalkProtocol.eventList("""{"events":[{"id":"e1","title":"週六登山","sample":"hiking","status":"archived","at":1766100000000,"place":{"name":"十八尖山","lat":24.79,"lon":120.97},"going":2,"declined":1,"not_replied":3,"host":"o","archived_at":1766200000000,"recurrence":{"freq":"weekly"}}]}""")
        assertEquals(1, evs.size)
        val e = evs[0]
        assertEquals("archived", e.status); assertTrue(e.archived); assertFalse(e.open)
        assertEquals("十八尖山", e.placeName); assertEquals(2, e.going); assertEquals(3, e.notReplied)
        assertTrue(e.weekly); assertEquals(1766100000000L, e.at)
        assertEquals(1766200000000L, e.archivedAt)
    }
}
