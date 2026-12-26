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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

private val KeycapBg = Color(0xFF1A1E27)
private val KeycapBgMod = Color(0xFF141820)
private val KeycapBorder = Color(0xFF2B3344)
private val KeycapDeckBg = Color(0xFF0B0E14)

private data class MacKeyDef(
    val label: String,
    val shiftLabel: String? = null,
    val keyCode: String,
    val weight: Float = 1f,
    val isModifier: Boolean = false,
    val isLetter: Boolean = false
)

private val ROW_NUMBERS = listOf(
    MacKeyDef("`", "~", "`", 1f),
    MacKeyDef("1", "!", "1", 1f),
    MacKeyDef("2", "@", "2", 1f),
    MacKeyDef("3", "#", "3", 1f),
    MacKeyDef("4", "$", "4", 1f),
    MacKeyDef("5", "%", "5", 1f),
    MacKeyDef("6", "^", "6", 1f),
    MacKeyDef("7", "&", "7", 1f),
    MacKeyDef("8", "*", "8", 1f),
    MacKeyDef("9", "(", "9", 1f),
    MacKeyDef("0", ")", "0", 1f),
    MacKeyDef("-", "_", "-", 1f),
    MacKeyDef("=", "+", "=", 1f),
    MacKeyDef("⌫", null, "backspace", 1.55f, isModifier = true)
)

private val ROW_QWERTY = listOf(
    MacKeyDef("⇥", null, "tab", 1.45f, isModifier = true),
    MacKeyDef("q", "Q", "q", 1f, isLetter = true),
    MacKeyDef("w", "W", "w", 1f, isLetter = true),
    MacKeyDef("e", "E", "e", 1f, isLetter = true),
    MacKeyDef("r", "R", "r", 1f, isLetter = true),
    MacKeyDef("t", "T", "t", 1f, isLetter = true),
    MacKeyDef("y", "Y", "y", 1f, isLetter = true),
    MacKeyDef("u", "U", "u", 1f, isLetter = true),
    MacKeyDef("i", "I", "i", 1f, isLetter = true),
    MacKeyDef("o", "O", "o", 1f, isLetter = true),
    MacKeyDef("p", "P", "p", 1f, isLetter = true),
    MacKeyDef("[", "{", "[", 1f),
    MacKeyDef("]", "}", "]", 1f),
    MacKeyDef("\\", "|", "\\", 1.1f)
)

private val ROW_ASDF = listOf(
    MacKeyDef("⇪", null, "capslock", 1.7f, isModifier = true),
    MacKeyDef("a", "A", "a", 1f, isLetter = true),
    MacKeyDef("s", "S", "s", 1f, isLetter = true),
    MacKeyDef("d", "D", "d", 1f, isLetter = true),
    MacKeyDef("f", "F", "f", 1f, isLetter = true),
    MacKeyDef("g", "G", "g", 1f, isLetter = true),
    MacKeyDef("h", "H", "h", 1f, isLetter = true),
    MacKeyDef("j", "J", "j", 1f, isLetter = true),
    MacKeyDef("k", "K", "k", 1f, isLetter = true),
    MacKeyDef("l", "L", "l", 1f, isLetter = true),
    MacKeyDef(";", ":", ";", 1f),
    MacKeyDef("'", "\"", "'", 1f),
    MacKeyDef("⏎", null, "return", 1.85f, isModifier = true)
)

private val ROW_ZXCV = listOf(
    MacKeyDef("⇧", null, "shift", 2.25f, isModifier = true),
    MacKeyDef("z", "Z", "z", 1f, isLetter = true),
    MacKeyDef("x", "X", "x", 1f, isLetter = true),
    MacKeyDef("c", "C", "c", 1f, isLetter = true),
    MacKeyDef("v", "V", "v", 1f, isLetter = true),
    MacKeyDef("b", "B", "b", 1f, isLetter = true),
    MacKeyDef("n", "N", "n", 1f, isLetter = true),
    MacKeyDef("m", "M", "m", 1f, isLetter = true),
    MacKeyDef(",", "<", ",", 1f),
    MacKeyDef(".", ">", ".", 1f),
    MacKeyDef("/", "?", "/", 1f),
    MacKeyDef("⇧", null, "shift", 2.3f, isModifier = true)
)

