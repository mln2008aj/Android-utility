@file:OptIn(ExperimentalMaterial3Api::class)

package com.commandcentre.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.commandcentre.app.data.Place
import com.commandcentre.app.data.Rule
import com.commandcentre.app.data.RuleAction
import com.commandcentre.app.data.Store
import com.commandcentre.app.data.Trigger
import com.commandcentre.app.device.AppsRepo
import com.commandcentre.app.device.DisplayControl
import com.commandcentre.app.system.Acts
import com.commandcentre.app.system.GeoFences
import com.commandcentre.app.system.Profiles
import com.commandcentre.app.system.RuleEngine
import com.commandcentre.app.system.Triggers
import com.commandcentre.app.ui.theme.*
import com.commandcentre.app.util.TimeUtil
import java.util.Locale

// ======================= Automations list =======================

/** Ready-made rules to start from. */
private fun starterRules(): List<Pair<String, Rule>> {
    val now = 0L
    return listOf(
        "Morning briefing at 8:00" to Rule(now, "Morning briefing", true, Trigger(Triggers.TIME, 8, 0, 0b1111111), listOf(RuleAction(Acts.BRIEFING, 1))),
        "Night mode at 10:30 pm" to Rule(now, "Night mode", true, Trigger(Triggers.TIME, 22, 30, 0b1111111), listOf(RuleAction(Acts.PROFILE, 0, "night"))),
        "Silent at office (weekday 9:30)" to Rule(now, "Office hours", true, Trigger(Triggers.TIME, 9, 30, 0b0011111), listOf(RuleAction(Acts.PROFILE, 0, "meeting"))),
        "Headphones in → media 60%" to Rule(now, "Headphones volume", true, Trigger(Triggers.HEADPHONES_ON), listOf(RuleAction(Acts.VOLUME_MEDIA, 60))),
        "Low battery 20% → dim & warn" to Rule(now, "Battery saver", true, Trigger(Triggers.BATTERY_LOW, value = 20), listOf(RuleAction(Acts.BRIGHTNESS, 20), RuleAction(Acts.NOTIFY, 0, "Battery below 20% – plug in soon"))),
        "Charging at night → Do Not Disturb" to Rule(now, "Bedside charging", true, Trigger(Triggers.CHARGING_ON), listOf(RuleAction(Acts.DND, 1))),
    )
}

