@file:OptIn(ExperimentalMaterial3Api::class)

package com.commandcentre.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.commandcentre.app.data.Note
import com.commandcentre.app.data.Store
import com.commandcentre.app.device.DeviceControls
import com.commandcentre.app.ui.theme.Amber
import com.commandcentre.app.util.TimeUtil
import kotlinx.coroutines.delay

@Composable
fun NotesScreen(
    voiceRequest: Boolean,
    onVoiceHandled: () -> Unit,
    onNewNote: () -> Unit,
    onEditNote: (Note) -> Unit,
) {
    val ctx = LocalContext.current
    val notes by Store.notes.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val speak = rememberSpeechInput { text ->
        Store.saveNote(null, text)
        toast(ctx, "Voice note saved")
    }
    LaunchedEffect(voiceRequest) {
        if (voiceRequest) {
            delay(250) // let the result launcher register first
            speak()
            onVoiceHandled()
        }
    }

    val shown = notes
        .filter { query.isBlank() || it.text.contains(query, ignoreCase = true) }
        .sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updatedAt })

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Notes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            FilledTonalIconButton(onClick = speak) { Icon(Icons.Filled.Mic, "Voice note") }
            Spacer(Modifier.width(8.dp))
            FilledIconButton(onClick = onNewNote) { Icon(Icons.Filled.Add, "New note") }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search notes") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        if (shown.isEmpty()) {
            EmptyHint(
                if (notes.isEmpty()) "No notes yet. Tap + to write, the mic to dictate, or share text here from any app."
                else "No notes match \"$query\"."
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(shown, key = { it.id }) { n ->
                    Card(onClick = { onEditNote(n) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(start = 14.dp, top = 12.dp, end = 4.dp)) {
                            Text(n.text, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    TimeUtil.relative(n.updatedAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { Store.togglePinNote(n.id) }) {
                                    Icon(
                                        Icons.Filled.PushPin, if (n.pinned) "Unpin" else "Pin",
                                        tint = if (n.pinned) Amber else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { DeviceControls.share(ctx, n.text) }) {
                                    Icon(Icons.Filled.Share, "Share", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { Store.deleteNote(n.id) }) {
                                    Icon(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
