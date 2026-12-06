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

        /** 同一個人 3 分鐘內連續的只在第一則顯示頭貼、名字。 */
        fun firstInRun(prev: TalkMsg?, m: TalkMsg): Boolean = prev == null || prev.from != m.from || prev.system || m.at - prev.at > 180_000
    }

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
            "video" -> "[" + text.t("視訊邀請") + "]"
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
