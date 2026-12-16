package com.example.voiceai.talkcore

/**
 * 車機版大D（照設計包原稿「藍鵲大D-手錶與車機-Claude編程包」的三個車機畫面）：
 * 首頁七件事、GPS 共享、車機對話。兩平台共用：畫面只負責畫，狀態怎麼變、要唸／顯示哪句話都在這裡。
 *
 * 文字一律回傳「鍵＋參數」（[Say]），平台用自己的翻譯表把鍵換成語言，參數也是鍵（人名、群組名照翻譯表）。
 */
object V2Car {
    /** 一句要顯示或唸的話：key 是翻譯表的鍵（含 {0}…），args 依序代入（參數也先翻譯）。 */
    data class Say(val key: String, val args: List<String> = emptyList())

    /** 首頁的一顆大按鈕。to＝切到別的車機畫面（gps／chat）；否則按了顯示 say。 */
    data class Action(val id: String, val title: String, val sub: String, val say: Say? = null, val to: String? = null)

    const val HOME_TITLE = "大D 在車上，開車不用看手機"
    const val HOME_ALERT = "媽媽 08:52 已平安回報；下午 3 點陪媽媽回診，提早 40 分鐘出門。一般佈告與聊天不打擾駕駛。"
    const val HOME_TIP = "點一顆大按鈕試試——車機版就是這樣用說的、用按的，不用看手機。"
    const val HOME_NOTE = "畫面為示意：車機版只做這七件事，複雜的整理與確認留給手機與手錶；行進中不顯示長文字、不跳一般通知、不打字。"

    /** 原稿首頁的七件事，順序照稿：說話記錄（金色大鈕）、四格、GPS 共享、對話訊息。 */
    val home = listOf(
        Action("voice", "說話記錄", "說一句就記好：行程、待辦、血壓、想法",
            Say("🎙 大D 在聽——說「提醒我週六帶媽媽回診」，說完自動進記錄、同步家庭群，開車不用看手機。")),
        Action("suggest", "唸建議給我聽", "等你確認的事，一條一條唸",
            Say("🔊 大D 唸給你聽：「登山群週六集合改 7 點，要確認出席嗎？」你回「好」，大D 就幫你確認。")),
        Action("attend", "確認出席", "活動、集合、回診，一按就好",
            Say("✓ 已確認出席：週六登山集合 7 點，群組秘書已同步，集合前手錶會輕震提醒。")),
        Action("safety", "平安回報", "出發／到了，家人同時知道",
            Say("✓ 平安回報已送出：家庭群佈告欄貼上「已出發，預計 30 分鐘到」，家人不用打電話問。")),
        Action("call", "翻譯通話", "國語／台語／客語，即時翻譯",
            Say("📞 翻譯通話準備好：接家人電話即時翻譯國語／台語／客語，你專心開車，大D 幫你聽懂。")),
        Action("gps", "📍 GPS 共享", "對話中開啟位置共享，車機切大螢幕地圖：大家在哪、誰快到了、導航到集合點 ↓", to = "gps"),
        Action("chat", "💬 對話訊息", "最近訊息大字秀重點一句，大D 唸給你聽；語音回覆、快速回覆、通話／視訊語音接聽 ↓", to = "chat"),
    )

    // ── GPS 共享 ──────────────────────────────────────────────────────────

    /** 地圖上與右側清單的一個人。x、y＝手機示範地圖上的位置（0–1，原稿百分比）；lat、lng＝車機系統地圖用的座標。 */
    data class Member(val id: String, val mark: String, val name: String, val how: String, val km: String,
                      val eta: Int, val etaNote: String, val x: Float, val y: Float, val lat: Double = 0.0, val lng: Double = 0.0)

    const val GPS_GROUP = "登山群"
    const val MEET_PLACE = "登山口停車場"
    const val MEET_TIME = "10:00"
    const val MEET_X = .62f
    const val MEET_Y = .52f
    /** 集合點座標（模擬資料；車機的地圖由系統畫，我們只給座標）。 */
    const val MEET_LAT = 25.1700
    const val MEET_LNG = 121.5600
    const val GPS_ALERT = "地圖只秀重點——你、家人／群組成員、集合點、誰快到了。不打字、不看長訊息，全部用大按鈕或說的；有人快到或走錯路，大D 才開口唸。"
    const val GPS_TIP = "你在手機對話開啟共享，車機就切到這張地圖。點大按鈕試試——停止共享、導航、語音回報、唸誰快到了。"
    const val GPS_NOTE = "與手機對話連動：共享對象與時限在手機對話設定（例如登山群、2 小時），車機只負責顯示與大按鈕操作；車機按停止，手機對話裡的共享同步結束、群組看到「Dylan 已停止共享」；時限到自動停止。開車時不能改共享對象或打字，要改等停車用手機。"

