package dev.rommcart.core.download

import dev.rommcart.core.emulator.atlas.AtlasData
import dev.rommcart.core.savesync.ContentHash
import java.io.File

/**
 * Checks a BIOS file against the vendored firmware identity table (see [AtlasData]).
 *
 * RomM already verifies what it knows about — [dev.rommcart.core.model.Firmware.isVerified] records its
 * verdict. This covers what the server cannot: files the user side-loaded into the BIOS folder, and files
 * the server has no hash for. 388 identities, generated from libretro-database's `System.dat`.
 */
object FirmwareVerifier {

    /**
     * The verdict on one file. Four states rather than a boolean, because a boolean collapses "we did not
     * establish this" into "fine" — emu-atlas removed exactly such a boolean from its own API after it
     * turned "unknown" into "nothing missing" into a green light.
     */
    enum class Verdict {
        /** The bytes match a published identity. */
        VERIFIED,

        /** The bytes are comparable to a published identity and do not match it. */
        MISMATCH,

        /** No verdict was reached: the file isn't there, or hashing was not asked for. */
        UNCHECKED,

        /** No verdict is possible: nothing published for this name, or its identity isn't comparable. */
        UNKNOWN,
    }

    /**
     * Checks [file] against the identity published for [fileName] (defaulting to the file's own name).
     *
     * Size is compared first — it settles most mismatches without reading a byte. Passing `verify = false`
     * asks for the cheap check only and yields [Verdict.UNCHECKED] rather than a hash-backed answer, so a
     * caller that skipped the work never reads as one that did it.
     */
    fun check(file: File, fileName: String = file.name, verify: Boolean = true): Verdict {
        val identity = AtlasData.firmwareIdentity(fileName) ?: return Verdict.UNKNOWN
        return checkAgainst(file, identity, verify)
    }

    /**
     * The comparison alone, against an [identity] the caller already has.
     *
     * Split out from [check] because looking a name up and comparing bytes are separate concerns: RomM
     * supplies its own hashes for firmware the vendored table has never heard of, and those deserve the
     * same four-state verdict rather than an ad-hoc equality check at the call site.
     */
    fun checkAgainst(file: File, identity: AtlasData.FirmwareIdentity, verify: Boolean = true): Verdict {
        // A romset zip's whole-file hash changes with romset version and merge mode while the file stays
        // perfectly correct, so a mismatch there would be a false alarm on a file the user cannot fix.
        if (!identity.isComparable) return Verdict.UNKNOWN
        if (!file.isFile) return Verdict.UNCHECKED

        identity.size?.let { if (file.length() != it) return Verdict.MISMATCH }
        if (!verify) return Verdict.UNCHECKED
        if (identity.md5 == null && identity.sha1 == null) return Verdict.UNKNOWN

        val digests = ContentHash.rawDigests(file, "MD5", "SHA-1") ?: return Verdict.UNCHECKED
        identity.md5?.let { if (!it.equals(digests["MD5"], ignoreCase = true)) return Verdict.MISMATCH }
        identity.sha1?.let { if (!it.equals(digests["SHA-1"], ignoreCase = true)) return Verdict.MISMATCH }
        return Verdict.VERIFIED
    }

    /**
     * What this file is, by its bytes rather than its name — every published identity with these bytes.
     *
     * One dump legitimately goes by several names across the cores that want it, so this returns a list.
     * Empty means the bytes match nothing published, which is not the same as the file being wrong.
     */
    fun identify(file: File): List<AtlasData.FirmwareIdentity> {
        val md5 = ContentHash.rawDigests(file, "MD5")?.get("MD5") ?: return emptyList()
        return AtlasData.firmwareByMd5(md5)
    }
}
