package dev.rommcart.core.prefs

import dev.rommcart.core.util.AppPaths
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
enum class BoxArtStyle { COVER, BOX_3D }

/** Relative size of game box art in the library grid and home rails. */
enum class BoxArtSize(val label: String) { SMALL("Small"), NORMAL("Normal"), LARGE("Large") }

/**
 * Which artwork the Home screen's Continue Playing rail paints on each card. The two in-game images
 * come from RomM (ScreenScraper/gamelist title screen, or the game's first screenshot) and are cached
 * locally per game the same way covers are; a game with neither still falls back to its cover.
 */
@Serializable
enum class ContinuePlayingArt(val label: String) {
    BOX_ART("Box Art"),
    TITLE_SCREEN("Title Screen"),
    SCREENSHOT("Screenshot"),
    ;

    /** True for the in-game images, which render in a wide tile rather than a 2:3 cover. */
    val isWide: Boolean get() = this != BOX_ART
}

/** When to show the gamepad hint bar. SMART = only while a controller is connected. */
@Serializable
enum class GamepadHintBarMode { SMART, ALWAYS, NEVER }

/** Highlight border thickness (in dp) for the focused/hovered accent border. NONE draws no border. */
@Serializable
enum class BorderThickness(val widthDp: Float) { NONE(0f), THIN(1.5f), MEDIUM(2f), LARGE(3f), XL(4.5f) }

/** A selectable tab of the detailed game view; [label] matches the tab bar's own wording. */
@Serializable
enum class GameDetailTab(val label: String) {
    OVERVIEW("Overview"),
    FILES("Files"),
    MEDIA("Media"),
    NOTES("Notes"),
    ACHIEVEMENTS("Achievements"),
    SAVE_DATA("Save Data"),
}