@Composable
fun AutomationsScreen(onBack: () -> Unit, onOpenTool: (String) -> Unit) {
    val ctx = LocalContext.current
    val rules by Store.rules.collectAsState()
    val log by Store.log.collectAsState()
    var editing by remember { mutableStateOf<Rule?>(null) }

    val current = editing
    if (current != null) {
        RuleEditor(current, onClose = { editing = null }, onOpenTool = onOpenTool)
        return
    }

    SubScreen("Automations", onBack, actions = {
        IconButton(onClick = { editing = Rule(0L, "", true, Trigger(Triggers.TIME), emptyList()) }) { Icon(Icons.Filled.Add, "New rule") }
    }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(
                    "Rules run by themselves: when something happens (a time, a place, charger, headphones, Wi-Fi, battery, focus), " +
                        "Command Centre changes your phone for you.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!DisplayControl.canWrite(ctx)) {
                item {
                    InfoCard("Brightness, screen timeout and rotation actions need \"Modify system settings\".", Amber, "Allow") {
                        DisplayControl.requestWrite(ctx)
                    }
                }
            }
            if (rules.isEmpty()) {
                item { SectionHeader("Start from a template") }
                items(starterRules(), key = { it.first }) { (label, r) ->
                    OutlinedCard(onClick = { editing = r }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Autorenew, null, tint = Violet)
                            Spacer(Modifier.width(10.dp))
                            Text(label, modifier = Modifier.weight(1f))
                            Icon(Icons.Filled.ChevronRight, null)
                        }
                    }
                }
            } else {
                item { SectionHeader("Your rules") }
                items(rules, key = { it.id }) { r ->
                    Card(onClick = { editing = r }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.name, fontWeight = FontWeight.SemiBold)
                                Text("When: " + Triggers.describe(r.trigger), style = MaterialTheme.typography.bodySmall, color = Violet)
                                Text(
                                    "Do: " + r.actions.joinToString(", ") { Acts.describe(it) }.ifBlank { "nothing yet" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (r.lastRun > 0) {
                                    Text("Last ran " + TimeUtil.relative(r.lastRun), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Switch(checked = r.enabled, onCheckedChange = { Store.setRuleEnabled(r.id, it) })
                        }
                    }
                }
                item {
                    TextButton(onClick = { editing = starterRules().first().second }) { Text("+ Add from template") }
                }
            }
            item { SectionHeader("Activity log", if (log.isNotEmpty()) "Clear" else null) { Store.clearLog() } }
            if (log.isEmpty()) item { EmptyHint("Nothing has run yet.") }
            items(log.take(40), key = { "${it.time}-${it.text}" }) { e ->
                Row {
                    Text(TimeUtil.relative(e.time), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp))
                    Text(e.text, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

// ======================= Rule editor =======================

@Composable
private fun RuleEditor(initial: Rule, onClose: () -> Unit, onOpenTool: (String) -> Unit) {
    val ctx = LocalContext.current
    val places by Store.places.collectAsState()
    var name by remember { mutableStateOf(initial.name) }
    var trigger by remember { mutableStateOf(initial.trigger) }
    var actions by remember { mutableStateOf(initial.actions) }
    var addingType by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val isNew = initial.id == 0L || Store.rules.value.none { it.id == initial.id }
    val needsPlace = trigger.type == Triggers.PLACE_ENTER || trigger.type == Triggers.PLACE_EXIT
    val valid = actions.isNotEmpty() && (!needsPlace || trigger.placeId != null)

    SubScreen(if (isNew) "New rule" else "Edit rule", onClose, actions = {
        if (!isNew) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete rule") }
        TextButton(enabled = valid, onClick = {
            val r = Rule(
                id = if (isNew) Store.newId() else initial.id,
                name = name.ifBlank { Triggers.describe(trigger) },
                enabled = initial.enabled,
                trigger = trigger,
                actions = actions,
                lastRun = initial.lastRun,
            )
            Store.saveRule(r)
            if (r.trigger.type in Triggers.needsEngine) toast(ctx, "Saved. A small \"Automations active\" notification keeps it running.")
            else toast(ctx, "Rule saved")
            onClose()
        }) { Text("Save") }
    }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Rule name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            item {
                ToolCard(Icons.Filled.OfflineBolt, "When", Violet) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Triggers.all.forEach { (type, label) ->
                            FilterChip(selected = trigger.type == type, onClick = { trigger = trigger.copy(type = type) }, label = { Text(label) })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    when (trigger.type) {
                        Triggers.TIME -> {
                            AssistChip(
                                onClick = { pickTime(ctx, trigger.hour, trigger.minute) { h, m -> trigger = trigger.copy(hour = h, minute = m) } },
                                label = { Text("At " + TimeUtil.hm(trigger.hour, trigger.minute)) },
                                leadingIcon = { Icon(Icons.Filled.Schedule, null, Modifier.size(18.dp)) },
                            )
                            val names = listOf("M", "T", "W", "T", "F", "S", "S")
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                names.forEachIndexed { i, n ->
                                    val on = ((trigger.days shr i) and 1) == 1
                                    FilterChip(selected = on, onClick = { trigger = trigger.copy(days = trigger.days xor (1 shl i)) }, label = { Text(n) })
                                }
                            }
                        }
                        Triggers.PLACE_ENTER, Triggers.PLACE_EXIT -> {
                            if (places.isEmpty()) {
                                InfoCard("Save a place first (Home, Office…).", Mint, "Open Places") { onOpenTool(Tool.PLACES) }
                            } else {
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    places.forEach { p ->
                                        FilterChip(selected = trigger.placeId == p.id, onClick = { trigger = trigger.copy(placeId = p.id) }, label = { Text(p.name) })
                                    }
                                }
                                if (!GeoFences.hasBackground(ctx)) {
                                    Text(
                                        "Needs location \"Allow all the time\" – set it in Tools → Places.",
                                        style = MaterialTheme.typography.labelSmall, color = Amber,
                                    )
                                }
                            }
                        }
                        Triggers.BATTERY_LOW -> {
                            Text("Below ${trigger.value}%", style = MaterialTheme.typography.bodyMedium)
                            Slider(
                                value = trigger.value.toFloat(),
                                onValueChange = { trigger = trigger.copy(value = it.toInt()) },
                                valueRange = 5f..80f,
                            )
                        }
                        else -> {
                            if (trigger.type in Triggers.needsEngine) {
                                Text(
                                    "Android only tells running apps about this, so a quiet \"Automations active\" notification stays while the rule is on.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            item {
                ToolCard(Icons.Filled.PlayCircleFilled, "Do", Teal) {
                    if (actions.isEmpty()) EmptyHint("Add at least one action.")
                    actions.forEachIndexed { i, a ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}. " + Acts.describe(a), modifier = Modifier.weight(1f))
                            IconButton(onClick = { actions = actions.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Filled.Close, "Remove") }
                        }
                    }
                    Box {
                        OutlinedButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.Add, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Add action")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            Acts.all.forEach { (type, label) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = { menuOpen = false; addingType = type })
                            }
                        }
                    }
                }
            }
            if (!isNew) {
                item {
                    OutlinedButton(onClick = {
                        RuleEngine.run(ctx, initial.copy(name = name.ifBlank { initial.name }, actions = actions))
                        toast(ctx, "Ran now – see Activity log")
                    }) { Text("Test run now") }
                }
            }
        }
    }

    addingType?.let { type ->
        ActionDialog(type, onDismiss = { addingType = null }) { a ->
            actions = actions + a
            addingType = null
        }
    }
    if (confirmDelete) {
        ConfirmDialog("Delete rule?", "\"${initial.name}\" will stop running.", onDismiss = { confirmDelete = false }) {
            Store.deleteRule(initial.id)
            onClose()
        }
    }
}

@Composable
private fun ActionDialog(type: String, onDismiss: () -> Unit, onAdd: (RuleAction) -> Unit) {
    var value by remember {
        mutableIntStateOf(
            when (type) {
                Acts.VOLUME_MEDIA, Acts.VOLUME_RING, Acts.BRIGHTNESS -> 50
                Acts.START_FOCUS -> 25
                Acts.DND, Acts.ROTATION -> 1
                else -> 0
            }
        )
    }
    var text by remember { mutableStateOf(if (type == Acts.PROFILE) Profiles.all.first().id else "") }
    var pickApp by remember { mutableStateOf(false) }
    val label = Acts.all.firstOrNull { it.first == type }?.second ?: type

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (type) {
                    Acts.RINGER -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Normal", "Vibrate", "Silent").forEachIndexed { i, l -> FilterChip(selected = value == i, onClick = { value = i }, label = { Text(l) }) }
                    }
                    Acts.DND, Acts.ROTATION -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = value == 1, onClick = { value = 1 }, label = { Text("On") })
                        FilterChip(selected = value == 0, onClick = { value = 0 }, label = { Text("Off") })
                    }
                    Acts.VOLUME_MEDIA, Acts.VOLUME_RING -> SliderRow("Level", value) { value = it }
                    Acts.BRIGHTNESS -> {
                        SwitchRow("Automatic brightness", checked = value < 0, onChange = { value = if (it) -1 else 50 })
                        if (value >= 0) SliderRow("Level", value) { value = it.coerceAtLeast(1) }
                    }
                    Acts.NOTIFY, Acts.SPEAK -> OutlinedTextField(
                        value = text, onValueChange = { text = it }, label = { Text("Message") }, modifier = Modifier.fillMaxWidth(),
                    )
                    Acts.BRIEFING -> SwitchRow("Also read it aloud", checked = value == 1, onChange = { value = if (it) 1 else 0 })
                    Acts.START_FOCUS -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15, 25, 45, 60, 90).forEach { m -> FilterChip(selected = value == m, onClick = { value = m }, label = { Text("$m min") }) }
                    }
                    Acts.OPEN_APP -> {
                        val appLabel = AppsRepo.apps.value.firstOrNull { it.pkg == text }?.label
                        Text("Android doesn't let apps open other apps in the background, so you'll get a one-tap notification.", style = MaterialTheme.typography.labelSmall)
                        OutlinedButton(onClick = { pickApp = true }) { Text(appLabel ?: "Choose app") }
                    }
                    Acts.PROFILE -> Column {
                        Profiles.all.forEach { p ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = text == p.id, onClick = { text = p.id })
                                Column {
                                    Text(p.label)
                                    Text(p.desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val ok = when (type) {
                Acts.NOTIFY, Acts.SPEAK, Acts.OPEN_APP -> text.isNotBlank()
                else -> true
            }
            TextButton(enabled = ok, onClick = { onAdd(RuleAction(type, value, text.trim())) }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (pickApp) {
        AppPickerDialog(onDismiss = { pickApp = false }) { a ->
            text = a.pkg
            pickApp = false
        }
    }
}

// ======================= Places =======================

@Composable
fun PlacesScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val places by Store.places.collectAsState()
    var refreshKey by remember { mutableIntStateOf(0) }
    OnResume { refreshKey++ }
    val fine = remember(refreshKey) { GeoFences.hasFine(ctx) }
    val background = remember(refreshKey) { GeoFences.hasBackground(ctx) }
    val finePerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refreshKey++ }
    val bgPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refreshKey++ }
    var locating by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Place?>(null) }
    var manual by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Place?>(null) }
    val watched = remember(places, refreshKey) { GeoFences.watchedPlaceIds() }

    SubScreen("Places", onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(
                    "Save the places you go often. Use them for \"remind me when I arrive\" tasks and for automation rules.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!fine) {
                item {
                    InfoCard("Allow precise location to save where you are.", Mint, "Allow location") {
                        finePerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                }
            } else if (!background) {
                item {
                    InfoCard(
                        "For arrive/leave reminders while the app is closed, choose \"Allow all the time\" on the next screen.",
                        Amber, "Allow all the time",
                    ) {
                        if (Build.VERSION.SDK_INT >= 29) bgPerm.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = fine && !locating, onClick = {
                        locating = true
                        GeoFences.currentLocation(ctx) { loc ->
                            locating = false
                            if (loc == null) toast(ctx, "Couldn't get your location. Turn on location and try again.")
                            else pending = Place(Store.newId(), "", loc.latitude, loc.longitude, 150)
                        }
                    }) {
                        Icon(Icons.Filled.MyLocation, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (locating) "Locating…" else "Save where I am")
                    }
                    OutlinedButton(onClick = { manual = true }) { Text("Enter coordinates") }
                }
            }
            if (places.isEmpty()) item { EmptyHint("No places yet.") }
            items(places, key = { it.id }) { p ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Place, null, tint = Mint)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                String.format(Locale.US, "%.5f, %.5f · %d m", p.lat, p.lng, p.radius) + if (p.id in watched) " · in use" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { pending = p }) { Icon(Icons.Filled.Edit, "Edit") }
                        IconButton(onClick = { deleting = p }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                }
            }
        }
    }

    pending?.let { p -> PlaceDialog(p, onDismiss = { pending = null }) { Store.savePlace(it); pending = null } }
    if (manual) {
        PlaceDialog(Place(Store.newId(), "", 0.0, 0.0, 150), editCoords = true, onDismiss = { manual = false }) {
            Store.savePlace(it)
            manual = false
        }
    }
    deleting?.let { p ->
        ConfirmDialog("Delete place?", "Rules and reminders using \"${p.name}\" will stop.", onDismiss = { deleting = null }) {
            Store.deletePlace(p.id)
        }
    }
}

