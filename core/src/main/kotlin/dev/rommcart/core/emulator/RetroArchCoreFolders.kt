package dev.rommcart.core.emulator

import dev.rommcart.core.model.SaveKind
import dev.rommcart.core.util.AppPaths
import java.io.File
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves where a RetroArch install actually keeps its saves, states and BIOS, reading directly from the
 * user's real config rather than guessing.
 *
 * Two separate pieces of knowledge:
 *
 *  - A libretro core id (e.g. "pcsx_rearmed") does NOT match the folder RetroArch saves into (e.g.
 *    "PCSX-ReARMed") — that folder name is the core's `corename`, found in its shipped
 *    `<coreId>_libretro.info` file.
 *  - Where the save *root* is, and whether it gets sorted into subfolders at all, are user settings in
 *    `retroarch.cfg`. See [layoutFor] and [saveRoot] for the resolution order.
 *
 * `info/` is a sibling of `cores/` in every install layout (portable Windows, Linux XDG, macOS
 * Application Support), but the main `retroarch.cfg` is not — see [configFileFor].
 */
object RetroArchCoreFolders {
    // ConcurrentHashMap throws NPE on null values, and a missing .info file (common — not every
    // platform's assigned core will have been downloaded) is a legitimate cache-worthy "not found"
    // result, so results are wrapped in Optional rather than cached as a raw nullable String.
    private val coreNameCache = ConcurrentHashMap<String, Optional<String>>()

    // Keyed on the cfg's mtime+size as well as its path: unlike a core's .info file, these values are
    // live user settings that drive WRITES. Serving a stale root after the user flips a setting mid-session
    // would land every subsequent save in the wrong folder until restart.
    private val layoutCache = ConcurrentHashMap<String, RetroArchLayout>()

    /**
     * The save-layout settings of one RetroArch install, as [RetroArchConfig] reads them.
     *
     * The three directory fields are null when the key is unset — absent, blank, or the literal
     * `"default"` — which means "the platform default applies", NOT "use the ROM's own folder". Callers
     * supply the platform default; see [saveRoot].
     */
    data class RetroArchLayout(
        val savefilesInContentDir: Boolean = false,
        val savestatesInContentDir: Boolean = false,
        val sortSavefilesByContent: Boolean = false,
        val sortSavestatesByContent: Boolean = false,
        val sortSavefilesByCore: Boolean = false,
        val sortSavestatesByCore: Boolean = false,
        val savefileDirectory: String? = null,
        val savestateDirectory: String? = null,
        val systemDirectory: String? = null,
    ) {
        fun inContentDir(kind: SaveKind) =
            if (kind == SaveKind.STATE) savestatesInContentDir else savefilesInContentDir

        fun sortByContent(kind: SaveKind) =
            if (kind == SaveKind.STATE) sortSavestatesByContent else sortSavefilesByContent

        fun sortByCore(kind: SaveKind) =
            if (kind == SaveKind.STATE) sortSavestatesByCore else sortSavefilesByCore

        fun directory(kind: SaveKind) =
            if (kind == SaveKind.STATE) savestateDirectory else savefileDirectory

        companion object {
            /** What an install tells us when we can't read its config: nothing. Callers fall back. */
            val UNKNOWN = RetroArchLayout()
        }
    }

    /** RetroArch's own display name for [coreId] (the save/state subfolder name), or null if unresolvable. */
    fun coreName(coresDir: String?, coreId: String?): String? {
        if (coresDir == null || coreId == null) return null
        return coreNameCache.getOrPut("$coresDir|$coreId") {
            val infoDir = infoDirFor(coresDir)
            val infoFile = infoDir?.let { File(it, "${coreId}_libretro.info") }?.takeIf { it.isFile }
            Optional.ofNullable(infoFile?.let { RetroArchConfig.parse(it)?.get("corename") })
        }.orElse(null)
    }

    /**
     * The install's save-layout settings, or [RetroArchLayout.UNKNOWN] when there's no readable config.
     *
     * [executablePath] resolves values carrying RetroArch's `:` application-directory prefix — the
     * ordinary spelling in Windows-portable configs. Without it such values stay unresolved and the
     * caller falls back, which is the honest answer: `:\saves` is not a literal relative path.
     */
    fun layoutFor(coresDir: String?, executablePath: String? = null): RetroArchLayout {
        if (coresDir == null) return RetroArchLayout.UNKNOWN
        val cfg = configFileFor(coresDir) ?: return RetroArchLayout.UNKNOWN
        val key = "$coresDir|${cfg.path}|${cfg.lastModified()}|${cfg.length()}"
        return layoutCache.getOrPut(key) { readLayout(cfg, executablePath) }
    }

