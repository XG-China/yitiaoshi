package com.yitiaoshi.core

import com.yitiaoshi.core.scan.IpScanResult
import com.yitiaoshi.core.scan.IpScanner
import com.yitiaoshi.core.util.Ip
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IpScannerTest {

    @Test
    fun detectsOpenPort() {
        ServerSocket(0).use { server ->
            val port = server.localPort
            val scanner = IpScanner(
                ports = intArrayOf(port),
                connectTimeoutMs = 500,
                concurrency = 1,
            )

            val result = scanner.scan(listOf("127.0.0.1"), onResult = {}).single()
            assertTrue(result.online)
            assertEquals(listOf(port), result.openPorts)
        }
    }

    @Test
    fun marksClosedPortOffline() {
        val port = ServerSocket(0).use { it.localPort }
        val scanner = IpScanner(
            ports = intArrayOf(port),
            connectTimeoutMs = 200,
            concurrency = 1,
        )

        val result = scanner.scan(listOf("127.0.0.1"), onResult = {}).single()
        assertFalse(result.online)
        assertTrue(result.openPorts.isEmpty())
    }

    @Test
    fun scanRangeReportsIndexAndOnline() {
        ServerSocket(0).use { server ->
            val port = server.localPort
            val scanner = IpScanner(
                ports = intArrayOf(port),
                connectTimeoutMs = 500,
                concurrency = 2,
            )
            val results = mutableListOf<Pair<Int, IpScanResult>>()

            scanner.scanRange(
                startIp = Ip.toLong("127.0.0.1")!!,
                endIp = Ip.toLong("127.0.0.1")!!,
                onResult = { index, result -> results += index to result },
            )

            assertEquals(1, results.size)
            assertEquals(0, results.single().first)
            assertTrue(results.single().second.online)
            assertEquals(listOf(port), results.single().second.openPorts)
        }
    }
}
