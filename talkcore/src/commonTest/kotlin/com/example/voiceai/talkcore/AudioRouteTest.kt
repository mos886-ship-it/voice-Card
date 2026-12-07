package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AudioRouteTest {
    private val phoneMic = AudioDev(AudioKind.PHONE, "")
    private val speaker = AudioDev(AudioKind.PHONE, "")
    private val earpiece = AudioDev(AudioKind.EARPIECE, "")
    private val usbMic = AudioDev(AudioKind.USB, "DJI Mic")
    private val budsIn = AudioDev(AudioKind.BLUETOOTH, "AirPods")
    private val budsOut = AudioDev(AudioKind.BLUETOOTH, "AirPods")
    private val wired = AudioDev(AudioKind.WIRED, "")
    private val text = TalkText { key, args -> args.foldIndexed(key) { i, s, a -> s.replace("{$i}", a) } }

    @Test fun autoPrefersExternalMicButNotBluetoothAndFollowsHeadphones() {
        val c = AudioRoute.choose(AudioScene.RECORD, listOf(phoneMic, budsIn, usbMic), listOf(speaker, budsOut), AudioPick())
        assertEquals(usbMic, c.input)
        assertEquals(budsOut, c.output)
        assertFalse(c.btCall)
        val noUsb = AudioRoute.choose(AudioScene.RECORD, listOf(phoneMic, budsIn), listOf(speaker), AudioPick())
        assertEquals(phoneMic, noUsb.input)
        assertEquals(speaker, noUsb.output)
    }

    @Test fun externalMicWithBluetoothReadAloudStaysSplit() {
        val pick = AudioRoute.select(AudioScene.TRANSLATE, AudioPick(), true, usbMic)
        val c = AudioRoute.choose(AudioScene.TRANSLATE, listOf(phoneMic, usbMic, budsIn), listOf(speaker, budsOut), pick)
        assertEquals(usbMic, c.input)
        assertEquals(budsOut, c.output)
        assertFalse(c.btCall)
    }

    @Test fun bluetoothMicPullsOutputToSameHeadset() {
        val pick = AudioRoute.select(AudioScene.RECORD, AudioPick(output = speaker.key), true, budsIn)
        assertEquals(AudioPick(input = budsIn.key), pick)
        val c = AudioRoute.choose(AudioScene.RECORD, listOf(phoneMic, budsIn), listOf(speaker, budsOut), pick)
        assertEquals(budsOut, c.output)
        assertTrue(c.btCall)
        // 之後點手機喇叭：藍牙麥克風改回自動
        val back = AudioRoute.select(AudioScene.RECORD, pick, false, speaker)
        assertEquals(AudioPick(output = speaker.key), back)
    }

    @Test fun callKeepsBluetoothOnBothSidesAndOffersEarpiece() {
        val c = AudioRoute.choose(AudioScene.CALL, listOf(phoneMic, usbMic, budsIn), listOf(speaker, earpiece, budsOut), AudioPick())
        assertEquals(budsOut, c.output)
        assertEquals(budsIn, c.input)
        assertEquals(listOf(speaker, budsOut), AudioRoute.outputsFor(AudioScene.RECORD, listOf(speaker, earpiece, budsOut)))
        val ear = AudioRoute.select(AudioScene.CALL, AudioPick(), false, earpiece)
        val c2 = AudioRoute.choose(AudioScene.CALL, listOf(phoneMic), listOf(speaker, earpiece), ear)
        assertEquals(earpiece, c2.output)
        // 聽筒在錄音不能用 → 改用自動，提示一次
        val c3 = AudioRoute.choose(AudioScene.RECORD, listOf(phoneMic), listOf(speaker, earpiece), ear)
        assertEquals(speaker, c3.output)
        assertTrue(c3.outputMissing)
    }

    @Test fun missingPickFallsBackWithNoteAndOldCarSettingMatchesAnyBluetooth() {
        val c = AudioRoute.choose(AudioScene.RECORD, listOf(phoneMic), listOf(speaker), AudioPick(input = usbMic.key))
        assertEquals(phoneMic, c.input)
        assertEquals("選的麥克風沒有連著，改用手機麥克風", AudioRoute.fallbackNote(c, text))
        val car = AudioRoute.choose(AudioScene.RECORD, listOf(phoneMic, budsIn), listOf(speaker, budsOut), AudioPick(input = AudioRoute.ANY_BLUETOOTH))
        assertEquals(budsIn, car.input)
        assertEquals("🎤 AirPods · 🔊 AirPods", AudioRoute.summary(car, text))
    }

    @Test fun newDeviceSwitchesOrAsks() {
        val ins = listOf(phoneMic); val outs = listOf(speaker)
        val before = AudioRoute.choose(AudioScene.RECORD, ins, outs, AudioPick())
        val withUsb = AudioRoute.choose(AudioScene.RECORD, ins + usbMic, outs, AudioPick())
        assertEquals(AudioReaction.SWITCHED, AudioRoute.reactToNew(AudioScene.RECORD, usbMic, true, before, withUsb))
        val withBuds = AudioRoute.choose(AudioScene.RECORD, ins + budsIn, outs + budsOut, AudioPick())
        assertEquals(AudioReaction.ASK, AudioRoute.reactToNew(AudioScene.RECORD, budsIn, true, before, withBuds))
        assertEquals(AudioReaction.SWITCHED, AudioRoute.reactToNew(AudioScene.RECORD, budsOut, false, before, withBuds))
        val callBuds = AudioRoute.choose(AudioScene.CALL, ins + budsIn, outs + budsOut, AudioPick())
        assertEquals(AudioReaction.SWITCHED, AudioRoute.reactToNew(AudioScene.CALL, budsIn, true, before, callBuds))
        assertEquals("有線麥克風", AudioRoute.label(wired, true, text))
    }
}
