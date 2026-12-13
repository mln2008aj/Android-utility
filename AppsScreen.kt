@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.commandcentre.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.commandcentre.app.data.Store
import com.commandcentre.app.device.AppEntry
import com.commandcentre.app.device.AppsRepo
import com.commandcentre.app.ui.theme.Amber
import kotlinx.coroutines.launch

@Composable
fun AppsScreen() {
    val ctx = LocalContext.current
    val apps by AppsRepo.apps.collectAsState()
    val pinned by Store.pinnedApps.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { AppsRepo.ensureLoaded(ctx) }
    val shown = remember(apps, query) {
        apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Apps", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Tap to open · long-press to pin to Home",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { scope.launch { AppsRepo.ensureLoaded(ctx, force = true) } }) {
                Icon(Icons.Filled.Refresh, "Reload apps")
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search ${apps.size} apps") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        if (apps.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(78.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(shown, key = { it.pkg }) { a ->
                    AppIcon(
                        a,
                        pinned = a.pkg in pinned,
                        onClick = { AppsRepo.launch(ctx, a.pkg) },
                        onLongClick = {
                            val nowPinned = Store.togglePinnedApp(a.pkg)
                            toast(ctx, if (nowPinned) "${a.label} pinned to Home" else "${a.label} unpinned")
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun AppIcon(a: AppEntry, pinned: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    Column(
        Modifier.width(78.dp).clip(RoundedCornerShape(12.dp))
            .combinedClickable(onLongClick = onLongClick, onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Image(bitmap = a.icon, contentDescription = a.label, modifier = Modifier.size(48.dp))
            if (pinned) {
                Icon(Icons.Filled.Star, null, tint = Amber, modifier = Modifier.size(16.dp).align(Alignment.TopEnd))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            a.label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