    /** 原稿的三個人：你（開車）、媽媽（公車）、阿哲（騎車）。 */
    fun members(me: String) = listOf(
        Member("me", "你", me, "開車", "4.2", 12, "預計抵達", .23f, .88f, 25.13223, 121.5600),
        Member("mom", "媽", "媽媽", "搭公車中", "5.6", 18, "預計抵達", .16f, .40f, 25.1700, 121.50442),
        Member("azhe", "哲", "阿哲", "騎車中", "1.8", 6, "快到了", .81f, .84f, 25.18619, 121.5600),
    )

    /** 範例集合點（共用位置共享模組 [LocationShare] 用的格式）。 */
    val meet = SharePlace(MEET_PLACE, MEET_LAT, MEET_LNG, MEET_TIME)

    /** 範例三個人 → 共用模組的共享成員；sharing＝你有沒有在共享。 */
    fun shareMembers(me: String, sharing: Boolean = true) = members(me).map { m ->
        ShareMember(m.id, m.name, m.mark, m.lat, m.lng, m.how, me = m.id == "me", sharing = m.id != "me" || sharing)
    }

    /** 一個人到集合點：距離（一位小數）與粗估分鐘（共用模組算）。 */
    fun toMeet(m: Member): Pair<String, Int> = LocationShare.distanceKm(m.lat, m.lng, MEET_LAT, MEET_LNG).let { km ->
        LocationShare.kmText(km) to LocationShare.etaMinutes(km, m.how) }

    /** 交給車上的導航 App 帶路到集合點。 */
    fun navUri() = LocationShare.navUri(meet)

    /** GPS 共享畫面的狀態：只有「我有沒有在共享」會變。 */
    data class Gps(val sharing: Boolean = true, val me: String = "Dylan", val status: Say = Say(GPS_TIP)) {
        val tag get() = if (sharing) Say("共享中 · 剩 1 小時 42 分") else Say("已停止共享")
        val mapTag get() = if (sharing) Say("● 正在共享你的位置") else Say("○ 已停止共享你的位置")
        val shareTitle get() = if (sharing) Say("■ 停止共享") else Say("▶ 開始共享")
        val shareSub get() = if (sharing) Say("按一下就停，手機對話同步結束") else Say("照手機對話的對象與時限重新共享")
        /** 地圖上「你」的小字、右側清單的副標與抵達時間。 */
        val mePin get() = if (sharing) Say("約 {0} 分到", listOf("12")) else Say("未共享")
        val meSub get() = if (sharing) Say("共享中 · 距集合點 {0} 公里", listOf("4.2")) else Say("已停止 · 群組看不到你的位置")
        val meEta get() = if (sharing) "12" else null

        fun toggle(): Gps = copy(sharing = !sharing).let {
            it.copy(status = if (it.sharing) Say("▶ 已開始共享：照手機對話設定，登山群看得到你的位置，剩 1 小時 42 分自動停止。")
            else Say("■ 已停止共享：手機對話裡的共享同步結束，登山群看到「{0} 已停止共享」。媽媽與阿哲的位置還看得到。", listOf(me)))
        }
        fun navigate() = copy(status = Say("🧭 導航開始：前往集合點「{0}」，約 {1} 分。大D 只唸轉彎與誰快到了，不唸聊天訊息。",
            listOf(MEET_PLACE, meEta ?: "—")))
        fun voice() = copy(status = if (sharing) Say("🎙 大D 在聽——你說「我快到了，停車場見」，已送進登山群對話，並附上你現在的位置與約 12 分抵達。")
            else Say("🎙 你已停止共享：先按「開始共享」，語音回報才會附上位置送進登山群對話。"))
        /** 車機：導航交給導航 App。 */
        fun handOff() = copy(status = Say("🧭 已交給導航 App 帶你到「{0}」，約 {1} 分。有人快到或走錯路，大D 才開口。", listOf(MEET_PLACE, meEta ?: "—")))
        fun who() = copy(status = Say("🔊 大D 唸給你聽：「阿哲約 {0} 分到；你約 {1}；媽媽約 {2} 分到。集合點{3}，{4} 集合。」",
            listOf("6", if (sharing) "12 分" else "—", "18", MEET_PLACE, MEET_TIME)))
    }

