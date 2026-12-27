package com.maconnect

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun SettingsTab(
    device: MacDevice,
    client: MacClient,
    onSave: (MacDevice, Boolean) -> Unit,
    onRepair: (MacDevice) -> Unit,
    onForget: (MacDevice) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connected by client.connected.collectAsState()
    val activeEndpoint by client.activeEndpoint.collectAsState()
    val version = remember { AppUpdater.currentVersion(context) }

    var name by remember(device.id, device.name) { mutableStateOf(device.name) }
    var wifiHost by remember(device.id, device.host) { mutableStateOf(device.host) }
    var wifiPort by remember(device.id, device.port) { mutableStateOf(device.port.toString()) }
    var remoteInput by remember(device.id, device.remoteHost, device.remotePort) {
        mutableStateOf(
            if (device.hasRemote) "${device.remoteHost}:${device.effectiveRemotePort}" else ""
        )
    }
    var useHttps by remember(device.id, device.remoteUseTls) { mutableStateOf(device.remoteUseTls) }
    var macInput by remember(device.id, device.macs) { mutableStateOf(device.macs.joinToString(", ")) }
    var broadcast by remember(device.id, device.broadcast) { mutableStateOf(device.broadcast) }

    var testingWifi by remember { mutableStateOf(false) }
    var testingRemote by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var confirmForget by remember { mutableStateOf(false) }

    fun buildUpdatedDevice(): Pair<MacDevice?, String?> {
        val parsedWifiPort = wifiPort.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 8765
        val cleanWifiHost = wifiHost.trim()
        val trimmedRemote = remoteInput.trim()

        val parsedRemote = if (trimmedRemote.isNotEmpty()) {
            AddressParser.parseEndpoint(trimmedRemote, defaultPort = 8765, forceTls = useHttps)
                ?: return null to "Invalid Tailscale / Remote address"
        } else {
            null
        }

        if (cleanWifiHost.isBlank() && parsedRemote == null) {
            return null to "Enter at least a Wi-Fi IP or a Tailscale / Remote IP"
        }

        val parsedMacs = macInput
            .split(",")
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }

        val updated = device.copy(
            name = name.trim().ifBlank { device.name },
            host = cleanWifiHost,
            port = parsedWifiPort,
            remoteHost = parsedRemote?.host.orEmpty(),
            remotePort = parsedRemote?.port ?: 0,
            remoteUseTls = parsedRemote?.useTls ?: false,
            macs = parsedMacs,
            broadcast = broadcast.trim().ifBlank { "255.255.255.255" }
        )
        return updated to null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MacBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Status header card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MacSurface)
                .border(1.dp, MacBorder, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (connected) MacGreen else MacAmber)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Device Settings", color = MacText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                val route = activeEndpoint?.let {
                    val mode = if (it.isRemote) {
                        if (it.useTls) "Remote HTTPS" else "Tailscale / Remote"
                    } else {
                        "Wi-Fi"
                    }
                    "Active route: $mode (${it.displayLabel})"
                } ?: "Disconnected • auto-switches Wi-Fi ↔ Tailscale"
                Text(route, color = MacSubtle, fontSize = 11.sp)
            }
        }

        // Device Identity
        SettingsSectionCard(title = "DEVICE") {
            SettingsTextField(
                value = name,
                onValueChange = { name = it; feedback = null },
                label = "Device Name",
                placeholder = "My MacBook Pro"
            )
        }

        // Network & Failover
        SettingsSectionCard(
            title = "NETWORK & FAILOVER",
            subtitle = "MAConnect automatically tries Wi-Fi first and switches to Tailscale / Remote if Wi-Fi is unreachable (or vice versa)."
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SettingsTextField(
                    value = wifiHost,
                    onValueChange = { wifiHost = it; feedback = null },
                    label = "Wi-Fi IP / Host",
                    placeholder = "192.168.1.50",
                    modifier = Modifier.weight(1f)
                )
                SettingsTextField(
                    value = wifiPort,
                    onValueChange = { if (it.length <= 5) wifiPort = it.filter(Char::isDigit); feedback = null },
                    label = "Port",
                    placeholder = "8765",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.width(88.dp)
                )
            }

            SettingsTextField(
                value = remoteInput,
                onValueChange = { next ->
                    remoteInput = next
                    feedback = null
                    val lower = next.trim().lowercase()
                    if (lower.startsWith("https://") || lower.startsWith("wss://")) useHttps = true
                    else if (lower.startsWith("http://") || lower.startsWith("ws://")) useHttps = false
                },
                label = "Tailscale / Remote IP",
                placeholder = "100.x.y.z:8765 or mac.example.com:8765"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Use HTTPS / WSS", color = MacText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Enable only for SSL reverse proxy", color = MacSubtle, fontSize = 11.sp)
                }
                Switch(
                    checked = useHttps,
                    onCheckedChange = { useHttps = it; feedback = null },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = MacAccent)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    enabled = !testingWifi && wifiHost.isNotBlank(),
                    onClick = {
                        val p = wifiPort.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 8765
                        val ep = MacEndpoint(wifiHost.trim(), p, useTls = false, isRemote = false)
                        testingWifi = true
                        feedback = null
                        scope.launch {
                            val ok = client.probeEndpoint(ep)
                            testingWifi = false
                            feedback = if (ok) true to "Wi-Fi reachable: ${ep.displayLabel}"
                            else false to "Could not reach Wi-Fi: ${ep.displayLabel}"
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Wifi, null, tint = MacAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (testingWifi) "Testing..." else "Test Wi-Fi", color = MacAccent, fontSize = 12.sp)
                }

                OutlinedButton(
                    enabled = !testingRemote && remoteInput.isNotBlank(),
                    onClick = {
                        val ep = AddressParser.parseEndpoint(remoteInput, defaultPort = 8765, forceTls = useHttps)
                        if (ep == null) {
                            feedback = false to "Invalid Tailscale / Remote address"
                            return@OutlinedButton
                        }
                        testingRemote = true
                        feedback = null
                        scope.launch {
                            val ok = client.probeEndpoint(ep)
                            testingRemote = false
                            feedback = if (ok) true to "Remote reachable: ${ep.displayLabel}"
                            else false to "Could not reach Remote: ${ep.displayLabel}"
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, null, tint = MacGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (testingRemote) "Testing..." else "Test Remote", color = MacGreen, fontSize = 12.sp)
                }
            }
        }

        // Wake-on-LAN
        SettingsSectionCard(title = "WAKE-ON-LAN") {
            SettingsTextField(
                value = macInput,
                onValueChange = { macInput = it; feedback = null },
                label = "MAC Address(es)",
                placeholder = "aa:bb:cc:dd:ee:ff"
            )
            SettingsTextField(
                value = broadcast,
                onValueChange = { broadcast = it; feedback = null },
                label = "Broadcast IP",
                placeholder = "255.255.255.255"
            )
        }

        feedback?.let { (ok, msg) ->
            Text(
                msg,
                color = if (ok) MacGreen else MacRed,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        // Save Actions
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    val (updated, err) = buildUpdatedDevice()
                    if (err != null || updated == null) {
                        feedback = false to (err ?: "Invalid settings")
                        return@Button
                    }
                    onSave(updated, true)
                    feedback = true to "Saved & reconnecting..."
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = MacAccent, contentColor = Color.Black),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Save, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save & Reconnect", fontWeight = FontWeight.Bold)
            }
        }

        // Session & Maintenance
        SettingsSectionCard(title = "SESSION") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        val (updated, err) = buildUpdatedDevice()
                        if (err != null || updated == null) {
                            onRepair(device)
                        } else {
                            onSave(updated, false)
                            onRepair(updated)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Key, null, tint = MacAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Re-pair", color = MacAccent, fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            client.connectSmart(device)
                            feedback = true to "Reconnecting via best available route..."
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Refresh, null, tint = MacText, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reconnect", color = MacText, fontSize = 12.sp)
                }
            }

            OutlinedButton(
                onClick = { confirmForget = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Default.Delete, null, tint = MacRed, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Forget This Mac", color = MacRed, fontSize = 12.sp)
            }
        }

        Text(
            "MAConnect v$version • Pairing keys rotate every 1 minute on Mac",
            color = MacSubtle,
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp)
        )
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            containerColor = MacSurface,
            titleContentColor = MacText,
            textContentColor = MacSubtle,
            title = { Text("Forget ${device.name}?") },
            text = { Text("This removes the saved device and pairing token from your phone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmForget = false
                    onForget(device)
                }) {
                    Text("Forget", color = MacRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmForget = false }) {
                    Text("Cancel", color = MacSubtle)
                }
            }
        )
    }
}

