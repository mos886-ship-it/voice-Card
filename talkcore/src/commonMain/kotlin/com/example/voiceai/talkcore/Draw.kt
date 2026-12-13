package com.example.voiceai.talkcore

import kotlinx.serialization.Serializable

/**
 * 爬梯子・骰子比大小（V2 服務卡「抽籤」）。規格：交接/V2_LADDER_DICE.md。
 *
 * 橫槓與點數全部由 [DrawRound.seed] 推導（SplitMix64，各平台結果一樣），存檔不存橫槓；
 * [DrawRound.verified] 可重算整筆紀錄，確認沒被改過。
 * 種子由平台用安全亂數產生後傳進來（Android：SecureRandom().nextLong()），不可用時間當種子。
 * 揭曉（result 不為 null）後整筆鎖定；再抽一次是新的一筆，舊筆保留。
 */
@Serializable enum class DrawType { LADDER, DICE }

@Serializable
data class DrawRound(
    val no: Int,                     // 第幾次（重抽遞增）
    val type: DrawType,
    val starter: Int, val at: Long, val seed: Long,
    val people: List<Int>,
    val outcomes: List<String> = emptyList(),        // 爬梯子結果（空字串＝空白／沒事）
    val dice: Int = 1, val high: Boolean = true,      // 骰子設定
    val picks: Map<Int,Int> = emptyMap(),             // 爬梯子：人→起點
    val rolls: Map<Int,List<List<Int>>> = emptyMap(), // 骰子：人→每輪點數（第 0 輪＋同點加擲）
    val deadline: Long? = null,
    val proxy: Map<Int,Boolean> = emptyMap(),         // true＝代擲／代選、false＝排除（骰子）
    val result: List<Int>? = null    // 揭曉後鎖定：爬梯子為 people 順序的結果索引；骰子為名次順序（人）
) {
    val revealed get() = result != null
    private val excluded get() = proxy.filterValues { !it }.keys

    /** 揭曉前看不到結果：爬梯子回傳這個人分到的結果字，未揭曉或不在名單回傳 null。 */
    fun outcomeOf(person: Int): String? {
        val r = result ?: return null
        if (type != DrawType.LADDER) return null
        val i = people.indexOf(person).takeIf { it >= 0 } ?: return null
        return outcomes[r[i]]
    }

    /** 骰子即時排行：由前到後的名次層；一層超過一人表示同點待加擲或尚未擲（最後一層）。 */
    fun standing(): List<List<Int>> = if (type == DrawType.DICE) rank().first else emptyList()

    /** 現在輪到誰擲（骰子）或還沒選線（爬梯子）。揭曉後為空。 */
    fun waitingFor(): Set<Int> = when {
        revealed -> emptySet()
        type == DrawType.LADDER -> people.filter { it !in picks }.toSet()
        else -> rank().second
    }

    /** 依種子重算：點數、名次與爬梯子結果都要跟紀錄一致。 */
    fun verified(): Boolean {
        if (type == DrawType.DICE) {
            val ok = rolls.all { (p,list) -> list.withIndex().all { (i,v) -> v == Draw.roll(seed,p,i,dice) } }
            return ok && (result == null || result == rank().first.flatten().takeIf { rank().second.isEmpty() })
        }
        val r = result ?: return true
        return picks.size == people.size && r == ladderResult()
    }

    internal fun ladderResult(): List<Int> {
        val rungs = Draw.ladder(seed,people.size)
        return people.map { Draw.walk(rungs,picks.getValue(it)) }
    }

    /** 骰子名次：(名次層, 待擲的人)。待擲為空表示順序已完整。 */
    internal fun rank(): Pair<List<List<Int>>,Set<Int>> {
        val tiers = mutableListOf<List<Int>>()
        val need = mutableSetOf<Int>()
        fun sum(p: Int,level: Int) = rolls.getValue(p)[level].sum()
        fun resolve(group: List<Int>,level: Int) {
            if (group.size <= 1) { if (group.isNotEmpty()) tiers += group; return }
            val missing = group.filter { (rolls[it]?.size ?: 0) <= level }
            val rolled = group - missing.toSet()
            val parts = rolled.groupBy { sum(it,level) }.entries
                .sortedBy { if (high) -it.key else it.key }.map { it.value }
            if (missing.isEmpty()) { parts.forEach { resolve(it,level+1) }; return }
            // 同一輪還有人沒擲：先不加擲，等這一輪的人都擲完
            tiers += parts; tiers += missing; need += missing
        }
        resolve(people.filter { it !in excluded },0)
        return tiers to need
    }
}

