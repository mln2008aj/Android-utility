package com.commandcentre.app.system

import android.content.Context
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import com.commandcentre.app.data.Prefs
import com.commandcentre.app.data.Rule
import com.commandcentre.app.data.RuleAction
import com.commandcentre.app.data.Store
import com.commandcentre.app.data.Trigger
import com.commandcentre.app.device.CalendarHelper
import com.commandcentre.app.device.DeviceControls
import com.commandcentre.app.device.DisplayControl
import com.commandcentre.app.device.SoundControl
import com.commandcentre.app.util.TimeUtil
import java.util.Locale

/** Things that can start a rule. */
object Triggers {
    const val TIME = "time"
    const val CHARGING_ON = "charging_on"
    const val CHARGING_OFF = "charging_off"
    const val HEADPHONES_ON = "headphones_on"
    const val HEADPHONES_OFF = "headphones_off"
    const val WIFI_ON = "wifi_on"
    const val WIFI_OFF = "wifi_off"
    const val BATTERY_LOW = "battery_low"
    const val PLACE_ENTER = "place_enter"
    const val PLACE_EXIT = "place_exit"
    const val FOCUS_START = "focus_start"
    const val FOCUS_END = "focus_end"

    val all = listOf(
        TIME to "At a time",
        PLACE_ENTER to "Arrive at a place",
        PLACE_EXIT to "Leave a place",
        CHARGING_ON to "Charger connected",
        CHARGING_OFF to "Charger disconnected",
        HEADPHONES_ON to "Headphones connected",
        HEADPHONES_OFF to "Headphones disconnected",
        WIFI_ON to "Wi-Fi connected",
        WIFI_OFF to "Wi-Fi disconnected",
        BATTERY_LOW to "Battery drops below",
        FOCUS_START to "Focus session starts",
        FOCUS_END to "Focus session ends",
    )

    /** Triggers that need the always-on automation engine. */
    val needsEngine = setOf(CHARGING_ON, CHARGING_OFF, HEADPHONES_ON, HEADPHONES_OFF, WIFI_ON, WIFI_OFF, BATTERY_LOW)

    fun label(type: String) = all.firstOrNull { it.first == type }?.second ?: type

    fun describe(t: Trigger): String {
        val place = t.placeId?.let { id -> Store.places.value.firstOrNull { it.id == id }?.name } ?: "a place"
        return when (t.type) {
            TIME -> "At ${TimeUtil.hm(t.hour, t.minute)} · ${daysLabel(t.days)}"
            PLACE_ENTER -> "Arrive at $place"
            PLACE_EXIT -> "Leave $place"
            BATTERY_LOW -> "Battery below ${t.value}%"
            else -> label(t.type)
        }
    }

    fun daysLabel(days: Int): String {
        val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        return when (days and 0b1111111) {
            0b1111111 -> "every day"
            0b0011111 -> "weekdays"
            0b1100000 -> "weekends"
            else -> names.filterIndexed { i, _ -> ((days shr i) and 1) == 1 }.joinToString(" ")
        }
    }
}

/** Things a rule (or a profile) can do. */
object Acts {
    const val RINGER = "ringer"            // value: 0 normal, 1 vibrate, 2 silent
    const val DND = "dnd"                  // value: 1 on, 0 off
    const val VOLUME_MEDIA = "vol_media"   // value: percent
    const val VOLUME_RING = "vol_ring"     // value: percent
    const val BRIGHTNESS = "brightness"    // value: percent, -1 = auto
    const val ROTATION = "rotation"        // value: 1 on, 0 off
    const val NOTIFY = "notify"            // text
    const val SPEAK = "speak"              // text
    const val BRIEFING = "briefing"        // value: 1 = read aloud
    const val START_FOCUS = "focus"        // value: minutes
    const val OPEN_APP = "open_app"        // text: package
    const val PROFILE = "profile"          // text: profile id

    val all = listOf(
        RINGER to "Ringer mode",
        DND to "Do Not Disturb",
        VOLUME_MEDIA to "Media volume",
        VOLUME_RING to "Ring volume",
        BRIGHTNESS to "Screen brightness",
        ROTATION to "Auto-rotate",
        NOTIFY to "Show a message",
        SPEAK to "Speak a message",
        BRIEFING to "Daily briefing",
        START_FOCUS to "Start focus timer",
        OPEN_APP to "Open an app",
        PROFILE to "Apply a sound profile",
    )

