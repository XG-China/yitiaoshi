package com.yitiaoshi.core

import com.yitiaoshi.core.batch.IpPlanner
import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.Vendor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IpPlannerTest {

    private fun device(ip: String) = Device(ip = ip, vendor = Vendor.HIKVISION, mac = "C0:56:E3:00:00:01")

    @Test
    fun sequentialAssignsFromStart() {
        val devices = listOf(device("192.168.1.64"), device("192.168.1.65"), device("192.168.1.66"))
        val result = IpPlanner.sequential(devices, "192.168.1.100", "255.255.255.0").getOrThrow()
        assertEquals(
            listOf("192.168.1.100", "192.168.1.101", "192.168.1.102"),
            result.map { it.newIp },
        )
    }

    @Test
    fun sequentialRejectsBroadcastAddress() {
        val devices = listOf(device("192.168.1.10"), device("192.168.1.11"))
        val result = IpPlanner.sequential(devices, "192.168.1.254", "255.255.255.0")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("广播") == true)
    }

    @Test
    fun preserveHostKeepsLastOctet() {
        val devices = listOf(device("192.168.1.64"), device("192.168.1.65"))
        val result = IpPlanner.preserveHost(devices, "192.168.0.0/24", "255.255.255.0").getOrThrow()
        assertEquals(listOf("192.168.0.64", "192.168.0.65"), result.map { it.newIp })
    }

    @Test
    fun preserveHostRejectsPrefixMismatch() {
        val devices = listOf(device("192.168.1.64"))
        val result = IpPlanner.preserveHost(devices, "192.168.0.0/16", "255.255.255.0")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("不一致") == true)
    }

    @Test
    fun preserveHostRejectsDuplicateTargets() {
        val devices = listOf(device("192.168.1.10"), device("10.0.0.10"))
        val result = IpPlanner.preserveHost(devices, "192.168.0.0/24", "255.255.255.0")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("重复") == true)
    }

    @Test
    fun rejectsGatewayOutsideSubnet() {
        val devices = listOf(device("192.168.1.64"))
        val result = IpPlanner.sequential(devices, "192.168.0.100", "255.255.255.0", "192.168.1.1")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("不在同一网段") == true)
    }

    @Test
    fun rejectsOccupiedIp() {
        val devices = listOf(device("192.168.1.64"), device("192.168.1.65"))
        val result = IpPlanner.sequential(
            devices = devices,
            startIp = "192.168.1.100",
            netmask = "255.255.255.0",
            occupiedIps = setOf("192.168.1.101"),
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("占用") == true)
    }
}
