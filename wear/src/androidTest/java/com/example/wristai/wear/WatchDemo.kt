package com.example.wristai.wear

import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.shared.I18n
import com.example.voiceai.talkcore.V2Watch
import com.example.voiceai.talkcore.WatchDigest
import com.example.voiceai.talkcore.WatchItem
import com.example.voiceai.talkcore.WatchKind
import com.example.voiceai.talkcore.WatchLevel
import com.example.voiceai.talkcore.WatchNext
import java.time.LocalDate
import org.junit.Assume
import org.junit.Test

/**
 * 給人在模擬器上看手錶畫面：把測試用的範例摘要存成「手機推來的」，介面設成中文，之後照常開 App 就看得到。
 * 只在 `-e step demo` 時跑：`am instrument -w -e step demo -e class com.example.wristai.wear.WatchDemo ...`
 */
class WatchDemo {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.now().toEpochDay()
    private val sample = WatchDigest(1, "Dylan", 7, 0, listOf(
        WatchItem("vote:1", WatchKind.VOTE, 3, "晚餐", event = 1, day = today + 1, groupName = "家庭群", yes = 6, place = "阿嬤家"),
        WatchItem("attend:2", WatchKind.ATTEND, 2, "週六登山", event = 2, day = today + 2, level = WatchLevel.BUZZ, groupName = "登山群", yes = 8, place = "登山口停車場"),
        WatchItem("safe:3", WatchKind.SAFETY, 3, "家庭群", level = WatchLevel.BUZZ, groupName = "家庭群"),
        WatchItem("info:x", WatchKind.INFO, 3, "下午陪媽媽回診", "記得帶藥袋與健保卡", level = WatchLevel.BUZZ, groupName = "家庭群")),
        next = WatchNext(2, "週六登山", today + 2, "登山口停車場", "登山群", 12, "hike", listOf("阿哲", "媽媽", "小芬")),
        focus = WatchNext(4, "陪媽媽回診", today, "台大醫院", "家庭群", 4, "care"),
        family = listOf("媽媽"))

    @Test fun demo() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("step") == "demo")
        I18n.init(ctx); I18n.setOverride(ctx, "zh")
        WatchV2.save(ctx, V2Watch.encode(sample))
        Thread.sleep(1_500)                                                              // 設定是非同步寫入：等寫完再結束

    }
}
