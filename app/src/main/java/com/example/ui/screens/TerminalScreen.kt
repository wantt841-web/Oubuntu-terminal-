package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.backend.TerminalProfile
import com.example.terminal.AnsiParser
import com.example.terminal.TerminalSessionState
import com.example.ui.theme.AubergineSurface
import com.example.ui.theme.AubergineSurfaceContainer
import com.example.ui.theme.AubergineSurfaceHigh
import com.example.ui.theme.TerminalAmber
import com.example.ui.theme.TerminalCharcoal
import com.example.ui.theme.TerminalGreen
import com.example.ui.theme.TerminalHeaderBg
import com.example.ui.theme.TerminalRed
import com.example.ui.theme.TerminalTextDefault
import com.example.ui.theme.UbuntuMonoFontFamily
import com.example.ui.theme.UbuntuOrange
import com.example.ui.theme.WarmMuted
import com.example.ui.theme.WarmWhite

@Composable
fun TerminalScreen(
    sessions: List<TerminalSessionState>,
    activeSessionId: String?,
    fontSizeSp: Int,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCreateTab: (TerminalProfile) -> Unit,
    onCloseTab: (String) -> Unit,
    onSubmitCommand: (String, String) -> Unit,
    onSendRaw: (String, String) -> Unit,
    onSendSignal: (String, Char) -> Unit,
    onClearBuffer: (String) -> Unit,
    onChangeFontSize: (Int) -> Unit,
    onResizeTerminal: (String, Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeSession = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()
    val clipboard = LocalClipboardManager.current

    var commandInput by remember(activeSession?.id) { mutableStateOf("") }
    var historyCursor by remember(activeSession?.id) { mutableIntStateOf(-1) }
    var showNewTabMenu by remember { mutableStateOf(false) }
    var showHistoryMenu by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    LaunchedEffect(activeSession?.lines?.size) {
        val count = activeSession?.lines?.size ?: 0
        if (count > 0) {
            listState.animateScrollToItem(count - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TerminalCharcoal)
    ) {
        // Tab Strip & Profile Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TerminalHeaderBg)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                sessions.forEach { session ->
                    val selected = session.id == activeSession?.id
                    Surface(
                        onClick = { onSelectTab(session.id) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) AubergineSurfaceContainer else AubergineSurface.copy(alpha = 0.45f),
                        border = BorderStroke(
                            1.dp,
                            if (selected) UbuntuOrange else AubergineSurfaceHigh
                        ),
                        modifier = Modifier.testTag("terminal_tab_${session.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (session.isRunning) TerminalGreen else TerminalRed)
                            )
                            Text(
                                text = session.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) WarmWhite else WarmMuted
                            )
                            if (sessions.size > 1) {
                                IconButton(
                                    onClick = { onCloseTab(session.id) },
                                    modifier = Modifier.size(20.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Close tab",
                                        tint = WarmMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Box {
                IconButton(
                    onClick = { showNewTabMenu = true },
                    modifier = Modifier.testTag("new_terminal_tab_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "New terminal profile tab",
                        tint = UbuntuOrange
                    )
                }
                DropdownMenu(
                    expanded = showNewTabMenu,
                    onDismissRequest = { showNewTabMenu = false }
                ) {
                    TerminalProfile.entries.forEach { profile ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(profile.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        profile.privilegeBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = UbuntuOrange
                                    )
                                }
                            },
                            onClick = {
                                showNewTabMenu = false
                                onCreateTab(profile)
                            }
                        )
                    }
                }
            }

            IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier.testTag("terminal_fullscreen_button")
            ) {
                Icon(
                    imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    contentDescription = if (isFullscreen) "Exit fullscreen" else "Fullscreen terminal",
                    tint = WarmWhite
                )
            }
        }

        // Privilege & Backend Banner + Toolbar
        if (activeSession != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AubergineSurface.copy(alpha = 0.65f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buildString {
                            append(activeSession.profile.privilegeBadge)
                            append(" • ")
                            append(activeSession.backendKind.displayName)
                            if (activeSession.isSimulatedRoot) append(" (Simulated Root)")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (activeSession.profile == TerminalProfile.ANDROID_ROOT ||
                            (activeSession.profile == TerminalProfile.UBUNTU_ROOT && !activeSession.isSimulatedRoot)
                        ) TerminalAmber else TerminalGreen
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onChangeFontSize((fontSizeSp - 1).coerceAtLeast(9)) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.ZoomOut, contentDescription = "Decrease font", tint = WarmMuted, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onChangeFontSize((fontSizeSp + 1).coerceAtMost(24)) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.ZoomIn, contentDescription = "Increase font", tint = WarmMuted, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            val text = activeSession.lines.joinToString("\n")
                            clipboard.setText(AnnotatedString(text))
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy terminal output", tint = WarmMuted, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            val pasted = clipboard.getText()?.text.orEmpty()
                            if (pasted.isNotEmpty()) {
                                commandInput += pasted
                            }
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "Paste to terminal", tint = WarmMuted, modifier = Modifier.size(18.dp))
                    }
                    Box {
                        IconButton(
                            onClick = { showHistoryMenu = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Default.History, contentDescription = "Command history", tint = WarmMuted, modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(
                            expanded = showHistoryMenu,
                            onDismissRequest = { showHistoryMenu = false }
                        ) {
                            if (activeSession.commandHistory.isEmpty()) {
                                DropdownMenuItem(text = { Text("No history yet") }, onClick = { showHistoryMenu = false })
                            } else {
                                activeSession.commandHistory.asReversed().take(15).forEach { cmd ->
                                    DropdownMenuItem(
                                        text = { Text(cmd, fontFamily = UbuntuMonoFontFamily) },
                                        onClick = {
                                            commandInput = cmd
                                            showHistoryMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                    IconButton(
                        onClick = { onClearBuffer(activeSession.id) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.ClearAll, contentDescription = "Clear terminal", tint = WarmMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // ANSI Terminal Output Surface
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                val approxCols = ((maxWidth.value / (fontSizeSp * 0.6f)).toInt()).coerceIn(32, 200)
                val approxRows = ((maxHeight.value / (fontSizeSp * 1.35f)).toInt()).coerceIn(10, 80)

                LaunchedEffect(approxCols, approxRows, activeSession.id) {
                    onResizeTerminal(activeSession.id, approxCols, approxRows)
                }

                val rendered = remember(activeSession.lines) {
                    AnsiParser.parseToAnnotatedString(activeSession.lines)
                }

                SelectionContainer {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            Text(
                                text = rendered,
                                fontFamily = UbuntuMonoFontFamily,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp + 5).sp,
                                color = TerminalTextDefault,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("terminal_output_text")
                            )
                        }
                    }
                }
            }

            // Extra Developer Shortcut Keys Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerminalHeaderBg)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val shortcuts = listOf(
                    "CTRL+C" to { onSendSignal(activeSession.id, '\u0003') },
                    "CTRL+D" to { onSendSignal(activeSession.id, '\u0004') },
                    "CTRL+Z" to { onSendSignal(activeSession.id, '\u001A') },
                    "TAB" to { onSendRaw(activeSession.id, "\t") },
                    "ESC" to { onSendRaw(activeSession.id, "\u001B") },
                    "/" to { commandInput += "/" },
                    "|" to { commandInput += "|" },
                    "~" to { commandInput += "~" },
                    "-" to { commandInput += "-" },
                    "PREV" to {
                        val hist = activeSession.commandHistory
                        if (hist.isNotEmpty()) {
                            val nextIdx = if (historyCursor < 0) hist.lastIndex else (historyCursor - 1).coerceAtLeast(0)
                            historyCursor = nextIdx
                            commandInput = hist[nextIdx]
                        }
                    },
                    "NEXT" to {
                        val hist = activeSession.commandHistory
                        if (hist.isNotEmpty() && historyCursor >= 0) {
                            if (historyCursor >= hist.lastIndex) {
                                historyCursor = -1
                                commandInput = ""
                            } else {
                                historyCursor += 1
                                commandInput = hist[historyCursor]
                            }
                        }
                    }
                )
                shortcuts.forEach { (label, action) ->
                    AssistChip(
                        onClick = action,
                        label = {
                            Text(
                                text = label,
                                fontFamily = UbuntuMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmWhite
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(containerColor = AubergineSurfaceContainer),
                        border = BorderStroke(1.dp, AubergineSurfaceHigh),
                        modifier = Modifier.height(32.dp)
                    )
                }
            }

            // Command Input Bar with Hardware Keyboard Shortcut Support
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AubergineSurface)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (activeSession.profile.isRootInsideUbuntu || activeSession.profile == TerminalProfile.ANDROID_ROOT) "# " else "$ ",
                    fontFamily = UbuntuMonoFontFamily,
                    color = UbuntuOrange,
                    fontSize = 16.sp
                )
                BasicTextField(
                    value = commandInput,
                    onValueChange = { commandInput = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = UbuntuMonoFontFamily,
                        fontSize = 14.sp,
                        color = WarmWhite
                    ),
                    cursorBrush = SolidColor(UbuntuOrange),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Send
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            onSubmitCommand(activeSession.id, commandInput)
                            commandInput = ""
                            historyCursor = -1
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp)
                        .testTag("terminal_command_input")
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyDown) {
                                when {
                                    keyEvent.isCtrlPressed && keyEvent.key == Key.C -> {
                                        onSendSignal(activeSession.id, '\u0003')
                                        true
                                    }
                                    keyEvent.isCtrlPressed && keyEvent.key == Key.D -> {
                                        onSendSignal(activeSession.id, '\u0004')
                                        true
                                    }
                                    keyEvent.isCtrlPressed && keyEvent.key == Key.Z -> {
                                        onSendSignal(activeSession.id, '\u001A')
                                        true
                                    }
                                    keyEvent.key == Key.Enter -> {
                                        onSubmitCommand(activeSession.id, commandInput)
                                        commandInput = ""
                                        historyCursor = -1
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        },
                    decorationBox = { innerTextField ->
                        if (commandInput.isEmpty()) {
                            Text(
                                text = "Enter bash command (e.g., uname -a, apt update, python3 --version)",
                                fontFamily = UbuntuMonoFontFamily,
                                fontSize = 13.sp,
                                color = WarmMuted.copy(alpha = 0.65f)
                            )
                        }
                        innerTextField()
                    }
                )
                IconButton(
                    onClick = {
                        onSubmitCommand(activeSession.id, commandInput)
                        commandInput = ""
                        historyCursor = -1
                    },
                    modifier = Modifier.testTag("terminal_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Execute command",
                        tint = UbuntuOrange
                    )
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No active terminal sessions", color = WarmWhite)
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = { onCreateTab(TerminalProfile.UBUNTU_USER) }) {
                        Text("Open Ubuntu User Shell", color = UbuntuOrange)
                    }
                }
            }
        }
    }
}
