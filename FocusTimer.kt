package com.commandcentre.app.system

import android.content.Context
import com.commandcentre.app.data.Store
import com.commandcentre.app.device.DeviceControls
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Pomodoro-style focus timer that survives the app being closed (state in prefs + alarm). */
object FocusTimer {
    data class State(
        val running: Boolean = false,
        val startedAt: Long = 0L,
        val endAt: Long = 0L,
        val minutes: Int = 25,
        val dndByUs: Boolean = false,
    )

    private const val PREFS = "focus_timer"
    private var initialized = false
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Synchronized
    fun init(ctx: Context) {
        if (initialized) return
        initialized = true
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _state.value = State(
            running = p.getBoolean("running", false),
            startedAt = p.getLong("startedAt", 0L),
            endAt = p.getLong("endAt", 0L),
            minutes = p.getInt("minutes", 25),
            dndByUs = p.getBoolean("dnd", false),
        )
        if (_state.value.running && _state.value.endAt <= System.currentTimeMillis()) complete(ctx)
    }

    private fun persist(ctx: Context, s: State) {
        _state.value = s
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("running", s.running)
            .putLong("startedAt", s.startedAt)
            .putLong("endAt", s.endAt)
            .putInt("minutes", s.minutes)
            .putBoolean("dnd", s.dndByUs)
            .apply()
    }

    fun start(ctx: Context, minutes: Int, silence: Boolean) {
        if (_state.value.running) return
        val now = System.currentTimeMillis()
        val dnd = silence && !DeviceControls.isDndOn(ctx) && DeviceControls.setDnd(ctx, true)
        val s = State(true, now, now + minutes * 60_000L, minutes, dnd)
        persist(ctx, s)
        Alarms.scheduleFocusEnd(ctx, s.endAt)
        RuleEngine.fire(ctx, Triggers.FOCUS_START)
    }

    /** Stop early: logs the minutes actually focused. */
    fun stop(ctx: Context) {
        val s = _state.value
        if (!s.running) return
        val elapsed = ((System.currentTimeMillis() - s.startedAt) / 60_000L).toInt()
        Store.addFocusMinutes(elapsed)
        finish(ctx, s)
    }

    fun complete(ctx: Context) {
        val s = _state.value
        if (!s.running) return
        Store.addFocusMinutes(s.minutes)
        finish(ctx, s)
        Notifier.focusDone(ctx, s.minutes)
    }

    private fun finish(ctx: Context, s: State) {
        Alarms.cancelFocusEnd(ctx)
        if (s.dndByUs) DeviceControls.setDnd(ctx, false)
        persist(ctx, s.copy(running = false, dndByUs = false))
        RuleEngine.fire(ctx, Triggers.FOCUS_END)
    }

    fun restoreAlarm(ctx: Context) {
        val s = _state.value
        if (!s.running) return
        if (s.endAt > System.currentTimeMillis()) Alarms.scheduleFocusEnd(ctx, s.endAt) else complete(ctx)
    }
}
