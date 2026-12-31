package io.github.sjbrown.lineupwatch.portal

import java.time.Instant

/** Everything needed to check the calendar. Contains secrets, so toString hides them. */
data class SavedLogin(
    val username: String,
    val password: String,
    val token: Token? = null,
    val employeeId: String? = null,
    /** Set when the portal rejects a brand new token, so the app doesn't log in every minute. */
    val noLoginBefore: Instant? = null,
) {
    override fun toString() = "SavedLogin([removed])"
}

data class Token(val value: String, val expiresAt: Instant) {
    override fun toString() = "Token([removed], expiresAt=$expiresAt)"
}
