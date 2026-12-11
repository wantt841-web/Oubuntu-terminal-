package com.example.installer

import android.annotation.TargetApi
import android.os.Build
import android.system.Os
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

data class ExtractionProgress(
    val filesExtracted: Int,
    val currentEntry: String
)

object TarGzExtractor {

    fun extract(
        archiveFile: File,
        targetDir: File,
        onProgress: (ExtractionProgress) -> Unit = {}
    ) {
        if (!targetDir.exists()) targetDir.mkdirs()
        val canonicalRoot = targetDir.canonicalPath
        val deferredHardLinks = mutableListOf<Pair<File, File>>()
        var count = 0

        GZIPInputStream(BufferedInputStream(FileInputStream(archiveFile), 64 * 1024)).use { tarIn ->
            val header = ByteArray(512)
            var nextPaxPath: String? = null
            var nextPaxLinkPath: String? = null
            var nextGnuLongName: String? = null
            var nextGnuLongLink: String? = null

            while (true) {
                if (!readFully(tarIn, header)) break
                if (header.all { it == 0.toByte() }) break

                val rawName = extractString(header, 0, 100)
                val prefix = extractString(header, 345, 155)
                val mode = parseOctal(header, 100, 8).toInt()
                val size = parseOctal(header, 124, 12)
                val typeFlag = header[156].toInt().toChar()
                val rawLinkName = extractString(header, 157, 100)

                // Handle GNU longname / longlink and PAX extended headers
                when (typeFlag) {
                    'L' -> {
                        nextGnuLongName = readEntryBytes(tarIn, size).toString(Charsets.UTF_8).trimEnd('\u0000', '\n')
                        skipPadding(tarIn, size)
                        continue
                    }
                    'K' -> {
                        nextGnuLongLink = readEntryBytes(tarIn, size).toString(Charsets.UTF_8).trimEnd('\u0000', '\n')
                        skipPadding(tarIn, size)
                        continue
                    }
                    'x', 'g' -> {
                        val paxBytes = readEntryBytes(tarIn, size).toString(Charsets.UTF_8)
                        skipPadding(tarIn, size)
                        val paxAttrs = parsePaxHeaders(paxBytes)
                        if (typeFlag == 'x') {
                            paxAttrs["path"]?.let { nextPaxPath = it }
                            paxAttrs["linkpath"]?.let { nextPaxLinkPath = it }
                        }
                        continue
                    }
                }

                val entryName = (nextPaxPath ?: nextGnuLongName ?: buildString {
                    if (prefix.isNotEmpty()) append(prefix).append('/')
                    append(rawName)
                }).trimStart('/').removePrefix("./")

                val linkTarget = nextPaxLinkPath ?: nextGnuLongLink ?: rawLinkName
                nextPaxPath = null
                nextPaxLinkPath = null
                nextGnuLongName = null
                nextGnuLongLink = null

                if (entryName.isEmpty() || entryName == ".") {
                    skipBytes(tarIn, size)
                    skipPadding(tarIn, size)
                    continue
                }

                val normalizedEntry = normalizeRelativeTarPath(entryName)
                if (normalizedEntry == null || normalizedEntry.isEmpty()) {
                    skipBytes(tarIn, size)
                    skipPadding(tarIn, size)
                    continue
                }

                val outFile = File(targetDir, normalizedEntry)

                when (typeFlag) {
                    '5' -> {
                        if (!isSymlinkPath(outFile) && !outFile.exists()) {
                            outFile.mkdirs()
                        }
                        if (!isSymlinkPath(outFile)) {
                            applyMode(outFile, mode or 0b111_000_000)
                        }
                        skipBytes(tarIn, size)
                        skipPadding(tarIn, size)
                    }
                    '2' -> {
                        outFile.parentFile?.mkdirs()
                        if (outFile.exists() || isSymlinkPath(outFile)) outFile.delete()
                        runCatching { Os.symlink(linkTarget, outFile.absolutePath) }
                            .onFailure {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ||
                                    System.getProperty("java.vm.name")?.contains("Dalvik", ignoreCase = true) == false
                                ) {
                                    createSymlinkNio(outFile, linkTarget)
                                }
                            }
                        skipBytes(tarIn, size)
                        skipPadding(tarIn, size)
                    }
                    '1' -> {
                        outFile.parentFile?.mkdirs()
                        val normalizedLink = normalizeRelativeTarPath(linkTarget.trimStart('/').removePrefix("./"))
                        if (normalizedLink != null) {
                            val targetFile = File(targetDir, normalizedLink)
                            deferredHardLinks += outFile to targetFile
                        }
                        skipBytes(tarIn, size)
                        skipPadding(tarIn, size)
                    }
                    '0', '\u0000' -> {
                        outFile.parentFile?.mkdirs()
                        if (outFile.exists() || isSymlinkPath(outFile)) outFile.delete()
                        FileOutputStream(outFile).use { out ->
                            copyExact(tarIn, out, size)
                        }
                        skipPadding(tarIn, size)
                        applyMode(outFile, mode)
                    }
                    else -> {
                        skipBytes(tarIn, size)
                        skipPadding(tarIn, size)
                    }
                }

                count++
                if (count % 150 == 0) {
                    onProgress(ExtractionProgress(count, entryName))
                }
            }
        }

