package com.commandcentre.app.device

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

data class FileEntry(val path: String, val name: String, val size: Long, val modified: Long) {
    val ext: String get() = name.substringAfterLast('.', "").lowercase()
    val file: File get() = File(path)
    val folder: String get() = File(path).parentFile?.name ?: ""
}

object FileScanner {
    val docExts = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "odt", "ods", "rtf")
    val imageExts = setOf("jpg", "jpeg", "png", "webp", "heic", "gif")
    val videoExts = setOf("mp4", "mkv", "3gp", "mov", "avi", "webm")
    val audioExts = setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "amr")

    fun hasAccess(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Android 11+: "All files access" page. Older phones use the normal storage permission. */
    fun requestIntent(ctx: Context): Intent? =
        if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + ctx.packageName))
        else null

    /** Walks shared storage (skips Android/data, Android/obb and hidden folders). */
    fun scanAll(limit: Int = 150_000): List<FileEntry> {
        val root = Environment.getExternalStorageDirectory()
        val skip = setOf(File(root, "Android/data").absolutePath, File(root, "Android/obb").absolutePath)
        val out = ArrayList<FileEntry>()
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        while (stack.isNotEmpty() && out.size < limit) {
            val dir = stack.removeAt(stack.lastIndex)
            val children = dir.listFiles() ?: continue
            for (f in children) {
                if (f.name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (f.absolutePath !in skip) stack.addLast(f)
                } else {
                    out += FileEntry(f.absolutePath, f.name, f.length(), f.lastModified())
                }
            }
        }
        return out
    }

    fun downloadsDir(): File = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

    /** Groups of identical files (same size and same fingerprint), biggest waste first. */
    fun duplicates(files: List<FileEntry>): List<List<FileEntry>> =
        files.asSequence()
            .filter { it.size >= 256 * 1024 }
            .groupBy { it.size }
            .values
            .filter { it.size > 1 }
            .flatMap { sameSize -> sameSize.groupBy { fingerprint(it.file) }.filterKeys { it.isNotEmpty() }.values.filter { it.size > 1 } }
            .sortedByDescending { g -> g.first().size * (g.size - 1) }

    private fun fingerprint(f: File): String = try {
        val md = MessageDigest.getInstance("MD5")
        RandomAccessFile(f, "r").use { raf ->
            val chunk = 64 * 1024
            val buf = ByteArray(chunk)
            val n1 = raf.read(buf, 0, minOf(chunk.toLong(), raf.length()).toInt())
            if (n1 > 0) md.update(buf, 0, n1)
            if (raf.length() > chunk * 2) {
                raf.seek(raf.length() - chunk)
                val n2 = raf.read(buf, 0, chunk)
                if (n2 > 0) md.update(buf, 0, n2)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (e: Exception) {
        ""
    }

    fun mime(ext: String): String = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"

    fun uriFor(ctx: Context, f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)

    fun open(ctx: Context, f: File) {
        val ext = f.name.substringAfterLast('.', "").lowercase()
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uriFor(ctx, f), mime(ext))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        DeviceControls.open(ctx, Intent.createChooser(i, "Open with"))
    }

    fun share(ctx: Context, f: File) {
        val ext = f.name.substringAfterLast('.', "").lowercase()
        val i = Intent(Intent.ACTION_SEND).setType(mime(ext))
            .putExtra(Intent.EXTRA_STREAM, uriFor(ctx, f))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        DeviceControls.open(ctx, Intent.createChooser(i, "Share"))
    }

    fun size(bytes: Long): String = when {
        bytes >= 1_000_000_000L -> String.format("%.2f GB", bytes / 1e9)
        bytes >= 1_000_000L -> String.format("%.1f MB", bytes / 1e6)
        bytes >= 1_000L -> String.format("%.0f KB", bytes / 1e3)
        else -> "$bytes B"
    }
}
