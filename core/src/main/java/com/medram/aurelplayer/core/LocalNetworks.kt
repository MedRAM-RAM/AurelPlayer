package com.medram.aurelplayer.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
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
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue
            val lp = cm.getLinkProperties(n) ?: continue
            for (la in lp.linkAddresses) {
                val a = la.address as? Inet4Address ?: continue
                if (Addresses.sameSubnet(a.hostAddress ?: continue, host, la.prefixLength)) return n
            }
        }
        return null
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
