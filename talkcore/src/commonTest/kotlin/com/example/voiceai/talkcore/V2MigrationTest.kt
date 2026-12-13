package com.example.voiceai.talkcore

import kotlinx.serialization.json.*
import kotlin.test.*

class V2MigrationTest {
    private fun ev(id: Int,kind: V2Kind,detail: V2Detail = V2Detail()) = V2Event(id,1,host = 1,kind = kind,title = "T$id",day = 0,place = "P",
        minimum = 1,limit = 10,audience = setOf(1,2),queue = listOf(1,2),detail = detail)
    private val track = listOf(V2Sample(1,100,50,8,4,40,55),V2Sample(5001,120,20,8,4,80,110))

    /** 七種活動各一場（含資料）、個人資料、發起草稿。 */
    private val v1 = V2Workspace(
        groups = listOf(V2Group(1,"G",owner = 1,members = setOf(1,2),expires = 9)),
        events = listOf(
            ev(1,V2Kind.DINNER,V2Detail(expense = 900,menu = mapOf(2 to "素"),notes = listOf("花生過敏"))),
            ev(2,V2Kind.HIKE,V2Detail(track = track)),
            ev(3,V2Kind.RIDE),
            ev(4,V2Kind.BADMINTON,V2Detail().point(true).point(false).copy(doubles = true)),
            ev(5,V2Kind.GOLF,V2Detail().stroke(0,0,4).stroke(3,17,6)),
            ev(6,V2Kind.FAMILY,V2Detail(reports = mapOf(2 to 77L))),
            ev(7,V2Kind.CARE,V2Detail(companions = setOf(2),notes = listOf("藥單"))),
            ev(8,V2Kind.GOLF,V2Detail(holes = mapOf(1 to List(18) { 5 }),expense = 1200))),   // 混到別的活動欄位
        personal = mapOf("2:5" to V2Detail().stroke(0,1,3),"1:6" to V2Detail(reports = mapOf(1 to 5L)),
            "2:99" to V2Detail(expense = 1)),                                                    // 找不到的活動
        launchDrafts = mapOf("1" to V2LaunchDraft(3,listOf(0,3,7),1,0),"2" to V2LaunchDraft(5,listOf(6),0,1),
            "3" to V2LaunchDraft(0,listOf(1,42),0,0)))                                          // 42 超出範圍

    private fun obj(raw: String) = Json.parseToJsonElement(raw).jsonObject

    @Test fun upgradeThenDowngradeRestoresExactly() {
        val raw = v1.encode()
        val up = V2Migration.upgrade(raw)
        assertEquals(2,V2Migration.schema(up))
        assertEquals(1,V2Migration.schema(raw))
        val back = V2Migration.downgrade(up)
        assertEquals(v1,V2Workspace.decode(back))
        assertEquals(up,V2Migration.upgrade(up))                       // 已是 2 不再轉
        assertEquals(raw,V2Migration.downgrade(raw))
        assertEquals(V2Workspace(),V2Workspace.decode(V2Migration.downgrade(V2Migration.upgrade(V2Workspace().encode()))))
    }

    @Test fun eventsBecomeModuleCodesAndData() {
        val up = obj(V2Migration.upgrade(v1.encode()))
        val events = up["events"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("dinner","hike","ride","badminton","golf","custom","care","golf"),events.map { it["module"]!!.jsonPrimitive.content })
        assertTrue(events.none { "kind" in it || "detail" in it })
        fun data(i: Int) = Json.decodeFromJsonElement(StoredModule.serializer(),events[i]["data"]!!)
        assertEquals(GolfDetail(V2Detail().stroke(0,0,4).stroke(3,17,6).holes),V2Migration.read(GolfModule,data(4)))
        assertEquals(CustomDetail(mapOf(2 to 77L)),V2Migration.read(CustomModule,data(5)))        // FAMILY → custom
        assertEquals(mapOf(2 to "素"),V2Migration.read(DinnerModule,data(0)).diet)
        assertEquals(setOf(2),V2Migration.read(CareModule,data(6)).companions)
        assertEquals(track,V2Migration.read(HikeModule,data(1)).track)
        assertTrue(V2Migration.read(BadmintonModule,data(3)).doubles)
        assertFailsWith<IllegalArgumentException> { V2Migration.read(GolfModule,data(0)) }
        // 只有混到別的欄位那一場留 legacyDetail
        assertEquals(listOf(7),events.indices.filter { "legacyDetail" in events[it] })
        assertEquals(1200,Json.decodeFromJsonElement(V2Detail.serializer(),events[7]["legacyDetail"]!!).expense)
    }

    @Test fun personalAndDraftsUseCodes() {
        val up = obj(V2Migration.upgrade(v1.encode()))
        val personal = up["personal"]!!.jsonObject
        assertEquals(setOf("2:5","1:6"),personal.keys)
        assertEquals("golf",Json.decodeFromJsonElement(StoredModule.serializer(),personal["2:5"]!!).module)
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
    }

    @Test fun downgradeDropsSchema2OnlyDataButKeepsLegacyFields() {
        val up = obj(V2Migration.upgrade(v1.encode()))
        // 在 schema 2 裡用新模組加了訂位與投票
        val events = up["events"]!!.jsonArray.map { it.jsonObject }.toMutableList()
        val dinner = V2Migration.read(DinnerModule,Json.decodeFromJsonElement(StoredModule.serializer(),events[0]["data"]!!))
            .copy(booking = MealBooking("老地方",8,0),expense = 1000)
        events[0] = JsonObject(events[0] + ("data" to Json.encodeToJsonElement(StoredModule.serializer(),StoredModule.of(DinnerModule,dinner))))
        val edited = JsonObject(up + ("events" to JsonArray(events)) + ("groupModules" to JsonObject(emptyMap())))
        val back = V2Workspace.decode(V2Migration.downgrade(edited.toString()))
        assertEquals(1000,back.events[0].detail.expense)                 // 舊欄位帶回
        assertEquals(mapOf(2 to "素"),back.events[0].detail.menu)
        assertEquals(v1.events.drop(1),back.events.drop(1))
    }

    @Test fun badInputIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            V2Migration.upgrade(v1.copy(launchDrafts = mapOf("x" to V2LaunchDraft(9,emptyList(),0,0))).encode())
        }
        assertFailsWith<IllegalArgumentException> { V2Migration.upgrade("""{"schema":3}""") }
        assertFailsWith<IllegalArgumentException> { V2Migration.downgrade("""{"schema":2,"events":[{"id":1,"module":"chess","data":{"module":"chess","version":1,"detail":"{}"}}]}""") }
    }
}
