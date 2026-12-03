package com.yitiaoshi.core.onvif

import com.yitiaoshi.core.net.HttpDigest
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Base64

/**
 * ONVIF 抓图地址下载。快照接口走 HTTP（可能 Digest 或 Basic 认证），
 * 和 SOAP 的 WS-Security 不是一套，所以单独实现。
 */
object SnapshotClient {

    fun fetch(
        url: String,
        username: String = "",
        password: String = "",
        connectTimeoutMs: Int = 4_000,
        readTimeoutMs: Int = 8_000,
    ): ByteArray {
        var connection = open(url, connectTimeoutMs, readTimeoutMs)
        try {
            var code = connection.responseCode
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED && username.isNotBlank()) {
                val challengeHeader = connection.getHeaderField("WWW-Authenticate")
                val digest = HttpDigest.parse(challengeHeader)
                val authorization = if (digest != null) {
                    val uri = URI(url)
                    val path = buildString {
                        append(uri.rawPath.ifBlank { "/" })
                        uri.rawQuery?.let { append('?').append(it) }
                    }
                    HttpDigest.authorizationHeader(digest, username, password, "GET", path)
                } else {
                    "Basic " + Base64.getEncoder().encodeToString("$username:$password".toByteArray())
                }

                connection.disconnect()
                connection = open(url, connectTimeoutMs, readTimeoutMs)
                connection.setRequestProperty("Authorization", authorization)
                code = connection.responseCode
            }

            if (code !in 200..299) {
                val message = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw OnvifException(code, "抓图失败 HTTP $code ${message.take(80)}".trim())
            }

            val bytes = connection.inputStream.use { it.readBytes() }
            if (bytes.isEmpty()) throw OnvifException(code, "设备返回了空图片")
            return bytes
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String, connectTimeoutMs: Int, readTimeoutMs: Int): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            this.connectTimeout = connectTimeoutMs
            this.readTimeout = readTimeoutMs
            useCaches = false
            instanceFollowRedirects = true
            setRequestProperty("Accept", "image/jpeg,image/*")
        }
}
