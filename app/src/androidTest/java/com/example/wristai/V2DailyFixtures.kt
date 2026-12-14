package com.example.wristai

import android.content.Context
import androidx.compose.runtime.Composable
import java.io.File

/** 補齊 8 頁的測試資料：內容照原稿範例（只在模擬版、測完刪掉），讓原生頁跟原稿並排時比的是版面，不是資料。 */
object V2DailyFixtures {
    const val REC = "v2test-recdetail"

    fun prepare(c: Context, screen: String): String = when (screen) {
        "recdetail" -> {
            val yesterday = java.time.LocalDate.now().minusDays(1).atTime(16, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            MeetingStore.save(c, Meeting(REC, MeetingStatus.DONE, yesterday, 2520.0, null, "會議錄音報告 · 專案週會", null, lang = "zh-TW"))
            MeetingStore.reportFile(c, REC).writeText("""
                ## 摘要
                確認新版界面範圍。
                ## 重點
                - 新版界面先上日常畫面，深度頁維持辨識對比。
                - 扇形選單四項與飲食、翻譯、錄音明細補齊新版頁。
                - 下週三前給 Claude 交接包，含硬規則與截圖比對。
                ## 結論 / 決定
                - 日常畫面全降反差
                ## 待辦事項
                | 事項 | 負責人 | 期限 |
                |---|---|---|
                | 補齊八個新版頁面 | 工程 | 本週 |
                | 交接包更新 | 設計 | 週三 |
            """.trimIndent())
            MeetingStore.transcriptFile(c, REC).writeText(
                "[00:12] 主持人：今天先確認新版界面的範圍，日常畫面全降，深度頁不動。\n" +
                "[03:48] 設計：卡片和背景只差半階，眼睛比較不累，佈告欄也一起降。\n" +
                "[11:20] 工程：扇形選單四項還是開舊版，這週補齊新版頁。\n" +
                "[26:05] 主持人：好，決議就這樣，下週三前交接。")
            wav(MeetingStore.audioFile(c, REC), 12)
            REC
        }
        "record" -> {
            c.getSharedPreferences("v2-record", 0).edit().clear().commit()
            val day = java.time.LocalDate.now()
            fun at(d: java.time.LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val monday = day.minusDays(5)
            prepare(c, "recdetail")
            MeetingStore.reportFile(c, REC).appendText("\n| 截圖比對 | 工程 | 週四 |\n| 新版預覽上線 | 設計 | 週五 |\n")
            MeetingStore.save(c, Meeting("$REC-2", MeetingStatus.DONE, at(day.minusDays(1), 15, 30), 1200.0, null, "回診錄音報告", null, lang = "zh-TW"))
            MeetingStore.reportFile(c, "$REC-2").writeText("## 重點\n- 血壓穩定\n## 待辦事項\n無\n")
            MeetingStore.save(c, Meeting("$REC-3", MeetingStatus.DONE, at(monday, 10, 0), 900.0, null, "訪談錄音 · 阿嬤的牛肉麵故事", null, lang = "nan"))
            MeetingStore.reportFile(c, "$REC-3").writeText("## 摘要\n阿嬤講牛肉麵的故事。\n")
            REC
        }
        "foodanalysis", "photo" -> prepare(c, "foodlog")
        "say" -> prepare(c, "recdetail").also { c.getSharedPreferences("v2-say", 0).edit().putString("last", it).commit() }
        "translate", "translatesettings" -> { c.getSharedPreferences("v2-translate", android.content.Context.MODE_PRIVATE).edit().clear().commit(); prepare(c, "foodlog") }
        "foodlog" -> {
            val day = java.time.LocalDate.now()
            fun at(d: java.time.LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            listOf(
                Triple(0, "07:30", Triple("早餐", "蛋餅＋無糖豆漿", intArrayOf(420, 18, 0))), Triple(0, "12:20", Triple("午餐", "雞腿便當", intArrayOf(780, 40, 1))),
                Triple(1, "08:05", Triple("早餐", "燕麥粥＋水煮蛋", intArrayOf(380, 16, 0))), Triple(1, "12:40", Triple("午餐", "阿嬤的牛肉麵", intArrayOf(860, 38, 1))),
                Triple(1, "18:50", Triple("晚餐", "家常三菜一湯", intArrayOf(640, 28, 1))),
                Triple(2, "07:45", Triple("早餐", "全麥三明治＋拿鐵", intArrayOf(450, 17, 1))), Triple(2, "12:15", Triple("午餐", "鮭魚便當", intArrayOf(720, 36, 1))),
                Triple(2, "19:10", Triple("晚餐", "雞胸沙拉＋地瓜", intArrayOf(580, 23, 0))),
            ).forEachIndexed { i, (ago, time, meal) ->
                val (slot, title, n) = meal
                val id = FoodLog.ID_PREFIX + "v2test$i"
                MeetingStore.save(c, Meeting(id, MeetingStatus.DONE, at(day.minusDays(ago.toLong()), time.take(2).toInt(), time.takeLast(2).toInt()), 30.0, null, title, null,
                    nutrition = Nutrition(slot, n[0], n[1], 0, 0)))
                if (n[2] == 1) java.io.File(MeetingStore.dir(c, id), "photo_1.jpg").apply { parentFile?.mkdirs(); writeBytes(byteArrayOf(1)) }
            }
            FoodLog.ID_PREFIX + "v2test"
        }
        else -> ""
    }

    @Composable fun Page(screen: String, id: String) {
        when (screen) {
            "recdetail" -> com.example.wristai.ui.RecDetailPage(id) {}
            "record" -> com.example.wristai.ui.RecordPage({}) {}
            "foodlog" -> com.example.wristai.ui.FoodLogPage({}) {}
            "foodanalysis" -> com.example.wristai.ui.FoodAnalysisPage({}) {}
            "photo" -> com.example.wristai.ui.PhotoPage({}) {}
            "translate" -> com.example.wristai.ui.TranslatePage({}) {}
            "say" -> com.example.wristai.ui.SayPage({}) {}
            "translatesettings" -> com.example.wristai.ui.TranslateSettingsPage({}) {}
        }
    }

    fun clear(c: Context, id: String) {
        if (id.startsWith(FoodLog.ID_PREFIX)) (0..7).forEach { MeetingStore.delete(c, id + it) }
        else if (id.isNotEmpty()) listOf(id, "$id-2", "$id-3").forEach { MeetingStore.delete(c, it) }
    }

    /** 8 kHz 單聲道的測試錄音（音量起伏，波形才有高低）。 */
    private fun wav(f: File, sec: Int) {
        val rate = 8000; val n = rate * sec
        val pcm = java.nio.ByteBuffer.allocate(n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) {
            val env = 0.25 + 0.75 * Math.abs(Math.sin(i / rate.toDouble() * 2.3) * Math.cos(i / rate.toDouble() * 0.7))
            pcm.putShort((Math.sin(i * 2 * Math.PI * 220 / rate) * 9000 * env).toInt().toShort())
        }
        val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2)
        f.parentFile?.mkdirs(); f.writeBytes(h.array() + pcm.array())
    }
}
