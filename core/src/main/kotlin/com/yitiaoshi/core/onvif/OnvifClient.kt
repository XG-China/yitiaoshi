package com.yitiaoshi.core.onvif

import com.yitiaoshi.core.net.HttpDigest
import com.yitiaoshi.core.util.Xml
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.UUID

/**
 * 最小可用的 ONVIF 客户端：设备信息、网络配置、码流地址、PTZ。
 *
 * 认证策略：优先 WS-Security UsernameToken（海康 / 大华 / 宇视都支持），
 * 遇到 401 再尝试 HTTP Digest。
 */
class OnvifClient(
    xaddr: String,
    private val username: String = "",
    private val password: String = "",
    private val connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
    private val readTimeoutMs: Int = READ_TIMEOUT_MS,
) {

    private val endpoint: URL = URL(normalizeEndpoint(xaddr))

    fun getDeviceInformation(): OnvifDeviceInfo =
        OnvifParser.parseDeviceInfo(post(ACTION_DEVICE_INFO, "<tds:GetDeviceInformation/>"))

    fun getNetworkInterfaces(): List<OnvifNetworkInterface> =
        OnvifParser.parseNetworkInterfaces(post(ACTION_NETWORK_INTERFACES, "<tds:GetNetworkInterfaces/>"))

    fun getProfiles(): List<OnvifProfile> =
        OnvifParser.parseProfiles(post(ACTION_GET_PROFILES, "<trt:GetProfiles/>"))

    fun getStreamUri(profileToken: String): String {
        val body = """
            <trt:GetStreamUri>
              <trt:StreamSetup>
                <tt:Stream>RTP-Unicast</tt:Stream>
                <tt:Transport><tt:Protocol>RTSP</tt:Protocol></tt:Transport>
              </trt:StreamSetup>
              <trt:ProfileToken>$profileToken</trt:ProfileToken>
            </trt:GetStreamUri>""".trimIndent()
        return OnvifParser.parseStreamUri(post(ACTION_GET_STREAM_URI, body))
            ?: throw OnvifException(-1, "设备未返回 RTSP 地址")
    }

    fun getSnapshotUri(profileToken: String): String? {
        val body = """
            <trt:GetSnapshotUri>
              <trt:ProfileToken>$profileToken</trt:ProfileToken>
            </trt:GetSnapshotUri>""".trimIndent()
        return OnvifParser.parseSnapshotUri(post(ACTION_GET_SNAPSHOT_URI, body))
    }

    /** 设备重启。成功后设备会短暂离线。 */
    fun systemReboot() {
        post(ACTION_SYSTEM_REBOOT, "<tds:SystemReboot/>")
    }

    /** 用手机当前 UTC 时间校准设备时间。 */
    fun setSystemDateAndTime(instant: Instant = Instant.now()) {
        val time = instant.atZone(ZoneOffset.UTC)
        val body = """
            <tds:SetSystemDateAndTime>
              <tds:DateTimeType>Manual</tds:DateTimeType>
              <tds:DaylightSavings>false</tds:DaylightSavings>
              <tds:UTCDateTime>
                <tt:Time>
                  <tt:Hour>${time.hour}</tt:Hour>
                  <tt:Minute>${time.minute}</tt:Minute>
                  <tt:Second>${time.second}</tt:Second>
                </tt:Time>
                <tt:Date>
                  <tt:Year>${time.year}</tt:Year>
                  <tt:Month>${time.monthValue}</tt:Month>
                  <tt:Day>${time.dayOfMonth}</tt:Day>
                </tt:Date>
              </tds:UTCDateTime>
            </tds:SetSystemDateAndTime>""".trimIndent()
        post(ACTION_SET_SYSTEM_DATE_TIME, body)
    }

    /**
     * 查询云台能力：先找 PTZ 服务地址，再用 GetNodes 看支持的空间。
     * 返回的 xaddr 用于后续 ContinuousMove / 预置位调用。
     */
    fun getPtzInfo(): OnvifPtzInfo {
        val xaddr = findPtzXAddr() ?: return OnvifPtzInfo(supported = false)
        return runCatching {
            val ptzClient = OnvifClient(
                xaddr = xaddr,
                username = username,
                password = password,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs,
            )
            val doc = ptzClient.post(ACTION_PTZ_GET_NODES, "<tptz:GetNodes/>")
            OnvifParser.parsePtzNodes(doc, xaddr)
        }.getOrElse {
            // 服务存在但 GetNodes 不可用，按支持连续移动处理
            OnvifPtzInfo(supported = true, xaddr = xaddr, continuous = true)
        }
    }

    private fun findPtzXAddr(): String? {
        val fromServices = runCatching {
            post(
                ACTION_GET_SERVICES,
                "<tds:GetServices><tds:IncludeCapability>false</tds:IncludeCapability></tds:GetServices>",
            )
        }.getOrNull()?.let(OnvifParser::parsePtzServiceXAddr)
        if (fromServices != null) return fromServices

        return runCatching {
            post(ACTION_GET_CAPABILITIES, "<tds:GetCapabilities/>")
        }.getOrNull()?.let(OnvifParser::parsePtzCapabilitiesXAddr)
    }

    fun getPresets(profileToken: String): List<OnvifPreset> {
        val body = """
            <tptz:GetPresets>
              <tptz:ProfileToken>${escape(profileToken)}</tptz:ProfileToken>
            </tptz:GetPresets>""".trimIndent()
        return OnvifParser.parsePresets(post(ACTION_PTZ_GET_PRESETS, body))
    }

    fun gotoPreset(profileToken: String, presetToken: String) {
        val body = """
            <tptz:GotoPreset>
              <tptz:ProfileToken>${escape(profileToken)}</tptz:ProfileToken>
              <tptz:PresetToken>${escape(presetToken)}</tptz:PresetToken>
            </tptz:GotoPreset>""".trimIndent()
        post(ACTION_PTZ_GOTO_PRESET, body)
    }

    fun gotoHome(profileToken: String) {
        val body = """
            <tptz:GotoHome>
              <tptz:ProfileToken>${escape(profileToken)}</tptz:ProfileToken>
            </tptz:GotoHome>""".trimIndent()
        post(ACTION_PTZ_GOTO_HOME, body)
    }

    fun setNetworkInterface(
        token: String,
        ip: String,
        prefixLength: Int,
        dhcp: Boolean,
    ) {
        val manual = if (dhcp) "" else """
            <tt:Manual>
              <tt:Address>$ip</tt:Address>
              <tt:PrefixLength>$prefixLength</tt:PrefixLength>
            </tt:Manual>"""
        val body = """
            <tds:SetNetworkInterfaces>
              <tds:InterfaceToken>$token</tds:InterfaceToken>
              <tds:NetworkInterface>
                <tt:Enabled>true</tt:Enabled>
                <tt:IPv4>
                  <tt:Enabled>true</tt:Enabled>
                  <tt:Config>
                    <tt:DHCP>$dhcp</tt:DHCP>$manual
                  </tt:Config>
                </tt:IPv4>
              </tds:NetworkInterface>
            </tds:SetNetworkInterfaces>""".trimIndent()
        post(ACTION_SET_NETWORK_INTERFACES, body)
    }

    fun continuousMove(
        profileToken: String,
        panTiltX: Float,
        panTiltY: Float,
        zoom: Float = 0f,
        includeZoom: Boolean = true,
    ) {
        val zoomXml = if (includeZoom) """<tt:Zoom x="$zoom"/>""" else ""
        val body = """
            <tptz:ContinuousMove>
              <tptz:ProfileToken>$profileToken</tptz:ProfileToken>
              <tptz:Velocity>
                <tt:PanTilt x="$panTiltX" y="$panTiltY"/>$zoomXml
              </tptz:Velocity>
            </tptz:ContinuousMove>""".trimIndent()
        post(ACTION_PTZ_CONTINUOUS, body)
    }

    fun stopPtz(profileToken: String) {
        val body = """
            <tptz:Stop>
              <tptz:ProfileToken>$profileToken</tptz:ProfileToken>
              <tptz:PanTilt>true</tptz:PanTilt>
              <tptz:Zoom>true</tptz:Zoom>
            </tptz:Stop>""".trimIndent()
        post(ACTION_PTZ_STOP, body)
    }

    // ---------------------------------------------------------------- 传输

    private data class Response(val code: Int, val body: String)

    private fun post(action: String, body: String): org.w3c.dom.Document {
        val xml = envelope(action, body)
        var connection = open(action)
        var response = execute(connection, xml)
        connection.disconnect()

        if (response.code == HttpURLConnection.HTTP_UNAUTHORIZED && username.isNotBlank()) {
            connection = open(action)
            if (HttpDigest.applyChallenge(connection, username, password, "POST")) {
                response = execute(connection, xml)
            }
            connection.disconnect()
        }

        val document = Xml.parse(response.body)
        if (response.code !in 200..299) {
            val fault = document?.let { OnvifParser.parseFault(it) }
            val message = fault ?: if (response.code == -1) {
                "连接失败：${response.body.take(120).ifBlank { "无响应" }}"
            } else {
                "HTTP ${response.code}"
            }
            throw OnvifException(response.code, message)
        }
        if (document == null) throw OnvifException(response.code, "响应不是合法 XML")
        OnvifParser.parseFault(document)?.let { throw OnvifException(response.code, it) }
        return document
    }

    private fun open(action: String): HttpURLConnection =
        (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doOutput = true
            useCaches = false
            setRequestProperty("Content-Type", "application/soap+xml; charset=utf-8; action=\"$action\"")
            setRequestProperty("SOAPAction", "\"$action\"")
            setRequestProperty("Accept-Encoding", "identity")
        }

    private fun execute(connection: HttpURLConnection, body: String): Response = try {
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        Response(code, text)
    } catch (t: Throwable) {
        Response(-1, t.message.orEmpty())
    }

    private fun envelope(action: String, body: String): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?>""")
        append("""<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"""")
        append(""" xmlns:tds="http://www.onvif.org/ver10/device/wsdl"""")
        append(""" xmlns:tt="http://www.onvif.org/ver10/schema"""")
        append(""" xmlns:trt="http://www.onvif.org/ver10/media/wsdl"""")
        append(""" xmlns:tptz="http://www.onvif.org/ver20/ptz/wsdl">""")
        append("<s:Header>")
        append(securityHeader())
        append("<a:Action xmlns:a=\"http://schemas.xmlsoap.org/ws/2004/08/addressing\" s:mustUnderstand=\"1\">$action</a:Action>")
        append("</s:Header>")
        append("<s:Body>").append(body).append("</s:Body>")
        append("</s:Envelope>")
    }

    private fun securityHeader(): String {
        if (username.isBlank()) return ""
        val nonce = ByteArray(16).also { RANDOM.nextBytes(it) }
        val created = CREATED_FORMAT.format(Instant.now())
        val digest = sha1(nonce + created.toByteArray(Charsets.UTF_8) + password.toByteArray(Charsets.UTF_8))
        return buildString {
            append("""<Security s:mustUnderstand="1" xmlns="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd">""")
            append("<UsernameToken>")
            append("<Username>").append(escape(username)).append("</Username>")
            append("""<Password Type="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest">""")
            append(Base64.getEncoder().encodeToString(digest)).append("</Password>")
            append("""<Nonce EncodingType="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary">""")
            append(Base64.getEncoder().encodeToString(nonce)).append("</Nonce>")
            append("<Created>").append(created).append("</Created>")
            append("</UsernameToken>")
            append("</Security>")
        }
    }

    private fun sha1(value: ByteArray): ByteArray = MessageDigest.getInstance("SHA-1").digest(value)

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    companion object {
        private const val CONNECT_TIMEOUT_MS = 4_000
        private const val READ_TIMEOUT_MS = 8_000
        private val RANDOM = SecureRandom()

        private val CREATED_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

        private const val ACTION_DEVICE_INFO = "http://www.onvif.org/ver10/device/wsdl/GetDeviceInformation"
        private const val ACTION_NETWORK_INTERFACES = "http://www.onvif.org/ver10/device/wsdl/GetNetworkInterfaces"
        private const val ACTION_SET_NETWORK_INTERFACES = "http://www.onvif.org/ver10/device/wsdl/SetNetworkInterfaces"
        private const val ACTION_GET_PROFILES = "http://www.onvif.org/ver10/media/wsdl/GetProfiles"
        private const val ACTION_GET_STREAM_URI = "http://www.onvif.org/ver10/media/wsdl/GetStreamUri"
        private const val ACTION_GET_SNAPSHOT_URI = "http://www.onvif.org/ver10/media/wsdl/GetSnapshotUri"
        private const val ACTION_SYSTEM_REBOOT = "http://www.onvif.org/ver10/device/wsdl/SystemReboot"
        private const val ACTION_SET_SYSTEM_DATE_TIME = "http://www.onvif.org/ver10/device/wsdl/SetSystemDateAndTime"
        private const val ACTION_GET_SERVICES = "http://www.onvif.org/ver10/device/wsdl/GetServices"
        private const val ACTION_GET_CAPABILITIES = "http://www.onvif.org/ver10/device/wsdl/GetCapabilities"
        private const val ACTION_PTZ_GET_NODES = "http://www.onvif.org/ver20/ptz/wsdl/GetNodes"
        private const val ACTION_PTZ_GET_PRESETS = "http://www.onvif.org/ver20/ptz/wsdl/GetPresets"
        private const val ACTION_PTZ_GOTO_PRESET = "http://www.onvif.org/ver20/ptz/wsdl/GotoPreset"
        private const val ACTION_PTZ_GOTO_HOME = "http://www.onvif.org/ver20/ptz/wsdl/GotoHome"
        private const val ACTION_PTZ_CONTINUOUS = "http://www.onvif.org/ver20/ptz/wsdl/ContinuousMove"
        private const val ACTION_PTZ_STOP = "http://www.onvif.org/ver20/ptz/wsdl/Stop"

        private fun normalizeEndpoint(xaddr: String): String {
            var value = xaddr.trim()
            if (!value.startsWith("http://", true) && !value.startsWith("https://", true)) {
                value = "http://$value"
            }
            val url = runCatching { URL(value) }.getOrNull() ?: return value
            if (url.path.isBlank() || url.path == "/") {
                return "$value/onvif/device_service"
            }
            return value
        }

        /** 有些设备返回的 XAddr 带 IPv6 字面量或多余空格，这里只做最基础的清洗。 */
        fun sanitizeAddress(address: String): String = address.trim().substringBefore('#')
    }
}
