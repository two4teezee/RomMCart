package dev.rommcart.core.download

import dev.rommcart.core.emulator.atlas.AtlasData
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The four verdicts exist because a boolean collapses "we did not establish this" into "fine". Each test
 * here is one of the ways that collapse would have shown a green light it had not earned.
 */
class FirmwareVerifierTest {

    private val dir = Files.createTempDirectory("firmware").toFile().apply { deleteOnExit() }

    /** Writes a file of exactly [size] bytes, so the cheap size gate can be exercised without real BIOS. */
    private fun write(name: String, size: Int, fill: Byte = 0): File =
        File(dir, name).apply { parentFile.mkdirs(); writeBytes(ByteArray(size) { fill }) }

    @Test
    fun unknownNameYieldsUnknownNotAFailure() {
        // Most BIOS a user side-loads are not in libretro's published set. That is not a verdict of wrong.
        val f = write("not_a_published_bios.bin", 16)
        assertEquals(FirmwareVerifier.Verdict.UNKNOWN, FirmwareVerifier.check(f))
    }

    @Test
    fun wrongSizeIsAMismatchWithoutHashingTheFile() {
        val identity = assertNotNull(AtlasData.firmwareIdentity("scph5501.bin"))
        val f = write("scph5501.bin", (identity.size!! - 1).toInt())
        assertEquals(FirmwareVerifier.Verdict.MISMATCH, FirmwareVerifier.check(f))
    }

    @Test
    fun rightSizeButWrongBytesIsAMismatch() {
        val identity = assertNotNull(AtlasData.firmwareIdentity("scph5501.bin"))
        val f = write("scph5501.bin", identity.size!!.toInt(), fill = 0x7f)
        assertEquals(FirmwareVerifier.Verdict.MISMATCH, FirmwareVerifier.check(f))
    }

    @Test
    fun correctBytesVerify() {
        // MD5 can't be inverted to synthesize bytes matching a published identity, so verify against an
        // identity built from a real file — which is also the path RomM-supplied hashes take.
        val f = write("bios.bin", 512, fill = 0x24)
        val identity = identityOf(f, "bios.bin")

        assertEquals(FirmwareVerifier.Verdict.VERIFIED, FirmwareVerifier.checkAgainst(f, identity))
    }

    @Test
    fun oneWrongByteIsAMismatchEvenAtTheRightSize() {
        val f = write("bios.bin", 512, fill = 0x24)
        val identity = identityOf(f, "bios.bin")
        f.writeBytes(ByteArray(512) { 0x24 }.also { it[300] = 0x25 })

        assertEquals(FirmwareVerifier.Verdict.MISMATCH, FirmwareVerifier.checkAgainst(f, identity))
    }

    @Test
    fun anIdentityWithNoHashesCannotYieldAVerifiedVerdict() {
        // Size alone is not identity. Returning VERIFIED here would be the green light nobody asked for.
        val f = write("bios.bin", 512, fill = 0x24)
        val sizeOnly = AtlasData.FirmwareIdentity("bios.bin", md5 = null, sha1 = null, size = 512)

        assertEquals(FirmwareVerifier.Verdict.UNKNOWN, FirmwareVerifier.checkAgainst(f, sizeOnly))
    }

    @Test
    fun containerFormatsAreUnknownRatherThanMismatched() {
        // neogeo.zip is mandatory, and its hash legitimately varies by romset version and merge mode.
        // Calling a correct copy "corrupt" would send users chasing a file they cannot fix.
        val f = write("neogeo.zip", 32, fill = 0x11)
        assertEquals(FirmwareVerifier.Verdict.UNKNOWN, FirmwareVerifier.check(f))
    }

    @Test
    fun absentFileIsUncheckedNotMismatched() {
        assertEquals(
            FirmwareVerifier.Verdict.UNCHECKED,
            FirmwareVerifier.check(File(dir, "scph5501.bin").also { it.delete() }),
        )
    }

    @Test
    fun skippingVerificationYieldsUncheckedNotVerified() {
        // A caller that asked for the cheap check must never read as one that hashed the bytes.
        val identity = assertNotNull(AtlasData.firmwareIdentity("scph5501.bin"))
        val f = write("scph5501.bin", identity.size!!.toInt(), fill = 0x7f)
        assertEquals(FirmwareVerifier.Verdict.UNCHECKED, FirmwareVerifier.check(f, verify = false))
    }

    @Test
    fun identifyReturnsNothingForUnpublishedBytes() {
        val f = write("mystery.bin", 12345, fill = 0x5a)
        assertTrue(FirmwareVerifier.identify(f).isEmpty())
    }

    /** The identity a correct copy of [file] would have — what a published table entry asserts. */
    private fun identityOf(file: File, name: String) = AtlasData.FirmwareIdentity(
        fileName = name,
        md5 = digest(file, "MD5"),
        sha1 = digest(file, "SHA-1"),
        size = file.length(),
    )

    private fun digest(file: File, algorithm: String): String =
        java.security.MessageDigest.getInstance(algorithm)
            .digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }
}
