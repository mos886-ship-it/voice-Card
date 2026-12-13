package com.example.wristai.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.*
import com.example.wristai.StickerDrafts
import java.io.File

@Composable private fun StickerImage(file:File?,label:String) {
    val image=remember(file) { file?.let {
        BitmapFactory.decodeFile(File(it.parentFile,it.nameWithoutExtension+"-thumb.png").path)?.asImageBitmap()
    } }
    if(image!=null) Image(image,label,Modifier.size(96.dp)) else Note("[$label]")
}

@Composable internal fun V2Chat(state:V2Workspace,actor:Int,group:V2Group,save:V2Save,launch:()->Unit) {
    val context=LocalContext.current
    val packs=remember {StickerDrafts.list(context)}
    val history=state.chat(actor,group.id)
    var text by rememberSaveable {mutableStateOf("")}
    var reply by rememberSaveable {mutableStateOf<Int?>(null)}
    var stickers by rememberSaveable {mutableStateOf(false)}
    var legacy by rememberSaveable {mutableStateOf(false)}
    Head(group.name)
    if(group.anyoneHosts || group.owner==actor) Act("發起活動",click=launch)
    Panel {
        reply?.let { id ->
            Note("↳ "+history.firstOrNull {it.id==id}?.text.orEmpty())
            Act("取消回覆") {reply=null}
        }
        Input("訊息",text) {text=it}
        if(text.isNotBlank()) Act("傳送",true) {
            if(save {send(actor,group.id,text,reply=reply)}) {text="";reply=null}
        }
        Toggle("顯示貼圖",stickers) {stickers=!stickers}
        if(stickers) {
            val active=packs.filter {it.id in state.enabled[actor].orEmpty()}
            if(active.isEmpty()) Note("請到使用者頁啟用貼圖".tr)
            active.forEach { pack ->
                Head(pack.title)
                pack.images.forEachIndexed { i,file ->
                    StickerImage(file,pack.labels[i])
                    Act(pack.labels[i]) {
                        if(save {send(actor,group.id,"",V2Sticker(pack.id,file.name,pack.labels[i]),reply)}) {
                            reply=null;stickers=false
                        }
                    }
                }
            }
        }
        Toggle("舊版文字預覽",legacy) {legacy=!legacy}
    }
    history.asReversed().forEach { msg ->
        Panel {
            Head(people[msg.author])
            if(msg.recalled) Note("已收回".tr) else {
                msg.reply?.let { id ->
                    val parent=history.first {it.id==id}
                    Note("↳ "+if(parent.recalled) "已收回".tr else parent.text)
                }
                val sticker=msg.sticker
                if(sticker==null || legacy) Note(msg.text)
                else StickerImage(packs.find {it.id==sticker.draft}?.images?.find {it.name==sticker.file},sticker.label)
                Act("回覆") {reply=msg.id}
                if(msg.author==actor) Act("收回") {
                    if(save {recall(actor,group.id,msg.id)} && reply==msg.id) reply=null
                }
            }
        }
    }
}
