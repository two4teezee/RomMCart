package dev.argosy.core.api

import dev.argosy.core.prefs.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import org.slf4j.LoggerFactory
import java.net.InetAddress
import java.util.UUID

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState
    data class Connected(val user: RomMUser, val capabilities: RomMCapabilities) : ConnectionState
    data class Failed(val reason: String) : ConnectionState

    /** Token refresh failed (or no refresh token) — the user must re-authenticate. */
    data object SessionExpired : ConnectionState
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

    private val log = LoggerFactory.getLogger("dev.argosy.core.api.RomMConnection")

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    @Volatile
    var api: RomMApi? = null
        private set

    @Volatile
    var capabilities: RomMCapabilities = RomMCapabilities.NONE
        private set

    val isConnected: Boolean get() = _state.value is ConnectionState.Connected

    /** Backs [RomMApi]'s refresh interceptor onto persisted settings; flags SessionExpired on failure. */
    private fun settingsTokenStore(): TokenStore = object : TokenStore {
        override val accessToken: String? get() = settings.current.accessToken
        override val refreshToken: String? get() = settings.current.refreshToken
        override fun persist(access: String, refresh: String?) {
            settings.update { it.copy(accessToken = access, refreshToken = refresh ?: it.refreshToken) }
        }
        override fun onSessionExpired() {
            _state.value = ConnectionState.SessionExpired
        }
    }

    private fun buildApi(baseUrl: String): RomMApi =
        RomMApi(baseUrl, settingsTokenStore())

    private fun loginScope(caps: RomMCapabilities): String =
        if (caps.supportsDeviceApi) "${RomMApi.BASE_SCOPE} ${RomMApi.DEVICE_SCOPE}" else RomMApi.BASE_SCOPE

    /** Detects server version without authenticating (used before login). */
    suspend fun probe(baseUrl: String): Result<RomMCapabilities> = runCatching {
        val tmp = RomMApi(baseUrl, TokenStore.NONE)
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
        // The refresh interceptor transparently renews an expired-but-refreshable token here;
        // if that fails it flags SessionExpired and currentUser() throws (handled by the caller).
        val user = api.currentUser()
        _state.value = ConnectionState.Connected(user, caps)
        registerDeviceIfNeeded(api, caps)
    }

    private suspend fun registerDeviceIfNeeded(api: RomMApi, caps: RomMCapabilities) {
        if (!caps.supportsDeviceApi) return
        val reg = DeviceRegistration(
            name = defaultDeviceName(),
            platform = platformName(),
            client = CLIENT_NAME,
            clientVersion = CLIENT_VERSION,
            syncMode = if (caps.supportsDeviceSyncMode) "api" else null,
            hostname = runCatching { InetAddress.getLocalHost().hostName }.getOrNull(),
            allowExisting = true,
        )
        // Treat blank OR a client-identifier-shaped value as "unregistered". An empty string used to
        // short-circuit registration forever; a leftover "argosy-desktop-<uuid>" is the RFC 8628
        // client id an older build wrongly stored here, not a real server device id.
        val existing = settings.current.deviceId
            ?.takeUnless { it.isBlank() || it.startsWith(CLIENT_ID_PREFIX) }
        try {
            // POST returns device_id (DeviceCreateResponse); PUT returns id (RomMDevice) — resolve each.
            val resolvedId: String = when {
                existing != null && settings.current.deviceClientVersion != CLIENT_VERSION ->
                    runCatching { api.updateDevice(existing, reg).id }.getOrElse { api.registerDevice(reg).deviceId }
                existing != null -> {
                    log.info("Device already registered: {}", existing)
                    return
                }
                else -> api.registerDevice(reg).deviceId
            }
            if (resolvedId.isBlank()) {
                log.warn("Device registration returned an empty id; save sync will stay disabled")
                return
            }
            settings.update { it.copy(deviceId = resolvedId, deviceClientVersion = CLIENT_VERSION) }
            log.info("Registered device {} (sync_mode={})", resolvedId, reg.syncMode)
        } catch (e: Exception) {
            log.warn("Device registration failed: {}", e.message)
        }
    }

    /** Re-runs heartbeat and re-validates the token; marks disconnected/expired on failure. */
    suspend fun checkConnection() {
        val api = api ?: return
        try {
            val hb = api.heartbeat()
            capabilities = RomMCapabilities.from(hb.version)
        } catch (e: Exception) {
            _state.value = ConnectionState.Disconnected
            return
        }
        // Heartbeat is unauthenticated, so it can't detect a dead token — exercise an authed call
        // (which the interceptor will try to refresh) so we downgrade to SessionExpired rather than
        // sitting "Connected" while every save/state fetch silently fails.
        try {
            api.currentUser()
            if (_state.value is ConnectionState.SessionExpired) return
        } catch (e: RomMApiException) {
            log.warn("Authenticated liveness check failed (HTTP {}); session expired", e.status)
            _state.value = ConnectionState.SessionExpired
        } catch (e: Exception) {
            // Transient network failure — leave state as-is.
        }
    }

    fun disconnect() {
        api?.close()
        api = null
        _state.value = ConnectionState.Disconnected
    }

    private fun fail(t: Throwable) {
        // Don't clobber a SessionExpired flag the refresh interceptor already set.
        if (_state.value is ConnectionState.SessionExpired) return
        _state.value = ConnectionState.Failed(t.message ?: "Connection failed")
    }

    /** Stable client identifier for the RFC 8628 device-auth flow — kept separate from the server [deviceId]. */
    private fun deviceIdentifier(): String {
        settings.current.clientDeviceIdentifier?.takeUnless { it.isBlank() }?.let { return it }
        val generated = "$CLIENT_ID_PREFIX${UUID.randomUUID()}"
        settings.update { s -> s.copy(clientDeviceIdentifier = s.clientDeviceIdentifier?.takeUnless { it.isBlank() } ?: generated) }
        return settings.current.clientDeviceIdentifier ?: generated
    }

    private fun absolutize(base: String, path: String): String =
        if (path.startsWith("http")) path else base.removeSuffix("/") + "/" + path.removePrefix("/")

    companion object {
        const val CLIENT_NAME = "argosy-desktop"
        const val CLIENT_VERSION = "1.0.0"

        /** Prefix of our client-generated device-auth identifier; never a valid server device id. */
        const val CLIENT_ID_PREFIX = "argosy-desktop-"

        fun defaultDeviceName(): String =
            (System.getenv("COMPUTERNAME") ?: System.getenv("HOSTNAME") ?: "Desktop") + " (Argosy)"

        fun platformName(): String = when {
            System.getProperty("os.name").lowercase().contains("win") -> "windows"
            System.getProperty("os.name").lowercase().contains("mac") -> "macos"
            else -> "linux"
        }
    }
}
