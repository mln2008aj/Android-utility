package com.commandcentre.app.data

import android.content.Context
import android.util.Log
import com.commandcentre.app.system.Alarms
import com.commandcentre.app.system.Automation
import com.commandcentre.app.util.TimeUtil
import com.commandcentre.app.widget.CommandWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Single on-device store (JSON file in app-private storage). Nothing leaves the phone
 * unless you export a backup yourself.
 */
object Store {
    private const val FILE = "command_store.json"
    private var appCtx: Context? = null
    private var lastId = 0L

    private val _tasks = MutableStateFlow<List<TaskItem>>(emptyList())
    val tasks: StateFlow<List<TaskItem>> = _tasks.asStateFlow()

    private val _notes = MutableStateFlow<List<Note>>(emptyList())
    val notes: StateFlow<List<Note>> = _notes.asStateFlow()

    private val _pinnedApps = MutableStateFlow<Set<String>>(emptySet())
    val pinnedApps: StateFlow<Set<String>> = _pinnedApps.asStateFlow()

    private val _focusLog = MutableStateFlow<Map<String, Int>>(emptyMap())
    val focusLog: StateFlow<Map<String, Int>> = _focusLog.asStateFlow()

    private val _habits = MutableStateFlow<List<Habit>>(emptyList())
    val habits: StateFlow<List<Habit>> = _habits.asStateFlow()

    private val _places = MutableStateFlow<List<Place>>(emptyList())
    val places: StateFlow<List<Place>> = _places.asStateFlow()

    private val _rules = MutableStateFlow<List<Rule>>(emptyList())
    val rules: StateFlow<List<Rule>> = _rules.asStateFlow()

    private val _log = MutableStateFlow<List<LogEntry>>(emptyList())
    val log: StateFlow<List<LogEntry>> = _log.asStateFlow()

    private val defaultTemplates = listOf(
        "I'm in a meeting, will call you back.",
        "On my way.",
        "Please send the details on WhatsApp.",
        "Will call you in 10 minutes.",
    )
    private val _templates = MutableStateFlow(defaultTemplates)
    val templates: StateFlow<List<String>> = _templates.asStateFlow()

    @Synchronized
    fun init(ctx: Context) {
        if (appCtx != null) return
        appCtx = ctx.applicationContext
        Prefs.init(ctx)
        val f = file(ctx.applicationContext)
        if (f.exists()) {
            try {
                applyJson(JSONObject(f.readText()))
            } catch (e: Exception) {
                Log.e("Store", "Could not read store", e)
            }
        }
    }

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    @Synchronized
    fun newId(): Long {
        var id = System.currentTimeMillis()
        if (id <= lastId) id = lastId + 1
        lastId = id
        return id
    }

    // ---------------- Tasks ----------------

    fun addTask(
        title: String,
        priority: Int = 1,
        due: Long? = null,
        remind: Boolean = false,
        subtasks: List<SubTask> = emptyList(),
        repeat: Int = Repeat.NONE,
        placeId: Long? = null,
        placeTrigger: Int = PlaceTrigger.NONE,
    ): TaskItem {
        val t = TaskItem(
            id = newId(), title = title, priority = priority, due = due, remind = remind,
            subtasks = subtasks, repeat = repeat, placeId = placeId, placeTrigger = placeTrigger,
        )
        _tasks.value = _tasks.value + t
        save()
        appCtx?.let { Alarms.scheduleTask(it, t); if (placeId != null) Automation.syncPlaces(it) }
        return t
    }

    fun updateTask(t: TaskItem) {
        val old = _tasks.value.firstOrNull { it.id == t.id }
        _tasks.value = _tasks.value.map { if (it.id == t.id) t else it }
        save()
        appCtx?.let {
            Alarms.scheduleTask(it, t)
            if (old?.placeId != t.placeId || old?.placeTrigger != t.placeTrigger || old?.done != t.done) Automation.syncPlaces(it)
        }
    }

