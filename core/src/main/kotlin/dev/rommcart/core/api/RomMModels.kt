package dev.rommcart.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// ---------------------------------------------------------------------------
// Heartbeat
// ---------------------------------------------------------------------------

@Serializable
data class HeartbeatResponse(
    @SerialName("SYSTEM") val system: HeartbeatSystem? = null,
    @SerialName("METADATA_SOURCES") val metadataSources: JsonObject? = null,
) {
    val version: String get() = system?.version ?: "0.0.0"
}

@Serializable
data class HeartbeatSystem(
    @SerialName("VERSION") val version: String? = null,
    @SerialName("SHOW_SETUP_WIZARD") val showSetupWizard: Boolean? = null,
)

// ---------------------------------------------------------------------------
// Auth
// ---------------------------------------------------------------------------

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    @SerialName("expires") val expires: Long? = null,
)

@Serializable
data class PairingCodeRequest(val code: String)

@Serializable
data class PairingCodeResponse(
    @SerialName("raw_token") val rawToken: String,
    val id: Long? = null,
    val name: String? = null,
    @SerialName("user_id") val userId: Long? = null,
)

@Serializable
data class DeviceAuthInitRequest(
    @SerialName("client_device_identifier") val clientDeviceIdentifier: String,
    val name: String,
    val client: String,
    val platform: String,
    @SerialName("client_version") val clientVersion: String,
    @SerialName("requested_scopes") val requestedScopes: List<String>,
)

@Serializable
data class DeviceAuthInitResponse(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_path") val verificationPath: String? = null,
    @SerialName("verification_path_complete") val verificationPathComplete: String? = null,
    @SerialName("expires_in") val expiresIn: Long = 900,
    val interval: Long = 5,
)

@Serializable
data class DeviceAuthTokenRequest(@SerialName("device_code") val deviceCode: String)

@Serializable
data class DeviceAuthTokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("device_id") val deviceId: String? = null,
    val detail: String? = null,
)

// ---------------------------------------------------------------------------
// Users
// ---------------------------------------------------------------------------

@Serializable
data class RomMUser(
    val id: Long = 0,
    val username: String = "",
    val enabled: Boolean = true,
    val role: String? = null,
    @SerialName("ra_username") val raUsername: String? = null,
    @SerialName("ra_progression") val raProgression: RaProgression? = null,
    @SerialName("avatar_path") val avatarPath: String? = null,
)

@Serializable
data class RaProgression(
    val total: Long? = null,
    val results: List<RaGameProgression> = emptyList(),
)

@Serializable
data class RaGameProgression(
    @SerialName("rom_ra_id") val romRaId: Long? = null,
    @SerialName("max_possible") val maxPossible: Long? = null,
    @SerialName("num_awarded") val numAwarded: Long? = null,
    @SerialName("num_awarded_hardcore") val numAwardedHardcore: Long? = null,
    @SerialName("earned_achievements") val earnedAchievements: List<RaEarnedAchievement> = emptyList(),
)

@Serializable
data class RaEarnedAchievement(
    val id: String? = null,
    @SerialName("ra_id") val raId: Long? = null,
    val date: String? = null,
    @SerialName("date_hardcore") val dateHardcore: String? = null,
)

@Serializable
data class RaRefreshRequest(val incremental: Boolean = true)

// ---------------------------------------------------------------------------
// Platforms & firmware
// ---------------------------------------------------------------------------

@Serializable
data class RomMPlatform(
    val id: Long,
    val slug: String = "",
    @SerialName("fs_slug") val fsSlug: String? = null,
    val name: String = "",
    @SerialName("custom_name") val customName: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("rom_count") val romCount: Int = 0,
    @SerialName("url_logo") val urlLogo: String? = null,
    val firmware: List<RomMFirmware> = emptyList(),
) {
    val effectiveName: String get() = customName?.takeIf { it.isNotBlank() } ?: displayName ?: name
}

@Serializable
data class RomMFirmware(
    val id: Long,
    @SerialName("file_name") val fileName: String = "",
    @SerialName("file_size_bytes") val fileSizeBytes: Long = 0,
    @SerialName("md5_hash") val md5Hash: String? = null,
    @SerialName("crc_hash") val crcHash: String? = null,
    @SerialName("sha1_hash") val sha1Hash: String? = null,
    @SerialName("is_verified") val isVerified: Boolean = false,
)

// ---------------------------------------------------------------------------
// Stats
// ---------------------------------------------------------------------------

