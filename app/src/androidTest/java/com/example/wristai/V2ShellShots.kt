package com.example.wristai

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voiceai.talkcore.*
import com.example.wristai.ui.V2Look
import com.example.wristai.ui.V2Shell
import java.io.File
import java.time.LocalDate
import org.junit.*

/** 一般清單頁樣張：活動頁、管理成員、我的、外觀主題、記錄、群組抽籤、切換身分，各主題一張（files/shell-<主題>-<頁>.png）。只在帶 -e shellShots 1 時跑。 */
class V2ShellShots {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val storage="v2-shots-"+java.util.UUID.randomUUID()
    private fun tap(tag:String) {
        val n=compose.onNodeWithTag(tag)
        if(!tag.startsWith("nav")) n.performScrollTo()
        n.performClick(); compose.waitForIdle()
    }

    @Test fun shots() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().containsKey("shellShots"))
        val today=LocalDate.now().toEpochDay()
        var s=V2Workspace(next=2,groups=listOf(V2Group(1,"週末聚餐團",owner=1,members=setOf(1,2,3,4),expires=Long.MAX_VALUE,admins=setOf(2))))
        s=s.launch(1,1,"dinner","老朋友聚餐",today,"老地方熱炒",1,8,setOf(1,2,3,4))
        for(p in 1..4) s=s.attend(p,s.events.single().id,true)
        s=s.postToGroup(1,2,"週六改 8 點集合",System.currentTimeMillis())
        ctx.getSharedPreferences(storage,0).edit().putString("workspace",s.encode()).commit()
        val dir=ctx.filesDir
        V2Look.load(ctx)                                                                           // 讀進已匯入的主題
        val themes=(InstrumentationRegistry.getArguments().getString("themes") ?: "paper,clear,taiwan,ukiyoe,ink").split(",")
        try {
            compose.setContent { Box(Modifier.safeDrawingPadding().fillMaxSize()) { V2Shell(storage) {_,_->} } }
            fun shoot(page:String) {
                for(th in themes) {
                    V2Look.key=th; compose.waitForIdle(); Thread.sleep(400)
                    val b=compose.onRoot().captureToImage().asAndroidBitmap()
                    File(dir,"shell-$th-$page.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
                }
                V2Look.key="paper"; compose.waitForIdle()
            }
            tap("nav3"); compose.onNodeWithTag("搜尋活動、群組、人物或日期").performTextReplacement("老朋友"); tap("查看活動"); shoot("event")
            tap("nav1"); tap("群組首頁"); tap("成員"); tap("管理成員"); shoot("manage")
            tap("nav1"); tap("群組首頁"); tap("群組抽籤")
            compose.waitUntil(5000) { compose.onAllNodesWithTag("groupDrawPage").fetchSemanticsNodes().isNotEmpty() }; shoot("draw")
            tap("nav4"); shoot("me")
            tap("外觀主題"); shoot("theme")
            tap("nav4"); tap("切換模擬身分"); shoot("account")
            tap("nav3"); shoot("records")
        } finally { V2Look.key="paper" }
    }
}
