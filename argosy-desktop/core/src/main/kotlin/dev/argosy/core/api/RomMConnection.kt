package dev.argosy.core.api

import dev.argosy.core.prefs.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import java.util.UUID

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState
    data class Connected(val user: RomMUser, val capabilities: RomMCapabilities) : ConnectionState
    data class Failed(val reason: String) : ConnectionState
}

/** Result of a device-auth init, surfaced to the UI for QR + link display. */
data class DeviceAuthChallenge(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val verificationUrlComplete: String?,
    val interval: Long,
    val expiresIn: Long,
)

/**
 * Owns the live [RomMApi] instance, authentication, heartbeat, and reconnection.
 * Mirrors Argosy's RomMConnectionManager but adds real refresh-token support.
 */
class RomMConnection(private val settings: SettingsStore) {

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    @Volatile
    var api: RomMApi? = null
        private set

    @Volatile
    var capabilities: RomMCapabilities = RomMCapabilities.NONE
        private set

    val isConnected: Boolean get() = _state.value is ConnectionState.Connected

    private fun buildApi(baseUrl: String): RomMApi =
        RomMApi(baseUrl) { settings.current.accessToken }

    private fun loginScope(caps: RomMCapabilities): String =
        if (caps.supportsDeviceApi) "${RomMApi.BASE_SCOPE} ${RomMApi.DEVICE_SCOPE}" else RomMApi.BASE_SCOPE

    /** Detects server version without authenticating (used before login). */
    suspend fun probe(baseUrl: String): Result<RomMCapabilities> = runCatching {
        val tmp = RomMApi(baseUrl) { null }
        try {
            val hb = tmp.heartbeat()
            RomMCapabilities.from(hb.version)
        } finally {
            tmp.close()
        }
    }

    /** Username/password login; stores tokens and connects. */
    suspend fun loginWithPassword(baseUrl: String, username: String, password: String): Result<Unit> = runCatching {
        _state.value = ConnectionState.Connecting
        val caps = probe(baseUrl).getOrThrow()
        val api = buildApi(baseUrl)
        val token = api.login(username, password, loginScope(caps))
        settings.update {
            it.copy(
                serverUrl = api.baseUrl,
                accessToken = token.accessToken,
                refreshToken = token.refreshToken,
                username = username,
            )
        }
        finishConnect(api, caps)
    }.onFailure { fail(it) }

    /** Pairing-code exchange login (RomM web-generated code). */
    suspend fun loginWithPairingCode(baseUrl: String, code: String): Result<Unit> = runCatching {
        _state.value = ConnectionState.Connecting
        val caps = probe(baseUrl).getOrThrow()
        val api = buildApi(baseUrl)
        val resp = api.exchangePairingCode(code)
        settings.update {
            it.copy(serverUrl = api.baseUrl, accessToken = resp.rawToken, refreshToken = null)
        }
        finishConnect(api, caps)
    }.onFailure { fail(it) }

    /** Starts the RFC 8628 device-auth flow; caller then polls [pollDeviceAuth]. */
    suspend fun beginDeviceAuth(baseUrl: String): Result<DeviceAuthChallenge> = runCatching {
        val caps = probe(baseUrl).getOrThrow()
        val api = buildApi(baseUrl)
        val scopes = loginScope(caps).split(" ")
        val resp = api.deviceAuthInit(
            DeviceAuthInitRequest(
                clientDeviceIdentifier = deviceIdentifier(),
                name = defaultDeviceName(),
                client = CLIENT_NAME,
                platform = platformName(),
                clientVersion = CLIENT_VERSION,
                requestedScopes = scopes,
            ),
        )
        val verifyBase = api.baseUrl.removeSuffix("/")
        DeviceAuthChallenge(
            deviceCode = resp.deviceCode,
            userCode = resp.userCode,
            verificationUrl = resp.verificationPath?.let { absolutize(verifyBase, it) } ?: "$verifyBase/device",
            verificationUrlComplete = resp.verificationPathComplete?.let { absolutize(verifyBase, it) },
            interval = resp.interval.coerceAtLeast(1),
            expiresIn = resp.expiresIn,
        )
    }

