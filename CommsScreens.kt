@file:OptIn(ExperimentalMaterial3Api::class)

package com.commandcentre.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.commandcentre.app.data.Prefs
import com.commandcentre.app.data.Store
import com.commandcentre.app.device.*
import com.commandcentre.app.system.NotifEntry
import com.commandcentre.app.system.NotifHub
import com.commandcentre.app.ui.theme.*
import com.commandcentre.app.util.TimeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ======================= Notification centre =======================

@Composable
fun NotificationsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val items by NotifHub.items.collectAsState()
    val prefsVersion by Prefs.changes.collectAsState()
    var refreshKey by remember { mutableIntStateOf(0) }
    OnResume { refreshKey++ }
    val enabled = remember(refreshKey) { NotifHub.isEnabled(ctx) }
    var appFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val missedTasks = remember(prefsVersion) { Prefs.missedCallTasks }

    val apps = items.groupBy { it.app }.entries.sortedByDescending { it.value.size }
    val shown = items.filter {
        (appFilter == null || it.app == appFilter) &&
            (query.isBlank() || it.title.contains(query, true) || it.text.contains(query, true) || it.app.contains(query, true))
    }

    SubScreen("Notification centre", onBack, actions = {
        if (items.isNotEmpty()) TextButton(onClick = { NotifHub.clear() }) { Text("Clear") }
    }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!enabled) {
                item {
                    InfoCard(
                        "Allow notification access so Command Centre can collect your notifications here, " +
                            "let you turn any of them into a task, and create call-back tasks for missed calls. Nothing leaves your phone.",
                        Sky, "Turn on notification access",
                    ) { DeviceControls.notificationAccess(ctx) }
                }
            }
            item {
                SwitchRow(
                    "Missed call → call-back task",
                    "Adds a high-priority task with a 15-minute reminder",
                    checked = missedTasks,
                    onChange = { Prefs.missedCallTasks = it },
                )
            }
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search notifications") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true,
                )
            }
            if (apps.isNotEmpty()) {
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = appFilter == null, onClick = { appFilter = null }, label = { Text("All ${items.size}") })
                        apps.forEach { (app, list) ->
                            FilterChip(selected = appFilter == app, onClick = { appFilter = if (appFilter == app) null else app }, label = { Text("$app ${list.size}") })
                        }
                    }
                }
            }
            if (enabled && shown.isEmpty()) item { EmptyHint("Nothing here. New notifications will appear as they arrive.") }
            items(shown, key = { it.key + it.time }) { n -> NotifCard(n) }
        }
    }
}

