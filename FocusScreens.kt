@file:OptIn(ExperimentalMaterial3Api::class)

package com.commandcentre.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.commandcentre.app.data.Habit
import com.commandcentre.app.data.Prefs
import com.commandcentre.app.data.Store
import com.commandcentre.app.device.*
import com.commandcentre.app.system.FocusGuardService
import com.commandcentre.app.system.FocusTimer
import com.commandcentre.app.ui.theme.*
import com.commandcentre.app.util.TimeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ======================= Focus =======================

@Composable
fun FocusScreen(onBack: () -> Unit, onOpenTool: (String) -> Unit) {
    val ctx = LocalContext.current
    val focus by FocusTimer.state.collectAsState()
    val focusLog by Store.focusLog.collectAsState()
    val prefsVersion by Prefs.changes.collectAsState()
    var refreshKey by remember { mutableIntStateOf(0) }
    OnResume { refreshKey++ }
    val guardOn = remember(refreshKey) { FocusGuardService.isEnabled(ctx) }
    val blocked = remember(prefsVersion) { Prefs.blockDuringFocus }

    SubScreen("Focus", onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { FocusCard(focus, focusLog[TimeUtil.todayKey()] ?: 0) }
            item {
                ToolCard(Icons.Filled.Block, "Block distracting apps", Rose, "${blocked.size} app(s)") {
                    Text(
                        "Chosen apps are closed instantly while a focus session runs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!guardOn) {
                        Spacer(Modifier.height(8.dp))
                        InfoCard(
                            "Turn on \"Command Centre focus guard\" in Accessibility settings. It only sees which app is open.",
                            Amber, "Open Accessibility settings",
                        ) { DeviceControls.accessibility(ctx) }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { onOpenTool(Tool.USAGE) }) { Text("Choose apps & daily limits") }
                }
            }
            item {
                val last7 = (6 downTo 0).map { d ->
                    val key = TimeUtil.dayKey(System.currentTimeMillis() - d * TimeUtil.DAY)
                    key to (focusLog[key] ?: 0)
                }
                val max = last7.maxOf { it.second }.coerceAtLeast(1)
                ToolCard(Icons.Filled.BarChart, "Last 7 days", Teal, TimeUtil.duration(last7.sumOf { it.second })) {
                    Row(Modifier.fillMaxWidth().height(110.dp), verticalAlignment = Alignment.Bottom) {
                        last7.forEach { (key, m) ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (m > 0) "$m" else "", style = MaterialTheme.typography.labelSmall)
                                Box(
                                    Modifier.width(18.dp).height((70f * m / max).dp.coerceAtLeast(2.dp))
                                        .clip(MaterialTheme.shapes.small).background(Teal)
                                )
                                Text(key.takeLast(2), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FocusCard(focus: FocusTimer.State, todayMin: Int) {
    val ctx = LocalContext.current
    var minutes by rememberSaveable { mutableIntStateOf(25) }
    var silence by rememberSaveable { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(focus.running, focus.endAt) {
        while (focus.running) {
            now = System.currentTimeMillis()
            if (now >= focus.endAt) {
                FocusTimer.complete(ctx)
                break
            }
            delay(500)
        }
    }

    val total = (if (focus.running) focus.minutes else minutes) * 60_000L
    val remaining = if (focus.running) (focus.endAt - now).coerceAtLeast(0L) else total
    val progress = if (focus.running && total > 0) 1f - remaining.toFloat() / total else 0f

    ToolCard(Icons.Filled.Timer, "Focus timer", Rose, "Today: ${TimeUtil.duration(todayMin)}") {
        Text(
            TimeUtil.mmss(remaining),
            fontSize = 56.sp,
            fontWeight = FontWeight.Light,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), color = Rose)
        if (!focus.running) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 25, 45, 60, 90).forEach { m ->
                    FilterChip(selected = minutes == m, onClick = { minutes = m }, label = { Text("$m min") })
                }
            }
            SwitchRow("Turn on Do Not Disturb while focusing", checked = silence, onChange = {
                silence = it
                if (it && !DeviceControls.hasDndAccess(ctx)) {
                    toast(ctx, "Allow Do Not Disturb access, then come back")
                    DeviceControls.openDndAccess(ctx)
                }
            })
            Button(onClick = { FocusTimer.start(ctx, minutes, silence) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.PlayArrow, null)
                Spacer(Modifier.width(6.dp))
                Text("Start $minutes-minute focus")
            }
        } else {
            Text(
                "Ends at ${TimeUtil.clock(focus.endAt)}" + (if (focus.dndByUs) " · Do Not Disturb is on" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { FocusTimer.stop(ctx) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Stop, null)
                Spacer(Modifier.width(6.dp))
                Text("Stop early and log time")
            }
        }
    }
}

// ======================= Screen time & limits =======================

@Composable
fun UsageScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefsVersion by Prefs.changes.collectAsState()
    var refreshKey by remember { mutableIntStateOf(0) }
    OnResume { refreshKey++ }
    val granted = remember(refreshKey) { UsageHelper.hasAccess(ctx) }
    val guardOn = remember(refreshKey) { FocusGuardService.isEnabled(ctx) }
    val usage by produceState(emptyList<AppUsage>(), granted, refreshKey) {
        value = if (granted) withContext(Dispatchers.IO) { UsageHelper.today(ctx) } else emptyList()
    }
    val limits = remember(prefsVersion) { Prefs.appLimits }
    val blocked = remember(prefsVersion) { Prefs.blockDuringFocus }
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) } // pkg to label
    var picking by remember { mutableStateOf(false) }

    SubScreen("Screen time & limits", onBack, actions = {
        IconButton(onClick = { picking = true }) { Icon(Icons.Filled.Add, "Set a limit for any app") }
    }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!granted) {
                item { InfoCard("Allow usage access to see today's screen time per app.", Violet, "Grant usage access") { DeviceControls.usageAccess(ctx) } }
            }
            if (!guardOn) {
                item {
                    InfoCard(
                        "Limits and focus blocking need \"Command Centre focus guard\" turned on in Accessibility settings.",
                        Amber, "Open Accessibility settings",
                    ) { DeviceControls.accessibility(ctx) }
                }
            }
            if (granted) {
                item {
                    val total = usage.sumOf { it.minutes }
                    Text(
                        "Today: ${TimeUtil.duration(total)} across ${usage.size} apps · tap an app to set a limit",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val max = usage.maxOfOrNull { it.minutes }?.coerceAtLeast(1) ?: 1
                items(usage, key = { it.pkg }) { u ->
                    val limit = limits[u.pkg]
                    Card(onClick = { editing = u.pkg to u.label }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(u.label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (u.pkg in blocked) Icon(Icons.Filled.Block, "Blocked in focus", Modifier.size(16.dp), tint = Rose)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    TimeUtil.duration(u.minutes) + (limit?.let { " / ${TimeUtil.duration(it)}" } ?: ""),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (limit != null && u.minutes >= limit) Rose else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (u.minutes.toFloat() / (limit ?: max)).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                color = if (limit != null && u.minutes >= limit) Rose else Violet,
                            )
                        }
                    }
                }
            }
            val others = (limits.keys + blocked).filter { pkg -> usage.none { it.pkg == pkg } }.distinct()
            if (others.isNotEmpty()) {
                item { SectionHeader("Other apps with rules") }
                items(others, key = { "o$it" }) { pkg ->
                    val label = AppsRepo.apps.value.firstOrNull { it.pkg == pkg }?.label ?: pkg
                    ListItem(
                        headlineContent = { Text(label) },
                        supportingContent = {
                            Text(
                                listOfNotNull(
                                    limits[pkg]?.let { "Limit ${TimeUtil.duration(it)}" },
                                    if (pkg in blocked) "blocked in focus" else null,
                                ).joinToString(" · ")
                            )
                        },
                        modifier = Modifier.clickable { editing = pkg to label },
                    )
                }
            }
        }
    }

    editing?.let { (pkg, label) ->
        LimitDialog(pkg, label, onDismiss = { editing = null })
    }
    if (picking) {
        AppPickerDialog(onDismiss = { picking = false }) { a ->
            picking = false
            editing = a.pkg to a.label
        }
    }
}

