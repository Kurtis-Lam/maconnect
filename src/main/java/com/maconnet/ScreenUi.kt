package com.maconnet

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DesktopMac
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.hypot

private enum class StreamPreset(val label: String, val fps: Int, val quality: Double, val maxWidth: Int) {
    SMOOTH("Smooth", 24, 0.44, 1024),
    BALANCED("Balanced", 18, 0.54, 1280),
    SHARP("Sharp", 12, 0.72, 1680)
}

@Composable
fun ScreenControlTab(
    device: MacDevice,
    client: MacClient,
    onOpenKeyboard: () -> Unit,
    onWakeClick: () -> Unit
) {
    val connected by client.connected.collectAsState()
    val frame by client.screenFrame.collectAsState()
    val status by client.status.collectAsState()

    var preset by remember { mutableStateOf(StreamPreset.BALANCED) }
    var displayIndex by remember { mutableIntStateOf(0) }
    var dragMode by remember { mutableStateOf(false) }

    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(connected, displayIndex, preset) {
        if (connected) {
            client.startStream(
                display = displayIndex,
                fps = preset.fps,
                quality = preset.quality,
                maxWidth = preset.maxWidth
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            client.stopStream()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MacBg)
    ) {
        // Control Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MacSurface)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Quality Preset Toggle
            FilterChip(
                selected = true,
                onClick = {
                    val values = StreamPreset.entries
                    preset = values[(preset.ordinal + 1) % values.size]
                },
                label = { Text(preset.label, fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MacSurfaceAlt,
                    selectedLabelColor = MacAccent
                )
            )

            // Display switcher if multi-monitor
            val displayCount = status?.displays?.size ?: 1
            if (displayCount > 1) {
                FilterChip(
                    selected = false,
                    onClick = { displayIndex = (displayIndex + 1) % displayCount },
                    label = { Text("Disp ${displayIndex + 1}", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.DesktopMac, null, Modifier.size(14.dp)) }
                )
            }

            // Drag vs Pan/Zoom toggle
            FilterChip(
                selected = dragMode,
                onClick = { dragMode = !dragMode },
                label = { Text(if (dragMode) "Drag" else "Touch", fontSize = 12.sp) },
                leadingIcon = {
                    Icon(
                        if (dragMode) Icons.Default.Mouse else Icons.Default.PanTool,
                        null,
                        Modifier.size(14.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MacAccent.copy(alpha = 0.22f),
                    selectedLabelColor = MacAccent,
                    selectedLeadingIconColor = MacAccent
                )
            )

            Spacer(Modifier.weight(1f))

            if (zoom > 1.05f) {
                IconButton(
                    onClick = {
                        zoom = 1f
                        panOffset = Offset.Zero
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Default.ZoomOutMap, "Reset zoom", tint = MacText, modifier = Modifier.size(18.dp))
                }
            }

            IconButton(
                onClick = {
                    if (connected) {
                        client.startStream(displayIndex, preset.fps, preset.quality, preset.maxWidth)
                    }
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Default.Refresh, "Refresh stream", tint = MacSubtle, modifier = Modifier.size(18.dp))
            }

            IconButton(onClick = onOpenKeyboard, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Keyboard, "Keyboard", tint = MacAccent, modifier = Modifier.size(20.dp))
            }
        }

        // Permission warning banner if Mac lacks Screen Recording
        if (connected && status?.screenRecordingGranted == false) {
            Surface(
                color = MacAmber.copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    "Grant Screen Recording permission in MaConnect on your Mac to view the live screen.",
                    color = MacAmber,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // Main Screen Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black)
                .onSizeChanged { containerSize = it }
                .pointerInput(frame?.width, frame?.height, displayIndex, dragMode) {
                    var lastTapTime = 0L
                    var lastTapPos = Offset.Zero

                    fun mapTouchToNormalized(pos: Offset): Pair<Float, Float>? {
                        val f = frame ?: return null
                        if (containerSize.width == 0 || containerSize.height == 0) return null
                        val cw = containerSize.width.toFloat()
                        val ch = containerSize.height.toFloat()
                        val imgAspect = f.width.toFloat() / f.height.toFloat().coerceAtLeast(1f)
                        val boxAspect = cw / ch

                        val baseW: Float
                        val baseH: Float
                        if (boxAspect > imgAspect) {
                            baseH = ch
                            baseW = ch * imgAspect
                        } else {
                            baseW = cw
                            baseH = cw / imgAspect
                        }

                        // Undo graphicsLayer scale + translation centered at (cw/2, ch/2)
                        val unshiftedX = (pos.x - cw / 2f - panOffset.x) / zoom + cw / 2f
                        val unshiftedY = (pos.y - ch / 2f - panOffset.y) / zoom + ch / 2f
                        val left = (cw - baseW) / 2f
                        val top = (ch - baseH) / 2f

                        val nx = ((unshiftedX - left) / baseW).coerceIn(0f, 1f)
                        val ny = ((unshiftedY - top) / baseH).coerceIn(0f, 1f)
                        return nx to ny
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downTime = System.currentTimeMillis()
                        val downPos = down.position
                        var moved = 0f
                        var multiTouch = false
                        var dragStarted = false
                        var longPressed = false

                        if (dragMode) {
                            mapTouchToNormalized(downPos)?.let { (nx, ny) ->
                                client.sendMouseButton("left", "down", nx, ny, displayIndex)
                                dragStarted = true
                            }
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                multiTouch = true
                                if (dragStarted) {
                                    client.sendMouseButton("left", "up", display = displayIndex)
                                    dragStarted = false
                                }
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (abs(zoomChange - 1f) > 0.01f || zoom > 1.02f) {
                                    val newZoom = (zoom * zoomChange).coerceIn(1f, 4f)
                                    zoom = newZoom
                                    if (newZoom <= 1.01f) {
                                        panOffset = Offset.Zero
                                    } else {
                                        val maxPanX = containerSize.width * (newZoom - 1f) / 2f
                                        val maxPanY = containerSize.height * (newZoom - 1f) / 2f
                                        panOffset = Offset(
                                            (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                            (panOffset.y + panChange.y).coerceIn(-maxPanY, maxPanY)
                                        )
                                    }
                                } else {
                                    // Two-finger scroll on Mac when at 1x zoom
                                    client.sendScroll(panChange.x * 1.6f, panChange.y * 1.6f)
                                }
                                event.changes.forEach { it.consume() }
                            } else {
                                val change = pressed.first()
                                val delta = change.position - change.previousPosition
                                moved += hypot(delta.x, delta.y)

                                if (dragStarted) {
                                    mapTouchToNormalized(change.position)?.let { (nx, ny) ->
                                        client.sendMouseAbsolute(nx, ny, displayIndex)
                                    }
                                    change.consume()
                                } else if (zoom > 1.02f && moved > 14f) {
                                    val maxPanX = containerSize.width * (zoom - 1f) / 2f
                                    val maxPanY = containerSize.height * (zoom - 1f) / 2f
                                    panOffset = Offset(
                                        (panOffset.x + delta.x).coerceIn(-maxPanX, maxPanX),
                                        (panOffset.y + delta.y).coerceIn(-maxPanY, maxPanY)
                                    )
                                    change.consume()
                                } else if (!longPressed && moved < 16f && System.currentTimeMillis() - downTime > 480L) {
                                    longPressed = true
                                    mapTouchToNormalized(downPos)?.let { (nx, ny) ->
                                        client.sendMouseButton("right", "click", nx, ny, displayIndex)
                                    }
                                }
                            }
                        }

                        if (dragStarted) {
                            client.sendMouseButton("left", "up", display = displayIndex)
                        } else if (!multiTouch && !longPressed && moved < 18f) {
                            val now = System.currentTimeMillis()
                            mapTouchToNormalized(downPos)?.let { (nx, ny) ->
                                val isDouble = (now - lastTapTime < 300L) &&
                                    hypot(downPos.x - lastTapPos.x, downPos.y - lastTapPos.y) < 48f
                                if (isDouble) {
                                    client.sendMouseButton("left", "double", nx, ny, displayIndex)
                                    lastTapTime = 0L
                                } else {
                                    client.sendMouseButton("left", "click", nx, ny, displayIndex)
                                    lastTapTime = now
                                    lastTapPos = downPos
                                }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val currentFrame = frame
            if (!connected) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(28.dp)
                ) {
                    Icon(Icons.Default.DesktopMac, null, tint = MacSubtle, modifier = Modifier.size(52.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("${device.name} is offline or asleep", color = MacText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Tap Wake Mac to send Wake-on-LAN Magic Packets and turn on the display.",
                        color = MacSubtle,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = onWakeClick,
                        colors = ButtonDefaults.buttonColors(containerColor = MacAccent, contentColor = Color.Black)
                    ) {
                        Icon(Icons.Default.Bolt, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Wake Mac", fontWeight = FontWeight.Bold)
                    }
                }
            } else if (currentFrame == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = MacAccent, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Waiting for Mac screen stream...", color = MacSubtle, fontSize = 13.sp)
                }
            } else {
                Image(
                    bitmap = currentFrame.bitmap.asImageBitmap(),
                    contentDescription = "Mac Screen",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = zoom,
                            scaleY = zoom,
                            translationX = panOffset.x,
                            translationY = panOffset.y
                        )
                )
            }
        }

        // Bottom quick-action hint strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MacSurface)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Tap: Click • Hold: Right-Click • Pinch: Zoom • 2-Finger: Scroll",
                color = MacSubtle,
                fontSize = 11.sp
            )
            Text(
                frame?.let { "${it.width}×${it.height}" } ?: "",
                color = MacSubtle,
                fontSize = 11.sp
            )
        }
    }
}
