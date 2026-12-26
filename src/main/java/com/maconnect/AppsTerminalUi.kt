package com.maconnect

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun AppsTab(device: MacDevice, client: MacClient) {
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf<List<RunningApp>>(emptyList()) }
    var installed by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            loading = true
            val (r, i) = client.fetchApps(device)
            running = r
            installed = i
            loading = false
        }
    }

    LaunchedEffect(device.id) { reload() }

    val filteredRunning = running.filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
    val filteredInstalled = installed.filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MacBg)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search Mac apps...", color = MacSubtle, fontSize = 14.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MacText,
                    unfocusedTextColor = MacText,
                    focusedBorderColor = MacAccent,
                    unfocusedBorderColor = MacBorder,
                    cursorColor = MacAccent
                )
            )
            IconButton(onClick = { reload() }) {
                if (loading) {
                    CircularProgressIndicator(color = MacAccent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else {
                    Icon(Icons.Default.Refresh, "Refresh", tint = MacAccent)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (filteredRunning.isNotEmpty()) {
                item {
                    Text(
                        "RUNNING (${filteredRunning.size})",
                        color = MacSubtle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(filteredRunning, key = { "run-${it.pid}" }) { app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MacSurface)
                            .border(
                                1.dp,
                                if (app.isActive) MacAccent.copy(alpha = 0.6f) else MacBorder,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                scope.launch {
                                    client.postAction(device, JSONObject().put("type", "app_activate").put("pid", app.pid))
                                    reload()
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.name, color = MacText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                if (app.isActive) "Active front window" else "Tap to switch",
                                color = if (app.isActive) MacAccent else MacSubtle,
                                fontSize = 11.sp
                            )
                        }
                        IconButton(onClick = {
                            scope.launch {
                                client.postAction(device, JSONObject().put("type", "app_quit").put("pid", app.pid))
                                reload()
                            }
                        }) {
                            Icon(Icons.Default.Close, "Quit app", tint = MacRed, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            if (filteredInstalled.isNotEmpty()) {
                item {
                    Text(
                        "APPLICATIONS (${filteredInstalled.size})",
                        color = MacSubtle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                items(filteredInstalled, key = { "inst-${it.path}" }) { app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MacSurface)
                            .border(1.dp, MacBorder, RoundedCornerShape(14.dp))
                            .clickable {
                                scope.launch {
                                    client.postAction(
                                        device,
                                        JSONObject().put("type", "app_launch").put("path", app.path)
                                    )
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(app.name, color = MacText, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.PlayArrow, "Launch", tint = MacAccent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

private data class TerminalEntry(val command: String, val stdout: String, val stderr: String, val exitCode: Int)

@Composable
fun TerminalTab(device: MacDevice, client: MacClient) {
    val scope = rememberCoroutineScope()
    var command by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    val history = remember { mutableStateListOf<TerminalEntry>() }

    fun execute(cmd: String) {
        val clean = cmd.trim()
        if (clean.isEmpty() || running) return
        command = ""
        running = true
        scope.launch {
            val out = client.execShell(device, clean)
            history.add(TerminalEntry(clean, out.stdout, out.stderr, out.exitCode))
            running = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MacBg)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Quick commands
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("uptime", "pmset -g", "df -h /", "ifconfig en0 | grep inet", "whoami && hostname").forEach { preset ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MacSurface)
                        .border(1.dp, MacBorder, RoundedCornerShape(10.dp))
                        .clickable { execute(preset) }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text(preset, color = MacAccent, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        // Output console
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF04060A))
                .border(1.dp, MacBorder, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (history.isEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Terminal, null, tint = MacSubtle, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Run zsh commands directly on ${device.name}.",
                            color = MacSubtle,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
            items(history) { item ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        "$ ${item.command}",
                        color = MacAccent,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    if (item.stdout.isNotBlank()) {
                        Text(
                            item.stdout.trimEnd(),
                            color = MacText,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    if (item.stderr.isNotBlank()) {
                        Text(
                            item.stderr.trimEnd(),
                            color = MacRed,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    if (item.exitCode != 0) {
                        Text(
                            "[exit ${item.exitCode}]",
                            color = MacAmber,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        // Command input
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = command,
                onValueChange = { command = it },
                placeholder = { Text("Enter macOS zsh command...", color = MacSubtle, fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MacText,
                    unfocusedTextColor = MacText,
                    focusedBorderColor = MacAccent,
                    unfocusedBorderColor = MacBorder,
                    cursorColor = MacAccent
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { execute(command) })
            )
            IconButton(onClick = { execute(command) }, enabled = !running) {
                if (running) {
                    CircularProgressIndicator(color = MacAccent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, "Run", tint = MacAccent)
                }
            }
        }
    }
}
