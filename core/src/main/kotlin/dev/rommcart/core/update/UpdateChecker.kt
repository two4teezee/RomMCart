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

    /** A newer release exists. [url] is its GitHub release page. */
    data class Available(val version: String, val url: String) : UpdateStatus

    /** The check couldn't complete (offline, rate-limited, etc.). */
    data class Failed(val message: String) : UpdateStatus
}

/** The slice of GitHub's release JSON we care about. */
@Serializable
private data class GithubRelease(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
)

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
        return if (newer) UpdateStatus.Available(latestVersion, latest.htmlUrl) else UpdateStatus.UpToDate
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
