package com.example.wristai.wear

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.example.voiceai.shared.tr
import com.example.voiceai.shared.trf
import com.example.voiceai.talkcore.WatchDigest

/** 錶面小元件：大D 待處理數（投票、出席、平安還沒按的），點了打開大D 待辦頁。新摘要進來就更新。 */
class WatchComplication : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? = data(this, type, null)

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        WatchV2.load(this)
        return data(this, request.complicationType, WatchV2.digest.value?.let { d -> d.copy(items = d.items.filter { it.id !in WatchV2.dismissed.value }) })
    }

    companion object {
        fun text(pending: Int) = if (pending > 0) pending.toString() else "✓"

        /** 長的那種：「待處理 3 件・週末登山 12/18 週四」；沒有下一個活動就只有待處理。 */
        fun longText(d: WatchDigest?): String {
            val head = if ((d?.pending ?: 0) > 0) "待處理 {0} 件".trf(d!!.pending) else "沒有要處理的事".tr
            return d?.next?.let { head + "・" + it.title + " " + dayText(it.day) } ?: head
        }

        /** 活動日（epoch day）→「12/20 週六」。 */
        fun dayText(day: Long): String {
            val d = java.time.LocalDate.ofEpochDay(day)
            val week = listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")[d.dayOfWeek.value - 1].tr
            return "${d.monthValue}/${d.dayOfMonth} $week"
        }

        private fun data(context: Context, type: ComplicationType, d: WatchDigest?): ComplicationData? {
            val pending = d?.pending ?: if (d == null) 2 else 0
            val open = PendingIntent.getActivity(context, 0,
                Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_PAGE, MainActivity.PAGE_TODO)
                    .putExtra(MainActivity.EXTRA_SCREEN, "suggest"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val icon = MonochromaticImage.Builder(android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_stat_d)).build()
            val about = PlainComplicationText.Builder("大D 待處理 {0} 件".trf(pending)).build()
            return when (type) {
                ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(PlainComplicationText.Builder(text(pending)).build(), about)
                    .setTitle(PlainComplicationText.Builder("大D").build()).setMonochromaticImage(icon).setTapAction(open).build()
                ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(PlainComplicationText.Builder(longText(d)).build(), about)
                    .setTitle(PlainComplicationText.Builder("大D").build()).setMonochromaticImage(icon).setTapAction(open).build()
                else -> null
            }
        }

        fun refresh(context: Context) {
            runCatching {
                ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, WatchComplication::class.java)).requestUpdateAll()
            }
        }
    }
}
