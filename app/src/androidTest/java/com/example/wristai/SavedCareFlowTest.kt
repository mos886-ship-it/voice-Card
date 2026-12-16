package com.example.wristai

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.voiceai.talkcore.*
import com.example.wristai.ui.*
import org.junit.*
import org.junit.Assert.*

class SavedCareFlowTest {
    @get:Rule val compose=createComposeRule()
    private fun tap(tag:String){
        compose.onNodeWithTag(tag).performScrollTo().performClick()
        compose.waitForIdle()
    }
    @Test fun savedCare(){
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        val members=setOf(1,2,3)
        val event=V2Event(42,7,1,"care","Test",1,"Test",1,3,members)
        var raw=V2Workspace(next=43,groups=listOf(V2Group(7,"test",1,members,expires=Long.MAX_VALUE)),events=listOf(event)).encode()
        val store=V2Store({raw},{raw=it;true})
        var state by mutableStateOf(store.load())
        var actor by mutableIntStateOf(1)
        val save:V2Save={state=store.save(state,state.it());true}
        compose.setContent {
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())){
                V2EventPage("detail",state,actor,state.events.single(),10,1,save,{},{})
            }
        }
        fun fill(tag:String,value:String){
            compose.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)
        }
        compose.runOnIdle{save{act(1,42,false,CareAction.Escort(2,true),1)}}
        fill("queue0","28");fill("queue1","19");tap("🔄 更新叫號")
        fill("med","sample");tap("medSave")
        fill("duty2","test");tap("duty2Save")
        fill("order","private");tap("orderSave")
        compose.runOnIdle{state=store.load();actor=3}
        compose.onNodeWithText("private").assertDoesNotExist()
        compose.onNodeWithTag("confirm0").assertDoesNotExist()
        val pending=store.load().data(3,42,false,CareModule)
        assertEquals(9,pending.ahead)
        assertEquals("sample",pending.meds.single().name)
        assertEquals("test",pending.duties[2])
        assertTrue(pending.ordersFor(3,1).isEmpty())
        compose.runOnIdle{actor=2}
        tap("confirm0")
        compose.runOnIdle{state=store.load();actor=3}
        compose.onNodeWithText("private").assertExists()
        assertEquals(2,store.load().data(3,42,false,CareModule).ordersFor(3,1).single().confirmedBy)
    }
}