@Serializable
data class DrawDetail(val rounds: List<DrawRound> = emptyList()) {
    /** 進行中（未揭曉）的那一筆。同時只會有一筆。 */
    val current get() = rounds.lastOrNull()?.takeIf { !it.revealed }

    /**
     * 開始爬梯子。scope＝可參加的人（活動出席名單裡、仍在群組內）；發起資格由 [Draw.canStart] 判斷。
     * outcomes 數量要等於人數，可放空字串表示「空白／沒事」。
     */
    fun ladder(actor: Int,people: List<Int>,outcomes: List<String>,scope: Set<Int>,
               now: Long,seed: Long,minutes: Int = 10): DrawDetail {
        require(people.size in 2..Draw.LADDER_MAX && outcomes.size == people.size)
        require(outcomes.all { it.length <= 40 })
        return open(DrawRound(nextNo,DrawType.LADDER,actor,now,seed,people,outcomes = outcomes.map { it.trim() },
            deadline = now+minutes*60_000L),scope,minutes)
    }

    /** 開始骰子比大小（1–3 顆，high＝比大）。 */
    fun dice(actor: Int,people: List<Int>,dice: Int,high: Boolean,scope: Set<Int>,
             now: Long,seed: Long,minutes: Int = 10): DrawDetail {
        require(people.size in 2..Draw.DICE_MAX && dice in 1..3)
        return open(DrawRound(nextNo,DrawType.DICE,actor,now,seed,people,dice = dice,high = high,
            deadline = now+minutes*60_000L),scope,minutes)
    }

    /** 爬梯子：自己選一條起點，選了不能改。 */
    fun pick(actor: Int,lane: Int,scope: Set<Int>): DrawDetail {
        val r = live(DrawType.LADDER)
        require(actor in r.people && actor in scope && actor !in r.picks)
        require(lane in r.people.indices && lane !in r.picks.values)
        return put(r.copy(picks = r.picks + (actor to lane)))
    }

    /** 爬梯子揭曉：大家都選好後誰都能按；期限到了發起人可揭曉，沒選的由大D 依序代選。 */
    fun reveal(actor: Int,scope: Set<Int>,now: Long): DrawDetail {
        val r = live(DrawType.LADDER)
        require(actor in scope && (actor in r.people || actor == r.starter))
        val left = r.people.filter { it !in r.picks }
        require(left.isEmpty() || (actor == r.starter && now >= r.deadline!!))
        val free = r.people.indices.filter { it !in r.picks.values }
        val filled = r.copy(picks = r.picks + left.zip(free),proxy = r.proxy + left.associateWith { true })
        return put(filled.copy(result = filled.ladderResult()))
    }

    /** 骰子：自己按「擲」。點數由種子決定；同點時只有同點的人能加擲。 */
    fun roll(actor: Int,scope: Set<Int>): DrawDetail {
        val r = live(DrawType.DICE)
        require(actor in scope && actor in r.waitingFor())
        return put(settled(r.add(actor)))
    }

    /** 骰子期限到了：發起人替還沒擲的人選代擲（proxy＝true）或排除（false），會寫進紀錄。 */
    fun settle(actor: Int,person: Int,proxy: Boolean,now: Long): DrawDetail {
        val r = live(DrawType.DICE)
        require(actor == r.starter && now >= r.deadline!! && person in r.waitingFor())
        val next = if (proxy) r.add(person).copy(proxy = r.proxy + (person to true))
                   else r.copy(proxy = r.proxy + (person to false))
        return put(settled(next))
    }

    /** 不在受邀範圍或已移出群組的人看不到抽籤。scope 同上。 */
    fun visibleTo(viewer: Int,scope: Set<Int>) = viewer in scope

