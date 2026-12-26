package com.maconnect

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.roundToInt

@Composable
fun ControlsTab(
    device: MacDevice,
    client: MacClient,
    wakeProgress: WakeProgress,
    onWakeClick: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val connected by client.connected.collectAsState()
    val status by client.status.collectAsState()

    var volumeSlider by remember { mutableFloatStateOf((status?.volume ?: 50).toFloat()) }
    var brightnessSlider by remember { mutableFloatStateOf((status?.brightness?.takeIf { it >= 0 } ?: 70).toFloat()) }
    var confirmPowerAction by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showUnlockDialog by remember { mutableStateOf(false) }
    var unlockBusy by remember { mutableStateOf(false) }
    var unlockMessage by remember { mutableStateOf("") }

    LaunchedEffect(status?.volume, status?.brightness) {
        status?.let {
            volumeSlider = it.volume.toFloat()
            if (it.brightness >= 0) brightnessSlider = it.brightness.toFloat()
        }
    }

    LaunchedEffect(connected) {
        if (connected) client.refreshStatus(device)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MacBg)
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Prominent Wake Mac Hero Card
        val isWaking = wakeProgress.phase == WakePhase.SENDING_WOL || wakeProgress.phase == WakePhase.WAKING_DISPLAY
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF0C2A45), Color(0xFF102038))
                    )
                )
                .border(1.dp, MacAccent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Wake ${device.name}",
                            color = MacText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (device.primaryMac.isNotEmpty())
                                "WoL MAC ${device.primaryMac.uppercase()} • ${device.host}"
                            else
                                "Wakes Mac & turns display on",
                            color = MacSubtle,
                            fontSize = 12.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showUnlockDialog = true },
                            enabled = !isWaking && !unlockBusy,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.LockOpen, "Unlock", tint = MacAccent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (unlockBusy) "..." else "Unlock", color = MacText, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = onWakeClick,
                            enabled = !isWaking && !unlockBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MacAccent,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (isWaking) {
                                CircularProgressIndicator(
                                    color = Color.Black,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(Icons.Default.Bolt, null, Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(if (isWaking) "Waking..." else "WAKE", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (unlockMessage.isNotEmpty()) {
                    Text(
                        unlockMessage,
                        color = if (unlockMessage.startsWith("Wake & Unlock sent")) MacGreen else MacAmber,
                        fontSize = 12.sp
                    )
                }
                if (wakeProgress.message.isNotEmpty()) {
                    Text(
                        wakeProgress.message,
                        color = when (wakeProgress.phase) {
                            WakePhase.AWAKE -> MacGreen
                            WakePhase.TIMEOUT -> MacAmber
                            else -> MacAccent
                        },
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Live Telemetry Strip
        status?.let { s ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatChip(
                    title = "Battery",
                    value = "${s.batteryLevel}%${if (s.isCharging) " ⚡" else ""}",
                    icon = if (s.isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd,
                    modifier = Modifier.weight(1f)
                )
                StatChip(
                    title = "CPU",
                    value = "${s.cpuLoadPercent}%",
                    icon = Icons.Default.Monitor,
                    modifier = Modifier.weight(1f)
                )
                StatChip(
                    title = "Memory",
                    value = "${s.memoryUsedGB}/${s.memoryTotalGB}G",
                    icon = Icons.Default.Monitor,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Media & Volume Card
        SectionCard("Media & Sound") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MediaCircleButton(Icons.Default.SkipPrevious, "Previous") { client.sendMedia("prev") }
                MediaCircleButton(Icons.Default.PlayArrow, "Play / Pause", primary = true) { client.sendMedia("play_pause") }
                MediaCircleButton(Icons.Default.SkipNext, "Next") { client.sendMedia("next") }
            }

            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    val nextMuted = !(status?.isMuted ?: false)
                    scope.launch {
                        client.postAction(device, JSONObject().put("type", "mute_set").put("muted", nextMuted))
                        client.refreshStatus(device)
                    }
                }) {
                    Icon(
                        if (status?.isMuted == true) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        "Mute",
                        tint = if (status?.isMuted == true) MacRed else MacAccent
                    )
                }
                Slider(
                    value = volumeSlider,
                    onValueChange = { volumeSlider = it },
                    onValueChangeFinished = {
                        scope.launch {
                            client.postAction(device, JSONObject().put("type", "volume_set").put("value", volumeSlider.roundToInt()))
                            client.refreshStatus(device)
                        }
                    },
                    valueRange = 0f..100f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = MacAccent,
                        activeTrackColor = MacAccent,
                        inactiveTrackColor = MacBorder
                    )
                )
                Text("${volumeSlider.roundToInt()}%", color = MacSubtle, fontSize = 12.sp, modifier = Modifier.width(36.dp))
            }
        }

        // Display Brightness Card
        SectionCard("Display Brightness") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { client.sendMedia("bright_down") }) {
                    Icon(Icons.Default.BrightnessLow, "Dim", tint = MacSubtle)
                }
                Slider(
                    value = brightnessSlider,
                    onValueChange = { brightnessSlider = it },
                    onValueChangeFinished = {
                        scope.launch {
                            client.postAction(device, JSONObject().put("type", "brightness_set").put("value", brightnessSlider.roundToInt()))
                            client.refreshStatus(device)
                        }
                    },
                    valueRange = 0f..100f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = MacAmber,
                        activeTrackColor = MacAmber,
                        inactiveTrackColor = MacBorder
                    )
                )
                IconButton(onClick = { client.sendMedia("bright_up") }) {
                    Icon(Icons.Default.BrightnessHigh, "Brighten", tint = MacAmber)
                }
            }
        }

        // Power & System Actions
        SectionCard("Power & System") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionTile(Icons.Default.Lock, "Lock Screen", Modifier.weight(1f)) {
                    scope.launch { client.postAction(device, JSONObject().put("type", "lock")) }
                }
                ActionTile(Icons.Default.Monitor, "Display Sleep", Modifier.weight(1f)) {
                    scope.launch { client.postAction(device, JSONObject().put("type", "sleep_display")) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionTile(Icons.Default.Bedtime, "Sleep Mac", Modifier.weight(1f)) {
                    scope.launch { client.postAction(device, JSONObject().put("type", "sleep_mac")) }
                }
                ActionTile(
                    Icons.Default.DarkMode,
                    if (status?.darkMode == true) "Light Mode" else "Dark Mode",
                    Modifier.weight(1f)
                ) {
                    scope.launch {
                        client.postAction(device, JSONObject().put("type", "dark_mode_toggle"))
                        client.refreshStatus(device)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionTile(Icons.Default.RestartAlt, "Restart", Modifier.weight(1f), tint = MacAmber) {
                    confirmPowerAction = "restart" to "Restart ${device.name}?"
                }
                ActionTile(Icons.Default.PowerSettingsNew, "Shut Down", Modifier.weight(1f), tint = MacRed) {
                    confirmPowerAction = "shutdown" to "Shut down ${device.name}?"
                }
            }
        }

        // Diagnostics footer
        status?.let { s ->
            Text(
                "Wake-on-LAN: AC ${if (s.wompAC) "ON" else "OFF"} • Battery ${if (s.wompBattery) "ON" else "OFF"} • " +
                    "Accessibility ${if (s.accessibilityGranted) "OK" else "Missing"} • " +
                    "Screen ${if (s.screenRecordingGranted) "OK" else "Missing"}",
                color = MacSubtle,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }

    if (showUnlockDialog) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!unlockBusy) showUnlockDialog = false },
            containerColor = MacSurface,
            titleContentColor = MacText,
            textContentColor = MacSubtle,
            title = { Text("Wake & Unlock ${device.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Wakes your Mac, holds it awake for 2 minutes, types your login password, and presses Return. (Password is never saved on this phone.)",
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Mac Login Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = password.isNotEmpty() && !unlockBusy,
                    onClick = {
                        val pw = password
                        password = ""
                        showUnlockDialog = false
                        unlockBusy = true
                        unlockMessage = "Waking ${device.name}..."
                        scope.launch {
                            val woke = if (connected) true else WakeOnLan.wakeMac(device, client) { progress ->
                                unlockMessage = progress.message
                            }
                            if (woke) {
                                val ok = client.unlockMac(device, pw)
                                unlockMessage = if (ok) {
                                    client.connectSmart(device)
                                    client.refreshStatus(device)
                                    "Wake & Unlock sent to ${device.name}."
                                } else {
                                    "Mac woke up, but unlock failed (check pairing token)."
                                }
                            } else {
                                unlockMessage = "Could not wake ${device.name}. Check power/lid settings."
                            }
                            unlockBusy = false
                        }
                    }
                ) {
                    Text("Wake & Unlock", color = MacAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnlockDialog = false }) {
                    Text("Cancel", color = MacSubtle)
                }
            }
        )
    }

    confirmPowerAction?.let { (actionType, prompt) ->
        AlertDialog(
            onDismissRequest = { confirmPowerAction = null },
            containerColor = MacSurface,
            titleContentColor = MacText,
            textContentColor = MacSubtle,
            title = { Text("Confirm Power Action") },
            text = { Text(prompt) },
            confirmButton = {
                TextButton(onClick = {
                    confirmPowerAction = null
                    scope.launch { client.postAction(device, JSONObject().put("type", actionType)) }
                }) {
                    Text("Confirm", color = MacRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmPowerAction = null }) {
                    Text("Cancel", color = MacSubtle)
                }
            }
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MacSurface)
            .border(1.dp, MacBorder, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Text(title, color = MacSubtle, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun StatChip(title: String, value: String, icon: ImageVector, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MacSurface)
            .border(1.dp, MacBorder, RoundedCornerShape(14.dp))
            .padding(10.dp)
    ) {
        Text(title, color = MacSubtle, fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        Text(value, color = MacText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun MediaCircleButton(icon: ImageVector, desc: String, primary: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(if (primary) 58.dp else 48.dp)
            .clip(RoundedCornerShape(50))
            .background(if (primary) MacAccent else MacSurfaceAlt)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = if (primary) Color.Black else MacText, modifier = Modifier.size(if (primary) 30.dp else 24.dp))
    }
}

@Composable
private fun ActionTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier,
    tint: Color = MacText,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MacSurfaceAlt)
            .border(1.dp, MacBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = MacText, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
