package com.yitiaoshi.core.onvif

import com.yitiaoshi.core.util.Ip
import com.yitiaoshi.core.util.Xml
import com.yitiaoshi.core.util.Xml.attr
import com.yitiaoshi.core.util.Xml.child
import com.yitiaoshi.core.util.Xml.childText
import com.yitiaoshi.core.util.Xml.descendants
import org.w3c.dom.Document

/** ONVIF 响应解析。单独抽出来方便在 JVM 上做单测。 */
object OnvifParser {

    fun parseDeviceInfo(doc: Document): OnvifDeviceInfo {
        val response = doc.descendants("GetDeviceInformationResponse").firstOrNull()
            ?: throw OnvifException(-1, "设备未返回 GetDeviceInformationResponse")
        return OnvifDeviceInfo(
            manufacturer = response.childText("Manufacturer").orEmpty(),
            model = response.childText("Model").orEmpty(),
            firmwareVersion = response.childText("FirmwareVersion").orEmpty(),
            serialNumber = response.childText("SerialNumber").orEmpty(),
            hardwareId = response.childText("HardwareId").orEmpty(),
        )
    }

    fun parseNetworkInterfaces(doc: Document): List<OnvifNetworkInterface> =
        doc.descendants("NetworkInterfaces").mapNotNull { element ->
            val ipv4 = element.child("IPv4") ?: return@mapNotNull null
            val config = ipv4.child("Config")
            val manual = config?.child("Manual")
            val prefix = manual?.childText("PrefixLength")?.toIntOrNull()
                ?: ipv4.childText("PrefixLength")?.toIntOrNull()
                ?: 24
            OnvifNetworkInterface(
                token = element.attr("token").orEmpty(),
                name = element.child("Info")?.childText("Name").orEmpty(),
                hwAddress = element.child("Info")?.childText("HwAddress").orEmpty(),
                enabled = element.childText("Enabled")?.toBooleanStrictOrNull() ?: true,
                dhcp = config?.childText("DHCP")?.toBooleanStrictOrNull() ?: false,
                ip = manual?.childText("Address")
                    ?: ipv4.childText("Address").orEmpty(),
                prefixLength = prefix,
            )
        }

    fun parseProfiles(doc: Document): List<OnvifProfile> =
        doc.descendants("Profiles").map { profile ->
            val encoder = profile.child("VideoEncoderConfiguration")
            val resolution = encoder?.child("Resolution")
            val rateControl = encoder?.child("RateControl")
            OnvifProfile(
                token = profile.attr("token").orEmpty(),
                name = profile.childText("Name").orEmpty(),
                encoding = encoder?.childText("Encoding").orEmpty(),
                width = resolution?.childText("Width")?.toIntOrNull() ?: 0,
                height = resolution?.childText("Height")?.toIntOrNull() ?: 0,
                fps = rateControl?.childText("FrameRateLimit")?.toIntOrNull() ?: 0,
                bitrateKbps = rateControl?.childText("BitrateLimit")?.toIntOrNull() ?: 0,
            )
        }.filter { it.token.isNotBlank() }

    fun parseStreamUri(doc: Document): String? =
        doc.descendants("GetStreamUriResponse").firstOrNull()
            ?.child("MediaUri")?.childText("Uri")
            ?.takeIf { it.isNotBlank() }

    fun parseSnapshotUri(doc: Document): String? =
        doc.descendants("GetSnapshotUriResponse").firstOrNull()
            ?.child("MediaUri")?.childText("Uri")
            ?.takeIf { it.isNotBlank() }

    /** GetServices 响应里找 PTZ 服务的 XAddr。 */
    fun parsePtzServiceXAddr(doc: Document): String? =
        doc.descendants("Service").firstOrNull { service ->
            service.childText("Namespace")?.contains("ver20/ptz", ignoreCase = true) == true
        }?.childText("XAddr")?.takeIf { it.isNotBlank() }

    /** GetCapabilities 响应里的 PTZ XAddr。 */
    fun parsePtzCapabilitiesXAddr(doc: Document): String? =
        doc.descendants("Capabilities").firstOrNull()
            ?.child("PTZ")?.childText("XAddr")
            ?.takeIf { it.isNotBlank() }

    /**
     * GetNodes 响应 -> 云台能力。
     * 通过 SupportedPTZSpaces 里的 URI 判断连续/相对/绝对移动和变倍。
     */
    fun parsePtzNodes(doc: Document, fallbackXAddr: String?): OnvifPtzInfo {
        val nodes = doc.descendants("PTZNode")
        if (nodes.isEmpty()) {
            return OnvifPtzInfo(supported = true, xaddr = fallbackXAddr, continuous = true)
        }

        var continuous = false
        var relative = false
        var absolute = false
        var zoom = false
        var home = false

        nodes.forEach { node ->
            val uris = node.descendants("URI").mapNotNull { it.textContent?.trim() }.filter { it.isNotEmpty() }
            uris.forEach { uri ->
                val upper = uri.uppercase()
                if (upper.contains("VELOCITY")) continuous = true
                if (upper.contains("TRANSLATION")) relative = true
                if (upper.contains("POSITION")) absolute = true
                if (upper.contains("ZOOM")) zoom = true
            }
            if (node.childText("HomeSupported")?.toBooleanStrictOrNull() == true) home = true
        }

        // 有些设备不返回 spaces，至少给连续移动
        if (!continuous && !relative && !absolute) continuous = true

        return OnvifPtzInfo(
            supported = true,
            xaddr = fallbackXAddr,
            continuous = continuous,
            relative = relative,
            absolute = absolute,
            zoom = zoom,
            home = home,
        )
    }

    fun parsePresets(doc: Document): List<OnvifPreset> =
        doc.descendants("Preset").mapNotNull { preset ->
            val token = preset.attr("token")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            OnvifPreset(token = token, name = preset.childText("Name").orEmpty())
        }

    fun parseFault(doc: Document): String? {
        val fault = doc.descendants("Fault").firstOrNull() ?: return null
        val code = fault.descendants("Value").firstOrNull()?.textContent?.trim()
        val reason = fault.descendants("Text").firstOrNull()?.textContent?.trim()
        return listOfNotNull(code, reason).joinToString(": ").ifBlank { "ONVIF 调用失败" }
    }

    /** 掩码 -> 前缀，供 UI 校验时复用。 */
    fun prefixLength(netmask: String): Int? = Ip.prefixLength(netmask)

    /** 把一段 XML 直接解析成 Document，测试和调试用。 */
    fun parse(xml: String): Document? = Xml.parse(xml)
}
