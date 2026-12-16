package com.example.wristai.ui

import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.wristai.R
import com.example.voiceai.talkcore.ThemeFiles
import com.example.voiceai.talkcore.ThemeSpec
import com.example.voiceai.talkcore.ThemePackage
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.asImageBitmap

/**
 * V2 畫面的主題：顏色、造型（圓角）、選擇鈕（選中色、形狀）、功能按鈕、字體、背景畫。
 * 預設「藍鵲紙本」＝設計交接包的 design-tokens，數值不能改（已驗收的視覺比對靠它）。
 */
internal data class V2Tokens(
    val ground:Color, val inset:Color, val navy:Color, val second:Color, val muted:Color, val gold:Color,
    val cream:Color, val blue:Color, val red:Color, val green:Color, val line:Color, val darkLine:Color,
    val goldFrame:Color, val blueFrame:Color, val redFrame:Color, val greenFrame:Color,
    /** 卡片底色，也是選中鈕、功能鈕上的字色（藍鵲紙本是白）。 */
    val card:Color,
    /** 選擇鈕選中的底色與字色。 */
    val sel:Color, val onSel:Color,
    /** 功能按鈕（主要動作）的底色與字色。 */
    val action:Color, val onAction:Color,
    /** 一般外殼頁（設定、清單）用的字色、重點色、次要按鈕底、頁底、說明字。 */
    val shellInk:Color, val shellAccent:Color, val shellSoft:Color, val shellBg:Color, val shellNote:Color,
    /** 標籤底色（金、藍）與字色。 */
    val tagGold:Color, val tagGoldText:Color, val tagBlue:Color,
    val dark:Boolean=false, val serif:Boolean=false,
    /** 圓角換算：設計稿圓角 × radiusScale，最多 radiusMax。 */
    val radiusScale:Float=1f, val radiusMax:Float?=null,
    /** 選擇鈕的圓角（null＝膠囊）。 */
    val pillRadius:Dp?=null,
    val art:Int?=null,
    /** 活動插畫寫死的顏色怎麼換（null＝原色，藍鵲紙本）。 */
    val scene:V2Scene?=null,
    /** 圖示色調（ThemeFiles.iconTones）。 */
    val iconTone:String="none",
    /** 多選勾選鈕的選中色（null＝跟選擇鈕 sel／onSel）。 */
    val check:Color?=null, val onCheck:Color?=null,
    /** 匯入套件的圖示：圖示名稱 → 檔案；背景圖檔。 */
    val iconFiles:Map<String,java.io.File> = emptyMap(),
    val backgroundFile:java.io.File?=null,
)

/**
 * 插畫顏色換算：保留色相，把亮度對到主題的範圍（深色主題亮暗對調，跟字色一樣），
 * 飽和度保留 satKeep，再往主題色調（tintHue、tintSat）拉 tintMix。
 */
internal data class V2Scene(val darkL:Float,val lightL:Float,val invert:Boolean=false,val satKeep:Float=1f,
                            val tintHue:Float=0f,val tintSat:Float=0f,val tintMix:Float=0f)

internal enum class V2Theme(val key:String,val label:String,val note:String) {
    PAPER("paper","藍鵲紙本","米黃紙底、深藍字、金色主要按鈕，設計稿原樣。"),
    CLEAR("clear","清晰","淺灰底、白卡片、藍色重點，方正好讀。"),
    TAIWAN("taiwan","台灣","夜藍深色、晶片青重點、梅花紅，配島嶼電路背景畫。"),
    UKIYOE("ukiyoe","浮世繪","和紙底、普魯士藍與朱紅，方角木刻版畫造型，配藝伎武士背景畫。"),
    INK("ink","水墨","宣紙底、墨黑字、朱紅印章按鈕，圓潤筆意，配孤舟背景畫。");

