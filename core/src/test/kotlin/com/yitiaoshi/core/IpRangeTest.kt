package com.yitiaoshi.core

import com.yitiaoshi.core.util.IpRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IpRangeTest {

    @Test
    fun singleAddress() {
        val result = IpRange.parse("192.168.1.64").getOrThrow()
        assertEquals(listOf("192.168.1.64"), result)
    }

    @Test
    fun cidrExcludesNetworkAndBroadcast() {
        val result = IpRange.parse("192.168.0.0/24").getOrThrow()
        assertEquals(254, result.size)
        assertEquals("192.168.0.1", result.first())
        assertEquals("192.168.0.254", result.last())
    }

    @Test
    fun cidr30() {
        val result = IpRange.parse("192.168.0.4/30").getOrThrow()
        assertEquals(listOf("192.168.0.5", "192.168.0.6"), result)
    }

    @Test
    fun cidr31KeepsBothAddresses() {
        val result = IpRange.parse("192.168.0.4/31").getOrThrow()
        assertEquals(listOf("192.168.0.4", "192.168.0.5"), result)
    }

    @Test
    fun cidrNormalizesUnalignedAddress() {
        val result = IpRange.parse("192.168.0.77/24").getOrThrow()
        assertEquals("192.168.0.1", result.first())
        assertEquals(254, result.size)
    }

    @Test
    fun fullRange() {
        val result = IpRange.parse("192.168.0.10-192.168.0.13").getOrThrow()
        assertEquals(
            listOf("192.168.0.10", "192.168.0.11", "192.168.0.12", "192.168.0.13"),
            result,
        )
    }

    @Test
    fun shorthandRange() {
        val result = IpRange.parse("192.168.0.10-13").getOrThrow()
        assertEquals(4, result.size)
        assertEquals("192.168.0.13", result.last())
    }

    @Test
    fun rejectsTooLargeCidr() {
        val result = IpRange.parse("10.0.0.0/8")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("最多") == true)
    }

    @Test
    fun rejectsInvalidInput() {
        assertTrue(IpRange.parse("").isFailure)
        assertTrue(IpRange.parse("192.168.0.0/33").isFailure)
        assertTrue(IpRange.parse("192.168.0.20-10").isFailure)
        assertTrue(IpRange.parse("hello").isFailure)
    }
}
