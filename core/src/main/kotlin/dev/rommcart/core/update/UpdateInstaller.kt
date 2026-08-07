package dev.rommcart.core.update

import dev.rommcart.core.util.AppPaths
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.slf4j.LoggerFactory
import java.io.File
import java.security.MessageDigest

/** Progress of the download-verify-install flow, surfaced to the About tab. */
sealed interface UpdateInstallState {
    data object Idle : UpdateInstallState

    data class Downloading(val done: Long, val total: Long) : UpdateInstallState {
        /** 0f..1f, or -1f while the total isn't known yet. */
        val fraction: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else -1f
    }

    data object Verifying : UpdateInstallState

    /** The installer is downloaded and its hash checked. Waiting on the user to restart. */
    data class Ready(val file: File, val version: String) : UpdateInstallState

    data class Failed(val message: String) : UpdateInstallState
}

/**
 * Downloads a release installer, verifies it against the release's `SHA256SUMS.txt`, and hands it to
 * the OS to install.
 *
 * On the integrity guarantee: the checksum comes from the same GitHub release as the installer, over
 * TLS. That protects against corrupted downloads and CDN/mirror tampering — not against a compromised
 * release pipeline, since whoever can replace the installer can replace the manifest. Real protection
 * needs code signing (Apple Developer ID + notarization, Windows Authenticode), which this project
 * doesn't have yet; it can be layered on later without changing anything here.
 */
class UpdateInstaller(private val checker: UpdateChecker) {
    private val log = LoggerFactory.getLogger("dev.rommcart.core.update.UpdateInstaller")

    private val _state = MutableStateFlow<UpdateInstallState>(UpdateInstallState.Idle)
    val state: StateFlow<UpdateInstallState> = _state.asStateFlow()

    /** Staging area for the downloaded installer and the hand-off script. */
    private val updatesDir: File get() = File(AppPaths.cacheDir, "updates").apply { mkdirs() }

    fun reset() {
        _state.value = UpdateInstallState.Idle
    }