    val tokens:V2Tokens get() = when(this) {
        PAPER -> V2Tokens(
            ground=Color(0xFFF6EFDC),inset=Color(0xFFEFE4C8),navy=Color(0xFF141C2D),second=Color(0xFF22304A),
            muted=Color(0xFF525D6E),gold=Color(0xFFB8860B),cream=Color(0xFFFFF6DB),blue=Color(0xFF17779E),
            red=Color(0xFFC62F3B),green=Color(0xFF2E7D5B),line=Color(0xFFC4B48C),darkLine=Color(0xFFA38F5F),
            goldFrame=Color(0xFFC79A1E),blueFrame=Color(0xFF4E94B5),redFrame=Color(0xFFCE5B64),greenFrame=Color(0xFF4E9A76),
            card=Color.White,sel=Color(0xFF141C2D),onSel=Color.White,action=Color(0xFFB8860B),onAction=Color.White,
            shellInk=Color(0xFF123353),shellAccent=Color(0xFF006966),shellSoft=Color(0xFFE2F3F0),shellBg=Color(0xFFF2F6FA),
            shellNote=Color(0xFF405A71),tagGold=Color(0xFFF1E2BC),tagGoldText=Color(0xFF7A5A06),tagBlue=Color(0xFFE1F0F5),
            check=Color(0xFF2E7D5B),onCheck=Color.White)
        CLEAR -> V2Tokens(
            ground=Color(0xFFF5F6F8),inset=Color(0xFFEDEFF3),navy=Color(0xFF101828),second=Color(0xFF344054),
            muted=Color(0xFF5D6675),gold=Color(0xFF1F5BD8),cream=Color(0xFFF8FAFF),blue=Color(0xFF1F5BD8),
            red=Color(0xFFC4221F),green=Color(0xFF1E7A4C),line=Color(0xFFE3E6EB),darkLine=Color(0xFFC3C9D2),
            goldFrame=Color(0xFF7FA3EC),blueFrame=Color(0xFF7FA3EC),redFrame=Color(0xFFE48C8A),greenFrame=Color(0xFF7FBF9C),
            card=Color.White,sel=Color(0xFF1F5BD8),onSel=Color.White,action=Color(0xFF1F5BD8),onAction=Color.White,
            shellInk=Color(0xFF101828),shellAccent=Color(0xFF1F5BD8),shellSoft=Color(0xFFE8EFFC),shellBg=Color(0xFFF5F6F8),
            shellNote=Color(0xFF5D6675),tagGold=Color(0xFFE8EFFC),tagGoldText=Color(0xFF1F5BD8),tagBlue=Color(0xFFE6F4EC),
            radiusScale=.6f,pillRadius=8.dp,iconTone="soft",scene=V2Scene(.09f,1f,satKeep=.85f,tintHue=220f,tintSat=.35f,tintMix=.12f))
        TAIWAN -> V2Tokens(
            ground=Color(0xFF08121D),inset=Color(0xFF12212F),navy=Color(0xFFE6F1F5),second=Color(0xFFB5C8D3),
            muted=Color(0xFF8FA8B6),gold=Color(0xFFE9B949),cream=Color(0xFF1A2D3E),blue=Color(0xFF4F9BE0),
            red=Color(0xFFE0475B),green=Color(0xFF3DD6A0),line=Color(0xFF24435A),darkLine=Color(0xFF2E5570),
            goldFrame=Color(0xFFE9B949),blueFrame=Color(0xFF2CC8D8),redFrame=Color(0xFFE0475B),greenFrame=Color(0xFF3DD6A0),
            card=Color(0xFF12212F),sel=Color(0xFF2CC8D8),onSel=Color(0xFF08121D),action=Color(0xFF178C9C),onAction=Color.White,
            shellInk=Color(0xFFE6F1F5),shellAccent=Color(0xFF2CC8D8),shellSoft=Color(0xFF1A2D3E),shellBg=Color(0xFF08121D),
            shellNote=Color(0xFF8FA8B6),tagGold=Color(0xFF3A3218),tagGoldText=Color(0xFFE9B949),tagBlue=Color(0xFF12313D),
            dark=true,art=R.drawable.taiwan_bg_island,iconTone="bright",scene=V2Scene(.06f,.93f,invert=true,satKeep=.9f,tintHue=195f,tintSat=.45f,tintMix=.22f))
        UKIYOE -> V2Tokens(
            ground=Color(0xFFF0E4C8),inset=Color(0xFFEADCBC),navy=Color(0xFF2A2522),second=Color(0xFF3D342C),
            muted=Color(0xFF5E5245),gold=Color(0xFFC8402B),cream=Color(0xFFF8F2E4),blue=Color(0xFF1E3A6E),
            red=Color(0xFFC8402B),green=Color(0xFF2F5E4C),line=Color(0xFFB9A57F),darkLine=Color(0xFF6E5F4A),
            goldFrame=Color(0xFFC8402B),blueFrame=Color(0xFF1E3A6E),redFrame=Color(0xFFC8402B),greenFrame=Color(0xFF2F5E4C),
            card=Color(0xFFF8F2E4),sel=Color(0xFF1E3A6E),onSel=Color(0xFFF8F2E4),action=Color(0xFFC8402B),onAction=Color(0xFFF8F2E4),
            shellInk=Color(0xFF2A2522),shellAccent=Color(0xFF1E3A6E),shellSoft=Color(0xFFE0D2B0),shellBg=Color(0xFFF0E4C8),
            shellNote=Color(0xFF5E5245),tagGold=Color(0xFFE6CFA0),tagGoldText=Color(0xFF7A2A1C),tagBlue=Color(0xFFD5DAE3),
            serif=true,radiusMax=3f,pillRadius=2.dp,art=R.drawable.ukiyoe_bg_geisha,iconTone="warm",scene=V2Scene(.12f,.95f,satKeep=.7f,tintHue=40f,tintSat=.45f,tintMix=.3f))
        INK -> V2Tokens(
            ground=Color(0xFFF2EADB),inset=Color(0xFFEFE6D4),navy=Color(0xFF1A1A1A),second=Color(0xFF3A342C),
            muted=Color(0xFF5A5246),gold=Color(0xFFA8322D),cream=Color(0xFFFAF5EA),blue=Color(0xFF3B4A6B),
            red=Color(0xFFA8322D),green=Color(0xFF4A7C59),line=Color(0xFFD3C6AE),darkLine=Color(0xFF9A8F7E),
            goldFrame=Color(0xFFA8322D),blueFrame=Color(0xFF3B4A6B),redFrame=Color(0xFFA8322D),greenFrame=Color(0xFF4A7C59),
            card=Color(0xFFFAF5EA),sel=Color(0xFF1A1A1A),onSel=Color(0xFFFAF5EA),action=Color(0xFFA8322D),onAction=Color(0xFFFAF5EA),
            shellInk=Color(0xFF1A1A1A),shellAccent=Color(0xFFA8322D),shellSoft=Color(0xFFE9DFCB),shellBg=Color(0xFFF2EADB),
            shellNote=Color(0xFF5A5246),tagGold=Color(0xFFEAD9C0),tagGoldText=Color(0xFFA8322D),tagBlue=Color(0xFFDCDDE0),
            serif=true,radiusScale=1.3f,art=R.drawable.ink_bg_boat,iconTone="ink",scene=V2Scene(.08f,.96f,satKeep=.3f,tintHue=38f,tintSat=.3f,tintMix=.35f))
    }

