package dev.rommcart.core.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Covers the two pure decisions behind "can we install this release in place?" */
class UpdateAssetTest {

    private val release = listOf(
        GithubAsset("RomMCart-0.1-beta.2-windows-x64.msi", "https://example/msi", 90_000_000),
        GithubAsset("RomMCart-0.1-beta.2-macos-arm64.dmg", "https://example/dmg", 95_000_000),
        GithubAsset("RomMCart-0.1-beta.2-linux-x64.deb", "https://example/deb", 88_000_000),
        GithubAsset("SHA256SUMS.txt", "https://example/sums", 300),
    )

    // -- asset matching ------------------------------------------------------

    @Test
    fun `picks the installer for the platform and pairs it with the checksum manifest`() {
        val asset = assertNotNull(matchAsset(release, "-macos-arm64.dmg"))
        assertEquals("RomMCart-0.1-beta.2-macos-arm64.dmg", asset.name)
        assertEquals("https://example/dmg", asset.url)
        assertEquals(95_000_000, asset.size)
        assertEquals("https://example/sums", asset.sumsUrl)
    }

    @Test
    fun `no installer for this platform means no in-app install`() {
        assertNull(matchAsset(release, "-linux-arm64.deb"))
    }

    @Test
    fun `unsupported platform means no in-app install`() {
        assertNull(matchAsset(release, null))
    }

    @Test
    fun `a release without a checksum manifest is never installable`() {
        // Releases published before the updater existed look exactly like this.
        val legacy = release.filterNot { it.name == "SHA256SUMS.txt" }
        assertNull(matchAsset(legacy, "-macos-arm64.dmg"))
    }

    // -- checksum manifest parsing -------------------------------------------

    private val sums = """
        3f786850e387550fdab836ed7e6dc881de23001b31940ba1a5c4b3f5e1f2a0c7  RomMCart-0.1-beta.2-windows-x64.msi
        89e6c98d92887913cadf06b2adb97f26cde4849b4b1ff5fdb4e1a1a6a3f1d0e2 *RomMCart-0.1-beta.2-macos-arm64.dmg
    """.trimIndent()

    @Test
    fun `reads the hash for a named file`() {
        assertEquals(
            "3f786850e387550fdab836ed7e6dc881de23001b31940ba1a5c4b3f5e1f2a0c7",
            parseSha256Sums(sums, "RomMCart-0.1-beta.2-windows-x64.msi"),
        )
    }

    @Test
    fun `tolerates the binary-mode asterisk`() {
        assertEquals(
            "89e6c98d92887913cadf06b2adb97f26cde4849b4b1ff5fdb4e1a1a6a3f1d0e2",
            parseSha256Sums(sums, "RomMCart-0.1-beta.2-macos-arm64.dmg"),
        )
    }

    @Test
    fun `a file the manifest doesn't list has no hash`() {
        assertNull(parseSha256Sums(sums, "RomMCart-0.1-beta.2-linux-x64.deb"))
    }

    @Test
    fun `malformed hashes are rejected rather than trusted`() {
        assertNull(parseSha256Sums("notahash  installer.msi", "installer.msi"))
        assertNull(parseSha256Sums("3f7868  installer.msi", "installer.msi"))
        assertNull(parseSha256Sums("installer.msi", "installer.msi"))
        assertNull(parseSha256Sums("", "installer.msi"))
    }
}
