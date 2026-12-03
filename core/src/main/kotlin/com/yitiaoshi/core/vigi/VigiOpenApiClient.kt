package com.yitiaoshi.core.vigi

import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yitiaoshi.core.net.Tls
import com.yitiaoshi.core.onvif.OnvifPreset
import com.yitiaoshi.core.onvif.OnvifPtzInfo
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

/**
 * VIGI IPC OpenAPI V1.3 客户端。
 *
 * 认证：doAuth 两次握手，SHA-256/MD5 计算 response，拿 stok；
 * 控制：POST https://ip:20443/stok=<stok>，JSON {method, params}。
 *
 * 注意：OpenAPI 文档没有网络配置接口，只能做 PTZ、预置位、设备信息等。
 */
class VigiOpenApiClient(
    private val host: String,
    private val port: Int = DEFAULT_PORT,
    private val username: String = "admin",
    private val password: String,
    private val connectTimeoutMs: Int = 2_000,
    private val readTimeoutMs: Int = 4_000,
) {

    private var stok: String? = null

    fun login(): VigiOpenApiClient {
        stok = null
        auth()
        return this
    }

    fun getDeviceInfo(): VigiDeviceInfo =
        VigiParser.parseDeviceInfo(call("getDeviceInfo").resultOrNull() ?: error("VIGI 未返回设备信息"))

    fun getPtzCapability(): OnvifPtzInfo =
        VigiParser.parsePtzCapability(call("getPTZCapability").resultOrNull() ?: error("VIGI 未返回云台能力"))

    /** coord: x/y/-x/-y，支持变倍时含 z/-z。 */
    fun cruiseMove(coord: String, speed: Float? = null) {
        val params = JsonObject().apply {
            addProperty("coord", coord)
            speed?.let { addProperty("coord_speed", String.format(Locale.US, "%.6f", it)) }
        }
        call("cruiseMove", params)
    }

    fun stopMove() {
        call("stopMove")
    }

    fun motorMove(x: Float, y: Float, z: Float? = null) {
        val params = JsonObject().apply {
            addProperty("x_coord", String.format(Locale.US, "%.6f", x))
            addProperty("y_coord", String.format(Locale.US, "%.6f", y))
            z?.let { addProperty("z_coord", String.format(Locale.US, "%.6f", it)) }
        }
        call("motorMove", params)
    }

    fun getPresets(): List<OnvifPreset> = VigiParser.parsePresets(call("getPresetPoint"))

    fun gotoPreset(id: String) {
        call("gotoPresetPoint", JsonObject().apply { addProperty("id", id) })
    }

    // ---------------------------------------------------------------- 认证与传输

    private fun auth(): String {
        val first = post(
            "https://$host:$port",
            buildBody("doAuth", null, includeNullParams = true),
        )
        val authenticate = first.get("authenticate")?.takeIf { it.isJsonObject }?.asJsonObject
            ?: throw IOException("VIGI 未返回认证字段")

        val realm = authenticate.stringOr("realm")
        val nonce = authenticate.stringOr("nonce")
        val algorithm = authenticate.stringOr("algorithm")
        val uri = authenticate.stringOr("uri")
        val method = authenticate.stringOr("method")

        val a1 = hash(algorithm, "$username:$realm:$password")
        val a2 = hash(algorithm, "$method:$uri")
        val response = hash(algorithm, "$a1:$nonce:$a2")

        val params = JsonObject().apply {
            addProperty("nonce", nonce)
            addProperty("response", response)
        }
        val second = post("https://$host:$port", buildBody("doAuth", params))
        val err = second.intOr("errCode", -1)
        if (err != 0) throw IOException("VIGI 登录失败：errCode $err")

        val token = second.stringOr("stok").takeIf { it.isNotBlank() }
            ?: throw IOException("VIGI 未返回 stok")
        stok = token
        return token
    }

    private fun call(method: String, params: JsonObject? = null): JsonObject {
        var retried = false
        while (true) {
            val token = stok ?: auth()
            val response = post("https://$host:$port/stok=$token", buildBody(method, params))
            val err = response.intOr("errCode", 0)
            if (err == 0) return response
            if (err == ERR_AUTH && !retried) {
                stok = null
                retried = true
                continue
            }
            throw IOException("VIGI $method 失败：errCode $err")
        }
    }

    private fun buildBody(
        method: String,
        params: JsonElement?,
        includeNullParams: Boolean = false,
    ): String {
        val body = JsonObject()
        body.addProperty("method", method)
        when {
            params != null -> body.add("params", params)
            includeNullParams -> body.add("params", JsonNull.INSTANCE)
        }
        return body.toString()
    }

    private fun post(url: String, body: String): JsonObject {
        val connection = (URL(url).openConnection() as HttpsURLConnection).apply {
            sslSocketFactory = Tls.trustAllContext.socketFactory
            hostnameVerifier = Tls.hostnameVerifier
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept-Encoding", "identity")
        }

        return try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IOException("VIGI HTTP $code")
            JsonParser.parseString(text).asJsonObject
        } finally {
            connection.disconnect()
        }
    }

    private fun hash(algorithm: String, value: String): String {
        val name = if (algorithm.contains("256", ignoreCase = true)) "SHA-256" else "MD5"
        val digest = MessageDigest.getInstance(name).digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    companion object {
        const val DEFAULT_PORT = 20443
        private const val ERR_AUTH = -10020
    }
}
