package com.commandcentre.app.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.commandcentre.app.Actions
import com.commandcentre.app.data.Prefs
import com.commandcentre.app.data.Rule
import com.commandcentre.app.data.Store
import com.commandcentre.app.data.TaskItem
import com.commandcentre.app.util.TimeUtil

object Alarms {
    const val EXTRA_ID = "task_id"

    fun reqCode(id: Long): Int = (id % 1_000_000_000L).toInt()

    private fun am(ctx: Context) = ctx.getSystemService(AlarmManager::class.java)

    /** PendingIntents differ by action, so the same request code can be reused across kinds. */
    fun broadcast(ctx: Context, id: Long, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, reqCode(id),
            Intent(ctx, AlarmReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun taskBroadcast(ctx: Context, id: Long, action: String): PendingIntent = broadcast(ctx, id, action)

    // ---- Tasks ----
    fun scheduleTask(ctx: Context, t: TaskItem) {
        val pi = broadcast(ctx, t.id, Actions.ALARM_TASK)
        am(ctx).cancel(pi)
        val due = t.due
        if (t.done || !t.remind || due == null || due <= System.currentTimeMillis()) return
        setAlarm(ctx, due, pi)
    }

    fun cancelTask(ctx: Context, id: Long) = am(ctx).cancel(broadcast(ctx, id, Actions.ALARM_TASK))

    // ---- Focus ----
    fun scheduleFocusEnd(ctx: Context, at: Long) = setAlarm(ctx, at, broadcast(ctx, 7001L, Actions.ALARM_FOCUS_END))
    fun cancelFocusEnd(ctx: Context) = am(ctx).cancel(broadcast(ctx, 7001L, Actions.ALARM_FOCUS_END))

    // ---- Time-based automation rules ----
    fun scheduleRule(ctx: Context, r: Rule) {
        val pi = broadcast(ctx, r.id, Actions.ALARM_RULE)
        am(ctx).cancel(pi)
        if (!r.enabled || r.trigger.type != Triggers.TIME) return
        val at = TimeUtil.nextAt(r.trigger.hour, r.trigger.minute, r.trigger.days) ?: return
        setAlarm(ctx, at, pi)
    }

    fun cancelRule(ctx: Context, id: Long) = am(ctx).cancel(broadcast(ctx, id, Actions.ALARM_RULE))

    // ---- Daily briefing ----
    fun scheduleBriefing(ctx: Context) {
        val pi = broadcast(ctx, 7002L, Actions.ALARM_BRIEFING)
        am(ctx).cancel(pi)
        if (!Prefs.briefingOn) return
        val at = TimeUtil.nextAt(Prefs.briefingHour, Prefs.briefingMinute, 0b1111111) ?: return
        setAlarm(ctx, at, pi)
    }

    fun canExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am(ctx).canScheduleExactAlarms()

    private fun setAlarm(ctx: Context, at: Long, pi: PendingIntent) {
        val am = am(ctx)
        try {
            if (canExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun rescheduleAll(ctx: Context) {
        Store.tasks.value.forEach { scheduleTask(ctx, it) }
        Store.rules.value.forEach { scheduleRule(ctx, it) }
        scheduleBriefing(ctx)
        FocusTimer.restoreAlarm(ctx)
    }
}
