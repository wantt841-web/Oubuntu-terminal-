package com.example.backend

import com.example.root.RootPermissionManager
import com.example.security.SecurityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File

class ChrootBackend(
    private val rootPermissionManager: RootPermissionManager,
    private val securityManager: SecurityManager
) : LinuxExecutionBackend {

    override val kind: ExecutionBackendKind = ExecutionBackendKind.CHROOT

    companion object {
        fun shellQuote(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"

        fun buildMountsScript(rootfsPath: String, mountSharedStorage: Boolean = false): String {
            val escapedRoot = shellQuote(rootfsPath)
            return buildString {
                appendLine("ROOT=$escapedRoot")
                appendLine("mkdir -p \"\$ROOT/proc\" \"\$ROOT/sys\" \"\$ROOT/dev\" \"\$ROOT/dev/pts\" \"\$ROOT/tmp\"")
                appendLine("chmod 1777 \"\$ROOT/tmp\" 2>/dev/null || true")
                appendLine("mountpoint -q \"\$ROOT/proc\" 2>/dev/null || mount -t proc proc \"\$ROOT/proc\" 2>/dev/null || mount -o bind /proc \"\$ROOT/proc\"")
                appendLine("mountpoint -q \"\$ROOT/sys\" 2>/dev/null || mount -t sysfs sysfs \"\$ROOT/sys\" 2>/dev/null || mount -o bind /sys \"\$ROOT/sys\"")
                appendLine("mountpoint -q \"\$ROOT/dev\" 2>/dev/null || mount -o bind /dev \"\$ROOT/dev\"")
                appendLine("mountpoint -q \"\$ROOT/dev/pts\" 2>/dev/null || mount -t devpts devpts \"\$ROOT/dev/pts\" 2>/dev/null || mount -o bind /dev/pts \"\$ROOT/dev/pts\"")
                if (mountSharedStorage) {
                    appendLine("mkdir -p \"\$ROOT/mnt/sdcard\"")
                    appendLine("if [ -d /sdcard ]; then mountpoint -q \"\$ROOT/mnt/sdcard\" 2>/dev/null || mount -o bind /sdcard \"\$ROOT/mnt/sdcard\"; fi")
                }
            }
        }
    }

    fun ensureMountsScript(rootfsPath: String, mountSharedStorage: Boolean = false): String =
        buildMountsScript(rootfsPath, mountSharedStorage)

    suspend fun unmountSafely(rootfsDir: File): Result<String> {
        val root = shellQuote(rootfsDir.absolutePath)
        val script = """
            ROOT=$root
            umount "${'$'}ROOT/mnt/sdcard" 2>/dev/null || true
            umount "${'$'}ROOT/dev/pts" 2>/dev/null || true
            umount "${'$'}ROOT/dev" 2>/dev/null || true
            umount "${'$'}ROOT/sys" 2>/dev/null || true
            umount "${'$'}ROOT/proc" 2>/dev/null || true
            echo "Unmounted safely"
        """.trimIndent()
        return rootPermissionManager.executeRootCommand(
            command = script,
            auditAction = "CHROOT_UNMOUNT",
            target = rootfsDir.absolutePath
        ).map { it.second }
    }

    override fun startInteractiveShell(
        profile: TerminalProfile,
        env: BackendEnvironment
    ): Result<Process> {
        val rootStatus = rootPermissionManager.rootStatus.value
        val suPath = rootStatus.detectionInfo.suBinaryPath
        if (!rootStatus.isRootGranted || suPath == null) {
            return Result.failure(
                SecurityException("Chroot requires authorized root access. Grant root in Root Manager first.")
            )
        }
        val chrootBin = rootStatus.detectionInfo.chrootBinaryPath ?: "chroot"
        val user = if (profile.isRootInsideUbuntu) "root" else env.linuxUsername
        val home = if (profile.isRootInsideUbuntu) "/root" else "/home/${env.linuxUsername}"
        val envPrefix = buildEnvExports(home, user, env)

        val mountPrelude = ensureMountsScript(env.rootfsDir.absolutePath)
        val launchCmd = if (profile.isRootInsideUbuntu) {
            "$chrootBin ${shellQuote(env.rootfsDir.absolutePath)} /usr/bin/env -i $envPrefix /bin/bash -l"
        } else {
            "$chrootBin ${shellQuote(env.rootfsDir.absolutePath)} /usr/bin/env -i $envPrefix /bin/su -s /bin/bash $user"
        }

        val fullScript = """
            $mountPrelude
            exec $launchCmd
        """.trimIndent()

        return runCatching {
            runBlocking {
                securityManager.logPrivilegedAction(
                    action = "START_CHROOT_SHELL",
                    target = env.rootfsDir.absolutePath,
                    profile = profile.title,
                    effectiveUid = 0,
                    authorized = true,
                    outcome = "LAUNCHED"
                )
            }
            ProcessBuilder(suPath, "-c", fullScript)
                .redirectErrorStream(true)
                .start()
        }
    }

    override suspend fun runCommand(
        command: String,
        asRoot: Boolean,
        env: BackendEnvironment,
        onOutputLine: (String) -> Unit
    ): Result<CommandExecutionResult> = withContext(Dispatchers.IO) {
        val rootStatus = rootPermissionManager.rootStatus.value
        val suPath = rootStatus.detectionInfo.suBinaryPath
        if (!rootStatus.isRootGranted || suPath == null) {
            return@withContext Result.failure(SecurityException("Chroot requires authorized root access."))
        }
        val chrootBin = rootStatus.detectionInfo.chrootBinaryPath ?: "chroot"
        val user = if (asRoot) "root" else env.linuxUsername
        val home = if (asRoot) "/root" else "/home/${env.linuxUsername}"
        val envPrefix = buildEnvExports(home, user, env)
        val mountPrelude = ensureMountsScript(env.rootfsDir.absolutePath)
        val innerCommand = if (asRoot) {
            "$chrootBin ${shellQuote(env.rootfsDir.absolutePath)} /usr/bin/env -i $envPrefix /bin/bash -c ${shellQuote(command)}"
        } else {
            "$chrootBin ${shellQuote(env.rootfsDir.absolutePath)} /usr/bin/env -i $envPrefix /bin/su -s /bin/bash $user -c ${shellQuote(command)}"
        }

        return@withContext runCatching {
            securityManager.logPrivilegedAction(
                action = "CHROOT_COMMAND",
                target = command.take(80),
                profile = if (asRoot) "Ubuntu Root" else "Ubuntu User",
                effectiveUid = 0,
                authorized = true,
                outcome = "STARTED"
            )
            val process = ProcessBuilder(suPath, "-c", "$mountPrelude\n$innerCommand")
                .redirectErrorStream(true)
                .start()
            val sb = StringBuilder()
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    sb.appendLine(line)
                    onOutputLine(line)
                }
            }
            val code = process.waitFor()
            CommandExecutionResult(
                exitCode = code,
                output = sb.toString(),
                backendUsed = ExecutionBackendKind.CHROOT
            )
        }
    }

    private fun buildEnvExports(home: String, user: String, env: BackendEnvironment): String {
        val vars = linkedMapOf(
            "HOME" to home,
            "USER" to user,
            "LOGNAME" to user,
            "TERM" to "xterm-256color",
            "LANG" to "C.UTF-8",
            "PATH" to "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "DEBIAN_FRONTEND" to "noninteractive"
        )
        if (env.httpProxy.isNotBlank()) vars["http_proxy"] = env.httpProxy
        if (env.httpsProxy.isNotBlank()) vars["https_proxy"] = env.httpsProxy
        if (env.noProxy.isNotBlank()) vars["no_proxy"] = env.noProxy
        vars.putAll(env.extraEnv)
        return vars.entries.joinToString(" ") { (k, v) -> "$k=${shellQuote(v)}" }
    }
}
