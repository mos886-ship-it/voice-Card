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
    val video:Boolean=false,val camera:Boolean=true,val pinned:Int?=null){
    fun switchMode()=copy(video=!video,pinned=null)
    fun focusOn(id:Int)=copy(pinned=if(pinned==id)null else id)
    fun elapsed(now:Long):String{
        val seconds=(now-started).coerceAtLeast(0)/1000
        return (seconds/60).toString().padStart(2,'0')+":"+(seconds%60).toString().padStart(2,'0')
    }
}
