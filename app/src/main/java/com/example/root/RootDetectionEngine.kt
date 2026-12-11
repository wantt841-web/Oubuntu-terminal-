package com.example.root

import android.content.Context
import android.content.pm.PackageManager
import java.io.File

enum class RootManagerType(val displayName: String) {
    MAGISK("Magisk"),
    KERNEL_SU("KernelSU"),
    APATCH("APatch"),
    LINEAGE_SU("LineageOS su"),
    SUPERSU("SuperSU"),
    GENERIC_SU("Generic su"),
    NONE("Not Detected")
}

data class RootDetectionInfo(
    val suExecutableFound: Boolean,
    val suBinaryPath: String?,
    val rootManagerType: RootManagerType,
    val chrootBinaryPath: String?,
    val busyboxPath: String?,
    val notes: List<String>
)

class RootDetectionEngine(private val context: Context) {

    private val suSearchPaths = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/magisk/.core/bin/su",
        "/data/adb/magisk/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su",
        "/vendor/bin/su"
    )

    private val chrootSearchPaths = listOf(
        "/system/bin/chroot",
        "/system/xbin/chroot",
        "/sbin/chroot",
        "/data/adb/magisk/busybox",
        "/system/xbin/busybox",
        "/system/bin/toybox"
    )

    /**
     * Checks filesystem indicators and installed root manager packages WITHOUT invoking `su`
     * so no automatic root dialog is triggered until the user explicitly requests root access.
     */
    fun detectWithoutPrompt(): RootDetectionInfo {
        val suPath = findSuBinary()
        val manager = detectRootManager(suPath)
        val chrootPath = findChrootBinary()
        val busybox = listOf(
            "/data/adb/magisk/busybox",
            "/system/xbin/busybox",
            "/system/bin/busybox"
        ).firstOrNull { File(it).exists() }

        val notes = mutableListOf<String>()
        if (suPath == null) {
            notes += "No 'su' binary found in standard Android/Magisk/LineageOS paths."
        } else {
            notes += "Found 'su' at $suPath."
        }
        if (chrootPath == null) {
            notes += "No chroot binary detected in standard paths; PRoot fallback will be used if unrooted."
        } else {
            notes += "Chroot tool candidate: $chrootPath."
        }

        return RootDetectionInfo(
            suExecutableFound = suPath != null,
            suBinaryPath = suPath,
            rootManagerType = manager,
            chrootBinaryPath = chrootPath,
            busyboxPath = busybox,
            notes = notes
        )
    }

    private fun findSuBinary(): String? {
        suSearchPaths.firstOrNull { path ->
            val f = File(path)
            f.exists()
        }?.let { return it }

        val pathEnv = System.getenv("PATH").orEmpty()
        for (dir in pathEnv.split(':')) {
            if (dir.isBlank()) continue
            val candidate = File(dir, "su")
            if (candidate.exists()) return candidate.absolutePath
        }

        val whichOut = runCatching {
            val p = ProcessBuilder("which", "su").redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            val code = p.waitFor()
            if (code == 0 && out.startsWith("/")) out else null
        }.getOrNull()

        return whichOut
    }

    private fun findChrootBinary(): String? {
        return chrootSearchPaths.firstOrNull { File(it).exists() }
    }

    private fun detectRootManager(suPath: String?): RootManagerType {
        val pm = context.packageManager
        val knownPackages = listOf(
            "com.topjohnwu.magisk" to RootManagerType.MAGISK,
            "io.github.vvb2060.magisk" to RootManagerType.MAGISK,
            "me.weishu.kernelsu" to RootManagerType.KERNEL_SU,
            "me.bmax.apatch" to RootManagerType.APATCH,
            "eu.chainfire.supersu" to RootManagerType.SUPERSU
        )
        for ((pkg, type) in knownPackages) {
            if (isPackageInstalled(pm, pkg)) return type
        }

        if (File("/sbin/.magisk").exists() || File("/data/adb/magisk").exists() ||
            suPath?.contains("magisk", ignoreCase = true) == true
        ) {
            return RootManagerType.MAGISK
        }
        if (File("/data/adb/ksu").exists()) return RootManagerType.KERNEL_SU
        if (File("/data/adb/ap").exists()) return RootManagerType.APATCH

        val hasLineageAddon = readProp("persist.sys.root_access").isNotBlank() ||
            readProp("ro.lineage.version").isNotBlank()
        if (suPath != null && hasLineageAddon) return RootManagerType.LINEAGE_SU

        return if (suPath != null) RootManagerType.GENERIC_SU else RootManagerType.NONE
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    private fun readProp(key: String): String {
        return runCatching {
            val p = ProcessBuilder("getprop", key).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            p.waitFor()
            out
        }.getOrDefault("")
    }
}
