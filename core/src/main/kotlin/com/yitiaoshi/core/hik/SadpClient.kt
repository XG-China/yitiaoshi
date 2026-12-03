package com.yitiaoshi.core.hik

import com.yitiaoshi.core.net.LocalInterface
import com.yitiaoshi.core.net.UdpProbe
import com.yitiaoshi.core.util.Mac
import com.yitiaoshi.core.util.Xml.childTextAny

/**
 * 通过 SADP 对海康设备下发指令。
 *
 * 组播/广播只能覆盖同网段；跨网段时额外向设备 IP 发一份单播（部分固件支持）。
 *
 * 注意：SADP 的 Password 字段不同固件要求不同（明文 / RSA 加密），
 * 这里按公开实现发送明文，设备返回 denied 时在 UI 上提示用户。
 */
class SadpClient(
    private val iface: LocalInterface,
    private val timeoutMs: Long = 5000,
) {

    fun updateNetwork(
        mac: String,
        password: String,
        ip: String,
        netmask: String,
        gateway: String,
        dhcp: Boolean,
        commandPort: Int = 8000,
        targetIp: String = "",
    ): SadpResult = send(
        SadpProtocol.updateXml(mac, password, ip, netmask, gateway, dhcp, commandPort),
        mac,
        targetIp,
    )

    fun activate(mac: String, password: String, targetIp: String = ""): SadpResult =
        send(SadpProtocol.activateXml(mac, password), mac, targetIp)

    fun reboot(mac: String, password: String, targetIp: String = ""): SadpResult =
        send(SadpProtocol.rebootXml(mac, password), mac, targetIp)

    private fun send(xml: String, targetMac: String, targetIp: String): SadpResult {
        UdpProbe(iface).use { probe ->
            val payload = xml.toByteArray(Charsets.UTF_8)
            repeat(2) {
                SadpProtocol.send(probe, xml)
                // 跨网段：组播/广播到不了，补一发单播
                if (targetIp.isNotBlank()) probe.send(payload, targetIp, SadpProtocol.PORT)
                runCatching { Thread.sleep(60) }
            }
            var result: SadpResult? = null
            probe.receive(timeoutMs) { bytes, _ ->
                val text = String(bytes, Charsets.UTF_8)
                val mac = parseMac(text)
                if (mac.isNotBlank() && Mac.compact(mac) != Mac.compact(targetMac)) return@receive
                SadpProtocol.parseResult(text)?.let { result = it }
            }
            return result ?: SadpResult(false, "timeout", "设备无响应，请检查网络、密码或设备是否已切换 IP")
        }
    }

    private fun parseMac(text: String): String {
        val doc = com.yitiaoshi.core.util.Xml.parse(text) ?: return ""
        val root = doc.documentElement ?: return ""
        return root.childTextAny("MAC", "Mac").orEmpty()
    }
}