    /** Completing a repeating task schedules its next occurrence. */
    fun setDone(id: Long, done: Boolean) {
        val t = _tasks.value.firstOrNull { it.id == id } ?: return
        updateTask(t.copy(done = done, doneAt = if (done) System.currentTimeMillis() else null))
        val due = t.due
        if (done && !t.done && t.repeat != Repeat.NONE && due != null) {
            addTask(
                title = t.title, priority = t.priority, due = TimeUtil.nextOccurrence(due, t.repeat), remind = t.remind,
                subtasks = t.subtasks.map { it.copy(done = false) }, repeat = t.repeat,
                placeId = t.placeId, placeTrigger = t.placeTrigger,
            )
        }
    }

    fun toggleSubtask(taskId: Long, subId: Long) {
        val t = _tasks.value.firstOrNull { it.id == taskId } ?: return
        updateTask(t.copy(subtasks = t.subtasks.map { if (it.id == subId) it.copy(done = !it.done) else it }))
    }

    fun deleteTask(id: Long) {
        _tasks.value = _tasks.value.filterNot { it.id == id }
        save()
        appCtx?.let { Alarms.cancelTask(it, id) }
    }

    fun clearCompleted() {
        _tasks.value = _tasks.value.filterNot { it.done }
        save()
    }

    // ---------------- Notes ----------------

    fun saveNote(id: Long?, text: String): Note {
        val existing = id?.let { nid -> _notes.value.firstOrNull { it.id == nid } }
        val note = existing?.copy(text = text, updatedAt = System.currentTimeMillis()) ?: Note(id = newId(), text = text)
        _notes.value = if (existing != null) _notes.value.map { if (it.id == note.id) note else it } else _notes.value + note
        save()
        return note
    }

    fun deleteNote(id: Long) {
        _notes.value = _notes.value.filterNot { it.id == id }
        save()
    }

    fun togglePinNote(id: Long) {
        _notes.value = _notes.value.map { if (it.id == id) it.copy(pinned = !it.pinned) else it }
        save()
    }

    // ---------------- Apps & focus ----------------

    fun togglePinnedApp(pkg: String): Boolean {
        val pinned = pkg !in _pinnedApps.value
        _pinnedApps.value = if (pinned) _pinnedApps.value + pkg else _pinnedApps.value - pkg
        save()
        return pinned
    }

    fun addFocusMinutes(minutes: Int) {
        if (minutes <= 0) return
        val key = TimeUtil.todayKey()
        _focusLog.value = _focusLog.value + (key to ((_focusLog.value[key] ?: 0) + minutes))
        save()
    }

    fun focusMinutesToday(): Int = _focusLog.value[TimeUtil.todayKey()] ?: 0

    // ---------------- Habits ----------------

    fun addHabit(name: String) {
        _habits.value = _habits.value + Habit(newId(), name)
        save()
    }

    fun toggleHabit(id: Long, dayKey: String = TimeUtil.todayKey()) {
        _habits.value = _habits.value.map {
            if (it.id != id) it else it.copy(checks = if (dayKey in it.checks) it.checks - dayKey else it.checks + dayKey)
        }
        save()
    }

    fun deleteHabit(id: Long) {
        _habits.value = _habits.value.filterNot { it.id == id }
        save()
    }

    // ---------------- Places ----------------

    fun savePlace(p: Place) {
        _places.value = if (_places.value.any { it.id == p.id }) _places.value.map { if (it.id == p.id) p else it }
        else _places.value + p
        save()
        appCtx?.let { Automation.syncPlaces(it) }
    }

    fun deletePlace(id: Long) {
        _places.value = _places.value.filterNot { it.id == id }
        save()
        appCtx?.let { Automation.syncPlaces(it) }
    }

    // ---------------- Automation rules ----------------

    fun saveRule(r: Rule) {
        _rules.value = if (_rules.value.any { it.id == r.id }) _rules.value.map { if (it.id == r.id) r else it }
        else _rules.value + r
        save()
        appCtx?.let { Automation.sync(it) }
    }

    fun setRuleEnabled(id: Long, enabled: Boolean) {
        val r = _rules.value.firstOrNull { it.id == id } ?: return
        saveRule(r.copy(enabled = enabled))
    }

    fun deleteRule(id: Long) {
        _rules.value = _rules.value.filterNot { it.id == id }
        save()
        appCtx?.let { Alarms.cancelRule(it, id); Automation.sync(it) }
    }

