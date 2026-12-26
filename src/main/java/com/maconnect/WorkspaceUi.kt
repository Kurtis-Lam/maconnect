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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class InputDeckMode {
    MAC_KEYBOARD,
    PHONE_KEYBOARD,
    TRACKPAD_ONLY
}

/**
 * Unified MacBook Workspace:
 * - Top: Live Mac screen with Full Screen / Exit Full Screen toggle
 * - Middle: Switchable exact MacBook Pro keyboard OR native Phone keyboard (or hide for full Trackpad)
 * - Bottom: Built-in multi-touch Trackpad for scrolling, clicking, and 3-finger Spaces / Mission Control
 */
@Composable
fun MacBookWorkspaceTab(
    device: MacDevice,
    client: MacClient,
    isFullScreen: Boolean,
    onSetFullScreen: (Boolean) -> Unit,
    onOpenKeyboardSheet: () -> Unit,
    onWakeClick: () -> Unit
) {
    var deckMode by remember { mutableStateOf(InputDeckMode.MAC_KEYBOARD) }

    if (isFullScreen) {
        ScreenCanvasPanel(
            device = device,
            client = client,
            isFullScreen = true,
            onToggleFullScreen = { onSetFullScreen(false) },
            onOpenKeyboard = onOpenKeyboardSheet,
            onWakeClick = onWakeClick,
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MacBg)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // 1. Live Mac Screen on Top
        ScreenCanvasPanel(
            device = device,
            client = client,
            isFullScreen = false,
            onToggleFullScreen = { onSetFullScreen(true) },
            onOpenKeyboard = onOpenKeyboardSheet,
            onWakeClick = onWakeClick,
            modifier = Modifier
                .weight(if (deckMode == InputDeckMode.PHONE_KEYBOARD) 0.42f else 0.44f)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, MacBorder, RoundedCornerShape(12.dp))
        )

        // 2. Deck Switcher Bar (Mac Keyboard | Phone Keyboard | Trackpad Only | Full Screen)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DeckModeChip(
                icon = Icons.Default.LaptopMac,
                label = "Mac Keys",
                selected = deckMode == InputDeckMode.MAC_KEYBOARD,
                modifier = Modifier.weight(1f),
                onClick = { deckMode = InputDeckMode.MAC_KEYBOARD }
            )
            DeckModeChip(
                icon = Icons.Default.PhoneAndroid,
                label = "Phone KB",
                selected = deckMode == InputDeckMode.PHONE_KEYBOARD,
                modifier = Modifier.weight(1f),
                onClick = { deckMode = InputDeckMode.PHONE_KEYBOARD }
            )
            DeckModeChip(
                icon = Icons.Default.TouchApp,
                label = "Big Pad",
                selected = deckMode == InputDeckMode.TRACKPAD_ONLY,
                modifier = Modifier.weight(0.9f),
                onClick = { deckMode = InputDeckMode.TRACKPAD_ONLY }
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MacSurface)
                    .border(1.dp, MacBorder, RoundedCornerShape(10.dp))
                    .clickable { onSetFullScreen(true) }
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Fullscreen, "Full Screen", tint = MacAccent, modifier = Modifier.size(16.dp))
            }
        }

        // 3. Exact MacBook Pro Keyboard OR Native Phone Keyboard
        when (deckMode) {
            InputDeckMode.MAC_KEYBOARD -> {
                MacBookProKeyboard(
                    device = device,
                    client = client
                )
            }
            InputDeckMode.PHONE_KEYBOARD -> {
                PhoneKeyboardInputPanel(
                    device = device,
                    client = client,
                    autoFocus = true
                )
            }
            InputDeckMode.TRACKPAD_ONLY -> {
                // Trackpad expands into full lower space below screen
            }
        }

        // 4. Built-in MacBook Trackpad below the keyboard (scroll, click, 3-finger switch desktops)
        TrackpadSurface(
            client = client,
            sensitivity = 1.35f,
            compact = deckMode != InputDeckMode.TRACKPAD_ONLY,
            modifier = Modifier.weight(
                when (deckMode) {
                    InputDeckMode.TRACKPAD_ONLY -> 0.56f
                    InputDeckMode.PHONE_KEYBOARD -> 0.24f
                    InputDeckMode.MAC_KEYBOARD -> 0.28f
                }
            )
        )
    }
}

@Composable
private fun DeckModeChip(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MacAccent.copy(alpha = 0.2f) else MacSurface)
            .border(1.dp, if (selected) MacAccent else MacBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (selected) MacAccent else MacSubtle,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            color = if (selected) MacAccent else MacText,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}
