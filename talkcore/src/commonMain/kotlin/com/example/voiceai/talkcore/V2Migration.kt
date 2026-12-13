package com.example.voiceai.talkcore

import kotlinx.serialization.json.*

/**
 * V2 存檔 schema 1 → 2（W3，依 V2_MODULE_ARCHITECTURE 第 4、4b、6 節）。在 JSON 層轉換，不依賴 V2Workspace 類別本身。
 * C5 起 `V2Workspace.decode` 一律先經 [upgrade]，類別只讀寫 schema 2；[downgrade] 只在要回到舊版 App 時用。
 *
 * schema 2 與 schema 1 的差別（其他欄位原樣保留）：
 * - events[]：拿掉 `kind`、`detail`；加 `module`（活動代號）與 `data`（[StoredModule]：module、version、detail 字串）。
 *   舊的 V2Detail 若有不屬於該活動的欄位（理論上畫面不會寫），整份原樣放在 `legacyDetail`，降級時還原。
 *   舊種類 `FAMILY` 一律變成 `custom`（對照表在 `ActivityInfo.legacyKind`）。
 * - personal：`"人:活動"` → [StoredModule]（依該活動的模組拆）；找不到活動的放進 `personalLegacy` 原樣保留。
 * - launchDrafts：`sample`、`modules`（索引）→ `module`（代號）、`parts`（勾選項代號，見 ActivityInfo.options）；
 *   索引超出範圍時原清單放在 `legacyModules`。
 * - events[].`features`（服務卡資料，例如 draw：代號 → StoredModule）：schema 1 起就有（C2），兩版原樣保留。
 * - events[].`data` 可省略（還沒有資料＝模組的 empty()）。
 * - schema 2 才有：根層 `groupModules`（群組常駐模組資料：群組 ID → 代號 → StoredModule，例如 safety）。
 */
object V2Migration {
    const val CURRENT = 2
    private val json = Json { ignoreUnknownKeys = false }

    fun schema(raw: String): Int = json.parseToJsonElement(raw).jsonObject["schema"]?.jsonPrimitive?.int ?: 1

    /** schema 1 → 2；已經是 2 就原樣回傳。資料有誤丟 IllegalArgumentException，呼叫端保留舊檔。 */
    fun upgrade(raw: String): String {
        val root = json.parseToJsonElement(raw).jsonObject
        val from = root["schema"]?.jsonPrimitive?.int ?: 1
        if (from == CURRENT) return raw
        require(from == 1) { "unknown schema $from" }
        val events = root["events"]?.jsonArray.orEmpty().map { it.jsonObject }
        val kinds = events.associate { it.int("id") to kindOf(it) }
        val out = root.toMutableMap()
        out["schema"] = JsonPrimitive(CURRENT)
        if (events.isNotEmpty()) out["events"] = JsonArray(events.map { upgradeEvent(it) })
        root["personal"]?.jsonObject?.let { personal ->
            val ok = mutableMapOf<String,JsonElement>()
            val keep = mutableMapOf<String,JsonElement>()
            for ((key,value) in personal) {
                val kind = key.substringAfter(':').toIntOrNull()?.let { kinds[it] }
                if (kind == null) { keep[key] = value; continue }
                val stored = store(kind,detail(value))
                if (stored == null) keep[key] = value else ok[key] = json.encodeToJsonElement(StoredModule.serializer(),stored)
            }
            out.remove("personal")
            if (ok.isNotEmpty()) out["personal"] = JsonObject(ok)
            if (keep.isNotEmpty()) out["personalLegacy"] = JsonObject(keep)
        }
        root["launchDrafts"]?.jsonObject?.let { drafts ->
            out["launchDrafts"] = JsonObject(drafts.mapValues { (_,v) -> upgradeDraft(v.jsonObject) })
        }
        return JsonObject(out).toString()
    }

    /** schema 2 → 1（回復用）。schema 2 才有的欄位（聚餐訂位、投票、回診醫囑等新資料、群組常駐模組、群組佈告）不會留在舊檔；服務卡資料保留。 */
    fun downgrade(raw: String): String {
        val root = json.parseToJsonElement(raw).jsonObject
        val from = root["schema"]?.jsonPrimitive?.int ?: 1
        if (from == 1) return raw
        require(from == CURRENT) { "unknown schema $from" }
        val events = root["events"]?.jsonArray.orEmpty().map { it.jsonObject }
        val modules = events.associate { it.int("id") to it.str("module") }
        val out = root.toMutableMap()
        out.remove("schema")                                   // schema 1 的檔沒有這個欄位
        out.remove("groupModules")
        out.remove("groupPosts")
        if (events.isNotEmpty()) out["events"] = JsonArray(events.map { downgradeEvent(it) })
        val personal = mutableMapOf<String,JsonElement>()
        root["personal"]?.jsonObject?.forEach { (key,value) ->
            val id = key.substringAfter(':').toIntOrNull()?.let { modules[it] }
            val stored = json.decodeFromJsonElement(StoredModule.serializer(),value)
            require(id == null || id == stored.module) { "personal $key module mismatch" }
            personal[key] = legacyJson(stored,V2Detail())
        }
        root["personalLegacy"]?.jsonObject?.forEach { (k,v) -> personal[k] = v }
        out.remove("personalLegacy")
        out.remove("personal")
        if (personal.isNotEmpty()) out["personal"] = JsonObject(personal)
        root["launchDrafts"]?.jsonObject?.let { drafts ->
            out["launchDrafts"] = JsonObject(drafts.mapValues { (_,v) -> downgradeDraft(v.jsonObject) })
        }
        return JsonObject(out).toString()
    }

