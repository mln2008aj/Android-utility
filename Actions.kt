package com.commandcentre.app

object Actions {
    const val PREFIX = "com.commandcentre.app."

    // Launch actions (shortcuts, widget, tile, notifications)
    const val NEW_TASK = PREFIX + "NEW_TASK"
    const val NEW_NOTE = PREFIX + "NEW_NOTE"
    const val VOICE_NOTE = PREFIX + "VOICE_NOTE"
    const val FOCUS = PREFIX + "FOCUS"
    const val OPEN_TASKS = PREFIX + "OPEN_TASKS"
    const val OPEN_NOTES = PREFIX + "OPEN_NOTES"
    const val OPEN_AUTOMATIONS = PREFIX + "OPEN_AUTOMATIONS"
    const val OPEN_NOTIFS = PREFIX + "OPEN_NOTIFS"
    const val OPEN_RECORDER = PREFIX + "OPEN_RECORDER"
    const val OPEN_CALENDAR = PREFIX + "OPEN_CALENDAR"
    const val SPEAK_BRIEFING = PREFIX + "SPEAK_BRIEFING"

    // Alarm broadcasts
    const val ALARM_TASK = PREFIX + "ALARM_TASK"
    const val ALARM_TASK_DONE = PREFIX + "ALARM_TASK_DONE"
    const val ALARM_TASK_SNOOZE = PREFIX + "ALARM_TASK_SNOOZE"
    const val ALARM_FOCUS_END = PREFIX + "ALARM_FOCUS_END"
    const val ALARM_RULE = PREFIX + "ALARM_RULE"
    const val ALARM_BRIEFING = PREFIX + "ALARM_BRIEFING"
    const val GEOFENCE = PREFIX + "GEOFENCE"

    // Service commands
    const val RECORDER_START = PREFIX + "RECORDER_START"
    const val RECORDER_STOP = PREFIX + "RECORDER_STOP"
}
