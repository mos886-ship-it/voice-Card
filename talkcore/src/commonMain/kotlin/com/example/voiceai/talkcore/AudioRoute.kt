package com.example.voiceai.talkcore

/** 聲音裝置的種類（收音、聲音共用）。 */
enum class AudioKind { PHONE, EARPIECE, WIRED, USB, BLUETOOTH, HEARING_AID, WATCH }

/**
 * 一個現在連著的裝置。[key] = 種類＋名稱（[AudioRoute.key]），存「上次選的」用；拔掉再插回來還是同一個 key。
 * [name] = 裝置自己的名字（AirPods、DJI Mic…），手機本身留空。
 */
data class AudioDev(val key: String, val kind: AudioKind, val name: String) {
    constructor(kind: AudioKind, name: String) : this(AudioRoute.key(kind, name), kind, name)
}

/** 用在哪裡：錄音、即時翻譯、遠距通話、朗讀（車用、試聽）。 */
enum class AudioScene { RECORD, TRANSLATE, CALL, READ }

/** 使用者選的（存在手機裡，所有情境共用）：裝置的 key；null = 自動。 */
data class AudioPick(val input: String? = null, val output: String? = null)

/**
 * 這次實際要用的。[inputMissing]／[outputMissing] = 選的裝置沒連著，暫時改用自動挑的（要提示一次）。
 * [btCall] = 藍牙走通話通道（收音用藍牙麥克風，或通話中用藍牙）：聲音也會從同一副耳機出來，音質是電話等級。
 */
data class AudioChoice(
    val input: AudioDev?,
    val output: AudioDev?,
    val inputMissing: Boolean = false,
    val outputMissing: Boolean = false,
) {
    val btCall: Boolean get() = input?.kind == AudioKind.BLUETOOTH
    /** 收音選了手錶：錄音改由手錶自己錄（錄完傳回手機）。 */
    val watch: Boolean get() = input?.kind == AudioKind.WATCH
}

/** 裝置連上時要怎麼做：不理、直接切（並提示「已切到…」）、問使用者「要改用…嗎？」。 */
enum class AudioReaction { NONE, SWITCHED, ASK }

/**
 * 收音、聲音要用哪個裝置（Android、iOS 共用）。平台只負責列出現在連著的裝置、真的去切換。
 *
 * 規則：
 * - 自動（沒選過）：收音挑最好的「非藍牙」麥克風（USB > 有線 > 手機）；藍牙麥克風是電話音質，要使用者自己點。
 *   聲音跟著耳機走（藍牙、助聽器、有線、USB），沒有就手機喇叭；聽筒只在通話用，而且要自己點。
 * - 藍牙麥克風會把藍牙切到通話通道 → 聲音也從同一副耳機出來。
 * - 通話中藍牙一定是收音、聲音同一副（系統一次只給一組通話裝置）。
 * - 使用者點的那一邊優先；跟另一邊衝突就把另一邊改回自動（[select]）。
 * - 通話只列能講電話的藍牙（有麥克風的那種；藍牙喇叭只能播放，不列）。
 * - 手錶只能用在錄音、而且要在開始前選（手錶自己錄，錄完傳回手機）：只在沒在錄音、翻譯、通話時列出；
 *   選了手錶但現在在翻譯或通話 → 照自動挑，不算「沒連著」。
 */
object AudioRoute {
    fun key(kind: AudioKind, name: String): String = kind.name.lowercase() + ":" + name

    /** 舊版設定「車上／藍牙」：任何藍牙麥克風都算。 */
    const val ANY_BLUETOOTH = "bluetooth:*"

    fun matches(saved: String, d: AudioDev): Boolean =
        saved == d.key || (saved == ANY_BLUETOOTH && d.kind == AudioKind.BLUETOOTH)

    private fun inputRank(k: AudioKind) = when (k) {
        AudioKind.USB -> 0; AudioKind.WIRED -> 1; AudioKind.PHONE -> 2; AudioKind.BLUETOOTH -> 3; AudioKind.WATCH -> 9; else -> 4
    }
    private fun outputRank(k: AudioKind) = when (k) {
        AudioKind.BLUETOOTH -> 0; AudioKind.HEARING_AID -> 1; AudioKind.WIRED -> 2; AudioKind.USB -> 3
        AudioKind.PHONE -> 4; AudioKind.EARPIECE -> 5; AudioKind.WATCH -> 9
    }

    /**
     * 這個情境列得出來的聲音裝置：聽筒只在通話；通話的藍牙要有同名的麥克風（耳機、車上），藍牙喇叭只能播放、不列。
     * [inputs] 沒給就不檢查藍牙。
     */
    fun outputsFor(scene: AudioScene, outputs: List<AudioDev>, inputs: List<AudioDev>? = null): List<AudioDev> =
        if (scene == AudioScene.CALL) outputs.filter { o ->
            o.kind != AudioKind.BLUETOOTH || inputs == null || inputs.any { it.kind == AudioKind.BLUETOOTH && it.name == o.name }
        } else outputs.filter { it.kind != AudioKind.EARPIECE }

    /** 這個情境列得出來的收音裝置：手錶只在還沒開始（沒在錄音、翻譯、通話）時列出。 */
    fun inputsFor(scene: AudioScene, inputs: List<AudioDev>): List<AudioDev> =
        if (scene == AudioScene.READ) inputs else inputs.filter { it.kind != AudioKind.WATCH }

    fun autoInput(inputs: List<AudioDev>): AudioDev? =
        inputs.filter { it.kind != AudioKind.BLUETOOTH && it.kind != AudioKind.WATCH }.minByOrNull { inputRank(it.kind) }
            ?: inputs.firstOrNull { it.kind != AudioKind.WATCH }

