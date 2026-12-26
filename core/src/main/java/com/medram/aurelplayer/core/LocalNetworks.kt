package com.medram.aurelplayer.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.IOException
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * The phone's local networks. A Wi-Fi without internet (a home router that is offline, or the server phone's
 * hotspot) is not Android's default network while mobile data is on, so requests to the server would go out over
 * mobile data and hang. [bindFor] sends the app's traffic through the network that actually reaches the server.
 */
class LocalNetworks(context: Context) {
    private val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)

    @Volatile private var bound: Network? = null

    /** The Wi-Fi or Ethernet network whose subnet holds [host], or null (loopback, a name, or not local). */
    @Suppress("DEPRECATION")
    fun networkFor(host: String): Network? {
        if (Addresses.v4(host) == null || Addresses.isLoopback(host)) return null
        val all = try { cm?.allNetworks ?: return null } catch (_: Exception) { return null }
        for (n in all) {
            val caps = cm.getNetworkCapabilities(n) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue
            val lp = cm.getLinkProperties(n) ?: continue
            for (la in lp.linkAddresses) {
                val a = la.address as? Inet4Address ?: continue
                if (Addresses.sameSubnet(a.hostAddress ?: continue, host, la.prefixLength)) return n
            }
        }
        return null
    }

    /** Ask the routing table which source address reaches the screen. UDP connect sends no packet. */
    internal fun addressTo(host: String): String {
        if (Addresses.isLoopback(host)) return "127.0.0.1"
        val network = networkFor(host)
        val routed = runCatching {
            DatagramSocket().use { socket ->
                network?.bindSocket(socket)
                socket.connect(InetAddress.getByName(host), 9)
                socket.localAddress.hostAddress
            }
        }.getOrNull()
        return screenAddress(host, routed, ownAddresses(), network != null)
    }

    /** Routes the app through the network that reaches [host] when it is not the default one; otherwise undoes it. */
    @Synchronized
    fun bindFor(host: String) {
        val cm = cm ?: return
        val target = networkFor(host)?.takeIf { it != cm.activeNetwork }
        if (target == bound) return
        if (runCatching { cm.bindProcessToNetwork(target) }.getOrDefault(false)) bound = target
    }

    /** This phone's IPv4 addresses on Wi-Fi, Ethernet, USB and its own hotspot. */
    @Suppress("DEPRECATION")
    fun ownAddresses(): List<String> {
        // LinkProperties also covers devices whose Wi-Fi interface has a vendor-specific name.
        val active = runCatching {
            val manager = cm ?: return@runCatching emptyList<String>()
            manager.allNetworks.flatMap { n ->
                val caps = manager.getNetworkCapabilities(n)
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) return@flatMap emptyList()
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true) {
                    manager.getLinkProperties(n)?.linkAddresses.orEmpty().mapNotNull { (it.address as? Inet4Address)?.hostAddress }
                } else emptyList()
            }
        }.getOrDefault(emptyList())
        return (active + interfaces()).distinct().filter { Addresses.isLocal(it) && !Addresses.isLoopback(it) }
    }

    private fun interfaces(): List<String> = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { i -> i.isUp && !i.isLoopback && LAN_NAMES.any { i.name.orEmpty().lowercase().startsWith(it) } }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
            .filter { Addresses.isLocal(it) }
            .distinct()
    } catch (_: Exception) {
        emptyList()
    }

    private companion object {
        val LAN_NAMES = listOf("wlan", "swlan", "ap", "softap", "eth", "rndis", "usb", "bt-pan")
    }
}

/** A hotspot can be absent from ConnectivityManager. Never advertise a mobile or loopback address in its place. */
internal fun screenAddress(host: String, routed: String?, lan: List<String>, bound: Boolean): String {
    if (routed != null && Addresses.v4(routed) != null && !Addresses.isLoopback(routed) && routed != "0.0.0.0" &&
        (bound || routed in lan || Addresses.sameSubnet(routed, host, 24))) return routed
    return lan.singleOrNull { Addresses.sameSubnet(it, host, 24) }
        ?: throw IOException("No local route to the screen")
}
