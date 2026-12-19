package com.example.wristai.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.wristai.R
import com.example.wristai.Settings
import com.example.wristai.ai.AiConfig
import com.example.wristai.ai.AiConfig.LlmKind
import com.example.wristai.ai.AiConfig.SttKind
import com.example.wristai.ai.Http
import com.example.wristai.ai.LocalHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * AI 模型（2026-12-20 哈哈做真頁；原 V2Personal 的 "models" 只是預覽文案）。
 * 沿用舊版 AiConfig 的設定與判斷（同一個 wristai_settings 檔）：
 * - AI 模式：雲端 Gemini（免費）／本地 Galaxy AI／私有主機（大D的主機）／進階：語音辨識＋報告模型
 * - 金鑰：Gemini（Settings.geminiKey，輸入即存）、組合式各服務（AiConfig.get/set，輸入即存）、Claude（Settings.apiKey）
 * - 「立即驗證」：用各家最輕的列表端點確認金鑰（Gemini models、OpenAI models、Anthropic models、百煉 models）；
 *   沒有即時端點的（訊飛、Llama、星火）只確認欄位有填，並如實寫「未驗線」。大D的主機沿用 LocalHostSection。
 * 版面用 V2 元件（DailyTitle／DCard／DActionRow／DTog／DActionButton）；入口：我的 › 模型選擇（route "models"）、
 * 記錄 › 錄音明細「去「我的 › AI 模型」」。
 */
