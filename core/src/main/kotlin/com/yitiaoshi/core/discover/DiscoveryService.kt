package com.yitiaoshi.core.discover

import com.yitiaoshi.core.hik.SadpProtocol
import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.net.LocalInterface
import com.yitiaoshi.core.net.NetInterfaces
import java.util.concurrent.ConcurrentHashMap

/**
 * 三种发现协议并行扫描并合并结果。
 *
 * 每次扫描都会在不同网卡上同时发 WS-Discovery / SADP / DHIP 探针，
 * 谁先回包就先通过 [emit] 抛给 UI，扫描结束后返回完整列表。
 */
class DiscoveryService(
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val interfaces: List<LocalInterface> = NetInterfaces.ipv4(),
) {

    fun scan(emit: (Device) -> Unit): List<Device> {
        if (interfaces.isEmpty()) return emptyList()

        val merged = ConcurrentHashMap<String, Device>()

        fun accept(device: Device) {
            val updated = merged.compute(device.ip) { _, old ->
                if (old == null) device else Device.merge(old, device)
            }
            if (updated != null) emit(updated)
        }

        val workers = ArrayList<Thread>()
        for (iface in interfaces) {
            workers += worker("ws-${iface.name}") { WsDiscovery.scan(iface, timeoutMs, ::accept) }
            workers += worker("sadp-${iface.name}") { SadpProtocol.scan(iface, timeoutMs, ::accept) }
            workers += worker("dahua-${iface.name}") { DahuaDiscovery.scan(iface, timeoutMs, ::accept) }
            workers += worker("vigi-${iface.name}") { VigiDiscovery.scan(iface, timeoutMs, ::accept) }
        }

        workers.forEach { it.start() }
        workers.forEach { it.join(timeoutMs + JOIN_GRACE_MS) }

        return merged.values.sortedWith(
            compareBy<Device>({ if (it.activated == false) 0 else 1 }, { it.vendor.ordinal }, { it.ip }),
        )
    }

    private fun worker(name: String, block: () -> Unit): Thread =
        Thread(block, name).apply { isDaemon = true }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 3_000L
        private const val JOIN_GRACE_MS = 1_500L
    }
}