/**
 * Server-wide library totals from `GET /api/stats`, counted across *all* platforms on the server
 * (independent of what this client has synced). [totalFilesizeBytes] is the total ROM size in bytes.
 */
@Serializable
data class RomMStats(
    @SerialName("PLATFORMS") val platforms: Int = 0,
    @SerialName("ROMS") val roms: Int = 0,
    @SerialName("SAVES") val saves: Int = 0,
    @SerialName("STATES") val states: Int = 0,
    @SerialName("SCREENSHOTS") val screenshots: Int = 0,
    @SerialName("TOTAL_FILESIZE_BYTES") val totalFilesizeBytes: Long = 0,
)

// ---------------------------------------------------------------------------
// ROMs
// ---------------------------------------------------------------------------

@Serializable
data class RomsPage(
    val items: List<RomMRom> = emptyList(),
    val total: Int = 0,
    val limit: Int? = null,
    val offset: Int? = null,
)

/** RomM serves cached resources (covers, screenshots, artwork, badges) under this root path. */
const val ROMM_RESOURCES_PATH = "/assets/romm/resources"

/**
 * Subset of RomM's `ss_metadata` / `gamelist_metadata`: local resource paths for artwork beyond
 * screenshots (title screen, box art, physical media, marquee, logo, bezel, miximage). These are raw
 * paths — see [RomMRom.artworkUrls] for fetchable URLs. Unknown fields are ignored.
 */
@Serializable
data class RomMArtworkMetadata(
    @SerialName("title_screen_path") val titleScreenPath: String? = null,
    @SerialName("box3d_path") val box3dPath: String? = null,
    @SerialName("physical_path") val physicalPath: String? = null,
    @SerialName("miximage_path") val miximagePath: String? = null,
    @SerialName("marquee_path") val marqueePath: String? = null,
    @SerialName("logo_path") val logoPath: String? = null,
    @SerialName("bezel_path") val bezelPath: String? = null,
)

