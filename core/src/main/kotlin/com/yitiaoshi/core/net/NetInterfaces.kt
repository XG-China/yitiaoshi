package com.yitiaoshi.core.net

import com.yitiaoshi.core.util.Ip
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/** 本机一块可用的 IPv4 网卡。 */
data class LocalInterface(
    val name: String,
    val address: Inet4Address,
    val prefixLength: Int = 24,
) {
    val hostAddress: String get() = address.hostAddress ?: ""
}

/** 关于页展示的本机网络信息。 */
data class LocalNetworkInfo(
    val interfaceName: String,
    val ipv4: String,
    val prefixLength: Int,
    val netmask: String,
    val gateway: String?,
)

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
                if (!nif.isUp || nif.isLoopback) return@runCatching
                val name = nif.name.lowercase()
                if (IGNORED_PREFIXES.any { name.startsWith(it) }) return@runCatching

                for (interfaceAddress in nif.interfaceAddresses) {
                    val address = interfaceAddress.address
                    if (address is Inet4Address && !address.isLoopbackAddress && !address.isLinkLocalAddress) {
                        val host = address.hostAddress ?: continue
                        if (host !in result) {
                            result[host] = LocalInterface(
                                name = nif.name,
                                address = address,
                                prefixLength = interfaceAddress.networkPrefixLength.toInt(),
                            )
                        }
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

    /** 关于页用的本机局域网信息，没有可用网卡时返回 null。 */
    fun localNetworkInfo(): LocalNetworkInfo? {
        val iface = ipv4().firstOrNull() ?: return null
        val prefix = iface.prefixLength.coerceIn(0, 32)
        return LocalNetworkInfo(
            interfaceName = iface.name,
            ipv4 = iface.hostAddress,
            prefixLength = prefix,
            netmask = Ip.netmask(prefix),
            gateway = gatewayFor(iface.name),
        )
    }

    /** 从 /proc/net/route 读取默认网关；受系统限制读不到时返回 null。 */
    private fun gatewayFor(name: String): String? = runCatching {
        val route = File("/proc/net/route")
        if (!route.canRead()) return@runCatching null
        route.useLines { lines ->
            lines.drop(1).firstNotNullOfOrNull { line ->
                val cols = line.trim().split(Regex("\\s+"))
                if (cols.size >= 3 && cols[0] == name && cols[1] == "00000000") {
                    val raw = cols[2].toLong(16).toInt()
                    val value = Integer.reverseBytes(raw).toLong() and 0xFFFFFFFFL
                    val ip = Ip.fromLong(value)
                    ip.takeUnless { it == "0.0.0.0" }
                } else {
                    null
                }
            }
        }
    }.getOrNull()
}