@Composable internal fun AiModelsPage(back: () -> Unit, open: (String) -> Unit, legacySetup: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var advanced by remember { mutableStateOf(false) }
    var hostChosen by remember { mutableStateOf(false) }
    var verify by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var verifying by remember { mutableStateOf(false) }
    // 每張卡自己的「驗證金鑰」結果（key：gemini／stt／llm）
    var cardBusy by remember { mutableStateOf("") }
    var cardMsg by remember { mutableStateOf<Pair<String, Pair<Boolean, String>>?>(null) }
    fun runCard(key: String, work: (Context) -> Pair<Boolean, String>) {
        if (cardBusy.isNotBlank()) return
        cardBusy = key; cardMsg = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { work(ctx) }.getOrElse { false to "驗證失敗：{0}".trf(it.message ?: it.javaClass.simpleName) } }
            cardMsg = key to r; cardBusy = ""
        }
    }
    fun changed() { tick++ }
    val mode = AiConfig.mode(ctx)
    val stt = AiConfig.sttKind(ctx)
    val llm = AiConfig.llmKind(ctx)
    fun openUrl(url: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    val simple = when {
        LocalHost.configured(ctx) && !LocalHost.paused(ctx) -> 2
        hostChosen -> 2
        mode == AiConfig.MODE_DEVICE && AiConfig.explicit(ctx) -> 1
        else -> 0
    }
    if (tick < 0) return

    Column(Modifier.fillMaxWidth().testTag("aiModelsPage"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DailyTitle("‹ " + "返回".tr, R.raw.v2_bolt, "AI 模型".tr, "選引擎 · 填金鑰".tr, onBack = back)

        // 目前狀態 ＋ 立即驗證
        DCard(tag = "ai:status") {
            DH4("目前用哪個引擎".tr)
            Label(engineSummary(ctx, mode, stt, llm), 15f, Daily.navy, 900, 22f, modifier = Modifier.padding(top = 4.dp))
            val ready = AiConfig.canReport(ctx)
            Label(if (ready) "✓ 可以產生 AI 報告".tr else "⚠ 還不能產生 AI 報告：{0}".trf(notReadyReason(ctx, mode, stt, llm)),
                13f, if (ready) Daily.green else Daily.goldText, 700, 19f, modifier = Modifier.padding(top = 4.dp))
            DActionButton(if (verifying) "驗證中…".tr else "立即驗證".tr, "ai:verify", tone = 1, Modifier.padding(top = 8.dp)) {
                if (verifying) return@DActionButton
                verifying = true; verify = null
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { verifyEngine(ctx) }.getOrElse { false to "驗證失敗：{0}".trf(it.message ?: it.javaClass.simpleName) } }
                    verify = r; verifying = false
                }
            }
            verify?.let { (ok, msg) ->
                Label((if (ok) "✓ " else "✗ ") + msg, 13f, if (ok) Daily.green else Daily.dangerInk, 700, 19f, modifier = Modifier.padding(top = 6.dp).testTag("ai:verifyResult"))
            }
            Label("驗證只是用最輕的「列出模型」呼叫確認金鑰可用，不會送你的錄音或紀錄出去。".tr, 12f, Daily.muted, 500, 17.4f, modifier = Modifier.padding(top = 6.dp))
        }

        // AI 模式（2026-12-20 Dylan：原來排順的模型都要放進來 大D 內建 → Gemini → Groq → OpenRouter／Qwen）
        val pipeline = simple == 0 && mode == AiConfig.MODE_PIPELINE
        DCard(tag = "ai:mode") {
            DH4("AI 模式".tr)
            DP("順序：大D 內建（預設）→ Gemini（推薦）→ Groq（不訓練）→ OpenRouter／Qwen（進階）；下面是本地與進階組合。".tr)
            ModeRow(simple == 2, "🖥 " + "大D 內建（大D的主機，免費）".tr, "用你自己的電腦跑 AI：免費、錄音不出你的設備".tr, "ai:mode:host") {
                LocalHost.setPaused(ctx, false); hostChosen = true; changed()
            }
            ModeRow(simple == 0 && mode != AiConfig.MODE_PIPELINE, "☁ " + "雲端（Gemini，免費）".tr, "最簡單：填一把免費金鑰，錄完自動產生報告與分說話者逐字稿".tr, "ai:mode:gemini") {
                LocalHost.setPaused(ctx, true); hostChosen = false
                if (mode == AiConfig.MODE_DEVICE || !AiConfig.explicit(ctx) || mode == AiConfig.MODE_PIPELINE) AiConfig.setMode(ctx, AiConfig.MODE_GEMINI)
                changed()
            }
            ModeRow(pipeline && llm == LlmKind.GROQ, "⚡ " + "Groq（不訓練，免費）".tr, "開源模型，速度快；免費額度拿來讀逐字稿、寫報告（語音辨識另外設）".tr, "ai:mode:groq") {
                LocalHost.setPaused(ctx, true); hostChosen = false
                AiConfig.setLlmKind(ctx, LlmKind.GROQ); AiConfig.setMode(ctx, AiConfig.MODE_PIPELINE); changed()
            }
            ModeRow(pipeline && llm == LlmKind.OPENROUTER, "🌐 " + "OpenRouter／Qwen（進階）".tr, "一個金鑰打多家開源模型（Qwen 等），讀逐字稿、寫報告".tr, "ai:mode:openrouter") {
                LocalHost.setPaused(ctx, true); hostChosen = false
                AiConfig.setLlmKind(ctx, LlmKind.OPENROUTER); AiConfig.setMode(ctx, AiConfig.MODE_PIPELINE); changed()
            }
            ModeRow(simple == 1, "📱 " + "本地（Galaxy AI）".tr, "錄音不上傳，存入三星錄音機後在手機上轉錄／摘要；適合機密內容".tr, "ai:mode:device") {
                LocalHost.setPaused(ctx, true); hostChosen = false
                AiConfig.setMode(ctx, AiConfig.MODE_DEVICE); changed()
            }
            ModeRow(pipeline && llm !in listOf(LlmKind.GROQ, LlmKind.OPENROUTER), "⚙ " + "進階：語音辨識＋報告模型".tr, "阿里百煉、科大訊飛、OpenAI、Meta、Claude、Groq、OpenRouter 自由搭配".tr, "ai:mode:pipeline") {
                LocalHost.setPaused(ctx, true); hostChosen = false
                AiConfig.setMode(ctx, AiConfig.MODE_PIPELINE); changed()
            }
            DP("現在是選一家用；額度用完或失敗時，要手動回來換一家（自動切下一順位還沒接）。".tr, Modifier.padding(top = 8.dp))
        }

        if (simple == 2) {
            Label("大D的主機設定".tr, 15f, Daily.navy, 900, 21f)
            LocalHostSection()
            return@Column
        }

        if (simple == 0 && mode != AiConfig.MODE_PIPELINE) {
            // Gemini 金鑰
            DCard(tag = "ai:gemini") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DH4("Google Gemini".tr)
                    Spacer(Modifier.weight(1f))
                    Label(if (Settings.geminiKey(ctx).isNotBlank()) "✓ 已設定金鑰".tr else "尚未設定金鑰".tr, 12.2f,
                        if (Settings.geminiKey(ctx).isNotBlank()) Daily.green else Daily.muted, 800, 17f)
                }
                DP("免費 · 直接聆聽錄音，產生報告與分說話者逐字稿。金鑰只存在這支手機。".tr)
                AiSecretField("Gemini API Key".tr, Settings.geminiKey(ctx), "ai:geminiKey", "ai:geminiShow") { Settings.setGeminiKey(ctx, it); verify = null; changed() }
                DActionButton("🔑 " + "免費取得金鑰（Google 帳號登入）→".tr, "ai:geminiGet", tone = 2, Modifier.padding(top = 8.dp)) { openUrl("https://aistudio.google.com/apikey") }
                DActionButton(if (cardBusy == "gemini") "驗證中…".tr else "✓ " + "驗證 Gemini 金鑰".tr, "ai:verifyGemini", tone = 1, Modifier.padding(top = 8.dp)) { runCard("gemini", ::verifyGemini) }
                CardVerify("gemini", cardMsg)
                DP("免費方案每日次數有限；錄音內容會被 Google 用於改進產品。機密內容建議用本地（Galaxy AI）或大D的主機。".tr, Modifier.padding(top = 6.dp))
            }
        }

        if (simple == 0 && mode == AiConfig.MODE_PIPELINE) {
            // ① 語音辨識
            DCard(tag = "ai:stt") {
                DH4("① 語音辨識".tr)
                DP("把錄音轉成逐字稿，並分辨不同說話者。".tr)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SttKind.entries.forEach { k ->
                        DTog(k.label, on = k == stt, tag = "ai:stt:${k.name}", minWidth = 0f) { AiConfig.setSttKind(ctx, k); verify = null; changed() }
                    }
                }
                Label(stt.detail, 12.2f, Daily.muted, 500, 17.4f, modifier = Modifier.padding(top = 4.dp))
                when (stt) {
                    SttKind.FUNASR -> {
                        AiDashscope(ctx) { verify = null; changed() }
                        AiPlainField("模型（留空用預設 {0}）".trf(AiConfig.DEFAULT_MODELS["funasr"] ?: ""), AiConfig.get(ctx, "model_funasr"), "ai:model:funasr") { AiConfig.set(ctx, "model_funasr", it); verify = null; changed() }
                    }
                    SttKind.IFLYTEK -> {
                        AiPlainField("訊飛 APPID".tr, AiConfig.get(ctx, "iflytek_appid"), "ai:iflytekAppid") { AiConfig.set(ctx, "iflytek_appid", it); verify = null; changed() }
                        AiSecretField("錄音文件轉寫 SecretKey".tr, AiConfig.get(ctx, "iflytek_secret"), "ai:iflytekSecret", "ai:iflytekShow") { AiConfig.set(ctx, "iflytek_secret", it); verify = null; changed() }
                        DActionButton("訊飛開放平台 → 錄音文件轉寫".tr, "ai:iflytekGet", tone = 1, Modifier.padding(top = 8.dp)) { openUrl("https://console.xfyun.cn/") }
                    }
                    SttKind.OPENAI -> {
                        AiSecretField("OpenAI API Key".tr, AiConfig.get(ctx, "openai_key"), "ai:openaiKey", "ai:openaiShow") { AiConfig.set(ctx, "openai_key", it); verify = null; changed() }
                        AiPlainField("模型（留空用預設 {0}）".trf(AiConfig.DEFAULT_MODELS["openai_stt"] ?: ""), AiConfig.get(ctx, "model_openai_stt"), "ai:model:openaiStt") { AiConfig.set(ctx, "model_openai_stt", it); verify = null; changed() }
                        DActionButton("取得 OpenAI 金鑰 →".tr, "ai:openaiGet", tone = 1, Modifier.padding(top = 8.dp)) { openUrl("https://platform.openai.com/api-keys") }
                    }
                }
                DActionButton(if (cardBusy == "stt") "驗證中…".tr else "✓ " + "驗證語音辨識金鑰".tr, "ai:verifyStt", tone = 1, Modifier.padding(top = 8.dp)) { runCard("stt") { verifySttKey(it) } }
                CardVerify("stt", cardMsg)
            }
            // ② 報告模型
            DCard(tag = "ai:llm") {
                DH4("② 報告模型".tr)
                DP("讀逐字稿，整理摘要、說話者、重點、待辦。".tr)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LlmKind.entries.forEach { k ->
                        DTog(k.label, on = k == llm, tag = "ai:llm:${k.name}", minWidth = 0f) { AiConfig.setLlmKind(ctx, k); verify = null; changed() }
                    }
                }
                Label(llm.detail, 12.2f, Daily.muted, 500, 17.4f, modifier = Modifier.padding(top = 4.dp))
                when (llm) {
                    LlmKind.QWEN -> {
                        if (stt == SttKind.FUNASR) DP("跟語音辨識共用同一把百煉金鑰。".tr)
                        else AiDashscope(ctx) { verify = null; changed() }
                        AiPlainField("模型（留空用預設 {0}）".trf(AiConfig.DEFAULT_MODELS["qwen"] ?: ""), AiConfig.get(ctx, "model_qwen"), "ai:model:qwen") { AiConfig.set(ctx, "model_qwen", it); verify = null; changed() }
                    }
                    LlmKind.SPARK -> {
                        AiSecretField("星火 APIPassword（HTTP 服務）".tr, AiConfig.get(ctx, "spark_password"), "ai:sparkPassword", "ai:sparkShow") { AiConfig.set(ctx, "spark_password", it); verify = null; changed() }
                        AiPlainField("模型（4.0Ultra / max-32k / pro-128k / lite…）".tr, AiConfig.get(ctx, "model_spark"), "ai:model:spark") { AiConfig.set(ctx, "model_spark", it); verify = null; changed() }
                        DActionButton("訊飛開放平台 → 星火大模型 →".tr, "ai:sparkGet", tone = 1, Modifier.padding(top = 8.dp)) { openUrl("https://console.xfyun.cn/") }
                    }
                    LlmKind.LLAMA -> {
                        AiSecretField("Llama API Key".tr, AiConfig.get(ctx, "llama_key"), "ai:llamaKey", "ai:llamaShow") { AiConfig.set(ctx, "llama_key", it); verify = null; changed() }
                        AiPlainField("模型（留空用預設 {0}）".trf(AiConfig.DEFAULT_MODELS["llama"] ?: ""), AiConfig.get(ctx, "model_llama"), "ai:model:llama") { AiConfig.set(ctx, "model_llama", it); verify = null; changed() }
                        AiPlainField("端點（留空用 {0}）".trf(AiConfig.DEFAULT_LLAMA_BASE), AiConfig.get(ctx, "llama_base"), "ai:llamaBase") { AiConfig.set(ctx, "llama_base", it); verify = null; changed() }
                        DP("也可以填其他提供 Llama 的 OpenAI 相容服務端點。".tr, Modifier.padding(top = 4.dp))
                        DActionButton("Meta Llama API →".tr, "ai:llamaGet", tone = 1, Modifier.padding(top = 8.dp)) { openUrl("https://llama.developer.meta.com/") }
                    }
                    LlmKind.OPENAI -> {
                        if (stt == SttKind.OPENAI) DP("跟語音辨識共用同一把 OpenAI 金鑰。".tr)
                        else AiSecretField("OpenAI API Key".tr, AiConfig.get(ctx, "openai_key"), "ai:openaiKey2", "ai:openaiShow2") { AiConfig.set(ctx, "openai_key", it); verify = null; changed() }
                        AiPlainField("模型（留空用預設 {0}）".trf(AiConfig.DEFAULT_MODELS["openai"] ?: ""), AiConfig.get(ctx, "model_openai"), "ai:model:openai") { AiConfig.set(ctx, "model_openai", it); verify = null; changed() }
                    }
                    LlmKind.CLAUDE -> {
                        AiSecretField("Claude API Key".tr, Settings.apiKey(ctx), "ai:claudeKey", "ai:claudeShow") { Settings.setApiKey(ctx, it); verify = null; changed() }
                        AiPlainField("模型（留空用預設 {0}）".trf(AiConfig.DEFAULT_MODELS["claude"] ?: ""), AiConfig.get(ctx, "model_claude"), "ai:model:claude") { AiConfig.set(ctx, "model_claude", it); verify = null; changed() }
                        DActionButton("取得 Claude 金鑰 →".tr, "ai:claudeGet", tone = 1, Modifier.padding(top = 8.dp)) { openUrl("https://console.anthropic.com/settings/keys") }
                    }
                    LlmKind.GROQ -> {
                        AiSecretField("Groq API Key".tr, AiConfig.get(ctx, "groq_key"), "ai:groqKey", "ai:groqShow") { AiConfig.set(ctx, "groq_key", it); verify = null; changed() }
                        AiPlainField("模型（留空用預設 {0}）".trf(AiConfig.DEFAULT_MODELS["groq"] ?: ""), AiConfig.get(ctx, "model_groq"), "ai:model:groq") { AiConfig.set(ctx, "model_groq", it); verify = null; changed() }
                        DActionButton("取得 Groq 金鑰 →".tr, "ai:groqGet", tone = 1, Modifier.padding(top = 8.dp)) { openUrl("https://console.groq.com/keys") }
                        DP("Groq 的免費方案不拿你的資料訓練；報告模型與語音辨識分開，上面 ① 也要填一家。".tr, Modifier.padding(top = 6.dp))
                    }
                    LlmKind.OPENROUTER -> {
                        AiSecretField("OpenRouter API Key".tr, AiConfig.get(ctx, "openrouter_key"), "ai:openrouterKey", "ai:openrouterShow") { AiConfig.set(ctx, "openrouter_key", it); verify = null; changed() }
                        AiPlainField("模型（留空用預設 {0}）".trf(AiConfig.DEFAULT_MODELS["openrouter"] ?: ""), AiConfig.get(ctx, "model_openrouter"), "ai:model:openrouter") { AiConfig.set(ctx, "model_openrouter", it); verify = null; changed() }
                        DActionButton("取得 OpenRouter 金鑰 →".tr, "ai:openrouterGet", tone = 1, Modifier.padding(top = 8.dp)) { openUrl("https://openrouter.ai/keys") }
                        DP("模型代號可用 OpenRouter 站上的任何模型（例：qwen/qwen-2.5-72b-instruct）；上面 ① 也要填一家語音辨識。".tr, Modifier.padding(top = 6.dp))
                    }
                }
                DActionButton(if (cardBusy == "llm") "驗證中…".tr else "✓ " + "驗證報告模型金鑰".tr, "ai:verifyLlm", tone = 1, Modifier.padding(top = 8.dp)) { runCard("llm", ::verifyLlmKey) }
                CardVerify("llm", cardMsg)
            }
            val missing = AiConfig.pipelineMissing(ctx)
            DCard(tag = "ai:pipeline") {
                Label(if (missing == null) "✓ 設定完成：{0} ＋ {1}".trf(stt.label, llm.label) else "⚠ " + missing, 13.2f,
                    if (missing == null) Daily.green else Daily.goldText, 800, 19f)
                DP("錄音與逐字稿會上傳到你選的服務商處理，各家的資料政策不同；金鑰只存在這支手機。".tr, Modifier.padding(top = 4.dp))
            }
        }

        if (simple == 1) {
            DCard(tag = "ai:device") {
                DH4("Galaxy AI · 錄音不離開手機".tr)
                DP("錄音存入三星「錄音機」，在錄音機用 Galaxy AI 轉錄／摘要（可設為僅在裝置上處理）。大D 不會自動產生 AI 報告，也不用填金鑰。".tr)
            }
        }

        // 自備金鑰同意 ＋ 其他
        DCard(tag = "ai:other") {
            val prefs = ctx.getSharedPreferences("v2-assistants", 0)
            val consent = prefs.getBoolean("ownApiConsent", false)
            DActionRow((if (consent) "☑ " else "☐ ") + "我同意使用自備 API 金鑰".tr, "一次同意整條備援鏈；費用自付、資料送該廠商、免費額度可能被訓練".tr, "ai:consent", tone = if (consent) 2 else 1) {
                prefs.edit().putBoolean("ownApiConsent", !consent).apply(); changed()
            }
            DActionRow("AI 狀態一覽 ›".tr, "各引擎可用情形、目前引擎、還缺什麼".tr, "ai:goStatus", tone = 0, chevron = true, Modifier.padding(top = 8.dp)) { open("aistate") }
            DActionRow("更多設定（舊版設定頁）›".tr, "大D的主機配對、舊版 AI 引擎與其他設定".tr, "ai:legacy", tone = 1, chevron = true, Modifier.padding(top = 8.dp)) { legacySetup() }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** AI 狀態一覽（route "aistate"）：真的讀設定，不寫死。 */
@Composable internal fun AiStatusPage(back: () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    if (tick < 0) return
    val mode = AiConfig.mode(ctx)
    val stt = AiConfig.sttKind(ctx)
    val llm = AiConfig.llmKind(ctx)
    val gem = Settings.geminiKey(ctx).isNotBlank()
    val claude = Settings.apiKey(ctx).isNotBlank()
    Column(Modifier.fillMaxWidth().testTag("aiStatusPage"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DailyTitle("‹ " + "返回".tr, R.raw.v2_bolt, "AI 狀態".tr, "可用情形一覽".tr, onBack = back)
        DCard(tag = "ais:list") {
            DH4("各引擎狀態".tr)
            StatusLine("手機端側（本機處理）".tr, "可用".tr, true)
            StatusLine("大D 內建（你的主機）".tr, when {
                LocalHost.active(ctx) -> "已連線".tr
                LocalHost.configured(ctx) -> "已設定但暫停".tr
                else -> "未連線".tr
            }, LocalHost.active(ctx))
            StatusLine("Gemini 免費金鑰".tr, if (gem) "已設定金鑰".tr else "尚未設定金鑰".tr, gem)
            StatusLine("Claude 金鑰".tr, if (claude) "已設定金鑰".tr else "尚未設定金鑰".tr, claude)
            StatusLine("組合式（{0} ＋ {1}）".trf(stt.label, llm.label), AiConfig.pipelineMissing(ctx) ?: "設定完成".tr, AiConfig.pipelineMissing(ctx) == null)
            Label("目前引擎：".tr + engineSummary(ctx, mode, stt, llm), 13.2f, Daily.navy, 800, 19f, modifier = Modifier.padding(top = 8.dp))
            Label((if (AiConfig.canReport(ctx)) "✓ 可以產生 AI 報告".tr else "⚠ 還不能產生 AI 報告：{0}".trf(notReadyReason(ctx, mode, stt, llm))), 13f,
                if (AiConfig.canReport(ctx)) Daily.green else Daily.goldText, 700, 19f, modifier = Modifier.padding(top = 4.dp))
            DP("全鏈失敗時記錄會停在「整理中」，等設定好再按重新產生。".tr, Modifier.padding(top = 6.dp))
            DActionButton("重新檢查".tr, "ais:recheck", tone = 1, Modifier.padding(top = 8.dp)) { tick++ }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable private fun StatusLine(name: String, value: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(if (ok) "● " else "○ ", 13f, if (ok) Daily.green else Daily.muted, 900, 19f, literal = true)
        Label(name, 13.6f, Daily.navy, 700, 19.5f, modifier = Modifier.weight(1f))
        Label(value, 12.6f, if (ok) Daily.green else Daily.muted, 700, 18f)
    }
}

/** 模式列（按鈕卡：選中＝綠底綠框，其他＝淺藍底藍框）。 */
@Composable private fun ModeRow(selected: Boolean, title: String, detail: String, tag: String, click: () -> Unit) {
    DActionRow((if (selected) "✓ " else "") + title, detail, tag, tone = if (selected) 2 else 1, modifier = Modifier.padding(top = 8.dp), click = click)
}

/** 祕密欄位（金鑰）：密碼遮罩＋顯示／隱藏切換；改了就存。 */
@Composable private fun AiSecretField(label: String, value: String, tag: String, showTag: String, onChange: (String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 8.dp)) {
        OutlinedTextField(value, { onChange(it.take(300)) }, Modifier.fillMaxWidth().testTag(tag),
            label = { Text(label) }, singleLine = true,
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            shape = Paper.round(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Daily.azure, unfocusedBorderColor = Daily.line,
                focusedLabelColor = Daily.azure, unfocusedLabelColor = Daily.muted, cursorColor = Daily.azure,
                focusedTextColor = Daily.navy, unfocusedTextColor = Daily.navy,
                focusedContainerColor = Daily.card, unfocusedContainerColor = Daily.card))
        DTog((if (show) "隱藏".tr else "顯示".tr), tag = showTag, minWidth = 0f, modifier = Modifier.padding(top = 4.dp)) { show = !show }
    }
}

/** 一般欄位：改了就存。 */
@Composable private fun AiPlainField(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    var v by remember(value) { mutableStateOf(value) }
    OutlinedTextField(v, { v = it.take(300); onChange(it) }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag(tag),
        label = { Text(label) }, singleLine = true, shape = Paper.round(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Daily.azure, unfocusedBorderColor = Daily.line,
            focusedLabelColor = Daily.azure, unfocusedLabelColor = Daily.muted, cursorColor = Daily.azure,
            focusedTextColor = Daily.navy, unfocusedTextColor = Daily.navy,
            focusedContainerColor = Daily.card, unfocusedContainerColor = Daily.card))
}

/** 百煉：區域＋金鑰（Fun-ASR 與通義千問共用）。 */
@Composable private fun AiDashscope(ctx: Context, onChange: () -> Unit) {
    val region = AiConfig.dashscopeRegion(ctx)
    Label("百煉區域（兩區金鑰不通用）".tr, 12.6f, Daily.navy, 800, 18f, modifier = Modifier.padding(top = 8.dp))
    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DTog("國際（新加坡）".tr, on = region != "cn", tag = "ai:ds:region:intl", minWidth = 0f) { AiConfig.set(ctx, "dashscope_region", "intl"); onChange() }
        DTog("中國大陸（北京）".tr, on = region == "cn", tag = "ai:ds:region:cn", minWidth = 0f) { AiConfig.set(ctx, "dashscope_region", "cn"); onChange() }
    }
    AiSecretField("阿里雲百煉 API Key".tr, AiConfig.get(ctx, "dashscope_key"), "ai:dashscopeKey", "ai:dashscopeShow") { AiConfig.set(ctx, "dashscope_key", it); onChange() }
    DActionButton("阿里雲百煉控制台 → API Key".tr, "ai:dashscopeGet", tone = 1, Modifier.padding(top = 8.dp)) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(
                if (region == "cn") "https://bailian.console.aliyun.com/" else "https://modelstudio.console.alibabacloud.com/")))
        }
    }
}

