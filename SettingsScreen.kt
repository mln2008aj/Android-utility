@file:OptIn(ExperimentalMaterial3Api::class)

package com.commandcentre.app.ui

import android.Manifest
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.commandcentre.app.R
import com.commandcentre.app.data.Prefs
import com.commandcentre.app.data.Store
import com.commandcentre.app.device.*
import com.commandcentre.app.system.Alarms
import com.commandcentre.app.system.Briefing
import com.commandcentre.app.system.FocusGuardService
import com.commandcentre.app.system.GeoFences
import com.commandcentre.app.system.NotifHub
import com.commandcentre.app.system.Speaker
import com.commandcentre.app.tile.QuickCaptureTile
import com.commandcentre.app.ui.theme.*
import com.commandcentre.app.util.TimeUtil
import com.commandcentre.app.widget.CommandWidget

private data class SettingsSnap(
    val name: String,
    val lock: Boolean,
    val briefing: Boolean,
    val bh: Int,
    val bm: Int,
    val speak: Boolean,
    val missed: Boolean,
)

@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenTool: (String) -> Unit) {
    val ctx = LocalContext.current
    val prefsVersion by Prefs.changes.collectAsState()
    var refreshKey by remember { mutableIntStateOf(0) }
    OnResume { refreshKey++ }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refreshKey++ }
    var editName by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf<String?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(Store.exportJson().toByteArray()) }
                toast(ctx, "Backup saved")
            } catch (e: Exception) {
                toast(ctx, "Backup failed")
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                confirmRestore = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            } catch (e: Exception) {
                toast(ctx, "Couldn't read that file")
            }
        }
    }

    // Read values each time settings or permissions change.
    val s = remember(prefsVersion, refreshKey) {
        SettingsSnap(
            name = Prefs.userName, lock = Prefs.appLock, briefing = Prefs.briefingOn,
            bh = Prefs.briefingHour, bm = Prefs.briefingMinute, speak = Prefs.briefingSpeak, missed = Prefs.missedCallTasks,
        )
    }

    fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    SubScreen("Settings", onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                ToolCard(Icons.Filled.Person, "You", Teal) {
                    ListItem(
                        headlineContent = { Text(s.name.ifBlank { "Add your name" }) },
                        supportingContent = { Text("Used in your greeting and daily briefing") },
                        trailingContent = { TextButton(onClick = { editName = true }) { Text("Edit") } },
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    )
                }
            }
            item {
                ToolCard(Icons.Filled.Lock, "Privacy", Violet) {
                    SwitchRow(
                        "App lock",
                        "Fingerprint, face or PIN when you open the app; hides content in Recents",
                        checked = s.lock,
                        onChange = { on ->
                            if (on) {
                                val can = BiometricManager.from(ctx).canAuthenticate(
                                    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                                )
                                if (can == BiometricManager.BIOMETRIC_SUCCESS) Prefs.appLock = true
                                else toast(ctx, "Set a screen lock on your phone first")
                            } else {
                                Prefs.appLock = false
                            }
                        },
                    )
                }
            }
            item {
                ToolCard(Icons.Filled.WbSunny, "Daily briefing", Amber) {
                    SwitchRow("Send me a briefing every day", "Tasks due, today's events and habits", checked = s.briefing, onChange = {
                        Prefs.briefingOn = it
                        Alarms.scheduleBriefing(ctx)
                    })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(
                            onClick = {
                                pickTime(ctx, s.bh, s.bm) { h, m ->
                                    Prefs.briefingHour = h
                                    Prefs.briefingMinute = m
                                    Alarms.scheduleBriefing(ctx)
                                }
                            },
                            label = { Text("At " + TimeUtil.hm(s.bh, s.bm)) },
                            leadingIcon = { Icon(Icons.Filled.Schedule, null, Modifier.size(18.dp)) },
                        )
                        AssistChip(onClick = { Briefing.deliver(ctx, s.speak) }, label = { Text("Send now") })
                    }
                    SwitchRow("Read it aloud", checked = s.speak, onChange = { Prefs.briefingSpeak = it })
                    TextButton(onClick = { Speaker.stop() }) { Text("Stop speaking") }
                }
            }
            item {
                ToolCard(Icons.Filled.PhoneMissed, "Calls", Rose) {
                    SwitchRow("Missed call → call-back task", "Needs notification access", checked = s.missed, onChange = { Prefs.missedCallTasks = it })
                }
            }
            item {
                ToolCard(Icons.Filled.Backup, "Backup & restore", Sky) {
                    Text(
                        "Save everything (tasks, notes, habits, places, rules, settings) to one file. Choose Google Drive in the save screen to keep it in the cloud.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { exporter.launch("CommandCentre-backup-${TimeUtil.dateFile()}.json") }) { Text("Back up") }
                        OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("Restore") }
                    }
                }
            }
            item {
                val notifOk = Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS)
                ToolCard(Icons.Filled.Security, "Permissions", Amber, "Everything stays on this phone") {
                    PermRow("Notifications", "Reminders, briefing, focus alerts", notifOk) {
                        if (Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS) else DeviceControls.appNotificationSettings(ctx)
                    }
                    PermRow("Exact alarms", "Reminders fire on the minute", Alarms.canExact(ctx)) { DeviceControls.exactAlarms(ctx) }
                    PermRow("Battery: unrestricted", "Keeps automations and reminders reliable", PowerHelper.ignoringBatteryOptimizations(ctx)) { PowerHelper.requestIgnore(ctx) }
                    PermRow("Notification access", "Notification centre, missed-call tasks", NotifHub.isEnabled(ctx)) { DeviceControls.notificationAccess(ctx) }
                    PermRow("Calendar", "See and edit events", CalendarHelper.hasPermission(ctx) && CalendarRepo.canWrite(ctx)) { onOpenTool(Tool.CALENDAR) }
                    PermRow("Contacts", "Favourites, quick messages", ContactsHelper.hasPermission(ctx)) { perm.launch(Manifest.permission.READ_CONTACTS) }
                    PermRow("Location (all the time)", "Arrive/leave reminders and rules", GeoFences.hasFine(ctx) && GeoFences.hasBackground(ctx)) { onOpenTool(Tool.PLACES) }
                    PermRow("Do Not Disturb access", "Focus silence, Silent ringer, Night profile", DeviceControls.hasDndAccess(ctx)) { DeviceControls.openDndAccess(ctx) }
                    PermRow("Modify system settings", "Brightness, timeout, rotation", DisplayControl.canWrite(ctx)) { DisplayControl.requestWrite(ctx) }
                    PermRow("Usage access", "Screen time and app limits", UsageHelper.hasAccess(ctx)) { DeviceControls.usageAccess(ctx) }
                    PermRow("Focus guard (Accessibility)", "Block apps in focus, enforce limits", FocusGuardService.isEnabled(ctx)) { DeviceControls.accessibility(ctx) }
                    PermRow("All files access", "Files & cleaner", FileScanner.hasAccess(ctx)) { onOpenTool(Tool.FILES) }
                    PermRow("Microphone", "Voice in screen recordings", granted(Manifest.permission.RECORD_AUDIO)) { perm.launch(Manifest.permission.RECORD_AUDIO) }
                }
            }
            item {
                ToolCard(Icons.Filled.Widgets, "Put it everywhere", Teal) {
                    Text(
                        "Long-press the app icon for shortcuts. Share text from any app to save it as a note.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { pinWidget(ctx) }, modifier = Modifier.weight(1f)) { Text("Add widget") }
                        OutlinedButton(onClick = { addTile(ctx) }, modifier = Modifier.weight(1f)) { Text("Add QS tile") }
                    }
                }
            }
            item {
                Text(
                    "Command Centre 2.0 · works offline · no account · no internet permission",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (editName) {
        TextPromptDialog("Your name", "Name", s.name, onDismiss = { editName = false }) {
            Prefs.userName = it
            editName = false
        }
    }
    confirmRestore?.let { text ->
        ConfirmDialog(
            "Restore backup?",
            "This replaces all current tasks, notes, habits, places, rules and settings with the backup.",
            confirm = "Restore",
            onDismiss = { confirmRestore = null },
        ) {
            toast(ctx, if (Store.importJson(text)) "Backup restored" else "That isn't a Command Centre backup")
        }
    }
}

private fun pinWidget(ctx: Context) {
    val awm = AppWidgetManager.getInstance(ctx)
    if (awm.isRequestPinAppWidgetSupported) {
        awm.requestPinAppWidget(ComponentName(ctx, CommandWidget::class.java), null, null)
    } else {
        toast(ctx, "Long-press your home screen → Widgets → Command Centre")
    }
}

private fun addTile(ctx: Context) {
    if (Build.VERSION.SDK_INT >= 33) {
        try {
            val sbm = ctx.getSystemService(StatusBarManager::class.java)
            sbm.requestAddTileService(
                ComponentName(ctx, QuickCaptureTile::class.java),
                "Quick task",
                android.graphics.drawable.Icon.createWithResource(ctx, R.drawable.ic_sc_task),
                ctx.mainExecutor,
            ) { }
        } catch (e: Exception) {
            toast(ctx, "Pull down Quick Settings → edit (pencil) → drag in \"Quick task\"")
        }
    } else {
        toast(ctx, "Pull down Quick Settings → edit (pencil) → drag in \"Quick task\"")
    }
}
