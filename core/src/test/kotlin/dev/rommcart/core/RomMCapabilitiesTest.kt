package dev.rommcart.core

import dev.rommcart.core.api.RomMCapabilities
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RomMCapabilitiesTest {
    @Test
    fun oldServerHasNoDeviceApis() {
        val caps = RomMCapabilities.from("4.6.0")
        assertFalse(caps.supportsDeviceApi)
        assertFalse(caps.supportsSyncNegotiate)
        assertFalse(caps.supportsDeviceAuth)
    }

    @Test
    fun deviceApiGatedAt470() {
        assertTrue(RomMCapabilities.from("4.7.0").supportsDeviceApi)
        assertFalse(RomMCapabilities.from("4.6.9").supportsDeviceApi)
    }

    @Test
    fun negotiateAndSessionsGatedAt490() {
        val caps = RomMCapabilities.from("4.9.0")
        assertTrue(caps.supportsSyncNegotiate)
        assertTrue(caps.supportsPlaySessionIngest)
        assertTrue(caps.trustsServerHash)
    }

    @Test
    fun deviceAuthGatedAt500() {
        assertTrue(RomMCapabilities.from("5.0.0").supportsDeviceAuth)
        assertFalse(RomMCapabilities.from("4.9.2").supportsDeviceAuth)
    }

    @Test
    fun parsesPreReleaseVersions() {
        val caps = RomMCapabilities.from("5.0.0-alpha.2")
        assertTrue(caps.supportsDeviceAuth)
        assertTrue(caps.supportsSyncNegotiate)
    }
}