    /**
     * Polls the device-auth token endpoint until approved, denied, or expired.
     * Suspends across the whole flow honoring the server interval.
     */
    suspend fun pollDeviceAuth(baseUrl: String, challenge: DeviceAuthChallenge, scope: CoroutineScope): Result<Unit> = runCatching {
        val caps = probe(baseUrl).getOrThrow()
        val api = buildApi(baseUrl)
        var interval = challenge.interval
        val deadline = System.currentTimeMillis() + challenge.expiresIn * 1000
        while (scope.isActive && System.currentTimeMillis() < deadline) {
            delay(interval * 1000)
            val resp = api.deviceAuthToken(challenge.deviceCode)
            when {
                resp.accessToken != null -> {
                    settings.update {
                        it.copy(serverUrl = api.baseUrl, accessToken = resp.accessToken, deviceId = resp.deviceId ?: it.deviceId)
                    }
                    finishConnect(api, caps)
                    return@runCatching
                }
                resp.detail == "authorization_pending" -> {}
                resp.detail == "slow_down" -> interval += 5
                resp.detail == "access_denied" -> error("Authorization denied")
                resp.detail == "expired_token" -> error("Code expired, please retry")
                resp.detail != null -> error(resp.detail)
            }
        }
        error("Device authorization timed out")
    }.onFailure { fail(it) }

    /** Reconnects from stored credentials at startup. Falls back to offline. */
    suspend fun reconnectFromStored(): Result<Unit> = runCatching {
        val s = settings.current
        val url = s.serverUrl ?: error("No server configured")
        if (s.accessToken == null) error("No stored token")
        _state.value = ConnectionState.Connecting
        val caps = probe(url).getOrThrow()
        val api = buildApi(url)
        finishConnect(api, caps)
    }.onFailure { fail(it) }

    private suspend fun finishConnect(api: RomMApi, caps: RomMCapabilities) {
        this.api = api
        this.capabilities = caps
        val user = try {
            api.currentUser()
        } catch (e: RomMApiException) {
            if (e.status == 401) {
                tryRefresh(api)?.let { api.currentUser() } ?: throw e
            } else {
                throw e
            }
        }
        _state.value = ConnectionState.Connected(user, caps)
        registerDeviceIfNeeded(api, caps)
    }

    /** Attempts a refresh-token grant; returns the new token or null. */
    private suspend fun tryRefresh(api: RomMApi): String? {
        val refresh = settings.current.refreshToken ?: return null
        return try {
            val token = api.refreshToken(refresh)
            settings.update { it.copy(accessToken = token.accessToken, refreshToken = token.refreshToken ?: it.refreshToken) }
            token.accessToken
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun registerDeviceIfNeeded(api: RomMApi, caps: RomMCapabilities) {
        if (!caps.supportsDeviceApi) return
        val reg = DeviceRegistration(
            name = defaultDeviceName(),
            platform = platformName(),
            client = CLIENT_NAME,
            clientVersion = CLIENT_VERSION,
            syncMode = if (caps.supportsDeviceSyncMode) "api" else null,
        )
        try {
            val existing = settings.current.deviceId
            val device = if (existing != null && settings.current.deviceClientVersion != CLIENT_VERSION) {
                runCatching { api.updateDevice(existing, reg) }.getOrElse { api.registerDevice(reg) }
            } else if (existing == null) {
                api.registerDevice(reg)
            } else {
                return
            }
            settings.update { it.copy(deviceId = device.id, deviceClientVersion = CLIENT_VERSION) }
        } catch (_: Exception) {
            // Non-fatal; save sync will simply be unavailable.
        }
    }

    /** Re-runs heartbeat; marks disconnected on failure. */
    suspend fun checkConnection() {
        val api = api ?: return
        try {
            val hb = api.heartbeat()
            capabilities = RomMCapabilities.from(hb.version)
        } catch (e: Exception) {
            _state.value = ConnectionState.Disconnected
        }
    }

    fun disconnect() {
        api?.close()
        api = null
        _state.value = ConnectionState.Disconnected
    }

    private fun fail(t: Throwable) {
        _state.value = ConnectionState.Failed(t.message ?: "Connection failed")
    }

    private fun deviceIdentifier(): String {
        val existing = settings.current.deviceId
        if (existing != null) return existing
        val generated = "argosy-desktop-${UUID.randomUUID()}"
        settings.update { it.copy(deviceId = it.deviceId ?: generated) }
        return settings.current.deviceId ?: generated
    }

    private fun absolutize(base: String, path: String): String =
        if (path.startsWith("http")) path else base.removeSuffix("/") + "/" + path.removePrefix("/")

    companion object {
        const val CLIENT_NAME = "argosy-desktop"
        const val CLIENT_VERSION = "1.0.0"

        fun defaultDeviceName(): String =
            (System.getenv("COMPUTERNAME") ?: System.getenv("HOSTNAME") ?: "Desktop") + " (Argosy)"

        fun platformName(): String = when {
            System.getProperty("os.name").lowercase().contains("win") -> "windows"
            System.getProperty("os.name").lowercase().contains("mac") -> "macos"
            else -> "linux"
        }
    }
}