    // ── 車機對話 ──────────────────────────────────────────────────────────

    /** 一串對話：最近一則的重點一句、兩個語音回覆範例、停車才展開的完整對話。 */
    data class Conv(val key: String, val mark: String, val name: String, val group: String, val time: String, val unread: Int,
                    val text: String, val meta: String, val drafts: List<String>, val thread: List<Pair<String, String>>) {
        val title get() = "$name（$group）"
    }

    const val CHAT_ALERT = "行駛中只秀誰說的、重點一句，不顯示長文、不能打字；回覆用說的或快速回覆大按鈕。"
    const val CHAT_TIP = "對話可以顯示在車機上——就是這樣：大字重點一句、唸給你聽、語音或快速回覆。點上面的按鈕試試。"
    const val CHAT_NOTE = "與手機對話連動：車機送出的回覆同步進手機同一串對話，未讀在手機與車機一起消；一般聊天不主動唸，只有家人、集合、平安這類重要的才開口（可在「我的 › 車機版大D」調整）。"
    val quick = listOf("好", "快到了", "開車中，晚點回")

    /** 原稿的三則最近訊息（只秀 3 則）。 */
    val convs = listOf(
        Conv("mom", "媽", "媽媽", "家庭群", "09:38", 2, "下午回診改 3 點半，我自己搭車去就好",
            "重點一句 · 原文較長，行駛中不展開，停車再看完整對話",
            listOf("好，我 3 點去接你，不要自己搭車。", "收到，我提早出門，3 點到家樓下接你。"),
            listOf("媽媽" to "Dylan，下午回診醫院打來，說醫生門診延後，改 3 點半才看。", "媽媽" to "你不用請假，我自己搭公車去就好，慢慢來。",
                "你" to "媽，我下午沒會，開車載你去比較快。", "媽媽" to "下午回診改 3 點半，我自己搭車去就好")),
        Conv("azhe", "哲", "阿哲", "登山群", "09:35", 1, "我到停車場了，幫你留車位",
            "重點一句 · 群組還有 4 則閒聊，行駛中不唸、不展開",
            listOf("好，我約 12 分到，停車場見。", "謝了，我快到了，幫我留靠出口的位子。"),
            listOf("阿哲" to "我出門了，山上天氣很好。", "阿哲" to "停車場快滿了，我先到幫大家佔位。",
                "你" to "我載媽媽一起，約 12 分到。", "阿哲" to "我到停車場了，幫你留車位")),
        Conv("xiaofen", "芬", "小芬", "一對一", "09:12", 0, "週六聚餐改 6 點半，老地方",
            "重點一句 · 已讀，停車後可看完整對話",
            listOf("好，週六 6 點半老地方見。", "收到，我先訂位，到了跟你說。"),
            listOf("小芬" to "週六聚餐大家都回了嗎？", "你" to "阿凱說可以，他帶甜點。",
                "小芬" to "那我跟店家改時間。", "小芬" to "週六聚餐改 6 點半，老地方")),
    )

    enum class Call { RINGING, VOICE, VIDEO, LATER, ENDED }

