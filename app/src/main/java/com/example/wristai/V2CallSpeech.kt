package com.example.wristai

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.speech.SpeechRecognizer
import com.example.voiceai.talkcore.*
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class CallText(val speaker:Int,val original:String,val translated:String?,val partial:Boolean,val unavailable:Boolean=false)

// A test peer supplies PCM16 mono chunks in real time. No device capture or network fallback.
internal data class V2SyntheticAudio(val room:Int,val speaker:Int,val source:String,val chunks:Flow<ByteArray>)

internal fun recognitionText(text:String)=Bundle().apply {
    putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION,arrayListOf(text))
}

internal suspend fun runCallCaptions(context:Context,call:V2SimCall,roster:List<Int>,lang:String,
    audio:V2SyntheticAudio?,show:(CallText?)->Unit){
    if(!call.captions || roster.size<2)return
    if(audio!=null && audio.room==call.room && audio.speaker in roster.drop(1)){
        recognize(context,audio.speaker,audio.source,lang,audio,null,show)
        return
    }
    while(currentCoroutineContext().isActive){
        val now=SystemClock.elapsedRealtime()
        val cue=call.captionAt(now,roster) ?: return
        val remaining=5000L-(now-call.started).coerceAtLeast(0)%5000
        withTimeoutOrNull(remaining){
            recognize(context,cue.speaker,cue.source,lang,null,cue,show)
        }
    }
}

private suspend fun recognize(context:Context,speaker:Int,source:String,lang:String,
    audio:V2SyntheticAudio?,cue:V2CallCaption?,show:(CallText?)->Unit)=coroutineScope {
    val target=if(lang=="zh" && source in listOf("nan-TW","hak-TW"))"zh"
        else LiveCaptions.defaultTarget(source,lang)
    val unavailable=CallText(speaker,"",null,false,unavailable=true)
    val engine=CaptionEngine(true)
    val gate=TalkCaptionGate()
    val src=TranslateLangs.mlkitOf(source)
    val translator=if(audio!=null && src!=null && src!=target)runCatching {
        Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(target).build())
    }.getOrNull() else null
    try{
        if(!engine.startSimulation(context,source,target,pcm=audio!=null)){
            show(unavailable)
            return@coroutineScope
        }
        launch(start=CoroutineStart.UNDISPATCHED){
            engine.state.map{it.lines.lastOrNull()}.filterNotNull().distinctUntilChanged()
                .filter{gate.accept(it.id,it.original,it.partial,SystemClock.elapsedRealtime())}
                .collectLatest{line->
                    val fixed=cue?.takeIf{it.original==line.original}?.translation(target)
                    val text=CallText(speaker,line.original,fixed,line.partial)
                    show(text)
                    if(translator!=null){
                        val result=try{translateInstalledCaption(context,translator,line.original,target)}
                        catch(cancel:CancellationException){throw cancel}
                        catch(_:Exception){null}
                        if(result!=null)show(text.copy(translated=result))
                    }
                }
        }
        if(audio==null){
            val listener=checkNotNull(engine.simulatedListener)
            val text=checkNotNull(cue).original
            listener.onPartialResults(recognitionText(text.take(2)))
            delay(250)
            listener.onResults(recognitionText(text))
        }else{
            launch{
                audio.chunks.collect{chunk->
                    if(chunk.isNotEmpty() && chunk.size%2==0)
                        engine.feed(chunk,chunk.size,LiveCaptions.Input.REMOTE_TALK)
                }
            }
            engine.state.first{!it.running}
            coroutineContext.cancelChildren()
            show(unavailable)
            return@coroutineScope
        }
        awaitCancellation()
    }finally{
        engine.disposeSimulation()
        translator?.close()
    }
}
