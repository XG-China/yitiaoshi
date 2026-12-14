package com.yitiaoshi.core.scan

import java.io.File
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

data class HostPingResult(
    val target: String,
    val sent: Int,
    val received: Int,
    val minMs: Long,
    val avgMs: Long,
    val maxMs: Long,
    val times: List<Long> = emptyList(),
    val note: String = "",
) {
    val lossPercent: Int
        get() = if (sent <= 0) 0 else (((sent - received) * 100.0) / sent).toInt()
}

/**
 * 对任意 IP / 域名做 Ping。
 *
 * 优先调用系统 ping（ICMP），没有 ping 权限时退回 TCP 探测常见端口。
 */
object HostPing {

    private val pingPath: String? by lazy {
        listOf("/system/bin/ping", "/bin/ping", "/usr/bin/ping")
            .firstOrNull { File(it).canExecute() }
    }

    private val ping6Path: String? by lazy {
        listOf("/system/bin/ping6", "/bin/ping6", "/usr/bin/ping6")
            .firstOrNull { File(it).canExecute() }
    }

    fun ping(target: String, count: Int = 4, timeoutSec: Int = 1): HostPingResult {
        val clean = target.trim()
        val attempts = count.coerceIn(1, 10)
        if (clean.isEmpty() || clean.startsWith("-") || clean.any { it.isWhitespace() }) {
            return HostPingResult(clean, attempts, 0, 0, 0, 0, note = "地址格式不正确")
        }

        if (pingPath != null || ping6Path != null) {
            val probeTarget = runCatching { InetAddress.getByName(clean).hostAddress }.getOrNull() ?: clean
            val output = runPing(probeTarget, attempts, timeoutSec)
            val parsed = parse(clean, attempts, output)
            if (parsed.received > 0) return parsed
            if (output.contains("not known") ||
                output.contains("Unknown host") ||
                output.contains("Name or service not known")
            ) {
                return parsed.copy(note = "域名解析失败")
            }
            if (output.contains("packets transmitted")) return parsed
        }

        val tcp = TcpPing.ping(
            host = clean,
            ports = listOf(80, 443, 22, 53, 8080, 8000),
            attempts = attempts,
            timeoutMs = 700,
            intervalMs = 120L,
        )
        return HostPingResult(
            target = clean,
            sent = tcp.sent,
            received = tcp.received,
            minMs = tcp.minMs,
            avgMs = tcp.avgMs,
            maxMs = tcp.maxMs,
            note = "ICMP 不可用，已使用 TCP 探测",
        )
    }

    /** 网段 Ping 扫描用：只做一次探测，返回延迟；不可达返回 null。 */
    fun pingOnce(target: String, timeoutSec: Int = 1): Long? {
        val clean = target.trim()
        if (clean.isEmpty() || clean.startsWith("-") || clean.any { it.isWhitespace() }) return null

        if (pingPath != null || ping6Path != null) {
            val output = runPing(clean, 1, timeoutSec)
            val parsed = parse(clean, 1, output)
            if (parsed.received > 0) return parsed.avgMs
            if (output.contains("packets transmitted")) return null
        }
        return tcpOnce(clean)
    }

    private fun runPing(target: String, attempts: Int, timeoutSec: Int): String {
        val path = if (target.contains(':')) {
            ping6Path ?: pingPath
        } else {
            pingPath ?: ping6Path
        } ?: return ""
        return runCatching {
            val process = ProcessBuilder(
                path,
                "-c", "${attempts.coerceIn(1, 10)}",
                "-W", "${timeoutSec.coerceIn(1, 5)}",
                target,
            ).redirectErrorStream(true).start()
            val text = process.inputStream.bufferedReader().use { it.readText() }
            val finished = process.waitFor(
                (attempts * (timeoutSec + 1) * 1000L) + 2_000L,
                TimeUnit.MILLISECONDS,
            )
            if (!finished) process.destroy()
            text
        }.getOrDefault("")
    }

    private fun tcpOnce(host: String): Long? {
        for (port in listOf(80, 443, 22, 53, 8080, 8000)) {
            val start = System.nanoTime()
            try {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(host, port), 600)
                }
                return ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            } catch (error: ConnectException) {
                val message = error.message.orEmpty().lowercase()
                if (message.contains("refused") || message.contains("econnrefused")) {
                    return ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                }
            } catch (_: Throwable) {
                // 继续下一个端口
            }
        }
        return null
    }

    /** 解析系统 ping 输出，抽出来方便单测。 */
    internal fun parse(target: String, sent: Int, output: String): HostPingResult {
        val times = Regex("""time[=<]\s*([0-9.]+)\s*ms""")
            .findAll(output)
            .mapNotNull { match -> match.groupValues.getOrNull(1)?.toDoubleOrNull() }
            .map { it.toLong().coerceAtLeast(1L) }
            .toList()

        val received = times.size.coerceAtMost(sent)
        val min = times.minOrNull() ?: 0L
        val max = times.maxOrNull() ?: 0L
        val avg = if (times.isEmpty()) 0L else times.average().toLong()
        return HostPingResult(
            target = target,
            sent = sent,
            received = received,
            minMs = min,
            avgMs = avg,
            maxMs = max,
            times = times,
        )
    }
}
