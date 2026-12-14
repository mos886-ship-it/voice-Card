package com.example.wristai.car

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarLocation
import androidx.car.app.model.ItemList
import androidx.car.app.model.Metadata
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.LocationShare
import com.example.voiceai.talkcore.ShareRow
import com.example.voiceai.talkcore.SharePlace
import com.example.voiceai.talkcore.V2Car
import com.example.wristai.CarMode
import com.example.wristai.ChatMediaSessions
import com.example.wristai.ReportLang
import com.example.wristai.Speaker

/**
 * 車機 GPS 共享（使用者 2026-12-14：「我們不要自己畫地圖」「其他 GPS 共享也適用，做成共用模組」）。
 * 地圖、縮放、日夜模式都由車機系統畫（Android Auto 地點範本）；我們只給座標、標記（字＋顏色）、清單與按鈕。
 * 導航交給車上的導航 App（geo 網址）。距離、預計抵達、誰快到了、排序都在 talkcore [LocationShare]。
 * 資料來源 [CarShare.current]：有對話正在即時共享位置就用那個對話（真資料）；沒有就用 V2 範例（登山群、集合點）。
 * 媒體清單「大D › GPS 共享」也用同一份。
 */
object CarV2State {
    var gps = V2Car.Gps()
}

/** 車機上要顯示的一份位置共享。target＝集合點（對話即時位置沒有，就以你為中心）。 */
class CarShare(val title: String, val target: SharePlace?, val rows: List<ShareRow>, val real: Boolean, val sharing: Boolean,
               private val stopReal: (() -> Unit)?) {
    /** 停止／開始共享。真對話只能在車上停止；要開始到手機對話設定（共享對象與時限）。 */
    fun toggle(): String? = if (real) { if (sharing) { stopReal?.invoke(); "■ 已停止共享：手機對話裡的共享同步結束。".tr } else null }
        else { CarV2State.gps = CarV2State.gps.toggle(); CarV2State.gps.status.text() }

    fun who(): String = LocationShare.whoIsClose(rows, "你".tr).joinToString("；") { (n, eta) ->
        if (eta == null) "{0} 沒在共享".trf(n.tr) else "{0}約 {1} 分到".trf(n.tr, eta) } + "。" +
        (target?.let { "集合點{0}，{1} 集合。".trf(it.name.tr, it.time ?: "") } ?: "")

    companion object {
        fun current(): CarShare {
            val live = runCatching { ChatMediaSessions.liveShares() }.getOrDefault(emptyList())
                .sortedByDescending { it.mine }.firstOrNull()
            if (live != null) {
                val members = LocationShare.fromLive(live.points, System.currentTimeMillis())
                if (members.isNotEmpty()) return CarShare("{0} · 位置共享中".trf(live.group.name), null,
                    LocationShare.rows(members, null), true, live.mine, live.stop)
            }
            val gps = CarV2State.gps
            return CarShare(if (gps.sharing) "{0} · 位置共享中".trf(V2Car.GPS_GROUP.tr) else V2Car.GPS_GROUP.tr + " · " + gps.tag.text(),
                V2Car.meet, LocationShare.rows(V2Car.shareMembers(gps.me, gps.sharing), V2Car.meet), false, gps.sharing, null)
        }
    }
}

internal fun V2Car.Say.text(): String = if (args.isEmpty()) key.tr else key.trf(*args.map { it.tr }.toTypedArray())

/** 一列的說明：「搭公車中 · 距集合點 5.6 公里 · 約 18 分到」。 */
internal fun ShareRow.line(target: SharePlace?): String = when {
    eta == null && member.me -> if (member.sharing) "共享中".tr else "已停止 · 群組看不到你的位置".tr
    eta == null -> "沒在共享".tr
    else -> listOfNotNull(member.how.takeIf { it.isNotBlank() }?.tr,
        (if (target != null) "距集合點 {0} 公里" else "距你 {0} 公里").trf(kmText), "約 {0} 分到".trf(eta)).joinToString(" · ") +
        (if (near) " · " + "快到了".tr else "")
}

class DylanCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        else HostValidator.Builder(this).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = CarGpsScreen(carContext)
    }
}

class CarGpsScreen(context: CarContext) : Screen(context) {
    private val ticker = android.os.Handler(android.os.Looper.getMainLooper())
    private val refresh = object : Runnable { override fun run() { invalidate(); ticker.postDelayed(this, 15_000) } }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {                             // 位置會動：畫面開著每 15 秒更新
            override fun onStart(owner: LifecycleOwner) { ticker.postDelayed(refresh, 15_000) }
            override fun onStop(owner: LifecycleOwner) { ticker.removeCallbacks(refresh) }
        })
    }

    private fun say(text: String) = Speaker.speak(carContext, text, ReportLang.current(carContext).code, CarMode.rate(carContext))

    /** 交給導航 App 帶路（集合點或某個人的位置）。 */
    internal fun navigate(lat: Double, lng: Double, label: String) {
        if (!CarShare.current().real) CarV2State.gps = CarV2State.gps.handOff()
        runCatching { carContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE, Uri.parse(LocationShare.navUri(lat, lng, label)))) }
            .onFailure { say("找不到導航 App".tr) }
    }

    internal fun toggle() {
        CarShare.current().toggle()?.let { say(it) } ?: say("要開始共享，請停車後在手機對話裡設定對象與時限。".tr)
        invalidate()
    }

    override fun onGetTemplate(): Template = gpsTemplate(CarShare.current(),
        navigate = { lat, lng, label -> navigate(lat, lng, label) }, toggle = { toggle() },
        say = { say(it) }, voice = { CarV2State.gps = CarV2State.gps.voice(); say(CarV2State.gps.status.text()) })
}

