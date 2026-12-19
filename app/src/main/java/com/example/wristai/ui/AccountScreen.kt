package com.example.wristai.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.AccountDevice
import com.example.voiceai.talkcore.AccountRecoveryCode
import com.example.voiceai.talkcore.AccountServiceError
import com.example.voiceai.talkcore.ageBracket
import com.example.voiceai.talkcore.AgeBracket
import com.example.voiceai.talkcore.accountErrorText
import com.example.wristai.ui.theme.Brand
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import com.example.wristai.TalkStore
import com.example.wristai.PasskeyUnavailable
import com.example.wristai.createSystemPasskey
import com.example.wristai.getSystemPasskey
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.selection.SelectionContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * 「帳號與裝置」頁（V2 帳號註冊 M2 第一塊）。流程：
 * 入口（建立帳號／登入）→ 選出生年、月（沒有預設值）→ 系統 Passkey → 公開註冊
 * → 復原碼（只顯示這一次）→ 我的帳號／我的裝置／登出。
 *
 * 年齡判斷用 talkcore AccountAge（未滿：「目前無法建立帳號」、這台裝置 24 小時擋重填、
 * 不收集資料、不說明門檻）；錯誤字用 talkcore accountErrorText（iOS 共用）。
 * 登入及註冊皆先向主機取得單次 challenge。
 */

private const val STAGE_ENTRY = 0
private const val STAGE_AGE = 1
private const val STAGE_LOCKED = 2
private const val STAGE_BUSY = 3
private const val STAGE_RECOVERY = 4
private const val STAGE_HOME = 5

