package com.maconnect

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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

enum class StreamPreset(val label: String, val fps: Int, val quality: Double, val maxWidth: Int) {
    SMOOTH("Smooth", 24, 0.44, 1024),
    BALANCED("Balanced", 18, 0.54, 1280),
    SHARP("Sharp", 12, 0.72, 1680)
}

@Composable
fun ScreenCanvasPanel(
    device: MacDevice,
    client: MacClient,
    isFullScreen: Boolean,
    onToggleFullScreen: () -> Unit,
    onOpenKeyboard: () -> Unit,
    onWakeClick: () -> Unit,
    modifier: Modifier = Modifier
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

    Box(
        modifier = modifier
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
                modifier = Modifier.padding(16.dp)
            ) {
                Icon(Icons.Default.DesktopMac, null, tint = MacSubtle, modifier = Modifier.size(38.dp))
                Spacer(Modifier.height(6.dp))
                Text("${device.name} is asleep or offline", color = MacText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onWakeClick,
                    colors = ButtonDefaults.buttonColors(containerColor = MacAccent, contentColor = Color.Black),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Bolt, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Wake Mac", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        } else if (currentFrame == null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                CircularProgressIndicator(color = MacAccent, modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (status?.screenRecordingGranted == false)
                        "Grant Screen Recording in MAConnect on your Mac"
                    else
                        "Connecting to Mac screen...",
                    color = if (status?.screenRecordingGranted == false) MacAmber else MacSubtle,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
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

        // Subtle floating HUD controls on top-right of screen (Quality, Display, Drag, Zoom reset, Fullscreen)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.62f))
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Quality pill
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        val vals = StreamPreset.entries
                        preset = vals[(preset.ordinal + 1) % vals.size]
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Text(preset.label, color = MacAccent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }

            // Multi-display switcher
            val displayCount = status?.displays?.size ?: 1
            if (displayCount > 1) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { displayIndex = (displayIndex + 1) % displayCount }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text("D${displayIndex + 1}", color = MacText, fontSize = 10.sp)
                }
            }

            // Drag mode toggle
            IconButton(onClick = { dragMode = !dragMode }, modifier = Modifier.size(28.dp)) {
                Icon(
                    if (dragMode) Icons.Default.Mouse else Icons.Default.PanTool,
                    "Toggle drag mode",
                    tint = if (dragMode) MacAccent else MacSubtle,
                    modifier = Modifier.size(15.dp)
                )
            }

            if (zoom > 1.05f) {
                IconButton(
                    onClick = {
                        zoom = 1f
                        panOffset = Offset.Zero
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.ZoomOutMap, "Reset zoom", tint = MacText, modifier = Modifier.size(15.dp))
                }
            }

            if (isFullScreen) {
                IconButton(onClick = onOpenKeyboard, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Keyboard, "Phone keyboard", tint = MacText, modifier = Modifier.size(16.dp))
                }
            }

            IconButton(
                onClick = {
                    if (connected) client.startStream(displayIndex, preset.fps, preset.quality, preset.maxWidth)
                },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Default.Refresh, "Refresh stream", tint = MacSubtle, modifier = Modifier.size(15.dp))
            }

            // Full Screen / Exit Full Screen button
            Surface(
                color = if (isFullScreen) MacAccent else MacSurfaceAlt,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.clickable(onClick = onToggleFullScreen)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (isFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = if (isFullScreen) "Exit Full Screen" else "Full Screen",
                        tint = if (isFullScreen) Color.Black else MacAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    if (isFullScreen) {
                        Spacer(Modifier.width(3.dp))
                        Text("Exit", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
