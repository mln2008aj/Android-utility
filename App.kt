package com.commandcentre.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.commandcentre.app.Actions
import com.commandcentre.app.data.Note
import com.commandcentre.app.data.Store
import com.commandcentre.app.data.TaskItem
import com.commandcentre.app.system.Briefing
import com.commandcentre.app.system.Speaker
import java.io.File

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Dashboard),
    TASKS("Tasks", Icons.Filled.CheckCircle),
    NOTES("Notes", Icons.Filled.Description),
    TOOLS("Tools", Icons.Filled.Widgets),
    APPS("Apps", Icons.Filled.Apps),
}

/** Ids of the screens reachable from the Tools tab. */
object Tool {
    const val FOCUS = "focus"
    const val HABITS = "habits"
    const val CALENDAR = "calendar"
    const val NOTIFS = "notifs"
    const val CONTACTS = "contacts"
    const val AUTOMATIONS = "automations"
    const val PLACES = "places"
    const val SOUND = "sound"
    const val SCANNER = "scanner"
    const val RECORDER = "recorder"
    const val PDF = "pdf"
    const val FILES = "files"
    const val USAGE = "usage"
    const val CONTROLS = "controls"
    const val SETTINGS = "settings"
}

@Composable
fun CommandCentreApp(action: String?, onActionHandled: () -> Unit) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var tool by rememberSaveable { mutableStateOf<String?>(null) }
    var pdfPath by rememberSaveable { mutableStateOf<String?>(null) }
    var newTask by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskItem?>(null) }
    var newNote by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<Note?>(null) }
    var voiceNoteRequest by remember { mutableStateOf(false) }

    val openTool: (String) -> Unit = { id -> tab = Tab.TOOLS; tool = id }
    val openPdf: (File) -> Unit = { f -> pdfPath = f.absolutePath; tab = Tab.TOOLS; tool = Tool.PDF }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    LaunchedEffect(action) {
        when (action) {
            Actions.NEW_TASK -> { tab = Tab.TASKS; newTask = true }
            Actions.NEW_NOTE -> { tab = Tab.NOTES; newNote = true }
            Actions.VOICE_NOTE -> { tab = Tab.NOTES; voiceNoteRequest = true }
            Actions.FOCUS -> openTool(Tool.FOCUS)
            Actions.OPEN_TASKS -> tab = Tab.TASKS
            Actions.OPEN_NOTES -> tab = Tab.NOTES
            Actions.OPEN_AUTOMATIONS -> openTool(Tool.AUTOMATIONS)
            Actions.OPEN_NOTIFS -> openTool(Tool.NOTIFS)
            Actions.OPEN_RECORDER -> openTool(Tool.RECORDER)
            Actions.OPEN_CALENDAR -> openTool(Tool.CALENDAR)
            Actions.SPEAK_BRIEFING -> { tab = Tab.HOME; Speaker.speak(ctx, Briefing.build(ctx).replace("•", "")) }
        }
        if (action != null) onActionHandled()
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = {
                            if (t == Tab.TOOLS && tab == Tab.TOOLS) tool = null
                            tab = t
                        },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                Tab.HOME -> HomeScreen(
                    onNavigate = { tab = it },
                    onOpenTool = openTool,
                    onNewTask = { newTask = true },
                    onNewNote = { newNote = true },
                    onVoiceNote = { tab = Tab.NOTES; voiceNoteRequest = true },
                    onEditTask = { editingTask = it },
                )
                Tab.TASKS -> TasksScreen(onEditTask = { editingTask = it }, onNewTask = { newTask = true })
                Tab.NOTES -> NotesScreen(
                    voiceRequest = voiceNoteRequest,
                    onVoiceHandled = { voiceNoteRequest = false },
                    onNewNote = { newNote = true },
                    onEditNote = { editingNote = it },
                )
                Tab.TOOLS -> {
                    val current = tool
                    if (current == null) ToolsHub(onOpen = openTool)
                    else ToolRouter(
                        id = current,
                        pdfPath = pdfPath,
                        onBack = { tool = null },
                        onOpenTool = openTool,
                        onOpenPdf = openPdf,
                    )
                }
                Tab.APPS -> AppsScreen()
            }
        }
    }

    if (newTask || editingTask != null) {
        val initial = editingTask
        TaskEditorDialog(
            initial = initial,
            onDismiss = { newTask = false; editingTask = null },
        ) { d ->
            if (initial == null) {
                Store.addTask(d.title, d.priority, d.due, d.remind, d.subtasks, d.repeat, d.placeId, d.placeTrigger)
            } else {
                Store.updateTask(
                    initial.copy(
                        title = d.title, priority = d.priority, due = d.due, remind = d.remind,
                        subtasks = d.subtasks, repeat = d.repeat, placeId = d.placeId, placeTrigger = d.placeTrigger,
                    )
                )
            }
            newTask = false
            editingTask = null
        }
    }

    if (newNote || editingNote != null) {
        val initial = editingNote
        NoteEditorDialog(initial = initial, onDismiss = { newNote = false; editingNote = null }) { text ->
            Store.saveNote(initial?.id, text)
            newNote = false
            editingNote = null
        }
    }
}
