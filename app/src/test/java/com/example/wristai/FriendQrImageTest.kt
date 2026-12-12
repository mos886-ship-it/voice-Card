package com.example.wristai

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.*
import org.junit.Test

class FriendQrImageTest {
    private fun qr(text: String, inverted: Boolean = false): IntArray {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 240, 240)
        return IntArray(240 * 240) { i -> if (matrix[i % 240, i / 240] != inverted) -0x1000000 else -1 }
    }
    @Test fun readsNormalAndInvertedQr() {
        assertEquals(listOf("K7MX-29QP"), FriendQrImage.decodePixels(240, 240, qr("K7MX-29QP")))
        assertEquals(listOf("K7MX-29QP"), FriendQrImage.decodePixels(240, 240, qr("K7MX-29QP", true)))
    }
    @Test fun blankImageDoesNotBecomeAValidId() {
        assertTrue(FriendQrImage.decodePixels(240, 240, IntArray(240 * 240) { -1 }).isEmpty())
    }
    @Test fun multipleCodesAreNotSilentlySelected() {
        val left = qr("K7MX-29QP"); val right = qr("ABCD-1234")
        val both = IntArray(500 * 240) { -1 }
        for (y in 0 until 240) for (x in 0 until 240) {
            both[y * 500 + x] = left[y * 240 + x]
            both[y * 500 + x + 260] = right[y * 240 + x]
        }
        assertEquals(setOf("K7MX-29QP", "ABCD-1234"), FriendQrImage.decodePixels(500, 240, both).toSet())
    }
}
