package com.yitiaoshi.core

import com.yitiaoshi.core.discover.UnicastDiscovery
import com.yitiaoshi.core.net.NetInterfaces
import com.yitiaoshi.core.util.IpRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 性能冒烟测试。
 *
 * 纯 CPU 的部分每次构建都跑；联网部分默认跳过，设置环境变量 SMOKE_TEST=1 后执行：
 *   $env:SMOKE_TEST="1"; ./gradlew :core:test --tests "*PerformanceSmokeTest*"
 */
class PerformanceSmokeTest {

    @Test
    fun expandsSlash20Quickly() {
        val start = System.nanoTime()
        val hosts = IpRange.parse("10.10.0.0/20").getOrThrow()
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        assertEquals(4094, hosts.size)
        assertTrue(elapsedMs < 1_000, "IpRange /20 展开耗时 ${elapsedMs}ms，超过 1s")
    }

    @Test
    fun unicastScanSingleHostCompletes() {
        if (System.getenv("SMOKE_TEST") != "1") return
        val iface = NetInterfaces.ipv4().firstOrNull() ?: return

        val scanner = UnicastDiscovery(
            iface = iface,
            udpTimeoutMs = 300,
            tcpTimeoutMs = 100,
            maxDurationMs = 10_000,
        )
        val start = System.currentTimeMillis()
        val devices = scanner.scan(
            targets = listOf(iface.hostAddress),
            emit = { },
            onProgress = { _, _ -> },
        )
        val elapsedMs = System.currentTimeMillis() - start

        println("[smoke] iface=${iface.name} ${iface.hostAddress} elapsed=${elapsedMs}ms found=${devices.size}")
        assertTrue(elapsedMs < 10_000, "单地址扫描耗时 ${elapsedMs}ms，超过 10s")
    }
}
