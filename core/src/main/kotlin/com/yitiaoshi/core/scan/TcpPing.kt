package com.yitiaoshi.core.scan

import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

data class PingResult(
    val host: String,
    val sent: Int,
    val received: Int,
    val minMs: Long,
    val avgMs: Long,
    val maxMs: Long,
) {
    val lossPercent: Int
        get() = if (sent <= 0) 0 else (((sent - received) * 100.0) / sent).toInt()
}

/**
 * 用 TCP 连接做延迟/丢包测试。
 *
 * Android 普通应用没有 raw socket 权限，不能直接发 ICMP；
 * 这里对设备的 HTTP / RTSP / SDK 端口发起短连接：
 *  - 连接成功：算收到
 *  - 端口拒绝（RST）：说明主机在线，也算收到
 *  - 超时 / 不可达：算丢包
 */
object TcpPing {

    fun ping(
        host: String,
        ports: Collection<Int>,
        attempts: Int = 4,
        timeoutMs: Int = 600,
        intervalMs: Long = 150L,
    ): PingResult {
        val validPorts = ports.filter { it in 1..65535 }.distinct()
            .ifEmpty { listOf(80) }
        val count = attempts.coerceIn(1, 10)
        val latencies = ArrayList<Long>(count)

        for (index in 0 until count) {
            probe(host, validPorts, timeoutMs)?.let { latencies.add(it) }
            if (index < count - 1) {
                runCatching { Thread.sleep(intervalMs) }
            }
        }

        val received = latencies.size
        val min = latencies.minOrNull() ?: 0L
        val max = latencies.maxOrNull() ?: 0L
        val avg = if (latencies.isEmpty()) 0L else latencies.average().toLong()
        return PingResult(host, count, received, min, avg, max)
    }

    private fun probe(host: String, ports: List<Int>, timeoutMs: Int): Long? {
        for (port in ports) {
            val start = System.nanoTime()
            try {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                }
                return elapsedMs(start)
            } catch (error: ConnectException) {
                val message = error.message.orEmpty().lowercase()
                if (message.contains("refused") || message.contains("econnrefused")) {
                    return elapsedMs(start)
                }
            } catch (_: SocketTimeoutException) {
                // 该端口超时，换下一个
            } catch (_: Throwable) {
                // 不可达等，换下一个
            }
        }
        return null
    }

    private fun elapsedMs(start: Long): Long =
        ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
}
