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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

private data class MacShortcut(val label: String, val key: String, val mods: List<String>)

private val MAC_SHORTCUTS = listOf(
    MacShortcut("⌘C Copy", "c", listOf("cmd")),
    MacShortcut("⌘V Paste", "v", listOf("cmd")),
    MacShortcut("⌘X Cut", "x", listOf("cmd")),
    MacShortcut("⌘Z Undo", "z", listOf("cmd")),
    MacShortcut("⌘⇧Z Redo", "z", listOf("cmd", "shift")),
    MacShortcut("⌘A All", "a", listOf("cmd")),
    MacShortcut("⌘S Save", "s", listOf("cmd")),
    MacShortcut("⌘W Close", "w", listOf("cmd")),
    MacShortcut("⌘Q Quit", "q", listOf("cmd")),
    MacShortcut("⌘Tab Switch", "tab", listOf("cmd")),
    MacShortcut("⌘Space Spotlight", "space", listOf("cmd")),
    MacShortcut("⌘⇧4 Shot", "4", listOf("cmd", "shift")),
    MacShortcut("⌃⌘Q Lock", "q", listOf("ctrl", "cmd"))
)

@Composable
fun KeyboardPanel(
    device: MacDevice,
    client: MacClient
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var draft by remember { mutableStateOf("") }
    var clipFeedback by remember { mutableStateOf<String?>(null) }
    val activeMods = remember { mutableStateListOf<String>() }

    fun toggleMod(mod: String) {
        if (activeMods.contains(mod)) activeMods.remove(mod) else activeMods.add(mod)
    }

    fun fireKey(key: String) {
        client.sendKey(key, activeMods.toList())
        activeMods.clear()
    }

    fun sendDraft(pressReturnAfter: Boolean = false) {
        if (draft.isNotEmpty()) {
            if (activeMods.isNotEmpty() && draft.length == 1) {
                client.sendKey(draft.lowercase(), activeMods.toList())
                activeMods.clear()
            } else {
                client.sendText(draft)
            }
            draft = ""
        } else if (pressReturnAfter) {
            fireKey("return")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MacSurface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Text input bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { next ->
                    if (activeMods.isNotEmpty() && next.length == 1) {
                        client.sendKey(next.lowercase(), activeMods.toList())
                        activeMods.clear()
                        draft = ""
                    } else {
                        draft = next
                    }
                },
                placeholder = { Text("Type text to send to Mac...", color = MacSubtle, fontSize = 14.sp) },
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
                keyboardActions = KeyboardActions(onSend = { sendDraft(pressReturnAfter = true) })
            )

            IconButton(
                onClick = {
                    if (draft.isNotEmpty()) {
                        draft = draft.dropLast(1)
                    } else {
                        fireKey("backspace")
                    }
                }
            ) {
                Icon(Icons.AutoMirrored.Filled.Backspace, "Backspace", tint = MacText)
            }

            IconButton(onClick = { sendDraft(pressReturnAfter = true) }) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = MacAccent)
            }
        }

        // Sticky Modifiers Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "cmd" to "⌘ Cmd",
                "opt" to "⌥ Opt",
                "ctrl" to "⌃ Ctrl",
                "shift" to "⇧ Shift"
            ).forEach { (id, label) ->
                val selected = activeMods.contains(id)
                KeyCap(
                    label = label,
                    selected = selected,
                    modifier = Modifier.weight(1f),
                    onClick = { toggleMod(id) }
                )
            }
        }

        // Navigation & Special Keys
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "Esc" to "escape",
                "Tab" to "tab",
                "Space" to "space",
                "⌫ Del" to "backspace",
                "⏎ Return" to "return",
                "←" to "left",
                "↑" to "up",
                "↓" to "down",
                "→" to "right",
                "Home" to "home",
                "End" to "end",
                "PgUp" to "pageup",
                "PgDn" to "pagedown"
            ).forEach { (label, key) ->
                KeyCap(label = label, onClick = { fireKey(key) })
            }
        }

        // macOS Shortcut Deck
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MAC_SHORTCUTS.forEach { sc ->
                KeyCap(
                    label = sc.label,
                    accent = true,
                    onClick = { client.sendKey(sc.key, sc.mods) }
                )
            }
        }

        // Function Keys
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (1..12).forEach { n ->
                KeyCap(label = "F$n", onClick = { fireKey("f$n") })
            }
        }

        // Clipboard Sync Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MacSurfaceAlt)
                    .border(1.dp, MacBorder, RoundedCornerShape(10.dp))
                    .clickable {
                        val text = clipboard.getText()?.text.orEmpty()
                        if (text.isBlank()) {
                            clipFeedback = "Phone clipboard is empty"
                        } else {
                            scope.launch {
                                val res = client.postAction(
                                    device,
                                    JSONObject().put("type", "clipboard_set").put("text", text)
                                )
                                clipFeedback = if (res?.optBoolean("ok") == true) {
                                    "Sent clipboard to Mac"
                                } else {
                                    "Failed to send clipboard"
                                }
                            }
                        }
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ContentPaste, null, tint = MacAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Phone → Mac", color = MacText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MacSurfaceAlt)
                    .border(1.dp, MacBorder, RoundedCornerShape(10.dp))
                    .clickable {
                        scope.launch {
                            val res = client.postAction(device, JSONObject().put("type", "clipboard_get"))
                            val txt = res?.optString("text", "")
                            if (txt != null) {
                                clipboard.setText(AnnotatedString(txt))
                                clipFeedback = if (txt.isEmpty()) "Mac clipboard is empty" else "Copied Mac clipboard"
                            } else {
                                clipFeedback = "Failed to read Mac clipboard"
                            }
                        }
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ContentCopy, null, tint = MacAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Mac → Phone", color = MacText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        clipFeedback?.let {
            Text(it, color = MacAccent, fontSize = 11.sp)
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun KeyCap(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        selected -> MacAccent
        accent -> MacSurfaceAlt
        else -> MacBg
    }
    val fg = when {
        selected -> Color.Black
        accent -> MacAccent
        else -> MacText
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, if (selected) MacAccent else MacBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = if (selected || accent) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}
