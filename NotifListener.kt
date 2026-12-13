package com.commandcentre.app.system

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.commandcentre.app.data.Prefs
import com.commandcentre.app.data.Store
import com.commandcentre.app.device.AppsRepo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

data class NotifEntry(
    val key: String,
    val pkg: String,
    val app: String,
    val title: String,
    val text: String,
    val time: Long,
    val missedCall: Boolean,
)

/** In-memory feed of notifications captured by [NotifListener]. */
object NotifHub {
    private val _items = MutableStateFlow<List<NotifEntry>>(emptyList())
    val items: StateFlow<List<NotifEntry>> = _items.asStateFlow()
    private val intents = ConcurrentHashMap<String, PendingIntent>()
    private val handledMissed = mutableSetOf<String>()

    fun isEnabled(ctx: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    @Synchronized
    fun add(e: NotifEntry, pi: PendingIntent?) {
        _items.value = (listOf(e) + _items.value.filterNot { it.key == e.key }).take(300)
        if (pi != null) intents[e.key] = pi
    }

    @Synchronized
    fun remove(key: String) {
        _items.value = _items.value.filterNot { it.key == key }
        intents.remove(key)
    }

    @Synchronized
    fun clear() {
        _items.value = emptyList()
        intents.clear()
    }

    /** Opens the notification's own target; falls back to the app. */
    fun open(ctx: Context, e: NotifEntry) {
        val pi = intents[e.key]
        val sent = pi != null && try {
            if (Build.VERSION.SDK_INT >= 34) {
                val opts = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                pi.send(ctx, 0, null, null, null, null, opts.toBundle())
            } else {
                pi.send()
            }
            true
        } catch (ex: Exception) {
            false
        }
        if (!sent) AppsRepo.launch(ctx, e.pkg)
    }

    fun dismiss(e: NotifEntry) {
        try { NotifListener.instance?.cancelNotification(e.key) } catch (ex: Exception) { }
        remove(e.key)
    }

    @Synchronized
    fun shouldHandleMissed(id: String): Boolean = handledMissed.add(id)
}

class NotifListener : NotificationListenerService() {
    override fun onListenerConnected() {
        instance = this
        Store.init(this)
        try {
            activeNotifications?.sortedBy { it.postTime }?.forEach { handle(it, initial = true) }
        } catch (e: Exception) { }
    }

    override fun onListenerDisconnected() {
        instance = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        handle(sbn, initial = false)
    }

    private fun handle(sbn: StatusBarNotification, initial: Boolean) {
        if (sbn.packageName == packageName || sbn.isOngoing) return
        val n = sbn.notification ?: return
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        val missed = n.category == "missed_call" ||
            title.contains("missed call", ignoreCase = true) || text.contains("missed call", ignoreCase = true)
        val app = try {
            @Suppress("DEPRECATION")
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: Exception) {
            sbn.packageName
        }
        NotifHub.add(NotifEntry(sbn.key, sbn.packageName, app, title, text, sbn.postTime, missed), n.contentIntent)

        if (missed && !initial && Prefs.missedCallTasks && NotifHub.shouldHandleMissed(sbn.key + sbn.postTime)) {
            val who = listOf(title, text).firstOrNull { it.isNotBlank() && !it.contains("missed", ignoreCase = true) }
                ?: text.ifBlank { title }
            Store.addTask(
                title = "Call back $who",
                priority = 2,
                due = System.currentTimeMillis() + 15 * 60_000L,
                remind = true,
            )
            Store.addLog("Missed call from $who → task added")
        }
    }

    companion object {
        @Volatile
        var instance: NotifListener? = null
    }
}
