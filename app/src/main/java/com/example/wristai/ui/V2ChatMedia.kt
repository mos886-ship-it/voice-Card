package com.example.wristai.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.wristai.FoodPhotos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private fun photoFile(context:Context,id:String):File {
    require(id.matches(Regex("[a-f0-9]{32}")))
    return File(context.filesDir,"simulation-chat/$id.jpg")
}

internal suspend fun importChatPhoto(context:Context,uri:Uri):String?=withContext(Dispatchers.IO){
    val id=UUID.randomUUID().toString().replace("-","")
    val file=photoFile(context,id)
    file.parentFile?.mkdirs()
    FoodPhotos.encode(context,uri,file)?.let{id}
}

@Composable internal fun RoomPhoto(id:String,expanded:Boolean=false){
    val context=LocalContext.current
    val photo by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,id,expanded){
        value=withContext(Dispatchers.IO){
            runCatching{
                BitmapFactory.decodeFile(photoFile(context,id).path,BitmapFactory.Options().apply{
                    inSampleSize=if(expanded)1 else 2
                })?.asImageBitmap()
            }.getOrNull()
        }
    }
    photo?.let{Image(it,"照片".tr,if(expanded)Modifier.fillMaxWidth() else Modifier.sizeIn(maxWidth=210.dp,maxHeight=220.dp))}
        ?: Label("📷")
}

@Composable internal fun rememberRoomDictation(language:String,result:(String)->Unit,error:(String)->Unit):Pair<Boolean,()->Unit>{
    val context=LocalContext.current
    var active by remember{mutableStateOf<SpeechRecognizer?>(null)}
    val onResult by rememberUpdatedState(result)
    val onError by rememberUpdatedState(error)
    fun stop(){active?.destroy();active=null}
    DisposableEffect(Unit){onDispose{stop()}}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){allowed->
        if(!allowed)onError("沒有麥克風權限")
        else if(Build.VERSION.SDK_INT>=31)runCatching{
            val recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            active=recognizer
            recognizer.setRecognitionListener(object:RecognitionListener{
                override fun onResults(results:Bundle?){
                    if(active!==recognizer)return
                    val words=results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    stop()
                    if(words.isNullOrBlank())onError("語音辨識失敗") else onResult(words)
                }
                override fun onError(code:Int){
                    if(active===recognizer){stop();onError("語音辨識失敗")}
                }
                override fun onReadyForSpeech(params:Bundle?)=Unit
                override fun onBeginningOfSpeech()=Unit
                override fun onRmsChanged(rmsdB:Float)=Unit
                override fun onBufferReceived(buffer:ByteArray?)=Unit
                override fun onEndOfSpeech()=Unit
                override fun onPartialResults(partialResults:Bundle?)=Unit
                override fun onEvent(eventType:Int,params:Bundle?)=Unit
            })
            recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,language)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true))
        }.onFailure{stop();onError("手機不支援離線語音輸入")}
    }
    return (active!=null) to {
        when{
            active!=null->active?.stopListening()
            Build.VERSION.SDK_INT<31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)->onError("手機不支援離線語音輸入")
            else->permission.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }
}
