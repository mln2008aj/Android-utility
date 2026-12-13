@file:OptIn(ExperimentalMaterial3Api::class)

package com.commandcentre.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.commandcentre.app.data.Prefs
import com.commandcentre.app.data.Store
import com.commandcentre.app.data.TaskItem
import com.commandcentre.app.device.*
import com.commandcentre.app.system.ActionRunner
import com.commandcentre.app.system.Briefing
import com.commandcentre.app.system.FocusTimer
import com.commandcentre.app.system.NotifHub
import com.commandcentre.app.system.Profiles
import com.commandcentre.app.system.Speaker
import com.commandcentre.app.ui.theme.*
import com.commandcentre.app.util.TimeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    onNavigate: (Tab) -> Unit,
    onOpenTool: (String) -> Unit,
    onNewTask: () -> Unit,
    onNewNote: () -> Unit,
    onVoiceNote: () -> Unit,
    onEditTask: (TaskItem) -> Unit,
) {
    val ctx = LocalContext.current
    val tasks by Store.tasks.collectAsState()
    val notes by Store.notes.collectAsState()
    val habits by Store.habits.collectAsState()
    val focusLog by Store.focusLog.collectAsState()
    val pinned by Store.pinnedApps.collectAsState()
    val apps by AppsRepo.apps.collectAsState()
    val focus by FocusTimer.state.collectAsState()
    val torchOn by Torch.on.collectAsState()
    val notifs by NotifHub.items.collectAsState()
    val prefsVersion by Prefs.changes.collectAsState()

    var refreshKey by remember { mutableIntStateOf(0) }
    OnResume { refreshKey++ }
    val initialSnap = remember { DeviceInfo.snapshot(ctx) }
    val snap by produceState(initialSnap, refreshKey) {
        value = DeviceInfo.snapshot(ctx)
        while (true) {
            delay(3000)
            value = DeviceInfo.snapshot(ctx)
        }
    }

    var calGranted by remember { mutableStateOf(CalendarHelper.hasPermission(ctx)) }
    val calPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { calGranted = it }
    val events by produceState(emptyList<CalEvent>(), calGranted, refreshKey) {
        value = withContext(Dispatchers.IO) { CalendarHelper.upcoming(ctx, 7, 6) }
    }
    LaunchedEffect(Unit) { AppsRepo.ensureLoaded(ctx) }

    val open = tasks.filter { !it.done }
    val endToday = TimeUtil.endOfDay()
    val dueToday = open.count { it.due != null && it.due <= endToday }
    val upNext = open.sortedWith(TaskOrder).take(4)
    val focusToday = focusLog[TimeUtil.todayKey()] ?: 0
    val pinnedApps = apps.filter { it.pkg in pinned }
    val todayKey = TimeUtil.todayKey()
    val habitsDone = habits.count { todayKey in it.checks }
    val name = remember(prefsVersion) { Prefs.userName.trim() }

    val actions = listOf(
        QA(Icons.Filled.AddCircle, "Task", Teal) { onNewTask() },
        QA(Icons.Filled.NoteAdd, "Note", Amber) { onNewNote() },
        QA(Icons.Filled.Mic, "Voice note", Violet) { onVoiceNote() },
        QA(Icons.Filled.Timer, if (focus.running) "Focusing" else "Focus 25", Rose, focus.running) {
            if (!focus.running) FocusTimer.start(ctx, 25, false)
            onOpenTool(Tool.FOCUS)
        },
        QA(Icons.Filled.Scanner, "Scan doc", Teal) { onOpenTool(Tool.SCANNER) },
        QA(Icons.Filled.QrCodeScanner, "Scan QR", Sky) { onOpenTool(Tool.SCANNER) },
        QA(if (torchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff, "Torch", Amber, torchOn) { Torch.toggle(ctx) },
        QA(Icons.Filled.DoNotDisturbOn, "DND", Rose, snap.dnd) {
            if (DeviceControls.hasDndAccess(ctx)) {
                DeviceControls.setDnd(ctx, !snap.dnd)
                refreshKey++
            } else {
                toast(ctx, "Allow Do Not Disturb access for Command Centre")
                DeviceControls.openDndAccess(ctx)
            }
        },
        QA(Icons.Filled.Contacts, "Contacts", Mint) { onOpenTool(Tool.CONTACTS) },
        QA(Icons.Filled.CalendarToday, "Calendar", Mint) { onOpenTool(Tool.CALENDAR) },
        QA(Icons.Filled.Wifi, "Wi-Fi", Sky) { DeviceControls.wifi(ctx) },
        QA(Icons.Filled.Folder, "Files", Amber) { onOpenTool(Tool.FILES) },
    )

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        TimeUtil.greeting() + if (name.isNotEmpty()) ", $name" else "",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(TimeUtil.todayLong(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledTonalIconButton(onClick = {
                    toast(ctx, "Reading your briefing…")
                    Speaker.speak(ctx, Briefing.build(ctx).replace("•", ""))
                }) { Icon(Icons.Filled.RecordVoiceOver, "Read my daily briefing") }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    if (snap.charging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryFull,
                    if (snap.charging) "Charging" else "Battery",
                    "${snap.battery}%",
                    when {
                        snap.battery <= 15 -> Rose
                        snap.battery <= 35 -> Amber
                        else -> Mint
                    },
                    Modifier.weight(1f),
                )
                StatTile(Icons.Filled.Storage, "Free storage", DeviceInfo.gb(snap.storageFree), Sky, Modifier.weight(1f))
                StatTile(Icons.Filled.Memory, "Free RAM", DeviceInfo.gb(snap.ramFree), Violet, Modifier.weight(1f))
                StatTile(Icons.Filled.NetworkCheck, "Network", snap.network, Teal, Modifier.weight(1f))
            }
        }

        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(vertical = 16.dp, horizontal = 8.dp)) {
                    Metric("${open.size}", "Open tasks", Teal, Modifier.weight(1f))
                    Metric("$dueToday", "Due today", if (dueToday > 0) Amber else Teal, Modifier.weight(1f))
                    Metric("$focusToday", "Focus min", Rose, Modifier.weight(1f))
                    Metric(if (habits.isEmpty()) "–" else "$habitsDone/${habits.size}", "Habits", Violet, Modifier.weight(1f))
                }
            }
        }

        if (focus.running) {
            item {
                Card(
                    onClick = { onOpenTool(Tool.FOCUS) },
                    colors = CardDefaults.cardColors(containerColor = Rose.copy(alpha = 0.14f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Timer, null, tint = Rose)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Focus session running", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Ends at ${TimeUtil.clock(focus.endAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { FocusTimer.stop(ctx) }) { Text("Stop") }
                    }
                }
            }
        }

        item {
            Column {
                SectionHeader("Quick actions")
                QuickActionGrid(actions)
            }
        }

        item {
            Column {
                SectionHeader("Sound profile", "More") { onOpenTool(Tool.SOUND) }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Profiles.all.forEach { p ->
                        AssistChip(
                            onClick = {
                                val ok = ActionRunner.applyProfile(ctx, p)
                                toast(ctx, if (ok) "${p.label} profile on" else "${p.label}: some settings need permission (Tools → Settings)")
                                refreshKey++
                            },
                            label = { Text(p.label) },
                        )
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader("Up next", "All tasks") { onNavigate(Tab.TASKS) }
                if (upNext.isEmpty()) EmptyHint("Nothing pending. Add a task to get started.")
                upNext.forEach { t ->
                    TaskRow(t, onToggle = { Store.setDone(t.id, !t.done) }, onClick = { onEditTask(t) }, onDelete = null)
                }
            }
        }

        if (habits.isNotEmpty()) {
            item {
                Column {
                    SectionHeader("Habits today", "All habits") { onOpenTool(Tool.HABITS) }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        habits.forEach { h ->
                            FilterChip(
                                selected = todayKey in h.checks,
                                onClick = { Store.toggleHabit(h.id) },
                                label = { Text(h.name) },
                                leadingIcon = if (todayKey in h.checks) {
                                    { Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) }
                                } else null,
                            )
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader("Notifications", "Open") { onOpenTool(Tool.NOTIFS) }
                if (!NotifHub.isEnabled(ctx)) {
                    InfoCard(
                        "See all your notifications in one place and turn missed calls into call-back tasks.",
                        Sky, "Turn on notification access",
                    ) { DeviceControls.notificationAccess(ctx) }
                } else if (notifs.isEmpty()) {
                    EmptyHint("All caught up.")
                } else {
                    val byApp = notifs.groupBy { it.app }.entries.sortedByDescending { it.value.size }.take(4)
                    Card(onClick = { onOpenTool(Tool.NOTIFS) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text("${notifs.size} notifications", fontWeight = FontWeight.SemiBold)
                            Text(
                                byApp.joinToString(" · ") { "${it.key} ${it.value.size}" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader("Calendar · next 7 days", "Open") { onOpenTool(Tool.CALENDAR) }
                when {
                    !calGranted -> OutlinedButton(onClick = { calPerm.launch(Manifest.permission.READ_CALENDAR) }) {
                        Icon(Icons.Filled.CalendarToday, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Show my calendar events")
                    }
                    events.isEmpty() -> EmptyHint("No events in the next 7 days.")
                    else -> events.forEach { e -> EventRow(e) { onOpenTool(Tool.CALENDAR) } }
                }
            }
        }

        item {
            Column {
                SectionHeader("Pinned apps", "Manage") { onNavigate(Tab.APPS) }
                if (pinnedApps.isEmpty()) {
                    EmptyHint("Long-press any app in the Apps tab to pin it here.")
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(pinnedApps, key = { it.pkg }) { a ->
                            AppIcon(a, pinned = false, onClick = { AppsRepo.launch(ctx, a.pkg) })
                        }
                    }
                }
            }
        }

        item {
            Text(
                "${notes.size} notes · ${Store.rules.value.count { it.enabled }} automations on",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Metric(value: String, label: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EventRow(e: CalEvent, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(78.dp)) {
                Text(TimeUtil.dayLabel(e.begin), style = MaterialTheme.typography.labelMedium, color = Mint)
                Text(
                    if (e.allDay) "All day" else TimeUtil.clock(e.begin),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(e.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                e.location?.let {
                    Text(
                        it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
