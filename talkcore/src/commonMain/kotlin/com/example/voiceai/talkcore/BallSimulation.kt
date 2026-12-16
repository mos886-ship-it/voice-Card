package com.example.voiceai.talkcore

/** Local doubles fixture. Each pair is stored in screen order, top then bottom. */
data class BallSimulation(
    val us:Int=17, val them:Int=15,
    val games:List<Pair<Int,Int>> = listOf(21 to 18),
    val left:List<Int> = listOf(0,2), val right:List<Int> = listOf(1,5),
    val servingLeft:Boolean=true,
    val pool:List<Int> = listOf(3,4,6,7,8,9,10),
    val points:List<Int> = List(11){16-it},
    val scorer:Int?=null, val interval:Boolean=false
) {
    val ourWins=games.count { it.first>it.second }
    val theirWins=games.size-ourWins
    val ended=ourWins==2 || theirWins==2
    val game=if(ended) games.size else games.size+1
    val even=(if(servingLeft)us else them)%2==0
    private val row=if(even==servingLeft)1 else 0
    val server=(if(servingLeft)left else right)[row]
    val receiver=(if(servingLeft)right else left)[1-row]
    val kcal=486+((points.sum()-121)*12+5)/10
    fun wins(id:Int)=initialWins[id]+if(ended && won(id))1 else 0
    fun losses(id:Int)=initialLosses[id]+if(ended && (id in left || id in right) && !won(id))1 else 0
    private fun won(id:Int)=id in (if(ourWins==2)left else right)
    val ranking get()=points.indices.sortedWith(compareByDescending<Int>{wins(it)}.thenByDescending{points[it]})
    fun rotate()=copy(pool=pool.drop(2)+pool.take(2))
    fun score(ours:Boolean):BallSimulation {
        if(ended) return this
        val id=if(ours==servingLeft)server else receiver
        val a=if(ours)us+1 else us
        val b=if(ours)them else them+1
        val high=maxOf(a,b)
        val next=copy(us=a,them=b,servingLeft=ours,scorer=id,
            left=if(ours && servingLeft)left.reversed() else left,
            right=if(!ours && !servingLeft)right.reversed() else right,
            points=points.mapIndexed { i,p -> if(i==id)p+1 else p },
            interval=high==11 && maxOf(us,them)<11)
        if(high<30 && (high<21 || high-minOf(a,b)<2)) return next
        val result=next.copy(games=games+(a to b))
        return if(result.ended)result else result.copy(us=0,them=0,left=listOf(0,2),right=listOf(1,5))
    }
    companion object {
        val names=listOf("小芬","阿凱","你","志明","佩珊","美玲","俊傑","阿哲","小雯","怡君","建宏")
        private val initialWins=listOf(3,3,2,2,2,1,1,1,0,0,0)
        private val initialLosses=listOf(0,1,1,1,2,2,2,3,2,2,3)
    }
}
