package com.example.voiceai.talkcore

import kotlin.math.*

/**
 * Synthetic Miaopu trail readings from the preview. No device data.
 * 座標：沿示意步道（[route]）照走了幾成換算，給共用位置共享模組 [LocationShare] 用。
 */
class HikeSimulation(val seconds:Int) {
    companion object {
        val profile=listOf(560,648,728,820,938,1038,1120)
        fun elevation(km:Double):Double {
            val p=km.coerceIn(0.0,2.4)/.4
            val i=p.toInt().coerceAtMost(profile.size-2)
            return profile[i]+(profile[i+1]-profile[i])*(p-i)
        }
        fun zone(hr:Int)=when {hr<115->0;hr<130->1;hr<145->2;hr<160->3;else->4}
        /** 苗圃登山口 → 七星山主峰的示意步道（大概位置，2.4 公里照比例分配）。 */
        val route=ShareRoute(listOf(25.1530 to 121.5451,25.1561 to 121.5472,25.1590 to 121.5466,25.1612 to 121.5489,
            25.1638 to 121.5483,25.1657 to 121.5502,25.1676 to 121.5482))
        val summit=SharePlace("七星山主峰",route.end.first,route.end.second)
        const val LENGTH_KM=2.4
        /** 出發前已走的秒數（畫面上的時間從 1:24:10 開始）。 */
        const val START_SEC=5050
        fun clock(s:Int)=listOf(s/3600,s/60%60,s%60).mapIndexed {i,n->n.toString().padStart(if(i==0)1 else 2,'0')}.joinToString(":")
    }
    /** speed＝當下速度、avg＝這趟平均速度（公里／時，不含休息）。 */
    data class Hiker(val id:Int,val distance:Double,val heart:Int,val speed:Double=0.0,val avg:Double=0.0) {
        val left=(2400-distance*1000).roundToInt()
        val altitude=elevation(distance).roundToInt()
    }
    val team=listOf(1.85,1.74,1.70,1.62,1.55,1.48,1.40,1.18).mapIndexed {i,base->
        val rate=listOf(1.04,1.0,.99,1.0,.97,.96,.95,.93)[i]
        val distance=min(2.4,base+seconds*.00055*rate)
        Hiker(i,distance,listOf(132,141,136,138,145,139,148,128)[i]+(sin(seconds/(10.0+i))*4).roundToInt(),
            speed=if(distance>=2.4)0.0 else .00055*rate*3600,avg=distance/((START_SEC+seconds)/3600.0))
    }
    val me=team[3]
    val pace=860+(sin(seconds/9.0)*18).roundToInt()
    val percent=(me.distance/2.4*100).roundToInt()
    /** 照你這趟的平均速度，幾分鐘攻頂（跟位置共享同一個算法）。 */
    val minutes=LocationShare.etaAt(me.left/1000.0,me.avg)
    val canCheckIn=me.distance>=2.35
    fun gap(h:Hiker)=(team.first().distance-h.distance)*1000
    val behind=team.filter {gap(it)>300}
    /** 這位走到的位置。 */
    fun position(h:Hiker)=route.at(h.distance/LENGTH_KM)
    /** 給位置共享模組：names 照 id 排（畫面上的名字），走路，剩餘照步道算，抵達時間用每個人這趟的平均速度。 */
    fun shareMembers(names:List<String>)=team.map {h->
        val (lat,lng)=position(h)
        ShareMember("hike${h.id}",names[h.id],names[h.id].takeLast(1),lat,lng,"走路",me=h.id==me.id,leftKm=h.left/1000.0,
            speedKmh=h.speed,avgKmh=h.avg)
    }
}
