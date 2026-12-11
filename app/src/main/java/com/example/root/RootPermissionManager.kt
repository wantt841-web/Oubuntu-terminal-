package com.example.root

import android.os.Build
import android.os.Process
import com.example.compatibility.DeviceCompatibilityDetector
import com.example.compatibility.SelinuxMode
import com.example.security.SecurityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.TimeUnit

enum class RootAuthorizationState {
    NOT_REQUESTED,
    REQUESTING,
    GRANTED,
    DENIED,
    UNAVAILABLE,
    ERROR
}

data class RootStatus(
    val detectionInfo: RootDetectionInfo,
    val authorizationState: RootAuthorizationState = RootAuthorizationState.NOT_REQUESTED,
    val effectiveUid: Int = Process.myUid(),
    val selinuxMode: SelinuxMode = SelinuxMode.UNKNOWN,
    val chrootCompatible: Boolean = false,
    val chrootCheckDetail: String = "Not tested yet",
    val statusMessage: String = "Root access not requested. PRoot mode available without root.",
    val lastCheckedMs: Long = 0L
) {
    val isRootGranted: Boolean
        get() = authorizationState == RootAuthorizationState.GRANTED && effectiveUid == 0
}

class RootPermissionManager(
    private val detectionEngine: RootDetectionEngine,
    private val compatibilityDetector: DeviceCompatibilityDetector,
    private val securityManager: SecurityManager
) {
    private val _rootStatus = MutableStateFlow(buildInitialStatus())
    val rootStatus: StateFlow<RootStatus> = _rootStatus.asStateFlow()

    private fun buildInitialStatus(): RootStatus {
        val detection = detectionEngine.detectWithoutPrompt()
        val compat = compatibilityDetector.detect()
        val msg = if (detection.suExecutableFound) {
            "Detected ${detection.rootManagerType.displayName} (${detection.suBinaryPath}). Tap 'Request Root Access' to authorize."
        } else {
            "No 'su' binary detected. Device will run Ubuntu in non-root PRoot mode."
        }
        return RootStatus(
            detectionInfo = detection,
            authorizationState = if (detection.suExecutableFound) {
                RootAuthorizationState.NOT_REQUESTED
            } else {
                RootAuthorizationState.UNAVAILABLE
            },
            effectiveUid = Process.myUid(),
            selinuxMode = compat.selinuxMode,
            chrootCompatible = false,
            chrootCheckDetail = if (detection.suExecutableFound) "Awaiting root authorization" else "Unavailable (no su)",
            statusMessage = msg,
            lastCheckedMs = System.currentTimeMillis()
        )
    }

    fun checkRootStatusWithoutPrompt(): RootStatus {
        val current = _rootStatus.value
        val detection = detectionEngine.detectWithoutPrompt()
        val compat = compatibilityDetector.detect()
        val updated = current.copy(
            detectionInfo = detection,
            selinuxMode = compat.selinuxMode,
            authorizationState = if (!detection.suExecutableFound) {
                RootAuthorizationState.UNAVAILABLE
            } else {
                current.authorizationState
            },
            lastCheckedMs = System.currentTimeMillis()
        )
        _rootStatus.value = updated
        return updated
    }

    /**
     * Explicitly invokes the genuine `su` executable so Magisk / KernelSU / LineageOS
     * displays its native root authorization prompt, waits for user response, and verifies UID 0.
     */
    suspend fun requestRootAccess(): RootStatus = withContext(Dispatchers.IO) {
        val detection = detectionEngine.detectWithoutPrompt()
        val compat = compatibilityDetector.detect()
        val suPath = detection.suBinaryPath

        if (suPath == null) {
            val unavailable = RootStatus(
                detectionInfo = detection,
                authorizationState = RootAuthorizationState.UNAVAILABLE,
                effectiveUid = Process.myUid(),
                selinuxMode = compat.selinuxMode,
                chrootCompatible = false,
                chrootCheckDetail = "No su executable found",
                statusMessage = "Root unavailable: no 'su' binary found. Use PRoot mode instead.",
                lastCheckedMs = System.currentTimeMillis()
            )
            _rootStatus.value = unavailable
            securityManager.logPrivilegedAction(
                action = "REQUEST_ROOT_ACCESS",
                target = "su",
                profile = "RootManager",
                effectiveUid = Process.myUid(),
                authorized = false,
                outcome = "UNAVAILABLE_NO_SU"
            )
            return@withContext unavailable
        }

        _rootStatus.value = _rootStatus.value.copy(
            detectionInfo = detection,
            authorizationState = RootAuthorizationState.REQUESTING,
            statusMessage = "Waiting for ${detection.rootManagerType.displayName} authorization dialog..."
        )

        val result = runCatching {
            val process = ProcessBuilder(suPath)
                .redirectErrorStream(true)
                .start()

            OutputStreamWriter(process.outputStream).use { writer ->
                writer.write("id -u\n")
                writer.write("if command -v chroot >/dev/null 2>&1 || [ -x /system/bin/chroot ] || [ -x /system/xbin/chroot ]; then echo CHROOT_OK; else echo CHROOT_MISSING; fi\n")
                writer.write("exit\n")
                writer.flush()
            }

            val finished = waitForProcess(process, 20L)
            if (!finished) {
                destroyProcessCompat(process)
                throw IllegalStateException("Root authorization timed out waiting for root manager response.")
            }

            val output = BufferedReader(InputStreamReader(process.inputStream)).readText()
            val exitCode = process.exitValue()
            Triple(exitCode, output, exitCode == 0)
        }

        val finalStatus = result.fold(
            onSuccess = { (exitCode, output, _) ->
                val lines = output.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val uidLine = lines.firstOrNull { it.all(Char::isDigit) }
                val parsedUid = uidLine?.toIntOrNull() ?: Process.myUid()
                val uidZero = exitCode == 0 && parsedUid == 0
                val chrootOk = uidZero && lines.any { it == "CHROOT_OK" }

                if (uidZero) {
                    RootStatus(
                        detectionInfo = detection,
                        authorizationState = RootAuthorizationState.GRANTED,
                        effectiveUid = 0,
                        selinuxMode = compat.selinuxMode,
                        chrootCompatible = chrootOk,
                        chrootCheckDetail = if (chrootOk) {
                            "Genuine chroot verified (${detection.chrootBinaryPath ?: "chroot"})"
                        } else {
                            "UID 0 granted, but chroot binary not found in PATH"
                        },
                        statusMessage = "Root granted (effective UID 0) via ${detection.rootManagerType.displayName}.",
                        lastCheckedMs = System.currentTimeMillis()
                    )
                } else {
                    RootStatus(
                        detectionInfo = detection,
                        authorizationState = RootAuthorizationState.DENIED,
                        effectiveUid = Process.myUid(),
                        selinuxMode = compat.selinuxMode,
                        chrootCompatible = false,
                        chrootCheckDetail = "Root denied (exit=$exitCode)",
                        statusMessage = "Root authorization denied by user or root manager. PRoot mode remains available.",
                        lastCheckedMs = System.currentTimeMillis()
                    )
                }
            },
            onFailure = { error ->
                RootStatus(
                    detectionInfo = detection,
                    authorizationState = RootAuthorizationState.ERROR,
                    effectiveUid = Process.myUid(),
                    selinuxMode = compat.selinuxMode,
                    chrootCompatible = false,
                    chrootCheckDetail = "Check failed: ${error.message}",
                    statusMessage = "Root check error: ${error.message ?: "Unknown failure"}",
                    lastCheckedMs = System.currentTimeMillis()
                )
            }
        )

        _rootStatus.value = finalStatus
        securityManager.logPrivilegedAction(
            action = "REQUEST_ROOT_ACCESS",
            target = suPath,
            profile = "RootManager",
            effectiveUid = finalStatus.effectiveUid,
            authorized = finalStatus.isRootGranted,
            outcome = finalStatus.authorizationState.name
        )
        return@withContext finalStatus
    }

    /**
     * Executes a single explicitly authorized root command when UID 0 has been granted.
     */
    suspend fun executeRootCommand(
        command: String,
        auditAction: String,
        target: String,
        timeoutSeconds: Long = 30L
    ): Result<Pair<Int, String>> = withContext(Dispatchers.IO) {
        val status = _rootStatus.value
        val suPath = status.detectionInfo.suBinaryPath
        if (!status.isRootGranted || suPath == null) {
            securityManager.logPrivilegedAction(
                action = auditAction,
                target = target,
                profile = "AndroidRoot",
                effectiveUid = status.effectiveUid,
                authorized = false,
                outcome = "BLOCKED_NOT_AUTHORIZED"
            )
            return@withContext Result.failure(
                SecurityException("Root access has not been granted. Authorize root in Root Manager first.")
            )
        }

        return@withContext runCatching {
            val process = ProcessBuilder(suPath, "-c", command)
                .redirectErrorStream(true)
                .start()
            val finished = waitForProcess(process, timeoutSeconds)
            if (!finished) {
                destroyProcessCompat(process)
                throw IllegalStateException("Root command timed out after ${timeoutSeconds}s")
            }
            val output = process.inputStream.bufferedReader().readText()
            val code = process.exitValue()
            securityManager.logPrivilegedAction(
                action = auditAction,
                target = target,
                profile = "AndroidRoot",
                effectiveUid = 0,
                authorized = true,
                outcome = "EXIT_$code"
            )
            code to output
        }
    }

    private fun waitForProcess(process: java.lang.Process, timeoutSeconds: Long): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        } else {
            process.waitFor()
            true
        }
    }

    private fun destroyProcessCompat(process: java.lang.Process) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            process.destroyForcibly()
        } else {
            process.destroy()
        }
    }
}
