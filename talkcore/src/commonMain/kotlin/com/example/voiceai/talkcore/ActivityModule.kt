package com.example.voiceai.talkcore

/**
 * V2 活動模組契約（規則端）。架構：交接/V2_MODULE_ARCHITECTURE.md 第 4 節。
 *
 * - 外殼與核心只透過 [ActivityModules] 找模組，不認識模組內部欄位。
 * - 寫入一律先過 [ActionContext.of]（成員、受邀範圍、活動未取消），通過才呼叫 [ActivityModule.apply]。
 * - 模組只看得到 [ActionContext.scope]（受邀且仍在群組的人），看不到群組其他資料。
 * - 卡片與記錄回傳 i18n 鍵和參數，文字由各平台組（strings.json）。
 */

/** 模組需要的系統能力；外殼據此統一要權限並記同意，模組不得自行要。 */
enum class Capability { LOCATION, BLE_SENSOR, HEALTH, CAMERA }

/** 模組自己定義的動作都實作這個介面（各模組用自己的 sealed class）。 */
interface ModuleAction

/** 模組看得到的活動共通欄位（不含其他模組資料）。 */
data class EventView(
    val id: Int, val group: Int, val host: Int, val title: String, val day: Long, val place: String,
    val phase: V2Phase, val audience: Set<Int>, val going: List<Int>,
    val limit: Int = 100, val radius: Int = 100
) {
    companion object {
        fun of(e: V2Event) = EventView(e.id,e.group,e.host,e.title,e.day,e.place,e.phase,e.audience,e.going,e.limit,e.radius)
    }
}

/** 已通過權限閘門的動作環境。只能用 [of] 建立正式的；測試可直接建。 */
data class ActionContext(
    val actor: Int, val now: Long, val event: EventView,
    val owner: Int, val anyoneHosts: Boolean,
    /** 受邀範圍 ∩ 目前群組成員。被移出群組的人不在這裡。 */
    val scope: Set<Int>,
    /** true＝改自己的個人資料（V2Workspace.personal），不必是主辦。 */
    val solo: Boolean = false,
    /** 群組管理者（W8）。 */
    val admins: Set<Int> = emptySet()
) {
    /** 活動資料的編輯規則（照 V2Workspace.updateDetail）：群組資料只有主辦能改、個人資料自己改；已結束不能改。 */
    fun requireEditor() {
        require(event.phase != V2Phase.DONE) { "event done" }
        require(solo || actor == event.host) { "host only" }
    }

    companion object {
        /** 權限閘門：是群組成員、在受邀範圍、活動未取消。不通過丟 IllegalArgumentException。 */
        fun of(ws: V2Workspace, event: Int, actor: Int, now: Long, solo: Boolean = false): ActionContext {
            val e = requireNotNull(ws.events.singleOrNull { it.id == event }) { "no event" }
            val g = requireNotNull(ws.groups.singleOrNull { it.id == e.group }) { "no group" }
            require(actor in g.members && actor in e.audience) { "not invited" }
            require(e.phase != V2Phase.CANCELLED) { "cancelled" }
            return ActionContext(actor,now,EventView.of(e),g.owner,g.anyoneHosts,e.audience intersect g.members,solo,g.admins)
        }
    }
}

/** 給「今天／建議／佈告」的卡片。key 是 strings.json 的鍵，args 依序帶入；people 是相關的人（顯示頭像）。 */
data class ModuleCard(
    val module: String, val key: String, val args: List<String> = emptyList(),
    val people: List<Int> = emptyList(), val urgent: Boolean = false
)

/** 給「記錄」搜尋與彙整的摘要。 */
data class RecordSummary(
    val module: String, val key: String, val args: List<String> = emptyList(),
    val people: Set<Int> = emptySet(), val lines: List<ModuleCard> = emptyList()
)

