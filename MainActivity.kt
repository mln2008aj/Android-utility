package com.commandcentre.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.commandcentre.app.data.Prefs
import com.commandcentre.app.data.Store
import com.commandcentre.app.system.Alarms
import com.commandcentre.app.system.Automation
import com.commandcentre.app.ui.CommandCentreApp
import com.commandcentre.app.ui.theme.CommandTheme
import com.commandcentre.app.ui.theme.Teal

class MainActivity : FragmentActivity() {
    private val pendingAction = mutableStateOf<String?>(null)
    private val locked = mutableStateOf(false)
    private var leftAt = 0L
    private var prompting = false
    private var dismissedPrompt = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Store.init(this)
        if (savedInstanceState == null) {
            handleIntent(intent)
            Alarms.rescheduleAll(this)
            Automation.sync(this)
        }
        locked.value = Prefs.appLock
        setContent {
            CommandTheme {
                Box(Modifier.fillMaxSize()) {
                    CommandCentreApp(
                        action = pendingAction.value,
                        onActionHandled = { pendingAction.value = null },
                    )
                    if (locked.value) LockOverlay { dismissedPrompt = false; authenticate() }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.appLock) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Prefs.appLock && leftAt > 0 && System.currentTimeMillis() - leftAt > 30_000L) locked.value = true
        if (!Prefs.appLock) locked.value = false
        if (locked.value && !dismissedPrompt) authenticate()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !prompting) {
            leftAt = System.currentTimeMillis()
            dismissedPrompt = false
        }
    }

    private fun authenticate() {
        if (prompting) return
        val auth = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) {
            locked.value = false
            Toast.makeText(this, "No screen lock set, so app lock is skipped", Toast.LENGTH_SHORT).show()
            return
        }
        prompting = true
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                prompting = false
                locked.value = false
                leftAt = 0L
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                prompting = false
                dismissedPrompt = true // wait for the Unlock button instead of re-prompting in a loop
            }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Command Centre")
                .setAllowedAuthenticators(auth)
                .build()
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val text = buildString {
                intent.getStringExtra(Intent.EXTRA_SUBJECT)?.let { append(it).append('\n') }
                intent.getStringExtra(Intent.EXTRA_TEXT)?.let { append(it) }
            }.trim()
            if (text.isNotEmpty()) {
                Store.saveNote(null, text)
                Toast.makeText(this, "Saved to Notes", Toast.LENGTH_SHORT).show()
                pendingAction.value = Actions.OPEN_NOTES
            }
            return
        }
        pendingAction.value = intent.action?.takeIf { it.startsWith(Actions.PREFIX) }
    }
}

@androidx.compose.runtime.Composable
private fun LockOverlay(onUnlock: () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Lock, null, tint = Teal, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(16.dp))
            Text("Command Centre is locked", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onUnlock) { Text("Unlock") }
        }
    }
}
