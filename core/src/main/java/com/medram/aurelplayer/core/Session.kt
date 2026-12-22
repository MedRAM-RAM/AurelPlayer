package com.medram.aurelplayer.core

import java.util.UUID

/**
 * A signed-in account. [token] is [AurelLink.PLACEHOLDER_TOKEN] for an Aurel link.
 *
 * [serverUrl] is the address in use now (origin + `/k/<key>` for a link). [serverId] is Jellyfin's server id and
 * [addresses] the origins (`http://host:port`) that answered before: when the phone's network changes, the client
 * looks for the same server again ([ServerLocator]) instead of failing.
 */
data class Session(
    val serverUrl: String,
    val serverName: String,
    val userId: UUID,
    val userName: String,
    val token: String,
    val serverId: String = "",
    val addresses: List<String> = emptyList(),
) {
    val isAurelLink: Boolean get() = token == AurelLink.PLACEHOLDER_TOKEN

    /** The same person on the same server, whichever way they signed in. */
    fun isSameAccount(other: Session): Boolean = userId == other.userId && serverId.equals(other.serverId, ignoreCase = true)

    /** The person's picture. The server shows it to everyone who may see its sign-in page. */
    val picture: String get() = "$serverUrl/Users/$userId/Images/Primary?maxWidth=240"

    /** Server address safe to show on screen. */
    val displayAddress: String get() = if (isAurelLink) AurelLink.masked(serverUrl) else serverUrl

    /** `http://host:port` of [serverUrl]. */
    val origin: String get() = Addresses.origin(serverUrl)

    /** What follows the origin: `/k/<key>` for a link, usually empty for an account. */
    val path: String get() = serverUrl.removePrefix(origin)

    /** This session at [newOrigin], remembered with the earlier ones (newest first, at most 6). */
    fun at(newOrigin: String): Session = copy(
        serverUrl = newOrigin + path,
        addresses = (listOf(newOrigin) + addresses + origin).distinct().take(6),
    )
}

/** Small address helpers, kept free of Android so they are tested on the JVM. */
object Addresses {
    private val originPattern = Regex("^(https?://[^/?#]+)")

    fun origin(url: String): String = originPattern.find(url.trim())?.groupValues?.get(1) ?: url.trim().trimEnd('/')

    fun host(url: String): String = origin(url).substringAfter("://").let { h ->
        if (h.startsWith("[")) h.substringBefore("]").removePrefix("[") else h.substringBeforeLast(':', h)
    }

    fun port(url: String, default: Int): Int {
        val o = origin(url).substringAfter("://")
        if (o.startsWith("[")) return o.substringAfter("]:", "").toIntOrNull() ?: default
        return o.substringAfterLast(':', "").toIntOrNull() ?: default
    }

    fun isLoopback(host: String): Boolean = host == "localhost" || host.startsWith("127.") || host == "::1"

    /** True for 10/8, 172.16/12, 192.168/16, 169.254/16 and loopback: addresses only a local network reaches. */
    fun isLocal(host: String): Boolean {
        if (isLoopback(host)) return true
        val p = host.split('.').mapNotNull { it.toIntOrNull() }
        if (p.size != 4) return host.endsWith(".local")
        return p[0] == 10 || (p[0] == 172 && p[1] in 16..31) || (p[0] == 192 && p[1] == 168) || (p[0] == 169 && p[1] == 254)
    }

    /** IPv4 text to an int, or null. */
    fun v4(host: String): Int? {
        val p = host.split('.')
        if (p.size != 4) return null
        var out = 0
        for (part in p) {
            val n = part.toIntOrNull() ?: return null
            if (n !in 0..255) return null
            out = (out shl 8) or n
        }
        return out
    }

    fun v4Text(ip: Int): String = "${ip ushr 24 and 255}.${ip ushr 16 and 255}.${ip ushr 8 and 255}.${ip and 255}"

    fun sameSubnet(a: String, b: String, prefix: Int): Boolean {
        val x = v4(a) ?: return false
        val y = v4(b) ?: return false
        if (prefix !in 1..32) return false
        val mask = if (prefix == 32) -1 else (-1 shl (32 - prefix))
        return x and mask == y and mask
    }

    /** The other addresses of [ip]'s /24, the part of a home network a quick scan covers. */
    fun neighbours(ip: String): List<String> {
        val base = (v4(ip) ?: return emptyList()) and -256
        return (1..254).map { v4Text(base or it) }.filter { it != ip }
    }
}
