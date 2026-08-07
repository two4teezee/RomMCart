package dev.rommcart.core.update

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory

/** The outcome of an update check, surfaced to the UI as a state. */
sealed interface UpdateStatus {
    /** Nothing checked yet this session. */
    data object Idle : UpdateStatus

    /** A check is in flight. */
    data object Checking : UpdateStatus

    /** The running version is the latest release. */
    data object UpToDate : UpdateStatus

    /**
     * A newer release exists. [url] is its GitHub release page — always usable as a browser fallback.
     * [asset] is the installer for this machine, present only when the release can be installed
     * in-app; see [UpdateAsset].
     */
    data class Available(val version: String, val url: String, val asset: UpdateAsset? = null) : UpdateStatus

    /** The check couldn't complete (offline, rate-limited, etc.). */
    data class Failed(val message: String) : UpdateStatus
}

/**
 * An installer this machine can actually apply: the release asset matching [PlatformTarget.current],
 * paired with the release's `SHA256SUMS.txt`. Both must exist for in-app install to be offered —
 * releases published before the updater existed have neither, so they degrade to the browser.
 */
data class UpdateAsset(
    val name: String,
    val url: String,
    val size: Long,
    /** Download URL of the release's `SHA256SUMS.txt`, fetched at install time to verify [name]. */
    val sumsUrl: String,
)

/** The slice of GitHub's release JSON we care about. */
@Serializable
private data class GithubRelease(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GithubAsset> = emptyList(),
)

@Serializable
internal data class GithubAsset(
    val name: String = "",
    @SerialName("browser_download_url") val url: String = "",
    val size: Long = 0,
)

/** Filename of the checksum manifest release.yml publishes alongside the installers. */
private const val SUMS_FILE = "SHA256SUMS.txt"

/**
 * Extracts the hash for [fileName] from a `sha256sum` manifest (`<64 hex>  <name>` per line, where a
 * `*` prefix on the name marks binary mode). Returns null if absent or malformed — callers must treat
 * that as "can't verify", never as "verification passed".
 */
internal fun parseSha256Sums(text: String, fileName: String): String? {
    for (line in text.lineSequence()) {
        val parts = line.trim().split(Regex("\\s+"), limit = 2)
        if (parts.size != 2) continue
        val hash = parts[0].lowercase()
        val name = parts[1].trim().removePrefix("*")
        if (name != fileName) continue
        return hash.takeIf { it.length == 64 && it.all { c -> c in "0123456789abcdef" } }
    }
    return null
}

/**
 * Checks GitHub Releases for a newer build of RomMCart.
 *
 * Note on the endpoint: our releases are published as *pre-releases*, and GitHub's `/releases/latest`
 * deliberately skips pre-releases — it would return nothing useful for us. So we list recent releases
 * and take the newest non-draft one instead. GitHub also requires a User-Agent header, or it answers 403.
 *
 * Unauthenticated calls are rate-limited to 60/hour per IP, which a manual "Check for Updates" button
 * never approaches, so no token is involved.
 */
class UpdateChecker(private val repo: String = "two4teezee/RomMCart") {
    private val log = LoggerFactory.getLogger("dev.rommcart.core.update.UpdateChecker")

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private fun newClient() = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 20_000
            socketTimeoutMillis = 20_000
        }
        expectSuccess = false
    }

    /**
     * Compares [currentVersion] against the newest published release. A "dev" build (no baked-in
     * version) can't be meaningfully compared, so any available release is reported as [UpdateStatus.Available]
     * purely for information.
     */
    suspend fun check(currentVersion: String): UpdateStatus {
        val latest = try {
            fetchLatest()
        } catch (e: Exception) {
            log.warn("Update check failed", e)
            return UpdateStatus.Failed(e.message ?: "Couldn't reach GitHub")
        } ?: return UpdateStatus.UpToDate // no releases published yet

        val latestVersion = latest.tagName.removePrefix("v")
        val newer = currentVersion == "dev" || SemVer.isNewer(latestVersion, currentVersion)
        if (!newer) return UpdateStatus.UpToDate
        return UpdateStatus.Available(latestVersion, latest.htmlUrl, matchAsset(latest.assets, PlatformTarget.current))
    }

    /**
     * Fetches the release's checksum manifest and returns the expected SHA-256 for [asset], or null
     * if the manifest can't be read or doesn't list it.
     */
    suspend fun fetchExpectedSha256(asset: UpdateAsset): String? = try {
        newClient().use { client ->
            val response = client.get(asset.sumsUrl) {
                header(HttpHeaders.UserAgent, "RomMCart-UpdateChecker")
            }
            if (response.status.isSuccess()) parseSha256Sums(response.body<String>(), asset.name) else null
        }
    } catch (e: Exception) {
        log.warn("Couldn't fetch ${asset.sumsUrl}", e)
        null
    }

    /** The newest non-draft release (pre-releases included), or null if there are none. */
    private suspend fun fetchLatest(): GithubRelease? = newClient().use { client ->
        val response = client.get("https://api.github.com/repos/$repo/releases") {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "RomMCart-UpdateChecker")
            header("X-GitHub-Api-Version", "2022-11-28")
        }
        if (!response.status.isSuccess()) {
            error("GitHub returned HTTP ${response.status.value}")
        }
        // The list is newest-first; take the first real (non-draft) release.
        response.body<List<GithubRelease>>().firstOrNull { !it.draft && it.tagName.isNotBlank() }
    }
}

/**
 * Picks the installer matching [suffix] out of a release's assets. Returns null unless both the
 * installer and the checksum manifest are present — we never offer to install something we can't
 * verify. [suffix] is nullable so an unsupported platform falls through the same path.
 */
internal fun matchAsset(assets: List<GithubAsset>, suffix: String?): UpdateAsset? {
    if (suffix == null) return null
    val installer = assets.firstOrNull { it.name.endsWith(suffix) } ?: return null
    val sums = assets.firstOrNull { it.name == SUMS_FILE } ?: return null
    return UpdateAsset(installer.name, installer.url, installer.size, sums.url)
}
