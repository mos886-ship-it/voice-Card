package com.example.voiceai.talkcore

import kotlinx.serialization.Serializable

@Serializable
data class V2Detail(
    val left: Int = 0, val right: Int = 0, val games: List<String> = emptyList(),
    val leftWins: Int = 0, val rightWins: Int = 0, val serveLeft: Boolean = true,
    val doubles: Boolean = false, val holes: Map<Int,List<Int>> = emptyMap(),
    val notes: List<String> = emptyList(), val expense: Int = 0,
    val reports: Map<Int,Long> = emptyMap(), val menu: Map<Int,String> = emptyMap(),
    val companions: Set<Int> = emptySet(), val track: List<V2Sample> = emptyList()
) {
    fun point(a: Boolean): V2Detail {
        require(leftWins < 2 && rightWins < 2)
        val x = left + if (a) 1 else 0
        val y = right + if (a) 0 else 1
        val end = maxOf(x,y) == 30 || (maxOf(x,y) >= 21 && kotlin.math.abs(x-y) >= 2)
        if (!end) return copy(left=x,right=y,serveLeft=a)
        return copy(left=0,right=0,serveLeft=a,games=games+"$x – $y",
            leftWins=leftWins + if (a) 1 else 0,rightWins=rightWins + if (a) 0 else 1)
    }
    fun stroke(player: Int,hole: Int,strokes: Int): V2Detail {
        require(player in 0..15 && hole in 0..17 && strokes in 1..99)
        val scores = holes[player]?.toMutableList() ?: MutableList(18) { 0 }
        scores[hole] = strokes
        return copy(holes = holes + (player to scores))
    }
    fun split(count: Int): List<Int> {
        require(count in 1..100 && expense >= 0)
        return List(count) { expense/count + if (it < expense%count) 1 else 0 }
    }
    fun fresh(person: Int, now: Long) = reports[person]?.let { now-it in 0L until 3600000L } == true
    fun reading(now: Long) = track.lastOrNull()?.takeIf { now-it.at in 0L..60000L }
    fun arrived(radius: Int,now: Long): Boolean {
        val recent = track.takeLast(3)
        return recent.size == 3 && reading(now) != null && recent.all { it.accuracy <= 30 && it.remaining+it.accuracy <= radius } &&
            recent.zipWithNext().all { (a,b) -> b.at-a.at in 3000L..30000L }
    }
    val ascent get() = track.zipWithNext().sumOf { (a,b) -> (b.altitude-a.altitude).coerceAtLeast(0) }
}

@Serializable
data class V2Sample(val at: Long,val altitude: Int,val remaining: Int,val accuracy: Int,
                    val speed: Int,val metres: Int,val steps: Int)

/** Compare-and-swap at the simulation boundary. The second client must reload before retrying. */
class V2Store(private val read: () -> String?, private val write: (String) -> Boolean) {
    fun load() = read()?.let { V2Workspace.decode(it) } ?: V2Workspace()
    fun save(base: V2Workspace, next: V2Workspace): V2Workspace {
        val current = load()
        require(current == base && next.revision == current.revision)
        if (next == current) return current
        val state = next.copy(revision = current.revision+1)
        check(write(state.encode()))
        return state
    }
}
