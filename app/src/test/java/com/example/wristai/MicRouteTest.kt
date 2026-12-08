package com.example.wristai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 报告「基本資料」的麦克风文字。 */
class MicRouteTest {
    @Test fun labels() {
        assertNull(MicRoute.label(null))
        assertEquals("手機", MicRoute.label("phone"))
        assertTrue(MicRoute.label("phone:fallback")!!.contains("選的麥克風沒有連著"))
        assertEquals("車上／藍牙：My Car（8 kHz 電話音質）", MicRoute.label("car:My Car:8000"))
        assertEquals("車上／藍牙：My Car（16 kHz）", MicRoute.label("car:My Car:16000"))
        assertEquals("車上／藍牙：藍牙", MicRoute.label("car::0"))
        assertEquals("USB：DJI Mic", MicRoute.label("usb:DJI Mic"))
        // 錄到一半換麥克風：接在後面
        assertEquals("USB：DJI Mic；1:35 換成 手機", MicRoute.label("usb:DJI Mic;95=phone"))
    }
}
