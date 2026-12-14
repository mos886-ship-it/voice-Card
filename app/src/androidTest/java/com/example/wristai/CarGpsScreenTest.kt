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
import com.example.wristai.car.TrackShare
import com.example.wristai.car.carMark
import com.example.voiceai.talkcore.HikeSimulation
import com.example.voiceai.talkcore.RideSimulation
import com.example.wristai.ui.hikeNames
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
        CarV2State.gps = V2Car.Gps(); TrackShare.clear("hike"); TrackShare.clear("ride")
        i18n.edit().apply { if (lang == null) remove("lang") else putString("lang", lang) }.commit(); I18n.init(context)
    }

    @Test fun sampleShareOnSystemMap() {
        val said = mutableListOf<String>()
        fun build() = gpsTemplate(CarShare.current(), { _, _, _ -> }, { CarShare.current().toggle() }, { said += it }, {})
        var t = build()
        assertEquals("{0} · 位置共享中".tr.replace("{0}", "登山群".tr), t.title.toString())
        val rows = t.itemList!!.items.map { it as Row }
        assertEquals("集合點：{0}".tr.replace("{0}", "登山口停車場".tr), rows[0].title.toString())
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

    /** 群組登山進行中：車機優先顯示登山（目的地主峰、八個人、你那列叫「你」）；停止共享只拿掉你；活動結束回到範例。 */
    @Test fun hikeInProgressShowsOnCar() {
        val d = HikeSimulation(60)
        TrackShare.publish("hike", "群組登山", HikeSimulation.summit, d.shareMembers(hikeNames))
        fun build() = gpsTemplate(CarShare.current(), { _, _, _ -> }, {}, {}, {})
        var t = build()
        assertEquals("{0} · 位置共享中".tr.replace("{0}", "群組登山".tr), t.title.toString())
        val rows = t.itemList!!.items.map { it as Row }
        assertEquals("目的地：{0}".tr.replace("{0}", "七星山主峰".tr), rows[0].title.toString())
        assertEquals("你".tr, rows[1].title.toString())
        assertTrue(CarShare.current().arrival && CarShare.current().real)
        assertTrue(CarShare.current().who().startsWith("阿哲".tr))
        assertEquals(6, rows.count { it.metadata?.place != null })                                  // 主峰＋前五列的人（清單上限 6 列）
        CarShare.current().toggle()
        t = build()
        assertEquals("{0} · 已停止共享".tr.replace("{0}", "群組登山".tr), t.title.toString())
        assertEquals(5, t.itemList!!.items.count { (it as Row).metadata?.place != null })            // 你的標記拿掉
        TrackShare.clear("hike")
        assertEquals("{0} · 位置共享中".tr.replace("{0}", "登山群".tr), build().title.toString())   // 活動結束：回到範例
    }

    /** 群組騎乘第 160 秒：志明休息中，雖然最慢也一定在車機清單上，寫「休息中 · 出發後約 N 分到」；標記用名字最後一個字。 */
    @Test fun restingRiderStaysOnCarList() {
        val names = listOf("建宏", "阿凱", "你 · Dylan", "小雯", "志明", "美玲")
        TrackShare.publish("ride", "群組騎乘", RideSimulation.finish, RideSimulation(160).shareMembers(names))
        val rows = gpsTemplate(CarShare.current(), { _, _, _ -> }, {}, {}, {}).itemList!!.items.map { it as Row }
        assertEquals(6, rows.size)
        val zm = rows.first { it.title.toString() == "志明".tr }
        assertTrue(zm.texts[0].toString().contains("休息中".tr))
        assertTrue(zm.texts[0].toString().contains("出發後約 {0} 分到".tr.substringBefore("{0}")))
        assertEquals("雯", CarShare.current().rows.first { it.member.name == "小雯" }.member.carMark())     // 中文：名字最後一個字
        I18n.setOverride(context, "en")
        assertEquals("X", CarShare.current().rows.first { it.member.name == "小雯" }.member.carMark())     // 英文：Xiaowen 的 X
        I18n.setOverride(context, "zh")
    }
}
