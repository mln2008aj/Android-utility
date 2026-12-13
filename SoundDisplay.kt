package com.commandcentre.app.device

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

object SoundControl {
    private fun am(ctx: Context) = ctx.getSystemService(AudioManager::class.java)

    /** 0 normal, 1 vibrate, 2 silent */
    fun ringerMode(ctx: Context): Int = when (am(ctx).ringerMode) {
        AudioManager.RINGER_MODE_NORMAL -> 0
        AudioManager.RINGER_MODE_VIBRATE -> 1
        else -> 2
    }

    fun setRinger(ctx: Context, mode: Int): Boolean = try {
        am(ctx).ringerMode = when (mode) {
            0 -> AudioManager.RINGER_MODE_NORMAL
            1 -> AudioManager.RINGER_MODE_VIBRATE
            else -> AudioManager.RINGER_MODE_SILENT
        }
        true
    } catch (e: SecurityException) {
        false // Silent needs Do Not Disturb access on Android 7+
    }

    fun volumePercent(ctx: Context, stream: Int): Int {
        val am = am(ctx)
        val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
        return am.getStreamVolume(stream) * 100 / max
    }

    fun setVolumePercent(ctx: Context, stream: Int, pct: Int): Boolean = try {
        val am = am(ctx)
        val max = am.getStreamMaxVolume(stream)
        am.setStreamVolume(stream, (pct.coerceIn(0, 100) * max + 50) / 100, 0)
        true
    } catch (e: SecurityException) {
        false
    }
}

object DisplayControl {
    fun canWrite(ctx: Context): Boolean = Settings.System.canWrite(ctx)

    fun requestWrite(ctx: Context) = DeviceControls.open(
        ctx, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.packageName))
    )

    fun brightnessPercent(ctx: Context): Int = try {
        Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS) * 100 / 255
    } catch (e: Exception) {
        50
    }

    fun isAutoBrightness(ctx: Context): Boolean =
        Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) ==
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC

    fun setBrightness(ctx: Context, pct: Int): Boolean {
        if (!canWrite(ctx)) return false
        return try {
            val cr = ctx.contentResolver
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (pct.coerceIn(1, 100) * 255) / 100)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun setAutoBrightness(ctx: Context, on: Boolean): Boolean {
        if (!canWrite(ctx)) return false
        return try {
            Settings.System.putInt(
                ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
            true
        } catch (e: Exception) {
            false
        }
    }

    fun timeoutSeconds(ctx: Context): Int =
        Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 60_000) / 1000

    fun setTimeout(ctx: Context, seconds: Int): Boolean {
        if (!canWrite(ctx)) return false
        return try {
            Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, seconds * 1000)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun autoRotate(ctx: Context): Boolean =
        Settings.System.getInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1

    fun setAutoRotate(ctx: Context, on: Boolean): Boolean {
        if (!canWrite(ctx)) return false
        return try {
            Settings.System.putInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 1 else 0)
            true
        } catch (e: Exception) {
            false
        }
    }
}

object PowerHelper {
    fun ignoringBatteryOptimizations(ctx: Context): Boolean =
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

    fun requestIgnore(ctx: Context) = DeviceControls.open(
        ctx, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName))
    )
}
