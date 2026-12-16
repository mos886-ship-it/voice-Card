package com.example.voiceai.talkcore

// Positive IDs are groups. A direct conversation never becomes a group or grants access to activities.
fun V2Workspace.directRoom(actor:Int,peer:Int):Int {
    require(linked(actor,peer))
    return -V2Workspace.pair(minOf(actor,peer),maxOf(actor,peer))
}

fun V2Workspace.chatFriends(actor:Int):List<Int> = friends.mapNotNull {
    val a=it/100
    val b=it%100
    when(actor){a->b;b->a;else->null}
}.distinct().sorted()

// Preview threads are private to one synthetic identity, outside the range of friend pairs.
fun previewRoom(actor:Int,index:Int):Int {
    require(actor in 1..99 && index in 0..99)
    return -(10000+100*actor+index)
}

fun V2Workspace.canChat(actor:Int,room:Int):Boolean {
    if(actor !in 1..99)return false
    if(room>0)return groups.any{it.id==room && actor in it.members}
    if(room<=-10000)return (-room-10000)/100==actor
    val a=-room/100
    val b=-room%100
    return a in 1..99 && b in 1..99 && a<b && (actor==a || actor==b) && linked(a,b)
}

data class V2Conversation(val room:Int,val last:V2Message?,val unread:Int)

fun V2Workspace.conversations(actor:Int,previews:Map<Int,Int> = emptyMap()):List<V2Conversation>{
    val rooms=groups.filter{actor in it.members}.map{it.id}+chatFriends(actor).map{directRoom(actor,it)}
    val history=messages.groupBy{it.group}
    val reads=chatReads[actor].orEmpty()
    val demo=previews.keys.filter{it<=-10000 && canChat(actor,it)}
    val extra=history.keys.filter{it<=-10000 && canChat(actor,it)}
    return (rooms+demo+extra).distinct().map{room->
        val items=history[room].orEmpty()
        val read=reads[room]
        val unread=items.count{!it.recalled && it.author!=actor && it.id>(read ?: 0)}
        V2Conversation(room,items.lastOrNull(),unread+if(read==null && room in demo)previews.getValue(room) else 0)
    }.sortedByDescending{it.last?.id ?: 0}
}

fun V2Workspace.readChat(actor:Int,room:Int):V2Workspace {
    val last=chat(actor,room).lastOrNull()?.id ?: 0
    val marks=chatReads[actor].orEmpty()
    if(marks[room]==last)return this
    return copy(chatReads=chatReads+(actor to (marks+(room to last))))
}
