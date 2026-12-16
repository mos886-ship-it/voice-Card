package com.example.wristai

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.voiceai.talkcore.*
import com.example.voiceai.talkcore.familySampleReportTime
import com.example.wristai.ui.FamilyPage
import org.junit.*

class V2FamilySimulationTest {
    @get:Rule val compose=createComposeRule()

    private fun tap(tag:String){
        val node=compose.onNodeWithTag(tag)
        if(!tag.startsWith("familySwitch"))node.performScrollTo()
        node.performClick()
        compose.waitForIdle()
    }

    @Test fun membersAndSelfCheckIn(){
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        var state by mutableStateOf(V2Workspace())
        compose.setContent {
            Box(Modifier.safeDrawingPadding()){
                FamilyPage(state,1,{state=V2Workspace.decode(state.it().encode());true}){}
            }
        }
        compose.onNodeWithTag("🕊 我平安回報").assertDoesNotExist()
        tap("familyMember3")
        compose.onNodeWithText("妹妹交報告截止").assertExists()
        tap("familyMember4")
        compose.onNodeWithText("小芬羽球團").assertExists()
        tap("familySwitch5")
        compose.onNodeWithText("6/7 天").assertExists()
        tap("🕊 我平安回報")
        compose.onNodeWithText("✓ 全家平安").assertExists()
        tap("familySwitch0");tap("familySwitch5")
        compose.onNodeWithText("✓ 剛剛已平安回報").assertExists()
        Assert.assertNotNull(state.familySampleReportTime(1))
        Assert.assertNull(state.familySampleReportTime(2))
        Assert.assertTrue(state.events.isEmpty() && state.groups.isEmpty())
    }
}