    private fun readLayout(cfg: File, executablePath: String?): RetroArchLayout {
        val parsed = RetroArchConfig.parse(cfg) ?: return RetroArchLayout.UNKNOWN
        val home = System.getProperty("user.home")
        // A .app bundle is a directory, so the "executable" we store on macOS may be the bundle itself;
        // either way the application directory RetroArch expands ":" against is the binary's parent.
        val appDir = executablePath?.let(::File)?.parentFile

        fun dir(key: String) = RetroArchConfig.directoryValue(parsed[key], home, appDir)
        fun flag(key: String) = RetroArchConfig.bool(parsed[key]) ?: false

        return RetroArchLayout(
            savefilesInContentDir = flag("savefiles_in_content_dir"),
            savestatesInContentDir = flag("savestates_in_content_dir"),
            sortSavefilesByContent = flag("sort_savefiles_by_content_enable"),
            sortSavestatesByContent = flag("sort_savestates_by_content_enable"),
            sortSavefilesByCore = flag("sort_savefiles_enable"),
            sortSavestatesByCore = flag("sort_savestates_enable"),
            savefileDirectory = dir("savefile_directory"),
            savestateDirectory = dir("savestate_directory"),
            systemDirectory = dir("system_directory"),
        )
    }

    /**
     * The save/state root for this install, resolved through RetroArch's own precedence:
     *
     *  1. `savefiles_in_content_dir` — the ROM's own directory, overriding every path key. Returns null
     *     here because that root is a property of the content, not the install; [contentDir] fills it
     *     when the caller knows which ROM is in play.
     *  2. The `savefile_directory` / `savestate_directory` key, when set and resolvable.
     *  3. The per-OS platform default ([platformDefaultRoot]).
     *
     * Deliberately never returns a computed path it isn't sure of: an unreadable config or an
     * unresolvable value drops to (3), which is what this app did before it read configs at all. The
     * failure modes here are asymmetric — looking in the wrong folder is visible and harmless, writing a
     * save to a confidently wrong absolute path is neither.
     */
    fun saveRoot(
        coresDir: String?,
        installDir: File?,
        kind: SaveKind,
        executablePath: String? = null,
        contentDir: File? = null,
    ): File? {
        val layout = layoutFor(coresDir, executablePath)
        if (layout.inContentDir(kind)) return contentDir
        layout.directory(kind)?.let { return File(it) }
        return platformDefaultRoot(installDir, kind)
    }

    /**
     * Where RetroArch puts saves when the config says nothing — the case a stock install is in, and the
     * one emu-atlas has no values for outside Linux.
     *
     * Windows portable and Linux both keep them beside the install root; macOS puts them under
     * ~/Documents/RetroArch (a notarized .app bundle can hold no user data), which
     * [MacAppBundle.retroArchDocumentsDir] already encodes.
     */
    fun platformDefaultRoot(installDir: File?, kind: SaveKind): File? {
        val leaf = if (kind == SaveKind.STATE) "states" else "saves"
        if (AppPaths.isMac && installDir != null && MacAppBundle.isBundle(installDir.path)) {
            return MacAppBundle.retroArchDocumentsDir().resolve(leaf)
        }
        return installDir?.let { File(it, leaf) }
    }

    /** Whether this install sorts saves/states into a per-core subfolder named after the core's `corename`. */
    fun sortByCoreEnabled(coresDir: String?, kind: SaveKind, executablePath: String? = null): Boolean =
        layoutFor(coresDir, executablePath).sortByCore(kind)

    /** Whether this install sorts saves/states into a subfolder named after the ROM's own directory. */
    fun sortByContentEnabled(coresDir: String?, kind: SaveKind, executablePath: String? = null): Boolean =
        layoutFor(coresDir, executablePath).sortByContent(kind)

    /**
     * Applies the two sorting stages to an already-selected [root], in RetroArch's order
     * (`runloop.c:8822-8841`): the content component first, then the core component. They run regardless
     * of how the root was chosen, including when it is the ROM's own directory.
     *
     * [contentDirName] is the name of the ROM's containing folder and [coreFolder] the core's `corename`;
     * a stage whose input is unknown is skipped rather than filled with a placeholder.
     */
    fun applySorting(
        root: File,
        coresDir: String?,
        kind: SaveKind,
        contentDirName: String? = null,
        coreFolder: String? = null,
        executablePath: String? = null,
    ): File {
        val layout = layoutFor(coresDir, executablePath)
        var dir = root
        if (layout.sortByContent(kind) && contentDirName != null) dir = File(dir, contentDirName)
        if (layout.sortByCore(kind) && coreFolder != null) dir = File(dir, coreFolder)
        return dir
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
}
