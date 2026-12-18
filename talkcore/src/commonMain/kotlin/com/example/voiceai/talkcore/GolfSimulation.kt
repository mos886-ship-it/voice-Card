package com.example.voiceai.talkcore

import kotlin.math.roundToInt

/** Monthly tournament fixture. The local player has a handicap of one stroke per hole. */
data class GolfSimulation(
    val scores:List<Int> = listOf(5,5,3,5,4,4,6),
    val strokes:Int=4, val putts:Int=2,
    val fairway:Boolean=false,val gir:Boolean=false,
    val puttsTotal:Int=13,val hits:Int=3,val greens:Int=2,
    val selected:Int=1,
    val coursePars:List<Int> = pars,
    val courseLengths:List<Int> = lengths
) {
    val finished=scores.size==18
    val hole=minOf(scores.size+1,18)
    val par=coursePars[hole-1]
    val yards=courseLengths[hole-1]
    val index=indices[hole-1]
    val distance=if(hole==8)142 else (yards*.62).roundToInt()
    val gross=scores.sum()
    val relative=gross-coursePars.take(scores.size).sum()
    val net=relative-scores.size
    val stable=scores.mapIndexed{i,n->maxOf(0,2+coursePars[i]-n)}.sum()
    val chances=coursePars.take(scores.size).count{it>=4}
    val hitRate=(hits*100.0/maxOf(1,chances)).roundToInt()
    fun change(stroke:Boolean,delta:Int):GolfSimulation {
        if(finished)return this
        val n=if(stroke)(strokes+delta).coerceIn(1,12) else strokes
        return copy(strokes=n,putts=(if(stroke)putts else putts+delta).coerceIn(0,n-1))
    }
    fun record():GolfSimulation {
        if(finished)return this
        val last=hole==18
        return copy(scores=scores+strokes,puttsTotal=puttsTotal+putts,
            hits=hits+if(par>=4 && fairway)1 else 0,greens=greens+if(gir)1 else 0,
            strokes=if(last)strokes else coursePars[hole],putts=if(last)putts else 2,
            fairway=last && fairway,gir=last && gir)
    }
    fun current(team:Int)=listOf(10,hole,7,6)[team]
    fun thru(team:Int)=if(team==1)scores.size else current(team)-1
    val players=initial.mapIndexed{i,p->if(i==5)p.copy(toPar=relative,net=net) else p}
    val ranking=players.indices.sortedWith(compareBy<Int>{players[it].net}.thenBy{players[it].toPar})
    fun teamScore(team:Int)=players.subList(team*4,team*4+4).map{it.toPar}.sorted().take(3).sum()
    val teams=(0..3).sortedBy(::teamScore)
    data class Player(val name:String,val toPar:Int,val handicap:Int,val net:Int)
    companion object {
        val pars=listOf(4,5,3,4,4,3,5,4,4,4,3,5,4,4,3,5,4,4)
        val pace=listOf(2,5,9,14)
        val tees=listOf("06:30","06:38","06:46","06:54")
        private val lengths=listOf(385,520,165,410,375,180,545,385,430,400,175,530,395,420,190,555,405,445)
        private val indices=listOf(7,3,17,1,11,15,5,9,13,8,18,4,2,12,16,6,10,14)
        private val initial=listOf(
            Player("建宏",1,10,-4),Player("阿哲",2,14,-5),Player("志明",4,18,-5),Player("阿國",7,22,-4),
            Player("小芬",2,16,-4),Player("你",4,18,-3),Player("阿凱",5,20,-3),Player("美玲",8,24,-1),
            Player("佩珊",3,18,-3),Player("俊傑",6,20,-1),Player("小雯",7,26,-2),Player("怡君",9,28,0),
            Player("大維",4,16,0),Player("小安",6,22,0),Player("家豪",8,24,1),Player("淑芬",10,30,2))
        fun format(n:Int)=when {n==0->"E";n>0->"+$n";else->"−"+(-n)}
    }
}

/** Only explicit numbered rows, never guess a hole or turn an OCR subtotal into one. */
data class CourseRow(val hole: Int, val par: Int, val yards: Int) {
    fun applyTo(game: GolfSimulation): GolfSimulation {
        val pars = game.coursePars.toMutableList()
        val lengths = game.courseLengths.toMutableList()
        pars[hole - 1] = par
        lengths[hole - 1] = yards
        return game.copy(coursePars = pars, courseLengths = lengths,
            strokes = if (game.hole == hole) par else game.strokes)
    }
    override fun toString() = "$hole $par $yards"
    companion object {
        private val row = Regex("""(?:第\s*)?(1[0-8]|[1-9])(?:\s*洞)?[ ,，|]+(?:par\s*)?([3-6])[ ,，|]+([1-7][0-9]{2}|[5-9][0-9])(?:\s*(?:碼|yds?))?""", RegexOption.IGNORE_CASE)
        fun parse(text: String): List<CourseRow> = text.lines().mapNotNull {
            val match = row.matchEntire(it.trim()) ?: return@mapNotNull null
            val (hole, par, yards) = match.destructured
            CourseRow(hole.toInt(), par.toInt(), yards.toInt())
        }.groupBy { it.hole }.values.mapNotNull { it.distinct().singleOrNull() }.sortedBy { it.hole }
    }
}
