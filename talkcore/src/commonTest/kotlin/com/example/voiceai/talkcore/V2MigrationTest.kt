package com.example.voiceai.talkcore

import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * 存檔 schema 1 → 2。V1 是 C5 前的類別（schema 1）實際寫出的存檔，固定成字串（C5 起類別只寫 schema 2）：
 * 七種活動各一場（含資料；第 8 場高爾夫混到聚餐的費用欄位）、個人資料（含找不到活動的 2:99）、發起草稿（含超出範圍的索引 42）。
 */
class V2MigrationTest {
    private val V1 = """{"groups":[{"id":1,"name":"G","owner":1,"members":[1,2],"expires":9}],"events":[{"id":1,"group":1,"host":1,"kind":"DINNER","title":"T1","day":0,"place":"P","minimum":1,"limit":10,"audience":[1,2],"queue":[1,2],"detail":{"notes":["花生過敏"],"expense":900,"menu":{"2":"素"}}},{"id":2,"group":1,"host":1,"kind":"HIKE","title":"T2","day":0,"place":"P","minimum":1,"limit":10,"audience":[1,2],"queue":[1,2],"detail":{"track":[{"at":1,"altitude":100,"remaining":50,"accuracy":8,"speed":4,"metres":40,"steps":55},{"at":5001,"altitude":120,"remaining":20,"accuracy":8,"speed":4,"metres":80,"steps":110}]}},{"id":3,"group":1,"host":1,"kind":"RIDE","title":"T3","day":0,"place":"P","minimum":1,"limit":10,"audience":[1,2],"queue":[1,2]},{"id":4,"group":1,"host":1,"kind":"BADMINTON","title":"T4","day":0,"place":"P","minimum":1,"limit":10,"audience":[1,2],"queue":[1,2],"detail":{"left":1,"right":1,"serveLeft":false,"doubles":true}},{"id":5,"group":1,"host":1,"kind":"GOLF","title":"T5","day":0,"place":"P","minimum":1,"limit":10,"audience":[1,2],"queue":[1,2],"detail":{"holes":{"0":[4,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0],"3":[0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,6]}}},{"id":6,"group":1,"host":1,"kind":"FAMILY","title":"T6","day":0,"place":"P","minimum":1,"limit":10,"audience":[1,2],"queue":[1,2],"detail":{"reports":{"2":77}}},{"id":7,"group":1,"host":1,"kind":"CARE","title":"T7","day":0,"place":"P","minimum":1,"limit":10,"audience":[1,2],"queue":[1,2],"detail":{"notes":["藥單"],"companions":[2]}},{"id":8,"group":1,"host":1,"kind":"GOLF","title":"T8","day":0,"place":"P","minimum":1,"limit":10,"audience":[1,2],"queue":[1,2],"detail":{"holes":{"1":[5,5,5,5,5,5,5,5,5,5,5,5,5,5,5,5,5,5]},"expense":1200}}],"personal":{"2:5":{"holes":{"0":[0,3,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0]}},"1:6":{"reports":{"1":5}},"2:99":{"expense":1}},"launchDrafts":{"1":{"sample":3,"modules":[0,3,7],"time":1,"scope":0},"2":{"sample":5,"modules":[6],"time":0,"scope":1},"3":{"sample":0,"modules":[1,42],"time":0,"scope":0}}}"""
    private val SMALL = """{"groups":[{"id":1,"name":"G","owner":1,"members":[1,2],"expires":9}],"events":[{"id":1,"group":1,"host":1,"kind":"DINNER","title":"T1","day":0,"place":"P","minimum":1,"limit":10,"audience":[1,2],"queue":[1,2]}]}"""
    private val track = listOf(V2Sample(1,100,50,8,4,40,55),V2Sample(5001,120,20,8,4,80,110))
    private fun obj(raw: String) = Json.parseToJsonElement(raw).jsonObject

    @Test fun upgradeThenDowngradeRestoresExactly() {
        val up = V2Migration.upgrade(V1)
        assertEquals(2,V2Migration.schema(up))
        assertEquals(1,V2Migration.schema(V1))
        assertEquals(obj(V1),obj(V2Migration.downgrade(up)))
        assertEquals(up,V2Migration.upgrade(up))                       // 已是 2 不再轉
        assertEquals(V1,V2Migration.downgrade(V1))
        assertEquals(obj("{}"),obj(V2Migration.downgrade(V2Migration.upgrade("{}"))))
    }

    @Test fun oldSaveLoadsIntoModules() {
        val ws = V2Workspace.decode(V1)
        assertEquals(2,ws.schema)
        assertEquals(listOf("dinner","hike","ride","badminton","golf","custom","care","golf"),ws.events.map { it.module })
        assertEquals("FAMILY",ws.events[5].info.legacyKind)                               // 舊種類 FAMILY → custom
        assertEquals(mapOf(2 to "素"),ws.data(1,1,false,DinnerModule).diet)
        assertEquals(900,ws.data(1,1,false,DinnerModule).expense)
        assertEquals(track,ws.data(1,2,false,HikeModule).track)
        assertTrue(ws.data(1,4,false,BadmintonModule).doubles)
        assertEquals(6,ws.data(1,5,false,GolfModule).holes[3]!![17])
        assertEquals(mapOf(2 to 77L),ws.data(1,6,false,CustomModule).reports)
        assertEquals(setOf(2),ws.data(1,7,false,CareModule).companions)
        assertEquals(3,ws.data(2,5,true,GolfModule).holes[0]!![1])                             // 個人資料
        assertEquals(mapOf(1 to 5L),ws.data(1,6,true,CustomModule).reports)
        assertEquals(1200,ws.events[7].legacyDetail!!.expense)                                // 混到的欄位原樣保留
        assertEquals(setOf("2:99"),ws.personalLegacy.keys)
        assertEquals(3,ws.launchDrafts.getValue("1").sample)
        assertEquals(listOf(0,3,7),ws.launchDrafts.getValue("1").modules)
        assertEquals(listOf(1,42),ws.launchDrafts.getValue("3").modules)                     // 超出範圍的原樣保留
        // 新存檔一律寫 schema 2，讀回相同；降回舊格式也還原得出原檔
        val raw = ws.encode()
        assertEquals(2,V2Migration.schema(raw))
        assertEquals(ws,V2Workspace.decode(raw))
        assertEquals(obj(V1),obj(V2Migration.downgrade(raw)))
        assertEquals(2,V2Migration.schema(V2Workspace().encode()))
        assertEquals(V2Workspace(),V2Workspace.decode(V2Workspace().encode()))
    }

