package com.commandcentre.app.system

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.commandcentre.app.Actions
import com.commandcentre.app.MainActivity
import com.commandcentre.app.R
import com.commandcentre.app.data.TaskItem
import com.commandcentre.app.util.TimeUtil

object Notifier {
    private const val CH_REMINDERS = "reminders"
    private const val CH_FOCUS = "focus"
    private const val CH_AUTOMATION = "automation"
    private const val CH_BRIEFING = "briefing"
    const val CH_SERVICE = "service"

    private const val FOCUS_NOTIF_ID = 42
    private const val BRIEFING_NOTIF_ID = 43
    const val SERVICE_NOTIF_ID = 44
    const val RECORDER_NOTIF_ID = 45

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    fun createChannels(ctx: Context) {
        val list = listOf(
            NotificationChannel(CH_REMINDERS, "Task reminders", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CH_FOCUS, "Focus timer", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_AUTOMATION, "Automation messages", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_BRIEFING, "Daily briefing", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_SERVICE, "Background engines", NotificationManager.IMPORTANCE_MIN),
        )
        list.forEach { nm(ctx).createNotificationChannel(it) }
    }

    fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun taskNotifId(id: Long): Int = (id % 1_000_000L).toInt() + 1000

    fun openApp(ctx: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getActivity(
            ctx, code,
            Intent(ctx, MainActivity::class.java).setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun taskReminder(ctx: Context, t: TaskItem) {
        if (!canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_REMINDERS)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(t.title)
            .setContentText("Due " + TimeUtil.formatDue(t.due ?: System.currentTimeMillis()))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, Actions.OPEN_TASKS, Alarms.reqCode(t.id)))
            .addAction(0, "Done", Alarms.broadcast(ctx, t.id, Actions.ALARM_TASK_DONE))
            .addAction(0, "Snooze 10 min", Alarms.broadcast(ctx, t.id, Actions.ALARM_TASK_SNOOZE))
            .build()
        nm(ctx).notify(taskNotifId(t.id), n)
    }

    fun placeReminder(ctx: Context, t: TaskItem, place: String, arrived: Boolean) {
        if (!canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_REMINDERS)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(t.title)
            .setContentText((if (arrived) "You've arrived at " else "You've left ") + place)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, Actions.OPEN_TASKS, Alarms.reqCode(t.id)))
            .addAction(0, "Done", Alarms.broadcast(ctx, t.id, Actions.ALARM_TASK_DONE))
            .build()
        nm(ctx).notify(taskNotifId(t.id), n)
    }

    fun focusDone(ctx: Context, minutes: Int) {
        if (!canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_FOCUS)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Focus session complete")
            .setContentText("$minutes minutes logged. Take a short break.")
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, Actions.FOCUS, 7003))
            .build()
        nm(ctx).notify(FOCUS_NOTIF_ID, n)
    }

    fun automation(ctx: Context, title: String, text: String, tap: PendingIntent? = null) {
        if (!canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_AUTOMATION)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(tap ?: openApp(ctx, Actions.OPEN_AUTOMATIONS, 7004))
            .build()
        nm(ctx).notify((System.currentTimeMillis() % 100_000).toInt() + 200_000, n)
    }

    /** Android blocks apps from opening other apps in the background, so we post a one-tap notification. */
    fun openAppPrompt(ctx: Context, pkg: String) {
        val launch = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return
        val label = try {
            @Suppress("DEPRECATION")
            ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
        val pi = PendingIntent.getActivity(
            ctx, pkg.hashCode(), launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        automation(ctx, "Open $label", "Tap to open $label", pi)
    }

    fun briefing(ctx: Context, text: String) {
        if (!canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_BRIEFING)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Your daily briefing")
            .setContentText(text.lineSequence().firstOrNull() ?: text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, Actions.OPEN_TASKS, 7005))
            .addAction(0, "Read aloud", openApp(ctx, Actions.SPEAK_BRIEFING, 7006))
            .build()
        nm(ctx).notify(BRIEFING_NOTIF_ID, n)
    }

    fun service(ctx: Context, title: String, text: String, tap: PendingIntent, stop: PendingIntent? = null): Notification {
        val b = NotificationCompat.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(tap)
        if (stop != null) b.addAction(0, "Stop", stop)
        return b.build()
    }

    fun cancel(ctx: Context, id: Int) = nm(ctx).cancel(id)
}
