package com.example.wristai.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 家庭平安可分享項目的畫面文字（順序＝畫面順序）。 */
internal val shareLabels = linkedMapOf(
    ShareKind.SAFETY to "平安回報",ShareKind.LOCATION to "位置",
    ShareKind.HEALTH_DIET to "飲食",ShareKind.HEALTH_VITALS to "血壓",ShareKind.HEALTH_MEDS to "用藥")

private val stamp = DateTimeFormatter.ofPattern("M/d HH:mm")
private fun time(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(stamp)
private fun who(id: Int) = people.getOrNull(id)?.takeIf { it.isNotEmpty() } ?: "#$id"

/**
 * 真群組的家庭平安頁（架構文件第 4c 節）：邀請家人、受邀時逐項同意、我的分享設定，
 * 家人狀態只顯示對方同意分享給我的項目；沒有同意的不出現。規則全在 talkcore `SafetyModule`。
 */
@Composable internal fun FamilyGroupBody(state: V2Workspace, actor: Int, save: V2Save, group: Int, open: (String) -> Unit) {
    val g = state.groups.first { it.id == group && actor in it.members }
    val view = GroupView.of(g)
    val d = state.safety(group,actor)
    fun act(a: SafetyAction) = save { updateSafety(group,actor,a,System.currentTimeMillis()) }
    val others = g.members.filter { it != actor }.sorted()
    Column(Modifier.fillMaxSize().testTag("familyGroupBody").verticalScroll(rememberScrollState())
        .background(Brush.verticalGradient(listOf(tint(Color(0xFFFBF0D4)),Paper.ground,tint(Color(0xFFF3E8CC)))))
        .padding(horizontal = 16.dp).padding(top = 16.dp,bottom = 22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.heightIn(min = 40.dp).background(snow,CircleShape).border(1.dp,Paper.darkLine,CircleShape)
                .touch("‹ 群組") { open("back") }.padding(horizontal = 14.dp),contentAlignment = Alignment.Center) {
                Ink("‹ 群組",14.08f,Paper.second,900)
            }
            W(9f); Label("🏠 家庭平安頁",20.8f,Paper.navy,700,spacing = .04f,serif = true)
            W(9f); Ink(g.name,13.44f,Paper.muted,900,23f)
        }
        // 我平安回報
        WarmCard(0) {
            val mine = d.reports[actor]
            Ink(if (mine == null) "你還沒回報平安" else "你上次回報平安：{0}".trf(time(mine)),16f,Paper.navy,900,24f,Modifier.testTag("safetySelf"))
            H(10f)
            Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).background(Paper.green,Paper.round(17.dp))
                .touch("safetyReport") { act(SafetyAction.Report) },contentAlignment = Alignment.Center) {
                Ink("🕊 我平安回報",17f,weight = 900)
            }
            H(15f)
        }
        // 收到的邀請：逐項勾選，平安預設勾，其他預設不勾
        SafetyModule.invitations(view,d,actor).forEach { inviter ->
            var kinds by remember(inviter) { mutableStateOf(ShareKind.DEFAULT) }
            WarmCard(0) {
                WarmTitle("{0} 邀請你當家人".trf(who(inviter)),"")
                Ink("要分享哪些給 {0}？".trf(who(inviter)),13.44f,Paper.muted,800,22f)
                H(8f)
                Kinds(kinds,"safetyKind${inviter}_") { k -> kinds = if (k in kinds) kinds - k else kinds + k }
                H(10f)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("同意分享",Paper.navy,Modifier.weight(1f),"safetyAccept$inviter") { act(SafetyAction.Accept(inviter,kinds)) }
                    Pill("拒絕",Paper.muted,Modifier.weight(1f),"safetyDecline$inviter") { act(SafetyAction.Decline(inviter)) }
                }
                H(15f)
            }
        }
        // 家人平安狀態：只顯示對方同意分享給我的項目
        WarmCard(0) {
            WarmTitle("🕊 家人平安狀態","")
            H(6f)
            if (others.isEmpty()) Ink("群組裡還沒有其他人",14f,Paper.muted,800,22f)
            others.forEach { p ->
                val seen = SafetyModule.visible(view,d,p,actor)
                Column(Modifier.fillMaxWidth().testTag("safetyMember$p").padding(vertical = 6.dp)) {
                    Ink(who(p),15f,Paper.navy,900,22f)
                    val line = when {
                        seen.isEmpty() -> "未分享"
                        ShareKind.SAFETY !in seen -> ""
                        else -> d.reports[p]?.let { "{0} 已回報平安：{1}".trf(who(p),time(it)) } ?: "{0} 還沒回報平安".trf(who(p))
                    }
                    if (line.isNotEmpty()) Ink(line,13.44f,if (seen.isEmpty()) Paper.muted else Paper.green,800,21f,Modifier.testTag("safetyStatus$p"))
                    val extra = shareLabels.filterKeys { it != ShareKind.SAFETY && it in seen }.values
                    if (extra.isNotEmpty()) Ink("已分享：{0}".trf(extra.joinToString("、") { it.trf() }),13f,Paper.muted,800,20f,Modifier.testTag("safetyShared$p"))
                }
            }
            H(10f)
        }
        // 邀請家人（邀請不等於分享）
        WarmCard(0) {
            WarmTitle("邀請家人","")
            Ink("邀請不會讓你看到對方的資料，對方同意後才看得到。",13f,Paper.muted,800,20f)
            H(6f)
            others.forEach { p ->
                val pending = p in d.invites[actor].orEmpty()
                val accepted = SafetyModule.visible(view,d,p,actor).isNotEmpty()
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp),verticalAlignment = Alignment.CenterVertically) {
                    Ink(who(p),15f,Paper.navy,900,22f,Modifier.weight(1f))
                    when {
                        pending -> Ink("已邀請，等對方回覆",13f,Paper.muted,800,20f,Modifier.testTag("safetyPending$p"))
                        accepted -> Ink("已是家人",13f,Paper.green,800,20f)
                        else -> Pill("邀請",Paper.gold,Modifier,"safetyInvite$p") { act(SafetyAction.Invite(setOf(p))) }
                    }
                }
            }
            H(12f)
        }
        // 我的分享設定：隨時改、撤回
        WarmCard(0) {
            WarmTitle("我的分享設定","")
            Ink("只有你能改自己的分享，群主也不能代為同意。",13f,Paper.muted,800,20f)
            H(6f)
            val mine = d.shares[actor].orEmpty().filterKeys { it in g.members }
            if (mine.isEmpty()) Ink("還沒分享給任何人",14f,Paper.muted,800,22f)
            mine.keys.sorted().forEach { viewer ->
                val kinds = mine.getValue(viewer)
                Ink(who(viewer),15f,Paper.navy,900,22f)
                H(4f)
                Kinds(kinds,"safetyShare${viewer}_") { k -> act(SafetyAction.SetShare(viewer,if (k in kinds) kinds - k else kinds + k)) }
                H(6f)
                Pill("全部撤回",Paper.red,Modifier.fillMaxWidth(),"safetyRevoke$viewer") { act(SafetyAction.SetShare(viewer,emptySet())) }
                H(10f)
            }
            H(6f)
        }
    }
}

@Composable private fun Kinds(on: Set<ShareKind>, tag: String, toggle: (ShareKind) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shareLabels.forEach { (k,label) ->
            val active = k in on
            Box(Modifier.heightIn(min = 38.dp).background(if (active) Paper.sel else Paper.inset,Paper.pill)
                .border(1.dp,Paper.darkLine,Paper.pill).touch(tag + k.name) { toggle(k) }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center) {
                Ink((if (active) "✓ " else "") + label.trf(),14f,if (active) Paper.onSel else Paper.second,900)
            }
        }
    }
}

@Composable private fun Pill(label: String, color: Color, mod: Modifier, tag: String, click: () -> Unit) {
    Box(mod.heightIn(min = 44.dp).background(color,Paper.round(14.dp)).touch(tag,click).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center) { Ink(label,15f,weight = 900) }
}
