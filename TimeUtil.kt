package com.commandcentre.app.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object TimeUtil {
    const val DAY = 86_400_000L

    fun startOfDay(ts: Long = System.currentTimeMillis()): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = ts
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    fun endOfDay(ts: Long = System.currentTimeMillis()): Long = startOfDay(ts) + DAY - 1

    fun todayKey(): String = dayKey(System.currentTimeMillis())

    fun dayKey(ts: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ts))

    fun dateFile(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    fun hm(hour: Int, minute: Int): String {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, hour)
        c.set(Calendar.MINUTE, minute)
        return clock(c.timeInMillis)
    }

    fun dateOnly(ts: Long): String = SimpleDateFormat("EEE d MMM yyyy", Locale.getDefault()).format(Date(ts))

    /** Monday = 0 … Sunday = 6 */
    fun weekdayIndex(ts: Long): Int {
        val c = Calendar.getInstance()
        c.timeInMillis = ts
        return (c.get(Calendar.DAY_OF_WEEK) + 5) % 7
    }

    /** Next due time for a repeating task, always in the future. */
    fun nextOccurrence(due: Long, repeat: Int): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = due
        val now = System.currentTimeMillis()
        var guard = 0
        do {
            when (repeat) {
                1 -> c.add(Calendar.DAY_OF_YEAR, 1)
                2 -> {
                    c.add(Calendar.DAY_OF_YEAR, 1)
                    while (c.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
                        c.add(Calendar.DAY_OF_YEAR, 1)
                    }
                }
                3 -> c.add(Calendar.WEEK_OF_YEAR, 1)
                4 -> c.add(Calendar.MONTH, 1)
                else -> c.add(Calendar.DAY_OF_YEAR, 1)
            }
            guard++
        } while (c.timeInMillis <= now && guard < 1000)
        return c.timeInMillis
    }

    /** Next time a daily-at-HH:mm trigger fires on one of the allowed weekdays (bit0 = Monday). */
    fun nextAt(hour: Int, minute: Int, days: Int): Long? {
        if ((days and 0b1111111) == 0) return null
        val now = System.currentTimeMillis()
        for (d in 0..7) {
            val c = Calendar.getInstance()
            c.add(Calendar.DAY_OF_YEAR, d)
            c.set(Calendar.HOUR_OF_DAY, hour)
            c.set(Calendar.MINUTE, minute)
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
            val t = c.timeInMillis
            if (t > now && ((days shr weekdayIndex(t)) and 1) == 1) return t
        }
        return null
    }

    fun clock(ts: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ts))

    fun formatDue(ts: Long): String {
        val today = startOfDay()
        val day = startOfDay(ts)
        val time = clock(ts)
        return when (day) {
            today -> "Today $time"
            today + DAY -> "Tomorrow $time"
            today - DAY -> "Yesterday $time"
            else -> SimpleDateFormat("EEE d MMM, h:mm a", Locale.getDefault()).format(Date(ts))
        }
    }

    fun dayLabel(ts: Long): String {
        val today = startOfDay()
        return when (startOfDay(ts)) {
            today -> "Today"
            today + DAY -> "Tomorrow"
            else -> SimpleDateFormat("EEE d", Locale.getDefault()).format(Date(ts))
        }
    }

    fun todayLong(): String = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())

    fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when {
            h < 5 -> "Working late"
            h < 12 -> "Good morning"
            h < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    fun mmss(ms: Long): String {
        val totalSec = (ms + 999) / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun duration(minutes: Int): String =
        if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"

    fun relative(ts: Long): String {
        val diff = System.currentTimeMillis() - ts
        return when {
            diff < 60_000L -> "just now"
            diff < 3_600_000L -> "${diff / 60_000L} min ago"
            startOfDay(ts) == startOfDay() -> "today ${clock(ts)}"
            else -> formatDue(ts)
        }
    }
}
