package com.yitiaoshi.core.scan

import java.io.File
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

    fun ping(target: String, count: Int = 4, timeoutSec: Int = 1): HostPingResult {
        val clean = target.trim()
        val attempts = count.coerceIn(1, 10)
        if (clean.isEmpty() || clean.startsWith("-") || clean.any { it.isWhitespace() }) {
            return HostPingResult(clean, attempts, 0, 0, 0, 0, note = "地址格式不正确")
        }

        val path = pingPath
        if (path != null) {
            val output = runCatching {
                val process = ProcessBuilder(
                    path,
                    "-c", "$attempts",
                    "-W", "${timeoutSec.coerceIn(1, 5)}",
                    clean,
                ).redirectErrorStream(true).start()
                val text = process.inputStream.bufferedReader().use { it.readText() }
                val finished = process.waitFor((attempts * (timeoutSec + 1) * 1000L) + 2_000L, TimeUnit.MILLISECONDS)
                if (!finished) process.destroy()
                text
            }.getOrDefault("")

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
