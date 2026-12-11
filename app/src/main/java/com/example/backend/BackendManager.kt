package com.example.backend

import com.example.data.AppPreferences
import com.example.data.PreferredBackendMode
import com.example.network.NetworkMonitor
import com.example.root.RootPermissionManager
import com.example.security.SecurityManager
import java.io.File

class BackendManager(
    val chrootBackend: ChrootBackend,
    val prootBackend: PRootBackend,
    private val rootPermissionManager: RootPermissionManager,
    private val networkMonitor: NetworkMonitor,
    private val securityManager: SecurityManager
) {
    fun evaluateAvailability(prefs: AppPreferences): BackendAvailability {
        val rootStatus = rootPermissionManager.rootStatus.value
        val chrootReady = rootStatus.isRootGranted && rootStatus.chrootCompatible
        val prootBin = prootBackend.findProotBinary()
        val prootReady = prootBin != null

        val selected = when (prefs.preferredBackendMode) {
            PreferredBackendMode.CHROOT -> when {
                chrootReady -> ExecutionBackendKind.CHROOT
                else -> ExecutionBackendKind.UNAVAILABLE
            }
            PreferredBackendMode.PROOT -> when {
                prootReady -> ExecutionBackendKind.PROOT
                else -> ExecutionBackendKind.UNAVAILABLE
            }
            PreferredBackendMode.AUTO -> when {
                chrootReady -> ExecutionBackendKind.CHROOT
                prootReady -> ExecutionBackendKind.PROOT
                else -> ExecutionBackendKind.UNAVAILABLE
            }
        }

        val diagnostic = when (selected) {
            ExecutionBackendKind.CHROOT ->
                "CHROOT active via ${rootStatus.detectionInfo.rootManagerType.displayName} (UID 0)."
            ExecutionBackendKind.PROOT ->
                "PRoot active (${prootBin?.name}). Simulated UID behavior in unprivileged mode."
            ExecutionBackendKind.ANDROID_SU ->
                "Android Root Shell active."
            ExecutionBackendKind.UNAVAILABLE -> buildString {
                if (prefs.preferredBackendMode == PreferredBackendMode.CHROOT && !chrootReady) {
                    append("CHROOT selected but root access is not granted or chroot is unsupported. Authorize root in Root Manager or switch to Auto/PRoot. ")
                } else {
                    append(prootBackend.unavailabilityReason())
                }
            }
        }

        return BackendAvailability(
            selectedKind = selected,
            chrootReady = chrootReady,
            prootReady = prootReady,
            prootBinaryPath = prootBin?.absolutePath,
            diagnosticMessage = diagnostic
        )
    }

    fun activeBackend(prefs: AppPreferences): LinuxExecutionBackend? {
        return when (evaluateAvailability(prefs).selectedKind) {
            ExecutionBackendKind.CHROOT -> chrootBackend
            ExecutionBackendKind.PROOT -> prootBackend
            else -> null
        }
    }

    fun buildEnvironment(rootfsDir: File, prefs: AppPreferences, cols: Int = 80, rows: Int = 24): BackendEnvironment {
        networkMonitor.syncUbuntuResolvConf(rootfsDir)
        return BackendEnvironment(
            rootfsDir = rootfsDir,
            linuxUsername = prefs.defaultLinuxUser,
            httpProxy = prefs.httpProxy,
            httpsProxy = prefs.httpsProxy,
            noProxy = prefs.noProxy,
            cols = cols,
            rows = rows
        )
    }

    suspend fun startAndroidRootShell(): Result<Process> {
        val status = rootPermissionManager.rootStatus.value
        val suPath = status.detectionInfo.suBinaryPath
        if (!status.isRootGranted || suPath == null) {
            return Result.failure(
                SecurityException("Android Root Shell requires explicit root authorization in Root Manager.")
            )
        }
        securityManager.logPrivilegedAction(
            action = "START_ANDROID_ROOT_SHELL",
            target = suPath,
            profile = TerminalProfile.ANDROID_ROOT.title,
            effectiveUid = 0,
            authorized = true,
            outcome = "LAUNCHED"
        )
        return runCatching {
            ProcessBuilder(suPath)
                .redirectErrorStream(true)
                .start()
        }
    }
}