    fun describe(a: RuleAction): String = when (a.type) {
        RINGER -> "Ringer: " + listOf("normal", "vibrate", "silent").getOrElse(a.value) { "normal" }
        DND -> "Do Not Disturb " + if (a.value == 1) "on" else "off"
        VOLUME_MEDIA -> "Media volume ${a.value}%"
        VOLUME_RING -> "Ring volume ${a.value}%"
        BRIGHTNESS -> if (a.value < 0) "Brightness: auto" else "Brightness ${a.value}%"
        ROTATION -> "Auto-rotate " + if (a.value == 1) "on" else "off"
        NOTIFY -> "Message: \"${a.text}\""
        SPEAK -> "Say: \"${a.text}\""
        BRIEFING -> if (a.value == 1) "Briefing (read aloud)" else "Briefing"
        START_FOCUS -> "Focus ${a.value} min"
        OPEN_APP -> "Open app"
        PROFILE -> "Profile: " + (Profiles.byId(a.text)?.label ?: a.text)
        else -> a.type
    }
}

data class Profile(val id: String, val label: String, val desc: String, val actions: List<RuleAction>)

object Profiles {
    val all = listOf(
        Profile(
            "meeting", "Meeting", "Vibrate, media muted",
            listOf(RuleAction(Acts.RINGER, 1), RuleAction(Acts.VOLUME_MEDIA, 0)),
        ),
        Profile(
            "office", "Office", "Ring 40%, media 30%",
            listOf(RuleAction(Acts.DND, 0), RuleAction(Acts.RINGER, 0), RuleAction(Acts.VOLUME_RING, 40), RuleAction(Acts.VOLUME_MEDIA, 30)),
        ),
        Profile(
            "home", "Home", "Ring 80%, media 60%",
            listOf(RuleAction(Acts.DND, 0), RuleAction(Acts.RINGER, 0), RuleAction(Acts.VOLUME_RING, 80), RuleAction(Acts.VOLUME_MEDIA, 60)),
        ),
        Profile(
            "night", "Night", "Do Not Disturb, dim screen",
            listOf(RuleAction(Acts.DND, 1), RuleAction(Acts.BRIGHTNESS, 10)),
        ),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id }
}

object ActionRunner {
    /** Runs one action. Returns false if Android refused (usually a missing permission). */
    fun run(ctx: Context, a: RuleAction, ruleName: String = "Command Centre"): Boolean = try {
        when (a.type) {
            Acts.RINGER -> SoundControl.setRinger(ctx, a.value)
            Acts.DND -> DeviceControls.setDnd(ctx, a.value == 1)
            Acts.VOLUME_MEDIA -> SoundControl.setVolumePercent(ctx, AudioManager.STREAM_MUSIC, a.value)
            Acts.VOLUME_RING -> SoundControl.setVolumePercent(ctx, AudioManager.STREAM_RING, a.value)
            Acts.BRIGHTNESS -> if (a.value < 0) DisplayControl.setAutoBrightness(ctx, true) else DisplayControl.setBrightness(ctx, a.value)
            Acts.ROTATION -> DisplayControl.setAutoRotate(ctx, a.value == 1)
            Acts.NOTIFY -> { Notifier.automation(ctx, ruleName, a.text); true }
            Acts.SPEAK -> { Speaker.speak(ctx, a.text); true }
            Acts.BRIEFING -> { Briefing.deliver(ctx, a.value == 1); true }
            Acts.START_FOCUS -> { FocusTimer.start(ctx, a.value.coerceAtLeast(5), false); true }
            Acts.OPEN_APP -> { Notifier.openAppPrompt(ctx, a.text); true }
            Acts.PROFILE -> Profiles.byId(a.text)?.actions?.map { run(ctx, it, ruleName) }?.all { it } ?: false
            else -> false
        }
    } catch (e: Exception) {
        false
    }

    fun applyProfile(ctx: Context, p: Profile): Boolean {
        val ok = p.actions.map { run(ctx, it, p.label) }.all { it }
        Store.addLog("Profile ${p.label} applied" + if (ok) "" else " (some settings need permission)")
        return ok
    }
}

object RuleEngine {
    /** Runs every enabled rule with this trigger type (optionally only for one place). */
    fun fire(ctx: Context, type: String, placeId: Long? = null) {
        Store.init(ctx)
        Store.rules.value
            .filter { it.enabled && it.trigger.type == type && (placeId == null || it.trigger.placeId == placeId) }
            .forEach { run(ctx, it) }
    }

    fun fireBattery(ctx: Context, previous: Int, level: Int) {
        Store.rules.value
            .filter { it.enabled && it.trigger.type == Triggers.BATTERY_LOW }
            .filter { level <= it.trigger.value && previous > it.trigger.value }
            .forEach { run(ctx, it) }
    }

