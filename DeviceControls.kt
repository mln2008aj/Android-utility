package com.commandcentre.app.device

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One-tap access to phone controls and system panels. */
object DeviceControls {
    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    fun open(ctx: Context, intent: Intent): Boolean = try {
        if (ctx !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        true
    } catch (e: Exception) {
        Toast.makeText(ctx, "Not available on this phone", Toast.LENGTH_SHORT).show()
        false
    }

    private fun openAction(ctx: Context, action: String) = open(ctx, Intent(action))

    // ---- Do Not Disturb ----
    fun hasDndAccess(ctx: Context): Boolean = nm(ctx).isNotificationPolicyAccessGranted

    fun isDndOn(ctx: Context): Boolean {
        val f = nm(ctx).currentInterruptionFilter
        return f != NotificationManager.INTERRUPTION_FILTER_ALL &&
            f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    fun setDnd(ctx: Context, on: Boolean): Boolean = try {
        if (!hasDndAccess(ctx)) false else {
            nm(ctx).setInterruptionFilter(
                if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL
            )
            true
        }
    } catch (e: Exception) {
        false
    }

    fun openDndAccess(ctx: Context) = openAction(ctx, Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)

    // ---- Panels & settings ----
    fun wifi(ctx: Context) = if (Build.VERSION.SDK_INT >= 29) openAction(ctx, Settings.Panel.ACTION_WIFI)
    else openAction(ctx, Settings.ACTION_WIFI_SETTINGS)

    fun internet(ctx: Context) = if (Build.VERSION.SDK_INT >= 29) openAction(ctx, Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
    else openAction(ctx, Settings.ACTION_WIRELESS_SETTINGS)

    fun volume(ctx: Context) = if (Build.VERSION.SDK_INT >= 29) openAction(ctx, Settings.Panel.ACTION_VOLUME)
    else openAction(ctx, Settings.ACTION_SOUND_SETTINGS)

    fun nfc(ctx: Context) = if (Build.VERSION.SDK_INT >= 29) openAction(ctx, Settings.Panel.ACTION_NFC)
    else openAction(ctx, Settings.ACTION_NFC_SETTINGS)

    fun bluetooth(ctx: Context) = openAction(ctx, Settings.ACTION_BLUETOOTH_SETTINGS)
    fun location(ctx: Context) = openAction(ctx, Settings.ACTION_LOCATION_SOURCE_SETTINGS)
    fun display(ctx: Context) = openAction(ctx, Settings.ACTION_DISPLAY_SETTINGS)
    fun batterySaver(ctx: Context) = openAction(ctx, Settings.ACTION_BATTERY_SAVER_SETTINGS)
    fun dataUsage(ctx: Context) = if (Build.VERSION.SDK_INT >= 28) openAction(ctx, Settings.ACTION_DATA_USAGE_SETTINGS)
    else openAction(ctx, Settings.ACTION_WIRELESS_SETTINGS)
    fun allSettings(ctx: Context) = openAction(ctx, Settings.ACTION_SETTINGS)
    fun usageAccess(ctx: Context) = openAction(ctx, Settings.ACTION_USAGE_ACCESS_SETTINGS)
    fun accessibility(ctx: Context) = openAction(ctx, Settings.ACTION_ACCESSIBILITY_SETTINGS)
    fun notificationAccess(ctx: Context) = openAction(ctx, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    fun appSettings(ctx: Context) = appDetails(ctx, ctx.packageName)

    fun exactAlarms(ctx: Context) = if (Build.VERSION.SDK_INT >= 31)
        open(ctx, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.packageName)))
    else true

    fun appNotificationSettings(ctx: Context) = open(
        ctx, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
    )

    fun appDetails(ctx: Context, pkg: String) =
        open(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))

    // ---- Apps ----
    fun camera(ctx: Context) = open(ctx, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
    fun addCalendarEvent(ctx: Context) = open(ctx, Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI))
    fun openCalendar(ctx: Context) = open(
        ctx, Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build())
    )

    fun share(ctx: Context, text: String) = open(
        ctx, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share")
    )
}

object Torch {
    private val _on = MutableStateFlow(false)
    val on: StateFlow<Boolean> = _on.asStateFlow()

    fun toggle(ctx: Context): Boolean = try {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        if (id == null) {
            Toast.makeText(ctx, "No flashlight on this phone", Toast.LENGTH_SHORT).show()
            false
        } else {
            val next = !_on.value
            cm.setTorchMode(id, next)
            _on.value = next
            true
        }
    } catch (e: Exception) {
        Toast.makeText(ctx, "Flashlight is busy (camera in use?)", Toast.LENGTH_SHORT).show()
        false
    }
}