@Serializable
data class RomMRom(
    val id: Long,
    @SerialName("platform_id") val platformId: Long = 0,
    @SerialName("platform_slug") val platformSlug: String? = null,
    @SerialName("platform_fs_slug") val platformFsSlug: String? = null,
    @SerialName("platform_display_name") val platformDisplayName: String? = null,
    val name: String? = null,
    val slug: String? = null,
    @SerialName("fs_name") val fsName: String = "",
    @SerialName("fs_name_no_ext") val fsNameNoExt: String? = null,
    @SerialName("fs_name_no_tags") val fsNameNoTags: String? = null,
    @SerialName("fs_extension") val fsExtension: String? = null,
    @SerialName("fs_size_bytes") val fsSizeBytes: Long = 0,
    val summary: String? = null,
    @SerialName("first_release_date") val firstReleaseDate: String? = null,
    @SerialName("youtube_video_id") val youtubeVideoId: String? = null,
    @SerialName("average_rating") val averageRating: Double? = null,
    val genres: List<String> = emptyList(),
    val franchises: List<String> = emptyList(),
    val companies: List<String> = emptyList(),
    @SerialName("game_modes") val gameModes: List<String> = emptyList(),
    val regions: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val multi: Boolean = false,
    @SerialName("has_multiple_files") val hasMultipleFiles: Boolean = false,
    @SerialName("igdb_id") val igdbId: Long? = null,
    @SerialName("moby_id") val mobyId: Long? = null,
    @SerialName("ra_id") val raId: Long? = null,
    @SerialName("ss_id") val ssId: Long? = null,
    @SerialName("launchbox_id") val launchboxId: Long? = null,
    // Non-null when RomM matched this ROM against the Hasheous known-good hash database ("verified").
    @SerialName("hasheous_id") val hasheousId: Long? = null,
    @SerialName("path_cover_small") val pathCoverSmall: String? = null,
    @SerialName("path_cover_large") val pathCoverLarge: String? = null,
    @SerialName("url_cover") val urlCover: String? = null,
    @SerialName("has_manual") val hasManual: Boolean = false,
    @SerialName("path_manual") val pathManual: String? = null,
    @SerialName("url_manual") val urlManual: String? = null,
    @SerialName("path_screenshots") val pathScreenshots: List<String> = emptyList(),
    @SerialName("url_screenshots") val urlScreenshots: List<String> = emptyList(),
    @SerialName("merged_screenshots") val mergedScreenshots: List<String> = emptyList(),
    // ScreenScraper / EmulationStation-gamelist artwork (box art, marquee, logo, …) beyond screenshots.
    @SerialName("ss_metadata") val ssMetadata: RomMArtworkMetadata? = null,
    @SerialName("gamelist_metadata") val gamelistMetadata: RomMArtworkMetadata? = null,
    val files: List<RomMFile> = emptyList(),
    val siblings: List<RomMSibling> = emptyList(),
    @SerialName("rom_user") val romUser: RomMRomUser? = null,
    // The caller's notes plus other users' public ones, already sorted newest-first by the server. This
    // is the only working read path for notes — see RomMApi.getRomNotes for why.
    @SerialName("all_user_notes") val allUserNotes: List<RomMNote> = emptyList(),
    val metadatum: RomMMetadatum? = null,
    @SerialName("ra_metadata") val raMetadata: JsonElement? = null,
    @SerialName("merged_ra_metadata") val mergedRaMetadata: JsonElement? = null,
    @SerialName("igdb_metadata") val igdbMetadata: JsonElement? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    val displayTitle: String get() = name?.takeIf { it.isNotBlank() } ?: fsNameNoExt ?: fsName

    /**
     * Artwork image URLs (root-relative resource paths, resolvable via `downloadAsset`/media fetch) —
     * box art, physical media, miximage, marquee, logo, bezel — mirroring RomM's media carousel:
     * `ss_metadata` preferred, `gamelist_metadata` as the fallback for the shared fields.
     */
    val artworkUrls: List<String>
        get() = listOfNotNull(
            ssMetadata?.titleScreenPath ?: gamelistMetadata?.titleScreenPath,
            ssMetadata?.box3dPath ?: gamelistMetadata?.box3dPath,
            ssMetadata?.physicalPath ?: gamelistMetadata?.physicalPath,
            ssMetadata?.miximagePath ?: gamelistMetadata?.miximagePath,
            ssMetadata?.marqueePath ?: gamelistMetadata?.marqueePath,
            ssMetadata?.logoPath,
            ssMetadata?.bezelPath,
        ).filter { it.isNotBlank() }.distinct().map { "$ROMM_RESOURCES_PATH/${it.removePrefix("/")}" }

    /**
     * The title-screen image as a fetchable resource path, or null when neither scraper supplied one.
     * Mirrors the server's own continue-playing pick (`utils/screenshots.py`): ScreenScraper first,
     * then the gamelist.
     */
    val titleScreenUrl: String?
        get() = (ssMetadata?.titleScreenPath ?: gamelistMetadata?.titleScreenPath)
            ?.takeIf { it.isNotBlank() }
            ?.let { "$ROMM_RESOURCES_PATH/${it.removePrefix("/")}" }

    // Metadata lives under `metadatum`; fall back to any top-level values.
    val effGenres: List<String> get() = metadatum?.genres?.takeIf { it.isNotEmpty() } ?: genres
    val effFranchises: List<String> get() = metadatum?.franchises?.takeIf { it.isNotEmpty() } ?: franchises
    val effCompanies: List<String> get() = metadatum?.companies?.takeIf { it.isNotEmpty() } ?: companies
    val effGameModes: List<String> get() = metadatum?.gameModes?.takeIf { it.isNotEmpty() } ?: gameModes
    val effCollections: List<String> get() = metadatum?.collections ?: emptyList()
    val effPlayerCount: String? get() = metadatum?.playerCount
    val effRating: Double? get() = metadatum?.averageRating ?: averageRating
    val effReleaseEpoch: Long? get() = metadatum?.firstReleaseDate
    /** Prefer merged (badge-enriched) RA metadata, falling back to raw. */
    val achievementsMetadata: JsonElement? get() = mergedRaMetadata ?: raMetadata
}

@Serializable
data class RomMMetadatum(
    val genres: List<String> = emptyList(),
    val franchises: List<String> = emptyList(),
    val collections: List<String> = emptyList(),
    val companies: List<String> = emptyList(),
    @SerialName("game_modes") val gameModes: List<String> = emptyList(),
    @SerialName("player_count") val playerCount: String? = null,
    @SerialName("first_release_date") val firstReleaseDate: Long? = null,
    @SerialName("average_rating") val averageRating: Double? = null,
)

@Serializable
data class RomMFile(
    val id: Long,
    @SerialName("rom_id") val romId: Long = 0,
    @SerialName("file_name") val fileName: String = "",
    @SerialName("file_path") val filePath: String? = null,
    @SerialName("file_size_bytes") val fileSizeBytes: Long = 0,
    @SerialName("full_path") val fullPath: String? = null,
    val category: String? = null,
    @SerialName("crc_hash") val crcHash: String? = null,
    @SerialName("md5_hash") val md5Hash: String? = null,
    @SerialName("sha1_hash") val sha1Hash: String? = null,
)

