package io.github.nessuno6.opennudge.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract

/** Executes non-typing Nudge & Magic Cue actions (Calendar, Maps, Timer) via standard Android intents. */
object NudgeActionExecutor {

    fun openCalendar(context: Context, nudge: NudgeItem) {
        val start = nudge.eventTimeMillis ?: (System.currentTimeMillis() + 3_600_000L)
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, nudge.eventTitle ?: nudge.label)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 3_600_000L)
            nudge.locationQuery?.let { putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openMaps(context: Context, nudge: NudgeItem) {
        val query = nudge.locationQuery ?: return
        val uri = Uri.parse("geo:0,0?q=${Uri.encode(query)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun startTimer(context: Context, nudge: NudgeItem) {
        val mins = nudge.timerMinutes ?: return
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, mins * 60)
            putExtra(AlarmClock.EXTRA_MESSAGE, nudge.label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
