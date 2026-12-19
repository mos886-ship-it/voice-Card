package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.*
import kotlinx.coroutines.delay
import kotlin.math.*
import androidx.compose.ui.draw.clip
import com.example.voiceai.talkcore.V2Workspace
import androidx.compose.runtime.saveable.rememberSaveable

/** talkcore 的 DinnerPreview 把排行拆成兩個清單給 Swift；這頁照舊用 (菜, 票數)。 */
private val DinnerPreview.tally get()=tallyDishes.zip(tallyCounts)

internal val cocoa get()=tintNight(Color(0xFF2A1A10))
internal val coffee get()=tintNight(Color(0xFF1E1209))
internal val toast get()=tintNight(Color(0xFF4A2E1B))
internal val chestnut get()=tintNight(Color(0xFF5A3A22))
internal val tan get()=tintNight(Color(0xFFC4A58C))
internal val sand get()=tintNight(Color(0xFFF0DCC4))
internal val biscuit get()=tintNight(Color(0xFFA9825F))
private val notes=listOf("招牌 · 可做不辣版","清淡 · 長輩友善","蒜泥另外放","素食可吃 · 不加蝦醬")

@Composable internal fun DinnerCard(min:Int,mod:Modifier=Modifier,pad:Int=16,content:@Composable ColumnScope.()->Unit){
    val shape=RoundedCornerShape(if(pad==14)16.dp else 18.dp)
    Column(mod.fillMaxWidth().heightIn(min=min.dp).background(cocoa,shape).border(1.14.dp,toast,shape)
        .padding(horizontal=pad.dp).padding(top=pad.dp),content=content)
}
@Composable internal fun DinnerTitle(title:String,sub:String){
    Row(verticalAlignment=Alignment.CenterVertically){
        Ink(title,16f,line=27f,mod=Modifier.weight(1f))
        Ink(sub,12f,biscuit,800,20f)
    }
}
@Composable internal fun DinnerNote(text:String,status:Boolean=false){
    Ink(text,if(status)14.4f else 12.9f,if(status)tintNight(Color(0xFF9FD8B4)) else tan,if(status)800 else 400,if(status)23f else 21f,
        Modifier.padding(horizontal=2.dp))
}
@Composable internal fun DinnerButton(label:String,sub:String="",gold:Boolean=true,mod:Modifier=Modifier,action:()->Unit){
    val shape=Paper.round(15.dp)
    val color=if(gold)tintNight(Color(0xFF291703)) else sand
    Column(mod.fillMaxWidth().heightIn(min=if(sub.isBlank())48.dp else 66.dp)
        .then(if(gold)Modifier.background(ballGold,shape) else Modifier.background(coffee,shape).border(1.dp,chestnut,shape))
        .touch(label,action).padding(horizontal=6.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
        Ink(label,16f,color,900,21f,center=true)
        if(sub.isNotEmpty())Ink(sub,12.16f,color.copy(.85f),800,16f,center=true)
    }
}

@Composable internal fun DinnerBody(group:Boolean,open:(String)->Unit,state:V2Workspace?=null,
    eventId:Int?=null,actor:Int=0,save:V2Save={false},now:Long=0L){
    if(eventId!=null || state!=null){
        val event=state?.visible(actor)?.firstOrNull{it.id==eventId && it.module=="dinner" && actor in it.audience} ?: return
        key(event.id,actor,group){SavedDinner(state,event,actor,!group,save,now)}
        return
    }
    var raw by rememberSaveable{mutableStateOf(DinnerPreview().state.encode())}
    val d=remember(raw){DinnerPreview(V2Workspace.decode(raw))}
    val data=d.detail
    fun update(next:DinnerPreview){raw=next.state.encode()}
    var vote by rememberSaveable{mutableStateOf("你投了三杯雞；還可以再投一道，結果週四傳給餐廳備料。")}
    var diet by rememberSaveable{mutableStateOf("你目前標記：不吃辣。忌口只給這場聚餐的主辦人與餐廳看，不公開到群組。")}
    var solo by rememberSaveable{mutableStateOf("打卡照片只貼這個群組的佈告欄；想讓群外朋友看，再一鍵送 LINE。")}
    var team by rememberSaveable{mutableStateOf("訂位、忌口、菜單都齊了；週五 18:00 大D 會提醒還沒出門的人，訂位保留到 18:45。")}
    val scroll=key(group){rememberScrollState()}
    Column(Modifier.fillMaxSize().testTag(if(group)"dinnergroupBody" else "dinnerBody").verticalScroll(scroll)
        .background(Brush.verticalGradient(listOf(tintNight(Color(0xFF3A1D0F)),tintNight(Color(0xFF170D07)),tintNight(Color(0xFF1E110A)))))
        .padding(horizontal=16.dp).padding(top=16.dp,bottom=22.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.heightIn(min=40.dp).background(tintNight(Color(0xFF16233C)),CircleShape).border(1.dp,tintNight(Color(0xFF2A3C5E)),CircleShape)
                .touch("‹ 活動詳情"){open("back")}.padding(horizontal=14.dp),contentAlignment=Alignment.Center){
                Ink("‹ 活動詳情",14.08f,ice,900)
            }
            W(9f);Label("🍲 聚餐深度頁",20.8f,snow,700,modifier=Modifier.weight(1f),spacing=.04f,serif=true)
            Ink("訂位已確認",12.48f,tintNight(Color(0xFF86E7C0)),900,21f,Modifier.background(mint.copy(.14f),CircleShape)
                .border(1.dp,mint.copy(.55f),CircleShape).padding(horizontal=12.dp,vertical=5.dp))
        }
        H(8f)
        // Dylan 2026-12-20：深度卡第二列（各種卡星星列）不要顯示了
        H(13f)
        DinnerCard(180,pad=15){
            Ink("老朋友聚餐 · 8 人",15.68f,line=24f)
            H(8f);Ink("週五 12/19 18:30 · 老地方熱炒 包廂 A",12.8f,tan,700,22f)
            H(6f);Ink("保留至 18:45",13.76f,amber,900,23f,Modifier.align(Alignment.End))
            H(8f);Label("訂金 NT$1,000 小芬先付、抵消費；忌口已先傳餐廳：2 人不吃辣、1 人花生過敏、1 人吃素，上菜前店家會再確認。",13.12f,tan,400,21f,Modifier.padding(horizontal=2.dp),strong=listOf("2 人不吃辣、1 人花生過敏、1 人吃素"),strongColor=snow)
        }
        H(13f)
        if(group){
            DinnerGroup(d,team){team=it}
        }else{
            DinnerCard(417){
                DinnerTitle("🗳 我的點餐投票","每人可投 2 道 · 週四截止")
                val tally=d.tally.toMap()
                data.dishes.forEachIndexed{i,dish->
                    H(9f)
                    val selected=i in d.mine
                    val shape=Paper.round(14.dp)
                    val n=tally.getValue(i)
                    Box(Modifier.fillMaxWidth().heightIn(min=66.5.dp).clip(shape).background(coffee)
                        .border(if(selected)2.dp else 1.dp,if(selected)amber else toast,shape)
                        .touch(dish){
                            val next=d.vote(i)
                            vote=when{
                                next==d->"每人最多投 2 道——先取消一道，再投「%s」。".tr.format(dish.tr)
                                next.mine.isEmpty()->"你還沒投——點上面任一道就好，週四截止前大D 只私下提醒你一次。"
                                else->"你投了：%s（%d／2 道）；結果週四傳給餐廳備料。".tr.format(
                                    next.mine.sorted().joinToString("、"){data.dishes[it].tr},next.mine.size)
                            }
                            update(next)
                        },contentAlignment=Alignment.CenterStart){
                        Box(Modifier.matchParentSize()){Spacer(Modifier.fillMaxHeight().fillMaxWidth(n.toFloat()/d.tally.first().second)
                            .background(tintNight(Color(0xFFE8A33D)).copy(.22f)))}
                        Row(Modifier.padding(horizontal=15.dp),verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f)){
                                Ink((if(selected)"✓ " else "")+dish.tr,15.68f,tintNight(Color(0xFFF6E8D8)),900)
                                Ink(notes[i],12.16f,tan)
                            }
                            Ink("%d 票".tr.format(n),16.8f,amber,900)
                        }
                    }
                }
                H(12f);DinnerNote(vote,true);H(14f)
            }
            H()
            DinnerCard(217){
                DinnerTitle("🚫 我的忌口","點了就同步給主辦人與餐廳")
                H()
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    DinnerPreview.options.forEachIndexed{i,opt->
                        val on=opt in d.restrictions
                        Box(Modifier.heightIn(min=44.dp).background(if(on)Paper.red else coffee,CircleShape)
                            .border(1.dp,if(on)tintNight(Color(0xFFE86A73)) else chestnut,CircleShape).touch(opt){
                                val next=d.toggle(i)
                                update(next)
                                diet=if(next.restrictions.isEmpty())"你目前沒有標記忌口；有需要隨時點上面就好。"
                                    else "你目前標記：%s。已同步給主辦人小芬與餐廳備註，不公開到群組。".tr.format(next.restrictions.joinToString("、"){it.tr})
                            }.padding(horizontal=16.dp),contentAlignment=Alignment.Center){
                            Ink((if(on)"✓ " else "")+opt.tr,14.72f,if(on)snow else tan,900)
                        }
                    }
                }
                H(10f);DinnerNote(diet);H(12f)
            }
            H()
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                repeat(2){i->
                    DinnerCard(180,Modifier.weight(1f),14){
                        Ink(if(i==0)"🧾 我的分帳" else "🔥 這餐熱量估算",14f,tan,900,23f)
                        H(4f)
                        Row(verticalAlignment=Alignment.Bottom){
                            Ink(if(i==0)"NT$"+data.split(8)[5] else "850",27.52f,weight=900,line=36f)
                            if(i==1){W(3f);Ink("大卡",16f,steel,line=30f)}
                        }
                        Label(if(i==1)"依你投的菜估算，AI 估算僅供參考" else if(d.paid)"總額 NT$4,960 ÷ 8 人 · 你已付清" else "總額 NT$4,960 ÷ 8 人 · 你還沒付",12.32f,tan,700,17.6f,Modifier.heightIn(min=35.dp).offset(y=(-3).dp),strong=listOf("AI 估算","還沒付","已付清"),strongColor=sand)
                        H(5.5f)
                        if(i==0)DinnerButton(if(d.paid)"✓ 已付 NT$620" else "我已付給小芬"){
                            update(d.pay());solo="✓ 分帳完成：NT$620 已付給小芬，群組分帳總表同步更新；還沒付的人大D 私下提醒。"
                        }else DinnerButton(if(d.logged)"✓ 已記入飲食" else "記入我的飲食",gold=false){
                            update(d.log());solo="✓ 這餐約 850 大卡已記入你的飲食（AI 估算）；只進你自己的飲食記錄，不分享到群組。"
                        }
                    }
                }
            }
            H()
            DinnerCard(289){
                DinnerTitle("📸 我的美食打卡","貼上老朋友佈告欄")
                H(12f)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(9.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
                    data.photos.forEachIndexed{i,p->
                        val colors=listOf(0xFFE8A33D,0xFF2E7D5B,0xFF2A9BC4,0xFFC62F3B,0xFFB8860B,0xFFE86A73)
                        val end=listOf(0xFFC62F3B,0xFF7DAA63,0xFF17779E,0xFF7A3B2E,0xFF5B4A8A,0xFFB8860B)
                        val k=min(5,i)
                        Column(Modifier.size(98.dp,86.dp).background(Brush.linearGradient(listOf(Color(colors[k]),Color(end[k]))),
                            Paper.round(14.dp)).padding(9.dp),verticalArrangement=Arrangement.Bottom){
                            Ink(p.caption,14f,weight=900)
                            Ink(when(i){0->"你拍的 · 18:52";1->"你拍的 · 19:05";else->"你拍的 · 剛剛"},11.52f,line=16f)
                        }
                    }
                }
                H(12f);DinnerButton("📸 拍照打卡","大D 自動辨識菜名與熱量，確認後才貼佈告欄"){
                    val next=d.photo()
                    if(next!=d){
                        update(next)
                        solo="📸 「%s」打卡完成，已貼上老朋友佈告欄；共 %d 張。".tr.format(next.detail.photos.last().caption.tr,next.detail.photos.size)
                    }
                }
                H(12f);DinnerNote(solo,true);H(12f)
            }
        }
    }
}