    fun runTimeRule(ctx: Context, id: Long) {
        Store.init(ctx)
        val r = Store.rules.value.firstOrNull { it.id == id } ?: return
        if (!r.enabled) return
        val today = TimeUtil.weekdayIndex(System.currentTimeMillis())
        if (((r.trigger.days shr today) and 1) == 1) run(ctx, r)
    }

    fun run(ctx: Context, r: Rule) {
        val results = r.actions.map { ActionRunner.run(ctx, it, r.name) }
        Store.markRuleRun(r.id)
        val failed = results.count { !it }
        Store.addLog("${r.name}: ran ${r.actions.size} action(s)" + if (failed > 0) ", $failed need permission" else "")
    }
}

object Automation {
    /** Re-applies alarms, the background engine and geofences after any rule change. */
    fun sync(ctx: Context) {
        Store.rules.value.forEach { Alarms.scheduleRule(ctx, it) }
        Alarms.scheduleBriefing(ctx)
        val needEngine = Store.rules.value.any { it.enabled && it.trigger.type in Triggers.needsEngine }
        AutomationService.setRunning(ctx, needEngine)
        syncPlaces(ctx)
    }

    fun syncPlaces(ctx: Context) = GeoFences.sync(ctx)
}

/** Builds the morning summary from tasks, calendar and habits. */
object Briefing {
    fun build(ctx: Context): String {
        Store.init(ctx)
        val now = System.currentTimeMillis()
        val endToday = TimeUtil.endOfDay()
        val open = Store.tasks.value.filter { !it.done }
        val overdue = open.filter { val d = it.due; d != null && d < TimeUtil.startOfDay() }
        val today = open.filter { val d = it.due; d != null && d in TimeUtil.startOfDay()..endToday }
            .sortedBy { it.due ?: Long.MAX_VALUE }
        val events = CalendarHelper.upcoming(ctx, 1, 10).filter { it.begin <= endToday }
        val habits = Store.habits.value
        val pendingHabits = habits.filter { TimeUtil.todayKey() !in it.checks }
        val name = Prefs.userName.trim()

        val sb = StringBuilder()
        sb.append(TimeUtil.greeting()).append(if (name.isNotEmpty()) ", $name." else ".").append(" It's ").append(TimeUtil.todayLong()).append(".\n")
        if (today.isEmpty() && overdue.isEmpty()) sb.append("No tasks due today.\n")
        else {
            sb.append("${today.size} task(s) due today")
            if (overdue.isNotEmpty()) sb.append(" and ${overdue.size} overdue")
            sb.append(":\n")
            (overdue + today).take(6).forEach { t ->
                sb.append("• ").append(t.title)
                t.due?.let { d -> sb.append(if (d < now) " (overdue)" else " at " + TimeUtil.clock(d)) }
                sb.append("\n")
            }
        }
        if (events.isNotEmpty()) {
            sb.append("${events.size} event(s) today:\n")
            events.take(5).forEach { e ->
                sb.append("• ").append(e.title).append(if (e.allDay) " (all day)" else " at " + TimeUtil.clock(e.begin)).append("\n")
            }
        }
        if (habits.isNotEmpty()) sb.append("Habits left today: ${pendingHabits.size} of ${habits.size}.\n")
        val focusYesterday = Store.focusLog.value[TimeUtil.dayKey(now - TimeUtil.DAY)] ?: 0
        if (focusYesterday > 0) sb.append("Yesterday you focused for ${TimeUtil.duration(focusYesterday)}.\n")
        return sb.toString().trim()
    }

    fun deliver(ctx: Context, speak: Boolean) {
        val text = build(ctx)
        Notifier.briefing(ctx, text)
        if (speak) Speaker.speak(ctx, text.replace("•", ""))
        Store.addLog("Daily briefing delivered")
    }
}

/** Shared text-to-speech engine. */
object Speaker {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val pending = mutableListOf<String>()

    @Synchronized
    fun speak(ctx: Context, text: String) {
        if (text.isBlank()) return
        if (tts == null) {
            pending += text
            tts = TextToSpeech(ctx.applicationContext) { status -> onInit(status) }
            return
        }
        if (ready) say(text) else pending += text
    }

    @Synchronized
    private fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            tts?.setLanguage(Locale.getDefault())
            pending.forEach { say(it) }
        }
        pending.clear()
    }

    private fun say(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "cc-" + System.nanoTime())
    }

    fun stop() {
        tts?.stop()
    }
}
