package dev.rommcart.core.model

/** A gaming platform/system synced from RomM. */
data class Platform(
    val id: Long,
    val rommId: Long,
    val slug: String,
    val fsSlug: String,
    val name: String,
    val displayName: String,
    val romCount: Int = 0,
    val logoPath: String? = null,
    val urlLogo: String? = null,
    val customRomPath: String? = null,
    /** Per-platform saves/states dir overrides; blank/null falls back to the assigned emulator's dirs. */
    val customSavesPath: String? = null,
    val customStatesPath: String? = null,
    /** Preferred ROM file extension for launch selection; null falls back to per-game [Game.fsExtension]. */
    val preferredExtension: String? = null,
    val syncEnabled: Boolean = true,
)

/** A game in the local library. */
data class Game(
    val id: Long = 0,
    val rommId: Long?,
    val platformId: Long,
    val platformSlug: String,
    val title: String,
    val sortTitle: String,
    val searchTitle: String,
    val fileName: String = "",
    val fsExtension: String? = null,
    val localPath: String? = null,
    val m3uPath: String? = null,
    val isMultiDisc: Boolean = false,
    val fileSizeBytes: Long? = null,
    // Metadata
    val summary: String? = null,
    val releaseYear: Int? = null,
    val genres: String? = null,
    val franchises: String? = null,
    val companies: String? = null,
    val collections: String? = null,
    val gameModes: String? = null,
    val regions: String? = null,
    val languages: String? = null,
    val players: String? = null,
    val rating: Double? = null,
    val youtubeVideoId: String? = null,
    val igdbId: Long? = null,
    val raId: Long? = null,
    // Non-null when RomM matched this ROM against the Hasheous known-good database ("verified").
    val hasheousId: Long? = null,
    // Media
    val coverPath: String? = null,
    val urlCover: String? = null,
    val backgroundPath: String? = null,
    val gradientColors: String? = null,
    val screenshotUrls: String? = null,
    /** Server resource path for the game's title-screen image (ScreenScraper/gamelist), null if none. */
    val urlTitleScreen: String? = null,
    /** Locally cached title screen; fetched on demand for the games the Continue Playing rail shows. */
    val titleScreenPath: String? = null,
    /** Locally cached first screenshot; fetched on demand for the games the Continue Playing rail shows. */
    val screenshotPath: String? = null,
    /** Path or URL to a single-file manual (RomM's `path_manual`/`url_manual`), null if none. */
    val manualUrl: String? = null,
    // User state
    val userRating: Int = 0,
    val userDifficulty: Int = 0,
    val completion: Int = 0,
    val status: String? = null,
    val backlogged: Boolean = false,
    val nowPlaying: Boolean = false,
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    // Play stats
    val playCount: Int = 0,
    val playTimeMinutes: Int = 0,
    val lastPlayed: Long? = null,
    val addedAt: Long = System.currentTimeMillis(),
    // Achievements
    val achievementCount: Int = 0,
    val earnedAchievementCount: Int = 0,
    val achievementsFetchedAt: Long? = null,
    /** Per-game save dir override; blank/null inherits the platform's (then the emulator's) save dir. */
    val customSavesPath: String? = null,
) {
    val isDownloaded: Boolean get() = localPath != null
    val genreList: List<String> get() = genres.toPipeList()
    val franchiseList: List<String> get() = franchises.toPipeList()
    val companyList: List<String> get() = companies.toPipeList()
    val collectionList: List<String> get() = collections.toPipeList()
    val gameModeList: List<String> get() = gameModes.toPipeList()
    val regionList: List<String> get() = regions.toPipeList()
    val languageList: List<String> get() = languages.toPipeList()
    /** The game's first screenshot from the pipe-joined [screenshotUrls] list, or null if it has none. */
    val firstScreenshotUrl: String? get() = screenshotUrls.toPipeList().firstOrNull()
}

/** An individual file belonging to a multi-file/multi-disc ROM. */
data class GameFile(
    val id: Long = 0,
    val gameId: Long,
    val rommFileId: Long,
    val fileName: String,
    val category: String? = null,
    val fileSizeBytes: Long = 0,
    val localPath: String? = null,
    val discIndex: Int? = null,
) {
    val isDownloaded: Boolean get() = localPath != null
    /** A launchable alternate version (translation/hack/patch/…), as opposed to the base ROM. */
    val isVariant: Boolean get() = category?.lowercase() in VARIANT_CATEGORIES
    /** Launchable as a ROM: the base game (null / "game") or a playable variant — not a manual/soundtrack/etc. */
    val isPlayable: Boolean get() = category == null || category.lowercase() in PLAYABLE_CATEGORIES

    /** A human label for the file, e.g. "Base game", "Translation", "Hack". */
    val variantLabel: String get() = when (val c = category?.lowercase()) {
        null, "game" -> "Base game"
        else -> c.replaceFirstChar { it.uppercase() }
    }

    companion object {
        /** RomM RomFileCategory values that are alternate playable ROMs (not the base, not media). */
        val VARIANT_CATEGORIES = setOf("hack", "translation", "patch", "mod", "update", "demo", "prototype", "dlc")
        val PLAYABLE_CATEGORIES = VARIANT_CATEGORIES + setOf("game")
    }
}

