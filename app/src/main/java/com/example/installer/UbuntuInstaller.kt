package com.example.installer

import android.content.Context
import com.example.compatibility.DeviceCompatibilityProfile
import com.example.compatibility.UbuntuTargetArch
import com.example.data.AppPreferencesRepository
import com.example.data.UbuntuRelease
import com.example.network.NetworkMonitor
import com.example.security.SecurityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

enum class InstallStage {
    IDLE,
    CHECKING_COMPATIBILITY,
    FETCHING_CHECKSUMS,
    DOWNLOADING_ROOTFS,
    VERIFYING_SHA256,
    EXTRACTING_ROOTFS,
    CONFIGURING_SYSTEM,
    COMPLETED,
    FAILED
}

data class InstallProgressState(
    val stage: InstallStage = InstallStage.IDLE,
    val progressFraction: Float = 0f,
    val statusHeadline: String = "Ready to install Ubuntu",
    val detailLogs: List<String> = emptyList(),
    val errorMessage: String? = null,
    val installedRootFsDir: File? = null
)

class UbuntuInstaller(
    private val context: Context,
    private val rootFsManager: RootFsManager,
    private val networkMonitor: NetworkMonitor,
    private val securityManager: SecurityManager,
    private val preferencesRepository: AppPreferencesRepository
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _state = MutableStateFlow(InstallProgressState())
    val state: StateFlow<InstallProgressState> = _state.asStateFlow()

    suspend fun installUbuntu(
        compatibility: DeviceCompatibilityProfile,
        release: UbuntuRelease,
        linuxUser: String
    ): Result<File> = withContext(Dispatchers.IO) {
        val logs = mutableListOf<String>()
        fun pushLog(stage: InstallStage, progress: Float, headline: String, logLine: String? = null) {
            if (!logLine.isNullOrBlank()) logs += logLine
            _state.value = InstallProgressState(
                stage = stage,
                progressFraction = progress,
                statusHeadline = headline,
                detailLogs = logs.takeLast(80)
            )
        }

        try {
            pushLog(
                InstallStage.CHECKING_COMPATIBILITY,
                0.05f,
                "Verifying device compatibility...",
                "ABI=${compatibility.primaryAbi}, Android=${compatibility.androidVersion} (API ${compatibility.apiLevel}), Free=${compatibility.freeStorageMb}MB"
            )

            if (!compatibility.isCompatible) {
                throw IllegalStateException(
                    compatibility.compatibilityNotes.joinToString("; ")
                        .ifBlank { "Device architecture or Android version is incompatible." }
                )
            }

            if (compatibility.freeStorageMb < 450L) {
                throw IllegalStateException(
                    "Insufficient storage (${compatibility.freeStorageMb} MB free). Free at least 450 MB before installing."
                )
            }

            val targetArch = compatibility.ubuntuTargetArch
            if (targetArch == UbuntuTargetArch.UNSUPPORTED) {
                throw IllegalStateException("Unsupported CPU ABI: ${compatibility.primaryAbi}")
            }

            if (!networkMonitor.snapshot.value.isConnected) {
                throw IllegalStateException("No active internet connection. Connect to Wi-Fi or mobile data and retry.")
            }

            val rootfsDir = rootFsManager.activeRootfsDir(release, targetArch)
            val downloadDir = File(context.cacheDir, "ubuntu_downloads").apply { mkdirs() }

            // 1. Fetch official SHA256SUMS to discover exact point-release tarball name + official hash
            pushLog(
                InstallStage.FETCHING_CHECKSUMS,
                0.12f,
                "Fetching official Canonical SHA256SUMS...",
                "GET ${release.baseReleaseDir}SHA256SUMS"
            )
            networkMonitor.updateDownloadStatus("Fetching SHA256SUMS...")
            val checksumsText = fetchTextWithRetry("${release.baseReleaseDir}SHA256SUMS")
            val (expectedSha256, tarballFilename) = parseChecksumEntry(checksumsText, release, targetArch)
                ?: throw IllegalStateException(
                    "Could not find verified ${targetArch.ubuntuArch} tarball entry in ${release.displayName} SHA256SUMS."
                )

            val tarballUrl = "${release.baseReleaseDir}$tarballFilename"
            val tarballFile = File(downloadDir, tarballFilename)

            pushLog(
                InstallStage.DOWNLOADING_ROOTFS,
                0.18f,
                "Downloading $tarballFilename...",
                "Verified checksum entry: $tarballFilename ($expectedSha256)"
            )

            // 2. Download with resume & retry support
            downloadWithResumeAndRetry(
                url = tarballUrl,
                destFile = tarballFile,
                onProgress = { downloaded, total ->
                    val frac = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.5f
                    val pct = (frac * 100).toInt()
                    val mbDone = downloaded / (1024L * 1024L)
                    val mbTotal = if (total > 0L) "${total / (1024L * 1024L)} MB" else "?"
                    networkMonitor.updateDownloadStatus("Downloading $tarballFilename ($pct%)")
                    _state.value = _state.value.copy(
                        stage = InstallStage.DOWNLOADING_ROOTFS,
                        progressFraction = 0.18f + (frac * 0.44f),
                        statusHeadline = "Downloading $tarballFilename ($mbDone MB / $mbTotal)"
                    )
                }
            )

            // 3. Verify SHA-256 checksum
            pushLog(
                InstallStage.VERIFYING_SHA256,
                0.65f,
                "Verifying SHA-256 integrity...",
                "Computing SHA-256 for ${tarballFile.name}..."
            )
            networkMonitor.updateDownloadStatus("Verifying SHA-256...")
            val actualSha256 = securityManager.computeSha256(tarballFile)
            if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                tarballFile.delete()
                throw SecurityException(
                    "SHA-256 verification failed!\nExpected: $expectedSha256\nActual:   $actualSha256"
                )
            }
            pushLog(
                InstallStage.VERIFYING_SHA256,
                0.70f,
                "SHA-256 verified",
                "SHA-256 OK: $actualSha256"
            )

            // 4. Extract RootFS preserving permissions and symlinks
            if (rootfsDir.exists()) {
                rootfsDir.deleteRecursively()
            }
            rootfsDir.mkdirs()

            pushLog(
                InstallStage.EXTRACTING_ROOTFS,
                0.72f,
                "Extracting Ubuntu RootFS...",
                "Extracting to ${rootfsDir.absolutePath}"
            )
            networkMonitor.updateDownloadStatus("Extracting RootFS...")
            TarGzExtractor.extract(tarballFile, rootfsDir) { ext ->
                _state.value = _state.value.copy(
                    stage = InstallStage.EXTRACTING_ROOTFS,
                    progressFraction = (0.72f + (ext.filesExtracted / 18000f).coerceAtMost(0.20f)),
                    statusHeadline = "Extracting Ubuntu files (${ext.filesExtracted}): ${ext.currentEntry.takeLast(36)}"
                )
            }

            // Clean cached tarball to free storage
            tarballFile.delete()

            // 5. Configure Ubuntu system files, APT ports.ubuntu.com repositories, DNS, and user profile
            pushLog(
                InstallStage.CONFIGURING_SYSTEM,
                0.94f,
                "Configuring Ubuntu APT, DNS, and Bash...",
                "Writing /etc/apt/sources.list, /etc/hosts, /etc/resolv.conf, and user '$linuxUser'"
            )
            configureUbuntuFilesystem(rootfsDir, release, linuxUser)

            preferencesRepository.setSelectedRelease(release)
            preferencesRepository.setDefaultLinuxUser(linuxUser)
            preferencesRepository.setSetupCompleted(true)
            networkMonitor.updateDownloadStatus("Idle")

            pushLog(
                InstallStage.COMPLETED,
                1.0f,
                "${release.displayName} installed and ready!",
                "Ubuntu RootFS ready at ${rootfsDir.absolutePath}"
            )
            _state.value = _state.value.copy(installedRootFsDir = rootfsDir)
            Result.success(rootfsDir)
        } catch (t: Throwable) {
            networkMonitor.updateDownloadStatus("Error: ${t.message ?: "Download failed"}")
            val err = t.message ?: "Unknown installation failure"
            logs += "ERROR: $err"
            _state.value = InstallProgressState(
                stage = InstallStage.FAILED,
                progressFraction = 0f,
                statusHeadline = "Installation failed",
                detailLogs = logs.takeLast(80),
                errorMessage = err
            )
            Result.failure(t)
        }
    }

    fun configureUbuntuFilesystem(rootfsDir: File, release: UbuntuRelease, rawUsername: String) {
        val username = securityManager.sanitizeUsername(rawUsername).ifEmpty { "ubuntu" }

        // Ensure essential directories exist with proper modes
        listOf("tmp", "var/tmp", "dev", "dev/pts", "proc", "sys", "mnt/sdcard", "root", "home/$username").forEach { rel ->
            File(rootfsDir, rel).mkdirs()
        }
        runCatching { android.system.Os.chmod(File(rootfsDir, "tmp").absolutePath, 0b111_111_111) }
        runCatching { android.system.Os.chmod(File(rootfsDir, "var/tmp").absolutePath, 0b111_111_111) }

        // Hosts
        File(rootfsDir, "etc/hosts").writeText(
            """
            127.0.0.1 localhost ubuntudroid
            ::1       localhost ip6-localhost ip6-loopback
            """.trimIndent() + "\n"
        )

        // DNS from Android LinkProperties
        networkMonitor.syncUbuntuResolvConf(rootfsDir)

        // Official Ubuntu ARM ports repositories
        val codename = release.codename
        val sourcesListContent = """
            deb http://ports.ubuntu.com/ubuntu-ports $codename main restricted universe multiverse
            deb http://ports.ubuntu.com/ubuntu-ports $codename-updates main restricted universe multiverse
            deb http://ports.ubuntu.com/ubuntu-ports $codename-security main restricted universe multiverse
            deb http://ports.ubuntu.com/ubuntu-ports $codename-backports main restricted universe multiverse
        """.trimIndent() + "\n"

        File(rootfsDir, "etc/apt/sources.list").apply {
            parentFile?.mkdirs()
            writeText(sourcesListContent)
        }
        // Remove conflicting DEB822 ubuntu.sources if present so sources.list is authoritative and easy to edit
        val deb822 = File(rootfsDir, "etc/apt/sources.list.d/ubuntu.sources")
        if (deb822.exists()) deb822.delete()

        // Essential APT config for Android kernels & PRoot (prevents _apt setgroups failure & retries downloads)
        File(rootfsDir, "etc/apt/apt.conf.d/99ubuntudroid").apply {
            parentFile?.mkdirs()
            writeText(
                """
                APT::Sandbox::User "root";
                Acquire::Retries "3";
                Acquire::http::Timeout "20";
                Acquire::https::Timeout "20";
                """.trimIndent() + "\n"
            )
        }

        // Ensure non-root Ubuntu user exists in /etc/passwd, /etc/group, /etc/shadow if missing
        ensureUbuntuUser(rootfsDir, username)

        // Configure .bashrc for root and user
        val bashrcContent = """
            # UbuntuDroid Interactive Shell Configuration
            export TERM=xterm-256color
            export LANG=C.UTF-8
            export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
            PS1='\[\033[01;33m\]\u@ubuntudroid\[\033[00m\]:\[\033[01;34m\]\w\[\033[00m\]\$ '
            alias ll='ls -alF --color=auto'
            alias ls='ls --color=auto'
        """.trimIndent() + "\n"
        File(rootfsDir, "root/.bashrc").writeText(bashrcContent)
        File(rootfsDir, "home/$username/.bashrc").writeText(bashrcContent)
    }

    private fun ensureUbuntuUser(rootfsDir: File, username: String) {
        val passwdFile = File(rootfsDir, "etc/passwd")
        val groupFile = File(rootfsDir, "etc/group")
        if (passwdFile.exists()) {
            val content = passwdFile.readText()
            if (content.lines().none { it.startsWith("$username:") }) {
                passwdFile.appendText("$username:x:1000:1000:Ubuntu User,,,:/home/$username:/bin/bash\n")
            }
        }
        if (groupFile.exists()) {
            val content = groupFile.readText()
            if (content.lines().none { it.startsWith("$username:") }) {
                groupFile.appendText("$username:x:1000:\n")
            }
        }
    }

    internal fun parseChecksumEntry(
        checksumsText: String,
        release: UbuntuRelease,
        arch: UbuntuTargetArch
    ): Pair<String, String>? {
        val regex = Regex("""^([a-fA-F0-9]{64})\s+\*?(.+)$""")
        val candidates = checksumsText.lines().mapNotNull { line ->
            val match = regex.matchEntire(line.trim()) ?: return@mapNotNull null
            val hash = match.groupValues[1].lowercase()
            val file = match.groupValues[2].trim().removePrefix("./")
            if (file.startsWith("ubuntu-base-${release.version}") &&
                file.endsWith("-base-${arch.ubuntuArch}.tar.gz")
            ) {
                hash to file
            } else {
                null
            }
        }
        return candidates.firstOrNull()
    }

    private suspend fun fetchTextWithRetry(url: String, maxAttempts: Int = 3): String {
        var lastError: Throwable? = null
        repeat(maxAttempts) { attempt ->
            runCatching {
                val req = Request.Builder().url(url).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code} fetching $url")
                    }
                    return resp.body?.string() ?: throw IllegalStateException("Empty response from $url")
                }
            }.onFailure { lastError = it }
            if (attempt < maxAttempts - 1) delay(1200L * (attempt + 1))
        }
        throw lastError ?: IllegalStateException("Failed fetching $url")
    }

    private suspend fun downloadWithResumeAndRetry(
        url: String,
        destFile: File,
        onProgress: (Long, Long) -> Unit,
        maxAttempts: Int = 4
    ) {
        var attempt = 0
        var lastError: Throwable? = null
        while (attempt < maxAttempts) {
            attempt++
            val result = runCatching {
                val existingBytes = if (destFile.exists()) destFile.length() else 0L
                val reqBuilder = Request.Builder().url(url).get()
                if (existingBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 416 && existingBytes > 0L) {
                        return@use // Already complete
                    }
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code} downloading $url")
                    }
                    val isResumed = resp.code == 206 && existingBytes > 0L
                    val body = resp.body ?: throw IllegalStateException("Empty response body")
                    val contentLength = body.contentLength()
                    val totalSize = if (isResumed && contentLength > 0L) {
                        existingBytes + contentLength
                    } else {
                        contentLength
                    }
                    var downloaded = if (isResumed) existingBytes else 0L

                    body.byteStream().use { input ->
                        FileOutputStream(destFile, isResumed).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                onProgress(downloaded, totalSize)
                            }
                        }
                    }
                }
            }
            if (result.isSuccess) return
            lastError = result.exceptionOrNull()
            if (attempt < maxAttempts) {
                delay(1500L * attempt)
            }
        }
        throw lastError ?: IllegalStateException("Download failed after $maxAttempts attempts")
    }
}