/**
 * Exact replica of a MacBook Pro (US ANSI) 6-row keyboard:
 * - Row 0: esc, F1-F12 (macOS brightness/Mission Control/Spotlight/media/volume by default, literal F1-F12 with fn), Lock
 * - Row 1: ` 1 2 3 4 5 6 7 8 9 0 - = delete
 * - Row 2: tab Q W E R T Y U I O P [ ] \
 * - Row 3: caps A S D F G H J K L ; ' return
 * - Row 4: shift Z X C V B N M , . / shift
 * - Row 5: fn ⌃ ⌥ ⌘ Space ⌘ ⌥ ◀ ▲/▼ ▶ (inverted-T half-height arrows)
 */
@Composable
fun MacBookProKeyboard(
    device: MacDevice,
    client: MacClient,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    var shiftActive by remember { mutableStateOf(false) }
    var capsLock by remember { mutableStateOf(false) }
    var ctrlActive by remember { mutableStateOf(false) }
    var optActive by remember { mutableStateOf(false) }
    var cmdActive by remember { mutableStateOf(false) }
    var fnActive by remember { mutableStateOf(false) }

    fun collectModifiers(isLetter: Boolean): List<String> {
        val mods = mutableListOf<String>()
        if (cmdActive) mods.add("cmd")
        if (ctrlActive) mods.add("ctrl")
        if (optActive) mods.add("opt")
        if (fnActive) mods.add("fn")
        val wantShift = if (isLetter) (shiftActive xor capsLock) else shiftActive
        if (wantShift) mods.add("shift")
        return mods
    }

    fun clearOneShotModifiers() {
        shiftActive = false
        ctrlActive = false
        optActive = false
        cmdActive = false
        fnActive = false
    }

    fun sendPhysicalKey(keyCode: String, isLetter: Boolean = false) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val mods = collectModifiers(isLetter)
        client.sendKey(keyCode, mods)
        clearOneShotModifiers()
    }

    fun handleFunctionRow(index: Int) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (fnActive) {
            client.sendKey("f$index", collectModifiers(false).filterNot { it == "fn" })
            clearOneShotModifiers()
            return
        }
        when (index) {
            1 -> client.sendMedia("bright_down")
            2 -> client.sendMedia("bright_up")
            3 -> client.sendKey("up", listOf("ctrl"))       // Mission Control
            4 -> client.sendKey("space", listOf("cmd"))     // Spotlight
            5 -> client.sendKey("f5")                       // Dictation / F5
            6 -> client.sendKey("f6")                       // Focus / F6
            7 -> client.sendMedia("prev")
            8 -> client.sendMedia("play_pause")
            9 -> client.sendMedia("next")
            10 -> client.sendMedia("mute")
            11 -> client.sendMedia("vol_down")
            12 -> client.sendMedia("vol_up")
        }
    }

    val keyHeight = 32.dp
    val fnHeight = 25.dp
    val gap = 2.5.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(KeycapDeckBg)
            .border(1.dp, MacBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 4.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        // Row 0: Function Row (esc, F1..F12, Lock)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            MacKeyButton(
                primary = "esc",
                height = fnHeight,
                modifier = Modifier.weight(1.45f),
                isMod = true,
                fontSize = 9f,
                onClick = { sendPhysicalKey("escape") }
            )
            val fnIcons = listOf("☀-", "☀+", "⊞", "⌕", "🎙", "☾", "⏮", "⏯", "⏭", "🔇", "🔉", "🔊")
            for (i in 1..12) {
                MacKeyButton(
                    primary = if (fnActive) "F$i" else fnIcons[i - 1],
                    height = fnHeight,
                    modifier = Modifier.weight(1f),
                    isMod = true,
                    active = fnActive,
                    fontSize = if (fnActive) 8.5f else 9.5f,
                    onClick = { handleFunctionRow(i) }
                )
            }
            MacKeyButton(
                primary = "🔒",
                height = fnHeight,
                modifier = Modifier.weight(1.1f),
                isMod = true,
                fontSize = 9.5f,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    scope.launch { client.postAction(device, JSONObject().put("type", "lock")) }
                }
            )
        }

        // Row 1: Numbers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            ROW_NUMBERS.forEach { k ->
                val showShift = shiftActive && k.shiftLabel != null
                MacKeyButton(
                    primary = if (showShift) k.shiftLabel!! else k.label,
                    secondary = if (!showShift && k.shiftLabel != null) k.shiftLabel else null,
                    height = keyHeight,
                    modifier = Modifier.weight(k.weight),
                    isMod = k.isModifier,
                    fontSize = if (k.isModifier) 12f else 11.5f,
                    onClick = { sendPhysicalKey(k.keyCode) }
                )
            }
        }

        // Row 2: QWERTY
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            ROW_QWERTY.forEach { k ->
                val upper = if (k.isLetter) (shiftActive xor capsLock) else shiftActive
                val mainText = if (upper && k.shiftLabel != null) k.shiftLabel else if (k.isLetter) k.label.uppercase() else k.label
                MacKeyButton(
                    primary = mainText,
                    secondary = if (!k.isLetter && !upper) k.shiftLabel else null,
                    height = keyHeight,
                    modifier = Modifier.weight(k.weight),
                    isMod = k.isModifier,
                    fontSize = 11.5f,
                    onClick = { sendPhysicalKey(k.keyCode, isLetter = k.isLetter) }
                )
            }
        }

        // Row 3: ASDF
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            ROW_ASDF.forEach { k ->
                if (k.keyCode == "capslock") {
                    MacKeyButton(
                        primary = "⇪",
                        height = keyHeight,
                        modifier = Modifier.weight(k.weight),
                        isMod = true,
                        active = capsLock,
                        ledGreen = capsLock,
                        fontSize = 12f,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            capsLock = !capsLock
                        }
                    )
                } else {
                    val upper = if (k.isLetter) (shiftActive xor capsLock) else shiftActive
                    val mainText = if (upper && k.shiftLabel != null) k.shiftLabel else if (k.isLetter) k.label.uppercase() else k.label
                    MacKeyButton(
                        primary = mainText,
                        secondary = if (!k.isLetter && !upper) k.shiftLabel else null,
                        height = keyHeight,
                        modifier = Modifier.weight(k.weight),
                        isMod = k.isModifier,
                        fontSize = 11.5f,
                        onClick = { sendPhysicalKey(k.keyCode, isLetter = k.isLetter) }
                    )
                }
            }
        }

        // Row 4: ZXCV
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            ROW_ZXCV.forEach { k ->
                if (k.keyCode == "shift") {
                    MacKeyButton(
                        primary = "⇧",
                        height = keyHeight,
                        modifier = Modifier.weight(k.weight),
                        isMod = true,
                        active = shiftActive,
                        fontSize = 12.5f,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            shiftActive = !shiftActive
                        }
                    )
                } else {
                    val upper = if (k.isLetter) (shiftActive xor capsLock) else shiftActive
                    val mainText = if (upper && k.shiftLabel != null) k.shiftLabel else if (k.isLetter) k.label.uppercase() else k.label
                    MacKeyButton(
                        primary = mainText,
                        secondary = if (!k.isLetter && !upper) k.shiftLabel else null,
                        height = keyHeight,
                        modifier = Modifier.weight(k.weight),
                        isMod = k.isModifier,
                        fontSize = 11.5f,
                        onClick = { sendPhysicalKey(k.keyCode, isLetter = k.isLetter) }
                    )
                }
            }
        }

        // Row 5: Bottom Modifiers + Spacebar + Inverted-T Arrow Cluster
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MacKeyButton(
                primary = "fn",
                height = keyHeight,
                modifier = Modifier.weight(1.0f),
                isMod = true,
                active = fnActive,
                fontSize = 9.5f,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    fnActive = !fnActive
                }
            )
            MacKeyButton(
                primary = "⌃",
                height = keyHeight,
                modifier = Modifier.weight(1.0f),
                isMod = true,
                active = ctrlActive,
                fontSize = 11.5f,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    ctrlActive = !ctrlActive
                }
            )
            MacKeyButton(
                primary = "⌥",
                height = keyHeight,
                modifier = Modifier.weight(1.0f),
                isMod = true,
                active = optActive,
                fontSize = 11.5f,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    optActive = !optActive
                }
            )
            MacKeyButton(
                primary = "⌘",
                height = keyHeight,
                modifier = Modifier.weight(1.25f),
                isMod = true,
                active = cmdActive,
                fontSize = 12f,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    cmdActive = !cmdActive
                }
            )
            MacKeyButton(
                primary = "",
                height = keyHeight,
                modifier = Modifier.weight(5.0f),
                isMod = false,
                onClick = { sendPhysicalKey("space") }
            )
            MacKeyButton(
                primary = "⌘",
                height = keyHeight,
                modifier = Modifier.weight(1.25f),
                isMod = true,
                active = cmdActive,
                fontSize = 12f,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    cmdActive = !cmdActive
                }
            )
            MacKeyButton(
                primary = "⌥",
                height = keyHeight,
                modifier = Modifier.weight(1.0f),
                isMod = true,
                active = optActive,
                fontSize = 11.5f,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    optActive = !optActive
                }
            )
            // Authentic MacBook Pro Inverted-T Arrow Cluster
            MacKeyButton(
                primary = "◀",
                height = keyHeight,
                modifier = Modifier.weight(0.95f),
                isMod = true,
                fontSize = 8.5f,
                onClick = { sendPhysicalKey("left") }
            )
            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .height(keyHeight),
                verticalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                MacKeyButton(
                    primary = "▲",
                    height = 15.dp,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    isMod = true,
                    fontSize = 7f,
                    onClick = { sendPhysicalKey("up") }
                )
                MacKeyButton(
                    primary = "▼",
                    height = 15.dp,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    isMod = true,
                    fontSize = 7f,
                    onClick = { sendPhysicalKey("down") }
                )
            }
            MacKeyButton(
                primary = "▶",
                height = keyHeight,
                modifier = Modifier.weight(0.95f),
                isMod = true,
                fontSize = 8.5f,
                onClick = { sendPhysicalKey("right") }
            )
        }
    }
}