private fun engineSummary(ctx: Context, mode: String, stt: SttKind, llm: LlmKind): String = when {
    LocalHost.active(ctx) -> "大D 的主機（免費）".tr
    mode == AiConfig.MODE_DEVICE && AiConfig.explicit(ctx) -> "本地（Galaxy AI）".tr
    mode == AiConfig.MODE_DEVICE && !AiConfig.explicit(ctx) && Settings.apiKey(ctx).isNotBlank() -> "Claude（舊版設定）".tr
    mode == AiConfig.MODE_PIPELINE -> "組合式：{0} ＋ {1}".trf(stt.label, llm.label)
    else -> "Google Gemini（免費）".tr
}

/** 為什麼現在還不能產生報告（給狀態列與 AI 狀態頁共用）。 */
private fun notReadyReason(ctx: Context, mode: String, stt: SttKind, llm: LlmKind): String = when {
    LocalHost.active(ctx) -> "大D 的主機".tr
    mode == AiConfig.MODE_DEVICE && AiConfig.explicit(ctx) -> "選了「本地（Galaxy AI）」，大D 不會自動產生報告；改選雲端或大D的主機即可".tr
    mode == AiConfig.MODE_DEVICE -> "還沒填 Claude API Key（舊版）或是改選雲端".tr
    mode == AiConfig.MODE_PIPELINE -> AiConfig.pipelineMissing(ctx) ?: ""
    else -> "還沒填 Gemini API Key".tr
}

