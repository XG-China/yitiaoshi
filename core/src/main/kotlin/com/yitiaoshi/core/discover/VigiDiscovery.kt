package com.yitiaoshi.core.discover

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.DiscoveryProtocol
import com.yitiaoshi.core.model.NetworkConfig
import com.yitiaoshi.core.model.Vendor
import com.yitiaoshi.core.net.LocalInterface
import com.yitiaoshi.core.net.UdpProbe
import com.yitiaoshi.core.util.Ip
import com.yitiaoshi.core.util.Mac
import java.net.Inet4Address
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.zip.CRC32

/**
 * VIGI OpenAPI Discovery Protocol（ODP）。
 *
 * 文档只给了报文头，没有请求示例，所以这里同时试多种组合：
 *  - 大端 / 小端
 *  - checksum 用文档里的 MAGIC 0x77805D05
 *  - checksum 用 CRC32
 *
 * 只要收到带 JSON 的回复就能识别。即使固件不响应，也只是白发几个 UDP 包。
 */
object VigiDiscovery {

    const val PORT_PRIMARY = 23001
    const val PORT_LEGACY = 5001
    private const val MAGIC = 0x77805D05.toInt()
    private val PORTS = intArrayOf(PORT_PRIMARY, PORT_LEGACY)

    fun scan(iface: LocalInterface, timeoutMs: Long, emit: (Device) -> Unit) {
        send(iface, timeoutMs, FLAG_BROADCAST, emit) { "255.255.255.255" to directedBroadcast(iface.address) }
    }

    /** 跨网段：对每个目标 IP 发单播 ODP。 */
    fun scanUnicast(
        iface: LocalInterface,
        targets: List<String>,
        timeoutMs: Long,
        emit: (Device) -> Unit,
    ) {
        if (targets.isEmpty()) return
        UdpProbe(iface).use { probe ->
            val packets = buildRequests(Random().nextInt(), FLAG_UNICAST)
            targets.forEach { ip ->
                PORTS.forEach { port ->
                    packets.forEach { payload -> probe.send(payload, ip, port) }
                }
            }
            probe.receive(timeoutMs) { bytes, _ ->
                parse(bytes)?.let(emit)
            }
        }
    }

    private fun send(
        iface: LocalInterface,
        timeoutMs: Long,
        flags: Int,
        emit: (Device) -> Unit,
        destinations: () -> Pair<String, String>,
    ) {
        UdpProbe(iface).use { probe ->
            val (broadcast, directed) = destinations()
            val hosts = listOf(broadcast, directed).distinct()
            val packets = buildRequests(Random().nextInt(), flags)

            for (host in hosts) {
                for (port in PORTS) {
                    packets.forEach { payload -> probe.send(payload, host, port) }
                }
            }

            probe.receive(timeoutMs) { bytes, _ ->
                parse(bytes)?.let(emit)
            }
        }
    }

    fun parse(payload: ByteArray): Device? {
        val text = String(payload, Charsets.UTF_8)
        val start = text.indexOf('{')
        if (start < 0) return null

        val json = runCatching {
            JsonParser.parseString(text.substring(start).trimEnd('\u0000')).asJsonObject
        }.getOrNull() ?: return null

        if (json.intOrNull("error_code")?.let { it != 0 } == true) return null
        val result = json.get("result")?.takeIf { it.isJsonObject }?.asJsonObject ?: return null

        val ip = result.string("ip") ?: return null
        if (!Ip.isValid(ip)) return null

        val model = result.string("device_model").orEmpty()
        val openApiPort = result.intOrNull("openapi_port") ?: 20443
        if (model.isBlank() && openApiPort <= 0) return null

        val factoryDefault = result.booleanOrNull("factory_default")

        return Device(
            ip = ip,
            vendor = Vendor.TPLINK,
            name = result.string("device_name").orEmpty(),
            model = model,
            mac = Mac.normalize(result.string("mac").orEmpty()),
            httpPort = 443,
            activated = if (factoryDefault == true) false else null,
            network = NetworkConfig(ip = ip, netmask = "255.255.255.0"),
            openApiPort = openApiPort,
            sources = setOf(DiscoveryProtocol.VIGI_ODP),
            extra = buildMap {
                result.string("device_type")?.let { put("DeviceType", it) }
                result.string("openapi_version")?.let { put("OpenAPI", it) }
                factoryDefault?.let { put("FactoryDefault", it.toString()) }
            },
        )
    }

    internal fun buildRequests(serial: Int, flags: Int = FLAG_BROADCAST): List<ByteArray> {
        val requests = ArrayList<ByteArray>(4)
        for (order in listOf(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN)) {
            requests += header(order, flags, MAGIC, serial)
            requests += header(order, flags, 0, serial).let { base ->
                val crc = CRC32().apply { update(base, 0, 12) }.value.toInt()
                header(order, flags, crc, serial)
            }
        }
        return requests
    }

    private fun header(order: ByteOrder, flags: Int, checksum: Int, serial: Int): ByteArray {
        val buffer = ByteBuffer.allocate(HEADER_SIZE).order(order)
        buffer.put(0x01)              // version
        buffer.put(0x00)              // reserved
        buffer.put(flags.toByte())    // flags
        buffer.put(0x01)              // result: OK
        buffer.putShort(1)            // operation code
        buffer.putShort(0)            // payload length
        buffer.putInt(serial)
        buffer.putInt(checksum)
        return buffer.array()
    }

    private fun directedBroadcast(address: Inet4Address): String {
        val value = Ip.toLong(address.hostAddress ?: return "255.255.255.255")
            ?: return "255.255.255.255"
        return Ip.fromLong((value and 0xFFFFFF00L) or 0xFFL)
    }

    private fun JsonObject.string(name: String): String? =
        get(name)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asString }.getOrNull() }
            ?.takeIf { it.isNotBlank() }

    private fun JsonObject.intOrNull(name: String): Int? =
        get(name)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() }

    private fun JsonObject.booleanOrNull(name: String): Boolean? =
        get(name)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asBoolean }.getOrNull() }

    private const val HEADER_SIZE = 16
    private const val FLAG_BROADCAST = 0x22
    private const val FLAG_UNICAST = 0x12
}
