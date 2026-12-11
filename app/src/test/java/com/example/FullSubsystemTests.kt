package com.example

import com.example.backend.BackendEnvironment
import com.example.backend.ChrootBackend
import com.example.backend.ExecutionBackendKind
import com.example.backend.TerminalProfile
import com.example.compatibility.SelinuxMode
import com.example.data.AuditLogDao
import com.example.data.PrivilegedAuditLog
import com.example.data.UbuntuRelease
import com.example.installer.TarGzExtractor
import com.example.root.RootAuthorizationState
import com.example.root.RootDetectionInfo
import com.example.root.RootManagerType
import com.example.root.RootPermissionManager
import com.example.root.RootStatus
import com.example.security.SecurityManager
import com.example.terminal.AnsiParser
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream

class FullSubsystemTests {

    private class RecordingAuditDao : AuditLogDao {
        val entries = mutableListOf<PrivilegedAuditLog>()
        private val flow = MutableStateFlow<List<PrivilegedAuditLog>>(emptyList())
        override fun observeLogs(): Flow<List<PrivilegedAuditLog>> = flow.asStateFlow()
        override suspend fun insert(log: PrivilegedAuditLog) {
            entries += log
            flow.value = entries.toList()
        }
        override suspend fun clearAll() {
            entries.clear()
            flow.value = emptyList()
        }
    }

    // 1. TERMINAL & REAL SHELL COMMANDS TEST
    @Test
    fun `real linux shell executes interactive commands, streams output, and exits cleanly`() {
        val shell = if (File("/bin/bash").exists()) "/bin/bash" else "/bin/sh"
        val process = ProcessBuilder(shell)
            .redirectErrorStream(true)
            .start()

        OutputStreamWriter(process.outputStream).use { writer ->
            writer.write("export UBUNTUDROID_TEST=ready\n")
            writer.write("echo \"STATUS:\$UBUNTUDROID_TEST\"\n")
            writer.write("uname -m\n")
            writer.write("id -u\n")
            writer.write("exit 0\n")
            writer.flush()
        }

        val finished = process.waitFor(10, TimeUnit.SECONDS)
        assertTrue("Shell process timed out", finished)
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(0, process.exitValue())
        assertTrue("Missing echoed env output: $output", output.contains("STATUS:ready"))
    }

    @Test
    fun `terminal ansi parser handles 16-color, 256-color, truecolor, and osc titles`() {
        val lines = listOf(
            "\u001B]0;ubuntu@ubuntudroid\u0007\u001B[1;38;5;208mubuntu\u001B[0m:\u001B[38;2;56;180;74m/home\u001B[0m$ ls -la",
            "\u001B[31merror:\u001B[0m sample"
        )
        val parsed = AnsiParser.parseToAnnotatedString(lines)
        assertEquals("ubuntu:/home$ ls -la\nerror: sample", parsed.text)
        assertTrue(parsed.spanStyles.isNotEmpty())
    }