/**
 * 立即驗證（整條引擎）：用最輕的呼叫確認目前選的引擎可用（不送任何錄音、逐字稿或紀錄）。
 * 大D的主機→/v1/health；Gemini→列出模型；組合式→先驗語音辨識、再驗報告模型。
 * 沒有即時端點的服務（訊飛、星火、Llama）只確認欄位有填，寫明未驗線。
 */
internal fun verifyEngine(ctx: Context): Pair<Boolean, String> {
    if (LocalHost.active(ctx)) return verifyHost(ctx)
    val mode = AiConfig.mode(ctx)
    if (mode == AiConfig.MODE_DEVICE) {
        return true to (if (!AiConfig.explicit(ctx) && Settings.apiKey(ctx).isNotBlank()) "Claude 金鑰已設定（舊版設定）".tr
            else "本地（Galaxy AI）：不需要金鑰，大D 不會自動產生報告".tr)
    }
    if (mode == AiConfig.MODE_PIPELINE) {
        val a = verifySttKey(ctx)
        if (!a.first) return a
        val b = verifyLlmKey(ctx)
        return if (b.first) true to (a.second + "；" + b.second) else b
    }
    return verifyGemini(ctx)
}

/** 大D的主機：GET /v1/health（沿用 LocalHost.health；位址與存取碼就是主機的「金鑰」）。 */
internal fun verifyHost(ctx: Context): Pair<Boolean, String> = try {
    val h = LocalHost.health(ctx)
    if (h.ok) {
        val tag = listOfNotNull(h.asr, h.llm).joinToString(" ＋ ".tr)
        true to ("大D 的主機可用（{0}）".trf(tag.ifBlank { h.state ?: "ok" }))
    } else {
        val reason = h.error ?: h.state ?: "ok=false"
        false to "大D 的主機回應不正常：{0}".trf(reason)
    }
} catch (e: Exception) {
    false to "大D 的主機連不上：{0}".trf(e.message ?: e.javaClass.simpleName)
}