    companion object { fun from(key:String?) = entries.firstOrNull { it.key==key } ?: PAPER }
}

internal val v2Arts = mapOf("taiwan_island" to R.drawable.taiwan_bg_island,"taiwan_wafer" to R.drawable.taiwan_bg_wafer,
    "taiwan_city" to R.drawable.taiwan_bg_city,"ukiyoe_geisha" to R.drawable.ukiyoe_bg_geisha,"ukiyoe_crane" to R.drawable.ukiyoe_bg_crane,
    "ukiyoe_castle" to R.drawable.ukiyoe_bg_castle,"ink_boat" to R.drawable.ink_bg_boat,"ink_lotus" to R.drawable.ink_bg_lotus,
    "ink_shrimp" to R.drawable.ink_bg_shrimp)

/** 匯入的主題＝底稿主題＋覆寫（格式在 talkcore ThemeFiles）。 */
internal fun ThemeSpec.tokens():V2Tokens {
    val b=V2Theme.from(base).tokens
    fun c(k:String,d:Color)=colors[k]?.let { Color(ThemeFiles.argb(it).toInt()) } ?: d
    return b.copy(ground=c("ground",b.ground),inset=c("inset",b.inset),navy=c("navy",b.navy),second=c("second",b.second),
        muted=c("muted",b.muted),gold=c("gold",b.gold),cream=c("cream",b.cream),blue=c("blue",b.blue),red=c("red",b.red),
        green=c("green",b.green),line=c("line",b.line),darkLine=c("darkLine",b.darkLine),goldFrame=c("goldFrame",b.goldFrame),
        blueFrame=c("blueFrame",b.blueFrame),redFrame=c("redFrame",b.redFrame),greenFrame=c("greenFrame",b.greenFrame),
        card=c("card",b.card),sel=c("sel",b.sel),onSel=c("onSel",b.onSel),action=c("action",b.action),onAction=c("onAction",b.onAction),
        shellInk=c("shellInk",b.shellInk),shellAccent=c("shellAccent",b.shellAccent),shellSoft=c("shellSoft",b.shellSoft),
        shellBg=c("shellBg",b.shellBg),shellNote=c("shellNote",b.shellNote),tagGold=c("tagGold",b.tagGold),
        tagGoldText=c("tagGoldText",b.tagGoldText),tagBlue=c("tagBlue",b.tagBlue),
        dark=dark ?: b.dark,serif=serif ?: b.serif,radiusScale=radiusScale ?: b.radiusScale,
        radiusMax=if(radiusMax!=null) radiusMax else b.radiusMax,
        pillRadius=when(pillRadius) { null -> b.pillRadius; -1f -> null; else -> pillRadius!!.dp },
        art=when(art) { null -> b.art; "none" -> null; else -> v2Arts[art] },
        iconTone=iconTone ?: b.iconTone,
        scene=scene?.let { V2Scene(it.darkL,it.lightL,it.invert,it.satKeep,it.tintHue,it.tintSat,it.tintMix) } ?: b.scene,
        check=colors["check"]?.let { Color(ThemeFiles.argb(it).toInt()) } ?: b.check,
        onCheck=colors["onCheck"]?.let { Color(ThemeFiles.argb(it).toInt()) } ?: b.onCheck,
        iconFiles=V2Look.dir(id)?.let { d -> icons.mapValues { java.io.File(d,it.value) }.filterValues { it.isFile } }.orEmpty(),
        backgroundFile=background?.let { f -> V2Look.dir(id)?.let { java.io.File(it,f) } }?.takeIf { it.isFile })
}

