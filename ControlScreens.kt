@file:OptIn(ExperimentalMaterial3Api::class)

package com.commandcentre.app.ui

import android.media.AudioManager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.commandcentre.app.device.*
import com.commandcentre.app.system.ActionRunner
import com.commandcentre.app.system.Profiles
import com.commandcentre.app.ui.theme.*

@Composable
fun SoundDisplayScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var refreshKey by remember { mutableIntStateOf(0) }
    OnResume { refreshKey++ }
    val canWrite = remember(refreshKey) { DisplayControl.canWrite(ctx) }
    val dndAccess = remember(refreshKey) { DeviceControls.hasDndAccess(ctx) }
    val ringer = remember(refreshKey) { SoundControl.ringerMode(ctx) }
    val dndOn = remember(refreshKey) { DeviceControls.isDndOn(ctx) }
    val autoBright = remember(refreshKey) { DisplayControl.isAutoBrightness(ctx) }
    val rotate = remember(refreshKey) { DisplayControl.autoRotate(ctx) }
    val timeout = remember(refreshKey) { DisplayControl.timeoutSeconds(ctx) }
    val bump = { refreshKey++ }

    SubScreen("Sound & display", onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                ToolCard(Icons.Filled.Tune, "Profiles", Amber) {
                    Text("One tap changes several settings together. Use them in automations too.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Profiles.all.forEach { p ->
                            ElevatedCard(onClick = {
                                val ok = ActionRunner.applyProfile(ctx, p)
                                toast(ctx, if (ok) "${p.label} on" else "${p.label}: allow the missing permissions below")
                                bump()
                            }) {
                                Column(Modifier.padding(12.dp).width(120.dp)) {
                                    Text(p.label, fontWeight = FontWeight.SemiBold)
                                    Text(p.desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            item {
                ToolCard(Icons.Filled.VolumeUp, "Sound", Violet) {
                    Text("Ringer", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Normal", "Vibrate", "Silent").forEachIndexed { i, l ->
                            FilterChip(selected = ringer == i, onClick = {
                                if (!SoundControl.setRinger(ctx, i)) {
                                    toast(ctx, "Silent needs Do Not Disturb access")
                                    DeviceControls.openDndAccess(ctx)
                                }
                                bump()
                            }, label = { Text(l) })
                        }
                    }
                    SwitchRow("Do Not Disturb", if (dndAccess) null else "Needs access – tap to allow", checked = dndOn, onChange = {
                        if (dndAccess) DeviceControls.setDnd(ctx, it) else DeviceControls.openDndAccess(ctx)
                        bump()
                    })
                    key(refreshKey) {
                        SliderRow("Media", SoundControl.volumePercent(ctx, AudioManager.STREAM_MUSIC)) {
                            SoundControl.setVolumePercent(ctx, AudioManager.STREAM_MUSIC, it)
                        }
                        SliderRow("Ring", SoundControl.volumePercent(ctx, AudioManager.STREAM_RING)) {
                            SoundControl.setVolumePercent(ctx, AudioManager.STREAM_RING, it)
                        }
                        SliderRow("Notifications", SoundControl.volumePercent(ctx, AudioManager.STREAM_NOTIFICATION)) {
                            SoundControl.setVolumePercent(ctx, AudioManager.STREAM_NOTIFICATION, it)
                        }
                        SliderRow("Alarm", SoundControl.volumePercent(ctx, AudioManager.STREAM_ALARM)) {
                            SoundControl.setVolumePercent(ctx, AudioManager.STREAM_ALARM, it)
                        }
                    }
                }
            }
            item {
                ToolCard(Icons.Filled.BrightnessMedium, "Display", Amber) {
                    if (!canWrite) {
                        InfoCard("Allow \"Modify system settings\" to control brightness, timeout and rotation.", Amber, "Allow") {
                            DisplayControl.requestWrite(ctx)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    SwitchRow("Automatic brightness", checked = autoBright, enabled = canWrite, onChange = {
                        DisplayControl.setAutoBrightness(ctx, it); bump()
                    })
                    key(refreshKey) {
                        SliderRow("Brightness", DisplayControl.brightnessPercent(ctx), enabled = canWrite) {
                            DisplayControl.setBrightness(ctx, it.coerceAtLeast(1)); bump()
                        }
                    }
                    SwitchRow("Auto-rotate", checked = rotate, enabled = canWrite, onChange = {
                        DisplayControl.setAutoRotate(ctx, it); bump()
                    })
                    Text("Screen timeout", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15 to "15 s", 30 to "30 s", 60 to "1 min", 120 to "2 min", 300 to "5 min", 600 to "10 min").forEach { (s, l) ->
                            FilterChip(selected = timeout == s, enabled = canWrite, onClick = { DisplayControl.setTimeout(ctx, s); bump() }, label = { Text(l) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ControlsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val torchOn by Torch.on.collectAsState()
    var refreshKey by remember { mutableIntStateOf(0) }
    OnResume { refreshKey++ }
    val snap = remember(refreshKey) { DeviceInfo.snapshot(ctx) }

    SubScreen("Phone controls", onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                ToolCard(Icons.Filled.Tune, "Quick panels", Sky) {
                    QuickActionGrid(
                        listOf(
                            QA(Icons.Filled.Wifi, "Wi-Fi", Sky) { DeviceControls.wifi(ctx) },
                            QA(Icons.Filled.NetworkCheck, "Internet", Sky) { DeviceControls.internet(ctx) },
                            QA(Icons.Filled.Bluetooth, "Bluetooth", Sky) { DeviceControls.bluetooth(ctx) },
                            QA(Icons.Filled.VolumeUp, "Volume", Violet) { DeviceControls.volume(ctx) },
                            QA(Icons.Filled.Nfc, "NFC", Violet) { DeviceControls.nfc(ctx) },
                            QA(Icons.Filled.LocationOn, "Location", Mint) { DeviceControls.location(ctx) },
                            QA(Icons.Filled.BrightnessMedium, "Display", Amber) { DeviceControls.display(ctx) },
                            QA(Icons.Filled.BatteryChargingFull, "Battery", Mint) { DeviceControls.batterySaver(ctx) },
                            QA(Icons.Filled.DataUsage, "Data usage", Teal) { DeviceControls.dataUsage(ctx) },
                            QA(if (torchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff, "Torch", Amber, torchOn) { Torch.toggle(ctx) },
                            QA(Icons.Filled.CameraAlt, "Camera", Rose) { DeviceControls.camera(ctx) },
                            QA(Icons.Filled.Settings, "Settings", Sky) { DeviceControls.allSettings(ctx) },
                        )
                    )
                    Text(
                        "Android 10+ doesn't let any app switch Wi-Fi, mobile data, Bluetooth, hotspot or airplane mode directly – these open the system panel instead.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                ToolCard(Icons.Filled.Smartphone, "This phone", Teal) {
                    InfoLine("Model", DeviceInfo.model)
                    InfoLine("System", DeviceInfo.android)
                    InfoLine("Battery", "${snap.battery}%" + (if (snap.charging) " · charging" else ""))
                    InfoLine("Storage", "${DeviceInfo.gb(snap.storageFree)} free of ${DeviceInfo.gb(snap.storageTotal)}")
                    InfoLine("Memory", "${DeviceInfo.gb(snap.ramFree)} free of ${DeviceInfo.gb(snap.ramTotal)}")
                    InfoLine("Network", snap.network)
                    InfoLine("Do Not Disturb", if (snap.dnd) "On" else "Off")
                    InfoLine("Battery optimisation", if (PowerHelper.ignoringBatteryOptimizations(ctx)) "Unrestricted (good for automations)" else "Restricted")
                }
            }
        }
    }
}

@Composable
fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(140.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
}
