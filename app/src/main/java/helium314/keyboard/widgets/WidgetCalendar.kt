// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the clock and the calendar of the phone, for a widget
package helium314.keyboard.widgets

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

/**
 * Timers and alarms go to the clock app, which rings with the keyboard closed and lists them where the person
 * looks for them. A meeting opens the calendar's own form, which the person saves. Busy times are read from the
 * calendar only for a widget allowed it, as the times of one day merged: nothing about what the meetings are.
 */
internal object WidgetCalendar {
    data class Event(val begin: Long, val end: Long, val allDay: Boolean)

    /** The busy times of the day [dayStart]..[dayEnd]: cut to the day, overlapping and touching ones joined, in order. */
    fun merge(events: List<Event>, dayStart: Long, dayEnd: Long): List<Pair<Long, Long>> {
        val parts = events.map { if (it.allDay) dayStart to dayEnd else maxOf(it.begin, dayStart) to minOf(it.end, dayEnd) }
            .filter { it.second > it.first }.sortedBy { it.first }
        val merged = mutableListOf<Pair<Long, Long>>()
        for (part in parts) {
            val last = merged.lastOrNull()
            if (last != null && part.first <= last.second) merged[merged.size - 1] = last.first to maxOf(last.second, part.second)
            else merged += part
        }
        return merged
    }

    /** The busy times as the page gets them: [{"start":"09:00","end":"11:15"}], the end of the day as "24:00". */
    fun json(busy: List<Pair<Long, Long>>, dayStart: Long, dayEnd: Long, zone: ZoneId): String {
        fun time(at: Long) = if (at >= dayEnd) "24:00" else Instant.ofEpochMilli(at).atZone(zone).toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) }
        return busy.joinToString(",", "[", "]") { "{\"start\":\"${time(it.first)}\",\"end\":\"${time(it.second)}\"}" }
    }

    fun timer(seconds: Int, label: String) = clock(
        Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds),
        label, "⏱  Таймер на ${WidgetRules.timerWords(seconds)} поставлен")

    fun alarm(hour: Int, minute: Int, label: String) = clock(
        Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute),
        label, "⏰  Будильник на %02d:%02d поставлен".format(hour, minute))

    private fun clock(intent: Intent, label: String, done: String) {
        val ime = WidgetHost.ime ?: return
        val words = WidgetRules.cleanTag(label, WidgetRules.MAX_AUTHOR)
        if (words.isNotEmpty()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, words)
        try {
            ime.startActivity(intent.putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            WidgetHost.sayAfterOtherApp(done)
        } catch (e: ActivityNotFoundException) {
            WidgetHost.say("На телефоне нет часов, которые это умеют")
        }
    }

    /** Opens the calendar's form for a new meeting, filled in; nothing is saved until the person saves it. */
    fun addEvent(title: String, begin: Long, end: Long) {
        val ime = WidgetHost.ime ?: return
        val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            .putExtra(CalendarContract.Events.TITLE, WidgetRules.cleanTag(title, WidgetRules.MAX_ABOUT))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ime.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            WidgetHost.say("На телефоне нет календаря")
        }
    }

    /** The busy times of [date] for the page's [callback]: {ok, busy, error}. */
    fun busy(widget: KeyboardWidget, date: String, callback: String) {
        val ime = WidgetHost.ime ?: return
        if (!WidgetHost.isOpen(widget)) return
        fun answer(ok: Boolean, error: String?, busy: String = "[]") =
            WidgetHost.call(widget, callback, "{\"ok\":$ok,\"busy\":$busy,\"error\":${if (error == null) "null" else JSONObject.quote(error)}}")
        val day = WidgetRules.busyDay(date)
        val phoneAllows = ime.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        WidgetRules.busyRefusal(WidgetAccess.allowed(ime, widget, WidgetPermission.CALENDAR), phoneAllows, WidgetHost.sinceTouch(widget), day != null)?.let {
            if (it == "allow the calendar and tap again") WidgetPick.start(WidgetPick.Kind.CALENDAR)
            return answer(false, it)
        }
        val zone = ZoneId.systemDefault()
        val start = day!!.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        Thread {
            val events = try {
                CalendarContract.Instances.query(ime.contentResolver,
                    arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY,
                        CalendarContract.Instances.AVAILABILITY, CalendarContract.Instances.STATUS), start, end)?.use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            // a meeting marked "free" or cancelled does not make the person busy
                            if (c.getInt(3) == CalendarContract.Events.AVAILABILITY_FREE || c.getInt(4) == CalendarContract.Events.STATUS_CANCELED) continue
                            add(Event(c.getLong(0), c.getLong(1), c.getInt(2) == 1))
                        }
                    }
                }.orEmpty()
            } catch (e: Exception) {
                null
            }
            WidgetHost.main.post {
                if (events == null) answer(false, "failed") else answer(true, null, json(merge(events, start, end), start, end, zone))
            }
        }.start()
    }
}
