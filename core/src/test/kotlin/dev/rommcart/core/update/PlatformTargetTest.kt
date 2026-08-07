package dev.rommcart.core.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlatformTargetTest {

    @Test
    fun `resolves the published targets`() {
        assertEquals("-windows-x64.msi", PlatformTarget.assetSuffixFor("Windows 11", "amd64"))
        assertEquals("-macos-arm64.dmg", PlatformTarget.assetSuffixFor("Mac OS X", "aarch64"))
        assertEquals("-linux-x64.deb", PlatformTarget.assetSuffixFor("Linux", "x86_64"))
    }

    @Test
    fun `normalises architecture aliases`() {
        assertEquals("-macos-x64.dmg", PlatformTarget.assetSuffixFor("Mac OS X", "x86_64"))
        assertEquals("-windows-arm64.msi", PlatformTarget.assetSuffixFor("Windows 11", "aarch64"))
    }

    @Test
    fun `unknown os or arch resolves to nothing`() {
        assertNull(PlatformTarget.assetSuffixFor("Windows 11", "ppc64"))
        assertNull(PlatformTarget.assetSuffixFor("SunOS", "amd64"))
    }
}
