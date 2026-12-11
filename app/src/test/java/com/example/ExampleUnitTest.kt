package com.example

import com.example.compatibility.UbuntuTargetArch
import com.example.data.AuditLogDao
import com.example.data.PrivilegedAuditLog
import com.example.data.UbuntuRelease
import com.example.installer.TarGzExtractor
import com.example.security.SecurityManager
import com.example.terminal.AnsiParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPOutputStream

class ExampleUnitTest {

    private val fakeAuditDao = object : AuditLogDao {
        override fun observeLogs(): Flow<List<PrivilegedAuditLog>> = flowOf(emptyList())
        override suspend fun insert(log: PrivilegedAuditLog) {}
        override suspend fun clearAll() {}
    }

    @Test
    fun `security manager blocks protected android partitions and rootfs traversal`() {
        val sec = SecurityManager(fakeAuditDao)
        assertTrue(sec.isProtectedAndroidPartition("/system/bin/sh"))
        assertTrue(sec.isProtectedAndroidPartition("/boot"))
        assertTrue(sec.isProtectedAndroidPartition("/recovery"))
        assertTrue(sec.isProtectedAndroidPartition("/vendor/etc"))
        assertFalse(sec.isProtectedAndroidPartition("/data/user/0/com.aistudio.ubuntudroid.xkpwqm/files/rootfs"))

        val rootfs = File("/tmp/ubuntudroid_rootfs")
        assertTrue(sec.isInsideUbuntuRootfs("/tmp/ubuntudroid_rootfs/etc/hosts", rootfs))
        assertFalse(sec.isInsideUbuntuRootfs("/tmp/ubuntudroid_rootfs/../etc/passwd", rootfs))
    }

    @Test
    fun `security manager computes valid sha256 digest`() {
        val temp = Files.createTempFile("ubuntudroid_sha", ".txt").toFile()
        temp.writeText("ubuntu-linux")
        val sec = SecurityManager(fakeAuditDao)
        val digest = sec.computeSha256(temp)
        assertEquals(64, digest.length)
        assertEquals(digest, sec.computeSha256(temp))
        temp.delete()
    }

    @Test
    fun `ansi parser strips escape sequences and preserves text`() {
        val parsed = AnsiParser.parseToAnnotatedString(
            listOf(
                "\u001B[1;32mubuntu@ubuntudroid\u001B[0m:\u001B[34m~\u001B[0m$ uname -a",
                "\u001B[38;2;233;84;32mLinux ubuntudroid aarch64\u001B[0m"
            )
        )
        assertEquals("ubuntu@ubuntudroid:~$ uname -a\nLinux ubuntudroid aarch64", parsed.text)
    }

    @Test
    fun `ubuntu release repositories use canonical cdimage`() {
        assertTrue(UbuntuRelease.NOBLE_24_04.baseReleaseDir.startsWith("https://cdimage.ubuntu.com/ubuntu-base/"))
        assertTrue(UbuntuRelease.JAMMY_22_04.baseReleaseDir.startsWith("https://cdimage.ubuntu.com/ubuntu-base/"))
        assertEquals("arm64", UbuntuTargetArch.ARM64.ubuntuArch)
        assertEquals("armhf", UbuntuTargetArch.ARMHF.ubuntuArch)
    }

    @Test
    fun `tar gz extractor extracts files with dot-slash prefix and blocks traversal`() {
        val tempTarGz = Files.createTempFile("test_rootfs", ".tar.gz").toFile()
        val destDir = Files.createTempDirectory("test_extract").toFile()

        val tarStream = ByteArrayOutputStream()
        writeTarFileEntry(tarStream, "./etc/hello.txt", "hello ubuntu\n".toByteArray(Charsets.UTF_8))
        writeTarFileEntry(tarStream, "../../escape.txt", "malicious".toByteArray(Charsets.UTF_8))
        tarStream.write(ByteArray(1024))

        GZIPOutputStream(tempTarGz.outputStream()).use { it.write(tarStream.toByteArray()) }

        TarGzExtractor.extract(tempTarGz, destDir)

        val extracted = File(destDir, "etc/hello.txt")
        assertTrue(extracted.exists())
        assertEquals("hello ubuntu\n", extracted.readText())
        assertFalse(File(destDir.parentFile, "escape.txt").exists())

        tempTarGz.delete()
        destDir.deleteRecursively()
    }

    private fun writeTarFileEntry(tarStream: ByteArrayOutputStream, name: String, content: ByteArray) {
        val header = ByteArray(512)
        name.toByteArray().copyInto(header, 0)
        "0000644\u0000".toByteArray().copyInto(header, 100)
        "0000000\u0000".toByteArray().copyInto(header, 108)
        "0000000\u0000".toByteArray().copyInto(header, 116)
        "%011o\u0000".format(content.size).toByteArray().copyInto(header, 124)
        "00000000000\u0000".toByteArray().copyInto(header, 136)
        "        ".toByteArray().copyInto(header, 148)
        header[156] = '0'.code.toByte()
        val sum = header.sumOf { it.toInt() and 0xFF }
        "%06o\u0000 ".format(sum).toByteArray().copyInto(header, 148)

        tarStream.write(header)
        tarStream.write(content)
        val pad = 512 - (content.size % 512)
        if (pad < 512) tarStream.write(ByteArray(pad))
    }
}
