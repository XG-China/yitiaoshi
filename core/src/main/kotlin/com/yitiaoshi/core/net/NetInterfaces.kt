package com.yitiaoshi.core.net

import com.yitiaoshi.core.util.Ip
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface

/** 本机一块可用的 IPv4 网卡。 */
data class LocalInterface(
    val name: String,
    val address: Inet4Address,
    val prefixLength: Int = 24,
) {
    val hostAddress: String get() = address.hostAddress ?: ""
}

data class LocalIpv4Address(
    val address: String,
    val prefixLength: Int,
    val netmask: String,
)

data class LocalIpv6Address(
    val address: String,
    val prefixLength: Int,
    val linkLocal: Boolean,
)

/** 关于页展示的本机网络信息，IPv4 / IPv6 分开。 */
data class LocalNetworkInfo(
    val interfaceName: String,
    val ipv4: LocalIpv4Address?,
    val ipv6: List<LocalIpv6Address>,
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

    /** 指定网卡的 IPv6 地址（含链路本地），全局地址排在前面。 */
    fun ipv6For(interfaceName: String? = null): List<LocalIpv6Address> {
        val result = LinkedHashSet<LocalIpv6Address>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return emptyList()

        for (nif in interfaces) {
            runCatching {
                if (!nif.isUp || nif.isLoopback) return@runCatching
                if (interfaceName != null && nif.name != interfaceName) return@runCatching

                for (interfaceAddress in nif.interfaceAddresses) {
                    val address = interfaceAddress.address
                    if (address is Inet6Address && !address.isLoopbackAddress && !address.isMulticastAddress) {
                        val host = address.hostAddress ?: continue
                        result.add(
                            LocalIpv6Address(
                                address = host.substringBefore('%'),
                                prefixLength = interfaceAddress.networkPrefixLength.toInt(),
                                linkLocal = address.isLinkLocalAddress,
                            ),
                        )
                    }
                }
            }
        }

        return result.sortedWith(compareBy({ it.linkLocal }, { it.address }))
    }

    /** 关于页用的本机局域网信息，没有可用网卡时返回 null。 */
    fun localNetworkInfo(): LocalNetworkInfo? {
        val iface = ipv4().firstOrNull() ?: return null
        val prefix = iface.prefixLength.coerceIn(0, 32)
        return LocalNetworkInfo(
            interfaceName = iface.name,
            ipv4 = LocalIpv4Address(
                address = iface.hostAddress,
                prefixLength = prefix,
                netmask = Ip.netmask(prefix),
            ),
            ipv6 = ipv6For(iface.name),
        )
    }
}