    fun markRuleRun(id: Long) {
        _rules.value = _rules.value.map { if (it.id == id) it.copy(lastRun = System.currentTimeMillis()) else it }
        save()
    }

    fun addLog(text: String) {
        _log.value = (listOf(LogEntry(System.currentTimeMillis(), text)) + _log.value).take(100)
        save()
    }

    fun clearLog() {
        _log.value = emptyList()
        save()
    }

    // ---------------- Message templates ----------------

    fun addTemplate(text: String) {
        _templates.value = _templates.value + text
        save()
    }

    fun deleteTemplate(text: String) {
        _templates.value = _templates.value - text
        save()
    }

    // ---------------- Backup ----------------

    fun exportJson(): String = toJson().put("settings", Prefs.exportJson()).put("version", 2).toString(2)

    /** Replaces everything with a backup. Returns false if the file isn't a Command Centre backup. */
    fun importJson(text: String): Boolean {
        val root = try { JSONObject(text) } catch (e: Exception) { return false }
        if (!root.has("tasks") && !root.has("notes")) return false
        applyJson(root)
        root.optJSONObject("settings")?.let { Prefs.importJson(it) }
        save()
        appCtx?.let { Alarms.rescheduleAll(it); Automation.sync(it) }
        return true
    }

    // ---------------- Persistence ----------------

    private fun applyJson(root: JSONObject) {
        _tasks.value = root.optJSONArray("tasks").mapObjects { taskFrom(it) }
        _notes.value = root.optJSONArray("notes").mapObjects { noteFrom(it) }
        val pa = root.optJSONArray("pinnedApps") ?: JSONArray()
        _pinnedApps.value = (0 until pa.length()).map { pa.getString(it) }.toSet()
        val fo = root.optJSONObject("focusLog") ?: JSONObject()
        val log = mutableMapOf<String, Int>()
        for (k in fo.keys()) log[k] = fo.optInt(k, 0)
        _focusLog.value = log
        _habits.value = root.optJSONArray("habits").mapObjects { habitFrom(it) }
        _places.value = root.optJSONArray("places").mapObjects { placeFrom(it) }
        _rules.value = root.optJSONArray("rules").mapObjects { ruleFrom(it) }
        _log.value = root.optJSONArray("log").mapObjects { LogEntry(it.optLong("time"), it.optString("text")) }
        root.optJSONArray("templates")?.let { ta -> _templates.value = (0 until ta.length()).map { ta.getString(it) } }
        val ids = _tasks.value.map { it.id } + _notes.value.map { it.id } + _habits.value.map { it.id } +
            _places.value.map { it.id } + _rules.value.map { it.id }
        lastId = maxOf(lastId, ids.maxOrNull() ?: 0L)
    }

    private fun toJson(): JSONObject = JSONObject().apply {
        put("tasks", JSONArray().apply { _tasks.value.forEach { put(it.toJson()) } })
        put("notes", JSONArray().apply { _notes.value.forEach { put(it.toJson()) } })
        put("pinnedApps", JSONArray().apply { _pinnedApps.value.forEach { put(it) } })
        put("focusLog", JSONObject().apply { _focusLog.value.forEach { (k, v) -> put(k, v) } })
        put("habits", JSONArray().apply { _habits.value.forEach { put(it.toJson()) } })
        put("places", JSONArray().apply { _places.value.forEach { put(it.toJson()) } })
        put("rules", JSONArray().apply { _rules.value.forEach { put(it.toJson()) } })
        put("log", JSONArray().apply { _log.value.forEach { put(JSONObject().put("time", it.time).put("text", it.text)) } })
        put("templates", JSONArray().apply { _templates.value.forEach { put(it) } })
    }

    @Synchronized
    private fun save() {
        val ctx = appCtx ?: return
        try {
            val json = toJson().toString()
            val tmp = File(ctx.filesDir, "$FILE.tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(file(ctx))) file(ctx).writeText(json)
        } catch (e: Exception) {
            Log.e("Store", "Could not save store", e)
        }
        CommandWidget.refresh(ctx)
    }
}