@Composable
private fun PlaceDialog(p: Place, editCoords: Boolean = false, onDismiss: () -> Unit, onSave: (Place) -> Unit) {
    var name by remember { mutableStateOf(p.name) }
    var radius by remember { mutableIntStateOf(p.radius) }
    var lat by remember { mutableStateOf(if (editCoords && p.lat == 0.0) "" else p.lat.toString()) }
    var lng by remember { mutableStateOf(if (editCoords && p.lng == 0.0) "" else p.lng.toString()) }
    val latD = lat.toDoubleOrNull()
    val lngD = lng.toDoubleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (p.name.isBlank()) "Save place" else "Edit place") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name (Home, Office, Site…)") }, singleLine = true)
                if (editCoords) {
                    OutlinedTextField(value = lat, onValueChange = { lat = it }, label = { Text("Latitude, e.g. 17.9784") }, singleLine = true)
                    OutlinedTextField(value = lng, onValueChange = { lng = it }, label = { Text("Longitude, e.g. 79.5941") }, singleLine = true)
                    Text("Tip: in Google Maps, long-press a spot to copy its coordinates.", style = MaterialTheme.typography.labelSmall)
                }
                Text("Radius", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(100, 150, 300, 500, 1000).forEach { r -> FilterChip(selected = radius == r, onClick = { radius = r }, label = { Text("$r m") }) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && latD != null && lngD != null, onClick = {
                onSave(p.copy(name = name.trim(), radius = radius, lat = latD ?: p.lat, lng = lngD ?: p.lng))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
