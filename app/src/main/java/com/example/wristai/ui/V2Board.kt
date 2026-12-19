package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.wristai.R
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.V2Workspace

private val wood get()=tint(Color(0xFF7C4A21))
private val trim get()=tint(Color(0xFFA9713A))
private val brown get()=tint(Color(0xFF3E2712))
private val note get()=tint(Color(0xFFFFFDF4))

private fun Modifier.cork()=shadow(7.dp,Paper.round(20.dp),clip=false).drawBehind {
    val u=1.dp.toPx()
    drawRoundRect(wood,cornerRadius=CornerRadius(20*u))
    val inset=Offset(7*u,7*u)
    val inner=Size(size.width-14*u,size.height-14*u)
    drawRoundRect(tint(Color(0xFFE3B878)),inset,inner,CornerRadius(13*u))
    fun dots(firstX:Float,firstY:Float,step:Float,r:Float,color:Color) {
        val pts=mutableListOf<Offset>()
        var x=firstX*u
        while(x<size.width-8*u) {
            var y=firstY*u
            while(y<size.height-9*u) {pts+=Offset(x,y); y+=step*u}
            x+=step*u
        }
        drawPoints(pts,PointMode.Points,color,r*u*2,StrokeCap.Round)
    }
    dots(18f,18f,22f,1.6f,wood.copy(.34f))
    dots(23.5f,9.5f,17f,1.4f,tint(Color(0xFFFFF4D6)).copy(.55f))
    for(v in 1..7) {
        val d=(9+v)*u
        drawRoundRect(wood.copy((8-v)*.012f),Offset(d,d),Size(size.width-2*d,size.height-2*d),
            CornerRadius(10*u),style=Stroke(u))
    }
    drawRoundRect(trim,Offset(8.5f*u,8.5f*u),Size(size.width-17*u,size.height-17*u),
        CornerRadius(11.5f*u),style=Stroke(3*u))
    for(x in listOf(6.5f*u,size.width-6.5f*u)) {
        drawCircle(brown.copy(.38f),6*u,Offset(x,8*u))
        drawCircle(Brush.radialGradient(listOf(tint(Color(0xFFFFF3D6)),Paper.gold),Offset(x-1.6f*u,4.5f*u),6*u),
            5.5f*u,Offset(x,6.5f*u))
    }
}

@Composable private fun BoxScope.Pin(color:Color,pinned:Boolean=false) {
    val d=if(pinned) 17 else 14
    Box(Modifier.align(Alignment.TopCenter).offset(y=(-6).dp).size(d.dp).shadow(3.dp,CircleShape).drawBehind {
        drawCircle(Brush.radialGradient(listOf(Paper.card.copy(.85f),color),
            Offset(size.width*.35f,size.height*.30f),size.width*.47f))
    })
}

@Composable private fun Zone(title:String) {
    Row(Modifier.fillMaxWidth().padding(top=18.dp,start=2.dp,end=2.dp),
        horizontalArrangement=Arrangement.spacedBy(9.dp),verticalAlignment=Alignment.CenterVertically) {
        repeat(2) {i ->
            if(i==1) Label(title,14.72f,brown,900,24.29f)
            Canvas(Modifier.weight(1f).height(2.dp)) {
                drawLine(wood.copy(.6f),Offset.Zero,Offset(size.width,0f),size.height,
                    pathEffect=PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(),2.dp.toPx())))
            }
        }
    }
}

@Composable private fun Tag(label:String,bg:Color,fg:Color,header:Boolean=false,limit:Int=77) {
    Label(label,if(header)12f else 13.12f,fg,900,if(header)19.8f else 18.37f,
        Modifier.then(if(header) Modifier else Modifier.widthIn(max=limit.dp)).background(bg,CircleShape).padding(horizontal=9.dp,vertical=2.dp))
}

