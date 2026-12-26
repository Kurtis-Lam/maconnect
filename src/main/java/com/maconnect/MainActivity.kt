package com.maconnect

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DesktopMac
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private enum class ControlTab(val label: String, val icon: ImageVector) {
    MACBOOK("MacBook", Icons.Default.LaptopMac),
    TRACKPAD("Trackpad", Icons.Default.TouchApp),
    CONTROLS("Controls", Icons.Default.Tune),
    APPS("Apps", Icons.Default.Apps),
    TERMINAL("Terminal", Icons.Default.Terminal)
}

class MainActivity : ComponentActivity() {
    private val incomingLink = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = MacAccent,
                    onPrimary = Color.Black,
                    background = MacBg,
                    surface = MacSurface,
                    onBackground = MacText,
                    onSurface = MacText
                )
            ) {
                UpdateGate(this) {
                    val link by incomingLink.collectAsState()
                    MaConnectApp(
                        incomingLink = link,
                        onConsumeIncomingLink = { incomingLink.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val data = intent?.dataString
        if (!data.isNullOrBlank() && data.startsWith("maconnect://", ignoreCase = true)) {
            incomingLink.value = data
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MaConnectApp(
    incomingLink: String? = null,
    onConsumeIncomingLink: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val store = remember { SavedMacStore(context) }
    val discovery = remember { MacDiscovery(context) }
    val client = remember { MacClient() }

    val savedDevices by store.devices.collectAsState()
    val discoveredDevices by discovery.discovered.collectAsState()
    val scanning by discovery.scanning.collectAsState()
    val connected by client.connected.collectAsState()
    val activeEndpoint by client.activeEndpoint.collectAsState()
    val connectionNote by client.connectionNote.collectAsState()

    var activeDevice by remember { mutableStateOf<MacDevice?>(null) }
    var activeTab by remember { mutableStateOf(ControlTab.MACBOOK) }
    var isFullScreen by remember { mutableStateOf(false) }
    var showKeyboardSheet by remember { mutableStateOf(false) }

    val view = LocalView.current
    DisposableEffect(isFullScreen) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isFullScreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            val w = (view.context as? Activity)?.window
            if (w != null && isFullScreen) {
                WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    var pairingTarget by remember { mutableStateOf<MacDevice?>(null) }
    var pairingPrefillPin by remember { mutableStateOf("") }
    var showManualDialog by remember { mutableStateOf(false) }
    var editingRemoteDevice by remember { mutableStateOf<MacDevice?>(null) }

    var wakeProgress by remember { mutableStateOf(WakeProgress()) }
    var homeWakeTargetId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(incomingLink) {
        val raw = incomingLink ?: return@LaunchedEffect
        val parsed = AddressParser.parsePairingLink(raw)
        onConsumeIncomingLink()
        if (parsed != null) {
            pairingPrefillPin = parsed.pin
            pairingTarget = parsed.device
        }
    }

    DisposableEffect(Unit) {
        discovery.start()
        onDispose {
            discovery.stop()
            client.disconnect()
        }
    }

    // Whenever a discovered Mac matches a saved Mac, update its local LAN IP/MAC/broadcast seamlessly
    // without touching any saved remote address.
    LaunchedEffect(discoveredDevices) {
        discoveredDevices.forEach { d ->
            val match = savedDevices.find {
                it.id == d.id || (it.primaryMac.isNotEmpty() && it.primaryMac.equals(d.primaryMac, ignoreCase = true))
            }
            if (match != null && (match.host != d.host || match.broadcast != d.broadcast || match.macs != d.macs)) {
                store.save(match.copy(host = d.host, port = d.port, macs = (d.macs + match.macs).distinct(), broadcast = d.broadcast, name = d.name))
            }
        }
    }

    fun openDevice(dev: MacDevice) {
        if (!dev.isPaired) {
            pairingPrefillPin = ""
            pairingTarget = dev
            return
        }
        activeDevice = dev
        wakeProgress = WakeProgress()
        scope.launch {
            client.connectSmart(dev)
            client.refreshStatus(dev)?.let { s ->
                val updatedLanHost = if (s.ip.isNotBlank() && AddressParser.isPrivateLanHost(s.ip)) s.ip else dev.host
                val updated = dev.copy(
                    name = s.hostname.ifBlank { dev.name },
                    host = updatedLanHost,
                    broadcast = s.broadcast.ifBlank { dev.broadcast },
                    macs = (s.macs + dev.macs).distinct()
                )
                store.save(updated)
                activeDevice = updated
            }
        }
    }

    fun triggerWake(dev: MacDevice, autoConnectAfter: Boolean) {
        homeWakeTargetId = dev.id
        scope.launch {
            val woke = WakeOnLan.wakeMac(dev, client) { progress ->
                wakeProgress = progress
            }
            if (woke && autoConnectAfter && dev.isPaired) {
                delay(400)
                if (activeDevice?.id == dev.id) {
                    client.connectSmart(dev)
                    client.refreshStatus(dev)
                }
            }
        }
    }

    val current = activeDevice
    if (current == null) {
        HomeDevicesScreen(
            saved = savedDevices,
            discovered = discoveredDevices,
            scanning = scanning,
            wakeTargetId = homeWakeTargetId,
            wakeProgress = wakeProgress,
            onRefreshDiscovery = { discovery.start() },
            onManualAdd = { showManualDialog = true },
            onSelectDevice = { openDevice(it) },
            onWakeDevice = { triggerWake(it, autoConnectAfter = false) },
            onEditRemote = { editingRemoteDevice = it },
            onForgetDevice = { store.remove(it.id) }
        )
    } else {
        BackHandler {
            if (isFullScreen) {
                isFullScreen = false
            } else {
                client.disconnect()
                activeDevice = null
            }
        }

        Scaffold(
            containerColor = MacBg,
            topBar = {
                if (!isFullScreen) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MacSurface)
                            .statusBarsPadding()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                isFullScreen = false
                                client.disconnect()
                                activeDevice = null
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MacText)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(current.name, color = MacText, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (connected) MacGreen else MacAmber)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    val ep = activeEndpoint
                                    val routeText = if (connected && ep != null) {
                                        val mode = if (ep.isRemote) {
                                            if (ep.useTls) "Remote HTTPS" else "Remote"
                                        } else {
                                            "Wi-Fi"
                                        }
                                        "$mode • ${ep.displayLabel}"
                                    } else {
                                        connectionNote
                                    }
                                    Text(
                                        routeText,
                                        color = MacSubtle,
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                            IconButton(onClick = { triggerWake(current, autoConnectAfter = true) }) {
                                Icon(Icons.Default.Bolt, "Wake Mac", tint = MacAccent)
                            }
                            IconButton(onClick = { showKeyboardSheet = true }) {
                                Icon(Icons.Default.Keyboard, "Phone Keyboard", tint = MacText)
                            }
                        }
                        if (!connected && wakeProgress.message.isNotEmpty()) {
                            Text(
                                wakeProgress.message,
                                color = if (wakeProgress.phase == WakePhase.AWAKE) MacGreen else MacAccent,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                            )
                        }
                    }
                }
            },
            bottomBar = {
                if (!isFullScreen) {
                    NavigationBar(
                        containerColor = MacSurface,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        ControlTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = {
                                    activeTab = tab
                                    if (tab != ControlTab.MACBOOK) isFullScreen = false
                                },
                                icon = { Icon(tab.icon, tab.label) },
                                label = { Text(tab.label, fontSize = 10.sp, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MacAccent,
                                    selectedTextColor = MacAccent,
                                    unselectedIconColor = MacSubtle,
                                    unselectedTextColor = MacSubtle,
                                    indicatorColor = MacSurfaceAlt
                                )
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                when (activeTab) {
                    ControlTab.MACBOOK -> MacBookWorkspaceTab(
                        device = current,
                        client = client,
                        isFullScreen = isFullScreen,
                        onSetFullScreen = { isFullScreen = it },
                        onOpenKeyboardSheet = { showKeyboardSheet = true },
                        onWakeClick = { triggerWake(current, autoConnectAfter = true) }
                    )
                    ControlTab.TRACKPAD -> TrackpadControlTab(
                        client = client,
                        onOpenKeyboard = { showKeyboardSheet = true }
                    )
                    ControlTab.CONTROLS -> ControlsTab(
                        device = current,
                        client = client,
                        wakeProgress = wakeProgress,
                        onWakeClick = { triggerWake(current, autoConnectAfter = true) }
                    )
                    ControlTab.APPS -> AppsTab(device = current, client = client)
                    ControlTab.TERMINAL -> TerminalTab(device = current, client = client)
                }
            }
        }

        if (showKeyboardSheet) {
            ModalBottomSheet(
                onDismissRequest = { showKeyboardSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MacSurface
            ) {
                PhoneKeyboardInputPanel(
                    device = current,
                    client = client,
                    autoFocus = true,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // Pairing Key Dialog
    pairingTarget?.let { target ->
        PairingDialog(
            device = target,
            initialPin = pairingPrefillPin,
            client = client,
            onDismiss = {
                pairingTarget = null
                pairingPrefillPin = ""
            },
            onPaired = { paired ->
                store.save(paired)
                pairingTarget = null
                pairingPrefillPin = ""
                openDevice(paired)
            }
        )
    }

    // Link Mac Dialog (Local Wi-Fi, Tailscale, DDNS, or Pasted Link)
    if (showManualDialog) {
        ManualConnectDialog(
            client = client,
            onDismiss = { showManualDialog = false },
            onFound = { dev, pin ->
                showManualDialog = false
                pairingPrefillPin = pin
                pairingTarget = dev
            }
        )
    }

    // Edit Remote Access Dialog for already-paired Macs
    editingRemoteDevice?.let { target ->
        EditRemoteDialog(
            device = target,
            client = client,
            onDismiss = { editingRemoteDevice = null },
            onSave = { updated ->
                store.save(updated, replaceRemote = true)
                editingRemoteDevice = null
            }
        )
    }
}

@Composable
private fun HomeDevicesScreen(
    saved: List<MacDevice>,
    discovered: List<MacDevice>,
    scanning: Boolean,
    wakeTargetId: String?,
    wakeProgress: WakeProgress,
    onRefreshDiscovery: () -> Unit,
    onManualAdd: () -> Unit,
    onSelectDevice: (MacDevice) -> Unit,
    onWakeDevice: (MacDevice) -> Unit,
    onEditRemote: (MacDevice) -> Unit,
    onForgetDevice: (MacDevice) -> Unit
) {
    val context = LocalContext.current
    val version = remember { AppUpdater.currentVersion(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MacBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("MAConnect", color = MacText, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text("Remote Control & Wake-on-LAN • v$version", color = MacSubtle, fontSize = 12.sp)
            }
            Row {
                IconButton(onClick = onRefreshDiscovery) {
                    Icon(Icons.Default.Refresh, "Scan Wi-Fi", tint = MacAccent)
                }
                IconButton(onClick = onManualAdd) {
                    Icon(Icons.Default.Add, "Manual IP", tint = MacText)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (saved.isNotEmpty()) {
                item {
                    Text("MY MACS", color = MacSubtle, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                items(saved, key = { "saved-${it.id}" }) { dev ->
                    val isOnline = discovered.any {
                        it.id == dev.id || (it.host == dev.host && it.port == dev.port)
                    }
                    val thisWaking = wakeTargetId == dev.id &&
                        (wakeProgress.phase == WakePhase.SENDING_WOL || wakeProgress.phase == WakePhase.WAKING_DISPLAY)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MacSurface)
                            .border(1.dp, if (isOnline) MacAccent.copy(alpha = 0.5f) else MacBorder, RoundedCornerShape(18.dp))
                            .clickable { onSelectDevice(dev) }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.DesktopMac, null, tint = if (isOnline) MacAccent else MacSubtle, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.name, color = MacText, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                val lanLine = if (dev.host.isNotBlank()) "Wi-Fi: ${dev.host}:${dev.port}" else ""
                                val remoteLine = if (dev.hasRemote) "Remote: ${dev.remoteDisplay}" else ""
                                if (lanLine.isNotEmpty()) {
                                    Text(
                                        lanLine,
                                        color = MacSubtle,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Text(
                                    if (remoteLine.isNotEmpty()) remoteLine else "No remote link yet — tap globe to add",
                                    color = if (remoteLine.isNotEmpty()) MacGreen else MacSubtle.copy(alpha = 0.75f),
                                    fontSize = 11.sp,
                                    fontFamily = if (remoteLine.isNotEmpty()) FontFamily.Monospace else FontFamily.Default
                                )
                            }
                            IconButton(onClick = { onEditRemote(dev) }) {
                                Icon(
                                    Icons.Default.Public,
                                    "Remote Access",
                                    tint = if (dev.hasRemote) MacGreen else MacAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(onClick = { onForgetDevice(dev) }) {
                                Icon(Icons.Default.Delete, "Forget", tint = MacSubtle, modifier = Modifier.size(18.dp))
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { onWakeDevice(dev) },
                                enabled = !thisWaking,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = MacAccent, contentColor = Color.Black),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (thisWaking) {
                                    CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                } else {
                                    Icon(Icons.Default.Bolt, null, Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(4.dp))
                                Text(if (thisWaking) "Waking..." else "Wake Mac", fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = { onSelectDevice(dev) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(if (isOnline) "Control Now" else "Open", color = MacText)
                            }
                        }

                        if (wakeTargetId == dev.id && wakeProgress.message.isNotEmpty()) {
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
            }

            // Discovered unpaired Macs
            val unpaired = discovered.filter { d ->
                saved.none { s -> s.id == d.id || (s.host == d.host && s.port == d.port) }
            }

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    Text("NEARBY ON WI-FI", color = MacSubtle, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    if (scanning) {
                        CircularProgressIndicator(color = MacAccent, strokeWidth = 1.5.dp, modifier = Modifier.size(12.dp))
                    }
                }
            }

            if (unpaired.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MacSurface)
                            .border(1.dp, MacBorder, RoundedCornerShape(16.dp))
                            .padding(18.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                if (saved.isEmpty()) "Looking for MAConnect on your Mac..." else "All nearby Macs are paired.",
                                color = MacText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                "Same Wi-Fi Macs appear here automatically. On mobile data or another Wi-Fi? Tap + above to link with Tailscale, DDNS (e.g. lea.familyds.com:1022), or a pasted Mac link.",
                                color = MacSubtle,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            } else {
                items(unpaired, key = { "disc-${it.id}" }) { dev ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MacSurface)
                            .border(1.dp, MacAccent.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                            .clickable { onSelectDevice(dev) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.DesktopMac, null, tint = MacAccent, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name, color = MacText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text("${dev.host}:${dev.port}", color = MacSubtle, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                        Text("Pair", color = MacAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PairingDialog(
    device: MacDevice,
    initialPin: String = "",
    client: MacClient,
    onDismiss: () -> Unit,
    onPaired: (MacDevice) -> Unit
) {
    val scope = rememberCoroutineScope()
    var pin by remember(initialPin) { mutableStateOf(initialPin) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submitPair() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val (res, usedEp) = client.pairSmart(device, pin)
            busy = false
            if (res.ok && res.token.isNotEmpty()) {
                val mergedMacs = (res.macs + device.macs).map { it.lowercase() }.distinct()
                val lanHost = if (res.ip.isNotBlank() && AddressParser.isPrivateLanHost(res.ip)) res.ip else device.host
                val lanPort = if (lanHost.isNotBlank()) res.port else device.port
                val serverRemote = AddressParser.parseEndpoint(res.remoteAddress)
                val finalRemoteHost = when {
                    device.remoteHost.isNotBlank() -> device.remoteHost
                    usedEp.isRemote -> usedEp.host
                    serverRemote != null -> serverRemote.host
                    else -> ""
                }
                val finalRemotePort = when {
                    device.remoteHost.isNotBlank() -> device.effectiveRemotePort
                    usedEp.isRemote -> usedEp.port
                    serverRemote != null -> serverRemote.port
                    else -> 0
                }
                val finalRemoteTls = when {
                    device.remoteHost.isNotBlank() -> device.remoteUseTls
                    usedEp.isRemote -> usedEp.useTls
                    serverRemote != null -> serverRemote.useTls
                    else -> false
                }
                onPaired(
                    device.copy(
                        id = mergedMacs.firstOrNull() ?: device.id,
                        name = res.hostname.ifBlank { device.name },
                        host = lanHost,
                        port = lanPort,
                        remoteHost = finalRemoteHost,
                        remotePort = finalRemotePort,
                        remoteUseTls = finalRemoteTls,
                        broadcast = res.broadcast.ifBlank { device.broadcast },
                        macs = mergedMacs,
                        token = res.token,
                        online = true
                    )
                )
            } else {
                error = res.error.ifBlank { "Pairing failed" }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MacSurface,
        titleContentColor = MacText,
        textContentColor = MacSubtle,
        title = { Text("Pair with ${device.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Enter the 6-digit Pairing Key shown in MAConnect's menu bar on your Mac (keys expire after 24 hours).",
                    fontSize = 13.sp
                )
                if (device.hasRemote) {
                    Text(
                        "Remote link: ${device.remoteDisplay}",
                        color = MacGreen,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 8) pin = it },
                    label = { Text("6-digit Pairing Key") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MacText,
                        unfocusedTextColor = MacText,
                        focusedBorderColor = MacAccent,
                        unfocusedBorderColor = MacBorder
                    )
                )
                error?.let { Text(it, color = MacRed, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = { submitPair() }
            ) {
                Text(if (busy) "Pairing..." else "Pair", color = MacAccent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = MacSubtle) }
        }
    )
}

@Composable
private fun ManualConnectDialog(
    client: MacClient,
    onDismiss: () -> Unit,
    onFound: (MacDevice, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var addressInput by remember { mutableStateOf("") }
    var useHttps by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun handleInputChange(next: String) {
        addressInput = next
        val lower = next.trim().lowercase()
        if (lower.startsWith("https://") || lower.startsWith("wss://")) {
            useHttps = true
        } else if (lower.startsWith("http://") || lower.startsWith("ws://")) {
            useHttps = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MacSurface,
        titleContentColor = MacText,
        textContentColor = MacSubtle,
        title = { Text("Link a Mac") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Works on same Wi-Fi, mobile data, or different Wi-Fi. Paste a Pairing Link from your Mac, or enter a Tailscale IP / DDNS address:",
                    fontSize = 12.sp
                )
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                        if (clip.isBlank()) {
                            error = "Clipboard is empty"
                        } else {
                            error = null
                            val parsedLink = AddressParser.parsePairingLink(clip)
                            if (parsedLink != null) {
                                onFound(parsedLink.device, parsedLink.pin)
                            } else {
                                handleInputChange(clip)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.ContentPaste, null, tint = MacAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Paste Pairing Link from Mac", color = MacAccent, fontSize = 13.sp)
                }

                OutlinedTextField(
                    value = addressInput,
                    onValueChange = { handleInputChange(it) },
                    label = { Text("Address or Pairing Link") },
                    placeholder = { Text("lea.familyds.com:1022 or 100.x.y.z:8765", fontSize = 12.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MacText,
                        unfocusedTextColor = MacText,
                        focusedBorderColor = MacAccent,
                        unfocusedBorderColor = MacBorder
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Use HTTPS / WSS", color = MacText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("Turn ON only if using a Reverse Proxy with SSL", color = MacSubtle, fontSize = 11.sp)
                    }
                    Switch(
                        checked = useHttps,
                        onCheckedChange = { useHttps = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = MacAccent)
                    )
                }

                error?.let { Text(it, color = MacRed, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && addressInput.isNotBlank(),
                onClick = {
                    val trimmed = addressInput.trim()
                    val parsedLink = AddressParser.parsePairingLink(trimmed)
                    if (parsedLink != null) {
                        onFound(parsedLink.device, parsedLink.pin)
                        return@TextButton
                    }
                    val ep = AddressParser.parseEndpoint(trimmed, defaultPort = 8765, forceTls = useHttps)
                    if (ep == null) {
                        error = "Enter a valid host:port (e.g. lea.familyds.com:1022)"
                        return@TextButton
                    }
                    busy = true
                    error = null
                    scope.launch {
                        val info = client.fetchInfo(ep)
                        busy = false
                        val device = info ?: MacDevice(
                            id = "${ep.host}:${ep.port}",
                            name = ep.host,
                            host = if (ep.isRemote) "" else ep.host,
                            port = if (ep.isRemote) 8765 else ep.port,
                            remoteHost = if (ep.isRemote) ep.host else "",
                            remotePort = if (ep.isRemote) ep.port else 0,
                            remoteUseTls = ep.useTls
                        )
                        onFound(device, "")
                    }
                }
            ) {
                Text(if (busy) "Checking..." else "Next", color = MacAccent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = MacSubtle) }
        }
    )
}

@Composable
private fun EditRemoteDialog(
    device: MacDevice,
    client: MacClient,
    onDismiss: () -> Unit,
    onSave: (MacDevice) -> Unit
) {
    val scope = rememberCoroutineScope()
    var remoteInput by remember {
        mutableStateOf(
            if (device.hasRemote) "${device.remoteHost}:${device.effectiveRemotePort}" else ""
        )
    }
    var useHttps by remember { mutableStateOf(device.remoteUseTls) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MacSurface,
        titleContentColor = MacText,
        textContentColor = MacSubtle,
        title = { Text("Remote Access • ${device.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Add a Tailscale IP (100.x.y.z:8765) or DDNS port-forward (e.g. lea.familyds.com:1022). MAConnect uses Wi-Fi when at home and switches to Remote automatically on mobile data.",
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = remoteInput,
                    onValueChange = { next ->
                        remoteInput = next
                        testResult = null
                        val lower = next.trim().lowercase()
                        if (lower.startsWith("https://") || lower.startsWith("wss://")) useHttps = true
                        else if (lower.startsWith("http://") || lower.startsWith("ws://")) useHttps = false
                    },
                    label = { Text("Remote Address (host:port)") },
                    placeholder = { Text("lea.familyds.com:1022", fontSize = 12.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MacText,
                        unfocusedTextColor = MacText,
                        focusedBorderColor = MacAccent,
                        unfocusedBorderColor = MacBorder
                    )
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
                OutlinedButton(
                    enabled = !testing && remoteInput.isNotBlank(),
                    onClick = {
                        val ep = AddressParser.parseEndpoint(remoteInput, defaultPort = 8765, forceTls = useHttps)
                        if (ep == null) {
                            testResult = false to "Invalid address format"
                            return@OutlinedButton
                        }
                        testing = true
                        testResult = null
                        scope.launch {
                            val ok = client.probeEndpoint(ep)
                            testing = false
                            testResult = if (ok) {
                                true to "Connected! ${ep.displayLabel} is reachable."
                            } else {
                                false to "Could not reach ${ep.displayLabel}. Check Mac, port forward, or Tailscale."
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (testing) "Testing..." else "Test Remote Connection", color = MacAccent)
                }
                testResult?.let { (ok, msg) ->
                    Text(msg, color = if (ok) MacGreen else MacRed, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = remoteInput.trim()
                    if (trimmed.isEmpty()) {
                        onSave(device.copy(remoteHost = "", remotePort = 0, remoteUseTls = false))
                    } else {
                        val ep = AddressParser.parseEndpoint(trimmed, defaultPort = 8765, forceTls = useHttps)
                        if (ep != null) {
                            onSave(
                                device.copy(
                                    remoteHost = ep.host,
                                    remotePort = ep.port,
                                    remoteUseTls = ep.useTls
                                )
                            )
                        } else {
                            testResult = false to "Invalid address format"
                        }
                    }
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
