package com.commandcentre.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** Simple settings. UI observes [changes] to recompose when any setting changes. */
object Prefs {
    private var sp: SharedPreferences? = null
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    fun init(ctx: Context) {
        if (sp == null) sp = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }

    private fun p(): SharedPreferences = sp ?: throw IllegalStateException("Prefs not initialised")
    private fun bump() { _changes.value = _changes.value + 1 }

    private fun bool(k: String, d: Boolean) = p().getBoolean(k, d)
    private fun setBool(k: String, v: Boolean) { p().edit().putBoolean(k, v).apply(); bump() }
    private fun int(k: String, d: Int) = p().getInt(k, d)
    private fun setInt(k: String, v: Int) { p().edit().putInt(k, v).apply(); bump() }
    private fun str(k: String, d: String) = p().getString(k, d) ?: d
    private fun setStr(k: String, v: String) { p().edit().putString(k, v).apply(); bump() }

    var userName: String
        get() = str("userName", "")
        set(v) = setStr("userName", v)

    var appLock: Boolean
        get() = bool("appLock", false)
        set(v) = setBool("appLock", v)

    var briefingOn: Boolean
        get() = bool("briefingOn", false)
        set(v) = setBool("briefingOn", v)

    var briefingHour: Int
        get() = int("briefingHour", 8)
        set(v) = setInt("briefingHour", v)

    var briefingMinute: Int
        get() = int("briefingMinute", 0)
        set(v) = setInt("briefingMinute", v)

    var briefingSpeak: Boolean
        get() = bool("briefingSpeak", false)
        set(v) = setBool("briefingSpeak", v)

    var missedCallTasks: Boolean
        get() = bool("missedCallTasks", true)
        set(v) = setBool("missedCallTasks", v)

    var recordMic: Boolean
        get() = bool("recordMic", false)
        set(v) = setBool("recordMic", v)

    var lastRecording: String
        get() = str("lastRecording", "")
        set(v) = setStr("lastRecording", v)

    /** Apps blocked while a focus session runs. */
    var blockDuringFocus: Set<String>
        get() = p().getStringSet("blockDuringFocus", emptySet())?.toSet() ?: emptySet()
        set(v) { p().edit().putStringSet("blockDuringFocus", v).apply(); bump() }

    /** package -> daily limit in minutes */
    var appLimits: Map<String, Int>
        get() = try {
            val o = JSONObject(str("appLimits", "{}"))
            val m = mutableMapOf<String, Int>()
            for (k in o.keys()) m[k] = o.optInt(k)
            m
        } catch (e: Exception) {
            emptyMap()
        }
        set(v) = setStr("appLimits", JSONObject().apply { v.forEach { (k, n) -> put(k, n) } }.toString())

    fun exportJson(): JSONObject = JSONObject().apply {
        put("userName", userName); put("appLock", appLock)
        put("briefingOn", briefingOn); put("briefingHour", briefingHour); put("briefingMinute", briefingMinute)
        put("briefingSpeak", briefingSpeak); put("missedCallTasks", missedCallTasks); put("recordMic", recordMic)
        put("blockDuringFocus", org.json.JSONArray().apply { blockDuringFocus.forEach { put(it) } })
        put("appLimits", JSONObject().apply { appLimits.forEach { (k, n) -> put(k, n) } })
    }

    fun importJson(o: JSONObject) {
        userName = o.optString("userName", userName)
        appLock = o.optBoolean("appLock", appLock)
        briefingOn = o.optBoolean("briefingOn", briefingOn)
        briefingHour = o.optInt("briefingHour", briefingHour)
        briefingMinute = o.optInt("briefingMinute", briefingMinute)
        briefingSpeak = o.optBoolean("briefingSpeak", briefingSpeak)
        missedCallTasks = o.optBoolean("missedCallTasks", missedCallTasks)
        recordMic = o.optBoolean("recordMic", recordMic)
        o.optJSONArray("blockDuringFocus")?.let { a -> blockDuringFocus = (0 until a.length()).map { a.getString(it) }.toSet() }
        o.optJSONObject("appLimits")?.let { l ->
            val m = mutableMapOf<String, Int>()
            for (k in l.keys()) m[k] = l.optInt(k)
            appLimits = m
        }
    }
}
