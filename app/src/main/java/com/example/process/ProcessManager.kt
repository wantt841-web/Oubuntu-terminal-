package com.example.process

import com.example.backend.BackendManager
import com.example.data.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class LinuxProcessInfo(
    val pid: Int,
    val ppid: Int,
    val user: String,
    val cpuPercent: String,
    val memPercent: String,
    val state: String,
    val command: String
)

data class SystemResourceMetrics(
    val totalRamMb: Long,
    val freeRamMb: Long,
    val usedRamMb: Long,
    val rootfsDiskSummary: String,
    val processes: List<LinuxProcessInfo>,
    val sourceNote: String
)

class ProcessManager(private val backendManager: BackendManager) {

    suspend fun collectMetrics(rootfsDir: File?, prefs: AppPreferences): SystemResourceMetrics =
        withContext(Dispatchers.IO) {
            val (totalRam, availRam) = readMemInfoMb()
            val usedRam = (totalRam - availRam).coerceAtLeast(0L)

            val backend = if (rootfsDir != null && rootfsDir.exists()) backendManager.activeBackend(prefs) else null
            if (backend != null && rootfsDir != null) {
                val env = backendManager.buildEnvironment(rootfsDir, prefs)
                val psRes = backend.runCommand(
                    "ps -eo pid,ppid,user:12,pcpu,pmem,stat,comm --sort=-pcpu 2>/dev/null | head -n 40",
                    asRoot = false,
                    env = env
                )
                val dfRes = backend.runCommand(
                    "df -h / 2>/dev/null | tail -n 1",
                    asRoot = false,
                    env = env
                )
                val parsedProcs = psRes.getOrNull()?.output?.let(::parsePsOutput).orEmpty()
                val dfSummary = dfRes.getOrNull()?.output?.trim()?.ifBlank { null }
                    ?: "RootFS active at ${rootfsDir.name}"
                return@withContext SystemResourceMetrics(
                    totalRamMb = totalRam,
                    freeRamMb = availRam,
                    usedRamMb = usedRam,
                    rootfsDiskSummary = dfSummary,
                    processes = parsedProcs,
                    sourceNote = "Live Linux telemetry via ${backend.kind.displayName}"
                )
            }

            // Fallback: read Android /proc/meminfo & rootfs dir size without faking Linux processes
            SystemResourceMetrics(
                totalRamMb = totalRam,
                freeRamMb = availRam,
                usedRamMb = usedRam,
                rootfsDiskSummary = rootfsDir?.absolutePath ?: "Ubuntu RootFS not installed",
                processes = emptyList(),
                sourceNote = "Backend unavailable or RootFS not installed (${backendManager.evaluateAvailability(prefs).diagnosticMessage})"
            )
        }

    suspend fun sendSignal(
        rootfsDir: File,
        prefs: AppPreferences,
        pid: Int,
        signal: String
    ): Result<String> {
        val cleanSig = if (signal == "KILL" || signal == "9") "KILL" else "TERM"
        val backend = backendManager.activeBackend(prefs)
            ?: return Result.failure(IllegalStateException("No active Ubuntu execution backend."))
        val env = backendManager.buildEnvironment(rootfsDir, prefs)
        return backend.runCommand("kill -$cleanSig $pid", asRoot = true, env = env).map { it.output }
    }

    private fun parsePsOutput(raw: String): List<LinuxProcessInfo> {
        return raw.lines()
            .drop(1) // header
            .mapNotNull { line ->
                val parts = line.trim().split(Regex("\\s+"), limit = 7)
                if (parts.size < 7) return@mapNotNull null
                val pid = parts[0].toIntOrNull() ?: return@mapNotNull null
                val ppid = parts[1].toIntOrNull() ?: 0
                LinuxProcessInfo(
                    pid = pid,
                    ppid = ppid,
                    user = parts[2],
                    cpuPercent = parts[3],
                    memPercent = parts[4],
                    state = parts[5],
                    command = parts[6]
                )
            }
    }

    private fun readMemInfoMb(): Pair<Long, Long> {
        return runCatching {
            var totalKb = 0L
            var availKb = 0L
            File("/proc/meminfo").forEachLine { line ->
                when {
                    line.startsWith("MemTotal:") -> totalKb = line.filter(Char::isDigit).toLongOrNull() ?: 0L
                    line.startsWith("MemAvailable:") -> availKb = line.filter(Char::isDigit).toLongOrNull() ?: 0L
                }
            }
            (totalKb / 1024L) to (availKb / 1024L)
        }.getOrDefault(0L to 0L)
    }
}