@Composable
fun DeviceSettingsDialog(
    device: MacDevice,
    client: MacClient,
    onDismiss: () -> Unit,
    onSave: (MacDevice) -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(device.name) }
    var wifiHost by remember { mutableStateOf(device.host) }
    var wifiPort by remember { mutableStateOf(device.port.toString()) }
    var remoteInput by remember {
        mutableStateOf(
            if (device.hasRemote) "${device.remoteHost}:${device.effectiveRemotePort}" else ""
        )
    }
    var useHttps by remember { mutableStateOf(device.remoteUseTls) }
    var macInput by remember { mutableStateOf(device.macs.joinToString(", ")) }
    var broadcast by remember { mutableStateOf(device.broadcast) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MacSurface,
        titleContentColor = MacText,
        textContentColor = MacSubtle,
        title = { Text("Settings • ${device.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SettingsTextField(
                    value = name,
                    onValueChange = { name = it; testResult = null },
                    label = "Device Name",
                    placeholder = "My MacBook Pro"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SettingsTextField(
                        value = wifiHost,
                        onValueChange = { wifiHost = it; testResult = null },
                        label = "Wi-Fi IP",
                        placeholder = "192.168.1.50",
                        modifier = Modifier.weight(1f)
                    )
                    SettingsTextField(
                        value = wifiPort,
                        onValueChange = { if (it.length <= 5) wifiPort = it.filter(Char::isDigit); testResult = null },
                        label = "Port",
                        placeholder = "8765",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.width(80.dp)
                    )
                }
                SettingsTextField(
                    value = remoteInput,
                    onValueChange = { next ->
                        remoteInput = next
                        testResult = null
                        val lower = next.trim().lowercase()
                        if (lower.startsWith("https://") || lower.startsWith("wss://")) useHttps = true
                        else if (lower.startsWith("http://") || lower.startsWith("ws://")) useHttps = false
                    },
                    label = "Tailscale / Remote IP",
                    placeholder = "100.x.y.z:8765"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Use HTTPS / WSS", color = MacText, fontSize = 13.sp)
                    Switch(
                        checked = useHttps,
                        onCheckedChange = { useHttps = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = MacAccent)
                    )
                }
                SettingsTextField(
                    value = macInput,
                    onValueChange = { macInput = it },
                    label = "MAC Address(es)",
                    placeholder = "aa:bb:cc:dd:ee:ff"
                )
                SettingsTextField(
                    value = broadcast,
                    onValueChange = { broadcast = it },
                    label = "Broadcast IP",
                    placeholder = "255.255.255.255"
                )
                OutlinedButton(
                    enabled = !testing && (wifiHost.isNotBlank() || remoteInput.isNotBlank()),
                    onClick = {
                        testing = true
                        testResult = null
                        scope.launch {
                            val p = wifiPort.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 8765
                            val wifiOk = if (wifiHost.isNotBlank()) {
                                client.probeEndpoint(MacEndpoint(wifiHost.trim(), p, useTls = false, isRemote = false))
                            } else false
                            val remoteEp = AddressParser.parseEndpoint(remoteInput, defaultPort = 8765, forceTls = useHttps)
                            val remoteOk = if (remoteEp != null) client.probeEndpoint(remoteEp) else false
                            testing = false
                            val summary = buildList {
                                if (wifiHost.isNotBlank()) add("Wi-Fi: ${if (wifiOk) "OK" else "Offline"}")
                                if (remoteEp != null) add("Remote: ${if (remoteOk) "OK" else "Offline"}")
                            }.joinToString(" • ")
                            testResult = (wifiOk || remoteOk) to summary
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (testing) "Testing..." else "Test Connections", color = MacAccent)
                }
                testResult?.let { (ok, msg) ->
                    Text(msg, color = if (ok) MacGreen else MacRed, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val p = wifiPort.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 8765
                    val trimmedRemote = remoteInput.trim()
                    val remoteEp = if (trimmedRemote.isNotEmpty()) {
                        AddressParser.parseEndpoint(trimmedRemote, defaultPort = 8765, forceTls = useHttps)
                    } else null
                    if (trimmedRemote.isNotEmpty() && remoteEp == null) {
                        testResult = false to "Invalid Tailscale / Remote address"
                        return@TextButton
                    }
                    if (wifiHost.isBlank() && remoteEp == null) {
                        testResult = false to "Enter a Wi-Fi IP or Tailscale IP"
                        return@TextButton
                    }
                    val macs = macInput.split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }
                    onSave(
                        device.copy(
                            name = name.trim().ifBlank { device.name },
                            host = wifiHost.trim(),
                            port = p,
                            remoteHost = remoteEp?.host.orEmpty(),
                            remotePort = remoteEp?.port ?: 0,
                            remoteUseTls = remoteEp?.useTls ?: false,
                            macs = macs,
                            broadcast = broadcast.trim().ifBlank { "255.255.255.255" }
                        )
                    )
                }
            ) {
                Text("Save", color = MacAccent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = MacSubtle) }
        }
    )
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MacSurface)
            .border(1.dp, MacBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, color = MacAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, color = MacSubtle, fontSize = 11.sp)
        }
        content()
    }
}

@Composable
private fun SettingsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = { Text(placeholder, fontSize = 12.sp, fontFamily = FontFamily.Monospace) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = MacText,
            unfocusedTextColor = MacText,
            focusedBorderColor = MacAccent,
            unfocusedBorderColor = MacBorder
        )
    )
}
