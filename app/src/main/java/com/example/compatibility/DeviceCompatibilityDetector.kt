package com.example.compatibility

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import android.system.Os
import java.io.File

enum class UbuntuTargetArch(
    val ubuntuArch: String,
    val label: String,
    val is64Bit: Boolean
) {
    ARM64("arm64", "ARM64 (aarch64 / arm64-v8a)", true),
    ARMHF("armhf", "ARM32 (armhf / armeabi-v7a)", false),
    UNSUPPORTED("unsupported", "Unsupported Architecture", false)
}

enum class SelinuxMode {
    ENFORCING,
    PERMISSIVE,
    DISABLED,
    UNKNOWN
}

data class DeviceCompatibilityProfile(
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val cpuArchitecture: String,
    val kernelArchitecture: String,
    val ubuntuTargetArch: UbuntuTargetArch,
    val androidVersion: String,
    val apiLevel: Int,
    val isAndroid8OrNewer: Boolean,
    val romName: String,
    val isLineageOs: Boolean,
    val deviceModel: String,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val freeStorageMb: Long,
    val totalStorageMb: Long,
    val selinuxMode: SelinuxMode,
    val isCompatible: Boolean,
    val compatibilityNotes: List<String>
)

class DeviceCompatibilityDetector(private val context: Context) {

    fun detect(): DeviceCompatibilityProfile {
        val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val primaryAbi = supportedAbis.firstOrNull() ?: "unknown"
        val kernelArch = runCatching { Os.uname().machine }.getOrElse { System.getProperty("os.arch") ?: "unknown" }
        val cpuArch = detectCpuArchitecture(primaryAbi, kernelArch)
        val ubuntuTarget = mapAbiToUbuntuArch(supportedAbis)

        val apiLevel = Build.VERSION.SDK_INT
        val isAndroid8Plus = apiLevel >= Build.VERSION_CODES.O
        val androidVersion = Build.VERSION.RELEASE ?: "unknown"

        val romInfo = detectRomInfo()
        val (totalRamMb, availRamMb) = readMemoryMb()
        val (freeStorageMb, totalStorageMb) = readStorageMb()
        val selinux = detectSelinuxMode()

        val notes = mutableListOf<String>()
        if (!isAndroid8Plus) {
            notes += "Requires Android 8.0 Oreo (API 26) or newer; detected API $apiLevel."
        }
        if (ubuntuTarget == UbuntuTargetArch.UNSUPPORTED) {
            notes += "Unsupported ABI ($primaryAbi). Only ARM64-v8a and ARMv7 (armeabi-v7a) are supported for Ubuntu ARM userspace."
        }
        if (freeStorageMb < 900L) {
            notes += "Low internal storage (${freeStorageMb} MB free). At least 900 MB is recommended for Ubuntu Base + APT cache."
        }
        if (totalRamMb in 1..1023) {
            notes += "Limited RAM (${totalRamMb} MB). Heavy compilation (GCC/CMake) may require swap or smaller jobs (-j1)."
        }

        val compatible = isAndroid8Plus && ubuntuTarget != UbuntuTargetArch.UNSUPPORTED

        return DeviceCompatibilityProfile(
            primaryAbi = primaryAbi,
            supportedAbis = supportedAbis,
            cpuArchitecture = cpuArch,
            kernelArchitecture = kernelArch,
            ubuntuTargetArch = ubuntuTarget,
            androidVersion = androidVersion,
            apiLevel = apiLevel,
            isAndroid8OrNewer = isAndroid8Plus,
            romName = romInfo.first,
            isLineageOs = romInfo.second,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            freeStorageMb = freeStorageMb,
            totalStorageMb = totalStorageMb,
            selinuxMode = selinux,
            isCompatible = compatible,
            compatibilityNotes = notes
        )
    }

    internal fun mapAbiToUbuntuArch(abis: List<String>): UbuntuTargetArch {
        if (abis.any { it.equals("arm64-v8a", ignoreCase = true) }) {
            return UbuntuTargetArch.ARM64
        }
        if (abis.any { it.equals("armeabi-v7a", ignoreCase = true) || it.equals("armeabi", ignoreCase = true) }) {
            return UbuntuTargetArch.ARMHF
        }
        return UbuntuTargetArch.UNSUPPORTED
    }

    private fun detectCpuArchitecture(primaryAbi: String, kernelArch: String): String {
        val cpuInfo = runCatching { File("/proc/cpuinfo").readText() }.getOrDefault("")
        val hardwareLine = cpuInfo.lines()
            .firstOrNull { it.startsWith("Hardware", ignoreCase = true) || it.startsWith("Processor", ignoreCase = true) || it.startsWith("model name", ignoreCase = true) }
            ?.substringAfter(":")
            ?.trim()
        return buildString {
            append(primaryAbi)
            if (!hardwareLine.isNullOrBlank()) {
                append(" (").append(hardwareLine).append(")")
            } else if (kernelArch.isNotBlank()) {
                append(" / ").append(kernelArch)
            }
        }
    }

    private fun detectRomInfo(): Pair<String, Boolean> {
        val lineageVersion = readSystemProperty("ro.lineage.version")
            .ifBlank { readSystemProperty("ro.cm.version") }
        val lineageDevice = readSystemProperty("ro.lineage.device")
        val display = Build.DISPLAY ?: ""
        val fingerprint = Build.FINGERPRINT ?: ""
        val isLineage = lineageVersion.isNotBlank() ||
            display.contains("lineage", ignoreCase = true) ||
            fingerprint.contains("lineage", ignoreCase = true)

        val romName = when {
            lineageVersion.isNotBlank() -> "LineageOS $lineageVersion" +
                if (lineageDevice.isNotBlank()) " ($lineageDevice)" else ""
            isLineage -> "LineageOS ($display)"
            display.isNotBlank() -> display
            else -> "Android Stock / AOSP"
        }
        return romName to isLineage
    }

    private fun readSystemProperty(prop: String): String {
        return runCatching {
            val process = ProcessBuilder("getprop", prop).redirectErrorStream(true).start()
            val out = process.inputStream.bufferedReader().readText().trim()
            process.waitFor()
            out
        }.getOrDefault("")
    }

    private fun readMemoryMb(): Pair<Long, Long> {
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            val total = info.totalMem / (1024L * 1024L)
            val avail = info.availMem / (1024L * 1024L)
            total to avail
        }.getOrDefault(0L to 0L)
    }

    private fun readStorageMb(): Pair<Long, Long> {
        return runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            val free = stat.availableBytes / (1024L * 1024L)
            val total = stat.totalBytes / (1024L * 1024L)
            free to total
        }.getOrDefault(0L to 0L)
    }

    private fun detectSelinuxMode(): SelinuxMode {
        val sysFs = runCatching { File("/sys/fs/selinux/enforce").readText().trim() }.getOrNull()
        if (sysFs == "1") return SelinuxMode.ENFORCING
        if (sysFs == "0") return SelinuxMode.PERMISSIVE

        val getenforce = runCatching {
            val p = ProcessBuilder("getenforce").redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            p.waitFor()
            out
        }.getOrDefault("")

        return when {
            getenforce.equals("Enforcing", ignoreCase = true) -> SelinuxMode.ENFORCING
            getenforce.equals("Permissive", ignoreCase = true) -> SelinuxMode.PERMISSIVE
            getenforce.equals("Disabled", ignoreCase = true) -> SelinuxMode.DISABLED
            else -> SelinuxMode.UNKNOWN
        }
    }
}
