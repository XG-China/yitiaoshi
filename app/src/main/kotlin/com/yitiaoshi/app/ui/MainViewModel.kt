package com.yitiaoshi.app.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yitiaoshi.app.data.Credentials
import com.yitiaoshi.app.data.DeviceStore
import com.yitiaoshi.app.net.MulticastLock
import com.yitiaoshi.core.batch.IpPlanner
import com.yitiaoshi.core.discover.DiscoveryService
import com.yitiaoshi.core.discover.SsdpInfo
import com.yitiaoshi.core.discover.SsdpScanner
import com.yitiaoshi.core.discover.UnicastDiscovery
import com.yitiaoshi.core.hik.HikvisionStorage
import com.yitiaoshi.core.hik.SadpClient
import com.yitiaoshi.core.hik.SadpResult
import com.yitiaoshi.core.hik.StorageInfo
import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.DiscoveryProtocol
import com.yitiaoshi.core.model.NetworkConfig
import com.yitiaoshi.core.model.Vendor
import com.yitiaoshi.core.net.LocalInterface
import com.yitiaoshi.core.net.NetInterfaces
import com.yitiaoshi.core.onvif.OnvifClient
import com.yitiaoshi.core.onvif.OnvifPreset
import com.yitiaoshi.core.onvif.OnvifProfile
import com.yitiaoshi.core.onvif.OnvifPtzInfo
import com.yitiaoshi.core.onvif.SnapshotClient
import com.yitiaoshi.core.rtsp.Rtsp
import com.yitiaoshi.core.scan.HostInfo
import com.yitiaoshi.core.scan.HostPing
import com.yitiaoshi.core.scan.HostPingResult
import com.yitiaoshi.core.scan.HostScanner
import com.yitiaoshi.core.scan.IpScanResult
import com.yitiaoshi.core.scan.IpScanner
import com.yitiaoshi.core.scan.PingHost
import com.yitiaoshi.core.scan.PingResult
import com.yitiaoshi.core.scan.PingScanner
import com.yitiaoshi.core.scan.TcpPing
import com.yitiaoshi.core.util.Ip
import com.yitiaoshi.core.util.IpRange
import com.yitiaoshi.core.vigi.VigiOpenApiClient
import java.io.File
import java.net.Inet4Address
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BatchResult(
    val ip: String,
    val newIp: String,
    val success: Boolean,
    val message: String,
)

enum class BatchKind { IP, ACTIVATE, TIME_SYNC, REBOOT }

data class BatchState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val current: String = "",
    val results: List<BatchResult> = emptyList(),
    val kind: BatchKind = BatchKind.IP,
)

data class LanHost(
    val ip: String,
    val type: String,
    val latencyMs: Long,
    val openPorts: List<Int> = emptyList(),
    val isGateway: Boolean = false,
    val isLocal: Boolean = false,
    val mac: String = "",
    val name: String = "",
    val model: String = "",
    val manufacturer: String = "",
)

data class MainUiState(
    val scanning: Boolean = false,
    val devices: List<Device> = emptyList(),
    val lastScanAt: Long? = null,
    val error: String? = null,
    val subnetScanning: Boolean = false,
    val subnetDone: Int = 0,
    val subnetTotal: Int = 0,
    val subnetLabel: String = "",
    val selectionMode: Boolean = false,
    val selected: Set<String> = emptySet(),
    val batch: BatchState? = null,
    val hosts: List<LanHost> = emptyList(),
    val hostScanning: Boolean = false,
    val hostDone: Int = 0,
    val hostTotal: Int = 0,
) {
    val subnetProgress: Float
        get() = if (subnetTotal <= 0) 0f else (subnetDone.toFloat() / subnetTotal).coerceIn(0f, 1f)
}

data class IpScanUiState(
    val scanning: Boolean = false,
    val startIp: String = "",
    val endIp: String = "",
    val startLong: Long = 0L,
    val done: Int = 0,
    val total: Int = 0,
    val online: Map<String, IpScanResult> = emptyMap(),
    val subnetOnline: Map<String, Int> = emptyMap(),
    val scanned: AtomicLongArray = AtomicLongArray(0),
    val version: Int = 0,
    val error: String? = null,
) {
    val onlineCount: Int get() = online.size

    val progress: Float
        get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)

    /** 该 IP 是否已经扫描过（与扫描起点做偏移，用位图省内存）。 */
    fun isScanned(ip: String): Boolean {
        val value = Ip.toLong(ip) ?: return false
        val index = value - startLong
        if (index < 0 || index >= total) return false
        val word = (index ushr 6).toInt()
        if (word < 0 || word >= scanned.length()) return false
        return (scanned.get(word) and (1L shl (index and 63L).toInt())) != 0L
    }
}

