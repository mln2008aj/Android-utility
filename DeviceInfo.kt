package com.commandcentre.app.device

import android.Manifest
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.provider.CalendarContract
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.commandcentre.app.util.TimeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.Locale

data class DeviceSnapshot(
    val battery: Int,
    val charging: Boolean,
    val storageFree: Long,
    val storageTotal: Long,
    val ramFree: Long,
    val ramTotal: Long,
    val network: String,
    val dnd: Boolean,
)

object DeviceInfo {
    fun snapshot(ctx: Context): DeviceSnapshot {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val st = StatFs(Environment.getDataDirectory().path)
        val am = ctx.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return DeviceSnapshot(
            battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
            charging = bm.isCharging,
            storageFree = st.availableBytes,
            storageTotal = st.totalBytes,
            ramFree = mi.availMem,
            ramTotal = mi.totalMem,
            network = network(ctx),
            dnd = DeviceControls.isDndOn(ctx),
        )
    }

    private fun network(ctx: Context): String = try {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Online"
        }
    } catch (e: Exception) {
        "Unknown"
    }

    fun gb(bytes: Long): String = String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)

    val model: String get() = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
    val android: String get() = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
}

// ---------------- Calendar ----------------

data class CalEvent(val title: String, val begin: Long, val end: Long, val allDay: Boolean, val location: String?)

object CalendarHelper {
    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun upcoming(ctx: Context, days: Int, limit: Int): List<CalEvent> {
        if (!hasPermission(ctx)) return emptyList()
        val now = System.currentTimeMillis()
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, now)
        ContentUris.appendId(builder, now + days * TimeUtil.DAY)
        val proj = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
        )
        val out = mutableListOf<CalEvent>()
        try {
            ctx.contentResolver.query(builder.build(), proj, null, null, "${CalendarContract.Instances.BEGIN} ASC")
                ?.use { c ->
                    while (c.moveToNext() && out.size < limit) {
                        out += CalEvent(
                            title = c.getString(0) ?: "(No title)",
                            begin = c.getLong(1),
                            end = c.getLong(2),
                            allDay = c.getInt(3) == 1,
                            location = c.getString(4)?.takeIf { it.isNotBlank() },
                        )
                    }
                }
        } catch (e: Exception) {
            // Calendar provider unavailable – show nothing.
        }
        return out
    }
}

// ---------------- Screen time ----------------

data class AppUsage(val pkg: String, val label: String, val minutes: Int)

object UsageHelper {
    fun hasAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Launchable apps used today, most-used first (approximate, as reported by Android). */
    fun today(ctx: Context): List<AppUsage> {
        if (!hasAccess(ctx)) return emptyList()
        val usm = ctx.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val pm = ctx.packageManager
        val now = System.currentTimeMillis()
        return try {
            usm.queryAndAggregateUsageStats(TimeUtil.startOfDay(now), now).values
                .filter { it.totalTimeInForeground >= 60_000L && it.packageName != ctx.packageName }
                .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                .sortedByDescending { it.totalTimeInForeground }
                .map { s -> AppUsage(s.packageName, labelFor(pm, s.packageName), (s.totalTimeInForeground / 60_000L).toInt()) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private val cache = mutableMapOf<String, Pair<Long, Int>>()

    /** Minutes this app was in front today (cached for 30 s; used by the focus guard). */
    fun minutesToday(ctx: Context, pkg: String): Int {
        val now = System.currentTimeMillis()
        cache[pkg]?.let { (at, m) -> if (now - at < 30_000L) return m }
        val usm = ctx.getSystemService(UsageStatsManager::class.java) ?: return 0
        val m = try {
            ((usm.queryAndAggregateUsageStats(TimeUtil.startOfDay(now), now)[pkg]?.totalTimeInForeground ?: 0L) / 60_000L).toInt()
        } catch (e: Exception) {
            0
        }
        cache[pkg] = now to m
        return m
    }

    @Suppress("DEPRECATION")
    private fun labelFor(pm: PackageManager, pkg: String): String = try {
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }
}

// ---------------- Installed apps ----------------

data class AppEntry(val pkg: String, val label: String, val icon: ImageBitmap)

object AppsRepo {
    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()
    private var loading = false

    suspend fun ensureLoaded(ctx: Context, force: Boolean = false) {
        if (loading || (_apps.value.isNotEmpty() && !force)) return
        loading = true
        try {
            _apps.value = withContext(Dispatchers.IO) { load(ctx.applicationContext) }
        } finally {
            loading = false
        }
    }

    @Suppress("DEPRECATION")
    private fun load(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .mapNotNull { ri ->
                try {
                    AppEntry(
                        pkg = ri.activityInfo.packageName,
                        label = ri.loadLabel(pm).toString(),
                        icon = ri.loadIcon(pm).toBitmap(96, 96).asImageBitmap(),
                    )
                } catch (e: Exception) {
                    null
                }
            }
            .filter { it.pkg != ctx.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    fun launch(ctx: Context, pkg: String) {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) DeviceControls.appDetails(ctx, pkg) else DeviceControls.open(ctx, i)
    }
}