/**
 * 目前的 V2 主題（Compose 狀態：一換，所有 V2 畫面重畫）。
 * 存在 SharedPreferences「v2-look」：theme＝選的代號（內建或匯入的），custom＝匯入的主題清單（JSON）。
 */
internal object V2Look {
    var key by mutableStateOf("paper")
    var custom by mutableStateOf(listOf<ThemeSpec>())
    private var cache:Triple<String,List<ThemeSpec>,V2Tokens>?=null
    val t:V2Tokens get() {
        val k=key; val c=custom
        cache?.let { if(it.first==k && it.second===c) return it.third }
        return (c.firstOrNull { it.id==k }?.tokens() ?: V2Theme.from(k).tokens).also { cache=Triple(k,c,it) }
    }
    /** 匯入套件的檔放在 files/v2-themes/<代號>/。 */
    private var root:java.io.File?=null
    fun dir(id:String):java.io.File? = root?.let { java.io.File(it,id) }
    val name:String get() = custom.firstOrNull { it.id==key }?.name ?: V2Theme.from(key).label.tr
    private const val PREFS="v2-look"
    private fun prefs(context:Context)=context.getSharedPreferences(PREFS,0)
    fun load(context:Context) {
        root=java.io.File(context.filesDir,"v2-themes")
        custom=ThemeFiles.decodeAll(prefs(context).getString("custom",null))
        key=prefs(context).getString("theme",null)?.takeIf { k -> k in ThemeFiles.builtIn || custom.any { it.id==k } } ?: "paper"
    }
    fun choose(context:Context,next:String) {
        key=next
        prefs(context).edit().putString("theme",next).apply()
    }
    /** 匯入主題檔（文字）；成功就換成它。格式不對丟 IllegalArgumentException。 */
    fun import(context:Context,text:String):ThemeSpec {
        val spec=ThemeFiles.parse(text)
        custom=ThemeFiles.add(custom,spec)
        prefs(context).edit().putString("custom",ThemeFiles.encodeAll(custom)).apply()
        choose(context,spec.id)
        return spec
    }
    fun remove(context:Context,id:String) {
        custom=custom.filter { it.id!=id }
        dir(id)?.deleteRecursively()                                            // 這個主題套件自己的檔
        prefs(context).edit().putString("custom",ThemeFiles.encodeAll(custom)).apply()
        if(key==id) choose(context,"paper")
    }
    /**
     * 匯入主題套件（zip：theme.json＋背景圖＋icons/）或單一主題檔（JSON）。
     * 先全部讀進記憶體並限制大小（防壓縮炸彈），talkcore ThemePackage.plan 檢查後才寫檔。
     */
    fun importAny(context:Context,bytes:ByteArray):ThemeSpec {
        if(root==null) root=java.io.File(context.filesDir,"v2-themes")
        if(bytes.size<4 || bytes[0]!='P'.code.toByte() || bytes[1]!='K'.code.toByte()) return import(context,bytes.decodeToString())
        val files=linkedMapOf<String,ByteArray>(); var total=0L
        try { java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
            while(true) {
                val e=zip.nextEntry ?: break
                if(e.isDirectory) continue
                require(files.size<ThemePackage.MAX_FILES) { "套件檔案太多" }
                val out=java.io.ByteArrayOutputStream(); val buf=ByteArray(16384)
                while(true) {
                    val n=zip.read(buf); if(n<0) break
                    out.write(buf,0,n); total+=n
                    require(out.size()<=ThemePackage.MAX_FILE) { "套件裡的檔案太大："+e.name }
                    require(total<=ThemePackage.MAX_TOTAL) { "套件太大" }
                }
                files[e.name]=out.toByteArray()
            }
        } } catch(e:java.io.IOException) { throw IllegalArgumentException("套件壞了") }   // 含 Android 擋下的 ../ 路徑
        val manifest=files[ThemePackage.MANIFEST] ?: throw IllegalArgumentException("套件裡沒有 theme.json")
        val spec=ThemeFiles.parse(manifest.decodeToString())
        val keep=ThemePackage.plan(spec,files.mapValues { it.value.size.toLong() })
        val target=dir(spec.id)!!
        val temp=java.io.File(root,".import-"+spec.id).also { it.deleteRecursively() }
        keep.forEach { name -> java.io.File(temp,name).also { it.parentFile!!.mkdirs() }.writeBytes(files.getValue(name)) }
        target.deleteRecursively(); temp.mkdirs()
        require(temp.renameTo(target)) { "無法儲存主題套件" }
        return import(context,ThemeFiles.encode(spec))
    }
    /** 目前主題寫成套件（範本）：theme.json＋全部圖示（內建藍鵲圖或套件裡的圖）＋背景圖。 */
    fun exportPackage(context:Context,out:java.io.OutputStream) {
        val k=t
        val icons=linkedMapOf<String,String>()
        java.util.zip.ZipOutputStream(out).use { zip ->
            fun put(name:String,data:ByteArray) { zip.putNextEntry(java.util.zip.ZipEntry(name)); zip.write(data); zip.closeEntry() }
            for(name in ThemeFiles.iconKeys) {
                val file=k.iconFiles[name]
                val path="icons/"+name+"."+(file?.extension ?: "svg")
                val data=file?.readBytes() ?: context.resources.getIdentifier("v2_"+name,"raw",context.packageName).takeIf { it!=0 }
                    ?.let { id -> context.resources.openRawResource(id).use { it.readBytes() } } ?: continue
                put(path,data); icons[name]=path
            }
            val bg=k.backgroundFile?.let { f -> "background."+f.extension.also { put("background."+it,f.readBytes()) } }
            val spec=ThemeFiles.parse(export()).copy(iconTone=k.iconTone,icons=icons,background=bg)
            put(ThemePackage.MANIFEST,ThemeFiles.encode(spec).encodeToByteArray())
        }
    }
    /** 目前主題寫成主題檔（當範本：改代號、名稱、顏色後再匯入）。 */
    fun export():String {
        val k=t
        fun h(c:Color)=ThemeFiles.hex(c.toArgb().toLong() and 0xFFFFFFFFL)
        val colors=linkedMapOf("ground" to h(k.ground),"inset" to h(k.inset),"navy" to h(k.navy),"second" to h(k.second),
            "muted" to h(k.muted),"gold" to h(k.gold),"cream" to h(k.cream),"blue" to h(k.blue),"red" to h(k.red),
            "green" to h(k.green),"line" to h(k.line),"darkLine" to h(k.darkLine),"goldFrame" to h(k.goldFrame),
            "blueFrame" to h(k.blueFrame),"redFrame" to h(k.redFrame),"greenFrame" to h(k.greenFrame),"card" to h(k.card),
            "sel" to h(k.sel),"onSel" to h(k.onSel),"check" to h(k.check ?: k.sel),"onCheck" to h(k.onCheck ?: k.onSel),"action" to h(k.action),"onAction" to h(k.onAction),
            "shellInk" to h(k.shellInk),"shellAccent" to h(k.shellAccent),"shellSoft" to h(k.shellSoft),"shellBg" to h(k.shellBg),
            "shellNote" to h(k.shellNote),"tagGold" to h(k.tagGold),"tagGoldText" to h(k.tagGoldText),"tagBlue" to h(k.tagBlue))
        val base=custom.firstOrNull { it.id==key }?.base ?: key
        return ThemeFiles.encode(ThemeSpec(id="my-theme",name="我的主題".tr,base=base,colors=colors,dark=k.dark,serif=k.serif,
            radiusScale=k.radiusScale,radiusMax=k.radiusMax,pillRadius=k.pillRadius?.value ?: -1f,
            art=v2Arts.entries.firstOrNull { it.value==k.art }?.key ?: "none",
            scene=k.scene?.let { com.example.voiceai.talkcore.SceneSpec(it.darkL,it.lightL,it.invert,it.satKeep,it.tintHue,it.tintSat,it.tintMix) }))
    }
    /** 插畫裡寫死的顏色換成目前主題的（藍鵲紙本原樣返回）。 */
    fun tint(c:Color,night:Boolean=false):Color {
        val sc=t.scene ?: return c
        val hsl=FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(c.toArgb(),hsl)
        val l=sc.darkL+(if(sc.invert && !night) 1f-hsl[2] else hsl[2])*(sc.lightL-sc.darkL)
        val keep=floatArrayOf(hsl[0],hsl[1]*sc.satKeep,l)
        val toned=floatArrayOf(sc.tintHue,sc.tintSat,l)
        val a=Color(androidx.core.graphics.ColorUtils.HSLToColor(keep))
        val b=Color(androidx.core.graphics.ColorUtils.HSLToColor(toned))
        val m=sc.tintMix*(1f-hsl[1]*.6f)                                       // 鮮豔的重點色少拉一點
        return Color(a.red+(b.red-a.red)*m,a.green+(b.green-a.green)*m,a.blue+(b.blue-a.blue)*m,c.alpha)
    }
    /** 外殼頁（Material 元件）用的配色。 */
    fun scheme():ColorScheme = t.let { k ->
        (if(k.dark) darkColorScheme() else lightColorScheme()).copy(primary=k.shellAccent,onPrimary=k.onSel,
            background=k.shellBg,onBackground=k.shellInk,surface=k.card,onSurface=k.shellInk,
            surfaceVariant=k.inset,onSurfaceVariant=k.shellNote,outline=k.darkLine,secondaryContainer=k.shellSoft,
            onSecondaryContainer=k.shellInk)
    }
    fun round(r:Dp):Shape = t.let { k -> RoundedCornerShape((r.value*k.radiusScale).let { v -> k.radiusMax?.let { minOf(v,it) } ?: v }.dp) }
    /** 選擇鈕形狀：膠囊，或主題指定的圓角。 */
    val pill:Shape get() = t.pillRadius?.let { RoundedCornerShape(it) } ?: RoundedCornerShape(50)
}

