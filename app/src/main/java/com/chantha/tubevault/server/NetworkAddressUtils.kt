package com.chantha.tubevault.server

import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Finds the device's LAN IPv4 address for Wi-Fi / hotspot browser access.
 */
object NetworkAddressUtils {

    fun getLocalIpAddresses(): List<String> {
        return runCatching {
            val preferred = mutableListOf<String>()
            val others = mutableListOf<String>()

            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue

                val name = iface.name.lowercase()
                val isLanLike = name.startsWith("wlan") ||
                    name.startsWith("eth") ||
                    name.startsWith("ap") ||
                    name.startsWith("swlan")

                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val host = addr.hostAddress ?: continue
                        if (isLanLike && addr.isSiteLocalAddress) {
                            preferred.add(host)
                        } else if (addr.isSiteLocalAddress) {
                            others.add(host)
                        }
                    }
                }
            }

            (preferred + others).distinct()
        }.getOrDefault(emptyList())
    }

    fun getPrimaryLanUrl(port: Int): String? {
        val ip = getLocalIpAddresses().firstOrNull() ?: return null
        return "http://$ip:$port"
    }
}