    /** 某個活動代號的 schema 2 資料讀成模組資料（C5 用）。 */
    fun <D> read(m: ActivityModule<D>, stored: StoredModule): D {
        require(stored.module == m.id) { "module mismatch" }
        return m.decode(stored.detail,stored.version)
    }

    // ---- events ----

    private fun kindOf(e: JsonObject) = requireNotNull(ActivityModules.byLegacyKind(e.str("kind"))) { "unknown kind ${e.str("kind")}" }

    private fun upgradeEvent(e: JsonObject): JsonObject {
        val kind = kindOf(e)
        val raw = e["detail"] ?: JsonObject(emptyMap())
        val out = e.toMutableMap()
        out.remove("kind"); out.remove("detail")
        val info = kind
        out["module"] = JsonPrimitive(info.module.id)
        val stored = store(kind,detail(raw))
        if (stored == null) {
            out["data"] = json.encodeToJsonElement(StoredModule.serializer(),store(kind,detail(raw),strict = false)!!)
            out["legacyDetail"] = raw
        } else if (stored != emptyOf(info.module)) out["data"] = json.encodeToJsonElement(StoredModule.serializer(),stored)
        return JsonObject(out)
    }

    private fun downgradeEvent(e: JsonObject): JsonObject {
        val id = e.str("module")
        val info = requireNotNull(ActivityModules.activity(id)) { "unknown module $id" }
        val stored = e["data"]?.let { json.decodeFromJsonElement(StoredModule.serializer(),it) }   // 沒有＝還沒資料
        require(stored == null || stored.module == id) { "data module mismatch" }
        val base = e["legacyDetail"]?.let { detail(it) } ?: V2Detail()
        val out = e.toMutableMap()
        listOf("module","data","legacyDetail").forEach { out.remove(it) }
        out["kind"] = JsonPrimitive(info.legacyKind)
        val d = stored?.let { legacyJson(it,base) } ?: json.encodeToJsonElement(V2Detail.serializer(),base)
        if (d.jsonObject.isNotEmpty()) out["detail"] = d
        return JsonObject(out)
    }

    /** 模組沒有資料時的樣子；活動的 `data` 等於它時一律省略（只有一種寫法，存檔往返才會相等）。 */
    fun emptyOf(m: ActivityModule<*>): StoredModule = storedEmpty(m)
    private fun <D> storedEmpty(m: ActivityModule<D>) = StoredModule.of(m,m.empty())

    // ---- drafts ----

    private fun upgradeDraft(d: JsonObject): JsonObject {
        val sample = d.int("sample")
        require(sample in ActivityModules.activities.indices) { "bad sample $sample" }
        val info = ActivityModules.forSample(sample)
        val indexes = d["modules"]?.jsonArray.orEmpty().map { it.jsonPrimitive.int }
        val out = d.toMutableMap()
        out.remove("sample"); out.remove("modules")
        out["module"] = JsonPrimitive(info.module.id)
        out["parts"] = JsonArray(indexes.filter { it in info.options.indices }.map { JsonPrimitive(info.options[it]) })
        if (indexes.any { it !in info.options.indices }) out["legacyModules"] = d["modules"]!!
        return JsonObject(out)
    }

    private fun downgradeDraft(d: JsonObject): JsonObject {
        val id = d.str("module")
        val info = requireNotNull(ActivityModules.activity(id)) { "unknown module $id" }
        val parts = d["parts"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }
        val out = d.toMutableMap()
        listOf("module","parts","legacyModules").forEach { out.remove(it) }
        out["sample"] = JsonPrimitive(ActivityModules.sampleOf(id))
        out["modules"] = d["legacyModules"] ?: JsonArray(parts.map {
            JsonPrimitive(info.options.indexOf(it).also { i -> require(i >= 0) { "unknown part $it" } })
        })
        return JsonObject(out)
    }

    // ---- detail ----

    private fun detail(e: JsonElement) = json.decodeFromJsonElement(V2Detail.serializer(),e)

    /** 拆成模組資料；strict 時若有不屬於該活動的欄位（無法無損還原）回傳 null。 */
    private fun store(kind: ActivityInfo, v: V2Detail, strict: Boolean = true): StoredModule? {
        @Suppress("UNCHECKED_CAST")
        val m = kind.module as ActivityModule<Any?>
        @Suppress("UNCHECKED_CAST")
        val bridge = m as LegacyBridge<Any?>
        val d = bridge.fromLegacy(v)
        if (strict && bridge.toLegacy(d,V2Detail()) != v) return null
        return StoredModule(m.id,m.detailVersion,m.encode(d))
    }

    private fun legacyJson(stored: StoredModule, base: V2Detail): JsonElement {
        @Suppress("UNCHECKED_CAST")
        val m = requireNotNull(ActivityModules.byId(stored.module)) { "unknown module ${stored.module}" } as ActivityModule<Any?>
        @Suppress("UNCHECKED_CAST")
        val v = (m as LegacyBridge<Any?>).toLegacy(m.decode(stored.detail,stored.version),base)
        return json.encodeToJsonElement(V2Detail.serializer(),v)
    }

    private fun JsonObject.int(k: String) = requireNotNull(this[k]) { "missing $k" }.jsonPrimitive.int
    private fun JsonObject.str(k: String) = requireNotNull(this[k]) { "missing $k" }.jsonPrimitive.content
}
