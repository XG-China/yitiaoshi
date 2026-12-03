package com.yitiaoshi.core.batch

import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.util.Ip

/**
 * 批量改 IP 的地址规划。纯计算，方便单测。
 */
object IpPlanner {

    data class Assignment(val device: Device, val newIp: String)

    /**
     * 按起始 IP 顺序递增分配。
     *
     * 例：startIp=192.168.1.100，3 台设备 -> .100 / .101 / .102
     */
    fun sequential(
        devices: List<Device>,
        startIp: String,
        netmask: String,
        gateway: String = "",
        occupiedIps: Set<String> = emptySet(),
    ): Result<List<Assignment>> = runCatching {
        require(devices.isNotEmpty()) { "请先选择设备" }
        if (!Ip.isValid(startIp)) error("起始 IP 不合法")
        val prefix = Ip.prefixLength(netmask) ?: error("子网掩码不是连续掩码")
        val mask = Ip.toLong(netmask) ?: error("子网掩码不合法")
        val start = Ip.toLong(startIp) ?: error("起始 IP 不合法")
        val network = start and mask
        val broadcast = network or (0xFFFFFFFFL xor mask)

        val assignments = devices.mapIndexed { index, device ->
            val value = start + index
            if (value > broadcast) error("地址数量超出网段范围，请调整起始 IP")
            if (prefix < 31 && (value == network || value == broadcast)) {
                error("${Ip.fromLong(value)} 是网络地址或广播地址，不能使用")
            }
            Assignment(device, Ip.fromLong(value))
        }

        ensureUnique(assignments)
        ensureNotOccupied(assignments, occupiedIps)
        validateGateway(gateway, netmask, assignments.first().newIp)
        assignments
    }

    /**
     * 保持主机位：只替换网段部分。
     *
     * 例：设备 192.168.1.64 / 192.168.1.65，目标 192.168.0.0/24
     *     -> 192.168.0.64 / 192.168.0.65
     */
    fun preserveHost(
        devices: List<Device>,
        newNetworkCidr: String,
        netmask: String,
        gateway: String = "",
        occupiedIps: Set<String> = emptySet(),
    ): Result<List<Assignment>> = runCatching {
        require(devices.isNotEmpty()) { "请先选择设备" }
        val prefix = Ip.prefixLength(netmask) ?: error("子网掩码不是连续掩码")
        val mask = Ip.toLong(netmask) ?: error("子网掩码不合法")

        val parts = newNetworkCidr.trim().split('/')
        if (parts.size != 2) error("新网段格式应为 192.168.0.0/24")
        val cidrIp = parts[0]
        if (!Ip.isValid(cidrIp)) error("新网段地址不合法")
        val cidrPrefix = parts[1].toIntOrNull() ?: error("新网段前缀不合法")
        if (cidrPrefix !in 0..32) error("新网段前缀需在 0-32 之间")
        if (cidrPrefix != prefix) error("新网段 /$cidrPrefix 与子网掩码 /$prefix 不一致")

        val address = Ip.toLong(cidrIp) ?: error("新网段地址不合法")
        val network = address and mask
        val broadcast = network or (0xFFFFFFFFL xor mask)
        val hostMask = 0xFFFFFFFFL xor mask

        val assignments = devices.map { device ->
            val old = Ip.toLong(device.ip) ?: error("设备 IP 不合法：${device.ip}")
            val value = network or (old and hostMask)
            if (prefix < 31 && (value == network || value == broadcast)) {
                error("设备 ${device.ip} 的主机位对应网络/广播地址，无法保持")
            }
            Assignment(device, Ip.fromLong(value))
        }

        ensureUnique(assignments)
        ensureNotOccupied(assignments, occupiedIps)
        validateGateway(gateway, netmask, assignments.first().newIp)
        assignments
    }

    private fun ensureUnique(assignments: List<Assignment>) {
        val duplicated = assignments.groupBy { it.newIp }.filterValues { it.size > 1 }.keys
        if (duplicated.isNotEmpty()) {
            error("目标 IP 重复：${duplicated.joinToString("、")}")
        }
    }

    private fun ensureNotOccupied(assignments: List<Assignment>, occupiedIps: Set<String>) {
        val conflict = assignments.firstOrNull { it.newIp in occupiedIps } ?: return
        error("目标 IP ${conflict.newIp} 已被其他设备占用")
    }

    private fun validateGateway(gateway: String, netmask: String, firstIp: String) {
        if (gateway.isBlank()) return
        if (!Ip.isValid(gateway)) error("网关格式不正确")
        if (!Ip.sameSubnet(gateway, firstIp, netmask)) {
            error("网关 $gateway 与新 IP 不在同一网段")
        }
    }
}
