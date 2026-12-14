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
        /** 範例裡志明（id 4）在第 30–210 秒停下休息三分鐘，示範休息中的抵達時間。 */
        const val REST_ID=4; const val REST_FROM=30; const val REST_SEC=180
        /** 起跑前已騎的秒數（畫面上的時間從 0:49:19 開始）。 */
        const val START_SEC=2959
    }
    /** stopped＝已經停了幾秒；avg＝這趟移動平均速度（不含休息）。 */
    data class Rider(val id:Int,val distance:Double,val speed:Double,val hr:Int,val stopped:Int=0,val avg:Double=0.0)
    private val clock=seconds.coerceAtLeast(0)
    val time=(START_SEC+clock).let { listOf(it/3600,it/60%60,it%60).mapIndexed {i,n->n.toString().padStart(if(i==0)1 else 2,'0')}.joinToString(":") }
    val riders=listOf(
        Rider(0,18.94,28.6,138), Rider(1,18.81,27.9,151), Rider(2,18.62,27.4,142),
        Rider(3,18.47,26.8,146), Rider(4,18.21,25.9,158), Rider(5,18.05,25.2,134)
    ).map {r->
        val resting=r.id==REST_ID && clock in REST_FROM until REST_FROM+REST_SEC
        val moving=if(r.id!=REST_ID || clock<REST_FROM) clock else if(resting) REST_FROM else clock-REST_SEC   // 休息時不前進
        val rate=0.085+r.id*.007
        val phase=moving*rate
        val distance=r.distance+(moving*r.speed+1.7*(1-cos(phase))/rate)/3600
        val left=min(42.0,distance)
        r.copy(distance=left,speed=if(distance>=42 || resting)0.0 else r.speed+sin(phase)*1.7,
            hr=r.hr+(sin(phase*.7)*6).roundToInt()-(if(resting)20 else 0),
            stopped=if(resting)clock-REST_FROM else 0,avg=left/((START_SEC+moving)/3600.0))
    }
    val me=riders[2]
    /** 這位騎到的位置。 */
    fun position(r:Rider)=route.at(r.distance/LENGTH_KM)
    /** 給位置共享模組：names 照 id 排，騎車，剩餘照路線算；抵達時間用每個人當下速度（停下時用移動平均）。 */
    fun shareMembers(names:List<String>)=riders.map {r->
        val (lat,lng)=position(r)
        ShareMember("ride${r.id}",names[r.id],names[r.id].take(1),lat,lng,"騎車中",me=r.id==me.id,leftKm=(LENGTH_KM-r.distance).coerceAtLeast(0.0),
            speedKmh=r.speed,avgKmh=r.avg,stoppedSec=r.stopped)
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
