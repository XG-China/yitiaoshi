package com.yitiaoshi.core.net

import java.io.Closeable
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException

/**
 * 在一个网卡上收发的 UDP 探针。
 *
 * 用临时端口发送，设备会把回复发回源端口，所以不需要占用 3702 / 37020。
 * 绑定到指定网卡地址可以保证单播探针从正确的出口出去（有 VPN / 双卡时很关键）。
 *
 * Android 侧做组播发现前需要持有 WifiManager.MulticastLock。
 */
class UdpProbe(
    local: LocalInterface,
    ttl: Int = 4,
) : Closeable {

    private val socket: MulticastSocket = MulticastSocket(null).apply {
        reuseAddress = true
        val bound = runCatching { bind(InetSocketAddress(local.address, 0)) }.isSuccess
        if (!bound) runCatching { bind(InetSocketAddress(0)) }
        runCatching { networkInterface = NetworkInterface.getByInetAddress(local.address) }
        runCatching { timeToLive = ttl }
        broadcast = true
        soTimeout = 200
    }

    fun send(payload: ByteArray, host: String, port: Int) {
        val packet = DatagramPacket(payload, payload.size, InetAddress.getByName(host), port)
        runCatching { socket.send(packet) }
    }

    /** 在 [durationMs] 内持续接收，每收到一个报文回调一次。 */
    fun receive(durationMs: Long, onPacket: (ByteArray, InetAddress) -> Unit) {
        val deadline = System.currentTimeMillis() + durationMs
        val buffer = ByteArray(65535)
        while (System.currentTimeMillis() < deadline) {
            try {
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet)
                onPacket(packet.data.copyOf(packet.length), packet.address)
            } catch (_: SocketTimeoutException) {
                // 继续等，直到整体超时
            } catch (_: Throwable) {
                if (socket.isClosed) return
            }
        }
    }

    override fun close() {
        runCatching { socket.close() }
    }
}