@Composable
private fun LimitDialog(pkg: String, label: String, onDismiss: () -> Unit) {
    var limit by remember { mutableStateOf(Prefs.appLimits[pkg]) }
    var block by remember { mutableStateOf(pkg in Prefs.blockDuringFocus) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label) },
        text = {
            Column {
                Text("Daily limit", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = limit == null, onClick = { limit = null }, label = { Text("None") })
                    listOf(15, 30, 45, 60, 90, 120, 180).forEach { m ->
                        FilterChip(selected = limit == m, onClick = { limit = m }, label = { Text(TimeUtil.duration(m)) })
                    }
                }
                SwitchRow("Block during focus sessions", checked = block, onChange = { block = it })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val l = limit
                Prefs.appLimits = if (l == null) Prefs.appLimits - pkg else Prefs.appLimits + (pkg to l)
                Prefs.blockDuringFocus = if (block) Prefs.blockDuringFocus + pkg else Prefs.blockDuringFocus - pkg
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Searchable list of installed apps. */
@Composable
fun AppPickerDialog(onDismiss: () -> Unit, onPick: (AppEntry) -> Unit) {
    val ctx = LocalContext.current
    val apps by AppsRepo.apps.collectAsState()
    var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { AppsRepo.ensureLoaded(ctx) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose an app") },
        text = {
            Column {
                OutlinedTextField(value = q, onValueChange = { q = it }, placeholder = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(apps.filter { q.isBlank() || it.label.contains(q, true) }, key = { it.pkg }) { a ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(a) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(bitmap = a.icon, contentDescription = null, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(a.label)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// ======================= Habits =======================

fun streak(h: Habit): Int {
    var day = System.currentTimeMillis()
    if (TimeUtil.dayKey(day) !in h.checks) day -= TimeUtil.DAY
    var n = 0
    while (TimeUtil.dayKey(day) in h.checks && n < 3650) {
        n++
        day -= TimeUtil.DAY
    }
    return n
}

@Composable
fun HabitsScreen(onBack: () -> Unit) {
    val habits by Store.habits.collectAsState()
    var newName by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Habit?>(null) }
    val now = System.currentTimeMillis()
    val days = (6 downTo 0).map { now - it * TimeUtil.DAY }
    val letters = listOf("M", "T", "W", "T", "F", "S", "S")

    SubScreen("Habits", onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("New habit, e.g. Walk 30 min, Read 10 pages") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(enabled = newName.isNotBlank(), onClick = { Store.addHabit(newName.trim()); newName = "" }) {
                            Icon(Icons.Filled.Add, "Add habit")
                        }
                    },
                )
            }
            if (habits.isEmpty()) item { EmptyHint("Build daily routines. Tick each day you do them and keep your streak going.") }
            items(habits, key = { it.id }) { h ->
                val s = streak(h)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(h.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Icon(Icons.Filled.Whatshot, null, tint = if (s > 0) Amber else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(" $s day${if (s == 1) "" else "s"}", style = MaterialTheme.typography.labelMedium)
                            IconButton(onClick = { deleting = h }) { Icon(Icons.Filled.Delete, "Delete habit", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            days.forEach { d ->
                                val key = TimeUtil.dayKey(d)
                                val done = key in h.checks
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(letters[TimeUtil.weekdayIndex(d)], style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Box(
                                        Modifier.size(34.dp).clip(CircleShape)
                                            .background(if (done) Mint else MaterialTheme.colorScheme.surfaceVariant)
                                            .border(if (key == TimeUtil.todayKey()) 2.dp else 0.dp, Teal, CircleShape)
                                            .clickable { Store.toggleHabit(h.id, key) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (done) Icon(Icons.Filled.Check, null, tint = Ink, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { h ->
        ConfirmDialog("Delete habit?", "\"${h.name}\" and its history will be removed.", onDismiss = { deleting = null }) {
            Store.deleteHabit(h.id)
        }
    }
}
