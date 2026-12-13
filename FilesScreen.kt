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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.commandcentre.app.device.DeviceControls
import com.commandcentre.app.device.FileEntry
import com.commandcentre.app.device.FileScanner
import com.commandcentre.app.ui.theme.*
import com.commandcentre.app.util.TimeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class FileView(val label: String) {
    RECENT("Recent"), DOWNLOADS("Downloads"), DOCUMENTS("Documents"), LARGE("Large"), DUPLICATES("Duplicates"), APKS("APK files"), SEARCH("Search")
}

@Composable
fun FilesScreen(onBack: () -> Unit, onOpenPdf: (File) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshKey by remember { mutableIntStateOf(0) }
    OnResume { refreshKey++ }
    val legacyPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refreshKey++ }
    val access = remember(refreshKey) { FileScanner.hasAccess(ctx) }

    var files by remember { mutableStateOf<List<FileEntry>?>(null) }
    var dupes by remember { mutableStateOf<List<List<FileEntry>>?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var findingDupes by remember { mutableStateOf(false) }
    var view by rememberSaveable { mutableStateOf(FileView.RECENT) }
    var query by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<List<FileEntry>?>(null) }

    fun rescan() {
        scanning = true
        dupes = null
        scope.launch {
            files = withContext(Dispatchers.IO) { FileScanner.scanAll() }
            scanning = false
        }
    }
    LaunchedEffect(access) { if (access && files == null) rescan() }
    LaunchedEffect(view, files) {
        val all = files
        if (view == FileView.DUPLICATES && dupes == null && all != null && !findingDupes) {
            findingDupes = true
            dupes = withContext(Dispatchers.IO) { FileScanner.duplicates(all) }
            findingDupes = false
        }
    }

    val all = files.orEmpty()
    val downloadsPath = remember { FileScanner.downloadsDir().absolutePath }
    val weekAgo = System.currentTimeMillis() - 7 * TimeUtil.DAY
    val shown: List<FileEntry> = when (view) {
        FileView.RECENT -> all.filter { it.modified >= weekAgo }.sortedByDescending { it.modified }.take(300)
        FileView.DOWNLOADS -> all.filter { it.path.startsWith(downloadsPath) }.sortedByDescending { it.modified }.take(500)
        FileView.DOCUMENTS -> all.filter { it.ext in FileScanner.docExts }.sortedByDescending { it.modified }.take(500)
        FileView.LARGE -> all.filter { it.size >= 50_000_000L }.sortedByDescending { it.size }.take(200)
        FileView.APKS -> all.filter { it.ext == "apk" }.sortedByDescending { it.size }
        FileView.SEARCH -> if (query.length < 2) emptyList() else all.filter { it.name.contains(query, true) }.take(300)
        FileView.DUPLICATES -> emptyList()
    }
    val totalUsed = remember(files) { all.sumOf { it.size } }

    SubScreen("Files & cleaner", onBack, actions = {
        if (access) IconButton(onClick = { rescan() }, enabled = !scanning) { Icon(Icons.Filled.Refresh, "Rescan") }
    }) {
        if (!access) {
            Column(Modifier.padding(16.dp)) {
                InfoCard(
                    "To find recent files, big files and duplicates across your phone, Command Centre needs \"All files access\". " +
                        "Files are only read on the phone; nothing is uploaded.",
                    Amber, "Allow all files access",
                ) {
                    val i = FileScanner.requestIntent(ctx)
                    if (i != null) DeviceControls.open(ctx, i)
                    else legacyPerm.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
                }
            }
            return@SubScreen
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                if (scanning) {
                    Column {
                        Text("Scanning your storage…", style = MaterialTheme.typography.labelMedium)
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                } else {
                    Text(
                        "${all.size} files · ${FileScanner.size(totalUsed)} in shared storage",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FileView.entries.forEach { v -> FilterChip(selected = view == v, onClick = { view = v }, label = { Text(v.label) }) }
                }
            }
            if (view == FileView.SEARCH) {
                item {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("File name contains…") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true,
                    )
                }
            }
            if (view == FileView.APKS && shown.isNotEmpty()) {
                item {
                    InfoCard("Installer files (APK) are usually safe to delete after the app is installed. Total ${FileScanner.size(shown.sumOf { it.size })}.", Mint, "Delete all APKs") {
                        deleting = shown
                    }
                }
            }
            if (view == FileView.DUPLICATES) {
                val groups = dupes
                when {
                    groups == null -> item {
                        Column {
                            Text("Comparing files…", style = MaterialTheme.typography.labelMedium)
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
                        }
                    }
                    groups.isEmpty() -> item { EmptyHint("No duplicate files found.") }
                    else -> {
                        item {
                            val waste = groups.sumOf { g -> g.first().size * (g.size - 1) }
                            Text("${groups.size} sets of duplicates · ${FileScanner.size(waste)} can be freed", style = MaterialTheme.typography.labelMedium, color = Amber)
                        }
                        items(groups.take(150), key = { g -> g.first().path }) { g ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(g.first().name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Text("${g.size} × ${FileScanner.size(g.first().size)}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    g.sortedByDescending { it.modified }.forEach { f ->
                                        Text("• " + f.path.substringAfter("/0/"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    TextButton(onClick = { deleting = g.sortedByDescending { it.modified }.drop(1) }) { Text("Keep newest, delete ${g.size - 1}") }
                                }
                            }
                        }
                    }
                }
            } else {
                if (!scanning && shown.isEmpty()) item { EmptyHint("Nothing here.") }
                items(shown, key = { it.path }) { f ->
                    FileRow(f, onOpen = {
                        if (f.ext == "pdf") onOpenPdf(f.file) else FileScanner.open(ctx, f.file)
                    }, onShare = { FileScanner.share(ctx, f.file) }, onDelete = { deleting = listOf(f) })
                }
            }
        }
    }

    deleting?.let { list ->
        ConfirmDialog(
            "Delete ${list.size} file(s)?",
            "Frees ${FileScanner.size(list.sumOf { it.size })}. This can't be undone.\n" + list.take(5).joinToString("\n") { it.name } +
                if (list.size > 5) "\n…" else "",
            onDismiss = { deleting = null },
        ) {
            val gone = list.filter { File(it.path).delete() }.map { it.path }.toSet()
            files = files?.filterNot { it.path in gone }
            dupes = dupes?.map { g -> g.filterNot { it.path in gone } }?.filter { it.size > 1 }
            toast(ctx, "Deleted ${gone.size} of ${list.size}")
        }
    }
}

private fun iconFor(f: FileEntry): ImageVector = when (f.ext) {
    "pdf" -> Icons.Filled.PictureAsPdf
    in FileScanner.docExts -> Icons.Filled.Description
    in FileScanner.imageExts -> Icons.Filled.Image
    in FileScanner.videoExts -> Icons.Filled.Movie
    in FileScanner.audioExts -> Icons.Filled.MusicNote
    "apk" -> Icons.Filled.Android
    "zip", "rar", "7z" -> Icons.Filled.Archive
    else -> Icons.Filled.InsertDriveFile
}

@Composable
private fun FileRow(f: FileEntry, onOpen: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(iconFor(f), null, tint = Amber)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text(
                    "${FileScanner.size(f.size)} · ${TimeUtil.relative(f.modified)} · ${f.folder}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onShare) { Icon(Icons.Filled.Share, "Share") }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Delete") }
        }
    }
}