    fun autoOutput(outputs: List<AudioDev>): AudioDev? =
        outputs.filter { it.kind != AudioKind.EARPIECE }.minByOrNull { outputRank(it.kind) } ?: outputs.firstOrNull()

    /** 同一副藍牙耳機的另一邊（名字一樣；名字對不上而且只有一個藍牙才用它，免得挑到藍牙喇叭）。 */
    private fun twin(d: AudioDev, list: List<AudioDev>): AudioDev? {
        val bt = list.filter { it.kind == AudioKind.BLUETOOTH }
        return bt.firstOrNull { it.name == d.name } ?: bt.singleOrNull()
    }

    /** 現在要用哪個收音、哪個聲音。 */
    fun choose(scene: AudioScene, inputs: List<AudioDev>, outputs: List<AudioDev>, pick: AudioPick): AudioChoice {
        val ins = inputsFor(scene, inputs)
        val outs = outputsFor(scene, outputs, inputs)
        val pickedIn = pick.input?.let { s -> ins.firstOrNull { matches(s, it) } }
        val pickedOut = pick.output?.let { s -> outs.firstOrNull { matches(s, it) } }
        var input = pickedIn ?: autoInput(ins)
        var output = pickedOut ?: autoOutput(outs)
        if (input?.kind == AudioKind.BLUETOOTH) {
            // 藍牙麥克風 → 通話通道：聲音也走同一副耳機
            twin(input, outs)?.let { output = it }
        } else if (scene == AudioScene.CALL && output?.kind == AudioKind.BLUETOOTH) {
            // 通話中聲音走藍牙 → 收音也用那副耳機的麥克風
            val o = output!!
            twin(o, ins)?.let { input = it }
        }
        return AudioChoice(input, output,
            // 選了手錶但現在不是錄音前（翻譯、通話）：本來就不用手錶，不算沒連著
            inputMissing = pick.input != null && pickedIn == null &&
                !(pick.input.startsWith("watch:") && scene != AudioScene.READ && inputs.any { it.kind == AudioKind.WATCH }),
            outputMissing = pick.output != null && pickedOut == null)
    }

    /** 使用者點了一個裝置：回傳新的選擇（跟另一邊衝突的改回自動）。[dev] = null 表示那一邊改回自動。 */
    fun select(scene: AudioScene, pick: AudioPick, isInput: Boolean, dev: AudioDev?): AudioPick {
        val bt = dev?.kind == AudioKind.BLUETOOTH
        return if (isInput) {
            when {
                bt -> AudioPick(input = dev!!.key, output = null)              // 聲音跟著同一副耳機
                pick.output != null && pick.output.startsWith("bluetooth:") && scene == AudioScene.CALL ->
                    AudioPick(input = dev?.key, output = null)                  // 通話：不能一邊藍牙一邊別的
                else -> pick.copy(input = dev?.key)
            }
        } else {
            val inBt = pick.input?.startsWith("bluetooth:") == true
            when {
                inBt && !bt -> AudioPick(input = null, output = dev?.key)       // 藍牙麥克風會把聲音拉回耳機 → 收音改回自動
                bt && scene == AudioScene.CALL -> AudioPick(input = null, output = dev!!.key)
                else -> pick.copy(output = dev?.key)
            }
        }
    }

    /**
     * 裝置剛連上（[before] → [after] 是選出來的結果）：
     * 自動選到新的就 SWITCHED（提示「已切到…」）；新的是藍牙麥克風（自動不會選它）而且在錄音或翻譯 → ASK。
     */
    fun reactToNew(scene: AudioScene, added: AudioDev, isInput: Boolean, before: AudioChoice, after: AudioChoice): AudioReaction {
        val nowUsed = if (isInput) after.input else after.output
        val wasUsed = if (isInput) before.input else before.output
        if (nowUsed?.key == added.key && wasUsed?.key != added.key) return AudioReaction.SWITCHED
        if (isInput && added.kind == AudioKind.BLUETOOTH && scene != AudioScene.CALL && scene != AudioScene.READ &&
            after.input?.key != added.key) return AudioReaction.ASK
        return AudioReaction.NONE
    }

    /** 給人看的名字。 */
    fun label(d: AudioDev, isInput: Boolean, text: TalkText): String = when (d.kind) {
        AudioKind.PHONE -> if (isInput) text.t("手機麥克風") else text.t("手機喇叭")
        AudioKind.EARPIECE -> text.t("聽筒")
        AudioKind.WATCH -> d.name.ifBlank { text.t("手錶") }
        else -> d.name.ifBlank {
            when (d.kind) {
                AudioKind.BLUETOOTH -> text.t("藍牙耳機")
                AudioKind.WIRED -> if (isInput) text.t("有線麥克風") else text.t("有線耳機")
                AudioKind.USB -> if (isInput) text.t("USB 麥克風") else text.t("USB 音訊")
                else -> text.t("助聽器")
            }
        }
    }

    /** 按鈕上的一行：「🎤 收音麥克風 · 🔊 AirPods」。 */
    fun summary(c: AudioChoice, text: TalkText): String =
        "🎤 " + (c.input?.let { label(it, true, text) } ?: text.t("沒有麥克風")) +
            " · 🔊 " + (c.output?.let { label(it, false, text) } ?: text.t("手機喇叭"))

    /** 選的沒連著時的提示（一次）；沒事回 null。 */
    fun fallbackNote(c: AudioChoice, text: TalkText): String? = when {
        c.inputMissing -> text.t("選的麥克風沒有連著，改用{0}", c.input?.let { label(it, true, text) } ?: text.t("手機麥克風"))
        c.outputMissing -> text.t("選的耳機沒有連著，改用{0}", c.output?.let { label(it, false, text) } ?: text.t("手機喇叭"))
        else -> null
    }
}
