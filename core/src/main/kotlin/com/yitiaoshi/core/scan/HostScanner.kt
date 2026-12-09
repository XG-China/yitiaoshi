package com.yitiaoshi.core.scan

import java.io.File
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class HostInfo(
    val ip: String,
    val latencyMs: Long,
    val openPorts: List<Int> = emptyList(),
)

/**
 * 局域网主机发现。
 *
 * 优先调用系统 /system/bin/ping 做 ICMP 探测，能找到手机、路由器、打印机等
 * 没有开放 TCP 端口的设备；ping 不可用时退回常见 TCP 端口探测。
 * 找到主机后再探测一组常见端口，用于推断设备类型。
 */
class HostScanner(
    private val ports: IntArray = CLASSIFY_PORTS,
    private val pingTimeoutSec: Int = 1,
    private val portTimeoutMs: Int = 120,
    private val concurrency: Int = 32,
) {

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    fun sweep(
        base: String,
        from: Int = 1,
        to: Int = 254,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        onHost: (HostInfo) -> Unit,
    ): List<HostInfo> {
        val first = from.coerceIn(1, 254)
        val last = to.coerceIn(first, 254)
        val total = last - first + 1
        if (total <= 0) return emptyList()

        val results = java.util.Collections.synchronizedList(ArrayList<HostInfo>())
        val next = AtomicInteger(first)
        val done = AtomicInteger(0)
        val workers = ArrayList<Thread>()

        repeat(concurrency.coerceIn(1, total)) {
            val worker = Thread {
                while (!cancelled) {
                    val octet = next.getAndIncrement()
                    if (octet > last) break
                    val ip = "$base.$octet"
                    val latency = ping(ip) ?: tcpFallback(ip)
                    if (latency != null) {
                        val open = probePorts(ip)
                        val info = HostInfo(ip = ip, latencyMs = latency, openPorts = open)
                        results.add(info)
                        onHost(info)
                    }
                    val current = done.incrementAndGet()
                    if (current % 8 == 0 || current == total) {
                        onProgress(current, total)
                    }
                }
            }.apply {
                isDaemon = true
                name = "host-scan-$it"
                start()
            }
            workers.add(worker)
        }

        workers.forEach { runCatching { it.join() } }
        return results.toList()
    }

    private fun ping(ip: String): Long? {
        val path = pingPath ?: return null
        return runCatching {
            val start = System.nanoTime()
            val process = ProcessBuilder(path, "-c", "1", "-W", "$pingTimeoutSec", ip)
                .redirectErrorStream(true)
                .start()
            val text = process.inputStream.bufferedReader().use { it.readText() }
            val exited = process.waitFor(1_800, TimeUnit.MILLISECONDS)
            if (!exited) {
                process.destroy()
                return@runCatching null
            }
            val ok = process.exitValue() == 0 ||
                text.contains("1 received") ||
                text.contains("1 packets received") ||
                text.contains("1 packets transmitted, 1 received")
            if (!ok) return@runCatching null
            val time = Regex("""time[=<]([0-9.]+)""")
                .find(text)
                ?.groupValues
                ?.getOrNull(1)
                ?.toDoubleOrNull()
            time?.toLong()?.coerceAtLeast(1L)
                ?: ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
        }.getOrNull()
    }

    /** 没有 ping 权限时，用常见端口判断主机是否存在。 */
    private fun tcpFallback(ip: String): Long? {
        for (port in FALLBACK_PORTS) {
            val start = System.nanoTime()
            try {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(ip, port), 220)
                }
                return ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            } catch (error: ConnectException) {
                val message = error.message.orEmpty().lowercase()
                if (message.contains("refused") || message.contains("econnrefused")) {
                    return ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                }
            } catch (_: Throwable) {
                // 继续试下一个端口
            }
        }
        return null
    }

    private fun probePorts(ip: String): List<Int> {
        val open = ArrayList<Int>(4)
        for (port in ports) {
            if (cancelled) break
            try {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(ip, port), portTimeoutMs)
                }
                open.add(port)
            } catch (_: Throwable) {
                // 端口关闭或超时
            }
        }
        return open
    }

    companion object {
        private val pingPath: String? by lazy {
            listOf("/system/bin/ping", "/bin/ping", "/usr/bin/ping")
                .firstOrNull { File(it).canExecute() }
        }

        /** 设备类型推断用端口。 */
        val CLASSIFY_PORTS = intArrayOf(
            53, 80, 443, 22, 23, 21,
            139, 445, 3389, 5900,
            62078, 5555,
            9100, 631,
            5000, 5001, 7000, 8009,
            1883, 8883, 32400,
            8080, 8443, 8000,
            554, 2020, 20443, 34567, 37777,
        )

        private val FALLBACK_PORTS = listOf(
            80, 443, 22, 445, 53, 8080, 8000, 5555, 62078, 9100, 3389,
        )
    }
}
