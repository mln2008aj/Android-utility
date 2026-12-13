package com.commandcentre.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.commandcentre.app.system.NotifHub
import com.commandcentre.app.ui.theme.*
import java.io.File

@Composable
fun ToolsHub(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val notifs by NotifHub.items.collectAsState()

    val sections = listOf(
        "Plan & focus" to listOf(
            QA(Icons.Filled.Timer, "Focus", Rose) { onOpen(Tool.FOCUS) },
            QA(Icons.Filled.EmojiEvents, "Habits", Amber) { onOpen(Tool.HABITS) },
            QA(Icons.Filled.CalendarToday, "Calendar", Mint) { onOpen(Tool.CALENDAR) },
            QA(Icons.Filled.Timeline, "Screen time", Violet) { onOpen(Tool.USAGE) },
        ),
        "Communicate" to listOf(
            QA(Icons.Filled.Notifications, if (notifs.isEmpty()) "Notifications" else "Notifs (${notifs.size})", Sky) { onOpen(Tool.NOTIFS) },
            QA(Icons.Filled.Contacts, "Contacts", Teal) { onOpen(Tool.CONTACTS) },
        ),
        "Automate" to listOf(
            QA(Icons.Filled.Autorenew, "Automations", Violet) { onOpen(Tool.AUTOMATIONS) },
            QA(Icons.Filled.Place, "Places", Mint) { onOpen(Tool.PLACES) },
            QA(Icons.Filled.VolumeUp, "Sound & display", Amber) { onOpen(Tool.SOUND) },
        ),
        "Capture" to listOf(
            QA(Icons.Filled.Scanner, "Scanner", Teal) { onOpen(Tool.SCANNER) },
            QA(Icons.Filled.Videocam, "Recorder", Rose) { onOpen(Tool.RECORDER) },
            QA(Icons.Filled.PictureAsPdf, "PDF viewer", Rose) { onOpen(Tool.PDF) },
        ),
        "Phone" to listOf(
            QA(Icons.Filled.Folder, "Files", Amber) { onOpen(Tool.FILES) },
            QA(Icons.Filled.Tune, "Controls", Sky) { onOpen(Tool.CONTROLS) },
            QA(Icons.Filled.Settings, "Settings", Violet) { onOpen(Tool.SETTINGS) },
        ),
    )

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text("Tools", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Everything Android lets an app do, in one place",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        sections.forEach { (title, actions) ->
            item {
                Column {
                    SectionHeader(title)
                    Card(Modifier.fillMaxWidth()) {
                        Box(Modifier.padding(vertical = 6.dp)) { QuickActionGrid(actions) }
                    }
                }
            }
        }
    }
}

@Composable
fun ToolRouter(
    id: String,
    pdfPath: String?,
    onBack: () -> Unit,
    onOpenTool: (String) -> Unit,
    onOpenPdf: (File) -> Unit,
) {
    when (id) {
        Tool.FOCUS -> FocusScreen(onBack, onOpenTool)
        Tool.HABITS -> HabitsScreen(onBack)
        Tool.CALENDAR -> CalendarScreen(onBack)
        Tool.USAGE -> UsageScreen(onBack)
        Tool.NOTIFS -> NotificationsScreen(onBack)
        Tool.CONTACTS -> ContactsScreen(onBack)
        Tool.AUTOMATIONS -> AutomationsScreen(onBack, onOpenTool)
        Tool.PLACES -> PlacesScreen(onBack)
        Tool.SOUND -> SoundDisplayScreen(onBack)
        Tool.SCANNER -> ScannerScreen(onBack, onOpenPdf)
        Tool.RECORDER -> RecorderScreen(onBack)
        Tool.PDF -> PdfScreen(pdfPath, onBack)
        Tool.FILES -> FilesScreen(onBack, onOpenPdf)
        Tool.CONTROLS -> ControlsScreen(onBack)
        Tool.SETTINGS -> SettingsScreen(onBack, onOpenTool)
        else -> LaunchedEffect(Unit) { onBack() }
    }
}
