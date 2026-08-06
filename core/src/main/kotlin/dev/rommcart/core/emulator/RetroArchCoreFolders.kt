package dev.rommcart.core.emulator

import dev.rommcart.core.model.SaveKind
import java.io.File
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves RetroArch's per-core save/state subfolder layout, reading directly from the user's
 * real install rather than guessing: a libretro core id (e.g. "pcsx_rearmed") does NOT match the
 * folder RetroArch actually saves into (e.g. "PCSX-ReARMed") — that folder name is the core's
 * `corename`, found in its shipped `<coreId>_libretro.info` file. Whether RetroArch uses per-core
 * subfolders at all is itself a user setting (`sort_savefiles_enable`/`sort_savestates_enable` in
 * retroarch.cfg), so we read that too instead of assuming the layout is always active.
 *
 * `info/` is a sibling of `cores/` in every install layout (portable Windows, Linux XDG, macOS
 * Application Support), but the main `retroarch.cfg` is not — see [configFileFor].
 */
object RetroArchCoreFolders {
    // ConcurrentHashMap throws NPE on null values, and a missing .info file (common — not every
    // platform's assigned core will have been downloaded) is a legitimate cache-worthy "not found"
    // result, so results are wrapped in Optional rather than cached as a raw nullable String.
    private val coreNameCache = ConcurrentHashMap<String, Optional<String>>()
    private val sortEnabledCache = ConcurrentHashMap<String, Boolean>()

    /** RetroArch's own display name for [coreId] (the save/state subfolder name), or null if unresolvable. */
    fun coreName(coresDir: String?, coreId: String?): String? {
        if (coresDir == null || coreId == null) return null
        return coreNameCache.getOrPut("$coresDir|$coreId") {
            val infoDir = infoDirFor(coresDir)
            val infoFile = infoDir?.let { File(it, "${coreId}_libretro.info") }?.takeIf { it.isFile }
            Optional.ofNullable(infoFile?.let { readValue(it, "corename") })
        }.orElse(null)
    }

    /** Whether this RetroArch install is configured to sort saves/states into per-core subfolders. */
    fun sortByCoreEnabled(coresDir: String?, kind: SaveKind): Boolean {
        if (coresDir == null) return false
        return sortEnabledCache.getOrPut("$coresDir|$kind") {
            val cfg = configFileFor(coresDir) ?: return@getOrPut false
            val key = if (kind == SaveKind.STATE) "sort_savestates_enable" else "sort_savefiles_enable"
            readValue(cfg, key) == "true"
        }
    }

    private fun infoDirFor(coresDir: String): File? {
        val root = File(coresDir).parentFile ?: return null
        File(root, "info").takeIf { it.isDirectory }?.let { return it }
        return File(coresDir, "info").takeIf { it.isDirectory }
    }

    /**
     * The main `retroarch.cfg`, whose location differs by install layout: Windows portable and
     * Linux XDG keep it beside `cores/` at the root, while macOS puts it under `config/`. On the
     * root-level layouts `config/` still exists but holds only per-core/per-game override configs,
     * so probing for the file itself (not the directory) is what distinguishes them.
     */
    private fun configFileFor(coresDir: String): File? {
        val root = File(coresDir).parentFile ?: return null
        return listOf(File(root, "retroarch.cfg"), File(root, "config/retroarch.cfg"))
            .firstOrNull { it.isFile }
    }

    private fun readValue(file: File, key: String): String? =
        file.useLines { lines ->
            lines.firstOrNull { it.trimStart().startsWith(key) }
        }?.substringAfter('=')?.trim()?.trim('"')
}
