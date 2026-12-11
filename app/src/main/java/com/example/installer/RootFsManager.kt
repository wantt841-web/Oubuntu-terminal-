package com.example.installer

import android.content.Context
import com.example.compatibility.UbuntuTargetArch
import com.example.data.UbuntuRelease
import java.io.File

data class InstalledRootFsInfo(
    val isInstalled: Boolean,
    val rootfsDir: File,
    val releaseName: String,
    val releaseCodename: String,
    val architecture: String,
    val sizeMb: Long,
    val hasBash: Boolean,
    val hasApt: Boolean,
    val hasDpkg: Boolean
)

class RootFsManager(private val context: Context) {

    fun rootfsBaseDir(): File = File(context.filesDir, "rootfs").apply { mkdirs() }

    fun activeRootfsDir(release: UbuntuRelease, arch: UbuntuTargetArch): File {
        return File(rootfsBaseDir(), "ubuntu-${release.codename}-${arch.ubuntuArch}")
    }

    fun findAnyInstalledRootFs(preferredRelease: UbuntuRelease, arch: UbuntuTargetArch): File? {
        val preferred = activeRootfsDir(preferredRelease, arch)
        if (isValidRootFs(preferred)) return preferred
        return rootfsBaseDir().listFiles()
            ?.firstOrNull { it.isDirectory && isValidRootFs(it) }
    }

    fun isValidRootFs(dir: File): Boolean {
        val hasBash = File(dir, "bin/bash").exists() || File(dir, "usr/bin/bash").exists()
        return dir.exists() &&
            hasBash &&
            File(dir, "etc/os-release").exists()
    }

    fun inspectRootFs(dir: File, fallbackArch: UbuntuTargetArch): InstalledRootFsInfo {
        if (!isValidRootFs(dir)) {
            return InstalledRootFsInfo(
                isInstalled = false,
                rootfsDir = dir,
                releaseName = "Not Installed",
                releaseCodename = "-",
                architecture = fallbackArch.ubuntuArch,
                sizeMb = 0L,
                hasBash = false,
                hasApt = false,
                hasDpkg = false
            )
        }
        val osRelease = runCatching { File(dir, "etc/os-release").readText() }.getOrDefault("")
        val prettyName = osRelease.lines()
            .firstOrNull { it.startsWith("PRETTY_NAME=") }
            ?.substringAfter("=")
            ?.trim('"')
            ?: "Ubuntu Linux"
        val codename = osRelease.lines()
            .firstOrNull { it.startsWith("VERSION_CODENAME=") }
            ?.substringAfter("=")
            ?.trim('"')
            ?: "noble"

        val bytes = computeDirectorySizeBytes(dir)
        return InstalledRootFsInfo(
            isInstalled = true,
            rootfsDir = dir,
            releaseName = prettyName,
            releaseCodename = codename,
            architecture = fallbackArch.ubuntuArch,
            sizeMb = bytes / (1024L * 1024L),
            hasBash = File(dir, "bin/bash").exists() || File(dir, "usr/bin/bash").exists(),
            hasApt = File(dir, "usr/bin/apt-get").exists(),
            hasDpkg = File(dir, "usr/bin/dpkg").exists()
        )
    }

    fun wipeRootFs(dir: File): Boolean {
        if (!dir.exists()) return true
        return dir.deleteRecursively()
    }

    private fun computeDirectorySizeBytes(dir: File): Long {
        var total = 0L
        dir.walkTopDown().maxDepth(6).forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }
}
