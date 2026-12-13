package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.*

@Composable internal fun BackPill(label:String,back:()->Unit) {
    Box(Modifier.heightIn(min=40.dp).background(Color.White,CircleShape).border(1.14.dp,Paper.darkLine,CircleShape)
        .touch(label,back).padding(horizontal=14.dp),contentAlignment=Alignment.Center) {
        Label(label,14.08f,Paper.second,900,20f)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun InitiateBody(group:V2Group?,draft:V2LaunchDraft?,back:()->Unit,submit:(V2LaunchDraft,Boolean)->Boolean) {
    val first=draft?.sample ?: group?.pinnedTemplates?.minOrNull()?.let {listOf(0,1,2,3,6,5)[it]} ?: 0
    var sample by rememberSaveable {mutableIntStateOf(first)}
    val item=activitySamples[sample]
    var modules by rememberSaveable {mutableStateOf(draft?.modules ?: item.defaults)}
    var time by rememberSaveable {mutableIntStateOf(draft?.time ?: 0)}
    var scope by rememberSaveable {mutableIntStateOf(draft?.scope ?: 0)}
    var showTime by rememberSaveable {mutableStateOf(false)}
    var saved by rememberSaveable {mutableStateOf(false)}
    Column(Modifier.fillMaxSize().testTag("initiateBody").verticalScroll(rememberScrollState())
        .padding(horizontal=18.dp).padding(top=10.dp,bottom=18.dp)) {
        Row(Modifier.padding(top=6.dp,bottom=14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            BackPill("‹ 群組首頁",back)
            Label("發起活動",21.6f,line=35.64f,serif=true,modifier=Modifier.weight(1f))
            PaperTag(group?.name?:"我們這一家")
        }
        Label("第一步：選活動樣本。樣本只是帶入預設模組與提醒節奏，發布前都能增減；任何群組都能發起任何活動。從已完成活動再發起時，樣本與模組已先複製好，你只要換新日期、確認邀請名單。",
            14.72f,Paper.muted,400,24.288f,strong=listOf("活動樣本"))
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            activitySamples.indices.chunked(2).forEach {row->
                Row(Modifier.height(IntrinsicSize.Max),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    row.forEach { i->
                        val option=activitySamples[i]
                        val on=sample==i
                        val shape=RoundedCornerShape(16.dp)
                        Column(Modifier.weight(1f).fillMaxHeight().heightIn(min=76.dp)
                            .background(if(on)Paper.cream else Color.White,shape)
                            .border(if(on)1.9.dp else 1.14.dp,if(on)Paper.gold else Paper.line,shape)
                            .touch(option.title){sample=i;modules=option.defaults;saved=false}
                            .padding(horizontal=if(on)14.dp else 13.dp,vertical=if(on)16.dp else 15.1.dp),
                            verticalArrangement=Arrangement.Center) {
                            Label(option.title,13.33f,line=19.2f)
                            Label(option.sub,13.12f,Paper.muted,400,19.2f,modifier=Modifier.padding(end=if(i==6)6.dp else 0.dp))
                        }
                    }
                    if(row.size==1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Label(item.name,line=26.4f,modifier=Modifier.weight(1f))
                PaperTag("可增減",true)
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                item.modules.forEachIndexed {i,text->
                    val on=i in modules
                    Box(Modifier.heightIn(min=42.dp).background(if(on)Paper.green else Color.White,CircleShape)
                        .border(1.14.dp,if(on)Paper.green else Paper.darkLine,CircleShape)
                        .touch(text){modules=if(on)modules-i else modules+i;saved=false}.padding(horizontal=16.65.dp),
                        contentAlignment=Alignment.Center) {
                        Label((if(on)"✓ " else "")+text.tr,14.4f,if(on)Color.White else Paper.second,800,20f)
                    }
                }
            }
            ChoiceStatus("已開啟 ".tr+modules.size+"／"+item.modules.size+" 個模組。".tr+item.note.tr)
        }
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Label("必填只有三件事",line=26.4f)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal=2.dp,vertical=9.dp)) {
                Label("標題",14.88f,line=24.55f,modifier=Modifier.weight(1f))
                Label(item.example,14.88f,Paper.muted,400,24.55f)
            }
            Hairline()
            Spacer(Modifier.height(10.dp))
            Label("時間",15.2f,line=25.08f)
            Spacer(Modifier.height(6.dp))
            GroupPills(listOf("已定時間","時間待定 → 先投票"),time){time=it;showTime=true;saved=false}
            Spacer(Modifier.height(10.dp))
            Label("邀請誰",15.2f,line=25.08f)
            Spacer(Modifier.height(6.dp))
            GroupPills(listOf(if(group==null)"全群 7 人" else "全群".tr+" "+group.members.size,"指定成員","可帶朋友"),scope){scope=it;showTime=false;saved=false}
            ChoiceStatus(when {
                showTime && time==0 -> "時間已定：發布後直接進大家的今天頁與建議欄確認出席。"
                showTime -> "時間未定：大D 自動開時間投票，結果出來你按確認才正式發布，不用先猜大家哪天有空。"
                scope==1 -> "只邀指定成員：沒被邀的人看不到這場活動，適合小聚或陪診。"
                scope==2 -> "可帶朋友：朋友用 LINE 連結以訪客參加，只看這場活動、不進群組、看不到佈告欄。"
                group!=null -> "全群".tr+" "+group.members.size
                else -> "邀請全群 7 人：每人建議欄一張確認卡，不推播洗版。"
            })
            BodyNote("地點、名額、費用可以後補——沒填的欄位大D 在建議欄私下追你，不擋發布。最低成行人數可設：達標自動成行，截止未達先問你照辦或取消，不自動取消。",9f)
        }
        Spacer(Modifier.height(12.dp))
        SheetCard {
            Label("發布後怎麼通知",line=26.4f)
            BodyNote("只進每位受邀者的建議欄＋群組佈告欄一張活動卡，不推播全群；截止前只私下提醒未回的人。緊急活動才可勾「即時推播」，要你再確認一次。也可以從對話說一句「週六去爬七星山」、投票結果、或舊活動「再約一次」進來——入口不同，進的都是這一張確認頁。",strong=listOf("建議欄","不推播全群"))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            listOf("先存草稿","發布活動").forEachIndexed {i,label->
                val shape=RoundedCornerShape(12.dp)
                Box(Modifier.weight(1f).heightIn(min=46.dp).background(if(i==0)Paper.ground else Paper.gold,shape)
                    .border(1.14.dp,if(i==0)Paper.darkLine else Paper.gold,shape)
                    .touch(label){saved=submit(V2LaunchDraft.of(sample,modules,time,scope),i==1)},contentAlignment=Alignment.Center) {
                    Label(label,13.33f,if(i==0)Paper.second else Color.White,900)
                }
            }
        }
        if(saved) ChoiceStatus("📝 已存草稿：只有你看得到，群組裡還沒有任何通知；改好再發布。")
        else Spacer(Modifier.height(12.dp))
    }
}
