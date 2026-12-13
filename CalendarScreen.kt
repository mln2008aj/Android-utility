@file:OptIn(ExperimentalMaterial3Api::class)

package com.commandcentre.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.commandcentre.app.device.*
import com.commandcentre.app.ui.theme.*
import com.commandcentre.app.util.TimeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun CalendarScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var refreshKey by remember { mutableIntStateOf(0) }
    OnResume { refreshKey++ }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refreshKey++ }
    val canRead = remember(refreshKey) { CalendarHelper.hasPermission(ctx) }
    val canWrite = remember(refreshKey) { CalendarRepo.canWrite(ctx) }
    val events by produceState(emptyList<CalEventFull>(), refreshKey, canRead) {
        value = withContext(Dispatchers.IO) { CalendarRepo.events(ctx, 30) }
    }
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CalEventFull?>(null) }

    SubScreen("Calendar", onBack, actions = {
        IconButton(onClick = { DeviceControls.openCalendar(ctx) }) { Icon(Icons.Filled.OpenInNew, "Open calendar app") }
    }) {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!canRead || !canWrite) {
                    item {
                        InfoCard("Allow calendar access to see, add and edit events here.", Mint, "Allow calendar access") {
                            perms.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                        }
                    }
                }
                if (canRead && events.isEmpty()) item { EmptyHint("No events in the next 30 days.") }
                val grouped = events.groupBy { TimeUtil.dayKey(it.begin) }
                grouped.forEach { (_, list) ->
                    item {
                        Text(
                            TimeUtil.dayLabel(list.first().begin) + " · " + TimeUtil.dateOnly(list.first().begin),
                            style = MaterialTheme.typography.labelLarge,
                            color = Mint,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(list, key = { "${it.eventId}-${it.begin}" }) { e ->
                        Card(onClick = { if (canWrite) editing = e }, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.width(84.dp)) {
                                    Text(if (e.allDay) "All day" else TimeUtil.clock(e.begin), style = MaterialTheme.typography.labelMedium)
                                    if (!e.allDay) {
                                        Text(TimeUtil.clock(e.end), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(e.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (e.location.isNotBlank()) {
                                        Text(e.location, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                                if (e.recurring) Icon(Icons.Filled.Repeat, "Repeats", Modifier.size(16.dp), tint = Violet)
                            }
                        }
                    }
                }
            }
            if (canWrite) {
                ExtendedFloatingActionButton(
                    onClick = { creating = true },
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text("New event") },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                )
            }
        }
    }

    if (creating || editing != null) {
        EventEditorDialog(editing, onDismiss = { creating = false; editing = null }, onDone = {
            creating = false
            editing = null
            refreshKey++
        })
    }
}

@Composable
private fun EventEditorDialog(initial: CalEventFull?, onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val calendars = remember { CalendarRepo.writableCalendars(ctx) }
    val defaultStart = remember {
        val h = System.currentTimeMillis() + 3_600_000L
        h - h % 3_600_000L
    }
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var location by remember { mutableStateOf(initial?.location ?: "") }
    var begin by remember { mutableLongStateOf(initial?.begin ?: defaultStart) }
    var end by remember { mutableLongStateOf(initial?.end ?: (defaultStart + 3_600_000L)) }
    var allDay by remember { mutableStateOf(initial?.allDay ?: false) }
    var repeat by remember { mutableIntStateOf(0) }
    var reminder by remember { mutableStateOf<Int?>(15) }
    var calId by remember { mutableStateOf(initial?.calendarId ?: calendars.firstOrNull()?.id) }
    var confirmDelete by remember { mutableStateOf(false) }
    val timesLocked = initial != null && (initial.recurring || initial.allDay)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New event" else "Edit event") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("Place (optional)") }, modifier = Modifier.fillMaxWidth())
                if (timesLocked) {
                    Text(
                        "This is a repeating or all-day event: only the title and place can be changed here (changes apply to every repeat).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    if (initial == null) SwitchRow("All day", checked = allDay, onChange = { allDay = it })
                    AssistChip(
                        onClick = { pickDateTime(ctx, begin) { b -> val len = end - begin; begin = b; end = b + len.coerceAtLeast(1_800_000L) } },
                        label = { Text("Starts: " + if (allDay) TimeUtil.dateOnly(begin) else TimeUtil.formatDue(begin)) },
                        leadingIcon = { Icon(Icons.Filled.Event, null, Modifier.size(18.dp)) },
                    )
                    AssistChip(
                        onClick = { pickDateTime(ctx, end) { end = it } },
                        label = { Text("Ends: " + if (allDay) TimeUtil.dateOnly(end) else TimeUtil.formatDue(end)) },
                        leadingIcon = { Icon(Icons.Filled.EventAvailable, null, Modifier.size(18.dp)) },
                    )
                }
                if (initial == null) {
                    Text("Repeat", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Never", "Daily", "Weekly", "Monthly").forEachIndexed { i, l ->
                            FilterChip(selected = repeat == i, onClick = { repeat = i }, label = { Text(l) })
                        }
                    }
                    Text("Reminder", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf<Pair<String, Int?>>("None" to null, "At start" to 0, "10 min" to 10, "15 min" to 15, "30 min" to 30, "1 hour" to 60, "1 day" to 1440)
                            .forEach { (l, v) -> FilterChip(selected = reminder == v, onClick = { reminder = v }, label = { Text(l) }) }
                    }
                    if (calendars.size > 1) {
                        Text("Calendar", style = MaterialTheme.typography.labelMedium)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            calendars.forEach { c ->
                                FilterChip(selected = calId == c.id, onClick = { calId = c.id }, label = { Text(c.name) })
                            }
                        }
                    }
                    if (calendars.isEmpty()) {
                        Text("No calendar on this phone accepts new events.", color = Rose, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (initial != null) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, null, tint = Rose)
                        Spacer(Modifier.width(6.dp))
                        Text("Delete event", color = Rose)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && (initial != null || calId != null), onClick = {
                val ok = if (initial == null) {
                    val rrule = when (repeat) { 1 -> "FREQ=DAILY"; 2 -> "FREQ=WEEKLY"; 3 -> "FREQ=MONTHLY"; else -> null }
                    CalendarRepo.insert(ctx, calId ?: 0L, title.trim(), location.trim(), begin, end, allDay, rrule, reminder)
                } else {
                    CalendarRepo.update(ctx, initial, title.trim(), location.trim(), begin, end)
                }
                toast(ctx, if (ok) "Saved to calendar" else "Calendar refused the change")
                onDone()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (confirmDelete && initial != null) {
        ConfirmDialog(
            "Delete event?",
            if (initial.recurring) "All repeats of \"${initial.title}\" will be deleted." else "\"${initial.title}\" will be deleted.",
            onDismiss = { confirmDelete = false },
        ) {
            val ok = CalendarRepo.delete(ctx, initial.eventId)
            toast(ctx, if (ok) "Event deleted" else "Calendar refused the change")
            onDone()
        }
    }
}
