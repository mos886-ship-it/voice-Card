package com.example.wristai

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.example.wristai.ui.FriendQrThumbnail
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.io.File
import org.junit.*

/** 我的 QR 碼：中間換成新的 D 之後還掃得出來；樣張 files/qr-d.png。App 圖示改成新的 D。 */
class BrandQrTest {
    @get:Rule val rule=createComposeRule()
    private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun qrWithNewDStillScans() {
        val uid="dylan-test-1234abcd"
        rule.setContent { FriendQrThumbnail(uid,Modifier.size(232.dp).testTag("qr")) }
        val b=rule.onNodeWithTag("qr").captureToImage().asAndroidBitmap()
        File(ctx.filesDir,"qr-d.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
        val px=IntArray(b.width*b.height); b.getPixels(px,0,b.width,0,0,b.width,b.height)
        val text=QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(b.width,b.height,px)))).text
        Assert.assertEquals(uid,text)
    }

    @Test fun appIconIsNewD() {
        val icon=ctx.packageManager.getApplicationInfo(ctx.packageName,0).icon
        Assert.assertEquals("ic_launcher",ctx.resources.getResourceEntryName(icon))
        val parser=ctx.resources.getXml(icon)
        var fg:String?=null
        while(parser.next()!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if(parser.eventType==org.xmlpull.v1.XmlPullParser.START_TAG && parser.name=="foreground")
                fg=ctx.resources.getResourceEntryName(parser.getAttributeResourceValue("http://schemas.android.com/apk/res/android","drawable",0))
        }
        Assert.assertEquals("ic_launcher_d_fg",fg)
    }
}
