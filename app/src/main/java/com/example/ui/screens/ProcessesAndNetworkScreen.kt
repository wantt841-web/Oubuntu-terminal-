package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.network.NetworkSnapshot
import com.example.process.LinuxProcessInfo
import com.example.process.SystemResourceMetrics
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

@Composable
fun ProcessesAndNetworkScreen(
    networkSnapshot: NetworkSnapshot,
    metrics: SystemResourceMetrics,
    dnsTestMessage: String?,
    onRefresh: () -> Unit,
    onTestDns: () -> Unit,
    onKillProcess: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var killTarget by remember { mutableStateOf<LinuxProcessInfo?>(null) }

    LaunchedEffect(Unit) {
        onRefresh()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AubergineDeep)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Network Status Section (Requirement 15)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                border = BorderStroke(1.dp, if (networkSnapshot.isConnected) TerminalGreen.copy(alpha = 0.5f) else TerminalAmber)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                imageVector = if (networkSnapshot.isConnected) Icons.Default.Wifi else Icons.Default.WifiOff,
                                contentDescription = "Network status",
                                tint = if (networkSnapshot.isConnected) TerminalGreen else TerminalRed
                            )
                            Text(
                                text = "Network Status • ${if (networkSnapshot.isConnected) "Connected" else "Disconnected"}",
                                style = MaterialTheme.typography.titleMedium,
                                color = WarmWhite
                            )
                        }
                        OutlinedButton(onClick = onTestDns, modifier = Modifier.testTag("test_dns_button")) {
                            Icon(Icons.Default.Dns, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test DNS")
                        }
                    }

                    Text(
                        text = "Transport: ${networkSnapshot.transport.name} • Internet: ${if (networkSnapshot.hasInternetCapability) "Available" else "Unavailable"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = WarmMuted
                    )
                    Text(
                        text = "DNS Status: ${networkSnapshot.dnsStatusLabel} (${networkSnapshot.dnsServers.joinToString(", ").ifBlank { "1.1.1.1, 8.8.8.8" }})",
                        fontFamily = UbuntuMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = WarmWhite
                    )
                    Text(
                        text = "IPv4: ${networkSnapshot.ipv4Address ?: "None"} • IPv6: ${networkSnapshot.ipv6Address ?: "None"}",
                        fontFamily = UbuntuMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = WarmMuted
                    )
                    Text(
                        text = "Download Status: ${networkSnapshot.downloadStatus}",
                        style = MaterialTheme.typography.labelMedium,
                        color = UbuntuOrange
                    )
                    dnsTestMessage?.let { msg ->
                        Text(
                            text = msg,
                            fontFamily = UbuntuMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (msg.startsWith("DNS OK")) TerminalGreen else TerminalRed
                        )
                    }
                }
            }
        }

        // Memory & Storage Telemetry
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                border = BorderStroke(1.dp, AubergineSurfaceHigh)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Memory, contentDescription = "Memory", tint = UbuntuOrange)
                            Text("Memory & Disk Usage", style = MaterialTheme.typography.titleMedium, color = WarmWhite)
                        }
                        OutlinedButton(onClick = onRefresh, modifier = Modifier.testTag("refresh_processes_button")) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Refresh")
                        }
                    }

                    val ramFrac = if (metrics.totalRamMb > 0) {
                        (metrics.usedRamMb.toFloat() / metrics.totalRamMb.toFloat()).coerceIn(0f, 1f)
                    } else 0f

                    Text(
                        text = "RAM: ${metrics.usedRamMb} MB used / ${metrics.totalRamMb} MB total (${metrics.freeRamMb} MB free)",
                        fontFamily = UbuntuMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = WarmWhite
                    )
                    LinearProgressIndicator(
                        progress = { ramFrac },
                        modifier = Modifier.fillMaxWidth(),
                        color = UbuntuOrange,
                        trackColor = AubergineSurfaceHigh
                    )

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Storage, contentDescription = "Disk", tint = WarmMuted)
                        Text(
                            text = metrics.rootfsDiskSummary,
                            fontFamily = UbuntuMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = WarmMuted
                        )
                    }
                    Text(
                        text = metrics.sourceNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = TerminalAmber
                    )
                }
            }
        }

        item {
            Text(
                text = "Linux Processes (${metrics.processes.size})",
                style = MaterialTheme.typography.titleMedium,
                color = WarmWhite
            )
        }

        if (metrics.processes.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer)) {
                    Text(
                        text = "No live Linux processes captured yet. Ensure Ubuntu RootFS is installed and an execution backend (Chroot or PRoot) is active.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = WarmMuted,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(metrics.processes, key = { it.pid }) { proc ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer),
                    border = BorderStroke(1.dp, AubergineSurfaceHigh)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${proc.command} (PID ${proc.pid})",
                                style = MaterialTheme.typography.titleMedium,
                                color = WarmWhite
                            )
                            Text(
                                text = "user=${proc.user} • cpu=${proc.cpuPercent}% • mem=${proc.memPercent}% • stat=${proc.state}",
                                fontFamily = UbuntuMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmMuted
                            )
                        }
                        TextButton(onClick = { killTarget = proc }) {
                            Icon(Icons.Default.Close, contentDescription = "Stop PID ${proc.pid}", tint = TerminalRed)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Signal", color = TerminalRed)
                        }
                    }
                }
            }
        }
    }

    killTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { killTarget = null },
            title = { Text("Send Signal to PID ${target.pid}") },
            text = { Text("Terminate process '${target.command}' (user: ${target.user}) inside Ubuntu?") },
            confirmButton = {
                Button(
                    onClick = {
                        onKillProcess(target.pid, false)
                        killTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = UbuntuOrange)
                ) { Text("SIGTERM") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            onKillProcess(target.pid, true)
                            killTarget = null
                        }
                    ) { Text("SIGKILL", color = TerminalRed) }
                    TextButton(onClick = { killTarget = null }) { Text("Cancel") }
                }
            }
        )
    }
}
