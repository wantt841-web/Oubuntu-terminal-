package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.compatibility.DeviceCompatibilityDetector
import com.example.compatibility.UbuntuTargetArch
import com.example.data.AuditLogDao
import com.example.data.PrivilegedAuditLog
import com.example.data.UbuntuRelease
import com.example.installer.RootFsManager
import com.example.installer.UbuntuInstaller
import com.example.network.NetworkMonitor
import com.example.security.SecurityManager
import com.example.terminal.AnsiParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private val fakeAuditDao = object : AuditLogDao {
        override fun observeLogs(): Flow<List<PrivilegedAuditLog>> = flowOf(emptyList())
        override suspend fun insert(log: PrivilegedAuditLog) {}
        override suspend fun clearAll() {}
    }

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Terminal", context.getString(R.string.app_name))
    }

    @Test
    fun `abi maps to correct ubuntu architecture`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val detector = DeviceCompatibilityDetector(context)
        assertEquals(UbuntuTargetArch.ARM64, detector.mapAbiToUbuntuArch(listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals(UbuntuTargetArch.ARMHF, detector.mapAbiToUbuntuArch(listOf("armeabi-v7a")))
        assertEquals(UbuntuTargetArch.UNSUPPORTED, detector.mapAbiToUbuntuArch(listOf("x86")))
    }

    @Test
    fun `security manager blocks android system partitions and isolates rootfs`() {
        val sec = SecurityManager(fakeAuditDao)
        assertTrue(sec.isProtectedAndroidPartition("/system/bin/sh"))
        assertTrue(sec.isProtectedAndroidPartition("/boot"))
        assertTrue(sec.isProtectedAndroidPartition("/recovery/ramdisk"))
        assertTrue(sec.isProtectedAndroidPartition("/vendor/lib64"))
        assertFalse(sec.isProtectedAndroidPartition("/data/user/0/com.example/files/rootfs"))

        val rootfs = File("/tmp/ubuntudroid_test_rootfs")
        assertTrue(sec.isInsideUbuntuRootfs("/tmp/ubuntudroid_test_rootfs/etc/passwd", rootfs))
        assertFalse(sec.isInsideUbuntuRootfs("/tmp/ubuntudroid_test_rootfs/../outside", rootfs))
    }

    @Test
    fun `installer parses official ubuntu sha256sums for arm64 and armhf`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sec = SecurityManager(fakeAuditDao)
        val installer = UbuntuInstaller(
            context = context,
            rootFsManager = RootFsManager(context),
            networkMonitor = NetworkMonitor(context),
            securityManager = sec,
            preferencesRepository = com.example.data.AppPreferencesRepository(context)
        )
        val sampleSums = """
            aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa *ubuntu-base-24.04.1-base-amd64.tar.gz
            bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb *ubuntu-base-24.04.1-base-arm64.tar.gz
            cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc *ubuntu-base-24.04.1-base-armhf.tar.gz
        """.trimIndent()

        val arm64 = installer.parseChecksumEntry(sampleSums, UbuntuRelease.NOBLE_24_04, UbuntuTargetArch.ARM64)
        assertNotNull(arm64)
        assertEquals("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", arm64?.first)
        assertEquals("ubuntu-base-24.04.1-base-arm64.tar.gz", arm64?.second)

        val armhf = installer.parseChecksumEntry(sampleSums, UbuntuRelease.NOBLE_24_04, UbuntuTargetArch.ARMHF)
        assertNotNull(armhf)
        assertEquals("ubuntu-base-24.04.1-base-armhf.tar.gz", armhf?.second)
    }

    @Test
    fun `ansi parser strips escape sequences and preserves text`() {
        val parsed = AnsiParser.parseToAnnotatedString(
            listOf("\u001B[1;32mubuntu@ubuntudroid\u001B[0m:\u001B[34m~\u001B[0m$ echo ok")
        )
        assertEquals("ubuntu@ubuntudroid:~$ echo ok", parsed.text)
    }
}