@Composable
fun AccountScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stage by remember {
        mutableIntStateOf(
            when {
                AccountStore.registered(context) -> STAGE_HOME
                AccountStore.lockoutActive(context) -> STAGE_LOCKED   // 24 小時內不再讓填出生年月（本機）
                else -> STAGE_ENTRY
            },
        )
    }
    var year by remember { mutableIntStateOf(-1) }
    var month by remember { mutableIntStateOf(-1) }
    var recoveryCode by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var devices by remember { mutableStateOf<List<AccountDevice>>(emptyList()) }
    var devicesFailed by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var revokeTarget by remember { mutableStateOf<AccountDevice?>(null) }
    var rescue by remember { mutableStateOf("") }
    var recovering by remember { mutableStateOf(false) }
    var confirmRescue by remember { mutableStateOf(false) }
    var logoutAsked by remember { mutableStateOf(false) }
    var confirmReissue by remember { mutableStateOf(false) }
    var reissueBusy by remember { mutableStateOf(false) }
    var reissued by remember { mutableStateOf<AccountRecoveryCode?>(null) }
    var reissuedCopied by remember { mutableStateOf(false) }
    var claimToken by remember { mutableStateOf<String?>(null) }
    var claimId by remember { mutableStateOf<String?>(null) }
    var claimPick by remember { mutableStateOf(false) }

    val cal = Calendar.getInstance()
    val nowYear = cal.get(Calendar.YEAR)
    val nowMonth = cal.get(Calendar.MONTH) + 1

    /** 送出註冊：Passkey → 公開註冊；未滿→本機擋 24 小時；錯誤→給使用者看的字。 */
    val submit = {
        stage = STAGE_BUSY
        errorMsg = null
        scope.launch {
            val result = try {
                val token = claimToken
                val begin = withContext(Dispatchers.IO) {
                    if (token != null) AccountClient.claimBegin(token) else AccountClient.begin(true)
                }
                val passkey = createSystemPasskey(context, begin)
                withContext(Dispatchers.IO) {
                    if (token != null) AccountClient.claim(token, year, month, passkey) else AccountClient.register(year, month, passkey)
                }
                    .also { AccountStore.saveRegistration(context, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AccountServiceError) {
                if (e.code == 403) { // 未滿：不說明門檻、不收集資料
                    AccountStore.markBlocked(context)
                    stage = STAGE_LOCKED
                    null
                } else {
                    errorMsg = accountErrorText(e.code, e.serverMessage)
                    stage = STAGE_AGE
                    null
                }
            } catch (e: PasskeyUnavailable) {
                errorMsg = e.message
                stage = STAGE_AGE
                null
            } catch (e: Exception) {
                errorMsg = "帳號服務處理失敗，請稍後再試"
                stage = STAGE_AGE
                null
            }
            if (result != null) {
                recoveryCode = result.recoveryCode
                stage = STAGE_RECOVERY
            }
        }
    }

    fun signIn(code: String? = null) {
        if (stage != STAGE_ENTRY) return
        stage = STAGE_BUSY
        errorMsg = null
        scope.launch {
            try {
                val result = if (code != null) {
                    withContext(Dispatchers.IO) { AccountClient.redeem(code.trim(), "recovery") }
                } else {
                    val begin = withContext(Dispatchers.IO) { AccountClient.begin(false) }
                    val assertion = getSystemPasskey(context, begin)
                    withContext(Dispatchers.IO) { AccountClient.login(assertion) }
                }
                AccountStore.saveRedemption(context, result)
                devices = emptyList()
                recovering = false
                rescue = ""
                stage = STAGE_HOME
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                stage = STAGE_ENTRY
                errorMsg = when {
                    e is PasskeyUnavailable -> e.message
                    e is AccountServiceError && e.code == 401 && code == null -> "未完成 Passkey 登入，請再試一次。"
                    e is AccountServiceError -> accountErrorText(e.code, null)
                    else -> "帳號服務處理失敗，請稍後再試"
                }
            }
        }
    }

    /** 載入「我的裝置」（X-Account-Token＝裝置憑證）。 */
    val loadDevices = {
        devices = emptyList()
        devicesFailed = false
        scope.launch {
            val secret = AccountStore.deviceSecret(context)
            if (secret == null) { devicesFailed = true; return@launch }
            val list = try {
                withContext(Dispatchers.IO) { AccountClient.devices(secret) }
            } catch (e: Exception) { null }
            if (list == null) {
                devicesFailed = true
                errorMsg = "帳號服務目前無法使用"
            } else devices = list
        }
    }

    /** 撤銷一台裝置；撤銷的是目前這台→本機登出。 */
    val revokeNow = { d: AccountDevice ->
        scope.launch {
            val secret = AccountStore.deviceSecret(context)
            val ok = if (secret == null) false else try {
                withContext(Dispatchers.IO) { AccountClient.revoke(secret, d.id) }
                true
            } catch (e: AccountServiceError) {
                errorMsg = accountErrorText(e.code, e.serverMessage); false
            } catch (e: Exception) {
                errorMsg = "帳號服務處理失敗，請稍後再試"; false
            }
            revokeTarget = null
            if (ok) {
                if (d.id == AccountStore.deviceId(context)) {
                    AccountStore.logout(context)
                    stage = STAGE_ENTRY
                } else loadDevices()
                Toast.makeText(context, "已撤銷".tr, Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("帳號與裝置".tr, onBack)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            when (stage) {
                STAGE_ENTRY -> {
                    Spacer(Modifier.height(8.dp))
                    Text("一個帳號，不同裝置都用同一個帳號與好友。建立帳號是公開自助註冊，不用大D的主機存取碼。",
                        style = MaterialTheme.typography.bodyLarge, color = Brand.TextMuted)
                    Spacer(Modifier.height(16.dp))
                    GradientButton("建立帳號".tr, {
                        // 24 小時擋重填（本機）：還在擋就直達擋頁，不給填出生年月
                        if (AccountStore.lockoutActive(context)) stage = STAGE_LOCKED else stage = STAGE_AGE
                    })
                    Spacer(Modifier.height(8.dp))
                    GhostButton("登入".tr, { rescue = ""; signIn() })
                    GhostButton("使用復原碼".tr, { recovering = !recovering; rescue = "" })
                    if (recovering) {
                        GlassCard {
                            SectionLabel("你的復原碼".tr)
                            BasicTextField(rescue, { rescue = it.take(200) },
                                Modifier.fillMaxWidth().padding(vertical = 12.dp), singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Brand.Text))
                            GradientButton("復原帳號".tr, { confirmRescue = true }, enabled = rescue.isNotBlank())
                        }
                    }
                    GhostButton("認領舊帳號".tr, { claimPick = !claimPick; errorMsg = null; recovering = false })
                    if (claimPick) {
                        val bases = remember { TalkStore.bases(context) }
                        GlassCard {
                            SectionLabel("用舊的聊天身分認領".tr)
                            if (bases.isEmpty()) {
                                Text("這個裝置上沒有舊的聊天身分。", style = MaterialTheme.typography.bodyMedium, color = Brand.TextMuted)
                            } else bases.forEach { b ->
                                val id = TalkStore.identity(context, b)?.id
                                if (id != null) GhostButton("${id} · ${b.removePrefix("https://")}".take(48), {
                                    claimToken = TalkStore.identity(context, b)?.token
                                    claimId = id
                                    claimPick = false
                                    year = -1; month = -1
                                    stage = STAGE_AGE
                                })
                            }
                        }
                    }
                    errorMsg?.let { Text(it.tr, color = Brand.TextMuted) }
                }

                STAGE_AGE -> {
                    Spacer(Modifier.height(8.dp))
                    var yearOpen by remember { mutableStateOf(false) }
                    var monthOpen by remember { mutableStateOf(false) }
                    PickerButton("出生年份".tr, "選擇年份".tr, year, { "$it 年" }, yearOpen,
                        { yearOpen = true }, { yearOpen = false }, nowYear downTo 1900) { year = it; yearOpen = false }
                    Spacer(Modifier.height(8.dp))
                    PickerButton("出生月份".tr, "選擇月份".tr, month, { "$it 月" }, monthOpen,
                        { monthOpen = true }, { monthOpen = false }, 12 downTo 1) { month = it; monthOpen = false }
                    Spacer(Modifier.height(8.dp))
                    if (errorMsg != null) {
                        Text(errorMsg!!.tr, style = MaterialTheme.typography.bodyMedium, color = Brand.TextFaint)
                        Spacer(Modifier.height(8.dp))
                    }
                    claimId?.takeIf { claimToken != null }?.let { id ->
                        Text("認領舊帳號：$id", style = MaterialTheme.typography.bodyMedium, color = Brand.TextMuted)
                        Spacer(Modifier.height(8.dp))
                    }
                    GradientButton(if (claimToken != null) "認領帳號".tr else "建立帳號".tr, {
                        // 本機先判斷年齡（未滿→擋 24 小時、不送出去）；達標才建 Passkey 並註冊。
                        if (ageBracket(year, month, nowYear, nowMonth) == AgeBracket.TooYoung) {
                            AccountStore.markBlocked(context)
                            stage = STAGE_LOCKED
                        } else submit()
                    }, enabled = year > 0 && month > 0)
                }

                STAGE_LOCKED -> {
                    Spacer(Modifier.height(8.dp))
                    Text("目前無法建立帳號", style = MaterialTheme.typography.headlineSmall, color = Brand.Text)
                    Spacer(Modifier.height(8.dp))
                    Text("這台裝置 24 小時內無法重新填寫出生年月。", style = MaterialTheme.typography.bodyLarge, color = Brand.TextMuted)
                    Spacer(Modifier.height(16.dp))
                    GhostButton("返回".tr, { stage = STAGE_ENTRY })
                }

                STAGE_BUSY -> {
                    Spacer(Modifier.height(24.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("處理中…".tr, style = MaterialTheme.typography.bodyLarge, color = Brand.TextMuted)
                    }
                }

                STAGE_RECOVERY -> {
                    Spacer(Modifier.height(8.dp))
                    Text("帳號建立完成", style = MaterialTheme.typography.headlineSmall, color = Brand.Text)
                    Spacer(Modifier.height(8.dp))
                    GlassCard(highlight = true) {
                        SectionLabel("你的復原碼".tr)
                        Text(recoveryCode ?: "", style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold, color = Brand.Cyan)
                        Spacer(Modifier.height(8.dp))
                        Text("這組復原碼只會顯示這一次。請立刻記下或複製；遺失所有裝置時，用它找回帳號。",
                            style = MaterialTheme.typography.bodyMedium, color = Brand.TextMuted)
                        Spacer(Modifier.height(8.dp))
                        GhostButton(if (copied) "已複製".tr else "複製".tr, {
                            val clip = context.getSystemService(ClipboardManager::class.java)
                            clip?.setPrimaryClip(ClipData.newPlainText("recovery", recoveryCode ?: ""))
                            copied = true
                        })
                    }
                    Spacer(Modifier.height(16.dp))
                    GradientButton("完成".tr, { recoveryCode = null; stage = STAGE_HOME })
                }

                STAGE_HOME -> {
                    Spacer(Modifier.height(8.dp))
                    GlassCard {
                        SectionLabel("我的帳號".tr)
                        Row(Modifier.fillMaxWidth()) {
                            Text("聯絡人 ID", style = MaterialTheme.typography.bodyMedium, color = Brand.TextMuted, modifier = Modifier.weight(1f))
                            Text(AccountStore.contact(context) ?: "", style = MaterialTheme.typography.bodyMedium, color = Brand.Text)
                        }
                        Row(Modifier.fillMaxWidth()) {
                            Text("這台裝置", style = MaterialTheme.typography.bodyMedium, color = Brand.TextMuted, modifier = Modifier.weight(1f))
                            Text(AccountStore.deviceId(context)?.take(8) ?: "", style = MaterialTheme.typography.bodyMedium, color = Brand.Text)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    GhostButton("補發／重置復原碼".tr, { confirmReissue = true })
                    Spacer(Modifier.height(8.dp))
                    AccountFriends()
                    SectionLabel("我的裝置".tr)
                    if (devicesFailed) {
                        Text("帳號服務目前無法使用", style = MaterialTheme.typography.bodyMedium, color = Brand.TextFaint)
                    }
                    for (d in devices) {
                        GlassCard {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(d.id.take(8), style = MaterialTheme.typography.bodyLarge, color = Brand.Text)
                                    Text(formatDeviceDate(d.bound), style = MaterialTheme.typography.bodySmall, color = Brand.TextFaint)
                                }
                                if (d.id == AccountStore.deviceId(context)) {
                                    Text("目前這台".tr, style = MaterialTheme.typography.labelMedium, color = Brand.Cyan)
                                }
                                GhostButton("撤銷".tr, { revokeTarget = d })
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    if (errorMsg != null) {
                        Text(errorMsg!!.tr, style = MaterialTheme.typography.bodyMedium, color = Brand.TextFaint)
                    }
                    Spacer(Modifier.height(8.dp))
                    GhostButton("登出".tr, { logoutAsked = true })
                }
            }
        }
    }

    if (confirmRescue) AlertDialog(
        onDismissRequest = { confirmRescue = false },
        title = { Text("復原帳號".tr) },
        text = { Text("復原碼只能使用一次。復原後會撤銷所有原有裝置，確定繼續？".tr) },
        dismissButton = { TextButton({ confirmRescue = false }) { Text("取消".tr) } },
        confirmButton = { TextButton({ confirmRescue = false; signIn(rescue) }) { Text("復原帳號".tr) } }
    )

    // 撤銷／登出的確認視窗
    if (revokeTarget != null) {
        val d = revokeTarget!!
        AlertDialog(
            onDismissRequest = { revokeTarget = null },
            title = { Text("撤銷".tr) },
            text = { Text("確定撤銷這台裝置？撤銷後它不能再使用大D。".tr) },
            confirmButton = { TextButton(onClick = { revokeNow(d) }) { Text("撤銷".tr) } },
            dismissButton = { TextButton(onClick = { revokeTarget = null }) { Text("取消".tr) } },
        )
    }
    if (logoutAsked) {
        AlertDialog(
            onDismissRequest = { logoutAsked = false },
            title = { Text("登出".tr) },
            text = { Text("確定登出？這台裝置會從帳號移除，本機的帳號資料也會清除。".tr) },
            confirmButton = {
                TextButton(onClick = {
                    logoutAsked = false
                    val secret = AccountStore.deviceSecret(context)
                    scope.launch {
                        // 先撤銷伺服器上這台裝置；成功與否都清本機，失敗再提示裝置未撤銷。
                        val ok = if (secret == null) false else try {
                            withContext(Dispatchers.IO) { AccountClient.logout(secret) }
                            true
                        } catch (e: Exception) { false }
                        AccountStore.logout(context)
                        stage = STAGE_ENTRY
                        if (!ok) Toast.makeText(context, "本機已登出，但這台裝置可能還沒從帳號移除".tr,
                            Toast.LENGTH_SHORT).show()
                    }
                }) { Text("登出".tr) }
            },
            dismissButton = { TextButton(onClick = { logoutAsked = false }) { Text("取消".tr) } },
        )
    }

    // 補發／重置復原碼：確認 → 呼叫 API → 新碼只顯示一次（舊碼已立即失效）。
    if (confirmReissue) AlertDialog(
        onDismissRequest = { if (!reissueBusy) confirmReissue = false },
        title = { Text("補發／重置復原碼".tr) },
        text = { Text("舊的復原碼會立即失效，並產生新的復原碼（只顯示一次）。確定繼續？".tr) },
        dismissButton = { TextButton(onClick = { if (!reissueBusy) confirmReissue = false }) { Text("取消".tr) } },
        confirmButton = {
            TextButton(onClick = {
                if (!reissueBusy) {
                    val secret = AccountStore.deviceSecret(context)
                    confirmReissue = false
                    if (secret == null) {
                        errorMsg = accountErrorText(401, null)
                    } else {
                        reissueBusy = true
                        scope.launch {
                            try {
                                val r = withContext(Dispatchers.IO) { AccountClient.reissueRecoveryCode(secret) }
                                reissued = r
                                reissuedCopied = false
                            } catch (e: AccountServiceError) {
                                errorMsg = accountErrorText(e.code, e.serverMessage)
                            } catch (e: Exception) {
                                errorMsg = "帳號服務處理失敗，請稍後再試"
                            } finally { reissueBusy = false }
                        }
                    }
                }
            }) { Text("補發／重置復原碼".tr) }
        },
    )

    if (reissued != null) {
        val rc = reissued!!
        AlertDialog(
            onDismissRequest = { reissued = null },
            title = { Text("新的復原碼".tr) },
            text = {
                Column {
                    Text("這組復原碼只會顯示這一次。請立刻記下或複製；遺失所有裝置時，用它找回帳號。".tr,
                        style = MaterialTheme.typography.bodyMedium, color = Brand.TextMuted)
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer {
                        Text(rc.recoveryCode, style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold, color = Brand.Cyan)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("舊的復原碼已立即失效。".tr, style = MaterialTheme.typography.bodyMedium,
                        color = Brand.TextMuted)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clip = context.getSystemService(ClipboardManager::class.java)
                    clip?.setPrimaryClip(ClipData.newPlainText("recovery", rc.recoveryCode))
                    reissuedCopied = true
                }) { Text(if (reissuedCopied) "已複製".tr else "複製".tr) }
            },
            dismissButton = { TextButton(onClick = { reissued = null }) { Text("完成".tr) } },
        )
    }

    // 进入「我的裝置」时載入清單
    LaunchedEffect(stage) { if (stage == STAGE_HOME) loadDevices() }
}

/** 年／月選擇按鈕（沒有預設值：未選就顯示 placeholder；下拉選單可捲）。 */
@Composable
private fun PickerButton(
    label: String,
    placeholder: String,
    value: Int,
    display: (Int) -> String,
    open: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    options: Iterable<Int>,
    onPick: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        SectionLabel(label)
        Box(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(Brand.CardRadius))
                .border(1.dp, Brand.Outline, RoundedCornerShape(Brand.CardRadius))
                .clickable(onClick = onOpen)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(if (value > 0) display(value) else placeholder, style = MaterialTheme.typography.bodyLarge, color = Brand.Text)
        }
        DropdownMenu(expanded = open, onDismissRequest = onClose) {
            for (v in options) {
                DropdownMenuItem(text = { Text(display(v)) }, onClick = { onPick(v) })
            }
        }
    }
}

/** 裝置綁定時間（ISO）→ yyyy-MM-dd；看不懂就原樣顯示。 */
private fun formatDeviceDate(iso: String): String = try {
    java.time.OffsetDateTime.parse(iso).toLocalDate().toString()
} catch (e: Exception) { iso }
@Composable
internal fun AccountFriends(onAccepted: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entry by remember { mutableStateOf("") }
    var issued by remember { mutableStateOf("") }
    var accepted by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun send(code: String?) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val secret = AccountStore.deviceSecret(context) ?: throw AccountServiceError(401, null)
                if (code == null) {
                    issued = withContext(Dispatchers.IO) { AccountClient.invite(secret).code }
                } else {
                    accepted = withContext(Dispatchers.IO) { AccountClient.accept(secret, code).friendContact }
                    entry = ""
                    onAccepted()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = if (e is AccountServiceError) accountErrorText(e.code, null)
                        else "帳號服務處理失敗，請稍後再試"
            } finally { busy = false }
        }
    }
    GlassCard {
        SectionLabel("好友邀請".tr)
        if (issued.isBlank()) {
            GhostButton("產生好友邀請碼".tr, { send(null) })
        } else {
            Text("邀請碼限用一次，請只交給要加入的好友。".tr, color = Brand.TextMuted)
            SelectionContainer { Text(issued, color = Brand.Text) }
            GhostButton("隱藏邀請碼".tr, { issued = "" })
        }
        DSearch(entry, "輸入邀請碼".tr, "account:friendCode") { if (!busy) entry = it.take(200) }
        GradientButton("接受好友邀請".tr, { send(entry) }, enabled = !busy && entry.isNotBlank())
        if (busy) Text("處理中…".tr, color = Brand.TextMuted)
        if (accepted.isNotEmpty()) Text("已加為好友".tr + " · " + accepted, color = Brand.Text)
        error?.let { Text(it.tr, color = Brand.TextMuted) }
    }
}
