package com.example.terminal

import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.backend.BackendManager
import com.example.backend.ExecutionBackendKind
import com.example.backend.TerminalProfile
import com.example.data.AppPreferences
import com.example.data.TerminalSessionDao
import com.example.data.TerminalSessionRecord
import com.example.service.UbuntuSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.io.OutputStream
import java.util.UUID

data class TerminalSessionState(
    val id: String,
    val title: String,
    val profile: TerminalProfile,
    val backendKind: ExecutionBackendKind,
    val isSimulatedRoot: Boolean,
    val lines: List<String> = emptyList(),
    val commandHistory: List<String> = emptyList(),
    val cols: Int = 80,
    val rows: Int = 24,
    val isRunning: Boolean = false,
    val statusNotice: String? = null,
    val exitCode: Int? = null
)

class TerminalEngine(
    private val context: Context,
    private val backendManager: BackendManager,
    private val sessionDao: TerminalSessionDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _sessions = MutableStateFlow<List<TerminalSessionState>>(emptyList())
    val sessions: StateFlow<List<TerminalSessionState>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private val processes = mutableMapOf<String, Process>()
    private val outputStreams = mutableMapOf<String, OutputStream>()
    private val readerJobs = mutableMapOf<String, Job>()

    suspend fun restoreOrCreateInitialSession(rootfsDir: File?, prefs: AppPreferences) {
        if (_sessions.value.isNotEmpty()) return
        val saved = runCatching { sessionDao.observeSessions().first() }.getOrDefault(emptyList())
        if (prefs.restoreSessionsOnLaunch && saved.isNotEmpty() && rootfsDir != null) {
            saved.take(3).forEach { rec ->
                val profile = runCatching { TerminalProfile.valueOf(rec.profileName) }
                    .getOrDefault(TerminalProfile.UBUNTU_USER)
                createSession(profile = profile, rootfsDir = rootfsDir, prefs = prefs, customTitle = rec.title)
            }
        } else {
            createSession(profile = TerminalProfile.UBUNTU_USER, rootfsDir = rootfsDir, prefs = prefs)
        }
    }

    fun createSession(
        profile: TerminalProfile,
        rootfsDir: File?,
        prefs: AppPreferences,
        customTitle: String? = null
    ): String {
        val sessionId = UUID.randomUUID().toString().take(8)
        val tabNumber = _sessions.value.size + 1
        val title = customTitle ?: "${profile.title} #$tabNumber"

        val availability = backendManager.evaluateAvailability(prefs)
        val backendKind = if (profile == TerminalProfile.ANDROID_ROOT) {
            ExecutionBackendKind.ANDROID_SU
        } else {
            availability.selectedKind
        }
        val simulated = profile == TerminalProfile.UBUNTU_ROOT && backendKind == ExecutionBackendKind.PROOT

        val initialLines = mutableListOf(
            "\u001B[1;38;2;233;84;32mUbuntu Terminal\u001B[0m • ${profile.title} [${profile.privilegeBadge}]",
            "Backend: ${backendKind.displayName}" + if (simulated) " (PRoot Simulated Root UID 0)" else ""
        )

        val initialSession = TerminalSessionState(
            id = sessionId,
            title = title,
            profile = profile,
            backendKind = backendKind,
            isSimulatedRoot = simulated,
            lines = initialLines,
            isRunning = false
        )

        _sessions.value = _sessions.value + initialSession
        _activeSessionId.value = sessionId

        scope.launch {
            launchShellProcess(sessionId, profile, rootfsDir, prefs)
        }
        return sessionId
    }

    private suspend fun launchShellProcess(
        sessionId: String,
        profile: TerminalProfile,
        rootfsDir: File?,
        prefs: AppPreferences
    ) {
        val processResult: Result<Process> = when (profile) {
            TerminalProfile.ANDROID_ROOT -> backendManager.startAndroidRootShell()
            TerminalProfile.UBUNTU_USER, TerminalProfile.UBUNTU_ROOT -> {
                if (rootfsDir == null || !rootfsDir.exists()) {
                    Result.failure(IllegalStateException("Ubuntu RootFS is not installed yet. Complete Quick Setup first."))
                } else {
                    val backend = backendManager.activeBackend(prefs)
                    if (backend == null) {
                        Result.failure(IllegalStateException(backendManager.evaluateAvailability(prefs).diagnosticMessage))
                    } else {
                        val env = backendManager.buildEnvironment(rootfsDir, prefs)
                        backend.startInteractiveShell(profile, env)
                    }
                }
            }
        }

        processResult.fold(
            onSuccess = { process ->
                processes[sessionId] = process
                outputStreams[sessionId] = process.outputStream
                updateSession(sessionId) {
                    it.copy(
                        isRunning = true,
                        statusNotice = null,
                        lines = it.lines + "\u001B[32m● Shell attached. Type a command or 'uname -a' to verify.\u001B[0m"
                    )
                }
                startForegroundServiceIfNeeded()
                persistSessionRecord(sessionId, profile, "")

                // Send initial stty size and clear prompt readiness cleanly
                sendRawInput(sessionId, "export TERM=xterm-256color\n")

                val job = scope.launch {
                    readProcessStream(sessionId, process)
                }
                readerJobs[sessionId] = job
            },
            onFailure = { error ->
                updateSession(sessionId) {
                    it.copy(
                        isRunning = false,
                        statusNotice = error.message ?: "Unable to start shell",
                        lines = it.lines + "\u001B[31m✖ ${error.message ?: "Shell launch failed"}\u001B[0m"
                    )
                }
            }
        )
    }

    private suspend fun readProcessStream(sessionId: String, process: Process) {
        val buffer = ByteArray(4096)
        val input = process.inputStream
        val lineBuilder = StringBuilder()

        fun flushPartial(forceNewLine: Boolean) {
            if (lineBuilder.isEmpty() && !forceNewLine) return
            val chunk = lineBuilder.toString()
            lineBuilder.clear()
            updateSession(sessionId) { current ->
                val updated = current.lines.toMutableList()
                if (forceNewLine) {
                    updated += chunk
                } else if (updated.isNotEmpty()) {
                    updated[updated.lastIndex] = updated.last() + chunk
                } else {
                    updated += chunk
                }
                current.copy(lines = updated.takeLast(500))
            }
        }

        runCatching {
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                val text = String(buffer, 0, read, Charsets.UTF_8)
                for (ch in text) {
                    when (ch) {
                        '\n' -> flushPartial(forceNewLine = true)
                        '\r' -> {
                            // Handle carriage return cleanly for progress bars
                            if (lineBuilder.isNotEmpty()) {
                                lineBuilder.clear()
                            }
                        }
                        '\b' -> {
                            if (lineBuilder.isNotEmpty()) {
                                lineBuilder.deleteCharAt(lineBuilder.length - 1)
                            }
                        }
                        else -> lineBuilder.append(ch)
                    }
                }
                if (lineBuilder.isNotEmpty()) {
                    // Flush prompt immediately so interactive prompts like `root@ubuntudroid:~# ` show up live!
                    val promptText = lineBuilder.toString()
                    lineBuilder.clear()
                    updateSession(sessionId) { current ->
                        val updated = current.lines.toMutableList()
                        if (updated.isEmpty()) updated += promptText
                        else updated[updated.lastIndex] = updated.last() + promptText
                        current.copy(lines = updated.takeLast(500))
                    }
                }
            }
        }

        val exitCode = runCatching { process.waitFor() }.getOrDefault(-1)
        processes.remove(sessionId)
        outputStreams.remove(sessionId)
        updateSession(sessionId) {
            it.copy(
                isRunning = false,
                exitCode = exitCode,
                lines = it.lines + "\u001B[33m[Process exited with code $exitCode]\u001B[0m"
            )
        }
        stopForegroundServiceIfNoActiveSessions()
    }

    fun selectSession(sessionId: String) {
        if (_sessions.value.any { it.id == sessionId }) {
            _activeSessionId.value = sessionId
        }
    }

    fun submitCommandLine(sessionId: String, command: String) {
        val trimmed = command.trimEnd('\r', '\n')
        updateSession(sessionId) { current ->
            val nextHistory = if (trimmed.isNotBlank() && current.commandHistory.lastOrNull() != trimmed) {
                (current.commandHistory + trimmed).takeLast(100)
            } else {
                current.commandHistory
            }
            current.copy(
                commandHistory = nextHistory,
                lines = (current.lines + "\u001B[38;2;233;84;32m>\u001B[0m $trimmed").takeLast(500)
            )
        }
        sendRawInput(sessionId, "$trimmed\n")
        val profile = _sessions.value.firstOrNull { it.id == sessionId }?.profile ?: TerminalProfile.UBUNTU_USER
        scope.launch { persistSessionRecord(sessionId, profile, trimmed) }
    }

    fun sendRawInput(sessionId: String, raw: String) {
        scope.launch {
            runCatching {
                val out = outputStreams[sessionId] ?: return@runCatching
                out.write(raw.toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }
    }

    fun sendControlSignal(sessionId: String, ctrlChar: Char) {
        sendRawInput(sessionId, ctrlChar.toString())
    }

    fun resizeTerminal(sessionId: String, cols: Int, rows: Int) {
        val clampedCols = cols.coerceIn(20, 240)
        val clampedRows = rows.coerceIn(8, 120)
        val current = _sessions.value.firstOrNull { it.id == sessionId } ?: return
        if (current.cols == clampedCols && current.rows == clampedRows) return
        updateSession(sessionId) { it.copy(cols = clampedCols, rows = clampedRows) }
        if (current.isRunning) {
            sendRawInput(sessionId, "stty cols $clampedCols rows $clampedRows 2>/dev/null || true\n")
        }
    }

    fun clearBuffer(sessionId: String) {
        updateSession(sessionId) { it.copy(lines = emptyList()) }
    }

    fun closeSession(sessionId: String) {
        readerJobs.remove(sessionId)?.cancel()
        outputStreams.remove(sessionId)?.let { runCatching { it.close() } }
        processes.remove(sessionId)?.let { destroyProcessCompat(it) }

        val remaining = _sessions.value.filterNot { it.id == sessionId }
        _sessions.value = remaining
        if (_activeSessionId.value == sessionId) {
            _activeSessionId.value = remaining.lastOrNull()?.id
        }
        scope.launch { sessionDao.deleteById(sessionId) }
        stopForegroundServiceIfNoActiveSessions()
    }

    fun closeAllSessions() {
        _sessions.value.map { it.id }.forEach { id ->
            readerJobs.remove(id)?.cancel()
            outputStreams.remove(id)?.let { runCatching { it.close() } }
            processes.remove(id)?.let { destroyProcessCompat(it) }
        }
        _sessions.value = emptyList()
        _activeSessionId.value = null
        stopForegroundServiceIfNoActiveSessions()
    }

    private suspend fun persistSessionRecord(sessionId: String, profile: TerminalProfile, lastCommand: String) {
        val session = _sessions.value.firstOrNull { it.id == sessionId } ?: return
        sessionDao.upsert(
            TerminalSessionRecord(
                sessionId = sessionId,
                title = session.title,
                profileName = profile.name,
                workingDir = if (profile.isRootInsideUbuntu) "/root" else "/home",
                lastCommand = lastCommand
            )
        )
    }

    private fun updateSession(sessionId: String, transform: (TerminalSessionState) -> TerminalSessionState) {
        _sessions.value = _sessions.value.map { if (it.id == sessionId) transform(it) else it }
    }

    private fun startForegroundServiceIfNeeded() {
        val activeCount = _sessions.value.count { it.isRunning }
        if (activeCount <= 0) return
        val intent = Intent(context, UbuntuSessionService::class.java).apply {
            action = UbuntuSessionService.ACTION_START
            putExtra(UbuntuSessionService.EXTRA_SESSION_COUNT, activeCount)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private fun stopForegroundServiceIfNoActiveSessions() {
        val activeCount = _sessions.value.count { it.isRunning }
        if (activeCount == 0) {
            val intent = Intent(context, UbuntuSessionService::class.java).apply {
                action = UbuntuSessionService.ACTION_STOP
            }
            runCatching { context.stopService(intent) }
        }
    }

    private fun destroyProcessCompat(process: Process) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            process.destroyForcibly()
        } else {
            process.destroy()
        }
    }
}