/** Gemini：GET /v1beta/models?pageSize=1&key=… */
internal fun verifyGemini(ctx: Context): Pair<Boolean, String> {
    val key = Settings.geminiKey(ctx)
    if (key.isBlank()) return false to "還沒填 Gemini API Key".tr
    return ping("Google Gemini".tr, "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1&key=" + Uri.encode(key), emptyMap())
}

/** 目前選的語音辨識服務（組合式 ①）。 */
internal fun verifySttKey(ctx: Context): Pair<Boolean, String> = when (AiConfig.sttKind(ctx)) {
    SttKind.FUNASR -> {
        if (AiConfig.get(ctx, "dashscope_key").isBlank()) false to "請填寫「{0}」的金鑰".trf(SttKind.FUNASR.label)
        else {
            val host = if (AiConfig.dashscopeRegion(ctx) == "cn") "https://dashscope.aliyuncs.com" else "https://dashscope-intl.aliyuncs.com"
            ping("阿里雲百煉".tr, "$host/compatible-mode/v1/models", mapOf("Authorization" to "Bearer " + AiConfig.get(ctx, "dashscope_key")))
        }
    }
    SttKind.IFLYTEK -> if (AiConfig.stt(ctx) == null) false to "請填寫「{0}」的金鑰".trf(SttKind.IFLYTEK.label)
    else true to "訊飛金鑰已填（APPID＋SecretKey）；這家沒有即時驗證，實際辨識時才知道".tr
    SttKind.OPENAI -> if (AiConfig.get(ctx, "openai_key").isBlank()) false to "請填寫「{0}」的金鑰".trf(SttKind.OPENAI.label)
    else ping("OpenAI".tr, "https://api.openai.com/v1/models", mapOf("Authorization" to "Bearer " + AiConfig.get(ctx, "openai_key")))
}

