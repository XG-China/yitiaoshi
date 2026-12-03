package com.yitiaoshi.core.net

import java.net.Inet4Address
import java.net.NetworkInterface

/** 本机一块可用的 IPv4 网卡。 */
data class LocalInterface(
    val name: String,
    val address: Inet4Address,
) {
    val hostAddress: String get() = address.hostAddress ?: ""
}

object NetInterfaces {

    /**
     * 蜂窝、VPN、隧道类网卡不参与扫描：
     * 发组播没意义，发单播还可能被系统路由到错误出口，白白浪费一个超时周期。
     */
    private val IGNORED_PREFIXES = listOf(
        "rmnet", "ccmni", "tun", "tap", "ppp", "clat", "dummy",
        "ip6tnl", "sit", "p2p", "v4-", "v6-",
    )

    /** 所有已启用、非回环、非点对点的 IPv4 网卡，按 Wi-Fi / 有线优先排序。 */
    fun ipv4(): List<LocalInterface> {
        val result = LinkedHashMap<String, LocalInterface>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return emptyList()

        for (nif in interfaces) {
            runCatching {
                if (!nif.isUp || nif.isLoopback || nif.isPointToPoint) return@runCatching
                val name = nif.name.lowercase()
                if (IGNORED_PREFIXES.any { name.startsWith(it) }) return@runCatching

                for (address in nif.inetAddresses) {
                    if (address is Inet4Address && !address.isLoopbackAddress && !address.isLinkLocalAddress) {
                        val host = address.hostAddress ?: continue
                        if (host !in result) result[host] = LocalInterface(nif.name, address)
                    }
                }
            }
        }

        return result.values.sortedBy {
            when {
                it.name.startsWith("wlan") -> 0
                it.name.startsWith("eth") -> 1
                else -> 2
            }
        }
    }
}
