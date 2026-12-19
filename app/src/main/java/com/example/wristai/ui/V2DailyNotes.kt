package com.example.wristai.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.voiceai.shared.tr
import com.example.voiceai.talkcore.SpokenNote
import com.example.wristai.*
import java.time.*
import java.util.UUID
import org.json.JSONArray

internal fun Meeting.dailyNotes(): List<SpokenNote> = runCatching {
    val data = JSONArray(spokenNotes ?: return emptyList())
    List(data.length()) { i ->
        val item = data.getJSONArray(i)
        SpokenNote(item.getString(0), item.getString(1))
    }
}.getOrDefault(emptyList())

internal fun confirmDailyNotes(context: Context, recording: Meeting, notes: List<SpokenNote>) {
    val data = JSONArray()
    val old = recording.dailyNotes()
    notes.forEachIndexed { index, item ->
        data.put(JSONArray().put(item.category).put(item.text.trim()))
        val meal = item.mealName ?: return@forEachIndexed
        if (old.getOrNull(index) == item) return@forEachIndexed
        val key = UUID.nameUUIDFromBytes((recording.id + ":" + index).toByteArray())
        val id = FoodLog.ID_PREFIX + "say_" + key
        val existing = MeetingStore.get(context, id)
        val value = item.explicitKcal?.let { Nutrition(meal, it, 0, 0, 0) }
        val entry = existing ?: Meeting(id, MeetingStatus.DONE, recording.createdAt, 0.0, null, null, null, source = "say")
        MeetingStore.save(context, entry.copy(title = item.text.trim(), selectedMeal = meal, nutrition = value,
            originalNutrition = null, originalPercent = 100, portionPercent = 100))
    }
    MeetingStore.update(context, recording.id) { it.copy(spokenNotes = data.toString()) }
}

@Composable internal fun PersonalSuggestions(open: (String) -> Unit, showEmpty: Boolean = false) {
    val context = LocalContext.current
    val meetings by MeetingStore.meetings.collectAsState()
    val items = remember(meetings) {
        meetings.flatMap { m -> m.dailyNotes().filter { it.category in listOf("待辦", "行程", "血壓") }.map { m to it } }
    }
    val today = LocalDate.now()
    val prefs = context.getSharedPreferences("v2-daily", 0)
    var dinner by remember(today) { mutableStateOf(prefs.getString("dinner", null) == today.toString()) }
    val remind = dinner && meetings.none {
        FoodLog.isFood(it.id) && slot(it) == 3 && it.status == MeetingStatus.DONE &&
            Instant.ofEpochMilli(it.createdAt).atZone(ZoneId.systemDefault()).toLocalDate() == today
    }
    var done by remember { mutableStateOf(ActionItems.done(context)) }
    var reminders by remember { mutableStateOf(prefs.getStringSet("medicine", emptySet()).orEmpty().toSet()) }
    if (!remind && items.isEmpty() && reminders.isEmpty()) {
        if (showEmpty) DP("個人記錄".tr + " · --")
        return
    }
    DCard(tag = "personalSuggestions") {
        DH4("個人記錄".tr)
        if (remind) {
            DPill("記得記錄晚餐".tr, tag = "daily:dinner") { open("foodlog") }
            DPill("取消".tr, tag = "daily:cancel") {
                prefs.edit().remove("dinner").apply()
                dinner = false
            }
        }
        reminders.forEach { text ->
            DP("用藥提醒".tr)
            DP(text)
            DPill("完成".tr) {
                reminders = reminders - text
                prefs.edit().putStringSet("medicine", reminders).apply()
            }
        }
        items.forEach { (meeting, note) ->
            val day = Instant.ofEpochMilli(meeting.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
            val task = ActionItems.Item(meeting.id, note.text, null, null)
            val health = note.category == "血壓"
            DP((if (health) "健康記錄".tr else note.category.tr) + " · " + day)
            if (health) DP(note.text)
            else DPill(note.text, task.key in done, "daily:task:" + task.key.hashCode()) {
                ActionItems.setDone(context, task, task.key !in done)
                done = ActionItems.done(context)
            }
        }
    }
}

@Composable internal fun PersonalPage(open: (String) -> Unit) {
    Column(Modifier.fillMaxSize().testTag("suggestBody").verticalScroll(rememberScrollState()).padding(18.dp)) {
        DH4("🔔 " + "別忘了".tr)
        MissedCallSuggestCard(open)
        PersonalSuggestions(open, true)
    }
}
