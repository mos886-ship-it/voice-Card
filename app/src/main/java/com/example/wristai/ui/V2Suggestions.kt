package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.dp
import com.example.voiceai.talkcore.V2Workspace
import com.example.wristai.R
import org.json.JSONArray

private val types=listOf("all","confirm","life","group")

@Composable internal fun SheetCard(border:Color=Paper.line,bg:Color=Paper.card,modifier:Modifier=Modifier,
                                   content:@Composable ColumnScope.()->Unit) {
    val shape=Paper.round(18.dp)
    Column(modifier.fillMaxWidth().shadow(2.dp,shape).background(bg,shape).border(1.14.dp,border,shape)
        .padding(horizontal=16.dp,vertical=15.6.dp),content=content)
}

@Composable internal fun PaperPill(label:String,on:Boolean=false,small:Boolean=false,click:()->Unit) {
    Box(Modifier.heightIn(min=if(small)36.dp else 40.dp)
        .background(if(on)Paper.sel else Paper.card,Paper.pill)
        .border(1.14.dp,if(on)Paper.sel else Paper.darkLine,Paper.pill)
        .touch(label,click).padding(horizontal=if(small)13.dp else 16.dp,vertical=if(small)7.dp else 9.dp),
        contentAlignment=Alignment.Center) {
        Label(label,14.4f,if(on)Paper.onSel else Paper.second,700,20f)
    }
}

@Composable private fun Reason(text:String) {
    Box(Modifier.fillMaxWidth().background(Paper.ground,Paper.round(12.dp)).drawBehind {
        val u=1.dp.toPx()
        drawRoundRect(Paper.darkLine,cornerRadius=CornerRadius(12*u),
            style=Stroke(u,pathEffect=PathEffect.dashPathEffect(floatArrayOf(2*u,1.5f*u))))
    }.padding(horizontal=12.dp,vertical=9.9.dp)) {
        Label(text,13.44f,Paper.muted,400,22.0f)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun SuggestionsBody(state:V2Workspace,actor:Int,save:V2Save,open:(String)->Unit) {
    val context=LocalContext.current
    val cards=remember { context.resources.openRawResource(R.raw.v2_suggestions).bufferedReader().use { JSONArray(it.readText()) } }
    var filter by rememberSaveable {mutableIntStateOf(0)}
    val remaining=state.remaining(actor)
    val choices=state.suggestions[actor].orEmpty()
    Column(Modifier.fillMaxSize().testTag("suggestBody").verticalScroll(rememberScrollState())
        .padding(start=18.dp,end=18.dp,top=16.dp,bottom=18.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Label("💡 大D建議",21.6f,line=35.64f,modifier=Modifier.weight(1f),serif=true)
            PaperPill("☀︎ 今天",small=true) {open("today")}
            if(remaining>0) CountDot(remaining,24,false)
        }
        PersonalSuggestions(open)
        Spacer(Modifier.height(14.dp))
        Label("大D 主動整理好、等你點頭的事都在這一欄。每則都寫明從哪裡來、為什麼建議；你不確認，大D 不會自己對外發送或公開。",
            14.72f,Paper.muted,400,24.29f)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("全部","要你確認","生活建議","群組秘書").forEachIndexed { i,label ->
                PaperPill(label,filter==i) {filter=i}
            }
        }
        Spacer(Modifier.height(12.dp))
        WatchSuggestCard(open)                                                            // 手錶已配對、還沒裝大D：一張卡（7 天後再提醒、最多 2 次）
        for(index in 0 until cards.length()) {
            val c=cards.getJSONObject(index)
            val type=types.indexOf(c.getString("kind"))
            if(filter!=0 && filter!=type) continue
            val border=listOf(Paper.redFrame,Paper.blueFrame,Paper.greenFrame)[type-1]
            val bg=listOf(tint(Color(0xFFFFFBF7)),tint(Color(0xFFF8FCFE)),tint(Color(0xFFF8FCF9)))[type-1]
            val accent=if(index==6) tint(Color(0xFF7A5A06)) else listOf(Paper.red,Paper.blue,Paper.green)[type-1]
            val pale=if(index==6) tint(Color(0xFFF1E2BC)) else listOf(tint(Color(0xFFF9E4E2)),tint(Color(0xFFE1F0F5)),tint(Color(0xFFE2F0E8)))[type-1]
            val done=state.resolved(actor,index)
            Spacer(Modifier.height(11.65.dp))
            SheetCard(border,bg,Modifier.alpha(if(done).72f else 1f).testTag("suggestCard$index")) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                    Label(c.getString("tag"),12f,accent,900,19.8f,
                        Modifier.background(pale,CircleShape).padding(horizontal=9.dp,vertical=2.dp))
                    Label(c.getString("time"),12.8f,Paper.muted,400,21.12f)
                }
                Spacer(Modifier.height(8.dp))
                Label(c.getString("title"),line=26.4f)
                Spacer(Modifier.height(6.dp))
                Label(c.getString("body"),14.4f,Paper.muted,400,23.76f,spacing=if(index==4) .023f else .012f)
                Spacer(Modifier.height(8.dp))
                Reason(c.getString("why"))
                Spacer(Modifier.height(12.dp))
                val options=c.getJSONArray("options")
                if(done) {
                    Label(options.getJSONObject(choices.getValue(index)).getString("result"),14.72f,Paper.green,900,24.29f)
                } else FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp),
                    verticalArrangement=Arrangement.spacedBy(9.dp),maxItemsInEachRow=2) {
                    for(i in 0 until options.length()) {
                        val option=options.getJSONObject(i)
                        val later=index==1 && i==3 && choices[index]==3
                        val label=if(later) "✓ 好，截止前 3 小時再提醒你一次" else option.getString("label")
                        val shape=Paper.round(12.dp)
                        Box(Modifier.weight(1f).heightIn(min=46.dp).background(if(i==0) Paper.gold else Paper.ground,shape)
                            .border(1.14.dp,if(i==0) Paper.gold else Paper.darkLine,shape)
                            .touch("suggest-$index-$i") {
                                if(option.getString("result")=="watch") open("watch")
                                else if(!later) save {chooseSuggestion(actor,index,i)}
                            }.padding(12.dp),contentAlignment=Alignment.Center) {
                            Label(label,13.33f,if(i==0) Paper.card else Paper.second,900,19f)
                        }
                    }
                }
            }
        }
        if(remaining==0) {
            Spacer(Modifier.height(12.dp))
            SheetCard {
                Label("都處理完了 🎉")
                Label("新的建議會先進這一欄；重要的才即時提醒，一般的等每日摘要，不吵你。",14.4f,Paper.muted,400,23.76f)
            }
        }
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Label("建議怎麼來、怎麼關",line=26.4f)
            Spacer(Modifier.height(6.dp))
            Label("大D 只用你授權的資料：你的記錄、你加入的群組。生活建議、群組秘書、佈告欄編輯三類都能在「我的」逐類關閉；對外發送、提醒全群、公開資料，永遠要你確認。",
                14.4f,Paper.muted,400,23.76f)
        }
    }
}
