package com.example.packages

import com.example.backend.BackendManager
import com.example.data.AppPreferences
import com.example.data.PackageHistoryDao
import com.example.data.PackageHistoryEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class CuratedPackage(
    val aptPackageName: String,
    val displayName: String,
    val category: String,
    val description: String
)

data class AptUiState(
    val isRunning: Boolean = false,
    val activeOperation: String = "",
    val outputLines: List<String> = emptyList(),
    val installedPackages: List<String> = emptyList(),
    val searchResults: List<String> = emptyList(),
    val lastError: String? = null
)

class AptPackageManager(
    private val backendManager: BackendManager,
    private val packageHistoryDao: PackageHistoryDao
) {
    val history: Flow<List<PackageHistoryEntry>> = packageHistoryDao.observeHistory()

    private val _uiState = MutableStateFlow(AptUiState())
    val uiState: StateFlow<AptUiState> = _uiState.asStateFlow()

    val devCatalog: List<CuratedPackage> = listOf(
        CuratedPackage("python3", "Python 3", "Languages", "Python 3 interpreter, pip & venv"),
        CuratedPackage("python3-pip", "Python Pip", "Languages", "Python package installer"),
        CuratedPackage("python3-venv", "Python Venv", "Languages", "Isolated Python virtual environments"),
        CuratedPackage("git", "Git", "VCS", "Distributed version control system"),
        CuratedPackage("gcc", "GCC", "Compilers", "GNU C compiler toolchain"),
        CuratedPackage("g++", "G++", "Compilers", "GNU C++ compiler toolchain"),
        CuratedPackage("make", "Make", "Build", "GNU Make build automation"),
        CuratedPackage("cmake", "CMake", "Build", "Cross-platform build system generator"),
        CuratedPackage("nodejs", "Node.js", "Languages", "JavaScript runtime & npm ecosystem"),
        CuratedPackage("php", "PHP", "Languages", "PHP CLI scripting language"),
        CuratedPackage("ruby", "Ruby", "Languages", "Ruby interpreter and gems"),
        CuratedPackage("perl", "Perl", "Languages", "Perl 5 system scripting"),
        CuratedPackage("openssh-client", "OpenSSH Client", "Networking", "SSH, SCP, and SFTP client"),
        CuratedPackage("curl", "cURL", "Networking", "HTTP/HTTPS transfer utility"),
        CuratedPackage("wget", "Wget", "Networking", "Resumable HTTP/FTP retriever"),
        CuratedPackage("nano", "Nano", "Editors", "Friendly terminal text editor"),
        CuratedPackage("vim", "Vim", "Editors", "Vi IMproved modal text editor"),
        CuratedPackage("tar", "Tar", "Archives", "GNU tape archive utility"),
        CuratedPackage("zip", "Zip", "Archives", "PKZIP compression utility"),
        CuratedPackage("unzip", "Unzip", "Archives", "ZIP archive extractor")
    )

    suspend fun aptUpdate(rootfsDir: File, prefs: AppPreferences): Result<String> {
        return runAptCommand(
            rootfsDir = rootfsDir,
            prefs = prefs,
            actionLabel = "apt update",
            pkgName = "repositories",
            cmd = "apt-get update"
        )
    }

    suspend fun aptUpgrade(rootfsDir: File, prefs: AppPreferences): Result<String> {
        return runAptCommand(
            rootfsDir = rootfsDir,
            prefs = prefs,
            actionLabel = "apt upgrade",
            pkgName = "system-upgrade",
            cmd = "apt-get upgrade -y"
        )
    }

    suspend fun aptInstall(rootfsDir: File, prefs: AppPreferences, packages: String): Result<String> {
        val sanitized = sanitizePkgArgs(packages)
        if (sanitized.isBlank()) return Result.failure(IllegalArgumentException("Enter a valid package name."))
        return runAptCommand(
            rootfsDir = rootfsDir,
            prefs = prefs,
            actionLabel = "apt install",
            pkgName = sanitized,
            cmd = "apt-get install -y $sanitized"
        ).also {
            refreshInstalledPackages(rootfsDir, prefs)
        }
    }

    suspend fun aptRemove(rootfsDir: File, prefs: AppPreferences, packages: String, purge: Boolean = false): Result<String> {
        val sanitized = sanitizePkgArgs(packages)
        if (sanitized.isBlank()) return Result.failure(IllegalArgumentException("Enter a valid package name."))
        val verb = if (purge) "purge" else "remove"
        return runAptCommand(
            rootfsDir = rootfsDir,
            prefs = prefs,
            actionLabel = "apt $verb",
            pkgName = sanitized,
            cmd = "apt-get $verb -y $sanitized"
        ).also {
            refreshInstalledPackages(rootfsDir, prefs)
        }
    }

    suspend fun aptAutoremove(rootfsDir: File, prefs: AppPreferences): Result<String> {
        return runAptCommand(
            rootfsDir = rootfsDir,
            prefs = prefs,
            actionLabel = "apt autoremove",
            pkgName = "unused-dependencies",
            cmd = "apt-get autoremove -y"
        ).also {
            refreshInstalledPackages(rootfsDir, prefs)
        }
    }

    suspend fun aptSearch(rootfsDir: File, prefs: AppPreferences, query: String): Result<List<String>> {
        val sanitized = sanitizePkgArgs(query)
        if (sanitized.isBlank()) return Result.success(emptyList())
        val backend = backendManager.activeBackend(prefs)
            ?: return Result.failure(IllegalStateException(backendManager.evaluateAvailability(prefs).diagnosticMessage))

        _uiState.value = _uiState.value.copy(isRunning = true, activeOperation = "apt-cache search $sanitized", lastError = null)
        val env = backendManager.buildEnvironment(rootfsDir, prefs)
        val result = backend.runCommand("apt-cache search $sanitized | head -n 60", asRoot = true, env = env)
        return result.fold(
            onSuccess = { res ->
                val hits = res.output.lines().map { it.trim() }.filter { it.isNotBlank() }
                _uiState.value = _uiState.value.copy(isRunning = false, searchResults = hits)
                Result.success(hits)
            },
            onFailure = { err ->
                _uiState.value = _uiState.value.copy(isRunning = false, lastError = err.message)
                Result.failure(err)
            }
        )
    }

    suspend fun refreshInstalledPackages(rootfsDir: File, prefs: AppPreferences) {
        val backend = backendManager.activeBackend(prefs) ?: return
        val env = backendManager.buildEnvironment(rootfsDir, prefs)
        val res = backend.runCommand("dpkg-query -W -f='\${Package} \${Version}\\n' | sort", asRoot = false, env = env)
        res.onSuccess { out ->
            val list = out.output.lines().filter { it.isNotBlank() }
            _uiState.value = _uiState.value.copy(installedPackages = list)
        }
    }

    private suspend fun runAptCommand(
        rootfsDir: File,
        prefs: AppPreferences,
        actionLabel: String,
        pkgName: String,
        cmd: String
    ): Result<String> {
        val backend = backendManager.activeBackend(prefs)
        if (backend == null) {
            val diag = backendManager.evaluateAvailability(prefs).diagnosticMessage
            _uiState.value = _uiState.value.copy(isRunning = false, lastError = diag)
            return Result.failure(IllegalStateException(diag))
        }

        val lines = mutableListOf("$ $cmd")
        _uiState.value = _uiState.value.copy(
            isRunning = true,
            activeOperation = actionLabel,
            outputLines = lines.toList(),
            lastError = null
        )

        val env = backendManager.buildEnvironment(rootfsDir, prefs)
        val execResult = backend.runCommand(cmd, asRoot = true, env = env) { line ->
            lines += line
            _uiState.value = _uiState.value.copy(outputLines = lines.takeLast(120))
        }

        return execResult.fold(
            onSuccess = { res ->
                val ok = res.exitCode == 0
                packageHistoryDao.insert(
                    PackageHistoryEntry(
                        packageName = pkgName,
                        action = actionLabel,
                        releaseCodename = prefs.selectedRelease.codename,
                        success = ok,
                        logSummary = lines.takeLast(4).joinToString(" | ")
                    )
                )
                _uiState.value = _uiState.value.copy(
                    isRunning = false,
                    lastError = if (ok) null else "Command exited with code ${res.exitCode}"
                )
                if (ok) Result.success(res.output)
                else Result.failure(IllegalStateException("APT exited with code ${res.exitCode}"))
            },
            onFailure = { err ->
                packageHistoryDao.insert(
                    PackageHistoryEntry(
                        packageName = pkgName,
                        action = actionLabel,
                        releaseCodename = prefs.selectedRelease.codename,
                        success = false,
                        logSummary = err.message ?: "Execution failed"
                    )
                )
                _uiState.value = _uiState.value.copy(isRunning = false, lastError = err.message)
                Result.failure(err)
            }
        )
    }

    private fun sanitizePkgArgs(input: String): String {
        return input.trim()
            .split(Regex("\\s+"))
            .map { it.replace(Regex("[^a-zA-Z0-9.+_-]"), "") }
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }
}
