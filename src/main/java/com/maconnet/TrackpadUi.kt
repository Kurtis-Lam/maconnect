package com.maconnet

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/**
 * Reusable MacBook Force-Touch-style multi-touch trackpad:
 * - 1-finger move: smooth relative pointer with acceleration
 * - 1-finger tap: Left click
 * - 2-finger tap: Right click
 * - 2-finger drag: Smooth macOS pixel scroll (vertical & horizontal)
 * - 3-finger swipe left/right: Switch macOS Desktops / Spaces (Ctrl+Left / Ctrl+Right)
 * - 3-finger swipe up/down: Mission Control / App Exposé (Ctrl+Up / Ctrl+Down)
 */
@Composable
fun TrackpadSurface(
    client: MacClient,
    sensitivity: Float = 1.35f,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    var dragLocked by remember { mutableStateOf(false) }
    var gestureLabel by remember {
        mutableStateOf(
            if (compact) "Trackpad • 2-finger scroll • 3-finger switch desktops"
            else "1-finger move/tap • 2-finger scroll/right-click • 3-finger Spaces"
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 10.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(if (compact) 14.dp else 22.dp))
                .background(MacSurface)
                .border(
                    width = if (dragLocked) 1.5.dp else 1.dp,
                    color = if (dragLocked) MacAccent else MacBorder,
                    shape = RoundedCornerShape(if (compact) 14.dp else 22.dp)
                )
                .pointerInput(sensitivity) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        val startTime = System.currentTimeMillis()
                        var maxPointers = 1
                        var totalTravel = 0f
                        var threeFingerDx = 0f
                        var threeFingerDy = 0f
                        var threeFingerFired = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val active = event.changes.filter { it.pressed }
                            if (active.isEmpty()) break

                            if (active.size > maxPointers) maxPointers = active.size

                            when (active.size) {
                                1 -> {
                                    if (maxPointers == 1) {
                                        val c = active[0]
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
                                }

                                2 -> {
                                    var avgDx = 0f
                                    var avgDy = 0f
                                    active.forEach {
                                        avgDx += it.position.x - it.previousPosition.x
                                        avgDy += it.position.y - it.previousPosition.y
                                        it.consume()
                                    }
                                    avgDx /= 2f
                                    avgDy /= 2f
                                    totalTravel += hypot(avgDx, avgDy)
                                    if (hypot(avgDx, avgDy) > 0.6f) {
                                        client.sendScroll(avgDx * 1.7f, avgDy * 1.7f)
                                    }
                                }

                                else -> {
                                    var avgDx = 0f
                                    var avgDy = 0f
                                    active.forEach {
                                        avgDx += it.position.x - it.previousPosition.x
                                        avgDy += it.position.y - it.previousPosition.y
                                        it.consume()
                                    }
                                    threeFingerDx += avgDx / active.size
                                    threeFingerDy += avgDy / active.size
                                    totalTravel += hypot(avgDx / active.size, avgDy / active.size)

                                    if (!threeFingerFired && hypot(threeFingerDx, threeFingerDy) > 85f) {
                                        threeFingerFired = true
                                        if (abs(threeFingerDx) > abs(threeFingerDy)) {
                                            if (threeFingerDx > 0) {
                                                client.sendKey("left", listOf("ctrl"))
                                                gestureLabel = "Desktop ←"
                                            } else {
                                                client.sendKey("right", listOf("ctrl"))
                                                gestureLabel = "Desktop →"
                                            }
                                        } else {
                                            if (threeFingerDy < 0) {
                                                client.sendKey("up", listOf("ctrl"))
                                                gestureLabel = "Mission Control"
                                            } else {
                                                client.sendKey("down", listOf("ctrl"))
                                                gestureLabel = "App Exposé"
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val elapsed = System.currentTimeMillis() - startTime
                        if (totalTravel < 16f && elapsed < 260L) {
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
                    fontSize = 11.sp,
                    fontWeight = if (dragLocked) FontWeight.SemiBold else FontWeight.Normal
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

        // Physical Left / Drag Lock / Right buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 34.dp else 54.dp),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
        ) {
            TrackpadButton(
                label = if (compact) "Left" else "Left Click",
                modifier = Modifier.weight(1.2f),
                active = false,
                compact = compact,
                onClick = {
                    if (dragLocked) {
                        client.sendMouseButton("left", "up")
                        dragLocked = false
                    } else {
                        client.sendMouseButton("left", "click")
                    }
                }
            )
            TrackpadButton(
                label = if (dragLocked) "Drop" else "Drag",
                modifier = Modifier.weight(0.8f),
                active = dragLocked,
                compact = compact,
                onClick = {
                    if (dragLocked) {
                        client.sendMouseButton("left", "up")
                        dragLocked = false
                    } else {
                        client.sendMouseButton("left", "down")
                        dragLocked = true
                    }
                }
            )
            TrackpadButton(
                label = if (compact) "Right" else "Right Click",
                modifier = Modifier.weight(1.2f),
                active = false,
                compact = compact,
                onClick = { client.sendMouseButton("right", "click") }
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

@Composable
private fun TrackpadButton(
    label: String,
    modifier: Modifier,
    active: Boolean,
    compact: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(if (compact) 10.dp else 16.dp))
            .background(if (active) MacAccent.copy(alpha = 0.22f) else MacSurface)
            .border(1.dp, if (active) MacAccent else MacBorder, RoundedCornerShape(if (compact) 10.dp else 16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (active) MacAccent else MacText,
            fontSize = if (compact) 11.sp else 14.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
