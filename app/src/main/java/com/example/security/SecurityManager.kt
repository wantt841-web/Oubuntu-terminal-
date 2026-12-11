package com.example.security

import com.example.data.AuditLogDao
import com.example.data.PrivilegedAuditLog
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.security.MessageDigest

class SecurityManager(private val auditLogDao: AuditLogDao) {

    val auditLogs: Flow<List<PrivilegedAuditLog>> = auditLogDao.observeLogs()

    private val protectedAndroidPrefixes = listOf(
        "/system",
        "/vendor",
        "/product",
        "/system_ext",
        "/odm",
        "/apex",
        "/boot",
        "/recovery",
        "/dev/block",
        "/metadata",
        "/persist",
        "/mnt/vendor"
    )

    fun isProtectedAndroidPartition(path: String): Boolean {
        val normalized = File(path).canonicalPathOrSelf()
        return protectedAndroidPrefixes.any { prefix ->
            normalized == prefix || normalized.startsWith("$prefix/")
        }
    }

    fun isInsideUbuntuRootfs(candidatePath: String, rootfsDir: File): Boolean {
        val rootCanonical = rootfsDir.canonicalPathOrSelf()
        val candidateCanonical = File(candidatePath).canonicalPathOrSelf()
        return candidateCanonical == rootCanonical || candidateCanonical.startsWith("$rootCanonical/")
    }

    fun sanitizeUsername(input: String): String {
        return input.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "").take(32)
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun logPrivilegedAction(
        action: String,
        target: String,
        profile: String,
        effectiveUid: Int,
        authorized: Boolean,
        outcome: String
    ) {
        auditLogDao.insert(
            PrivilegedAuditLog(
                action = action,
                target = target,
                profile = profile,
                effectiveUid = effectiveUid,
                authorized = authorized,
                outcome = outcome
            )
        )
    }

    suspend fun clearAuditLogs() {
        auditLogDao.clearAll()
    }

    private fun File.canonicalPathOrSelf(): String =
        runCatching { canonicalPath }.getOrElse { absolutePath }
}
