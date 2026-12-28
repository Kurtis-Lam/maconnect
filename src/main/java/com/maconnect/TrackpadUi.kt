package com.maconnect

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/**
 * Reusable MacBook Force-Touch-style multi-touch trackpad:
 * - 1-finger move: smooth relative pointer with acceleration
 * - 1-finger tap / press: Left click
 * - 2-finger tap / click: Right click
 * - 2-finger drag: Smooth macOS pixel scroll (vertical & horizontal)
 * - 3/4-finger swipe left/right: Switch macOS Desktops / Spaces (Ctrl+Left / Ctrl+Right)
 * - 3/4-finger swipe up/down: Mission Control / App Exposé (Ctrl+Up / Ctrl+Down)
 * - Floating Drag toggle button for click-and-drag without dedicated click buttons
 */
@Composable
fun TrackpadSurface(
    client: MacClient,
    sensitivity: Float = 1.35f,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val tapSlopPx = remember(density) { with(density) { 12.dp.toPx() } }
    val swipeThresholdPx = remember(density) { with(density) { 28.dp.toPx() } }

    var dragLocked by remember { mutableStateOf(false) }
    var gestureLabel by remember {
        mutableStateOf(
            if (compact) "2-finger scroll/right-click • 3/4-finger swipe Spaces"
            else "Tap or press to click • 2-finger scroll/right-click • 3/4-finger swipe Spaces"
        )
    }

    val shape = RoundedCornerShape(if (compact) 14.dp else 22.dp)

    Box(
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(MacSurface)
                .border(
                    width = if (dragLocked) 1.5.dp else 1.dp,
                    color = if (dragLocked) MacAccent else MacBorder,
                    shape = shape
                )
                .pointerInput(sensitivity, tapSlopPx, swipeThresholdPx) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        val startTime = System.currentTimeMillis()
                        var maxPointers = 1
                        var totalTravel = 0f
                        var twoFingerStartTime = 0L
                        var multiFingerDx = 0f
                        var multiFingerDy = 0f
                        var swipeFired = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val active = event.changes.filter { it.pressed }
                            if (active.isEmpty()) break

                            val now = System.currentTimeMillis()
                            val prevMaxPointers = maxPointers
                            if (active.size > maxPointers) {
                                maxPointers = active.size
                                if (active.size == 2 && twoFingerStartTime == 0L) {
                                    twoFingerStartTime = now
                                }
                                if (prevMaxPointers < 3 && maxPointers >= 3) {
                                    multiFingerDx = 0f
                                    multiFingerDy = 0f
                                }
                            }

                            val moving = active.filter { it.previousPressed }
                            if (moving.isEmpty()) {
                                active.forEach { it.consume() }
                                continue
                            }

                            when {
                                maxPointers == 1 && active.size == 1 -> {
                                    val c = moving[0]
                                    val dx = c.position.x - c.previousPosition.x
                                    val dy = c.position.y - c.previousPosition.y
                                    val dist = hypot(dx, dy)
                                    totalTravel += dist
                                    if (dist > 0.25f) {
                                        val accel = (1f + (dist / 22f).pow(1.15f)).coerceAtMost(2.8f)
                                        client.sendMouseMove(dx * sensitivity * accel, dy * sensitivity * accel)
                                    }
                                    c.consume()
                                }

                                maxPointers == 2 && active.size == 2 -> {
                                    var avgDx = 0f
                                    var avgDy = 0f
                                    moving.forEach {
                                        avgDx += it.position.x - it.previousPosition.x
                                        avgDy += it.position.y - it.previousPosition.y
                                    }
                                    avgDx /= moving.size
                                    avgDy /= moving.size
                                    val dist = hypot(avgDx, avgDy)
                                    totalTravel += dist
                                    // Brief grace window so landing fingers 3 & 4 don't trigger accidental scroll.
                                    if (now - twoFingerStartTime > 75L && dist > 0.6f) {
                                        client.sendScroll(avgDx * 1.7f, avgDy * 1.7f)
                                    }
                                    active.forEach { it.consume() }
                                }

                                maxPointers >= 3 -> {
                                    var avgDx = 0f
                                    var avgDy = 0f
                                    moving.forEach {
                                        avgDx += it.position.x - it.previousPosition.x
                                        avgDy += it.position.y - it.previousPosition.y
                                    }
                                    avgDx /= moving.size
                                    avgDy /= moving.size
                                    multiFingerDx += avgDx
                                    multiFingerDy += avgDy
                                    totalTravel += hypot(avgDx, avgDy)

                                    if (!swipeFired && hypot(multiFingerDx, multiFingerDy) > swipeThresholdPx) {
                                        swipeFired = true
                                        if (abs(multiFingerDx) > abs(multiFingerDy)) {
                                            if (multiFingerDx > 0) {
                                                client.sendGesture("space_left")
                                                gestureLabel = "Desktop ←"
                                            } else {
                                                client.sendGesture("space_right")
                                                gestureLabel = "Desktop →"
                                            }
                                        } else {
                                            if (multiFingerDy < 0) {
                                                client.sendGesture("mission_control")
                                                gestureLabel = "Mission Control"
                                            } else {
                                                client.sendGesture("app_expose")
                                                gestureLabel = "App Exposé"
                                            }
                                        }
                                    }
                                    active.forEach { it.consume() }
                                }

                                else -> {
                                    active.forEach { it.consume() }
                                }
                            }
                        }

                        val elapsed = System.currentTimeMillis() - startTime
                        if (!swipeFired && totalTravel < tapSlopPx && elapsed < 320L) {
                            when (maxPointers) {
                                1 -> {
                                    if (dragLocked) {
                                        client.sendMouseButton("left", "up")
                                        dragLocked = false
                                    } else {
                                        client.sendMouseButton("left", "click")
                                    }
                                }
                                2 -> client.sendMouseButton("right", "click")
                                3 -> client.sendMouseButton("middle", "click")
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (compact) {
                Text(
                    if (dragLocked) "DRAG LOCK ACTIVE — tap to drop" else gestureLabel,
                    color = if (dragLocked) MacAccent else MacSubtle.copy(alpha = 0.55f),
                    fontSize = 10.sp,
                    fontWeight = if (dragLocked) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.padding(horizontal = 64.dp)
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.TouchApp,
                        contentDescription = null,
                        tint = if (dragLocked) MacAccent else MacBorder,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (dragLocked) "DRAG LOCK ACTIVE" else "TRACKPAD",
                        color = if (dragLocked) MacAccent else MacSubtle.copy(alpha = 0.7f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 2.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        gestureLabel,
                        color = MacSubtle.copy(alpha = 0.65f),
                        fontSize = 11.sp
                    )
                }
            }
        }

        // Floating Drag toggle button (separate sibling so taps never move cursor)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(if (compact) 6.dp else 10.dp)
                .clip(RoundedCornerShape(if (compact) 9.dp else 12.dp))
                .background(if (dragLocked) MacAccent.copy(alpha = 0.24f) else MacSurfaceAlt.copy(alpha = 0.92f))
                .border(
                    width = 1.dp,
                    color = if (dragLocked) MacAccent else MacBorder,
                    shape = RoundedCornerShape(if (compact) 9.dp else 12.dp)
                )
                .clickable {
                    if (dragLocked) {
                        client.sendMouseButton("left", "up")
                        dragLocked = false
                    } else {
                        client.sendMouseButton("left", "down")
                        dragLocked = true
                    }
                }
                .padding(
                    horizontal = if (compact) 9.dp else 13.dp,
                    vertical = if (compact) 5.dp else 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (dragLocked) Icons.Default.Lock else Icons.Default.PanTool,
                contentDescription = if (dragLocked) "Drop" else "Drag",
                tint = if (dragLocked) MacAccent else MacSubtle,
                modifier = Modifier.size(if (compact) 12.dp else 14.dp)
            )
            Text(
                text = if (dragLocked) "Drop" else "Drag",
                color = if (dragLocked) MacAccent else MacText,
                fontSize = if (compact) 10.sp else 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun TrackpadControlTab(
    client: MacClient,
    onOpenKeyboard: () -> Unit
) {
    var sensitivity by remember { mutableFloatStateOf(1.35f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MacBg)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MacSurface)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Speed", color = MacSubtle, fontSize = 12.sp)
            Slider(
                value = sensitivity,
                onValueChange = { sensitivity = it },
                valueRange = 0.6f..2.6f,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                colors = SliderDefaults.colors(
                    thumbColor = MacAccent,
                    activeTrackColor = MacAccent,
                    inactiveTrackColor = MacBorder
                )
            )
            Surface(
                color = MacSurfaceAlt,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.clickable(onClick = onOpenKeyboard)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Keyboard, null, tint = MacAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Keys", color = MacText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        TrackpadSurface(
            client = client,
            sensitivity = sensitivity,
            compact = false,
            modifier = Modifier.weight(1f)
        )
    }
}
