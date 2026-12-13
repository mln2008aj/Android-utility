package com.commandcentre.app.system

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.commandcentre.app.data.Prefs
import com.commandcentre.app.data.Store
import com.commandcentre.app.device.UsageHelper

/**
 * Blocks chosen apps during focus sessions and enforces daily app time limits.
 * Only reads which app is in front; never reads screen content.
 */
class FocusGuardService : AccessibilityService() {
    private var lastBlock = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        Store.init(this)
        FocusTimer.init(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui" || pkg == "android") return

        if (FocusTimer.state.value.running && pkg in Prefs.blockDuringFocus) {
            block("Blocked while you focus. Stay on track!")
            return
        }
        val limit = Prefs.appLimits[pkg] ?: return
        val used = UsageHelper.minutesToday(this, pkg)
        if (used >= limit) block("Today's limit of $limit min for this app is used up")
    }

    private fun block(msg: String) {
        val now = System.currentTimeMillis()
        performGlobalAction(GLOBAL_ACTION_HOME)
        if (now - lastBlock > 2000) Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        lastBlock = now
    }

    override fun onInterrupt() {}

    companion object {
        fun isEnabled(ctx: Context): Boolean {
            val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return enabled.split(':').any { it.startsWith(ctx.packageName + "/") && it.endsWith("FocusGuardService") }
        }
    }
}
