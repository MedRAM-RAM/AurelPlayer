package dev.jdtech.jellyfin.setup.domain

/**
 * Aurel watch link: `http://<ip>:8097/k/<key>`. The gateway adds the real user token on the server
 * side, so the client only sends this placeholder token.
 */
object AurelLink {
    const val PLACEHOLDER_TOKEN = "aurel-link"

    private val pattern = Regex("^https?://[^/\\s]+/(?:[^/\\s]+/)*k/[A-Za-z0-9_-]+/?$")

    fun isAurelLink(input: String): Boolean = pattern.matches(input.trim())

    /** Link without trailing slash, used as the server address. */
    fun normalize(input: String): String = input.trim().trimEnd('/')
}