@Composable private fun DinnerGroup(d:DinnerPreview,status:String,change:(String)->Unit){
    val data=d.detail
    val colors=listOf(0xFF2E7D5B,0xFF17779E,0xFFC62F3B,0xFF7A5A06,0xFF5B4A8A,0xFFB8860B,0xFF2A9BC4,0xFF8A5A2B)
    val arrivals=listOf("已到店 · 18:12","已到店 · 18:20","已到店 · 18:24","已到店 · 18:26","已到店 · 18:28",
        "約 10 分鐘到","約 15 分鐘到","還沒回覆")
    repeat(4){k->
        if(k>0)H()
        DinnerCard(listOf(346,538,591,566)[k]){
            when(k){
                0->DinnerTitle("🗳 點餐投票結果","7／8 人已投 · 前兩名進菜單")
                1->DinnerTitle("🚫 全員忌口彙整","已傳餐廳備註")
                2->DinnerTitle("📍 到店狀態","5／8 人已到")
                else->{
                    Ink("🧾 分帳總表",16f,line=27f)
                    H(6f)
                    Ink("總額 NT$4,960 · 每人 NT$620 · 已付 %d／8 人".tr.format(data.paid.size),
                        12f,biscuit,800,22f,Modifier.align(Alignment.End))
                }
            }
            val count=if(k==0)4 else 8
            repeat(count){i->
                val id=i+1
                val name=DinnerPreview.names[i]
                val dish=d.tally.getOrNull(i)
                val onMenu=i<2
                val paid=id in data.paid
                val main=if(k==0)data.dishes[requireNotNull(dish).first].tr+(if(onMenu)" · 進菜單".tr else "")
                    else if(id==DinnerPreview.ME)"你（你）" else name
                val sub=when(k){
                    0->notes[requireNotNull(dish).first]
                    1->data.diet[id]?:if(id==DinnerPreview.ME)"無忌口" else "還沒填忌口"
                    2->arrivals[i]
                    else->if(i==0)"NT$620 · 先墊訂金與餐費" else "NT$620"
                }
                val badge=when(k){
                    0->"%d 票".tr.format(requireNotNull(dish).second)
                    1->if(i==7)"待填" else "已彙整"
                    2->if(i<5)"已到" else if(i==7)"未回" else "路上"
                    else->if(paid)"已付" else "未付"
                }
                val shade=when{
                    k in 1..2 && i==7->coral
                    k==0 && !onMenu || k==2 && i>=5 || k==3 && !paid->amber
                    else->mint
                }
                val avatar=if(k==0)if(onMenu)Paper.red else chestnut else Color(colors[i])
                if(i>0)Spacer(Modifier.fillMaxWidth().height(1.dp).background(tintNight(Color(0xFF3A2415))))
                Row(Modifier.heightIn(min=if(i==count-1)51.dp else 60.3.dp).padding(top=if(i==count-1)9.dp else 0.dp),
                    verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.size(36.dp).background(avatar,CircleShape),contentAlignment=Alignment.Center){
                        Ink(if(k==0)id.toString() else name.tr.take(1),14f,weight=900)
                    }
                    W(10f)
                    Column(Modifier.weight(1f)){
                        Ink(main,16f,weight=900,line=22f)
                        Ink(sub,12.32f,tan,700,18f)
                    }
                    Ink(badge,13.12f,if(shade==mint)tintNight(Color(0xFF86E7C0)) else if(shade==coral)tintNight(Color(0xFFFF9B9B)) else amber,
                        900,21f,Modifier.background(shade.copy(.15f),CircleShape).padding(horizontal=11.dp,vertical=5.dp))
                }
            }
            if(k==0 || k==2){
                H(12f)
                DinnerNote(if(k==0)"前兩名直接進菜單；平手大D 請主辦人決定，不自己拍板。"
                    else "位置只在聚餐前後共享，到店自動停止；遲到的人大D 私下問，不在群組催。")
            }
        }
    }
    H(12f)
    Row(horizontalArrangement=Arrangement.spacedBy(9.dp)){
        DinnerButton("🔔 私下提醒未投票","只找還沒投的人",mod=Modifier.weight(1f)){
            change("✓ 已私下提醒俊傑投點餐票（還沒投的人只有他）；其他 7 人完全不收到，群組不點名。")
        }
        DinnerButton("🧾 私下提醒未繳費","不在群組點名",false,Modifier.weight(1f)){
            change(if(d.unpaid.isEmpty())"✓ 全員都繳清了，不用提醒。" else
                "✓ 已私下提醒未繳費的 %s（每人 NT$620 給小芬）；不在群組公開點名。".tr.format(d.unpaid.joinToString("、"){it.tr}))
        }
    }
    H(12f);Ink(status,14.5f,tintNight(Color(0xFF9FD8B4)),800,23f,Modifier.padding(horizontal=2.dp))
}

