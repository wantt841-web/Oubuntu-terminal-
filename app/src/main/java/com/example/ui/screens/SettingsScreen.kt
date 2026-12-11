package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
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
import com.example.backend.BackendAvailability
import com.example.compatibility.DeviceCompatibilityProfile
import com.example.data.AppPreferences
import com.example.data.PreferredBackendMode
import com.example.installer.InstalledRootFsInfo
import com.example.root.RootStatus
import com.example.ui.theme.AubergineDeep
import com.example.ui.theme.AubergineSurfaceContainer
import com.example.ui.theme.AubergineSurfaceHigh
import com.example.ui.theme.TerminalAmber
import com.example.ui.theme.TerminalRed
import com.example.ui.theme.UbuntuMonoFontFamily
import com.example.ui.theme.UbuntuOrange
import com.example.ui.theme.WarmMuted
import com.example.ui.theme.WarmWhite

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    compatibility: DeviceCompatibilityProfile,
    preferences: AppPreferences,
    rootStatus: RootStatus,
    rootFsInfo: InstalledRootFsInfo,
    backendAvailability: BackendAvailability,
    readBashrc: () -> String,
    readSourcesList: () -> String,
    onSaveBashrc: (String) -> Unit,
    onSaveSourcesList: (String) -> Unit,
    onAddUbuntuUser: (String) -> Unit,
    onSelectBackendMode: (PreferredBackendMode) -> Unit,
    onChangeFontSize: (Int) -> Unit,
    onToggleRestoreSessions: (Boolean) -> Unit,
    onSaveProxy: (String, String, String) -> Unit,
    onOpenQuickSetup: () -> Unit,
    onWipeRootFs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var httpProxy by remember(preferences.httpProxy) { mutableStateOf(preferences.httpProxy) }
    var httpsProxy by remember(preferences.httpsProxy) { mutableStateOf(preferences.httpsProxy) }
    var noProxy by remember(preferences.noProxy) { mutableStateOf(preferences.noProxy) }
    var newUsername by remember { mutableStateOf("") }
    var showBashrcModal by remember { mutableStateOf(false) }
    var showSourcesModal by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AubergineDeep)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // System Info Overview
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                border = BorderStroke(1.dp, AubergineSurfaceHigh)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = UbuntuOrange)
                        Text("System Information", style = MaterialTheme.typography.titleMedium, color = WarmWhite)
                    }
                    InfoLine("Ubuntu Version", rootFsInfo.releaseName)
                    InfoLine("Android Version", "${compatibility.androidVersion} (API ${compatibility.apiLevel})")
                    InfoLine("ROM / LineageOS", compatibility.romName)
                    InfoLine("CPU Architecture", compatibility.cpuArchitecture)
                    InfoLine("Current Linux User", preferences.defaultLinuxUser)
                    InfoLine("Effective UID", "${rootStatus.effectiveUid}")
                    InfoLine("Root Status", rootStatus.authorizationState.name)
                    InfoLine("Execution Backend", backendAvailability.selectedKind.displayName)
                    InfoLine("Storage Usage", "${rootFsInfo.sizeMb} MB (${compatibility.freeStorageMb} MB free)")
                }
            }
        }

        // Backend & Terminal Preferences
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                border = BorderStroke(1.dp, AubergineSurfaceHigh)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Execution Backend & Terminal", style = MaterialTheme.typography.titleMedium, color = WarmWhite)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PreferredBackendMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preferences.preferredBackendMode == mode,
                                onClick = { onSelectBackendMode(mode) },
                                label = { Text(mode.name) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = UbuntuOrange,
                                    selectedLabelColor = WarmWhite
                                )
                            )
                        }
                    }
                    Text(
                        text = backendAvailability.diagnosticMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = TerminalAmber
                    )

                    Text("Terminal Font Size: ${preferences.terminalFontSizeSp} sp", style = MaterialTheme.typography.bodyMedium, color = WarmWhite)
                    Slider(
                        value = preferences.terminalFontSizeSp.toFloat(),
                        onValueChange = { onChangeFontSize(it.toInt()) },
                        valueRange = 9f..24f,
                        steps = 14,
                        colors = SliderDefaults.colors(thumbColor = UbuntuOrange, activeTrackColor = UbuntuOrange)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Restore Terminal Sessions on Launch", style = MaterialTheme.typography.bodyMedium, color = WarmWhite)
                        Switch(
                            checked = preferences.restoreSessionsOnLaunch,
                            onCheckedChange = onToggleRestoreSessions
                        )
                    }
                }
            }
        }

        // Advanced Linux Environment & Users
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                border = BorderStroke(1.dp, AubergineSurfaceHigh)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Advanced Linux Configuration", style = MaterialTheme.typography.titleMedium, color = WarmWhite)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newUsername,
                            onValueChange = { newUsername = it },
                            label = { Text("Create / switch Ubuntu user") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                onAddUbuntuUser(newUsername)
                                newUsername = ""
                            },
                            enabled = newUsername.isNotBlank() && rootFsInfo.isInstalled,
                            colors = ButtonDefaults.buttonColors(containerColor = UbuntuOrange)
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = "Add Ubuntu user")
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showBashrcModal = true },
                            enabled = rootFsInfo.isInstalled,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Edit .bashrc")
                        }
                        OutlinedButton(
                            onClick = { showSourcesModal = true },
                            enabled = rootFsInfo.isInstalled,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Edit APT Repos")
                        }
                    }
                }
            }
        }

        // Proxy & Android Integration
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                border = BorderStroke(1.dp, AubergineSurfaceHigh)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("HTTP/HTTPS Proxy & Android Integration", style = MaterialTheme.typography.titleMedium, color = WarmWhite)
                    OutlinedTextField(
                        value = httpProxy,
                        onValueChange = { httpProxy = it },
                        label = { Text("http_proxy (e.g., http://127.0.0.1:8080)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = httpsProxy,
                        onValueChange = { httpsProxy = it },
                        label = { Text("https_proxy") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = noProxy,
                        onValueChange = { noProxy = it },
                        label = { Text("no_proxy") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onSaveProxy(httpProxy, httpsProxy, noProxy) },
                        colors = ButtonDefaults.buttonColors(containerColor = UbuntuOrange),
                        modifier = Modifier.fillMaxWidth().testTag("save_proxy_button")
                    ) {
                        Text("Save Proxy Environment")
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            OutlinedButton(
                                onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Notifications, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Notifications")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.BatteryChargingFull, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Battery Settings")
                        }
                    }
                }
            }
        }

        // Installation Management
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenQuickSetup, modifier = Modifier.weight(1f)) {
                    Text("Open Quick Setup")
                }
                Button(
                    onClick = { showWipeConfirm = true },
                    colors = ButtonDefaults.buttonColors(containerColor = TerminalRed),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Wipe RootFS")
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showBashrcModal) {
        var draft by remember { mutableStateOf(readBashrc()) }
        AlertDialog(
            onDismissRequest = { showBashrcModal = false },
            title = { Text("Edit .bashrc") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    textStyle = TextStyle(fontFamily = UbuntuMonoFontFamily, fontSize = 12.sp),
                    modifier = Modifier.fillMaxWidth().height(260.dp)
                )
            },
            confirmButton = {
                Button(onClick = { onSaveBashrc(draft); showBashrcModal = false }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showBashrcModal = false }) { Text("Cancel") }
            }
        )
    }

    if (showSourcesModal) {
        var draft by remember { mutableStateOf(readSourcesList()) }
        AlertDialog(
            onDismissRequest = { showSourcesModal = false },
            title = { Text("Edit /etc/apt/sources.list") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    textStyle = TextStyle(fontFamily = UbuntuMonoFontFamily, fontSize = 12.sp),
                    modifier = Modifier.fillMaxWidth().height(260.dp)
                )
            },
            confirmButton = {
                Button(onClick = { onSaveSourcesList(draft); showSourcesModal = false }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSourcesModal = false }) { Text("Cancel") }
            }
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text("Wipe Ubuntu Installation?") },
            text = { Text("This permanently deletes the installed Ubuntu RootFS and home directory inside Terminal. Your Android files are untouched.") },
            confirmButton = {
                Button(
                    onClick = { showWipeConfirm = false; onWipeRootFs() },
                    colors = ButtonDefaults.buttonColors(containerColor = TerminalRed)
                ) { Text("Wipe RootFS") }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = WarmMuted)
        Text(text = value, fontFamily = UbuntuMonoFontFamily, style = MaterialTheme.typography.labelMedium, color = WarmWhite)
    }
}
