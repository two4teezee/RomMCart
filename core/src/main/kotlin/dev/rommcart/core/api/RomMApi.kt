package dev.rommcart.core.api

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.plugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.slf4j.LoggerFactory
import java.io.File
import java.util.Base64

class RomMApiException(val status: Int, message: String) : Exception("HTTP $status: $message")

/**
 * RomM HTTP API client. One instance per baseUrl. Reads the current access token from
 * [tokenStore] on every request, and transparently refreshes it (proactively when it's about
 * to expire, reactively on an auth-shaped failure) so a mid-session expiry never surfaces as a
 * silent empty result. The user's server returns 500 (not 401) for expired tokens, so the
 * reactive path treats 401/403/500 alike rather than relying on Ktor's Auth plugin.
 */
class RomMApi(
    baseUrl: String,
    private val tokenStore: TokenStore,
) {
    private val log = LoggerFactory.getLogger("dev.rommcart.core.api.RomMApi")

    /** Normalized base URL, always ending in '/'. */
    val baseUrl: String = baseUrl.trim().removeSuffix("/") + "/"

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
        encodeDefaults = false
    }

    private val refreshMutex = Mutex()

    val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 600_000
            socketTimeoutMillis = 300_000
        }
        expectSuccess = false
    }

    init {
        client.plugin(HttpSend).intercept { request ->
            val authHeader = request.headers[HttpHeaders.Authorization]
            // Only authenticated requests participate in refresh; heartbeat/login/refresh/pairing
            // carry no Authorization header, so they short-circuit here and can't recurse.
            if (authHeader?.startsWith("Bearer ") != true) return@intercept execute(request)
            var usedToken = authHeader.removePrefix("Bearer ")

            // Proactive: if this JWT expires within 60s, refresh before spending the request.
            val exp = jwtExpEpochSeconds(usedToken)
            if (exp != null && exp - nowSeconds() < 60) {
                refresh(usedToken)?.let { fresh ->
                    setAuthHeader(request, fresh)
                    usedToken = fresh
                }
            }

            var call = execute(request)
            val status = call.response.status.value
            // Reactive: an auth-shaped failure (this server 500s on expiry) triggers one refresh+retry.
            if (status == 401 || status == 403 || status == 500) {
                refresh(usedToken)?.let { fresh ->
                    if (fresh != usedToken) {
                        setAuthHeader(request, fresh)
                        call = execute(request)
                    }
                }
            }
            call
        }
    }

    private fun url(path: String) = baseUrl + path.removePrefix("/")

    private suspend inline fun <reified T> HttpResponse.parse(): T {
        if (!status.isSuccess()) throw RomMApiException(status.value, bodyAsText().take(500))
        return body()
    }

    private fun HttpRequestBuilder.auth() {
        tokenStore.accessToken?.let { header(HttpHeaders.Authorization, "Bearer $it") }
    }

    private fun setAuthHeader(request: HttpRequestBuilder, token: String) {
        request.headers.remove(HttpHeaders.Authorization)
        request.headers.append(HttpHeaders.Authorization, "Bearer $token")
    }

    private fun nowSeconds() = System.currentTimeMillis() / 1000

    /**
     * Single-flight token refresh. Returns the current valid access token (possibly refreshed by
     * a concurrent caller). [usedToken] is the token the failing request carried; if the store
     * already holds a different one, another coroutine refreshed and we reuse it without burning
     * the (rotated, single-use) refresh token again.
     */
    private suspend fun refresh(usedToken: String): String? = refreshMutex.withLock {
        val current = tokenStore.accessToken
        if (current != null && current != usedToken) return current
        val storedRefresh = tokenStore.refreshToken
        if (storedRefresh == null) {
            log.warn("Session expired: no refresh token stored (re-authentication required)")
            tokenStore.onSessionExpired()
            return null
        }
        return try {
            log.info("Refreshing access token")
            val token = refreshToken(storedRefresh)
            tokenStore.persist(token.accessToken, token.refreshToken)
            log.info("Access token refreshed")
            token.accessToken
        } catch (e: RomMApiException) {
            log.warn("Token refresh rejected (HTTP {}); session expired", e.status)
            if (e.status in 400..499) tokenStore.onSessionExpired()
            null
        } catch (e: Exception) {
            // Transient (network) failure: don't nuke the session, just let the original error stand.
            log.warn("Token refresh failed transiently: {}", e.message)
            null
        }
    }

    /** Decodes a JWT's `exp` (epoch seconds), or null if the token isn't a JWT (e.g. pairing token). */
    private fun jwtExpEpochSeconds(token: String): Long? {
        val parts = token.split(".")
        if (parts.size != 3) return null
        return try {
            val padded = parts[1].padEnd((parts[1].length + 3) / 4 * 4, '=')
            val payload = String(Base64.getUrlDecoder().decode(padded))
            json.parseToJsonElement(payload).jsonObject["exp"]?.jsonPrimitive?.longOrNull
        } catch (e: Exception) {
            null
        }
    }

    fun close() = client.close()

    // -- Heartbeat -----------------------------------------------------------

    suspend fun heartbeat(): HeartbeatResponse =
        client.get(url("api/heartbeat")).parse()

    // -- Auth ----------------------------------------------------------------

    suspend fun login(username: String, password: String, scope: String): TokenResponse =
        client.post(url("api/token")) {
            setBody(
                FormDataContent(
                    Parameters.build {
                        append("grant_type", "password")
                        append("username", username)
                        append("password", password)
                        append("scope", scope)
                    },
                ),
            )
        }.parse()

    suspend fun refreshToken(refreshToken: String): TokenResponse =
        client.post(url("api/token")) {
            setBody(
                FormDataContent(
                    Parameters.build {
                        append("grant_type", "refresh_token")
                        append("refresh_token", refreshToken)
                    },
                ),
            )
        }.parse()

    suspend fun exchangePairingCode(code: String): PairingCodeResponse =
        client.post(url("api/client-tokens/exchange")) {
            contentType(ContentType.Application.Json)
            setBody(PairingCodeRequest(code))
        }.parse()

    suspend fun deviceAuthInit(request: DeviceAuthInitRequest): DeviceAuthInitResponse =
        client.post(url("api/auth/device/init")) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }.parse()

    /** Returns the raw response; RFC 8628 uses error bodies for pending states. */
    suspend fun deviceAuthToken(deviceCode: String): DeviceAuthTokenResponse {
        val response = client.post(url("api/auth/device/token")) {
            contentType(ContentType.Application.Json)
            setBody(DeviceAuthTokenRequest(deviceCode))
        }
        return try {
            response.body()
        } catch (e: Exception) {
            DeviceAuthTokenResponse(detail = "parse_error: ${e.message}")
        }
    }

    // -- Users ---------------------------------------------------------------

    suspend fun currentUser(): RomMUser =
        client.get(url("api/users/me")) { auth() }.parse()

    suspend fun refreshRaProgression(userId: Long, incremental: Boolean = true) {
        val response = client.post(url("api/users/$userId/ra/refresh")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(RaRefreshRequest(incremental))
        }
        if (!response.status.isSuccess()) throw RomMApiException(response.status.value, response.bodyAsText().take(300))
    }

    // -- Platforms -----------------------------------------------------------

    suspend fun getPlatforms(): List<RomMPlatform> =
        client.get(url("api/platforms")) { auth() }.parse()

    suspend fun getPlatform(id: Long): RomMPlatform =
        client.get(url("api/platforms/$id")) { auth() }.parse()

    // -- Stats ---------------------------------------------------------------

    /** Server-wide library totals across all platforms (counts + total ROM bytes). */
    suspend fun getStats(): RomMStats =
        client.get(url("api/stats")) { auth() }.parse()

    // -- ROMs ----------------------------------------------------------------

    suspend fun getRoms(
        platformId: Long? = null,
        collectionId: Long? = null,
        searchTerm: String? = null,
        orderBy: String = "name",
        orderDir: String = "asc",
        limit: Int = 100,
        offset: Int = 0,
        withFiles: Boolean = true,
    ): RomsPage =
        client.get(url("api/roms")) {
            auth()
            // Backend expects the repeatable `platform_ids` list param (internal ids),
            // not `platform_id`; sending the wrong name returns the whole library.
            platformId?.let { parameter("platform_ids", it) }
            collectionId?.let { parameter("collection_id", it) }
            searchTerm?.let { parameter("search_term", it) }
            parameter("order_by", orderBy)
            parameter("order_dir", orderDir)
            parameter("limit", limit)
            parameter("offset", offset)
            parameter("with_files", withFiles)
        }.parse()

    suspend fun getRom(id: Long): RomMRom =
        client.get(url("api/roms/$id")) { auth() }.parse()

    /**
     * Sets (or clears, with null) the play status. Uses an explicit JSON body so `null` is actually
     * sent — the [RomUserProps] path omits nulls (explicitNulls=false), which can't clear a status.
     */
    suspend fun updateRomStatus(romId: Long, status: String?) {
        val body = buildJsonObject { put("status", status?.let { JsonPrimitive(it) } ?: JsonNull) }
        val response = client.put(url("api/roms/$romId/props")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        if (!response.status.isSuccess()) throw RomMApiException(response.status.value, response.bodyAsText().take(300))
    }

    suspend fun updateRomProps(romId: Long, props: RomUserProps) {
        // The endpoint takes RomUserData as an unembedded Body, so the props object is the request
        // body directly — wrapping it in {"data": {...}} made the server see no fields and no-op.
        val response = client.put(url("api/roms/$romId/props")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(props)
        }
        if (!response.status.isSuccess()) throw RomMApiException(response.status.value, response.bodyAsText().take(300))
    }

    // -- Notes -----------------------------------------------------------------

    /**
     * All notes visible for this ROM (the caller's own, plus other users' public ones).
     *
     * Unused: as of RomM 4.x this endpoint 500s for any ROM that actually has notes. It validates
     * `RomNote` rows straight into `UserNoteSchema`, which requires a flat `username` that the ORM model
     * doesn't expose (it only has a `user` relationship) — so it raises for every row and only succeeds
     * when the list is empty. Read notes from [getRom]'s `all_user_notes` instead, which builds the same
     * schema with the author fields populated. Kept so it's ready if the endpoint is fixed upstream.
     */
    suspend fun getRomNotes(romId: Long): List<RomMNote> =
        client.get(url("api/roms/$romId/notes")) { auth() }.parse()

    suspend fun createRomNote(romId: Long, note: RomNoteRequest): RomMNote =
        client.post(url("api/roms/$romId/notes")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(note)
        }.parse()

    suspend fun updateRomNote(romId: Long, noteId: Long, note: RomNoteRequest): RomMNote =
        client.put(url("api/roms/$romId/notes/$noteId")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(note)
        }.parse()

    suspend fun deleteRomNote(romId: Long, noteId: Long) {
        val response = client.delete(url("api/roms/$romId/notes/$noteId")) { auth() }
        if (!response.status.isSuccess()) throw RomMApiException(response.status.value, response.bodyAsText().take(300))
    }

    /**
     * Streams a ROM's primary content to [target] with Range-based resume.
     * [onProgress] receives (bytesDownloaded, totalBytes or -1).
     */
    suspend fun downloadRomContent(
        romId: Long,
        fileName: String,
        target: File,
        resumeFrom: Long = 0,
        onProgress: suspend (Long, Long) -> Unit,
    ) = streamDownload(url("api/roms/$romId/content/${encodePath(fileName)}"), target, resumeFrom, onProgress)

    /** Downloads an individual RomFile (disc/DLC/update) by its file id. */
    suspend fun downloadRomFileContent(
        romFileId: Long,
        fileName: String,
        target: File,
        resumeFrom: Long = 0,
        onProgress: suspend (Long, Long) -> Unit,
    ) = streamDownload(url("api/roms/$romFileId/files/content/${encodePath(fileName)}"), target, resumeFrom, onProgress)

    // -- Collections ---------------------------------------------------------

    suspend fun getCollections(): List<RomMCollection> =
        client.get(url("api/collections")) { auth() }.parse()

    suspend fun getVirtualCollections(type: String = "collection"): List<RomMCollection> =
        client.get(url("api/collections/virtual")) {
            auth()
            parameter("type", type)
        }.parse()

    suspend fun getSmartCollections(): List<RomMCollection> =
        client.get(url("api/collections/smart")) { auth() }.parse()

    suspend fun createCollection(name: String, description: String?, isFavorite: Boolean): RomMCollection =
        client.post(url("api/collections")) {
            auth()
            parameter("is_favorite", isFavorite)
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("name", name)
                        description?.let { append("description", it) }
                    },
                ),
            )
        }.parse()

    suspend fun updateCollectionRoms(collectionId: Long, romIds: List<Long>): RomMCollection =
        client.put(url("api/collections/$collectionId")) {
            auth()
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("rom_ids", romIds.joinToString(prefix = "[", postfix = "]", separator = ","))
                    },
                ),
            )
        }.parse()

    suspend fun deleteCollection(collectionId: Long) {
        client.delete(url("api/collections/$collectionId")) { auth() }
    }

    /** Atomically adds ROMs to a collection (e.g. Favorites) without replacing its full list. */
    suspend fun addRomsToCollection(collectionId: Long, romIds: List<Long>): RomMCollection =
        client.post(url("api/collections/$collectionId/roms")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(CollectionRomsPayload(romIds))
        }.parse()

    /** Atomically removes ROMs from a collection without replacing its full list. */
    suspend fun removeRomsFromCollection(collectionId: Long, romIds: List<Long>): RomMCollection =
        client.delete(url("api/collections/$collectionId/roms")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(CollectionRomsPayload(romIds))
        }.parse()

    // -- Saves ---------------------------------------------------------------

    suspend fun getSaves(romId: Long? = null, platformId: Long? = null, deviceId: String? = null): List<RomMSave> =
        client.get(url("api/saves")) {
            auth()
            romId?.let { parameter("rom_id", it) }
            platformId?.let { parameter("platform_id", it) }
            deviceId?.let { parameter("device_id", it) }
        }.parse()

    suspend fun getSave(saveId: Long, deviceId: String? = null): RomMSave =
        client.get(url("api/saves/$saveId")) {
            auth()
            deviceId?.let { parameter("device_id", it) }
        }.parse()

    suspend fun downloadSaveContent(
        saveId: Long,
        target: File,
        deviceId: String? = null,
        optimistic: Boolean = true,
    ) {
        val u = buildString {
            append(url("api/saves/$saveId/content"))
            if (deviceId != null) append("?device_id=$deviceId&optimistic=$optimistic")
        }
        streamDownload(u, target, 0) { _, _ -> }
    }

    suspend fun uploadSave(
        romId: Long,
        emulator: String?,
        file: File,
        deviceId: String? = null,
        slot: String? = null,
        overwrite: Boolean? = null,
        autocleanup: Boolean? = null,
        autocleanupLimit: Int? = null,
    ): RomMSave =
        client.post(url("api/saves")) {
            auth()
            parameter("rom_id", romId)
            emulator?.let { parameter("emulator", it) }
            deviceId?.let { parameter("device_id", it) }
            slot?.let { parameter("slot", it) }
            overwrite?.let { parameter("overwrite", it) }
            autocleanup?.let { parameter("autocleanup", it) }
            autocleanupLimit?.let { parameter("autocleanup_limit", it) }
            setBody(multipartFile("saveFile", file))
        }.parse()

    suspend fun updateSave(saveId: Long, file: File): RomMSave =
        client.put(url("api/saves/$saveId")) {
            auth()
            setBody(multipartFile("saveFile", file))
        }.parse()

    suspend fun deleteSaves(saveIds: List<Long>) {
        client.post(url("api/saves/delete")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(BulkDeleteSavesRequest(saveIds))
        }
    }

    suspend fun confirmSaveDownloaded(saveId: Long, deviceId: String) {
        client.post(url("api/saves/$saveId/downloaded")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(SaveDownloadedRequest(deviceId))
        }
    }

    // -- States --------------------------------------------------------------

    suspend fun getStates(romId: Long? = null): List<RomMState> =
        client.get(url("api/states")) {
            auth()
            romId?.let { parameter("rom_id", it) }
        }.parse()

    suspend fun uploadState(romId: Long, emulator: String?, file: File): RomMState =
        client.post(url("api/states")) {
            auth()
            parameter("rom_id", romId)
            emulator?.let { parameter("emulator", it) }
            setBody(multipartFile("stateFile", file))
        }.parse()

    // -- Devices -------------------------------------------------------------

    suspend fun registerDevice(registration: DeviceRegistration): DeviceCreateResponse =
        client.post(url("api/devices")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(registration)
        }.parse()

    suspend fun updateDevice(deviceId: String, registration: DeviceRegistration): RomMDevice =
        client.put(url("api/devices/$deviceId")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(registration)
        }.parse()

    suspend fun getDevices(): List<RomMDevice> =
        client.get(url("api/devices")) { auth() }.parse()

    // -- Sync negotiate ------------------------------------------------------

    suspend fun syncNegotiate(request: SyncNegotiateRequest): SyncNegotiateResponse =
        client.post(url("api/sync/negotiate")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(request)
        }.parse()

    suspend fun completeSyncSession(sessionId: Long, completed: Int, failed: Int) {
        client.post(url("api/sync/sessions/$sessionId/complete")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(SyncSessionCompleteRequest(completed, failed))
        }
    }

    // -- Play sessions ---------------------------------------------------------

    suspend fun ingestPlaySessions(request: PlaySessionsIngestRequest) {
        val response = client.post(url("api/play-sessions")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        if (!response.status.isSuccess()) throw RomMApiException(response.status.value, response.bodyAsText().take(300))
    }

    // -- Firmware --------------------------------------------------------------

    suspend fun downloadFirmware(
        firmwareId: Long,
        fileName: String,
        target: File,
        onProgress: suspend (Long, Long) -> Unit = { _, _ -> },
    ) = streamDownload(url("api/firmware/$firmwareId/content/${encodePath(fileName)}"), target, 0, onProgress)

    // -- Generic asset download ------------------------------------------------

    /**
     * Downloads a path-relative or absolute asset (save/state/screenshot media,
     * covers under /assets or /library, etc.) to [target].
     */
    suspend fun downloadAsset(pathOrUrl: String, target: File) {
        // Real asset paths (e.g. a state's download_path) embed the human-readable file name
        // as-is, spaces included — cover art paths happen to be purely numeric so this never
        // surfaced before, but a raw space breaks HTTP request-line parsing if left unencoded.
        val safePath = pathOrUrl.replace(" ", "%20")
        val u = if (safePath.startsWith("http")) safePath else url(safePath.removePrefix("/"))
        streamDownload(u, target, 0) { _, _ -> }
    }

    // -- Internals ---------------------------------------------------------------

    private fun multipartFile(field: String, file: File) =
        MultiPartFormDataContent(
            formData {
                append(
                    field,
                    file.readBytes(),
                    Headers.build {
                        append(HttpHeaders.ContentType, "application/octet-stream")
                        append(HttpHeaders.ContentDisposition, "filename=\"${file.name}\"")
                    },
                )
            },
        )

    private suspend fun streamDownload(
        fullUrl: String,
        target: File,
        resumeFrom: Long,
        onProgress: suspend (Long, Long) -> Unit,
    ) {
        client.prepareGet(fullUrl) {
            // Only attach our Bearer token to our own server. Absolute third-party asset URLs
            // (IGDB / ScreenScraper / YouTube thumbnails) are fetched anonymously so the token
            // never leaks off-origin.
            if (fullUrl.startsWith(baseUrl)) auth()
            if (resumeFrom > 0) header(HttpHeaders.Range, "bytes=$resumeFrom-")
        }.execute { response ->
            when {
                response.status == HttpStatusCode.RequestedRangeNotSatisfiable ->
                    throw RomMApiException(416, "Range not satisfiable")
                !response.status.isSuccess() ->
                    throw RomMApiException(response.status.value, response.bodyAsText().take(300))
            }

            val contentType = response.headers[HttpHeaders.ContentType].orEmpty()
            if (contentType.startsWith("text/html")) {
                throw RomMApiException(response.status.value, "Unexpected content type: $contentType")
            }

            val appending = resumeFrom > 0 && response.status == HttpStatusCode.PartialContent
            val total = (response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L)
                .let { if (it >= 0 && appending) it + resumeFrom else it }

            target.parentFile?.mkdirs()
            val channel: ByteReadChannel = response.bodyAsChannel()
            var written = if (appending) resumeFrom else 0L
            java.io.RandomAccessFile(target, "rw").use { raf ->
                if (appending) raf.seek(resumeFrom) else raf.setLength(0)
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
                while (true) {
                    val read = channel.readAvailable(buffer)
                    if (read == -1) break
                    if (read > 0) {
                        raf.write(buffer, 0, read)
                        written += read
                        onProgress(written, total)
                    }
                }
            }
        }
    }

    private fun encodePath(segment: String): String =
        java.net.URLEncoder.encode(segment, Charsets.UTF_8).replace("+", "%20")

    companion object {
        /** Full OAuth scope string matching Argosy Launcher, plus device scopes when supported. */
        const val BASE_SCOPE =
            "me.read me.write platforms.read roms.read assets.read assets.write " +
                "roms.user.read roms.user.write collections.read collections.write"
        const val DEVICE_SCOPE = "devices.read devices.write firmware.read"
    }
}