    @Test fun eventsBecomeModuleCodesAndData() {
        val up = obj(V2Migration.upgrade(V1))
        val events = up["events"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("dinner","hike","ride","badminton","golf","custom","care","golf"),events.map { it["module"]!!.jsonPrimitive.content })
        assertTrue(events.none { "kind" in it || "detail" in it })
        fun data(i: Int) = Json.decodeFromJsonElement(StoredModule.serializer(),events[i]["data"]!!)
        assertEquals(GolfDetail(V2Detail().stroke(0,0,4).stroke(3,17,6).holes),V2Migration.read(GolfModule,data(4)))
        assertEquals(CustomDetail(mapOf(2 to 77L)),V2Migration.read(CustomModule,data(5)))        // FAMILY → custom
        assertFailsWith<IllegalArgumentException> { V2Migration.read(GolfModule,data(0)) }
        assertEquals(listOf(7),events.indices.filter { "legacyDetail" in events[it] })
    }

    @Test fun personalAndDraftsUseCodes() {
        val up = obj(V2Migration.upgrade(V1))
        assertEquals(setOf("2:5","1:6"),up["personal"]!!.jsonObject.keys)
        assertEquals(setOf("2:99"),up["personalLegacy"]!!.jsonObject.keys)
        val drafts = up["launchDrafts"]!!.jsonObject
        fun d(k: String) = drafts[k]!!.jsonObject
        assertEquals("badminton",d("1")["module"]!!.jsonPrimitive.content)
        assertEquals(listOf("attendance_waitlist","scoreboard","draw"),d("1")["parts"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("custom",d("2")["module"]!!.jsonPrimitive.content)
        assertEquals(listOf("safety_report"),d("2")["parts"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertTrue("legacyModules" in d("3"))
        assertFalse("legacyModules" in d("1"))
        assertFalse("sample" in d("1") || "modules" in d("1"))
        // 畫面建的草稿與升級的草稿同格式
        assertEquals(V2Workspace.decode(V1).launchDrafts.getValue("1"),V2LaunchDraft.of(3,listOf(0,3,7),1,0))
    }

    @Test fun downgradeDropsSchema2OnlyDataButKeepsLegacyFields() {
        val ws = V2Workspace.decode(V1).act(1,1,false,DinnerAction.Book("老地方",8,0),0).act(1,1,false,DinnerAction.Expense(1000),0)
            .copy(groupModules = mapOf(1 to mapOf("safety" to StoredModule("safety",1,"{}"))))
        val back = obj(V2Migration.downgrade(ws.encode()))
        val e0 = back["events"]!!.jsonArray[0].jsonObject
        val d0 = Json.decodeFromJsonElement(V2Detail.serializer(),e0["detail"]!!)
        assertEquals(1000,d0.expense)                                                         // 舊欄位帶回
        assertEquals(mapOf(2 to "素"),d0.menu)
        assertFalse("groupModules" in back)                                                    // schema 2 才有的丟掉
        assertEquals(obj(V1)["events"]!!.jsonArray.drop(1),back["events"]!!.jsonArray.drop(1))
        // 混到別的欄位那一場被改過後，降級時別的欄位仍在
        val golf = V2Workspace.decode(V1).act(1,8,false,GolfAction.Stroke(1,0,3),0)
        val g8 = obj(V2Migration.downgrade(golf.encode()))["events"]!!.jsonArray[7].jsonObject
        val d8 = Json.decodeFromJsonElement(V2Detail.serializer(),g8["detail"]!!)
        assertEquals(1200,d8.expense)
        assertEquals(3,d8.holes[1]!![0])
    }

    @Test fun badInputIsRejected() {
        assertFailsWith<IllegalArgumentException> { V2Workspace.decode(SMALL.dropLast(5)) }      // 壞檔不讀（呼叫端保留原檔）
        assertFailsWith<IllegalArgumentException> {
            V2Migration.upgrade(SMALL.dropLast(1)+""","launchDrafts":{"x":{"sample":9,"modules":[],"time":0,"scope":0}}}""")
        }
        assertFailsWith<IllegalArgumentException> { V2Migration.upgrade("""{"schema":3}""") }
        assertFailsWith<IllegalArgumentException> { V2Workspace.decode("""{"schema":3}""") }
        assertFailsWith<IllegalArgumentException> { V2Migration.downgrade("""{"schema":2,"events":[{"id":1,"module":"chess","data":{"module":"chess","version":1,"detail":"{}"}}]}""") }
        assertEquals("dinner",V2Workspace.decode(SMALL).events.single().module)
    }
}
