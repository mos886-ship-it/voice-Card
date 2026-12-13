package com.example.wristai

import com.example.voiceai.talkcore.ActivityModules
import com.example.wristai.ui.activitySamples
import org.junit.Assert.assertEquals
import org.junit.Test

/** 發起頁的模組清單（app）要跟 talkcore 登記表的勾選項代號一一對應，否則存檔升級會把勾選對錯。 */
class V2TemplatesTest {
    @Test fun templatesMatchRegistryOptions() {
        assertEquals(ActivityModules.activities.size,activitySamples.size)
        activitySamples.forEachIndexed { i,sample ->
            val info=ActivityModules.forSample(i)
            assertEquals(sample.title,info.options.size,sample.modules.size)
            val hasDraw="draw" in info.options
            assertEquals(sample.title,hasDraw,sample.modules.last()=="爬梯子・骰子")
            assertEquals(sample.title,if(hasDraw) 1 else 0,sample.modules.count { it=="爬梯子・骰子" })
            val drawOn=info.features.any { it.module=="draw" && it.defaultOn }
            assertEquals(sample.title,drawOn,sample.modules.lastIndex in sample.defaults && hasDraw)
        }
    }
}
