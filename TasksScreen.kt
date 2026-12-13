@file:OptIn(ExperimentalMaterial3Api::class)

package com.commandcentre.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.commandcentre.app.data.Store
import com.commandcentre.app.data.Repeat
import com.commandcentre.app.data.TaskItem
import com.commandcentre.app.ui.theme.*
import com.commandcentre.app.util.TimeUtil

enum class TaskFilter(val label: String) {
    OPEN("Open"), TODAY("Today"), UPCOMING("Upcoming"), OVERDUE("Overdue"), DONE("Done"), ALL("All")
}

val TaskOrder: Comparator<TaskItem> = compareBy<TaskItem>(
    { it.done },
    { it.due ?: Long.MAX_VALUE },
    { -it.priority },
    { it.createdAt },
)

@Composable
fun TasksScreen(onEditTask: (TaskItem) -> Unit, onNewTask: () -> Unit) {
    val tasks by Store.tasks.collectAsState()
    var filter by rememberSaveable { mutableStateOf(TaskFilter.OPEN) }
    var quick by rememberSaveable { mutableStateOf("") }
    val speak = rememberSpeechInput { quick = it }

    val now = System.currentTimeMillis()
    val endToday = TimeUtil.endOfDay()
    val shown = tasks.filter { t ->
        when (filter) {
            TaskFilter.OPEN -> !t.done
            TaskFilter.TODAY -> !t.done && t.due != null && t.due <= endToday
            TaskFilter.UPCOMING -> !t.done && t.due != null && t.due > endToday
            TaskFilter.OVERDUE -> !t.done && t.due != null && t.due < now
            TaskFilter.DONE -> t.done
            TaskFilter.ALL -> true
        }
    }.sortedWith(TaskOrder)

    fun addQuick() {
        if (quick.isNotBlank()) {
            Store.addTask(quick.trim())
            quick = ""
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tasks", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (tasks.any { it.done }) TextButton(onClick = { Store.clearCompleted() }) { Text("Clear done") }
            }
            OutlinedTextField(
                value = quick,
                onValueChange = { quick = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Quick add a task…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { addQuick() }),
                trailingIcon = {
                    Row {
                        IconButton(onClick = speak) { Icon(Icons.Filled.Mic, "Dictate") }
                        IconButton(onClick = { addQuick() }, enabled = quick.isNotBlank()) { Icon(Icons.Filled.Add, "Add") }
                    }
                },
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TaskFilter.entries.forEach { f ->
                    FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                }
            }
            if (shown.isEmpty()) {
                EmptyHint(if (filter == TaskFilter.DONE) "No completed tasks yet." else "Nothing here. Enjoy the calm.")
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shown, key = { it.id }) { t ->
                        TaskRow(
                            t,
                            onToggle = { Store.setDone(t.id, !t.done) },
                            onClick = { onEditTask(t) },
                            onDelete = { Store.deleteTask(t.id) },
                        )
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = onNewTask,
            icon = { Icon(Icons.Filled.AddCircle, null) },
            text = { Text("Task with reminder") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

@Composable
fun TaskRow(t: TaskItem, onToggle: () -> Unit, onClick: () -> Unit, onDelete: (() -> Unit)?) {
    val due = t.due
    val overdue = !t.done && due != null && due < System.currentTimeMillis()
    var expanded by remember(t.id) { mutableStateOf(false) }
    val doneSteps = t.subtasks.count { it.done }
    val placeName = t.placeId?.let { pid -> Store.places.value.firstOrNull { it.id == pid }?.name }
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(4.dp).fillMaxHeight().background(priorityColor(t.priority)))
                IconButton(onClick = onToggle) {
                    Icon(
                        if (t.done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                        contentDescription = if (t.done) "Mark as open" else "Mark as done",
                        tint = if (t.done) Mint else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    Text(
                        t.title,
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (t.done) TextDecoration.LineThrough else null,
                        color = if (t.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (due != null) {
                            if (t.remind && !t.done) Icon(Icons.Filled.Alarm, null, Modifier.size(14.dp), tint = if (overdue) Rose else Teal)
                            Text(
                                (if (overdue) "Overdue · " else "") + TimeUtil.formatDue(due),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (overdue) Rose else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (t.repeat != Repeat.NONE) Icon(Icons.Filled.Repeat, "Repeats", Modifier.size(14.dp), tint = Violet)
                        if (placeName != null) {
                            Icon(Icons.Filled.Place, null, Modifier.size(14.dp), tint = Mint)
                            Text(placeName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (t.subtasks.isNotEmpty()) {
                    TextButton(onClick = { expanded = !expanded }) {
                        Text("$doneSteps/${t.subtasks.size}", style = MaterialTheme.typography.labelMedium)
                        Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, Modifier.size(18.dp))
                    }
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (expanded) {
                Column(Modifier.padding(start = 44.dp, end = 12.dp, bottom = 8.dp)) {
                    t.subtasks.forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = s.done, onCheckedChange = { Store.toggleSubtask(t.id, s.id) })
                            Text(
                                s.text,
                                style = MaterialTheme.typography.bodyMedium,
                                textDecoration = if (s.done) TextDecoration.LineThrough else null,
                            )
                        }
                    }
                }
            }
        }
    }
}
