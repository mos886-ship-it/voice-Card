package com.example.wristai.ui

import com.example.voiceai.talkcore.*

/** Standalone eight-person preview. Never changes the participants or billing of a saved event. */
data class DinnerSimulation(val state:V2Workspace=sample()) {
    val detail get()=state.data(ME,1,false,DinnerModule)
    val mine get()=detail.votes[ME].orEmpty()
    val restrictions get()=detail.diet[ME]?.split("、").orEmpty()
    val paid get()=ME in detail.paid
    val logged get()=state.meals.any { it.owner==ME }
    val unpaid get()=names.indices.filter{it+1!=ME && it+1 !in detail.paid}.map{names[it]}
    // The preview gives aggregate totals for other diners without individual ballots.
    val tally get()=detail.tally().map{(i,n)->i to n+initialVotes[i]}.sortedByDescending{it.second}
    fun vote(i:Int):DinnerSimulation {
        require(i in detail.dishes.indices)
        if(i !in mine && mine.size>=detail.picks)return this
        return applyAction(DinnerAction.Vote(if(i in mine)mine-i else mine+i))
    }
    fun toggle(i:Int):DinnerSimulation {
        val key=options[i]
        val selected=if(key in restrictions)restrictions-key else restrictions+key
        return applyAction(DinnerAction.Diet(options.filter{it in selected}.joinToString("、")))
    }
    fun pay():DinnerSimulation {
        // Simulated acknowledgement by the synthetic host. Guests cannot edit a shared bill.
        return copy(state=state.act(1,1,false,DinnerAction.Paid(ME,true),0))
    }
    fun photo():DinnerSimulation {
        if(detail.photos.size>=100)return this
        val caption=listOf("清蒸鱸魚","蒜泥白肉","包廂合照","生日蛋糕")[minOf(3,detail.photos.size-2)]
        return applyAction(DinnerAction.Photo(caption))
    }
    fun log()=if(logged)this else copy(state=state.copy(meals=state.meals+V2Meal(ME,0,"老朋友聚餐",850)))
    private fun applyAction(a:DinnerAction)=copy(state=state.act(ME,1,false,a,0))
    companion object {
        const val ME=6
        val names=listOf("小芬","阿凱","美玲","建宏","志明","你","佩珊","俊傑")
        val options=listOf("不吃辣","花生過敏","不吃香菜","吃素","少鹽","不吃海鮮")
        private val initialVotes=listOf(4,4,3,2)
        private fun sample():V2Workspace {
            val members=(1..8).toSet()
            val d=DinnerDetail(
                booking=MealBooking("老地方熱炒 包廂 A",8,1125,1000),
                dishes=listOf("三杯雞","清蒸鱸魚","蒜泥白肉","炒水蓮（素）"),picks=2,votes=mapOf(ME to setOf(0)),
                diet=mapOf(1 to "主辦人 · 無忌口",2 to "花生過敏（已傳餐廳）",3 to "吃素（炒水蓮不加蝦醬）",
                    4 to "不吃辣",5 to "開車不喝酒",6 to "不吃辣",7 to "少鹽"),
                expense=4960,paid=(1..5).toSet(),photos=listOf(MealPhoto(ME,"三杯雞",0),MealPhoto(ME,"炒水蓮",0)))
            val event=V2Event(1,1,1,"dinner","老朋友聚餐",0,requireNotNull(d.booking).place,2,8,members,
                data=StoredModule.of(DinnerModule,d))
            return V2Workspace(next=2,groups=listOf(V2Group(1,"老朋友",1,members,expires=Long.MAX_VALUE)),events=listOf(event))
        }
    }
}
