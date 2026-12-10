package com.yitiaoshi.core.discover

import com.yitiaoshi.core.net.Tls
import com.yitiaoshi.core.util.Xml
import com.yitiaoshi.core.util.Xml.childText
import com.yitiaoshi.core.util.Xml.descendants
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

data class SsdpInfo(
    val ip: String,
    val name: String = "",
    val manufacturer: String = "",
    val model: String = "",
    val deviceType: String = "",
)

/**
 * SSDP / UPnP 发现，用于补充路由器、电视、NAS、打印机等设备的名称和型号。
 * 手机通常不响应 SSDP，拿不到型号是正常现象。
 */
object SsdpScanner {

    fun scan(timeoutMs: Int = 2_500): List<SsdpInfo> = runCatching {
        val request = buildString {
            append("M-SEARCH * HTTP/1.1\r\n")
            append("HOST: 239.255.255.250:1900\r\n")
            append("MAN: \"ssdp:discover\"\r\n")
            append("MX: 2\r\n")
            append("ST: ssdp:all\r\n")
            append("\r\n")
        }.toByteArray(Charsets.UTF_8)

        DatagramSocket().use { socket ->
            socket.soTimeout = 250
            val target = InetAddress.getByName("239.255.255.250")
            socket.send(DatagramPacket(request, request.size, target, 1900))

            val deadline = System.currentTimeMillis() + timeoutMs.coerceIn(500, 6_000)
            val found = LinkedHashMap<String, SsdpInfo>()
            val buffer = ByteArray(8192)

            while (System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: Throwable) {
                    break
                }
                val ip = packet.address?.hostAddress ?: continue
                if (ip.contains(':')) continue

                val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                val location = header(text, "LOCATION") ?: continue
                val info = fetchDescription(ip, location) ?: continue
                if (info.name.isBlank() && info.model.isBlank()) continue

                val previous = found[ip]
                if (previous == null ||
                    (previous.model.isBlank() && info.model.isNotBlank()) ||
                    (previous.name.isBlank() && info.name.isNotBlank())
                ) {
                    found[ip] = info
                }
            }
            found.values.toList()
        }
    }.getOrDefault(emptyList())

    private fun fetchDescription(ip: String, location: String): SsdpInfo? {
        val text = runCatching {
            val connection = URL(location).openConnection() as HttpURLConnection
            if (connection is HttpsURLConnection) {
                connection.sslSocketFactory = Tls.trustAllContext.socketFactory
                connection.hostnameVerifier = Tls.hostnameVerifier
            }
            connection.connectTimeout = 1_500
            connection.readTimeout = 2_000
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "YiTiaoShi/1.0")
            connection.setRequestProperty("Accept", "text/xml,application/xml,*/*")
            try {
                val code = connection.responseCode
                if (code !in 200..299) return@runCatching ""
                val stream = connection.inputStream ?: return@runCatching ""
                stream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val buffer = CharArray(4_096)
                    val builder = StringBuilder()
                    var total = 0
                    while (total < 64_000) {
                        val count = reader.read(buffer)
                        if (count < 0) break
                        builder.append(buffer, 0, count)
                        total += count
                    }
                    builder.toString()
                }
            } finally {
                connection.disconnect()
            }
        }.getOrDefault("")

        val document = Xml.parse(text) ?: return null
        val device = document.descendants("device").firstOrNull { element ->
            element.childText("modelName") != null ||
                element.childText("friendlyName") != null ||
                element.childText("manufacturer") != null
        } ?: return null

        val model = listOfNotNull(
            device.childText("modelName"),
            device.childText("modelNumber"),
        ).joinToString(" ").trim()

        return SsdpInfo(
            ip = ip,
            name = device.childText("friendlyName").orEmpty(),
            manufacturer = device.childText("manufacturer").orEmpty(),
            model = model,
            deviceType = device.childText("deviceType").orEmpty(),
        )
    }

    private fun header(text: String, name: String): String? =
        text.lineSequence()
            .firstOrNull { line -> line.substringBefore(':', "").trim().equals(name, true) }
            ?.substringAfter(':', "")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
}