        // Resolve hardlinks after all regular files exist
        for ((dest, src) in deferredHardLinks) {
            if (src.exists()) {
                if (dest.exists()) dest.delete()
                runCatching { Os.link(src.absolutePath, dest.absolutePath) }
                    .onFailure { runCatching { src.copyTo(dest, overwrite = true) } }
            }
        }
        onProgress(ExtractionProgress(count, "Extraction complete"))
    }

    private fun normalizeRelativeTarPath(raw: String): String? {
        val parts = mutableListOf<String>()
        for (segment in raw.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> return null // Reject path traversal
                else -> parts += segment
            }
        }
        return parts.joinToString("/")
    }

    @TargetApi(Build.VERSION_CODES.O)
    private fun createSymlinkNio(outFile: File, linkTarget: String) {
        runCatching {
            java.nio.file.Files.createSymbolicLink(
                outFile.toPath(),
                java.nio.file.Paths.get(linkTarget)
            )
        }
    }

    private fun isSymlinkPath(file: File): Boolean {
        return runCatching {
            val st = Os.lstat(file.absolutePath)
            (st.st_mode and 0b1111_000_000_000_000) == 0b1010_000_000_000_000
        }.getOrDefault(false)
    }

    private fun applyMode(file: File, mode: Int) {
        val masked = mode and 0x1FF
        if (masked > 0) {
            runCatching { Os.chmod(file.absolutePath, masked) }
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Boolean {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read == -1) return offset > 0 && false
            offset += read
        }
        return true
    }

    private fun readEntryBytes(input: InputStream, size: Long): ByteArray {
        val len = size.toInt().coerceAtLeast(0)
        val out = ByteArray(len)
        var offset = 0
        while (offset < len) {
            val read = input.read(out, offset, len - offset)
            if (read == -1) break
            offset += read
        }
        return out
    }

    private fun copyExact(input: InputStream, output: FileOutputStream, size: Long) {
        val buf = ByteArray(32 * 1024)
        var remaining = size
        while (remaining > 0) {
            val toRead = minOf(remaining, buf.size.toLong()).toInt()
            val read = input.read(buf, 0, toRead)
            if (read == -1) break
            output.write(buf, 0, read)
            remaining -= read
        }
    }

    private fun skipPadding(input: InputStream, size: Long) {
        val rem = size % 512L
        if (rem != 0L) {
            skipBytes(input, 512L - rem)
        }
    }

    private fun skipBytes(input: InputStream, count: Long) {
        var remaining = count
        val discard = ByteArray(4096)
        while (remaining > 0) {
            val read = input.read(discard, 0, minOf(remaining, discard.size.toLong()).toInt())
            if (read == -1) break
            remaining -= read
        }
    }

    private fun extractString(buf: ByteArray, offset: Int, len: Int): String {
        var end = offset
        val max = minOf(offset + len, buf.size)
        while (end < max && buf[end] != 0.toByte()) end++
        return String(buf, offset, end - offset, Charsets.UTF_8).trim()
    }

    private fun parseOctal(buf: ByteArray, offset: Int, len: Int): Long {
        val raw = extractString(buf, offset, len).trim()
        if (raw.isEmpty()) return 0L
        return raw.toLongOrNull(8) ?: 0L
    }

    private fun parsePaxHeaders(text: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        for (line in text.lines()) {
            val spaceIdx = line.indexOf(' ')
            if (spaceIdx <= 0) continue
            val kv = line.substring(spaceIdx + 1)
            val eqIdx = kv.indexOf('=')
            if (eqIdx > 0) {
                map[kv.substring(0, eqIdx)] = kv.substring(eqIdx + 1)
            }
        }
        return map
    }
}
