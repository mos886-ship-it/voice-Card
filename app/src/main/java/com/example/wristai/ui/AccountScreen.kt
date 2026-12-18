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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.AccountDevice
import com.example.voiceai.talkcore.AccountServiceError
import com.example.voiceai.talkcore.ageBracket
import com.example.voiceai.talkcore.AgeBracket
import com.example.voiceai.talkcore.accountErrorText
import com.example.wristai.ui.theme.Brand
import com.example.wristai.AccountClient
import com.example.wristai.AccountStore
import com.example.wristai.PasskeyUnavailable
import com.example.wristai.passkeySource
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
 * 登入（Passkey 驗證）是後續里程碑，這裡先給「尚未開啟」的說明。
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
    var registered by remember { mutableStateOf(AccountStore.registered(context)) }
    var stage by rememberSaveable {
        mutableIntStateOf(
            when {
                AccountStore.registered(context) -> STAGE_HOME
                AccountStore.lockoutActive(context) -> STAGE_LOCKED   // 24 小時內不再讓填出生年月（本機）
                else -> STAGE_ENTRY
            },
        )
    }
    var year by rememberSaveable { mutableIntStateOf(-1) }
    var month by rememberSaveable { mutableIntStateOf(-1) }
    var recoveryCode by rememberSaveable { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var devices by remember { mutableStateOf<List<AccountDevice>>(emptyList()) }
    var devicesFailed by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var revokeTarget by remember { mutableStateOf<AccountDevice?>(null) }
    var logoutAsked by remember { mutableStateOf(false) }

    val cal = Calendar.getInstance()
    val nowYear = cal.get(Calendar.YEAR)
    val nowMonth = cal.get(Calendar.MONTH) + 1

    /** 送出註冊：Passkey → 公開註冊；未滿→本機擋 24 小時；錯誤→給使用者看的字。 */
    val submit = {
        stage = STAGE_BUSY
        errorMsg = null
        scope.launch {
            val result = try {
                val passkey = passkeySource(context)
                withContext(Dispatchers.IO) { AccountClient.register(year, month, passkey) }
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
                AccountStore.saveRegistration(context, result)
                recoveryCode = result.recoveryCode
                registered = true
                stage = STAGE_RECOVERY
            }
        }
    }

    /** 載入「我的裝置」（X-Account-Token＝裝置憑證）。 */
    val loadDevices = {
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
                    registered = false
                    stage = STAGE_ENTRY
                }
                loadDevices()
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
                    GhostButton("登入".tr, {
                        Toast.makeText(context, "登入功能尚未開啟：Passkey 登入驗證還在開發中。".tr, Toast.LENGTH_LONG).show()
                    })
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
                    GradientButton("建立帳號".tr, {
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
                        Text("正在建立帳號…", style = MaterialTheme.typography.bodyLarge, color = Brand.TextMuted)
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
                    GradientButton("完成".tr, { stage = STAGE_HOME })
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
            text = { Text("確定登出？這台裝置的帳號資料會清除；伺服器上的裝置紀錄要另外撤銷。".tr) },
            confirmButton = {
                TextButton(onClick = {
                    AccountStore.logout(context)
                    registered = false
                    stage = STAGE_ENTRY
                    logoutAsked = false
                }) { Text("登出".tr) }
            },
            dismissButton = { TextButton(onClick = { logoutAsked = false }) { Text("取消".tr) } },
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