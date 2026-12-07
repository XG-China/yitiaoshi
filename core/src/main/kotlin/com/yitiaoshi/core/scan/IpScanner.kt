package com.yitiaoshi.core.scan

import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class IpScanResult(
    val ip: String,
    val online: Boolean,
    val openPorts: List<Int>,
    val latencyMs: Long,
)

/**
 * 纯 TCP 的局域网 IP 扫描。
 *
 * Android 不允许普通应用直接发 ICMP，所以用摄像头常见端口做存活探测：
 * 任意一个端口能建立 TCP 连接就认为在线，并记录端口和耗时。
 */
class IpScanner(
    private val ports: IntArray = DEFAULT_PORTS,
    private val connectTimeoutMs: Int = 300,
    private val concurrency: Int = 64,
) {

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    fun scan(
        targets: List<String>,
        onResult: (IpScanResult) -> Unit,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<IpScanResult> {
        if (targets.isEmpty()) return emptyList()

        val results = ConcurrentHashMap<String, IpScanResult>(targets.size)
        val next = AtomicInteger(0)
        val done = AtomicInteger(0)
        val workers = ArrayList<Thread>()

        val workerCount = concurrency.coerceIn(1, targets.size)
        repeat(workerCount) {
            val worker = Thread {
                while (!cancelled) {
                    val index = next.getAndIncrement()
                    if (index >= targets.size) break

                    val result = probe(targets[index])
                    results[result.ip] = result
                    onResult(result)

                    val current = done.incrementAndGet()
                    if (current % 8 == 0 || current == targets.size) {
                        onProgress(current, targets.size)
                    }
                }
            }.apply {
                isDaemon = true
                name = "ip-scan-$it"
                start()
            }
            workers.add(worker)
        }

        workers.forEach { runCatching { it.join() } }
        return results.values.toList()
    }

    private fun probe(ip: String): IpScanResult {
        val start = System.nanoTime()
        val open = ArrayList<Int>(2)

        for (port in ports) {
            if (cancelled) break
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(ip, port), connectTimeoutMs)
                    open.add(port)
                }
            } catch (_: Throwable) {
                // 端口关闭或超时，继续试下一个
            }
            if (open.isNotEmpty()) break
        }

        val latency = (System.nanoTime() - start) / 1_000_000
        return IpScanResult(ip = ip, online = open.isNotEmpty(), openPorts = open, latencyMs = latency)
    }

    companion object {
        /** 摄像头常见的 Web / ONVIF / RTSP / SDK 端口。 */
        val DEFAULT_PORTS = intArrayOf(80, 443, 554, 2020, 20443, 8000, 8080, 37777)
    }
}