/** A user or virtual/smart collection. */
data class Collection(
    val id: Long = 0,
    val rommId: Long?,
    val name: String,
    val description: String? = null,
    val type: CollectionType,
    val isFavorite: Boolean = false,
    val coverPath: String? = null,
    val gameIds: List<Long> = emptyList(),
    val isPinned: Boolean = false,
    val pinOrder: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
    val isHidden: Boolean = false,
)

private fun String?.toPipeList(): List<String> =
    this?.split("|")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()

/**
 * How a collection was sourced. USER/SMART/FAVORITE are the user's own or server-shared collections;
 * GENRE/GAME_MODE/FRANCHISE are locally derived from game metadata (grouped in the Collections view).
 * VIRTUAL is the legacy catch-all for pre-split derived collections; kept so older DB rows still parse.
 */
enum class CollectionType { USER, VIRTUAL, SMART, FAVORITE, GENRE, GAME_MODE, FRANCHISE }

/** BIOS/firmware file for a platform. */
data class Firmware(
    val id: Long = 0,
    val rommId: Long,
    val platformId: Long,
    val fileName: String,
    val fileSizeBytes: Long = 0,
    val md5Hash: String? = null,
    val localPath: String? = null,
    /** RomM matched this file against its known-good firmware hashes. */
    val isVerified: Boolean = false,
)

/** A queued or in-flight download. */
data class DownloadItem(
    val id: Long = 0,
    val gameId: Long?,
    val rommId: Long,
    val rommFileId: Long? = null,
    val platformSlug: String,
    val title: String,
    val fileName: String,
    val kind: DownloadKind = DownloadKind.ROM,
    val totalBytes: Long = 0,
    val downloadedBytes: Long = 0,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val error: String? = null,
    val queuedAt: Long = System.currentTimeMillis(),
)

enum class DownloadKind { ROM, ROM_FILE, DISC, FIRMWARE }

enum class DownloadStatus { QUEUED, DOWNLOADING, EXTRACTING, COMPLETED, FAILED, PAUSED, WAITING_FOR_STORAGE }

/** Per-game achievement definition + earned state (display only). */
data class Achievement(
    val id: Long = 0,
    val gameId: Long,
    val raAchievementId: Long,
    val title: String,
    val description: String? = null,
    val points: Int = 0,
    val badgePath: String? = null,
    val badgeUrl: String? = null,
    val earned: Boolean = false,
    val earnedHardcore: Boolean = false,
    val earnedDate: String? = null,
    val displayOrder: Int = 0,
    /** RetroAchievements category: "progression", "missable", "win_condition", or null for a standard one. */
    val type: String? = null,
)

/** Emulator installed on this machine (detected or manually added). */
data class Emulator(
    val id: String,
    val name: String,
    val executablePath: String,
    val kind: EmulatorKind,
    val coresDir: String? = null,
    val savesDir: String? = null,
    val statesDir: String? = null,
    val systemDir: String? = null,
    val manuallyAdded: Boolean = false,
    /**
     * The user has corrected the directory fields by hand, so auto-detection must leave them alone.
     *
     * Distinct from [manuallyAdded], which marks a manually *added emulator* — an auto-detected one can
     * have hand-edited paths too. Without this, detection has no way to tell its own earlier output from
     * a correction, so it could either never refresh (and never deliver a fix) or always refresh (and
     * silently wipe the only recourse a user has when our resolution is wrong).
     */
    val dirsUserEdited: Boolean = false,
    val sortOrder: Int = 0,
)

enum class EmulatorKind { RETROARCH, STANDALONE }

/** Per-platform (and optional per-game) emulator/core assignment. */
data class EmulatorConfig(
    val id: Long = 0,
    val platformId: Long,
    val gameId: Long? = null,
    val emulatorId: String,
    val coreId: String? = null,
    val customArgs: String? = null,
)

/** A recorded play session pending upload to RomM. */
data class PlaySession(
    val id: Long = 0,
    val gameId: Long,
    val rommId: Long?,
    val startTime: Long,
    val endTime: Long,
    val durationMs: Long,
    val uploaded: Boolean = false,
)

/**
 * RomM treats saves (in-game save files) and states (emulator save-states) as two distinct
 * kinds of asset — separate server endpoints (`/api/saves` vs `/api/states`), separate schemas,
 * and no cross-sync between them. This mirrors that split locally rather than lumping both into
 * one "saves" bucket.
 */
enum class SaveKind { SAVE, STATE }

/** Save/state sync bookkeeping for a game/emulator pair. [kind] disambiguates which server resource [serverSaveId] refers to. */
data class SaveSyncRecord(
    val id: Long = 0,
    val gameId: Long,
    val rommId: Long,
    val emulator: String?,
    val fileName: String,
    val kind: SaveKind = SaveKind.SAVE,
    val slot: String? = null,
    val localPath: String? = null,
    val localHash: String? = null,
    val localModified: Long = 0,
    val serverSaveId: Long? = null,
    val serverHash: String? = null,
    val serverUpdatedAt: String? = null,
    val lastUploadedHash: String? = null,
    val status: SaveSyncStatus = SaveSyncStatus.UNKNOWN,
    /**
     * The server's stored filename, which can differ from [fileName]: RomM rewrites slotted
     * uploads with a " [YYYY-MM-DD_HH-MM-SS]" datetime tag. [fileName] stays the local name
     * (what scanLocal matches on); this holds the server's name for download/matching.
     */
    val serverFileName: String? = null,
)

enum class SaveSyncStatus { UNKNOWN, SYNCED, LOCAL_NEWER, SERVER_NEWER, CONFLICT }