@Composable
private fun NotifCard(n: NotifEntry) {
    val ctx = LocalContext.current
    Card(onClick = { NotifHub.open(ctx, n) }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 14.dp, top = 12.dp, end = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (n.missedCall) Icon(Icons.Filled.PhoneMissed, null, Modifier.size(16.dp), tint = Rose)
                Text(
                    n.app + " · " + TimeUtil.relative(n.time),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = if (n.missedCall) 4.dp else 0.dp),
                )
            }
            if (n.title.isNotBlank()) Text(n.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (n.text.isNotBlank()) Text(n.text, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Row {
                TextButton(onClick = {
                    Store.addTask(title = listOf(n.title, n.text).filter { it.isNotBlank() }.joinToString(": ").take(140))
                    toast(ctx, "Added to Tasks")
                }) { Text("Make task") }
                TextButton(onClick = {
                    Store.saveNote(null, "${n.app}: ${n.title}\n${n.text}".trim())
                    toast(ctx, "Saved to Notes")
                }) { Text("Save note") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { NotifHub.dismiss(n) }) { Icon(Icons.Filled.Close, "Dismiss", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

// ======================= Contacts & quick messages =======================

@Composable
fun ContactsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var refreshKey by remember { mutableIntStateOf(0) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refreshKey++ }
    val canRead = remember(refreshKey) { ContactsHelper.hasPermission(ctx) }
    val canCall = remember(refreshKey) { ContactsHelper.canCallDirect(ctx) }
    var favouritesOnly by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    val contacts by produceState(emptyList<ContactEntry>(), canRead, favouritesOnly, query, refreshKey) {
        value = withContext(Dispatchers.IO) { ContactsHelper.load(ctx, query, favouritesOnly && query.isBlank()) }
    }
    val templates by Store.templates.collectAsState()
    var messaging by remember { mutableStateOf<ContactEntry?>(null) }
    var addingTemplate by remember { mutableStateOf(false) }

    SubScreen("Contacts & messages", onBack, actions = {
        IconButton(onClick = { ContactsHelper.openContacts(ctx) }) { Icon(Icons.Filled.OpenInNew, "Open contacts app") }
    }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!canRead) {
                item {
                    InfoCard("Allow contacts access to call, text and WhatsApp your favourites in one tap.", Teal, "Allow contacts") {
                        perm.launch(Manifest.permission.READ_CONTACTS)
                    }
                }
            } else {
                if (!canCall) {
                    item {
                        InfoCard("Optional: allow phone calls so the Call button dials straight away instead of opening the dialler.", Mint, "Enable one-tap calling") {
                            perm.launch(Manifest.permission.CALL_PHONE)
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Search all contacts") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true,
                    )
                }
                if (query.isBlank()) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = favouritesOnly, onClick = { favouritesOnly = true }, label = { Text("Favourites") })
                            FilterChip(selected = !favouritesOnly, onClick = { favouritesOnly = false }, label = { Text("All") })
                        }
                    }
                }
                if (contacts.isEmpty()) {
                    item {
                        EmptyHint(if (favouritesOnly && query.isBlank()) "No favourites yet. Star contacts in your Contacts app and they'll appear here." else "No matches.")
                    }
                }
                items(contacts, key = { "${it.contactId}-${it.number}" }) { c ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(40.dp).clip(CircleShape).background(Teal.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center,
                            ) { Text(c.name.take(1).uppercase(), color = Teal, fontWeight = FontWeight.Bold) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(c.number, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { ContactsHelper.call(ctx, c.number) }) { Icon(Icons.Filled.Call, "Call", tint = Mint) }
                            IconButton(onClick = { ContactsHelper.sms(ctx, c.number) }) { Icon(Icons.Filled.Sms, "SMS", tint = Sky) }
                            IconButton(onClick = { ContactsHelper.whatsapp(ctx, c.number) }) { Icon(Icons.Filled.Chat, "WhatsApp", tint = Teal) }
                            IconButton(onClick = { messaging = c }) { Icon(Icons.Filled.MoreVert, "More") }
                        }
                    }
                }
            }
            item { SectionHeader("Quick message templates", "Add") { addingTemplate = true } }
            items(templates, key = { "t$it" }) { t ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("“$t”", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { copyText(ctx, t) }) { Icon(Icons.Filled.ContentCopy, "Copy", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    IconButton(onClick = { Store.deleteTemplate(t) }) { Icon(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }

    messaging?.let { c ->
        AlertDialog(
            onDismissRequest = { messaging = null },
            title = { Text(c.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        Store.addTask(title = "Call ${c.name}", priority = 1, due = System.currentTimeMillis() + 3_600_000L, remind = true)
                        toast(ctx, "Reminder set for 1 hour from now")
                        messaging = null
                    }) { Text("Remind me to call in 1 hour") }
                    Text("Send a quick message", style = MaterialTheme.typography.labelMedium)
                    templates.forEach { t ->
                        Column(Modifier.fillMaxWidth().clickable { }.padding(vertical = 4.dp)) {
                            Text(t, style = MaterialTheme.typography.bodyMedium)
                            Row {
                                TextButton(onClick = { ContactsHelper.sms(ctx, c.number, t); messaging = null }) { Text("SMS") }
                                TextButton(onClick = { ContactsHelper.whatsapp(ctx, c.number, t); messaging = null }) { Text("WhatsApp") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { messaging = null }) { Text("Close") } },
        )
    }
    if (addingTemplate) {
        TextPromptDialog("New template", "Message", onDismiss = { addingTemplate = false }) {
            Store.addTemplate(it)
            addingTemplate = false
        }
    }
}
