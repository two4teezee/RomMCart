package dev.rommcart.core.emulator.atlas

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * World knowledge vendored from [emu-atlas](https://github.com/danielcopper/emu-atlas) (MIT), loaded off
 * the classpath from `core/src/main/resources/atlas/`.
 *
 * We do not depend on emu-atlas itself: it is a Python library with no Windows or macOS path knowledge,
 * and its own design principle is that path *lists* are the trap. What we take is the part that is not
 * about paths at all and does not vary by OS — firmware byte identities, and the cores whose save
 * behaviour deviates from RetroArch's standard rule. `PROVENANCE.json` records which upstream commit the
 * files came from; `scripts/sync_atlas_data.py` refreshes them.
 *
 * Loading is **fail-closed on schema**: an upstream version this code has not been taught to read throws
 * rather than degrading quietly, because a firmware table that silently stops verifying looks exactly
 * like one that verifies everything.
 */
object AtlasData {

    /** Schema versions this code reads. Changing either is a code change — see `sync_atlas_data.py`. */
    const val FIRMWARE_VERSION = "5.0.0"
    const val ODDITIES_SCHEMA = 1

    private val json = Json { ignoreUnknownKeys = true }

    /** One firmware file's byte identity: what a correct copy of this file *is*. */
    data class FirmwareIdentity(
        val fileName: String,
        val md5: String?,
        val sha1: String?,
        val size: Long?,
    ) {
        /**
         * Whether a whole-file hash mismatch means anything for this entry.
         *
         * Container formats — MAME-style romset zips, `scummvm.zip`, `ecwolf.pk3` — hash differently per
         * romset version and merge mode while still being perfectly correct files. emu-atlas flags the
         * same set as non-comparable in its roadmap; the real fix belongs in the table as a per-entry
         * statement of identity kind, which upstream has not shipped, so this reads the container
         * extension rather than inventing a per-file list that would drift.
         */
        val isComparable: Boolean
            get() = fileName.substringAfterLast('.', "").lowercase() !in CONTAINER_EXTENSIONS
    }

    /**
     * A rule card for a core whose save behaviour deviates from RetroArch's standard `savefile_directory`
     * rule.
     *
     * The card states **which** live config option governs the core and what its values mean; the current
     * value is always read off the machine, never from here. That boundary is the point — a card that
     * carried the value would be a static list going stale, which is the thing emu-atlas exists to avoid.
     */
    data class CoreRuleCard(
        val coreId: String,
        /** Every name this card matches: `.so` basenames plus the display `library_name` the core reports. */
        val identifiers: Set<String>,
        val governingOptionKey: String?,
        val governingOptionDefault: String?,
        val modes: Map<String, SaveMode>,
    )

    /** One mode of a governed core: where it saves and what the file set looks like in that mode. */
    data class SaveMode(
        val root: String?,
        val subdir: String?,
        val granularity: String?,
        /** Declared file names. May carry `<rom_stem>` and `<save_id>` holes — see [resolveFiles]. */
        val files: List<String>,
    )

    private val CONTAINER_EXTENSIONS = setOf("zip", "pk3", "7z")

    // --- firmware identities ---------------------------------------------------------------------

    private val firmware: Map<String, FirmwareIdentity> by lazy {
        val root = readObject("firmware_hashes.json")
        val version = root["_meta"]?.jsonObject?.get("version")?.jsonPrimitive?.contentOrNull
        require(version == FIRMWARE_VERSION) {
            "atlas firmware_hashes.json declares version $version, this build reads $FIRMWARE_VERSION"
        }
        val files = root["files"]?.jsonObject
            ?: error("atlas firmware_hashes.json has no 'files' object")
        files.entries.associate { (name, entry) ->
            val o = entry.jsonObject
            name to FirmwareIdentity(
                fileName = name,
                md5 = o["md5"]?.jsonPrimitive?.contentOrNull?.lowercase(),
                sha1 = o["sha1"]?.jsonPrimitive?.contentOrNull?.lowercase(),
                size = o["size"]?.jsonPrimitive?.longOrNull,
            )
        }
    }

    private val firmwareByMd5: Map<String, List<FirmwareIdentity>> by lazy {
        firmware.values.filter { it.md5 != null }.groupBy { it.md5!! }
    }

    /**
     * The identity for a firmware file name.
     *
     * Entries are keyed the way the declaring core asks for them, which for some systems includes a
     * subdirectory (`dc/naomi.zip`). A bare name still matches such an entry, since a client that has the
     * file in hand knows its name but not necessarily the subfolder the core wants it in.
     */
    fun firmwareIdentity(fileName: String): FirmwareIdentity? {
        firmware[fileName]?.let { return it }
        val bare = fileName.substringAfterLast('/').substringAfterLast('\\')
        firmware[bare]?.let { return it }
        return firmware.entries.firstOrNull { it.key.substringAfterLast('/').equals(bare, ignoreCase = true) }?.value
    }

    /** Every firmware file known to have these bytes — one dump legitimately goes by several names. */
    fun firmwareByMd5(md5: String): List<FirmwareIdentity> = firmwareByMd5[md5.lowercase()].orEmpty()

    /** Total identities loaded — used by tests to prove the table is not silently empty. */
    val firmwareCount: Int get() = firmware.size

    // --- core rule cards -------------------------------------------------------------------------

    private val ruleCards: List<CoreRuleCard> by lazy {
        val root = readObject("core_oddities.json")
        val schema = root["schema"]?.jsonPrimitive?.int
        require(schema == ODDITIES_SCHEMA) {
            "atlas core_oddities.json declares schema $schema, this build reads $ODDITIES_SCHEMA"
        }
        root["cores"]?.jsonObject?.entries?.map { (coreId, entry) ->
            val card = entry.jsonObject
            val ids = card["identifiers"]?.jsonObject
            val names = buildSet {
                add(coreId)
                listOf("so", "library_name").forEach { field ->
                    ids?.get(field)?.let { array ->
                        array.jsonArrayOrNull()?.forEach { v ->
                            v.jsonPrimitive.contentOrNull?.let { add(it.removeSuffix("_libretro.so")) }
                        }
                    }
                }
            }
            val saves = card["saves"]?.jsonObject
            val option = saves?.get("governing_option")?.jsonObject
            CoreRuleCard(
                coreId = coreId,
                identifiers = names,
                governingOptionKey = option?.get("key")?.jsonPrimitive?.contentOrNull,
                governingOptionDefault = option?.get("default")?.jsonPrimitive?.contentOrNull,
                modes = saves?.get("modes")?.jsonObject?.entries?.associate { (mode, m) ->
                    val o = m.jsonObject
                    mode to SaveMode(
                        root = o["root"]?.jsonPrimitive?.contentOrNull,
                        subdir = o["subdir"]?.jsonPrimitive?.contentOrNull,
                        granularity = o["granularity"]?.jsonPrimitive?.contentOrNull,
                        files = o["files"]?.jsonArrayOrNull()
                            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                            .orEmpty(),
                    )
                }.orEmpty(),
            )
        }.orEmpty()
    }

    /** The rule card governing this core, matched on every name the card claims. Null for the standard rule. */
    fun ruleCardFor(coreId: String?): CoreRuleCard? {
        if (coreId == null) return null
        val needle = coreId.removeSuffix("_libretro.so").removeSuffix("_libretro")
        return ruleCards.firstOrNull { card ->
            card.identifiers.any { it.equals(needle, ignoreCase = true) }
        }
    }

    /** Cards loaded — used by tests to prove the file parsed into something. */
    val ruleCardCount: Int get() = ruleCards.size

    /**
     * A mode's declared file names with the holes we can fill filled, or null when we cannot state them.
     *
     * `<rom_stem>` we fill from the ROM. `<save_id>` we never can — it is a serial or title id the
     * emulator reads out of the ROM itself, which identifying that content is a different job from
     * locating it (emu-atlas hands the same hole to its callers). A file set that still carries a hole is
     * reported as unknown rather than guessed, because a guessed save filename is a save silently not
     * synced.
     */
    fun resolveFiles(mode: SaveMode, romStem: String?): List<String>? {
        if (mode.files.isEmpty()) return null
        val filled = mode.files.map { name ->
            if (romStem != null) name.replace(ROM_STEM_HOLE, romStem) else name
        }
        return if (filled.any { it.contains('<') }) null else filled
    }

    private const val ROM_STEM_HOLE = "<rom_stem>"

    // --- loading ---------------------------------------------------------------------------------

    private fun readObject(name: String): JsonObject {
        val stream = AtlasData::class.java.getResourceAsStream("/atlas/$name")
            ?: error("Vendored atlas data /atlas/$name is missing from the jar")
        val text = stream.bufferedReader().use { it.readText() }
        return json.parseToJsonElement(text).jsonObject
    }

    private fun kotlinx.serialization.json.JsonElement.jsonArrayOrNull() =
        this as? kotlinx.serialization.json.JsonArray
}