interface ActivityModule<D> {
    /** 穩定代號，寫入存檔與 API，永不改名、不用索引。小寫英數與底線。 */
    val id: String
    /** 本模組資料格式版本，從 1 起。 */
    val detailVersion: Int
    val needs: Set<Capability>
    /** 本模組一次能處理的人數上限（跟聊天、通話容量分開）。 */
    val maxParticipants: Int
    fun empty(): D
    fun encode(d: D): String
    /** 讀存檔；version 比 [detailVersion] 舊的要在這裡升級，比較新的要拒絕。 */
    fun decode(raw: String, version: Int): D
    /** 只接受本模組的動作；違規丟 IllegalArgumentException，資料不變。 */
    fun apply(d: D, action: ModuleAction, ctx: ActionContext): D
    fun cards(e: EventView, d: D, viewer: Int): List<ModuleCard>
    /** 今天頁與通知用：要看現在時間的模組（投票截止、一小時內回報、一分鐘內定位）覆寫這個。 */
    fun cards(e: EventView, d: D, viewer: Int, now: Long): List<ModuleCard> = cards(e,d,viewer)
    fun summary(e: EventView, d: D): RecordSummary
}

/**
 * 過渡用（W3 存檔升級前）：活動資料仍存在 V2Event.detail／V2Workspace.personal 的 V2Detail 裡。
 * 畫面可以先 fromLegacy → 模組 apply → toLegacy 再用 updateDetail 存回；W3 也用 fromLegacy 拆舊存檔。
 */
interface LegacyBridge<D> {
    fun fromLegacy(v: V2Detail): D
    /** 把模組資料寫回 base，其他活動的欄位保持原樣。 */
    fun toLegacy(d: D, base: V2Detail): V2Detail
}

/** 存檔裡的一份模組資料：代號＋版本＋模組自己序列化的字串。 */
@kotlinx.serialization.Serializable
data class StoredModule(val module: String, val version: Int, val detail: String) {
    companion object {
        fun <D> of(m: ActivityModule<D>, d: D) = StoredModule(m.id,m.detailVersion,m.encode(d))
        fun <D> of(m: GroupModule<D>, d: D) = StoredModule(m.id,m.detailVersion,m.encode(d))
    }
}

/** 群組常駐模組看得到的群組欄位（V2_MODULE_ARCHITECTURE 4b）。 */
data class GroupView(val id: Int, val owner: Int, val members: Set<Int>) {
    companion object {
        fun of(g: V2Group) = GroupView(g.id,g.owner,g.members)
    }
}

/** 群組常駐模組的動作環境。只能用 [of] 建立正式的；測試可直接建。 */
data class GroupContext(
    val actor: Int, val now: Long, val group: GroupView,
    /** 群組目前成員；模組再用自己的對象選擇縮小（例：家庭平安＝選定的家人）。 */
    val scope: Set<Int>
) {
    companion object {
        /** 權限閘門：必須是群組目前成員。不通過丟 IllegalArgumentException。 */
        fun of(ws: V2Workspace, group: Int, actor: Int, now: Long): GroupContext {
            val g = requireNotNull(ws.groups.singleOrNull { it.id == group }) { "no group" }
            require(actor in g.members) { "not a member" }
            return GroupContext(actor,now,GroupView.of(g),g.members)
        }
    }
}

/**
 * 群組常駐模組契約：掛在群組上長期存在（不隨活動結束或取消消失），由群組設定開關。
 * 規則與 [ActivityModule] 相同：穩定代號、資料版本、能力宣告、存檔往返、卡片。
 * 資料以群組 ID 為鍵存成 [StoredModule]。
 */
interface GroupModule<D> {
    val id: String
    val detailVersion: Int
    val needs: Set<Capability>
    fun empty(): D
    fun encode(d: D): String
    fun decode(raw: String, version: Int): D
    fun apply(d: D, action: ModuleAction, ctx: GroupContext): D
    /** viewer 已確認是群組成員時才呼叫；不是成員回傳空。 */
    fun cards(g: GroupView, d: D, viewer: Int): List<ModuleCard>
}
