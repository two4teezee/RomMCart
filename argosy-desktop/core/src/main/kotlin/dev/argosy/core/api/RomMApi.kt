package dev.argosy.core.api

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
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
import kotlinx.serialization.json.Json
import java.io.File

class RomMApiException(val status: Int, message: String) : Exception("HTTP $status: $message")

/**
 * RomM HTTP API client. One instance per (baseUrl, token) pair; the token is
 * read through [tokenProvider] on every request so refreshes take effect.
 */
class RomMApi(
    baseUrl: String,
    private val tokenProvider: () -> String?,
) {
    /** Normalized base URL, always ending in '/'. */
    val baseUrl: String = baseUrl.trim().removeSuffix("/") + "/"

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
        encodeDefaults = false
    }

    val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 600_000
            socketTimeoutMillis = 300_000
        }
        expectSuccess = false
    }

    private fun url(path: String) = baseUrl + path.removePrefix("/")

    private suspend inline fun <reified T> HttpResponse.parse(): T {
        if (!status.isSuccess()) throw RomMApiException(status.value, bodyAsText().take(500))
        return body()
    }

    private fun io.ktor.client.request.HttpRequestBuilder.auth() {
        tokenProvider()?.let { header(HttpHeaders.Authorization, "Bearer $it") }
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

    suspend fun updateRomProps(romId: Long, props: RomUserProps) {
        val response = client.put(url("api/roms/$romId/props")) {
            auth()
            contentType(ContentType.Application.Json)
            setBody(RomUserPropsUpdate(props))
        }
        if (!response.status.isSuccess()) throw RomMApiException(response.status.value, response.bodyAsText().take(300))
    }

    // -- Notes -----------------------------------------------------------------

    /** All notes visible for this ROM (the caller's own, plus other users' public ones). */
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
    ): RomMSave =
        client.post(url("api/saves")) {
            auth()
            parameter("rom_id", romId)
            emulator?.let { parameter("emulator", it) }
            deviceId?.let { parameter("device_id", it) }
            slot?.let { parameter("slot", it) }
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

    suspend fun registerDevice(registration: DeviceRegistration): RomMDevice =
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

    suspend fun completeSyncSession(sessionId: String, completed: Int, failed: Int) {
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
        val u = if (pathOrUrl.startsWith("http")) pathOrUrl else url(pathOrUrl.removePrefix("/"))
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
            auth()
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
