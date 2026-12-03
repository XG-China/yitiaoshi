package com.yitiaoshi.core.discover

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.DiscoveryProtocol
import com.yitiaoshi.core.model.NetworkConfig
import com.yitiaoshi.core.model.Vendor
import com.yitiaoshi.core.net.LocalInterface
import com.yitiaoshi.core.net.UdpProbe
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 大华 DHIP 发现协议（组播 239.255.255.251:37810）。
 *
 * 报文 = 32 字节头 + JSON：
 *  0..4   头部长度 32（小端）
 *  4..8   ASCII "DHIP"
 *  8..16  会话 / 请求 ID（发现时全 0）
 *  16..24 负载长度（小端 64 位）
 *  24..32 负载长度（重复一次）
 * 裸 JSON 不带头部设备不会回包，这是最容易踩的坑。
 */
object DahuaDiscovery {

    const val MULTICAST_ADDRESS = "239.255.255.251"
    const val PORT = 37810
    private const val BROADCAST = "255.255.255.255"
    private const val HEADER_SIZE = 32
    private const val PROBE_BODY = """{"method":"DHDiscover.search","params":{"mac":"","uni":1}}"""

    fun probePacket(): ByteArray {
        val payload = PROBE_BODY.toByteArray(Charsets.UTF_8)
        val buffer = ByteBuffer.allocate(HEADER_SIZE + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(HEADER_SIZE)
        buffer.put("DHIP".toByteArray(Charsets.US_ASCII))
        buffer.putLong(0L)
        buffer.putLong(payload.size.toLong())
        buffer.putLong(payload.size.toLong())
        buffer.put(payload)
        return buffer.array()
    }

    fun scan(iface: LocalInterface, timeoutMs: Long, emit: (Device) -> Unit) {
        UdpProbe(iface).use { probe ->
            val packet = probePacket()
            probe.send(packet, MULTICAST_ADDRESS, PORT)
            probe.send(packet, BROADCAST, PORT)
            probe.receive(timeoutMs) { bytes, sender ->
                parse(bytes, sender)?.let(emit)
            }
        }
    }

    fun parse(payload: ByteArray, sender: InetAddress): Device? =
        runCatching { parse(String(payload, Charsets.UTF_8), sender) }.getOrNull()

    fun parse(text: String, sender: InetAddress? = null): Device? {
        val start = text.indexOf('{')
        if (start < 0) return null
        val json = text.substring(start).trimEnd('\u0000')
        if (!json.contains("deviceInfo", ignoreCase = true) && !json.contains("IPv4Address", ignoreCase = true)) return null

        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return null
        val params = root.objectOrNull("params") ?: return null
        val info = params.objectOrNull("deviceInfo") ?: params

        val ipv4 = info.objectOrNull("IPv4Address")
        val ip = ipv4?.string("IPAddress") ?: sender?.hostAddress ?: return null
        if (!com.yitiaoshi.core.util.Ip.isValid(ip)) return null

        val httpPort = info.string("HttpPort")?.toIntOrNull() ?: 80
        val sdkPort = info.string("Port")?.toIntOrNull() ?: 37777

        return Device(
            ip = ip,
            vendor = Vendor.DAHUA,
            name = info.string("MachineName").orEmpty(),
            model = info.string("DeviceType").orEmpty(),
            firmware = info.string("Version").orEmpty(),
            serial = info.string("SerialNo").orEmpty(),
            httpPort = httpPort,
            sdkPort = sdkPort,
            network = ipv4?.let {
                NetworkConfig(
                    dhcp = it.boolean("DhcpEnable") ?: false,
                    ip = ip,
                    netmask = it.string("SubnetMask") ?: "255.255.255.0",
                    gateway = it.string("DefaultGateway").orEmpty(),
                )
            },
            onvifXAddr = "http://$ip/onvif/device_service",
            sources = setOf(DiscoveryProtocol.DAHUA_DHIP),
            extra = buildMap {
                info.string("DeviceClass")?.let { put("DeviceClass", it) }
                info.string("Vendor")?.let { put("Vendor", it) }
                params.string("mac")?.let { put("MAC", it) }
            },
        )
    }

    private fun JsonObject.string(name: String): String? =
        get(name)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }

    private fun JsonObject.boolean(name: String): Boolean? =
        get(name)?.takeIf { it.isJsonPrimitive }?.asBoolean

    private fun JsonObject.objectOrNull(name: String): JsonObject? =
        get(name)?.takeIf { it.isJsonObject }?.asJsonObject
}
