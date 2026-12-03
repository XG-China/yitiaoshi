package com.yitiaoshi.core.rtsp

import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.Vendor
import java.net.URI
import java.net.URLEncoder

/** RTSP 地址构造。 */
object Rtsp {

    /** 未从 ONVIF 取到码流地址时，按厂商默认规则拼一个。 */
    fun defaultUri(device: Device): String? = when (device.vendor) {
        Vendor.HIKVISION -> "rtsp://${device.ip}:${device.rtspPort}/Streaming/Channels/101"
        Vendor.DAHUA -> "rtsp://${device.ip}:${device.rtspPort}/cam/realmonitor?channel=1&subtype=0"
        Vendor.TPLINK -> "rtsp://${device.ip}:${device.rtspPort}/stream1"
        else -> null
    }

    /** TP-LINK 子码流（Tapo / VIGI 都是 /stream2）。 */
    fun subStreamUri(device: Device): String? = when (device.vendor) {
        Vendor.TPLINK -> "rtsp://${device.ip}:${device.rtspPort}/stream2"
        else -> null
    }

    /** 把用户名密码塞进 RTSP URL（设备通常要求 URL 内联认证）。 */
    fun withCredentials(uri: String, username: String, password: String): String {
        if (username.isBlank()) return uri
        val parsed = runCatching { URI(uri) }.getOrNull() ?: return uri
        if (parsed.userInfo != null) return uri
        val host = parsed.host ?: return uri
        if (!parsed.scheme.equals("rtsp", true) && !parsed.scheme.equals("rtsps", true)) return uri

        val authority = buildString {
            append(encode(username))
            if (password.isNotEmpty()) append(':').append(encode(password))
            append('@').append(host)
            if (parsed.port > 0) append(':').append(parsed.port)
        }
        return buildString {
            append(parsed.scheme).append("://").append(authority)
            append(parsed.rawPath.orEmpty())
            parsed.rawQuery?.let { append('?').append(it) }
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
