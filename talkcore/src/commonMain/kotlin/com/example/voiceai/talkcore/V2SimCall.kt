package com.example.voiceai.talkcore

// Only local simulation. Negative participant IDs identify synthetic preview contacts.
fun V2Workspace.callRoster(actor:Int,room:Int):List<Int>{
    if(!canChat(actor,room))return emptyList()
    val peers=when{
        room>0 -> (group(actor,room).members-actor).sorted()
        room > -10000 -> listOf(chatFriends(actor).single{directRoom(actor,it)==room})
        else -> when(val index=-room%100){
            0 -> listOf(-12,-13,-14,-16,-10)
            1 -> listOf(-15,-11,-17)
            2 -> listOf(-11,-18)
            3 -> listOf(-10,-15,-18)
            in 10..18 -> listOf(-index)
            else -> emptyList()
        }
    }
    return listOf(actor)+peers
}

data class V2SimCall(val room:Int,val started:Long,val muted:Boolean=false,val speaker:Boolean=false,
    val video:Boolean=false,val camera:Boolean=true,val pinned:Int?=null,
    val captions:Boolean=true,val captionMode:V2CaptionMode=V2CaptionMode.BOTH,val largeText:Boolean=false,
    val twoWay:Boolean=false, val splitVideo:Boolean=false){
    val splitCaptions get() = video && splitVideo && captionMode == V2CaptionMode.BOTH
    fun switchMode()=copy(video=!video,pinned=null)
    fun focusOn(id:Int)=copy(pinned=if(pinned==id)null else id)
    fun elapsed(now:Long):String{
        val seconds=(now-started).coerceAtLeast(0)/1000
        return (seconds/60).toString().padStart(2,'0')+":"+(seconds%60).toString().padStart(2,'0')
    }
}

enum class V2CaptionMode(val label:String){
    BOTH("雙語"), ORIGINAL("原文"), TRANSLATED("譯文");
    fun next()=entries[(ordinal+1)%entries.size]
}

data class V2CallCaption(val speaker:Int,val source:String,val original:String,
    val zh:String,val en:String,val ko:String){
    fun translation(target:String):String=when(target){
        "ko"->ko
        "en"->en
        else->zh
    }
}

// Isolated fixtures alternate local replies with the remote roster when two-way translation is enabled.
fun V2SimCall.captionAt(now:Long,roster:List<Int>):V2CallCaption?{
    if(!captions || roster.size<2)return null
    val turn=(now-started).coerceAtLeast(0)/5000
    val alternate = twoWay && !muted
    val remoteTurn = if (alternate) turn / 2 else turn
    val who = if (alternate && turn % 2 == 1L) roster.first()
        else roster[1+(remoteTurn%(roster.size-1)).toInt()]
    return when((turn%5).toInt()){
        0->{
            val text="你甘有閒？"
            V2CallCaption(who,"nan-TW",text,TaigiChat.mandarinPivot(text) ?: text,"Are you free?","시간 있어요?")
        }
        1->V2CallCaption(who,"cmn-Hant-TW","下午三點見。","下午三點見。","See you at three.","오후 세 시에 만나요.")
        2->V2CallCaption(who,"hak-TW","恁仔細！","謝謝！","Thank you!","고마워요!")
        3->V2CallCaption(who,"en","I'm here.","我到了。","I'm here.","도착했어요.")
        else->V2CallCaption(who,"ko","내일 봐요.","明天見。","See you tomorrow.","내일 봐요.")
    }
}
