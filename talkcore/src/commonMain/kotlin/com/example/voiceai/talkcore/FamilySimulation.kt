package com.example.voiceai.talkcore

import kotlin.math.roundToInt

data class FamilyDate(val day:String,val month:String,val title:String,val detail:String,val remaining:String,val soon:Boolean=false)

data class FamilyMember(
    val name:String,val color:Long,val safe:String,val how:String,val battery:Int,
    val week:List<Int>,val food:List<Int>,val goal:Int,val nutrition:List<Int>,
    val event:FamilyDate,val call:String,val voice:String,val message:String
) {
    val average=food.average().roundToInt()
    fun bar(day:Int)=(food[day]/(goal*1.25)*88).roundToInt()
    val dates get()=listOf(event)+FamilySimulation.sharedDates
}

data class FamilySimulation(val selected:Int=0,val reported:Boolean=false) {
    val pending get()=selected==SELF && !reported
    val current:FamilyMember get(){
        val m=members[selected]
        return if(selected!=SELF || !reported)m else m.copy(
            safe="剛剛已平安回報",how="手機回報 · 家人已收到",week=List(7){1},
            message="✓ 平安回報完成，家庭群佈告欄已更新，全家 6/6 平安。")
    }
    fun report()=if(selected==SELF)copy(reported=true) else this
    companion object {
        const val SELF=5
        val sharedDates=listOf(
            FamilyDate("14","12月 · 週日","週日晚餐 · 阿嬤家","18:30 · 6 人確認，弟弟還沒回","明天"),
            FamilyDate("21","12月 · 週日","阿嬤生日聚餐","大D 已訂餐廳，蛋糕妹妹負責","剩 8 天")
        )
        val members=listOf(
            FamilyMember("媽媽",0xFF17779E,"今天 08:52 已平安回報","手錶按一下平安 · 在家",78,
                listOf(1,1,1,1,1,1,1),listOf(1480,1520,1410,1580,1490,1620,1380),1600,listOf(82,74,68,90),
                FamilyDate("15","12月 · 週一","媽媽回診 · 心臟內科","下午 3 點 · 你陪診，提早 40 分鐘出門，藥袋照片在記錄裡","剩 2 天",true),
                "台語 ↔ 國語即時翻譯","打給媽媽 · 講台語大D 即時翻","媽媽講台語、孫子講國語，通話即時互譯；回診前一天大D 會提醒帶藥袋與健保卡。"),
            FamilyMember("阿嬤",0xFFC62F3B,"今天 07:40 已平安回報","手錶按一下平安 · 在阿嬤家",64,
                listOf(1,1,1,1,1,1,1),listOf(1320,1280,1350,1300,1260,1420,1240),1400,listOf(71,85,77,66),
                FamilyDate("18","12月 · 週四","阿嬤量血壓回報","早上量完手錶自動傳，異常大D 才通知家人","剩 5 天"),
                "台語 ↔ 國語即時翻譯","打給阿嬤 · 講台語大D 即時翻","阿嬤每天手錶按一下平安，家人就安心；水喝得少，大D 已在建議欄提醒中午多喝一杯。"),
            FamilyMember("爸爸",0xFF2E7D5B,"今天 09:05 已平安回報","手機回報 · 在公司",52,
                listOf(1,1,1,1,1,1,1),listOf(1980,2050,1890,2120,1960,2240,1780),2000,listOf(88,58,49,72),
                FamilyDate("19","12月 · 週五","爸爸健康檢查","前一晚 12 點後禁食，大D 晚上 10 點提醒","剩 6 天"),
                "國語通話 · 字幕即時顯示","打給爸爸 · 重要事項大D 整理成摘要","爸爸這週鹽分偏高，週日晚餐大D 建議阿嬤少放一點鹽；健檢前禁食提醒已排好。"),
            FamilyMember("妹妹",0xFFB8860B,"今天 08:15 已平安回報","手機回報 · 在學校",91,
                listOf(1,1,1,1,1,1,1),listOf(1650,1580,1720,1600,1550,1840,1490),1700,listOf(79,81,73,84),
                FamilyDate("16","12月 · 週二","妹妹交報告截止","大D 已提醒她週一晚上先備份","剩 3 天"),
                "國語通話 · 字幕即時顯示","打給妹妹 · 照片直接傳家庭群","妹妹負責阿嬤生日蛋糕，大D 已把訂單照片貼上家庭群佈告欄。"),
            FamilyMember("小芬",0xFF5B4A8A,"今天 09:20 已平安回報","手機回報 · 在家",83,
                listOf(1,1,1,1,1,1,1),listOf(1540,1490,1610,1520,1470,1690,1430),1600,listOf(84,78,70,88),
                FamilyDate("17","12月 · 週三","小芬羽球團","19:00 市民運動中心，記得帶球拍","剩 4 天"),
                "國語通話 · 字幕即時顯示","打給小芬 · 羽球搭檔就是她","小芬是週三羽球團你的搭檔，今晚記分板上跟你同一隊。"),
            FamilyMember("你",0xFF141C2D,"今天還沒回報","按下方「我平安回報」，家人馬上知道",67,
                listOf(1,1,1,1,1,1,0),listOf(1760,1820,1690,1900,1740,1980,1200),1800,listOf(86,69,62,75),
                FamilyDate("15","12月 · 週一","陪媽媽回診","下午 3 點 · 提早 40 分鐘出門，藥袋照片在記錄裡","剩 2 天",true),
                "國語／台語／客語即時翻譯","打給家人 · 講什麼語言大D 都翻","你今天還沒平安回報——按一下下方按鈕，家庭群佈告欄就知道你好好的。"),
        )
    }
}

/** Use the same permission check and versioned storage for real sandbox groups and the bundled sample. */
fun V2Workspace.safety(group:Int,actor:Int):SafetyDetail {
    GroupContext.of(this,group,actor,0)
    val stored=groupModules[group]?.get(SafetyModule.id) ?: return SafetyModule.empty()
    require(stored.module==SafetyModule.id)
    return SafetyModule.decode(stored.detail,stored.version)
}

fun V2Workspace.updateSafety(group:Int,actor:Int,action:SafetyAction,now:Long):V2Workspace {
    val ctx=GroupContext.of(this,group,actor,now)
    val next=SafetyModule.apply(safety(group,actor),action,ctx)
    val updated=groupModules[group].orEmpty()+(SafetyModule.id to StoredModule.of(SafetyModule,next))
    return copy(groupModules=groupModules+(group to updated))
}

// Sample groups are per synthetic actor. Never insert their fictional relatives into local contacts.
internal fun V2Workspace.withFamilySample(actor:Int):V2Workspace {
    require(actor in 1..99)
    val sample=V2Group(-actor,"我們這一家",actor,setOf(actor,101,102,103,104,105),expires=Long.MAX_VALUE)
    require(groups.none {it.id==sample.id})
    return copy(groups=groups+sample)
}

fun V2Workspace.reportFamilySample(actor:Int,now:Long):V2Workspace {
    val ws=withFamilySample(actor)
    val relatives=ws.groups.last().members-actor
    return ws.updateSafety(-actor,actor,SafetyAction.Choose(relatives),now)
        .updateSafety(-actor,actor,SafetyAction.Report,now).copy(groups=groups)
}

fun V2Workspace.sampleReportTime(actor:Int):Long? =
    withFamilySample(actor).safety(-actor,actor).reports[actor]