data class PingScanUiState(
    val scanning: Boolean = false,
    val startIp: String = "",
    val endIp: String = "",
    val done: Int = 0,
    val total: Int = 0,
    val results: Map<String, PingHost> = emptyMap(),
    val error: String? = null,
) {
    val onlineCount: Int get() = results.values.count { it.online }

    val progress: Float
        get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val store = DeviceStore(application)

    private val _state = MutableStateFlow(MainUiState())
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    private var subnetJob: Job? = null
    private var subnetScanner: UnicastDiscovery? = null
    private var batchJob: Job? = null

    private val _ipScan = MutableStateFlow(IpScanUiState())
    val ipScan: StateFlow<IpScanUiState> = _ipScan.asStateFlow()
    private var ipScanJob: Job? = null
    private var ipScanner: IpScanner? = null
    private var hostScanJob: Job? = null
    private var hostScanner: HostScanner? = null

    private val _pingScan = MutableStateFlow(PingScanUiState())
    val pingScan: StateFlow<PingScanUiState> = _pingScan.asStateFlow()
    private var pingScanJob: Job? = null
    private var pingScanner: PingScanner? = null

    @Volatile
    private var batchCancelled = false

    @Volatile
    private var localSubnetCidr: String = "192.168.0.0/24"

    @Volatile
    private var localSubnetResolved = false

    init {
        viewModelScope.launch(Dispatchers.IO) {
            store.preload()
            localSubnetCidr = detectLocalSubnet()
            localSubnetResolved = true
        }
    }

    /** 跨网段弹窗默认值：手机当前 /24 网段，每次读取当前网卡。 */
    fun suggestedSubnet(): String {
        val base = currentSubnetBase() ?: return localSubnetCidr
        localSubnetCidr = "$base.0/24"
        localSubnetResolved = true
        return localSubnetCidr
    }

    /** 当前局域网 /24 的主机位前缀，例如 192.168.1；没有可用网卡时返回 null。 */
    private fun currentSubnetBase(): String? {
        val iface = NetInterfaces.ipv4().firstOrNull() ?: return null
        val parts = iface.hostAddress.split('.')
        return if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}" else null
    }

    private fun detectLocalSubnet(): String =
        currentSubnetBase()?.let { "$it.0/24" } ?: "192.168.0.0/24"

    // ------------------------------------------------------------ 本地资料

    fun credentialsFor(device: Device): Credentials? = store.credentialsFor(device)

    fun saveCredentials(device: Device, username: String, password: String): Boolean =
        store.saveCredentials(device, username, password)

    fun defaultUsername(): String = store.defaultUsername()

    fun setDefaultUsername(username: String) = store.setDefaultUsername(username)

    fun toggleFavorite(device: Device) {
        store.setFavorite(device, !store.isFavorite(device))
        updateMeta(device.id)
    }

    fun setNote(device: Device, note: String) {
        store.setNote(device, note)
        updateMeta(device.id)
    }

    fun clearUserData() {
        store.clearAll()
        _state.update { current ->
            current.copy(devices = current.devices.map { it.copy(note = "", favorite = false) })
        }
        viewModelScope.launch(Dispatchers.IO) {
            getApplication<Application>().getExternalFilesDir("snapshots")?.deleteRecursively()
        }
    }

    /** Debug 包演示数据，用于截图/演示，不影响正式包。 */
    fun loadDemoData() {
        val devices = listOf(
            Device(
                ip = "192.168.1.64",
                vendor = Vendor.HIKVISION,
                mac = "C0:56:E3:11:22:33",
                name = "东门入口",
                model = "DS-2CD3T46WDV3-I3",
                firmware = "V5.7.3 build 230313",
                serial = "DS-2CD3T46WDV3-I3",
                httpPort = 80,
                sdkPort = 8000,
                activated = true,
                network = NetworkConfig(
                    dhcp = false,
                    ip = "192.168.1.64",
                    netmask = "255.255.255.0",
                    gateway = "192.168.1.1",
                ),
                onvifXAddr = "http://192.168.1.64/onvif/device_service",
                sources = setOf(DiscoveryProtocol.ONVIF_WS, DiscoveryProtocol.SADP),
                note = "东门入口 3 号立杆",
                favorite = true,
            ),
            Device(
                ip = "192.168.1.108",
                vendor = Vendor.DAHUA,
                mac = "4C:11:BF:C2:0B:9D",
                name = "仓库通道",
                model = "IPC-HDW2431T-AS",
                firmware = "2.800.00.0",
                serial = "4L08C3FPAZ00001",
                httpPort = 80,
                sdkPort = 37777,
                activated = true,
                network = NetworkConfig(ip = "192.168.1.108", netmask = "255.255.255.0", gateway = "192.168.1.1"),
                onvifXAddr = "http://192.168.1.108/onvif/device_service",
                sources = setOf(DiscoveryProtocol.DAHUA_DHIP, DiscoveryProtocol.ONVIF_WS),
                note = "仓库东侧通道",
            ),
            Device(
                ip = "192.168.1.50",
                vendor = Vendor.TPLINK,
                mac = "A8:42:A1:9C:33:77",
                name = "Tapo C225",
                model = "Tapo C225",
                firmware = "1.3.6 Build 230424",
                serial = "TAPO-C225-001",
                httpPort = 443,
                activated = true,
                network = NetworkConfig(ip = "192.168.1.50", netmask = "255.255.255.0", gateway = "192.168.1.1"),
                onvifXAddr = "http://192.168.1.50:2020/onvif/device_service",
                ptzSupported = true,
                ptzZoom = true,
                vigiOpenApi = true,
                openApiPort = 20443,
                sources = setOf(DiscoveryProtocol.VIGI_ODP, DiscoveryProtocol.ONVIF_WS),
                note = "仓库云台",
                favorite = true,
            ),
            Device(
                ip = "192.168.1.65",
                vendor = Vendor.HIKVISION,
                mac = "C0:56:E3:44:55:66",
                name = "北门球机",
                model = "DS-2DE4425IW-AEB",
                firmware = "V5.7.3 build 230313",
                serial = "DS-2DE4425IW-AEB",
                httpPort = 80,
                sdkPort = 8000,
                activated = false,
                network = NetworkConfig(ip = "192.168.1.65", netmask = "255.255.255.0", gateway = "192.168.1.1"),
                ptzSupported = true,
                ptzZoom = true,
                sources = setOf(DiscoveryProtocol.SADP),
                note = "待激活",
            ),
        )

        hostScanner?.cancel()
        hostScanJob?.cancel()
        hostScanJob = null
        hostScanner = null
        _state.update {
            it.copy(
                devices = devices,
                lastScanAt = System.currentTimeMillis(),
                error = null,
                scanning = false,
                hosts = listOf(
                    LanHost(
                        ip = "192.168.1.1",
                        type = "路由器 / 网关",
                        latencyMs = 3,
                        openPorts = listOf(53, 80, 443),
                        isGateway = true,
                        name = "TP-LINK Archer AX73",
                        model = "Archer AX73",
                        manufacturer = "TP-LINK",
                    ),
                    LanHost(
                        ip = "192.168.1.23",
                        type = "iPhone / iPad",
                        latencyMs = 8,
                        openPorts = listOf(62078),
                        name = "张三的 iPhone",
                        model = "iPhone 15 Pro",
                        manufacturer = "Apple",
                    ),
                    LanHost(
                        ip = "192.168.1.45",
                        type = "打印机",
                        latencyMs = 12,
                        openPorts = listOf(631, 9100),
                        name = "办公室打印机",
                        model = "HP LaserJet Pro M404dn",
                        manufacturer = "HP",
                    ),
                ),
                hostScanning = false,
                hostDone = 254,
                hostTotal = 254,
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            devices.forEach { device -> store.saveCredentials(device, "admin", "Admin12345") }
        }
    }

    private fun updateMeta(deviceId: String) {
        _state.update { current ->
            current.copy(
                devices = current.devices.map { device ->
                    if (device.id == deviceId) {
                        device.copy(
                            note = store.noteFor(device),
                            favorite = store.isFavorite(device),
                        )
                    } else {
                        device
                    }
                },
            )
        }
    }

    private fun withMeta(device: Device): Device = device.copy(
        note = store.noteFor(device),
        favorite = store.isFavorite(device),
    )

    // ------------------------------------------------------------ 局域网扫描

    fun scan() {
        if (_state.value.scanning || _state.value.subnetScanning) return
        hostScanner?.cancel()
        hostScanJob?.cancel()
        hostScanJob = null
        hostScanner = null
        _state.update {
            it.copy(
                scanning = true,
                devices = emptyList(),
                error = null,
                selectionMode = false,
                selected = emptySet(),
                batch = null,
                hosts = emptyList(),
                hostScanning = false,
                hostDone = 0,
                hostTotal = 0,
            )
        }

        viewModelScope.launch {
            val queue = ConcurrentLinkedQueue<Device>()
            var failure: String? = null

            val result = try {
                coroutineScope {
                    val flusher = launch {
                        while (isActive) {
                            delay(FLUSH_INTERVAL_MS)
                            flushDevices(queue)
                        }
                    }

                    val devices = withContext(Dispatchers.IO) {
                        val lock = MulticastLock(getApplication())
                        lock.acquire()
                        try {
                            DiscoveryService().scan { device -> queue.add(withMeta(device)) }
                        } finally {
                            lock.close()
                        }
                    }

                    flusher.cancel()
                    devices.map(::withMeta)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                failure = t.message ?: "未知错误"
                null
            }

            flushDevices(queue)
            if (!isActive) return@launch
            _state.update {
                it.copy(
                    scanning = false,
                    devices = result ?: it.devices,
                    lastScanAt = System.currentTimeMillis(),
                    error = when {
                        failure != null -> "扫描失败：$failure"
                        result.isNullOrEmpty() -> "没有发现设备。请确认手机与摄像机在同一局域网，并关闭 VPN/代理后重试。"
                        else -> null
                    },
                )
            }
            if (isActive) startHostScan()
        }
    }

    // ------------------------------------------------------------ 局域网主机发现

    private fun startHostScan() {
        if (hostScanJob?.isActive == true) return
        val iface = NetInterfaces.ipv4().firstOrNull()
        if (iface == null) {
            _state.update { it.copy(hostScanning = false) }
            return
        }
        val localIp = iface.hostAddress
        val base = localIp.substringBeforeLast('.')
        val gateway = localGateway()
        val cameraIps = _state.value.devices.map { it.ip }.toSet()
        val pending = Collections.synchronizedList(ArrayList<LanHost>())
        val progress = AtomicInteger(0)

        _state.update {
            it.copy(
                hosts = emptyList(),
                hostScanning = true,
                hostDone = 0,
                hostTotal = HOST_SCAN_TOTAL,
            )
        }

        hostScanJob = viewModelScope.launch {
            val flusher = launch {
                while (isActive) {
                    delay(HOST_FLUSH_INTERVAL_MS)
                    publishHosts(pending, cameraIps, localIp, gateway, progress.get())
                }
            }
            val scanner = HostScanner()
            hostScanner = scanner
            try {
                withContext(Dispatchers.IO) {
                    scanner.sweep(
                        base = base,
                        onProgress = { done, _ -> progress.set(done) },
                        onHost = { info ->
                            pending.add(classifyHost(info, localIp, gateway))
                        },
                    )
                    val ssdp = runCatching {
                        val lock = MulticastLock(getApplication())
                        lock.acquire()
                        try {
                            SsdpScanner.scan()
                        } finally {
                            lock.close()
                        }
                    }.getOrDefault(emptyList())
                    mergeSsdp(pending, ssdp)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // 主机发现失败不影响摄像头扫描结果
            } finally {
                if (hostScanner === scanner) hostScanner = null
                flusher.cancel()
                if (isActive) {
                    publishHosts(pending, cameraIps, localIp, gateway, progress.get())
                    _state.update { it.copy(hostScanning = false) }
                }
            }
        }
    }

    private fun publishHosts(
        pending: List<LanHost>,
        cameraIps: Set<String>,
        localIp: String,
        gateway: String?,
        done: Int,
    ) {
        val merged = LinkedHashMap<String, LanHost>()
        if (localIp.isNotBlank()) {
            merged[localIp] = LanHost(localIp, "本机", 0L, emptyList(), isLocal = true)
        }
        if (!gateway.isNullOrBlank()) {
            merged[gateway] = LanHost(gateway, "路由器 / 网关", 0L, emptyList(), isGateway = true)
        }
        val snapshot = synchronized(pending) { pending.toList() }
        snapshot.forEach { host ->
            if (host.ip in cameraIps) return@forEach
            merged[host.ip] = host.copy(
                type = when {
                    host.ip == localIp -> "本机"
                    host.ip == gateway -> "路由器 / 网关"
                    else -> host.type
                },
                isLocal = host.ip == localIp,
                isGateway = host.ip == gateway,
            )
        }
        val sorted = merged.values.sortedWith(
            compareBy<LanHost>(
                { Ip.toLong(it.ip) ?: Long.MAX_VALUE },
                { it.ip },
            ),
        )
        _state.update {
            it.copy(
                hosts = sorted,
                hostDone = done.coerceIn(0, HOST_SCAN_TOTAL),
                hostTotal = HOST_SCAN_TOTAL,
            )
        }
    }

    private fun classifyHost(info: HostInfo, localIp: String, gateway: String?): LanHost {
        val ports = info.openPorts
        val hint = info.hostname.lowercase()
        val type = when {
            info.ip == localIp -> "本机"
            info.ip == gateway -> "路由器 / 网关"
            hint.contains("iphone") || hint.contains("ipad") -> "iPhone / iPad"
            hint.contains("android") ||
                hint.contains("xiaomi") ||
                hint.contains("redmi") ||
                hint.contains("huawei") ||
                hint.contains("oppo") ||
                hint.contains("vivo") ||
                hint.contains("oneplus") -> "Android 设备"
            hint.contains("macbook") || hint.contains("imac") -> "Mac"
            hint.contains("desktop-") || hint.contains("laptop") -> "Windows 电脑"
            hint.contains("printer") || hint.contains("laserjet") || hint.contains("officejet") -> "打印机"
            hint.contains("nas") || hint.contains("synology") || hint.contains("qnap") -> "NAS / 存储"
            ports.contains(62078) -> "iPhone / iPad"
            ports.contains(5555) -> "Android 设备"
            ports.contains(9100) || ports.contains(631) -> "打印机"
            ports.contains(3389) -> "Windows 电脑"
            ports.contains(445) || ports.contains(139) -> "Windows / 文件共享"
            ports.contains(5000) || ports.contains(5001) -> "NAS / 存储"
            ports.contains(8009) || ports.contains(7000) -> "电视 / 投屏"
            ports.contains(53) -> "DNS / 路由器"
            ports.contains(22) -> "Linux / 服务器"
            ports.contains(5900) -> "VNC 设备"
            ports.contains(1883) || ports.contains(8883) -> "MQTT / IoT"
            ports.contains(32400) -> "媒体服务器"
            ports.any { it in SUSPECTED_CAMERA_PORTS } -> "摄像头 / 录像机"
            ports.any { it in WEB_PORTS } -> "Web 管理设备"
            else -> "普通设备"
        }
        return LanHost(
            ip = info.ip,
            type = type,
            latencyMs = info.latencyMs,
            openPorts = info.openPorts,
            isGateway = info.ip == gateway,
            isLocal = info.ip == localIp,
            name = info.hostname.ifBlank { info.httpTitle },
        )
    }

    private fun mergeSsdp(pending: MutableList<LanHost>, devices: List<SsdpInfo>) {
        synchronized(pending) {
            devices.forEach { info ->
                if (info.ip.contains(':')) return@forEach
                val type = ssdpType(info)
                val index = pending.indexOfFirst { it.ip == info.ip }
                if (index >= 0) {
                    val old = pending[index]
                    pending[index] = old.copy(
                        type = type ?: old.type,
                        name = info.name.ifBlank { old.name },
                        model = info.model.ifBlank { old.model },
                        manufacturer = info.manufacturer.ifBlank { old.manufacturer },
                    )
                } else {
                    pending.add(
                        LanHost(
                            ip = info.ip,
                            type = type ?: "普通设备",
                            latencyMs = 0L,
                            name = info.name,
                            model = info.model,
                            manufacturer = info.manufacturer,
                        ),
                    )
                }
            }
        }
    }

    private fun ssdpType(info: SsdpInfo): String? {
        val text = "${info.deviceType} ${info.name} ${info.model}".lowercase()
        return when {
            text.contains("internetgateway") || text.contains("router") || text.contains("路由") ->
                "路由器 / 网关"
            text.contains("printer") || text.contains("打印") -> "打印机"
            text.contains("mediarenderer") || text.contains("tv") || text.contains("电视") -> "电视 / 投屏"
            text.contains("storage") || text.contains("nas") -> "NAS / 存储"
            text.contains("camera") || text.contains("摄像头") -> "摄像头 / 录像机"
            else -> null
        }
    }

    private fun localGateway(): String? {
        val manager = getApplication<Application>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val interfaceName = NetInterfaces.ipv4().firstOrNull()?.name ?: return null
        for (network in manager.allNetworks) {
            val link = manager.getLinkProperties(network) ?: continue
            if (link.interfaceName != interfaceName) continue
            link.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
                ?.gateway
                ?.hostAddress
                ?.let { return it }
        }
        return null
    }

    // ------------------------------------------------------------ 跨网段扫描

    fun scanSubnet(input: String, username: String, password: String) {
        if (_state.value.subnetScanning) return

        subnetJob = viewModelScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                IpRange.parseMany(input).mapCatching { targets -> targets to NetInterfaces.ipv4().firstOrNull() }
            }
            val (targets, iface) = prepared.getOrElse { error ->
                _state.update { it.copy(error = error.message ?: "网段格式不正确") }
                return@launch
            }
            if (iface == null) {
                _state.update { it.copy(error = "没有可用的局域网网卡") }
                return@launch
            }

            val credential = if (username.isNotBlank()) {
                UnicastDiscovery.Credentials(username.trim(), password)
            } else {
                null
            }

            _state.update {
                it.copy(
                    subnetScanning = true,
                    subnetDone = 0,
                    subnetTotal = 0,
                    subnetLabel = input.trim().replace(Regex("\\s+"), " ").take(60),
                    error = null,
                )
            }

            val scanner = UnicastDiscovery(iface = iface, credentials = credential)
            subnetScanner = scanner
            val queue = ConcurrentLinkedQueue<Device>()
            val lastProgress = AtomicLong(0L)
            var failure: String? = null

            val result = try {
                coroutineScope {
                    val flusher = launch {
                        while (isActive) {
                            delay(FLUSH_INTERVAL_MS)
                            flushDevices(queue)
                        }
                    }

                    val devices = withContext(Dispatchers.IO) {
                        scanner.scan(
                            targets = targets,
                            emit = { device -> queue.add(withMeta(device)) },
                            onProgress = { done, total ->
                                val now = System.currentTimeMillis()
                                if (now - lastProgress.get() >= PROGRESS_INTERVAL_MS || done >= total) {
                                    lastProgress.set(now)
                                    _state.update { current ->
                                        current.copy(subnetDone = done, subnetTotal = total)
                                    }
                                }
                            },
                        )
                    }

                    flusher.cancel()
                    devices.map(::withMeta)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                failure = t.message ?: "未知错误"
                null
            } finally {
                if (subnetScanner === scanner) subnetScanner = null
            }

            flushDevices(queue)
            if (!isActive) return@launch

            _state.update {
                it.copy(
                    subnetScanning = false,
                    devices = result?.let { found -> mergeDevices(it.devices, found) } ?: it.devices,
                    error = when {
                        failure != null -> "扫描失败：$failure"
                        result.isNullOrEmpty() ->
                            "网段内没有发现设备。请确认手机到 ${input.trim()} 有路由，且设备已上电。"
                        else -> null
                    },
                )
            }
        }
    }

    fun cancelSubnetScan() {
        subnetScanner?.cancel()
        subnetJob?.cancel()
        subnetScanner = null
        subnetJob = null
        _state.update { it.copy(subnetScanning = false) }
    }

    // ------------------------------------------------------------ 多选

    fun enterSelection() {
        _state.update { it.copy(selectionMode = true, selected = emptySet()) }
    }

    fun exitSelection() {
        _state.update { it.copy(selectionMode = false, selected = emptySet()) }
    }

    fun toggleSelection(ip: String) {
        _state.update { current ->
            if (!current.selectionMode) {
                current
            } else {
                current.copy(
                    selected = if (ip in current.selected) current.selected - ip else current.selected + ip,
                )
            }
        }
    }

    fun selectAll() {
        _state.update { current ->
            current.copy(
                selected = current.devices
                    .filter { it.supportsSadpBatch || it.hasOnvif }
                    .map { it.ip }
                    .toSet(),
            )
        }
    }

    fun clearSelection() {
        _state.update { it.copy(selected = emptySet()) }
    }

    fun clearBatch() {
        _state.update { it.copy(batch = null) }
    }

    // ------------------------------------------------------------ 手动添加

    /**
     * 适用于关闭了组播/ONVIF 的摄像头（例如 TP-LINK Tapo）。
     * 对单个 IP 做端口探测 + HTTP(S) 指纹 + 可选 ONVIF 查询。
     */
    fun addDeviceByIp(
        input: String,
        username: String,
        password: String,
        vendorHint: Vendor? = null,
    ) {
        if (_state.value.scanning || _state.value.subnetScanning) return
        val ip = input.trim()
        if (!Ip.isValid(ip)) {
            _state.update { it.copy(error = "IP 地址格式不正确") }
            return
        }

        _state.update { it.copy(scanning = true, error = null) }
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                val iface = NetInterfaces.ipv4().firstOrNull() ?: return@withContext emptyList()
                val creds = if (username.isNotBlank()) {
                    UnicastDiscovery.Credentials(username.trim(), password)
                } else {
                    null
                }
                runCatching {
                    UnicastDiscovery(
                        iface = iface,
                        credentials = creds,
                        udpTimeoutMs = 800,
                        sadpTimeoutMs = 400,
                        tcpTimeoutMs = 500,
                        maxDurationMs = 15_000,
                    ).scan(
                        targets = listOf(ip),
                        emit = { },
                        onProgress = { _, _ -> },
                    )
                }.getOrDefault(emptyList())
            }

            val devices = when {
                found.isEmpty() && vendorHint != null -> listOf(fallbackDevice(ip, vendorHint))
                vendorHint != null -> found.map { device ->
                    device.copy(
                        vendor = vendorHint,
                        name = device.name.ifBlank { "手动添加" },
                        onvifXAddr = device.onvifXAddr ?: defaultOnvifXAddr(vendorHint, ip),
                    )
                }
                else -> found
            }.map(::withMeta)

            if (!isActive) return@launch
            _state.update {
                it.copy(
                    scanning = false,
                    devices = mergeDevices(it.devices, devices),
                    lastScanAt = System.currentTimeMillis(),
                    error = if (devices.isEmpty()) {
                        "未发现 $ip 上的设备，请检查网络、IP 或端口"
                    } else {
                        null
                    },
                )
            }
        }
    }

    private fun fallbackDevice(ip: String, vendor: Vendor): Device = Device(
        ip = ip,
        vendor = vendor,
        name = "手动添加",
        httpPort = when (vendor) {
            Vendor.TPLINK -> 443
            else -> 80
        },
        sdkPort = when (vendor) {
            Vendor.DAHUA -> 37777
            else -> 8000
        },
        network = NetworkConfig(ip = ip),
        onvifXAddr = defaultOnvifXAddr(vendor, ip),
        openApiPort = if (vendor == Vendor.TPLINK) VigiOpenApiClient.DEFAULT_PORT else 0,
        sources = setOf(DiscoveryProtocol.SUBNET_SCAN),
    )

    private fun defaultOnvifXAddr(vendor: Vendor, ip: String): String = when (vendor) {
        Vendor.TPLINK -> "http://$ip:2020/onvif/device_service"
        else -> "http://$ip/onvif/device_service"
    }

    // ------------------------------------------------------------ IP 扫描

    /** 默认扫描手机当前 /24 网段：x.y.z.1 - x.y.z.255；每次进入页面重新检测。 */
    fun suggestedIpRange(): Pair<String, String> {
        val base = currentSubnetBase() ?: return "" to ""
        return "$base.1" to "$base.255"
    }

    fun startIpScan(start: String, end: String) {
        if (_ipScan.value.scanning) return

        val from = start.trim()
        val to = end.trim()
        val startLong = Ip.toLong(from)
        val endLong = Ip.toLong(to)
        if (startLong == null || endLong == null) {
            _ipScan.update { it.copy(error = "起止 IP 格式不正确") }
            return
        }
        if (endLong < startLong) {
            _ipScan.update { it.copy(error = "结束 IP 不能小于起始 IP") }
            return
        }
        val totalLong = endLong - startLong + 1
        if (totalLong > MAX_IP_SCAN) {
            _ipScan.update { it.copy(error = "单次最多扫描 $MAX_IP_SCAN 个地址") }
            return
        }
        val total = totalLong.toInt()

        val scanned = AtomicLongArray((total + 63) / 64)
        val online = ConcurrentHashMap<String, IpScanResult>()
        val subnetOnline = ConcurrentHashMap<String, Int>()
        val progress = AtomicInteger(0)

        _ipScan.value = IpScanUiState(
            scanning = true,
            startIp = from,
            endIp = to,
            startLong = startLong,
            done = 0,
            total = total,
            online = online,
            subnetOnline = subnetOnline,
            scanned = scanned,
            version = 0,
            error = null,
        )

        ipScanJob = viewModelScope.launch {
            val scanner = IpScanner()
            ipScanner = scanner
            val pending = ConcurrentHashMap<String, IpScanResult>()
            val flusher = launch {
                while (isActive) {
                    delay(150)
                    flushIpScan(pending, online, subnetOnline, progress)
                }
            }

            try {
                withContext(Dispatchers.IO) {
                    scanner.scanRange(
                        startIp = startLong,
                        endIp = endLong,
                        onResult = { index, result ->
                            val word = (index ushr 6).toInt()
                            val mask = 1L shl (index and 63).toInt()
                            scanned.getAndUpdate(word) { it or mask }
                            if (result.online) pending[result.ip] = result
                            progress.incrementAndGet()
                        },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                _ipScan.update { it.copy(error = t.message ?: "扫描失败") }
            } finally {
                flusher.cancel()
                if (ipScanner === scanner) {
                    flushIpScan(pending, online, subnetOnline, progress)
                    ipScanner = null
                    if (isActive) _ipScan.update { it.copy(scanning = false, done = it.total) }
                }
            }
        }
    }

    private fun flushIpScan(
        pending: ConcurrentHashMap<String, IpScanResult>,
        online: ConcurrentHashMap<String, IpScanResult>,
        subnetOnline: ConcurrentHashMap<String, Int>,
        progress: AtomicInteger,
    ) {
        if (pending.isNotEmpty()) {
            val batch = HashMap(pending)
            pending.clear()
            batch.values.forEach { result ->
                online[result.ip] = result
                val base = result.ip.substringBeforeLast('.')
                subnetOnline[base] = (subnetOnline[base] ?: 0) + 1
            }
        }
        val done = progress.get()
        _ipScan.update { it.copy(done = done, version = it.version + 1) }
    }

    fun cancelIpScan() {
        ipScanner?.cancel()
        ipScanJob?.cancel()
        ipScanJob = null
        ipScanner = null
        _ipScan.update { it.copy(scanning = false) }
    }

    // ------------------------------------------------------------ Ping 扫描

    fun startPingScan(start: String, end: String) {
        if (_pingScan.value.scanning) return

        val from = start.trim()
        val to = end.trim()
        val startLong = Ip.toLong(from)
        val endLong = Ip.toLong(to)
        if (startLong == null || endLong == null) {
            _pingScan.update { it.copy(error = "起止 IP 格式不正确") }
            return
        }
        if (endLong < startLong) {
            _pingScan.update { it.copy(error = "结束 IP 不能小于起始 IP") }
            return
        }
        val totalLong = endLong - startLong + 1
        if (totalLong > MAX_PING_SCAN) {
            _pingScan.update { it.copy(error = "单次最多 Ping $MAX_PING_SCAN 个地址") }
            return
        }
        val total = totalLong.toInt()

        _pingScan.value = PingScanUiState(
            scanning = true,
            startIp = from,
            endIp = to,
            done = 0,
            total = total,
            results = emptyMap(),
            error = null,
        )

        pingScanJob = viewModelScope.launch {
            val scanner = PingScanner()
            pingScanner = scanner
            val pending = ConcurrentHashMap<String, PingHost>()
            val progress = AtomicInteger(0)
            val flusher = launch {
                while (isActive) {
                    delay(120)
                    flushPingScan(pending, progress, total)
                }
            }
            try {
                withContext(Dispatchers.IO) {
                    scanner.scanRange(
                        startLong = startLong,
                        endLong = endLong,
                        onResult = { _, result -> pending[result.ip] = result },
                        onProgress = { done, _ -> progress.set(done) },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                _pingScan.update { it.copy(error = t.message ?: "Ping 扫描失败") }
            } finally {
                flusher.cancel()
                if (pingScanner === scanner) {
                    flushPingScan(pending, progress, total)
                    pingScanner = null
                    if (isActive) _pingScan.update { it.copy(scanning = false, done = it.total) }
                }
            }
        }
    }

    private fun flushPingScan(
        pending: ConcurrentHashMap<String, PingHost>,
        progress: AtomicInteger,
        total: Int,
    ) {
        val batch = if (pending.isEmpty()) {
            emptyMap()
        } else {
            HashMap(pending).also { pending.clear() }
        }
        _pingScan.update {
            it.copy(
                results = if (batch.isEmpty()) it.results else it.results + batch,
                done = progress.get().coerceIn(0, total),
            )
        }
    }

    fun cancelPingScan() {
        pingScanner?.cancel()
        pingScanJob?.cancel()
        pingScanJob = null
        pingScanner = null
        _pingScan.update { it.copy(scanning = false) }
    }

    /** 把扫描到的在线 IP 交给手动添加流程，探测协议后进入设备列表。 */
    fun addScannedDevice(ip: String) {
        addDeviceByIp(ip, "", "")
    }

    // ------------------------------------------------------------ 批量下发

    private data class BatchJobItem(
        val device: Device,
        val newIp: String = "",
        val action: suspend (LocalInterface) -> SadpResult,
    )

    fun applyBatch(
        assignments: List<IpPlanner.Assignment>,
        netmask: String,
        gateway: String,
        dhcp: Boolean,
        password: String,
        useSavedCredentials: Boolean = false,
    ) {
        if (_state.value.batch?.running == true) return
        if (assignments.isEmpty()) return
        if (!useSavedCredentials && password.isBlank()) {
            _state.update { it.copy(error = "请输入设备密码") }
            return
        }
        if (useSavedCredentials) {
            val missing = assignments.count { store.credentialsFor(it.device)?.password.isNullOrBlank() }
            if (missing > 0) {
                _state.update { it.copy(error = "有 $missing 台设备未保存密码，请先单独连接一次或改用统一密码") }
                return
            }
        }
        if (assignments.any { !it.device.supportsSadpBatch }) {
            _state.update { it.copy(error = "批量改 IP 仅支持已获取 MAC 的海康设备") }
            return
        }
        if (assignments.size > MAX_BATCH) {
            _state.update { it.copy(error = "单次最多批量修改 $MAX_BATCH 台") }
            return
        }

        val items = assignments.map { assignment ->
            val device = assignment.device
            val devicePassword = if (useSavedCredentials) {
                store.credentialsFor(device)?.password.orEmpty()
            } else {
                password
            }
            BatchJobItem(device, assignment.newIp) { iface ->
                SadpClient(iface, timeoutMs = 4_000).updateNetwork(
                    mac = device.mac,
                    password = devicePassword,
                    ip = assignment.newIp,
                    netmask = netmask,
                    gateway = gateway,
                    dhcp = dhcp,
                    commandPort = device.sdkPort,
                    targetIp = device.ip,
                )
            }
        }
        startBatch(items, BatchKind.IP)
    }

    fun applyBatchActivate(devices: List<Device>, password: String) {
        if (_state.value.batch?.running == true) return
        if (devices.isEmpty()) return
        if (password.isBlank()) {
            _state.update { it.copy(error = "请输入激活密码") }
            return
        }
        if (devices.any { !it.supportsSadpBatch }) {
            _state.update { it.copy(error = "批量激活仅支持海康设备") }
            return
        }
        if (devices.size > MAX_BATCH) {
            _state.update { it.copy(error = "单次最多激活 $MAX_BATCH 台") }
            return
        }
        runCatching { validatePassword(password) }.onFailure { error ->
            _state.update { it.copy(error = error.message ?: "密码不符合要求") }
            return
        }

        val items = devices.map { device ->
            BatchJobItem(device) { iface ->
                SadpClient(iface, timeoutMs = 4_000).activate(
                    mac = device.mac,
                    password = password,
                    targetIp = device.ip,
                )
            }
        }
        startBatch(items, BatchKind.ACTIVATE)
    }

    fun applyBatchTimeSync(devices: List<Device>) = startOnvifBatch(devices, BatchKind.TIME_SYNC)

    fun applyBatchReboot(devices: List<Device>) = startOnvifBatch(devices, BatchKind.REBOOT)

    private fun startOnvifBatch(devices: List<Device>, kind: BatchKind) {
        if (_state.value.batch?.running == true) return
        if (devices.isEmpty()) {
            _state.update { it.copy(error = "请先选择设备") }
            return
        }
        if (devices.size > MAX_BATCH) {
            _state.update { it.copy(error = "单次最多操作 $MAX_BATCH 台") }
            return
        }

        batchCancelled = false
        _state.update {
            it.copy(batch = BatchState(running = true, total = devices.size, kind = kind), error = null)
        }

        batchJob = viewModelScope.launch {
            val results = ArrayList<BatchResult>(devices.size)
            for ((index, device) in devices.withIndex()) {
                if (!isActive || batchCancelled) break

                val outcome = withContext(Dispatchers.IO) {
                    runCatching {
                        val credentials = store.credentialsFor(device)
                            ?: error("未保存密码，请先单独连接一次")
                        val xaddr = device.onvifXAddr ?: error("该设备没有 ONVIF 地址")
                        val client = OnvifClient(xaddr, credentials.username, credentials.password)
                        when (kind) {
                            BatchKind.TIME_SYNC -> {
                                client.setSystemDateAndTime()
                                "校时成功"
                            }
                            BatchKind.REBOOT -> {
                                client.systemReboot()
                                "已发送重启指令"
                            }
                            else -> error("不支持的批量操作")
                        }
                    }
                }

                results.add(
                    BatchResult(
                        ip = device.ip,
                        newIp = "",
                        success = outcome.isSuccess,
                        message = outcome.getOrElse { it.message ?: "操作失败" },
                    ),
                )
                _state.update {
                    it.copy(
                        batch = it.batch?.copy(
                            done = index + 1,
                            current = device.ip,
                            results = results.toList(),
                        ),
                    )
                }
                delay(BATCH_INTERVAL_MS)
            }

            if (!isActive) return@launch
            _state.update { it.copy(batch = it.batch?.copy(running = false, current = "")) }
        }
    }

    private fun startBatch(items: List<BatchJobItem>, kind: BatchKind) {
        batchCancelled = false
        _state.update {
            it.copy(batch = BatchState(running = true, total = items.size, kind = kind), error = null)
        }

        batchJob = viewModelScope.launch {
            val interfaces = withContext(Dispatchers.IO) { NetInterfaces.ipv4() }
            if (interfaces.isEmpty()) {
                _state.update {
                    it.copy(batch = it.batch?.copy(running = false), error = "没有可用的局域网网卡")
                }
                return@launch
            }

            val results = ArrayList<BatchResult>(items.size)
            for ((index, item) in items.withIndex()) {
                if (!isActive || batchCancelled) break
                val device = item.device
                val mask = device.network?.netmask?.takeIf { Ip.isValid(it) } ?: "255.255.255.0"
                val iface = interfaces.firstOrNull { Ip.sameSubnet(it.hostAddress, device.ip, mask) }
                    ?: interfaces.first()

                val result = withContext(Dispatchers.IO) {
                    runCatching { item.action(iface) }
                        .getOrElse { SadpResult(false, "error", it.message ?: "下发失败") }
                }

                results.add(
                    BatchResult(
                        ip = device.ip,
                        newIp = item.newIp,
                        success = result.success,
                        message = if (result.success) "已下发" else result.message,
                    ),
                )
                _state.update {
                    it.copy(
                        batch = it.batch?.copy(
                            done = index + 1,
                            current = device.ip,
                            results = results.toList(),
                        ),
                    )
                }

                delay(BATCH_INTERVAL_MS)
            }

            if (!isActive) return@launch
            _state.update { it.copy(batch = it.batch?.copy(running = false, current = "")) }
        }
    }

    fun cancelBatch() {
        batchCancelled = true
        batchJob?.cancel()
        batchJob = null
        _state.update { it.copy(batch = it.batch?.copy(running = false, current = "")) }
    }

    // ------------------------------------------------------------ 设备操作

    suspend fun refreshDevice(device: Device, username: String, password: String): Result<Device> =
        withContext(Dispatchers.IO) {
            runCatching {
                val xaddr = device.onvifXAddr ?: error("该设备没有可用的 ONVIF 地址")
                val client = OnvifClient(xaddr, username, password)
                val info = client.getDeviceInformation()
                val interfaces = runCatching { client.getNetworkInterfaces() }.getOrDefault(emptyList())
                val iface = interfaces.firstOrNull()
                val ptzInfo = runCatching { client.getPtzInfo() }.getOrNull()

                val updated = device.copy(
                    name = device.name.ifBlank { info.model },
                    model = info.model.ifBlank { device.model },
                    firmware = info.firmwareVersion.ifBlank { device.firmware },
                    serial = info.serialNumber.ifBlank { device.serial },
                    mac = device.mac.ifBlank { iface?.hwAddress.orEmpty() },
                    ptzSupported = ptzInfo?.supported ?: device.ptzSupported,
                    ptzZoom = ptzInfo?.zoom ?: device.ptzZoom,
                    ptzXAddr = ptzInfo?.xaddr ?: device.ptzXAddr,
                    network = iface?.let {
                        NetworkConfig(
                            dhcp = it.dhcp,
                            ip = it.ip,
                            netmask = it.netmask,
                            gateway = device.network?.gateway.orEmpty(),
                        )
                    } ?: device.network,
                )
                replaceDevice(updated)
                updated
            }
        }

    /** TCP 延迟 / 丢包测试。 */
    suspend fun pingDevice(device: Device): Result<PingResult> = withContext(Dispatchers.IO) {
        runCatching {
            val ports = listOf(device.httpPort, device.rtspPort, device.sdkPort)
                .filter { it in 1..65535 }
                .distinct()
            TcpPing.ping(device.ip, ports)
        }
    }

    /** 任意 IP / 域名的 Ping（ICMP 优先，失败退回 TCP）。 */
    suspend fun pingAddress(target: String): Result<HostPingResult> = withContext(Dispatchers.IO) {
        runCatching {
            val value = target.trim()
            if (value.isEmpty()) error("请输入 IP 或域名")
            if (value.length > 253 || value.startsWith("-") || value.any { it.isWhitespace() }) {
                error("地址格式不正确")
            }
            HostPing.ping(value)
        }
    }

    /** 海康 ISAPI 的 SD 卡 / 硬盘信息；其他品牌暂不提供。 */
    suspend fun loadStorage(
        device: Device,
        username: String,
        password: String,
    ): Result<StorageInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            if (device.vendor != Vendor.HIKVISION) return@runCatching null
            HikvisionStorage.fetch(
                ip = device.ip,
                port = device.httpPort,
                https = device.httpPort == 443 || device.httpPort == 8443,
                username = username,
                password = password,
            )
        }
    }

    /**
     * 海康优先走 SADP（不依赖 ONVIF 是否开启），其他品牌走 ONVIF SetNetworkInterfaces。
     */
    suspend fun applyNetwork(
        device: Device,
        username: String,
        password: String,
        config: NetworkConfig,
        devicePassword: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!Ip.isValid(config.ip)) error("IP 地址格式不正确")
            if (config.dhcp) {
                if (config.ip.isBlank()) error("请先填写一个期望的 IP")
            } else {
                if (!Ip.isValid(config.netmask)) error("子网掩码格式不正确")
                if (config.gateway.isNotBlank() && !Ip.isValid(config.gateway)) error("网关格式不正确")
                if (config.gateway.isNotBlank() && !Ip.sameSubnet(config.ip, config.gateway, config.netmask)) {
                    error("IP 与网关不在同一网段")
                }
            }

            val xaddr = device.onvifXAddr
            when {
                device.vendor == Vendor.HIKVISION && device.mac.isNotBlank() -> {
                    val iface = localInterfaceFor(device)
                        ?: error("没有找到与设备同网段的网卡，请先连接设备所在网络")
                    val result = SadpClient(iface).updateNetwork(
                        mac = device.mac,
                        password = devicePassword.ifBlank { password },
                        ip = config.ip,
                        netmask = config.netmask.ifBlank { "255.255.255.0" },
                        gateway = config.gateway,
                        dhcp = config.dhcp,
                        commandPort = device.sdkPort,
                        targetIp = device.ip,
                    )
                    if (!result.success) error(result.message)
                    "网络参数已下发，设备可能断开连接并以新 IP 上线"
                }

                xaddr != null -> {
                    val client = OnvifClient(xaddr, username, password)
                    val iface = client.getNetworkInterfaces().firstOrNull()
                        ?: error("设备没有返回可配置的网卡")
                    client.setNetworkInterface(iface.token, config.ip, config.prefixLength, config.dhcp)
                    "网络参数已下发，设备可能断开连接并以新 IP 上线"
                }

                else -> error("该设备不支持远程修改网络参数，请使用厂商工具或先开启 ONVIF")
            }
        }
    }

    suspend fun activateDevice(device: Device, newPassword: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (device.vendor != Vendor.HIKVISION) error("当前版本仅支持海康设备通过 SADP 激活")
                if (device.mac.isBlank()) error("缺少设备 MAC，无法发送激活指令")
                validatePassword(newPassword)

                val iface = localInterfaceFor(device)
                    ?: error("没有找到与设备同网段的网卡，请先连接设备所在网络")
                val result = SadpClient(iface).activate(device.mac, newPassword, targetIp = device.ip)
                if (!result.success) error(result.message)
                "激活成功，请使用新密码登录设备"
            }
        }

    // ------------------------------------------------------------ 预览 / PTZ / 抓图

    suspend fun loadProfiles(
        device: Device,
        username: String,
        password: String,
    ): Result<List<OnvifProfile>> = withContext(Dispatchers.IO) {
        runCatching {
            val xaddr = device.onvifXAddr ?: error("该设备没有 ONVIF 地址")
            OnvifClient(xaddr, username, password).getProfiles()
        }
    }

    suspend fun resolveRtspUri(
        device: Device,
        username: String,
        password: String,
        profileToken: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        val onvifUri = device.onvifXAddr?.let { xaddr ->
            runCatching {
                val client = OnvifClient(xaddr, username, password)
                val token = profileToken ?: client.getProfiles().firstOrNull()?.token
                    ?: error("设备没有码流配置")
                client.getStreamUri(token)
            }.getOrNull()
        }
        val uri = onvifUri ?: Rtsp.defaultUri(device)
        if (uri == null) {
            Result.failure(IllegalStateException("该设备没有可用的 RTSP 地址，请先通过 Web 页面开启 ONVIF"))
        } else {
            Result.success(Rtsp.withCredentials(uri, username, password))
        }
    }

    suspend fun ptzMove(
        device: Device,
        username: String,
        password: String,
        profileToken: String?,
        pan: Float,
        tilt: Float,
        zoom: Float,
        includeZoom: Boolean = true,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (device.vigiOpenApi) {
                val port = device.openApiPort.takeIf { it > 0 } ?: VigiOpenApiClient.DEFAULT_PORT
                val client = VigiOpenApiClient(device.ip, port, username, password).login()
                val coord = when {
                    pan > 0.01f -> "x"
                    pan < -0.01f -> "-x"
                    tilt > 0.01f -> "y"
                    tilt < -0.01f -> "-y"
                    zoom > 0.01f -> "z"
                    zoom < -0.01f -> "-z"
                    else -> return@runCatching
                }
                client.cruiseMove(coord, 0.5f)
            } else {
                val token = profileToken ?: error("缺少码流配置")
                val xaddr = device.ptzXAddr ?: device.onvifXAddr ?: error("该设备不支持 ONVIF 云台")
                OnvifClient(xaddr, username, password)
                    .continuousMove(token, pan, tilt, zoom, includeZoom)
            }
        }
    }

    suspend fun ptzStop(
        device: Device,
        username: String,
        password: String,
        profileToken: String?,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (device.vigiOpenApi) {
                val port = device.openApiPort.takeIf { it > 0 } ?: VigiOpenApiClient.DEFAULT_PORT
                VigiOpenApiClient(device.ip, port, username, password).login().stopMove()
            } else {
                val token = profileToken ?: error("缺少码流配置")
                val xaddr = device.ptzXAddr ?: device.onvifXAddr ?: error("该设备不支持 ONVIF 云台")
                OnvifClient(xaddr, username, password).stopPtz(token)
            }
        }
    }

    /**
     * 先查 ONVIF 云台；不支持时回退 VIGI OpenAPI（端口 20443）。
     */
    suspend fun loadPtzInfo(
        device: Device,
        username: String,
        password: String,
    ): Result<OnvifPtzInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val onvifInfo = device.onvifXAddr?.let { xaddr ->
                runCatching { OnvifClient(xaddr, username, password).getPtzInfo() }.getOrNull()
            }

            if (onvifInfo?.supported == true) {
                replaceDevice(
                    device.copy(
                        ptzSupported = true,
                        ptzZoom = onvifInfo.zoom,
                        ptzXAddr = onvifInfo.xaddr,
                    ),
                )
                return@runCatching onvifInfo
            }

            val port = when {
                device.openApiPort > 0 -> device.openApiPort
                device.vendor == Vendor.TPLINK -> VigiOpenApiClient.DEFAULT_PORT
                else -> 0
            }
            if (port == 0) {
                val empty = onvifInfo ?: OnvifPtzInfo(supported = false)
                replaceDevice(device.copy(ptzSupported = empty.supported, ptzZoom = empty.zoom))
                return@runCatching empty
            }

            val client = VigiOpenApiClient(
                host = device.ip,
                port = port,
                username = username,
                password = password,
                connectTimeoutMs = 1_500,
                readTimeoutMs = 3_000,
            ).login()
            val info = client.getDeviceInfo()
            val ptz = runCatching { client.getPtzCapability() }.getOrNull()

            val updated = device.copy(
                vendor = Vendor.TPLINK,
                model = info.model.ifBlank { device.model },
                firmware = info.firmware.ifBlank { device.firmware },
                serial = info.serial.ifBlank { device.serial },
                mac = info.mac.ifBlank { device.mac },
                vigiOpenApi = true,
                openApiPort = port,
                ptzSupported = ptz?.supported == true,
                ptzZoom = ptz?.zoom == true,
            )
            replaceDevice(updated)

            ptz ?: OnvifPtzInfo(supported = false)
        }
    }

    suspend fun loadPresets(
        device: Device,
        username: String,
        password: String,
        profileToken: String?,
    ): Result<List<OnvifPreset>> = withContext(Dispatchers.IO) {
        runCatching {
            if (device.vigiOpenApi) {
                val port = device.openApiPort.takeIf { it > 0 } ?: VigiOpenApiClient.DEFAULT_PORT
                VigiOpenApiClient(device.ip, port, username, password).login().getPresets()
            } else {
                val token = profileToken ?: return@runCatching emptyList()
                val xaddr = device.ptzXAddr ?: device.onvifXAddr ?: error("没有 PTZ 服务地址")
                OnvifClient(xaddr, username, password).getPresets(token)
            }
        }
    }

    suspend fun gotoPreset(
        device: Device,
        username: String,
        password: String,
        profileToken: String?,
        presetToken: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (device.vigiOpenApi) {
                val port = device.openApiPort.takeIf { it > 0 } ?: VigiOpenApiClient.DEFAULT_PORT
                VigiOpenApiClient(device.ip, port, username, password).login().gotoPreset(presetToken)
            } else {
                val token = profileToken ?: error("缺少码流配置")
                val xaddr = device.ptzXAddr ?: device.onvifXAddr ?: error("没有 PTZ 服务地址")
                OnvifClient(xaddr, username, password).gotoPreset(token, presetToken)
            }
        }
    }

    suspend fun captureSnapshot(
        device: Device,
        username: String,
        password: String,
        profileToken: String?,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val xaddr = device.onvifXAddr ?: error("该设备不支持 ONVIF 抓图")
            val client = OnvifClient(xaddr, username, password)
            val token = profileToken ?: client.getProfiles().firstOrNull()?.token
                ?: error("没有可用的码流")
            val snapshotUri = client.getSnapshotUri(token) ?: error("设备没有返回抓图地址")
            val bytes = SnapshotClient.fetch(snapshotUri, username, password)

            val root = getApplication<Application>().getExternalFilesDir("snapshots")
                ?: error("存储不可用")
            if (!root.exists()) root.mkdirs()
            val file = File(root, "snapshot_${System.currentTimeMillis()}.jpg")
            file.writeBytes(bytes)
            file
        }
    }

    // ------------------------------------------------------------ 导出

    suspend fun exportCsv(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val devices = _state.value.devices.sortedWith(
                compareBy<Device> { Ip.toLong(it.ip) ?: Long.MAX_VALUE }.thenBy { it.ip },
            )
            val csv = buildCsv(devices)
            val resolver = getApplication<Application>().contentResolver
            val stream = resolver.openOutputStream(uri) ?: error("无法写入文件")
            stream.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
            devices.size
        }
    }

    private fun buildCsv(devices: List<Device>): String = buildString {
        append('\uFEFF')
        append("IP,MAC,厂商,型号,固件,序列号,激活状态,HTTP端口,SDK端口,备注,收藏,发现协议\n")
        devices.forEach { device ->
            val row = listOf(
                device.ip,
                device.mac,
                device.vendor.label,
                device.model,
                device.firmware,
                device.serial,
                when (device.activated) {
                    true -> "已激活"
                    false -> "未激活"
                    null -> "未知"
                },
                device.httpPort.toString(),
                device.sdkPort.toString(),
                device.note,
                if (device.favorite) "是" else "否",
                device.sources.joinToString("/") { it.label },
            )
            append(row.joinToString(",") { escapeCsv(it) })
            append('\n')
        }
    }

    private fun escapeCsv(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }

    // ------------------------------------------------------------ 内部工具

    private fun replaceDevice(device: Device) {
        _state.update { current ->
            current.copy(
                devices = current.devices.map {
                    if (it.id == device.id || it.ip == device.ip) device else it
                },
            )
        }
    }

    private fun flushDevices(queue: ConcurrentLinkedQueue<Device>) {
        if (queue.isEmpty()) return
        val batch = ArrayList<Device>(queue.size)
        while (true) {
            batch.add(queue.poll() ?: break)
        }
        if (batch.isEmpty()) return
        _state.update { current -> current.copy(devices = mergeDevices(current.devices, batch)) }
    }

    /** O(n + m) 合并：先建 IP / MAC 索引，再逐条合并。 */
    private fun mergeDevices(existing: List<Device>, incoming: List<Device>): List<Device> {
        if (incoming.isEmpty()) return existing

        val result = existing.toMutableList()
        val byMac = HashMap<String, Int>(result.size)
        val byIp = HashMap<String, Int>(result.size)
        result.forEachIndexed { index, device ->
            if (device.mac.isNotBlank()) byMac[device.mac.uppercase()] = index
            byIp[device.ip] = index
        }

        for (device in incoming) {
            val macKey = device.mac.takeIf { it.isNotBlank() }?.uppercase()
            val index = macKey?.let { byMac[it] } ?: byIp[device.ip]

            if (index == null) {
                val newIndex = result.size
                result.add(device)
                macKey?.let { byMac[it] = newIndex }
                byIp[device.ip] = newIndex
            } else {
                val merged = Device.merge(result[index], device)
                result[index] = merged
                if (merged.mac.isNotBlank()) byMac[merged.mac.uppercase()] = index
                byIp[merged.ip] = index
            }
        }
        return result
    }

    private fun localInterfaceFor(device: Device): LocalInterface? {
        val mask = device.network?.netmask?.takeIf { Ip.isValid(it) } ?: "255.255.255.0"
        val all = NetInterfaces.ipv4()
        return all.firstOrNull { Ip.sameSubnet(it.hostAddress, device.ip, mask) } ?: all.firstOrNull()
    }

    private fun validatePassword(password: String) {
        if (password.length !in 8..16) error("密码长度需为 8-16 位")
        val types = listOf(
            password.any(Char::isDigit),
            password.any(Char::isLowerCase),
            password.any(Char::isUpperCase),
            password.any { !it.isLetterOrDigit() },
        ).count { it }
        if (types < 2) error("密码需包含数字、大小写字母、符号中的至少两类")
    }

    companion object {
        private const val FLUSH_INTERVAL_MS = 200L
        private const val PROGRESS_INTERVAL_MS = 250L
        private const val BATCH_INTERVAL_MS = 150L
        private const val HOST_FLUSH_INTERVAL_MS = 300L
        private const val HOST_SCAN_TOTAL = 254
        private const val MAX_BATCH = 100
        private const val MAX_IP_SCAN = 16_777_216
        private const val MAX_PING_SCAN = 4096

        private val SUSPECTED_CAMERA_PORTS = setOf(554, 2020, 20443, 34567, 37777)
        private val WEB_PORTS = setOf(80, 443, 8000, 8001, 8080, 8443)
    }
}
