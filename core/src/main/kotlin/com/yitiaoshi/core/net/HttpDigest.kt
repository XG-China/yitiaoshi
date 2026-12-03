package com.yitiaoshi.core.net

import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ThreadLocalRandom

/**
 * RFC 2617 HTTP Digest 认证。
 *
 * 有些 ONVIF 设备（Axis、部分大华固件）不接受 WS-Security，
 * 而是要求 HTTP Digest，所以两个都做。
 */
object HttpDigest {

    data class Challenge(
        val realm: String,
        val nonce: String,
        val qop: String?,
        val opaque: String?,
        val algorithm: String,
    )

    fun parse(header: String?): Challenge? {
        if (header == null || !header.startsWith("Digest", ignoreCase = true)) return null
        val params = header.substringAfter("Digest", "").split(',')
            .mapNotNull { part ->
                val index = part.indexOf('=')
                if (index <= 0) null else {
                    val key = part.substring(0, index).trim().lowercase()
                    val value = part.substring(index + 1).trim().trim('"')
                    key to value
                }
            }.toMap()
        val realm = params["realm"] ?: return null
        val nonce = params["nonce"] ?: return null
        return Challenge(
            realm = realm,
            nonce = nonce,
            qop = params["qop"]?.split(',')?.firstOrNull()?.trim(),
            opaque = params["opaque"],
            algorithm = params["algorithm"] ?: "MD5",
        )
    }

    fun authorizationHeader(
        challenge: Challenge,
        username: String,
        password: String,
        method: String,
        uri: String,
    ): String {
        val nc = "00000001"
        val cnonce = randomHex()
        val ha1 = md5("$username:${challenge.realm}:$password")
        val ha2 = md5("$method:$uri")

        val response = if (challenge.qop.equals("auth", true) || challenge.qop.equals("auth-int", true)) {
            md5("$ha1:${challenge.nonce}:$nc:$cnonce:${challenge.qop}:$ha2")
        } else {
            md5("$ha1:${challenge.nonce}:$ha2")
        }

        return buildString {
            append("Digest username=\"").append(username).append("\", ")
            append("realm=\"").append(challenge.realm).append("\", ")
            append("nonce=\"").append(challenge.nonce).append("\", ")
            append("uri=\"").append(uri).append("\", ")
            append("response=\"").append(response).append("\", ")
            if (challenge.qop != null) {
                append("qop=").append(challenge.qop).append(", ")
                append("nc=").append(nc).append(", ")
                append("cnonce=\"").append(cnonce).append("\", ")
            }
            challenge.opaque?.let { append("opaque=\"").append(it).append("\", ") }
            append("algorithm=").append(challenge.algorithm)
        }
    }

    /** 返回值为 true 表示可以重试。 */
    fun applyChallenge(connection: HttpURLConnection, username: String, password: String, method: String): Boolean {
        val challenge = parse(connection.getHeaderField("WWW-Authenticate")) ?: return false
        val path = runCatching { URI(connection.url.toString()).rawPath.ifBlank { "/" } }.getOrDefault("/")
        connection.setRequestProperty(
            "Authorization",
            authorizationHeader(challenge, username, password, method, path),
        )
        return true
    }

    private fun md5(value: String): String =
        MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.ISO_8859_1))
            .joinToString("") { "%02x".format(it) }

    fun base64(value: String): String = Base64.getEncoder().encodeToString(value.toByteArray())

    private fun randomHex(): String = buildString {
        repeat(8) { append("%02x".format(ThreadLocalRandom.current().nextInt(256))) }
    }
}
