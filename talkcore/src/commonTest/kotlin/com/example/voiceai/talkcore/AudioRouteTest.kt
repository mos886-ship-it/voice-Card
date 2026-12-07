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
    private val btSpeaker = AudioDev(AudioKind.BLUETOOTH, "JBL Flip")
    private val watch = AudioDev(AudioKind.WATCH, "Galaxy Watch")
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

    @Test fun bluetoothSpeakerIsForPlaybackNotCalls() {
        val outs = listOf(speaker, earpiece, budsOut, btSpeaker)
        val ins = listOf(phoneMic, budsIn)
        assertEquals(listOf(speaker, earpiece, budsOut), AudioRoute.outputsFor(AudioScene.CALL, outs, ins))
        // 翻譯時可以選藍牙喇叭放給對方聽，收音照樣用收音麥克風
        val pick = AudioRoute.select(AudioScene.TRANSLATE, AudioPick(input = usbMic.key), false, btSpeaker)
        val c = AudioRoute.choose(AudioScene.TRANSLATE, ins + usbMic, outs, pick)
        assertEquals(usbMic, c.input); assertEquals(btSpeaker, c.output)
        // 通話中選過喇叭 → 改用自動（耳機），提示一次
        val call = AudioRoute.choose(AudioScene.CALL, ins, outs, AudioPick(output = btSpeaker.key))
        assertEquals(budsOut, call.output); assertTrue(call.outputMissing)
        // 藍牙麥克風把聲音拉到同名的耳機，不會挑到喇叭
        val bt = AudioRoute.choose(AudioScene.RECORD, ins, listOf(speaker, btSpeaker, budsOut), AudioPick(input = budsIn.key))
        assertEquals(budsOut, bt.output)
    }

    @Test fun watchOnlyBeforeRecordingAndNeverAuto() {
        val ins = listOf(phoneMic, watch)
        val auto = AudioRoute.choose(AudioScene.READ, ins, listOf(speaker), AudioPick())
        assertEquals(phoneMic, auto.input)
        val pick = AudioRoute.select(AudioScene.READ, AudioPick(), true, watch)
        val before = AudioRoute.choose(AudioScene.READ, ins, listOf(speaker), pick)
        assertTrue(before.watch)
        assertEquals("🎤 Galaxy Watch · 🔊 手機喇叭", AudioRoute.summary(before, text))
        // 翻譯、通話不能用手錶 → 用手機，不提示「沒連著」
        val tr = AudioRoute.choose(AudioScene.TRANSLATE, ins, listOf(speaker), pick)
        assertEquals(phoneMic, tr.input); assertFalse(tr.inputMissing)
        assertEquals(listOf(phoneMic), AudioRoute.inputsFor(AudioScene.RECORD, ins))
        // 手錶沒連著 → 要提示
        val gone = AudioRoute.choose(AudioScene.READ, listOf(phoneMic), listOf(speaker), pick)
        assertTrue(gone.inputMissing)
        assertEquals("手錶", AudioRoute.label(AudioDev(AudioKind.WATCH, ""), true, text))
    }
}
