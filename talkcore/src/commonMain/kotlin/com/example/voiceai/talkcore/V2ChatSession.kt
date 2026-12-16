package com.example.voiceai.talkcore

import kotlinx.serialization.json.*

/**
 * One isolated room. ChatStore owns message encoding, merging and translation.
 * V2Store remains the sole persistent source, including permissions and sticker references.
 * No request is forwarded to a network client.
 */
class V2ChatSession(
    private val actor:Int, private val room:Int, private val spoken:String,
    private val save:(V2Workspace.()->V2Workspace)->Boolean,
    private val clock:()->Long,
    private val translateLocal:(String,String,(String?)->Unit)->Unit = { _,_,done -> done(null) }
) {
    private val base="v2-local://simulation"
    private val group=TalkGroup(base,room.toString(),"","",0,emptyList(),dm=room in -9999..-1)
    private val path="$base/v1/talk/groups/$room"
    private val platform=object:ChatPlatform {
        override fun bases()=listOf(base)
        override fun token(base:String)=if(base==this@V2ChatSession.base) "" else null
        override fun myId(base:String)=actor.toString()
        override fun myName()=actor.toString()
        override fun mySpeak()=spoken
        override fun codeOf(lang:String)=lang.substringBefore('-')
        override fun detect(text:String,done:(String?)->Unit)=done(LangRules.scriptGuess(text))
        override fun translate(text:String,src:String,done:(String?)->Unit)=translateLocal(text,src,done)

        // Local snapshots arrive via receive(). Do not create a second persisted history.
        override fun readMsgs(key:String):String?=null
        override fun writeMsgs(key:String,text:String)=Unit
        override fun deleteMsgs(key:String)=Unit
        override fun readMarks()=emptyMap<String,Int>()
        override fun saveReadMark(key:String,seq:Int)=Unit

        override fun http(method:String,url:String,body:String?,token:String,readMs:Int,done:(Int,String)->Unit) {
            val result=runCatching {
                when {
                    method=="POST" && url=="$path/msg" -> post(TalkProtocol.obj(requireNotNull(body)))
                    method=="POST" && url=="$path/recall" -> {
                        val seq=TalkProtocol.obj(requireNotNull(body)).getValue("seq").jsonPrimitive.int
                        check(save{recall(actor,room,seq)})
                        "{}"
                    }
                    // The workspace change listener pushes the recalled row, not a new sequence.
                    method=="GET" && url.startsWith("$path?after=") -> """{"msgs":[]}"""
                    else -> error("Unsupported local chat operation")
                }
            }
            done(if(result.isSuccess)200 else 409,result.getOrDefault("{}"))
        }
    }
    private val store=ChatStore(platform,TalkText { key,_->key })
    val state get()=store.state
    val key get()=group.key

    private fun post(body:JsonObject):String {
        fun field(name:String)=body[name]?.jsonPrimitive?.content
        val client=requireNotNull(field("client"))
        val sticker=when(field("kind")){
            "text" -> null
            "sticker" -> Json.decodeFromString(V2Sticker.serializer(),requireNotNull(field("sticker")))
            else -> error("Unsupported message")
        }
        var seq=0
        check(save{
            val nextState=send(actor,room,field("text").orEmpty(),sticker,body["re"]?.jsonPrimitive?.int,
                clock(),field("lang").orEmpty(),client)
            seq=nextState.chat(actor,room).single{it.author==actor && it.client==client}.id
            nextState
        })
        return buildJsonObject{put("seq",seq)}.toString()
    }

    fun receive(workspace:V2Workspace) {
        val rows=workspace.chat(actor,room).takeLast(ChatStore.KEEP).map { m ->
            val kind=when{m.recalled->"recalled";m.imageId!=null->"photo";m.sticker!=null->"sticker";else->"text"}
            TalkMsg(m.id,m.author.toString(),"",m.language,kind,m.sentAt,
                text=m.text.takeIf{kind=="text"},sticker=m.sticker?.label,client=m.client,re=m.reply)
        }
        store.receiveLocal(group,rows)
    }

    suspend fun sendMessage(client:String,text:String,sticker:V2Sticker?=null,reply:Int?=null):Int {
        val content=if(sticker==null)text.trim() else Json.encodeToString(V2Sticker.serializer(),sticker)
        return store.sendQueued(group,if(sticker==null)"text" else "sticker",content,client,reply,null)
    }

    // Image bytes stay in the app-private simulation directory, never in the text transport.
    fun attachPhoto(id:String,reply:Int?):Boolean =
        save{send(actor,room,"",reply=reply,sentAt=clock(),client="photo:$id",imageId=id)}

    suspend fun recallMessage(seq:Int)=store.recall(group,seq,null)
    fun close()=store.disposeLocal()
}
