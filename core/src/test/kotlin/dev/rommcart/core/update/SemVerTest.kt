package dev.rommcart.core.update

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SemVerTest {
    @Test
    fun higherCoreIsNewer() {
        assertTrue(SemVer.isNewer("0.2", "0.1"))
        assertTrue(SemVer.isNewer("1.0.0", "0.9.9"))
        assertFalse(SemVer.isNewer("0.1", "0.2"))
    }

    @Test
    fun missingCoreFieldsTreatedAsZero() {
        assertFalse(SemVer.isNewer("1.0", "1.0.0"))
        assertFalse(SemVer.isNewer("1.0.0", "1.0"))
        assertTrue(SemVer.isNewer("1.0.1", "1.0"))
    }

    @Test
    fun leadingVIsIgnored() {
        assertTrue(SemVer.isNewer("v0.2", "v0.1"))
        assertFalse(SemVer.isNewer("v0.1", "0.1"))
    }

    @Test
    fun releaseOutranksPreRelease() {
        assertTrue(SemVer.isNewer("1.0.0", "1.0.0-beta.1"))
        assertFalse(SemVer.isNewer("1.0.0-beta.1", "1.0.0"))
    }

    @Test
    fun preReleasesCompareByIdentifier() {
        assertTrue(SemVer.isNewer("1.0.0-beta.2", "1.0.0-beta.1"))
        assertFalse(SemVer.isNewer("1.0.0-beta.1", "1.0.0-beta.2"))
        // alpha < beta lexically
        assertTrue(SemVer.isNewer("1.0.0-beta.1", "1.0.0-alpha.9"))
    }

    @Test
    fun numericPreReleaseIdentifiersCompareNumerically() {
        // 10 > 9 numerically, not lexically
        assertTrue(SemVer.isNewer("0.1-beta.10", "0.1-beta.9"))
    }

    @Test
    fun buildMetadataIgnored() {
        assertFalse(SemVer.isNewer("1.0.0+build.5", "1.0.0"))
        assertFalse(SemVer.isNewer("1.0.0", "1.0.0+build.5"))
    }

    @Test
    fun equalVersionsAreNotNewer() {
        assertFalse(SemVer.isNewer("0.1-beta.1", "0.1-beta.1"))
    }
}
