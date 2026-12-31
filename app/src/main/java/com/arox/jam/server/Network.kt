package com.arox.jam.server

import java.net.Inet4Address
import java.net.NetworkInterface

object Network {
    /**
     * The phone's address on the local network (Wi-Fi or its own hotspot). Prefers Wi-Fi/hotspot
     * interfaces over mobile data, which guests can never reach.
     */
    fun localIpv4(): String? {
        val candidates = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }
            .getOrDefault(emptyList())
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { nif ->
                nif.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .filter { it.isSiteLocalAddress }
                    .map { nif.name to it.hostAddress }
            }
        fun score(name: String) = when {
            name.startsWith("wlan") -> 0
            name.startsWith("swlan") || name.startsWith("ap") || name.startsWith("softap") -> 1
            name.startsWith("rndis") || name.startsWith("eth") -> 2
            name.startsWith("rmnet") || name.startsWith("ccmni") -> 9
            else -> 5
        }
        return candidates.minByOrNull { score(it.first) }?.second
    }
}
