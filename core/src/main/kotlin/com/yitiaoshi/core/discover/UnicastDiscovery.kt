package com.yitiaoshi.core.discover

import com.yitiaoshi.core.hik.SadpProtocol
import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.DiscoveryProtocol
import com.yitiaoshi.core.model.NetworkConfig
import com.yitiaoshi.core.model.Vendor
import com.yitiaoshi.core.net.LocalInterface
import com.yitiaoshi.core.net.Tls
import com.yitiaoshi.core.net.UdpProbe
import com.yitiaoshi.core.onvif.OnvifClient
import com.yitiaoshi.core.vigi.VigiOpenApiClient
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.HttpsURLConnection

/**
 * 跨网段发现。
 *
 * 组播/广播不跨三层，所以这里对目标列表逐个做：
 *  1. 单播 WS-Discovery Probe（标准 ONVIF 能力，最可靠）
 *  2. TCP 端口探测（80/8000/554/37777），发现关了 ONVIF 的设备
 *  3. HTTP 指纹（Digest realm / Server 头）识别厂商和型号
 *  4. 可选：用用户提供的账号调 ONVIF 补全型号、序列号、固件
 *
 * 前提是手机到目标网段有三层路由，否则任何协议都到不了。
 */
class UnicastDiscovery(
    private val iface: LocalInterface,
    private val credentials: Credentials? = null,
    private val udpTimeoutMs: Long = 1_200,
    private val sadpTimeoutMs: Long = 800,
    private val odpTimeoutMs: Long = 600,
    private val tcpTimeoutMs: Int = 300,
    private val concurrency: Int = 32,
    private val maxDurationMs: Long = 180_000,
) {

    data class Credentials(val username: String, val password: String)

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    fun scan(
        targets: List<String>,
        emit: (Device) -> Unit,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<Device> {
        if (targets.isEmpty()) return emptyList()

        val found = ConcurrentHashMap<String, Device>()
        val deadline = System.currentTimeMillis() + maxDurationMs

        fun accept(device: Device) {
            val updated = found.compute(device.ip) { _, old ->
                if (old == null) device else Device.merge(old, device)
            }
            if (updated != null) emit(updated)
        }

        // 1. 单播 WS-Discovery
        if (!cancelled) {
            UdpProbe(iface).use { probe ->
                val probePayload = WsDiscovery.probeText().toByteArray(Charsets.UTF_8)
                targets.forEach { ip ->
                    if (cancelled) return@forEach
                    probe.send(probePayload, ip, WsDiscovery.PORT)
                }
                probe.receive(udpTimeoutMs) { bytes, sender ->
                    WsDiscovery.parse(bytes, sender)?.let { device -> accept(device) }
                }
            }
        }

        // 1b. 海康 SADP 单播（部分固件支持，能覆盖只开 SADP 的设备）
        if (!cancelled) {
            SadpProtocol.scanUnicast(iface, targets, sadpTimeoutMs) { device -> accept(device) }
        }

        // 1c. VIGI ODP 单播：ONVIF 关闭但 OpenAPI 开启时也能跨网段发现
        if (!cancelled) {
            val odpDevices = ArrayList<Device>()
            VigiDiscovery.scanUnicast(iface, targets, odpTimeoutMs) { device -> odpDevices.add(device) }
            odpDevices.forEach { device ->
                val enriched = if (device.openApiPort > 0) {
                    vigiEnrich(device.ip, device.openApiPort, device)
                } else {
                    device
                }
                accept(enriched)
            }
        }

        // 2. TCP 端口探测
        val alive = probePorts(targets, deadline, onProgress)

        // 3. HTTP 指纹 + 4. ONVIF 补全
        enrich(alive, found, { device -> accept(device) }, deadline)

        return found.values.sortedWith(
            compareBy<Device>({ it.vendor.ordinal }, { it.ip }),
        )
    }

    // ------------------------------------------------------------ 端口探测

    private fun probePorts(
        targets: List<String>,
        deadline: Long,
        onProgress: (Int, Int) -> Unit,
    ): Map<String, Set<Int>> {
        val ports = PORTS
        val totalTasks = targets.size * ports.size
        val alive = ConcurrentHashMap<String, MutableSet<Int>>()
        val next = AtomicInteger(0)
        val done = AtomicInteger(0)
        val workers = ArrayList<Thread>()

        val workerCount = concurrency.coerceIn(1, totalTasks)
        repeat(workerCount) {
            val worker = Thread {
                while (!cancelled && System.currentTimeMillis() < deadline) {
                    val index = next.getAndIncrement()
                    if (index >= totalTasks) break
                    val ip = targets[index / ports.size]
                    val port = ports[index % ports.size]

                    if (tcpOpen(ip, port, tcpTimeoutMs)) {
                        alive.computeIfAbsent(ip) { ConcurrentHashMap.newKeySet() }.add(port)
                    }

                    val current = done.incrementAndGet()
                    if (current % 32 == 0 || current == totalTasks) {
                        onProgress(current, totalTasks)
                    }
                }
            }.apply {
                isDaemon = true
                name = "unicast-probe-$it"
                start()
            }
            workers.add(worker)
        }

        workers.forEach { worker ->
            runCatching { worker.join(maxDurationMs) }
        }
        if (done.get() < totalTasks) onProgress(done.get(), totalTasks)
        return alive
    }

    // ------------------------------------------------------------ 信息补全

    private fun enrich(
        alive: Map<String, Set<Int>>,
        found: ConcurrentHashMap<String, Device>,
        accept: (Device) -> Unit,
        deadline: Long,
    ) {
        val pending = alive.filterKeys { !found.containsKey(it) }
        if (pending.isEmpty() || cancelled) return

        val next = AtomicInteger(0)
        val items = pending.entries.toList()

        val workers = ArrayList<Thread>()
        repeat(8.coerceAtMost(items.size)) {
            val worker = Thread {
                while (!cancelled && System.currentTimeMillis() < deadline) {
                    val index = next.getAndIncrement()
                    if (index >= items.size) break
                    val (ip, openPorts) = items[index]

                    val fingerprint = fingerprint(ip, openPorts)
                    val device = deviceFromFingerprint(ip, openPorts, fingerprint)

                    val enriched = onvifEnrich(ip, openPorts, device)
                    accept(enriched)
                }
            }.apply {
                isDaemon = true
                name = "unicast-enrich-$it"
                start()
            }
            workers.add(worker)
        }
        workers.forEach { runCatching { it.join(maxDurationMs) } }
    }

    private fun fingerprint(ip: String, openPorts: Set<Int>): Fingerprint? {
        val candidates = buildList {
            if (openPorts.contains(80)) add(80 to false)
            if (openPorts.contains(8080)) add(8080 to false)
            if (openPorts.contains(443)) add(443 to true)
            if (openPorts.contains(8443)) add(8443 to true)
        }
        for ((port, https) in candidates) {
            if (cancelled) return null
            fetchFingerprint(ip, port, https)?.let { return it }
        }
        return null
    }

    /**
     * 读 HTTP(S) 响应头做指纹。TP-LINK 的 Web 只开 443，
     * 所以 HTTPS 用 trust-all 只取响应头和证书 CN，不做任何数据传输。
     */
    private fun fetchFingerprint(ip: String, port: Int, https: Boolean): Fingerprint? = try {
        val url = if (https) "https://$ip:$port/" else "http://$ip:$port/"
        val connection = URL(url).openConnection() as HttpURLConnection
        if (https) {
            (connection as HttpsURLConnection).apply {
                sslSocketFactory = Tls.trustAllContext.socketFactory
                hostnameVerifier = Tls.hostnameVerifier
            }
        }
        connection.apply {
            connectTimeout = HTTP_TIMEOUT_MS
            readTimeout = HTTP_TIMEOUT_MS
            requestMethod = "GET"
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "Mozilla/5.0")
        }
        try {
            val code = connection.responseCode
            val auth = connection.getHeaderField("WWW-Authenticate").orEmpty()
            val certCn = if (https) {
                runCatching {
                    (connection as HttpsURLConnection).serverCertificates
                        .firstOrNull()
                        .let { it as? X509Certificate }
                        ?.let(::cnOf)
                }.getOrNull()
            } else {
                null
            }

            Fingerprint(
                port = port,
                code = code,
                realm = REALM_PATTERN.find(auth)?.groupValues?.getOrNull(1),
                server = connection.getHeaderField("Server"),
                location = connection.getHeaderField("Location"),
                certCn = certCn,
            )
        } finally {
            connection.disconnect()
        }
    } catch (_: Throwable) {
        null
    }

    private fun cnOf(certificate: X509Certificate): String? =
        certificate.subjectX500Principal.name
            .split(',')
            .firstOrNull { it.trim().startsWith("CN=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.trim()
            ?.takeIf { it.isNotBlank() }

    private fun deviceFromFingerprint(
        ip: String,
        openPorts: Set<Int>,
        fingerprint: Fingerprint?,
    ): Device {
        val haystack = listOfNotNull(
            fingerprint?.realm,
            fingerprint?.server,
            fingerprint?.location,
            fingerprint?.certCn,
        ).joinToString(" ").uppercase()

        val vendor = when {
            haystack.contains("TAPO") ||
                haystack.contains("TP-LINK") ||
                haystack.contains("TPLINK") ||
                haystack.contains("VIGI") ||
                haystack.contains("KASA") -> Vendor.TPLINK
            // 2020 是 Tapo ONVIF 的固定端口，20443 是 VIGI OpenAPI
            openPorts.contains(2020) || openPorts.contains(20443) -> Vendor.TPLINK
            haystack.contains("HIKVISION") ||
                haystack.contains("APP-WEBS") ||
                HIK_MODEL_PATTERN.containsMatchIn(haystack) -> Vendor.HIKVISION
            haystack.contains("DAHUA") ||
                haystack.contains("IPC-H") ||
                haystack.contains("DH-") -> Vendor.DAHUA
            else -> Vendor.OTHER
        }

        val model = when (vendor) {
            Vendor.HIKVISION -> Regex("DS-[A-Z0-9\\-]+").find(haystack)?.value.orEmpty()
            Vendor.DAHUA -> listOfNotNull(
                Regex("IPC-[A-Z0-9\\-]+").find(haystack)?.value,
                fingerprint?.realm?.substringAfter("Login to ", "")?.trim()?.takeIf { it.isNotBlank() },
            ).firstOrNull().orEmpty()
            Vendor.TPLINK -> listOfNotNull(
                Regex("(?:TAPO|VIGI|KASA)[ _-]?[A-Z0-9]+").find(haystack)?.value,
                fingerprint?.certCn,
                fingerprint?.realm,
            ).firstOrNull { !it.isNullOrBlank() }.orEmpty()
            else -> fingerprint?.realm.orEmpty()
        }

        val httpPort = fingerprint?.port ?: when {
            openPorts.contains(443) -> 443
            openPorts.contains(80) -> 80
            else -> 8080
        }
        val sdkPort = when (vendor) {
            Vendor.DAHUA -> 37777
            else -> 8000
        }
        val onvifPort = when {
            // Tapo 的 ONVIF 固定 2020，VIGI 默认 80
            openPorts.contains(2020) -> 2020
            openPorts.contains(80) -> 80
            openPorts.contains(8080) -> 8080
            else -> null
        }

        return Device(
            ip = ip,
            vendor = vendor,
            name = model.ifBlank { "网段设备" },
            model = model,
            httpPort = httpPort,
            sdkPort = sdkPort,
            activated = null,
            network = NetworkConfig(ip = ip, netmask = "255.255.255.0"),
            onvifXAddr = onvifPort?.let { "http://$ip:$it/onvif/device_service" },
            ptzSupported = haystack.contains("PTZ"),
            openApiPort = if (openPorts.contains(20443)) 20443 else 0,
            sources = setOf(DiscoveryProtocol.SUBNET_SCAN),
            extra = buildMap {
                put("OpenPorts", openPorts.sorted().joinToString(","))
                fingerprint?.server?.takeIf { it.isNotBlank() }?.let { put("HttpServer", it) }
                fingerprint?.realm?.takeIf { it.isNotBlank() }?.let { put("HttpRealm", it) }
                fingerprint?.certCn?.takeIf { it.isNotBlank() }?.let { put("CertCN", it) }
                if (openPorts.contains(20443)) put("VIGI_OPENAPI", "20443")
            },
        )
    }

    private fun onvifEnrich(ip: String, openPorts: Set<Int>, device: Device): Device {
        val creds = credentials ?: return device
        if (creds.username.isBlank() || cancelled) return device

        val httpPort = when {
            openPorts.contains(2020) -> 2020
            openPorts.contains(80) -> 80
            openPorts.contains(8080) -> 8080
            else -> null
        }

        val onvifDevice = if (httpPort != null) {
            runCatching {
                val client = OnvifClient(
                    xaddr = "http://$ip:$httpPort/onvif/device_service",
                    username = creds.username,
                    password = creds.password,
                    connectTimeoutMs = 800,
                    readTimeoutMs = 1_500,
                )
                val info = client.getDeviceInformation()
                val iface = runCatching { client.getNetworkInterfaces().firstOrNull() }.getOrNull()
                val ptz = runCatching { client.getPtzInfo() }.getOrNull()
                val vendor = Vendor.guess(info.manufacturer, info.model)

                device.copy(
                    vendor = if (vendor != Vendor.ONVIF) vendor else device.vendor,
                    name = info.model.ifBlank { device.name },
                    model = info.model.ifBlank { device.model },
                    firmware = info.firmwareVersion,
                    serial = info.serialNumber,
                    mac = iface?.hwAddress.orEmpty().ifBlank { device.mac },
                    network = iface?.let {
                        NetworkConfig(
                            dhcp = it.dhcp,
                            ip = it.ip,
                            netmask = it.netmask,
                            gateway = device.network?.gateway.orEmpty(),
                        )
                    } ?: device.network,
                    onvifXAddr = "http://$ip:$httpPort/onvif/device_service",
                    ptzSupported = ptz?.supported ?: device.ptzSupported,
                    ptzZoom = ptz?.zoom ?: device.ptzZoom,
                    ptzXAddr = ptz?.xaddr ?: device.ptzXAddr,
                    sources = device.sources + DiscoveryProtocol.ONVIF_WS,
                )
            }.getOrNull()
        } else {
            null
        }

        val base = onvifDevice ?: device
        // VIGI OpenAPI 作为补充：ONVIF 关了也能拿到 PTZ 能力
        return if (openPorts.contains(20443)) vigiEnrich(ip, 20443, base) else base
    }

    private fun vigiEnrich(ip: String, port: Int, device: Device): Device {
        val creds = credentials ?: return device
        if (creds.username.isBlank() || cancelled || port <= 0) return device

        return runCatching {
            val client = VigiOpenApiClient(
                host = ip,
                port = port,
                username = creds.username,
                password = creds.password,
                connectTimeoutMs = 1_200,
                readTimeoutMs = 2_500,
            ).login()
            val info = client.getDeviceInfo()
            val ptz = runCatching { client.getPtzCapability() }.getOrNull()

            device.copy(
                vendor = Vendor.TPLINK,
                name = info.alias.ifBlank { info.model.ifBlank { device.name } },
                model = info.model.ifBlank { device.model },
                firmware = info.firmware.ifBlank { device.firmware },
                serial = info.serial.ifBlank { device.serial },
                mac = info.mac.ifBlank { device.mac },
                vigiOpenApi = true,
                openApiPort = port,
                ptzSupported = ptz?.supported ?: device.ptzSupported,
                ptzZoom = ptz?.zoom ?: device.ptzZoom,
            )
        }.getOrDefault(device)
    }

    private data class Fingerprint(
        val port: Int,
        val code: Int,
        val realm: String?,
        val server: String?,
        val location: String?,
        val certCn: String? = null,
    )

    private fun tcpOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        if (cancelled) return false
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        /** 80/8080 Web，443 HTTPS，554 RTSP，2020 Tapo ONVIF，20443 VIGI OpenAPI，8000 海康 SDK，37777 大华 SDK。 */
        private val PORTS = intArrayOf(80, 443, 554, 2020, 8000, 8080, 20443, 37777)
        private const val HTTP_TIMEOUT_MS = 800
        private val REALM_PATTERN = Regex("realm=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
        private val HIK_MODEL_PATTERN = Regex("DS-[A-Z0-9]{3,}")
    }
}
