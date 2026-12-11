package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.MainDestination
import com.example.ui.UbuntuViewModel
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.PackagesScreen
import com.example.ui.screens.ProcessesAndNetworkScreen
import com.example.ui.screens.QuickSetupScreen
import com.example.ui.screens.RootManagerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TerminalScreen
import com.example.ui.theme.AubergineDeep
import com.example.ui.theme.AubergineSurface
import com.example.ui.theme.AubergineSurfaceContainer
import com.example.ui.theme.TerminalAmber
import com.example.ui.theme.TerminalGreen
import com.example.ui.theme.UbuntuDroidTheme
import com.example.ui.theme.UbuntuOrange
import com.example.ui.theme.WarmMuted
import com.example.ui.theme.WarmWhite

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            UbuntuDroidTheme {
                UbuntuDroidRootApp()
            }
        }
    }
}

@Composable
fun UbuntuDroidRootApp(viewModel: UbuntuViewModel = viewModel()) {
    val compatibility by viewModel.compatibility.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val rootStatus by viewModel.rootStatus.collectAsStateWithLifecycle()
    val networkSnapshot by viewModel.networkSnapshot.collectAsStateWithLifecycle()
    val installState by viewModel.installState.collectAsStateWithLifecycle()
    val rootFsInfo by viewModel.rootFsInfo.collectAsStateWithLifecycle()
    val backendAvailability by viewModel.backendAvailability.collectAsStateWithLifecycle()
    val terminalSessions by viewModel.terminalSessions.collectAsStateWithLifecycle()
    val activeSessionId by viewModel.activeSessionId.collectAsStateWithLifecycle()
    val aptState by viewModel.aptState.collectAsStateWithLifecycle()
    val packageHistory by viewModel.packageHistory.collectAsStateWithLifecycle()
    val filesState by viewModel.filesState.collectAsStateWithLifecycle()
    val processMetrics by viewModel.processMetrics.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val dnsTestMessage by viewModel.dnsTestMessage.collectAsStateWithLifecycle()
    val uiNotice by viewModel.uiNotice.collectAsStateWithLifecycle()
    val showQuickSetup by viewModel.showQuickSetup.collectAsStateWithLifecycle()

    var currentDestination by remember { mutableStateOf(MainDestination.TERMINAL) }
    var terminalFullscreen by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiNotice) {
        uiNotice?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissNotice()
        }
    }

    if (showQuickSetup) {
        BackHandler(enabled = rootFsInfo.isInstalled) {
            viewModel.enterWorkspace()
        }
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = AubergineDeep
        ) { innerPadding ->
            QuickSetupScreen(
                compatibility = compatibility,
                preferences = preferences,
                rootStatus = rootStatus,
                networkSnapshot = networkSnapshot,
                installState = installState,
                rootFsInfo = rootFsInfo,
                onRefreshDetection = viewModel::refreshSystemInfo,
                onSelectRelease = viewModel::selectRelease,
                onSelectBackendMode = viewModel::setPreferredBackend,
                onRequestRoot = viewModel::requestRootAccess,
                onStartInstall = viewModel::startUbuntuInstallation,
                onEnterWorkspace = viewModel::enterWorkspace,
                modifier = Modifier.padding(innerPadding)
            )
        }
        return
    }

    if (currentDestination != MainDestination.TERMINAL) {
        BackHandler {
            currentDestination = MainDestination.TERMINAL
        }
    }

    if (terminalFullscreen && currentDestination == MainDestination.TERMINAL) {
        BackHandler { terminalFullscreen = false }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(AubergineDeep)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = AubergineDeep,
            topBar = {
                if (!terminalFullscreen) {
                    Surface(
                        color = AubergineSurface,
                        tonalElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Terminal • ${rootFsInfo.releaseCodename.uppercase()}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = WarmWhite
                                )
                                Text(
                                    text = "${compatibility.ubuntuTargetArch.ubuntuArch} • ${backendAvailability.selectedKind.displayName} • UID ${rootStatus.effectiveUid}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmMuted
                                )
                            }
                            Text(
                                text = if (networkSnapshot.isConnected) networkSnapshot.transport.name else "OFFLINE",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (networkSnapshot.isConnected) TerminalGreen else TerminalAmber
                            )
                        }
                    }
                }
            },
            bottomBar = {
                if (!useRail && !terminalFullscreen) {
                    NavigationBar(
                        containerColor = AubergineSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        MainDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                icon = {
                                    Icon(
                                        imageVector = iconFor(dest, selected),
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = WarmWhite,
                                    selectedTextColor = UbuntuOrange,
                                    indicatorColor = UbuntuOrange,
                                    unselectedIconColor = WarmMuted,
                                    unselectedTextColor = WarmMuted
                                ),
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !terminalFullscreen) {
                    NavigationRail(
                        containerColor = AubergineSurfaceContainer,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        MainDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                icon = {
                                    Icon(
                                        imageVector = iconFor(dest, selected),
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = WarmWhite,
                                    selectedTextColor = UbuntuOrange,
                                    indicatorColor = UbuntuOrange,
                                    unselectedIconColor = WarmMuted,
                                    unselectedTextColor = WarmMuted
                                ),
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(1.dp))
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (currentDestination) {
                        MainDestination.TERMINAL -> TerminalScreen(
                            sessions = terminalSessions,
                            activeSessionId = activeSessionId,
                            fontSizeSp = preferences.terminalFontSizeSp,
                            isFullscreen = terminalFullscreen,
                            onToggleFullscreen = { terminalFullscreen = !terminalFullscreen },
                            onSelectTab = viewModel::selectTerminalTab,
                            onCreateTab = viewModel::createTerminalTab,
                            onCloseTab = viewModel::closeTerminalTab,
                            onSubmitCommand = viewModel::submitTerminalCommand,
                            onSendRaw = viewModel::sendTerminalRaw,
                            onSendSignal = viewModel::sendTerminalSignal,
                            onClearBuffer = viewModel::clearTerminal,
                            onChangeFontSize = viewModel::setTerminalFontSize,
                            onResizeTerminal = viewModel::resizeTerminal
                        )
                        MainDestination.FILES -> FilesScreen(
                            filesState = filesState,
                            rootFsInfo = rootFsInfo,
                            safTreeUri = preferences.safTreeUri,
                            onSwitchMode = viewModel::switchFileMode,
                            onToggleHidden = viewModel::toggleHiddenFiles,
                            onNavigateUbuntu = viewModel::navigateUbuntuTo,
                            onNavigateAndroidRoot = viewModel::navigateAndroidRootTo,
                            onNavigateUp = viewModel::navigateUp,
                            onRefresh = viewModel::refreshFiles,
                            onSafFolderPicked = viewModel::onSafFolderPicked,
                            onCreateItem = viewModel::createUbuntuItem,
                            onDeleteItem = viewModel::deleteUbuntuItem,
                            onStageClipboard = viewModel::stageFileClipboard,
                            onPasteHere = viewModel::pasteClipboardHere,
                            onOpenEditor = viewModel::openFileEditor,
                            onSaveEditor = viewModel::saveEditedFile,
                            onCloseEditor = viewModel::closeFileEditor
                        )
                        MainDestination.PACKAGES -> PackagesScreen(
                            aptState = aptState,
                            curatedCatalog = viewModel.curatedPackages,
                            history = packageHistory,
                            onAptUpdate = viewModel::runAptUpdate,
                            onAptUpgrade = viewModel::runAptUpgrade,
                            onAptAutoremove = viewModel::runAptAutoremove,
                            onAptInstall = viewModel::runAptInstall,
                            onAptRemove = viewModel::runAptRemove,
                            onAptSearch = viewModel::runAptSearch,
                            onRefreshInstalled = viewModel::refreshInstalledPackages
                        )
                        MainDestination.PROCESSES -> ProcessesAndNetworkScreen(
                            networkSnapshot = networkSnapshot,
                            metrics = processMetrics,
                            dnsTestMessage = dnsTestMessage,
                            onRefresh = viewModel::refreshProcessesAndNetwork,
                            onTestDns = viewModel::testDnsResolution,
                            onKillProcess = viewModel::killProcess
                        )
                        MainDestination.ROOT_MANAGER -> RootManagerScreen(
                            rootStatus = rootStatus,
                            auditLogs = auditLogs,
                            onRequestRoot = viewModel::requestRootAccess,
                            onCheckRoot = viewModel::checkRootStatus,
                            onUnmountChroot = viewModel::unmountChrootSafely,
                            onClearAuditLogs = viewModel::clearAuditLogs
                        )
                        MainDestination.SETTINGS -> SettingsScreen(
                            compatibility = compatibility,
                            preferences = preferences,
                            rootStatus = rootStatus,
                            rootFsInfo = rootFsInfo,
                            backendAvailability = backendAvailability,
                            readBashrc = viewModel::readBashrc,
                            readSourcesList = viewModel::readAptSourcesList,
                            onSaveBashrc = viewModel::saveBashrc,
                            onSaveSourcesList = viewModel::saveAptSourcesList,
                            onAddUbuntuUser = viewModel::addUbuntuUser,
                            onSelectBackendMode = viewModel::setPreferredBackend,
                            onChangeFontSize = viewModel::setTerminalFontSize,
                            onToggleRestoreSessions = viewModel::setRestoreSessions,
                            onSaveProxy = viewModel::saveProxyConfig,
                            onOpenQuickSetup = viewModel::openQuickSetup,
                            onWipeRootFs = viewModel::wipeAndReopenSetup
                        )
                    }
                }
            }
        }
    }
}

private fun iconFor(dest: MainDestination, selected: Boolean) = when (dest) {
    MainDestination.TERMINAL -> if (selected) Icons.Filled.Terminal else Icons.Outlined.Terminal
    MainDestination.FILES -> if (selected) Icons.Filled.Folder else Icons.Outlined.Folder
    MainDestination.PACKAGES -> if (selected) Icons.Filled.Inventory2 else Icons.Outlined.Inventory2
    MainDestination.PROCESSES -> if (selected) Icons.Filled.Memory else Icons.Outlined.Memory
    MainDestination.ROOT_MANAGER -> if (selected) Icons.Filled.AdminPanelSettings else Icons.Outlined.AdminPanelSettings
    MainDestination.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
}
