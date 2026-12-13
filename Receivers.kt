package com.commandcentre.app.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.commandcentre.app.Actions
import com.commandcentre.app.data.PlaceTrigger
import com.commandcentre.app.data.Store
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        FocusTimer.init(context)
        val id = intent.getLongExtra(Alarms.EXTRA_ID, -1L)
        when (intent.action) {
            Actions.ALARM_TASK -> {
                val t = Store.tasks.value.firstOrNull { it.id == id } ?: return
                if (!t.done) Notifier.taskReminder(context, t)
            }
            Actions.ALARM_TASK_DONE -> {
                Store.setDone(id, true)
                Notifier.cancel(context, Notifier.taskNotifId(id))
            }
            Actions.ALARM_TASK_SNOOZE -> {
                val t = Store.tasks.value.firstOrNull { it.id == id } ?: return
                Store.updateTask(t.copy(due = System.currentTimeMillis() + 10 * 60_000L, remind = true))
                Notifier.cancel(context, Notifier.taskNotifId(id))
            }
            Actions.ALARM_FOCUS_END -> FocusTimer.complete(context)
            Actions.ALARM_RULE -> {
                val pending = goAsync()
                try {
                    RuleEngine.runTimeRule(context, id)
                } finally {
                    val rule = Store.rules.value.firstOrNull { it.id == id }
                    if (rule != null) Alarms.scheduleRule(context, rule)
                    pending.finish()
                }
            }
            Actions.ALARM_BRIEFING -> {
                Briefing.deliver(context, com.commandcentre.app.data.Prefs.briefingSpeak)
                Alarms.scheduleBriefing(context)
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        FocusTimer.init(context)
        Alarms.rescheduleAll(context)
        Automation.sync(context)
    }
}

/** Arrive / leave a saved place. */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        val ev = GeofencingEvent.fromIntent(intent) ?: return
        if (ev.hasError()) return
        val enter = when (ev.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> true
            Geofence.GEOFENCE_TRANSITION_EXIT -> false
            else -> return
        }
        val fences = ev.triggeringGeofences ?: return
        for (g in fences) {
            val placeId = g.requestId.toLongOrNull() ?: continue
            val place = Store.places.value.firstOrNull { it.id == placeId } ?: continue
            RuleEngine.fire(context, if (enter) Triggers.PLACE_ENTER else Triggers.PLACE_EXIT, placeId)
            val want = if (enter) PlaceTrigger.ARRIVE else PlaceTrigger.LEAVE
            Store.tasks.value
                .filter { !it.done && it.placeId == placeId && it.placeTrigger == want }
                .forEach { Notifier.placeReminder(context, it, place.name, enter) }
        }
    }
}