/** 主題的背景畫（淡淡鋪在頁底，卡片蓋在上面）。 */
@androidx.compose.runtime.Composable
internal fun androidx.compose.ui.Modifier.themeArt(): androidx.compose.ui.Modifier {
    V2Look.t.backgroundFile?.let { f ->
        val bmp=androidx.compose.runtime.remember(f.path) { android.graphics.BitmapFactory.decodeFile(f.path)?.asImageBitmap() } ?: return this
        return this.then(androidx.compose.ui.Modifier.paint(androidx.compose.ui.graphics.painter.BitmapPainter(bmp),
            contentScale=androidx.compose.ui.layout.ContentScale.Crop,alpha=if(V2Look.t.dark) .45f else .3f))
    }
    val art=V2Look.t.art ?: return this
    return this.then(androidx.compose.ui.Modifier.paint(androidx.compose.ui.res.painterResource(art),
        contentScale=androidx.compose.ui.layout.ContentScale.Crop,alpha=if(V2Look.t.dark) .45f else .3f))
}

/** 插畫顏色跟主題（V2Look.tint 的簡寫）。 */
internal fun tint(c:Color):Color = V2Look.tint(c)
/** 夜景插畫（騎乘、登山、高爾夫、球類、聚餐）：深色主題也不翻亮暗，夜景維持夜景。 */
internal fun tintNight(c:Color):Color = V2Look.tint(c,night=true)

/** 圖示色調的濾色（藍鵲紙本 none＝不濾）。 */
internal fun iconToneMatrix(tone:String):androidx.compose.ui.graphics.ColorMatrix? = when(tone) {
    "ink" -> androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }.also {
        it.timesAssign(androidx.compose.ui.graphics.ColorMatrix(floatArrayOf(1f,0f,0f,0f,14f, 0f,.96f,0f,0f,6f, 0f,0f,.88f,0f,0f, 0f,0f,0f,1f,0f))) }
    "warm" -> androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(.75f) }.also {
        it.timesAssign(androidx.compose.ui.graphics.ColorMatrix(floatArrayOf(1.02f,0f,0f,0f,10f, 0f,.98f,0f,0f,4f, 0f,0f,.9f,0f,-6f, 0f,0f,0f,1f,0f))) }
    "bright" -> androidx.compose.ui.graphics.ColorMatrix(floatArrayOf(1.08f,0f,0f,0f,18f, 0f,1.08f,0f,0f,18f, 0f,0f,1.08f,0f,22f, 0f,0f,0f,1f,0f))
    "soft" -> androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(.8f) }
    else -> null
}