@Serializable
data class RomMSibling(
    val id: Long,
    val name: String? = null,
    @SerialName("fs_name_no_tags") val fsNameNoTags: String? = null,
    @SerialName("sort_comparator") val sortComparator: String? = null,
)

@Serializable
data class RomMRomUser(
    val id: Long? = null,
    @SerialName("user_id") val userId: Long? = null,
    @SerialName("rom_id") val romId: Long? = null,
    val rating: Int = 0,
    val difficulty: Int = 0,
    val completion: Int = 0,
    val status: String? = null,
    val backlogged: Boolean = false,
    @SerialName("now_playing") val nowPlaying: Boolean = false,
    val hidden: Boolean = false,
    @SerialName("is_main_sibling") val isMainSibling: Boolean = false,
    @SerialName("last_played") val lastPlayed: String? = null,
    @SerialName("note_raw_markdown") val noteRawMarkdown: String? = null,
)

/** A single per-user note on a ROM (RomM's `rom_notes` table — a ROM can have many). */
@Serializable
data class RomMNote(
    val id: Long,
    @SerialName("rom_id") val romId: Long? = null,
    @SerialName("user_id") val userId: Long? = null,
    val title: String = "",
    val content: String = "",
    @SerialName("is_public") val isPublic: Boolean = false,
    // Nullable on the server (`tags: list[str] | None`, and the column itself is nullable), so this has
    // to accept an explicit null — a non-null List here fails the whole notes decode. Read via [tagList].
    val tags: List<String>? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val username: String? = null,
    @SerialName("user_avatar_path") val userAvatarPath: String? = null,
    @SerialName("user_updated_at") val userUpdatedAt: String? = null,
) {
    val tagList: List<String> get() = tags.orEmpty()
}

@Serializable
data class RomNoteRequest(
    val title: String,
    val content: String = "",
    @SerialName("is_public") val isPublic: Boolean = false,
    val tags: List<String> = emptyList(),
)

@Serializable
data class RomUserPropsUpdate(val data: RomUserProps)

@Serializable
data class RomUserProps(
    val rating: Int? = null,
    val difficulty: Int? = null,
    val completion: Int? = null,
    val status: String? = null,
    val backlogged: Boolean? = null,
    @SerialName("now_playing") val nowPlaying: Boolean? = null,
    val hidden: Boolean? = null,
    @SerialName("last_played") val lastPlayed: String? = null,
)

// ---------------------------------------------------------------------------
// Collections
// ---------------------------------------------------------------------------

@Serializable
data class CollectionRomsPayload(@SerialName("rom_ids") val romIds: List<Long>)