    private val nextNo get() = (rounds.lastOrNull()?.no ?: 0)+1

    private fun open(r: DrawRound,scope: Set<Int>,minutes: Int): DrawDetail {
        require(current == null)                       // 上一筆揭曉後才能再抽
        require(minutes in 1..60)
        require(r.starter in scope && r.people.toSet().size == r.people.size && scope.containsAll(r.people))
        return copy(rounds = rounds + r)
    }
    private fun live(type: DrawType) = requireNotNull(current).also { require(it.type == type) }
    private fun put(r: DrawRound) = copy(rounds = rounds.dropLast(1) + r)
    private fun DrawRound.add(p: Int): DrawRound {
        val list = rolls[p].orEmpty()
        return copy(rolls = rolls + (p to list + listOf(Draw.roll(seed,p,list.size,dice))))
    }
    private fun settled(r: DrawRound): DrawRound {
        val (tiers,need) = r.rank()
        return if (need.isEmpty()) r.copy(result = tiers.flatten()) else r
    }
}

object Draw {
    const val LADDER_MAX = 12
    const val DICE_MAX = 50

    /**
     * 誰能發起：活動主辦、群主、管理者；群組設定「任何人都能發起活動」時，已出席的成員也可以。
     */
    fun canStart(actor: Int,host: Int,owner: Int,anyoneHosts: Boolean,going: Collection<Int>,admins: Set<Int> = emptySet()) =
        actor == host || actor == owner || actor in admins || (anyoneHosts && actor in going)

    /** 爬梯子橫槓：每一列是 n-1 個空隙，true＝有槓；同一列不會有相鄰兩槓，所以結果一定一對一。 */
    fun ladder(seed: Long,n: Int): List<List<Boolean>> {
        require(n in 2..LADDER_MAX)
        val rng = Mix(seed xor LADDER_TAG)
        return List(rows(n)) {
            val row = BooleanArray(n-1)
            for (i in row.indices) row[i] = !(i > 0 && row[i-1]) && rng.below(2) == 1
            row.toList()
        }
    }
    fun rows(n: Int) = 2*n+4

    /** 從上方第 lane 條走到底，回傳下方的位置。 */
    fun walk(rungs: List<List<Boolean>>,lane: Int): Int = path(rungs,lane).last()
    /** 畫走線用：起點加上每一列走完後所在的線（長度 rows+1），最後一個就是 walk 的結果。 */
    fun path(rungs: List<List<Boolean>>,lane: Int): List<Int> {
        var x = lane
        val out = mutableListOf(x)
        for (row in rungs) {
            when {
                x < row.size && row[x] -> x++
                x > 0 && row[x-1] -> x--
            }
            out += x
        }
        return out
    }

    /** 骰子點數：某人第 round 輪（0＝第一次，之後是同點加擲）擲出的 dice 顆點數，各 1–6。 */
    fun roll(seed: Long,person: Int,round: Int,dice: Int): List<Int> {
        require(dice in 1..3 && round >= 0)
        val rng = Mix(seed xor mix64(DICE_TAG xor (person.toLong() shl 20) xor round.toLong()))
        return List(dice) { rng.below(6)+1 }
    }

    private const val LADDER_TAG = 0x4C41444445524C4CL   // "LADDERLL"
    private const val DICE_TAG = 0x444943455F524F4CL     // "DICE_ROL"

    internal fun mix64(x: Long): Long {
        var z = x
        z = (z xor (z ushr 30))*-0x40a7b892e31b1a47L
        z = (z xor (z ushr 27))*-0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    /** SplitMix64：固定演算法，Android／iOS／主機算出來都一樣。 */
    private class Mix(private var state: Long) {
        fun next(): Long { state += -0x61c8864680b583ebL; return mix64(state) }
        /** 0 until bound，不偏。 */
        fun below(bound: Int): Int {
            while (true) {
                val bits = (next() ushr 33).toInt()
                val v = bits % bound
                if (bits-v+(bound-1) >= 0) return v
            }
        }
    }
}
