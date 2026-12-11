package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.compatibility.DeviceCompatibilityProfile
import com.example.data.AppPreferences
import com.example.data.PreferredBackendMode
import com.example.data.UbuntuRelease
import com.example.installer.InstallProgressState
import com.example.installer.InstallStage
import com.example.installer.InstalledRootFsInfo
import com.example.network.NetworkSnapshot
import com.example.root.RootStatus
import com.example.ui.theme.AubergineDeep
import com.example.ui.theme.AubergineSurface
import com.example.ui.theme.AubergineSurfaceContainer
import com.example.ui.theme.AubergineSurfaceHigh
import com.example.ui.theme.TerminalAmber
import com.example.ui.theme.TerminalCharcoal
import com.example.ui.theme.TerminalGreen
import com.example.ui.theme.TerminalRed
import com.example.ui.theme.UbuntuMonoFontFamily
import com.example.ui.theme.UbuntuOrange
import com.example.ui.theme.WarmMuted
import com.example.ui.theme.WarmWhite

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickSetupScreen(
    compatibility: DeviceCompatibilityProfile,
    preferences: AppPreferences,
    rootStatus: RootStatus,
    networkSnapshot: NetworkSnapshot,
    installState: InstallProgressState,
    rootFsInfo: InstalledRootFsInfo,
    onRefreshDetection: () -> Unit,
    onSelectRelease: (UbuntuRelease) -> Unit,
    onSelectBackendMode: (PreferredBackendMode) -> Unit,
    onRequestRoot: () -> Unit,
    onStartInstall: (UbuntuRelease, String) -> Unit,
    onEnterWorkspace: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedRelease by remember(preferences.selectedRelease) {
        mutableStateOf(preferences.selectedRelease)
    }
    var linuxUsername by remember(preferences.defaultLinuxUser) {
        mutableStateOf(preferences.defaultLinuxUser)
    }

    val isInstalling = installState.stage != InstallStage.IDLE &&
        installState.stage != InstallStage.COMPLETED &&
        installState.stage != InstallStage.FAILED

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AubergineDeep),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Banner Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp)
                    .clip(RoundedCornerShape(18.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_ubuntu_hero_1796964210026),
                    contentDescription = "Terminal workstation banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    AubergineDeep.copy(alpha = 0.94f),
                                    AubergineSurface.copy(alpha = 0.72f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TERMINAL",
                            style = MaterialTheme.typography.labelLarge,
                            color = UbuntuOrange
                        )
                        IconButton(
                            onClick = onRefreshDetection,
                            modifier = Modifier.testTag("refresh_detection_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh device detection",
                                tint = WarmWhite
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Quick Linux Setup",
                            style = MaterialTheme.typography.headlineMedium,
                            color = WarmWhite
                        )
                        Text(
                            text = "Genuine Ubuntu userspace • Chroot & PRoot • Real APT",
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarmMuted
                        )
                    }
                }
            }

            // Hardware & Compatibility Detection Card
            Card(
                colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                border = BorderStroke(1.dp, if (compatibility.isCompatible) AubergineSurfaceHigh else TerminalRed)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Memory,
                            contentDescription = "Device compatibility",
                            tint = UbuntuOrange
                        )
                        Text(
                            text = "Detected Device & Environment",
                            style = MaterialTheme.typography.titleMedium,
                            color = WarmWhite
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusTagChip("ABI: ${compatibility.primaryAbi}")
                        StatusTagChip("Target: ${compatibility.ubuntuTargetArch.ubuntuArch}")
                        StatusTagChip("Android ${compatibility.androidVersion} (API ${compatibility.apiLevel})")
                        StatusTagChip("ROM: ${compatibility.romName.take(28)}")
                        StatusTagChip("RAM: ${compatibility.availableRamMb}/${compatibility.totalRamMb} MB")
                        StatusTagChip("Free: ${compatibility.freeStorageMb} MB")
                        StatusTagChip("SELinux: ${compatibility.selinuxMode.name}")
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Wifi,
                            contentDescription = "Network status",
                            tint = if (networkSnapshot.isConnected) TerminalGreen else TerminalAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (networkSnapshot.isConnected) {
                                "Network Ready (${networkSnapshot.transport.name}) • ${networkSnapshot.dnsStatusLabel}"
                            } else {
                                "Network Disconnected — connect Wi-Fi or mobile data to download Ubuntu"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (networkSnapshot.isConnected) TerminalGreen else TerminalAmber
                        )
                    }

                    compatibility.compatibilityNotes.forEach { note ->
                        Text(
                            text = "• $note",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TerminalAmber
                        )
                    }
                }
            }

            // Release, Execution Mode & Root Access Card
            Card(
                colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                border = BorderStroke(1.dp, AubergineSurfaceHigh)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Ubuntu Release & Execution Backend",
                        style = MaterialTheme.typography.titleMedium,
                        color = WarmWhite
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        UbuntuRelease.entries.forEach { rel ->
                            FilterChip(
                                selected = selectedRelease == rel,
                                onClick = {
                                    selectedRelease = rel
                                    onSelectRelease(rel)
                                },
                                label = {
                                    Text(
                                        text = if (rel == UbuntuRelease.NOBLE_24_04) "24.04 Noble (Default)" else "22.04 Jammy",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = UbuntuOrange,
                                    selectedLabelColor = WarmWhite
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("release_chip_${rel.id}")
                            )
                        }
                    }

                    Text(
                        text = "Execution Mode (Auto-selects Chroot when rooted, PRoot otherwise)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = WarmMuted
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PreferredBackendMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preferences.preferredBackendMode == mode,
                                onClick = { onSelectBackendMode(mode) },
                                label = {
                                    Text(
                                        when (mode) {
                                            PreferredBackendMode.AUTO -> "Auto (Recommended)"
                                            PreferredBackendMode.CHROOT -> "Root Chroot"
                                            PreferredBackendMode.PROOT -> "Non-Root PRoot"
                                        }
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = UbuntuOrange,
                                    selectedLabelColor = WarmWhite
                                ),
                                modifier = Modifier.testTag("backend_chip_${mode.name}")
                            )
                        }
                    }

                    // Root Integration Status + Explicit Request Button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AubergineSurface)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Security,
                                    contentDescription = "Root manager",
                                    tint = if (rootStatus.isRootGranted) TerminalGreen else UbuntuOrange,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Root: ${rootStatus.detectionInfo.rootManagerType.displayName} • ${rootStatus.authorizationState.name}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = WarmWhite
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = rootStatus.statusMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = WarmMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onRequestRoot,
                            enabled = rootStatus.detectionInfo.suExecutableFound && !isInstalling,
                            modifier = Modifier.testTag("setup_request_root_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AdminPanelSettings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Request Root")
                        }
                    }

                    OutlinedTextField(
                        value = linuxUsername,
                        onValueChange = { linuxUsername = it },
                        label = { Text("Default Ubuntu Linux Username") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("linux_username_input")
                    )
                }
            }

            // Live Installation Progress & Logs
            AnimatedVisibility(visible = installState.stage != InstallStage.IDLE) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = TerminalCharcoal),
                    border = BorderStroke(
                        1.dp,
                        if (installState.stage == InstallStage.FAILED) TerminalRed else UbuntuOrange.copy(alpha = 0.6f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = when (installState.stage) {
                                    InstallStage.COMPLETED -> Icons.Default.CheckCircle
                                    InstallStage.FAILED -> Icons.Default.Error
                                    else -> Icons.Default.Download
                                },
                                contentDescription = "Install progress",
                                tint = when (installState.stage) {
                                    InstallStage.COMPLETED -> TerminalGreen
                                    InstallStage.FAILED -> TerminalRed
                                    else -> UbuntuOrange
                                }
                            )
                            Text(
                                text = installState.statusHeadline,
                                style = MaterialTheme.typography.titleMedium,
                                color = WarmWhite
                            )
                        }

                        if (isInstalling) {
                            LinearProgressIndicator(
                                progress = { installState.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = UbuntuOrange,
                                trackColor = AubergineSurfaceHigh
                            )
                        }

                        if (installState.detailLogs.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.4f))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                installState.detailLogs.takeLast(8).forEach { line ->
                                    Text(
                                        text = line,
                                        fontFamily = UbuntuMonoFontFamily,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (line.startsWith("ERROR")) TerminalRed else Color(0xFFD0D5DD)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Primary Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onStartInstall(selectedRelease, linuxUsername) },
                    enabled = !isInstalling && compatibility.isCompatible,
                    colors = ButtonDefaults.buttonColors(containerColor = UbuntuOrange),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("install_ubuntu_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (rootFsInfo.isInstalled) "Reinstall Ubuntu" else "Install Ubuntu",
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onEnterWorkspace,
                    enabled = !isInstalling,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("open_workspace_button")
                ) {
                    Icon(Icons.Default.Terminal, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (rootFsInfo.isInstalled) "Launch Terminal" else "Open Workspace")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StatusTagChip(label: String) {
    AssistChip(
        onClick = {},
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = WarmWhite
            )
        },
        colors = AssistChipDefaults.assistChipColors(containerColor = AubergineSurface),
        border = BorderStroke(1.dp, AubergineSurfaceHigh)
    )
}
