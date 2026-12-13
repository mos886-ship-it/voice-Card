package com.example.voiceai.talkcore

import kotlin.math.*

/** Synthetic preview data only. No access to phone, watch or external sensors. */
class RideSimulation(val seconds:Int) {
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
