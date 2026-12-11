package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.files.LinuxFileEntry
import com.example.installer.InstalledRootFsInfo
import com.example.ui.FileBrowserMode
import com.example.ui.FilesUiState
import com.example.ui.theme.AubergineDeep
import com.example.ui.theme.AubergineSurface
import com.example.ui.theme.AubergineSurfaceContainer
import com.example.ui.theme.AubergineSurfaceHigh
import com.example.ui.theme.TerminalAmber
import com.example.ui.theme.TerminalCharcoal
import com.example.ui.theme.TerminalRed
import com.example.ui.theme.UbuntuMonoFontFamily
import com.example.ui.theme.UbuntuOrange
import com.example.ui.theme.WarmMuted
import com.example.ui.theme.WarmWhite

@Composable
fun FilesScreen(
    filesState: FilesUiState,
    rootFsInfo: InstalledRootFsInfo,
    safTreeUri: String,
    onSwitchMode: (FileBrowserMode) -> Unit,
    onToggleHidden: () -> Unit,
    onNavigateUbuntu: (String) -> Unit,
    onNavigateAndroidRoot: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onSafFolderPicked: (android.net.Uri) -> Unit,
    onCreateItem: (String, Boolean) -> Unit,
    onDeleteItem: (String) -> Unit,
    onStageClipboard: (String, Boolean) -> Unit,
    onPasteHere: () -> Unit,
    onOpenEditor: (String) -> Unit,
    onSaveEditor: (String) -> Unit,
    onCloseEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showCreateDialog by remember { mutableStateOf<Boolean?>(null) } // true=dir, false=file
    var newItemName by remember { mutableStateOf("") }
    var deleteConfirmEntry by remember { mutableStateOf<LinuxFileEntry?>(null) }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            onSafFolderPicked(uri)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AubergineDeep)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Scope Selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                FileBrowserMode.UBUNTU_ROOTFS to "Ubuntu RootFS",
                FileBrowserMode.ANDROID_SAF to "Shared Storage (SAF)",
                FileBrowserMode.ANDROID_ROOT to "RootFS / Android"
            ).forEach { (mode, label) ->
                FilterChip(
                    selected = filesState.mode == mode,
                    onClick = { onSwitchMode(mode) },
                    label = { Text(label, style = MaterialTheme.typography.labelLarge) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = UbuntuOrange,
                        selectedLabelColor = WarmWhite
                    ),
                    modifier = Modifier.testTag("files_mode_${mode.name}")
                )
            }
        }

        // Toolbar & Current Path
        Card(
            colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
            border = BorderStroke(1.dp, AubergineSurfaceHigh)
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        if (filesState.mode != FileBrowserMode.ANDROID_SAF) {
                            IconButton(onClick = onNavigateUp) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Parent folder", tint = WarmWhite)
                            }
                        }
                        Text(
                            text = when (filesState.mode) {
                                FileBrowserMode.UBUNTU_ROOTFS -> filesState.currentUbuntuPath
                                FileBrowserMode.ANDROID_ROOT -> filesState.currentAndroidRootPath
                                FileBrowserMode.ANDROID_SAF -> if (safTreeUri.isBlank()) "No Android folder selected" else "SAF: ${safTreeUri.takeLast(32)}"
                            },
                            fontFamily = UbuntuMonoFontFamily,
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarmWhite,
                            maxLines = 1
                        )
                    }

                    Row {
                        if (filesState.mode == FileBrowserMode.UBUNTU_ROOTFS) {
                            IconButton(onClick = { showCreateDialog = false }) {
                                Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = "New file", tint = UbuntuOrange)
                            }
                            IconButton(onClick = { showCreateDialog = true }) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = "New folder", tint = UbuntuOrange)
                            }
                        }
                        IconButton(onClick = onToggleHidden) {
                            Icon(
                                imageVector = if (filesState.showHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = "Toggle hidden files",
                                tint = WarmMuted
                            )
                        }
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh files", tint = WarmWhite)
                        }
                    }
                }

                if (filesState.mode == FileBrowserMode.UBUNTU_ROOTFS && rootFsInfo.isInstalled) {
                    Text(
                        text = "Ubuntu Storage: ${rootFsInfo.sizeMb} MB used • System partitions (/system, /boot, /recovery) protected",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmMuted
                    )
                }

                if (filesState.clipboardSourcePath != null && filesState.mode == FileBrowserMode.UBUNTU_ROOTFS) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${if (filesState.clipboardIsMove) "Move" else "Copy"}: ${filesState.clipboardSourcePath}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TerminalAmber,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = onPasteHere,
                            colors = ButtonDefaults.buttonColors(containerColor = UbuntuOrange)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Paste Here")
                        }
                    }
                }
            }
        }

        filesState.errorMessage?.let { err ->
            Card(
                colors = CardDefaults.cardColors(containerColor = AubergineSurface),
                border = BorderStroke(1.dp, TerminalRed)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = TerminalRed)
                    Text(text = err, style = MaterialTheme.typography.bodyMedium, color = WarmWhite)
                }
            }
        }

        if (filesState.mode == FileBrowserMode.ANDROID_SAF) {
            Button(
                onClick = { safLauncher.launch(null) },
                colors = ButtonDefaults.buttonColors(containerColor = UbuntuOrange),
                modifier = Modifier.fillMaxWidth().testTag("pick_saf_folder_button")
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Select Android Shared Folder (Storage Access Framework)")
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filesState.safEntries) { doc ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (doc.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                                contentDescription = null,
                                tint = if (doc.isDirectory) UbuntuOrange else WarmMuted
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.name, style = MaterialTheme.typography.titleMedium, color = WarmWhite)
                                Text(
                                    text = if (doc.isDirectory) "Directory" else "${doc.sizeBytes} bytes",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmMuted
                                )
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filesState.ubuntuEntries, key = { it.fullPath }) { entry ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (entry.isDirectory) {
                                    if (filesState.mode == FileBrowserMode.UBUNTU_ROOTFS) {
                                        onNavigateUbuntu(entry.fullPath)
                                    } else {
                                        onNavigateAndroidRoot(entry.fullPath)
                                    }
                                } else if (filesState.mode == FileBrowserMode.UBUNTU_ROOTFS) {
                                    onOpenEditor(entry.fullPath)
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (entry.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                                contentDescription = entry.name,
                                tint = if (entry.isDirectory) UbuntuOrange else WarmMuted
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.name + if (entry.symlinkTarget != null) " -> ${entry.symlinkTarget}" else "",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = WarmWhite
                                )
                                Text(
                                    text = "${entry.permissionsText} • ${entry.ownershipText} • ${entry.sizeBytes} B",
                                    fontFamily = UbuntuMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmMuted
                                )
                            }
                            if (filesState.mode == FileBrowserMode.UBUNTU_ROOTFS) {
                                if (!entry.isDirectory) {
                                    IconButton(onClick = { onOpenEditor(entry.fullPath) }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit file", tint = WarmWhite, modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(onClick = { onStageClipboard(entry.fullPath, false) }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = WarmMuted, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onStageClipboard(entry.fullPath, true) }) {
                                    Icon(Icons.Default.ContentCut, contentDescription = "Move", tint = WarmMuted, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { deleteConfirmEntry = entry }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = TerminalRed, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Create File / Folder Dialog
    showCreateDialog?.let { isDir ->
        AlertDialog(
            onDismissRequest = { showCreateDialog = null; newItemName = "" },
            title = { Text(if (isDir) "Create Folder" else "Create File") },
            text = {
                OutlinedTextField(
                    value = newItemName,
                    onValueChange = { newItemName = it },
                    label = { Text(if (isDir) "Folder name" else "File name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateItem(newItemName, isDir)
                        showCreateDialog = null
                        newItemName = ""
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = null; newItemName = "" }) { Text("Cancel") }
            }
        )
    }

    // Delete Confirmation Dialog
    deleteConfirmEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteConfirmEntry = null },
            title = { Text("Confirm Delete") },
            text = { Text("Delete '${entry.fullPath}' inside Ubuntu RootFS? This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteItem(entry.fullPath)
                        deleteConfirmEntry = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TerminalRed)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmEntry = null }) { Text("Cancel") }
            }
        )
    }

    // Inline File Editor Modal
    filesState.editingFilePath?.let { path ->
        var draft by remember(path) { mutableStateOf(filesState.editingFileContent) }
        AlertDialog(
            onDismissRequest = onCloseEditor,
            title = { Text("Edit $path", fontFamily = UbuntuMonoFontFamily, style = MaterialTheme.typography.titleMedium) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    textStyle = TextStyle(fontFamily = UbuntuMonoFontFamily, fontSize = 12.sp, color = WarmWhite),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .background(TerminalCharcoal)
                )
            },
            confirmButton = {
                Button(onClick = { onSaveEditor(draft) }, colors = ButtonDefaults.buttonColors(containerColor = UbuntuOrange)) {
                    Text("Save")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onCloseEditor) { Text("Close") }
            }
        )
    }
}
