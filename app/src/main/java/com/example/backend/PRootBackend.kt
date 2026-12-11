package com.example.backend

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class PRootBackend(private val context: Context) : LinuxExecutionBackend {

    override val kind: ExecutionBackendKind = ExecutionBackendKind.PROOT

    fun findProotBinary(): File? {
        val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
        val packaged = File(nativeLibDir, "libproot.so")
        if (packaged.exists() && packaged.canExecute()) return packaged

        // On Android 8-9 (API < 29), app-private executables in filesDir/bin may also execute if imported locally
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val localBin = File(context.filesDir, "bin/proot")
            if (localBin.exists() && localBin.canExecute()) return localBin
        }
        return null
    }

    fun isAvailable(): Boolean = findProotBinary() != null

    fun unavailabilityReason(): String {
        val abi = Build.SUPPORTED_ABIS?.firstOrNull() ?: "unknown"
        return "PRoot native binary (libproot.so) is not packaged for $abi in ${context.applicationInfo.nativeLibraryDir}. " +
            "Place an NDK-compiled libproot.so into app/src/main/jniLibs/$abi/libproot.so and rebuild, or authorize Root Chroot Mode in Root Manager."
    }

    override fun startInteractiveShell(
        profile: TerminalProfile,
        env: BackendEnvironment
    ): Result<Process> {
        val prootBin = findProotBinary()
            ?: return Result.failure(IllegalStateException(unavailabilityReason()))

        val args = buildProotArgs(
            prootBin = prootBin,
            asRoot = profile.isRootInsideUbuntu,
            env = env,
            command = listOf("/bin/bash", "-l")
        )
        return runCatching {
            val pb = ProcessBuilder(args).redirectErrorStream(true)
            configureProcessEnv(pb.environment(), profile.isRootInsideUbuntu, env)
            pb.start()
        }
    }

    override suspend fun runCommand(
        command: String,
        asRoot: Boolean,
        env: BackendEnvironment,
        onOutputLine: (String) -> Unit
    ): Result<CommandExecutionResult> = withContext(Dispatchers.IO) {
        val prootBin = findProotBinary()
            ?: return@withContext Result.failure(IllegalStateException(unavailabilityReason()))

        val args = buildProotArgs(
            prootBin = prootBin,
            asRoot = asRoot,
            env = env,
            command = listOf("/bin/bash", "-c", command)
        )

        return@withContext runCatching {
            val pb = ProcessBuilder(args).redirectErrorStream(true)
            configureProcessEnv(pb.environment(), asRoot, env)
            val process = pb.start()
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
                backendUsed = ExecutionBackendKind.PROOT
            )
        }
    }

    private fun buildProotArgs(
        prootBin: File,
        asRoot: Boolean,
        env: BackendEnvironment,
        command: List<String>
    ): List<String> {
        val rootfs = env.rootfsDir.absolutePath
        val workDir = if (asRoot) "/root" else "/home/${env.linuxUsername}"
        val args = mutableListOf(
            prootBin.absolutePath,
            "--link2symlink",
            "-r", rootfs,
            "-b", "/dev",
            "-b", "/proc",
            "-b", "/sys",
            "-b", "$rootfs/tmp:/dev/shm",
            "-w", workDir
        )
        if (asRoot) {
            args += "-0"
        } else {
            args += listOf("-i", "1000:1000")
        }
        val loader = File(context.applicationInfo.nativeLibraryDir, "libproot-loader.so")
        if (loader.exists()) {
            // PROOT_LOADER env handles loader binary when bundled
        }
        args += "/usr/bin/env"
        args += "-i"
        args += "HOME=$workDir"
        args += "USER=${if (asRoot) "root" else env.linuxUsername}"
        args += "TERM=xterm-256color"
        args += "LANG=C.UTF-8"
        args += "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
        args += "DEBIAN_FRONTEND=noninteractive"
        if (env.httpProxy.isNotBlank()) args += "http_proxy=${env.httpProxy}"
        if (env.httpsProxy.isNotBlank()) args += "https_proxy=${env.httpsProxy}"
        if (env.noProxy.isNotBlank()) args += "no_proxy=${env.noProxy}"
        env.extraEnv.forEach { (k, v) -> args += "$k=$v" }
        args.addAll(command)
        return args
    }

    private fun configureProcessEnv(
        procEnv: MutableMap<String, String>,
        asRoot: Boolean,
        env: BackendEnvironment
    ) {
        val tmpDir = File(context.cacheDir, "proot_tmp").apply { mkdirs() }
        procEnv["PROOT_TMP_DIR"] = tmpDir.absolutePath
        val loader = File(context.applicationInfo.nativeLibraryDir, "libproot-loader.so")
        if (loader.exists()) {
            procEnv["PROOT_LOADER"] = loader.absolutePath
        }
        procEnv["PROOT_NO_SECCOMP"] = "1"
        procEnv["HOME"] = if (asRoot) "/root" else "/home/${env.linuxUsername}"
    }
}
