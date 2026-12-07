package com.example.voiceai.talkcore

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** 介面文字（各平台用自己的翻譯表：key 是中文，{0}{1} 換成 args）。 */
fun interface TalkText {
    fun t(key: String, vararg args: String): String
}

/**
 * 聊天清單、聊天室要顯示的字（Android、iOS 共用）：未讀數、排序、最後一則的預覽、系統訊息、時間、日期分隔、連續訊息。
 * [text] = 介面文字；[nickname] = 好友的暱稱（這支手機取的，沒有 → null）。
 */
class ChatFormat(
    private val text: TalkText,
    private val nickname: (base: String, id: String) -> String? = { _, _ -> null },
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    /** Swift 用（Kotlin 的預設參數到 Swift 就沒了）：時區用手機的。 */
    constructor(text: TalkText, nickname: (base: String, id: String) -> String?) : this(text, nickname, { TimeZone.currentSystemDefault() })

    companion object {
        /** 未讀 = 主機上最新的序號 − 我看過的。 */
        fun unread(g: TalkGroup, latest: Int?, read: Int?): Int = ((latest ?: g.seq) - (read ?: 0)).coerceAtLeast(0)

        /** 聊天清單排序：最後一則的時間新的在前。 */
        fun sorted(groups: List<TalkGroup>, lastAt: (TalkGroup) -> Long?): List<TalkGroup> = groups.sortedByDescending { lastAt(it) ?: 0L }

        /** 聊天清單排序（置頂的在最上面，各自照最後一則的時間）。[pinned] = 置頂的 key。 */
        fun sorted(groups: List<TalkGroup>, pinned: Set<String>, lastAt: (TalkGroup) -> Long?): List<TalkGroup> =
            groups.sortedWith(compareByDescending<TalkGroup> { it.key in pinned }.thenByDescending { lastAt(it) ?: 0L })

        /** 表情回應的長按選單用這幾個（跟主機一樣）。 */
        val REACTIONS = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

        /** 這則的表情回應：[(表情, 幾個人)]，多的在前（同數照 REACTIONS 順序）。 */
        fun reactions(g: TalkGroup, seq: Int): List<Pair<String, Int>> =
            g.reacts[seq].orEmpty().values.groupingBy { it }.eachCount().toList()
                .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { REACTIONS.indexOf(it.first) })

        /** 我在這則按的表情（沒有 → null）。 */
        fun myReaction(g: TalkGroup, seq: Int, me: String?): String? = me?.let { g.reacts[seq]?.get(it) }

        /** 我這則有幾個別人看過了（主機的 reads）。 */
        fun readCount(g: TalkGroup, m: TalkMsg, me: String?): Int =
            g.members.count { it.id != me && (g.reads[it.id] ?: 0) >= m.seq }

        /** 搜尋聊天記錄：原文或翻好的字有 [q]（不分大小寫）的訊息 seq，舊的在前。 */
        fun search(msgs: List<TalkMsg>, q: String): List<Int> {
            val k = q.trim()
            if (k.isEmpty()) return emptyList()
            return msgs.filter { m -> m.content && listOfNotNull(m.text, m.translated, m.place).any { it.contains(k, ignoreCase = true) } }.map { it.seq }
        }

        /** 要給 AI 整理重點的聊天內容（最後 [limit] 則有字的；一行一則「名字：內容」）。 */
        fun transcript(msgs: List<TalkMsg>, name: (TalkMsg) -> String, limit: Int = 150): String =
            msgs.filter { it.kind in setOf("text", "voice") && !it.text.isNullOrBlank() }.takeLast(limit)
                .joinToString("\n") { name(it) + "：" + (it.translated ?: it.text).orEmpty().replace('\n', ' ') }

        /** 同一個人 3 分鐘內連續的只在第一則顯示頭貼、名字。 */
        fun firstInRun(prev: TalkMsg?, m: TalkMsg): Boolean = prev == null || prev.from != m.from || prev.system || m.at - prev.at > 180_000

        /**
         * 聊天室每一列怎麼排（Android、iOS 照這份畫，規則只寫一次）：
         * - [RowLayout.first]：一串的第一則 → 顯示頭貼、名字，泡泡有尖角。同一個人 3 分鐘內連續的算一串。
         * - [RowLayout.showTime]：同一個人同一分鐘連續的只在最後一則顯示時間（像 LINE）；已讀也跟著時間顯示。
         * 系統訊息（加入、改名…）自己一列，前後都斷開。
         */
        fun layout(rows: List<RowSpot>): List<RowLayout> = rows.mapIndexed { i, r ->
            val prev = rows.getOrNull(i - 1)
            val next = rows.getOrNull(i + 1)
            RowLayout(
                first = r.system || prev == null || prev.system || prev.from != r.from || r.at - prev.at > 180_000,
                showTime = !r.system && (next == null || next.system || next.from != r.from || next.at / 60_000 != r.at / 60_000),
            )
        }
    }

    /** [layout] 的輸入：誰送的、什麼時候、是不是系統訊息（照片、位置也算一列）。 */
    data class RowSpot(val from: String, val at: Long, val system: Boolean = false)

    /** [layout] 的結果。 */
    data class RowLayout(val first: Boolean, val showTime: Boolean)

    /** 成員顯示的名字：自己 →「我」，好友有暱稱就用暱稱。 */
    fun memberName(g: TalkGroup, m: TalkMember, me: String?): String =
        if (m.id == me) text.t("我") else nickname(g.base, m.id) ?: m.name

    /** 一對一聊天室的標題（對方）；群組回群組名。 */
    fun title(g: TalkGroup, me: String?): String {
        if (!g.dm) return g.name
        val o = g.members.firstOrNull { it.id != me } ?: return g.name
        return nickname(g.base, o.id) ?: o.name
    }

    /** 傳訊息的人。 */
    fun sender(g: TalkGroup, m: TalkMsg, me: String?): String =
        if (m.from == me) text.t("我") else g.members.firstOrNull { it.id == m.from }?.let { memberName(g, it, me) } ?: nickname(g.base, m.from) ?: m.name

    /** 我這則的已讀字樣：一對一「已讀」；群組「2 人已讀」；還沒人看 → null。 */
    fun readLabel(g: TalkGroup, m: TalkMsg, me: String?): String? {
        if (m.from != me || m.seq <= 0) return null
        val n = readCount(g, m, me)
        return when {
            n == 0 -> null
            g.dm -> text.t("已讀")
            else -> text.t("{0} 人已讀", n.toString())
        }
    }

    /** 回覆時引用的那一則：「名字：內容（一行）」；找不到（太舊、已刪）→「原訊息已不在」。 */
    fun quote(g: TalkGroup, target: TalkMsg?, me: String?): String {
        if (target == null) return text.t("原訊息已不在")
        val body = when (target.kind) {
            "recalled" -> text.t("已收回")
            "sticker" -> target.sticker?.removePrefix("e:") ?: ("[" + text.t("貼圖") + "]")
            "location" -> "[" + text.t("位置") + "]" + (target.place?.let { " $it" } ?: "")
            "voice" -> "[" + text.t("語音") + "] " + (target.translated ?: target.text).orEmpty()
            else -> (target.translated ?: target.text).orEmpty()
        }.replace('\n', ' ')
        return sender(g, target, me) + "：" + body
    }

    /** 視訊邀請卡後面加的狀態：已結束／已取消；還在邀請 → null。 */
    fun videoStatus(m: TalkMsg): String? = when (m.state) {
        "ended" -> text.t("已結束")
        "cancelled" -> text.t("已取消")
        else -> null
    }

    /** 語音訊息的長度：0:07。 */
    fun duration(sec: Int?): String = (sec ?: 0).let { "${it / 60}:" + (it % 60).two() }

    /** 系統訊息裡被邀請／被移出的人。 */
    fun whoName(g: TalkGroup, m: TalkMsg, me: String?): String = when {
        m.who == null -> m.whoName.orEmpty()
        m.who == me -> text.t("我")
        else -> nickname(g.base, m.who) ?: (g.members + g.invited).firstOrNull { it.id == m.who }?.name ?: m.whoName.orEmpty()
    }

    /** 系統訊息（建立、邀請、加入、婉拒、移出、退出、改名）的一句話；不是系統訊息 → null。 */
    fun systemText(g: TalkGroup, m: TalkMsg, me: String?): String? {
        val who = sender(g, m, me)
        return when (m.kind) {
            "created" -> text.t("{0} 建立了群組", who)
            "add" -> text.t("{0} 把 {1} 加進群組", who, m.whoName.orEmpty())
            "invite" -> text.t("{0} 邀請了 {1}", who, whoName(g, m, me))
            "join" -> text.t("{0} 加入了群組", who)
            "decline" -> text.t("{0} 婉拒了邀請", who)
            "remove" -> text.t("{0} 把 {1} 移出群組", who, whoName(g, m, me))
            "leave" -> text.t("{0} 退出了群組", who)
            "rename" -> text.t("{0} 把群組改名為「{1}」", who, m.text.orEmpty())
            else -> null
        }
    }

    /** 聊天清單的最後一則：文字（翻好的）、[貼圖]、[位置]、[群組通話]、系統訊息；群組裡別人傳的前面加「名字：」。 */
    fun preview(g: TalkGroup, m: TalkMsg, me: String?): String {
        val body = when (m.kind) {
            "recalled", "recall" -> text.t("已收回")
            "text" -> (m.translated ?: m.text).orEmpty().replace('\n', ' ')
            "sticker" -> "[" + text.t("貼圖") + "]"
            "location" -> "[" + text.t("位置") + "]" + (m.place?.let { " $it" } ?: "")
            "call" -> "[" + text.t("群組通話") + "]"
            "video" -> "[" + text.t("視訊邀請") + "]" + (videoStatus(m)?.let { " $it" } ?: "")
            "videoend" -> "[" + text.t("視訊") + "] " + (videoStatus(m) ?: text.t("已結束"))
            "voice" -> "[" + text.t("語音") + "] " + (m.translated ?: m.text).orEmpty().replace('\n', ' ')
            else -> systemText(g, m, me).orEmpty()
        }
        return if (!g.dm && m.from != me && !m.system && m.kind != "call") sender(g, m, me) + "：" + body else body
    }

    @OptIn(kotlin.time.ExperimentalTime::class)
    private fun local(at: Long) = Instant.fromEpochMilliseconds(at).toLocalDateTime(zone())

    private fun Int.two() = toString().padStart(2, '0')

    /** 訊息上的時間：14:05。 */
    fun clock(at: Long): String = local(at).let { it.hour.two() + ":" + it.minute.two() }

    /** 清單上的時間：今天 → 14:05、昨天 →「昨天」、今年 → 11/28、更早 → 2025/11/28。 */
    fun listTime(at: Long, now: Long): String {
        val d = local(at).date
        val today = local(now).date
        return when {
            d == today -> clock(at)
            d.toEpochDays() == today.toEpochDays() - 1 -> text.t("昨天")
            d.year == today.year -> "${d.month.ordinal + 1}/${d.day}"
            else -> "${d.year}/${d.month.ordinal + 1}/${d.day}"
        }
    }

    /** 換日了沒（聊天室的日期分隔）。 */
    fun newDay(prev: TalkMsg?, m: TalkMsg): Boolean = prev == null || local(prev.at).date != local(m.at).date

    /** 日期分隔的字：今天、昨天、11/28（週五）；[weekday] 由平台給（0 = 週一 … 6 = 週日）。 */
    fun dayLabel(at: Long, now: Long, weekday: (Int) -> String): String {
        val d: LocalDate = local(at).date
        val today = local(now).date
        return when {
            d == today -> text.t("今天")
            d.toEpochDays() == today.toEpochDays() - 1 -> text.t("昨天")
            d.year == today.year -> "${d.month.ordinal + 1}/${d.day}（${weekday(d.dayOfWeek.ordinal)}）"
            else -> "${d.year}/${d.month.ordinal + 1}/${d.day}（${weekday(d.dayOfWeek.ordinal)}）"
        }
    }
}