    /**
     * 車機對話畫面的狀態。parked＝已停車（才展開完整對話）；draft＝語音回覆聽到、還沒送出的那句（null＝沒有）；
     * sent＝這次在車上送出的回覆（依對話分開，同步進手機同一串）。
     */
    data class Chat(val key: String = "mom", val parked: Boolean = false, val draft: Int? = null, val call: Call = Call.RINGING,
                    val sent: Map<String, List<String>> = emptyMap(), val status: Say = Say(CHAT_TIP)) {
        val conv get() = convs.first { it.key == key }
        val modeTag get() = if (parked) Say("已停車 · 完整對話") else Say("行駛中 · 語音模式")
        val bigMeta get() = if (parked) Say("已停車 · 下方已展開完整對話") else Say(conv.meta)
        val draftText get() = draft?.let { conv.drafts[it % conv.drafts.size] }
        /** 完整對話（停車才顯示）：原本的訊息＋這次送出的回覆。 */
        val thread get() = conv.thread + sent[key].orEmpty().map { "你" to it }

        fun pick(k: String) = convs.first { it.key == k }.let { c ->
            copy(key = k, draft = null, status = Say("💬 已切到「{0}」：{1}說「{2}」。按「大D 唸訊息」用聽的，或直接語音／快速回覆。", listOf(c.title, c.name, c.text)))
        }
        fun mode(park: Boolean) = copy(parked = park, status = if (park)
            Say("🅿️ 已停車：完整對話展開了，長文、照片、連結都能看；要回長訊息用手機打字，或繼續語音回覆。")
        else Say("🚗 行駛中：畫面收回重點模式——只秀誰說的、重點一句，不顯示長文、不能打字，回覆用說的。"))
        fun read() = copy(status = Say("🔊 大D 唸給你聽：「{0} · {1}說，{2}。」要回覆嗎？說「回覆」或按語音回覆。", listOf(conv.name, conv.group, conv.text)))
        fun listen() = copy(draft = 0, status = Say("🎙 大D 在聽——你說完了。大D 唸回給你聽：「{0}」確認沒錯再按「確認送出」，還沒送出喔。", listOf(conv.drafts[0])))
        fun redo() = (draft ?: 0).plus(1).let { n -> copy(draft = n, status = Say("🎙 重說一次——大D 唸回：「{0}」確認再送出。", listOf(conv.drafts[n % conv.drafts.size]))) }
        fun cancel() = copy(draft = null, status = Say("已取消語音回覆，沒有送出任何訊息。"))
        fun confirm() = draftText?.let { send(it, "語音回覆，確認後送出") } ?: this
        fun quickReply(text: String) = send(text, "快速回覆一按送出")
        private fun send(text: String, how: String) = copy(draft = null, sent = sent + (key to sent[key].orEmpty() + text),
            status = Say(if (parked) "✓ 已送出到「{0}」：「{1}」（{2}，手機同一串對話同步），下方完整對話已更新。"
            else "✓ 已送出到「{0}」：「{1}」（{2}，手機同一串對話同步）。停車後展開完整對話就看得到。", listOf(conv.title, text, how)))

        /** 來電：語音接聽、視訊接聽（行駛中只通話）、稍後回覆、掛斷。 */
        val callTitle get() = when (call) {
            Call.RINGING -> Say("📞 媽媽來電中…")
            Call.VOICE -> Say("📞 與媽媽通話中 · 語音")
            Call.VIDEO -> if (parked) Say("📹 與媽媽視訊中") else Say("📹 視訊已接聽 · 行駛中只通話")
            Call.LATER -> Say("🙏 已回覆：開車中，晚點回")
            Call.ENDED -> Say("📞 通話結束")
        }
        val callSub get() = when (call) {
            Call.RINGING -> Say("說「接聽」或按大按鈕。行駛中視訊只通話、不顯示畫面，停車才開鏡頭。")
            Call.VOICE -> Say("免持通話中，國語／台語即時翻譯開著；說「掛斷」或按大按鈕結束。")
            Call.VIDEO -> if (parked) Say("已停車，鏡頭畫面顯示中；車一動自動關畫面、只留聲音。") else Say("行駛中不顯示視訊畫面，你看得到路、媽媽看得到你；停車後自動開畫面。")
            Call.LATER -> Say("大D 已送訊息給媽媽，停車後會提醒你回電。")
            Call.ENDED -> Say("剛才的通話重點大D 已整理進記錄。")
        }
        fun answer(video: Boolean) = if (video) copy(call = Call.VIDEO, status = if (parked) Say("📹 已視訊接聽：已停車，畫面顯示中。")
            else Say("📹 已視訊接聽，但行駛中只通話、不顯示畫面——安全第一，停車後自動開鏡頭。"))
        else copy(call = Call.VOICE, status = Say("📞 已語音接聽媽媽來電：免持通話，你專心開車，大D 幫你聽懂、記重點。"))
        fun later() = copy(call = Call.LATER, status = Say("🙏 已幫你回媽媽「開車中，晚點回」，停車後大D 提醒你回電。"))
        fun hangUp() = copy(call = Call.ENDED, status = Say("📞 通話結束，回到對話畫面。剛才的通話重點大D 已整理進記錄。"))
    }
}
