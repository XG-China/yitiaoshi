package com.yitiaoshi.core.onvif

data class OnvifDeviceInfo(
    val manufacturer: String = "",
    val model: String = "",
    val firmwareVersion: String = "",
    val serialNumber: String = "",
    val hardwareId: String = "",
)

data class OnvifNetworkInterface(
    val token: String,
    val name: String = "",
    val hwAddress: String = "",
    val enabled: Boolean = true,
    val dhcp: Boolean = false,
    val ip: String = "",
    val prefixLength: Int = 24,
) {
    val netmask: String get() = com.yitiaoshi.core.util.Ip.netmask(prefixLength)
}

data class OnvifProfile(
    val token: String,
    val name: String = "",
    val encoding: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val bitrateKbps: Int = 0,
) {
    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}x$height" else ""
}

/** ONVIF 云台能力。 */
data class OnvifPtzInfo(
    val supported: Boolean = false,
    val xaddr: String? = null,
    val continuous: Boolean = false,
    val relative: Boolean = false,
    val absolute: Boolean = false,
    val zoom: Boolean = false,
    val home: Boolean = false,
)

data class OnvifPreset(
    val token: String,
    val name: String = "",
)

class OnvifException(
    val statusCode: Int,
    message: String,
) : Exception(message)
