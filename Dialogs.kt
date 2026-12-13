@file:OptIn(ExperimentalMaterial3Api::class)

package com.commandcentre.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.commandcentre.app.data.Note
import com.commandcentre.app.data.PlaceTrigger
import com.commandcentre.app.data.Repeat
import com.commandcentre.app.data.Store
import com.commandcentre.app.data.SubTask
import com.commandcentre.app.data.TaskItem
import com.commandcentre.app.ui.theme.priorityLabel
import com.commandcentre.app.util.TimeUtil

data class TaskDraft(
    val title: String,
    val priority: Int,
    val due: Long?,
    val remind: Boolean,
    val subtasks: List<SubTask>,
    val repeat: Int,
    val placeId: Long?,
    val placeTrigger: Int,
)

@Composable
fun TaskEditorDialog(initial: TaskItem?, onDismiss: () -> Unit, onSave: (TaskDraft) -> Unit) {
    val ctx = LocalContext.current
    val places by Store.places.collectAsState()
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var priority by remember { mutableIntStateOf(initial?.priority ?: 1) }
    var due by remember { mutableStateOf(initial?.due) }
    var remind by remember { mutableStateOf(initial?.remind ?: true) }
    var repeat by remember { mutableIntStateOf(initial?.repeat ?: Repeat.NONE) }
    var subtasks by remember { mutableStateOf(initial?.subtasks ?: emptyList()) }
    var newSub by remember { mutableStateOf("") }
    var placeId by remember { mutableStateOf(initial?.placeId) }
    var placeTrigger by remember { mutableIntStateOf(initial?.placeTrigger ?: PlaceTrigger.NONE) }
    val speak = rememberSpeechInput { spoken -> title = if (title.isBlank()) spoken else "$title $spoken" }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New task" else "Edit task") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("What needs doing?") },
                    trailingIcon = { IconButton(onClick = speak) { Icon(Icons.Filled.Mic, "Dictate") } },
                )

                Text("Priority", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (0..2).forEach { p ->
                        FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(priorityLabel(p)) })
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    AssistChip(
                        onClick = { pickDateTime(ctx, due) { due = it } },
                        label = { Text(due?.let { TimeUtil.formatDue(it) } ?: "Set due date & time") },
                        leadingIcon = { Icon(Icons.Filled.Event, null, Modifier.size(18.dp)) },
                    )
                    if (due != null) {
                        IconButton(onClick = { due = null; repeat = Repeat.NONE }) { Icon(Icons.Filled.Close, "Clear due date") }
                    }
                }
                if (due != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = remind, onCheckedChange = { remind = it })
                        Spacer(Modifier.width(10.dp))
                        Text("Remind me when it's due", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Repeat", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Repeat.labels.forEachIndexed { i, l ->
                            FilterChip(selected = repeat == i, onClick = { repeat = i }, label = { Text(l) })
                        }
                    }
                }

                Text("Checklist", style = MaterialTheme.typography.labelMedium)
                subtasks.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = s.done,
                            onCheckedChange = { c -> subtasks = subtasks.map { if (it.id == s.id) it.copy(done = c) else it } },
                        )
                        Text(s.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { subtasks = subtasks.filterNot { it.id == s.id } }) {
                            Icon(Icons.Filled.Close, "Remove step", Modifier.size(18.dp))
                        }
                    }
                }
                OutlinedTextField(
                    value = newSub,
                    onValueChange = { newSub = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Add a step") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(enabled = newSub.isNotBlank(), onClick = {
                            subtasks = subtasks + SubTask(Store.newId(), newSub.trim())
                            newSub = ""
                        }) { Icon(Icons.Filled.Add, "Add step") }
                    },
                )

                Text("Remind at a place", style = MaterialTheme.typography.labelMedium)
                if (places.isEmpty()) {
                    Text(
                        "Save places (Home, Office…) in Tools → Places to get reminders when you arrive or leave.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = placeTrigger == PlaceTrigger.NONE,
                            onClick = { placeTrigger = PlaceTrigger.NONE; placeId = null },
                            label = { Text("Off") },
                        )
                        FilterChip(
                            selected = placeTrigger == PlaceTrigger.ARRIVE,
                            onClick = { placeTrigger = PlaceTrigger.ARRIVE; if (placeId == null) placeId = places.first().id },
                            label = { Text("When I arrive") },
                        )
                        FilterChip(
                            selected = placeTrigger == PlaceTrigger.LEAVE,
                            onClick = { placeTrigger = PlaceTrigger.LEAVE; if (placeId == null) placeId = places.first().id },
                            label = { Text("When I leave") },
                        )
                    }
                    if (placeTrigger != PlaceTrigger.NONE) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            places.forEach { p ->
                                FilterChip(selected = placeId == p.id, onClick = { placeId = p.id }, label = { Text(p.name) })
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                val extra = newSub.trim()
                val finalSubs = if (extra.isNotEmpty()) subtasks + SubTask(Store.newId(), extra) else subtasks
                onSave(
                    TaskDraft(
                        title = title.trim(),
                        priority = priority,
                        due = due,
                        remind = remind && due != null,
                        subtasks = finalSubs,
                        repeat = if (due != null) repeat else Repeat.NONE,
                        placeId = if (placeTrigger != PlaceTrigger.NONE) placeId else null,
                        placeTrigger = if (placeId != null) placeTrigger else PlaceTrigger.NONE,
                    )
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun NoteEditorDialog(initial: Note?, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial?.text ?: "") }
    val speak = rememberSpeechInput { spoken -> text = if (text.isBlank()) spoken else text.trimEnd() + " " + spoken }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New note" else "Edit note") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp),
                placeholder = { Text("Write or dictate…") },
                trailingIcon = { IconButton(onClick = speak) { Icon(Icons.Filled.Mic, "Dictate") } },
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onSave(text.trim()) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Simple single-field prompt. */
@Composable
fun TextPromptDialog(
    title: String,
    label: String,
    initial: String = "",
    confirm: String = "Save",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text(label) }, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text.trim()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
