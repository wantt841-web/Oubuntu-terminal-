package com.example.files

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.system.Os
import android.system.StructStat
import com.example.root.RootPermissionManager
import com.example.security.SecurityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class LinuxFileEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val isSymlink: Boolean,
    val symlinkTarget: String?,
    val sizeBytes: Long,
    val permissionsText: String,
    val ownershipText: String,
    val modifiedMs: Long,
    val isHidden: Boolean
)

data class SafDocumentItem(
    val name: String,
    val uri: Uri,
    val isDirectory: Boolean,
    val sizeBytes: Long
)

class FileManager(
    private val context: Context,
    private val securityManager: SecurityManager,
    private val rootPermissionManager: RootPermissionManager
) {
    fun listUbuntuDirectory(
        rootfsDir: File,
        ubuntuRelativePath: String,
        showHidden: Boolean
    ): Result<List<LinuxFileEntry>> {
        val cleanRel = ubuntuRelativePath.trimStart('/')
        val target = if (cleanRel.isEmpty()) rootfsDir else File(rootfsDir, cleanRel)

        if (!securityManager.isInsideUbuntuRootfs(target.absolutePath, rootfsDir)) {
            return Result.failure(SecurityException("Path escapes Ubuntu rootfs isolation boundary."))
        }
        if (!target.exists() || !target.isDirectory) {
            return Result.failure(IllegalArgumentException("Directory does not exist: /$cleanRel"))
        }

        val children = target.listFiles()?.toList().orEmpty()
            .filter { showHidden || !it.name.startsWith(".") }
            .map { file ->
                val stat: StructStat? = runCatching { Os.lstat(file.absolutePath) }.getOrNull()
                val isLink = stat != null && ((stat.st_mode and 0b1111_000_000_000_000) == 0b1010_000_000_000_000)
                val linkTarget = if (isLink) runCatching { Os.readlink(file.absolutePath) }.getOrNull() else null
                val modeBits = stat?.st_mode ?: 0
                val perms = formatUnixPermissions(modeBits, file.isDirectory, isLink)
                val owner = if (stat != null) "${stat.st_uid}:${stat.st_gid}" else "app:app"
                val relPath = "/" + file.absolutePath.removePrefix(rootfsDir.absolutePath).trimStart('/')

                LinuxFileEntry(
                    name = file.name,
                    fullPath = relPath,
                    isDirectory = file.isDirectory,
                    isSymlink = isLink,
                    symlinkTarget = linkTarget,
                    sizeBytes = if (file.isDirectory) 0L else (stat?.st_size ?: file.length()),
                    permissionsText = perms,
                    ownershipText = owner,
                    modifiedMs = file.lastModified(),
                    isHidden = file.name.startsWith(".")
                )
            }
            .sortedWith(compareByDescending<LinuxFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })

        return Result.success(children)
    }

    fun resolveHostFile(rootfsDir: File, ubuntuPath: String): Result<File> {
        val cleanRel = ubuntuPath.trimStart('/')
        val target = if (cleanRel.isEmpty()) rootfsDir else File(rootfsDir, cleanRel)
        if (!securityManager.isInsideUbuntuRootfs(target.absolutePath, rootfsDir)) {
            return Result.failure(SecurityException("Blocked path outside Ubuntu RootFS: $ubuntuPath"))
        }
        return Result.success(target)
    }

    fun createFileOrFolder(rootfsDir: File, parentUbuntuPath: String, name: String, isDir: Boolean): Result<Unit> {
        val safeName = name.trim().replace("/", "")
        if (safeName.isEmpty() || safeName == "." || safeName == "..") {
            return Result.failure(IllegalArgumentException("Invalid file name"))
        }
        return resolveHostFile(rootfsDir, parentUbuntuPath).mapCatching { parent ->
            val target = File(parent, safeName)
            if (isDir) {
                if (!target.mkdirs() && !target.exists()) throw IllegalStateException("Could not create folder $safeName")
            } else {
                if (!target.createNewFile()) throw IllegalStateException("File $safeName already exists")
            }
        }
    }

    fun deleteEntry(rootfsDir: File, ubuntuPath: String): Result<Unit> {
        if (ubuntuPath == "/" || ubuntuPath.isBlank()) {
            return Result.failure(SecurityException("Cannot delete rootfs root '/'"))
        }
        return resolveHostFile(rootfsDir, ubuntuPath).mapCatching { target ->
            if (securityManager.isProtectedAndroidPartition(target.absolutePath)) {
                throw SecurityException("Protected Android partition cannot be modified.")
            }
            if (!target.deleteRecursively()) {
                throw IllegalStateException("Failed to delete $ubuntuPath")
            }
        }
    }

    fun copyEntry(rootfsDir: File, sourceUbuntuPath: String, destFolderUbuntuPath: String): Result<Unit> {
        val src = resolveHostFile(rootfsDir, sourceUbuntuPath).getOrElse { return Result.failure(it) }
        val dstDir = resolveHostFile(rootfsDir, destFolderUbuntuPath).getOrElse { return Result.failure(it) }
        return runCatching {
            val dest = File(dstDir, src.name)
            if (src.isDirectory) {
                check(src.copyRecursively(dest, overwrite = true)) { "Failed to copy directory" }
            } else {
                src.copyTo(dest, overwrite = true)
            }
        }
    }

    fun moveEntry(rootfsDir: File, sourceUbuntuPath: String, destFolderUbuntuPath: String): Result<Unit> {
        val src = resolveHostFile(rootfsDir, sourceUbuntuPath).getOrElse { return Result.failure(it) }
        val dstDir = resolveHostFile(rootfsDir, destFolderUbuntuPath).getOrElse { return Result.failure(it) }
        return runCatching {
            val dest = File(dstDir, src.name)
            if (!src.renameTo(dest)) {
                if (src.isDirectory) {
                    check(src.copyRecursively(dest, overwrite = true)) { "Failed to copy directory during move" }
                } else {
                    src.copyTo(dest, overwrite = true)
                }
                check(src.deleteRecursively()) { "Failed to remove source after move" }
            }
        }
    }

    fun readTextFile(rootfsDir: File, ubuntuPath: String): Result<String> {
        return resolveHostFile(rootfsDir, ubuntuPath).mapCatching { file ->
            if (file.length() > 512 * 1024) {
                throw IllegalStateException("File exceeds 512 KB inline editor limit.")
            }
            file.readText()
        }
    }

    fun writeTextFile(rootfsDir: File, ubuntuPath: String, content: String): Result<Unit> {
        return resolveHostFile(rootfsDir, ubuntuPath).mapCatching { file ->
            file.writeText(content)
        }
    }

    suspend fun listPrivilegedAndroidDirectory(path: String): Result<List<LinuxFileEntry>> {
        if (securityManager.isProtectedAndroidPartition(path)) {
            return Result.failure(
                SecurityException("Protected Android system partition ($path) is read-only / blocked for safety.")
            )
        }
        val rootStatus = rootPermissionManager.rootStatus.value
        if (!rootStatus.isRootGranted) {
            return Result.failure(SecurityException("Root access is required to browse Android paths outside app sandbox."))
        }
        val escaped = "'" + path.replace("'", "'\"'\"'") + "'"
        return rootPermissionManager.executeRootCommand(
            command = "ls -la $escaped 2>&1",
            auditAction = "PRIVILEGED_LS",
            target = path
        ).map { (_, output) ->
            output.lines().drop(1).mapNotNull { line ->
                val parts = line.trim().split(Regex("\\s+"), limit = 8)
                if (parts.size < 8) return@mapNotNull null
                val perms = parts[0]
                val owner = "${parts[2]}:${parts[3]}"
                val size = parts[4].toLongOrNull() ?: 0L
                val name = parts[7]
                if (name == "." || name == "..") return@mapNotNull null
                LinuxFileEntry(
                    name = name,
                    fullPath = path.trimEnd('/') + "/" + name,
                    isDirectory = perms.startsWith("d"),
                    isSymlink = perms.startsWith("l"),
                    symlinkTarget = null,
                    sizeBytes = size,
                    permissionsText = perms,
                    ownershipText = owner,
                    modifiedMs = System.currentTimeMillis(),
                    isHidden = name.startsWith(".")
                )
            }
        }
    }

    suspend fun listSafTree(treeUri: Uri): Result<List<SafDocumentItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val items = mutableListOf<SafDocumentItem>()
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE
                ),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val childId = cursor.getString(0)
                    val name = cursor.getString(1) ?: "Unnamed"
                    val mime = cursor.getString(2) ?: ""
                    val size = cursor.getLong(3)
                    val itemUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    items += SafDocumentItem(
                        name = name,
                        uri = itemUri,
                        isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                        sizeBytes = size
                    )
                }
            }
            items.sortedWith(compareByDescending<SafDocumentItem> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    private fun formatUnixPermissions(mode: Int, isDir: Boolean, isLink: Boolean): String {
        val typeChar = when {
            isLink -> 'l'
            isDir -> 'd'
            else -> '-'
        }
        val chars = CharArray(9)
        val masks = intArrayOf(0x100, 0x080, 0x040, 0x020, 0x010, 0x008, 0x004, 0x002, 0x001)
        val flags = charArrayOf('r', 'w', 'x', 'r', 'w', 'x', 'r', 'w', 'x')
        for (i in 0 until 9) {
            chars[i] = if ((mode and masks[i]) != 0) flags[i] else '-'
        }
        return typeChar + String(chars)
    }
}
