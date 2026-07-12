package dev.rommcart.core.savesync

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Computes a save/state file's content hash exactly as the RomM server does, so our hashes match
 * the server's `content_hash` and sync can correctly recognize identical content (our old SHA-1
 * hashes never matched the server's MD5, so every comparison looked like a difference).
 *
 * Mirrors romm `assets_handler.compute_content_hash`:
 *  - Zip archives: per-entry MD5 (directories skipped), entry names sorted, joined as
 *    "<name>:<md5hex>" with newlines, then MD5 of that combined string.
 *  - Everything else: streaming MD5 of the raw bytes.
 */
object ContentHash {
    fun of(file: File): String? {
        if (!file.exists()) return null
        return try {
            if (isZip(file)) zipHash(file) else fileHash(file)
        } catch (e: Exception) {
            null
        }
    }

    /** Matches the server's `zipfile.is_zipfile` check: a real archive opens cleanly. */
    private fun isZip(file: File): Boolean =
        try {
            ZipFile(file).use { true }
        } catch (e: Exception) {
            false
        }

    private fun fileHash(file: File): String {
        val md = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().toHex()
    }

    private fun zipHash(file: File): String = ZipFile(file).use { zf ->
        val entryHashes = zf.entries().asSequence()
            .filterNot { it.isDirectory || it.name.endsWith("/") }
            .sortedBy { it.name }
            .map { entry ->
                val content = zf.getInputStream(entry).use { it.readBytes() }
                "${entry.name}:${md5Hex(content)}"
            }
            .toList()
        md5Hex(entryHashes.joinToString("\n").toByteArray(Charsets.UTF_8))
    }

    private fun md5Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(bytes).toHex()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