private fun place(lat: Double, lng: Double, mark: String, color: CarColor) =
    Place.Builder(CarLocation.create(lat, lng)).setMarker(PlaceMarker.Builder().setLabel(mark.take(3)).setColor(color).build()).build()

/** 範本規定每列要有系統的距離（車機照單位顯示）：開頭一個佔位字換成距離，後面接說明。 */
private fun withDistance(km: Double, rest: String): androidx.car.app.model.CarText {
    val text = android.text.SpannableString(" · " + rest)
    text.setSpan(androidx.car.app.model.DistanceSpan.create(androidx.car.app.model.Distance.create(km, androidx.car.app.model.Distance.UNIT_KILOMETERS_P1)),
        0, 1, android.text.Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    return androidx.car.app.model.CarText.create(text)
}

/** 地圖清單一列的說明（距離另外由系統顯示）：「搭公車中 · 約 18 分到 · 快到了」。 */
internal fun ShareRow.mapLine(): String = when {
    eta == null && member.me -> if (member.sharing) "共享中".tr else "已停止 · 群組看不到你的位置".tr
    eta == null -> "沒在共享".tr
    else -> listOfNotNull(member.how.takeIf { it.isNotBlank() }?.tr, "約 {0} 分到".trf(eta), if (near) "快到了".tr else null).joinToString(" · ")
}

private fun color(r: ShareRow) = when {
    r.member.me -> CarColor.YELLOW; r.near -> CarColor.GREEN
    else -> listOf(CarColor.RED, CarColor.BLUE, CarColor.SECONDARY, CarColor.PRIMARY)[(r.member.id.hashCode() and 0x7fffffff) % 4]
}

/** 車機地圖範本（系統畫地圖）：集合點、每個人（標記＋距離＋預計抵達，點了唸誰快到了；沒有集合點時點人＝導航到他那裡）；上方停止／開始共享、語音回報（真對話：唸誰快到了）。 */
internal fun gpsTemplate(share: CarShare, navigate: (Double, Double, String) -> Unit, toggle: () -> Unit,
                         say: (String) -> Unit, voice: () -> Unit): PlaceListMapTemplate {
    val target = share.target
    val list = ItemList.Builder()
    target?.let { t ->
        list.addItem(Row.Builder().setTitle("🏁 " + "集合點：{0}".trf(t.name.tr))
            .addText(withDistance(share.rows.firstOrNull { it.member.me }?.km ?: 0.0, "約定 {0} 集合 · 點了導航".trf(t.time ?: "")))
            .setMetadata(Metadata.Builder().setPlace(place(t.lat, t.lng, "旗".tr, CarColor.GREEN)).build())
            .setOnClickListener { navigate(t.lat, t.lng, t.name.tr) }.build())
    }
    share.rows.take(if (target != null) 4 else 5).forEach { r ->
        val m = r.member
        list.addItem(Row.Builder().setTitle(if (m.me) "你 · {0}".trf(m.name.tr) else m.name.tr)
            .addText(withDistance(r.km, r.mapLine()))
            .apply { if (m.sharing) setMetadata(Metadata.Builder().setPlace(place(m.lat, m.lng, m.mark.tr, color(r))).build()) }
            .setOnClickListener {
                if (target == null && !m.me && m.sharing) navigate(m.lat, m.lng, m.name)          // 沒有集合點：點人＝導航到他那裡
                else say(share.who())
            }.build())
    }
    val anchor = target?.let { place(it.lat, it.lng, "旗".tr, CarColor.GREEN) }
        ?: share.rows.firstOrNull { it.member.me && it.member.sharing }?.let { place(it.member.lat, it.member.lng, "你".tr, CarColor.YELLOW) }
    return PlaceListMapTemplate.Builder()
        .setTitle(share.title)
        .setHeaderAction(Action.APP_ICON)
        .setItemList(list.build())
        .apply { anchor?.let { setAnchor(it) } }
        .setActionStrip(ActionStrip.Builder()
            .addAction(Action.Builder().setTitle(if (share.sharing) "■ 停止共享".tr else "▶ 開始共享".tr).setOnClickListener { toggle() }.build())
            .addAction(if (share.real) Action.Builder().setTitle("🔊 " + "唸誰快到了".tr).setOnClickListener { say(share.who()) }.build()
                else Action.Builder().setTitle("🎙 " + "語音回報".tr).setOnClickListener { voice() }.build())
            .build())
        .build()
}
