package com.example.wristai

import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.Row
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.shared.I18n
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.V2Car
import com.example.wristai.car.CarShare
import com.example.wristai.car.gpsTemplate
import com.example.wristai.car.CarV2State
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 車機 GPS 共享（系統地圖範本）：沒有對話在即時共享時用範例——集合點＋三個人、地圖標記、停止共享後你的標記拿掉。 */
@RunWith(AndroidJUnit4::class)
class CarGpsScreenTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var lang: String? = null
    private val i18n get() = context.getSharedPreferences("i18n", 0)

    @Before fun zh() { lang = i18n.getString("lang", null); I18n.setOverride(context, "zh"); CarV2State.gps = V2Car.Gps() }
    @After fun restore() {
        CarV2State.gps = V2Car.Gps()
        i18n.edit().apply { if (lang == null) remove("lang") else putString("lang", lang) }.commit(); I18n.init(context)
    }

    @Test fun sampleShareOnSystemMap() {
        val said = mutableListOf<String>()
        fun build() = gpsTemplate(CarShare.current(), { _, _, _ -> }, { CarShare.current().toggle() }, { said += it }, {})
        var t = build()
        assertEquals("{0} · 位置共享中".tr.replace("{0}", "登山群".tr), t.title.toString())
        val rows = t.itemList!!.items.map { it as Row }
        assertEquals("🏁 " + "集合點：{0}".tr.replace("{0}", "登山口停車場".tr), rows[0].title.toString())
        assertEquals(listOf("你 · Dylan", "阿哲".tr, "媽媽".tr), rows.subList(1, 4).map { it.title.toString() })
        assertTrue(rows[2].texts[0].toString().contains("約 {0} 分到".tr.replace("{0}", "6")))
        assertEquals(4, rows.size)                                                                  // 每列都有地點與系統距離
        assertEquals(4, rows.count { it.metadata?.place != null })                                  // 集合點＋三個人在地圖上
        assertEquals("■ 停止共享".tr, t.actionStrip!!.actions[0].title.toString())
        CarShare.current().toggle()
        t = build()
        val after = t.itemList!!.items.map { it as Row }
        assertEquals(3, after.count { it.metadata?.place != null })                                  // 你停了：地圖上沒有你
        assertEquals("▶ 開始共享".tr, t.actionStrip!!.actions[0].title.toString())
        assertTrue(CarShare.current().who().startsWith("阿哲".tr))                                 // 唸誰快到了：先到的先唸
    }
}
