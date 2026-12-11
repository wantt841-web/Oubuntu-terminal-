package com.example.ui

import android.app.Application
import android.net.Uri
import android.os.Environment
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.UbuntuDroidApp
import com.example.backend.BackendAvailability
import com.example.backend.TerminalProfile
import com.example.compatibility.DeviceCompatibilityProfile
import com.example.data.AppPreferences
import com.example.data.PreferredBackendMode
import com.example.data.PrivilegedAuditLog
import com.example.data.UbuntuRelease
import com.example.files.LinuxFileEntry
import com.example.files.SafDocumentItem
import com.example.installer.InstallProgressState
import com.example.installer.InstalledRootFsInfo
import com.example.network.NetworkSnapshot
import com.example.packages.AptUiState
import com.example.packages.CuratedPackage
import com.example.process.SystemResourceMetrics
import com.example.root.RootStatus
import com.example.terminal.TerminalSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class MainDestination(val route: String, val label: String) {
    TERMINAL("terminal", "Terminal"),
    FILES("files", "Files"),
    PACKAGES("packages", "Packages"),
    PROCESSES("processes", "Processes"),
    ROOT_MANAGER("root_manager", "Root"),
    SETTINGS("settings", "Settings")
}

enum class FileBrowserMode {
    UBUNTU_ROOTFS,
    ANDROID_SAF,
    ANDROID_ROOT
}

data class FilesUiState(
    val mode: FileBrowserMode = FileBrowserMode.UBUNTU_ROOTFS,
    val currentUbuntuPath: String = "/home",
    val currentAndroidRootPath: String = Environment.getExternalStorageDirectory().path,
    val showHidden: Boolean = false,
    val ubuntuEntries: List<LinuxFileEntry> = emptyList(),
    val safEntries: List<SafDocumentItem> = emptyList(),
    val clipboardSourcePath: String? = null,
    val clipboardIsMove: Boolean = false,
    val editingFilePath: String? = null,
    val editingFileContent: String = "",
    val errorMessage: String? = null
)

class UbuntuViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as UbuntuDroidApp).container

    private val _compatibility = MutableStateFlow(container.compatibilityDetector.detect())
    val compatibility: StateFlow<DeviceCompatibilityProfile> = _compatibility.asStateFlow()

    val preferences: StateFlow<AppPreferences> = container.preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val rootStatus: StateFlow<RootStatus> = container.rootPermissionManager.rootStatus
    val networkSnapshot: StateFlow<NetworkSnapshot> = container.networkMonitor.snapshot
    val installState: StateFlow<InstallProgressState> = container.ubuntuInstaller.state
    val terminalSessions: StateFlow<List<TerminalSessionState>> = container.terminalEngine.sessions
    val activeSessionId: StateFlow<String?> = container.terminalEngine.activeSessionId
    val aptState: StateFlow<AptUiState> = container.aptPackageManager.uiState
    val packageHistory = container.aptPackageManager.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val auditLogs: StateFlow<List<PrivilegedAuditLog>> = container.securityManager.auditLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val curatedPackages: List<CuratedPackage> = container.aptPackageManager.devCatalog

    private val _rootFsInfo = MutableStateFlow(refreshRootFsInternal(preferences.value))
    val rootFsInfo: StateFlow<InstalledRootFsInfo> = _rootFsInfo.asStateFlow()

    val backendAvailability: StateFlow<BackendAvailability> = combine(
        preferences,
        rootStatus
    ) { prefs, _ ->
        container.backendManager.evaluateAvailability(prefs)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        container.backendManager.evaluateAvailability(preferences.value)
    )

    private val _filesState = MutableStateFlow(FilesUiState())
    val filesState: StateFlow<FilesUiState> = _filesState.asStateFlow()

    private val _processMetrics = MutableStateFlow(
        SystemResourceMetrics(0L, 0L, 0L, "Tap Refresh to inspect", emptyList(), "Idle")
    )
    val processMetrics: StateFlow<SystemResourceMetrics> = _processMetrics.asStateFlow()

    private val _dnsTestMessage = MutableStateFlow<String?>(null)
    val dnsTestMessage: StateFlow<String?> = _dnsTestMessage.asStateFlow()

    private val _uiNotice = MutableStateFlow<String?>(null)
    val uiNotice: StateFlow<String?> = _uiNotice.asStateFlow()

    private val _showQuickSetup = MutableStateFlow(!_rootFsInfo.value.isInstalled)
    val showQuickSetup: StateFlow<Boolean> = _showQuickSetup.asStateFlow()

    init {
        viewModelScope.launch {
            preferences.collect { prefs ->
                _rootFsInfo.value = refreshRootFsInternal(prefs)
            }
        }
    }

    fun dismissNotice() {
        _uiNotice.value = null
    }

    fun openQuickSetup() {
        refreshSystemInfo()
        _showQuickSetup.value = true
    }

    fun enterWorkspace() {
        _showQuickSetup.value = false
        val info = refreshRootFsInternal(preferences.value)
        _rootFsInfo.value = info
        viewModelScope.launch {
            container.terminalEngine.restoreOrCreateInitialSession(
                rootfsDir = if (info.isInstalled) info.rootfsDir else null,
                prefs = preferences.value
            )
        }
        refreshFiles()
    }

    fun refreshSystemInfo() {
        _compatibility.value = container.compatibilityDetector.detect()
        container.rootPermissionManager.checkRootStatusWithoutPrompt()
        container.networkMonitor.refresh()
        _rootFsInfo.value = refreshRootFsInternal(preferences.value)
    }

    fun selectRelease(release: UbuntuRelease) {
        viewModelScope.launch { container.preferencesRepository.setSelectedRelease(release) }
    }

    fun setPreferredBackend(mode: PreferredBackendMode) {
        viewModelScope.launch { container.preferencesRepository.setPreferredBackendMode(mode) }
    }

    fun setDefaultUser(user: String) {
        viewModelScope.launch { container.preferencesRepository.setDefaultLinuxUser(user) }
    }

    fun setTerminalFontSize(sizeSp: Int) {
        viewModelScope.launch { container.preferencesRepository.setTerminalFontSizeSp(sizeSp) }
    }

    fun setRestoreSessions(restore: Boolean) {
        viewModelScope.launch { container.preferencesRepository.setRestoreSessions(restore) }
    }

    fun saveProxyConfig(httpProxy: String, httpsProxy: String, noProxy: String) {
        viewModelScope.launch {
            container.preferencesRepository.setProxyConfig(httpProxy, httpsProxy, noProxy)
            _uiNotice.value = "Proxy environment variables updated."
        }
    }

    fun requestRootAccess() {
        viewModelScope.launch {
            val status = container.rootPermissionManager.requestRootAccess()
            _uiNotice.value = status.statusMessage
        }
    }

    fun checkRootStatus() {
        val status = container.rootPermissionManager.checkRootStatusWithoutPrompt()
        _uiNotice.value = status.statusMessage
    }

    fun unmountChrootSafely() {
        val dir = _rootFsInfo.value.rootfsDir
        viewModelScope.launch {
            container.backendManager.chrootBackend.unmountSafely(dir)
                .onSuccess { _uiNotice.value = "Chroot mounts released safely." }
                .onFailure { _uiNotice.value = it.message ?: "Unmount failed" }
        }
    }

    fun startUbuntuInstallation(release: UbuntuRelease, linuxUser: String) {
        viewModelScope.launch {
            val compat = container.compatibilityDetector.detect()
            _compatibility.value = compat
            val result = container.ubuntuInstaller.installUbuntu(compat, release, linuxUser)
            result.onSuccess { installedDir ->
                _rootFsInfo.value = container.rootFsManager.inspectRootFs(installedDir, compat.ubuntuTargetArch)
                enterWorkspace()
            }.onFailure { err ->
                _uiNotice.value = err.message ?: "Installation failed"
            }
        }
    }

    fun wipeAndReopenSetup() {
        viewModelScope.launch(Dispatchers.IO) {
            container.terminalEngine.closeAllSessions()
            val dir = _rootFsInfo.value.rootfsDir
            container.rootFsManager.wipeRootFs(dir)
            container.preferencesRepository.setSetupCompleted(false)
            _rootFsInfo.value = refreshRootFsInternal(preferences.value)
            _showQuickSetup.value = true
            _uiNotice.value = "Ubuntu RootFS removed. Ready for clean reinstall."
        }
    }

    // Terminal Actions
    fun createTerminalTab(profile: TerminalProfile) {
        val info = _rootFsInfo.value
        container.terminalEngine.createSession(
            profile = profile,
            rootfsDir = if (info.isInstalled) info.rootfsDir else null,
            prefs = preferences.value
        )
    }

    fun selectTerminalTab(sessionId: String) {
        container.terminalEngine.selectSession(sessionId)
    }

    fun closeTerminalTab(sessionId: String) {
        container.terminalEngine.closeSession(sessionId)
    }

    fun submitTerminalCommand(sessionId: String, command: String) {
        container.terminalEngine.submitCommandLine(sessionId, command)
    }

    fun sendTerminalRaw(sessionId: String, raw: String) {
        container.terminalEngine.sendRawInput(sessionId, raw)
    }

    fun sendTerminalSignal(sessionId: String, ctrlChar: Char) {
        container.terminalEngine.sendControlSignal(sessionId, ctrlChar)
    }

    fun clearTerminal(sessionId: String) {
        container.terminalEngine.clearBuffer(sessionId)
    }

    fun resizeTerminal(sessionId: String, cols: Int, rows: Int) {
        container.terminalEngine.resizeTerminal(sessionId, cols, rows)
    }

    // APT Package Manager Actions
    fun runAptUpdate() = launchApt { rootfs, prefs -> container.aptPackageManager.aptUpdate(rootfs, prefs) }
    fun runAptUpgrade() = launchApt { rootfs, prefs -> container.aptPackageManager.aptUpgrade(rootfs, prefs) }
    fun runAptAutoremove() = launchApt { rootfs, prefs -> container.aptPackageManager.aptAutoremove(rootfs, prefs) }
    fun runAptInstall(pkgs: String) = launchApt { rootfs, prefs -> container.aptPackageManager.aptInstall(rootfs, prefs, pkgs) }
    fun runAptRemove(pkgs: String, purge: Boolean = false) = launchApt { rootfs, prefs ->
        container.aptPackageManager.aptRemove(rootfs, prefs, pkgs, purge)
    }
    fun runAptSearch(query: String) {
        val info = _rootFsInfo.value
        if (!info.isInstalled) {
            _uiNotice.value = "Install Ubuntu RootFS first."
            return
        }
        viewModelScope.launch { container.aptPackageManager.aptSearch(info.rootfsDir, preferences.value, query) }
    }

    fun refreshInstalledPackages() {
        val info = _rootFsInfo.value
        if (!info.isInstalled) return
        viewModelScope.launch { container.aptPackageManager.refreshInstalledPackages(info.rootfsDir, preferences.value) }
    }

    private fun launchApt(block: suspend (File, AppPreferences) -> Result<String>) {
        val info = _rootFsInfo.value
        if (!info.isInstalled) {
            _uiNotice.value = "Install Ubuntu RootFS before running APT."
            return
        }
        viewModelScope.launch {
            block(info.rootfsDir, preferences.value).onFailure { err ->
                _uiNotice.value = err.message ?: "APT error"
            }
        }
    }

    // Files Actions
    fun switchFileMode(mode: FileBrowserMode) {
        _filesState.value = _filesState.value.copy(mode = mode, errorMessage = null)
        refreshFiles()
    }

    fun toggleHiddenFiles() {
        _filesState.value = _filesState.value.copy(showHidden = !_filesState.value.showHidden)
        refreshFiles()
    }

    fun navigateUbuntuTo(path: String) {
        _filesState.value = _filesState.value.copy(currentUbuntuPath = path, errorMessage = null)
        refreshFiles()
    }

    fun navigateAndroidRootTo(path: String) {
        _filesState.value = _filesState.value.copy(currentAndroidRootPath = path, errorMessage = null)
        refreshFiles()
    }

    fun navigateUp() {
        val state = _filesState.value
        if (state.mode == FileBrowserMode.UBUNTU_ROOTFS) {
            val parent = File(state.currentUbuntuPath).parent ?: "/"
            navigateUbuntuTo(parent)
        } else if (state.mode == FileBrowserMode.ANDROID_ROOT) {
            val parent = File(state.currentAndroidRootPath).parent ?: "/"
            navigateAndroidRootTo(parent)
        }
    }

    fun refreshFiles() {
        val state = _filesState.value
        val info = _rootFsInfo.value
        viewModelScope.launch(Dispatchers.IO) {
            when (state.mode) {
                FileBrowserMode.UBUNTU_ROOTFS -> {
                    if (!info.isInstalled) {
                        _filesState.value = state.copy(ubuntuEntries = emptyList(), errorMessage = "Ubuntu RootFS not installed.")
                        return@launch
                    }
                    container.fileManager.listUbuntuDirectory(info.rootfsDir, state.currentUbuntuPath, state.showHidden)
                        .onSuccess { list ->
                            _filesState.value = _filesState.value.copy(ubuntuEntries = list, errorMessage = null)
                        }
                        .onFailure { err ->
                            _filesState.value = _filesState.value.copy(errorMessage = err.message)
                        }
                }
                FileBrowserMode.ANDROID_SAF -> {
                    val uriText = preferences.value.safTreeUri
                    if (uriText.isBlank()) {
                        _filesState.value = _filesState.value.copy(safEntries = emptyList(), errorMessage = null)
                        return@launch
                    }
                    container.fileManager.listSafTree(uriText.toUri())
                        .onSuccess { items ->
                            _filesState.value = _filesState.value.copy(safEntries = items, errorMessage = null)
                        }
                        .onFailure { err ->
                            _filesState.value = _filesState.value.copy(errorMessage = err.message)
                        }
                }
                FileBrowserMode.ANDROID_ROOT -> {
                    container.fileManager.listPrivilegedAndroidDirectory(state.currentAndroidRootPath)
                        .onSuccess { list ->
                            _filesState.value = _filesState.value.copy(ubuntuEntries = list, errorMessage = null)
                        }
                        .onFailure { err ->
                            _filesState.value = _filesState.value.copy(ubuntuEntries = emptyList(), errorMessage = err.message)
                        }
                }
            }
        }
    }

    fun onSafFolderPicked(uri: Uri) {
        viewModelScope.launch {
            container.preferencesRepository.setSafTreeUri(uri.toString())
            refreshFiles()
        }
    }

    fun createUbuntuItem(name: String, isDir: Boolean) {
        val info = _rootFsInfo.value
        if (!info.isInstalled) return
        viewModelScope.launch(Dispatchers.IO) {
            container.fileManager.createFileOrFolder(info.rootfsDir, _filesState.value.currentUbuntuPath, name, isDir)
                .onSuccess { refreshFiles() }
                .onFailure { _uiNotice.value = it.message }
        }
    }

    fun deleteUbuntuItem(ubuntuPath: String) {
        val info = _rootFsInfo.value
        if (!info.isInstalled) return
        viewModelScope.launch(Dispatchers.IO) {
            container.fileManager.deleteEntry(info.rootfsDir, ubuntuPath)
                .onSuccess {
                    _uiNotice.value = "Deleted $ubuntuPath"
                    refreshFiles()
                }
                .onFailure { _uiNotice.value = it.message }
        }
    }

    fun stageFileClipboard(path: String, isMove: Boolean) {
        _filesState.value = _filesState.value.copy(clipboardSourcePath = path, clipboardIsMove = isMove)
        _uiNotice.value = "${if (isMove) "Cut" else "Copied"} $path — navigate to destination and tap Paste."
    }

    fun pasteClipboardHere() {
        val state = _filesState.value
        val src = state.clipboardSourcePath ?: return
        val info = _rootFsInfo.value
        if (!info.isInstalled) return
        viewModelScope.launch(Dispatchers.IO) {
            val res = if (state.clipboardIsMove) {
                container.fileManager.moveEntry(info.rootfsDir, src, state.currentUbuntuPath)
            } else {
                container.fileManager.copyEntry(info.rootfsDir, src, state.currentUbuntuPath)
            }
            res.onSuccess {
                _filesState.value = _filesState.value.copy(clipboardSourcePath = null)
                _uiNotice.value = "File operation completed."
                refreshFiles()
            }.onFailure { _uiNotice.value = it.message }
        }
    }

    fun openFileEditor(ubuntuPath: String) {
        val info = _rootFsInfo.value
        if (!info.isInstalled) return
        viewModelScope.launch(Dispatchers.IO) {
            container.fileManager.readTextFile(info.rootfsDir, ubuntuPath)
                .onSuccess { text ->
                    _filesState.value = _filesState.value.copy(editingFilePath = ubuntuPath, editingFileContent = text)
                }
                .onFailure { _uiNotice.value = it.message }
        }
    }

    fun saveEditedFile(newContent: String) {
        val path = _filesState.value.editingFilePath ?: return
        val info = _rootFsInfo.value
        if (!info.isInstalled) return
        viewModelScope.launch(Dispatchers.IO) {
            container.fileManager.writeTextFile(info.rootfsDir, path, newContent)
                .onSuccess {
                    _filesState.value = _filesState.value.copy(editingFilePath = null, editingFileContent = "")
                    _uiNotice.value = "Saved $path"
                    refreshFiles()
                }
                .onFailure { _uiNotice.value = it.message }
        }
    }

    fun closeFileEditor() {
        _filesState.value = _filesState.value.copy(editingFilePath = null, editingFileContent = "")
    }

    // Process & Network Actions
    fun refreshProcessesAndNetwork() {
        container.networkMonitor.refresh()
        val info = _rootFsInfo.value
        if (info.isInstalled) {
            container.networkMonitor.syncUbuntuResolvConf(info.rootfsDir)
        }
        viewModelScope.launch {
            _processMetrics.value = container.processManager.collectMetrics(
                rootfsDir = if (info.isInstalled) info.rootfsDir else null,
                prefs = preferences.value
            )
        }
    }

    fun killProcess(pid: Int, forceKill: Boolean) {
        val info = _rootFsInfo.value
        if (!info.isInstalled) return
        viewModelScope.launch {
            container.processManager.sendSignal(info.rootfsDir, preferences.value, pid, if (forceKill) "KILL" else "TERM")
                .onSuccess {
                    _uiNotice.value = "Sent SIG${if (forceKill) "KILL" else "TERM"} to PID $pid"
                    refreshProcessesAndNetwork()
                }
                .onFailure { _uiNotice.value = it.message }
        }
    }

    fun testDnsResolution() {
        viewModelScope.launch(Dispatchers.IO) {
            val info = _rootFsInfo.value
            if (info.isInstalled) container.networkMonitor.syncUbuntuResolvConf(info.rootfsDir)
            container.networkMonitor.testDnsResolution("ports.ubuntu.com")
                .onSuccess { _dnsTestMessage.value = "DNS OK: $it" }
                .onFailure { _dnsTestMessage.value = "DNS Failed: ${it.message}" }
        }
    }

    // Advanced Linux Config Helpers
    fun addUbuntuUser(username: String) {
        val info = _rootFsInfo.value
        if (!info.isInstalled) return
        val clean = container.securityManager.sanitizeUsername(username)
        if (clean.isBlank()) {
            _uiNotice.value = "Invalid Linux username."
            return
        }
        viewModelScope.launch {
            val backend = container.backendManager.activeBackend(preferences.value)
            if (backend == null) {
                _uiNotice.value = backendAvailability.value.diagnosticMessage
                return@launch
            }
            val env = container.backendManager.buildEnvironment(info.rootfsDir, preferences.value)
            backend.runCommand("useradd -m -s /bin/bash $clean || id $clean", asRoot = true, env = env)
                .onSuccess { res ->
                    if (res.exitCode == 0) {
                        container.preferencesRepository.setDefaultLinuxUser(clean)
                        _uiNotice.value = "Linux user '$clean' configured."
                    } else {
                        _uiNotice.value = res.output.ifBlank { "useradd failed (${res.exitCode})" }
                    }
                }
                .onFailure { _uiNotice.value = it.message }
        }
    }

    fun readAptSourcesList(): String {
        val info = _rootFsInfo.value
        if (!info.isInstalled) return ""
        return runCatching { File(info.rootfsDir, "etc/apt/sources.list").readText() }.getOrDefault("")
    }

    fun saveAptSourcesList(content: String) {
        val info = _rootFsInfo.value
        if (!info.isInstalled) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { File(info.rootfsDir, "etc/apt/sources.list").writeText(content) }
                .onSuccess { _uiNotice.value = "Updated /etc/apt/sources.list" }
                .onFailure { _uiNotice.value = it.message }
        }
    }

    fun readBashrc(): String {
        val info = _rootFsInfo.value
        if (!info.isInstalled) return ""
        val user = preferences.value.defaultLinuxUser
        val f = File(info.rootfsDir, "home/$user/.bashrc")
        return runCatching { if (f.exists()) f.readText() else File(info.rootfsDir, "root/.bashrc").readText() }
            .getOrDefault("")
    }

    fun saveBashrc(content: String) {
        val info = _rootFsInfo.value
        if (!info.isInstalled) return
        viewModelScope.launch(Dispatchers.IO) {
            val user = preferences.value.defaultLinuxUser
            runCatching {
                File(info.rootfsDir, "home/$user/.bashrc").apply { parentFile?.mkdirs(); writeText(content) }
                File(info.rootfsDir, "root/.bashrc").writeText(content)
            }.onSuccess { _uiNotice.value = "Saved .bashrc profile." }
                .onFailure { _uiNotice.value = it.message }
        }
    }

    fun clearAuditLogs() {
        viewModelScope.launch { container.securityManager.clearAuditLogs() }
    }

    private fun refreshRootFsInternal(prefs: AppPreferences): InstalledRootFsInfo {
        val arch = _compatibility.value.ubuntuTargetArch
        val found = container.rootFsManager.findAnyInstalledRootFs(prefs.selectedRelease, arch)
            ?: container.rootFsManager.activeRootfsDir(prefs.selectedRelease, arch)
        return container.rootFsManager.inspectRootFs(found, arch)
    }
}
