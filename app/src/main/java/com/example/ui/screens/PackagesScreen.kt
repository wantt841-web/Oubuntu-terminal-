package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.PackageHistoryEntry
import com.example.packages.AptUiState
import com.example.packages.CuratedPackage
import com.example.ui.theme.AubergineDeep
import com.example.ui.theme.AubergineSurface
import com.example.ui.theme.AubergineSurfaceContainer
import com.example.ui.theme.AubergineSurfaceHigh
import com.example.ui.theme.TerminalCharcoal
import com.example.ui.theme.TerminalGreen
import com.example.ui.theme.TerminalRed
import com.example.ui.theme.UbuntuMonoFontFamily
import com.example.ui.theme.UbuntuOrange
import com.example.ui.theme.WarmMuted
import com.example.ui.theme.WarmWhite

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PackagesScreen(
    aptState: AptUiState,
    curatedCatalog: List<CuratedPackage>,
    history: List<PackageHistoryEntry>,
    onAptUpdate: () -> Unit,
    onAptUpgrade: () -> Unit,
    onAptAutoremove: () -> Unit,
    onAptInstall: (String) -> Unit,
    onAptRemove: (String, Boolean) -> Unit,
    onAptSearch: (String) -> Unit,
    onRefreshInstalled: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var selectedSubTab by remember { mutableIntStateOf(0) } // 0=Dev Tools, 1=Search/Installed, 2=History

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AubergineDeep)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Core APT Action Bar
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(
                onClick = onAptUpdate,
                enabled = !aptState.isRunning,
                colors = ButtonDefaults.buttonColors(containerColor = UbuntuOrange),
                modifier = Modifier.testTag("apt_update_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("apt update")
            }
            OutlinedButton(
                onClick = onAptUpgrade,
                enabled = !aptState.isRunning,
                modifier = Modifier.testTag("apt_upgrade_button")
            ) {
                Icon(Icons.Default.SystemUpdateAlt, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("apt upgrade")
            }
            OutlinedButton(
                onClick = onAptAutoremove,
                enabled = !aptState.isRunning
            ) {
                Icon(Icons.Default.CleaningServices, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("autoremove")
            }
        }

        // Package Input & Search / Install / Remove
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Package name or search query") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("apt_package_input")
            )
            Button(
                onClick = { onAptInstall(query) },
                enabled = !aptState.isRunning && query.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = UbuntuOrange),
                modifier = Modifier.testTag("apt_install_button")
            ) {
                Text("Install")
            }
            OutlinedButton(
                onClick = {
                    selectedSubTab = 1
                    onAptSearch(query)
                },
                enabled = !aptState.isRunning && query.isNotBlank()
            ) {
                Icon(Icons.Default.Search, contentDescription = "Search APT")
            }
        }

        // Streaming APT Output Console
        if (aptState.isRunning || aptState.outputLines.isNotEmpty() || aptState.lastError != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = TerminalCharcoal),
                border = BorderStroke(1.dp, if (aptState.lastError != null) TerminalRed else UbuntuOrange.copy(alpha = 0.6f))
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (aptState.isRunning) {
                        Text(
                            text = "Running: ${aptState.activeOperation}",
                            style = MaterialTheme.typography.labelLarge,
                            color = UbuntuOrange
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = UbuntuOrange)
                    }
                    aptState.lastError?.let {
                        Text(text = it, style = MaterialTheme.typography.bodyMedium, color = TerminalRed)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.35f))
                            .padding(8.dp)
                    ) {
                        aptState.outputLines.takeLast(8).forEach { line ->
                            Text(
                                text = line,
                                fontFamily = UbuntuMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFD0D5DD)
                            )
                        }
                    }
                }
            }
        }

        // Sub-tab selector
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Dev Toolchain", "Search & dpkg", "History").forEachIndexed { idx, label ->
                FilterChip(
                    selected = selectedSubTab == idx,
                    onClick = {
                        selectedSubTab = idx
                        if (idx == 1) onRefreshInstalled()
                    },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = UbuntuOrange,
                        selectedLabelColor = WarmWhite
                    )
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (selectedSubTab) {
                0 -> {
                    items(curatedCatalog, key = { it.aptPackageName }) { pkg ->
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
                                        text = "${pkg.displayName} (${pkg.aptPackageName})",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = WarmWhite
                                    )
                                    Text(
                                        text = "${pkg.category} • ${pkg.description}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = WarmMuted
                                    )
                                }
                                Button(
                                    onClick = { onAptInstall(pkg.aptPackageName) },
                                    enabled = !aptState.isRunning,
                                    colors = ButtonDefaults.buttonColors(containerColor = UbuntuOrange)
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = "Install ${pkg.displayName}")
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                OutlinedButton(
                                    onClick = { onAptRemove(pkg.aptPackageName, false) },
                                    enabled = !aptState.isRunning
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove ${pkg.displayName}")
                                }
                            }
                        }
                    }
                }
                1 -> {
                    if (aptState.searchResults.isNotEmpty()) {
                        item {
                            Text("Search Results", style = MaterialTheme.typography.titleMedium, color = UbuntuOrange)
                        }
                        items(aptState.searchResults) { hit ->
                            val pkgId = hit.substringBefore(" - ").trim()
                            Card(colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = hit,
                                        fontFamily = UbuntuMonoFontFamily,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = WarmWhite,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { onAptInstall(pkgId) }, enabled = !aptState.isRunning) {
                                        Text("Install", color = UbuntuOrange)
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
                            Text("Installed Packages (dpkg)", style = MaterialTheme.typography.titleMedium, color = WarmWhite)
                            TextButton(onClick = onRefreshInstalled) { Text("Refresh", color = UbuntuOrange) }
                        }
                    }
                    items(aptState.installedPackages) { line ->
                        val pkgId = line.substringBefore(" ")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(AubergineSurface)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = line,
                                fontFamily = UbuntuMonoFontFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = WarmWhite,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onAptRemove(pkgId, true) }, enabled = !aptState.isRunning) {
                                Text("Purge", color = TerminalRed)
                            }
                        }
                    }
                }
                else -> {
                    items(history, key = { it.id }) { entry ->
                        Card(colors = CardDefaults.cardColors(containerColor = AubergineSurfaceContainer)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${entry.action}: ${entry.packageName}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = WarmWhite
                                    )
                                    Text(
                                        text = if (entry.success) "OK" else "FAILED",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (entry.success) TerminalGreen else TerminalRed
                                    )
                                }
                                Text(
                                    text = "${entry.releaseCodename} • ${entry.logSummary}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
