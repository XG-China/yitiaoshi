package com.yitiaoshi.core.net

import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * 摄像头 Web / OpenAPI 基本都是自签证书。
 * 这里只用于本地设备的识别和调试请求，不做任何数据上传。
 */
object Tls {

    val trustAllContext: SSLContext by lazy {
        SSLContext.getInstance("TLS").apply {
            init(
                null,
                arrayOf(
                    object : X509TrustManager {
                        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                    },
                ),
                SecureRandom(),
            )
        }
    }

    val hostnameVerifier: HostnameVerifier = HostnameVerifier { _, _ -> true }
}