    // 2. NETWORK & LOCAL HTTP DOWNLOAD / RANGE RESUME TEST
    @Test
    fun `network loopback dns resolution and resumable http tarball download succeed`() {
        val localhost = InetAddress.getByName("127.0.0.1")
        assertTrue(localhost.isLoopbackAddress)

        val payload = buildMinimalUbuntuTarGz()
        val splitPoint = payload.size / 2

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/ubuntu-base-24.04.1-base-arm64.tar.gz") { exchange ->
            val rangeHeader = exchange.requestHeaders.getFirst("Range")
            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val start = rangeHeader.removePrefix("bytes=").substringBefore("-").toInt()
                val slice = payload.copyOfRange(start, payload.size)
                exchange.responseHeaders.add("Content-Range", "bytes $start-${payload.size - 1}/${payload.size}")
                exchange.sendResponseHeaders(206, slice.size.toLong())
                exchange.responseBody.use { it.write(slice) }
            } else {
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.use { it.write(payload) }
            }
        }
        server.start()

        try {
            val port = server.address.port
            val url = "http://127.0.0.1:$port/ubuntu-base-24.04.1-base-arm64.tar.gz"
            val client = OkHttpClient()

            // First partial chunk
            val partFile = Files.createTempFile("ubuntu_dl", ".tar.gz").toFile()
            partFile.writeBytes(payload.copyOfRange(0, splitPoint))

            // Resume remainder via HTTP Range
            val req = Request.Builder().url(url).header("Range", "bytes=$splitPoint-").build()
            client.newCall(req).execute().use { resp ->
                assertEquals(206, resp.code)
                partFile.appendBytes(resp.body!!.bytes())
            }

            assertEquals(payload.size.toLong(), partFile.length())
            val dao = RecordingAuditDao()
            val sec = SecurityManager(dao)
            val dest = Files.createTempDirectory("ubuntu_extract_http").toFile()
            TarGzExtractor.extract(partFile, dest)
            assertTrue(File(dest, "etc/os-release").exists())
            assertTrue(File(dest, "usr/bin/bash").exists())
            assertTrue(sec.computeSha256(partFile).length == 64)

            partFile.delete()
            dest.deleteRecursively()
        } finally {
            server.stop(0)
        }
    }

    // 3. INSTALLER TAR.GZ EXTRACTION WITH SYMLINKS & TRAVERSAL PROTECTION
    @Test
    fun `installer tar gz extractor handles usrmerge symlinks, permissions, and blocks traversal`() {
        val archive = Files.createTempFile("usrmerge_test", ".tar.gz").toFile()
        archive.writeBytes(buildMinimalUbuntuTarGz())

        val rootfs = Files.createTempDirectory("rootfs_extract").toFile()
        TarGzExtractor.extract(archive, rootfs)

        assertTrue(File(rootfs, "usr/bin/bash").exists())
        assertTrue(File(rootfs, "etc/os-release").readText().contains("24.04"))
        assertTrue(Files.isSymbolicLink(File(rootfs, "bin").toPath()))
        assertFalse(File(rootfs.parentFile, "pwned.txt").exists())

        archive.delete()
        rootfs.deleteRecursively()
    }

    // 4. ROOT, PERMISSION ACCESS & SECURITY MANAGER AUDIT TESTS
    @Test
    fun `root status never fakes uid 0 and blocks unauthorized chroot execution`() {
        val dao = RecordingAuditDao()
        val sec = SecurityManager(dao)

        val denied = RootStatus(
            detectionInfo = RootDetectionInfo(
                suExecutableFound = true,
                suBinaryPath = "/system/bin/su",
                rootManagerType = RootManagerType.MAGISK,
                chrootBinaryPath = "/system/bin/chroot",
                busyboxPath = null,
                notes = emptyList()
            ),
            authorizationState = RootAuthorizationState.DENIED,
            effectiveUid = 10123,
            selinuxMode = SelinuxMode.ENFORCING,
            chrootCompatible = false
        )
        assertFalse(denied.isRootGranted)

        val unverifiedZero = denied.copy(authorizationState = RootAuthorizationState.NOT_REQUESTED, effectiveUid = 0)
        assertFalse(unverifiedZero.isRootGranted)

        val granted = denied.copy(
            authorizationState = RootAuthorizationState.GRANTED,
            effectiveUid = 0,
            chrootCompatible = true
        )
        assertTrue(granted.isRootGranted)

        // Verify SecurityManager blocks Android system/boot/recovery partitions
        assertTrue(sec.isProtectedAndroidPartition("/system/priv-app"))
        assertTrue(sec.isProtectedAndroidPartition("/boot"))
        assertTrue(sec.isProtectedAndroidPartition("/recovery"))
        assertTrue(sec.isProtectedAndroidPartition("/dev/block/by-name/boot"))
        assertFalse(sec.isProtectedAndroidPartition("/data/data/com.aistudio.ubuntudroid.xkpwqm/files/rootfs"))

        // Verify username sanitization strips shell injection metacharacters
        val sanitized = sec.sanitizeUsername("ubuntu_dev; rm -rf /")
        assertEquals("ubuntu_devrm-rf", sanitized)
        assertFalse(sanitized.contains(";"))
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains(" "))

        // Verify privileged audit logging records attempts
        runBlocking {
            sec.logPrivilegedAction(
                action = "REQUEST_ROOT_ACCESS",
                target = "/system/bin/su",
                profile = "RootManager",
                effectiveUid = 10123,
                authorized = false,
                outcome = "DENIED"
            )
        }
        assertEquals(1, dao.entries.size)
        assertFalse(dao.entries.first().authorized)
    }

    // 5. CHROOT MOUNT SCRIPT & PROFILE PRIVILEGE SEPARATION TESTS
    @Test
    fun `chroot backend generates safe mounts and separates terminal privilege profiles`() {
        val chrootScript = ChrootBackend.buildMountsScript("/data/user/0/app/files/rootfs/ubuntu-noble-arm64")
        assertTrue(chrootScript.contains("/proc"))
        assertTrue(chrootScript.contains("/sys"))
        assertTrue(chrootScript.contains("/dev/pts"))
        assertTrue(chrootScript.contains("chmod 1777"))
        assertFalse(chrootScript.contains("mount -o rw,remount /system"))
        assertFalse(chrootScript.contains("/dev/block"))

        assertFalse(TerminalProfile.UBUNTU_USER.isRootInsideUbuntu)
        assertFalse(TerminalProfile.UBUNTU_USER.isAndroidRootShell)
        assertTrue(TerminalProfile.UBUNTU_ROOT.isRootInsideUbuntu)
        assertFalse(TerminalProfile.UBUNTU_ROOT.isAndroidRootShell)
        assertTrue(TerminalProfile.ANDROID_ROOT.isAndroidRootShell)
        assertNotEquals(ExecutionBackendKind.CHROOT, ExecutionBackendKind.PROOT)
        assertTrue(ExecutionBackendKind.CHROOT.isRootPrivilegeReal)
        assertFalse(ExecutionBackendKind.PROOT.isRootPrivilegeReal)

        val env = BackendEnvironment(
            rootfsDir = File("/tmp/rootfs"),
            linuxUsername = "ubuntu",
            httpProxy = "http://127.0.0.1:8080",
            httpsProxy = "http://127.0.0.1:8080",
            noProxy = "localhost,127.0.0.1"
        )
        assertEquals("http://127.0.0.1:8080", env.httpProxy)
    }

    private fun buildChrootMountScriptPreview(rootfsPath: String): String {
        val escaped = "'" + rootfsPath.replace("'", "'\"'\"'") + "'"
        return """
            ROOT=$escaped
            mount -t proc proc "${'$'}ROOT/proc"
            mount -t sysfs sysfs "${'$'}ROOT/sys"
            mount -o bind /dev "${'$'}ROOT/dev"
            mount -t devpts devpts "${'$'}ROOT/dev/pts"
        """.trimIndent()
    }

    private fun buildMinimalUbuntuTarGz(): ByteArray {
        val tar = ByteArrayOutputStream()
        writeTarDir(tar, "./usr/")
        writeTarDir(tar, "./usr/bin/")
        writeTarFile(tar, "./usr/bin/bash", "#!/bin/sh\necho bash\n".toByteArray())
        writeTarSymlink(tar, "./bin", "usr/bin")
        writeTarDir(tar, "./etc/")
        writeTarFile(
            tar,
            "./etc/os-release",
            "PRETTY_NAME=\"Ubuntu 24.04 LTS\"\nVERSION_CODENAME=noble\n".toByteArray()
        )
        writeTarFile(tar, "../../pwned.txt", "blocked".toByteArray())
        tar.write(ByteArray(1024))

        val gzOut = ByteArrayOutputStream()
        GZIPOutputStream(gzOut).use { it.write(tar.toByteArray()) }
        return gzOut.toByteArray()
    }

    private fun writeTarDir(out: ByteArrayOutputStream, name: String) {
        val header = createHeader(name, 0, '5', "", 0b111_101_101)
        out.write(header)
    }

    private fun writeTarSymlink(out: ByteArrayOutputStream, name: String, target: String) {
        val header = createHeader(name, 0, '2', target, 0b111_111_111)
        out.write(header)
    }

    private fun writeTarFile(out: ByteArrayOutputStream, name: String, data: ByteArray) {
        val header = createHeader(name, data.size, '0', "", 0b111_101_101)
        out.write(header)
        out.write(data)
        val pad = 512 - (data.size % 512)
        if (pad < 512) out.write(ByteArray(pad))
    }

    private fun createHeader(
        name: String,
        size: Int,
        typeFlag: Char,
        linkName: String,
        mode: Int
    ): ByteArray {
        val header = ByteArray(512)
        name.toByteArray().copyInto(header, 0)
        "%07o\u0000".format(mode).toByteArray().copyInto(header, 100)
        "0000000\u0000".toByteArray().copyInto(header, 108)
        "0000000\u0000".toByteArray().copyInto(header, 116)
        "%011o\u0000".format(size).toByteArray().copyInto(header, 124)
        "00000000000\u0000".toByteArray().copyInto(header, 136)
        "        ".toByteArray().copyInto(header, 148)
        header[156] = typeFlag.code.toByte()
        if (linkName.isNotEmpty()) {
            linkName.toByteArray().copyInto(header, 157)
        }
        "ustar\u0000".toByteArray().copyInto(header, 257)
        "00".toByteArray().copyInto(header, 263)
        val sum = header.sumOf { it.toInt() and 0xFF }
        "%06o\u0000 ".format(sum).toByteArray().copyInto(header, 148)
        return header
    }
}
