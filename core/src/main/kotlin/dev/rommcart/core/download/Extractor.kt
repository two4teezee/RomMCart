package dev.rommcart.core.download

import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Post-download extraction. Handles zip/7z/tar/xz/zstd. Some platforms consume
 * .zip directly (arcade, etc.) so those are passed through untouched.
 */
object Extractor {

    /** Platforms/emulators that load .zip ROMs directly (do not extract). */
    private val ZIP_AS_ROM_PLATFORMS = setOf(
        "arcade", "mame", "fbneo", "fba", "neogeo", "cps1", "cps2", "cps3", "naomi", "atomiswave",
    )

    fun usesZipAsRom(platformSlug: String): Boolean =
        ZIP_AS_ROM_PLATFORMS.any { platformSlug.contains(it, ignoreCase = true) }

    fun isArchive(file: File): Boolean {
        val n = file.name.lowercase()
        return n.endsWith(".zip") || n.endsWith(".7z") || n.endsWith(".tar") ||
            n.endsWith(".xz") || n.endsWith(".zst") || n.endsWith(".tar.gz") || n.endsWith(".tgz")
    }

    /**
     * Extracts [archive] into [destDir]. Returns the list of extracted files.
     * Guards against zip-slip.
     */
    fun extract(archive: File, destDir: File): List<File> {
        destDir.mkdirs()
        val name = archive.name.lowercase()
        return when {
            name.endsWith(".zip") -> extractZip(archive, destDir)
            name.endsWith(".7z") -> extract7z(archive, destDir)
            name.endsWith(".tar") -> extractTar(archive, destDir)
            name.endsWith(".xz") -> listOf(extractSingle(archive, destDir) { XZCompressorInputStream(it) })
            name.endsWith(".zst") -> listOf(extractSingle(archive, destDir) { ZstdCompressorInputStream(it) })
            else -> emptyList()
        }
    }

    private fun safeChild(destDir: File, entryName: String): File {
        val target = File(destDir, entryName)
        val canonicalDest = destDir.canonicalPath
        require(target.canonicalPath.startsWith(canonicalDest + File.separator) || target.canonicalPath == canonicalDest) {
            "Zip slip detected: $entryName"
        }
        return target
    }

    private fun extractZip(archive: File, destDir: File): List<File> {
        val out = mutableListOf<File>()
        ZipArchiveInputStream(BufferedInputStream(FileInputStream(archive))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val target = safeChild(destDir, entry.name)
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { zis.copyTo(it) }
                    out += target
                }
                entry = zis.nextEntry
            }
        }
        return out
    }

    private fun extract7z(archive: File, destDir: File): List<File> {
        val out = mutableListOf<File>()
        SevenZFile.builder().setFile(archive).get().use { sz ->
            var entry = sz.nextEntry
            while (entry != null) {
                val target = safeChild(destDir, entry.name)
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { fos ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = sz.read(buffer)
                            if (read < 0) break
                            fos.write(buffer, 0, read)
                        }
                    }
                    out += target
                }
                entry = sz.nextEntry
            }
        }
        return out
    }

    private fun extractTar(archive: File, destDir: File): List<File> {
        val out = mutableListOf<File>()
        TarArchiveInputStream(BufferedInputStream(FileInputStream(archive))).use { tis ->
            var entry = tis.nextEntry
            while (entry != null) {
                val target = safeChild(destDir, entry.name)
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { tis.copyTo(it) }
                    out += target
                }
                entry = tis.nextEntry
            }
        }
        return out
    }

    private fun extractSingle(archive: File, destDir: File, wrap: (java.io.InputStream) -> java.io.InputStream): File {
        val outName = archive.name.substringBeforeLast('.')
        val target = File(destDir, outName)
        wrap(BufferedInputStream(FileInputStream(archive))).use { input ->
            FileOutputStream(target).use { input.copyTo(it) }
        }
        return target
    }
}
