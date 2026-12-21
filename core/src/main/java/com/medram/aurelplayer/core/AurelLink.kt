package com.medram.aurelplayer.core

/**
 * Aurel watch link: `http://<ip>:8097/k/<key>`. The gateway forwards Jellyfin requests and adds the
 * user's token on the server side, so the app sends only [PLACEHOLDER_TOKEN].
 */
object AurelLink {
    const val PLACEHOLDER_TOKEN = "aurel-link"
    const val GATEWAY_PORT = 8097
    const val JELLYFIN_PORT = 8096

    /** Aurel Server's package: when it is on this phone, the player links itself through 127.0.0.1. */
    const val SERVER_PACKAGE = "com.medram.aurelserver"

    private val pattern = Regex("^https?://[^/\\s?#]+(?:/[^/\\s?#]+)*/k/[A-Za-z0-9_-]+/?$")

    fun isAurelLink(input: String): Boolean = pattern.matches(input.trim())

    /** The link without spaces or a trailing slash: the server base URL. */
    fun normalize(input: String): String = input.trim().trimEnd('/')

    /** The `<key>` of a link. */
    fun key(link: String): String = normalize(link).substringAfterLast("/k/")

    /** The link on this phone itself: works with no Wi-Fi and no internet. */
    fun local(key: String, port: Int = GATEWAY_PORT): String {
        require(port in 1..65535)
        return "http://127.0.0.1:$port/k/$key"
    }

    fun matchesServer(expected: String, actual: String): Boolean =
        actual.isNotBlank() && !actual.equals("null", true) && (expected.isEmpty() || actual.equals(expected, true))

    /** `http://host:8097/k/•••` for display: the key never appears on screen. */
    fun masked(link: String): String = normalize(link).substringBeforeLast("/k/") + "/k/•••"
}
