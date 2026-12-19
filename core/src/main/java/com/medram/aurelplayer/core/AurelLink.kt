package com.medram.aurelplayer.core

/**
 * Aurel watch link: `http://<ip>:8097/k/<key>`. The gateway forwards Jellyfin requests and adds the
 * user's token on the server side, so the app sends only [PLACEHOLDER_TOKEN].
 */
object AurelLink {
    const val PLACEHOLDER_TOKEN = "aurel-link"

    private val pattern = Regex("^https?://[^/\\s?#]+(?:/[^/\\s?#]+)*/k/[A-Za-z0-9_-]+/?$")

    fun isAurelLink(input: String): Boolean = pattern.matches(input.trim())

    /** The link without spaces or a trailing slash: the server base URL. */
    fun normalize(input: String): String = input.trim().trimEnd('/')

    /** `http://host:8097/k/•••` for display: the key never appears on screen. */
    fun masked(link: String): String = normalize(link).substringBeforeLast("/k/") + "/k/•••"
}
