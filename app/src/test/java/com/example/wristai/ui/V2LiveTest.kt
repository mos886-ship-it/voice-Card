package com.example.wristai.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** 正式版（V2 內測）首頁「今天最重要」卡的優先序：新訊息＞今天的錄音＞空狀態提示。 */
class V2LiveTest {
    @Test fun messagesWinsOverRecording() = assertEquals(LiveTopCard.Messages, liveTopCardKind(true, true))
    @Test fun recordingWhenNoUnread() = assertEquals(LiveTopCard.Recording, liveTopCardKind(false, true))
    @Test fun quietWhenNeither() = assertEquals(LiveTopCard.Quiet, liveTopCardKind(false, false))
}