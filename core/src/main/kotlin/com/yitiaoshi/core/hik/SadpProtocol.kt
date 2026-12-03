package com.yitiaoshi.core.hik

import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.DiscoveryProtocol
import com.yitiaoshi.core.model.NetworkConfig
import com.yitiaoshi.core.model.Vendor
import com.yitiaoshi.core.net.LocalInterface
import com.yitiaoshi.core.net.UdpProbe
import com.yitiaoshi.core.util.Mac
import com.yitiaoshi.core.util.Xml
import com.yitiaoshi.core.util.Xml.childTextAny
import com.yitiaoshi.core.util.Xml.descendants
import java.net.InetAddress
import java.util.UUID

/** 海康 SADP（Search Active Devices Protocol）报文构造与解析。 */
object SadpProtocol {

    const val MULTICAST_ADDRESS = "239.255.255.250"
    const val PORT = 37020
    private const val BROADCAST = "255.255.255.255"

    fun inquiryXml(): String =
        """<?xml version="1.0" encoding="utf-8"?><Probe><Uuid>${uuid()}</Uuid><Types>inquiry</Types></Probe>"""

    /** 部分固件只认 inquiry_v32，跨网段单播时两个都发。 */
    fun inquiryV32Xml(): String =
        """<?xml version="1.0" encoding="utf-8"?><Probe><Uuid>${uuid()}</Uuid><Types>inquiry_v32</Types></Probe>"""

    fun updateXml(
        mac: String,
        password: String,
        ip: String,
        netmask: String,
        gateway: String,
        dhcp: Boolean,
        commandPort: Int = 8000,
    ): String = """<?xml version="1.0" encoding="utf-8"?><Probe><Uuid>${uuid()}</Uuid><Types>update</Types><PWErrorParse>true</PWErrorParse><MAC>${esc(mac)}</MAC><Password>${esc(password)}</Password><IPv4Address>${esc(ip)}</IPv4Address><CommandPort>$commandPort</CommandPort><IPv4SubnetMask>${esc(netmask)}</IPv4SubnetMask><IPv4Gateway>${esc(gateway)}</IPv4Gateway><DHCP>$dhcp</DHCP></Probe>"""

    fun activateXml(mac: String, password: String): String =
        """<?xml version="1.0" encoding="utf-8"?><Probe><Uuid>${uuid()}</Uuid><MAC>${esc(mac)}</MAC><Types>activate</Types><Password>${esc(password)}</Password></Probe>"""

    fun rebootXml(mac: String, password: String): String =
        """<?xml version="1.0" encoding="utf-8"?><Probe><Uuid>${uuid()}</Uuid><MAC>${esc(mac)}</MAC><Types>reboot</Types><Password>${esc(password)}</Password></Probe>"""

    fun send(probe: UdpProbe, xml: String) {
        val payload = xml.toByteArray(Charsets.UTF_8)
        probe.send(payload, MULTICAST_ADDRESS, PORT)
        probe.send(payload, BROADCAST, PORT)
    }

    fun scan(iface: LocalInterface, timeoutMs: Long, emit: (Device) -> Unit) {
        UdpProbe(iface).use { probe ->
            send(probe, inquiryXml())
            probe.receive(timeoutMs) { bytes, sender ->
                parseDevice(bytes, sender)?.let(emit)
            }
        }
    }

    /**
     * 跨网段单播探测：海康官方 SADP 工具支持输入目标 IP，
     * 但不同固件是否响应不一致，所以同时发 inquiry 和 inquiry_v32。
     */
    fun scanUnicast(
        iface: LocalInterface,
        targets: List<String>,
        timeoutMs: Long,
        emit: (Device) -> Unit,
    ) {
        UdpProbe(iface).use { probe ->
            val probes = listOf(inquiryXml(), inquiryV32Xml()).map { it.toByteArray(Charsets.UTF_8) }
            targets.forEach { ip ->
                probes.forEach { payload -> probe.send(payload, ip, PORT) }
            }
            probe.receive(timeoutMs) { bytes, sender ->
                parseDevice(bytes, sender)?.let(emit)
            }
        }
    }

