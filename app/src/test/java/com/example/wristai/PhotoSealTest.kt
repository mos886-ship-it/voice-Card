package com.example.wristai

import java.math.BigInteger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** DP1 照片中繼格式：跟 local-ai/dp1.py 的固定核對資料一致（iOS 也用同一組）。 */
class PhotoSealTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    private val recipientD = BigInteger("1d2c3b4a5968778695a4b3c2d1e0f00112233445566778899aabbccddeeff00", 16)
    private val recipientPub = hex("040d826d81ce96617ed12f4640d5598dd21f74b421e5e4915e9fd8ba11ebd3f811a50a364bd6d24593c9a62807875f47c91a057070094069ecf3deb6c2e6e1eff4")
    private val photo = "0123456789abcdef0123456789abcdef"
    private val plain = hex("ffd8ffe000104a46494600ffd9")
    private val blob = hex("4450310004e19e8b9ab2019185423e370d54b76ae6a60f335a5b47f440a796d42537fa9664d0f2666f079e1a4cf7f89e536353f0f477e041e8d0ed4d5c2265d56a301ce7ab000102030405060708090a0b1dc0c6348ece95af35d2bff1006aa2bb08d0a471125eeed3063fa59279")

    @Test fun opensTheReferenceVector() {
        val me = PhotoSeal.pairFrom(recipientD, recipientPub)
        assertArrayEquals(plain, PhotoSeal.openWith(me, photo, blob))
    }

    @Test fun sealMatchesReferenceWithSameEphemeralAndNonce() {
        val ephD = BigInteger("0f1e2d3c4b5a69788796a5b4c3d2e1f0ffeeddccbbaa99887766554433221100", 16)
        val ephPub = blob.copyOfRange(4, 69)
        val sealed = PhotoSeal.sealWith(PhotoSeal.pairFrom(ephD, ephPub), recipientPub, photo, plain, hex("000102030405060708090a0b"))
        assertEquals(hex(blob), hex(sealed))
    }

    @Test fun wrongPhotoIdOrTamperedFails() {
        val me = PhotoSeal.pairFrom(recipientD, recipientPub)
        assertThrows(Exception::class.java) { PhotoSeal.openWith(me, "f".repeat(32), blob) }
        val bad = blob.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertThrows(Exception::class.java) { PhotoSeal.openWith(me, photo, bad) }
    }
}
