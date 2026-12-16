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

class SavedDinnerFlowTest {
    @get:Rule val compose=createComposeRule()
    private fun tap(tag:String){
        compose.onNodeWithTag(tag).performScrollTo().performClick()
        compose.waitForIdle()
    }
    @Test fun savedDinner(){
        Assume.assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".simulation") && android.os.Build.MODEL.contains("sdk"))
        val members=setOf(1,2,3)
        val event=V2Event(42,7,1,"dinner","Test",1,"Test",1,3,members)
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
        compose.onNodeWithTag("booking").performScrollTo().performTextReplacement("18:45")
        tap("bookingSave")
        compose.onNodeWithTag("menu").performScrollTo().performTextReplacement("A,B")
        tap("menuSave")
        tap("dish1");tap("diet0");tap("paid2")
        compose.onNodeWithTag("photo").performScrollTo().performTextReplacement("sample")
        tap("photoSave")
        val loaded=store.load()
        val d=loaded.data(1,42,false,DinnerModule)
        assertEquals("Test",d.booking?.place)
        assertEquals(setOf(1),d.votes[1])
        assertEquals("不吃辣",d.diet[1])
        assertEquals(setOf(2),d.paid)
        assertEquals("sample",d.photos.single().caption)
        compose.runOnIdle{state=loaded;actor=2}
        compose.onNodeWithTag("paid2").assertDoesNotExist()
        compose.onNodeWithText("sample").assertExists()
    }
}
