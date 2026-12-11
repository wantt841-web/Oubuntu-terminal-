package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Eject
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.PrivilegedAuditLog
import com.example.root.RootAuthorizationState
import com.example.root.RootStatus
import com.example.ui.theme.AubergineDeep
import com.example.ui.theme.AubergineSurfaceContainer
import com.example.ui.theme.AubergineSurfaceHigh
import com.example.ui.theme.TerminalAmber
import com.example.ui.theme.TerminalGreen
import com.example.ui.theme.TerminalRed
import com.example.ui.theme.UbuntuMonoFontFamily
import com.example.ui.theme.UbuntuOrange
import com.example.ui.theme.WarmMuted
import com.example.ui.theme.WarmWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RootManagerScreen(
    rootStatus: RootStatus,
    auditLogs: List<PrivilegedAuditLog>,
    onRequestRoot: () -> Unit,
    onCheckRoot: () -> Unit,
    onUnmountChroot: () -> Unit,
    onClearAuditLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmUnmount by remember { mutableStateOf(false) }
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AubergineDeep)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                border = BorderStroke(
                    1.dp,
                    if (rootStatus.isRootGranted) TerminalGreen else UbuntuOrange
                )
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = if (rootStatus.isRootGranted) Icons.Default.VerifiedUser else Icons.Default.Security,
                            contentDescription = "Root permission status",
                            tint = if (rootStatus.isRootGranted) TerminalGreen else UbuntuOrange
                        )
                        Text(
                            text = "Root Permission Manager",
                            style = MaterialTheme.typography.titleLarge,
                            color = WarmWhite
                        )
                    }

                    Text(
                        text = rootStatus.statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (rootStatus.isRootGranted) TerminalGreen else WarmMuted
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StatusRow("Authorization", rootStatus.authorizationState.name)
                        StatusRow("Root Manager", rootStatus.detectionInfo.rootManagerType.displayName)
                        StatusRow("su Binary", rootStatus.detectionInfo.suBinaryPath ?: "Not found")
                        StatusRow("Effective UID", "${rootStatus.effectiveUid}${if (rootStatus.effectiveUid == 0) " (root)" else " (unprivileged)"}")
                        StatusRow("SELinux Status", rootStatus.selinuxMode.name)
                        StatusRow("CHROOT Compatibility", rootStatus.chrootCheckDetail)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRequestRoot,
                            enabled = rootStatus.authorizationState != RootAuthorizationState.REQUESTING,
                            colors = ButtonDefaults.buttonColors(containerColor = UbuntuOrange),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("request_root_access_button")
                        ) {
                            Icon(Icons.Default.AdminPanelSettings, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("REQUEST ROOT ACCESS")
                        }
                        OutlinedButton(
                            onClick = onCheckRoot,
                            modifier = Modifier.testTag("check_root_status_button")
                        ) {
                            Text("Check Status")
                        }
                    }

                    if (rootStatus.isRootGranted) {
                        OutlinedButton(
                            onClick = { confirmUnmount = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Eject, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Safely Unmount Chroot Filesystems")
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Privileged Operation Audit Log", style = MaterialTheme.typography.titleMedium, color = WarmWhite)
                TextButton(onClick = onClearAuditLogs) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear logs", tint = WarmMuted)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Clear", color = WarmMuted)
                }
            }
        }

        if (auditLogs.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer)) {
                    Text(
                        text = "No privileged operations recorded yet. Root requests and chroot commands appear here with UID and outcome.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = WarmMuted,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(auditLogs, key = { it.id }) { log ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                    border = BorderStroke(1.dp, AubergineSurfaceHigh)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(log.action, style = MaterialTheme.typography.labelLarge, color = WarmWhite)
                            Text(
                                text = "${timeFormatter.format(Date(log.timestampMs))} • ${log.outcome}",
                                fontFamily = UbuntuMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (log.authorized) TerminalGreen else TerminalAmber
                            )
                        }
                        Text(
                            text = "profile=${log.profile} • uid=${log.effectiveUid} • target=${log.target}",
                            fontFamily = UbuntuMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmMuted
                        )
                    }
                }
            }
        }
    }

    if (confirmUnmount) {
        AlertDialog(
            onDismissRequest = { confirmUnmount = false },
            title = { Text("Unmount Chroot Mounts?") },
            text = { Text("Safely unmount /proc, /sys, /dev, /dev/pts, and /mnt/sdcard inside the Ubuntu RootFS?") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmUnmount = false
                        onUnmountChroot()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = UbuntuOrange)
                ) { Text("Unmount") }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnmount = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StatusRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = WarmMuted)
        Text(text = value, fontFamily = UbuntuMonoFontFamily, style = MaterialTheme.typography.labelMedium, color = WarmWhite)
    }
}
