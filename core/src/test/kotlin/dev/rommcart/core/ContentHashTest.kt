package dev.rommcart.core

import dev.rommcart.core.savesync.ContentHash
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

class ContentHashTest {
    @Test
    fun plainFileMatchesMd5() {
        val f = File.createTempFile("save", ".srm").apply { writeText("hello"); deleteOnExit() }
        // MD5("hello") = 5d41402abc4b2a76b9719d911017c592
        assertEquals("5d41402abc4b2a76b9719d911017c592", ContentHash.of(f))
    }

    @Test
    fun zipUsesSortedPerEntryCombinedHash() {
        val f = File.createTempFile("save", ".zip").apply { deleteOnExit() }
        // Write entries out of order to prove the hash sorts by name.
        ZipOutputStream(f.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("b.txt")); zos.write("beta".toByteArray()); zos.closeEntry()
            zos.putNextEntry(ZipEntry("a.txt")); zos.write("alpha".toByteArray()); zos.closeEntry()
        }
        val expected = md5Hex(
            listOf(
                "a.txt:${md5Hex("alpha".toByteArray())}",
                "b.txt:${md5Hex("beta".toByteArray())}",
            ).joinToString("\n").toByteArray(),
        )
        assertEquals(expected, ContentHash.of(f))
    }

    private fun md5Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }
}
