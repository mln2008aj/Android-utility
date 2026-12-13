package com.commandcentre.app.system

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat
import com.commandcentre.app.Actions
import com.commandcentre.app.data.Store

/**
 * Always-on engine for event triggers that Android only delivers to running apps:
 * charger, headphones, Wi-Fi and battery level. Runs only while such a rule is enabled.
 */
class AutomationService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var registered = false
    private var armed = false // ignore the burst of "current state" callbacks right after registering
    private var lastBattery = -1

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> RuleEngine.fire(context, Triggers.CHARGING_ON)
                Intent.ACTION_POWER_DISCONNECTED -> RuleEngine.fire(context, Triggers.CHARGING_OFF)
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                    if (level < 0 || scale <= 0) return
                    val pct = level * 100 / scale
                    if (lastBattery >= 0 && pct != lastBattery) RuleEngine.fireBattery(context, lastBattery, pct)
                    lastBattery = pct
                }
            }
        }
    }

    private val audioCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            if (armed && addedDevices?.any { isHeadphones(it) } == true) {
                RuleEngine.fire(this@AutomationService, Triggers.HEADPHONES_ON)
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            if (armed && removedDevices?.any { isHeadphones(it) } == true) {
                RuleEngine.fire(this@AutomationService, Triggers.HEADPHONES_OFF)
            }
        }
    }

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (armed) handler.post { RuleEngine.fire(this@AutomationService, Triggers.WIFI_ON) }
        }

        override fun onLost(network: Network) {
            if (armed) handler.post { RuleEngine.fire(this@AutomationService, Triggers.WIFI_OFF) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Store.init(this)
        val count = Store.rules.value.count { it.enabled && it.trigger.type in Triggers.needsEngine }
        val n = Notifier.service(
            this, "Automations active",
            "Watching $count rule(s): charger, headphones, Wi-Fi, battery",
            Notifier.openApp(this, Actions.OPEN_AUTOMATIONS, 7010),
        )
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Notifier.SERVICE_NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Notifier.SERVICE_NOTIF_ID, n)
        }
        if (!registered) register()
        return START_STICKY
    }

    private fun register() {
        registered = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        ContextCompat.registerReceiver(this, powerReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(audioCallback, handler)
        try {
            val req = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
            getSystemService(ConnectivityManager::class.java).registerNetworkCallback(req, wifiCallback)
        } catch (e: Exception) {
            // Network callbacks unavailable – Wi-Fi triggers won't fire.
        }
        handler.postDelayed({ armed = true }, 3000)
    }

    override fun onDestroy() {
        if (registered) {
            try { unregisterReceiver(powerReceiver) } catch (e: Exception) { }
            try { getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(audioCallback) } catch (e: Exception) { }
            try { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(wifiCallback) } catch (e: Exception) { }
        }
        super.onDestroy()
    }

    companion object {
        private fun isHeadphones(d: AudioDeviceInfo): Boolean {
            val types = mutableSetOf(
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_USB_HEADSET,
            )
            if (Build.VERSION.SDK_INT >= 31) types += AudioDeviceInfo.TYPE_BLE_HEADSET
            return d.isSink && d.type in types
        }

        fun setRunning(ctx: Context, run: Boolean) {
            val i = Intent(ctx, AutomationService::class.java)
            try {
                if (run) ContextCompat.startForegroundService(ctx, i) else ctx.stopService(i)
            } catch (e: Exception) {
                // Android may refuse to start from the background; it will start next time the app opens.
            }
        }
    }
}