/** All persisted user preferences, serialized as JSON to settings.json. */
@Serializable
data class AppSettings(
    // Server / auth
    val serverUrl: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val username: String? = null,
    /** The server-assigned device id (from POST /api/devices), used for save-sync negotiation. */
    val deviceId: String? = null,
    /** A stable client-generated identifier for the RFC 8628 device-auth flow (5.0+). Distinct from [deviceId]. */
    val clientDeviceIdentifier: String? = null,
    val deviceClientVersion: String? = null,
    // Storage
    val romsDir: String? = null,
    val biosDir: String? = null,
    val imageCacheDir: String? = null,
    val maxConcurrentDownloads: Int = 2,
    // Display
    val theme: ThemeMode = ThemeMode.DARK,
    /** User-chosen accent/highlight color as a "#RRGGBB" hex string; null = theme default (purple). */
    val highlightColor: String? = null,
    /** Hue-rotate the RomMCart nav-rail badge toward the accent colour (off = show its native artwork). */
    val colorizeAppIcon: Boolean = false,
    val boxArtStyle: BoxArtStyle = BoxArtStyle.COVER,
    val backgroundBlur: Float = 1f,
    val backgroundOpacity: Float = 0.5f,
    val gridColumns: Int = 6,
    // Gamepad hint bar visibility.
    val gamepadHintBar: GamepadHintBarMode = GamepadHintBarMode.SMART,
    // Solid accent border highlight (independent of the glow). Shown on mouse hover and/or gamepad/
    // keyboard focus per the toggles below.
    val borderHighlightEnabled: Boolean = true,
    val borderHighlightOnHover: Boolean = true,
    val borderHighlightOnGamepad: Boolean = true,
    val borderHighlightThickness: BorderThickness = BorderThickness.MEDIUM,
    /** Border highlight color as "#RRGGBB"; null = follow the accent/highlight color. */
    val borderHighlightColor: String? = null,
    // Focus glow (soft bloom emanating from the border).
    val focusGlowEnabled: Boolean = false,
    val focusGlowOnHover: Boolean = true,
    val focusGlowOnGamepad: Boolean = true,
    /** Glow strength multiplier; UI offers presets (Subtle 0.6 / Normal 1.0 / Bold 1.4). */
    val focusGlowIntensity: Float = 1f,
    /** Glow color as "#RRGGBB"; null = follow the accent/highlight color. */
    val focusGlowColor: String? = null,
    // Box art inner shadow (soft shadow cast inward from the cover's edges). Applies to box art only,
    // mirroring the focus-glow options.
    val boxArtInnerShadowEnabled: Boolean = false,
    val boxArtInnerShadowOnHover: Boolean = true,
    val boxArtInnerShadowOnGamepad: Boolean = true,
    /** Shadow intensity multiplier; UI offers presets (Subtle 0.6 / Normal 1.0 / Bold 1.4). */
    val boxArtInnerShadowIntensity: Float = 1f,
    /** Shadow color as "#RRGGBB"; null = follow the accent/highlight color. */
    val boxArtInnerShadowColor: String? = null,
    // Interface
    /** Which tab the detailed game view lands on when a game is opened. */
    val defaultGameDetailTab: GameDetailTab = GameDetailTab.OVERVIEW,
    /** When on, opening another game (via Next/Previous, etc.) keeps whatever detail tab you were on. */
    val stickyGameDetailTab: Boolean = false,
    /** Show the back/forward history arrows in the nav rail. */
    val navRailArrowsEnabled: Boolean = true,
    /** Relative size of game box art in the library grid and home rails. */
    val boxArtSize: BoxArtSize = BoxArtSize.NORMAL,
    /** Which artwork the Home screen's Continue Playing rail shows on each card. */
    val continuePlayingArt: ContinuePlayingArt = ContinuePlayingArt.BOX_ART,
    /**
     * When true, box art is normalised to a common height and shown whole (never cropped to a fixed
     * aspect), so covers keep their natural width. Affects the grid and the detailed game view.
     */
    val doNotCropBoxArt: Boolean = false,
    // Behavior
    val firstRunComplete: Boolean = false,
    val saveSyncEnabled: Boolean = true,
    // Before launching a game, pull the latest save + state from the server.
    val autoSyncOnGameStart: Boolean = true,
    // Periodically reconcile saves for all downloaded games in the background. Off by default —
    // per-game sync on launch/exit covers the common case without a recurring all-games job.
    val backgroundSaveSyncEnabled: Boolean = false,
    val saveWatcherEnabled: Boolean = true,
    val ambientAudioEnabled: Boolean = false,
    val ambientAudioPath: String? = null,
    // Sync filters (region/language priority as comma lists; blank = all)
    val syncRegionFilter: String = "",
    val syncLanguageFilter: String = "",
    val deleteOrphansOnSync: Boolean = true,
    // When ON, finishing a game download also downloads all its media (cover, screenshots, logo, manual).
    val autoDownloadMediaOnDownload: Boolean = false,
    // When ON, a library sync downloads all media for every synced game (large storage footprint).
    val autoDownloadMediaOnSync: Boolean = false,
    // Which passes the nav rail's Sync button runs. Independent toggles rather than a mode, so one press
    // can cover any combination; they run in sequence. "Selected platforms"/"selected collections" mean
    // the choices already made in Platform Sync Options / Collection Sync Options. With all three off the
    // button has nothing to do and says so.
    val syncButtonDownloadedGames: Boolean = true,
    val syncButtonSelectedPlatforms: Boolean = false,
    val syncButtonSelectedCollections: Boolean = false,
    // Selective collection sync: RomM collection ids the user chose to follow.
    val followedCollectionRommIds: List<Long> = emptyList(),
    // When ON, followed collections show (and can download) every member game regardless of
    // whether its platform is being synced. Off by default keeps collections scoped to synced
    // platforms; turning it on pulls the extra games into the local DB.
    val showAllCollectionGames: Boolean = false,
    // True once the user has completed the initial platform-selection step.
    val syncSelectionMade: Boolean = false,
    // Home-screen widgets the user has enabled (by widget id). Default: the daily recommender.
    val enabledWidgetIds: List<String> = listOf("random-recommender"),
    // Detailed-game-view widgets the user has enabled (by widget id). Default: the game links widget.
    val enabledGameWidgetIds: List<String> = listOf("game-links"),
    // User-chosen display order of widgets (by id), independent of which are enabled. Ids not listed
    // fall back to their registration order; an empty list means "registration order for all".
    val widgetOrder: List<String> = emptyList(),
    val gameWidgetOrder: List<String> = emptyList(),
    // Sticky per-widget view toggles (e.g. the gaming-history "in library" switch, the server-storage
    // "all platforms" filter), keyed "<widget id>.<toggle>". One map rather than a field per widget so a
    // new toggle needs no settings change; an absent key means the widget's own default.
    val widgetToggles: Map<String, Boolean> = emptyMap(),
    // User-chosen top-to-bottom order of Home-screen sections (by section key, e.g. "continue",
    // "recent", "platforms", "coll-<id>"). Keys not listed fall back to their default order.
    val homeSectionOrder: List<String> = emptyList(),
    // Background (blurred cover-art backdrop) appearance. Tint is 1..10 — how strongly the theme base
    // (dark/light) washes over the art: 1 = none, 10 = nearly opaque, 7 matches the historical wash.
    // Blur is 0..10 where 7 matches the historical fixed 42dp blur and 0 disables it.
    val backdropTint: Int = 7,
    val backdropBlur: Int = 7,
    // True once cached art has been relocated into the per-platform/per-game folder layout.
    val cacheLayoutMigrated: Boolean = false,
    // True once already-cached covers/backgrounds have been re-encoded to WebP to shrink them.
    val artReencoded: Boolean = false,
) {
    val effectiveRomsDir: String get() = romsDir ?: AppPaths.defaultRomsDir.absolutePath
    val effectiveBiosDir: String get() = biosDir ?: AppPaths.defaultBiosDir.absolutePath
    val effectiveImageCacheDir: String get() = imageCacheDir ?: AppPaths.imageCacheDir.absolutePath
}

/**
 * Reactive, file-backed settings store. Replaces Android DataStore with a simple
 * JSON file + StateFlow so the UI observes changes.
 */
class SettingsStore(private val file: File = AppPaths.settingsFile) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    val current: AppSettings get() = _settings.value

    private fun load(): AppSettings =
        try {
            if (file.exists()) json.decodeFromString(AppSettings.serializer(), file.readText()) else AppSettings()
        } catch (e: Exception) {
            AppSettings()
        }

    @Synchronized
    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        persist(next)
    }

    private fun persist(s: AppSettings) {
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(AppSettings.serializer(), s))
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        } catch (_: Exception) {
        }
    }
}