@Composable
private fun MacKeyButton(
    primary: String,
    height: Dp,
    modifier: Modifier = Modifier,
    secondary: String? = null,
    isMod: Boolean = false,
    active: Boolean = false,
    ledGreen: Boolean = false,
    fontSize: Float = 11f,
    onClick: () -> Unit
) {
    val bg = when {
        active && !ledGreen -> MacAccent
        isMod -> KeycapBgMod
        else -> KeycapBg
    }
    val fg = when {
        active && !ledGreen -> Color.Black
        else -> MacText
    }
    val border = if (active) MacAccent else KeycapBorder

    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(5.dp))
            .background(bg)
            .border(0.75.dp, border, RoundedCornerShape(5.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (ledGreen) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(3.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(MacGreen)
            )
        }
        if (secondary != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    secondary,
                    color = MacSubtle.copy(alpha = 0.7f),
                    fontSize = 6.5.sp,
                    lineHeight = 7.sp,
                    maxLines = 1
                )
                Text(
                    primary,
                    color = fg,
                    fontSize = fontSize.sp,
                    lineHeight = (fontSize + 1f).sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        } else {
            Text(
                primary,
                color = fg,
                fontSize = fontSize.sp,
                fontWeight = if (active || !isMod) FontWeight.Medium else FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

/**
 * Native Phone Keyboard mode (Requirement 4):
 * Uses Android's own soft keyboard (Gboard, swipe, voice, CJK IME) with optional instant live typing
 * or compose-and-send, plus sticky macOS modifiers and two-way clipboard sync.
 */
@Composable
fun PhoneKeyboardInputPanel(
    device: MacDevice,
    client: MacClient,
    autoFocus: Boolean = true,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    var liveMode by remember { mutableStateOf(true) }
    var textBuffer by remember { mutableStateOf("") }
    var clipStatus by remember { mutableStateOf<String?>(null) }
    val activeMods = remember { mutableStateListOf<String>() }

    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            runCatching {
                focusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    fun toggleMod(m: String) {
        if (activeMods.contains(m)) activeMods.remove(m) else activeMods.add(m)
    }

    fun fireSpecial(key: String) {
        client.sendKey(key, activeMods.toList())
        activeMods.clear()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MacSurface)
            .border(1.dp, MacBorder, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Mode & quick modifiers row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            listOf("cmd" to "⌘", "opt" to "⌥", "ctrl" to "⌃", "shift" to "⇧").forEach { (id, sym) ->
                val selected = activeMods.contains(id)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) MacAccent else MacSurfaceAlt)
                        .border(1.dp, if (selected) MacAccent else MacBorder, RoundedCornerShape(8.dp))
                        .clickable { toggleMod(id) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(sym, color = if (selected) Color.Black else MacText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (liveMode) MacAccent.copy(alpha = 0.2f) else MacSurfaceAlt)
                    .border(1.dp, if (liveMode) MacAccent else MacBorder, RoundedCornerShape(8.dp))
                    .clickable {
                        liveMode = !liveMode
                        textBuffer = ""
                    }
                    .padding(horizontal = 9.dp, vertical = 6.dp)
            ) {
                Text(
                    if (liveMode) "Live Typing: ON" else "Send Line Mode",
                    color = if (liveMode) MacAccent else MacSubtle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Native Phone Keyboard Input Field
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = textBuffer,
                onValueChange = { next ->
                    if (activeMods.isNotEmpty() && next.length > textBuffer.length) {
                        val added = next.removePrefix(textBuffer)
                        if (added.length == 1) {
                            client.sendKey(added.lowercase(), activeMods.toList())
                            activeMods.clear()
                            return@OutlinedTextField
                        }
                    }
                    if (liveMode) {
                        if (next.length > textBuffer.length && next.startsWith(textBuffer)) {
                            val added = next.substring(textBuffer.length)
                            client.sendText(added)
                            textBuffer = ""
                        } else if (next.length < textBuffer.length) {
                            repeat(textBuffer.length - next.length) { client.sendKey("backspace") }
                            textBuffer = next
                        } else if (next.isNotEmpty()) {
                            client.sendText(next)
                            textBuffer = ""
                        }
                    } else {
                        textBuffer = next
                    }
                },
                placeholder = {
                    Text(
                        if (liveMode) "Tap here to type live with phone keyboard..." else "Compose text (CJK/voice), then Send...",
                        color = MacSubtle,
                        fontSize = 13.sp
                    )
                },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MacText,
                    unfocusedTextColor = MacText,
                    focusedBorderColor = MacAccent,
                    unfocusedBorderColor = MacBorder,
                    cursorColor = MacAccent
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (textBuffer.isNotEmpty()) {
                        client.sendText(textBuffer)
                        textBuffer = ""
                    } else {
                        fireSpecial("return")
                    }
                })
            )

            IconButton(
                onClick = {
                    if (textBuffer.isNotEmpty()) textBuffer = textBuffer.dropLast(1)
                    else fireSpecial("backspace")
                },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Backspace, "Backspace", tint = MacText, modifier = Modifier.size(20.dp))
            }

            IconButton(
                onClick = {
                    if (textBuffer.isNotEmpty()) {
                        client.sendText(textBuffer)
                        textBuffer = ""
                    } else {
                        fireSpecial("return")
                    }
                },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send / Return", tint = MacAccent, modifier = Modifier.size(20.dp))
            }
        }

        // Quick keys & clipboard row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                "Esc" to "escape",
                "Tab" to "tab",
                "⏎" to "return",
                "⌘C" to "cmd:c",
                "⌘V" to "cmd:v",
                "⌘Z" to "cmd:z",
                "⌘Space" to "cmd:space",
                "⌘Tab" to "cmd:tab"
            ).forEach { (label, spec) ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MacBg)
                        .border(1.dp, MacBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            if (spec.startsWith("cmd:")) {
                                client.sendKey(spec.removePrefix("cmd:"), listOf("cmd"))
                            } else {
                                fireSpecial(spec)
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(label, color = MacText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MacSurfaceAlt)
                    .border(1.dp, MacBorder, RoundedCornerShape(8.dp))
                    .clickable {
                        val txt = clipboard.getText()?.text.orEmpty()
                        if (txt.isNotEmpty()) {
                            scope.launch {
                                client.postAction(device, JSONObject().put("type", "clipboard_set").put("text", txt))
                                clipStatus = "Sent phone clipboard to Mac"
                            }
                        }
                    }
                    .padding(horizontal = 9.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ContentPaste, null, tint = MacAccent, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("→Mac", color = MacAccent, fontSize = 11.sp)
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MacSurfaceAlt)
                    .border(1.dp, MacBorder, RoundedCornerShape(8.dp))
                    .clickable {
                        scope.launch {
                            val res = client.postAction(device, JSONObject().put("type", "clipboard_get"))
                            res?.optString("text")?.let {
                                clipboard.setText(AnnotatedString(it))
                                clipStatus = "Copied Mac clipboard"
                            }
                        }
                    }
                    .padding(horizontal = 9.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ContentCopy, null, tint = MacAccent, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Mac→", color = MacAccent, fontSize = 11.sp)
                }
            }
        }

        clipStatus?.let {
            Text(it, color = MacAccent, fontSize = 11.sp)
        }
    }
}
