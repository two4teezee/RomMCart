package dev.rommcart.desktop.app

import java.util.Properties

/**
 * The app's own build identity, baked in at build time by the `generateBuildInfo` Gradle task
 * (see desktop/build.gradle.kts) and read here off the classpath. This is the desktop equivalent
 * of Android's generated `BuildConfig`, which Compose Desktop doesn't provide.
 *
 * [version] is the full human-readable release version (e.g. "0.1-beta.1"), or "dev" for a local
 * build that wasn't given -PappVersion. [repo] is the GitHub "owner/name" slug the update check hits.
 */
object BuildInfo {
    private val props: Properties = Properties().apply {
        BuildInfo::class.java.getResourceAsStream("/build-info.properties")?.use { load(it) }
    }

    val version: String = props.getProperty("version").takeUnless { it.isNullOrBlank() } ?: "dev"

    /**
     * The repo the update check hits. `ROMMCART_UPDATE_REPO` overrides it so the download-and-install
     * flow can be exercised against a scratch fork without cutting releases on the real repo.
     */
    val repo: String = System.getenv("ROMMCART_UPDATE_REPO").takeUnless { it.isNullOrBlank() }
        ?: props.getProperty("repo").takeUnless { it.isNullOrBlank() }
        ?: "two4teezee/RomMCart"

    /** True for an un-versioned local build — the update check treats it as informational only. */
    val isDev: Boolean get() = version == "dev"
}
