package com.yitiaoshi.core.hik

import com.yitiaoshi.core.net.HttpDigest
import com.yitiaoshi.core.net.Tls
import com.yitiaoshi.core.util.Xml
import com.yitiaoshi.core.util.Xml.childText
import com.yitiaoshi.core.util.Xml.childTextAny
import com.yitiaoshi.core.util.Xml.descendants
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Base64
import javax.net.ssl.HttpsURLConnection

data class StorageInfo(
    val totalMb: Long,
    val freeMb: Long,
    val status: String,
    val disks: Int,
) {
    val totalGb: Double get() = totalMb / 1024.0
    val freeGb: Double get() = freeMb / 1024.0
}

/**
 * 海康 ISAPI 存储信息（SD 卡 / HDD）。
 *
 * 接口：GET /ISAPI/ContentMgmt/Storage
 * 容量单位通常为 MB，解析失败或设备不支持时返回 null。
 */
object HikvisionStorage {

    private const val PATH = "/ISAPI/ContentMgmt/Storage"

    fun fetch(
        ip: String,
        port: Int,
        https: Boolean,
        username: String,
        password: String,
    ): StorageInfo? {
        if (username.isBlank()) return null
        val scheme = if (https) "https" else "http"
        val urlText = "$scheme://$ip:$port$PATH"

        var connection = open(urlText)
        try {
            var code = connection.responseCode
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED) {
                val challenge = HttpDigest.parse(connection.getHeaderField("WWW-Authenticate"))
                val authorization = if (challenge != null) {
                    val path = URI(urlText).rawPath.ifBlank { PATH }
                    HttpDigest.authorizationHeader(challenge, username, password, "GET", path)
                } else {
                    "Basic " + Base64.getEncoder().encodeToString("$username:$password".toByteArray())
                }
                connection.disconnect()
                connection = open(urlText)
                connection.setRequestProperty("Authorization", authorization)
                code = connection.responseCode
            }

            if (code !in 200..299) return null
            val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val document = Xml.parse(text) ?: return null
            val disks = document.descendants("hdd")
            if (disks.isEmpty()) return null

            var totalMb = 0L
            var freeMb = 0L
            val statuses = LinkedHashSet<String>()
            for (disk in disks) {
                totalMb += disk.childTextAny("capacity", "totalCapacity")?.toLongOrNull() ?: 0L
                freeMb += disk.childTextAny("freeSpace", "freeCapacity")?.toLongOrNull() ?: 0L
                statuses.add(disk.childText("status").orEmpty().ifBlank { "未知" })
            }
            if (totalMb <= 0L) return null
            return StorageInfo(
                totalMb = totalMb,
                freeMb = freeMb.coerceIn(0L, totalMb),
                status = statuses.joinToString(" / "),
                disks = disks.size,
            )
        } catch (_: Throwable) {
            return null
        } finally {
            connection.disconnect()
        }
    }

    private fun open(urlText: String): HttpURLConnection =
        (URL(urlText).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 3_000
            readTimeout = 4_000
            useCaches = false
            setRequestProperty("Accept", "application/xml,text/xml,*/*")
            if (this is HttpsURLConnection) {
                sslSocketFactory = Tls.trustAllContext.socketFactory
                hostnameVerifier = Tls.hostnameVerifier
            }
        }
}