/** 目前選的報告模型（組合式 ②，也含 Groq、OpenRouter／Qwen）。 */
internal fun verifyLlmKey(ctx: Context): Pair<Boolean, String> = when (AiConfig.llmKind(ctx)) {
    LlmKind.QWEN -> {
        if (AiConfig.get(ctx, "dashscope_key").isBlank()) false to "請填寫「{0}」的金鑰".trf(LlmKind.QWEN.label)
        else {
            val host = if (AiConfig.dashscopeRegion(ctx) == "cn") "https://dashscope.aliyuncs.com" else "https://dashscope-intl.aliyuncs.com"
            ping("阿里雲百煉".tr, "$host/compatible-mode/v1/models", mapOf("Authorization" to "Bearer " + AiConfig.get(ctx, "dashscope_key")))
        }
    }
    LlmKind.OPENAI -> if (AiConfig.get(ctx, "openai_key").isBlank()) false to "請填寫「{0}」的金鑰".trf(LlmKind.OPENAI.label)
    else ping("OpenAI".tr, "https://api.openai.com/v1/models", mapOf("Authorization" to "Bearer " + AiConfig.get(ctx, "openai_key")))
    LlmKind.CLAUDE -> if (Settings.apiKey(ctx).isBlank()) false to "請填寫「{0}」的金鑰".trf(LlmKind.CLAUDE.label)
    else ping("Anthropic Claude".tr, "https://api.anthropic.com/v1/models", mapOf("x-api-key" to Settings.apiKey(ctx), "anthropic-version" to "2023-06-01"))
    LlmKind.GROQ -> if (AiConfig.get(ctx, "groq_key").isBlank()) false to "請填寫「{0}」的金鑰".trf(LlmKind.GROQ.label)
    else ping("Groq".tr, (AiConfig.get(ctx, "groq_base").ifBlank { AiConfig.DEFAULT_GROQ_BASE }).trimEnd('/') + "/models",
        mapOf("Authorization" to "Bearer " + AiConfig.get(ctx, "groq_key")))
    LlmKind.OPENROUTER -> if (AiConfig.get(ctx, "openrouter_key").isBlank()) false to "請填寫「{0}」的金鑰".trf(LlmKind.OPENROUTER.label)
    else ping("OpenRouter".tr, "https://openrouter.ai/api/v1/key", mapOf("Authorization" to "Bearer " + AiConfig.get(ctx, "openrouter_key")))
    else -> {   // 訊飛星火、Llama：沒有共用的「列出模型」端點，只確認欄位有填
        val ok = when (AiConfig.llmKind(ctx)) {
            LlmKind.SPARK -> AiConfig.get(ctx, "spark_password").isNotBlank()
            LlmKind.LLAMA -> AiConfig.get(ctx, "llama_key").isNotBlank()
            else -> false
        }
        if (!ok) false to "請填寫「{0}」的金鑰".trf(AiConfig.llmKind(ctx).label)
        else true to "{0} 金鑰已填；這家沒有即時驗證，實際產生報告時才知道".trf(AiConfig.llmKind(ctx).label)
    }
}

