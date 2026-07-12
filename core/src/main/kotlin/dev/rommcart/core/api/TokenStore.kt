package dev.rommcart.core.api

/**
 * Abstracts token persistence for [RomMApi]'s refresh interceptor. Lets the API layer read the
 * current access/refresh tokens, atomically persist a rotated pair after a refresh, and signal
 * the session owner ([RomMConnection]) when the refresh token itself is dead.
 */
interface TokenStore {
    val accessToken: String?
    val refreshToken: String?

    /** Persist a freshly refreshed token pair. [refresh] is null when the server didn't rotate it. */
    fun persist(access: String, refresh: String?)

    /** Called when refresh is impossible (no refresh token) or rejected (4xx from /api/token). */
    fun onSessionExpired()

    companion object {
        /** No-op store for unauthenticated clients (version probe, pre-login). */
        val NONE = object : TokenStore {
            override val accessToken: String? = null
            override val refreshToken: String? = null
            override fun persist(access: String, refresh: String?) {}
            override fun onSessionExpired() {}
        }
    }
}
