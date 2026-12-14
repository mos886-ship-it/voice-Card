package com.example.voiceai.talkcore

/** One gate per audio stream. A final result bypasses the partial-update throttle. */
class TalkCaptionGate {
    private val sent=mutableMapOf<Long,Pair<String,Boolean>>()
    private val times=mutableMapOf<Long,Long>()
    fun clear(){ sent.clear(); times.clear() }
    fun accept(id:Long,text:String,partial:Boolean,now:Long,echo:()->Boolean={false}):Boolean {
        val next=text to !partial
        if(sent[id]==next)return false
        if(echo()){sent[id]=next;return false}
        if(partial && times[id]?.let{now-it<600}==true)return false
        sent[id]=next
        times[id]=now
        if(sent.size>300){
            val first=sent.keys.first()
            sent.remove(first)
            times.remove(first)
        }
        return true
    }
}