/** 每張卡自己的驗證結果（只有符合 key 的那張卡顯示）。 */
@Composable private fun CardVerify(key: String, msg: Pair<String, Pair<Boolean, String>>?) {
    if (msg?.first != key) return
    val (ok, text) = msg.second
    Label((if (ok) "✓ " else "✗ ") + text, 13f, if (ok) Daily.green else Daily.dangerInk, 700, 19f,
        modifier = Modifier.padding(top = 6.dp).testTag("ai:cardVerify:$key"))
}

/** 最小驗證呼叫：2xx 可用；401/403 金鑰被拒；其他 HTTP 或連線失敗照實回。 */
private fun ping(name: String, url: String, headers: Map<String, String>): Pair<Boolean, String> {
    val r = runCatching { Http.request(url, "GET", headers, null, null, 15_000) }.getOrElse {
        return false to "{0} 連線失敗：{1}".trf(name, it.message ?: it.javaClass.simpleName)
    }
    return when (r.code) {
        in 200..299 -> true to "{0} 金鑰有效（HTTP {1}）".trf(name, r.code)
        401, 403 -> false to "{0} 金鑰被拒（HTTP {1}）".trf(name, r.code)
        429 -> false to "{0} 額度用完或被限流（HTTP 429）".trf(name)
        else -> false to "{0} 回應 HTTP {1}".trf(name, r.code)
    }
}
