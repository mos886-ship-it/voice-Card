package com.example.voiceai.talkcore

import kotlin.math.*

/**
 * Synthetic preview data only. No access to phone, watch or external sensors.
 * 座標：沿示意路線（[route]，42 公里照比例分配）換算，給共用位置共享模組 [LocationShare] 用。
 */
class RideSimulation(val seconds:Int) {
    companion object {
        /** 大稻埕 → 淡水 → 漁人碼頭的示意河濱路線（大概位置）。 */
        val route=ShareRoute(listOf(25.0566 to 121.5080,25.0712 to 121.5040,25.0870 to 121.4970,25.1050 to 121.4760,
            25.1180 to 121.4620,25.1370 to 121.4600,25.1550 to 121.4480,25.1690 to 121.4400,25.1830 to 121.4120))
        val finish=SharePlace("漁人碼頭",route.end.first,route.end.second)
        const val LENGTH_KM=42.0
    }
    data class Rider(val id:Int,val distance:Double,val speed:Double,val hr:Int)
    private val clock=seconds.coerceAtLeast(0)
    val time=(2959+clock).let { listOf(it/3600,it/60%60,it%60).mapIndexed {i,n->n.toString().padStart(if(i==0)1 else 2,'0')}.joinToString(":") }
    val riders=listOf(
        Rider(0,18.94,28.6,138), Rider(1,18.81,27.9,151), Rider(2,18.62,27.4,142),
        Rider(3,18.47,26.8,146), Rider(4,18.21,25.9,158), Rider(5,18.05,25.2,134)
    ).map {r->
        val rate=0.085+r.id*.007
        val phase=clock*rate
        val distance=r.distance+(clock*r.speed+1.7*(1-cos(phase))/rate)/3600
        r.copy(distance=min(42.0,distance),speed=if(distance>=42)0.0 else r.speed+sin(phase)*1.7,hr=r.hr+(sin(phase*.7)*6).roundToInt())
    }
    val me=riders[2]
    /** 這位騎到的位置。 */
    fun position(r:Rider)=route.at(r.distance/LENGTH_KM)
    /** 給位置共享模組：names 照 id 排，騎車，剩餘照路線算。 */
    fun shareMembers(names:List<String>)=riders.map {r->
        val (lat,lng)=position(r)
        ShareMember("ride${r.id}",names[r.id],names[r.id].take(1),lat,lng,"騎車中",me=r.id==me.id,leftKm=(LENGTH_KM-r.distance).coerceAtLeast(0.0))
    }
    val lead=riders.maxOf {it.distance}
    val gap=(lead-riders.minOf {it.distance})
    val total=riders.sumOf {it.distance}
    val average=riders.map {it.speed}.average()
    val calories=486+clock/6
    val grade=2.4+sin(clock*.08)*1.3
    val power=168+(sin(clock*.15)*32).roundToInt()
    val cadence=84+(sin(clock*.17)*5).roundToInt()
    fun trend(kind:Int)=List(60) {i->
        val t=i+clock
        when(kind) {
            1 -> 140+sin(t/9.0)*9+sin(t/3.1)*3
            2 -> 165+sin(t/5.2)*42+sin(t/1.9)*14
            else -> 26.4+sin(t/6.5)*2.6+sin(t/2.3)*.7
        }
    }
}
