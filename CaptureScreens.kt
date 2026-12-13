@file:OptIn(ExperimentalMaterial3Api::class)

package com.commandcentre.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.commandcentre.app.data.Prefs
import com.commandcentre.app.data.Store
import com.commandcentre.app.device.ContactsHelper
import com.commandcentre.app.device.DeviceControls
import com.commandcentre.app.device.FileScanner
import com.commandcentre.app.system.RecorderService
import com.commandcentre.app.ui.theme.*
import com.commandcentre.app.util.TimeUtil
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

fun scanDir(ctx: Context): File = File(ctx.filesDir, "scans").apply { mkdirs() }

/** On-device text recognition (ML Kit). */
object Ocr {
    fun run(ctx: Context, uri: Uri, onDone: (String?) -> Unit) {
        try {
            val img = InputImage.fromFilePath(ctx, uri)
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(img)
                .addOnSuccessListener { onDone(it.text) }
                .addOnFailureListener { onDone(null) }
        } catch (e: Exception) {
            onDone(null)
        }
    }
}

// ======================= Scanner =======================

@Composable
fun ScannerScreen(onBack: () -> Unit, onOpenPdf: (File) -> Unit) {
    val ctx = LocalContext.current
    val activity = remember(ctx) { ctx.findActivity() }
    var scansKey by remember { mutableIntStateOf(0) }
    val scans = remember(scansKey) {
        scanDir(ctx).listFiles()?.filter { it.extension.equals("pdf", true) }?.sortedByDescending { it.lastModified() } ?: emptyList()
    }
    var ocrText by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var qr by remember { mutableStateOf<Barcode?>(null) }
    var ocrAfterScan by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<File?>(null) }
    var deleting by remember { mutableStateOf<File?>(null) }

    val onOcr: (String?) -> Unit = { t ->
        busy = false
        if (t.isNullOrBlank()) toast(ctx, "No text found") else ocrText = t
    }

    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val result = GmsDocumentScanningResult.fromActivityResultIntent(res.data) ?: return@rememberLauncherForActivityResult
        if (ocrAfterScan) {
            val img = result.pages?.firstOrNull()?.imageUri
            if (img != null) {
                busy = true
                Ocr.run(ctx, img, onOcr)
            }
        } else {
            val pdfUri = result.pdf?.uri ?: return@rememberLauncherForActivityResult
            val f = File(scanDir(ctx), "Scan_${TimeUtil.dateFile()}.pdf")
            try {
                ctx.contentResolver.openInputStream(pdfUri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
                scansKey++
                toast(ctx, "Saved ${f.name}")
            } catch (e: Exception) {
                toast(ctx, "Couldn't save the scan")
            }
        }
    }

    fun startScan(ocr: Boolean) {
        val act = activity ?: return
        ocrAfterScan = ocr
        val opts = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(if (ocr) 1 else 30)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG, GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(opts).getStartScanIntent(act)
            .addOnSuccessListener { sender -> scanLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
            .addOnFailureListener { toast(ctx, "Scanner unavailable (needs Google Play services): ${it.message}") }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            busy = true
            Ocr.run(ctx, uri, onOcr)
        }
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openPdfUri(ctx, uri)?.let(onOpenPdf)
    }

    SubScreen("Scanner & text", onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                ToolCard(Icons.Filled.Scanner, "Capture", Teal) {
                    QuickActionGrid(
                        listOf(
                            QA(Icons.Filled.Scanner, "Scan to PDF", Teal) { startScan(false) },
                            QA(Icons.Filled.TextFields, "Scan → text", Violet) { startScan(true) },
                            QA(Icons.Filled.Image, "Photo → text", Amber) {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            QA(Icons.Filled.QrCodeScanner, "QR / barcode", Sky) {
                                GmsBarcodeScanning.getClient(ctx).startScan()
                                    .addOnSuccessListener { b -> qr = b }
                                    .addOnFailureListener { toast(ctx, "Scan cancelled") }
                            },
                            QA(Icons.Filled.PictureAsPdf, "Open a PDF", Rose) { pdfPicker.launch(arrayOf("application/pdf")) },
                        )
                    )
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                    Text(
                        "Scans are cropped and cleaned automatically. Text recognition works offline on the phone.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item { SectionHeader("Saved scans (${scans.size})") }
            if (scans.isEmpty()) item { EmptyHint("Scanned PDFs appear here.") }
            items(scans, key = { it.absolutePath }) { f ->
                Card(onClick = { onOpenPdf(f) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.PictureAsPdf, null, tint = Rose)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.nameWithoutExtension, fontWeight = FontWeight.Medium)
                            Text(FileScanner.size(f.length()) + " · " + TimeUtil.relative(f.lastModified()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { renaming = f }) { Icon(Icons.Filled.Edit, "Rename") }
                        IconButton(onClick = { FileScanner.share(ctx, f) }) { Icon(Icons.Filled.Share, "Share") }
                        IconButton(onClick = { deleting = f }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                }
            }
        }
    }

    ocrText?.let { t ->
        AlertDialog(
            onDismissRequest = { ocrText = null },
            title = { Text("Text found") },
            text = {
                SelectionContainer {
                    Text(t, modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { copyText(ctx, t) }) { Text("Copy") }
                    TextButton(onClick = { DeviceControls.share(ctx, t) }) { Text("Share") }
                    TextButton(onClick = { Store.saveNote(null, t); toast(ctx, "Saved to Notes"); ocrText = null }) { Text("Save note") }
                }
            },
            dismissButton = { TextButton(onClick = { ocrText = null }) { Text("Close") } },
        )
    }
    qr?.let { b -> QrResultDialog(b) { qr = null } }
    renaming?.let { f ->
        TextPromptDialog("Rename scan", "Name", f.nameWithoutExtension, onDismiss = { renaming = null }) { name ->
            val safe = name.replace(Regex("[^A-Za-z0-9 _.-]"), "").trim().ifBlank { f.nameWithoutExtension }
            if (!f.renameTo(File(f.parentFile, "$safe.pdf"))) toast(ctx, "Couldn't rename")
            renaming = null
            scansKey++
        }
    }
    deleting?.let { f ->
        ConfirmDialog("Delete scan?", f.name, onDismiss = { deleting = null }) {
            f.delete()
            scansKey++
        }
    }
}

/** Copies a picked PDF into the cache so the in-app viewer can render it. */
fun openPdfUri(ctx: Context, uri: Uri): File? = try {
    val f = File(ctx.cacheDir, "opened.pdf")
    ctx.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
    f
} catch (e: Exception) {
    toast(ctx, "Couldn't open that file")
    null
}

@Composable
private fun QrResultDialog(b: Barcode, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val raw = b.rawValue ?: b.displayValue ?: ""
    val kind = when (b.valueType) {
        Barcode.TYPE_URL -> "Link"
        Barcode.TYPE_WIFI -> "Wi-Fi network"
        Barcode.TYPE_PHONE -> "Phone number"
        Barcode.TYPE_EMAIL -> "Email"
        Barcode.TYPE_CONTACT_INFO -> "Contact"
        Barcode.TYPE_GEO -> "Location"
        Barcode.TYPE_PRODUCT, Barcode.TYPE_ISBN -> "Product code"
        else -> "Text"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(kind) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val wifi = b.wifi
                if (b.valueType == Barcode.TYPE_WIFI && wifi != null) {
                    Text("Network: ${wifi.ssid ?: ""}")
                    Text("Password: ${wifi.password ?: "(none)"}")
                } else {
                    SelectionContainer { Text(raw, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        },
        confirmButton = {
            Row {
                when (b.valueType) {
                    Barcode.TYPE_URL -> TextButton(onClick = {
                        DeviceControls.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(b.url?.url ?: raw)))
                    }) { Text("Open") }
                    Barcode.TYPE_PHONE -> TextButton(onClick = { ContactsHelper.call(ctx, b.phone?.number ?: raw) }) { Text("Call") }
                    Barcode.TYPE_WIFI -> TextButton(onClick = {
                        copyText(ctx, b.wifi?.password ?: "")
                        DeviceControls.wifi(ctx)
                    }) { Text("Copy password") }
                    Barcode.TYPE_GEO -> TextButton(onClick = {
                        val g = b.geoPoint
                        if (g != null) DeviceControls.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:${g.lat},${g.lng}")))
                    }) { Text("Map") }
                    else -> {}
                }
                TextButton(onClick = { copyText(ctx, raw) }) { Text("Copy") }
                TextButton(onClick = { Store.saveNote(null, "$kind: $raw"); toast(ctx, "Saved to Notes"); onDismiss() }) { Text("Save") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// ======================= PDF viewer =======================

@Composable
fun PdfScreen(pdfPath: String?, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var path by remember(pdfPath) { mutableStateOf(pdfPath) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openPdfUri(ctx, uri)?.let { path = it.absolutePath }
    }
    val file = path?.let { File(it) }?.takeIf { it.exists() }

    SubScreen(file?.name ?: "PDF viewer", onBack, actions = {
        IconButton(onClick = { picker.launch(arrayOf("application/pdf")) }) { Icon(Icons.Filled.FolderOpen, "Open another PDF") }
        if (file != null) {
            IconButton(onClick = { FileScanner.share(ctx, file) }) { Icon(Icons.Filled.Share, "Share") }
        }
    }) {
        if (file == null) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.PictureAsPdf, null, tint = Rose, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(12.dp))
                Text("Open any PDF on your phone, or a scan from the Scanner.")
                Spacer(Modifier.height(12.dp))
                Button(onClick = { picker.launch(arrayOf("application/pdf")) }) { Text("Choose a PDF") }
            }
        } else {
            PdfViewer(file)
        }
    }
}

@Composable
private fun PdfViewer(file: File) {
    val renderer = remember(file.absolutePath, file.lastModified()) {
        try {
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
        } catch (e: Exception) {
            null
        }
    }
    DisposableEffect(renderer) {
        onDispose { try { renderer?.close() } catch (e: Exception) { } }
    }
    if (renderer == null) {
        Box(Modifier.fillMaxSize().padding(24.dp)) { EmptyHint("Couldn't open this PDF. It may be password-protected or damaged.") }
        return
    }
    val mutex = remember(renderer) { Mutex() }
    var zoom by remember { mutableFloatStateOf(1f) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${renderer.pageCount} page(s)", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { zoom = (zoom - 0.25f).coerceAtLeast(1f) }) { Icon(Icons.Filled.ZoomOut, "Zoom out") }
            Text("${(zoom * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
            IconButton(onClick = { zoom = (zoom + 0.25f).coerceAtMost(3f) }) { Icon(Icons.Filled.ZoomIn, "Zoom in") }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val pageWidth = (maxWidth - 16.dp) * zoom
            val pagePx = with(density) { pageWidth.toPx() }.toInt().coerceIn(200, 2400)
            Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                LazyColumn(
                    Modifier.width(pageWidth + 16.dp).fillMaxHeight(),
                    contentPadding = PaddingValues(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(renderer.pageCount) { i -> PdfPage(renderer, mutex, i, pagePx, pageWidth) }
                }
            }
        }
    }
}

@Composable
private fun PdfPage(renderer: PdfRenderer, mutex: Mutex, index: Int, px: Int, width: androidx.compose.ui.unit.Dp) {
    val bmp by produceState<ImageBitmap?>(null, renderer, index, px) {
        value = withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    val page = renderer.openPage(index)
                    try {
                        val h = (px.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                        val b = Bitmap.createBitmap(px, h, Bitmap.Config.ARGB_8888)
                        b.eraseColor(android.graphics.Color.WHITE)
                        page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        b.asImageBitmap()
                    } finally {
                        page.close()
                    }
                } catch (e: Exception) {
                    null
                }
            }
        }
    }
    val b = bmp
    if (b == null) {
        Box(Modifier.width(width).aspectRatio(0.707f).background(Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        Image(bitmap = b, contentDescription = "Page ${index + 1}", modifier = Modifier.width(width), contentScale = ContentScale.FillWidth)
    }
}

// ======================= Screen recorder =======================

@Composable
fun RecorderScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val recordingSince by RecorderService.recording.collectAsState()
    val prefsVersion by Prefs.changes.collectAsState()
    val mic = remember(prefsVersion) { Prefs.recordMic }
    val last = remember(prefsVersion) { Prefs.lastRecording }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(recordingSince) {
        while (recordingSince > 0) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        if (res.resultCode == Activity.RESULT_OK && data != null) RecorderService.start(ctx, res.resultCode, data)
        else toast(ctx, "Recording cancelled")
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Prefs.recordMic = granted
    }

    SubScreen("Screen recorder", onBack) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ToolCard(Icons.Filled.Videocam, "Record your screen", Rose) {
                if (recordingSince > 0) {
                    Text(
                        TimeUtil.mmss(now - recordingSince),
                        fontSize = 48.sp, fontFamily = FontFamily.Monospace, color = Rose,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    Button(
                        onClick = { RecorderService.stop(ctx) },
                        colors = ButtonDefaults.buttonColors(containerColor = Rose),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Stop, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Stop & save")
                    }
                } else {
                    SwitchRow("Record microphone too", checked = mic, onChange = { on ->
                        if (on && ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            micPerm.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            Prefs.recordMic = on
                        }
                    })
                    Button(onClick = {
                        val mpm = ctx.getSystemService(MediaProjectionManager::class.java)
                        consent.launch(mpm.createScreenCaptureIntent())
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.FiberManualRecord, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Start recording")
                    }
                    Text(
                        "Android asks for permission each time. Stop from here or from the notification. Videos go to Movies/CommandCentre.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (last.isNotBlank() && recordingSince == 0L) {
                ToolCard(Icons.Filled.Movie, "Last recording", Violet) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { openRecording(ctx, last, share = false) }) { Text("Play") }
                        OutlinedButton(onClick = { openRecording(ctx, last, share = true) }) { Text("Share") }
                    }
                }
            }
        }
    }
}

private fun openRecording(ctx: Context, where: String, share: Boolean) {
    val uri = if (where.startsWith("content://")) Uri.parse(where) else {
        val f = File(where)
        if (!f.exists()) { toast(ctx, "Recording not found"); return }
        FileScanner.uriFor(ctx, f)
    }
    val i = if (share) Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
    else Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4")
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    DeviceControls.open(ctx, Intent.createChooser(i, if (share) "Share recording" else "Play with"))
}
