package com.yitiaoshi.core

import com.yitiaoshi.core.scan.HostPing
import kotlin.test.Test
import kotlin.test.assertEquals

class HostPingTest {

    @Test
    fun parsesLatencyAndPacketLoss() {
        val output = """
            PING 10.0.2.2 (10.0.2.2) 56(84) bytes of data.
            64 bytes from 10.0.2.2: icmp_seq=1 ttl=255 time=3.93 ms
            64 bytes from 10.0.2.2: icmp_seq=2 ttl=255 time=4.10 ms
            64 bytes from 10.0.2.2: icmp_seq=4 ttl=255 time=5.00 ms

            --- 10.0.2.2 ping statistics ---
            4 packets transmitted, 3 received, 25% packet loss, time 3005ms
        """.trimIndent()

        val result = HostPing.parse("10.0.2.2", 4, output)

        assertEquals(4, result.sent)
        assertEquals(3, result.received)
        assertEquals(25, result.lossPercent)
        assertEquals(3, result.minMs)
        assertEquals(5, result.maxMs)
        assertEquals(4, result.avgMs)
    }

    @Test
    fun treatsSubMillisecondAsOne() {
        val output = "64 bytes from 192.168.1.1: icmp_seq=1 ttl=64 time<1ms"
        val result = HostPing.parse("192.168.1.1", 1, output)

        assertEquals(1, result.received)
        assertEquals(1, result.minMs)
    }
}