@Composable private fun BoardPhoto(text:String,modifier:Modifier,colors:List<Color>,large:Boolean=false) {
    Box(modifier.height(if(large)140.dp else 96.dp)
        .clip(RoundedCornerShape(if(large)14.dp else 12.dp)).drawWithCache {
            // CSS 135deg projects both corners onto a 45-degree gradient axis.
            val center=Offset(size.width/2,size.height/2)
            val delta=Offset((size.width+size.height)/4f,(size.width+size.height)/4f)
            val brush=if(large) Brush.linearGradient(0f to colors[0],.55f to colors[1],1f to colors[2],
                start=center-delta,end=center+delta) else Brush.linearGradient(colors,center-delta,center+delta)
            onDrawBehind {drawRect(brush)}
        }
        .padding(if(large)12.dp else 9.dp),contentAlignment=Alignment.BottomStart) {
        Label(text,if(large)16f else 13.6f,Paper.card,900,if(large)26.4f else 22.44f)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun BoardPost(i:Int,liked:Boolean,toggle:()->Unit,open:(String)->Unit) {
    val edge=listOf(Paper.goldFrame,Paper.blueFrame,Paper.greenFrame,Paper.redFrame)[i]
    val color=listOf(Paper.blue,Paper.gold,Paper.green,Paper.navy)[i]
    val pin=listOf(Paper.red,Paper.blue,Paper.green,Paper.red)[i]
    val labels=listOf("📌 置頂公告","🍜 美食打卡","⛰ 活動照片","投票結果")
    val text=listOf("禮拜日晚上六點半來家裡吃飯，已經 6 個人確認了，還沒回的記得按一下喔。",
        "湯頭熬了一下午，麵條是手工的。熱量沒公開，好吃就好。",
        "上週六的照片整理好了，大D 已自動歸到這次活動。下週集合改 7:30，記得確認。",
        "上一輪三家餐廳投票結束：「老地方熱炒」勝出，已加到大家的今天頁，管理者確認後才貼上來。這一輪投票進行中，結果一樣會貼在這裡。")
    val scope=listOf("🔒 只有家庭群成員看得到","🔒 只有家庭群成員看得到 · 地點有公開","🔒 只有登山團成員看得到","🔒 只有好友群成員看得到")
    val shape=Paper.round(18.dp)
    Spacer(Modifier.height(if(i==0)13.dp else 16.dp))
    Box(Modifier.fillMaxWidth().rotate(when(i){0->0f;2->.35f;else->-.35f}).testTag("post$i")) {
        Column(Modifier.fillMaxWidth().shadow(5.dp,shape).background(if(i==0)tint(Color(0xFFFFF9E8)) else Paper.card,shape)
            .border(if(i==0)2.3.dp else 1.9.dp,edge,shape).padding(if(i==0)17.3.dp else 16.7.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(44.dp).background(color,Paper.round(14.dp)),contentAlignment=Alignment.Center) {
                    Label(listOf("媽","D","山","🤖")[i],16.8f,Paper.card,900)
                }
                Column(Modifier.weight(1f).padding(end=10.dp)) {
                    Label(listOf("媽媽","Dylan","阿哲","大D 整理")[i],line=21.6f)
                    Label(listOf("我們這一家 · 10 分鐘前","我們這一家 · 1 小時前","週六登山團 · 昨天","老朋友聚餐 · 上個月")[i],
                        13.12f,Paper.muted,400,18.25f)
                }
                Tag(labels[i],listOf(tint(Color(0xFFF1E2BC)),tint(Color(0xFFF9E4E2)),tint(Color(0xFFE2F0E8)),Paper.navy)[i],
                    listOf(tint(Color(0xFF7A5A06)),Paper.red,Paper.green,Paper.card)[i],limit=listOf(77,80,86,71)[i])
            }
            if(i==1) {
                Spacer(Modifier.height(9.55.dp))
                BoardPhoto("🍜 阿嬤的牛肉麵",Modifier.fillMaxWidth(),
                    listOf(tint(Color(0xFFE8A33D)),Paper.red,tint(Color(0xFF7A3B2E))),true)
            }
            if(i==2) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    BoardPhoto("擎天崗草原",Modifier.weight(1.4f),listOf(Paper.green,Paper.blue))
                    BoardPhoto("全員合照",Modifier.weight(1f),listOf(tint(Color(0xFF2A9BC4)),tint(Color(0xFF7FB069))))
                }
            }
            Spacer(Modifier.height(10.dp))
            Label(text[i],14.4f,Paper.second,400,23.6f,spacing=.012f)
            Spacer(Modifier.height(11.6.dp))
            val n=listOf(6,12,9,7)[i]
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf(if(liked)"♥ "+(n+1) else "♡ $n","💬 留言 ".tr+listOf(3,5,4,2)[i],"進活動團 ›").forEachIndexed { j,title ->
                    val on=j==0 && liked
                    Box(Modifier.heightIn(min=40.dp).background(if(on) tint(Color(0xFFF9E4E2)) else Paper.ground,CircleShape)
                        .border(1.14.dp,if(on) Paper.red else Paper.line,CircleShape)
                        .touch("post-$i-$j") {
                            when(j) { 0 -> toggle();1 -> open("chats");else -> open(if(i<2)"group" else "groups") }
                        }.padding(horizontal=15.dp,vertical=8.5.dp),contentAlignment=Alignment.Center) {
                        Label(title,14.4f,if(on)Paper.red else Paper.second,800,20f)
                    }
                }
            }
            Spacer(Modifier.height(8.6.dp))
            Label(scope[i],12.8f,Paper.muted,400,21.12f)
        }
        Pin(pin,i==0)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun BulletinBody(state:V2Workspace,actor:Int,save:V2Save,open:(String)->Unit) {
    var filter by rememberSaveable {mutableIntStateOf(0)}
    Column(Modifier.fillMaxSize().testTag("bulletinBody").verticalScroll(rememberScrollState())
        .padding(start=18.dp,end=18.dp,top=12.dp,bottom=18.dp)) {
        Column(Modifier.fillMaxWidth().cork().padding(horizontal=19.dp,vertical=23.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Bird(R.raw.v2_bulletin_board,46f)
                Label("佈告欄",22.08f,brown,700,36.43f,Modifier.weight(1f),serif=true)
                Tag("群組成員可見",tint(Color(0xFFE1F0F5)),Paper.blue,true)
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.padding(horizontal=2.dp).rotate(-.4f)) {
                val shape=Paper.round(6.dp)
                Label("大家分享都貼在這裡。不是公開牆——每個群組有自己的佈告欄，只有成員看得到；這一頁彙整你加入的群組。",
                    14.4f,Paper.second,400,23.04f,Modifier.fillMaxWidth().shadow(4.dp,shape).background(note,shape)
                        .border(1.14.dp,Paper.line,shape).padding(horizontal=14.dp,vertical=12.dp),spacing=.016f)
                Pin(Paper.red)
            }
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf("全部群組","我們這一家","登山團","老朋友","👥 我的群組 ›").forEachIndexed { i,title ->
                    val on=filter==i
                    Box(Modifier.heightIn(min=40.dp).background(if(on)Paper.navy else note,CircleShape)
                        .border(1.14.dp,if(on) Paper.navy else trim,CircleShape)
                        .touch(title) {if(i==4) open("groups") else filter=i}
                        .padding(horizontal=16.dp,vertical=9.dp),contentAlignment=Alignment.Center) {
                        Label(title,14.4f,if(on)Paper.card else tint(Color(0xFF4A2F14)),700,20f)
                    }
                }
            }
            if (filter == 0) {
                state.groups.filter { actor in it.members }.flatMap { group ->
                    state.groupPosts[group.id].orEmpty().map { group.name to it }
                }.sortedWith(compareByDescending<Pair<String, com.example.voiceai.talkcore.V2Post>> { it.second.pinned }
                    .thenByDescending { it.second.at }).forEach { (name, post) ->
                    DCard {
                        DH4(name)
                        DP(post.text)
                        LocalBoardPhotos(post.photos)
                    }
                }
            }
            Zone("📌 置頂公告區")
            for(i in 0..3) {
                if(i==1) Zone("大家的貼文")
                if(filter==0 || filter==maxOf(1,i))
                    BoardPost(i,i in state.likes[actor].orEmpty(),{save {like(actor,i)}},open)
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().heightIn(min=56.dp).background(Paper.gold,Paper.round(16.dp))
                .touch("＋ 貼上佈告欄") {open("food")},contentAlignment=Alignment.Center) {
                Label("＋ 貼上佈告欄",16.32f,Paper.card,900)
            }
            Spacer(Modifier.height(12.dp))
            Label("貼之前先選群組與公開範圍；想讓群外朋友看，再送 LINE。",14.08f,tint(Color(0xFF4A2F14)),700,23.23f,
                Modifier.padding(horizontal=4.dp),align=TextAlign.Center)
        }
    }
}
