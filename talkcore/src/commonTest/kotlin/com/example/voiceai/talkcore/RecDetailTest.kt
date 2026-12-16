package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecDetailTest {
    private val report = """
        ## 摘要
        討論新版界面範圍。決定日常畫面全降反差。
        ## 說話者
        | 說話者 | 名字 | 角色 | 主要觀點 |
        |---|---|---|---|
        | 說話者A | 主持人 | 主持人 | 確認範圍 |
        ## 重點
        - **新版界面**先上日常畫面
        - 扇形選單四項補齊新版頁
        ## 結論 / 決定
        - 日常畫面全降反差
        ## 待辦事項
        | 事項 | 負責人 | 期限 |
        |---|---|---|
        | 補齊八個新版頁面 | 說話者B | 週三 |
        | 交接包更新 | 未指定 | 未指定 |
        ## 待確認 / 後續問題
        無
    """.trimIndent()
    private val transcript = "[00:12] 說話者A：今天先確認範圍。\n[03:48] 說話者B：卡片和背景只差半階。\n\n[1:02:03] 說話者A：好。"

    @Test fun parsesSections() {
        val c = RecDetail.parse(report, transcript)
        assertEquals(listOf("新版界面先上日常畫面", "扇形選單四項補齊新版頁"), c.summary)
        assertEquals(listOf(RecDetail.Todo(true, "日常畫面全降反差", null), RecDetail.Todo(false, "補齊八個新版頁面", "說話者B · 週三"),
            RecDetail.Todo(false, "交接包更新", null)), c.todos)
        assertEquals(3, c.transcript.size)
        assertEquals(2, c.speakers)
        assertEquals(3723, c.transcript[2].seconds)
        assertEquals("說話者B", c.transcript[1].speaker)
    }

    @Test fun summaryFallsBackToSentencesAndMissingIsEmpty() {
        val c = RecDetail.parse("## 摘要\n討論範圍。決定降反差。\n## 待辦事項\n無", null)
        assertEquals(listOf("討論範圍。", "決定降反差。"), c.summary)
        assertTrue(c.todos.isEmpty())
        assertTrue(RecDetail.parse(null, null).let { it.summary.isEmpty() && it.todos.isEmpty() && it.transcript.isEmpty() })
    }

    @Test fun clockActiveLineAndBars() {
        assertEquals("42:00", RecDetail.clock(2520))
        assertEquals("1:02:03", RecDetail.clock(3723))
        val lines = RecDetail.lines(transcript)
        assertEquals(-1, RecDetail.activeLine(lines, 5))
        assertEquals(1, RecDetail.activeLine(lines, 300))
        assertEquals(listOf(.5f, 1f), RecDetail.bars(listOf(.1f, .2f, .3f, .4f), 2))
        assertTrue(RecDetail.bars(emptyList(), 36).isEmpty())
    }
}
