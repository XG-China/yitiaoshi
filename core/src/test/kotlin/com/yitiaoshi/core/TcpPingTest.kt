package com.yitiaoshi.core

import com.yitiaoshi.core.scan.TcpPing
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TcpPingTest {

    @Test
    fun reportsLatencyForReachableHost() {
        ServerSocket(0).use { server ->
            val result = TcpPing.ping(
                host = "127.0.0.1",
                ports = listOf(server.localPort),
                attempts = 2,
                timeoutMs = 500,
                intervalMs = 10,
            )

            assertEquals(2, result.sent)
            assertEquals(2, result.received)
            assertEquals(0, result.lossPercent)
            assertTrue(result.minMs >= 1)
        }
    }
}