@Composable private fun SavedDinner(state:V2Workspace,e:V2Event,actor:Int,solo:Boolean,save:V2Save,now:Long){
    val d=state.data(actor,e.id,solo,DinnerModule)
    val active=e.phase!=V2Phase.CANCELLED && e.phase!=V2Phase.DONE
    val editor=active && (solo || actor==e.host)
    val members=state.groups.single{it.id==e.group}.members
    val diners=if(solo) listOf(actor) else e.going.ifEmpty{e.audience.sorted()}.filter{it in members}
    fun send(action:DinnerAction)=save{act(actor,e.id,solo,action,now)}
    @Composable fun field(tag:String,placeholder:String,max:Int,submit:(String)->Boolean){
        var value by rememberSaveable{mutableStateOf("")}
        androidx.compose.foundation.text.BasicTextField(value,{value=it.take(max)},
            Modifier.fillMaxWidth().testTag(tag).padding(vertical=12.dp),
            textStyle=androidx.compose.ui.text.TextStyle(color=snow),cursorBrush=SolidColor(sand),
            decorationBox={ inner -> if(value.isEmpty()) DinnerNote(placeholder);inner() })
        if(value.isNotBlank())DinnerButton("儲存",mod=Modifier.testTag(tag+"Save")){if(submit(value.trim()))value=""}
    }
    Column(Modifier.fillMaxWidth().background(coffee).padding(12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        DinnerCard(0){
            DinnerTitle(e.title,if(d.booking!=null)"訂位已確認" else "")
            DinnerNote(d.booking?.place ?: e.place)
            if(editor && d.booking==null && e.place.isNotBlank() && e.place.length<=160 && diners.size in 1..100)
                field("booking","HH:mm",5){value->
                    val time=runCatching{java.time.LocalTime.parse(value)}.getOrNull()
                    time!=null && send(DinnerAction.Book(e.place,diners.size,
                        java.time.LocalDate.ofEpochDay(e.day).atTime(time).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()))
                }
            d.booking?.let{ DinnerNote(java.time.Instant.ofEpochMilli(it.holdUntil).atZone(java.time.ZoneId.systemDefault()).toLocalTime().toString()) }
            H()
        }
        DinnerCard(0){
            DinnerTitle("🗳 我的點餐投票",d.votes.size.toString()+"／"+diners.size)
            if(editor && d.dishes.isEmpty())field("menu","菜單偏好",819){value->
                val dishes=value.split('、',',','，').map{it.trim()}
                dishes.size in 1..20 && dishes.distinct().size==dishes.size &&
                    dishes.all{it.isNotEmpty() && it.length<=40} && send(DinnerAction.Menu(dishes))
            }
            val mine=d.votes[actor].orEmpty()
            d.tally().forEach{(i,count)->
                val label=(if(i in mine)"✓ " else "")+d.dishes[i]+" · "+count
                if(active && d.voteOpen(now) && (i in mine || mine.size<d.picks))
                    DinnerButton(label,gold=i in mine,mod=Modifier.testTag("dish$i")){
                        send(DinnerAction.Vote(if(i in mine)mine-i else mine+i))
                    }
                else DinnerNote(label)
            }
            H()
        }
        DinnerCard(0){
            DinnerTitle("🚫 我的忌口","")
            d.diet[actor]?.let{DinnerNote(it)}
            if(active)DinnerPreview.options.forEachIndexed{i,opt->
                val items=d.diet[actor]?.split("、").orEmpty()
                DinnerButton(opt,gold=opt in items,mod=Modifier.testTag("diet$i")){
                    val value=(if(opt in items)items-opt else items+opt).joinToString("、")
                    if(value.length<=300)send(DinnerAction.Diet(value))
                }
            }
            H()
        }
        DinnerCard(0){
            DinnerTitle("分帳","NT$"+d.expense)
            diners.forEach{person->
                val label=(if(person in d.paid)"✓ " else "")+people.getOrNull(person).orEmpty().ifBlank{person.toString()}
                if(editor)DinnerButton(label,gold=person in d.paid,mod=Modifier.testTag("paid$person")){
                    send(DinnerAction.Paid(person,person !in d.paid))
                }else DinnerNote(label)
            }
            H()
        }
        DinnerCard(0){
            DinnerTitle("📸 我的美食打卡",d.photos.size.toString())
            d.photos.forEach{DinnerNote(it.caption)}
            if(active && d.photos.size<100)field("photo","📸 拍照打卡",60){send(DinnerAction.Photo(it))}
            H()
        }
    }
}
