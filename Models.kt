package com.commandcentre.app.data

import org.json.JSONArray
import org.json.JSONObject

data class SubTask(val id: Long, val text: String, val done: Boolean = false)

data class TaskItem(
    val id: Long,
    val title: String,
    val priority: Int = 1, // 0 = low, 1 = medium, 2 = high
    val due: Long? = null,
    val remind: Boolean = false,
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val doneAt: Long? = null,
    val subtasks: List<SubTask> = emptyList(),
    val repeat: Int = Repeat.NONE,
    val placeId: Long? = null,
    val placeTrigger: Int = PlaceTrigger.NONE,
)

object Repeat {
    const val NONE = 0
    const val DAILY = 1
    const val WEEKDAYS = 2
    const val WEEKLY = 3
    const val MONTHLY = 4
    val labels = listOf("No repeat", "Daily", "Weekdays", "Weekly", "Monthly")
}

object PlaceTrigger {
    const val NONE = 0
    const val ARRIVE = 1
    const val LEAVE = 2
}

data class Note(
    val id: Long,
    val text: String,
    val pinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
)

data class Habit(
    val id: Long,
    val name: String,
    val checks: Set<String> = emptySet(), // yyyy-MM-dd keys
    val createdAt: Long = System.currentTimeMillis(),
)

data class Place(
    val id: Long,
    val name: String,
    val lat: Double,
    val lng: Double,
    val radius: Int = 150,
)

/** When a rule runs. Fields not used by a trigger type are ignored. */
data class Trigger(
    val type: String,
    val hour: Int = 9,
    val minute: Int = 0,
    val days: Int = 0b1111111, // bit0 = Monday … bit6 = Sunday
    val placeId: Long? = null,
    val value: Int = 20, // battery threshold %
)

/** What a rule does. value/text meaning depends on type. */
data class RuleAction(val type: String, val value: Int = 0, val text: String = "")

data class Rule(
    val id: Long,
    val name: String,
    val enabled: Boolean = true,
    val trigger: Trigger,
    val actions: List<RuleAction>,
    val lastRun: Long = 0L,
)

data class LogEntry(val time: Long, val text: String)

// ---------------- JSON mapping ----------------

internal fun JSONObject.optLongOrNull(key: String): Long? = if (has(key) && !isNull(key)) getLong(key) else null

internal fun SubTask.toJson() = JSONObject().put("id", id).put("text", text).put("done", done)
internal fun subTaskFrom(o: JSONObject) = SubTask(o.getLong("id"), o.optString("text"), o.optBoolean("done"))

internal fun TaskItem.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("title", title)
    put("priority", priority)
    put("due", due ?: JSONObject.NULL)
    put("remind", remind)
    put("done", done)
    put("createdAt", createdAt)
    put("doneAt", doneAt ?: JSONObject.NULL)
    put("subtasks", JSONArray().apply { subtasks.forEach { put(it.toJson()) } })
    put("repeat", repeat)
    put("placeId", placeId ?: JSONObject.NULL)
    put("placeTrigger", placeTrigger)
}

internal fun taskFrom(o: JSONObject): TaskItem {
    val sa = o.optJSONArray("subtasks") ?: JSONArray()
    return TaskItem(
        id = o.getLong("id"),
        title = o.optString("title"),
        priority = o.optInt("priority", 1),
        due = o.optLongOrNull("due"),
        remind = o.optBoolean("remind"),
        done = o.optBoolean("done"),
        createdAt = o.optLong("createdAt"),
        doneAt = o.optLongOrNull("doneAt"),
        subtasks = (0 until sa.length()).map { subTaskFrom(sa.getJSONObject(it)) },
        repeat = o.optInt("repeat", 0),
        placeId = o.optLongOrNull("placeId"),
        placeTrigger = o.optInt("placeTrigger", 0),
    )
}

internal fun Note.toJson() = JSONObject().put("id", id).put("text", text).put("pinned", pinned).put("updatedAt", updatedAt)
internal fun noteFrom(o: JSONObject) = Note(o.getLong("id"), o.optString("text"), o.optBoolean("pinned"), o.optLong("updatedAt"))

internal fun Habit.toJson() = JSONObject().put("id", id).put("name", name).put("createdAt", createdAt)
    .put("checks", JSONArray().apply { checks.forEach { put(it) } })

internal fun habitFrom(o: JSONObject): Habit {
    val ca = o.optJSONArray("checks") ?: JSONArray()
    return Habit(o.getLong("id"), o.optString("name"), (0 until ca.length()).map { ca.getString(it) }.toSet(), o.optLong("createdAt"))
}

internal fun Place.toJson() = JSONObject().put("id", id).put("name", name).put("lat", lat).put("lng", lng).put("radius", radius)
internal fun placeFrom(o: JSONObject) = Place(o.getLong("id"), o.optString("name"), o.optDouble("lat"), o.optDouble("lng"), o.optInt("radius", 150))

internal fun Trigger.toJson() = JSONObject().put("type", type).put("hour", hour).put("minute", minute).put("days", days)
    .put("placeId", placeId ?: JSONObject.NULL).put("value", value)

internal fun triggerFrom(o: JSONObject) = Trigger(
    o.optString("type"), o.optInt("hour", 9), o.optInt("minute", 0), o.optInt("days", 127),
    o.optLongOrNull("placeId"), o.optInt("value", 20),
)

internal fun RuleAction.toJson() = JSONObject().put("type", type).put("value", value).put("text", text)
internal fun actionFrom(o: JSONObject) = RuleAction(o.optString("type"), o.optInt("value"), o.optString("text"))

internal fun Rule.toJson() = JSONObject().put("id", id).put("name", name).put("enabled", enabled)
    .put("trigger", trigger.toJson()).put("lastRun", lastRun)
    .put("actions", JSONArray().apply { actions.forEach { put(it.toJson()) } })

internal fun ruleFrom(o: JSONObject): Rule {
    val aa = o.optJSONArray("actions") ?: JSONArray()
    return Rule(
        id = o.getLong("id"),
        name = o.optString("name"),
        enabled = o.optBoolean("enabled", true),
        trigger = triggerFrom(o.optJSONObject("trigger") ?: JSONObject()),
        actions = (0 until aa.length()).map { actionFrom(aa.getJSONObject(it)) },
        lastRun = o.optLong("lastRun"),
    )
}

internal fun <T> JSONArray?.mapObjects(f: (JSONObject) -> T): List<T> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { i -> try { f(getJSONObject(i)) } catch (e: Exception) { null } }
}