@Serializable
data class RomMCollection(
    val id: Long? = null,
    val name: String = "",
    val description: String? = null,
    @SerialName("rom_ids") val romIds: List<Long> = emptyList(),
    @SerialName("rom_count") val romCount: Int = 0,
    @SerialName("is_favorite") val isFavorite: Boolean = false,
    @SerialName("is_public") val isPublic: Boolean = false,
    @SerialName("is_virtual") val isVirtual: Boolean = false,
    @SerialName("is_smart") val isSmart: Boolean = false,
    val type: String? = null,
    @SerialName("path_cover_small") val pathCoverSmall: String? = null,
    @SerialName("path_cover_large") val pathCoverLarge: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

// ---------------------------------------------------------------------------
// Saves & states
// ---------------------------------------------------------------------------

@Serializable
data class RomMSave(
    val id: Long,
    @SerialName("rom_id") val romId: Long = 0,
    @SerialName("user_id") val userId: Long? = null,
    val emulator: String? = null,
    @SerialName("file_name") val fileName: String = "",
    @SerialName("file_extension") val fileExtension: String? = null,
    @SerialName("file_size_bytes") val fileSizeBytes: Long = 0,
    @SerialName("download_path") val downloadPath: String? = null,
    @SerialName("full_path") val fullPath: String? = null,
    val slot: String? = null,
    @SerialName("content_hash") val contentHash: String? = null,
    @SerialName("origin_device_id") val originDeviceId: String? = null,
    @SerialName("device_syncs") val deviceSyncs: List<RomMDeviceSync> = emptyList(),
    val screenshot: RomMScreenshotAsset? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class RomMState(
    val id: Long,
    @SerialName("rom_id") val romId: Long = 0,
    val emulator: String? = null,
    @SerialName("file_name") val fileName: String = "",
    @SerialName("file_size_bytes") val fileSizeBytes: Long = 0,
    @SerialName("download_path") val downloadPath: String? = null,
    val slot: String? = null,
    @SerialName("content_hash") val contentHash: String? = null,
    val screenshot: RomMScreenshotAsset? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class RomMDeviceSync(
    @SerialName("device_id") val deviceId: String? = null,
    @SerialName("device_name") val deviceName: String? = null,
    @SerialName("last_synced_at") val lastSyncedAt: String? = null,
    @SerialName("is_untracked") val isUntracked: Boolean = false,
    /** True when THIS device already holds the latest copy of the save (drives pre-launch skip). */
    @SerialName("is_current") val isCurrent: Boolean = false,
)

@Serializable
data class RomMScreenshotAsset(
    val id: Long? = null,
    @SerialName("download_path") val downloadPath: String? = null,
)

@Serializable
data class BulkDeleteSavesRequest(val saves: List<Long>)

@Serializable
data class SaveDownloadedRequest(@SerialName("device_id") val deviceId: String)

// ---------------------------------------------------------------------------
// Devices
// ---------------------------------------------------------------------------

@Serializable
data class DeviceRegistration(
    val name: String,
    val platform: String,
    val client: String,
    @SerialName("client_version") val clientVersion: String,
    @SerialName("sync_mode") val syncMode: String? = "api",
    val hostname: String? = null,
    @SerialName("mac_address") val macAddress: String? = null,
    @SerialName("allow_existing") val allowExisting: Boolean = true,
)

/** GET /api/devices and PUT /api/devices/{id} return this shape — note the id field is `id`. */
@Serializable
data class RomMDevice(
    val id: String = "",
    val name: String? = null,
    val platform: String? = null,
    val client: String? = null,
    @SerialName("client_version") val clientVersion: String? = null,
    @SerialName("sync_mode") val syncMode: String? = null,
)

/**
 * POST /api/devices returns a distinct shape whose id field is `device_id` (not `id`) — same on
 * RomM 4.9.x and 5.0.x. Parsing this as [RomMDevice] silently yields an empty id, which is what
 * left the client "unregistered" and skipping sync.
 */
@Serializable
data class DeviceCreateResponse(
    @SerialName("device_id") val deviceId: String = "",
    val name: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

// ---------------------------------------------------------------------------
// Sync negotiate (RomM >= 4.9)
// ---------------------------------------------------------------------------

@Serializable
data class SyncNegotiateRequest(
    @SerialName("device_id") val deviceId: String,
    val saves: List<SyncNegotiateSave>,
)

@Serializable
data class SyncNegotiateSave(
    @SerialName("rom_id") val romId: Long,
    @SerialName("file_name") val fileName: String,
    val slot: String? = null,
    val emulator: String? = null,
    @SerialName("content_hash") val contentHash: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("file_size_bytes") val fileSizeBytes: Long? = null,
)

@Serializable
data class SyncNegotiateResponse(
    // The server sends this as an integer (confirmed on 4.9.2 and 5.0.x), not a string.
    @SerialName("session_id") val sessionId: Long? = null,
    val operations: List<SyncOperation> = emptyList(),
    @SerialName("total_upload") val totalUpload: Int = 0,
    @SerialName("total_download") val totalDownload: Int = 0,
    @SerialName("total_conflict") val totalConflict: Int = 0,
    @SerialName("total_no_op") val totalNoOp: Int = 0,
)

@Serializable
data class SyncOperation(
    val action: String = "",
    @SerialName("rom_id") val romId: Long = 0,
    @SerialName("save_id") val saveId: Long? = null,
    @SerialName("file_name") val fileName: String? = null,
    val emulator: String? = null,
    val slot: String? = null,
    val reason: String? = null,
    @SerialName("server_updated_at") val serverUpdatedAt: String? = null,
    @SerialName("server_content_hash") val serverContentHash: String? = null,
)

@Serializable
data class SyncSessionCompleteRequest(
    @SerialName("operations_completed") val operationsCompleted: Int,
    @SerialName("operations_failed") val operationsFailed: Int,
)

// ---------------------------------------------------------------------------
// Play sessions
// ---------------------------------------------------------------------------

@Serializable
data class PlaySessionsIngestRequest(
    @SerialName("device_id") val deviceId: String? = null,
    val sessions: List<PlaySessionPayload>,
)

@Serializable
data class PlaySessionPayload(
    @SerialName("rom_id") val romId: Long? = null,
    @SerialName("start_time") val startTime: String,
    @SerialName("end_time") val endTime: String,
    @SerialName("duration_ms") val durationMs: Long,
)
