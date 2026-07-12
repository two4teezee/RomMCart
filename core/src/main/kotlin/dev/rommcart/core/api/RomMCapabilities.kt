package dev.rommcart.core.api

/**
 * Feature gating by RomM server version, mirroring Argosy Launcher's
 * RomMCapabilities (4.7 devices / 4.8 device sync / 4.9 negotiate+sessions / 5.0 device auth).
 */
data class RomMCapabilities(
    val rawVersion: String,
    val supportsDeviceApi: Boolean,
    val supportsDeviceSyncMode: Boolean,
    val supportsSyncNegotiate: Boolean,
    val supportsPlaySessionIngest: Boolean,
    val trustsServerHash: Boolean,
    val supportsDeviceAuth: Boolean,
) {
    companion object {
        val NONE = RomMCapabilities("0.0.0", false, false, false, false, false, false)

        fun from(version: String): RomMCapabilities {
            val v = parse(version)
            return RomMCapabilities(
                rawVersion = version,
                supportsDeviceApi = v >= Version(4, 7, 0),
                supportsDeviceSyncMode = v >= Version(4, 8, 0),
                supportsSyncNegotiate = v >= Version(4, 9, 0),
                supportsPlaySessionIngest = v >= Version(4, 9, 0),
                trustsServerHash = v >= Version(4, 9, 0),
                supportsDeviceAuth = v >= Version(5, 0, 0),
            )
        }

        private fun parse(raw: String): Version {
            // Handles "5.0.0-alpha.2", "4.9.1-beta.1", plain "4.9.2"
            val core = raw.substringBefore('-').trim()
            val parts = core.split('.').mapNotNull { it.toIntOrNull() }
            return Version(
                parts.getOrElse(0) { 0 },
                parts.getOrElse(1) { 0 },
                parts.getOrElse(2) { 0 },
            )
        }
    }

    private data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
        override fun compareTo(other: Version): Int =
            compareValuesBy(this, other, Version::major, Version::minor, Version::patch)
    }
}