    /**
     * Fetches [asset] into the cache and verifies its SHA-256, ending in [UpdateInstallState.Ready]
     * or [UpdateInstallState.Failed].
     *
     * Unlike [dev.rommcart.core.download.DownloadManager] this deliberately does *not* resume a
     * partial file: the hash is computed as bytes stream past, and resuming would mean re-reading the
     * partial file to rebuild the digest. Installers are small enough that restarting is cheaper than
     * that complexity.
     */
    suspend fun download(asset: UpdateAsset, version: String) {
        val dir = updatesDir
        // Clear out any earlier attempt so a stale installer can never be handed to the OS.
        dir.listFiles()?.forEach { it.delete() }

        if (asset.size > 0 && dir.usableSpace < asset.size * 2) {
            _state.value = UpdateInstallState.Failed("Not enough free space to download the update")
            return
        }

        val target = File(dir, asset.name)
        val temp = File(dir, asset.name + ".part")
        _state.value = UpdateInstallState.Downloading(0, asset.size)

        try {
            val digest = MessageDigest.getInstance("SHA-256")
            newClient().use { client ->
                client.prepareGet(asset.url) {
                    // Plain binary fetch — not the GitHub API, so no vnd.github Accept header here.
                    // browser_download_url redirects to objects.githubusercontent.com; OkHttp follows it.
                    header(HttpHeaders.UserAgent, "RomMCart-UpdateInstaller")
                }.execute { response ->
                    if (!response.status.isSuccess()) {
                        error("Download failed with HTTP ${response.status.value}")
                    }
                    val total = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                        ?.takeIf { it > 0 } ?: asset.size
                    val channel: ByteReadChannel = response.bodyAsChannel()
                    temp.outputStream().buffered().use { out ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
                        var done = 0L
                        // Throttle the progress emit: without this a fast download would push a state
                        // change per chunk, and the bar would thrash rather than animate.
                        var lastEmit = 0L
                        while (true) {
                            val read = channel.readAvailable(buffer)
                            if (read == -1) break
                            if (read > 0) {
                                out.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                done += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 200) {
                                    lastEmit = now
                                    _state.value = UpdateInstallState.Downloading(done, total)
                                }
                            }
                        }
                    }
                }
            }

            _state.value = UpdateInstallState.Verifying
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            val expected = checker.fetchExpectedSha256(asset)
            when {
                expected == null -> {
                    temp.delete()
                    _state.value = UpdateInstallState.Failed("Couldn't verify the download — no checksum published")
                    return
                }
                !expected.equals(actual, ignoreCase = true) -> {
                    log.warn("Checksum mismatch for ${asset.name}: expected $expected, got $actual")
                    temp.delete()
                    _state.value = UpdateInstallState.Failed("Downloaded file failed verification")
                    return
                }
            }

            temp.renameTo(target)
            _state.value = UpdateInstallState.Ready(target, version)
        } catch (e: CancellationException) {
            // Cancellation is the user pressing Cancel, not a failure — clean up and let it propagate
            // rather than swallowing the coroutine's own cancellation.
            temp.delete()
            _state.value = UpdateInstallState.Idle
            throw e
        } catch (e: Exception) {
            log.warn("Update download failed", e)
            temp.delete()
            _state.value = UpdateInstallState.Failed(e.message?.take(200) ?: "Download failed")
        }
    }

    /**
     * Writes the platform hand-off script and spawns it detached. On success the caller must shut down
     * and exit — the script waits for this process to go away before touching the installation.
     *
     * Returns a failure *without* spawning anything if a precondition isn't met, so the UI can fall
     * back to the browser rather than exiting into a broken install.
     */
    fun stageInstall(file: File): Result<Unit> = runCatching {
        val appPath = PlatformTarget.installedAppPath
            ?: error("This build isn't installed — download the update instead")
        when {
            AppPaths.isWindows -> spawnWindowsInstall(file, appPath)
            AppPaths.isMac -> spawnMacInstall(file)
            else -> error("In-app install isn't supported on this platform")
        }
    }

    /**
     * `msiexec` performs a major upgrade in place (matched by the package's upgradeUuid), then the
     * script relaunches us. `/passive` shows a progress bar; the per-machine install still raises a
     * UAC prompt, which is expected.
     */
    private fun spawnWindowsInstall(msi: File, appExe: File) {
        val script = File(updatesDir, "apply-update.cmd")
        script.writeText(
            """
            @echo off
            msiexec /i "${msi.absolutePath}" /passive /norestart
            start "" "${appExe.absolutePath}"
            del "%~f0"
            """.trimIndent().replace("\n", "\r\n"),
        )
        spawn(listOf("cmd", "/c", "start", "", "/min", script.absolutePath))
    }

    /**
     * Mounts the DMG and swaps the bundle once we've exited. Copy-then-swap rather than delete-then-
     * copy: if the copy fails the user still has a working app.
     *
     * This works despite the app being unsigned because *we* fetched the DMG rather than a browser, so
     * macOS never attaches `com.apple.quarantine` and Gatekeeper doesn't gate it. (jpackage ad-hoc
     * signs the bundle, which is what lets it execute on Apple Silicon at all.) The `xattr -dr` below
     * is belt-and-braces.
     */
    private fun spawnMacInstall(dmg: File) {
        val bundle = PlatformTarget.macAppBundle ?: error("Couldn't locate the installed app bundle")
        val parent = bundle.parentFile
        if (parent == null || !parent.canWrite()) {
            error("No permission to update ${bundle.absolutePath} — download the update instead")
        }

        val script = File(updatesDir, "apply-update.sh")
        script.writeText(
            """
            #!/bin/sh
            PID=${ProcessHandle.current().pid()}
            DMG=${shQuote(dmg.absolutePath)}
            TARGET=${shQuote(bundle.absolutePath)}
            while kill -0 "${'$'}PID" 2>/dev/null; do sleep 0.3; done
            MNT=${'$'}(mktemp -d /tmp/rommcart-update.XXXXXX) || exit 1
            hdiutil attach "${'$'}DMG" -nobrowse -readonly -mountpoint "${'$'}MNT" || exit 1
            SRC=${'$'}(find "${'$'}MNT" -maxdepth 1 -name '*.app' | head -n1)
            if [ -z "${'$'}SRC" ]; then hdiutil detach "${'$'}MNT" -quiet; exit 1; fi
            rm -rf "${'$'}TARGET.new"
            cp -R "${'$'}SRC" "${'$'}TARGET.new" || { hdiutil detach "${'$'}MNT" -quiet; rm -rf "${'$'}TARGET.new"; exit 1; }
            hdiutil detach "${'$'}MNT" -quiet
            rm -rf "${'$'}TARGET.old"
            mv "${'$'}TARGET" "${'$'}TARGET.old" && mv "${'$'}TARGET.new" "${'$'}TARGET" && rm -rf "${'$'}TARGET.old"
            xattr -dr com.apple.quarantine "${'$'}TARGET" 2>/dev/null
            open "${'$'}TARGET"
            rm -f "${'$'}DMG" "${'$'}0"
            """.trimIndent(),
        )
        script.setExecutable(true)
        spawn(listOf("/bin/sh", script.absolutePath))
    }

    /**
     * Wraps a path in shell single quotes, escaping any it contains. A home directory with an
     * apostrophe in it would otherwise produce a script that mangles the paths it's about to `rm -rf`.
     */
    private fun shQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    /** Starts a detached helper. Never waited on — this process is about to exit. */
    private fun spawn(command: List<String>) {
        ProcessBuilder(command)
            .directory(updatesDir)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    }

    private fun newClient() = HttpClient(OkHttp) {
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            // No overall request timeout: this streams a large file and the socket timeout below is
            // what should catch a stall.
            requestTimeoutMillis = Long.MAX_VALUE
            socketTimeoutMillis = 60_000
        }
        expectSuccess = false
        followRedirects = true
    }
}
