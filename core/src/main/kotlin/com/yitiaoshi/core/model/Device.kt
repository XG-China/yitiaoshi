package com.yitiaoshi.core.model

/** 设备厂商。ONVIF 表示只知道它是标准 ONVIF 设备，未识别出具体品牌。 */
enum class Vendor(val label: String) {
    HIKVISION("海康威视"),
    DAHUA("大华"),
    TPLINK("TP-LINK"),
    ONVIF("ONVIF 设备"),
    OTHER("其他");

    companion object {
        /** 根据型号 / 硬件标识猜测厂商。 */
        fun guess(vararg hints: String?): Vendor {
            val text = hints.filterNotNull().joinToString(" ").uppercase()
            return when {
                text.contains("TAPO") ||
                    text.contains("TP-LINK") ||
                    text.contains("TPLINK") ||
                    text.contains("VIGI") ||
                    text.contains("KASA") -> TPLINK
                text.contains("HIKVISION") || text.contains("HIK") || text.contains("DS-") -> HIKVISION
                text.contains("DAHUA") || text.contains("DH-") || text.contains("IPC-H") -> DAHUA
                else -> ONVIF
            }
        }
    }
}

/** 发现的来源协议。 */
enum class DiscoveryProtocol(val label: String) {
    ONVIF_WS("ONVIF"),
    SADP("SADP"),
    DAHUA_DHIP("DHIP"),
    SUBNET_SCAN("网段扫描"),
    VIGI_ODP("VIGI ODP"),
}

data class NetworkConfig(
    val dhcp: Boolean = false,
    val ip: String = "",
    val netmask: String = "255.255.255.0",
    val gateway: String = "",
    val dns: String = "",
) {
    val prefixLength: Int
        get() = com.yitiaoshi.core.util.Ip.prefixLength(netmask) ?: 24
}

/**
 * 统一的设备模型。三种发现协议的结果都会归一到这个结构。
 */
data class Device(
    val ip: String,
    val vendor: Vendor = Vendor.ONVIF,
    val mac: String = "",
    val name: String = "",
    val model: String = "",
    val firmware: String = "",
    val serial: String = "",
    val httpPort: Int = 80,
    val sdkPort: Int = 8000,
    val rtspPort: Int = 554,
    val activated: Boolean? = null,
    val network: NetworkConfig? = null,
    /** ONVIF 设备服务地址，例如 http://192.168.1.64/onvif/device_service */
    val onvifXAddr: String? = null,
    /** ONVIF 云台服务地址，可能与设备服务不同 */
    val ptzXAddr: String? = null,
    val ptzSupported: Boolean = false,
    val ptzZoom: Boolean = false,
    /** 是否已通过 VIGI OpenAPI 认证成功 */
    val vigiOpenApi: Boolean = false,
    val openApiPort: Int = 0,
    val sources: Set<DiscoveryProtocol> = emptySet(),
    val extra: Map<String, String> = emptyMap(),
    /** 本地备注，仅保存在手机端 */
    val note: String = "",
    /** 本地收藏 */
    val favorite: Boolean = false,
) {
    /** 优先用 MAC 作为稳定 ID，没有 MAC 时退回 IP。 */
    val id: String get() = mac.ifBlank { ip }

    val displayName: String
        get() = name.ifBlank { model.ifBlank { serial.ifBlank { ip } } }

    val hasOnvif: Boolean get() = onvifXAddr != null || sources.contains(DiscoveryProtocol.ONVIF_WS)

    /** 是否可以通过 SADP 批量改 IP（需要 MAC）。 */
    val supportsSadpBatch: Boolean
        get() = vendor == Vendor.HIKVISION && mac.isNotBlank()

    val webUrl: String
        get() = when (httpPort) {
            443 -> "https://$ip"
            8443 -> "https://$ip:8443"
            80 -> "http://$ip"
            else -> "http://$ip:$httpPort"
        }

    fun isSameDevice(other: Device): Boolean =
        (mac.isNotBlank() && mac.equals(other.mac, ignoreCase = true)) || ip == other.ip

    companion object {
        /** 合并同一台设备的多次发现结果，保留更完整的信息。 */
        fun merge(old: Device, new: Device): Device = old.copy(
            vendor = when {
                old.vendor == Vendor.ONVIF -> new.vendor
                new.vendor == Vendor.ONVIF -> old.vendor
                else -> old.vendor
            },
            mac = old.mac.ifBlank { new.mac },
            name = old.name.ifBlank { new.name },
            model = old.model.ifBlank { new.model },
            firmware = old.firmware.ifBlank { new.firmware },
            serial = old.serial.ifBlank { new.serial },
            httpPort = if (old.httpPort == 80 && new.httpPort != 80) new.httpPort else old.httpPort,
            sdkPort = if (old.sdkPort == 8000 && new.sdkPort != 8000) new.sdkPort else old.sdkPort,
            activated = new.activated ?: old.activated,
            network = old.network ?: new.network,
            onvifXAddr = old.onvifXAddr ?: new.onvifXAddr,
            ptzXAddr = old.ptzXAddr ?: new.ptzXAddr,
            ptzSupported = old.ptzSupported || new.ptzSupported,
            ptzZoom = old.ptzZoom || new.ptzZoom,
            vigiOpenApi = old.vigiOpenApi || new.vigiOpenApi,
            openApiPort = if (old.openApiPort != 0) old.openApiPort else new.openApiPort,
            sources = old.sources + new.sources,
            extra = old.extra + new.extra,
            note = old.note.ifBlank { new.note },
            favorite = old.favorite || new.favorite,
        )
    }
}
