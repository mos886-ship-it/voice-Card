package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class V2CarTest {
    @Test fun homeHasTheSevenThingsInOrder() {
        assertEquals(listOf("voice", "suggest", "attend", "safety", "call", "gps", "chat"), V2Car.home.map { it.id })
        assertTrue(V2Car.home.take(5).all { it.say != null && it.to == null })
        assertEquals(listOf("gps", "chat"), V2Car.home.drop(5).map { it.to })
    }

    @Test fun gpsStopAndStartSharing() {
        val on = V2Car.Gps(me = "Kai")
        assertEquals("12", on.meEta)
        val off = on.toggle()
        assertEquals(false, off.sharing)
        assertNull(off.meEta)
        assertEquals("已停止共享", off.tag.key)
        assertEquals(listOf("Kai"), off.status.args)                                     // 群組看到「Kai 已停止共享」
        assertTrue(off.voice().status.key.contains("先按「開始共享」"))                       // 停了就不附位置
        assertEquals("—", off.navigate().status.args[1])
        assertTrue(off.toggle().sharing)
        assertEquals(listOf("6", "12 分", "18", V2Car.MEET_PLACE, V2Car.MEET_TIME), on.who().status.args)
    }

    @Test fun chatVoiceReplyConfirmsBeforeSending() {
        val s = V2Car.Chat()
        assertEquals("mom", s.conv.key)
        val heard = s.listen()
        assertEquals("好，我 3 點去接你，不要自己搭車。", heard.draftText)
        assertTrue(heard.sent.isEmpty())                                                     // 唸回確認，還沒送
        val again = heard.redo()
        assertEquals("收到，我提早出門，3 點到家樓下接你。", again.draftText)
        val sent = again.confirm()
        assertNull(sent.draft)
        assertEquals(listOf("收到，我提早出門，3 點到家樓下接你。"), sent.sent["mom"])
        assertEquals("你" to "收到，我提早出門，3 點到家樓下接你。", sent.thread.last())
        assertTrue(heard.cancel().sent.isEmpty())
    }

    @Test fun chatQuickReplyModesAndCall() {
        val s = V2Car.Chat().pick("azhe").quickReply("快到了")
        assertEquals(listOf("快到了"), s.sent["azhe"])
        assertTrue(s.status.key.contains("停車後展開"))                                       // 行駛中
        val parked = s.mode(true)
        assertEquals("已停車 · 完整對話", parked.modeTag.key)
        assertTrue(parked.quickReply("好").status.key.contains("下方完整對話已更新"))
        assertEquals("📹 視訊已接聽 · 行駛中只通話", V2Car.Chat().answer(video = true).callTitle.key)
        assertEquals("📹 與媽媽視訊中", parked.answer(video = true).callTitle.key)
        assertEquals(V2Car.Call.ENDED, V2Car.Chat().answer(false).hangUp().call)
        assertEquals(V2Car.Call.LATER, V2Car.Chat().later().call)
    }

    /** 車機系統地圖：座標算出來的距離、粗估分鐘跟畫面上寫的一樣；導航交給導航 App 的 geo 網址。 */
    @Test fun coordinatesGiveTheSameDistanceAndEta() {
        V2Car.members("Dylan").forEach { m -> assertEquals(m.km to m.eta, V2Car.toMeet(m), m.id) }
        assertEquals("geo:0,0?q=25.17,121.56(登山口停車場)", V2Car.navUri())
        assertTrue(V2Car.Gps().handOff().status.args.contains("12"))
    }
}