    fun parseDevice(payload: ByteArray, sender: InetAddress): Device? =
        runCatching { parseDevice(String(payload, Charsets.UTF_8), sender) }.getOrNull()

    fun parseDevice(text: String, sender: InetAddress? = null): Device? {
        val root = Xml.parse(text)?.documentElement ?: return null
        if (!root.localName.equals("ProbeMatch", true) && !root.nodeName.endsWith("ProbeMatch", true)) return null

        val ip = root.childTextAny("IPv4Address") ?: sender?.hostAddress ?: return null
        if (!com.yitiaoshi.core.util.Ip.isValid(ip)) return null

        val mac = Mac.normalize(root.childTextAny("MAC", "Mac").orEmpty())
        val activated = root.childTextAny("Activated")?.toBooleanStrictOrNull()
        val httpPort = root.childTextAny("HttpPort")?.toIntOrNull() ?: 80
        val sdkPort = root.childTextAny("Port", "SDKPort", "CommandPort")?.toIntOrNull() ?: 8000

        val netmask = root.childTextAny("IPv4SubnetMask").orEmpty()
        val gateway = root.childTextAny("IPv4Gateway").orEmpty()
        val dhcp = root.childTextAny("DHCP")?.toBooleanStrictOrNull() ?: false

        return Device(
            ip = ip,
            vendor = Vendor.HIKVISION,
            mac = mac,
            name = root.childTextAny("DeviceDescription", "DeviceName").orEmpty(),
            model = root.childTextAny("DeviceType", "DeviceModel").orEmpty(),
            firmware = root.childTextAny("FirmwareVersion", "SoftwareVersion", "DSPVersion").orEmpty(),
            serial = root.childTextAny("DeviceSN", "SerialNO", "SerialNo").orEmpty(),
            httpPort = httpPort,
            sdkPort = sdkPort,
            activated = activated,
            network = NetworkConfig(
                dhcp = dhcp,
                ip = ip,
                netmask = netmask.ifBlank { "255.255.255.0" },
                gateway = gateway,
            ),
            onvifXAddr = if (httpPort > 0) "http://$ip/onvif/device_service" else null,
            sources = setOf(DiscoveryProtocol.SADP),
            extra = buildMap {
                put("DeviceFactory", root.childTextAny("DeviceFactory").orEmpty())
                root.childTextAny("Encrypt")?.let { put("Encrypt", it) }
                root.childTextAny("DSPVersion")?.let { put("DSPVersion", it) }
                root.childTextAny("BootTime")?.let { put("BootTime", it) }
                root.childTextAny("PasswordResetAbility")?.let { put("PasswordResetAbility", it) }
            }.filterValues { it.isNotBlank() },
        )
    }

    fun parseResult(text: String): SadpResult? {
        val doc = Xml.parse(text) ?: return null
        val result = doc.descendants("Result").firstOrNull()?.textContent?.trim()
            ?: doc.descendants("Status").firstOrNull()?.textContent?.trim()
            ?: return null
        val success = result.equals("success", true) || result.equals("ok", true)
        return SadpResult(success, result, messageFor(result))
    }

    private fun messageFor(result: String): String = when (result.lowercase()) {
        "success", "ok" -> "操作成功"
        "denied" -> "设备拒绝：密码错误或权限不足"
        "failure" -> "操作失败，设备未接受该参数"
        "riskpassword" -> "密码强度不足，请使用更复杂的密码"
        "notsupport" -> "设备固件不支持该操作"
        else -> result
    }

    private fun uuid(): String = UUID.randomUUID().toString().uppercase()

    private fun esc(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}

data class SadpResult(
    val success: Boolean,
    val code: String,
    val message: String,
)
