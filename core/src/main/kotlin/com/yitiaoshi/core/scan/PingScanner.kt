package com.yitiaoshi.core.scan

import com.yitiaoshi.core.util.Ip
import java.util.concurrent.atomic.AtomicInteger

data class PingHost(
    val ip: String,
    val online: Boolean,
    val latencyMs: Long,
)

/** 对一段连续 IPv4 做 ICMP Ping 扫描（类似 IP 扫描，但只做存活/延迟）。 */
class PingScanner(
    private val concurrency: Int = 32,
    private val timeoutSec: Int = 1,
) {

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    fun scanRange(
        startLong: Long,
        endLong: Long,
        onResult: (index: Int, result: PingHost) -> Unit,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ) {
        val totalLong = endLong - startLong + 1
        if (totalLong <= 0) return
        val total = totalLong.toInt()

        val next = AtomicInteger(0)
        val done = AtomicInteger(0)
        val workers = ArrayList<Thread>()

        repeat(concurrency.coerceIn(1, total)) {
            val worker = Thread {
                while (!cancelled) {
                    val index = next.getAndIncrement()
                    if (index >= total) break
                    val ip = Ip.fromLong(startLong + index)
                    val latency = HostPing.pingOnce(ip, timeoutSec)
                    onResult(index, PingHost(ip = ip, online = latency != null, latencyMs = latency ?: 0L))
                    val current = done.incrementAndGet()
                    if (current % 8 == 0 || current == total) {
                        onProgress(current, total)
                    }
                }
            }.apply {
                isDaemon = true
                name = "ping-scan-$it"
                start()
            }
            workers.add(worker)
        }

        workers.forEach { runCatching { it.join() } }
    }
}
