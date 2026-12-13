package com.commandcentre.app.device

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.util.Calendar
import java.util.TimeZone

data class CalInfo(val id: Long, val name: String, val account: String, val primary: Boolean)

data class CalEventFull(
    val eventId: Long,
    val calendarId: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val location: String,
    val recurring: Boolean,
)

/** Create, edit and delete events in the phone's calendars (Google, Samsung, Outlook accounts…). */
object CalendarRepo {
    fun canWrite(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun writableCalendars(ctx: Context): List<CalInfo> {
        if (!canWrite(ctx) || !CalendarHelper.hasPermission(ctx)) return emptyList()
        val proj = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.IS_PRIMARY,
        )
        val sel = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}"
        val out = mutableListOf<CalInfo>()
        try {
            ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, proj, sel, null, null)?.use { c ->
                while (c.moveToNext()) {
                    out += CalInfo(c.getLong(0), c.getString(1) ?: "Calendar", c.getString(2) ?: "", c.getInt(3) == 1)
                }
            }
        } catch (e: Exception) { }
        return out.sortedByDescending { it.primary }
    }

    fun events(ctx: Context, days: Int): List<CalEventFull> {
        if (!CalendarHelper.hasPermission(ctx)) return emptyList()
        val now = System.currentTimeMillis()
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, start)
        ContentUris.appendId(b, now + days * 86_400_000L)
        val proj = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.RRULE,
        )
        val out = mutableListOf<CalEventFull>()
        try {
            ctx.contentResolver.query(b.build(), proj, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext() && out.size < 300) {
                    out += CalEventFull(
                        eventId = c.getLong(0),
                        calendarId = c.getLong(1),
                        title = c.getString(2) ?: "(No title)",
                        begin = c.getLong(3),
                        end = c.getLong(4),
                        allDay = c.getInt(5) == 1,
                        location = c.getString(6) ?: "",
                        recurring = !c.getString(7).isNullOrBlank(),
                    )
                }
            }
        } catch (e: Exception) { }
        return out
    }

    private fun utcMidnight(localTs: Long, addDays: Int = 0): Long {
        val local = Calendar.getInstance().apply { timeInMillis = localTs }
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        utc.clear()
        utc.set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
        utc.add(Calendar.DAY_OF_YEAR, addDays)
        return utc.timeInMillis
    }

    /** rrule: null, "FREQ=DAILY", "FREQ=WEEKLY", "FREQ=MONTHLY". reminder: minutes before, or null. */
    fun insert(
        ctx: Context, calId: Long, title: String, location: String,
        begin: Long, end: Long, allDay: Boolean, rrule: String?, reminder: Int?,
    ): Boolean = try {
        val v = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calId)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.EVENT_LOCATION, location)
            if (allDay) {
                val s = utcMidnight(begin)
                val days = (((utcMidnight(end) - s) / 86_400_000L).toInt()).coerceAtLeast(1)
                put(CalendarContract.Events.ALL_DAY, 1)
                put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
                put(CalendarContract.Events.DTSTART, s)
                if (rrule != null) {
                    put(CalendarContract.Events.RRULE, rrule)
                    put(CalendarContract.Events.DURATION, "P${days}D")
                } else {
                    put(CalendarContract.Events.DTEND, s + days * 86_400_000L)
                }
            } else {
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                put(CalendarContract.Events.DTSTART, begin)
                val e = if (end > begin) end else begin + 3_600_000L
                if (rrule != null) {
                    put(CalendarContract.Events.RRULE, rrule)
                    put(CalendarContract.Events.DURATION, "P${(e - begin) / 1000}S")
                } else {
                    put(CalendarContract.Events.DTEND, e)
                }
            }
        }
        val uri = ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v)
        if (uri != null && reminder != null) {
            val eventId = ContentUris.parseId(uri)
            ctx.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
                put(CalendarContract.Reminders.EVENT_ID, eventId)
                put(CalendarContract.Reminders.MINUTES, reminder)
                put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            })
        }
        uri != null
    } catch (e: Exception) {
        false
    }

    /** Recurring events: only title and place are changed (applies to all repeats). */
    fun update(ctx: Context, ev: CalEventFull, title: String, location: String, begin: Long, end: Long): Boolean = try {
        val v = ContentValues().apply {
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.EVENT_LOCATION, location)
            if (!ev.recurring && !ev.allDay) {
                put(CalendarContract.Events.DTSTART, begin)
                put(CalendarContract.Events.DTEND, if (end > begin) end else begin + 3_600_000L)
            }
        }
        ctx.contentResolver.update(
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ev.eventId), v, null, null,
        ) > 0
    } catch (e: Exception) {
        false
    }

    fun delete(ctx: Context, eventId: Long): Boolean = try {
        ctx.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId), null, null) > 0
    } catch (e: Exception) {
        false
    }
}
